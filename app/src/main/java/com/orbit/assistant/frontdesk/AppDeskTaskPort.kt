package com.orbit.assistant.frontdesk

import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.frontdesk.DeskTaskPort
import com.orbit.assistant.core.frontdesk.DispatchOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** \u524d\u53f0\u8865\u7ed9\u540e\u53f0\u7684\u8bf4\u660e\u6700\u957f\u8fd9\u4e48\u591a\u5b57,\u8d85\u51fa\u622a\u65ad(\u8bf4\u660e\u53ea\u662f\u8865\u5145,\u4e0d\u8be5\u6bd4\u7528\u6237\u539f\u8bdd\u8fd8\u957f\u51fa\u4e00\u5927\u622a)\u3002 */
const val DESK_NOTE_MAX_CHARS = 1_000

/** \u6d3e\u51fa\u53bb\u7684\u4efb\u52a1\u8fd9\u4e48\u4e45\u8fd8\u6ca1\u5728\u4efb\u52a1\u670d\u52a1\u91cc\u767b\u8bb0(\u670d\u52a1\u6ca1\u8d77\u6765\u3001\u88ab\u6321\u4e0b),\u5f53\u6210\u6ca1\u5f00\u59cb\u3002 */
const val DESK_START_TIMEOUT_MS = 60_000L

/** \u53d6\u524d [max] \u4e2a char,\u4e0d\u628a\u4e00\u4e2a\u5b57\u7b26(\u8868\u60c5\u7b49\u5360\u4e24\u4e2a char \u7684)\u5207\u6210\u4e24\u534a\u3002 */
internal fun String.takeWhole(max: Int): String {
    if (length <= max) return this
    val end = if (max > 0 && this[max - 1].isHighSurrogate() && this[max].isLowSurrogate()) max - 1 else max
    return substring(0, end)
}

/** \u7aef\u53e3\u773c\u91cc\u4e00\u4ef6\u5728\u8dd1\u6216\u6392\u961f\u7684\u540e\u53f0\u4efb\u52a1;\u4ea7\u54c1\u91cc\u5305\u7740 [com.orbit.assistant.task.TaskRun]\u3002 */
interface DeskRun {
    val conversationId: String
    /** \u8fd9\u6b21\u8fd0\u884c\u5728\u4efb\u52a1\u670d\u52a1\u91cc\u7684\u7f16\u53f7;\u540c\u4e00\u4e2a\u5b50\u4f1a\u8bdd\u91cc\u5148\u540e\u5f00\u7684\u51e0\u6b21\u8fd0\u884c\u5404\u4e0d\u76f8\u540c\u3002 */
    val key: String
    val state: StateFlow<TaskState>

    /** \u8865\u4e00\u53e5\u7528\u6237\u7684\u8bdd;\u4efb\u52a1\u6536\u4e0b\u4e86\u8fd4\u56de true\u3002 */
    fun steer(words: String): Boolean
    fun answer(words: String)
    fun cancel()
}

