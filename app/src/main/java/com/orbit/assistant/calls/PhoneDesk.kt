package com.orbit.assistant.calls

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.frontdesk.DeskBackground
import com.orbit.assistant.core.frontdesk.DeskPrompt
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.frontdesk.deskPhaseOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** \u95ee\u9898\u9001\u5230\u4e86\u54ea\u513f:\u5f39\u4e86\u901a\u77e5(\u4f1a\u8bdd\u91cc\u4e5f\u6709)\u3001\u53ea\u8fdb\u4e86\u4f1a\u8bdd(\u901a\u77e5\u53d1\u4e0d\u51fa\u53bb)\u3001\u54ea\u513f\u90fd\u6ca1\u9001\u5230\u3002 */
enum class OwnerReach { Notified, InConversation, Unreachable }

/** \u7535\u8bdd\u91cc\u8bf7\u793a\u4e3b\u4eba\u7684\u901a\u9053:\u5199\u8fdb\u8fd9\u901a\u7535\u8bdd\u6240\u5c5e\u7684\u4f1a\u8bdd,\u540c\u65f6\u53d1\u4e00\u6761\u80fd\u76f4\u63a5\u56de\u590d\u7684\u901a\u77e5\u3002 */
interface OwnerAsk {
    /** \u628a [question] \u9001\u7ed9\u4e3b\u4eba;\u4e3b\u4eba(\u5728\u4f1a\u8bdd\u91cc\u6216\u901a\u77e5\u91cc)\u56de\u590d\u65f6\u7528\u539f\u6587\u8c03 [onReply],\u5148\u5230\u7684\u7b97\u6570\u3002 */
    fun ask(question: String, onReply: (String) -> Unit): OwnerReach

    /** \u64a4\u6389\u8fd8\u6ca1\u56de\u7684\u95ee\u9898\u548c\u5b83\u7684\u901a\u77e5;\u4e4b\u540e\u8fdf\u5230\u7684\u56de\u590d\u4e0d\u518d\u56de\u8c03\u3002 */
    fun cancel()
}

/**
 * AI \u7535\u8bdd\u91cc\u7684\u524d\u53f0:\u7535\u8bdd\u90a3\u5934\u662f\u7b2c\u4e09\u65b9,\u6240\u4ee5\u5b83\u53ea\u6709\u4e00\u4e2a\u5de5\u5177 [DeskTools.ASK_OWNER](\u8bf7\u793a\u4e3b\u4eba),
 * \u6ca1\u6709\u6d3e\u6d3b\u3001\u8865\u5145\u3001\u53d6\u6d88,\u4e5f\u6ca1\u6709\u67e5\u8be2\u7c7b\u5de5\u5177;\u7528\u6237\u90a3\u5957\u524d\u53f0\u5de5\u5177\u540d\u5230\u8fd9\u91cc\u4e00\u5f8b unsupported,\u7edd\u4e0d\u8d70\u7528\u6237\u524d\u53f0\u7684\u6267\u884c\u5668\u3002
 *
 * \u4e3b\u4eba\u7684\u56de\u590d\u548c\u6240\u5c5e\u4efb\u52a1\u7684\u72b6\u6001\u90fd\u53ea\u4ea4\u7ed9\u6a21\u578b\u3001\u7531\u5b83\u8f6c\u8ff0,\u7edd\u4e0d\u539f\u6837\u5ff5\u7ed9\u5bf9\u65b9:
 * - \u56de\u590d\u7528 [cue](\u4e00\u6761\u63d0\u793a,\u6a21\u578b\u8bfb\u4e86\u63a5\u7740\u8bf4);\u6ca1\u8bf4\u51fa\u53bb(\u88ab\u6253\u65ad)\u91cd\u53d1\u4e00\u6b21;\u4e24\u6b21\u90fd\u6ca1\u8bf4\u51fa\u53bb\u5c31\u7559\u7740,\u6a21\u578b\u4e0b\u6b21\u8bf7\u793a\u65f6\u4f5c\u4e3a\u7ed3\u679c\u62ff\u5230\u3002
 * - \u534f\u8bae\u6536\u4e0d\u4e86\u63d0\u793a([canCue] \u4e3a false):\u56de\u590d\u4e00\u5f8b\u7559\u7740,\u8bf7\u793a\u7ed3\u679c\u548c\u63d0\u793a\u8bcd\u90fd\u660e\u8bf4\u56de\u590d\u4e0d\u4f1a\u81ea\u5df1\u5230\u3001\u8981\u518d\u8bf7\u793a\u4e00\u6b21\u53bb\u53d6;
 *   \u518d\u8bf7\u793a\u65f6\u8fd8\u6ca1\u56de\u5c31\u662f still_waiting(\u4e0d\u7b97\u5fd9)\u3002\u6302\u65ad\u65f6\u8fd8\u6ca1\u53d6\u8d70\u7684\u4ea4\u7ed9 [unrelayed] \u8bb0\u8fdb\u901a\u8bdd\u8bb0\u5f55\u3002
 * - \u72b6\u6001:\u6807\u51c6\u901a\u8bdd\u6bcf\u8f6e\u4f5c\u4e3a\u5c3e\u968f\u9644\u6ce8([Companion.background]);\u5b9e\u65f6\u901a\u8bdd\u5f00\u573a\u5199\u8fdb\u63d0\u793a\u8bcd,\u4e4b\u540e\u53d8\u4e86\u7528 [context] \u5f53\u80cc\u666f\u63a8,
 *   \u63a8\u4e0d\u4e86\u5c31\u53ea\u5728\u8bf7\u793a\u7ed3\u679c\u91cc\u5e26\u7740\u3002
 */
