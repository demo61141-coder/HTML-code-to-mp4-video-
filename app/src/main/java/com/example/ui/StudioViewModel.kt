package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ExportedVideoRecord
import com.example.data.HtmlClipItem
import com.example.data.RenderConfig
import com.example.data.RenderProgressState
import com.example.data.RenderResolution
import com.example.data.SettingsAndHistoryStore
import com.example.data.StitchMode
import com.example.engine.HtmlAnalyzer
import com.example.engine.RenderForegroundService
import com.example.engine.RenderSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StudioUiState(
    val clips: List<HtmlClipItem> = emptyList(),
    val config: RenderConfig = RenderConfig(),
    val isImporting: Boolean = false,
    val previewClip: HtmlClipItem? = null,
    val editingDurationClip: HtmlClipItem? = null,
    val snackbarMessage: String? = null
) {
    val totalDurationSec: Double
        get() = clips.sumOf { it.durationSec }
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val store = SettingsAndHistoryStore(appContext)
    private val clipsCacheDir = File(appContext.cacheDir, "clips").apply { mkdirs() }
    private val audioCacheDir = File(appContext.cacheDir, "clip_audio").apply { mkdirs() }

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val renderState: StateFlow<RenderProgressState> = RenderSessionManager.state

    val exportedVideos: StateFlow<List<ExportedVideoRecord>> = store.exportsHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    init {
        viewModelScope.launch {
            val prefs = store.preferencesFlow.first()
            _uiState.update { state ->
                state.copy(
                    config = state.config.copy(
                        resolution = prefs.defaultResolution,
                        fps = prefs.defaultFps,
                        stitchMode = prefs.defaultStitchMode
                    )
                )
            }
        }
    }

    fun importHtmlUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            val imported = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> copyAndAnalyzeUri(uri) }
            }
            _uiState.update { state ->
                state.copy(
                    clips = state.clips + imported,
                    isImporting = false,
                    snackbarMessage = if (imported.isNotEmpty()) {
                        "${imported.size}টি HTML ফাইল কিউতে যোগ হয়েছে"
                    } else {
                        "HTML ফাইল পড়া যায়নি"
                    }
                )
            }
        }
    }

    fun loadBundledMultiPartDemo() {
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            val demos = withContext(Dispatchers.IO) {
                listOf(
                    copyAndAnalyzeAsset("samples/part1_duniya_2d.html", "Part1_Duniya_Takar_Golam.html"),
                    copyAndAnalyzeAsset("samples/part2_duniya_2d.html", "Part2_Duniya_Takar_Golam.html")
                ).filterNotNull()
            }
            _uiState.update { state ->
                state.copy(
                    clips = state.clips + demos,
                    config = state.config.copy(stitchMode = StitchMode.MERGE_SINGLE),
                    isImporting = false,
                    snackbarMessage = "স্যাম্পল পার্ট ১ + পার্ট ২ জোড়া দেওয়ার জন্য লোড হয়েছে"
                )
            }
        }
    }

    fun loadBundledAudioDemo() {
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            val demo = withContext(Dispatchers.IO) {
                copyAndAnalyzeAsset("samples/part1_with_audio.html", "Duniya_Part1_With_Audio.html")
            }
            _uiState.update { state ->
                state.copy(
                    clips = if (demo != null) state.clips + demo else state.clips,
                    isImporting = false,
                    snackbarMessage = if (demo != null) {
                        "এম্বেডেড অডিওসহ HTML স্যাম্পল লোড হয়েছে"
                    } else {
                        "স্যাম্পল লোড করা যায়নি"
                    }
                )
            }
        }
    }

    fun attachCustomAudioToClip(clipId: String, audioUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                copyAudioUriToCache(audioUri, "clip_${clipId}")
            } ?: return@launch
            val (cachedPath, name) = result
            val audioDuration = withContext(Dispatchers.IO) {
                HtmlAnalyzer.probeAudioDurationSec(cachedPath)
            }
            _uiState.update { state ->
                state.copy(
                    clips = state.clips.map { clip ->
                        if (clip.id == clipId) {
                            clip.copy(
                                customAudioPath = cachedPath,
                                customAudioName = name,
                                durationSec = audioDuration?.takeIf { it in 1.0..1800.0 } ?: clip.durationSec
                            )
                        } else {
                            clip
                        }
                    },
                    snackbarMessage = "অডিও যুক্ত হয়েছে: $name"
                )
            }
        }
    }

    fun removeCustomAudioFromClip(clipId: String) {
        _uiState.update { state ->
            state.copy(
                clips = state.clips.map { clip ->
                    if (clip.id == clipId) clip.copy(customAudioPath = null, customAudioName = null) else clip
                }
            )
        }
    }

    fun attachMasterAudio(audioUri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                copyAudioUriToCache(audioUri, "master_${System.currentTimeMillis()}")
            } ?: return@launch
            val (cachedPath, name) = result
            _uiState.update { state ->
                state.copy(
                    config = state.config.copy(
                        masterAudioPath = cachedPath,
                        masterAudioName = name
                    ),
                    snackbarMessage = "পুরো ভিডিওর অডিও যুক্ত হয়েছে: $name"
                )
            }
        }
    }

    fun clearMasterAudio() {
        _uiState.update { state ->
            state.copy(config = state.config.copy(masterAudioPath = null, masterAudioName = null))
        }
    }

    fun moveClipUp(index: Int) {
        if (index <= 0) return
        _uiState.update { state ->
            val list = state.clips.toMutableList()
            if (index < list.size) {
                val item = list.removeAt(index)
                list.add(index - 1, item)
            }
            state.copy(clips = list)
        }
    }

    fun moveClipDown(index: Int) {
        _uiState.update { state ->
            val list = state.clips.toMutableList()
            if (index >= 0 && index < list.lastIndex) {
                val item = list.removeAt(index)
                list.add(index + 1, item)
            }
            state.copy(clips = list)
        }
    }

    fun removeClip(clipId: String) {
        _uiState.update { state ->
            state.copy(clips = state.clips.filterNot { it.id == clipId })
        }
    }

    fun clearQueue() {
        _uiState.update { it.copy(clips = emptyList()) }
    }

    fun openDurationEditor(clip: HtmlClipItem) {
        _uiState.update { it.copy(editingDurationClip = clip) }
    }

    fun dismissDurationEditor() {
        _uiState.update { it.copy(editingDurationClip = null) }
    }

    fun updateClipDuration(clipId: String, newDurationSec: Double) {
        val clamped = newDurationSec.coerceIn(1.0, 1800.0)
        _uiState.update { state ->
            state.copy(
                clips = state.clips.map { clip ->
                    if (clip.id == clipId) clip.copy(durationSec = clamped) else clip
                },
                editingDurationClip = null
            )
        }
    }

    fun openPreview(clip: HtmlClipItem) {
        _uiState.update { it.copy(previewClip = clip) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewClip = null) }
    }

    fun updateResolution(resolution: RenderResolution) {
        _uiState.update { it.copy(config = it.config.copy(resolution = resolution)) }
        persistCurrentPrefs()
    }

    fun updateFps(fps: Int) {
        _uiState.update { it.copy(config = it.config.copy(fps = fps)) }
        persistCurrentPrefs()
    }

    fun updateStitchMode(mode: StitchMode) {
        _uiState.update { it.copy(config = it.config.copy(stitchMode = mode)) }
        persistCurrentPrefs()
    }

    fun startRender() {
        val state = _uiState.value
        if (state.clips.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "আগে অন্তত ১টি HTML ফাইল যোগ করুন") }
            return
        }
        val activeState = renderState.value
        if (activeState is RenderProgressState.Preparing || activeState is RenderProgressState.Rendering) {
            return
        }
        RenderSessionManager.submitJob(state.clips, state.config)
        RenderForegroundService.start(appContext)
    }

    fun cancelRender() {
        RenderForegroundService.cancel(appContext)
    }

    fun dismissCompletedOrErrorBanner() {
        RenderSessionManager.resetToIdle()
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun deleteExportRecord(record: ExportedVideoRecord) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.delete(Uri.parse(record.contentUri), null, null)
                }
            }
            store.deleteExportedRecord(record.id)
            _uiState.update { it.copy(snackbarMessage = "${record.fileName} মুছে ফেলা হয়েছে") }
        }
    }

    fun buildPlayIntent(record: ExportedVideoRecord): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(record.contentUri), "video/mp4")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildShareIntent(record: ExportedVideoRecord): Intent {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, Uri.parse(record.contentUri))
            putExtra(Intent.EXTRA_SUBJECT, record.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(share, record.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun persistCurrentPrefs() {
        val cfg = _uiState.value.config
        viewModelScope.launch {
            store.savePreferences(cfg.resolution, cfg.fps, cfg.stitchMode)
        }
    }

    private fun copyAndAnalyzeUri(uri: Uri): HtmlClipItem? {
        return try {
            val id = UUID.randomUUID().toString()
            val displayName = resolveDisplayName(uri) ?: "animation_${id.take(6)}.html"
            val targetFile = File(clipsCacheDir, "${id}.html")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val htmlContent = targetFile.readText(Charsets.UTF_8)
            val analysis = HtmlAnalyzer.analyze(
                htmlContent = htmlContent,
                audioOutputDir = audioCacheDir,
                clipId = id
            )
            HtmlClipItem(
                id = id,
                displayName = displayName,
                sourcePath = targetFile.absolutePath,
                durationSec = analysis.detectedDurationSec ?: 60.0,
                detectedDurationSec = analysis.detectedDurationSec,
                hasEmbeddedAudio = analysis.hasEmbeddedAudio,
                embeddedAudioPath = analysis.embeddedAudioPath,
                isWebGL = analysis.isWebGL,
                canvasWidth = analysis.canvasWidth,
                canvasHeight = analysis.canvasHeight,
                fileSizeBytes = targetFile.length()
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun copyAndAnalyzeAsset(assetPath: String, displayName: String): HtmlClipItem? {
        return try {
            val id = UUID.randomUUID().toString()
            val targetFile = File(clipsCacheDir, "${id}.html")
            appContext.assets.open(assetPath).use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            }
            val htmlContent = targetFile.readText(Charsets.UTF_8)
            val analysis = HtmlAnalyzer.analyze(
                htmlContent = htmlContent,
                audioOutputDir = audioCacheDir,
                clipId = id
            )
            HtmlClipItem(
                id = id,
                displayName = displayName,
                sourcePath = targetFile.absolutePath,
                durationSec = analysis.detectedDurationSec ?: 60.0,
                detectedDurationSec = analysis.detectedDurationSec,
                hasEmbeddedAudio = analysis.hasEmbeddedAudio,
                embeddedAudioPath = analysis.embeddedAudioPath,
                isWebGL = analysis.isWebGL,
                canvasWidth = analysis.canvasWidth,
                canvasHeight = analysis.canvasHeight,
                fileSizeBytes = targetFile.length()
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun copyAudioUriToCache(uri: Uri, prefix: String): Pair<String, String>? {
        return try {
            val displayName = resolveDisplayName(uri) ?: "audio.mp3"
            val ext = displayName.substringAfterLast('.', "mp3").take(6)
            val target = File(audioCacheDir, "${prefix}.$ext")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            target.absolutePath to displayName
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
