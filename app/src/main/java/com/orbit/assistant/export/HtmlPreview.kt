package com.orbit.assistant.export

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.export.ExportNames
import java.io.File

internal const val HTML_PREVIEW_ORIGIN = "https://appassets.androidplatform.net"

/** \u4e00\u6b21 HTML \u9884\u89c8\u7684 WebView \u4e0e\u6682\u5b58\u76ee\u5f55\u7531\u540c\u4e00\u4e2a\u4f1a\u8bdd\u6301\u6709\uff0c\u91ca\u653e\u987a\u5e8f\u56fa\u5b9a\u4e14\u53ef\u91cd\u590d\u8c03\u7528\u3002 */
internal class HtmlPreviewSession(context: Context, val preview: ExportPreview.Html) {
    private val loader = htmlPreviewAssetLoader(context, preview.directory)

    val webView: WebView = HtmlPreviewWebView(context).apply {
        settings.javaScriptEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        @Suppress("DEPRECATION")
        settings.databaseEnabled = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false
        settings.setGeolocationEnabled(false)
        settings.blockNetworkLoads = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.mediaPlaybackRequiresUserGesture = true
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            @Suppress("OVERRIDE_DEPRECATION")
            override fun shouldInterceptRequest(view: WebView, url: String): WebResourceResponse? =
                loader.shouldInterceptRequest(Uri.parse(url))

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            @Suppress("OVERRIDE_DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = true
        }
        loadUrl("$HTML_PREVIEW_ORIGIN/${Uri.encode(ExportNames.entryPath(preview.entry))}")
    }

    @Volatile
    var isReleased: Boolean = false
        private set

    fun release() {
        if (isReleased) return
        isReleased = true
        webView.stopLoading()
        webView.clearHistory()
        webView.removeAllViews()
        webView.destroy()
        preview.release()
    }
}

/** \u7528\u771f\u5b9e destroy \u751f\u547d\u5468\u671f\u8bb0\u5f55\u91ca\u653e\u72b6\u6001\uff0c\u907f\u514d\u65e7 WebView \u5728\u91cd\u7ec4\u540e\u7ee7\u7eed\u5b58\u6d3b\u3002 */
internal class HtmlPreviewWebView(context: Context) : WebView(context) {
    @Volatile
    var isDestroyed: Boolean = false
        private set

    override fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        super.destroy()
    }
}

/** \u53ea\u66b4\u9732\u8fd9\u6b21\u6682\u5b58\u6839\u76ee\u5f55\u5185\u7684\u666e\u901a\u6587\u4ef6\uff1b\u89c4\u8303\u5316\u8def\u5f84\u548c\u94fe\u63a5\u76ee\u6807\u90fd\u4e0d\u80fd\u8d8a\u754c\u3002 */
internal fun htmlPreviewAssetLoader(context: Context, directory: File): WebViewAssetLoader {
    val root = directory.canonicalFile
    val rootPath = root.toPath()
    val delegate = WebViewAssetLoader.InternalStoragePathHandler(context, root)
    val handler = WebViewAssetLoader.PathHandler { path ->
        val target = try {
            File(root, ExportNames.entryPath(path)).canonicalFile
        } catch (e: IllegalArgumentException) {
            null
        }
        if (target == null || !target.toPath().startsWith(rootPath) || !target.isFile) {
            null
        } else {
            delegate.handle(path)
        }
    }
    return WebViewAssetLoader.Builder().addPathHandler("/", handler).build()
}

@Composable
internal fun HtmlPreview(preview: ExportPreview.Html, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val session = remember(preview) { HtmlPreviewSession(context, preview) }
    DisposableEffect(session) {
        onDispose { session.release() }
    }
    AndroidView(
        modifier = modifier,
        factory = { session.webView },
        onRelease = { session.release() },
    )
}
