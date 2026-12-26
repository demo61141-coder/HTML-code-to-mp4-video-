package com.example.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.roundToInt

data class AudioSegmentSpec(
    val audioFilePath: String?,
    val durationSec: Double
)

/**
 * Builds a synchronized AAC audio track from one or more clip audio files (inserting exact
 * silence for clips without audio in a multi-part stitch) and muxes it with the H.264 video
 * bitstream without re-encoding video.
 */
object AudioTrackMuxer {

    private const val TAG = "AudioTrackMuxer"
    private const val TARGET_SAMPLE_RATE = 44_100
    private const val TARGET_CHANNELS = 2
    private const val TARGET_BITRATE = 128_000
    private const val BYTES_PER_SAMPLE_FRAME = TARGET_CHANNELS * 2 // 16-bit PCM stereo

    fun muxVideoWithAudioSegments(
        videoOnlyMp4: File,
        segments: List<AudioSegmentSpec>,
        outputMp4: File,
        isCancelled: () -> Boolean
    ): Boolean {
        val hasAnyAudio = segments.any { !it.audioFilePath.isNullOrBlank() && File(it.audioFilePath).exists() }
        if (!hasAnyAudio) {
            videoOnlyMp4.copyTo(outputMp4, overwrite = true)
            return true
        }

        val tempAacMp4 = File(outputMp4.parentFile, "${outputMp4.nameWithoutExtension}_audio_tmp.m4a")
        return try {
            val encodedOk = encodeSegmentsToAacMp4(segments, tempAacMp4, isCancelled)
            if (!encodedOk || !tempAacMp4.exists() || tempAacMp4.length() == 0L) {
                videoOnlyMp4.copyTo(outputMp4, overwrite = true)
                return false
            }
            combineVideoAndAudioTracks(videoOnlyMp4, tempAacMp4, outputMp4, isCancelled)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Audio mux failed, falling back to video-only MP4", t)
            runCatching { videoOnlyMp4.copyTo(outputMp4, overwrite = true) }
            false
        } finally {
            runCatching { tempAacMp4.delete() }
        }
    }

