package com.orbit.assistant.task.ui

import android.content.ClipboardManager
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.run.record.PlaybackMark
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.record.RunStore
import org.junit.Rule
import org.junit.Test
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import com.orbit.assistant.settings.ui.models.use

/** \u4f7f\u7528\u72ec\u7acb\u6d4b\u8bd5\u8bb0\u5f55\uff0c\u4e0d\u64cd\u4f5c\u771f\u5b9e\u8bbe\u5907\u6216\u8c03\u7528\u6a21\u578b\u3002 */
@RunWith(AndroidJUnit4::class)
class TaskReportScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    private val dirs = mutableListOf<java.io.File>()
    @After fun cleanup() { dirs.forEach { it.deleteRecursively() } }

    private fun vm(): TaskReportViewModel {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = java.io.File(context.cacheDir, "report-test-${java.util.UUID.randomUUID()}")
        dirs += dir
        val store = RunStore(dir, { null }, 30, System::currentTimeMillis) { it }
        val h = store.open("\u62a5\u544a\u754c\u9762\u6d4b\u8bd5")
        val bitmap = Bitmap.createBitmap(180, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.LTGRAY) }
        val bytes = ByteArrayOutputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() }
        bitmap.recycle()
        h.event(RunEvent.TaskStarted(1, "\u62a5\u544a\u754c\u9762\u6d4b\u8bd5", "test"))
        (1..4).forEach { h.media(it, bytes) }
        h.event(RunEvent.TaskPlayback(2, 1, "phone_tap", "a", 1, 2, PlaybackMark("tap", 500, 500)))
        h.event(RunEvent.TaskPlayback(3, 2, "phone_swipe", "b", 3, 4, PlaybackMark("swipe", 500, 800, 500, 200)))
        h.event(RunEvent.TaskEnded(4, "succeeded", "## \u67e5\u8be2\u7ed3\u679c\n\u5b8c\u6574\u7684\u6d4b\u8bd5\u62a5\u544a\u3002"))
        h.close()
        return TaskReportViewModel(store, h.runId)
    }

    @Test fun entriesOpenReportAndEvidenceOpensReplayWithMarkers() {
        val vm = vm()
        compose.setContent {
            var page by remember { mutableStateOf("chat") }
            var screenshot by remember { mutableStateOf<Int?>(null) }
            when (page) {
                "chat" -> TaskReportEntries({ page = "report" }, { page = "replay" })
                "report" -> TaskReportScreen(vm, { page = "chat" }, { screenshot = it; page = "replay" }, {})
                else -> TaskPlaybackScreen(vm, screenshot, { page = "report" })
            }
        }
        compose.onNodeWithText("\u4efb\u52a1\u62a5\u544a").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u5b8c\u6574\u7684\u6d4b\u8bd5\u62a5\u544a\u3002").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u64cd\u4f5c\u56de\u653e").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-mark-tap").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u4e0b\u4e00\u6b65").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-frame-2").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("playback-mark-tap").assertDoesNotExist()
        compose.onAllNodesWithText("\u64cd\u4f5c\u7ed3\u679c").assertCountEquals(2)
        compose.onNodeWithText("\u4e0b\u4e00\u6b65").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-mark-swipe").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u4e0b\u4e00\u6b65").performClick()
        compose.onNodeWithTag("playback-mark-swipe").assertDoesNotExist()
        compose.onNodeWithText("\u64cd\u4f5c\u524d").assertDoesNotExist()
        compose.onNodeWithText("\u64cd\u4f5c\u540e").assertDoesNotExist()
        val image = compose.onNodeWithTag("playback-image").fetchSemanticsNode().boundsInRoot
        val viewport = compose.onNodeWithTag("playback-viewport").fetchSemanticsNode().boundsInRoot
        assertTrue(image.top >= viewport.top && image.bottom <= viewport.bottom + 1)
        assertTrue(image.left >= viewport.left && image.right <= viewport.right + 1)
        compose.onNodeWithText("\u64ad\u653e\u56de\u653e").assertIsDisplayed()
        compose.onAllNodesWithText("\u7ed3\u675f\u65f6\u9875\u9762").assertCountEquals(2)
        compose.onNodeWithText("\u6b65\u9aa4\u660e\u7ec6").assertDoesNotExist()
        compose.onNodeWithText("1×").performClick()
        compose.onNodeWithText("2×").assertExists()
    }
    @Test fun exportMenuCopiesAndSharesTheReportWithoutSavingAFile() {
        val vm = vm()
        compose.setContent { TaskReportScreen(vm, {}, {}, {}) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u5b8c\u6574\u7684\u6d4b\u8bd5\u62a5\u544a\u3002").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u5bfc\u51fa").performClick()
        compose.onNodeWithText("\u590d\u5236\u4e3a Markdown").assertExists()
        compose.onNodeWithText("\u5206\u4eab\u62a5\u544a").performClick()
        compose.onNodeWithText("\u7eaf\u6587\u672c").assertExists()
        compose.onNodeWithText("TXT \u6587\u4ef6").assertExists()
        compose.onNodeWithText("Markdown \u6587\u4ef6").assertExists()
        compose.onNodeWithText("Word \u6587\u4ef6").assertExists()
        compose.onNodeWithText("\u5173\u95ed").performClick()
        compose.onNodeWithText("\u5bfc\u51fa").performClick()
        compose.onNodeWithText("\u590d\u5236\u4e3a\u7eaf\u6587\u672c").performClick()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(ClipboardManager::class.java)
        compose.waitUntil(5_000) { clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.contains("\u5b8c\u6574\u7684\u6d4b\u8bd5\u62a5\u544a\u3002") == true }
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copied.contains("\u62a5\u544a\u754c\u9762\u6d4b\u8bd5"))
        assertTrue(copied.contains("\u5b8c\u6574\u7684\u6d4b\u8bd5\u62a5\u544a\u3002"))
        assertFalse(copied.contains("**"))
    }

    @Test fun keyScreenshotOpensItsResultInsteadOfThePrecedingGesture() {
        val vm = vm()
        compose.setContent {
            var replay by remember { mutableStateOf(false) }
            var screenshot by remember { mutableStateOf<Int?>(null) }
            if (replay) TaskPlaybackScreen(vm, screenshot, {})
            else TaskReportScreen(vm, {}, { screenshot = it; replay = true }, {})
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("\u5b8c\u6574\u7684\u6d4b\u8bd5\u62a5\u544a\u3002").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u7ed3\u675f\u65f6\u9875\u9762").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-frame-4").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("playback-mark-swipe").assertDoesNotExist()
        compose.onNodeWithText("\u4e0a\u4e00\u6b65").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-frame-3").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("playback-mark-swipe").assertExists()
    }

    @Test fun imageSwipeNavigatesAndPausesWithoutOpeningFullscreen() {
        val vm = vm()
        compose.setContent { TaskPlaybackScreen(vm, null, {}) }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-frame-1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("playback-viewport").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-frame-2").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("playback-fullscreen").assertDoesNotExist()
        compose.onNodeWithTag("playback-viewport").performTouchInput { swipeDown() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("playback-frame-1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("\u64ad\u653e\u56de\u653e").performClick()
        compose.onNodeWithTag("playback-viewport").performTouchInput { swipeUp() }
        compose.onNodeWithText("\u64ad\u653e\u56de\u653e").assertExists()
        compose.onNodeWithTag("playback-viewport").performClick()
        compose.onNodeWithTag("playback-fullscreen").assertExists()
        compose.onNodeWithTag("playback-fullscreen").performTouchInput { swipeLeft() }
        compose.onNodeWithText("\u5173\u95ed").performClick()
        compose.onNodeWithTag("playback-fullscreen").assertDoesNotExist()
    }

}
