package com.orbit.assistant.cap.web

import com.orbit.assistant.core.cap.web.PageText
import com.orbit.assistant.core.cap.web.PageDigest
import com.orbit.assistant.core.cap.web.PageRead
import com.orbit.assistant.core.cap.web.WebBarrier
import com.orbit.assistant.core.cap.web.WebDialogOpen
import com.orbit.assistant.core.cap.web.WebTabCrashed
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.core.cap.web.SettlePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.min
import com.orbit.assistant.cap.web.WebScreen.Companion.QUIET_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.CAP_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.CONTENT_POLL_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.CONTENT_STABLE_POLLS
import com.orbit.assistant.cap.web.WebScreen.Companion.CONTENT_EMPTY_POLLS
import com.orbit.assistant.cap.web.WebScreen.Companion.CONTENT_CAP_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.CONTENT_AFTER_SCROLL_CAP_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.BACKGROUND_READS
import com.orbit.assistant.cap.web.WebScreen.Companion.backgroundReads
import com.orbit.assistant.cap.web.WebScreen.Companion.BACKGROUND_CRASHED
import com.orbit.assistant.cap.web.WebScreen.Companion.BACKGROUND_DOWNLOAD
import com.orbit.assistant.cap.web.WebScreen.Companion.BACKGROUND_DIALOG
import com.orbit.assistant.cap.web.WebScreen.Companion.NO_POOL
import com.orbit.assistant.cap.web.WebScreen.Companion.NAVIGATE_TIMEOUT_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.CLEARTEXT

// \u7f51\u9875\u5c4f:\u6309\u6807\u7b7e\u9875\u63d0\u70bc\u6b63\u6587\u4e0e\u540e\u53f0\u8bfb\u53d6
/**
 * \u8bfb\u7b2c\u4e00\u6bb5([PageRead.lazy] \u4e14 offset \u4e3a 0)\u524d\u5148\u7b49\u6b63\u6587\u7a33\u5b9a,\u6eda\u51e0\u5c4f\u89e6\u53d1\u61d2\u52a0\u8f7d\u518d\u7b49\u4e00\u6b21,\u8bfb\u5b8c\u6eda\u56de\u539f\u5904;
 * \u4e4b\u540e\u7684\u6bb5\u4e0d\u7b49\u4e0d\u6eda\u3002\u6b63\u6587\u600e\u4e48\u62fc\u3001\u600e\u4e48\u6298\u53e0\u3001\u8d28\u91cf\u600e\u4e48\u5224\u89c1 [PageDigest]\u3002
 */
internal suspend fun WebScreen.digestTab(tab: WebTab, req: PageRead): PageText {
    val s = script(tab)
    val first = req.lazy && req.offset == 0
    var lazy: String? = null
    try {
        if (first) {
            contentStable(tab, CONTENT_CAP_MS)
            lazy = s.startLazy()
            if (lazy != null) contentStable(tab, CONTENT_AFTER_SCROLL_CAP_MS)
        }
        val raw = s.digest()
        if (tab.crashed) throw WebTabCrashed(tab.id)
        raw ?: return PageText(url(tab).orEmpty(), title(tab), "", emptyList(), emptyList(), false, null)
        val d = PageDigest.parse(raw)
        val r = PageDigest.render(d, req.unfold)
        val status = tab.httpErrorStatus
        val pageUrl = d.url.ifEmpty { url(tab).orEmpty() }
        val check = WebBarrier.classify(PageDigest.barrierFacts(d, status, WebUrlPolicy.host(pageUrl)))
        val start = req.offset.coerceIn(0, r.text.length)
        val end = min(r.text.length, start + req.maxChars)
        return PageText(
            url = pageUrl, title = d.title, text = r.text.substring(start, end), links = r.links, images = d.images,
            truncated = end < r.text.length, nextOffset = end.takeIf { it < r.text.length },
            quality = PageDigest.quality(d, r, check, status),
        )
    } finally {
        lazy?.let { s.endLazy(it) }
    }
}

/** \u6b63\u6587(\u957f\u5ea6, \u6458\u8981)\u8fde\u7eed\u51e0\u6b21\u4e0d\u53d8\u624d\u7b97\u7a33\u5b9a,\u81f3\u591a [capMs]\u3002 */
internal suspend fun WebScreen.contentStable(tab: WebTab, capMs: Long): Boolean = SettlePolicy.contentStable(
    clock, { if (tab.crashed) null else script(tab).contentSample() }, CONTENT_POLL_MS, CONTENT_STABLE_POLLS, CONTENT_EMPTY_POLLS, capMs,
)

/**
 * \u5728\u4e34\u65f6\u540e\u53f0\u6807\u7b7e\u91cc\u6253\u5f00 [url] \u8bfb\u4e00\u6bb5,\u8bfb\u5b8c\u5173\u6389(\u51fa\u9519\u3001\u53d6\u6d88\u4e5f\u5173)\u3002\u540c\u65f6\u81f3\u591a [BACKGROUND_READS] \u4e2a(\u5168\u8fdb\u7a0b)\u3002
 * \u6253\u4e0d\u5f00\u3001\u53d8\u6210\u4e0b\u8f7d\u3001\u5d29\u6e83\u90fd\u5982\u5b9e\u653e\u5728 [PageText.netError] \u91cc\u3002
 */
internal suspend fun WebScreen.readInBackground(req: PageRead, url: String): PageText {
    val pool = pool ?: throw UnsupportedOperationException(NO_POOL)
    val task = taskId!!
    return backgroundReads.withPermit {
        val tab = withContext(Dispatchers.Main) { pool.openBackground(task, host.width, host.height) }
        fun failed(error: String) = PageText(url, "", "", emptyList(), emptyList(), false, null, netError = error)
        try {
            tab.load(url, NAVIGATE_TIMEOUT_MS)
            if (!tab.crashed && tab.mainFrameError?.contains(CLEARTEXT) == true && url.startsWith("http://", ignoreCase = true)) {
                tab.load("https://" + url.substring("http://".length), NAVIGATE_TIMEOUT_MS)
            }
            when {
                tab.crashed -> failed(BACKGROUND_CRASHED)
                tab.loadBecameDownload -> failed(BACKGROUND_DOWNLOAD)
                tab.mainFrameError != null -> failed(tab.mainFrameError!!)
                else -> {
                    if (tab.lastLoadFinished) awaitQuiet(tab, QUIET_MS, CAP_MS)
                    // \u548c\u8bfb\u5f53\u524d\u6807\u7b7e\u540c\u4e00\u9053\u5173:\u9875\u9762\u5f39\u7740 JS \u5bf9\u8bdd\u6846\u65f6\u4e0d\u8bfb(\u9875\u9762\u811a\u672c\u6b64\u65f6\u4e0d\u56de\u8bdd);\u4e34\u65f6\u6807\u7b7e\u9a6c\u4e0a\u5c31\u5173,\u5982\u5b9e\u8bf4
                    try { dialogGuard(tab); digestTab(tab, req) } catch (e: WebTabCrashed) { failed(BACKGROUND_CRASHED) } catch (e: WebDialogOpen) { failed(BACKGROUND_DIALOG) }
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { pool.close(tab.id) }
        }
    }
}
