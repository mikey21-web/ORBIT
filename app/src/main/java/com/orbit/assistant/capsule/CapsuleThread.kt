package com.orbit.assistant.capsule

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.agent.Conversation
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.tool.PACKAGE_NAME_RE
import com.orbit.assistant.settings.ui.StatusCopy
import com.orbit.assistant.chat.ui.answerParts
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.chat.ui.steerLabel
import com.orbit.assistant.chat.ui.steersAroundDraft

/**
 * \u5bf9\u8bdd\u5361\u7247\u91cc\u7684\u4e00\u6761\u3002[key] \u5728\u540c\u4e00\u4e2a\u5bf9\u8bdd\u91cc\u4e0d\u53d8(\u6709\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7\u65f6\u6309\u5b83,\u6ca1\u6709\u65f6\u6309\u8fd9\u4e00\u8f6e\u5728\u5bf9\u8bdd\u91cc\u7684\u4f4d\u7f6e):
 * \u5f80\u4e0a\u52a0\u8f7d\u66f4\u65e9\u7684\u51e0\u8f6e\u3001\u6b63\u5728\u8fdb\u884c\u7684\u90a3\u4e00\u8f6e\u8bb0\u8fdb\u5bf9\u8bdd\u540e,\u5217\u8868\u90fd\u636e\u6b64\u505c\u5728\u539f\u5904\u3002
 */
sealed interface ThreadItem {
    val key: String

    /** \u4f60\u8bf4\u7684\u8bdd(\u539f\u8bdd\u548c\u4efb\u52a1\u8fdb\u884c\u4e2d\u63d2\u7684\u8bdd):\u53f3\u8fb9\u7684\u5c0f\u6c14\u6ce1;[note] \u662f\u63d2\u7684\u8bdd\u4e0b\u9762\u90a3\u884c\u53bb\u5411(\u300c\u5df2\u6536\u5230\uff0c\u4e0b\u4e00\u6b65\u8c03\u6574\u5f53\u524d\u4efb\u52a1\u300d),\u6ca1\u6709\u4e3a null\u3002 */
    data class User(override val key: String, val text: String, val note: String? = null) : ThreadItem

    /** \u4e00\u884c\u5c0f\u5b57:\u64cd\u4f5c\u8fc7 App \u6216\u7f51\u9875\u7684\u90a3\u4e00\u8f6e\u6536\u6210\u7684\u4e00\u884c(\u300c✓ \u5fae\u4fe1 · \u529e\u597d\u4e86\u300d),\u6216\u7eaf\u804a\u5929\u6ca1\u529e\u6210\u3001\u505c\u4e86\u3001\u8fd8\u5728\u60f3\u65f6\u90a3\u4e00\u884c\u3002 */
    data class Note(override val key: String, val text: String, val kind: CapsuleKind) : ThreadItem

    /**
     * Orbit \u7684\u56de\u7b54\u5168\u6587(\u539f\u6837\u7684 Markdown,\u5361\u7247\u91cc\u6392\u7248);[streaming] \u65f6\u8fd8\u5728\u5f80\u4e0b\u5199\u3002
     * [cut] \u65f6\u662f\u88ab\u63d2\u8bdd\u6253\u65ad\u7684\u90a3\u6bb5(\u548c\u5bf9\u8bdd\u9875\u4e00\u6837\u6de1\u8272,\u4e0b\u9762\u4e00\u884c\u300c\u88ab\u4f60\u7684\u65b0\u6d88\u606f\u6253\u65ad\u300d)\u3002
     */
    data class Answer(override val key: String, val text: String, val streaming: Boolean = false, val cut: Boolean = false) : ThreadItem
}

