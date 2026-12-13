package com.example.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure Kotlin FFmpeg command generator for Mode 1 (MPEG-2 Interlace / DVD & DVR)
 * and Mode 2 (H.264 De-interlace), plus analysis, preview, and field-viewer pipelines.
 */
class FFmpegCommandBuilder {

    companion object {
        const val DVD_MAX_COMBINED_KBPS = 10080
        const val DVD_MUX_RESERVE_KBPS = 80
        const val DVD_MAX_VIDEO_MAXRATE_KBPS = 9800
        const val DVD_BUFSIZE_BYTES = 1835008
        const val DVD_AUDIO_SAMPLE_RATE = 48000
        const val AC3_MAX_BITRATE_KBPS = 448
        const val LPCM_16BIT_STEREO_48K_KBPS = 1536
        const val AAC_STEREO_48KHZ_MAX_KBPS = 576
        const val DVD5_CAPACITY_BYTES = 4_700_000_000L
        const val DVD9_CAPACITY_BYTES = 8_540_000_000L

        const val AAC_STEREO_48K_EXPLANATION =
            "AAC-LC limits each channel to 6144 bits per 1024-sample frame (288 kbps/ch at 48 kHz). " +
                "For 2.0 stereo at 48 kHz, the maximum spec-compliant bitrate is capped at 576 kbps " +
                "(switch to 96 kHz or 5.1 surround to allow 640 kbps)."
    }

    fun buildCommand(
        inputPath: String,
        outputPath: String,
        config: EncoderConfig,
        sourceInfo: SourceMediaInfo? = null
    ): BuiltCommandResult {
        return when (config.mode) {
            EncoderMode.INTERLACE_MPEG2 -> buildInterlaceMpeg2Command(inputPath, outputPath, config, sourceInfo)
            EncoderMode.DEINTERLACE_H264 -> buildDeinterlaceH264Command(inputPath, outputPath, config, sourceInfo)
        }
    }

