package com.ivyclips.mobile

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class VideoWorkflow(private val context: Context) {
    data class Output(val galleryVideoPath: String, val storyboardJson: File?)

    private val alias = "ivy_clips_github_pat"

    data class DeviceAuthorization(
        val deviceCode: String,
        val userCode: String,
        val verificationUri: String,
        val intervalSeconds: Int,
        val expiresInSeconds: Int
    )

    private fun postOAuthForm(url: String, fields: Map<String, String>): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 30000
        conn.readTimeout = 30000
        conn.doOutput = true
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val payload = fields.entries.joinToString("&") { entry ->
            java.net.URLEncoder.encode(entry.key, "UTF-8") + "=" +
                java.net.URLEncoder.encode(entry.value, "UTF-8")
        }
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("GitHub sign-in returned HTTP " + code + ": " + body.take(300))
        }
        return JSONObject(body)
    }

    fun requestDeviceAuthorization(clientId: String): DeviceAuthorization {
        val response = postOAuthForm(
            "https://github.com/login/device/code",
            mapOf("client_id" to clientId, "scope" to "public_repo")
        )
        val deviceCode = response.optString("device_code")
        val userCode = response.optString("user_code")
        val verificationUri = response.optString("verification_uri")
        if (deviceCode.isBlank() || userCode.isBlank() || verificationUri != "https://github.com/login/device") {
            throw IllegalStateException("GitHub did not return a valid device authorization code.")
        }
        return DeviceAuthorization(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = verificationUri,
            intervalSeconds = response.optInt("interval", 5).coerceAtLeast(5),
            expiresInSeconds = response.optInt("expires_in", 900).coerceAtLeast(60)
        )
    }

    fun awaitDeviceAuthorization(
        clientId: String,
        authorization: DeviceAuthorization,
        onStatus: (String) -> Unit
    ) {
        var interval = authorization.intervalSeconds
        val deadline = System.currentTimeMillis() + authorization.expiresInSeconds * 1000L
        onStatus("Waiting for you to approve Ivy Clips on GitHub…")
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(interval * 1000L)
            val response = postOAuthForm(
                "https://github.com/login/oauth/access_token",
                mapOf(
                    "client_id" to clientId,
                    "device_code" to authorization.deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"
                )
            )
            val token = response.optString("access_token")
            if (token.isNotBlank()) {
                saveToken(token)
                return
            }
            when (response.optString("error")) {
                "authorization_pending" -> onStatus("Waiting for GitHub approval…")
                "slow_down" -> {
                    interval += 5
                    onStatus("GitHub asked us to wait a little longer…")
                }
                "expired_token" -> throw IllegalStateException("The GitHub code expired. Tap Connect GitHub and try again.")
                "access_denied" -> throw IllegalStateException("GitHub authorization was declined.")
                else -> throw IllegalStateException(
                    "GitHub sign-in error: " + response.optString("error_description", response.optString("error", "Unknown response"))
                )
            }
        }
        throw IllegalStateException("The GitHub code expired. Tap Connect GitHub and try again.")
    }


    private fun key(): SecretKey {
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun saveToken(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val packed = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences("ivy_secure", Context.MODE_PRIVATE).edit()
            .putString("github_token", Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun loadToken(): String {
        return try {
            val packed = Base64.decode(context.getSharedPreferences("ivy_secure", Context.MODE_PRIVATE)
                .getString("github_token", "") ?: "", Base64.NO_WRAP)
            if (packed.size < 13) return ""
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
            String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }

    private fun request(method: String, path: String, token: String, body: JSONObject? = null): String {
        val conn = URL("https://api.github.com" + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 30000
        conn.readTimeout = 30000
        conn.setRequestProperty("Authorization", "Bearer " + token)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("GitHub returned HTTP " + code + ": " + text.take(500))
        return text
    }

    private fun fetchZip(url: String, token: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 30000
        conn.readTimeout = 120000
        conn.setRequestProperty("Authorization", "Bearer " + token)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        val code = conn.responseCode
        if (code !in 200..299) throw IllegalStateException("Artifact download failed: HTTP " + code)
        val out = ByteArrayOutputStream()
        conn.inputStream.use { it.copyTo(out) }
        conn.disconnect()
        return out.toByteArray()
    }

    private fun saveMp4(file: File): String {
        val name = "Ivy_Clips_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Ivy Clips")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Android could not create the Gallery video entry.")
        try {
            context.contentResolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { it.copyTo(output) }
            } ?: throw IllegalStateException("Could not open the Gallery video stream.")
            if (Build.VERSION.SDK_INT >= 29) {
                val ready = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, ready, null, null)
            }
        } catch (e: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw e
        }
        return "Movies/Ivy Clips/" + name
    }

    fun create(topic: String, script: String, seconds: Int, token: String, status: (String) -> Unit): Output {
        val started = System.currentTimeMillis()
        val inputs = JSONObject()
            .put("topic", topic)
            .put("script", script)
            .put("duration", seconds.toString())
            .put("use_ai", false)
            .put("voice", "en-gb")
            .put("speed", "155")
        request("POST", "/repos/VIDERA4/ivy-clips-autopilot/actions/workflows/render.yml/dispatches",
            token, JSONObject().put("ref", "main").put("inputs", inputs))
        status("Job submitted. Waiting for the video renderer…")

        var runId = 0L
        var finished = false
        var attempts = 0
        while (attempts < 270 && !finished) {
            attempts++
            Thread.sleep(10000)
            if (runId == 0L) {
                val runs = JSONObject(request("GET",
                    "/repos/VIDERA4/ivy-clips-autopilot/actions/workflows/render.yml/runs?branch=main&event=workflow_dispatch&per_page=10",
                    token)).optJSONArray("workflow_runs") ?: JSONArray()
                for (i in 0 until runs.length()) {
                    val run = runs.getJSONObject(i)
                    val created = try { java.time.Instant.parse(run.optString("created_at")).toEpochMilli() } catch (_: Exception) { 0L }
                    if (created >= started - 30000 && run.optString("head_branch") == "main") {
                        runId = run.optLong("id")
                        break
                    }
                }
                if (runId == 0L) {
                    status("Waiting for GitHub Actions to start…")
                    continue
                }
            }
            val run = JSONObject(request("GET", "/repos/VIDERA4/ivy-clips-autopilot/actions/runs/" + runId, token))
            val state = run.optString("status")
            status(when (state) {
                "queued" -> "Video job queued…"
                "in_progress" -> "Generating scenes, 3D backgrounds, animated characters and voice-over…"
                "completed" -> "Rendering finished. Downloading your MP4…"
                else -> "Video production: " + state
            })
            if (state == "completed") {
                if (run.optString("conclusion") != "success")
                    throw IllegalStateException("The video build failed. Open GitHub Actions to view its log.")
                finished = true
            }
        }
        if (!finished || runId == 0L) throw IllegalStateException("Video production timed out. Check GitHub Actions.")

        val artifacts = JSONObject(request("GET",
            "/repos/VIDERA4/ivy-clips-autopilot/actions/runs/" + runId + "/artifacts", token))
            .optJSONArray("artifacts") ?: JSONArray()
        var zipUrl = ""
        for (i in 0 until artifacts.length()) {
            val item = artifacts.getJSONObject(i)
            if (item.optString("name") == "ivy-clips-3-video-and-storyboard") {
                zipUrl = item.optString("archive_download_url")
                break
            }
        }
        if (zipUrl.isBlank()) throw IllegalStateException("The video artifact was not found.")
        status("Downloading the finished video to your phone…")
        val zip = ZipInputStream(ByteArrayInputStream(fetchZip(zipUrl, token)))
        var mp4: File? = null
        var storyboard: File? = null
        zip.use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                when (entry.name.substringAfterLast('/')) {
                    "ivy-clips.mp4" -> {
                        val out = File(context.cacheDir, "ivy-clips-finished.mp4")
                        out.outputStream().use { input.copyTo(it) }
                        mp4 = out
                    }
                    "storyboard.json" -> {
                        val out = File(context.cacheDir, "ivy-clips-finished-storyboard.json")
                        out.outputStream().use { input.copyTo(it) }
                        storyboard = out
                    }
                }
                input.closeEntry()
                entry = input.nextEntry
            }
        }
        val video = mp4 ?: throw IllegalStateException("The artifact did not contain an MP4.")
        val path = saveMp4(video)
        status("MP4 saved to Gallery. Saving your storyboard…")
        return Output(path, storyboard)
    }
}
