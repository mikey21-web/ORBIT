package com.orbit.assistant.chat.ui

import com.orbit.assistant.ChineseUi
import com.orbit.assistant.DeviceTaskState
import android.app.UiAutomation
import kotlinx.coroutines.runBlocking
import com.orbit.assistant.cap.sandbox.ShareExporter
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.core.model.usage.UsagePurpose
import com.orbit.assistant.core.model.usage.UsageSink
import com.orbit.assistant.core.model.usage.UsageSource
import com.orbit.assistant.core.model.usage.metered
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.chat.ConversationStore
import androidx.compose.ui.test.onAllNodesWithContentDescription
import android.net.Uri
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import com.orbit.assistant.ui.viewer.FileViewerActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.task.ScriptedModel
import com.orbit.assistant.task.TaskService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import com.orbit.assistant.task.testTasks
import com.orbit.assistant.task.TaskEnvironment
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.ui.MainActivity
import com.orbit.assistant.ui.typeAndSend

/**
 * \u771f\u673a\u8d70\u4e00\u904d\u5bf9\u8bdd\u9875:\u811a\u672c\u6a21\u578b\u5728\u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u8bbe\u7f6e,\u68c0\u67e5\u6b65\u9aa4\u3001\u5c0f\u7a97(\u6536\u8d77\u3001\u5c55\u5f00\u3001\u62d6\u52a8\u3001\u9700\u8981\u4f60\u65f6\u81ea\u52a8\u5c55\u5f00)\u548c\u7ed3\u679c\u5361\u7247,
 * \u6bcf\u4e2a\u9636\u6bb5\u622a\u4e00\u5f20\u56fe\u5230 App \u7684\u5916\u90e8\u6587\u4ef6\u76ee\u5f55 shots/(\u7531\u5f00\u53d1\u673a adb pull \u51fa\u6765\u4eba\u5de5\u67e5\u770b)\u3002
 * \u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002
 */
