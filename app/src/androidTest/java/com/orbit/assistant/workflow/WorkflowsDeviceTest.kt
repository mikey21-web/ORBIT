package com.orbit.assistant.workflow

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.workflow.ui.WorkflowsScreen
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator

@RunWith(AndroidJUnit4::class)
class WorkflowsDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.cacheDir, "workflows-test-${UUID.randomUUID()}").apply { mkdirs() }
    private val file = File(directory, "store.bin")
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = AesGcmKeyCipher { key }
    private var fail = false
    private val store = WorkflowStore(file, object : KeyCipher {
        override fun encrypt(plain: ByteArray) = if (fail) error("disk") else cipher.encrypt(plain)
        override fun decrypt(data: ByteArray) = cipher.decrypt(data)
    })
    private val dispatched = CopyOnWriteArrayList<WorkflowDispatch>()
    private val runtime = WorkflowRuntime(store) { dispatched += it }
    private var reused = ""
    @After fun clean() { directory.deleteRecursively() }
    private fun show() {
        compose.setContent { WorkflowsScreen(runtime, onBack = {}, onOpenConversation = {}, onUseResult = { reused = it }) }
        compose.waitUntil(5_000) { store.loaded.value }
    }
    private fun seed(): WorkflowTemplate = store.saveTemplate("study", 0, "\u65e5\u8bed\u8d44\u6599\u6574\u7406", listOf(
        WorkflowStep(title = "\u627e\u5b66\u4e60\u8d44\u6599", instruction = "\u641c\u7d22\u9002\u5408\u521d\u5b66\u8005\u7684\u4e94\u5341\u97f3\u5b66\u4e60\u8d44\u6599"),
        WorkflowStep(title = "\u5b89\u6392\u4e03\u5929\u5b66\u4e60", instruction = "\u6839\u636e\u8d44\u6599\u5236\u8ba2\u6bcf\u5929\u4e8c\u5341\u5206\u949f\u7684\u5b66\u4e60\u8ba1\u5212")))
    private fun snapshot(name: String) {
        compose.waitForIdle(); Thread.sleep(800)
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "workflow-$name-${shot.width}.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()
    }
    @Test fun createEditExecutePauseContinueAndReuse() {
        show()
        compose.onNodeWithTag("workflow-new").performClick()
        compose.onNodeWithTag("workflow-title").performTextReplacement("\u65e5\u8bed\u8d44\u6599\u6574\u7406")
        compose.onNodeWithTag("workflow-step-title-0").performTextReplacement("\u627e\u5b66\u4e60\u8d44\u6599")
        compose.onNodeWithTag("workflow-step-instruction-0").performTextReplacement("\u641c\u7d22\u4e94\u5341\u97f3\u5165\u95e8\u8d44\u6599")
        compose.onNodeWithTag("workflow-step-title-1").performScrollTo().performTextReplacement("\u5b89\u6392\u4e03\u5929\u5b66\u4e60")
        compose.onNodeWithTag("workflow-step-instruction-1").performScrollTo().performTextReplacement("\u6839\u636e\u8d44\u6599\u5236\u8ba2\u6bcf\u5929\u4e8c\u5341\u5206\u949f\u7684\u5b66\u4e60\u8ba1\u5212")
        compose.onNodeWithTag("workflow-save").performScrollTo().performClick()
        compose.waitUntil(5_000) { store.data.value.templates.size == 1 }
        compose.onNodeWithTag("workflow-start").performClick()
        compose.onNodeWithTag("workflow-dialog-input").performTextReplacement("\u4ece\u4e94\u5341\u97f3\u5f00\u59cb\uff0c\u6bcf\u5929\u4e8c\u5341\u5206\u949f")
        snapshot("start")
        compose.onNodeWithTag("workflow-dialog-apply").performClick()
        compose.waitUntil(5_000) { dispatched.size == 1 }
        val first = dispatched[0]; store.claim(first.attemptId)
        compose.onNodeWithText("\u6b64\u6b65\u5b8c\u6210\u540e\u6682\u505c").performClick()
        compose.waitUntil(5_000) { store.data.value.runs.single().phase == WorkflowPhase.Pausing }
        runtime.complete(first.attemptId, true, "\u5148\u5b66\u5e73\u5047\u540d\uff0c\u6bcf\u5929\u8bb0\u4e00\u884c\uff0c\u5e76\u7528\u5355\u8bcd\u590d\u4e60\u3002")
        compose.waitUntil(5_000) { store.data.value.runs.single().phase == WorkflowPhase.Paused }
        snapshot("paused")
        assertEquals(1, dispatched.size)
        compose.onNodeWithTag("workflow-continue").performClick()
        compose.waitUntil(5_000) { dispatched.size == 2 }
        val second = dispatched[1]
        assertTrue(second.previous.contains("\u5e73\u5047\u540d")); assertTrue(second.input.contains("\u4e8c\u5341\u5206\u949f"))
        store.claim(second.attemptId)
        runtime.complete(second.attemptId, true, "\u7b2c1\u5929\uff1aあ\u884c\u3002\u7b2c2\u5929\uff1aか\u884c\u3002\u7b2c3\u5929\uff1aさ\u884c\u3002\u6bcf\u5929\u7528\u5355\u8bcd\u590d\u4e60\u3002")
        compose.waitUntil(5_000) { store.data.value.runs.single().phase == WorkflowPhase.Completed }
        snapshot("completed")
        compose.onNodeWithTag("workflow-use-result").performClick()
        assertTrue(reused.contains("\u7b2c1\u5929"))
        assertEquals(store.data.value, WorkflowStore(file, cipher).also { it.load() }.data.value)
        compose.onNodeWithText("\u518d\u6267\u884c\u4e00\u6b21").performScrollTo().performClick()
        compose.onNodeWithTag("workflow-dialog-input").performTextReplacement("\u8fd9\u6b21\u5b66\u4e60\u7247\u5047\u540d")
        compose.onNodeWithTag("workflow-dialog-apply").performClick()
        compose.waitUntil(5_000) { dispatched.size == 3 }
        assertEquals("\u8fd9\u6b21\u5b66\u4e60\u7247\u5047\u540d", dispatched.last().input)
        assertEquals("", dispatched.last().previous)
        assertEquals(2, store.data.value.runs.size)
    }
    @Test fun interruptedStepManualResultAndSaveFailureDoNotRepeatActions() {
        val template = seed(); val id = runtime.start(template, "\u4e94\u5341\u97f3")
        val first = dispatched.single(); store.claim(first.attemptId)
        runtime.complete(first.attemptId, false, "\u627e\u5230\u5165\u95e8\u8d44\u6599\uff0c\u4f46\u6ca1\u80fd\u6838\u5bf9\u94fe\u63a5\u3002", "\u6d4b\u8bd5\u4e2d\u65ad")
        show()
        compose.onAllNodesWithText("\u65e5\u8bed\u8d44\u6599\u6574\u7406").onLast().performClick()
        compose.onNodeWithTag("workflow-resolve").performClick()
        compose.onNodeWithTag("workflow-dialog-input").performTextReplacement("\u8d44\u6599\u5df2\u6838\u5bf9\uff1a\u5148\u5b66\u5e73\u5047\u540d\uff0c\u6bcf\u5929\u4e00\u884c\u3002")
        fail = true
        compose.onNodeWithTag("workflow-dialog-apply").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u6ca1\u80fd\u4fdd\u5b58\uff0c\u8bf7\u518d\u8bd5\u4e00\u6b21\u3002").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("workflow-dialog-input").assertTextContains("\u8d44\u6599\u5df2\u6838\u5bf9\uff1a\u5148\u5b66\u5e73\u5047\u540d\uff0c\u6bcf\u5929\u4e00\u884c\u3002")
        assertEquals(1, dispatched.size); assertEquals(WorkflowPhase.Review, store.data.value.runs.single().phase)
        fail = false
        compose.onNodeWithTag("workflow-dialog-apply").performClick()
        compose.waitUntil(5_000) { dispatched.size == 2 }
        assertTrue(dispatched.last().previous.contains("\u8d44\u6599\u5df2\u6838\u5bf9"))
        val second = dispatched.last(); store.claim(second.attemptId)
        runtime.complete(second.attemptId, false, "\u672a\u5b8c\u6210\u8ba1\u5212", "\u7f51\u7edc\u4e2d\u65ad")
        compose.onNodeWithTag("workflow-retry").performScrollTo().performClick()
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        assertEquals(2, dispatched.size)
        snapshot("review")
        compose.onNodeWithTag("workflow-retry").performScrollTo().performClick()
        compose.onNodeWithTag("workflow-retry-confirm").performClick()
        compose.waitUntil(5_000) { dispatched.size == 3 }
        assertNotEquals(second.attemptId, dispatched.last().attemptId)
        assertEquals(2, store.data.value.runs.single().attempts.last().size)
        assertEquals(id, store.data.value.runs.single().id)
    }
}
