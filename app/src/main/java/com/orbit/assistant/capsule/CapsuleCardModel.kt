package com.orbit.assistant.capsule

import com.orbit.assistant.R
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.chat.ui.Exchange
import com.orbit.assistant.chat.ui.ExchangeStatus
import com.orbit.assistant.settings.ui.StatusCopy

/**
 * \u5361\u7247\u91cc\u7684\u4e00\u4ef6\u4e8b:[kind]/[line] \u548c\u80f6\u56ca\u4e0a\u90a3\u4ef6\u4e8b\u7684\u8bf4\u6cd5\u4e00\u81f4;[startedAt] \u5728\u8dd1\u3001\u7b49\u6761\u4ef6\u65f6\u6709(\u663e\u793a\u7528\u65f6);
 * [ahead]/[behind] \u662f\u63a5\u7ba1\u961f\u91cc\u6392\u5728\u5b83\u524d\u9762\u3001\u540e\u9762\u8fd8\u6709\u51e0\u4ef6(\u4e3b\u5c4f\u4e00\u6b21\u53ea\u4ea4\u4e00\u4e2a App)\u3002
 */
data class CardRun(
    val run: CapsuleRun,
    val kind: CapsuleKind,
    val line: String,
    val startedAt: Long? = null,
    val ahead: Int = 0,
    val behind: Int = 0,
)

/**
 * \u5361\u7247\u6b64\u523b\u663e\u793a\u4ec0\u4e48:\u5361\u7247\u53ea\u8bf4\u4e00\u4ef6\u4e8b,\u4e0d\u662f\u5217\u8868(\u600e\u4e48\u6311\u89c1 [CapsuleCards.of])\u3002\u90a3\u4ef6\u6b64\u523b\u5728\u64cd\u4f5c App \u6216\u7f51\u9875\u5c31\u662f\u4efb\u52a1\u5361\u7247([Detail]),
 * \u5426\u5219\u662f\u90a3\u4e2a\u5bf9\u8bdd\u7684\u5bf9\u8bdd\u5361\u7247([Chat]);\u6ca1\u6709\u4efb\u52a1(\u5f00\u5173\u662f\u300c\u4e00\u76f4\u663e\u793a\u300d)\u65f6\u4e5f\u662f\u5bf9\u8bdd\u5361\u7247,\u4e0d\u5e26\u4efb\u52a1\u3002
 */
sealed interface CardView {
    /** \u4efb\u52a1\u5361\u7247:\u5c0f\u753b\u9762\u3001\u6b65\u9aa4\u3001\u8981\u4f60\u505a\u7684\u4e8b\u548c\u6309\u94ae\u3002 */
    data class Detail(val run: CardRun, val content: CardContent) : CardView