@RunWith(AndroidJUnit4::class)
class ChatScreenDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    // \u4ece\u754c\u9762\u53d1\u8d77\u7684\u4efb\u52a1\u5728\u7b2c\u4e00\u4e2a\u52a8\u4f5c\u524d\u8981\u53e6\u95ee\u4e00\u6b21\u610f\u56fe;\u56fa\u5b9a\u7b54\u300c\u8981\u64cd\u4f5c\u300d,\u811a\u672c\u91cc\u6bcf\u4e00\u95ee\u90fd\u662f\u4efb\u52a1\u5faa\u73af\u672c\u8eab\u7684\u4e00\u6b65
    private val model = ScriptedModel().apply { intent = "ACT" }
    private val vm get() = (context.applicationContext as OrbitApp).chat
    private val anyway = Prerequisites.Check(emptyList())
    private var savedSpeed: SpeedFlags? = null

    @Before
    fun setUp() {
        DeviceSupport.shell()
        DeviceSupport.service()
        sh("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        testTasks.modelFactory = { _, _ -> model }
        testTasks.lightModelFactory = { _, _ -> null }
        testTasks.visionModelFactory = { _, _ -> null }
        File(context.getExternalFilesDir(null), "shots").mkdirs()
        // \u754c\u9762\u72b6\u6001\u662f\u6574\u4e2a\u8fdb\u7a0b\u5171\u7528\u7684:\u7b49\u4e0a\u4e00\u4e2a\u6d4b\u8bd5\u7684\u4efb\u52a1\u5168\u90e8\u6536\u5c3e,\u518d\u6362\u6210\u65b0\u5bf9\u8bdd,\u514d\u5f97\u63a5\u4e0a\u5b83\u7684\u7ed3\u675f\u72b6\u6001
        DeviceTaskState.runs.value.forEach { it.cancel() }
        pollUntil(20_000) { DeviceTaskState.busy.value.takeIf { !it } }
        // \u5e76\u884c\u5f00\u5173\u662f\u6301\u4e45\u8bbe\u7f6e,\u522b\u7684\u6d4b\u8bd5(\u6216\u4e2d\u9014\u5d29\u6389\u7684)\u53ef\u80fd\u7559\u7740 true;\u6bcf\u4e2a\u6d4b\u8bd5\u81ea\u5df1\u51b3\u5b9a,\u9ed8\u8ba4\u5173
        FeatureFlags.get(context).let { f -> savedSpeed = f.speedFlags(); f.setSpeed(savedSpeed!!.copy(parallelTasks = false)) }
        // \u5bf9\u8bdd\u9875\u8fd8\u6302\u7740\u4e0a\u4e00\u4e2a\u5bf9\u8bdd\u7684\u7ed3\u675f\u72b6\u6001\u65f6 newConversation \u4f1a\u88ab\u5f53\u6210\u300c\u5fd9\u300d\u800c\u4e0d\u6267\u884c:\u7b49\u5b83\u56de\u5230\u7a7a\u95f2,\u5e76\u786e\u8ba4\u771f\u6362\u6210\u4e86\u7a7a\u5bf9\u8bdd
        assertNotNull("composer never went idle", pollUntil(20_000) { true.takeIf { !vm.busy() } })
        compose.runOnUiThread { vm.newConversation() }
        compose.waitForIdle()
        assertTrue("not a fresh conversation: ${vm.ui.value.exchanges}", vm.ui.value.exchanges.isEmpty())
    }

    @After
    fun tearDown() {
        DeviceTaskState.runs.value.forEach { it.cancel() }
        TaskService.cancel(context)
        pollUntil(10_000) { DeviceTaskState.state.value.takeIf { !it.active() } }
        pollUntil(20_000) { DeviceTaskState.busy.value.takeIf { !it } }
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
        // \u628a\u6301\u4e45\u8bbe\u7f6e\u8fd8\u539f\u6210\u672c\u6b21\u6d4b\u8bd5\u4e4b\u524d\u7684\u6837\u5b50,\u4e0d\u628a\u8bbe\u5907\u7559\u5728\u6d4b\u8bd5\u7528\u7684\u5f00\u5173\u4e0a
        savedSpeed?.let { FeatureFlags.get(context).setSpeed(it) }
    }

    private fun TaskState.active() = this !is TaskState.Succeeded && this !is TaskState.Failed && this !is TaskState.Cancelled && this != TaskState.Idle

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(400)
        compose.waitForIdle()
        // \u9ed8\u8ba4\u7684 UiAutomation \u4f1a\u538b\u5236\u5176\u4ed6\u65e0\u969c\u788d\u670d\u52a1,Orbit \u7684\u670d\u52a1\u4f1a\u88ab\u65ad\u5f00
        val bmp = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()
        File(context.getExternalFilesDir(null), "shots/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** dumpsys \u91cc\u6b64\u523b\u5728\u524d\u53f0\u7684\u90a3\u4e2a Activity \u90a3\u4e00\u884c\u3002 */
    private fun topResumed(dump: String): String? =
        dump.lineSequence().firstOrNull { it.contains("topResumedActivity") || it.contains("mResumedActivity") }

    /** \u524d\u53f0\u90a3\u4e2a Activity \u662f\u4e0d\u662f\u672c App \u7684 [cls](dumpsys \u91cc\u5199\u6210\u300c\u5305\u540d/.\u76f8\u5bf9\u7c7b\u540d\u300d)\u3002 */
    private fun onTop(cls: Class<*>): Boolean {
        val line = topResumed(sh("dumpsys activity activities")) ?: return false
        val short = "${context.packageName}/" + cls.name.removePrefix(context.packageName)
        return line.contains("$short ") || line.contains("${context.packageName}/${cls.name} ")
    }

    /**
     * \u5f00\u4e00\u6761\u524d\u53f0\u6d3e\u6d3b\u5f00\u51fa\u7684\u5b50\u5bf9\u8bdd\u5e76\u5207\u8fc7\u53bb:\u804a\u5929\u8d70\u524d\u53f0\u540e,\u9876\u5c42\u5bf9\u8bdd\u91cc\u6253\u7684\u5b57\u5148\u4ea4\u7ed9\u524d\u53f0(\u771f\u6a21\u578b)\u518d\u6d3e\u6d3b;
     * \u8fd9\u91cc\u6d4b\u7684\u662f\u4efb\u52a1\u672c\u8eab\u5728\u5bf9\u8bdd\u9875\u91cc\u600e\u4e48\u753b(\u6b65\u9aa4\u3001\u5c0f\u7a97\u3001\u7ed3\u679c\u3001\u7528\u91cf\u3001\u5e76\u884c),\u8981\u5728\u5b50\u5bf9\u8bdd\u91cc\u6253\u5b57,\u5b57\u76f4\u63a5\u4ea4\u7ed9\u4efb\u52a1\u3001\u7531\u811a\u672c\u6a21\u578b\u56de\u3002
     * \u5b50\u5bf9\u8bdd\u6807\u8bb0\u7528\u53e6\u4e00\u4e2a store \u5199:\u5b83\u7684\u524d\u53f0\u5bf9\u8bdd\u4ece\u6ca1\u5b58\u4e0b\u6765\u8fc7,\u5b50\u5bf9\u8bdd\u7167\u5e38\u8fdb\u5bf9\u8bdd\u5217\u8868(\u548c\u91cd\u542f\u540e\u524d\u53f0\u5bf9\u8bdd\u6ca1\u5b58\u4e0b\u7684\u60c5\u5f62\u4e00\u6837)\u3002
     */
    private fun openTaskConversation(): String {
        val id = ConversationStore.shared(context).newConversation()
        ConversationStore(context).setDeskParent(id, "desk-test-parent-$id")
        compose.runOnUiThread { vm.openConversation(id) }
        compose.waitUntil(5_000) { vm.ui.value.conversationId == id }
        compose.waitForIdle()
        return id
    }

    private fun awaitState(predicate: (TaskState) -> Boolean): TaskState =
        pollUntil(15_000) { DeviceTaskState.state.value.takeIf(predicate) } ?: error("state never matched: ${DeviceTaskState.state.value}")

    @Test
    fun titleShowsLiveAndCompletedConversationUsage() {
        val counted = object : ChatModel by model {
            override val name = "fixture"
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                if (tools.isEmpty()) return ModelReply(listOf(Part.Text("OK")), StopReason.EndTurn, Usage(0, 0))
                return model.complete(system, messages, tools).copy(usage = Usage(1_000, 120, 800))
            }
        }.metered(UsageSource("fixture", "Fixture", "fixture", UsagePurpose.Main), UsageSink { _, _ -> })
        testTasks.modelFactory = { _, _ -> counted }

        fun open() = compose.onNodeWithTag("chat-usage-title").performClick()
        fun waitFor(text: String) = compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        fun close() = compose.onNodeWithTag("close-conversation-usage").performClick()
        // The user's configured start page can be Personal or onboarding. Open this chat via its normal entry point.
        // \u6d4b\u7684\u662f\u4efb\u52a1\u7684\u7528\u91cf:\u5728\u524d\u53f0\u6d3e\u51fa\u7684\u5b50\u5bf9\u8bdd\u91cc\u53d1,\u5b57\u76f4\u63a5\u4ea4\u7ed9\u4efb\u52a1(\u89c1 openTaskConversation)
        val id = ConversationStore.shared(context).newConversation()
        ConversationStore(context).setDeskParent(id, "desk-test-parent-$id")
        compose.runOnUiThread {
            val intent = android.content.Intent(compose.activity.intent).putExtra(MainActivity.EXTRA_OPEN_CONVERSATION, id)
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, intent)
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("chat-usage-title").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread { assertTrue(vm.send("\u4f60\u597d", anyway)) }
        model.awaitCall()
        open()
        waitFor("\u6700\u8fd1\u4e00\u6b21\u4e3b\u6a21\u578b\u8bf7\u6c42")
        compose.onNodeWithText("\u7cfb\u7edf\u63d0\u793a\u4e0e\u5de5\u5177\u5b9a\u4e49").assertExists()
        model.answer("\u4f60\u597d\u3002")
        waitFor("\u672c\u5bf9\u8bdd\u5171 1.1K Token")
        compose.onNodeWithText("80%").assertExists()
        close()
        compose.waitUntil(15_000) { !vm.busy() }
        compose.onNodeWithText("80%").assertDoesNotExist()
        compose.runOnUiThread { assertTrue(vm.send("\u518d\u95ee\u4e00\u6b21", anyway)) }
        model.awaitCall()
        model.answer("\u597d\u7684\u3002")
        compose.waitUntil(15_000) { !vm.busy() }
        open()
        waitFor("\u672c\u5bf9\u8bdd\u5171 2.2K Token")
        compose.onNodeWithText("80%").assertExists()
        close()
        compose.runOnUiThread { vm.newConversation() }
        open()
        waitFor("\u672c\u5bf9\u8bdd\u5171 0 Token")
        compose.onNodeWithText("\u8fd8\u6ca1\u6709\u8bb0\u5f55\u5230\u8bf7\u6c42\u7684\u4e0a\u4e0b\u6587\u6784\u6210\u3002").assertExists()
    }

    @Test
    fun runsTaskWithStepsPipAndResult() {
        shot("01-idle")

        openTaskConversation()
        compose.typeAndSend("\u6253\u5f00\u8bbe\u7f6e\u770b\u770b\u7535\u6c60")
        if (vm.ui.value.blocked != null) {
            // \u8fd9\u53f0\u624b\u673a\u6ca1\u914d\u6a21\u578b\u7b49:\u88ab\u62e6\u4e0b\u7684\u63d0\u793a\u4e5f\u622a\u4e00\u5f20,\u518d\u7ed5\u8fc7\u68c0\u67e5\u7528\u811a\u672c\u6a21\u578b\u8dd1
            shot("02-blocked")
            // \u7ed5\u8fc7\u68c0\u67e5\u76f4\u63a5\u4ea4\u7ed9\u754c\u9762\u72b6\u6001,\u8f93\u5165\u6846\u91cc\u7684\u5b57\u754c\u9762\u4e0d\u4f1a\u66ff\u5b83\u6e05\u6389;\u4efb\u52a1\u5f00\u59cb\u540e\u8f93\u5165\u6846\u4e0d\u53ef\u7f16\u8f91,\u6240\u4ee5\u5148\u6e05
            compose.onNode(hasSetTextAction()).performTextClearance()
            compose.runOnUiThread { vm.dismissBlocked(); assertTrue(vm.send("\u6253\u5f00\u8bbe\u7f6e\u770b\u770b\u7535\u6c60", anyway)) }
        }

        assertEquals(1, model.awaitCall().number)
        model.feed("phone_launch_app", """{"package":"$SETTINGS","reason":"\u5148\u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e"}""")
        assertEquals(2, model.awaitCall().number)
        model.feed("phone_observe", """{"reason":"\u770b\u770b\u8bbe\u7f6e\u9996\u9875\u6709\u4ec0\u4e48"}""")
        assertEquals(3, model.awaitCall().number)
        assertNotNull(pollUntil(5_000) { DeviceTaskState.frames.value })
        // \u5728\u8dd1\u65f6\u4e00\u884c\u6b64\u523b\u7684\u8fdb\u5c55,\u4e0b\u9762\u7ad6\u7ebf\u5217\u51fa\u505a\u8fc7\u7684\u4e8b:\u52a8\u4f5c\u7528\u6a21\u578b\u81ea\u5df1\u7684\u8bdd,\u8bfb\u53d6\u5199\u770b\u4e86\u54ea\u91cc(\u4e0d\u5199\u6a21\u578b\u7ed9\u8bfb\u53d6\u7684\u7528\u610f)\u3002
        // \u6b64\u523b\u5728\u7b49\u6a21\u578b\u7684\u7b2c 3 \u6b21\u8c03\u7528,\u8fdb\u5c55\u884c\u5199\u300c\u6b63\u5728\u5904\u7406\u300d,\u6700\u540e\u4e00\u6b65\u300c\u770b\u4e86\u8bbe\u7f6e\u300d\u662f\u5f53\u524d\u6b65
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u6b63\u5728\u5904\u7406").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u770b\u4e86\u8bbe\u7f6e").assertExists()
        compose.onNodeWithText(ChatCopy.BACKGROUND_NOTE).assertExists()
        compose.onNodeWithText("\u5148\u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e").assertExists()
        // \u80fd\u6309\u4f4f\u8bf4\u8bdd\u7684\u673a\u5668\u4e0a\u8f93\u5165\u680f\u663e\u793a\u8bed\u97f3\u7248\u7070\u5b57,\u5426\u5219\u662f\u6253\u5b57\u7248;\u4e24\u79cd\u90fd\u8868\u793a\u300c\u6b64\u523b\u53ef\u4ee5\u8865\u5145\u300d
        compose.onNode(hasText(ChatCopy.placeholder(ComposerMode.Busy, hasHistory = true)) or
            hasText(ChatCopy.voicePlaceholder(ComposerMode.Busy), substring = true)).assertExists()
        assertTrue(vm.ui.value.pip.visible)
        shot("03-running-collapsed")

        compose.onNodeWithContentDescription("Orbit \u7684\u865a\u62df\u5c4f").performClick()
        compose.waitForIdle()
        assertTrue(vm.ui.value.pip.expanded)
        shot("04-running-expanded")
        compose.onNodeWithContentDescription("\u6536\u8d77").performClick()
        compose.waitForIdle()

        // \u5c0f\u7a97\u5e73\u65f6\u5728\u53f3\u4e0b\u89d2(\u8f93\u5165\u680f\u4e0a\u65b9):\u5f80\u5de6\u4e0a\u7529,\u5e94\u5438\u5230\u5de6\u4e0a\u89d2
        val d = context.resources.displayMetrics.density
        val pip = compose.onNodeWithContentDescription("Orbit \u7684\u865a\u62df\u5c4f").fetchSemanticsNode().boundsInWindow
        val x = pip.center.x
        val y = pip.center.y
        sh("input swipe ${x.toInt()} ${y.toInt()} ${(x - 250 * d).toInt()} ${(y - 300 * d).toInt()} 120")
        compose.waitForIdle()
        val moved = compose.onNodeWithContentDescription("Orbit \u7684\u865a\u62df\u5c4f").fetchSemanticsNode().boundsInWindow
        assertTrue("pip did not move up-left: $pip -> $moved", moved.center.x < x && moved.center.y < y)
        shot("05-dragged")

        model.feed("hand_to_user", """{"reason":"captcha","message":"\u8bbe\u7f6e\u91cc\u5f39\u51fa\u4e86\u9a8c\u8bc1(\u811a\u672c\u6f14\u793a),\u9700\u8981\u4f60\u5904\u7406\u3002"}""")
        awaitState { it is TaskState.WaitingTakeover }
        compose.waitForIdle()
        assertTrue(vm.ui.value.pip.expanded)
        compose.onNodeWithText("\u9700\u8981\u4f60\u5904\u7406:\u9a8c\u8bc1\u7801").assertExists()
        compose.onNodeWithText("\u5df2\u6682\u505c").assertExists()
        shot("06-takeover")

        // \u5c55\u5f00\u7684\u5c0f\u7a97\u548c\u906e\u7f69\u76d6\u4f4f\u4e86\u5bf9\u8bdd\u91cc\u7684\u5361\u7247:\u5148\u6536\u8d77\u518d\u70b9\u5361\u7247\u4e0a\u7684\u6309\u94ae
        compose.onNodeWithContentDescription("\u6536\u8d77").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("\u53d6\u6d88\u4efb\u52a1").performClick()
        awaitState { it == TaskState.Cancelled }
        // \u505c\u6b62\u540e\u8865\u4e0a\u7684\u4ea4\u4ee3(\u811a\u672c\u6a21\u578b\u4e0d\u5199,\u6309\u8bb0\u5f55\u76f4\u63a5\u62fc)\u6392\u5728\u300c\u5df2\u505c\u6b62\u3002\u300d\u4e0b\u9762
        compose.onNodeWithText("\u5df2\u505c\u6b62\u3002").assertExists()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("\u5df2\u7ecf\u505c\u4e0b,\u505c\u6b62\u524d\u505a\u4e86\u8fd9\u4e9b:", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("06b-stopped-summary")

        // \u7d27\u63a5\u7740\u5f00\u65b0\u4efb\u52a1:\u670d\u52a1\u53ef\u80fd\u8fd8\u5728\u6536\u5c3e\u4e0a\u4e00\u4e2a,\u754c\u9762\u8981\u7b49\u5b83\u6536\u5b8c\u518d\u4ea4\u8fc7\u53bb
        compose.runOnUiThread { assertTrue(vm.send("\u8bbe\u7f6e\u91cc\u7535\u6c60\u662f\u591a\u5c11", anyway)) }
        model.awaitCall() // \u811a\u672c\u6a21\u578b\u7684\u8c03\u7528\u7f16\u53f7\u63a5\u7740\u4e0a\u4e00\u4e2a\u4efb\u52a1\u5f80\u4e0b\u6570
        model.feed("phone_launch_app", """{"package":"$SETTINGS"}""", say = "\u6253\u5f00\u8bbe\u7f6e")
        model.awaitCall()
        model.answer("\u811a\u672c\u6f14\u793a:\u7535\u6c60\u4fe1\u606f\u5728\u300c\u8bbe\u7f6e › \u7535\u6c60\u300d\u91cc\u3002")
        awaitState { it is TaskState.Succeeded }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithContentDescription("\u6765\u6e90", substring = true).fetchSemanticsNodes().isNotEmpty())
        // \u53d6\u6d88\u7684\u90a3\u4e00\u95ee\u548c\u529e\u6210\u7684\u8fd9\u4e00\u95ee\u5404\u6709\u4e00\u4e2a\u300c\u67e5\u770b\u8fc7\u7a0b\u300d
        assertEquals(2, compose.onAllNodesWithContentDescription("\u67e5\u770b\u8fc7\u7a0b").fetchSemanticsNodes().size)
        shot("07-done")

        // \u4fa7\u680f:\u70b9\u300c\u83dc\u5355\u300d\u6253\u5f00(\u4fa7\u680f\u5173\u7740\u65f6\u8fd4\u56de\u4ea4\u56de\u7cfb\u7edf,\u4e0d\u518d\u5f53\u4f5c\u6253\u5f00\u83dc\u5355);\u4fa7\u680f\u53ea\u7559\u4e3b\u7ebf:\u641c\u7d22\u3001\u9879\u76ee\u3001\u6700\u8fd1\u7684\u5bf9\u8bdd\u3001\u8bbe\u7f6e
        compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("drawer").assertIsDisplayed()
        compose.onNodeWithTag("drawer-search").assertIsDisplayed()
        compose.onNodeWithText("\u9879\u76ee").assertIsDisplayed()
        compose.onNodeWithText("\u6700\u8fd1").assertIsDisplayed()
        compose.onNodeWithText("\u8bbe\u7f6e").assertIsDisplayed()
        shot("08-drawer")
    }

    @Test
    fun sentTurnIsVisibleAtTheTailOfALongConversation() {
        val store = ConversationStore(context)
        val id = store.newConversation()
        repeat(30) { i ->
            store.append(id, Turn("\u65e7\u95ee\u9898 $i", "\u65e7\u56de\u7b54 $i\n" + "\u8fd9\u662f\u4e00\u6bb5\u7528\u4e8e\u6491\u6ee1\u957f\u4f1a\u8bdd\u89c6\u53e3\u7684\u5386\u53f2\u5185\u5bb9\u3002\n".repeat(8), "succeeded"), emptyList())
        }
        compose.runOnUiThread { vm.openConversation(id) }
        compose.waitUntil(5_000) { vm.ui.value.conversationId == id && vm.ui.value.exchanges.size == 30 }
        compose.waitForIdle()

        val message = "\u521a\u53d1\u9001\u7684\u65b0\u4e00\u8f6e\u5fc5\u987b\u76f4\u63a5\u663e\u793a"
        compose.runOnUiThread { assertTrue(vm.send(message, anyway)) }
        compose.waitUntil(5_000) { vm.ui.value.exchanges.size == 31 }
        // \u4e0d\u80fd\u53ea assertExists:\u56de\u5f52\u7684\u6b63\u662f\u65b0\u884c\u5df2\u5b58\u5728\u3001\u5374\u88ab\u65e7\u5e03\u5c40\u884c\u6570\u7559\u5728\u89c6\u53e3\u5916\u3002
        compose.onNodeWithText(message).assertIsDisplayed()
    }

    /** \u9644\u4ef6\u6309\u94ae\u53ea\u5728\u6c99\u7bb1\u4e0d\u662f\u300c\u6b64\u8bbe\u5907\u4e0d\u652f\u6301\u300d\u65f6\u51fa\u73b0(\u672a\u5b89\u88c5\u3001\u5b89\u88c5\u4e2d\u3001\u574f\u4e86\u90fd\u8fd8\u80fd\u88c5\u3001\u80fd\u4fee)\u3002 */
    @Test
    fun attachButtonHiddenOnlyWhenSandboxUnsupported() {
        val unsupported = SandboxState.get(context).status.value is SandboxStatus.Unsupported
        compose.waitForIdle()
        val nodes = compose.onAllNodesWithContentDescription("\u6dfb\u52a0\u9644\u4ef6").fetchSemanticsNodes()
        assertEquals("sandbox unsupported=$unsupported", !unsupported, nodes.isNotEmpty())
    }

    /** \u6587\u4ef6\u5361\u7247\u663e\u793a\u540d\u5b57\u548c\u5927\u5c0f;\u70b9\u5f00\u6587\u672c\u6587\u4ef6\u8fdb App \u91cc\u7684\u67e5\u770b\u9875(\u4e0d\u518d\u4ea4\u7ed9\u7cfb\u7edf\u9009 App),\u770b\u5f97\u5230\u6587\u4ef6\u5185\u5bb9,\u8fd4\u56de\u56de\u5230\u5bf9\u8bdd\u3002 */
    @Test
    fun fileCardOpens() {
        val ws = SandboxDirs(context).workspace(WorkspaceKey.Conversation("card-device-test")).apply { mkdirs() }
        val f = File(ws, "card.txt").apply { writeText("hello") }
        val name = "orbit-card-${System.currentTimeMillis()}.txt"
        val card = runBlocking { com.orbit.assistant.cap.sandbox.AndroidFdSys.gate.openRead(ws, f.name).use { ShareExporter(context).export(it, name) } }
        val store = ConversationStore(context)
        val id = store.newConversation()
        store.append(id, Turn("\u5bfc\u51fa", "\u597d\u4e86", "succeeded"), listOf(card))
        try {
            compose.runOnUiThread { vm.openConversation(id) }
            compose.onNodeWithText(card.name).assertExists()
            compose.onNodeWithText(card.name).performClick()
            val shown = pollUntil(5_000) { true.takeIf { onTop(FileViewerActivity::class.java) } }
            assertNotNull("file viewer did not open: ${topResumed(sh("dumpsys activity activities"))}", shown)
            // \u67e5\u770b\u9875\u662f\u53e6\u4e00\u4e2a Activity,\u4f46\u548c\u5bf9\u8bdd\u9875\u5728\u540c\u4e00\u4e2a\u8fdb\u7a0b\u91cc,\u5b83\u7684\u754c\u9762\u8fd9\u91cc\u4e5f\u67e5\u5f97\u5230:\u540d\u5b57\u5728\u9876\u680f,\u5185\u5bb9\u6309\u539f\u6837\u663e\u793a
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("viewer.text").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("hello", substring = true, useUnmergedTree = true).assertIsDisplayed()
            shot("file-viewer")
            sh("input keyevent KEYCODE_BACK")
            val back = pollUntil(5_000) { true.takeIf { onTop(MainActivity::class.java) } }
            assertNotNull("back did not return to the chat page", back)
        } finally {
            context.contentResolver.delete(Uri.parse(card.uri), null, null)
            ws.deleteRecursively()
        }
    }

    /** \u5e76\u884c\u5f00\u5173\u6253\u5f00:\u4e24\u4e2a\u5bf9\u8bdd\u5404\u8dd1\u4e00\u4e2a\u4efb\u52a1,\u83dc\u5355\u4e0a\u6709\u5c0f\u5706\u70b9,\u4fa7\u680f\u300c\u8fdb\u884c\u4e2d\u300d\u91cc\u70b9\u53e6\u4e00\u4e2a\u5bf9\u8bdd\u5207\u8fc7\u53bb\u3002 */
    @Test
    fun otherTaskChipSwitches() {
        val flags = FeatureFlags.get(context)
        val prior = flags.speedFlags()
        flags.setSpeed(prior.copy(parallelTasks = true))
        val models = listOf(ScriptedModel().apply { intent = "ACT" }, ScriptedModel().apply { intent = "ACT" })
        // \u6a21\u578b\u5de5\u5382\u4e0d\u53ea\u4efb\u52a1\u5f00\u5de5\u65f6\u53d6:\u65b0\u5bf9\u8bdd\u8d77\u6807\u9898\u4e5f\u5728\u540e\u53f0\u53e6\u53d6\u4e00\u6b21,\u5148\u540e\u4e0d\u5b9a\u3002\u6309\u6b21\u6570\u8f6e\u6362\u4f1a\u8ba9\u7b2c\u4e00\u4e2a\u4efb\u52a1\u62ff\u5230\u7b2c\u4e8c\u4e2a\u6a21\u578b;
        // \u6539\u6210\u7b2c\u4e00\u4e2a\u4efb\u52a1\u771f\u7684\u95ee\u8fc7\u6a21\u578b\u4e4b\u524d\u90fd\u7ed9\u7b2c\u4e00\u4e2a,\u4e4b\u540e\u90fd\u7ed9\u7b2c\u4e8c\u4e2a(\u8d77\u6807\u9898\u7684\u90a3\u4e00\u95ee\u54ea\u4e2a\u6a21\u578b\u90fd\u56fa\u5b9a\u56de\u7b54)
        val firstStarted = AtomicBoolean(false)
        testTasks.modelFactory = { _, _ -> if (firstStarted.get()) models[1] else models[0] }
        try {
            val first = openTaskConversation()
            compose.runOnUiThread { assertTrue(vm.send("\u7b2c\u4e00\u4e2a\u4efb\u52a1", anyway)) }
            assertEquals(1, models[0].awaitCall().number)
            firstStarted.set(true)
            val second = openTaskConversation()
            compose.runOnUiThread { assertTrue(vm.send("\u7b2c\u4e8c\u4e2a\u4efb\u52a1", anyway)) }
            assertEquals(1, models[1].awaitCall().number)
            assertTrue(first != second)

            compose.onNodeWithContentDescription("\u83dc\u5355").performClick()
            compose.waitForIdle()
            // \u300c\u8fdb\u884c\u4e2d\u300d\u65e2\u662f\u5206\u6bb5\u6807\u9898,\u4e5f\u662f\u53e6\u4e00\u4e2a\u5bf9\u8bdd\u90a3\u4e00\u884c\u4e0b\u9762\u7684\u5c0f\u5b57:\u6309\u4f4d\u7f6e\u5206\u5f00\u8ba4——\u6807\u9898\u5728\u4e0a,\u4e0b\u9762\u662f\u90a3\u4e00\u884c(\u6807\u9898\u548c\u5c0f\u5b57\u5408\u5728\u4e00\u4e2a\u53ef\u70b9\u7684\u8282\u70b9\u91cc)
            val inDrawer = hasAnyAncestor(hasTestTag("drawer"))
            val other = compose.onNode(hasText("\u7b2c\u4e00\u4e2a\u4efb\u52a1") and hasText("\u8fdb\u884c\u4e2d") and inDrawer)
            other.assertIsDisplayed()
            val header = compose.onNode(hasText("\u8fdb\u884c\u4e2d") and !hasText("\u7b2c\u4e00\u4e2a\u4efb\u52a1") and inDrawer)
            header.assertIsDisplayed()
            val headerTop = header.fetchSemanticsNode().boundsInWindow.top
            val otherTop = other.fetchSemanticsNode().boundsInWindow.top
            assertTrue("running entry not under the \u8fdb\u884c\u4e2d header: $headerTop vs $otherTop", otherTop > headerTop)
            other.performClick()
            compose.waitForIdle()
            assertEquals(first, vm.ui.value.conversationId)
            assertEquals("\u7b2c\u4e00\u4e2a\u4efb\u52a1", vm.ui.value.exchanges.last().goal)
            shot("parallel-drawer")

            models.forEach { it.answer("done") }
            assertNotNull(pollUntil(20_000) { DeviceTaskState.busy.value.takeIf { !it } })
        } finally {
            DeviceTaskState.runs.value.forEach { it.cancel() }
            pollUntil(15_000) { DeviceTaskState.busy.value.takeIf { !it } }
            flags.setSpeed(prior)
        }
    }
}
