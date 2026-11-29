package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.core.agent.GoalChecklist
import com.orbit.assistant.core.agent.RunProgress
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.ChannelLevel
import com.orbit.assistant.settings.ChannelRow
import com.orbit.assistant.settings.NotificationSummary
import com.orbit.assistant.settings.Problem
import com.orbit.assistant.core.device.shell.BuiltinShellFailure
import com.orbit.assistant.core.device.shell.BuiltinShellFix
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.ui.components.ValueTone

/** \u8bbe\u7f6e\u9875\u80fd\u76f4\u63a5\u505a\u7684\u4fee\u590d\u52a8\u4f5c\u3002 */
enum class Fix {
    OpenAccessibility, AllowNotifications, AddModel,
    /** \u76f4\u63a5\u6253\u5f00\u300c\u9700\u8981\u4f60\u5904\u7406\u300d/\u300c\u4efb\u52a1\u7ed3\u679c\u300d/\u300c\u4efb\u52a1\u8fdb\u5ea6\u300d\u9891\u9053\u7684\u8bbe\u7f6e\u9875,\u6253\u5f00\u300c\u5728\u5c4f\u5e55\u4e0a\u5f39\u51fa\u300d;\u6253\u4e0d\u5f00\u9000\u56de\u5e94\u7528\u901a\u77e5\u603b\u9875\u3002 */
    OpenAttentionChannel, OpenResultChannel, OpenProgressChannel,
    OpenLiveTaskSettings,
    /** \u300c\u914d\u5bf9\u300d\u901a\u77e5\u9891\u9053\u7684\u8bbe\u7f6e\u9875:\u914d\u5bf9\u7801\u8981\u586b\u5728\u8fd9\u7c7b\u901a\u77e5\u91cc\u3002 */
    OpenPairingChannel,
    /** \u672c App \u7684\u300c\u5e94\u7528\u4fe1\u606f\u300d\u9875:\u7cfb\u7edf\u62e6\u7740\u4e0d\u8ba9\u5f00\u65e0\u969c\u788d\u65f6,\u5728\u8fd9\u91cc\u5141\u8bb8\u53d7\u9650\u5236\u7684\u8bbe\u7f6e\u3002 */
    OpenAppInfo,
    // \u5185\u7f6e\u52a9\u624b
    OpenPhoneSetup, RepairPhoneHelper, RetryPhoneHelper, UnpairPhoneHelper, OpenPhoneOps,
    OpenAboutPhone, OpenDeveloperOptions, OpenUsbDebugging, OpenWirelessDebugging, OpenWifi,
    /** \u6253\u5f00\u8bbe\u7f6e\u9875(\u300c\u6682\u505c Orbit\u300d\u5728\u8bbe\u7f6e\u9996\u9875\u5c31\u6709\u5165\u53e3):Orbit \u6682\u505c\u7740\u65f6\u6a2a\u5e45\u70b9\u7684\u5c31\u662f\u5b83\u3002 */
    OpenPause,
}

/** \u9876\u90e8\u6a2a\u5e45\u7684\u4e00\u884c\u5b57\u548c\u53f3\u4fa7\u94fe\u63a5\u3002 */
data class BannerCopy(val title: String, val detail: String, val link: String)

/** \u70b9\u5f00\u95ee\u9898\u65f6\u7684\u8bf4\u660e:\u7528\u5927\u767d\u8bdd\u8bb2\u6e05\u695a\u662f\u4ec0\u4e48\u3001\u600e\u4e48\u529e;[fix] \u4e3a\u7a7a\u8868\u793a\u6ca1\u6709\u4e00\u952e\u4fee\u590d\u3002 */
data class Explanation(
    val title: String,
    val body: String,
    val action: String?,
    val fix: Fix?,
    val secondaryAction: Pair<String, Fix>? = null,
)

