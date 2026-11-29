package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** \u524d\u53f0\u773c\u91cc\u4e00\u4ef6\u4efb\u52a1\u6240\u5904\u7684\u9636\u6bb5\u3002 */
enum class DeskTaskPhase { Running, Queued, NeedsYou, Done, Failed, Cancelled }

/** \u5728\u505a\u3001\u8981\u4f60\u5904\u7406\u7684\u4efb\u52a1\u6700\u591a\u8bb0\u8fd9\u4e48\u591a\u6761\u6700\u8fd1\u8fdb\u5c55\u3002 */
const val DESK_RECENT_LINES = 3

/** \u4e00\u4ef6\u4efb\u52a1\u7684\u5168\u7a0b\u6700\u591a\u8bb0\u8fd9\u4e48\u591a\u6b65(\u8fdb\u5ea6\u6761\u5c55\u5f00\u65f6\u770b\u7684),\u66f4\u65e9\u7684\u4e22\u6389\u3002 */
const val DESK_STEPS_MAX = 60

/** \u4e00\u4ef6\u4efb\u52a1\u8d70\u8fc7\u7684\u4e00\u6b65:[text] \u5df2\u5265\u7ec6\u8282\u3001\u622a\u77ed,[atMs] \u662f\u7b2c\u4e00\u6b21\u770b\u5230\u8fd9\u4e00\u6b65\u7684\u65f6\u523b\u3002 */
data class DeskStep(val text: String, val atMs: Long)

/**
 * \u4e00\u4ef6\u4efb\u52a1\u6b64\u523b\u5728\u7b49\u7528\u6237\u505a\u7684\u4e8b:[action] \u4e3a null \u65f6\u662f\u5728\u95ee\u4e00\u4e2a\u95ee\u9898([prompt],[options] \u975e\u7a7a\u65f6\u662f\u53ef\u9009\u7684\u51e0\u9879);
 * \u5426\u5219\u662f\u8981\u7528\u6237\u52a8\u624b(\u786e\u8ba4\u3001\u63a5\u7ba1\u3001\u8ba9\u524d\u7f6e\u6761\u4ef6\u6ee1\u8db3),[prompt] \u662f\u4efb\u52a1\u7ed9\u7684\u8bf4\u660e(\u53ef\u80fd\u6ca1\u6709)\u3002[prompt] \u662f\u539f\u6587,\u4e0d\u5265\u4e0d\u622a\u3002
 */
data class DeskNeed(val prompt: String?, val options: List<String>? = null, val action: ActionKind? = null)

/**
 * \u524d\u53f0\u5217\u51fa\u7684\u4e00\u4ef6\u4efb\u52a1:[line] \u662f\u5f53\u524d\u4e00\u53e5\u8bdd(\u5df2\u5265\u7ec6\u8282),[position] \u662f\u6392\u961f\u65f6\u6392\u7b2c\u51e0(\u4ece 1 \u8d77);
 * [recent] \u662f\u5728\u505a\u3001\u8981\u4f60\u5904\u7406\u65f6\u6700\u8fd1\u51e0\u6761\u4e0d\u540c\u7684\u8fdb\u5c55(\u5df2\u5265\u7ec6\u8282,\u6700\u65b0\u7684\u5728\u6700\u540e,\u6700\u591a [DESK_RECENT_LINES] \u6761)\u3002
 * [goal] \u662f\u4ea4\u7ed9\u540e\u53f0\u7684\u539f\u8bdd;[startedAt] \u662f\u5f00\u59cb\u505a\u7684\u65f6\u523b(\u6392\u961f\u65f6\u4e3a null);[steps] \u662f\u5230\u6b64\u523b\u8d70\u8fc7\u7684\u6bcf\u4e00\u6b65
 * (\u6700\u591a [DESK_STEPS_MAX] \u6b65,\u6700\u65b0\u7684\u5728\u6700\u540e);[need] \u662f\u8981\u4f60\u5904\u7406\u65f6\u5728\u7b49\u4f60\u505a\u7684\u4e8b;[updatedAt] \u662f\u6700\u8fd1\u4e00\u6b21\u6709\u53d8\u5316\u7684\u65f6\u523b\u3002
 */
