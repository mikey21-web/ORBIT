package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.agent.Conversation
import com.orbit.assistant.core.agent.RunProgress
import com.orbit.assistant.core.agent.StopSummary
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.task.TaskGate
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import kotlinx.coroutines.flow.map
import com.orbit.assistant.settings.ui.StatusCopy

/** \u628a\u4efb\u52a1\u72b6\u6001\u548c\u8fd0\u884c\u4e8b\u4ef6\u6298\u6210\u804a\u5929\u5361\u7247\u4e0a\u7684\u4e00\u95ee\u4e00\u7b54(\u7eaf\u51fd\u6570)\u3002 */
internal object ChatReduce {
    internal fun TaskState.active() = when (this) {
        TaskState.Idle, is TaskState.Succeeded, is TaskState.Failed, TaskState.Cancelled -> false
        else -> true
    }

    internal fun ExchangeStatus.active() = when (this) {
        is ExchangeStatus.Done, is ExchangeStatus.Failed, is ExchangeStatus.Cancelled -> false
        else -> true
    }

    internal fun ExchangeStatus.needsUser() =
        this is ExchangeStatus.NeedsTakeover || this is ExchangeStatus.NeedsInput || this is ExchangeStatus.Paused ||
            this is ExchangeStatus.NeedsConfirmation

    internal fun reduce(ex: Exchange, s: TaskState, appLabel: (String) -> String = { it }, toolLabel: (String) -> String = { it }): Exchange =
        state(ex, s, appLabel).let {
            it.copy(steps = rows(it, toolLabel, appLabel), stepActions = actionsOf(it.activities, appLabel, toolLabel))
        }

    /** \u6309\u6b65\u53f7\u5f52\u597d\u7684\u52a8\u4f5c\u660e\u7ec6:\u70b9\u5f00\u4e00\u6b65\u65f6\u5217\u51fa\u6765\u3002 */
    internal fun actionsOf(activities: List<RunEvent.Activity>, appLabel: (String) -> String, toolLabel: (String) -> String) =
        activities.groupBy { it.step }.mapValues { (_, list) ->
            // \u7528\u5de5\u5177\u7684\u754c\u9762\u8bf4\u6cd5(\u548c\u8fd0\u884c\u8fc7\u7a0b\u9875\u540c\u4e00\u4efd),\u4e0d\u628a\u5de5\u5177\u540d\u9732\u7ed9\u7528\u6237;\u7ecf MCP \u7684\u8c03\u7528\u8bf4\u8fde\u63a5\u5668\u540d
            list.map { a ->
                val label = a.mcpConnector?.let(StatusCopy::calledMcp) ?: toolLabel(a.label)
                StepAction(label, a.target?.let { where(it, appLabel) }, a.effect, a.failed)
            }
        }

    /**
     * \u6b63\u5728\u529e\u7684\u4e00\u4ef6\u4e8b\u6b64\u523b\u8981\u4f60\u52a8\u624b\u7684\u90a3\u5f20\u5361\u7247(\u63a5\u7ba1\u3001\u540c\u610f\u4e00\u6b21\u3001\u8981\u4f60\u5148\u529e\u597d\u4e00\u4ef6\u4e8b),\u548c\u804a\u5929\u9875\u4e00\u95ee\u4e00\u7b54\u91cc\u7684\u540c\u4e00\u79cd;
     * \u4e0d\u662f\u8fd9\u51e0\u79cd(\u5305\u62ec\u6392\u961f\u3001\u9501\u5c4f\u81ea\u52a8\u7ee7\u7eed)\u4e3a null\u3002\u4e3b\u804a\u5929\u7684\u95ee\u9898\u5361\u7528\u5b83,\u6309\u94ae\u76f4\u63a5\u4f5c\u7528\u4e8e\u90a3\u4e00\u4ef6\u3002
     */
    internal fun needStatus(s: TaskState, appLabel: (String) -> String): ExchangeStatus? = when (s) {
        is TaskState.WaitingTakeover -> ExchangeStatus.NeedsTakeover(s.reason, s.message, s.item, s.amount, s.address)
        is TaskState.WaitingConfirmation -> ExchangeStatus.NeedsConfirmation(
            ConfirmationCopy.title(s.request), ConfirmationCopy.detail(s.request, appLabel(s.request.app)),
            ConfirmationNotifier.requestKey(s),
        )
        is TaskState.Held -> if (s.reason == TaskGate.LOCKED || s.reason.queued) null else ExchangeStatus.Paused(s.reason.why, s.reason.resumable)
        else -> null
    }

