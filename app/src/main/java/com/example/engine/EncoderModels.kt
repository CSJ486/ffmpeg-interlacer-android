package com.example.engine

enum class EncoderMode(val title: String, val shortLabel: String) {
    INTERLACE_MPEG2("Interlace Encoder (MPEG-2)", "MPEG-2 Interlace"),
    DEINTERLACE_H264("De-interlace Encoder (H.264)", "H.264 De-interlace")
}

enum class TvStandard(
    val displayName: String,
    val shortName: String,
    val fullD1Width: Int,
    val halfD1Width: Int,
    val height: Int,
    val interlacedFrameRate: Double,
    val fieldRate: Double,
    val fieldFpsExpr: String,
    val interlacedFpsExpr: String,
    val gopSize: Int
) {
    PAL(
        displayName = "PAL 576i (25 fps / 50 fields)",
        shortName = "PAL",
        fullD1Width = 720,
        halfD1Width = 352,
        height = 576,
        interlacedFrameRate = 25.0,
        fieldRate = 50.0,
        fieldFpsExpr = "50",
        interlacedFpsExpr = "25",
        gopSize = 15
    ),
    NTSC(
        displayName = "NTSC 480i (29.97 fps / 59.94 fields)",
        shortName = "NTSC",
        fullD1Width = 720,
        halfD1Width = 352,
        height = 480,
        interlacedFrameRate = 30000.0 / 1001.0,
        fieldRate = 60000.0 / 1001.0,
        fieldFpsExpr = "60000/1001",
        interlacedFpsExpr = "30000/1001",
        gopSize = 18
    )
}

enum class FieldOrder(
    val shortLabel: String,
    val fullLabel: String,
    val tinterlaceMode: String,
    val setfieldValue: String,
    val telecineFirstField: String
) {
    TFF(
        shortLabel = "TFF",
        fullLabel = "Top Field First (TFF)",
        tinterlaceMode = "interleave_top",
        setfieldValue = "tff",
        telecineFirstField = "top"
    ),
    BFF(
        shortLabel = "BFF",
        fullLabel = "Bottom Field First (BFF)",
        tinterlaceMode = "interleave_bottom",
        setfieldValue = "bff",
        telecineFirstField = "bottom"
    )
}

enum class InterlacePreset(
    val label: String,
    val description: String,
    val isHalfD1: Boolean,
    val defaultVideoBitrateKbps: Int,
    val defaultMaxrateKbps: Int,
    val muxFormat: String
) {
    DVD_VIDEO(
        label = "DVD-Video",
        description = "Standard DVD-Video MPEG-2 stream (-f dvd)",
        isHalfD1 = false,
        defaultVideoBitrateKbps = 6000,
        defaultMaxrateKbps = 9800,
        muxFormat = "dvd"
    ),
    DVR_XP(
        label = "DVR XP",
        description = "High quality DVR 9 Mbps Full-D1 (-f vob)",
        isHalfD1 = false,
        defaultVideoBitrateKbps = 9000,
        defaultMaxrateKbps = 9800,
        muxFormat = "vob"
    ),
    DVR_SP(
        label = "DVR SP",
        description = "Standard Play 5 Mbps Full-D1 (-f vob)",
        isHalfD1 = false,
        defaultVideoBitrateKbps = 5000,
        defaultMaxrateKbps = 9800,
        muxFormat = "vob"
    ),
    DVR_LP(
        label = "DVR LP",
        description = "Long Play 2.5 Mbps Half-D1 352w (-f vob)",
        isHalfD1 = true,
        defaultVideoBitrateKbps = 2500,
        defaultMaxrateKbps = 9800,
        muxFormat = "vob"
    ),
    DVR_EP(
        label = "DVR EP",
        description = "Extended Play 1.5 Mbps Half-D1 352w (-f vob)",
        isHalfD1 = true,
        defaultVideoBitrateKbps = 1500,
        defaultMaxrateKbps = 9800,
        muxFormat = "vob"
    )
}

