package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.SourceMediaInfo
import com.example.engine.SuggestedSettings
import com.example.viewmodel.EncoderViewModel
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceAnalyzerCard(
    selectedSourceName: String?,
    isAnalyzing: Boolean,
    analysisError: String?,
    sourceInfo: SourceMediaInfo?,
    suggestedSettings: SuggestedSettings?,
    onPickSource: () -> Unit,
    onApplySuggested: () -> Unit,
    modifier: Modifier = Modifier
) {
    BroadcastSectionCard(
        title = "Source & FFprobe + idet Analyzer",
        icon = Icons.Outlined.Analytics,
        accentColor = MaterialTheme.colorScheme.secondary,
        trailingBadge = when {
            isAnalyzing -> "SCANNING"
            sourceInfo?.isInterlaced == true -> "INTERLACED ${sourceInfo.detectedFieldOrder?.shortLabel ?: ""}".trim()
            sourceInfo != null -> "PROGRESSIVE"
            else -> "NO INPUT"
        },
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.VideoFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedSourceName ?: "No source file selected",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (selectedSourceName == null) {
                        "Pick any video via Storage Access Framework to inspect streams and field order."
                    } else {
                        sourceInfo?.let {
                            "${EncoderViewModel.formatBytes(it.fileSizeBytes)} • ${it.videoCodec.uppercase()} / ${it.audioCodec.uppercase()}"
                        } ?: "Ready for analysis"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onPickSource,
                modifier = Modifier.testTag("select_source_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = stringResource(R.string.cd_select_source),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (selectedSourceName == null) "Pick Video" else "Change",
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }

        if (isAnalyzing) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    text = "Running FFprobe + idet field-order scan...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        AnimatedVisibility(visible = analysisError != null) {
            analysisError?.let { err ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = sourceInfo != null) {
            sourceInfo?.let { info ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryMetricPill("Resolution", "${info.width}x${info.height} (DAR ${info.dar})")
                        TelemetryMetricPill("Frame Rate", String.format(Locale.US, "%.3f fps", info.fps))
                        TelemetryMetricPill("Duration", EncoderViewModel.formatEta(info.durationSec.toLong()))
                        TelemetryMetricPill("Audio", "${info.audioChannels}ch @ ${info.audioSampleRate / 1000} kHz")
                        TelemetryMetricPill(
                            label = "Scan / Field",
                            value = if (info.isInterlaced) {
                                "Interlaced (${info.detectedFieldOrder?.shortLabel ?: "Auto"})"
                            } else {
                                "Progressive"
                            },
                            valueColor = if (info.isInterlaced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                        )
                        if (info.idetTffFrames + info.idetBffFrames + info.idetProgressiveFrames > 0) {
                            TelemetryMetricPill(
                                label = "idet Frames",
                                value = "TFF:${info.idetTffFrames} BFF:${info.idetBffFrames} P:${info.idetProgressiveFrames}"
                            )
                        }
                    }

                    suggestedSettings?.let { suggestion ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Suggested Settings",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = suggestion.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f)
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onApplySuggested,
                                    modifier = Modifier.testTag("apply_suggested_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoFixHigh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text("Apply", modifier = Modifier.padding(start = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
