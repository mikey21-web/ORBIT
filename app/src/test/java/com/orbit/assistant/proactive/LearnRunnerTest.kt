package com.orbit.assistant.proactive

import android.service.notification.NotificationListenerService
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.proactive.ContactDrop
import com.orbit.assistant.core.proactive.ContactPoolData
import com.orbit.assistant.core.proactive.ContactRelation
import com.orbit.assistant.core.proactive.DigestData
import com.orbit.assistant.core.proactive.DayDigest
import com.orbit.assistant.core.proactive.DigestLine
import com.orbit.assistant.core.proactive.DigestNote
import com.orbit.assistant.core.proactive.LearnLevel
import com.orbit.assistant.core.proactive.SourceTier
import com.orbit.assistant.core.proactive.SpanKind
import com.orbit.assistant.core.proactive.TopicPool
import com.orbit.assistant.core.proactive.LearnDrop
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.SpanDigest
import com.orbit.assistant.core.proactive.DigestLevel
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.NoticeJournal
import com.orbit.assistant.core.proactive.NoticeEntry
import com.orbit.assistant.core.proactive.ProactiveCall
import com.orbit.assistant.core.proactive.NoticeJournalData
import com.orbit.assistant.core.proactive.NoticeMessage
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.ObservedContact
import com.orbit.assistant.core.proactive.ObservedTopic
import com.orbit.assistant.core.proactive.TopicKind
import com.orbit.assistant.core.proactive.TargetedModel
import com.orbit.assistant.core.proactive.TopicPoolData
import com.orbit.assistant.core.proactive.TriageConsent
import com.orbit.assistant.core.proactive.TriageTarget
import com.orbit.assistant.core.model.usage.ProactiveBudget
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LearnRunnerTest {
    private class Fake(var reply: () -> String = { """{"signals":[]}""" }) : ChatModel {
        override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
        val calls = mutableListOf<List<Message>>()
        val tools = mutableListOf<List<ToolSpec>>()
        var gate: CompletableDeferred<Unit>? = null
        var cancelled = 0
        var error: Exception? = null
        /** \u8bbe\u4e86\u5c31\u5728\u4e0b\u4e00\u6b21\u8c03\u7528\u91cc\u4e0d\u7406\u53d6\u6d88:\u7b49\u5b83\u653e\u884c\u540e\u629b\u300c\u9884\u7b97\u7528\u5b8c\u300d(\u53ea\u7528\u4e00\u6b21)\u3002 */
        var late: CompletableDeferred<Unit>? = null
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            calls += messages
            this.tools += tools
            error?.let { throw it }
            late?.let { d ->
                late = null
                withContext(NonCancellable) { d.await() }
                throw ModelError.ProactiveBudgetExceeded(1, 1)
            }
            try {
                gate?.await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled++
                throw e
            }
            // \u5206\u6bb5\u5f52\u7eb3(\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7684\u7b2c 1 \u7ea7)\u7684\u8bf7\u6c42\u53e6\u7ed9\u56de\u590d
            val text = (messages.single().parts.single() as Part.Text).text
            val out = when {
                text.startsWith("Language for notes") -> notesReply()
                isSpan(text, "Week") -> weekReply()
                isSpan(text, "Month") -> monthReply()
                text.startsWith("Language for the digest") -> dayReply()
                else -> reply()
            }
            return ModelReply(listOf(Part.Text(out)), StopReason.EndTurn, null)
        }
        var notesReply: () -> String = { """{"notes":[]}""" }
        /** \u5f53\u65e5\u5f52\u7eb3(\u7b2c 2 \u7ea7)\u7684\u8bf7\u6c42\u7684\u56de\u590d\u3002 */
        var dayReply: () -> String = { """{"lines":[]}""" }
        /** \u5468\u5f52\u7eb3(\u7b2c 3 \u7ea7)\u3001\u6708\u5f52\u7eb3(\u7b2c 4 \u7ea7)\u7684\u8bf7\u6c42\u7684\u56de\u590d\u3002 */
        var weekReply: () -> String = { """{"lines":[]}""" }
        var monthReply: () -> String = { """{"lines":[]}""" }
        /** \u5468\u3001\u6708\u5f52\u7eb3\u7684\u8f93\u5165\u7b2c\u4e8c\u884c\u5199\u7740\u662f\u54ea\u4e00\u5468\u3001\u54ea\u4e2a\u6708\u3002 */
        private fun isSpan(text: String, what: String) = text.startsWith("Language for the digest") && text.lineSequence().drop(1).firstOrNull()?.startsWith("$what: ") == true
        /** \u7b2c [i] \u6b21\u8bf7\u6c42\u662f\u54ea\u4e00\u79cd:learn(\u5f52\u7eb3\u8bdd\u9898)\u3001notes(\u5206\u6bb5\u5f52\u7eb3)\u3001day(\u5f53\u65e5\u5f52\u7eb3)\u3001week\u3001month\u3002 */
        fun kind(i: Int) = when {
            input(i).startsWith("Language for notes") -> "notes"
            isSpan(input(i), "Week") -> "week"
            isSpan(input(i), "Month") -> "month"
            input(i).startsWith("Language for the digest") -> "day"
            else -> "learn"
        }
        val kinds get() = calls.indices.map(::kind)
        fun isNotes(i: Int) = input(i).startsWith("Language for notes")
        fun input(i: Int) = (calls[i].single().parts.single() as Part.Text).text
        fun packages() = calls.indices.map { Regex("App package: (\\S+)").find(input(it))!!.groupValues[1] }
    }

    private class MemStore : TopicPoolStore {
        var data = TopicPoolData()
        var saves = 0
        var failLoad = false
        var failSave = false
        /** \u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u6709\u51e0\u4efd\u3001\u6574\u4efd\u5220\u8fc7\u51e0\u6b21\u3002 */
        var brokenCopies = 0
        var wipes = 0
        override fun load(): TopicPoolData {
            if (failLoad) throw java.security.KeyStoreException("busy")
            return data
        }
        var onSave: () -> Unit = {}
        override fun save(data: TopicPoolData) {
            if (failSave) throw java.io.IOException("disk")
            this.data = data; saves++; onSave()
        }
        override fun dropBroken() { brokenCopies = 0 }
        var failWipe = false
        override fun wipe() {
            if (failWipe) throw java.io.IOException("could not delete")
            data = TopicPoolData(); brokenCopies = 0; wipes++
        }
    }

    private class MemJournal : NoticeJournalStore {
        var data: NoticeJournalData? = null
        var saves = 0
        var wipes = 0
        var failLoad = false
        var failSave = false
        var failWipe = false
        override fun load(): NoticeJournalData? {
            if (failLoad) throw java.security.KeyStoreException("busy")
            return data
        }
        override fun save(data: NoticeJournalData) {
            if (failSave) throw java.io.IOException("disk")
            this.data = data; saves++
        }
        override fun wipe() {
            if (failWipe) throw java.io.IOException("could not delete")
            data = null; wipes++
        }
        val texts get() = data?.entries.orEmpty().map { it.text }
    }

    private class MemDigest : DigestStore {
        var data = DigestData()
        var saves = 0
        var wipes = 0
        var failLoad = false
        /** \u5b58\u76d8\u8fd9\u4e00\u6b65\u51fa\u9519(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b);[saveAttempts] \u8fde\u6ca1\u5b58\u4e0a\u7684\u4e5f\u6570\u3002 */
        var failSave = false
        var saveAttempts = 0
        override fun load(): DigestData {
            if (failLoad) throw java.security.KeyStoreException("busy")
            return data
        }
        override fun save(data: DigestData) {
            saveAttempts++
            if (failSave) throw java.io.IOException("disk")
            this.data = data; saves++
        }
        var failWipe = false
        override fun wipe() {
            if (failWipe) throw java.io.IOException("could not delete")
            data = DigestData(); wipes++
        }
        val texts get() = data.notes.map { it.text }
    }

    private class MemPurges : LearnPurges {
        /** \u5199\u8fc7\u51e0\u6b21(\u6bcf\u5199\u4e00\u6b21\u5c31\u662f\u4e00\u6b21\u504f\u597d\u843d\u76d8)\u3002 */
        var writes = 0
        /** \u8bdd\u9898\u90a3\u4efd\u4e0b\u4e00\u6b21\u5199\u4e0a\u4e4b\u540e\u8981\u505a\u7684\u4e8b(\u53ea\u505a\u4e00\u6b21):\u6a21\u62df\u5199\u5b8c\u8fd9\u4e00\u7b14\u8fdb\u7a0b\u5c31\u6ca1\u4e86\u3002 */
        var afterTopicWrite: (() -> Unit)? = null
        override var topicPurges: Set<String> = emptySet()
            set(v) { field = v; writes++; afterTopicWrite?.also { afterTopicWrite = null }?.invoke() }
        override var contactPurges: Set<String> = emptySet()
            set(v) { field = v; writes++ }
        override var digestPurges: Set<String> = emptySet()
            set(v) { field = v; writes++ }
        override var journalPurges: Set<String> = emptySet()
            set(v) { field = v; writes++ }
    }

    private class MemContacts : ContactPoolStore {
        var data = ContactPoolData()
        var saves = 0
        var failLoad = false
        var failSave = false
        var brokenCopies = 0
        var wipes = 0
        override fun load(): ContactPoolData {
            if (failLoad) throw java.security.KeyStoreException("busy")
            return data
        }
        var onSave: () -> Unit = {}
        override fun save(data: ContactPoolData) {
            if (failSave) throw java.io.IOException("disk")
            this.data = data; saves++; onSave()
        }
        override fun dropBroken() { brokenCopies = 0 }
        var failWipe = false
        override fun wipe() {
            if (failWipe) throw java.io.IOException("could not delete")
            data = ContactPoolData(); brokenCopies = 0; wipes++
        }
    }

    private val target = TriageTarget("p1", "Provider", "m1")
    private val start = 20_000 * LearnTuning.DAY_MS

    private inner class Env(val scope: TestScope) {
        val locked = MutableStateFlow(false)
        val busy = MutableStateFlow(false)
        var on = true
        var sensitive = false
        val contacts = MemContacts()
        var consent: TriageConsent? = TriageConsent.of(target)
        var effective: TriageTarget? = target
        /** \u5efa\u6a21\u578b\u90a3\u4e00\u6b21\u8bfb\u5230\u7684\u76ee\u6807(null \u65f6\u540c [effective])\u3002 */
        var built: TriageTarget? = null
        val model = Fake()
        val store = MemStore()
        var calls = 0L
        /** \u5efa\u6a21\u578b(\u8981\u89e3\u5bc6 Key)\u8fd9\u4e00\u6b65\u51fa\u9519\u3002 */
        var buildFails = false
        /** \u8bfb\u300c\u73b0\u5728\u914d\u7684\u662f\u54ea\u4e2a\u6a21\u578b\u300d\u8fd9\u4e00\u6b65\u51fa\u9519(\u914d\u7f6e\u4e00\u65f6\u8bfb\u4e0d\u51fa\u6765)\u3002 */
        var targetFails = false
        /** \u8bfb\u9501\u5c4f\u72b6\u6001\u8fd9\u4e00\u6b65\u51fa\u9519\u3002 */
        var lockReadFails = false
        var builds = 0
        /** \u6bcf\u6b21\u5efa\u6a21\u578b\u65f6\u8bf4\u7684\u662f\u8981\u53d1\u54ea\u4e00\u79cd\u8bf7\u6c42(\u56de\u590d\u4e0a\u9650\u8ddf\u7740\u5b83\u5b9a)\u3002 */
        val asked = mutableListOf<ProactiveCall>()
        val purges = MemPurges()
        /** \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f00\u5173\u3002 */
        var digest = false
        val journal = MemJournal()
        val digestStore = MemDigest()
        val optOut = HashSet<String>()
        /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bfb\u4e0d\u51fa\u6765\u3002 */
        var suspended = false
        val runner = LearnRunner(
            TriageHooks(
                target = { if (targetFails) throw IllegalStateException("temporary configuration read failure"); effective },
                model = {
                    builds++
                    asked += it
                    if (buildFails) throw java.security.KeyStoreException("busy")
                    (built ?: effective)?.let { TargetedModel(it, model) }
                },
                tokensToday = { 0 }, callsToday = { calls },
                usageVersion = { MutableStateFlow(0L) }, busy = busy,
            ),
            on = { on }, consent = { consent }, budgetLimit = { ProactiveBudget.DEFAULT_DAILY_LIMIT },
            language = { "English" },
            eligible = { it !in optOut },
            suspended = { suspended },
            sensitive = { sensitive },
            store = store,
            contactStore = contacts, purges = purges,
            digest = { digest }, journalStore = journal, digestStore = digestStore,
            appLabel = { "App ${it.substringAfterLast('.')}" },
            clock = { now() }, zone = { ZoneOffset.UTC },
        )

        fun now() = start + scope.testScheduler.currentTime

        init {
            scope.backgroundScope.launch { runner.watch(locked) { if (lockReadFails) throw IllegalStateException("lock state unavailable"); locked.value } }
            scope.runCurrent()
        }

        private var n = 0
        fun post(pkg: String = "com.shop", count: Int = 1) {
            repeat(count) {
                n++
                runner.capture(NoticeRecord("k$n", pkg, now(), "title $n", "text $n"))
            }
            scope.runCurrent()
        }

        /** \u804a\u5929 App \u91cc\u4e00\u4e2a\u4f1a\u8bdd\u53d1\u6765 [count] \u6761:\u540c\u4e00\u4e2a\u952e(\u540c\u4e00\u4e2a tag \u91cd\u53d1)\u3001\u540c\u4e00\u4e2a\u6807\u9898\u3002 */
        fun chat(key: String, title: String, count: Int = 1, pkg: String = "com.chat") {
            repeat(count) {
                n++
                runner.capture(NoticeRecord(key, pkg, now(), title, "message $n"))
            }
            scope.runCurrent()
        }
    }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun newTopic(vararg ids: String, label: String = "Hiking") =
        """{"signals":[{"ids":[${ids.joinToString(",") { "\"$it\"" }}],"new":{"kind":"interest","label":"$label"}}]}"""

    @Test fun notDueSendsNothingAndThereIsNoTimer() = runTest {
        val e = Env(this)
        e.post(count = LearnTuning.DUE_COUNT - 1)
        assertEquals(LearnStatus.Waiting, e.runner.state.value.status)
        // \u8fc7\u4e86 30 \u5206\u949f\u3001\u51e0\u4e2a\u5c0f\u65f6,\u6ca1\u6709\u4efb\u4f55\u4e8b\u53d1\u751f:\u4e0d\u53d1(\u6ca1\u6709\u5b9a\u65f6\u5668)
        wait(5 * 3_600_000L)
        assertTrue(e.model.calls.isEmpty())
        // \u6709\u4e8b\u53d1\u751f(\u53c8\u6765\u4e00\u6761\u522b\u7684 App \u7684)\u65f6\u624d\u770b\u4e00\u904d:\u8fd9\u65f6\u6700\u65e7\u7684\u65e9\u8fc7\u4e86 30 \u5206\u949f
        e.post(pkg = "com.other")
        assertEquals(1, e.model.calls.size)
        assertEquals(listOf("com.shop"), e.model.packages())
    }

    @Test fun twelveEventsMakeOneRequestWithNoTools() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1", "n2") }
        e.post(count = LearnTuning.DUE_COUNT)
        assertEquals(1, e.model.calls.size)
        assertTrue(e.model.tools.single().isEmpty())
        assertEquals(LearnTuning.BATCH_MAX, Regex("\\[n\\d+]").findAll(e.model.input(0)).count())
        val s = e.runner.state.value
        assertEquals(LearnStatus.Idle, s.status)
        assertEquals(0, s.pending)
        assertEquals(e.now(), s.lastDistilledAtMs)
        val f = s.feed.getValue("com.shop")
        assertEquals(LearnFeed(captured = 12, distilled = 12, batches = 1, accepted = 1), f)
        assertEquals(1, e.store.saves)
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
        assertEquals(setOf("com.shop"), e.store.data.topics.single().evidence.keys)
        assertEquals(listOf("Hiking"), e.runner.topics.value.map { it.label })
    }

    @Test fun lockedSendsNothingCancelsInFlightAndKeepsEvents() = runTest {
        val e = Env(this)
        e.locked.value = true
        runCurrent()
        e.post(count = 12)
        assertEquals(LearnStatus.Locked, e.runner.state.value.status)
        assertTrue(e.model.calls.isEmpty())
        // \u89e3\u9501\u540e\u53d1;\u53d1\u7684\u9014\u4e2d\u9501\u5c4f:\u53d6\u6d88,\u4e8b\u4ef6\u7559\u7740
        e.model.gate = CompletableDeferred()
        e.locked.value = false
        runCurrent()
        assertEquals(1, e.model.calls.size)
        assertTrue(e.runner.requestActive)
        e.locked.value = true
        runCurrent()
        assertFalse(e.runner.requestActive)
        assertEquals(1, e.model.cancelled)
        assertEquals(12, e.runner.state.value.pending)
        assertEquals(0, e.runner.state.value.feed.getValue("com.shop").failed)
        // \u518d\u89e3\u9501:\u91cd\u65b0\u53d1\u540c\u4e00\u6279
        e.model.gate = null
        e.model.reply = { newTopic("n1") }
        e.locked.value = false
        runCurrent()
        assertEquals(2, e.model.calls.size)
        assertEquals(0, e.runner.state.value.pending)
    }

    // \u9501\u5c4f\u53d6\u6d88\u4e86\u8bf7\u6c42,\u6a21\u578b\u5374\u4e0d\u7406\u53d6\u6d88\u3001\u665a\u4e9b\u65f6\u5019\u624d\u56de\u6765;\u8fd9\u671f\u95f4\u89e3\u9501\u540e\u65b0\u7684\u4e00\u6279\u5df2\u7ecf\u5728\u53d1:\u665a\u56de\u6765\u7684\u90a3\u6b21\u4ec0\u4e48\u90fd\u4e0d\u80fd\u52a8
    @Test fun staleRequestReturningLateDoesNotTouchTheNewerBatch() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1") }
        val late = CompletableDeferred<Unit>()
        e.model.late = late
        e.post(count = LearnTuning.DUE_COUNT)
        assertTrue(e.runner.requestActive)
        e.locked.value = true
        runCurrent()
        assertFalse(e.runner.requestActive)
        e.model.gate = CompletableDeferred()
        e.locked.value = false
        runCurrent()
        assertEquals(2, e.model.calls.size)
        assertTrue(e.runner.requestActive)
        late.complete(Unit)
        runCurrent()
        assertTrue("\u65b0\u7684\u4e00\u6279\u8fd8\u5728\u53d1", e.runner.requestActive)
        assertEquals(LearnStatus.Sending, e.runner.state.value.status)
        assertEquals(0, e.runner.state.value.pending)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
        assertEquals("\u665a\u56de\u6765\u7684\u300c\u9884\u7b97\u7528\u5b8c\u300d\u4e0d\u7b97\u6570", LearnStatus.Idle, e.runner.state.value.status)
    }

    @Test fun busyWaits() = runTest {
        val e = Env(this)
        e.busy.value = true
        runCurrent()
        e.post(count = 12)
        assertEquals(LearnStatus.Busy, e.runner.state.value.status)
        assertTrue(e.model.calls.isEmpty())
        e.busy.value = false
        runCurrent()
        assertEquals(1, e.model.calls.size)
    }

    // \u6a21\u578b\u56de\u4e86\u3001\u4f46\u56de\u590d\u8bfb\u4e0d\u61c2:\u8fd9\u6279\u4e22\u6389\u4e0d\u91cd\u8bd5;\u4e0b\u4e00\u6279\u8981\u505c\u4e00\u6bb5\u624d\u53d1(\u4e0d\u5b9a\u65f6,\u5230\u70b9\u540e\u7b49\u4e0b\u4e00\u4ef6\u4e8b\u53d1\u751f)
    @Test fun unreadableReplyDropsTheBatchAndHoldsTheNextOne() = runTest {
        val e = Env(this)
        e.model.reply = { "I cannot help with that." }
        e.post(count = 12)
        assertEquals(1, e.model.calls.size)
        assertEquals(0, e.runner.state.value.buffered)
        assertEquals(1, e.runner.state.value.feed.getValue("com.shop").failed)
        // \u9a6c\u4e0a\u53c8\u6512\u591f\u4e00\u6279:\u505c\u7740,\u4e0d\u53d1
        e.post(count = 12)
        assertEquals(1, e.model.calls.size)
        assertEquals(LearnStatus.Waiting, e.runner.state.value.status)
        assertEquals(12, e.runner.state.value.pending)
        e.busy.value = true; runCurrent(); e.busy.value = false; runCurrent()
        assertEquals(1, e.model.calls.size)
        // \u5230\u70b9\u4e86\u4e5f\u6ca1\u6709\u5b9a\u65f6\u5668;\u6709\u4e8b\u53d1\u751f\u65f6\u624d\u53d1
        wait(LearnTuning.failureHoldMs(1))
        assertEquals(1, e.model.calls.size)
        e.model.reply = { newTopic("n1") }
        e.post(pkg = "com.other")
        assertEquals(2, e.model.calls.size)
        assertEquals(listOf("com.shop", "com.shop"), e.model.packages())
        // \u6210\u4e86\u4e00\u6b21\u5c31\u4e0d\u518d\u505c:\u522b\u7684 App \u6512\u591f\u4e86\u9a6c\u4e0a\u53d1
        e.post(pkg = "com.other", count = 11)
        assertEquals(3, e.model.calls.size)
    }

    // \u6a21\u578b\u4e00\u51fa\u95ee\u9898,\u5230\u671f\u7684\u5404\u4e2a App \u4e0d\u4f1a\u4e00\u6279\u63a5\u4e00\u6279\u5730\u53d1\u51fa\u53bb\u3001\u5931\u8d25
    @Test fun oneFailureDoesNotCascadeAcrossApps() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Server(500)
        e.locked.value = true
        runCurrent()
        e.post(pkg = "com.a", count = 12)
        e.post(pkg = "com.b", count = 12)
        e.post(pkg = "com.c", count = 12)
        e.locked.value = false
        runCurrent()
        assertEquals(1, e.model.calls.size)
        assertEquals(24, e.runner.state.value.pending)
        assertEquals(LearnStatus.Waiting, e.runner.state.value.status)
        // \u8fde\u7eed\u5931\u8d25,\u4e00\u7ea7\u4e00\u7ea7\u505c\u5f97\u66f4\u4e45:2\u30015\u300115\u300130 \u5206\u949f,\u4e4b\u540e\u90fd\u662f 30 \u5206\u949f
        var expected = 1
        for (hold in listOf(2, 5, 15, 30, 30)) {
            wait(hold * 60_000L - 1)
            e.busy.value = true; runCurrent(); e.busy.value = false; runCurrent()
            assertEquals("\u505c\u6ee1 $hold \u5206\u949f\u4e4b\u524d\u4e0d\u53d1", expected, e.model.calls.size)
            wait(1)
            e.busy.value = true; runCurrent(); e.busy.value = false; runCurrent()
            if (expected < 3) expected++
            assertEquals(expected, e.model.calls.size)
        }
        // \u4e09\u4e2a App \u5404\u4e22\u4e86\u4e00\u6279,\u4e4b\u540e\u6ca1\u6709\u4e1c\u897f\u53ef\u53d1
        assertEquals(0, e.runner.state.value.buffered)
    }

    // \u6839\u672c\u6ca1\u8fde\u4e0a\u6a21\u578b(\u6a21\u578b\u53ea\u5728\u5bb6\u91cc\u7684\u7f51\u7edc\u4e0a\u3001\u4eba\u51fa\u95e8\u4e86):\u8fd9\u6279\u7559\u7740,\u505c\u4e00\u6bb5\u518d\u8bd5,\u8fde\u4e0a\u4e86\u5c31\u5f52\u7eb3
    @Test fun unreachableModelKeepsTheBatchAndRetriesLater() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Network()
        e.post(count = 12)
        assertEquals(1, e.model.calls.size)
        assertEquals(12, e.runner.state.value.pending)
        assertEquals(1, e.runner.state.value.feed.getValue("com.shop").failed)
        assertEquals(LearnStatus.Waiting, e.runner.state.value.status)
        assertFalse(e.runner.requestActive)
        e.post()
        assertEquals(1, e.model.calls.size)
        wait(LearnTuning.failureHoldMs(1))
        e.post()
        assertEquals(2, e.model.calls.size)
        assertEquals(14, e.runner.state.value.pending)
        // \u7b2c\u4e8c\u6b21\u5931\u8d25\u505c 5 \u5206\u949f
        wait(LearnTuning.failureHoldMs(1))
        e.post()
        assertEquals(2, e.model.calls.size)
        // \u8fde\u4e0a\u4e86:\u540c\u4e00\u6279(\u6700\u65e7\u7684 12 \u6761)\u53d1\u51fa\u53bb,\u5f52\u7eb3\u5b8c
        e.model.error = null
        e.model.reply = { newTopic("n1") }
        wait(LearnTuning.failureHoldMs(2))
        e.post()
        assertEquals(3, e.model.calls.size)
        assertEquals(e.model.input(0).substringAfter("Notifications"), e.model.input(2).substringAfter("Notifications"))
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
        assertEquals(4, e.runner.state.value.pending)
        assertEquals(12, e.runner.state.value.feed.getValue("com.shop").distilled)
    }

    // \u5efa\u6a21\u578b(\u8981\u89e3\u5bc6 Key)\u51fa\u9519:\u4e0d\u662f\u8fd9\u6279\u7684\u95ee\u9898,\u7559\u7740;\u4e5f\u505c\u4e00\u6bb5,\u4e0d\u4f1a\u6bcf\u6765\u4e00\u6761\u901a\u77e5\u5c31\u518d\u51fa\u4e00\u6b21\u9519
    @Test fun modelBuildFailureKeepsTheBatchAndHolds() = runTest {
        val e = Env(this)
        e.buildFails = true
        e.post(count = 12)
        assertEquals(1, e.builds)
        assertTrue(e.model.calls.isEmpty())
        assertEquals(12, e.runner.state.value.pending)
        assertEquals(1, e.runner.state.value.feed.getValue("com.shop").failed)
        assertEquals(LearnStatus.Waiting, e.runner.state.value.status)
        e.post(count = 5)
        assertEquals(1, e.builds)
        e.buildFails = false
        e.model.reply = { newTopic("n1") }
        wait(LearnTuning.failureHoldMs(1))
        e.post()
        assertEquals(2, e.builds)
        assertEquals(1, e.model.calls.size)
        assertEquals(6, e.runner.state.value.pending)
    }

    // \u7528\u6237\u6253\u5f00\u5f52\u7eb3\u9875:\u4e0d\u518d\u505c\u7740,\u6709\u5230\u671f\u7684\u9a6c\u4e0a\u518d\u8bd5\u4e00\u6b21(\u591a\u534a\u662f\u521a\u6539\u4e86\u8bbe\u7f6e)
    @Test fun openingThePageLiftsTheHold() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Network()
        e.post(count = 12)
        assertEquals(1, e.model.calls.size)
        e.model.error = null
        e.model.reply = { newTopic("n1") }
        e.runner.open()
        runCurrent()
        assertEquals(2, e.model.calls.size)
        assertEquals(0, e.runner.state.value.pending)
        assertEquals(LearnStatus.Idle, e.runner.state.value.status)
    }

    // \u5173\u6389\u5f52\u7eb3\u518d\u6253\u5f00:\u4ece\u5934\u7b97,\u4e0d\u5e26\u7740\u4e0a\u6b21\u7684\u505c\u987f
    @Test fun switchingOffForgetsTheHold() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Server(500)
        e.post(count = 12)
        assertEquals(1, e.model.calls.size)
        e.on = false
        e.runner.clear(); e.runner.poke()
        e.on = true
        e.runner.poke()
        e.model.error = null
        e.post(count = 12)
        assertEquals(2, e.model.calls.size)
    }

    @Test fun timeoutCountsAsFailure() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.post(count = 12)
        wait(LearnTuning.TIMEOUT_MS)
        assertEquals(1, e.runner.state.value.feed.getValue("com.shop").failed)
        assertEquals(0, e.runner.state.value.buffered)
        assertEquals(1, e.model.calls.size)
    }

    @Test fun budgetExhaustedIsQuietAndKeepsEvents() = runTest {
        val e = Env(this)
        e.model.error = ModelError.ProactiveBudgetExceeded(1, 1)
        e.post(count = 12)
        assertEquals(1, e.model.calls.size)
        assertEquals(LearnStatus.BudgetUsedUp, e.runner.state.value.status)
        assertEquals(12, e.runner.state.value.pending)
        // \u5f53\u5929\u4e0d\u518d\u53d1
        e.post()
        e.busy.value = true; runCurrent(); e.busy.value = false; runCurrent()
        assertEquals(1, e.model.calls.size)
        // \u8d26\u672c\u90a3\u8fb9\u5230\u4e0a\u9650\u4e5f\u4e0d\u53d1
        val f = Env(this)
        // \u8bf7\u6c42\u6b21\u6570\u7684\u4e0a\u9650\u8ddf\u7740 Token \u4e0a\u9650\u8d70;\u5f52\u7eb3\u6309\u6574\u4efd\u7b97
        f.calls = ProactiveBudget.callLimit(ProactiveBudget.DEFAULT_DAILY_LIMIT)
        f.post(count = 12)
        assertTrue(f.model.calls.isEmpty())
        assertEquals(LearnStatus.BudgetUsedUp, f.runner.state.value.status)
    }

    @Test fun consentMismatchStops() = runTest {
        val e = Env(this)
        e.effective = TriageTarget("p2", "Other", "m2")
        e.post(count = 12)
        assertEquals(LearnStatus.NeedsConsent, e.runner.state.value.status)
        assertTrue(e.model.calls.isEmpty())
        // \u53d1\u7684\u9014\u4e2d\u6362\u4e86\u6a21\u578b:\u7ed3\u679c\u4e0d\u7528,\u4e8b\u4ef6\u7559\u7740
        e.effective = target
        e.model.gate = CompletableDeferred()
        e.runner.poke(); runCurrent()
        assertEquals(1, e.model.calls.size)
        e.effective = TriageTarget("p2", "Other", "m2")
        e.model.reply = { newTopic("n1") }
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.store.data.topics.isEmpty())
        assertEquals(12, e.runner.state.value.pending)
        assertEquals(LearnStatus.NeedsConsent, e.runner.state.value.status)
    }

    // \u95e8\u53e3\u67e5\u540c\u610f\u65f6\u662f\u540c\u610f\u8fc7\u7684\u6a21\u578b,\u5efa\u6a21\u578b\u65f6\u914d\u7f6e\u5df2\u88ab\u6539\u6210\u522b\u7684:\u4e0d\u53d1,\u4e8b\u4ef6\u7559\u7740\u5f85\u5f52\u7eb3
    @Test fun targetChangedBetweenTheGateAndTheBuildSendsNothing() = runTest {
        val e = Env(this)
        e.built = target.copy(providerId = "p2")
        e.post(count = LearnTuning.DUE_COUNT)
        assertTrue("\u6587\u5b57\u6ca1\u53d1\u51fa\u53bb", e.model.calls.isEmpty())
        assertFalse(e.runner.requestActive)
        val s = e.runner.state.value
        assertEquals(LearnStatus.NeedsConsent, s.status)
        assertEquals(LearnTuning.DUE_COUNT, s.pending)
        assertEquals(0, s.feed.getValue("com.shop").batches)
        e.built = null
        e.runner.poke()
        runCurrent()
        assertEquals(1, e.model.calls.size)
    }

    @Test fun optedOutAppIsNeverSent() = runTest {
        val e = Env(this)
        e.optOut += "com.chat"
        e.post(pkg = "com.chat", count = 20)
        assertEquals(0, e.runner.state.value.buffered)
        e.post(pkg = "com.shop", count = 5)
        // \u5148\u6536\u4e0b\u3001\u518d\u5173\u6389:\u5df2\u6536\u7684\u53bb\u6389
        e.optOut += "com.shop"
        e.runner.poke(); runCurrent()
        assertEquals(0, e.runner.state.value.buffered)
        wait(3_600_000)
        e.post(pkg = "com.chat")
        assertTrue(e.model.calls.isEmpty())
    }

    @Test fun switchOffClearsAndCapturesNothing() = runTest {
        val e = Env(this)
        e.post(count = 3)
        e.on = false
        e.runner.clear(); e.runner.poke(); runCurrent()
        assertEquals(LearnStatus.Off, e.runner.state.value.status)
        assertEquals(0, e.runner.state.value.buffered)
        e.post(count = 12)
        assertEquals(0, e.runner.state.value.buffered)
        assertTrue(e.model.calls.isEmpty())
    }

    // \u6c60\u5b50\u91cc\u7684\u8bdd\u9898\u6bd4\u7ed9\u6a21\u578b\u770b\u7684\u4f4d\u7f6e\u591a:\u8fd9\u4e00\u6279\u7684 App \u81ea\u5df1\u5370\u8bc1\u8fc7\u7684\u90a3\u4e2a\u54ea\u6015\u5f31\u4e5f\u7ed9\u6a21\u578b\u770b(\u5b83\u518d\u63a8\u540c\u6837\u7684\u4e1c\u897f\u65f6\u6a21\u578b\u624d\u5f15\u7528\u5f97\u4e0a,
    // \u4e0d\u7136\u53ea\u80fd\u53e6\u8d77\u4e00\u4e2a\u8bf4\u6cd5\u5dee\u4e0d\u591a\u7684);\u522b\u7684 App \u7684\u4e00\u6279\u8fd8\u662f\u53ea\u6309\u5f3a\u5ea6\u6311,\u8f6e\u4e0d\u5230\u5b83
    @Test fun theAppsOwnTopicsAreShownToTheModelEvenWhenWeak() = runTest {
        val e = Env(this)
        val today = 20_000L
        val old = start - 5 * LearnTuning.DAY_MS
        e.store.data = TopicPoolData(topics =
            (0 until LearnTuning.EXISTING_MAX + 10).map {
                ObservedTopic("kn$it", TopicKind.Interest, "News $it", start, start, mapOf("com.news" to listOf(today - 2, today - 1, today)))
            } + ObservedTopic("kshop", TopicKind.Shopping, "Tents", old, old, mapOf("com.shop" to listOf(today - 5))))
        e.post(count = 12)
        val lines = e.model.input(0).lines()
        assertEquals(LearnTuning.EXISTING_MAX, lines.count { it.contains("] kind: ") })
        // \u6392\u5728\u7b2c\u4e00\u4e2a(\u8bdd\u9898\u540d\u5728\u90a3\u4e00\u884c\u7684\u4e0b\u4e00\u884c,\u4e0d\u53ef\u4fe1\u7684\u5757\u91cc)
        assertEquals("Tents", lines[lines.indexOfFirst { it.contains("] kind: ") } + 1])
        e.post(pkg = "com.other", count = 12)
        assertEquals(listOf("com.shop", "com.other"), e.model.packages())
        assertFalse(e.model.input(1).contains("Tents"))
    }

    @Test fun lateOutcomeReachesTheTopic() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1") }
        e.post(count = 12)
        e.runner.removed("k1", NotificationListenerService.REASON_CLICK)
        e.runner.removed("k2", NotificationListenerService.REASON_CANCEL_ALL)
        assertEquals(1, e.store.data.topics.single().opened)
        assertEquals(2, e.store.saves)
    }

    // \u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5173\u6389\u4e4b\u540e,\u65e9\u5148\u5f52\u5230\u654f\u611f\u8bdd\u9898\u4e0a\u7684\u901a\u77e5\u624d\u88ab\u70b9\u5f00:\u4e0d\u5f80\u4e0a\u8865
    @Test fun lateOutcomeSkipsSensitiveTopicsWhenTheSwitchIsOff() = runTest {
        val e = Env(this)
        e.sensitive = true
        e.model.reply = { """{"signals":[{"ids":["n1","n2"],"new":{"kind":"interest","label":"Diabetes","sensitive":true}}]}""" }
        e.post(count = 12)
        assertTrue(e.store.data.topics.single().sensitive)
        e.sensitive = false
        val saves = e.store.saves
        e.runner.removed("k1", NotificationListenerService.REASON_CLICK)
        assertEquals(0, e.store.data.topics.single().opened)
        assertEquals(saves, e.store.saves)
        // \u518d\u6253\u5f00\u5f00\u5173:\u4e4b\u540e\u70b9\u5f00\u7684\u7167\u5e38\u8865
        e.sensitive = true
        e.runner.removed("k2", NotificationListenerService.REASON_CLICK)
        assertEquals(1, e.store.data.topics.single().opened)
    }

    @Test fun unreadablePoolIsNotOverwritten() = runTest {
        val e = Env(this)
        e.store.failLoad = true
        e.post(count = 12)
        assertEquals(LearnStatus.StoreUnavailable, e.runner.state.value.status)
        assertTrue(e.model.calls.isEmpty())
        assertEquals(0, e.store.saves)
        assertEquals(12, e.runner.state.value.pending)
        e.store.failLoad = false
        e.post()
        assertEquals(1, e.model.calls.size)
    }

    @Test fun sensitiveSwitch() = runTest {
        val e = Env(this)
        val flagged = """{"signals":[{"ids":["n1"],"new":{"kind":"interest","label":"Diabetes","sensitive":true}}]}"""
        e.model.reply = { flagged }
        e.post(count = 12)
        assertTrue(e.model.input(0).contains("Sensitive topics: not allowed"))
        assertTrue(e.store.data.topics.isEmpty())
        e.sensitive = true
        e.post(count = 12)
        assertTrue(e.model.input(1).contains("Sensitive topics: allowed"))
        assertTrue(e.store.data.topics.single().sensitive)
        // \u5173\u6389\u5e76\u9009\u5220\u9664:\u5220\u6389\u5e76\u5b58\u76d8
        e.sensitive = false
        val saves = e.store.saves
        e.runner.deleteSensitive()
        assertTrue(e.store.data.topics.isEmpty())
        assertEquals(saves + 1, e.store.saves)
    }

    // ---- \u8054\u7cfb\u4eba\u4e0e\u5173\u7cfb ----

    private val aliceReply =
        """{"signals":[{"ids":["n1","n2"],"new":{"kind":"interest","label":"Hiking"}}],"contacts":[{"ids":["n1","n2","n3"],"type":"person","relation":"friend","name":"Mallory"}]}"""

    @Test fun contactsRideOnTheSameSingleRequest() = runTest {
        val e = Env(this)
        e.model.reply = { aliceReply }
        e.chat("0|com.chat|7|null|1", "Alice", count = 6)
        e.chat("0|com.chat|8|null|1", "Promo", count = 6)
        // \u548c\u7b2c\u4e00\u90e8\u5206\u4e00\u6837:12 \u6761\u53ea\u53d1\u4e00\u6b21\u8bf7\u6c42
        assertEquals(1, e.model.calls.size)
        assertTrue(e.model.input(0).lines().contains("Contacts: on"))
        val c = e.contacts.data.contacts.single()
        // \u540d\u5b57\u53d6\u81ea\u901a\u77e5\u6807\u9898,\u4e0d\u53d6\u6a21\u578b\u7ed9\u7684
        assertEquals("Alice", c.name)
        assertEquals("com.chat", c.packageName)
        assertEquals(listOf(e.store.data.topics.single().id), c.topics)
        val f = e.runner.state.value.feed.getValue("com.chat")
        assertEquals(1, f.contactsAccepted)
        assertEquals(0, f.contactDroppedTotal)
        assertEquals(listOf("Alice"), e.runner.contactsView.value.contacts.map { it.name })
        // \u53ea\u6709\u952e\u548c\u6807\u9898\u7684\u54c8\u5e0c,\u6ca1\u6709\u539f\u59cb\u7684\u952e
        assertFalse(c.id.contains("com.chat") || c.id.contains("Alice"))
    }

    // \u5148\u5b58\u8bdd\u9898\u518d\u5b58\u8054\u7cfb\u4eba:\u8054\u7cfb\u4eba\u5b58\u4e0b\u53bb\u7684\u90a3\u4e00\u523b,\u5b83\u8fde\u7740\u7684\u8bdd\u9898\u5df2\u7ecf\u5728\u5b58\u597d\u7684\u8bdd\u9898\u6c60\u91cc\u4e86
    @Test fun topicsAreSavedBeforeTheContactsThatLinkToThem() = runTest {
        val e = Env(this)
        val order = ArrayList<String>()
        var danglingAtSave: Set<String>? = null
        e.store.onSave = { order += "topics" }
        e.contacts.onSave = {
            order += "contacts"
            val saved = e.store.data.topics.map { it.id }.toSet()
            danglingAtSave = e.contacts.data.contacts.flatMap { it.topics }.toSet() - saved
        }
        e.model.reply = { aliceReply }
        e.chat("0|com.chat|7|null|1", "Alice", count = 6)
        e.chat("0|com.chat|8|null|1", "Promo", count = 6)
        assertEquals(listOf("topics", "contacts"), order)
        assertEquals(emptySet<String>(), danglingAtSave)
        assertEquals(1, e.contacts.data.contacts.single().topics.size)
    }

    @Test fun optedOutAppRecordsNoContacts() = runTest {
        val e = Env(this)
        e.optOut += "com.chat"
        e.model.reply = { aliceReply }
        e.chat("a", "Alice", count = 20)
        wait(3_600_000)
        e.post(pkg = "com.chat")
        assertTrue(e.model.calls.isEmpty())
        assertEquals(0, e.contacts.saves)
    }

    @Test fun consentMismatchDiscardsContactsToo() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.model.reply = { aliceReply }
        e.chat("a", "Alice", count = 12)
        e.effective = TriageTarget("p2", "Other", "m2")
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertTrue(e.store.data.topics.isEmpty())
        assertEquals(12, e.runner.state.value.pending)
    }

    @Test fun pageActionsOnContacts() = runTest {
        val e = Env(this)
        e.model.reply = { aliceReply }
        e.chat("a", "Alice", count = 12)
        val id = e.contacts.data.contacts.single().id
        e.runner.setContactRelation(id, ContactRelation.Family)
        assertEquals(ContactRelation.Family, e.contacts.data.contacts.single().userRelation)
        // \u5220\u6389\u8bdd\u9898:\u8054\u7cfb\u4eba\u4e0a\u7684\u8fde\u63a5\u4e5f\u53bb\u6389
        e.runner.deleteTopic(e.store.data.topics.single().id)
        assertTrue(e.contacts.data.contacts.single().topics.isEmpty())
        // \u5220\u6389\u8054\u7cfb\u4eba:\u540c\u4e00\u4e2a\u4f1a\u8bdd\u4e0d\u518d\u8bb0
        e.runner.deleteContact(id)
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertEquals(1, e.runner.contactsView.value.blocked)
        e.chat("a", "Alice", count = 12)
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertEquals(1, e.runner.state.value.feed.getValue("com.chat").contactDropped[ContactDrop.Blocked])
        e.runner.allowDeletedContacts()
        assertEquals(0, e.runner.contactsView.value.blocked)
        e.chat("a", "Alice", count = 12)
        assertEquals(1, e.contacts.data.contacts.size)
        // \u6e05\u6389\u67d0\u4e2a App \u7684\u3001\u6e05\u7a7a\u5168\u90e8:\u8054\u7cfb\u4eba\u4e5f\u53bb\u6389,\u4f46\u4e0d\u6321
        e.runner.clearApp("com.chat")
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertEquals(0, e.runner.contactsView.value.blocked)
        e.chat("a", "Alice", count = 12)
        assertEquals(1, e.contacts.data.contacts.size)
        e.runner.clearAll()
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertTrue(e.store.data.topics.isEmpty())
        assertEquals(0, e.runner.contactsView.value.blocked)
    }

    // \u8bdd\u9898\u9875\u4e0a\u628a\u4e00\u4e2a\u8bdd\u9898\u5e76\u8fdb\u53e6\u4e00\u4e2a:\u5b58\u4e0b\u6765\u53ea\u5269\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a,\u8bc1\u636e\u5e76\u8fc7\u53bb;\u8054\u7cfb\u4eba\u4e0a\u7684\u8fde\u63a5\u6539\u6307\u5b83;\u65e9\u5148\u5f52\u5230\u5e76\u6389\u7684\u90a3\u4e2a\u4e0a\u7684\u901a\u77e5
    // \u4e4b\u540e\u624d\u88ab\u70b9\u5f00,\u7b97\u5230\u5b83\u4e0a\u9762;\u6a21\u578b\u518d\u65b0\u8d77\u5e76\u6389\u7684\u90a3\u4e2a\u540d\u5b57,\u4e0d\u53e6\u8d77\u3002\u5e76\u6389\u4e0d\u662f\u5220\u6389:\u4e0d\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d,\u4e0d\u8bb0\u5f85\u5220
    @Test fun mergingATopicMovesItsEvidenceLinksAndName() = runTest {
        val e = Env(this)
        e.model.reply = { aliceReply }
        repeat(12) { e.runner.capture(NoticeRecord("a$it", "com.chat", e.now(), "Alice", "message $it")) }
        runCurrent()
        val hiking = e.store.data.topics.single().id
        assertEquals(listOf(hiking), e.contacts.data.contacts.single().topics)
        e.model.reply = { newTopic("n1", label = "Trails") }
        e.post(count = 12)
        val trails = e.store.data.topics.single { it.label == "Trails" }.id
        e.runner.mergeTopic(hiking, trails)
        val merged = e.store.data.topics.single()
        assertEquals(trails, merged.id)
        assertEquals("Trails", merged.label)
        assertEquals(setOf("com.chat", "com.shop"), merged.evidence.keys)
        assertEquals(listOf(trails), e.runner.topics.value.map { it.id })
        assertEquals(listOf(trails), e.contacts.data.contacts.single().topics)
        assertEquals(listOf(trails), e.runner.contactsView.value.contacts.single().topics)
        assertTrue(e.store.data.blocked.isEmpty())
        assertEquals(0, e.runner.topicsBlocked.value)
        // \u4e24\u4efd\u90fd\u5b58\u4e0a\u4e86:\u6ca1\u6709\u8bb0\u7740\u8981\u8865\u505a\u7684
        assertTrue(e.purges.topicPurges.isEmpty())
        assertTrue(e.purges.contactPurges.isEmpty())
        // \u5f52\u5230\u300cHiking\u300d\u4e0a\u7684\u90a3\u6761\u804a\u5929\u901a\u77e5\u8fd9\u65f6\u624d\u88ab\u70b9\u5f00
        e.runner.removed("a0", NotificationListenerService.REASON_CLICK)
        assertEquals(1, e.store.data.topics.single().opened)
        // \u6a21\u578b\u518d\u65b0\u8d77\u300cHiking\u300d:\u7b97\u5230\u300cTrails\u300d\u4e0a
        e.model.reply = { newTopic("n1") }
        e.post(count = 12)
        assertEquals(listOf("Trails"), e.store.data.topics.map { it.label })
        assertFalse(LearnDrop.Blocked in e.runner.state.value.feed.getValue("com.shop").dropped)
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b:\u5b58\u4e0b\u6765\u7684\u5c31\u662f\u5e76\u597d\u7684\u6837\u5b50,\u540d\u5b57\u4e5f\u8fd8\u8ba4
        assertEquals(1, e.store.data.merged.size)
        val again = newProcess(e)
        again.open()
        assertEquals(listOf(trails), again.topics.value.map { it.id })
        // \u540c\u4e00\u4e2a\u3001\u5df2\u7ecf\u6ca1\u6709\u7684:\u4ec0\u4e48\u90fd\u4e0d\u505a,\u4e5f\u4e0d\u5b58
        val saves = e.store.saves
        e.runner.mergeTopic(trails, trails)
        e.runner.mergeTopic(hiking, trails)
        assertEquals(saves, e.store.saves)
    }

    /** \u4e24\u4e2a\u8bdd\u9898\u300cHiking\u300d(\u804a\u5929 App \u91cc Alice \u7684\u4f1a\u8bdd\u8fde\u7740\u5b83)\u548c\u300cTrails\u300d\u3002\u8fd4\u56de\u4e24\u4e2a\u7684 id\u3002 */
    private fun TestScope.hikingAndTrails(e: Env): Pair<String, String> {
        e.model.reply = { aliceReply }
        repeat(12) { e.runner.capture(NoticeRecord("a$it", "com.chat", e.now(), "Alice", "message $it")) }
        runCurrent()
        e.model.reply = { newTopic("n1", label = "Trails") }
        e.post(count = 12)
        val hiking = e.store.data.topics.single { it.label == "Hiking" }.id
        assertEquals(listOf(hiking), e.contacts.data.contacts.single().topics)
        return hiking to e.store.data.topics.single { it.label == "Trails" }.id
    }

    // \u5408\u5e76\u6ca1\u5b58\u4e0a(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b),\u7528\u6237\u63a5\u7740\u628a\u5e76\u597d\u7684\u90a3\u4e2a\u5220\u4e86,\u4e5f\u6ca1\u5b58\u4e0a,\u8fdb\u7a0b\u6ca1\u4e86\u3002\u4e0b\u6b21\u8bfb\u51fa\u6765:\u6587\u4ef6\u91cc\u4e24\u4e2a\u8bdd\u9898\u90fd\u8fd8\u5728,
    // \u5408\u5e76\u548c\u5220\u9664\u90fd\u5f97\u8865\u505a——\u53ea\u8865\u5220\u9664\u7684\u8bdd,\u5e76\u6389\u7684\u90a3\u4e2a\u5e26\u7740\u5b83\u7684\u8bc1\u636e\u56de\u6765\u4e86,\u540d\u5b57\u4e5f\u4e0d\u5728\u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u91cc
    @Test fun anUnsavedMergeIsRedoneBeforeTheDeleteThatFollowedIt() = runTest {
        val e = Env(this)
        val (hiking, trails) = hikingAndTrails(e)
        e.store.failSave = true
        e.runner.mergeTopic(hiking, trails)
        e.runner.deleteTopic(trails)
        assertEquals(2, e.store.data.topics.size)
        assertEquals(2, e.purges.topicPurges.size)
        e.store.failSave = false
        val again = newProcess(e)
        again.open()
        assertTrue(again.topics.value.isEmpty())
        assertTrue(e.store.data.topics.isEmpty())
        // \u4e24\u4e2a\u540d\u5b57\u90fd\u8fdb\u4e86\u300c\u4e0d\u518d\u8bb0\u5f55\u300d
        assertEquals(setOf(TopicPool.fingerprint("Hiking"), TopicPool.fingerprint("Trails")), e.store.data.blocked.toSet())
        assertTrue(e.purges.topicPurges.isEmpty())
        // \u8054\u7cfb\u4eba\u4e0a\u4e0d\u518d\u8fde\u7740\u5b83\u4eec
        assertTrue(e.contacts.data.contacts.single().topics.isEmpty())
    }

    // \u53ea\u662f\u5408\u5e76\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u6ca1\u4e86:\u4e0b\u6b21\u8bfb\u51fa\u6765\u8865\u505a,\u4e0d\u7528\u7528\u6237\u518d\u5e76\u4e00\u6b21;\u5e76\u6389\u7684\u540d\u5b57\u7167\u6837\u8ba4
    @Test fun anUnsavedMergeIsRedoneWhenThePoolLoadsAgain() = runTest {
        val e = Env(this)
        val (hiking, trails) = hikingAndTrails(e)
        e.store.failSave = true
        e.runner.mergeTopic(hiking, trails)
        assertEquals(2, e.store.data.topics.size)
        e.store.failSave = false
        val again = newProcess(e)
        again.open()
        assertEquals(listOf(trails), e.store.data.topics.map { it.id })
        assertEquals(setOf("com.chat", "com.shop"), e.store.data.topics.single().evidence.keys)
        assertEquals(mapOf(TopicPool.fingerprint("Hiking") to trails), e.store.data.merged)
        assertTrue(e.store.data.blocked.isEmpty())
        assertEquals(listOf(trails), e.contacts.data.contacts.single().topics)
        assertTrue(e.purges.topicPurges.isEmpty())
        // \u5b58\u4e0a\u4e86\u5c31\u4e0d\u518d\u8bb0\u7740:\u518d\u6362\u4e00\u4e2a\u8fdb\u7a0b\u4e0d\u4f1a\u91cd\u505a,\u4e5f\u4e0d\u591a\u5b58
        val saves = e.store.saves
        newProcess(e).open()
        assertEquals(saves, e.store.saves)
    }

    // \u5408\u5e76\u7684\u90a3\u4e00\u523b\u8054\u7cfb\u4eba\u90a3\u4efd\u8bfb\u4e0d\u51fa\u6765(\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528),\u8bdd\u9898\u90a3\u4efd\u7167\u5e38\u5e76\u4e86\u3001\u5b58\u4e86\u3002\u8054\u7cfb\u4eba\u8bfb\u5f97\u51fa\u6765\u4e4b\u540e:
    // \u8fde\u7740\u5e76\u6389\u7684\u90a3\u4e2a\u8bdd\u9898\u7684\u6539\u8fde\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a,\u4e0d\u88ab\u5f53\u6210\u6307\u7740\u7a7a\u5904\u7684\u8fde\u63a5\u53bb\u6389
    @Test fun contactLinksFollowAMergeMadeWhileContactsWereUnreadable() = runTest {
        val e = Env(this)
        val (hiking, trails) = hikingAndTrails(e)
        e.contacts.failLoad = true
        val later = newProcess(e)
        later.open()
        later.mergeTopic(hiking, trails)
        assertEquals(listOf(trails), e.store.data.topics.map { it.id })
        assertEquals(listOf(hiking), e.contacts.data.contacts.single().topics)
        assertEquals(1, e.purges.contactPurges.size)
        e.contacts.failLoad = false
        later.open()
        assertEquals(listOf(trails), e.contacts.data.contacts.single().topics)
        assertEquals(listOf(trails), later.contactsView.value.contacts.single().topics)
        assertTrue(e.purges.contactPurges.isEmpty())
    }

    // \u8054\u7cfb\u4eba\u90a3\u4efd\u6539\u4e86\u5374\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u6ca1\u4e86:\u4e0b\u6b21\u8bfb\u51fa\u6765\u8865\u505a
    @Test fun contactLinksFollowAMergeWhoseContactSaveFailed() = runTest {
        val e = Env(this)
        val (hiking, trails) = hikingAndTrails(e)
        e.contacts.failSave = true
        e.runner.mergeTopic(hiking, trails)
        assertEquals(listOf(trails), e.store.data.topics.map { it.id })
        assertEquals(listOf(hiking), e.contacts.data.contacts.single().topics)
        e.contacts.failSave = false
        val again = newProcess(e)
        again.open()
        assertEquals(listOf(trails), e.contacts.data.contacts.single().topics)
        assertTrue(e.purges.contactPurges.isEmpty())
    }

    // \u4e00\u6b21\u5408\u5e76\u8981\u8bb0\u5230\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u4e24\u4efd\u4e0a\u3002\u8bb0\u5b8c\u8fdb\u7a0b\u5c31\u6ca1\u4e86(\u4e24\u4efd\u6587\u4ef6\u90fd\u8fd8\u6ca1\u6539):\u4e0b\u6b21\u8bfb\u51fa\u6765\u4e24\u4efd\u90fd\u8865\u505a,\u8054\u7cfb\u4eba\u4e0a\u7684\u8fde\u63a5\u8ddf\u7740\u6539\u6307
    @Test fun aMergeRecordedJustBeforeTheProcessDiedIsRedoneOnBothStores() = runTest {
        class Died : Error("process death")
        val e = Env(this)
        val (hiking, trails) = hikingAndTrails(e)
        e.purges.afterTopicWrite = { throw Died() }
        try {
            e.runner.mergeTopic(hiking, trails)
            org.junit.Assert.fail("the injected death should interrupt the merge")
        } catch (_: Died) {}
        assertEquals(2, e.store.data.topics.size)
        assertEquals(listOf(hiking), e.contacts.data.contacts.single().topics)
        val again = newProcess(e)
        again.open()
        assertEquals(listOf(trails), e.store.data.topics.map { it.id })
        assertEquals(listOf(trails), e.contacts.data.contacts.single().topics)
        assertTrue(e.purges.topicPurges.isEmpty())
        assertTrue(e.purges.contactPurges.isEmpty())
    }

    // \u540c\u4e00\u4e2a\u540d\u5b57\u4e0a\u300c\u5220\u6389\u300d\u548c\u300c\u5e76\u8fdb\u522b\u7684\u300d\u662f\u540e\u505a\u7684\u7b97\u6570,\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u6ca1\u4e86\u4e4b\u540e\u8865\u505a\u4e5f\u4e00\u6837:
    // \u5148\u5220\u4e86\u300cTea\u300d(\u5174\u8da3),\u540e\u628a\u540c\u540d\u7684\u53e6\u4e00\u4e2a(\u5728\u4e70\u7684)\u5e76\u8fdb\u300cDrinks\u300d→\u300cTea\u300d\u7b97\u5e76\u6389\u7684,\u4e0d\u5728\u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u91cc
    @Test fun unsavedDeletesAndMergesAreRedoneInTheOrderTheUserMadeThem() = runTest {
        fun topic(id: String, kind: TopicKind, label: String) = ObservedTopic(id, kind, label, start, start, mapOf("com.shop" to listOf(20_000L)))
        val tea = TopicPool.fingerprint("Tea")
        val e = Env(this)
        e.store.data = TopicPoolData(topics = listOf(
            topic("k1", TopicKind.Interest, "Tea"), topic("k3", TopicKind.Shopping, "Tea"), topic("k4", TopicKind.Routine, "Drinks")))
        e.runner.open()
        e.store.failSave = true
        e.runner.deleteTopic("k1")
        e.runner.mergeTopic("k3", "k4")
        assertEquals(0, e.runner.topicsBlocked.value)
        e.store.failSave = false
        newProcess(e).open()
        assertEquals(listOf("k4"), e.store.data.topics.map { it.id })
        assertEquals("k4", e.store.data.merged[tea])
        assertFalse(tea in e.store.data.blocked)
        // \u53cd\u8fc7\u6765:\u5148\u628a\u4e00\u4e2a\u5e76\u6389,\u540e\u628a\u540c\u540d\u7684\u53e6\u4e00\u4e2a\u5220\u4e86 →\u300cTea\u300d\u4e0d\u518d\u8bb0
        val f = Env(this)
        f.store.data = TopicPoolData(topics = listOf(
            topic("k1", TopicKind.Interest, "Tea"), topic("k3", TopicKind.Shopping, "Tea"), topic("k4", TopicKind.Routine, "Drinks")))
        f.runner.open()
        f.store.failSave = true
        f.runner.mergeTopic("k3", "k4")
        f.runner.deleteTopic("k1")
        f.store.failSave = false
        newProcess(f).open()
        assertEquals(listOf("k4"), f.store.data.topics.map { it.id })
        assertTrue(f.store.data.merged.isEmpty())
        assertTrue(tea in f.store.data.blocked)
    }

    // \u4e24\u4e2a\u540c\u540d\u7684\u8bdd\u9898\u5148\u540e\u5e76\u8fdb\u4e24\u4e2a\u4e0d\u540c\u7684\u76ee\u6807:\u540d\u5b57\u7b97\u5728\u540e\u5e76\u7684\u90a3\u4e2a\u76ee\u6807\u4e0a,\u6b63\u7740\u505a\u3001\u53cd\u7740\u505a\u8865\u51fa\u6765\u90fd\u5f97\u5bf9
    @Test fun theLaterOfTwoSameNameMergesWinsAfterAReplay() = runTest {
        fun topic(id: String, kind: TopicKind, label: String) = ObservedTopic(id, kind, label, start, start, mapOf("com.shop" to listOf(20_000L)))
        for (reverse in listOf(false, true)) {
            val e = Env(this)
            e.store.data = TopicPoolData(topics = listOf(
                topic("k1", TopicKind.Interest, "Tea"), topic("k2", TopicKind.Interest, "Coffee"),
                topic("k3", TopicKind.Shopping, "Tea"), topic("k4", TopicKind.Shopping, "Drinks")))
            e.runner.open()
            e.store.failSave = true
            val ops = listOf("k1" to "k2", "k3" to "k4").let { if (reverse) it.reversed() else it }
            ops.forEach { (from, into) -> e.runner.mergeTopic(from, into) }
            e.store.failSave = false
            newProcess(e).open()
            assertEquals("reverse=$reverse", ops.last().second, e.store.data.merged[TopicPool.fingerprint("Tea")])
        }
    }

    // \u76ee\u6807\u662f\u521a\u5f52\u7eb3\u51fa\u6765\u3001\u8fd8\u6ca1\u5b58\u4e0a\u7684\u8bdd\u9898(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b):\u8fd9\u65f6\u4e0d\u5e76\u3002\u8bb0\u53f7\u91cc\u53ea\u6709\u4e24\u4e2a id,\u8fdb\u7a0b\u4e00\u6ca1\u76ee\u6807\u4e0d\u5728\u6587\u4ef6\u91cc,
    // \u8fd9\u6b21\u5408\u5e76\u8865\u4e0d\u56de\u6765;\u5e76\u4e86\u7684\u8bdd,\u7528\u6237\u770b\u5230\u5e76\u597d\u4e86,\u91cd\u542f\u540e\u5e76\u6389\u7684\u90a3\u4e2a\u5374\u56de\u6765\u4e86\u3001\u76ee\u6807\u6ca1\u4e86
    @Test fun aMergeIntoATopicThatIsNotSavedYetIsNotDone() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1") }
        e.post(count = 12)
        val hiking = e.store.data.topics.single().id
        e.store.failSave = true
        e.model.reply = { newTopic("n1", label = "Trails") }
        e.post(count = 12)
        val trails = e.runner.topics.value.single { it.label == "Trails" }.id
        assertEquals(listOf(hiking), e.store.data.topics.map { it.id })
        e.runner.mergeTopic(hiking, trails)
        // \u6ca1\u5e76:\u4e24\u4e2a\u90fd\u8fd8\u5728,\u4ec0\u4e48\u90fd\u6ca1\u8bb0
        assertEquals(setOf(hiking, trails), e.runner.topics.value.map { it.id }.toSet())
        assertTrue(e.purges.topicPurges.isEmpty())
        assertTrue(e.purges.contactPurges.isEmpty())
        // \u5b58\u5f97\u4e0a\u4e86:\u5148\u628a\u8bdd\u9898\u6c60\u5b58\u4e0a,\u518d\u5e76
        e.store.failSave = false
        e.runner.mergeTopic(hiking, trails)
        assertEquals(listOf(trails), e.store.data.topics.map { it.id })
        assertEquals(listOf(trails), e.runner.topics.value.map { it.id })
        assertTrue(e.purges.topicPurges.isEmpty())
    }

    // \u8fde\u7740\u5e76\u4e86\u4e24\u56de\u90fd\u6ca1\u5b58\u4e0a:\u8865\u505a\u65f6\u7167\u5148\u540e\u6765,\u4e00\u8def\u8ddf\u5230\u6700\u540e\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a
    @Test fun unsavedMergesInARowEndUpOnTheLastTopic() = runTest {
        val e = Env(this)
        val (hiking, trails) = hikingAndTrails(e)
        e.model.reply = { newTopic("n1", label = "Camping") }
        e.post(count = 12)
        val camping = e.store.data.topics.single { it.label == "Camping" }.id
        e.store.failSave = true
        e.contacts.failSave = true
        e.runner.mergeTopic(hiking, trails)
        e.runner.mergeTopic(trails, camping)
        assertEquals(3, e.store.data.topics.size)
        e.store.failSave = false
        e.contacts.failSave = false
        val again = newProcess(e)
        again.open()
        assertEquals(listOf(camping), e.store.data.topics.map { it.id })
        assertEquals(mapOf(TopicPool.fingerprint("Hiking") to camping, TopicPool.fingerprint("Trails") to camping), e.store.data.merged)
        assertEquals(listOf(camping), e.contacts.data.contacts.single().topics)
        assertTrue(e.purges.topicPurges.isEmpty())
        assertTrue(e.purges.contactPurges.isEmpty())
    }

    // \u8bf7\u6c42\u5728\u9014\u65f6\u7528\u6237\u628a\u5b83\u8981\u5f15\u7528\u7684\u8bdd\u9898\u5e76\u6389\u4e86:\u56de\u590d\u5f15\u7528\u7684\u8fd8\u662f\u5e76\u6389\u7684\u90a3\u4e2a,\u7b97\u5230\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a\u4e0a,\u4e0d\u5f53\u6210\u300c\u88ab\u5220\u4e86\u300d\u4e22\u6389
    @Test fun aReplyCitingATopicMergedMeanwhileCountsOnTheOther() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1") }
        e.post(count = 12)
        e.model.reply = { newTopic("n1", label = "Trails") }
        e.post(count = 12)
        val hiking = e.store.data.topics.single { it.label == "Hiking" }.id
        val trails = e.store.data.topics.single { it.label == "Trails" }.id
        wait(LearnTuning.DAY_MS)
        e.model.gate = CompletableDeferred()
        e.post(count = 12)
        assertEquals(3, e.model.calls.size)
        // \u8fd9\u6b21\u7ed9\u6a21\u578b\u770b\u7684\u8bdd\u9898\u91cc\u300cHiking\u300d\u662f\u7b2c\u51e0\u4e2a
        val lines = e.model.input(2).lines()
        val ref = lines[lines.indexOf("Hiking") - 1].substringAfter("[").substringBefore("]")
        e.model.reply = { """{"signals":[{"ids":["n1"],"topic":"$ref"}]}""" }
        e.runner.mergeTopic(hiking, trails)
        e.model.gate!!.complete(Unit)
        runCurrent()
        val t = e.store.data.topics.single()
        assertEquals(trails, t.id)
        assertEquals(2, t.days)
        assertFalse(LearnDrop.NotApplied in e.runner.state.value.feed.getValue("com.shop").dropped)
    }

    @Test fun unreadableContactStoreDoesNotBlockTopics() = runTest {
        val e = Env(this)
        e.contacts.failLoad = true
        e.model.reply = { aliceReply }
        e.chat("a", "Alice", count = 12)
        assertEquals(1, e.model.calls.size)
        assertTrue(e.model.input(0).lines().contains("Contacts: off"))
        assertEquals(1, e.store.data.topics.size)
        assertEquals(0, e.contacts.saves)
        e.runner.open()
        assertEquals(0, e.contacts.saves)
    }

    private fun seededTopics() = TopicPoolData(topics = listOf(
        ObservedTopic("ka", TopicKind.Interest, "Hiking", 1L, start, mapOf("com.shop" to listOf(20_000L), "com.chat" to listOf(20_000L))),
        ObservedTopic("kb", TopicKind.Interest, "Diabetes", 1L, start, mapOf("com.chat" to listOf(20_000L)), sensitive = true),
    ))

    private fun seededContacts() = ContactPoolData(contacts = listOf(
        ObservedContact("c1", "com.chat", "Alice", 1L, start, relationVotes = mapOf(ContactRelation.Partner to listOf(20_000L)), days = listOf(20_000L)),
        ObservedContact("c2", "com.mail", "Bob", 1L, start, days = listOf(20_000L)),
    ))

    // \u300c\u6e05\u7a7a\u5168\u90e8\u300d\u65f6\u56db\u4efd\u90fd\u8bfb\u4e0d\u51fa\u6765:\u8fde\u6587\u4ef6\u4e00\u8d77\u5220\u6389,\u4e0d\u80fd\u4ec0\u4e48\u90fd\u6ca1\u505a(\u8bfb\u4e0d\u51fa\u6765\u7684\u5b58\u76d8\u53ea\u6709\u8fd9\u4e00\u6761\u51fa\u8def)
    @Test fun clearAllWorksWhenNothingCanBeRead() = runTest {
        val e = Env(this)
        e.digest = true
        e.store.data = seededTopics(); e.store.brokenCopies = 1
        e.contacts.data = seededContacts(); e.contacts.brokenCopies = 2
        e.digestStore.data = DigestData(days = listOf(DayDigest(20_000, start, listOf(DigestLine("\u4e00\u53e5", apps = listOf("com.shop"))))))
        e.journal.data = NoticeJournalData(sinceMs = start, entries = listOf(NoticeEntry("com.shop", start, "t", text = "x")))
        e.store.failLoad = true; e.contacts.failLoad = true; e.digestStore.failLoad = true; e.journal.failLoad = true
        e.purges.topicPurges = setOf("com.old"); e.purges.contactPurges = setOf("com.old")
        e.runner.clearAll()
        assertEquals(1, e.store.wipes)
        assertEquals(1, e.contacts.wipes)
        assertEquals(1, e.digestStore.wipes)
        assertEquals(1, e.journal.wipes)
        assertTrue(e.digestStore.data.days.isEmpty())
        assertEquals(null, e.journal.data)
        assertEquals(0, e.store.brokenCopies)
        assertEquals(0, e.contacts.brokenCopies)
        assertTrue(e.store.data.topics.isEmpty())
        assertTrue(e.contacts.data.contacts.isEmpty())
        // \u90fd\u6e05\u7a7a\u4e86,\u8bb0\u7740\u7684\u8865\u5220\u4e5f\u4e0d\u7528\u505a\u4e86
        assertEquals(emptySet<String>(), e.purges.topicPurges)
        assertEquals(emptySet<String>(), e.purges.contactPurges)
        // \u4e4b\u540e\u7167\u5e38\u80fd\u7528:\u4e0d\u7528\u7b49\u8bfb\u5f97\u51fa\u6765
        e.model.reply = { newTopic("n1") }
        e.post(count = 12)
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
    }

    // \u300c\u6e05\u7a7a\u5168\u90e8\u300d\u8bfb\u5f97\u51fa\u6765\u3001\u5374\u5b58\u4e0d\u4e0a:\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684,\u4e0b\u6b21\u542f\u52a8\u4f1a\u8bfb\u56de\u6765——\u628a\u6587\u4ef6\u5220\u6389
    @Test fun clearAllDeletesTheFileWhenTheEmptyPoolCannotBeSaved() = runTest {
        val e = Env(this)
        e.store.data = seededTopics()
        e.contacts.data = seededContacts()
        e.runner.open()
        e.store.failSave = true; e.contacts.failSave = true
        e.runner.clearAll()
        assertEquals(1, e.store.wipes)
        assertEquals(1, e.contacts.wipes)
        assertTrue(e.store.data.topics.isEmpty())
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertTrue(e.runner.topics.value.isEmpty())
    }

    // \u5173\u6389\u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5e76\u5220\u9664\u65f6\u8bfb\u4e0d\u51fa\u6765:\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u5148\u8865\u5220(\u8fdb\u7a0b\u6ca1\u4e86\u4e5f\u8fd8\u8bb0\u7740:\u8bb0\u5728 LearnPurges \u91cc)
    @Test fun sensitiveDeleteIsMadeUpWhenTheStoresCanBeReadAgain() = runTest {
        val e = Env(this)
        e.store.data = seededTopics()
        e.contacts.data = seededContacts()
        e.store.failLoad = true; e.contacts.failLoad = true
        e.runner.deleteSensitive()
        assertEquals(2, e.store.data.topics.size)
        assertEquals(setOf(LearnRunner.PURGE_SENSITIVE), e.purges.topicPurges)
        assertEquals(setOf(LearnRunner.PURGE_SENSITIVE), e.purges.contactPurges)
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b(\u65b0\u7684 LearnRunner\u3001\u540c\u4e00\u4efd\u8bb0\u5f55):\u4e00\u8bfb\u51fa\u6765\u5c31\u8865\u5220,\u8fd8\u6ca1\u7b49\u5230\u4efb\u4f55\u522b\u7684\u64cd\u4f5c
        e.store.failLoad = false; e.contacts.failLoad = false
        val again = LearnRunner(
            TriageHooks(target = { target }, model = { null }, tokensToday = { 0 }, callsToday = { 0 },
                usageVersion = { MutableStateFlow(0L) }, busy = MutableStateFlow(false)),
            on = { true }, consent = { null }, budgetLimit = { 1 }, language = { "English" }, eligible = { true }, sensitive = { false },
            store = e.store, contactStore = e.contacts, purges = e.purges, clock = { e.now() },
        )
        again.open()
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
        assertTrue(e.contacts.data.contacts.none { ContactRelation.Partner in it.relationVotes })
        assertEquals(2, e.contacts.data.contacts.size)
        assertEquals(emptySet<String>(), e.purges.topicPurges)
        assertEquals(emptySet<String>(), e.purges.contactPurges)
    }

    // \u300c\u6e05\u6389\u8fd9\u4e2a App \u7684\u300d\u4e5f\u4e00\u6837;\u53ea\u6709\u4e00\u4efd\u8bfb\u4e0d\u51fa\u6765\u65f6,\u8bfb\u5f97\u51fa\u6765\u7684\u90a3\u4efd\u5f53\u573a\u6e05
    @Test fun clearAppIsMadeUpForTheStoreThatCouldNotBeRead() = runTest {
        val e = Env(this)
        e.store.data = seededTopics()
        e.contacts.data = seededContacts()
        e.contacts.failLoad = true
        e.runner.clearApp("com.chat")
        assertEquals(mapOf("Hiking" to setOf("com.shop")), e.store.data.topics.associate { it.label to it.evidence.keys })
        assertEquals(emptySet<String>(), e.purges.topicPurges)
        assertEquals(setOf("com.chat"), e.purges.contactPurges)
        assertEquals(2, e.contacts.data.contacts.size)
        e.contacts.failLoad = false
        e.runner.open()
        assertEquals(listOf("Bob"), e.contacts.data.contacts.map { it.name })
        assertEquals(emptySet<String>(), e.purges.contactPurges)
    }

    // \u5220\u4e86\u5374\u6ca1\u5b58\u4e0a:\u8fd8\u8bb0\u7740(\u8fd9\u65f6\u8fdb\u7a0b\u6ca1\u4e86,\u4e0b\u6b21\u8bfb\u51fa\u6765\u4f1a\u8865\u505a)
    @Test fun aPurgeThatCouldNotBeSavedStaysPending() = runTest {
        val e = Env(this)
        e.store.data = seededTopics()
        e.contacts.data = seededContacts()
        e.store.failSave = true; e.contacts.failSave = true
        e.runner.clearApp("com.chat")
        assertEquals(setOf("com.chat"), e.purges.topicPurges)
        assertEquals(setOf("com.chat"), e.purges.contactPurges)
        assertEquals(listOf("Hiking"), e.runner.topics.value.map { it.label })
        assertEquals(listOf("Bob"), e.runner.contactsView.value.contacts.map { it.name })
        // \u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684
        assertEquals(2, e.store.data.topics.size)
        assertEquals(2, e.contacts.data.contacts.size)
    }

    // \u5220\u4e86\u3001\u5f53\u65f6\u6ca1\u5b58\u4e0a\u3001\u540e\u6765\u5b58\u4e0a\u4e86:\u4e0d\u518d\u8bb0\u7740\u3002\u5426\u5219\u4e0b\u6b21\u542f\u52a8\u4f1a\u518d\u5220\u4e00\u904d,\u628a\u8fd9\u4e4b\u540e\u65b0\u6512\u7684\u4e5f\u5220\u6389
    @Test fun aPurgeIsNotRepeatedOnceItReachedTheDisk() = runTest {
        val e = Env(this)
        e.store.data = seededTopics()
        e.contacts.data = seededContacts()
        e.store.failSave = true; e.contacts.failSave = true
        e.runner.clearApp("com.chat")
        // \u5b58\u76d8\u597d\u4e86;\u8fd9\u4e2a App \u4e4b\u540e\u53c8\u6512\u51fa\u4e86\u65b0\u7684\u8bdd\u9898\u548c\u8054\u7cfb\u4eba
        e.store.failSave = false; e.contacts.failSave = false
        e.model.reply = { aliceReply }
        e.chat("a", "Alice", count = 12)
        assertEquals(emptySet<String>(), e.purges.topicPurges)
        assertEquals(emptySet<String>(), e.purges.contactPurges)
        assertEquals(setOf("com.shop", "com.chat"), e.store.data.topics.single().evidence.keys)
        assertEquals(setOf("Alice", "Bob"), e.contacts.data.contacts.map { it.name }.toSet())
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b\u518d\u6253\u5f00:\u65b0\u6512\u7684\u8fd8\u5728
        val again = LearnRunner(
            TriageHooks(target = { target }, model = { null }, tokensToday = { 0 }, callsToday = { 0 },
                usageVersion = { MutableStateFlow(0L) }, busy = MutableStateFlow(false)),
            on = { true }, consent = { null }, budgetLimit = { 1 }, language = { "English" }, eligible = { true }, sensitive = { false },
            store = e.store, contactStore = e.contacts, purges = e.purges, clock = { e.now() },
        )
        again.open()
        assertEquals(setOf("com.shop", "com.chat"), e.store.data.topics.single().evidence.keys)
        assertEquals(setOf("Alice", "Bob"), e.contacts.data.contacts.map { it.name }.toSet())
    }

    // \u540c\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u5bf9\u540c\u4e00\u4e2a App \u518d\u70b9\u4e00\u6b21\u300c\u6e05\u6389\u300d:\u7167\u6837\u518d\u5220(\u4e0a\u4e00\u6b21\u4e4b\u540e\u5185\u5b58\u91cc\u53ef\u80fd\u53c8\u6512\u4e86\u65b0\u7684)
    @Test fun askingAgainPurgesAgain() = runTest {
        val e = Env(this)
        e.runner.open()
        e.model.reply = { aliceReply }
        e.chat("a", "Alice", count = 12)
        e.runner.clearApp("com.chat")
        assertTrue(e.store.data.topics.isEmpty())
        e.chat("a", "Alice", count = 12)
        assertEquals(1, e.store.data.topics.size)
        e.runner.clearApp("com.chat")
        assertTrue(e.store.data.topics.isEmpty())
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertEquals(emptySet<String>(), e.purges.topicPurges)
    }

    // \u7528\u6237\u5220\u4e86\u4e1c\u897f:\u8bfb\u4e0d\u51fa\u6765\u65f6\u53e6\u5b58\u7684\u65e7\u6587\u4ef6(\u91cc\u9762\u53ef\u80fd\u8fd8\u6709\u521a\u5220\u7684)\u4e00\u5e76\u5220\u6389
    @Test fun deletionsDropTheSetAsideCopies() = runTest {
        val e = Env(this)
        e.store.data = seededTopics()
        e.contacts.data = seededContacts()
        fun copies() { e.store.brokenCopies = 1; e.contacts.brokenCopies = 1 }
        fun gone() = e.store.brokenCopies == 0 && e.contacts.brokenCopies == 0
        copies(); e.runner.open(); assertFalse("\u53ea\u662f\u6253\u5f00\u9875\u9762\u4e0d\u5220", gone())
        e.runner.deleteTopic("ka"); assertTrue(gone())
        copies(); e.runner.deleteContact("c2"); assertTrue(gone())
        copies(); e.runner.clearApp("com.chat"); assertTrue(gone())
        copies(); e.runner.deleteSensitive(); assertTrue(gone())
        copies(); e.runner.clearAll(); assertTrue(gone())
    }

    // ---- \u901a\u77e5\u65e5\u5fd7(\u901a\u77e5\u539f\u6587,\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u7528) ----

    private fun TestScope.lockAndUnlock(e: Env) {
        e.locked.value = true; runCurrent(); e.locked.value = false; runCurrent()
    }

    // \u53ea\u6709\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f00\u7740\u624d\u8bb0,\u800c\u4e14\u53ea\u8bb0\u5f52\u7eb3\u6536\u7684\u90a3\u4e9b App
    @Test fun journalTakesOnlyWhatLearningTakesAndOnlyWhenDigestIsOn() = runTest {
        val e = Env(this)
        e.post(pkg = "com.shop")
        assertEquals(0, e.runner.state.value.journal)
        e.digest = true
        e.optOut += "com.bank"
        e.post(pkg = "com.shop", count = 2)
        e.post(pkg = "com.bank")
        assertEquals(2, e.runner.state.value.journal)
        // \u5f52\u7eb3\u5173\u7740\u65f6\u4e00\u6761\u90fd\u4e0d\u8bb0
        e.on = false
        e.post(pkg = "com.shop")
        e.on = true
        lockAndUnlock(e)
        assertEquals(listOf("text 2", "text 3"), e.journal.texts)
    }

    // \u4e0d\u5b9a\u65f6\u5b58\u76d8:\u9501\u5c4f\u65f6\u5b58;\u6512\u591f 20 \u6bb5\u5b58\u4e00\u6b21;\u4e0d\u518d\u770b\u5b88\u65f6\u5b58
    @Test fun journalIsSavedOnLockAndEveryTwentyEntries() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 3)
        assertEquals(0, e.journal.saves)
        e.locked.value = true; runCurrent()
        assertEquals(1, e.journal.saves)
        assertEquals(3, e.journal.texts.size)
        e.locked.value = false; runCurrent()
        // \u6ca1\u6709\u65b0\u7684,\u89e3\u9501\u4e0d\u91cd\u590d\u5b58
        assertEquals(1, e.journal.saves)
        // \u4e00\u4e2a App \u6512\u4e0d\u5230 12 \u6761\u5c31\u4e0d\u4f1a\u53d1\u8bf7\u6c42,\u6362\u7740 App \u6765,\u53ea\u770b\u5b58\u76d8
        (1..LearnRunner.JOURNAL_FLUSH_EVERY).forEach { e.post(pkg = "com.b${it % 4}") }
        assertEquals(2, e.journal.saves)
        assertEquals(3 + LearnRunner.JOURNAL_FLUSH_EVERY, e.journal.texts.size)
    }

    // \u5230\u671f\u7684\u8981\u5220,\u6ca1\u6709\u65b0\u901a\u77e5\u6765\u4e5f\u4e00\u6837(\u4e0b\u4e00\u6b21\u9501\u5c4f\u6216\u89e3\u9501\u65f6)
    @Test fun journalExpiresWithoutNewNotifications() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 2)
        lockAndUnlock(e)
        assertEquals(2, e.journal.texts.size)
        wait(NoticeJournal.KEEP_MS + 60_000)
        assertEquals(2, e.journal.texts.size)
        lockAndUnlock(e)
        assertEquals(0, e.journal.texts.size)
        assertEquals(0, e.runner.state.value.journal)
    }

    // \u6362\u4e00\u4e2a\u8fdb\u7a0b:\u63a5\u7740\u4e0a\u6b21\u5b58\u4e0b\u7684;\u540c\u4e00\u6761\u901a\u77e5\u539f\u6837\u91cd\u53d1\u4e0d\u518d\u8bb0\u4e00\u904d
    @Test fun journalSurvivesARestartWithoutDuplicates() = runTest {
        val e = Env(this)
        e.digest = true
        e.runner.capture(NoticeRecord("k", "com.chat", e.now(), "\u5bb6\u957f\u7fa4", "\u660e\u5929\u5f00\u4f1a", sender = "\u738b\u8001\u5e08", group = true))
        e.runner.capture(NoticeRecord("g", "com.gone", e.now(), "\u522b\u7684", "\u522b\u7684"))
        lockAndUnlock(e)
        val again = LearnRunner(
            TriageHooks(target = { target }, model = { null }, tokensToday = { 0 }, callsToday = { 0 },
                usageVersion = { MutableStateFlow(0L) }, busy = MutableStateFlow(false)),
            on = { true }, consent = { TriageConsent.of(target) }, budgetLimit = { 1 }, language = { "English" }, eligible = { true }, sensitive = { false },
            store = e.store, digest = { true }, journalStore = e.journal, clock = { e.now() },
        )
        again.capture(NoticeRecord("k", "com.chat", e.now() + 5, "\u5bb6\u957f\u7fa4", "\u660e\u5929\u5f00\u4f1a", sender = "\u738b\u8001\u5e08", group = true))
        again.capture(NoticeRecord("k", "com.chat", e.now() + 9, "\u5bb6\u957f\u7fa4", "\u6536\u5230", sender = "\u674e\u8001\u5e08", group = true))
        assertEquals(3, again.state.value.journal)
        // \u6e05\u6389\u53e6\u4e00\u4e2a App \u7684:\u6709\u6539\u52a8,\u5b58\u4e00\u6b21\u76d8(\u8fd9\u4e2a\u5b9e\u4f8b\u6ca1\u5728\u770b\u5b88,\u6ca1\u6709\u9501\u5c4f\u6765\u89e6\u53d1\u5b58\u76d8)
        again.clearApp("com.gone")
        assertEquals(listOf("\u738b\u8001\u5e08" to "\u660e\u5929\u5f00\u4f1a", "\u674e\u8001\u5e08" to "\u6536\u5230"), e.journal.data!!.entries.map { it.sender to it.text })
    }

    /** \u6362\u4e00\u4e2a\u8fdb\u7a0b:\u540c\u6837\u7684\u6587\u4ef6\u3001\u540c\u6837\u8bb0\u7740\u7684\u5f85\u5220,\u65b0\u7684\u5b9e\u4f8b\u3002 */
    private fun newProcess(e: Env) = LearnRunner(
        TriageHooks(target = { target }, model = { null }, tokensToday = { 0 }, callsToday = { 0 },
            usageVersion = { MutableStateFlow(0L) }, busy = MutableStateFlow(false)),
        on = { true }, consent = { TriageConsent.of(target) }, budgetLimit = { 1 }, language = { "English" },
        eligible = { it !in e.optOut }, sensitive = { false },
        store = e.store, contactStore = e.contacts, purges = e.purges,
        digest = { true }, journalStore = e.journal, digestStore = e.digestStore, clock = { e.now() }, zone = { ZoneOffset.UTC },
    )

    private fun rawApps(e: Env) = e.journal.data?.entries.orEmpty().map { it.packageName }

    // \u4e0d\u518d\u4ece\u8fd9\u4e2a App \u5f52\u7eb3\u65f6\u539f\u6587\u90a3\u4efd\u6b63\u597d\u8bfb\u4e0d\u51fa\u6765:\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u5148\u8865\u5220\u3002\u4e0d\u7136\u4e4b\u540e\u8fd9\u4e2a App \u53c8\u88ab\u5141\u8bb8,\u65e7\u539f\u6587\u5c31\u53c8\u56de\u6765\u4e86
    @Test fun revokedAppsRawTextIsRemovedOnceTheJournalLoadsAgain() = runTest {
        val e = Env(this)
        e.journal.data = NoticeJournalData(sinceMs = e.now() - 2_000, entries = listOf(
            NoticeEntry("com.a", e.now() - 1_000, "\u65e7\u4f1a\u8bdd", text = "\u64a4\u9500\u4e4b\u524d\u7684\u539f\u6587"),
            NoticeEntry("com.b", e.now() - 900, "\u522b\u7684", text = "\u522b\u7684 App \u7684"),
        ))
        e.digest = true
        e.journal.failLoad = true
        e.optOut += "com.a"
        e.runner.forgetApps(setOf("com.a"))
        assertEquals(setOf("com.a"), e.purges.journalPurges)
        assertEquals("\u8bfb\u4e0d\u51fa\u6765\u4e0d\u6574\u4efd\u5220", 0, e.journal.wipes)
        // \u4e4b\u540e\u8bfb\u5f97\u51fa\u6765\u4e86,\u8fd9\u4e2a App \u4e5f\u91cd\u65b0\u88ab\u5141\u8bb8
        e.journal.failLoad = false
        e.optOut -= "com.a"
        val view = e.runner.notices(e.now() - 10_000, e.now() + 1, LearnLevel.Balanced) { SourceTier.High }!!
        assertEquals(listOf("com.b"), view.entries.map { it.packageName })
        assertEquals(listOf("com.b"), rawApps(e))
        assertTrue("\u5b58\u4e0a\u4e86\u5c31\u4e0d\u518d\u8bb0\u7740", e.purges.journalPurges.isEmpty())
        // \u91cd\u65b0\u5141\u8bb8\u4e4b\u540e\u65b0\u6765\u7684\u7167\u5e38\u8bb0\u3001\u7167\u5e38\u7559\u7740:\u6362\u4e00\u4e2a\u8fdb\u7a0b\u4e5f\u4e0d\u4f1a\u88ab\u4e0a\u6b21\u7684\u5f85\u5220\u5e26\u8d70
        e.runner.capture(NoticeRecord("n1", "com.a", e.now(), "\u65b0\u4f1a\u8bdd", "\u91cd\u65b0\u5141\u8bb8\u4e4b\u540e\u7684"))
        lockAndUnlock(e)
        val again = newProcess(e)
        assertEquals(listOf("com.b", "com.a"), again.notices(e.now() - 10_000, e.now() + 1, LearnLevel.Balanced) { SourceTier.High }!!.entries.map { it.packageName })
    }

    // \u5220\u4e86\u5374\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u53c8\u6ca1\u4e86:\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684\u3002\u8bb0\u7740\u7684\u5f85\u5220\u5728\u4e0b\u6b21\u8bfb\u51fa\u6765\u65f6\u8865\u505a
    @Test fun revokedAppsRawTextStaysDeletedAfterAFailedSaveAndARestart() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 2)
        e.post(pkg = "com.b", count = 1)
        lockAndUnlock(e)
        assertEquals(3, rawApps(e).size)
        e.journal.failSave = true
        e.optOut += "com.a"
        e.runner.forgetApps(setOf("com.a"))
        assertEquals("\u6ca1\u5b58\u4e0a:\u6587\u4ef6\u91cc\u8fd8\u662f\u4e09\u6761", 3, rawApps(e).size)
        assertEquals(setOf("com.a"), e.purges.journalPurges)
        e.journal.failSave = false
        e.optOut -= "com.a"
        val again = newProcess(e)
        assertEquals(listOf("com.b"), again.notices(e.now() - 10_000, e.now() + 1, LearnLevel.Balanced) { SourceTier.High }!!.entries.map { it.packageName })
        assertEquals(listOf("com.b"), rawApps(e))
        assertTrue(e.purges.journalPurges.isEmpty())
    }

    // \u300c\u6e05\u6389\u8fd9\u4e2a App \u7684\u300d\u65f6\u539f\u6587\u8bfb\u4e0d\u51fa\u6765:\u6574\u4efd\u5220;\u8fde\u5220\u4e5f\u5220\u4e0d\u6389\u7684\u8bdd\u8bb0\u7740\u8fd9\u4e2a App,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a
    @Test fun clearingAnAppWhileTheJournalCanNeitherBeReadNorDeletedIsReplayedLater() = runTest {
        val e = Env(this)
        e.journal.data = NoticeJournalData(sinceMs = e.now() - 2_000, entries = listOf(
            NoticeEntry("com.a", e.now() - 1_000, "\u65e7\u4f1a\u8bdd", text = "\u8981\u6e05\u6389\u7684"),
            NoticeEntry("com.b", e.now() - 900, "\u522b\u7684", text = "\u522b\u7684 App \u7684"),
        ))
        e.digest = true
        e.journal.failLoad = true
        e.journal.failWipe = true
        e.runner.clearApp("com.a")
        // \u8bfb\u4e0d\u51fa\u6765\u65f6\u672c\u6765\u662f\u6574\u4efd\u5220;\u5220\u4e0d\u6389,\u8bb0\u7740\u7684\u5c31\u662f\u300c\u5168\u6e05\u300d
        assertEquals(setOf(":all"), e.purges.journalPurges)
        e.journal.failLoad = false
        e.journal.failWipe = false
        assertTrue(newProcess(e).notices(e.now() - 10_000, e.now() + 1, LearnLevel.Balanced) { SourceTier.High }!!.entries.isEmpty())
        assertTrue(e.journal.data!!.entries.isEmpty())
        assertTrue(e.purges.journalPurges.isEmpty())
        // \u5220\u5f97\u6389\u7684\u65f6\u5019\u6574\u4efd\u5220\u4e86,\u5c31\u6ca1\u6709\u8981\u8865\u505a\u7684
        val e2 = Env(this)
        e2.journal.data = NoticeJournalData(sinceMs = e2.now() - 2_000, entries = listOf(NoticeEntry("com.a", e2.now() - 1_000, "\u65e7\u4f1a\u8bdd", text = "\u8981\u6e05\u6389\u7684")))
        e2.digest = true
        e2.journal.failLoad = true
        e2.runner.clearApp("com.a")
        assertEquals(1, e2.journal.wipes)
        assertTrue(e2.purges.journalPurges.isEmpty())
    }

    // \u9875\u9762\u8981\u77e5\u9053\u8fd8\u7559\u7740\u54ea\u4e9b App \u7684\u901a\u77e5\u539f\u6587(\u53ea\u6709\u5305\u540d):\u53ea\u6709\u539f\u6587\u3001\u8fd8\u6ca1\u5f52\u7eb3\u51fa\u4e1c\u897f\u7684 App \u4e5f\u5f97\u80fd\u5355\u72ec\u6e05\u6389
    @Test fun stateListsTheAppsThatStillHaveRawText() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 2)
        e.post(pkg = "com.b", count = 1)
        assertEquals(setOf("com.a", "com.b"), e.runner.state.value.journalApps)
        e.runner.clearApp("com.a")
        assertEquals(setOf("com.b"), e.runner.state.value.journalApps)
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b\u3001\u6ca1\u5728\u770b\u5b88:\u6253\u5f00\u5185\u5bb9\u9875\u65f6\u628a\u539f\u6587\u8bfb\u51fa\u6765,\u9875\u9762\u4e0a\u7167\u6837\u5217\u5f97\u51fa
        lockAndUnlock(e)
        val again = newProcess(e)
        assertEquals(emptySet<String>(), again.state.value.journalApps)
        again.open()
        assertEquals(setOf("com.b"), again.state.value.journalApps)
    }

    // \u6e05\u7a7a\u5168\u90e8\u65f6,\u6709\u4e00\u4efd\u65e2\u8bfb\u4e0d\u51fa\u6765\u3001\u6587\u4ef6\u4e5f\u5220\u4e0d\u6389:\u4e0d\u80fd\u5f53\u6210\u6e05\u6389\u4e86\u3002\u8bb0\u4e00\u4e2a\u300c\u5168\u6e05\u300d,\u8bfb\u5f97\u51fa\u6765\u65f6\u7167\u5b83\u6e05\u7a7a
    @Test fun clearAllThatCouldNotWipeAFileIsFinishedWhenItLoadsAgain() = runTest {
        val e = Env(this)
        e.digest = true
        e.store.data = TopicPoolData(topics = listOf(ObservedTopic("k1", TopicKind.Interest, "\u5f92\u6b65", 1L, start).on("com.a" to listOf(20_000L, 19_999L))))
        e.contacts.data = ContactPoolData(contacts = listOf(ObservedContact("c1", "com.a", "\u5f20\u4e09", 1L, start, days = listOf(20_000L))))
        e.journal.data = NoticeJournalData(sinceMs = e.now() - 2_000, entries = listOf(NoticeEntry("com.a", e.now() - 1_000, "\u4f1a\u8bdd", text = "\u539f\u6587")))
        e.digestStore.data = DigestData(days = listOf(DayDigest(20_000, start, listOf(DigestLine("\u4e00\u53e5", apps = listOf("com.a"))))))
        e.store.failLoad = true; e.store.failWipe = true
        e.contacts.failLoad = true; e.contacts.failWipe = true
        e.journal.failLoad = true; e.journal.failWipe = true
        e.digestStore.failLoad = true; e.digestStore.failWipe = true
        e.runner.clearAll()
        assertEquals(setOf(":all"), e.purges.topicPurges)
        assertEquals(setOf(":all"), e.purges.contactPurges)
        assertEquals(setOf(":all"), e.purges.journalPurges)
        assertEquals(setOf(":all"), e.purges.digestPurges)
        // \u5b58\u50a8\u597d\u4e86,\u6362\u4e00\u4e2a\u8fdb\u7a0b:\u8bfb\u51fa\u6765\u65f6\u90fd\u6e05\u7a7a,\u5e76\u4e14\u5b58\u4e0a\u3001\u4e0d\u518d\u8bb0\u7740
        e.store.failLoad = false; e.store.failWipe = false
        e.contacts.failLoad = false; e.contacts.failWipe = false
        e.journal.failLoad = false; e.journal.failWipe = false
        e.digestStore.failLoad = false; e.digestStore.failWipe = false
        val again = newProcess(e)
        again.open()
        assertTrue(again.topics.value.isEmpty())
        assertTrue(again.contactsView.value.contacts.isEmpty())
        assertTrue(again.digestDays.value.isEmpty())
        assertEquals(0, again.state.value.journal)
        assertTrue(e.store.data.topics.isEmpty())
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertTrue(e.journal.data!!.entries.isEmpty())
        assertTrue(e.digestStore.data.days.isEmpty())
        for (left in listOf(e.purges.topicPurges, e.purges.contactPurges, e.purges.journalPurges, e.purges.digestPurges)) assertTrue(left.isEmpty())
    }

    // \u5355\u5220\u4e00\u4e2a\u8054\u7cfb\u4eba\u6ca1\u5b58\u4e0a(\u5185\u5b58\u91cc\u5df2\u7ecf\u7a7a\u4e86,\u6587\u4ef6\u91cc\u8fd8\u5728),\u518d\u6e05\u7a7a\u5168\u90e8:\u5185\u5b58\u662f\u7a7a\u7684\u4e5f\u5f97\u628a\u6587\u4ef6\u6e05\u6389,\u4e0d\u80fd\u53ea\u628a\u5f85\u5220\u5212\u6389
    @Test fun clearAllAfterAnUnsavedContactDeleteStillCleansTheFile() = runTest {
        fun seeded() = Env(this).also {
            it.contacts.data = ContactPoolData(contacts = listOf(ObservedContact("c1", "com.a", "\u5f20\u4e09", 1L, start, days = listOf(20_000L))))
        }
        // \u6e05\u7a7a\u65f6\u5b58\u50a8\u5df2\u7ecf\u597d\u4e86:\u5b58\u4e0a\u7a7a\u7684,\u4e0d\u518d\u8bb0\u7740
        seeded().let { e ->
            e.contacts.failSave = true
            e.runner.deleteContact("c1")
            assertEquals(setOf(":contact:c1"), e.purges.contactPurges)
            assertEquals("\u6ca1\u5b58\u4e0a,\u6587\u4ef6\u91cc\u8fd8\u5728", 1, e.contacts.data.contacts.size)
            e.contacts.failSave = false
            e.runner.clearAll()
            assertTrue(e.contacts.data.contacts.isEmpty())
            assertTrue(e.purges.contactPurges.isEmpty())
            val again = newProcess(e)
            again.open()
            assertTrue(again.contactsView.value.contacts.isEmpty())
        }
        // \u6e05\u7a7a\u65f6\u8fd8\u662f\u5b58\u4e0d\u4e0a:\u9000\u5230\u5220\u6587\u4ef6
        seeded().let { e ->
            e.contacts.failSave = true
            e.runner.deleteContact("c1")
            e.runner.clearAll()
            assertEquals(1, e.contacts.wipes)
            assertTrue(e.contacts.data.contacts.isEmpty())
            assertTrue(e.purges.contactPurges.isEmpty())
        }
        // \u6e05\u7a7a\u65f6\u65e2\u5b58\u4e0d\u4e0a\u4e5f\u5220\u4e0d\u6389:\u5f85\u5220\u4e0d\u80fd\u4e22,\u8bb0\u6210\u300c\u5168\u6e05\u300d;\u5b58\u50a8\u597d\u4e86\u4e4b\u540e\u8865\u6e05
        seeded().let { e ->
            e.contacts.failSave = true
            e.runner.deleteContact("c1")
            e.contacts.failWipe = true
            e.runner.clearAll()
            assertEquals(setOf(":all"), e.purges.contactPurges)
            assertEquals(1, e.contacts.data.contacts.size)
            e.contacts.failSave = false
            e.contacts.failWipe = false
            val again = newProcess(e)
            again.open()
            assertTrue(again.contactsView.value.contacts.isEmpty())
            assertTrue(e.contacts.data.contacts.isEmpty())
            assertTrue(e.purges.contactPurges.isEmpty())
        }
    }

    // \u7b2c\u4e00\u6b21\u6e05\u7a7a\u5168\u90e8\u65f6\u8054\u7cfb\u4eba\u65e2\u6ca1\u5b58\u4e0a\u4e5f\u6ca1\u5220\u6389,\u5b58\u50a8\u597d\u4e86\u4e4b\u540e\u5728\u540c\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u518d\u6e05\u4e00\u6b21:\u5185\u5b58\u65e9\u5c31\u7a7a\u4e86,\u8fd9\u4e00\u6b21\u4e5f\u8981\u771f\u7684\u628a\u6587\u4ef6\u6e05\u6389
    @Test fun aSecondClearAllFinishesWhatTheFirstCouldNot() = runTest {
        val e = Env(this)
        e.contacts.data = ContactPoolData(contacts = listOf(ObservedContact("c1", "com.a", "\u5f20\u4e09", 1L, start, days = listOf(20_000L))))
        e.contacts.failSave = true
        e.contacts.failWipe = true
        e.runner.clearAll()
        assertEquals(setOf(":all"), e.purges.contactPurges)
        assertEquals(1, e.contacts.data.contacts.size)
        e.contacts.failSave = false
        e.contacts.failWipe = false
        e.runner.clearAll()
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertTrue(e.purges.contactPurges.isEmpty())
    }

    // \u4ee5\u524d\u6309\u901a\u77e5\u952e\u5b58\u4e0b\u6765\u7684\u8054\u7cfb\u4eba:\u8bfb\u51fa\u6765\u65f6\u540c\u540d\u7684\u5e76\u6210\u4e00\u6761\u5e76\u5b58\u4e0a;\u8bb0\u7740\u7684\u3001\u6ca1\u5b58\u4e0a\u7684\u5220\u9664(\u8bb0\u7684\u662f\u4ee5\u524d\u7684 id)\u5148\u8865\u505a,\u5220\u6389\u7684\u4e0d\u501f\u7740\u5408\u5e76\u56de\u6765
    @Test fun storedContactsAreMergedByConversationNameWhenLoaded() = runTest {
        fun old(key: String, title: String) = com.orbit.assistant.core.proactive.ContactIdentity.of(
            "com.chat", key, title, com.orbit.assistant.core.proactive.ContactIdStrategy.KeyAndTitle)!!.id
        val e = Env(this)
        e.contacts.data = ContactPoolData(contacts = listOf(
            ObservedContact(old("k1", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1L, start, days = listOf(19_998L)),
            ObservedContact(old("k2", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1L, start, days = listOf(19_999L)),
            ObservedContact(old("k3", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1L, start, days = listOf(20_000L)),
            ObservedContact(old("k4", "\u5220\u6389\u7684\u7fa4"), "com.chat", "\u5220\u6389\u7684\u7fa4", 1L, start, days = listOf(20_000L)),
            ObservedContact(old("k5", "\u5220\u6389\u7684\u7fa4"), "com.chat", "\u5220\u6389\u7684\u7fa4", 1L, start, days = listOf(19_999L)),
        ))
        e.purges.contactPurges = setOf(":contact:" + old("k4", "\u5220\u6389\u7684\u7fa4"))
        e.runner.open()
        val shown = e.runner.contactsView.value.contacts
        assertEquals(listOf("\u5bb6\u957f\u7fa4"), shown.map { it.name })
        assertEquals(listOf(19_998L, 19_999L, 20_000L), shown.single().days)
        assertTrue(shown.single().established)
        // \u5b58\u4e0a\u4e86:\u6587\u4ef6\u91cc\u4e5f\u662f\u5e76\u597d\u7684\u4e00\u6761,\u8bb0\u7740\u7684\u5220\u9664\u5212\u6389\u4e86
        assertEquals(1, e.contacts.data.contacts.size)
        assertTrue(e.contacts.data.contacts.single().id.startsWith("t"))
        assertTrue(e.purges.contactPurges.isEmpty())
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b\u518d\u8bfb:\u4e0d\u518d\u52a8
        val saves = e.contacts.saves
        val again = newProcess(e)
        again.open()
        assertEquals(1, again.contactsView.value.contacts.size)
        assertEquals(saves, e.contacts.saves)
    }

    // \u6362\u8eab\u4efd\u4e4b\u540e\u6ca1\u5b58\u4e0a(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b),\u7528\u6237\u5220\u6389\u4e86\u6362\u597d\u7684\u90a3\u4e00\u6761,\u4e5f\u6ca1\u5b58\u4e0a,\u8fdb\u7a0b\u6ca1\u4e86\u3002\u4e0b\u6b21\u8bfb\u51fa\u6765\u7684\u8fd8\u662f\u6362\u4e4b\u524d\u7684\u6587\u4ef6:
    // \u8bb0\u7740\u7684\u5220\u9664\u8981\u4f5c\u6570,\u540c\u540d\u7684\u90a3\u51e0\u6761\u4e0d\u80fd\u518d\u6362\u4e00\u904d\u8eab\u4efd\u5c31\u56de\u6765
    @Test fun aDeleteMadeAfterAnUnsavedMigrationStillHolds() = runTest {
        fun old(key: String, title: String) = com.orbit.assistant.core.proactive.ContactIdentity.of(
            "com.chat", key, title, com.orbit.assistant.core.proactive.ContactIdStrategy.KeyAndTitle)!!.id
        val e = Env(this)
        e.contacts.data = ContactPoolData(contacts = listOf(
            ObservedContact(old("k1", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1L, start, days = listOf(19_999L)),
            ObservedContact(old("k2", "\u5bb6\u957f\u7fa4"), "com.chat", "\u5bb6\u957f\u7fa4", 1L, start, days = listOf(20_000L)),
        ))
        e.contacts.failSave = true
        e.runner.open()
        val merged = e.runner.contactsView.value.contacts.single()
        assertTrue(merged.id.startsWith("t"))
        e.runner.deleteContact(merged.id)
        assertEquals(2, e.contacts.data.contacts.size)
        assertEquals(1, e.purges.contactPurges.size)
        e.contacts.failSave = false
        val again = newProcess(e)
        again.open()
        assertTrue(again.contactsView.value.contacts.isEmpty())
        assertTrue(e.contacts.data.contacts.isEmpty())
        assertTrue(merged.id in e.contacts.data.blocked)
        assertTrue(e.purges.contactPurges.isEmpty())
    }

    // \u6e05\u7a7a\u5168\u90e8\u6b63\u5e38\u505a\u5b8c:\u6ca1\u6709\u8bb0\u7740\u7684\u5f85\u5220(\u4ee5\u524d\u8bb0\u7740\u7684\u4e5f\u4e00\u5e76\u5212\u6389)
    @Test fun clearAllLeavesNoPendingDeletionsWhenItWorked() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 2)
        e.purges.topicPurges = setOf(":topic:k9")
        e.purges.digestPurges = setOf("com.gone")
        e.purges.journalPurges = setOf("com.gone")
        e.runner.clearAll()
        for (left in listOf(e.purges.topicPurges, e.purges.contactPurges, e.purges.journalPurges, e.purges.digestPurges)) assertTrue(left.toString(), left.isEmpty())
    }

    // \u4e00\u4e2a\u901a\u77e5\u952e\u88ab\u8ba4\u6210\u53cd\u590d\u91cd\u53d1\u7684\u72b6\u6001\u663e\u793a(\u5bfc\u822a\u64ad\u62a5\u4e4b\u7c7b):\u5b83\u521a\u6536\u8fdb\u6765\u3001\u8fd8\u6ca1\u5f52\u7eb3\u7684\u90a3\u51e0\u6761\u53bb\u6389,\u901a\u77e5\u539f\u6587\u91cc\u7684\u4e5f\u53bb\u6389;\u522b\u7684\u952e\u4e0d\u52a8
    @Test fun aKeyRecognisedAsAStatusDisplayLosesWhatItJustAdded() = runTest {
        val e = Env(this)
        e.digest = true
        // \u540c\u4e00\u4e2a\u952e\u4e0a\u4e00\u5c0f\u65f6\u524d\u7684\u4e00\u6761\u6b63\u5e38\u901a\u77e5(\u5f88\u591a App \u6240\u6709\u63a8\u9001\u5171\u7528\u4e00\u4e2a\u901a\u77e5\u952e):\u4e0d\u80fd\u8ddf\u7740\u4e22
        e.runner.capture(NoticeRecord("nav", "com.maps", e.now(), "\u5e38\u53bb\u7684\u5730\u65b9\u6709\u65b0\u7684\u8bc4\u4ef7", "\u70b9\u5f00\u770b\u770b"))
        wait(3_600_000L)
        val burst = e.now()
        repeat(3) { i -> e.runner.capture(NoticeRecord("nav", "com.maps", burst + i * 2_000L, "${300 - i * 10} \u7c73\u540e\u53f3\u8f6c", "\u67d0\u67d0\u8def")) }
        e.runner.capture(NoticeRecord("promo", "com.maps", burst + 9, "\u5468\u8fb9\u4f18\u60e0", "\u6ee1\u51cf\u5238\u5230\u8d26"))
        runCurrent()
        assertEquals(5, e.runner.state.value.journal)
        e.runner.dropLive("nav", "com.maps", burst + 6_000L - 60_000L)
        assertEquals(listOf("\u5e38\u53bb\u7684\u5730\u65b9\u6709\u65b0\u7684\u8bc4\u4ef7", "\u5468\u8fb9\u4f18\u60e0"), e.journal.data!!.entries.map { it.title })
        assertEquals(2, e.runner.state.value.journal)
        // \u6ca1\u6709\u8fd9\u4e2a\u952e\u7684\u4e1c\u897f\u65f6\u4ec0\u4e48\u90fd\u4e0d\u505a
        val saves = e.journal.saves
        e.runner.dropLive("nothing", "com.maps", 0)
        assertEquals(saves, e.journal.saves)
    }

    // \u8ba4\u51fa\u4e00\u4e2a\u952e\u662f\u72b6\u6001\u663e\u793a\u65f6,\u6b63\u5728\u7ed9\u8fd9\u4e2a App \u5199\u5206\u6bb5\u5f52\u7eb3\u7684\u8bf7\u6c42\u53d6\u6d88:\u4e0d\u7136\u56de\u590d\u56de\u6765,\u7167\u7740\u521a\u53bb\u6389\u7684\u90a3\u51e0\u6761\u539f\u6587\u5199\u7684\u53e5\u5b50\u8fd8\u662f\u8fdb\u4e86\u5f52\u7eb3\u3002
    // \u522b\u7684 App \u7684\u8bf7\u6c42\u4e0d\u52a8
    @Test fun aNotesRequestInFlightIsCancelledWhenItsAppTurnsOutToPostAStatusDisplay() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.maps", count = 19)
        e.model.gate = CompletableDeferred()
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.maps")
        assertTrue(e.runner.requestActive)
        e.runner.dropLive("x", "com.other", 0)
        assertTrue(e.runner.requestActive)
        e.runner.dropLive("k20", "com.maps", e.now() - 60_000L)
        assertFalse(e.runner.requestActive)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.digestStore.data.notes.isEmpty())
        assertEquals(19, e.runner.state.value.journal)
    }

    // \u8ba4\u51fa\u72b6\u6001\u663e\u793a\u65f6,\u5f52\u7eb3\u8bdd\u9898\u7684\u8bf7\u6c42\u6b63\u5e26\u7740\u5b83\u521a\u6536\u8fdb\u6765\u7684\u90a3\u51e0\u6761\u5728\u9014:\u53d6\u6d88,\u90a3\u51e0\u6761\u53bb\u6389\u3002\u4e0d\u7136\u56de\u590d\u56de\u6765,\u7167\u7740\u5b83\u4eec\u5f52\u7eb3\u51fa\u7684\u8bdd\u9898\u8fd8\u662f\u5b58\u4e0b\u4e86;
    // \u9501\u5c4f\u518d\u53d6\u6d88\u4e00\u6b21\u7684\u8bdd,\u5b83\u4eec\u56de\u5230\u5f85\u5f52\u7eb3,\u89e3\u9501\u540e\u53c8\u53d1\u7ed9\u6a21\u578b
    @Test fun aLearnRequestInFlightIsCancelledWhenItCarriesAStatusDisplay() = runTest {
        val e = Env(this)
        repeat(9) { i -> e.runner.capture(NoticeRecord("normal-$i", "com.maps", e.now(), "\u666e\u901a\u901a\u77e5 $i", "\u666e\u901a\u5185\u5bb9 $i")) }
        e.model.gate = CompletableDeferred()
        e.model.reply = { """{"signals":[{"ids":["n10"],"new":{"kind":"routine","label":"\u5bfc\u822a\u64ad\u62a5"}}]}""" }
        repeat(3) { i -> e.runner.capture(NoticeRecord("nav", "com.maps", e.now() + i * 2_000L, "\u5bfc\u822a", "NAV_TEXT_$i")) }
        runCurrent()
        assertEquals(1, e.model.calls.size)
        assertTrue(e.runner.requestActive)
        assertTrue(e.model.input(0).contains("NAV_TEXT_0"))
        e.runner.dropLive("nav", "com.maps", e.now() - 60_000L)
        runCurrent()
        assertFalse(e.runner.requestActive)
        assertEquals(1, e.model.cancelled)
        assertEquals(9, e.runner.state.value.pending)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.store.data.topics.isEmpty())
        // \u5269\u4e0b\u7684\u7167\u5e38\u518d\u53d1(\u5230\u671f\u4e4b\u540e),\u91cc\u9762\u6ca1\u6709\u90a3\u51e0\u6761
        e.model.gate = null
        e.model.reply = { """{"signals":[]}""" }
        wait(LearnTuning.DUE_AGE_MS + 1)
        e.post(pkg = "com.other")
        val resent = e.model.calls.indices.first { it > 0 && e.model.packages()[it] == "com.maps" }
        assertTrue(e.model.input(resent).contains("\u666e\u901a\u5185\u5bb9 0"))
        assertFalse(e.model.input(resent).contains("NAV_TEXT"))
        // \u522b\u7684\u952e\u3001\u8fd9\u4e2a\u952e\u66f4\u65e9\u7684\u4e8b\u4ef6\u5728\u9014\u65f6\u4e0d\u53d6\u6d88
        val f = Env(this)
        f.model.gate = CompletableDeferred()
        f.post(pkg = "com.maps", count = 12)
        assertTrue(f.runner.requestActive)
        f.runner.dropLive("nav", "com.maps", f.now() - 60_000L)
        f.runner.dropLive("k1", "com.maps", f.now() + 1)
        assertTrue(f.runner.requestActive)
    }

    // \u8ba4\u51fa\u72b6\u6001\u663e\u793a\u7684\u90a3\u4e00\u523b\u901a\u77e5\u539f\u6587\u8bfb\u4e0d\u51fa\u6765(\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528):\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u5148\u53bb\u6389\u90a3\u4e00\u9635\u7684\u518d\u9009\u6279\u3002
    // \u4e0d\u7136\u5b83\u4eec\u8fd8\u7b97\u6ca1\u5f52\u7eb3\u8fc7,\u4e0b\u4e00\u6b21\u5206\u6bb5\u5f52\u7eb3\u53c8\u53d1\u7ed9\u6a21\u578b\u3002\u540c\u4e00\u4e2a\u952e\u4e0a\u4e4b\u540e\u7684\u6b63\u5e38\u901a\u77e5\u4e0d\u52a8
    @Test fun aStatusDisplaysRawTextIsRemovedOnceTheJournalLoadsAgain() = runTest {
        val e = Env(this)
        e.digest = true
        val since = start - 60_000L
        val keyId = com.orbit.assistant.core.proactive.NoticeDedup.idOf("nav")
        e.journal.data = NoticeJournalData(sinceMs = start - 3_600_000L, entries = listOf(
            NoticeEntry("com.maps", start - 3_000_000L, "\u66f4\u65e9\u7684\u6b63\u5e38\u901a\u77e5", text = "\u540c\u4e00\u4e2a\u952e", keyId = keyId),
            NoticeEntry("com.maps", start - 30_000L, "\u5bfc\u822a", text = "300 \u7c73\u540e\u53f3\u8f6c", keyId = keyId),
            NoticeEntry("com.maps", start - 20_000L, "\u5bfc\u822a", text = "200 \u7c73\u540e\u53f3\u8f6c", keyId = keyId),
            NoticeEntry("com.maps", start - 10_000L, "\u5468\u8fb9\u4f18\u60e0", text = "\u53e6\u4e00\u4e2a\u952e", keyId = "other"),
            NoticeEntry("com.maps", start + 600_000L, "\u4e4b\u540e\u7684\u6b63\u5e38\u901a\u77e5", text = "\u540c\u4e00\u4e2a\u952e", keyId = keyId),
        ))
        e.journal.failLoad = true
        e.runner.dropLive("nav", "com.maps", since)
        assertEquals(1, e.purges.journalPurges.size)
        assertEquals(5, e.journal.data!!.entries.size)
        e.journal.failLoad = false
        e.runner.open()
        assertEquals(listOf("\u66f4\u65e9\u7684\u6b63\u5e38\u901a\u77e5", "\u5468\u8fb9\u4f18\u60e0", "\u4e4b\u540e\u7684\u6b63\u5e38\u901a\u77e5"), e.journal.data!!.entries.map { it.title })
        assertTrue(e.purges.journalPurges.isEmpty())
    }

    // \u539f\u6587\u53bb\u6389\u4e86\u5374\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u6ca1\u4e86:\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684,\u4e0b\u6b21\u8bfb\u51fa\u6765\u8865\u505a
    @Test fun aStatusDisplaysRawTextRemovalSurvivesAFailedSave() = runTest {
        val e = Env(this)
        e.digest = true
        wait(60_000L)
        repeat(3) { i -> e.runner.capture(NoticeRecord("nav", "com.maps", e.now() - 6_000L + i * 2_000L, "${300 - i * 10} \u7c73\u540e\u53f3\u8f6c", "\u67d0\u67d0\u8def")) }
        e.runner.capture(NoticeRecord("promo", "com.maps", e.now() - 9, "\u5468\u8fb9\u4f18\u60e0", "\u6ee1\u51cf\u5238\u5230\u8d26"))
        runCurrent()
        lockAndUnlock(e)
        assertEquals(4, e.journal.data!!.entries.size)
        e.journal.failSave = true
        e.runner.dropLive("nav", "com.maps", e.now() - 60_000L)
        assertEquals(4, e.journal.data!!.entries.size)
        assertEquals(1, e.purges.journalPurges.size)
        e.journal.failSave = false
        val again = newProcess(e)
        again.open()
        assertEquals(listOf("\u5468\u8fb9\u4f18\u60e0"), e.journal.data!!.entries.map { it.title })
        assertTrue(e.purges.journalPurges.isEmpty())
    }

    // \u6bcf\u4e00\u6761\u6e05\u9664\u8def\u5f84\u90fd\u8981\u628a\u901a\u77e5\u539f\u6587\u5e26\u8d70(\u548c\u300c\u7981\u7528 App \u540e\u8981\u6e05\u6389\u6392\u7740\u961f\u7684\u300d\u662f\u540c\u4e00\u7c7b)
    @Test fun journalFollowsEveryPurgePath() = runTest {
        fun Env.seed(): Env {
            digest = true
            post(pkg = "com.a", count = 2)
            post(pkg = "com.b", count = 1)
            return this
        }
        fun apps(e: Env) = e.journal.data?.entries.orEmpty().map { it.packageName }
        // \u53d6\u6d88\u52fe\u9009\u3001\u5728\u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u7981\u7528\u3001\u300c\u4e0d\u4ece\u5b83\u5f52\u7eb3\u300d:\u90fd\u662f\u8fd9\u4e2a App \u4e0d\u518d\u5f52\u7eb3,\u7136\u540e\u91cd\u65b0\u770b\u4e00\u904d
        Env(this).seed().let { e ->
            e.optOut += "com.a"
            e.runner.forgetApps(setOf("com.a"))
            assertEquals(listOf("com.b"), apps(e))
            assertEquals(1, e.runner.state.value.journal)
        }
        // \u6e05\u6389\u8fd9\u4e2a App \u7684
        Env(this).seed().let { e ->
            e.runner.clearApp("com.a")
            assertEquals(listOf("com.b"), apps(e))
        }
        // \u6e05\u7a7a\u5168\u90e8
        Env(this).seed().let { e ->
            lockAndUnlock(e)
            assertEquals(3, apps(e).size)
            e.runner.clearAll()
            assertEquals(emptyList<String>(), apps(e))
            assertEquals(0, e.runner.state.value.journal)
        }
        // \u5173\u6389\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d
        Env(this).seed().let { e ->
            lockAndUnlock(e)
            e.digest = false
            e.runner.poke()
            assertEquals(emptyList<String>(), apps(e))
            assertTrue(e.journal.wipes > 0)
            assertEquals(0, e.runner.state.value.journal)
        }
        // \u5173\u6389\u5f52\u7eb3\u3001\u5173\u6389\u4e3b\u52a8\u80fd\u529b(\u90fd\u8d70 clear)
        Env(this).seed().let { e ->
            lockAndUnlock(e)
            e.on = false
            e.runner.clear()
            assertEquals(emptyList<String>(), apps(e))
            assertEquals(0, e.runner.state.value.journal)
        }
    }

    // \u65e5\u5fd7\u4e00\u65f6\u8bfb\u4e0d\u51fa\u6765:\u4e0d\u8bb0\u3001\u4e0d\u5b58(\u4e0d\u62ff\u7a7a\u7684\u53bb\u76d6);\u300c\u6e05\u7a7a\u5168\u90e8\u300d\u300c\u6e05\u6389\u8fd9\u4e2a App \u7684\u300d\u7167\u6837\u628a\u6587\u4ef6\u5220\u6389
    @Test fun unreadableJournalIsNeverOverwrittenButCanStillBeWiped() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 2)
        lockAndUnlock(e)
        val saved = e.journal.data
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b,\u8fd9\u65f6\u8bfb\u4e0d\u51fa\u6765
        e.journal.failLoad = true
        val again = LearnRunner(
            TriageHooks(target = { target }, model = { null }, tokensToday = { 0 }, callsToday = { 0 },
                usageVersion = { MutableStateFlow(0L) }, busy = MutableStateFlow(false)),
            on = { true }, consent = { TriageConsent.of(target) }, budgetLimit = { 1 }, language = { "English" }, eligible = { true }, sensitive = { false },
            store = e.store, digest = { true }, journalStore = e.journal, clock = { e.now() },
        )
        val saves = e.journal.saves
        again.capture(NoticeRecord("x", "com.a", e.now(), "t", "new"))
        again.poke()
        assertEquals(saves, e.journal.saves)
        assertEquals(saved, e.journal.data)
        again.clearApp("com.a")
        assertEquals(null, e.journal.data)
        e.journal.data = saved
        again.clearAll()
        assertEquals(null, e.journal.data)
    }

    // ---- \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7684\u7b2c 1 \u7ea7:\u5206\u6bb5\u5f52\u7eb3 ----

    private val oneNote = """{"notes":[{"ids":["e1","e2"],"text":"\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"}]}"""

    // \u4e00\u4e2a App \u6512\u591f 20 \u6bb5\u6ca1\u5f52\u7eb3\u8fc7\u7684:\u53d1\u4e00\u6279(\u53ea\u6709\u8fd9\u4e2a App\u3001\u6ca1\u6709\u5de5\u5177),\u8bb0\u4e0b\u53e5\u5b50\u548c\u5b83\u7684\u4f9d\u636e,\u8fd9\u4e00\u6279\u4e0d\u518d\u53d1
    @Test fun notesBatchIsSentWhenDueAndStoredWithItsGrounds() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.shop", count = LearnTuning.NOTES_DUE_COUNT - 1)
        // \u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279(12 \u6761)\u5148\u53d1\u8fc7\u4e86;\u5206\u6bb5\u5f52\u7eb3\u8fd8\u5dee\u4e00\u6bb5
        assertEquals(listOf(false), e.model.calls.indices.map(e.model::isNotes))
        e.post(pkg = "com.shop")
        assertEquals(listOf(false, true), e.model.calls.indices.map(e.model::isNotes))
        assertTrue(e.model.tools.last().isEmpty())
        assertEquals(LearnTuning.NOTES_BATCH_MAX, Regex("\\[e\\d+] time:").findAll(e.model.input(1)).count())
        val note = e.digestStore.data.notes.single()
        assertEquals("\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86", note.text)
        assertEquals("com.shop", note.packageName)
        assertEquals(2, note.count)
        assertEquals(listOf("\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"), e.runner.digestNotes.value.map { it.text })
        // \u8fd9 20 \u6bb5\u8bb0\u6210\u505a\u8fc7\u4e86(\u539f\u6587\u8fd8\u7559\u7740),\u4e0d\u518d\u53d1
        assertEquals(LearnTuning.NOTES_DUE_COUNT, e.journal.data!!.entries.count { it.noted })
        e.busy.value = true; runCurrent(); e.busy.value = false; runCurrent()
        assertEquals(2, e.model.calls.size)
        assertEquals(LearnStatus.Waiting, e.runner.state.value.status)
    }

    // \u6512\u4e0d\u591f 20 \u6bb5\u7684,\u6700\u65e7\u7684\u4e00\u6bb5\u8fc7\u4e86\u4e24\u5c0f\u65f6\u4e5f\u53d1(\u6709\u4e8b\u53d1\u751f\u65f6\u624d\u770b,\u4e0d\u5b9a\u65f6)
    @Test fun notesBatchIsSentWhenItsOldestEntryIsOldEnough() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.a", count = 3)
        wait(LearnTuning.NOTES_DUE_AGE_MS)
        assertTrue(e.model.calls.none { e.model.isNotes(e.model.calls.indexOf(it)) })
        // \u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279(\u8fc7\u4e86 30 \u5206\u949f)\u5148\u53d1,\u56de\u6765\u4e4b\u540e\u63a5\u7740\u53d1\u5206\u6bb5\u5f52\u7eb3
        e.post(pkg = "com.other")
        assertEquals(listOf("com.a" to false, "com.a" to true), e.model.calls.indices.map { e.model.packages()[it] to e.model.isNotes(it) })
        assertEquals(1, e.digestStore.data.notes.size)
    }

    // \u56de\u590d\u8bfb\u4e0d\u61c2:\u8fd9\u4e00\u6279\u7b97\u505a\u8fc7(\u4e0d\u518d\u53d1\u540c\u4e00\u6279),\u505c\u4e00\u6bb5;\u6839\u672c\u6ca1\u8fde\u4e0a:\u7559\u7740,\u505c\u4e00\u6bb5\u4e4b\u540e\u518d\u53d1\u540c\u4e00\u6279
    @Test fun notesFailuresFollowTheSameRulesAsLearning() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.reply = { """{"signals":[]}""" }
        e.model.notesReply = { "I cannot do that." }
        e.post(pkg = "com.a", count = 20)
        assertEquals(1, e.model.calls.indices.count(e.model::isNotes))
        assertEquals(20, e.journal.data!!.entries.count { it.noted })
        assertTrue(e.digestStore.data.notes.isEmpty())
        assertEquals(LearnStatus.Waiting, e.runner.state.value.status)
        // \u6ca1\u8fde\u4e0a
        val f = Env(this)
        f.digest = true
        f.model.reply = { """{"signals":[]}""" }
        f.post(pkg = "com.a", count = 19)
        f.model.error = ModelError.Network()
        f.post(pkg = "com.a")
        val notesCalls = { f.model.calls.indices.count(f.model::isNotes) }
        assertEquals(1, notesCalls())
        assertEquals(0, f.journal.data?.entries.orEmpty().count { it.noted })
        f.model.error = null
        f.model.notesReply = { oneNote }
        f.busy.value = true; runCurrent(); f.busy.value = false; runCurrent()
        assertEquals("\u505c\u7740\u7684\u65f6\u5019\u4e0d\u53d1", 1, notesCalls())
        wait(LearnTuning.failureHoldMs(1))
        f.busy.value = true; runCurrent(); f.busy.value = false; runCurrent()
        assertEquals(2, notesCalls())
        assertEquals(listOf("\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"), f.digestStore.texts)
    }

    // \u9501\u5c4f:\u6b63\u5728\u53d1\u7684\u5206\u6bb5\u5f52\u7eb3\u53d6\u6d88,\u90a3\u4e00\u6279\u7559\u7740,\u89e3\u9501\u540e\u91cd\u53d1
    @Test fun lockCancelsTheNotesRequestAndKeepsTheBatch() = runTest {
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 19)
        e.model.gate = CompletableDeferred()
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.a")
        assertTrue(e.runner.requestActive)
        e.locked.value = true; runCurrent()
        assertFalse(e.runner.requestActive)
        assertTrue(e.digestStore.data.notes.isEmpty())
        e.model.gate = null
        e.locked.value = false; runCurrent()
        assertEquals(listOf("\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"), e.digestStore.texts)
    }

    // \u6e05\u9664\u7684\u51e0\u6761\u8def\u90fd\u5e26\u8d70\u6512\u4e0b\u7684\u53e5\u5b50;\u5173\u5f00\u5173\u4e0d\u5e26\u8d70(\u53ea\u5220\u901a\u77e5\u539f\u6587);\u8bf7\u6c42\u5728\u9014\u65f6\u6e05\u7a7a\u7684,\u7ed3\u679c\u56de\u6765\u4e0d\u80fd\u628a\u6e05\u6389\u7684\u5e26\u56de\u6765
    @Test fun notesFollowEveryPurgePath() = runTest {
        fun seeded(): Env = Env(this).also { e ->
            e.digest = true
            e.model.notesReply = { oneNote }
            e.post(pkg = "com.a", count = 20)
            e.post(pkg = "com.b", count = 20)
            assertEquals(listOf("com.a", "com.b"), e.digestStore.data.notes.map { it.packageName })
        }
        fun apps(e: Env) = e.digestStore.data.notes.map { it.packageName }
        seeded().let { e -> e.optOut += "com.a"; e.runner.forgetApps(setOf("com.a")); assertEquals(listOf("com.b"), apps(e)); assertEquals(1, e.runner.digestNotes.value.size) }
        seeded().let { e -> e.runner.clearApp("com.a"); assertEquals(listOf("com.b"), apps(e)) }
        seeded().let { e -> e.runner.clearAll(); assertEquals(emptyList<String>(), apps(e)); assertTrue(e.runner.digestNotes.value.isEmpty()) }
        // \u5173\u6389\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u3001\u5173\u6389\u603b\u5f00\u5173:\u901a\u77e5\u539f\u6587\u5220\u6389,\u5df2\u7ecf\u5199\u4e0b\u7684\u53e5\u5b50\u7559\u7740(\u9875\u9762\u4e0a\u8fd8\u770b\u5f97\u5230\u3001\u5220\u5f97\u6389)
        seeded().let { e ->
            e.digest = false; e.runner.poke()
            assertEquals(listOf("com.a", "com.b"), apps(e)); assertEquals(0, e.digestStore.wipes); assertEquals(null, e.journal.data)
            assertEquals(2, e.runner.digestNotes.value.size)
        }
        seeded().let { e ->
            e.on = false; e.runner.clear()
            assertEquals(listOf("com.a", "com.b"), apps(e)); assertEquals(0, e.digestStore.wipes); assertEquals(null, e.journal.data)
        }
        seeded().let { e ->
            val id = e.digestStore.data.notes.first().id
            e.runner.deleteNote(id)
            assertEquals(listOf("com.b"), apps(e))
        }
        // \u5728\u9014\u65f6\u6e05\u7a7a
        val e = Env(this)
        e.digest = true
        e.post(pkg = "com.a", count = 19)
        e.model.gate = CompletableDeferred()
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.a")
        assertTrue(e.runner.requestActive)
        e.runner.clearAll()
        assertFalse(e.runner.requestActive)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.digestStore.data.notes.isEmpty())
        assertEquals(null, e.journal.data)
    }

    // \u9875\u9762\u4e0a\u70b9\u5f00\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3:\u7ed9\u51fa\u5b83\u90a3\u6bb5\u65f6\u95f4\u3001\u90a3\u4e2a App \u8fd8\u5b58\u7740\u7684\u901a\u77e5;\u8fc7\u4e86\u4e24\u5929\u7684\u6ca1\u6709\u4e86;\u5173\u6389\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u4e4b\u540e\u8bf4\u7684\u662f\u300c\u5173\u7740\u300d
    @Test fun aNotesRawNotificationsCanBeLookedUpWhileTheyLast() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.shop", count = 20)
        val note = e.digestStore.data.notes.single()
        val found = e.runner.rawFor(note) as RawNotices.Found
        assertTrue(found.entries.isNotEmpty())
        assertTrue(found.entries.all { it.packageName == "com.shop" && it.atMs in note.fromMs..note.toMs })
        wait(NoticeJournal.KEEP_MS + 1)
        assertEquals(RawNotices.Found(emptyList()), e.runner.rawFor(note))
        e.digest = false
        assertEquals(RawNotices.Off, e.runner.rawFor(note))
        e.digest = true
        e.on = false
        assertEquals(RawNotices.Off, e.runner.rawFor(note))
    }

    // ---- \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7684\u7b2c 2 \u7ea7:\u5f53\u65e5\u5f52\u7eb3 ----

    private val oneLine = """{"lines":[{"ids":["s1"],"text":"\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86,\u4eca\u5929\u5230"}]}"""
    private fun TestScope.nudge(e: Env) { e.busy.value = true; runCurrent(); e.busy.value = false; runCurrent() }

    /** \u4eca\u5929\u6709\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3\u7684\u73af\u5883\u3002 */
    private fun TestScope.withANote(): Env = Env(this).also { e ->
        e.digest = true
        e.model.notesReply = { oneNote }
        e.model.dayReply = { oneLine }
        e.post(pkg = "com.shop", count = 20)
        assertEquals(listOf("learn", "notes"), e.model.kinds)
    }

    // \u4e00\u5929\u8fc7\u5b8c\u4e4b\u540e(\u6709\u4e8b\u53d1\u751f\u65f6\u624d\u770b)\u628a\u90a3\u4e00\u5929\u7684\u53e5\u5b50\u5408\u6210\u4e00\u4efd;\u653e\u8fdb\u8bf7\u6c42\u7684\u53ea\u6709\u53e5\u5b50\u548c App \u7684\u540d\u5b57;\u505a\u8fc7\u4e86\u4e0d\u91cd\u505a
    @Test fun dayDigestIsMadeOnceTheDayIsOver() = runTest {
        val e = withANote()
        nudge(e)
        assertFalse("\u5f53\u5929\u4e0d\u81ea\u52a8\u505a", "day" in e.model.kinds)
        wait(LearnTuning.DAY_MS)
        assertFalse("\u6ca1\u6709\u5b9a\u65f6\u5668", "day" in e.model.kinds)
        nudge(e)
        assertEquals("day", e.model.kinds.last())
        val input = e.model.input(e.model.calls.lastIndex)
        assertTrue(input, "[s1] app: App shop" in input && "\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86" in input)
        assertFalse("\u6ca1\u6709\u901a\u77e5\u539f\u6587", "text 1" in input || "title 1" in input)
        assertTrue(e.model.tools.last().isEmpty())
        val d = e.digestStore.data.days.single()
        assertEquals(20_000L, d.day)
        assertFalse(d.partial)
        assertEquals(listOf("\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86,\u4eca\u5929\u5230"), d.lines.map { it.text })
        assertEquals(listOf("com.shop"), d.lines.single().apps)
        assertEquals(listOf(20_000L), e.runner.digestDays.value.map { it.day })
        val calls = e.model.calls.size
        nudge(e)
        assertEquals(calls, e.model.calls.size)
    }

    // \u6a21\u578b\u548c\u53e5\u5b50\u4e00\u8d77\u7ed9\u7684\u4e00\u53e5\u6982\u8ff0\u5b58\u4e0b\u6765\u7ed9\u9875\u9762\u7528;\u4efb\u52a1\u62ff\u4e0d\u5230\u5b83(\u8bfb\u901a\u77e5\u7684\u5de5\u5177\u3001\u5e26\u8fdb\u4efb\u52a1\u7684\u90a3\u4e00\u6bb5\u90fd\u53ea\u4ece\u53e5\u5b50\u91cc\u53d6)
    @Test fun theBriefIsStoredForThePageAndNeverGivenToTasks() = runTest {
        val e = withANote()
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"}],"brief":"\u6982\u8ff0\u53ea\u7ed9\u9875\u9762\u770b"}""" }
        e.runner.digestToday()
        runCurrent()
        assertEquals("\u6982\u8ff0\u53ea\u7ed9\u9875\u9762\u770b", e.digestStore.data.days.single().brief)
        assertEquals("\u6982\u8ff0\u53ea\u7ed9\u9875\u9762\u770b", e.runner.digestDays.value.single().brief)
        val tier = { _: String -> SourceTier.High }
        val given = e.runner.digests(DigestLevel.Day, LearnLevel.Aggressive, tier)!!
        assertEquals(listOf("\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"), given.digests.single().lines.map { it.text })
        assertFalse("\u6982\u8ff0" in e.runner.observed(LearnLevel.Aggressive, tier).orEmpty())
        // \u91cd\u505a\u65f6\u6a21\u578b\u6ca1\u7ed9:\u4e0d\u7559\u7740\u4e0a\u4e00\u4efd\u7684
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"}]}""" }
        e.runner.digestToday()
        runCurrent()
        assertEquals("", e.digestStore.data.days.single().brief)
    }

    private val fiveNotes = """{"notes":[""" + (1..5).joinToString(",") { """{"ids":["e$it"],"text":"\u7b2c $it \u4ef6\u4e8b"}""" } + "]}"

    // \u4eca\u5929\u7684\u53e5\u5b50\u6512\u591f\u4e86,\u4e0d\u7528\u7528\u6237\u53bb\u70b9:\u6709\u4e8b\u53d1\u751f\u65f6\u81ea\u52a8\u505a\u4e00\u4efd\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684;\u6ca1\u6709\u65b0\u53e5\u5b50\u3001\u79bb\u4e0a\u4e00\u4efd\u4e0d\u591f\u4e45\u90fd\u4e0d\u518d\u505a;\u8fc7\u5b8c\u8fd9\u4e00\u5929\u91cd\u505a\u5b8c\u6574\u7684
    @Test fun todaysDigestIsMadeWithoutBeingAskedOnceEnoughNotesHaveGathered() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { fiveNotes }
        e.model.dayReply = { oneLine }
        e.post(pkg = "com.shop", count = 20)
        assertEquals("\u6ca1\u6709\u4eba\u70b9\u8fc7,\u81ea\u5df1\u505a\u4e86", "day", e.model.kinds.last())
        val d = e.digestStore.data.days.single()
        assertTrue(d.partial)
        assertEquals(20_000L, d.day)
        // \u6ca1\u6709\u65b0\u53e5\u5b50:\u518d\u6709\u4e8b\u4e5f\u4e0d\u91cd\u505a(\u54ea\u6015\u79bb\u4e0a\u4e00\u4efd\u5df2\u7ecf\u591f\u4e45)
        nudge(e)
        wait(LearnTuning.TODAY_AUTO_INTERVAL_MS)
        nudge(e)
        assertEquals(e.model.kinds.toString(), 1, e.model.kinds.count { it == "day" })
        // \u8fc7\u5b8c\u8fd9\u4e00\u5929:\u91cd\u505a\u5b8c\u6574\u7684
        wait(LearnTuning.DAY_MS)
        nudge(e)
        assertEquals("day", e.model.kinds.last())
        assertFalse(e.digestStore.data.days.single { it.day == 20_000L }.partial)
    }

    // \u4eca\u5929\u81ea\u52a8\u505a\u7684\u51e0\u6b21\u56de\u590d\u90fd\u8bfb\u4e0d\u61c2:\u4e0d\u518d\u81ea\u52a8\u8bd5;\u4f46\u8fd9\u4e0d\u7b97\u5728\u300c\u8fd9\u4e00\u5929\u5b8c\u6574\u7684\u90a3\u4e00\u4efd\u300d\u5934\u4e0a,\u8fc7\u5b8c\u8fd9\u4e00\u5929\u7167\u6837\u505a
    @Test fun unreadableAutomaticDigestsDoNotUseUpTheFullDigestsTries() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { fiveNotes }
        e.model.dayReply = { "I cannot do that." }
        e.post(pkg = "com.shop", count = 20)
        repeat(8) {
            nudge(e)
            wait(LearnTuning.FAILURE_HOLD_MS.last())
        }
        assertEquals(LearnTuning.DAY_TRIES_MAX, e.model.kinds.count { it == "day" })
        assertTrue(e.digestStore.data.days.isEmpty())
        e.model.dayReply = { oneLine }
        wait(LearnTuning.DAY_MS)
        nudge(e)
        val d = e.digestStore.data.days.single()
        assertEquals(20_000L, d.day)
        assertFalse("\u5b8c\u6574\u7684\u90a3\u4e00\u4efd\u7167\u6837\u505a\u4e86", d.partial)
    }

    // \u7528\u6237\u5220\u6389\u4e86\u4eca\u5929\u7684\u90a3\u4e00\u4efd:\u4e0d\u81ea\u52a8\u505a\u56de\u6765(\u54ea\u6015\u53c8\u6765\u4e86\u65b0\u53e5\u5b50)
    @Test fun aDeletedTodayIsNotMadeAgainByItself() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { fiveNotes }
        e.model.dayReply = { oneLine }
        e.post(pkg = "com.shop", count = 20)
        assertTrue(e.digestStore.data.days.single().partial)
        e.runner.deleteDay(20_000L)
        runCurrent()
        val days = e.model.kinds.count { it == "day" }
        wait(LearnTuning.TODAY_AUTO_INTERVAL_MS)
        e.post(pkg = "com.shop", count = 20)
        nudge(e)
        assertEquals(days, e.model.kinds.count { it == "day" })
    }

    // \u5efa\u6a21\u578b\u65f6\u8bf4\u6e05\u8981\u53d1\u54ea\u4e00\u79cd\u8bf7\u6c42:\u56de\u590d\u957f\u7684(\u5206\u6bb5\u3001\u5f53\u65e5\u3001\u5468\u3001\u6708\u5f52\u7eb3)\u4e0d\u80fd\u548c\u5224\u5b9a\u5171\u7528\u4e00\u4e2a\u77ed\u4e0a\u9650
    @Test fun everyRequestSaysWhichKindItIsWhenTheModelIsBuilt() = runTest {
        val e = withANote()
        assertEquals(listOf(ProactiveCall.Learn, ProactiveCall.Notes), e.asked)
        e.model.weekReply = { weekLine }
        e.model.monthReply = { monthLine }
        e.runner.digestMonth()
        runCurrent()
        assertEquals(listOf("day", "week", "month"), e.model.kinds.takeLast(3))
        assertEquals(listOf(ProactiveCall.Day, ProactiveCall.Span, ProactiveCall.Span), e.asked.takeLast(3))
    }

    // \u7528\u6237\u70b9\u300c\u5f52\u7eb3\u4eca\u5929\u5230\u73b0\u5728\u7684\u300d:\u9a6c\u4e0a\u505a\u4e00\u4efd\u6807\u7740\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684;\u8fd9\u4e00\u5929\u8fc7\u5b8c\u540e\u91cd\u505a\u5b8c\u6574\u7684
    @Test fun todayOnDemandIsPartialAndIsRedoneAfterTheDay() = runTest {
        val e = withANote()
        e.runner.digestToday()
        runCurrent()
        assertEquals("day", e.model.kinds.last())
        assertTrue(e.digestStore.data.days.single().partial)
        // \u518d\u70b9\u4e00\u6b21\u624d\u518d\u505a;\u4eca\u5929\u6ca1\u6709\u53e5\u5b50\u65f6\u70b9\u4e86\u4e0d\u53d1\u8bf7\u6c42
        val calls = e.model.calls.size
        nudge(e)
        assertEquals(calls, e.model.calls.size)
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u5b8c\u6574\u7684\u4e00\u4efd"}]}""" }
        wait(LearnTuning.DAY_MS)
        nudge(e)
        val d = e.digestStore.data.days.single()
        assertFalse(d.partial)
        assertEquals(listOf("\u5b8c\u6574\u7684\u4e00\u4efd"), d.lines.map { it.text })
        val empty = Env(this)
        empty.digest = true
        empty.runner.digestToday()
        runCurrent()
        assertTrue(empty.model.calls.isEmpty())
    }

    // \u90a3\u4e00\u5929\u8fd8\u6709\u6ca1\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3\u7684\u901a\u77e5:\u5148\u505a\u5206\u6bb5\u5f52\u7eb3,\u518d\u505a\u5f53\u65e5\u5f52\u7eb3
    @Test fun dayDigestWaitsForTheDaysNotes() = runTest {
        val e = withANote()
        e.post(pkg = "com.mail", count = 3)
        wait(LearnTuning.DAY_MS)
        nudge(e)
        val after = e.model.kinds.drop(2)
        assertEquals("day", after.last())
        assertTrue(after.toString(), after.indexOf("notes") in 0 until after.lastIndex)
        assertTrue("[s2]" in e.model.input(e.model.calls.lastIndex))
    }

    // \u56de\u590d\u603b\u8bfb\u4e0d\u61c2:\u540c\u4e00\u5929\u5728\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u6700\u591a\u8bd5 3 \u6b21;\u6ca1\u8fde\u4e0a\u6a21\u578b\u7684\u4e0d\u7b97\u6b21\u6570
    @Test fun unreadableDayDigestIsTriedAFewTimesOnly() = runTest {
        val e = withANote()
        e.model.dayReply = { "I cannot do that." }
        wait(LearnTuning.DAY_MS)
        repeat(8) {
            nudge(e)
            wait(LearnTuning.FAILURE_HOLD_MS.last())
        }
        assertEquals(LearnTuning.DAY_TRIES_MAX, e.model.kinds.count { it == "day" })
        assertTrue(e.digestStore.data.days.isEmpty())
    }

    // \u6e05\u9664\u8def\u5f84:\u6e05\u6389\u8fd9\u4e2a App \u7684\u3001\u6e05\u7a7a\u5168\u90e8\u90fd\u5e26\u8d70\u5f53\u65e5\u5f52\u7eb3;\u5173\u6389\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u4e0d\u5e26\u8d70;\u8bf7\u6c42\u5728\u9014\u65f6\u6e05\u7a7a\u7684\u4e0d\u4f1a\u5199\u56de\u6765;\u53ef\u4ee5\u5355\u5220\u4e00\u5929
    @Test fun dayDigestFollowsThePurgePaths() = runTest {
        fun TestScope.made(): Env = withANote().also { e ->
            wait(LearnTuning.DAY_MS)
            nudge(e)
            assertEquals(1, e.digestStore.data.days.single().lines.size)
        }
        made().let { e -> e.runner.clearApp("com.shop"); assertTrue(e.digestStore.data.days.single().lines.isEmpty()) }
        made().let { e -> e.digest = false; e.runner.poke(); assertEquals(1, e.digestStore.data.days.single().lines.size); assertEquals(1, e.runner.digestDays.value.size) }
        made().let { e -> e.runner.clearAll(); assertTrue(e.digestStore.data.days.isEmpty()) }
        // (\u540c\u4e00\u4e2a\u6d4b\u8bd5\u91cc\u51e0\u4e2a\u73af\u5883\u5171\u7528\u4e00\u4e2a\u865a\u62df\u65f6\u949f,\u8fd9\u4e00\u4efd\u7684\u90a3\u4e00\u5929\u4e0d\u662f\u7b2c\u4e00\u5929)
        made().let { e ->
            e.runner.deleteDay(e.digestStore.data.days.single().day)
            // \u7559\u4e0b\u7684\u53ea\u662f\u300c\u5220\u6389\u4e86\u300d\u7684\u8bb0\u53f7:\u6ca1\u6709\u53e5\u5b50,\u8bfb\u7684\u4eba\u770b\u4e0d\u5230
            assertTrue(e.runner.digestDays.value.isEmpty())
            assertTrue(e.digestStore.data.days.single().let { it.removed && it.lines.isEmpty() })
        }
        val e = withANote()
        e.model.gate = CompletableDeferred()
        e.runner.digestToday()
        runCurrent()
        assertTrue(e.runner.requestActive)
        e.runner.clearAll()
        assertFalse(e.runner.requestActive)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.digestStore.data.days.isEmpty() && e.digestStore.data.notes.isEmpty())
    }

    // \u6628\u5929\u7684\u5f52\u7eb3\u5df2\u7ecf\u505a\u4e86,\u6628\u665a\u7684\u901a\u77e5\u4e4b\u540e\u624d\u8865\u6536\u8fdb\u6765:\u5199\u6210\u53e5\u5b50\u4e4b\u540e,\u6628\u5929\u91cd\u505a\u4e00\u4efd,\u53ea\u91cd\u505a\u4e00\u6b21
    @Test fun aDayIsRedoneOnceWhenLateNotesArrive() = runTest {
        val e = withANote()
        wait(LearnTuning.DAY_MS)
        nudge(e)
        assertEquals(1, e.model.kinds.count { it == "day" })
        e.model.dayReply = { """{"lines":[{"ids":["s1","s2"],"text":"\u8fde\u540c\u540e\u6765\u8865\u6536\u5230\u7684"}]}""" }
        // \u8fc7\u4e86\u4e00\u4f1a\u513f\u624d\u8865\u6536\u8fdb\u6765:\u53d1\u51fa\u65f6\u95f4\u662f\u6628\u5929
        wait(60_000)
        repeat(20) { i -> e.runner.capture(NoticeRecord("late$i", "com.mail", e.now() - LearnTuning.DAY_MS + i, "title", "late $i")) }
        runCurrent()
        nudge(e)
        assertEquals(2, e.model.kinds.count { it == "day" })
        assertEquals(listOf("\u8fde\u540c\u540e\u6765\u8865\u6536\u5230\u7684"), e.digestStore.data.days.single { it.day == 20_000L }.lines.map { it.text })
        val calls = e.model.calls.size
        nudge(e)
        assertEquals(calls, e.model.calls.size)
    }

    // \u5f53\u65e5\u5f52\u7eb3\u5728\u9014\u65f6,\u5176\u4e2d\u4e00\u4e2a App \u4e0d\u518d\u5f52\u7eb3:\u8bf7\u6c42\u53d6\u6d88,\u90a3\u4e2a App \u7684\u53e5\u5b50\u4e0d\u4f1a\u51fa\u73b0\u5728\u4efb\u4f55\u4e00\u53e5\u91cc;\u4e4b\u540e\u6309\u5269\u4e0b\u7684\u91cd\u505a
    @Test fun purgingAnAppCancelsTheDayRequestInFlight() = runTest {
        val e = withANote()
        e.post(pkg = "com.mail", count = 20)
        assertEquals(listOf("com.shop", "com.mail"), e.digestStore.data.notes.map { it.packageName })
        e.model.dayReply = { """{"lines":[{"ids":["s1","s2"],"text":"\u4e24\u4e2a App \u5408\u5728\u4e00\u8d77\u7684\u4e00\u53e5"}]}""" }
        e.model.gate = CompletableDeferred()
        e.runner.digestToday()
        runCurrent()
        assertTrue(e.runner.requestActive)
        e.optOut += "com.mail"
        e.runner.forgetApps(setOf("com.mail"))
        assertFalse(e.runner.requestActive)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.digestStore.data.days.isEmpty())
        // \u518d\u8981\u4e00\u6b21:\u53ea\u5269\u4e00\u4e2a App \u7684\u53e5\u5b50,\u5408\u5e76\u53e5\u91cc\u5f15\u7528\u7684\u7b2c\u4e8c\u53e5\u5df2\u7ecf\u4e0d\u5b58\u5728,\u6574\u53e5\u4e0d\u8981
        e.model.gate = null
        e.runner.digestToday()
        runCurrent()
        val last = e.model.input(e.model.calls.lastIndex)
        assertTrue("[s1]" in last && "[s2]" !in last)
        assertTrue(e.digestStore.data.days.single().lines.isEmpty())
    }

    // ---- \u5e26\u8fdb\u4efb\u52a1\u7684\u90a3\u4e00\u6bb5:\u6309\u6fc0\u8fdb\u7a0b\u5ea6\u548c\u6765\u6e90\u6863\u4f4d\u6311 ----

    private fun ObservedTopic.on(vararg apps: Pair<String, List<Long>>) = copy(evidence = apps.toMap())

    // \u65e9\u8be5\u6de1\u5fd8\u7684\u8bdd\u9898\u3001\u8054\u7cfb\u4eba(\u5f88\u4e45\u6ca1\u6709\u65b0\u5f52\u7eb3\u3001\u4e5f\u6ca1\u5f00\u8fc7\u5185\u5bb9\u9875,\u8fd8\u6ca1\u88ab\u6574\u7406\u6389)\u4e0d\u5e26\u8fdb\u4efb\u52a1;\u7528\u6237\u81ea\u5df1\u5b9a\u8fc7\u5173\u7cfb\u7684\u8054\u7cfb\u4eba\u7167\u5e26
    @Test fun observedLeavesOutWhatShouldAlreadyBeForgotten() = runTest {
        val e = Env(this)
        val long = start - 70L * LearnTuning.DAY_MS
        val oldDays = listOf(19_928L, 19_929L, 19_930L)
        e.store.data = TopicPoolData(topics = listOf(
            ObservedTopic("old", TopicKind.Interest, "\u5f88\u4e45\u4ee5\u524d\u7684\u8bdd\u9898", long, long).on("com.high" to oldDays),
            ObservedTopic("new", TopicKind.Interest, "\u6700\u8fd1\u7684\u8bdd\u9898", 1L, start).on("com.high" to listOf(20_000L, 19_999L)),
        ))
        e.contacts.data = ContactPoolData(contacts = listOf(
            ObservedContact("c1", "com.high", "\u5f88\u4e45\u6ca1\u8054\u7cfb\u7684\u4eba", long, long, days = oldDays),
            ObservedContact("c2", "com.high", "\u7528\u6237\u5b9a\u8fc7\u7684\u4eba", long, long, days = oldDays, userRelation = ContactRelation.Friend),
            ObservedContact("c3", "com.high", "\u6700\u8fd1\u7684\u4eba", 1L, start, days = listOf(19_998L, 19_999L, 20_000L)),
        ))
        assertTrue(e.store.data.topics.first().retention(e.now()) < LearnTuning.FORGET_BELOW)
        assertTrue(e.contacts.data.contacts.first().retention(e.now()) < LearnTuning.FORGET_BELOW)
        val text = e.runner.observed(LearnLevel.Balanced) { SourceTier.High }!!
        for (yes in listOf("\u6700\u8fd1\u7684\u8bdd\u9898", "\u6700\u8fd1\u7684\u4eba", "\u7528\u6237\u5b9a\u8fc7\u7684\u4eba")) assertTrue(yes, yes in text)
        for (no in listOf("\u5f88\u4e45\u4ee5\u524d\u7684\u8bdd\u9898", "\u5f88\u4e45\u6ca1\u8054\u7cfb\u7684\u4eba")) assertFalse(no, no in text)
        // \u53ea\u662f\u4e0d\u5e26:\u6c60\u91cc\u7684\u6ca1\u52a8,\u4e5f\u6ca1\u6709\u4e3a\u6b64\u5b58\u76d8(\u6574\u7406\u7167\u65e7\u5728\u6536\u4e0b\u65b0\u5f52\u7eb3\u3001\u6253\u5f00\u5185\u5bb9\u9875\u65f6\u505a)
        assertEquals(2, e.store.data.topics.size)
        assertEquals(0, e.store.saves)
        // \u53ea\u5269\u8be5\u6de1\u5fd8\u7684:\u6574\u6bb5\u6ca1\u6709
        e.store.data = TopicPoolData(topics = e.store.data.topics.take(1))
        e.contacts.data = ContactPoolData(contacts = e.contacts.data.contacts.take(1))
        val alone = Env(this).also { it.store.data = e.store.data; it.contacts.data = e.contacts.data }
        assertEquals(null, alone.runner.observed(LearnLevel.Balanced) { SourceTier.High })
    }

    @Test fun observedFollowsTheLevelAndTheSourceTier() = runTest {
        val e = Env(this)
        e.digest = true
        e.store.data = TopicPoolData(topics = listOf(
            ObservedTopic("k1", TopicKind.Interest, "\u5f92\u6b65", 1L, start).on("com.high" to listOf(20_000L, 19_999L)),
            ObservedTopic("k2", TopicKind.Shopping, "\u8dd1\u978b", 1L, start).on("com.mid" to listOf(20_000L, 19_999L)),
            ObservedTopic("k3", TopicKind.Follow, "\u53ea\u6709\u4e00\u5929", 1L, start).on("com.high" to listOf(20_000L)),
            ObservedTopic("k4", TopicKind.Interest, "\u4f53\u68c0", 1L, start, sensitive = true).on("com.high" to listOf(20_000L, 19_999L)),
            ObservedTopic("k5", TopicKind.Service, "\u4e0d\u5f52\u7eb3\u7684", 1L, start).on("com.low" to listOf(20_000L, 19_999L)),
        ))
        e.contacts.data = ContactPoolData(contacts = listOf(
            ObservedContact("c1", "com.high", "\u5f20\u4e09", 1L, start, days = listOf(19_998L, 19_999L, 20_000L), userRelation = ContactRelation.Friend),
            ObservedContact("c2", "com.mid", "\u674e\u56db", 1L, start, days = listOf(19_998L, 19_999L, 20_000L)),
            ObservedContact("c3", "com.high", "\u8fd8\u6ca1\u786e\u7acb", 1L, start, days = listOf(20_000L)),
        ))
        e.digestStore.data = DigestData(days = listOf(
            DayDigest(20_000, start, listOf(DigestLine("\u9ad8\u6863\u7684\u4e00\u53e5", apps = listOf("com.high")), DigestLine("\u4e2d\u6863\u7684\u4e00\u53e5", apps = listOf("com.mid")),
                DigestLine("\u4e24\u6863\u5408\u5728\u4e00\u8d77\u7684", apps = listOf("com.high", "com.mid")))),
            DayDigest(19_999, start, listOf(DigestLine("\u6628\u5929\u9ad8\u6863\u7684", apps = listOf("com.high"))), leftOut = 9),
        ))
        e.optOut += "com.low"
        val tier: (String) -> SourceTier = { when (it) { "com.high" -> SourceTier.High; "com.low" -> SourceTier.Low; else -> SourceTier.Mid } }

        // \u6700\u4fdd\u5b88\u7684\u4e00\u6863:\u4ec0\u4e48\u90fd\u4e0d\u5e26
        assertEquals(null, e.runner.observed(LearnLevel.Conservative, tier))

        // \u5e73\u8861:\u53ea\u6709\u6765\u6e90\u662f\u300c\u9ad8\u300d\u7684;\u8bdd\u9898\u8981\u591f\u5929\u6570;\u654f\u611f\u7684\u5728\u5f00\u5173\u5173\u7740\u65f6\u4e0d\u5e26
        val balanced = e.runner.observed(LearnLevel.Balanced, tier)!!
        for (yes in listOf("\u9ad8\u6863\u7684\u4e00\u53e5", "\u6628\u5929\u9ad8\u6863\u7684", "\u5f92\u6b65", "\u5f20\u4e09 (friend, set by the user)")) assertTrue(yes, yes in balanced)
        // \u6628\u5929\u90a3\u4e00\u4efd\u505a\u7684\u65f6\u5019\u6709 9 \u53e5\u653e\u4e0d\u4e0b:\u6807\u9898\u91cc\u8bf4\u51fa\u6765;\u4eca\u5929\u90a3\u4e00\u4efd\u6ca1\u6709\u6f0f\u7684,\u4e0d\u8bf4
        assertTrue("Yesterday (9 notes did not fit when this was written, so it is not everything):" in balanced)
        assertFalse("Today so far (" in balanced && "did not fit" in balanced.substringBefore("Yesterday"))
        for (no in listOf("\u4e2d\u6863\u7684\u4e00\u53e5", "\u4e24\u6863\u5408\u5728\u4e00\u8d77\u7684", "\u8dd1\u978b", "\u53ea\u6709\u4e00\u5929", "\u4f53\u68c0", "\u4e0d\u5f52\u7eb3\u7684", "\u674e\u56db", "\u8fd8\u6ca1\u786e\u7acb")) assertFalse(no, no in balanced)

        // \u6fc0\u8fdb:\u300c\u4e2d\u300d\u4e5f\u5e26,\u8bdd\u9898\u4e00\u5929\u5c31\u7b97;\u300c\u4f4e\u300d\u7684(\u4e0d\u5f52\u7eb3)\u4ecd\u7136\u4e0d\u5e26
        val aggressive = e.runner.observed(LearnLevel.Aggressive, tier)!!
        for (yes in listOf("\u4e2d\u6863\u7684\u4e00\u53e5", "\u4e24\u6863\u5408\u5728\u4e00\u8d77\u7684", "\u8dd1\u978b", "\u53ea\u6709\u4e00\u5929", "\u674e\u56db")) assertTrue(yes, yes in aggressive)
        for (no in listOf("\u4f53\u68c0", "\u4e0d\u5f52\u7eb3\u7684", "\u8fd8\u6ca1\u786e\u7acb")) assertFalse(no, no in aggressive)

        // \u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5f00\u7740\u624d\u5e26\u654f\u611f\u7684
        e.sensitive = true
        assertTrue("\u4f53\u68c0" in e.runner.observed(LearnLevel.Balanced, tier)!!)

        // \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740:\u4e0d\u5e26\u5f52\u7eb3\u7684\u53e5\u5b50,\u8bdd\u9898\u548c\u8054\u7cfb\u4eba\u7167\u5e26;\u5f52\u7eb3\u5173\u7740:\u4ec0\u4e48\u90fd\u4e0d\u5e26
        e.digest = false
        val noDigest = e.runner.observed(LearnLevel.Balanced, tier)!!
        assertFalse("\u9ad8\u6863\u7684\u4e00\u53e5" in noDigest)
        assertTrue("\u5f92\u6b65" in noDigest)
        e.on = false
        assertEquals(null, e.runner.observed(LearnLevel.Aggressive, tier))
    }

    // \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bfb\u4e0d\u51fa\u6765:\u539f\u6587\u3001\u53e5\u5b50\u3001\u8bdd\u9898\u90fd\u8fd8\u5728,\u4f46\u4e0d\u6536\u65b0\u7684\u3001\u4e0d\u53d1\u3001\u4e0d\u5f80\u4efb\u52a1\u91cc\u5e26;\u8bfb\u5f97\u51fa\u6765\u4e86\u7167\u65e7
    @Test fun suspendedKeepsEverythingButCollectsSendsAndCarriesNothing() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.store.data = TopicPoolData(topics = listOf(
            ObservedTopic("k1", TopicKind.Interest, "\u5f92\u6b65", 1L, start).on("com.high" to listOf(20_000L, 19_999L)),
        ))
        e.digestStore.data = DigestData(days = listOf(
            DayDigest(19_999, start, listOf(DigestLine("\u6628\u5929\u7684\u4e00\u53e5", apps = listOf("com.high")))),
        ))
        e.post(pkg = "com.high", count = 20)
        val tier: (String) -> SourceTier = { SourceTier.High }
        val from = start
        val to = start + LearnTuning.DAY_MS
        assertTrue("\u6628\u5929\u7684\u4e00\u53e5" in e.runner.observed(LearnLevel.Aggressive, tier)!!)
        assertEquals(20, e.runner.notices(from, to, LearnLevel.Aggressive, tier)!!.entries.size)
        assertTrue(e.runner.digests(DigestLevel.Day, LearnLevel.Aggressive, tier)!!.digests.isNotEmpty())
        val journal = e.journal.texts
        val notes = e.digestStore.texts
        val calls = e.model.calls.size

        e.suspended = true
        e.runner.poke()
        runCurrent()
        assertEquals(LearnStatus.Suspended, e.runner.state.value.status)
        assertEquals(null, e.runner.observed(LearnLevel.Aggressive, tier))
        assertEquals(null, e.runner.notices(from, to, LearnLevel.Aggressive, tier))
        assertEquals(null, e.runner.digests(DigestLevel.Day, LearnLevel.Aggressive, tier))
        // \u8fd9\u671f\u95f4\u6765\u7684\u4e0d\u6536(\u539f\u6587\u4e5f\u4e0d\u8bb0),\u624b\u52a8\u8981\u4e00\u4efd\u5f52\u7eb3\u4e5f\u4e0d\u53d1
        e.post(pkg = "com.high", count = 20)
        e.runner.digestToday()
        wait(LearnTuning.DAY_MS / 2)
        assertEquals(calls, e.model.calls.size)
        assertEquals(journal, e.journal.texts)
        assertEquals(notes, e.digestStore.texts)
        assertEquals(0, e.journal.wipes)
        assertEquals(0, e.digestStore.wipes)
        assertEquals(0, e.store.wipes)
        assertEquals(1, e.store.data.topics.size)

        e.suspended = false
        e.runner.poke()
        runCurrent()
        // \u63a5\u7740\u505a\u7684\u53ea\u6709\u672c\u6765\u5c31\u6392\u7740\u7684(\u6ca1\u51d1\u591f\u4e00\u6279\u3001\u8fd9\u65f6\u5230\u671f\u4e86\u7684\u90a3\u51e0\u6761\u53bb\u5f52\u7eb3\u8bdd\u9898);
        // \u505c\u7740\u7684\u65f6\u5019\u70b9\u7684\u300c\u5f52\u7eb3\u4eca\u5929\u5230\u73b0\u5728\u7684\u300d\u4e0d\u4f5c\u6570,\u8bfb\u5f97\u51fa\u6765\u4e86\u4e5f\u4e0d\u8865\u53d1
        assertEquals(listOf("learn"), e.model.kinds.drop(calls))
        assertTrue("\u6628\u5929\u7684\u4e00\u53e5" in e.runner.observed(LearnLevel.Aggressive, tier)!!)
        assertEquals(journal.size, e.runner.notices(from - LearnTuning.DAY_MS, to + LearnTuning.DAY_MS, LearnLevel.Aggressive, tier)!!.entries.size)
    }

    // \u4efb\u52a1\u8bfb\u901a\u77e5:\u53ea\u7ed9\u6863\u4f4d\u591f\u683c\u7684 App \u7684\u539f\u6587\u548c\u53e5\u5b50;\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740\u3001\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u65f6\u6ca1\u6709
    @Test fun noticesForTasksFollowTheLevelAndTier() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.high", count = 20)
        e.post(pkg = "com.mid", count = 20)
        val tier: (String) -> SourceTier = { if (it == "com.high") SourceTier.High else SourceTier.Mid }
        val from = start
        val to = start + LearnTuning.DAY_MS
        assertEquals(null, e.runner.notices(from, to, LearnLevel.Conservative, tier))
        val balanced = e.runner.notices(from, to, LearnLevel.Balanced, tier)!!
        assertEquals(setOf("com.high"), balanced.entries.map { it.packageName }.toSet())
        assertEquals(20, balanced.entries.size)
        assertEquals(listOf("com.high"), balanced.notes.map { it.packageName })
        // \u53e6\u4e00\u4e2a App \u4e5f\u6709\u901a\u77e5,\u53ea\u662f\u6863\u4f4d\u4e0d\u591f:\u7ed9\u4e2a\u6570,\u597d\u8ba9\u8bfb\u7684\u4eba\u8bf4\u300c\u8fd8\u6709\u4e00\u4e2a App \u7684\u6ca1\u770b\u300d
        assertEquals(1, balanced.withheldApps)
        val aggressive = e.runner.notices(from, to, LearnLevel.Aggressive, tier)!!
        assertEquals(40, aggressive.entries.size)
        assertEquals(2, aggressive.notes.size)
        assertEquals(0, aggressive.withheldApps)
        assertFalse(aggressive.notesUnavailable)
        // \u65f6\u95f4\u8303\u56f4\u4e4b\u5916\u7684\u4e0d\u7ed9
        assertTrue(e.runner.notices(to, to + LearnTuning.DAY_MS, LearnLevel.Aggressive, tier)!!.entries.isEmpty())
        // \u5f52\u7eb3\u90a3\u4efd\u8fd9\u4f1a\u513f\u8bfb\u4e0d\u51fa\u6765(\u6362\u4e00\u4e2a\u8fdb\u7a0b):\u539f\u6587\u7167\u7ed9,\u53e5\u5b50\u662f\u7a7a\u7684,\u5e76\u4e14\u8bf4\u5f97\u51fa\u300c\u8bfb\u4e0d\u51fa\u6765\u300d
        e.digestStore.failLoad = true
        val unreadable = restarted(e).notices(from, to, LearnLevel.Aggressive, tier)!!
        assertEquals(40, unreadable.entries.size)
        assertTrue(unreadable.notes.isEmpty())
        assertTrue(unreadable.notesUnavailable)
        e.digestStore.failLoad = false
        e.digest = false
        assertEquals(null, e.runner.notices(from, to, LearnLevel.Aggressive, tier))
    }

    // ---- \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7684\u7b2c 3 \u7ea7(\u5468)\u3001\u7b2c 4 \u7ea7(\u6708) ----
    // \u6d4b\u8bd5\u7684\u7b2c\u4e00\u5929(\u7eaa\u5143\u65e5 20000)\u662f 2024-10-04 \u5468\u4e94:\u8fd9\u4e00\u5468\u4ece 9-30(19996)\u5230 10-06,\u7b97\u5341\u6708\u7684;\u4e0b\u5468\u4e00\u662f 20003;11-01 \u662f 20028

    private val weekLine = """{"lines":[{"ids":["d1"],"text":"10 \u6708 4 \u65e5\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"}],"brief":"\u8fd9\u4e00\u5468:\u4e70\u7684\u4e1c\u897f\u53d1\u8d27"}"""
    private val monthLine = """{"lines":[{"ids":["d1"],"text":"\u5341\u6708\u521d\u4e70\u7684\u4e1c\u897f\u5230\u4e86"}],"brief":"\u8fd9\u4e2a\u6708:\u4e1c\u897f\u5230\u4e86"}"""

    /** \u5468\u4e94\u6709\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3\u3001\u5468\u516d\u505a\u4e86\u5468\u4e94\u7684\u5f53\u65e5\u5f52\u7eb3\u7684\u73af\u5883\u3002 */
    private fun TestScope.withADay(): Env = withANote().also { e ->
        e.model.weekReply = { weekLine }
        e.model.monthReply = { monthLine }
        wait(LearnTuning.DAY_MS)
        nudge(e)
        assertEquals("day", e.model.kinds.last())
    }

    // \u4e00\u5468\u8fc7\u5b8c\u4e4b\u540e(\u6709\u4e8b\u53d1\u751f\u65f6\u624d\u770b)\u628a\u8fd9\u4e00\u5468\u5404\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u5408\u6210\u4e00\u4efd:\u653e\u8fdb\u8bf7\u6c42\u7684\u53ea\u6709\u5f53\u65e5\u5f52\u7eb3\u7684\u53e5\u5b50,\u6bcf\u53e5\u5199\u7740\u662f\u54ea\u4e00\u5929\u7684;\u505a\u8fc7\u4e86\u4e0d\u91cd\u505a
    @Test fun weekDigestIsMadeOnceTheWeekIsOver() = runTest {
        val e = withADay()
        wait(LearnTuning.DAY_MS)
        nudge(e)
        assertFalse("\u5468\u65e5:\u8fd9\u4e00\u5468\u8fd8\u6ca1\u8fc7\u5b8c", "week" in e.model.kinds)
        wait(LearnTuning.DAY_MS)
        assertFalse("\u6ca1\u6709\u5b9a\u65f6\u5668", "week" in e.model.kinds)
        nudge(e)
        assertEquals("week", e.model.kinds.last())
        val input = e.model.input(e.model.calls.lastIndex)
        assertTrue(input, "Week: 2024-09-30 (Mon) to 2024-10-06 (Sun)" in input)
        assertTrue(input, "[d1] date: 2024-10-04 (Fri), apps: App shop" in input && "\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86,\u4eca\u5929\u5230" in input)
        assertFalse("\u6ca1\u6709\u901a\u77e5\u539f\u6587", "text 1" in input || "title 1" in input)
        assertTrue(e.model.tools.last().isEmpty())
        val w = e.digestStore.data.weeks.single()
        assertEquals(19_996L, w.start)
        assertFalse(w.partial)
        // \u6a21\u578b\u4e00\u8d77\u7ed9\u7684\u4e00\u53e5\u6982\u8ff0\u4e5f\u5b58\u4e0b\u4e86
        assertEquals("\u8fd9\u4e00\u5468:\u4e70\u7684\u4e1c\u897f\u53d1\u8d27", w.brief)
        val line = w.lines.single()
        assertEquals("10 \u6708 4 \u65e5\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86", line.text)
        assertEquals(listOf(20_000L), line.days)
        assertEquals(listOf("com.shop"), line.apps)
        assertEquals(e.digestStore.data.notes.map { it.id }, line.notes)
        assertEquals(listOf(19_996L), e.runner.digestWeeks.value.map { it.start })
        val calls = e.model.calls.size
        nudge(e)
        assertEquals(calls, e.model.calls.size)
        assertTrue(e.digestStore.data.months.isEmpty())
    }

    // \u4e00\u4e2a\u6708\u8fc7\u5b8c\u4e4b\u540e\u628a\u7ed3\u675f\u5728\u8fd9\u4e2a\u6708\u7684\u5404\u5468\u7684\u5468\u5f52\u7eb3\u5408\u6210\u4e00\u4efd;\u8f93\u5165\u53ea\u6709\u5468\u5f52\u7eb3\u7684\u53e5\u5b50
    @Test fun monthDigestIsMadeOnceTheMonthIsOver() = runTest {
        val e = withADay()
        wait(2 * LearnTuning.DAY_MS)
        nudge(e)
        assertEquals("week", e.model.kinds.last())
        wait(20 * LearnTuning.DAY_MS)
        nudge(e)
        assertFalse("\u5341\u6708\u8fd8\u6ca1\u8fc7\u5b8c", "month" in e.model.kinds)
        wait(5 * LearnTuning.DAY_MS)
        nudge(e)
        assertEquals("month", e.model.kinds.last())
        val input = e.model.input(e.model.calls.lastIndex)
        assertTrue(input, "Month: 2024-10" in input)
        assertTrue(input, "[d1] week: 2024-09-30 (Mon) to 2024-10-06 (Sun), apps: App shop" in input && "10 \u6708 4 \u65e5\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86" in input)
        assertFalse("\u6ca1\u6709\u5f53\u65e5\u5f52\u7eb3\u7684\u53e5\u5b50", "\u4eca\u5929\u5230" in input)
        val m = e.digestStore.data.months.single()
        assertEquals("\u8fd9\u4e2a\u6708:\u4e1c\u897f\u5230\u4e86", m.brief)
        assertEquals(19_997L, m.start)
        assertFalse(m.partial)
        assertEquals(listOf(19_996L), m.lines.single().weeks)
        assertEquals(listOf(20_000L), m.lines.single().days)
        assertEquals(listOf(19_997L), e.runner.digestMonths.value.map { it.start })
        val calls = e.model.calls.size
        nudge(e)
        assertEquals(calls, e.model.calls.size)
    }

    // \u7528\u6237\u70b9\u300c\u5f52\u7eb3\u672c\u5468\u5230\u73b0\u5728\u7684\u300d:\u4eca\u5929\u6709\u65b0\u53e5\u5b50\u5c31\u5148\u628a\u4eca\u5929\u5230\u73b0\u5728\u7684\u505a\u4e86,\u518d\u505a\u8fd9\u4e00\u5468\u7684;\u4e24\u4efd\u90fd\u6807\u7740\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d,\u8fc7\u5b8c\u4e4b\u540e\u5404\u81ea\u91cd\u505a\u5b8c\u6574\u7684
    @Test fun weekOnDemandDoesTodayFirstAndIsRedoneAfterTheWeek() = runTest {
        val e = withANote()
        e.model.weekReply = { weekLine }
        e.runner.digestWeek()
        runCurrent()
        assertEquals(listOf("day", "week"), e.model.kinds.takeLast(2))
        assertTrue(e.digestStore.data.days.single().partial)
        assertTrue(e.digestStore.data.weeks.single().partial)
        // \u518d\u70b9\u4e00\u6b21:\u4eca\u5929\u6ca1\u6709\u65b0\u53e5\u5b50,\u53ea\u91cd\u505a\u8fd9\u4e00\u5468\u7684
        e.runner.digestWeek()
        runCurrent()
        assertEquals(listOf("day", "week", "week"), e.model.kinds.takeLast(3))
        // \u6ca1\u70b9\u7684\u65f6\u5019\u4e0d\u81ea\u5df1\u505a
        val calls = e.model.calls.size
        nudge(e)
        assertEquals(calls, e.model.calls.size)
        wait(3 * LearnTuning.DAY_MS)
        nudge(e)
        assertEquals(listOf("day", "week"), e.model.kinds.takeLast(2))
        assertFalse(e.digestStore.data.days.single().partial)
        assertFalse(e.digestStore.data.weeks.single().partial)
        // \u8fd9\u4e00\u5468\u4ec0\u4e48\u90fd\u6ca1\u6709\u65f6\u70b9\u4e86\u4e0d\u53d1\u8bf7\u6c42
        val empty = Env(this)
        empty.digest = true
        empty.runner.digestWeek()
        empty.runner.digestMonth()
        runCurrent()
        assertTrue(empty.model.calls.isEmpty())
    }

    // \u7528\u6237\u70b9\u300c\u5f52\u7eb3\u672c\u6708\u5230\u73b0\u5728\u7684\u300d:\u4eca\u5929\u3001\u672c\u5468\u3001\u672c\u6708\u4f9d\u6b21\u505a,\u90fd\u6807\u7740\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d
    @Test fun monthOnDemandDoesTodayAndTheWeekFirst() = runTest {
        val e = withANote()
        e.model.weekReply = { weekLine }
        e.model.monthReply = { monthLine }
        e.runner.digestMonth()
        runCurrent()
        assertEquals(listOf("day", "week", "month"), e.model.kinds.takeLast(3))
        val m = e.digestStore.data.months.single()
        assertTrue(m.partial)
        assertEquals(19_997L, m.start)
        assertEquals("\u5341\u6708\u521d\u4e70\u7684\u4e1c\u897f\u5230\u4e86", m.lines.single().text)
    }

    // \u8fd9\u4e00\u5468\u7684\u5f53\u65e5\u5f52\u7eb3\u90fd\u6ca1\u6709\u503c\u5f97\u8bf4\u7684:\u4e0d\u95ee\u6a21\u578b,\u76f4\u63a5\u8bb0\u6210\u505a\u8fc7\u4e86(\u4e0d\u7136\u4e0a\u9762\u4e00\u7ea7\u4e00\u76f4\u7b49\u5b83);\u6708\u4e5f\u4e00\u6837
    @Test fun aWeekWithNothingToMergeIsRecordedWithoutAModelCall() = runTest {
        val e = withANote()
        e.model.dayReply = { """{"lines":[]}""" }
        wait(LearnTuning.DAY_MS)
        nudge(e)
        assertTrue(e.digestStore.data.days.single().lines.isEmpty())
        wait(2 * LearnTuning.DAY_MS)
        nudge(e)
        assertFalse("week" in e.model.kinds)
        val w = e.digestStore.data.weeks.single()
        assertTrue(w.lines.isEmpty() && !w.partial)
        wait(25 * LearnTuning.DAY_MS)
        nudge(e)
        assertFalse("month" in e.model.kinds)
        assertTrue(e.digestStore.data.months.single().lines.isEmpty())
    }

    // \u8fd9\u4e00\u5468\u91cc\u8fd8\u6709\u901a\u77e5\u6ca1\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3:\u5148\u505a\u5206\u6bb5\u5f52\u7eb3\u3001\u518d\u505a\u90a3\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3,\u6700\u540e\u624d\u505a\u8fd9\u4e00\u5468\u7684
    @Test fun weekDigestWaitsForTheWeeksNotesAndDays() = runTest {
        val e = withADay()
        // \u5468\u516d\u6765\u4e86\u51e0\u6761,\u8fd8\u6ca1\u6512\u591f\u4e00\u6279
        e.post(pkg = "com.mail", count = 3)
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u5468\u516d\u7684\u90ae\u4ef6"}]}""" }
        e.model.weekReply = { """{"lines":[{"ids":["d1","d2"],"text":"\u4e24\u5929\u7684\u4e8b"}]}""" }
        wait(2 * LearnTuning.DAY_MS)
        nudge(e)
        assertEquals(listOf("notes", "day", "week"), e.model.kinds.takeLast(3))
        val input = e.model.input(e.model.calls.lastIndex)
        assertTrue(input, "[d1] date: 2024-10-04 (Fri)" in input && "[d2] date: 2024-10-05 (Sat)" in input)
        assertEquals(listOf(20_000L, 20_001L), e.digestStore.data.weeks.single().lines.single().days)
    }

    // \u5468\u4e00\u4e00\u65e9\u5148\u505a\u4e86\u4e0a\u5468\u7684\u5468\u5f52\u7eb3,\u5468\u65e5\u591c\u91cc\u7684\u901a\u77e5\u4e4b\u540e\u624d\u8865\u6536\u8fdb\u6765:\u5468\u65e5\u7684\u5f53\u65e5\u5f52\u7eb3\u505a\u51fa\u6765\u4e4b\u540e,\u4e0a\u5468\u8ddf\u7740\u91cd\u505a\u4e00\u6b21
    @Test fun aWeekIsRedoneOnceWhenOneOfItsDaysIsDoneLater() = runTest {
        val e = withADay()
        wait(2 * LearnTuning.DAY_MS)
        nudge(e)
        assertEquals(1, e.model.kinds.count { it == "week" })
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u5468\u65e5\u591c\u91cc\u8865\u6536\u5230\u7684"}]}""" }
        e.model.weekReply = { """{"lines":[{"ids":["d1","d2"],"text":"\u91cd\u505a\u7684\u4e00\u5468"}]}""" }
        wait(60_000)
        // \u53d1\u51fa\u65f6\u95f4\u662f\u5468\u65e5
        repeat(20) { i -> e.runner.capture(NoticeRecord("late$i", "com.mail", e.now() - LearnTuning.DAY_MS + i, "title", "late $i")) }
        runCurrent()
        nudge(e)
        assertEquals(listOf("notes", "day", "week"), e.model.kinds.filter { it != "learn" }.takeLast(3))
        val w = e.digestStore.data.weeks.single()
        assertEquals(listOf("\u91cd\u505a\u7684\u4e00\u5468"), w.lines.map { it.text })
        assertEquals(listOf(20_000L, 20_002L), w.lines.single().days)
        val calls = e.model.calls.size
        nudge(e)
        assertEquals(calls, e.model.calls.size)
    }

    // \u56de\u590d\u603b\u8bfb\u4e0d\u61c2:\u540c\u4e00\u5468\u5728\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u6700\u591a\u8bd5 3 \u6b21,\u4e4b\u540e\u4e0d\u518d\u8bd5
    @Test fun unreadableWeekDigestIsTriedAFewTimesOnly() = runTest {
        val e = withADay()
        e.model.weekReply = { "I cannot do that." }
        wait(2 * LearnTuning.DAY_MS)
        repeat(8) {
            nudge(e)
            wait(LearnTuning.FAILURE_HOLD_MS.last())
        }
        assertEquals(LearnTuning.SPAN_TRIES_MAX, e.model.kinds.count { it == "week" })
        assertTrue(e.digestStore.data.weeks.isEmpty())
    }

    // \u6e05\u9664\u8def\u5f84:\u6e05\u6389\u8fd9\u4e2a App \u7684\u3001\u5173\u6389\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u3001\u6e05\u7a7a\u5168\u90e8\u90fd\u5e26\u8d70\u5468\u3001\u6708\u5f52\u7eb3;\u53ef\u4ee5\u5355\u5220\u4e00\u5468\u3001\u4e00\u4e2a\u6708;\u5220\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3,\u5404\u7ea7\u91cc\u4f9d\u636e\u5b83\u7684\u53e5\u5b50\u90fd\u6ca1\u4e86
    @Test fun spanDigestsFollowThePurgeAndDeletePaths() = runTest {
        fun TestScope.made(): Env = withANote().also { e ->
            e.model.weekReply = { weekLine }
            e.model.monthReply = { monthLine }
            e.runner.digestMonth()
            runCurrent()
            assertEquals(1, e.digestStore.data.weeks.single().lines.size)
            assertEquals(1, e.digestStore.data.months.single().lines.size)
        }
        made().let { e ->
            e.runner.clearApp("com.shop")
            assertTrue(e.digestStore.data.weeks.single().lines.isEmpty() && e.digestStore.data.months.single().lines.isEmpty())
        }
        // \u5173\u6389\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d:\u5468\u3001\u6708\u5f52\u7eb3\u7559\u7740
        made().let { e ->
            e.digest = false
            e.runner.poke()
            assertEquals(1, e.digestStore.data.weeks.single().lines.size)
            assertEquals(1, e.digestStore.data.months.single().lines.size)
            assertEquals(1, e.runner.digestWeeks.value.size)
        }
        made().let { e -> e.runner.clearAll(); assertTrue(e.digestStore.data.weeks.isEmpty() && e.digestStore.data.months.isEmpty()) }
        made().let { e ->
            e.runner.deleteNote(e.digestStore.data.notes.single().id)
            assertTrue(e.digestStore.data.days.single().lines.isEmpty())
            assertTrue(e.digestStore.data.weeks.single().lines.isEmpty() && e.digestStore.data.months.single().lines.isEmpty())
        }
        made().let { e ->
            val week = e.digestStore.data.weeks.single().start
            e.runner.deleteSpan(SpanKind.Week, week)
            assertTrue(e.runner.digestWeeks.value.isEmpty())
            assertTrue(e.digestStore.data.weeks.single().let { it.removed && it.lines.isEmpty() })
            assertTrue("\u6708\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fd9\u4e00\u5468\u7684\u53e5\u5b50\u4e5f\u53bb\u6389", e.digestStore.data.months.single().lines.isEmpty())
            val month = e.digestStore.data.months.single().start
            e.runner.deleteSpan(SpanKind.Month, month)
            assertTrue(e.runner.digestMonths.value.isEmpty())
            assertEquals(setOf(SpanKind.Week to week, SpanKind.Month to month), e.runner.digestRemoved.value)
        }
    }

    // \u5468\u5f52\u7eb3\u5728\u9014\u65f6:\u6e05\u7a7a\u5168\u90e8,\u7ed3\u679c\u4e0d\u5199\u56de\u6765;\u5176\u4e2d\u4e00\u4e2a App \u4e0d\u518d\u5f52\u7eb3,\u8bf7\u6c42\u53d6\u6d88
    @Test fun purgesCancelASpanRequestInFlight() = runTest {
        val e = withANote()
        e.model.weekReply = { weekLine }
        e.runner.digestToday()
        runCurrent()
        e.model.gate = CompletableDeferred()
        e.runner.digestWeek()
        runCurrent()
        assertEquals("week", e.model.kinds.last())
        assertTrue(e.runner.requestActive)
        e.optOut += "com.shop"
        e.runner.forgetApps(setOf("com.shop"))
        assertFalse(e.runner.requestActive)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.digestStore.data.weeks.isEmpty())
        val f = withANote()
        f.model.weekReply = { weekLine }
        f.runner.digestToday()
        runCurrent()
        f.model.gate = CompletableDeferred()
        f.runner.digestWeek()
        runCurrent()
        assertTrue(f.runner.requestActive)
        f.runner.clearAll()
        assertFalse(f.runner.requestActive)
        f.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(f.digestStore.data.weeks.isEmpty() && f.digestStore.data.days.isEmpty())
    }

    // \u300c\u672c\u6708\u5230\u73b0\u5728\u7684\u300d:\u4eca\u5929\u6240\u5728\u7684\u8fd9\u4e00\u5468\u8981\u5230\u4e0b\u4e2a\u6708\u624d\u7ed3\u675f\u65f6,\u8fd9\u4e00\u5468\u7b97\u4e0b\u4e2a\u6708\u7684,\u4e0d\u653e\u8fdb\u8fd9\u4e2a\u6708——\u53ea\u628a\u4eca\u5929\u5230\u73b0\u5728\u7684\u505a\u4e86,\u4e0d\u505a\u5468\u3001\u6708
    @Test fun monthOnDemandLeavesOutAWeekThatEndsNextMonth() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.model.dayReply = { oneLine }
        e.model.weekReply = { weekLine }
        e.model.monthReply = { monthLine }
        // 10-30 \u5468\u4e09:\u8fd9\u4e00\u5468\u5728 11-03 \u7ed3\u675f
        wait(26 * LearnTuning.DAY_MS)
        e.post(pkg = "com.shop", count = 20)
        e.runner.digestMonth()
        runCurrent()
        assertEquals("day", e.model.kinds.last())
        assertFalse("week" in e.model.kinds || "month" in e.model.kinds)
        assertTrue(e.digestStore.data.days.single().partial)
        assertTrue(e.digestStore.data.weeks.isEmpty() && e.digestStore.data.months.isEmpty())
        // \u6ca1\u6709\u4e1c\u897f\u53ef\u505a\u7684\u90a3\u6b21\u70b9\u6309\u4e0d\u7559\u7740:\u4e4b\u540e\u4e5f\u4e0d\u4f1a\u81ea\u5df1\u5192\u51fa\u4e00\u4efd\u672c\u6708\u7684
        nudge(e)
        assertFalse("week" in e.model.kinds || "month" in e.model.kinds)
    }

    // \u5e26\u8fdb\u4efb\u52a1\u7684\u90a3\u4e00\u6bb5:\u521a\u8fc7\u5b8c\u7684\u90a3\u4e00\u5468\u3001\u90a3\u4e2a\u6708\u7684\u5f52\u7eb3(\u5b8c\u6574\u7684\u90a3\u4efd)\u4e5f\u5e26,\u540c\u6837\u53ea\u5e26\u4f9d\u636e\u7684 App \u90fd\u591f\u683c\u7684\u53e5\u5b50;\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u4e0d\u5f53\u6210\u4e0a\u5468
    @Test fun observedCarriesLastWeekAndLastMonth() = runTest {
        val e = Env(this)
        e.digest = true
        // \u4eca\u5929\u662f 20000(2024-10-04 \u5468\u4e94):\u4e0a\u5468\u4ece 19989(9-23)\u8d77,\u4e0a\u4e2a\u6708\u662f\u4e5d\u6708(\u7ba1 8-26 \u5230 9-29)
        val lastWeek = 19_989L
        val sept = java.time.LocalDate.of(2024, 9, 1).toEpochDay()
        e.digestStore.data = DigestData(
            weeks = listOf(
                SpanDigest(lastWeek, start, listOf(DigestLine("\u4e0a\u5468\u9ad8\u6863\u7684\u4e00\u53e5", apps = listOf("com.high")), DigestLine("\u4e0a\u5468\u4e2d\u6863\u7684\u4e00\u53e5", apps = listOf("com.mid")))),
                SpanDigest(19_996L, start, listOf(DigestLine("\u672c\u5468\u5230\u73b0\u5728\u7684", apps = listOf("com.high"))), partial = true),
            ),
            months = listOf(SpanDigest(sept, start, listOf(DigestLine("\u4e5d\u6708\u9ad8\u6863\u7684\u4e00\u53e5", apps = listOf("com.high"))))),
        )
        val tier: (String) -> SourceTier = { if (it == "com.high") SourceTier.High else SourceTier.Mid }
        val balanced = e.runner.observed(LearnLevel.Balanced, tier)!!
        assertTrue(balanced, "Last week (2024-09-23 to 2024-09-29):" in balanced && "\u4e0a\u5468\u9ad8\u6863\u7684\u4e00\u53e5" in balanced)
        assertTrue(balanced, "Last month (2024-08-26 to 2024-09-29):" in balanced && "\u4e5d\u6708\u9ad8\u6863\u7684\u4e00\u53e5" in balanced)
        for (no in listOf("\u4e0a\u5468\u4e2d\u6863\u7684\u4e00\u53e5", "\u672c\u5468\u5230\u73b0\u5728\u7684")) assertFalse(no, no in balanced)
        assertTrue("\u4e0a\u5468\u4e2d\u6863\u7684\u4e00\u53e5" in e.runner.observed(LearnLevel.Aggressive, tier)!!)
        // \u4e0a\u5468\u90a3\u4efd\u8fd8\u53ea\u662f\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684(\u8fc7\u5b8c\u4e4b\u540e\u8fd8\u6ca1\u91cd\u505a):\u4e0d\u5e26
        e.runner.clearAll()
        e.digestStore.data = DigestData(weeks = listOf(SpanDigest(lastWeek, start, listOf(DigestLine("\u534a\u622a\u7684", apps = listOf("com.high"))), partial = true)))
        val f = Env(this).also { it.digest = true; it.digestStore.data = e.digestStore.data }
        assertEquals(null, f.runner.observed(LearnLevel.Balanced, tier))
    }

    // \u4efb\u52a1\u8bfb\u5b58\u7740\u7684\u5f52\u7eb3:\u5404\u7ea7\u65b0\u7684\u5728\u524d,\u53ea\u7ed9\u4f9d\u636e\u7684 App \u90fd\u591f\u683c\u7684\u53e5\u5b50,\u7ed9\u4e0d\u51fa\u53e5\u5b50\u7684\u90a3\u4efd\u4e0d\u5217,\u6ca1\u7ed9\u7684\u53e5\u5b50\u6709\u4e2a\u6570;\u6761\u4ef6\u548c\u8bfb\u901a\u77e5\u539f\u6587\u4e00\u6837
    @Test fun digestsForTasksFollowTheLevelAndTier() = runTest {
        val e = Env(this)
        e.digest = true
        val oct = java.time.LocalDate.of(2024, 10, 1).toEpochDay()
        e.digestStore.data = DigestData(
            days = listOf(
                DayDigest(19_999, start, listOf(DigestLine("\u6628\u5929\u9ad8\u6863\u7684", apps = listOf("com.high")), DigestLine("\u6628\u5929\u4e24\u6863\u5408\u7684", apps = listOf("com.high", "com.mid"))), leftOut = 4),
                DayDigest(20_000, start, listOf(DigestLine("\u4eca\u5929\u4e2d\u6863\u7684", apps = listOf("com.mid"))), partial = true),
            ),
            weeks = listOf(SpanDigest(19_989, start, listOf(DigestLine("\u4e0a\u5468\u9ad8\u6863\u7684", apps = listOf("com.high"))))),
            months = listOf(SpanDigest(oct, start, listOf(DigestLine("\u5341\u6708\u9ad8\u6863\u7684", apps = listOf("com.high"))), partial = true)),
        )
        val tier: (String) -> SourceTier = { if (it == "com.high") SourceTier.High else SourceTier.Mid }
        assertEquals(null, e.runner.digests(DigestLevel.Day, LearnLevel.Conservative, tier))
        val days = e.runner.digests(DigestLevel.Day, LearnLevel.Balanced, tier)!!
        assertEquals(listOf(19_999L), days.digests.map { it.start })
        assertEquals(listOf("\u6628\u5929\u9ad8\u6863\u7684"), days.digests.single().lines.map { it.text })
        // \u505a\u7684\u65f6\u5019\u6f0f\u4e86\u51e0\u53e5\u4e5f\u5e26\u7ed9\u8bfb\u7684\u4eba
        assertEquals(4, days.digests.single().leftOut)
        assertEquals(2, days.withheldLines)
        val all = e.runner.digests(DigestLevel.Day, LearnLevel.Aggressive, tier)!!
        assertEquals(listOf(20_000L, 19_999L), all.digests.map { it.start })
        assertEquals(listOf(true, false), all.digests.map { it.partial })
        assertEquals(0, all.withheldLines)
        val week = e.runner.digests(DigestLevel.Week, LearnLevel.Balanced, tier)!!.digests.single()
        assertEquals(19_989L to 19_995L, week.start to week.end)
        // \u6708\u5f52\u7eb3:\u7ed9\u7684\u662f\u5b83\u5b9e\u9645\u7ba1\u5230\u7684\u65e5\u5b50(2024 \u5e74 10 \u6708\u7ba1 9-30 \u5230 10-27)
        val month = e.runner.digests(DigestLevel.Month, LearnLevel.Balanced, tier)!!.digests.single()
        assertEquals(java.time.LocalDate.of(2024, 9, 30).toEpochDay() to java.time.LocalDate.of(2024, 10, 27).toEpochDay(), month.start to month.end)
        assertTrue(month.partial)
        e.digest = false
        assertEquals(null, e.runner.digests(DigestLevel.Week, LearnLevel.Aggressive, tier))
    }

    // ---- \u5220\u4e86\u5c31\u4e0d\u518d\u81ea\u52a8\u505a ----

    // \u5220\u6389\u6628\u5929\u7684\u5f53\u65e5\u5f52\u7eb3:\u4e0d\u518d\u505a\u56de\u6765——\u90a3\u5929\u8fd8\u6709\u53e5\u5b50\u3001\u4e4b\u540e\u53c8\u8865\u6536\u5230\u90a3\u5929\u7684\u901a\u77e5\u4e5f\u4e00\u6837;\u5468\u4e00\u4e5f\u4e0d\u4f1a\u62ff\u5b83\u53bb\u505a\u5468\u5f52\u7eb3
    @Test fun aDeletedDayDigestIsNotMadeAgain() = runTest {
        val e = withADay()
        e.runner.deleteDay(20_000)
        assertTrue(e.runner.digestDays.value.isEmpty())
        val days = e.model.kinds.count { it == "day" }
        nudge(e)
        assertEquals(days, e.model.kinds.count { it == "day" })
        // \u53c8\u8865\u6536\u5230\u5468\u4e94\u7684\u901a\u77e5(\u53d1\u51fa\u65f6\u95f4\u662f\u5468\u4e94),\u5199\u6210\u4e86\u53e5\u5b50:\u5468\u4e94\u7684\u5f53\u65e5\u5f52\u7eb3\u4ecd\u7136\u4e0d\u505a
        repeat(20) { i -> e.runner.capture(NoticeRecord("late$i", "com.mail", start + 20 * 3_600_000L + i, "title", "late $i")) }
        runCurrent()
        nudge(e)
        assertEquals("notes", e.model.kinds.filter { it != "learn" }.last())
        assertEquals(days, e.model.kinds.count { it == "day" })
        wait(2 * LearnTuning.DAY_MS)
        nudge(e)
        assertFalse("week" in e.model.kinds)
        assertTrue(e.runner.digestWeeks.value.isEmpty())
    }

    // \u5220\u6389\u4e0a\u5468\u7684\u5468\u5f52\u7eb3:\u4e0d\u518d\u505a\u56de\u6765——\u4e4b\u540e\u5468\u65e5\u591c\u91cc\u7684\u901a\u77e5\u8865\u6536\u8fdb\u6765\u3001\u5468\u65e5\u7684\u5f53\u65e5\u5f52\u7eb3\u505a\u4e86\u51fa\u6765,\u4e5f\u4e0d\u5e26\u7740\u5b83\u91cd\u505a;\u6708\u5f52\u7eb3\u4e5f\u4e0d\u4f1a\u62ff\u5b83\u5f53\u8f93\u5165
    @Test fun aDeletedWeekDigestIsNotMadeAgain() = runTest {
        val e = withADay()
        wait(2 * LearnTuning.DAY_MS)
        nudge(e)
        assertEquals(1, e.model.kinds.count { it == "week" })
        e.runner.deleteSpan(SpanKind.Week, 19_996)
        assertTrue(e.runner.digestWeeks.value.isEmpty())
        assertEquals(setOf(SpanKind.Week to 19_996L), e.runner.digestRemoved.value)
        nudge(e)
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u5468\u65e5\u591c\u91cc\u8865\u6536\u5230\u7684"}]}""" }
        wait(60_000)
        repeat(20) { i -> e.runner.capture(NoticeRecord("late$i", "com.mail", e.now() - LearnTuning.DAY_MS + i, "title", "late $i")) }
        runCurrent()
        nudge(e)
        assertEquals("day", e.model.kinds.filter { it != "learn" }.last())
        assertEquals(1, e.model.kinds.count { it == "week" })
        wait(26 * LearnTuning.DAY_MS)
        nudge(e)
        assertFalse("month" in e.model.kinds)
        assertTrue(e.digestStore.data.months.isEmpty())
    }

    // \u5220\u6389\u672c\u5468\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u90a3\u4efd:\u4e0d\u4f1a\u81ea\u5df1\u518d\u51fa\u73b0,\u8fd9\u4e00\u5468\u8fc7\u5b8c\u4e5f\u4e0d\u81ea\u52a8\u505a;\u518d\u70b9\u4e00\u6b21\u624d\u91cd\u65b0\u505a,\u4e4b\u540e\u7167\u5e38\u5728\u5468\u672b\u8865\u6210\u5b8c\u6574\u7684
    @Test fun aDeletedCurrentWeekComesBackOnlyWhenAskedAgain() = runTest {
        val e = withANote()
        e.model.weekReply = { weekLine }
        e.runner.digestWeek()
        runCurrent()
        assertEquals(1, e.model.kinds.count { it == "week" })
        e.runner.deleteSpan(SpanKind.Week, 19_996)
        nudge(e)
        wait(3 * LearnTuning.DAY_MS)
        nudge(e)
        assertEquals(1, e.model.kinds.count { it == "week" })
        assertTrue(e.runner.digestWeeks.value.isEmpty())
        // \u8fd9\u65f6\u5df2\u7ecf\u662f\u4e0b\u4e00\u5468:\u5220\u6389\u7684\u90a3\u4e00\u5468\u6ca1\u6709\u6309\u94ae\u53ef\u70b9\u4e86\u3002\u53e6\u8d77\u4e00\u4e2a\u73af\u5883\u770b\u300c\u518d\u70b9\u4e00\u6b21\u300d
        val f = withANote()
        f.model.weekReply = { weekLine }
        val thisWeek = DigestPool.weekOf(f.now() / LearnTuning.DAY_MS)
        f.runner.digestWeek()
        runCurrent()
        f.runner.deleteSpan(SpanKind.Week, thisWeek)
        assertEquals(setOf(SpanKind.Week to thisWeek), f.runner.digestRemoved.value)
        f.runner.digestWeek()
        runCurrent()
        assertEquals(2, f.model.kinds.count { it == "week" })
        assertTrue(f.runner.digestRemoved.value.isEmpty())
        assertTrue(f.runner.digestWeeks.value.single().partial)
    }

    // \u521a\u70b9\u4e86\u300c\u5f52\u7eb3\u672c\u5468\u5230\u73b0\u5728\u7684\u300d\u8fd8\u6ca1\u53d1\u51fa\u53bb\u5c31\u5220:\u90a3\u4e00\u6b21\u70b9\u6309\u4f5c\u5e9f,\u4e0d\u4f1a\u8fc7\u540e\u5192\u51fa\u6765
    @Test fun deletingClearsAQueuedTap() = runTest {
        val e = withANote()
        e.model.weekReply = { weekLine }
        e.model.monthReply = { monthLine }
        e.runner.digestToday()
        runCurrent()
        e.busy.value = true
        runCurrent()
        e.runner.digestMonth()
        runCurrent()
        assertFalse("week" in e.model.kinds || "month" in e.model.kinds)
        e.runner.deleteSpan(SpanKind.Week, 19_996)
        e.runner.deleteSpan(SpanKind.Month, 19_997)
        e.busy.value = false
        runCurrent()
        assertFalse("week" in e.model.kinds || "month" in e.model.kinds)
    }

    // \u7528\u6237\u5355\u72ec\u5220\u6389\u7684\u8bdd\u9898:\u6a21\u578b\u4e4b\u540e\u518d\u65b0\u8d77\u540c\u540d\u7684\u4e0d\u6536,\u9875\u9762\u4e0a\u6709\u4e2a\u6570,\u4e22\u5f03\u539f\u56e0\u91cc\u8bb0\u7740;\u91cd\u65b0\u5141\u8bb8\u4e4b\u540e\u53ef\u4ee5\u518d\u5b66\u3002\u6e05\u7a7a\u5168\u90e8\u4e0d\u7b97
    @Test fun aDeletedTopicIsNotLearnedAgain() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1", "n2") }
        e.post(count = LearnTuning.DUE_COUNT)
        e.runner.deleteTopic(e.store.data.topics.single().id)
        assertEquals(1, e.runner.topicsBlocked.value)
        assertEquals(1, e.store.data.blocked.size)
        e.post(count = LearnTuning.DUE_COUNT)
        assertEquals(2, e.model.calls.size)
        assertTrue(e.store.data.topics.isEmpty())
        assertEquals(1, e.runner.state.value.feed.getValue("com.shop").dropped[LearnDrop.Blocked])
        e.runner.allowDeletedTopics()
        assertEquals(0, e.runner.topicsBlocked.value)
        assertTrue(e.store.data.blocked.isEmpty())
        e.post(count = LearnTuning.DUE_COUNT)
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
        // \u6e05\u7a7a\u5168\u90e8\u662f\u91cd\u6765:\u4e0d\u8bb0
        e.runner.clearAll()
        assertEquals(0, e.runner.topicsBlocked.value)
        e.post(count = LearnTuning.DUE_COUNT)
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
    }

    // \u672c\u5468\u7684\u5f52\u7eb3\u88ab\u5220\u6389\u4e4b\u540e\u70b9\u300c\u5f52\u7eb3\u672c\u6708\u5230\u73b0\u5728\u7684\u300d:\u4e0d\u987a\u5e26\u628a\u672c\u5468\u7684\u505a\u56de\u6765;\u8fd9\u4e2a\u6708\u6ca1\u6709\u522b\u7684\u5468\u53ef\u7528,\u4e5f\u5c31\u4e0d\u505a
    @Test fun monthOnDemandDoesNotBringBackADeletedWeek() = runTest {
        val e = withANote()
        e.model.weekReply = { weekLine }
        e.model.monthReply = { monthLine }
        e.runner.digestWeek()
        runCurrent()
        assertEquals(1, e.model.kinds.count { it == "week" })
        e.runner.deleteSpan(SpanKind.Week, 19_996)
        e.runner.digestMonth()
        runCurrent()
        assertEquals(1, e.model.kinds.count { it == "week" })
        assertFalse("month" in e.model.kinds)
        assertEquals(setOf(SpanKind.Week to 19_996L), e.runner.digestRemoved.value)
        assertTrue(e.runner.digestWeeks.value.isEmpty() && e.runner.digestMonths.value.isEmpty())
        // \u4eca\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u88ab\u5220\u6389\u4e4b\u540e\u70b9\u300c\u5f52\u7eb3\u672c\u5468\u5230\u73b0\u5728\u7684\u300d:\u540c\u6837\u4e0d\u628a\u4eca\u5929\u7684\u505a\u56de\u6765
        val f = withANote()
        f.model.weekReply = { weekLine }
        f.runner.digestToday()
        runCurrent()
        val today = f.now() / LearnTuning.DAY_MS
        f.runner.deleteDay(today)
        val days = f.model.kinds.count { it == "day" }
        f.runner.digestWeek()
        runCurrent()
        assertEquals(days, f.model.kinds.count { it == "day" })
        assertFalse("week" in f.model.kinds)
        assertTrue(f.runner.digestDays.value.isEmpty())
    }

    // ---- \u5f00\u5173\u5173\u7740\u65f6:\u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684\u4e1c\u897f\u8fd8\u7559\u7740,\u6e05\u9664\u3001\u5220\u9664\u3001\u5230\u671f\u7167\u6837\u505a ----

    /** \u6709\u53e5\u5b50\u3001\u5f53\u65e5\u3001\u5468\u3001\u6708\u5f52\u7eb3\u5404\u4e00\u4efd\u7684\u73af\u5883\u3002 */
    private fun TestScope.withEveryLevel(): Env = withANote().also { e ->
        e.model.weekReply = { weekLine }
        e.model.monthReply = { monthLine }
        e.runner.digestMonth()
        runCurrent()
        assertEquals(1, e.digestStore.data.months.single().lines.size)
    }

    // \u5173\u6389\u603b\u5f00\u5173(\u540c\u610f\u968f\u4e4b\u6ca1\u4e86):\u8bf7\u6c42\u53d6\u6d88,\u901a\u77e5\u539f\u6587\u548c\u6ca1\u5904\u7406\u5b8c\u7684\u6e05\u6389;\u53e5\u5b50\u548c\u5404\u7ea7\u5f52\u7eb3\u7559\u7740,\u4e5f\u4e0d\u518d\u53d1\u4efb\u4f55\u8bf7\u6c42
    @Test fun turningTheFeatureOffKeepsWhatWasDistilled() = runTest {
        val e = withEveryLevel()
        e.post(pkg = "com.shop", count = 3)
        assertTrue(e.journal.data!!.entries.isNotEmpty())
        e.on = false
        e.consent = null
        e.runner.clear()
        assertEquals(null, e.journal.data)
        assertEquals(1, e.digestStore.data.notes.size)
        assertEquals(1, e.digestStore.data.days.single().lines.size)
        assertEquals(1, e.digestStore.data.weeks.single().lines.size)
        assertEquals(1, e.digestStore.data.months.single().lines.size)
        assertEquals(0, e.digestStore.wipes)
        val calls = e.model.calls.size
        e.runner.digestToday(); e.runner.digestWeek(); e.runner.digestMonth()
        e.post(pkg = "com.shop", count = 20)
        nudge(e)
        assertEquals(calls, e.model.calls.size)
        // \u5173\u7740\u7684\u65f6\u5019\u4e5f\u5e26\u4e0d\u8fdb\u4efb\u52a1\u3001\u5de5\u5177\u4e5f\u8bfb\u4e0d\u5230
        val high: (String) -> SourceTier = { SourceTier.High }
        assertEquals(null, e.runner.observed(LearnLevel.Aggressive, high))
        assertEquals(null, e.runner.digests(DigestLevel.Day, LearnLevel.Aggressive, high))
    }

    // \u5173\u7740\u7684\u65f6\u5019(\u603b\u5f00\u5173\u5173\u7740,\u6216\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740):\u6e05\u6389\u67d0\u4e2a App\u3001\u628a\u5b83\u8c03\u6210\u4e0d\u518d\u5f52\u7eb3\u3001\u5355\u5220\u3001\u6e05\u7a7a\u5168\u90e8,\u90fd\u7167\u6837\u53bb\u6389\u5404\u7ea7\u91cc\u7684\u53e5\u5b50
    @Test fun purgesAndDeletesWorkWhileSwitchedOff() = runTest {
        for (off in listOf<(Env) -> Unit>({ it.on = false; it.consent = null; it.runner.clear() }, { it.digest = false; it.runner.poke() })) {
            withEveryLevel().let { e ->
                off(e)
                e.runner.clearApp("com.shop")
                assertTrue(e.digestStore.data.notes.isEmpty())
                assertTrue(e.digestStore.data.days.single().lines.isEmpty())
                assertTrue(e.digestStore.data.weeks.single().lines.isEmpty() && e.digestStore.data.months.single().lines.isEmpty())
            }
            withEveryLevel().let { e ->
                off(e)
                e.optOut += "com.shop"
                e.runner.forgetApps(setOf("com.shop"))
                assertTrue(e.digestStore.data.notes.isEmpty())
                assertTrue(e.digestStore.data.weeks.single().lines.isEmpty() && e.digestStore.data.months.single().lines.isEmpty())
            }
            withEveryLevel().let { e ->
                off(e)
                e.runner.deleteNote(e.digestStore.data.notes.single().id)
                assertTrue(e.digestStore.data.days.single().lines.isEmpty())
                assertTrue(e.digestStore.data.weeks.single().lines.isEmpty() && e.digestStore.data.months.single().lines.isEmpty())
            }
            withEveryLevel().let { e ->
                off(e)
                e.runner.deleteSpan(SpanKind.Week, e.digestStore.data.weeks.single().start)
                assertTrue(e.runner.digestWeeks.value.isEmpty())
                assertTrue(e.digestStore.data.months.single().lines.isEmpty())
            }
            withEveryLevel().let { e ->
                off(e)
                e.runner.clearAll()
                assertTrue(e.digestStore.data.notes.isEmpty() && e.digestStore.data.days.isEmpty() && e.digestStore.data.weeks.isEmpty() && e.digestStore.data.months.isEmpty())
            }
        }
    }

    // \u5173\u7740\u7684\u65f6\u5019\u671f\u9650\u7167\u7b97:\u6253\u5f00\u9875\u9762\u65f6,\u8fc7\u4e86\u671f\u7684\u53e5\u5b50\u548c\u5f52\u7eb3\u7167\u6837\u5220
    @Test fun expiryStillRunsWhileSwitchedOff() = runTest {
        val e = withEveryLevel()
        e.digest = false
        e.runner.poke()
        wait((LearnTuning.NOTES_KEEP_DAYS + 2) * LearnTuning.DAY_MS)
        e.runner.open()
        assertTrue(e.digestStore.data.notes.isEmpty())
        assertEquals(1, e.digestStore.data.days.size)
        wait(LearnTuning.DAYS_KEEP * LearnTuning.DAY_MS)
        e.runner.open()
        assertTrue(e.digestStore.data.days.isEmpty())
        assertEquals(1, e.digestStore.data.weeks.size)
    }

    // \u603b\u5f00\u5173\u5f00\u7740\u3001\u4f46\u7528\u6237\u8fd8\u6ca1\u540c\u610f\u8fc7\u628a\u901a\u77e5\u53d1\u7ed9\u6a21\u578b(\u6ca1\u914d\u6a21\u578b\u65f6\u6253\u5f00\u7684):\u5f52\u7eb3\u8fd9\u8fb9\u4ec0\u4e48\u90fd\u4e0d\u6512,\u539f\u6587\u4e5f\u4e0d\u843d\u76d8;
    // \u540c\u610f\u4e4b\u540e\u624d\u5f00\u59cb\u6536\u3002\u540c\u610f\u8fc7\u3001\u53ea\u662f\u6a21\u578b\u53d8\u4e86\u5728\u7b49\u91cd\u65b0\u786e\u8ba4\u7684,\u7167\u6536\u4e0d\u53d1
    @Test fun nothingIsGatheredForLearningBeforeConsent() = runTest {
        val e = Env(this)
        e.digest = true
        e.consent = null
        e.post(pkg = "com.shop", count = 20)
        assertEquals(0, e.runner.state.value.pending)
        assertEquals(null, e.journal.data)
        assertTrue(e.model.calls.isEmpty())
        e.consent = TriageConsent.of(target)
        e.runner.poke()
        e.model.notesReply = { oneNote }
        e.post(pkg = "com.shop", count = 20)
        assertEquals(listOf("learn", "notes"), e.model.kinds)
        // \u6a21\u578b\u53d8\u4e86:\u540c\u610f\u7684\u8bb0\u5f55\u8fd8\u5728,\u5bf9\u4e0d\u4e0a\u73b0\u5728\u7684\u6a21\u578b\u3002\u4e0d\u53d1,\u4f46\u63a5\u7740\u6536
        val f = Env(this)
        f.digest = true
        f.effective = TriageTarget("other", "Other", "m2")
        f.post(pkg = "com.shop", count = 20)
        assertTrue(f.model.calls.isEmpty())
        assertEquals(20, f.runner.state.value.pending)
        assertEquals(LearnStatus.NeedsConsent, f.runner.state.value.status)
    }

    // ---- \u6e05\u9664\u8981\u5f7b\u5e95,\u8bfb\u4e0d\u51fa\u6765\u7684\u65f6\u5019\u4e0d\u80fd\u8bef\u5220 ----

    // \u8bfb\u54ea\u4e9b App \u7684\u540d\u5355\u8bfb\u4e0d\u51fa\u6765\u65f6,\u6bcf\u4e2a App \u90fd\u300c\u4e0d\u591f\u683c\u300d:\u4e0d\u518d\u6536\u3001\u4e0d\u518d\u53d1,\u4f46\u5b58\u7740\u7684\u539f\u6587\u548c\u5404\u7ea7\u5f52\u7eb3\u4e00\u6761\u4e0d\u5220\u3002
    // \u7528\u6237\u968f\u540e\u53ea\u628a\u4e00\u4e2a App \u52fe\u56de\u6765,\u522b\u7684 App \u6512\u4e0b\u7684\u7167\u6837\u7559\u7740——\u53ea\u6709\u70b9\u4e86\u540d\u7684(\u53d6\u6d88\u52fe\u9009\u3001\u8c03\u6210\u4f4e\u3001\u88ab\u7981\u7528)\u624d\u5220
    @Test fun onlyNamedAppsAreForgotten() = runTest {
        val e = withEveryLevel()
        e.post(pkg = "com.shop", count = 3)
        lockAndUnlock(e)
        val journal = e.journal.data!!.entries.size
        // \u540d\u5355\u8bfb\u4e0d\u51fa\u6765:com.shop \u4e00\u4e0b\u5b50\u300c\u4e0d\u591f\u683c\u300d\u4e86
        e.optOut += "com.shop"
        e.runner.poke()
        assertEquals(1, e.digestStore.data.notes.size)
        assertEquals(1, e.digestStore.data.days.single().lines.size)
        assertEquals(1, e.digestStore.data.weeks.single().lines.size)
        assertEquals(1, e.digestStore.data.months.single().lines.size)
        assertEquals(journal, e.journal.data!!.entries.size)
        val calls = e.model.calls.size
        e.post(pkg = "com.shop", count = 20)
        assertEquals(calls, e.model.calls.size)
        // \u7528\u6237\u628a\u53e6\u4e00\u4e2a App \u52fe\u4e86\u56de\u6765(\u540d\u5355\u4ece\u6b64\u8bfb\u5f97\u51fa\u6765,\u91cc\u9762\u6ca1\u6709 com.shop):com.shop \u7684\u5f52\u7eb3\u8fd8\u5728
        e.runner.forgetApps(emptySet())
        e.runner.poke()
        assertEquals(1, e.digestStore.data.months.single().lines.size)
        // \u70b9\u4e86\u540d\u7684\u624d\u5220
        e.runner.forgetApps(setOf("com.shop"))
        assertTrue(e.digestStore.data.notes.isEmpty())
        assertTrue(e.digestStore.data.days.single().lines.isEmpty())
        assertTrue(e.digestStore.data.weeks.single().lines.isEmpty() && e.digestStore.data.months.single().lines.isEmpty())
        assertTrue(e.journal.data!!.entries.isEmpty())
        // \u5f52\u7eb3\u90a3\u4efd\u8bfb\u4e0d\u51fa\u6765\u65f6\u70b9\u540d:\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a
        val f = Env(this)
        f.digestStore.data = DigestData(days = listOf(DayDigest(19_990, start, listOf(DigestLine("\u8d2d\u7269\u7684\u4e00\u53e5", apps = listOf("com.shop"))))))
        f.digestStore.failLoad = true
        f.runner.forgetApps(setOf("com.shop"))
        assertEquals(setOf("com.shop"), f.purges.digestPurges)
        f.digestStore.failLoad = false
        f.runner.open()
        assertTrue(f.digestStore.data.days.single().lines.isEmpty())
        assertTrue(f.purges.digestPurges.isEmpty())
    }

    // \u300c\u6e05\u7a7a\u6765\u81ea\u67d0 App \u7684\u300d:\u5b83\u6b63\u5728\u53d1\u7684\u90a3\u4e00\u6279\u53d6\u6d88,\u56de\u590d\u56de\u6765\u4e0d\u628a\u8bdd\u9898\u52a0\u56de\u53bb;\u7f13\u51b2\u91cc\u5b83\u8fd8\u6ca1\u53d1\u7684\u4e5f\u53bb\u6389,\u8fc7\u540e\u4e0d\u4f1a\u518d\u53d1\u7ed9\u6a21\u578b
    @Test fun clearingAnAppStopsItsBatchAndDropsItsPendingEvents() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1", "n2") }
        e.model.gate = CompletableDeferred()
        e.post(pkg = "com.shop", count = LearnTuning.DUE_COUNT + 5)
        e.post(pkg = "com.other", count = 2)
        assertTrue(e.runner.requestActive)
        assertEquals(listOf("com.shop"), e.model.packages())
        e.runner.clearApp("com.shop")
        assertFalse(e.runner.requestActive)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.store.data.topics.isEmpty())
        // \u5269\u4e0b\u7684\u53ea\u6709\u53e6\u4e00\u4e2a App \u7684\u90a3\u4e24\u6761
        assertEquals(2, e.runner.state.value.pending)
        e.model.gate = null
        wait(LearnTuning.DUE_AGE_MS + 1)
        e.post(pkg = "com.other")
        assertEquals(listOf("com.shop", "com.other"), e.model.packages())
        assertFalse(e.model.input(1).contains("com.shop"))
    }

    // \u300c\u6e05\u7a7a\u5168\u90e8\u300d:\u6b63\u5728\u53d1\u7684\u90a3\u4e00\u6279\u53d6\u6d88\u3001\u7ed3\u679c\u4e0d\u5199\u56de,\u7f13\u51b2\u6e05\u7a7a
    @Test fun clearingEverythingStopsTheBatchAndEmptiesTheBuffer() = runTest {
        val e = Env(this)
        e.model.reply = { newTopic("n1", "n2") }
        e.model.gate = CompletableDeferred()
        e.post(pkg = "com.shop", count = LearnTuning.DUE_COUNT + 5)
        assertTrue(e.runner.requestActive)
        e.runner.clearAll()
        assertFalse(e.runner.requestActive)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertTrue(e.store.data.topics.isEmpty())
        assertEquals(0, e.runner.state.value.pending)
        e.model.gate = null
        wait(LearnTuning.DUE_AGE_MS + 1)
        nudge(e)
        assertEquals(1, e.model.calls.size)
    }

    // \u300c\u6e05\u7a7a\u6765\u81ea\u67d0 App \u7684\u300d\u65f6\u5f52\u7eb3\u90a3\u4efd\u8bfb\u4e0d\u51fa\u6765(\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528):\u4e0d\u6574\u4efd\u5220(\u91cc\u9762\u6709\u7559\u4e24\u5e74\u7684\u6708\u5f52\u7eb3),\u8bb0\u4e0b\u6765;
    // \u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a,\u505a\u5b8c\u3001\u5b58\u4e0a\u4e86\u5c31\u4e0d\u518d\u8bb0\u7740——\u4e4b\u540e\u65b0\u6512\u7684\u4e0d\u53d7\u5f71\u54cd
    @Test fun clearingAnAppWhileDigestsAreUnreadableIsDoneLaterNotByWipingEverything() = runTest {
        val e = Env(this)
        e.digest = true
        e.digestStore.data = DigestData(
            days = listOf(DayDigest(19_990, start, listOf(DigestLine("\u8d2d\u7269\u7684\u4e00\u53e5", apps = listOf("com.shop")), DigestLine("\u804a\u5929\u7684\u4e00\u53e5", apps = listOf("com.chat"))))),
            months = listOf(SpanDigest(19_967, start, listOf(DigestLine("\u4e24\u4e2a\u5408\u8d77\u6765\u7684", apps = listOf("com.shop", "com.chat")), DigestLine("\u53ea\u6709\u804a\u5929\u7684", apps = listOf("com.chat"))))),
        )
        e.digestStore.failLoad = true
        e.runner.clearApp("com.shop")
        assertEquals(0, e.digestStore.wipes)
        assertEquals(setOf("com.shop"), e.purges.digestPurges)
        assertEquals(2, e.digestStore.data.days.single().lines.size)
        e.digestStore.failLoad = false
        e.runner.open()
        assertEquals(listOf("\u804a\u5929\u7684\u4e00\u53e5"), e.digestStore.data.days.single().lines.map { it.text })
        assertEquals(listOf("\u53ea\u6709\u804a\u5929\u7684"), e.digestStore.data.months.single().lines.map { it.text })
        assertTrue(e.purges.digestPurges.isEmpty())
        // \u6e05\u7a7a\u5168\u90e8\u65f6,\u8bb0\u7740\u7684\u4e5f\u4e00\u5e76\u6e05\u6389
        val f = Env(this)
        f.digestStore.failLoad = true
        f.runner.clearApp("com.shop")
        assertEquals(setOf("com.shop"), f.purges.digestPurges)
        f.runner.clearAll()
        assertTrue(f.purges.digestPurges.isEmpty())
    }

    // ---- \u5220\u4e86\u5374\u6ca1\u5b58\u4e0a:\u8bb0\u7740,\u4e0b\u6b21\u8bfb\u51fa\u6765\u65f6\u8865\u505a;\u5b58\u4e0a\u4e86\u624d\u4e0d\u518d\u8bb0 ----

    /** \u540c\u4e00\u4efd\u5b58\u76d8\u3001\u540c\u4e00\u4efd\u8bb0\u7740\u7684\u5220\u9664,\u6362\u4e00\u4e2a\u8fdb\u7a0b\u3002 */
    private fun restarted(e: Env) = LearnRunner(
        TriageHooks(target = { target }, model = { null }, tokensToday = { 0 }, callsToday = { 0 },
            usageVersion = { MutableStateFlow(0L) }, busy = e.busy),
        on = { true }, consent = { TriageConsent.of(target) }, budgetLimit = { ProactiveBudget.DEFAULT_DAILY_LIMIT },
        language = { "English" }, eligible = { true }, sensitive = { false }, store = e.store,
        contactStore = e.contacts, purges = e.purges, digest = { true }, journalStore = e.journal,
        digestStore = e.digestStore, clock = { e.now() }, zone = { ZoneOffset.UTC },
    )

    private fun seedDigests(e: Env) {
        val at = e.now()
        e.digestStore.data = DigestData(
            notes = listOf(
                DigestNote("d1", "com.shop", 20_000L, at, at, 1, text = "\u5e97\u91cc\u7684\u4e00\u53e5", madeAtMs = at),
                DigestNote("d2", "com.mail", 20_000L, at, at, 1, text = "\u90ae\u4ef6\u7684\u4e00\u53e5", madeAtMs = at),
            ),
            days = listOf(
                DayDigest(20_000, at, listOf(DigestLine("\u4eca\u5929\u5e97\u91cc\u7684", notes = listOf("d1"), apps = listOf("com.shop")), DigestLine("\u4eca\u5929\u90ae\u4ef6\u7684", notes = listOf("d2"), apps = listOf("com.mail")))),
                DayDigest(19_999, at, listOf(DigestLine("\u6628\u5929\u90ae\u4ef6\u7684", apps = listOf("com.mail")))),
            ),
            weeks = listOf(SpanDigest(19_992, at, listOf(DigestLine("\u4e0a\u5468\u90ae\u4ef6\u7684", apps = listOf("com.mail"))))),
            months = listOf(SpanDigest(19_967, at, listOf(DigestLine("\u4e0a\u6708\u90ae\u4ef6\u7684", apps = listOf("com.mail"))))),
        )
        e.runner.open()
    }

    // \u6e05\u6389\u67d0\u4e2a App \u7684\u3001\u8c03\u6210\u4e0d\u8bfb\u6216\u4f4e:\u5f52\u7eb3\u8bfb\u5f97\u51fa\u6765\u3001\u5220\u4e86\u5374\u6ca1\u5b58\u4e0a,\u4e5f\u8981\u8bb0\u7740(\u4e0d\u662f\u53ea\u5728\u8bfb\u4e0d\u51fa\u6765\u65f6\u624d\u8bb0)
    @Test fun purgingAnAppIsRememberedWhenTheDigestCannotBeSaved() = runTest {
        for (viaTier in listOf(false, true)) {
            val e = Env(this)
            seedDigests(e)
            e.digestStore.failSave = true
            if (viaTier) e.runner.forgetApps(setOf("com.shop")) else e.runner.clearApp("com.shop")
            assertTrue("$viaTier", "com.shop" in e.purges.digestPurges)
            // \u8fd9\u6b21\u8fd0\u884c\u91cc\u5df2\u7ecf\u770b\u4e0d\u5230\u4e86;\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684
            assertEquals(listOf("\u90ae\u4ef6\u7684\u4e00\u53e5"), e.runner.digestNotes.value.map { it.text })
            assertEquals(2, e.digestStore.data.notes.size)
            // \u6362\u4e00\u4e2a\u8fdb\u7a0b:\u8bfb\u51fa\u6765\u65f6\u8865\u505a,\u5b58\u4e0a\u4e86\u5c31\u4e0d\u518d\u8bb0
            e.digestStore.failSave = false
            val again = restarted(e)
            again.open()
            assertEquals(listOf("\u90ae\u4ef6\u7684\u4e00\u53e5"), again.digestNotes.value.map { it.text })
            assertEquals(listOf("\u90ae\u4ef6\u7684\u4e00\u53e5"), e.digestStore.data.notes.map { it.text })
            assertTrue(e.digestStore.data.days.none { d -> d.lines.any { "com.shop" in it.apps } })
            assertFalse("com.shop" in e.purges.digestPurges)
        }
    }

    // \u5355\u5220\u4e00\u53e5\u3001\u67d0\u4e00\u5929\u3001\u67d0\u4e00\u5468\u3001\u67d0\u4e2a\u6708\u7684\u5f52\u7eb3:\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u53c8\u6ca1\u4e86,\u4e0b\u6b21\u542f\u52a8\u4e0d\u80fd\u56de\u6765
    @Test fun singleDigestDeletesSurviveAFailedSaveAndARestart() = runTest {
        val e = Env(this)
        seedDigests(e)
        e.digestStore.failSave = true
        e.runner.deleteNote("d1")
        e.runner.deleteDay(19_999)
        e.runner.deleteSpan(SpanKind.Week, 19_992)
        e.runner.deleteSpan(SpanKind.Month, 19_967)
        assertEquals(setOf(":note:d1", ":day:19999", ":week:19992", ":month:19967"), e.purges.digestPurges)
        assertEquals(listOf("d2"), e.runner.digestNotes.value.map { it.id })
        // \u6587\u4ef6\u91cc\u4e00\u6837\u90fd\u6ca1\u5c11
        assertEquals(2, e.digestStore.data.notes.size)
        assertEquals(1, e.digestStore.data.weeks.single().lines.size)

        e.digestStore.failSave = false
        val again = restarted(e)
        again.open()
        assertEquals(listOf("d2"), again.digestNotes.value.map { it.id })
        assertEquals(listOf(20_000L), again.digestDays.value.map { it.day })
        // \u4f9d\u636e\u8fc7\u90a3\u4e00\u53e5\u7684\u5f53\u65e5\u5f52\u7eb3\u7684\u53e5\u5b50\u4e5f\u8ddf\u7740\u53bb\u6389\u4e86(\u548c\u5f53\u573a\u5220\u4e00\u6837)
        assertEquals(listOf("\u4eca\u5929\u90ae\u4ef6\u7684"), again.digestDays.value.single().lines.map { it.text })
        assertTrue(again.digestWeeks.value.isEmpty())
        assertTrue(again.digestMonths.value.isEmpty())
        // \u5220\u6389\u7684\u90a3\u4e00\u5929\u3001\u90a3\u4e00\u5468\u3001\u90a3\u4e2a\u6708\u7559\u7740\u300c\u5220\u8fc7\u300d\u7684\u8bb0\u53f7:\u4e0d\u4f1a\u88ab\u81ea\u52a8\u505a\u56de\u6765
        assertTrue(e.digestStore.data.days.single { it.day == 19_999L }.removed)
        assertTrue(e.digestStore.data.weeks.single().removed)
        assertTrue(e.digestStore.data.months.single().removed)
        assertEquals(emptySet<String>(), e.purges.digestPurges)
    }

    // \u6ca1\u5b58\u4e0a\u4e4b\u540e,\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u4e0b\u4e00\u6b21\u5b58\u4e0a\u4e86:\u4e0d\u518d\u8bb0\u7740——\u8fc7\u540e\u4e0d\u4f1a\u628a\u8fd9\u4e4b\u540e\u65b0\u6512\u7684\u4e5f\u5220\u6389
    @Test fun aLaterSuccessfulSaveSettlesTheRememberedDeletes() = runTest {
        val e = Env(this)
        seedDigests(e)
        e.digestStore.failSave = true
        e.runner.clearApp("com.shop")
        e.runner.deleteNote("d2")
        assertEquals(setOf("com.shop", ":note:d2"), e.purges.digestPurges)
        // \u518d\u70b9\u4e00\u6b21\u540c\u6837\u7684\u5220\u9664(\u5df2\u7ecf\u6ca1\u4e1c\u897f\u53ef\u5220):\u53ea\u662f\u518d\u5b58\u4e00\u6b21
        e.digestStore.failSave = false
        e.runner.deleteNote("d2")
        assertEquals(emptySet<String>(), e.purges.digestPurges)
        assertTrue(e.digestStore.data.notes.isEmpty())
        // \u4e4b\u540e\u8fd9\u4e2a App \u53c8\u6512\u4e86\u65b0\u7684:\u6362\u4e00\u4e2a\u8fdb\u7a0b\u4e5f\u4e0d\u4f1a\u88ab\u5220
        e.digestStore.data = e.digestStore.data.copy(notes = listOf(DigestNote("d9", "com.shop", 20_000L, e.now(), e.now(), 1, text = "\u65b0\u7684\u4e00\u53e5", madeAtMs = e.now())))
        val again = restarted(e)
        again.open()
        assertEquals(listOf("d9"), again.digestNotes.value.map { it.id })
    }

    // \u6ca1\u6709\u53ef\u5220\u7684\u5c31\u4e0d\u8bb0\u3001\u4e0d\u5b58:\u542f\u52a8\u65f6\u628a\u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u7981\u7528\u7684 App \u6574\u4efd\u518d\u6e05\u4e00\u904d,\u4e0d\u8be5\u6bcf\u6b21\u90fd\u5199\u504f\u597d\u3001\u5199\u6587\u4ef6
    @Test fun forgettingAppsWithNothingStoredWritesNothing() = runTest {
        val e = Env(this)
        seedDigests(e)
        val writes = e.purges.writes
        val attempts = e.digestStore.saveAttempts
        e.runner.forgetApps(setOf("com.blocked", "com.other"))
        assertEquals(writes, e.purges.writes)
        assertEquals(attempts, e.digestStore.saveAttempts)
    }

    // \u5355\u5220\u4e00\u4e2a\u8bdd\u9898\u3001\u4e00\u4e2a\u8054\u7cfb\u4eba:\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u53c8\u6ca1\u4e86,\u4e0b\u6b21\u542f\u52a8\u4e0d\u80fd\u56de\u6765;\u8bdd\u9898\u7684\u540d\u5b57\u7167\u6837\u8bb0\u8fdb\u300c\u4e0d\u518d\u5b66\u300d
    @Test fun singleTopicAndContactDeletesSurviveAFailedSaveAndARestart() = runTest {
        val e = Env(this)
        e.store.data = seededTopics()
        e.contacts.data = seededContacts()
        e.runner.open()
        val topic = e.runner.topics.value.first()
        val contact = e.runner.contactsView.value.contacts.first()
        e.store.failSave = true
        e.contacts.failSave = true
        e.runner.deleteTopic(topic.id)
        e.runner.deleteContact(contact.id)
        assertEquals(setOf(":topic:${topic.id}"), e.purges.topicPurges)
        assertEquals(setOf(":contact:${contact.id}"), e.purges.contactPurges)
        assertTrue(e.store.data.topics.any { it.id == topic.id })
        assertTrue(e.contacts.data.contacts.any { it.id == contact.id })

        e.store.failSave = false
        e.contacts.failSave = false
        val again = restarted(e)
        again.open()
        assertTrue(again.topics.value.none { it.id == topic.id })
        assertTrue(again.contactsView.value.contacts.none { it.id == contact.id })
        assertTrue(e.store.data.topics.none { it.id == topic.id })
        assertTrue(e.contacts.data.contacts.none { it.id == contact.id })
        assertEquals(1, e.store.data.blocked.size)
        assertEquals(1, e.contacts.data.blocked.size)
        assertEquals(emptySet<String>(), e.purges.topicPurges)
        assertEquals(emptySet<String>(), e.purges.contactPurges)
        // \u522b\u7684\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u90fd\u8fd8\u5728
        assertEquals(seededTopics().topics.size - 1, e.store.data.topics.size)
    }

    // ---- \u5206\u6bb5\u5f52\u7eb3\u7684\u53e5\u5b50\u6ca1\u5b58\u4e0a:\u539f\u6587\u4e0d\u80fd\u5148\u6807\u6210\u300c\u505a\u8fc7\u4e86\u300d ----

    // \u53e5\u5b50\u6ca1\u5b58\u4e0a\u65f6,\u539f\u6587\u7167\u6837\u6392\u7740\u961f(\u6807\u6210\u300c\u505a\u8fc7\u4e86\u300d\u5e76\u5b58\u4e0b\u53bb\u7684\u8bdd:\u91cd\u542f\u540e\u53e5\u5b50\u6ca1\u6709\u3001\u539f\u6587\u4e5f\u4e0d\u518d\u5f52\u7eb3,\u8fd9\u4e00\u6279\u5c31\u4e22\u4e86);
    // \u5185\u5b58\u91cc\u7684\u53e5\u5b50\u9000\u56de\u53bb;\u4e00\u76f4\u5b58\u4e0d\u4e0a\u5c31\u4e0d\u518d\u53d1\u8bf7\u6c42;\u5b58\u5f97\u4e0a\u4e86\u518d\u5f52\u7eb3\u4e00\u6b21,\u8fd9\u56de\u7559\u5f97\u4f4f
    @Test fun notesAreNotMarkedDoneUntilTheyAreSaved() = runTest {
        val e = Env(this)
        e.digest = true
        // \u8bf7\u6c42\u56de\u6765\u7684\u90a3\u4e00\u523b\u5b58\u76d8\u5f00\u59cb\u51fa\u9519
        e.model.notesReply = { e.digestStore.failSave = true; oneNote }
        fun notesCalls() = e.model.kinds.count { it == "notes" }

        e.post(count = LearnTuning.NOTES_DUE_COUNT)
        assertEquals(1, notesCalls())
        // \u6587\u4ef6\u91cc\u6ca1\u6709\u53e5\u5b50;\u539f\u6587\u4e00\u6761\u90fd\u6ca1\u6807\u6210\u505a\u8fc7;\u5185\u5b58\u91cc\u4e5f\u6ca1\u7559\u4e0b\u8fd9\u4e00\u6279\u7684\u53e5\u5b50
        assertTrue(e.digestStore.data.notes.isEmpty())
        assertEquals(0, e.journal.data!!.entries.count { it.noted })
        assertTrue(e.runner.digestNotes.value.isEmpty())
        assertEquals(LearnTuning.NOTES_DUE_COUNT, e.runner.state.value.journal)

        // \u4e00\u76f4\u5b58\u4e0d\u4e0a:\u505c\u7740\u7684\u90a3\u4e00\u9635\u8fc7\u4e86\u4e5f\u4e0d\u518d\u53d1(\u5148\u8865\u5b58,\u5b58\u4e0d\u4e0a\u5c31\u4e0d\u53d1)
        wait(LearnTuning.FAILURE_HOLD_MS.last() + 1)
        e.runner.poke()
        runCurrent()
        wait(LearnTuning.NOTES_DUE_AGE_MS)
        e.runner.poke()
        runCurrent()
        assertEquals(1, notesCalls())
        assertEquals(LearnStatus.StoreUnavailable, e.runner.state.value.status)
        assertEquals(0, e.journal.data!!.entries.count { it.noted })

        // \u5b58\u5f97\u4e0a\u4e86:\u628a\u8fd9\u4e00\u6279\u5f52\u7eb3\u4e00\u6b21,\u8fd9\u56de\u53e5\u5b50\u548c\u300c\u505a\u8fc7\u4e86\u300d\u90fd\u843d\u4e86\u76d8
        e.model.notesReply = { oneNote }
        e.digestStore.failSave = false
        e.runner.poke()
        runCurrent()
        assertEquals(2, notesCalls())
        assertEquals(listOf("\u4e70\u7684\u4e1c\u897f\u53d1\u8d27\u4e86"), e.digestStore.data.notes.map { it.text })
        assertEquals(LearnTuning.NOTES_DUE_COUNT, e.journal.data!!.entries.count { it.noted })
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b:\u53e5\u5b50\u5728,\u8fd9\u4e00\u6279\u539f\u6587\u4e0d\u518d\u6392\u961f
        val again = restarted(e)
        again.open()
        assertEquals(1, again.digestNotes.value.size)
    }

    // \u5f52\u7eb3\u90a3\u4efd\u6709\u6ca1\u5b58\u4e0a\u7684\u5220\u9664\u65f6,\u4e0d\u53d1\u5206\u6bb5\u5f52\u7eb3\u7684\u8bf7\u6c42(\u7ed3\u679c\u7559\u4e0d\u4f4f);\u5b58\u5f97\u4e0a\u4e86,\u5148\u628a\u90a3\u6b21\u5220\u9664\u843d\u76d8,\u518d\u53d1
    @Test fun noNotesRequestWhileADeleteIsStillUnsaved() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        val at = e.now()
        e.digestStore.data = DigestData(notes = listOf(DigestNote("old", "com.gone", 20_000L, at, at, 1, text = "\u8981\u6e05\u6389\u7684 App \u7684\u4e00\u53e5", madeAtMs = at)))
        e.runner.open()
        e.digestStore.failSave = true
        e.runner.clearApp("com.gone")
        assertEquals(setOf("com.gone"), e.purges.digestPurges)
        e.post(count = LearnTuning.NOTES_DUE_COUNT)
        assertEquals(0, e.model.kinds.count { it == "notes" })
        assertEquals(LearnStatus.StoreUnavailable, e.runner.state.value.status)
        assertEquals(setOf("com.gone"), e.purges.digestPurges)
        e.digestStore.failSave = false
        e.runner.poke()
        runCurrent()
        assertEquals(1, e.model.kinds.count { it == "notes" })
        assertEquals(emptySet<String>(), e.purges.digestPurges)
        assertEquals(listOf("com.shop"), e.digestStore.data.notes.map { it.packageName })
    }

    // \u5f53\u65e5\u5f52\u7eb3\u7684\u7ed3\u679c\u6ca1\u5b58\u4e0a:\u4e0d\u91cd\u53d1\u8bf7\u6c42,\u4e0b\u4e00\u6b21\u6709\u4e8b\u65f6\u5148\u8865\u5b58
    @Test fun aDayDigestThatCouldNotBeSavedIsWrittenLaterWithoutAskingAgain() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u4eca\u5929\u7684\u4e00\u53e5"}]}""" }
        e.post(count = LearnTuning.NOTES_DUE_COUNT)
        assertEquals(1, e.digestStore.data.notes.size)
        e.digestStore.failSave = true
        e.runner.digestToday()
        runCurrent()
        assertEquals(1, e.model.kinds.count { it == "day" })
        assertTrue(e.digestStore.data.days.isEmpty())
        assertEquals(1, e.runner.digestDays.value.size)
        // \u5b58\u5f97\u4e0a\u4e86:\u4e0b\u4e00\u6b21\u6709\u4e8b(\u54ea\u6015\u6ca1\u6709\u5f52\u7eb3\u8981\u505a)\u5c31\u8865\u5b58\u4e0a,\u4e0d\u518d\u95ee\u6a21\u578b
        e.digestStore.failSave = false
        e.runner.poke()
        runCurrent()
        assertEquals(listOf("\u4eca\u5929\u7684\u4e00\u53e5"), e.digestStore.data.days.single().lines.map { it.text })
        assertEquals(1, e.model.kinds.count { it == "day" })
    }

    // \u5206\u6bb5\u5f52\u7eb3\u7684\u8bf7\u6c42\u5728\u9014\u65f6,\u7528\u6237\u6e05\u6389\u4e86\u53e6\u4e00\u4e2a App \u7684\u3001\u504f\u504f\u6ca1\u5b58\u4e0a;\u968f\u540e\u53e5\u5b50\u4e5f\u6ca1\u5b58\u4e0a\u8981\u9000\u56de\u53bb:
    // \u9000\u56de\u53bb\u7684\u662f\u300c\u6e05\u6389\u4e4b\u540e\u300d\u7684\u6837\u5b50,\u90a3\u6b21\u6e05\u9664\u7167\u6837\u8bb0\u7740\u3001\u7167\u6837\u4f5c\u6570
    @Test fun backingOutNotesKeepsADeleteMadeWhileTheRequestWasInFlight() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        val at = e.now()
        e.digestStore.data = DigestData(notes = listOf(DigestNote("old", "com.gone", 20_000L, at, at, 1, text = "\u8981\u6e05\u6389\u7684 App \u7684\u4e00\u53e5", madeAtMs = at)))
        e.runner.open()
        e.model.gate = CompletableDeferred()
        e.post(count = LearnTuning.NOTES_DUE_COUNT)
        // \u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279\u5148\u53d1;\u653e\u5b83\u8fc7\u53bb,\u8ba9\u5206\u6bb5\u5f52\u7eb3\u7684\u8bf7\u6c42\u505c\u5728\u9014\u4e2d
        while (e.model.kinds.lastOrNull() != "notes") {
            e.model.gate!!.complete(Unit)
            e.model.gate = CompletableDeferred()
            runCurrent()
        }
        assertTrue(e.runner.requestActive)
        e.digestStore.failSave = true
        e.runner.clearApp("com.gone")
        assertTrue(e.runner.requestActive)
        assertEquals(setOf("com.gone"), e.purges.digestPurges)
        e.model.gate!!.complete(Unit)
        e.model.gate = null
        runCurrent()
        // \u53e5\u5b50\u6ca1\u7559\u4e0b,\u6e05\u6389\u7684\u4e5f\u6ca1\u56de\u6765,\u90a3\u6b21\u6e05\u9664\u8fd8\u8bb0\u7740
        assertTrue(e.runner.digestNotes.value.isEmpty())
        assertEquals(setOf("com.gone"), e.purges.digestPurges)
        assertEquals(0, e.journal.data!!.entries.count { it.noted })
        assertEquals(listOf("old"), e.digestStore.data.notes.map { it.id })
        // \u5b58\u5f97\u4e0a\u4e86:\u6e05\u9664\u843d\u76d8,\u518d\u628a\u90a3\u4e00\u6279\u5f52\u7eb3\u4e00\u6b21
        e.digestStore.failSave = false
        wait(LearnTuning.FAILURE_HOLD_MS.last() + 1)
        e.runner.poke()
        runCurrent()
        assertEquals(emptySet<String>(), e.purges.digestPurges)
        assertEquals(listOf("com.shop"), e.digestStore.data.notes.map { it.packageName })
    }

    // ---- \u7559\u5b58\u671f:\u5230\u671f\u7684\u6309\u671f\u4ece\u6587\u4ef6\u91cc\u53bb\u6389,\u8bfb\u7684\u4eba\u4e5f\u62ff\u4e0d\u5230 ----

    // \u901a\u77e5\u539f\u6587:\u8bfb\u8fdb\u6765\u65f6\u5c31\u6709\u8fc7\u671f\u7684,\u5185\u5b58\u91cc\u5f53\u573a\u53bb\u6389\u4e86——\u6587\u4ef6\u91cc\u4e5f\u5f97\u53bb\u6389(\u7b49\u522b\u7684\u6539\u52a8\u987a\u5e26\u5b58\u7684\u8bdd,\u53ef\u80fd\u4e00\u76f4\u7b49\u4e0d\u5230)
    @Test fun expiredRawTextIsRemovedFromTheFileAsSoonAsItIsLoaded() = runTest {
        val e = Env(this)
        e.digest = true
        val old = e.now() - NoticeJournal.KEEP_MS - 1
        e.journal.data = NoticeJournalData(sinceMs = old, entries = listOf(
            NoticeEntry("com.shop", old, "Title", text = "\u8fc7\u671f\u7684\u539f\u6587"),
            NoticeEntry("com.shop", e.now() - 1_000, "Title", text = "\u8fd8\u65b0\u7684\u539f\u6587"),
        ))
        val saves = e.journal.saves
        e.runner.poke()
        runCurrent()
        assertEquals(listOf("\u8fd8\u65b0\u7684\u539f\u6587"), e.journal.texts)
        assertEquals(saves + 1, e.journal.saves)
        // \u6ca1\u6709\u8fc7\u671f\u7684\u5c31\u4e0d\u4e3a\u8fd9\u4e2a\u591a\u5b58\u4e00\u6b21(\u6362\u4e00\u4e2a\u8fdb\u7a0b,\u8ba9\u5b83\u628a\u539f\u6587\u8bfb\u8fdb\u6765)
        val again = restarted(e)
        val view = again.notices(e.now() - LearnTuning.DAY_MS, e.now() + 1, LearnLevel.Aggressive) { SourceTier.High }!!
        assertEquals(listOf("\u8fd8\u65b0\u7684\u539f\u6587"), view.entries.map { it.text })
        assertEquals(saves + 1, e.journal.saves)
    }

    // \u5404\u7ea7\u5f52\u7eb3:\u4efb\u52a1\u6765\u8bfb\u7684\u65f6\u5019,\u8fc7\u4e86\u7559\u5b58\u671f\u7684\u4e0d\u7ed9,\u6587\u4ef6\u91cc\u4e5f\u53bb\u6389——\u4e0d\u7528\u7b49\u7528\u6237\u6253\u5f00\u9875\u9762
    @Test fun expiredDigestsAreNeitherGivenToTasksNorKept() = runTest {
        val today = 20_000L
        fun line(text: String) = listOf(DigestLine(text, apps = listOf("com.shop")))
        val at = start
        val data = DigestData(
            notes = listOf(
                DigestNote("gone", "com.shop", today - LearnTuning.NOTES_KEEP_DAYS - 1, at - 9 * LearnTuning.DAY_MS, at - 9 * LearnTuning.DAY_MS, 1, text = "\u8fc7\u671f\u7684\u4e00\u53e5", madeAtMs = at),
                DigestNote("kept", "com.shop", today, at, at, 1, text = "\u4eca\u5929\u7684\u4e00\u53e5", madeAtMs = at),
            ),
            days = listOf(DayDigest(today - LearnTuning.DAYS_KEEP - 1, 1, line("\u8fc7\u671f\u7684\u4e00\u5929")), DayDigest(today - 1, 1, line("\u6628\u5929"))),
            weeks = listOf(
                SpanDigest(today - LearnTuning.WEEKS_KEEP_DAYS - 7, 1, line("\u8fc7\u671f\u7684\u4e00\u5468")),
                SpanDigest(DigestPool.weekOf(today) - 7, 1, line("\u4e0a\u5468")),
            ),
            months = listOf(
                SpanDigest(today - LearnTuning.MONTHS_KEEP_DAYS - 31, 1, line("\u8fc7\u671f\u7684\u4e00\u4e2a\u6708")),
                SpanDigest(DigestPool.monthOf(DigestPool.monthOf(today) - 1), 1, line("\u4e0a\u4e2a\u6708")),
            ),
        )
        val tier: (String) -> SourceTier = { SourceTier.High }
        // \u4e09\u6761\u8bfb\u7684\u8def,\u5404\u81ea\u4ece\u4e00\u4efd\u6ca1\u6e05\u8fc7\u7684\u6587\u4ef6\u5f00\u59cb
        run {
            val e = Env(this); e.digest = true; e.digestStore.data = data
            val days = e.runner.digests(DigestLevel.Day, LearnLevel.Balanced, tier)!!
            assertEquals(listOf("\u6628\u5929"), days.digests.flatMap { d -> d.lines.map { it.text } })
            assertEquals(listOf("\u4e0a\u5468"), e.runner.digests(DigestLevel.Week, LearnLevel.Balanced, tier)!!.digests.flatMap { d -> d.lines.map { it.text } })
            assertEquals(listOf("\u4e0a\u4e2a\u6708"), e.runner.digests(DigestLevel.Month, LearnLevel.Balanced, tier)!!.digests.flatMap { d -> d.lines.map { it.text } })
            // \u6587\u4ef6\u91cc\u4e5f\u53bb\u6389\u4e86
            assertEquals(listOf("kept"), e.digestStore.data.notes.map { it.id })
            assertEquals(listOf(today - 1), e.digestStore.data.days.map { it.day })
            assertEquals(1, e.digestStore.data.weeks.size)
            assertEquals(1, e.digestStore.data.months.size)
        }
        run {
            val e = Env(this); e.digest = true; e.digestStore.data = data
            e.journal.data = NoticeJournalData(sinceMs = start, entries = emptyList())
            val view = e.runner.notices(start - 30 * LearnTuning.DAY_MS, start + LearnTuning.DAY_MS, LearnLevel.Balanced, tier)!!
            assertEquals(listOf("\u4eca\u5929\u7684\u4e00\u53e5"), view.notes.map { it.text })
            assertEquals(listOf("kept"), e.digestStore.data.notes.map { it.id })
        }
        run {
            val e = Env(this); e.digest = true; e.digestStore.data = data
            val carried = e.runner.observed(LearnLevel.Balanced, tier)!!
            assertTrue("\u6628\u5929" in carried)
            for (no in listOf("\u8fc7\u671f\u7684\u4e00\u5929", "\u8fc7\u671f\u7684\u4e00\u5468", "\u8fc7\u671f\u7684\u4e00\u4e2a\u6708")) assertFalse(no, no in carried)
            assertEquals(listOf(today - 1), e.digestStore.data.days.map { it.day })
        }
        // \u6ca1\u4eba\u8bfb\u4e5f\u4e00\u6837:\u5e73\u5e38\u6709\u4e8b\u770b\u4e00\u904d\u65f6\u5c31\u6e05
        run {
            val e = Env(this); e.digest = true; e.digestStore.data = data
            e.post()
            assertEquals(listOf("kept"), e.digestStore.data.notes.map { it.id })
            assertEquals(listOf(today - 1), e.digestStore.data.days.map { it.day })
            assertEquals(1, e.digestStore.data.weeks.size)
            assertEquals(1, e.digestStore.data.months.size)
        }
        // \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740(\u4e1c\u897f\u8fd8\u7559\u7740,\u671f\u9650\u7167\u7b97):\u5df2\u7ecf\u8bfb\u8fdb\u6765\u7684\u90a3\u4efd\u7167\u6837\u6e05
        run {
            val e = Env(this); e.digest = false
            e.digestStore.data = DigestData(days = listOf(DayDigest(today - LearnTuning.DAYS_KEEP + 1, 1, line("\u5feb\u5230\u671f\u7684\u4e00\u5929")), DayDigest(today - 1, 1, line("\u6628\u5929"))))
            e.runner.open()
            assertEquals(2, e.runner.digestDays.value.size)
            wait(3 * LearnTuning.DAY_MS)
            e.post()
            assertEquals(listOf(today - 1), e.digestStore.data.days.map { it.day })
        }
    }

    // \u4f1a\u8bdd\u6837\u5f0f\u7684\u901a\u77e5:\u6b63\u6587\u662f\u7a7a\u7684,\u8bdd\u5728\u6d88\u606f\u5217\u8868\u91cc——\u5f52\u7eb3\u7684\u8bf7\u6c42\u91cc\u8981\u6709\u8fd9\u56de\u624d\u89c1\u5230\u7684\u90a3\u51e0\u6761
    @Test fun newMessagesReachTheLearningRequest() = runTest {
        val e = Env(this)
        repeat(LearnTuning.DUE_COUNT) { i ->
            val said = NoticeMessage("Alice", "\u7b2c ${i + 1} \u53e5:\u660e\u5929\u4e09\u70b9\u5f00\u4f1a", e.now())
            e.runner.capture(NoticeRecord("chat$i", "com.chat", e.now(), "Alice", "", messages = listOf(said), conversation = true), listOf(said))
        }
        runCurrent()
        assertEquals(1, e.model.calls.size)
        val input = e.model.input(0)
        assertTrue("Alice: \u7b2c 1 \u53e5:\u660e\u5929\u4e09\u70b9\u5f00\u4f1a" in input)
        assertTrue("\u7b2c ${LearnTuning.DUE_COUNT} \u53e5" in input)
    }

    // ---- \u5728\u53d1\u7684\u8bf7\u6c42\u4e0d\u8be5\u88ab\u65e0\u5173\u7684\u4e8b\u53d6\u6d88 ----

    // \u4e0a\u4e00\u6b21\u770b\u5b88\u65f6\u5728\u53d1\u7684\u662f\u67d0\u4e2a App \u7684\u5206\u6bb5\u5f52\u7eb3;\u770b\u5b88\u505c\u4e86\u53c8\u5f00,\u8fd9\u4e00\u6b21\u5728\u53d1\u7684\u662f\u522b\u7684 App \u7684\u5f52\u7eb3\u8bdd\u9898\u3002
    // \u8fd9\u65f6\u524d\u4e00\u4e2a App \u4e0d\u518d\u5f52\u7eb3\u4e86:\u4e0d\u80fd\u51ed\u4e0a\u4e00\u6b21\u7559\u4e0b\u7684\u300c\u5728\u53d1\u7684\u662f\u5b83\u7684\u300d\u628a\u73b0\u5728\u8fd9\u4e2a\u8bf7\u6c42\u53d6\u6d88\u6389
    @Test fun aRequestLeftFromAnEarlierWatchDoesNotCancelALaterOne() = runTest {
        val model = Fake().also { it.gate = CompletableDeferred() }
        val busy = MutableStateFlow(false)
        val journal = MemJournal().also {
            it.data = NoticeJournalData(sinceMs = start, entries = (1..LearnTuning.NOTES_DUE_COUNT).map { i -> NoticeEntry("com.old.notes", start + i, "t", text = "text $i") })
        }
        var oldAppEligible = true
        val locked = MutableStateFlow(false)
        val runner = LearnRunner(
            TriageHooks(target = { target }, model = { TargetedModel(target, model) }, tokensToday = { 0 }, callsToday = { 0 },
                usageVersion = { MutableStateFlow(0L) }, busy = busy),
            on = { true }, consent = { TriageConsent.of(target) }, budgetLimit = { ProactiveBudget.DEFAULT_DAILY_LIMIT },
            language = { "English" }, eligible = { it != "com.old.notes" || oldAppEligible }, sensitive = { false },
            store = MemStore(), digest = { true }, journalStore = journal, digestStore = MemDigest(),
            clock = { start + testScheduler.currentTime }, zone = { ZoneOffset.UTC },
        )
        val first = backgroundScope.launch { runner.watch(locked) { locked.value } }
        runCurrent()
        assertEquals(listOf("notes"), model.kinds)
        first.cancel()
        runCurrent()
        // \u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u91cd\u65b0\u5f00\u59cb\u770b\u5b88,\u6512\u591f\u4e00\u6279;\u4efb\u52a1\u8dd1\u5b8c,\u53d1\u7684\u662f\u5f52\u7eb3\u8bdd\u9898\u7684\u8bf7\u6c42
        busy.value = true
        backgroundScope.launch { runner.watch(locked) { locked.value } }
        runCurrent()
        repeat(LearnTuning.DUE_COUNT) { i -> runner.capture(NoticeRecord("k$i", "com.shop", start + testScheduler.currentTime, "title $i", "text $i")) }
        runCurrent()
        busy.value = false
        runCurrent()
        assertEquals(listOf("notes", "learn"), model.kinds)
        assertTrue(runner.requestActive)
        val cancelled = model.cancelled
        oldAppEligible = false
        runner.poke()
        runCurrent()
        assertTrue(runner.requestActive)
        assertEquals(cancelled, model.cancelled)
        assertEquals(listOf("notes", "learn"), model.kinds)
    }

    // \u770b\u4e00\u904d\u65f6\u8bfb\u914d\u7f6e\u51fa\u4e86\u4e00\u6b21\u9519:\u5728\u53d1\u7684\u8bf7\u6c42\u4e0d\u52a8,\u53ea\u662f\u8fd9\u4e00\u56de\u4e0d\u53d1\u65b0\u7684
    @Test fun aFailedConfigurationReadLeavesTheRequestInFlightAlone() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.post(count = LearnTuning.DUE_COUNT)
        assertTrue(e.runner.requestActive)
        val real = e.effective
        e.targetFails = true
        e.runner.poke()
        runCurrent()
        assertTrue(e.runner.requestActive)
        assertEquals(0, e.model.cancelled)
        assertEquals(LearnStatus.Sending, e.runner.state.value.status)
        e.targetFails = false
        e.effective = real
        e.model.reply = { newTopic("n1") }
        e.model.gate!!.complete(Unit)
        e.model.gate = null
        runCurrent()
        assertEquals(1, e.model.calls.size)
        assertEquals(listOf("Hiking"), e.store.data.topics.map { it.label })
    }

    // \u9501\u5c4f\u72b6\u6001\u8bfb\u4e0d\u51fa\u6765\u7684\u65f6\u5019\u4e0d\u80fd\u7559\u7740\u8bf7\u6c42:\u9501\u5c4f\u4e0d\u53d1\u662f\u786c\u89c4\u77e9,\u4e0d\u77e5\u9053\u9501\u6ca1\u9501\u5c31\u5f53\u9501\u4e86\u3002\u8fd9\u4e00\u6279\u7559\u7740
    @Test fun aFailedLockReadStopsTheRequest() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.post(count = LearnTuning.DUE_COUNT)
        assertTrue(e.runner.requestActive)
        e.lockReadFails = true
        e.runner.poke()
        runCurrent()
        assertFalse(e.runner.requestActive)
        assertEquals(1, e.model.cancelled)
        assertEquals(LearnTuning.DUE_COUNT, e.runner.state.value.pending)
    }

    // \u5220\u6389\u4eca\u5929\u7684\u5f53\u65e5\u5f52\u7eb3:\u9875\u9762\u8981\u8bf4\u5f97\u51fa\u300c\u5220\u6389\u4e86,\u4e0d\u4f1a\u518d\u81ea\u52a8\u505a\u300d(\u4e0d\u662f\u300c\u8fd8\u6ca1\u6709,\u8fc7\u5b8c\u8fd9\u4e00\u5929\u4f1a\u81ea\u52a8\u5f52\u7eb3\u300d);
    // \u7528\u6237\u53c8\u70b9\u4e86\u300c\u5f52\u7eb3\u5230\u73b0\u5728\u300d\u505a\u56de\u6765\u4e4b\u540e,\u5c31\u4e0d\u518d\u7b97\u5220\u6389\u7684
    @Test fun aDeletedDayIsReportedAsDeleted() = runTest {
        val e = Env(this)
        e.digest = true
        e.model.notesReply = { oneNote }
        e.model.dayReply = { """{"lines":[{"ids":["s1"],"text":"\u4eca\u5929\u7684\u4e00\u53e5"}]}""" }
        e.post(count = LearnTuning.NOTES_DUE_COUNT)
        e.runner.digestToday()
        runCurrent()
        assertEquals(listOf(20_000L), e.runner.digestDays.value.map { it.day })
        assertTrue(e.runner.digestRemovedDays.value.isEmpty())
        e.runner.deleteDay(20_000)
        assertTrue(e.runner.digestDays.value.isEmpty())
        assertEquals(setOf(20_000L), e.runner.digestRemovedDays.value)
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b\u4e5f\u8bf4\u5f97\u51fa\u6765
        val again = restarted(e)
        again.open()
        assertEquals(setOf(20_000L), again.digestRemovedDays.value)
        e.runner.digestToday()
        runCurrent()
        assertEquals(listOf(20_000L), e.runner.digestDays.value.map { it.day })
        assertTrue(e.runner.digestRemovedDays.value.isEmpty())
    }
}
