package com.orbit.assistant.acceptance

import com.orbit.assistant.chat.ui.ChatUi
import com.orbit.assistant.chat.ui.ExchangeStatus
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.frontdesk.DeskTaskView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * \u771f\u673a\u9a8c\u6536\u65f6\u5728\u65c1\u8fb9\u770b\u804a\u5929\u9875\u7684\u524d\u53f0(\u53ea\u8bfb,\u4e0d\u6539\u52a8):\u6bcf\u4e00\u8f6e\u524d\u53f0(\u7528\u6237\u53d1\u7684\u4e00\u53e5,\u6216\u524d\u53f0\u8bf4\u7684\u4e00\u53e5\u6c47\u62a5)\u4ec0\u4e48\u65f6\u5019\u51fa\u73b0\u3001
 * \u7b2c\u4e00\u4e2a\u5b57\u4ec0\u4e48\u65f6\u5019\u51fa\u6765\u3001\u4ec0\u4e48\u65f6\u5019\u6d3e\u51fa\u7b2c\u4e00\u4ef6\u4efb\u52a1\u3001\u4ec0\u4e48\u65f6\u5019\u8bf4\u5b8c,\u8bf4\u4e86\u4ec0\u4e48\u3001\u6d3e\u4e86\u54ea\u4e9b\u3001\u9876\u4e0a\u7684\u5de5\u5177\u5c0f\u6807\u7b7e;
 * \u4efb\u52a1\u677f(\u5361\u7247\u548c\u300c\u5728\u529e\u300d\u6761\u770b\u7684\u90a3\u4efd)\u6bcf\u53d8\u4e00\u6b21\u8bb0\u4e00\u884c\u3002\u65f6\u523b\u90fd\u662f [clock] \u7684\u6beb\u79d2\u3002
 */
internal class DeskWatch(private val ui: StateFlow<ChatUi>, private val note: (String) -> Unit, private val clock: () -> Long) {
    /** \u524d\u53f0\u7684\u4e00\u8f6e:[goal] \u4e3a\u7a7a\u7684\u662f\u524d\u53f0\u8bf4\u7684\u6c47\u62a5\u3002 */
    class Turn(val runId: String, val goal: String, val seenAt: Long) {
        @Volatile var firstWordAt: Long? = null
        @Volatile var firstTaskAt: Long? = null
        @Volatile var doneAt: Long? = null
        @Volatile var reply: String = ""
        @Volatile var tasks: List<String> = emptyList()
        @Volatile var tool: String? = null
        @Volatile var status: String = "working"
        val isReport get() = goal.isEmpty()

        fun describe(sentAt: Long? = null): String {
            val base = sentAt ?: seenAt
            fun ms(t: Long?) = t?.let { (it - base).toString() } ?: "-"
            return "firstWordMs=${ms(firstWordAt)} firstTaskMs=${ms(firstTaskAt)} doneMs=${ms(doneAt)} status=$status " +
                "tasks=${tasks.joinToString(",")} tool=${tool ?: "-"} reply=${reply.replace('\n', ' ').take(300)}"
        }
    }

    private val turns = LinkedHashMap<String, Turn>()
    private var board: List<DeskTaskView> = emptyList()
    private var job: Job? = null

    fun start(scope: CoroutineScope = CoroutineScope(Dispatchers.Default)) {
        job = scope.launch { ui.collect(::observe) }
    }

    fun stop() {
        job?.cancel()
    }

    /** \u6b64\u523b\u8bb0\u4e0b\u7684\u5404\u8f6e,\u6309\u51fa\u73b0\u5148\u540e\u3002 */
    fun turns(): List<Turn> = synchronized(turns) { turns.values.toList() }

    /** \u6b64\u523b\u7684\u4efb\u52a1\u677f\u3002 */
    fun board(): List<DeskTaskView> = synchronized(turns) { board }

    /** \u5728 [after] \u4e4b\u540e\u51fa\u73b0\u7684\u3001\u7528\u6237\u8bf4 [text] \u7684\u90a3\u4e00\u8f6e\u3002 */
    fun turnFor(text: String, after: Set<String>): Turn? = turns().firstOrNull { it.runId !in after && it.goal == text }

    private fun observe(state: ChatUi) = synchronized(turns) {
        val now = clock()
        for (ex in state.exchanges) {
            val runId = ex.runId?.takeIf { it.startsWith(DeskTurn.RUN_PREFIX) } ?: continue
            val turn = turns.getOrPut(runId) { Turn(runId, ex.goal, now).also { note("desk turn ${if (it.isReport) "report" else "user"} $runId goal=${ex.goal.take(80)}") } }
            val reply = ex.deskReply.orEmpty()
            if (reply.isNotBlank() && turn.firstWordAt == null) turn.firstWordAt = now
            if (ex.deskTasks.isNotEmpty() && turn.firstTaskAt == null) turn.firstTaskAt = now
            turn.reply = reply
            turn.tasks = ex.deskTasks
            turn.tool = ex.deskTool
            val status = when (val s = ex.status) {
                ExchangeStatus.Working -> "working"
                is ExchangeStatus.Done -> "done"
                is ExchangeStatus.Failed -> "failed(${s.reason})"
                else -> s::class.simpleName.orEmpty()
            }
            if (status != turn.status) {
                turn.status = status
                if (status != "working" && turn.doneAt == null) {
                    turn.doneAt = now
                    note("desk turn $runId ended: ${turn.describe()}")
                }
            }
        }
        if (state.deskTasks != board) {
            board = state.deskTasks
            note("board " + board.joinToString(" ; ") { "${it.taskId} ${it.state}${it.position?.let { p -> "#$p" } ?: ""} ${it.title.take(40)} | ${it.line.orEmpty().take(60)}" })
        }
    }
}
