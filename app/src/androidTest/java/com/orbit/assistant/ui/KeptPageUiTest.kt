package com.orbit.assistant.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.capsule.CapsuleCard
import com.orbit.assistant.capsule.CapsuleContent
import com.orbit.assistant.capsule.CapsuleKind
import com.orbit.assistant.capsule.CapsuleView
import com.orbit.assistant.capsule.CardActions
import com.orbit.assistant.capsule.CardView
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.chat.ui.KeptLine
import com.orbit.assistant.chat.ui.draft

/** \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875\u5728\u754c\u9762\u4e0a:\u5bf9\u8bdd\u91cc\u90a3\u4e00\u884c\u3001\u80f6\u56ca\u3001\u5c55\u5f00\u7684\u5361\u7247(\u5b9e\u65f6\u753b\u9762\u3001\u5269\u4f59\u65f6\u95f4\u3001\u6765\u6e90\u5bf9\u8bdd\u3001\u4e24\u4e2a\u6309\u94ae)\u3002 */
@RunWith(AndroidJUnit4::class)
class KeptPageUiTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val page = KeptPage(1, "c1", "r1", "\u628a\u8fd9\u95e8\u8bfe\u70b9\u5f00,\u4ece\u7b2c 3 \u8282\u5f00\u59cb\u64ad,\u6302\u7740\u522b\u5173", "course.example.com", null, "\u7b2c 3 \u8282",
        System.currentTimeMillis(), System.currentTimeMillis() + 2 * 3_600_000L - 30_000)
    private val calls = mutableListOf<String>()
    private val actions = object : CardActions {
        override fun collapse() { calls += "collapse" }
        override fun stop(runKey: String) {}
        override fun takeOver(runKey: String) {}
        override fun resume(runKey: String) {}
        override fun answer(runKey: String, text: String) {}
        override fun approve(runKey: String, requestKey: Int) {}
        override fun decline(runKey: String, requestKey: Int) {}
        override fun openOrbit(conversationId: String) { calls += "open $conversationId" }
        override fun zoom(on: Boolean) { calls += "zoom $on" }
        override fun openInput() {}
        override fun draft(text: String) {}
        override fun send() {}
        override fun freshChat(fresh: Boolean) {}
        override fun loadEarlier() {}
        override fun captureScreen() {}
        override fun dropScreen() {}
        override fun closeKeptPage() { calls += "closeKept" }
    }

    @Test fun chatRowShowsHostTimeAndCloses() {
        var closed = 0
        compose.setContent { OrbitTheme(dark = false, reduceMotion = true) { KeptLine(page) { closed++ } } }
        compose.onNodeWithText("\u8fd9\u4e00\u9875\u4fdd\u6301\u5728\u540e\u53f0\u8fd0\u884c").assertIsDisplayed()
        compose.onNodeWithText("course.example.com · 2 \u5c0f\u65f6\u540e\u81ea\u52a8\u5173").assertIsDisplayed()
        compose.onNodeWithTag("kept-close").performClick()
        assertEquals(1, closed)
    }

    @Test fun capsuleSaysBackgroundPageRunning() {
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                CapsuleContent(CapsuleView.Shown(CapsuleKind.KeptPage, "\u540e\u53f0\u7f51\u9875\u8fd0\u884c\u4e2d", conversationId = "c1", pill = true), onTap = {}, onStop = {}, onHandBack = {})
            }
        }
        compose.onNodeWithText("\u540e\u53f0\u7f51\u9875\u8fd0\u884c\u4e2d").assertIsDisplayed()
        compose.onNodeWithTag("capsule-live-dot", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun cardShowsLiveViewTimeSourceAndButtons() {
        val frame = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                CapsuleCard(CardView.Kept(page), frame, zoomed = false, actions = actions, elapsed = { null }, height = 520.dp)
            }
        }
        compose.onNodeWithText("\u540e\u53f0\u7f51\u9875").assertIsDisplayed()
        compose.onNodeWithText("\u8fd8\u5269 2 \u5c0f\u65f6").assertIsDisplayed()
        compose.onNodeWithTag("kept-live").assertIsDisplayed()
        compose.onNodeWithText("course.example.com").assertIsDisplayed()
        compose.onNodeWithText("\u6765\u81ea\u5bf9\u8bdd\u300c\u628a\u8fd9\u95e8\u8bfe\u70b9\u5f00", substring = true).assertIsDisplayed()
        compose.onNodeWithText("\u5b9e\u65f6\u753b\u9762", substring = true).assertIsDisplayed()
        compose.onNodeWithText("\u6253\u5f00\u5bf9\u8bdd").performClick()
        compose.onNodeWithTag("kept-close").performClick()
        assertEquals(listOf("open c1", "closeKept"), calls)
    }
}
