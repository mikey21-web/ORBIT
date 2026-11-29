package com.orbit.assistant.core.trigger

import com.orbit.assistant.core.run.PauseFlag
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** \u8ba1\u5212\u662f\u8c01\u5efa\u7684:\u7528\u6237\u624b\u52a8\u3001\u6a21\u578b(schedule_task)\u3001\u5916\u90e8\u811a\u672c(broadcast);\u53ea\u5f71\u54cd\u5c55\u793a,\u51fa\u4e8b\u80fd\u8ffd\u6eaf\u3002 */
@Serializable
enum class TriggerSource { User, Model, External }

@Serializable
data class TriggerDefinition(
    val id: String,
    val threadId: String,
    val goal: String,
    val nextAtMs: Long,
    /** null \u662f\u4e00\u6b21\u6027\uff1b\u95f4\u9694\u89e6\u53d1\u4f1a\u5408\u5e76\u79ef\u538b\u7684\u65f6\u6bb5\uff0c\u53ea\u8865\u8dd1\u4e00\u6b21\u3002 */
    val intervalMs: Long? = null,
    /** \u5148\u5728\u6c99\u7bb1/\u7f51\u9875\u91cc\u68c0\u67e5\uff1b\u68c0\u67e5\u6210\u7acb\u624d\u8fd0\u884c [goal]\u3002 */
    val conditionGoal: String? = null,
    val enabled: Boolean = true,
    /** \u5230\u70b9\u540e\u53ea\u5728\u6ca1\u6709\u524d\u53f0\u4efb\u52a1\u65f6\u6267\u884c\uff1b\u5fd9\u65f6\u770b\u95e8\u72d7\u7a0d\u540e\u91cd\u67e5\u3002 */
    val idleOnly: Boolean = false,
    /** \u4e0a\u4e00\u6b21\u6709\u6548\u68c0\u67e5\u662f\u5426\u6ee1\u8db3\u6761\u4ef6(\u51b7\u5374\u671f\u5185\u8df3\u8fc7\u7684\u90a3\u6b21\u4e0d\u7b97);\u7528\u4e8e\u53ea\u5728\u72b6\u6001\u53d8\u5316\u65f6\u6267\u884c\u52a8\u4f5c\u3002 */
    val lastConditionMet: Boolean? = null,
    /** \u56fa\u5b9a\u63d0\u9192\u539f\u6587\uff1b\u975e\u7a7a\u65f6\u5230\u70b9\u76f4\u63a5\u9001\u8fbe\uff0c\u4e0d\u542f\u52a8\u6a21\u578b\u3002 */
    val reminderText: String? = null,
    /** \u6309\u6307\u5b9a\u65f6\u533a\u7684\u5f53\u5730\u949f\u70b9\u91cd\u590d\uff1b\u7a7a\u8868\u793a\u4f7f\u7528\u56fa\u5b9a\u6beb\u79d2\u95f4\u9694\u6216\u53ea\u8fd0\u884c\u4e00\u6b21\u3002 */
    val calendarTime: String? = null,
    val calendarZone: String? = null,
    val calendarDays: List<Int> = emptyList(),
    /** \u6709\u6761\u4ef6\u65f6:\u53ea\u5728\u6761\u4ef6\u521a\u6ee1\u8db3\u65f6\u6267\u884c(\u9ed8\u8ba4),\u6216\u6bcf\u6b21\u68c0\u67e5\u6ee1\u8db3\u90fd\u6267\u884c\u3002 */
    val notifyWhen: ConditionNotify = ConditionNotify.BecomesMet,
    /** \u4e24\u6b21\u6d3e\u53d1\u52a8\u4f5c\u4e4b\u95f4\u81f3\u5c11\u9694\u8fd9\u4e48\u4e45;\u51b7\u5374\u671f\u5185\u6ee1\u8db3\u7684\u63a8\u8fdf\u5230\u51b7\u5374\u7ed3\u675f\u540e\u518d\u7b97\u3002 */
    val cooldownMs: Long? = null,
    /** \u6700\u8fd1\u4e00\u6b21\u6709\u6548\u68c0\u67e5\u8bb0\u4e0b\u7684\u5173\u952e\u503c\u3002 */
    val lastValue: String? = null,
    /** \u6bd4\u8f83\u57fa\u51c6:\u4e0a\u6b21\u6d3e\u53d1\u52a8\u4f5c\u65f6\u7684\u503c;\u4ece\u6ca1\u6d3e\u53d1\u8fc7\u65f6\u662f\u7b2c\u4e00\u6b21\u68c0\u67e5\u5230\u7684\u503c\u3002 */
    val baselineValue: String? = null,
    val baselineAtMs: Long? = null,
    /** \u4e0a\u6b21\u56e0\u6761\u4ef6\u6ee1\u8db3\u800c\u6d3e\u53d1\u52a8\u4f5c\u7684\u90a3\u6b21\u68c0\u67e5\u7684\u8ba1\u5212\u65f6\u95f4,\u51b7\u5374\u4ece\u8fd9\u91cc\u7b97\u3002 */
    val lastFiredAtMs: Long? = null,
    /** \u591a\u949f\u70b9\u8ba1\u5212\uff1b\u5355\u949f\u70b9\u4ecd\u53ea\u7528 calendarTime\uff0c\u4e3b\u6587\u4ef6\u517c\u5bb9\u65e7\u7248\uff0c\u5b8c\u6574\u5217\u8868\u7531\u5bbf\u4e3b\u5b58\u5165\u6269\u5c55\u72b6\u6001\u3002 */
    val calendarTimes: List<String> = emptyList(),
    /** \u8ba1\u5212\u662f\u8c01\u5efa\u7684:\u7528\u6237\u624b\u52a8 / \u6a21\u578b / \u5916\u90e8\u811a\u672c,\u53ea\u5f71\u54cd\u5c55\u793a\u4e0e\u8ffd\u6eaf\u3002 */
    val source: TriggerSource = TriggerSource.Model,
    /** \u6a21\u578b\u4efb\u52a1\u5141\u8bb8\u6267\u884c\u7684\u5f53\u5730\u7a97\u53e3\uff1b\u7a7a\u8868\u793a\u968f\u65f6\u6267\u884c\u3002\u56fa\u5b9a\u63d0\u9192\u548c\u624b\u52a8\u7acb\u5373\u6267\u884c\u4e0d\u53d7\u6b64\u9650\u5236\u3002 */
    val executionWindowZone: String? = null,
    val executionWindows: List<ExecutionWindow> = emptyList(),
) {
    init {
        require(id.isNotBlank() && threadId.isNotBlank() && goal.isNotBlank())
        require(nextAtMs >= 0 && (intervalMs == null || intervalMs > 0))
        require(calendarTime == null || (intervalMs == null && calendarZone != null && calendarDays.all { it in 1..7 }))
        require(cooldownMs == null || cooldownMs > 0)
        require(calendarTimes.isEmpty() || (calendarTime == calendarTimes.first() &&
            calendarTimes == normalizedCalendarTimes(calendarTimes)))
        require(executionWindows.isEmpty() || (executionWindowZone != null &&
            runCatching { ZoneId.of(executionWindowZone) }.isSuccess && executionWindows.all(::isValidExecutionWindow)))
        require(executionWindows.isNotEmpty() || executionWindowZone == null)
    }

    fun calendarClocks(): List<String> = calendarTimes.ifEmpty { listOfNotNull(calendarTime) }

    /** \u5230\u70b9\u540e\u7684\u5b9e\u9645\u53ef\u6267\u884c\u65f6\u95f4\uff1b\u63d0\u9192\u4e0d\u6d88\u8017\u6a21\u578b\uff0c\u4e0d\u88ab\u4f4e\u4ef7\u7a97\u53e3\u63a8\u8fdf\u3002 */
    fun executionAtOrAfter(atMs: Long): Long =
        if (executionWindows.isEmpty() || reminderText != null) atMs
        else nextExecutionWindowAt(executionWindows, executionWindowZone!!, atMs)
}

