package com.orbit.assistant.browser

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewDatabase
import com.orbit.assistant.cap.web.LoginProbe
import com.orbit.assistant.cap.web.LoginState
import com.orbit.assistant.cap.web.SiteRegistry
import com.orbit.assistant.cap.web.WebSites
import com.orbit.assistant.cap.web.WebTab
import com.orbit.assistant.core.cap.web.ExternalLink
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.core.screen.uistate.PageDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * \u6d4f\u89c8\u5668\u9875\u6b64\u523b\u6253\u5f00\u7684\u7f51\u9875\u3002[desktop]:\u6807\u7b7e\u6b64\u523b\u7528\u7684\u662f\u7535\u8111\u7248\u7f51\u9875;[loginFor]:\u8fd9\u6b21\u662f\u300c\u7ed9 Orbit \u767b\u5f55\u300d,\u4e3a\u8981\u767b\u5f55\u7684\u7f51\u7ad9
 * (\u7167 Orbit \u529e\u4e8b\u65f6\u7684\u8eab\u4efd\u6253\u5f00,\u89c1 [BrowserIdentity]),\u5e73\u5e38\u6d4f\u89c8\u4e3a null\u3002
 */
data class BrowserPage(
    val url: String,
    val title: String,
    val progress: Int,
    val loading: Boolean,
    val canBack: Boolean,
    val canForward: Boolean,
    val desktop: Boolean = false,
    val loginFor: String? = null,
)

/** \u7528\u6237\u6d4f\u89c8\u5668\u91cc\u7f51\u9875\u5f39\u51fa\u7684\u6587\u4ef6\u9009\u62e9\u6846\uff0c\u9009\u597d\u7684 URI \u53ea\u4ea4\u7ed9\u53d1\u8d77\u8bf7\u6c42\u7684\u6807\u7b7e\u3002 */
class FilePickRequest(val tab: WebTab, val callback: ValueCallback<Array<Uri>>, val params: WebChromeClient.FileChooserParams) {
    val id: String = UUID.randomUUID().toString()
    @Volatile var started = false
}

/** \u6807\u7b7e\u9875\u5217\u8868\u91cc\u7684\u4e00\u9879:[active] \u662f\u6b64\u523b\u770b\u7740\u7684\u90a3\u4e00\u4e2a\u3002 */
data class BrowserTab(val id: String, val title: String, val url: String, val host: String?, val active: Boolean)

/** \u5168\u5c4f\u89c6\u9891:\u7f51\u9875\u7ed9\u7684\u89c6\u56fe\u548c\u5b83\u8981\u6c42\u7684\u56de\u8c03\u3002 */
class FullscreenVideo(val view: View, val callback: WebChromeClient.CustomViewCallback)

/** \u9875\u5185\u67e5\u627e:\u662f\u5426\u5f00\u7740\u3001\u641c\u7684\u8bcd\u3001\u5171\u51e0\u5904\u3001\u73b0\u5728\u662f\u7b2c\u51e0\u5904(\u90fd\u4ece 1 \u6570)\u3002 */
data class FindState(val active: Boolean = false, val query: String = "", val matches: Int = 0, val index: Int = 0)

/** WebView \u7ed9\u7684\u5f53\u524d\u5339\u914d\u5e8f\u53f7\u4ece 0 \u6570;\u754c\u9762\u663e\u793a\u4ece 1 \u6570,\u6ca1\u6709\u5339\u914d\u65f6\u4e3a 0\u3002 */
internal fun findMatchIndex(active: Int, matches: Int): Int =
    if (matches > 0) (active + 1).coerceIn(1, matches) else 0

/**
 * \u7528\u6237\u81ea\u5df1\u7528\u7684\u6d4f\u89c8\u5668(\u4fa7\u680f\u300c\u6d4f\u89c8\u5668\u300d):\u4e00\u4e2a\u770b\u5f97\u89c1\u7684 [WebTab],\u548c Agent \u7684\u6807\u7b7e\u540c\u4e00\u4e2a\u7f51\u9875\u914d\u7f6e(Cookie\u3001\u7f51\u9875\u5b58\u50a8)\u3002
 * \u5728\u8fd9\u91cc\u767b\u5f55\u4e86,Orbit \u529e\u4e8b\u65f6\u4e5f\u662f\u767b\u5f55\u7684\u3002\u7528\u54ea\u4e00\u7248\u7f51\u9875\u7531 [BrowserIdentity] \u5b9a:\u5e73\u5e38\u9ed8\u8ba4\u624b\u673a\u7248\u3001\u6309\u7f51\u7ad9\u53ef\u6362\u6210\u7535\u8111\u7248
 * (\u8bb0\u5728 [modes]),\u300c\u7ed9 Orbit \u767b\u5f55\u300d\u65f6\u7167 Orbit \u529e\u4e8b\u65f6\u7684\u90a3\u4e00\u7248;\u89c4\u5219\u53ea\u88c5\u5728\u8fd9\u4e2a\u6807\u7b7e\u4e0a(WebDevtools.setModePolicy),
 * Agent \u7684\u6807\u7b7e\u4e0d\u53d7\u5f71\u54cd\u3002
 *
 * \u4e0d\u8fdb\u4efb\u4f55\u4efb\u52a1\u7684\u6807\u7b7e\u6c60,\u4e5f\u4e0d\u8d70 [com.orbit.assistant.cap.web.WebHandover] \u7684\u90a3\u4e00\u6b21\u63a5\u7ba1:Agent \u7684\u6807\u7b7e\u3001\u63a5\u7ba1\u7167\u5e38\u8fdb\u884c,\u4e92\u4e0d\u5f71\u54cd\u3002
 * \u6807\u7b7e\u653e\u5728\u8fdb\u7a0b\u91cc(\u8f6c\u5c4f\u3001\u9875\u9762\u91cd\u5efa\u65f6\u540c\u4e00\u4e2a WebView \u63a5\u7740\u7528),\u79bb\u5f00\u6d4f\u89c8\u5668\u9875\u65f6\u5173\u6389\u3002\u754c\u9762\u4e0d\u6b62\u4e00\u4e2a\u5b9e\u4f8b\u65f6,\u6d4f\u89c8\u5668\u9875\u53ef\u80fd\u540c\u65f6\u6709\u51e0\u5904:
 * \u89c6\u56fe\u6302\u5728\u54ea\u4e00\u5904\u3001\u54ea\u4e00\u5904\u8d70\u4e86\u624d\u5173\u7f51\u9875,\u89c1 [PageHosts]\u3002
 * WebView \u7684\u73af\u5883\u662f [MutableContextWrapper]:\u6302\u5230\u754c\u9762\u4e0a\u65f6\u6362\u6210\u90a3\u4e2a Activity(\u4e0b\u62c9\u6846\u3001\u957f\u6309\u83dc\u5355\u8981\u5b83),\u6458\u4e0b\u65f6\u6362\u56de App\u3002
 * \u9875\u9762\u6253\u5f00\u524d\u8fc7\u4e00\u904d [WebUrlPolicy.checkNavigable];\u8bbf\u95ee\u8fc7\u7684\u9875\u9762\u8bb0\u8fdb [recent];\u9875\u9762\u505c\u4e0b\u6765\u540e\u770b\u4e00\u773c\u767b\u5f55\u72b6\u6001,\u8bb0\u8fdb\u7ad9\u70b9\u767b\u8bb0\u8868\u3002
 * \u7528\u6237\u5728\u9875\u9762\u4e0a\u95ee Orbit \u65f6,\u770b\u7740\u7684\u8fd9\u4e00\u9875\u501f\u7ed9\u90a3\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u5f53\u5f53\u524d\u7f51\u9875\u6807\u7b7e(\u89c1 [loans]):\u9875\u9762\u5f00\u5173\u5f39\u7a97\u65f6\u501f\u7684\u8ddf\u7740\u6362,
 * \u5173\u6389\u9875\u9762\u65f6\u4ea4\u7ed9\u4efb\u52a1\u63a5\u7740\u7528\u3001\u4e0d\u9500\u6bc1;\u7528\u6237\u4eb2\u624b\u6478\u9875\u9762([userTouched])\u65f6\u544a\u8bc9\u501f\u7740\u5b83\u7684\u4efb\u52a1\u3002
 * \u53ea\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
 */
