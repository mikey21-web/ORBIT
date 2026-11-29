package com.orbit.assistant.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.browser.PageAskMode
import com.orbit.assistant.browser.UserBrowser
import com.orbit.assistant.capsule.CapsuleModel
import com.orbit.assistant.capsule.CapsuleRun
import com.orbit.assistant.capsule.ChatThread
import com.orbit.assistant.capsule.ThreadItem
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.task.TaskGate
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.browser.ui.PageAskBar
import com.orbit.assistant.browser.ui.PageAskCopy
import com.orbit.assistant.browser.ui.PageAskOverlay
import com.orbit.assistant.browser.ui.PageChat
import com.orbit.assistant.chat.ui.ConversationRowContent
import com.orbit.assistant.chat.ui.DrawerConversation

/**
 * \u6d4f\u89c8\u5668\u9875\u4e0a\u300c\u95ee Orbit\u300d\u90a3\u4e00\u5757\u7684\u51e0\u79cd\u6837\u5b50:\u5e73\u65f6\u7684\u8f93\u5165\u6761 → \u5e72\u6d3b\u4e2d\u7684\u534a\u5c4f\u9762\u677f(\u5149\u8fb9\u3001\u6b65\u9aa4\u3001\u505c\u6b62)→ \u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b\u540e\u6536\u6210\u5c0f\u5361\u7247\u3001
 * \u9876\u4e0a\u4e00\u6761\u300c\u7ee7\u7eed\u300d;Orbit \u95ee\u4f60\u65f6\u9762\u677f\u81ea\u5df1\u6253\u5f00\u3002\u4e0d\u8dd1\u4efb\u52a1,\u76f4\u63a5\u7ed9\u72b6\u6001\u3002
 */
