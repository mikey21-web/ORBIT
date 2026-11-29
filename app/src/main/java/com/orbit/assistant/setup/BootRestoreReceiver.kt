package com.orbit.assistant.setup

import com.orbit.assistant.cap.phone.setup.BootRestoreHandler
import com.orbit.assistant.task.TriggerRuntime
import android.content.Context
import android.content.Intent
import android.app.AlarmManager

/** \u5f00\u673a\u5e7f\u64ad\u7684\u5165\u53e3:\u6e05\u5355\u91cc\u767b\u8bb0\u7684\u662f\u8fd9\u4e2a\u5168\u540d;\u5b9e\u73b0\u5728\u624b\u673a\u80fd\u529b\u91cc\u3002 */
class BootRestoreReceiver : BootRestoreHandler() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED) TriggerRuntime.rearm(context)
        // \u6362\u4e86\u65f6\u533a:\u8ddf\u968f\u8bbe\u5907\u65f6\u533a\u7684\u5f53\u5730\u65f6\u95f4\u8ba1\u5212\u7acb\u523b\u6309\u65b0\u65f6\u533a\u91cd\u7b97(\u5185\u90e8\u4f1a\u91cd\u65b0\u5e03\u7f6e\u95f9\u949f),\u663e\u5f0f\u9489\u4e86\u5176\u4ed6\u65f6\u533a\u7684\u4e0d\u52a8
        if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) TriggerRuntime.syncTimeZone(context)
        // \u5f00\u673a\u65f6\u5c40\u57df\u7f51\u90a3\u79cd\u7535\u8111\u8fde\u63a5\u5f00\u7740\u5c31\u91cd\u65b0\u76d1\u542c(USB \u90a3\u79cd\u4e0d\u8de8\u91cd\u542f:\u6362\u4e86\u5f00\u673a\u7f16\u53f7,\u8fd9\u91cc\u5df2\u6309\u5173\u7740\u7b97,\u4e0a\u6b21\u7684\u8fde\u63a5\u4fe1\u606f\u4e5f\u6e05\u6389)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) (context.applicationContext as com.orbit.assistant.OrbitApp).mcp.ensureRunning()
        // AI \u7535\u8bdd\u4e4b\u524d\u8bbe\u7f6e\u8fc7:\u628a\u901a\u8bdd\u8fd0\u884c\u65f6\u62c9\u8d77\u6765,\u5185\u7f6e\u52a9\u624b\u6062\u590d\u8fde\u63a5\u540e\u5b83\u4f1a\u81ea\u52a8\u91cd\u505a\u5f00\u673a\u540e\u4e22\u6389\u7684\u90a3\u4e00\u6b65
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            com.orbit.assistant.calls.CallTelecomAccess(context.applicationContext).preparedOnEarlierBoot()
        ) (context.applicationContext as com.orbit.assistant.OrbitApp).calls
    }
}