@Serializable
enum class TriggerWindowState { Claimed, Dispatched, ActionDispatched, Delivered, Skipped, Failed, Unknown }

@Serializable
data class TriggerWindow(
    val triggerId: String,
    val dueAtMs: Long,
    val claimedAtMs: Long,
    val missedIntervals: Long = 0,
    val state: TriggerWindowState = TriggerWindowState.Claimed,
    val reason: String? = null,
) {
    val key get() = "$triggerId:$dueAtMs"
}

/**
 * \u8fd9\u4e2a\u8ba1\u5212\u5728 [currentKey] \u8fd9\u4e00\u6b21\u4e4b\u524d\u5df2\u7ecf\u63a5\u8fde\u5931\u8d25\u4e86\u51e0\u6b21:\u4ece\u7d27\u6328\u7740\u7684\u4e0a\u4e00\u6b21\u5f80\u524d\u6570\u5931\u8d25\u7684,\u9047\u5230\u9001\u8fbe\u4e86\u7684\u6216\u7ed3\u679c\u4e0d\u660e\u7684\u5c31\u505c;
 * \u6761\u4ef6\u6ca1\u6ee1\u8db3\u800c\u8df3\u8fc7\u7684\u3001\u8fd8\u6ca1\u51fa\u7ed3\u679c\u7684\u4e0d\u7b97\u6570,\u4e5f\u4e0d\u6253\u65ad\u3002\u8ba4\u4e0d\u51fa [currentKey] \u65f6\u4e3a 0\u3002
 */
