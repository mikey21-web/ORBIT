package com.orbit.assistant.core.trigger

import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** \u624b\u52a8\u7f16\u8f91\u5668\u548c\u6a21\u578b\u7f16\u8f91\u5171\u7528\u7684\u91cd\u590d\u65b9\u5f0f\u3002 */
enum class PlanRepeat { Once, Interval, Daily, Weekly }

enum class PlanExecutionWindow { Anytime, DeepSeekOffPeak, Custom }

enum class PlanValidation {
    MissingContent,
    ContentTooLong,
    ConditionTooLong,
    ReminderWithCondition,
    InvalidFirstTime,
    TimeNotFuture,
    InvalidInterval,
    InvalidClock,
    InvalidZone,
    InvalidWeekdays,
    InvalidCooldown,
    InvalidExecutionWindow,
}

class PlanValidationException(val reason: PlanValidation) : IllegalArgumentException(reason.name)

/** \u9875\u9762\u4e0a\u7684\u539f\u59cb\u8f93\u5165\u96c6\u4e2d\u5728\u8fd9\u91cc\uff0c\u9884\u89c8\u548c\u6700\u7ec8\u4fdd\u5b58\u5fc5\u987b\u8d70\u540c\u4e00\u6b21\u8f6c\u6362\u89c4\u5219\u3002 */
data class PlanDraft(
    val content: String,
    val reminder: Boolean = false,
    val condition: String = "",
    val repeat: PlanRepeat = PlanRepeat.Once,
    val firstAt: String,
    val intervalMinutes: String = "60",
    val clock: String = "09:00",
    val zone: String,
    val executionZone: String = zone,
    val weekdays: Set<Int> = emptySet(),
    val whenIdle: Boolean = false,
    val enabled: Boolean = true,
    val notifyWhen: ConditionNotify = ConditionNotify.BecomesMet,
    val cooldownMinutes: String = "",
    val executionWindow: PlanExecutionWindow = PlanExecutionWindow.Anytime,
    val windowStart: String = "22:00",
    val windowEnd: String = "02:00",
)

private val EDIT_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
    .withResolverStyle(ResolverStyle.STRICT)

fun formatPlanEditorTime(atMs: Long, zone: String): String =
    EDIT_TIME.format(Instant.ofEpochMilli(atMs).atZone(ZoneId.of(zone)))

fun formatPlanEditorTime(at: LocalDateTime): String = EDIT_TIME.format(at)

/** \u7f16\u8f91\u6846\u91cc\u7684\u300c\u9996\u6b21\u6267\u884c\u300d\u8f6c\u6210\u5f53\u5730\u65e5\u671f\u65f6\u95f4;\u6a21\u578b\u5199\u4e0b\u7684 ISO \u65f6\u95f4\u4e5f\u8ba4,\u89e3\u6790\u4e0d\u4e86\u8fd4\u56de null\u3002 */
fun parsePlanEditorTime(text: String, zone: String): LocalDateTime? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val zoneId = runCatching { ZoneId.of(zone.trim()) }.getOrNull() ?: return null
    runCatching { Instant.parse(trimmed) }.getOrNull()?.let { return it.atZone(zoneId).toLocalDateTime() }
    return runCatching { LocalDateTime.parse(trimmed, EDIT_TIME) }.getOrNull()
}

private val PLAN_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/** \u7f16\u8f91\u6846\u91cc\u7684\u5f53\u5730\u65f6\u523b;\u53ea\u8981\u6709\u4e00\u6761\u586b\u9519\u5c31\u8fd4\u56de null,\u9875\u9762\u7ee7\u7eed\u8ba9\u7528\u6237\u6539\u539f\u6587\u3002 */
fun planClockEntries(text: String): List<LocalTime>? = runCatching {
    normalizedCalendarTimes(text.split(',', '\uff0c', '\u3001', ';', '\uff1b', '،', '\n')).map(LocalTime::parse)
}.getOrNull()

fun formatPlanClock(time: LocalTime): String = PLAN_CLOCK.format(time)

/** \u65f6\u95f4\u9009\u62e9\u5668\u5199\u56de\u7f16\u8f91\u6846:\u8865\u96f6\u3001\u53bb\u91cd\u3001\u6392\u5e8f,\u548c\u4fdd\u5b58\u65f6\u7684\u949f\u70b9\u89c4\u5219\u4e00\u81f4\u3002 */
fun normalizedClockText(times: List<LocalTime>): String =
    times.map(::formatPlanClock).distinct().sorted().joinToString(", ")

fun newPlanDraft(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): PlanDraft {
    val first = Instant.ofEpochMilli(nowMs).atZone(zone).plusHours(1).withSecond(0).withNano(0)
    return PlanDraft(
        content = "",
        firstAt = EDIT_TIME.format(first),
        zone = zone.id,
        weekdays = setOf(first.dayOfWeek.value),
    )
}