    /**
     * \u5bf9\u8bdd\u5361\u7247:[conversationId] \u90a3\u4e2a\u5bf9\u8bdd\u7684\u6765\u56de(\u89c1 [ChatThread])\u3002\u5e26\u7740 [run] \u65f6\u662f\u90a3\u4ef6\u4e8b\u6240\u5728\u7684\u5bf9\u8bdd,[content] \u662f\u5b83\u6b64\u523b\u7684\u6837\u5b50
     * (\u8981\u4f60\u56de\u7b54\u3001\u540c\u610f\u65f6\u6309\u94ae\u56fa\u5b9a\u5728\u5bf9\u8bdd\u4e0b\u9762)\u3002\u4e0d\u5e26\u4efb\u52a1\u65f6\u662f\u7a7a\u95f2\u5361\u7247:\u63a5\u7740\u7528\u6237\u6b64\u523b\u5728\u7684\u90a3\u4e2a\u5bf9\u8bdd([current]),\u6ca1\u6709\u8bb0\u5f55\u65f6\u63a5\u7740\u6700\u8fd1\u7684
     * \u90a3\u4e2a([title] \u662f\u5b83\u7684\u6807\u9898);[fresh] \u65f6\u662f\u65b0\u5bf9\u8bdd;\u6ca1\u6709\u4efb\u4f55\u5bf9\u8bdd\u65f6 [conversationId] \u4e3a null,\u53ea\u80fd\u5f00\u65b0\u5bf9\u8bdd\u3002
     */
    data class Chat(
        val conversationId: String?,
        val run: CardRun? = null,
        val content: CardContent? = null,
        val title: String? = null,
        val fresh: Boolean = false,
        /**
         * \u7528\u6237\u6b64\u523b\u5728 App \u91cc\u5c31\u5728\u8fd9\u4e2a\u5bf9\u8bdd(\u89c1 [CapsuleIdle]):\u522b\u7684\u5bf9\u8bdd\u91cc\u5df2\u7ed3\u675f\u3001\u8fd8\u6302\u7740\u7684\u90a3\u4ef6\u4e0d\u628a\u5361\u7247\u62a2\u8fc7\u53bb\u3002
         * \u515c\u5e95\u90a3\u5f20\u300c\u63a5\u7740\u6700\u8fd1\u5bf9\u8bdd\u300d\u662f false\u3002
         */
        val current: Boolean = false,
    ) : CardView {
        /** \u5361\u7247\u91cc\u5217\u54ea\u4e2a\u5bf9\u8bdd\u3001\u53d1\u51fa\u53bb\u7684\u8bdd\u8fdb\u54ea\u4e2a\u5bf9\u8bdd:\u7a7a\u95f2\u5361\u7247\u7684\u65b0\u5bf9\u8bdd\u65f6\u4e3a null(\u7531\u8c03\u7528\u65b9\u65b0\u5f00\u4e00\u4e2a)\u3002 */
        val target: String? get() = if (fresh) null else conversationId
    }

    /** \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875:\u5b9e\u65f6\u753b\u9762\u3001\u8fd8\u5269\u591a\u4e45\u81ea\u52a8\u5173\u3001\u6765\u81ea\u54ea\u4e2a\u5bf9\u8bdd,\u300c\u6253\u5f00\u5bf9\u8bdd\u300d\u300c\u5173\u95ed\u7f51\u9875\u300d\u3002\u6ca1\u6709\u8f93\u5165\u6846\u3002 */
    data class Kept(val page: KeptPage) : CardView
}

/** \u5361\u7247\u5e95\u90e8\u8f93\u5165\u6846\u91cc\u7684\u8bdd\u4ea4\u7ed9\u8c01:\u63d2\u8bdd\u7ed9\u5728\u8dd1\u7684\u4efb\u52a1\u3001\u56de\u7b54 Orbit \u7684\u63d0\u95ee\u3001\u540c\u4e00\u4e2a\u5bf9\u8bdd\u63a5\u7740\u8bf4\u3001\u7a7a\u95f2\u65f6\u5f00\u59cb\u8bf4\u3002 */
enum class CardInputKind { Steer, Answer, Continue, Start }

data class CardInput(val hint: String, val kind: CardInputKind)

/** \u8be6\u60c5\u91cc\u6309\u72b6\u6001\u653e\u7684\u5185\u5bb9;\u6309\u94ae\u90fd\u8f6c\u6210\u4efb\u52a1\u670d\u52a1\u73b0\u6709\u7684\u52a8\u4f5c\u3002 */
sealed interface CardContent {
    /** \u5e72\u6d3b\u4e2d:\u505a\u8fc7\u7684\u6b65\u9aa4(\u6700\u591a [CapsuleCards.STEPS] \u6b65),\u6700\u540e\u4e00\u6b65\u662f\u6b64\u523b\u5728\u505a\u7684;\u505c\u6b62\u5728\u8f93\u5165\u6846\u53f3\u8fb9\u3002 */
    data class Working(val steps: List<String>) : CardContent

    /**
     * \u8981\u4f60\u63a5\u7ba1:[need] \u662f\u90a3\u4e00\u53e5\u300c\u9700\u8981\u4f60:…\u300d,[body] \u662f\u4e3a\u4ec0\u4e48(\u6a21\u578b\u5199\u7684\u8bdd,\u4ed8\u6b3e\u65f6\u52a0\u4e0a\u5546\u54c1\u3001\u91d1\u989d\u3001\u5730\u5740);
     * \u6392\u5728\u522b\u7684\u63a5\u7ba1\u540e\u9762\u65f6 [canTakeOver] \u4e3a false,[queueLine] \u5199\u660e\u5148\u540e\u3002
     */
    data class Takeover(val need: String, val body: String, val queueLine: String?, val canTakeOver: Boolean) : CardContent