    private fun buildInterlaceMpeg2Command(
        inputPath: String,
        outputPath: String,
        config: EncoderConfig,
        sourceInfo: SourceMediaInfo?
    ): BuiltCommandResult {
        val warnings = mutableListOf<String>()
        val std = config.tvStandard
        val preset = config.interlacePreset
        val sourceInterlaced = sourceInfo?.isInterlaced == true
        val sourceFps = sourceInfo?.fps?.takeIf { it > 0.0 } ?: std.interlacedFrameRate
        val sourceAudioChannels = sourceInfo?.audioChannels?.takeIf { it > 0 } ?: 2

        val targetWidth = if (preset.isHalfD1) std.halfD1Width else std.fullD1Width
        val targetHeight = std.height

        // Resolve audio codec, channels & bitrate (Mode 1 strictly 48000 Hz)
        val effectiveAudioChannels: AudioChannels
        val effectiveAudioBitrateKbps: Int
        when (config.mpeg2AudioCodec) {
            Mpeg2AudioCodec.AC3 -> {
                effectiveAudioChannels = config.mpeg2AudioChannels
                effectiveAudioBitrateKbps = config.mpeg2Ac3BitrateKbps.coerceIn(128, AC3_MAX_BITRATE_KBPS)
                if (config.mpeg2Ac3BitrateKbps > AC3_MAX_BITRATE_KBPS) {
                    warnings.add("AC-3 bitrate capped at ${AC3_MAX_BITRATE_KBPS}k per DVD-Video specification.")
                }
            }
            Mpeg2AudioCodec.LPCM -> {
                effectiveAudioChannels = AudioChannels.STEREO_2_0
                effectiveAudioBitrateKbps = LPCM_16BIT_STEREO_48K_KBPS
                if (config.mpeg2AudioChannels == AudioChannels.SURROUND_5_1) {
                    warnings.add("DVD LPCM (pcm_dvd, 16-bit 48 kHz) is limited to 2.0 stereo; channels set to 2.0.")
                }
            }
            Mpeg2AudioCodec.DTS -> {
                effectiveAudioChannels = config.mpeg2AudioChannels
                effectiveAudioBitrateKbps = if (config.mpeg2DtsBitrateKbps >= 1536) 1536 else 768
            }
        }

        // Auto-limit video bitrate & maxrate so video + audio strictly stays under 10.08 Mbps
        val maxCombinedVideoBudget = min(
            DVD_MAX_VIDEO_MAXRATE_KBPS,
            DVD_MAX_COMBINED_KBPS - DVD_MUX_RESERVE_KBPS - effectiveAudioBitrateKbps
        ).coerceAtLeast(500)

        val requestedVideoBitrate = if (preset == InterlacePreset.DVD_VIDEO) {
            config.mpeg2VideoBitrateKbps.coerceIn(1000, DVD_MAX_VIDEO_MAXRATE_KBPS)
        } else {
            preset.defaultVideoBitrateKbps
        }
        val requestedMaxrate = config.mpeg2MaxrateKbps.coerceIn(requestedVideoBitrate, DVD_MAX_VIDEO_MAXRATE_KBPS)

        val effectiveVideoBitrate = min(requestedVideoBitrate, maxCombinedVideoBudget)
        val effectiveMaxrate = min(requestedMaxrate, maxCombinedVideoBudget).coerceAtLeast(effectiveVideoBitrate)
        val bitrateAutoLimited =
            effectiveVideoBitrate < requestedVideoBitrate || effectiveMaxrate < requestedMaxrate

        if (bitrateAutoLimited) {
            warnings.add(
                "Auto-limited video bitrate to ${effectiveVideoBitrate}k (maxrate ${effectiveMaxrate}k) " +
                    "so video + ${effectiveAudioBitrateKbps}k audio stays under 10.08 Mbps."
            )
        }

        // Build Mode 1 video filter chain in strict broadcast order:
        // (yadif=mode=send_field if source is interlaced) > [denoise/sharpen] > scale/pad(or crop)
        // > [low-fps tinterlace=mode=interlacex2 OR film cadence] > fps=50 or 60000/1001 > tinterlace > setfield
        val vf = mutableListOf<String>()

        if (sourceInterlaced) {
            val parity = sourceInfo?.detectedFieldOrder?.setfieldValue ?: "auto"
            vf.add("yadif=mode=send_field:parity=$parity")
        }

        if (config.enableDenoise) {
            vf.add("hqdn3d=1.5:1.5:6:6")
        }
        if (config.enableSharpen) {
            vf.add("unsharp=5:5:0.8:5:5:0.0")
        }

        // Aspect ratio scaling/padding/cropping into DVD resolution with exact DAR
        vf.addAll(
            buildMpeg2ScaleFilters(
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                aspectRatio = config.aspectRatio,
                scalingMode = config.scalingMode
            )
        )

        val effectiveFpsAfterDeint = if (sourceInterlaced) sourceFps * 2.0 else sourceFps
        val isLowFps = effectiveFpsAfterDeint < (std.fieldRate - 0.5)
        var lowFpsDoublingApplied = false
        var palSpeedupApplied = false

        val filmOption = if (sourceInterlaced) FilmCadenceOption.AUTO_INTERLACEX2 else config.filmCadenceOption

        when (filmOption) {
            FilmCadenceOption.PSF_25P -> {
                if (std != TvStandard.PAL) {
                    warnings.add("PsF 25p is intended for PAL 576i; applying PAL 25 fps PsF cadence.")
                }
                vf.add("fps=25")
                vf.add("setfield=${config.fieldOrder.setfieldValue}")
            }
            FilmCadenceOption.PAL_SPEEDUP_4PCT -> {
                if (std != TvStandard.PAL) {
                    warnings.add("4% speed-up is intended for 24p to PAL 576i; applying 25/24 speed-up.")
                }
                palSpeedupApplied = true
                vf.add("setpts=24/25*PTS")
                vf.add("fps=25")
                vf.add("setfield=${config.fieldOrder.setfieldValue}")
            }
            FilmCadenceOption.TELECINE_32_PULLDOWN -> {
                if (std != TvStandard.NTSC) {
                    warnings.add("3:2 pulldown (telecine) is intended for 23.976p to NTSC 480i.")
                }
                vf.add("fps=24000/1001")
                vf.add("telecine=first_field=${config.fieldOrder.telecineFirstField}:pattern=23")
                vf.add("setfield=${config.fieldOrder.setfieldValue}")
            }
            FilmCadenceOption.AUTO_INTERLACEX2 -> {
                if (isLowFps) {
                    lowFpsDoublingApplied = true
                    vf.add("tinterlace=mode=interlacex2")
                    warnings.add(
                        String.format(
                            Locale.US,
                            "Low source rate (%.2f fps < %.2f): applied tinterlace=mode=interlacex2 before interleaving.",
                            effectiveFpsAfterDeint,
                            std.fieldRate
                        )
                    )
                }
                vf.add("fps=${std.fieldFpsExpr}")
                val flickerFlag = config.flickerFilter.tinterlaceFlag
                val tinterlaceFilter = if (flickerFlag != null) {
                    "tinterlace=mode=${config.fieldOrder.tinterlaceMode}:flags=$flickerFlag"
                } else {
                    "tinterlace=mode=${config.fieldOrder.tinterlaceMode}"
                }
                vf.add(tinterlaceFilter)
                vf.add("setfield=${config.fieldOrder.setfieldValue}")
            }
        }

        // Build Mode 1 audio filter chain
        val af = mutableListOf<String>()
        if (palSpeedupApplied) {
            af.add("atempo=25/24")
        }
        val stereoTo51Upmix = effectiveAudioChannels == AudioChannels.SURROUND_5_1 && sourceAudioChannels < 6
        if (stereoTo51Upmix) {
            af.add("surround=chl_out=5.1")
        }
        if (config.enableLoudnorm) {
            af.add("loudnorm=I=-16:TP=-1.5:LRA=11")
        }

        val vfChain = vf.joinToString(",")
        val afChain = af.takeIf { it.isNotEmpty() }?.joinToString(",")

        val args = mutableListOf<String>()
        args.add("-y")
        appendTrimAndInput(args, inputPath, config)

        args.addAll(listOf("-vf", vfChain))
        args.addAll(
            listOf(
                "-c:v", "mpeg2video",
                "-pix_fmt", "yuv420p",
                "-flags", "+ildct+ilme",
                "-alternate_scan", "1",
                "-g", std.gopSize.toString(),
                "-bf", "2",
                "-aspect", config.aspectRatio.ffmpegAspect,
                "-b:v", "${effectiveVideoBitrate}k",
                "-maxrate", "${effectiveMaxrate}k",
                "-bufsize", DVD_BUFSIZE_BYTES.toString()
            )
        )

        if (afChain != null) {
            args.addAll(listOf("-af", afChain))
        }

        when (config.mpeg2AudioCodec) {
            Mpeg2AudioCodec.AC3 -> {
                args.addAll(
                    listOf(
                        "-c:a", "ac3",
                        "-ar", DVD_AUDIO_SAMPLE_RATE.toString(),
                        "-ac", effectiveAudioChannels.count.toString(),
                        "-b:a", "${effectiveAudioBitrateKbps}k"
                    )
                )
            }
            Mpeg2AudioCodec.LPCM -> {
                args.addAll(
                    listOf(
                        "-c:a", "pcm_dvd",
                        "-sample_fmt", "s16",
                        "-ar", DVD_AUDIO_SAMPLE_RATE.toString(),
                        "-ac", "2"
                    )
                )
            }
            Mpeg2AudioCodec.DTS -> {
                args.addAll(
                    listOf(
                        "-c:a", "dca",
                        "-strict", "-2",
                        "-ar", DVD_AUDIO_SAMPLE_RATE.toString(),
                        "-ac", effectiveAudioChannels.count.toString(),
                        "-b:a", "${effectiveAudioBitrateKbps}k"
                    )
                )
            }
        }

        // Always force -f dvd (DVD-Video) or -f vob (DVR) so .mpg/.mpeg never become MPEG-1
        args.addAll(listOf("-f", preset.muxFormat))
        args.add(outputPath)

        val effectiveDurationSec = computeEffectiveDuration(sourceInfo?.durationSec ?: 60.0, config)
        val totalBitrateKbps = effectiveVideoBitrate + effectiveAudioBitrateKbps
        val estimatedBytes = estimateFileSizeBytes(
            totalBitrateKbps = totalBitrateKbps,
            durationSec = effectiveDurationSec,
            overheadFactor = 1.03
        )

        return BuiltCommandResult(
            arguments = args,
            commandString = formatCommandForDisplay(args),
            videoFilterChain = vfChain,
            audioFilterChain = afChain,
            effectiveVideoBitrateKbps = effectiveVideoBitrate,
            effectiveMaxrateKbps = effectiveMaxrate,
            effectiveAudioBitrateKbps = effectiveAudioBitrateKbps,
            effectiveAudioChannels = effectiveAudioChannels,
            totalBitrateKbps = totalBitrateKbps,
            bitrateAutoLimited = bitrateAutoLimited,
            aacBitrateCapped = false,
            aacCapExplanation = null,
            lowFrameRateDoublingApplied = lowFpsDoublingApplied,
            stereoTo51UpmixApplied = stereoTo51Upmix,
            estimatedSizeBytes = estimatedBytes,
            dvd5UsageRatio = (estimatedBytes.toDouble() / DVD5_CAPACITY_BYTES.toDouble()).toFloat(),
            dvd9UsageRatio = (estimatedBytes.toDouble() / DVD9_CAPACITY_BYTES.toDouble()).toFloat(),
            warnings = warnings
        )
    }

