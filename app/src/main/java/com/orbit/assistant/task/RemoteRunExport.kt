package com.orbit.assistant.task

import com.orbit.assistant.core.remote.RunExportLookup
import com.orbit.assistant.core.remote.RunExportRecord
import com.orbit.assistant.core.remote.RunExportSource
import com.orbit.assistant.core.remote.RunRecordExport
import com.orbit.assistant.core.remote.RemoteTask
import com.orbit.assistant.record.RunStore

/** \u7535\u8111\u4efb\u52a1\u7f16\u53f7\u548c\u5b83\u7684\u8fd0\u884c\u8bb0\u5f55\u600e\u4e48\u5bf9\u4e0a\u3002\u53ea\u8ba4 [RemoteTaskHub] \u91cc\u767b\u8bb0\u8fc7\u7684\u4efb\u52a1\u3002 */
interface RemoteRunIndex {
    fun scopeIndex(owner: String): RemoteRunIndex = this
    fun task(id: String): RemoteTask?
    /** \u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7;\u8fd8\u6ca1\u5f00\u8bb0\u5f55\u65f6\u4e3a null\u3002\u8fdb\u884c\u4e2d\u7684\u4efb\u52a1\u4e5f\u4f1a\u4ece\u8fd8\u6d3b\u7740\u7684\u90a3\u6b21\u8fd0\u884c\u4e0a\u53d6\u3002 */
    fun rememberedRunId(taskId: String): String?
    /** \u8fd9\u6761\u8fd0\u884c\u8bb0\u5f55\u5c5e\u4e8e\u54ea\u4e2a\u7535\u8111\u4efb\u52a1;\u6536\u4ef6\u91cc\u6ca1\u6709\u5bf9\u5e94,\u6216\u5bf9\u8bdd\u5df2\u5220,\u4e3a null\u3002 */
    fun taskForRun(runId: String): RemoteTask?
}

/**
 * \u7ed9\u4efb\u52a1 API \u7684\u8fd0\u884c\u8bb0\u5f55\u51fa\u53e3:\u6309\u4efb\u52a1\u7f16\u53f7\u6216\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7\u8bfb [RunStore] \u91cc\u5df2\u7ecf\u843d\u76d8\u7684 run.json \u548c events.jsonl\u3002
 * \u624b\u673a\u4e0a\u53d1\u8d77\u7684\u8fd0\u884c\u4e0d\u5bfc\u51fa\u3002\u4e0d\u8bfb\u622a\u56fe\u6587\u4ef6\u3002
 */
class RemoteRunExport(
    private val index: RemoteRunIndex,
    private val store: () -> RunStore,
) : RunExportSource {
    override fun scope(owner: String): RunExportSource = RemoteRunExport(index.scopeIndex(owner), store)

    override fun load(id: String): RunExportLookup {
        val clean = id.trim()
        if (clean.isEmpty()) return RunExportLookup.Missing
        index.task(clean)?.let { return forTask(it) }
        if (!RunRecordExport.RUN_ID.matches(clean)) return RunExportLookup.Missing
        val runs = store()
        val summary = runs.summary(clean) ?: return RunExportLookup.Missing
        val known = index.taskForRun(clean) ?: return RunExportLookup.Missing
        // origin \u53ea\u662f\u8fd0\u884c\u5143\u6570\u636e,\u7edd\u4e0d\u662f\u6240\u6709\u6743\u7d22\u5f15;\u7d22\u5f15\u7f3a\u5931\u65f6\u4e00\u5f8b\u4e0d\u53ef\u5bfc\u51fa\u3002
        return RunExportLookup.Found(RunExportRecord(known.id, known.conversation, clean, summary, runs.events(clean)))
    }

    private fun forTask(task: RemoteTask): RunExportLookup {
        val runId = index.rememberedRunId(task.id)
            ?: return RunExportLookup.Found(RunExportRecord(task.id, task.conversation, null, null, emptyList()))
        val runs = store()
        val summary = runs.summary(runId) ?: return RunExportLookup.Gone(task.id, runId)
        return RunExportLookup.Found(RunExportRecord(task.id, task.conversation, runId, summary, runs.events(runId)))
    }
}
