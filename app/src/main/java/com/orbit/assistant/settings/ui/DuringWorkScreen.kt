package com.orbit.assistant.settings.ui

import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.R
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.orbit.assistant.settings.DeviceAccessSettings
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.ui.components.OrbitSwitch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.core.model.usage.TokenBudgetLimits
import com.orbit.assistant.device.ui.DeviceAccessSection

/**
 * \u8bbe\u7f6e › \u4efb\u52a1\u8fd0\u884c:\u81ea\u4e3b\u6a21\u5f0f\u9ed8\u8ba4\u5173;\u5c4f\u5e55\u5e38\u4eae\u3001\u88ab\u64cd\u4f5c\u7684 App \u9759\u97f3\u9ed8\u8ba4\u5f00,\u53ef\u4ee5\u5173;[parallel] \u4e0d\u4e3a\u7a7a(\u5b9e\u9a8c\u5f00\u5173\u6253\u5f00\u4e86)\u65f6\u591a\u4e00\u884c\u540c\u65f6\u8fdb\u884c\u7684\u4efb\u52a1\u6570\u3002
 * \u4e0b\u9762\u4e00\u7ec4\u662f\u64cd\u4f5c\u8282\u594f:\u5feb / \u6807\u51c6(\u9ed8\u8ba4) / \u50cf\u4eba,\u9009\u4e86\u4e0b\u4e00\u4e2a\u4efb\u52a1\u8d77\u751f\u6548\u3002
 * [deviceAccess] \u975e\u7a7a\u65f6\u6302\u300c\u9501\u5c4f\u65f6\u8fd0\u884c\u672c\u673a\u4efb\u52a1\u300d\u4e00\u7ec4:\u4e0e\u300c\u8fde\u63a5\u7535\u8111\u300d\u7684\u8fdc\u7a0b\u5f00\u5173\u4e92\u4e0d\u5f71\u54cd,\u51ed\u636e\u7f16\u8f91\u533a\u5171\u7528\u3002
 * [scrollState] \u7531\u5207\u9875\u7684\u4e00\u65b9\u7ed9\u8fdb\u6765,\u4ece\u300c\u64cd\u4f5c\u8282\u594f\u300d\u56de\u6765\u624d\u505c\u5728\u539f\u6765\u7684\u4f4d\u7f6e\u3002
 */
