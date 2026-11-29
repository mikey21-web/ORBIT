package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.TaskState

/**
 * \u54ea\u4e9b\u4efb\u52a1\u4e8b\u4ef6\u524d\u53f0\u8981\u4e3b\u52a8\u8bf4:\u5f00\u59cb\u3001\u6392\u961f\u3001\u8981\u7528\u6237\u56de\u7b54\u6216\u52a8\u624b\u3001\u6536\u5c3e\u4e00\u5f8b\u8bf4;\u7528\u6237\u81ea\u5df1\u53d6\u6d88\u7684\u4e0d\u8bf4;
 * \u8fdb\u5ea6\u5728\u540c\u4e00\u4efb\u52a1\u4e0a\u6b21\u6c47\u62a5\u540e [progressQuietMs] \u5185\u4e0d\u8bf4,\u514d\u5f97\u4e00\u76f4\u5ff5\u53e8;\u7528\u6237\u95ee\u8d77\u8fdb\u5c55\u65f6\u524d\u53f0\u7167\u4efb\u52a1\u677f\u7b54,\u4e0d\u9760\u8fd9\u91cc\u653e\u884c\u3002
 * [shouldReport] \u8fd4\u56de true \u5373\u89c6\u4e3a\u8fd9\u6b21\u5df2\u6c47\u62a5,\u4ece\u8fd9\u4e00\u523b\u91cd\u65b0\u8ba1\u65f6\u3002
 */
class ReportPolicy(private val clock: () -> Long, private val progressQuietMs: Long = 90_000) {
    private val lastReportAt = HashMap<String, Long>()

    @Synchronized
    fun shouldReport(event: DeskEvent): Boolean {
        val report = when (event) {
            // \u548c saysEnding \u4e00\u81f4:\u7528\u6237\u81ea\u5df1\u53d6\u6d88\u7684\u4e0d\u8bf4
            is DeskEvent.Cancelled -> false
            is DeskEvent.Progress -> quietPassed(event.taskId)
            else -> true
        }
        when (event) {
            is DeskEvent.Succeeded, is DeskEvent.Failed, is DeskEvent.Cancelled -> forget(event.taskId)
            else -> if (report) lastReportAt[event.taskId] = clock()
        }
        return report
    }

    private fun quietPassed(taskId: String): Boolean {
        val last = lastReportAt[taskId] ?: return true
        return clock() - last >= progressQuietMs
    }

    /** \u6536\u5c3e\u4e86\u7684\u4efb\u52a1\u4e0d\u4f1a\u518d\u6709\u8fdb\u5ea6,\u8bb0\u5f55\u6e05\u6389\u3002 */
    private fun forget(taskId: String) {
        lastReportAt -= taskId
    }

    companion object {
        /**
         * \u6ca1\u6709\u5165\u53e3\u63a5\u7740(\u6ca1\u4eba\u5728\u770b\u8fd9\u6761\u4f1a\u8bdd)\u3001\u6c47\u62a5\u53ea\u80fd\u8d70\u515c\u5e95\u65f6,\u8fd9\u4e00\u6761\u8981\u4e0d\u8981\u53d1\u6210\u901a\u77e5:\u6536\u5c3e\u4e86\u7684\u3001\u524d\u7f6e\u6761\u4ef6\u4e0d\u6ee1\u8db3\u7684\u53d1;
         * \u5f00\u59cb\u3001\u6392\u961f\u3001\u8fdb\u5ea6\u4e0d\u53d1,\u4e0d\u6253\u6270\u7528\u6237(\u4f1a\u8bdd\u91cc\u5199\u54ea\u4e9b\u884c\u7531\u515c\u5e95\u81ea\u5df1\u5b9a)\u3002\u8981\u7528\u6237\u56de\u7b54\u3001\u786e\u8ba4\u3001\u63a5\u7ba1\u7684\u4e5f\u53ea\u5199\u56de\u4f1a\u8bdd:\u4efb\u52a1\u81ea\u5df1\u4f1a\u53d1\u90a3\u6761\u5e26\u56de\u590d\u6846\u548c
         * \u786e\u8ba4\u3001\u63a5\u7ba1\u6309\u94ae\u7684\u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u901a\u77e5,\u524d\u53f0\u518d\u53d1\u5c31\u662f\u540c\u4e00\u4ef6\u4e8b\u4e24\u6761;\u524d\u7f6e\u6761\u4ef6\u4efb\u52a1\u4e0d\u53e6\u53d1\u63d0\u9192,\u6240\u4ee5\u7531\u524d\u53f0\u53d1\u3002
         */
        fun notifies(event: DeskEvent): Boolean = when (event) {
            is DeskEvent.Started, is DeskEvent.Queued, is DeskEvent.Progress -> false
            is DeskEvent.NeedsAnswer -> false
            is DeskEvent.NeedsAction -> event.kind == ActionKind.Prerequisite
            is DeskEvent.Succeeded, is DeskEvent.Failed, is DeskEvent.Cancelled -> true
        }

        /** \u524d\u53f0\u8ddf\u7740\u7684\u4efb\u52a1\u4ee5 [end] \u6536\u5c3e\u65f6,\u524d\u53f0\u4f1a\u4e0d\u4f1a\u628a\u8fd9\u4e2a\u7ed3\u5c40\u8bf4\u51fa\u6765:\u7528\u6237\u81ea\u5df1\u53d6\u6d88\u7684\u4e0d\u8bf4,\u5176\u4f59\u90fd\u8bf4(\u548c [shouldReport] \u4e00\u81f4)\u3002 */
        fun saysEnding(end: TaskState.Terminal): Boolean = end != TaskState.Cancelled
    }
}
