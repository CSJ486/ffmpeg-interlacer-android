package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.example.engine.BuiltCommandResult
import com.example.engine.EncoderMode
import com.example.engine.FFmpegCommandBuilder
import com.example.viewmodel.EncoderViewModel
import java.util.Locale

@Composable
fun DvdFitBarCard(
    mode: EncoderMode,
    built: BuiltCommandResult,
    availableStorageBytes: Long,
    modifier: Modifier = Modifier
) {
    val fitsDvd5 = built.estimatedSizeBytes <= FFmpegCommandBuilder.DVD5_CAPACITY_BYTES
    val fitsDvd9 = built.estimatedSizeBytes <= FFmpegCommandBuilder.DVD9_CAPACITY_BYTES
    val hasLowSpace = availableStorageBytes > 0L && built.estimatedSizeBytes > availableStorageBytes

    val barColor = when {
        fitsDvd5 -> MaterialTheme.colorScheme.tertiary
        fitsDvd9 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.error
    }
    val fitLabel = when {
        fitsDvd5 -> "FITS DVD-5 (${String.format(Locale.US, "%.0f%%", built.dvd5UsageRatio * 100f)})"
        fitsDvd9 -> "FITS DVD-9 (${String.format(Locale.US, "%.0f%%", built.dvd9UsageRatio * 100f)})"
        else -> "EXCEEDS DVD-9"
    }

    BroadcastSectionCard(
        title = "Bitrate Budget & DVD-5 / DVD-9 Fit",
        icon = Icons.Outlined.Album,
        accentColor = barColor,
        trailingBadge = fitLabel,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TelemetryMetricPill(
                label = "Est. Size",
                value = EncoderViewModel.formatBytes(built.estimatedSizeBytes),
                valueColor = barColor,
                modifier = Modifier.weight(1f)
            )
            TelemetryMetricPill(
                label = "Total Rate",
                value = String.format(Locale.US, "%.2f Mbps", built.totalBitrateKbps / 1000.0),
                valueColor = if (mode == EncoderMode.INTERLACE_MPEG2 && built.bitrateAutoLimited) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f)
            )
            TelemetryMetricPill(
                label = "Free Space",
                value = if (availableStorageBytes > 0L) {
                    EncoderViewModel.formatBytes(availableStorageBytes)
                } else {
                    "Unknown"
                },
                valueColor = if (hasLowSpace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }

        // DVD-5 (4.7 GB) & DVD-9 (8.54 GB) segmented capacity meter
        val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
        val markerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        val dvd5RatioOnDvd9 = (FFmpegCommandBuilder.DVD5_CAPACITY_BYTES.toDouble() /
            FFmpegCommandBuilder.DVD9_CAPACITY_BYTES.toDouble()).toFloat()
        val fillRatio = built.dvd9UsageRatio.coerceIn(0.01f, 1.0f)

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
            ) {
                drawRoundRect(
                    color = trackColor,
                    size = size,
                    cornerRadius = CornerRadius(7f, 7f)
                )
                drawRoundRect(
                    color = barColor,
                    size = Size(size.width * fillRatio, size.height),
                    cornerRadius = CornerRadius(7f, 7f)
                )
                val dvd5X = size.width * dvd5RatioOnDvd9
                drawLine(
                    color = markerColor,
                    start = Offset(dvd5X, 0f),
                    end = Offset(dvd5X, size.height),
                    strokeWidth = 3f
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("0 GB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("DVD-5 (4.7 GB)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("DVD-9 (8.54 GB)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (mode == EncoderMode.INTERLACE_MPEG2) {
            Text(
                text = "Video ${built.effectiveVideoBitrateKbps}k (max ${built.effectiveMaxrateKbps ?: 9800}k) + Audio ${built.effectiveAudioBitrateKbps}k = ${built.totalBitrateKbps}k / 10080k DVD ceiling.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (hasLowSpace) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Text(
                    text = "Warning: Estimated output exceeds available device storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        built.warnings.forEach { warning ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
