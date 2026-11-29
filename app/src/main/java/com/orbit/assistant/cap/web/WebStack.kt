package com.orbit.assistant.cap.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.content.Context
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import android.os.SystemClock
import android.util.Log
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.run.ResourceScope
import com.orbit.assistant.takeover.HandoverActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import com.orbit.assistant.core.net.NetProxy
import java.io.File
import com.orbit.assistant.core.workspace.SandboxTree

/**
 * \u4e00\u4e2a\u4efb\u52a1\u7684\u5185\u7f6e\u6d4f\u89c8\u5668:\u81ea\u5df1\u7684\u4e00\u5757\u540e\u53f0\u7f51\u9875\u663e\u793a\u3001\u4e00\u6c60\u6807\u7b7e\u3001\u7f51\u9875\u7aef\u53e3\u4e0e\u9694\u79bb\u811a\u672c\u5f15\u64ce\u3002
 * \u6bcf\u4e2a\u4efb\u52a1\u4e00\u5957(\u5e76\u884c\u65f6\u5404\u81ea\u7684\u5f53\u524d\u6807\u7b7e\u90fd\u6302\u5728\u81ea\u5df1\u7684\u663e\u793a\u4e0a\u7167\u5e38\u6e32\u67d3)\u3002\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u5efa\u548c\u5173\u3002
 */
