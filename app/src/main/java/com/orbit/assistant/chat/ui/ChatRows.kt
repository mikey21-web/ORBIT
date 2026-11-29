package com.orbit.assistant.chat.ui

import com.orbit.assistant.cap.phone.setup.PhoneSetupPrompt
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState

/**
 * \u300c\u53bb\u8bbe\u7f6e\u300d\u90a3\u884c\u8ddf\u5728\u54ea\u4e00\u8f6e\u540e\u9762:\u5bf9\u5f97\u4e0a\u8fd0\u884c\u7f16\u53f7\u7684\u8ddf\u5728\u90a3\u8f6e;\u5bf9\u4e0d\u4e0a(\u7f16\u53f7\u8fd8\u6ca1\u540c\u6b65\u8fdb\u5bf9\u8bdd\u3001\u6216\u90a3\u6b21\u6ca1\u5f00\u51fa
 * \u8fd0\u884c\u8bb0\u5f55)\u8fd4\u56de -1,\u7167\u65e7\u6302\u5728\u6700\u540e\u3002\u4e0d\u5f52\u5f53\u524d\u5bf9\u8bdd\u3001\u6ca1\u6709\u89e6\u53d1\u3001\u6216\u6ca1\u6709\u8f6e\u6b21\u53ef\u6302\u65f6\u8fd4\u56de null,\u4e0d\u663e\u793a\u3002
 */
internal fun phoneSetupRow(need: PhoneSetupPrompt.Need?, conversationId: String?, exchanges: List<Exchange>): Int? {
    if (need == null || exchanges.isEmpty()) return null
    if (need.conversationId != null && need.conversationId != conversationId) return null
    val match = need.runId?.let { rid -> exchanges.indexOfFirst { it.runId == rid } } ?: -1
    return if (match >= 0) match else -1
}

/**
 * \u5f53\u524d UI \u72b6\u6001\u4f1a\u751f\u6210\u7684\u884c key,\u6309 LazyColumn \u91cc\u7684\u987a\u5e8f\u3002\u81ea\u52a8\u6eda\u5230\u672b\u5c3e\u548c“\u8df3\u5230\u67d0\u4e00\u8f6e\u7684\u6d88\u606f”\u90fd\u7528\u8fd9\u4e00\u4efd,
 * \u4e0d\u518d\u5404\u81ea\u6570\u4e00\u904d\u3002\u6761\u4ef6\u548c ChatScreen.exchange \u53ca\u5176\u9644\u5c5e\u884c\u4e00\u4e00\u5bf9\u5e94;\u672b\u5c3e\u72b6\u6001\u884c\u5373\u4f7f\u6682\u65f6\u6ca1\u6709\u53ef\u89c1\u5185\u5bb9\u4e5f\u5360\u4e00\u4e2a LazyList item\u3002
 */
internal fun chatItemKeys(
    exchanges: List<Exchange>,
    kept: KeptPage?,
    phoneSetupRow: Int?,
    hasBlocked: Boolean,
    calls: CallMarks = CallMarks.None,
    needs: List<String> = emptyList(),
): List<String> = buildList {
    if (exchanges.isEmpty() && !hasBlocked && calls.isEmpty()) add("empty")
    exchanges.forEachIndexed { index, ex ->
        calls.before(index).forEach { add(it.key) }
        if (timeMarkAt(exchanges, index, calls) != null) add(timeMarkKey(index))
        // \u524d\u53f0\u7684\u4e00\u884c:\u7528\u6237\u6c14\u6ce1\u3001\u524d\u53f0\u7684\u8bdd(\u6ca1\u8bdd\u65f6\u4e5f\u5360\u4e00\u884c)
        if (ex.deskReply != null) {
            if (ex.goal.isNotEmpty()) add("u$index")
            add("r$index")
            return@forEachIndexed
        }
        if (ex.goal.isNotEmpty()) add("u$index")
        val active = ex.status.isActive()
        val answering = ex.status == ExchangeStatus.Working && !ex.draft.isNullOrBlank()
        val showSteps = active && !answering
        // \u6ca1\u5728\u8dd1\u6b65\u9aa4(\u7ed3\u675f\u4e86\u3001\u6216\u5728\u5199\u603b\u7ed3)\u65f6,\u63d2\u8bdd\u6536\u6210\u7d27\u8ddf\u7528\u6237\u6d88\u606f\u4e0b\u9762\u7684\u5c0f\u5b57
        if (!showSteps) {
            ex.steers.filterNot { it.state == SteerState.Withdrawn }.forEach { note -> add("m$index-${note.id}") }
        }
        if (showSteps) add("s$index")
        if (!ex.draft.isNullOrBlank()) add("d$index")
        add("r$index")
        if (KeptRow.of(ex, kept) != null) add("k$index")
        if (ex.files.isNotEmpty()) add("f$index")
        if (ex.runId != null && (ex.memoryNotes.isNotEmpty() || ex.skillNotes.isNotEmpty())) add("m$index")
        if (phoneSetupRow == index) add("ps$index")
    }
    calls.tail.forEach { add(it.key) }
    needs.forEach { add(needCardKey(it)) }
    if (phoneSetupRow == -1 && exchanges.isNotEmpty()) add("phone-setup")
    if (hasBlocked) add("blocked")
}