data class DeskTaskView(
    val taskId: String,
    val title: String,
    val state: DeskTaskPhase,
    val line: String?,
    val position: Int?,
    val recent: List<String> = emptyList(),
    val goal: String? = null,
    val startedAt: Long? = null,
    val steps: List<DeskStep> = emptyList(),
    val need: DeskNeed? = null,
    val updatedAt: Long = 0L,
)

/**
 * \u4e00\u6761\u4f1a\u8bdd\u5e38\u9a7b\u7684\u524d\u53f0:\u6309\u4efb\u52a1\u7f16\u53f7\u8ba2\u9605\u5b83\u6d3e\u51fa\u7684\u5404\u4ef6\u4efb\u52a1,\u628a\u503c\u5f97\u8bf4\u7684\u53d8\u5316(\u89c1 [DeskEvents]\u3001[ReportPolicy])
 * \u6309\u53d1\u751f\u5148\u540e\u6392\u6210\u4e00\u961f,\u4e00\u6761\u4e00\u6761\u4ea4\u7ed9\u6b64\u523b\u63a5\u7740\u7684\u5165\u53e3 [DeskSurface];\u6ca1\u6709\u5165\u53e3\u5728\u7ebf\u65f6\u4ea4\u7ed9 [DeskSink]\u3002
 * \u524d\u53f0\u81ea\u5df1\u4e0d\u8bf4\u8bdd\u3001\u4e0d\u6301\u6709\u6a21\u578b:\u600e\u4e48\u8bf4\u7531\u5404\u5165\u53e3\u81ea\u5df1\u5b9a\u3002
 *
 * \u6295\u9012\u89c4\u5219:\u540c\u4e00\u65f6\u523b\u53ea\u9001\u4e00\u6761,\u4e0a\u4e00\u6761\u9001\u5b8c(\u5165\u53e3\u8bf4\u5b8c)\u624d\u9001\u4e0b\u4e00\u6761;\u5165\u53e3\u8bf4\u5230\u4e00\u534a\u88ab\u6253\u65ad\u65f6,\u8fd9\u6761\u6539\u4ea4\u7ed9\u4e4b\u540e\u6362\u4e0a\u6765\u7684\u5165\u53e3,
 * \u6ca1\u6709\u65b0\u5165\u53e3\u5c31\u4ea4\u7ed9 sink,\u6bcf\u6761\u53ea\u9001\u8fbe\u4e00\u6b21\u3002
 */
