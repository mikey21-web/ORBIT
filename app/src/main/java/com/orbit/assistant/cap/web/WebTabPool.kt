package com.orbit.assistant.cap.web

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Log
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewDatabase
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.cap.web.TabInfo
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.Closeable
import com.orbit.assistant.core.cap.web.ExternalLink as Link
import com.orbit.assistant.cap.web.cdp.WebDevtools

/** \u6807\u7b7e\u6c60\u91cc\u53d1\u751f\u7684\u4e8b:\u65b0\u5f00\u3001\u5173\u6389(\u539f\u56e0)\u3001\u5d29\u6e83\u3001\u62e6\u4e0b\u7684\u8df3 App \u94fe\u63a5\u3001\u5185\u5b58\u56de\u6536\u540e\u5207\u56de\u65f6\u91cd\u65b0\u52a0\u8f7d\u3002 */
sealed interface PoolEvent {
    data class NewTab(val tabId: String, val taskId: String, val fromPopup: Boolean) : PoolEvent
    /**
     * [reason]:closed \u4e3b\u52a8\u5173\u3001limit \u8d85\u51fa\u4e0a\u9650\u5173\u6389\u6700\u4e45\u6ca1\u7528\u7684\u3001task_end \u4efb\u52a1\u7ed3\u675f\u3001popup_other_site \u5f39\u51fa\u7a97\u53e3\u8981\u53bb\u522b\u7684\u7f51\u7ad9;
     * \u501f\u6765\u7684\u6807\u7b7e([WebTabPool.attachExternal])\u8fd8\u56de\u53bb\u65f6\u662f returned,\u4efb\u52a1\u7ed3\u675f\u65f6\u7559\u5728\u540e\u53f0([WebTabPool.release])\u662f kept(\u8fd9\u4e24\u79cd\u6807\u7b7e\u672c\u8eab\u6ca1\u5173)\u3002
     */
    data class Closed(val tabId: String, val reason: String) : PoolEvent
    data class Crashed(val tabId: String) : PoolEvent
    data class ExternalLink(val tabId: String, val link: Link) : PoolEvent
    data class Reloaded(val tabId: String) : PoolEvent
}

/**
 * \u7f51\u9875\u6807\u7b7e\u6c60:\u6bcf\u4e2a\u4efb\u52a1\u81f3\u591a [perTask] \u4e2a\u6807\u7b7e;\u6240\u6709\u4efb\u52a1\u5408\u8d77\u6765\u81f3\u591a [budget] \u7684\u4e0a\u9650(\u8de8\u4efb\u52a1\u5171\u7528\u4e00\u4efd);
 * \u8d85\u51fa\u65f6\u5173\u6389\u672c\u4efb\u52a1\u6700\u4e45\u6ca1\u7528\u7684\u90a3\u4e2a,\u672c\u4efb\u52a1\u6ca1\u6709\u53ef\u5173\u7684\u624d\u5173\u522b\u7684\u4efb\u52a1\u91cc\u6700\u4e45\u6ca1\u7528\u7684\u3002
 * \u540c\u4e00\u65f6\u95f4\u53ea\u6709\u6700\u8fd1\u6253\u5f00\u6216\u5207\u5230\u7684\u90a3\u4e2a\u6807\u7b7e\u6302\u5728 [host] \u4e0a\u7ed8\u5236,\u5176\u4f59\u5728\u540e\u53f0\u7167\u5e38\u8fd0\u884c(\u9875\u9762\u770b\u5230\u7684\u662f\u540e\u53f0\u6807\u7b7e)\u3002
 * \u9875\u9762\u5f39\u51fa\u7684\u65b0\u7a97\u53e3\u53ea\u5728\u7528\u6237\u70b9\u4e86(\u6709\u624b\u52bf)\u65f6\u624d\u5728\u6c60\u91cc\u5f00\u65b0\u6807\u7b7e,\u5e76\u4e14\u53ea\u80fd\u662f\u540c\u4e00\u7f51\u7ad9;\u8df3 App \u7684\u94fe\u63a5\u4e0d\u8df3,\u53d1 [PoolEvent.ExternalLink]\u3002
 * \u6e32\u67d3\u8fdb\u7a0b\u5d29\u6e83:\u9500\u6bc1\u8be5\u6807\u7b7e,\u53d1 [PoolEvent.Crashed],\u4e0b\u4e00\u6b21\u6253\u5f00\u7f51\u5740\u5f00\u65b0\u6807\u7b7e\u3002
 * \u7cfb\u7edf\u5185\u5b58\u7d27\u5f20\u65f6\u5173\u6389\u540e\u53f0\u6807\u7b7e\u53ea\u8bb0\u4e0b\u5730\u5740,\u5207\u56de\u65f6\u91cd\u65b0\u52a0\u8f7d;\u9875\u9762\u52a0\u8f7d\u5b8c\u3001\u4efb\u52a1\u7ed3\u675f\u3001App \u8fdb\u5165\u540e\u53f0\u65f6\u628a Cookie \u5199\u76d8,\u767b\u5f55\u4e0d\u4e22\u3002
 * \u501f\u6765\u7684\u6807\u7b7e([attachExternal],\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u770b\u7740\u7684\u90a3\u4e00\u4e2a):\u5f53\u6210\u4efb\u52a1\u7684\u5f53\u524d\u6807\u7b7e\u7528,\u4f46\u4e0d\u5f52\u6c60\u7ba1——\u4e0d\u6302\u5230 [host] \u4e0a(\u5b83\u5728\u7528\u6237\u7684\u754c\u9762\u91cc),
 * \u4e0d\u7b97\u4e0a\u9650\u3001\u4e0d\u88ab\u817e\u4f4d\u7f6e\u6216\u5185\u5b58\u56de\u6536\u5173\u6389,\u6c60\u4e5f\u4e0d\u63a5\u5b83\u4e0a\u9762\u7684\u4e8b(\u4e0b\u8f7d\u3001\u5f39\u7a97\u3001\u767b\u5f55\u63a2\u67e5\u7531\u5b83\u539f\u6765\u7684\u4e3b\u4eba\u7ba1);\u5173\u5b83\u3001\u4efb\u52a1\u7ed3\u675f\u65f6\u53ea\u662f\u8fd8\u56de\u53bb([detachExternal]),\u4e0d\u9500\u6bc1\u3002
 *
 * \u4f1a\u52a8\u5230 WebView \u7684\u65b9\u6cd5([open]\u3001[switchTo]\u3001[close]\u3001[closeAll]\u3001[list]\u3001[onTrimMemory])\u90fd\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528;
 * [current]\u3001[isLive]\u3001[crashedTab] \u4efb\u610f\u7ebf\u7a0b\u53ef\u8c03\u3002
 */
