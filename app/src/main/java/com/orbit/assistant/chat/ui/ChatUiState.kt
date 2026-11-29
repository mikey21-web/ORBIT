package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.chat.SharedDraft
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.GoalChecklist
import com.orbit.assistant.core.agent.NoticeTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.learn.memory.MemoryNote
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.skills.SkillNote
import com.orbit.assistant.settings.Problem
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import com.orbit.assistant.task.QueuedFollowUp
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.screen.user.UserScreenMessage

enum class StepState { Ok, Run, Wait, Dim }

/**
 * \u4e00\u6b65\u91cc\u7684\u4e00\u4e2a\u52a8\u4f5c:\u505a\u4e86\u4ec0\u4e48([label],\u5de5\u5177\u7684\u754c\u9762\u8bf4\u6cd5,\u4e0d\u662f\u5de5\u5177\u540d)\u3001\u5bf9\u4ec0\u4e48\u3001\u7ed3\u679c\u5982\u4f55(\u8fd0\u884c\u8bb0\u5f55\u91cc\u7684 effect)\u3002
 * \u70b9\u5f00\u8fd9\u4e00\u6b65\u65f6\u9010\u6761\u5217\u51fa\u6765——\u4e00\u884c\u6807\u9898\u5199\u7684\u662f\u6c47\u603b,\u60f3\u770b\u5b83\u5230\u5e95\u70b9\u4e86\u4ec0\u4e48\u3001\u6253\u4e86\u4ec0\u4e48\u5b57,\u770b\u8fd9\u91cc\u3002
 */
data class StepAction(val label: String, val target: String?, val effect: String?, val failed: Boolean)

/**
 * \u6267\u884c\u8fc7\u7a0b\u91cc\u7684\u4e00\u884c,\u6765\u81ea\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b(\u8fd0\u884c\u4e8b\u4ef6\u91cc\u7684\u6d3b\u52a8):[title] \u662f\u505a\u4e86\u4ec0\u4e48(\u8bfb\u53d6\u7c7b\u5408\u5e76\u6210\u300c\u770b\u4e86\u5fae\u4fe1\u7684\u804a\u5929\u5217\u8868\u300d),
 * [reason] \u662f\u6a21\u578b\u7ed9\u90a3\u4e00\u6b65\u5199\u7684\u7528\u610f(\u6ca1\u5199\u65f6\u4e3a\u7a7a),[subtitle] \u662f\u6ca1\u6210\u529f\u65f6\u7684\u8bf4\u660e,\u5e73\u65f6\u4e3a\u7a7a\u3002
 */
data class StepRow(val step: Int, val title: String, val subtitle: String, val state: StepState, val reason: String = "") {
    /** \u8fd9\u4e00\u6b65\u5728\u754c\u9762\u4e0a\u7684\u8bf4\u6cd5:\u6a21\u578b\u81ea\u5df1\u7684\u8bdd,\u6ca1\u6709\u65f6\u7528\u5de5\u5177\u7684\u8bf4\u6cd5\u3002 */
    val text: String get() = if (shouldHideRawReason(reason)) title else reason.ifEmpty { title }

    companion object {
        /**
         * \u5f53\u754c\u9762\u8bed\u8a00\u4e3a\u975e\u4e2d\u6587\u73af\u5883\uff08\u5982\u5f53\u524d\u8bed\u8a00\u4e3a\u82f1\u6587\uff09\uff0c\u800c\u6a21\u578b\u672a\u9075\u5faa\u6307\u4ee4\u8f93\u51fa\u4e86\u5305\u542b\u4e2d\u6587\u5b57\u7b26\u7684\u7528\u610f\u65f6\uff0c
         * \u907f\u514d\u5728\u754c\u9762\u4e0a\u5c55\u793a\u7a81\u5140\u7684\u751f\u786c\u4e2d\u6587\uff0c\u56de\u9000\u4e3a\u5df2\u672c\u5730\u5316\u7684\u52a8\u4f5c\u6807\u9898\uff08\u5982 Tap · WeChat\uff09\u3002
         * \u300c\u50cf\u4e2d\u6587\u300d\u8981\u6c42\u542b\u6c49\u5b57\u4e14\u4e0d\u542b\u5047\u540d:\u65e5\u8bed\u4e66\u9762\u8bed\u51e0\u4e4e\u5fc5\u6df7\u5047\u540d(\u52a9\u8bcd/\u6d3b\u7528),\u53ea\u6709\u5047\u540d\u80fd\u628a\u65e5\u8bed\u4ece\u6c49\u5b57\u91cc\u5206\u51fa\u6765,
         * \u5426\u5219\u65e5\u8bed\u754c\u9762\u4e0b\u6a21\u578b\u6309\u8bed\u8a00\u6307\u4ee4\u5199\u7684\u65e5\u8bed\u7528\u610f\u4f1a\u88ab\u6574\u6761\u9690\u85cf\u3002
         */
        internal fun shouldHideRawReason(reason: String, isChineseLocale: Boolean = uiLocale().language == "zh"): Boolean {
            if (reason.isEmpty()) return false
            if (isChineseLocale) return false
            return reason.any { it in '\u4e00'..'\u9fa5' } && reason.none { it in '\u3040'..'\u30ff' }
        }
    }
}

