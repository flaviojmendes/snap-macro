package com.snapmacro.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapmacro.data.remote.AppUpdateInfo
import com.snapmacro.data.remote.AppUpdateState
import com.snapmacro.util.ApkInstaller
import java.io.File
import java.util.Locale

@Composable
fun AppUpdateBannerCard(
    updateState: AppUpdateState,
    onDownload: (AppUpdateInfo) -> Unit,
    onDismiss: () -> Unit,
    showDismiss: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pendingInstallFile by remember { mutableStateOf<File?>(null) }
    var installNotice by remember { mutableStateOf<String?>(null) }
    var autoTriggeredForFile by remember { mutableStateOf<String?>(null) }

    val installPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val file = pendingInstallFile
        if (file != null && file.exists() && ApkInstaller.canRequestPackageInstalls(context)) {
            pendingInstallFile = null
            installNotice = null
            ApkInstaller.launchApkInstaller(context, file).onFailure { ex ->
                installNotice = ex.message ?: "Unable to launch Android package installer."
            }
        } else if (file != null) {
            installNotice = "Enable 'Allow from this source' for BiteLog, then tap Install Update."
        }
    }

    fun triggerInstall(apkFile: File) {
        if (ApkInstaller.canRequestPackageInstalls(context)) {
            installNotice = null
            ApkInstaller.launchApkInstaller(context, apkFile).onFailure { ex ->
                installNotice = ex.message ?: "Unable to launch Android package installer."
            }
        } else {
            pendingInstallFile = apkFile
            installNotice = "Allow BiteLog to install updates, then return here."
            runCatching {
                installPermissionLauncher.launch(ApkInstaller.createInstallPermissionIntent(context))
            }.onFailure { ex ->
                installNotice = ex.message ?: "Unable to open install permission settings."
            }
        }
    }

    LaunchedEffect(updateState) {
        if (updateState is AppUpdateState.ReadyToInstall &&
            autoTriggeredForFile != updateState.apkFile.absolutePath &&
            ApkInstaller.canRequestPackageInstalls(context)
        ) {
            autoTriggeredForFile = updateState.apkFile.absolutePath
            triggerInstall(updateState.apkFile)
        }
    }

    val info = when (updateState) {
        is AppUpdateState.Available -> updateState.info
        is AppUpdateState.Downloading -> updateState.info
        is AppUpdateState.ReadyToInstall -> updateState.info
        is AppUpdateState.Error -> updateState.info
        else -> null
    } ?: return

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Column {
                        Text(
                            text = "Update Available (${info.tagName})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        if (info.apkSizeBytes > 0L) {
                            Text(
                                text = "${info.apkFileName} • ${formatMegabytes(info.apkSizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
                if (showDismiss && updateState !is AppUpdateState.Downloading) {
                    TextButton(onClick = onDismiss) {
                        Text("Later")
                    }
                }
            }

            if (info.releaseNotes.isNotBlank() && updateState !is AppUpdateState.Downloading) {
                Text(
                    text = info.releaseNotes.replace(Regex("(?m)^#+\\s*"), ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            when (updateState) {
                is AppUpdateState.Downloading -> {
                    val pct = updateState.progressFraction?.let { "${(it * 100).toInt()}%" } ?: ""
                    val progressLine = buildString {
                        append("Downloading update")
                        if (pct.isNotEmpty()) append(" $pct")
                        if (updateState.totalBytes > 0L) {
                            append(" (${formatMegabytes(updateState.downloadedBytes)} / ${formatMegabytes(updateState.totalBytes)})")
                        }
                    }
                    Text(
                        text = progressLine,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    if (updateState.progressFraction != null) {
                        LinearProgressIndicator(
                            progress = { updateState.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                        )
                    }
                }
                is AppUpdateState.ReadyToInstall -> {
                    Button(
                        onClick = { triggerInstall(updateState.apkFile) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.InstallMobile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Install ${info.tagName}", fontWeight = FontWeight.SemiBold)
                    }
                }
                is AppUpdateState.Error -> {
                    Text(
                        text = updateState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(
                        onClick = { onDownload(info) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Retry Download", fontWeight = FontWeight.SemiBold)
                    }
                }
                else -> {
                    Button(
                        onClick = { onDownload(info) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Download & Update", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (installNotice != null) {
                Text(
                    text = installNotice.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
