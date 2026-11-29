package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.cap.phone.display.FrameMath

/**
 * \u52a8\u4f5c\u4e4b\u540e\u7b49\u754c\u9762\u7a33\u5b9a\u518d\u5224\u65ad\u6709\u6ca1\u6709\u53d8\u5316\u3002\u53ea\u770b\u4e8b\u4ef6\u5b89\u9759\u4e0d\u591f:\u53cd\u5e94\u6162\u7684\u9875\u9762\u5b89\u9759\u65f6\u53ef\u80fd\u8fd8\u6ca1\u5f00\u59cb\u753b,
 * \u4f1a\u88ab\u8bef\u5224\u4e3a\u6ca1\u53d8,\u6a21\u578b\u5c31\u4f1a\u91cd\u590d\u70b9\u3002
 *
 * - \u65e0\u969c\u788d\u4e8b\u4ef6\u5b89\u9759 [QUIET_MS] \u4e14\u63a7\u4ef6\u6811\u53d8\u4e86:\u7acb\u5373\u5224\u4e3a\u53d8\u4e86,\u4e0d\u7b49\u753b\u9762\u505c(\u89c6\u9891\u3001\u76f4\u64ad\u7684\u753b\u9762\u6c38\u8fdc\u5728\u52a8)\u3002
 * - \u53ea\u6709\u753b\u9762\u53d8\u4e86(\u81ea\u7ed8\u754c\u9762):\u8fd8\u8981\u524d\u540e\u4e24\u5e27\u76f8\u8fd1,\u624d\u5224\u4e3a\u53d8\u4e86,\u514d\u5f97\u628a\u753b\u5230\u4e00\u534a\u7684\u8fc7\u6e21\u5f53\u7ed3\u679c\u3002
 * - \u5224\u300c\u6ca1\u53d8\u300d\u8981\u4e8b\u4ef6\u5b89\u9759\u4e14\u753b\u9762\u7a33\u5b9a,\u5728\u6b64\u4e4b\u524d\u4e00\u76f4\u7b49\u5230 [CAP_MS]\u3002
 * - \u5230 [CAP_MS] \u65f6\u4e0d\u7ba1\u4e8b\u4ef6\u662f\u5426\u8fd8\u5728\u6765\u3001\u753b\u9762\u662f\u5426\u8fd8\u5728\u52a8,\u90fd\u6309\u5f53\u65f6\u7684\u72b6\u6001\u4e0b\u7ed3\u8bba:
 *   \u63a7\u4ef6\u6811\u6216\u753b\u9762\u4e0e\u52a8\u4f5c\u524d\u4e0d\u540c\u5c31\u662f\u53d8\u4e86\u3002\u4e8b\u4ef6\u4e00\u76f4\u4e0d\u505c\u7684\u9875\u9762(\u8fdb\u5ea6\u6761\u3001\u8ba1\u65f6\u5668)\u4e5f\u4e0d\u4f1a\u8ba9\u52a8\u4f5c\u5361\u4f4f\u8d85\u8fc7\u4e0a\u9650\u3002
 * - \u7ed9\u4e86\u5907\u7528\u52a8\u4f5c [fallback] \u65f6:\u82e5\u5230 [PROBE_MS] \u4ecd\u65e0\u6811\u6216\u753b\u9762\u53d8\u5316\u3001\u4e14\u4e8b\u4ef6\u5b89\u9759\u753b\u9762\u7a33\u5b9a(\u7b2c\u4e00\u6761\u901a\u9053\u6ca1\u5f15\u8d77\u53cd\u5e94),
 *   \u5c31\u6267\u884c\u4e00\u6b21 [fallback];\u82e5\u5b83\u6210\u529f\u53d1\u51fa\u5219\u4ece\u6b64\u523b\u8d77\u91cd\u65b0\u6309 [CAP_MS] \u7b49\u53d8\u5316,\u5426\u5219\u7ee7\u7eed\u7b49\u5b8c\u539f\u6765\u7684\u7a97\u53e3\u3002
 *
 * \u53ea\u5dee\u4e8b\u4ef6\u5b89\u9759\u65f6\u6309\u5269\u4f59\u7684\u5b89\u9759\u65f6\u95f4\u7761,\u666e\u901a\u9875\u9762\u5728\u6700\u540e\u4e00\u4e2a\u4e8b\u4ef6\u4e4b\u540e\u7ea6 [QUIET_MS] \u5c31\u80fd\u8fd4\u56de\u3002
 * \u65f6\u949f\u3001\u7b49\u5f85\u3001\u53d6\u5e27\u90fd\u7531\u8c03\u7528\u65b9\u6ce8\u5165,\u4fbf\u4e8e\u5728 JVM \u4e0a\u6d4b\u3002
 */
