package com.ivyclips.mobile

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaExtractor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Offline AVC/AAC encoder. It first creates independent video/audio tracks,
 * then remuxes them by presentation timestamp into one MP4.
 */
class OfflineMp4Encoder {
    fun encode(framesDir: File, wavFile: File, output: File, fps: Int = 10,
               width: Int = 432, height: Int = 768,
               progress: (String) -> Unit = {}) {
        require(framesDir.isDirectory) { "Rendered frame folder is missing." }
        require(wavFile.isFile && wavFile.length() > 44) { "Offline voice-over WAV is missing or empty." }
        val manifest = File(framesDir, "ivy-frames.json")
        require(manifest.isFile) { "Frame manifest is missing." }
        val count = Regex("\"total_frames\"\\s*:\\s*(\\d+)")
            .find(manifest.readText())?.groupValues?.get(1)?.toIntOrNull()
            ?: throw IllegalStateException("Could not read the rendered frame count.")
        require(count > 0) { "No animation frames were rendered." }
        val videoOnly = File(output.parentFile, "ivy-video-track.mp4")
        val audioOnly = File(output.parentFile, "ivy-audio-track.m4a")
        try {
            encodeVideo(framesDir, count, videoOnly, fps, width, height, progress)
            encodeAudio(wavFile, audioOnly, progress)
            mux(videoOnly, audioOnly, output)
        } finally {
            videoOnly.delete()
            audioOnly.delete()
        }
    }

