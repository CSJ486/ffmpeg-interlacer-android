package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.EncoderMode
import com.example.ui.screens.EncoderStudioScreen
import com.example.ui.screens.PresetsAndAboutScreen
import com.example.ui.screens.PreviewAndFieldsScreen
import com.example.ui.screens.QueueAndMonitorScreen
import com.example.ui.theme.FFmpegInterlaceTheme
import com.example.viewmodel.BatchJobStatus
import com.example.viewmodel.EncoderViewModel

private enum class AppDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    STUDIO("studio", R.string.nav_studio, Icons.Filled.Tune, Icons.Outlined.Tune),
    QUEUE("queue", R.string.nav_queue, Icons.Filled.PlaylistPlay, Icons.Outlined.PlaylistPlay),
    PREVIEW("preview", R.string.nav_preview, Icons.Filled.Compare, Icons.Outlined.Compare),
    PRESETS("presets", R.string.nav_presets, Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks)
}

private enum class PendingOutputAction {
    ENCODE_NOW,
    ADD_TO_QUEUE,
    TEST_ENCODE_10S
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: EncoderViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()

            FFmpegInterlaceTheme(themePreference = state.themePreference) {
                FFmpegInterlaceApp(viewModel = vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FFmpegInterlaceApp(
    viewModel: EncoderViewModel
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentDestination by remember { mutableStateOf(AppDestination.STUDIO) }
    var pendingOutputAction by remember { mutableStateOf(PendingOutputAction.ENCODE_NOW) }

    // Return to Studio on Back press from secondary tabs
    BackHandler(enabled = currentDestination != AppDestination.STUDIO) {
        currentDestination = AppDestination.STUDIO
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Runtime notification permission for Android 13+ Foreground Service progress
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Foreground service works even if user denies notification display; continue seamlessly.
    }

    val requestNotificationPermissionIfNeeded: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // SAF Input Video Picker (zero storage permission needed)
    val openSourceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onSourceSelected(uri)
        }
    }

    // SAF Output Picker for .vob/.mpg/.mpeg MUST use application/octet-stream so extensions stay unchanged
    val createMpeg2OutputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            when (pendingOutputAction) {
                PendingOutputAction.ENCODE_NOW -> {
                    viewModel.enqueueJob(uri, runImmediately = true)
                    currentDestination = AppDestination.QUEUE
                }
                PendingOutputAction.ADD_TO_QUEUE -> {
                    viewModel.enqueueJob(uri, runImmediately = false)
                }
                PendingOutputAction.TEST_ENCODE_10S -> {
                    viewModel.start10SecondTestEncode(uri)
                    currentDestination = AppDestination.QUEUE
                }
            }
        }
    }

    // SAF Output Picker for Mode 2 MP4
    val createMp4OutputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) {
            when (pendingOutputAction) {
                PendingOutputAction.ENCODE_NOW -> {
                    viewModel.enqueueJob(uri, runImmediately = true)
                    currentDestination = AppDestination.QUEUE
                }
                PendingOutputAction.ADD_TO_QUEUE -> {
                    viewModel.enqueueJob(uri, runImmediately = false)
                }
                PendingOutputAction.TEST_ENCODE_10S -> {
                    viewModel.start10SecondTestEncode(uri)
                    currentDestination = AppDestination.QUEUE
                }
            }
        }
    }

    // SAF Export Log Picker
    val exportLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            viewModel.exportLogToUri(uri)
        }
    }

    val launchOutputPicker: (PendingOutputAction) -> Unit = { action ->
        requestNotificationPermissionIfNeeded()
        pendingOutputAction = action
        val isTest = action == PendingOutputAction.TEST_ENCODE_10S
        val suggestedName = viewModel.suggestOutputFilename(isTest10s = isTest)
        if (state.config.mode == EncoderMode.INTERLACE_MPEG2) {
            createMpeg2OutputLauncher.launch(suggestedName)
        } else {
            createMp4OutputLauncher.launch(suggestedName)
        }
    }

    val copyToClipboard: (String, String) -> Unit = { label, text ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    val activeQueueBadgeCount = state.batchQueue.count {
        it.status == BatchJobStatus.QUEUED || it.status == BatchJobStatus.RUNNING
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 720.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = if (state.engineStatus.isPreviewMode) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                }
                            ) {
                                Text(
                                    text = if (state.engineStatus.isPreviewMode) "PREVIEW" else "GPL ENGINE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.engineStatus.isPreviewMode) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                modifier = Modifier.testTag("nav_${dest.route}"),
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        selected = selected,
                                        queueBadgeCount = activeQueueBadgeCount
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                modifier = Modifier.testTag("rail_${dest.route}"),
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        selected = selected,
                                        queueBadgeCount = activeQueueBadgeCount
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentDestination) {
                        AppDestination.STUDIO -> EncoderStudioScreen(
                            state = state,
                            onPickSource = {
                                openSourceLauncher.launch(arrayOf("video/*", "application/octet-stream"))
                            },
                            onApplySuggested = { viewModel.applySuggestedSettings() },
                            onUpdateConfig = { viewModel.updateConfig(it) },
                            onToggleCustomCommand = { viewModel.setCustomCommandEnabled(it) },
                            onUpdateCustomCommand = { viewModel.updateCustomCommandText(it) },
                            onResetCustomCommand = { viewModel.resetCustomCommand() },
                            onCopyCommand = { cmd -> copyToClipboard("FFmpeg Command", cmd) },
                            onEncodeNow = { launchOutputPicker(PendingOutputAction.ENCODE_NOW) },
                            onAddToQueue = { launchOutputPicker(PendingOutputAction.ADD_TO_QUEUE) },
                            onRun10sTest = { launchOutputPicker(PendingOutputAction.TEST_ENCODE_10S) }
                        )

                        AppDestination.QUEUE -> QueueAndMonitorScreen(
                            state = state,
                            onStartQueue = {
                                requestNotificationPermissionIfNeeded()
                                viewModel.startQueueProcessing()
                            },
                            onCancelEncoding = { viewModel.cancelEncoding() },
                            onRemoveJob = { viewModel.removeBatchJob(it) },
                            onClearCompleted = { viewModel.clearCompletedJobs() },
                            onCopyLog = { copyToClipboard("FFmpeg Log", viewModel.buildExportableLogText()) },
                            onExportLog = {
                                exportLogLauncher.launch("ffmpeg_interlace_log_${System.currentTimeMillis()}.txt")
                            }
                        )

                        AppDestination.PREVIEW -> PreviewAndFieldsScreen(
                            state = state,
                            onUpdateTimestamp = { viewModel.updatePreviewTimestamp(it) },
                            onRenderPreview = { viewModel.generatePreviewAndFields() },
                            onRun10sTestEncode = { launchOutputPicker(PendingOutputAction.TEST_ENCODE_10S) }
                        )

                        AppDestination.PRESETS -> PresetsAndAboutScreen(
                            state = state,
                            onSavePreset = { viewModel.saveCustomPreset(it) },
                            onApplyPreset = {
                                viewModel.applyCustomPreset(it)
                                currentDestination = AppDestination.STUDIO
                            },
                            onDeletePreset = { viewModel.deleteCustomPreset(it) },
                            onApplyBuiltInConfig = { cfg, _ ->
                                viewModel.updateConfig { cfg }
                                currentDestination = AppDestination.STUDIO
                            },
                            onChangeTheme = { viewModel.setThemePreference(it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIcon(
    dest: AppDestination,
    selected: Boolean,
    queueBadgeCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    val label = stringResource(dest.labelRes)
    if (dest == AppDestination.QUEUE && queueBadgeCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(queueBadgeCount.toString()) }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
