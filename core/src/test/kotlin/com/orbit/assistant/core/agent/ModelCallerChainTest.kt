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
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.net.RateLimitGovernor
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u9879\u76ee 3 \u7684\u94fe\u884c\u4e3a:\u4e3b\u6a21\u578b\u5931\u8d25\u81ea\u52a8\u6362\u5907\u63f4\u3001\u6362\u8fc7\u53bb\u5c31\u7559\u5728\u5907\u63f4\u3001\u4e0d\u8be5\u6362\u7684\u539f\u6837\u5931\u8d25\u3002 */
class ModelCallerChainTest {
    private class Scripted(override val name: String, var fail: ModelError?) : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = true, contextTokens = 32_000, reasoning = false)
        var calls = 0
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            calls++
            fail?.let { throw it }
            return answerReply("ok-$name")
        }
    }

    private val history = listOf(Message(Role.User, listOf(Part.Text("\u4f60\u597d")), Author.User))

    private fun caller(main: ChatModel, fallbacks: List<ChatModel>, tags: List<String?> = emptyList()) =
        ModelCaller(main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF, RetryPolicy.NONE, {}, { 0 },
            fallbacks = fallbacks, chainProviderIds = tags).also { it.reset("") }

    @Test fun quotaFallsToFallbackAndSticks() = runTest {
        val main = Scripted("main", ModelError.QuotaExceeded())
        val backup = Scripted("backup", null)
        val caller = caller(main, listOf(backup))
        caller.ask(history, emptyList(), step = 1)
        assertSame(backup, caller.lastMainUsed)
        assertEquals(1, main.calls)
        assertEquals(1, backup.calls)
        // \u5207\u8fc7\u53bb\u4e4b\u540e\u4e0b\u4e00\u6b65\u76f4\u63a5\u95ee\u5907\u63f4,\u4e0d\u518d\u5148\u649e\u4e00\u6b21\u574f\u6389\u7684\u4e3b\u6a21\u578b
        caller.ask(history, emptyList(), step = 2)
        assertEquals(1, main.calls)
        assertEquals(2, backup.calls)
    }

    @Test fun taskBudgetDoesNotSwitch() = runTest {
        val main = Scripted("main", ModelError.TaskBudgetExceeded(100, 100))
        val backup = Scripted("backup", null)
        val caller = caller(main, listOf(backup))
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        assertEquals(true, thrown is ModelError.TaskBudgetExceeded)
        assertEquals(0, backup.calls)
    }

    @Test fun noFallbackBehavesLikeBefore() = runTest {
        val main = Scripted("main", ModelError.QuotaExceeded())
        val caller = caller(main, emptyList())
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        assertEquals(true, thrown is ModelError.QuotaExceeded)
        assertEquals(1, main.calls)
    }

    @Test fun rateLimitWithNoRetriesFallsToFallbackImmediately() = runTest {
        RateLimitGovernor.reset()
        val main = Scripted("main-rate-limit-none", ModelError.RateLimited(300_000L))
        val backup = Scripted("backup-rate-limit-none", null)
        val caller = caller(main, listOf(backup))
        caller.ask(history, emptyList(), step = 1)
        assertEquals(1, main.calls)
        assertEquals(1, backup.calls)
    }

    @Test fun rateLimitWithFallbackDoesNotWaitForTheFullRetryAfter() = runTest {
        RateLimitGovernor.reset()
        val main = Scripted("main-rate-limit-fallback", ModelError.RateLimited(30_000L))
        val backup = Scripted("backup-rate-limit-fallback", null)
        val retry = RetryPolicy(maxRetries = 3, jitter = { 0.0 })
        val caller = ModelCaller(main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF, retry, {}, { 0 }, fallbacks = listOf(backup))
            .also { it.reset("") }
        caller.ask(history, emptyList(), step = 1)
        assertEquals(1, main.calls)
        assertEquals(1, backup.calls)
    }

    @Test fun chainExhaustionSurfacesPrimaryError() = runTest {
        // \u6574\u6761\u94fe\u90fd\u5931\u8d25:\u4e3b\u6d88\u606f\u662f\u4e3b\u6a21\u578b\u6700\u521d\u7684\u9519\u8bef,\u5907\u63f4\u7684\u9519\u8bef\u8fdb\u8bb0\u5f55(MK-1 \u7b2c 2 \u6279;\u7b2c 1 \u6279\u662f\u76f4\u63a5\u4ea4\u51fa\u4e3b\u9519\u8bef)\u3002
        val mainErr = ModelError.Server(500)
        val main = Scripted("main", mainErr)
        val backup = Scripted("backup", ModelError.Server(503))
        val caller = caller(main, listOf(backup))
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        val chain = thrown as ModelError.ChainFailed
        assertSame(mainErr, chain.primary)
        assertEquals(listOf("main", "backup"), chain.entries.map { it.first })
        assertEquals(1, backup.calls)
    }

    @Test fun mixedFailureSurfacesPrimaryWithTrail() = runTest {
        // \u4e3b\u6a21\u578b\u662f\u53ef\u5207\u6362\u7684\u9519\u3001\u5907\u63f4\u662f\u4e0d\u53ef\u5207\u6362\u7684\u9519:\u7167\u6837\u4ee5\u4e3b\u6a21\u578b\u7684\u9519\u9886\u5934,\u5907\u63f4\u7684\u9519\u8fdb\u8bb0\u5f55(MK-1 \u7b2c 2 \u6279)\u3002
        val mainErr = ModelError.RateLimited(null)
        val main = Scripted("main", mainErr)
        val backup = Scripted("backup", ModelError.BadResponse("HTTP 400 wrapped"))
        val caller = caller(main, listOf(backup))
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        val chain = thrown as ModelError.ChainFailed
        assertSame(mainErr, chain.primary)
        assertEquals(2, chain.entries.size)
        assertTrue(chain.entries[1].second is ModelError.BadResponse)
    }

    @Test fun laterStepFailureStillSurfacesPrimary() = runTest {
        // \u7b2c\u4e00\u6b65\u5207\u5230\u5907\u63f4\u5e76\u6210\u529f,\u7b2c\u4e8c\u6b65\u5907\u63f4\u81ea\u5df1\u5931\u8d25:\u4e3b\u6a21\u578b\u7684\u9519\u9760\u4efb\u52a1\u7ea7\u8bb0\u5f55\u8fd8\u5728,\u4ecd\u7531\u5b83\u9886\u5934(MK-1 \u7b2c 2 \u6279)\u3002
        val mainErr = ModelError.QuotaExceeded()
        val main = Scripted("main", mainErr)
        val backup = Scripted("backup", null)
        val caller = caller(main, listOf(backup))
        caller.ask(history, emptyList(), step = 1)
        backup.fail = ModelError.BadResponse("HTTP 400 wrapped")
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 2) } catch (e: ModelError) { thrown = e }
        val chain = thrown as ModelError.ChainFailed
        assertSame(mainErr, chain.primary)
        assertEquals(listOf("main", "backup"), chain.entries.map { it.first })
    }

    @Test fun singleModelFailureIsNotWrapped() = runTest {
        // \u6ca1\u6709\u5907\u63f4\u3001\u53ea\u8bd5\u8fc7\u4e00\u4e2a\u6a21\u578b:\u539f\u6837\u4ea4\u51fa,\u4e0d\u5305 ChainFailed\u3002
        val err = ModelError.BadResponse("HTTP 400 wrapped")
        val main = Scripted("main", err)
        val caller = caller(main, emptyList())
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        assertSame(err, thrown)
    }

    @Test fun primaryBudgetErrorSurfacesOverFallbackFailure() = runTest {
        val budget = ModelError.DailyBudgetExceeded("Gateway", 100, 100, providerId = "primary-id")
        val main = Scripted("main", budget)
        val backup = Scripted("backup", ModelError.BadResponse("bad"))
        val caller = caller(main, listOf(backup), tags = listOf("primary-id", "backup-id"))
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        assertSame(budget, thrown)
        assertEquals(1, backup.calls)
    }

    @Test fun currentBudgetErrorWinsOverEarlierDailyBudget() = runTest {
        val main = Scripted("main", ModelError.DailyBudgetExceeded("Gateway", 100, 100, providerId = "primary-id"))
        val taskBudget = ModelError.TaskBudgetExceeded(100, 100)
        val backup = Scripted("backup", taskBudget)
        val caller = caller(main, listOf(backup), tags = listOf("primary-id", "backup-id"))
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        assertSame(taskBudget, thrown)
    }

    @Test fun fallbackBudgetErrorPropagatesAsItself() = runTest {
        // \u5907\u63f4\u62a5\u7684\u662f\u4efb\u52a1\u7ea7\u9884\u7b97:\u8bf4\u7684\u662f\u6574\u4e2a\u4efb\u52a1,\u7167\u5b83\u81ea\u5df1\u4ea4\u51fa,\u4e0d\u88ab\u4e3b\u6a21\u578b\u7684\u9519\u76d6\u6389\u3002
        val budgetErr = ModelError.TaskBudgetExceeded(100, 100)
        val main = Scripted("main", ModelError.QuotaExceeded())
        val backup = Scripted("backup", budgetErr)
        val caller = caller(main, listOf(backup))
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        assertSame(budgetErr, thrown)
    }

    @Test fun server4xxSwitchesWithoutSameModelRetry() = runTest {
        // 4xx \u662f\u8fd9\u4efd\u8bf7\u6c42\u672c\u8eab\u88ab\u62d2:\u540c\u4e00\u5bb6\u91cd\u8bd5\u4e5f\u6ca1\u7528,\u76f4\u63a5\u6362\u4e0b\u4e00\u5bb6(MK-1 A-D1 \u7b2c\u4e00\u70b9)\u3002
        val main = Scripted("main", ModelError.Server(400))
        val backup = Scripted("backup", null)
        val caller = ModelCaller(main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF,
            RetryPolicy(maxRetries = 3, jitter = { 0.0 }), {}, { 0 }, fallbacks = listOf(backup)).also { it.reset("") }
        caller.ask(history, emptyList(), step = 1)
        assertEquals(1, main.calls)
        assertEquals(1, backup.calls)
        assertSame(backup, caller.lastMainUsed)
    }

    @Test fun server5xxRetriesSameModelFirst() = runTest {
        // 5xx \u662f\u4e00\u65f6\u7684\u6545\u969c:\u5148\u5728\u540c\u4e00\u5bb6\u628a\u91cd\u8bd5\u7528\u5b8c,\u624d\u6362\u5907\u63f4\u3002
        val main = Scripted("main", ModelError.Server(500))
        val backup = Scripted("backup", null)
        val caller = ModelCaller(main, toolDispatcher(FakeScreen()), null, SpeedFlags.OFF,
            RetryPolicy(maxRetries = 3, jitter = { 0.0 }), {}, { 0 }, fallbacks = listOf(backup)).also { it.reset("") }
        caller.ask(history, emptyList(), step = 1)
        assertEquals(4, main.calls)
        assertEquals(1, backup.calls)
        assertSame(backup, caller.lastMainUsed)
    }

    @Test fun dailyBudgetSkipsSameProvider() = runTest {
        val main = Scripted("main", ModelError.DailyBudgetExceeded("Gateway", 100, 100, providerId = "primary-id"))
        val same = Scripted("same", null)
        val other = Scripted("other", null)
        val caller = caller(main, listOf(same, other), tags = listOf("primary-id", "primary-id", "backup-id"))
        caller.ask(history, emptyList(), step = 1)
        assertSame(other, caller.lastMainUsed)
        assertEquals(0, same.calls)
        assertEquals(1, other.calls)
    }

    @Test fun nonSwitchableErrorPropagates() = runTest {
        val main = Scripted("main", ModelError.ContentRefused())
        val backup = Scripted("backup", null)
        val caller = caller(main, listOf(backup))
        var thrown: Throwable? = null
        try { caller.ask(history, emptyList(), step = 1) } catch (e: ModelError) { thrown = e }
        assertEquals(true, thrown is ModelError.ContentRefused)
        assertEquals(0, backup.calls)
    }

    @Test fun resetReturnsToMain() = runTest {
        val main = Scripted("main", ModelError.QuotaExceeded())
        val backup = Scripted("backup", null)
        val caller = caller(main, listOf(backup))
        caller.ask(history, emptyList(), step = 1)
        assertSame(backup, caller.lastMainUsed)
        main.fail = null
        caller.reset("")
        caller.ask(history, emptyList(), step = 2)
        assertSame(main, caller.lastMainUsed)
    }

    /** \u5148\u7ed9\u4e00\u6761\u5e26\u79c1\u6709\u5b57\u6bb5\u7684\u56de\u590d\u3001\u4e4b\u540e\u6309 [thenFail] \u5931\u8d25\u7684\u5047\u6a21\u578b;\u987a\u624b\u8bb0\u4e0b\u6700\u540e\u4e00\u6b21\u6536\u5230\u7684\u5386\u53f2\u3002 */
    private class Recorder(override val name: String, val first: ModelReply?, val thenFail: ModelError?) : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = true, contextTokens = 32_000, reasoning = false)
        var calls = 0
        var seen: List<Message> = emptyList()
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            calls++
            seen = messages
            if (calls == 1 && first != null) return first
            thenFail?.let { throw it }
            return answerReply("ok-$name")
        }
    }

    private val richReply = ModelReply(
        listOf(
            Part.Thinking("inner", opaque = "think-opaque"),
            Part.ToolCall("c1", "tap", "{}", opaque = "call-opaque"),
            Part.Text("answer with tools"),
        ), StopReason.EndTurn, null)

    @Test fun switchStripsPreviousMainPrivateParts() = runTest {
        val main = Recorder("main", richReply, ModelError.QuotaExceeded())
        val backup = Recorder("backup", null, null)
        val caller = caller(main, listOf(backup))
        val first = caller.ask(history, emptyList(), step = 1)
        val h2 = history + Message(Role.Assistant, first.parts, Author.Orbit)
            .also { caller.noteReply(it, caller.lastMainUsed, first.usage) }
        caller.ask(h2, emptyList(), step = 2)
        assertSame(backup, caller.lastMainUsed)
        val sent = backup.seen.single { it.role == Role.Assistant }
        assertEquals(false, sent.parts.any { it is Part.Thinking })
        assertEquals(null, sent.parts.filterIsInstance<Part.ToolCall>().single().opaque)
        assertEquals("answer with tools", sent.parts.filterIsInstance<Part.Text>().single().text)
    }

    @Test fun ownRepliesKeepPrivateParts() = runTest {
        val main = Recorder("main", richReply, null)
        val caller = caller(main, emptyList())
        val first = caller.ask(history, emptyList(), step = 1)
        val h2 = history + Message(Role.Assistant, first.parts, Author.Orbit)
            .also { caller.noteReply(it, caller.lastMainUsed, first.usage) }
        caller.ask(h2, emptyList(), step = 2)
        val sent = main.seen.single { it.role == Role.Assistant }
        assertEquals("think-opaque", sent.parts.filterIsInstance<Part.Thinking>().single().opaque)
        assertEquals("call-opaque", sent.parts.filterIsInstance<Part.ToolCall>().single().opaque)
    }

    @Test fun firstFailoverStripsUnrecordedReplies() = runTest {
        // \u4efb\u52a1\u7b2c\u4e00\u6b21\u8c03\u7528\u5c31 fallover:history \u91cc\u6709\u4e00\u6761\u672a\u8bb0\u5f55\u6765\u6e90\u7684 assistant \u56de\u590d(\u89c6\u540c\u4e3b\u6a21\u578b\u7ed9\u7684),
        // \u53d1\u7ed9\u5907\u63f4\u65f6\u5fc5\u987b\u5265\u9664\u79c1\u6709\u5b57\u6bb5,\u4e0d\u80fd\u56e0\u4e3a replyOrigin \u4e3a\u7a7a\u5c31\u6574\u4efd\u539f\u6837\u76f4\u9001(\u5ba1\u67e5 T-1112-b649d2 \u7b2c 3 \u8f6e D1)\u3002
        val main = Recorder("main", null, ModelError.QuotaExceeded())
        val backup = Recorder("backup", null, null)
        val caller = caller(main, listOf(backup))
        val h = history + Message(Role.Assistant, richReply.parts, Author.Orbit)
        caller.ask(h, emptyList(), step = 1)
        assertSame(backup, caller.lastMainUsed)
        val sent = backup.seen.single { it.role == Role.Assistant }
        assertEquals(false, sent.parts.any { it is Part.Thinking })
        assertEquals(null, sent.parts.filterIsInstance<Part.ToolCall>().single().opaque)
        assertEquals("answer with tools", sent.parts.filterIsInstance<Part.Text>().single().text)
    }

    @Test fun lightViewStripsUnrecordedReplies() = runTest {
        // \u4e00\u6761\u6765\u6e90\u672a\u88ab\u8bb0\u5f55\u7684 assistant \u56de\u590d(\u4efb\u52a1\u521a\u5f00\u59cb\u3001replyOrigin \u8fd8\u662f\u7a7a\u7684)\u53d1\u7ed9\u8f7b\u91cf\u6a21\u578b\u65f6,
        // \u4ecd\u987b\u5265\u9664\u79c1\u6709\u5b57\u6bb5,\u4e0d\u80fd\u56e0\u4e3a map \u4e3a\u7a7a\u5c31\u539f\u6837\u76f4\u9001(\u5ba1\u67e5 T-1112-b649d2 \u7b2c 2 \u8f6e D1)\u3002
        val main = Recorder("main", null, null)
        val light = Recorder("light", null, null)
        val caller = ModelCaller(main, toolDispatcher(FakeScreen()), ModelRouter(main, light),
            SpeedFlags.OFF, RetryPolicy.NONE, {}, { 0 }).also { it.reset("") }
        val h = history + Message(Role.Assistant, richReply.parts, Author.Orbit)
        caller.ask(h, emptyList(), step = 1, using = light)
        val sent = light.seen.single { it.role == Role.Assistant }
        assertEquals(false, sent.parts.any { it is Part.Thinking })
        assertEquals(null, sent.parts.filterIsInstance<Part.ToolCall>().single().opaque)
        assertEquals("answer with tools", sent.parts.filterIsInstance<Part.Text>().single().text)
    }
}
