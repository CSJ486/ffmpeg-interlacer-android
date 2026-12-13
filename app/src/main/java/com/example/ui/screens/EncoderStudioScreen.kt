package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.MovieFilter
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.AacSampleRate
import com.example.engine.AspectRatio
import com.example.engine.AudioChannels
import com.example.engine.DeinterlaceFilter
import com.example.engine.DeinterlaceParity
import com.example.engine.DeinterlaceResolution
import com.example.engine.EncoderConfig
import com.example.engine.EncoderMode
import com.example.engine.FieldOrder
import com.example.engine.FilmCadenceOption
import com.example.engine.FlickerFilter
import com.example.engine.H264Encoder
import com.example.engine.H264RateControl
import com.example.engine.InterlacePreset
import com.example.engine.Mpeg2AudioCodec
import com.example.engine.Mpeg2Container
import com.example.engine.ScalingMode
import com.example.engine.TvStandard
import com.example.ui.components.BroadcastSectionCard
import com.example.ui.components.ChipSelectorGroup
import com.example.ui.components.CommandTerminalCard
import com.example.ui.components.DvdFitBarCard
import com.example.ui.components.FieldOrderScanlineGraphic
import com.example.ui.components.PreviewModeBanner
import com.example.ui.components.SourceAnalyzerCard
import com.example.viewmodel.EncoderUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EncoderStudioScreen(
    state: EncoderUiState,
    onPickSource: () -> Unit,
    onApplySuggested: () -> Unit,
    onUpdateConfig: ((EncoderConfig) -> EncoderConfig) -> Unit,
    onToggleCustomCommand: (Boolean) -> Unit,
    onUpdateCustomCommand: (String) -> Unit,
    onResetCustomCommand: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onEncodeNow: () -> Unit,
    onAddToQueue: () -> Unit,
    onRun10sTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config = state.config
    var trimStartInput by remember(config.trimStartSec) {
        mutableStateOf(config.trimStartSec?.toString().orEmpty())
    }
    var trimEndInput by remember(config.trimEndSec) {
        mutableStateOf(config.trimEndSec?.toString().orEmpty())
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
                PreviewModeBanner(status = state.engineStatus)

                // Mode 1 / Mode 2 Switcher
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("encoder_mode_selector")
                ) {
                    EncoderMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = EncoderMode.entries.size
                            ),
                            selected = config.mode == mode,
                            onClick = { onUpdateConfig { it.copy(mode = mode) } },
                            modifier = Modifier.testTag("mode_tab_$index")
                        ) {
                            Text(
                                text = mode.shortLabel,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                SourceAnalyzerCard(
                    selectedSourceName = state.selectedSourceName,
                    isAnalyzing = state.isAnalyzingSource,
                    analysisError = state.analysisError,
                    sourceInfo = state.sourceInfo,
                    suggestedSettings = state.suggestedSettings,
                    onPickSource = onPickSource,
                    onApplySuggested = onApplySuggested
                )
            }
        }

        // Mode-Specific Video & Audio Controls
        item {
            Column(
                modifier = Modifier.widthIn(max = 840.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (config.mode == EncoderMode.INTERLACE_MPEG2) {
                    Mode1InterlaceVideoCard(config = config, onUpdateConfig = onUpdateConfig)
                    Mode1InterlaceAudioCard(
                        config = config,
                        sourceAudioChannels = state.sourceInfo?.audioChannels ?: 2,
                        onUpdateConfig = onUpdateConfig
                    )
                } else {
                    Mode2DeinterlaceVideoCard(config = config, onUpdateConfig = onUpdateConfig)
                    Mode2DeinterlaceAudioCard(
                        config = config,
                        sourceAudioChannels = state.sourceInfo?.audioChannels ?: 2,
                        aacCapExplanation = state.builtCommand.aacCapExplanation,
                        onUpdateConfig = onUpdateConfig
                    )
                }
            }
        }

        // Post-processing & Trim Card
        item {
            Column(
                modifier = Modifier.widthIn(max = 840.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BroadcastSectionCard(
                    title = "Filters & Trim Range",
                    icon = Icons.Outlined.ContentCut,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    trailingBadge = if (config.trimStartSec != null || config.trimEndSec != null) "TRIMMED" else "FULL"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = config.enableDenoise,
                            onClick = { onUpdateConfig { it.copy(enableDenoise = !it.enableDenoise) } },
                            label = { Text("Denoise (hqdn3d)") },
                            modifier = Modifier.testTag("toggle_denoise")
                        )
                        FilterChip(
                            selected = config.enableSharpen,
                            onClick = { onUpdateConfig { it.copy(enableSharpen = !it.enableSharpen) } },
                            label = { Text("Sharpen (unsharp)") },
                            modifier = Modifier.testTag("toggle_sharpen")
                        )
                    }
                    FilterChip(
                        selected = config.enableLoudnorm,
                        onClick = { onUpdateConfig { it.copy(enableLoudnorm = !it.enableLoudnorm) } },
                        label = { Text("Loudness Normalize (EBU R128 loudnorm)") },
                        modifier = Modifier.testTag("toggle_loudnorm")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = trimStartInput,
                            onValueChange = { txt ->
                                trimStartInput = txt
                                onUpdateConfig { it.copy(trimStartSec = txt.toDoubleOrNull()?.takeIf { v -> v >= 0.0 }) }
                            },
                            label = { Text("Trim Start (sec)") },
                            placeholder = { Text("0.0") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("trim_start_input")
                        )
                        OutlinedTextField(
                            value = trimEndInput,
                            onValueChange = { txt ->
                                trimEndInput = txt
                                onUpdateConfig { it.copy(trimEndSec = txt.toDoubleOrNull()?.takeIf { v -> v > 0.0 }) }
                            },
                            label = { Text("Trim End (sec)") },
                            placeholder = { Text("End") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("trim_end_input")
                        )
                    }
                }

                DvdFitBarCard(
                    mode = config.mode,
                    built = state.builtCommand,
                    availableStorageBytes = state.availableStorageBytes
                )

                CommandTerminalCard(
                    generatedCommand = state.builtCommand.commandString,
                    isCustomCommandEnabled = state.isCustomCommandEnabled,
                    customCommandText = state.customCommandText,
                    onToggleEdit = onToggleCustomCommand,
                    onCustomCommandChange = onUpdateCustomCommand,
                    onResetCommand = onResetCustomCommand,
                    onCopyCommand = onCopyCommand
                )

                // Primary Actions
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onEncodeNow,
                        enabled = state.selectedSourceUri != null && !state.isEncoding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("encode_now_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (state.engineStatus.isPreviewMode) {
                                "Choose Output (Preview Mode)"
                            } else {
                                "Encode Now"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onAddToQueue,
                            enabled = state.selectedSourceUri != null,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("add_to_queue_button")
                        ) {
                            Icon(Icons.Filled.AddToQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Add to Queue", modifier = Modifier.padding(start = 6.dp))
                        }
                        OutlinedButton(
                            onClick = onRun10sTest,
                            enabled = state.selectedSourceUri != null && !state.isEncoding,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_10s_encode_button")
                        ) {
                            Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("10s Test Encode", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Mode1InterlaceVideoCard(
    config: EncoderConfig,
    onUpdateConfig: ((EncoderConfig) -> EncoderConfig) -> Unit
) {
    BroadcastSectionCard(
        title = "Mode 1: MPEG-2 Interlace Video",
        icon = Icons.Outlined.MovieFilter,
        accentColor = MaterialTheme.colorScheme.primary,
        trailingBadge = "-f ${config.interlacePreset.muxFormat}"
    ) {
        ChipSelectorGroup(
            label = "TV Broadcast Standard",
            options = TvStandard.entries,
            selected = config.tvStandard,
            itemLabel = { it.displayName },
            onSelect = { std -> onUpdateConfig { it.copy(tvStandard = std) } },
            tagPrefix = "m1_std"
        )

        ChipSelectorGroup(
            label = "Preset (DVD-Video / DVR)",
            options = InterlacePreset.entries,
            selected = config.interlacePreset,
            itemLabel = { it.label },
            onSelect = { preset ->
                onUpdateConfig {
                    it.copy(
                        interlacePreset = preset,
                        mpeg2VideoBitrateKbps = preset.defaultVideoBitrateKbps
                    )
                }
            },
            tagPrefix = "m1_preset"
        )

        if (config.interlacePreset == InterlacePreset.DVD_VIDEO) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Target Video Bitrate: ${config.mpeg2VideoBitrateKbps} kbps",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Slider(
                    value = config.mpeg2VideoBitrateKbps.toFloat(),
                    onValueChange = { v ->
                        val rounded = (v / 100f).roundToInt() * 100
                        onUpdateConfig { it.copy(mpeg2VideoBitrateKbps = rounded) }
                    },
                    valueRange = 1500f..9500f
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "VBV Maxrate Ceiling: ${config.mpeg2MaxrateKbps} kbps (bufsize 1835008)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Slider(
                value = config.mpeg2MaxrateKbps.toFloat(),
                onValueChange = { v ->
                    val rounded = (v / 100f).roundToInt() * 100
                    onUpdateConfig { it.copy(mpeg2MaxrateKbps = rounded.coerceIn(2000, 9800)) }
                },
                valueRange = 2500f..9800f
            )
        }

        ChipSelectorGroup(
            label = "Field Order (setfield=tff|bff)",
            options = FieldOrder.entries,
            selected = config.fieldOrder,
            itemLabel = { it.fullLabel },
            onSelect = { fo -> onUpdateConfig { it.copy(fieldOrder = fo) } },
            tagPrefix = "m1_field"
        )

        FieldOrderScanlineGraphic(fieldOrder = config.fieldOrder)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ChipSelectorGroup(
                label = "Aspect Ratio",
                options = AspectRatio.entries,
                selected = config.aspectRatio,
                itemLabel = { it.label },
                onSelect = { ar -> onUpdateConfig { it.copy(aspectRatio = ar) } },
                modifier = Modifier.weight(1f),
                tagPrefix = "m1_ar"
            )
            ChipSelectorGroup(
                label = "Container Extension",
                options = Mpeg2Container.entries,
                selected = config.mpeg2Container,
                itemLabel = { it.label },
                onSelect = { ext -> onUpdateConfig { it.copy(mpeg2Container = ext) } },
                modifier = Modifier.weight(1.3f),
                tagPrefix = "m1_ext"
            )
        }

        ChipSelectorGroup(
            label = "Aspect Framing",
            options = ScalingMode.entries,
            selected = config.scalingMode,
            itemLabel = { it.label },
            onSelect = { sm -> onUpdateConfig { it.copy(scalingMode = sm) } },
            tagPrefix = "m1_scale"
        )

        ChipSelectorGroup(
            label = "Interlace Flicker Filter",
            options = FlickerFilter.entries,
            selected = config.flickerFilter,
            itemLabel = { it.label },
            onSelect = { ff -> onUpdateConfig { it.copy(flickerFilter = ff) } },
            tagPrefix = "m1_flicker"
        )

        ChipSelectorGroup(
            label = "Progressive / Film Cadence Handling",
            options = FilmCadenceOption.entries,
            selected = config.filmCadenceOption,
            itemLabel = { it.label },
            onSelect = { opt -> onUpdateConfig { it.copy(filmCadenceOption = opt) } },
            tagPrefix = "m1_film"
        )

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Text(
                text = stringResource(R.string.dvd_stream_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}

@Composable
private fun Mode1InterlaceAudioCard(
    config: EncoderConfig,
    sourceAudioChannels: Int,
    onUpdateConfig: ((EncoderConfig) -> EncoderConfig) -> Unit
) {
    BroadcastSectionCard(
        title = "Mode 1: DVD / DVR Audio (48000 Hz)",
        icon = Icons.Outlined.AudioFile,
        accentColor = MaterialTheme.colorScheme.primary,
        trailingBadge = "48 kHz ONLY"
    ) {
        ChipSelectorGroup(
            label = "Audio Codec",
            options = Mpeg2AudioCodec.entries,
            selected = config.mpeg2AudioCodec,
            itemLabel = { it.label },
            onSelect = { codec ->
                onUpdateConfig {
                    it.copy(
                        mpeg2AudioCodec = codec,
                        mpeg2AudioChannels = if (codec == Mpeg2AudioCodec.LPCM) AudioChannels.STEREO_2_0 else it.mpeg2AudioChannels
                    )
                }
            },
            tagPrefix = "m1_acodec"
        )

        val channelOptions = if (config.mpeg2AudioCodec == Mpeg2AudioCodec.LPCM) {
            listOf(AudioChannels.STEREO_2_0)
        } else {
            AudioChannels.entries
        }
        ChipSelectorGroup(
            label = "Channel Layout",
            options = channelOptions,
            selected = if (config.mpeg2AudioCodec == Mpeg2AudioCodec.LPCM) AudioChannels.STEREO_2_0 else config.mpeg2AudioChannels,
            itemLabel = { it.label },
            onSelect = { ch -> onUpdateConfig { it.copy(mpeg2AudioChannels = ch) } },
            tagPrefix = "m1_ach"
        )

        if (config.mpeg2AudioCodec == Mpeg2AudioCodec.AC3) {
            val ac3Rates = listOf(192, 224, 256, 384, 448)
            ChipSelectorGroup(
                label = "AC-3 Bitrate (max 448k)",
                options = ac3Rates,
                selected = config.mpeg2Ac3BitrateKbps.coerceIn(192, 448),
                itemLabel = { "${it}k" },
                onSelect = { br -> onUpdateConfig { it.copy(mpeg2Ac3BitrateKbps = br) } },
                tagPrefix = "m1_ac3br"
            )
        } else if (config.mpeg2AudioCodec == Mpeg2AudioCodec.DTS) {
            val dtsRates = listOf(768, 1536)
            ChipSelectorGroup(
                label = "DTS Bitrate (dca -strict -2)",
                options = dtsRates,
                selected = if (config.mpeg2DtsBitrateKbps >= 1536) 1536 else 768,
                itemLabel = { "${it}k" },
                onSelect = { br -> onUpdateConfig { it.copy(mpeg2DtsBitrateKbps = br) } },
                tagPrefix = "m1_dtsbr"
            )
        } else {
            Text(
                text = "DVD LPCM: uncompressed 16-bit signed PCM (pcm_dvd, s16, 48 kHz, 2.0 stereo = 1536 kbps).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (config.mpeg2AudioChannels == AudioChannels.SURROUND_5_1 && config.mpeg2AudioCodec != Mpeg2AudioCodec.LPCM) {
            Text(
                text = if (sourceAudioChannels < 6) {
                    "Stereo -> 5.1 upmix active via surround=chl_out=5.1."
                } else {
                    "Source already has ${sourceAudioChannels}ch; preserving native 5.1 layout."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun Mode2DeinterlaceVideoCard(
    config: EncoderConfig,
    onUpdateConfig: ((EncoderConfig) -> EncoderConfig) -> Unit
) {
    BroadcastSectionCard(
        title = "Mode 2: H.264 De-interlace Video",
        icon = Icons.Outlined.Tune,
        accentColor = MaterialTheme.colorScheme.secondary,
        trailingBadge = "MP4 +faststart"
    ) {
        ChipSelectorGroup(
            label = "De-interlace Filter (Full Motion)",
            options = DeinterlaceFilter.entries,
            selected = config.deinterlaceFilter,
            itemLabel = { it.label },
            onSelect = { f -> onUpdateConfig { it.copy(deinterlaceFilter = f) } },
            tagPrefix = "m2_deint"
        )

        ChipSelectorGroup(
            label = "Field Parity",
            options = DeinterlaceParity.entries,
            selected = config.deinterlaceParity,
            itemLabel = { it.label },
            onSelect = { p -> onUpdateConfig { it.copy(deinterlaceParity = p) } },
            tagPrefix = "m2_parity"
        )

        ChipSelectorGroup(
            label = "Output Frame Rate (Full Motion)",
            options = TvStandard.entries,
            selected = config.tvStandard,
            itemLabel = { if (it == TvStandard.PAL) "PAL 50 fps" else "NTSC 59.94 fps" },
            onSelect = { std -> onUpdateConfig { it.copy(tvStandard = std) } },
            tagPrefix = "m2_fps"
        )

        ChipSelectorGroup(
            label = "Output Resolution (Square Pixels + Lanczos + Pad)",
            options = DeinterlaceResolution.entries,
            selected = config.deinterlaceResolution,
            itemLabel = { it.label },
            onSelect = { res ->
                onUpdateConfig {
                    it.copy(
                        deinterlaceResolution = res,
                        h264BitrateKbps = res.defaultBitrateKbps
                    )
                }
            },
            tagPrefix = "m2_res"
        )

        ChipSelectorGroup(
            label = "H.264 Encoder",
            options = H264Encoder.entries,
            selected = config.h264Encoder,
            itemLabel = { it.label },
            onSelect = { enc -> onUpdateConfig { it.copy(h264Encoder = enc) } },
            tagPrefix = "m2_enc"
        )

        if (config.h264Encoder == H264Encoder.LIBX264) {
            ChipSelectorGroup(
                label = "Rate Control",
                options = H264RateControl.entries,
                selected = config.h264RateControl,
                itemLabel = { it.label },
                onSelect = { rc -> onUpdateConfig { it.copy(h264RateControl = rc) } },
                tagPrefix = "m2_rc"
            )
            if (config.h264RateControl == H264RateControl.CRF) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "CRF Quality: ${config.h264Crf} (lower = higher quality)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = config.h264Crf.toFloat(),
                        onValueChange = { v -> onUpdateConfig { it.copy(h264Crf = v.roundToInt()) } },
                        valueRange = 14f..28f
                    )
                }
            }
            val presets = listOf("ultrafast", "veryfast", "fast", "medium", "slow")
            ChipSelectorGroup(
                label = "x264 Preset",
                options = presets,
                selected = config.h264Preset,
                itemLabel = { it },
                onSelect = { p -> onUpdateConfig { it.copy(h264Preset = p) } },
                tagPrefix = "m2_x264p"
            )
        }

        if (config.h264Encoder == H264Encoder.MEDIACODEC || config.h264RateControl == H264RateControl.BITRATE) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Target Video Bitrate: ${config.h264BitrateKbps} kbps",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = config.h264BitrateKbps.toFloat().coerceIn(2000f, 50000f),
                    onValueChange = { v ->
                        val rounded = (v / 500f).roundToInt() * 500
                        onUpdateConfig { it.copy(h264BitrateKbps = rounded) }
                    },
                    valueRange = 2000f..50000f
                )
            }
        }
    }
}

@Composable
private fun Mode2DeinterlaceAudioCard(
    config: EncoderConfig,
    sourceAudioChannels: Int,
    aacCapExplanation: String?,
    onUpdateConfig: ((EncoderConfig) -> EncoderConfig) -> Unit
) {
    BroadcastSectionCard(
        title = "Mode 2: AAC Audio",
        icon = Icons.Outlined.AudioFile,
        accentColor = MaterialTheme.colorScheme.secondary,
        trailingBadge = "${config.aacSampleRate.label} AAC"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ChipSelectorGroup(
                label = "Channels",
                options = AudioChannels.entries,
                selected = config.aacChannels,
                itemLabel = { it.label },
                onSelect = { ch -> onUpdateConfig { it.copy(aacChannels = ch) } },
                modifier = Modifier.weight(1f),
                tagPrefix = "m2_ach"
            )
            ChipSelectorGroup(
                label = "Sample Rate",
                options = AacSampleRate.entries,
                selected = config.aacSampleRate,
                itemLabel = { it.label },
                onSelect = { sr -> onUpdateConfig { it.copy(aacSampleRate = sr) } },
                modifier = Modifier.weight(1f),
                tagPrefix = "m2_asr"
            )
        }

        val aacBitrates = listOf(192, 256, 384, 512, 576, 640)
        ChipSelectorGroup(
            label = "AAC Bitrate (640k default)",
            options = aacBitrates,
            selected = config.aacBitrateKbps,
            itemLabel = { "${it}k" },
            onSelect = { br -> onUpdateConfig { it.copy(aacBitrateKbps = br) } },
            tagPrefix = "m2_abr"
        )

        AnimatedVisibility(visible = aacCapExplanation != null) {
            aacCapExplanation?.let { explanation ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        if (config.aacChannels == AudioChannels.SURROUND_5_1) {
            Text(
                text = if (sourceAudioChannels < 6) {
                    "Stereo -> 5.1 upmix active via surround=chl_out=5.1."
                } else {
                    "Preserving existing ${sourceAudioChannels}ch surround layout."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}