    /** \u8981\u4f60\u540c\u610f\u4e00\u6b21\u82b1\u94b1\u7684\u64cd\u4f5c(\u53ea\u80fd\u540c\u610f\u8fd9\u4e00\u6b21):\u548c\u5bf9\u8bdd\u9875\u7684\u786e\u8ba4\u5361\u7247\u540c\u4e00\u5957\u5b57\u548c\u7f16\u53f7 [key]\u3002 */
    data class Confirm(val title: String, val body: String, val key: Int) : CardContent

    /** Orbit \u95ee\u4f60:\u7ed9\u4e86 [options] \u5c31\u5217\u6210\u6309\u94ae;\u6ca1\u6709\u9009\u9879\u7684\u56de\u7b54\u5728 Orbit \u91cc\u6253\u5b57(\u5361\u7247\u91cc\u7684\u8f93\u5165\u4e0b\u4e00\u6b65\u518d\u505a)\u3002 */
    data class Question(val prompt: String, val options: List<String>) : CardContent

    /** \u7b49\u6761\u4ef6:\u4e3a\u4ec0\u4e48\u505c;[resumable] \u65f6\u7ed9\u300c\u7ee7\u7eed\u300d\u3002 */
    data class Held(val why: String, val resumable: Boolean) : CardContent

    /** \u529e\u597d\u4e86 / \u6ca1\u529e\u6210 / \u5df2\u505c\u6b62:\u56de\u7b54\u5728\u5bf9\u8bdd\u5361\u7247\u7684\u6765\u56de\u91cc\u3002 */
    data class Result(val kind: CapsuleKind) : CardContent
}

/** \u5361\u7247\u5185\u5bb9\u7684\u7eaf\u903b\u8f91:\u6311\u54ea\u4e00\u4ef6\u3001\u4efb\u52a1\u5361\u7247\u8fd8\u662f\u5bf9\u8bdd\u5361\u7247,\u6bcf\u79cd\u72b6\u6001\u653e\u4ec0\u4e48,\u6b65\u9aa4\u53d6\u54ea\u51e0\u6761\u3002 */
object CapsuleCards {
    /** \u5e72\u6d3b\u4e2d\u6700\u591a\u5e26\u51e0\u6b65(\u53ea\u4e3a\u9650\u4f4f\u5185\u5b58):\u5361\u7247\u91cc\u90a3\u6bb5\u548c\u5c0f\u753b\u9762\u4e00\u6837\u9ad8,\u653e\u4e0d\u4e0b\u7684\u65e7\u6b65\u9aa4\u5f80\u4e0a\u6eda\u7740\u770b\u3002 */
    const val STEPS = 50

    val QUEUED_AHEAD: String get() = tr(R.string.card_queued_ahead)