fun failureStreakBefore(windows: List<TriggerWindow>, currentKey: String): Int {
    val current = windows.firstOrNull { it.key == currentKey } ?: return 0
    var streak = 0
    for (w in windows.filter { it.triggerId == current.triggerId && it.dueAtMs < current.dueAtMs }.sortedByDescending { it.dueAtMs }) {
        when (w.state) {
            TriggerWindowState.Failed -> streak++
            TriggerWindowState.Delivered, TriggerWindowState.Unknown -> return streak
            else -> Unit
        }
    }
    return streak
}

/** claimDue \u5fc5\u987b\u628a\u4e0b\u6b21\u65f6\u95f4\u4e0e\u5f85\u5904\u7406\u8d26\u672c\u4e00\u8d77\u5199\u5165\uff0c\u8fd4\u56de\u540e\u624d\u53ef\u6d3e\u53d1\u3002 */
interface TriggerStore {
    fun upsert(trigger: TriggerDefinition)
    fun get(id: String): TriggerDefinition?
    fun all(): List<TriggerDefinition>
    fun windows(): List<TriggerWindow>
    fun claimDue(nowMs: Long, eligible: (TriggerDefinition) -> Boolean = { true }): List<TriggerWindow>
    /** \u624b\u52a8\u6267\u884c\u4e00\u6b21\uff0c\u4e0d\u6539\u53d8\u539f\u6765\u7684\u4e0b\u4e00\u6b21\u8ba1\u5212\u65f6\u95f4\u3002 */
    fun claimNow(id: String, nowMs: Long): TriggerWindow?
    fun mark(key: String, state: TriggerWindowState, reason: String? = null): Boolean
    /** \u4e00\u6b21\u6027\u4efb\u52a1\u53ea\u5728\u7ed3\u679c\u786e\u5b9a\u9001\u8fbe\u540e\u5220\u9664\u3002 */
    fun retireDeliveredOneShots()
    fun remove(id: String)
}

@Serializable
data class TriggerSnapshot(val triggers: List<TriggerDefinition>, val windows: List<TriggerWindow>) {
    fun recentWindows(triggerId: String, limit: Int): List<TriggerWindow> = windows.asSequence()
        .filter { it.triggerId == triggerId }
        .sortedWith(compareByDescending<TriggerWindow> { it.claimedAtMs }.thenByDescending { it.dueAtMs })
        .take(limit)
        .toList()
}

