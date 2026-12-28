package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import com.example.data.VideoMetadataInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * Real on-device MP4 video processor using Android MediaMetadataRetriever,
 * MediaExtractor, and MediaMuxer (no external cloud keys or mock outputs).
 */
object VideoProcessor {

    private const val DEFAULT_BUFFER_SIZE = 1024 * 1024 // 1 MB sample buffer

    fun readMetadata(videoFile: File): VideoMetadataInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                .equals("yes", ignoreCase = true)
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: "video/mp4"
            VideoMetadataInfo(
                durationMs = durationMs,
                width = width,
                height = height,
                sizeBytes = videoFile.length(),
                mimeType = mime,
                hasAudio = hasAudio
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun extractKeyframes(
        videoFile: File,
        frameCount: Int = 4,
        maxDimension: Int = 720
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Bitmap>()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) return@withContext emptyList()
            val count = frameCount.coerceIn(1, 6)
            for (i in 0 until count) {
                val timeUs = (durationMs * 1000L * (i + 1)) / (count + 1)
                val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (raw != null) {
                    val scale = max(raw.width, raw.height).toFloat() / maxDimension.toFloat()
                    val resized = if (scale > 1f) {
                        Bitmap.createScaledBitmap(
                            raw,
                            (raw.width / scale).toInt().coerceAtLeast(1),
                            (raw.height / scale).toInt().coerceAtLeast(1),
                            true
                        )
                    } else raw
                    frames.add(resized)
                }
            }
        } finally {
            runCatching { retriever.release() }
        }
        frames
    }

    /**
     * Losslessly trims an MP4/MPEG-4 compatible video between [startMs] and [endMs],
     * optionally keeping or stripping the audio track, and writes a real playable MP4 file.
     */
    suspend fun trimAndProcessVideo(
        context: Context,
        inputFile: File,
        startMs: Long,
        endMs: Long,
        includeAudio: Boolean
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(inputFile.exists()) { "Input video file does not exist." }
            require(endMs > startMs) { "End time must be after start time." }

            val outDir = File(context.filesDir, "media").apply { mkdirs() }
            val suffix = if (includeAudio) "trimmed" else "trimmed_muted"
            val outputFile = File(outDir, "skyro_${suffix}_${System.currentTimeMillis()}.mp4")

            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            var muxerStarted = false

            try {
                extractor.setDataSource(inputFile.absolutePath)
                val trackCount = extractor.trackCount
                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                val trackIndexMap = mutableMapOf<Int, Int>()
                var maxInputSize = DEFAULT_BUFFER_SIZE

                for (i in 0 until trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    val isVideo = mime.startsWith("video/")
                    val isAudio = mime.startsWith("audio/")

                    if (isVideo || (isAudio && includeAudio)) {
                        extractor.selectTrack(i)
                        val dstTrack = muxer.addTrack(format)
                        trackIndexMap[i] = dstTrack
                        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                            val size = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                            if (size > maxInputSize) maxInputSize = size
                        }
                    }
                }

                if (trackIndexMap.isEmpty()) {
                    throw IllegalStateException("No compatible video/audio tracks found in this file.")
                }

                // Preserve rotation metadata if available
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(inputFile.absolutePath)
                    val rotation = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                        ?.toIntOrNull()
                    if (rotation != null) {
                        muxer.setOrientationHint(rotation)
                    }
                } finally {
                    runCatching { retriever.release() }
                }

                val buffer = ByteBuffer.allocate(maxInputSize)
                val bufferInfo = MediaCodec.BufferInfo()
                val startUs = startMs.coerceAtLeast(0L) * 1000L
                val endUs = endMs * 1000L
                val hasVideoTrack = trackIndexMap.keys.any { idx ->
                    extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                }

                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                muxer.start()
                muxerStarted = true

                var startedWriting = false
                var actualStartUs = startUs
                var writtenSamples = 0

                while (true) {
                    bufferInfo.offset = 0
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break

                    val sampleTimeUs = extractor.sampleTime
                    if (sampleTimeUs < 0) break
                    if (startedWriting && sampleTimeUs > endUs) break

                    val srcTrack = extractor.sampleTrackIndex
                    val dstTrack = trackIndexMap[srcTrack]
                    val flags = extractor.sampleFlags
                    val isSync = (flags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0

                    if (dstTrack != null) {
                        if (!startedWriting) {
                            val mime = extractor.getTrackFormat(srcTrack).getString(MediaFormat.KEY_MIME).orEmpty()
                            val canStartHere = if (hasVideoTrack) {
                                mime.startsWith("video/") && isSync
                            } else {
                                sampleTimeUs >= startUs
                            }
                            if (canStartHere) {
                                startedWriting = true
                                actualStartUs = sampleTimeUs
                            }
                        }
                        if (startedWriting) {
                            bufferInfo.size = sampleSize
                            bufferInfo.presentationTimeUs = (sampleTimeUs - actualStartUs).coerceAtLeast(0L)
                            var bufferFlags = 0
                            if (isSync) {
                                bufferFlags = bufferFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                (flags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0
                            ) {
                                bufferFlags = bufferFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
                            }
                            bufferInfo.flags = bufferFlags
                            muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                            writtenSamples++
                        }
                    }
                    extractor.advance()
                }

                if (writtenSamples == 0) {
                    throw IllegalStateException("No playable frames found in the selected trim range.")
                }
            } catch (e: Exception) {
                if (outputFile.exists()) outputFile.delete()
                throw e
            } finally {
                runCatching { extractor.release() }
                if (muxer != null) {
                    if (muxerStarted) {
                        runCatching { muxer.stop() }
                    }
                    runCatching { muxer.release() }
                }
            }

            if (!outputFile.exists() || outputFile.length() == 0L) {
                throw IllegalStateException("Processed video output was empty.")
            }
            outputFile
        }
    }
}
