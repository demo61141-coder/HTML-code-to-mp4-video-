package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Base64
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.HtmlClipItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Offscreen virtual-clock WebView frame stepper.
 * Runs deterministic JS virtual-clock frames directly into reusable Bitmaps at maximum
 * device speed (2x-5x faster than real-time) without requiring screen recording or visible UI.
 */
class WebViewFrameRenderer(
    private val context: Context,
    private val width: Int,
    private val height: Int
) {
    private var webView: WebView? = null
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val destRect = Rect(0, 0, width, height)

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun createWebView(isWebGL: Boolean): WebView = withContext(Dispatchers.Main) {
        WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.allowFileAccess = true
            setBackgroundColor(Color.BLACK)

            // Software layer guarantees crisp WebView.draw(Canvas) even completely headless in ForegroundService.
            // WebGL scenes stay hardware-backed and use direct canvas snapshot fallback when needed.
            setLayerType(
                if (isWebGL) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_SOFTWARE,
                null
            )

            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    return true
                }
            }

            measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, width, height)
        }
    }

    suspend fun renderClipFrames(
        clip: HtmlClipItem,
        fps: Int,
        isCancelled: () -> Boolean,
        onFrameRendered: suspend (bitmap: Bitmap, localFrameIndex: Int, clipTotalFrames: Int) -> Unit
    ) {
        val rawHtml = File(clip.sourcePath).readText(Charsets.UTF_8)
        val injectedHtml = VirtualClockInjector.inject(rawHtml, width, height, clip.durationSec)

        // Reuse a clean WebView per clip to prevent JS globals / Three.js memory leaks across stitched parts
        destroyCurrentWebView()
        val wv = createWebView(clip.isWebGL)
        webView = wv

        val pageLoaded = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            wv.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!pageLoaded.isCompleted) {
                        pageLoaded.complete(Unit)
                    }
                }
            }
            wv.loadDataWithBaseURL(
                "https://studio.html2mp4.local/",
                injectedHtml,
                "text/html",
                "UTF-8",
                null
            )
        }

        // Wait for DOM + scripts (including Three.js CDN if 3D) to finish loading
        withTimeoutOrNull(12_000L) { pageLoaded.await() }
        // Brief settle for initial script execution & webfont layout
        delay(if (clip.isWebGL) 500L else 180L)

        if (isCancelled()) return

        // Start animation & hide overlay buttons
        val startMetaJson = evaluateJs(wv, "window.__h2mStart(${clip.durationSec});")
        val detectedWebGL = parseIsWebGL(startMetaJson) || clip.isWebGL

        val totalFrames = max(1, (clip.durationSec * fps).roundToInt())
        val frameStepMs = 1000.0 / fps.toDouble()

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        try {
            for (frameIdx in 0 until totalFrames) {
                if (isCancelled()) break

                val virtualTimeMs = frameIdx * frameStepMs
                evaluateJs(wv, "window.__h2mStep($virtualTimeMs);")

                if (detectedWebGL) {
                    val captured = captureWebGLFrame(wv, bitmap, canvas)
                    if (!captured) {
                        drawWebViewToCanvas(wv, canvas)
                    }
                } else {
                    drawWebViewToCanvas(wv, canvas)
                }

                onFrameRendered(bitmap, frameIdx, totalFrames)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun drawWebViewToCanvas(wv: WebView, canvas: Canvas) {
        withContext(Dispatchers.Main) {
            canvas.drawColor(Color.BLACK)
            wv.draw(canvas)
        }
    }

    private suspend fun captureWebGLFrame(wv: WebView, targetBitmap: Bitmap, canvas: Canvas): Boolean {
        val rawResult = evaluateJs(wv, "window.__h2mCaptureCanvas();")
        val unquoted = unquoteJsString(rawResult)
        val commaIdx = unquoted.indexOf(',')
        if (commaIdx <= 0 || !unquoted.startsWith("data:image")) return false

        val b64 = unquoted.substring(commaIdx + 1)
        return withContext(Dispatchers.Default) {
            try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext false
                try {
                    canvas.drawColor(Color.BLACK)
                    canvas.drawBitmap(decoded, null, destRect, drawPaint)
                    true
                } finally {
                    decoded.recycle()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "WebGL canvas decode failed: ${t.message}")
                false
            }
        }
    }

    private suspend fun evaluateJs(wv: WebView, script: String): String {
        val deferred = CompletableDeferred<String>()
        withContext(Dispatchers.Main) {
            wv.evaluateJavascript(script) { result ->
                if (!deferred.isCompleted) {
                    deferred.complete(result ?: "")
                }
            }
        }
        return withTimeoutOrNull(4_000L) { deferred.await() } ?: ""
    }

    private fun parseIsWebGL(jsResult: String): Boolean {
        val cleaned = unquoteJsString(jsResult)
        return try {
            JSONObject(cleaned).optBoolean("isWebGL", false)
        } catch (_: Throwable) {
            false
        }
    }

    private fun unquoteJsString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }
        return trimmed
    }

    suspend fun destroyCurrentWebView() {
        val wv = webView ?: return
        webView = null
        withContext(Dispatchers.Main) {
            runCatching {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.removeAllViews()
                wv.destroy()
            }
        }
    }

    companion object {
        private const val TAG = "WebViewFrameRenderer"
    }
}
