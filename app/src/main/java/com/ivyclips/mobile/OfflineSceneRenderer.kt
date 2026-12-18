package com.ivyclips.mobile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.sin

/**
 * Deterministic, fully local 2D scene renderer.
 *
 * Produces portrait RGBA frames from the offline storyboard. It deliberately has no
 * network, AI, asset-download, or Blender dependency. The returned Bitmap is owned
 * by the caller and should be recycled after it has been consumed by the encoder.
 */
class OfflineSceneRenderer(
    private val width: Int = 720,
    private val height: Int = 1280
) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val ink = Color.rgb(16, 19, 27)
    private val panel = Color.rgb(27, 33, 48)
    private val lime = Color.rgb(183, 243, 107)
    private val white = Color.WHITE
    private val muted = Color.rgb(154, 165, 184)

    init {
        require(width > 0 && height > 0) { "Frame dimensions must be positive." }
    }

    fun renderFrame(scene: JSONObject, frameIndex: Int, frameCount: Int): Bitmap {
        require(frameCount > 0) { "Frame count must be positive." }
        require(frameIndex in 0 until frameCount) { "Frame index is outside this scene." }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val progress = if (frameCount <= 1) 0f else frameIndex.toFloat() / (frameCount - 1)
        val phase = progress * (2.0 * PI).toFloat()
        val camera = scene.optString("camera", "static")
        val drift = when (camera) {
            "push_in" -> 1f + progress * 0.075f
            "pull_out" -> 1.075f - progress * 0.075f
            "pan_left" -> 1f
            "pan_right" -> 1f
            else -> 1f
        }
        val pan = when (camera) {
            "pan_left" -> -progress * width * 0.08f
            "pan_right" -> progress * width * 0.08f
            else -> 0f
        }

        drawEnvironment(canvas, scene.optString("environment", "studio"), phase)
        canvas.save()
        canvas.translate(width / 2f + pan, height * 0.69f)
        canvas.scale(drift, drift)
        drawCharacter(
            canvas,
            scene.optString("character", "ivy"),
            scene.optString("action", "talk"),
            phase
        )
        canvas.restore()

        drawOverlay(
            canvas,
            scene.optString("heading", "THE STORY"),
            scene.optString("caption", "")
        )
        return bitmap
    }

    private fun drawEnvironment(canvas: Canvas, environment: String, phase: Float) {
        canvas.drawColor(ink)
        paint.style = Paint.Style.FILL
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, height * 0.72f,
            Color.rgb(22, 30, 47), Color.rgb(49, 63, 85),
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height * 0.72f, paint)
        paint.shader = null
        paint.color = Color.rgb(21, 27, 39)
        canvas.drawRect(0f, height * 0.72f, width.toFloat(), height.toFloat(), paint)

        when (environment.lowercase()) {
            "city", "street" -> {
                drawCity(canvas, phase)
                drawPerspectiveFloor(canvas, height * 0.70f, Color.rgb(17, 22, 31))
            }
            "office" -> {
                drawOffice(canvas)
                drawPerspectiveFloor(canvas, height * 0.65f, Color.rgb(24, 34, 49))
            }
            "home" -> {
                drawHome(canvas)
                drawPerspectiveFloor(canvas, height * 0.65f, Color.rgb(37, 43, 58))
            }
            "warehouse" -> {
                drawWarehouse(canvas)
                drawPerspectiveFloor(canvas, height * 0.64f, Color.rgb(25, 33, 46))
            }
            else -> {
                drawStudio(canvas)
                drawPerspectiveFloor(canvas, height * 0.66f, Color.rgb(28, 37, 52))
            }
        }

        paint.shader = android.graphics.RadialGradient(
            width * 0.78f, height * 0.18f, width * 0.28f,
            Color.argb(75, 183, 243, 107), Color.TRANSPARENT,
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawCircle(width * 0.78f, height * 0.18f, width * 0.28f, paint)
        paint.shader = null
    }

    /** Adds a perspective floor grid to give the illustrated rooms and streets depth. */
    private fun drawPerspectiveFloor(canvas: Canvas, horizonY: Float, floorColor: Int) {
        val floor = Path().apply {
            moveTo(0f, horizonY)
            lineTo(width.toFloat(), horizonY)
            lineTo(width.toFloat(), height.toFloat())
            lineTo(0f, height.toFloat())
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = floorColor
        canvas.drawPath(floor, paint)

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(58, 177, 196, 220)
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }
        val vanishingX = width * 0.5f
        for (i in 0..10) {
            val edgeX = width * i / 10f
            canvas.drawLine(vanishingX, horizonY, edgeX, height.toFloat(), gridPaint)
        }
        for (i in 1..7) {
            val t = i / 7f
            val y = horizonY + (height - horizonY) * t * t
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawCity(canvas: Canvas, phase: Float) {
        val base = height * 0.70f
        val buildingColors = intArrayOf(
            Color.rgb(38, 52, 73), Color.rgb(47, 61, 82), Color.rgb(33, 45, 64)
        )
        for (i in 0 until 7) {
            val bw = width / 7f + 8f
            val bh = height * (0.20f + ((i * 37) % 29) / 100f)
            val left = i * bw - 4f
            paint.color = buildingColors[i % buildingColors.size]
            canvas.drawRect(left, base - bh, left + bw - 7f, base, paint)
            paint.color = Color.argb(150, 183, 243, 107)
            for (row in 0 until 4) {
                for (col in 0 until 2) {
                    val wx = left + 13f + col * 29f
                    val wy = base - bh + 24f + row * 43f
                    canvas.drawRect(wx, wy, wx + 10f, wy + 17f, paint)
                }
            }
        }
        paint.color = Color.rgb(17, 22, 31)
        canvas.drawRect(0f, base, width.toFloat(), height.toFloat(), paint)
        paint.color = Color.rgb(75, 87, 105)
        canvas.drawRect(0f, base + 12f, width.toFloat(), base + 16f, paint)
    }

    private fun drawOffice(canvas: Canvas) {
        paint.color = Color.rgb(42, 55, 75)
        canvas.drawRect(width * 0.08f, height * 0.15f, width * 0.92f, height * 0.63f, paint)
        paint.color = Color.rgb(74, 94, 117)
        canvas.drawRect(width * 0.14f, height * 0.21f, width * 0.48f, height * 0.49f, paint)
        paint.color = Color.rgb(25, 34, 49)
        canvas.drawRect(width * 0.55f, height * 0.28f, width * 0.84f, height * 0.58f, paint)
        paint.color = lime
        canvas.drawRect(width * 0.59f, height * 0.32f, width * 0.80f, height * 0.34f, paint)
        paint.color = Color.rgb(55, 65, 82)
        canvas.drawRect(0f, height * 0.64f, width.toFloat(), height * 0.69f, paint)
    }

    private fun drawHome(canvas: Canvas) {
        paint.color = Color.rgb(57, 57, 76)
        val wall = Path().apply {
            moveTo(0f, height * 0.40f)
            lineTo(width / 2f, height * 0.13f)
            lineTo(width.toFloat(), height * 0.40f)
            close()
        }
        canvas.drawPath(wall, paint)
        paint.color = Color.rgb(43, 52, 70)
        canvas.drawRect(width * 0.08f, height * 0.39f, width * 0.92f, height * 0.69f, paint)
        paint.color = Color.rgb(104, 119, 139)
        canvas.drawRect(width * 0.13f, height * 0.46f, width * 0.36f, height * 0.63f, paint)
        paint.color = Color.rgb(29, 35, 49)
        canvas.drawRect(width * 0.58f, height * 0.53f, width * 0.86f, height * 0.69f, paint)
    }

    private fun drawWarehouse(canvas: Canvas) {
        paint.color = Color.rgb(39, 49, 66)
        for (i in 0..5) {
            val x = i * width / 5f
            canvas.drawRect(x, height * 0.18f, x + 4f, height * 0.66f, paint)
        }
        paint.color = Color.rgb(55, 66, 84)
        canvas.drawRect(width * 0.12f, height * 0.29f, width * 0.42f, height * 0.58f, paint)
        canvas.drawRect(width * 0.57f, height * 0.36f, width * 0.87f, height * 0.61f, paint)
    }

    private fun drawStudio(canvas: Canvas) {
        paint.color = Color.rgb(39, 49, 69)
        canvas.drawRoundRect(
            RectF(width * 0.08f, height * 0.16f, width * 0.92f, height * 0.66f),
            30f, 30f, paint
        )
        paint.color = Color.argb(70, 183, 243, 107)
        canvas.drawCircle(width * 0.5f, height * 0.37f, width * 0.22f, paint)
        paint.color = Color.rgb(54, 66, 84)
        canvas.drawRect(width * 0.16f, height * 0.64f, width * 0.84f, height * 0.68f, paint)
    }

    private fun drawCharacter(canvas: Canvas, character: String, action: String, phase: Float) {
        val bob = sin(phase.toDouble()).toFloat() * 8f
        val stride = if (action == "walk") sin(phase.toDouble()).toFloat() * 25f else 0f
        val headColor = if (character == "ivy") lime else Color.rgb(115, 183, 255)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = headColor
            style = Paint.Style.STROKE
            strokeWidth = 17f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = headColor
            style = Paint.Style.FILL
        }
        val y = bob
        canvas.drawCircle(0f, -245f + y, 58f, fill)
        canvas.drawLine(0f, -185f + y, 0f, -18f + y, stroke)

        when (action) {
            "point" -> {
                canvas.drawLine(0f, -145f + y, 115f, -205f + y, stroke)
                canvas.drawLine(0f, -145f + y, -83f, -73f + y, stroke)
            }
            "present", "explain" -> {
                canvas.drawLine(0f, -145f + y, 105f, -92f + y, stroke)
                canvas.drawLine(0f, -145f + y, -105f, -92f + y, stroke)
            }
            "think" -> {
                canvas.drawLine(0f, -145f + y, 82f, -225f + y, stroke)
                canvas.drawLine(0f, -145f + y, -85f, -85f + y, stroke)
            }
            else -> {
                canvas.drawLine(0f, -145f + y, -95f, -70f + y, stroke)
                canvas.drawLine(0f, -145f + y, 95f, -70f + y, stroke)
            }
        }
        canvas.drawLine(0f, -18f + y, -68f + stride, 125f + y, stroke)
        canvas.drawLine(0f, -18f + y, 68f - stride, 125f + y, stroke)
        paint.color = Color.argb(85, 0, 0, 0)
        canvas.drawOval(RectF(-105f, 132f, 105f, 164f), paint)
        paint.color = Color.argb(180, 255, 255, 255)
        canvas.drawCircle(-18f, -255f + y, 5f, paint)
        canvas.drawCircle(18f, -255f + y, 5f, paint)
    }

    private fun drawOverlay(canvas: Canvas, heading: String, caption: String) {
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lime
            textSize = 34f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 27f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setShadowLayer(5f, 1f, 2f, Color.BLACK)
        }
        paint.color = Color.argb(215, 16, 19, 27)
        canvas.drawRoundRect(RectF(34f, 45f, width - 34f, 132f), 22f, 22f, paint)
        canvas.drawText("IVY CLIPS", 58f, 82f, titlePaint)
        canvas.drawText(heading.take(34).uppercase(), 58f, 116f, captionPaint)

        if (caption.isNotBlank()) {
            val box = RectF(34f, height - 250f, width - 34f, height - 78f)
            paint.color = Color.argb(225, 16, 19, 27)
            canvas.drawRoundRect(box, 24f, 24f, paint)
            drawCaptionLines(canvas, caption, box, captionPaint)
        }
    }

    private fun drawCaptionLines(canvas: Canvas, text: String, box: RectF, textPaint: Paint) {
        val words = text.trim().split(Regex("\\s+"))
        val lines = ArrayList<String>()
        var line = ""
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (textPaint.measureText(candidate) > box.width() - 42f && line.isNotEmpty()) {
                lines.add(line)
                line = word
            } else {
                line = candidate
            }
        }
        if (line.isNotEmpty()) lines.add(line)
        val visible = lines.take(4)
        val lineHeight = 38f
        val totalHeight = visible.size * lineHeight
        var y = box.centerY() - totalHeight / 2f + textPaint.textSize
        for (entry in visible) {
            canvas.drawText(entry, box.left + 22f, y, textPaint)
            y += lineHeight
        }
    }
}
