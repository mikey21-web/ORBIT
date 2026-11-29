package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.orbit.assistant.core.device.shell.ShellTransport
import com.orbit.assistant.ui.components.SelectChip
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.Problem
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.DetailNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.memory.ui.Link

/** \u8bbe\u7f6e › \u624b\u673a\u64cd\u4f5c:\u6743\u9650\u4e0e\u914d\u5bf9\u7684\u72b6\u6001,\u91cd\u65b0\u914d\u5bf9\u3001\u89e3\u9664\u914d\u5bf9\u3002Root \u80fd\u529b\u96c6\u4e2d\u5728\u9ad8\u7ea7\u4e0e\u5176\u4ed6\u7684\u72ec\u7acb\u9875\u9762\u3002 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhoneOpsScreen(
    status: SystemStatus,
    androidRelease: String,
    onProblem: (Problem) -> Unit,
    onRepair: () -> Unit,
    onUnpair: () -> Unit,
    onBack: () -> Unit,
    onSelectTransport: (ShellTransport) -> Unit = {},
    onGrantShizuku: () -> Unit = {},
    onOpenShizukuGuide: () -> Unit = {},
    onRefreshShizuku: () -> Unit = {},
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshShizuku() }
    val check = Prerequisites.check(status, hasMainModel = true)
    var confirmUnpair by remember { mutableStateOf(false) }
    PageScaffold(stringResource(R.string.settings_phone_ops), onBack) {
        GroupLabel(stringResource(R.string.settings_status))
        GroupCard {
            val (a11yText, a11yTone) = StatusCopy.accessibilityValue(status.accessibility)
            ListRow(
                OrbitIcons.Hand, stringResource(R.string.settings_a11y), first = true,
                onClick = check.problems.firstOrNull { it is Problem.Accessibility }?.let { { onProblem(it) } },
            ) { RowValue(a11yText, a11yTone) }
            // \u5b89\u5353 12 \u4ee5\u4e0b\u624b\u673a\u529f\u80fd\u4e0d\u53ef\u7528,\u4e0d\u5217\u8fd9\u4e00\u884c(\u7cfb\u7edf\u7248\u672c\u90a3\u4e00\u884c\u5df2\u8bf4\u660e)
            if (status.sdkInt >= Prerequisites.MIN_SDK) {
                val helper = status.builtinShell
                val (hText, hTone) = PhoneSetupCopy.statusValue(helper)
                val reconnect = PhoneSetupCopy.canReconnect(helper)
                ListRow(
                    OrbitIcons.Link, PhoneSetupCopy.ROW_TITLE,
                    // \u53f3\u8fb9\u7684\u503c\u5df2\u8bf4\u660e\u72b6\u6001;\u53ea\u6709\u8fde\u4e0d\u4e0a\u65f6\u624d\u5728\u4e0b\u9762\u8bf4\u539f\u56e0
                    if (reconnect && helper is BuiltinShellStatus.Failed) PhoneSetupCopy.failure(helper.reason).title else null,
                    onClick = { onProblem(Problem.PhoneHelper(helper)) },
                ) { if (reconnect) RowValue(PhoneSetupCopy.RECONNECT, ValueTone.Link) else RowValue(hText, hTone) }
                val shizuku = status.shizuku
                val shizukuValue = stringResource(
                    when {
                        !shizuku.installed -> R.string.phone_shizuku_not_installed
                        !shizuku.running -> R.string.phone_shizuku_not_running
                        !shizuku.permissionGranted -> R.string.phone_shizuku_perm_needed
                        else -> R.string.phone_shizuku_ready
                    }
                )
                val shizukuTone = when {
                    shizuku.ready -> ValueTone.Ok
                    !shizuku.permissionGranted && shizuku.running -> ValueTone.Bad
                    status.shellTransport == ShellTransport.Shizuku -> ValueTone.Bad
                    else -> ValueTone.Plain
                }
                ListRow(
                    OrbitIcons.Shield,
                    stringResource(R.string.phone_shizuku_group),
                    null,
                    onClick = if (shizuku.installed || shizuku.running) onGrantShizuku else onOpenShizukuGuide,
                    modifier = Modifier.testTag("phone-shizuku-status"),
                ) { RowValue(shizukuValue, shizukuTone) }
            }
            val tooOld = status.sdkInt < Prerequisites.MIN_SDK
            val focusWarning = Problem.FocusMayLeak in check.problems
            ListRow(
                OrbitIcons.Phone, stringResource(R.string.settings_system_version),
                when {
                    tooOld -> stringResource(R.string.settings_android, androidRelease)
                    focusWarning -> stringResource(R.string.settings_android_focus, androidRelease)
                    else -> null
                },
                onClick = when {
                    tooOld -> ({ onProblem(Problem.SystemTooOld) })
                    focusWarning -> ({ onProblem(Problem.FocusMayLeak) })
                    else -> null
                },
            ) {
                when {
                    tooOld -> RowValue(stringResource(R.string.pill_unsupported), ValueTone.Bad)
                    focusWarning -> RowValue(stringResource(R.string.pill_available), ValueTone.Plain)
                    else -> RowValue(stringResource(R.string.settings_android, androidRelease))
                }
            }
        }
        if (status.sdkInt >= Prerequisites.MIN_SDK) {
            GroupLabel(stringResource(R.string.phone_transport_title))
            GroupCard {
                // \u56fa\u5b9a\u4e09\u9009\u4e00,\u548c\u5176\u5b83\u9875\u9762\u4e00\u6837\u7528\u5206\u6bb5\u63a7\u4ef6
                val options = listOf(
                    ShellTransport.Auto to stringResource(R.string.phone_transport_auto),
                    ShellTransport.WirelessDebugging to stringResource(R.string.phone_transport_wireless),
                    ShellTransport.Shizuku to stringResource(R.string.phone_transport_shizuku),
                )
                SegmentedControl(
                    options.map { it.second },
                    options.indexOfFirst { it.first == status.shellTransport },
                    { onSelectTransport(options[it].first) },
                    Modifier.padding(12.dp),
                    tags = options.map { "phone-transport-${it.first.name}" },
                )
            }
            FooterNote(stringResource(R.string.phone_transport_sub))

            val shizuku = status.shizuku
            GroupLabel(stringResource(R.string.phone_shizuku_group))
            GroupCard {
                val actionTitle = stringResource(
                    if (shizuku.running && !shizuku.permissionGranted) R.string.phone_shizuku_grant
                    else R.string.phone_shizuku_open_app
                )
                ListRow(
                    OrbitIcons.Shield,
                    actionTitle,
                    first = true,
                    onClick = if (shizuku.installed || shizuku.running) onGrantShizuku else onOpenShizukuGuide,
                    modifier = Modifier.testTag("phone-shizuku-action"),
                ) { RowChevron() }
                if (!shizuku.installed || !shizuku.running) {
                    ListRow(
                        OrbitIcons.Book,
                        stringResource(R.string.phone_shizuku_guide),
                        onClick = onOpenShizukuGuide,
                        modifier = Modifier.testTag("phone-shizuku-guide"),
                    ) { RowChevron() }
                }
            }
            FooterNote(stringResource(R.string.phone_shizuku_footer))

            GroupLabel(stringResource(R.string.phone_channel))
            GroupCard {
                ListRow(OrbitIcons.Link, PhoneSetupCopy.REPAIR, first = true, onClick = onRepair) {
                    RowChevron()
                }
                val paired = status.wirelessPaired ?: (status.builtinShell != BuiltinShellStatus.NotPaired)
                ListRow(
                    OrbitIcons.Close, PhoneSetupCopy.UNPAIR,
                    titleColor = if (paired) OrbitTheme.colors.bad else OrbitTheme.colors.ink3,
                    tone = if (paired) TileTone.Bad else TileTone.Neutral,
                    onClick = if (paired) ({ confirmUnpair = true }) else null,
                )
            }
            DetailNote(
                PhoneSetupCopy.usageSummary(status.helperRestart),
                PhoneSetupCopy.usageNote(status.helperRestart),
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
    if (confirmUnpair) {
        OrbitDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text(PhoneSetupCopy.UNPAIR_TITLE) },
            text = { Text(PhoneSetupCopy.UNPAIR_BODY) },
            confirmButton = {
                TextButton({ confirmUnpair = false; onUnpair() }) { Text(PhoneSetupCopy.UNPAIR_CONFIRM, color = OrbitTheme.colors.bad) }
            },
            dismissButton = { TextButton({ confirmUnpair = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ---------- \u901a\u77e5 ----------
