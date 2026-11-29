package com.orbit.assistant.proactive

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.proactive.NoticeInbox
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.TargetedModel
import com.orbit.assistant.core.proactive.TriageConsent
import com.orbit.assistant.core.proactive.TriageDecision
import com.orbit.assistant.core.proactive.TriageMark
import com.orbit.assistant.core.proactive.TriagePlanner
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
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TriageRunnerTest {
    /** \u6bcf\u6b21\u8c03\u7528\u90fd\u7b49\u6d4b\u8bd5\u653e\u884c([release]),\u6216\u76f4\u63a5\u6309 [reply] \u56de\u3002 */
    private class Fake(var reply: () -> String = { "" }) : ChatModel {
        override val capabilities = Capabilities(toolCalls = false, vision = false, contextTokens = 8_000, reasoning = false)
        val calls = mutableListOf<List<Message>>()
        val tools = mutableListOf<List<ToolSpec>>()
        var gate: CompletableDeferred<Unit>? = null
        var cancelled = 0
        /** \u8bbe\u4e86\u5c31\u6bcf\u6b21\u8c03\u7528\u90fd\u629b\u5b83(\u8fde\u4e0d\u4e0a\u6a21\u578b\u4e4b\u7c7b)\u3002 */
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
            return ModelReply(listOf(Part.Text(reply())), StopReason.EndTurn, null)
        }
        fun packages() = calls.map { m -> Regex("App package: (\\S+)").find((m.single().parts.single() as Part.Text).text)!!.groupValues[1] }
    }

    private val target = TriageTarget("p1", "Provider", "m1")

    private inner class Env(scope: TestScope) {
        val inbox = NoticeInbox(clock = { scope.testScheduler.currentTime }, zone = { ZoneOffset.UTC })
        val locked = MutableStateFlow(false)
        val busy = MutableStateFlow(false)
        var on = true
        var consent: TriageConsent? = TriageConsent.of(target)
        var effective: TriageTarget? = target
        /** \u5efa\u6a21\u578b\u90a3\u4e00\u6b21\u8bfb\u5230\u7684\u76ee\u6807(null \u65f6\u540c [effective]):\u6a21\u62df\u4e24\u6b21\u8bfb\u914d\u7f6e\u4e4b\u95f4\u88ab\u6539\u4e86\u3002 */
        var built: TriageTarget? = null
        val model = Fake()
        var tokens = 0L
        var calls = 0L
        var limit = ProactiveBudget.DEFAULT_DAILY_LIMIT
        var models = 0
        var modelError: Exception? = null
        /** \u8bfb\u300c\u73b0\u5728\u914d\u7684\u662f\u54ea\u4e2a\u6a21\u578b\u300d\u8fd9\u4e00\u6b65\u51fa\u9519(\u914d\u7f6e\u4e00\u65f6\u8bfb\u4e0d\u51fa\u6765)\u3002 */
        var targetError: Exception? = null
        /** \u8bfb\u9501\u5c4f\u72b6\u6001\u8fd9\u4e00\u6b65\u51fa\u9519\u3002 */
        var lockReadFails = false
        val runner = TriageRunner(
            inbox,
            TriageHooks(
                target = { targetError?.let { throw it }; effective },
                model = { call ->
                    models++
                    assertEquals("\u5224\u5b9a\u5efa\u6a21\u578b\u65f6\u8bf4\u7684\u662f\u5224\u5b9a", com.orbit.assistant.core.proactive.ProactiveCall.Triage, call)
                    modelError?.let { throw it }
                    (built ?: effective)?.let { TargetedModel(it, model) }
                },
                tokensToday = { tokens }, callsToday = { calls },
                usageVersion = { MutableStateFlow(0L) }, busy = busy,
            ),
            on = { on }, consent = { consent }, budgetLimit = { limit },
            language = { "English" }, clock = { scope.testScheduler.currentTime },
            planner = TriagePlanner(zone = { ZoneOffset.UTC }),
        )

        private var watching: kotlinx.coroutines.Job? = null
        private val scope0 = scope

        /** \u505c\u4e0b\u770b\u5b88\u518d\u5f00\u59cb(\u5f00\u5173\u5173\u4e86\u53c8\u5f00\u3001\u56de\u5230\u524d\u53f0)\u3002 */
        fun restart() {
            watching?.cancel()
            scope0.runCurrent()
            watching = scope0.backgroundScope.launch { runner.watch(locked) { if (lockReadFails) throw IllegalStateException("lock state unavailable"); locked.value } }
            scope0.runCurrent()
        }

        init {
            restart()
        }

        fun post(key: String, pkg: String = "com.chat", at: Long = 1) {
            inbox.add(NoticeRecord(key, pkg, at, "title $key", "text $key"))
        }
    }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun ok(vararg ids: String) =
        """{"items":[${ids.joinToString(",") { """{"id":"$it","decision":"remember","reason":"r"}""" }}]}"""

    @Test fun batchIsSentAfterTheWindowWithNoTools() = runTest {
        val e = Env(this)
        e.model.reply = { ok("n1", "n2") }
        e.post("a"); e.post("b", at = 2)
        runCurrent()
        assertEquals(TriageStatus.Waiting, e.runner.state.value.status)
        assertTrue(e.runner.timerActive)
        wait(TriagePlanner.WINDOW_MS - 1)
        assertTrue(e.model.calls.isEmpty())
        wait(1)
        assertEquals(1, e.model.calls.size)
        assertTrue(e.model.tools.single().isEmpty())
        val marks = e.runner.state.value.marks
        assertEquals(TriageDecision.Remember, (marks.getValue("a") as TriageMark.Done).verdict.decision)
        assertEquals(TriageStatus.Idle, e.runner.state.value.status)
        assertFalse(e.runner.timerActive)
        // \u6ca1\u65b0\u4e1c\u897f\u5c31\u4e0d\u518d\u53d1
        wait(3_600_000)
        assertEquals(1, e.model.calls.size)
    }

    @Test fun lockedHasNoTimerAndSendsNothing() = runTest {
        val e = Env(this)
        e.locked.value = true
        runCurrent()
        e.post("a")
        runCurrent()
        assertEquals(TriageStatus.Locked, e.runner.state.value.status)
        assertFalse(e.runner.timerActive)
        wait(24 * 3_600_000L)
        assertTrue(e.model.calls.isEmpty())
        assertEquals(0, e.models)
        // \u89e3\u9501\u540e\u624d\u53d1(\u65e9\u5df2\u8fc7\u4e86\u51d1\u6279\u7684\u65f6\u95f4,\u9a6c\u4e0a\u53d1)
        e.locked.value = false
        runCurrent()
        assertEquals(1, e.model.calls.size)
    }

    @Test fun lockCancelsTheTimer() = runTest {
        val e = Env(this)
        e.post("a")
        runCurrent()
        assertTrue(e.runner.timerActive)
        e.locked.value = true
        runCurrent()
        assertFalse("\u4e00\u9501\u5c4f\u5c31\u53d6\u6d88\u8ba1\u65f6", e.runner.timerActive)
        wait(TriagePlanner.WINDOW_MS * 10)
        assertTrue(e.model.calls.isEmpty())
    }

    @Test fun lockDuringRequestCancelsItAndKeepsItemsPending() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertTrue(e.runner.requestActive)
        assertEquals(TriageStatus.Sending, e.runner.state.value.status)
        e.locked.value = true
        runCurrent()
        assertEquals(1, e.model.cancelled)
        assertFalse(e.runner.requestActive)
        val s = e.runner.state.value
        assertEquals(TriageStatus.Locked, s.status)
        assertEquals("\u7167\u65e7\u5f85\u5224\u5b9a,\u4e0d\u7b97\u5931\u8d25", 1, s.counts.pending)
        assertEquals(0, s.counts.failed)
        assertNull(s.marks["a"])
        // \u89e3\u9501\u540e\u518d\u53d1\u4e00\u6b21
        e.model.gate = null
        e.model.reply = { ok("n1") }
        e.locked.value = false
        runCurrent()
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
    }

    // \u9501\u5c4f\u53d6\u6d88\u4e86\u8bf7\u6c42,\u6a21\u578b\u5374\u4e0d\u7406\u53d6\u6d88\u3001\u665a\u4e9b\u65f6\u5019\u624d\u56de\u6765;\u8fd9\u671f\u95f4\u89e3\u9501\u540e\u65b0\u7684\u4e00\u6279\u5df2\u7ecf\u5728\u53d1:\u665a\u56de\u6765\u7684\u90a3\u6b21\u4ec0\u4e48\u90fd\u4e0d\u80fd\u52a8
    @Test fun staleRequestReturningLateDoesNotTouchTheNewerBatch() = runTest {
        val e = Env(this)
        e.model.reply = { ok("n1") }
        val late = CompletableDeferred<Unit>()
        e.model.late = late
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertTrue(e.runner.requestActive)
        e.locked.value = true
        runCurrent()
        assertFalse(e.runner.requestActive)
        e.model.gate = CompletableDeferred()
        e.locked.value = false
        runCurrent()
        assertEquals(2, e.model.calls.size)
        assertTrue(e.runner.requestActive)
        // \u7b2c\u4e00\u6b21\u8bf7\u6c42\u8fd9\u65f6\u624d\u56de\u6765(\u6309\u300c\u9884\u7b97\u7528\u5b8c\u300d)
        late.complete(Unit)
        runCurrent()
        assertTrue("\u65b0\u7684\u4e00\u6279\u8fd8\u5728\u53d1", e.runner.requestActive)
        assertEquals(TriageStatus.Sending, e.runner.state.value.status)
        assertEquals(1, e.runner.state.value.counts.sending)
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertEquals(TriageDecision.Remember, (e.runner.state.value.marks.getValue("a") as TriageMark.Done).verdict.decision)
        assertEquals("\u665a\u56de\u6765\u7684\u300c\u9884\u7b97\u7528\u5b8c\u300d\u4e0d\u7b97\u6570", TriageStatus.Idle, e.runner.state.value.status)
    }

    @Test fun busyWaitsWithoutPollingThenSendsWhenTheTaskEnds() = runTest {
        val e = Env(this)
        e.busy.value = true
        e.post("a")
        wait(TriagePlanner.WINDOW_MS * 5)
        assertTrue(e.model.calls.isEmpty())
        assertEquals(TriageStatus.Busy, e.runner.state.value.status)
        assertFalse("\u4efb\u52a1\u5728\u8dd1\u65f6\u4e0d\u8ba1\u65f6\u3001\u4e0d\u8f6e\u8be2", e.runner.timerActive)
        e.busy.value = false
        runCurrent()
        assertEquals(1, e.model.calls.size)
    }

    @Test fun failedBatchIsNotRetriedUntilAsked() = runTest {
        val e = Env(this)
        e.model.reply = { "sorry, I cannot" }
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.failed)
        wait(24 * 3_600_000L)
        assertEquals("\u4e0d\u81ea\u52a8\u91cd\u8bd5", 1, e.model.calls.size)
        e.runner.retryFailed()
        runCurrent()
        assertEquals("\u70b9\u4e00\u6b21\u53ea\u591a\u8bd5\u4e00\u6b21", 2, e.model.calls.size)
        wait(24 * 3_600_000L)
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.failed)
    }

    @Test fun budgetExceededStopsQuietly() = runTest {
        val e = Env(this)
        e.post("a")
        e.model.reply = { throw ModelError.ProactiveBudgetExceeded(10, 10) }
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        val s = e.runner.state.value
        assertEquals("\u8bf7\u6c42\u65f6\u88ab\u62d2\u3001\u8d26\u672c\u770b\u4e0d\u51fa\u54ea\u9879:\u6309 Token \u7b97", TriageStatus.TokensUsedUp, s.status)
        assertEquals(1, s.counts.pending)
        assertEquals(0, s.counts.failed)
        e.post("b", at = 5)
        wait(TriagePlanner.WINDOW_MS * 3)
        assertEquals("\u5f53\u5929\u4e0d\u518d\u53d1", 1, e.model.calls.size)
    }

    @Test fun ledgerBudgetUsedUpSendsNothing() = runTest {
        val e = Env(this)
        e.calls = ProactiveBudget.callLimit(e.limit)
        e.post("a")
        wait(TriagePlanner.WINDOW_MS * 3)
        assertEquals(0, e.models)
        assertEquals(TriageStatus.CallsUsedUp, e.runner.state.value.status)
    }

    @Test fun consentMismatchStopsTriage() = runTest {
        val e = Env(this)
        e.effective = target.copy(model = "m2")
        e.post("a")
        wait(TriagePlanner.WINDOW_MS * 3)
        assertEquals(TriageStatus.NeedsConsent, e.runner.state.value.status)
        assertEquals(0, e.models)
        // \u91cd\u65b0\u786e\u8ba4\u540e\u624d\u53d1
        e.consent = TriageConsent.of(e.effective!!)
        e.runner.poke()
        runCurrent()
        assertEquals(1, e.model.calls.size)
    }

    // \u95e8\u53e3\u67e5\u540c\u610f\u65f6\u662f\u540c\u610f\u8fc7\u7684\u6a21\u578b,\u5efa\u6a21\u578b\u65f6\u914d\u7f6e\u5df2\u88ab\u6539\u6210\u522b\u7684:\u4e0d\u53d1,\u7167\u65e7\u5f85\u5224\u5b9a,\u7b49\u7528\u6237\u91cd\u65b0\u786e\u8ba4
    @Test fun targetChangedBetweenTheGateAndTheBuildSendsNothing() = runTest {
        val e = Env(this)
        e.model.reply = { ok("n1") }
        e.built = target.copy(model = "m2")
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.models)
        assertTrue("\u6587\u5b57\u6ca1\u53d1\u51fa\u53bb", e.model.calls.isEmpty())
        assertFalse(e.runner.requestActive)
        assertEquals(TriageStatus.NeedsConsent, e.runner.state.value.status)
        assertEquals(1, e.runner.state.value.counts.pending)
        assertTrue(e.runner.state.value.marks.isEmpty())
        // \u914d\u7f6e\u56de\u5230\u540c\u610f\u8fc7\u7684\u90a3\u4e2a:\u7167\u5e38\u53d1
        e.built = null
        e.runner.poke()
        runCurrent()
        assertEquals(1, e.model.calls.size)
        assertTrue(e.runner.state.value.marks.getValue("a") is TriageMark.Done)
    }

    @Test fun consentChangedDuringRequestDropsTheResult() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.model.reply = { ok("n1") }
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        e.effective = target.copy(providerId = "p2")
        e.model.gate!!.complete(Unit)
        runCurrent()
        assertNull("\u6362\u4e86\u670d\u52a1\u5546:\u56de\u6765\u7684\u7ed3\u679c\u4e0d\u8bb0", e.runner.state.value.marks["a"])
        assertEquals(TriageStatus.NeedsConsent, e.runner.state.value.status)
    }

    @Test fun noModelSendsNothing() = runTest {
        val e = Env(this)
        e.effective = null
        e.post("a")
        wait(TriagePlanner.WINDOW_MS * 3)
        assertEquals(TriageStatus.NoModel, e.runner.state.value.status)
        assertEquals(0, e.models)
    }

    @Test fun switchedOffSendsNothing() = runTest {
        val e = Env(this)
        e.on = false
        e.runner.poke()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS * 3)
        assertEquals(TriageStatus.Off, e.runner.state.value.status)
        assertEquals(0, e.models)
    }

    @Test fun appsNeverShareARequestAndOnlyOneIsInFlight() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.model.reply = { ok("n1", "n2") }
        e.post("a1", "com.a", 1); e.post("b1", "com.b", 2); e.post("a2", "com.a", 3)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals("\u4e00\u6b21\u53ea\u53d1\u4e00\u6279", 1, e.model.calls.size)
        e.model.gate!!.complete(Unit)
        e.model.gate = null
        runCurrent()
        assertEquals(2, e.model.calls.size)
        assertEquals(listOf("com.a", "com.b"), e.model.packages())
        assertEquals(3, e.runner.state.value.counts.judged)
    }

    // \u5efa\u6a21\u578b\u51fa\u9519(\u6bd4\u5982\u89e3\u4e0d\u5f00 Key):\u8fd9\u4e00\u6279\u7b97\u5931\u8d25,\u770b\u5b88\u4e0d\u88ab\u5e26\u57ae,\u4e4b\u540e\u7684\u7167\u5e38\u5904\u7406
    @Test fun modelConstructionErrorFailsTheBatchAndKeepsRunning() = runTest {
        val e = Env(this)
        e.modelError = IllegalStateException("key")
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.runner.state.value.counts.failed)
        e.modelError = null
        e.model.reply = { ok("n1") }
        e.post("b", at = 5)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
    }

    @Test fun eightPendingAreSentWithoutWaiting() = runTest {
        val e = Env(this)
        repeat(8) { e.post("k$it", at = it.toLong()) }
        runCurrent()
        assertEquals(1, e.model.calls.size)
    }

    @Test fun updateDuringTheCooldownSendsNothingUntilItEnds() = runTest {
        val e = Env(this)
        e.model.reply = { ok("n1") }
        e.post("a", at = 1)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
        val judgedAt = currentTime
        // \u804a\u5929\u63a5\u7740\u8bf4:\u540c\u4e00\u4e2a\u952e\u6bcf 20 \u79d2\u91cd\u53d1\u4e00\u6b21,\u51b7\u5374(2 \u5206\u949f)\u671f\u95f4\u4e00\u4e2a\u8bf7\u6c42\u90fd\u4e0d\u53d1
        e.post("a", at = 50)
        runCurrent()
        assertEquals(1, e.runner.state.value.counts.cooling)
        assertEquals(TriageStatus.Waiting, e.runner.state.value.status)
        assertTrue("\u51b7\u5374\u5230\u70b9\u8981\u9760\u8ba1\u65f6(\u89e3\u9501\u65f6)", e.runner.timerActive)
        e.post("a", at = 60)
        wait(60_000)
        e.post("a", at = 70)
        wait(judgedAt + 120_000 - currentTime - 1)
        assertEquals(1, e.model.calls.size)
        assertNull("\u6b63\u5728\u663e\u793a\u7684\u662f\u65e7\u7ed3\u679c", e.runner.state.value.marks["a"]?.takeIf { it.postedAtMs == 70L })
        // \u5230\u70b9\u540e\u7167\u5e38\u51d1\u6279,\u4e00\u6b21\u8bf7\u6c42\u5e26\u4e0a\u6512\u4e0b\u7684
        wait(1 + TriagePlanner.WINDOW_MS)
        assertEquals(2, e.model.calls.size)
        assertEquals(0, e.runner.state.value.counts.cooling)
        assertEquals(1, e.runner.state.value.counts.judged)
        wait(3_600_000)
        assertEquals("\u6ca1\u65b0\u5185\u5bb9\u5c31\u4e0d\u518d\u53d1", 2, e.model.calls.size)
    }

    @Test fun chattyAppCostsAFewRequestsNotOneEveryTwentySeconds() = runTest {
        val e = Env(this)
        e.model.reply = { ok("n1") }
        // \u5341\u5206\u949f\u91cc\u6bcf 5 \u79d2\u4e00\u53e5;\u7b2c\u4e00\u6279\u53d1\u51fa\u53bb\u540e\u8ba9\u8bf7\u6c42\u62d6 3 \u79d2,\u671f\u95f4\u6b63\u597d\u6765\u4e00\u53e5
        var at = 1L
        e.post("a", at = at)
        wait(TriagePlanner.WINDOW_MS - 1)
        e.model.gate = CompletableDeferred()
        wait(1)
        assertEquals(1, e.model.calls.size)
        e.post("a", at = ++at)
        runCurrent()
        e.model.gate!!.complete(Unit)
        e.model.gate = null
        runCurrent()
        assertEquals("\u8bf7\u6c42\u671f\u95f4\u7684\u66f4\u65b0\u4e5f\u8fdb\u51b7\u5374", 1, e.runner.state.value.counts.cooling)
        val end = currentTime + 600_000
        while (currentTime < end) {
            e.post("a", at = ++at)
            wait(5_000)
        }
        // \u5224\u5b9a 0s+20s;\u51b7\u5374 2 \u5206\u949f+\u51d1\u6279 20 \u79d2\u30015 \u5206\u949f+20 \u79d2,\u7b2c\u4e09\u6b21\u5728 ~8 \u5206\u949f\u65f6,\u4e4b\u540e\u51b7\u5374 15 \u5206\u949f
        assertEquals(3, e.model.calls.size)
    }

    @Test fun lockedCooldownHasNoTimerAndIsSentAfterUnlock() = runTest {
        val e = Env(this)
        e.model.reply = { ok("n1") }
        e.post("a", at = 1)
        wait(TriagePlanner.WINDOW_MS)
        e.post("a", at = 2)
        runCurrent()
        assertTrue(e.runner.timerActive)
        e.locked.value = true
        runCurrent()
        assertFalse("\u9501\u7740\u4e0d\u4e3a\u51b7\u5374\u8ba1\u65f6", e.runner.timerActive)
        wait(3_600_000)
        assertEquals(1, e.model.calls.size)
        e.locked.value = false
        runCurrent()
        assertEquals("\u89e3\u9501\u65f6\u65e9\u5df2\u5230\u70b9:\u9a6c\u4e0a\u53d1", 2, e.model.calls.size)
    }

    @Test fun updateAfterAFailureWaitsForTheHold() = runTest {
        val e = Env(this)
        e.model.reply = { "sorry, I cannot" }
        e.post("a", at = 1)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        val failedAt = currentTime
        // \u6a21\u578b\u574f\u7740,\u804a\u5929\u6bcf 20 \u79d2\u4e00\u53e5:\u505c\u7740\u7684 2 \u5206\u949f\u91cc\u4e00\u4e2a\u8bf7\u6c42\u90fd\u4e0d\u53d1
        var at = 1L
        while (currentTime < failedAt + 120_000 - 20_000) {
            e.post("a", at = ++at)
            wait(20_000)
        }
        wait(failedAt + 120_000 - currentTime - 1)
        assertEquals(1, e.model.calls.size)
        assertEquals("\u505c\u7740\u7684\u7b97\u5931\u8d25", 1, e.runner.state.value.counts.failed)
        assertEquals(0, e.runner.state.value.counts.pending)
        // \u5230\u70b9\u540e\u51d1\u6279,\u53ea\u53d1\u4e00\u6b21
        wait(1 + TriagePlanner.WINDOW_MS)
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.failed)
        // \u518d\u5931\u8d25:\u6ca1\u6709\u65b0\u5185\u5bb9,\u4e0d\u518d\u81ea\u52a8\u53d1
        wait(3_600_000)
        assertEquals(2, e.model.calls.size)
    }

    @Test fun lockedFailureHoldHasNoTimer() = runTest {
        val e = Env(this)
        e.model.reply = { "sorry, I cannot" }
        e.post("a", at = 1)
        wait(TriagePlanner.WINDOW_MS)
        e.post("a", at = 2)
        runCurrent()
        assertTrue(e.runner.timerActive)
        e.locked.value = true
        runCurrent()
        assertFalse(e.runner.timerActive)
        wait(3_600_000)
        assertEquals(1, e.model.calls.size)
        e.model.reply = { ok("n1") }
        e.locked.value = false
        runCurrent()
        assertEquals("\u89e3\u9501\u65f6\u65e9\u5df2\u505c\u5b8c:\u9a6c\u4e0a\u53d1", 2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
    }

    @Test fun manualRetryIgnoresTheFailureHold() = runTest {
        val e = Env(this)
        e.model.reply = { "sorry, I cannot" }
        e.post("a", at = 1)
        wait(TriagePlanner.WINDOW_MS)
        e.post("a", at = 2)
        runCurrent()
        e.model.reply = { ok("n1") }
        e.runner.retryFailed()
        runCurrent()
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
    }

    @Test fun triageStopsAtItsShareOfTokensAndResumesWhenTheLimitIsRaised() = runTest {
        val e = Env(this)
        e.model.reply = { ok("n1") }
        e.tokens = ProactiveBudget.triageShare(e.limit) - 1
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals("\u516b\u6210\u4e4b\u524d\u7167\u5e38\u53d1", 1, e.model.calls.size)
        e.tokens = ProactiveBudget.triageShare(e.limit)
        e.post("b", at = 5)
        wait(TriagePlanner.WINDOW_MS * 3)
        assertEquals("\u5230\u5224\u5b9a\u90a3\u4efd(\u6574\u4efd\u8fd8\u5269\u4e24\u6210)\u5c31\u505c", 1, e.model.calls.size)
        assertEquals(TriageStatus.TokensUsedUp, e.runner.state.value.status)
        assertFalse(e.runner.timerActive)
        // \u7528\u6237\u8c03\u9ad8\u4e0a\u9650:\u63a5\u7740\u5224
        e.limit = 2 * ProactiveBudget.DEFAULT_DAILY_LIMIT
        e.runner.budgetChanged()
        runCurrent()
        assertEquals(2, e.model.calls.size)
    }

    @Test fun triageStopsAtItsShareOfRequests() = runTest {
        val e = Env(this)
        e.calls = ProactiveBudget.triageShare(ProactiveBudget.callLimit(e.limit))
        assertEquals(640L, e.calls)
        e.post("a")
        wait(TriagePlanner.WINDOW_MS * 3)
        assertEquals(0, e.models)
        assertEquals(TriageStatus.CallsUsedUp, e.runner.state.value.status)
        e.calls--
        e.runner.poke()
        runCurrent()
        assertEquals(1, e.model.calls.size)
    }

    // \u770b\u4e00\u904d\u65f6\u8bfb\u914d\u7f6e\u51fa\u4e86\u4e00\u6b21\u9519:\u5728\u53d1\u7684\u8bf7\u6c42\u4e0d\u52a8(\u5b83\u5df2\u7ecf\u7b97\u8fc7\u94b1,\u53d6\u6d88\u4e86\u56de\u5934\u8fd8\u5f97\u518d\u53d1\u4e00\u904d),\u53ea\u662f\u8fd9\u4e00\u56de\u4e0d\u53d1\u65b0\u7684;
    // \u914d\u7f6e\u8bfb\u5f97\u51fa\u6765\u4e4b\u540e\u7167\u5e38
    @Test fun aFailedConfigurationReadLeavesTheRequestInFlightAlone() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.model.reply = { ok("n1") }
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertTrue(e.runner.requestActive)
        e.targetError = IllegalStateException("temporary configuration read failure")
        e.runner.poke()
        e.post("b", pkg = "com.other", at = 2)
        wait(TriagePlanner.WINDOW_MS)
        assertTrue(e.runner.requestActive)
        assertEquals(0, e.model.cancelled)
        assertEquals(1, e.model.calls.size)
        assertEquals(TriageStatus.Sending, e.runner.state.value.status)
        e.targetError = null
        e.model.gate!!.complete(Unit)
        e.model.gate = null
        runCurrent()
        wait(TriagePlanner.WINDOW_MS)
        // \u539f\u6765\u90a3\u4e00\u4e2a\u6ca1\u6709\u91cd\u53d1;\u51fa\u9519\u671f\u95f4\u6765\u7684\u90a3\u6761\u968f\u540e\u7167\u5e38\u5224
        assertEquals(listOf("com.chat", "com.other"), e.model.packages())
        assertEquals(0, e.runner.state.value.counts.failed)
    }

    // \u9501\u5c4f\u72b6\u6001\u8bfb\u4e0d\u51fa\u6765\u7684\u65f6\u5019\u4e0d\u80fd\u7559\u7740\u8bf7\u6c42:\u9501\u5c4f\u4e0d\u53d1\u662f\u786c\u89c4\u77e9,\u4e0d\u77e5\u9053\u9501\u6ca1\u9501\u5c31\u5f53\u9501\u4e86
    @Test fun aFailedLockReadStopsTheRequest() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertTrue(e.runner.requestActive)
        e.lockReadFails = true
        e.runner.poke()
        runCurrent()
        assertFalse(e.runner.requestActive)
        assertEquals(1, e.model.cancelled)
    }

    // \u8fde\u4e0d\u4e0a\u6a21\u578b\u65f6\u6574\u4e2a\u505c\u4e00\u9635:\u53ea\u6309\u4f1a\u8bdd\u5404\u81ea\u51b7\u5374\u7684\u8bdd,\u6bcf\u6765\u4e00\u4e2a\u65b0\u4f1a\u8bdd\u90fd\u4f1a\u518d\u8fde\u4e00\u6b21,\u6765\u5f97\u591a\u65f6\u5c31\u662f\u4e0d\u505c\u5730\u91cd\u8fde\u3002
    // \u90a3\u4e00\u6279\u4e0d\u7b97\u5931\u8d25,\u7167\u65e7\u5f85\u5224\u5b9a;\u8fde\u7eed\u8fde\u4e0d\u4e0a\u505c\u5f97\u8d8a\u4e45;\u8fde\u4e0a\u4e86\u7167\u5e38\u5224
    @Test fun anUnreachableModelPausesTriageAsAWhole() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Network()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(0, e.runner.state.value.counts.failed)
        assertEquals(1, e.runner.state.value.counts.pending)
        // \u53c8\u6765\u4e86\u56db\u4e2a\u65b0\u4f1a\u8bdd(\u522b\u7684 App \u7684\u4e5f\u4e00\u6837):\u90fd\u4e0d\u518d\u8fde
        e.post("b", at = 2); e.post("c", at = 3); e.post("d", pkg = "com.other", at = 4); e.post("e", pkg = "com.mail", at = 5)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(TriageStatus.Unreachable, e.runner.state.value.status)
        // \u505c\u7740\u7684\u65f6\u5019\u9501\u5c4f:\u5230\u70b9\u518d\u770b\u7684\u90a3\u4e2a\u8ba1\u65f6\u53d6\u6d88(\u606f\u5c4f\u4e0d\u7559\u8ba1\u65f6),\u89e3\u9501\u540e\u63a5\u7740\u505c
        assertTrue(e.runner.timerActive)
        e.locked.value = true
        runCurrent()
        assertFalse(e.runner.timerActive)
        e.locked.value = false
        runCurrent()
        assertEquals(TriageStatus.Unreachable, e.runner.state.value.status)
        assertEquals(1, e.model.calls.size)
        // \u505c\u591f\u7b2c\u4e00\u7ea7:\u518d\u8fde\u4e00\u6b21,\u8fd8\u662f\u8fde\u4e0d\u4e0a,\u8fd9\u56de\u505c\u7b2c\u4e8c\u7ea7\u90a3\u4e48\u4e45
        wait(TriagePlanner.BACKOFF_MS[0])
        assertEquals(2, e.model.calls.size)
        wait(TriagePlanner.BACKOFF_MS[0])
        assertEquals(2, e.model.calls.size)
        // \u7f51\u7edc\u597d\u4e86:\u5230\u70b9\u63a5\u7740\u5224,\u4e00\u6761\u90fd\u6ca1\u4e22\u3001\u6ca1\u6709\u8bb0\u6210\u5931\u8d25
        e.model.error = null
        e.model.reply = { ok("n1", "n2", "n3") }
        wait(TriagePlanner.BACKOFF_MS[1])
        wait(3 * TriagePlanner.WINDOW_MS)
        assertEquals(0, e.runner.state.value.counts.pending)
        assertEquals(0, e.runner.state.value.counts.failed)
        assertEquals(5, e.runner.state.value.counts.judged)
    }

    // \u522b\u7684\u5931\u8d25(\u6a21\u578b\u56de\u4e86\u9519\u3001\u56de\u590d\u8bfb\u4e0d\u61c2)\u7167\u65e7\u53ea\u8bb0\u5728\u90a3\u4e00\u6279\u4e0a,\u4e0d\u8ba9\u6574\u4e2a\u505c\u4e0b
    @Test fun otherFailuresDoNotPauseTriageAsAWhole() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Server(500)
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.runner.state.value.counts.failed)
        e.model.error = null
        e.model.reply = { ok("n1") }
        e.post("b", pkg = "com.other", at = 2)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
    }

    // \u8fde\u4e0d\u4e0a\u800c\u505c\u7740\u7684\u65f6\u5019\u7528\u6237\u70b9\u4e86\u300c\u518d\u8bd5\u4e00\u6b21\u300d:\u9a6c\u4e0a\u518d\u8fde
    @Test fun retryingByHandEndsTheUnreachablePause() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Network()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        e.model.error = null
        e.model.reply = { ok("n1") }
        e.runner.retryFailed()
        runCurrent()
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
    }

    // \u8fde\u4e0a\u4e86\u5374\u7b49\u5230\u8d85\u65f6\u4e5f\u6ca1\u56de\u5e94(\u6a21\u578b\u5fd9\u3001\u5f88\u6162):\u4e5f\u8ba9\u6574\u4e2a\u505c\u4e00\u9635,\u4e0d\u63a5\u7740\u4e00\u6761\u6761\u5730\u95ee\u3002
    // \u8d85\u65f6\u7684\u90a3\u4e00\u6279\u8bb0\u6210\u5931\u8d25(\u53ef\u80fd\u662f\u8fd9\u4e00\u6279\u672c\u8eab\u7684\u95ee\u9898,\u4e0d\u81ea\u52a8\u91cd\u53d1),\u9875\u9762\u4e0a\u300c\u518d\u8bd5\u4e00\u6b21\u300d\u70b9\u5f97\u5230
    @Test fun aTimeoutAlsoPausesTriageAsAWhole() = runTest {
        val e = Env(this)
        e.model.gate = CompletableDeferred()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        wait(com.orbit.assistant.core.proactive.NoticeTriage.TIMEOUT_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.failed)
        e.post("b", pkg = "com.other", at = 2)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(TriageStatus.Unreachable, e.runner.state.value.status)
        e.model.gate = null
        e.model.reply = { ok("n1") }
        wait(TriagePlanner.BACKOFF_MS[0])
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)
    }

    // \u300c\u6362\u6ca1\u6362\u6a21\u578b\u300d\u6309\u670d\u52a1\u5546 id \u548c\u6a21\u578b\u540d\u8ba4:\u4e24\u6b21\u8bfb\u914d\u7f6e\u7ed9\u7684\u4e0d\u662f\u540c\u4e00\u4e2a\u5bf9\u8c61\u3001\u663e\u793a\u540d\u6539\u4e86,\u90fd\u4e0d\u7b97\u6362,\u7167\u6837\u505c\u7740
    @Test fun theUnreachablePauseHoldsWhileTheSameModelIsConfigured() = runTest {
        val e = Env(this)
        // \u5efa\u6a21\u578b\u90a3\u4e00\u6b21\u8bfb\u5230\u7684\u662f\u53e6\u4e00\u4e2a\u5bf9\u8c61,\u663e\u793a\u540d\u4e5f\u4e0d\u4e00\u6837
        e.built = TriageTarget(target.providerId, "Renamed", target.model)
        e.model.error = ModelError.Network()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        e.effective = TriageTarget(target.providerId, "Renamed again", target.model)
        e.post("b", pkg = "com.other", at = 2)
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(1, e.model.calls.size)
        assertEquals(TriageStatus.Unreachable, e.runner.state.value.status)
    }

    // \u56e0\u4e3a\u8fde\u4e0d\u4e0a\u800c\u505c\u7740,\u4e0d\u8be5\u6bd4\u539f\u56e0\u6d3b\u5f97\u4e45:\u6362\u4e86\u670d\u52a1\u5546\u6216\u6a21\u578b\u3001\u91cd\u65b0\u5f00\u59cb\u770b\u5b88,\u90fd\u9a6c\u4e0a\u518d\u8bd5
    @Test fun theUnreachablePauseEndsWhenTheModelChangesOrTheWatchRestarts() = runTest {
        val e = Env(this)
        e.model.error = ModelError.Network()
        e.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(TriageStatus.Unreachable, e.runner.state.value.status)
        // \u6362\u4e86\u6a21\u578b(\u540c\u610f\u4e5f\u8ddf\u7740\u6362)
        val other = TriageTarget("p2", "Other", "m2")
        e.effective = other
        e.consent = TriageConsent.of(other)
        e.model.error = null
        e.model.reply = { ok("n1") }
        e.runner.poke()
        runCurrent()
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(2, e.model.calls.size)
        assertEquals(1, e.runner.state.value.counts.judged)

        // \u91cd\u65b0\u5f00\u59cb\u770b\u5b88
        val again = Env(this)
        again.model.error = ModelError.Network()
        again.post("a")
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(TriageStatus.Unreachable, again.runner.state.value.status)
        again.model.error = null
        again.model.reply = { ok("n1") }
        again.restart()
        wait(TriagePlanner.WINDOW_MS)
        assertEquals(2, again.model.calls.size)
        assertEquals(1, again.runner.state.value.counts.judged)
    }
}