sealed interface ExchangeStatus {
    data object Working : ExchangeStatus
    data object WaitingUnlock : ExchangeStatus
    /** \u4ed8\u6b3e\u63a5\u7ba1\u65f6 [item]/[amount]/[address] \u5355\u72ec\u5217\u5728\u5361\u7247\u4e0a\u3002 */
    data class NeedsTakeover(
        val reason: String, val message: String,
        val item: String? = null, val amount: String? = null, val address: String? = null,
    ) : ExchangeStatus
    data class NeedsInput(val prompt: String, val options: List<String>?) : ExchangeStatus
    /**
     * \u7b49\u7528\u6237\u540c\u610f\u4e00\u6b21\u8981\u82b1\u94b1\u7684\u64cd\u4f5c(\u53ea\u80fd\u540c\u610f\u8fd9\u4e00\u6b21);[title]\u300c\u8981\u4f60\u540c\u610f:<\u52a8\u4f5c>\u300d,[body] \u4e00\u884c\u4e00\u4e2a\u5b57\u6bb5(App\u3001\u5bf9\u8c61\u3001\u5b8c\u6574\u5185\u5bb9\u3001\u91d1\u989d)\u3002
     * [key] \u662f\u8fd9\u6b21\u7533\u62a5\u7684\u7f16\u53f7,\u6309\u94ae\u5e26\u7740\u5b83,\u70b9\u5728\u65e7\u5361\u7247\u4e0a\u4e0d\u7b97\u6570\u3002
     */
    data class NeedsConfirmation(val title: String, val body: String, val key: Int) : ExchangeStatus
    /** \u505c\u4e0b\u6765\u7b49;[resumable] \u65f6\u70b9\u300c\u7ee7\u7eed\u300d\u63a5\u7740\u505a,\u5426\u5219\u6761\u4ef6\u6ee1\u8db3\u540e\u81ea\u52a8\u7ee7\u7eed(\u5361\u7247\u4e0a\u4e0d\u7ed9\u300c\u7ee7\u7eed\u300d)\u3002 */
    data class Paused(val why: String, val resumable: Boolean = true) : ExchangeStatus
    /** \u8fd8\u6ca1\u5f00\u59cb,\u6392\u5728\u5f00\u59cb\u961f\u5217\u91cc;\u8f6e\u5230\u65f6\u81ea\u52a8\u5f00\u59cb,\u53ea\u80fd\u53d6\u6d88\u3002 */
    data class Queued(val why: String) : ExchangeStatus
    /**
     * [verified] \u4e3a false \u8868\u793a\u529e\u5b8c\u4e86\u4f46\u6ca1\u80fd\u6838\u5b9e,[note] \u662f\u539f\u56e0;\u8fd9\u65f6\u4e0d\u6253\u7eff\u52fe\u3002[unconfirmed] \u662f\u56de\u7b54\u91cc\u6838\u5bf9\u540e\u4ecd\u6ca1\u627e\u5230\u51fa\u5904\u7684\u51e0\u5904,
     * \u5361\u7247\u4e0a\u9010\u6761\u5217\u51fa\u3002[reviewed] \u4e3a false \u662f\u4ec0\u4e48\u4e5f\u6ca1\u6838\u5bf9(\u804a\u5929\u3001\u56de\u7b54\u91cc\u6ca1\u6709\u53ef\u6838\u5bf9\u7684\u503c):\u4e0d\u6253\u4efb\u4f55\u6807\u3002[evidence] \u53ea\u6709\u65e7\u8bb0\u5f55\u91cc\u6a21\u578b\u81ea\u5df1\u5199\u7684\u300c\u4f9d\u636e:\u300d\u6bb5\u624d\u6709;\u65b0\u7684\u56de\u7b54\u6765\u6e90\u4ece\u8fd0\u884c\u8bb0\u5f55\u91cc\u53d6(\u89c1 [evidenceSource])\u3002
     */
    data class Done(
        val answer: String, val evidence: String?, val verified: Boolean = true, val note: String? = null,
        val unconfirmed: List<String> = emptyList(), val reviewed: Boolean = true,
    ) : ExchangeStatus {
        val unverifiedLine: String? get() = when {
            unconfirmed.isNotEmpty() -> tr(R.string.chat_unconfirmed, unconfirmed.joinToString(tr(R.string.list_sep)))
            verified || !reviewed -> null
            else -> note?.let { tr(R.string.chat_unverified_because, it) } ?: tr(R.string.chat_unverified)
        }
    }
    data class Failed(val reason: String) : ExchangeStatus
    /**
     * \u7528\u6237\u505c\u6b62\u4e86\u3002[summary] \u662f\u505c\u6b62\u540e\u8865\u4e0a\u7684\u4ea4\u4ee3(\u505a\u8fc7\u4ec0\u4e48\u3001\u54ea\u4e9b\u6ca1\u505a\u5b8c),\u5f53\u4f5c\u8fd9\u4e00\u8f6e\u7684\u56de\u7b54;\u8fd8\u6ca1\u5199\u597d\u3001\u6ca1\u4ec0\u4e48\u53ef\u4ea4\u4ee3\u65f6\u4e3a null\u3002
     * [summarizing] \u65f6\u4ea4\u4ee3\u8fd8\u5728\u5199(\u300c\u6b63\u5728\u6574\u7406\u5df2\u505a\u7684\u4e8b…\u300d)\u3002
     */
    data class Cancelled(val summary: String? = null, val summarizing: Boolean = false) : ExchangeStatus
}