    private fun encodeVideo(dir: File, count: Int, out: File, fps: Int, width: Int, height: Int,
                            progress: (String) -> Unit) {
        val format = MediaFormat.createVideoFormat("video/avc", width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_200_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val codec = MediaCodec.createEncoderByType("video/avc")
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var muxerStarted = false
        val info = MediaCodec.BufferInfo()
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            var outputDone = false
            fun drain(end: Boolean) {
                while (true) {
                    val index = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                    when {
                        index == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                        index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(!muxerStarted) { "Video encoder format changed more than once." }
                            track = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        index >= 0 -> {
                            val buffer = codec.getOutputBuffer(index)
                            if (buffer != null && info.size > 0 && muxerStarted &&
                                (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                muxer.writeSampleData(track, buffer, info)
                            }
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                            codec.releaseOutputBuffer(index, false)
                        }
                    }
                    if (outputDone) return
                }
            }

            for (i in 0 until count) {
                val frame = File(dir, "frame_" + i.toString().padStart(6, '0') + ".jpg")
                require(frame.isFile) { "Rendered frame ${i + 1} is missing." }
                val bitmap = BitmapFactory.decodeFile(frame.absolutePath)
                    ?: throw IllegalStateException("Could not decode rendered frame ${i + 1}.")
                val scaled = if (bitmap.width == width && bitmap.height == height) bitmap
                    else Bitmap.createScaledBitmap(bitmap, width, height, true)
                if (scaled !== bitmap) bitmap.recycle()
                var queued = false
                while (!queued) {
                    val input = codec.dequeueInputBuffer(10_000)
                    if (input >= 0) {
                        val image = codec.getInputImage(input)
                            ?: throw IllegalStateException("AVC encoder did not provide a YUV input image.")
                        try { writeYuv420(scaled, image) } finally { image.close() }
                        codec.queueInputBuffer(input, 0, 0, i.toLong() * 1_000_000L / fps, 0)
                        queued = true
                    }
                    drain(false)
                }
                scaled.recycle()
                drain(false)
                if ((i + 1) % 30 == 0 || i + 1 == count) progress("Encoding video: ${i + 1} / $count frames…")
            }
            var eosQueued = false
            while (!eosQueued) {
                val input = codec.dequeueInputBuffer(10_000)
                if (input >= 0) {
                    codec.queueInputBuffer(input, 0, 0, count.toLong() * 1_000_000L / fps,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosQueued = true
                }
                drain(false)
            }
            while (!outputDone) drain(true)
            check(muxerStarted) { "AVC encoder did not produce a video track." }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            if (muxerStarted) runCatching { muxer.stop() }
            muxer.release()
        }
    }

    private fun writeYuv420(bitmap: Bitmap, image: android.media.Image) {
        val width = bitmap.width
        val height = bitmap.height
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)
        val planes = image.planes
        val yPlane = planes[0]; val uPlane = planes[1]; val vPlane = planes[2]
        val yBuf = yPlane.buffer; val uBuf = uPlane.buffer; val vBuf = vPlane.buffer
        for (row in 0 until height) for (col in 0 until width) {
            val c = argb[row * width + col]
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            val y = ((66*r + 129*g + 25*b + 128) shr 8) + 16
            val index = row * yPlane.rowStride + col * yPlane.pixelStride
            yBuf.put(index, y.coerceIn(0,255).toByte())
        }
        for (row in 0 until height step 2) for (col in 0 until width step 2) {
            var r = 0; var g = 0; var b = 0
            for (dy in 0..1) for (dx in 0..1) {
                val c = argb[(row + dy) * width + col + dx]
                r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255
            }
            r /= 4; g /= 4; b /= 4
            val u = (((-38*r - 74*g + 112*b + 128) shr 8) + 128).coerceIn(0,255).toByte()
            val v = (((112*r - 94*g - 18*b + 128) shr 8) + 128).coerceIn(0,255).toByte()
            val ui = (row / 2) * uPlane.rowStride + (col / 2) * uPlane.pixelStride
            val vi = (row / 2) * vPlane.rowStride + (col / 2) * vPlane.pixelStride
            uBuf.put(ui, u); vBuf.put(vi, v)
        }
    }

    private data class Wav(val bytes: ByteArray, val sampleRate: Int, val channels: Int)

    private fun readPcmWav(file: File): Wav {
        RandomAccessFile(file, "r").use { raf ->
            require(readAscii(raf, 4) == "RIFF") { "Voice-over is not a RIFF WAV file." }
            raf.readInt()
            require(readAscii(raf, 4) == "WAVE") { "Voice-over WAV header is invalid." }
            var format = 0; var channels = 0; var rate = 0; var bits = 0
            var audio = ByteArray(0)
            while (raf.filePointer + 8 <= raf.length()) {
                val id = readAscii(raf, 4)
                val size = Integer.reverseBytes(raf.readInt()).toLong().coerceAtLeast(0)
                val start = raf.filePointer
                when (id) {
                    "fmt " -> {
                        format = readU16(raf); channels = readU16(raf)
                        rate = Integer.reverseBytes(raf.readInt())
                        raf.readInt(); readU16(raf); bits = readU16(raf)
                    }
                    "data" -> {
                        val n = minOf(size, raf.length() - start).toInt()
                        audio = ByteArray(n); raf.readFully(audio)
                    }
                }
                raf.seek((start + size + (size and 1)).coerceAtMost(raf.length()))
            }
            require(format == 1 && bits == 16 && channels in 1..2 && rate in 8000..48000) {
                "Offline voice-over must be 16-bit PCM WAV (mono or stereo)."
            }
            require(audio.isNotEmpty()) { "WAV contains no PCM audio samples." }
            return Wav(audio, rate, channels)
        }
    }

    private fun readAscii(raf: RandomAccessFile, n: Int) = ByteArray(n).also { raf.readFully(it) }.toString(Charsets.US_ASCII)
    private fun readU16(raf: RandomAccessFile) = java.lang.Short.toUnsignedInt(java.lang.Short.reverseBytes(raf.readShort()))

    private fun encodeAudio(wavFile: File, out: File, progress: (String) -> Unit) {
        val wav = readPcmWav(wavFile)
        val format = MediaFormat.createAudioFormat("audio/mp4a-latm", wav.sampleRate, wav.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val codec = MediaCodec.createEncoderByType("audio/mp4a-latm")
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false; var track = -1; var done = false
        val info = MediaCodec.BufferInfo()
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
            var offset = 0; var samplesFed = 0L; var eos = false
            while (!done) {
                if (!eos) {
                    val input = codec.dequeueInputBuffer(10_000)
                    if (input >= 0) {
                        val buffer = codec.getInputBuffer(input)!!
                        buffer.clear()
                        val remaining = wav.bytes.size - offset
                        val length = minOf(buffer.remaining(), remaining)
                        val aligned = length - (length % (2 * wav.channels))
                        if (aligned > 0) {
                            buffer.put(wav.bytes, offset, aligned)
                            val pts = samplesFed * 1_000_000L / wav.sampleRate
                            codec.queueInputBuffer(input, 0, aligned, pts, 0)
                            samplesFed += aligned / (2L * wav.channels)
                            offset += aligned
                        } else {
                            codec.queueInputBuffer(input, 0, 0, samplesFed * 1_000_000L / wav.sampleRate,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eos = true
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true
                    }
                    index >= 0 -> {
                        val buffer = codec.getOutputBuffer(index)
                        if (buffer != null && info.size > 0 && started &&
                            (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            buffer.position(info.offset); buffer.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buffer, info)
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true
                        codec.releaseOutputBuffer(index, false)
                    }
                }
                if (offset > 0 && offset % (wav.sampleRate * wav.channels * 2 * 5) < 16 * 1024)
                    progress("Encoding offline voice-over…")
            }
            check(started) { "AAC encoder did not produce an audio track." }
        } finally {
            runCatching { codec.stop() }; codec.release()
            if (started) runCatching { muxer.stop() }; muxer.release()
        }
    }

    private fun mux(video: File, audio: File, output: File) {
        val v = MediaExtractor(); val a = MediaExtractor()
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            v.setDataSource(video.absolutePath); a.setDataSource(audio.absolutePath)
            val vt = (0 until v.trackCount).first { v.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            val at = (0 until a.trackCount).first { a.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            v.selectTrack(vt); a.selectTrack(at)
            val outV = muxer.addTrack(v.getTrackFormat(vt)); val outA = muxer.addTrack(a.getTrackFormat(at))
            muxer.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            var vTime = v.sampleTime; var aTime = a.sampleTime
            while (vTime >= 0 || aTime >= 0) {
                val takeVideo = aTime < 0 || (vTime >= 0 && vTime <= aTime)
                buffer.clear()
                val size = if (takeVideo) v.readSampleData(buffer, 0) else a.readSampleData(buffer, 0)
                if (size < 0) {
                    if (takeVideo) vTime = -1 else aTime = -1
                } else {
                    val flags = if (takeVideo) v.sampleFlags else a.sampleFlags
                    val pts = if (takeVideo) v.sampleTime else a.sampleTime
                    val info = MediaCodec.BufferInfo().apply { set(0, size, pts, flags) }
                    muxer.writeSampleData(if (takeVideo) outV else outA, buffer, info)
                    if (takeVideo) { v.advance(); vTime = v.sampleTime } else { a.advance(); aTime = a.sampleTime }
                }
            }
        } finally {
            runCatching { muxer.stop() }; muxer.release(); v.release(); a.release()
        }
    }
}
