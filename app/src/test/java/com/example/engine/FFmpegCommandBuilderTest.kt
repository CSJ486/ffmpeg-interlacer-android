package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FFmpegCommandBuilderTest {

    private val builder = FFmpegCommandBuilder()

    private fun valueAfter(args: List<String>, flag: String): String? {
        val idx = args.indexOf(flag)
        return if (idx >= 0 && idx + 1 < args.size) args[idx + 1] else null
    }

    // ==================== MODE 1: PRESETS ====================

    @Test
    fun mode1_dvdVideoPreset_pal_tff_forcesDvdFormatAndFullD1() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            tvStandard = TvStandard.PAL,
            interlacePreset = InterlacePreset.DVD_VIDEO,
            fieldOrder = FieldOrder.TFF,
            mpeg2Container = Mpeg2Container.MPG
        )
        val source = SourceMediaInfo(fps = 50.0, isInterlaced = false, audioChannels = 2)
        val result = builder.buildCommand("in.mp4", "out.mpg", config, source)

        assertEquals("dvd", valueAfter(result.arguments, "-f"))
        assertEquals("mpeg2video", valueAfter(result.arguments, "-c:v"))
        assertEquals("yuv420p", valueAfter(result.arguments, "-pix_fmt"))
        assertEquals("+ildct+ilme", valueAfter(result.arguments, "-flags"))
        assertEquals("1", valueAfter(result.arguments, "-alternate_scan"))
        assertEquals("15", valueAfter(result.arguments, "-g"))
        assertEquals("1835008", valueAfter(result.arguments, "-bufsize"))
        assertFalse("Deprecated -top option must never be used", result.arguments.contains("-top"))
        assertTrue(result.videoFilterChain.contains("scale=720:576:flags=lanczos"))
        assertTrue(result.videoFilterChain.contains("fps=50"))
        assertTrue(result.videoFilterChain.contains("tinterlace=mode=interleave_top"))
        assertTrue(result.videoFilterChain.endsWith("setfield=tff"))
    }

    @Test
    fun mode1_dvrXpPreset_ntsc_bff_forcesVobFormatAnd9Mbps() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            tvStandard = TvStandard.NTSC,
            interlacePreset = InterlacePreset.DVR_XP,
            fieldOrder = FieldOrder.BFF,
            mpeg2Container = Mpeg2Container.MPEG,
            mpeg2AudioCodec = Mpeg2AudioCodec.AC3,
            mpeg2Ac3BitrateKbps = 384
        )
        val source = SourceMediaInfo(fps = 59.94, isInterlaced = false)
        val result = builder.buildCommand("in.mp4", "out.mpeg", config, source)

        assertEquals("vob", valueAfter(result.arguments, "-f"))
        assertEquals("9000k", valueAfter(result.arguments, "-b:v"))
        assertEquals("18", valueAfter(result.arguments, "-g"))
        assertTrue(result.videoFilterChain.contains("scale=720:480:flags=lanczos"))
        assertTrue(result.videoFilterChain.contains("fps=60000/1001"))
        assertTrue(result.videoFilterChain.contains("tinterlace=mode=interleave_bottom"))
        assertTrue(result.videoFilterChain.endsWith("setfield=bff"))
        assertFalse(result.arguments.contains("-top"))
    }

    @Test
    fun mode1_dvrSpPreset_uses5MbpsFullD1AndVob() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            tvStandard = TvStandard.PAL,
            interlacePreset = InterlacePreset.DVR_SP,
            mpeg2Container = Mpeg2Container.VOB
        )
        val result = builder.buildCommand("in.mp4", "out.vob", config, SourceMediaInfo(fps = 50.0))

        assertEquals("vob", valueAfter(result.arguments, "-f"))
        assertEquals("5000k", valueAfter(result.arguments, "-b:v"))
        assertTrue(result.videoFilterChain.contains("scale=720:576:flags=lanczos"))
    }

    @Test
    fun mode1_dvrLpPreset_uses2500kHalfD1_352Wide() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            tvStandard = TvStandard.PAL,
            interlacePreset = InterlacePreset.DVR_LP
        )
        val result = builder.buildCommand("in.mp4", "out.vob", config, SourceMediaInfo(fps = 50.0))

        assertEquals("vob", valueAfter(result.arguments, "-f"))
        assertEquals("2500k", valueAfter(result.arguments, "-b:v"))
        assertTrue(result.videoFilterChain.contains("scale=352:576:flags=lanczos"))
    }

    @Test
    fun mode1_dvrEpPreset_ntsc_uses1500kHalfD1_352Wide() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            tvStandard = TvStandard.NTSC,
            interlacePreset = InterlacePreset.DVR_EP
        )
        val result = builder.buildCommand("in.mp4", "out.mpg", config, SourceMediaInfo(fps = 59.94))

        assertEquals("vob", valueAfter(result.arguments, "-f"))
        assertEquals("1500k", valueAfter(result.arguments, "-b:v"))
        assertTrue(result.videoFilterChain.contains("scale=352:480:flags=lanczos"))
    }

    // ==================== MODE 1: FIELD ORDER, FILTER ORDER, FLICKER, ASPECT ====================

    @Test
    fun mode1_interlacedSource_filterOrderIsStrictlyEnforced() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            tvStandard = TvStandard.PAL,
            fieldOrder = FieldOrder.TFF,
            flickerFilter = FlickerFilter.VLPF
        )
        val source = SourceMediaInfo(fps = 25.0, isInterlaced = true, detectedFieldOrder = FieldOrder.BFF)
        val result = builder.buildCommand("in.ts", "out.vob", config, source)
        val vf = result.videoFilterChain

        val idxYadif = vf.indexOf("yadif=mode=send_field")
        val idxScale = vf.indexOf("scale=")
        val idxPad = vf.indexOf("pad=")
        val idxFps = vf.indexOf("fps=50")
        val idxTinterlace = vf.indexOf("tinterlace=mode=interleave_top:flags=vlpf")
        val idxSetfield = vf.indexOf("setfield=tff")

        assertTrue("yadif must be present for interlaced source", idxYadif >= 0)
        assertTrue("yadif before scale", idxYadif < idxScale)
        assertTrue("scale before pad", idxScale < idxPad)
        assertTrue("pad before fps", idxPad < idxFps)
        assertTrue("fps before tinterlace", idxFps < idxTinterlace)
        assertTrue("tinterlace before setfield", idxTinterlace < idxSetfield)
        // 25i -> 50p via yadif send_field, so low fps doubling should NOT trigger
        assertFalse(result.lowFrameRateDoublingApplied)
    }

    @Test
    fun mode1_flickerFilterOptions_offVlpfCvlpf() {
        val src = SourceMediaInfo(fps = 50.0)
        val offRes = builder.buildCommand("in.mp4", "o.vob", EncoderConfig(flickerFilter = FlickerFilter.OFF), src)
        val vlpfRes = builder.buildCommand("in.mp4", "o.vob", EncoderConfig(flickerFilter = FlickerFilter.VLPF), src)
        val cvlpfRes = builder.buildCommand("in.mp4", "o.vob", EncoderConfig(flickerFilter = FlickerFilter.CVLPF), src)

        assertFalse(offRes.videoFilterChain.contains("vlpf"))
        assertFalse(offRes.videoFilterChain.contains("tinterlace=mode=interleave_top:flags="))
        assertTrue(vlpfRes.videoFilterChain.contains("tinterlace=mode=interleave_top:flags=vlpf"))
        assertTrue(cvlpfRes.videoFilterChain.contains("tinterlace=mode=interleave_top:flags=cvlpf"))
    }

    @Test
    fun mode1_aspectRatio43And169_letterboxPillarboxCrop() {
        val src = SourceMediaInfo(fps = 50.0)
        val lb = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(aspectRatio = AspectRatio.RATIO_4_3, scalingMode = ScalingMode.LETTERBOX),
            src
        )
        val pb = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(aspectRatio = AspectRatio.RATIO_16_9, scalingMode = ScalingMode.PILLARBOX),
            src
        )
        val cr = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(aspectRatio = AspectRatio.RATIO_4_3, scalingMode = ScalingMode.CROP),
            src
        )

        assertEquals("4:3", valueAfter(lb.arguments, "-aspect"))
        assertTrue(lb.videoFilterChain.contains("pad=768:576"))
        assertTrue(lb.videoFilterChain.contains("setdar=4/3"))

        assertEquals("16:9", valueAfter(pb.arguments, "-aspect"))
        assertTrue(pb.videoFilterChain.contains("pad=1024:576"))
        assertTrue(pb.videoFilterChain.contains("setdar=16/9"))

        assertEquals("4:3", valueAfter(cr.arguments, "-aspect"))
        assertTrue(cr.videoFilterChain.contains("crop=768:576"))
        assertFalse(cr.videoFilterChain.contains("pad="))
    }

    // ==================== MODE 1: AUDIO OPTIONS & 10.08 MBPS AUTO-LIMIT ====================

    @Test
    fun mode1_ac3_stereoAnd51_upmixFromStereoAndKeepExisting51() {
        val stereoSource = SourceMediaInfo(fps = 50.0, audioChannels = 2)
        val surroundSource = SourceMediaInfo(fps = 50.0, audioChannels = 6)

        val upmixRes = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(
                mpeg2AudioCodec = Mpeg2AudioCodec.AC3,
                mpeg2AudioChannels = AudioChannels.SURROUND_5_1,
                mpeg2Ac3BitrateKbps = 640 // Should cap at 448k
            ),
            stereoSource
        )
        assertEquals("ac3", valueAfter(upmixRes.arguments, "-c:a"))
        assertEquals("48000", valueAfter(upmixRes.arguments, "-ar"))
        assertEquals("6", valueAfter(upmixRes.arguments, "-ac"))
        assertEquals("448k", valueAfter(upmixRes.arguments, "-b:a"))
        assertTrue(upmixRes.stereoTo51UpmixApplied)
        assertTrue(upmixRes.audioFilterChain?.contains("surround=chl_out=5.1") == true)

        val keep51Res = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(
                mpeg2AudioCodec = Mpeg2AudioCodec.AC3,
                mpeg2AudioChannels = AudioChannels.SURROUND_5_1,
                mpeg2Ac3BitrateKbps = 448
            ),
            surroundSource
        )
        assertFalse(keep51Res.stereoTo51UpmixApplied)
        assertFalse(keep51Res.audioFilterChain?.contains("surround=chl_out=5.1") == true)
    }

    @Test
    fun mode1_dvdLpcm_forcesPcmDvdS16Stereo48kAndAutoLimitsBitrate() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            interlacePreset = InterlacePreset.DVR_XP, // 9000k video + 1536k LPCM = 10536k > 10080k!
            mpeg2AudioCodec = Mpeg2AudioCodec.LPCM,
            mpeg2AudioChannels = AudioChannels.SURROUND_5_1 // Must force 2.0
        )
        val result = builder.buildCommand("in.mp4", "o.vob", config, SourceMediaInfo(fps = 50.0))

        assertEquals("pcm_dvd", valueAfter(result.arguments, "-c:a"))
        assertEquals("s16", valueAfter(result.arguments, "-sample_fmt"))
        assertEquals("48000", valueAfter(result.arguments, "-ar"))
        assertEquals("2", valueAfter(result.arguments, "-ac"))
        assertEquals(AudioChannels.STEREO_2_0, result.effectiveAudioChannels)
        assertTrue("Bitrate must be auto-limited for LPCM + XP", result.bitrateAutoLimited)
        assertTrue(
            "Combined video + audio must stay strictly under 10080 kbps",
            result.effectiveVideoBitrateKbps + result.effectiveAudioBitrateKbps < 10080
        )
        assertTrue(
            "Maxrate + audio must stay strictly under 10080 kbps",
            (result.effectiveMaxrateKbps ?: 0) + result.effectiveAudioBitrateKbps < 10080
        )
    }

    @Test
    fun mode1_dts_768kAnd1536k_usesDcaStrictMinus2AndAutoLimits() {
        val res768 = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(
                mpeg2AudioCodec = Mpeg2AudioCodec.DTS,
                mpeg2AudioChannels = AudioChannels.SURROUND_5_1,
                mpeg2DtsBitrateKbps = 768
            ),
            SourceMediaInfo(fps = 50.0, audioChannels = 2)
        )
        assertEquals("dca", valueAfter(res768.arguments, "-c:a"))
        assertEquals("-2", valueAfter(res768.arguments, "-strict"))
        assertEquals("768k", valueAfter(res768.arguments, "-b:a"))
        assertTrue(res768.audioFilterChain?.contains("surround=chl_out=5.1") == true)

        val res1536 = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(
                interlacePreset = InterlacePreset.DVR_XP,
                mpeg2AudioCodec = Mpeg2AudioCodec.DTS,
                mpeg2AudioChannels = AudioChannels.STEREO_2_0,
                mpeg2DtsBitrateKbps = 1536
            ),
            SourceMediaInfo(fps = 50.0, audioChannels = 2)
        )
        assertEquals("1536k", valueAfter(res1536.arguments, "-b:a"))
        assertTrue(res1536.bitrateAutoLimited)
        assertTrue(res1536.totalBitrateKbps < 10080)
    }

    // ==================== LOW FRAME RATE RULE & MODE 1 FILM OPTIONS ====================

    @Test
    fun mode1_lowFrameRateProgressive_usesInterlacex2BeforeInterleaving() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            tvStandard = TvStandard.PAL,
            filmCadenceOption = FilmCadenceOption.AUTO_INTERLACEX2
        )
        val source = SourceMediaInfo(fps = 25.0, isInterlaced = false)
        val result = builder.buildCommand("in.mp4", "o.vob", config, source)
        val vf = result.videoFilterChain

        assertTrue(result.lowFrameRateDoublingApplied)
        val idxDouble = vf.indexOf("tinterlace=mode=interlacex2")
        val idxFps = vf.indexOf("fps=50")
        val idxInterleave = vf.indexOf("tinterlace=mode=interleave_top")
        assertTrue(idxDouble in 0 until idxFps)
        assertTrue(idxFps < idxInterleave)
    }

    @Test
    fun mode1_filmOptions_psf25p_palSpeedup4Pct_telecine32() {
        val psf = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(tvStandard = TvStandard.PAL, filmCadenceOption = FilmCadenceOption.PSF_25P),
            SourceMediaInfo(fps = 25.0, isInterlaced = false)
        )
        assertTrue(psf.videoFilterChain.contains("fps=25,setfield=tff"))
        assertFalse(psf.videoFilterChain.contains("interlacex2"))

        val speedup = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(tvStandard = TvStandard.PAL, filmCadenceOption = FilmCadenceOption.PAL_SPEEDUP_4PCT),
            SourceMediaInfo(fps = 24.0, isInterlaced = false)
        )
        assertTrue(speedup.videoFilterChain.contains("setpts=24/25*PTS,fps=25,setfield=tff"))
        assertTrue(speedup.audioFilterChain?.contains("atempo=25/24") == true)

        val telecine = builder.buildCommand(
            "in.mp4", "o.vob",
            EncoderConfig(
                tvStandard = TvStandard.NTSC,
                fieldOrder = FieldOrder.BFF,
                filmCadenceOption = FilmCadenceOption.TELECINE_32_PULLDOWN
            ),
            SourceMediaInfo(fps = 23.976, isInterlaced = false)
        )
        assertTrue(telecine.videoFilterChain.contains("fps=24000/1001,telecine=first_field=bottom:pattern=23,setfield=bff"))
    }

    // ==================== MODE 2: DE-INTERLACE (H.264) ====================

    @Test
    fun mode2_yadifSendField_yadifBasic_bwdif_andParities() {
        val src = SourceMediaInfo(fps = 25.0, isInterlaced = true)

        val yadifSf = builder.buildCommand(
            "in.vob", "out.mp4",
            EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                deinterlaceFilter = DeinterlaceFilter.YADIF_SEND_FIELD,
                deinterlaceParity = DeinterlaceParity.TFF
            ),
            src
        )
        assertTrue(yadifSf.videoFilterChain.startsWith("yadif=mode=send_field:parity=tff"))

        val yadifBasic = builder.buildCommand(
            "in.vob", "out.mp4",
            EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                deinterlaceFilter = DeinterlaceFilter.YADIF_BASIC,
                deinterlaceParity = DeinterlaceParity.AUTO
            ),
            src
        )
        assertTrue(yadifBasic.videoFilterChain.startsWith("yadif=1,"))

        val bwdifRes = builder.buildCommand(
            "in.vob", "out.mp4",
            EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                deinterlaceFilter = DeinterlaceFilter.BWDIF,
                deinterlaceParity = DeinterlaceParity.BFF
            ),
            src
        )
        assertTrue(bwdifRes.videoFilterChain.startsWith("bwdif=mode=send_field:parity=bff"))
    }

    @Test
    fun mode2_resolutions_squarePixels_lanczos_faststart_andEncoders() {
        val resolutions = listOf(
            DeinterlaceResolution.HD_720P to "1280:720",
            DeinterlaceResolution.FHD_1080P to "1920:1080",
            DeinterlaceResolution.QHD_2K to "2560:1440",
            DeinterlaceResolution.UHD_4K to "3840:2160"
        )
        val src = SourceMediaInfo(fps = 29.97, isInterlaced = true)

        for ((res, dims) in resolutions) {
            val out = builder.buildCommand(
                "in.vob", "out.mp4",
                EncoderConfig(
                    mode = EncoderMode.DEINTERLACE_H264,
                    tvStandard = TvStandard.NTSC,
                    deinterlaceResolution = res,
                    h264Encoder = H264Encoder.LIBX264,
                    h264RateControl = H264RateControl.CRF,
                    h264Crf = 18
                ),
                src
            )
            assertTrue(out.videoFilterChain.contains("scale=trunc(iw*sar/2)*2:ih:flags=lanczos,setsar=1"))
            assertTrue(out.videoFilterChain.contains("scale=$dims:force_original_aspect_ratio=decrease:flags=lanczos"))
            assertTrue(out.videoFilterChain.contains("pad=$dims:(ow-iw)/2:(oh-ih)/2:black"))
            assertTrue(out.videoFilterChain.endsWith("fps=60000/1001"))
            assertEquals("libx264", valueAfter(out.arguments, "-c:v"))
            assertEquals("18", valueAfter(out.arguments, "-crf"))
            assertEquals("+faststart", valueAfter(out.arguments, "-movflags"))
        }

        val hwOut = builder.buildCommand(
            "in.vob", "out.mp4",
            EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                h264Encoder = H264Encoder.MEDIACODEC,
                h264RateControl = H264RateControl.BITRATE,
                h264BitrateKbps = 16000
            ),
            src
        )
        assertEquals("h264_mediacodec", valueAfter(hwOut.arguments, "-c:v"))
        assertEquals("16000k", valueAfter(hwOut.arguments, "-b:v"))
    }

    @Test
    fun mode2_aacAudio_stereo48kCappedAt576kWithExplanation_96kAnd51Allow640k() {
        val src = SourceMediaInfo(fps = 25.0, isInterlaced = true, audioChannels = 2)

        val capped = builder.buildCommand(
            "in.vob", "out.mp4",
            EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                aacChannels = AudioChannels.STEREO_2_0,
                aacSampleRate = AacSampleRate.HZ_48000,
                aacBitrateKbps = 640
            ),
            src
        )
        assertTrue(capped.aacBitrateCapped)
        assertEquals("576k", valueAfter(capped.arguments, "-b:a"))
        assertNotNull(capped.aacCapExplanation)
        assertTrue(capped.aacCapExplanation!!.contains("6144"))

        val hiResStereo = builder.buildCommand(
            "in.vob", "out.mp4",
            EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                aacChannels = AudioChannels.STEREO_2_0,
                aacSampleRate = AacSampleRate.HZ_96000,
                aacBitrateKbps = 640
            ),
            src
        )
        assertFalse(hiResStereo.aacBitrateCapped)
        assertEquals("96000", valueAfter(hiResStereo.arguments, "-ar"))
        assertEquals("640k", valueAfter(hiResStereo.arguments, "-b:a"))

        val surround48k = builder.buildCommand(
            "in.vob", "out.mp4",
            EncoderConfig(
                mode = EncoderMode.DEINTERLACE_H264,
                aacChannels = AudioChannels.SURROUND_5_1,
                aacSampleRate = AacSampleRate.HZ_48000,
                aacBitrateKbps = 640
            ),
            src
        )
        assertFalse(surround48k.aacBitrateCapped)
        assertEquals("640k", valueAfter(surround48k.arguments, "-b:a"))
        assertTrue(surround48k.audioFilterChain?.contains("surround=chl_out=5.1") == true)
    }

    @Test
    fun mode2_lowFrameRateProgressive_appliesInterlacex2AndSendFrameCleanup() {
        val config = EncoderConfig(
            mode = EncoderMode.DEINTERLACE_H264,
            tvStandard = TvStandard.PAL
        )
        val source = SourceMediaInfo(fps = 25.0, isInterlaced = false)
        val result = builder.buildCommand("in.mp4", "out.mp4", config, source)

        assertTrue(result.lowFrameRateDoublingApplied)
        assertTrue(
            result.videoFilterChain.contains("tinterlace=mode=interlacex2,yadif=mode=send_frame:deint=interlaced,fps=50")
        )
    }

    // ==================== EXTRAS: POST FILTERS, TRIM, 10S TEST, FIELD VIEWER ====================

    @Test
    fun optionalFilters_trim_and10SecondTestEncode() {
        val config = EncoderConfig(
            mode = EncoderMode.INTERLACE_MPEG2,
            enableDenoise = true,
            enableSharpen = true,
            enableLoudnorm = true,
            trimStartSec = 12.5,
            trimEndSec = 45.0,
            testEncode10s = true
        )
        val result = builder.buildCommand("in.mp4", "out.vob", config, SourceMediaInfo(fps = 50.0, durationSec = 120.0))

        assertTrue(result.videoFilterChain.contains("hqdn3d"))
        assertTrue(result.videoFilterChain.contains("unsharp"))
        assertTrue(result.audioFilterChain?.contains("loudnorm") == true)
        assertEquals("12.5", valueAfter(result.arguments, "-ss"))
        assertEquals("10", valueAfter(result.arguments, "-t"))
    }

    @Test
    fun fieldViewerCommands_extractTopAndBottomFields() {
        val (top, bottom) = builder.buildFieldViewerCommands("in.vob", "top.png", "bot.png", 5.0)
        assertTrue(top.joinToString(" ").contains("separatefields"))
        assertTrue(top.joinToString(" ").contains("eq(mod(n\\,2)\\,0)"))
        assertTrue(bottom.joinToString(" ").contains("eq(mod(n\\,2)\\,1)"))
    }
}