/**
 * \u4e00\u95ee\u4e00\u7b54:\u7528\u6237\u7684\u4e00\u53e5\u8bdd\u3001\u6267\u884c\u8fc7\u7a0b\u3001\u6b64\u523b\u7684\u72b6\u6001\u6216\u7ed3\u679c\u3002[live] \u8868\u793a\u662f\u8fd9\u6b21\u6253\u5f00 App \u540e\u8dd1\u7684\u4efb\u52a1(\u5e26\u6b65\u9aa4)\u3002
 * [runId] \u662f\u4efb\u52a1\u7ed3\u675f\u540e\u53ef\u4ee5\u67e5\u770b\u7684\u8fd0\u884c\u8bb0\u5f55;\u5728\u8dd1\u6216\u6ca1\u6709\u8bb0\u5f55\u65f6\u4e3a null\u3002
 */
data class Exchange(
    val goal: String,
    val steps: List<StepRow>,
    val status: ExchangeStatus,
    val live: Boolean,
    val runId: String? = null,
    /** \u6a21\u578b\u8bf7\u6c42\u5728\u9014\u65f6\u53ea\u663e\u793a\u72b6\u6001\uff0c\u4e0d\u628a\u7b49\u5f85\u4f2a\u88c5\u6210\u4e00\u6b21\u6267\u884c\u6b65\u9aa4\u3002 */
    val waitingForModel: Boolean = false,
    /** \u6a21\u578b\u8fd9\u6b21\u8bf7\u6c42\u5df2\u7ecf\u7ed9\u51fa\u7684\u53ef\u89c1\u6587\u5b57\uff1b\u5b8c\u6210\u524d\u53ef\u80fd\u6210\u4e3a\u8fdb\u5ea6\u8bf4\u660e\u6216\u7b54\u590d\u3002 */
    val draft: String? = null,
    /** \u7ed3\u679c\u5361\u7247\u4e0b\u7684\u8bb0\u5fc6\u63d0\u793a(\u8bb0\u4f4f\u4e86 / \u66f4\u65b0\u4e86 / \u5fd8\u6389\u4e86 / \u8981\u6211\u4ee5\u540e\u90fd\u8fd9\u6837\u505a\u5417)\u3002 */
    val memoryNotes: List<MemoryNote> = emptyList(),
    /** \u8fd9\u6b21\u7528\u5230\u7684\u8bb0\u5fc6\u6761\u76ee\u7f16\u53f7(\u4ee3\u7801\u8bb0\u5f55\u7684,\u4e0d\u662f\u6a21\u578b\u81ea\u8ff0)\u3002 */
    val usedMemory: List<String> = emptyList(),
    /** \u7ed3\u679c\u5361\u7247\u4e0b\u7684\u6280\u80fd\u63d0\u793a(\u5b66\u4f1a\u4e86 / \u6700\u8fd1\u4e0d\u7075\u5148\u505c\u7528\u4e86)\u3002 */
    val skillNotes: List<SkillNote> = emptyList(),
    /** \u8fd9\u4e00\u8f6e\u5bfc\u51fa\u5230\u300c\u4e0b\u8f7d/Orbit\u300d\u7684\u6587\u4ef6,\u663e\u793a\u6210\u6587\u4ef6\u5361\u7247\u3002 */
    val files: List<SharedFile> = emptyList(),
    /** \u8fd9\u4e00\u8f6e Orbit \u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u97f3\u9891,\u663e\u793a\u6210\u97f3\u9891\u5361\u7247\u3002 */
    val audios: List<com.orbit.assistant.core.chat.GeneratedAudio> = emptyList(),
    /** \u8fd9\u4e00\u8f6e Orbit \u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u56fe,\u663e\u793a\u6210\u7167\u7247\u683c\u5b50\u3002 */
    val photos: List<com.orbit.assistant.core.chat.GeneratedPhoto> = emptyList(),
    /** \u8fd9\u4e00\u8f6e Orbit \u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u89c6\u9891,\u663e\u793a\u6210\u89c6\u9891\u5361\u7247\u3002 */
    val videos: List<com.orbit.assistant.core.chat.GeneratedVideo> = emptyList(),
    /** \u8fd9\u6b21\u6253\u5f00 App \u540e\u5f00\u59cb\u8ddf\u7684\u65f6\u523b(\u6beb\u79d2);\u4e0d\u77e5\u9053\u65f6\u4e3a 0\u3002 */
    val startedAt: Long = 0L,
    /** \u7ed3\u675f\u65f6\u7b97\u51fa\u7684\u7528\u65f6;\u6ca1\u7ed3\u675f\u6216\u4e0d\u77e5\u9053\u5f00\u59cb\u65f6\u523b\u65f6\u4e3a null\u3002 */
    val elapsedMs: Long? = null,
    /** \u5230\u6b64\u523b\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b(\u8fd0\u884c\u4e8b\u4ef6);[steps] \u7531\u5b83\u63a8\u51fa\u3002 */
    val activities: List<RunEvent.Activity> = emptyList(),
    /** \u6a21\u578b\u7ed9\u5404\u6b65\u5199\u7684\u8bdd(\u8fdb\u5ea6\u8bf4\u660e\u6216\u8c03\u7528\u7528\u610f),\u6309\u6b65\u53f7\u3002 */
    val notes: Map<Int, String> = emptyMap(),
    /** \u6b64\u523b\u5728\u505a\u4ec0\u4e48:\u6a21\u578b\u8fd9\u4e00\u6b65\u7684\u8bdd,\u6216\u4e0d\u7ecf\u6a21\u578b\u8fde\u505a\u51e0\u6b65\u65f6\u7684\u8fdb\u5ea6;\u6ca1\u6709\u65f6\u4e3a\u7a7a\u3002 */
    val line: String = "",
    /** \u4efb\u52a1\u8fdb\u884c\u4e2d\u7528\u6237\u5728\u8fd9\u91cc\u63d2\u7684\u8bdd\u548c\u5b83\u4eec\u7684\u53bb\u5411\u3002 */
    val steers: List<SteerNote> = emptyList(),
    /** \u8fd9\u4e00\u8f6e\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875\u7684\u7ad9\u70b9(\u89c1 [Turn.keptPage]);\u6ca1\u7559\u4e3a null\u3002 */
    val keptPage: String? = null,
    /** \u90a3\u4e00\u9875\u540e\u6765\u5173\u6389\u7684\u539f\u56e0([Turn.keptPageClosed]);\u8fd8\u5f00\u7740\u6216\u4e0d\u77e5\u9053\u4e3a null\u3002 */
    val keptPageClosed: String? = null,
    /** \u6bcf\u4e00\u6b65\u5b9e\u9645\u505a\u7684\u52a8\u4f5c(\u6309\u6b65\u53f7):\u6807\u9898\u662f\u6c47\u603b,\u70b9\u5f00\u4e00\u6b65\u65f6\u770b\u8fd9\u91cc\u7684\u660e\u7ec6\u3002 */
    val stepActions: Map<Int, List<StepAction>> = emptyMap(),
    val goals: GoalChecklist? = null,
    /**
     * \u524d\u53f0\u8fd9\u4e00\u8f6e\u7684\u56de\u8bdd(\u804a\u5929\u8d70\u524d\u53f0\u65f6):\u4e0d\u4e3a null \u8868\u793a\u8fd9\u4e00\u884c\u662f\u524d\u53f0\u7684\u4e00\u95ee\u4e00\u7b54,\u753b\u6210\u524d\u53f0\u6c14\u6ce1,\u4e0d\u753b\u4efb\u52a1\u5361\u7247;
     * \u7a7a\u4e32\u662f\u8fd8\u5728\u60f3(\u753b\u4e09\u4e2a\u70b9)\u3002\u529e\u597d\u4e86\u4f46\u524d\u53f0\u4e00\u53e5\u8bdd\u6ca1\u8bf4(\u53ea\u6d3e\u4e86\u5355)\u65f6\u4e0d\u753b\u7a7a\u6c14\u6ce1\u3002
     */
    val deskReply: String? = null,
    /** \u524d\u53f0\u8fd9\u4e00\u8f6e\u6d3e\u51fa(\u6216\u6c47\u62a5\u6240\u6307)\u7684\u4efb\u52a1\u7f16\u53f7,\u6309\u5148\u540e;\u6bcf\u4ef6\u5728\u8fd9\u4e00\u95ee\u4e00\u7b54\u4e0b\u9762\u753b\u4e00\u5f20\u4efb\u52a1\u5361\u7247\u3002 */
    val deskTasks: List<String> = emptyList(),
    /** \u524d\u53f0\u8fd9\u4e00\u8f6e\u7ed9\u5df2\u6709\u4efb\u52a1\u8865\u8bdd\u3001\u56de\u8bdd\u6216\u53d6\u6d88\u65f6\u7684\u4e00\u679a\u5c0f\u6807\u7b7e(\u53ea\u5728\u8fd9\u6b21\u6253\u5f00\u65f6\u663e\u793a,\u4e0d\u843d\u76d8)\u3002 */
    val deskTool: String? = null,
    /** \u8fd9\u4e00\u8f6e\u662f\u54ea\u4e00\u901a\u8bed\u97f3\u901a\u8bdd\u91cc\u8bf4\u7684([com.orbit.assistant.core.agent.Turn.callId]);\u6253\u5b57\u804a\u7684\u4e3a null\u3002 */
    val callId: String? = null,
    /** \u5b58\u4e0b\u8fd9\u4e00\u8f6e\u7684\u65f6\u523b;\u8fd8\u6ca1\u5b58\u7684(\u6b63\u5728\u8fdb\u884c\u7684)\u4e3a null\u3002\u6ca1\u8bf4\u8bdd\u7684\u901a\u8bdd\u6309\u5b83\u6392\u8fdb\u5bf9\u8bdd\u91cc\u3002 */
    val atMs: Long? = null,
)

