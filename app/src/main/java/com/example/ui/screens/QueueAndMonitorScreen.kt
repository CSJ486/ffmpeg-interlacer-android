package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.BroadcastSectionCard
import com.example.ui.components.PreviewModeBanner
import com.example.ui.components.TelemetryMetricPill
import com.example.viewmodel.BatchJob
import com.example.viewmodel.BatchJobStatus
import com.example.viewmodel.EncoderUiState
import com.example.viewmodel.EncoderViewModel
import java.util.Locale

@Composable
fun QueueAndMonitorScreen(
    state: EncoderUiState,
    onStartQueue: () -> Unit,
    onCancelEncoding: () -> Unit,
    onRemoveJob: (String) -> Unit,
    onClearCompleted: () -> Unit,
    onCopyLog: () -> Unit,
    onExportLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 840.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PreviewModeBanner(status = state.engineStatus)

                // Active Encoding Telemetry Monitor
                val stats = state.progressStats
                BroadcastSectionCard(
                    title = "Active Encode Telemetry",
                    icon = Icons.Outlined.Speed,
                    accentColor = if (state.isEncoding) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                    trailingBadge = if (state.isEncoding) "FOREGROUND ACTIVE" else "IDLE"
                ) {
                    if (state.isEncoding) {
                        Text(
                            text = state.activeJobTitle ?: "Encoding...",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LinearProgressIndicator(
                            progress = { (stats?.progress ?: 0f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(MaterialTheme.shapes.extraSmall)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryMetricPill(
                                label = "Progress",
                                value = String.format(Locale.US, "%.1f%%", (stats?.progress ?: 0f) * 100f),
                                valueColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricPill(
                                label = "Speed",
                                value = String.format(Locale.US, "%.2fx", stats?.speed ?: 0.0),
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricPill(
                                label = "FPS",
                                value = String.format(Locale.US, "%.1f", stats?.fps ?: 0f),
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricPill(
                                label = "ETA",
                                value = stats?.etaSeconds?.let { EncoderViewModel.formatEta(it) } ?: "--:--",
                                valueColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Button(
                            onClick = onCancelEncoding,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("cancel_encode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Cancel,
                                contentDescription = stringResource(R.string.cd_cancel_encode),
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Cancel Encoding", modifier = Modifier.padding(start = 6.dp))
                        }
                    } else {
                        Text(
                            text = "Foreground mediaProcessing service keeps FFmpeg running even when the screen turns off.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        state.lastEncodeMessage?.let { msg ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (state.isLastEncodeError) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                }
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.isLastEncodeError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    },
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }

                // Batch Queue Header & Controls
                BroadcastSectionCard(
                    title = "Batch Queue (${state.batchQueue.size})",
                    icon = Icons.Outlined.PlaylistPlay,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    trailingBadge = "${state.batchQueue.count { it.status == BatchJobStatus.QUEUED }} QUEUED"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onStartQueue,
                            enabled = !state.isEncoding && state.batchQueue.any { it.status == BatchJobStatus.QUEUED },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("start_queue_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Start Queue", modifier = Modifier.padding(start = 4.dp))
                        }
                        FilledTonalButton(
                            onClick = onClearCompleted,
                            enabled = state.batchQueue.any {
                                it.status == BatchJobStatus.COMPLETED ||
                                    it.status == BatchJobStatus.FAILED ||
                                    it.status == BatchJobStatus.CANCELLED
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("clear_finished_button")
                        ) {
                            Text("Clear Done")
                        }
                    }

                    if (state.batchQueue.isEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Batch queue is empty",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Configure your encode in Studio and tap \"Add to Queue\" or \"Encode Now\".",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        items(state.batchQueue, key = { it.id }) { job ->
            Box(modifier = Modifier.widthIn(max = 840.dp)) {
                BatchJobItemCard(
                    job = job,
                    onRemove = { onRemoveJob(job.id) }
                )
            }
        }

        // Exportable FFmpeg Console Log
        item {
            Column(
                modifier = Modifier.widthIn(max = 840.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BroadcastSectionCard(
                    title = "FFmpeg Console Log",
                    icon = Icons.Outlined.Terminal,
                    accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    trailingBadge = "${state.consoleLogs.size} LINES"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onCopyLog,
                            modifier = Modifier.testTag("copy_log_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Copy Log", modifier = Modifier.padding(start = 6.dp))
                        }
                        FilledTonalIconButton(
                            onClick = onExportLog,
                            modifier = Modifier.testTag("export_log_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = stringResource(R.string.cd_export_log),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 300.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = if (state.consoleLogs.isEmpty()) {
                                "Console output will appear here once FFmpeg runs."
                            } else {
                                state.consoleLogs.takeLast(120).joinToString("\n")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun BatchJobItemCard(
    job: BatchJob,
    onRemove: () -> Unit
) {
    val badgeColor = when (job.status) {
        BatchJobStatus.QUEUED -> MaterialTheme.colorScheme.secondary
        BatchJobStatus.RUNNING -> MaterialTheme.colorScheme.primary
        BatchJobStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
        BatchJobStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
        BatchJobStatus.FAILED -> MaterialTheme.colorScheme.error
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_job_card_${job.id}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = job.outputDisplayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = badgeColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = job.status.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${job.sourceName} • ${job.config.mode.shortLabel} • ~${EncoderViewModel.formatBytes(job.estimatedSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                job.statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (job.status != BatchJobStatus.RUNNING) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("remove_job_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.cd_delete_item),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
