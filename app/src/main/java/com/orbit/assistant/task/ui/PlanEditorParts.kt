package com.orbit.assistant.task.ui

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.trigger.PlanValidation
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/** \u7f16\u8f91\u5668\u91cc\u6b63\u5728\u9009\u54ea\u4e2a\u949f\u70b9\u3002 */
internal sealed interface TimeTarget {
    data class FirstRun(val date: LocalDate) : TimeTarget
    data class Clock(val index: Int?) : TimeTarget
    data object WindowStart : TimeTarget
    data object WindowEnd : TimeTarget
}

/** \u4e00\u6bb5\u65f6\u957f\u7684\u672c\u5730\u5316\u5199\u6cd5(\u300c15 \u5206\u949f\u300d\u300c2 hr, 30 min\u300d),\u4ea4\u7ed9 ICU \u6309\u8bed\u8a00\u62fc\u3002 */
internal fun formatDuration(deltaMs: Long, locale: Locale): String {
    val parts = PlanTimeFormat.durationParts(deltaMs)
    val measures = buildList {
        if (parts.days > 0) add(Measure(parts.days, MeasureUnit.DAY))
        if (parts.hours > 0) add(Measure(parts.hours, MeasureUnit.HOUR))
        if (parts.minutes > 0 || isEmpty()) add(Measure(parts.minutes, MeasureUnit.MINUTE))
    }
    return MeasureFormat.getInstance(ULocale.forLocale(locale), MeasureFormat.FormatWidth.SHORT)
        .formatMeasures(*measures.toTypedArray())
}

/** \u65e5\u671f\u3001\u949f\u70b9\u90a3\u6837\u7684\u5927\u5757\u70b9\u6309\u533a:\u6574\u5757\u53ef\u70b9,\u81f3\u5c11 48dp \u9ad8\u3002 */
@Composable
internal fun PickerTapTile(
    icon: ImageVector,
    label: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = OrbitTheme.colors
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(OrbitShapes.Card)
            .background(c.fill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = c.ink2)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = OrbitType.Caption, color = c.ink3)
            Text(value, style = OrbitType.Body, fontWeight = FontWeight.Medium, color = c.ink)
        }
    }
}

/** \u4e00\u6392\u5c0f\u6309\u94ae:\u6309\u94ae\u672c\u8eab 32dp \u9ad8,\u5916\u9762\u5404\u7559\u51fa 48dp \u7684\u89e6\u63a7\u533a\u3002 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) { content() }
}

@Composable
internal fun Chip(text: String, selected: Boolean = false, tag: String? = null, onClick: () -> Unit) {
    OrbitButton(
        text, onClick,
        modifier = Modifier.minimumInteractiveComponentSize().then(if (tag != null) Modifier.testTag(tag) else Modifier),
        kind = if (selected) ButtonKind.Primary else ButtonKind.Tonal,
        size = ButtonSize.Small,
    )
}

/**
 * \u5feb\u6377\u65f6\u95f4:\u300c15 \u5206\u949f\u540e\u300d\u300c1 \u5c0f\u65f6\u540e\u300d\u300c\u4eca\u665a 9 \u70b9\u300d\u300c\u660e\u65e9 9 \u70b9\u300d\u3002\u73b0\u5728\u51e0\u70b9\u5728\u70b9\u4e0b\u53bb\u90a3\u4e00\u523b\u518d\u53d6,
 * \u4e0d\u7528\u7f16\u8f91\u5668\u6253\u5f00\u65f6\u7684\u65f6\u95f4(\u5f00\u7740\u7f16\u8f91\u5668\u653e\u4e00\u4f1a\u513f\u518d\u70b9,\u4e5f\u662f\u4ece\u70b9\u7684\u90a3\u4e00\u523b\u5f80\u540e\u7b97)\u3002
 */
