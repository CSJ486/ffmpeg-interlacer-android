package com.example.ffmpeg

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import com.antonkarpenko.ffmpegkit.FFmpegKit
import com.antonkarpenko.ffmpegkit.FFmpegKitConfig
import com.antonkarpenko.ffmpegkit.FFprobeKit
import com.antonkarpenko.ffmpegkit.Packages
import com.antonkarpenko.ffmpegkit.ReturnCode
import com.example.engine.EncoderConfig
import com.example.engine.FFmpegCommandBuilder
import com.example.engine.FieldOrder
import com.example.engine.SourceMediaInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

data class EngineRuntimeStatus(
    val isNativeAvailable: Boolean,
    val isPreviewMode: Boolean,
    val ffmpegVersion: String,
    val packageName: String,
    val loadErrorReason: String?
)

data class EncodeProgressStats(
    val progress: Float,
    val timeMs: Double,
    val speed: Double,
    val fps: Float,
    val bitrateKbps: Double,
    val outputSizeBytes: Long,
    val etaSeconds: Long?
)

sealed class EncodeExecutionResult {
    data class Success(val outputDescription: String, val elapsedMs: Long) : EncodeExecutionResult()
    data class Cancelled(val reason: String) : EncodeExecutionResult()
    data class PreviewModeBlocked(val reason: String) : EncodeExecutionResult()
    data class Error(val returnCode: Int?, val message: String) : EncodeExecutionResult()
}

data class PreviewFramesResult(
    val beforePath: String?,
    val afterPath: String?,
    val topFieldPath: String?,
    val bottomFieldPath: String?,
    val errorMessage: String? = null
)

object FFmpegRuntimeBridge {

    private val activeSessionId = AtomicLong(-1L)
    private val commandBuilder = FFmpegCommandBuilder()

    @Volatile
    private var cachedStatus: EngineRuntimeStatus? = null

    fun probeRuntimeStatus(): EngineRuntimeStatus {
        cachedStatus?.let { return it }
        val status = try {
            val version = FFmpegKitConfig.getFFmpegVersion().orEmpty().ifBlank { "FFmpegKit" }
            val pkg = Packages.getPackageName().orEmpty().ifBlank { "full-gpl" }
            EngineRuntimeStatus(
                isNativeAvailable = true,
                isPreviewMode = false,
                ffmpegVersion = version,
                packageName = pkg,
                loadErrorReason = null
            )
        } catch (t: Throwable) {
            EngineRuntimeStatus(
                isNativeAvailable = false,
                isPreviewMode = true,
                ffmpegVersion = "Unavailable (Preview Mode)",
                packageName = "ffmpeg-kit-full-gpl:2.2.3",
                loadErrorReason = "${t.javaClass.simpleName}: ${t.message ?: "Native library could not load"}"
            )
        }
        cachedStatus = status
        return status
    }

    fun getAvailableStorageBytes(context: Context): Long {
        return try {
            val targetDir = context.getExternalFilesDir(null) ?: Environment.getDataDirectory()
            val statFs = StatFs(targetDir.absolutePath)
            statFs.availableBytes
        } catch (_: Throwable) {
            0L
        }
    }

