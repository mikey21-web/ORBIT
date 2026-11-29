package com.orbit.assistant.takeover

import org.junit.Rule
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.DeviceTaskState
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.task.ScriptedModel
import com.orbit.assistant.task.TaskService
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.task.testTasks
import com.orbit.assistant.task.TaskEnvironment

/**
 * \u771f\u673a\u6d4b\u8bd5:\u811a\u672c\u6a21\u578b\u5728\u865a\u62df\u5c4f\u7684\u8bbe\u7f6e\u5b50\u9875\u9762\u4e0a\u8bf7\u6c42\u63a5\u7ba1;\u300c\u6211\u6765\u5904\u7406\u300d\u628a\u8bbe\u7f6e\u632a\u5230\u4e3b\u5c4f\u5e76\u6062\u590d\u58f0\u97f3,
 * \u300c\u5904\u7406\u597d\u4e86\u300d\u632a\u56de\u865a\u62df\u5c4f\u3001\u91cd\u65b0\u9759\u97f3,Agent \u4e0b\u4e00\u8f6e\u5148 observe\u3002
 * \u4f1a\u77ed\u6682\u5360\u7528\u4e3b\u5c4f(\u4e13\u7528\u6d4b\u8bd5\u673a),\u7ed3\u675f\u65f6\u628a\u8bbe\u7f6e\u4ece\u4e3b\u5c4f\u5173\u6389\u3002\u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002
 */