    private fun encodeSegmentsToAacMp4(
        segments: List<AudioSegmentSpec>,
        aacOutputFile: File,
        isCancelled: () -> Boolean
    ): Boolean {
        val aacFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            TARGET_SAMPLE_RATE,
            TARGET_CHANNELS
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, TARGET_BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(aacFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val muxer = MediaMuxer(aacOutputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var audioTrackIdx = -1
        var muxerStarted = false
        val outInfo = MediaCodec.BufferInfo()
        var totalSamplesEncoded = 0L

        fun drainEncoder(endOfStream: Boolean) {
            var retries = 0
            while (true) {
                val outIdx = encoder.dequeueOutputBuffer(outInfo, if (endOfStream) 10_000L else 0L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) break
                        retries++
                        if (retries > 80) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            audioTrackIdx = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        retries = 0
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        val isConfig = (outInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (outBuf != null && !isConfig && outInfo.size > 0 && muxerStarted) {
                            outBuf.position(outInfo.offset)
                            outBuf.limit(outInfo.offset + outInfo.size)
                            muxer.writeSampleData(audioTrackIdx, outBuf, outInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((outInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        fun feedPcmBytes(pcm: ByteArray, length: Int) {
            var offset = 0
            while (offset < length && !isCancelled()) {
                val inIdx = encoder.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val inBuf = encoder.getInputBuffer(inIdx) ?: continue
                    inBuf.clear()
                    val chunk = min(inBuf.remaining(), length - offset)
                    inBuf.put(pcm, offset, chunk)
                    val ptsUs = (totalSamplesEncoded * 1_000_000L) / TARGET_SAMPLE_RATE
                    encoder.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                    totalSamplesEncoded += (chunk / BYTES_PER_SAMPLE_FRAME)
                    offset += chunk
                }
                drainEncoder(endOfStream = false)
            }
        }

        val silenceChunk = ByteArray(4096)

        try {
            for (segment in segments) {
                if (isCancelled()) break
                val targetBytes = (segment.durationSec * TARGET_SAMPLE_RATE).toLong() * BYTES_PER_SAMPLE_FRAME
                var writtenForSegment = 0L

                val path = segment.audioFilePath
                if (!path.isNullOrBlank() && File(path).exists()) {
                    decodeAudioFileToStereo44100(path, isCancelled) { pcmChunk, len ->
                        val remaining = (targetBytes - writtenForSegment).coerceAtLeast(0L)
                        if (remaining > 0L) {
                            val toWrite = min(len.toLong(), remaining).toInt()
                            // Align to 4-byte stereo sample frame
                            val aligned = toWrite - (toWrite % BYTES_PER_SAMPLE_FRAME)
                            if (aligned > 0) {
                                feedPcmBytes(pcmChunk, aligned)
                                writtenForSegment += aligned
                            }
                        }
                    }
                }

                // Pad remainder (or entire clip if silent) with exact silence so stitched audio stays synced
                while (writtenForSegment < targetBytes && !isCancelled()) {
                    val rem = targetBytes - writtenForSegment
                    val chunkLen = min(silenceChunk.size.toLong(), rem).toInt()
                    val aligned = chunkLen - (chunkLen % BYTES_PER_SAMPLE_FRAME)
                    if (aligned <= 0) break
                    feedPcmBytes(silenceChunk, aligned)
                    writtenForSegment += aligned
                }
            }

            // Signal EOS
            var eosSent = false
            var attempts = 0
            while (!eosSent && attempts < 40) {
                val inIdx = encoder.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val ptsUs = (totalSamplesEncoded * 1_000_000L) / TARGET_SAMPLE_RATE
                    encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosSent = true
                }
                drainEncoder(endOfStream = false)
                attempts++
            }
            drainEncoder(endOfStream = true)
            return muxerStarted
        } finally {
            runCatching {
                encoder.stop()
                encoder.release()
            }
            runCatching {
                if (muxerStarted) muxer.stop()
                muxer.release()
            }
        }
    }

    private fun decodeAudioFileToStereo44100(
        filePath: String,
        isCancelled: () -> Boolean,
        onPcm: (ByteArray, Int) -> Unit
    ) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(filePath)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (trackIndex < 0 || trackFormat == null) return

            extractor.selectTrack(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return
            var srcSampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                TARGET_SAMPLE_RATE
            }
            var srcChannels = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                TARGET_CHANNELS
            }

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(trackFormat, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && !isCancelled()) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = decoder.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val raw = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(raw, 0, info.size)
                            val normalized = normalizePcmToStereo44100(raw, srcSampleRate, srcChannels)
                            onPcm(normalized, normalized.size)
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Audio decode warning for $filePath: ${t.message}")
        } finally {
            runCatching {
                decoder?.stop()
                decoder?.release()
            }
            runCatching { extractor.release() }
        }
    }

    private fun normalizePcmToStereo44100(
        rawPcm: ByteArray,
        srcRate: Int,
        srcChannels: Int
    ): ByteArray {
        if (srcRate == TARGET_SAMPLE_RATE && srcChannels == TARGET_CHANNELS) {
            return rawPcm
        }
        val safeChannels = srcChannels.coerceAtLeast(1)
        val safeRate = srcRate.coerceAtLeast(8000)
        val totalSrcSamples = rawPcm.size / 2
        val srcFrames = totalSrcSamples / safeChannels
        if (srcFrames <= 0) return ByteArray(0)

        val srcShorts = ShortArray(totalSrcSamples)
        ByteBuffer.wrap(rawPcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(srcShorts)

        val dstFrames = ((srcFrames.toDouble() * TARGET_SAMPLE_RATE) / safeRate).roundToInt().coerceAtLeast(1)
        val dstBytes = ByteArray(dstFrames * BYTES_PER_SAMPLE_FRAME)
        val dstBuf = ByteBuffer.wrap(dstBytes).order(ByteOrder.LITTLE_ENDIAN)

        val ratio = srcFrames.toDouble() / dstFrames.toDouble()
        for (i in 0 until dstFrames) {
            val srcPos = (i * ratio).toInt().coerceIn(0, srcFrames - 1)
            val base = srcPos * safeChannels
            val left = srcShorts[base]
            val right = if (safeChannels >= 2) srcShorts[base + 1] else left
            dstBuf.putShort(left)
            dstBuf.putShort(right)
        }
        return dstBytes
    }

    private fun combineVideoAndAudioTracks(
        videoMp4: File,
        audioMp4: File,
        outputMp4: File,
        isCancelled: () -> Boolean
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false

        try {
            videoExtractor.setDataSource(videoMp4.absolutePath)
            audioExtractor.setDataSource(audioMp4.absolutePath)

            val vTrackSrc = findTrack(videoExtractor, "video/")
            val aTrackSrc = findTrack(audioExtractor, "audio/")
            require(vTrackSrc >= 0) { "No video track found" }

            videoExtractor.selectTrack(vTrackSrc)
            val vFormat = videoExtractor.getTrackFormat(vTrackSrc)
            val vTrackDst = muxer.addTrack(vFormat)

            var aTrackDst = -1
            if (aTrackSrc >= 0) {
                audioExtractor.selectTrack(aTrackSrc)
                aTrackDst = muxer.addTrack(audioExtractor.getTrackFormat(aTrackSrc))
            }

            muxer.start()
            muxerStarted = true

            val buffer = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()

            // Copy video track (zero re-encoding!)
            var videoDurationUs = 0L
            while (!isCancelled()) {
                info.offset = 0
                info.size = videoExtractor.readSampleData(buffer, 0)
                if (info.size < 0) break
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = mapExtractorFlags(videoExtractor.sampleFlags)
                videoDurationUs = maxOf(videoDurationUs, info.presentationTimeUs)
                muxer.writeSampleData(vTrackDst, buffer, info)
                videoExtractor.advance()
            }

            // Copy audio track trimmed cleanly to video length
            if (aTrackDst >= 0) {
                val maxAudioUs = videoDurationUs + 80_000L
                while (!isCancelled()) {
                    info.offset = 0
                    info.size = audioExtractor.readSampleData(buffer, 0)
                    if (info.size < 0) break
                    val pts = audioExtractor.sampleTime
                    if (pts > maxAudioUs && videoDurationUs > 0L) break
                    info.presentationTimeUs = pts
                    info.flags = mapExtractorFlags(audioExtractor.sampleFlags)
                    muxer.writeSampleData(aTrackDst, buffer, info)
                    audioExtractor.advance()
                }
            }
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            runCatching {
                if (muxerStarted) muxer.stop()
                muxer.release()
            }
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    private fun mapExtractorFlags(extractorFlags: Int): Int {
        var codecFlags = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }
}
