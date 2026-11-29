package com.orbit.assistant.cap.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Message
import android.util.Log
import com.orbit.assistant.core.run.record.Redactor
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.orbit.assistant.core.cap.web.DialogReply
import com.orbit.assistant.core.cap.web.ExternalLink
import com.orbit.assistant.core.cap.web.PageDialogs
import com.orbit.assistant.core.screen.uistate.PageDialog
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.cap.web.cdp.WebDevtools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u4e00\u4e2a\u7f51\u9875\u6807\u7b7e:\u4e00\u4e2a WebView \u52a0\u5b83\u7684\u52a0\u8f7d\u72b6\u6001\u3002\u9ed8\u8ba4\u6253\u5f00\u684c\u9762\u7248\u7f51\u9875,\u6309\u7ad9\u70b9\u53ef\u6362\u56de\u624b\u673a\u7248(\u89c1 [WebDevtools])\u3002
 * \u5fc5\u987b\u5728\u4e3b\u7ebf\u7a0b\u521b\u5efa;[assetLoaders] \u53ea\u7ed9\u672c\u5730\u5939\u5177\u8fd9\u7c7b App \u81ea\u5e26\u7684\u7f51\u9875\u7528(\u6bcf\u4e2a\u57df\u540d\u4e00\u4e2a)\u3002
 * \u7cfb\u7edf\u652f\u6301\u591a\u914d\u7f6e\u65f6\u7528\u540d\u4e3a orbit \u7684\u72ec\u7acb\u7f51\u9875\u914d\u7f6e(Cookie\u3001\u5b58\u50a8\u4e0e\u7cfb\u7edf\u91cc\u522b\u7684 WebView \u5206\u5f00)\u3002
 * \u9875\u9762\u7684\u6743\u9650\u7533\u8bf7(\u5b9a\u4f4d\u3001\u76f8\u673a\u3001\u9ea6\u514b\u98ce\u3001MIDI\u3001\u53d7\u4fdd\u62a4\u5a92\u4f53)\u9ed8\u8ba4\u9759\u9ed8\u62d2\u7edd;\u7528\u6237\u81ea\u5df1\u770b\u7684\u6807\u7b7e\u7531\u754c\u9762\u95ee\u7528\u6237\u3002
 * \u8df3 App \u7684\u94fe\u63a5\u4e0d\u8df3;\u4e0b\u8f7d\u6682\u4e0d\u63a5\u6536\u3002
 * \u9875\u9762\u5f39\u6846(alert/confirm/prompt\u3001\u79bb\u5f00\u9875\u9762\u786e\u8ba4)\u4e0d\u5f39\u7cfb\u7edf\u5bf9\u8bdd\u6846,\u8bb0\u8fdb [dialogs] \u7b49 Agent(\u6216\u7528\u6237\u81ea\u5df1\u7528\u7684\u6d4f\u89c8\u5668\u9875)\u56de\u8bdd\u3002
 */
