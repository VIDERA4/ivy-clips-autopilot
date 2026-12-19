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
    private var referenceUploadCallback: ((String) -> Unit)? = null

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 4104 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val workflow = VideoWorkflow(this)
        val token = workflow.loadToken()
        if (token.isBlank()) return
        val mime = contentResolver.getType(uri) ?: "image/jpeg"
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Could not read the selected image.")
                val path = workflow.uploadReferenceImage(bytes, mime, token) { }
                getSharedPreferences("ivy_v4", MODE_PRIVATE).edit()
                    .putString("reference_image_path", path).apply()
                runOnUiThread { referenceUploadCallback?.invoke(path) }
            } catch (error: Exception) {
                runOnUiThread { referenceUploadCallback?.invoke("ERROR: " + error.message) }
            }
        }.start()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { IvyClipsApp() }
    }

    private fun buildOfflineStoryboard(topic: String, script: String, seconds: Int, styleProfile: String = "ivy_reference", leadCharacter: String = "ivy", cameraPreset: String = "cinematic"): File {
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
        val cameraMoves = when (cameraPreset) {
            "action" -> listOf("tracking_right", "tracking_left", "push_in", "orbit_right", "pan_left", "pull_out")
            "dramatic" -> listOf("push_in", "orbit_left", "tilt_up", "slow_dolly", "push_in", "pull_out")
            "steady" -> listOf("static", "pan_left", "static", "pan_right", "static", "slow_dolly")
            else -> listOf("push_in", "slow_dolly", "tracking_right", "orbit_left", "push_in", "pan_right")
        }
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
                .put("action", listOf("talk", "walk", "think", "point", "explain", "react")[i % 6])
                .put("camera", listOf("push_in", "slow_dolly", "tracking_right", "orbit_left", "pan_right")[i % 5])
                .put("camera_easing", if (i % 2 == 0) "smoother" else "ease_in_out")
                .put("character", leadCharacter)
                .put("character_ids", JSONArray().put(leadCharacter))
                .put("template_id", listOf("cinematic_establishing", "character_dialogue", "action_walk", "discovery_reveal", "reaction_closeup", "object_insert")[i % 6])
                .put("expression", listOf("curious", "neutral", "determined", "surprised", "worried", "happy")[i % 6])
                .put("lighting", listOf("golden_hour", "soft_key", "daylight", "dramatic_rim")[i % 4])
                .put("show_caption", false)
                .put("transition", "crossfade"))
        }
        val result = JSONObject().put("title", topic)
            .put("duration_target", seconds)
            .put("generation_mode", "offline-v4-script-based-storyboard")
            .put("version", 4)
            .put("style_profile", styleProfile)
            .put("lead_character", leadCharacter)
            .put("camera_preset", cameraPreset)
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
        var styleProfile by remember { mutableStateOf("ivy_reference") }
        var leadCharacter by remember { mutableStateOf("ivy") }
        var cameraPreset by remember { mutableStateOf("cinematic") }
        var referenceImagePath by remember {
            mutableStateOf(getSharedPreferences("ivy_v4", MODE_PRIVATE).getString("reference_image_path", "") ?: "")
        }
        var status by remember { mutableStateOf("Ready for V4 production") }
        referenceUploadCallback = { path ->
            if (path.startsWith("ERROR:")) status = "Reference upload failed: " + path.removePrefix("ERROR: ")
            else { referenceImagePath = path; status = "Reference image uploaded. The V4 renderer will use it in the finished MP4." }
        }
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
                            Text("IVY CLIPS V4", fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 19.sp)
                            Text("V4 REFERENCE-DRIVEN VIDEO STUDIO", color = Muted, fontSize = 10.sp)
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
                            Text("One-time setup: grant Actions read/write and Contents read/write (needed to upload your reference image). The token is encrypted on this phone.", color = Muted, fontSize = 10.sp)
                            OutlinedButton(onClick = {
                                val cleanToken = githubToken.trim()
                                if (cleanToken.startsWith("github_pat_") || cleanToken.startsWith("ghp_")) {
                                    try {
                                        workflow.saveToken(cleanToken)
                                        githubToken = cleanToken
                                        status = if (workflow.loadToken() == cleanToken) "GitHub connection saved securely." else "Token save could not be verified. Please try again."
                                    } catch (e: Exception) { status = "Could not save token: " + (e.message ?: "secure storage error") }
                                } else status = "Paste a valid GitHub fine-grained token (starts with github_pat_) first."
                            }, modifier = Modifier.fillMaxWidth()) { Text("SAVE GITHUB CONNECTION") }
                            Spacer(Modifier.height(18.dp))
                            Text("VIDEO LENGTH", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(60,75,90).forEach { n ->
                                    FilterChip(selected = duration == n, onClick = { duration = n }, label = { Text("$n sec") })
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            Text("VISUAL STYLE", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = styleProfile == "ivy_reference", onClick = { styleProfile = "ivy_reference" }, label = { Text("REFERENCE LOOK") })
                                FilterChip(selected = styleProfile == "classic_ivy", onClick = { styleProfile = "classic_ivy" }, label = { Text("CLASSIC") })
                            }
                            Text("Reference Look applies the V4 colour palette, bean-head characters, cinematic scenes and camera motion to the rendered MP4.", color = Muted, fontSize = 10.sp)
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                enabled = !isProducing && workflow.loadToken().isNotBlank(),
                                onClick = {
                                    val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "image/*"
                                    }
                                    startActivityForResult(picker, 4104)
                                },
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) { Text("PICK & UPLOAD VISUAL REFERENCE") }
                            Spacer(Modifier.height(12.dp))
                            Text("LEAD CHARACTER", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("ivy" to "Ivy", "aloysius" to "Aloysius").forEach { item ->
                                    FilterChip(selected = leadCharacter == item.first, onClick = { leadCharacter = item.first }, label = { Text(item.second) })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("companion" to "Companion", "historian" to "Historian").forEach { item ->
                                    FilterChip(selected = leadCharacter == item.first, onClick = { leadCharacter = item.first }, label = { Text(item.second) })
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("CAMERA MOVEMENT", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("cinematic" to "Cinematic", "action" to "Action").forEach { item ->
                                    FilterChip(selected = cameraPreset == item.first, onClick = { cameraPreset = item.first }, label = { Text(item.second) })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("dramatic" to "Dramatic", "steady" to "Steady").forEach { item ->
                                    FilterChip(selected = cameraPreset == item.first, onClick = { cameraPreset = item.first }, label = { Text(item.second) })
                                }
                            }
                            Text(
                                if (referenceImagePath.isBlank()) "Using the built-in Ivy Clips V4 reference profile."
                                else if (referenceImagePath.startsWith("ERROR:")) referenceImagePath else "Active reference: $referenceImagePath",
                                color = Muted, fontSize = 10.sp
                            )
                            Spacer(Modifier.height(12.dp))
                            OutlinedButton(
                                enabled = !isProducing && topic.isNotBlank() && script.isNotBlank(),
                                onClick = {
                                    try {
                                        val storyboard = buildOfflineStoryboard(topic.trim(), script.trim(), duration, styleProfile, leadCharacter, cameraPreset)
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
                                            val output = workflow.create(topic.trim(), script.trim(), duration, savedToken, styleProfile, referenceImagePath, leadCharacter, cameraPreset) { message ->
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
                        "Reusable character library" to "Ivy, Aloysius, Companion and Historian character profiles",
                        "Storyboard and scene templates" to "Six reusable cinematic shot templates",
                        "Reference-driven renderer" to "Visual profile changes the MP4 colour grade, character look and camera language",
                        "Camera and animation presets" to "Push, pull, tracking, orbit, pan, tilt and expressive character actions",
                        "Synthetic voice-over and MP4" to "Generated and saved automatically",
                        "Offline British-English voice-over" to "Uses an installed offline Android voice; refuses network-required voices",
                        "Video renderer" to "V4 reference-driven MP4 generation through GitHub Actions"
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
