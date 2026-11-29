package com.orbit.assistant.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.SystemStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** \u8bbe\u7f6e\u9996\u9875\u7684\u641c\u7d22:\u6309\u754c\u9762\u8bed\u8a00(\u8fd9\u91cc\u662f\u7b80\u4f53\u4e2d\u6587)\u7684\u6807\u9898\u627e,\u70b9\u7ed3\u679c\u53bb\u5bf9\u5e94\u7684\u9875,\u80fd\u529b\u4e0d\u5728\u7684\u5165\u53e3\u4e0d\u51fa\u73b0\u3002 */
@RunWith(AndroidJUnit4::class)
class SettingsSearchScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val ready = SystemStatus(34, BuiltinShellStatus.Running, AccessibilityState.On, notificationsAllowed = true)
    private val opened = mutableListOf<SettingsDestination>()
    private var query by mutableStateOf("")

    private fun home(available: Set<SettingsRequirement> = emptySet()) {
        compose.setContent {
            SettingsContent(
                status = ready, androidRelease = "14", mainModel = "DeepSeek", onBack = {}, onProblem = {}, onOpenModels = {},
                searchQuery = query, onSearchQuery = { query = it },
                searchAvailable = available, onOpenSearchResult = { opened += it },
            )
        }
    }

    @Test
    fun typingShowsLocalizedMatchesWithWhereTheyAre() {
        home(setOf(SettingsRequirement.Sandbox))
        compose.onNodeWithTag("settings-search-input").performTextInput("\u8fd0\u884c\u73af\u5883")
        compose.onNodeWithTag("settings-search-sandbox").assertIsDisplayed()
        // \u641c\u7d22\u65f6\u9996\u9875\u7684\u72b6\u6001\u5361\u548c\u5404\u7ec4\u6536\u8d77\u6765
        compose.onNodeWithTag("settings-status").assertDoesNotExist()
        compose.onNodeWithTag("settings-search-sandbox").performClick()
        assertEquals(listOf<SettingsDestination>(SettingsDestination.Page(SettingsPage.Sandbox)), opened)
    }

    @Test
    fun entriesOutsideSettingsGoToTheirOwnPages() {
        home()
        compose.onNodeWithTag("settings-search-input").performTextInput("\u5b9a\u65f6")
        compose.onNodeWithTag("settings-search-plans").performClick()
        assertEquals(listOf<SettingsDestination>(SettingsDestination.Plans), opened)
    }

    @Test
    fun hiddenCapabilitiesStayHidden() {
        home()
        compose.onNodeWithTag("settings-search-input").performTextInput("\u5f00\u53d1\u8005")
        compose.onNodeWithTag("settings-search-developer").assertDoesNotExist()
        compose.onNodeWithTag("settings-search-empty").assertIsDisplayed()
    }

    @Test
    fun englishKeysDoNotMatchInAChineseUi() {
        home()
        compose.onNodeWithTag("settings-search-input").performTextInput("Scheduled")
        compose.onNodeWithTag("settings-search-empty").assertIsDisplayed()
        compose.onNodeWithText("\u6ca1\u6709\u5339\u914d\u7684\u8bbe\u7f6e\u9879").assertIsDisplayed()
    }

    @Test
    fun clearAndBackReturnToTheHomePage() {
        home()
        compose.onNodeWithTag("settings-search-input").performTextInput("\u901a\u77e5")
        compose.onNodeWithTag("settings-search-notifications").assertIsDisplayed()
        compose.onNodeWithTag("settings-search-clear").performClick()
        compose.onNodeWithTag("settings-status").assertIsDisplayed()
        assertEquals("", query)

        compose.onNodeWithTag("settings-search-input").performTextInput("\u901a\u77e5")
        compose.waitForIdle()
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        compose.onNodeWithTag("settings-status").assertIsDisplayed()
        assertEquals("", query)
    }
}