/**
 * \u6709\u8fd0\u884c\u8bb0\u5f55\u53ef\u770b\u7684\u90a3\u6b21\u8fd0\u884c\u3002\u901a\u77e5\u63d0\u9192\u90a3\u4e00\u8f6e([NoticeTurn])\u662f Orbit \u76f4\u63a5\u5199\u8fdb\u5bf9\u8bdd\u7684,\u6ca1\u8dd1\u8fc7\u4efb\u52a1,\u5b83\u7684\u7f16\u53f7\u53ea\u662f\u7528\u6765\u8ba4\u5b83\u7684:
 * \u754c\u9762\u4e0a\u300c\u67e5\u770b\u8fc7\u7a0b\u300d\u3001\u6765\u6e90\u3001\u91cd\u65b0\u5f00\u59cb\u90fd\u6309\u8fd9\u4e2a\u7ed9,\u90a3\u4e00\u8f6e\u5c31\u90fd\u6ca1\u6709(\u4e0d\u7136\u70b9\u8fdb\u53bb\u53ea\u4f1a\u8bf4\u300c\u8bb0\u5f55\u5df2\u8fc7\u671f\u300d)\u3002
 * \u8ba4\u8f6e\u6b21\u3001\u548c\u5b58\u4e0b\u7684\u90a3\u4efd\u5bf9\u4e0a([ChatViewModel] \u91cc\u6309 [Exchange.runId])\u7167\u65e7\u7528\u539f\u6765\u7684\u7f16\u53f7\u3002
 */
