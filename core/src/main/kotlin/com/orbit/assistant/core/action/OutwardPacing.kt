package com.orbit.assistant.core.action

import com.orbit.assistant.core.net.UrlHost
import kotlin.random.Random

/**
 * \u5bf9\u5916\u52a8\u4f5c\u4e4b\u95f4\u7684\u95f4\u9694(\u7eaf\u903b\u8f91,\u4e0d\u78b0\u65f6\u949f\u548c\u754c\u9762):\u4e0d\u53ef\u9006\u5224\u5b9a\u8ba4\u51fa\u7684\u53d1\u9001\u3001\u63d0\u4ea4(\u8054\u7cfb\u522b\u4eba\u3001\u6295\u7533\u8bf7)\u3001\u5220\u9664\u3001\u4e0b\u5355,
 * \u5728\u540c\u4e00\u4e2a\u7f51\u7ad9\u6216 App \u91cc\u8fde\u7740\u505a\u65f6,\u4e24\u6b21\u4e4b\u95f4\u9694\u4e00\u6bb5\u968f\u673a\u7684\u65f6\u95f4,\u50cf\u4eba\u4e00\u6761\u6761\u5904\u7406,\u4e0d\u8fde\u7740\u79d2\u70b9\u3002
 * \u4e0d\u7ba1\u4e2d\u95f4\u6709\u6ca1\u6709\u6362\u9875:\u6362\u9875\u7684\u505c\u7559\u53e6\u7531\u7f51\u9875\u7684\u8282\u594f\u7ba1\u3002\u624b\u673a\u548c\u7f51\u9875\u540c\u4e00\u5957,\u56e0\u4e3a\u5224\u5b9a\u662f\u540c\u4e00\u4e2a\u3002
 *
 * - \u4e00\u4e2a\u7f51\u7ad9(App)\u91cc\u7684\u7b2c\u4e00\u6b21\u4e0d\u7b49;
 * - \u4e4b\u540e\u6bcf\u6b21\u548c\u4e0a\u4e00\u6b21\u81f3\u5c11\u9694 [Limits.firstGapMs] \u91cc\u968f\u673a\u53d6\u7684\u4e00\u6bb5,\u8fd9\u4e2a\u7a97\u53e3\u91cc\u505a\u5f97\u8d8a\u591a,\u4e0a\u4e0b\u9650\u5404\u52a0\u4e00\u622a([Limits.perActionMs]),
 *   \u90fd\u4e0d\u8d85\u8fc7 [Limits.maxGapMs];
 * - \u95f4\u9694\u4ece\u4e0a\u4e00\u6b21\u505a\u5b8c\u7b97\u8d77,\u4e2d\u95f4\u8bfb\u9875\u9762\u3001\u60f3\u4e0b\u4e00\u6b65\u82b1\u6389\u7684\u65f6\u95f4\u90fd\u7b97\u5728\u5185,\u53ea\u8865\u4e0d\u591f\u7684\u90e8\u5206;
 * - \u7f51\u9875\u6309\u53ef\u6ce8\u518c\u57df\u540d\u8ba4(www.example.com \u548c m.example.com \u662f\u540c\u4e00\u4e2a),\u624b\u673a\u6309\u5305\u540d;\u522b\u7684\u7f51\u7ad9\u3001App \u5404\u7b97\u5404\u7684\u3002
 *
 * [Off] \u4ece\u4e0d\u7b49\u5f85(\u6d4b\u8bd5\u3001\u4e0d\u9700\u8981\u8282\u594f\u7684\u8c03\u7528\u65b9\u7528\u5b83)\u3002
 */