@Composable
internal fun QuickTimeChips(zone: ZoneId, use24Hour: Boolean, locale: Locale, onPick: (LocalDateTime) -> Unit) {
    fun now() = Instant.now().atZone(zone).withSecond(0).withNano(0)
    val tonight = LocalTime.of(21, 0)
    val morning = LocalTime.of(9, 0)
    val showTonight = now().toLocalTime().isBefore(tonight)
    ChipRow {
        Chip(tr(R.string.plans_quick_in, formatDuration(15 * 60_000L, locale)), tag = "plan-quick-15m") {
            onPick(now().plusMinutes(15).toLocalDateTime())
        }
        Chip(tr(R.string.plans_quick_in, formatDuration(60 * 60_000L, locale)), tag = "plan-quick-1h") {
            onPick(now().plusHours(1).toLocalDateTime())
        }
        if (showTonight) {
            Chip(tr(R.string.plans_quick_tonight, PlanTimeFormat.formatTime(tonight, use24Hour, locale)), tag = "plan-quick-tonight") {
                val at = now()
                // \u7f16\u8f91\u5668\u5f00\u7740\u8fc7\u4e86 21 \u70b9\u518d\u70b9:\u6539\u6210\u660e\u665a,\u4e0d\u7ed9\u51fa\u4e00\u4e2a\u5df2\u7ecf\u8fc7\u53bb\u7684\u65f6\u95f4
                val day = if (at.toLocalTime().isBefore(tonight)) at.toLocalDate() else at.toLocalDate().plusDays(1)
                onPick(day.atTime(tonight))
            }
        }
        Chip(tr(R.string.plans_quick_tomorrow_morning, PlanTimeFormat.formatTime(morning, use24Hour, locale)), tag = "plan-quick-tomorrow") {
            onPick(now().toLocalDate().plusDays(1).atTime(morning))
        }
    }
}

/** \u6bcf\u5929/\u6bcf\u5468\u7684\u949f\u70b9:\u4e00\u4e2a\u949f\u70b9\u4e00\u5757,\u70b9\u949f\u70b9\u6539\u3001\u70b9\u53c9\u5220;\u6bcf\u4e2a\u70b9\u6309\u533a\u81f3\u5c11 48dp\u3002 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClockChips(
    entries: List<LocalTime>,
    use24Hour: Boolean,
    locale: Locale,
    onEdit: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onAdd: () -> Unit,
) {
    val c = OrbitTheme.colors
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        entries.forEachIndexed { index, time ->
            Row(
                Modifier.height(48.dp).clip(OrbitShapes.Card).background(c.fill),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.fillMaxHeight().clickable(role = Role.Button) { onEdit(index) }
                        .padding(start = 14.dp, end = 4.dp).testTag("plan-editor-clock-$index"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(OrbitIcons.Clock, null, Modifier.size(14.dp), tint = c.ink3)
                    Spacer(Modifier.width(6.dp))
                    Text(PlanTimeFormat.formatTime(time, use24Hour, locale), style = OrbitType.Body, color = c.ink2)
                }
                Box(
                    Modifier.fillMaxHeight().width(48.dp).clickable(role = Role.Button) { onRemove(index) }
                        .testTag("plan-editor-clock-remove-$index"),
                    contentAlignment = Alignment.Center,
                ) { Icon(OrbitIcons.Close, tr(R.string.plans_remove_time), Modifier.size(14.dp), tint = c.ink3) }
            }
        }
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
            OrbitButton(
                "\uff0b " + tr(R.string.plans_add_time),
                onAdd,
                modifier = Modifier.testTag("plan-editor-clock-add"),
                kind = ButtonKind.Tonal,
                size = ButtonSize.Small,
            )
        }
    }
}

@Composable
internal fun planValidationText(reason: PlanValidation): String = tr(when (reason) {
    PlanValidation.MissingContent -> R.string.plans_error_content
    PlanValidation.ContentTooLong -> R.string.plans_error_content_long
    PlanValidation.ConditionTooLong -> R.string.plans_error_condition_long
    PlanValidation.ReminderWithCondition -> R.string.plans_error_reminder_condition
    PlanValidation.InvalidFirstTime -> R.string.plans_error_time
    PlanValidation.TimeNotFuture -> R.string.plans_need_future
    PlanValidation.InvalidInterval -> R.string.plans_error_interval
    PlanValidation.InvalidClock -> R.string.plans_error_clock
    PlanValidation.InvalidZone -> R.string.plans_error_zone
    PlanValidation.InvalidWeekdays -> R.string.plans_error_weekdays
    PlanValidation.InvalidCooldown -> R.string.plans_error_cooldown
    PlanValidation.InvalidExecutionWindow -> R.string.plans_error_window
})
