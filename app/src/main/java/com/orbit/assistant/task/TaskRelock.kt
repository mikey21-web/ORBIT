package com.orbit.assistant.task

/**
 * \u4efb\u52a1\u89e3\u9501\u4e86\u624b\u673a\u4e4b\u540e\u7559\u4e0b\u7684\u56de\u9501\u4e49\u52a1\u3002\u89e3\u9501\u65f6\u8bb0\u4e0b\u4e3b\u5c4f\u65e0\u969c\u788d\u4ea4\u4e92\u8ba1\u6570\u4f5c\u57fa\u7ebf;
 * \u7cfb\u7edf\u786e\u8ba4\u5df2\u91cd\u65b0\u9501\u4e0a\u4e4b\u524d\u4e49\u52a1\u4e00\u76f4\u6302\u7740,\u56de\u9501\u88ab\u62d2\u6216\u672a\u751f\u6548\u90fd\u80fd\u91cd\u8bd5\u3002
 * \u7b49\u4efb\u52a1\u5168\u90e8\u7ed3\u675f\u3001\u4e3b\u5c4f\u4ea4\u4e92\u56de\u5230\u57fa\u7ebf(\u7528\u6237\u6ca1\u6709\u63a5\u7740\u7528)\u624d\u56de\u9501;\u7b49\u5f85\u671f\u91cc\u6709\u65b0\u4ea4\u4e92\u5148\u7b49\u4e00\u6bb5\u7a7a\u95f2,
 * \u7a7a\u95f2\u7ed3\u675f\u6309\u90a3\u65f6\u7684\u8ba1\u6570\u4f5c\u65b0\u57fa\u7ebf\u518d\u88c1\u51b3\u3002
 */
internal class TaskRelock {
    private var baseline: Long? = null

    @Synchronized fun hasPending() = baseline != null

    /** \u4e00\u6b21\u4efb\u52a1\u9a71\u52a8\u7684\u89e3\u9501\u5b8c\u6210:[interactions] \u662f\u6b64\u523b\u7684\u4e3b\u5c4f\u4ea4\u4e92\u8ba1\u6570\u3002\u4e49\u52a1\u5df2\u6302\u7740\u65f6\u4e0d\u632a\u52a8\u57fa\u7ebf\u3002 */
    @Synchronized fun unlocked(interactions: Long) { if (baseline == null) baseline = interactions }

    /** \u7cfb\u7edf\u786e\u8ba4\u5df2\u9501:\u4e49\u52a1\u4e86\u7ed3\u3002 */
    @Synchronized fun confirmed() { baseline = null }

    /** \u7a7a\u95f2\u7b49\u5f85\u7ed3\u675f:\u671f\u95f4\u6ca1\u6709\u65b0\u4ea4\u4e92([start] == [current])\u624d\u628a\u6b64\u523b\u7684\u8ba1\u6570\u6536\u4e3a\u65b0\u57fa\u7ebf;\u53d8\u4e86\u5c31\u4e0d\u6536\u3002 */
    @Synchronized fun acceptIdle(start: Long, current: Long): Boolean {
        if (baseline == null || start != current) return false
        baseline = current
        return true
    }

    @Synchronized fun decide(runsRemain: Boolean, locked: Boolean, interactions: Long, canLock: Boolean): Decision {
        val recorded = baseline ?: return Decision.NONE
        if (runsRemain) return Decision.WAIT
        if (locked) { baseline = null; return Decision.NONE }
        return when {
            !canLock -> Decision.WARN
            interactions != recorded -> Decision.WAIT_IDLE
            else -> Decision.LOCK
        }
    }

    enum class Decision { NONE, WAIT, WAIT_IDLE, WARN, LOCK }
}
