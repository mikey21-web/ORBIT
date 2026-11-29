package com.orbit.assistant.chat.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.task.QueuedFollowUp
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatFollowUpTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // \u804a\u5929\u8d70\u524d\u53f0\u540e,\u8865\u5145\u7684\u8bdd\u4ea4\u7ed9\u524d\u53f0\u8f6c\u8fbe,\u6392\u7740\u7684\u6d88\u606f\u4e0d\u518d\u5e26\u300c\u5f15\u5bfc\u300d\u7bad\u5934
    @Test fun trayShowsMessagesWithoutAGuideArrow() {
        compose.setContent {
            OrbitTheme {
                FollowUpTray(
                    listOf(QueuedFollowUp("a", "c", "\u4e0b\u4e00\u4ef6"), QueuedFollowUp("b", "c", "\u518d\u4e0b\u4e00\u4ef6")),
                    active = true, onEdit = {}, onCancel = {}, onStartNow = {},
                )
            }
        }
        compose.onNodeWithText("\u4e0b\u4e00\u4ef6").assertIsDisplayed()
        compose.onNodeWithText("\u518d\u4e0b\u4e00\u4ef6").assertIsDisplayed()
        compose.onNodeWithTag("follow-up-tray").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("follow-up-steer").fetchSemanticsNodes().size)
    }

    @Test fun longPressingAMessageOpensItsActions() {
        val actions = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                FollowUpTray(
                    listOf(QueuedFollowUp("a", "c", "\u4e0b\u4e00\u4ef6")), active = true,
                    onEdit = {}, onCancel = {}, onStartNow = {}, onActions = { actions += "actions:${it.id}" },
                )
            }
        }
        compose.onNodeWithTag("follow-up-bubble").performTouchInput { longClick() }
        compose.runOnIdle { assertEquals(listOf("actions:a"), actions) }
    }

    @Test fun idleTrayStartsTheFirstQueuedTask() {
        val actions = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                FollowUpTray(
                    listOf(QueuedFollowUp("a", "c", "\u4e0b\u4e00\u4ef6"), QueuedFollowUp("b", "c", "\u518d\u4e0b\u4e00\u4ef6")),
                    active = false, onEdit = {}, onCancel = {}, onStartNow = { actions += "start" },
                )
            }
        }
        compose.onNodeWithText("\u6392\u961f\u4e2d · 2 \u4ef6", substring = true).assertIsDisplayed()
        compose.onNodeWithText("\u73b0\u5728\u5f00\u59cb").performClick()
        compose.runOnIdle { assertEquals(listOf("start"), actions) }
    }
}