val Exchange.recordedRun: String? get() = runId?.takeUnless { it.startsWith(NoticeTurn.RUN_PREFIX) || it.startsWith(DeskChatOps.RUN_PREFIX) }

/**
 * \u8fd9\u4e00\u8f6e\u65b0\u6d3e\u51fa\u53bb\u7684\u4efb\u52a1\u3002\u524d\u53f0\u6c47\u62a5\u90a3\u4e00\u884c(\u6ca1\u6709\u7528\u6237\u7684\u8bdd)\u7684\u7b2c\u4e00\u4ef6\u662f\u88ab\u6c47\u62a5\u7684\u90a3\u4ef6([deskRef]),\u4e0d\u7b97\u65b0\u6d3e;
 * \u6c47\u62a5\u90a3\u4e00\u8f6e\u524d\u53f0\u987a\u624b\u53c8\u6d3e\u7684\u6392\u5728\u540e\u9762,\u7b97\u65b0\u6d3e\u3002\u300c\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4e8b\u300d\u6309\u5b83\u5217\u3002
 */
val Exchange.deskCards: List<String> get() = if (goal.isEmpty()) deskTasks.drop(1) else deskTasks

/** \u524d\u53f0\u6c47\u62a5\u90a3\u4e00\u884c\u6c47\u62a5\u7684\u662f\u54ea\u4ef6;\u4e0d\u662f\u6c47\u62a5\u4e3a null\u3002 */
val Exchange.deskRef: String? get() = if (goal.isEmpty()) deskTasks.firstOrNull() else null

/** \u524d\u53f0\u8fd9\u4e00\u884c\u753b\u4e0d\u753b\u5b57:\u8fd8\u5728\u60f3(\u4e09\u4e2a\u70b9)\u3001\u8bf4\u4e86\u8bdd\u3001\u6216\u6ca1\u56de\u6210\u90fd\u753b;\u529e\u597d\u4e86\u5374\u4e00\u53e5\u6ca1\u8bf4(\u53ea\u6d3e\u4e86\u5355)\u4e0d\u753b\u7a7a\u6c14\u6ce1\u3002 */
internal fun deskReplyShown(ex: Exchange): Boolean =
    ex.deskReply != null && (ex.status == ExchangeStatus.Working || ex.deskReply.isNotBlank() || ex.status is ExchangeStatus.Failed)

/** \u5728\u8dd1\u65f6\u7684\u4e00\u884c\u8fdb\u5c55:\u7b49\u4f60\u65f6\u8bf4\u7b49\u4ec0\u4e48;\u6a21\u578b\u8bf7\u6c42\u5728\u9014\u65f6\u53ea\u7ed9\u4e2d\u6027\u72b6\u6001;\u5426\u5219\u662f\u8fd9\u4e00\u6b65\u7684\u8bdd,\u6ca1\u6709\u5c31\u662f\u6700\u8fd1\u505a\u7684\u4e8b\u3002 */
fun liveLine(ex: Exchange): String? {
    when (ex.status) {
        is ExchangeStatus.NeedsTakeover -> return tr(R.string.takeover_title)
        is ExchangeStatus.NeedsInput -> return tr(R.string.chat_wait_answer)
        is ExchangeStatus.NeedsConfirmation -> return tr(R.string.chat_wait_approval)
        is ExchangeStatus.Queued -> return tr(R.string.chat_queued)
        else -> Unit
    }
    if (ex.waitingForModel) return tr(R.string.chat_working)
    return ex.line.ifEmpty { null } ?: ex.steps.lastOrNull()?.text
}

