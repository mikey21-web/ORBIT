package com.orbit.assistant.terminal

import android.content.Context
import com.orbit.assistant.cap.sandbox.AndroidSandbox
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.ProjectStore
import com.orbit.assistant.chat.WorkspaceResolver
import com.orbit.assistant.core.cap.sandbox.SandboxShell
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.workspace.SandboxError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * \u7528\u6237\u7ec8\u7aef:\u8fdb\u7a0b\u91cc\u4e00\u4efd,\u6309\u6c99\u7bb1\u5de5\u4f5c\u533a([WorkspaceKey])\u7ba1\u7406\u4f1a\u8bdd(\u540c\u9879\u76ee\u5bf9\u8bdd\u5171\u7528\u540c\u4e00\u4e2a\u9879\u76ee\u7ec8\u7aef)\u3002
 * \u7ec8\u7aef\u4e0d\u5c5e\u4e8e\u4efb\u4f55\u4efb\u52a1,\u4e0d\u7ecf\u8fc7\u6a21\u578b,\u4e5f\u4e0d\u5199\u8fd0\u884c\u8bb0\u5f55;\u540c\u4e00\u5de5\u4f5c\u533a\u53ea\u5f00\u4e00\u4e2a,\u5168\u5c40\u6700\u591a [MAX_SESSIONS] \u4e2a\u3002
 * \u5bf9\u8bdd\u6216\u9879\u76ee\u5220\u9664\u3001\u6811\u9501\u6536\u56de\u3001\u7528\u6237\u5173\u95ed\u90fd\u4f1a\u7ed3\u675f\u5bf9\u5e94\u4f1a\u8bdd\u3002
 */
class TerminalHub internal constructor(
    private val conversations: ConversationStore,
    private val projects: ProjectStore? = null,
    private val resolveWorkspace: (String) -> WorkspaceKey,
    private val awaitReady: suspend () -> SandboxStatus,
    private val isolationIssue: () -> String?,
    private val openShell: suspend (WorkspaceKey, Int, Int) -> SandboxShell,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private class AndroidRuntime(context: Context) {
        val app: Context = context.applicationContext
        val state = SandboxState.get(app)
        val sandbox = AndroidSandbox(app, state)
    }

    private constructor(
        runtime: AndroidRuntime,
        conversations: ConversationStore,
        projects: ProjectStore?,
    ) : this(
        conversations = conversations,
        projects = projects,
        resolveWorkspace = { id -> WorkspaceResolver.resolveFor(runtime.app, id) },
        awaitReady = { runtime.sandbox.awaitReady(PREPARE_WAIT_MS) },
        isolationIssue = { runtime.state.isolationIssue },
        openShell = { key, cols, rows -> runtime.sandbox.openShell(key, cols, rows) },
    )

    constructor(
        context: Context,
        conversations: ConversationStore,
        projects: ProjectStore? = null,
    ) : this(AndroidRuntime(context), conversations, projects)

    private val mutex = Mutex()
    private val _sessions = MutableStateFlow<Map<String, TerminalSession>>(emptyMap())
    val sessions: StateFlow<Map<String, TerminalSession>> = _sessions.asStateFlow()

    init {
        // \u5220\u9664\u4e8b\u4ef6\u4e0d\u91cd\u653e:\u7acb\u523b\u8ba2\u9605\u4e0a,\u521a\u5efa\u597d\u5c31\u53d1\u751f\u7684\u5220\u9664\u4e5f\u6536\u5f97\u5230
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            conversations.deletions.collect { id -> closeWorkspace(WorkspaceKey.Conversation(id)) }
        }
        projects?.let { store ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                store.deletions.collect { projectId -> closeWorkspace(WorkspaceKey.Project(projectId)) }
            }
        }
    }

    fun session(conversationId: String): TerminalSession? =
        sessionForWorkspace(resolveWorkspace(conversationId))

    fun sessionForWorkspace(key: WorkspaceKey): TerminalSession? = _sessions.value[key.wire]

    /** \u6253\u5f00\u6216\u9644\u7740\u8fd9\u4e2a\u5bf9\u8bdd\u6240\u5c5e\u5de5\u4f5c\u533a\u7684\u7ec8\u7aef;\u8fd0\u884c\u73af\u5883\u6ca1\u51c6\u5907\u597d\u65f6\u5148\u7b49\u5b83(\u6700\u591a\u4e24\u5206\u949f)\u3002 */
    suspend fun open(conversationId: String, title: String?, cols: Int = 80, rows: Int = 24): TerminalSession {
        val key = resolveWorkspace(conversationId)
        val displayTitle = if (key is WorkspaceKey.Project) projects?.get(key.id)?.name ?: title else title
        return openWorkspace(key, displayTitle, cols, rows)
    }

    /** \u6253\u5f00\u6216\u9644\u7740\u6307\u5b9a\u5de5\u4f5c\u533a [key] \u7684\u7ec8\u7aef;\u8fd0\u884c\u73af\u5883\u6ca1\u51c6\u5907\u597d\u65f6\u5148\u7b49\u5b83(\u6700\u591a\u4e24\u5206\u949f)\u3002 */
    suspend fun openWorkspace(key: WorkspaceKey, title: String?, cols: Int = 80, rows: Int = 24): TerminalSession {
        val sessionKey = key.wire
        _sessions.value[sessionKey]?.let {
            if (it.phase.value == TerminalSession.Phase.Running) return it
            closeWorkspace(key)
        }
        return mutex.withLock {
            _sessions.value[sessionKey]?.let {
                if (it.phase.value == TerminalSession.Phase.Running) return@withLock it
                closeWorkspace(key)
            }
            // \u9000\u51fa\u3001\u88ab\u6536\u56de\u3001\u88ab\u5173\u6389\u7684\u4f1a\u8bdd\u4e0d\u518d\u5360\u540d\u989d\u3002
            _sessions.update { map -> map.filterValues { it.phase.value == TerminalSession.Phase.Running } }
            if (_sessions.value.size >= MAX_SESSIONS) {
                throw SandboxError("terminal_limit", "Close another terminal first.", recoverable = true)
            }
            val ready = awaitReady()
            when (ready) {
                is SandboxStatus.Ready -> Unit
                is SandboxStatus.Unsupported -> throw SandboxError("sandbox_unsupported", ready.reason, recoverable = false)
                else -> throw SandboxError("sandbox_unavailable", "The Linux environment is not ready yet.", recoverable = true)
            }
            val readyNetwork = (ready as SandboxStatus.Ready).network
            if (!readyNetwork && isolationIssue() != null) {
                throw SandboxError(
                    "sandbox_network_isolation_unavailable",
                    "The sandbox cannot cut off the network on this device, so the terminal is refused while network access is off.",
                    recoverable = true,
                )
            }
            val shell = openShell(key, cols, rows)
            val session = TerminalSession(sessionKey, title, readyNetwork, shell, scope)
            _sessions.update { it + (sessionKey to session) }
            session
        }
    }

    fun close(conversationId: String) = closeWorkspace(resolveWorkspace(conversationId))

    fun closeWorkspace(key: WorkspaceKey) {
        val sessionKey = key.wire
        var session: TerminalSession? = null
        _sessions.update { current ->
            session = current[sessionKey]
            current - sessionKey
        }
        session?.close()
    }

    fun closeAll() {
        var existing: Collection<TerminalSession> = emptyList()
        _sessions.update { current ->
            existing = current.values
            emptyMap()
        }
        existing.forEach { it.close() }
    }

    companion object {
        const val MAX_SESSIONS = 2
        private const val PREPARE_WAIT_MS = 120_000L
    }
}
