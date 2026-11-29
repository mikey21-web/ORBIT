package com.orbit.assistant.workflow

import com.orbit.assistant.core.run.PauseFlag
import com.orbit.assistant.settings.AesGcmKeyCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator

/** \u6682\u505c Orbit \u65f6\u7684\u5de5\u4f5c\u6d41:\u4e0d\u5f00\u59cb\u3001\u4e0d\u7ee7\u7eed,\u5728\u8fdb\u884c\u7684\u5230\u4e0b\u4e00\u6b65\u5c31\u505c\u4e0b,\u6062\u590d\u540e\u4e0d\u81ea\u52a8\u63a5\u7740\u8dd1\u3002 */
class WorkflowPauseTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store() = WorkflowStore(File(tmp.root, "workflows.bin"), AesGcmKeyCipher { key }) { 1000L }
    private val steps = listOf(WorkflowStep(title = "Find", instruction = "Find materials"), WorkflowStep(title = "Plan", instruction = "Make a plan"))
    private var paused = false
    private val launched = mutableListOf<WorkflowDispatch>()

    private fun refused(action: () -> Unit) {
        try { action(); fail("expected Paused") } catch (e: WorkflowException) { assertEquals(WorkflowProblem.Paused, e.problem) }
    }

    @Test fun startIsRefusedWhilePaused() {
        val store = store()
        val runtime = WorkflowRuntime(store, PauseFlag { paused }) { launched += it }
        paused = true
        refused { runtime.start(store.saveTemplate("t", 0, "Study", steps), "x") }
        assertTrue(launched.isEmpty())
        assertTrue(store.data.value.runs.isEmpty())
    }

    @Test fun runningStepFinishingWhilePausedDoesNotDispatchTheNextStep() {
        val store = store()
        val runtime = WorkflowRuntime(store, PauseFlag { paused }) { launched += it }
        val id = runtime.start(store.saveTemplate("t", 0, "Study", steps), "trip")
        val first = launched.single()
        store.claim(first.attemptId)

        paused = true
        runtime.haltForPause()
        runtime.complete(first.attemptId, true, "Gathered")

        assertEquals(1, launched.size)
        assertEquals(WorkflowPhase.Paused, store.data.value.runs.single { it.id == id }.phase)
        // \u6682\u505c\u671f\u95f4\u4e0d\u80fd\u70b9\u7ee7\u7eed;\u6062\u590d\u540e\u4e5f\u4e0d\u4f1a\u81ea\u5df1\u8dd1,\u8981\u7528\u6237\u70b9\u7ee7\u7eed\u3002
        refused { runtime.resume(id) }
        paused = false
        runtime.retrySave()
        assertEquals(1, launched.size)
        runtime.resume(id)
        assertEquals(2, launched.size)
    }

    @Test fun dispatchedButUnclaimedStepIsMarkedPausedForReview() {
        val store = store()
        val runtime = WorkflowRuntime(store, PauseFlag { paused }) { launched += it }
        val id = runtime.start(store.saveTemplate("t", 0, "Study", steps), "trip")

        paused = true
        runtime.haltForPause()

        val run = store.data.value.runs.single { it.id == id }
        assertEquals(WorkflowPhase.Review, run.phase)
        assertEquals(PauseFlag.REASON, run.current?.problem)
        // \u4efb\u52a1\u670d\u52a1\u90a3\u8fb9\u665a\u5230\u7684\u300c\u56e0\u6682\u505c\u6ca1\u5f00\u59cb\u300d\u4e0d\u4f1a\u518d\u6539\u5b83\u3002
        runtime.complete(launched.single().attemptId, false, "", PauseFlag.REASON)
        assertEquals(WorkflowPhase.Review, store.data.value.runs.single { it.id == id }.phase)
    }
}
