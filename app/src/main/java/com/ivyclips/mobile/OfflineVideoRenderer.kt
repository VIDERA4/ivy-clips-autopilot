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
 * Renders storyboard scenes to H.264 locally. Frames are paced against a
 * monotonic clock so the encoded video duration follows the storyboard target
 * instead of depending on how quickly the device can draw each frame.
 * This renderer never contacts GitHub or any network service.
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
            val renderStartNanos = System.nanoTime()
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

                    // Canvas-backed encoder surfaces timestamp frames when they are
                    // posted. Pace posts at the declared frame rate so a fast device
                    // cannot compress a 60–90 second storyboard into a few seconds.
                    val frameDeadlineNanos = renderStartNanos +
                        (frameNumber * 1_000_000_000L / FPS)
                    var remainingNanos = frameDeadlineNanos - System.nanoTime()
                    while (remainingNanos > 0L) {
                        val sleepMillis = remainingNanos / 1_000_000L
                        val sleepNanos = (remainingNanos % 1_000_000L).toInt()
                        Thread.sleep(sleepMillis, sleepNanos)
                        remainingNanos = frameDeadlineNanos - System.nanoTime()
                    }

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
            status("Offline video track rendered with frame timing paced at ${FPS} FPS.")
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
        val progress = frame.toFloat() / frames.coerceAtLeast(1)
        val camera = scene.optString("camera", "static")
        val cameraShift = when (camera) {
            "pan_left" -> -24f * progress
            "pan_right" -> 24f * progress
            "push_in" -> 1f + 0.035f * progress
            "pull_out" -> 1.035f - 0.035f * progress
            else -> 1f
        }
        canvas.drawColor(0xFF111A2A.toInt())
        canvas.save()
        if (camera == "push_in" || camera == "pull_out") {
            canvas.scale(cameraShift, cameraShift, WIDTH / 2f, 520f)
        } else {
            canvas.translate(cameraShift, 0f)
        }
        drawEnvironment(canvas, p, scene.optString("environment", "studio"), frame)
        drawCharacter(canvas, p, scene.optString("action", "talk"), frame, sceneIndex)
        canvas.restore()

        p.color = 0xFF10131B.toInt()
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 150f, p)
        p.color = 0xFFB7F36B.toInt()
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 12f, p)
        p.color = 0xFFFFFFFF.toInt()
        p.textSize = 34f
        p.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        canvas.drawText("IVY CLIPS", 48f, 92f, p)
        p.color = 0xFFB7F36B.toInt()
        p.textSize = 25f
        canvas.drawText(scene.optString("heading", title.ifBlank { "THE STORY" }).take(42), 48f, 1040f, p)
        p.color = 0xFFFFFFFF.toInt()
        p.textSize = 27f
        drawWrapped(canvas, scene.optString("caption", scene.optString("narration", "")), 48f, 1095f, 620f, p)
        p.color = 0xFFB7F36B.toInt()
        p.textSize = 20f
        canvas.drawText("SCENE ${sceneIndex + 1}", 48f, 1220f, p)
    }

    private fun drawEnvironment(canvas: Canvas, p: Paint, environment: String, frame: Int) {
        val ground = 850f
        when (environment.lowercase()) {
            "city", "street" -> {
                canvas.drawColor(0xFF17243A.toInt())
                p.color = 0xFF263B58.toInt()
                for (i in 0..6) {
                    val left = i * 125f - 18f
                    val top = 300f + (i % 3) * 75f
                    canvas.drawRect(left, top, left + 105f, ground, p)
                    p.color = 0xFFFFD58A.toInt()
                    for (row in 0..4) for (col in 0..1) {
                        val wx = left + 20f + col * 42f
                        val wy = top + 30f + row * 82f
                        canvas.drawRect(wx, wy, wx + 12f, wy + 24f, p)
                    }
                    p.color = 0xFF263B58.toInt()
                }
                p.color = 0xFF34445B.toInt()
                canvas.drawRect(0f, ground, WIDTH.toFloat(), HEIGHT.toFloat(), p)
                p.color = 0xFFB7F36B.toInt()
                canvas.drawRect(0f, ground, WIDTH.toFloat(), ground + 7f, p)
            }
            "office", "warehouse" -> {
                canvas.drawColor(0xFF243044.toInt())
                p.color = 0xFF40536D.toInt()
                canvas.drawRect(42f, 210f, 678f, ground, p)
                p.color = 0xFF91B8D8.toInt()
                for (i in 0..3) {
                    val x = 75f + i * 155f
                    canvas.drawRoundRect(x, 275f, x + 115f, 480f, 12f, 12f, p)
                    p.color = 0xFF34445B.toInt()
                    canvas.drawRect(x + 53f, 275f, x + 59f, 480f, p)
                    p.color = 0xFF91B8D8.toInt()
                }
                p.color = 0xFF182333.toInt()
                canvas.drawRect(0f, ground, WIDTH.toFloat(), HEIGHT.toFloat(), p)
                p.color = 0xFFB7F36B.toInt()
                canvas.drawRect(0f, ground, WIDTH.toFloat(), ground + 7f, p)
            }
            "home" -> {
                canvas.drawColor(0xFF3A2D45.toInt())
                p.color = 0xFF5B4565.toInt()
                canvas.drawRect(0f, 220f, WIDTH.toFloat(), ground, p)
                p.color = 0xFFFFD58A.toInt()
                canvas.drawRoundRect(465f, 280f, 640f, 540f, 14f, 14f, p)
                p.color = 0xFF536A7A.toInt()
                canvas.drawRect(485f, 300f, 620f, 520f, p)
                p.color = 0xFF273548.toInt()
                canvas.drawRect(0f, ground, WIDTH.toFloat(), HEIGHT.toFloat(), p)
                canvas.drawRoundRect(55f, 690f, 300f, 870f, 26f, 26f, p)
            }
            else -> {
                canvas.drawColor(0xFF17243A.toInt())
                p.color = 0xFF263B58.toInt()
                canvas.drawCircle(565f, 330f, 105f, p)
                p.color = 0xFF34445B.toInt()
                canvas.drawRoundRect(65f, 330f, 655f, ground, 30f, 30f, p)
                p.color = 0xFF40536D.toInt()
                canvas.drawRoundRect(95f, 365f, 625f, 410f, 12f, 12f, p)
                canvas.drawRect(0f, ground, WIDTH.toFloat(), HEIGHT.toFloat(), p)
            }
        }
        p.color = 0x33FFFFFF.toInt()
        for (i in 0..9) {
            val x = (i * 83f + frame * 0.7f) % WIDTH
            canvas.drawCircle(x, 185f + (i % 4) * 45f, 3f + (i % 3), p)
        }
    }

    private fun drawCharacter(canvas: Canvas, p: Paint, action: String, frame: Int, sceneIndex: Int) {
        val phase = frame * 0.16f
        val bob = kotlin.math.sin(phase).toFloat() * 7f
        val walk = kotlin.math.sin(phase * 0.7f).toFloat() * 38f
        val cx = WIDTH / 2f + kotlin.math.sin(phase * 0.35f).toFloat() * 15f
        val cy = 650f + bob
        val lime = 0xFFB7F36B.toInt()
        p.color = if (sceneIndex % 3 == 1) 0xFF8ED7FF.toInt() else lime
        p.strokeWidth = 19f
        p.strokeCap = Paint.Cap.ROUND
        p.style = Paint.Style.STROKE
        canvas.drawCircle(cx, cy - 180f, 53f, p)
        canvas.drawLine(cx, cy - 125f, cx, cy + 60f, p)
        val leftArm = if (action == "point" || action == "present") -112f else -72f
        val rightArm = when (action) {
            "think" -> -115f
            "point", "present" -> 118f
            "walk" -> 58f + walk
            else -> 72f + kotlin.math.sin(phase).toFloat() * 22f
        }
        val leftY = if (action == "think") -150f else -42f
        val rightY = if (action == "point" || action == "present") -155f else -42f
        canvas.drawLine(cx, cy - 55f, cx + leftArm, cy + leftY, p)
        canvas.drawLine(cx, cy - 55f, cx + rightArm, cy + rightY, p)
        val legSwing = if (action == "walk") walk else kotlin.math.sin(phase).toFloat() * 8f
        canvas.drawLine(cx, cy + 60f, cx - 62f - legSwing, cy + 180f, p)
        canvas.drawLine(cx, cy + 60f, cx + 62f + legSwing, cy + 180f, p)
        p.style = Paint.Style.FILL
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
