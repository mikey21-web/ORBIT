package com.orbit.assistant.ui.viewer

import com.orbit.assistant.ChineseUi
import com.orbit.assistant.R
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class FileViewerScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun file(name: String, content: String): Uri =
        Uri.fromFile(File(context.cacheDir, name).apply { writeText(content) })

    private fun show(uri: Uri, name: String) {
        val kind = FileViewer.kindOf(context, uri, name)
        compose.setContent { OrbitTheme { FileViewerScreen(uri, name, kind, onBack = {}) } }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("viewer.loading").fetchSemanticsNodes().isEmpty() }
    }

    private fun openFind(query: String) {
        compose.onNodeWithContentDescription(context.getString(R.string.viewer_find)).performClick()
        compose.onNodeWithTag("viewer-find-input").performTextInput(query)
    }

    private fun waitForCount(count: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("viewer-find-count").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(count).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun markdownFileIsRendered() {
        show(file("notes.md", "# \u5468\u62a5\n\n\u672c\u5468\u5b8c\u6210\u4e86 **\u4e09\u4ef6\u4e8b**\u3002\n\n- \u7b2c\u4e00\u9879\n- \u7b2c\u4e8c\u9879\n"), "notes.md")
        compose.onNodeWithTag("viewer.markdown").assertIsDisplayed()
        compose.onNodeWithText("\u5468\u62a5").assertIsDisplayed()
        compose.onNodeWithText("\u7b2c\u4e00\u9879").assertIsDisplayed()
        compose.onNodeWithText("notes.md").assertIsDisplayed()
    }

    @Test fun textFileIsShownAsIs() {
        show(file("run.log", "line one\nline two: ok\n"), "run.log")
        compose.onNodeWithTag("viewer.text").assertIsDisplayed()
        compose.onNodeWithText("line two: ok", substring = true).assertIsDisplayed()
    }

    @Test fun unsupportedFileFallsBackToOtherApps() {
        val uri = file("archive.zip", "PK")
        assertNull(FileViewer.kindOf(context, uri, "archive.zip"))
        show(uri, "archive.zip")
        compose.onNodeWithTag("viewer.unsupported").assertIsDisplayed()
        compose.onNodeWithText("\u7528\u5176\u4ed6\u5e94\u7528\u6253\u5f00").assertIsDisplayed()
    }

    @Test fun textCanBeSearched() {
        show(file("run.log", "line one: ok\nline two: ok\n"), "run.log")
        openFind("ok")
        waitForCount("1/2")
        compose.onNodeWithTag("viewer-find-next").performClick()
        waitForCount("2/2")
        compose.onNodeWithTag("viewer-find-next").performClick()
        waitForCount("1/2")
    }

    @Test fun markdownCanBeSearched() {
        show(file("readme.md", "# \u8bf4\u660e\n\n\u6b63\u6587\u91cc\u7684\u5173\u952e\u8bcd\n\n- \u5173\u952e\u8bcd\u4e8c\n"), "readme.md")
        openFind("\u5173\u952e\u8bcd")
        waitForCount("1/2")
    }

    @Test fun searchSaysWhenNothingMatches() {
        show(file("run.log", "line one\n"), "run.log")
        openFind("\u627e\u4e0d\u5230\u7684\u8bcd")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(context.getString(R.string.viewer_find_no_matches)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun copyCopiesTheWholeText() {
        val text = "line one\nline two\n"
        show(file("notes.txt", text), "notes.txt")
        compose.onNodeWithContentDescription(context.getString(R.string.viewer_copy)).performClick()
        // \u6d4b\u8bd5\u7a97\u53e3\u62ff\u5230\u7126\u70b9\u524d,\u7cfb\u7edf\u4e0d\u8ba9\u8bfb\u526a\u8d34\u677f
        compose.waitUntil(5_000) { compose.activity.hasWindowFocus() }
        compose.runOnIdle {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            assertEquals(text, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
    }
}
