package com.orbit.assistant.cap.phone.shell

/**
 * \u4e3b\u5c4f(0 \u53f7\u5c4f)\u4e0a\u300c\u5192\u5230\u6700\u4e0a\u9762\u300d\u7684\u4efb\u52a1\u7684\u8bb0\u5f55,\u5185\u7f6e\u52a9\u624b\u6bcf\u770b\u4e00\u6b21\u4efb\u52a1\u5217\u8868\u5c31\u5582\u4e00\u6b21([scan])\u3002
 * \u53ea\u8bb0\u4e8b\u5b9e,\u4e0d\u5224\u662f\u4e0d\u662f Agent \u7684\u52a8\u4f5c\u5f15\u8d77\u7684(\u90a3\u5728 Orbit \u4e00\u4fa7,\u89c1 MainScreenSpill):
 * \u4e3b\u5c4f\u6700\u4e0a\u9762\u6362\u4e86\u4e00\u4e2a\u4efb\u52a1\u8bb0\u4e00\u6761;\u8fd8\u662f\u90a3\u4e2a\u4efb\u52a1\u3001\u4f46\u5b83\u6700\u4e0a\u9762\u7684\u9875\u9762\u6362\u4e86\u4e5f\u8bb0\u4e00\u6761([Arrival.sameTask])\u3002
 * \u6bcf\u6761\u5e26\u4e0a\u8fd9\u4e2a\u4efb\u52a1\u4e0a\u4e00\u6b21\u88ab\u770b\u5230\u65f6\u5728\u54ea\u5757\u5c4f([Arrival.from],\u4e4b\u524d\u6ca1\u89c1\u8fc7\u4e3a [NEW]),\u4ece\u522b\u7684\u5c4f\u632a\u8fc7\u6765\u7684(\u63a5\u7ba1)\u636e\u6b64\u8ba4\u51fa\u3002
 * \u7eaf\u903b\u8f91,\u65f6\u949f\u7531\u8c03\u7528\u65b9\u7ed9\u3002
 */
internal class MainScreenLog(private val keepMs: Long = KEEP_MS) {
    /** \u770b\u5230\u7684\u4e00\u4e2a\u4efb\u52a1:[topActivity] \u662f\u5b83\u6700\u4e0a\u9762\u9875\u9762\u7684\u5b8c\u6574\u7c7b\u540d,[standard] \u662f\u666e\u901a App \u7684\u9875\u9762(\u4e0d\u662f\u684c\u9762\u3001\u6700\u8fd1\u4efb\u52a1\u3001\u52a9\u7406\u4e00\u7c7b)\u3002 */
    data class Task(
        val taskId: Int,
        val displayId: Int,
        val packageName: String?,
        val userId: Int,
        val topActivity: String?,
        val standard: Boolean = true,
    )

    data class Arrival(
        val taskId: Int,
        val packageName: String?,
        val userId: Int,
        val at: Long,
        val from: Int,
        val sameTask: Boolean,
        val standard: Boolean,
        val topActivity: String? = null,
    )

    private var top: Task? = null
    private var displays: Map<Int, Int> = emptyMap()
    private val arrivals = ArrayDeque<Arrival>()

    /**
     * \u5582\u4e00\u6b21\u4efb\u52a1\u5217\u8868([tasks]:\u6240\u6709\u5c4f\u4e0a\u7684\u4efb\u52a1,\u6309\u6700\u8fd1\u4f7f\u7528\u6392,\u548c\u7cfb\u7edf getTasks \u7684\u987a\u5e8f\u4e00\u6837)\u3002
     * [record] \u4e3a false \u65f6\u53ea\u8bb0\u4e0b\u6b64\u523b\u7684\u6837\u5b50\u5f53\u5e95,\u4e0d\u8bb0\u5192\u51fa\u6765\u7684(\u6ca1\u76ef\u7740\u7684\u8fd9\u6bb5\u65f6\u95f4\u91cc\u6362\u7684,\u8bf4\u4e0d\u6e05\u662f\u4ec0\u4e48\u65f6\u5019)\u3002
     */
    fun scan(tasks: List<Task>, now: Long, record: Boolean) {
        val mainTop = tasks.firstOrNull { it.displayId == MAIN }
        val last = top
        if (record && mainTop != null && last != null) {
            when {
                mainTop.taskId != last.taskId -> add(mainTop, now, displays[mainTop.taskId] ?: NEW, sameTask = false)
                mainTop.topActivity != last.topActivity -> add(mainTop, now, MAIN, sameTask = true)
            }
        }
        top = mainTop
        displays = tasks.associate { it.taskId to it.displayId }
        while (arrivals.isNotEmpty() && now - arrivals.first().at > keepMs) arrivals.removeFirst()
    }

    private fun add(t: Task, now: Long, from: Int, sameTask: Boolean) {
        arrivals.addLast(Arrival(t.taskId, t.packageName, t.userId, now, from, sameTask, t.standard, t.topActivity))
    }

    /** \u4e3b\u5c4f\u6b64\u523b\u6700\u4e0a\u9762\u7684\u4efb\u52a1;\u8fd8\u6ca1\u770b\u8fc7\u6216\u4e3b\u5c4f\u6ca1\u6709\u4efb\u52a1\u4e3a -1\u3002 */
    val topTaskId: Int get() = top?.taskId ?: -1

    /** [since](\u542b)\u4e4b\u540e\u7684\u8bb0\u5f55,\u5148\u540e\u6392\u3002 */
    fun since(since: Long): List<Arrival> = arrivals.filter { it.at >= since }

    /** \u8fd9\u4e2a\u4efb\u52a1\u6700\u8fd1\u4e00\u6b21\u88ab\u770b\u5230\u65f6\u5728\u54ea\u5757\u5c4f;\u4e0d\u5728\u4e86\u4e3a -1\u3002 */
    fun displayOf(taskId: Int): Int = displays[taskId] ?: -1

    companion object {
        const val MAIN = 0
        const val NEW = -1
        const val KEEP_MS = 60_000L
    }
}
