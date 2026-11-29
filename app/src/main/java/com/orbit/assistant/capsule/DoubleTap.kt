package com.orbit.assistant.capsule

/**
 * \u80f6\u56ca\u4e0a\u7684\u5355\u51fb\u548c\u53cc\u51fb(\u7eaf\u903b\u8f91,\u65f6\u949f\u3001\u843d\u70b9\u548c\u8f93\u5165\u6765\u6e90\u7531\u8c03\u7528\u65b9\u7ed9):\u5355\u51fb\u5c55\u5f00\u5361\u7247,\u53cc\u51fb\u622a\u53d6\u5c4f\u5e55\u653e\u8fdb\u5361\u7247\u9884\u89c8\u3002
 * \u6309\u4e0b\u4e00\u4e0b([tap])\u5148\u4e0d\u7b97\u5355\u51fb:[timeoutMs] \u5185\u540c\u4e00\u8f93\u5165\u6765\u6e90\u5728 [slopPx] \u5185\u518d\u70b9\u4e00\u4e0b\u624d\u662f\u53cc\u51fb;
 * \u5230\u65f6\u8fd8\u6ca1\u6709\u7b2c\u4e8c\u4e0b([settle])\u624d\u662f\u5355\u51fb\u3002\u843d\u70b9\u8fdc\u3001\u6765\u6e90\u4e0d\u540c\u6216\u65f6\u949f\u5012\u9000\u90fd\u628a\u8fd9\u4e00\u4e0b\u5f53\u4f5c\u65b0\u7684\u7b2c\u4e00\u4e0b\u3002
 */
class DoubleTap(val timeoutMs: Long, private val slopPx: Float) {
    enum class Tap {
        /** \u7b2c\u4e00\u4e0b:\u7b49 [timeoutMs] \u518d [settle]\u3002 */
        First,
        Double,
    }

    private data class Point(val at: Long, val x: Float, val y: Float, val source: Int)

    private var first: Point? = null

    fun tap(now: Long, x: Float, y: Float, source: Int): Tap {
        val previous = first
        val elapsed = previous?.let { now - it.at }
        val samePlace = previous != null && run {
            val dx = x - previous.x
            val dy = y - previous.y
            dx * dx + dy * dy <= slopPx * slopPx
        }
        return if (previous != null && elapsed != null && elapsed in 0..timeoutMs && samePlace && source == previous.source) {
            first = null
            Tap.Double
        } else {
            first = Point(now, x, y, source)
            Tap.First
        }
    }

    /** \u7b2c\u4e00\u4e0b\u4e4b\u540e\u5230\u65f6\u4e86:\u8fd8\u5728\u7b49\u7b2c\u4e8c\u4e0b\u5c31\u662f\u5355\u51fb(\u8fd4\u56de true,\u53ea\u8fd4\u56de\u4e00\u6b21);\u5df2\u7ecf\u6210\u4e86\u53cc\u51fb\u6216\u8fd8\u6ca1\u5230\u65f6\u8fd4\u56de false\u3002 */
    fun settle(now: Long): Boolean {
        val previous = first ?: return false
        if (now - previous.at < timeoutMs) return false
        first = null
        return true
    }

    /** \u4e0d\u518d\u7b49(\u6e05\u63d0\u793a\u3001\u62d6\u52a8\u3001\u957f\u6309\u3001\u80f6\u56ca\u6536\u8d77\u6216\u6362\u6210\u522b\u7684\u6837\u5b50)\u3002 */
    fun reset() {
        first = null
    }
}