/** \u7eaf\u5185\u5b58\u5b9e\u73b0\uff0c\u6587\u4ef6\u5b9e\u73b0\u6cbf\u7528\u76f8\u540c\u7684\u72b6\u6001\u8f6c\u6362\u3002 */
class MemoryTriggerStore(initial: TriggerSnapshot = TriggerSnapshot(emptyList(), emptyList())) : TriggerStore {
    private val triggers = linkedMapOf<String, TriggerDefinition>()
    private val ledger = linkedMapOf<String, TriggerWindow>()

    init {
        initial.triggers.forEach { triggers[it.id] = it }
        initial.windows.forEach { ledger[it.key] = it }
    }

    @Synchronized fun snapshot() = TriggerSnapshot(triggers.values.toList(), ledger.values.toList())

    @Synchronized override fun upsert(trigger: TriggerDefinition) { triggers[trigger.id] = trigger }

    /** \u4fdd\u5b58\u7f16\u8f91\u5e76\u7ec8\u6b62\u65e7\u6761\u4ef6\u68c0\u67e5\u7684\u6d3e\u53d1\u8d44\u683c\uff1b\u5df2\u7ecf\u5f00\u59cb\u7684\u52a8\u4f5c\u7ee7\u7eed\u6536\u5c3e\u3002 */
    @Synchronized fun edit(trigger: TriggerDefinition): Boolean {
        val previous = triggers[trigger.id] ?: return false
        if (previous.conditionGoal != null) {
            ledger.values.filter { it.triggerId == trigger.id &&
                (it.state == TriggerWindowState.Claimed || it.state == TriggerWindowState.Dispatched) }
                .forEach { mark(it.key, TriggerWindowState.Skipped, CONDITION_PLAN_EDITED) }
        }
        triggers[trigger.id] = trigger.withConditionHistoryFrom(previous)
        return true
    }

    @Synchronized override fun remove(id: String) {
        triggers.remove(id)
        ledger.entries.removeAll { it.value.triggerId == id }
    }
    @Synchronized override fun get(id: String) = triggers[id]
    @Synchronized override fun all() = triggers.values.toList()
    @Synchronized override fun windows() = ledger.values.toList()

    @Synchronized override fun claimDue(nowMs: Long, eligible: (TriggerDefinition) -> Boolean): List<TriggerWindow> {
        val active = ledger.values.filter { it.state == TriggerWindowState.Claimed ||
            it.state == TriggerWindowState.Dispatched || it.state == TriggerWindowState.ActionDispatched }
            .map { it.triggerId }.toSet()
        val due = triggers.values.filter { it.enabled && it.id !in active && it.nextAtMs <= nowMs &&
            ledger["${it.id}:${it.nextAtMs}"] == null && eligible(it) } // \u548c TriggerDefinition.slotTaken \u4e00\u81f4
        return due.map { t ->
            val interval = t.intervalMs
            val missed = if (interval == null) 0 else (nowMs - t.nextAtMs) / interval
            val window = TriggerWindow(t.id, t.nextAtMs, nowMs, missed)
            ledger[window.key] = window
            triggers[t.id] = when {
                t.calendarTime != null -> t.copy(nextAtMs = nextCalendarAt(t.calendarClocks(), t.calendarZone!!,
                    t.calendarDays, nowMs))
                interval != null -> t.copy(nextAtMs = t.nextAtMs + (missed + 1) * interval)
                else -> t.copy(enabled = false)
            }
            window
        }
    }

    @Synchronized override fun claimNow(id: String, nowMs: Long): TriggerWindow? {
        if (triggers[id] == null || ledger.values.any { it.triggerId == id && it.state in setOf(
                TriggerWindowState.Claimed, TriggerWindowState.Dispatched, TriggerWindowState.ActionDispatched) }) return null
        val at = generateSequence(nowMs) { it + 1 }.first { "$id:$it" !in ledger }
        return TriggerWindow(id, at, nowMs).also { ledger[it.key] = it }
    }