@RunWith(AndroidJUnit4::class)
class TakeoverTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var shell: IOrbitShell
    private val model = ScriptedModel()
    private var settingsTask = -1
    private lateinit var priorAudio: String

    @Before
    fun setUp() {
        shell = DeviceSupport.shell()
        DeviceSupport.service()
        sh("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        priorAudio = shell.getAudioMode(SETTINGS)!!
        testTasks.modelFactory = { _, _ -> model }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
    }

    @After
    fun tearDown() {
        TaskService.cancel(context)
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        // \u53d6\u6d88\u65f6 App \u7559\u5728\u4e3b\u5c4f(\u4e0d\u4ece\u7528\u6237\u773c\u524d\u62bd\u8d70);\u6d4b\u8bd5\u673a\u4e0a\u7531\u6d4b\u8bd5\u81ea\u5df1\u5173\u6389
        if (settingsTask >= 0 && shell.topTaskId(Display.DEFAULT_DISPLAY) == settingsTask) sh("am force-stop $SETTINGS")
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    private fun TaskState.running() = this !is TaskState.Succeeded && this !is TaskState.Failed && this !is TaskState.Cancelled

    private fun awaitState(predicate: (TaskState) -> Boolean): TaskState =
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf(predicate) } ?: error("state never matched: ${DeviceTaskState.state.value}")

    /**
     * \u672c App \u901a\u77e5\u591a\u4e86\u65f6\u7cfb\u7edf\u4f1a\u81ea\u52a8\u52a0\u4e00\u6761\u7ec4\u6458\u8981(\u6ca1\u6709\u6807\u9898\u548c\u6309\u94ae),\u5b83\u53ef\u80fd\u6cbf\u7528\u540c\u4e00\u4e2a\u9891\u9053,\u8981\u8df3\u8fc7;
     * \u4e4b\u524d\u300c\u6392\u5728\u522b\u7684\u6d4b\u8bd5\u540e\u9762\u5c31\u62ff\u5230\u7a7a\u6807\u9898\u300d\u5c31\u662f\u62ff\u5230\u4e86\u8fd9\u6761\u6458\u8981\u3002
     */
    private fun attentionRecord() = context.getSystemService(NotificationManager::class.java).activeNotifications
        .firstOrNull { it.notification.channelId == TaskService.CHANNEL_ATTENTION && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }

    private fun attention(): Notification? = attentionRecord()?.notification

    private fun attentionActions(): List<String>? = attention()?.actions?.map { it.title.toString() }

    /**
     * \u70b9\u901a\u77e5\u6309\u94ae:\u6309\u94ae\u5e94\u6253\u5f00\u4e0d\u663e\u793a\u754c\u9762\u7684 [TakeoverActivity](\u8fd9\u6837\u901a\u77e5\u680f\u4f1a\u6536\u8d77),\u7531\u5b83\u8f6c\u7ed9\u4efb\u52a1\u670d\u52a1\u3002
     * \u6d4b\u8bd5\u8fdb\u7a0b\u81ea\u5df1 send \u6309\u94ae\u7684 PendingIntent \u4f1a\u88ab\u540e\u53f0\u542f\u52a8 Activity \u7684\u9650\u5236\u62e6\u4e0b(\u4ece\u901a\u77e5\u680f\u70b9\u51fb\u4e0d\u53d7\u9650),
     * \u6240\u4ee5\u8fd9\u91cc\u68c0\u67e5\u6309\u94ae\u7684\u76ee\u6807\u540e,\u7528\u540c\u6837\u7684 Intent \u76f4\u63a5\u542f\u52a8\u5b83\u3002
     */
    private fun tapAttentionAction(title: String, action: String) {
        val a = attention()?.actions?.firstOrNull { it.title.toString() == title } ?: error("no action $title: ${attentionActions()}")
        assertTrue(a.actionIntent.isActivity)
        context.startActivity(Intent(context, TakeoverActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun attentionTitle(): String? = attention()?.extras?.getCharSequence("android.title")?.toString()

    @Test
    fun handOverMovesToMainAndBack() {
        TaskService.start(context, "\u6d4b\u8bd5\u63a5\u7ba1")
        model.awaitCall()
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        model.awaitCall()
        val displayId = testTasks.agentDisplayId.value
        assertTrue(displayId > 0)
        val appTask = shell.topTaskId(displayId)
        assertTrue(appTask >= 0)
        assertEquals("ignore", pollUntil(5_000) { shell.getAudioMode(SETTINGS)?.takeIf { it == "ignore" } })
        // \u6253\u5f00\u8bbe\u7f6e\u7684\u5b50\u9875\u9762\u540e\u5728\u4e0a\u9762\u8bf7\u6c42\u63a5\u7ba1\u3002\u6709\u7684\u7cfb\u7edf\u628a\u5b50\u9875\u9762\u5f00\u5728\u53e6\u4e00\u4e2a\u4efb\u52a1\u91cc(App \u7684\u767b\u5f55\u3001\u4ed8\u6b3e\u9875\u4e5f\u5e38\u8fd9\u6837),
        // \u63a5\u7ba1\u632a\u7684\u5e94\u662f\u865a\u62df\u5c4f\u6700\u4e0a\u9762\u3001\u7528\u6237\u8981\u5904\u7406\u7684\u90a3\u4e2a\u4efb\u52a1
        sh("am start --display $displayId -a android.settings.DISPLAY_SETTINGS")
        settingsTask = pollUntil(3_000) { shell.topTaskId(displayId).takeIf { it != appTask } } ?: appTask
        android.util.Log.i("TakeoverTest", "app task $appTask, sub-page task $settingsTask")

        model.feed("hand_to_user", """{"reason":"captcha","message":"\u8bf7\u5b8c\u6210\u9875\u9762\u4e0a\u7684\u9a8c\u8bc1"}""")
        assertEquals(TaskState.WaitingTakeover("captcha", "\u8bf7\u5b8c\u6210\u9875\u9762\u4e0a\u7684\u9a8c\u8bc1"), awaitState { it is TaskState.WaitingTakeover })
        assertEquals("\u9700\u8981\u4f60\u5904\u7406:\u9a8c\u8bc1\u7801", pollUntil(5_000) { attentionTitle() })
        assertEquals(listOf("\u6211\u6765\u5904\u7406", "\u8df3\u8fc7", "\u53d6\u6d88\u4efb\u52a1"), pollUntil(5_000) { attentionActions() })

        // \u300c\u6211\u6765\u5904\u7406\u300d:\u8bbe\u7f6e\u5230\u4e86\u4e3b\u5c4f\u6700\u4e0a\u9762,\u80fd\u51fa\u58f0;\u8fd9\u6b21\u632a\u52a8\u662f\u6709\u610f\u7684,\u4e0d\u7b97\u88ab\u7528\u6237\u62ff\u8d70
        tapAttentionAction("\u6211\u6765\u5904\u7406", TaskService.ACTION_TAKE_OVER)
        assertEquals(settingsTask, pollUntil(5_000) { shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { it == settingsTask } })
        assertEquals(priorAudio, pollUntil(5_000) { shell.getAudioMode(SETTINGS)?.takeIf { it == priorAudio } })
        assertEquals(listOf("\u5904\u7406\u597d\u4e86", "\u6211\u81ea\u5df1\u505a\u5b8c\u4e86", "\u53d6\u6d88\u4efb\u52a1"),
            pollUntil(5_000) { attentionActions()?.takeIf { it.size == 3 } })
        Thread.sleep(1_500) // \u8ba9\u300c\u88ab\u632a\u8d70\u300d\u7684\u8f6e\u8be2\u81f3\u5c11\u8dd1\u4e24\u8f6e
        assertTrue(DeviceTaskState.state.value.toString(), DeviceTaskState.state.value is TaskState.WaitingTakeover)
        assertEquals(Takeover.Stage.HandedOver, DeviceTaskState.takeoverStage.value)

        // \u300c\u5904\u7406\u597d\u4e86\u300d(\u754c\u9762\u4e0a\u7684\u6309\u94ae\u8d70\u540c\u4e00\u4e2a\u5165\u53e3):\u56de\u5230\u865a\u62df\u5c4f\u3001\u91cd\u65b0\u9759\u97f3,Agent \u6536\u5230\u5148\u6838\u5b9e\u7684\u63d0\u793a
        TaskService.handBack(context)
        val history = model.awaitCall().messages
        assertEquals(settingsTask, pollUntil(5_000) { shell.topTaskId(displayId).takeIf { it == settingsTask } })
        assertTrue(shell.topTaskId(Display.DEFAULT_DISPLAY) != settingsTask)
        assertEquals("ignore", shell.getAudioMode(SETTINGS))
        // \u4ea4\u56de\u7ed3\u679c\u5c31\u662f hand_to_user \u7684\u5de5\u5177\u7ed3\u679c:complete,\u5e76\u8981\u6c42\u5148\u6838\u5b9e
        val last = history.last()
        assertEquals(Role.Tool, last.role)
        val text = last.parts.filterIsInstance<Part.ToolResult>().single().content
        assertTrue(text, "\"outcome\":\"complete\"" in text && AgentLoop.HANDBACK_NOTE in text)
        assertEquals(true, pollUntil(3_000) { if (attentionActions() == null) true else null })

        model.feed("phone_observe")
        val afterObserve = model.awaitCall().messages
        val result = afterObserve.last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single()
        assertTrue(result.content, "\"currentApp\":\"$SETTINGS\"" in result.content)

        // \u56de\u7b54\u5f15\u7528\u521a\u8bfb\u5230\u7684\u4e00\u4e2a\u5143\u7d20\u540d:\u5b83\u771f\u8bfb\u5230\u8fc7,\u5b57\u9762\u6838\u5bf9\u5bf9\u5f97\u4e0a,\u7ed3\u5c40\u662f\u5df2\u6838\u5b9e\u7684\u5b8c\u6210
        val quote = Regex("\"name\":\"([^\"\\\\]{2,40})\"").findAll(result.content).map { it.groupValues[1] }
            .firstOrNull { n -> n.count { it.isLetter() } >= 2 && n.none { it.isDigit() } } ?: error("no element name on screen: ${result.content}")
        val answer = "done,\u8bbe\u7f6e\u91cc\u6709\u300c$quote\u300d"
        model.answer(answer)
        val end = pollUntil(15_000) { DeviceTaskState.state.value.takeIf { !it.running() } }
        assertTrue("$end", end is TaskState.Succeeded && end.answer == answer && end.verified)
        // \u72b6\u6001\u5148\u4e00\u6b65\u53d8\u6210\u7ed3\u675f,\u6062\u590d\u58f0\u97f3\u5728\u6536\u5c3e\u91cc\u505a,\u7b49 busy \u53d8\u56de false \u518d\u770b
        pollUntil(10_000) { DeviceTaskState.busy.value.takeIf { !it } }
        assertEquals(priorAudio, shell.getAudioMode(SETTINGS))
    }

    /** \u6253\u5f00\u8bbe\u7f6e\u5e76\u8bf7\u6c42\u63a5\u7ba1,\u7b49\u5230\u901a\u77e5\u51fa\u73b0;\u8fd4\u56de Agent \u7684\u865a\u62df\u5c4f\u7f16\u53f7\u3002 */
    private fun requestTakeover(): Int {
        TaskService.start(context, "\u6d4b\u8bd5\u63a5\u7ba1")
        model.awaitCall()
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""")
        model.awaitCall()
        val displayId = testTasks.agentDisplayId.value
        assertTrue(displayId > 0)
        settingsTask = shell.topTaskId(displayId)
        assertTrue(settingsTask >= 0)
        model.feed("hand_to_user", """{"reason":"login","message":"\u8bf7\u5728\u8bbe\u7f6e\u91cc\u770b\u4e00\u4e0b"}""")
        awaitState { it is TaskState.WaitingTakeover }
        pollUntil(5_000) { attentionActions() } ?: error("no takeover notification")
        return displayId
    }

    private fun lastToolResult(history: List<Message>): String {
        val last = history.last()
        assertEquals(Role.Tool, last.role)
        return last.parts.filterIsInstance<Part.ToolResult>().single().content
    }

    /** \u4e3b\u5c4f\u4e0a\u8bbe\u7f6e\u7a97\u53e3\u91cc\u7b2c\u4e00\u4e2a\u53ef\u70b9\u3001\u4e0d\u662f\u5f00\u5173\u7684\u6761\u76ee\u7684\u4e2d\u5fc3;\u70b9\u5b83\u53ea\u4f1a\u8fdb\u5b50\u9875\u9762\u3002 */
    private fun clickableOnMainScreen(): Rect? = DeviceSupport.service().windowsOn(Display.DEFAULT_DISPLAY)
        .mapNotNull { it.root }.firstOrNull { it.packageName?.toString() == SETTINGS }
        ?.let { root ->
            fun find(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
                if (n.isClickable && !n.isCheckable && n.isVisibleToUser && !n.text.isNullOrBlank()) return n
                for (i in 0 until n.childCount) n.getChild(i)?.let { c -> find(c)?.let { return it } }
                return null
            }
            find(root)?.let { Rect().also(it::getBoundsInScreen) }
        }

    @Test
    fun skipButtonPresent() {
        requestTakeover()
        assertEquals(listOf("\u6211\u6765\u5904\u7406", "\u8df3\u8fc7", "\u53d6\u6d88\u4efb\u52a1"), attentionActions())
        tapAttentionAction("\u8df3\u8fc7", TaskService.ACTION_SKIP)
        val text = lastToolResult(model.awaitCall().messages)
        assertTrue(text, "\"outcome\":\"skipped\"" in text && "\"reason\":\"takeover_skipped\"" in text)
        // \u6ca1\u63a5\u624b\u8fc7,App \u4e00\u76f4\u5728\u865a\u62df\u5c4f\u4e0a
        assertTrue(shell.topTaskId(Display.DEFAULT_DISPLAY) != settingsTask)
    }

    @Test
    fun handBackReportsInputCount() {
        requestTakeover()
        tapAttentionAction("\u6211\u6765\u5904\u7406", TaskService.ACTION_TAKE_OVER)
        assertEquals(settingsTask, pollUntil(5_000) { shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { it == settingsTask } })
        assertEquals(Takeover.Stage.HandedOver, pollUntil(5_000) { DeviceTaskState.takeoverStage.value.takeIf { it == Takeover.Stage.HandedOver } })

        // \u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u70b9\u8be5 App \u4e24\u6b21:\u8fdb\u4e00\u4e2a\u6761\u76ee,\u8fd4\u56de,\u518d\u8fdb\u4e00\u6b21
        repeat(2) { i ->
            val target = pollUntil(5_000) { clickableOnMainScreen() } ?: error("nothing clickable in settings on the main screen")
            sh("input -d ${Display.DEFAULT_DISPLAY} tap ${target.centerX()} ${target.centerY()}")
            Thread.sleep(1_000)
            if (i == 0) {
                sh("input -d ${Display.DEFAULT_DISPLAY} keyevent KEYCODE_BACK")
                Thread.sleep(1_000)
            }
        }

        TaskService.handBack(context)
        val text = lastToolResult(model.awaitCall().messages)
        assertTrue(text, "\"outcome\":\"complete\"" in text)
        val count = Regex("\"inputCount\":(\\d+)").find(text)?.groupValues?.get(1)?.toInt() ?: error("no inputCount: $text")
        assertTrue(text, count >= 2)
        assertTrue(text, "\"stoppedAt\":" in text)
    }
}