internal object ChangeWait {
    const val POLL_MS = 150L
    const val QUIET_MS = 400L
    const val PROBE_MS = 550L
    const val CAP_MS = 2_500L
    private const val MIN_SLEEP_MS = 10L

    /**
     * @param frame \u5f53\u524d\u9884\u89c8\u5e27\u7684\u4eae\u5ea6\u683c\u5b50,\u6ca1\u6709\u753b\u9762\u65f6\u4e3a null(\u6b64\u65f6\u53ea\u9760\u63a7\u4ef6\u6811\u548c\u4e8b\u4ef6\u5b89\u9759)
     * @param quietForMs \u8ddd\u6700\u8fd1\u4e00\u6b21\u754c\u9762\u4e8b\u4ef6\u8fc7\u4e86\u591a\u4e45
     * @param treeChanged \u63a7\u4ef6\u6811\u6307\u7eb9\u662f\u5426\u4e0e\u52a8\u4f5c\u524d\u4e0d\u540c
     * @param beforeFrame \u52a8\u4f5c\u524d\u7684\u4eae\u5ea6\u683c\u5b50
     * @param fallback \u7b2c\u4e00\u6761\u901a\u9053\u5728 [PROBE_MS] \u540e\u4ecd\u5b89\u9759\u65e0\u53d8\u5316\u65f6\u5c1d\u8bd5\u4e00\u6b21\u7684\u5907\u7528\u901a\u9053;\u8fd4\u56de true \u8868\u793a\u5df2\u53d1\u51fa\u5907\u7528\u52a8\u4f5c
     */
    suspend fun awaitStableChange(
        now: () -> Long,
        sleep: suspend (Long) -> Unit,
        frame: () -> IntArray?,
        quietForMs: () -> Long,
        treeChanged: () -> Boolean,
        beforeFrame: IntArray?,
        fallback: (suspend () -> Boolean)? = null,
    ): Boolean {
        val start = now()
        var deadline = start + CAP_MS
        val probeDeadline = start + PROBE_MS
        var probePending = fallback != null
        var prev = frame()
        var wait = POLL_MS
        while (true) {
            val wake = if (probePending) minOf(deadline, probeDeadline) else deadline
            sleep(minOf(wait, (wake - now()).coerceAtLeast(0)))
            val cur = frame()
            val quietFor = quietForMs()
            val quiet = quietFor >= QUIET_MS
            val treeDiff = treeChanged()
            if (quiet && treeDiff) return true
            val stable = if (prev == null || cur == null) prev == null && cur == null else !FrameMath.differs(prev, cur)
            val frameChanged = FrameMath.differs(beforeFrame, cur)
            if (quiet && stable && frameChanged) return true
            if (treeDiff || frameChanged) probePending = false
            if (probePending && now() >= probeDeadline) {
                probePending = false
                if (quiet && stable && fallback != null && fallback()) {
                    deadline = now() + CAP_MS
                    prev = frame()
                    wait = POLL_MS
                    continue
                }
            }
            if (now() >= deadline) return frameChanged || treeDiff
            wait = if (quiet) POLL_MS else minOf(POLL_MS, QUIET_MS - quietFor).coerceAtLeast(MIN_SLEEP_MS)
            prev = cur
        }
    }
}
