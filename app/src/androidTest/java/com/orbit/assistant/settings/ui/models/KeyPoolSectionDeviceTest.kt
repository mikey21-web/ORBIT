package com.orbit.assistant.settings.ui.models

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u670d\u52a1\u5546\u8be6\u60c5\u91cc\u7684\u5bc6\u94a5\u533a:\u6807\u9898\u3001\u6bcf\u628a Key\u3001\u6dfb\u52a0\u884c\u548c\u811a\u6ce8\u90fd\u6309\u6c60\u91cc Key \u7684\u6570\u91cf\u8bf4\u8bdd,\u800c\u4e14\u8ddf\u7740\u754c\u9762\u8bed\u8a00\u8d70
 * (\u65ad\u8a00\u5199\u7684\u662f\u7b80\u4f53\u4e2d\u6587;\u8fd9\u4e00\u5757\u4ee5\u524d\u662f\u5199\u6b7b\u7684\u82f1\u6587)\u3002
 */
@RunWith(AndroidJUnit4::class)
class KeyPoolSectionDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    private val removed = mutableListOf<String>()
    private var added = 0

    private fun show(keys: List<String>) {
        compose.setContent {
            OrbitTheme {
                KeyPoolSection(keys, showKeys = false, onToggleShow = {}, onRemove = { removed += it }, onAdd = { added++ })
            }
        }
    }

    @Test
    fun withoutKeysTheSectionSaysSoAndOffersToAddOne() {
        show(emptyList())
        compose.onNodeWithText("API Key").assertIsDisplayed()
        compose.onNodeWithText("\u8fd8\u6ca1\u6709\u586b Key").assertIsDisplayed()
        compose.onNodeWithText("\u6dfb\u52a0\u4e00\u4e2a Key \u624d\u80fd\u8fde\u63a5\u8fd9\u5bb6\u670d\u52a1\u5546").assertIsDisplayed()
        compose.onNodeWithText("\u5fc5\u987b\u586b").assertIsDisplayed()
        compose.onNodeWithText("\u6dfb\u52a0 API Key").assertIsDisplayed()
        compose.onNodeWithText("\u7c98\u8d34\u4f60\u7684 Key \u6765\u8fde\u63a5").assertIsDisplayed()
        // \u6ca1\u914d Key \u65f6\u6ca1\u6709\u663e\u9690\u5207\u6362,\u4e5f\u6ca1\u6709\u811a\u6ce8
        compose.onNodeWithTag("toggle-show-keys").assertDoesNotExist()
        compose.onNodeWithText("\u518d\u6dfb\u52a0\u51e0\u4e2a Key\uff0c\u5c31\u80fd\u81ea\u52a8\u6545\u969c\u8f6c\u79fb\u8f6e\u6362\u3002").assertDoesNotExist()
    }

    @Test
    fun oneKeyIsListedMaskedWithANudgeToAddMore() {
        show(listOf("key-one-0123456789"))
        compose.onNodeWithText("API Key \u6c60 · 1 \u4e2a Key").assertIsDisplayed()
        compose.onNodeWithText("Key 1").assertIsDisplayed()
        // \u9ed8\u8ba4\u906e\u4f4f\u4e2d\u95f4;\u660e\u6587\u4e0d\u51fa\u73b0
        compose.onNodeWithText("key-one-…6789").assertIsDisplayed()
        compose.onNodeWithText("key-one-0123456789").assertDoesNotExist()
        compose.onNodeWithText("\u751f\u6548\u4e2d").assertIsDisplayed()
        compose.onNodeWithText("\u518d\u6dfb\u52a0\u4e00\u4e2a Key \u5230\u8f6e\u6362\u6c60").assertIsDisplayed()
        compose.onNodeWithText("\u518d\u6dfb\u52a0\u51e0\u4e2a Key\uff0c\u5c31\u80fd\u81ea\u52a8\u6545\u969c\u8f6c\u79fb\u8f6e\u6362\u3002").assertIsDisplayed()
        // \u53ea\u6709\u4e00\u628a\u65f6\u4e0d\u7ed9\u5355\u72ec\u79fb\u9664
        compose.onNodeWithText("\u79fb\u9664").assertDoesNotExist()
    }

    @Test
    fun showKeysToggleRevealsTheKeysInPlain() {
        var showKeys by mutableStateOf(false)
        compose.setContent {
            OrbitTheme {
                KeyPoolSection(listOf("key-one-0123456789"), showKeys, onToggleShow = { showKeys = !showKeys }, onRemove = {}, onAdd = {})
            }
        }
        compose.onNodeWithText("\u663e\u793a Key").assertIsDisplayed()
        compose.onNodeWithTag("toggle-show-keys").performClick()
        compose.onNodeWithText("key-one-0123456789").assertIsDisplayed()
        compose.onNodeWithText("\u9690\u85cf Key").assertIsDisplayed()
    }

    @Test
    fun severalKeysAreEachRemovableAndTheFooterExplainsRotation() {
        show(listOf("key-one-0123456789", "key-two-0123456789", "key-abc-0123456789"))
        compose.onNodeWithText("API Key \u6c60 · 3 \u4e2a Key · \u81ea\u52a8\u8f6e\u6362").assertIsDisplayed()
        compose.onNodeWithText("Key 2").assertIsDisplayed()
        compose.onNodeWithText("Key \u4f1a\u81ea\u52a8\u8f6e\u6362\u3002\u9047\u5230 429 \u9650\u6d41\u6216\u8d85\u65f6\u7684 Key \u4f1a\u88ab\u8df3\u8fc7\uff0c\u7b49\u5b83\u6062\u590d\u518d\u7528\uff0c\u4efb\u52a1\u4e0d\u4e2d\u65ad\u3002").assertIsDisplayed()
        compose.onNodeWithTag("remove-key-0").assertIsDisplayed()
        compose.onNodeWithTag("remove-key-2").assertIsDisplayed()
        compose.onNodeWithTag("remove-key-1").performClick()
        assertEquals(listOf("key-two-0123456789"), removed)
        compose.onNodeWithText("\u6dfb\u52a0 API Key").performClick()
        assertEquals(1, added)
    }
}
