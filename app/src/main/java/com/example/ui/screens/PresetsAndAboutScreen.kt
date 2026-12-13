package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.AspectRatio
import com.example.engine.AudioChannels
import com.example.engine.CustomPreset
import com.example.engine.DeinterlaceFilter
import com.example.engine.DeinterlaceResolution
import com.example.engine.EncoderConfig
import com.example.engine.EncoderMode
import com.example.engine.FieldOrder
import com.example.engine.InterlacePreset
import com.example.engine.Mpeg2AudioCodec
import com.example.engine.TvStandard
import com.example.ui.components.BroadcastSectionCard
import com.example.ui.components.ChipSelectorGroup
import com.example.ui.theme.ThemePreference
import com.example.viewmodel.EncoderUiState

@Composable
fun PresetsAndAboutScreen(
    state: EncoderUiState,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (CustomPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onApplyBuiltInConfig: (EncoderConfig, String) -> Unit,
    onChangeTheme: (ThemePreference) -> Unit,
    modifier: Modifier = Modifier
) {
    var presetName by remember { mutableStateOf("") }

    val quickTemplates = remember {
        listOf(
            "PAL DVD-Video 16:9 (AC-3 5.1)" to EncoderConfig(
                mode = EncoderMode.INTERLACE_MPEG2,
                tvStandard = TvStandard.PAL,
                interlacePreset = InterlacePreset.DVD_VIDEO,
                fieldOrder = FieldOrder.TFF,
                aspectRatio = AspectRatio.RATIO_16_9,
                mpeg2AudioCodec = Mpeg2AudioCodec.AC3,
                mpeg2AudioChannels = AudioChannels.SURROUND_5_1,
                mpeg2Ac3BitrateKbps = 448
            ),
            "NTSC DVR XP 4:3 (DVD LPCM 2.0)" to EncoderConfig(
                mode = EncoderMode.INTERLACE_MPEG2,
                tvStandard = TvStandard.NTSC,
                interlacePreset = InterlacePreset.DVR_XP,
                fieldOrder = FieldOrder.BFF,
                aspectRatio = AspectRatio.RATIO_4_3,
                mpeg2AudioCodec = Mpeg2AudioCodec.LPCM,
                mpeg2AudioChannels = AudioChannels.STEREO_2_0
            ),
            "1080p50 Archive De-interlace (bwdif)" to EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                tvStandard = TvStandard.PAL,
                deinterlaceFilter = DeinterlaceFilter.BWDIF,
                deinterlaceResolution = DeinterlaceResolution.FHD_1080P,
                h264Crf = 17
            )
        )
    }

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
                // Save Current Config as Custom Preset
                BroadcastSectionCard(
                    title = "Custom Presets",
                    icon = Icons.Outlined.Bookmarks,
                    accentColor = MaterialTheme.colorScheme.primary,
                    trailingBadge = "${state.customPresets.size} SAVED"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = presetName,
                            onValueChange = { presetName = it },
                            label = { Text("New preset name") },
                            placeholder = { Text("e.g., VHS PAL TFF Archive") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("custom_preset_name_input")
                        )
                        Button(
                            onClick = {
                                if (presetName.isNotBlank()) {
                                    onSavePreset(presetName)
                                    presetName = ""
                                }
                            },
                            enabled = presetName.isNotBlank(),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("save_preset_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Save", modifier = Modifier.padding(start = 6.dp))
                        }
                    }

                    if (state.customPresets.isEmpty()) {
                        Text(
                            text = "No custom presets saved yet. Configure Studio settings and save them here for one-tap recall.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.customPresets.forEach { preset ->
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(preset.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "${preset.config.mode.shortLabel} • ${preset.config.tvStandard.shortName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        FilledTonalButton(onClick = { onApplyPreset(preset) }) {
                                            Text("Apply")
                                        }
                                        IconButton(onClick = { onDeletePreset(preset.id) }) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = stringResource(R.string.cd_delete_item)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Broadcast Templates
                BroadcastSectionCard(
                    title = "Broadcast Quick Templates",
                    icon = Icons.Outlined.Bookmarks,
                    accentColor = MaterialTheme.colorScheme.secondary
                ) {
                    quickTemplates.forEach { (title, cfg) ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${cfg.mode.shortLabel} • ${cfg.tvStandard.shortName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(onClick = { onApplyBuiltInConfig(cfg, title) }) {
                                    Text("Load")
                                }
                            }
                        }
                    }
                }

                // Theme Switcher
                BroadcastSectionCard(
                    title = "Appearance",
                    icon = Icons.Outlined.DarkMode,
                    accentColor = MaterialTheme.colorScheme.tertiary
                ) {
                    ChipSelectorGroup(
                        label = "App Theme",
                        options = ThemePreference.entries,
                        selected = state.themePreference,
                        itemLabel = { it.label },
                        onSelect = onChangeTheme,
                        tagPrefix = "theme_pref"
                    )
                }

                // GNU GPL-3.0 License & Compliance Notice
                BroadcastSectionCard(
                    title = "GNU GPL-3.0 Notice & Open-Source Libraries",
                    icon = Icons.Outlined.Gavel,
                    accentColor = MaterialTheme.colorScheme.primary,
                    trailingBadge = "GPL-3.0"
                ) {
                    Text(
                        text = "FFmpeg Interlace Encoder — Application ID: com.csj486.ffmpeginterlacer",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Engine Runtime: ${state.engineStatus.ffmpegVersion} (${state.engineStatus.packageName})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "This application bundles com.antonkarpenko:ffmpeg-kit-full-gpl:2.2.3, which compiles FFmpeg together with GPL-licensed libraries including libx264, x265, and vid.stab. In accordance with the GNU General Public License version 3.0 (GPL-3.0), this application is distributed under GPL-3.0.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Text(
                            text = "GNU GENERAL PUBLIC LICENSE Version 3, 29 June 2007\n\n" +
                                "This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.\n\n" +
                                "This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.\n\n" +
                                "Corresponding source code and build scripts for this application and FFmpegKit (com.antonkarpenko:ffmpeg-kit-full-gpl) are available from the project repository under GPL-3.0 terms.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
