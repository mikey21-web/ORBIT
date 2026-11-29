package com.orbit.assistant.takeover

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.tool.HandBackOutcome
import com.orbit.assistant.task.restorePipSound
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5f53\u524d\u754c\u9762\u662f\u7f51\u9875\u65f6,\u63a5\u7ba1\u628a\u540c\u4e00\u4e2a\u7f51\u9875\u6807\u7b7e\u62ff\u5230\u773c\u524d,\u4e0d\u632a App \u4efb\u52a1\u3002 */
class TakeoverWebTest {
    private class WebFake(val base: TakeoverControllerTest.FakePort = TakeoverControllerTest.FakePort()) : TakeoverPort by base {
        var web: Boolean? = true
        var busy = false
        override fun webBusy() = busy
        var counts = HandoverActivity(3, "\u767b\u5f55 - \u793a\u4f8b\u5546\u57ce")
        val log get() = base.log
        val results get() = base.results
        override suspend fun showWeb(reason: String, key: Int): Boolean? {
            val w = web ?: return null
            log += "showWeb:$reason:$key"
            return w
        }
        override suspend fun returnWeb(loggedIn: Boolean): HandoverActivity? {
            log += "returnWeb:$loggedIn"
            return counts
        }
    }

    private val port = WebFake()
    private lateinit var takeover: Takeover
    private val waiting = TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55")

    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        takeover = Takeover(port, backgroundScope) { testScheduler.currentTime }
        body()
    }

    @Test
    fun handOverShowsTheWebTabInsteadOfMovingTasks() = test {
        takeover.onState(waiting)
        assertTrue(takeover.handOver())
        assertEquals(listOf("showWeb:login:1"), port.log)
        assertEquals(Takeover.Stage.HandedOver, takeover.stage.value)
    }

    @Test
    fun handBackReturnsTheTabWithCountsAndMarksLogin() = test {
        takeover.onState(waiting)
        takeover.handOver()
        advanceTimeBy(5_000)
        assertTrue(takeover.handBack())
        assertEquals(listOf("showWeb:login:1", "returnWeb:true", "resume:complete"), port.log)
        val r = port.results.single()
        assertEquals(3, r.inputCount)
        assertEquals("\u767b\u5f55 - \u793a\u4f8b\u5546\u57ce", r.stoppedAt)
        assertEquals(5_000L, r.durationMs)
        assertEquals(Takeover.Stage.None, takeover.stage.value)
    }

    @Test
    fun finishedMyselfAlsoMarksLogin() = test {
        takeover.onState(waiting)
        takeover.handOver()
        takeover.finishedMyself()
        assertEquals("returnWeb:true", port.log[1])
        assertTrue(port.results.single().userFinished)
    }

    @Test
    fun skipReturnsTheTabWithoutCounts() = test {
        takeover.onState(waiting)
        takeover.handOver()
        takeover.skip()
        assertEquals(listOf("showWeb:login:1", "returnWeb:false", "resume:skipped"), port.log)
        assertNull(port.results.single().inputCount)
    }

    @Test
    fun putAsideGoesBackToWaitingAndCanHandOverAgain() = test {
        takeover.onState(waiting)
        takeover.handOver()
        assertTrue(takeover.putAside())
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertEquals(listOf("showWeb:login:1", "returnWeb:false"), port.log)
        assertTrue(port.results.isEmpty())
        assertTrue(takeover.handOver())
        assertEquals("showWeb:login:1", port.log.last())
        assertTrue(takeover.handBack())
        assertEquals(HandBackOutcome.complete, port.results.single().outcome)
    }

    @Test
    fun putAsideKeepsWaitingAndDoesNotTimeOut() = test {
        takeover.onState(waiting)
        takeover.handOver()
        takeover.putAside()
        advanceTimeBy(Takeover.TAKEOVER_WAIT_TIMEOUT_MS + 1)
        runCurrent()
        assertTrue(port.results.isEmpty())
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertTrue(takeover.handOver())
        assertTrue(takeover.handBack())
        assertEquals(HandBackOutcome.complete, port.results.single().outcome)
    }

    @Test
    fun putAsideOnlyWhileHandedOver() = test {
        assertFalse(takeover.putAside())
        takeover.onState(waiting)
        assertFalse(takeover.putAside())
        takeover.handOver()
        assertFalse(takeover.putAside(key = 99))
    }

    @Test
    fun pipUnmuteDuringWebHandoverFallsBackToPhone() = test {
        takeover.onState(waiting)
        takeover.handOver()
        var phoneCalls = 0
        restorePipSound(takeover) { phoneCalls++ }
        assertEquals(1, phoneCalls)
        assertEquals(listOf("showWeb:login:1"), port.log)
    }

    @Test
    fun failedToShowStaysWaiting() = test {
        port.web = false
        takeover.onState(waiting)
        assertFalse(takeover.handOver())
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertEquals(Takeover.Problem.MoveToMainFailed, takeover.problem.value)
    }

    @Test
    fun busyLoginScreenIsReportedAsBusyNotAsAFailedMove() = test {
        port.web = false
        port.busy = true
        takeover.onState(waiting)
        assertFalse(takeover.handOver())
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertEquals(Takeover.Problem.WebBusy, takeover.problem.value)
    }

    @Test
    fun cancelReturnsTheTab() = test {
        takeover.onState(waiting)
        takeover.handOver()
        takeover.cancel()
        assertEquals(listOf("showWeb:login:1", "returnWeb:false", "cancel"), port.log)
    }

    /** \u5e76\u884c\u7684\u4e24\u4e2a\u4efb\u52a1\u90fd\u8981\u63a5\u7ba1:\u540c\u4e00\u65f6\u95f4\u53ea\u6709\u6392\u5728\u6700\u524d\u7684\u80fd\u628a\u4e1c\u897f\u62ff\u5230\u4e3b\u5c4f,\u7f51\u9875\u7684\u4e5f\u4e00\u6837\u3002 */
    @Test
    fun webTakeoverWaitsItsTurnInTheQueue() = runTest {
        val queue = TakeoverQueue()
        val phoneRun = TakeoverControllerTest.FakePort()
        val first = Takeover(phoneRun, backgroundScope, queue) { testScheduler.currentTime }
        val webRun = WebFake()
        val second = Takeover(webRun, backgroundScope, queue) { testScheduler.currentTime }
        first.onState(TaskState.WaitingTakeover("captcha", "\u6ed1\u5757"))
        second.onState(waiting)
        assertFalse(second.handOver())
        assertTrue(webRun.log.none { it.startsWith("showWeb") })
        assertTrue(first.handOver())
        first.handBack()
        assertTrue(second.handOver())
        assertEquals("showWeb:login:1", webRun.log.single())
    }

    @Test
    fun phoneSurfaceStillMovesTasks() = test {
        port.web = null
        takeover.onState(waiting)
        takeover.handOver()
        assertEquals(listOf("toMain:1", "unmute:a.app"), port.log)
    }
}
