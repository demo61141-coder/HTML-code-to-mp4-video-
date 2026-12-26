package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ExportsScreen
import com.example.ui.HtmlPreviewOverlay
import com.example.ui.SettingsScreen
import com.example.ui.StudioScreen
import com.example.ui.StudioViewModel
import com.example.ui.theme.Html2Mp4StudioTheme

private enum class StudioTab(
    val routeId: String,
    val labelRes: Int,
    val icon: ImageVector
) {
    STUDIO("studio", R.string.nav_studio, Icons.Filled.MovieCreation),
    EXPORTS("exports", R.string.nav_exports, Icons.Filled.VideoLibrary),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Tune)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            Html2Mp4StudioTheme(darkTheme = true) {
                Html2Mp4AppRoot()
            }
        }
    }
}

@Composable
private fun Html2Mp4AppRoot(
    studioViewModel: StudioViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by studioViewModel.uiState.collectAsStateWithLifecycle()
    val renderState by studioViewModel.renderState.collectAsStateWithLifecycle()
    val exportedVideos by studioViewModel.exportedVideos.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(StudioTab.STUDIO) }
    var pendingAudioClipId by remember { mutableStateOf<String?>(null) }
    var pickingMasterAudio by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            studioViewModel.consumeSnackbar()
        }
    }

    // Return to Studio tab on Back press from secondary tabs
    BackHandler(enabled = currentTab != StudioTab.STUDIO && uiState.previewClip == null) {
        currentTab = StudioTab.STUDIO
    }

    // Zero-permission SAF multi-file HTML document picker
    val htmlPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            studioViewModel.importHtmlUris(uris)
        }
    }

    // Zero-permission SAF audio document picker
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            if (pickingMasterAudio) {
                studioViewModel.attachMasterAudio(uri)
            } else {
                pendingAudioClipId?.let { clipId ->
                    studioViewModel.attachCustomAudioToClip(clipId, uri)
                }
            }
        }
        pickingMasterAudio = false
        pendingAudioClipId = null
    }

    // Runtime notification permission on Android 13+ for background render progress notification
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Proceed with rendering regardless of whether notifications are granted or denied
        studioViewModel.startRender()
    }

    fun requestRenderWithOptionalNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        studioViewModel.startRender()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            StudioTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            tab = tab,
                                            exportsCount = exportedVideos.size
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("nav_tab_${tab.routeId}")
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
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            StudioTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            tab = tab,
                                            exportsCount = exportedVideos.size
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("rail_tab_${tab.routeId}")
                                )
                            }
                        }
                    }

                    when (currentTab) {
                        StudioTab.STUDIO -> {
                            StudioScreen(
                                uiState = uiState,
                                renderState = renderState,
                                onPickHtmlFiles = {
                                    htmlPickerLauncher.launch(
                                        arrayOf("text/html", "application/xhtml+xml", "text/plain")
                                    )
                                },
                                onLoadMultiPartDemo = studioViewModel::loadBundledMultiPartDemo,
                                onLoadAudioDemo = studioViewModel::loadBundledAudioDemo,
                                onClearQueue = studioViewModel::clearQueue,
                                onMoveClipUp = studioViewModel::moveClipUp,
                                onMoveClipDown = studioViewModel::moveClipDown,
                                onDeleteClip = studioViewModel::removeClip,
                                onPreviewClip = studioViewModel::openPreview,
                                onEditDuration = studioViewModel::openDurationEditor,
                                onDismissDurationEditor = studioViewModel::dismissDurationEditor,
                                onSaveDuration = studioViewModel::updateClipDuration,
                                onPickClipAudio = { clipId ->
                                    pickingMasterAudio = false
                                    pendingAudioClipId = clipId
                                    audioPickerLauncher.launch(arrayOf("audio/*"))
                                },
                                onRemoveClipAudio = studioViewModel::removeCustomAudioFromClip,
                                onPickMasterAudio = {
                                    pickingMasterAudio = true
                                    pendingAudioClipId = null
                                    audioPickerLauncher.launch(arrayOf("audio/*"))
                                },
                                onClearMasterAudio = studioViewModel::clearMasterAudio,
                                onSelectResolution = studioViewModel::updateResolution,
                                onSelectFps = studioViewModel::updateFps,
                                onSelectStitchMode = studioViewModel::updateStitchMode,
                                onStartRender = { requestRenderWithOptionalNotificationPermission() },
                                onCancelRender = studioViewModel::cancelRender,
                                onDismissRenderBanner = studioViewModel::dismissCompletedOrErrorBanner,
                                onPlayExport = { record ->
                                    runCatching {
                                        context.startActivity(studioViewModel.buildPlayIntent(record))
                                    }
                                },
                                onShareExport = { record ->
                                    runCatching {
                                        context.startActivity(studioViewModel.buildShareIntent(record))
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        StudioTab.EXPORTS -> {
                            ExportsScreen(
                                exports = exportedVideos,
                                onPlay = { record ->
                                    runCatching {
                                        context.startActivity(studioViewModel.buildPlayIntent(record))
                                    }
                                },
                                onShare = { record ->
                                    runCatching {
                                        context.startActivity(studioViewModel.buildShareIntent(record))
                                    }
                                },
                                onDelete = studioViewModel::deleteExportRecord,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        StudioTab.SETTINGS -> {
                            SettingsScreen(
                                config = uiState.config,
                                onSelectResolution = studioViewModel::updateResolution,
                                onSelectFps = studioViewModel::updateFps,
                                onSelectStitchMode = studioViewModel::updateStitchMode,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Fullscreen interactive HTML preview overlay
        uiState.previewClip?.let { clip ->
            HtmlPreviewOverlay(
                clip = clip,
                onClose = studioViewModel::closePreview
            )
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: StudioTab,
    exportsCount: Int
) {
    if (tab == StudioTab.EXPORTS && exportsCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(exportsCount.coerceAtMost(99).toString()) }
            }
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = stringResource(tab.labelRes)
            )
        }
    } else {
        Icon(
            imageVector = tab.icon,
            contentDescription = stringResource(tab.labelRes)
        )
    }
}