object StatusCopy {
    /** \u6b63\u5728\u7ecf\u67d0\u4e2a MCP \u8fde\u63a5\u5668\u8c03\u7528(\u4efb\u52a1\u5361\u7247\u3001\u80f6\u56ca\u7684\u300c\u5728\u505a\u4ec0\u4e48\u300d)\u3002 */
    fun callingMcp(connector: String): String = tr(R.string.progress_calling_mcp, connector)

    /** \u5df2\u7ecf\u7ecf\u67d0\u4e2a MCP \u8fde\u63a5\u5668\u8c03\u7528\u8fc7(\u6b65\u9aa4\u5217\u8868\u3001\u65f6\u95f4\u7ebf)\u3002 */
    fun calledMcp(connector: String): String = tr(R.string.progress_called_mcp, connector)

    /** \u4e0d\u7ecf\u6a21\u578b\u8fde\u505a\u51e0\u6b65\u65f6\u5361\u7247\u548c\u901a\u77e5\u4e0a\u7684\u8bf4\u6cd5\u3002 */
    fun progress(p: RunProgress): String = when (p) {
        is RunProgress.Replay -> tr(R.string.progress_replay, p.step, p.total)
        is RunProgress.Batch -> trPlural(R.plurals.progress_batch, p.steps)
        is RunProgress.Task -> p.goals?.let(::goals) ?: p.display
        // \u53ea\u662f\u5728\u7b49\u53e6\u4e00\u4e2a\u4efb\u52a1,\u4e0d\u8981\u7528\u6237\u505a\u4ec0\u4e48
        is RunProgress.WaitingForApp -> tr(R.string.progress_waiting_app, p.app)
    }

    fun goals(goals: GoalChecklist) = tr(
        if (goals.stale) R.string.chat_last_confirmed_goals else R.string.chat_confirmed_goals,
        goals.confirmed.size, goals.items.size,
    )

    /** \u4ed8\u6b3e\u63a5\u7ba1\u7684\u5546\u54c1\u3001\u91d1\u989d\u3001\u5730\u5740,\u4e00\u884c\u4e00\u9879;\u90fd\u6ca1\u6709\u65f6\u4e3a null\u3002\u5361\u7247\u548c\u901a\u77e5\u5171\u7528\u3002 */
    fun paymentLines(item: String?, amount: String?, address: String?): String? =
        listOfNotNull(
            item?.takeIf { it.isNotBlank() }?.let { tr(R.string.payment_item, it) },
            amount?.takeIf { it.isNotBlank() }?.let { tr(R.string.payment_amount, it) },
            address?.takeIf { it.isNotBlank() }?.let { tr(R.string.payment_address, it) },
        ).joinToString("\n").ifEmpty { null }

    /** \u4efb\u52a1\u5f00\u5de5\u65f6\u4ecd\u8fde\u4e0d\u4e0a\u65e0\u969c\u788d:\u5df2\u542f\u7528\u548c\u672a\u542f\u7528\u662f\u4e24\u79cd\u5904\u7406,\u4e0d\u80fd\u90fd\u8bf4\u6210\u6ca1\u5f00\u3002 */
    fun accessibilityUnavailable(enabled: Boolean): String =
        tr(if (enabled) R.string.task_a11y_not_running else R.string.task_no_a11y)

    fun accessibilityValue(s: AccessibilityState): Pair<String, ValueTone> = when (s) {
        AccessibilityState.On -> tr(R.string.state_on) to ValueTone.Ok
        AccessibilityState.Off -> tr(R.string.state_off) to ValueTone.Bad
        AccessibilityState.EnabledNotRunning -> tr(R.string.state_not_running) to ValueTone.Bad
    }

