package com.orbit.assistant.settings.ui

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.settings.OrbitPause
import com.orbit.assistant.task.OrbitPauseControl
import com.orbit.assistant.task.PauseResult
import com.orbit.assistant.task.ResumeStep
import com.orbit.assistant.task.planResumeSteps
import kotlinx.coroutines.launch
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.StateCard
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/**
 * \u300c\u6682\u505c Orbit\u300d\u9875:\u4e00\u952e\u505c\u4e0b Orbit \u7684\u5168\u90e8\u5de5\u4f5c,\u518d\u4e00\u952e\u6062\u590d\u3002
 *
 * \u6682\u505c\u505c\u4e0b\u4efb\u52a1\u3001\u6321\u4f4f\u65b0\u4efb\u52a1\u548c\u5b9a\u65f6\u3001\u5173\u6389 Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1\u548c\u65e0\u7ebf\u8c03\u8bd5\u3001\u505c\u4e0b\u5185\u7f6e\u52a9\u624b;\u65e0\u7ebf\u8c03\u8bd5\u7684\u914d\u5bf9\u7559\u7740,
 * \u6062\u590d\u65f6\u76f4\u63a5\u91cd\u8fde,\u4e0d\u7528\u65b0\u7684\u914d\u5bf9\u7801\u3002\u65e0\u969c\u788d\u670d\u52a1\u80fd\u81ea\u52a8\u4fee\u590d\u65f6\u5148\u7b49\u5b83\u4fee\u5b8c;\u4fee\u4e0d\u6210\u624d\u628a\u5b83\u5217\u6210\u4e00\u6b65\u4ea4\u7ed9\u7528\u6237\u3002
 * \u6bcf\u5f53\u6682\u505c\u6807\u8bb0\u3001\u52a9\u624b\u72b6\u6001\u6216\u65e0\u969c\u788d\u5b9e\u4f8b\u53d8\u4e86\u90fd\u91cd\u8bfb\u7cfb\u7edf,\u754c\u9762\u6c38\u8fdc\u662f\u5b9e\u6d4b,\u4e0d\u662f\u4e0a\u6b21\u8bb0\u7684\u3002
 */
