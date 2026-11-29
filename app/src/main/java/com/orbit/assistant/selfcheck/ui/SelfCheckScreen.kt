package com.orbit.assistant.selfcheck.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.about.Diagnostics
import com.orbit.assistant.about.OrbitLinks
import com.orbit.assistant.core.selfcheck.Advice
import com.orbit.assistant.core.selfcheck.CheckOutcome
import com.orbit.assistant.core.selfcheck.CheckResult
import com.orbit.assistant.core.selfcheck.CheckStatus
import com.orbit.assistant.core.selfcheck.SelfCheck
import com.orbit.assistant.core.selfcheck.SelfCheckReport
import com.orbit.assistant.core.selfcheck.SelfCheckRunner
import com.orbit.assistant.core.selfcheck.SelfCheckState
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.selfcheck.AndroidSelfCheck
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.chat.ui.isActive
import com.orbit.assistant.ui.openInBrowser

/** \u517c\u5bb9\u6027\u81ea\u68c0\u9875\u7684\u6587\u5b57(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5):\u6bcf\u9879\u7684\u540d\u5b57\u3001\u72b6\u6001\u3001\u4e0b\u9762\u90a3\u4e00\u53e5\u5927\u767d\u8bdd\u3002 */
object SelfCheckCopy {
    fun name(c: SelfCheck): String = tr(
        when (c) {
            SelfCheck.DEVICE -> R.string.selfcheck_check_device
            SelfCheck.PERMISSIONS -> R.string.selfcheck_check_permissions
            SelfCheck.HELPER -> R.string.selfcheck_check_helper
            SelfCheck.VIRTUAL_DISPLAY -> R.string.selfcheck_check_display
            SelfCheck.APP_LAUNCH -> R.string.selfcheck_check_launch
            SelfCheck.SCREEN_READING -> R.string.selfcheck_check_reading
            SelfCheck.ACTIONS -> R.string.selfcheck_check_actions
            SelfCheck.STAYS_ALIVE -> R.string.selfcheck_check_alive
            SelfCheck.MAIN_SCREEN -> R.string.selfcheck_check_main
            SelfCheck.BROWSER -> R.string.selfcheck_check_browser
            SelfCheck.SANDBOX -> R.string.selfcheck_check_sandbox
            SelfCheck.APP_COPIES -> R.string.selfcheck_check_copies
        },
    )

    fun status(s: CheckStatus): String = tr(
        when (s) {
            CheckStatus.Pending -> R.string.selfcheck_status_pending
            CheckStatus.Running -> R.string.selfcheck_status_running
            CheckStatus.Pass -> R.string.selfcheck_status_pass
            CheckStatus.Partial -> R.string.selfcheck_status_partial
            CheckStatus.Fail -> R.string.selfcheck_status_fail
            CheckStatus.Skipped -> R.string.selfcheck_status_skipped
        },
    )

    /** \u4e00\u9879\u4e0b\u9762\u7684\u90a3\u4e00\u53e5:\u6ca1\u901a\u8fc7\u65f6\u8bf4\u539f\u56e0\u548c\u4e0b\u4e00\u6b65,\u56e0\u4e3a\u524d\u4e00\u9879\u6ca1\u8fc7\u800c\u8df3\u8fc7\u65f6\u8bf4\u7f3a\u54ea\u4e00\u9879\u3002 */
    fun line(r: CheckResult): String {
        r.blockedBy?.let { return tr(R.string.selfcheck_line_needs, name(it)) }
        r.advice?.let { return advice(it) }
        return tr(
            when (r.status) {
                CheckStatus.Pending -> R.string.selfcheck_line_pending
                CheckStatus.Running -> R.string.selfcheck_line_running
                CheckStatus.Pass -> R.string.selfcheck_line_pass
                else -> R.string.selfcheck_line_other
            },
        )
    }

    fun advice(a: Advice): String = tr(
        when (a) {
            Advice.PhoneTooOld -> R.string.selfcheck_advice_too_old
            Advice.NoWirelessDebugging -> R.string.selfcheck_advice_no_wireless
            Advice.PhoneControlUnavailable -> R.string.selfcheck_advice_phone_unavailable
            Advice.TurnOnAccessibility -> R.string.selfcheck_advice_a11y_off
            Advice.RestartAccessibility -> R.string.selfcheck_advice_a11y_restart
            Advice.AllowNotifications -> R.string.selfcheck_advice_notifications
            Advice.AllowBattery -> R.string.selfcheck_advice_battery
            Advice.SetUpPhoneControl -> R.string.selfcheck_advice_setup
            Advice.DisplayFailed -> R.string.selfcheck_advice_display
            Advice.FocusShared -> R.string.selfcheck_advice_focus
            Advice.LaunchFailed -> R.string.selfcheck_advice_launch
            Advice.OpenedOnMainScreen -> R.string.selfcheck_advice_on_main
            Advice.SettingsInUse -> R.string.selfcheck_advice_settings_in_use
            Advice.ReadFailed -> R.string.selfcheck_advice_read
            Advice.BlankFrames -> R.string.selfcheck_advice_blank
            Advice.ActionFailed -> R.string.selfcheck_advice_action
            Advice.FramesStopped -> R.string.selfcheck_advice_frames
            Advice.MainScreenChanged -> R.string.selfcheck_advice_main
            Advice.NoWebView -> R.string.selfcheck_advice_no_webview
            Advice.WebFailed -> R.string.selfcheck_advice_web
            Advice.SandboxUnsupported -> R.string.selfcheck_advice_sandbox_unsupported
            Advice.SandboxNotPrepared -> R.string.selfcheck_advice_sandbox_not_prepared
            Advice.SandboxFailed -> R.string.selfcheck_advice_sandbox_failed
            Advice.TimedOut -> R.string.selfcheck_advice_timeout
            Advice.Error -> R.string.selfcheck_advice_error
            Advice.OutOfTime -> R.string.selfcheck_advice_out_of_time
            Advice.Cancelled -> R.string.selfcheck_advice_cancelled
        },
    )
}

