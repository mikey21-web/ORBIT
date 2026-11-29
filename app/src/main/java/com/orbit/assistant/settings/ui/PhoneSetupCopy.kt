package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.device.shell.BuiltinShellFailure
import com.orbit.assistant.core.device.shell.RootGrant
import com.orbit.assistant.core.device.shell.BuiltinShellFix
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.core.device.shell.SetupStep
import com.orbit.assistant.core.device.shell.SetupSuspect
import com.orbit.assistant.ui.components.ValueTone

/**
 * \u300c\u624b\u673a\u64cd\u4f5c\u300d\u5f15\u5bfc\u3001\u8bbe\u7f6e\u9875\u548c\u901a\u77e5\u4e0a\u7684\u6587\u5b57(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002
 * \u7528\u5927\u767d\u8bdd:\u53ea\u51fa\u73b0\u624b\u673a\u8bbe\u7f6e\u91cc\u672c\u6765\u5c31\u6709\u7684\u8bcd(\u5f00\u53d1\u8005\u9009\u9879\u3001USB \u8c03\u8bd5\u3001\u65e0\u7ebf\u8c03\u8bd5\u3001\u914d\u5bf9\u7801),\u4e0d\u8bf4 adb\u3001\u7aef\u53e3\u3001shell \u8fd9\u7c7b\u8bf4\u6cd5;
 * \u4f8b\u5916\u662f\u8fde\u4e0d\u4e0a\u65f6\u8bf7\u7528\u6237\u7167\u7740\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u9875\u9762\u586b\u7aef\u53e3\u7684\u90a3\u51e0\u53e5\u3002
 */
object PhoneSetupCopy {
    val TITLE: String get() = tr(R.string.phone_title)
    val INTRO: String get() = tr(R.string.phone_intro)
    val DIAGNOSTICS: String get() = tr(R.string.diagnostics_copy)
    val LATER: String get() = tr(R.string.phone_later)
    /** \u5f15\u5bfc\u9875\u9876\u680f\u4e0a\u7684\u77ed\u6807\u9898\u3002 */
    val BAR_TITLE: String get() = tr(R.string.phone_bar_title)
    val SKIP_NOTE: String get() = tr(R.string.phone_skip_note)
    /** \u8fd9\u4e2a\u73af\u5883\u8bbe\u7f6e\u4e0d\u4e86\u624b\u673a\u64cd\u4f5c(\u89c1 [com.orbit.assistant.core.device.shell.PhoneSetupFlow.unavailable]):\u4e00\u53e5\u7ed3\u8bba,\u4e00\u53e5\u539f\u56e0\u3002 */
    val UNAVAILABLE: String get() = tr(R.string.phone_unavailable)
    val UNAVAILABLE_REASON: String get() = tr(R.string.phone_unavailable_reason)

    /** [brief] \u662f\u6e05\u5355\u91cc\u6ca1\u8f6e\u5230\u3001\u6216\u5df2\u505a\u5b8c\u65f6\u90a3\u4e00\u884c\u7684\u77ed\u8bf4\u660e;\u8f6e\u5230\u65f6\u663e\u793a\u5b8c\u6574\u7684 [body]\u3002 */
    data class StepCopy(val title: String, val body: String, val action: String?, val done: String, val brief: String)

    fun step(s: SetupStep): StepCopy = when (s) {
        SetupStep.DeveloperOptions -> StepCopy(
            tr(R.string.phone_step_dev),
            tr(R.string.phone_step_dev_body),
            tr(R.string.phone_step_dev_action), tr(R.string.phone_done_on), tr(R.string.phone_step_dev_brief),
        )
        SetupStep.UsbDebugging -> StepCopy(
            tr(R.string.phone_step_usb),
            tr(R.string.phone_step_usb_body),
            tr(R.string.phone_open_dev_options), tr(R.string.phone_done_on), tr(R.string.phone_step_usb_brief),
        )
        SetupStep.Accessibility -> StepCopy(
            tr(R.string.phone_step_a11y),
            tr(R.string.phone_step_a11y_body),
            tr(R.string.phone_step_a11y_action), tr(R.string.phone_done_on), tr(R.string.phone_step_a11y_brief),
        )
        SetupStep.WirelessDebugging -> StepCopy(
            tr(R.string.phone_step_wireless),
            tr(R.string.phone_step_wireless_body),
            tr(R.string.phone_open_dev_options), tr(R.string.phone_done_on), tr(R.string.phone_step_wireless_brief),
        )
        SetupStep.PairingCode -> StepCopy(
            tr(R.string.phone_step_pair),
            tr(R.string.phone_step_pair_body),
            tr(R.string.phone_step_pair_action), tr(R.string.phone_paired), tr(R.string.phone_step_pair_brief),
        )
        SetupStep.Connect -> StepCopy(
            tr(R.string.phone_step_connect),
            tr(R.string.phone_step_connect_body),
            null, tr(R.string.phone_connected), tr(R.string.phone_step_connect_brief),
        )
    }

