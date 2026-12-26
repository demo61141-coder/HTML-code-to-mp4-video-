package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class SavedMediaResult(
    val contentUri: Uri,
    val fileName: String,
    val relativePath: String,
    val fileSizeBytes: Long
)

/**
 * Zero-permission Play-Policy compliant MP4 saver:
 * - Android 10+ (API 29+): writes directly to public Movies/HTML2MP4 via MediaStore.Video
 * - Android 7–9 (API 24–28): saves to app Movies directory and exposes via FileProvider
 */
object MediaStoreSaver {

    const val RELATIVE_MOVIE_DIR = "Movies/HTML2MP4"

    fun saveMp4ToGallery(
        context: Context,
        sourceMp4: File,
        desiredFileName: String
    ): SavedMediaResult {
        val safeName = sanitizeFileName(desiredFileName)
        val fileName = if (safeName.endsWith(".mp4", ignoreCase = true)) safeName else "$safeName.mp4"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/HTML2MP4")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }

            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore failed to allocate video entry")

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceMp4).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Cannot open MediaStore output stream")

                val publishValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, publishValues, null, null)

                return SavedMediaResult(
                    contentUri = uri,
                    fileName = fileName,
                    relativePath = "$RELATIVE_MOVIE_DIR/$fileName",
                    fileSizeBytes = sourceMp4.length()
                )
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val moviesDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                "HTML2MP4"
            ).apply { mkdirs() }
            val destFile = File(moviesDir, fileName)
            FileInputStream(sourceMp4).use { input ->
                FileOutputStream(destFile).use { out ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destFile
            )
            return SavedMediaResult(
                contentUri = uri,
                fileName = fileName,
                relativePath = "Movies/HTML2MP4/$fileName",
                fileSizeBytes = destFile.length()
            )
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
        return cleaned.ifBlank { "HTML2MP4_${System.currentTimeMillis()}" }.take(64)
    }
}
