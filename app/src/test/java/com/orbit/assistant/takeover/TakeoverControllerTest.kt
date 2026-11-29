package com.orbit.assistant.takeover

import com.orbit.assistant.cap.phone.a11y.AndroidScreen.TargetApp
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.tool.HandBack
import com.orbit.assistant.core.tool.HandBackOutcome
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.task.restorePipSound
import com.orbit.assistant.task.restoreTargetApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TakeoverControllerTest {
    /** \u865a\u62df\u5c4f\u662f 9 \u53f7\u5c4f,\u4e3b\u5c4f 0 \u53f7\u3002\u4efb\u52a1 1 \u662f phone_launch_app \u6253\u5f00\u7684 App,\u4efb\u52a1 2 \u662f\u5b83\u53e6\u5f00\u7684\u767b\u5f55\u9875\u3002 */
    internal class FakePort : TakeoverPort {
        val log = mutableListOf<String>()
        val displays = mutableMapOf(1 to AGENT)
        val packages = mutableMapOf(1 to "a.app")
        private val targetApp = MutableStateFlow<TargetApp?>(TargetApp("a.app", 1))
        var target: Int
            get() = targetApp.value?.taskId ?: -1
            set(value) { targetApp.value = TargetApp("a.app", value).takeIf { value >= 0 } }
        var moveToMainOk = true
        var moveBackOk = true
        override suspend fun agentTopTask() = displays.filterValues { it == AGENT }.keys.maxOrNull() ?: -1
        override suspend fun targetTask() = target
        override fun targetPackage() = if (target >= 0) "a.app" else null
        override suspend fun packageOf(taskId: Int) = packages[taskId]
        override suspend fun displayOf(taskId: Int) = displays[taskId] ?: -1
        override suspend fun moveToMain(taskId: Int): Boolean {
            log += "toMain:$taskId"
            if (moveToMainOk) displays[taskId] = 0
            return moveToMainOk
        }
        override suspend fun moveBack(taskId: Int): Boolean {
            log += "back:$taskId"
            if (moveBackOk) displays[taskId] = AGENT
            return moveBackOk
        }
        private val shell = object : IOrbitShell.Default() {
            override fun displayOfTask(taskId: Int) = displays[taskId] ?: -1

            override fun findTaskForPackage(packageName: String, userId: Int, displayId: Int): IntArray {
                val task = displays.entries.firstOrNull { packages[it.key] == packageName }
                return if (task == null) intArrayOf() else intArrayOf(task.key, task.value)
            }
        }
        override suspend fun restoreTarget() =
            restoreTargetApp(targetApp, shell, AGENT, fromMainOnly = true, moveBack = ::moveBack) {
                log += "reopen:${it.packageName}"
                ActionResult.Failed("app_not_found")
            }
        override fun setSound(packageName: String, on: Boolean) { log += (if (on) "unmute:" else "mute:") + packageName }
        override fun unmute(packageName: String) { log += "pip-unmute:$packageName" }
        val results = mutableListOf<HandBack>()
        var watching: String? = null
        var activity = HandoverActivity(0, null)
        override fun watchInput(packageName: String) { watching = packageName }
        override suspend fun handoverActivity() = activity.takeIf { watching != null }
        override fun stopWatching() { watching = null }
        override suspend fun resume(result: HandBack) {
            results += result
            log += "resume:${result.outcome}" + if (result.userFinished) "/finished" else ""
        }
        override fun cancel() { log += "cancel" }
    }

    internal companion object { const val AGENT = 9 }

    private val port = FakePort()
    private lateinit var takeover: Takeover

    /** \u6bcf\u4e2a\u7528\u4f8b\u5728\u81ea\u5df1\u7684\u6d4b\u8bd5\u8c03\u5ea6\u5668\u4e0a\u5efa\u63a5\u7ba1,\u8ba1\u65f6\u7528\u865a\u62df\u65f6\u95f4\u3002 */
    private fun test(body: suspend TestScope.() -> Unit) = runTest {
        takeover = Takeover(port, backgroundScope) { testScheduler.currentTime }
        body()
    }

    private val waiting = TaskState.WaitingTakeover("captcha", "\u8bf7\u62d6\u52a8\u6ed1\u5757")

    @Test
    fun handOverMovesToMainAndRestoresSound() = test {
        takeover.onState(waiting)
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertTrue(takeover.handOver())
        assertEquals(listOf("toMain:1", "unmute:a.app"), port.log)
        assertEquals(Takeover.Stage.HandedOver, takeover.stage.value)
        assertTrue(takeover.handedOver)
    }

    @Test
    fun handOverMovesTheTopTaskAndItsPackage() = test {
        // \u767b\u5f55\u9875\u7531\u53e6\u4e00\u4e2a App \u5728\u65b0\u4efb\u52a1\u91cc\u6253\u5f00,\u76d6\u5728\u4e0a\u9762
        port.displays[2] = AGENT
        port.packages[2] = "login.app"
        takeover.onState(waiting)
        takeover.handOver()
        assertEquals(listOf("toMain:2", "unmute:login.app"), port.log)
        port.log.clear()
        takeover.handBack()
        assertEquals(listOf("back:2", "mute:login.app", "mute:a.app", "resume:complete"), port.log)
    }

    @Test
    fun handBackMovesBackRemutesThenResumes() = test {
        takeover.onState(waiting)
        takeover.handOver()
        port.log.clear()
        assertTrue(takeover.handBack())
        assertEquals(listOf("back:1", "mute:a.app", "resume:complete"), port.log)
        assertEquals(Takeover.Stage.None, takeover.stage.value)
        assertFalse(takeover.handedOver)
    }

    @Test
    fun handBackMovesReplacementTargetAndUpdatesItsId() = test {
        takeover.onState(waiting)
        assertTrue(takeover.handOver())
        port.displays.remove(1)
        port.packages.remove(1)
        port.displays[3] = 0
        port.packages[3] = "a.app"
        port.log.clear()

        assertTrue(takeover.handBack())

        assertEquals(AGENT, port.displays[3])
        assertEquals(3, port.target)
        assertEquals(listOf("back:3", "mute:a.app", "resume:complete"), port.log)
    }

    @Test
    fun handBackResumesWithRestoreFailureWhenTargetCannotBeReopened() = test {
        takeover.onState(waiting)
        assertTrue(takeover.handOver())
        port.displays.remove(1)
        port.log.clear()

        assertTrue(takeover.handBack())

        assertEquals(Takeover.Stage.None, takeover.stage.value)
        assertNull(takeover.problem.value)
        assertTrue(port.results.single().appReturnFailure.orEmpty().contains("a.app"))
        assertEquals(listOf("reopen:a.app", "mute:a.app", "resume:complete"), port.log)
    }

    @Test
    fun moveBackOfVanishedTaskStillResumes() = test {
        port.displays[2] = AGENT
        port.packages[2] = "a.app"
        takeover.onState(waiting)
        takeover.handOver()
        // \u7528\u6237\u5728\u4e3b\u5c4f\u628a\u4ed8\u6b3e\u9875\u529e\u5b8c,\u9875\u9762\u81ea\u5df1\u5173\u6389\u4e86:\u4efb\u52a1 2 \u4e0d\u5728\u4e86
        port.displays.remove(2)
        port.log.clear()
        assertTrue(takeover.handBack())
        assertEquals(listOf("mute:a.app", "resume:complete"), port.log)
        assertNull(takeover.problem.value)
    }

    @Test
    fun originalTaskLeftOnMainScreenIsMovedBackToo() = test {
        port.displays[2] = AGENT
        port.packages[2] = "a.app"
        takeover.onState(waiting)
        takeover.handOver()
        // \u9875\u9762\u5173\u6389\u540e,\u7528\u6237\u5728\u4e3b\u5c4f\u56de\u5230\u4e86\u8fd9\u4e2a App \u7684\u539f\u4efb\u52a1
        port.displays.remove(2)
        port.displays[1] = 0
        port.log.clear()
        assertTrue(takeover.handBack())
        assertEquals(listOf("back:1", "mute:a.app", "resume:complete"), port.log)
    }

    @Test
    fun finishedMyselfMovesBackAndAsksOnlyToVerify() = test {
        takeover.onState(waiting)
        takeover.handOver()
        port.log.clear()
        assertTrue(takeover.finishedMyself())
        assertEquals(listOf("back:1", "mute:a.app", "resume:complete/finished"), port.log)
        assertEquals(Takeover.Stage.None, takeover.stage.value)
    }

    @Test
    fun finishedMyselfWithoutHandOverResumesWithoutMoving() = test {
        // \u7528\u6237\u53ef\u80fd\u5728\u522b\u5904(\u53e6\u4e00\u53f0\u8bbe\u5907\u3001\u7535\u8111)\u529e\u5b8c\u4e86,\u6ca1\u70b9\u300c\u6211\u6765\u5904\u7406\u300d
        takeover.onState(waiting)
        assertTrue(takeover.finishedMyself())
        assertEquals(listOf("resume:complete/finished"), port.log)
    }

    @Test
    fun handOverWithNoAppStillHandsOver() = test {
        port.displays.clear()
        port.target = -1
        takeover.onState(waiting)
        assertTrue(takeover.handOver())
        assertTrue(takeover.handBack())
        assertEquals(listOf("resume:complete"), port.log)
    }

    @Test
    fun cancelWhileWaiting() = test {
        takeover.onState(waiting)
        takeover.cancel()
        assertEquals(listOf("cancel"), port.log)
        assertEquals(Takeover.Stage.None, takeover.stage.value)
    }

    @Test
    fun cancelWhileHandedOverLeavesAppOnMainScreen() = test {
        takeover.onState(waiting)
        takeover.handOver()
        port.log.clear()
        takeover.cancel()
        assertEquals(listOf("cancel"), port.log)
        assertEquals(0, port.displays[1])
        assertEquals(Takeover.Stage.None, takeover.stage.value)
    }

    @Test
    fun cancelWithoutTakeoverStillCancels() = test {
        takeover.onState(TaskState.Running(3, "phone_tap"))
        takeover.cancel()
        assertEquals(listOf("cancel"), port.log)
    }

    @Test
    fun failedMoveToMainStaysWaitingAndSaysSo() = test {
        takeover.onState(waiting)
        port.moveToMainOk = false
        assertFalse(takeover.handOver())
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertEquals(Takeover.Problem.MoveToMainFailed, takeover.problem.value)
        assertFalse(takeover.handedOver)
        assertEquals(listOf("toMain:1"), port.log)

        port.moveToMainOk = true
        assertTrue(takeover.handOver())
        assertNull(takeover.problem.value)
    }

    @Test
    fun failedMoveBackKeepsUserInChargeAndDoesNotResume() = test {
        takeover.onState(waiting)
        takeover.handOver()
        port.log.clear()
        port.moveBackOk = false
        assertFalse(takeover.handBack())
        assertEquals(listOf("back:1"), port.log)
        assertEquals(Takeover.Stage.HandedOver, takeover.stage.value)
        assertEquals(Takeover.Problem.MoveBackFailed, takeover.problem.value)

        port.moveBackOk = true
        port.log.clear()
        assertTrue(takeover.handBack())
        assertEquals(listOf("back:1", "mute:a.app", "resume:complete"), port.log)
        assertNull(takeover.problem.value)
    }

    @Test
    fun actionsIgnoredWhenNotWaitingForTakeover() = test {
        takeover.onState(TaskState.Running(2, "phone_observe"))
        assertFalse(takeover.handOver())
        assertFalse(takeover.handBack())
        assertFalse(takeover.finishedMyself())
        assertTrue(port.log.isEmpty())
    }

    @Test
    fun handOverTwiceMovesOnce() = test {
        takeover.onState(waiting)
        takeover.handOver()
        assertFalse(takeover.handOver())
        assertEquals(listOf("toMain:1", "unmute:a.app"), port.log)
    }

    @Test
    fun pipUnmuteWithoutRealHandoverFallsBackToPhone() = test {
        var phoneCalls = 0
        takeover.onState(TaskState.Running(1, "phone_observe"))
        restorePipSound(takeover) { phoneCalls++ }
        assertEquals(1, phoneCalls)
        // \u63a5\u7ba1\u5bf9\u8c61\u4e00\u76f4\u5b58\u5728;\u5373\u4f7f\u6b63\u5728\u7b49\u5f85\u7528\u6237,\u666e\u901a\u5f53\u524d App \u4ecd\u8d70 phone/AppMuter
        takeover.onState(waiting)
        restorePipSound(takeover) { phoneCalls++ }
        assertEquals(2, phoneCalls)
        assertTrue(port.log.isEmpty())
    }

    @Test
    fun pipUnmuteDuringAppHandoverUsesTakeoverAndRepeatedClicksRetry() = test {
        takeover.onState(waiting)
        takeover.handOver()
        port.log.clear()
        var phoneCalls = 0
        restorePipSound(takeover) { phoneCalls++ }
        restorePipSound(takeover) { phoneCalls++ }
        assertEquals(listOf("pip-unmute:a.app", "pip-unmute:a.app"), port.log)
        assertEquals(0, phoneCalls)
    }

    @Test
    fun pipUnmuteDuringHandoverWithoutAppFallsBackToPhone() = test {
        port.displays.clear()
        port.target = -1
        takeover.onState(waiting)
        takeover.handOver()
        var phoneCalls = 0
        restorePipSound(takeover) { phoneCalls++ }
        assertEquals(1, phoneCalls)
        assertTrue(port.log.isEmpty())
    }

    @Test
    fun republishingTheAnsweredTakeoverDoesNotReArm() = test {
        takeover.onState(waiting)
        takeover.handBack()
        // \u5faa\u73af\u8fd8\u6ca1\u628a\u72b6\u6001\u6539\u6210 Running \u65f6,\u540c\u4e00\u4e2a\u7b49\u5f85\u72b6\u6001\u53ef\u80fd\u88ab\u518d\u6b21\u53d1\u5e03
        takeover.onState(waiting)
        assertEquals(Takeover.Stage.None, takeover.stage.value)
        assertFalse(takeover.handBack())
    }

    @Test
    fun secondIdenticalTakeoverAfterResumeIsArmed() = test {
        takeover.onState(waiting)
        takeover.handBack()
        takeover.onState(TaskState.Running(5, "phone_observe"))
        // \u4e0e\u4e0a\u4e00\u6b21\u5185\u5bb9\u76f8\u540c\u7684\u65b0\u4e00\u6b21\u63a5\u7ba1\u7167\u5e38\u8fdb\u5165\u7b49\u5f85
        takeover.onState(TaskState.WaitingTakeover("captcha", "\u8bf7\u62d6\u52a8\u6ed1\u5757"))
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertTrue(takeover.handBack())
    }

    @Test
    fun taskEndingClearsStage() = test {
        takeover.onState(waiting)
        takeover.handOver()
        takeover.onState(TaskState.Cancelled)
        assertEquals(Takeover.Stage.None, takeover.stage.value)
        assertFalse(takeover.handedOver)
    }

    @Test
    fun staleWaitKeyIsIgnored() = test {
        takeover.onState(waiting)
        val first = takeover.waitKey
        assertTrue(takeover.skip(first))
        takeover.onState(TaskState.Running(3, "phone_tap"))
        val second = TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55")
        takeover.onState(second)
        assertTrue(takeover.waitKey != first)
        // \u4e0a\u4e00\u6b21\u7b49\u5f85\u9057\u7559\u7684\u70b9\u51fb:\u4e0d\u52a8\u4f5c
        assertFalse(takeover.handOver(first))
        assertFalse(takeover.skip(first))
        assertEquals(Takeover.Stage.Waiting, takeover.stage.value)
        assertTrue(takeover.handOver(takeover.waitKey))
        assertFalse(takeover.handBack(first))
        assertFalse(takeover.finishedMyself(first))
        assertEquals(Takeover.Stage.HandedOver, takeover.stage.value)
        assertTrue(takeover.handBack(takeover.waitKey))
    }

    @Test
    fun skipReturnsSkipped() = test {
        takeover.onState(waiting)
        assertTrue(takeover.skip())
        assertEquals(listOf("resume:skipped"), port.log)
        assertEquals(HandBack(HandBackOutcome.skipped), port.results.single())
        assertEquals(Takeover.Stage.None, takeover.stage.value)
    }

    @Test
    fun skipWhileHandedOverMovesAppBackFirst() = test {
        takeover.onState(waiting)
        takeover.handOver()
        port.log.clear()
        port.moveBackOk = false
        // \u632a\u4e0d\u56de:\u4fdd\u6301\u539f\u72b6,\u7528\u6237\u8fd8\u5728\u4e3b\u5c4f\u4e0a
        assertFalse(takeover.skip())
        assertEquals(listOf("back:1"), port.log)
        assertEquals(Takeover.Stage.HandedOver, takeover.stage.value)
        assertEquals(Takeover.Problem.MoveBackFailed, takeover.problem.value)

        port.moveBackOk = true
        port.log.clear()
        assertTrue(takeover.skip())
        assertEquals(listOf("back:1", "mute:a.app", "resume:skipped"), port.log)
        assertEquals(AGENT, port.displays[1])
        assertNull(port.watching)
    }

    @Test
    fun handBackReportsActivityOfHandedOverApp() = test {
        port.displays[2] = AGENT
        port.packages[2] = "login.app"
        takeover.onState(waiting)
        takeover.handOver()
        assertEquals("login.app", port.watching)
        port.activity = HandoverActivity(3, "\u767b\u5f55")
        testScheduler.advanceTimeBy(42_000)
        assertTrue(takeover.handBack())
        assertEquals(HandBack(HandBackOutcome.complete, durationMs = 42_000, inputCount = 3, stoppedAt = "\u767b\u5f55"), port.results.single())
        assertNull(port.watching)
    }

    @Test
    fun failedMoveBackKeepsCounting() = test {
        takeover.onState(waiting)
        takeover.handOver()
        port.moveBackOk = false
        takeover.handBack()
        assertEquals("a.app", port.watching)
    }

    @Test
    fun cancelStopsCounting() = test {
        takeover.onState(waiting)
        takeover.handOver()
        takeover.cancel()
        assertNull(port.watching)
    }

    @Test
    fun handBackWithoutHandOverHasNoCounts() = test {
        takeover.onState(waiting)
        assertTrue(takeover.handBack())
        assertEquals(HandBack(HandBackOutcome.complete), port.results.single())
    }
}
