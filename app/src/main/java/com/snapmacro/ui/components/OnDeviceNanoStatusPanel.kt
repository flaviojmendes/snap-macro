package com.snapmacro.ui.components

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.snapmacro.data.remote.OnDeviceAvailability
import com.snapmacro.data.remote.OnDeviceDownloadState
import com.snapmacro.ui.theme.EmeraldSecondary

@Composable
fun OnDeviceNanoStatusPanel(
    status: OnDeviceDownloadState?,
    isChecking: Boolean,
    onDownload: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val availability = status?.availability
        val containerColor = when {
            status?.isError == true -> MaterialTheme.colorScheme.errorContainer
            availability == OnDeviceAvailability.AVAILABLE -> MaterialTheme.colorScheme.secondaryContainer
            availability == OnDeviceAvailability.UNAVAILABLE -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
            else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        }
        val contentColor = when {
            status?.isError == true -> MaterialTheme.colorScheme.onErrorContainer
            availability == OnDeviceAvailability.AVAILABLE -> MaterialTheme.colorScheme.onSecondaryContainer
            availability == OnDeviceAvailability.UNAVAILABLE -> MaterialTheme.colorScheme.onErrorContainer
            else -> MaterialTheme.colorScheme.onPrimaryContainer
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = containerColor,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isChecking || availability == OnDeviceAvailability.DOWNLOADING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = contentColor,
                        )
                    } else {
                        Icon(
                            imageVector = if (availability == OnDeviceAvailability.AVAILABLE) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Memory
                            },
                            contentDescription = null,
                            tint = if (availability == OnDeviceAvailability.AVAILABLE) EmeraldSecondary else contentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = when {
                            isChecking -> "Checking Pixel / AICore support..."
                            availability == OnDeviceAvailability.AVAILABLE -> "Gemini Nano Ready"
                            availability == OnDeviceAvailability.DOWNLOADABLE -> "Gemini Nano Available to Download"
                            availability == OnDeviceAvailability.DOWNLOADING -> "Downloading Gemini Nano..."
                            availability == OnDeviceAvailability.UNAVAILABLE -> "Not Supported on This Device"
                            else -> "On-Device Gemini Nano"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                    )
                }

                Text(
                    text = status?.message
                        ?: "Checking whether Android AICore & Gemini Nano are available on this phone...",
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )

                if (availability == OnDeviceAvailability.DOWNLOADING) {
                    val fraction = status.progressFraction
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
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
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (availability == OnDeviceAvailability.DOWNLOADABLE) {
                Button(
                    onClick = onDownload,
                    modifier = Modifier.weight(1.4f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Download Model")
                }
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !isChecking && availability != OnDeviceAvailability.DOWNLOADING,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Check Status")
            }
        }

        Text(
            text = "Runs 100% locally on your phone with no API key. Keep the Review Sheet enabled to adjust portions on complex dishes.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