class OutwardPacing(private val random: Random?, val limits: Limits = Limits()) {
    /** \u65f6\u957f\u5355\u4f4d\u6beb\u79d2\u3002 */
    data class Limits(
        /** \u7b2c\u4e8c\u6b21\u548c\u7b2c\u4e00\u6b21\u4e4b\u95f4\u7684\u95f4\u9694\u8303\u56f4\u3002 */
        val firstGapMs: LongRange = 8_000L..20_000L,
        /** \u4e4b\u540e\u6bcf\u591a\u505a\u4e00\u6b21,\u4e0a\u4e0b\u9650\u5404\u52a0\u591a\u5c11(\u4e0b\u9650\u3001\u4e0a\u9650)\u3002 */
        val perActionMs: Pair<Long, Long> = 500L to 1_000L,
        /** \u95f4\u9694\u7684\u4e0a\u9650\u3002 */
        val maxGapMs: Long = 30_000L,
        /** \u7b97\u300c\u6700\u8fd1\u505a\u8fc7\u51e0\u6b21\u300d\u7684\u65f6\u95f4\u7a97\u3002 */
        val windowMs: Long = 30 * 60_000L,
    )

    private class Done(val site: String, val atMs: Long, val gapMs: Long)

    private val done = ArrayDeque<Done>()

    /** \u6709\u8282\u594f(\u4e0d\u662f [Off])\u3002 */
    val paced: Boolean get() = random != null

    /** \u5728 [site] \u4e0a\u505a\u4e0b\u4e00\u6b21\u5bf9\u5916\u52a8\u4f5c\u4e4b\u524d\u8fd8\u8981\u7b49\u591a\u4e45:\u4e0a\u4e00\u6b21\u4e4b\u540e\u8fd8\u6ca1\u9694\u591f\u65f6\u662f\u4f59\u4e0b\u7684\u65f6\u95f4,\u5426\u5219 0\u3002 */
    @Synchronized
    fun waitBefore(site: String, nowMs: Long): Long {
        if (random == null) return 0
        prune(nowMs)
        val last = done.lastOrNull { it.site == site } ?: return 0
        return (last.gapMs - (nowMs - last.atMs)).coerceIn(0, limits.maxGapMs)
    }

    /** \u5728 [site] \u4e0a\u505a\u4e86\u4e00\u6b21\u5bf9\u5916\u52a8\u4f5c:\u6309\u8fd9\u4e2a\u7a97\u53e3\u91cc\u505a\u8fc7\u51e0\u6b21\u5b9a\u4e0b\u79bb\u4e0b\u4e00\u6b21\u81f3\u5c11\u8981\u9694\u591a\u4e45\u3002 */
    @Synchronized
    fun noteDone(site: String, nowMs: Long) {
        if (random == null) return
        prune(nowMs)
        val count = done.count { it.site == site } + 1
        done.addLast(Done(site, nowMs, gapAfter(count)))
    }

    /** \u505a\u8fc7 [n] \u6b21(n ≥ 1)\u4e4b\u540e\u5230\u4e0b\u4e00\u6b21\u7684\u95f4\u9694\u3002 */
    private fun gapAfter(n: Int): Long {
        val r = random ?: return 0
        val extra = (n - 1).toLong()
        val lo = (limits.firstGapMs.first + extra * limits.perActionMs.first).coerceAtMost(limits.maxGapMs)
        val hi = (limits.firstGapMs.last + extra * limits.perActionMs.second).coerceAtMost(limits.maxGapMs)
        return if (lo >= hi) hi else r.nextLong(lo, hi + 1)
    }

    private fun prune(nowMs: Long) {
        while (done.isNotEmpty() && nowMs - done.first().atMs > limits.windowMs) done.removeFirst()
    }

    companion object {
        /** \u4ece\u4e0d\u7b49\u5f85\u3002 */
        val Off = OutwardPacing(null)

        /** \u50cf\u4eba\u4e00\u6761\u6761\u5904\u7406\u7684\u8282\u594f;[random] \u53ef\u6362\u6210\u56fa\u5b9a\u79cd\u5b50(\u6d4b\u8bd5)\u3002 */
        fun human(random: Random = Random.Default, limits: Limits = Limits()) = OutwardPacing(random, limits)

        /** \u4e00\u5c4f\u5c5e\u4e8e\u54ea\u4e2a\u7f51\u7ad9\u6216 App:\u7f51\u9875([web] \u4e3a true)\u6309\u53ef\u6ce8\u518c\u57df\u540d,\u624b\u673a\u6309\u5305\u540d\u3002 */
        fun siteOf(packageName: String?, web: Boolean): String? {
            val p = packageName?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
            return if (web) UrlHost.registrable(p) ?: p else p
        }
    }
}