    /** \u4e0d\u7528\u8bf4\u660e\u3001\u70b9\u4e86\u76f4\u63a5\u4fee\u7684\u95ee\u9898\u3002 */
    fun directFix(p: Problem): Fix? = when (p) {
        Problem.NotificationsOff -> Fix.AllowNotifications
        is Problem.AttentionLowered -> headsUpFix(p)
        Problem.NoModel -> Fix.AddModel
        // \u5f15\u5bfc\u9875\u628a\u6bcf\u4e00\u6b65\u90fd\u8bb2\u6e05\u695a\u4e86,\u4e0d\u518d\u5f39\u8bf4\u660e
        is Problem.PhoneHelper -> when {
            // Orbit \u6682\u505c\u7740:\u8fd9\u4e0d\u662f\u6545\u969c,\u662f\u7528\u6237\u4eb2\u624b\u8981\u7684,\u53bb\u80fd\u6062\u590d\u7684\u90a3\u9875\u3002
            p.status == BuiltinShellStatus.Paused -> Fix.OpenPause
            PhoneSetupCopy.canReconnect(p.status) -> Fix.RetryPhoneHelper
            (p.status as? BuiltinShellStatus.Failed)?.reason == BuiltinShellFailure.ShizukuNotInstalled ||
                (p.status as? BuiltinShellStatus.Failed)?.reason == BuiltinShellFailure.ShizukuPermissionNeeded -> Fix.OpenPhoneOps
            // \u8fd9\u4e2a Wi-Fi \u8fd8\u6ca1\u5141\u8bb8\u65e0\u7ebf\u8c03\u8bd5:\u76f4\u63a5\u53bb\u4eb2\u624b\u6253\u5f00\u4e00\u6b21(\u7cfb\u7edf\u4f1a\u95ee\u8981\u4e0d\u8981\u5141\u8bb8)
            (p.status as? BuiltinShellStatus.Failed)?.fix == BuiltinShellFix.OpenWirelessDebugging -> Fix.OpenWirelessDebugging
            else -> Fix.OpenPhoneSetup
        }
        else -> null
    }

    // ---- \u8bbe\u7f6e › \u901a\u77e5 ----
    /** \u505c\u6b62\u4e4b\u540e\u3001\u4ea4\u4ee3\u8fd8\u6ca1\u5199\u597d\u65f6\u90a3\u4e00\u884c\u5c0f\u5b57(\u5bf9\u8bdd\u9875\u548c\u60ac\u6d6e\u5361\u7247\u4e00\u6837)\u3002 */
    val STOP_SUMMARIZING: String get() = tr(R.string.stop_summarizing)
    val NOTIFICATIONS: String get() = tr(R.string.notifications_title)
    val PROGRESS_CHANNEL: String get() = tr(R.string.channel_progress)

    fun notificationSummary(s: NotificationSummary): Pair<String, ValueTone> = when (s) {
        NotificationSummary.Normal -> tr(R.string.notif_normal) to ValueTone.Ok
        is NotificationSummary.Lowered -> trPlural(R.plurals.notif_lowered, s.count) to ValueTone.Warn
        NotificationSummary.AllOff -> tr(R.string.state_turned_off) to ValueTone.Bad
    }

    fun channelLevelValue(row: ChannelRow): Pair<String, ValueTone> = when (row.level) {
        ChannelLevel.Off -> tr(R.string.state_turned_off) to if (row.warn) ValueTone.Warn else ValueTone.Plain
        ChannelLevel.HeadsUp -> tr(R.string.notif_heads_up) to ValueTone.Ok
        ChannelLevel.Quiet -> tr(R.string.notif_quiet) to if (row.warn) ValueTone.Warn else ValueTone.Plain
    }

    val NOTIF_APP_SUBTITLE_ON: String get() = tr(R.string.notif_app_on)
    val NOTIF_APP_SUBTITLE_OFF: String get() = tr(R.string.notif_app_off)
    val NOTIF_ATTENTION_WHEN: String get() = tr(R.string.notif_attention_when)
    val NOTIF_RESULT_WHEN: String get() = tr(R.string.notif_result_when)
    val NOTIF_PROGRESS_WHEN: String get() = tr(R.string.notif_progress_when)
    val NOTIF_FOOTER: String get() = tr(R.string.notif_footer)

    val ATTENTION_CHANNEL: String get() = tr(R.string.channel_attention)
    val RESULT_CHANNEL: String get() = tr(R.string.channel_result)
    val HEADS_UP_ACTION: String get() = tr(R.string.heads_up_action)