@Composable
fun DuringWorkScreen(
    keepScreenOn: Boolean, onKeepScreenOn: (Boolean) -> Unit,
    muteTarget: Boolean, onMuteTarget: (Boolean) -> Unit,
    parallel: ParallelSetting?, onParallelMax: (Int) -> Unit, onBack: () -> Unit,
    pocketGuard: Boolean = false, onPocketGuard: (Boolean) -> Unit = {},
    pocketCompletionLock: Boolean = false, onPocketCompletionLock: (Boolean) -> Unit = {},
    autonomous: Boolean = false, onAutonomous: (Boolean) -> Unit = {},
    operatingPace: OperatingPace = OperatingPace.DEFAULT, onOperatingPace: (OperatingPace) -> Unit = {},
    onOpenAppPace: () -> Unit = {},
    selfConfig: Boolean = false, onSelfConfig: (Boolean) -> Unit = {},
    selfOperate: Boolean = false, onSelfOperate: (Boolean) -> Unit = {},
    pipOperate: Boolean = false, onPipOperate: (Boolean) -> Unit = {},
    externalSchedule: Boolean = false, onExternalSchedule: (Boolean) -> Unit = {},
    stepLimit: Int? = null, onStepLimit: (Int?) -> Unit = {},
    triggerRunMinutes: Int? = null, onTriggerRunMinutes: (Int?) -> Unit = {},
    sandboxBudgetMinutes: Int = 30, onSandboxBudgetMinutes: (Int) -> Unit = {},
    attachmentMaxMb: Int = 200, onAttachmentMaxMb: (Int) -> Unit = {},
    workspaceMaxGb: Int = 4, onWorkspaceMaxGb: (Int) -> Unit = {},
    tokenBudget: Long? = null, onTokenBudget: (Long?) -> Unit = {},
    showTaskCost: Boolean = false, onShowTaskCost: (Boolean) -> Unit = {},
    deviceAccess: DeviceAccessSettings? = null,
    scrollState: ScrollState = rememberScrollState(),
) {
    val context = LocalContext.current
    var editingLimit by remember { mutableStateOf(false) }
    var editingTriggerLimit by remember { mutableStateOf(false) }
    var customLimit by remember { mutableStateOf("") }
    var editingTokenBudget by remember { mutableStateOf(false) }
    var customTokenBudget by remember { mutableStateOf("") }
    PageScaffold(stringResource(R.string.settings_during_work), onBack, scrollState = scrollState) {
        GroupLabel(AutonomyCopy.GROUP)
        GroupCard {
            ListRow(null, AutonomyCopy.TITLE, note = AutonomyCopy.SUBTITLE, first = true, onClick = { onAutonomous(!autonomous) }) {
                OrbitSwitch(autonomous, onAutonomous, Modifier.testTag("work-autonomous"))
            }
        }
        GroupCard {
            ListRow(OrbitIcons.Sun, stringResource(R.string.settings_keep_on), first = true, onClick = { onKeepScreenOn(!keepScreenOn) }) {
                OrbitSwitch(keepScreenOn, onKeepScreenOn, Modifier.testTag("work-keep-screen-on"))
            }
            val pocketAvailable = remember { com.orbit.assistant.pocket.PocketGuardManager.sensorsAvailable(context) }
            ListRow(OrbitIcons.Shield, stringResource(R.string.pocket_guard_title), note = stringResource(if (pocketAvailable) R.string.pocket_guard_summary else R.string.pocket_guard_unavailable), onClick = { if (pocketAvailable || pocketGuard) onPocketGuard(!pocketGuard) }) {
                OrbitSwitch(pocketGuard, onPocketGuard, Modifier.testTag("work-pocket-guard"), enabled = pocketAvailable || pocketGuard)
            }
            ListRow(OrbitIcons.Lock, stringResource(R.string.pocket_completion_lock_title), note = stringResource(if (pocketAvailable) R.string.pocket_completion_lock_summary else R.string.pocket_guard_unavailable), onClick = { if (pocketAvailable || pocketCompletionLock) onPocketCompletionLock(!pocketCompletionLock) }) {
                OrbitSwitch(pocketCompletionLock, onPocketCompletionLock, Modifier.testTag("work-pocket-completion-lock"), enabled = pocketAvailable || pocketCompletionLock)
            }
            ListRow(OrbitIcons.Mute, stringResource(R.string.settings_mute), onClick = { onMuteTarget(!muteTarget) }) {
                OrbitSwitch(muteTarget, onMuteTarget, Modifier.testTag("work-mute-target"))
            }
            ListRow(
                OrbitIcons.Clock, stringResource(R.string.settings_step_limit),
                onClick = { customLimit = stepLimit?.takeIf { it !in STEP_LIMIT_PRESETS }?.toString().orEmpty(); editingLimit = true },
            ) {
                RowValue(stepLimit?.let { trPlural(R.plurals.chat_steps_n, it) } ?: stringResource(R.string.settings_step_limit_off))
                RowChevron()
            }
            ListRow(
                OrbitIcons.Clock, stringResource(R.string.settings_trigger_run_limit),
                onClick = { editingTriggerLimit = true },
            ) {
                RowValue(triggerRunMinutes?.let { trPlural(R.plurals.settings_trigger_run_minutes_n, it) } ?: stringResource(R.string.settings_step_limit_off))
                RowChevron()
            }
            TierSettingRow(R.string.settings_sandbox_budget, R.string.settings_sandbox_budget_sub, FeatureFlags.SANDBOX_BUDGET_MINUTES,
                R.plurals.settings_sandbox_budget_minutes_n, sandboxBudgetMinutes, onSandboxBudgetMinutes)
            TierSettingRow(R.string.settings_attachment_file_limit, R.string.settings_attachment_file_limit_sub, FeatureFlags.ATTACHMENT_FILE_LIMIT_MB,
                R.plurals.settings_attachment_file_limit_mb_n, attachmentMaxMb, onAttachmentMaxMb)
            TierSettingRow(R.string.settings_workspace_size_limit, R.string.settings_workspace_size_limit_sub, FeatureFlags.WORKSPACE_LIMIT_GB,
                R.plurals.settings_workspace_size_limit_gb_n, workspaceMaxGb, onWorkspaceMaxGb)
            ListRow(
                OrbitIcons.Clock, stringResource(R.string.settings_task_token_budget),
                onClick = {
                    customTokenBudget = tokenBudget?.takeIf { it !in TokenBudgetLimits.PRESETS }?.toString().orEmpty()
                    editingTokenBudget = true
                },
            ) {
                RowValue(tokenBudget?.let(::tokenBudgetNumber) ?: stringResource(R.string.settings_token_budget_unlimited))
                RowChevron()
            }
            ListRow(
                null, stringResource(R.string.settings_show_task_cost),
                onClick = { onShowTaskCost(!showTaskCost) },
            ) {
                OrbitSwitch(showTaskCost, onShowTaskCost, Modifier.testTag("work-show-task-cost"))
            }
            parallel?.let { ParallelRow(it, onParallelMax) }
        }
        // \u9501\u5c4f\u65f6\u8fd0\u884c\u672c\u673a\u4efb\u52a1:\u72ec\u7acb\u5f00\u5173 + \u5171\u7528\u7684\u9501\u5c4f\u51ed\u636e\u7f16\u8f91\u533a(\u7ec4\u540d/\u811a\u6ce8\u8bf4\u6e05\u4e0e\u8fdc\u7a0b\u5f00\u5173\u4e92\u4e0d\u5f71\u54cd)
        deviceAccess?.let { DeviceAccessSection(it, localTasks = true) }
        if (editingLimit) StepLimitDialog(
            current = stepLimit,
            custom = customLimit,
            onCustom = { customLimit = it.filter(Char::isDigit).take(3) },
            onPick = { onStepLimit(it); editingLimit = false },
            onDismiss = { editingLimit = false },
        )
        if (editingTriggerLimit) TriggerRunLimitDialog(
            current = triggerRunMinutes,
            onPick = { onTriggerRunMinutes(it); editingTriggerLimit = false },
            onDismiss = { editingTriggerLimit = false },
        )
        if (editingTokenBudget) TokenBudgetDialog(
            title = stringResource(R.string.settings_task_token_budget),
            description = stringResource(R.string.settings_task_token_budget_sub),
            current = tokenBudget,
            custom = customTokenBudget,
            onCustom = { customTokenBudget = it.filter(Char::isDigit).take(9) },
            onPick = { onTokenBudget(it); editingTokenBudget = false },
            onDismiss = { editingTokenBudget = false },
        )
        // \u5141\u8bb8 Orbit \u6539\u81ea\u5df1\u7684\u8bbe\u7f6e:\u9ed8\u8ba4\u5173,\u6253\u5f00\u540e\u4efb\u52a1\u91cc\u624d\u6709 settings_list\u3001settings_set
        GroupCard {
            ListRow(
                OrbitIcons.Spark, stringResource(R.string.settings_self_config),
                note = stringResource(R.string.settings_self_config_sub),
                first = true,
                onClick = { onSelfConfig(!selfConfig) },
            ) {
                OrbitSwitch(selfConfig, onSelfConfig, Modifier.testTag("work-self-config"))
            }
        }
        // \u5141\u8bb8 Orbit \u64cd\u4f5c\u81ea\u5df1\u7684\u754c\u9762:\u9ed8\u8ba4\u5173;\u6253\u5f00\u540e\u4efb\u52a1\u91cc\u624d\u6709 orbit_open_screen/open_file/notify/copy
        GroupCard {
            ListRow(
                OrbitIcons.Screens, stringResource(R.string.settings_self_operate),
                note = stringResource(R.string.settings_self_operate_sub),
                first = true,
                onClick = { onSelfOperate(!selfOperate) },
            ) {
                OrbitSwitch(selfOperate, onSelfOperate, Modifier.testTag("work-self-operate"))
            }
        }
        // \u5141\u8bb8\u4f60\u5728\u5bf9\u8bdd\u91cc\u7684\u5c0f\u7a97\u76f4\u63a5\u64cd\u4f5c\u865a\u62df\u5c4f(\u70b9/\u6ed1/\u8fd4\u56de);\u9ed8\u8ba4\u5173,\u5f00\u7740\u65f6\u5c55\u5f00\u5c0f\u7a97\u5c31\u80fd\u76f4\u63a5\u70b9
        GroupCard {
            ListRow(
                OrbitIcons.Back, stringResource(R.string.settings_pip_operate),
                first = true,
                onClick = { onPipOperate(!pipOperate) },
            ) {
                OrbitSwitch(pipOperate, onPipOperate, Modifier.testTag("work-pip-operate"))
            }
        }
        // \u5141\u8bb8\u5916\u90e8\u811a\u672c\u7ecf\u5e7f\u64ad\u5efa\u5b9a\u65f6\u4efb\u52a1;\u9ed8\u8ba4\u5173,\u5f00\u7740\u65f6\u4ecd\u53d7\u6bcf\u5206\u949f\u9650\u6d41\u5e76\u6807\u8bb0\u6765\u6e90
        GroupCard {
            ListRow(
                OrbitIcons.Code, stringResource(R.string.settings_external_schedule),
                note = stringResource(R.string.settings_external_schedule_sub),
                first = true,
                onClick = { onExternalSchedule(!externalSchedule) },
            ) {
                OrbitSwitch(externalSchedule, onExternalSchedule, Modifier.testTag("work-external-schedule"))
            }
        }
        GroupLabel(stringResource(R.string.settings_pace))
        GroupCard {
            OperatingPace.entries.forEachIndexed { i, p ->
                RadioRow(paceLabel(p), selected = p == operatingPace, onClick = { onOperatingPace(p) }, note = paceDetail(p), first = i == 0)
            }
            // \u6309\u5e94\u7528\u8986\u76d6:\u5355\u4e2a App \u5355\u72ec\u8bbe\u5feb\u6162,\u6ca1\u8bbe\u7684\u8ddf\u7740\u4e0a\u9762\u9009\u7684\u5168\u5c40\u6863
            ListRow(
                null, stringResource(R.string.settings_pace_per_app), note = stringResource(R.string.settings_pace_per_app_sub),
                onClick = onOpenAppPace,
            )
        }
        FooterNote(stringResource(R.string.settings_pace_foot))
    }
}