    val ACCESSIBILITY_SKIP: String get() = tr(R.string.phone_a11y_skip)
    val ACCESSIBILITY_SKIPPED: String get() = tr(R.string.phone_a11y_skipped)
    /** \u7cfb\u7edf\u62e6\u7740\u4e0d\u8ba9\u6253\u5f00\u65e0\u969c\u788d\u65f6(\u6ca1\u4ece\u5e94\u7528\u5546\u5e97\u88c5\u7684 App \u5e38\u89c1)\u7684\u53bb\u5904\u3002 */
    val APP_INFO: String get() = tr(R.string.phone_app_info)

    /** \u914d\u5bf9\u4e00\u6b65:\u65e0\u969c\u788d\u5f00\u7740\u65f6 Orbit \u81ea\u5df1\u8bfb\u7801\u3002 */
    val AUTO_READ_HINT: String get() = tr(R.string.phone_auto_read)
    /** \u8bfb\u4e0d\u5230\u65f6\u7684\u9000\u8def:\u586b\u7801\u901a\u77e5\u4e00\u5f00\u59cb\u5c31\u9759\u9759\u653e\u5728\u901a\u77e5\u680f\u91cc\u3002 */
    val AUTO_READ_FALLBACK: String get() = tr(R.string.phone_auto_read_fallback, NOTIFY_ENTER_TITLE)
    /** \u65e0\u969c\u788d\u6ca1\u5f00\u65f6\u7684\u4e09\u6b65\u56fe\u793a:\u70b9\u7cfb\u7edf\u7684\u914d\u5bf9\u6309\u94ae\u3001\u770b\u9876\u90e8\u5f39\u51fa\u7684\u901a\u77e5\u3001\u5728\u901a\u77e5\u91cc\u586b\u7801\u3002 */
    val NOTIFY_GUIDE: List<String> get() = listOf(
        tr(R.string.phone_guide_1), tr(R.string.phone_guide_2), tr(R.string.phone_guide_3, NOTIFY_ACTION),
    )

    /** \u8bfb\u5f00\u5173\u7684\u51e0\u6b65\u7684\u515c\u5e95:\u6709\u7684\u624b\u673a\u8bfb\u4e0d\u5230\u6216\u8bfb\u4e0d\u51c6,\u7528\u6237\u786e\u8ba4\u6253\u5f00\u4e86\u5c31\u5f80\u4e0b\u8d70\u3002 */
    val TURNED_ON_NEXT: String get() = tr(R.string.phone_turned_on_next)
    /** \u70b9\u56de\u524d\u9762\u67d0\u4e00\u6b65\u91cd\u505a\u65f6,\u4e0d\u6539\u4e86\u5c31\u56de\u53bb\u3002 */
    val REVISIT_BACK: String get() = tr(R.string.phone_revisit_back)
    val REVISIT_NOTE: String get() = tr(R.string.phone_revisit_note)

    /** \u914d\u5bf9\u3001\u8fde\u63a5\u6ca1\u6210\u529f\u65f6,\u6700\u53ef\u80fd\u8981\u56de\u53bb\u91cd\u505a\u7684\u90a3\u4e00\u6b65\u600e\u4e48\u8bf4\u3002 */
    fun suspect(s: SetupSuspect): String = when {
        s.step == SetupStep.DeveloperOptions -> tr(R.string.phone_suspect_dev)
        s.unreadable -> tr(R.string.phone_suspect_wireless_unreadable)
        else -> tr(R.string.phone_suspect_wireless_off)
    }