    /**
     * \u5c55\u5f00\u65f6\u663e\u793a\u54ea\u4e00\u4ef6(\u53ea\u4e00\u4ef6,\u6ca1\u6709\u5217\u8868,\u4e5f\u4e0d\u5728\u5361\u7247\u91cc\u5207\u6362;\u540c\u65f6\u6709\u522b\u7684\u4e8b,\u5230 Orbit \u7684\u5bf9\u8bdd\u9875\u770b):
     * \u5148\u662f\u521a\u5728\u5361\u7247\u91cc\u53d1\u4e86\u8bdd\u7684\u90a3\u4e2a\u5bf9\u8bdd([follow])\u7684\u4efb\u52a1(\u8fdb\u884c\u4e2d\u7684\u4f18\u5148),\u597d\u8ba9\u7528\u6237\u5728\u5361\u7247\u91cc\u770b\u5230\u56de\u7b54;
     * \u5426\u5219\u6309 [runs] \u7684\u5148\u540e\u53d6\u7b2c\u4e00\u4ef6——[CapsuleModel.cardRuns] \u5df2\u6392\u6210\u8981\u4f60\u5904\u7406(\u63a5\u7ba1\u3001\u540c\u610f\u3001\u56de\u7b54)\u5728\u524d,\u518d\u662f\u8fdb\u884c\u4e2d\u7684,
     * \u6700\u540e\u662f\u521a\u7ed3\u675f\u3001\u8fd8\u6ca1\u6d88\u5931\u7684;\u4e00\u4ef6\u90fd\u6ca1\u6709\u65f6,\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u7684\u90a3\u4e00\u9875\u8fd8\u5728\u540e\u53f0\u8fd0\u884c([kept])\u5c31\u662f\u5b83\u7684\u5361\u7247,
     * \u518d\u6ca1\u6709\u662f [idle](\u4e3a null \u5c31\u6536\u8d77)\u3002\u9009\u51fa\u7684\u90a3\u4ef6\u662f\u4efb\u52a1\u5361\u7247\u8fd8\u662f\u5bf9\u8bdd\u5361\u7247\u89c1 [taskCard]\u3002
     *
     * [idle] \u662f\u7528\u6237\u6b64\u523b\u5728\u7684\u90a3\u4e2a\u5bf9\u8bdd([CardView.Chat.current])\u65f6,\u522b\u7684\u5bf9\u8bdd\u91cc\u5df2\u7ed3\u675f\u3001\u8fd8\u6302\u7740\u7684\u7ed3\u679c\u4e0d\u628a\u5361\u7247\u62a2\u8fc7\u53bb:
     * \u5426\u5219\u5728\u5bf9\u8bdd\u9875\u65b0\u5f00\u4e00\u4e2a\u5bf9\u8bdd,\u70b9\u5f00\u80f6\u56ca\u770b\u5230\u7684\u8fd8\u662f\u4e0a\u4e00\u4e2a\u5bf9\u8bdd\u7684\u7ed3\u679c\u5361\u7247\u3002
     */
    fun of(runs: List<CardRun>, follow: String? = null, idle: CardView.Chat? = null, kept: KeptPage? = null): CardView? {
        val pick = follow?.let { f ->
            runs.firstOrNull { it.run.conversationId == f && it.kind.active } ?: runs.firstOrNull { it.run.conversationId == f }
        } ?: runs.firstOrNull()
        // \u53ea\u9876\u6389\u300c\u522b\u7684\u5bf9\u8bdd\u91cc\u5df2\u7ed3\u675f\u3001\u8fd8\u6302\u7740\u300d\u7684\u90a3\u4ef6;\u4e00\u4ef6\u90fd\u6ca1\u6709\u65f6\u7559\u4e0b\u6765\u90a3\u9875\u7167\u65e7\u662f\u5b83\u7684\u5361\u7247(\u89c1 kept \u4e00\u8def)
        val elsewhere = idle?.current == true && pick != null && !pick.kind.active && pick.run.conversationId != idle.conversationId
        if (elsewhere) return idle
        pick ?: return kept?.let(CardView::Kept) ?: idle
        return if (taskCard(pick)) CardView.Detail(pick, content(pick))
            else CardView.Chat(pick.run.conversationId, pick, content(pick))
    }

    /**
     * \u6309\u6b64\u523b\u7684\u72b6\u6001,\u4e0d\u6309\u7ecf\u8fc7:\u8fd8\u6ca1\u7ed3\u675f\u3001\u6b64\u523b\u5728\u64cd\u4f5c App \u6216\u7f51\u9875([CapsuleRun.onScreen])\u7684\u662f\u4efb\u52a1\u5361\u7247;
     * \u522b\u7684(\u7eaf\u804a\u5929\u3001\u5df2\u7ecf\u7ed3\u675f\u7684,\u5305\u62ec\u64cd\u4f5c\u8fc7 App\u3001\u529e\u5b8c\u56de\u4e86\u8bdd\u7684)\u90fd\u662f\u5bf9\u8bdd\u5361\u7247\u3002
     */
    fun taskCard(r: CardRun): Boolean = r.kind.active && r.run.onScreen

