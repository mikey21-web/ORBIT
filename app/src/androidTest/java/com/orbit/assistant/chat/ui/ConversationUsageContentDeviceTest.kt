package com.orbit.assistant.chat.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.connect
import com.orbit.assistant.settings.ensureConfig
import com.orbit.assistant.ui.theme.OrbitTheme
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.KeyGenerator
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * \u7528\u91cf\u9762\u677f\u6b63\u6587:\u9009\u4e86\u4e3b\u6a21\u578b\u65f6\u663e\u793a\u5f53\u524d\u6a21\u578b\u548c\u5b83\u670d\u52a1\u5546\u7684\u4f59\u989d,\u300c\u67e5\u770b Token \u7528\u91cf\u300d\u70b9\u6389\u65e2\u5173\u9762\u677f\u53c8\u53d1\u8df3\u8f6c;
 * \u672c\u5bf9\u8bdd\u5355\u72ec\u6307\u5b9a\u4e86\u4e3b\u6a21\u578b\u65f6\u663e\u793a\u7684\u662f\u8fd9\u4e2a\u5bf9\u8bdd\u81ea\u5df1\u7684\u6a21\u578b\u3002
 */
@RunWith(AndroidJUnit4::class)
class ConversationUsageContentDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private val caps = Capabilities(toolCalls = true, vision = false, contextTokens = 64_000, reasoning = false)
    private val dismissed = AtomicBoolean(false)
    private val opened = AtomicBoolean(false)

    private fun store(): ProviderStore {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return ProviderStore(tmp.root, AesGcmKeyCipher { key })
    }

    /** \u8fde\u4e0a\u4e00\u5bb6\u53ea\u6302\u4e00\u4e2a\u6a21\u578b\u7684\u670d\u52a1\u5546;\u8fd4\u56de (\u670d\u52a1\u5546, \u6a21\u578b\u914d\u7f6e id)\u3002 */
    private fun ProviderStore.oneModel(name: String, host: String, model: String): Pair<Provider, String> {
        val p = connect(name, ProviderConfig.Kind.OpenAiCompat, "https://$host.test/v1", "key", listOf(ListedModel(model)))
        return p to ensureConfig(p.id, model, caps)!!
    }

    private fun show(store: ProviderStore?) {
        compose.setContent {
            OrbitTheme(dark = false) {
                ConversationUsageContent(null, onDismiss = { dismissed.set(true) }, onOpenUsage = { opened.set(true) }, store = store)
            }
        }
    }

    @Test
    fun selectedMainModelShowsItsProviderAllowanceAndTheLinkJumpsToUsage() {
        val s = store()
        val provider = s.connect("\u6d4b\u8bd5\u670d\u52a1\u5546", ProviderConfig.Kind.OpenAiCompat, "https://example.test/v1", "key-1",
            listOf(ListedModel("m-x")))
        assertTrue(s.use(ModelRole.Main, provider.id, "m-x", caps))
        show(s)
        compose.onNodeWithText("\u5f53\u524d\u6a21\u578b").assertIsDisplayed()
        compose.onNodeWithText("\u6d4b\u8bd5\u670d\u52a1\u5546").assertIsDisplayed()
        // \u4e34\u65f6\u76ee\u5f55\u91cc\u7684\u670d\u52a1\u5546\u5730\u5740\u63a5\u4e0d\u4e0a\u4f59\u989d\u67e5\u8be2:\u5982\u5b9e\u6807\u300c\u672a\u63a5\u5165\u989d\u5ea6\u67e5\u8be2\u300d,\u4e0d\u731c\u4e00\u4e2a\u6570
        compose.onNodeWithText("\u672a\u63a5\u5165\u989d\u5ea6\u67e5\u8be2").assertIsDisplayed()
        compose.onNodeWithTag("conversation-usage-open-detail").assertIsDisplayed().performClick()
        assertTrue(dismissed.get())
        assertTrue(opened.get())
    }

    @Test
    fun conversationOverrideShowsTheConversationsOwnModelNotTheGlobalOne() {
        val s = store()
        val global = s.oneModel("\u5168\u5c40\u670d\u52a1\u5546", "global", "m-x").first
        assertTrue(s.use(ModelRole.Main, global.id, "m-x", caps))
        val ownConfig = s.oneModel("\u672c\u5bf9\u8bdd\u670d\u52a1\u5546", "own", "m-y").second
        val override = mutableStateOf<ModelChoice?>(null)
        compose.setContent {
            OrbitTheme(dark = false) {
                ConversationUsageContent(null, onDismiss = {}, onOpenUsage = {}, store = s, mainOverride = override.value)
            }
        }

        // \u8ddf\u968f\u5168\u5c40:\u663e\u793a\u5168\u5c40\u4e3b\u6a21\u578b\u548c\u5b83\u7684\u670d\u52a1\u5546
        compose.onNodeWithText("m-x").assertIsDisplayed()
        compose.onNodeWithText("\u5168\u5c40\u670d\u52a1\u5546").assertIsDisplayed()
        // \u672c\u5bf9\u8bdd\u5728\u4e3b\u6a21\u578b\u5165\u53e3\u91cc\u5355\u72ec\u6307\u5b9a\u4e86 m-y:\u9762\u677f\u8ddf\u7740\u6362\u6210\u5b83\u548c\u5b83\u7684\u670d\u52a1\u5546,\u5168\u5c40\u90a3\u5bb6\u4e0d\u518d\u51fa\u73b0
        compose.runOnIdle { override.value = ModelChoice.Model(ownConfig) }
        compose.onNodeWithText("m-y").assertIsDisplayed()
        compose.onNodeWithText("\u672c\u5bf9\u8bdd\u670d\u52a1\u5546").assertIsDisplayed()
        compose.onNodeWithText("m-x").assertDoesNotExist()
        compose.onNodeWithText("\u5168\u5c40\u670d\u52a1\u5546").assertDoesNotExist()
    }

    @Test
    fun withoutAMainModelTheSectionHidesButTheUsageLinkStays() {
        show(store())
        compose.onNodeWithText("\u5f53\u524d\u6a21\u578b").assertDoesNotExist()
        compose.onNodeWithTag("conversation-usage-open-detail").assertIsDisplayed()
    }
}
