package com.orbit.assistant.task

import com.orbit.assistant.core.trigger.ConditionNotify
import com.orbit.assistant.core.trigger.ExecutionWindow
import com.orbit.assistant.core.trigger.MemoryTriggerStore
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.TriggerSnapshot
import com.orbit.assistant.core.trigger.TriggerSource
import com.orbit.assistant.core.trigger.TriggerStore
import com.orbit.assistant.core.trigger.TriggerWindow
import com.orbit.assistant.core.trigger.TriggerWindowState
import com.orbit.assistant.core.trigger.normalizedCalendarTimes
import com.orbit.assistant.core.trigger.isValidExecutionWindow
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** \u8ba1\u5212\u6269\u5c55\u72b6\u6001\u5355\u72ec\u843d\u76d8\uff1b\u65e7\u7248\u4ecd\u80fd\u8bfb\u4e3b\u6587\u4ef6\uff0c\u591a\u949f\u70b9\u964d\u7ea7\u4e3a\u9996\u4e2a\u949f\u70b9\u3002 */
@Serializable
private data class ConditionPlanState(
    val notifyWhen: ConditionNotify = ConditionNotify.BecomesMet,
    val cooldownMs: Long? = null,
    val lastValue: String? = null,
    val baselineValue: String? = null,
    val baselineAtMs: Long? = null,
    val lastFiredAtMs: Long? = null,
    val calendarTimes: List<String> = emptyList(),
    val source: TriggerSource = TriggerSource.Model,
    val executionWindowZone: String? = null,
    val executionWindows: List<ExecutionWindow> = emptyList(),
)

@Serializable
private data class ConditionPlanSnapshot(
    val states: Map<String, ConditionPlanState> = emptyMap(),
    val primaryHash: String? = null,
    val previous: ConditionPlanVersion? = null,
) {
    fun forPrimary(hash: String): Map<String, ConditionPlanState> = when {
        primaryHash == null || primaryHash == hash -> states
        previous?.primaryHash == hash -> previous.states
        else -> emptyMap()
    }
}

@Serializable
private data class ConditionPlanVersion(val primaryHash: String, val states: Map<String, ConditionPlanState>)

private val CONDITION_JSON = Json { ignoreUnknownKeys = true }

private fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

private fun TriggerDefinition.conditionState() = ConditionPlanState(
    notifyWhen, cooldownMs, lastValue, baselineValue, baselineAtMs, lastFiredAtMs, calendarTimes, source,
    executionWindowZone, executionWindows,
)

private fun TriggerSnapshot.conditionStates(): Map<String, ConditionPlanState> =
    triggers.associate { it.id to it.conditionState() }

/** \u4e3b\u6587\u4ef6\u4fdd\u6301\u65e7\u7248 schema\uff1b\u65b0\u589e\u5b57\u6bb5\u53ea\u80fd\u8fdb sidecar\u3002 */
private fun TriggerDefinition.legacy() = copy(
    notifyWhen = ConditionNotify.BecomesMet,
    cooldownMs = null,
    lastValue = null,
    baselineValue = null,
    baselineAtMs = null,
    lastFiredAtMs = null,
    calendarTimes = emptyList(),
    source = TriggerSource.Model,
    executionWindowZone = null,
    executionWindows = emptyList(),
)

private fun TriggerDefinition.withConditionState(state: ConditionPlanState?): TriggerDefinition {
    if (state == null) return this
    // \u65e7\u7248\u6539\u8fc7\u9996\u4e2a\u949f\u70b9\u3001\u6216\u6269\u5c55\u5217\u8868\u635f\u574f\u65f6\uff0c\u6cbf\u7528\u4e3b\u6587\u4ef6\uff0c\u4e0d\u8ba9 sidecar \u7834\u574f\u6574\u4efd\u8ba1\u5212\u3002
    val times = state.calendarTimes.takeIf { it.firstOrNull() == calendarTime &&
        runCatching { normalizedCalendarTimes(it) == it }.getOrDefault(false) }.orEmpty()
    val executionZone = state.executionWindowZone.takeIf { zone ->
        state.executionWindows.isNotEmpty() && state.executionWindows.all(::isValidExecutionWindow) &&
            runCatching { java.time.ZoneId.of(zone) }.isSuccess
    }
    val plan = copy(
        source = state.source,
        calendarTimes = times,
        executionWindowZone = executionZone,
        executionWindows = if (executionZone == null) emptyList() else state.executionWindows,
    )
    if (conditionGoal == null) return plan
    return plan.copy(
        notifyWhen = state.notifyWhen,
        cooldownMs = state.cooldownMs?.takeIf { it > 0 },
        lastValue = state.lastValue,
        baselineValue = state.baselineValue,
        baselineAtMs = state.baselineAtMs,
        lastFiredAtMs = state.lastFiredAtMs,
    )
}