/** \u63d2\u8bdd\u4e0b\u9762\u90a3\u884c\u5c0f\u5b57;\u8fd8\u6ca1\u6709\u53bb\u5411\u65f6\u4e0d\u5199\u3002[paused] \u65f6\u4efb\u52a1\u6b63\u7b49\u7740\u7528\u6237\u5904\u7406,\u8bf4\u660e\u8fd9\u53e5\u8981\u7b49\u7ee7\u7eed\u540e\u624d\u751f\u6548\u3002 */
fun steerLabel(state: SteerState, paused: Boolean = false): String? = when (state) {
    SteerState.Pending, SteerState.Withdrawn -> null
    SteerState.Received -> tr(if (paused) R.string.steer_received_paused else R.string.steer_received)
    SteerState.Joined -> tr(R.string.steer_joined)
    SteerState.Next -> tr(R.string.steer_next)
    SteerState.Cancelled -> tr(R.string.steer_cancelled)
}

/**
 * \u63d2\u8bdd\u80fd\u4e0d\u80fd\u53d6\u56de\u7f16\u8f91\u3002\u60ac\u6d6e\u80f6\u56ca\u63d2\u7684\u5e26\u7740\u5c4f\u5e55\u3001\u6d4f\u89c8\u5668\u9875\u4e0a\u9009\u4e86\u5b57\u63d2\u7684\u5e26\u7740\u9875\u9762\u8bf4\u660e,\u53d6\u56de\u6765\u65f6\u8f93\u5165\u6846\u5f00\u5934\u662f
 * `[[screen:…]]` \u90a3\u4e00\u884c\u6216\u51e0\u884c\u9875\u9762\u8bf4\u660e\u539f\u6587,\u5220\u6389\u5c31\u4e22\u4e86\u5c4f\u5e55\u548c\u9875\u9762,\u6539\u574f\u5c31\u8ba4\u4e0d\u51fa\u9875\u9762,\u8fd9\u4e24\u79cd\u4e0d\u7ed9\u7f16\u8f91\u3002
 */
internal fun editableSteer(text: String): Boolean = !UserScreenMessage.has(text) && AttachedPage.parse(text).page == null

/**
 * \u9009\u597d\u3001\u7b49\u7740\u968f\u4e0b\u4e00\u53e5\u8bdd\u53d1\u51fa\u53bb\u7684\u9644\u4ef6:\u5185\u5bb9\u5730\u5740([uri])\u3001\u540d\u5b57\u548c\u5927\u5c0f;\u53d1\u9001\u65f6\u624d\u590d\u5236\u8fdb\u5bf9\u8bdd\u5de5\u4f5c\u533a\u3002
 * [photo] \u7684\u5728\u8f93\u5165\u6846\u4e0a\u65b9\u662f\u7f29\u7565\u56fe,\u5176\u4f59\u662f\u6587\u4ef6\u5c0f\u5361\u7247\u3002
 */
data class PendingAttachment(
    val uri: String,
    val name: String,
    val size: Long,
    val photo: Boolean = AttachmentMessage.isPhoto(name),
    val workspaceConversationId: String? = null,
    val workspacePath: String? = null,
)

enum class PipMode { Running, NeedsYou, Done }

/**
 * \u753b\u4e2d\u753b\u53ea\u653e\u753b\u9762:\u72b6\u6001\u53ea\u9760\u8fb9\u6846\u5149(\u7eff\u8272\u5728\u5e72\u6d3b\u3001\u6a59\u8272\u547c\u5438\u8981\u4f60\u5904\u7406),\u8981\u4f60\u505a\u7684\u4e8b\u5728\u5bf9\u8bdd\u5361\u7247\u91cc\u3002
 * [closed]:\u7528\u6237\u628a\u8fd9\u4e2a\u4efb\u52a1\u7684\u5c0f\u753b\u9762\u5173\u6389\u4e86,\u53ea\u5269\u53f3\u4e0b\u89d2\u4e00\u4e2a\u5c0f\u6309\u94ae(\u70b9\u5b83\u518d\u6253\u5f00;\u8981\u4f60\u5904\u7406\u65f6\u5b83\u53d8\u6a59\u8272)\u3002
 * \u5173\u6389\u53ea\u7ba1\u8fd9\u4e00\u4e2a\u4efb\u52a1,\u4e0b\u4e00\u4e2a\u4efb\u52a1\u7167\u5e38\u51fa\u5c0f\u753b\u9762\u3002
 */
data class PipUi(
    val visible: Boolean = false,
    val mode: PipMode = PipMode.Running,
    val expanded: Boolean = false,
    val closed: Boolean = false,
)

