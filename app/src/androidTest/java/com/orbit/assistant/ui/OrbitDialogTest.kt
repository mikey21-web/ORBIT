package com.orbit.assistant.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.ui.components.OrbitNoticeDialog
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrbitDialogTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    @Test
    fun noticeRendersMarkdownAndKeepsDismissAction() {
        var dismissed by mutableStateOf(false)
        compose.setContent {
            OrbitTheme {
                if (!dismissed) OrbitNoticeDialog("\u5df2\u5b8c\u6210 **\u6574\u7406**\n\n- \u7b2c\u4e00\u9879\n- \u7b2c\u4e8c\u9879", onDismiss = { dismissed = true })
            }
        }
        compose.onNodeWithText("\u5df2\u5b8c\u6210 \u6574\u7406").assertIsDisplayed()
        compose.onNodeWithText("\u7b2c\u4e00\u9879").assertIsDisplayed()
        compose.onNodeWithText("\u7b2c\u4e8c\u9879").assertIsDisplayed()
        compose.onNodeWithText("\u5df2\u5b8c\u6210 **\u6574\u7406**").assertDoesNotExist()
        compose.onNodeWithText("\u77e5\u9053\u4e86").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
        compose.onNodeWithText("\u5df2\u5b8c\u6210 \u6574\u7406").assertDoesNotExist()
    }
}
