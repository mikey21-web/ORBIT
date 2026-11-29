package com.orbit.assistant.settings

import android.content.SharedPreferences
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import com.orbit.assistant.core.device.shell.RestoreOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoverySettingsTest {
    private val a11y = RecoveryCapability.Accessibility
    private val battery = RecoveryCapability.BatteryWhitelist
    private val restore = RecoveryCapability.RestoreAfterReboot

    @Test fun freshInstallWantsEverythingAndHasNothingApplied() {
        val c = RecoverySettings(MemoryPrefs()).consent.value
        assertEquals(RecoveryConsent(), c)
        assertEquals(RecoveryCapability.entries, c.pending)
    }

    @Test fun oldInstallWithoutChoiceKeysCountsAsUntouched() {
        // \u65e7\u7248\u672c\u53ea\u5199\u300c\u5df2\u751f\u6548\u300d:false \u5206\u4e0d\u51fa\u662f\u6ca1\u52a8\u8fc7\u8fd8\u662f\u5173\u6389\u8fc7,\u4e00\u5f8b\u5f53\u6ca1\u52a8\u8fc7,\u8fde\u63a5\u53ef\u7528\u65f6\u6309\u9ed8\u8ba4\u6253\u5f00
        val prefs = MemoryPrefs()
        prefs.edit().putBoolean("accessibility", true).putBoolean("battery_whitelist", false)
            .putBoolean("restore_after_reboot", false).commit()
        val c = RecoverySettings(prefs).consent.value
        assertEquals(RecoveryConsent(applied = setOf(a11y)), c)
        assertEquals(listOf(battery, restore, RecoveryCapability.AutoWirelessDebugging), c.pending)
    }

    @Test fun appliedAndDeclinedSurviveARestart() {
        val prefs = MemoryPrefs()
        val saved = RecoveryConsent(applied = setOf(a11y, restore), declined = setOf(battery))
        RecoverySettings(prefs).save(saved)
        assertEquals(saved, RecoverySettings(prefs).consent.value)
        // \u4eb2\u624b\u5173\u6389\u540e\u53c8\u6253\u5f00:\u56de\u5230\u300c\u8981\u300d
        RecoverySettings(prefs).save(saved.chose(battery, true))
        assertTrue(RecoverySettings(prefs).consent.value.wants(battery))
    }

    @Test fun lastRestoreIsClearedOnlyWhenRestoreItselfChanges() {
        val prefs = MemoryPrefs()
        val s = RecoverySettings(prefs)
        s.save(RecoveryConsent(applied = setOf(restore)))
        s.recordRestore(RestoreOutcome.NotRecovered)
        // \u522b\u7684\u9879\u53d8\u4e86:\u5f00\u673a\u7ed3\u679c\u4ecd\u7136\u6709\u6548
        s.save(RecoveryConsent(applied = setOf(restore), declined = setOf(battery)))
        assertEquals(RestoreOutcome.NotRecovered, RecoverySettings(prefs).lastRestore.value)
        s.save(RecoveryConsent(declined = setOf(battery)))
        assertNull(s.lastRestore.value)
        assertNull(RecoverySettings(prefs).lastRestore.value)
    }

    /** \u5185\u5b58\u91cc\u7684\u8bbe\u7f6e,\u53ea\u591f\u8fd9\u51e0\u9879\u8bfb\u5199\u3002 */
    private class MemoryPrefs : SharedPreferences {
        private val values = HashMap<String, Any?>()

        override fun getAll(): Map<String, *> = values.toMap()
        override fun getString(key: String, defValue: String?) = values[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? =
            @Suppress("UNCHECKED_CAST") (values[key] as? Set<String>) ?: defValues
        override fun getInt(key: String, defValue: Int) = values[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long) = values[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float) = values[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = values[key] as? Boolean ?: defValue
        override fun contains(key: String) = key in values
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = HashMap<String, Any?>()
            private val removed = mutableSetOf<String>()
            private var clear = false
            override fun putString(key: String, value: String?) = apply { pending[key] = value }
            override fun putStringSet(key: String, values: Set<String>?) = apply { pending[key] = values }
            override fun putInt(key: String, value: Int) = apply { pending[key] = value }
            override fun putLong(key: String, value: Long) = apply { pending[key] = value }
            override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
            override fun remove(key: String) = apply { removed += key }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean {
                if (clear) values.clear()
                removed.forEach(values::remove)
                values.putAll(pending)
                return true
            }
            override fun apply() { commit() }
        }
    }
}
