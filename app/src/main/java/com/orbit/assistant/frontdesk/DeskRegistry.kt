package com.orbit.assistant.frontdesk

import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.frontdesk.DESK_LINE_MAX_CHARS
import com.orbit.assistant.core.frontdesk.DeskBackground
import com.orbit.assistant.core.frontdesk.DeskLedger
import com.orbit.assistant.core.frontdesk.DeskSink
import com.orbit.assistant.core.frontdesk.DeskTaskEntry
import com.orbit.assistant.core.frontdesk.DeskTaskPort
import com.orbit.assistant.core.frontdesk.DeskToolExecutor
import com.orbit.assistant.core.frontdesk.DeskWords
import com.orbit.assistant.core.frontdesk.FrontDesk
import com.orbit.assistant.core.frontdesk.ReportPolicy
import com.orbit.assistant.core.frontdesk.deskBackground
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import com.orbit.assistant.task.TaskRun
import com.orbit.assistant.task.TaskService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.coroutines.CoroutineContext

/**
 * \u6bcf\u6761\u4f1a\u8bdd\u4e00\u4e2a\u5e38\u9a7b\u524d\u53f0,\u6309\u4f1a\u8bdd\u7f16\u53f7\u61d2\u5efa:\u5efa\u7684\u65f6\u5019\u4ece\u4f1a\u8bdd\u91cc\u8bb0\u4e0b\u7684 `deskTasks` \u63a5\u56de\u4e4b\u524d\u6d3e\u8fc7\u7684\u4efb\u52a1\u3002
 * \u5404\u5165\u53e3(\u804a\u5929\u9875\u3001\u8bed\u97f3\u901a\u8bdd……)\u4ece\u8fd9\u91cc\u62ff\u540c\u4e00\u4e2a\u524d\u53f0\u3001\u5b83\u7684\u5de5\u5177\u6267\u884c\u5668\u548c\u6bcf\u6b21\u8c03\u6a21\u578b\u524d\u7684\u80cc\u666f;\u4f1a\u8bdd\u5220\u6389\u540e\u5b83\u7684\u524d\u53f0\u4e00\u5e76\u6536\u6389\u3002
 * \u6bcf\u4e2a\u524d\u53f0\u5728\u81ea\u5df1\u7684 [SupervisorJob] \u4f5c\u7528\u57df\u91cc\u8dd1,\u4e00\u4e2a\u524d\u53f0\u7684\u534f\u7a0b\u51fa\u9519\u4e0d\u5f71\u54cd\u522b\u7684\u3002
 */
