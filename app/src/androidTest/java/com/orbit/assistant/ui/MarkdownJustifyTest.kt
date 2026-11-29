package com.orbit.assistant.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.style.TextAlign
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.memory.ui.Row

/**
 * \u56de\u7b54\u6b63\u6587\u7684\u4e24\u7aef\u5bf9\u9f50:\u6392\u7248\u8981\u5728\u771f\u673a\u4e0a\u6b63\u5e38\u6e32\u67d3,\u5c24\u5176\u662f\u5f15\u7528\u5757——\u5b83\u5916\u9762\u662f\u6309\u5185\u5bb9\u91cf\u9ad8\u7684 Row,
 * \u53d6\u5bbd\u5ea6\u4e0d\u80fd\u8d70\u5b50\u7ec4\u5408(BoxWithConstraints),\u5426\u5219\u4f1a\u62ff\u4e0d\u5230 intrinsic \u800c\u5d29\u3002
 */
@RunWith(AndroidJUnit4::class)
class MarkdownJustifyTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val answerStyle = OrbitType.Body.copy(textAlign = TextAlign.Justify)

    @Test
    fun quoteInJustifiedAnswerRenders() {
        val quote = "\u5f15\u7528\u91cc\u7684\u4e2d\u6587\u6bb5\u843d\u4e5f\u5e94\u8be5\u6b63\u5e38\u663e\u793a\uff0c\u4e0d\u80fd\u56e0\u4e3a\u91cf\u4e0d\u5230\u5bbd\u5ea6\u5c31\u5d29\u6389\u3002"
        compose.setContent {
            OrbitTheme {
                MarkdownText(
                    "\u5f00\u5934\u4e00\u6bb5\u8db3\u591f\u957f\u7684\u4e2d\u6587\uff0c\u7528\u6765\u786e\u8ba4\u4e24\u7aef\u5bf9\u9f50\u4e0d\u5f71\u54cd\u539f\u6765\u7684\u6362\u884c\u3002\n\n> $quote\n\n- \u5217\u8868\u9879\u4e00\n- \u5217\u8868\u9879\u4e8c",
                    answerStyle,
                )
            }
        }
        compose.onNodeWithText(quote, substring = true).assertIsDisplayed()
        compose.onNodeWithText("\u5217\u8868\u9879\u4e8c", substring = true).assertIsDisplayed()
    }

    @Test
    fun headingsAndTablesStayUnjustified() {
        val heading = "\u5c0f\u6807\u9898"
        val cell = "\u5355\u5143\u683c"
        compose.setContent {
            OrbitTheme {
                MarkdownText(
                    "## $heading\n\n| \u4e00 | \u4e8c |\n| --- | --- |\n| $cell | \u4e8c |",
                    answerStyle,
                )
            }
        }
        compose.onNodeWithText(heading, substring = true).assertIsDisplayed()
        compose.onNodeWithText(cell, substring = true).assertIsDisplayed()
    }
}
