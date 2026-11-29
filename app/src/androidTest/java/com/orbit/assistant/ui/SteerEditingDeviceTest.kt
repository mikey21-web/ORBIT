package com.orbit.assistant.ui

import android.app.UiAutomation
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.task.ScriptedModel
import com.orbit.assistant.task.SteerState
import com.orbit.assistant.task.TaskEnvironment
import com.orbit.assistant.task.TaskService
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.chat.ui.draft
import com.orbit.assistant.settings.ui.models.edit
import com.orbit.assistant.settings.ui.models.use

/** \u771f\u5b9e\u5bf9\u8bdd\u9875\u4e0e\u4efb\u52a1\u670d\u52a1;\u811a\u672c\u6a21\u578b\u5ef6\u8fdf\u53d6\u6d88\u6536\u5c3e,\u8ba9\u6d88\u606f\u7a33\u5b9a\u505c\u5728\u5c1a\u672a\u4ea4\u7ed9\u6a21\u578b\u7684\u9636\u6bb5\u3002 */
@RunWith(AndroidJUnit4::class)
class SteerEditingDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = context.applicationContext as OrbitApp
    private val vm get() = app.chat
    private val script = ScriptedModel()
    private val release = CompletableDeferred<Unit>()
    private val first = AtomicBoolean(true)
    private var priorParallel = false
    private lateinit var conversation: String

    @Before fun setUp() {
        check(pollUntil(10_000) { true.takeIf { !vm.busy() && !app.taskState.busy.value } } != null)
        val flags = FeatureFlags.get(context)
        priorParallel = flags.speedFlags().parallelTasks
        flags.setSpeed(flags.speedFlags().copy(parallelTasks = false))
        val model = object : ChatModel {
            override val capabilities = script.capabilities
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                val hold = first.compareAndSet(true, false)
                try {
                    return script.complete(system, messages, tools)
                } finally {
                    if (hold) withContext(NonCancellable) { release.await() }
                }
            }
        }
        app.tasks.modelFactory = { _, _ -> model }
        app.tasks.lightModelFactory = { _, _ -> null }
        app.tasks.visionModelFactory = { _, _ -> null }
        app.tasks.evalHooks.rememberMemory = false
        app.tasks.evalHooks.learnSkills = false
        conversation = app.conversations.newConversation()
        app.conversations.setTitle(conversation, "\u63d2\u8bdd\u64a4\u56de\u4e0e\u7f16\u8f91\u9a8c\u8bc1")
        compose.runOnUiThread { vm.switchTo(conversation) }
        compose.waitForIdle()
        compose.runOnUiThread {
            val intent = Intent(compose.activity.intent).putExtra(MainActivity.EXTRA_OPEN_CONVERSATION, conversation)
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, intent)
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("composer-field").fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun tearDown() {
        release.complete(Unit)
        if (::conversation.isInitialized) app.taskState.run(conversation)?.let { TaskService.cancel(context, it.key) }
        pollUntil(15_000) { true.takeIf { !app.taskState.busy.value && app.taskState.summarizing.value.isEmpty() } }
        FeatureFlags.get(context).let { it.setSpeed(it.speedFlags().copy(parallelTasks = priorParallel)) }
        app.tasks.evalHooks.reset()
        app.tasks.modelFactory = TaskEnvironment.defaultModelFactory
        app.tasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
        app.tasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
    }

    @Test fun withdrawalRemovesOnlyThatMessageBeforeModelPickup() {
        send("\u8bf7\u6838\u5bf9\u4eca\u5929\u7684\u8d44\u6599")
        script.awaitCall()
        val runId = app.taskState.run(conversation)!!.key
        steer("\u64a4\u56de\u8fd9\u6761\u8865\u5145")
        steer("\u4fdd\u7559\u8fd9\u6761\u8865\u5145")
        compose.waitUntil(5_000) { vm.ui.value.exchanges.single().steers.size == 2 && vm.ui.value.exchanges.single().steers.all { it.state == SteerState.Received } }
        val (withdraw, keep) = vm.ui.value.exchanges.single().steers
        openSteer(withdraw.id)
        compose.onNodeWithTag("message-menu-edit").assertExists()
        compose.onNodeWithTag("message-menu-withdraw").assertExists()
        shot("withdraw-menu")
        compose.onNodeWithTag("message-menu-withdraw").performClick()
        waitMenuClosed()
        compose.onNodeWithTag("message-m0-${withdraw.id}").assertDoesNotExist()
        compose.onNodeWithTag("message-m0-${keep.id}").assertExists()
        release.complete(Unit)
        val next = script.awaitCall().messages.toString()
        assertFalse(next.contains(withdraw.text))
        assertTrue(next.contains(keep.text))
        assertEquals(runId, app.taskState.run(conversation)!!.key)
        assertEquals(1, vm.ui.value.exchanges.size)
        shot("withdraw-result")
    }

    @Test fun editRestoresTheQuoteAndProcessedMessagesHaveNoEditActions() {
        send("\u8bf7\u6838\u5bf9\u4eca\u5929\u7684\u8d44\u6599")
        script.awaitCall()
        val runId = app.taskState.run(conversation)!!.key
        compose.onNodeWithTag("message-u0").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-quote").performClick()
        waitMenuClosed()
        steer("\u987a\u4fbf\u6574\u7406\u603b\u7ed3")
        compose.waitUntil(5_000) { vm.ui.value.exchanges.single().steers.singleOrNull()?.state == SteerState.Received }
        val old = vm.ui.value.exchanges.single().steers.single()
        openSteer(old.id)
        compose.onNodeWithTag("message-menu-edit").performClick()
        waitMenuClosed()
        compose.onNodeWithTag("composer-field").assertTextEquals("\u987a\u4fbf\u6574\u7406\u603b\u7ed3")
        compose.onNodeWithTag("quote-chip").assertExists()
        assertEquals(QuoteMessage.Quote(QuoteMessage.From.You, "\u8bf7\u6838\u5bf9\u4eca\u5929\u7684\u8d44\u6599"), vm.ui.value.quote)
        compose.onNodeWithTag("message-m0-${old.id}").assertDoesNotExist()
        shot("edit-draft")
        compose.onNodeWithTag("composer-field").performTextClearance()
        steer("\u53ea\u6574\u7406\u4e00\u53e5\u603b\u7ed3")
        compose.waitUntil(5_000) { vm.ui.value.exchanges.single().steers.last().state == SteerState.Received }
        release.complete(Unit)
        val next = script.awaitCall().messages.toString()
        assertFalse(next.contains("\u987a\u4fbf\u6574\u7406\u603b\u7ed3"))
        assertTrue(next.contains("\u53ea\u6574\u7406\u4e00\u53e5\u603b\u7ed3"))
        assertTrue(next.contains("Quoting my earlier message"))
        compose.waitUntil(5_000) { vm.ui.value.exchanges.single().steers.last().state == SteerState.Joined }
        assertEquals(runId, app.taskState.run(conversation)!!.key)
        openSteer(vm.ui.value.exchanges.single().steers.last().id)
        compose.onNodeWithTag("message-menu-copy").assertExists()
        compose.onNodeWithTag("message-menu-edit").assertDoesNotExist()
        compose.onNodeWithTag("message-menu-withdraw").assertDoesNotExist()
        shot("processed-menu")
    }

    // \u7535\u8111\u8ffd\u52a0\u7684\u63d2\u8bdd\u53ea\u5f52\u5f53\u524d\u4efb\u52a1:\u624b\u673a\u4e0a\u957f\u6309\u53ea\u6709\u590d\u5236\u3001\u5f15\u7528\u3001\u9009\u62e9\u6587\u5b57,\u64a4\u56de\u4e5f\u88ab\u62d2,\u7167\u5e38\u4ea4\u7ed9\u6a21\u578b
    @Test fun remoteSteersOfferNoWithdrawOrEdit() {
        val started = app.remoteTasks.start("\u8bf7\u6838\u5bf9\u4eca\u5929\u7684\u8d44\u6599", conversation)
        val task = (started as com.orbit.assistant.core.remote.StartOutcome.Started).task
        script.awaitCall()
        val id = checkNotNull(app.remoteTasks.steer(task.id, "\u7535\u8111\u8ffd\u52a0\u7684\u8981\u6c42"))
        compose.waitUntil(5_000) { vm.ui.value.exchanges.lastOrNull()?.steers?.any { it.id == id && it.state == SteerState.Received } == true }
        openSteer(id)
        compose.onNodeWithTag("message-menu-copy").assertExists()
        compose.onNodeWithTag("message-menu-edit").assertDoesNotExist()
        compose.onNodeWithTag("message-menu-withdraw").assertDoesNotExist()
        shot("remote-menu")
        assertFalse(app.taskState.run(conversation)!!.withdrawSteer(id))
        release.complete(Unit)
        assertTrue(script.awaitCall().messages.toString().contains("\u7535\u8111\u8ffd\u52a0\u7684\u8981\u6c42"))
    }

    private fun send(text: String) {
        compose.onNodeWithTag("composer-field").performTextInput(text)
        compose.onNodeWithContentDescription("\u53d1\u9001").assertIsEnabled().performClick()
    }

    private fun steer(text: String) {
        send(text)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("follow-up-steer").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag("follow-up-steer")[0].performClick()
    }

    private fun openSteer(id: String) {
        compose.onNodeWithTag("message-m0-$id").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu").assertExists()
    }

    private fun waitMenuClosed() {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("message-menu").fetchSemanticsNodes().isEmpty() }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val ui = InstrumentationRegistry.getInstrumentation().getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        ui.waitForIdle(250, 5_000)
        android.os.SystemClock.sleep(500)
        val file = File(context.getExternalFilesDir(null), "steer-edit-shots/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { ui.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