    internal fun state(ex: Exchange, s: TaskState, appLabel: (String) -> String): Exchange = when (s) {
        TaskState.Idle -> ex
        is TaskState.Running -> {
            val goals = (s.progress as? RunProgress.Task)?.goals
            // \u6b63\u5728\u8c03 MCP \u5148\u8bf4\u54ea\u4e2a\u8fde\u63a5\u5668,\u76d6\u8fc7\u6a21\u578b\u5199\u7684\u8bdd
            val progress = s.mcpConnector?.let(StatusCopy::callingMcp) ?: s.progress?.takeIf { goals == null }?.let(StatusCopy::progress)
            // \u300c\u5728\u505a\u4ec0\u4e48\u300d\u5148\u7528\u6a21\u578b\u968f\u8c03\u7528\u5199\u7684\u8bdd,\u6ca1\u6709\u518d\u7528\u8c03\u7528\u91cc\u7684\u7528\u610f
            val said = (s.narration ?: s.reason)?.takeIf(String::isNotBlank)
            val waiting = progress == null && s.tool == null && said == null
            ex.copy(
                status = ExchangeStatus.Working, waitingForModel = waiting, draft = s.preview, goals = goals ?: ex.goals,
                line = if (waiting) "" else progress ?: said.orEmpty(),
                notes = if (s.step > 0 && said != null) ex.notes + (s.step to said) else ex.notes,
            )
        }
        // \u7b49\u80fd\u529b\u7684\u524d\u7f6e\u6761\u4ef6:\u9501\u5c4f\u65f6\u81ea\u52a8\u7ee7\u7eed;\u6392\u961f\u7b49\u5f00\u59cb;\u5176\u4f59\u80fd\u70b9\u7ee7\u7eed\u7684\u624d\u7ed9\u7ee7\u7eed
        is TaskState.Held -> ex.copy(
            status = when {
                s.reason == TaskGate.LOCKED -> ExchangeStatus.WaitingUnlock
                s.reason.queued -> ExchangeStatus.Queued(s.reason.why)
                else -> ExchangeStatus.Paused(s.reason.why, s.reason.resumable)
            },
            waitingForModel = false, draft = null,
        )
        is TaskState.WaitingTakeover ->
            ex.copy(status = ExchangeStatus.NeedsTakeover(s.reason, s.message, s.item, s.amount, s.address), waitingForModel = false, draft = null)
        is TaskState.WaitingInput -> ex.copy(status = ExchangeStatus.NeedsInput(s.prompt, s.options), waitingForModel = false, draft = null)
        is TaskState.WaitingConfirmation -> ex.copy(
            waitingForModel = false,
            draft = null,
            status = ExchangeStatus.NeedsConfirmation(
                ConfirmationCopy.title(s.request), ConfirmationCopy.detail(s.request, appLabel(s.request.app)),
                ConfirmationNotifier.requestKey(s),
            ),
        )
        // \u56de\u7b54\u539f\u6837\u663e\u793a(\u4e0d\u518d\u6709\u6a21\u578b\u5199\u7684\u4f9d\u636e\u6bb5);\u6765\u6e90\u7531\u8fd0\u884c\u8bb0\u5f55\u91cc\u4ee3\u7801\u8bb0\u4e0b\u7684\u90a3\u4efd\u7ed9\u51fa
        is TaskState.Succeeded -> ex.copy(status = ExchangeStatus.Done(s.answer.trim(), null, s.verified, s.note, s.unconfirmed, s.reviewed),
            waitingForModel = false, draft = null, line = "")
        is TaskState.Failed -> ex.copy(status = ExchangeStatus.Failed(s.reason), waitingForModel = false, draft = null, line = "")
        TaskState.Cancelled -> ex.copy(status = ExchangeStatus.Cancelled(), waitingForModel = false, draft = null, line = "")
    }

