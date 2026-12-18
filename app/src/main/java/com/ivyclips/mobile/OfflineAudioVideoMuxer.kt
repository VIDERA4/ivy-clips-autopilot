package com.ivyclips.mobile

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Encodes local PCM WAV narration to AAC and muxes it with a local H.264 MP4. */
class OfflineAudioVideoMuxer {
    fun merge(videoFile: File, wavFile: File, outputFile: File, status: (String) -> Unit): File {
        require(videoFile.exists() && videoFile.length() > 0) { "Rendered video file is missing." }
        require(wavFile.exists() && wavFile.length() > 44) { "Offline voice-over WAV is missing." }
        val aacFile = File(outputFile.parentFile, "ivy-narration-aac.mp4")
        encodePcmWavToAac(wavFile, aacFile)
        status("Combining video and offline narration…")
        mux(videoFile, aacFile, outputFile)
        aacFile.delete()
        return outputFile
    }

    private data class WavData(
        val dataOffset: Long,
        val dataLength: Int,
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int
    )

    private fun readWavHeader(file: File): WavData {
        RandomAccessFile(file, "r").use { raf ->
            require(raf.length() >= 44) { "WAV file is too short." }
            val header = ByteArray(12)
            raf.readFully(header)
            require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(header, 8, 4, Charsets.US_ASCII) == "WAVE") {
                "Voice-over file is not a RIFF/WAVE file."
            }
            var sampleRate = 0
            var channels = 0
            var bits = 0
            var pcm = false
            var dataOffset = -1L
            var dataLength = 0
            while (raf.filePointer + 8 <= raf.length()) {
                val chunkHead = ByteArray(8)
                raf.readFully(chunkHead)
                val id = String(chunkHead, 0, 4, Charsets.US_ASCII)
                val size = ByteBuffer.wrap(chunkHead, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    .toLong() and 0xffffffffL
                val start = raf.filePointer
                when (id) {
                    "fmt " -> {
                        require(size >= 16 && size <= 65536) { "Unsupported WAV format chunk." }
                        val fmt = ByteArray(size.toInt())
                        raf.readFully(fmt)
                        val b = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                        pcm = b.getShort(0).toInt() == 1
                        channels = b.getShort(2).toInt()
                        sampleRate = b.getInt(4)
                        bits = b.getShort(14).toInt()
                    }
                    "data" -> {
                        dataOffset = start
                        dataLength = minOf(size, raf.length() - start).toInt()
                        break
                    }
                }
                raf.seek(start + size + (size and 1L))
            }
            require(pcm && channels in 1..2 && sampleRate in 8000..48000 && bits == 16) {
                "Offline narration must be PCM 16-bit mono or stereo WAV (8–48 kHz)."
            }
            require(dataOffset >= 0 && dataLength > 0) { "WAV file contains no PCM audio data." }
            return WavData(dataOffset, dataLength, sampleRate, channels, bits)
        }
    }

    private fun encodePcmWavToAac(wav: File, output: File) {
        val source = readWavHeader(wav)
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val encoder = MediaCodec.createEncoderByType(mime)
        val format = MediaFormat.createAudioFormat(mime, source.sampleRate, source.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()
        output.parentFile?.mkdirs()
        if (output.exists()) output.delete()
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val info = MediaCodec.BufferInfo()
        var track = -1
        var muxerStarted = false
        var inputBytes = 0
        var eosQueued = false
        val bytesPerSecond = source.sampleRate.toLong() * source.channels * 2L
        try {
            RandomAccessFile(wav, "r").use { raf ->
                raf.seek(source.dataOffset)
                while (true) {
                    if (!eosQueued) {
                        val inputIndex = encoder.dequeueInputBuffer(10000)
                        if (inputIndex >= 0) {
                            val buffer = encoder.getInputBuffer(inputIndex)
                                ?: throw IllegalStateException("AAC encoder input buffer unavailable.")
                            buffer.clear()
                            val remaining = source.dataLength - inputBytes
                            if (remaining <= 0) {
                                val pts = inputBytes.toLong() * 1_000_000L / bytesPerSecond
                                encoder.queueInputBuffer(inputIndex, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                eosQueued = true
                            } else {
                                val count = minOf(buffer.remaining(), remaining)
                                val chunk = ByteArray(count)
                                raf.readFully(chunk)
                                buffer.put(chunk)
                                val pts = inputBytes.toLong() * 1_000_000L / bytesPerSecond
                                encoder.queueInputBuffer(inputIndex, 0, count, pts, 0)
                                inputBytes += count
                            }
                        }
                    }
                    val outputIndex = encoder.dequeueOutputBuffer(info, 10000)
                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(!muxerStarted) { "AAC encoder changed format more than once." }
                            track = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outputIndex >= 0 -> {
                            val buffer = encoder.getOutputBuffer(outputIndex)
                            if (buffer != null && info.size > 0 &&
                                info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                check(muxerStarted && track >= 0) { "AAC output arrived before track initialization." }
                                muxer.writeSampleData(track, buffer, info)
                            }
                            val done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            encoder.releaseOutputBuffer(outputIndex, false)
                            if (done) break
                        }
                    }
                }
            }
        } finally {
            try { encoder.stop() } catch (_: Exception) {}
            encoder.release()
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
            muxer.release()
        }
        check(output.exists() && output.length() > 256) { "AAC narration encoding failed." }
    }

    private fun mux(video: File, audio: File, output: File) {
        if (output.exists()) output.delete()
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            videoExtractor.setDataSource(video.absolutePath)
            audioExtractor.setDataSource(audio.absolutePath)
            var videoTrack = -1
            var audioTrack = -1
            for (i in 0 until videoExtractor.trackCount) {
                val format = videoExtractor.getTrackFormat(i)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    videoExtractor.selectTrack(i)
                    videoTrack = muxer.addTrack(format)
                    break
                }
            }
            for (i in 0 until audioExtractor.trackCount) {
                val format = audioExtractor.getTrackFormat(i)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audioExtractor.selectTrack(i)
                    audioTrack = muxer.addTrack(format)
                    break
                }
            }
            check(videoTrack >= 0 && audioTrack >= 0) { "Could not locate both H.264 video and AAC audio tracks." }
            muxer.start()
            started = true
            copySamples(videoExtractor, muxer, videoTrack)
            copySamples(audioExtractor, muxer, audioTrack)
        } finally {
            videoExtractor.release()
            audioExtractor.release()
            try { if (started) muxer.stop() } catch (_: Exception) {}
            muxer.release()
        }
        check(output.exists() && output.length() > 1024) { "Final MP4 muxing failed." }
    }

    private fun copySamples(extractor: MediaExtractor, muxer: MediaMuxer, track: Int) {
        val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.offset = 0
            info.size = size
            info.presentationTimeUs = extractor.sampleTime
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(track, buffer, info)
            if (!extractor.advance()) break
        }
    }
}