/** \u5bf9\u8bdd\u5361\u7247\u7684\u6765\u56de,\u65e7\u7684\u5728\u4e0a\u3001\u65b0\u7684\u5728\u4e0b;[hasEarlier] \u65f6\u5f80\u4e0a\u8fd8\u6709\u66f4\u65e9\u7684\u51e0\u8f6e\u6ca1\u52a0\u8f7d;[title] \u662f\u5bf9\u8bdd\u7684\u6807\u9898(\u7b2c\u4e00\u53e5\u8bdd)\u3002 */
data class ChatThread(val items: List<ThreadItem>, val hasEarlier: Boolean = false, val title: String? = null) {
    /** \u6253\u5f00\u65f6\u505c\u5728\u54ea\u4e00\u6761:\u6700\u65b0\u7684\u90a3\u53e5\u4f60\u8bf4\u7684\u8bdd\u653e\u5728\u53ef\u89c1\u533a\u57df\u9876\u4e0a,\u4ece\u8fd9\u4e00\u95ee\u4e00\u7b54\u8bfb\u8d77;\u6ca1\u6709\u4f60\u8bf4\u7684\u8bdd\u65f6\u4ece\u5934\u3002 */
    val anchor: Int get() = items.indexOfLast { it is ThreadItem.User }.coerceAtLeast(0)
}

/** \u5df2\u7ecf\u8bb0\u8fdb\u5bf9\u8bdd\u7684\u4e00\u8f6e,\u8fde\u540c\u5b83\u64cd\u4f5c\u8fc7\u7684 App \u548c\u7f51\u7ad9([places],\u4ece\u8fd0\u884c\u8bb0\u5f55\u91cc\u8bfb;\u7eaf\u804a\u5929\u3001\u8bb0\u5f55\u5df2\u6e05\u6389\u65f6\u4e3a\u7a7a)\u3002 */
data class PastTurn(val turn: Turn, val places: List<String> = emptyList())

/**
 * \u5bf9\u8bdd\u5361\u7247\u7684\u6765\u56de\u600e\u4e48\u6392(\u7eaf\u903b\u8f91):\u5df2\u7ecf\u8bb0\u8fdb\u5bf9\u8bdd\u7684\u51e0\u8f6e(\u548c\u5bf9\u8bdd\u9875\u540c\u4e00\u4efd [com.orbit.assistant.chat.ConversationStore])\u5728\u524d,
 * \u8fd8\u6ca1\u8bb0\u8fdb\u53bb\u7684\u3001\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u6b64\u523b\u7684\u4efb\u52a1\u63a5\u5728\u540e\u9762\u3002\u64cd\u4f5c\u8fc7 App \u7684\u90a3\u4e00\u8f6e\u53ea\u7559\u4e00\u884c\u548c\u56de\u7b54,\u4e0d\u653e\u6b65\u9aa4\u3001\u753b\u9762\u548c\u6765\u6e90\u3002
 * \u5148\u53ea\u6392\u6700\u8fd1 [PAGE] \u8f6e,\u6eda\u5230\u9876\u518d\u5f80\u524d\u591a\u6392 [PAGE] \u8f6e\u3002
 */
object CapsuleThreads {
    const val PAGE = 10

    /**
     * [past] \u662f\u8fd9\u4e2a\u5bf9\u8bdd\u8bb0\u4e0b\u7684\u5168\u90e8\u8f6e\u6b21,\u6392\u6700\u540e [shown] \u8f6e;[live] \u662f\u8fd8\u6ca1\u8bb0\u8fdb\u53bb\u7684\u4efb\u52a1(\u89c1 [liveTail]),
     * [livePlaces] \u7ed9\u51fa\u5b83\u4eec\u64cd\u4f5c\u8fc7\u7684 App \u548c\u7f51\u7ad9;[summarizing] \u662f\u505c\u6b62\u540e\u4ea4\u4ee3\u8fd8\u5728\u5199\u7684\u90a3\u51e0\u6b21\u8fd0\u884c(\u8fd0\u884c\u7f16\u53f7)\u3002
     */
    fun build(
        past: List<PastTurn>, shown: Int, live: List<CardRun>, summarizing: Set<String> = emptySet(),
        livePlaces: (CardRun) -> List<String> = { emptyList() },
    ): ChatThread {
        val from = (past.size - shown).coerceAtLeast(0)
        val items = (from until past.size).flatMap { i -> pastItems(i, past[i], summarizing) } +
            live.flatMap { liveItems(it, livePlaces(it), summarizing) }
        val title = past.firstOrNull()?.turn?.userText ?: live.firstOrNull()?.run?.goal
        return ChatThread(items, hasEarlier = from > 0, title = title?.takeIf(String::isNotBlank))
    }