    val HINT_STEER: String get() = tr(R.string.chat_placeholder_busy)
    val HINT_ANSWER: String get() = tr(R.string.card_hint_answer)
    val HINT_CONTINUE: String get() = tr(R.string.card_hint_continue)
    val HINT_START: String get() = tr(R.string.chat_empty_prompt)

    /** \u5361\u7247\u5e95\u90e8\u6709\u6ca1\u6709\u8f93\u5165\u6846\u3001\u4ea4\u7ed9\u8c01:\u8981\u4f60\u63a5\u7ba1\u3001\u8981\u4f60\u540c\u610f\u65f6\u6ca1\u6709(\u5148\u5904\u7406\u90a3\u4ef6\u4e8b);\u7a7a\u95f2\u5361\u7247\u662f\u5f00\u59cb\u8bf4\u3002 */
    fun input(card: CardView): CardInput? = when (card) {
        is CardView.Chat -> card.content?.let(::inputFor) ?: CardInput(HINT_START, CardInputKind.Start).takeIf { card.run == null }
        is CardView.Detail -> inputFor(card.content)
        is CardView.Kept -> null
    }

    private fun inputFor(content: CardContent): CardInput? = when (content) {
        is CardContent.Working, is CardContent.Held -> CardInput(HINT_STEER, CardInputKind.Steer)
        is CardContent.Question -> CardInput(HINT_ANSWER, CardInputKind.Answer)
        is CardContent.Result -> CardInput(HINT_CONTINUE, CardInputKind.Continue)
        is CardContent.Takeover, is CardContent.Confirm -> null
    }

    /**
     * \u5361\u7247\u8f93\u5165\u6846\u91cc\u7684\u8bdd(\u8fde\u540c\u622a\u4e0b\u7684\u5c4f\u5e55)\u8fdb\u54ea\u4e2a\u5bf9\u8bdd:\u4efb\u52a1\u5361\u7247\u3001\u5e26\u7740\u4efb\u52a1\u7684\u5bf9\u8bdd\u5361\u7247\u662f\u90a3\u4ef6\u4e8b\u6240\u5728\u7684\u5bf9\u8bdd;\u7a7a\u95f2\u5361\u7247\u662f\u5b83\u63a5\u7740\u7684\u5bf9\u8bdd,
     * \u9009\u4e86\u65b0\u5bf9\u8bdd\u6216\u8fd8\u6ca1\u6709\u4efb\u4f55\u5bf9\u8bdd\u65f6\u4e3a null(\u7531\u8c03\u7528\u65b9\u65b0\u5f00\u4e00\u4e2a)\u3002
     */
    fun conversationOf(card: CardView): String? = when (card) {
        is CardView.Detail -> card.run.run.conversationId
        is CardView.Chat -> card.run?.run?.conversationId ?: card.target
        is CardView.Kept -> card.page.conversationId
    }

    /** \u4efb\u52a1\u8fd8\u5728\u8fdb\u884c(\u5e72\u6d3b\u4e2d\u3001Orbit \u95ee\u4f60\u3001\u7b49\u6761\u4ef6)\u65f6\u8f93\u5165\u6846\u53f3\u8fb9\u7684\u505c\u6b62\u952e\u505c\u54ea\u4ef6;\u522b\u7684\u65f6\u5019\u4e3a null\u3002 */
    fun stopKey(card: CardView): String? {
        val (run, content) = when (card) {
            is CardView.Detail -> card.run to card.content
            is CardView.Chat -> (card.run ?: return null) to (card.content ?: return null)
            is CardView.Kept -> return null
        }
        val live = content is CardContent.Working || content is CardContent.Question || content is CardContent.Held
        return run.run.key.takeIf { live }
    }