class FrontDesk(
    private val conversationId: String,
    private val scope: CoroutineScope,
    private val tasks: DeskTaskPort,
    private val ledger: DeskLedger,
    private val policy: ReportPolicy,
    private val sink: DeskSink,
    /** \u8bb0\u6bcf\u4e00\u6b65\u65f6\u523b\u7528\u7684\u949f;\u6d4b\u8bd5\u6362\u6210\u5047\u7684\u3002 */
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val reports = Channel<DeskReport>(Channel.UNLIMITED)
    private val tracked = HashSet<String>()
    private val views = MutableStateFlow<List<DeskTaskView>>(emptyList())

    private val current = MutableStateFlow<DeskSurface?>(null)
    private val surface: DeskSurface? get() = current.value

    /** \u6b64\u523b\u63a5\u7740\u7684\u5165\u53e3;\u5165\u53e3\u65ad\u5f00\u540e\u4e3a null\u3002\u522b\u7684\u5165\u53e3\u53ef\u636e\u6b64\u5728\u7a7a\u51fa\u6765\u65f6\u63a5\u4e0a,\u4e0d\u53bb\u62a2\u6b63\u5728\u7528\u7684(\u6bd4\u5982\u901a\u8bdd)\u3002 */
    val attached: StateFlow<DeskSurface?> = current.asStateFlow()

    /** \u8fd9\u6b21\u5bf9\u8bdd\u524d\u53f0\u6d3e\u8fc7\u7684\u4efb\u52a1\u53ca\u5404\u81ea\u9636\u6bb5,\u6309\u6d3e\u5355\u5148\u540e;\u6536\u5c3e\u4e86\u7684\u7559\u5728\u5217\u8868\u91cc,\u6807\u6210\u5bf9\u5e94\u7ec8\u6001\u3002 */
    val active: StateFlow<List<DeskTaskView>> = views.asStateFlow()

    init {
        scope.launch { for (report in reports) deliver(report) }
    }

    /** \u63a5\u4e0a\u4e00\u4e2a\u5165\u53e3(\u66ff\u6362\u4e4b\u524d\u63a5\u7740\u7684);\u5173\u6389\u8fd4\u56de\u7684\u53e5\u67c4\u5373\u65ad\u5f00,\u4e4b\u540e\u7684\u6c47\u62a5\u4ea4\u7ed9 sink\u3002 */
    fun attach(surface: DeskSurface): AutoCloseable {
        current.value = surface
        return AutoCloseable { current.compareAndSet(surface, null) }
    }

    /** \u5f00\u59cb\u8ddf\u4e00\u4ef6\u521a\u6d3e\u51fa\u7684\u4efb\u52a1(\u6d3e\u5355\u65f6\u8d26\u672c\u5df2\u7531\u6d3e\u5355\u65b9\u8bb0\u597d);\u540c\u4e00\u4ef6\u53ea\u8ddf\u4e00\u6b21,\u4e0d\u8ba4\u8bc6\u7684\u7f16\u53f7\u5ffd\u7565\u3002 */
    fun track(taskId: String, title: String) {
        follow(taskId, title, report = true)
    }

    /** \u8fd9\u4ef6\u4efb\u52a1\u5728\u4e0d\u5728\u8fd9\u4e2a\u524d\u53f0\u7684\u8ddf\u8fdb\u91cc(\u6d3e\u51fa\u540e\u4ea4\u7ed9\u5b83\u8ddf,\u6216\u91cd\u5f00\u4f1a\u8bdd\u65f6\u63a5\u56de\u8fc7)\u3002 */
    fun tracks(taskId: String): Boolean = synchronized(tracked) { taskId in tracked }

    /**
     * \u7528\u6237\u5728\u754c\u9762\u4e0a\u76f4\u63a5\u56de\u7b54\u8fd9\u4ef6\u4efb\u52a1\u5728\u95ee\u7684\u95ee\u9898(\u70b9\u4e86\u95ee\u9898\u5361\u4e0a\u7684\u4e00\u4e2a\u9009\u9879);\u4e0d\u5f52\u8fd9\u4e2a\u524d\u53f0\u8ddf\u7684\u4efb\u52a1\u4e0d\u8ba4\u3002
     * \u8fd4\u56de\u4efb\u52a1\u6536\u4e0b\u4e86\u6ca1\u6709\u3002
     */
    fun answer(taskId: String, words: String): Boolean = tracks(taskId) && tasks.answer(taskId, words)

    /** \u7528\u6237\u5728\u754c\u9762\u4e0a\u70b9\u4e86\u505c\u6b62\u8fd9\u4ef6\u4efb\u52a1;\u4e0d\u5f52\u8fd9\u4e2a\u524d\u53f0\u8ddf\u7684\u4efb\u52a1\u4e0d\u8ba4\u3002\u8fd4\u56de\u505c\u4e0b\u4e86\u6ca1\u6709\u3002 */
    fun cancel(taskId: String): Boolean = tracks(taskId) && tasks.cancel(taskId)

    /**
     * \u4f1a\u8bdd\u91cd\u65b0\u6253\u5f00\u65f6\u63a5\u56de\u4e4b\u524d\u6d3e\u8fc7\u7684\u4efb\u52a1:\u8865\u56de\u8d26\u672c,\u8fd8\u5728\u8dd1\u7684\u91cd\u65b0\u8ba2\u9605\u3001\u53ea\u6c47\u62a5\u4e4b\u540e\u7684\u53d8\u5316;
     * \u5df2\u7ecf\u6536\u5c3e\u7684\u53ea\u6807\u51fa\u7ec8\u6001,\u4e0d\u518d\u6c47\u62a5\u3002
     */
    fun restore(entries: List<DeskTaskEntry>) {
        for (entry in entries) {
            if (ledger.get(entry.taskId) == null) ledger.add(entry)
            follow(entry.taskId, entry.title, report = false)
        }
    }

    /** [report] \u4e3a false \u65f6\u5f53\u524d\u72b6\u6001\u53ea\u7528\u6765\u6807\u9636\u6bb5,\u4e0d\u5f53\u6210\u4e00\u6b21\u53d8\u5316\u6c47\u62a5(\u63a5\u56de\u65f6\u8fd9\u4e9b\u65e9\u5df2\u8bf4\u8fc7)\u3002 */
    private fun follow(taskId: String, title: String, report: Boolean) {
        val states = tasks.state(taskId) ?: return
        synchronized(tracked) { if (!tracked.add(taskId)) return }
        val current = states.value
        updateView(taskId, title, current)
        // \u63a5\u56de\u65f6\u5df2\u6536\u5c3e\u7684\u53ea\u6807\u7ec8\u6001;\u521a\u6d3e\u51fa\u5c31\u6536\u5c3e\u7684(\u5f88\u5feb\u5931\u8d25)\u7167\u5e38\u6c47\u62a5\u8fd9\u4e00\u6761\u3002
        if (!report && current is TaskState.Terminal) return
        scope.launch {
            var previous: TaskState? = if (report) null else current
            // \u6536\u5230\u7ec8\u6001\u90a3\u4e00\u6761\u5c31\u505c\u6b62\u8ba2\u9605,\u4e4b\u540e\u72b6\u6001\u6d41\u518d\u53d8\u4e5f\u4e0d\u518d\u7406\u4f1a\u3002
            states.transformWhile { emit(it); it !is TaskState.Terminal }.collect { next ->
                val event = DeskEvents.classify(taskId, previous, next)
                previous = next
                updateView(taskId, title, next)
                if (event != null && policy.shouldReport(event)) reports.trySend(DeskReport(event, title))
            }
        }
    }

    private fun updateView(taskId: String, title: String, state: TaskState) {
        val now = clock()
        views.update { list ->
            // \u521a\u6d3e\u51fa\u3001\u4efb\u52a1\u670d\u52a1\u8fd8\u6ca1\u63a5\u624b\u7684(Idle):\u4e0d\u5728\u5f00\u59cb\u961f\u5217\u91cc\u5c31\u662f\u6b63\u5728\u5f00\u59cb,\u4e0d\u5f53\u6210\u6392\u961f(\u5426\u5219\u5361\u7247\u5148\u95ea\u300c\u6392\u961f\u4e2d\u300d,\u524d\u53f0\u4e5f\u7167\u7740\u8bf4\u8fd8\u5728\u6392\u961f)
            val phase = if (state == TaskState.Idle && tasks.queuePosition(taskId) == null) DeskTaskPhase.Running else deskPhaseOf(state)
            val line = lineOf(state)
            val old = list.firstOrNull { it.taskId == taskId }
            val before = old?.recent.orEmpty()
            val moving = phase == DeskTaskPhase.Running || phase == DeskTaskPhase.NeedsYou
            val recent = if (line != null && moving) {
                // \u91cd\u590d\u51fa\u73b0\u7684\u4e00\u53e5\u632a\u5230\u6700\u540e,\u4e0d\u91cd\u590d\u8bb0\u3002
                (before - line + line).takeLast(DESK_RECENT_LINES)
            } else {
                before
            }
            // \u5168\u7a0b:\u548c\u4e0a\u4e00\u6b65\u8bf4\u7684\u4e0d\u4e00\u6837\u624d\u7b97\u65b0\u7684\u4e00\u6b65
            val steps = old?.steps.orEmpty().let { s ->
                if (line != null && moving && s.lastOrNull()?.text != line) (s + DeskStep(line, now)).takeLast(DESK_STEPS_MAX) else s
            }
            val startedAt = old?.startedAt ?: now.takeIf { phase != DeskTaskPhase.Queued }
            val changed = old == null || old.state != phase || old.line != line
            val view = DeskTaskView(
                taskId, title, phase, line, null, recent,
                goal = old?.goal ?: ledger.get(taskId)?.words?.ifBlank { null },
                startedAt = startedAt, steps = steps, need = needOf(state),
                updatedAt = if (changed) now else old!!.updatedAt,
            )
            val replaced = if (old != null) list.map { if (it.taskId == taskId) view else it } else list + view
            // \u4e00\u4ef6\u4efb\u52a1\u5f00\u59cb\u4f1a\u8ba9\u540e\u9762\u6392\u961f\u7684\u5f80\u524d\u632a,\u6392\u961f\u4f4d\u7f6e\u6bcf\u6b21\u90fd\u6574\u4f53\u91cd\u53d6\u3002
            replaced.map { it.copy(position = if (it.state == DeskTaskPhase.Queued) tasks.queuePosition(it.taskId) else null) }
        }
    }

    /** \u8981\u4f60\u5904\u7406\u65f6\u5728\u7b49\u4f60\u505a\u7684\u4e8b;\u4e0d\u5728\u7b49\u4f60\u65f6\u4e3a null\u3002\u8bf4\u660e\u662f\u539f\u6587(\u95ee\u9898\u5361\u4e0a\u8981\u770b\u5168,\u5f15\u53f7\u91cc\u7684\u9009\u9879\u3001\u540d\u5b57\u90fd\u7559\u7740)\u3002 */
    private fun needOf(state: TaskState): DeskNeed? = when (state) {
        is TaskState.WaitingInput -> DeskNeed(state.prompt.trim().ifBlank { null }, state.options?.takeIf { it.isNotEmpty() })
        is TaskState.WaitingConfirmation -> DeskNeed(null, action = ActionKind.Confirm)
        is TaskState.WaitingTakeover -> DeskNeed(state.message.trim().ifBlank { null }, action = ActionKind.Takeover)
        is TaskState.Held -> if (state.reason.needsYou) DeskNeed(state.reason.why.trim().ifBlank { null }, action = ActionKind.Prerequisite) else null
        else -> null
    }

    private suspend fun deliver(report: DeskReport) {
        var interrupted: DeskSurface? = null
        while (true) {
            val target = surface?.takeIf { it !== interrupted }
            if (target == null) {
                record(report)
                return
            }
            try {
                if (!target.deliver(report)) record(report)
                return
            } catch (e: CancellationException) {
                // \u524d\u53f0\u81ea\u5df1\u88ab\u6536\u6389\u65f6\u7167\u5e38\u9000\u51fa;\u5426\u5219\u662f\u5165\u53e3\u88ab\u7528\u6237\u6253\u65ad,\u8fd9\u6761\u6362\u4e2a\u53bb\u5904\u518d\u9001\u3002
                currentCoroutineContext().ensureActive()
                interrupted = target
            } catch (e: Exception) {
                record(report)
                return
            }
        }
    }

    private suspend fun record(report: DeskReport) {
        try {
            sink.record(conversationId, report)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // \u515c\u5e95\u5199\u5931\u8d25\u53ea\u4e22\u8fd9\u4e00\u6761,\u4e0d\u80fd\u8ba9\u6295\u9012\u534f\u7a0b\u505c\u4e0b\u3001\u540e\u9762\u7684\u6c47\u62a5\u5168\u4e22\u3002
        }
    }

    private fun lineOf(state: TaskState): String? = when (state) {
        is TaskState.Running -> deskLine(state.narration)
        is TaskState.Held -> if (state.reason.queued) null else deskLine(state.reason.why)
        is TaskState.WaitingInput -> deskLine(state.prompt)
        is TaskState.WaitingTakeover -> deskLine(state.message)
        is TaskState.Succeeded -> deskLine(state.answer)
        is TaskState.Failed -> deskLine(state.reason)
        else -> null
    }
}

