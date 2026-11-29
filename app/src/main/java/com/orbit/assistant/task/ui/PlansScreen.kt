package com.orbit.assistant.task.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.orbit.assistant.core.trigger.CONDITION_COOLDOWN
import com.orbit.assistant.core.run.PauseFlag
import com.orbit.assistant.core.trigger.CONDITION_NOT_MET
import com.orbit.assistant.core.trigger.CONDITION_PLAN_EDITED
import com.orbit.assistant.core.trigger.ConditionNotify
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.TriggerSource
import com.orbit.assistant.core.trigger.TriggerSnapshot
import com.orbit.assistant.core.trigger.TriggerWindow
import com.orbit.assistant.core.trigger.TriggerWindowState
import com.orbit.assistant.core.trigger.canToggle
import com.orbit.assistant.core.trigger.toCopyPlanDraft
import com.orbit.assistant.core.trigger.upcoming
import com.orbit.assistant.task.ExactAlarmGuide
import com.orbit.assistant.task.TriggerRuntime
import com.orbit.assistant.ui.components.ActionSheet
import com.orbit.assistant.ui.components.BarIconButton
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.components.SheetAction
import com.orbit.assistant.ui.components.StateCard
import com.orbit.assistant.ui.components.SubPage
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import java.time.Instant
import com.orbit.assistant.i18n.uiLocale
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.orbit.assistant.chat.ui.draft
import com.orbit.assistant.settings.ui.models.refresh

/**
 * \u5df2\u4fdd\u5b58\u7684\u5b9a\u65f6\u4efb\u52a1:\u5206\u300c\u8fdb\u884c\u4e2d\u300d\u300c\u5df2\u505c\u7528\u300d\u4e24\u6bb5,\u6bcf\u6761\u4e09\u884c(\u505a\u4ec0\u4e48\u3001\u4ec0\u4e48\u65f6\u5019\u4e0e\u4e0b\u6b21\u3001\u4e0a\u6b21\u7ed3\u679c),\u53f3\u8fb9\u5f00\u5173\u3002
 * \u70b9\u4e00\u884c\u5347\u8d77\u64cd\u4f5c\u9762\u677f\uff0c\u53ef\u67e5\u770b\u6267\u884c\u8bb0\u5f55\u3002\u53f3\u4e0a\u89d2\u53ef\u624b\u52a8\u65b0\u5efa\uff1b\u4fdd\u5b58\u540e\u8ba9\u8c03\u5ea6\u5668\u91cd\u65b0\u5e03\u7f6e\u7cfb\u7edf\u95f9\u949f\u3002
 */