/**
 * \u5f53\u524d UI \u72b6\u6001\u4f1a\u5728 LazyColumn \u91cc\u751f\u6210\u591a\u5c11\u884c\u3002\u81ea\u52a8\u6eda\u5230\u672b\u5c3e\u5fc5\u987b\u7528\u8fd9\u4efd\u5f53\u524d\u72b6\u6001\u7b97\u76ee\u6807,\u4e0d\u80fd\u8bfb\u4e0a\u4e00\u5e27\u7684
 * LazyListLayoutInfo.totalItemsCount:\u53d1\u9001\u540e\u7684\u526f\u4f5c\u7528\u53ef\u80fd\u5148\u4e8e\u65b0\u884c\u6d4b\u91cf\u6267\u884c,\u65e7\u884c\u6570\u4f1a\u628a\u65b0\u8f6e\u6b21\u7559\u5728\u89c6\u53e3\u5916\u3002
 */
internal fun chatItemCount(
    exchanges: List<Exchange>,
    kept: KeptPage?,
    phoneSetupRow: Int?,
    hasBlocked: Boolean,
    calls: CallMarks = CallMarks.None,
    needs: List<String> = emptyList(),
): Int = chatItemKeys(exchanges, kept, phoneSetupRow, hasBlocked, calls, needs).size

/** \u524d\u53f0\u6d3e\u51fa\u7684\u4efb\u52a1 [taskId] \u8981\u4f60\u5904\u7406\u65f6,\u5bf9\u8bdd\u672b\u5c3e\u90a3\u5f20\u95ee\u9898\u5361\u7684\u884c key\u3002 */
internal fun needCardKey(taskId: String) = "need-$taskId"

/** \u76f8\u90bb\u4e24\u8f6e\u9694\u4e86\u8fd9\u4e48\u4e45\u4ee5\u4e0a,\u4e2d\u95f4\u753b\u4e00\u884c\u65f6\u95f4\u3002 */
internal const val TIME_MARK_GAP_MS = 5 * 60_000L

/** \u7b2c [index] \u8f6e\u4e0a\u9762\u90a3\u884c\u65f6\u95f4\u7684 key\u3002 */
internal fun timeMarkKey(index: Int) = "t$index"

/** \u8fd9\u4e00\u8f6e\u7684\u65f6\u523b:\u6062\u590d\u51fa\u6765\u7684\u8f6e\u7528\u5b58\u4e0b\u7684\u65f6\u523b,\u8fd9\u6b21\u65b0\u5f00\u7684\u7528\u5f00\u59cb\u7684\u65f6\u523b;\u90fd\u6ca1\u6709\u4e3a null\u3002 */
internal val Exchange.timeMs: Long? get() = atMs ?: startedAt.takeIf { it > 0L }