class UserBrowser private constructor(private val app: Context) {
    val sites: SiteRegistry = WebSites.registry(app)
    private val dir = File(app.filesDir, "web")
    val recent = RecentPages(dir)
    val favorites = BrowserFavorites(dir)
    val bookmarks = PageBookmarks(dir)
    val looks = SiteLooks(dir)
    /** \u7528\u6237\u6d4f\u89c8\u5668\u7684\u4e0b\u8f7d:\u4ea4\u7ed9\u7cfb\u7edf\u4e0b\u8f7d,\u5217\u8868\u4e5f\u95ee\u7cfb\u7edf\u8981\u3002 */
    val downloads = BrowserDownloads(app, dir)
    /** \u8d77\u59cb\u9875\u548c\u5730\u5740\u680f\u7528\u7684\u641c\u7d22\u5f15\u64ce;\u7528\u6237\u53ef\u4ee5\u5728\u8d77\u59cb\u9875\u6362,\u4e5f\u53ef\u4ee5\u81ea\u5df1\u52a0\u3002 */
    val searchEngine = SearchEngineStore(dir)
    private val modes = UserSiteModes(dir)
    /** \u770b\u7740\u7684\u8fd9\u4e00\u9875\u501f\u7ed9\u4efb\u52a1(\u89c1 [PageLoans])\u3002 */
    val loans = PageLoans<WebTab>()
    /** \u6807\u7b7e\u7f16\u53f7:\u6bcf\u4e2a\u90fd\u4e0d\u4e00\u6837(\u9875\u9762\u548c\u5b83\u5f39\u51fa\u7684\u7a97\u53e3\u53ef\u80fd\u5148\u540e\u501f\u7ed9\u540c\u4e00\u4e2a\u4efb\u52a1)\u3002 */
    private var tabCount = 0

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wrapper = MutableContextWrapper(app)
    /** \u666e\u901a\u6807\u7b7e(\u5f39\u51fa\u7684\u7a97\u53e3\u4e0d\u5728\u91cc\u9762),\u6309\u6253\u5f00\u987a\u5e8f\u3002 */
    private val openTabs = ArrayList<WebTab>()
    private var tab: WebTab? = null
        set(value) {
            if (field !== value) denyPendingPermissions()
            field = value
        }
    /** \u9875\u9762\u5f39\u51fa\u7684\u7a97\u53e3\u5f00\u7740\u65f6([tab] \u662f\u5f39\u7a97),\u6253\u5f00\u5b83\u7684\u90a3\u4e00\u9875;\u6ca1\u6709\u5f39\u7a97\u4e3a null\u3002 */
    private var opener: WebTab? = null
    private val hosts = PageHosts<ViewGroup, Context>()
    /** \u6bcf\u4e2a\u6807\u7b7e\u5404\u81ea\u7684\u300c\u7ed9 Orbit \u767b\u5f55\u300d\u7f51\u7ad9;\u5e73\u5e38\u6d4f\u89c8\u4e3a null\u3002 */
    private val loginFor = HashMap<WebTab, String?>()
    /** \u6bcf\u4e2a\u6807\u7b7e\u5404\u81ea\u7684\u767b\u5f55\u63a2\u6d4b\u4efb\u52a1\u3002 */
    private val probes = HashMap<WebTab, Runnable>()

    private val _page = MutableStateFlow<BrowserPage?>(null)
    /** \u4e3a null \u65f6\u6ca1\u6709\u6253\u5f00\u7684\u7f51\u9875(\u663e\u793a\u8d77\u59cb\u9875)\u3002 */
    val page: StateFlow<BrowserPage?> = _page.asStateFlow()

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    /** \u6253\u5f00\u7684\u666e\u901a\u6807\u7b7e,\u6309\u6253\u5f00\u987a\u5e8f;[BrowserTab.active] \u662f\u770b\u7740\u7684\u90a3\u4e00\u4e2a\u3002 */
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _find = MutableStateFlow(FindState())
    /** \u9875\u5185\u67e5\u627e\u7684\u72b6\u6001;\u5173\u95ed\u65f6\u4e3a [FindState.active] = false\u3002 */
    val find: StateFlow<FindState> = _find.asStateFlow()

    private val _fullscreen = MutableStateFlow<FullscreenVideo?>(null)
    /** \u6b63\u5728\u5168\u5c4f\u64ad\u653e\u7684\u89c6\u9891;\u6ca1\u6709\u4e3a null\u3002 */
    val fullscreen: StateFlow<FullscreenVideo?> = _fullscreen.asStateFlow()

    private val _dialog = MutableStateFlow<PageDialog?>(null)
    /** \u9875\u9762\u5f39\u51fa\u3001\u7b49\u7528\u6237\u56de\u8bdd\u7684\u6846\u3002 */
    val dialog: StateFlow<PageDialog?> = _dialog.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    /** \u7ed9\u7528\u6237\u7684\u4e00\u53e5\u63d0\u793a(\u62e6\u4e0b\u4e86\u4ec0\u4e48\u3001\u9875\u9762\u5d29\u4e86);\u663e\u793a\u540e\u8c03 [noticeShown]\u3002 */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _filePick = MutableStateFlow<FilePickRequest?>(null)
    /** \u7f51\u9875\u8981\u9009\u6587\u4ef6,\u7b49\u754c\u9762\u5f39\u7cfb\u7edf\u9009\u62e9\u5668;\u9009\u597d\u540e\u8c03 [answerFileChooser]\u3002 */
    val filePick: StateFlow<FilePickRequest?> = _filePick.asStateFlow()

