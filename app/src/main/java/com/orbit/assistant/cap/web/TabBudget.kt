package com.orbit.assistant.cap.web

/**
 * \u8fdb\u7a0b\u91cc\u6240\u6709\u4efb\u52a1\u7684\u7f51\u9875\u6807\u7b7e\u5171\u7528\u7684\u4e0a\u9650(\u5168\u5c40\u81f3\u591a [max] \u4e2a):\u6bcf\u4e2a\u4efb\u52a1\u4e00\u4e2a\u6807\u7b7e\u6c60,\u5404\u6c60\u4f5c\u4e3a [Member] \u52a0\u5165\u3002
 * \u300c\u6700\u8fd1\u7528\u8fc7\u300d\u7528\u8fd9\u91cc\u7684\u540c\u4e00\u4e2a\u949f,\u8de8\u4efb\u52a1\u4e5f\u6bd4\u5f97\u51fa\u8c01\u6700\u4e45\u6ca1\u7528\u3002\u6210\u5458\u7684\u65b9\u6cd5\u90fd\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u8c03\u3002
 */
class TabBudget(val max: Int = DEFAULT_MAX) {
    interface Member {
        fun tabCount(): Int
        /** \u6700\u4e45\u6ca1\u7528\u3001\u53ef\u4ee5\u5173\u6389\u7684\u6807\u7b7e(\u7f16\u53f7, \u6700\u8fd1\u7528\u8fc7\u7684\u65f6\u523b);\u9501\u4f4f\u7684(\u63a5\u7ba1\u4e2d)\u548c [except] \u4e0d\u7b97\u3002\u6ca1\u6709\u4e3a null\u3002 */
        fun oldestSpare(except: String?): Pair<String, Long>?
        /** \u56e0\u4e3a\u5168\u5c40\u4e0a\u9650\u5173\u6389\u5b83(\u53d1\u300climit\u300d\u4e8b\u4ef6)\u3002 */
        fun evictForBudget(tabId: String)
    }

    private val members = mutableListOf<Member>()
    private var clock = 0L

    @Synchronized fun tick(): Long = ++clock

    @Synchronized fun join(m: Member) {
        if (members.none { it === m }) members += m
    }

    @Synchronized fun leave(m: Member) {
        members.removeAll { it === m }
    }

    fun total(): Int = snapshot().sumOf { it.tabCount() }

    fun full(): Boolean = total() >= max

    /** \u5173\u6389\u6240\u6709\u4efb\u52a1\u91cc\u6700\u4e45\u6ca1\u7528\u3001\u53ef\u4ee5\u5173\u7684\u90a3\u4e2a\u6807\u7b7e;\u6ca1\u6709\u53ef\u5173\u7684\u8fd4\u56de false\u3002 */
    fun evictOldest(except: String?): Boolean {
        val victim = snapshot().mapNotNull { m -> m.oldestSpare(except)?.let { m to it } }.minByOrNull { it.second.second } ?: return false
        victim.first.evictForBudget(victim.second.first)
        return true
    }

    @Synchronized private fun snapshot() = members.toList()

    companion object {
        const val DEFAULT_MAX = 8
    }
}