    /**
     * \u5361\u7247\u91cc\u8fd9\u4e2a\u5bf9\u8bdd([conversationId])\u8fd8\u6ca1\u8bb0\u8fdb\u5bf9\u8bdd\u7684\u4efb\u52a1:\u8bb0\u8fdb\u53bb\u7684\u4e00\u8f6e\u5e26\u7740\u540c\u4e00\u4e2a\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7([recorded] \u91cc\u6709),\u5c31\u7528\u8bb0\u4e0b\u7684\u90a3\u4efd;
     * \u6ca1\u5f00\u8d77\u8bb0\u5f55\u5c31\u7ed3\u675f\u7684(\u6392\u961f\u4e2d\u88ab\u53d6\u6d88)\u53ea\u770b\u8bb0\u4e0b\u7684\u90a3\u4efd\u3002\u7ed3\u675f\u4e86\u7684\u5728\u524d(\u5148\u7ed3\u675f\u7684\u5728\u4e0a),\u8fdb\u884c\u4e2d\u7684\u5728\u540e\u3002
     */
    fun liveTail(runs: List<CardRun>, conversationId: String, recorded: Set<String>): List<CardRun> {
        val mine = runs.filter { r ->
            r.run.conversationId == conversationId && (r.run.runId?.let { it !in recorded } ?: r.kind.active)
        }
        val (active, ended) = mine.partition { it.kind.active }
        return ended.reversed() + active
    }

    /** \u8bb0\u4e0b\u7684\u4e00\u8f6e:\u4f60\u8bf4\u7684\u8bdd(\u548c\u63d2\u7684\u8bdd)\u3001\u64cd\u4f5c\u8fc7 App \u65f6\u90a3\u4e00\u884c\u3001\u56de\u7b54\u6216\u6ca1\u529e\u6210\u7684\u539f\u56e0;\u505c\u4e86\u7684\u662f\u505c\u6b62\u540e\u8865\u4e0a\u7684\u4ea4\u4ee3\u3002 */
    fun pastItems(index: Int, t: PastTurn, summarizing: Set<String> = emptySet()): List<ThreadItem> {
        val turn = t.turn
        val base = turn.runId?.let { "r$it" } ?: "p$index"
        // \u524d\u53f0\u56de\u7684\u8bdd\u3001\u524d\u53f0\u7684\u6c47\u62a5\u90fd\u662f\u6b63\u5e38\u7684\u56de\u8bdd(\u6c47\u62a5\u90a3\u4e00\u8f6e\u6ca1\u6709\u7528\u6237\u7684\u8bdd,\u4e0b\u9762\u4e0d\u753b\u7528\u6237\u6c14\u6ce1)
        val kind = when {
            Conversation.replied(turn) -> CapsuleKind.Done
            turn.status == "cancelled" -> CapsuleKind.Cancelled
            else -> CapsuleKind.Failed
        }
        val answer = when (kind) {
            CapsuleKind.Done -> answerParts(turn.outcome).first
            CapsuleKind.Failed -> DeskTurn.failure(turn) ?: turn.outcome
            else -> Conversation.stopSummary(turn).orEmpty()
        }
        // \u539f\u8bdd,\u518d\u662f\u63d2\u7684\u8bdd;\u63d2\u8bdd\u4e4b\u524d\u5df2\u7ecf\u8bf4\u5b8c\u7684\u3001\u88ab\u5b83\u6253\u65ad\u7684\u90a3\u6bb5\u56de\u590d\u6392\u5728\u5b83\u524d\u9762(\u548c\u5bf9\u8bdd\u9875\u4e00\u6837)
        val users = listOfNotNull(turn.userText.takeIf(String::isNotBlank)?.let { ThreadItem.User("$base-u0", it) }) +
            turn.steers.withIndex().filter { it.value.isNotBlank() }.flatMap { (i, text) ->
                listOfNotNull(
                    turn.finishedReplies.getOrNull(i)?.takeIf(String::isNotBlank)?.let { ThreadItem.Answer("$base-f${i + 1}", it) },
                    turn.interruptedReplies.getOrNull(i)?.takeIf(String::isNotBlank)?.let { ThreadItem.Answer("$base-c${i + 1}", it, cut = true) },
                    ThreadItem.User("$base-u${i + 1}", text),
                )
            }
        return users + ended(base, kind, t.places, answer, pending = kind == CapsuleKind.Cancelled && turn.runId in summarizing)
    }

