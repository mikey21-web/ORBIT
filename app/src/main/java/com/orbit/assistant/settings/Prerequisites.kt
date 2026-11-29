package com.orbit.assistant.settings

import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.core.device.shell.PairingChannelHealth
import com.orbit.assistant.core.device.shell.ShellTransport
import com.orbit.assistant.core.device.shell.ShizukuPlatformState

enum class AccessibilityState {
    Off,
    /** \u7cfb\u7edf\u8bbe\u7f6e\u91cc\u662f\u5f00\u7740\u7684,\u670d\u52a1\u5374\u6ca1\u5728\u8fd0\u884c(App \u88ab\u5f3a\u884c\u505c\u6b62\u540e\u5e38\u89c1),\u9700\u8981\u5173\u6389\u518d\u6253\u5f00\u3002 */
    EnabledNotRunning,
    On,
}

data class SystemStatus(
    val sdkInt: Int,
    /** \u5185\u7f6e\u52a9\u624b\u7684\u72b6\u6001\u3002 */
    val builtinShell: BuiltinShellStatus,
    val accessibility: AccessibilityState,
    val notificationsAllowed: Boolean,
    /** \u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u901a\u77e5\u9891\u9053\u88ab\u7528\u6237\u6216\u7cfb\u7edf\u8c03\u5230\u4e86\u9ad8\u4f18\u5148\u7ea7\u4ee5\u4e0b(\u4e0d\u5f39\u51fa\u3001\u53ef\u80fd\u4e0d\u54cd)\u3002 */
    val attentionLowered: Boolean = false,
    /** \u300c\u4efb\u52a1\u7ed3\u679c\u300d\u901a\u77e5\u9891\u9053\u540c\u7406\u3002 */
    val resultLowered: Boolean = false,
    /** \u300c\u914d\u5bf9\u300d\u901a\u77e5\u9891\u9053:\u914d\u5bf9\u7801\u586b\u5728\u8fd9\u91cc,\u88ab\u5173\u6389\u6216\u8c03\u6210\u4e0d\u5f39\u51fa\u65f6\u5f15\u5bfc\u9875\u8981\u8bf4\u3002 */
    val pairingChannel: PairingChannelHealth = PairingChannelHealth.Ready,
    /** \u4e09\u4e2a\u4efb\u52a1\u901a\u77e5\u9891\u9053\u73b0\u5728\u7684\u91cd\u8981\u7a0b\u5ea6;\u4e3a\u7a7a\u8868\u793a\u9891\u9053\u8fd8\u6ca1\u5efa\u3002\u901a\u77e5\u9875\u636e\u6b64\u663e\u793a\u3002 */
    val attentionImportance: Int? = null,
    val resultImportance: Int? = null,
    val progressImportance: Int? = null,
    /** \u7cfb\u7edf\u300c\u5f00\u53d1\u8005\u9009\u9879\u300d\u5f00\u7740\u3002 */
    val developerOptions: Boolean = false,
    /** \u7cfb\u7edf\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u5f00\u7740\u3002 */
    val wirelessDebugging: Boolean = false,
    /** \u7cfb\u7edf\u91cc\u6839\u672c\u6ca1\u6709\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u8fd9\u4e00\u9879(\u6ca1\u5e26\u8fd9\u4e2a\u529f\u80fd):\u5f15\u5bfc\u9875\u636e\u6b64\u7ed9\u300c\u6539\u7528\u7535\u8111\u542f\u52a8\u300d\u3002 */
    val wirelessDebuggingMissing: Boolean = false,
    /** \u7cfb\u7edf\u91cc\u6253\u4e0d\u5f00\u300c\u5f00\u53d1\u8005\u9009\u9879\u300d\u9875:\u548c [wirelessDebuggingMissing] \u4e00\u8d77\u6210\u7acb\u65f6,\u8fd9\u4e2a\u73af\u5883\u8bbe\u7f6e\u4e0d\u4e86\u624b\u673a\u64cd\u4f5c\u3002 */
    val developerSettingsMissing: Boolean = false,
    /** \u7cfb\u7edf\u300cUSB \u8c03\u8bd5\u300d\u5f00\u7740:\u5f00\u7740\u65f6 Wi-Fi \u65ad\u5f00\u52a9\u624b\u4e5f\u4e0d\u505c\u3002 */
    val usbDebugging: Boolean = true,
    /** \u7528\u6237\u6253\u5f00\u4e86\u300c\u7528 root \u542f\u52a8\u624b\u673a\u52a9\u624b\u300d\u4e14\u6b64\u523b\u80fd\u7528:\u770b\u95e8\u72d7\u7ecf su \u8d77\u52a9\u624b(\u4e0d\u9760 Wi-Fi \u548c\u65e0\u7ebf\u8c03\u8bd5)\u3002 */
    val rootStart: Boolean = false,
    /** \u7cfb\u7edf\u53ef\u80fd\u62e6\u7740\u4e0d\u8ba9\u6253\u5f00\u65e0\u969c\u788d(\u5b89\u5353 13 \u8d77,\u6ca1\u4ece\u5e94\u7528\u5546\u5e97\u88c5\u7684 App \u8981\u5148\u5141\u8bb8\u53d7\u9650\u5236\u7684\u8bbe\u7f6e)\u3002 */
    val restrictedSettings: Boolean = false,
    /** \u52a9\u624b\u505c\u4e86\u4ee5\u540e\u9760\u4ec0\u4e48\u518d\u8d77\u6765:\u53ea\u7528 USB \u542f\u52a8\u547d\u4ee4\u8d77\u8fc7\u65f6,\u5404\u5904\u90fd\u4e0d\u5f80\u65e0\u7ebf\u8c03\u8bd5\u5f15,\u8bf4\u6e05\u8981\u518d\u8fd0\u884c\u547d\u4ee4\u3002 */
    val helperRestart: HelperRestart = HelperRestart.None,
    /** \u5f00\u673a\u540e\u7528\u6237\u8fd8\u6ca1\u89e3\u9501\u8fc7\u4e00\u6b21([android.os.UserManager.isUserUnlocked] \u4e3a\u5047):\u65e0\u969c\u788d\u670d\u52a1\u8fd9\u65f6\u672c\u6765\u5c31\u7ed1\u4e0d\u4e0a\u3002 */
    val userLocked: Boolean = false,
    /** \u5f53\u524d\u9009\u62e9\u7684\u52a9\u624b\u542f\u52a8\u901a\u9053\u3002 */
    val shellTransport: ShellTransport = ShellTransport.Auto,
    /** Shizuku \u7684\u5b89\u88c5\u3001\u8fd0\u884c\u548c\u6388\u6743\u72b6\u6001\u3002 */
    val shizuku: ShizukuPlatformState = ShizukuPlatformState.Unavailable,
    /** \u65e0\u7ebf\u8c03\u8bd5\u662f\u5426\u5df2\u914d\u5bf9;\u4e3a\u7a7a\u8868\u793a\u6cbf\u7528 [builtinShell]\u3002 */
    val wirelessPaired: Boolean? = null,
    /** \u6b64\u523b\u662f\u5426\u4f18\u5148\u7ecf Shizuku \u542f\u52a8\u52a9\u624b\u3002 */
    val shizukuStart: Boolean = false,
)