/**
 * \u524d\u53f0\u7684\u4efb\u52a1\u7aef\u53e3:\u6bcf\u4ef6\u6d3b\u5f00\u4e00\u4e2a\u65b0\u7684\u5b50\u4f1a\u8bdd(\u6302\u5728\u524d\u53f0\u4f1a\u8bdd\u4e0b),\u628a\u7528\u6237\u539f\u8bdd\u548c\u524d\u53f0\u8bf4\u660e\u5206\u5f00\u4ea4\u7ed9\u4efb\u52a1\u670d\u52a1;
 * \u4efb\u52a1\u7f16\u53f7\u5c31\u662f\u5b50\u4f1a\u8bdd\u7f16\u53f7\u3002\u65b0\u5b50\u4f1a\u8bdd\u91cc\u4e00\u5b9a\u6ca1\u6709\u4efb\u52a1,\u670d\u52a1\u6536\u5230\u540e\u6309\u65b0\u4efb\u52a1\u5f00\u59cb\u6216\u6392\u961f,\u8bf4\u660e\u4e0d\u4f1a\u88ab\u5f53\u6210\u63d2\u8bdd\u4e22\u6389\u3002
 *
 * \u4efb\u52a1\u670d\u52a1\u5f02\u6b65\u767b\u8bb0\u4efb\u52a1,\u6240\u4ee5\u6bcf\u4ef6\u6d3b\u7684\u72b6\u6001\u7531\u8fd9\u91cc\u53e6\u6301\u4e00\u4efd:\u5148\u662f Idle,\u4efb\u52a1\u767b\u8bb0\u540e\u8ddf\u7740\u5b83\u7684\u72b6\u6001\u8d70,\u6536\u5c3e\u5373\u505c;
 * [startTimeoutMs] \u5185\u4e00\u76f4\u6ca1\u767b\u8bb0\u5c31\u8bb0\u6210\u6ca1\u5f00\u59cb\u3002\u91cd\u5f00\u4f1a\u8bdd\u65f6\u63a5\u56de\u7684\u5b50\u4f1a\u8bdd,\u4efb\u52a1\u8fd8\u5728\u7684\u8ddf\u7740\u5b83\u8d70;\u4efb\u52a1\u5df2\u4e0d\u5728\u7684\u6309\u5b50\u4f1a\u8bdd\u6700\u540e\u4e00\u8f6e
 * \u8bb0\u4e0b\u7684\u7ed3\u5c40\u7ed9\u7ec8\u6001,\u8fde\u7ed3\u5c40\u90fd\u6ca1\u8bb0\u4e0b(\u8fdb\u7a0b\u4e2d\u9014\u6ca1\u4e86)\u7684\u76f4\u63a5\u8bb0\u6210\u4e2d\u65ad([interrupted]),\u4e0d\u7b49\u767b\u8bb0\u3001\u4e5f\u4e0d\u5360\u5e76\u884c\u4f4d\u7f6e\u3002
 *
 * [runs]/[current] \u662f\u4efb\u52a1\u670d\u52a1\u91cc\u6b64\u523b\u5728\u8dd1\u548c\u6392\u961f\u7684\u4efb\u52a1(\u6392\u961f\u7684\u6309\u5148\u540e),[start] \u4ea4\u7ed9\u4efb\u52a1\u670d\u52a1,[parallelLimit] \u662f\u6b64\u523b\u80fd\u540c\u65f6\u8dd1\u51e0\u4e2a\u3002
 */
