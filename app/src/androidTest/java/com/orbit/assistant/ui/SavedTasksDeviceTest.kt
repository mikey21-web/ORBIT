package com.orbit.assistant.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.RecommendedTaskStore
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import com.orbit.assistant.chat.ui.ChatScreen
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.TaskActions
import com.orbit.assistant.chat.ui.draft
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.task.ui.RecommendedTasksScreen

@RunWith(AndroidJUnit4::class)
class SavedTasksDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.cacheDir, "saved-tasks-test-${UUID.randomUUID()}").apply { mkdirs() }
    private val taskFile = File(directory, "tasks.json")
    private val tasks = RecommendedTaskStore(taskFile).also { it.ensureLoaded { emptyList() } }
    private val conversations = ConversationStore(File(directory, "chats"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val started = mutableListOf<String>()
    private val actions = object : TaskActions {
        override fun start(goal: String, conversationId: String) { started += goal }
        override fun cancel() {}
        override fun resume() {}
        override fun takeOver() {}
        override fun handBack() {}
        override fun finishedMyself() {}
        override fun skip() {}
        override fun answer(text: String) {}
        override fun approve(key: Int) {}
        override fun decline(key: Int) {}
    }

    @After fun cleanUp() { scope.cancel(); directory.deleteRecursively() }

    /** \u540c\u4e00\u7528\u4f8b\u91cc\u804a\u5929\u5c4f\u4e0e\u5e38\u7528\u4efb\u52a1\u9875\u6765\u56de\u5207:Compose \u6d4b\u8bd5\u89c4\u5219\u53ea\u5141\u8bb8 setContent \u4e00\u6b21,\u6240\u4ee5\u53ea\u6302\u4e00\u4e2a\u5bbf\u4e3b\u3001\u6362\u9875\u9760\u72b6\u6001\u3002 */
    private var page by mutableStateOf<(@Composable () -> Unit)?>(null)
    private var hosted = false

    private fun host(content: @Composable () -> Unit) {
        compose.runOnUiThread { page = content }
        if (!hosted) {
            hosted = true
            compose.setContent { page?.invoke() }
        }
        compose.waitForIdle()
    }

    private fun show(): ChatViewModel {
        val vm = ChatViewModel(scope, MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None),
            actions, conversations, parallelFlag = { false }, sandboxReady = MutableStateFlow(false),
            io = Dispatchers.Main.immediate)
        compose.runOnUiThread { vm.openConversation("history") }
        host {
            ChatScreen(vm, Prerequisites.Check(emptyList()), MutableStateFlow<Bitmap?>(null), MutableStateFlow(false),
                reduceMotion = true, onOpenDrawer = {}, openSettings = {}, recommendations = tasks)
        }
        return vm
    }

    /** \u63a8\u8350\u4efb\u52a1\u9875\u73b0\u5728\u53ea\u7ecf\u8bbe\u7f6e\u9875\u8fdb\u5165;\u7ba1\u7406\u7c7b\u7528\u4f8b\u76f4\u63a5\u7ec4\u5408\u8fd9\u4e2a\u5c4f,\u4e0d\u518d\u8d70\u8f93\u5165\u680f\u661f\u6807\u3002 */
    private fun showSavedTasks() = host { RecommendedTasksScreen(tasks, onBack = {}, onPick = {}) }

    @Test fun saveHistoryEditAndReuseWithoutSendingOrLosingDraft() {
        val prompt = "\u6253\u5f00\u6d4f\u89c8\u5668\uff0c\u641c\u7d22\u65e5\u8bed\u4e94\u5341\u97f3\u5b66\u4e60\u8d44\u6599\uff0c\u6574\u7406\u4e09\u4e2a\u9002\u5408\u521d\u5b66\u8005\u7684\u7ec3\u4e60\u65b9\u6cd5\u3002"
        val original = Turn("> [Quoting your earlier reply]\n> \u5148\u5b66\u4e94\u5341\u97f3\uff0c\u518d\u7ec3\u4e60\u5355\u8bcd\u3002\n\n$prompt", "\u5df2\u6574\u7406\u597d\u5b66\u4e60\u8d44\u6599\u3002", "succeeded")
        conversations.append("history", original)
        val historyBefore = conversations.turns("history")
        show()
        compose.onNodeWithText("\u5df2\u6574\u7406\u597d\u5b66\u4e60\u8d44\u6599\u3002").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-save-task").assertDoesNotExist()
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("message-menu").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText(prompt).performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-save-task").performClick()
        compose.onNodeWithTag("saved-task-prompt").assert(hasText(prompt))
        compose.onNodeWithTag("saved-task-title").performTextReplacement("\u65e5\u8bed\u5165\u95e8\u8d44\u6599")
        snapshot("save")
        compose.onNodeWithTag("recommendations-save").performClick()
        compose.waitUntil(5_000) { tasks.tasks.value.size == 1 }
        assertEquals(historyBefore, conversations.turns("history"))

        showSavedTasks()
        snapshot("list")
        compose.onNodeWithContentDescription("\u7f16\u8f91\u5e38\u7528\u4efb\u52a1").performClick()
        val edited = "$prompt\n\u9644\u4e0a\u6765\u6e90\u94fe\u63a5\u3002"
        compose.onNodeWithTag("saved-task-prompt").performTextReplacement(edited)
        compose.onNodeWithTag("recommendations-save").performClick()
        compose.waitUntil(5_000) { tasks.tasks.value.single().prompt == edited }
        val reopened = RecommendedTaskStore(taskFile).also { it.ensureLoaded { emptyList() } }
        assertEquals(tasks.tasks.value, reopened.tasks.value)
        assertTrue(started.isEmpty())
    }

    @Test fun manuallyCreateValidateCancelAndDelete() {
        showSavedTasks()
        compose.onNodeWithText("\u6dfb\u52a0\u5e38\u7528\u4efb\u52a1").performClick()
        compose.onNodeWithTag("recommendations-save").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u8bf7\u586b\u5199\u6807\u9898").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u8bf7\u586b\u5199\u6807\u9898").assertExists()
        compose.onNodeWithTag("saved-task-title").performTextReplacement("\u6574\u7406\u4e0b\u8f7d\u6587\u4ef6")
        compose.onNodeWithTag("saved-task-prompt").performTextReplacement("\u67e5\u770b\u4e0b\u8f7d\u76ee\u5f55\uff0c\u6309\u6587\u4ef6\u7c7b\u578b\u6574\u7406\u4e00\u4efd\u6e05\u5355\u3002")
        compose.onNodeWithTag("recommendations-save").performClick()
        compose.waitUntil(5_000) { tasks.tasks.value.size == 1 }
        compose.onNodeWithContentDescription("\u7f16\u8f91\u5e38\u7528\u4efb\u52a1").performClick()
        compose.onNodeWithTag("saved-task-title").performTextReplacement("\u53d6\u6d88\u7684\u4fee\u6539")
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        compose.onNodeWithText("\u6574\u7406\u4e0b\u8f7d\u6587\u4ef6").assertExists()
        compose.onNodeWithContentDescription("\u5220\u9664").performClick()
        compose.onNodeWithTag("recommendations-delete").performClick()
        compose.waitUntil(5_000) { tasks.tasks.value.isEmpty() }
        compose.onNodeWithText("\u8fd8\u6ca1\u6709\u5e38\u7528\u4efb\u52a1").assertExists()
        val reopened = RecommendedTaskStore(taskFile).also { it.ensureLoaded { listOf("\u4e0d\u8981\u6062\u590d" to "\u9ed8\u8ba4\u5185\u5bb9") } }
        assertTrue(reopened.tasks.value.isEmpty())
        assertTrue(started.isEmpty())
    }


    @OptIn(ExperimentalTestApi::class)
    @Test fun insertFieldsAndReuseForPurchasingLearningAndRepairs() {
        showSavedTasks()
        compose.onNodeWithText("\u6dfb\u52a0\u5e38\u7528\u4efb\u52a1").performClick()
        compose.onNodeWithTag("saved-task-title").performTextReplacement("\u6574\u7406\u6c9f\u901a\u9700\u6c42")
        compose.onNodeWithTag("saved-task-prompt").performTextReplacement("\u67e5\u770b\u6d4b\u8bd5\u8054\u7cfb\u4eba")
        compose.onNodeWithTag("saved-task-prompt").performTextInputSelection(androidx.compose.ui.text.TextRange(2, 7))
        for ((name, suffix) in listOf("\u8054\u7cfb\u4eba" to "\u5728", "\u65f6\u95f4\u8303\u56f4" to "\u7684\u6d88\u606f\uff0c\u6574\u7406", "\u5173\u6ce8\u5185\u5bb9" to "\u3002")) {
            compose.onNodeWithTag("task-field-add").performScrollTo().performClick()
            compose.onNodeWithTag("task-field-insert").assertIsNotEnabled()
            compose.onNodeWithTag("task-field-name").performTextReplacement(name)
            compose.onNodeWithTag("task-field-insert").performClick()
            compose.onNodeWithTag("saved-task-prompt").performTextInput(suffix)
        }
        val template = "\u67e5\u770b{{\u8054\u7cfb\u4eba}}\u5728{{\u65f6\u95f4\u8303\u56f4}}\u7684\u6d88\u606f\uff0c\u6574\u7406{{\u5173\u6ce8\u5185\u5bb9}}\u3002"
        compose.onNodeWithTag("saved-task-prompt").assert(hasText(template))
        snapshot("template-editor")
        compose.onNodeWithTag("recommendations-save").performClick()
        compose.waitUntil(5_000) { tasks.tasks.value.size == 1 }
        assertTrue(tasks.tasks.value.single().fillIn)
        show()
        compose.onNodeWithText("\u6574\u7406\u6c9f\u901a\u9700\u6c42").performClick()
        compose.onNodeWithTag("task-fill-apply").assertIsNotEnabled()
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        compose.onNodeWithTag("composer-field").assertTextEquals("")

        var previous = ""
        val scenarios = listOf(
            listOf("\u6d4b\u8bd5\u91c7\u8d2d", "\u8fd1\u4e09\u5929", "\u5c3a\u5bf8\u3001\u6570\u91cf\u548c\u4ea4\u671f"),
            listOf("\u65e5\u8bed\u5b66\u4e60\u7fa4", "\u4eca\u5929", "\u4e94\u5341\u97f3\u8bb0\u5fc6\u65b9\u6cd5"),
            listOf("\u7ef4\u4fee\u5e08\u5085", "\u672c\u5468", "\u6545\u969c\u73b0\u8c61\u3001\u5730\u5740\u548c\u4e0a\u95e8\u65f6\u95f4"),
        )
        for ((index, values) in scenarios.withIndex()) {
            compose.onNodeWithText("\u6574\u7406\u6c9f\u901a\u9700\u6c42").performClick()
            compose.onNodeWithTag("task-fill-0").assert(hasText(""))
            compose.onNodeWithTag("task-fill-apply").assertIsNotEnabled()
            values.forEachIndexed { i, value -> compose.onNodeWithTag("task-fill-$i").performTextReplacement(value) }
            if (index == 0) snapshot("template-form")
            compose.onNodeWithTag("task-fill-apply").performClick()
            if (previous.isNotEmpty()) {
                compose.onNodeWithTag("composer-field").assertTextEquals(previous)
                compose.onNodeWithTag("confirm-replace-draft").performClick()
            }
            previous = "\u67e5\u770b${values[0]}\u5728${values[1]}\u7684\u6d88\u606f\uff0c\u6574\u7406${values[2]}\u3002"
            compose.onNodeWithTag("composer-field").assertTextEquals(previous)
            if (index == 0) snapshot("template-filled")
        }
        assertEquals(template, tasks.tasks.value.single().prompt)
        val reopened = RecommendedTaskStore(taskFile).also { it.ensureLoaded { emptyList() } }
        assertEquals(tasks.tasks.value, reopened.tasks.value)
        assertFalse(taskFile.readText().contains("\u6d4b\u8bd5\u91c7\u8d2d"))
        assertTrue(started.isEmpty())
    }

    @Test fun homeTemplatesProtectDraftAndLegacyBracesStayLiteral() {
        tasks.add("\u666e\u901a\u6587\u5b57", "\u539f\u6837\u4fdd\u7559{{\u5185\u5bb9}}")
        tasks.add("\u5b66\u4e60\u65b9\u6cd5", "\u641c\u7d22{{\u4e3b\u9898}}\uff0c\u6574\u7406{{\u4e3b\u9898}}\u7684\u7ec3\u4e60\u65b9\u6cd5\u3002", fillIn = true)
        show()
        compose.onNodeWithText("\u666e\u901a\u6587\u5b57").performClick()
        compose.onNodeWithTag("composer-field").assertTextEquals("\u539f\u6837\u4fdd\u7559{{\u5185\u5bb9}}")
        compose.onNodeWithTag("task-fill-apply").assertDoesNotExist()
        compose.onNodeWithText("\u5b66\u4e60\u65b9\u6cd5").performClick()
        compose.onNodeWithTag("task-fill-1").assertDoesNotExist()
        compose.onNodeWithTag("task-fill-0").performTextReplacement("\u65e5\u8bed\u4e94\u5341\u97f3")
        compose.onNodeWithTag("task-fill-apply").performClick()
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        compose.onNodeWithTag("composer-field").assertTextEquals("\u539f\u6837\u4fdd\u7559{{\u5185\u5bb9}}")
        compose.onNodeWithText("\u5b66\u4e60\u65b9\u6cd5").performClick()
        compose.onNodeWithTag("task-fill-0").performTextReplacement("\u65e5\u8bed\u4e94\u5341\u97f3")
        compose.onNodeWithTag("task-fill-apply").performClick()
        compose.onNodeWithTag("confirm-replace-draft").performClick()
        compose.onNodeWithTag("composer-field").assertTextEquals("\u641c\u7d22\u65e5\u8bed\u4e94\u5341\u97f3\uff0c\u6574\u7406\u65e5\u8bed\u4e94\u5341\u97f3\u7684\u7ec3\u4e60\u65b9\u6cd5\u3002")
        assertTrue(started.isEmpty())
    }

    private fun snapshot(name: String) {
        compose.waitForIdle()
        // Window-manager dialog animations are outside Compose idling. Capture the settled window.
        android.os.SystemClock.sleep(800)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "saved-task-$name-${bitmap.width}.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
