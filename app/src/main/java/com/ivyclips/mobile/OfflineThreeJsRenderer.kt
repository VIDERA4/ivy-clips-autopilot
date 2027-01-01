package com.ivyclips.mobile

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.ConsoleMessage
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Runs the bundled Three.js scene renderer inside an offline Android WebView
 * and captures deterministic JPEG frames from its WebGL canvas.
 *
 * This is the frame-rendering stage. MP4 encoding and audio muxing are handled
 * by the native encoder stage before this renderer is exposed as the main action.
 */
class OfflineThreeJsRenderer(
    context: Context,
    private val onProgress: (String) -> Unit,
    private val onComplete: (Result<File>) -> Unit
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", object : WebViewAssetLoader.PathHandler {
            override fun handle(path: String): WebResourceResponse? {
                // PathHandler implementations may receive a leading slash depending
                // on AndroidX WebKit version. Normalize before opening APK assets.
                val assetPath = path.trimStart('/')
                if (assetPath.isBlank() || assetPath.split('/').any { it == ".." }) return null
                val mime = when {
                    // Use the JavaScript MIME essence accepted by Chromium's ES-module
                    // loader. Keep module responses explicit rather than relying on
                    // platform MIME inference, which differs across Android WebView builds.
                    assetPath.endsWith(".js", ignoreCase = true) -> "text/javascript"
                    assetPath.endsWith(".mjs", ignoreCase = true) -> "text/javascript"
                    assetPath.endsWith(".html", ignoreCase = true) -> "text/html"
                    assetPath.endsWith(".css", ignoreCase = true) -> "text/css"
                    assetPath.endsWith(".json", ignoreCase = true) -> "application/json"
                    else -> WebViewAssetLoader.AssetsPathHandler(appContext).handle(assetPath)?.mimeType
                        ?: return null
                }
                return try {
                    val headers = mapOf(
                        "Access-Control-Allow-Origin" to "https://appassets.androidplatform.net",
                        "Access-Control-Allow-Methods" to "GET, OPTIONS",
                        "Access-Control-Allow-Headers" to "*",
                        "Cache-Control" to "no-store"
                    )
                    WebResourceResponse(
                        mime,
                        "UTF-8",
                        200,
                        "OK",
                        headers,
                        appContext.assets.open(assetPath)
                    )
                } catch (error: Exception) {
                    android.util.Log.e(
                        "IvyOfflineRenderer",
                        "Missing bundled asset: $assetPath (requested from appassets.androidplatform.net)",
                        error
                    )
                    null
                }
            }
        })
        .build()
    private val webView = WebView(context)
    private var scenes = JSONArray()
    private var outputDir: File? = null
    private var totalFrames = 0
    private var frameIndex = 0
    private var sceneIndex = 0
    private var frameInScene = 0
    private var framesInScene = 0
    private var finished = false
    private var readyAttempts = 0

    init {
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = false
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                android.util.Log.e("IvyOfflineRenderer", "JS console ${message.message()} at ${message.sourceId()}:${message.lineNumber()}")
                return true
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val response = assetLoader.shouldInterceptRequest(request.url)
                android.util.Log.e("IvyOfflineRenderer", "Asset request ${request.url} -> ${response?.mimeType ?: "NOT FOUND"}")
                return response
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                android.util.Log.e("IvyOfflineRenderer", "HTTP asset error ${response.statusCode} for ${request.url}")
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                android.util.Log.e("IvyOfflineRenderer", "WebView load error ${error.errorCode} ${error.description} for ${request.url}")
            }

            override fun onPageFinished(view: WebView, url: String) {
                waitForEngine()
            }
        }
    }

    fun start(storyboard: JSONObject, seconds: Int, destination: File) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Renderer must be started on the Android main thread." }
        require(seconds in listOf(60, 75, 90)) { "Choose a 60, 75 or 90 second video." }
        scenes = storyboard.optJSONArray("scenes") ?: JSONArray()
        require(scenes.length() > 0) { "The storyboard contains no scenes." }
        outputDir = destination
        destination.mkdirs()
        require(destination.isDirectory) { "Could not create the local frame directory." }
        totalFrames = seconds * FPS
        frameIndex = 0
        sceneIndex = 0
        frameInScene = 0
        framesInScene = framesForScene(0)
        onProgress("Loading the bundled Three.js renderer offline…")
        webView.loadUrl("https://appassets.androidplatform.net/assets/ivy-engine/renderer.html")
    }

    private fun waitForEngine() {
        if (finished) return
        webView.evaluateJavascript(
            "window.__IVY_READY__ === true ? 'READY' : (window.__IVY_ERROR__ ? 'ERROR:' + window.__IVY_ERROR__ : 'WAIT')"
        ) { value ->
            val state = runCatching { JSONArray("[$value]").getString(0) }.getOrDefault("WAIT")
            when {
                state == "READY" -> renderNextFrame()
                state.startsWith("ERROR:") -> fail(IllegalStateException(state.removePrefix("ERROR:")))
                readyAttempts++ < 300 -> main.postDelayed({ waitForEngine() }, 100)
                else -> fail(IllegalStateException("The local Three.js engine did not become ready."))
            }
        }
    }

    private fun framesForScene(index: Int): Int {
        val duration = scenes.optJSONObject(index)?.optDouble("duration", 1.0) ?: 1.0
        val totalDuration = (0 until scenes.length()).sumOf {
            scenes.optJSONObject(it)?.optDouble("duration", 1.0) ?: 1.0
        }.coerceAtLeast(0.001)
        return if (index == scenes.length() - 1) {
            (totalFrames - (0 until index).sumOf { framesForScene(it) }).coerceAtLeast(1)
        } else (totalFrames * duration / totalDuration).toInt().coerceAtLeast(1)
    }

    private fun renderNextFrame() {
        if (finished) return
        if (sceneIndex >= scenes.length()) {
            val manifest = JSONObject()
                .put("fps", FPS)
                .put("width", WIDTH)
                .put("height", HEIGHT)
                .put("total_frames", frameIndex)
                .put("frames", totalFrames)
                .put("scene_count", scenes.length())
            val file = File(outputDir, "ivy-frames.json")
            file.writeText(manifest.toString(2))
            finished = true
            onProgress("Captured $frameIndex animation frames from the offline Three.js engine.")
            onComplete(Result.success(file))
            return
        }

        val scene = scenes.optJSONObject(sceneIndex) ?: run {
            fail(IllegalStateException("Storyboard scene ${sceneIndex + 1} is invalid."))
            return
        }
        val progress = if (framesInScene <= 1) 1.0 else frameInScene.toDouble() / (framesInScene - 1)
        val sceneLiteral = JSONObject.quote(scene.toString())
        val js = """
            (function() {
              try {
                const scene = JSON.parse($sceneLiteral);
                window.__IVY_RENDER_FRAME__(scene, $sceneIndex, $progress, $frameIndex);
                return document.querySelector('#frame').toDataURL('image/jpeg', 0.88).split(',')[1];
              } catch (e) { return 'IVY_ERROR:' + String(e && (e.stack || e)); }
            })()
        """.trimIndent()

        webView.evaluateJavascript(js) { value ->
            try {
                val encoded = JSONArray("[$value]").getString(0)
                if (encoded.startsWith("IVY_ERROR:")) throw IllegalStateException(encoded)
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                if (bytes.isEmpty()) throw IllegalStateException("The WebGL canvas returned an empty frame.")
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw IllegalStateException("Could not decode animation frame ${frameIndex + 1}.")
                val frame = File(outputDir, "frame_${frameIndex.toString().padStart(6, '0')}.jpg")
                FileOutputStream(frame).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                bitmap.recycle()
                frameIndex++
                frameInScene++
                if (frameIndex % 20 == 0 || frameIndex == totalFrames) {
                    onProgress("Rendering locally: $frameIndex / $totalFrames frames…")
                }
                if (frameInScene >= framesInScene) {
                    sceneIndex++
                    frameInScene = 0
                    if (sceneIndex < scenes.length()) framesInScene = framesForScene(sceneIndex)
                }
                main.post { renderNextFrame() }
            } catch (error: Exception) {
                fail(error)
            }
        }
    }

    private fun fail(error: Exception) {
        if (finished) return
        finished = true
        onComplete(Result.failure(error))
    }

    fun close() {
        main.post {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    }

    companion object {
        const val FPS = 10
        const val WIDTH = 432
        const val HEIGHT = 768
    }
}
