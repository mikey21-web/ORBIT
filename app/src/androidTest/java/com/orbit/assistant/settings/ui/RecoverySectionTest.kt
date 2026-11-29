package com.orbit.assistant.settings.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** \u8bbe\u7f6e › \u6062\u590d\u4e0e\u4fee\u590d:\u51e0\u9879\u9ed8\u8ba4\u663e\u793a\u6253\u5f00,\u62e8\u52a8\u76f4\u63a5\u6267\u884c,\u4e0d\u5f39\u786e\u8ba4\u6846\u3002 */
@RunWith(AndroidJUnit4::class)
class RecoverySectionTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<Pair<RecoveryCapability, Boolean>>()

    private fun show(consent: RecoveryConsent, notes: Map<RecoveryCapability, String> = emptyMap()) {
        compose.setContent {
            RecoverySection(consent = consent, busy = null, notes = notes, lastRestore = null, onToggle = { c, on -> calls += c to on })
        }
    }

    @Test
    fun untouchedOnesShowOnAndExplanationsAppearOnToggle() {
        show(RecoveryConsent(), notes = mapOf(RecoveryCapability.Accessibility to RecoveryCopy.NEED_SETUP))
        RecoveryCapability.entries.forEach { compose.onNodeWithTag("recovery-${it.name}").assertIsOn() }
        compose.onAllNodesWithText("\u9ed8\u8ba4\u6253\u5f00").assertCountEquals(0)
        compose.onNodeWithText(RecoveryCopy.NEED_SETUP).assertIsDisplayed()

        // \u8bf4\u660e\u9ed8\u8ba4\u6536\u8d77,\u70b9\u5f00\u300c\u4e86\u89e3\u8fd9\u51e0\u9879\u5728\u505a\u4ec0\u4e48\u300d\u540e\u624d\u663e\u793a\u3002
        compose.onAllNodesWithText(RecoveryCopy.switch(RecoveryCapability.BatteryWhitelist).explain).assertCountEquals(0)
        compose.onNodeWithText(RecoveryCopy.LEARN).performClick()
        compose.onNodeWithText(RecoveryCopy.switch(RecoveryCapability.BatteryWhitelist).explain).assertExists()
    }

    @Test
    fun tappingOnAppliesDirectlyWithoutADialog() {
        show(RecoveryConsent(declined = setOf(RecoveryCapability.BatteryWhitelist)))
        val tag = "recovery-${RecoveryCapability.BatteryWhitelist.name}"
        compose.onNodeWithTag(tag).assertIsOff()
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
        assertEquals(listOf(RecoveryCapability.BatteryWhitelist to true), calls)
        compose.onAllNodesWithText("\u53d6\u6d88").assertCountEquals(0)
    }

    @Test
    fun tappingOffTurnsItOff() {
        show(RecoveryConsent(applied = setOf(RecoveryCapability.Accessibility)))
        compose.onNodeWithTag("recovery-${RecoveryCapability.Accessibility.name}").performClick()
        compose.waitForIdle()
        assertEquals(listOf(RecoveryCapability.Accessibility to false), calls)
    }
}