    fun goBackTo(s: SetupStep): String = tr(R.string.phone_suspect_go_back, step(s).title)
    val PORT_FOUND: String get() = tr(R.string.phone_port_found)
    val NEED_NOTIFICATIONS: String get() = tr(R.string.phone_need_notif)
    val ALLOW_NOTIFICATIONS: String get() = tr(R.string.explain_notif)
    /** \u300c\u914d\u5bf9\u300d\u901a\u77e5\u88ab\u5173\u6389:\u914d\u5bf9\u7801\u586b\u4e0d\u4e86,\u5148\u6253\u5f00\u5b83\u3002 */
    val PAIRING_CHANNEL_OFF: String get() = tr(R.string.phone_pairing_channel_off, CHANNEL_NAME)
    val OPEN_PAIRING_CHANNEL: String get() = tr(R.string.phone_open_pairing_channel, CHANNEL_NAME)
    /** \u300c\u914d\u5bf9\u300d\u901a\u77e5\u88ab\u7528\u6237\u8c03\u6210\u4e0d\u5f39\u51fa:\u8fd8\u80fd\u4e0b\u62c9\u53bb\u586b,\u53ea\u63d0\u9192\u4e00\u53e5\u5e76\u7ed9\u5165\u53e3\u3002 */
    val PAIRING_LOWERED: String get() = tr(R.string.phone_pairing_lowered, CHANNEL_NAME)
    /** \u901a\u77e5\u5141\u8bb8\u4e86,\u4f46\u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u300c\u4efb\u52a1\u7ed3\u679c\u300d\u88ab\u8c03\u6210\u4e0d\u5f39\u51fa:\u4e0d\u6321\u540e\u9762\u7684\u6b65\u9aa4,\u4f46\u8981\u8bf4\u6e05\u695a\u3002 */
    val HEADS_UP_LOWERED: String get() = tr(R.string.phone_heads_up_lowered)
    val OPEN_HEADS_UP: String get() = tr(R.string.heads_up_action)
    val MANUAL_TOGGLE: String get() = tr(R.string.phone_manual_toggle)
    val MANUAL_HINT: String get() = tr(R.string.phone_manual_hint)
    val CODE_LABEL: String get() = tr(R.string.phone_code_label)
    val PORT_LABEL: String get() = tr(R.string.phone_port_label)
    val PORT_HINT: String get() = tr(R.string.phone_port_hint)
    val SUBMIT: String get() = tr(R.string.phone_submit)
    val CODE_INVALID: String get() = tr(R.string.phone_code_invalid)
    val PORT_INVALID: String get() = tr(R.string.phone_port_invalid)

    val WORKING: String get() = tr(R.string.phone_working)
    /** \u524d\u9762\u51e0\u79cd\u529e\u6cd5\u90fd\u6ca1\u627e\u5230\u7aef\u53e3,\u6b63\u5728\u626b\u672c\u673a\u3002 */
    val SCANNING_PORTS: String get() = tr(R.string.phone_scanning_ports)
    /** \u8fde\u63a5\u6ca1\u6210\u529f\u65f6\u8ba9\u7528\u6237\u81ea\u5df1\u586b\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u9875\u9762\u4e0a\u7684\u7aef\u53e3\u3002 */
    val CONNECT_PORT_LABEL: String get() = tr(R.string.phone_connect_port_label)
    val CONNECT_PORT_HINT: String get() = tr(R.string.phone_connect_port_hint)
    val CONNECT_PORT_SUBMIT: String get() = tr(R.string.phone_connect_port_submit)
    val SUCCESS_LINE: String get() = tr(R.string.phone_success)
    /** \u6210\u529f\u9875\u5e95\u90e8\u7684\u63d0\u9192:\u624b\u673a\u91cd\u542f\u540e\u600e\u4e48\u8ba9\u52a9\u624b\u56de\u6765,\u770b\u5b83\u4e0a\u6b21\u662f\u600e\u4e48\u8d77\u7684\u3002 */
    fun successNote(restart: HelperRestart): String = when (restart) {
        HelperRestart.UsbCommand -> tr(R.string.phone_success_note_usb)
        HelperRestart.Shizuku -> tr(R.string.phone_success_note_shizuku)
        HelperRestart.Wireless, HelperRestart.None -> tr(R.string.phone_success_note)
    }
    /** \u9996\u6b21\u4e0a\u624b\u6700\u540e\u4e00\u6b65\u6210\u529f\u540e\u7684\u5e95\u90e8\u6309\u94ae;\u4ece\u8bbe\u7f6e\u8fdb\u6765\u7684\u662f [SUCCESS_DONE]\u3002 */
    val START_USING: String get() = tr(R.string.phone_start_using)
    val SUCCESS_DONE: String get() = tr(R.string.done)