@SuppressLint("SetJavaScriptEnabled")
class WebTab(
    context: Context,
    val id: String,
    ownerTaskId: String,
    private val assetLoaders: List<WebViewAssetLoader> = emptyList(),
    /** \u8fd9\u4e2a\u6807\u7b7e\u7684 DevTools \u4f1a\u8bdd\u5165\u53e3;\u9ed8\u8ba4\u662f\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u3002 */
    val devtools: WebDevtools = WebDevtools.of(context),
) {
    /** \u6807\u7b7e\u6c60\u63a5\u6536\u6807\u7b7e\u4e0a\u53d1\u751f\u7684\u4e8b\u3002\u90fd\u5728\u4e3b\u7ebf\u7a0b\u56de\u8c03\u3002 */
    interface Listener {
        fun onPageFinished(tab: WebTab) {}
        fun onCrashed(tab: WebTab) {}
        fun onExternalLink(tab: WebTab, link: ExternalLink) {}
        /** \u9875\u9762\u8981\u5f00\u65b0\u7a97\u53e3;\u8fd4\u56de true \u8868\u793a\u5df2\u63a5\u4e0b(\u628a\u65b0\u6807\u7b7e\u7684 WebView \u4ea4\u7ed9 [resultMsg])\u3002 */
        fun onCreateWindow(tab: WebTab, isUserGesture: Boolean, resultMsg: Message): Boolean = false
        /** \u5f39\u51fa\u7684\u65b0\u6807\u7b7e\u7b2c\u4e00\u6b21\u8981\u53bb\u522b\u7684\u7f51\u7ad9:\u6807\u7b7e\u6c60\u5173\u6389\u5b83\u3002 */
        fun onPopupRefused(tab: WebTab, url: String) {}
        /** \u9875\u9762\u8981\u5173\u6389\u81ea\u5df1\u8fd9\u4e2a\u7a97\u53e3(window.close())\u3002 */
        fun onCloseWindow(tab: WebTab) {}
        /** \u9875\u9762\u89e6\u53d1\u4e86\u4e0b\u8f7d(\u53ea\u4fdd\u5b58,\u4e0d\u6253\u5f00\u3001\u4e0d\u5b89\u88c5)\u3002 */
        fun onDownload(tab: WebTab, url: String, userAgent: String, contentDisposition: String?, mime: String?) {}
        /** \u9875\u9762\u5730\u5740\u3001\u6807\u9898\u6216\u52a0\u8f7d\u8fdb\u5ea6\u53d8\u4e86(\u7ed9\u770b\u5f97\u89c1\u7684\u6807\u7b7e\u5237\u65b0\u5730\u5740\u680f\u548c\u8fdb\u5ea6\u6761)\u3002 */
        fun onPageChanged(tab: WebTab) {}
        /** \u9875\u9762\u5f39\u4e86\u6846,\u8bb0\u5728 [dialogs] \u91cc\u7b49\u56de\u8bdd\u3002 */
        fun onDialog(tab: WebTab) {}
        /** \u6536\u5230\u4e86\u5f53\u524d\u9875\u9762\u7684\u7f51\u7ad9\u56fe\u6807\u3002 */
        fun onIcon(tab: WebTab, icon: Bitmap) {}
        /** \u7528\u6237\u81ea\u5df1\u770b\u7684\u6807\u7b7e\u8981\u9009\u6587\u4ef6:\u7531\u754c\u9762\u5f39\u7cfb\u7edf\u9009\u62e9\u5668,[callback] \u6536\u5230\u9009\u597d\u7684\u6587\u4ef6(\u53d6\u6d88\u4e3a null)\u3002\u8fd4\u56de true \u8868\u793a\u63a5\u4e0b\u3002 */
        fun onFileChooser(tab: WebTab, callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean = false
        /** \u7528\u6237\u81ea\u5df1\u770b\u7684\u6807\u7b7e\u8981\u6444\u50cf\u5934\u3001\u9ea6\u514b\u98ce\u7b49:\u7531\u754c\u9762\u95ee\u7528\u6237,[request] \u7531\u754c\u9762\u540c\u610f\u6216\u62d2\u7edd\u3002\u8fd4\u56de true \u8868\u793a\u63a5\u4e0b\u3002 */
        fun onPermissionRequest(tab: WebTab, request: PermissionRequest): Boolean = false
        fun onPermissionRequestCanceled(tab: WebTab, request: PermissionRequest) {}
        /** \u7528\u6237\u81ea\u5df1\u770b\u7684\u6807\u7b7e\u8981\u5b9a\u4f4d:\u7531\u754c\u9762\u95ee\u7528\u6237,[callback] \u7531\u754c\u9762\u56de\u8bdd\u3002\u8fd4\u56de true \u8868\u793a\u63a5\u4e0b\u3002 */
        fun onGeolocationRequest(tab: WebTab, origin: String?, callback: GeolocationPermissions.Callback): Boolean = false
        fun onGeolocationPermissionsHidePrompt(tab: WebTab) {}
        /** \u7f51\u9875\u8981\u5168\u5c4f\u64ad\u653e\u89c6\u9891:\u7531\u754c\u9762\u628a [view] \u76d6\u5230\u6574\u5c4f\u4e0a,\u5e76\u628a\u56de\u8c03\u7559\u7740,\u9000\u51fa\u65f6\u4ea4\u7ed9\u8c03\u7528\u65b9\u3002\u8fd4\u56de true \u8868\u793a\u63a5\u4e0b\u3002 */
        fun onFullscreen(tab: WebTab, view: View, callback: WebChromeClient.CustomViewCallback): Boolean = false
        /** \u7f51\u9875\u8981\u9000\u51fa\u5168\u5c4f\u3002 */
        fun onExitFullscreen(tab: WebTab) {}
    }

    /**
     * web_upload \u5148\u653e\u5728\u8fd9\u91cc\u7684\u3001\u8981\u4ea4\u7ed9\u9875\u9762\u6587\u4ef6\u9009\u62e9\u6846\u7684\u6587\u4ef6(\u5de5\u4f5c\u533a\u6587\u4ef6\u7684 content:// \u5730\u5740);
     * \u9009\u62e9\u6846\u5f39\u51fa\u65f6\u53d6\u8d70\u4e00\u6b21\u3002\u6ca1\u6709\u5f85\u4ea4\u7684\u6587\u4ef6\u65f6\u9009\u62e9\u6846\u76f4\u63a5\u53d6\u6d88\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u8bfb\u5199\u3002
     */
    var pendingUpload: List<Uri>? = null

    /** \u9875\u9762\u5f39\u4e86\u9009\u62e9\u6846\u3001\u5374\u6ca1\u6709\u5f85\u4ea4\u7684\u6587\u4ef6(\u88ab\u53d6\u6d88)\u7684\u6b21\u6570\u3002 */
    var choosersRefused: Int = 0
        private set

    /** \u8fd9\u4e2a\u6807\u7b7e\u5c5e\u4e8e\u54ea\u4e2a\u4efb\u52a1(\u7528\u6237\u81ea\u5df1\u7684\u6d4f\u89c8\u5668\u9875\u662f\u5b83\u81ea\u5df1\u7684\u7f16\u53f7);\u7528\u6237\u5173\u6389\u501f\u7ed9\u4efb\u52a1\u7684\u9875\u9762\u3001\u4efb\u52a1\u6536\u4e0b\u5b83\u65f6\u6539\u6210\u90a3\u4e2a\u4efb\u52a1\u3002 */
    var ownerTaskId: String = ownerTaskId
        internal set

    val view: WebView = WebView(context)

    /** \u8fd9\u4e2a\u6807\u7b7e\u4e0a\u7b49\u56de\u8bdd\u7684\u9875\u9762\u5f39\u6846\u3002 */
    val dialogs = PageDialogs()

    var listener: Listener? = null

    /** \u7531\u9875\u9762\u5f39\u51fa\u65f6\u4e3a\u6253\u5f00\u5b83\u7684\u9875\u9762\u5730\u5740\u3002\u5f39\u51fa\u7684\u6807\u7b7e\u7ec8\u751f\u53ea\u80fd\u5728\u8fd9\u4e2a\u7f51\u7ad9\u91cc\u5bfc\u822a\u3002 */
    var popupOpener: String? = null

    // \u5f39\u51fa\u7684\u6807\u7b7e\u5df2\u7ecf\u5728\u540c\u7ad9\u9875\u9762\u4e0a\u5f00\u59cb\u52a0\u8f7d\u8fc7:\u4e4b\u540e\u518d\u8981\u53bb\u522b\u7684\u7f51\u7ad9\u53ea\u62e6\u4e0b\u90a3\u6b21\u5bfc\u822a,\u4e0d\u518d\u5173\u6807\u7b7e
    private var popupCommitted = false
    /** \u5f53\u524d\u4e3b\u6587\u6863\u7684\u4ee3\u7406\u8ba4\u8bc1\u91cd\u8bd5\u989d\u5ea6(\u53ea\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u52a8)\u3002 */
    private val proxyAuth = WebProxyAuth()

    /** \u4e3b\u6587\u6863\u662f\u5426\u6b63\u5728\u52a0\u8f7d\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u8bfb\u5199\u3002 */
    var loading: Boolean = false
        private set

    /** \u4e3b\u6587\u6863\u7684\u52a0\u8f7d\u8fdb\u5ea6(0–100)\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u8bfb\u5199\u3002 */
    var progress: Int = 0
        private set

    /** \u6700\u8fd1\u4e00\u6b21 [load] \u662f\u5426\u7b49\u5230\u4e86\u52a0\u8f7d\u5b8c\u6210(\u542b\u51fa\u9519\u9875\u9762);\u8d85\u65f6\u4e3a false\u3002 */
    var lastLoadFinished: Boolean = false
        private set

    /** \u6700\u8fd1\u4e00\u6b21\u4e3b\u6587\u6863\u7684 HTTP \u9519\u8bef\u72b6\u6001(4xx/5xx);\u62ff\u4e0d\u5230\u6216\u6ca1\u51fa\u9519\u4e3a null\u3002 */
    var httpErrorStatus: Int? = null
        private set

    /** \u6700\u8fd1\u4e00\u6b21\u4e3b\u6587\u6863\u6ca1\u6253\u5f00\u65f6\u6d4f\u89c8\u5668\u7ed9\u7684\u9519\u8bef\u7801(\u5982 net::ERR_NAME_NOT_RESOLVED);\u6253\u5f00\u4e86\u6216\u6ca1\u51fa\u9519\u4e3a null\u3002 */
    var mainFrameError: String? = null
        private set

    /** \u6700\u8fd1\u4e00\u6b21 [load] \u671f\u95f4\u9875\u9762\u53d8\u6210\u4e86\u4e0b\u8f7d(\u4e3b\u6587\u6863\u662f\u4e2a\u6587\u4ef6)\u3002 */
    var loadBecameDownload: Boolean = false
        private set

    /** \u6700\u8fd1\u4e00\u6b21\u88ab\u62e6\u4e0b\u7684\u8df3 App \u94fe\u63a5;[load] \u5f00\u59cb\u65f6\u6e05\u7a7a\u3002 */
    var lastExternalLink: ExternalLink? = null
        private set

    /** [destroy] \u4e4b\u540e\u4e3a true\u3002 */
    @Volatile var destroyed: Boolean = false
        private set

    /** \u6e32\u67d3\u8fdb\u7a0b\u5d29\u6e83\u6216\u88ab\u7cfb\u7edf\u56de\u6536\u540e\u4e3a true,\u8be5\u6807\u7b7e\u4e0d\u80fd\u518d\u7528,\u7531\u4e0a\u5c42\u91cd\u65b0\u6253\u5f00\u3002 */
    @Volatile var crashed: Boolean = false
        private set

    /** \u6e32\u67d3\u8fdb\u7a0b\u4e0d\u662f\u81ea\u5df1\u5d29\u7684,\u662f\u7cfb\u7edf\u4e3a\u817e\u5185\u5b58\u6536\u56de\u7684([crashed] \u540c\u65f6\u4e3a true)\u3002 */
    @Volatile var reclaimed: Boolean = false
        private set

    private var pending: CompletableDeferred<Boolean>? = null
    // \u53d1\u8d77\u65b0\u52a0\u8f7d\u540e,\u8981\u7b49\u5230\u5b83\u81ea\u5df1\u7684 onPageStarted \u624d\u8ba4 onPageFinished,\u4e0a\u4e00\u6b21\u5bfc\u822a\u8fdf\u5230\u7684\u5b8c\u6210\u56de\u8c03\u4e0d\u7b97\u6570
    private var armed = false
    private var mainFrameFailed = false
    private var mainUrl: String? = null

    init {
        // \u914d\u7f6e\u8981\u5728 WebView \u505a\u4efb\u4f55\u522b\u7684\u4e8b\u4e4b\u524d\u8bbe\u5b9a
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            ProfileStore.getInstance().getOrCreateProfile(PROFILE)
            WebViewCompat.setProfile(view, PROFILE)
        }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            @Suppress("DEPRECATION")
            saveFormData = false
            setGeolocationEnabled(false)
            // \u65b0\u7a97\u53e3\u7ecf onCreateWindow \u4ea4\u7ed9\u6807\u7b7e\u6c60;\u811a\u672c\u4e0d\u80fd\u4e0d\u7ecf\u7528\u6237\u64cd\u4f5c\u5c31\u81ea\u5df1\u5f00\u7a97\u53e3
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
        }
        devtools.prepare(this, context)
        // \u7b2c\u4e09\u65b9 Cookie \u5173\u95ed(\u88c1\u5b9a);\u540e\u7eed\u786e\u6709\u7ad9\u70b9\u9700\u8981\u518d\u5355\u72ec\u5b9a
        cookieManager().setAcceptThirdPartyCookies(view, false)
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoaders.firstNotNullOfOrNull { it.shouldInterceptRequest(request.url) }

            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (request.isForMainFrame && refusePopup(url)) return true
                // \u8df3 App \u7684\u94fe\u63a5(intent:\u3001\u81ea\u5b9a\u4e49\u534f\u8bae\u3001\u5e94\u7528\u5546\u5e97)\u4e0d\u8df3;\u53ea\u6709\u4e3b\u6587\u6863\u7684\u624d\u544a\u8bc9\u6807\u7b7e\u6c60(\u5b50\u6846\u67b6\u91cc\u7684\u9759\u9ed8\u62e6\u4e0b)
                WebUrlPolicy.external(url)?.let { link ->
                    if (request.isForMainFrame) {
                        lastExternalLink = link
                        listener?.onExternalLink(this@WebTab, link)
                    }
                    return true
                }
                return false
            }

            override fun onPageStarted(v: WebView, url: String?, favicon: Bitmap?) {
                // \u5f39\u51fa\u7a97\u53e3\u7684\u7b2c\u4e00\u6b21\u5bfc\u822a\u4e0d\u4e00\u5b9a\u7ecf\u8fc7 shouldOverrideUrlLoading:\u8fd9\u91cc\u518d\u6838\u5bf9\u4e00\u6b21
                if (url != null && refusePopup(url)) {
                    v.stopLoading()
                    return
                }
                proxyAuth.onPageStarted()
                loading = true
                armed = true
                mainFrameFailed = false
                mainFrameError = null
                httpErrorStatus = null
                mainUrl = url
                devtools.onPageStarted(this@WebTab, url)
                listener?.onPageChanged(this@WebTab)
            }

            override fun doUpdateVisitedHistory(v: WebView, url: String?, isReload: Boolean) {
                listener?.onPageChanged(this@WebTab)
            }

            // \u9875\u9762\u5f00\u59cb\u663e\u793a\u65f6\u518d\u6838\u5bf9\u4e00\u6b21\u5f39\u51fa\u7a97\u53e3\u7684\u7f51\u7ad9(\u524d\u4e24\u5904\u90fd\u53ef\u80fd\u88ab\u7ed5\u8fc7\u65f6\u7684\u6700\u540e\u4e00\u9053)
            override fun onPageCommitVisible(v: WebView, url: String?) {
                if (url != null && refusePopup(url)) v.stopLoading()
            }

            override fun onPageFinished(v: WebView, url: String?) {
                if (!armed) return
                loading = false
                finish(!mainFrameFailed)
                listener?.onPageFinished(this@WebTab)
            }

            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    mainFrameFailed = true
                    mainFrameError = error.description?.toString()?.takeIf { it.isNotBlank() } ?: "net::error ${error.errorCode}"
                }
            }

            override fun onReceivedHttpError(v: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) {
                    httpErrorStatus = response.statusCode
                    mainFrameFailed = true
                }
            }

            // \u7f51\u7edc\u4ee3\u7406\u8981\u8d26\u53f7\u5bc6\u7801:\u53ea\u56de\u7b54\u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406 \u91cc\u90a3\u4e2a HTTP \u4ee3\u7406,\u7b54\u8fc7\u51e0\u6b21\u8fd8\u5728\u95ee(\u8d26\u53f7\u5bc6\u7801\u4e0d\u5bf9)\u5c31\u4e0d\u518d\u7b54;
            // \u7f51\u7ad9\u81ea\u5df1\u7684\u767b\u5f55\u6846\u4e0d\u5728\u8fd9\u91cc\u586b
            override fun onReceivedHttpAuthRequest(v: WebView, handler: HttpAuthHandler, host: String?, realm: String?) {
                val credentials = proxyAuth.credentialsFor(host)
                if (credentials == null) {
                    handler.cancel()
                    return
                }
                handler.proceed(credentials.first, credentials.second)
            }

            // \u8bc1\u4e66\u6709\u95ee\u9898\u4e00\u5f8b\u4e0d\u7ee7\u7eed
            override fun onReceivedSslError(v: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                if (error.url == mainUrl) {
                    mainFrameFailed = true
                    mainFrameError = "certificate_error ${error.primaryError}"
                }
            }

            // \u8fd4\u56de true \u624d\u4e0d\u4f1a\u8fde\u5e26\u6574\u4e2a App \u88ab\u6740;\u6807\u7b7e\u4f5c\u5e9f,\u7531\u6807\u7b7e\u6c60\u9500\u6bc1
            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                Log.w(TAG, "renderer gone for tab $id crashed=${detail.didCrash()}")
                crashed = true
                reclaimed = !detail.didCrash()
                loading = false
                (view.parent as? ViewGroup)?.removeView(view)
                finish(false)
                listener?.onCrashed(this@WebTab)
                return true
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(v: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                if (resultMsg == null) return false
                return listener?.onCreateWindow(this@WebTab, isUserGesture, resultMsg) ?: false
            }

            override fun onCloseWindow(window: WebView) {
                listener?.onCloseWindow(this@WebTab)
            }

            override fun onProgressChanged(v: WebView, newProgress: Int) {
                progress = newProgress
                listener?.onPageChanged(this@WebTab)
            }

            override fun onReceivedTitle(v: WebView, title: String?) {
                listener?.onPageChanged(this@WebTab)
            }

            override fun onReceivedIcon(v: WebView, icon: Bitmap?) {
                if (icon != null) listener?.onIcon(this@WebTab, icon)
            }

            // \u9875\u9762\u5f39\u6846:\u8bb0\u4e0b\u5c31\u8fd4\u56de(\u8fd4\u56de true \u8868\u793a\u81ea\u5df1\u5904\u7406,\u7cfb\u7edf\u4e0d\u5f39\u6846),\u4e0d\u5360\u754c\u9762\u7ebf\u7a0b;\u56de\u8bdd\u524d\u9875\u9762\u811a\u672c\u505c\u7740
            override fun onJsAlert(v: WebView, url: String?, message: String?, result: JsResult): Boolean =
                held(PageDialog.ALERT, message, null, result)

            override fun onJsConfirm(v: WebView, url: String?, message: String?, result: JsResult): Boolean =
                held(PageDialog.CONFIRM, message, null, result)

            override fun onJsPrompt(v: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean =
                held(PageDialog.PROMPT, message, defaultValue, result)

            override fun onJsBeforeUnload(v: WebView, url: String?, message: String?, result: JsResult): Boolean =
                held(PageDialog.BEFORE_UNLOAD, message, null, result)

            // \u7528\u6237\u53ef\u80fd\u770b\u4e0d\u89c1\u8fd9\u4e2a\u6807\u7b7e,\u4e0d\u66ff\u7528\u6237\u70b9\u540c\u610f;\u7528\u6237\u81ea\u5df1\u770b\u7684\u6807\u7b7e\u7531\u754c\u9762\u95ee
            override fun onPermissionRequest(request: PermissionRequest) {
                if (listener?.onPermissionRequest(this@WebTab, request) == true) return
                request.deny()
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                listener?.onPermissionRequestCanceled(this@WebTab, request)
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
                if (callback != null && listener?.onGeolocationRequest(this@WebTab, origin, callback) == true) return
                callback?.invoke(origin, false, false)
            }

            override fun onGeolocationPermissionsHidePrompt() {
                listener?.onGeolocationPermissionsHidePrompt(this@WebTab)
            }

            // \u6587\u4ef6\u9009\u62e9\u6846:agent \u5148\u7528 web_upload \u4e8b\u5148\u653e\u597d\u7684\u5de5\u4f5c\u533a\u6587\u4ef6(\u53d6\u8d70\u5373\u6e05);\u7528\u6237\u81ea\u5df1\u770b\u7684\u6807\u7b7e\u4ea4\u754c\u9762\u5f39\u7cfb\u7edf\u9009\u62e9\u5668
            // \u5168\u5c4f\u89c6\u9891:\u4ea4\u7ed9\u770b\u5f97\u89c1\u7684\u6807\u7b7e\u90a3\u4e00\u4fa7\u76d6\u5230\u6574\u5c4f;\u6ca1\u4eba\u63a5\u5c31\u7acb\u523b\u9000\u51fa
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (listener?.onFullscreen(this@WebTab, view, callback) == true) return
                callback.onCustomViewHidden()
            }

            override fun onHideCustomView() {
                listener?.onExitFullscreen(this@WebTab)
            }

            // \u6587\u4ef6\u9009\u62e9\u6846:\u53ea\u4ea4 web_upload \u4e8b\u5148\u653e\u597d\u7684\u5de5\u4f5c\u533a\u6587\u4ef6,\u53d6\u8d70\u5373\u6e05;\u6ca1\u6709\u5c31\u53d6\u6d88,\u4e0d\u5f39\u7cfb\u7edf\u9009\u62e9\u5668
            override fun onShowFileChooser(v: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                val files = pendingUpload
                pendingUpload = null
                if (!files.isNullOrEmpty()) {
                    val picked = if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) files else files.take(1)
                    callback.onReceiveValue(picked.toTypedArray())
                    return true
                }
                if (listener?.onFileChooser(this@WebTab, callback, params) == true) return true
                choosersRefused++
                callback.onReceiveValue(null)
                return true
            }
        }
        // \u4e0b\u8f7d\u6682\u4e0d\u63a5\u6536,\u7531\u4e0b\u8f7d\u6a21\u5757\u63a5\u624b
        // \u4e0b\u8f7d\u4ea4\u7ed9\u6807\u7b7e\u6c60(\u843d\u5230\u5de5\u4f5c\u533a);\u6587\u4ef6\u4e0d\u6253\u5f00\u3001\u4e0d\u5b89\u88c5
        view.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            val l = listener
            if (l == null) Log.i(TAG, "download ignored on tab $id: ${Redactor.network(url = url).url?.take(80) ?: "(redacted)"}")
            else l.onDownload(this, url, userAgent.orEmpty(), contentDisposition, mimetype)
            // \u6b63\u5728\u7b49\u52a0\u8f7d\u7684\u90a3\u6b21\u5bfc\u822a\u53d8\u6210\u4e86\u4e0b\u8f7d:\u9875\u9762\u4e0d\u4f1a\u518d\u52a0\u8f7d,\u4e0d\u7528\u7b49\u5230\u8d85\u65f6
            if (pending != null) {
                loadBecameDownload = true
                loading = false
                finish(false)
            }
        }
    }

    /** \u8bb0\u4e0b\u9875\u9762\u5f39\u6846;\u56de\u8bdd\u5728\u4e3b\u7ebf\u7a0b\u4ea4\u7ed9\u6d4f\u89c8\u5668(JsResult \u53ea\u80fd\u56de\u4e00\u6b21)\u3002 */
    private fun held(kind: String, message: String?, defaultText: String?, result: JsResult): Boolean {
        val text = message.orEmpty().take(PageDialog.MAX_MESSAGE)
        dialogs.open(PageDialog(kind, text, defaultText?.take(PageDialog.MAX_MESSAGE)), object : DialogReply {
            override fun accept(text: String?) {
                view.post { if (result is JsPromptResult && text != null) result.confirm(text) else result.confirm() }
            }
            override fun dismiss() {
                view.post { result.cancel() }
            }
        })
        Log.i(TAG, "page dialog $kind held on tab $id")
        listener?.onDialog(this)
        // \u52a0\u8f7d\u4e2d\u5f39\u6846:\u9875\u9762\u505c\u5728\u8fd9\u91cc\u4e86,\u52a0\u8f7d\u7b49\u5f85\u4e0d\u518d\u7b49\u5230\u8d85\u65f6
        if (pending != null) finish(true)
        return true
    }

    /**
     * \u5f39\u51fa\u7684\u6807\u7b7e\u8981\u5bfc\u822a\u5230\u548c\u6253\u5f00\u5b83\u7684\u9875\u9762\u4e0d\u540c\u7684\u7f51\u7ad9(about:blank \u9664\u5916):\u62e6\u4e0b\u3002\u8fd8\u6ca1\u5728\u540c\u7ad9\u9875\u9762\u4e0a\u52a0\u8f7d\u8fc7\u65f6\u4ea4\u6807\u7b7e\u6c60\u5173\u6389\u5b83,
     * \u4e4b\u540e\u53ea\u62e6\u8fd9\u6b21\u5bfc\u822a\u3002
     */
    private fun refusePopup(url: String): Boolean {
        val opener = popupOpener ?: return false
        if (url == "about:blank" || WebUrlPolicy.sameSite(opener, url)) {
            if (url != "about:blank") popupCommitted = true
            return false
        }
        if (!popupCommitted) listener?.onPopupRefused(this, url)
        else Log.i(TAG, "popup tab $id kept on its site, refused ${Redactor.network(url = url).url?.take(80) ?: "(redacted)"}")
        return true
    }

    private fun finish(ok: Boolean) {
        pending?.complete(ok)
        pending = null
        armed = false
    }

    /** \u6253\u5f00\u7f51\u5740\u5e76\u7b49\u4e3b\u6587\u6863\u52a0\u8f7d\u5b8c;\u8d85\u65f6\u3001\u4e3b\u6587\u6863\u51fa\u9519\u6216 HTTP 4xx/5xx \u8fd4\u56de false\u3002\u53ea\u63a5\u53d7 http/https \u7f51\u5740\u3002 */
    suspend fun load(url: String, timeoutMs: Long = 20_000): Boolean = withContext(Dispatchers.Main) {
        if (crashed) return@withContext false
        WebUrlPolicy.checkNavigable(url)?.let {
            Log.w(TAG, "refused to load a non-web address on tab $id: $it")
            lastLoadFinished = false
            return@withContext false
        }
        // \u7b2c\u4e00\u6b21\u5bfc\u822a\u524d\u628a\u684c\u9762\u7248\u4eff\u771f\u8bbe\u597d(\u8fde\u4e0d\u4e0a\u65f6\u81f3\u591a\u7b49\u4e00\u5c0f\u4f1a\u513f,\u7167\u5e38\u6253\u5f00)
        devtools.beforeLoad(this@WebTab, url)
        if (crashed || destroyed) return@withContext false
        finish(false)
        lastExternalLink = null
        lastLoadFinished = false
        mainFrameError = null
        loadBecameDownload = false
        val done = CompletableDeferred<Boolean>()
        pending = done
        loading = true
        view.loadUrl(url)
        val ok = withTimeoutOrNull(timeoutMs) { done.await() }
        lastLoadFinished = ok != null
        if (ok == null) {
            if (pending === done) finish(false)
            view.stopLoading()
            loading = false
        }
        ok ?: false
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        dialogs.close()
        devtools.release(this)
        listener = null
        finish(false)
        (view.parent as? ViewGroup)?.removeView(view)
        view.stopLoading()
        view.destroy()
    }

    companion object {
        private const val TAG = "OrbitWebTab"
        private const val PROFILE = "orbit"

        /**
         * \u7f51\u9875\u767b\u5f55\u6570\u636e\u6240\u5728\u7684 Cookie \u5e93:\u652f\u6301\u591a\u914d\u7f6e\u65f6\u662f orbit \u914d\u7f6e\u7684,\u5426\u5219\u662f\u9ed8\u8ba4\u7684\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
         * \u4e0d\u652f\u6301\u591a\u914d\u7f6e\u65f6\u5b83\u548c\u672c App \u8fdb\u7a0b\u91cc\u4efb\u4f55\u522b\u7684 WebView \u5171\u7528:App \u91cc\u4e0d\u5f97\u518d\u6709\u522b\u7684 WebView \u5904\u7406\u7f51\u7ad9\u767b\u5f55,\u5426\u5219\u767b\u5f55\u6001\u4f1a\u6df7\u5728\u4e00\u8d77\u3002
         */
        fun cookieManager(): CookieManager =
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                ProfileStore.getInstance().getOrCreateProfile(PROFILE).cookieManager
            } else {
                CookieManager.getInstance()
            }

        /** \u548c [cookieManager] \u540c\u4e00\u4e2a\u914d\u7f6e\u7684\u7f51\u9875\u5b58\u50a8(localStorage\u3001IndexedDB \u7b49)\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
        fun webStorage(): WebStorage =
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                ProfileStore.getInstance().getOrCreateProfile(PROFILE).webStorage
            } else {
                WebStorage.getInstance()
            }
    }
}