@Composable
fun PlansScreen(context: Context, onBack: () -> Unit, onOpenConversation: (String) -> Unit) {
    BackHandler(onBack = onBack)
    var snapshot by remember { mutableStateOf(TriggerRuntime.snapshot(context)) }
    var creating by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<TriggerDefinition?>(null) }
    var copying by remember { mutableStateOf<TriggerDefinition?>(null) }
    var deleting by remember { mutableStateOf<TriggerDefinition?>(null) }
    var acting by remember { mutableStateOf<TriggerDefinition?>(null) }
    var viewingHistory by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var segment by rememberSaveable { mutableIntStateOf(0) }
    val deviceAccess = remember(context) {
        (context.applicationContext as? com.orbit.assistant.OrbitApp)?.deviceAccess?.settings
    }
    // \u4ece\u7cfb\u7edf\u8bbe\u7f6e\u56de\u6765\u65f6\u91cd\u8bfb:\u521a\u5f00\u4e86\u6743\u9650,\u63d0\u793a\u5c31\u8be5\u6d88\u5931
    var exact by remember { mutableStateOf(TriggerRuntime.canScheduleExactly(context)) }
    LifecycleResumeEffect(Unit) {
        exact = TriggerRuntime.canScheduleExactly(context)
        snapshot = TriggerRuntime.snapshot(context)
        onPauseOrDispose {}
    }
    fun refresh() { snapshot = TriggerRuntime.snapshot(context) }
    fun act(block: () -> Unit = {}): Boolean =
        runCatching { block(); refresh(); error = null }
            .onFailure { error = it.message ?: tr(R.string.op_failed) }
            .isSuccess

    val (running, stopped) = snapshot.triggers.sortedBy { it.nextAtMs }.partition { it.enabled }
    val shown = if (segment == 0) running else stopped

    SubPage(
        tr(R.string.drawer_plans), onBack,
        right = {
            BarIconButton(OrbitIcons.Plus, tr(R.string.plans_add), {
                creating = ConversationStore.shared(context).newConversation()
            })
        },
    ) {
        if (!exact) {
            StateCard(
                OrbitIcons.Alarm, ExactAlarmGuide.TITLE, tr(R.string.plans_alarm_body),
                tone = TileTone.Warn,
            ) { OrbitButton(tr(R.string.turn_on_go), { act { context.startActivity(TriggerRuntime.exactAlarmSettings(context)) } }, kind = ButtonKind.Primary, size = ButtonSize.Small) }
        }
        SegmentedControl(
            listOf(tr(R.string.plans_running_n, running.size), tr(R.string.plans_stopped_n, stopped.size)), segment, { segment = it },
            tags = listOf("plans-segment-running", "plans-segment-stopped"),
        )
        error?.let { Text(it, Modifier.padding(top = 8.dp), style = OrbitType.Caption, color = OrbitTheme.colors.bad) }
        if (shown.isEmpty()) {
            GroupLabel("")
            EmptyNote(
                if (snapshot.triggers.isEmpty()) tr(R.string.plans_empty)
                else if (segment == 0) tr(R.string.plans_none_running) else tr(R.string.plans_none_stopped),
            )
        } else {
            GroupLabel(trPlural(R.plurals.settings_count_tasks, shown.size))
            GroupCard {
                shown.forEachIndexed { i, plan ->
                    val last = snapshot.windows.filter { it.triggerId == plan.id }.maxByOrNull { it.dueAtMs }
                    PlanRow(plan, last, first = i == 0, canToggle = plan.canToggle(snapshot.windows),
                        onClick = { acting = plan }, onToggle = { on -> act { TriggerRuntime.setEnabled(context, plan.id, on) } })
                }
            }
        }
        FooterNote(tr(R.string.plans_footer))
        // \u7cbe\u786e\u95f9\u949f\u6ca1\u5f00\u65f6\u9876\u4e0a\u5df2\u6709\u63d0\u793a\u5361,\u8fd9\u91cc\u53ea\u5217\u7535\u6c60\u548c\u89e3\u9501
        if (deviceAccess != null) ScreenOffSetupCard(deviceAccess, showAlarm = false)
    }

    acting?.let { plan ->
        ActionSheet(
            plan.reminderText ?: plan.goal,
            listOf(
                SheetAction(tr(R.string.plans_open_chat)) { onOpenConversation(plan.threadId) },
                SheetAction(tr(R.string.plans_run_history)) {
                    if (act()) viewingHistory = plan.id
                },
                SheetAction(tr(R.string.plans_run_now)) {
                    if (act { TriggerRuntime.runNow(context, plan.id) }) {
                        Toast.makeText(context, tr(R.string.plans_started_toast), Toast.LENGTH_SHORT).show()
                    }
                },
                SheetAction(tr(R.string.plans_edit_time)) { editing = plan },
                SheetAction(tr(R.string.plans_copy)) { copying = plan },
                SheetAction(tr(R.string.confirm_delete), destructive = true) { deleting = plan },
            ),
            onDismiss = { acting = null },
        )
    }

    viewingHistory?.let { id ->
        PlanRunHistoryDialog(snapshot, id, onDismiss = { viewingHistory = null })
    }

    creating?.let { threadId ->
        PlanEditorDialog(
            original = null,
            newThreadId = threadId,
            onDismiss = { creating = null },
            onSave = { plan ->
                if (act { TriggerRuntime.schedule(context, plan) }) creating = null
            },
            deviceAccess = deviceAccess,
        )
    }

    copying?.let { plan ->
        val draft = remember(plan.id) { plan.toCopyPlanDraft(System.currentTimeMillis()) }
        PlanEditorDialog(
            original = null,
            newThreadId = plan.threadId,
            onDismiss = { copying = null },
            onSave = { copy ->
                if (act { TriggerRuntime.schedule(context, copy) }) {
                    segment = if (copy.enabled) 0 else 1
                    copying = null
                }
            },
            initialDraft = draft,
            deviceAccess = deviceAccess,
        )
    }

    editing?.let { plan ->
        PlanEditorDialog(
            original = plan,
            newThreadId = plan.threadId,
            onDismiss = { editing = null },
            onSave = { updated ->
                if (act { TriggerRuntime.schedule(context, updated, replaceExisting = true) }) editing = null
            },
            deviceAccess = deviceAccess,
        )
    }
    deleting?.let { plan ->
        OrbitDialog(onDismissRequest = { deleting = null }, title = { Text(tr(R.string.plans_delete_title)) },
            text = { Text(plan.goal) },
            confirmButton = { TextButton(onClick = { act { TriggerRuntime.remove(context, plan.id) }; deleting = null }) {
                Text(tr(R.string.confirm_delete), color = OrbitTheme.colors.bad)
            } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr(R.string.cancel)) } })
    }
}

