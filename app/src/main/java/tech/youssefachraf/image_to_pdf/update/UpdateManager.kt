package tech.youssefachraf.image_to_pdf.update

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tech.youssefachraf.image_to_pdf.R

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val showDialog: Boolean) : UpdateState
    data class Message(@param:StringRes val text: Int, val retry: Boolean) : UpdateState
    data class Available(val release: AppRelease, @param:StringRes val error: Int? = null) : UpdateState
    data class Downloading(val release: AppRelease, val percent: Int) : UpdateState
    data class Ready(val release: AppRelease, @param:StringRes val error: Int? = null) : UpdateState
    data class Installing(val release: AppRelease) : UpdateState
}

internal class UpdateManager(private val app: Application) : AndroidViewModel(app) {
    private val updates = GitHubUpdates(app)
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()
    private var downloadJob: Job? = null

    init {
        check(manual = false)
    }

    fun check(manual: Boolean = true) {
        when (val current = state.value) {
            is UpdateState.Checking -> {
                if (manual) mutableState.value = current.copy(showDialog = true)
                return
            }
            UpdateState.Idle, is UpdateState.Message -> Unit
            else -> return
        }
        mutableState.value = UpdateState.Checking(manual)
        viewModelScope.launch {
            try {
                val release = updates.latest()
                val showDialog = (state.value as UpdateState.Checking).showDialog
                mutableState.value = when {
                    release != null -> UpdateState.Available(release)
                    showDialog -> UpdateState.Message(R.string.update_current, retry = false)
                    else -> UpdateState.Idle
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val showDialog = (state.value as UpdateState.Checking).showDialog
                mutableState.value = if (showDialog) {
                    UpdateState.Message(R.string.update_check_failed, retry = true)
                } else {
                    UpdateState.Idle
                }
            }
        }
    }

    fun download() {
        val available = state.value as? UpdateState.Available ?: return
        if (downloadJob?.isCompleted == false) return
        downloadJob = viewModelScope.launch {
            val release = available.release
            mutableState.value = UpdateState.Downloading(release, 0)
            try {
                updates.download(release) { percent ->
                    mutableState.value = UpdateState.Downloading(release, percent)
                }
                mutableState.value = UpdateState.Ready(release)
            } catch (cancelled: CancellationException) {
                updates.apk.delete()
                mutableState.value = available.copy(error = null)
                throw cancelled
            } catch (_: IncompatibleUpdate) {
                mutableState.value = UpdateState.Message(R.string.update_incompatible, retry = false)
            } catch (_: Exception) {
                mutableState.value = available.copy(error = R.string.update_download_failed)
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    @Suppress("DEPRECATION")
    fun install(launch: (Intent) -> Unit) {
        val ready = state.value as? UpdateState.Ready ?: return
        if (!updates.apk.isFile) {
            mutableState.value = UpdateState.Available(ready.release, R.string.update_download_missing)
            return
        }
        try {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", updates.apk)
            // The installer activity supplies the system confirmation and a cancellable result.
            val intent = Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
            val systemInstaller = app.packageManager.resolveActivity(
                intent, PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo ?: throw ActivityNotFoundException()
            intent.setClassName(systemInstaller.packageName, systemInstaller.name)
            mutableState.value = UpdateState.Installing(ready.release)
            launch(intent)
        } catch (_: Exception) {
            mutableState.value = ready.copy(error = R.string.update_install_failed)
        }
    }

    fun installFinished(result: Int) {
        val installing = state.value as? UpdateState.Installing
        if (installing == null || result == Activity.RESULT_OK) {
            updates.apk.delete()
            if (installing != null) mutableState.value = UpdateState.Idle
            return
        }
        val message = if (result == Activity.RESULT_CANCELED) {
            R.string.update_install_cancelled
        } else {
            R.string.update_install_failed
        }
        mutableState.value = if (updates.apk.isFile) {
            UpdateState.Ready(installing.release, message)
        } else {
            UpdateState.Available(installing.release, message)
        }
    }

    fun dismiss() {
        when (val current = state.value) {
            is UpdateState.Checking -> mutableState.value = current.copy(showDialog = false)
            is UpdateState.Downloading, is UpdateState.Installing -> return
            else -> {
                updates.apk.delete()
                mutableState.value = UpdateState.Idle
            }
        }
    }
}