class WebTabPool(
    private val context: Context,
    private val host: WebHost,
    private val perTask: Int = 4,
    /** \u5404\u4efb\u52a1\u5171\u7528\u7684\u6807\u7b7e\u603b\u6570\u4e0a\u9650;\u9ed8\u8ba4\u662f\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u3002 */
    private val budget: TabBudget = WebOwner.of(context).tabBudget,
    private val assetLoaders: List<WebViewAssetLoader> = emptyList(),
    private val registry: SiteRegistry? = null,
    /** \u6c60\u91cc\u6807\u7b7e\u7684 DevTools \u4f1a\u8bdd\u5165\u53e3;\u9ed8\u8ba4\u662f\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u3002 */
    private val devtools: WebDevtools = WebDevtools.of(context),
) : WebTab.Listener, Closeable, TabBudget.Member {
    /**
     * [background]:\u8bfb\u9875\u7528\u7684\u4e34\u65f6\u540e\u53f0\u6807\u7b7e,\u4e0d\u5f53\u5f53\u524d\u6807\u7b7e\u3001\u4e0d\u8fdb\u6807\u7b7e\u5217\u8868\u3001\u4e0d\u7b97\u4e0a\u9650,\u8bfb\u5b8c\u5373\u5173(\u89c1 [openBackground])\u3002
     * [external]:\u501f\u6765\u7684\u6807\u7b7e(\u89c1 [attachExternal]),\u4e0d\u7b97\u4e0a\u9650,\u5173\u7684\u65f6\u5019\u53ea\u8fd8\u56de\u53bb\u3002
     */
    private class Entry(
        val id: String, val taskId: String, var tab: WebTab?, var url: String?, var title: String, var lastUsed: Long,
        val background: Boolean = false, val external: Boolean = false,
    ) {
        /** \u7b97\u8fdb\u6bcf\u4efb\u52a1\u548c\u5168\u5c40\u4e0a\u9650\u3001\u53ef\u4ee5\u88ab\u817e\u4f4d\u7f6e\u5173\u6389\u7684\u666e\u901a\u6807\u7b7e\u3002 */
        val counted: Boolean get() = !background && !external
    }

    private val entries = LinkedHashMap<String, Entry>()
    private val currentByTask = HashMap<String, String>()
    private val crashedByTask = HashMap<String, String>()
    /** \u6b63\u4ea4\u7ed9\u7528\u6237\u5904\u7406(\u63a5\u7ba1\u4e2d)\u7684\u6807\u7b7e:\u4efb\u52a1\u4e0d\u80fd\u64cd\u4f5c\u5b83,\u6c60\u4e5f\u4e0d\u5173\u5b83\u3001\u4e0d\u56de\u6536\u5b83\u3002 */
    private val locked = HashSet<String>()
    private var counter = 0
    private val main = Handler(Looper.getMainLooper())
    /** \u5404\u6807\u7b7e\u7b49\u7740\u8dd1\u7684\u767b\u5f55\u72b6\u6001\u63a2\u67e5(\u4e3b\u7ebf\u7a0b\u52a8)\u3002 */
    private val loginProbes = HashMap<String, Runnable>()

    private val _events = MutableSharedFlow<PoolEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<PoolEvent> = _events.asSharedFlow()

    private val memory = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) = this@WebTabPool.onTrimMemory(level)
        override fun onConfigurationChanged(newConfig: Configuration) {}
        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = this@WebTabPool.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    init {
        context.applicationContext.registerComponentCallbacks(memory)
        budget.join(this)
    }

    /** \u5728\u4efb\u52a1\u91cc\u5f00\u4e00\u4e2a\u65b0\u6807\u7b7e\u5e76\u5207\u8fc7\u53bb;[url] \u4e0d\u4e3a\u7a7a\u65f6\u5f00\u59cb\u52a0\u8f7d(\u4e0d\u7b49\u52a0\u8f7d\u5b8c)\u3002 */
    fun open(taskId: String, url: String?): WebTab {
        checkMain()
        makeRoom(taskId, keep = null)
        val tab = create(taskId)
        url?.let { u ->
            val refused = WebUrlPolicy.checkNavigable(u)
            if (refused == null) tab.view.loadUrl(u) else Log.w(TAG, "refused to open a non-web address: $refused")
        }
        emit(PoolEvent.NewTab(tab.id, taskId, fromPopup = false))
        return tab
    }

    /**
     * \u5f00\u4e00\u4e2a\u4e34\u65f6\u540e\u53f0\u6807\u7b7e\u7ed9\u8bfb\u9875\u7528:\u4e0d\u5207\u8fc7\u53bb\u3001\u4e0d\u6302\u5230\u5bbf\u4e3b\u4e0a(\u6ca1\u4eba\u7ed9\u5b83\u6392\u7248,\u6309 [width]×[height] \u91cf\u4e00\u6b21,\u9875\u9762\u624d\u6709\u89c6\u53e3),
     * \u4e0d\u51fa\u73b0\u5728 [list] \u91cc,\u4e0d\u7b97\u6bcf\u4efb\u52a1\u548c\u5168\u5c40\u7684\u6807\u7b7e\u4e0a\u9650(\u540c\u65f6\u6709\u51e0\u4e2a\u7531\u8c03\u7528\u65b9\u9650\u5b9a),\u4e5f\u4e0d\u4f1a\u88ab\u817e\u4f4d\u7f6e\u6216\u5185\u5b58\u56de\u6536\u5173\u6389\u3002\u7528\u5b8c\u8c03 [close]\u3002
     */
    fun openBackground(taskId: String, width: Int, height: Int): WebTab {
        checkMain()
        val id = synchronized(this) { "t${++counter}" }
        val tab = newTab(id, taskId)
        synchronized(this) { entries[id] = Entry(id, taskId, tab, null, "", budget.tick(), background = true) }
        val w = View.MeasureSpec.makeMeasureSpec(width.coerceAtLeast(1), View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(height.coerceAtLeast(1), View.MeasureSpec.EXACTLY)
        tab.view.measure(w, h)
        tab.view.layout(0, 0, width, height)
        return tab
    }

    @Synchronized
    fun current(taskId: String): WebTab? = currentByTask[taskId]?.let { entries[it]?.tab }

    /**
     * \u628a\u4e00\u4e2a\u4e0d\u5f52\u6c60\u7ba1\u7684\u6807\u7b7e(\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u770b\u7740\u7684\u90a3\u4e00\u4e2a)\u501f\u7ed9\u4efb\u52a1 [taskId],\u5f53\u6210\u5b83\u7684\u5f53\u524d\u6807\u7b7e:\u4e4b\u540e\u7f51\u9875\u5de5\u5177\u8bfb\u5b83\u3001\u5728\u5b83\u4e0a\u9762\u64cd\u4f5c,
     * \u548c\u6c60\u91cc\u7684\u6807\u7b7e\u4e00\u6837\u3002\u4e0d\u6302\u5230 [host] \u4e0a\u3001\u4e0d\u7b97\u4e0a\u9650\u3001\u4e0d\u63a5\u7ba1\u5b83\u7684\u76d1\u542c;\u540c\u4e00\u4e2a\u6807\u7b7e\u5df2\u7ecf\u501f\u8fdb\u6765\u4e86\u5c31\u53ea\u5207\u8fc7\u53bb\u3002
     * \u5df2\u5173\u7684\u3001\u5d29\u4e86\u7684\u3001\u7f16\u53f7\u548c\u6c60\u91cc\u7684\u6807\u7b7e\u649e\u4e86\u7684\u501f\u4e0d\u8fdb\u6765,\u8fd4\u56de false\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun attachExternal(taskId: String, tab: WebTab): Boolean {
        checkMain()
        if (tab.destroyed || tab.crashed) return false
        val entry = synchronized(this) {
            val existing = entries[tab.id]
            if (existing != null && (!existing.external || existing.tab !== tab || existing.taskId != taskId)) return false
            existing ?: Entry(tab.id, taskId, tab, tab.view.url, tab.view.title.orEmpty(), 0, external = true).also {
                entries[tab.id] = it
                crashedByTask.remove(taskId)
            }
        }
        makeCurrent(entry)
        emit(PoolEvent.NewTab(tab.id, taskId, fromPopup = false))
        return true
    }

    /**
     * \u8fd8\u56de\u501f\u6765\u7684\u6807\u7b7e [tabId]:\u4ece\u6c60\u91cc\u62ff\u6389,\u4e0d\u9500\u6bc1\u3001\u4e0d\u52a8\u5b83\u7684\u89c6\u56fe;\u662f\u5f53\u524d\u6807\u7b7e\u65f6\u6362\u6210\u672c\u4efb\u52a1\u6700\u8fd1\u7528\u8fc7\u7684\u53e6\u4e00\u4e2a(\u6ca1\u6709\u5c31\u6ca1\u6709\u5f53\u524d\u6807\u7b7e)\u3002
     * \u4e0d\u662f\u501f\u6765\u7684\u8fd4\u56de false\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun detachExternal(tabId: String): Boolean {
        checkMain()
        if (synchronized(this) { entries[tabId]?.external != true }) return false
        remove(tabId, PoolEvent.Closed(tabId, "returned"), force = true)
        return true
    }

    /**
     * \u6536\u4e0b\u4e00\u4e2a\u539f\u6765\u4e0d\u5f52\u6c60\u7ba1\u7684\u6807\u7b7e [tab] \u5f53\u4efb\u52a1 [taskId] \u7684\u666e\u901a\u6807\u7b7e(\u501f\u51fa\u9875\u9762\u7684\u6d4f\u89c8\u5668\u9875\u5173\u6389\u4e86,\u9875\u9762\u4ea4\u7ed9\u4efb\u52a1\u63a5\u7740\u7528):
     * \u63a5\u5b83\u4e0a\u9762\u7684\u4e8b\u3001\u7b97\u4e0a\u9650\u3001\u53ef\u88ab\u817e\u4f4d\u7f6e,\u4efb\u52a1\u7ed3\u675f\u65f6\u968f\u522b\u7684\u4e00\u8d77\u5173\u3002[current] \u6216\u4efb\u52a1\u8fd8\u6ca1\u6709\u5f53\u524d\u6807\u7b7e\u65f6\u5207\u8fc7\u53bb\u3001\u6302\u5230\u5bbf\u4e3b\u4e0a,\u5426\u5219\u5728\u540e\u53f0\u3002
     * \u5df2\u5173\u3001\u5d29\u4e86\u3001\u7f16\u53f7\u5df2\u5728\u6c60\u91cc\u7684\u6536\u4e0d\u4e0b,\u8fd4\u56de false\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun adopt(taskId: String, tab: WebTab, current: Boolean): Boolean {
        checkMain()
        if (tab.destroyed || tab.crashed || synchronized(this) { entries.containsKey(tab.id) }) return false
        makeRoom(taskId, keep = null)
        (tab.view.parent as? android.view.ViewGroup)?.removeView(tab.view)
        tab.ownerTaskId = taskId
        tab.listener = this
        val entry = Entry(tab.id, taskId, tab, tab.view.url, tab.view.title.orEmpty(), budget.tick())
        val makeIt = synchronized(this) {
            entries[tab.id] = entry
            current || currentByTask[taskId] == null
        }
        if (makeIt) makeCurrent(entry)
        emit(PoolEvent.NewTab(tab.id, taskId, fromPopup = false))
        return true
    }

    /**
     * \u4efb\u52a1\u7ed3\u675f\u65f6\u628a\u8981\u7559\u4e0b\u7684\u6807\u7b7e [tabId] \u4ea4\u51fa\u53bb(\u89c1 [PageKeeper]):\u4ece\u6c60\u91cc\u62ff\u6389,\u4e0d\u9500\u6bc1\u3001\u4e0d\u4ece\u5bbf\u4e3b\u4e0a\u6458\u4e0b\u6765,\u4e5f\u4e0d\u628a\u522b\u7684\u6807\u7b7e\u6302\u4e0a\u53bb
     * (\u5b83\u662f\u5f53\u524d\u6807\u7b7e\u65f6\u8fd9\u4e2a\u4efb\u52a1\u5c31\u6ca1\u6709\u5f53\u524d\u6807\u7b7e\u4e86);\u4e4b\u540e\u4e0d\u518d\u63a5\u5b83\u4e0a\u9762\u7684\u4e8b\u3001\u4e0d\u7b97\u4e0a\u9650\u3001\u4e0d\u968f\u4efb\u52a1\u5173\u3002\u53d1 Closed(kept)\u3002
     * \u501f\u6765\u7684\u3001\u4e34\u65f6\u540e\u53f0\u7684\u3001\u88ab\u5185\u5b58\u56de\u6536\u8fc7\u7684\u3001\u5d29\u4e86\u7684\u3001\u4e0d\u5b58\u5728\u7684\u4ea4\u4e0d\u51fa,\u8fd4\u56de null\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun release(tabId: String): WebTab? {
        checkMain()
        val tab = synchronized(this) {
            val e = entries[tabId]?.takeIf { it.counted } ?: return null
            val t = e.tab?.takeIf { !it.destroyed && !it.crashed } ?: return null
            entries.remove(tabId)
            locked -= tabId
            if (currentByTask[e.taskId] == tabId) currentByTask.remove(e.taskId)
            t
        }
        loginProbes.remove(tabId)?.let(main::removeCallbacks)
        tab.listener = null
        emit(PoolEvent.Closed(tabId, "kept"))
        return tab
    }

    /** [tabId] \u662f\u501f\u6765\u7684\u6807\u7b7e(\u89c1 [attachExternal])\u3002 */
    @Synchronized
    fun isExternal(tabId: String): Boolean = entries[tabId]?.external == true

    @Synchronized
    fun isLive(tabId: String): Boolean = entries[tabId]?.tab != null

    /** \u63a5\u7ba1\u5f00\u59cb:\u9501\u4f4f\u6807\u7b7e,\u76f4\u5230 [unlock]\u3002 */
    @Synchronized
    fun lock(tabId: String) {
        locked += tabId
    }

    @Synchronized
    fun unlock(tabId: String) {
        locked -= tabId
    }

    @Synchronized
    fun isLocked(tabId: String): Boolean = tabId in locked

    /** \u8fd9\u4e2a\u4efb\u52a1\u6700\u8fd1\u5d29\u6e83\u3001\u4e14\u4e4b\u540e\u8fd8\u6ca1\u5f00\u8fc7\u65b0\u6807\u7b7e\u7684\u90a3\u4e2a\u6807\u7b7e;\u6ca1\u6709\u4e3a null\u3002 */
    @Synchronized
    fun crashedTab(taskId: String): String? = crashedByTask[taskId]

    /** \u5207\u5230\u672c\u4efb\u52a1\u7684\u67d0\u4e2a\u6807\u7b7e;\u4e0d\u662f\u672c\u4efb\u52a1\u7684\u3001\u6216\u4e0d\u5b58\u5728\u7684\u4e3a null\u3002\u88ab\u5185\u5b58\u56de\u6536\u8fc7\u7684\u6807\u7b7e\u91cd\u65b0\u52a0\u8f7d\u5e76\u53d1 [PoolEvent.Reloaded]\u3002 */
    fun switchTo(taskId: String, tabId: String): WebTab? {
        checkMain()
        val entry = synchronized(this) { entries[tabId]?.takeIf { it.taskId == taskId } } ?: return null
        var reloaded = false
        val tab = entry.tab ?: newTab(entry.id, taskId).also { t ->
            synchronized(this) { entry.tab = t }
            entry.url?.let { t.view.loadUrl(it) }
            reloaded = true
        }
        makeCurrent(entry)
        if (reloaded) emit(PoolEvent.Reloaded(tabId))
        return tab
    }

    /** \u5173\u6389\u4e00\u4e2a\u6807\u7b7e(\u4e0d\u8bba\u54ea\u4e2a\u4efb\u52a1\u7684)\u3002\u4efb\u52a1\u81ea\u5df1\u5173\u6807\u7b7e\u7528 close(taskId, tabId)\u3002 */
    fun close(tabId: String) = remove(tabId, PoolEvent.Closed(tabId, "closed"))

    /** \u4efb\u52a1\u5173\u81ea\u5df1\u7684\u6807\u7b7e;\u4e0d\u662f\u8fd9\u4e2a\u4efb\u52a1\u7684\u3001\u4e0d\u5b58\u5728\u7684\u3001\u6216\u6b63\u4ea4\u7ed9\u7528\u6237\u5904\u7406\u7684\u8fd4\u56de false,\u4e0d\u5173\u3002 */
    fun close(taskId: String, tabId: String): Boolean {
        checkMain()
        if (synchronized(this) { entries[tabId]?.taskId != taskId || tabId in locked }) return false
        close(tabId)
        return true
    }

    /** \u9000\u51fa\u4e00\u4e2a\u7f51\u7ad9:\u8fc7\u671f\u5b83\u7684 Cookie\u3001\u6e05\u5b83\u7684\u7f51\u9875\u5b58\u50a8\u3001\u4ece\u7ad9\u70b9\u767b\u8bb0\u8868\u91cc\u53bb\u6389(\u5c3d\u529b\u800c\u4e3a,\u89c1 [WebLogin])\u3002\u8fd4\u56de\u8fc7\u671f\u7684 Cookie \u4e2a\u6570\u3002 */
    fun clearSiteData(host: String): Int {
        checkMain()
        return WebLogin(WebTab.cookieManager(), WebTab.webStorage(), registry).logout(host)
    }

    /** \u5168\u90e8\u9000\u51fa\u5e76\u6e05\u9664\u7f51\u9875\u6570\u636e\u3002\u5f00\u7740\u7684\u6807\u7b7e\u4e0d\u5173,\u4f46\u5df2\u7ecf\u6ca1\u6709\u767b\u5f55\u72b6\u6001\u3002 */
    fun clearAll() {
        checkMain()
        val views = synchronized(this) { entries.values.mapNotNull { it.tab?.view } }
        WebLogin(WebTab.cookieManager(), WebTab.webStorage(), registry).logoutAll(views, WebViewDatabase.getInstance(context))
    }

    /** \u4efb\u52a1\u7ed3\u675f:\u5173\u6389\u5b83\u5f00\u7684\u5168\u90e8\u6807\u7b7e(\u501f\u6765\u7684\u8fd8\u56de\u53bb),Cookie \u5199\u76d8(\u767b\u5f55\u72b6\u6001\u4e0d\u968f\u6807\u7b7e\u5173\u95ed\u4e22\u5931)\u3002 */
    fun closeAll(taskId: String) {
        checkMain()
        val ids = synchronized(this) { entries.values.filter { it.taskId == taskId }.map { it.id } }
        ids.forEach { remove(it, PoolEvent.Closed(it, if (isExternal(it)) "returned" else "task_end"), force = isExternal(it)) }
        synchronized(this) { crashedByTask.remove(taskId) }
        flushCookies()
    }

    /**
     * \u4efb\u52a1 [taskId] \u7ed3\u675f\u3001\u8981\u7559\u4e0b [keep] \u90a3\u4e00\u9875:\u5148\u628a\u5b83\u4ea4\u51fa\u6765([release]),\u518d\u5173\u6389\u8fd9\u4e2a\u4efb\u52a1\u522b\u7684\u6807\u7b7e([closeAll])\u3002
     * \u4ea4\u51fa\u6765\u7684\u6807\u7b7e\u7531\u8c03\u7528\u65b9\u63a5\u7740\u7ba1;[keep] \u4e3a null \u6216\u4ea4\u4e0d\u51fa\u65f6\u4e3a null(\u7167\u5e38\u5168\u5173)\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun closeKeeping(taskId: String, keep: String?): WebTab? {
        checkMain()
        val tab = keep?.takeIf { synchronized(this) { entries[it]?.taskId == taskId } }?.let(::release)
        closeAll(taskId)
        return tab
    }

    /** \u672c\u4efb\u52a1\u7684\u6807\u7b7e,\u6309\u6253\u5f00\u987a\u5e8f\u3002 */
    fun list(taskId: String): List<TabInfo> {
        checkMain()
        val (rows, cur) = synchronized(this) { entries.values.filter { it.taskId == taskId && !it.background } to currentByTask[taskId] }
        return rows.map { e ->
            val live = e.tab
            TabInfo(e.id, live?.view?.url ?: e.url.orEmpty(), live?.view?.title ?: e.title, e.id == cur)
        }
    }

    /**
     * \u5185\u5b58\u7d27\u5f20(RUNNING_LOW \u53ca\u4ee5\u4e0a,\u6216\u5df2\u5728\u540e\u53f0\u88ab\u8981\u6c42\u91ca\u653e)\u65f6\u5173\u6389\u6bcf\u4e2a\u4efb\u52a1\u7684\u975e\u5f53\u524d\u6807\u7b7e,\u53ea\u8bb0\u5730\u5740;
     * App \u8fdb\u5165\u540e\u53f0(UI_HIDDEN)\u65f6\u628a Cookie \u5199\u76d8\u3002
     */
    fun onTrimMemory(level: Int) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { onTrimMemory(level) }
            return
        }
        @Suppress("DEPRECATION")
        val pressure = level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW until ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) flushCookies()
        if (!pressure) return
        val victims = synchronized(this) {
            entries.values.filter { it.tab != null && it.counted && currentByTask[it.taskId] != it.id && it.id !in locked }
        }
        for (e in victims) {
            val tab = e.tab ?: continue
            e.url = tab.view.url ?: e.url
            e.title = tab.view.title ?: e.title
            synchronized(this) { e.tab = null }
            tab.destroy()
            Log.i(TAG, "tab ${e.id} released under memory pressure (level $level)")
        }
    }

    /** \u5173\u6389\u6240\u6709\u4efb\u52a1\u7684\u6807\u7b7e,\u4e0d\u518d\u63a5\u6536\u7cfb\u7edf\u5185\u5b58\u56de\u8c03\u3002 */
    override fun close() {
        checkMain()
        val tasks = synchronized(this) { entries.values.map { it.taskId }.toSet() }
        tasks.forEach(::closeAll)
        budget.leave(this)
        context.applicationContext.unregisterComponentCallbacks(memory)
    }

    // ---------- \u5168\u5c40\u4e0a\u9650 ----------

    @Synchronized
    override fun tabCount(): Int = entries.values.count { it.counted }

    @Synchronized
    override fun oldestSpare(except: String?): Pair<String, Long>? =
        entries.values.filter { it.id != except && it.counted && it.id !in locked }.minByOrNull { it.lastUsed }?.let { it.id to it.lastUsed }

    override fun evictForBudget(tabId: String) = remove(tabId, PoolEvent.Closed(tabId, "limit"))

    // ---------- \u6807\u7b7e\u4e0a\u7684\u4e8b ----------

    override fun onPageFinished(tab: WebTab) {
        val url = tab.view.url
        synchronized(this) {
            entries[tab.id]?.let {
                it.url = url
                it.title = tab.view.title.orEmpty()
            }
        }
        url?.let { u -> WebUrlPolicy.host(u)?.takeIf { u.startsWith("http") }?.let { registry?.visited(it) } }
        flushCookies()
        scheduleLoginProbe(tab, 0)
    }

    /**
     * \u9875\u9762\u811a\u672c\u591a\u5728\u52a0\u8f7d\u5b8c\u6210\u540e\u624d\u753b\u51fa\u8d26\u53f7\u533a:\u7b49\u9875\u9762\u505c\u4e0b\u6765\u518d\u770b\u767b\u5f55\u72b6\u6001,\u767b\u8bb0\u8868\u8ddf\u7740\u9875\u9762\u7684\u771f\u5b9e\u72b6\u6001\u8d70\u3002
     * \u53c8\u52a0\u8f7d\u4e86(\u8df3\u8f6c)\u5c31\u91cd\u65b0\u8ba1\u65f6;\u53ea\u770b\u4efb\u52a1\u6b63\u5728\u7528\u3001\u6302\u5728\u5bbf\u4e3b\u4e0a\u7684\u6807\u7b7e;\u5730\u5740\u8fd8\u5728\u53d8\u6216\u8fd8\u5728\u52a0\u8f7d\u5c31\u518d\u7b49,\u81f3\u591a\u51e0\u6b21\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    private fun scheduleLoginProbe(tab: WebTab, attempt: Int) {
        val r = registry ?: return
        loginProbes.remove(tab.id)?.let(main::removeCallbacks)
        val urlThen = tab.view.url
        val run = Runnable {
            loginProbes.remove(tab.id)
            if (tab.destroyed) return@Runnable
            val current = synchronized(this) { currentByTask[tab.ownerTaskId] == tab.id }
            if (!current || !tab.view.isAttachedToWindow) return@Runnable
            if (tab.loading || tab.view.url != urlThen) {
                if (attempt < LOGIN_PROBE_RETRIES) scheduleLoginProbe(tab, attempt + 1)
                return@Runnable
            }
            LoginProbe.probe(tab) { host, state -> r.loginObserved(host, state) }
        }
        loginProbes[tab.id] = run
        main.postDelayed(run, LOGIN_PROBE_DELAY_MS)
    }

    override fun onCrashed(tab: WebTab) {
        // \u5728\u56de\u8c03\u4e4b\u5916\u9500\u6bc1,\u522b\u5728 WebView \u81ea\u5df1\u7684\u56de\u8c03\u6808\u91cc\u8c03 destroy
        main.post {
            // \u4e34\u65f6\u540e\u53f0\u6807\u7b7e\u5d29\u4e86\u4e0d\u7b97\u4efb\u52a1\u7684\u6807\u7b7e\u5d29\u4e86:\u8bfb\u9875\u90a3\u8fb9\u81ea\u5df1\u62a5
            synchronized(this) { if (entries[tab.id]?.background != true) crashedByTask[tab.ownerTaskId] = tab.id }
            remove(tab.id, PoolEvent.Crashed(tab.id), force = true)
        }
    }

    /** \u9875\u9762\u89e6\u53d1\u7684\u4e0b\u8f7d\u4ea4\u7ed9\u5b83(\u4efb\u52a1\u628a\u5b83\u63a5\u5230\u5de5\u4f5c\u533a);\u4e3a\u7a7a\u65f6\u5ffd\u7565\u3002\u4e3b\u7ebf\u7a0b\u56de\u8c03:(\u6807\u7b7e, \u7f51\u5740, UA, Content-Disposition, \u7c7b\u578b)\u3002 */
    var downloadHandler: ((WebTab, String, String, String?, String?) -> Unit)? = null

    override fun onDownload(tab: WebTab, url: String, userAgent: String, contentDisposition: String?, mime: String?) {
        val h = downloadHandler
        if (h == null) Log.i(TAG, "download ignored on tab ${tab.id}") else h(tab, url, userAgent, contentDisposition, mime)
    }

    override fun onExternalLink(tab: WebTab, link: Link) {
        emit(PoolEvent.ExternalLink(tab.id, link))
    }

    override fun onCreateWindow(tab: WebTab, isUserGesture: Boolean, resultMsg: Message): Boolean {
        // \u4e0d\u7ecf\u7528\u6237\u64cd\u4f5c\u7684\u5f39\u7a97\u4e00\u5f8b\u4e0d\u5f00
        if (!isUserGesture) return false
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        makeRoom(tab.ownerTaskId, keep = tab.id)
        val popup = create(tab.ownerTaskId)
        popup.popupOpener = tab.view.url ?: ""
        transport.webView = popup.view
        resultMsg.sendToTarget()
        emit(PoolEvent.NewTab(popup.id, tab.ownerTaskId, fromPopup = true))
        return true
    }

    override fun onPopupRefused(tab: WebTab, url: String) {
        Log.i(TAG, "popup ${tab.id} refused: other site ${url.take(80)}")
        main.post { remove(tab.id, PoolEvent.Closed(tab.id, "popup_other_site")) }
    }

    // ---------- \u5185\u90e8 ----------

    private fun create(taskId: String): WebTab {
        val id = synchronized(this) { "t${++counter}" }
        val tab = newTab(id, taskId)
        val entry = Entry(id, taskId, tab, null, "", 0)
        synchronized(this) {
            entries[id] = entry
            crashedByTask.remove(taskId)
        }
        makeCurrent(entry)
        return tab
    }

    private fun newTab(id: String, taskId: String) = WebTab(context, id, taskId, assetLoaders, devtools).also { it.listener = this }

    private fun makeCurrent(entry: Entry) {
        synchronized(this) {
            currentByTask[entry.taskId] = entry.id
            entry.lastUsed = budget.tick()
        }
        // \u501f\u6765\u7684\u6807\u7b7e\u7559\u5728\u7528\u6237\u7684\u754c\u9762\u91cc;\u5bbf\u4e3b\u4e0a\u539f\u6765\u6302\u7740\u7684\u90a3\u4e2a\u7167\u6837\u7559\u7740(\u5728\u540e\u53f0\u7167\u5e38\u8fd0\u884c)
        if (!entry.external) entry.tab?.let { host.attach(it) }
    }

    /**
     * \u4e3a\u672c\u4efb\u52a1\u817e\u51fa\u4e00\u4e2a\u4f4d\u7f6e:\u672c\u4efb\u52a1\u6ee1\u4e86\u5173\u5b83\u6700\u4e45\u6ca1\u7528\u7684;\u6240\u6709\u4efb\u52a1\u5408\u8d77\u6765\u6ee1\u4e86,\u5148\u5173\u672c\u4efb\u52a1\u7684,\u6ca1\u6709\u518d\u5173\u522b\u5904\u6700\u4e45\u6ca1\u7528\u7684\u3002
     * [keep] \u548c\u9501\u4f4f(\u63a5\u7ba1\u4e2d)\u7684\u4e0d\u5173,\u4f46\u7167\u6837\u7b97\u6570\u3002\u5b9e\u5728\u6ca1\u6709\u53ef\u5173\u7684\u5c31\u4e0d\u5173(\u5b81\u53ef\u7565\u8d85,\u4e5f\u4e0d\u52a8\u7528\u6237\u624b\u4e0a\u7684\u9875\u9762)\u3002
     */
    private fun makeRoom(taskId: String, keep: String?) {
        while (true) {
            val (own, perTaskFull) = synchronized(this) {
                val all = entries.values.filter { it.taskId == taskId && it.counted }
                all.filter { it.id != keep && it.id !in locked }.minByOrNull { it.lastUsed } to (all.size >= perTask)
            }
            when {
                perTaskFull && own != null -> remove(own.id, PoolEvent.Closed(own.id, "limit"))
                budget.full() && own != null -> remove(own.id, PoolEvent.Closed(own.id, "limit"))
                budget.full() -> if (!budget.evictOldest(except = keep)) return
                else -> return
            }
        }
    }

    /** \u5173\u6389\u4e00\u4e2a\u6807\u7b7e;\u63a5\u7ba1\u4e2d(\u9501\u4f4f)\u7684\u4e0d\u5173,\u9664\u975e [force](\u6e32\u67d3\u8fdb\u7a0b\u5df2\u7ecf\u6ca1\u4e86\u3001\u8fd8\u56de\u501f\u6765\u7684\u6807\u7b7e)\u3002\u501f\u6765\u7684\u53ea\u62ff\u6389,\u4e0d\u9500\u6bc1\u3002 */
    private fun remove(tabId: String, event: PoolEvent, force: Boolean = false) {
        checkMain()
        val (entry, next) = synchronized(this) {
            if (tabId in locked && !force) {
                Log.i(TAG, "tab $tabId is with the user, not closed")
                return
            }
            locked -= tabId
            val e = entries.remove(tabId) ?: return
            var nextEntry: Entry? = null
            if (currentByTask[e.taskId] == tabId) {
                nextEntry = entries.values.filter { it.taskId == e.taskId && !it.background }.maxByOrNull { it.lastUsed }
                if (nextEntry == null) currentByTask.remove(e.taskId) else currentByTask[e.taskId] = nextEntry.id
            }
            e to nextEntry
        }
        if (!entry.external) entry.tab?.let {
            host.detach(it.view)
            it.destroy()
        }
        next?.let { n ->
            // \u4e0b\u4e00\u4e2a\u5f53\u524d\u6807\u7b7e\u82e5\u88ab\u5185\u5b58\u56de\u6536\u8fc7,\u7b49\u4efb\u52a1\u5207\u5230\u5b83\u65f6\u518d\u91cd\u65b0\u52a0\u8f7d;\u501f\u6765\u7684\u7559\u5728\u7528\u6237\u90a3\u91cc
            if (!n.external) n.tab?.let { host.attach(it) }
        }
        emit(event)
    }

    private fun flushCookies() {
        runCatching { WebTab.cookieManager().flush() }
    }

    private fun emit(e: PoolEvent) {
        _events.tryEmit(e)
    }

    private fun checkMain() = check(Looper.myLooper() == Looper.getMainLooper()) { "WebTabPool must be used on the main thread" }

    private companion object {
        const val TAG = "OrbitWebTabPool"
        const val LOGIN_PROBE_DELAY_MS = 1_500L
        const val LOGIN_PROBE_RETRIES = 3
    }
}