@Composable
private fun PlanRunHistoryDialog(snapshot: TriggerSnapshot, planId: String, onDismiss: () -> Unit) {
    val windows = remember(snapshot, planId) { snapshot.recentWindows(planId, 10) }
    val is24Hour = systemUses24Hour()
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.plans_run_history)) },
        text = {
            if (windows.isEmpty()) {
                Text(tr(R.string.plans_never_run))
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    windows.forEachIndexed { index, window ->
                        ListRow(
                            icon = null,
                            title = formatPlanTime(window.claimedAtMs, is24Hour),
                            subtitle = windowLabel(window),
                            first = index == 0,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(tr(R.string.ok_got_it)) } },
    )
}

@Composable
private fun PlanRow(plan: TriggerDefinition, last: TriggerWindow?, first: Boolean, canToggle: Boolean,
    onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    val status = when {
        plan.enabled -> tr(R.string.drawer_running)
        last?.state == TriggerWindowState.Delivered -> tr(R.string.plans_done)
        last?.state == TriggerWindowState.Skipped -> tr(R.string.plans_checked)
        last?.state == TriggerWindowState.Failed -> tr(R.string.step_failed)
        last?.state == TriggerWindowState.Unknown -> tr(R.string.plans_result_pending)
        else -> tr(R.string.chat_paused)
    }
    val repeat = when {
        plan.calendarTime != null -> {
            val days = if (plan.calendarDays.isEmpty()) tr(R.string.plans_every_day) else plan.calendarDays.joinToString(tr(R.string.list_sep)) {
                if (it in 1..7) java.time.DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.SHORT, uiLocale()) else "?"
            }
            "$days ${plan.calendarClocks().joinToString(tr(R.string.list_sep))} (${plan.calendarZone})"
        }
        plan.intervalMs != null -> trPlural(R.plurals.plans_every_minutes, (plan.intervalMs!! / 60_000).toInt())
        else -> tr(R.string.plans_once)
    }
    val is24Hour = systemUses24Hour()
    val nextMs = upcoming(plan, System.currentTimeMillis(), 1).firstOrNull() ?: plan.nextAtMs
    val when_ = if (plan.enabled) tr(R.string.plans_next, repeat, formatPlanTime(nextMs, is24Hour)) else "$repeat · $status"
    val subtitle = plan.conditionGoal?.let {
        tr(if (plan.notifyWhen == ConditionNotify.EachTimeMet) R.string.plans_condition_each else R.string.plans_condition, it, when_)
    } ?: when_
    val sourceSubtitle = "${planSourceLabel(plan.source)} · $subtitle"
    val c = OrbitTheme.colors
    val detailColor = when {
        last?.state == TriggerWindowState.Delivered -> c.ok
        !plan.enabled && last?.state == TriggerWindowState.Failed -> c.bad
        !plan.enabled && last?.state == TriggerWindowState.Unknown -> c.warn
        else -> c.ink3
    }
    ListRow(
        null, plan.reminderText ?: plan.goal, sourceSubtitle, first = first,
        detail = last?.let { lastResult(plan, it, is24Hour) } ?: tr(R.string.plans_never_run),
        detailColor = detailColor,
        onClick = onClick,
    ) { OrbitSwitch(plan.enabled, onToggle, enabled = canToggle) }
}

