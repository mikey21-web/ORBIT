package com.orbit.assistant.voicecall

import com.orbit.assistant.calls.CallRealtimeSession
import com.orbit.assistant.calls.VolcRealtimeEvent
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSink
import com.orbit.assistant.core.frontdesk.DeskTaskPort
import com.orbit.assistant.core.frontdesk.DispatchOutcome
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject

/** \u5047\u540e\u53f0:\u6bcf\u6d3e\u4e00\u4ef6\u5f00\u4e00\u4e2a t1\u3001t2…,\u72b6\u6001\u7531\u6d4b\u8bd5\u6539;\u8bb0\u4e0b\u6d3e\u5355\u3001\u8865\u5145\u3001\u56de\u7b54\u3001\u53d6\u6d88\u3002 */
internal class FakeDeskPort : DeskTaskPort {
    val states = LinkedHashMap<String, MutableStateFlow<TaskState>>()
    val dispatched = mutableListOf<Triple<String, String, String>>()
    val answers = mutableListOf<Pair<String, String>>()
    val steers = mutableListOf<Pair<String, String>>()
    val cancels = mutableListOf<String>()

    @Synchronized
    override fun dispatch(words: String, note: String, parentConversation: String): DispatchOutcome {
        dispatched += Triple(words, note, parentConversation)
        val id = "t${dispatched.size}"
        states[id] = MutableStateFlow(TaskState.Running(1, "\u5f00\u59cb"))
        return DispatchOutcome.Started(id)
    }

    override fun state(taskId: String): StateFlow<TaskState>? = states[taskId]
    override fun queuePosition(taskId: String): Int? = null
    override fun steer(taskId: String, words: String): Boolean { steers += taskId to words; return true }
    override fun answer(taskId: String, words: String): Boolean { answers += taskId to words; return true }
    override fun cancel(taskId: String): Boolean { cancels += taskId; return true }
}

internal class FakeDeskSink : DeskSink {
    val recorded = mutableListOf<Pair<String, DeskReport>>()
    override suspend fun record(conversationId: String, report: DeskReport) { recorded += conversationId to report }
}

/** \u5047\u901a\u8bdd\u4f1a\u8bdd:\u4e8b\u4ef6\u7531\u6d4b\u8bd5\u5582;\u8bb0\u4e0b\u5de5\u5177\u7ed3\u679c\u548c\u8981\u8bf4\u7684\u901a\u77e5\u3002 */
internal class FakeDeskRealtime : CallRealtimeSession {
    private val incoming = Channel<VolcRealtimeEvent>(Channel.UNLIMITED)
    override val events: Flow<VolcRealtimeEvent> = flow { for (event in incoming) emit(event) }
    val toolResults = mutableListOf<Pair<String, JsonObject>>()
    val notices = mutableListOf<String>()
    val typed = mutableListOf<String>()
    var acceptsTyped = false

    fun emit(event: VolcRealtimeEvent) { check(incoming.trySend(event).isSuccess) }
    override fun sendPcm16(bytes: ByteArray, byteCount: Int) = true
    override fun sendGreeting(text: String) = true
    override fun setMuted(muted: Boolean) = true
    override fun sendToolResult(callId: String, result: JsonObject): Boolean { toolResults += callId to result; return true }
    /** \u4e3a false \u65f6\u6c47\u62a5\u8bf4\u6ca1\u8bf4\u5b8c\u7531\u6d4b\u8bd5\u7528 [endNotice] \u51b3\u5b9a;\u9ed8\u8ba4\u4ea4\u51fa\u53bb\u5373\u7b97\u8bf4\u5b8c\u3002 */
    var endsAtOnce = true
    private val unfinished = ArrayDeque<(Boolean) -> Unit>()
    override fun sendNotice(text: String, ended: (spoken: Boolean) -> Unit): Boolean {
        notices += text
        if (endsAtOnce) ended(true) else unfinished.addLast(ended)
        return true
    }
    fun endNotice(spoken: Boolean) = unfinished.removeFirst()(spoken)
    override fun sendUserText(text: String): Boolean { typed += text; return acceptsTyped }
    override fun close() {}
}
