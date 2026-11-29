package com.orbit.assistant.cap.web

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.orbit.assistant.core.cap.web.KeptPageClose
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * \u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u300c\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u7684\u7f51\u9875\u300d:\u4efb\u52a1\u7ed3\u675f\u65f6([WebStack.close])\u628a\u6a21\u578b\u7528 web_keep_open \u6807\u8fc7\u7684\u90a3\u4e00\u9875\u4ece\u4efb\u52a1\u7684\u6807\u7b7e\u6c60\u91cc\u62ff\u51fa\u6765,
 * \u8fde\u540c\u5b83\u6302\u7740\u7684\u90a3\u5757\u540e\u53f0\u7f51\u9875\u663e\u793a\u4e00\u8d77\u4ea4\u5230\u8fd9\u91cc——\u9875\u9762\u7167\u65e7\u6302\u5728\u4efb\u52a1\u671f\u95f4\u90a3\u5757\u663e\u793a\u4e0a,\u548c\u4efb\u52a1\u671f\u95f4\u4e00\u6837\u770b\u5f97\u89c1\u3001\u7167\u5e38\u8fd0\u884c,\u4e0d\u53e6\u505a\u522b\u7684\u624b\u811a\u3002
 * \u5168\u5c40\u81f3\u591a\u4e00\u9875([KeptPageSlot]),[KEEP_OPEN_HOURS][com.orbit.assistant.core.cap.web.KEEP_OPEN_HOURS] \u5c0f\u65f6\u540e\u81ea\u52a8\u5173;
 * \u5185\u5b58\u7d27\u5f20\u88ab\u7cfb\u7edf\u8981\u6c42\u91ca\u653e\u3001\u6e32\u67d3\u8fdb\u7a0b\u5d29\u4e86\u6216\u88ab\u7cfb\u7edf\u6536\u56de\u3001\u7528\u6237\u5173\u6389\u3001\u7559\u4e86\u53e6\u4e00\u9875\u65f6\u4e5f\u5173\u3002\u5173\u7684\u65f6\u5019\u9500\u6bc1\u6807\u7b7e\u3001\u653e\u6389\u663e\u793a\u3001Cookie \u5199\u76d8,
 * \u5e76\u4ea4\u7ed9 [onClosed](\u5728\u6765\u6e90\u5bf9\u8bdd\u90a3\u4e00\u8f6e\u8bb0\u4e0b\u539f\u56e0)\u3002
 * \u7559\u7740\u7684\u90a3\u4e00\u9875\u4e0d\u5728\u4efb\u4f55\u4efb\u52a1\u7684\u6807\u7b7e\u6c60\u91cc:\u4e4b\u540e\u7684\u4efb\u52a1\u5217\u4e0d\u5230\u3001\u5173\u4e0d\u5230\u5b83;\u5b83\u7b97\u8fdb\u5404\u4efb\u52a1\u5171\u7528\u7684\u6807\u7b7e\u603b\u6570(\u89c1 [TabBudget]),\u4f46\u4e0d\u4f1a\u88ab\u817e\u4f4d\u7f6e\u5173\u6389\u3002
 * \u8fdb\u7a0b\u9760\u4efb\u52a1\u670d\u52a1\u7684\u524d\u53f0\u901a\u77e5\u6491\u7740(\u89c1 TaskService)\u3002\u4f1a\u52a8\u5230 WebView \u7684\u90fd\u5728\u4e3b\u7ebf\u7a0b;[close] \u4efb\u610f\u7ebf\u7a0b\u53ef\u8c03\u3002
 */
