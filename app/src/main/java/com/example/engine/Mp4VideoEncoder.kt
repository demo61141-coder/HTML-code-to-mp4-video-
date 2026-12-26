package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import android.view.Surface
import java.io.File

/**
 * Hardware H.264 MP4 encoder supporting continuous multi-clip frame feeding with exact
 * deterministic presentation timestamps. Uses EglSurfaceUploader for zero-copy GPU upload
 * with a safe Canvas fallback if EGL is unavailable on the host device.
 */
class Mp4VideoEncoder(
    outputFile: File,
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    bitrate: Int
) {
    private val codec: MediaCodec
    private val inputSurface: Surface
    private var eglUploader: EglSurfaceUploader? = null
    private val muxer: MediaMuxer
    private val bufferInfo = MediaCodec.BufferInfo()
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val destRect = Rect(0, 0, width, height)

    private var trackIndex = -1
    private var muxerStarted = false
    private var submittedFrames = 0L
    private var writtenFrames = 0L
    private var lastWrittenPtsUs = -1L

    private val frameDurationUs: Long = 1_000_000L / fps.coerceAtLeast(1)

    init {
        outputFile.parentFile?.mkdirs()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }

        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        inputSurface = codec.createInputSurface()
        codec.start()

        eglUploader = try {
            EglSurfaceUploader(inputSurface)
        } catch (t: Throwable) {
            Log.w(TAG, "EGL surface uploader unavailable, falling back to Surface.lockCanvas", t)
            null
        }

        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    fun encodeFrame(bitmap: Bitmap) {
        val ptsUs = submittedFrames * frameDurationUs
        val ptsNs = ptsUs * 1000L

        val uploader = eglUploader
        if (uploader != null) {
            uploader.uploadFrame(bitmap, width, height, ptsNs)
        } else {
            val canvas: Canvas = inputSurface.lockCanvas(null)
            try {
                canvas.drawBitmap(bitmap, null, destRect, drawPaint)
            } finally {
                inputSurface.unlockCanvasAndPost(canvas)
            }
        }

        submittedFrames++
        drainEncoder(endOfStream = false)
    }

    fun finish() {
        runCatching { codec.signalEndOfInputStream() }
        drainEncoder(endOfStream = true)
    }

    fun release() {
        runCatching { eglUploader?.release() }
        eglUploader = null
        runCatching { inputSurface.release() }
        runCatching {
            codec.stop()
            codec.release()
        }
        runCatching {
            if (muxerStarted) {
                muxer.stop()
            }
            muxer.release()
        }
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val timeoutUs = if (endOfStream) 15_000L else 2_000L
        var eosEmptyRetries = 0

        while (true) {
            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    eosEmptyRetries++
                    if (eosEmptyRetries > 120) break
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outputIndex >= 0 -> {
                    eosEmptyRetries = 0
                    val encodedData = codec.getOutputBuffer(outputIndex)
                    if (encodedData != null) {
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (!isCodecConfig && bufferInfo.size > 0 && muxerStarted) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)

                            // Enforce exact virtual-clock monotonic PTS regardless of host render speed
                            val syntheticPtsUs = writtenFrames * frameDurationUs
                            val safePtsUs = if (syntheticPtsUs <= lastWrittenPtsUs) {
                                lastWrittenPtsUs + frameDurationUs
                            } else {
                                syntheticPtsUs
                            }
                            bufferInfo.presentationTimeUs = safePtsUs
                            lastWrittenPtsUs = safePtsUs
                            writtenFrames++

                            muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        }
                    }
                    codec.releaseOutputBuffer(outputIndex, false)

                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "Mp4VideoEncoder"
    }
}
