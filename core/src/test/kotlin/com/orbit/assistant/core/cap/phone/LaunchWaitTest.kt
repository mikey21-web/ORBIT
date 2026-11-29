package com.orbit.assistant.core.cap.phone

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.screen.uistate.APP_IN_USE_BY_OTHER_TASK
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.AppWait
import com.orbit.assistant.core.screen.uistate.ScreenPort
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** phone_launch_app \u7684 wait:\u53e6\u4e00\u4e2a\u4efb\u52a1\u7528\u7740\u8fd9\u4e2a App \u65f6,\u6a21\u578b\u53ef\u4ee5\u8981\u6c42\u7b49\u5b83\u653e\u5f00\u518d\u5f00\u3002 */
class LaunchWaitTest {
    /** \u7b2c\u4e00\u6b21\u6253\u5f00\u62a5\u88ab\u5360\u7528,\u4e4b\u540e\u7167 [busyTimes] \u6b21\u6570\u4e00\u76f4\u88ab\u5360;[wait] \u662f\u7b49\u7684\u7ed3\u679c\u3002 */
    private class BusyScreen(private val wait: AppWait, private var busyTimes: Int = 1) : ScreenPort by FakeScreen() {
        val calls = mutableListOf<String>()
        override suspend fun openApp(packageName: String, cold: Boolean): ActionResult {
            calls += "open $packageName"
            return if (busyTimes-- > 0) ActionResult.Failed(APP_IN_USE_BY_OTHER_TASK) else ActionResult.Ok()
        }
        override suspend fun awaitAppFree(packageName: String, userId: Int?, timeoutMs: Long): AppWait {
            calls += "wait $packageName $timeoutMs"
            return wait
        }
    }

    private suspend fun launch(screen: ScreenPort, args: String) =
        toolDispatcher(screen).execute(Part.ToolCall("l", "phone_launch_app", args))

    private fun error(r: com.orbit.assistant.core.tool.ToolExecution) = r.content["error"]?.jsonPrimitive?.content

    @Test fun withoutWaitTheInUseResultComesBackAtOnce() = runTest {
        val screen = BusyScreen(AppWait.Free)
        val r = launch(screen, """{"package":"com.example.chat"}""")
        assertEquals(APP_IN_USE_BY_OTHER_TASK, error(r))
        assertEquals(listOf("open com.example.chat"), screen.calls)
        // \u8bf4\u660e\u91cc\u544a\u8bc9\u6a21\u578b\u53ef\u4ee5\u8981\u6c42\u7b49
        assertTrue(r.content["message"]!!.jsonPrimitive.content.contains("wait"))
    }

    @Test fun waitOpensTheAppOnceItIsFree() = runTest {
        val screen = BusyScreen(AppWait.Free)
        val r = launch(screen, """{"package":"com.example.chat","wait":30}""")
        assertEquals("true", r.content["ok"]!!.jsonPrimitive.content)
        assertEquals(listOf("open com.example.chat", "wait com.example.chat 30000", "open com.example.chat"), screen.calls)
    }

    @Test fun mutualWaitFailsFastWithItsOwnCode() = runTest {
        val screen = BusyScreen(AppWait.WouldDeadlock)
        val r = launch(screen, """{"package":"com.example.chat","wait":60}""")
        assertEquals(LaunchApp.WAIT_WOULD_DEADLOCK, error(r))
        assertEquals(listOf("open com.example.chat", "wait com.example.chat 60000"), screen.calls)
    }

    @Test fun waitingTooLongSaysItIsStillInUse() = runTest {
        val screen = BusyScreen(AppWait.TimedOut)
        assertEquals(LaunchApp.WAIT_TIMED_OUT, error(launch(screen, """{"package":"com.example.chat","wait":5}""")))
    }

    /** \u6ca1\u88ab\u5360\u7740\u65f6 wait \u4e0d\u8d77\u4f5c\u7528;\u8d85\u8fc7\u4e0a\u9650\u7684\u7b49\u5f85\u662f\u53c2\u6570\u9519,\u4e0d\u6253\u5f00\u3002 */
    @Test fun waitIsBoundedAndOnlyUsedWhenBusy() = runTest {
        val free = BusyScreen(AppWait.Free, busyTimes = 0)
        assertEquals("true", launch(free, """{"package":"com.example.chat","wait":10}""").content["ok"]!!.jsonPrimitive.content)
        assertEquals(listOf("open com.example.chat"), free.calls)
        val tooLong = BusyScreen(AppWait.Free)
        val r = launch(tooLong, """{"package":"com.example.chat","wait":${LaunchApp.MAX_WAIT_S + 1}}""")
        assertEquals("invalid_arguments", error(r))
        assertEquals(emptyList<String>(), tooLong.calls)
    }
}
