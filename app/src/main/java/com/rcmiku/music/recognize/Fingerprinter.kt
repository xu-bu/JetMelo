package com.rcmiku.music.recognize

import android.annotation.SuppressLint
import android.content.Context
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs NetEase's audio fingerprint code (assets afp/afp.wasm.js + afp/afp.js, copied from the
 * third_party/ncm-afp submodule at build time) in a hidden WebView, which has the WebAssembly,
 * atob/btoa and timers that code needs. Use from one coroutine; call [close] when done.
 */
class Fingerprinter private constructor(private val webView: WebView) {

    private val nextId = AtomicInteger()
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()

    private inner class Bridge {
        @JavascriptInterface
        fun onResult(id: Int, fingerprint: String) {
            pending.remove(id)?.complete(fingerprint)
        }

        @JavascriptInterface
        fun onError(id: Int, message: String) {
            pending.remove(id)?.completeExceptionally(IllegalStateException("afp: $message"))
        }
    }

    /** Fingerprint (base64) of [samples]: 8 kHz mono audio, floats in -1..1. */
    suspend fun generate(samples: FloatArray): String {
        val bytes = ByteBuffer.allocate(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asFloatBuffer().put(samples)
        val pcm = Base64.encodeToString(bytes.array(), Base64.NO_WRAP)
        val id = nextId.incrementAndGet()
        val result = CompletableDeferred<String>()
        pending[id] = result
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(
                "GenerateFP(new Float32Array(b64decode('$pcm').buffer))" +
                    ".then(fp => AfpBridge.onResult($id, fp), e => AfpBridge.onError($id, String(e)));",
                null
            )
        }
        return try {
            withTimeout(TIMEOUT_MS) { result.await() }
        } finally {
            pending.remove(id)
        }
    }

    fun close() {
        webView.post { webView.destroy() }
    }

    companion object {
        private const val TIMEOUT_MS = 15_000L

        @SuppressLint("SetJavaScriptEnabled")
        suspend fun create(context: Context): Fingerprinter {
            val appContext = context.applicationContext
            val scripts = withContext(Dispatchers.IO) {
                listOf("afp/afp.wasm.js", "afp/afp.js").map { path ->
                    appContext.assets.open(path).bufferedReader().use { it.readText() }
                }
            }
            return withContext(Dispatchers.Main) {
                val loaded = CompletableDeferred<Unit>()
                val webView = WebView(appContext).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            loaded.complete(Unit)
                        }

                        // The page is local and blank; never navigate anywhere.
                        override fun shouldOverrideUrlLoading(
                            view: WebView, request: WebResourceRequest
                        ) = true
                    }
                }
                val fingerprinter = Fingerprinter(webView)
                webView.addJavascriptInterface(fingerprinter.Bridge(), "AfpBridge")
                webView.loadDataWithBaseURL(null, "<html><body></body></html>", "text/html", "utf-8", null)
                try {
                    withTimeout(TIMEOUT_MS) { loaded.await() }
                    scripts.forEach { webView.evaluateJavascript(it, null) }
                } catch (e: Throwable) {
                    webView.destroy()
                    throw e
                }
                fingerprinter
            }
        }
    }
}
