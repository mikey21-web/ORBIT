package com.orbit.assistant.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.R
import com.orbit.assistant.teach.TeachNotice
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.teach.ui.Summarizing
import com.orbit.assistant.teach.ui.TeachDonePage
import com.orbit.assistant.teach.ui.TeachIntroPage
import com.orbit.assistant.teach.ui.TeachSummaryPage
import com.orbit.assistant.teach.ui.TeachSummaryView

@RunWith(AndroidJUnit4::class)
class TeachScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun str(id: Int, vararg args: Any): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun view(
        folded: List<String> = listOf("\u5207\u5230\u300c\u684c\u9762\u300d", "\u70b9\u4e86\u300c\u5c0f\u7ea2\u4e66\u300d"),
        basic: Boolean = false,
    ) = TeachSummaryView(
        display = "\u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee\u5e76\u6536\u85cf",
        description = "\u5f53\u4f60\u8bf4\u300c\u5e2e\u6211\u627e\u88c5\u4fee\u6848\u4f8b\u5e76\u6536\u85cf\u7b2c\u4e00\u6761\u300d\u65f6\u7528",
        body = """
            ## \u5165\u53e3
            \u76f4\u63a5\u542f\u52a8\u5c0f\u7ea2\u4e66\u3002
            ## \u6b65\u9aa4
            1. \u542f\u52a8\u5c0f\u7ea2\u4e66
            ## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9
            \u6536\u85cf\u5728\u7b14\u8bb0\u53f3\u4e0b\u89d2\u3002
            ## \u600e\u6837\u7b97\u529e\u6210(\u6838\u5b9e\u8bc1\u636e)
            \u5e95\u90e8\u51fa\u73b0\u5df2\u6536\u85cf\u3002
            ## \u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237
            \u8fdb\u5165\u767b\u5f55\u9875\u65f6\u505c\u3002
        """.trimIndent(),
        folded = folded,
        basic = basic,
    )

    @Test fun summaryShowsTheSkillSectionsAndFoldedNote() {
        compose.setContent { OrbitTheme { TeachSummaryPage(view(), {}, {}, {}) } }
        compose.onNodeWithText("\u5165\u53e3").assertIsDisplayed()
        compose.onNodeWithText("\u600e\u6837\u7b97\u529e\u6210", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(str(R.string.teach_folded_n, 2)).assertIsDisplayed()
        compose.onNodeWithTag("teach-accept").assertHasClickAction()
    }

    @Test fun summaryWithoutFoldedStepsHidesTheNote() {
        compose.setContent { OrbitTheme { TeachSummaryPage(view(folded = emptyList()), {}, {}, {}) } }
        compose.onNodeWithTag("teach-folded").assertDoesNotExist()
    }

    @Test fun summaryWithoutModelExplainsTheLocalSummary() {
        compose.setContent { OrbitTheme { TeachSummaryPage(view(basic = true), {}, {}, {}) } }
        compose.onNodeWithText(str(R.string.teach_basic_note)).assertIsDisplayed()
    }

    @Test fun acceptButtonCallsBack() {
        var accepted = 0
        compose.setContent { OrbitTheme { TeachSummaryPage(view(), { accepted++ }, {}, {}) } }
        compose.onNodeWithTag("teach-accept").performClick()
        assertEquals(1, accepted)
    }

    @Test fun introStartCallsBack() {
        val started = mutableListOf<String>()
        compose.setContent { OrbitTheme { TeachIntroPage("", { started += it }) } }
        // \u6ca1\u5199\u76ee\u6807:\u4e0d\u5f00\u59cb,\u6846\u4e0b\u9762\u76f4\u63a5\u8bf4
        compose.onNodeWithTag("teach-start").performClick()
        assertEquals(0, started.size)
        compose.onNodeWithText("\u5148\u5199\u4e00\u53e5\u76ee\u6807\u3002").assertExists()
        // \u5199\u4e86\u76ee\u6807\u518d\u5f00\u59cb
        compose.onNodeWithTag("teach-goal").performTextInput("\u6bcf\u5929\u65e9\u4e0a\u6253\u5361")
        compose.onNodeWithTag("teach-start").performClick()
        assertEquals(listOf("\u6bcf\u5929\u65e9\u4e0a\u6253\u5361"), started)
    }

    @Test fun donePageOffersChatAndTeachAgain() {
        compose.setContent {
            OrbitTheme { TeachDonePage("\u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee\u5e76\u6536\u85cf", "\u5e2e\u4f60\u5728\u5c0f\u7ea2\u4e66\u627e\u6848\u4f8b\u5e76\u6536\u85cf\u7b2c\u4e00\u6761", {}, {}) }
        }
        compose.onNodeWithTag("teach-done").assertIsDisplayed()
        compose.onNodeWithTag("teach-back-chat").assertHasClickAction()
        compose.onNodeWithTag("teach-again").assertHasClickAction()
    }

    /** \u6ca1\u770b\u5230\u64cd\u4f5c\u7684\u603b\u7ed3\u9875:\u8bf4\u6e05\u662f\u54ea\u4e00\u79cd\u5931\u8d25,\u5e76\u7559\u51fa\u300c\u518d\u6574\u7406\u4e00\u6b21\u300d\u548c\u300c\u653e\u5f03\u300d\u4e24\u6761\u8def\u3002 */
    @Test fun failedSummaryExplainsItselfAndOffersRetryAndDiscard() {
        var retried = 0
        var discarded = 0
        compose.setContent {
            OrbitTheme {
                Summarizing(failed = true, notice = TeachNotice.NoSteps, onRetry = { retried++ }, onDiscard = { discarded++ })
            }
        }
        compose.onNodeWithText(str(R.string.teach_no_steps_again)).assertIsDisplayed()
        compose.onNodeWithTag("teach-retry").assertHasClickAction().performClick()
        compose.onNodeWithTag("teach-discard").assertHasClickAction().performClick()
        assertEquals(1, retried)
        assertEquals(1, discarded)
    }
}