/** \u4efb\u52a1\u6b64\u523b\u5728\u524d\u53f0\u773c\u91cc\u662f\u54ea\u4e00\u79cd(\u5728\u505a\u3001\u6392\u961f\u3001\u8981\u4f60\u5904\u7406\u3001\u505a\u5b8c\u3001\u6ca1\u505a\u6210\u3001\u53d6\u6d88);\u4efb\u52a1\u677f\u548c\u7535\u8bdd\u524d\u53f0\u5171\u7528\u8fd9\u4e00\u5957\u3002 */
fun deskPhaseOf(state: TaskState): DeskTaskPhase = when (state) {
    TaskState.Idle -> DeskTaskPhase.Queued
    is TaskState.Running -> DeskTaskPhase.Running
    is TaskState.Held -> when {
        state.reason.queued -> DeskTaskPhase.Queued
        state.reason.needsYou -> DeskTaskPhase.NeedsYou
        else -> DeskTaskPhase.Running
    }
    is TaskState.WaitingInput, is TaskState.WaitingConfirmation, is TaskState.WaitingTakeover -> DeskTaskPhase.NeedsYou
    is TaskState.Succeeded -> DeskTaskPhase.Done
    is TaskState.Failed -> DeskTaskPhase.Failed
    TaskState.Cancelled -> DeskTaskPhase.Cancelled
}
