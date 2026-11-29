package com.orbit.assistant.task.ui

import com.orbit.assistant.settings.DeviceAccessConfig

/** \u7cfb\u7edf\u7ed9 Orbit \u7684\u7535\u6c60\u7b56\u7565\u3002\u53d7\u9650\u65f6\u95f9\u949f\u548c\u524d\u53f0\u670d\u52a1\u90fd\u53ef\u80fd\u88ab\u62e6,\u8ba1\u5212\u5230\u70b9\u4e0d\u4e00\u5b9a\u80fd\u8dd1\u3002 */
internal enum class PlanBatteryPolicy { Restricted, Managed, Unrestricted, Unknown }

/**
 * \u9501\u5c4f\u65f6\u5b9a\u65f6\u4efb\u52a1\u91cc\u7684\u624b\u673a\u6b65\u9aa4\u80fd\u4e0d\u80fd\u81ea\u5df1\u89e3\u9501(#852 \u7684\u673a\u5236:\u5b9a\u65f6\u4efb\u52a1\u672c\u673a\u6216\u8fdc\u7a0b\u5f00\u5173\u4efb\u4e00\u5f00\u7740\u5373\u53ef\u89e3\u9501,
 * \u672c\u673a\u5f00\u5173\u4f18\u5148;\u90fd\u6ca1\u5f00\u65f6\u624b\u673a\u6b65\u9aa4\u7b49\u7528\u6237\u89e3\u9501)\u3002
 */
internal enum class PlanUnlockReadiness {
    /** \u5f00\u5173\u5f00\u7740;\u8bbe\u4e86\u9501\u5c4f\u5bc6\u7801\u7684\u4e5f\u5df2\u5b58\u597d\u51ed\u636e\u3002 */
    Ready,
    /** \u5f00\u5173\u5f00\u7740,\u4f46\u8bbe\u4e86\u9501\u5c4f\u5bc6\u7801\u5374\u6ca1\u5b58\u51ed\u636e:\u5230\u70b9\u4f1a\u89e3\u9501\u5931\u8d25,\u8f6c\u4e3a\u7b49\u7528\u6237\u89e3\u9501\u3002 */
    NeedsCredential,
    /** \u4e0a\u6b21\u89e3\u9501\u5931\u8d25\u540e\u505c\u7528,\u8981\u7528\u6237\u91cd\u65b0\u6838\u5bf9\u51ed\u636e\u3002 */
    Blocked,
    /** \u4e24\u4e2a\u5f00\u5173\u90fd\u6ca1\u5f00:\u624b\u673a\u6b65\u9aa4\u7b49\u7528\u6237\u89e3\u9501,\u63d0\u9192\u3001\u7f51\u9875\u3001\u6c99\u7bb1\u6b65\u9aa4\u4e0d\u53d7\u5f71\u54cd\u3002 */
    Off,
}

/** \u7184\u5c4f\u65f6\u8ba1\u5212\u80fd\u4e0d\u80fd\u6309\u65f6\u8dd1\u7684\u4e09\u9879\u6761\u4ef6\u3002\u53ea\u8bfb\u7cfb\u7edf\u4e0e\u8bbe\u7f6e,\u4e0d\u6539\u4efb\u4f55\u4e1c\u897f\u3002 */
internal data class ScreenOffReadiness(
    val exactAlarm: Boolean,
    val battery: PlanBatteryPolicy,
    val unlock: PlanUnlockReadiness,
)

/** \u6309\u4efb\u52a1\u8fd0\u884c\u65f6\u5b9e\u9645\u8d70\u7684\u5206\u6d41\u5224\u65ad:\u672c\u673a\u5f00\u5173\u5f00\u7740\u8d70\u672c\u673a,\u5426\u5219\u770b\u8fdc\u7a0b\u5f00\u5173(\u89c1 RunPhoneStage.assembleGate)\u3002 */
internal fun unlockReadiness(config: DeviceAccessConfig, deviceSecure: Boolean): PlanUnlockReadiness {
    if (!config.localEnabled && !config.enabled) return PlanUnlockReadiness.Off
    val blocked = if (config.localEnabled) config.localBlocked else config.blocked
    return when {
        blocked -> PlanUnlockReadiness.Blocked
        deviceSecure && config.kind == null -> PlanUnlockReadiness.NeedsCredential
        else -> PlanUnlockReadiness.Ready
    }
}
