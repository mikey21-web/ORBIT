package com.orbit.assistant.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.remote.RemoteActivity
import com.orbit.assistant.core.remote.RelayState
import com.orbit.assistant.mcp.McpServerState
import com.orbit.assistant.ui.theme.OrbitTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.mcp.ui.ComputerAccessPage
import com.orbit.assistant.mcp.ui.ComputerAccessUi

@RunWith(AndroidJUnit4::class)
class ComputerAccessScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    private val example = ComputerAccessUi(
        McpServerState.Listening(8765), networkEnabled = true, usbEnabled = false, port = 8765,
        RemoteActivity(), listOf("192.168.1.23", "100.64.0.2"), "example-ui-test-value", "adb shell sh /example/connect-computer.sh",
    )
    private val state = mutableStateOf(example)
    private val networkChanges = mutableListOf<Boolean>()
    private val usbChanges = mutableListOf<Boolean>()
    private val portChanges = mutableListOf<Int>()
    private val copied = mutableListOf<String>()

    private fun page(initial: ComputerAccessUi = example) {
        state.value = initial
        compose.setContent {
            OrbitTheme {
                ComputerAccessPage(state.value, {}, usbChanges::add, networkChanges::add, portChanges::add, copied::add, {},
                    deviceSettings = { Text("Device settings slot") }, relayGuide = { mcp -> Text(if (mcp) "Remote MCP guide" else "Remote CLI guide") })
            }
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun networkGuide() {
        compose.onNodeWithTag("computer-mcp").performScrollTo().performClick()
        compose.onNodeWithTag("computer-network").performScrollTo().performClick()
    }

    @Test fun remoteGuideSelectionDoesNotEnableOtherTransports() {
        page(example.copy(networkEnabled = false, server = McpServerState.Off))
        compose.onNodeWithTag("computer-mcp").performScrollTo().performClick()
        compose.onNodeWithTag("computer-remote").performScrollTo().performClick()
        compose.onNodeWithText("Remote MCP guide").assertIsDisplayed()
        assertTrue(networkChanges.isEmpty()); assertTrue(usbChanges.isEmpty())
        compose.onNodeWithTag("computer-cli").performScrollTo().performClick()
        compose.onNodeWithText("Remote CLI guide").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("computer-remote").assertIsDisplayed()
    }

    @Test fun remoteOnlyStartupFailureIsShownUntilTheRelayStarts() {
        page(example.copy(networkEnabled = false, usbEnabled = false,
            server = McpServerState.Failed("test-start-denied"), relayEnabled = true, relayState = RelayState.Off))
        compose.onNodeWithText("\u6ca1\u80fd\u5f00\u542f:test-start-denied").assertIsDisplayed()
        compose.onNodeWithText("\u6b63\u5728\u8fde\u63a5\u8fdc\u7a0b\u7f51\u5173…").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(relayState = RelayState.Online) }
        compose.onNodeWithText("\u7b49\u5f85\u7535\u8111\u8fde\u63a5").assertIsDisplayed()
        compose.onNodeWithText("\u6ca1\u80fd\u5f00\u542f:test-start-denied").assertDoesNotExist()
    }

    @Test fun remoteConnectionWaitsForActualRequestAndShowsRevocation() {
        page(example.copy(networkEnabled = false, server = McpServerState.Off, relayEnabled = true, relayState = RelayState.Online))
        compose.onNodeWithText("\u7b49\u5f85\u7535\u8111\u8fde\u63a5").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(activity = RemoteActivity(1, 1_700_000_000_000)) }
        compose.onNodeWithText("\u5df2\u6536\u5230\u7535\u8111\u8bf7\u6c42").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(relayState = RelayState.Unauthorized) }
        compose.onNodeWithText("\u914d\u5bf9\u5df2\u5931\u6548\u6216\u88ab\u64a4\u9500\uff0c\u8bf7\u91cd\u65b0\u914d\u5bf9\u7f51\u5173").assertIsDisplayed()
    }

    @Test fun cliIsDefaultAndSelectionDoesNotChangeAccessPermissions() {
        page(example.copy(networkEnabled = false, server = McpServerState.Off))
        compose.onNodeWithText("1. \u51c6\u5907\u7535\u8111\u7aef\u5de5\u5177").assertIsDisplayed()
        compose.onNodeWithTag("mcp-enabled").assertDoesNotExist()
        compose.onNodeWithText("Device settings slot").assertDoesNotExist()
        tap("\u590d\u5236\u5b89\u88c5\u6307\u5f15")
        compose.onAllNodesWithText("\u590d\u5236\u547d\u4ee4")[0].performScrollTo().performClick()
        compose.onNodeWithText("orbit doctor").assertDoesNotExist()
        assertTrue(copied[0].contains("docs/cli.md"))
        assertEquals(listOf("orbit connect"), copied.drop(1))
        networkGuide()
        assertTrue(networkChanges.isEmpty())
        assertTrue(usbChanges.isEmpty())
        tap("\u5f00\u542f\u7f51\u7edc\u8bbf\u95ee")
        assertEquals(listOf(true), networkChanges)
    }

    @Test fun cliSharesNetworkSelectionAndCopiesOriginWithTokenFile() {
        page()
        compose.onNodeWithTag("computer-network").performClick()
        tap("http://100.64.0.2:8765")
        compose.onNodeWithTag("computer-copy-cli-network").performScrollTo().performClick()
        assertEquals("orbit connect --url http://100.64.0.2:8765 --token-file /path/to/token", copied.single())
        assertFalse(copied.single().contains(example.token!!))
        assertFalse(copied.single().contains("/mcp"))
        compose.onNodeWithText("orbit doctor").assertDoesNotExist()
        compose.onNodeWithTag("computer-mcp").performScrollTo().performClick()
        compose.onNodeWithText("http://100.64.0.2:8765/mcp").assertExists()
        compose.onNodeWithTag("computer-cli").performScrollTo().performClick()
        compose.onNodeWithText("http://100.64.0.2:8765").assertExists()
        assertTrue(networkChanges.isEmpty())
        assertTrue(usbChanges.isEmpty())
        compose.runOnIdle { state.value = example.copy(token = null) }
        compose.onNodeWithTag("computer-copy-cli-network").assertIsNotEnabled()
    }

    @Test fun advancedSettingsAreHiddenUntilOpenedAndKeepExplicitControls() {
        page()
        tap("\u9ad8\u7ea7\u8bbe\u7f6e")
        compose.onNodeWithText("Device settings slot").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("mcp-usb").performScrollTo().performClick()
        compose.onNodeWithTag("mcp-enabled").performScrollTo().performClick()
        assertEquals(listOf(true), usbChanges)
        assertEquals(listOf(false), networkChanges)
        tap("\u6536\u8d77\u9ad8\u7ea7\u8bbe\u7f6e")
        compose.onNodeWithTag("mcp-enabled").assertDoesNotExist()
        compose.onNodeWithText("Device settings slot").assertDoesNotExist()
    }

    @Test fun listeningWaitsForARequestAndOffOrFailureOverridesOldActivity() {
        page()
        compose.onNodeWithText("\u7b49\u5f85\u7535\u8111\u8fde\u63a5").assertIsDisplayed()
        compose.onNodeWithText("\u5df2\u6536\u5230\u7535\u8111\u8bf7\u6c42").assertDoesNotExist()
        compose.runOnIdle { state.value = example.copy(activity = RemoteActivity(1, 1_700_000_000_000)) }
        compose.onNodeWithText("\u5df2\u6536\u5230\u7535\u8111\u8bf7\u6c42").assertIsDisplayed()
        compose.onNodeWithText("\u4e0a\u6b21\u8bf7\u6c42", substring = true).assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(networkEnabled = false) }
        compose.onNodeWithText("\u7535\u8111\u8bbf\u95ee\u672a\u5f00\u542f").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(networkEnabled = true, server = McpServerState.Failed("port busy")) }
        compose.onNodeWithText("port busy", substring = true).assertIsDisplayed()
        compose.onNodeWithText("\u5df2\u6536\u5230\u7535\u8111\u8bf7\u6c42").assertDoesNotExist()
    }

    @Test fun networkConfigMasksPreviewButCopiesTokenAndSelectedAddress() {
        page()
        networkGuide()
        compose.onNodeWithTag("computer-config-preview").assertDoesNotExist()
        tap("http://100.64.0.2:8765/mcp")
        tap("\u67e5\u770b\u914d\u7f6e")
        compose.onNodeWithText(example.token!!, substring = true).assertDoesNotExist()
        compose.onNodeWithText("<token>", substring = true).assertExists()
        compose.onNodeWithTag("computer-copy-config").performScrollTo().performClick()
        val config = JSONObject(copied.single()).getJSONObject("mcpServers").getJSONObject("orbit")
        assertEquals("http://100.64.0.2:8765/mcp", config.getString("url"))
        assertEquals("Bearer ${example.token}", config.getJSONObject("headers").getString("Authorization"))
        assertTrue(networkChanges.isEmpty())
        assertTrue(usbChanges.isEmpty())
        for (invalid in listOf(example.copy(addresses = emptyList()), example.copy(token = null),
            example.copy(server = McpServerState.Failed("port busy")))) {
            compose.runOnIdle { state.value = invalid }
            compose.onNodeWithTag("computer-copy-config").assertIsNotEnabled()
        }
    }

    @Test fun usbGuideCopiesBootstrapAndForwardWithoutNetworkCredentials() {
        page()
        compose.onNodeWithTag("computer-mcp").performClick()
        compose.onAllNodesWithText("\u590d\u5236\u547d\u4ee4")[0].performScrollTo().performClick()
        compose.onAllNodesWithText("\u590d\u5236\u547d\u4ee4")[1].performScrollTo().performClick()
        tap("\u590d\u5236\u8bbe\u7f6e\u8bf4\u660e")
        assertEquals(example.usbCommand, copied[0])
        assertEquals("adb forward tcp:8765 tcp:8765", copied[1])
        assertTrue(copied[2].contains("http://127.0.0.1:8765/mcp"))
        assertFalse(copied.any { it.contains(example.token!!) })
        assertTrue(networkChanges.isEmpty())
        assertTrue(usbChanges.isEmpty())
    }
}