fun TriggerDefinition.toPlanDraft(): PlanDraft {
    val executionWindow = when {
        reminderText != null || executionWindows.isEmpty() -> PlanExecutionWindow.Anytime
        executionWindowZone == DEEPSEEK_OFF_PEAK_ZONE && executionWindows == DEEPSEEK_OFF_PEAK_WINDOWS -> PlanExecutionWindow.DeepSeekOffPeak
        else -> PlanExecutionWindow.Custom
    }
    val zone = calendarZone ?: executionWindowZone.takeIf { executionWindow == PlanExecutionWindow.Custom }
        ?: ZoneId.systemDefault().id
    val custom = executionWindows.firstOrNull().takeIf { executionWindow == PlanExecutionWindow.Custom }
    return PlanDraft(
        content = reminderText ?: goal,
        reminder = reminderText != null,
        condition = conditionGoal.orEmpty(),
        repeat = when {
            calendarTime != null && calendarDays.isEmpty() -> PlanRepeat.Daily
            calendarTime != null -> PlanRepeat.Weekly
            intervalMs != null -> PlanRepeat.Interval
            else -> PlanRepeat.Once
        },
        firstAt = formatPlanEditorTime(nextAtMs, zone),
        intervalMinutes = intervalMs?.let { (it / 60_000).toString() } ?: "60",
        clock = calendarClocks().takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "09:00",
        zone = zone,
        executionZone = executionWindowZone.takeIf { executionWindow == PlanExecutionWindow.Custom } ?: zone,
        weekdays = calendarDays.toSet(),
        whenIdle = idleOnly,
        enabled = enabled,
        notifyWhen = notifyWhen,
        cooldownMinutes = cooldownMs?.let { (it / 60_000).toString() }.orEmpty(),
        executionWindow = executionWindow,
        windowStart = custom?.let { formatExecutionWindowMinute(it.startMinute) } ?: "22:00",
        windowEnd = custom?.let { formatExecutionWindowMinute(it.endMinute) } ?: "02:00",
    )
}

fun TriggerDefinition.toCopyPlanDraft(nowMs: Long): PlanDraft {
    val draft = toPlanDraft()
    val firstAt = when {
        draft.repeat == PlanRepeat.Daily || draft.repeat == PlanRepeat.Weekly -> draft.firstAt
        nextAtMs > nowMs -> copyFirstAt(nextAtMs, draft.zone)
        intervalMs != null -> copyFirstAt(upcoming(this, nowMs + 1, 1).single(), draft.zone)
        else -> newPlanDraft(nowMs, ZoneId.of(draft.zone)).firstAt
    }
    return draft.copy(firstAt = firstAt, enabled = false)
}

/**
 * \u590d\u5236\u65f6\u300c\u9996\u6b21\u6267\u884c\u300d\u7528\u9875\u9762\u4e0a\u7684\u5f53\u5730\u65f6\u95f4\u683c\u5f0f;\u5e26\u79d2\u7684\u8ba1\u5212\u5411\u4e0a\u53d6\u6574\u5230\u4e0b\u4e00\u5206\u949f,
 * \u514d\u5f97\u622a\u6389\u79d2\u540e\u843d\u5230\u5f53\u524d\u65f6\u523b\u4e4b\u524d,\u4fdd\u5b58\u65f6\u88ab\u5224\u6210\u300c\u65f6\u95f4\u4e0d\u5728\u5c06\u6765\u300d\u3002
 */
private fun copyFirstAt(atMs: Long, zone: String): String {
    val time = Instant.ofEpochMilli(atMs).atZone(ZoneId.of(zone))
    val rounded = if (time.second == 0 && time.nano == 0) atMs
        else time.withSecond(0).withNano(0).plusMinutes(1).toInstant().toEpochMilli()
    return formatPlanEditorTime(rounded, zone)
}

/**
 * \u628a\u8868\u5355\u53d8\u6210\u53ef\u6301\u4e45\u5316\u7684\u8ba1\u5212\u3002\u7f16\u8f91\u65f6\u53ea\u66ff\u6362\u8868\u5355\u8d1f\u8d23\u7684\u5b57\u6bb5\uff0c\u4fdd\u7559 ID\u3001\u5bf9\u8bdd\u548c\u6267\u884c\u8d26\u672c\uff1b
 * \u6761\u4ef6\u8bed\u4e49\u6539\u53d8\u540e\u65e7\u503c\u4e0d\u80fd\u7ee7\u7eed\u4f5c\u4e3a\u65b0\u6761\u4ef6\u7684\u6bd4\u8f83\u57fa\u7ebf\u3002
 */