fun SystemStatus.notificationOverview() = NotificationOverview.of(
    notificationsAllowed, attentionImportance, resultImportance, progressImportance,
)

sealed interface Problem {
    /** \u5b89\u5353 12 \u4ee5\u4e0b\u672a\u542f\u7528 Orbit \u7684\u624b\u673a\u64cd\u4f5c\u80fd\u529b\u3002 */
    data object SystemTooOld : Problem
    /** \u5185\u7f6e\u52a9\u624b\u6ca1\u5728\u8fd0\u884c(\u6ca1\u8bbe\u7f6e\u3001\u65e0\u7ebf\u8c03\u8bd5\u5173\u7740\u3001\u6b63\u5728\u8fde\u3001\u51fa\u9519)\u3002 */
    data class PhoneHelper(val status: BuiltinShellStatus) : Problem
    /** [userLocked] \u4e3a\u771f\u65f6\u6ca1\u5728\u8fd0\u884c\u662f\u56e0\u4e3a\u5f00\u673a\u540e\u8fd8\u6ca1\u89e3\u9501\u8fc7;[restrictedSettings] \u4e3a\u771f\u65f6\u7cfb\u7edf\u53ef\u80fd\u963b\u6b62\u7ed1\u5b9a\u3002 */
    data class Accessibility(val state: AccessibilityState, val userLocked: Boolean = false, val restrictedSettings: Boolean = false) : Problem
    data object NoModel : Problem
    /** \u4e0d\u6321\u4efb\u52a1,\u53ea\u662f\u770b\u4e0d\u5230\u8fdb\u5ea6\u548c\u300c\u9700\u8981\u4f60\u300d\u63d0\u9192\u3002 */
    data object NotificationsOff : Problem
    /** \u300c\u9700\u8981\u4f60\u5904\u7406\u300d(\u63a5\u7ba1\u3001\u63d0\u95ee\u3001\u786e\u8ba4)\u6216\u300c\u4efb\u52a1\u7ed3\u679c\u300d\u7684\u901a\u77e5\u88ab\u8c03\u4f4e\u4e86,\u4e0d\u5f39\u51fa,\u53ef\u80fd\u770b\u4e0d\u5230;[attention]\u3001[result] \u8bf4\u660e\u662f\u54ea\u4e2a\u3002 */
    data class AttentionLowered(val attention: Boolean, val result: Boolean) : Problem
    /** \u4e0d\u6321\u4efb\u52a1:\u5b89\u5353 12\u300113 \u7684\u865a\u62df\u5c4f\u6ca1\u6709\u72ec\u7acb\u7126\u70b9,\u540e\u53f0\u64cd\u4f5c\u53ef\u80fd\u8ba9\u4e3b\u5c4f\u7684\u8f93\u5165\u7126\u70b9\u77ed\u6682\u4e22\u5931\u3002 */
    data object FocusMayLeak : Problem
}

