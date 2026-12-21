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

/**
 * Combines a rendered H.264 MP4 with a locally generated PCM WAV voice-over.
 * WAV PCM is encoded to AAC first because MP4 containers do not accept raw WAV
 * audio as an MP4 audio track.
 */
class OfflineAudioVideoMuxer {
    private data class WavInfo(
        val dataOffset: Long,
        val dataSize: Long,
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int
    )

    private data class EncodedSample(val bytes: ByteArray, val ptsUs: Long, val flags: Int)

    fun mux(videoFile: File, wavFile: File, outputFile: File, status: (String) -> Unit = {}): File {
        require(videoFile.isFile && videoFile.length() > 0L) { "Rendered video is missing." }
        require(wavFile.isFile && wavFile.length() > 44L) { "Offline narration WAV is missing." }
        val wav = readWavInfo(wavFile)
        require(wav.bitsPerSample == 16) { "The installed speech engine returned unsupported WAV audio. 16-bit PCM is required." }
        require(wav.channels in 1..2) { "The narration WAV must be mono or stereo." }

        status("Encoding offline narration to AAC…")
        val encoded = encodeAac(wavFile, wav)
        require(encoded.samples.isNotEmpty()) { "AAC encoding returned no audio samples." }

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            extractor.setDataSource(videoFile.absolutePath)
            var videoTrack = -1
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    videoTrack = i
                    break
                }
            }
            require(videoTrack >= 0) { "The rendered MP4 contains no video track." }

            val activeMuxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer
            val outputVideoTrack = activeMuxer.addTrack(extractor.getTrackFormat(videoTrack))
            val outputAudioTrack = activeMuxer.addTrack(encoded.format)
            activeMuxer.start()
            started = true

            extractor.selectTrack(videoTrack)
            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.set(0, size, extractor.sampleTime.coerceAtLeast(0L), extractor.sampleFlags)
                buffer.position(0)
                buffer.limit(size)
                activeMuxer.writeSampleData(outputVideoTrack, buffer, info)
                extractor.advance()
            }

            for (sample in encoded.samples) {
                val audioBuffer = ByteBuffer.wrap(sample.bytes)
                info.set(0, sample.bytes.size, sample.ptsUs, sample.flags)
                activeMuxer.writeSampleData(outputAudioTrack, audioBuffer, info)
            }
            status("Finished muxing video and AAC narration.")
            return outputFile
        } catch (error: Exception) {
            outputFile.delete()
            throw error
        } finally {
            extractor.release()
            if (started) try { muxer?.stop() } catch (_: Exception) {}
            muxer?.release()
        }
    }

    private data class AacResult(val format: MediaFormat, val samples: List<EncodedSample>)

    private fun encodeAac(file: File, wav: WavInfo): AacResult {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, wav.sampleRate, wav.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val samples = ArrayList<EncodedSample>()
        var outputFormat: MediaFormat? = null
        val info = MediaCodec.BufferInfo()
        var inputEos = false
        var outputEos = false
        var bytesSubmitted = 0L
        val bytesPerFrame = wav.channels * 2
        val chunkSize = 8192 - (8192 % bytesPerFrame)

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            RandomAccessFile(file, "r").use { input ->
                input.seek(wav.dataOffset)
                var remaining = wav.dataSize
                while (!outputEos) {
                    if (!inputEos) {
                        val inputIndex = codec.dequeueInputBuffer(10_000)
                        if (inputIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inputIndex)!!
                            inputBuffer.clear()
                            if (remaining > 0L) {
                                val count = minOf(remaining, chunkSize.toLong(), inputBuffer.remaining().toLong()).toInt()
                                val pcm = ByteArray(count)
                                input.readFully(pcm)
                                inputBuffer.put(pcm)
                                val frames = count / bytesPerFrame
                                val pts = bytesSubmitted / bytesPerFrame * 1_000_000L / wav.sampleRate
                                codec.queueInputBuffer(inputIndex, 0, count, pts, 0)
                                bytesSubmitted += count
                                remaining -= count
                            } else {
                                val pts = bytesSubmitted / bytesPerFrame * 1_000_000L / wav.sampleRate
                                codec.queueInputBuffer(inputIndex, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEos = true
                            }
                        }
                    }

                    when (val outputIndex = codec.dequeueOutputBuffer(info, 10_000)) {
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outputFormat = codec.outputFormat
                        else -> if (outputIndex >= 0) {
                            val output = codec.getOutputBuffer(outputIndex)
                            if (output != null && info.size > 0 &&
                                (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                val copy = ByteArray(info.size)
                                output.position(info.offset)
                                output.limit(info.offset + info.size)
                                output.get(copy)
                                samples.add(EncodedSample(copy, info.presentationTimeUs, info.flags))
                            }
                            outputEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            codec.releaseOutputBuffer(outputIndex, false)
                        }
                    }
                }
            }
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
        }
        return AacResult(outputFormat ?: throw IllegalStateException("AAC encoder did not provide an output format."), samples)
    }

    private fun readWavInfo(file: File): WavInfo {
        RandomAccessFile(file, "r").use { input ->
            require(readFourCc(input) == "RIFF") { "Narration file is not a RIFF WAV file." }
            input.skipBytes(4)
            require(readFourCc(input) == "WAVE") { "Narration file is not a WAV file." }
            var sampleRate = 0
            var channels = 0
            var bits = 0
            var dataOffset = -1L
            var dataSize = 0L
            while (input.filePointer + 8 <= input.length()) {
                val id = readFourCc(input)
                val size = Integer.toUnsignedLong(readIntLE(input))
                val start = input.filePointer
                when (id) {
                    "fmt " -> {
                        val audioFormat = readUnsignedShortLE(input)
                        channels = readUnsignedShortLE(input)
                        sampleRate = readIntLE(input)
                        input.skipBytes(6)
                        bits = readUnsignedShortLE(input)
                        require(audioFormat == 1) { "Narration WAV must contain uncompressed PCM audio." }
                    }
                    "data" -> {
                        dataOffset = start
                        dataSize = minOf(size, input.length() - start)
                    }
                }
                if (dataOffset >= 0L && sampleRate > 0 && channels > 0 && bits > 0) break
                input.seek(start + size + (size and 1L))
            }
            require(dataOffset >= 0L && dataSize > 0L && sampleRate > 0 && channels > 0) {
                "Could not read PCM audio details from the narration WAV."
            }
            return WavInfo(dataOffset, dataSize, sampleRate, channels, bits)
        }
    }

    private fun readFourCc(input: RandomAccessFile): String {
        val bytes = ByteArray(4)
        input.readFully(bytes)
        return String(bytes, Charsets.US_ASCII)
    }

    private fun readIntLE(input: RandomAccessFile): Int {
        val bytes = ByteArray(4)
        input.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
    }

    private fun readUnsignedShortLE(input: RandomAccessFile): Int {
        val bytes = ByteArray(2)
        input.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xffff
    }
}
