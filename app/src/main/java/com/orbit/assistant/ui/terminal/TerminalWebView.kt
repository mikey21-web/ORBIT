package com.orbit.assistant.ui.terminal

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.terminal.TerminalSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

private const val TERMINAL_URL = "https://appassets.androidplatform.net/assets/terminal/index.html"

/** \u7ec8\u7aef WebView \u7684\u53e5\u67c4:\u7ed9\u5916\u9762\u7684\u6309\u952e\u884c\u53d1\u7126\u70b9/\u590d\u5236\u8bf7\u6c42\u3002 */
internal class TerminalWebViewHandle internal constructor(
    val view: WebView,
    private val bridge: TerminalBridge,
) {
    fun focus() {
        view.requestFocus()
        view.evaluateJavascript("orbitFocus()", null)
    }

    fun copyAll() {
        view.evaluateJavascript("orbitCopyAll()", null)
    }

    internal fun close() {
        bridge.close()
        runCatching { view.destroy() }
    }
}

@SuppressLint("SetJavaScriptEnabled")
internal fun createTerminalWebView(context: Context, session: TerminalSession): TerminalWebViewHandle {
    val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()
    val view = WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = true
        settings.textZoom = 100
        settings.loadsImagesAutomatically = false
        setBackgroundColor(android.graphics.Color.rgb(16, 18, 16))
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        isFocusable = true
        isFocusableInTouchMode = true
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                v.requestFocus()
                post { evaluateJavascript("orbitFocus()", null) }
            }
            false
        }
    }
    val bridge = TerminalBridge(context, view, session)
    view.addJavascriptInterface(bridge, "Bridge")
    view.loadUrl(TERMINAL_URL)
    return TerminalWebViewHandle(view, bridge)
}

/**
 * JS \u4e0e Kotlin \u4e4b\u95f4\u7684\u6865:\u8f93\u5165\u6309\u5b57\u8282\u8fdb pty,\u8f93\u51fa\u6309\u5757\u5199\u56de xterm.js\u3002
 * \u8f93\u51fa\u53ea\u5728\u4e3b\u7ebf\u7a0b\u5582\u7ed9 WebView;\u8f93\u5165\u5728\u4e00\u4e2a\u5355\u7ebf\u7a0b\u4e0a\u6309\u987a\u5e8f\u5199,\u907f\u514d\u963b\u585e JS \u7ebf\u7a0b\u3002
 */
internal class TerminalBridge(    private val context: Context,
    private val view: WebView,
    private val session: TerminalSession,
) {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes = Executors.newSingleThreadExecutor { r -> Thread(r, "orbit-terminal-input") }

    @Volatile
    private var ready = false

    @Volatile
    private var closed = false

    @JavascriptInterface
    fun ready() {
        main.post {
            if (closed || ready) return@post
            ready = true
            val snapshot = session.snapshot()
            var offset = 0
            while (offset < snapshot.size) {
                val n = minOf(64 * 1024, snapshot.size - offset)
                feed(snapshot.copyOfRange(offset, offset + n))
                offset += n
            }
            scope.launch {
                session.output.collect { chunk -> feed(chunk) }
            }
        }
    }

    @JavascriptInterface
    fun write(base64: String) {
        if (closed) return
        val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return
        runCatching { writes.execute { if (!closed) runCatching { session.writeBytes(bytes) } } }
    }

    @JavascriptInterface
    fun resize(cols: Int, rows: Int) {
        if (closed) return
        session.resize(cols, rows)
    }

    @JavascriptInterface
    fun copy(text: String) {
        main.post {
            val cm = context.getSystemService(ClipboardManager::class.java) ?: return@post
            cm.setPrimaryClip(ClipData.newPlainText("terminal", text))
            Toast.makeText(context, tr(R.string.terminal_copied), Toast.LENGTH_SHORT).show()
        }
    }

    fun close() {
        closed = true
        ready = false
        scope.cancel()
        writes.shutdownNow()
    }

    private fun feed(bytes: ByteArray) {
        if (closed || bytes.isEmpty()) return
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        view.evaluateJavascript("orbitWrite('$base64')", null)
    }
}
