package com.orbit.assistant.mcp.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.core.cap.mcp.McpCopy
import com.orbit.assistant.core.cap.mcp.McpPackageSpec
import com.orbit.assistant.core.cap.mcp.McpPreset
import com.orbit.assistant.core.cap.mcp.McpPresetField
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.settings.McpServerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** \u76ee\u5f55\u6d4f\u89c8\u4e0e\u5f15\u5bfc\u5f0f\u8fde\u63a5\u9875\u9762\u7684 UI \u5192\u70df:\u6761\u76ee\u6e32\u67d3\u3001\u641c\u7d22\u8fc7\u6ee4\u3001\u81ea\u5b9a\u4e49\u5165\u53e3\u3001\u9884\u8bbe\u9875\u53ea\u5448\u73b0\u58f0\u660e\u5b57\u6bb5\u3002 */
@RunWith(AndroidJUnit4::class)
class McpCatalogScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private fun preset(
        id: String,
        name: String,
        category: String,
        transport: String = "streamable-http",
        auth: String = "none",
        fields: List<McpPresetField> = emptyList(),
        packageSpec: McpPackageSpec? = null,
    ) = McpPreset(
        id = id, name = name, summary = McpCopy(mapOf("en" to "$name summary")),
        category = category, transport = transport, auth = auth,
        endpoint = if (transport == "stdio") "" else "https://example.com/mcp",
        command = if (transport == "stdio") listOf("mcp-$id") else emptyList(),
        fields = fields, packageSpec = packageSpec, officialSource = "https://example.com/docs",
    )

    private fun catalog() = McpCatalog(
        1,
        listOf(
            preset("acme", "Acme", "llm"),
            preset("northwind", "Northwind", "database"),
            preset(
                "fs", "Filesystem", "files", transport = "stdio",
                packageSpec = McpPackageSpec("npm", "server-filesystem", "1.0.0", "https://registry.npmjs.org/package/server-filesystem"),
            ),
        ),
    )

    @Test fun catalogShowsPresetsAndCustomEntryAndOpensPreset() {
        val opened = mutableListOf<String>()
        compose.setContent { McpCatalogScreen(catalog(), onOpenPreset = { opened += it }, onCustomServer = {}, onBack = {}) }
        compose.onNodeWithText("Acme").assertIsDisplayed()
        compose.onNodeWithText("Northwind").assertIsDisplayed()
        compose.onNodeWithTag("mcp-catalog-custom").assertIsDisplayed()
        compose.onNodeWithTag("mcp-preset-acme").performClick()
        assertEquals(listOf("acme"), opened)
    }

    @Test fun catalogSearchFiltersByName() {
        compose.setContent { McpCatalogScreen(catalog(), onOpenPreset = {}, onCustomServer = {}, onBack = {}) }
        compose.onNode(hasSetTextAction()).performTextInput("Acme")
        compose.onNodeWithText("Acme").assertIsDisplayed()
        compose.onAllNodesWithText("Northwind").assertCountEquals(0)
    }

    @Test fun connectFormShowsDeclaredFieldsWithoutUrlOrTransport() {
        val fieldsPreset = preset(
            "acme", "Acme", "data", transport = "streamable-http", auth = "fields",
            fields = listOf(
                McpPresetField("tenant", McpCopy(mapOf("en" to "Tenant")), secret = false, required = true, target = "url"),
                McpPresetField("token", McpCopy(mapOf("en" to "Token")), secret = true, required = true, target = "bearer"),
            ),
        )
        val cat = McpCatalog(1, listOf(fieldsPreset))
        val store = McpServerStore(tmp.root, TrivialCipher(), OkHttpClient(), catalog = cat)
        val connector = McpConnectorState(store, cat, CoroutineScope(Dispatchers.Unconfined))
        connector.openPreset("acme")
        compose.setContent { McpConnectScreen(connector, onDone = {}, onBack = {}) }
        compose.onNodeWithText("Tenant").assertIsDisplayed()
        compose.onNodeWithText("Token").assertIsDisplayed()
        // \u9884\u8bbe\u9875\u4e0d\u5c55\u793a\u7aef\u70b9/transport,\u4e5f\u4e0d\u81ea\u884c\u62fc URL\u3002
        compose.onAllNodesWithText("https://example.com/mcp").assertCountEquals(0)
        compose.onNodeWithTag("mcp-connect-action").assertIsDisplayed()
    }

    private class TrivialCipher : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain
        override fun decrypt(data: ByteArray) = data
    }
}