    /** \u88ab\u8c03\u4f4e\u7684\u4e24\u4e2a\u9891\u9053\u91cc\u5148\u5904\u7406\u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u3002 */
    fun headsUpFix(p: Problem.AttentionLowered): Fix = if (p.attention) Fix.OpenAttentionChannel else Fix.OpenResultChannel

    private fun headsUpTitle(p: Problem.AttentionLowered) =
        tr(R.string.heads_up_title, if (p.attention) ATTENTION_CHANNEL else RESULT_CHANNEL)

    private fun headsUpBody(p: Problem.AttentionLowered): String {
        val lead = if (p.attention) tr(R.string.heads_up_lead_attention) else tr(R.string.heads_up_lead_result)
        val also = if (p.attention && p.result) tr(R.string.heads_up_also, RESULT_CHANNEL) else ""
        return tr(R.string.heads_up_body, lead, also, HEADS_UP_ACTION)
    }

    private fun headsUpPath(p: Problem.AttentionLowered) =
        tr(R.string.heads_up_path, if (p.attention) ATTENTION_CHANNEL else RESULT_CHANNEL)

    fun banner(p: Problem): BannerCopy = when (p) {
        Problem.SystemTooOld -> BannerCopy(tr(R.string.banner_too_old), tr(R.string.banner_too_old_detail), tr(R.string.learn_more))
        is Problem.PhoneHelper -> when (val st = p.status) {
            BuiltinShellStatus.NotPaired -> BannerCopy(tr(R.string.banner_not_paired), tr(R.string.banner_not_paired_detail), tr(R.string.chat_go_settings))
            BuiltinShellStatus.WirelessDebuggingOff -> BannerCopy(tr(R.string.banner_wireless_off), tr(R.string.banner_wireless_off_detail), tr(R.string.heads_up_action))
            BuiltinShellStatus.Connecting -> BannerCopy(tr(R.string.banner_connecting), tr(R.string.banner_connecting_detail), tr(R.string.view))
            is BuiltinShellStatus.Failed ->
                if (st.reason == BuiltinShellFailure.NoWifi) BannerCopy(tr(R.string.banner_paused), PhoneSetupCopy.NO_WIFI_LINE, tr(R.string.view))
                // \u7535\u8111\u8d77\u7684\u52a9\u624b\u505c\u4e86:\u6807\u9898\u7167\u5b9e\u8bf4,\u4e0b\u9762\u4e00\u53e5\u8bf4\u600e\u4e48\u518d\u8d77
                else if (st.reason == BuiltinShellFailure.UsbHelperStopped) BannerCopy(
                    PhoneSetupCopy.failure(st.reason).title, PhoneSetupCopy.failure(st.reason).body, tr(R.string.view),
                )
                // \u300c\u7528 root \u542f\u52a8\u300d\u7528\u4e0d\u4e86:\u6807\u9898\u8bf4\u539f\u56e0,\u4e0b\u9762\u4e00\u53e5\u8bf4\u600e\u4e48\u529e;\u62d2\u7edd\u3001\u6ca1\u56de\u5e94\u7684\u76f4\u63a5\u7ed9\u91cd\u8bd5
                else if (st.reason in PhoneSetupCopy.ROOT_FAILURES) BannerCopy(
                    PhoneSetupCopy.failure(st.reason).title, PhoneSetupCopy.failure(st.reason).body,
                    if (PhoneSetupCopy.canReconnect(st)) PhoneSetupCopy.RECONNECT else tr(R.string.view),
                )
                else if (st.reason in PhoneSetupCopy.SHIZUKU_FAILURES) BannerCopy(
                    PhoneSetupCopy.failure(st.reason).title, PhoneSetupCopy.failure(st.reason).body,
                    if (PhoneSetupCopy.canReconnect(st)) PhoneSetupCopy.RECONNECT else tr(R.string.fix_it),
                )
                else if (st.reason == BuiltinShellFailure.WifiNotAllowed) BannerCopy(
                    PhoneSetupCopy.failure(st.reason).title, PhoneSetupCopy.WIFI_NOT_ALLOWED_LINE, tr(R.string.heads_up_action),
                )
                else BannerCopy(
                    tr(R.string.banner_failed), PhoneSetupCopy.failure(st.reason).title,
                    if (PhoneSetupCopy.canReconnect(st)) PhoneSetupCopy.RECONNECT else tr(R.string.fix_it),
                )
            // Orbit \u6682\u505c\u7740:\u6807\u9898\u8bf4\u5728\u6682\u505c,\u4e0b\u9762\u4e00\u53e5\u8bf4\u505c\u4e86\u4ec0\u4e48\u3002
            BuiltinShellStatus.Paused -> BannerCopy(
                tr(R.string.pause_paused_title),
                tr(R.string.pause_paused_body),
                tr(R.string.view),
            )
            BuiltinShellStatus.Running -> error("not a problem")
        }
        is Problem.Accessibility -> when (p.state) {
            AccessibilityState.Off -> BannerCopy(
                tr(R.string.banner_a11y_off),
                tr(if (p.restrictedSettings) R.string.banner_a11y_restricted_detail else R.string.banner_a11y_off_detail),
                tr(R.string.turn_on_go),
            )
            // \u5f00\u673a\u540e\u8fd8\u6ca1\u89e3\u9501\u8fc7\u65f6\u670d\u52a1\u672c\u6765\u5c31\u7ed1\u4e0d\u4e0a:\u89e3\u9501\u540e\u4f1a\u81ea\u5df1\u6062\u590d,\u4e0d\u8ba9\u7528\u6237\u53bb\u5173\u6389\u518d\u6253\u5f00
            AccessibilityState.EnabledNotRunning -> when {
                p.userLocked -> BannerCopy(tr(R.string.banner_a11y_locked), tr(R.string.banner_a11y_locked_detail), tr(R.string.view))
                p.restrictedSettings -> BannerCopy(
                    tr(R.string.banner_a11y_not_running), tr(R.string.banner_a11y_restricted_detail), tr(R.string.fix_it),
                )
                else -> BannerCopy(tr(R.string.banner_a11y_not_running), tr(R.string.banner_a11y_not_running_detail), tr(R.string.fix_it))
            }
            AccessibilityState.On -> error("not a problem")
        }
        Problem.NoModel -> BannerCopy(tr(R.string.banner_no_model), tr(R.string.banner_no_model_detail), tr(R.string.add))
        Problem.NotificationsOff -> BannerCopy(tr(R.string.banner_notif_off), tr(R.string.banner_notif_off_detail), tr(R.string.allow))
        is Problem.AttentionLowered -> BannerCopy(headsUpTitle(p), headsUpBody(p) + "\n" + headsUpPath(p), HEADS_UP_ACTION)
        Problem.FocusMayLeak -> BannerCopy(tr(R.string.banner_focus), tr(R.string.banner_focus_detail), tr(R.string.learn_more))
    }

