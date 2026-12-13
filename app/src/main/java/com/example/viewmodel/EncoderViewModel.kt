package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.PresetRepository
import com.example.engine.BuiltCommandResult
import com.example.engine.CustomPreset
import com.example.engine.EncoderConfig
import com.example.engine.EncoderMode
import com.example.engine.FFmpegCommandBuilder
import com.example.engine.SourceMediaInfo
import com.example.engine.SuggestedSettings
import com.example.ffmpeg.EncodeExecutionResult
import com.example.ffmpeg.EncodeProgressStats
import com.example.ffmpeg.EngineRuntimeStatus
import com.example.ffmpeg.FFmpegRuntimeBridge
import com.example.ffmpeg.PreviewFramesResult
import com.example.service.EncodingServiceController
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID

enum class BatchJobStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Encoding"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    FAILED("Failed")
}

data class BatchJob(
    val id: String,
    val sourceUri: Uri,
    val sourceName: String,
    val outputUri: Uri?,
    val outputFilePath: String?,
    val outputDisplayName: String,
    val config: EncoderConfig,
    val sourceInfo: SourceMediaInfo?,
    val arguments: List<String>,
    val expectedDurationSec: Double,
    val estimatedSizeBytes: Long,
    val isTestEncode: Boolean = false,
    val status: BatchJobStatus = BatchJobStatus.QUEUED,
    val statusMessage: String? = null
)

data class EncoderUiState(
    val engineStatus: EngineRuntimeStatus = FFmpegRuntimeBridge.probeRuntimeStatus(),
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val selectedSourceUri: Uri? = null,
    val selectedSourceName: String? = null,
    val isAnalyzingSource: Boolean = false,
    val analysisError: String? = null,
    val sourceInfo: SourceMediaInfo? = null,
    val suggestedSettings: SuggestedSettings? = null,
    val config: EncoderConfig = EncoderConfig(),
    val builtCommand: BuiltCommandResult,
    val isCustomCommandEnabled: Boolean = false,
    val customCommandText: String = "",
    val availableStorageBytes: Long = 0L,
    val batchQueue: List<BatchJob> = emptyList(),
    val isEncoding: Boolean = false,
    val activeJobId: String? = null,
    val activeJobTitle: String? = null,
    val progressStats: EncodeProgressStats? = null,
    val consoleLogs: List<String> = emptyList(),
    val lastEncodeMessage: String? = null,
    val isLastEncodeError: Boolean = false,
    val previewTimestampSec: Double = 2.0,
    val isLoadingPreview: Boolean = false,
    val previewFrames: PreviewFramesResult? = null,
    val customPresets: List<CustomPreset> = emptyList(),
    val snackbarMessage: String? = null
)

class EncoderViewModel(application: Application) : AndroidViewModel(application) {

    private val commandBuilder = FFmpegCommandBuilder()
    private val presetRepository = PresetRepository(application.applicationContext)

    private val initialConfig = EncoderConfig()
    private val initialBuilt = commandBuilder.buildCommand(
        inputPath = "input.mp4",
        outputPath = "output.vob",
        config = initialConfig,
        sourceInfo = null
    )

    private val _uiState = MutableStateFlow(
        EncoderUiState(
            engineStatus = FFmpegRuntimeBridge.probeRuntimeStatus(),
            config = initialConfig,
            builtCommand = initialBuilt,
            customCommandText = initialBuilt.commandString,
            availableStorageBytes = FFmpegRuntimeBridge.getAvailableStorageBytes(application.applicationContext)
        )
    )
    val uiState: StateFlow<EncoderUiState> = _uiState.asStateFlow()

