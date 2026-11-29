package com.orbit.assistant.voice

/**
 * \u6309\u4f4f\u671f\u95f4\u8bc6\u522b\u670d\u52a1\u7ed3\u675f\u4e86\u4e00\u6bb5\u5374\u6ca1\u542c\u5230\u5b57(\u6ca1\u5339\u914d\u4e0a\u3001\u6ca1\u5f00\u53e3\u3001\u7a7a\u7ed3\u679c)\u65f6,\u8981\u4e0d\u8981\u91cd\u5f00\u3001\u9694\u591a\u4e45\u3002
 * \u6b63\u5e38\u7684\u7a7a\u6bb5(\u7528\u6237\u505c\u987f\u51e0\u79d2)\u7acb\u523b\u91cd\u5f00;\u6709\u7684\u670d\u52a1\u521a\u91cd\u5f00\u5c31\u53c8\u56de\u7a7a,\u8fde\u7740\u5f88\u5feb\u56de\u7a7a\u5c31\u9694\u4e00\u4f1a\u513f\u518d\u5f00,
 * \u592a\u591a\u6b21\u5c31\u4e0d\u518d\u91cd\u5f00\u3001\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e,\u514d\u5f97\u4e3b\u7ebf\u7a0b\u4e00\u76f4\u5728\u5f00\u3001\u9519\u3001\u5f00\u91cc\u6253\u8f6c\u3002\u7eaf\u903b\u8f91,\u65f6\u95f4\u7531\u8c03\u7528\u65b9\u7ed9\u3002
 */
class Restarts {
    sealed interface Decision {
        data class Restart(val delayMs: Long) : Decision
        data object GiveUp : Decision
    }

    private var quick = 0
    private var last = Long.MIN_VALUE

    /** \u53c8\u4e00\u6bb5\u7a7a\u7684,[now] \u662f\u6b64\u523b(\u6beb\u79d2,\u5355\u8c03\u65f6\u949f)\u3002 */
    fun onEmpty(now: Long): Decision {
        quick = if (last != Long.MIN_VALUE && now - last <= WINDOW_MS) quick + 1 else 1
        last = now
        return when {
            quick > MAX_QUICK -> Decision.GiveUp
            quick > QUICK -> Decision.Restart(BACKOFF_MS)
            else -> Decision.Restart(0)
        }
    }

    /** \u542c\u5230\u4e86\u5b57:\u91cd\u65b0\u8ba1\u6570\u3002 */
    fun onSpeech() {
        quick = 0
        last = Long.MIN_VALUE
    }

    companion object {
        /** \u548c\u4e0a\u4e00\u6b21\u7a7a\u6bb5\u9694\u8fd9\u4e48\u4e45\u4ee5\u5185\u7b97\u300c\u5f88\u5feb\u53c8\u56de\u7a7a\u300d\u3002 */
        const val WINDOW_MS = 2_000L
        /** \u8fde\u7740\u8fd9\u4e48\u591a\u6b21\u5f88\u5feb\u56de\u7a7a\u4e4b\u540e\u5f00\u59cb\u9694\u4e00\u4f1a\u513f\u518d\u5f00\u3002 */
        const val QUICK = 3
        /** \u8fde\u7740\u5f88\u5feb\u56de\u7a7a\u8d85\u8fc7\u8fd9\u4e48\u591a\u6b21\u5c31\u4e0d\u518d\u91cd\u5f00\u3002 */
        const val MAX_QUICK = 8
        const val BACKOFF_MS = 250L
    }
}
