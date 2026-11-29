package com.orbit.assistant.frontdesk

import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.frontdesk.DispatchOutcome
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AppDeskTaskPortTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeRun(override val conversationId: String, initial: TaskState, override val key: String = "run-$conversationId") : DeskRun {
        val flow = MutableStateFlow(initial)
        override val state: StateFlow<TaskState> get() = flow
        val steered = mutableListOf<String>()
        val answered = mutableListOf<String>()
        var cancelled = false
        override fun steer(words: String): Boolean { steered += words; return true }
        override fun answer(words: String) { answered += words }
        override fun cancel() { cancelled = true }
    }

    private data class Start(val words: String, val conversationId: String, val brief: String?)

    private inner class Rig(scope: TestScope, limit: Int = 2, timeoutMs: Long = 60_000) {
        val store = ConversationStore(tmp.newFolder())
        val runs = MutableStateFlow<List<DeskRun>>(emptyList())
        val starts = mutableListOf<Start>()
        val port = AppDeskTaskPort(store, runs, { runs.value }, { w, c, b -> starts += Start(w, c, b) }, { limit },
            scope.backgroundScope, { "\u6ca1\u5f00\u59cb" }, { "\u4e2d\u65ad\u4e86" }, timeoutMs)
    }

    @Test fun dispatchCreatesLinkedChildAndStartsWithBrief() = runTest {
        val rig = Rig(this)
        val outcome = rig.port.dispatch("\u5e2e\u6211\u8ba2\u660e\u65e9\u7684\u7968", "\u7528\u6237\u504f\u597d\u9760\u7a97", "p")
        val child = (outcome as DispatchOutcome.Started).taskId
        assertEquals("p", rig.store.deskParent(child))
        assertEquals(listOf(Start("\u5e2e\u6211\u8ba2\u660e\u65e9\u7684\u7968", child, "\u7528\u6237\u504f\u597d\u9760\u7a97")), rig.starts)
        // \u6bcf\u4ef6\u6d3b\u90fd\u8fdb\u4e00\u4e2a\u65b0\u5efa\u7684\u7a7a\u5b50\u4f1a\u8bdd,\u4e0d\u4f1a\u843d\u8fdb\u5df2\u6709\u4efb\u52a1\u7684\u4f1a\u8bdd\u88ab\u5f53\u6210\u63d2\u8bdd\u3002
        val second = rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") as DispatchOutcome.Started
        assertTrue(second.taskId != child)
        assertNull(rig.starts.last().brief)
    }

    @Test fun noteIsCappedAtThisLayer() = runTest {
        val rig = Rig(this)
        rig.port.dispatch("\u67e5\u5929\u6c14", "\u8bf4".repeat(DESK_NOTE_MAX_CHARS + 50), "p")
        assertEquals(DESK_NOTE_MAX_CHARS, rig.starts.single().brief!!.length)
    }

    // \u622a\u65ad\u4e0d\u5207\u5f00\u4e00\u4e2a\u5b57\u7b26\u7684\u4e24\u534a(\u8868\u60c5\u7b49\u5360\u4e24\u4e2a char)\u3002
    @Test fun noteCapKeepsSurrogatePairsWhole() = runTest {
        val rig = Rig(this)
        rig.port.dispatch("\u67e5\u5929\u6c14", "a" + "\uD83D\uDE00".repeat(DESK_NOTE_MAX_CHARS), "p")
        val brief = rig.starts.single().brief!!
        assertEquals(DESK_NOTE_MAX_CHARS - 1, brief.length)
        assertFalse(brief.last().isHighSurrogate())
    }

    @Test fun queuedWhenParallelLimitReached() = runTest {
        val rig = Rig(this, limit = 1)
        rig.runs.value = listOf(FakeRun("other", TaskState.Running(1, "\u5728\u505a")))
        val outcome = rig.port.dispatch("\u67e5\u5929\u6c14", "", "p")
        assertEquals(DispatchOutcome.Queued((outcome as DispatchOutcome.Queued).taskId, 1), outcome)
        assertEquals(1, rig.port.queuePosition(outcome.taskId))
    }

    // \u521a\u6d3e\u51fa\u3001\u670d\u52a1\u8fd8\u6ca1\u767b\u8bb0\u7684\u4e5f\u5360\u7740\u4f4d\u7f6e,\u63a5\u8fde\u6d3e\u4e24\u4ef6\u4e0d\u4f1a\u90fd\u5f53\u6210\u5f00\u59cb\u4e86\u3002
    @Test fun unregisteredDispatchCountsTowardLimit() = runTest {
        val rig = Rig(this, limit = 1)
        assertTrue(rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") is DispatchOutcome.Started)
        assertEquals(1, (rig.port.dispatch("\u8ba2\u7968", "", "p") as DispatchOutcome.Queued).position)
    }

    @Test fun stateFollowsRegisteredRunUntilTerminal() = runTest {
        val rig = Rig(this)
        val child = (rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") as DispatchOutcome.Started).taskId
        val state = rig.port.state(child)!!
        assertEquals(TaskState.Idle, state.value)
        val run = FakeRun(child, TaskState.Running(1, "\u6253\u5f00\u5929\u6c14"))
        rig.runs.value = listOf(run)
        runCurrent()
        assertEquals(TaskState.Running(1, "\u6253\u5f00\u5929\u6c14"), state.value)

        run.flow.value = TaskState.WaitingInput("\u54ea\u4e2a\u57ce\u5e02?")
        assertTrue(rig.port.answer(child, "\u4e0a\u6d77"))
        assertEquals(listOf("\u4e0a\u6d77"), run.answered)
        assertFalse(rig.port.steer(child, "\u987a\u4fbf\u770b\u660e\u5929"))

        run.flow.value = TaskState.Running(2, "\u67e5\u4e0a\u6d77")
        runCurrent()
        assertTrue(rig.port.steer(child, "\u987a\u4fbf\u770b\u660e\u5929"))
        assertTrue(rig.port.cancel(child))
        assertTrue(run.cancelled)

        run.flow.value = TaskState.Succeeded("\u6674")
        runCurrent()
        assertEquals(TaskState.Succeeded("\u6674"), state.value)
        rig.runs.value = emptyList()
        assertFalse(rig.port.cancel(child))
    }

    @Test fun queuePositionFollowsServiceQueue() = runTest {
        val rig = Rig(this, limit = 1)
        val child = (rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") as DispatchOutcome.Started).taskId
        val queued = TaskState.Held(GateReason.queued("\u6392\u961f"))
        rig.runs.value = listOf(FakeRun("a", TaskState.Running(1, "x")), FakeRun("b", queued), FakeRun(child, queued))
        assertEquals(2, rig.port.queuePosition(child))
        assertNull(rig.port.queuePosition("a"))
    }

    @Test fun neverRegisteredBecomesFailed() = runTest {
        val rig = Rig(this, timeoutMs = 1_000)
        val child = (rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") as DispatchOutcome.Started).taskId
        val state = rig.port.state(child)!!
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(TaskState.Failed("\u6ca1\u5f00\u59cb", FailKind.Environment), state.value)
    }

    @Test fun startFailureReportsFailedAndLeavesNoChild() = runTest {
        val store = ConversationStore(tmp.newFolder())
        val port = AppDeskTaskPort(store, MutableStateFlow(emptyList()), { emptyList() }, { _, _, _ -> error("blocked") }, { 2 },
            backgroundScope, { "\u6ca1\u5f00\u59cb" }, { "\u4e2d\u65ad\u4e86" })
        assertEquals(DispatchOutcome.Failed("blocked"), port.dispatch("\u67e5\u5929\u6c14", "", "p"))
    }

    // \u91cd\u5f00\u4f1a\u8bdd\u65f6\u63a5\u56de:\u4e0d\u8ba4\u8bc6\u7684\u7f16\u53f7\u4e3a null;\u6302\u5728\u524d\u53f0\u4f1a\u8bdd\u4e0b\u3001\u4efb\u52a1\u5df2\u4e0d\u5728\u7684\u6309\u5b50\u4f1a\u8bdd\u8bb0\u4e0b\u7684\u7ed3\u5c40\u7ed9\u7ec8\u6001\u3002
    @Test fun restoredChildUsesRecordedOutcome() = runTest {
        val rig = Rig(this)
        assertNull(rig.port.state("stranger"))
        rig.store.append("c1", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        rig.store.setDeskParent("c1", "p")
        assertEquals(TaskState.Succeeded("\u6674"), rig.port.state("c1")!!.value)
        rig.store.append("c2", Turn("\u8ba2\u7968", "", "cancelled"))
        rig.store.setDeskParent("c2", "p")
        assertEquals(TaskState.Cancelled, rig.port.state("c2")!!.value)
    }

    // \u8fdb\u7a0b\u4e2d\u9014\u6ca1\u4e86\u7684\u5b50\u4f1a\u8bdd:\u4efb\u52a1\u4e0d\u5728\u3001\u4e5f\u6ca1\u8bb0\u4e0b\u7ed3\u5c40,\u76f4\u63a5\u7ed9\u4e2d\u65ad\u7684\u7ec8\u6001,\u4e0d\u7b49\u767b\u8bb0\u3001\u4e0d\u4f1a\u8fc7\u4e00\u5206\u949f\u540e\u62a5\u300c\u6ca1\u5f00\u59cb\u300d\u3002
    @Test fun adoptedChildWithoutRunOrRecordIsInterruptedAtOnce() = runTest {
        val rig = Rig(this, timeoutMs = 1_000)
        rig.store.setDeskParent("c3", "p")
        val state = rig.port.state("c3")!!
        assertEquals(TaskState.Failed("\u4e2d\u65ad\u4e86", FailKind.Interrupted), state.value)
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(TaskState.Failed("\u4e2d\u65ad\u4e86", FailKind.Interrupted), state.value)
    }

    // \u63a5\u56de\u7684\u5b50\u4f1a\u8bdd\u4e0d\u7b97\u300c\u521a\u6d3e\u51fa\u8fd8\u6ca1\u767b\u8bb0\u300d\u7684\u5360\u4f4d:\u4e0a\u9650 1 \u65f6\u4e5f\u7167\u6837\u80fd\u5f00\u59cb\u65b0\u7684\u3002
    @Test fun adoptedChildDoesNotHoldASlot() = runTest {
        val rig = Rig(this, limit = 1)
        rig.store.setDeskParent("c3", "p")
        rig.port.state("c3")
        assertTrue(rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") is DispatchOutcome.Started)
    }

    // \u63a5\u56de\u65f6\u4efb\u52a1\u8fd8\u5728\u670d\u52a1\u91cc:\u53ea\u6309\u670d\u52a1\u91cc\u90a3\u4efd\u8ba1\u6570,\u4e0d\u518d\u5f53\u6210\u6ca1\u767b\u8bb0\u7684\u591a\u7b97\u4e00\u6b21\u3002
    // \u7aef\u53e3\u53ea\u8ba4\u5b83\u8ddf\u7740\u7684\u90a3\u6b21\u8fd0\u884c:\u5b50\u4f1a\u8bdd\u91cc\u6536\u5c3e\u540e\u518d\u5f00\u7684\u53e6\u4e00\u4ef6(\u53e6\u4e00\u4e2a\u8fd0\u884c)\u4e0d\u7b97\u5b83\u5728\u8ddf\u3002
    @Test fun followedTaskOfIsBoundToTheRunItMirrors() = runTest {
        val rig = Rig(this)
        val child = (rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") as DispatchOutcome.Started).taskId
        assertNull(rig.port.followedTaskOf("k1"))
        val first = FakeRun(child, TaskState.Running(1, "\u6253\u5f00\u5929\u6c14"), key = "k1")
        rig.runs.value = listOf(first)
        runCurrent()
        assertEquals(child, rig.port.followedTaskOf("k1"))

        first.flow.value = TaskState.Succeeded("\u6674")
        runCurrent()
        rig.runs.value = listOf(FakeRun(child, TaskState.Running(1, "\u518d\u67e5\u4e00\u6b21"), key = "k2"))
        runCurrent()
        assertNull(rig.port.followedTaskOf("k2"))
        assertNull(rig.port.followedTaskOf("nope"))
    }

    // \u63a5\u56de\u7684:\u4efb\u52a1\u8fd8\u5728\u8dd1\u7684\u8ddf\u7740\u90a3\u6b21\u8fd0\u884c;\u5df2\u7ecf\u6536\u5c3e\u7684\u4e0d\u8ddf\u4efb\u4f55\u8fd0\u884c\u3002
    @Test fun adoptedChildIsBoundOnlyWhileItsRunIsLive() = runTest {
        val rig = Rig(this)
        rig.runs.value = listOf(FakeRun("c5", TaskState.Running(1, "\u5728\u505a"), key = "k5"))
        rig.store.setDeskParent("c5", "p")
        rig.store.setDeskParent("c6", "p")
        rig.store.append("c6", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        rig.port.state("c5")
        rig.port.state("c6")
        runCurrent()
        assertEquals("c5", rig.port.followedTaskOf("k5"))
        assertNull(rig.port.followedTaskOf("run-c6"))
    }

    @Test fun adoptedLiveChildIsCountedOnce() = runTest {
        val rig = Rig(this, limit = 2)
        rig.runs.value = listOf(FakeRun("c4", TaskState.Running(1, "\u5728\u505a")))
        rig.store.setDeskParent("c4", "p")
        assertEquals(TaskState.Running(1, "\u5728\u505a"), rig.port.state("c4")!!.value)
        assertTrue(rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") is DispatchOutcome.Started)
    }
    // \u5e26\u6587\u4ef6\u6d3e:\u5148\u5f00\u597d\u6302\u5728\u524d\u53f0\u4f1a\u8bdd\u4e0b\u7684\u5b50\u4f1a\u8bdd,\u6587\u4ef6\u653e\u597d\u540e\u624d\u5f00\u59cb,\u4ea4\u7ed9\u670d\u52a1\u7684\u662f\u653e\u597d\u540e\u7ed9\u51fa\u7684\u539f\u8bdd,\u6ca1\u6709\u8bf4\u660e
    @Test fun dispatchWithFilesOpensTheChildFirstAndStartsAfterPrepare() = runTest {
        val rig = Rig(this)
        var prepared: String? = null
        val outcome = rig.port.dispatchWithFiles("p") { child ->
            prepared = child
            assertEquals("p", rig.store.deskParent(child))
            assertTrue(rig.starts.isEmpty())
            "\u770b\u5408\u540c\n\u9644\u4ef6:/workspace/inbox/a.pdf(1 B)"
        }
        val child = (outcome as DispatchOutcome.Started).taskId
        assertEquals(prepared, child)
        assertEquals(listOf(Start("\u770b\u5408\u540c\n\u9644\u4ef6:/workspace/inbox/a.pdf(1 B)", child, null)), rig.starts)
        // \u5b83\u548c\u522b\u7684\u6d3e\u5355\u4e00\u6837\u5360\u5e76\u884c\u4f4d\u7f6e
        assertTrue(rig.port.dispatch("\u67e5\u5929\u6c14", "", "p") is DispatchOutcome.Started)
        assertTrue(rig.port.dispatch("\u8ba2\u7968", "", "p") is DispatchOutcome.Queued)
    }

    // \u6587\u4ef6\u6ca1\u653e\u8fdb\u53bb(\u6216\u51fa\u9519):\u4e0d\u4ea4\u7ed9\u670d\u52a1,\u5b50\u4f1a\u8bdd\u5220\u6389
    @Test fun dispatchWithFilesThatFailToPrepareLeaveNoChild() = runTest {
        val rig = Rig(this)
        var child: String? = null
        val outcome = rig.port.dispatchWithFiles("p") { child = it; null }
        assertTrue(outcome is DispatchOutcome.Failed)
        assertTrue(rig.starts.isEmpty())
        assertNull(rig.store.deskParent(child!!))
        val thrown = rig.port.dispatchWithFiles("p") { error("disk full") }
        assertEquals(DispatchOutcome.Failed("disk full"), thrown)
        assertTrue(rig.starts.isEmpty())
    }
}