    private fun buildDeinterlaceH264Command(
        inputPath: String,
        outputPath: String,
        config: EncoderConfig,
        sourceInfo: SourceMediaInfo?
    ): BuiltCommandResult {
        val warnings = mutableListOf<String>()
        val std = config.tvStandard
        val res = config.deinterlaceResolution
        val sourceInterlaced = sourceInfo?.isInterlaced ?: true
        val sourceFps = sourceInfo?.fps?.takeIf { it > 0.0 } ?: std.interlacedFrameRate
        val sourceAudioChannels = sourceInfo?.audioChannels?.takeIf { it > 0 } ?: 2

        val vf = mutableListOf<String>()

        // Step 1: De-interlacing filter (full motion field-rate)
        val deintFilter = when (config.deinterlaceFilter) {
            DeinterlaceFilter.YADIF_SEND_FIELD ->
                "yadif=mode=send_field:parity=${config.deinterlaceParity.filterName}"
            DeinterlaceFilter.YADIF_BASIC -> {
                when (config.deinterlaceParity) {
                    DeinterlaceParity.AUTO -> "yadif=1"
                    DeinterlaceParity.TFF -> "yadif=1:0"
                    DeinterlaceParity.BFF -> "yadif=1:1"
                }
            }
            DeinterlaceFilter.BWDIF ->
                "bwdif=mode=send_field:parity=${config.deinterlaceParity.filterName}"
        }
        vf.add(deintFilter)

        // Optional video post-processing
        if (config.enableDenoise) {
            vf.add("hqdn3d=1.5:1.5:6:6")
        }
        if (config.enableSharpen) {
            vf.add("unsharp=5:5:0.8:5:5:0.0")
        }

        // Convert anamorphic sources to square pixels, keep aspect ratio with padding, lanczos scaling
        vf.add("scale=trunc(iw*sar/2)*2:ih:flags=lanczos")
        vf.add("setsar=1")
        vf.add("scale=${res.width}:${res.height}:force_original_aspect_ratio=decrease:flags=lanczos")
        vf.add("pad=${res.width}:${res.height}:(ow-iw)/2:(oh-ih)/2:black")
        vf.add("setsar=1")

        // Low frame rate rule after de-interlacing:
        // If frame rate after de-interlacing is below 50/59.94, double with tinterlace=mode=interlacex2,
        // clean combed in-between frames with yadif=mode=send_frame:deint=interlaced, then fps=
        val effectiveFpsAfterDeint = if (sourceInterlaced) sourceFps * 2.0 else sourceFps
        val isLowFps = effectiveFpsAfterDeint < (std.fieldRate - 0.5)
        var lowFpsDoublingApplied = false

        if (isLowFps) {
            lowFpsDoublingApplied = true
            vf.add("tinterlace=mode=interlacex2")
            vf.add("yadif=mode=send_frame:deint=interlaced")
            warnings.add(
                String.format(
                    Locale.US,
                    "Low rate (%.2f fps < %.2f): applied tinterlace=mode=interlacex2 followed by yadif=mode=send_frame:deint=interlaced.",
                    effectiveFpsAfterDeint,
                    std.fieldRate
                )
            )
        }
        vf.add("fps=${std.fieldFpsExpr}")

        // Audio: AAC, 2.0 or 5.1 (surround=chl_out=5.1 upmix if source < 6ch), 48000 or 96000 Hz, 640k default.
        // Cap stereo @ 48 kHz at 576k and explain why.
        val requestedAudioKbps = config.aacBitrateKbps.coerceIn(128, 640)
        val aacCapped = config.aacChannels == AudioChannels.STEREO_2_0 &&
            config.aacSampleRate == AacSampleRate.HZ_48000 &&
            requestedAudioKbps > AAC_STEREO_48KHZ_MAX_KBPS

        val effectiveAudioBitrateKbps = if (aacCapped) AAC_STEREO_48KHZ_MAX_KBPS else requestedAudioKbps
        val aacCapExplanation = if (aacCapped) AAC_STEREO_48K_EXPLANATION else null
        if (aacCapped) {
            warnings.add(AAC_STEREO_48K_EXPLANATION)
        }

        val af = mutableListOf<String>()
        val stereoTo51Upmix = config.aacChannels == AudioChannels.SURROUND_5_1 && sourceAudioChannels < 6
        if (stereoTo51Upmix) {
            af.add("surround=chl_out=5.1")
        }
        if (config.enableLoudnorm) {
            af.add("loudnorm=I=-16:TP=-1.5:LRA=11")
        }

        val vfChain = vf.joinToString(",")
        val afChain = af.takeIf { it.isNotEmpty() }?.joinToString(",")

        val args = mutableListOf<String>()
        args.add("-y")
        appendTrimAndInput(args, inputPath, config)
        args.addAll(listOf("-vf", vfChain))

        val effectiveVideoBitrateEstimateKbps: Int
        when (config.h264Encoder) {
            H264Encoder.LIBX264 -> {
                args.addAll(listOf("-c:v", "libx264", "-preset", config.h264Preset, "-pix_fmt", "yuv420p"))
                when (config.h264RateControl) {
                    H264RateControl.CRF -> {
                        val crf = config.h264Crf.coerceIn(12, 32)
                        args.addAll(listOf("-crf", crf.toString()))
                        effectiveVideoBitrateEstimateKbps = estimateCrfBitrateKbps(res, crf)
                    }
                    H264RateControl.BITRATE -> {
                        val br = config.h264BitrateKbps.coerceIn(1500, 80000)
                        args.addAll(listOf("-b:v", "${br}k"))
                        effectiveVideoBitrateEstimateKbps = br
                    }
                }
            }
            H264Encoder.MEDIACODEC -> {
                val br = if (config.h264RateControl == H264RateControl.BITRATE) {
                    config.h264BitrateKbps.coerceIn(1500, 80000)
                } else {
                    res.defaultBitrateKbps
                }
                args.addAll(listOf("-c:v", "h264_mediacodec", "-pix_fmt", "yuv420p", "-b:v", "${br}k"))
                effectiveVideoBitrateEstimateKbps = br
                if (config.h264RateControl == H264RateControl.CRF) {
                    warnings.add("h264_mediacodec uses bitrate mode; automatically targeting ${br}k for ${res.label}.")
                }
            }
        }

        if (afChain != null) {
            args.addAll(listOf("-af", afChain))
        }

        args.addAll(
            listOf(
                "-c:a", "aac",
                "-ar", config.aacSampleRate.hz.toString(),
                "-ac", config.aacChannels.count.toString(),
                "-b:a", "${effectiveAudioBitrateKbps}k",
                "-movflags", "+faststart",
                "-f", "mp4",
                outputPath
            )
        )

        val effectiveDurationSec = computeEffectiveDuration(sourceInfo?.durationSec ?: 60.0, config)
        val totalBitrateKbps = effectiveVideoBitrateEstimateKbps + effectiveAudioBitrateKbps
        val estimatedBytes = estimateFileSizeBytes(
            totalBitrateKbps = totalBitrateKbps,
            durationSec = effectiveDurationSec,
            overheadFactor = 1.015
        )

        return BuiltCommandResult(
            arguments = args,
            commandString = formatCommandForDisplay(args),
            videoFilterChain = vfChain,
            audioFilterChain = afChain,
            effectiveVideoBitrateKbps = effectiveVideoBitrateEstimateKbps,
            effectiveMaxrateKbps = null,
            effectiveAudioBitrateKbps = effectiveAudioBitrateKbps,
            effectiveAudioChannels = config.aacChannels,
            totalBitrateKbps = totalBitrateKbps,
            bitrateAutoLimited = false,
            aacBitrateCapped = aacCapped,
            aacCapExplanation = aacCapExplanation,
            lowFrameRateDoublingApplied = lowFpsDoublingApplied,
            stereoTo51UpmixApplied = stereoTo51Upmix,
            estimatedSizeBytes = estimatedBytes,
            dvd5UsageRatio = (estimatedBytes.toDouble() / DVD5_CAPACITY_BYTES.toDouble()).toFloat(),
            dvd9UsageRatio = (estimatedBytes.toDouble() / DVD9_CAPACITY_BYTES.toDouble()).toFloat(),
            warnings = warnings
        )
    }

