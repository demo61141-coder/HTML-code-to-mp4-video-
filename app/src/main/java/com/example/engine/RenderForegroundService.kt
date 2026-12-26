package com.example.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ExportedVideoRecord
import com.example.data.HtmlClipItem
import com.example.data.RenderConfig
import com.example.data.RenderProgressState
import com.example.data.SettingsAndHistoryStore
import com.example.data.StitchMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Background ForegroundService that renders queued HTML animations into MP4 video(s)
 * faster than real-time and auto-saves directly to Movies/HTML2MP4 so users can switch
 * apps and multitask freely.
 */
class RenderForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var store: SettingsAndHistoryStore

    override fun onCreate() {
        super.onCreate()
        store = SettingsAndHistoryStore(applicationContext)
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            RenderSessionManager.requestCancel()
            return START_NOT_STICKY
        }

        val jobSpec = RenderSessionManager.consumeJob()
        if (jobSpec == null || jobSpec.clips.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundSafely(
            buildProgressNotification(
                title = getString(R.string.render_status_preparing),
                content = getString(R.string.render_bg_hint),
                progress = 0,
                max = 100,
                indeterminate = true
            )
        )

        activeJob?.cancel()
        activeJob = serviceScope.launch {
            executeRenderJob(jobSpec.clips, jobSpec.config)
        }

        return START_NOT_STICKY
    }

    private suspend fun executeRenderJob(clips: List<HtmlClipItem>, config: RenderConfig) {
        acquireWakeLock()
        val overallStartMs = SystemClock.elapsedRealtime()
        val renderTempDir = File(cacheDir, "renders").apply { mkdirs() }
        val width = config.resolution.width
        val height = config.resolution.height
        val fps = config.fps.coerceIn(12, 60)

        val renderer = WebViewFrameRenderer(applicationContext, width, height)
        val exportedList = mutableListOf<ExportedVideoRecord>()

        try {
            val groups: List<List<HtmlClipItem>> = when (config.stitchMode) {
                StitchMode.MERGE_SINGLE -> listOf(clips)
                StitchMode.SEPARATE_FILES -> clips.map { listOf(it) }
            }

            val totalFramesAll = clips.sumOf { max(1, (it.durationSec * fps).roundToInt()) }
            var globalRenderedFrames = 0
            var lastNotifyMs = 0L
            var lastUiMs = 0L
            var lastPreviewBitmap: Bitmap? = null

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

            for ((groupIdx, groupClips) in groups.withIndex()) {
                if (RenderSessionManager.cancelRequested.get()) break

                val groupStartMs = SystemClock.elapsedRealtime()
                val rawVideoFile = File(renderTempDir, "raw_${timestamp}_$groupIdx.mp4")
                val finalMp4File = File(renderTempDir, "final_${timestamp}_$groupIdx.mp4")

                val encoder = Mp4VideoEncoder(
                    outputFile = rawVideoFile,
                    width = width,
                    height = height,
                    fps = fps,
                    bitrate = config.resolution.bitrate
                )

                var encoderReleased = false
                try {
                    for ((localClipIdx, clip) in groupClips.withIndex()) {
                        if (RenderSessionManager.cancelRequested.get()) break
                        val displayClipIndex = if (config.stitchMode == StitchMode.MERGE_SINGLE) {
                            localClipIdx
                        } else {
                            groupIdx
                        }

                        renderer.renderClipFrames(
                            clip = clip,
                            fps = fps,
                            isCancelled = { RenderSessionManager.cancelRequested.get() },
                            onFrameRendered = { frameBitmap, _, _ ->
                                withContext(Dispatchers.Default) {
                                    encoder.encodeFrame(frameBitmap)
                                }
                                globalRenderedFrames++

                                val nowMs = SystemClock.elapsedRealtime()
                                val elapsedMs = (nowMs - overallStartMs).coerceAtLeast(1L)
                                val renderedVideoMs = (globalRenderedFrames * 1000.0) / fps.toDouble()
                                val speed = (renderedVideoMs / elapsedMs.toDouble()).toFloat().coerceAtLeast(0.1f)

                                if (nowMs - lastUiMs >= 160L || globalRenderedFrames == totalFramesAll) {
                                    lastUiMs = nowMs
                                    val thumb = runCatching {
                                        Bitmap.createScaledBitmap(frameBitmap, 320, 180, false)
                                    }.getOrNull()
                                    if (thumb != null) {
                                        lastPreviewBitmap = thumb
                                    }
                                    RenderSessionManager.updateState(
                                        RenderProgressState.Rendering(
                                            currentClipIndex = displayClipIndex,
                                            totalClips = clips.size,
                                            currentClipName = clip.displayName,
                                            renderedFrames = globalRenderedFrames,
                                            totalFrames = totalFramesAll,
                                            elapsedMs = elapsedMs,
                                            speedMultiplier = speed,
                                            phase = getString(R.string.render_status_encoding),
                                            previewFrame = lastPreviewBitmap
                                        )
                                    )
                                }

                                if (nowMs - lastNotifyMs >= 650L) {
                                    lastNotifyMs = nowMs
                                    val pct = ((globalRenderedFrames * 100f) / totalFramesAll.coerceAtLeast(1))
                                        .roundToInt().coerceIn(0, 100)
                                    val speedStr = String.format(Locale.US, "%.1fx", speed)
                                    updateNotification(
                                        buildProgressNotification(
                                            title = "${getString(R.string.render_status_encoding)} ($pct%)",
                                            content = "${clip.displayName} • স্পিড $speedStr",
                                            progress = pct,
                                            max = 100,
                                            indeterminate = false
                                        )
                                    )
                                }
                            }
                        )
                    }

                    if (!RenderSessionManager.cancelRequested.get()) {
                        encoder.finish()
                    }
                } finally {
                    encoder.release()
                    encoderReleased = true
                }

                if (RenderSessionManager.cancelRequested.get()) {
                    runCatching { rawVideoFile.delete() }
                    runCatching { finalMp4File.delete() }
                    break
                }

                // Phase 2: Mux audio if master audio or any clip audio exists
                val groupDurationSec = groupClips.sumOf { it.durationSec }
                val audioSegments = if (!config.masterAudioPath.isNullOrBlank()) {
                    listOf(AudioSegmentSpec(config.masterAudioPath, groupDurationSec))
                } else {
                    groupClips.map { AudioSegmentSpec(it.effectiveAudioPath, it.durationSec) }
                }

                val hasAudio = audioSegments.any { !it.audioFilePath.isNullOrBlank() }
                if (hasAudio) {
                    val elapsedNow = SystemClock.elapsedRealtime() - overallStartMs
                    RenderSessionManager.updateState(
                        RenderProgressState.Rendering(
                            currentClipIndex = groupClips.lastIndex.coerceAtLeast(0),
                            totalClips = clips.size,
                            currentClipName = groupClips.first().displayName,
                            renderedFrames = globalRenderedFrames,
                            totalFrames = totalFramesAll,
                            elapsedMs = elapsedNow,
                            speedMultiplier = ((globalRenderedFrames * 1000.0 / fps) / elapsedNow.coerceAtLeast(1L)).toFloat(),
                            phase = getString(R.string.render_status_muxing),
                            previewFrame = lastPreviewBitmap
                        )
                    )
                    updateNotification(
                        buildProgressNotification(
                            title = getString(R.string.render_status_muxing),
                            content = groupClips.first().displayName,
                            progress = 96,
                            max = 100,
                            indeterminate = true
                        )
                    )
                }

                AudioTrackMuxer.muxVideoWithAudioSegments(
                    videoOnlyMp4 = rawVideoFile,
                    segments = audioSegments,
                    outputMp4 = finalMp4File,
                    isCancelled = { RenderSessionManager.cancelRequested.get() }
                )

                // Phase 3: Auto-save directly to Gallery / Movies/HTML2MP4
                val outputName = buildOutputFileName(config, groupClips, groupIdx, timestamp)
                val saved = MediaStoreSaver.saveMp4ToGallery(
                    context = applicationContext,
                    sourceMp4 = finalMp4File,
                    desiredFileName = outputName
                )

                val groupRenderMs = (SystemClock.elapsedRealtime() - groupStartMs).coerceAtLeast(1L)
                exportedList.add(
                    ExportedVideoRecord(
                        id = UUID.randomUUID().toString(),
                        fileName = saved.fileName,
                        contentUri = saved.contentUri.toString(),
                        relativePath = saved.relativePath,
                        durationSec = groupDurationSec,
                        renderTimeMs = groupRenderMs,
                        width = width,
                        height = height,
                        fps = fps,
                        fileSizeBytes = saved.fileSizeBytes,
                        clipCount = groupClips.size,
                        createdAtMs = System.currentTimeMillis()
                    )
                )

                // Clean temp files right away to save mobile storage
                runCatching { rawVideoFile.delete() }
                runCatching { finalMp4File.delete() }
            }

            if (RenderSessionManager.cancelRequested.get()) {
                RenderSessionManager.resetToIdle()
            } else if (exportedList.isNotEmpty()) {
                store.addExportedRecords(exportedList)
                val totalRenderMs = (SystemClock.elapsedRealtime() - overallStartMs).coerceAtLeast(1L)
                val totalVideoSec = clips.sumOf { it.durationSec }
                RenderSessionManager.updateState(
                    RenderProgressState.Completed(
                        outputs = exportedList,
                        totalRenderMs = totalRenderMs,
                        totalVideoDurationSec = totalVideoSec
                    )
                )
                postCompletionNotification(exportedList, totalRenderMs, totalVideoSec)
            } else {
                RenderSessionManager.updateState(
                    RenderProgressState.Error("কোনো ফ্রেম রেন্ডার করা যায়নি।")
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Render job failed", t)
            RenderSessionManager.updateState(
                RenderProgressState.Error(t.message ?: "রেন্ডার চলাকালীন অপ্রত্যাশিত ত্রুটি হয়েছে।")
            )
        } finally {
            runCatching { renderer.destroyCurrentWebView() }
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun buildOutputFileName(
        config: RenderConfig,
        groupClips: List<HtmlClipItem>,
        groupIdx: Int,
        timestamp: String
    ): String {
        val customBase = config.outputBaseName.trim()
        if (customBase.isNotBlank()) {
            return if (config.stitchMode == StitchMode.MERGE_SINGLE) {
                "${customBase}_$timestamp.mp4"
            } else {
                "${customBase}_part${groupIdx + 1}_$timestamp.mp4"
            }
        }
        val firstClean = groupClips.first().displayName
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_\\-\\u0980-\\u09FF]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "HTML_Video" }

        return if (groupClips.size > 1) {
            "${firstClean}_stitched_${groupClips.size}parts_$timestamp.mp4"
        } else {
            "${firstClean}_$timestamp.mp4"
        }
    }

    private fun startForegroundSafely(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID_PROGRESS, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildProgressNotification(
        title: String,
        content: String,
        progress: Int,
        max: Int,
        indeterminate: Boolean
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RenderForegroundService::class.java).apply {
                action = ACTION_CANCEL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, progress, indeterminate)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_cancel_render), cancelIntent)
            .build()
    }

    private fun updateNotification(notification: Notification) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID_PROGRESS, notification)
    }

    private fun postCompletionNotification(
        outputs: List<ExportedVideoRecord>,
        renderMs: Long,
        videoSec: Double
    ) {
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val renderSec = renderMs / 1000.0
        val summary = if (outputs.size == 1) {
            "${outputs.first().fileName} • ${String.format(Locale.US, "%.1fs", videoSec)} ভিডিও মাত্র ${String.format(Locale.US, "%.1fs", renderSec)}-এ সেভ হয়েছে"
        } else {
            "${outputs.size}টি MP4 অটো-সেভ হয়েছে (${String.format(Locale.US, "%.1fs", renderSec)})"
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_complete_title))
            .setContentText(summary)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID_COMPLETE, notification)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HTML2MP4:RenderWakeLock").apply {
            setReferenceCounted(false)
            acquire(20 * 60 * 1000L) // 20-minute safety timeout
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    override fun onDestroy() {
        activeJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RenderForegroundService"
        private const val CHANNEL_ID = "html2mp4_render_channel"
        private const val NOTIFICATION_ID_PROGRESS = 2001
        private const val NOTIFICATION_ID_COMPLETE = 2002
        const val ACTION_CANCEL = "com.example.action.CANCEL_RENDER"

        fun start(context: Context) {
            val intent = Intent(context, RenderForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            RenderSessionManager.requestCancel()
            val intent = Intent(context, RenderForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            runCatching { context.startService(intent) }
        }
    }
}
