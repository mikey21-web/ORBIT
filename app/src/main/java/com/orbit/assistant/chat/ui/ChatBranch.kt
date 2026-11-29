package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.screen.user.UserScreenMessage

/**
 * \u7b2c [turn] \u8f6e(0 \u8d77)\u6b64\u523b\u80fd\u4e0d\u80fd\u4f5c\u4e3a\u5206\u652f\u70b9:\u8f6e\u6b21\u5728\u8303\u56f4\u5185\u3001\u8fd9\u4e00\u8f6e\u5df2\u7ecf\u7ed3\u675f\u3001\u5bf9\u8bdd\u6ca1\u6709\u88ab\u6321\u4f4f([blocked]:\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u3001
 * \u6b63\u5728\u5220\u3001\u8f93\u5165\u6846\u6b63\u5fd9\u7b49,\u7531\u8c03\u7528\u65b9\u7b97\u597d)\u3002\u83dc\u5355\u663e\u4e0d\u663e\u793a\u300c\u4ece\u8fd9\u91cc\u5206\u652f\u300d\u548c\u70b9\u4e86\u4e4b\u540e\u505a\u4e0d\u505a,\u90fd\u53ea\u770b\u5b83\u3002
 */
internal fun canBranchAt(exchanges: List<Exchange>, turn: Int, blocked: Boolean): Boolean =
    !blocked && turn in exchanges.indices && exchanges[turn].status.branchable

/** \u7b2c [turn] \u8f6e\u6b64\u523b\u80fd\u4e0d\u80fd\u300c\u4ece\u8fd9\u91cc\u91cd\u65b0\u95ee\u300d:\u80fd\u5206\u652f([canBranchAt]),\u800c\u4e14\u8fd9\u4e00\u8f6e\u7528\u6237\u8bf4\u7684\u8bdd\u4e0d\u662f\u7a7a\u7684\u3002\u83dc\u5355\u548c\u52a8\u4f5c\u90fd\u53ea\u770b\u5b83\u3002 */
internal fun canRetryAt(exchanges: List<Exchange>, turn: Int, blocked: Boolean): Boolean =
    canBranchAt(exchanges, turn, blocked) && exchanges[turn].goal.isNotBlank()

/** \u6d88\u606f\u952e `<prefix><\u8f6e\u6b21>` \u91cc\u7684\u8f6e\u6b21;\u4e0d\u662f\u8fd9\u4e00\u7c7b\u6d88\u606f\u65f6\u4e3a null\u3002 */
private fun turnOf(key: String, prefix: String): Int? =
    if (key.startsWith(prefix)) key.removePrefix(prefix).toIntOrNull() else null

/**
 * \u957f\u6309\u7684\u8fd9\u6761\u6d88\u606f\u80fd\u4e0d\u80fd\u4f5c\u4e3a\u5206\u652f\u70b9:\u53ea\u6709 Orbit \u7684\u56de\u7b54(`r<\u8f6e\u6b21>`)\u4e14 [canBranchAt] \u6210\u7acb\u65f6\u8fd4\u56de\u8f6e\u6b21,\u5426\u5219 null\u3002
 * \u7528\u6237\u7684\u8bdd\u3001\u63d2\u8bdd\u3001\u72b6\u6001\u5361\u3001\u8fc7\u7a0b\u884c\u90fd\u4e0d\u7b97\u3002
 */
internal fun branchableTurn(exchanges: List<Exchange>, key: String, blocked: Boolean): Int? =
    turnOf(key, "r")?.takeIf { canBranchAt(exchanges, it, blocked) }

/** \u8fd9\u4e00\u8f6e\u5df2\u7ecf\u7ed3\u675f(\u6210\u529f\u3001\u5931\u8d25\u3001\u88ab\u505c\u6b62\u90fd\u7b97);\u5728\u8dd1\u3001\u7b49\u4f60\u5904\u7406\u3001\u6392\u961f\u7684\u4e0d\u7b97\u3002 */
internal val ExchangeStatus.branchable: Boolean
    get() = when (this) {
        is ExchangeStatus.Done, is ExchangeStatus.Failed, is ExchangeStatus.Cancelled -> true
        else -> false
    }

/** \u300c\u4ece\u8fd9\u91cc\u91cd\u65b0\u95ee\u300d\u7684\u7ed3\u679c:\u65b0\u5bf9\u8bdd\u7f16\u53f7\u3001\u9884\u586b\u7684\u6587\u5b57\u3001\u539f\u6d88\u606f\u662f\u5426\u5e26\u4e86\u8981\u91cd\u65b0\u6dfb\u52a0\u7684\u9644\u4ef6/\u5c4f\u5e55\u3002 */
data class BranchRetry(
    val conversationId: String,
    val prefill: String,
    val needsReattach: Boolean,
    val failures: List<com.orbit.assistant.chat.RetryAttachmentResult> = emptyList(),
    val screenNeedsReattach: Boolean = false,
)

/**
 * \u957f\u6309\u7684\u662f\u54ea\u6761\u7528\u6237\u81ea\u5df1\u7684\u8bdd\u80fd\u300c\u4ece\u8fd9\u91cc\u91cd\u65b0\u95ee\u300d:`u<\u8f6e\u6b21>` \u4e14 [canRetryAt] \u6210\u7acb\u65f6\u8fd4\u56de\u8f6e\u6b21,\u5426\u5219 null\u3002
 * \u63d2\u8bdd(`m…`)\u3001\u56de\u7b54\u3001\u72b6\u6001\u5361\u90fd\u4e0d\u7b97\u3002
 */
internal fun retryableTurn(exchanges: List<Exchange>, key: String, blocked: Boolean): Int? =
    turnOf(key, "u")?.takeIf { canRetryAt(exchanges, it, blocked) }

/** \u539f\u6765\u90a3\u53e5\u8bdd\u91cc\u80fd\u91cd\u65b0\u95ee\u7684\u6587\u5b57:\u53bb\u6389\u7f51\u9875\u8bf4\u660e\u3001\u5f15\u7528\u3001\u9644\u4ef6\u884c\u548c\u5c4f\u5e55\u884c;\u53ea\u53d1\u4e86\u9644\u4ef6/\u5c4f\u5e55\u65f6\u4e3a\u7a7a\u3002 */
internal fun retryText(raw: String): String =
    UserScreenMessage.parse(AttachmentMessage.parse(QuoteMessage.words(AttachedPage.words(raw))).words).words.trim()

/** \u539f\u8bdd\u5e26\u4e86\u9644\u4ef6\u6216\u5c4f\u5e55:\u91cd\u65b0\u95ee\u65f6\u4e0d\u4f1a\u81ea\u52a8\u5e26\u4e0a,\u754c\u9762\u636e\u6b64\u63d0\u793a\u91cd\u65b0\u6dfb\u52a0\u3002 */
internal fun needsReattach(raw: String): Boolean {
    val attached = AttachmentMessage.parse(QuoteMessage.words(AttachedPage.words(raw)))
    return attached.hasAttachments || UserScreenMessage.parse(attached.words).hasScreen
}