/** \u5f00\u59cb\u4efb\u52a1\u524d\u7684\u68c0\u67e5;\u754c\u9762\u636e\u6b64\u63d0\u793a,\u4efb\u52a1\u5165\u53e3\u636e\u6b64\u62e6\u4f4f\u3002 */
object Prerequisites {
    /** \u624b\u673a App \u64cd\u4f5c\u7684\u6700\u4f4e\u7248\u672c;\u804a\u5929\u3001\u7f51\u9875\u548c\u6c99\u7bb1\u4e0d\u9700\u8981\u8fd9\u9879\u80fd\u529b\u3002 */
    const val MIN_SDK = 31
    /** \u5b89\u5353 14 \u8d77\u865a\u62df\u5c4f\u80fd\u6709\u81ea\u5df1\u7684\u7126\u70b9,\u4e0d\u518d\u5f71\u54cd\u4e3b\u5c4f\u3002 */
    const val OWN_FOCUS_SDK = 34
    private fun isWarning(p: Problem) = p == Problem.NotificationsOff || p == Problem.FocusMayLeak || p is Problem.AttentionLowered

    data class Check(val problems: List<Problem>) {
        /** \u6321\u4f4f\u4efb\u52a1\u7684\u95ee\u9898\u3002\u624b\u673a\u64cd\u4f5c\u7684\u7cfb\u7edf\u7248\u672c\u3001\u5185\u7f6e\u52a9\u624b\u3001\u65e0\u969c\u788d\u53ea\u5728\u64cd\u4f5c\u624b\u673a App \u65f6\u9700\u8981\u3002 */
        val blockers: List<Problem> get() = problems.filter { !isWarning(it) && !phoneOnly(it) }
        val canStartTask: Boolean get() = blockers.isEmpty()
        /** \u80fd\u64cd\u4f5c\u624b\u673a App\u3002 */
        val phoneReady: Boolean get() = problems.none(::phoneOnly)
    }

    private fun phoneOnly(p: Problem) = p is Problem.SystemTooOld || p is Problem.PhoneHelper || p is Problem.Accessibility

    fun check(status: SystemStatus, hasMainModel: Boolean): Check = Check(
        buildList {
            if (status.sdkInt < MIN_SDK) add(Problem.SystemTooOld)
            // \u5b89\u5353 12 \u4ee5\u4e0b\u624b\u673a\u529f\u80fd\u4e0d\u53ef\u7528,\u5df2\u7531 SystemTooOld \u8bf4\u660e
            if (status.sdkInt >= MIN_SDK && status.builtinShell != BuiltinShellStatus.Running) {
                add(Problem.PhoneHelper(status.builtinShell))
            }
            if (status.sdkInt >= MIN_SDK && status.accessibility != AccessibilityState.On) {
                add(Problem.Accessibility(status.accessibility, status.userLocked, status.restrictedSettings))
            }
            if (!hasMainModel) add(Problem.NoModel)
            if (!status.notificationsAllowed) add(Problem.NotificationsOff)
            else if (status.attentionLowered || status.resultLowered) add(Problem.AttentionLowered(status.attentionLowered, status.resultLowered))
            if (status.sdkInt in MIN_SDK until OWN_FOCUS_SDK) add(Problem.FocusMayLeak)
        },
    )
}
