package com.orbit.assistant.core.trigger

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * \u5141\u8bb8\u6a21\u578b\u4efb\u52a1\u6267\u884c\u7684\u5f53\u5730\u65f6\u95f4\u6bb5\uff0c\u5206\u949f\u4ece 0 \u5230 1440\uff1b[endMinute] \u5c0f\u4e8e [startMinute] \u65f6\u8de8\u8fc7\u5348\u591c\u3002
 * [days] \u662f\u7a97\u53e3\u5f00\u59cb\u65e5\uff0c1 \u5230 7 \u5bf9\u5e94\u5468\u4e00\u5230\u5468\u65e5\uff0c\u7a7a\u8868\u793a\u6bcf\u5929\u300200:00–24:00 \u53ef\u8868\u793a\u5168\u5929\u3002
 */
@Serializable
data class ExecutionWindow(
    val startMinute: Int,
    val endMinute: Int,
    val days: List<Int> = emptyList(),
)

fun isValidExecutionWindow(window: ExecutionWindow): Boolean =
    window.startMinute in 0..1439 && window.endMinute in 0..1440 &&
        window.startMinute != window.endMinute && window.days.all { it in 1..7 } &&
        window.days == window.days.distinct().sorted()

private val WEEKDAYS = (1..5).toList()
private val WEEKEND = listOf(6, 7)

/**
 * DeepSeek \u516c\u5e03\u7684\u5de5\u4f5c\u65e5\u5cf0\u6bb5\u4e3a 01:00–04:00\u300106:00–10:00 UTC\uff0c\u5176\u4f59\u65f6\u95f4\u4e0e\u5468\u672b\u534a\u4ef7\u3002
 * \u6cd5\u5b9a\u8282\u5047\u65e5\u4e5f\u5168\u5929\u534a\u4ef7\uff0c\u4f46\u4e0d\u5185\u7f6e\u4f1a\u66f4\u65b0\u7684\u8282\u5047\u65e5\u8868\uff1b\u8fd9\u91cc\u4fdd\u5b88\u5730\u4ecd\u6309\u666e\u901a\u5de5\u4f5c\u65e5\u907f\u5f00\u5cf0\u6bb5\u3002
 */
val DEEPSEEK_OFF_PEAK_WINDOWS = listOf(
    ExecutionWindow(0, 60, WEEKDAYS),
    ExecutionWindow(4 * 60, 6 * 60, WEEKDAYS),
    ExecutionWindow(10 * 60, 24 * 60, WEEKDAYS),
    ExecutionWindow(0, 24 * 60, WEEKEND),
)
const val DEEPSEEK_OFF_PEAK_ZONE = "UTC"

private fun localMinuteAt(date: LocalDate, minute: Int, zone: ZoneId): Long = when (minute) {
    0 -> date.atStartOfDay(zone).toInstant().toEpochMilli()
    24 * 60 -> date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    else -> date.atTime(LocalTime.of(minute / 60, minute % 60)).atZone(zone).toInstant().toEpochMilli()
}

/** [atMs] \u5df2\u5728\u7a97\u53e3\u5185\u5c31\u539f\u6837\u8fd4\u56de\uff0c\u5426\u5219\u8fd4\u56de\u4e0b\u4e00\u6b21\u5f00\u7a97\uff1b\u5f00\u59cb\u65e5\u5c5e\u4e8e\u524d\u4e00\u5929\u65f6\u4e5f\u8ba1\u5165\u8de8\u5348\u591c\u7a97\u53e3\u3002 */
fun nextExecutionWindowAt(windows: List<ExecutionWindow>, zone: String, atMs: Long): Long {
    require(windows.isNotEmpty() && windows.all(::isValidExecutionWindow))
    val zoneId = ZoneId.of(zone)
    val firstDate = Instant.ofEpochMilli(atMs).atZone(zoneId).toLocalDate().minusDays(1)
    var best: Long? = null
    repeat(11) { offset ->
        val openingDate = firstDate.plusDays(offset.toLong())
        for (window in windows) {
            if (window.days.isNotEmpty() && openingDate.dayOfWeek.value !in window.days) continue
            val opens = localMinuteAt(openingDate, window.startMinute, zoneId)
            val endDate = if (window.endMinute > window.startMinute) openingDate else openingDate.plusDays(1)
            val closes = localMinuteAt(endDate, window.endMinute, zoneId)
            if (opens >= closes) continue
            val candidate = when {
                atMs < opens -> opens
                atMs < closes -> atMs
                else -> null
            }
            if (candidate != null && (best == null || candidate < best!!)) best = candidate
        }
    }
    return checkNotNull(best) { "execution window has no future opening" }
}

fun isWithinExecutionWindow(windows: List<ExecutionWindow>, zone: String, atMs: Long): Boolean =
    windows.isNotEmpty() && nextExecutionWindowAt(windows, zone, atMs) == atMs

/** UI \u4e0e schedule_task \u5171\u7528\u7684\u81ea\u5b9a\u4e49 HH:mm \u7a97\u53e3\uff1b\u7ed3\u675f\u53ef\u5199 24:00\uff0c\u8d77\u6b62\u76f8\u540c\u4f1a\u88ab\u62d2\u7edd\u3002 */
fun customExecutionWindow(start: String, end: String): ExecutionWindow {
    fun minute(raw: String, allowEndOfDay: Boolean): Int {
        val text = raw.trim()
        if (allowEndOfDay && text == "24:00") return 24 * 60
        val clock = normalizedCalendarTimes(listOf(text)).single()
        return LocalTime.parse(clock).let { it.hour * 60 + it.minute }
    }
    val startMinute = minute(start, allowEndOfDay = false)
    val endMinute = minute(end, allowEndOfDay = true)
    require(startMinute != endMinute) { "execution window must have a positive duration" }
    return ExecutionWindow(startMinute, endMinute)
}

fun formatExecutionWindowMinute(minute: Int): String =
    if (minute == 24 * 60) "24:00" else "%02d:%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)
