package com.orbit.assistant.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.chat.ui.ScreenRow
import com.orbit.assistant.chat.ui.ScreensContent
import com.orbit.assistant.chat.ui.ScreensCopy

/** \u300c\u540e\u53f0\u5c4f\u300d\u90a3\u4e00\u9875:\u7a7a\u6001\u3001\u4e00\u5757\u5c4f\u4e00\u884c\u3001\u70b9\u5f00\u5c0f\u753b\u9762(\u53ea\u7528\u5047\u6570\u636e,\u4e0d\u5efa\u771f\u5c4f)\u3002 */
@RunWith(AndroidJUnit4::class)
class ScreensScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(rows: List<ScreenRow>) = compose.setContent {
        OrbitTheme {
            ScreensContent(rows, onBack = { calls += "back" }, onOpenConversation = { calls += "open $it" })
        }
    }

    private fun row(displayId: Int, key: String = "k$displayId") =
        ScreenRow(key, "conv-$key", "\u6253\u5f00\u8bbe\u7f6e\u770b\u4e00\u4e0b\u7535\u6c60", displayId, TaskState.Running(1, "\u70b9\u4e86\u4e00\u4e0b"), foreground = "\u8bbe\u7f6e")

    @Test fun emptyPageSaysNoTaskIsRunning() {
        show(emptyList())
        compose.onNodeWithText(ScreensCopy.EMPTY).assertIsDisplayed()
    }

    /** \u4e00\u4e2a\u4efb\u52a1\u4e00\u5f20\u5361:\u5728\u505a\u4ec0\u4e48\u3001\u5728\u7528\u54ea\u4e2a App\u3001\u72b6\u6001\u90fd\u5728;\u70b9\u90a3\u4e00\u884c\u56de\u5230\u5b83\u6240\u5c5e\u7684\u5bf9\u8bdd\u3002 */
    @Test fun oneCardPerTaskOpensItsConversation() {
        show(listOf(row(12), row(-1, "queued")))
        compose.onNodeWithText("\u6b63\u5728\u7528\u8bbe\u7f6e").assertIsDisplayed()
        compose.onNodeWithText("\u8fd8\u6ca1\u6253\u5f00 App").assertIsDisplayed()
        compose.onAllNodesWithText("\u6253\u5f00\u8bbe\u7f6e\u770b\u4e00\u4e0b\u7535\u6c60").assertCountEquals(2)
        compose.onAllNodesWithText("\u6b63\u5728\u6267\u884c").assertCountEquals(2)
        compose.onNodeWithText("\u6b63\u5728\u7528\u8bbe\u7f6e").performClick()
        assertEquals(listOf("open conv-k12"), calls)
    }

    /** \u8fd8\u6ca1\u5efa\u5c4f\u7684\u90a3\u5757\u6ca1\u6709\u300c\u770b\u753b\u9762\u300d:\u6ca1\u6709\u753b\u9762\u53ef\u770b,\u4e0d\u7ed9\u4e00\u4e2a\u70b9\u4e86\u6ca1\u53cd\u5e94\u7684\u5165\u53e3\u3002 */
    @Test fun aScreenThatIsNotBuiltYetHasNoPreview() {
        show(listOf(row(12), row(-1, "queued")))
        compose.onNodeWithTag("screens-preview-queued").assertDoesNotExist()
        compose.onNodeWithTag("screens-preview-k12").performScrollTo().assertIsDisplayed()
    }

    /** \u70b9\u4e00\u4e0b\u5c55\u5f00\u3001\u518d\u70b9\u6536\u8d77:\u6309\u94ae\u4e0a\u7684\u8bf4\u6cd5\u8ddf\u7740\u6362\u3002 */
    @Test fun previewToggles() {
        show(listOf(row(12)))
        compose.onNodeWithTag("screens-preview-k12").performScrollTo().performClick()
        compose.onNodeWithText(ScreensCopy.HIDE_PREVIEW).assertExists()
        compose.onNodeWithTag("screens-preview-k12").performClick()
        compose.onNodeWithText(ScreensCopy.PREVIEW).assertExists()
        assertEquals(emptyList<String>(), calls)
    }
}
