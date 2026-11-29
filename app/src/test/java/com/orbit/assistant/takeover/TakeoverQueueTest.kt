package com.orbit.assistant.takeover

import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TakeoverQueueTest {
    // \u4e3b\u5c4f\u4e00\u6b21\u53ea\u4ea4\u4e00\u4e2a App:\u7b2c\u4e8c\u4e2a\u4efb\u52a1\u7684\u63a5\u7ba1\u6392\u5728\u7b2c\u4e00\u4e2a\u540e\u9762
    @Test fun secondWaitsForFirst() = runTest {
        val queue = TakeoverQueue()
        val portA = TakeoverControllerTest.FakePort()
        val portB = TakeoverControllerTest.FakePort()
        val a = Takeover(portA, backgroundScope, queue) { testScheduler.currentTime }
        val b = Takeover(portB, backgroundScope, queue) { testScheduler.currentTime }
        a.onState(TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55"))
        b.onState(TaskState.WaitingTakeover("captcha", "\u8bf7\u62d6\u52a8\u6ed1\u5757"))
        assertTrue(queue.isFirst(a))
        assertEquals(1, queue.behind(a))

        assertFalse(b.handOver())
        assertEquals(Takeover.Stage.Waiting, b.stage.value)
        assertTrue(portB.log.isEmpty())

        assertTrue(a.handOver())
        assertTrue(a.handBack())
        assertTrue(queue.isFirst(b))
        assertEquals(0, queue.behind(b))
        assertTrue(b.handOver())
        assertEquals(listOf("toMain:1", "unmute:a.app"), portB.log)
    }

    // \u6392\u5728\u540e\u9762\u7684\u63a5\u7ba1\u4e0d\u63d0\u9192\uff1b\u8f6e\u5230\u6700\u524d\u540e\u624d\u5f00\u59cb\u8ba1\u7b97\u63d0\u9192\u95f4\u9694\uff0c\u63d0\u9192\u4e0d\u4f1a\u628a\u7b49\u5f85\u53d8\u6210\u8d85\u65f6\u3002
    @Test fun queuedTakeoverStartsRemindersAtTheFront() = runTest {
        val queue = TakeoverQueue()
        val portA = TakeoverControllerTest.FakePort()
        val portB = TakeoverControllerTest.FakePort()
        var reminders = 0
        val a = Takeover(portA, backgroundScope, queue) { testScheduler.currentTime }
        val b = Takeover(portB, backgroundScope, queue, now = { testScheduler.currentTime }, remind = { reminders++ })
        a.onState(TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55"))
        b.onState(TaskState.WaitingTakeover("captcha", "\u8bf7\u62d6\u52a8\u6ed1\u5757"))
        assertTrue(a.handOver())
        advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS + 1_000)
        runCurrent()
        assertEquals(Takeover.Stage.Waiting, b.stage.value)
        assertTrue(portB.results.isEmpty())
        assertEquals(0, reminders)

        assertTrue(a.handBack())
        runCurrent()
        advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS - 1_000)
        runCurrent()
        assertTrue(portB.results.isEmpty())
        assertEquals(0, reminders)
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(portB.results.isEmpty())
        assertEquals(Takeover.Stage.Waiting, b.stage.value)
        assertEquals(1, reminders)
    }
}