enum class AspectRatio(
    val label: String,
    val darExpr: String,
    val ffmpegAspect: String,
    val num: Int,
    val den: Int
) {
    RATIO_4_3("4:3", "4/3", "4:3", 4, 3),
    RATIO_16_9("16:9", "16/9", "16:9", 16, 9)
}

enum class ScalingMode(val label: String, val subtitle: String) {
    LETTERBOX("Letterbox", "Fit inside frame, black bars top/bottom"),
    PILLARBOX("Pillarbox", "Fit inside frame, black bars left/right"),
    CROP("Crop", "Fill display aspect ratio, crop excess")
}

enum class FlickerFilter(val label: String, val tinterlaceFlag: String?) {
    OFF("Off", null),
    VLPF("VLPF (Vertical Low-Pass)", "vlpf"),
    CVLPF("CVLPF (Complex Vertical LPF)", "cvlpf")
}

enum class FilmCadenceOption(val label: String, val description: String) {
    AUTO_INTERLACEX2(
        "Auto (interlacex2)",
        "Double low-fps with tinterlace=mode=interlacex2 before interleaving"
    ),
    PSF_25P(
        "25p PsF (PAL)",
        "Progressive Segmented Frame for 25p into PAL 576i"
    ),
    PAL_SPEEDUP_4PCT(
        "4% PAL Speed-Up (24p)",
        "Speed up 24p video & audio by 25/24 for PAL 576i"
    ),
    TELECINE_32_PULLDOWN(
        "3:2 Pulldown (23.976p -> NTSC)",
        "Hard telecine 23.976p into NTSC 480i (29.97i)"
    )
}

enum class Mpeg2Container(val extension: String, val label: String) {
    VOB("vob", ".VOB"),
    MPEG("mpeg", ".MPEG"),
    MPG("mpg", ".MPG")
}

enum class Mpeg2AudioCodec(val label: String, val ffmpegCodec: String) {
    AC3("AC-3 (Dolby Digital)", "ac3"),
    LPCM("DVD LPCM (16-bit 2.0)", "pcm_dvd"),
    DTS("DTS (dca -strict -2)", "dca")
}

enum class AudioChannels(val count: Int, val label: String) {
    STEREO_2_0(2, "2.0 Stereo"),
    SURROUND_5_1(6, "5.1 Surround")
}

enum class DeinterlaceFilter(val label: String, val shortName: String) {
    YADIF_SEND_FIELD("yadif=mode=send_field (Full Motion)", "yadif send_field"),
    YADIF_BASIC("yadif=1 (Basic Full Motion)", "yadif=1"),
    BWDIF("bwdif (Bob Weaver De-interlace)", "bwdif")
}

enum class DeinterlaceParity(val label: String, val filterName: String, val numericCode: Int) {
    AUTO("Auto", "auto", -1),
    TFF("TFF (Top First)", "tff", 0),
    BFF("BFF (Bottom First)", "bff", 1)
}

enum class DeinterlaceResolution(val label: String, val width: Int, val height: Int, val defaultBitrateKbps: Int) {
    HD_720P("720p (1280x720)", 1280, 720, 6000),
    FHD_1080P("1080p (1920x1080)", 1920, 1080, 12000),
    QHD_2K("2K (2560x1440)", 2560, 1440, 20000),
    UHD_4K("4K (3840x2160)", 3840, 2160, 35000)
}

enum class H264Encoder(val label: String, val ffmpegCodec: String) {
    LIBX264("libx264 (Software)", "libx264"),
    MEDIACODEC("h264_mediacodec (Hardware)", "h264_mediacodec")
}

enum class H264RateControl(val label: String) {
    CRF("CRF (Constant Quality)"),
    BITRATE("Target Bitrate (kbps)")
}

enum class AacSampleRate(val hz: Int, val label: String) {
    HZ_48000(48000, "48 kHz"),
    HZ_96000(96000, "96 kHz")
}

