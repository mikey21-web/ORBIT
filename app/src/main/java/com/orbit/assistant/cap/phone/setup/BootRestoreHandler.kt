package com.orbit.assistant.cap.phone.setup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.orbit.assistant.cap.phone.PhoneServices
import kotlinx.coroutines.launch

/**
 * \u5f00\u673a\u5e7f\u64ad\u3002\u53ea\u6709\u7528\u6237\u6253\u5f00\u4e86\u300c\u91cd\u542f\u540e\u81ea\u52a8\u6062\u590d\u300d\u3001\u5e76\u4e14 Orbit \u8fd8\u62ff\u7740\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743\u65f6\u624d\u52a8\u624b,
 * \u5176\u4f59\u60c5\u51b5\u4ec0\u4e48\u90fd\u4e0d\u505a(\u5224\u65ad\u5728 [BuiltinShellRecovery.restoreAfterBoot])\u3002
 */
open class BootRestoreHandler : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val phone = PhoneServices.of(context)
        phone.pairing.scope.launch {
            try {
                runCatching { phone.recovery.restoreAfterBoot() }
            } finally {
                pending.finish()
            }
        }
    }
}
