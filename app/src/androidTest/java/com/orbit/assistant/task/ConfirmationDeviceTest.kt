package com.orbit.assistant.task

import org.junit.Rule
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.DeviceTaskState
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.task.ScriptedModel
import com.orbit.assistant.task.TaskService
import android.util.Log
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.task.testTasks
import com.orbit.assistant.task.TaskEnvironment

/**
 * \u771f\u673a\u6d4b\u8bd5:\u811a\u672c\u6a21\u578b\u5728\u865a\u62df\u5c4f\u7684\u8bbe\u7f6e\u91cc\u7533\u62a5\u4e00\u6b21\u82b1\u94b1\u7684\u64cd\u4f5c(\u53ea\u662f\u7533\u62a5,\u4ece\u4e0d\u771f\u7684\u53bb\u505a;\u53ea\u6709\u82b1\u94b1\u8981\u540c\u610f,\u7533\u62a5\u90fd\u5e26\u91d1\u989d),
 * \u68c0\u67e5\u9ad8\u4f18\u5148\u7ea7\u901a\u77e5\u7684\u6807\u9898\u3001\u6b63\u6587\u548c\u300c\u540c\u610f\u300d\u300c\u4e0d\u540c\u610f\u300d\u6309\u94ae,\u4ee5\u53ca\u4e0d\u540c\u610f\u3001\u540c\u610f\u3001\u8bc4\u6d4b\u81ea\u52a8\u62d2\u7edd\u4e09\u6761\u8def\u3002
 * \u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002
 */