data class SourceMediaInfo(
    val displayName: String = "sample_input.mp4",
    val width: Int = 1920,
    val height: Int = 1080,
    val fps: Double = 25.0,
    val durationSec: Double = 60.0,
    val audioChannels: Int = 2,
    val audioSampleRate: Int = 48000,
    val videoCodec: String = "h264",
    val audioCodec: String = "aac",
    val sar: String = "1:1",
    val dar: String = "16:9",
    val isInterlaced: Boolean = false,
    val detectedFieldOrder: FieldOrder? = null,
    val idetTffFrames: Int = 0,
    val idetBffFrames: Int = 0,
    val idetProgressiveFrames: Int = 0,
    val idetUndeterminedFrames: Int = 0,
    val fileSizeBytes: Long = 0L
)

data class SuggestedSettings(
    val recommendedMode: EncoderMode,
    val tvStandard: TvStandard,
    val fieldOrder: FieldOrder,
    val deinterlaceParity: DeinterlaceParity,
    val aspectRatio: AspectRatio,
    val filmCadenceOption: FilmCadenceOption,
    val summary: String
)

data class EncoderConfig(
    val mode: EncoderMode = EncoderMode.INTERLACE_MPEG2,
    val tvStandard: TvStandard = TvStandard.PAL,
    // Mode 1: Interlace MPEG-2
    val interlacePreset: InterlacePreset = InterlacePreset.DVD_VIDEO,
    val fieldOrder: FieldOrder = FieldOrder.TFF,
    val aspectRatio: AspectRatio = AspectRatio.RATIO_16_9,
    val scalingMode: ScalingMode = ScalingMode.LETTERBOX,
    val flickerFilter: FlickerFilter = FlickerFilter.OFF,
    val filmCadenceOption: FilmCadenceOption = FilmCadenceOption.AUTO_INTERLACEX2,
    val mpeg2VideoBitrateKbps: Int = 6000,
    val mpeg2MaxrateKbps: Int = 9800,
    val mpeg2Container: Mpeg2Container = Mpeg2Container.VOB,
    val mpeg2AudioCodec: Mpeg2AudioCodec = Mpeg2AudioCodec.AC3,
    val mpeg2AudioChannels: AudioChannels = AudioChannels.STEREO_2_0,
    val mpeg2Ac3BitrateKbps: Int = 384,
    val mpeg2DtsBitrateKbps: Int = 768,
    // Mode 2: De-interlace H.264
    val deinterlaceFilter: DeinterlaceFilter = DeinterlaceFilter.YADIF_SEND_FIELD,
    val deinterlaceParity: DeinterlaceParity = DeinterlaceParity.AUTO,
    val deinterlaceResolution: DeinterlaceResolution = DeinterlaceResolution.FHD_1080P,
    val h264Encoder: H264Encoder = H264Encoder.LIBX264,
    val h264RateControl: H264RateControl = H264RateControl.CRF,
    val h264Crf: Int = 18,
    val h264BitrateKbps: Int = 12000,
    val h264Preset: String = "medium",
    val aacChannels: AudioChannels = AudioChannels.STEREO_2_0,
    val aacSampleRate: AacSampleRate = AacSampleRate.HZ_48000,
    val aacBitrateKbps: Int = 640,
    // Post-processing & Utilities
    val enableDenoise: Boolean = false,
    val enableSharpen: Boolean = false,
    val enableLoudnorm: Boolean = false,
    val trimStartSec: Double? = null,
    val trimEndSec: Double? = null,
    val testEncode10s: Boolean = false
)

data class BuiltCommandResult(
    val arguments: List<String>,
    val commandString: String,
    val videoFilterChain: String,
    val audioFilterChain: String?,
    val effectiveVideoBitrateKbps: Int,
    val effectiveMaxrateKbps: Int?,
    val effectiveAudioBitrateKbps: Int,
    val effectiveAudioChannels: AudioChannels,
    val totalBitrateKbps: Int,
    val bitrateAutoLimited: Boolean,
    val aacBitrateCapped: Boolean,
    val aacCapExplanation: String?,
    val lowFrameRateDoublingApplied: Boolean,
    val stereoTo51UpmixApplied: Boolean,
    val estimatedSizeBytes: Long,
    val dvd5UsageRatio: Float,
    val dvd9UsageRatio: Float,
    val warnings: List<String>
)

data class CustomPreset(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val config: EncoderConfig
)