    suspend fun analyzeSource(
        context: Context,
        uri: Uri,
        displayName: String,
        fileSizeBytes: Long
    ): Result<SourceMediaInfo> = withContext(Dispatchers.IO) {
        val status = probeRuntimeStatus()
        if (!status.isNativeAvailable) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Preview Mode active: FFprobe native library is unavailable (${status.loadErrorReason})."
                )
            )
        }

        try {
            val safRead = FFmpegKitConfig.getSafParameterForRead(context, uri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open SAF read handle."))

            val mediaSession = FFprobeKit.getMediaInformation(safRead)
            val info = mediaSession.mediaInformation
                ?: return@withContext Result.failure(
                    IllegalStateException("FFprobe could not read stream metadata: ${mediaSession.failStackTrace ?: mediaSession.output}")
                )

            val durationSec = info.duration?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 60.0
            val streams = info.streams.orEmpty()
            val videoStream = streams.firstOrNull { it.type.equals("video", ignoreCase = true) }
            val audioStream = streams.firstOrNull { it.type.equals("audio", ignoreCase = true) }

            val width = videoStream?.width?.toInt() ?: 1920
            val height = videoStream?.height?.toInt() ?: 1080
            val fps = parseFrameRate(videoStream?.averageFrameRate)
                ?: parseFrameRate(videoStream?.realFrameRate)
                ?: 25.0
            val videoCodec = videoStream?.codec ?: "unknown"
            val sar = videoStream?.sampleAspectRatio?.takeIf { it.isNotBlank() && it != "0:1" } ?: "1:1"
            val dar = videoStream?.displayAspectRatio?.takeIf { it.isNotBlank() && it != "0:1" }
                ?: "$width:$height"

            val rawFieldOrder = videoStream?.getStringProperty("field_order")?.lowercase().orEmpty()
            val metadataFieldOrder = when (rawFieldOrder) {
                "tt", "tb" -> FieldOrder.TFF
                "bb", "bt" -> FieldOrder.BFF
                else -> null
            }
            val metadataInterlaced = metadataFieldOrder != null

            val audioChannels = audioStream?.getNumberProperty("channels")?.toInt()
                ?: inferChannelsFromLayout(audioStream?.channelLayout)
                ?: 2
            val audioSampleRate = audioStream?.sampleRate?.toIntOrNull() ?: 48000
            val audioCodec = audioStream?.codec ?: "none"

            // Run idet scan on a fresh SAF read parameter to detect real interlace / field order
            var idetTff = 0
            var idetBff = 0
            var idetProg = 0
            var idetUndet = 0

            val safReadIdet = FFmpegKitConfig.getSafParameterForRead(context, uri)
            if (safReadIdet != null) {
                val idetArgs = commandBuilder.buildIdetAnalysisCommand(safReadIdet, framesToScan = 180)
                val idetSession = FFmpegKit.executeWithArguments(idetArgs.toTypedArray())
                val idetOutput = idetSession.allLogsAsString.orEmpty()
                val parsed = parseIdetOutput(idetOutput)
                idetTff = parsed.tff
                idetBff = parsed.bff
                idetProg = parsed.progressive
                idetUndet = parsed.undetermined
            }

            val idetInterlacedFrames = idetTff + idetBff
            val isInterlaced = when {
                idetInterlacedFrames > 10 && idetInterlacedFrames >= (idetProg / 2) -> true
                idetProg > 20 && idetInterlacedFrames < 5 -> false
                else -> metadataInterlaced
            }

            val detectedFieldOrder = when {
                !isInterlaced -> null
                idetTff > idetBff -> FieldOrder.TFF
                idetBff > idetTff -> FieldOrder.BFF
                else -> metadataFieldOrder ?: FieldOrder.TFF
            }

            Result.success(
                SourceMediaInfo(
                    displayName = displayName,
                    width = width,
                    height = height,
                    fps = fps,
                    durationSec = durationSec,
                    audioChannels = audioChannels,
                    audioSampleRate = audioSampleRate,
                    videoCodec = videoCodec,
                    audioCodec = audioCodec,
                    sar = sar,
                    dar = dar,
                    isInterlaced = isInterlaced,
                    detectedFieldOrder = detectedFieldOrder,
                    idetTffFrames = idetTff,
                    idetBffFrames = idetBff,
                    idetProgressiveFrames = idetProg,
                    idetUndeterminedFrames = idetUndet,
                    fileSizeBytes = fileSizeBytes
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun startEncodeAsync(
        context: Context,
        inputUri: Uri,
        outputUri: Uri?,
        outputFilePath: String?,
        rawArguments: List<String>,
        expectedDurationSec: Double,
        onLog: (String) -> Unit,
        onStats: (EncodeProgressStats) -> Unit,
        onComplete: (EncodeExecutionResult) -> Unit
    ) {
        val status = probeRuntimeStatus()
        if (!status.isNativeAvailable) {
            onComplete(
                EncodeExecutionResult.PreviewModeBlocked(
                    "Preview Mode: Native FFmpeg library is unavailable (${status.loadErrorReason}). Encoding cannot run."
                )
            )
            return
        }

        val startMs = System.currentTimeMillis()
        try {
            val safRead = FFmpegKitConfig.getSafParameterForRead(context, inputUri)
            if (safRead == null) {
                onComplete(EncodeExecutionResult.Error(null, "Failed to open source URI via SAF."))
                return
            }

            val resolvedOutput = when {
                outputUri != null -> FFmpegKitConfig.getSafParameterForWrite(context, outputUri)
                !outputFilePath.isNullOrBlank() -> outputFilePath
                else -> null
            }
            if (resolvedOutput == null) {
                onComplete(EncodeExecutionResult.Error(null, "Failed to open destination URI via SAF."))
                return
            }

            // Substitute the -i argument and final output path cleanly with live SAF descriptors
            val finalArgs = substituteIoArguments(rawArguments, safRead, resolvedOutput)
            val totalDurationMs = max(1000.0, expectedDurationSec * 1000.0)

            val session = FFmpegKit.executeWithArgumentsAsync(
                finalArgs.toTypedArray(),
                { completedSession ->
                    activeSessionId.set(-1L)
                    val elapsed = System.currentTimeMillis() - startMs
                    val rc = completedSession.returnCode
                    when {
                        ReturnCode.isSuccess(rc) -> {
                            onComplete(
                                EncodeExecutionResult.Success(
                                    outputDescription = outputUri?.toString() ?: outputFilePath.orEmpty(),
                                    elapsedMs = elapsed
                                )
                            )
                        }
                        ReturnCode.isCancel(rc) -> {
                            onComplete(EncodeExecutionResult.Cancelled("Encoding cancelled by user."))
                        }
                        else -> {
                            val failLog = completedSession.failStackTrace
                                ?: completedSession.allLogsAsString?.takeLast(600)
                                ?: "FFmpeg exited with code ${rc?.value}"
                            onComplete(EncodeExecutionResult.Error(rc?.value, failLog))
                        }
                    }
                },
                { log ->
                    val msg = log.message
                    if (!msg.isNullOrBlank()) {
                        onLog(msg.trimEnd())
                    }
                },
                { stats ->
                    val timeMs = stats.time.coerceAtLeast(0.0)
                    val progress = (timeMs / totalDurationMs).toFloat().coerceIn(0f, 0.999f)
                    val speed = stats.speed
                    val remainingSec = if (speed > 0.01) {
                        ((totalDurationMs - timeMs).coerceAtLeast(0.0) / 1000.0 / speed).toLong()
                    } else {
                        null
                    }
                    onStats(
                        EncodeProgressStats(
                            progress = progress,
                            timeMs = timeMs,
                            speed = speed,
                            fps = stats.videoFps,
                            bitrateKbps = stats.bitrate,
                            outputSizeBytes = stats.size,
                            etaSeconds = remainingSec
                        )
                    )
                }
            )
            activeSessionId.set(session.sessionId)
        } catch (t: Throwable) {
            activeSessionId.set(-1L)
            onComplete(EncodeExecutionResult.Error(null, t.message ?: t.javaClass.simpleName))
        }
    }

    fun cancelActiveSession() {
        val status = probeRuntimeStatus()
        if (!status.isNativeAvailable) return
        try {
            val id = activeSessionId.getAndSet(-1L)
            if (id > 0L) {
                FFmpegKit.cancel(id)
            } else {
                FFmpegKit.cancel()
            }
        } catch (_: Throwable) {
            // Safe ignore on preview mode
        }
    }

    suspend fun extractPreviewAndFields(
        context: Context,
        inputUri: Uri,
        config: EncoderConfig,
        sourceInfo: SourceMediaInfo?,
        timestampSec: Double
    ): PreviewFramesResult = withContext(Dispatchers.IO) {
        val status = probeRuntimeStatus()
        if (!status.isNativeAvailable) {
            return@withContext PreviewFramesResult(
                beforePath = null,
                afterPath = null,
                topFieldPath = null,
                bottomFieldPath = null,
                errorMessage = "Preview Mode: Native FFmpeg library unavailable. Cannot render frames."
            )
        }

        try {
            val dir = File(context.cacheDir, "frame_preview").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            val beforeFile = File(dir, "before_$stamp.png")
            val afterFile = File(dir, "after_$stamp.png")
            val topFile = File(dir, "top_$stamp.png")
            val bottomFile = File(dir, "bottom_$stamp.png")

            // Clean old cached preview PNGs
            dir.listFiles()?.filter { it.lastModified() < stamp - 120_000 }?.forEach { it.delete() }

            val safBefore = FFmpegKitConfig.getSafParameterForRead(context, inputUri)
                ?: return@withContext PreviewFramesResult(null, null, null, null, "Could not open source URI.")
            val beforeCmd = commandBuilder.buildBeforePreviewFrameCommand(safBefore, beforeFile.absolutePath, timestampSec)
            FFmpegKit.executeWithArguments(beforeCmd.toTypedArray())

            val safAfter = FFmpegKitConfig.getSafParameterForRead(context, inputUri)
            if (safAfter != null) {
                val afterCmd = commandBuilder.buildAfterPreviewFrameCommand(
                    safAfter, afterFile.absolutePath, timestampSec, config, sourceInfo
                )
                FFmpegKit.executeWithArguments(afterCmd.toTypedArray())
            }

            val safTop = FFmpegKitConfig.getSafParameterForRead(context, inputUri)
            val safBot = FFmpegKitConfig.getSafParameterForRead(context, inputUri)
            if (safTop != null && safBot != null) {
                val (topCmd, _) = commandBuilder.buildFieldViewerCommands(
                    safTop, topFile.absolutePath, bottomFile.absolutePath, timestampSec
                )
                val (_, botCmd) = commandBuilder.buildFieldViewerCommands(
                    safBot, topFile.absolutePath, bottomFile.absolutePath, timestampSec
                )
                FFmpegKit.executeWithArguments(topCmd.toTypedArray())
                FFmpegKit.executeWithArguments(botCmd.toTypedArray())
            }

            PreviewFramesResult(
                beforePath = beforeFile.takeIf { it.exists() && it.length() > 0 }?.absolutePath,
                afterPath = afterFile.takeIf { it.exists() && it.length() > 0 }?.absolutePath,
                topFieldPath = topFile.takeIf { it.exists() && it.length() > 0 }?.absolutePath,
                bottomFieldPath = bottomFile.takeIf { it.exists() && it.length() > 0 }?.absolutePath,
                errorMessage = if (!beforeFile.exists()) "Failed to extract preview frame at ${timestampSec}s." else null
            )
        } catch (t: Throwable) {
            PreviewFramesResult(null, null, null, null, t.message ?: "Preview extraction failed.")
        }
    }

    private fun substituteIoArguments(
        args: List<String>,
        safInput: String,
        resolvedOutput: String
    ): List<String> {
        val mutable = args.toMutableList()
        val inputFlagIndex = mutable.indexOf("-i")
        if (inputFlagIndex >= 0 && inputFlagIndex + 1 < mutable.size) {
            mutable[inputFlagIndex + 1] = safInput
        }
        if (mutable.isNotEmpty()) {
            mutable[mutable.lastIndex] = resolvedOutput
        }
        return mutable
    }

    private fun parseFrameRate(rateStr: String?): Double? {
        if (rateStr.isNullOrBlank() || rateStr == "0/0") return null
        val parts = rateStr.split('/')
        return if (parts.size == 2) {
            val n = parts[0].toDoubleOrNull() ?: return null
            val d = parts[1].toDoubleOrNull() ?: return null
            if (d > 0.0 && n > 0.0) n / d else null
        } else {
            rateStr.toDoubleOrNull()?.takeIf { it > 0.0 }
        }
    }

    private fun inferChannelsFromLayout(layout: String?): Int? {
        val normalized = layout?.lowercase() ?: return null
        return when {
            normalized.contains("5.1") -> 6
            normalized.contains("7.1") -> 8
            normalized.contains("quad") -> 4
            normalized.contains("stereo") -> 2
            normalized.contains("mono") -> 1
            else -> null
        }
    }

    private data class IdetCounts(val tff: Int, val bff: Int, val progressive: Int, val undetermined: Int)

    private fun parseIdetOutput(output: String): IdetCounts {
        val regex = Regex(
            """Multi frame detection:\s*TFF:\s*(\d+)\s+BFF:\s*(\d+)\s+Progressive:\s*(\d+)\s+Undetermined:\s*(\d+)""",
            RegexOption.IGNORE_CASE
        )
        val multiMatch = regex.findAll(output).lastOrNull()
        if (multiMatch != null) {
            return IdetCounts(
                tff = multiMatch.groupValues[1].toIntOrNull() ?: 0,
                bff = multiMatch.groupValues[2].toIntOrNull() ?: 0,
                progressive = multiMatch.groupValues[3].toIntOrNull() ?: 0,
                undetermined = multiMatch.groupValues[4].toIntOrNull() ?: 0
            )
        }
        val singleRegex = Regex(
            """Single frame detection:\s*TFF:\s*(\d+)\s+BFF:\s*(\d+)\s+Progressive:\s*(\d+)\s+Undetermined:\s*(\d+)""",
            RegexOption.IGNORE_CASE
        )
        val singleMatch = singleRegex.findAll(output).lastOrNull()
        return if (singleMatch != null) {
            IdetCounts(
                tff = singleMatch.groupValues[1].toIntOrNull() ?: 0,
                bff = singleMatch.groupValues[2].toIntOrNull() ?: 0,
                progressive = singleMatch.groupValues[3].toIntOrNull() ?: 0,
                undetermined = singleMatch.groupValues[4].toIntOrNull() ?: 0
            )
        } else {
            IdetCounts(0, 0, 0, 0)
        }
    }
}