    init {
        EncodingServiceController.onCancelRequested = {
            cancelEncoding()
        }

        viewModelScope.launch {
            presetRepository.customPresetsFlow.collect { presets ->
                _uiState.update { it.copy(customPresets = presets) }
            }
        }
        viewModelScope.launch {
            presetRepository.themePreferenceFlow.collect { theme ->
                _uiState.update { it.copy(themePreference = theme) }
            }
        }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch {
            presetRepository.saveThemePreference(theme)
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun refreshFreeSpace() {
        val bytes = FFmpegRuntimeBridge.getAvailableStorageBytes(getApplication())
        _uiState.update { it.copy(availableStorageBytes = bytes) }
    }

    fun onSourceSelected(uri: Uri) {
        val app = getApplication<Application>()
        try {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some SAF providers do not grant persistable permissions; transient read still works.
        }

        val (name, sizeBytes) = queryFileMeta(uri)
        _uiState.update {
            it.copy(
                selectedSourceUri = uri,
                selectedSourceName = name,
                isAnalyzingSource = true,
                analysisError = null,
                previewFrames = null
            )
        }
        recomputeCommand()

        viewModelScope.launch {
            val result = FFmpegRuntimeBridge.analyzeSource(app, uri, name, sizeBytes)
            result.onSuccess { info ->
                val suggestion = commandBuilder.suggestSettings(info)
                _uiState.update { state ->
                    state.copy(
                        isAnalyzingSource = false,
                        sourceInfo = info,
                        suggestedSettings = suggestion,
                        analysisError = null,
                        previewTimestampSec = (info.durationSec * 0.15).coerceIn(0.5, 30.0)
                    )
                }
                recomputeCommand()
            }.onFailure { err ->
                // Even in Preview Mode, populate basic file info so user can preview commands
                val fallbackInfo = SourceMediaInfo(
                    displayName = name,
                    fileSizeBytes = sizeBytes
                )
                _uiState.update { state ->
                    state.copy(
                        isAnalyzingSource = false,
                        sourceInfo = fallbackInfo,
                        suggestedSettings = null,
                        analysisError = err.message ?: "Source analysis unavailable."
                    )
                }
                recomputeCommand()
            }
        }
    }

    fun applySuggestedSettings() {
        val suggestion = _uiState.value.suggestedSettings ?: return
        updateConfig { current ->
            current.copy(
                mode = suggestion.recommendedMode,
                tvStandard = suggestion.tvStandard,
                fieldOrder = suggestion.fieldOrder,
                deinterlaceParity = suggestion.deinterlaceParity,
                aspectRatio = suggestion.aspectRatio,
                filmCadenceOption = suggestion.filmCadenceOption
            )
        }
        _uiState.update { it.copy(snackbarMessage = "Applied analyzer recommendations.") }
    }

    fun updateConfig(transform: (EncoderConfig) -> EncoderConfig) {
        _uiState.update { state ->
            val updated = transform(state.config)
            val inputLabel = state.selectedSourceName ?: "input.mp4"
            val outputLabel = suggestOutputFilename(inputLabel, updated)
            val built = commandBuilder.buildCommand(inputLabel, outputLabel, updated, state.sourceInfo)
            state.copy(
                config = updated,
                builtCommand = built,
                customCommandText = if (state.isCustomCommandEnabled) state.customCommandText else built.commandString
            )
        }
    }

    fun setCustomCommandEnabled(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                isCustomCommandEnabled = enabled,
                customCommandText = if (!enabled) state.builtCommand.commandString else state.customCommandText
            )
        }
    }

    fun updateCustomCommandText(text: String) {
        _uiState.update { it.copy(customCommandText = text) }
    }

    fun resetCustomCommand() {
        _uiState.update { state ->
            state.copy(
                isCustomCommandEnabled = false,
                customCommandText = state.builtCommand.commandString,
                snackbarMessage = "Command reset to generated configuration."
            )
        }
    }