enum class ComposerMode {
    /** \u6ca1\u6709\u4efb\u52a1,\u53d1\u51fa\u53bb\u5c31\u662f\u65b0\u4efb\u52a1\u3002 */
    Idle,
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u76f4\u63a5\u5f00\u7684\u4efb\u52a1\u5728\u8dd1(\u5e26\u9644\u4ef6\u5f00\u7684,\u6216\u65e7\u5bf9\u8bdd\u91cc\u7684):\u6ca1\u6253\u5b57\u65f6\u7ed9\u505c\u6b62\u6309\u94ae;\u6253\u7684\u5b57\u7167\u6837\u4ea4\u7ed9\u524d\u53f0\u3002 */
    Busy,
    /** Agent \u5728\u7b49\u56de\u7b54,\u53d1\u51fa\u53bb\u5c31\u662f\u56de\u7b54\u3002 */
    Answer,
}

/** \u60ac\u6d6e\u80f6\u56ca\u91cc\u4efb\u52a1\u8fdb\u884c\u4e2d\u53d1\u8865\u5145\u6d88\u606f\u65f6,\u8fd9\u53e5\u8bdd\u4ea4\u7ed9\u8c01:\u5f53\u524d\u4efb\u52a1(\u4e0b\u4e00\u6b65\u5e26\u4e0a),\u8fd8\u662f\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4e0b\u4e00\u4ef6\u4efb\u52a1(\u804a\u5929\u9875\u8d70\u524d\u53f0,\u4e0d\u518d\u7528\u5b83)\u3002 */
enum class FollowUpMode { Steer, Queue }

data class ChatUi(
    val conversationId: String? = null,
    val exchanges: List<Exchange> = emptyList(),
    /** \u6240\u5c5e\u9879\u76ee\u5206\u7ec4 id;\u65b0\u5bf9\u8bdd\u8fd8\u6ca1\u53d1\u7b2c\u4e00\u53e5\u8bdd\u65f6\u53ea\u4fdd\u5b58\u5728\u8349\u7a3f/\u754c\u9762\u72b6\u6001,\u53d1\u9001\u9996\u6761\u6d88\u606f\u65f6\u5199\u5165\u65c1\u6587\u4ef6\u3002 */
    val projectId: String? = null,
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u4e0b\u4e00\u6b21\u4efb\u52a1\u4f7f\u7528\u7684\u4e3b\u6a21\u578b;\u672a\u53d1\u9996\u53e5\u65f6\u9009\u62e9\u53ea\u7559\u5728\u754c\u9762\u8fdb\u7a0b\u5185\u3002 */
    val mainModel: MainModelUi = MainModelUi(),
    /** \u4e0a\u6b21\u53d1\u9001\u88ab\u62e6\u4e0b\u65f6\u7f3a\u7684\u6761\u4ef6;\u4e3a\u7a7a\u8868\u793a\u6ca1\u88ab\u62e6\u3002 */
    val blocked: List<Problem>? = null,
    val pip: PipUi = PipUi(),
    val composer: ComposerMode = ComposerMode.Idle,
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u660e\u786e\u6392\u961f\u3001\u8fd8\u6ca1\u5f00\u59cb\u7684\u4e0b\u4e00\u4ef6(\u6309\u5148\u540e);\u5f00\u59cb\u6216\u53d6\u6d88\u540e\u4ece\u8fd9\u91cc\u62ff\u6389\u3002 */
    val queued: List<QueuedFollowUp> = emptyList(),
    /** \u8fd9\u6761\u4f1a\u8bdd\u524d\u53f0\u6d3e\u8fc7\u7684\u4efb\u52a1\u548c\u5404\u81ea\u9636\u6bb5(\u6309\u6d3e\u5355\u5148\u540e);\u5728\u529e\u7684\u663e\u793a\u5728\u8f93\u5165\u6846\u4e0a\u65b9\u7684\u300c\u5728\u529e\u300d\u6761\u91cc,\u6bcf\u4ef6\u5bf9\u5e94\u5bf9\u8bdd\u91cc\u7684\u4e00\u5f20\u5361\u7247\u3002 */
    val deskTasks: List<com.orbit.assistant.core.frontdesk.DeskTaskView> = emptyList(),
    val takeoverStage: Takeover.Stage = Takeover.Stage.None,
    /** \u6c99\u7bb1\u5c31\u7eea\u65f6\u8f93\u5165\u6846\u65c1\u624d\u6709\u9644\u4ef6\u6309\u94ae\u3002 */
    val attachEnabled: Boolean = false,
    val input: String = "",
    val attachments: List<PendingAttachment> = emptyList(),
    /** \u6b63\u5728\u628a\u9644\u4ef6\u590d\u5236\u8fdb\u5de5\u4f5c\u533a(\u53d1\u9001\u65f6)\u3002 */
    val importing: Boolean = false,
    /** \u6ca1\u6536\u4e0b\u7684\u9644\u4ef6(\u592a\u5927\u6216\u8bfb\u4e0d\u4e86);\u4e3a\u7a7a\u4e0d\u63d0\u793a\u3002 */
    val rejectedAttachments: List<AttachmentFailure> = emptyList(),
    /** \u8d85\u8fc7\u4e00\u6b21\u80fd\u5e26\u7684\u4e2a\u6570([AttachTray.LIMIT])\u6ca1\u52a0\u4e0a\u7684\u4e2a\u6570;\u4e3a 0 \u4e0d\u63d0\u793a\u3002 */
    val overLimit: Int = 0,
    /** \u7cfb\u7edf\u5206\u4eab\u521a\u9884\u586b\u5230\u65b0\u5bf9\u8bdd\u7684\u5185\u5bb9;\u53ea\u4f9b\u8f93\u5165\u6846\u5c55\u793a,\u4e0d\u4f1a\u89e6\u53d1\u4efb\u52a1\u3002 */
    val sharedDraft: SharedDraft? = null,
    /** \u5f53\u524d\u4f1a\u8bdd\u5df2\u6709\u8349\u7a3f\u65f6,\u540e\u53f0\u6536\u5230\u7684\u7cfb\u7edf\u5206\u4eab\u5148\u6302\u5728\u8fd9\u91cc,\u7b49\u7528\u6237\u786e\u8ba4\u66ff\u6362\u6216\u53d6\u6d88\u3002 */
    val pendingSharedDraft: SharedDraft? = null,
    /** \u8f93\u5165\u6846\u4e0a\u65b9\u8981\u968f\u4e0b\u4e00\u53e5\u8bdd\u53d1\u51fa\u53bb\u7684\u5f15\u7528(\u957f\u6309\u6d88\u606f\u9009\u300c\u5f15\u7528\u300d);\u6ca1\u6709\u4e3a null\u3002\u968f\u4f1a\u8bdd\u8349\u7a3f\u4fdd\u7559\u3002 */
    val quote: QuoteMessage.Quote? = null,
) {
    /** \u4efb\u52a1\u6b64\u523b\u6b63\u5728\u540e\u53f0\u7684\u865a\u62df\u5c4f\u4e0a\u64cd\u4f5c(\u8f93\u5165\u6846\u4e0a\u65b9\u90a3\u884c\u63d0\u793a):\u5f00\u8fc7\u5c4f\u3001\u5728\u5e72\u6d3b,\u4e0d\u5728\u7b49\u4f60\u6216\u7b49\u89e3\u9501\u3002 */
    val operatingPhone: Boolean
        get() = pip.visible && pip.mode == PipMode.Running && exchanges.lastOrNull()?.status == ExchangeStatus.Working
}

