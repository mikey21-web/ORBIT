package com.orbit.assistant.cap.web

import com.orbit.assistant.core.cap.web.KEEP_OPEN_HOURS
import com.orbit.assistant.core.cap.web.KeptPageClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u63a5\u7740\u8fd0\u884c\u7684\u90a3\u4e00\u9875,\u5bf9\u5916\u7684\u6837\u5b50:\u6765\u81ea\u54ea\u4e2a\u5bf9\u8bdd\u7684\u54ea\u4e00\u8f6e([conversationId]\u3001[runId])\u3001\u90a3\u8f6e\u7684\u539f\u8bdd [goal],
 * \u9875\u9762\u7684\u7ad9\u70b9\u3001\u5730\u5740\u3001\u6807\u9898,\u7559\u4e0b\u7684\u65f6\u523b\u548c\u5230\u65f6\u81ea\u52a8\u5173\u7684\u65f6\u523b(\u5899\u4e0a\u65f6\u949f,\u6beb\u79d2)\u3002
 */
data class KeptPage(
    val id: Long,
    val conversationId: String,
    val runId: String?,
    val goal: String,
    val host: String,
    val url: String?,
    val title: String?,
    val keptAt: Long,
    val closesAt: Long,
)

/** \u7559\u9875\u7684\u90a3\u4e2a\u4efb\u52a1\u662f\u8c01:\u5bf9\u8bdd\u3001\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7\u3001\u539f\u8bdd\u3002 */
data class KeptOrigin(val conversationId: String, val runId: String?, val goal: String)

/**
 * \u7559\u9875\u7684\u7eaf\u903b\u8f91(\u4e0d\u78b0 WebView):\u5168\u5c40\u81f3\u591a\u4e00\u9875,\u7559\u65b0\u7684\u5148\u5173\u65e7\u7684([KeptPageClose.Replaced]);\u5230 [closesAt][KeptPage.closesAt] \u7531 [expireIfDue] \u5173\u6389;
 * \u5173\u7684\u65f6\u5019\u653e\u6389\u624b\u91cc\u7684\u4e1c\u897f([release])\u5e76\u62a5\u7ed9 [onClosed](\u5199\u8fdb\u6765\u6e90\u5bf9\u8bdd\u90a3\u4e00\u8f6e)\u3002[H] \u662f\u771f\u6b63\u6491\u7740\u9875\u9762\u7684\u4e1c\u897f(\u6807\u7b7e\u548c\u5b83\u7684\u663e\u793a)\u3002
 * \u8bb0\u7740\u6700\u8fd1\u5173\u6389\u7684\u90a3\u4e00\u9875\u548c\u539f\u56e0,\u4efb\u52a1\u90a3\u4e00\u8f6e\u8fd8\u6ca1\u5199\u8fdb\u5bf9\u8bdd\u65f6([recordFor])\u4e5f\u80fd\u8865\u4e0a\u3002\u65f6\u95f4\u7531\u8c03\u7528\u65b9\u7ed9,\u6d4b\u8bd5\u91cc\u7528\u5047\u65f6\u949f\u3002\u7ebf\u7a0b\u5b89\u5168\u3002
 */