    fun explain(p: Problem, androidRelease: String): Explanation = when (p) {
        Problem.SystemTooOld -> Explanation(
            tr(R.string.explain_too_old),
            tr(R.string.explain_too_old_body, androidRelease),
            null, null,
        )
        is Problem.PhoneHelper -> Explanation(
            PhoneSetupCopy.TITLE, PhoneSetupCopy.INTRO, PhoneSetupCopy.DEGRADED_ACTION, Fix.OpenPhoneSetup,
        )
        is Problem.Accessibility -> when (p.state) {
            AccessibilityState.Off -> Explanation(
                tr(R.string.explain_a11y_off),
                tr(if (p.restrictedSettings) R.string.explain_a11y_restricted_off_body else R.string.explain_a11y_off_body),
                tr(R.string.chat_go_settings), Fix.OpenAccessibility,
                secondaryAction = if (p.restrictedSettings) PhoneSetupCopy.APP_INFO to Fix.OpenAppInfo else null,
            )
            AccessibilityState.EnabledNotRunning -> when {
                p.userLocked -> Explanation(
                    tr(R.string.banner_a11y_locked), tr(R.string.banner_a11y_locked_detail), null, null,
                )
                p.restrictedSettings -> Explanation(
                    tr(R.string.banner_a11y_not_running), tr(R.string.explain_a11y_restricted_body),
                    PhoneSetupCopy.APP_INFO, Fix.OpenAppInfo,
                )
                else -> Explanation(
                    tr(R.string.banner_a11y_not_running), tr(R.string.explain_a11y_not_running_body),
                    tr(R.string.chat_go_settings), Fix.OpenAccessibility,
                )
            }
            AccessibilityState.On -> error("not a problem")
        }
        Problem.NoModel -> Explanation(
            tr(R.string.explain_no_model), tr(R.string.explain_no_model_body),
            tr(R.string.add), Fix.AddModel,
        )
        Problem.FocusMayLeak -> Explanation(
            tr(R.string.explain_focus),
            tr(R.string.explain_focus_body, androidRelease),
            null, null,
        )
        is Problem.AttentionLowered -> Explanation(
            headsUpTitle(p), headsUpBody(p) + "\n\n" + headsUpPath(p), HEADS_UP_ACTION, headsUpFix(p),
        )
        Problem.NotificationsOff -> Explanation(
            tr(R.string.explain_notif), tr(R.string.explain_notif_body),
            tr(R.string.allow), Fix.AllowNotifications,
        )
    }