    fun suggestOutputFilename(
        sourceName: String = _uiState.value.selectedSourceName ?: "video",
        config: EncoderConfig = _uiState.value.config,
        isTest10s: Boolean = false
    ): String {
        val base = sourceName.substringBeforeLast('.').ifBlank { "video" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val suffix = if (isTest10s) "_10s_test" else ""
        return when (config.mode) {
            EncoderMode.INTERLACE_MPEG2 -> {
                val tag = "${config.tvStandard.shortName.lowercase()}_${config.fieldOrder.shortLabel.lowercase()}"
                "${base}_${tag}${suffix}.${config.mpeg2Container.extension}"
            }
            EncoderMode.DEINTERLACE_H264 -> {
                val tag = "${config.tvStandard.shortName.lowercase()}_${config.deinterlaceResolution.height}p"
                "${base}_deint_${tag}${suffix}.mp4"
            }
        }
    }

    fun enqueueJob(outputUri: Uri, runImmediately: Boolean = false) {
        val state = _uiState.value
        val sourceUri = state.selectedSourceUri
        if (sourceUri == null) {
            _uiState.update { it.copy(snackbarMessage = "Select a source video first.") }
            return
        }

        val app = getApplication<Application>()
        try {
            app.contentResolver.takePersistableUriPermission(
                outputUri,
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Transient write permission still valid
        }

        val (outName, _) = queryFileMeta(outputUri)
        val effectiveConfig = state.config.copy(testEncode10s = false)
        val built = commandBuilder.buildCommand(
            state.selectedSourceName ?: "input",
            outName,
            effectiveConfig,
            state.sourceInfo
        )
        val args = if (state.isCustomCommandEnabled && state.customCommandText.isNotBlank()) {
            commandBuilder.parseCommandString(state.customCommandText)
        } else {
            built.arguments
        }

        // Free-space check
        val freeBytes = FFmpegRuntimeBridge.getAvailableStorageBytes(app)
        if (freeBytes > 0L && built.estimatedSizeBytes > freeBytes) {
            _uiState.update {
                it.copy(
                    availableStorageBytes = freeBytes,
                    snackbarMessage = "Insufficient free space! Need ~${formatBytes(built.estimatedSizeBytes)}, available ${formatBytes(freeBytes)}."
                )
            }
            return
        }

        val durationSec = commandBuilder.computeEffectiveDuration(
            state.sourceInfo?.durationSec ?: 60.0,
            effectiveConfig
        )

        val job = BatchJob(
            id = UUID.randomUUID().toString(),
            sourceUri = sourceUri,
            sourceName = state.selectedSourceName ?: "source",
            outputUri = outputUri,
            outputFilePath = null,
            outputDisplayName = outName,
            config = effectiveConfig,
            sourceInfo = state.sourceInfo,
            arguments = args,
            expectedDurationSec = durationSec,
            estimatedSizeBytes = built.estimatedSizeBytes,
            isTestEncode = false
        )

        _uiState.update {
            it.copy(
                availableStorageBytes = freeBytes,
                batchQueue = it.batchQueue + job,
                snackbarMessage = if (runImmediately) "Starting encode: $outName" else "Added to queue: $outName"
            )
        }

        if (runImmediately && !_uiState.value.isEncoding) {
            startQueueProcessing()
        }
    }

    fun start10SecondTestEncode(outputUri: Uri?) {
        val state = _uiState.value
        val sourceUri = state.selectedSourceUri
        if (sourceUri == null) {
            _uiState.update { it.copy(snackbarMessage = "Select a source video before running a 10-second test.") }
            return
        }

        val testConfig = state.config.copy(testEncode10s = true)
        val outName = if (outputUri != null) {
            queryFileMeta(outputUri).first
        } else {
            suggestOutputFilename(state.selectedSourceName ?: "test", testConfig, isTest10s = true)
        }
        val cacheFile = if (outputUri == null) {
            File(getApplication<Application>().cacheDir, "test_encodes/$outName").apply {
                parentFile?.mkdirs()
            }
        } else {
            null
        }

        val built = commandBuilder.buildCommand(
            state.selectedSourceName ?: "input",
            outName,
            testConfig,
            state.sourceInfo
        )

        val job = BatchJob(
            id = UUID.randomUUID().toString(),
            sourceUri = sourceUri,
            sourceName = state.selectedSourceName ?: "source",
            outputUri = outputUri,
            outputFilePath = cacheFile?.absolutePath,
            outputDisplayName = outName,
            config = testConfig,
            sourceInfo = state.sourceInfo,
            arguments = built.arguments,
            expectedDurationSec = commandBuilder.computeEffectiveDuration(
                state.sourceInfo?.durationSec ?: 60.0,
                testConfig
            ),
            estimatedSizeBytes = built.estimatedSizeBytes,
            isTestEncode = true
        )

        _uiState.update {
            it.copy(
                batchQueue = listOf(job) + it.batchQueue,
                snackbarMessage = "Queued 10-second test encode: $outName"
            )
        }
        if (!_uiState.value.isEncoding) {
            startQueueProcessing()
        }
    }

    fun removeBatchJob(jobId: String) {
        _uiState.update { state ->
            if (state.activeJobId == jobId && state.isEncoding) return@update state
            state.copy(batchQueue = state.batchQueue.filterNot { it.id == jobId })
        }
    }

    fun clearCompletedJobs() {
        _uiState.update { state ->
            state.copy(
                batchQueue = state.batchQueue.filter {
                    it.status == BatchJobStatus.QUEUED || it.status == BatchJobStatus.RUNNING
                }
            )
        }
    }

    fun startQueueProcessing() {
        val state = _uiState.value
        if (state.isEncoding) return

        if (!state.engineStatus.isNativeAvailable) {
            _uiState.update {
                it.copy(
                    isLastEncodeError = true,
                    lastEncodeMessage = "Preview Mode: Native FFmpeg library cannot load on this device/ABI. Command generation works, but encoding cannot run.",
                    snackbarMessage = "Preview Mode: Encoding is unavailable without native FFmpeg."
                )
            }
            return
        }

        val nextJob = state.batchQueue.firstOrNull { it.status == BatchJobStatus.QUEUED } ?: run {
            _uiState.update { it.copy(snackbarMessage = "No queued jobs to encode.") }
            return
        }
        executeBatchJob(nextJob)
    }

    private fun executeBatchJob(job: BatchJob) {
        val app = getApplication<Application>()
        _uiState.update { state ->
            state.copy(
                isEncoding = true,
                activeJobId = job.id,
                activeJobTitle = job.outputDisplayName,
                progressStats = EncodeProgressStats(0f, 0.0, 0.0, 0f, 0.0, 0L, null),
                consoleLogs = listOf(
                    "=== Starting ${if (job.isTestEncode) "10s Test Encode" else "Encode"}: ${job.outputDisplayName} ===",
                    commandBuilder.formatCommandForDisplay(job.arguments)
                ),
                lastEncodeMessage = null,
                isLastEncodeError = false,
                batchQueue = state.batchQueue.map {
                    if (it.id == job.id) it.copy(status = BatchJobStatus.RUNNING, statusMessage = "Encoding...") else it
                }
            )
        }

        EncodingServiceController.start(
            context = app,
            title = "Encoding ${job.outputDisplayName}",
            subtitle = "Starting FFmpeg (${job.config.mode.shortLabel})..."
        )

        FFmpegRuntimeBridge.startEncodeAsync(
            context = app,
            inputUri = job.sourceUri,
            outputUri = job.outputUri,
            outputFilePath = job.outputFilePath,
            rawArguments = job.arguments,
            expectedDurationSec = job.expectedDurationSec,
            onLog = { line ->
                _uiState.update { state ->
                    val updatedLogs = if (state.consoleLogs.size > 400) {
                        state.consoleLogs.drop(50) + line
                    } else {
                        state.consoleLogs + line
                    }
                    state.copy(consoleLogs = updatedLogs)
                }
            },
            onStats = { stats ->
                _uiState.update { it.copy(progressStats = stats) }
                val pct = (stats.progress * 100f).toInt().coerceIn(0, 100)
                val etaText = stats.etaSeconds?.let { formatEta(it) } ?: "--:--"
                val speedText = String.format(Locale.US, "%.2fx", stats.speed)
                EncodingServiceController.updateProgress(
                    context = app,
                    title = "Encoding ${job.outputDisplayName}",
                    subtitle = "$pct% • $speedText • ETA $etaText",
                    progressPercent = pct
                )
            },
            onComplete = { result ->
                val (newStatus, msg, isError) = when (result) {
                    is EncodeExecutionResult.Success -> Triple(
                        BatchJobStatus.COMPLETED,
                        "Completed in ${String.format(Locale.US, "%.1fs", result.elapsedMs / 1000.0)}",
                        false
                    )
                    is EncodeExecutionResult.Cancelled -> Triple(
                        BatchJobStatus.CANCELLED,
                        result.reason,
                        false
                    )
                    is EncodeExecutionResult.PreviewModeBlocked -> Triple(
                        BatchJobStatus.FAILED,
                        result.reason,
                        true
                    )
                    is EncodeExecutionResult.Error -> Triple(
                        BatchJobStatus.FAILED,
                        "Error (code ${result.returnCode ?: "?"}): ${result.message.take(240)}",
                        true
                    )
                }

                _uiState.update { state ->
                    state.copy(
                        isEncoding = false,
                        activeJobId = null,
                        progressStats = if (newStatus == BatchJobStatus.COMPLETED) {
                            state.progressStats?.copy(progress = 1f, etaSeconds = 0L)
                        } else {
                            state.progressStats
                        },
                        lastEncodeMessage = "${job.outputDisplayName}: $msg",
                        isLastEncodeError = isError,
                        consoleLogs = state.consoleLogs + "=== $newStatus: $msg ===",
                        batchQueue = state.batchQueue.map {
                            if (it.id == job.id) it.copy(status = newStatus, statusMessage = msg) else it
                        }
                    )
                }

                // Auto-advance queue unless cancelled or failed in Preview Mode
                val nextQueued = if (newStatus != BatchJobStatus.CANCELLED && result !is EncodeExecutionResult.PreviewModeBlocked) {
                    _uiState.value.batchQueue.firstOrNull { it.status == BatchJobStatus.QUEUED }
                } else {
                    null
                }

                if (nextQueued != null) {
                    executeBatchJob(nextQueued)
                } else {
                    EncodingServiceController.stop(app)
                    refreshFreeSpace()
                }
            }
        )
    }

    fun cancelEncoding() {
        FFmpegRuntimeBridge.cancelActiveSession()
        EncodingServiceController.stop(getApplication())
        _uiState.update {
            it.copy(
                snackbarMessage = "Cancellation requested."
            )
        }
    }

    fun updatePreviewTimestamp(sec: Double) {
        _uiState.update { it.copy(previewTimestampSec = sec.coerceAtLeast(0.0)) }
    }

    fun generatePreviewAndFields() {
        val state = _uiState.value
        val uri = state.selectedSourceUri
        if (uri == null) {
            _uiState.update { it.copy(snackbarMessage = "Select a source video first.") }
            return
        }
        _uiState.update { it.copy(isLoadingPreview = true) }
        viewModelScope.launch {
            val result = FFmpegRuntimeBridge.extractPreviewAndFields(
                context = getApplication(),
                inputUri = uri,
                config = state.config,
                sourceInfo = state.sourceInfo,
                timestampSec = state.previewTimestampSec
            )
            _uiState.update {
                it.copy(
                    isLoadingPreview = false,
                    previewFrames = result,
                    snackbarMessage = result.errorMessage
                )
            }
        }
    }

    fun saveCustomPreset(name: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val preset = CustomPreset(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            createdAtMs = System.currentTimeMillis(),
            config = _uiState.value.config.copy(trimStartSec = null, trimEndSec = null, testEncode10s = false)
        )
        viewModelScope.launch {
            presetRepository.saveCustomPreset(preset)
            _uiState.update { it.copy(snackbarMessage = "Saved custom preset \"$cleanName\".") }
        }
    }

    fun applyCustomPreset(preset: CustomPreset) {
        updateConfig { current ->
            preset.config.copy(
                trimStartSec = current.trimStartSec,
                trimEndSec = current.trimEndSec
            )
        }
        _uiState.update { it.copy(snackbarMessage = "Applied preset \"${preset.name}\".") }
    }

    fun deleteCustomPreset(id: String) {
        viewModelScope.launch {
            presetRepository.deleteCustomPreset(id)
            _uiState.update { it.copy(snackbarMessage = "Preset deleted.") }
        }
    }

    fun exportLogToUri(uri: Uri) {
        val app = getApplication<Application>()
        val content = buildExportableLogText()
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = runCatching {
                app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot open output stream for log file.")
            }
            _uiState.update {
                it.copy(
                    snackbarMessage = if (outcome.isSuccess) "Log exported successfully." else "Failed to export log: ${outcome.exceptionOrNull()?.message}"
                )
            }
        }
    }

    fun buildExportableLogText(): String {
        val state = _uiState.value
        return buildString {
            appendLine("FFmpeg Interlace Encoder — Session Log")
            appendLine("Engine: ${state.engineStatus.ffmpegVersion} (${state.engineStatus.packageName})")
            appendLine("Preview Mode: ${state.engineStatus.isPreviewMode}")
            appendLine("Command: ${if (state.isCustomCommandEnabled) state.customCommandText else state.builtCommand.commandString}")
            appendLine("----------------------------------------")
            state.consoleLogs.forEach { appendLine(it) }
        }
    }

    private fun recomputeCommand() {
        _uiState.update { state ->
            val inputLabel = state.selectedSourceName ?: "input.mp4"
            val outputLabel = suggestOutputFilename(inputLabel, state.config)
            val built = commandBuilder.buildCommand(inputLabel, outputLabel, state.config, state.sourceInfo)
            state.copy(
                builtCommand = built,
                customCommandText = if (state.isCustomCommandEnabled) state.customCommandText else built.commandString
            )
        }
    }

    private fun queryFileMeta(uri: Uri): Pair<String, Long> {
        val resolver = getApplication<Application>().contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "video_file"
        var size = 0L
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (_: Throwable) {
            // Fallback to URI segment
        }
        return name to size
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
                else -> "$bytes B"
            }
        }

        fun formatEta(seconds: Long): String {
            val clamped = seconds.coerceAtLeast(0L)
            val h = clamped / 3600
            val m = (clamped % 3600) / 60
            val s = clamped % 60
            return if (h > 0) {
                String.format(Locale.US, "%d:%02d:%02d", h, m, s)
            } else {
                String.format(Locale.US, "%02d:%02d", m, s)
            }
        }
    }
}
