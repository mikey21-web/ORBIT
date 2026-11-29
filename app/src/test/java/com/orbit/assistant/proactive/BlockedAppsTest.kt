package com.orbit.assistant.proactive

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.NoticeHints
import com.orbit.assistant.core.proactive.NoticeInbox
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.NoticeTriage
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

/** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u7981\u7528\u4e00\u4e2a App \u4e4b\u540e:\u5b83\u5df2\u6536\u7684\u8bb0\u5f55\u3001\u5f85\u5224\u5b9a\u3001\u63d0\u9192\u3001\u5f85\u5f52\u7eb3\u7684\u4e8b\u4ef6\u90fd\u53bb\u6389,\u5728\u53d1\u7684\u8bf7\u6c42\u53d6\u6d88,\u4e0d\u518d\u53d1\u5b83\u7684\u3002 */
@OptIn(ExperimentalCoroutinesApi::class)
class BlockedAppsTest {
    private class Fake(var reply: String) : ChatModel {
        override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
        val packages = mutableListOf<String>()
        var gate: CompletableDeferred<Unit>? = null
        var cancelled = 0
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            val text = (messages.single().parts.single() as Part.Text).text
            packages += Regex("App package: (\\S+)").find(text)!!.groupValues[1]
            try {
                gate?.await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled++
                throw e
            }
            return ModelReply(listOf(Part.Text(reply)), StopReason.EndTurn, null)
        }
    }

    private class MemStore : TopicPoolStore {
        var data = TopicPoolData()
        override fun load() = data
        override fun save(data: TopicPoolData) { this.data = data }
        override fun dropBroken() {}
        override fun wipe() { data = TopicPoolData() }
    }

    private val target = TriageTarget("p1", "Provider", "m1")

    private inner class Env(val scope: TestScope) {
        val allowed = setOf("com.chat", "com.other")
        val blocked = HashSet<String>()
        /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bfb\u4e0d\u8bfb\u5f97\u51fa\u6765\u3002 */
        var known = true
        val gate get() = AppGate(known, blocked.toSet())
        val locked = MutableStateFlow(false)
        val busy = MutableStateFlow(false)
        val inbox = NoticeInbox(clock = { scope.testScheduler.currentTime }, zone = { ZoneOffset.UTC })
        val hints = NoticeHints()
        val judge = Fake("""{"items":[{"id":"n1","decision":"surface","reason":"r"},{"id":"n2","decision":"surface","reason":"r"}]}""")
        val distil = Fake("""{"signals":[]}""")
        private fun hooks(m: ChatModel) = TriageHooks(
            target = { target }, model = { TargetedModel(target, m) },
            tokensToday = { 0 }, callsToday = { 0 }, usageVersion = { MutableStateFlow(0L) }, busy = busy,
        )
        val triage = TriageRunner(
            inbox, hooks(judge), on = { true }, consent = { TriageConsent.of(target) },
            budgetLimit = { ProactiveBudget.DEFAULT_DAILY_LIMIT }, language = { "English" },
            clock = { scope.testScheduler.currentTime }, planner = TriagePlanner(zone = { ZoneOffset.UTC }),
            suspended = { !known },
        )
        val learn = LearnRunner(
            hooks(distil), on = { true }, consent = { TriageConsent.of(target) },
            budgetLimit = { ProactiveBudget.DEFAULT_DAILY_LIMIT }, language = { "English" },
            eligible = { BlockedApps.learnEligible(it, allowed, emptySet(), blocked) },
            suspended = { !known },
            sensitive = { false }, store = MemStore(),
            clock = { scope.testScheduler.currentTime }, zone = { ZoneOffset.UTC },
        )

        init {
            scope.backgroundScope.launch { triage.watch(locked) { locked.value } }
            scope.backgroundScope.launch { learn.watch(locked) { locked.value } }
            scope.runCurrent()
        }

        private var n = 0
        /** \u7167 ProactiveRuntime.admit \u90a3\u6837\u6536\u4e00\u6761:\u8fdb\u6536\u4ef6\u7bb1,\u4e5f\u8fdb\u5f52\u7eb3\u7684\u7f13\u51b2\u3002 */
        fun post(pkg: String) {
            n++
            val r = NoticeRecord("$pkg-$n", pkg, scope.testScheduler.currentTime + n, "title $n", "text $n")
            if (BlockedApps.readable(pkg, allowed, gate) && BlockedApps.admits(r, allowed, gate)) {
                inbox.add(r)
                learn.capture(r)
            }
            scope.runCurrent()
        }

        fun syncHints() = hints.sync(inbox.state.value.records, triage.state.value.marks, true)

        fun block(pkg: String) {
            blocked += pkg
            changed()
        }

        /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bfb\u4e0d\u51fa\u6765\u4e86 / \u53c8\u8bfb\u5f97\u51fa\u6765\u4e86\u3002 */
        fun access(known: Boolean) {
            this.known = known
            changed()
        }

        /** \u7167 ProactiveRuntime \u6536\u5230\u300c\u5e94\u7528\u8bbf\u95ee\u53d8\u4e86\u300d\u90a3\u6837\u505a\u3002 */
        private fun changed() {
            BlockedApps.accessChanged(gate, inbox, triage, learn)
            scope.runCurrent()
        }
    }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test fun learnEligibilityHonoursTheBlockedSet() {
        assertTrue(BlockedApps.learnEligible("com.chat", setOf("com.chat"), emptySet(), emptySet()))
        assertFalse(BlockedApps.learnEligible("com.chat", setOf("com.chat"), emptySet(), setOf("com.chat")))
        assertFalse(BlockedApps.learnEligible("com.chat", setOf("com.chat"), setOf("com.chat"), emptySet()))
        assertFalse(BlockedApps.learnEligible("com.chat", emptySet(), emptySet(), emptySet()))
        assertFalse(BlockedApps.learnEligible("com.orbit.assistant", setOf("com.orbit.assistant"), emptySet(), emptySet()))
    }

    @Test fun blockingPurgesQueuedRecordsHintsAndEvents() = runTest {
        val e = Env(this)
        // \u5148\u6709\u4e00\u6761\u5224\u6210\u503c\u5f97\u63d0\u9192\u3001\u5728\u63d0\u9192\u5217\u8868\u91cc
        e.post("com.chat")
        wait(TriagePlanner.WINDOW_MS)
        e.syncHints()
        assertEquals(1, e.hints.state.value.list.size)
        // \u518d\u6765\u51e0\u6761\u5f85\u5224\u5b9a\u3001\u5f85\u5f52\u7eb3\u7684
        e.post("com.chat"); e.post("com.other")
        assertEquals(2, e.triage.state.value.counts.pending)
        assertEquals(3, e.learn.state.value.pending)
        e.block("com.chat")
        assertTrue(e.inbox.state.value.records.none { it.packageName == "com.chat" })
        assertEquals(1, e.triage.state.value.counts.pending)
        assertTrue(e.triage.state.value.marks.keys.none { it.startsWith("com.chat") })
        e.syncHints()
        assertTrue(e.hints.state.value.list.isEmpty())
        assertEquals(1, e.learn.state.value.pending)
        assertEquals(1, e.learn.state.value.buffered)
        // \u51d1\u6279\u5230\u70b9\u3001\u5f52\u7eb3\u5230\u671f:\u53ea\u53d1\u522b\u7684 App \u7684
        wait(TriagePlanner.WINDOW_MS)
        wait(LearnTuning.DUE_AGE_MS)
        e.post("com.other")
        assertEquals(listOf("com.chat", "com.other"), e.judge.packages)
        assertTrue(e.distil.packages.none { it == "com.chat" })
    }

    @Test fun blockingCancelsRequestsInFlightForThatApp() = runTest {
        val e = Env(this)
        e.judge.gate = CompletableDeferred()
        e.distil.gate = CompletableDeferred()
        repeat(LearnTuning.DUE_COUNT) { e.post("com.chat") }
        assertTrue(e.learn.requestActive)
        wait(TriagePlanner.WINDOW_MS)
        assertTrue(e.triage.requestActive)
        e.block("com.chat")
        assertFalse(e.triage.requestActive)
        assertFalse(e.learn.requestActive)
        assertEquals(1, e.judge.cancelled)
        assertEquals(1, e.distil.cancelled)
        assertEquals(0, e.learn.state.value.buffered)
        assertTrue(e.inbox.state.value.records.isEmpty())
        // \u653e\u884c\u4e5f\u6ca1\u6709\u7ed3\u679c\u3001\u4e5f\u4e0d\u518d\u53d1
        e.judge.gate!!.complete(Unit)
        e.distil.gate!!.complete(Unit)
        wait(24 * 3_600_000L)
        assertTrue(e.triage.state.value.marks.isEmpty())
        assertEquals(listOf("com.chat"), e.judge.packages)
        assertEquals(listOf("com.chat"), e.distil.packages)
    }

    @Test fun blockingAnotherAppLeavesTheRequestAlone() = runTest {
        val e = Env(this)
        e.judge.gate = CompletableDeferred()
        e.post("com.chat")
        wait(TriagePlanner.WINDOW_MS)
        assertTrue(e.triage.requestActive)
        e.block("com.other")
        assertTrue(e.triage.requestActive)
        e.judge.gate!!.complete(Unit)
        runCurrent()
        assertEquals(1, e.triage.state.value.marks.size)
    }

    // ---- \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u90a3\u4efd\u8bbe\u7f6e\u8bfb\u4e0d\u51fa\u6765:\u4e0d\u77e5\u9053\u54ea\u4e9b App \u4e0d\u8ba9\u78b0,\u6574\u4e2a\u505c\u7740,\u6512\u4e0b\u7684\u4e0d\u52a8 ----

    @get:org.junit.Rule val tmp = org.junit.rules.TemporaryFolder()

    @Test fun unreadableAppAccessReadsNoNotifications() {
        val broken = java.io.File(tmp.root, "broken.json").apply { writeText("{broken") }
        val state = com.orbit.assistant.settings.AppAccessStore(broken).current()
        assertFalse(state.available)
        // \u8bfb\u4e0d\u51fa\u6765\u65f6\u90a3\u4efd\u300c\u7981\u7528\u7684\u300d\u662f\u7a7a\u7684:\u53ea\u770b\u5b83\u4f1a\u5f53\u6210\u4e00\u4e2a\u90fd\u6ca1\u7981\u7528
        assertTrue(state.blocked.isEmpty())
        val unknown = AppGate.of(state)
        assertFalse(unknown.known)
        val r = NoticeRecord("k", "com.chat", 1L, "title", "text")
        assertFalse(BlockedApps.readable("com.chat", setOf("com.chat"), unknown))
        assertFalse(BlockedApps.admits(r, setOf("com.chat"), unknown))
        // \u6ca1\u6709\u90a3\u4efd\u6587\u4ef6\u662f\u8bfb\u5f97\u51fa\u6765\u7684(\u4e00\u4e2a\u90fd\u6ca1\u7981\u7528)
        val fresh = com.orbit.assistant.settings.AppAccessStore(java.io.File(tmp.root, "none.json")).current()
        val known = AppGate.of(fresh)
        assertTrue(known.known)
        assertTrue(BlockedApps.readable("com.chat", setOf("com.chat"), known))
        assertTrue(BlockedApps.admits(r, setOf("com.chat"), known))
        assertFalse(BlockedApps.readable("com.chat", setOf("com.chat"), known.copy(blocked = setOf("com.chat"))))
    }

    @Test fun unreadableAppAccessStopsRequestsAndKeepsWhatIsQueued() = runTest {
        val e = Env(this)
        // \u8fd9\u4e00\u6279\u6709 DUE_COUNT \u6761:\u5224\u5b9a\u7684\u56de\u590d\u7ed9\u6bcf\u4e00\u6761\u90fd\u5224\u4e0a(\u9ed8\u8ba4\u7684\u5047\u56de\u590d\u53ea\u5224\u524d\u4e24\u6761,\u5176\u4f59\u7684\u4f1a\u7b97\u5931\u8d25\u518d\u53d1)
        e.judge.reply = (1..LearnTuning.DUE_COUNT).joinToString(",", """{"items":[""", "]}") { """{"id":"n$it","decision":"ignore","reason":"r"}""" }
        e.judge.gate = CompletableDeferred()
        e.distil.gate = CompletableDeferred()
        repeat(LearnTuning.DUE_COUNT) { e.post("com.chat") }
        wait(TriagePlanner.WINDOW_MS)
        assertTrue(e.triage.requestActive)
        assertTrue(e.learn.requestActive)
        val records = e.inbox.state.value.records.size
        assertEquals(LearnTuning.DUE_COUNT, records)
        val buffered = e.learn.state.value.buffered

        e.access(known = false)
        // \u5728\u53d1\u7684\u4e24\u4e2a\u8bf7\u6c42\u90fd\u505c\u4e86;\u6536\u4ef6\u7bb1\u91cc\u7684\u3001\u5f85\u5f52\u7eb3\u7684\u4e00\u6761\u6ca1\u5c11
        assertFalse(e.triage.requestActive)
        assertFalse(e.learn.requestActive)
        assertEquals(1, e.judge.cancelled)
        assertEquals(1, e.distil.cancelled)
        assertEquals(TriageStatus.Suspended, e.triage.state.value.status)
        assertEquals(LearnStatus.Suspended, e.learn.state.value.status)
        assertEquals(records, e.inbox.state.value.records.size)
        assertEquals(buffered, e.learn.state.value.buffered)
        assertEquals(buffered, e.learn.state.value.pending)
        // \u8fd9\u671f\u95f4\u6765\u7684\u901a\u77e5\u4e0d\u6536;\u7b49\u591a\u4e45\u90fd\u4e0d\u53d1
        e.post("com.chat"); e.post("com.other")
        wait(24 * 3_600_000L)
        assertEquals(records, e.inbox.state.value.records.size)
        assertEquals(buffered, e.learn.state.value.buffered)
        assertEquals(1, e.judge.packages.size)
        assertEquals(1, e.distil.packages.size)

        // \u8bfb\u5f97\u51fa\u6765\u4e86:\u63a5\u7740\u505a,\u539f\u6765\u90a3\u4e9b\u91cd\u65b0\u53d1
        e.judge.gate = null
        e.distil.gate = null
        e.access(known = true)
        wait(TriagePlanner.WINDOW_MS)
        // \u505c\u4e0b\u7684\u90a3\u6b21\u4e0d\u7b97\u5931\u8d25,\u4e5f\u6ca1\u6709\u522b\u7684\u91cd\u53d1:\u5f52\u7eb3\u91cd\u53d1\u90a3\u4e00\u6279;\u5224\u5b9a\u4e00\u6279\u6700\u591a MAX_BATCH \u6761,\u8fd9\u4e9b\u5206\u4e24\u6279\u53d1\u5b8c
        assertTrue(LearnTuning.DUE_COUNT in NoticeTriage.MAX_BATCH + 1..2 * NoticeTriage.MAX_BATCH)
        assertEquals(listOf("com.chat", "com.chat", "com.chat"), e.judge.packages)
        assertEquals(listOf("com.chat", "com.chat"), e.distil.packages)
        val c = e.triage.state.value.counts
        assertEquals(0, c.pending)
        assertEquals(0, c.failed)
        assertEquals(records, c.judged)
        assertEquals(0, e.learn.state.value.pending)
        assertEquals(0, e.learn.state.value.feed.getValue("com.chat").failed)
    }

    // \u8bfb\u4e0d\u51fa\u6765\u7684\u90a3\u4e00\u9635\u91cc\u7528\u6237\u628a\u5b83\u91cd\u7f6e\u3001\u53c8\u7981\u7528\u4e86\u4e00\u4e2a App:\u8bfb\u5f97\u51fa\u6765\u65f6\u5148\u6e05\u6389\u5b83\u7684,\u518d\u63a5\u7740\u505a,\u4e0d\u4f1a\u628a\u5b83\u7684\u53d1\u51fa\u53bb
    @Test fun whenAppAccessComesBackTheBlockedAppIsPurgedBeforeAnythingIsSent() = runTest {
        val e = Env(this)
        // \u8fd8\u6ca1\u51d1\u591f\u4e00\u6279\u3001\u6ca1\u5230\u70b9:\u90fd\u5728\u6392\u961f
        e.post("com.chat"); e.post("com.chat"); e.post("com.other")
        e.access(known = false)
        wait(24 * 3_600_000L)
        assertTrue(e.judge.packages.isEmpty())
        assertTrue(e.distil.packages.isEmpty())
        assertEquals(3, e.inbox.state.value.records.size)
        e.blocked += "com.chat"
        e.access(known = true)
        wait(TriagePlanner.WINDOW_MS)
        wait(LearnTuning.DUE_AGE_MS)
        e.post("com.other")
        assertTrue(e.inbox.state.value.records.none { it.packageName == "com.chat" })
        assertEquals(listOf("com.other"), e.judge.packages.distinct())
        assertEquals(listOf("com.other"), e.distil.packages.distinct())
    }
}