    /** \u53e6\u4e00\u6761\u8def:\u7528\u7535\u8111\u7ecf USB \u6570\u636e\u7ebf\u8d77\u52a9\u624b(\u547d\u4ee4\u672c\u8eab\u4e0d\u7ffb\u8bd1)\u3002\u53ea\u5728\u9700\u8981\u65f6\u51fa\u73b0;[USB_ASK] \u662f\u65e0\u7ebf\u8c03\u8bd5\u4e00\u6b65\u91cc\u8ba9\u7528\u6237\u81ea\u5df1\u53eb\u51fa\u5b83\u7684\u90a3\u4e00\u884c\u3002 */
    val USB_ASK: String get() = tr(R.string.phone_usb_ask)
    val USB_TITLE: String get() = tr(R.string.phone_usb_title)
    val USB_BODY: String get() = tr(R.string.phone_usb_body)
    val USB_COPY: String get() = tr(R.string.phone_usb_copy)
    val USB_COPIED: String get() = tr(R.string.phone_usb_copied)

    /** \u300c\u6539\u7528\u7535\u8111\u542f\u52a8\u300d\u5361\u7247\u7684\u6807\u9898\u548c\u8bf4\u660e:\u52a9\u624b\u672c\u6765\u5c31\u662f\u7528\u8fd9\u6761\u547d\u4ee4\u8d77\u7684,\u5c31\u8bf4\u518d\u8fd0\u884c\u4e00\u6b21,\u4e0d\u8bf4\u300c\u6253\u4e0d\u5f00\u65e0\u7ebf\u8c03\u8bd5\u300d\u3002 */
    fun usbCard(restart: HelperRestart): Pair<String, String> =
        if (restart == HelperRestart.UsbCommand) tr(R.string.phone_usb_again_title) to tr(R.string.phone_usb_again_body)
        else USB_TITLE to USB_BODY

    data class FailureCopy(val title: String, val body: String)

    fun failure(f: BuiltinShellFailure): FailureCopy = when (f) {
        BuiltinShellFailure.WrongCode -> FailureCopy(
            tr(R.string.fail_wrong_code),
            tr(R.string.fail_wrong_code_body),
        )
        BuiltinShellFailure.PairingWindowClosed -> FailureCopy(
            tr(R.string.fail_window_closed),
            tr(R.string.fail_window_closed_body),
        )
        BuiltinShellFailure.NoWifi -> FailureCopy(
            tr(R.string.fail_no_wifi),
            tr(R.string.fail_no_wifi_body),
        )
        BuiltinShellFailure.WifiNotAllowed -> FailureCopy(
            tr(R.string.fail_wifi_not_allowed),
            tr(R.string.fail_wifi_not_allowed_body),
        )
        BuiltinShellFailure.ConnectFailed -> FailureCopy(
            tr(R.string.fail_connect),
            tr(R.string.fail_connect_body),
        )
        BuiltinShellFailure.NotLocal -> FailureCopy(
            tr(R.string.fail_not_local),
            tr(R.string.fail_not_local_body),
        )
        BuiltinShellFailure.AuthorizationRevoked -> FailureCopy(
            tr(R.string.fail_revoked),
            tr(R.string.fail_revoked_body),
        )
        BuiltinShellFailure.KeyUnreadable -> FailureCopy(
            tr(R.string.fail_key_unreadable),
            tr(R.string.fail_key_unreadable_body),
        )
        BuiltinShellFailure.HelperStartFailed -> FailureCopy(
            tr(R.string.fail_helper),
            tr(R.string.fail_helper_body),
        )
        BuiltinShellFailure.UsbHelperStopped -> FailureCopy(
            tr(R.string.fail_usb_stopped),
            tr(R.string.fail_usb_stopped_body),
        )
        BuiltinShellFailure.RootDenied -> FailureCopy(
            tr(R.string.fail_root_denied),
            tr(R.string.fail_root_denied_body),
        )
        BuiltinShellFailure.RootNoAnswer -> FailureCopy(
            tr(R.string.fail_root_no_answer),
            tr(R.string.fail_root_no_answer_body),
        )
        BuiltinShellFailure.RootUnavailable -> FailureCopy(
            tr(R.string.fail_root_gone),
            tr(R.string.fail_root_gone_body),
        )
        BuiltinShellFailure.RootNoShellUid -> FailureCopy(
            tr(R.string.fail_root_no_shell),
            tr(R.string.fail_root_no_shell_body),
        )
        BuiltinShellFailure.ShizukuNotInstalled -> FailureCopy(
            tr(R.string.fail_shizuku_not_installed),
            tr(R.string.fail_shizuku_not_installed_body),
        )
        BuiltinShellFailure.ShizukuNotRunning -> FailureCopy(
            tr(R.string.fail_shizuku_not_running),
            tr(R.string.fail_shizuku_not_running_body),
        )
        BuiltinShellFailure.ShizukuPermissionNeeded -> FailureCopy(
            tr(R.string.fail_shizuku_permission),
            tr(R.string.fail_shizuku_permission_body),
        )
        BuiltinShellFailure.ShizukuBindFailed -> FailureCopy(
            tr(R.string.fail_shizuku_bind_failed),
            tr(R.string.fail_shizuku_bind_failed_body),
        )
        BuiltinShellFailure.Unknown -> FailureCopy(
            tr(R.string.fail_unknown),
            tr(R.string.fail_unknown_body),
        )
    }

