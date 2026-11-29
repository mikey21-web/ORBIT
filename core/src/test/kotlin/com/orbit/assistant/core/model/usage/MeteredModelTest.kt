package com.orbit.assistant.core.model.usage

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.StreamingChatModel
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Usage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MeteredModelTest {
    private val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))
    private val source = UsageSource("p1", "\u670d\u52a1\u5546\u7532", "m1", UsagePurpose.of(ModelRole.Light))
    private val recorded = mutableListOf<Pair<UsageSource, Usage?>>()
    private val attempts = mutableListOf<Int>()
    private val sink = object : UsageSink {
        override fun record(s: UsageSource, u: Usage?) = record(s, u, 1)
        override fun record(s: UsageSource, u: Usage?, httpAttempts: Int) {
            recorded += s to u
            attempts += httpAttempts
        }
    }

    private class Plain(val reply: () -> ModelReply) : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 64000, reasoning = false)
        override val name = "plain-model"
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>) = reply()
    }

    private class Streaming(val reply: ModelReply) : StreamingChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = true, contextTokens = 8000, reasoning = true)
        var calls = 0
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            calls++
            return reply
        }
        override suspend fun completeStreaming(
            system: String, messages: List<Message>, tools: List<ToolSpec>, onText: (String) -> Unit,
        ): ModelReply {
            calls++
            onText("\u4e00"); onText("\u4e00\u4e8c")
            return reply
        }
    }

    private fun reply(usage: Usage?) = ModelReply(listOf(Part.Text("ok")), StopReason.EndTurn, usage)

    @Test fun recordsReportedUsageAndPassesReplyThrough() = runTest {
        val r = reply(Usage(100, 20, 60))
        val m = Plain { r }.metered(source, sink)
        assertSame(r, m.complete("s", user, emptyList()))
        assertEquals(listOf(source to Usage(100, 20, 60)), recorded)
    }

    @Test fun conversationUsesReportedCacheDenominatorAndLatestMainContext() = runTest {
        var totals = ConversationUsage()
        val meter = ConversationMeter { change -> totals = change(totals) }
        val main = Plain { reply(Usage(100, 12, 80)) }.metered(source, sink)
        val noCacheField = Plain { reply(Usage(900, 8)) }.metered(source, sink)
        val explicitMiss = Streaming(reply(Usage(300, 4, cacheReported = true))).metered(source, sink) as StreamingChatModel
        val ctx = com.orbit.assistant.core.agent.ContextBuilder()
        val messages = ctx.start("hello", memory = "memory", taskImages = listOf(Part.Image("private", width = 30, height = 25))).messages
        withContext(meter) {
            withContext(ConversationMeter.MainRequest(1)) { main.complete("abcd", messages, emptyList()) }
            val first = totals.latest!!
            assertEquals(1L, first.instructions)
            assertTrue(first.references > 0 && first.dialogue > 0)
            assertEquals(1L, first.toolsAndMedia)
            noCacheField.complete("auxiliary", user, emptyList())
            assertEquals(first, totals.latest)
            withContext(ConversationMeter.MainRequest(2)) { explicitMiss.completeStreaming("system", user, emptyList()) {} }
        }
        assertEquals(1300L, totals.input)
        assertEquals(24L, totals.output)
        assertEquals(400L, totals.cacheReportedInput)
        assertEquals(0.2, totals.cacheRate!!, 0.00001)
        assertEquals(2, totals.latest!!.step)
        assertEquals(8000, totals.latest!!.window)
        assertEquals(0L, totals.latest!!.references)
        assertTrue(totals.add(null, 1).partial)
        assertFalse(totals.add(null, 0).partial)
    }

    @Test fun keepsNameAndCapabilities() {
        val inner = Plain { reply(null) }
        val m = inner.metered(source, sink)
        assertEquals("plain-model", m.name)
        assertEquals(inner.capabilities, m.capabilities)
        assertFalse("\u4e0d\u652f\u6301\u9010\u6bb5\u6587\u5b57\u7684\u5957\u4e0a\u540e\u4e5f\u4e0d\u652f\u6301", m is StreamingChatModel)
        assertTrue("\u6ca1\u8c03\u7528\u5c31\u4e0d\u8bb0", recorded.isEmpty())
    }

    @Test fun nonHttpReplyDoesNotInventARequest() = runTest {
        Plain { reply(null) }.metered(source, sink).complete("s", user, emptyList())
        assertEquals(listOf<Pair<UsageSource, Usage?>>(source to null), recorded)
        assertEquals(listOf(0), attempts)
    }

    @Test fun localFailureIsRethrownWithoutAnHttpAttempt() = runTest {
        val err = ModelError.RateLimited(1000)
        val m = Plain { throw err }.metered(source, sink)
        try {
            m.complete("s", user, emptyList()); fail()
        } catch (e: ModelError.RateLimited) {
            assertSame(err, e)
        }
        assertEquals(listOf<Pair<UsageSource, Usage?>>(source to null), recorded)
        assertEquals(listOf(0), attempts)
    }

    @Test fun cancellationBeforeHttpIsRethrownWithoutAnAttempt() = runTest {
        val m = Plain { throw CancellationException("stop") }.metered(source, sink)
        try {
            m.complete("s", user, emptyList()); fail()
        } catch (e: CancellationException) {
            assertEquals("stop", e.message)
        }
        assertEquals(listOf<Pair<UsageSource, Usage?>>(source to null), recorded)
        assertEquals(listOf(0), attempts)
    }

    @Test fun exhaustedTaskBudgetRejectsPlainAndStreamingBeforeCallingOrRecording() = runTest {
        val tally = RunUsageTally(tokenBudget = 5)
        tally.add(Usage(3, 2), httpAttempts = 1)
        var plainCalls = 0
        val plain = Plain { plainCalls++; reply(Usage(1, 1)) }.metered(source, sink)
        val streamingInner = Streaming(reply(Usage(1, 1)))
        val streaming = streamingInner.metered(source, sink) as StreamingChatModel
        withContext(tally) {
            try {
                plain.complete("s", user, emptyList())
                fail("\u666e\u901a\u8c03\u7528\u5e94\u5728\u9884\u7b97\u68c0\u67e5\u5904\u505c\u6b62")
            } catch (_: ModelError.TaskBudgetExceeded) {}
            try {
                streaming.completeStreaming("s", user, emptyList()) {}
                fail("\u6d41\u5f0f\u8c03\u7528\u5e94\u5728\u9884\u7b97\u68c0\u67e5\u5904\u505c\u6b62")
            } catch (_: ModelError.TaskBudgetExceeded) {}
        }
        assertEquals(0, plainCalls)
        assertEquals(0, streamingInner.calls)
        assertTrue("\u62d2\u7edd\u7684\u8c03\u7528\u4e0d\u5199\u603b\u8d26", recorded.isEmpty())
        assertTrue("\u62d2\u7edd\u7684\u8c03\u7528\u4e0d\u589e\u52a0\u5b9e\u9645\u8bf7\u6c42", attempts.isEmpty())
        assertEquals("\u62d2\u7edd\u7684\u8c03\u7528\u4e0d\u589e\u52a0\u903b\u8f91\u8c03\u7528", 1, tally.event(1).calls)
        assertEquals(5L, tally.totalTokens())
    }

    @Test fun dailyBudgetGuardRunsBeforeTheDelegateAndLedger() = runTest {
        var calls = 0
        val model = Plain { calls++; reply(Usage(1, 1)) }.metered(source, sink) {
            throw ModelError.DailyBudgetExceeded("\u670d\u52a1\u5546\u7532", 10_000, 10_000)
        }
        try {
            model.complete("s", user, emptyList())
            fail("\u6bcf\u65e5\u9884\u7b97\u5e94\u5728\u8bf7\u6c42\u524d\u62d2\u7edd")
        } catch (_: ModelError.DailyBudgetExceeded) {}
        assertEquals(0, calls)
        assertTrue(recorded.isEmpty())
        assertTrue(attempts.isEmpty())
    }

    @Test fun streamingStaysStreamingAndForwardsText() = runTest {
        val m = Streaming(reply(Usage(5, 6))).metered(source, sink)
        assertTrue(m is StreamingChatModel)
        assertTrue(m.capabilities.vision)
        val texts = mutableListOf<String>()
        val r = (m as StreamingChatModel).completeStreaming("s", user, emptyList(), texts::add)
        assertEquals(listOf("\u4e00", "\u4e00\u4e8c"), texts)
        assertEquals(Usage(5, 6), r.usage)
        assertEquals(listOf(source to Usage(5, 6)), recorded)
    }

    @Test fun brokenSinkDoesNotBreakTheCall() = runTest {
        val r = reply(Usage(1, 1))
        val m = Plain { r }.metered(source, sink = { _, _ -> error("disk full") })
        assertSame(r, m.complete("s", user, emptyList()))
    }

    // \u975e HTTP \u6a21\u578b\u4ecd\u8bb0\u903b\u8f91\u8c03\u7528\u548c\u6700\u7ec8\u7528\u91cf,\u4f46\u4e0d\u80fd\u51ed\u7a7a\u589e\u52a0\u5b9e\u9645\u8bf7\u6c42;\u4e0d\u5728\u8fd0\u884c\u4e0a\u4e0b\u6587\u91cc\u7684\u8c03\u7528\u4e0d\u7b97
    @Test fun callsInsideARunAreTalliedForThatRun() = runTest {
        val tally = RunUsageTally()
        val ok = Plain { reply(Usage(100, 20, 60)) }.metered(source, sink)
        val silent = Plain { reply(null) }.metered(source, sink)
        val failing = Plain { throw ModelError.RateLimited(1000) }.metered(source, sink)
        kotlinx.coroutines.withContext(tally) {
            ok.complete("s", user, emptyList())
            silent.complete("s", user, emptyList())
            runCatching { failing.complete("s", user, emptyList()) }
        }
        ok.complete("s", user, emptyList())
        val e = tally.event(7)
        assertEquals(3, e.calls)
        assertEquals(0, e.httpCalls)
        assertEquals(2, e.unreported)
        assertEquals(0, e.httpUnreported)
        assertEquals(100L, e.inputTokens)
        assertEquals(20L, e.outputTokens)
        assertEquals(60L, e.cachedTokens)
        // \u603b\u8d26\u7167\u8bb0\u6bcf\u4e00\u6b21
        assertEquals(4, recorded.size)
    }
}