    @Synchronized override fun mark(key: String, state: TriggerWindowState, reason: String?): Boolean {
        val old = ledger[key] ?: return false
        if (old.state == TriggerWindowState.Delivered || old.state == TriggerWindowState.Skipped || old.state == TriggerWindowState.Failed) return false
        ledger[key] = old.copy(state = state, reason = reason)
        if (state == TriggerWindowState.Delivered || state == TriggerWindowState.Skipped ||
            state == TriggerWindowState.Failed || state == TriggerWindowState.Unknown)
            pruneCompleted(old.triggerId)
        return true
    }

    private fun pruneCompleted(id: String) {
        ledger.values.filter { it.triggerId == id && it.state in setOf(
            TriggerWindowState.Delivered, TriggerWindowState.Skipped, TriggerWindowState.Failed,
            TriggerWindowState.Unknown) }
            .sortedByDescending { it.dueAtMs }.drop(100).forEach { ledger.remove(it.key) }
    }

    @Synchronized override fun retireDeliveredOneShots() {
        val retired = triggers.values.filter { it.intervalMs == null && it.calendarTime == null && ledger.values.any { w ->
            w.triggerId == it.id && w.dueAtMs == it.nextAtMs && w.state == TriggerWindowState.Delivered } }
            .map { it.id }
        retired.forEach { id -> triggers.remove(id); ledger.entries.removeAll { it.value.triggerId == id } }
    }
}

/**
 * \u8fd9\u4e2a\u8ba1\u5212\u773c\u4e0b\u8fd9\u4e00\u6b21\u7684\u65f6\u6bb5\u5df2\u7ecf\u8bb0\u8fc7\u8d26(\u8ba4\u9886\u8fc7,\u8dd1\u8fc7\u6216\u6b63\u5728\u8dd1):[TriggerStore.claimDue] \u4e0d\u4f1a\u518d\u8ba4\u9886\u5b83,\u4e24\u8fb9\u7684\u6761\u4ef6\u8981\u4e00\u81f4\u3002
 * \u4e00\u6b21\u6027\u8ba1\u5212\u8ba4\u9886\u540e\u4e0b\u6b21\u65f6\u95f4\u4e0d\u5f80\u524d\u8d70,\u5c31\u662f\u8fd9\u6837;\u5faa\u73af\u7684\u8ba1\u5212\u8ba4\u9886\u65f6\u5c31\u6362\u5230\u4e0b\u4e00\u4e2a\u65f6\u6bb5\u4e86\u3002
 */
fun TriggerDefinition.slotTaken(windows: List<TriggerWindow>): Boolean =
    windows.any { it.triggerId == id && it.dueAtMs == nextAtMs }

/**
 * \u8ba1\u5212\u9875\u7684\u5f00\u5173\u80fd\u4e0d\u80fd\u62e8:\u5df2\u542f\u7528\u7684\u603b\u80fd\u6682\u505c;\u5df2\u505c\u7528\u7684\u770b\u8fd9\u6b21\u65f6\u6bb5\u8dd1\u8fc7\u6ca1\u6709,\u548c [TriggerEngine.setEnabled] \u4e00\u81f4\u3002
 * \u4e00\u6b21\u6027\u8ba1\u5212\u8fd9\u6b21\u65f6\u6bb5\u8dd1\u8fc7\u5c31\u4e0d\u80fd\u518d\u5f00(\u8981\u518d\u8dd1\u5f97\u6539\u65f6\u95f4\u6216\u7acb\u5373\u6267\u884c);\u624b\u52a8\u8fd0\u884c\u53ea\u8bb0\u5728\u522b\u7684\u65f6\u6bb5,\u4e0d\u7b97\u5360\u7528\u3002
 */
fun TriggerDefinition.canToggle(windows: List<TriggerWindow>): Boolean = enabled || !slotTaken(windows)

