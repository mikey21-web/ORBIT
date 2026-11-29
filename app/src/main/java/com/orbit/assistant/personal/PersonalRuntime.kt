package com.orbit.assistant.personal

import android.graphics.Bitmap
import android.util.AtomicFile
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.capsule.previewFrames
import com.orbit.assistant.capsule.sameFrame
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.learn.memory.*
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.core.personal.*
import com.orbit.assistant.core.run.RunPhase
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.task.TaskRun
import com.orbit.assistant.task.TaskService
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class FilePersonalStore(file: File) : PersonalStore {
    private val atomic = AtomicFile(file)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(
        if (!file.exists() && !File(file.path + ".bak").exists()) PersonalState()
        else runCatching { decodePersonalState(json, atomic.openRead().bufferedReader().use { it.readText() }) }
            .getOrElse {
                // Preserve the corrupt input for recovery, never silently overwrite the only copy.
                file.copyTo(File(file.path + ".unreadable-" + System.currentTimeMillis()), overwrite = false)
                PersonalState(messages = listOf(PersonalMessage(UUID.randomUUID().toString(), "assistant",
                    "\u5386\u53f2\u8bb0\u5f55\u6682\u65f6\u65e0\u6cd5\u8bfb\u53d6\uff0c\u539f\u6587\u4ef6\u5df2\u4fdd\u7559\u5907\u4efd\u3002\u53ef\u4ee5\u7ee7\u7eed\u804a\uff1b\u8bf7\u4fdd\u7559\u5907\u4efd\u4ee5\u4fbf\u6062\u590d\u3002", System.currentTimeMillis(), error = true, systemType = "history_unreadable")))
            }
    )
    override val state = _state.asStateFlow()

    @Synchronized override fun update(change: (PersonalState) -> PersonalState) {
        val next = change(_state.value)
        if (next == _state.value) return
        val stream = atomic.startWrite()
        try {
            stream.write(json.encodeToString(next).toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
        _state.value = next
    }
}

internal data class PersonalPhonePreview(val conversationId: String, val frame: Bitmap)

/** Process-owned chat coordinator; execution/approvals/recovery remain with TaskService. */
class PersonalRuntime(private val app: OrbitApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val store = FilePersonalStore(File(app.filesDir, "personal/main-v1.json"))
    private val replays by lazy { PersonalReplayStore(File(app.filesDir, "personal/replays")) }
    private val actions = object : PersonalActions {
        override fun start(conversationId: String, goal: String) {
            app.conversations.setTitle(conversationId, goal.take(50))
            TaskService.start(app, goal, conversationId)
        }
        override fun revise(conversationId: String, instruction: String): String {
            val run = app.taskState.run(conversationId) ?: error("\u4efb\u52a1\u8fd8\u672a\u5c31\u7eea\u6216\u5df2\u7ecf\u7ed3\u675f\uff0c\u8bf7\u5148\u67e5\u770b\u4efb\u52a1\u8be6\u60c5\u3002")
            require(run.state.value !is TaskState.Terminal) { "\u4efb\u52a1\u5df2\u7ed3\u675f\uff0c\u8bf7\u660e\u786e\u4ea4\u4ee3\u65b0\u7684\u4efb\u52a1\u3002" }
            run.steer(instruction)
            return "\u8865\u5145\u5df2\u4ea4\u7ed9\u539f\u4efb\u52a1\u3002"
        }
        override fun cancel(conversationId: String): String {
            val run = app.taskState.run(conversationId) ?: throw PersonalSystemException("stop_not_ready", "\u4efb\u52a1\u8fd8\u672a\u5c31\u7eea\u6216\u5df2\u7ecf\u7ed3\u675f\uff0c\u8bf7\u67e5\u770b\u4efb\u52a1\u8be6\u60c5\u3002")
            TaskService.cancel(app, run.key)
            return "\u5df2\u8bf7\u6c42\u505c\u6b62\uff0c\u7b49\u5f85\u6267\u884c\u670d\u52a1\u4ea4\u4ee3\u5f53\u524d\u8fdb\u5c55\u3002"
        }
        override fun remember(text: String, quote: String): String {
            require(app.memory.settings().switches.value.useMemory) { "\u8bb0\u5fc6\u5df2\u5173\u95ed\uff0c\u53ef\u5728\u8bb0\u5fc6\u4e0e\u6280\u80fd\u91cc\u5f00\u542f\u3002" }
            require(Regex("\u8bb0\u4f4f|\u8bb0\u4e00\u4e0b|\u8bb0\u4e0b\u6765|\u522b\u5fd8|remember", RegexOption.IGNORE_CASE).containsMatchIn(quote)) { "\u53ea\u6709\u660e\u786e\u8981\u6c42\u8bb0\u4f4f\u7684\u5185\u5bb9\u624d\u4f1a\u5b58\u5165\u957f\u671f\u8bb0\u5fc6\u3002" }
            val source = MemorySource("user_said", quote.take(4000), "personal-main", System.currentTimeMillis())
            val result = app.memory.store().add(MemoryKind.preference, text, emptyList(), source).getOrThrow()
            return "\u5df2\u4fdd\u5b58\uff1a" + result.item.content
        }
        override fun memory(): String {
            if (!app.memory.settings().switches.value.useMemory) return "\u7528\u6237\u5173\u95ed\u4e86\u957f\u671f\u8bb0\u5fc6\u3002"
            return personalMemoryText(app.memory.store().items.value)
        }
    }
    val agent = PersonalAgent(store, scope, { app.tasks.modelFactory(app, ModelSession.of("personal-main")) }, actions)
    private val _error = MutableStateFlow<Throwable?>(null)
    val error = _error.asStateFlow()
    fun clearError() { _error.value = null }
    val state get() = agent.state

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun phonePreview(conversationIds: List<String>) = app.taskState.runs.flatMapLatest { runs ->
        val sources = conversationIds.mapNotNull { id ->
            runs.firstOrNull { it.conversationId == id }?.phoneFrames?.map { frame ->
                frame?.let { PersonalPhonePreview(id, it) }
            }
        }
        if (sources.isEmpty()) flowOf(null) else combine(sources) { previews -> previews.firstOrNull { it != null } }
    }

    internal suspend fun replayFrames(conversationId: String) = withContext(Dispatchers.IO) {
        replays.frames(conversationId)
    }

    init {
        scope.launch {
            while (isActive) {
                try { refresh() } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("PersonalAgent", "task refresh failed", e) }
                delay(if (state.value.tasks.any { !it.terminal }) 900L else 5000L)
            }
        }
        scope.launch {
            val recordingJobs = mutableMapOf<String, Job>()
            val activeIds = state.map { snapshot ->
                snapshot.tasks.filterNot { it.terminal }.mapTo(mutableSetOf()) { it.conversationId }
            }.distinctUntilChanged()
            combine(app.taskState.runs, activeIds) { runs, ids ->
                runs.filter { it.conversationId in ids }
            }.distinctUntilChanged().collect { runs ->
                val keys = runs.mapTo(mutableSetOf()) { it.key }
                recordingJobs.keys.filterNot { it in keys }.forEach { recordingJobs.remove(it)?.cancelAndJoin() }
                runs.forEach { run -> recordingJobs.getOrPut(run.key) { scope.launch { record(run) } } }
            }
        }
    }

    private suspend fun record(run: TaskRun) {
        val id = run.conversationId
        replays.begin(id)
        try {
            run.phoneFrames.filterNotNull().previewFrames(intervalMs = 500, same = ::sameFrame).collect { frame ->
                if (run.takeoverStage.value != Takeover.Stage.HandedOver && run.phoneFrames.value != null && !frame.isRecycled) {
                    val bytes = ByteArrayOutputStream()
                    if (frame.compress(Bitmap.CompressFormat.JPEG, 55, bytes)) replays.append(id, bytes.toByteArray())
                }
            }
        } finally {
            replays.end(id)
        }
    }
    private val submit = Mutex()
    suspend fun send(text: String) = submit.withLock { withContext(Dispatchers.IO) { agent.send(text) } }
    fun stop(id: String) {
        scope.launch {
            runCatching {
                val task = state.value.tasks.firstOrNull { it.id == id }
                    ?: throw PersonalSystemException("stop_not_ready", "\u4efb\u52a1\u8fd8\u672a\u5c31\u7eea\u6216\u5df2\u7ecf\u7ed3\u675f\uff0c\u8bf7\u67e5\u770b\u4efb\u52a1\u8be6\u60c5\u3002")
                actions.cancel(task.conversationId)
            }.onFailure { _error.value = it }
        }
    }

    private fun refresh() {
        state.value.tasks.filter { it.needsRefresh }.forEach { task ->
            val turns = app.conversations.turns(task.conversationId)
            val turn = turns.lastOrNull()
            if (turn != null) {
                val status = when (turn.status) {
                    "cancelled" -> "cancelled"
                    "failed" -> "failed"
                    else -> if (turn.result == "partial") "partial" else if (turn.result == "not_possible") "failed" else "completed"
                }
                agent.updateTask(task.id, status, result = turn.outcome, resultSystemType = turn.outcomeSystemType)
            } else {
                val run = app.taskState.run(task.conversationId)
                val current = run?.state?.value
                val pair = when (current) {
                    is TaskState.Running -> "running" to (current.narration ?: current.reason ?: current.note)
                    is TaskState.WaitingInput -> "needs_you" to current.prompt
                    is TaskState.WaitingConfirmation -> "needs_you" to "\u9700\u8981\u4f60\u786e\u8ba4\uff0c\u70b9\u5f00\u4efb\u52a1\u5904\u7406"
                    is TaskState.WaitingTakeover -> "needs_you" to current.message
                    is TaskState.Held -> (if (current.reason.queued) "queued" else "paused") to current.reason.why
                    is TaskState.Terminal -> "finishing" to "\u6b63\u5728\u4fdd\u5b58\u7ed3\u679c"
                    else -> "queued" to "\u7b49\u5f85\u5f00\u59cb"
                }
                val persisted = app.runStore.all().lastOrNull { it.threadId == task.conversationId }
                if (run == null && persisted?.phase == RunPhase.Interrupted) {
                    agent.updateTask(task.id, "failed", result = "\u4e0a\u6b21\u8fd0\u884c\u4e2d\u65ad\u4e86\u3002\u5df2\u4fdd\u7559\u804a\u5929\u4e0e\u4efb\u52a1\u8bb0\u5f55\uff0c\u4f60\u53ef\u4ee5\u91cd\u65b0\u4ea4\u4ee3\u8fd9\u4ef6\u4e8b\u3002", resultSystemType = "task_interrupted")
                } else if (run == null && persisted?.phase == RunPhase.Ended && persisted.reply != null) {
                    agent.updateTask(task.id, if (persisted.runSucceeded == true) "completed" else "failed", result = persisted.reply)
                } else agent.updateTask(task.id, pair.first, pair.second, detailSystemType = when (current) {
                    is TaskState.WaitingConfirmation -> "wait_confirmation"
                    is TaskState.Terminal -> "saving"
                    null, TaskState.Idle -> "waiting"
                    else -> null
                })
            }
        }
    }
}

/**
 * \u7ed9\u4e2a\u4eba\u52a9\u7406\u770b\u7684\u957f\u671f\u8bb0\u5fc6:\u7f6e\u9876\u5728\u524d\u3001\u65b0\u7684\u5728\u524d,\u6700\u591a [PERSONAL_MEMORY_ITEMS] \u6761\u3001[max] \u4e2a\u5b57\u3002
 * \u6309\u6574\u6761\u88c5:\u4e0b\u4e00\u6761\u88c5\u4e0d\u4e0b\u5c31\u5230\u6b64\u4e3a\u6b62,\u4e0d\u4ece\u4e2d\u95f4\u622a\u65ad\u3002Orbit \u81ea\u5df1\u5f52\u7eb3\u51fa\u6765\u7684\u90a3\u51e0\u6761\u4e0d\u662f\u7528\u6237\u8bf4\u7684,\u6807\u8bb0\u653e\u5728\u8fd9\u4e00\u6761\u7684\u6700\u524d\u9762——
 * \u653e\u5728\u540e\u9762\u7684\u8bdd,\u6b63\u597d\u88ab\u622a\u5230\u7684\u90a3\u4e00\u6761\u4f1a\u53ea\u5269\u5185\u5bb9\u3001\u4e22\u4e86\u8fd9\u552f\u4e00\u7684\u6765\u6e90\u8bf4\u660e\u3002
 */
internal fun personalMemoryText(items: List<MemoryItem>, max: Int = PERSONAL_MEMORY_CHARS): String {
    val out = StringBuilder()
    for (m in items.filter { it.status == MemoryStatus.active }
        .sortedWith(compareByDescending<MemoryItem> { it.pinned }.thenByDescending { it.updatedAt }).take(PERSONAL_MEMORY_ITEMS)) {
        val line = if (m.source.type == MemoryContext.INFERRED) PERSONAL_INFERRED_MARK + m.content else m.content
        if (out.length + line.length + 1 > max) break
        if (out.isNotEmpty()) out.append('\n')
        out.append(line)
    }
    return out.toString()
}

internal const val PERSONAL_INFERRED_MARK = "(Orbit \u81ea\u5df1\u5f52\u7eb3\u7684,\u4e0d\u662f\u7528\u6237\u8bf4\u7684)"
private const val PERSONAL_MEMORY_ITEMS = 40
private const val PERSONAL_MEMORY_CHARS = 6500