class WebStack private constructor(
    private val context: Context,
    val taskId: String,
    val host: WebHost,
    val pool: WebTabPool,
    workspace: Workspace?,
    /** \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u4e00\u9875\u65f6\u4ea4\u7ed9\u5b83;\u4e3a null \u65f6\u4e0d\u80fd\u7559\u9875(web_keep_open \u62a5\u4e0d\u53ef\u7528)\u3002 */
    private val keeper: PageKeeper?,
) {
    /**
     * \u672c\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a:[dir] \u662f\u5bbf\u4e3b\u76ee\u5f55(work/<\u5bf9\u8bdd>,\u4e0d\u5b58\u5728\u5c31\u5efa,\u4e0d\u8981\u6c42\u6c99\u7bb1\u5df2\u5b89\u88c5);
     * \u4e0b\u8f7d\u5199\u8fdb\u53bb\u3001\u4e0a\u4f20\u4ece\u91cc\u9762\u8bfb,\u90fd\u7ecf [gate](\u6253\u5f00\u4e00\u6b21\u3001\u6309\u53e5\u67c4\u6838\u5b9e)\u3002
     */
    class Workspace(val dir: File, val gate: WorkspaceFileGate, val tree: SandboxTree)

    // \u4e0b\u8f7d\u5728\u540e\u53f0\u8fdb\u884c;\u4efb\u52a1\u7ed3\u675f\u4e00\u5e76\u53d6\u6d88,\u6ca1\u4e0b\u5b8c\u7684\u6807 cancelled \u5e76\u5220\u6389\u534a\u622a\u6587\u4ef6
    private val transfers = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** \u4e0b\u8f7d\u4e0e\u4e0a\u4f20;\u6ca1\u6709\u5de5\u4f5c\u533a\u65f6\u4e3a\u7a7a(\u4e24\u8005\u90fd\u62a5\u4e0d\u53ef\u7528)\u3002 */
    val files: WebFiles? = workspace?.let { w ->
        val downloads = WebDownloads(w.dir, w.gate, w.tree, NetProxy.shared.client(), cookies = { url -> WebTab.cookieManager().getCookie(url) }, scope = transfers)
        WebFiles(context, w.dir, downloads, w.gate, transfers)
    }

    val screen: WebScreen = WebScreen(pool, taskId, host, SystemClock::uptimeMillis, files, keptNow = keeper?.let { k -> { k.page.value } })

    /** \u7559\u4e0b\u7684\u90a3\u4e00\u9875\u8bb0\u5728\u8c01\u540d\u4e0b(\u5bf9\u8bdd\u3001\u8fd0\u884c\u8bb0\u5f55\u3001\u539f\u8bdd);\u4efb\u52a1\u7ed3\u675f\u65f6\u53d6\u3002\u6ca1\u7ed9\u65f6\u4e0d\u7559\u9875\u3002 */
    @Volatile var keepOrigin: (() -> KeptOrigin)? = null

    init {
        files?.let { f -> pool.downloadHandler = { tab, url, ua, cd, mime -> onDownload(f, tab, url, ua, cd, mime) } }
    }

    // \u9875\u9762\u89e6\u53d1\u7684\u4e0b\u8f7d:http(s) \u76f4\u63a5\u53d6,blob: \u8ba9\u9875\u9762\u811a\u672c\u8bfb\u51fa\u6765,data: \u76f4\u63a5\u89e3;\u522b\u7684(\u5982 intent:)\u4e0d\u7406\u3002\u6587\u4ef6\u53ea\u4fdd\u5b58,\u4e0d\u6253\u5f00\u3002
    // \u4e09\u79cd\u90fd\u5148\u95ee\u9875\u9762\u94fe\u63a5\u4e0a\u7ed9\u7684\u540d\u5b57(<a download>):\u4e0b\u8f7d\u76d1\u542c\u53ea\u5e26\u54cd\u5e94\u5934\u91cc\u7684\u540d\u5b57,blob:/data: \u8fde\u54cd\u5e94\u5934\u90fd\u6ca1\u6709
    private fun onDownload(f: WebFiles, tab: WebTab, url: String, ua: String, cd: String?, mime: String?) {
        val d = f.downloads
        val pageName: suspend () -> String? = { screen.downloadName(tab, url) }
        when {
            url.startsWith("http://", true) || url.startsWith("https://", true) -> {
                val referer = tab.view.url
                // \u81ea\u5df1\u56e0 TLS \u8fde\u4e0d\u4e0a\u65f6\u6539\u7531\u9875\u9762\u7528\u6d4f\u89c8\u5668\u7684\u7f51\u7edc\u6808\u53bb\u53d6:\u53ea\u7ed9\u548c\u5f53\u524d\u9875\u9762\u540c\u6e90\u7684\u5730\u5740
                val viaPage: (suspend (Long) -> Pair<ByteArray, String?>?)? = if (!sameOrigin(url, referer)) null else { max ->
                    (screen.readBlob(tab, url, max) as? PageScript.Blob.Ok)?.let { it.bytes to it.mime }
                }
                d.withPageName(pageName) { name -> d.start(url, ua, cd, mime, referer, name, viaPage) }
            }
            url.startsWith("blob:", true) -> d.withPageName(pageName) { name ->
                d.startFrom(url, cd, mime, name) { max ->
                    when (val b = screen.readBlob(tab, url, max)) {
                        is PageScript.Blob.Ok -> b.bytes to b.mime
                        is PageScript.Blob.Failed -> throw WebDownloads.BlobRefused(b.error)
                    }
                }
            }
            url.startsWith("data:", true) -> d.withPageName(pageName) { name -> d.dataUrl(url, cd, name) }
            else -> Log.i(TAG, "download with an unsupported address ignored")
        }
    }

    /** \u4e24\u4e2a\u7f51\u5740\u540c\u6e90(\u534f\u8bae\u3001\u4e3b\u673a\u3001\u7aef\u53e3\u90fd\u4e00\u6837);\u6709\u4e00\u4e2a\u6ca1\u6709\u4e3a false\u3002 */
    private fun sameOrigin(a: String, b: String?): Boolean {
        fun origin(u: String?) = u?.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}:${it.port}" }
        val x = origin(a) ?: return false
        return x == origin(b)
    }

    /** \u6b63\u4ea4\u7ed9\u7528\u6237\u7684\u6807\u7b7e(\u63a5\u7ba1\u4e2d);\u6ca1\u6709\u4e3a null\u3002 */
    @Volatile private var handedTab: WebTab? = null

    /** \u9875\u9762\u6b64\u523b\u5728\u7528\u6237\u624b\u4e0a(\u63a5\u7ba1\u4e2d)\u3002 */
    val handedOver: Boolean get() = handedTab != null

    /** \u8fd9\u4e2a\u4efb\u52a1\u6709\u6ca1\u6709\u5f53\u524d\u6807\u7b7e(\u5f53\u524d\u6807\u7b7e\u6302\u5728\u7f51\u9875\u663e\u793a\u4e0a,\u770b\u5f97\u89c1);\u53ea\u5728\u540e\u53f0\u4e34\u65f6\u6807\u7b7e\u91cc\u8bfb\u8fc7\u7f51\u9875\u65f6\u6ca1\u6709\u3002 */
    val hasVisibleTab: Boolean get() = pool.current(taskId) != null

    /** \u5f53\u524d\u6807\u7b7e\u662f\u501f\u6765\u7684\u3001\u7528\u6237\u770b\u7740\u7684\u90a3\u4e00\u9875(\u89c1 [borrow]):\u5b83\u4e0d\u5728\u7f51\u9875\u663e\u793a\u4e0a,\u753b\u4e2d\u753b\u4e0d\u653e\u753b\u9762\u3002 */
    val onBorrowedTab: Boolean get() = pool.current(taskId)?.let { pool.isExternal(it.id) } == true

    // ---------- \u501f\u6765\u7684\u6807\u7b7e ----------

    /**
     * \u501f\u6765\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u770b\u7740\u7684\u6807\u7b7e [tab],\u5f53\u6210\u8fd9\u4e2a\u4efb\u52a1\u7684\u5f53\u524d\u6807\u7b7e(\u89c1 [WebTabPool.attachExternal]);\u751f\u6b7b\u4ecd\u5f52\u539f\u6765\u7684\u4e3b\u4eba\u3002
     * \u501f\u4e0d\u8fdb\u6765(\u5df2\u5173\u3001\u5d29\u4e86)\u8fd4\u56de false\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun borrow(tab: WebTab): Boolean = pool.attachExternal(taskId, tab).also { if (it) Log.i(TAG, "task $taskId borrowed tab ${tab.id}") }

    /** \u8fd8\u56de\u501f\u6765\u7684\u6807\u7b7e [tab](\u4efb\u52a1\u7ed3\u675f\u3001\u7528\u6237\u90a3\u8fb9\u4e0d\u518d\u7ed9\u4e86);\u4e0d\u662f\u501f\u6765\u7684\u4e0d\u52a8\u3002\u4e3b\u7ebf\u7a0b\u3002 */
    fun giveBack(tab: WebTab) {
        if (pool.detachExternal(tab.id)) Log.i(TAG, "task $taskId returned tab ${tab.id}")
    }

    /**
     * \u501f\u6765\u7684\u6807\u7b7e\u6362\u6210\u4e86 [next](\u7528\u6237\u7684\u9875\u9762\u5f00\u4e86\u6216\u5173\u4e86\u5f39\u51fa\u7684\u7a97\u53e3,\u770b\u5f97\u89c1\u7684\u6210\u4e86\u53e6\u4e00\u4e2a):\u539f\u6765\u90a3\u4e2a\u8fd8\u56de\u53bb,\u65b0\u7684\u501f\u8fdb\u6765;
     * \u539f\u6765\u90a3\u4e2a\u662f\u5f53\u524d\u6807\u7b7e\u65f6\u65b0\u7684\u4e5f\u662f\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun swapBorrowed(prev: WebTab, next: WebTab) {
        val wasCurrent = pool.current(taskId) === prev
        giveBack(prev)
        if (wasCurrent || pool.current(taskId) == null) borrow(next)
    }

    /**
     * \u7528\u6237\u5173\u6389\u4e86\u501f\u51fa\u9875\u9762\u6240\u5728\u7684\u6d4f\u89c8\u5668\u9875,\u6807\u7b7e\u4ea4\u7ed9\u8fd9\u4e2a\u4efb\u52a1([adopt]):\u8fd8\u56de\u501f\u7684\u90a3\u4e00\u4efd,\u5728\u6c60\u91cc\u6536\u4e0b\u540c\u4e00\u4e2a WebView \u5f53\u666e\u901a\u6807\u7b7e,
     * \u6302\u5230\u7f51\u9875\u663e\u793a\u4e0a\u7167\u5e38\u8fd0\u884c,\u9875\u9762\u72b6\u6001(\u6eda\u52a8\u3001\u8868\u5355\u3001\u5355\u9875\u5e94\u7528\u7684\u72b6\u6001)\u4e0d\u4e22;\u4efb\u52a1\u7ed3\u675f\u65f6\u968f\u522b\u7684\u6807\u7b7e\u4e00\u8d77\u5173\u3002\u6536\u4e0d\u4e0b(\u5df2\u5173\u3001\u5d29\u4e86)\u8fd4\u56de false,
     * \u8c03\u7528\u65b9\u81ea\u5df1\u9500\u6bc1\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun adopt(tab: WebTab): Boolean {
        val wasCurrent = pool.current(taskId) === tab
        giveBack(tab)
        return pool.adopt(taskId, tab, current = wasCurrent).also { if (it) Log.i(TAG, "task $taskId adopted tab ${tab.id}") }
    }

    /**
     * \u63a5\u7ba1:\u628a\u5f53\u524d\u6807\u7b7e\u9501\u4f4f,\u62ff\u5230\u4e3b\u5c4f\u7684\u63a5\u7ba1\u754c\u9762\u91cc\u3002\u6ca1\u6709\u5f53\u524d\u6807\u7b7e\u3001\u6216\u754c\u9762\u6253\u4e0d\u5f00\u65f6\u8fd4\u56de false\u3002
     * [actions] \u628a\u754c\u9762\u4e0a\u7684\u6309\u94ae\u4ea4\u7ed9\u4efb\u52a1(\u5904\u7406\u597d\u4e86\u3001\u6211\u81ea\u5df1\u505a\u5b8c\u4e86\u3001\u53d6\u6d88\u3001\u5148\u653e\u7740);[currentKey] \u662f\u4efb\u52a1\u6b64\u523b\u7684\u7b49\u5f85\u7f16\u53f7\u3002
     */
    fun showForTakeover(reason: String, message: String?, waitKey: Int, actions: (WebHandover.Action) -> Unit, currentKey: () -> Int?): Boolean {
        val tab = pool.current(taskId) ?: return false
        pool.lock(tab.id)
        // \u501f\u6765\u7684\u6807\u7b7e\u672c\u6765\u5c31\u5728\u7528\u6237\u773c\u524d(\u6d4f\u89c8\u5668\u9875):\u4e0d\u632a,\u9501\u4f4f\u7b49\u7528\u6237\u5728\u90a3\u91cc\u5904\u7406\u597d\u4e86\u4ea4\u56de
        val shown = if (pool.isExternal(tab.id)) !tab.destroyed
            else WebHandover.show(context, tab, host, reason, message, waitKey, taskId, actions, currentKey)
        if (shown) handedTab = tab else pool.unlock(tab.id)
        // \u4eba\u673a\u9a8c\u8bc1\u6216\u8bbf\u95ee\u62e6\u622a\u771f\u628a\u4efb\u52a1\u62e6\u4f4f\u4e86(\u8981\u4ea4\u7ed9\u7528\u6237):\u628a\u4efb\u52a1\u6240\u5728\u7684\u7f51\u7ad9\u8bb0\u4e3a\u78b0\u5230\u8fc7\u62e6\u622a
        if (shown && reason in SiteRegistry.CHALLENGE_KINDS) {
            tab.view.url?.takeIf { it.startsWith("http") }?.let(WebUrlPolicy::host)?.let { WebSites.registry(context).challenged(it, reason) }
        }
        return shown
    }

    /** \u4ea4\u56de:\u7ed3\u675f\u63a5\u7ba1\u754c\u9762\u3001\u6807\u7b7e\u653e\u56de\u540e\u53f0\u5e76\u89e3\u9501;[loggedIn] \u65f6\u9875\u9762\u770b\u5f97\u51fa\u5df2\u767b\u5f55\u5c31\u628a\u7f51\u7ad9\u8bb0\u4e3a\u5df2\u767b\u5f55\u3002\u4e0d\u5728\u63a5\u7ba1\u4e2d\u4e3a null\u3002 */
    fun returnFromTakeover(loggedIn: Boolean): HandoverActivity? {
        val tab = handedTab ?: return null
        handedTab = null
        if (pool.isExternal(tab.id)) {
            pool.unlock(tab.id)
            if (loggedIn && !tab.destroyed) LoginProbe.probe(tab) { host, state -> if (state == LoginState.SignedIn) WebSites.registry(context).markLoggedIn(host) }
            return HandoverActivity(borrowedTouches?.invoke(tab) ?: 0, tab.view.title?.takeIf { it.isNotBlank() })
        }
        val r = WebHandover.end(loggedIn, WebSites.registry(context), tab)
        pool.unlock(tab.id)
        return r
    }

    /** \u501f\u6765\u7684\u6807\u7b7e\u4e0a\u7528\u6237\u6478\u4e86\u51e0\u4e0b(\u63a5\u7ba1\u4ea4\u56de\u65f6\u8bb0\u8fdb\u7ed3\u679c);\u7531\u501f\u51fa\u7684\u4e00\u65b9\u7ed9\u3002 */
    @Volatile var borrowedTouches: ((WebTab) -> Int)? = null

    /**
     * \u4efb\u52a1\u7ed3\u675f:\u8fd8\u5728\u63a5\u7ba1\u5c31\u5148\u6536\u56de,\u518d\u5173\u6389\u8fd9\u4e2a\u4efb\u52a1\u7684\u6807\u7b7e\u548c\u663e\u793a\u3002\u6a21\u578b\u7528 web_keep_open \u6807\u8fc7\u4e00\u9875\u65f6,\u90a3\u4e00\u9875\u8fde\u540c\u8fd9\u5757\u663e\u793a\u4ea4\u7ed9 [keeper]
     * \u7559\u5728\u540e\u53f0\u63a5\u7740\u8fd0\u884c(\u663e\u793a\u5c31\u4e0d\u5173\u4e86);\u4ea4\u4e0d\u51fa(\u90a3\u4e00\u9875\u5df2\u5173\u3001\u5d29\u4e86)\u65f6\u7167\u5e38\u5168\u5173\u3002
     */
    fun close() {
        runCatching { returnFromTakeover(loggedIn = false) }.onFailure { Log.w(TAG, "takeover not returned cleanly", it) }
        // \u5148\u4ece\u6c60\u91cc\u62ff\u51fa\u8981\u7559\u7684\u90a3\u4e00\u9875,\u522b\u7684\u6807\u7b7e\u5173\u6389\u65f6\u5c31\u4e0d\u4f1a\u628a\u522b\u7684\u9875\u6302\u5230\u663e\u793a\u4e0a\u9876\u6389\u5b83
        val kept = runCatching { pool.closeKeeping(taskId, screen.keepMark?.tabId) }.onFailure { Log.w(TAG, "kept page not released", it) }.getOrNull()
        runCatching { pool.close() }
        val handed = kept != null && runCatching { handOff(kept) }.onFailure { Log.w(TAG, "kept page not handed off", it) }.getOrDefault(false)
        if (kept != null && !handed) runCatching { kept.destroy() }
        if (!handed) runCatching { host.close() }
        runCatching { files?.close() }
        transfers.cancel()
    }

    /** \u628a\u7559\u4e0b\u7684\u90a3\u4e00\u9875\u4ea4\u7ed9 [keeper];\u6536\u4e0b\u4e86\u8fd4\u56de true\u3002 */
    private fun handOff(tab: WebTab): Boolean {
        val k = keeper ?: return false
        val origin = keepOrigin?.invoke() ?: return false
        return k.keep(tab, host, origin) != null
    }

    companion object {
        private const val TAG = "OrbitWebStack"

        /** \u5e76\u884c\u5b50\u4efb\u52a1\u5404\u7528\u4e00\u5957\u540e\u53f0\u6d4f\u89c8\u5668\uff0c\u7b2c\u4e00\u6b21\u5bfc\u822a\u6216\u8bfb\u7f51\u5740\u65f6\u624d\u5efa\uff0c\u5b50\u4efb\u52a1\u7ed3\u675f\u5373\u5173\u3002 */
        internal fun childPort(
            context: Context, childId: String, widthPx: Int, heightPx: Int, densityDpi: Int,
            resources: ResourceScope, assetLoaders: List<WebViewAssetLoader> = emptyList(),
        ): LazyWebPort = LazyWebPort {
            resources.acquire(Dispatchers.Main, WebStack::close) {
                create(context, childId, widthPx, heightPx, densityDpi, assetLoaders, keeper = null)
            }.screen
        }

        /** \u5efa\u4e00\u5957;\u7cfb\u7edf WebView \u4e0d\u53ef\u7528\u7b49\u539f\u56e0\u5efa\u4e0d\u8d77\u6765\u65f6\u629b\u51fa,\u8c03\u7528\u65b9\u5c31\u53ea\u7ed9\u624b\u673a\u754c\u9762\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
        fun create(
            context: Context, taskId: String, widthPx: Int, heightPx: Int, densityDpi: Int,
            assetLoaders: List<WebViewAssetLoader> = emptyList(),
            workspace: Workspace? = null,
            keeper: PageKeeper? = WebOwner.of(context).pageKeeper,
        ): WebStack {
            val host = WebHost(context, widthPx, heightPx, densityDpi)
            return try {
                val pool = WebTabPool(context, host, assetLoaders = assetLoaders, registry = WebSites.registry(context))
                WebStack(context.applicationContext, taskId, host, pool, workspace, keeper)
            } catch (e: Exception) {
                host.close()
                throw e
            }
        }
    }
}