class KeptPageSlot<H>(
    private val clock: () -> Long,
    private val release: (H) -> Unit,
    private val onClosed: (KeptPage, KeptPageClose) -> Unit = { _, _ -> },
    private val ttlMs: Long = KEEP_OPEN_HOURS * HOUR_MS,
) {
    private val _page = MutableStateFlow<KeptPage?>(null)
    /** \u6b64\u523b\u7559\u7740\u7684\u90a3\u4e00\u9875;\u6ca1\u6709\u4e3a null\u3002 */
    val page: StateFlow<KeptPage?> = _page.asStateFlow()

    private var held: H? = null
    private var counter = 0L
    private var lastClosed: Pair<KeptPage, KeptPageClose>? = null

    /** \u7559\u4e0b [handle] \u6491\u7740\u7684\u9875\u9762;\u5df2\u7ecf\u7559\u7740\u4e00\u9875\u65f6\u5148\u5173\u6389\u5b83\u3002\u8fd4\u56de\u65b0\u7559\u4e0b\u7684\u90a3\u4e00\u9875\u3002 */
    fun keep(handle: H, origin: KeptOrigin, host: String, url: String?, title: String?): KeptPage {
        close(KeptPageClose.Replaced)
        val now = clock()
        val p = synchronized(this) {
            held = handle
            KeptPage(++counter, origin.conversationId, origin.runId, origin.goal, host, url, title, now, now + ttlMs).also { _page.value = it }
        }
        return p
    }

    /** \u5173\u6389\u7559\u7740\u7684\u90a3\u4e00\u9875;\u6ca1\u6709\u7559\u7740\u7684\u8fd4\u56de false\u3002 */
    fun close(reason: KeptPageClose): Boolean {
        val (p, h) = synchronized(this) {
            val p = _page.value ?: return false
            val h = held
            held = null
            _page.value = null
            lastClosed = p to reason
            p to h
        }
        h?.let { runCatching { release(it) } }
        onClosed(p, reason)
        return true
    }

    /** \u53ea\u5728 [id] \u90a3\u4e00\u9875\u8fd8\u7559\u7740\u65f6\u5173\u6389\u5b83(\u5d29\u6e83\u3001\u56de\u6536\u7684\u56de\u8c03\u5230\u5f97\u665a,\u522b\u5173\u9519\u4e86\u540e\u6765\u7559\u7684\u90a3\u4e00\u9875)\u3002 */
    fun closeIf(id: Long, reason: KeptPageClose): Boolean = if (_page.value?.id == id) close(reason) else false

    /** \u5230\u65f6\u95f4\u4e86\u5c31\u5173\u6389([KeptPageClose.Expired]);\u5173\u4e86\u8fd4\u56de true\u3002 */
    fun expireIfDue(): Boolean {
        val p = _page.value ?: return false
        return if (clock() >= p.closesAt) closeIf(p.id, KeptPageClose.Expired) else false
    }

    /** \u8fd8\u5269\u591a\u4e45\u81ea\u52a8\u5173(\u6beb\u79d2,\u4e0d\u5c0f\u4e8e 0);\u6ca1\u6709\u7559\u7740\u7684\u4e3a null\u3002 */
    fun remainingMs(): Long? = _page.value?.let { (it.closesAt - clock()).coerceAtLeast(0) }

    @Synchronized
    fun handle(): H? = held

    /**
     * \u8fd0\u884c [runId] \u90a3\u4e00\u8f6e\u8981\u8bb0\u4e0b\u7684\u7559\u9875:(\u7ad9\u70b9, \u5173\u6389\u7684\u539f\u56e0);\u8fd8\u7559\u7740\u65f6\u539f\u56e0\u4e3a null,\u8fd9\u4e00\u8f6e\u6ca1\u6709\u7559\u9875\u4e3a null\u3002
     * \u4efb\u52a1\u6536\u5c3e\u65f6\u90a3\u4e00\u8f6e\u624d\u5199\u8fdb\u5bf9\u8bdd,\u8fd9\u671f\u95f4\u9875\u9762\u53ef\u80fd\u5df2\u7ecf\u5173\u4e86(\u5d29\u4e86\u3001\u88ab\u65b0\u7559\u7684\u9876\u6389),\u8fd9\u91cc\u7167\u6837\u7ed9\u5f97\u51fa\u3002
     */
    @Synchronized
    fun recordFor(runId: String?): Pair<String, String?>? {
        if (runId == null) return null
        _page.value?.takeIf { it.runId == runId }?.let { return it.host to null }
        return lastClosed?.takeIf { it.first.runId == runId }?.let { (p, r) -> p.host to r.wire }
    }

    companion object {
        const val HOUR_MS = 3_600_000L
    }
}