class PageKeeper(
    private val context: Context,
    private val budget: TabBudget,
    clock: () -> Long = System::currentTimeMillis,
) : TabBudget.Member {
    /** \u6491\u7740\u9875\u9762\u7684\u6807\u7b7e\u548c\u5b83\u6302\u7740\u7684\u663e\u793a\u3002 */
    class Held(val tab: WebTab, val host: WebHost)

    private val main = Handler(Looper.getMainLooper())

    /** \u5173\u6389\u4e00\u9875\u4e4b\u540e(\u4e3b\u7ebf\u7a0b\u5916\u4e5f\u53ef\u80fd\u8c03):\u6765\u6e90\u5bf9\u8bdd\u90a3\u4e00\u8f6e\u8bb0\u4e0b\u539f\u56e0\u3002\u7531 App \u63a5\u4e0a\u3002 */
    @Volatile var onClosed: (KeptPage, KeptPageClose) -> Unit = { _, _ -> }

    private val slot: KeptPageSlot<Held> = KeptPageSlot(clock, release = ::release, onClosed = { p, r ->
        Log.i(TAG, "kept page ${p.id} closed: ${r.wire}")
        main.removeCallbacks(expiry)
        onClosed(p, r)
    })

    /** \u6b64\u523b\u7559\u7740\u7684\u90a3\u4e00\u9875;\u6ca1\u6709\u4e3a null\u3002 */
    val page: StateFlow<KeptPage?> get() = slot.page

    private val expiry: Runnable = object : Runnable {
        override fun run() {
            if (slot.expireIfDue()) return
            // \u7cfb\u7edf\u6df1\u7761\u65f6\u8fd9\u4e2a\u8ba1\u65f6\u4f1a\u505c:\u6bcf\u9694\u4e00\u4f1a\u513f\u6309\u5899\u4e0a\u65f6\u949f\u6838\u4e00\u6b21,\u9192\u6765\u8fc7\u4e86\u70b9\u5c31\u5173
            slot.remainingMs()?.let { main.postDelayed(this, it.coerceIn(1_000L, CHECK_MS)) }
        }
    }

    private val memory = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            @Suppress("DEPRECATION")
            if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) close(KeptPageClose.Memory)
        }
        override fun onConfigurationChanged(newConfig: Configuration) {}
        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    /** \u7559\u7740\u7684\u9875\u9762\u4e0a\u53d1\u751f\u7684\u4e8b:\u53ea\u7ba1\u5d29\u6e83;\u5f39\u7a97\u3001\u4e0b\u8f7d\u3001\u8df3 App \u4e00\u5f8b\u4e0d\u63a5(\u6ca1\u6709\u4efb\u52a1\u5728\u770b\u5b83)\u3002 */
    private inner class Listener(val id: Long) : WebTab.Listener {
        override fun onCrashed(tab: WebTab) {
            // \u5728 WebView \u81ea\u5df1\u7684\u56de\u8c03\u4e4b\u5916\u5173
            main.post { slot.closeIf(id, if (tab.reclaimed) KeptPageClose.Memory else KeptPageClose.Crashed) }
        }
    }

    init {
        context.applicationContext.registerComponentCallbacks(memory)
        budget.join(this)
    }

    /**
     * \u6536\u4e0b [tab](\u5df2\u4ece\u4efb\u52a1\u7684\u6807\u7b7e\u6c60\u91cc\u62ff\u51fa\u6765)\u548c\u5b83\u7684\u663e\u793a [host],\u7559\u5728\u540e\u53f0\u63a5\u7740\u8fd0\u884c;\u6b64\u523b\u7559\u7740\u7684\u53e6\u4e00\u9875\u5148\u5173\u6389\u3002
     * \u6807\u7b7e\u5df2\u5173\u3001\u5d29\u4e86\u6216\u663e\u793a\u5df2\u5173\u65f6\u6536\u4e0d\u4e0b,\u8fd4\u56de null,\u8c03\u7528\u65b9\u81ea\u5df1\u9500\u6bc1\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun keep(tab: WebTab, host: WebHost, origin: KeptOrigin): KeptPage? {
        check(Looper.myLooper() == Looper.getMainLooper()) { "PageKeeper.keep must run on the main thread" }
        if (tab.destroyed || tab.crashed || host.closed) return null
        val url = tab.view.url
        val site = url?.let(WebUrlPolicy::host) ?: url.orEmpty()
        // \u6302\u56de\u5b83\u90a3\u5757\u663e\u793a\u4e0a(\u4efb\u52a1\u7ed3\u675f\u65f6\u5b83\u53ef\u80fd\u4e0d\u662f\u6302\u7740\u7684\u90a3\u4e00\u4e2a);\u9875\u9762\u7167\u65e7\u8ba4\u4e3a\u81ea\u5df1\u53ef\u89c1
        host.attach(tab)
        runCatching { WebTab.cookieManager().flush() }
        val p = slot.keep(Held(tab, host), origin, site, url, tab.view.title)
        tab.listener = Listener(p.id)
        main.removeCallbacks(expiry)
        main.postDelayed(expiry, (p.closesAt - p.keptAt).coerceIn(1_000L, CHECK_MS))
        Log.i(TAG, "kept page ${p.id} on $site from conversation ${p.conversationId}")
        return p
    }

    /** \u5173\u6389\u7559\u7740\u7684\u90a3\u4e00\u9875(\u7528\u6237\u70b9\u4e86\u5173\u95ed\u3001\u901a\u77e5\u4e0a\u7684\u6309\u94ae\u3001\u5185\u5b58\u7d27\u5f20\u7b49);\u6ca1\u6709\u7559\u7740\u7684\u8fd4\u56de false\u3002\u4efb\u610f\u7ebf\u7a0b\u3002 */
    fun close(reason: KeptPageClose): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            if (slot.page.value == null) return false
            main.post { slot.close(reason) }
            return true
        }
        return slot.close(reason)
    }

    /** \u8fd8\u5269\u591a\u4e45\u81ea\u52a8\u5173(\u6beb\u79d2);\u6ca1\u6709\u7559\u7740\u7684\u4e3a null\u3002 */
    fun remainingMs(): Long? = slot.remainingMs()

    /** \u7559\u7740\u7684\u90a3\u4e2a\u6807\u7b7e(\u6d4b\u8bd5\u548c\u771f\u673a\u9a8c\u6536\u770b\u9875\u9762\u8fd8\u5728\u4e0d\u5728\u8dd1);\u6ca1\u6709\u4e3a null\u3002 */
    fun keptTab(): WebTab? = slot.handle()?.tab

    /** \u8fd0\u884c [runId] \u90a3\u4e00\u8f6e\u8981\u8bb0\u4e0b\u7684\u7559\u9875:(\u7ad9\u70b9, \u5173\u6389\u7684\u539f\u56e0),\u89c1 [KeptPageSlot.recordFor]\u3002 */
    fun recordFor(runId: String?): Pair<String, String?>? = slot.recordFor(runId)

    /** \u7559\u7740\u7684\u90a3\u4e00\u9875\u7684\u5b9e\u65f6\u753b\u9762,\u6bcf [FRAME_MS] \u53d6\u4e00\u5e27(\u548c\u4efb\u52a1\u671f\u95f4\u753b\u4e2d\u753b\u540c\u4e00\u4e2a\u6765\u6e90:\u5b83\u90a3\u5757\u663e\u793a\u7684\u6700\u65b0\u4e00\u5e27);\u6ca1\u6709\u753b\u9762\u65f6\u53d1 null\u3002 */
    fun frames(): Flow<Bitmap?> = flow {
        while (true) {
            emit(slot.handle()?.host?.takeIf { !it.closed }?.latestFrame())
            delay(FRAME_MS)
        }
    }.flowOn(Dispatchers.IO)

    // ---------- \u5168\u5c40\u4e0a\u9650 ----------

    override fun tabCount(): Int = if (slot.page.value != null) 1 else 0

    /** \u7559\u7740\u7684\u90a3\u4e00\u9875\u4e0d\u7ed9\u817e\u4f4d\u7f6e\u5173\u6389:\u7528\u6237\u8981\u5b83\u63a5\u7740\u5f00\u7740\u3002 */
    override fun oldestSpare(except: String?): Pair<String, Long>? = null

    override fun evictForBudget(tabId: String) = Unit

    private fun release(h: Held) {
        val run = Runnable {
            runCatching { WebTab.cookieManager().flush() }
            runCatching { h.tab.destroy() }
            runCatching { h.host.close() }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else main.post(run)
    }

    private companion object {
        const val TAG = "OrbitPageKeeper"
        /** \u591a\u4e45\u6309\u5899\u4e0a\u65f6\u949f\u6838\u4e00\u6b21\u5230\u6ca1\u5230\u70b9\u3002 */
        const val CHECK_MS = 60_000L
        const val FRAME_MS = 500L
    }
}