    fun fixLabel(fix: BuiltinShellFix): String = when (fix) {
        BuiltinShellFix.Retry -> tr(R.string.retry)
        BuiltinShellFix.RePair -> tr(R.string.phone_repair)
        BuiltinShellFix.OpenWifi -> tr(R.string.phone_open_wifi)
        BuiltinShellFix.OpenWirelessDebugging -> tr(R.string.phone_open_wireless)
        BuiltinShellFix.RunUsbCommand -> USB_COPY
    }

    // ---------- \u8bbe\u7f6e\u9875 ----------

    val RECONNECT: String get() = tr(R.string.phone_reconnect)

    /** \u5df2\u914d\u5bf9\u3001\u53ea\u662f\u6ca1\u8fde\u4e0a\u6216\u52a9\u624b\u6389\u4e86:\u70b9\u4e00\u4e0b\u7528\u5df2\u914d\u5bf9\u7684\u94a5\u5319\u518d\u8fde\u4e00\u6b21\u5c31\u884c,\u4e0d\u5fc5\u56de\u5f15\u5bfc\u9875\u3002 */
    fun canReconnect(s: BuiltinShellStatus): Boolean =
        s is BuiltinShellStatus.Failed &&
            s.fix == BuiltinShellFix.Retry &&
            s.reason != BuiltinShellFailure.ShizukuNotInstalled &&
            s.reason != BuiltinShellFailure.ShizukuPermissionNeeded

    val ROW_TITLE: String get() = tr(R.string.settings_phone_ops)
    val ROW_SUBTITLE: String get() = tr(R.string.phone_row_sub)

    /** \u8bbe\u7f6e › \u624b\u673a\u64cd\u4f5c\u9875\u5e95\u90e8\u7684\u5b8c\u6574\u8bf4\u660e:\u53ea\u7528 USB \u542f\u52a8\u547d\u4ee4\u8d77\u8fc7\u52a9\u624b\u65f6,\u8bf4\u91cd\u542f\u540e\u8981\u518d\u8fd0\u884c\u547d\u4ee4,\u4e0d\u8bf4\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5\u3002 */
    fun usageNote(restart: HelperRestart): String = when (restart) {
        HelperRestart.UsbCommand -> tr(R.string.phone_usage_note_usb)
        HelperRestart.Shizuku -> tr(R.string.phone_usage_note_shizuku)
        HelperRestart.Wireless, HelperRestart.None -> tr(R.string.phone_usage_note)
    }

    /** \u4e0a\u9762\u90a3\u6761\u8bf4\u660e\u7684\u6458\u8981,\u5e38\u9a7b\u4e00\u884c;\u5168\u6587\u6536\u8fdb\u300c\u8be6\u60c5\u300d\u3002 */
    fun usageSummary(restart: HelperRestart): String =
        if (restart == HelperRestart.UsbCommand) tr(R.string.phone_usage_summary_usb) else tr(R.string.phone_usage_summary)

