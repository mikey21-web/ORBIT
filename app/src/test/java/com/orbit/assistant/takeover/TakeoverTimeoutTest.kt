package com.orbit.assistant.takeover

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.tool.HandBackOutcome
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TakeoverTimeoutTest {
    private val port = TakeoverControllerTest.FakePort()
    private val waiting = TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55")

    private fun TestScope.takeover() = Takeover(port, backgroundScope) { testScheduler.currentTime }

    @Test
    fun waitingRemindsWithoutEndingTheTask() = runTest {
        var reminders = 0
        val t = Takeover(port, backgroundScope, now = { testScheduler.currentTime }, remind = { reminders++ })
        t.onState(waiting)
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS - 1)
        testScheduler.runCurrent()
        assertTrue(port.log.isEmpty())
        assertEquals(0, reminders)
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS + 1)
        testScheduler.runCurrent()
        assertTrue(port.log.isEmpty())
        assertTrue(port.results.isEmpty())
        assertEquals(2, reminders)
        assertEquals(Takeover.Stage.Waiting, t.stage.value)
    }

    @Test
    fun noTimeoutWhileHandedOver() = runTest {
        val t = takeover()
        t.onState(waiting)
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS / 2)
        t.handOver()
        port.log.clear()
        // \u4eba\u5728\u4e3b\u5c4f\u4e0a\u64cd\u4f5c,\u591a\u4e45\u90fd\u4e0d\u628a App \u62bd\u8d70
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS * 4)
        testScheduler.runCurrent()
        assertTrue(port.log.isEmpty())
        assertEquals(Takeover.Stage.HandedOver, t.stage.value)
        assertTrue(t.handBack())
        assertEquals(HandBackOutcome.complete, port.results.single().outcome)
    }

    @Test
    fun waitingDoesNotMoveTheApp() = runTest {
        val t = takeover()
        t.onState(waiting)
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS + 1)
        testScheduler.runCurrent()
        // \u63d0\u9192\u4e0d\u632a\u52a8\u3001\u4e0d\u6539\u58f0\u97f3\uff0c\u4e5f\u4e0d\u7ed3\u675f\u7b49\u5f85\u3002
        assertTrue(port.log.isEmpty())
        assertEquals(TakeoverControllerTest.AGENT, port.displays[1])
        assertEquals(Takeover.Stage.Waiting, t.stage.value)
    }

    @Test
    fun answeredTakeoverDoesNotTimeOutLater() = runTest {
        val t = takeover()
        t.onState(waiting)
        t.skip()
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS * 2)
        testScheduler.runCurrent()
        assertEquals(listOf("resume:skipped"), port.log)
    }

    @Test
    fun newWaitRestartsReminders() = runTest {
        var reminders = 0
        val t = Takeover(port, backgroundScope, now = { testScheduler.currentTime }, remind = { reminders++ })
        t.onState(waiting)
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS - 1_000)
        t.handBack()
        t.onState(TaskState.Running(4, "phone_observe"))
        t.onState(TaskState.WaitingTakeover("login", "\u8bf7\u518d\u767b\u5f55\u4e00\u6b21"))
        testScheduler.advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS - 1)
        testScheduler.runCurrent()
        assertEquals(listOf("resume:complete"), port.log)
        assertEquals(0, reminders)
        testScheduler.advanceTimeBy(1)
        testScheduler.runCurrent()
        assertEquals(listOf("resume:complete"), port.log)
        assertEquals(1, reminders)
        assertEquals(Takeover.Stage.Waiting, t.stage.value)
    }
}
