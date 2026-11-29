package com.orbit.assistant.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.agent.GoalChecklist
import com.orbit.assistant.core.agent.RunProgress
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.Exchange
import com.orbit.assistant.chat.ui.ExchangeStatus
import com.orbit.assistant.chat.ui.WorkBlock

@RunWith(AndroidJUnit4::class)
class TaskGoalProgressTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun cardKeepsActionAndExpandsTheLastConfirmedGoals() {
        val items = listOf("\u786e\u8ba4\u5730\u5740", "\u6838\u5b9e\u5e97\u540d", "\u7ed9\u51fa\u63a8\u8350")
        fun running(ids: Set<Int>, stale: Boolean, action: String): Exchange {
            val progress = RunProgress.Task("", ids.size, items.size, null, GoalChecklist(items, ids, stale))
            return ChatViewModel.reduce(Exchange("\u627e\u5496\u5561\u9986", emptyList(), ExchangeStatus.Working, true, "coffee"),
                TaskState.Running(4, action, "phone_observe", progress, narration = action))
        }
        val ex = mutableStateOf(running(setOf(1), false, "\u6253\u5f00\u5e97\u94fa\u9875"))
        compose.setContent { OrbitTheme { WorkBlock(ex.value, emptyList(), true, false) {} } }
        compose.onNodeWithText("\u6253\u5f00\u5e97\u94fa\u9875").assertIsDisplayed()
        compose.onNodeWithText("\u5df2\u786e\u8ba4\u76ee\u6807 1/3").performClick()
        compose.onNodeWithText("✓  \u786e\u8ba4\u5730\u5740").assertIsDisplayed()
        compose.onNodeWithText("○  \u6838\u5b9e\u5e97\u540d").assertIsDisplayed()
        compose.runOnIdle { ex.value = running(setOf(1, 2), true, "\u6574\u7406\u4e94\u7bc7\u7b14\u8bb0") }
        compose.onNodeWithText("\u6574\u7406\u4e94\u7bc7\u7b14\u8bb0").assertIsDisplayed()
        compose.onNodeWithText("\u4e0a\u6b21\u786e\u8ba4 2/3").assertIsDisplayed()
        compose.onNodeWithText("✓  \u6838\u5b9e\u5e97\u540d").assertIsDisplayed()
        compose.onNodeWithText("○  \u7ed9\u51fa\u63a8\u8350").assertIsDisplayed()
        compose.onNodeWithText("\u4e0a\u6b21\u786e\u8ba4 2/3").performClick()
        compose.onNodeWithText("○  \u7ed9\u51fa\u63a8\u8350").assertDoesNotExist()
    }
}