    private fun buildMpeg2ScaleFilters(
        targetWidth: Int,
        targetHeight: Int,
        aspectRatio: AspectRatio,
        scalingMode: ScalingMode
    ): List<String> {
        val refWidth = roundToEven(targetHeight.toDouble() * aspectRatio.num / aspectRatio.den)
        val refHeight = targetHeight
        return when (scalingMode) {
            ScalingMode.LETTERBOX, ScalingMode.PILLARBOX -> listOf(
                "scale=trunc(iw*sar/2)*2:ih:flags=lanczos",
                "setsar=1",
                "scale=$refWidth:$refHeight:force_original_aspect_ratio=decrease:flags=lanczos",
                "pad=$refWidth:$refHeight:(ow-iw)/2:(oh-ih)/2:black",
                "scale=$targetWidth:$targetHeight:flags=lanczos",
                "setdar=${aspectRatio.darExpr}"
            )
            ScalingMode.CROP -> listOf(
                "scale=trunc(iw*sar/2)*2:ih:flags=lanczos",
                "setsar=1",
                "scale=$refWidth:$refHeight:force_original_aspect_ratio=increase:flags=lanczos",
                "crop=$refWidth:$refHeight",
                "scale=$targetWidth:$targetHeight:flags=lanczos",
                "setdar=${aspectRatio.darExpr}"
            )
        }
    }

