package tech.youssefachraf.image_to_pdf.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GitHubUpdatesTest {
    @Test
    fun offersOnlyNewerStableVersionUsingNumericComparison() {
        val release = release()
        val update = GitHubUpdates.parseRelease(release, "1.9.9")
        assertEquals("1.10.0", update?.version)
        assertEquals("Release notes", update?.notes)
        assertEquals("a".repeat(64), update?.sha256)
        assertNull(GitHubUpdates.parseRelease(release, "1.10.0"))
        assertNull(GitHubUpdates.parseRelease(release, "2.0.0"))
        assertNull(GitHubUpdates.parseRelease(release.put("prerelease", true), "1.9.9"))
    }

    @Test
    fun rejectsMissingOrSubstitutedApk() {
        val release = release()
        release.getJSONArray("assets").getJSONObject(0)
            .put("browser_download_url", "https://example.org/update.apk")
        assertThrows(IOException::class.java) { GitHubUpdates.parseRelease(release, "1.9.9") }
        release.put("assets", JSONArray())
        assertThrows(IOException::class.java) { GitHubUpdates.parseRelease(release, "1.9.9") }
    }

    @Test
    fun rejectsMalformedDigestAndAcceptsOlderMetadataWithoutDigest() {
        val release = release()
        val apk = release.getJSONArray("assets").getJSONObject(0)
        apk.put("digest", "sha256:bad")
        assertThrows(IOException::class.java) { GitHubUpdates.parseRelease(release, "1.9.9") }
        apk.remove("digest")
        assertNull(checkNotNull(GitHubUpdates.parseRelease(release, "1.9.9")).sha256)
    }

    private fun release(): JSONObject {
        val name = "image-to-pdf-1.10.0.apk"
        val apk = JSONObject()
            .put("name", name)
            .put("state", "uploaded")
            .put("browser_download_url", "https://github.com/ACHRAF-YOUSSEF/imagetopdf/releases/download/v1.10.0/$name")
            .put("size", 1_000)
            .put("digest", "sha256:${"a".repeat(64)}")
        return JSONObject()
            .put("tag_name", "v1.10.0")
            .put("body", "Release notes")
            .put("assets", JSONArray().put(apk))
    }
}
