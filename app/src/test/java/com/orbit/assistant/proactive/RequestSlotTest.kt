package com.orbit.assistant.proactive

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.NoticeInbox
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.TargetedModel
import com.orbit.assistant.core.proactive.TopicPoolData
import com.orbit.assistant.core.proactive.TriageConsent
import com.orbit.assistant.core.proactive.TriagePlanner
import com.orbit.assistant.core.proactive.TriageTarget
import com.orbit.assistant.core.model.usage.ProactiveBudget
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5224\u5b9a\u548c\u5f52\u7eb3\u5171\u7528\u4e00\u4e2a\u8bf7\u6c42\u4f4d:\u4e3b\u52a8\u80fd\u529b\u7684\u540e\u53f0\u8bf7\u6c42\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a,\u4e24\u8fb9\u90fd\u8f6e\u5f97\u5230\u3002 */
@OptIn(ExperimentalCoroutinesApi::class)
class RequestSlotTest {
    /** \u4e24\u8fb9\u5404\u4e00\u4e2a\u6a21\u578b,\u5728\u9014\u6570\u8bb0\u5728\u4e00\u8d77;\u6bcf\u6b21\u8c03\u7528\u90fd\u7b49\u6d4b\u8bd5\u653e\u884c\u3002 */
    private class Gauge {
        var inFlight = 0
        var most = 0
        val order = ArrayList<String>()
    }

