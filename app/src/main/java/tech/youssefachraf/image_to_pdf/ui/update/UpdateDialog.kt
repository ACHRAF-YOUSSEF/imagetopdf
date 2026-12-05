package tech.youssefachraf.image_to_pdf.ui.update

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.youssefachraf.image_to_pdf.BuildConfig
import tech.youssefachraf.image_to_pdf.R
import tech.youssefachraf.image_to_pdf.update.AppRelease
import tech.youssefachraf.image_to_pdf.update.UpdateManager
import tech.youssefachraf.image_to_pdf.update.UpdateState

@Composable
internal fun UpdateDialog(manager: UpdateManager) {
    val context = LocalContext.current
    val state by manager.state.collectAsStateWithLifecycle()
    var canInstall by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    var permissionError by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        canInstall = context.packageManager.canRequestPackageInstalls()
        permissionError = false
    }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        manager.installFinished(it.resultCode)
    }

    when (val current = state) {
        UpdateState.Idle, is UpdateState.Installing -> Unit
        is UpdateState.Checking -> if (current.showDialog) {
            AlertDialog(
                onDismissRequest = manager::dismiss,
                title = { Text(stringResource(R.string.update_title)) },
                text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
                confirmButton = { TextButton(onClick = manager::dismiss) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
        is UpdateState.Message -> AlertDialog(
            onDismissRequest = manager::dismiss,
            title = { Text(stringResource(R.string.update_title)) },
            text = { Text(stringResource(current.text)) },
            confirmButton = {
                if (current.retry) {
                    TextButton(onClick = { manager.check() }) { Text(stringResource(R.string.update_retry)) }
                } else {
                    TextButton(onClick = manager::dismiss) { Text(stringResource(android.R.string.ok)) }
                }
            },
            dismissButton = if (current.retry) {
                { TextButton(onClick = manager::dismiss) { Text(stringResource(android.R.string.cancel)) } }
            } else null,
        )
        is UpdateState.Available -> UpdateOffer(
            release = current.release,
            detail = current.error?.let { stringResource(it) },
            action = stringResource(if (current.error == null) R.string.update_download else R.string.update_retry),
            onAction = manager::download,
            onDismiss = manager::dismiss,
        )
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = manager::cancelDownload,
            title = { Text(stringResource(R.string.update_downloading, current.release.version)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { current.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.update_percent, current.percent))
                }
            },
            confirmButton = {
                TextButton(onClick = manager::cancelDownload) { Text(stringResource(android.R.string.cancel)) }
            },
        )
        is UpdateState.Ready -> UpdateOffer(
            release = current.release,
            detail = when {
                permissionError -> stringResource(R.string.update_permission_failed)
                !canInstall -> stringResource(R.string.update_permission)
                current.error != null -> stringResource(current.error)
                else -> null
            },
            action = stringResource(if (canInstall) R.string.update_install else R.string.update_allow_install),
            onAction = {
                canInstall = context.packageManager.canRequestPackageInstalls()
                if (canInstall) {
                    manager.install { installer.launch(it) }
                } else {
                    try {
                        permissionLauncher.launch(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
                        )
                    } catch (_: Exception) {
                        permissionError = true
                    }
                }
            },
            onDismiss = {
                permissionError = false
                manager.dismiss()
            },
        )
    }
}

@Composable
private fun UpdateOffer(
    release: AppRelease,
    detail: String?,
    action: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_available, release.version)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.update_installed_version, BuildConfig.VERSION_NAME))
                if (detail != null) Text(detail)
                if (release.notes.isNotBlank()) Text(release.notes)
            }
        },
        confirmButton = { TextButton(onClick = onAction) { Text(action) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_later)) } },
    )
}
