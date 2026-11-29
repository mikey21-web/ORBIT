package com.orbit.assistant.mcp.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.settings.McpServerConfig
import com.orbit.assistant.settings.McpServerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** \u670d\u52a1\u7ba1\u7406\u4e0e\u81ea\u5b9a\u4e49\u9875\u9762\u7684 UI \u5192\u70df:\u9875\u9762\u6e32\u67d3\u51fa\u5173\u952e\u52a8\u4f5c,\u4e0d\u4f9d\u8d56\u771f\u5b9e\u7f51\u7edc\u3002 */
@RunWith(AndroidJUnit4::class)
class McpManageScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    @Test fun manageScreenRendersStatusToolsAndDelete() {
        val store = McpServerStore(tmp.root, TrivialCipher(), OkHttpClient())
        store.add(McpServerConfig(name = "My Server", url = "https://example.com/mcp"))
        val config = store.servers.value.first()
        val connector = McpConnectorState(store, McpCatalog.Empty, CoroutineScope(Dispatchers.Unconfined))
        compose.setContent { McpServerManageScreen(store, connector, config, onEdit = {}, onDeleted = {}, onBack = {}) }
        compose.onNodeWithText("My Server").assertIsDisplayed()
        compose.onNodeWithText("View tools").assertIsDisplayed()
        compose.onNodeWithText("Test now").assertIsDisplayed()
        compose.onNodeWithText("Delete").assertIsDisplayed()
    }

    @Test fun customScreenRendersTitleAndSave() {
        val store = McpServerStore(tmp.root, TrivialCipher(), OkHttpClient())
        compose.setContent { McpCustomServerScreen(store, initial = null, onSaved = {}, onBack = {}) }
        compose.onNodeWithText("Custom server").assertIsDisplayed()
        compose.onNodeWithText("Save").assertIsDisplayed()
    }

    private class TrivialCipher : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain
        override fun decrypt(data: ByteArray) = data
    }
}