/** \u6b65\u6570\u4e0a\u9650\u7684\u51e0\u4e2a\u73b0\u6210\u9009\u9879;\u522b\u7684\u6570\u5728\u8f93\u5165\u6846\u91cc\u586b\u3002 */
private val STEP_LIMIT_PRESETS = listOf(30, 60, 120, 240)

/** \u5b9a\u65f6\u4efb\u52a1\u6700\u957f\u8fd0\u884c\u65f6\u95f4:\u4e0d\u9650\u5236\u6216\u51e0\u6863\u5206\u949f\u6570,\u9009\u4e86\u5c31\u751f\u6548\u3002 */
@Composable
private fun TriggerRunLimitDialog(current: Int?, onPick: (Int?) -> Unit, onDismiss: () -> Unit) {
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_trigger_run_limit)) },
        text = {
            Column {
                Text(stringResource(R.string.settings_trigger_run_limit_sub), Modifier.padding(bottom = 8.dp))
                RadioRow(stringResource(R.string.settings_step_limit_off), selected = current == null, onClick = { onPick(null) }, first = true)
                FeatureFlags.TRIGGER_RUN_MINUTES.forEach { m ->
                    RadioRow(trPlural(R.plurals.settings_trigger_run_minutes_n, m), selected = current == m, onClick = { onPick(m) })
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun StepLimitDialog(
    current: Int?,
    custom: String,
    onCustom: (String) -> Unit,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val customValue = custom.toIntOrNull()?.takeIf { it in 1..FeatureFlags.MAX_TASK_STEP_LIMIT }
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_step_limit)) },
        text = {
            Column {
                Text(stringResource(R.string.settings_step_limit_sub), Modifier.padding(bottom = 8.dp))
                RadioRow(stringResource(R.string.settings_step_limit_off), selected = current == null, onClick = { onPick(null) }, first = true)
                STEP_LIMIT_PRESETS.forEach { n ->
                    RadioRow(trPlural(R.plurals.chat_steps_n, n), selected = current == n, onClick = { onPick(n) })
                }
                OrbitTextField(
                    value = custom, onValueChange = onCustom, singleLine = true,
                    label = { Text(stringResource(R.string.settings_step_limit_custom)) },
                    isError = custom.isNotEmpty() && customValue == null,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                if (custom.isNotEmpty() && customValue == null) {
                    Text(stringResource(R.string.settings_step_limit_invalid), Modifier.padding(top = 4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { customValue?.let(onPick) }, enabled = customValue != null) {
                Text(stringResource(R.string.settings_step_limit_custom_apply))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun paceLabel(p: OperatingPace): String = stringResource(
    when (p) {
        OperatingPace.FAST -> R.string.settings_pace_fast
        OperatingPace.STANDARD -> R.string.settings_pace_standard
        OperatingPace.HUMAN -> R.string.settings_pace_human
    },
)

@Composable
private fun paceDetail(p: OperatingPace): String = stringResource(
    when (p) {
        OperatingPace.FAST -> R.string.settings_pace_fast_detail
        OperatingPace.STANDARD -> R.string.settings_pace_standard_detail
        OperatingPace.HUMAN -> R.string.settings_pace_human_detail
    },
)

/** \u540c\u65f6\u8fdb\u884c\u51e0\u4e2a\u4efb\u52a1:\u8bbe\u5907\u4e0d\u652f\u6301\u65f6\u7070\u6389\u3001\u5199\u660e\u539f\u56e0,\u4e0a\u9650\u56fa\u5b9a\u4e3a 1\u3002 */
@Composable
private fun ParallelRow(p: ParallelSetting, onMax: (Int) -> Unit) {
    val supported = p.limit.reason == null
    ListRow(
        OrbitIcons.Phone, stringResource(R.string.settings_parallel),
        note = p.limit.reason ?: stringResource(R.string.settings_parallel_sub),
        titleColor = if (supported) OrbitTheme.colors.ink else OrbitTheme.colors.ink3,
    ) {
        if (!supported) {
            RowValue(trPlural(R.plurals.settings_count_tasks, 1))
            return@ListRow
        }
        Text(
            "−", Modifier.clickable(enabled = p.max > 1) { onMax(p.max - 1) }.padding(horizontal = 10.dp, vertical = 4.dp),
            style = OrbitType.Title, color = if (p.max > 1) OrbitTheme.colors.accent else OrbitTheme.colors.ink3,
        )
        RowValue(trPlural(R.plurals.settings_count_tasks, p.max))
        Text(
            "+", Modifier.clickable(enabled = p.max < 3) { onMax(p.max + 1) }.padding(horizontal = 10.dp, vertical = 4.dp),
            style = OrbitType.Title, color = if (p.max < 3) OrbitTheme.colors.accent else OrbitTheme.colors.ink3,
        )
    }
}

// ---------- \u60ac\u6d6e\u80f6\u56ca ----------