class PhoneDesk(
    private val ownerTask: () -> StateFlow<TaskState>?,
    private val ask: OwnerAsk,
    private val cue: (text: String, ended: (spoken: Boolean) -> Unit) -> Boolean = { _, _ -> false },
    private val context: (text: String) -> Boolean = { false },
    /** \u8fd9\u6761\u901a\u8bdd\u7684\u534f\u8bae\u80fd\u4e0d\u80fd\u6536\u63d0\u793a([cue]);\u4e0d\u80fd\u65f6\u56de\u590d\u4e0d\u4f1a\u81ea\u5df1\u5230,\u8ba9\u6a21\u578b\u518d\u8bf7\u793a\u4e00\u6b21\u53bb\u53d6\u3002\u89c1 [canCue]\u3002 */
    private val canCue: Boolean = true,
    private val unrelayed: (reply: String) -> Unit = {},
) {
    private val lock = Any()
    private var pending = false
    private var closed = false
    /** \u4e3b\u4eba\u56de\u4e86\u3001\u8fd8\u6ca1\u80fd\u4ea4\u7ed9\u6a21\u578b\u7684\u90a3\u53e5\u3002 */
    private var held: String? = null
    private val ended = CompletableDeferred<Unit>()

    suspend fun execute(name: String, args: JsonObject): JsonObject {
        if (name != DeskTools.ASK_OWNER) return status("unsupported")
        val question = (args["question"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?.take(MAX_QUESTION_CHARS)
        if (question.isNullOrEmpty()) return status("invalid_arguments")
        synchronized(lock) {
            if (closed) return unavailable()
            held?.let { reply ->
                held = null
                return result("owner_replied", "The owner has answered. Relay it to the caller in your own words; never read it out verbatim.") {
                    put("reply", reply)
                }
            }
            if (pending) {
                // \u6536\u4e0d\u4e86\u63d0\u793a\u65f6,\u518d\u8bf7\u793a\u5c31\u662f\u6765\u53d6\u56de\u590d\u7684:\u8fd8\u6ca1\u56de,\u4e0d\u7b97\u5fd9
                return if (canCue) result("busy", "Still waiting for the owner. Ask the caller to hold on a moment, or offer to get back to them.")
                else result("still_waiting", "No answer from the owner yet. Ask the caller to hold on a moment, or offer to get back to them; " +
                    "call ask_owner again a little later to collect the answer.")
            }
            pending = true
        }
        // \u53ea\u8ba4\u8fd9\u4e00\u6b21\u63d0\u95ee\u7684\u56de\u590d:\u56de\u8fc7\u4e00\u6b21\u5c31\u4e0d\u518d\u6536
        var answered = false
        val reach = ask.ask(question) { reply ->
            val relay = synchronized(lock) {
                if (closed || answered) return@synchronized false
                answered = true
                pending = false
                true
            }
            if (relay && reply.isNotBlank()) relay(reply.trim(), attemptsLeft = 2)
        }
        return when (reach) {
            OwnerReach.Unreachable -> {
                synchronized(lock) { pending = false }
                unavailable()
            }
            OwnerReach.Notified -> result("asked", "Tell the caller you are checking and will reply shortly. " + collectHint())
            OwnerReach.InConversation -> result("asked", "The owner may not see this right away. Tell the caller you have " +
                "passed the question on; if no answer comes during this call, say the owner will get back to them. " + collectHint())
        }
    }

    /** \u56de\u590d\u600e\u4e48\u5230:\u80fd\u6536\u63d0\u793a\u65f6\u4f1a\u4f5c\u4e3a\u63d0\u793a\u9001\u6765;\u6536\u4e0d\u4e86\u65f6\u8981\u6a21\u578b\u81ea\u5df1\u518d\u8bf7\u793a\u53bb\u53d6\u3002 */
    private fun collectHint() = if (canCue) "The owner's answer will reach you as a note; relay it in your own words."
    else "The owner's answer will NOT arrive by itself: call ask_owner again to collect it when the caller is waiting " +
        "or after a short while, then relay it in your own words."

    /** \u8fd9\u901a\u7535\u8bdd\u6240\u5c5e\u4efb\u52a1\u6b64\u523b\u7684\u72b6\u6001,\u4e00\u53e5\u8bdd;\u6ca1\u6709\u6240\u5c5e\u4efb\u52a1\u65f6\u4e3a null\u3002 */
    fun ownerTaskLine(): String? = renderOwnerTask(ownerTask()?.value)

    /**
     * \u5b9e\u65f6\u901a\u8bdd:\u5f00\u573a\u7684\u72b6\u6001\u5df2\u7ecf\u5199\u8fdb\u63d0\u793a\u8bcd,\u4e4b\u540e\u72b6\u6001\u53d8\u4e86(\u5728\u505a → \u505a\u5b8c\u8fd9\u4e00\u7ea7\u7684\u53d8\u5316,\u4e0d\u662f\u6bcf\u4e00\u6b65)\u5c31\u5f53\u80cc\u666f\u63a8\u4e00\u53e5,\u4e0d\u8ba9\u6a21\u578b\u4e3a\u6b64\u5f00\u53e3\u3002
     * \u4e00\u76f4\u7b49\u5230 [close] \u624d\u8fd4\u56de\u3002
     */
    suspend fun pushOwnerTaskChanges() {
        val flow = ownerTask() ?: return
        coroutineScope {
            val watcher = launch {
                flow.map { renderOwnerTask(it) }.distinctUntilChanged().drop(1).collect { line ->
                    if (line != null && !isClosed()) context(CUE_MARK + line)
                }
            }
            ended.await()
            watcher.cancel()
        }
    }

    /** \u901a\u8bdd\u7ed3\u675f:\u64a4\u6389\u5f85\u56de\u7684\u95ee\u9898\u548c\u901a\u77e5,\u8fdf\u5230\u7684\u56de\u590d\u4e0d\u518d\u8f6c\u8fdb\u6765;\u8fd8\u6ca1\u4ea4\u7ed9\u6a21\u578b\u7684\u56de\u590d\u8bb0\u8fdb\u901a\u8bdd\u8bb0\u5f55\u3002 */
    fun close() {
        val left = synchronized(lock) {
            if (closed) return
            closed = true
            pending = false
            held.also { held = null }
        }
        ask.cancel()
        ended.complete(Unit)
        left?.let(unrelayed)
    }

    private fun isClosed() = synchronized(lock) { closed }

    private fun relay(reply: String, attemptsLeft: Int) {
        if (attemptsLeft <= 0) return hold(reply)
        if (isClosed()) return unrelayed(reply)
        if (!canCue) return hold(reply)
        val accepted = cue(replyCue(reply)) { spoken -> if (!spoken) relay(reply, attemptsLeft - 1) }
        // \u534f\u8bae\u6ca1\u6709\u63d0\u793a\u8f93\u5165:\u91cd\u53d1\u4e5f\u6ca1\u7528,\u76f4\u63a5\u7559\u7ed9\u4e0b\u4e00\u6b21\u8bf7\u793a
        if (!accepted) hold(reply)
    }

    private fun hold(reply: String) {
        val stored = synchronized(lock) {
            if (closed) false else { held = reply; true }
        }
        if (!stored) unrelayed(reply)
    }

    private fun status(value: String) = buildJsonObject { put("status", value) }

    private fun result(status: String, next: String, extra: JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
        put("status", status)
        extra()
        put("next", next)
        ownerTaskLine()?.let { put("owner_task", it) }
    }

    private fun unavailable() = result("unavailable",
        "The owner can't be reached right now. Don't commit to anything; offer to get back to the caller later.")

    companion object {
        /** \u63d0\u793a\u7684\u5f00\u5934:\u544a\u8bc9\u6a21\u578b\u8fd9\u4e0d\u662f\u5bf9\u65b9\u8bf4\u7684\u8bdd,\u4e5f\u4e0d\u8981\u7167\u5ff5\u3002 */
        const val CUE_MARK = "[Orbit \u7ed9\u4f60\u7684\u63d0\u793a\uff0c\u4e0d\u662f\u5bf9\u65b9\u8bf4\u7684\u8bdd\uff0c\u4e0d\u8981\u7167\u5ff5] "
        const val OWNER_TASK_PREFIX = "\u8fd9\u901a\u7535\u8bdd\u6240\u5c5e\u7684\u4efb\u52a1\uff1a"
        const val MAX_QUESTION_CHARS = 300

        /** \u4e3b\u4eba\u56de\u590d\u4ea4\u7ed9\u6a21\u578b\u7684\u90a3\u6761\u63d0\u793a\u3002 */
        fun replyCue(reply: String): String = CUE_MARK + "\u4e3b\u4eba\u56de\u590d\u4e86\u4f60\u521a\u624d\u7684\u8bf7\u793a\uff1a\u300c" + reply + "\u300d\u3002\u7528\u4f60\u81ea\u5df1\u7684\u8bdd\u7b80\u77ed\u8f6c\u544a\u5bf9\u65b9\u3002"

        /** \u6807\u51c6\u901a\u8bdd\u7684\u5c3e\u968f\u9644\u6ce8:\u6bcf\u6b21\u8c03\u6a21\u578b\u524d\u53d6\u4e00\u6b21 [owner] \u7684\u5f53\u524d\u72b6\u6001,\u4e0d\u8fdb system \u63d0\u793a(\u4fdd\u4f4f\u7f13\u5b58\u524d\u7f00)\u3002 */
        fun background(owner: StateFlow<TaskState>): DeskBackground = DeskBackground { renderOwnerTask(owner.value) }

        fun renderOwnerTask(state: TaskState?): String? = state?.let {
            OWNER_TASK_PREFIX + when (deskPhaseOf(it)) {
                DeskTaskPhase.Running -> "\u8fdb\u884c\u4e2d"
                DeskTaskPhase.Queued -> "\u6392\u961f\u4e2d"
                DeskTaskPhase.NeedsYou -> "\u7b49\u4e3b\u4eba\u5904\u7406"
                DeskTaskPhase.Done -> "\u5df2\u5b8c\u6210"
                DeskTaskPhase.Failed -> "\u6ca1\u505a\u6210"
                DeskTaskPhase.Cancelled -> "\u5df2\u53d6\u6d88"
            }
        }

        /**
         * \u7535\u8bdd\u7684\u7cfb\u7edf\u63d0\u793a:\u73b0\u6709\u7535\u8bdd\u63d0\u793a([phonePrompt],\u542b\u901a\u8bdd\u89c4\u5219\u548c\u672c\u6b21\u4efb\u52a1)\u5728\u524d,\u524d\u53f0\u8bf4\u660e\u5728\u540e\u3002
         * [openingOwnerTask] \u53ea\u5728\u5b9e\u65f6\u901a\u8bdd\u7ed9(\u5f00\u573a\u65f6\u7684\u4efb\u52a1\u72b6\u6001);\u6807\u51c6\u901a\u8bdd\u7684\u72b6\u6001\u8d70\u5c3e\u968f\u9644\u6ce8,\u63d0\u793a\u4fdd\u6301\u5b57\u8282\u4e0d\u53d8\u3002
         */
        fun systemPrompt(phonePrompt: String, task: CallTaskBrief?, openingOwnerTask: String?, canCue: Boolean = true): String {
            val brief = buildString {
                append(task?.let { "\u76ee\u6807\uff1a" + it.goal } ?: "\u672c\u901a\u7535\u8bdd\u6ca1\u6709\u4ea4\u4ee3\u5177\u4f53\u76ee\u6807\u3002")
                task?.questions?.takeIf { it.isNotEmpty() }?.let { append("\n\u5fc5\u95ee\u4e8b\u9879\uff1a").append(it.joinToString("\uff1b")) }
                openingOwnerTask?.let { append('\n').append(it) }
                append('\n').append(if (canCue) RELAY_BY_CUE else RELAY_BY_ASKING)
            }
            return phonePrompt + "\n\n" + DeskPrompt.phone(brief, POLICY)
        }

        private const val POLICY = "\u4ee5\u4e0a\u6587\u7684\u901a\u8bdd\u89c4\u5219\u548c\u6388\u6743\u8fb9\u754c\u4e3a\u51c6\uff1b\u4e0e\u4e0a\u6587\u51b2\u7a81\u65f6\u4ece\u4e25\u3002"

        /**
         * \u8fd9\u6761\u901a\u8bdd\u80fd\u4e0d\u80fd\u628a\u63d0\u793a\u4ea4\u7ed9\u6a21\u578b\u3001\u8ba9\u5b83\u63a5\u7740\u8bf4:\u6807\u51c6\u901a\u8bdd(\u8bb0\u8fdb\u6a21\u578b\u5386\u53f2\u7684\u4e00\u8f6e)\u548c\u80fd\u52a0 system \u6587\u5b57\u9879\u7684\u5b9e\u65f6\u534f\u8bae(\u52a0\u4e00\u9879\u518d\u8bf7\u5b83\u56de\u8bdd)\u80fd;
         * \u53cc\u5de5\u5bf9\u8bdd\u534f\u8bae\u80fd\u4ea4\u7ed9\u6a21\u578b\u7684\u6587\u5b57\u53ea\u6709\u7167\u5ff5\u7684 speech_text_buffer,\u4e0d\u80fd\u3002\u548c\u5404\u4f1a\u8bdd\u7684 sendCue \u4fdd\u6301\u4e00\u81f4\u3002
         */
        fun canCue(standard: Boolean, protocol: CallVoiceProtocol): Boolean = standard || protocol == CallVoiceProtocol.OPENAI_REALTIME

        /** \u80fd\u6536\u63d0\u793a\u7684\u901a\u8bdd:\u56de\u590d\u4f1a\u81ea\u5df1\u9001\u5230\u3002 */
        const val RELAY_BY_CUE = "\u4e3b\u4eba\u7684\u56de\u590d\u4f1a\u4ee5\u300c[Orbit \u7ed9\u4f60\u7684\u63d0\u793a…]\u300d\u5f00\u5934\u7684\u63d0\u793a\u9001\u5230\u4f60\u8fd9\u91cc\uff1a\u7528\u4f60\u81ea\u5df1\u7684\u8bdd\u8f6c\u544a\u5bf9\u65b9\uff0c\u4e0d\u8981\u7167\u5ff5\u63d0\u793a\u3002"

        /** \u6536\u4e0d\u4e86\u63d0\u793a\u7684\u901a\u8bdd:\u56de\u590d\u4e0d\u4f1a\u81ea\u5df1\u5230,\u8981\u518d\u8bf7\u793a\u4e00\u6b21\u53bb\u53d6\u3002 */
        const val RELAY_BY_ASKING = "\u4e3b\u4eba\u7684\u56de\u590d\u4e0d\u4f1a\u81ea\u5df1\u9001\u5230\u4f60\u8fd9\u91cc\uff1a\u8bf7\u793a\u4e4b\u540e\uff0c\u5bf9\u65b9\u5728\u7b49\u6216\u8fc7\u4e00\u4f1a\u513f\uff0c\u518d\u8c03\u7528\u4e00\u6b21\u8bf7\u793a\u4e3b\u4eba\u53bb\u53d6\uff1b" +
            "\u7ed3\u679c\u662f owner_replied \u5c31\u7528\u4f60\u81ea\u5df1\u7684\u8bdd\u8f6c\u544a\u5bf9\u65b9\uff0c\u662f still_waiting \u5c31\u8bf7\u5bf9\u65b9\u7a0d\u7b49\u6216\u8bf4\u56de\u5934\u7b54\u590d\u3002"
    }
}