    private fun appendTrimAndInput(
        args: MutableList<String>,
        inputPath: String,
        config: EncoderConfig
    ) {
        val start = config.trimStartSec?.takeIf { it > 0.0 }
        val end = config.trimEndSec?.takeIf { it > (start ?: 0.0) }
        if (start != null) {
            args.addAll(listOf("-ss", formatSeconds(start)))
        }
        args.addAll(listOf("-i", inputPath))
        val trimDuration = if (end != null) end - (start ?: 0.0) else null
        val finalDuration = when {
            config.testEncode10s && trimDuration != null -> min(10.0, trimDuration)
            config.testEncode10s -> 10.0
            else -> trimDuration
        }
        if (finalDuration != null && finalDuration > 0.0) {
            args.addAll(listOf("-t", formatSeconds(finalDuration)))
        }
    }

    fun buildIdetAnalysisCommand(inputPath: String, framesToScan: Int = 250): List<String> {
        return listOf(
            "-hide_banner",
            "-i", inputPath,
            "-vf", "idet",
            "-frames:v", framesToScan.coerceIn(30, 1000).toString(),
            "-an",
            "-f", "null",
            "-"
        )
    }

    fun buildBeforePreviewFrameCommand(
        inputPath: String,
        outputPngPath: String,
        timestampSec: Double
    ): List<String> {
        return listOf(
            "-y",
            "-ss", formatSeconds(max(0.0, timestampSec)),
            "-i", inputPath,
            "-frames:v", "1",
            "-vf", "scale=min(960\\,iw):-2:flags=lanczos",
            outputPngPath
        )
    }

