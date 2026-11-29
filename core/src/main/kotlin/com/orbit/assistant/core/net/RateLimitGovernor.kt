package com.orbit.assistant.core.net

import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/**
 * \u8fdb\u7a0b\u7ea7\u5171\u4eab\u7684\u300c\u9650\u6d41\u964d\u7ea7\u300d\uff1a\u6b63\u5e38\u96f6\u5f00\u9500\uff0c\u53ea\u6709\u649e\u5230 HTTP 429 \u624d\u8ba9\u540e\u7eed\u8bf7\u6c42\u7b49\u51b7\u5374\u7a97\u53e3\uff0c\u6210\u529f\u5373\u6062\u590d\u5168\u901f\u3002
 * \u628a\u300c\u9010\u8bf7\u6c42\u9000\u907f\u3001\u51e0\u6b21\u5c31\u653e\u5f03\u300d\u5347\u7ea7\u6210\u300c\u8de8\u4efb\u52a1\u3001\u8de8\u5b50\u4ee3\u7406\u7edf\u4e00\u7b49\u9650\u6d41\u7a97\u53e3\u300d\u3002
 *
 * \u6bcf\u4e2a key \u5b58\u5355\u8c03\u65f6\u949f\u4e0b\u7684\u7edd\u5bf9\u622a\u6b62\u65f6\u95f4\u3002\u4efb\u52a1\u88ab\u53d6\u6d88\u65f6\u622a\u6b62\u65f6\u95f4\u4ecd\u7136\u4f1a\u81ea\u7136\u8fc7\u671f\uff0c\u540e\u6765\u7684\u4efb\u52a1\u4e0d\u4f1a\u7ee7\u627f\u4e00\u6bb5\u5df2\u7ecf\u8fc7\u671f\u7684\u51b7\u5374\u65f6\u957f\u3002
 * \u591a\u4efb\u52a1\u5404\u81ea\u7b49\u540c\u4e00\u4e2a\u622a\u6b62\u65f6\u95f4\uff0c\u8fd1\u4f3c\u5171\u4eab\u51b7\u5374\uff0c\u907f\u514d\u5e76\u53d1\u4efb\u52a1\u96c6\u4f53\u628a\u670d\u52a1\u5546\u6253\u7206\u3002
 *
 * [providerKey] \u5148\u7528\u6a21\u578b\u540d\u8fd1\u4f3c\uff1a\u540c\u4e00\u670d\u52a1\u5546\u7684\u4e0d\u540c\u6a21\u578b\u4f1a\u5404\u81ea\u7b97\u51b7\u5374\uff08\u504f\u4fdd\u5b88\uff09\u3002\u8981\u6309\u670d\u52a1\u5546\u7cbe\u786e\u9694\u79bb\uff0c
 * \u5f97\u628a\u670d\u52a1\u5546\u8eab\u4efd\u4e00\u8def\u4f20\u8fdb\u6765\uff0c\u9996\u7248\u5148\u4e0d\u505a\u3002
 */
internal object RateLimitGovernor {
    private class State {
        @Volatile var cooldownUntilMs = 0L
        @Volatile var consecutive429 = 0
    }

    private val states = ConcurrentHashMap<String, State>()
    private val systemMonotonicMs: () -> Long = { System.nanoTime() / 1_000_000L }
    @Volatile private var nowMs: () -> Long = systemMonotonicMs

    /** \u53d1\u8bf7\u6c42\u524d\u8c03\u7528\uff1a\u53ea\u7b49\u5230\u5f53\u524d\u7edd\u5bf9\u622a\u6b62\u65f6\u95f4\uff0c\u8fc7\u671f\u540e\u6e05\u96f6\uff1b\u4e0d\u5728\u51b7\u5374\u7acb\u5373\u8fd4\u56de\uff08\u96f6\u5f00\u9500\uff09\u3002 */
    suspend fun awaitClear(providerKey: String) {
        val s = states[providerKey] ?: return
        while (true) {
            val until = s.cooldownUntilMs
            val wait = until - nowMs()
            if (wait <= 0) {
                s.cooldownUntilMs = 0
                return
            }
            delay(wait)
            // \u6b63\u5e38 delay \u4f1a\u7b49\u5230\u622a\u6b62\u70b9\u3002\u53ea\u5728\u6ca1\u6709\u5e76\u53d1\u5ef6\u957f\u51b7\u5374\u65f6\u6e05\u96f6\uff0c\u907f\u514d\u8986\u76d6\u53e6\u4e00\u6761\u534f\u7a0b\u521a\u5199\u5165\u7684\u66f4\u665a\u622a\u6b62\u70b9\u3002
            if (s.cooldownUntilMs == until) {
                s.cooldownUntilMs = 0
                return
            }
        }
    }

    /** \u649e 429\uff1a\u8bb0\u7edd\u5bf9\u51b7\u5374\u622a\u6b62\u65f6\u95f4\u5e76\u8fd4\u56de\u672c\u6b21\u7b49\u5f85(ms)\u3002\u6709 Retry-After \u7167\u5b83(\u4e0a\u9650 [RETRY_AFTER_CAP]\uff0c\u9000\u907f\u94fe\u5f52\u96f6)\uff1b\u6ca1\u6709\u6309\u8fde\u7eed 429 \u6307\u6570\u9000\u907f\u3002 */
    fun reportRateLimited(providerKey: String, retryAfterMs: Long?): Long {
        val s = states.computeIfAbsent(providerKey) { State() }
        val wait = if (retryAfterMs != null) {
            s.consecutive429 = 0
            retryAfterMs.coerceIn(MIN_RETRY_AFTER_MS, RETRY_AFTER_CAP)
        } else {
            val n = s.consecutive429 + 1
            s.consecutive429 = n
            backoff(n)
        }
        s.cooldownUntilMs = nowMs() + wait
        return wait
    }

    /** \u6210\u529f(2xx)\uff1a\u6e05\u51b7\u5374\u3001\u8fde\u7eed 429 \u5f52\u96f6\uff0c\u56de\u5230\u5168\u901f\u3002 */
    fun reportSuccess(providerKey: String) {
        states[providerKey]?.let {
            it.cooldownUntilMs = 0
            it.consecutive429 = 0
        }
    }

    /** \u6d4b\u8bd5\u7528\uff1a\u6e05\u7a7a\u6240\u6709\u51b7\u5374\u72b6\u6001\uff0c\u5e76\u53ef\u6ce8\u5165\u5355\u8c03\u65f6\u949f\u3002 */
    internal fun reset(clock: () -> Long = systemMonotonicMs) {
        states.clear()
        nowMs = clock
    }

    /** \u65e0 Retry-After \u65f6\u7684\u9000\u907f\uff1a1s→2s→4s→8s→16s→32s\uff0c\u518d\u5f80\u4e0a\u7531 [MAX_BACKOFF_MS] \u622a\u65ad\u3002 */
    private fun backoff(n: Int): Long {
        var ms = BASE_BACKOFF_MS
        repeat(minOf(n - 1, 6)) { ms *= 2 }
        return minOf(ms, MAX_BACKOFF_MS)
    }

    private const val MIN_RETRY_AFTER_MS = 1_000L
    private const val RETRY_AFTER_CAP = 30_000L
    private const val BASE_BACKOFF_MS = 1_000L
    private const val MAX_BACKOFF_MS = 60_000L
}