/**
 * \u89e6\u53d1\u5668\u548c\u65f6\u6bb5\u8d26\u672c\u540c\u6587\u4ef6\u539f\u5b50\u66ff\u6362\uff1b\u8ba4\u9886\u65f6\u6bb5\u843d\u76d8\u6210\u529f\u540e\u624d\u8fd4\u56de\u7ed9\u6d3e\u53d1\u5668\u3002
 * \u6269\u5c55\u72b6\u6001\u5b58\u4e8e sidecar\uff0c\u6309\u4e3b\u6587\u4ef6\u5185\u5bb9\u9009\u62e9\u540c\u4e00\u6b21\u63d0\u4ea4\u7684\u72b6\u6001\uff0c\u4e3b\u6587\u4ef6\u4fdd\u6301\u65e7\u7248\u683c\u5f0f\u3002
 */
class FileTriggerStore(
    private val file: File,
    private val conditionFile: File = File(file.parentFile, file.name + ".conditions"),
) : TriggerStore {
    private data class Committed(val primaryHash: String?, val snapshot: TriggerSnapshot)

    private var committed = load()
    private var memory = MemoryTriggerStore(committed.snapshot)

    @Synchronized override fun upsert(trigger: TriggerDefinition) { memory.upsert(trigger); save() }
    @Synchronized fun edit(trigger: TriggerDefinition): Boolean = memory.edit(trigger).also { if (it) save() }
    @Synchronized override fun remove(id: String) { memory.remove(id); save() }
    @Synchronized override fun get(id: String) = memory.get(id)
    @Synchronized override fun all() = memory.all()
    @Synchronized override fun windows() = memory.windows()
    @Synchronized override fun claimDue(nowMs: Long, eligible: (TriggerDefinition) -> Boolean): List<TriggerWindow> =
        memory.claimDue(nowMs, eligible).also { if (it.isNotEmpty()) save() }
    @Synchronized override fun claimNow(id: String, nowMs: Long): TriggerWindow? =
        memory.claimNow(id, nowMs)?.also { save() }
    @Synchronized override fun mark(key: String, state: TriggerWindowState, reason: String?): Boolean =
        memory.mark(key, state, reason).also { if (it) save() }
    @Synchronized override fun retireDeliveredOneShots() { memory.retireDeliveredOneShots(); save() }

    private fun load(): Committed {
        val empty = Committed(null, TriggerSnapshot(emptyList(), emptyList()))
        if (!file.isFile) return empty
        val bytes: ByteArray
        val snapshot: TriggerSnapshot
        try {
            bytes = file.readBytes()
            snapshot = Json.decodeFromString<TriggerSnapshot>(bytes.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            file.copyTo(File(file.parentFile, file.name + ".corrupt"), overwrite = true)
            return empty
        }
        val hash = bytes.sha256()
        val states = readConditionSnapshot().forPrimary(hash)
        return Committed(hash, snapshot.copy(
            triggers = snapshot.triggers.map { it.withConditionState(states[it.id]) },
        ))
    }

    private fun readConditionSnapshot(): ConditionPlanSnapshot {
        if (!conditionFile.isFile) return ConditionPlanSnapshot()
        return runCatching {
            CONDITION_JSON.decodeFromString<ConditionPlanSnapshot>(conditionFile.readText())
        }.getOrElse {
            conditionFile.copyTo(File(conditionFile.parentFile, conditionFile.name + ".corrupt"), overwrite = true)
            ConditionPlanSnapshot()
        }
    }

    private fun save() {
        val snapshot = memory.snapshot()
        try {
            val bytes = Json.encodeToString(snapshot.copy(triggers = snapshot.triggers.map { it.legacy() }))
                .toByteArray(Charsets.UTF_8)
            val hash = bytes.sha256()
            val previous = committed.primaryHash?.takeIf { it != hash }
                ?.let { ConditionPlanVersion(it, committed.snapshot.conditionStates()) }
            val state = ConditionPlanSnapshot(snapshot.conditionStates(), hash, previous)
            // Publish both versions before switching the primary. For identical primary contents,
            // the sidecar replacement itself commits edits to the extension fields.
            writeAtomic(conditionFile, CONDITION_JSON.encodeToString(state).toByteArray(Charsets.UTF_8))
            if (committed.primaryHash != hash) writeAtomic(file, bytes)
            committed = Committed(hash, snapshot)
        } catch (e: Exception) {
            memory = MemoryTriggerStore(committed.snapshot)
            throw e
        }
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(temp).use { out -> out.write(bytes); out.fd.sync() }
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