    fun buildAfterPreviewFrameCommand(
        inputPath: String,
        outputPngPath: String,
        timestampSec: Double,
        config: EncoderConfig,
        sourceInfo: SourceMediaInfo?
    ): List<String> {
        val built = buildCommand(inputPath, "preview_out", config.copy(testEncode10s = false), sourceInfo)
        val previewFilter = "${built.videoFilterChain},scale=min(960\\,iw):-2:flags=lanczos"
        return listOf(
            "-y",
            "-ss", formatSeconds(max(0.0, timestampSec)),
            "-i", inputPath,
            "-vf", previewFilter,
            "-frames:v", "1",
            outputPngPath
        )
    }

    fun buildFieldViewerCommands(
        inputPath: String,
        topFieldPngPath: String,
        bottomFieldPngPath: String,
        timestampSec: Double
    ): Pair<List<String>, List<String>> {
        val ts = formatSeconds(max(0.0, timestampSec))
        val topArgs = listOf(
            "-y",
            "-ss", ts,
            "-i", inputPath,
            "-vf", "separatefields,select=eq(mod(n\\,2)\\,0),scale=iw:ih*2:flags=neighbor",
            "-frames:v", "1",
            topFieldPngPath
        )
        val bottomArgs = listOf(
            "-y",
            "-ss", ts,
            "-i", inputPath,
            "-vf", "separatefields,select=eq(mod(n\\,2)\\,1),scale=iw:ih*2:flags=neighbor",
            "-frames:v", "1",
            bottomFieldPngPath
        )
        return topArgs to bottomArgs
    }

