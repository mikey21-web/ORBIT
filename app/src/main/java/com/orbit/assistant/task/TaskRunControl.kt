package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.core.action.ConfirmChoice
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.ChildAgentRunner
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.InputReceipt
import com.orbit.assistant.core.run.RunInbox
import com.orbit.assistant.core.run.RunInput
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * \u4e00\u4e2a\u4efb\u52a1\u7684\u751f\u547d\u5468\u671f\u63a7\u5236\u4e0e\u7528\u6237\u4ea4\u4e92(\u53d6\u6d88\u3001\u63a5\u7ba1\u3001\u95ee\u7b54\u3001\u786e\u8ba4\u3001\u6536\u5c3e)\u3002\u539f TaskRun \u91cc\u7684\u5bf9\u5e94\u51fd\u6570\u6574\u4f53\u642c\u5230\u8fd9\u91cc\u3002
 * \u9700\u8981\u8bfb/\u5199\u7684 TaskRun \u77ac\u65f6\u5b57\u6bb5\u7ecf lambda \u6ce8\u5165\u3002
 */
internal class TaskRunControl(
    private val service: TaskService,
    private val conversationId: String,
    private val scope: CoroutineScope,
    private val state: TaskRunState,
    private val inbox: RunInbox,
    private val loop: () -> AgentLoop?,
    private val gate: () -> TaskGate?,
    private val takeover: () -> Takeover?,
    private val children: () -> ChildAgentRunner?,
    private val job: () -> Job?,
    private val cancelRequested: () -> Boolean,
    private val setCancelRequested: (Boolean) -> Unit,
    private val shownRef: () -> Boolean,
    private val publish: (TaskState) -> Unit,
    private val key: String,
    private val setStopPressed: (Boolean) -> Unit,
) {
    fun cancel() {
        setStopPressed(true)
        children()?.cancelAll(RunId(key))
        val running = loop()
        val t = takeover()
        when {
            t != null -> scope.launch { t.cancel() }
            running != null -> inbox.cancel()
            else -> {
                // \u521a\u4ece\u961f\u91cc\u653e\u51fa\u6765\u3001\u534f\u7a0b\u8fd8\u6ca1\u6302\u4e0a\u65f6\u70b9\u7684\u53d6\u6d88:\u6302\u4e0a\u65f6\u7acb\u5373\u53d6\u6d88
                setCancelRequested(true)
                job()?.cancel()
            }
        }
    }

    fun resume() {
        val g = gate() ?: return
        val wasOnPage = g.userOnPagePending
        g.resume()
        // \u7528\u6237\u5728\u9875\u9762\u4e0a\u64cd\u4f5c\u7684\u90a3\u79cd\u6682\u505c:\u5faa\u73af\u53ef\u80fd\u8fd8\u6ca1\u8d70\u5230\u5173\u5361(\u8fd8\u5728\u60f3),\u6309\u5b83\u6b64\u523b\u7684\u72b6\u6001\u91cd\u65b0\u663e\u793a,\u4e0d\u518d\u5199\u7740\u6682\u505c
        if (wasOnPage) loop()?.state?.value?.takeIf { it is TaskState.Running }?.let(publish)
    }

    fun takeOver(waitKey: Int?) { takeover()?.let { t -> scope.launch { t.handOver(waitKey) } } }
    fun handBack(waitKey: Int?) { takeover()?.let { t -> scope.launch { t.handBack(waitKey) } } }
    fun finishedMyself(waitKey: Int?) { takeover()?.let { t -> scope.launch { t.finishedMyself(waitKey) } } }
    fun skip(waitKey: Int?) { takeover()?.let { t -> scope.launch { t.skip(waitKey) } } }
    fun putAside(waitKey: Int?) { takeover()?.let { t -> scope.launch { t.putAside(waitKey) } } }

    /** \u56de\u7b54\u63d0\u95ee;\u5df2\u7ecf\u4e0d\u5728\u7b49(\u8d85\u65f6\u540e\u624d\u7b54\u3001\u5df2\u7b54\u8fc7)\u65f6\u8c03 [tooLate] \u544a\u8bc9\u7528\u6237\u8fd9\u6761\u56de\u7b54\u6ca1\u7528\u4e0a\u3002 */
    fun answer(text: String, tooLate: () -> Unit) {
        if (loop() == null) return
        if (state._state.value is TaskState.WaitingInput) scope.launch {
            if (inbox.send(RunInput.Answer(text)) != InputReceipt.Accepted) tooLate()
        }
        else tooLate()
    }

    /** \u6e20\u9053\u5df2\u7ecf\u6838\u5bf9\u8fc7\u63d0\u95ee\u7f16\u53f7\uff1b\u4ecd\u7531\u540c\u4e00\u4e2a\u6536\u4ef6\u7bb1\u56de\u7b54\uff0c\u907f\u514d\u7ed5\u8fc7\u8fd0\u884c\u751f\u547d\u5468\u671f\u3002 */
    suspend fun answerFromChannel(text: String, askId: String): Boolean =
        inbox.send(RunInput.Answer(text, askId)) == InputReceipt.Accepted

    /** \u65b0\u6307\u4ee4\u53d6\u4ee3\u5c1a\u672a\u56de\u7b54\u7684\u666e\u901a\u63d0\u95ee\uff1b\u65e7\u4efb\u52a1\u6309\u53d6\u6d88\u6536\u5c3e\uff0c\u6392\u961f\u7684\u65b0\u6307\u4ee4\u968f\u540e\u6267\u884c\u3002 */
    fun cancelAsk(askId: String): Boolean = loop()?.cancelInput(askId) == true

    val activeAsk: Delivery.Ask? get() = loop()?.activeAsk

    /** \u901a\u77e5\u548c\u5361\u7247\u7684\u6309\u94ae\u90fd\u5e26\u7740\u5b83\u6240\u5c5e\u7684\u7533\u62a5 [key];\u70b9\u5728\u5df2\u7ecf\u6362\u6389\u7684\u65e7\u901a\u77e5\u3001\u65e7\u5361\u7247\u4e0a\u4e0d\u7b97\u6570\u3002 */
    fun confirm(choice: ConfirmChoice, key: Int?) {
        val running = loop()
        val waiting = state._state.value as? TaskState.WaitingConfirmation
        if (running != null && waiting != null && key == ConfirmationNotifier.requestKey(waiting)) {
            scope.launch { inbox.send(RunInput.Confirm(choice)) }
        }
    }

    /**
     * \u4efb\u52a1\u7684\u7ec8\u6001:[execute] \u6536\u5c3e\u4e4b\u540e\u624d\u5199,\u4e0d\u7ecf [publish]\u3002\u4e0d\u8bba\u663e\u793a\u7684\u662f\u4e0d\u662f\u81ea\u5df1,\u90fd\u5148\u628a\u672c\u6b21\u7684\u8fd0\u884c\u7f16\u53f7\u8bb0\u5230
     * \u81ea\u5df1\u5bf9\u8bdd\u540d\u4e0b([TaskService.endedRunIds]),\u754c\u9762\u6536\u5230\u7ed3\u675f\u72b6\u6001\u65f6\u6309\u5bf9\u8bdd\u53d6;\u663e\u793a\u4e2d\u65f6\u4e5f\u5199 [TaskService.endedRunId]\u3002
     */
    fun end(end: TaskState) = synchronized(service.taskState.shownLock) {
        service.taskState._endedRunIds.value = service.taskState._endedRunIds.value + (conversationId to state._runId.value)
        if (shownRef()) service.taskState._endedRunId.value = state._runId.value
        state.setState(end)
    }

    /** \u8d85\u51fa\u5e76\u884c\u4e0a\u9650\u5728\u6392\u961f;\u653e\u51fa\u6765\u5f00\u8dd1\u65f6 [dequeue]\u3002 */
    fun queue(position: Int) { state.setState(TaskState.Held(GateReason.queued(trPlural(R.plurals.queue_ahead, position)))) }
    fun dequeue() { state.setState(TaskState.Running(0, TaskService.PREPARING)) }

    /** \u7f51\u9875\u63a5\u7ba1\u754c\u9762\u9876\u90e8\u7684\u8bf4\u660e:\u63a5\u7ba1\u539f\u56e0\u7684\u8bdd,\u4ed8\u6b3e\u65f6\u518d\u5e26\u4e0a\u5546\u54c1\u3001\u91d1\u989d\u3001\u5730\u5740\u3002 */
    fun takeoverMessage(state: TaskState): String? {
        val w = state as? TaskState.WaitingTakeover ?: return null
        return listOfNotNull(
            w.message.takeIf { it.isNotBlank() },
            w.item?.let { tr(R.string.payment_item, it) },
            w.amount?.let { tr(R.string.payment_amount, it) },
            w.address?.let { tr(R.string.payment_address, it) },
        ).joinToString("\n").ifEmpty { null }
    }
}