/** \u5217\u8868\u91cc\u7684\u65f6\u95f4:\u65e5\u671f\u7528\u754c\u9762\u8bed\u8a00\u7684\u4e2d\u7b49\u683c\u5f0f,\u949f\u70b9\u8ddf\u7cfb\u7edf\u7684 12/24 \u5c0f\u65f6\u5236\u3002 */
internal fun formatPlanTime(ms: Long, use24Hour: Boolean): String {
    val zdt = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(uiLocale()).format(zdt)
    return "$date ${PlanTimeFormat.formatTime(zdt.toLocalTime(), use24Hour, uiLocale())}"
}

/** \u8ba1\u5212\u662f\u8c01\u5efa\u7684,\u5217\u8868\u91cc\u6807\u51fa\u6765\u6e90\u597d\u8ffd\u6eaf\u3002 */
private fun planSourceLabel(source: TriggerSource): String = when (source) {
    TriggerSource.User -> tr(R.string.plans_source_user)
    TriggerSource.Model -> tr(R.string.plans_source_model)
    TriggerSource.External -> tr(R.string.plans_source_external)
}
/** \u4e0a\u6b21\u7ed3\u679c:\u65f6\u95f4\u3001\u7ed3\u679c;\u90a3\u6b21\u68c0\u67e5\u8bb0\u4e0b\u4e86\u503c\u65f6\u4e00\u8d77\u663e\u793a(\u68c0\u67e5\u5931\u8d25\u3001\u7ed3\u679c\u672a\u77e5\u7684\u90a3\u4e00\u6b21\u6ca1\u6709\u503c,\u4e0d\u62ff\u66f4\u65e9\u7684\u5145\u6570)\u3002 */
private fun lastResult(plan: TriggerDefinition, w: TriggerWindow, use24Hour: Boolean): String {
    val value = plan.lastValue?.takeIf { w.state in setOf(TriggerWindowState.Skipped, TriggerWindowState.ActionDispatched, TriggerWindowState.Delivered) }
    return if (value != null) tr(R.string.plans_last_value, formatPlanTime(w.dueAtMs, use24Hour), windowLabel(w), value)
    else tr(R.string.plans_last, formatPlanTime(w.dueAtMs, use24Hour), windowLabel(w))
}

private fun windowLabel(w: TriggerWindow): String = when (w.state) {
    TriggerWindowState.Delivered -> tr(R.string.plans_delivered)
    TriggerWindowState.Skipped -> when (w.reason) {
        CONDITION_NOT_MET -> tr(R.string.plans_not_met)
        CONDITION_COOLDOWN -> tr(R.string.plans_cooldown)
        CONDITION_PLAN_EDITED -> tr(R.string.trace_cancelled)
        PauseFlag.REASON -> tr(R.string.plans_skipped_paused)
        else -> tr(R.string.plans_unchanged)
    }
    TriggerWindowState.Failed -> tr(R.string.step_failed)
    TriggerWindowState.Unknown -> tr(R.string.plans_result_pending)
    TriggerWindowState.Claimed, TriggerWindowState.Dispatched, TriggerWindowState.ActionDispatched -> tr(R.string.plans_running_now)
}
