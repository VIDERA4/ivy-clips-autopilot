package com.ivyclips.mobile

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF10131B)
private val Panel = Color(0xFF1B2130)
private val Lime = Color(0xFFB7F36B)
private val Muted = Color(0xFF9AA5B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { IvyClipsApp() }
    }


    private fun saveVideoToGallery(videoFile: File): String {
        val name = "Ivy_Clips_Offline_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Ivy Clips")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Gallery could not create the offline video entry.")
        try {
            contentResolver.openOutputStream(uri)?.use { output ->
                videoFile.inputStream().use { it.copyTo(output) }
            } ?: throw IllegalStateException("Could not open the Gallery video stream.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                contentResolver.update(uri, ready, null, null)
            }
        } catch (error: Exception) {
            contentResolver.delete(uri, null, null)
            throw error
        }
        return "Movies/Ivy Clips/$name"
    }

    private fun buildOfflineStoryboard(topic: String, script: String, seconds: Int): File {
        // Split by words, not sentences: short scripts must never be duplicated just
        // to fill the scene count, and long sentences must not disappear.
        val words = script.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        require(words.isNotEmpty()) { "Paste your narration script first." }

        val sceneCount = when (seconds) {
            60 -> 8
            75 -> 10
            else -> 12
        }
        val scenes = JSONArray()
        for (i in 0 until sceneCount) {
            val from = (i * words.size) / sceneCount
            val until = ((i + 1) * words.size) / sceneCount
            val narration = if (until > from) words.subList(from, until).joinToString(" ") else ""
            scenes.put(JSONObject()
                .put("duration", seconds.toDouble() / sceneCount)
                .put("heading", listOf("THE HOOK", "THE BACKGROUND", "THE STORY", "THE TURNING POINT", "THE BIG REVEAL", "WHY IT MATTERS", "THE TAKEAWAY", "THE END")[i % 8])
                .put("caption", narration)
                .put("narration", narration)
                .put("environment", listOf("studio", "city", "office", "street", "home", "warehouse")[i % 6])
                .put("action", listOf("talk", "walk", "think", "point", "explain", "present")[i % 6])
                .put("camera", listOf("push_in", "pan_left", "static", "pan_right", "pull_out")[i % 5])
                .put("character", if (i % 3 == 0) "ivy" else "companion")
                .put("transition", "crossfade"))
        }
        val result = JSONObject().put("title", topic)
            .put("duration_target", seconds)
            .put("generation_mode", "offline-script-based-storyboard")
            .put("source_script", script)
            .put("scenes", scenes)
        val out = File(cacheDir, "ivy-storyboard.json")
        out.writeText(result.toString(2))
        return out
    }

    private fun saveVoiceoverToGallery(audioFile: File): String {
        val name = "Ivy_Clips_Voiceover_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".wav"
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Ivy Clips")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Gallery could not create an audio entry.")
        try {
            contentResolver.openOutputStream(uri)?.use { output ->
                audioFile.inputStream().use { it.copyTo(output) }
            } ?: throw IllegalStateException("Could not open the voice-over output stream.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                contentResolver.update(uri, ready, null, null)
            }
        } catch (error: Exception) {
            contentResolver.delete(uri, null, null)
            throw error
        }
        return "Music/Ivy Clips/$name"
    }

    /**
     * Exports a visual storyboard sheet to the public Pictures/Ivy Clips gallery folder.
     * MediaStore handles gallery indexing; Android 10+ does not need storage permission.
     */
    private fun saveStoryboardImageToGallery(topic: String, seconds: Int, storyboardFile: File): String {
        val sceneCount = seconds / 7
        val bitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(16, 19, 27) }
        val lime = android.graphics.Color.rgb(183, 243, 107)
        val white = android.graphics.Color.WHITE
        val muted = android.graphics.Color.rgb(154, 165, 184)
        val card = android.graphics.Color.rgb(27, 33, 48)
        canvas.drawColor(background.color)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white; textSize = 58f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lime; textSize = 28f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lime; textSize = 27f; typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white; textSize = 22f }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; textSize = 19f }

        canvas.drawText("IVY CLIPS", 56f, 86f, metaPaint)
        canvas.drawText("STORYBOARD", 56f, 166f, titlePaint)
        canvas.drawText(topic.take(48), 56f, 218f, smallPaint)
        canvas.drawText("$seconds SECONDS  •  $sceneCount SCENES", 56f, 270f, metaPaint)

        val json = JSONObject(storyboardFile.readText())
        val scenes = json.getJSONArray("scenes")
        val columns = 2
        val rows = (sceneCount + columns - 1) / columns
        val top = 318f
        val bottom = 1840f
        val gapX = 22f
        val gapY = 18f
        val cardWidth = (968f - gapX) / 2f
        val cardHeight = (bottom - top - gapY * (rows - 1)) / rows

        fun drawWrapped(text: String, x: Float, startY: Float, maxWidth: Float, paint: Paint, maxLines: Int): Float {
            val words = text.split(Regex("\\s+"))
            var line = ""
            var y = startY
            var lines = 0
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                    canvas.drawText(line, x, y, paint)
                    y += paint.textSize * 1.35f
                    lines++
                    line = word
                    if (lines >= maxLines) break
                } else line = candidate
            }
            if (lines < maxLines && line.isNotEmpty()) canvas.drawText(line, x, y, paint)
            return y
        }

        for (i in 0 until sceneCount) {
            val col = i % columns
            val row = i / columns
            val left = 56f + col * (cardWidth + gapX)
            val y = top + row * (cardHeight + gapY)
            val rect = RectF(left, y, left + cardWidth, y + cardHeight)
            canvas.drawRoundRect(rect, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = card })
            canvas.drawText("SCENE ${i + 1}", left + 22f, y + 40f, smallPaint)
            val scene = scenes.getJSONObject(i)
            val heading = scene.optString("heading", "THE STORY")
            drawWrapped(heading, left + 22f, y + 82f, cardWidth - 44f, headingPaint, 2)
            drawWrapped(scene.optString("narration", ""), left + 22f, y + 130f, cardWidth - 44f, bodyPaint, 5)
            canvas.drawText(scene.optString("environment", "studio").uppercase(Locale.getDefault()), left + 22f, y + cardHeight - 22f, smallPaint)
        }

        val fileName = "Ivy_Clips_Storyboard_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Ivy Clips")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = contentResolver
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("Gallery could not create an image entry.")
        try {
            resolver.openOutputStream(uri)?.use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IllegalStateException("Could not encode storyboard image.")
                }
            } ?: throw IllegalStateException("Gallery image stream was unavailable.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, ready, null, null)
            }
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        } finally {
            bitmap.recycle()
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Pictures/Ivy Clips/$fileName"
        } else {
            fileName
        }
    }

    @Composable
    private fun IvyClipsApp() {
        var topic by remember { mutableStateOf("") }
        var script by remember { mutableStateOf("") }
        val workflow = remember { VideoWorkflow(this@MainActivity) }
        var githubToken by remember { mutableStateOf(workflow.loadToken()) }
        var isProducing by remember { mutableStateOf(false) }
        var isVoiceoverProducing by remember { mutableStateOf(false) }
        var duration by remember { mutableIntStateOf(60) }
        var status by remember { mutableStateOf("Ready to create offline") }
        var savedPath by remember { mutableStateOf("") }
        MaterialTheme(colorScheme = darkColorScheme(
            primary = Lime, background = Ink, surface = Panel,
            onPrimary = Ink, onBackground = Color.White, onSurface = Color.White
        )) {
            Surface(Modifier.fillMaxSize(), color = Ink) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).background(Lime, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                            Text("IV", color = Ink, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("IVY CLIPS", fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 19.sp)
                            Text("MOBILE STUDIO  •  OFFLINE STORYBOARD + CLOUD VIDEO", color = Muted, fontSize = 10.sp)
                        }
                    }
                    Spacer(Modifier.height(30.dp))
                    Text("Your next story.\nMade on your phone.", fontSize = 31.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(9.dp))
                    Text("Paste your topic and narration. Ivy Clips creates the finished video and saves it to your Gallery.", color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(25.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(18.dp)) {
                            Text("VIDEO TOPIC", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(value = topic, onValueChange = { topic = it }, modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("e.g. The rise of artificial intelligence") },
                                minLines = 2, shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lime, unfocusedBorderColor = Color(0xFF465066)))
                            Spacer(Modifier.height(18.dp))
                            Text("YOUR VOICE-OVER SCRIPT", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(value = script, onValueChange = { script = it }, modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Paste your complete narration here…") }, minLines = 7,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lime, unfocusedBorderColor = Color(0xFF465066)))
                            Spacer(Modifier.height(18.dp))
                            Text("ONE-TIME GITHUB CONNECTION", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(value = githubToken, onValueChange = { githubToken = it }, modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("GitHub fine-grained token") }, visualTransformation = PasswordVisualTransformation(), singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Lime, unfocusedBorderColor = Color(0xFF465066)))
                            Text("One-time setup: grant Actions read/write and Contents read. The token is encrypted on this phone.", color = Muted, fontSize = 10.sp)
                            OutlinedButton(onClick = {
                                if (githubToken.startsWith("github_pat_") || githubToken.startsWith("ghp_")) {
                                    try { workflow.saveToken(githubToken.trim()); status = "GitHub connection saved securely." }
                                    catch (e: Exception) { status = "Could not save token: " + e.message }
                                } else status = "Paste a valid GitHub token first."
                            }, modifier = Modifier.fillMaxWidth()) { Text("SAVE GITHUB CONNECTION") }
                            Spacer(Modifier.height(18.dp))
                            Text("VIDEO LENGTH", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(60,75,90).forEach { n ->
                                    FilterChip(selected = duration == n, onClick = { duration = n }, label = { Text("$n sec") })
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(
                                enabled = !isProducing && topic.isNotBlank() && script.isNotBlank(),
                                onClick = {
                                    try {
                                        val storyboard = buildOfflineStoryboard(topic.trim(), script.trim(), duration)
                                        savedPath = saveStoryboardImageToGallery(topic.trim(), duration, storyboard)
                                        status = "Offline storyboard created from your actual script and saved to Pictures → Ivy Clips."
                                    } catch (e: Exception) {
                                        status = "Storyboard could not be created: " + e.message
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) { Text("CREATE OFFLINE STORYBOARD") }
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                enabled = !isProducing && !isVoiceoverProducing && topic.isNotBlank() && script.isNotBlank(),
                                onClick = {
                                    isProducing = true
                                    status = "Preparing your offline storyboard…"
                                    Thread {
                                        try {
                                            val storyboard = buildOfflineStoryboard(topic.trim(), script.trim(), duration)
                                            val video = OfflineVideoRenderer().render(
                                                storyboard,
                                                File(cacheDir, "ivy-clips-offline-preview.mp4")
                                            ) { message -> runOnUiThread { status = message } }
                                            val path = saveVideoToGallery(video)
                                            val imagePath = saveStoryboardImageToGallery(topic.trim(), duration, storyboard)
                                            runOnUiThread {
                                                savedPath = path
                                                status = "Offline silent preview saved to Movies → Ivy Clips. Storyboard saved to Pictures → Ivy Clips. Voice-over muxing is still being developed."
                                                isProducing = false
                                            }
                                        } catch (e: Exception) {
                                            runOnUiThread {
                                                status = "Offline preview failed: " + e.message
                                                isProducing = false
                                            }
                                        }
                                    }.start()
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) { Text("CREATE OFFLINE VIDEO PREVIEW (NO INTERNET)") }
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    try {
                                        startActivity(Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                                        status = "Opened Android speech voice-data installer. Choose an English (UK) voice and download its offline data if available."
                                    } catch (e: Exception) {
                                        status = "Android does not provide a speech-data installer on this device: " + e.message
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(44.dp)
                            ) { Text("INSTALL / CHECK OFFLINE VOICE DATA") }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                enabled = !isProducing && !isVoiceoverProducing && script.isNotBlank(),
                                onClick = {
                                    isVoiceoverProducing = true
                                    status = "Checking for an installed offline English (UK) voice…"
                                    Thread {
                                        try {
                                            val audio = OfflineVoiceGenerator(this@MainActivity)
                                                .synthesizeBritishEnglish(script.trim(), File(cacheDir, "ivy-offline-voiceover.wav"))
                                            val path = saveVoiceoverToGallery(audio)
                                            runOnUiThread {
                                                savedPath = path
                                                status = "Offline voice-over created and saved to Music → Ivy Clips."
                                                isVoiceoverProducing = false
                                            }
                                        } catch (e: Exception) {
                                            runOnUiThread {
                                                status = "Offline voice-over unavailable: " + e.message
                                                isVoiceoverProducing = false
                                            }
                                        }
                                    }.start()
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) { Text(if (isVoiceoverProducing) "GENERATING OFFLINE VOICE…" else "GENERATE OFFLINE VOICE-OVER") }
                            Spacer(Modifier.height(12.dp))
                            Button(enabled = !isProducing && !isVoiceoverProducing, onClick = {
                                val savedToken = workflow.loadToken()
                                if (topic.isBlank()) status = "Enter a video topic first."
                                else if (script.isBlank()) status = "Paste your complete voice-over script first."
                                else if (savedToken.isBlank()) status = "Save your one-time GitHub connection first."
                                else {
                                    isProducing = true
                                    status = "Starting complete video production…"
                                    Thread {
                                        try {
                                            val output = workflow.create(topic.trim(), script.trim(), duration, savedToken) { message ->
                                                runOnUiThread { status = message }
                                            }
                                            output.storyboardJson?.let { saveStoryboardImageToGallery(topic.trim(), duration, it) }
                                            runOnUiThread {
                                                savedPath = output.galleryVideoPath
                                                status = "Finished MP4 saved to Gallery → Movies → Ivy Clips. Storyboard saved to Pictures → Ivy Clips."
                                                isProducing = false
                                            }
                                        } catch (e: Exception) {
                                            runOnUiThread { status = "Production stopped: " + e.message; isProducing = false }
                                        }
                                    }.start()
                                }
                            }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(15.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink)) {
                                Text(if (isProducing) "CREATING YOUR VIDEO…" else "CREATE COMPLETE VIDEO", fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).background(Lime, RoundedCornerShape(50)))
                                Spacer(Modifier.width(8.dp))
                                Text("PRODUCTION STATUS", color = Lime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(status, fontWeight = FontWeight.SemiBold)
                            if (savedPath.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Gallery: $savedPath", color = Muted, fontSize = 10.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    Text("PRODUCTION MODULES", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Spacer(Modifier.height(10.dp))
                    listOf(
                        "Script-based offline storyboard" to "Your exact narration is split into timed scenes without internet",
                        "Storyboard saved to Gallery" to "Automatic PNG export after video rendering",
                        "2D animated characters" to "Included in the video renderer",
                        "Blender 3D environments" to "Included in the video renderer",
                        "Synthetic voice-over and MP4" to "Generated and saved automatically",
                        "Offline British-English voice-over" to "Uses an installed offline Android voice; refuses network-required voices",
                        "Offline MP4 preview renderer" to "Creates a silent local H.264 preview without GitHub or internet"
                    ).forEach { item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("✦", color = Lime, fontSize = 18.sp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(item.first, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(item.second, color = Muted, fontSize = 11.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Text("Ivy Clips Mobile • Alpha 1 • Designed for local-first creation", color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}