    fun statusValue(s: BuiltinShellStatus): Pair<String, ValueTone> = when (s) {
        BuiltinShellStatus.Running -> tr(R.string.sandbox_ready) to ValueTone.Ok
        BuiltinShellStatus.NotPaired -> tr(R.string.settings_not_set) to ValueTone.Bad
        BuiltinShellStatus.WirelessDebuggingOff -> tr(R.string.phone_wireless_off) to ValueTone.Bad
        BuiltinShellStatus.Connecting -> tr(R.string.phone_connecting) to ValueTone.Plain
        // Orbit \u6682\u505c\u7740:\u4e0d\u662f\u6545\u969c,\u7528\u6237\u4eb2\u624b\u505c\u7684\u3002
        BuiltinShellStatus.Paused -> tr(R.string.pause_helper_paused) to ValueTone.Plain
        is BuiltinShellStatus.Failed -> tr(R.string.phone_error) to ValueTone.Bad
    }

    /**
     * \u300c\u9ad8\u7ea7\u300d\u91cc\u72b6\u6001\u90a3\u4e00\u884c\u7684\u8bf4\u660e\u3002[usbDebugging] \u5173\u7740\u65f6,\u5728\u8fd0\u884c\u4e5f\u63d0\u9192\u4e00\u53e5:\u65ad\u4e86 Wi-Fi \u5c31\u4f1a\u505c(\u7ecf root \u6216 Shizuku \u8d77\u7684\u4e0d\u9760 Wi-Fi,\u4e0d\u63d0\u9192)\u3002
     * [rootStart]:\u770b\u95e8\u72d7\u7ecf su \u8d77\u52a9\u624b(\u7528\u6237\u6253\u5f00\u4e86\u300c\u7528 root \u542f\u52a8\u300d\u4e14\u80fd\u7528),\u6b63\u5728\u8fde\u63a5\u65f6\u8bf4\u6b63\u5728\u7528 root \u542f\u52a8\u3002
     * [shizukuStart]:\u6b64\u523b\u4f18\u5148\u7ecf Shizuku \u8d77\u52a9\u624b\u3002
     */
    fun statusLine(
        s: BuiltinShellStatus,
        usbDebugging: Boolean = true,
        rootStart: Boolean = false,
        shizukuStart: Boolean = false,
    ): String = when (s) {
        BuiltinShellStatus.Running -> when {
            shizukuStart -> SHIZUKU_RUNNING_LINE
            usbDebugging || rootStart -> tr(R.string.phone_line_running)
            else -> tr(R.string.phone_line_running_no_usb)
        }
        BuiltinShellStatus.NotPaired -> tr(R.string.phone_line_not_paired)
        BuiltinShellStatus.WirelessDebuggingOff -> tr(R.string.phone_line_wireless_off)
        BuiltinShellStatus.Connecting -> when {
            shizukuStart -> SHIZUKU_STARTING_LINE
            rootStart -> ROOT_STARTING_LINE
            else -> tr(R.string.phone_connecting)
        }
        // Orbit \u6682\u505c\u7740:\u8bf4\u6e05\u662f\u7528\u6237\u4eb2\u624b\u505c\u7684\u3001\u505c\u4e86\u4ec0\u4e48\u3002
        BuiltinShellStatus.Paused -> tr(R.string.pause_paused_body)
        is BuiltinShellStatus.Failed -> when (s.reason) {
            BuiltinShellFailure.NoWifi -> NO_WIFI_LINE
            BuiltinShellFailure.WifiNotAllowed -> tr(R.string.phone_line_joined, failure(s.reason).title, WIFI_NOT_ALLOWED_LINE)
            // \u505c\u4e86\u8981\u7528\u6237\u52a8\u624b:\u76f4\u63a5\u8bf4\u600e\u4e48\u518d\u8d77
            BuiltinShellFailure.UsbHelperStopped, in ROOT_FAILURES, in SHIZUKU_FAILURES -> failure(s.reason).body
            else -> failure(s.reason).title
        }
    }

