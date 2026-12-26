package com.example.data

import android.graphics.Bitmap

enum class RenderResolution(
    val id: String,
    val label: String,
    val badge: String,
    val width: Int,
    val height: Int,
    val bitrate: Int
) {
    TURBO_480P(
        id = "480p",
        label = "480p টার্বো",
        badge = "সবচেয়ে দ্রুত",
        width = 848,
        height = 480,
        bitrate = 2_200_000
    ),
    HD_720P(
        id = "720p",
        label = "720p HD",
        badge = "ব্যালেন্সড",
        width = 1280,
        height = 720,
        bitrate = 4_800_000
    ),
    FHD_1080P(
        id = "1080p",
        label = "1080p FHD",
        badge = "হাই কোয়ালিটি",
        width = 1920,
        height = 1080,
        bitrate = 8_500_000
    );

    companion object {
        fun fromId(id: String?): RenderResolution =
            entries.firstOrNull { it.id == id } ?: HD_720P
    }
}

enum class StitchMode(val id: String) {
    MERGE_SINGLE("merge"),
    SEPARATE_FILES("separate");

    companion object {
        fun fromId(id: String?): StitchMode =
            entries.firstOrNull { it.id == id } ?: MERGE_SINGLE
    }
}

data class HtmlClipItem(
    val id: String,
    val displayName: String,
    val sourcePath: String,
    val durationSec: Double,
    val detectedDurationSec: Double?,
    val hasEmbeddedAudio: Boolean,
    val embeddedAudioPath: String? = null,
    val customAudioPath: String? = null,
    val customAudioName: String? = null,
    val isWebGL: Boolean = false,
    val canvasWidth: Int = 1280,
    val canvasHeight: Int = 720,
    val fileSizeBytes: Long = 0L
) {
    val effectiveAudioPath: String?
        get() = customAudioPath ?: embeddedAudioPath

    val hasAnyAudio: Boolean
        get() = effectiveAudioPath != null
}

data class RenderConfig(
    val resolution: RenderResolution = RenderResolution.HD_720P,
    val fps: Int = 24,
    val stitchMode: StitchMode = StitchMode.MERGE_SINGLE,
    val masterAudioPath: String? = null,
    val masterAudioName: String? = null,
    val outputBaseName: String = ""
)

data class ExportedVideoRecord(
    val id: String,
    val fileName: String,
    val contentUri: String,
    val relativePath: String,
    val durationSec: Double,
    val renderTimeMs: Long,
    val width: Int,
    val height: Int,
    val fps: Int,
    val fileSizeBytes: Long,
    val clipCount: Int,
    val createdAtMs: Long
) {
    val speedMultiplier: Float
        get() = if (renderTimeMs > 0L && durationSec > 0.0) {
            ((durationSec * 1000.0) / renderTimeMs.toDouble()).toFloat()
        } else {
            1f
        }
}

sealed interface RenderProgressState {
    data object Idle : RenderProgressState

    data class Preparing(val message: String) : RenderProgressState

    data class Rendering(
        val currentClipIndex: Int,
        val totalClips: Int,
        val currentClipName: String,
        val renderedFrames: Int,
        val totalFrames: Int,
        val elapsedMs: Long,
        val speedMultiplier: Float,
        val phase: String,
        val previewFrame: Bitmap? = null
    ) : RenderProgressState {
        val progressFraction: Float
            get() = if (totalFrames > 0) {
                (renderedFrames.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }

    data class Completed(
        val outputs: List<ExportedVideoRecord>,
        val totalRenderMs: Long,
        val totalVideoDurationSec: Double
    ) : RenderProgressState {
        val speedMultiplier: Float
            get() = if (totalRenderMs > 0L && totalVideoDurationSec > 0.0) {
                ((totalVideoDurationSec * 1000.0) / totalRenderMs.toDouble()).toFloat()
            } else {
                1f
            }
    }

    data class Error(val message: String) : RenderProgressState
}