    /**
     * \u6b65\u9aa4\u5217\u8868:\u6bcf\u4ef6\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b\u4e00\u884c\u3002\u8bfb\u53d6\u7c7b\u53ea\u5728\u77e5\u9053\u8bfb\u7684\u662f\u54ea\u91cc\u65f6\u51fa\u73b0,\u8fde\u7740\u8bfb\u540c\u4e00\u5904\u5408\u6210\u4e00\u884c(\u300c\u770b\u4e86\u5fae\u4fe1\u7684\u804a\u5929\u5217\u8868\u300d);
     * \u52a8\u4f5c\u5199\u300c\u70b9\u51fb · \u5fae\u4fe1\u300d,\u90a3\u4e00\u6b65\u6a21\u578b\u5199\u4e86\u8bdd\u5c31\u7528\u5b83\u7684\u8bdd;\u6ca1\u6210\u529f\u53ea\u8bf4\u6ca1\u6210\u529f,\u4e0d\u663e\u793a\u9519\u8bef\u7801\u3002
     * \u6700\u540e\u4e00\u884c\u7684\u72b6\u6001\u8ddf\u7740\u8fd9\u4e00\u95ee\u4e00\u7b54:\u5728\u8dd1\u3001\u7b49\u4f60\u3001\u7ed3\u675f\u3002
     */
    /** \u6ca1\u529e\u6210\u7684\u4e00\u6b65\u4e0b\u9762\u90a3\u884c\u5c0f\u5b57:\u6309\u89c4\u77e9\u6ca1\u6536\u7684\u8bf4\u539f\u56e0,\u5176\u4f59\u8bf4\u300c\u6ca1\u6210\u529f\u300d\u3002 */
    internal fun failedLabel(a: RunEvent.Activity) = ChatCopy.declinedLabel(a.effect) ?: tr(R.string.step_failed)

    internal fun rows(ex: Exchange, toolLabel: (String) -> String, appLabel: (String) -> String): List<StepRow> {
        val out = mutableListOf<StepRow>()
        val said = mutableSetOf<Int>()
        for (a in ex.activities) {
            val where = a.target?.let { where(it, appLabel) }
            val mcp = a.mcpConnector?.let(StatusCopy::calledMcp)
            if (mcp != null) {
                // \u7ecf MCP \u7684\u8c03\u7528\u5355\u5217\u4e00\u884c\u8bf4\u8fde\u63a5\u5668;\u5931\u8d25\u4e5f\u770b\u5f97\u51fa\u662f\u54ea\u4e2a\u8fde\u63a5\u5668
                out += StepRow(a.step, mcp, if (a.failed) failedLabel(a) else "", StepState.Ok)
            } else if (a.kind == "observe") {
                // \u8bfb\u6210\u529f\u4e86\u5374\u4e0d\u77e5\u9053\u8bfb\u7684\u662f\u54ea\u91cc:\u4e0d\u5217;\u6ca1\u8bfb\u6210\u7684\u7167\u6837\u5217\u51fa\u6765
                if (where == null && !a.failed) continue
                val text = if (where == null) toolLabel(a.label)
                    else a.title?.takeIf(String::isNotBlank)?.let { tr(R.string.step_viewed_part, where, it) } ?: tr(R.string.step_viewed, where)
                val subtitle = if (a.failed) failedLabel(a) else ""
                val last = out.lastOrNull()
                if (last?.title != text || last.subtitle != subtitle) out += StepRow(a.step, text, subtitle, StepState.Ok)
            } else {
                val reason = if (said.add(a.step)) ex.notes[a.step].orEmpty() else ""
                val title = listOfNotNull(toolLabel(a.label), where).joinToString(" · ")
                out += StepRow(a.step, title, if (a.failed) failedLabel(a) else "", StepState.Ok, reason)
            }
        }
        if (out.isEmpty()) return out
        val last = when (ex.status) {
            ExchangeStatus.Working -> StepState.Run
            is ExchangeStatus.Done -> StepState.Ok
            is ExchangeStatus.Failed, is ExchangeStatus.Cancelled -> StepState.Dim
            else -> StepState.Wait
        }
        out[out.lastIndex] = out.last().copy(state = last)
        return out
    }