    fun content(r: CardRun): CardContent {
        val ex = r.run.exchange
        return when (val s = r.run.state) {
            is TaskState.WaitingTakeover -> CardContent.Takeover(
                need = r.line,
                body = listOfNotNull(s.message.trim().ifEmpty { null }, StatusCopy.paymentLines(s.item, s.amount, s.address)).joinToString("\n"),
                queueLine = when {
                    r.ahead > 0 -> QUEUED_AHEAD
                    r.behind > 0 -> trPlural(R.plurals.capsule_behind, r.behind)
                    else -> null
                },
                canTakeOver = r.ahead == 0 && r.kind == CapsuleKind.NeedTakeover,
            )
            is TaskState.WaitingConfirmation -> (ex?.status as? ExchangeStatus.NeedsConfirmation)
                ?.let { CardContent.Confirm(it.title, it.body, it.key) }
                // \u8fd8\u6ca1\u63a8\u51fa\u8fd9\u4e00\u95ee\u4e00\u7b54\u65f6(\u521a\u5f00\u59cb\u8ddf)\u7528\u5305\u540d\u4ee3\u66ff App \u540d
                ?: CardContent.Confirm(
                    ConfirmationCopy.title(s.request), ConfirmationCopy.detail(s.request, s.request.app),
                    ConfirmationNotifier.requestKey(s),
                )
            is TaskState.WaitingInput -> CardContent.Question(s.prompt.trim(), s.options.orEmpty().filter(String::isNotBlank))
            is TaskState.Held -> CardContent.Held(s.reason.why.trim().ifEmpty { tr(R.string.capsule_hold) }, s.reason.resumable)
            is TaskState.Succeeded -> CardContent.Result(CapsuleKind.Done)
            is TaskState.Failed -> CardContent.Result(CapsuleKind.Failed)
            TaskState.Cancelled -> CardContent.Result(CapsuleKind.Cancelled)
            else -> CardContent.Working(steps(ex, r.line))
        }
    }

    /** \u6700\u8fd1 [STEPS] \u6b65(\u65e7\u7684\u5728\u524d):\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b(\u548c\u5bf9\u8bdd\u9875\u7684\u6b65\u9aa4\u540c\u4e00\u5957\u8bf4\u6cd5),\u6b64\u523b\u5728\u505a\u7684\u90a3\u53e5\u548c\u6700\u540e\u4e00\u6b65\u4e0d\u540c\u65f6\u63a5\u5728\u540e\u9762\u3002 */
    fun steps(ex: Exchange?, line: String): List<String> {
        val done = ex?.steps.orEmpty().map { it.text }
        val all = if (line.isNotBlank() && done.lastOrNull() != line) done + line else done
        return all.takeLast(STEPS)
    }

    /** \u5361\u7247\u9876\u4e0a\u7684\u5c0f\u5b57\u8bf4\u8fd9\u4ef6\u4e8b\u5728\u4ec0\u4e48\u72b6\u6001\u3002 */
    fun status(kind: CapsuleKind): String = when (kind) {
        CapsuleKind.HandedOver -> tr(R.string.capsule_handed_over)
        CapsuleKind.NeedTakeover -> tr(R.string.takeover_title)
        CapsuleKind.NeedConfirm -> tr(R.string.chat_wait_approval)
        CapsuleKind.NeedAnswer -> tr(R.string.chat_wait_answer)
        CapsuleKind.NeedStep -> tr(R.string.takeover_title)
        CapsuleKind.Held -> tr(R.string.capsule_hold)
        CapsuleKind.Running -> tr(R.string.capsule_running)
        CapsuleKind.Done -> tr(R.string.capsule_done)
        CapsuleKind.Failed -> tr(R.string.capsule_failed)
        CapsuleKind.Cancelled -> tr(R.string.capsule_stopped)
        CapsuleKind.KeptPage -> tr(R.string.kept_capsule)
        CapsuleKind.Notice -> tr(R.string.notice_hint_title)
        CapsuleKind.Idle -> "Orbit"
    }

    /** \u8fd9\u79cd\u5185\u5bb9\u65c1\u8fb9\u653e\u4e0d\u653e\u865a\u62df\u5c4f\u5c0f\u753b\u9762(\u8fd8\u8981\u90a3\u4ef6\u4e8b\u771f\u6709\u753b\u9762):\u5e72\u6d3b\u4e2d\u3001\u8981\u4f60\u63a5\u7ba1\u3001\u7b49\u6761\u4ef6\u65f6\u653e\u3002 */
    fun showsScreen(content: CardContent): Boolean =
        content is CardContent.Working || content is CardContent.Takeover || content is CardContent.Held
}
