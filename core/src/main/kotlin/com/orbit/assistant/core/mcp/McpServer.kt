package com.orbit.assistant.core.mcp

import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.action.ApprovalSettings
import com.orbit.assistant.core.action.Origin
import com.orbit.assistant.core.action.execution
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.MemoryRunStore
import com.orbit.assistant.core.run.RunEventBus
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunPhase
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.run.RunStore
import com.orbit.assistant.core.run.StoredRun
import com.orbit.assistant.core.tool.ToolDispatcher
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** \u4f20\u8f93\u5c42\u6869\u5b9e\u73b0\u8fd9\u4e2a\u63a5\u53e3\uff0c\u5916\u90e8\u8fde\u63a5\u53ea\u80fd\u62ff\u5230 ID \u548c\u4e8b\u4ef6\u6d41\u3002 */
fun interface McpTaskHost {
    fun submit(spec: RunSpec): McpTaskLink
}

class McpTaskLink(val id: RunId, val events: RunEventBus, val cancel: () -> Unit = {})

/** \u4e00\u4e2a\u65e0\u6a21\u578b\u7684\u4f1a\u8bdd\u578b Run\u3002\u76ee\u5f55\u5f00\u5c40\u51bb\u7ed3\uff0c\u6240\u6709\u5de5\u5177\u90fd\u7ecf\u8fc7 ActionExecutor\u3002 */
class McpToolSession internal constructor(
    val spec: RunSpec,
    private val tools: ToolDispatcher,
    private val store: RunStore,
    approvals: ApprovalSettings,
    private val clock: () -> Long,
) {
    val events = RunEventBus()
    private val lock = Mutex()
    private var step = 0
    private var closed = false
    private val offered = tools.definitions().map { it.name }.toSet()
    private val executor = ActionExecutor(tools, OperationGuards(), null, gate = {},
        recorder = ActionRecorder(events, clock), offScreen = tools.offScreenGuard(), approvals = approvals,
        provenance = spec.provenance, autonomous = true)

    init {
        store.save(StoredRun(spec.id, spec.threadId, spec.goal, RunPhase.Running, roundInProgress = true))
        events.event(RunEvent.State(clock(), "mcp_session_started", spec.id.value))
    }

    fun tools() = tools.definitions()

    suspend fun call(name: String, argumentsJson: String): JsonObject = lock.withLock {
        if (closed) return@withLock error("session_closed")
        if (name !in offered) return@withLock error("unknown_tool")
        step++
        val outcome = executor.run(Part.ToolCall("mcp_$step", name, argumentsJson), Origin.McpTool(step))
        val content = outcome.execution().content
        events.event(RunEvent.ToolResult(clock(), step, name, content.toString(), null, null, 0, callId = "mcp_$step"))
        content
    }

    suspend fun close() = lock.withLock {
        if (closed) return@withLock
        closed = true
        store.get(spec.id)?.let { store.save(it.copy(phase = RunPhase.Ended, roundInProgress = false)) }
        events.event(RunEvent.State(clock(), "mcp_session_ended", spec.id.value))
    }

    private fun error(code: String) = buildJsonObject { put("ok", false); put("error", code) }
}

/** \u672c\u673a\u4f20\u8f93\u6869\u7684\u6838\u5fc3\u5165\u53e3\uff1b\u771f\u6b63\u7684 socket/\u6388\u6743\u5c42\u53ea\u9700\u6620\u5c04\u5230\u8fd9\u4e09\u4e2a\u64cd\u4f5c\u3002 */
class McpServer(
    private val assemble: (RunSpec) -> ToolDispatcher,
    private val tasks: McpTaskHost,
    private val store: RunStore = MemoryRunStore(),
    private val approvals: ApprovalSettings = ApprovalSettings.ASK,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun openToolSession(threadId: String, attendance: Attendance = Attendance.Unattended): McpToolSession {
        val spec = RunSpec(RunId(UUID.randomUUID().toString()), "MCP tool session", threadId,
            provenance = RunProvenance(RunOrigin.Mcp, attendance))
        return McpToolSession(spec, assemble(spec), store, approvals, clock)
    }

    fun submitTask(goal: String, threadId: String, attendance: Attendance = Attendance.Unattended): McpTaskLink {
        val spec = RunSpec(RunId(UUID.randomUUID().toString()), goal, threadId,
            provenance = RunProvenance(RunOrigin.Mcp, attendance))
        return tasks.submit(spec)
    }
}
