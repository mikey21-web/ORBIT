package com.orbit.assistant.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.chat.*
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.KeyCipher
import javax.crypto.KeyGenerator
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
import com.orbit.assistant.task.ui.SavedChecklistsScreen

@RunWith(AndroidJUnit4::class)
class SavedChecklistsDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.cacheDir, "saved-checklists-test-${UUID.randomUUID()}").apply { mkdirs() }
    private val taskFile = File(directory, "tasks.json")
    private val tasks = RecommendedTaskStore(taskFile).also { it.ensureLoaded { emptyList() } }
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = AesGcmKeyCipher { key }
    private var failWrite = false
    private val listFile = File(directory, "lists.bin")
    private val lists = SavedChecklistStore(listFile, object : KeyCipher {
        override fun encrypt(plain: ByteArray) = if (failWrite) error("unavailable") else cipher.encrypt(plain)
        override fun decrypt(data: ByteArray) = cipher.decrypt(data)
    })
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

    private fun show(): ChatViewModel {
        val vm = ChatViewModel(scope, MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None),
            actions, conversations, parallelFlag = { false }, sandboxReady = MutableStateFlow(false),
            io = Dispatchers.Main.immediate)
        compose.runOnUiThread { vm.openConversation("history") }
        compose.setContent {
            ChatScreen(vm, Prerequisites.Check(emptyList()), MutableStateFlow<Bitmap?>(null), MutableStateFlow(false),
                reduceMotion = true, onOpenDrawer = {}, openSettings = {}, recommendations = tasks, checklists = lists)
        }
        compose.waitForIdle()
        return vm
    }

    /** \u6e05\u5355\u7ba1\u7406\u9875\u73b0\u5728\u53ea\u7ecf\u8bbe\u7f6e\u9875\u8fdb\u5165;\u7ba1\u7406\u7c7b\u7528\u4f8b\u76f4\u63a5\u7ec4\u5408\u8fd9\u4e2a\u5c4f,\u4e0d\u518d\u8d70\u8f93\u5165\u680f\u661f\u6807\u3002 */
    private fun showChecklists() {
        compose.setContent { SavedChecklistsScreen(lists, onBack = {}) }
        compose.waitForIdle()
    }


    @Test fun saveSupplementUpdateCompareAndReuseLatestReply() {
        val first = "\u5df2\u786e\u5b9a\uff1a\u6570\u91cf20\u4ef6\u3002\n\n\u5f85\u8865\u5145\uff1a\u4ea4\u671f\u3002"
        val updated = "\u5df2\u786e\u5b9a\uff1a\u6570\u91cf30\u4ef6\uff0c\u5468\u4e94\u4ea4\u4ed8\u3002\n\n\u4e0b\u4e00\u6b65\uff1a\u786e\u8ba4\u6536\u8d27\u5730\u5740\u3002"
        conversations.append("history", Turn("\u6574\u7406\u91c7\u8d2d\u9700\u6c42", first, "succeeded"))
        conversations.append("history", Turn("\u6570\u91cf\u6539\u4e3a30\u4ef6\uff0c\u5468\u4e94\u4ea4\u4ed8", updated, "succeeded"))
        show()
        compose.onNodeWithText("\u5df2\u786e\u5b9a\uff1a\u6570\u91cf20\u4ef6\u3002").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-checklist").performClick()
        compose.onNodeWithText("\u65b0\u5efa\u6e05\u5355").performClick()
        compose.onNodeWithTag("checklist-title").performTextReplacement("\u91c7\u8d2d\u9700\u6c42")
        compose.onNodeWithTag("checklist-save").performClick()
        compose.waitUntil(5_000) { lists.items.value.size == 1 }
        val id = lists.items.value.single().id
        assertEquals("history", lists.items.value.single().current.source!!.conversationId)
        compose.onNodeWithTag("checklist-update").performClick()
        compose.onNodeWithTag("checklist-action-apply").assertIsNotEnabled()
        compose.onNodeWithTag("checklist-action-input").performTextReplacement("\u6570\u91cf\u6539\u4e3a30\u4ef6\uff0c\u5468\u4e94\u4ea4\u4ed8")
        snapshot("supplement")
        compose.onNodeWithTag("checklist-action-apply").performClick()
        val updateRequest = compose.onNodeWithTag("composer-field").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
        assertTrue(updateRequest.contains("\u6570\u91cf20\u4ef6"))
        assertTrue(updateRequest.contains("\u6570\u91cf\u6539\u4e3a30\u4ef6\uff0c\u5468\u4e94\u4ea4\u4ed8"))
        assertTrue(started.isEmpty())

        // A completed update reply is a fixture: no model or external app is called by this UI test.
        compose.onNodeWithText("\u5df2\u786e\u5b9a\uff1a\u6570\u91cf30\u4ef6\uff0c\u5468\u4e94\u4ea4\u4ed8\u3002").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-checklist").performClick()
        compose.onNodeWithText("\u91c7\u8d2d\u9700\u6c42").performClick()
        compose.onNodeWithTag("checklist-input").assert(hasText("\u6570\u91cf30\u4ef6", substring = true))
        compose.onNodeWithTag("checklist-save").performClick()
        compose.waitUntil(5_000) { lists.items.value.single().current.version == 2 }
        snapshot("latest")
        compose.onNodeWithText("\u53d8\u5316\u4e0e\u5386\u53f2").performScrollTo().performClick()
        compose.onNodeWithText("\u7b2c 2 \u7248").performClick()
        compose.onNodeWithText("\u65b0\u589e\u6216\u6539\u5199").assertExists()
        compose.onNodeWithText("\u79fb\u9664\u6216\u66ff\u6362").assertExists()
        snapshot("changes")
        compose.onNodeWithText("\u4fdd\u5b58\u65f6\u7684\u6765\u6e90\u56de\u590d").performScrollTo().performClick()
        compose.onNodeWithText("\u77e5\u9053\u4e86").performClick()
        compose.onNodeWithContentDescription("\u8fd4\u56de").performClick()
        compose.onNodeWithText("\u590d\u5236").performScrollTo().performClick()
        compose.runOnIdle {
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            assertEquals(lists.items.value.single().current.body, clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
        compose.onNodeWithTag("checklist-reuse").performScrollTo().performClick()
        compose.onNodeWithTag("checklist-action-input").performTextReplacement("\u62df\u4e00\u6761\u786e\u8ba4\u6d88\u606f")
        compose.onNodeWithTag("checklist-action-apply").performClick()
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        compose.onNodeWithTag("composer-field").assertTextEquals(updateRequest)
        compose.onNodeWithText("\u5df2\u786e\u5b9a\uff1a\u6570\u91cf30\u4ef6\uff0c\u5468\u4e94\u4ea4\u4ed8\u3002").performTouchInput { longClick() }
        compose.onNodeWithTag("message-menu-checklist").performClick()
        compose.onNodeWithText("\u91c7\u8d2d\u9700\u6c42").performClick()
        compose.onNodeWithTag("checklist-reuse").performClick()
        compose.onNodeWithTag("checklist-action-input").performTextReplacement("\u62df\u4e00\u6761\u786e\u8ba4\u6d88\u606f")
        compose.onNodeWithTag("checklist-action-apply").performClick()
        compose.onNodeWithTag("checklist-replace-draft").performClick()
        val next = compose.onNodeWithTag("composer-field").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
        assertTrue(next.contains("\u62df\u4e00\u6761\u786e\u8ba4\u6d88\u606f") && next.contains("\u6570\u91cf30\u4ef6"))
        assertFalse(next.contains("\u6570\u91cf20\u4ef6"))
        val reopened = SavedChecklistStore(listFile, cipher).also { assertTrue(it.load()) }
        assertEquals(lists.items.value, reopened.items.value)
        assertEquals(id, reopened.items.value.single().id)
        assertEquals(2, reopened.items.value.single().revisions.size)
        assertTrue(started.isEmpty())
    }

    @Test fun failedSavePreservesEditsAndHistoryThenDeletionPersists() {
        showChecklists()
        compose.onNodeWithText("\u65b0\u5efa\u6e05\u5355").performClick()
        compose.onNodeWithTag("checklist-title").performTextReplacement("\u7ef4\u4fee\u5b89\u6392")
        compose.onNodeWithTag("checklist-input").performTextReplacement("\u6545\u969c\uff1a\u65e0\u6cd5\u542f\u52a8\n\u4e0a\u95e8\u65f6\u95f4\uff1a\u5f85\u786e\u8ba4")
        compose.onNodeWithTag("checklist-save").performClick()
        compose.waitUntil(5_000) { lists.items.value.size == 1 }
        compose.onNodeWithText("\u7f16\u8f91\u6e05\u5355").performClick()
        val revised = "\u6545\u969c\uff1a\u65e0\u6cd5\u542f\u52a8\n\u4e0a\u95e8\u65f6\u95f4\uff1a\u5468\u516d\u4e0a\u5348"
        compose.onNodeWithTag("checklist-input").performTextReplacement(revised)
        failWrite = true
        compose.onNodeWithTag("checklist-save").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u6ca1\u80fd\u4fdd\u5b58\uff0c\u8bf7\u518d\u8bd5\u4e00\u6b21\u3002").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("checklist-input").assert(hasText(revised))
        assertEquals(1, lists.items.value.single().current.version)
        failWrite = false
        compose.onNodeWithTag("checklist-save").performClick()
        compose.waitUntil(5_000) { lists.items.value.single().current.version == 2 }
        compose.onNodeWithText("\u5220\u9664").performScrollTo().performClick()
        compose.onNodeWithTag("checklist-delete").performClick()
        compose.waitUntil(5_000) { lists.items.value.isEmpty() }
        assertTrue(SavedChecklistStore(listFile, cipher).also { assertTrue(it.load()) }.items.value.isEmpty())
    }

    private fun snapshot(name: String) {
        compose.waitForIdle()
        // Window-manager dialog animations are outside Compose idling. Capture the settled window.
        android.os.SystemClock.sleep(800)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "checklist-$name-${bitmap.width}.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