/** \u4ee5\u5f53\u5730\u65e5\u5386\u9012\u8fdb\uff0c\u8de8\u590f\u4ee4\u65f6\u4ecd\u4fdd\u6301\u540c\u4e00\u949f\u70b9\uff1b\u4e0d\u5b58\u5728\u7684\u949f\u70b9\u4f7f\u7528\u7cfb\u7edf\u7684\u5411\u524d\u8c03\u6574\u89c4\u5219\u3002 */
fun nextCalendarAt(time: String, zone: String, days: List<Int>, afterMs: Long): Long =
    nextCalendarAt(listOf(time), zone, days, afterMs)

/** \u540c\u4e00\u5929\u7684\u591a\u4e2a\u65f6\u523b\u7edf\u4e00\u9009\u4e0b\u4e00\u6b21\uff1b\u590f\u4ee4\u65f6\u8df3\u65f6\u5bfc\u81f4\u4e24\u4e2a\u949f\u70b9\u843d\u5728\u540c\u4e00\u77ac\u95f4\u65f6\u53ea\u6d3e\u53d1\u4e00\u6b21\u3002 */
fun nextCalendarAt(times: List<String>, zone: String, days: List<Int>, afterMs: Long): Long {
    require(times.isNotEmpty())
    val localTimes = times.map(LocalTime::parse)
    val zoneId = ZoneId.of(zone)
    var date = Instant.ofEpochMilli(afterMs).atZone(zoneId).toLocalDate()
    repeat(9) {
        if (days.isEmpty() || date.dayOfWeek.value in days) {
            val candidate = localTimes.map { date.atTime(it).atZone(zoneId).toInstant().toEpochMilli() }
                .filter { it > afterMs }.minOrNull()
            if (candidate != null) return candidate
        }
        date = date.plusDays(1)
    }
    error("calendar schedule has no matching day")
}

private val CALENDAR_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/** UI \u548c\u6a21\u578b\u5171\u7528\u7684\u5206\u949f\u949f\u70b9\u6821\u9a8c\u3001\u53bb\u91cd\u4e0e\u6392\u5e8f\u3002 */
fun normalizedCalendarTimes(times: List<String>): List<String> {
    require(times.isNotEmpty())
    return times.map { raw ->
        val time = LocalTime.parse(raw.trim())
        require(time.second == 0 && time.nano == 0)
        CALENDAR_CLOCK.format(time)
    }.distinct().sorted()
}

/** \u4fee\u6539\u4e0b\u6b21\u65f6\u95f4\u65f6,\u65e5\u5386\u8ba1\u5212\u4e5f\u6539\u7528\u65b0\u949f\u70b9\u91cd\u590d;\u4fdd\u5b58\u4e0e\u9884\u89c8\u5fc5\u987b\u5171\u7528\u8fd9\u4efd\u8f6c\u6362\u3002 */
fun TriggerDefinition.rescheduledTo(nextAtMs: Long): TriggerDefinition {
    val local = calendarZone?.let { zone ->
        CALENDAR_CLOCK.format(Instant.ofEpochMilli(nextAtMs).atZone(ZoneId.of(zone)))
    }
    val times = if (calendarTime == null) emptyList()
        else normalizedCalendarTimes(listOfNotNull(local) + calendarTimes.drop(1))
    return copy(nextAtMs = nextAtMs, enabled = true, calendarTime = times.firstOrNull(), calendarTimes = times)
}