internal data class ComposerDraft(
    val input: String = "",
    val attachments: List<PendingAttachment> = emptyList(),
    val quote: QuoteMessage.Quote? = null,
    val sharedDraft: SharedDraft? = null,
    val importing: Boolean = false,
    val rejected: List<AttachmentFailure> = emptyList(),
    val overLimit: Int = 0,
    val projectId: String? = null,
) {
    val hasContent: Boolean get() = input.isNotEmpty() || attachments.isNotEmpty() || quote != null || importing || rejected.isNotEmpty()
    fun applyTo(ui: ChatUi) = ui.copy(input = input, attachments = attachments, quote = quote,
        sharedDraft = sharedDraft, importing = importing,
        rejectedAttachments = rejected, overLimit = overLimit, projectId = projectId ?: ui.projectId)
}

internal fun ChatUi.draft() = ComposerDraft(input, attachments, quote, sharedDraft,
    importing, rejectedAttachments, overLimit, projectId)

/**
 * \u6362\u5bf9\u8bdd\u65f6\u7edf\u4e00\u91cd\u5efa\u754c\u9762:\u4efb\u52a1\u548c\u8f93\u5165\u5185\u5bb9\u5c5e\u4e8e\u5404\u81ea\u5bf9\u8bdd,\u9644\u4ef6\u6309\u94ae\u80fd\u529b\u5c5e\u4e8e\u8bbe\u5907,\u4e0d\u968f\u5bf9\u8bdd\u91cd\u5efa\u4e22\u6389\u3002
 * \u6bcf\u6761\u5207\u6362\u8def\u5f84\u90fd\u4ece\u8fd9\u91cc\u8d70,\u518d\u6062\u590d\u76ee\u6807\u5bf9\u8bdd\u81ea\u5df1\u7684\u8349\u7a3f\u3002\u7cfb\u7edf\u5206\u4eab\u53ef\u4ee5\u663e\u5f0f\u586b\u5165\u5b83\u81ea\u5df1\u7684\u6587\u5b57\u548c\u9644\u4ef6\u3002
 */
internal fun ChatUi.rebuildForConversation(
    conversationId: String?,
    exchanges: List<Exchange> = emptyList(),
    takeoverStage: Takeover.Stage = Takeover.Stage.None,
    input: String = "",
    sharedDraft: SharedDraft? = null,
    attachments: List<PendingAttachment> = emptyList(),
    projectId: String? = null,
) = copy(
    conversationId = conversationId,
    exchanges = exchanges,
    projectId = projectId,
    blocked = null,
    pip = PipUi(),
    composer = ComposerMode.Idle,
    input = input,
    queued = emptyList(),
    deskTasks = emptyList(),
    takeoverStage = takeoverStage,
    attachments = attachments,
    importing = false,
    rejectedAttachments = emptyList(),
    overLimit = 0,
    sharedDraft = sharedDraft,
    pendingSharedDraft = null,
    quote = null,
)