    val NO_WIFI_LINE: String get() = tr(R.string.phone_no_wifi_line)
    val ROOT_STARTING_LINE: String get() = tr(R.string.phone_root_line_starting)
    val SHIZUKU_STARTING_LINE: String get() = tr(R.string.phone_shizuku_line_starting)
    val SHIZUKU_RUNNING_LINE: String get() = tr(R.string.phone_shizuku_line_running)

    /** \u300c\u7528 root \u542f\u52a8\u300d\u7528\u4e0d\u4e86\u7684\u51e0\u79cd\u539f\u56e0:\u72b6\u6001\u884c\u3001\u6a2a\u5e45\u90fd\u76f4\u63a5\u8bf4\u4e3a\u4ec0\u4e48\u3001\u600e\u4e48\u529e\u3002 */
    val ROOT_FAILURES = setOf(
        BuiltinShellFailure.RootDenied, BuiltinShellFailure.RootNoAnswer, BuiltinShellFailure.RootUnavailable, BuiltinShellFailure.RootNoShellUid,
    )

    val SHIZUKU_FAILURES = setOf(
        BuiltinShellFailure.ShizukuNotInstalled,
        BuiltinShellFailure.ShizukuNotRunning,
        BuiltinShellFailure.ShizukuPermissionNeeded,
        BuiltinShellFailure.ShizukuBindFailed,
    )

    // ---------- root ----------

    val ROOT_GROUP: String get() = tr(R.string.phone_root_group)
    val ROOT_STATUS_TITLE: String get() = tr(R.string.phone_root_status)
    val ROOT_AVAILABLE: String get() = tr(R.string.phone_root_available)
    val ROOT_AUTO: String get() = tr(R.string.phone_root_auto)
    val ROOT_START: String get() = tr(R.string.phone_root_start)
    val ROOT_COMMANDS_GROUP: String get() = tr(R.string.phone_root_commands_group)
    val ROOT_COMMANDS: String get() = tr(R.string.phone_root_commands)
    val ROOT_COMMANDS_TITLE: String get() = tr(R.string.phone_root_commands_title)
    val ROOT_COMMANDS_WARNING: String get() = tr(R.string.phone_root_commands_warning)
    val ROOT_COMMANDS_CONFIRM: String get() = tr(R.string.phone_root_commands_confirm)
    val ROOT_NOTE: String get() = tr(R.string.phone_root_note)
    val ROOT_COMMANDS_NOTE: String get() = tr(R.string.phone_root_commands_note)
    val ROOT_PENDING: String get() = tr(R.string.phone_root_pending)

    /** \u9ad8\u7ea7\u4e0e\u5176\u4ed6\u91cc\u7684 Root \u5165\u53e3:\u52a9\u624b\u81ea\u52a8\u542f\u52a8\u662f\u4e00\u9879\u80fd\u529b,\u547d\u4ee4\u5f00\u5173\u72b6\u6001\u5355\u72ec\u8bf4\u660e\u3002 */
    fun rootEntryLine(commands: Boolean): String =
        tr(if (commands) R.string.phone_root_entry_on else R.string.phone_root_entry_off)

    /** Root \u72b6\u6001\u5361\u53ea\u8bf4\u80fd\u529b\u548c\u52a9\u624b\u6388\u6743;\u5931\u8d25\u540e\u7684\u91cd\u8bd5\u52a8\u4f5c\u653e\u5728\u4e0b\u9762\u53ef\u70b9\u7684\u52a9\u624b\u884c,\u4e0d\u5728\u8fd9\u91cc\u5199\u300c\u70b9\u8fd9\u91cc\u300d\u3002 */
    fun rootStatusLine(grant: RootGrant): String =
        tr(if (grant == RootGrant.Granted) R.string.phone_root_authorized else R.string.phone_root_unauthorized)

    /** \u81ea\u52a8\u542f\u52a8\u90a3\u4e00\u884c:\u672a\u6388\u6743\u65f6\u8bf4\u660e\u70b9\u8fd9\u91cc\u6388\u6743,\u6388\u6743\u540e\u8bf4\u660e\u81ea\u52a8\u6062\u590d,\u5931\u8d25\u65f6\u8bf4\u660e\u5982\u4f55\u91cd\u8bd5\u3002 */
    fun rootStartLine(grant: RootGrant): String = when (grant) {
        RootGrant.Pending -> ROOT_PENDING
        RootGrant.Denied -> tr(R.string.phone_root_denied_sub)
        RootGrant.NoAnswer -> tr(R.string.phone_root_no_answer_sub)
        RootGrant.NoShellUid -> tr(R.string.phone_root_no_shell_sub)
        RootGrant.Unknown -> tr(R.string.phone_root_authorize)
        RootGrant.Granted -> tr(R.string.phone_root_start_sub)
    }

