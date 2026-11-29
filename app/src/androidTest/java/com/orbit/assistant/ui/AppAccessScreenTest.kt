package com.orbit.assistant.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.settings.ui.AppAccessScreen

@RunWith(AndroidJUnit4::class)
class AppAccessScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    @Test fun appAccessLoadsWithoutModelAndRecommendedCanBeCancelled() {
        compose.setContent { com.orbit.assistant.ui.theme.OrbitTheme { AppAccessScreen(onBack = {}, classifyApps = false) } }
        compose.onNodeWithText("\u5e94\u7528\u8bbf\u95ee").assertIsDisplayed()
        compose.onNodeWithText("\u63a8\u8350\u7981\u7528", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("\u63a8\u8350\u7981\u7528\u91d1\u878d\u4ea4\u6613\u5e94\u7528").assertIsDisplayed()
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        compose.onNodeWithText("\u5168\u90e8\u5141\u8bb8").performScrollTo().assertIsDisplayed()
    }
}
