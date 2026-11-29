package com.orbit.assistant.core.frontdesk

/** \u524d\u53f0\u6d3e\u51fa\u53bb\u7684\u4e00\u4ef6\u4efb\u52a1:[words] \u662f\u6d3e\u5355\u65f6\u7684\u7528\u6237\u539f\u8bdd,[at] \u662f\u6d3e\u5355\u65f6\u523b\u3002 */
data class DeskTaskEntry(val taskId: String, val title: String, val words: String, val at: Long)

/** \u8fd9\u6b21\u5bf9\u8bdd\u91cc\u524d\u53f0\u6d3e\u8fc7\u7684\u4efb\u52a1,\u6309\u6d3e\u5355\u5148\u540e;\u9632\u91cd\u590d\u6d3e\u5355\u3001\u6838\u5bf9\u4efb\u52a1\u7f16\u53f7\u90fd\u770b\u5b83\u3002\u7ebf\u7a0b\u5b89\u5168\u3002 */
class DeskLedger {
    /** \u6bcf\u4ef6\u548c\u5b83\u7684\u67e5\u91cd\u952e(\u524d\u53f0\u8981\u7684\u662f\u54ea\u4ef6;\u9ed8\u8ba4\u5c31\u662f\u539f\u8bdd)\u3002 */
    private val entries = mutableListOf<Pair<DeskTaskEntry, String>>()

    @Synchronized
    fun add(entry: DeskTaskEntry, asked: String = entry.words) {
        entries += entry to asked.trim()
    }

    @Synchronized
    fun all(): List<DeskTaskEntry> = entries.map { it.first }

    @Synchronized
    fun get(taskId: String): DeskTaskEntry? = entries.firstOrNull { it.first.taskId == taskId }?.first

    /** [since] \u53ca\u4e4b\u540e\u6d3e\u8fc7\u7684\u3001\u67e5\u91cd\u952e\u76f8\u540c(\u5ffd\u7565\u9996\u5c3e\u7a7a\u767d)\u7684\u6700\u8fd1\u4e00\u4ef6;\u6ca1\u6709\u65f6\u4e3a null\u3002 */
    @Synchronized
    fun find(asked: String, since: Long): DeskTaskEntry? {
        val key = asked.trim()
        return entries.lastOrNull { (entry, k) -> entry.at >= since && k == key }?.first
    }
}
