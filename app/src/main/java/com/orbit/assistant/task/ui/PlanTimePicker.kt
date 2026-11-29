package com.orbit.assistant.task.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanDatePickerDialog(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    // DatePicker \u4ee5 UTC \u96f6\u70b9\u8868\u793a\u4e00\u5929
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag("plan-date-ok"),
                onClick = {
                    state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                },
            ) { Text(tr(R.string.done)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr(R.string.cancel)) } },
    ) {
        DatePicker(state, Modifier.testTag("plan-date-picker"), showModeToggle = false)
    }
}

/**
 * \u949f\u70b9\u9009\u62e9:\u6eda\u8f6e\u3002\u5c0f\u65f6\u5236\u8ddf\u7cfb\u7edf\u8bbe\u7f6e([use24Hour] \u7531\u8c03\u7528\u65b9\u6309 `DateFormat.is24HourFormat` \u4f20\u5165),\u8fd9\u91cc\u4e0d\u53e6\u7ed9\u5f00\u5173;
 * 12 \u5c0f\u65f6\u5236\u7684\u4e0a\u5348/\u4e0b\u5348\u7528\u754c\u9762\u8bed\u8a00\u7684\u5199\u6cd5,\u653e\u5728\u5c0f\u65f6\u524d\u8fd8\u662f\u540e\u4e5f\u8ddf\u8bed\u8a00\u3002\u6570\u5b57\u987a\u5e8f\u56fa\u5b9a\u4ece\u5de6\u5230\u53f3(\u949f\u70b9\u5728 RTL \u8bed\u8a00\u91cc\u4e5f\u8fd9\u4e48\u5199)\u3002
 */
@Composable
internal fun PlanTimePickerDialog(
    initial: LocalTime,
    title: String,
    use24Hour: Boolean,
    onDismiss: () -> Unit,
    onPicked: (LocalTime) -> Unit,
) {
    val locale = uiLocale()
    val start = PlanTimeFormat.to12Hour(initial)
    var hour24 by remember(initial) { mutableIntStateOf(initial.hour) }
    var hour12Index by remember(initial) { mutableIntStateOf(start.hour12 - 1) }
    var amPmIndex by remember(initial) { mutableIntStateOf(if (start.isPm) 1 else 0) }
    var minute by remember(initial) { mutableIntStateOf(initial.minute) }
    val periodFirst = remember(locale) { PlanTimeFormat.dayPeriodFirst(locale) }
    val periods = remember(locale) { PlanTimeFormat.amPm(locale) }

    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (use24Hour) {
                        NumberWheel(24, hour24, "plan-time-hour", { hour24 = it }, Modifier.weight(1f))
                        Colon()
                        NumberWheel(60, minute, "plan-time-minute", { minute = it }, Modifier.weight(1f))
                    } else {
                        val period: @Composable RowScope.() -> Unit = {
                            LabelWheel(periods, amPmIndex, "plan-time-ampm", { amPmIndex = it }, Modifier.weight(1f))
                        }
                        if (periodFirst) { period(); Spacer(Modifier.width(6.dp)) }
                        LabelWheel(
                            (1..12).map { String.format(Locale.ROOT, "%d", it) }, hour12Index, "plan-time-hour12",
                            { hour12Index = it }, Modifier.weight(1f),
                        )
                        Colon()
                        NumberWheel(60, minute, "plan-time-minute", { minute = it }, Modifier.weight(1f))
                        if (!periodFirst) { Spacer(Modifier.width(6.dp)); period() }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.fillMaxWidth().testTag("plan-time-ok"),
                onClick = {
                    onPicked(
                        if (use24Hour) LocalTime.of(hour24, minute)
                        else PlanTimeFormat.from12Hour(hour12Index + 1, minute, amPmIndex == 1),
                    )
                },
            ) { Text(tr(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
private fun Colon() {
    Text(":", style = OrbitType.Title, color = OrbitTheme.colors.ink3, modifier = Modifier.padding(horizontal = 6.dp))
}

/** \u6bcf\u683c 48dp:\u65e2\u662f\u6eda\u8f6e\u7684\u884c\u9ad8,\u4e5f\u662f\u70b9\u6309\u4e00\u683c\u7684\u6700\u5c0f\u89e6\u63a7\u5c3a\u5bf8\u3002 */
private val WheelItem = 48.dp

@Composable
private fun NumberWheel(count: Int, initial: Int, tag: String, onValueChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val labels = remember(count) { List(count) { String.format(Locale.ROOT, "%02d", it) } }
    LabelWheel(labels, initial, tag, onValueChange, modifier)
}

@Composable
private fun LabelWheel(
    labels: List<String>,
    initial: Int,
    tag: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    val itemPx = with(LocalDensity.current) { WheelItem.roundToPx() }
    val last = (labels.size - 1).coerceAtLeast(0)
    val scroll = rememberScrollState(initial.coerceIn(0, last) * itemPx)
    val scope = rememberCoroutineScope()
    val selected by remember(labels.size, itemPx) {
        derivedStateOf { (scroll.value.toFloat() / itemPx).roundToInt().coerceIn(0, last) }
    }
    // \u677e\u624b\u540e\u5438\u9644\u5230\u6700\u8fd1\u7684\u4e00\u683c
    LaunchedEffect(scroll, itemPx, labels.size) {
        snapshotFlow { scroll.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) {
                val target = selected * itemPx
                if (scroll.value != target) scroll.animateScrollTo(target)
            }
        }
    }
    LaunchedEffect(selected) { onValueChange(selected) }
    Box(modifier.height(WheelItem * 5f), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(WheelItem).background(c.fill, OrbitShapes.Tile))
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).testTag(tag),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(WheelItem * 2f))
            labels.forEachIndexed { index, text ->
                Box(
                    Modifier.fillMaxWidth().height(WheelItem)
                        .clip(OrbitShapes.Tile)
                        .clickable { scope.launch { scroll.animateScrollTo(index * itemPx) } }
                        .testTag("$tag-$index"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text,
                        style = OrbitType.Title.copy(fontFeatureSettings = "tnum"),
                        fontWeight = if (index == selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (index == selected) c.ink else c.ink3,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(WheelItem * 2f))
        }
    }
}
