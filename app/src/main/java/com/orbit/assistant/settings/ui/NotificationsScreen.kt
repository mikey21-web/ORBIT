package com.orbit.assistant.settings.ui

import android.app.TimePickerDialog
import android.text.format.DateFormat
import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.ui.components.OrbitSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.orbit.assistant.settings.ChannelRow
import com.orbit.assistant.settings.ScheduledQuietHours
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.settings.notificationOverview
import com.orbit.assistant.task.ParallelLimit
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import com.orbit.assistant.memory.ui.Link

/**
 * \u8bbe\u7f6e › \u901a\u77e5:\u663e\u793a\u7cfb\u7edf\u901a\u77e5\u9891\u9053\u72b6\u6001\uff0c\u5e76\u8bbe\u7f6e\u5b9a\u65f6\u4efb\u52a1\u7684\u514d\u6253\u6270\u65f6\u6bb5\u3002
 */
@Composable
fun NotificationsScreen(status: SystemStatus, onFix: (Fix) -> Unit, onBack: () -> Unit) {
    val o = status.notificationOverview()
    val context = LocalContext.current
    val flags = remember(context) { FeatureFlags.get(context) }
    var quietHours by remember(flags) { mutableStateOf(flags.scheduledQuietHours()) }
    fun updateQuietHours(hours: ScheduledQuietHours) {
        flags.setScheduledQuietHours(hours)
        quietHours = hours
    }
    PageScaffold(StatusCopy.NOTIFICATIONS, onBack) {
        GroupCard {
            ListRow(
                OrbitIcons.Bell, stringResource(R.string.settings_notif_master),
                first = true, tone = if (o.appAllowed) TileTone.Neutral else TileTone.Bad,
                onClick = if (o.appAllowed) null else ({ onFix(Fix.AllowNotifications) }),
            ) {
                if (o.appAllowed) RowValue(stringResource(R.string.settings_allowed), ValueTone.Ok) else RowValue(StatusCopy.HEADS_UP_ACTION, ValueTone.Link)
            }
        }
        GroupLabel(stringResource(R.string.settings_task_notifs))
        GroupCard {
            ChannelRowItem(StatusCopy.ATTENTION_CHANNEL, StatusCopy.NOTIF_ATTENTION_WHEN, o.attention, Fix.OpenAttentionChannel, onFix, first = true)
            ChannelRowItem(StatusCopy.RESULT_CHANNEL, StatusCopy.NOTIF_RESULT_WHEN, o.result, Fix.OpenResultChannel, onFix)
            ChannelRowItem(StatusCopy.PROGRESS_CHANNEL, StatusCopy.NOTIF_PROGRESS_WHEN, o.progress, Fix.OpenProgressChannel, onFix)
            if (status.sdkInt >= 36) {
                ListRow(OrbitIcons.Bell, stringResource(R.string.settings_live_task_updates),
                    note = stringResource(R.string.settings_live_task_updates_detail), onClick = { onFix(Fix.OpenLiveTaskSettings) }) {
                    RowChevron()
                }
            }
        }
        FooterNote(StatusCopy.NOTIF_FOOTER)
        GroupCard {
            ListRow(
                OrbitIcons.Mute, stringResource(R.string.settings_scheduled_quiet),
                first = true,
                onClick = { updateQuietHours(quietHours.copy(enabled = !quietHours.enabled)) },
            ) {
                OrbitSwitch(quietHours.enabled, { updateQuietHours(quietHours.copy(enabled = it)) },
                    Modifier.testTag("scheduled-quiet-switch"))
            }
            if (quietHours.enabled) {
                QuietHoursTimeRow(R.string.settings_scheduled_quiet_start, quietHours.start) {
                    updateQuietHours(quietHours.copy(start = it))
                }
                QuietHoursTimeRow(R.string.settings_scheduled_quiet_end, quietHours.end) {
                    updateQuietHours(quietHours.copy(end = it))
                }
            }
        }
        if (quietHours.enabled && quietHours.start == quietHours.end) {
            FooterNote(stringResource(R.string.settings_scheduled_quiet_equal))
        }
    }
}

@Composable
private fun QuietHoursTimeRow(label: Int, time: LocalTime, onChange: (LocalTime) -> Unit) {
    val context = LocalContext.current
    val title = stringResource(label)
    val use24HourClock = DateFormat.is24HourFormat(context)
    val locale = context.resources.configuration.locales[0]
    val pattern = DateFormat.getBestDateTimePattern(locale, if (use24HourClock) "Hm" else "hm")
    ListRow(OrbitIcons.Clock, title, onClick = {
        TimePickerDialog(context, { _, hour, minute -> onChange(LocalTime.of(hour, minute)) },
            time.hour, time.minute, use24HourClock).apply {
            setTitle(title)
            show()
        }
    }) {
        RowValue(DateTimeFormatter.ofPattern(pattern, locale).format(time))
        RowChevron()
    }
}

@Composable
private fun ChannelRowItem(title: String, whenText: String, row: ChannelRow, fix: Fix, onFix: (Fix) -> Unit, first: Boolean = false) {
    val (text, tone) = StatusCopy.channelLevelValue(row)
    ListRow(
        OrbitIcons.Bell, title, whenText, first = first,
        tone = if (row.warn) TileTone.Warn else TileTone.Neutral,
        onClick = { onFix(fix) },
    ) {
        RowValue(text, tone)
        RowChevron()
    }
}

// ---------- \u4efb\u52a1\u8fd0\u884c ----------

/** \u5e76\u884c\u4efb\u52a1\u7684\u8bbe\u7f6e:\u7528\u6237\u8bbe\u7684\u4e0a\u9650 [max](1–3),\u548c\u8bbe\u5907\u6b64\u523b\u5141\u8bb8\u7684 [limit]\u3002 */
data class ParallelSetting(val max: Int, val limit: ParallelLimit)