    /** \u6d3b\u52a8\u5bf9\u8c61\u7ed9\u4eba\u770b\u7684\u8bf4\u6cd5:\u5305\u540d\u6362\u6210 App \u540d,\u300c\u7f51\u7ad9 \u57df\u540d\u300d\u53ea\u7559\u57df\u540d\u3002 */
    internal fun where(target: String, appLabel: (String) -> String): String? = when {
        target.isBlank() -> null
        target.startsWith(SITE_PREFIX) -> target.removePrefix(SITE_PREFIX)
        com.orbit.assistant.core.tool.PACKAGE_NAME_RE.matches(target) -> appLabel(target)
        else -> target
    }

    internal fun fromTurn(t: Turn): Exchange {
        // \u524d\u53f0\u5199\u7684\u4e00\u8f6e(\u804a\u5929\u3001\u901a\u8bdd\u91cc\u524d\u53f0\u56de\u7684\u8bdd,\u548c\u5b83\u7684\u6c47\u62a5):\u753b\u6210\u524d\u53f0\u7684\u4e00\u884c,\u6d3e\u51fa\u7684\u4efb\u52a1\u5404\u753b\u4e00\u5f20\u5361\u7247
        if (DeskTurn.isDesk(t)) {
            val status = DeskTurn.failure(t)?.let { ExchangeStatus.Failed(it) } ?: ExchangeStatus.Done(t.outcome, null)
            return Exchange(t.userText, emptyList(), status, live = false, runId = t.runId, deskReply = t.outcome, deskTasks = t.deskTasks,
                callId = t.callId, atMs = t.atMs)
        }
        val status = when (t.status) {
            "succeeded" -> answerParts(t.outcome).let { (a, e) -> ExchangeStatus.Done(a, e) }
            "unverified" -> answerParts(t.outcome).let { (a, e) -> ExchangeStatus.Done(a, e, verified = false, note = t.note, unconfirmed = t.unconfirmed) }
            "cancelled" -> {
                val rawSummary = Conversation.stopSummary(t)
                val summary = rawSummary?.let {
                    StopSummary.localizeCancelledHeader(it, uiLocale().toLanguageTag())
                }
                ExchangeStatus.Cancelled(summary)
            }
            else -> ExchangeStatus.Failed(t.outcome)
        }
        return Exchange(t.userText, emptyList(), status, live = false, runId = t.runId,
            memoryNotes = t.memoryNotes, usedMemory = t.usedMemory, skillNotes = t.skillNotes,
            audios = t.audios,
            photos = t.photos,
            videos = t.videos,
            keptPage = t.keptPage, keptPageClosed = t.keptPageClosed, atMs = t.atMs,
            steers = t.steers.mapIndexed { i, text ->
                SteerNote("turn-$i", text, SteerState.Joined, t.interruptedReplies.getOrNull(i)?.takeIf(String::isNotEmpty),
                    t.finishedReplies.getOrNull(i)?.takeIf(String::isNotEmpty))
            })
    }

    /** \u6d88\u606f\u672b\u5c3e\u6bcf\u4e2a\u9644\u4ef6\u4e00\u884c:\u300c\u9644\u4ef6:/workspace/inbox/<\u540d\u5b57>(<\u5927\u5c0f>)\u300d;[files] \u662f\u590d\u5236\u8fdb\u5de5\u4f5c\u533a\u540e\u7684 (\u8def\u5f84, \u5b57\u8282\u6570)\u3002 */
    internal fun withAttachments(text: String, files: List<Pair<String, Long>>): String =
        AttachmentLines.composeBytes(text, files)

    fun sizeLabel(bytes: Long): String = AttachmentLines.sizeLabel(bytes)
}