    private val mediaPermissions = BrowserPermissionRequests<PermissionRequest>()
    /** \u7f51\u9875\u8981\u6444\u50cf\u5934\u3001\u9ea6\u514b\u98ce\u7b49,\u7b49\u754c\u9762\u95ee\u7528\u6237;\u56de\u7b54\u65f6\u8c03 [answerPagePermission]\u3002 */
    internal val pagePermission = mediaPermissions.pending

    private val locationPermissions = BrowserPermissionRequests<GeolocationPermissions.Callback>()
    /** \u7f51\u9875\u8981\u5b9a\u4f4d,\u7b49\u754c\u9762\u95ee\u7528\u6237;\u56de\u7b54\u65f6\u8c03 [answerGeolocation]\u3002 */
    internal val geoPermission = locationPermissions.pending

    /** \u7cfb\u7edf\u9009\u62e9\u5668\u56de\u6765\u4e86:\u4ea4\u56de\u7f51\u9875;\u53d6\u6d88(\u7a7a)\u4ea4 null\u3002 */
    fun answerFileChooser(id: String, uris: List<Uri>?) {
        val r = _filePick.takeFileRequest(id, FilePickRequest::id) ?: return
        r.callback.onReceiveValue(uris?.takeIf { tab === r.tab && it.isNotEmpty() }?.toTypedArray())
    }