@Composable
fun PauseScreen(onBack: () -> Unit, onFix: (Fix) -> Unit) {
    val context = LocalContext.current
    val control = remember { OrbitPauseControl.create(context) }
    val phone = remember { PhoneServices.of(context) }
    val paused by OrbitPause.get(context).state.collectAsState()
    val shellStatus by phone.shellControl.status.collectAsState()
    val a11yInstance by ScreenAccessibility.instance.collectAsState()
    var state by remember { mutableStateOf(control.snapshot()) }
    var notice by remember { mutableStateOf<String?>(null) }
    // \u70b9\u4e86\u6062\u590d\u3001\u65e0\u969c\u788d\u8fd8\u5728\u7b49\u81ea\u52a8\u4fee\u590d\u7684\u7ed3\u679c:\u8fd9\u671f\u95f4\u4e0d\u628a\u300c\u53bb\u7cfb\u7edf\u8bbe\u7f6e\u6253\u5f00\u300d\u5217\u6210\u4e00\u6b65
    var a11yRestoring by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(paused, shellStatus, a11yInstance) { state = control.snapshot() }

    val helperText = when (state.helper) {
        BuiltinShellStatus.Running -> stringResource(R.string.pause_helper_running)
        BuiltinShellStatus.Paused -> stringResource(R.string.pause_helper_paused)
        BuiltinShellStatus.Connecting -> stringResource(R.string.pause_helper_connecting)
        else -> stringResource(R.string.pause_helper_not_running)
    }
    val helperTone = when (state.helper) {
        BuiltinShellStatus.Running -> ValueTone.Ok
        BuiltinShellStatus.Paused -> ValueTone.Plain
        else -> ValueTone.Bad
    }
    val wirelessText = stringResource(if (state.wirelessDebugging) R.string.state_on else R.string.state_off)
    val (a11yText, a11yTone) = StatusCopy.accessibilityValue(state.accessibility)
    // \u6ca1\u6682\u505c\u65f6,\u6309\u771f\u5b9e\u72b6\u6001\u7b97\u51fa\u6062\u590d\u540e\u8fd8\u5269\u54ea\u4e9b\u6b65\u9aa4\u8981\u7528\u6237\u4eb2\u624b\u505a\u3002
    val resumeSteps = if (state.paused) emptyList() else planResumeSteps(state).let { steps ->
        if (a11yRestoring) steps - ResumeStep.OpenAccessibilitySettings else steps
    }

    PageScaffold(stringResource(R.string.pause_title), onBack) {
        StateCard(
            OrbitIcons.Power,
            stringResource(if (state.paused) R.string.pause_paused_title else R.string.pause_active_title),
            stringResource(if (state.paused) R.string.pause_paused_body else R.string.pause_active_body),
            if (state.paused) TileTone.Ok else TileTone.Warn,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.pause_explain),
            style = OrbitType.Caption, color = OrbitTheme.colors.ink2,
        )
        Spacer(Modifier.height(12.dp))

        GroupLabel(stringResource(R.string.pause_status_label))
        GroupCard {
            ListRow(
                OrbitIcons.Shield, stringResource(R.string.pause_a11y_label), null, first = true,
            ) { RowValue(a11yText, a11yTone) }
            ListRow(
                OrbitIcons.Wrench, stringResource(R.string.pause_wireless_label), null,
            ) { RowValue(wirelessText, if (state.paused && state.wirelessDebugging) ValueTone.Bad else ValueTone.Plain) }
            ListRow(
                OrbitIcons.Phone, stringResource(R.string.pause_helper_label), null,
            ) { RowValue(helperText, helperTone) }
        }
        Spacer(Modifier.height(12.dp))

        GroupCard {
            if (state.paused) {
                ListRow(
                    OrbitIcons.Power, stringResource(R.string.pause_resume),
                    stringResource(R.string.pause_resume_sub), first = true,
                    onClick = click@{
                        if (busy) return@click
                        busy = true
                        scope.launch {
                            try {
                                val result = control.resume()
                                state = control.snapshot()
                                if (result == null) {
                                    notice = context.getString(R.string.pause_save_failed)
                                    return@launch
                                }
                                notice = null
                                if (ResumeStep.OpenAccessibilitySettings in result.steps) {
                                    a11yRestoring = true
                                    try { control.awaitAccessibilityRepair() } finally { a11yRestoring = false }
                                    state = control.snapshot()
                                }
                                if (planResumeSteps(state).isEmpty()) notice = context.getString(R.string.pause_resumed)
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { }
            } else {
                ListRow(
                    OrbitIcons.Power, stringResource(R.string.pause_action),
                    stringResource(R.string.pause_action_sub), first = true,
                    onClick = click@{
                        if (busy) return@click
                        busy = true
                        scope.launch {
                            try {
                                val result = control.pause()
                                state = control.snapshot()
                                notice = result?.let { pauseNotice(context, it) }
                                    ?: context.getString(R.string.pause_save_failed)
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { }
            }
        }

        if (!state.paused && a11yRestoring) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.pause_a11y_restoring),
                style = OrbitType.Caption, color = OrbitTheme.colors.ink2,
            )
        }

        // \u6062\u590d\u540e\u8fd8\u5269\u7684\u3001App \u81ea\u5df1\u505a\u4e0d\u6210\u7684\u6b65\u9aa4:\u6bcf\u4e00\u6b65\u90fd\u662f\u4e00\u4e2a\u76f4\u8fbe\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6309\u94ae\u3002
        if (!state.paused && resumeSteps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.pause_resume_note),
                style = OrbitType.Caption, color = OrbitTheme.colors.ink2,
            )
            Spacer(Modifier.height(12.dp))
            GroupCard {
                resumeSteps.forEachIndexed { index, step ->
                    val (icon, label, fix) = when (step) {
                        ResumeStep.OpenAccessibilitySettings ->
                            Triple(OrbitIcons.Shield, stringResource(R.string.pause_step_a11y), Fix.OpenAccessibility)
                        ResumeStep.OpenWirelessDebuggingPage ->
                            Triple(OrbitIcons.Wrench, stringResource(R.string.pause_step_wireless), Fix.OpenWirelessDebugging)
                        ResumeStep.RePairHelper ->
                            Triple(OrbitIcons.Phone, stringResource(R.string.pause_step_repair), Fix.OpenPhoneSetup)
                    }
                    ListRow(
                        icon, label, null, first = index == 0,
                        onClick = { onFix(fix) },
                    ) { }
                }
            }
        }

        // \u52a9\u624b\u5df2\u914d\u5bf9\u3001\u5374\u8fd8\u6ca1\u8fde\u4e0a(\u4f8b\u5982\u521a\u6062\u590d\u3001\u6b63\u5728\u7b49 Wi-Fi):\u624b\u52a8\u518d\u8fde\u4e00\u6b21\u3002
        if (!state.paused && state.helperPaired &&
            state.helper != BuiltinShellStatus.Running && state.helper != BuiltinShellStatus.Connecting
        ) {
            Spacer(Modifier.height(12.dp))
            GroupCard {
                ListRow(
                    OrbitIcons.Refresh, stringResource(R.string.pause_reconnect), null, first = true,
                    onClick = { onFix(Fix.RetryPhoneHelper) },
                ) { }
            }
        }

        notice?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = OrbitType.Caption, color = OrbitTheme.colors.ink2)
        }
    }
}

/** \u6682\u505c\u505a\u5b8c\u540e\u7684\u4e00\u53e5\u4ea4\u4ee3:\u505c\u4e86\u4efb\u52a1\u5c31\u5148\u8bf4;\u6ca1\u5173\u6389\u7684\u9010\u9879\u8bf4\u8981\u7528\u6237\u53bb\u54ea\u91cc\u5173\u3002 */
private fun pauseNotice(context: Context, result: PauseResult): String = buildList {
    if (result.tasksStopped) add(context.getString(R.string.pause_tasks_stopped))
    if (result.complete) add(context.getString(R.string.pause_done))
    if (result.accessibilityNeedsManual) add(context.getString(R.string.pause_a11y_manual))
    if (result.wirelessNeedsManual) add(context.getString(R.string.pause_wireless_manual))
}.joinToString(" ")
