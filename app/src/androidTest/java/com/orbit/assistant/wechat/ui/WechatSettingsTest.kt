package com.orbit.assistant.wechat.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.cap.wechat.WechatAccount
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.wechat.WechatRuntime
import com.orbit.assistant.wechat.WechatStore
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import com.orbit.assistant.ui.clickInDialog

class WechatSettingsTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "wechat-settings-ui-${UUID.randomUUID()}")
    private val cipher = object : KeyCipher {
        override fun encrypt(plain: ByteArray): ByteArray = plain
        override fun decrypt(data: ByteArray): ByteArray = data
    }
    private val store = WechatStore(dir, cipher)
    private val account = WechatAccount("test-token", "https://example.test", "bot", "owner")
    private var runtime: WechatRuntime? = null

    @After fun cleanup() {
        runtime?.stop()
        dir.deleteRecursively()
    }

    private fun page() {
        val value = WechatRuntime(context, store).also { runtime = it }
        compose.setContent { OrbitTheme(dark = false, reduceMotion = true) {
            WechatSettingsScreen(value, {})
        } }
    }

    @Test fun unlockPermissionIsExplicitAndRebindingUpdatesTheOpenPage() {
        store.saveAccount(account)
        page()
        compose.onNodeWithTag("wechat-allow-unlock").performScrollTo().assertIsOff().performClick()
        compose.waitUntil(5_000) { store.unlockAllowed() }
        compose.onNodeWithTag("wechat-allow-unlock").assertIsOn()
        assertFalse(store.enabled())
        assertTrue(WechatStore(dir, cipher).unlockAllowed())

        // \u91cd\u7ed1\u5e76\u4e0d\u4e00\u5b9a\u6539\u53d8\u8fde\u63a5\u72b6\u6001\uff1b\u5df2\u6253\u5f00\u7684\u9875\u9762\u4ecd\u5fc5\u987b\u89c2\u5bdf\u5230\u6388\u6743\u88ab\u6e05\u9664\u3002
        compose.runOnIdle { store.saveAccount(account.copy(token = "new-test-token")) }
        compose.onNodeWithTag("wechat-allow-unlock").assertIsOff()
    }

    @Test fun unbindingRemovesTheUnlockControlAndRevokesPermission() {
        store.saveAccount(account)
        store.setUnlockAllowed(true)
        page()
        compose.onNodeWithTag("wechat-allow-unlock").performScrollTo().assertIsOn()
        compose.onNodeWithText("\u89e3\u9664\u7ed1\u5b9a").performScrollTo().performClick()
        compose.clickInDialog("\u89e3\u9664\u7ed1\u5b9a")
        compose.waitUntil(5_000) { store.account() == null }
        compose.onNodeWithTag("wechat-allow-unlock").assertDoesNotExist()
        assertFalse(store.unlockAllowed())
        assertFalse(WechatStore(dir, cipher).unlockAllowed())
    }

    @Test fun failedSaveShowsAnErrorWithoutGrantingUnlock() {
        store.saveAccount(account)
        page()
        // \u6a21\u62df\u6388\u6743\u6587\u4ef6\u5199\u5165\u5931\u8d25\uff0c\u6838\u5bf9\u9875\u9762\u6ca1\u6709\u663e\u793a\u5c1a\u672a\u4fdd\u5b58\u7684\u6388\u6743\u3002
        assertTrue(File(dir, "unlock.json.tmp").mkdir())
        compose.onNodeWithTag("wechat-allow-unlock").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("\u8bbe\u7f6e\u672a\u80fd\u4fdd\u5b58\uff0c\u8bf7\u91cd\u8bd5\u3002").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("\u8bbe\u7f6e\u672a\u80fd\u4fdd\u5b58\uff0c\u8bf7\u91cd\u8bd5\u3002").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("wechat-allow-unlock").performScrollTo().assertIsOff().assertIsEnabled()
        assertFalse(store.unlockAllowed())
        assertFalse(WechatStore(dir, cipher).unlockAllowed())
    }
}