@RunWith(AndroidJUnit4::class)
class ConfirmationDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var shell: IOrbitShell
    // \u754c\u9762\u53d1\u8d77\u7684\u4efb\u52a1\u5728\u7b2c\u4e00\u4e2a\u5de5\u5177\u8c03\u7528\u524d\u53e6\u95ee\u4e00\u6b21\u610f\u56fe(\u6ca1\u914d\u8f7b\u91cf\u6a21\u578b\u65f6\u95ee\u7684\u5c31\u662f\u8fd9\u4e2a\u6a21\u578b):\u56fa\u5b9a\u7b54 ACT,\u4e0d\u5360\u811a\u672c
    private val model = ScriptedModel().apply { intent = "ACT" }
    private var appTask = -1

    @Before
    fun setUp() {
        shell = DeviceSupport.shell()
        DeviceSupport.service()
        sh("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        testTasks.modelFactory = { _, _ -> model }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
    }

    @After
    fun tearDown() {
        testTasks.evalHooks.reset()
        TaskService.cancel(context)
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        pollUntil(10_000) { DeviceTaskState.busy.value.takeIf { !it } }
        if (appTask >= 0 && shell.topTaskId(Display.DEFAULT_DISPLAY) == appTask) sh("am force-stop $SETTINGS")
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    private fun TaskState.running() = this !is TaskState.Succeeded && this !is TaskState.Failed && this !is TaskState.Cancelled

    private fun awaitState(predicate: (TaskState) -> Boolean): TaskState =
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf(predicate) } ?: error("state never matched: ${DeviceTaskState.state.value}")

    private fun attention(): Notification? = context.getSystemService(NotificationManager::class.java).activeNotifications
        .firstOrNull { it.notification.channelId == TaskService.CHANNEL_ATTENTION && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        ?.notification

    private fun lastToolResult(call: ScriptedModel.Call): String =
        call.messages.last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single().content

    /** \u5728\u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u8bbe\u7f6e,\u7136\u540e\u7533\u62a5\u300c\u4e0b\u5355\u300d;\u8fd4\u56de\u65f6\u4efb\u52a1\u6b63\u7b49\u7528\u6237\u540c\u610f\u3002 */
    private fun startAndRequest() {
        TaskService.start(context, "\u6d4b\u8bd5\u786e\u8ba4\u5173\u5361")
        assertEquals(1, model.awaitCall().number)
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        assertEquals(2, model.awaitCall().number)
        appTask = shell.topTaskId(testTasks.agentDisplayId.value)
        model.feed("request_confirmation", """{"action":"order","target":"\u6d4b\u8bd5\u9879","content":"\u4e70\u6d4b\u8bd5\u9879\n\u7b2c\u4e8c\u884c","amount":"¥25","app":"$SETTINGS"}""")
        awaitState { it is TaskState.WaitingConfirmation }
    }

    @Test
    fun notificationHasApproveDecline() {
        startAndRequest()
        val n = pollUntil(5_000) { attention()?.takeIf { it.actions?.size == 2 } } ?: error("no confirmation notification")
        assertEquals("\u8981\u4f60\u540c\u610f:\u4e0b\u5355", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(text, text.startsWith("\u5728 ") && "\u5bf9\u8c61:\u6d4b\u8bd5\u9879" in text && "\u5185\u5bb9:\u4e70\u6d4b\u8bd5\u9879 \u7b2c\u4e8c\u884c" in text && "\u91d1\u989d:¥25" in text)
        assertEquals(listOf("\u540c\u610f", "\u4e0d\u540c\u610f"), n.actions.map { it.title.toString() })
        // \u548c\u63a5\u7ba1\u540c\u4e00\u4e2a\u9891\u9053\u3002\u5efa\u9891\u9053\u65f6\u662f\u9ad8\u4f18\u5148\u7ea7;\u7528\u6237\u6216\u7cfb\u7edf\u4e4b\u540e\u53ef\u80fd\u8c03\u4f4e(App \u6539\u4e0d\u56de\u6765),\u8fd9\u91cc\u53ea\u8981\u6c42\u4e0d\u4f4e\u4e8e\u9ed8\u8ba4,\u5e76\u8bb0\u4e0b\u5b9e\u9645\u7ea7\u522b
        assertEquals(TaskService.CHANNEL_ATTENTION, n.channelId)
        val importance = context.getSystemService(NotificationManager::class.java).getNotificationChannel(TaskService.CHANNEL_ATTENTION).importance
        Log.i("ConfirmationDeviceTest", "attention channel importance $importance")
        assertTrue("importance $importance", importance >= NotificationManager.IMPORTANCE_DEFAULT)
        // \u9501\u5c4f\u4e0a\u53ea\u9732\u51fa\u52a8\u4f5c,\u4e0d\u9732\u5bf9\u8c61\u548c\u5185\u5bb9
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        // \u901a\u7528\u63d0\u793a\u91cc\u672c\u6765\u5c31\u6709\u300c\u5bf9\u8c61\u300d\u4e24\u4e2a\u5b57,\u8981\u67e5\u7684\u662f\u5177\u4f53\u7684\u5bf9\u8c61\u548c\u5185\u5bb9\u6ca1\u9732\u51fa\u6765
        val publicText = n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(publicText, "\u6d4b\u8bd5\u9879" !in publicText && "\u7b2c\u4e8c\u884c" !in publicText)
        // \u7cfb\u7edf\u901a\u77e5\u5217\u8868\u91cc\u4e5f\u770b\u5f97\u5230\u8fd9\u4e24\u4e2a\u6309\u94ae
        val dump = sh("dumpsys notification --noredact")
        assertTrue("buttons not in dumpsys notification", "\u540c\u610f" in dump && "\u4e0d\u540c\u610f" in dump)

        // \u70b9\u5728\u65e7\u901a\u77e5\u4e0a\u7684\u56de\u7b54(\u7533\u62a5\u5bf9\u4e0d\u4e0a)\u4e0d\u7b97\u6570
        context.startService(Intent(context, TaskService::class.java).setAction(TaskService.ACTION_APPROVE)
            .putExtra(ConfirmationNotifier.EXTRA_REQUEST, 12345))
        Thread.sleep(1_000)
        assertTrue(DeviceTaskState.state.value.toString(), DeviceTaskState.state.value is TaskState.WaitingConfirmation)

        TaskService.decline(context, ConfirmationNotifier.requestKey(DeviceTaskState.state.value as TaskState.WaitingConfirmation))
        val result = lastToolResult(model.awaitCall())
        assertTrue(result, "confirmation_declined" in result)
        assertEquals(true, pollUntil(3_000) { if (attention() == null) true else null })
        model.feed("end_not_done", """{"message":"\u7528\u6237\u6ca1\u6709\u540c\u610f\u4e0b\u5355,\u6ca1\u6709\u505a\u8fd9\u4e00\u6b65"}""")
        val end = pollUntil(15_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        assertTrue(end.toString(), end is TaskState.Failed && "\u7528\u6237\u6ca1\u6709\u540c\u610f\u4e0b\u5355" in end.reason)
    }

    @Test
    fun approveButtonAnswersTheLoop() {
        startAndRequest()
        val n = pollUntil(5_000) { attention()?.takeIf { it.actions?.size == 2 } } ?: error("no confirmation notification")
        // \u6309\u901a\u77e5\u4e0a\u7684\u300c\u540c\u610f\u300d\u6309\u94ae\u672c\u8eab\u53d1\u51fa\u7684 Intent
        n.actions.first { it.title.toString() == "\u540c\u610f" }.actionIntent.send()
        val result = lastToolResult(model.awaitCall())
        assertTrue(result, "\"approved\":true" in result)
        assertTrue(DeviceTaskState.state.value.toString(), DeviceTaskState.state.value !is TaskState.WaitingConfirmation)
        // \u540c\u610f\u4e4b\u540e\u4e0d\u771f\u7684\u53bb\u505a:\u76f4\u63a5\u7ed3\u675f
        model.feed("end_not_done", """{"message":"\u6d4b\u8bd5\u5230\u6b64\u4e3a\u6b62"}""")
        pollUntil(15_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
    }

    @Test
    fun evalAutoDeclineSkipsTheUser() {
        testTasks.evalHooks.autoDecideConfirmation = { false }
        TaskService.start(context, "\u6d4b\u8bd5\u786e\u8ba4\u5173\u5361")
        assertEquals(1, model.awaitCall().number)
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        assertEquals(2, model.awaitCall().number)
        appTask = shell.topTaskId(testTasks.agentDisplayId.value)
        model.feed("request_confirmation", """{"action":"send","target":"\u6d4b\u8bd5","content":"\u8f6c\u8d26","amount":"¥25","app":"$SETTINGS"}""")
        val result = lastToolResult(model.awaitCall())
        assertTrue(result, "confirmation_declined" in result)
        model.feed("end_not_done", """{"message":"\u6ca1\u6709\u540c\u610f"}""")
        val end = pollUntil(15_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        assertTrue(end.toString(), end is TaskState.Failed)
    }

    /** \u7b2c\u4e8c\u6b21\u7533\u62a5\u4e4b\u540e,\u70b9\u7b2c\u4e00\u6761\u901a\u77e5\u81ea\u5df1\u7684\u300c\u540c\u610f\u300d\u6309\u94ae\u4e0d\u7b97\u6570\u3002 */
    @Test
    fun firstNotificationCannotApproveSecondRequest() {
        startAndRequest()
        val first = pollUntil(5_000) { attention()?.takeIf { it.actions?.size == 2 } } ?: error("no confirmation notification")
        val firstApprove = first.actions.first { it.title.toString() == "\u540c\u610f" }.actionIntent
        TaskService.decline(context, ConfirmationNotifier.requestKey(DeviceTaskState.state.value as TaskState.WaitingConfirmation))
        assertTrue(lastToolResult(model.awaitCall()).contains("confirmation_declined"))
        // \u6362\u4e00\u7c7b\u52a8\u4f5c\u518d\u7533\u62a5\u4e00\u6b21(\u540c\u7c7b\u540c App \u88ab\u62d2\u8fc7\u5c31\u4e0d\u4f1a\u518d\u95ee)
        model.feed("request_confirmation", """{"action":"submit","target":"\u6d4b\u8bd5\u9879","content":"\u63d0\u4ea4\u6d4b\u8bd5\u9879","amount":"¥25","app":"$SETTINGS"}""")
        awaitState { it is TaskState.WaitingConfirmation && it.request.action.name == "submit" }
        pollUntil(5_000) { attention()?.takeIf { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() == "\u8981\u4f60\u540c\u610f:\u63d0\u4ea4" } }
        runCatching { firstApprove.send() } // \u65e7\u6309\u94ae\u53ef\u80fd\u5df2\u88ab\u7cfb\u7edf\u4f5c\u5e9f,\u4f5c\u5e9f\u4e5f\u7b97\u901a\u8fc7
        Thread.sleep(1_500)
        assertTrue(DeviceTaskState.state.value.toString(), DeviceTaskState.state.value is TaskState.WaitingConfirmation)
    }
}

