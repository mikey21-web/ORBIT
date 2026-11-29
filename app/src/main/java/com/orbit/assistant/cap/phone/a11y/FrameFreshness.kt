package com.orbit.assistant.cap.phone.a11y

/**
 * Agent \u5c4f\u753b\u9762\u7684\u65b0\u9c9c\u5ea6(\u5e27\u65f6\u523b\u89c1 [AgentDisplay.lastFrameAt]):\u542f\u52a8\u4e00\u4e2a App \u4e4b\u540e\u4ea4\u7ed9\u6a21\u578b\u7684\u753b\u9762\u5fc5\u987b\u6765\u81ea\u8be5\u6b21\u542f\u52a8\u4e4b\u540e\u7684\u6e32\u67d3\u5e27,
 * \u6bd4\u8f83\u865a\u62df\u5c4f\u751f\u4ea7\u8005\u7684\u65f6\u95f4\u6233\u548c\u542f\u52a8\u65f6\u8bb0\u5f55\u7684\u540c\u6e90\u5355\u8c03\u65f6\u949f\uff08\u7eb3\u79d2\uff09\uff0c\u907f\u514d\u653e\u884c\u542f\u52a8\u524d\u5df2\u5165\u961f\u3001\u542f\u52a8\u540e\u624d\u8bfb\u53d6\u7684\u65e7\u5e27\u3002
 * \u7b49\u5f85\u9884\u7b97\u5355\u72ec\u7528\u6beb\u79d2\u8ba1\u65f6\u3002
 * \u65f6\u949f\u3001\u7b49\u5f85\u3001\u6700\u65b0\u5e27\u65f6\u523b\u90fd\u7531\u8c03\u7528\u65b9\u6ce8\u5165,\u4fbf\u4e8e\u5728 JVM \u4e0a\u6d4b(\u540c [StillFrameRead])\u3002
 */
internal object FrameFreshness {
    /** \u542f\u52a8\u6536\u5c3e\u65f6\u7b49\u8fd9\u6b21\u542f\u52a8\u4e4b\u540e\u7b2c\u4e00\u5e27\u7684\u4e0a\u9650:\u51b7\u542f\u52a8\u9996\u5e27\u3001\u542f\u52a8\u9875\u52a8\u753b\u7edd\u5927\u591a\u6570\u5728\u8fd9\u4e4b\u5185\u3002 */
    const val FRAME_WAIT_MS = 1_500L
    const val POLL_MS = 60L

    /** \u7b49\u5230\u6bd4 [since] \u665a\u7684\u5e27\u8fd4\u56de true;\u5230 [timeoutMs] \u4ecd\u6ca1\u6709(\u6216\u4e00\u76f4\u6ca1\u6709\u8fc7\u5e27)\u8fd4\u56de false\u3002 */
    suspend fun awaitNewFrame(
        now: () -> Long, sleep: suspend (Long) -> Unit, frameAt: () -> Long?, since: Long, timeoutMs: Long = FRAME_WAIT_MS,
    ): Boolean {
        val deadline = now() + timeoutMs
        while (true) {
            if ((frameAt() ?: 0L) > since) return true
            if (now() >= deadline) return false
            sleep(minOf(POLL_MS, deadline - now()))
        }
    }

    /** \u6b64\u523b\u80fd\u4e0d\u80fd\u628a\u73b0\u6709\u6700\u65b0\u5e27\u4ea4\u7ed9\u6a21\u578b:[Fresh] \u53ef\u4ee5;[Guarded] \u662f\u542f\u52a8\u540e\u8fd8\u6ca1\u6709\u65b0\u5e27,\u4e0d\u7ed9\u65e7\u5e27\u3002 */
    fun serve(frameAt: () -> Long?, since: Long?): Serve = when {
        since == null || (frameAt() ?: 0L) > since -> Serve.Fresh
        else -> Serve.Guarded
    }

    enum class Serve { Fresh, Guarded }
}