class DeskRegistry(
    private val conversations: ConversationStore,
    private val tasks: DeskTaskPort,
    private val sink: DeskSink,
    private val memory: suspend (String) -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    context: CoroutineContext = Dispatchers.Default,
) {
    constructor(app: OrbitApp) : this(app, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private constructor(app: OrbitApp, scope: CoroutineScope) : this(
        app.conversations,
        AppDeskTaskPort(
            app.conversations,
            app.taskState.runs.map { list -> list.map { TaskRunDesk(app, it) } },
            { app.taskState.runs.value.map { TaskRunDesk(app, it) } },
            { words, child, brief -> TaskService.start(app, words, child, brief = brief) },
            // \u4efb\u52a1\u670d\u52a1\u6bcf\u6b21\u51b3\u5b9a\u5f00\u59cb\u8fd8\u662f\u6392\u961f\u65f6\u7b97\u51fa\u5e76\u53d1\u5e03\u7684\u4e0a\u9650,\u4e24\u8fb9\u770b\u7684\u662f\u540c\u4e00\u4e2a\u6570\u3002
            { app.taskState.parallelLimit.value.max },
            scope,
            { tr(R.string.desk_task_not_started) },
            { tr(R.string.task_interrupted) },
        ),
        DeskNotifier(app.conversations) { DeskNotifier.post(app, it) },
        AppDeskMemory(
            { app.memory.settings().switches.value.useMemory },
            { app.memory.store().let { it.reloadIfNeeded(); it.items.value } },
        )::recall,
    )

    private val root = SupervisorJob()
    private val scope = CoroutineScope(root + context)

    private class Desk(val desk: FrontDesk, val ledger: DeskLedger, val scope: CoroutineScope)

    private val desks = HashMap<String, Desk>()

    init {
        scope.launch { conversations.deletions.collect(::forget) }
    }

    /** \u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0;\u7b2c\u4e00\u6b21\u8981\u65f6\u5efa,\u5e76\u63a5\u56de\u4f1a\u8bdd\u91cc\u8bb0\u7740\u7684\u4efb\u52a1\u3002 */
    fun desk(conversationId: String): FrontDesk = entry(conversationId).desk

    /**
     * \u7ed9\u4e00\u4e2a\u5165\u53e3\u7528\u7684\u524d\u53f0\u5de5\u5177\u6267\u884c\u5668:\u548c\u524d\u53f0\u5171\u7528\u8d26\u672c,\u6d3e\u51fa\u7684\u4efb\u52a1\u4ea4\u7ed9\u524d\u53f0\u8ddf\u8fdb\u3002
     * [words] \u7531\u5165\u53e3\u7ed9(\u6838\u5bf9\u8fd9\u6bb5\u786e\u5b9e\u662f\u7528\u6237\u5728\u8fd9\u4e2a\u5165\u53e3\u8bf4\u8fc7\u7684,\u4ea4\u51fa\u6240\u5728\u7684\u6574\u53e5)\u3002
     */
    fun executor(conversationId: String, words: DeskWords): DeskToolExecutor {
        val entry = entry(conversationId)
        return DeskToolExecutor(tasks, entry.ledger, words, clock, conversationId) { entry.desk.track(it.taskId, it.title) }
    }

    /** \u6bcf\u6b21\u8c03\u6a21\u578b\u524d\u7ed9\u524d\u53f0\u5907\u7684\u80cc\u666f:\u8fd9\u6761\u4f1a\u8bdd\u7684\u4efb\u52a1\u677f\u548c\u8fd9\u53e5\u8bdd\u7684\u76f8\u5173\u8bb0\u5fc6\u3002 */
    fun background(conversationId: String): DeskBackground =
        deskBackground({ desk(conversationId).active.value }, memory)

    /**
     * \u8fd0\u884c [runKey] \u4ee5 [end] \u6536\u5c3e\u65f6,\u662f\u4e0d\u662f\u6709\u4e00\u4e2a\u524d\u53f0\u6b64\u523b\u6b63\u8ddf\u7740\u8fd9\u6b21\u8fd0\u884c\u3001\u4f1a\u628a\u8fd9\u4e2a\u7ed3\u5c40\u8bf4\u51fa\u6765(\u9875\u9762\u5f00\u7740\u5728\u804a\u5929\u91cc\u8bf4,
     * \u4e0d\u5728\u65f6\u515c\u5e95\u53d1\u4e00\u6761\u901a\u77e5)\u3002\u662f\u7684\u8bdd\u524d\u53f0\u5c31\u662f\u552f\u4e00\u7684\u58f0\u97f3,\u4efb\u52a1\u4e0d\u518d\u81ea\u5df1\u53d1\u300c\u4efb\u52a1\u5b8c\u6210\u300d\u3002
     * \u4e0d\u7b97\u7684:\u5b50\u4f1a\u8bdd\u91cc\u76f4\u63a5\u5f00\u7684\u53e6\u4e00\u6b21\u8fd0\u884c(\u7aef\u53e3\u8ddf\u7684\u4e0d\u662f\u5b83)\u3001\u524d\u53f0\u4f1a\u8bdd\u5df2\u5220(\u524d\u53f0\u6536\u6389\u4e86)\u3001\u8fdb\u7a0b\u91cd\u542f\u540e\u6ca1\u63a5\u56de\u3001
     * \u7528\u6237\u81ea\u5df1\u53d6\u6d88\u7684(\u524d\u53f0\u4e0d\u8bf4)\u3001\u8fd8\u6ca1\u6536\u5c3e\u7684\u3002
     */
    fun reportsEnding(runKey: String, end: TaskState): Boolean {
        if (end !is TaskState.Terminal || !ReportPolicy.saysEnding(end)) return false
        val taskId = tasks.followedTaskOf(runKey) ?: return false
        return synchronized(desks) { desks.values.any { it.desk.tracks(taskId) } }
    }

    /** \u4f1a\u8bdd\u5220\u6389\u4e86:\u6536\u6389\u5b83\u7684\u524d\u53f0(\u4e0d\u78b0\u540e\u53f0\u4efb\u52a1)\u3002 */
    fun forget(conversationId: String) {
        val removed = synchronized(desks) { desks.remove(conversationId) } ?: return
        removed.scope.cancel()
    }

    private fun entry(conversationId: String): Desk {
        synchronized(desks) { desks[conversationId]?.let { return it } }
        val restored = restoredEntries(conversationId)
        val entry = synchronized(desks) {
            // \u4e24\u4e2a\u5165\u53e3\u540c\u65f6\u6765\u8981\u65f6\u53ea\u7559\u5148\u653e\u8fdb\u53bb\u7684\u90a3\u4e2a\u3002
            desks[conversationId]?.let { return it }
            val deskScope = CoroutineScope(scope.coroutineContext + SupervisorJob(root))
            val ledger = DeskLedger()
            Desk(FrontDesk(conversationId, deskScope, tasks, ledger, ReportPolicy(clock), sink, clock), ledger, deskScope)
                .also { desks[conversationId] = it }
        }
        // \u63a5\u56de\u8981\u8bfb\u5b50\u4f1a\u8bdd,\u4e0d\u5360\u8fd9\u628a\u9501;\u63a5\u56de\u672c\u8eab\u53ef\u4ee5\u91cd\u590d\u505a,\u5148\u62ff\u5230\u524d\u53f0\u7684\u5165\u53e3\u4e0d\u53d7\u5f71\u54cd\u3002
        entry.desk.restore(restored)
        return entry
    }

    /**
     * \u4f1a\u8bdd\u91cc\u8bb0\u7740\u7684\u3001\u524d\u53f0\u6d3e\u8fc7\u7684\u4efb\u52a1(\u6309\u7b2c\u4e00\u6b21\u51fa\u73b0\u7684\u5148\u540e)\u3002\u6807\u9898\u53d6\u5b50\u4f1a\u8bdd\u7684\u6807\u9898,\u6ca1\u6709\u5c31\u7528\u5b50\u4f1a\u8bdd\u7b2c\u4e00\u53e5\u8bdd,
     * \u518d\u6ca1\u6709\u7528\u6d3e\u5355\u90a3\u4e00\u8f6e\u7528\u6237\u8bf4\u7684\u8bdd;\u539f\u8bdd\u53d6\u5b50\u4f1a\u8bdd\u7b2c\u4e00\u53e5\u8bdd\u3002
     */
    private fun restoredEntries(conversationId: String): List<DeskTaskEntry> {
        val firstSeen = LinkedHashMap<String, com.orbit.assistant.core.agent.Turn>()
        for (turn in conversations.turns(conversationId)) for (id in turn.deskTasks) firstSeen.putIfAbsent(id, turn)
        return firstSeen.map { (child, parentTurn) ->
            val first = conversations.turns(child).firstOrNull()
            val words = first?.userText.orEmpty()
            val title = (conversations.title(child) ?: words.ifBlank { parentTurn.userText }).takeWhole(DESK_LINE_MAX_CHARS)
            DeskTaskEntry(child, title, words, first?.atMs ?: parentTurn.atMs ?: 0L)
        }
    }

}

/**
 * \u7ed9\u5728\u8dd1\u7684\u4efb\u52a1\u8865\u4e00\u53e5\u8bdd,\u8d70\u672c\u673a\u63d2\u8bdd:\u6536\u4ef6\u7bb1\u6536\u4e0b(\u4e0b\u4e00\u6b65\u5c31\u5e26\u4e0a)\u6216\u8f6c\u6210\u4efb\u52a1\u6536\u5c3e\u540e\u7684\u4e0b\u4e00\u4ef6\u4e8b\u90fd\u7b97\u6536\u4e0b,
 * \u4efb\u52a1\u5df2\u505c\u3001\u8fd9\u53e5\u4f5c\u5e9f\u6216\u6839\u672c\u6ca1\u8bb0\u4e0b\u624d\u7b97\u6ca1\u6536\u4e0b\u3002\u4e0d\u8d70\u8fdc\u7a0b\u8ffd\u52a0:\u90a3\u6761\u8981\u6c42\u4efb\u52a1\u5e26 MCP \u5916\u90e8\u7f16\u53f7,\u524d\u53f0\u6d3e\u51fa\u7684\u5b50\u4efb\u52a1\u6ca1\u6709\u3002
 */
internal fun steerLocally(words: String, steer: (text: String, messageId: String) -> Unit, notes: () -> List<SteerNote>): Boolean {
    val id = UUID.randomUUID().toString()
    steer(words, id)
    return when (notes().firstOrNull { it.id == id }?.state) {
        null, SteerState.Cancelled, SteerState.Withdrawn -> false
        else -> true
    }
}

/** \u4efb\u52a1\u670d\u52a1\u91cc\u7684\u4e00\u4ef6\u4efb\u52a1,\u7ed9\u524d\u53f0\u7aef\u53e3\u7528\u3002 */
private class TaskRunDesk(private val app: OrbitApp, private val run: TaskRun) : DeskRun {
    override val conversationId: String get() = run.conversationId
    override val key: String get() = run.key
    override val state: StateFlow<TaskState> get() = run.state
    override fun steer(words: String): Boolean = steerLocally(words, run::steer) { run.steers.value }
    override fun answer(words: String) = TaskService.answer(app, words, run.key)
    override fun cancel() = TaskService.cancel(app, run.key)
}