    fun suggestSettings(source: SourceMediaInfo): SuggestedSettings {
        val isPalLikely = abs(source.fps - 25.0) < 0.8 ||
            abs(source.fps - 50.0) < 1.0 ||
            source.height == 576
        val tvStandard = if (isPalLikely) TvStandard.PAL else TvStandard.NTSC

        val fieldOrder = source.detectedFieldOrder ?: FieldOrder.TFF
        val deintParity = when (source.detectedFieldOrder) {
            FieldOrder.TFF -> DeinterlaceParity.TFF
            FieldOrder.BFF -> DeinterlaceParity.BFF
            null -> DeinterlaceParity.AUTO
        }

        val displayRatio = parseRatio(source.dar) ?: (source.width.toDouble() / max(1, source.height).toDouble())
        val aspectRatio = if (displayRatio >= 1.55) AspectRatio.RATIO_16_9 else AspectRatio.RATIO_4_3

        val filmCadence = when {
            source.isInterlaced -> FilmCadenceOption.AUTO_INTERLACEX2
            abs(source.fps - 23.976) < 0.15 && tvStandard == TvStandard.NTSC -> FilmCadenceOption.TELECINE_32_PULLDOWN
            abs(source.fps - 24.0) < 0.15 && tvStandard == TvStandard.PAL -> FilmCadenceOption.PAL_SPEEDUP_4PCT
            abs(source.fps - 25.0) < 0.15 && tvStandard == TvStandard.PAL -> FilmCadenceOption.PSF_25P
            else -> FilmCadenceOption.AUTO_INTERLACEX2
        }

        val recommendedMode = if (source.isInterlaced) {
            EncoderMode.DEINTERLACE_H264
        } else {
            EncoderMode.INTERLACE_MPEG2
        }

        val summary = buildString {
            append(if (source.isInterlaced) "Interlaced (${fieldOrder.shortLabel})" else "Progressive")
            append(" • ${source.width}x${source.height} @ ${String.format(Locale.US, "%.2f", source.fps)} fps")
            append(" -> Suggests ${recommendedMode.shortLabel} (${tvStandard.shortName}, ${aspectRatio.label}")
            if (recommendedMode == EncoderMode.INTERLACE_MPEG2 && filmCadence != FilmCadenceOption.AUTO_INTERLACEX2) {
                append(", ${filmCadence.label}")
            }
            append(")")
        }

        return SuggestedSettings(
            recommendedMode = recommendedMode,
            tvStandard = tvStandard,
            fieldOrder = fieldOrder,
            deinterlaceParity = deintParity,
            aspectRatio = aspectRatio,
            filmCadenceOption = filmCadence,
            summary = summary
        )
    }