/**
 * \u8bbe\u7f6e › \u6062\u590d\u4e0e\u4fee\u590d › \u517c\u5bb9\u6027\u81ea\u68c0:\u63a5\u4e0a\u771f\u5b9e\u7684\u81ea\u68c0\u3002\u79bb\u5f00\u8fd9\u4e00\u9875\u5c31\u53d6\u6d88,\u53d6\u6d88\u65f6\u865a\u62df\u5c4f\u3001\u81ea\u68c0\u9875\u3001\u7f51\u9875\u6807\u7b7e\u5f53\u573a\u653e\u6389\u3002
 * \u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u4e0d\u8ba9\u5f00\u59cb(\u4e24\u8fb9\u4f1a\u62a2\u540c\u4e00\u5757\u4e3b\u5c4f\u7684\u6ce8\u610f)\u3002[status] \u662f\u6b64\u523b\u7684\u7cfb\u7edf\u72b6\u6001\u3002
 * \u53e6\u6709\u4e00\u6bb5\u624b\u52a8\u7684\u7184\u5c4f\u81ea\u68c0:\u4e3b\u5c4f\u7184\u5c4f\u4e14\u9501\u5b9a\u540e\u9a8c\u8bc1\u4efb\u52a1\u7528\u7684\u90a3\u4e00\u5957\u8fd8\u7075\u4e0d\u7075;\u5f00\u59cb\u4e4b\u524d\u5148\u5728\u9875\u9762\u4e0a\u8bf4\u660e\u6b65\u9aa4\u3002
 */
