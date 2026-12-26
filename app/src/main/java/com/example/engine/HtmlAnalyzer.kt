package com.example.engine

import android.media.MediaMetadataRetriever
import android.util.Base64
import java.io.File
import java.util.Locale

data class HtmlAnalysisResult(
    val title: String?,
    val detectedDurationSec: Double?,
    val isWebGL: Boolean,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val hasEmbeddedAudio: Boolean,
    val embeddedAudioPath: String?
)

object HtmlAnalyzer {

    private val titleRegex = Regex(
        "<title[^>]*>([^<]+)</title>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val durationConstRegex = Regex(
        """(?:const|let|var)\s+(?:DURATION|TOTAL_DURATION|VIDEO_DURATION|ANIM_DURATION|durationSec)\s*=\s*([0-9]+(?:\.[0-9]+)?)""",
        RegexOption.IGNORE_CASE
    )

    private val durationEndRegex = Regex(
        """(?:Math\.min\s*\([^,]+,\s*([0-9]+(?:\.[0-9]+)?)\s*\)|t\s*>=\s*([0-9]+(?:\.[0-9]+)?))""",
        RegexOption.IGNORE_CASE
    )

    private val canvasTagRegex = Regex(
        """<canvas[^>]*>""",
        RegexOption.IGNORE_CASE
    )

    private val widthAttrRegex = Regex("""width\s*=\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE)
    private val heightAttrRegex = Regex("""height\s*=\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE)

    private val embeddedAudioRegex = Regex(
        """data:audio/([a-zA-Z0-9.+-]+);base64,([A-Za-z0-9+/=\r\n\s]+)""",
        RegexOption.IGNORE_CASE
    )

    fun analyze(
        htmlContent: String,
        audioOutputDir: File? = null,
        clipId: String = "clip"
    ): HtmlAnalysisResult {
        val rawTitle = titleRegex.find(htmlContent)?.groupValues?.getOrNull(1)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val isWebGL = htmlContent.contains("THREE.", ignoreCase = false) ||
            htmlContent.contains("three.min.js", ignoreCase = true) ||
            htmlContent.contains("getContext('webgl", ignoreCase = true) ||
            htmlContent.contains("getContext(\"webgl", ignoreCase = true)

        var canvasW = 1280
        var canvasH = 720
        val canvasTag = canvasTagRegex.find(htmlContent)?.value
        if (canvasTag != null) {
            val w = widthAttrRegex.find(canvasTag)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val h = heightAttrRegex.find(canvasTag)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (w != null && h != null && w in 160..3840 && h in 160..2160) {
                canvasW = w
                canvasH = h
            }
        }

        // Extract embedded Base64 audio if present
        var embeddedAudioPath: String? = null
        var audioDurationSec: Double? = null
        val audioMatch = embeddedAudioRegex.find(htmlContent)
        val hasEmbeddedAudio = audioMatch != null

        if (audioMatch != null && audioOutputDir != null) {
            val mimeSubtype = audioMatch.groupValues[1].lowercase(Locale.US)
            val base64Payload = audioMatch.groupValues[2].replace(Regex("\\s+"), "")
            val ext = when {
                mimeSubtype.contains("mpeg") || mimeSubtype.contains("mp3") -> "mp3"
                mimeSubtype.contains("wav") -> "wav"
                mimeSubtype.contains("ogg") -> "ogg"
                mimeSubtype.contains("mp4") || mimeSubtype.contains("aac") || mimeSubtype.contains("m4a") -> "m4a"
                else -> "mp3"
            }
            try {
                audioOutputDir.mkdirs()
                val outFile = File(audioOutputDir, "${clipId}_embedded.$ext")
                val bytes = Base64.decode(base64Payload, Base64.DEFAULT)
                if (bytes.isNotEmpty()) {
                    outFile.writeBytes(bytes)
                    embeddedAudioPath = outFile.absolutePath
                    audioDurationSec = probeAudioDurationSec(outFile.absolutePath)
                }
            } catch (_: Throwable) {
                embeddedAudioPath = null
            }
        }

        val scriptDuration = detectDurationFromScript(htmlContent)
        val finalDuration = audioDurationSec?.takeIf { it in 1.0..1800.0 }
            ?: scriptDuration?.takeIf { it in 1.0..1800.0 }

        return HtmlAnalysisResult(
            title = rawTitle,
            detectedDurationSec = finalDuration,
            isWebGL = isWebGL,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            hasEmbeddedAudio = hasEmbeddedAudio,
            embeddedAudioPath = embeddedAudioPath
        )
    }

    fun detectDurationFromScript(htmlContent: String): Double? {
        durationConstRegex.find(htmlContent)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let {
            if (it in 1.0..1800.0) return it
        }
        val candidates = durationEndRegex.findAll(htmlContent)
            .mapNotNull { m ->
                (m.groupValues.getOrNull(1)?.toDoubleOrNull()
                    ?: m.groupValues.getOrNull(2)?.toDoubleOrNull())
            }
            .filter { it in 5.0..600.0 }
            .toList()
        return candidates.maxOrNull()
    }

    fun probeAudioDurationSec(filePath: String): Double? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
            if (ms != null && ms > 0L) ms / 1000.0 else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
