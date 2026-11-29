package com.orbit.assistant.task

import com.orbit.assistant.DeviceTaskState
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.safety.verify.Verifier
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/** \u771f\u673a\u6d4b\u8bd5\u7528\u7684\u811a\u672c\u6a21\u578b:\u6bcf\u6b21 complete \u5148\u62a5\u5230(\u7b2c\u51e0\u6b21\u3001\u6536\u5230\u7684\u5386\u53f2),\u518d\u7b49\u6d4b\u8bd5\u5582\u4e0b\u4e00\u6b65\u5de5\u5177\u8c03\u7528\u3002 */
class ScriptedModel : ChatModel {
    class Call(val number: Int, val messages: List<Message>)

    override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 64_000, reasoning = false)
    private val calls = Channel<Call>(Channel.UNLIMITED)
    private val replies = Channel<List<Part>>(Channel.UNLIMITED)
    private val n = AtomicInteger()
    /** \u6536\u5230\u7684\u5b8c\u6210\u524d\u6838\u67e5\u8bf7\u6c42\u6b21\u6570\u3002 */
    val verifierRequests = AtomicInteger()
    /** \u505c\u6b62\u540e\u5199\u4ea4\u4ee3\u7684\u8bf7\u6c42\u6b21\u6570;\u56de [stopSummary](\u9ed8\u8ba4\u7a7a\u767d,\u4ea4\u4ee3\u6309\u8bb0\u5f55\u76f4\u63a5\u62fc),\u4e0d\u5360\u811a\u672c\u4e5f\u4e0d\u8ba1\u6b21\u3002 */
    val summaryRequests = AtomicInteger()
    @Volatile var stopSummary: String = ""
    /** \u6838\u67e5\u7684\u56fa\u5b9a\u56de\u7b54;\u9ed8\u8ba4\u901a\u8fc7\u3002 */
    @Volatile var verdict: String = PASS
    /**
     * \u4ece\u754c\u9762\u53d1\u8d77\u7684\u4efb\u52a1\u5728\u63d0\u8bae\u7b2c\u4e00\u4e2a\u5de5\u5177\u8c03\u7528\u65f6,\u4f1a\u53e6\u95ee\u4e00\u6b21\u6a21\u578b\u300c\u7528\u6237\u662f\u5728\u8ba8\u8bba\u3001\u8981\u8bfb\u8fd8\u662f\u8981\u64cd\u4f5c\u300d;\u6ca1\u914d\u8f7b\u91cf\u6a21\u578b\u65f6\u95ee\u7684\u5c31\u662f\u8fd9\u4e2a\u6a21\u578b\u3002
     * \u9ed8\u8ba4\u56fa\u5b9a\u56de\u7b54 ACT(\u6d4b\u8bd5\u811a\u672c\u90fd\u662f\u64cd\u4f5c\u4efb\u52a1),\u4e0d\u5360\u811a\u672c\u4e5f\u4e0d\u8ba1\u6b21;\u8981\u6d4b\u522b\u7684\u5224\u65ad\u65f6\u6539\u6210 READ / DISCUSS,
     * \u8bbe\u4e3a null \u65f6\u8fd9\u4e00\u95ee\u548c\u522b\u7684\u8c03\u7528\u4e00\u6837\u8981\u6d4b\u8bd5\u6765\u5582\u3002
     */
    @Volatile var intent: String? = "ACT"

    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
        if (system == Prompts.role("task_stages")) return ModelReply(listOf(Part.Text("[]")), StopReason.EndTurn, null)
        // \u56de\u7b54\u4ea4\u51fa\u524d\u7684\u6838\u67e5:\u56fa\u5b9a\u56de\u7b54,\u4e0d\u5360\u811a\u672c\u4e5f\u4e0d\u8ba1\u6b21
        if (system == Verifier.PROMPT) {
            verifierRequests.incrementAndGet()
            return ModelReply(listOf(Part.Text(verdict)), StopReason.EndTurn, null)
        }
        if (system == SUMMARY_PROMPT) {
            summaryRequests.incrementAndGet()
            return ModelReply(listOf(Part.Text(stopSummary)), StopReason.EndTurn, null)
        }
        // \u7ed9\u65b0\u5bf9\u8bdd\u8d77\u6807\u9898:\u56fa\u5b9a\u56de\u7b54,\u4e0d\u5360\u811a\u672c\u4e5f\u4e0d\u8ba1\u6b21
        if (system == TITLE_PROMPT) return ModelReply(listOf(Part.Text("\u6d4b\u8bd5\u5bf9\u8bdd")), StopReason.EndTurn, null)
        intent?.let { if (system == INTENT_PROMPT) return ModelReply(listOf(Part.Text(it)), StopReason.EndTurn, null) }
        calls.send(Call(n.incrementAndGet(), messages))
        val parts = replies.receive()
        return ModelReply(parts, if (parts.any { it is Part.ToolCall }) StopReason.ToolUse else StopReason.EndTurn, null)
    }

    /** [say] \u662f\u6a21\u578b\u5728\u8fd9\u4e00\u6b65\u987a\u5e26\u8bf4\u7684\u8bdd(\u754c\u9762\u4e0a\u663e\u793a\u5728\u6b65\u9aa4\u4e0b\u9762)\u3002 */
    fun feed(name: String, args: String = "{}", say: String? = null) =
        replies.trySend(listOfNotNull(say?.let { Part.Text(it) }, Part.ToolCall("c${n.get()}", name, args)))

    /** \u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d:\u4ea4\u7ed9\u7528\u6237\u7684\u6700\u7ec8\u56de\u7b54,\u4efb\u52a1\u5c31\u6b64\u7ed3\u675f(\u6838\u5bf9\u6ca1\u5bf9\u4e0a\u65f6\u4f1a\u88ab\u9000\u56de\u4e00\u6b21)\u3002 */
    fun answer(text: String) = replies.trySend(listOf(Part.Text(text)))

    companion object {
        private val INTENT_PROMPT by lazy { Prompts.role("intent_gate") }
        private val SUMMARY_PROMPT by lazy { Prompts.role("stop_summary") }
        private val TITLE_PROMPT by lazy { Prompts.role("conversation_title") }
        const val PASS = """{"checks": [{"criterion": "\u5c4f\u5e55\u4e0a\u663e\u793a\u4e86\u8981\u7684\u7ed3\u679c", "status": "met", "quote": null}], "verdict": "pass", "reason": "\u811a\u672c"}"""
        const val CANNOT_VERIFY = """{"checks": [{"criterion": "\u5c4f\u5e55\u4e0a\u663e\u793a\u4e86\u8981\u7684\u7ed3\u679c", "status": "unknown", "quote": null}], "verdict": "cannot_verify", "reason": "\u811a\u672c:\u770b\u4e0d\u5230\u7ed3\u679c"}"""
    }

    fun awaitCall(): Call = runBlocking {
        withTimeoutOrNull(30_000) { calls.receive() } ?: error("model not called; task state ${DeviceTaskState.state.value}")
    }
}
