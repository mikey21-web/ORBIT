package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [ModelCaller.lastRetryWaitMs] \u4ece\u7b2c\u4e00\u6b21\u771f\u6b63\u53d1\u51fa\u8bf7\u6c42\u8d77\u7b97(\u5931\u8d25\u7684\u8bf7\u6c42\u3001\u9000\u907f\u624d\u7b97\u91cd\u8bd5\u7b49\u5f85);
 * \u5f00\u5de5\u5230\u7b2c\u4e00\u6b21\u53d1\u51fa\u4e4b\u95f4\u7684\u51c6\u5907(\u538b\u7f29\u3001\u51b7\u5374\u7b49\u5f85)\u4e0d\u7b97\u3002\u949f\u6bcf\u53d6\u4e00\u6b21\u8d70 10ms,\u6a21\u578b\u8c03\u7528\u6309 [advanceMs] \u8d70\u949f\u3002
 */
class ModelCallerRetryWaitTest {
    private class Scripted(
        private val t: () -> Long,
        private val advanceMs: Long,
        private val failFirst: ModelError?,
    ) : ChatModel {
        override val name = "retry-wait-scripted"
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
        val sentAt = mutableListOf<Long>()
        var calls = 0
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            calls++
            sentAt += t()
            failFirst?.takeIf { calls == 1 }?.let { advance(); throw it }
            return answerReply("\u597d")
        }
        private fun advance() { repeat((advanceMs / 10).toInt()) { t() } }
    }

    private var t = 0L
    private val now = { t += 10; t }
    private val history = listOf(Message(Role.User, listOf(Part.Text("\u67e5\u4e00\u4e0b")), Author.User))

    private fun caller(model: ChatModel, retry: RetryPolicy) =
        ModelCaller(model, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF, retry, {}, now).also { it.reset("") }

    @Test fun retryWaitStartsAtTheFirstRequest() = runTest {
        val model = Scripted(now, 100, ModelError.Server(500))
        val caller = caller(model, RetryPolicy(maxRetries = 1, jitter = { 0.0 }))
        caller.ask(history, emptyList(), step = 1)
        assertEquals(2, model.calls)
        // \u4e24\u6b21\u771f\u6b63\u53d1\u51fa\u4e4b\u95f4\u8d70\u8fc7\u7684\u65f6\u95f4(\u5931\u8d25\u90a3\u6b21\u7684\u8017\u65f6 + \u5176\u95f4\u7684\u9000\u907f);\u4e0d\u542b\u7b2c\u4e00\u6b21\u53d1\u51fa\u4e4b\u524d\u7684\u51c6\u5907
        assertEquals(model.sentAt[1] - model.sentAt[0], caller.lastRetryWaitMs)
    }

    @Test fun firstAttemptSuccessReportsNoRetryWait() = runTest {
        val model = Scripted(now, 100, null)
        val caller = caller(model, RetryPolicy(maxRetries = 1, jitter = { 0.0 }))
        caller.ask(history, emptyList(), step = 1)
        assertEquals(1, model.calls)
        assertEquals(0, caller.lastRetryWaitMs)
    }
}
