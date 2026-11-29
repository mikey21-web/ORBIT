package com.orbit.assistant.settings.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.remote.RelayState
import com.orbit.assistant.settings.RelayConfig
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RelaySectionTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()
    private val config = mutableStateOf(RelayConfig())
    private val state = mutableStateOf(RelayState.Off)
    private val changes = mutableListOf<Boolean>()
    private val deviceChanges = mutableListOf<Boolean>()
    private var paired: Pair<String, String>? = null
    private var unpaired = 0
    private var copied = 0

    private fun page() {
        compose.setContent { OrbitTheme {
            PageScaffold("\u8fdc\u7a0b", {}) {
                RelayControls(config.value, state.value, false, false,
                    { url, code -> paired = url to code }, changes::add, { unpaired++ }, { copied++ }, { copied++ },
                    onDeviceAccess = deviceChanges::add)
            }
        } }
    }

    @Test fun pairingRequiresHttpsAndClearsCodeWithoutEnablingAccess() {
        page()
        compose.onNodeWithTag("relay-pair").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("relay-code").performTextInput("example-pairing-code")
        compose.onNodeWithTag("relay-pair").assertIsNotEnabled()
        compose.onNodeWithTag("relay-gateway").performTextInput("https://relay.example")
        compose.onNodeWithTag("relay-pair").performScrollTo().performClick()
        assertEquals("https://relay.example" to "example-pairing-code", paired)
        assertTrue(changes.isEmpty())
        compose.onNodeWithTag("relay-code").assertTextEquals("")
    }

    @Test fun pairedSettingsKeepTokensHiddenAndRequireExplicitEnableAndUnpair() {
        config.value = RelayConfig(gateway = "https://relay.example/")
        page()
        compose.onNodeWithText("\u5df2\u914d\u5bf9\uff0c\u8fdc\u7a0b\u8bbf\u95ee\u672a\u5f00\u542f").assertIsDisplayed()
        compose.onNodeWithTag("relay-code").assertDoesNotExist()
        compose.onNodeWithTag("relay-enabled").performClick()
        assertEquals(listOf(true), changes)
        compose.onNodeWithTag("relay-device-access").performScrollTo().assertIsOff().performClick()
        assertEquals(listOf(true), deviceChanges)
        compose.onNodeWithText("\u590d\u5236 MCP \u5730\u5740").performScrollTo().performClick()
        assertEquals(1, copied)
        compose.onNodeWithText("\u89e3\u9664\u7f51\u5173\u914d\u5bf9").performScrollTo().performClick()
        assertEquals(0, unpaired)
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        assertEquals(0, unpaired)
    }

    @Test fun onlineAndRevokedStateAreShownAsObserved() {
        config.value = RelayConfig(true, "https://relay.example/")
        state.value = RelayState.Online
        page()
        compose.onNodeWithText("\u7f51\u5173\u5df2\u8fde\u63a5\uff0c\u7b49\u5f85 CLI / MCP \u8bf7\u6c42").assertIsDisplayed()
        compose.runOnIdle { state.value = RelayState.Unauthorized }
        compose.onNodeWithText("\u914d\u5bf9\u5df2\u5931\u6548\u6216\u88ab\u64a4\u9500\uff0c\u8bf7\u91cd\u65b0\u914d\u5bf9\u7f51\u5173").assertIsDisplayed()
        compose.runOnIdle { state.value = RelayState.Incompatible }
        compose.onNodeWithText("\u8bf7\u5c06 Orbit \u4e0e\u7f51\u5173\u66f4\u65b0\u5230\u5339\u914d\u7684\u7248\u672c").assertIsDisplayed()
    }
}