class AppDeskTaskPort(
    private val conversations: ConversationStore,
    private val runs: Flow<List<DeskRun>>,
    private val current: () -> List<DeskRun>,
    private val start: (words: String, conversationId: String, brief: String?) -> Unit,
    private val parallelLimit: () -> Int,
    private val scope: CoroutineScope,
    private val notStarted: () -> String,
    private val interrupted: () -> String,
    private val startTimeoutMs: Long = DESK_START_TIMEOUT_MS,
) : DeskTaskPort {
    /** [adopted]:\u4e0d\u662f\u8fd9\u91cc\u6d3e\u7684,\u662f\u91cd\u5f00\u4f1a\u8bdd\u65f6\u63a5\u56de\u7684;\u5b83\u5728\u4e0d\u5728\u670d\u52a1\u91cc\u53ea\u770b\u670d\u52a1\u90a3\u4efd,\u4e0d\u5f53\u6210\u521a\u6d3e\u51fa\u7684\u5360\u4f4d\u3002 */
    private class Followed(val state: MutableStateFlow<TaskState>, val queuedAt: Int?, val adopted: Boolean = false) {
        /** \u4efb\u52a1\u670d\u52a1\u91cc\u5df2\u7ecf\u770b\u5230\u8fc7\u5b83\u3002 */
        @Volatile var seen = false
        /** \u8ddf\u7740\u7684\u662f\u54ea\u6b21\u8fd0\u884c(\u4efb\u52a1\u670d\u52a1\u91cc\u767b\u8bb0\u540e\u624d\u6709);\u5b50\u4f1a\u8bdd\u91cc\u4e4b\u540e\u518d\u5f00\u7684\u8fd0\u884c\u4e0d\u662f\u5b83\u3002 */
        @Volatile var runKey: String? = null
    }

    private val followed = HashMap<String, Followed>()

    override fun dispatch(words: String, note: String, parentConversation: String): DispatchOutcome =
        startIn(openChild(parentConversation), words, note)

    /** \u6587\u4ef6\u653e\u8fdb\u5b50\u4f1a\u8bdd\u7684\u5de5\u4f5c\u533a\u671f\u95f4\u4e0d\u5360\u8fd9\u628a\u9501(\u590d\u5236\u53ef\u80fd\u8981\u4e00\u4f1a\u513f),\u653e\u597d\u4e86\u624d\u6309\u6b64\u523b\u7684\u5e76\u884c\u60c5\u51b5\u5f00\u59cb\u6216\u6392\u961f\u3002 */
    override suspend fun dispatchWithFiles(parentConversation: String, prepare: suspend (child: String) -> String?): DispatchOutcome {
        val child = openChild(parentConversation)
        val words = try {
            prepare(child)
        } catch (e: CancellationException) {
            runCatching { conversations.delete(child) }
            throw e
        } catch (e: Exception) {
            runCatching { conversations.delete(child) }
            return DispatchOutcome.Failed(e.message ?: e::class.simpleName ?: "prepare_failed")
        }
        if (words.isNullOrBlank()) {
            runCatching { conversations.delete(child) }
            return DispatchOutcome.Failed("files_not_ready")
        }
        return startIn(child, words, "")
    }

    /** \u5f00\u4e00\u4e2a\u65b0\u7684\u5b50\u4f1a\u8bdd,\u6302\u5728\u524d\u53f0\u4f1a\u8bdd [parentConversation] \u4e0b\u3002 */
    private fun openChild(parentConversation: String): String =
        conversations.newConversation().also { conversations.setDeskParent(it, parentConversation) }

    /** \u5728\u5b50\u4f1a\u8bdd [child] \u91cc\u5f00\u59cb(\u6216\u6392\u4e0a\u961f)\u8fd9\u4ef6\u6d3b;\u6ca1\u4ea4\u7ed9\u4efb\u52a1\u670d\u52a1\u65f6\u5220\u6389\u5b50\u4f1a\u8bdd\u3002 */
    @Synchronized
    private fun startIn(child: String, words: String, note: String): DispatchOutcome {
        val outcome = predict(child)
        val entry = Followed(MutableStateFlow(TaskState.Idle), (outcome as? DispatchOutcome.Queued)?.position)
        followed[child] = entry
        try {
            start(words, child, note.trim().takeWhole(DESK_NOTE_MAX_CHARS).ifBlank { null })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            followed.remove(child)
            runCatching { conversations.delete(child) }
            return DispatchOutcome.Failed(e.message ?: e::class.simpleName ?: "start_failed")
        }
        mirror(child, entry)
        return outcome
    }

    /** \u6309\u4efb\u52a1\u670d\u52a1\u7684\u89c4\u5219\u9884\u5224:\u5728\u8dd1\u7684(\u542b\u8fd9\u91cc\u521a\u6d3e\u51fa\u3001\u8fd8\u6ca1\u767b\u8bb0\u7684)\u4e0d\u5230\u4e0a\u9650\u5c31\u5f00\u59cb,\u5426\u5219\u6392\u5728\u5df2\u6392\u961f\u7684\u540e\u9762\u3002 */
    private fun predict(child: String): DispatchOutcome {
        val live = current()
        val unseen = followed.values.filter { !it.adopted && !it.seen && it.state.value !is TaskState.Terminal }
        val running = live.count { !it.queued() && it.state.value !is TaskState.Terminal } + unseen.count { it.queuedAt == null }
        val queued = live.count { it.queued() } + unseen.count { it.queuedAt != null }
        return if (running < parallelLimit().coerceAtLeast(1)) DispatchOutcome.Started(child)
        else DispatchOutcome.Queued(child, queued + 1)
    }

    @Synchronized
    override fun state(taskId: String): StateFlow<TaskState>? {
        followed[taskId]?.let { return it.state.asStateFlow() }
        // \u4e0d\u662f\u8fd9\u91cc\u6d3e\u7684:\u53ea\u8ba4\u6302\u5728\u67d0\u4e2a\u524d\u53f0\u4f1a\u8bdd\u4e0b\u7684\u5b50\u4f1a\u8bdd(\u91cd\u5f00\u4f1a\u8bdd\u65f6\u63a5\u56de)\u3002
        if (conversations.deskParent(taskId) == null) return null
        val live = current().firstOrNull { it.conversationId == taskId }
        val initial = live?.state?.value ?: ended(taskId) ?: TaskState.Failed(interrupted(), FailKind.Interrupted)
        val entry = Followed(MutableStateFlow(initial), null, adopted = true)
        entry.runKey = live?.key
        followed[taskId] = entry
        if (initial !is TaskState.Terminal) mirror(taskId, entry, live)
        return entry.state.asStateFlow()
    }

    @Synchronized
    override fun followedTaskOf(runKey: String): String? = followed.entries.firstOrNull { it.value.runKey == runKey }?.key

    override fun queuePosition(taskId: String): Int? {
        val live = current()
        val run = live.firstOrNull { it.conversationId == taskId }
        if (run != null) {
            if (!run.queued()) return null
            return live.filter { it.queued() }.indexOfFirst { it.conversationId == taskId } + 1
        }
        val entry = synchronized(this) { followed[taskId] } ?: return null
        return entry.queuedAt?.takeIf { !entry.seen && entry.state.value !is TaskState.Terminal }
    }

    override fun steer(taskId: String, words: String): Boolean {
        val run = live(taskId) ?: return false
        if (run.state.value !is TaskState.Running) return false
        return run.steer(words)
    }

    override fun answer(taskId: String, words: String): Boolean {
        val run = live(taskId) ?: return false
        if (run.state.value !is TaskState.WaitingInput) return false
        run.answer(words)
        return true
    }

    override fun cancel(taskId: String): Boolean {
        val run = live(taskId) ?: return false
        if (run.state.value is TaskState.Terminal) return false
        run.cancel()
        return true
    }

    @Synchronized
    private fun live(taskId: String): DeskRun? {
        val entry = followed[taskId] ?: return null
        if (entry.state.value is TaskState.Terminal) return null
        val runKey = entry.runKey ?: return null
        return current().firstOrNull { it.conversationId == taskId && it.key == runKey }
    }

    /** \u7b49\u4efb\u52a1\u5728\u670d\u52a1\u91cc\u767b\u8bb0,\u7136\u540e\u8ddf\u7740\u5b83\u7684\u72b6\u6001\u8d70,\u6536\u5c3e\u5373\u505c;\u4e00\u76f4\u6ca1\u767b\u8bb0\u65f6\u6309\u5b50\u4f1a\u8bdd\u8bb0\u4e0b\u7684\u7ed3\u5c40,\u6ca1\u6709\u5c31\u8bb0\u6210\u6ca1\u5f00\u59cb\u3002 */
    private fun mirror(child: String, entry: Followed, adoptedRun: DeskRun? = null) {
        scope.launch {
            val run = adoptedRun ?: withTimeoutOrNull(startTimeoutMs) {
                runs.mapNotNull { list -> list.firstOrNull { it.conversationId == child } }.first()
            }
            if (run == null) {
                entry.state.value = ended(child) ?: TaskState.Failed(notStarted(), FailKind.Environment)
                return@launch
            }
            entry.runKey = run.key
            entry.seen = true
            run.state.transformWhile { emit(it); it !is TaskState.Terminal }.collect { entry.state.value = it }
        }
    }

    /** \u5b50\u4f1a\u8bdd\u6700\u540e\u4e00\u8f6e\u8bb0\u4e0b\u7684\u7ed3\u5c40;\u8fd8\u6ca1\u6709\u8bb0\u4e0b\u4efb\u4f55\u4e00\u8f6e\u65f6\u4e3a null\u3002\u8f6e\u6b21\u91cc\u4e0d\u5b58\u5931\u8d25\u6765\u6e90,\u5931\u8d25\u4e00\u5f8b\u8bb0\u6210\u8fd0\u884c\u73af\u5883\u3002 */
    private fun ended(child: String): TaskState.Terminal? {
        val last: Turn = conversations.turns(child).lastOrNull { it.userText.isNotBlank() } ?: return null
        return when (last.status) {
            "succeeded" -> TaskState.Succeeded(last.outcome)
            "unverified" -> TaskState.Succeeded(last.outcome, verified = false, note = last.note)
            "cancelled" -> TaskState.Cancelled
            else -> TaskState.Failed(last.outcome, FailKind.Environment)
        }
    }

    private fun DeskRun.queued(): Boolean = (state.value as? TaskState.Held)?.reason?.queued == true
}
