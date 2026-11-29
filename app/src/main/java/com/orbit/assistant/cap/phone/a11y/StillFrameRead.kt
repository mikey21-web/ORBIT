package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.cap.phone.display.FrameMath

/**
 * \u8ba4\u5c4f\u4e0a\u6587\u5b57(OCR)\u524d\u540e\u5bf9\u753b\u9762\u7684\u8981\u6c42\u3002\u81ea\u7ed8\u754c\u9762\u51e0\u4e4e\u4e0d\u53d1\u65e0\u969c\u788d\u4e8b\u4ef6,\u300c\u4e8b\u4ef6\u5b89\u9759\u300d\u4e0d\u7b49\u4e8e\u753b\u5b8c:
 * \u521a\u8fdb\u9875\u9762\u3001\u952e\u76d8\u5728\u5347\u8d77\u65f6\u8ba4,\u8ba4\u5230\u7684\u662f\u8fc7\u6e21\u5e27,\u6216\u8005\u8ba4\u5b8c\u753b\u9762\u5df2\u7ecf\u6362\u4e86\u3001\u53ea\u597d\u4e22\u6389\u3002
 *
 * - \u8ba4\u4e4b\u524d\u7b49\u753b\u9762\u505c\u7a33:\u524d\u540e\u4e24\u5e27\u76f8\u8fd1([FrameMath.differs] \u4e3a\u5047),\u6700\u591a\u7b49 [STILL_CAP_MS];\u4e00\u76f4\u6709\u5c40\u90e8\u5728\u52a8(\u52a8\u56fe\u5934\u50cf\u3001\u5149\u6807)\u4e5f\u5230\u65f6\u5c31\u8ba4\u3002
 * - \u8ba4\u5b8c\u6574\u9875\u53d8\u4e86([FrameMath.pageChanged]):\u5b57\u7684\u4f4d\u7f6e\u5df2\u7ecf\u5bf9\u4e0d\u4e0a,\u6309\u65b0\u7684\u4e00\u9875\u518d\u8ba4\u4e00\u6b21,\u6700\u591a [ATTEMPTS] \u6b21;\u5c40\u90e8\u53d8\u5316\u4e0d\u5f71\u54cd\u5b57\u7684\u4f4d\u7f6e,\u7167\u7528\u3002
 *
 * \u65f6\u949f\u3001\u7b49\u5f85\u3001\u53d6\u5e27\u90fd\u7531\u8c03\u7528\u65b9\u6ce8\u5165,\u4fbf\u4e8e\u5728 JVM \u4e0a\u6d4b\u3002
 */
internal object StillFrameRead {
    const val POLL_MS = 120L
    const val STILL_CAP_MS = 1_200L
    const val ATTEMPTS = 2

    /** [recognize] \u8ba4\u5f53\u524d\u4e00\u5e27;\u5b83\u7ed9 null(\u6ca1\u6709\u753b\u9762)\u65f6\u76f4\u63a5\u8fd4\u56de null\u3002\u6bcf\u6b21\u90fd\u6574\u9875\u53d8\u4e86\u4e5f\u8fd4\u56de null\u3002 */
    suspend fun <T : Any> read(now: () -> Long, sleep: suspend (Long) -> Unit, frame: () -> IntArray?, recognize: suspend () -> T?): T? {
        repeat(ATTEMPTS) {
            awaitStill(now, sleep, frame)
            val before = frame()
            val result = recognize() ?: return null
            if (!FrameMath.pageChanged(before, frame())) return result
        }
        return null
    }

    /** \u7b49\u5230\u524d\u540e\u4e24\u5e27\u76f8\u8fd1;\u5230\u65f6\u9650\u8fd8\u5728\u52a8\u8fd4\u56de false\u3002\u6ca1\u6709\u753b\u9762\u65f6\u4e0d\u7b49\u3002 */
    suspend fun awaitStill(now: () -> Long, sleep: suspend (Long) -> Unit, frame: () -> IntArray?): Boolean {
        val deadline = now() + STILL_CAP_MS
        var prev = frame() ?: return true
        while (true) {
            sleep(minOf(POLL_MS, (deadline - now()).coerceAtLeast(0)))
            val cur = frame() ?: return true
            if (!FrameMath.differs(prev, cur)) return true
            if (now() >= deadline) return false
            prev = cur
        }
    }
}