    fun parseCommandString(command: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escape = false

        val trimmed = command.trim().removePrefix("ffmpeg ").trim()
        for (c in trimmed) {
            when {
                escape -> {
                    current.append(c)
                    escape = false
                }
                c == '\\' && !inSingle -> escape = true
                c == '\'' && !inDouble -> inSingle = !inSingle
                c == '"' && !inSingle -> inDouble = !inDouble
                c.isWhitespace() && !inSingle && !inDouble -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(c)
            }
        }
        if (current.isNotEmpty()) {
            tokens.add(current.toString())
        }
        return tokens
    }

    fun formatCommandForDisplay(args: List<String>): String {
        return buildString {
            append("ffmpeg")
            for (arg in args) {
                append(' ')
                if (arg.any { it.isWhitespace() || it in setOf(';', '&', '|', '(', ')', '$', '\'', '"') }) {
                    append('"')
                    append(arg.replace("\"", "\\\""))
                    append('"')
                } else {
                    append(arg)
                }
            }
        }
    }

    fun computeEffectiveDuration(sourceDurationSec: Double, config: EncoderConfig): Double {
        val baseDuration = sourceDurationSec.coerceAtLeast(1.0)
        val start = config.trimStartSec?.coerceIn(0.0, baseDuration) ?: 0.0
        val end = config.trimEndSec?.takeIf { it > start }?.coerceAtMost(baseDuration) ?: baseDuration
        val trimmed = (end - start).coerceAtLeast(1.0)
        return if (config.testEncode10s) min(10.0, trimmed) else trimmed
    }

    fun estimateFileSizeBytes(
        totalBitrateKbps: Int,
        durationSec: Double,
        overheadFactor: Double = 1.03
    ): Long {
        val bytesPerSec = (totalBitrateKbps.toDouble() * 1000.0) / 8.0
        return (bytesPerSec * durationSec.coerceAtLeast(1.0) * overheadFactor).roundToLong()
    }

    private fun estimateCrfBitrateKbps(res: DeinterlaceResolution, crf: Int): Int {
        // Empirical bitrate approximation for 50/59.94p H.264 CRF encoding (every +6 CRF ~ halves bitrate)
        val factor = Math.pow(2.0, (18.0 - crf) / 6.0)
        return (res.defaultBitrateKbps * factor).roundToInt().coerceIn(800, 80000)
    }

    private fun formatSeconds(sec: Double): String {
        return String.format(Locale.US, "%.3f", sec).trimEnd('0').trimEnd('.')
    }

    private fun roundToEven(value: Double): Int {
        val rounded = value.roundToInt()
        return if (rounded % 2 == 0) rounded else rounded + 1
    }

    private fun parseRatio(ratioStr: String): Double? {
        val parts = ratioStr.split(':', '/')
        if (parts.size != 2) return null
        val n = parts[0].trim().toDoubleOrNull() ?: return null
        val d = parts[1].trim().toDoubleOrNull() ?: return null
        if (d <= 0.0) return null
        return n / d
    }
}
