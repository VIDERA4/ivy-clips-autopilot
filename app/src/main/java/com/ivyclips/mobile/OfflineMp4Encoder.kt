package com.ivyclips.mobile

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.File
import java.nio.ByteBuffer

/**
 * Encodes a sequence of local portrait frames as an H.264 MP4 video track.
 *
 * This class intentionally handles the video track only. Audio muxing is a separate
 * stage so the app can validate frame rendering and video encoding independently.
 */
class OfflineMp4Encoder {
    fun encode(
        frames: Sequence<Bitmap>,
        output: File,
        width: Int = 720,
        height: Int = 1280,
        frameRate: Int = 15,
        bitRate: Int = 3_000_000,
        onFrameEncoded: (Int) -> Unit = {}
    ): File {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) {
            "H.264 YUV frame dimensions must be positive even numbers."
        }
        require(frameRate in 1..60) { "Frame rate must be between 1 and 60." }
        output.parentFile?.mkdirs()
        if (output.exists() && !output.delete()) {
            throw IllegalStateException("Could not replace the previous MP4 output.")
        }

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        val info = MediaCodec.BufferInfo()
        val pixelScratch = IntArray(width * height)
        var frameNumber = 0L
        var inputEnded = false

        try {
            val supportedColors = codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).colorFormats
            check(supportedColors.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)) {
                "This phone's H.264 encoder does not expose flexible YUV420 input."
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            fun drain(endOfStream: Boolean) {
                var keepDraining = true
                var emptyPolls = 0
                while (keepDraining) {
                    val outputIndex = codec.dequeueOutputBuffer(info, if (endOfStream) 1_000 else 0)
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            emptyPolls++
                            if (!endOfStream || emptyPolls >= 30) keepDraining = false
                        }
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(!muxerStarted) { "Encoder changed output format more than once." }
                            trackIndex = muxer!!.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outputIndex >= 0 -> {
                            emptyPolls = 0
                            val encoded = codec.getOutputBuffer(outputIndex)
                                ?: throw IllegalStateException("Encoder returned an empty output buffer.")
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                info.size = 0
                            }
                            if (info.size > 0) {
                                check(muxerStarted) { "Encoder produced media before its format was ready." }
                                encoded.position(info.offset)
                                encoded.limit(info.offset + info.size)
                                muxer!!.writeSampleData(trackIndex, encoded, info)
                            }
                            val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(outputIndex, false)
                            if (eos) keepDraining = false
                        }
                    }
                }
            }

            for (bitmap in frames) {
                require(bitmap.width == width && bitmap.height == height) {
                    "Every rendered frame must be exactly ${width}x${height}."
                }
                var inputIndex = codec.dequeueInputBuffer(10_000)
                while (inputIndex < 0) {
                    drain(false)
                    inputIndex = codec.dequeueInputBuffer(10_000)
                }
                val image = codec.getInputImage(inputIndex)
                    ?: throw IllegalStateException("This Android encoder did not expose a YUV input image.")
                try {
                    writeBitmapAsYuv420(bitmap, image.planes, pixelScratch)
                } finally {
                    image.close()
                }
                val ptsUs = frameNumber * 1_000_000L / frameRate
                codec.queueInputBuffer(inputIndex, 0, width * height * 3 / 2, ptsUs, 0)
                frameNumber++
                drain(false)
                bitmap.recycle()
                onFrameEncoded(frameNumber.toInt())
            }

            check(frameNumber > 0L) { "The scene renderer produced no frames." }
            val eosIndex = codec.dequeueInputBuffer(10_000)
            if (eosIndex < 0) throw IllegalStateException("Timed out while finishing the video encoder.")
            codec.queueInputBuffer(
                eosIndex, 0, 0,
                frameNumber * 1_000_000L / frameRate,
                MediaCodec.BUFFER_FLAG_END_OF_STREAM
            )
            inputEnded = true
            drain(true)
            check(muxerStarted) { "The video encoder did not produce an MP4 track." }
            return output
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            if (muxerStarted) {
                try { muxer?.stop() } catch (_: Exception) {}
            }
            muxer?.release()
            if (!inputEnded && output.exists()) output.delete()
        }
    }

    private fun writeBitmapAsYuv420(
        bitmap: Bitmap,
        planes: Array<android.media.Image.Plane>,
        pixels: IntArray
    ) {
        require(planes.size == 3) { "Expected three YUV420 image planes." }
        val width = bitmap.width
        val height = bitmap.height
        require(pixels.size >= width * height) { "Reusable pixel buffer is too small." }
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuffer = yPlane.buffer
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer

        for (row in 0 until height) {
            for (col in 0 until width) {
                val color = pixels[row * width + col]
                val r = (color shr 16) and 0xff
                val g = (color shr 8) and 0xff
                val b = color and 0xff
                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                val index = row * yPlane.rowStride + col * yPlane.pixelStride
                yBuffer.put(index, y.toByte())

                if (row % 2 == 0 && col % 2 == 0) {
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val chromaRow = row / 2
                    val chromaCol = col / 2
                    val uIndex = chromaRow * uPlane.rowStride + chromaCol * uPlane.pixelStride
                    val vIndex = chromaRow * vPlane.rowStride + chromaCol * vPlane.pixelStride
                    uBuffer.put(uIndex, u.toByte())
                    vBuffer.put(vIndex, v.toByte())
                }
            }
        }
    }
}