    /** \u8fd8\u6ca1\u8bb0\u8fdb\u5bf9\u8bdd\u7684\u4e00\u4ef6:\u5728\u8fdb\u884c\u65f6\u56de\u7b54\u8ddf\u7740\u5199\u51fa\u6765,\u7b49\u4f60\u56de\u7b54\u3001\u540c\u610f\u65f6\u662f\u90a3\u4e00\u95ee,\u7ed3\u675f\u4e86\u548c\u8bb0\u4e0b\u7684\u4e00\u6837\u3002 */
    fun liveItems(r: CardRun, places: List<String>, summarizing: Set<String> = emptySet()): List<ThreadItem> {
        val run = r.run
        val base = run.runId?.let { "r$it" } ?: "l${run.key}"
        // \u4efb\u52a1\u6b63\u7b49\u7740\u7528\u6237\u5904\u7406\u65f6,\u5f15\u5bfc\u8981\u5230\u7ee7\u7eed\u540e\u624d\u751f\u6548,\u63d2\u8bdd\u4e0b\u9762\u90a3\u884c\u5c0f\u5b57\u8bf4\u6e05\u695a
        val paused = r.kind == CapsuleKind.NeedTakeover || r.kind == CapsuleKind.NeedConfirm ||
            r.kind == CapsuleKind.NeedAnswer || r.kind == CapsuleKind.NeedStep || r.kind == CapsuleKind.Held
        // \u539f\u8bdd,\u518d\u662f\u8fdb\u884c\u4e2d\u63d2\u7684\u8bdd(\u5e26\u7740\u53bb\u5411,\u548c\u5bf9\u8bdd\u9875\u540c\u4e00\u5957\u8bf4\u6cd5);\u63d2\u8bdd\u4e4b\u524d\u5df2\u7ecf\u8bf4\u5b8c\u7684\u3001\u88ab\u5b83\u6253\u65ad\u7684\u90a3\u6bb5\u56de\u590d\u6392\u5728\u5b83\u524d\u9762\u3002
        // \u8fd8\u6ca1\u4ea4\u7ed9\u6a21\u578b\u7684\u63d2\u8bdd\u6392\u5728\u6b63\u5728\u5199\u7684\u56de\u7b54\u540e\u9762(\u548c\u5bf9\u8bdd\u9875\u4e00\u6837,\u89c1 steersAroundDraft)
        fun steer(n: SteerNote) = listOfNotNull(
            n.finished?.takeIf(String::isNotBlank)?.let { ThreadItem.Answer("$base-f${n.id}", it) },
            n.interrupted?.takeIf(String::isNotBlank)?.let { ThreadItem.Answer("$base-c${n.id}", it, cut = true) },
            ThreadItem.User("$base-s${n.id}", n.text, steerLabel(n.state, paused)),
        )
        val (joined, waiting) = steersAroundDraft(run.steers)
        val user = listOfNotNull(run.goal.takeIf(String::isNotBlank)?.let { ThreadItem.User("$base-u0", it) }) + joined.flatMap(::steer)
        val rest = when (val s = run.state) {
            is TaskState.Succeeded -> ended(base, CapsuleKind.Done, places, s.answer)
            is TaskState.Failed -> ended(base, CapsuleKind.Failed, places, s.reason)
            TaskState.Cancelled -> ended(base, CapsuleKind.Cancelled, places, "", pending = run.runId in summarizing)
            else -> {
                val note = if (places.isNotEmpty()) ThreadItem.Note("$base-n", appLine(places, r.kind), r.kind) else null
                val answer = when (val c = CapsuleCards.content(r)) {
                    is CardContent.Question -> ThreadItem.Answer("$base-a", c.prompt)
                    is CardContent.Confirm -> ThreadItem.Answer("$base-a", c.title + "\n" + c.body)
                    is CardContent.Takeover -> ThreadItem.Answer("$base-a", listOf(c.need, c.body).filter(String::isNotBlank).joinToString("\n"))
                    is CardContent.Held -> ThreadItem.Note("$base-a", c.why, r.kind)
                    else -> run.exchange?.draft?.takeIf(String::isNotBlank)
                        ?.let { ThreadItem.Answer("$base-a", it, streaming = true) }
                        // \u8fd8\u6ca1\u5199\u51fa\u5b57:\u8bf4\u6b64\u523b\u5728\u505a\u4ec0\u4e48(\u5728 App \u91cc\u65f6\u90a3\u4e00\u884c\u5df2\u7ecf\u8bf4\u4e86)
                        ?: ThreadItem.Note("$base-a", r.line, r.kind).takeIf { note == null && r.line.isNotBlank() }
                }
                listOfNotNull(note, answer)
            }
        }
        return user + rest + waiting.flatMap(::steer)
    }