    private class Held(private val who: String, private val gauge: Gauge, private val reply: String) : ChatModel {
        override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
        val gates = ArrayList<CompletableDeferred<Unit>>()
        val calls get() = gates.size
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            val gate = CompletableDeferred<Unit>().also { gates += it }
            gauge.order += who
            gauge.inFlight++
            gauge.most = maxOf(gauge.most, gauge.inFlight)
            try {
                gate.await()
            } finally {
                gauge.inFlight--
            }
            return ModelReply(listOf(Part.Text(reply)), StopReason.EndTurn, null)
        }
        fun finish(i: Int = gates.lastIndex) = gates[i].complete(Unit)
    }

    private class MemStore : TopicPoolStore {
        var data = TopicPoolData()
        override fun load() = data
        override fun save(data: TopicPoolData) { this.data = data }
        override fun dropBroken() {}
        override fun wipe() { data = TopicPoolData() }
    }

    private val target = TriageTarget("p1", "Provider", "m1")

    private inner class Env(val scope: TestScope, shared: Boolean = true, watch: Boolean = true) {
        val gauge = Gauge()
        val judge = Held("triage", gauge, """[{"id":"n1","decision":"ignore","reason":"r"}]""")
        val distil = Held("learn", gauge, """{"signals":[]}""")
        val locked = MutableStateFlow(false)
        val inbox = NoticeInbox(clock = { scope.testScheduler.currentTime }, zone = { ZoneOffset.UTC })
        private val slot = RequestSlot()
        private fun hooks(m: ChatModel) = TriageHooks(
            target = { target }, model = { TargetedModel(target, m) },
            tokensToday = { 0 }, callsToday = { 0 }, usageVersion = { MutableStateFlow(0L) }, busy = MutableStateFlow(false),
        )
        val triage = TriageRunner(
            inbox, hooks(judge), on = { true }, consent = { TriageConsent.of(target) },
            budgetLimit = { ProactiveBudget.DEFAULT_DAILY_LIMIT }, language = { "English" },
            clock = { scope.testScheduler.currentTime }, planner = TriagePlanner(zone = { ZoneOffset.UTC }, windowMs = 0),
            slot = if (shared) slot else RequestSlot(),
        )
        val learn = LearnRunner(
            hooks(distil), on = { true }, consent = { TriageConsent.of(target) },
            budgetLimit = { ProactiveBudget.DEFAULT_DAILY_LIMIT }, language = { "English" },
            eligible = { true }, slot = if (shared) slot else RequestSlot(), sensitive = { false }, store = MemStore(),
            clock = { scope.testScheduler.currentTime }, zone = { ZoneOffset.UTC },
        )

        var watches: List<kotlinx.coroutines.Job> = emptyList()

        /** \u5f00\u59cb\u770b\u5b88(\u548c ProactiveRuntime \u4e00\u6837,\u4e24\u8fb9\u5728\u540c\u4e00\u4e2a\u4f5c\u4e1a\u4e0b)\u3002 */
        fun start() {
            watches = listOf(
                scope.backgroundScope.launch { triage.watch(locked) { locked.value } },
                scope.backgroundScope.launch { learn.watch(locked) { locked.value } },
            )
            scope.runCurrent()
        }

        /** \u505c\u6b62\u770b\u5b88(\u5173\u6389\u529f\u80fd\u3001\u5b8c\u5168\u9000\u51fa)\u3002 */
        fun stop() {
            watches.forEach { it.cancel() }
            scope.runCurrent()
        }

        init {
            if (watch) start()
        }

        private var n = 0
        fun record(key: String = "k${++n}") = NoticeRecord(key, "com.chat", scope.testScheduler.currentTime + n, "title $key", "text $key")
    }

    // \u4e24\u8fb9\u540c\u65f6\u5230\u70b9:\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a(\u4e0d\u662f\u5404\u53d1\u5404\u7684\u3001\u540c\u65f6\u4e24\u4e2a\u8bf7\u6c42),\u5224\u5b9a\u5148\u53d1,\u53d1\u5b8c\u5f52\u7eb3\u63a5\u7740\u53d1,\u4e24\u8fb9\u90fd\u8f6e\u5f97\u5230
    @Test fun onlyOneBackgroundRequestAtATimeAndBothGetATurn() = runTest {
        val e = Env(this)
        // \u5f52\u7eb3\u5148\u6512\u591f\u4e00\u6279(\u8fd8\u6ca1\u5230\u5224\u5b9a\u7684\u90a3\u4e00\u6761)
        val batch = (1..LearnTuning.DUE_COUNT).map { e.record() }
        // \u540c\u4e00\u523b:\u5f52\u7eb3\u6512\u591f\u4e86,\u5224\u5b9a\u4e5f\u6709\u4e00\u6761\u5230\u70b9
        e.inbox.add(batch.first())
        batch.forEach(e.learn::capture)
        runCurrent()
        assertEquals(1, e.gauge.inFlight)
        assertEquals(listOf("triage"), e.gauge.order)
        assertTrue(e.triage.requestActive)
        assertFalse(e.learn.requestActive)
        // \u5224\u5b9a\u53d1\u5b8c:\u5f52\u7eb3\u63a5\u7740\u53d1
        e.judge.finish()
        runCurrent()
        assertEquals(listOf("triage", "learn"), e.gauge.order)
        assertTrue(e.learn.requestActive)
        e.distil.finish()
        runCurrent()
        assertEquals(0, e.gauge.inFlight)
        assertEquals(1, e.gauge.most)
        assertEquals(0, e.learn.state.value.pending)
        assertEquals(1, e.triage.state.value.counts.judged)
    }

    // \u5f52\u7eb3\u5728\u53d1\u7684\u65f6\u5019\u5224\u5b9a\u5230\u70b9:\u7b49\u7740,\u4e0d\u62a2;\u5f52\u7eb3\u53d1\u5b8c,\u5224\u5b9a\u5148\u53d1,\u5f52\u7eb3\u7684\u4e0b\u4e00\u6279\u6392\u5728\u540e\u9762
    @Test fun triageWaitsForLearningAndThenGoesFirst() = runTest {
        val e = Env(this)
        repeat(2 * LearnTuning.DUE_COUNT) { e.learn.capture(e.record()) }
        runCurrent()
        assertEquals(listOf("learn"), e.gauge.order)
        e.inbox.add(e.record("late"))
        runCurrent()
        assertFalse(e.triage.requestActive)
        assertEquals(0, e.judge.calls)
        assertEquals(1, e.gauge.inFlight)
        e.distil.finish()
        runCurrent()
        assertEquals(listOf("learn", "triage"), e.gauge.order)
        e.judge.finish()
        runCurrent()
        assertEquals(listOf("learn", "triage", "learn"), e.gauge.order)
        e.distil.finish()
        runCurrent()
        assertEquals(1, e.gauge.most)
    }

    // \u5728\u53d1\u7684\u88ab\u53d6\u6d88(\u9501\u5c4f):\u4f4d\u5b50\u653e\u5f00;\u89e3\u9501\u540e\u7167\u5e38,\u4e00\u6b21\u8fd8\u662f\u53ea\u53d1\u4e00\u4e2a
    @Test fun aCancelledRequestFreesTheSlot() = runTest {
        val e = Env(this)
        val batch = (1..LearnTuning.DUE_COUNT).map { e.record() }
        e.inbox.add(batch.first())
        batch.forEach(e.learn::capture)
        runCurrent()
        assertTrue(e.triage.requestActive)
        e.locked.value = true
        runCurrent()
        assertFalse(e.triage.requestActive)
        assertFalse(e.learn.requestActive)
        assertEquals(0, e.gauge.inFlight)
        e.locked.value = false
        runCurrent()
        assertEquals(1, e.gauge.inFlight)
        e.judge.finish()
        runCurrent()
        e.distil.finish()
        runCurrent()
        assertEquals(1, e.gauge.most)
        assertEquals(0, e.learn.state.value.pending)
    }

    // \u5bf9\u7167:\u5404\u7528\u5404\u7684\u4f4d\u5b50\u65f6,\u4e24\u8fb9\u4f1a\u540c\u65f6\u5404\u53d1\u4e00\u4e2a——\u5171\u7528\u4e00\u4e2a\u4f4d\u5b50\u9632\u7684\u5c31\u662f\u8fd9\u4e2a
    @Test fun withoutASharedSlotBothWouldSendAtOnce() = runTest {
        val e = Env(this, shared = false)
        val batch = (1..LearnTuning.DUE_COUNT).map { e.record() }
        e.inbox.add(batch.first())
        batch.forEach(e.learn::capture)
        runCurrent()
        assertEquals(2, e.gauge.most)
    }

    // \u4f4d\u5b50\u7a7a\u7740\u65f6\u4e24\u8fb9\u540c\u65f6\u5230\u70b9:\u8c01\u5148\u770b\u5230\u8c01\u5148\u53d1(\u8fd9\u91cc\u662f\u5f52\u7eb3\u5148\u6512\u591f),\u53e6\u4e00\u8fb9\u7b49\u5b83\u53d1\u5b8c——\u4e00\u6b21\u8fd8\u662f\u53ea\u6709\u4e00\u4e2a
    @Test fun atATieWhoeverLooksFirstSendsFirst() = runTest {
        val e = Env(this)
        val batch = (1..LearnTuning.DUE_COUNT).map { e.record() }
        batch.forEach(e.learn::capture)
        e.inbox.add(batch.first())
        runCurrent()
        assertEquals(listOf("learn"), e.gauge.order)
        assertFalse(e.triage.requestActive)
        e.distil.finish()
        runCurrent()
        assertEquals(listOf("learn", "triage"), e.gauge.order)
        e.judge.finish()
        runCurrent()
        assertEquals(1, e.gauge.most)
    }

    // \u770b\u5b88\u505c\u4e0b(\u5173\u6389\u529f\u80fd\u3001\u5b8c\u5168\u9000\u51fa)\u65f6\u5224\u5b9a\u5728\u53d1\u3001\u5f52\u7eb3\u7b49\u7740:\u4e24\u8fb9\u90fd\u6536\u4f4f,\u4e0d\u8d81\u673a\u591a\u53d1\u4e00\u4e2a;\u518d\u5f00\u59cb\u770b\u5b88,\u4e24\u8fb9\u7167\u5e38\u5404\u8f6e\u4e00\u6b21
    @Test fun stoppingAndRestartingTheWatchKeepsOneAtATime() = runTest {
        val e = Env(this)
        val batch = (1..LearnTuning.DUE_COUNT).map { e.record() }
        e.inbox.add(batch.first())
        batch.forEach(e.learn::capture)
        runCurrent()
        assertEquals(listOf("triage"), e.gauge.order)
        e.stop()
        assertEquals(listOf("triage"), e.gauge.order)
        assertEquals(0, e.gauge.inFlight)
        assertFalse(e.triage.requestActive)
        assertFalse(e.learn.requestActive)
        assertEquals(LearnTuning.DUE_COUNT, e.learn.state.value.pending)
        e.start()
        assertEquals(1, e.gauge.inFlight)
        // \u4e24\u8fb9\u90fd\u53d1\u5b8c:\u5404\u8f6e\u5230\u4e00\u6b21,\u6ca1\u6709\u540c\u65f6\u5728\u53d1\u7684
        repeat(4) {
            e.judge.gates.lastOrNull()?.complete(Unit)
            e.distil.gates.lastOrNull()?.complete(Unit)
            runCurrent()
        }
        assertEquals(0, e.gauge.inFlight)
        assertEquals(1, e.gauge.most)
        assertEquals(0, e.learn.state.value.pending)
        assertEquals(1, e.triage.state.value.counts.judged)
        assertTrue("learn" in e.gauge.order.drop(1) && "triage" in e.gauge.order.drop(1))
    }
}