    /** \u7528\u6237\u540c\u610f\u6216\u62d2\u7edd\u7f51\u9875\u7528\u6444\u50cf\u5934\u3001\u9ea6\u514b\u98ce\u3002 */
    fun answerPagePermission(id: String, grant: Boolean) {
        val request = mediaPermissions.take(id)?.value ?: return
        if (grant) {
            // \u53ea\u6388\u6444\u50cf\u5934\u548c\u9ea6\u514b\u98ce,\u8bf7\u6c42\u91cc\u5939\u5e26\u7684 MIDI\u3001\u53d7\u4fdd\u62a4\u5a92\u4f53\u4e0d\u653e\u884c
            val allowed = request.resources
                .filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }
                .toTypedArray()
            request.grant(allowed)
        } else {
            request.deny()
        }
    }

    /** \u7528\u6237\u540c\u610f\u6216\u62d2\u7edd\u7f51\u9875\u7528\u5b9a\u4f4d\u3002 */
    fun answerGeolocation(id: String, grant: Boolean) {
        val r = locationPermissions.take(id) ?: return
        r.value.invoke(r.origin, grant, false)
    }

    private fun answerPendingRequests() {
        _filePick.value?.callback?.onReceiveValue(null)
        _filePick.value = null
        denyPendingPermissions()
    }

    private fun denyPendingPermissions() {
        pagePermission.value?.let { answerPagePermission(it.id, false) }
        geoPermission.value?.let { answerGeolocation(it.id, false) }
    }

    /**
     * \u6253\u5f00\u5730\u5740\u680f\u6216\u641c\u7d22\u6846\u91cc\u7684\u4e00\u53e5\u8bdd(\u89c1 [AddressInput])\u3002\u6253\u4e0d\u5f00\u65f6\u8fd4\u56de\u7ed9\u7528\u6237\u770b\u7684\u539f\u56e0,\u4e0d\u52a8\u5f53\u524d\u9875\u9762\u3002
     */
    fun submit(input: String): String? {
        val url = AddressInput.resolve(input, searchEngine.choices.value.selected) ?: return null
        return open(url)
    }

    /** \u5e73\u5e38\u6d4f\u89c8\u6253\u5f00\u7f51\u5740;\u6253\u4e0d\u5f00\u65f6\u8fd4\u56de\u539f\u56e0\u3002 */
    fun open(url: String): String? = load(url, null)

    /** \u5728\u65b0\u6807\u7b7e\u6253\u5f00\u4e00\u9875;[select] \u4e3a false \u65f6\u7559\u5728\u540e\u53f0,\u4e0d\u5207\u8fc7\u53bb\u3002\u6253\u4e0d\u5f00\u65f6\u8fd4\u56de\u539f\u56e0\u3002 */
    fun openInNewTab(url: String, select: Boolean): String? {
        refusal(url)?.let { return it }
        val prev = tab
        newTab()
        val error = open(url)
        if (error != null) {
            tab?.let { closeTab(it.id) }
            prev?.let { selectTab(it.id) }
            return error
        }
        if (!select && prev != null) selectTab(prev.id)
        return null
    }

    /** \u6253\u5f00\u5e38\u7528\u7f51\u7ad9:\u8fd8\u6ca1\u767b\u5f55\u7684\u8d70\u300c\u7ed9 Orbit \u767b\u5f55\u300d,\u7167 Orbit \u529e\u4e8b\u65f6\u7684\u90a3\u4e00\u7248\u6253\u5f00\u3002 */
    fun openFavorite(site: FavoriteSite): String? =
        load("https://${site.host}/", site.host.takeIf { BrowserIdentity.loginFlow(site) })

    /**
     * \u5f53\u524d\u7f51\u7ad9\u6362\u6210\u7535\u8111\u7248([desktop])\u6216\u6362\u56de\u624b\u673a\u7248,\u8bb0\u4f4f,\u4e0b\u6b21\u4e5f\u8fd9\u6837;\u4e0d\u518d\u7b97\u300c\u7ed9 Orbit \u767b\u5f55\u300d\u3002
     * \u6309\u65b0\u7684\u7248\u672c\u91cd\u65b0\u6253\u5f00\u5f53\u524d\u9875\u3002
     */
    fun setDesktop(desktop: Boolean) {
        val t = tab ?: return
        val url = currentUrl() ?: return
        val host = WebUrlPolicy.host(url) ?: return
        modes.set(host, desktop)
        loginFor[t] = null
        navigate(t, url)
    }

    /** \u300c\u7ed9 Orbit \u767b\u5f55\u300d\u6b64\u523b\u8981\u767b\u5f55\u7684\u7f51\u7ad9;\u5e73\u5e38\u6d4f\u89c8\u4e3a null\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
    fun loginHost(): String? = tab?.let { loginFor[it] }

    /**
     * \u300c\u7ed9 Orbit \u767b\u5f55\u300d\u91cc\u70b9\u4e86\u300c\u767b\u5f55\u597d\u4e86\u300d:\u770b\u4e00\u773c\u9875\u9762\u3002\u770b\u51fa\u8fd8\u6ca1\u767b\u5f55\u65f6\u63d0\u793a\u4e00\u53e5;\u770b\u51fa\u5df2\u767b\u5f55\u3001\u6216\u770b\u4e0d\u51fa\u6765(\u4fe1\u7528\u6237\u7684\u8bdd)\u65f6
     * \u628a\u8fd9\u4e2a\u7f51\u7ad9\u8bb0\u6210\u5df2\u767b\u5f55,\u56de\u5230\u8d77\u59cb\u9875\u3002\u9875\u9762\u8fd8\u5728\u52a0\u8f7d\u7b49\u770b\u4e0d\u4e86\u65f6,\u7b49 [CONFIRM_WAIT_MS] \u540e\u6309\u770b\u4e0d\u51fa\u6765\u7b97\u3002
     */
    fun confirmLogin() {
        val t = tab ?: return
        val site = loginFor[t] ?: return
        var done = false
        fun finish(state: LoginState) {
            if (done || t !== tab || t.destroyed) return
            done = true
            if (state == LoginState.SignedOut) {
                _notice.value = tr(R.string.browser_not_logged_in)
                return
            }
            sites.markLoggedIn(site)
            currentUrl()?.let(WebUrlPolicy::host)?.takeIf { it != site && BrowserFavorites.siteKey(it) == BrowserFavorites.siteKey(site) }?.let(sites::markLoggedIn)
            WebTab.cookieManager().flush()
            Log.i(TAG, "browser login confirmed for $site ($state)")
            _notice.value = LOGGED_IN_NOTICE
            closeActiveTab()
        }
        val timeout = Runnable { finish(LoginState.Unknown) }
        main.postDelayed(timeout, CONFIRM_WAIT_MS)
        LoginProbe.probe(t) { _, state ->
            main.post {
                main.removeCallbacks(timeout)
                finish(state)
            }
        }
    }

    private fun load(url: String, login: String?): String? {
        refusal(url)?.let { return it }
        stopFind()
        val t = tab ?: newTopTab()
        loginFor[t] = login
        _page.value = BrowserPage(url, "", 0, true, false, false, desktop = !t.devtools.isMobile(t), loginFor = login)
        navigate(t, url)
        return null
    }

    private fun navigate(t: WebTab, url: String) {
        scope.launch {
            // \u548c Agent \u7684\u6807\u7b7e\u4e00\u6837:\u5bfc\u822a\u524d\u6309\u8fd9\u4e2a\u6807\u7b7e\u7684\u89c4\u5219\u628a\u684c\u9762\u7248\u6216\u624b\u673a\u7248\u7684\u8bbe\u7f6e\u4e0e\u4eff\u771f\u6362\u597d(\u81f3\u591a\u7b49\u4e00\u5c0f\u4f1a\u513f)
            t.devtools.beforeLoad(t, url)
            if (!t.destroyed) t.view.loadUrl(url)
        }
    }

    private fun currentUrl(): String? = tab?.view?.url?.takeIf { it.startsWith("http") } ?: _page.value?.url

    fun back() { tab?.view?.takeIf { it.canGoBack() }?.goBack() }
    fun forward() { tab?.view?.takeIf { it.canGoForward() }?.goForward() }
    fun reload() { tab?.view?.reload() }
    fun stop() {
        tab?.view?.stopLoading()
        refresh()
    }

    /** \u7cfb\u7edf\u8fd4\u56de\u952e:\u7f51\u9875\u80fd\u540e\u9000\u5c31\u540e\u9000,\u4e0d\u80fd\u65f6\u5f00\u7740\u5f39\u7a97\u5c31\u5173\u6389\u5f39\u7a97,\u5426\u5219\u5173\u6389\u5f53\u524d\u6807\u7b7e\u3002\u6ca1\u6709\u6253\u5f00\u7684\u7f51\u9875\u65f6\u8fd4\u56de false\u3002 */
    /** \u5f53\u524d\u6807\u7b7e\u8fd8\u80fd\u4e0d\u80fd\u5728\u81ea\u5df1\u91cc\u9762\u540e\u9000\u3002 */
    fun canGoBackInTab(): Boolean = tab?.view?.canGoBack() == true

    fun systemBack(): Boolean {
        val v = tab?.view ?: return false
        if (v.canGoBack()) v.goBack() else if (opener != null) closePopup() else closeActiveTab()
        return true
    }

    /** \u5173\u6389\u6240\u6709\u6807\u7b7e\u56de\u5230\u8d77\u59cb\u9875\u3002\u501f\u7ed9\u4efb\u52a1\u7684\u6807\u7b7e\u4ea4\u7ed9\u4efb\u52a1\u63a5\u7740\u7528(\u4efb\u52a1\u6536\u4e0b\u4e86\u5c31\u4e0d\u9500\u6bc1)\u3002 */
    fun closePage() {
        answerPendingRequests()
        stopFind()
        clearFullscreen()
        probes.values.forEach(main::removeCallbacks)
        probes.clear()
        loginFor.clear()
        opener = null
        tab?.takeIf { it !in openTabs }?.let { popup ->
            if (!loans.closing(popup)) popup.destroy() else handedOff(popup)
        }
        val all = openTabs.toList()
        openTabs.clear()
        all.forEach { t ->
            if (!loans.closing(t)) t.destroy() else handedOff(t)
        }
        loans.withdraw()
        tab = null
        _page.value = null
        _dialog.value = null
        publishTabs()
    }

    /** \u5f00\u4e00\u4e2a\u7a7a\u6807\u7b7e\u5e76\u663e\u793a\u8d77\u59cb\u9875\u3002 */
    fun newTab() {
        if (opener != null) closePopup()
        stopFind()
        clearFullscreen()
        newTopTab()
        _page.value = null
        _dialog.value = null
    }

    /** \u6362\u5230\u6807\u7b7e [id];\u627e\u4e0d\u5230\u4e0d\u52a8\u3002 */
    fun selectTab(id: String) {
        val target = openTabs.firstOrNull { it.id == id } ?: return
        if (target === tab && opener == null) return
        if (opener != null) closePopup()
        if (target === tab) return
        stopFind()
        exitFullscreen()
        val prev = tab
        if (prev != null && loans.closing(prev)) {
            openTabs.remove(prev)
            loginFor.remove(prev)
            probes.remove(prev)?.let(main::removeCallbacks)
            handedOff(prev)
        }
        tab = target
        showActive()
        publishTabs()
    }

    /** \u5173\u6389\u6807\u7b7e [id];\u5173\u7684\u662f\u770b\u7740\u7684,\u5c31\u6362\u5230\u65c1\u8fb9\u4e00\u4e2a,\u6ca1\u6709\u5c31\u56de\u8d77\u59cb\u9875\u3002 */
    fun closeTab(id: String) {
        val t = openTabs.firstOrNull { it.id == id } ?: return
        // \u5173\u7684\u662f\u5f39\u7a97\u7684\u7236\u9875:\u5148\u628a\u5f39\u7a97\u6536\u8d77\u6765,\u5426\u5219\u5f39\u7a97\u5173\u6389\u65f6\u4f1a\u56de\u5230\u4e00\u4e2a\u5df2\u7ecf\u6ca1\u4e86\u7684\u9875\u9762
        if (t === opener) closePopup()
        if (t === tab) denyPendingPermissions()
        val index = openTabs.indexOf(t)
        openTabs.removeAt(index)
        loginFor.remove(t)
        probes.remove(t)?.let(main::removeCallbacks)
        // \u53ea\u501f\u51fa/\u770b\u7740\u7684\u6807\u7b7e\u624d\u8d70\u501f\u51fa\u903b\u8f91;\u5173\u540e\u53f0\u6807\u7b7e\u4e0d\u8be5\u628a\u5f53\u524d\u9875\u7b54\u5e94\u501f\u51fa\u7684\u90a3\u4efd\u4f5c\u5e9f
        val handed = if (t === tab || loans.current?.tab === t) loans.closing(t) else false
        if (!handed) t.destroy() else handedOff(t)
        if (t === tab) {
            stopFind()
            clearFullscreen()
            tab = openTabs.getOrNull(index) ?: openTabs.lastOrNull()
            if (tab == null) {
                _page.value = null
                _dialog.value = null
                wrapper.baseContext = app
            } else {
                showActive()
            }
        }
        publishTabs()
    }

    /** \u5173\u6389\u770b\u7740\u7684\u6807\u7b7e(\u6709\u5f39\u7a97\u65f6\u5148\u5173\u5f39\u7a97)\u3002 */
    fun closeActiveTab() {
        if (opener != null) {
            closePopup()
            return
        }
        tab?.let { closeTab(it.id) } ?: run {
            _page.value = null
            publishTabs()
        }
    }

    private fun newTopTab(): WebTab = createTab().also {
        openTabs += it
        tab = it
        loginFor[it] = null
        place()
        publishTabs()
    }

    private fun publishTabs() {
        val active = tab
        _tabs.value = openTabs.map { t ->
            val url = t.view.url?.takeIf { it.startsWith("http") }.orEmpty()
            val title = t.view.title?.takeIf { it.isNotBlank() && it != url } ?: url
            BrowserTab(t.id, title, url, WebUrlPolicy.host(url), t === active)
        }
    }

    /** \u628a\u770b\u7740\u7684\u6807\u7b7e\u6302\u5230\u754c\u9762\u4e0a;\u65b0\u5f00\u8fd8\u6ca1\u52a0\u8f7d\u7684\u6807\u7b7e\u56de\u5230\u8d77\u59cb\u9875\u3002 */
    private fun showActive() {
        val t = tab ?: run {
            _page.value = null
            return
        }
        place()
        val url = t.view.url
        if (url == null || url.isEmpty() || url == "about:blank") _page.value = null else refresh()
        _dialog.value = t.dialogs.current
    }

    // ---------- \u9875\u5185\u67e5\u627e ----------

    /** \u6253\u5f00\u9875\u5185\u67e5\u627e\u6761\u3002 */
    fun startFind() {
        if (tab == null) return
        _find.value = FindState(active = true)
    }

    fun setFindQuery(query: String) {
        val v = tab?.view ?: return
        val q = query.trim()
        if (q.isEmpty()) {
            v.clearMatches()
            _find.value = FindState(active = true)
        } else {
            v.findAllAsync(q)
            _find.value = FindState(active = true, query = query, matches = 0, index = 0)
        }
    }

    fun findNext(forward: Boolean) {
        tab?.view?.findNext(forward)
    }

    fun stopFind() {
        tab?.view?.clearMatches()
        _find.value = FindState()
    }

    // ---------- \u5168\u5c4f\u89c6\u9891 ----------

    /** \u9000\u51fa\u5168\u5c4f,\u8ba9\u7f51\u9875\u6062\u590d\u5185\u5d4c\u64ad\u653e\u3002 */
    fun exitFullscreen() {
        val f = _fullscreen.value ?: return
        _fullscreen.value = null
        f.callback.onCustomViewHidden()
    }

    private fun clearFullscreen() {
        val f = _fullscreen.value ?: return
        _fullscreen.value = null
        (f.view.parent as? ViewGroup)?.removeView(f.view)
    }

    // ---------- \u6e05\u9664\u6d4f\u89c8\u6570\u636e ----------

    /** \u6e05\u6389\u9009\u4e2d\u7684\u6d4f\u89c8\u6570\u636e\u3002\u7f51\u7ad9\u6570\u636e\u4f1a\u9000\u51fa\u6240\u6709\u7f51\u7ad9,\u5305\u62ec Orbit \u529e\u4e8b\u65f6\u7528\u7684\u90a3\u4e9b\u3002 */
    fun clearBrowsingData(history: Boolean, siteData: Boolean, cache: Boolean) {
        if (history) recent.clear()
        if (siteData) {
            runCatching {
                WebTab.cookieManager().removeAllCookies(null)
                WebTab.cookieManager().flush()
                WebTab.webStorage().deleteAllData()
                WebViewDatabase.getInstance(app).clearHttpAuthUsernamePassword()
                sites.clear()
            }
            loginFor.keys.forEach { loginFor[it] = null }
            refresh()
        }
        if (cache) {
            openTabs.forEach { runCatching { it.view.clearCache(true) } }
            tab?.let { runCatching { it.view.clearCache(true) } }
        }
    }

    // \u4ea4\u7ed9\u4efb\u52a1\u7684\u6807\u7b7e:\u4e0d\u518d\u662f\u8fd9\u91cc\u7684(\u89c6\u56fe\u5df2\u7531\u4efb\u52a1\u6302\u5230\u5b83\u7684\u7f51\u9875\u663e\u793a\u4e0a),\u73af\u5883\u6362\u56de App(\u4e0d\u7559\u7740\u754c\u9762)
    private fun handedOff(t: WebTab) {
        wrapper.baseContext = app
        Log.i(TAG, "browser page ${t.id} handed to the task that borrowed it")
    }

    // ---------- \u5728\u8fd9\u4e00\u9875\u4e0a\u95ee Orbit ----------

    /** \u6b64\u523b\u770b\u7740\u7684\u8fd9\u4e00\u9875(\u7ed9 Orbit \u7684\u8bf4\u660e\u7528);\u6ca1\u6709\u6253\u5f00\u7684\u7f51\u9875\u4e3a null\u3002 */
    fun pageInfo(): com.orbit.assistant.core.agent.AttachedPage.Page? {
        val url = currentUrl()?.takeIf { it.startsWith("http") } ?: return null
        val title = tab?.view?.title?.takeIf { it != url }.orEmpty().ifEmpty { _page.value?.title.orEmpty() }
        return com.orbit.assistant.core.agent.AttachedPage.Page(url, title)
    }

    /** \u8bfb\u7528\u6237\u5728\u9875\u9762\u4e0a\u9009\u4e2d\u7684\u5b57,\u4ea4\u7ed9 [onText](\u6ca1\u9009\u3001\u8bfb\u4e0d\u5230\u4e3a null)\u3002 */
    fun readSelection(onText: (String?) -> Unit) {
        val t = tab ?: return onText(null)
        t.view.evaluateJavascript(SELECTION_SCRIPT) { raw ->
            val text = runCatching { org.json.JSONArray("[$raw]").optString(0) }.getOrNull()
            onText(text?.takeIf { raw != "null" && it.isNotBlank() })
        }
    }

    /** \u7528\u6237\u5728\u8fd9\u4e00\u9875\u4e0a\u95ee\u4e86,\u9875\u9762\u501f\u7ed9\u5bf9\u8bdd [conversationId] \u63a5\u4e0b\u6765\u5f00\u8dd1\u7684\u4efb\u52a1\u3002 */
    fun lend(conversationId: String) = loans.offer(conversationId)

    /** \u5bf9\u8bdd [conversationId] \u7684\u4efb\u52a1 [runKey] \u5f00\u8dd1\u65f6\u6765\u53d6\u7b54\u5e94\u501f\u7ed9\u5b83\u7684\u9875\u9762;\u6ca1\u7b54\u5e94\u8fc7\u3001\u9875\u9762\u6ca1\u4e86\u3001\u5df2\u501f\u51fa\u65f6\u4e3a null\u3002 */
    fun claim(conversationId: String, runKey: String): PageLoans.Loan<WebTab>? =
        loans.claim(conversationId, runKey, tab?.takeIf { !it.destroyed && !it.crashed })

    /** \u7528\u6237\u4eb2\u624b\u6478\u4e86\u770b\u7740\u7684\u9875\u9762(\u771f\u5b9e\u7684\u89e6\u6478,\u4e0d\u662f Orbit \u81ea\u5df1\u53d1\u7684\u8f93\u5165)\u3002 */
    fun userTouched() {
        tab?.let(loans::touched)
    }

    /** \u56de\u7b54\u9875\u9762\u5f39\u6846\u3002 */
    fun answerDialog(accept: Boolean, text: String?) {
        tab?.dialogs?.answer(accept, text)
        _dialog.value = tab?.dialogs?.current
    }

    fun noticeShown() {
        _notice.value = null
    }

    /** \u4e00\u5904\u6d4f\u89c8\u5668\u9875(\u754c\u9762\u7684\u4e00\u4e2a\u5b9e\u4f8b\u4e0a)\u8981\u7528\u7684\u4f4d\u7f6e;\u4ea4\u7ed9 [openHost]\u3001[setContainer]\u3001[hostStarted]\u3001[closeHost]\u3002 */
    fun newHost(activity: Context): PageHosts.Host<ViewGroup, Context> = PageHosts.Host(activity)

    /** \u8fd9\u4e00\u5904\u8fdb\u4e86\u6d4f\u89c8\u5668\u9875\u3002 */
    fun openHost(host: PageHosts.Host<ViewGroup, Context>) {
        hosts.open(host)
        place()
    }

    /** \u8fd9\u4e00\u5904\u56de\u5230\u4e86\u524d\u53f0:\u7f51\u9875\u89c6\u56fe\u6302\u5230\u5b83\u8fd9\u91cc\u3002 */
    fun hostStarted(host: PageHosts.Host<ViewGroup, Context>) {
        hosts.started(host)
        place()
    }

    /** \u8fd9\u4e00\u5904\u7ed9\u7f51\u9875\u7559\u7684\u5bb9\u5668\u6709\u4e86([container])\u6216\u6ca1\u4e86(null)\u3002 */
    fun setContainer(host: PageHosts.Host<ViewGroup, Context>, container: ViewGroup?) {
        val old = host.container
        hosts.setContainer(host, container)
        if (old !== container) old?.removeAllViews()
        place()
    }

    /**
     * \u8fd9\u4e00\u5904\u79bb\u5f00\u4e86\u6d4f\u89c8\u5668\u9875\u3002\u662f\u6700\u540e\u4e00\u5904\u3001\u53c8\u4e0d\u662f\u8f6c\u5c4f([keepPage] \u4e3a false)\u65f6\u5173\u6389\u7f51\u9875;
     * \u4e0d\u662f\u6700\u540e\u4e00\u5904\u65f6\u7f51\u9875\u7559\u7ed9\u522b\u5904(\u89c6\u56fe\u6362\u5230\u522b\u5904\u53bb)\u3002
     */
    fun closeHost(host: PageHosts.Host<ViewGroup, Context>, keepPage: Boolean) {
        host.container?.removeAllViews()
        if (hosts.close(host) && !keepPage) closePage() else place()
    }

    /**
     * \u628a\u7f51\u9875\u89c6\u56fe\u6302\u5230\u8be5\u6302\u7684\u90a3\u4e00\u5904([PageHosts.target]),\u73af\u5883\u6362\u6210\u90a3\u4e00\u5904\u7684\u754c\u9762;\u6ca1\u6709\u80fd\u6302\u7684\u5730\u65b9\u65f6\u6458\u4e0b,\u73af\u5883\u6362\u56de App
     * (\u4e0d\u7559\u7740\u65e7\u754c\u9762)\u3002
     */
    private fun place() {
        val v = tab?.view
        val target = hosts.target()
        val container = target?.container
        if (v == null || container == null) {
            v?.let { (it.parent as? ViewGroup)?.removeView(it) }
            wrapper.baseContext = app
            return
        }
        if (v.parent === container) return
        (v.parent as? ViewGroup)?.removeView(v)
        wrapper.baseContext = target.activity
        container.addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun refusal(url: String): String? {
        WebUrlPolicy.checkNavigable(url) ?: return null
        return if (WebUrlPolicy.external(url) != null) tr(R.string.browser_external_link) else tr(R.string.browser_bad_scheme)
    }

    private fun createTab(): WebTab = WebTab(wrapper, "browser${++tabCount}", OWNER).also { t ->
        t.view.settings.apply {
            builtInZoomControls = true
            displayZoomControls = false
        }
        // \u7528\u6237\u4eb2\u624b\u770b\u3001\u4eb2\u624b\u70b9:\u7535\u8111\u7248\u4e5f\u4e0d\u5b9a\u6b7b\u7f29\u653e,\u80fd\u53cc\u6307\u653e\u5927
        t.devtools.setHandOperated(t)
        t.devtools.setModePolicy(t) { host ->
            BrowserIdentity.mobile(loginForOrbit = loginFor[t] != null, agentMobile = t.devtools.agentWantsMobile(host), userDesktop = modes.isDesktop(host))
        }
        t.view.setFindListener { active, matches, _ ->
            if (t === tab) {
                // activeMatchOrdinal \u4ece 0 \u6570;\u754c\u9762\u663e\u793a\u4ece 1 \u6570,0 \u5904\u65f6\u663e\u793a 0
                _find.value = _find.value.copy(
                    matches = matches.coerceAtLeast(0),
                    index = findMatchIndex(active, matches),
                )
            }
        }
        t.listener = listener
    }

    private fun refresh() {
        val t = tab ?: return
        val v = t.view
        val url = v.url?.takeIf { it.isNotEmpty() && it != "about:blank" } ?: _page.value?.url ?: return
        _page.value = BrowserPage(
            url, v.title.orEmpty().takeIf { it != url }.orEmpty(), t.progress, t.loading, v.canGoBack(), v.canGoForward(),
            desktop = !t.devtools.isMobile(t), loginFor = loginFor[t],
        )
    }

    private val listener = object : WebTab.Listener {
        override fun onPageChanged(tab: WebTab) {
            publishTabs()
            val url = tab.view.url
            if (url != null && url.startsWith("http")) tab.view.title?.let { recent.retitle(url, it) }
            if (tab === this@UserBrowser.tab) refresh()
        }

        override fun onPageFinished(tab: WebTab) {
            publishTabs()
            val url = tab.view.url ?: return
            if (!url.startsWith("http")) return
            recent.add(url, tab.view.title?.takeIf { it != url })
            bookmarks.retitle(url, tab.view.title.orEmpty())
            WebTab.cookieManager().flush()
            readName(tab, url)
            scheduleProbe(tab, 0)
            if (tab === this@UserBrowser.tab) refresh()
        }

        override fun onIcon(tab: WebTab, icon: Bitmap) {
            val host = tab.view.url?.takeIf { it.startsWith("http") }?.let(WebUrlPolicy::host) ?: return
            if (icon.width < MIN_ICON_PX || icon.height < MIN_ICON_PX) return
            val side = minOf(maxOf(icon.width, icon.height), MAX_ICON_PX)
            val scaled = runCatching { Bitmap.createScaledBitmap(icon, side, side, true) }.getOrNull() ?: return
            scope.launch {
                val targets = looks.iconTargets(host)
                val saved = withContext(Dispatchers.IO) {
                    targets.filter { h ->
                        runCatching {
                            val f = looks.iconFile(h)
                            f.parentFile?.mkdirs()
                            f.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        }.getOrDefault(false)
                    }
                }
                saved.forEach(looks::iconSaved)
            }
        }

        /** \u7528\u6237\u81ea\u5df1\u770b\u7684\u8fd9\u4e2a\u6807\u7b7e\u8981\u9009\u6587\u4ef6:\u4ea4\u7ed9\u754c\u9762\u5f39\u7cfb\u7edf\u9009\u62e9\u5668\u3002 */
        override fun onFileChooser(tab: WebTab, callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
            if (tab !== this@UserBrowser.tab) return false
            val previous = _filePick.value
            _filePick.value = FilePickRequest(tab, callback, params)
            previous?.callback?.onReceiveValue(null)
            return true
        }

        /** \u7528\u6237\u81ea\u5df1\u770b\u7684\u8fd9\u4e2a\u6807\u7b7e\u8981\u6444\u50cf\u5934\u3001\u9ea6\u514b\u98ce\u7b49:\u4ea4\u7ed9\u754c\u9762\u95ee\u7528\u6237\u3002 */
        override fun onPermissionRequest(tab: WebTab, request: PermissionRequest): Boolean {
            if (tab !== this@UserBrowser.tab) return false
            // \u53ea\u63a5\u6444\u50cf\u5934\u548c\u9ea6\u514b\u98ce;MIDI\u3001\u53d7\u4fdd\u62a4\u5a92\u4f53\u8fd9\u4e9b\u7167\u65e7\u62d2\u7edd
            if (request.resources.none { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }) return false
            mediaPermissions.replace(request.origin.toString(), request)?.value?.deny()
            return true
        }

        override fun onPermissionRequestCanceled(tab: WebTab, request: PermissionRequest) {
            pagePermission.value?.takeIf { it.value === request }?.let { mediaPermissions.take(it.id) }
        }

        /** \u7528\u6237\u81ea\u5df1\u770b\u7684\u8fd9\u4e2a\u6807\u7b7e\u8981\u5b9a\u4f4d:\u4ea4\u7ed9\u754c\u9762\u95ee\u7528\u6237\u3002 */
        override fun onGeolocationRequest(tab: WebTab, origin: String?, callback: GeolocationPermissions.Callback): Boolean {
            if (tab !== this@UserBrowser.tab || origin.isNullOrBlank()) return false
            geoPermission.value?.let { answerGeolocation(it.id, false) }
            locationPermissions.replace(origin, callback)
            return true
        }

        override fun onGeolocationPermissionsHidePrompt(tab: WebTab) {
            if (tab === this@UserBrowser.tab) geoPermission.value?.let { locationPermissions.take(it.id) }
        }

        override fun onDialog(tab: WebTab) {
            if (tab === this@UserBrowser.tab) _dialog.value = tab.dialogs.current
        }

        override fun onFullscreen(tab: WebTab, view: View, callback: WebChromeClient.CustomViewCallback): Boolean {
            if (tab !== this@UserBrowser.tab) return false
            clearFullscreen()
            _fullscreen.value = FullscreenVideo(view, callback)
            return true
        }

        override fun onExitFullscreen(tab: WebTab) {
            if (tab === this@UserBrowser.tab) clearFullscreen()
        }

        override fun onExternalLink(tab: WebTab, link: ExternalLink) {
            if (tab === this@UserBrowser.tab) _notice.value = tr(R.string.browser_blocked_app_link)
        }

        override fun onDownload(tab: WebTab, url: String, userAgent: String, contentDisposition: String?, mime: String?) {
            scope.launch {
                val name = withContext(Dispatchers.IO) { downloads.enqueue(url, userAgent, contentDisposition, mime) }
                _notice.value = if (name != null) tr(R.string.browser_download_started, name) else tr(R.string.browser_download_failed_start)
            }
        }

        override fun onCrashed(tab: WebTab) {
            // \u5728\u56de\u8c03\u4e4b\u5916\u9500\u6bc1
            main.post {
                if (opener != null && tab === this@UserBrowser.tab) closePopup() else closeTab(tab.id)
                _notice.value = tr(R.string.browser_crashed)
            }
        }

        /**
         * \u9875\u9762\u8981\u5f00\u65b0\u7a97\u53e3(target=_blank\u3001window.open):\u53ea\u8ba4\u7528\u6237\u70b9\u51fa\u6765\u7684,\u53ea\u5f00\u4e00\u5c42\u3002\u65b0\u7a97\u53e3\u76d6\u5728\u5f53\u524d\u9875\u4e0a\u663e\u793a,
         * \u5f53\u524d\u9875\u7559\u7740([opener]):\u300c\u7528\u7b2c\u4e09\u65b9\u8d26\u53f7\u767b\u5f55\u300d\u8fd9\u7c7b\u5f39\u7a97\u767b\u5f55\u5b8c\u8981\u628a\u7ed3\u679c\u4ea4\u56de\u6253\u5f00\u5b83\u7684\u9875\u9762,\u9875\u9762\u6ca1\u4e86\u5c31\u505c\u5728\u767d\u5c4f\u3002
         * \u5f39\u7a97\u5173\u6389\u81ea\u5df1,\u6216\u5728\u5f39\u7a97\u91cc\u9000\u65e0\u53ef\u9000\u65f6,\u56de\u5230\u6253\u5f00\u5b83\u7684\u90a3\u4e00\u9875\u3002
         */
        override fun onCreateWindow(tab: WebTab, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (!isUserGesture || tab !== this@UserBrowser.tab || opener != null) return false
            if (tab !in openTabs) return false
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            stopFind()
            val popup = createTab()
            transport.webView = popup.view
            resultMsg.sendToTarget()
            (tab.view.parent as? ViewGroup)?.removeView(tab.view)
            opener = tab
            loginFor[popup] = null
            this@UserBrowser.tab = popup
            place()
            // \u501f\u7ed9\u4efb\u52a1\u7684\u662f\u770b\u5f97\u89c1\u7684\u90a3\u4e00\u4e2a:\u8ddf\u7740\u6362\u6210\u5f39\u51fa\u7684\u7a97\u53e3
            loans.swapped(tab, popup)
            publishTabs()
            return true
        }

        override fun onCloseWindow(tab: WebTab) {
            if (tab === this@UserBrowser.tab) closePopup()
        }
    }

    /** \u5173\u6389\u5f39\u51fa\u7684\u7a97\u53e3,\u56de\u5230\u6253\u5f00\u5b83\u7684\u90a3\u4e00\u9875;\u6ca1\u6709\u5f39\u7a97\u65f6\u8fd4\u56de false\u3002 */
    private fun closePopup(): Boolean {
        val o = opener ?: return false
        denyPendingPermissions()
        opener = null
        stopFind()
        clearFullscreen()
        tab?.let { popup ->
            loginFor.remove(popup)
            probes.remove(popup)?.let(main::removeCallbacks)
            loans.swapped(popup, o)
            popup.destroy()
        }
        tab = o
        showActive()
        publishTabs()
        return true
    }

    /**
     * \u9875\u9762\u811a\u672c\u591a\u5728\u52a0\u8f7d\u5b8c\u540e\u624d\u753b\u51fa\u8d26\u53f7\u533a:\u505c\u4e00\u4f1a\u513f\u518d\u770b\u767b\u5f55\u72b6\u6001;\u8fd8\u5728\u52a0\u8f7d\u6216\u5730\u5740\u53d8\u4e86\u5c31\u518d\u7b49,\u81f3\u591a\u51e0\u6b21\u3002
     * \u767b\u8bb0\u8868\u91cc\u6709\u7684\u7f51\u7ad9\u6309\u770b\u5230\u7684\u8bb0\u4e0a\u6216\u53bb\u6389;\u6ca1\u6709\u7684\u53ea\u5728\u770b\u51fa\u5df2\u767b\u5f55\u65f6\u8bb0\u4e0a(\u7528\u6237\u5728\u8fd9\u91cc\u767b\u5f55\u4e86\u65b0\u7f51\u7ad9)\u3002
     */
    private fun scheduleProbe(t: WebTab, attempt: Int) {
        probes.remove(t)?.let(main::removeCallbacks)
        val urlThen = t.view.url
        val run = Runnable {
            probes.remove(t)
            if (t.destroyed || (t !in openTabs && t !== tab)) return@Runnable
            if (t.loading || t.view.url != urlThen) {
                if (attempt < PROBE_RETRIES) scheduleProbe(t, attempt + 1)
                return@Runnable
            }
            LoginProbe.probe(t) { host, state ->
                val known = sites.list().any { it.host == host }
                val login = loginFor[t]
                val wasIn = login != null && BrowserFavorites.loggedIn(sites.list(), login)
                when {
                    known -> sites.loginObserved(host, state)
                    state == LoginState.SignedIn -> sites.markLoggedIn(host)
                    else -> Unit
                }
                // \u300c\u7ed9 Orbit \u767b\u5f55\u300d\u65f6\u81ea\u5df1\u770b\u51fa\u767b\u5f55\u597d\u4e86:\u544a\u8bc9\u7528\u6237\u4e00\u58f0(\u6a2a\u5e45\u968f\u767b\u5f55\u72b6\u6001\u6536\u8d77)
                if (login != null && !wasIn && state == LoginState.SignedIn && BrowserFavorites.siteKey(host) == BrowserFavorites.siteKey(login)) {
                    _notice.value = LOGGED_IN_NOTICE
                }
                Log.i(TAG, "browser login probe $host: $state (known=$known)")
            }
        }
        probes[t] = run
        main.postDelayed(run, PROBE_DELAY_MS)
    }

    /** \u9875\u9762\u52a0\u8f7d\u5b8c\u540e\u8bfb\u7f51\u7ad9\u540d(\u9875\u9762\u58f0\u660e\u7684\u7f51\u7ad9\u540d\u6216\u6807\u9898),\u8bb0\u8fdb [looks]\u3002 */
    private fun readName(t: WebTab, url: String) {
        val host = WebUrlPolicy.host(url) ?: return
        if (AddressInput.searchQuery(url, searchEngine.choices.value.all) != null) return
        t.view.evaluateJavascript(SiteNames.SCRIPT) { raw ->
            if (t.destroyed) return@evaluateJavascript
            val (declared, title) = SiteNames.parse(raw) ?: return@evaluateJavascript
            val (name, rank) = SiteNames.pick(declared, title, SiteNames.isHomePage(url)) ?: return@evaluateJavascript
            looks.named(host, name, rank)
        }
    }

    companion object {
        private const val TAG = "OrbitUserBrowser"
        /** \u8fd9\u4e2a\u6807\u7b7e\u4e0d\u5c5e\u4e8e\u4efb\u4f55\u4efb\u52a1\u3002 */
        const val OWNER = "user-browser"
        private const val PROBE_DELAY_MS = 1_500L
        private const val PROBE_RETRIES = 3
        private const val CONFIRM_WAIT_MS = 2_500L
        /** \u6536\u4e0b\u7684\u7f51\u7ad9\u56fe\u6807\u81f3\u5c11\u8fd9\u4e48\u5927,\u5b58\u7684\u65f6\u5019\u81f3\u591a\u8fd9\u4e48\u5927(\u50cf\u7d20)\u3002 */
        private const val MIN_ICON_PX = 16
        private const val MAX_ICON_PX = 128
        val LOGGED_IN_NOTICE: String get() = tr(R.string.browser_logged_in)
        /** \u9875\u9762\u4e0a\u9009\u4e2d\u7684\u5b57(\u542b\u8f93\u5165\u6846\u91cc\u9009\u4e2d\u7684\u90a3\u6bb5)\u3002 */
        private const val SELECTION_SCRIPT = "(function(){var s=window.getSelection();var t=s?String(s):'';" +
            "var a=document.activeElement;if(!t&&a&&typeof a.selectionStart==='number'&&a.type!=='password')" +
            "t=String(a.value||'').substring(a.selectionStart,a.selectionEnd);return t;})()"

        /** \u8fdb\u7a0b\u91cc\u5df2\u7ecf\u6709\u7684\u90a3\u4e00\u4efd;\u8fd8\u6ca1\u6253\u5f00\u8fc7\u6d4f\u89c8\u5668\u9875\u4e3a null(\u4e0d\u4e3a\u5b83\u5efa\u4e00\u4efd)\u3002 */
        fun existing(): UserBrowser? = instance

        @Volatile private var instance: UserBrowser? = null

        fun of(context: Context): UserBrowser =
            instance ?: synchronized(this) { instance ?: UserBrowser(context.applicationContext).also { instance = it } }
    }
}