/** \u7f16\u8f91/\u521b\u5efa\u65f6\u9884\u89c8:\u9996\u4e2a\u4e0d\u65e9\u4e8e [afterMs] \u7684\u89e6\u53d1\u4e5f\u8ba1\u5165,\u518d\u6309\u8ba1\u5212\u81ea\u8eab\u7684\u65f6\u533a\u4e0e\u91cd\u590d\u89c4\u5219\u9012\u8fdb\u3002 */
fun upcoming(def: TriggerDefinition, afterMs: Long, count: Int): List<Long> {
    if (count <= 0) return emptyList()
    val out = ArrayList<Long>(count)
    val constrained = def.executionWindows.isNotEmpty() && def.reminderText == null
    when {
        def.calendarTime != null -> {
            var at = if (!constrained && def.nextAtMs < afterMs)
                nextCalendarAt(def.calendarClocks(), def.calendarZone!!, def.calendarDays, afterMs)
            else def.nextAtMs
            repeat(count) {
                val earliest = if (out.isEmpty()) maxOf(at, afterMs) else at
                val runAt = def.executionAtOrAfter(earliest)
                out += runAt
                at = nextCalendarAt(def.calendarClocks(), def.calendarZone!!, def.calendarDays, runAt)
            }
        }
        def.intervalMs != null && def.intervalMs > 0 -> {
            val interval = def.intervalMs
            var scheduled = def.nextAtMs
            if (!constrained && scheduled < afterMs) scheduled += ((afterMs - scheduled - 1) / interval + 1) * interval
            repeat(count) {
                val earliest = if (out.isEmpty()) maxOf(scheduled, afterMs) else scheduled
                val runAt = def.executionAtOrAfter(earliest)
                out += runAt
                scheduled += ((runAt - scheduled) / interval + 1) * interval
            }
        }
        else -> out += def.executionAtOrAfter(if (constrained) maxOf(def.nextAtMs, afterMs) else def.nextAtMs)
    }
    return out
}

