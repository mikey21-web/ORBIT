package com.orbit.assistant.core.testing

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StreamingChatModel
import com.orbit.assistant.core.model.ToolSpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation

/**
 * \u7ed9 [inner] \u5957\u4e00\u5c42\u6d41\u5f0f\u8f93\u51fa,\u7528\u6765\u6d4b\u63d2\u8bdd\u6253\u65ad:\u7b2c\u4e00\u6b21\u8bf7\u6c42\u4f9d\u6b21\u9001\u51fa [chunks](\u6bcf\u6bb5\u662f\u5230\u6b64\u4e3a\u6b62\u7684\u53ef\u89c1\u5168\u6587,
 * \u7a7a\u4e32\u8868\u793a\u91cd\u6765\u3001\u6e05\u6389),\u7136\u540e\u505c\u4f4f,\u76f4\u5230\u88ab\u64a4\u6389;\u8fd9\u6b21\u8bf7\u6c42\u4e0d\u8bb0\u8fdb [inner]\u3002\u4e4b\u540e\u7684\u8bf7\u6c42\u7167 [inner] \u7684\u5267\u672c\u56de\u590d,\u6574\u6bb5\u6587\u5b57\u4e00\u6b21\u9001\u51fa\u3002
 */
class InterruptibleStream(private val inner: FakeChatModel, private val chunks: List<String>) : StreamingChatModel {
    override val name: String get() = inner.name
    override val capabilities: Capabilities get() = inner.capabilities
    /** \u7b2c\u4e00\u6b21\u8bf7\u6c42\u5df2\u7ecf\u9001\u5b8c [chunks]\u3001\u505c\u4f4f\u4e86\u3002 */
    val entered = CompletableDeferred<Unit>()
    /** \u7b2c\u4e00\u6b21\u8bf7\u6c42\u88ab\u64a4\u6389\u4e86\u3002 */
    var cancelled = false
        private set
    private var first = true

    /** \u4e0d\u6d41\u5f0f\u95ee(\u754c\u9762\u4e0d\u663e\u793a\u5b9e\u65f6\u6587\u5b57)\u65f6\u7b2c\u4e00\u6b21\u8bf7\u6c42\u540c\u6837\u505c\u4f4f,\u53ea\u662f\u4ec0\u4e48\u5b57\u4e5f\u6ca1\u9001\u51fa\u3002 */
    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
        if (first) {
            first = false
            entered.complete(Unit)
            try { awaitCancellation() } finally { cancelled = true }
        }
        return inner.complete(system, messages, tools)
    }

    override suspend fun completeStreaming(
        system: String, messages: List<Message>, tools: List<ToolSpec>, onText: (String) -> Unit,
    ): ModelReply {
        if (first) {
            first = false
            chunks.forEach(onText)
            entered.complete(Unit)
            try { awaitCancellation() } finally { cancelled = true }
        }
        return inner.complete(system, messages, tools).also { reply ->
            reply.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }.takeIf(String::isNotEmpty)?.let(onText)
        }
    }
}
