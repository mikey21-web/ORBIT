package com.orbit.assistant.cap.phone.shell

/**
 * launch_app cold=true \u65f6\u80fd\u4e0d\u80fd\u7ed3\u675f\u8fdb\u7a0b\u3002\u7ed3\u675f\u8fdb\u7a0b\u4f1a\u8fde\u5e26\u6e05\u6389\u8fd9\u4e2a App \u5728\u4efb\u4f55\u5c4f\u4e0a\u7684\u72b6\u6001,
 * \u6240\u4ee5\u53ea\u8981\u5b83\u5728 Orbit \u7684\u5c4f\u4ee5\u5916\u8fd8\u6709\u4efb\u52a1(\u54ea\u6015\u5728\u540e\u53f0),\u5c31\u4e0d\u7ed3\u675f,\u6539\u4e3a\u666e\u901a\u542f\u52a8\u3002
 */
enum class ColdStart {
    RESTART, WARM, IN_USE;

    companion object {
        fun decide(taskDisplays: List<Int>, agentDisplay: Int, visibleOnMain: Boolean): ColdStart = when {
            visibleOnMain -> IN_USE
            taskDisplays.any { it != agentDisplay } -> WARM
            else -> RESTART
        }
    }
}