@Composable
fun SelfCheckScreen(status: SystemStatus, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbitApp
    val current = rememberUpdatedState(status)
    val taskBusy by app.taskState.busy.collectAsState()
    val scope = rememberCoroutineScope()
    var runner by remember { mutableStateOf<SelfCheckRunner?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var screenOffJob by remember { mutableStateOf<Job?>(null) }
    var screenOffRunning by remember { mutableStateOf(false) }
    val screenOffResults = remember { MutableStateFlow(emptyList<Pair<Int, CheckOutcome>>()) }
    val screenOffReport by screenOffResults.collectAsState()
    val idle = remember { MutableStateFlow(SelfCheckState()) }
    val state by (runner?.state ?: idle).collectAsState()
    SelfCheckContent(
        state = state,
        taskBusy = taskBusy,
        onStart = {
            val r = SelfCheckRunner(AndroidSelfCheck(context) { current.value })
            runner = r
            // \u8bfb\u5c4f\u3001\u8c03\u52a9\u624b\u90fd\u662f\u963b\u585e\u8c03\u7528:\u4e0d\u653e\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u8dd1
            job = scope.launch(Dispatchers.Default) { r.run() }
        },
        onCancel = { job?.cancel() },
        onCopy = { copyReport(context, render(state), tr(R.string.selfcheck_copied)) },
        onGithub = {
            copyReport(context, render(state), tr(R.string.selfcheck_github_copied))
            openInBrowser(context, SelfCheckReport.issueUrl(OrbitLinks.NEW_ISSUE, state.facts))
        },
        onBack = onBack,
        canStart = !screenOffRunning,
        screenOffContent = {
            if (state.phase != SelfCheckState.Phase.Running) {
                OrbitButton(
                    stringResource(if (screenOffRunning) R.string.selfcheck_cancel else R.string.selfcheck_screen_off_start),
                    onClick = {
                        if (screenOffRunning) {
                            screenOffJob?.cancel()
                        } else if (job?.isActive != true) {
                            screenOffResults.value = emptyList()
                            screenOffRunning = true
                            screenOffJob = scope.launch {
                                try {
                                    withContext(Dispatchers.Default) {
                                        AndroidSelfCheck(context) { current.value }.checkScreenOff({ app.taskState.busy.value }) { stage, result ->
                                            screenOffResults.update { it + (stage to result) }
                                        }
                                    }
                                } finally {
                                    screenOffRunning = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("selfcheck-screen-off-start"),
                    enabled = screenOffRunning || !taskBusy,
                    kind = ButtonKind.Tonal,
                )
                if (screenOffRunning && screenOffReport.isEmpty()) FooterNote(stringResource(R.string.selfcheck_screen_off_wait))
                if (screenOffReport.isNotEmpty()) {
                    val report = screenOffReport.joinToString("\n") { (stage, result) ->
                        "${tr(stage)} · ${SelfCheckCopy.status(result.status)} — ${result.detail}"
                    }
                    FooterNote(report)
                    if (!screenOffRunning) OrbitButton(
                        stringResource(R.string.selfcheck_copy),
                        onClick = { copyReport(context, report, tr(R.string.selfcheck_copied)) },
                        kind = ButtonKind.Tonal,
                    )
                }
            }
        },
    )
}

private fun render(s: SelfCheckState) = SelfCheckReport.render(s, Diagnostics::sanitize)

private fun copyReport(context: Context, text: String, toast: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(SelfCheckReport.HEADER, text))
    Toast.makeText(context, toast, Toast.LENGTH_LONG).show()
}

/** \u4e0d\u5e26\u72b6\u6001\u7684\u81ea\u68c0\u9875,\u4fbf\u4e8e\u6d4b\u8bd5:\u9876\u4e0a\u4e00\u6bb5\u8bf4\u660e\u548c\u5f00\u59cb / \u53d6\u6d88,\u4e0b\u9762\u6bcf\u9879\u4e00\u884c;\u8dd1\u5b8c\u540e\u7ed9\u51fa\u62a5\u544a\u5168\u6587\u548c\u590d\u5236\u3001\u53bb GitHub \u4e24\u4e2a\u6309\u94ae\u3002 */
@Composable
fun SelfCheckContent(
    state: SelfCheckState,
    taskBusy: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onCopy: () -> Unit,
    onGithub: () -> Unit,
    onBack: () -> Unit,
    canStart: Boolean = true,
    screenOffContent: (@Composable () -> Unit)? = null,
) {
    val running = state.phase == SelfCheckState.Phase.Running
    PageScaffold(stringResource(R.string.selfcheck_title), onBack) {
        FooterNote(stringResource(R.string.selfcheck_intro))
        if (running) {
            OrbitButton(stringResource(R.string.selfcheck_cancel), onCancel, Modifier.fillMaxWidth().testTag("selfcheck-cancel"), kind = ButtonKind.Tonal)
        } else {
            OrbitButton(
                stringResource(if (state.ended) R.string.selfcheck_again else R.string.selfcheck_start), onStart,
                Modifier.fillMaxWidth().testTag("selfcheck-start"), enabled = !taskBusy && canStart,
            )
            if (taskBusy) FooterNote(stringResource(R.string.selfcheck_task_running), Modifier.padding(top = 8.dp), color = OrbitTheme.colors.warn)
        }

        screenOffContent?.invoke()
        GroupLabel(stringResource(R.string.selfcheck_checks), Modifier.padding(top = 12.dp))
        GroupCard {
            state.results.forEachIndexed { i, r ->
                val (icon, tone) = look(r.status)
                ListRow(
                    icon, SelfCheckCopy.name(r.check), SelfCheckCopy.line(r), first = i == 0, tone = tone,
                ) { RowValue(SelfCheckCopy.status(r.status), valueTone(r.status)) }
            }
        }

        if (state.ended) {
            val text = remember(state) { render(state) }
            GroupLabel(stringResource(R.string.selfcheck_report))
            val c = OrbitTheme.colors
            Box(
                Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 360.dp).testTag("selfcheck-report")
                    .background(c.fill, OrbitShapes.Chip).verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()).padding(12.dp),
            ) {
                Text(text, fontFamily = FontFamily.Monospace, style = OrbitType.Hint, color = c.ink2)
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OrbitButton(stringResource(R.string.selfcheck_copy), onCopy, Modifier.weight(1f).testTag("selfcheck-copy"))
                OrbitButton(stringResource(R.string.selfcheck_github), onGithub, Modifier.weight(1f).testTag("selfcheck-github"), kind = ButtonKind.Tonal)
            }
            FooterNote(stringResource(R.string.selfcheck_report_note))
        }
    }
}

private fun look(s: CheckStatus): Pair<ImageVector, TileTone> = when (s) {
    CheckStatus.Pending -> OrbitIcons.Clock to TileTone.Neutral
    CheckStatus.Running -> OrbitIcons.Refresh to TileTone.Accent
    CheckStatus.Pass -> OrbitIcons.Check to TileTone.Ok
    CheckStatus.Partial -> OrbitIcons.Exclaim to TileTone.Warn
    CheckStatus.Fail -> OrbitIcons.Close to TileTone.Bad
    CheckStatus.Skipped -> OrbitIcons.More to TileTone.Neutral
}

private fun valueTone(s: CheckStatus): ValueTone = when (s) {
    CheckStatus.Pass -> ValueTone.Ok
    CheckStatus.Partial -> ValueTone.Warn
    CheckStatus.Fail -> ValueTone.Bad
    else -> ValueTone.Plain
}
