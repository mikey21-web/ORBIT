package com.orbit.assistant.ui

import org.junit.Rule
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.core.device.shell.AutoOnBlock
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import com.orbit.assistant.settings.ui.RecoveryCopy

class RecoveryCopyTest {
    @get:Rule val texts = ChineseTexts()

    @Test
    fun pendingNoteOnlyForDefaultOnesNotYetApplied() {
        val a11y = RecoveryCapability.Accessibility
        val fresh = RecoveryConsent()
        // \u8fd8\u6ca1\u914d\u597d\u624b\u673a\u64cd\u4f5c:\u5f00\u5173\u663e\u793a\u6253\u5f00,\u4e0b\u9762\u8bf4\u8981\u5148\u5b8c\u6210\u8bbe\u7f6e
        assertNotNull(RecoveryCopy.pending(a11y, fresh, paired = false, autoFailed = emptySet()))
        // \u914d\u597d\u4e86\u3001\u6b63\u5728\u8865\u4e0a:\u4e0d\u591a\u8bf4;\u8865\u4e0a\u6ca1\u6210\u529f:\u7167\u5b9e\u8bf4
        assertNull(RecoveryCopy.pending(a11y, fresh, paired = true, autoFailed = emptySet()))
        assertNotNull(RecoveryCopy.pending(a11y, fresh, paired = true, autoFailed = setOf(a11y)))
        // \u5df2\u7ecf\u751f\u6548,\u6216\u7528\u6237\u4eb2\u624b\u5173\u6389:\u4ec0\u4e48\u90fd\u4e0d\u8bf4
        assertNull(RecoveryCopy.pending(a11y, RecoveryConsent(applied = setOf(a11y)), paired = false, autoFailed = setOf(a11y)))
        assertNull(RecoveryCopy.pending(a11y, RecoveryConsent(declined = setOf(a11y)), paired = false, autoFailed = emptySet()))
    }

    /** \u52a9\u624b\u53ea\u7528 USB \u547d\u4ee4\u8d77\u8fc7:\u9760\u65e0\u7ebf\u8c03\u8bd5\u91cd\u8d77\u52a9\u624b\u7684\u4e24\u9879\u8bf4\u6e05\u7528\u4e0d\u4e0a;\u522b\u7684\u51e0\u9879\u7167\u65e7\u3002 */
    @Test
    fun wirelessOnlyCapabilitiesSayTheyNeedPairingWhenStartedOverUsb() {
        val usb = HelperRestart.UsbCommand
        listOf(RecoveryCapability.RestoreAfterReboot, RecoveryCapability.AutoWirelessDebugging).forEach { c ->
            val note = RecoveryCopy.pending(c, RecoveryConsent(applied = setOf(c)), paired = true, autoFailed = emptySet(), restart = usb)
            assertNotNull(c.name, note)
            // \u7528\u6237\u5173\u6389\u7684\u4e0d\u591a\u8bf4;\u914d\u5bf9\u8fc7\u7684\u7167\u65e7
            assertNull(RecoveryCopy.pending(c, RecoveryConsent(declined = setOf(c)), paired = true, autoFailed = emptySet(), restart = usb))
            assertNull(RecoveryCopy.pending(c, RecoveryConsent(applied = setOf(c)), paired = true, autoFailed = emptySet(), restart = HelperRestart.Wireless))
        }
        assertNull(RecoveryCopy.pending(RecoveryCapability.Accessibility, RecoveryConsent(), paired = true, autoFailed = emptySet(), restart = usb))
    }

    /** \u7528 Shizuku \u542f\u52a8\u8fc7:\u9760\u65e0\u7ebf\u8c03\u8bd5\u91cd\u542f\u7684\u4e24\u9879\u8bf4\u660e\u65e0\u9700\u65e0\u7ebf\u8c03\u8bd5\u914d\u5bf9;\u65e0\u969c\u788d\u548c\u7535\u6c60\u767d\u540d\u5355\u7167\u65e7\u3002 */
    @Test
    fun shizukuRestartExplainsNoWirelessPairingNeeded() {
        val shizuku = HelperRestart.Shizuku
        listOf(RecoveryCapability.RestoreAfterReboot, RecoveryCapability.AutoWirelessDebugging).forEach { c ->
            val note = RecoveryCopy.pending(c, RecoveryConsent(applied = setOf(c)), paired = false, autoFailed = emptySet(), restart = shizuku)
            assertNotNull(c.name, note)
            assertNull(RecoveryCopy.pending(c, RecoveryConsent(declined = setOf(c)), paired = false, autoFailed = emptySet(), restart = shizuku))
        }
        assertNull(RecoveryCopy.pending(RecoveryCapability.Accessibility, RecoveryConsent(applied = setOf(RecoveryCapability.Accessibility)), paired = false, autoFailed = emptySet(), restart = shizuku))
        assertNull(RecoveryCopy.pending(RecoveryCapability.BatteryWhitelist, RecoveryConsent(applied = setOf(RecoveryCapability.BatteryWhitelist)), paired = false, autoFailed = emptySet(), restart = shizuku))
    }

    @Test
    fun autoOnNoteOnlyWhenStopped() {
        assertNull(RecoveryCopy.autoOnBlocked(null))
        assertNotNull(RecoveryCopy.autoOnBlocked(AutoOnBlock.NotAllowedHere))
        assertEquals(AutoOnBlock.entries.size, AutoOnBlock.entries.mapNotNull(RecoveryCopy::autoOnBlocked).toSet().size)
    }
}