/**
 * \u7b2c [index] \u8f6e\u4e0a\u9762\u90a3\u884c\u65f6\u95f4\u7684\u65f6\u523b:\u7b2c\u4e00\u8f6e\u6709\u65f6\u523b\u5c31\u753b,\u4e4b\u540e\u79bb\u4e0a\u4e00\u4e2a\u6709\u65f6\u523b\u7684\u8f6e\u9694\u4e86 [TIME_MARK_GAP_MS] \u4ee5\u4e0a\u624d\u753b;
 * \u8fd9\u4e00\u8f6e\u524d\u9762\u7d27\u6328\u7740\u901a\u8bdd\u884c(\u901a\u8bdd\u884c\u81ea\u5df1\u5e26\u65f6\u95f4)\u3001\u6216\u8fd9\u4e00\u8f6e\u6ca1\u6709\u65f6\u523b\u65f6\u4e3a null\u3002
 */
internal fun timeMarkAt(exchanges: List<Exchange>, index: Int, calls: CallMarks): Long? {
    if (calls.before(index).isNotEmpty()) return null
    val at = exchanges.getOrNull(index)?.timeMs ?: return null
    val previous = (index - 1 downTo 0).firstNotNullOfOrNull { exchanges[it].timeMs }
    return at.takeIf { previous == null || at - previous > TIME_MARK_GAP_MS }
}

/** \u76ee\u6807\u6d88\u606f\u5728 [chatItemKeys] \u91cc\u7684 key;\u8f6e\u6b21\u6216\u6d88\u606f\u5df2\u7ecf\u4e0d\u5728\u4e86\u65f6\u8fd4\u56de null\u3002 */
internal fun chatTargetKey(exchanges: List<Exchange>, target: ChatTarget): String? {
    if (target is ChatTarget.Call) return callStartKey(target.callId)
    val turn = target.turnIndex
    val ex = exchanges.getOrNull(turn) ?: return null
    return when (target) {
        is ChatTarget.Message -> {
            val note = target.steerIndex?.let { visibleSteer(ex, it) }
            val showSteps = ex.status.isActive() && !(ex.status == ExchangeStatus.Working && !ex.draft.isNullOrBlank())
            // \u63d2\u8bdd\u5728\u5de5\u4f5c\u65f6\u662f\u6b65\u9aa4\u91cc\u7684\u4e00\u6b65(\u65e0\u72ec\u7acb\u884c),\u6536\u6210\u5c0f\u5b57\u540e(\u7ed3\u675f/\u5199\u603b\u7ed3)\u624d\u6709\u72ec\u7acb\u884c\u53ef\u8df3
            if (target.steerIndex != null && note != null && !showSteps) "m$turn-${note.id}" else turnStartKey(turn, ex)
        }
        is ChatTarget.Reply -> turnStartKey(turn, ex)
        is ChatTarget.Files -> if (ex.files.isNotEmpty()) "f$turn" else turnStartKey(turn, ex)
        is ChatTarget.Status -> "r$turn"
        is ChatTarget.Call -> callStartKey(target.callId)
    }
}

/** \u64a4\u56de\u7684\u63d2\u8bdd\u4e0d\u5728\u804a\u5929\u9875\u91cc\u663e\u793a,\u6309\u4f4d\u7f6e\u627e\u65f6\u8981\u8df3\u8fc7\u3002 */
private fun visibleSteer(ex: Exchange, index: Int): SteerNote? =
    ex.steers.filterNot { it.state == SteerState.Withdrawn }.getOrNull(index)

/** \u8fd9\u4e00\u8f6e\u7684\u5f00\u5934:\u6709\u7528\u6237\u6c14\u6ce1\u5c31\u8df3\u5230\u6c14\u6ce1,\u5426\u5219\u9000\u56de\u7ed3\u679c\u5361\u3002 */
private fun turnStartKey(turnIndex: Int, ex: Exchange): String =
    if (ex.goal.isNotEmpty()) "u$turnIndex" else "r$turnIndex"

private val ChatTarget.turnIndex: Int
    get() = when (this) {
        is ChatTarget.Message -> this.turnIndex
        is ChatTarget.Reply -> this.turnIndex
        is ChatTarget.Files -> this.turnIndex
        is ChatTarget.Status -> this.turnIndex
        is ChatTarget.Call -> -1
    }