    /**
     * \u4efb\u52a1\u5361\u7247\u4e0a\u8dd1\u547d\u4ee4\u8fd9\u4e00\u6b65\u7684\u8bf4\u660e:\u300c\u6b63\u5728\u5904\u7406\u6587\u4ef6:<\u547d\u4ee4\u524d 40 \u5b57>\u300d,\u8054\u7f51\u65f6\u6ce8\u660e\u300c\u53ef\u8054\u7f51\u300d\u3002
     * \u8fd0\u884c\u73af\u5883\u5bf9\u7528\u6237\u4e0d\u53ef\u89c1,\u5b57\u9762\u4e0a\u4e0d\u8bf4\u6c99\u7bb1\u3002
     */
    fun sandboxCommand(command: String, network: Boolean): String = sandboxLine(tr(R.string.sandbox_command_prefix), command, 40, network)

    /** \u8dd1\u6280\u80fd\u811a\u672c\u65f6:\u300c\u6b63\u5728\u8fd0\u884c\u811a\u672c\u300d\u3002 */
    fun sandboxScript(network: Boolean): String = tr(R.string.sandbox_script) + if (network) " · $SANDBOX_ONLINE" else ""

    /** \u547d\u4ee4\u91cc `orbit progress` \u62a5\u7684\u8fdb\u5ea6\u3002 */
    fun sandboxProgress(text: String, network: Boolean): String = sandboxLine("", text, 60, network)

    val SANDBOX_ONLINE: String get() = tr(R.string.sandbox_online)

    /** \u5de5\u5177\u5728\u7b49\u8fd0\u884c\u73af\u5883\u51c6\u5907\u597d\u65f6\u3002 */
    val RUNTIME_PREPARING: String get() = tr(R.string.runtime_preparing)

    private fun sandboxLine(prefix: String, text: String, max: Int, network: Boolean): String {
        // \u548c `orbit progress` \u4e00\u6837\u53bb\u6389\u63a7\u5236\u5b57\u7b26\u3001\u96f6\u5bbd\u4e0e\u6539\u5199\u65b9\u5411\u7684\u5b57\u7b26,\u5361\u7247\u4e0a\u663e\u793a\u7684\u5c31\u662f\u5b9e\u9645\u7684\u547d\u4ee4
        val one = com.orbit.assistant.cap.sandbox.BridgeProtocol.cleanProgress(text.replace(Regex("\\s+"), " "))
        val cut = if (one.codePointCount(0, one.length) > max) one.substring(0, one.offsetByCodePoints(0, max)) + "…" else one
        return prefix + cut + if (network) " · $SANDBOX_ONLINE" else ""
    }
}
