package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.outlined.ViewStream
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.BroadcastSectionCard
import com.example.ui.components.PreviewModeBanner
import com.example.viewmodel.EncoderUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewAndFieldsScreen(
    state: EncoderUiState,
    onUpdateTimestamp: (Double) -> Unit,
    onRenderPreview: () -> Unit,
    onRun10sTestEncode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val duration = (state.sourceInfo?.durationSec ?: 60.0).coerceAtLeast(1.0)
    var compareTab by remember { mutableIntStateOf(0) } // 0 = Side-by-side, 1 = Before, 2 = After
    var fieldTab by remember { mutableIntStateOf(0) } // 0 = Side-by-side, 1 = Top Field, 2 = Bottom Field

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

                // Scrub & Render Controls
                BroadcastSectionCard(
                    title = "Frame Inspector & 10-Second Test",
                    icon = Icons.Filled.Compare,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    trailingBadge = String.format(Locale.US, "%.1fs", state.previewTimestampSec)
                ) {
                    Text(
                        text = if (state.selectedSourceName != null) {
                            "Inspect before/after filter output and separate Top vs Bottom fields on ${state.selectedSourceName}."
                        } else {
                            "Select a source video in Studio to extract real frames and inspect interlacing comb lines."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Preview Timestamp: ${String.format(Locale.US, "%.1f", state.previewTimestampSec)}s / ${String.format(Locale.US, "%.0f", duration)}s",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Slider(
                            value = state.previewTimestampSec.toFloat().coerceIn(0f, duration.toFloat()),
                            onValueChange = { onUpdateTimestamp(it.toDouble()) },
                            valueRange = 0f..duration.toFloat()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRenderPreview,
                            enabled = state.selectedSourceUri != null && !state.isLoadingPreview,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("render_preview_button")
                        ) {
                            if (state.isLoadingPreview) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Text("Render Frames", modifier = Modifier.padding(start = 6.dp))
                        }

                        FilledTonalButton(
                            onClick = onRun10sTestEncode,
                            enabled = state.selectedSourceUri != null && !state.isEncoding,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("preview_tab_10s_test_button")
                        ) {
                            Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("10s Test Clip", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }

                // Before / After Viewer
                BroadcastSectionCard(
                    title = "Before / After Filter Preview",
                    icon = Icons.Filled.Compare,
                    accentColor = MaterialTheme.colorScheme.primary,
                    trailingBadge = state.config.mode.shortLabel
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf("Side-by-Side", "Before", "After").forEachIndexed { idx, label ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                selected = compareTab == idx,
                                onClick = { compareTab = idx }
                            ) { Text(label, style = MaterialTheme.typography.bodySmall) }
                        }
                    }

                    val beforePath = state.previewFrames?.beforePath
                    val afterPath = state.previewFrames?.afterPath

                    when (compareTab) {
                        0 -> Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PreviewFrameBox("Source (Before)", beforePath, Modifier.weight(1f))
                            PreviewFrameBox("Filtered (After)", afterPath, Modifier.weight(1f))
                        }
                        1 -> PreviewFrameBox("Source (Before)", beforePath, Modifier.fillMaxWidth())
                        else -> PreviewFrameBox("Filtered (After)", afterPath, Modifier.fillMaxWidth())
                    }
                }

                // Top / Bottom Field Viewer
                BroadcastSectionCard(
                    title = "Top / Bottom Field Viewer",
                    icon = Icons.Outlined.ViewStream,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    trailingBadge = "separatefields"
                ) {
                    Text(
                        text = "Extracts even scanlines (Top Field) and odd scanlines (Bottom Field) using FFmpeg separatefields so you can verify TFF/BFF motion order and combing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf("Side-by-Side", "Top Field", "Bottom Field").forEachIndexed { idx, label ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                selected = fieldTab == idx,
                                onClick = { fieldTab = idx }
                            ) { Text(label, style = MaterialTheme.typography.bodySmall) }
                        }
                    }

                    val topPath = state.previewFrames?.topFieldPath
                    val bottomPath = state.previewFrames?.bottomFieldPath

                    when (fieldTab) {
                        0 -> Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PreviewFrameBox("Top Field (Even Lines)", topPath, Modifier.weight(1f))
                            PreviewFrameBox("Bottom Field (Odd Lines)", bottomPath, Modifier.weight(1f))
                        }
                        1 -> PreviewFrameBox("Top Field (Even Lines)", topPath, Modifier.fillMaxWidth())
                        else -> PreviewFrameBox("Bottom Field (Odd Lines)", bottomPath, Modifier.fillMaxWidth())
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PreviewFrameBox(
    label: String,
    imagePath: String?,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(imagePath) {
        imagePath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = "Tap Render Frames",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
