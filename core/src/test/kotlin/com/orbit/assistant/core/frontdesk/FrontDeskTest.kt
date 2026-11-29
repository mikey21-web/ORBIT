package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.safety.gate.IrrevAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FrontDeskTest {
    /** \u53ea\u7ed9\u72b6\u6001\u548c\u6392\u961f\u4f4d\u7f6e\u7684\u5047\u7aef\u53e3;\u6d3e\u5355\u3001\u8865\u5145\u8fd9\u4e9b\u524d\u53f0\u5728\u8fd9\u91cc\u7528\u4e0d\u5230\u3002 */
    private class FakePort : DeskTaskPort {
        val states = HashMap<String, MutableStateFlow<TaskState>>()
        val positions = HashMap<String, Int>()

        fun add(taskId: String, state: TaskState = TaskState.Idle) = MutableStateFlow(state).also { states[taskId] = it }

        override fun dispatch(words: String, note: String, parentConversation: String): DispatchOutcome = error("unused")
        override fun state(taskId: String): StateFlow<TaskState>? = states[taskId]
        override fun queuePosition(taskId: String): Int? = positions[taskId]
        override fun steer(taskId: String, words: String) = false
        override fun answer(taskId: String, words: String) = false
        override fun cancel(taskId: String) = false
    }

    /** \u8bb0\u4e0b\u6536\u5230\u7684\u6c47\u62a5;[online] \u4e3a false \u65f6\u8868\u793a\u4e0d\u5728\u7ebf;[gate] \u975e\u7a7a\u65f6\u6bcf\u6b21\u6295\u9012\u90fd\u6302\u8d77\u7b49\u5b83\u653e\u884c(\u6a21\u62df\u6b63\u5728\u8bf4\u8bdd)\u3002 */
    private class FakeSurface(var online: Boolean = true) : DeskSurface {
        val delivered = mutableListOf<DeskReport>()
        val gates = ArrayDeque<CompletableDeferred<Unit>>()
        var hold = false

        override suspend fun deliver(report: DeskReport): Boolean {
            if (hold) CompletableDeferred<Unit>().also { gates.addLast(it) }.await()
            if (online) delivered += report
            return online
        }
    }

    private class FakeSink : DeskSink {
        val recorded = mutableListOf<Pair<String, DeskReport>>()
        override suspend fun record(conversationId: String, report: DeskReport) {
            recorded += conversationId to report
        }
    }

    private val port = FakePort()
    private val ledger = DeskLedger()
    private val sink = FakeSink()
    private var now = 0L

    private fun TestScope.desk() = FrontDesk("c1", backgroundScope, port, ledger, ReportPolicy(clock = { now }), sink, clock = { now })

    private fun running(narration: String? = null) = TaskState.Running(step = 1, note = "", narration = narration)

    @Test
    fun trackSubscribesAndEmitsReportsToSurface() = runTest {
        val state = port.add("t1")
        val desk = desk()
        val surface = FakeSurface()
        desk.attach(surface)
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        runCurrent()

        state.value = TaskState.WaitingInput("\u8ba2\u51e0\u70b9\u7684?", listOf("\u5341\u70b9", "\u5341\u4e00\u70b9"))
        runCurrent()

        assertEquals(listOf(DeskReport(DeskEvent.NeedsAnswer("t1", "\u8ba2\u51e0\u70b9\u7684?", listOf("\u5341\u70b9", "\u5341\u4e00\u70b9")), "\u8ba2\u4f1a\u8bae\u5ba4")), surface.delivered)
        assertTrue(sink.recorded.isEmpty())
        assertEquals(DeskTaskPhase.NeedsYou, desk.active.value.single().state)
    }

    @Test
    fun reportsFallBackToSinkWhenNoSurface() = runTest {
        val state = port.add("t1")
        val desk = desk()
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        runCurrent()
        state.value = TaskState.WaitingInput("\u8ba2\u51e0\u70b9\u7684?")
        runCurrent()

        val offline = FakeSurface(online = false)
        desk.attach(offline)
        state.value = TaskState.Failed("\u4f1a\u8bae\u5ba4\u90fd\u6ee1\u4e86", FailKind.GaveUp)
        runCurrent()

        assertEquals(
            listOf(
                "c1" to DeskReport(DeskEvent.NeedsAnswer("t1", "\u8ba2\u51e0\u70b9\u7684?", null), "\u8ba2\u4f1a\u8bae\u5ba4"),
                "c1" to DeskReport(DeskEvent.Failed("t1", "\u4f1a\u8bae\u5ba4\u90fd\u6ee1\u4e86"), "\u8ba2\u4f1a\u8bae\u5ba4"),
            ),
            sink.recorded,
        )
        assertTrue(offline.delivered.isEmpty())
    }

    @Test
    fun reportWaitsForCurrentReplyAndIsDeliveredOnce() = runTest {
        val state = port.add("t1")
        val desk = desk()
        val first = FakeSurface().apply { hold = true }
        desk.attach(first)
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        runCurrent()

        state.value = running()
        runCurrent()
        state.value = TaskState.WaitingInput("\u8ba2\u51e0\u70b9\u7684?")
        runCurrent()
        state.value = TaskState.WaitingConfirmation(confirmation())
        runCurrent()
        // \u7b2c\u4e00\u6761\u6b63\u5728\u8bf4,\u540e\u4e24\u6761\u6392\u7740,\u4e00\u6761\u90fd\u8fd8\u6ca1\u9001\u8fbe\u3002
        assertEquals(1, first.gates.size)
        assertTrue(first.delivered.isEmpty())

        first.gates.removeFirst().complete(Unit)
        runCurrent()
        first.gates.removeFirst().complete(Unit)
        runCurrent()
        assertEquals(
            listOf(DeskEvent.Started("t1"), DeskEvent.NeedsAnswer("t1", "\u8ba2\u51e0\u70b9\u7684?", null)),
            first.delivered.map { it.event },
        )

        // \u7b2c\u4e09\u6761\u8bf4\u5230\u4e00\u534a\u88ab\u6253\u65ad:\u6362\u4e0a\u6765\u7684\u5165\u53e3\u91cd\u65b0\u6536\u5230\u5b83,\u539f\u5165\u53e3\u548c sink \u90fd\u4e0d\u4f1a\u518d\u6536\u5230\u3002
        val second = FakeSurface()
        desk.attach(second)
        first.gates.removeFirst().completeExceptionally(CancellationException("\u7528\u6237\u5f00\u53e3\u4e86"))
        runCurrent()
        assertEquals(listOf(DeskEvent.NeedsAction("t1", ActionKind.Confirm)), second.delivered.map { it.event })
        assertEquals(2, first.delivered.size)
        assertTrue(sink.recorded.isEmpty())

        // \u88ab\u6253\u65ad\u65f6\u6ca1\u6709\u65b0\u5165\u53e3\u63a5\u4e0a,\u5c31\u4ea4\u7ed9 sink,\u540c\u6837\u53ea\u4e00\u6b21\u3002
        second.hold = true
        state.value = TaskState.Succeeded("\u8ba2\u597d\u4e86\u5341\u70b9\u7684\u4f1a\u8bae\u5ba4")
        runCurrent()
        desk.attach(FakeSurface(online = false)).close()
        second.gates.removeFirst().completeExceptionally(CancellationException("\u7528\u6237\u5f00\u53e3\u4e86"))
        runCurrent()
        assertEquals(listOf(DeskEvent.Succeeded("t1", "\u8ba2\u597d\u4e86\u5341\u70b9\u7684\u4f1a\u8bae\u5ba4")), sink.recorded.map { it.second.event })
        assertEquals(1, second.delivered.size)
    }

    // \u770b\u5f97\u5230\u6b64\u523b\u63a5\u7740\u8c01:\u6362\u4e0a\u7684\u5165\u53e3\u9876\u6389\u524d\u4e00\u4e2a;\u524d\u4e00\u4e2a\u518d\u5173\u81ea\u5df1\u7684\u53e5\u67c4\u4e0d\u5f71\u54cd\u65b0\u7684,\u65b0\u7684\u4e00\u5173\u5c31\u7a7a\u51fa\u6765\u3002
    @Test
    fun attachedShowsWhoHoldsTheDesk() = runTest {
        val desk = desk()
        val first = FakeSurface()
        val second = FakeSurface()
        assertEquals(null, desk.attached.value)
        val a = desk.attach(first)
        assertTrue(desk.attached.value === first)
        val b = desk.attach(second)
        a.close()
        assertTrue(desk.attached.value === second)
        b.close()
        assertEquals(null, desk.attached.value)
    }

    @Test
    fun terminalStopsSubscriptionAndActiveDropsAfterDone() = runTest {
        val state = port.add("t1", running("\u6253\u5f00\u65e5\u5386"))
        val desk = desk()
        val surface = FakeSurface()
        desk.attach(surface)
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        runCurrent()
        assertEquals(DeskTaskView("t1", "\u8ba2\u4f1a\u8bae\u5ba4", DeskTaskPhase.Running, "\u6253\u5f00\u65e5\u5386", null, listOf("\u6253\u5f00\u65e5\u5386"), startedAt = 0L, steps = listOf(DeskStep("\u6253\u5f00\u65e5\u5386", 0L))), desk.active.value.single())

        state.value = TaskState.Succeeded("\u8ba2\u597d\u4e86")
        runCurrent()
        state.value = TaskState.Failed("\u4e0d\u8be5\u518d\u770b\u5230", FailKind.GaveUp)
        runCurrent()

        assertEquals(listOf(DeskEvent.Started("t1"), DeskEvent.Succeeded("t1", "\u8ba2\u597d\u4e86")), surface.delivered.map { it.event })
        assertEquals(DeskTaskPhase.Done, desk.active.value.single().state)
    }

    @Test
    fun activeKeepsLastThreeDistinctCleanedProgressLines() = runTest {
        val state = port.add("t1", running("\u6253\u5f00\u300c\u65e5\u5386\u300d [10,20]"))
        val desk = desk()
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        runCurrent()
        assertEquals(listOf("\u6253\u5f00"), desk.active.value.single().recent)

        // \u53ea\u5dee\u5750\u6807\u3001\u5f15\u53f7\u7ec6\u8282\u7684\u4e0d\u7b97\u65b0\u7684\u4e00\u884c;\u91cd\u590d\u51fa\u73b0\u7684\u632a\u5230\u6700\u540e,\u4e0d\u91cd\u590d\u8bb0\u3002
        for (narration in listOf("\u6253\u5f00\u300c\u65e5\u7a0b\u300d [1,2]", "\u627e\u65e5\u7a0b", "\u9009\u65f6\u95f4", "\u627e\u65e5\u7a0b", "\u586b\u6807\u9898")) {
            state.value = running(narration)
            runCurrent()
        }
        val view = desk.active.value.single()
        assertEquals(listOf("\u9009\u65f6\u95f4", "\u627e\u65e5\u7a0b", "\u586b\u6807\u9898"), view.recent)
        assertEquals("\u586b\u6807\u9898", view.line)

        state.value = TaskState.WaitingInput("\u8981\u8ba2\u54ea\u4e00\u95f4?", null)
        runCurrent()
        assertEquals(listOf("\u627e\u65e5\u7a0b", "\u586b\u6807\u9898", "\u8981\u8ba2\u54ea\u4e00\u95f4?"), desk.active.value.single().recent)
    }

    @Test
    fun activeKeepsEveryStepWithItsTimeAndWhatItWaitsOn() = runTest {
        ledger.add(DeskTaskEntry("t1", "\u8ba2\u4f1a\u8bae\u5ba4", "\u5e2e\u6211\u8ba2\u660e\u5929\u5341\u70b9\u7684\u4f1a\u8bae\u5ba4", 0L))
        now = 1_000L
        val state = port.add("t1", running("\u6253\u5f00\u300c\u65e5\u5386\u300d [10,20]"))
        val desk = desk()
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        runCurrent()
        for ((at, narration) in listOf(3_000L to "\u6253\u5f00\u300c\u65e5\u7a0b\u300d [1,2]", 5_000L to "\u627e\u65e5\u7a0b", 9_000L to "\u9009\u65f6\u95f4", 12_000L to "\u627e\u65e5\u7a0b")) {
            now = at
            state.value = running(narration)
            runCurrent()
        }
        now = 15_000L
        state.value = TaskState.WaitingInput("\u8981\u8ba2\u300c\u4e09\u697c\u300d\u8fd8\u662f\u300c\u4e94\u697c\u300d\u90a3\u95f4?", listOf("\u4e09\u697c", "\u4e94\u697c"))
        runCurrent()

        val view = desk.active.value.single()
        assertEquals("\u5e2e\u6211\u8ba2\u660e\u5929\u5341\u70b9\u7684\u4f1a\u8bae\u5ba4", view.goal)
        assertEquals(1_000L, view.startedAt)
        // \u53ea\u5dee\u7ec6\u8282\u7684\u4e0d\u7b97\u65b0\u7684\u4e00\u6b65;\u9694\u5f00\u4e86\u53c8\u8bf4\u56de\u6765\u7684\u7b97\u65b0\u7684\u4e00\u6b65
        assertEquals(
            listOf(DeskStep("\u6253\u5f00", 1_000L), DeskStep("\u627e\u65e5\u7a0b", 5_000L), DeskStep("\u9009\u65f6\u95f4", 9_000L), DeskStep("\u627e\u65e5\u7a0b", 12_000L),
                DeskStep("\u8981\u8ba2\u8fd8\u662f\u90a3\u95f4?", 15_000L)),
            view.steps,
        )
        assertEquals(DeskNeed("\u8981\u8ba2\u300c\u4e09\u697c\u300d\u8fd8\u662f\u300c\u4e94\u697c\u300d\u90a3\u95f4?", listOf("\u4e09\u697c", "\u4e94\u697c")), view.need)
        assertEquals(15_000L, view.updatedAt)

        now = 20_000L
        state.value = TaskState.WaitingTakeover("pay", "\u8981\u4f60\u672c\u4eba\u786e\u8ba4\u4ed8\u6b3e")
        runCurrent()
        assertEquals(DeskNeed("\u8981\u4f60\u672c\u4eba\u786e\u8ba4\u4ed8\u6b3e", action = ActionKind.Takeover), desk.active.value.single().need)

        state.value = TaskState.Succeeded("x".repeat(DESK_RESULT_MAX_CHARS + 5))
        runCurrent()
        val done = desk.active.value.single()
        assertEquals(null, done.need)
        assertEquals(6, done.steps.size)
    }

    @Test
    fun queuedTaskShowsPositionAndReportsStartWhenItsTurnComes() = runTest {
        val state = port.add("t2", TaskState.Held(GateReason.queued("\u524d\u9762\u8fd8\u6709 1 \u4e2a")))
        port.positions["t2"] = 1
        val desk = desk()
        val surface = FakeSurface()
        desk.attach(surface)
        desk.track("t2", "\u67e5\u5feb\u9012")
        runCurrent()
        assertEquals(DeskTaskView("t2", "\u67e5\u5feb\u9012", DeskTaskPhase.Queued, null, 1), desk.active.value.single().copy(line = null))

        port.positions.remove("t2")
        state.value = running()
        runCurrent()
        assertEquals(listOf(DeskEvent.Started("t2")), surface.delivered.map { it.event })
        assertEquals(DeskTaskView("t2", "\u67e5\u5feb\u9012", DeskTaskPhase.Running, null, null, startedAt = 0L), desk.active.value.single())
    }

    /**
     * \u521a\u6d3e\u51fa\u3001\u4efb\u52a1\u670d\u52a1\u8fd8\u6ca1\u63a5\u624b(\u72b6\u6001\u8fd8\u662f Idle)\u3001\u4e5f\u4e0d\u5728\u5f00\u59cb\u961f\u5217\u91cc\u7684\u4e00\u4ef6:\u662f\u6b63\u5728\u5f00\u59cb,\u4e0d\u662f\u6392\u961f\u3002
     * \u8bb0\u6210\u6392\u961f\u65f6\u5361\u7247\u4f1a\u5148\u95ea\u4e00\u4e0b\u300c\u6392\u961f\u4e2d\u300d,\u524d\u53f0\u770b\u7740\u4efb\u52a1\u677f\u4e5f\u4f1a\u8ddf\u7528\u6237\u8bf4\u300c\u8fd8\u5728\u6392\u961f\u300d\u3002
     */
    @Test
    fun startingTaskIsNotShownAsQueued() = runTest {
        val state = port.add("t1")
        val desk = desk()
        desk.track("t1", "\u770b\u8bbe\u7f6e\u9996\u9875")
        runCurrent()
        assertEquals(DeskTaskView("t1", "\u770b\u8bbe\u7f6e\u9996\u9875", DeskTaskPhase.Running, null, null, startedAt = 0L), desk.active.value.single())

        state.value = running()
        runCurrent()
        assertEquals(DeskTaskPhase.Running, desk.active.value.single().state)
    }

    /** \u8ddf\u8fdb\u91cc\u7684\u4efb\u52a1(\u6d3e\u51fa\u6216\u63a5\u56de\u8fc7)[FrontDesk.tracks] \u4e3a true;\u7aef\u53e3\u4e0d\u8ba4\u8bc6\u3001\u4ece\u6ca1\u4ea4\u7ed9\u5b83\u7684\u4e3a false\u3002 */
    @Test
    fun tracksOnlyTasksItFollows() = runTest {
        port.add("t1")
        val desk = desk()
        assertFalse(desk.tracks("t1"))
        desk.track("t1", "\u770b\u8bbe\u7f6e\u9996\u9875")
        desk.track("nope", "\u4e0d\u8ba4\u8bc6")
        assertTrue(desk.tracks("t1"))
        assertFalse(desk.tracks("nope"))
    }

    /** \u521a\u6d3e\u51fa\u5c31\u9884\u5224\u8981\u6392\u961f\u7684(\u7aef\u53e3\u7ed9\u4e86\u6392\u7b2c\u51e0):Idle \u65f6\u7167\u6837\u662f\u6392\u961f,\u5e26\u4f4d\u7f6e\u3002 */
    @Test
    fun idleTaskWithAQueuePositionIsQueued() = runTest {
        port.add("t2")
        port.positions["t2"] = 2
        val desk = desk()
        desk.track("t2", "\u67e5\u5feb\u9012")
        runCurrent()
        assertEquals(DeskTaskView("t2", "\u67e5\u5feb\u9012", DeskTaskPhase.Queued, null, 2), desk.active.value.single())
    }

    @Test
    fun restoreResubscribesRunningTasks() = runTest {
        val live = port.add("t1", running("\u6253\u5f00\u65e5\u5386"))
        port.add("t2", TaskState.Succeeded("\u67e5\u5230\u4e86"))
        port.add("t3", TaskState.Failed("\u6ca1\u7f51", FailKind.GaveUp))
        val entries = listOf(
            DeskTaskEntry("t1", "\u8ba2\u4f1a\u8bae\u5ba4", "\u5e2e\u6211\u8ba2\u4f1a\u8bae\u5ba4", 1),
            DeskTaskEntry("t2", "\u67e5\u5feb\u9012", "\u67e5\u4e00\u4e0b\u5feb\u9012", 2),
            DeskTaskEntry("t3", "\u770b\u5929\u6c14", "\u660e\u5929\u5929\u6c14", 3),
        )
        val desk = desk()
        val surface = FakeSurface()
        desk.attach(surface)
        desk.restore(entries)
        runCurrent()

        assertEquals(
            listOf(DeskTaskPhase.Running, DeskTaskPhase.Done, DeskTaskPhase.Failed),
            desk.active.value.map { it.state },
        )
        assertEquals(listOf("t1", "t2", "t3"), desk.active.value.map { it.taskId })
        assertTrue(surface.delivered.isEmpty())
        assertTrue(sink.recorded.isEmpty())
        assertEquals(entries, ledger.all())

        live.value = TaskState.WaitingInput("\u8ba2\u51e0\u70b9\u7684?")
        runCurrent()
        assertEquals(listOf(DeskReport(DeskEvent.NeedsAnswer("t1", "\u8ba2\u51e0\u70b9\u7684?", null), "\u8ba2\u4f1a\u8bae\u5ba4")), surface.delivered)
    }

    @Test
    fun trackingATaskThatAlreadyEndedStillReportsItsResult() = runTest {
        port.add("t1", TaskState.Failed("\u6ca1\u7f51", FailKind.GaveUp))
        val desk = desk()
        val surface = FakeSurface()
        desk.attach(surface)
        desk.track("t1", "\u770b\u5929\u6c14")
        runCurrent()

        assertEquals(listOf(DeskReport(DeskEvent.Failed("t1", "\u6ca1\u7f51"), "\u770b\u5929\u6c14")), surface.delivered)
        assertEquals(DeskTaskPhase.Failed, desk.active.value.single().state)
    }

    @Test
    fun trackingTheSameTaskTwiceSubscribesOnce() = runTest {
        val state = port.add("t1")
        val desk = desk()
        val surface = FakeSurface()
        desk.attach(surface)
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        desk.track("t1", "\u8ba2\u4f1a\u8bae\u5ba4")
        runCurrent()
        state.value = TaskState.WaitingInput("\u8ba2\u51e0\u70b9\u7684?")
        runCurrent()

        assertEquals(1, surface.delivered.size)
        assertEquals(1, desk.active.value.size)
        assertTrue(ledger.all().isEmpty())
    }

    private fun confirmation() = ConfirmationRequest(IrrevAction.order, target = "\u4f1a\u8bae\u5ba4", content = "\u5341\u70b9", amount = null, app = "calendar")
}
