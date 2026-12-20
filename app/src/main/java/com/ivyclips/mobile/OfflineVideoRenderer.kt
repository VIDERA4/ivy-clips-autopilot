package com.ivyclips.mobile

import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import org.json.JSONObject
import java.io.File

/**
 * First local-rendering milestone: turns the existing offline storyboard into
 * a silent H.264 MP4 using Android's hardware/software MediaCodec encoder.
 *
 * Audio muxing is intentionally a separate next milestone; this renderer never
 * contacts GitHub or any network service.
 */
class OfflineVideoRenderer {
    companion object {
        private const val WIDTH = 720
        private const val HEIGHT = 1280
        private const val FPS = 24
        private const val I_FRAME_INTERVAL = 2
        private const val TIMEOUT_US = 10_000L
    }

    fun render(storyboardFile: File, outputFile: File, status: (String) -> Unit = {}): File {
        require(storyboardFile.isFile) { "Offline storyboard file is missing." }
        val root = JSONObject(storyboardFile.readText())
        val scenes = root.optJSONArray("scenes")
            ?: throw IllegalArgumentException("Storyboard has no scenes.")
        require(scenes.length() > 0) { "Storyboard contains no scenes." }

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        val info = MediaCodec.BufferInfo()

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = encoder.createInputSurface()
            val activeMuxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer
            encoder.start()

            val sceneFrameCounts = (0 until scenes.length()).map { index ->
                val seconds = scenes.getJSONObject(index).optDouble("duration", 3.0).coerceAtLeast(0.5)
                (seconds * FPS).toInt().coerceAtLeast(1)
            }
            val totalFrames = sceneFrameCounts.sum()
            var frameNumber = 0
            for (sceneIndex in 0 until scenes.length()) {
                val scene = scenes.getJSONObject(sceneIndex)
                val framesInScene = sceneFrameCounts[sceneIndex]
                for (frame in 0 until framesInScene) {
                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        drawScene(canvas, root.optString("title", "Ivy Clips"), scene, sceneIndex, frame, framesInScene)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                    drain(encoder, info, activeMuxer, { muxerStarted to trackIndex }) { started, track ->
                        muxerStarted = started
                        if (track >= 0) trackIndex = track
                    }
                    frameNumber++
                    if (frameNumber % FPS == 0) status("Rendering offline scenes: ${frameNumber / FPS}s / ${totalFrames / FPS}s")
                }
            }

            encoder.signalEndOfInputStream()
            var eos = false
            while (!eos) {
                val outputIndex = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (muxerStarted) throw IllegalStateException("Encoder output format changed twice.")
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outputIndex >= 0 -> {
                        val buffer = encoder.getOutputBuffer(outputIndex)
                        if (buffer != null && info.size > 0 && muxerStarted) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, buffer, info)
                        }
                        eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        encoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            if (!outputFile.isFile || outputFile.length() < 1024L) {
                throw IllegalStateException("The local MP4 encoder produced an empty video.")
            }
            status("Offline silent video rendered. Audio muxing is the next milestone.")
            return outputFile
        } catch (error: Exception) {
            outputFile.delete()
            throw error
        } finally {
            try { encoder.stop() } catch (_: Exception) {}
            encoder.release()
            inputSurface?.release()
            if (muxerStarted) try { muxer?.stop() } catch (_: Exception) {}
            muxer?.release()
        }
    }

    private fun drain(
        encoder: MediaCodec,
        info: MediaCodec.BufferInfo,
        muxer: MediaMuxer,
        muxerState: () -> Pair<Boolean, Int>,
        onMuxer: (Boolean, Int) -> Unit
    ) {
        var keepDraining = true
        while (keepDraining) {
            when (val index = encoder.dequeueOutputBuffer(info, TIMEOUT_US)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> keepDraining = false
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val (started, _) = muxerState()
                    if (!started) {
                        val track = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        onMuxer(true, track)
                    }
                }
                else -> if (index >= 0) {
                    val buffer = encoder.getOutputBuffer(index)
                    val (started, track) = muxerState()
                    if (buffer != null && info.size > 0 && started && track >= 0 &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buffer, info)
                    }
                    encoder.releaseOutputBuffer(index, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) keepDraining = false
                }
            }
        }
    }

    private fun drawScene(canvas: Canvas, title: String, scene: JSONObject, sceneIndex: Int, frame: Int, frames: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val palette = intArrayOf(0xFF17243A.toInt(), 0xFF243044.toInt(), 0xFF263B3A.toInt(), 0xFF3A2D45.toInt())
        canvas.drawColor(palette[sceneIndex % palette.size])
        p.color = 0xFFB7F36B.toInt()
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 18f, p)
        p.color = 0xFF34445B.toInt()
        canvas.drawRect(0f, 850f, WIDTH.toFloat(), HEIGHT.toFloat(), p)

        val sway = kotlin.math.sin(frame * 0.12).toFloat() * 10f
        val cx = WIDTH / 2f + sway
        val cy = 660f
        p.color = 0xFFB7F36B.toInt()
        p.strokeWidth = 18f
        p.strokeCap = Paint.Cap.ROUND
        canvas.drawCircle(cx, cy - 180f, 54f, p)
        canvas.drawLine(cx, cy - 125f, cx, cy + 60f, p)
        canvas.drawLine(cx, cy - 55f, cx - 80f, cy + 5f, p)
        canvas.drawLine(cx, cy - 55f, cx + 80f, cy + 5f, p)
        canvas.drawLine(cx, cy + 60f, cx - 65f, cy + 180f, p)
        canvas.drawLine(cx, cy + 60f, cx + 65f, cy + 180f, p)

        p.strokeWidth = 2f
        p.color = 0xFFFFFFFF.toInt()
        p.textSize = 34f
        p.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        canvas.drawText("IVY CLIPS", 48f, 92f, p)
        p.color = 0xFFB7F36B.toInt()
        p.textSize = 25f
        canvas.drawText(scene.optString("heading", "THE STORY").take(42), 48f, 1040f, p)
        p.color = 0xFFFFFFFF.toInt()
        p.textSize = 29f
        drawWrapped(canvas, scene.optString("caption", scene.optString("narration", "")), 48f, 1095f, 620f, p)
        p.color = 0xFFB7F36B.toInt()
        p.textSize = 20f
        canvas.drawText("SCENE ${sceneIndex + 1}", 48f, 1220f, p)
    }

    private fun drawWrapped(canvas: Canvas, text: String, x: Float, startY: Float, width: Float, paint: Paint) {
        var line = ""
        var y = startY
        for (word in text.split(Regex("\\s+"))) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(next) > width && line.isNotEmpty()) {
                canvas.drawText(line, x, y, paint)
                y += paint.textSize * 1.35f
                line = word
                if (y > 1180f) break
            } else line = next
        }
        if (line.isNotEmpty() && y <= 1180f) canvas.drawText(line, x, y, paint)
    }
}
