package com.orbit.assistant.cap.phone.setup

import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u80fd\u5f80\u540e\u63a8\u7684\u65f6\u9650:\u4ece\u6700\u540e\u4e00\u6b21 [extend] \u8d77\u7b97 [lengthMs]\u3002[PairingCoordinator] \u7528\u5b83\u5b9a\u770b\u7740\u914d\u5bf9\u591a\u4e45,
 * \u7528\u6237\u6bcf\u6b21\u56de\u5230\u914d\u5bf9\u8fd9\u4ef6\u4e8b\u4e0a(\u70b9\u300c\u53bb\u65e0\u7ebf\u8c03\u8bd5\u300d\u3001\u4ece\u505c\u5728\u914d\u5bf9\u4e00\u6b65\u7684\u5f15\u5bfc\u9875\u79bb\u5f00)\u90fd\u4ece\u90a3\u65f6\u91cd\u65b0\u7b97\u3002
 */
internal class SlidingDeadline(private val lengthMs: Long, private val now: () -> Long) {
    @Volatile private var until = 0L

    fun extend() {
        until = now() + lengthMs
    }

    /** \u7b49 [job] \u505a\u5b8c;\u7b49\u7684\u65f6\u5019\u65f6\u9650\u53ef\u4ee5\u88ab\u63a8\u540e\u3002\u505a\u5b8c\u4e3a true,\u65f6\u9650\u5148\u5230\u4e3a false\u3002 */
    suspend fun await(job: Job): Boolean {
        while (true) {
            val left = until - now()
            if (left <= 0) return false
            if (withTimeoutOrNull(left) { job.join() } != null) return true
        }
    }
}
