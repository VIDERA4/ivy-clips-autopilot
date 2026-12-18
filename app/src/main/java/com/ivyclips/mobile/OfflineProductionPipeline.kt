package com.ivyclips.mobile

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Fully local script-to-MP4 production. No HTTP, cloud, or network dependency. */
class OfflineProductionPipeline(private val context: Context) {
    data class Result(val galleryPath: String, val storyboard: File, val finalMp4: File)

    fun create(topic: String, script: String, durationSeconds: Int, status: (String) -> Unit): Result {
        require(topic.isNotBlank()) { "Enter a video topic." }
        require(script.isNotBlank()) { "Paste your complete narration script." }
        require(durationSeconds in listOf(60, 75, 90)) { "Choose 60, 75, or 90 seconds." }

        val work = File(context.cacheDir, "ivy-offline-production").apply {
            mkdirs()
            listFiles()?.forEach { it.deleteRecursively() }
        }
        status("Building a storyboard from your exact script…")
        val storyboardFile = File(work, "storyboard.json")
        val storyboard = buildStoryboard(topic.trim(), script.trim(), durationSeconds, storyboardFile)

        status("Generating British-English voice-over with the installed offline Android voice…")
        val voice = OfflineVoiceGenerator(context).synthesizeBritishEnglish(script.trim(), File(work, "narration.wav"))

        val scenesJson = storyboard.getJSONArray("scenes")
        val scenes = (0 until scenesJson.length()).map { scenesJson.getJSONObject(it) }
        val fps = 15
        val width = 720
        val height = 1280
        val frameTotal = durationSeconds * fps
        require(scenes.isNotEmpty()) { "Storyboard contains no scenes." }
        require(frameTotal >= scenes.size) { "Video has fewer frames than storyboard scenes." }
        val renderer = OfflineSceneRenderer(width, height)
        val frames = sequence {
            val total = frameTotal.toLong()
            val sceneTotal = scenes.size.toLong()
            for (frame in 0 until frameTotal) {
                // Scene selection uses floor(frame * sceneCount / totalFrames).
                // Its matching boundaries must therefore use CEILING, not floor:
                // otherwise the last frame before a fractional boundary is assigned
                // to the previous scene but falls just outside that scene's frameCount.
                val frameLong = frame.toLong()
                val sceneIndex = ((frameLong * sceneTotal) / total)
                    .toInt()
                    .coerceIn(0, scenes.lastIndex)
                val sceneNumber = sceneIndex.toLong()
                val start = ((sceneNumber * total + sceneTotal - 1L) / sceneTotal).toInt()
                val end = (((sceneNumber + 1L) * total + sceneTotal - 1L) / sceneTotal).toInt()
                val sceneFrameCount = end - start
                val localFrameIndex = frame - start

                check(sceneFrameCount > 0 && localFrameIndex in 0 until sceneFrameCount) {
                    "Invalid frame window for scene ${sceneIndex + 1}: frame ${localFrameIndex + 1} of ${sceneFrameCount}."
                }
                yield(renderer.renderFrame(scenes[sceneIndex], localFrameIndex, sceneFrameCount))
            }
        }

        status("Rendering " + frameTotal + " animated frames locally on this phone…")
        val videoOnly = File(work, "video-only.mp4")
        OfflineMp4Encoder().encode(
            frames, videoOnly, width, height, fps, 2_500_000
        ) { completedFrames ->
            if (completedFrames % fps == 0) {
                status("Rendered " + (completedFrames / fps) + "/" + durationSeconds + " seconds of animation…")
            }
        }

        status("Encoding narration and merging audio/video locally…")
        val finalMp4 = File(work, "Ivy_Clips_Final.mp4")
        OfflineAudioVideoMuxer().merge(videoOnly, voice, finalMp4, status)

        status("Saving finished MP4 to Android Gallery…")
        val galleryPath = saveVideoToGallery(finalMp4)
        return Result(galleryPath, storyboardFile, finalMp4)
    }

    private fun buildStoryboard(topic: String, script: String, duration: Int, output: File): JSONObject {
        val words = script.split(Regex("\\s+")).filter { it.isNotBlank() }
        require(words.isNotEmpty()) { "Narration script is empty." }
        val sceneCount = when (duration) { 60 -> 8; 75 -> 10; else -> 12 }
        val headings = listOf("THE HOOK", "THE BACKGROUND", "THE STORY", "THE TURNING POINT",
            "THE BIG REVEAL", "WHY IT MATTERS", "THE TAKEAWAY", "THE END")
        val environments = listOf("studio", "city", "office", "street", "home", "warehouse")
        val actions = listOf("talk", "walk", "think", "point", "explain", "present")
        val cameras = listOf("push_in", "pan_left", "static", "pan_right", "pull_out")
        val scenes = JSONArray()
        for (i in 0 until sceneCount) {
            val from = i * words.size / sceneCount
            val until = (i + 1) * words.size / sceneCount
            val narration = if (until > from) words.subList(from, until).joinToString(" ") else ""
            scenes.put(JSONObject().put("duration", duration.toDouble() / sceneCount)
                .put("heading", headings[i % headings.size]).put("caption", narration)
                .put("narration", narration).put("environment", environments[i % environments.size])
                .put("action", actions[i % actions.size]).put("camera", cameras[i % cameras.size])
                .put("character", if (i % 3 == 0) "ivy" else "companion"))
        }
        val result = JSONObject().put("title", topic).put("duration_target", duration)
            .put("generation_mode", "fully-local-android").put("source_script", script).put("scenes", scenes)
        output.writeText(result.toString(2))
        return result
    }

    private fun saveVideoToGallery(file: File): String {
        val name = "Ivy_Clips_" + System.currentTimeMillis() + ".mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Ivy Clips")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Android Gallery could not create the video entry.")
        try {
            context.contentResolver.openOutputStream(uri)?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("Could not open the Gallery output stream.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val ready = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, ready, null, null)
            }
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
        return "Movies/Ivy Clips/$name"
    }
}
