package com.orbit.assistant.workflow

import com.orbit.assistant.core.run.PauseFlag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Android adapter only starts an intent; TaskService owns execution and calls complete.
 * \u7528\u6237\u6682\u505c\u4e86 Orbit([paused]):\u5f00\u59cb\u3001\u7ee7\u7eed\u3001\u786e\u8ba4\u90fd\u62d2\u7edd([WorkflowProblem.Paused]);
 * \u5df2\u5728\u8fdb\u884c\u7684\u6d41\u7a0b\u5230\u4e86\u8981\u6d3e\u4e0b\u4e00\u6b65\u65f6\u4e0d\u6d3e:\u505c\u5728\u300c\u5df2\u6682\u505c\u300d(\u5df2\u8ba4\u9886\u5f85\u6d3e\u7684\u90a3\u4e00\u6b65\u8bb0\u5931\u8d25 [PauseFlag.REASON]\u3001\u505c\u5728\u5f85\u786e\u8ba4),
 * \u6062\u590d\u540e\u7531\u7528\u6237\u70b9\u7ee7\u7eed,\u4e0d\u81ea\u52a8\u63a5\u7740\u8dd1\u3002
 */
class WorkflowRuntime(
    val store: WorkflowStore,
    private val paused: PauseFlag = PauseFlag.Never,
    private val launch: (WorkflowDispatch) -> Unit,
) {
    private data class Completion(val id: String, val successful: Boolean, val result: String, val problem: String)
    private val pending = linkedMapOf<String, Completion>()
    private val _saveError = MutableStateFlow(false)
    val saveError = _saveError.asStateFlow()

    @Synchronized fun start(template: WorkflowTemplate, input: String): String {
        refuseWhilePaused()
        val run = store.start(template.id, template.revision, input)
        advanceOrReport(run.id)
        return run.id
    }
    @Synchronized fun resume(id: String) { refuseWhilePaused(); store.resume(id); advanceOrReport(id) }
    @Synchronized fun resolve(id: String, attemptId: String, result: String?) {
        refuseWhilePaused()
        store.resolve(id, attemptId, result)
        advanceOrReport(id)
    }
    @Synchronized fun complete(id: String, successful: Boolean, result: String, problem: String = "") {
        pending[id] = Completion(id, successful, result, problem)
        retrySave()
    }
    @Synchronized fun retrySave() {
        try {
            store.load()
            pending.values.toList().forEach { value ->
                val runId = store.finish(value.id, value.successful, value.result, value.problem)
                pending.remove(value.id)
                if (runId != null) advance(runId)
            }
            store.data.value.runs.filter { it.phase == WorkflowPhase.Active && it.current == null }.forEach { advance(it.id) }
            _saveError.value = false
        } catch (_: Exception) { _saveError.value = true }
    }
    private fun advanceOrReport(id: String) {
        try { advance(id) } catch (_: WorkflowException) { _saveError.value = true }
    }
    private fun refuseWhilePaused() { if (paused.paused()) throw WorkflowException(WorkflowProblem.Paused) }
    /** \u7528\u6237\u521a\u6682\u505c\u4e86 Orbit:\u8fd8\u6ca1\u6d3e\u51fa\u4e0b\u4e00\u6b65\u7684\u6d41\u7a0b\u90fd\u505c\u4e0b(\u89c1 [advance]);\u6b63\u5728\u8dd1\u7684\u90a3\u4e00\u6b65\u968f\u4efb\u52a1\u88ab\u53d6\u6d88\u800c\u7ed3\u675f\u3002 */
    @Synchronized fun haltForPause() {
        try {
            store.load()
            store.data.value.runs.filter { it.phase == WorkflowPhase.Active }.forEach { advance(it.id) }
        } catch (_: Exception) { _saveError.value = true }
    }
    private fun advance(id: String) {
        if (paused.paused()) {
            // \u5df2\u8ba4\u9886\u5f85\u6d3e\u7684\u90a3\u4e00\u6b65\u8bb0\u5931\u8d25,\u6d41\u7a0b\u505c\u5728\u5f85\u786e\u8ba4;\u8fd8\u6ca1\u5230\u4e0b\u4e00\u6b65\u7684\u76f4\u63a5\u505c\u5728\u300c\u5df2\u6682\u505c\u300d\u3002\u6062\u590d\u540e\u90fd\u7531\u7528\u6237\u70b9\u7ee7\u7eed
            val pending = store.pendingDispatch(id)
            if (pending != null) store.finish(pending.attemptId, false, "", PauseFlag.REASON) else store.pause(id)
            return
        }
        val next = store.pendingDispatch(id) ?: store.prepare(id) ?: return
        try { launch(next) }
        catch (_: Exception) {
            pending[next.attemptId] = Completion(next.attemptId, false, "", "start_failed")
            store.finish(next.attemptId, false, "", "start_failed")
            pending.remove(next.attemptId)
        }
    }
}
