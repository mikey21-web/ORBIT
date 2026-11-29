package com.orbit.assistant.settings

import android.content.Context
import android.content.SharedPreferences
import com.orbit.assistant.core.device.shell.A11yLoss
import com.orbit.assistant.core.device.shell.A11yLossRecord
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import com.orbit.assistant.core.device.shell.RecoveryConsentStore
import com.orbit.assistant.core.device.shell.RestoreOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u300c\u624b\u673a\u64cd\u4f5c\u300d\u90a3\u51e0\u9879\u80fd\u529b\u7684\u8bb0\u5f55,\u4ee5\u53ca\u4e0a\u6b21\u5f00\u673a\u81ea\u52a8\u6062\u590d\u7684\u7ed3\u679c\u3002\u5f00\u673a\u5e7f\u64ad\u548c\u8bbe\u7f6e\u9875\u5728\u540c\u4e00\u8fdb\u7a0b\u91cc\u770b\u540c\u4e00\u4efd\u3002
 *
 * \u6bcf\u9879\u4e24\u4e2a\u5e03\u5c14\u503c:\u539f\u6765\u7684\u952e(\u5982 `accessibility`)\u8bb0\u300c\u5df2\u751f\u6548\u300d,\u542b\u4e49\u548c\u4ee5\u524d\u4e00\u6837(\u4ee5\u524d\u53ea\u5728\u547d\u4ee4\u6210\u529f\u540e\u5199 true);
 * `<\u952e>_declined` \u8bb0\u300c\u7528\u6237\u4eb2\u624b\u5173\u6389\u300d\u3002\u65e7\u7248\u672c\u53ea\u6709\u524d\u4e00\u4e2a\u952e:\u5199\u7740 false \u7684\u5206\u4e0d\u51fa\u662f\u6ca1\u52a8\u8fc7\u8fd8\u662f\u5173\u6389\u8fc7,
 * \u4e00\u5f8b\u5f53\u6ca1\u52a8\u8fc7——\u65b0\u952e\u4e0d\u5b58\u5728\u5c31\u662f\u6ca1\u5173\u6389\u8fc7,\u6240\u4ee5\u5347\u7ea7\u4e0d\u7528\u53e6\u505a\u8fc1\u79fb,\u8fd9\u51e0\u9879\u4f1a\u5728\u8fde\u63a5\u53ef\u7528\u65f6\u6309\u9ed8\u8ba4\u6253\u5f00\u3002
 */
class RecoverySettings(private val prefs: SharedPreferences) : RecoveryConsentStore {
    private val _consent = MutableStateFlow(read())
    override val consent: StateFlow<RecoveryConsent> = _consent.asStateFlow()

    private val _lastRestore = MutableStateFlow(readOutcome())
    val lastRestore: StateFlow<RestoreOutcome?> = _lastRestore.asStateFlow()

    private val _lastA11yLoss = MutableStateFlow(readLoss())
    /** \u4e0a\u4e00\u6b21 Orbit \u542f\u52a8\u65f6\u53d1\u73b0\u65e0\u969c\u788d\u670d\u52a1\u88ab\u62ff\u6389\u6216\u6ca1\u7ed1\u5b9a(\u8bca\u65ad\u4fe1\u606f\u7528)\u3002 */
    val lastA11yLoss: StateFlow<A11yLossRecord?> = _lastA11yLoss.asStateFlow()

    /** Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1\u8fde\u4e0a\u8fc7:\u4e4b\u540e\u542f\u52a8\u65f6\u6ca1\u8fde\u4e0a\u624d\u7b97\u95ee\u9898,\u4ece\u6ca1\u8bbe\u7f6e\u8fc7\u7684\u4e0d\u7b97\u3002 */
    var accessibilitySeen: Boolean
        get() = prefs.getBoolean(A11Y_SEEN, false)
        set(v) { if (v != accessibilitySeen) prefs.edit().putBoolean(A11Y_SEEN, v).apply() }

    fun recordA11yLoss(record: A11yLossRecord) {
        prefs.edit().putString(A11Y_LOSS, record.loss.name).putLong(A11Y_LOSS_AT, record.atMs).apply()
        _lastA11yLoss.value = record
    }

    private fun readLoss(): A11yLossRecord? {
        val loss = prefs.getString(A11Y_LOSS, null)?.let { n -> A11yLoss.entries.firstOrNull { it.name == n } } ?: return null
        return A11yLossRecord(loss, prefs.getLong(A11Y_LOSS_AT, 0))
    }

    @Synchronized override fun save(consent: RecoveryConsent) {
        val restore = RecoveryCapability.RestoreAfterReboot
        val restoreChanged = consent.isApplied(restore) != _consent.value.isApplied(restore)
        prefs.edit().apply {
            for ((c, key) in KEYS) {
                putBoolean(key, consent.isApplied(c))
                putBoolean(key + DECLINED, !consent.wants(c))
            }
            if (restoreChanged) remove(LAST_RESTORE)
        }.commit()
        _consent.value = consent
        // \u91cd\u65b0\u6253\u5f00\u6216\u5173\u6389\u540e,\u65e7\u7684\u5f00\u673a\u7ed3\u679c\u4e0d\u518d\u8bf4\u660e\u95ee\u9898
        if (restoreChanged) _lastRestore.value = null
    }

    fun recordRestore(outcome: RestoreOutcome) {
        prefs.edit().putString(LAST_RESTORE, outcome.name).commit()
        _lastRestore.value = outcome
    }

    private fun read() = RecoveryConsent(
        applied = KEYS.filter { (_, key) -> prefs.getBoolean(key, false) }.keys,
        declined = KEYS.filter { (_, key) -> prefs.getBoolean(key + DECLINED, false) }.keys,
    )

    private fun readOutcome(): RestoreOutcome? =
        prefs.getString(LAST_RESTORE, null)?.let { n -> RestoreOutcome.entries.firstOrNull { it.name == n } }

    companion object {
        private const val PREFS = "builtin_shell_recovery"
        private val KEYS = mapOf(
            RecoveryCapability.Accessibility to "accessibility",
            RecoveryCapability.BatteryWhitelist to "battery_whitelist",
            RecoveryCapability.RestoreAfterReboot to "restore_after_reboot",
            RecoveryCapability.AutoWirelessDebugging to "auto_wireless_debugging",
        )
        private const val DECLINED = "_declined"
        private const val LAST_RESTORE = "last_restore"
        private const val A11Y_SEEN = "a11y_seen"
        private const val A11Y_LOSS = "a11y_loss"
        private const val A11Y_LOSS_AT = "a11y_loss_at"

        /** \u4ea7\u54c1\u91cc\u7684\u90a3\u4efd(\u7531 [com.orbit.assistant.cap.phone.PhoneServices] \u5efa)\u8bfb\u5199\u7684\u504f\u597d\u6587\u4ef6\u3002 */
        fun prefs(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
}