    /** \u300c\u5141\u8bb8 Orbit \u6267\u884c root \u547d\u4ee4\u300d\u90a3\u4e00\u884c\u4e0b\u9762\u7684\u8bf4\u660e\u3002 */
    fun rootCommandsLine(on: Boolean, grant: RootGrant): String = when {
        grant == RootGrant.Pending -> ROOT_PENDING
        !on && (grant == RootGrant.Denied || grant == RootGrant.NoAnswer) -> tr(R.string.phone_root_commands_denied)
        on -> tr(R.string.phone_root_commands_on)
        else -> tr(R.string.phone_root_commands_sub)
    }
    val WIFI_NOT_ALLOWED_LINE: String get() = tr(R.string.phone_wifi_not_allowed_line)

    val REPAIR: String get() = tr(R.string.phone_repair)
    val REPAIR_SUBTITLE: String get() = tr(R.string.phone_repair_sub)
    val UNPAIR: String get() = tr(R.string.phone_unpair)
    val UNPAIR_SUBTITLE: String get() = tr(R.string.phone_unpair_sub)
    val UNPAIR_TITLE: String get() = tr(R.string.phone_unpair_title)
    val UNPAIR_BODY: String get() = tr(R.string.phone_unpair_body)
    val UNPAIR_CONFIRM: String get() = tr(R.string.phone_unpair_confirm)

    // ---------- \u5bf9\u8bdd\u9875(\u624b\u673a\u64cd\u4f5c\u4e0d\u53ef\u7528\u65f6) ----------

    val DEGRADED_LINE: String get() = tr(R.string.phone_degraded)
    val DEGRADED_ACTION: String get() = tr(R.string.chat_go_settings)

    // ---------- \u901a\u77e5 ----------

    val CHANNEL_NAME: String get() = tr(R.string.phone_channel)
    val NOTIFY_ENTER_TITLE: String get() = tr(R.string.phone_notify_enter_title)
    val NOTIFY_ENTER_TEXT: String get() = tr(R.string.phone_notify_enter_text)
    val NOTIFY_WINDOW_FOUND: String get() = tr(R.string.phone_notify_window_found)
    /** \u586b\u7684\u4e0d\u662f 6 \u4f4d\u6570\u5b57:\u5f53\u573a\u5728\u901a\u77e5\u91cc\u8bf4,\u4e0d\u53bb\u8bd5\u3002 */
    val NOTIFY_CODE_INVALID: String get() = tr(R.string.phone_notify_code_invalid)

    /** \u914d\u5bf9\u9636\u6bb5\u6ca1\u6210\u529f\u65f6\u901a\u77e5\u91cc\u600e\u4e48\u8bf4:\u7801\u4e0d\u5bf9\u3001\u8fc7\u671f\u3001\u7a97\u53e3\u5173\u4e86\u90fd\u8981\u53bb\u62ff\u65b0\u7801\u518d\u586b\u3002 */
    fun notifyRetry(f: BuiltinShellFailure): String = when (f) {
        BuiltinShellFailure.WrongCode -> tr(R.string.phone_notify_retry_code)
        BuiltinShellFailure.PairingWindowClosed -> tr(R.string.phone_notify_retry_window)
        else -> failure(f).title
    }
    val NOTIFY_ACTION: String get() = tr(R.string.phone_notify_action)
    val NOTIFY_INPUT_LABEL: String get() = tr(R.string.phone_notify_input)
    val NOTIFY_WORKING: String get() = tr(R.string.phone_notify_working)
    val NOTIFY_DONE_TITLE: String get() = tr(R.string.phone_notify_done_title)
    val NOTIFY_DONE_TEXT: String get() = tr(R.string.phone_notify_done_text)
    val NOTIFY_PROBLEM_TEXT: String get() = tr(R.string.phone_notify_problem)
}
