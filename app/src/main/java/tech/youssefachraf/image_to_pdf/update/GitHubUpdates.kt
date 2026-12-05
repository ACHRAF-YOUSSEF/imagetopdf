package tech.youssefachraf.image_to_pdf.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tech.youssefachraf.image_to_pdf.BuildConfig
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal data class AppRelease(
    val version: String,
    val notes: String,
    val url: String,
    val size: Long,
    val sha256: String?,
)

internal class IncompatibleUpdate : IOException()

internal class GitHubUpdates(private val context: Context) {
    // Android can reclaim cache files while the system installer allocates space.
    private val directory = File(context.filesDir, "app-updates")
    val apk = File(directory, "update-${BuildConfig.VERSION_CODE}.apk")

    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        directory.listFiles()?.filter { it != apk }?.forEach { it.delete() }
        val connection = URI("https://api.github.com/repos/$REPOSITORY/releases/latest")
            .toURL().openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = NETWORK_TIMEOUT
            connection.readTimeout = NETWORK_TIMEOUT
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "ImageToPdf/${BuildConfig.VERSION_NAME}")
            if (connection.responseCode != 200) throw IOException("Release request failed")
            val json = connection.inputStream.bufferedReader().use { it.readText() }
            parseRelease(JSONObject(json), BuildConfig.VERSION_NAME)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun download(release: AppRelease, onProgress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            var complete = false
            try {
                directory.mkdirs()
                val digest = MessageDigest.getInstance("SHA-256")
                var written = 0L
                downloadFrom(URI(release.url)) { input ->
                    apk.outputStream().buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            written += count
                            if (written > release.size) throw IOException("APK exceeds release size")
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            onProgress((written * 100 / release.size).toInt())
                        }
                    }
                }
                val downloadedHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (written != release.size ||
                    (release.sha256 != null && !release.sha256.equals(downloadedHash, ignoreCase = true))
                ) {
                    throw IOException("APK integrity check failed")
                }
                ensureActive()
                verifyApk(release)
                complete = true
            } finally {
                if (!complete) apk.delete()
            }
        }

    private fun downloadFrom(url: URI, read: (InputStream) -> Unit) {
        var current = url
        repeat(5) {
            if (current.scheme != "https" || current.userInfo != null ||
                current.host !in downloadHosts
            ) {
                throw IOException("Unexpected APK download host")
            }
            val connection = current.toURL().openConnection() as HttpsURLConnection
            try {
                connection.connectTimeout = NETWORK_TIMEOUT
                connection.readTimeout = NETWORK_TIMEOUT
                connection.instanceFollowRedirects = false
                when (connection.responseCode) {
                    200 -> {
                        connection.inputStream.use(read)
                        return
                    }
                    301, 302, 303, 307, 308 -> {
                        val location = connection.getHeaderField("Location")
                            ?: throw IOException("Missing download redirect")
                        current = current.resolve(location)
                    }
                    else -> throw IOException("APK download failed")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many download redirects")
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(release: AppRelease) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: throw IncompatibleUpdate()
        val installed = pm.getPackageInfo(context.packageName, flags)
        fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= 28) {
            signingInfo?.apkContentsSigners?.toSet().orEmpty()
        } else {
            signatures?.toSet().orEmpty()
        }
        val installedSigners = installed.signers()
        if (candidate.packageName != installed.packageName ||
            candidate.versionName != release.version ||
            PackageInfoCompat.getLongVersionCode(candidate) <= PackageInfoCompat.getLongVersionCode(installed) ||
            installedSigners.isEmpty() || candidate.signers() != installedSigners
        ) {
            throw IncompatibleUpdate()
        }
    }

    companion object {
        private const val REPOSITORY = "ACHRAF-YOUSSEF/imagetopdf"
        private const val NETWORK_TIMEOUT = 10_000
        private const val MAX_APK_BYTES = 256L * 1024 * 1024
        private val downloadHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
        private val releaseVersion = Regex("v?([0-9]+)\\.([0-9]+)\\.([0-9]+)")
        private val sha256Digest = Regex("sha256:([a-fA-F0-9]{64})")

        internal fun parseRelease(json: JSONObject, installedVersion: String): AppRelease? {
            if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
            val tag = json.getString("tag_name")
            val available = versionParts(tag)
            val installed = versionParts(installedVersion)
            val firstDifference = available.indices.firstOrNull { available[it] != installed[it] }
            if (firstDifference == null || available[firstDifference] < installed[firstDifference]) return null

            val version = tag.removePrefix("v")
            val name = "image-to-pdf-$version.apk"
            val url = "https://github.com/$REPOSITORY/releases/download/$tag/$name"
            val assets = json.getJSONArray("assets")
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                if (asset.optString("name") != name || asset.optString("state") != "uploaded" ||
                    asset.optString("browser_download_url") != url
                ) continue
                val size = asset.optLong("size")
                if (size !in 1..MAX_APK_BYTES) throw IOException("Invalid APK size")
                val digest = if (asset.isNull("digest")) null else {
                    sha256Digest.matchEntire(asset.getString("digest"))?.groupValues?.get(1)
                        ?: throw IOException("Invalid APK digest")
                }
                val notes = if (json.isNull("body")) "" else json.optString("body")
                return AppRelease(version, notes.take(4_000), url, size, digest)
            }
            throw IOException("Release APK is unavailable")
        }

        private fun versionParts(version: String): List<Int> =
            releaseVersion.matchEntire(version)?.groupValues?.drop(1)?.map {
                it.toIntOrNull() ?: throw IOException("Invalid version")
            } ?: throw IOException("Invalid version")
    }
}