fun editedTrigger(
    draft: PlanDraft,
    original: TriggerDefinition?,
    newId: String,
    newThreadId: String,
    nowMs: Long,
    source: TriggerSource = TriggerSource.User,
): TriggerDefinition {
    val content = draft.content.trim()
    if (content.isEmpty()) invalid(PlanValidation.MissingContent)
    if (content.length > if (draft.reminder) 2_000 else 4_000) invalid(PlanValidation.ContentTooLong)
    val condition = draft.condition.trim().ifEmpty { null }
    if ((condition?.length ?: 0) > 2_000) invalid(PlanValidation.ConditionTooLong)
    if (draft.reminder && condition != null) invalid(PlanValidation.ReminderWithCondition)
    val zone = try { ZoneId.of(draft.zone.trim()) } catch (e: Exception) {
        invalid(PlanValidation.InvalidZone)
    }
    val execution = when {
        draft.reminder || draft.executionWindow == PlanExecutionWindow.Anytime -> null
        draft.executionWindow == PlanExecutionWindow.DeepSeekOffPeak ->
            DEEPSEEK_OFF_PEAK_ZONE to DEEPSEEK_OFF_PEAK_WINDOWS
        else -> try {
            ZoneId.of(draft.executionZone.trim()).id to listOf(customExecutionWindow(draft.windowStart, draft.windowEnd))
        } catch (e: Exception) {
            invalid(PlanValidation.InvalidExecutionWindow)
        }
    }
    val nextAt: Long
    var intervalMs: Long? = null
    var calendarTime: String? = null
    var calendarTimes: List<String> = emptyList()
    var calendarZone: String? = null
    var calendarDays: List<Int> = emptyList()
    when (draft.repeat) {
        PlanRepeat.Once, PlanRepeat.Interval -> {
            val firstAt = draft.firstAt.trim()
            // \u8868\u5355\u53ea\u663e\u793a\u5230\u5206\u949f\uff1b\u5f53\u5730\u65f6\u95f4\u548c\u65f6\u533a\u672a\u4fee\u6539\u65f6\u4fdd\u7559\u539f\u8ba1\u5212\u7684\u79d2\u4e0e\u6beb\u79d2\u3002
            val originalTime = original?.takeIf {
                it.calendarTime == null && zone.id == it.toPlanDraft().zone &&
                    firstAt == formatPlanEditorTime(it.nextAtMs, zone.id)
            }?.nextAtMs
            nextAt = originalTime ?: try {
                // \u6a21\u578b\u6cbf\u7528 ISO \u65f6\u95f4\u4ee5\u4fdd\u7559\u79d2\u548c\u504f\u79fb\uff1b\u9875\u9762\u7ee7\u7eed\u4f7f\u7528\u5f53\u5730 yyyy-MM-dd HH:mm\u3002
                runCatching { Instant.parse(firstAt).toEpochMilli() }.getOrElse {
                    LocalDateTime.parse(firstAt, EDIT_TIME).atZone(zone).toInstant().toEpochMilli()
                }
            } catch (e: Exception) {
                invalid(PlanValidation.InvalidFirstTime)
            }
            if (draft.repeat == PlanRepeat.Interval) {
                val minutes = draft.intervalMinutes.trim().toLongOrNull()
                if (minutes == null || minutes !in 1..525_600) invalid(PlanValidation.InvalidInterval)
                intervalMs = minutes * 60_000
            }
            val unchangedTime = original != null && original.calendarTime == null &&
                original.nextAtMs == nextAt && original.intervalMs == intervalMs &&
                (!draft.enabled || original.enabled)
            if (nextAt <= nowMs && !unchangedTime) invalid(PlanValidation.TimeNotFuture)
        }
        PlanRepeat.Daily, PlanRepeat.Weekly -> {
            val days = if (draft.repeat == PlanRepeat.Weekly) draft.weekdays.sorted() else emptyList()
            if (draft.repeat == PlanRepeat.Weekly && (days.isEmpty() || days.any { it !in 1..7 })) {
                invalid(PlanValidation.InvalidWeekdays)
            }
            val clocks = try {
                normalizedCalendarTimes(draft.clock.split(',', '\uff0c', '\u3001', ';', '\uff1b', '،', '\n'))
            } catch (e: Exception) {
                invalid(PlanValidation.InvalidClock)
            }
            nextAt = nextCalendarAt(clocks, zone.id, days, nowMs)
            calendarTime = clocks.first()
            calendarTimes = clocks.takeIf { it.size > 1 }.orEmpty()
            calendarZone = zone.id
            calendarDays = days
        }
    }
    val cooldownMs = if (condition != null && draft.cooldownMinutes.isNotBlank()) {
        val minutes = draft.cooldownMinutes.trim().toLongOrNull()
        if (minutes == null || minutes !in 1..525_600) invalid(PlanValidation.InvalidCooldown)
        minutes * 60_000
    } else null
    val reminderText = content.takeIf { draft.reminder }
    val base = original ?: TriggerDefinition(newId, newThreadId, content, nextAt, source = source)
    val updated = base.copy(
        goal = content,
        nextAtMs = nextAt,
        intervalMs = intervalMs,
        conditionGoal = condition,
        enabled = draft.enabled,
        idleOnly = draft.whenIdle,
        reminderText = reminderText,
        calendarTime = calendarTime,
        calendarZone = calendarZone,
        calendarDays = calendarDays,
        calendarTimes = calendarTimes,
        notifyWhen = draft.notifyWhen,
        cooldownMs = cooldownMs,
        executionWindowZone = execution?.first,
        executionWindows = execution?.second.orEmpty(),
    )
    return if (original == null) updated else updated.withConditionHistoryFrom(original)
}

private fun invalid(reason: PlanValidation): Nothing = throw PlanValidationException(reason)