    /**
     * \u7ed3\u675f\u7684\u4e00\u8f6e:\u64cd\u4f5c\u8fc7 App \u65f6\u90a3\u4e00\u884c(\u7eaf\u804a\u5929\u53ea\u5728\u6ca1\u529e\u6210\u3001\u505c\u4e86\u65f6\u6709\u4e00\u884c),\u518d\u662f\u56de\u7b54\u5168\u6587\u3002
     * [pending] \u65f6\u505c\u6b62\u540e\u7684\u4ea4\u4ee3\u8fd8\u5728\u5199:\u90a3\u4e00\u884c\u4e0b\u9762\u4e00\u884c\u300c\u6b63\u5728\u6574\u7406\u5df2\u505a\u7684\u4e8b…\u300d\u3002
     */
    private fun ended(base: String, kind: CapsuleKind, places: List<String>, answer: String, pending: Boolean = false): List<ThreadItem> {
        val line = when {
            places.isNotEmpty() -> appLine(places, kind)
            kind == CapsuleKind.Failed -> CapsuleCards.status(kind)
            kind == CapsuleKind.Cancelled -> CapsuleCards.status(kind)
            else -> null
        }
        val text = answer.trim()
        return listOfNotNull(
            line?.let { ThreadItem.Note("$base-n", it, kind) },
            if (pending && text.isEmpty()) ThreadItem.Note("$base-s", StatusCopy.STOP_SUMMARIZING, kind) else null,
            text.takeIf(String::isNotEmpty)?.let { ThreadItem.Answer("$base-a", it) },
        )
    }

    /** \u64cd\u4f5c\u8fc7 App \u7684\u90a3\u4e00\u8f6e\u6536\u6210\u7684\u4e00\u884c:\u300c✓ \u5fae\u4fe1\u3001\u6dd8\u5b9d · \u529e\u597d\u4e86\u300d\u300c12306 · \u6ca1\u529e\u6210\u300d;\u6700\u591a\u5217\u4e24\u5904\u3002 */
    fun appLine(places: List<String>, kind: CapsuleKind): String {
        val where = places.take(2).joinToString(tr(R.string.list_sep)) + if (places.size > 2) tr(R.string.and_more) else ""
        val mark = if (kind == CapsuleKind.Done) "✓ " else ""
        return "$mark$where · ${CapsuleCards.status(kind)}"
    }

    /** \u8fd9\u4e00\u8f6e\u5b9e\u9645\u64cd\u4f5c\u8fc7\u7684 App \u548c\u7f51\u7ad9(\u6d3b\u52a8\u7684\u5bf9\u8c61\u662f\u5305\u540d\u6216\u300c\u7f51\u7ad9 \u57df\u540d\u300d\u7684),\u6309\u5148\u540e\u53bb\u91cd;\u5305\u540d\u6362\u6210 App \u540d\u3002 */
    fun places(acts: List<RunEvent.Activity>, appLabel: (String) -> String): List<String> =
        acts.mapNotNull { a ->
            val t = a.target?.trim().orEmpty()
            when {
                t.startsWith(SITE_PREFIX) -> t.removePrefix(SITE_PREFIX).trim().ifEmpty { null }
                PACKAGE_NAME_RE.matches(t) -> appLabel(t)
                else -> null
            }
        }.distinct()

    /** \u8fd0\u884c\u8bb0\u5f55\u91cc\u7f51\u9875\u90a3\u4e00\u5c4f\u7684\u5bf9\u8c61\u5199\u6210\u300c\u7f51\u7ad9 <\u57df\u540d>\u300d\u3002 */
    private const val SITE_PREFIX = "\u7f51\u7ad9 "
}