/** \u6392\u671f\u7531\u5bbf\u4e3b\u5b9e\u73b0\uff1b\u6838\u5fc3\u8d1f\u8d23\u5148\u8bb0\u8d26\u518d\u6d3e\u53d1\uff0c\u5f02\u5e38\u91cd\u542f\u65f6\u4e0d\u4f1a\u91cd\u590d\u6267\u884c\u5df2\u8ba4\u9886\u7684\u65f6\u6bb5\u3002 */
class TriggerEngine(private val store: TriggerStore, private val scheduleAlarm: (Long?) -> Unit,
    private val isIdle: () -> Boolean = { true }, private val idleRetryMs: Long = 60_000L,
    /** \u7528\u6237\u6682\u505c\u4e86 Orbit:\u5230\u70b9\u7684\u65f6\u6bb5\u7167\u6837\u8ba4\u9886\u3001\u8bb0\u6210\u300c\u56e0\u6682\u505c\u8df3\u8fc7\u300d,\u4e0d\u6d3e\u53d1;\u6062\u590d\u540e\u4e0d\u8865\u8dd1\u3002 */
    private val paused: PauseFlag = PauseFlag.Never,
    private val dispatch: (TriggerDefinition, TriggerWindow) -> Unit) {
    fun rearm(nowMs: Long) {
        store.windows().filter { it.state == TriggerWindowState.Claimed }
            .forEach { store.mark(it.key, TriggerWindowState.Unknown, "process restarted before dispatch confirmation") }
        val idle = isIdle()
        val windows = store.windows()
        val active = windows.filter { it.state == TriggerWindowState.Claimed ||
            it.state == TriggerWindowState.Dispatched || it.state == TriggerWindowState.ActionDispatched }
            .map { it.triggerId }.toSet()
        // \u65f6\u6bb5\u5df2\u8bb0\u8fc7\u8d26\u7684\u8ba1\u5212 claimDue \u4e0d\u4f1a\u8ba4\u9886,\u4e0d\u4e3a\u5b83\u6392\u95f9\u949f:\u6309\u5230\u671f\u65f6\u95f4\u6392\u5c31\u662f\u300c\u9a6c\u4e0a\u54cd\u300d,\u54cd\u4e86\u53c8\u8ba4\u9886\u4e0d\u4e86,\u4e00\u76f4\u7a7a\u8f6c
        scheduleAlarm(store.all().filter { it.enabled && (it.id in active || !it.slotTaken(windows)) }.minOfOrNull {
            if (it.id in active) nowMs + idleRetryMs
            else {
                val earliest = maxOf(if (it.idleOnly && !idle) nowMs + idleRetryMs else nowMs, it.nextAtMs)
                it.executionAtOrAfter(earliest)
            }
        })
    }

    /**
     * \u6682\u505c\u6216\u6062\u590d [id];\u6ca1\u6709\u8fd9\u4e2a\u8ba1\u5212\u3001\u6216\u8981\u6062\u590d\u7684\u8ba1\u5212\u8fd9\u4e00\u6b21\u7684\u65f6\u6bb5\u5df2\u7ecf\u8bb0\u8fc7\u8d26([slotTaken],\u8ba4\u9886\u8fc7\u7684\u4e00\u6b21\u6027\u8ba1\u5212)\u65f6\u4e0d\u6539,\u8fd4\u56de false:
     * \u6062\u590d\u4e86\u4e5f\u4e0d\u4f1a\u518d\u8dd1,\u8981\u518d\u8dd1\u7528\u6539\u65f6\u95f4\u6216\u7acb\u5373\u6267\u884c(\u8ba1\u5212\u9875\u5bf9\u8fd9\u79cd\u8ba1\u5212\u4e5f\u4e0d\u7ed9\u5f00\u5173)\u3002
     */
    fun setEnabled(id: String, enabled: Boolean, nowMs: Long): Boolean {
        val trigger = store.get(id) ?: return false
        if (enabled && trigger.slotTaken(store.windows())) return false
        store.upsert(trigger.copy(enabled = enabled))
        rearm(nowMs)
        return true
    }

    /** \u65f6\u533a\u53d8\u5316\u540e,\u8ddf\u968f\u8bbe\u5907\u65e7\u65f6\u533a\u7684\u5f53\u5730\u65f6\u95f4\u4e0e\u81ea\u5b9a\u4e49\u7a97\u53e3\u91cd\u7b97\u5230\u65b0\u65f6\u533a;\u663e\u5f0f\u9489\u4e86\u5176\u4ed6\u65f6\u533a(\u5982 UTC \u4ef7\u683c\u7a97\u53e3)\u7684\u4e0d\u52a8\u3002 */
    fun rezone(nowMs: Long, fromZone: String, toZone: ZoneId) {
        if (fromZone == toZone.id) return
        store.all().filter { (it.enabled && it.calendarTime != null && it.calendarZone == fromZone) ||
            it.executionWindowZone == fromZone }
            .forEach { t ->
                val moveCalendar = t.enabled && t.calendarTime != null && t.calendarZone == fromZone
                val moveExecution = t.executionWindowZone == fromZone &&
                    !(t.executionWindowZone == DEEPSEEK_OFF_PEAK_ZONE && t.executionWindows == DEEPSEEK_OFF_PEAK_WINDOWS)
                store.upsert(
                    t.copy(
                        calendarZone = if (moveCalendar) toZone.id else t.calendarZone,
                        nextAtMs = if (moveCalendar) nextCalendarAt(t.calendarClocks(), toZone.id, t.calendarDays, nowMs) else t.nextAtMs,
                        executionWindowZone = if (moveExecution) toZone.id else t.executionWindowZone,
                    )
                )
            }
        rearm(nowMs)
    }

    fun fire(nowMs: Long) {
        if (paused.paused()) {
            // \u6682\u505c\u65f6\u4e0d\u7b49\u7a7a\u95f2:\u7b49\u7740\u7684\u65f6\u6bb5\u82e5\u7559\u5230\u6062\u590d\u4ee5\u540e,\u5c31\u6210\u4e86\u6062\u590d\u65f6\u81ea\u52a8\u8865\u8dd1\u7684\u6697\u961f\u5217
            store.claimDue(nowMs) { it.executionAtOrAfter(nowMs) == nowMs }
                .forEach { store.mark(it.key, TriggerWindowState.Skipped, PauseFlag.REASON) }
            rearm(nowMs)
            return
        }
        val idle = isIdle()
        store.claimDue(nowMs) { (!it.idleOnly || idle) && it.executionAtOrAfter(nowMs) == nowMs }.forEach { window ->
            val trigger = store.get(window.triggerId) ?: return@forEach
            try {
                dispatch(trigger, window)
                store.mark(window.key, TriggerWindowState.Dispatched)
            } catch (e: Exception) {
                store.mark(window.key, TriggerWindowState.Unknown, e::class.simpleName)
            }
        }
        rearm(nowMs)
    }
}