@RunWith(AndroidJUnit4::class)
class PageAskTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var chat: PageChat
    private val model = CapsuleModel()

    private fun card(state: TaskState) = model.cardRunOf(CapsuleRun("run-1", "conv-1", state, goal = "\u6311\u4e00\u4e2a\u8bc4\u4ef7\u6700\u597d\u7684", onScreen = true))
    private val thread = ChatThread(listOf(ThreadItem.User("u0", "\u6311\u4e00\u4e2a\u8bc4\u4ef7\u6700\u597d\u7684"), ThreadItem.Answer("a0", "\u597d\u7684\uff0c\u6211\u5148\u770b\u4e00\u4e0b\u8fd9\u4e00\u9875\u3002")))

    private fun start() {
        compose.setContent {
            OrbitTheme {
                val scope = rememberCoroutineScope()
                chat = remember { PageChat(ctx, UserBrowser.of(ctx), scope) }
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { PageAskOverlay(chat, site = "shop.example.com", pageTitle = "\u964d\u566a\u8033\u673a\u641c\u7d22\u7ed3\u679c") }
                    if (chat.mode == PageAskMode.Bar) PageAskBar(chat)
                }
            }
        }
    }

    @Test
    fun barThenPanelThenPausedCard() {
        start()
        compose.onNodeWithTag("page-ask-bar").assertIsDisplayed()
        compose.onNodeWithText(PageAskCopy.HINT).assertIsDisplayed()

        // \u7528\u6237\u95ee\u4e86:\u9762\u677f\u6253\u5f00,Orbit \u5728\u5e72\u6d3b,\u56db\u5468\u4eae\u5149\u8fb9,\u8f93\u5165\u6846\u53f3\u8fb9\u662f\u505c\u6b62\u952e
        compose.runOnIdle {
            chat.show("conv-1", card(TaskState.Running(2, "", reason = "\u6b63\u5728\u70b9\u300c\u52a0\u5165\u8d2d\u7269\u8f66\u300d")), thread)
            chat.open = true
        }
        compose.onNodeWithTag("page-panel").assertIsDisplayed()
        compose.onNodeWithTag("page-glow").assertExists()
        compose.onNodeWithText(PageAskCopy.FROM_PAGE, substring = true).assertIsDisplayed()
        compose.onNodeWithTag("page-panel-open-chat").assertIsDisplayed()
        compose.onNodeWithText("\u597d\u7684\uff0c\u6211\u5148\u770b\u4e00\u4e0b\u8fd9\u4e00\u9875\u3002").assertIsDisplayed()
        compose.onNodeWithTag("capsule-stop").assertIsDisplayed()

        // \u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b:\u6536\u6210\u5c0f\u5361\u7247,\u9876\u4e0a\u4e00\u6761\u300c\u7ee7\u7eed\u300d,\u4e0d\u518d\u4eae\u5149\u8fb9
        compose.runOnIdle { chat.show("conv-1", card(TaskState.Held(TaskGate.paused(TaskGate.USER_ON_PAGE))), thread) }
        compose.onNodeWithTag("page-card").assertIsDisplayed()
        compose.onNodeWithTag("page-paused-banner").assertIsDisplayed()
        compose.onNodeWithTag("page-card-resume").assertIsDisplayed()
        compose.onNodeWithTag("page-glow").assertDoesNotExist()
        compose.onNodeWithTag("page-panel").assertDoesNotExist()
        compose.runOnIdle { assertEquals(PageAskMode.Card, chat.mode) }

        // \u70b9\u5361\u7247\u5c55\u5f00\u56de\u9762\u677f
        compose.onNodeWithTag("page-card").performClick()
        compose.onNodeWithTag("page-panel").assertIsDisplayed()
        compose.onNodeWithTag("page-panel-collapse").performClick()
        compose.onNodeWithTag("page-card").assertIsDisplayed()
    }

    @Test
    fun questionOpensThePanelAndEndedRunReturnsToTheBar() {
        start()
        compose.runOnIdle { chat.show("conv-1", card(TaskState.Running(1, "")), thread) }
        compose.onNodeWithTag("page-card").assertIsDisplayed()
        compose.runOnIdle { chat.show("conv-1", card(TaskState.WaitingInput("\u8981\u54ea\u4e2a\u989c\u8272\uff1f", listOf("\u5348\u591c\u9ed1", "\u4e91\u767d"))), thread) }
        compose.onNodeWithTag("page-panel").assertIsDisplayed()
        compose.onNodeWithText("\u5348\u591c\u9ed1").assertIsDisplayed()
        // \u7ed3\u675f\u4e86\u3001\u6536\u8d77\u6765:\u56de\u5230\u8f93\u5165\u6761
        compose.runOnIdle {
            chat.show("conv-1", card(TaskState.Succeeded("\u52a0\u597d\u4e86")), thread)
            chat.open = false
        }
        compose.onNodeWithTag("page-ask-bar").assertIsDisplayed()
    }

    /** \u4fa7\u680f\u91cc\u4ece\u4e00\u9875\u5f00\u59cb\u7684\u5bf9\u8bdd:\u6807\u9898\u540e\u9762\u300c\u7f51\u9875\u300d\u5c0f\u6807\u7b7e,\u4e0b\u9762\u4e00\u884c\u662f\u7f51\u7ad9;\u522b\u7684\u5bf9\u8bdd\u6ca1\u6709\u3002 */
    @Test
    fun drawerRowShowsTheWebTagAndSite() {
        compose.setContent {
            OrbitTheme {
                Column {
                    ConversationRowContent(DrawerConversation("a", "\u6311\u4e00\u4e2a\u964d\u566a\u8033\u673a", "", false, false, true, site = "shop.example.com"))
                    ConversationRowContent(DrawerConversation("b", "\u660e\u65e9\u7684\u95f9\u949f", "", false, false, true))
                }
            }
        }
        compose.onNodeWithTag("conversation-web").assertIsDisplayed()
        compose.onNodeWithText(PageAskCopy.WEB).assertIsDisplayed()
        compose.onNodeWithText("shop.example.com").assertIsDisplayed()
        compose.onNodeWithText("\u660e\u65e9\u7684\u95f9\u949f").assertIsDisplayed()
        compose.onAllNodesWithTag("conversation-web").assertCountEquals(1)
    }
}
