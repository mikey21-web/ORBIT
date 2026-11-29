package com.orbit.assistant.chat.ui
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.chat.BranchOrigin
import com.orbit.assistant.chat.RetryAttachmentResult
import com.orbit.assistant.chat.RetryAttachmentStatus
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.cap.sandbox.AttachmentFailureReason
import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.agent.QuoteMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.screen.user.UserScreenMessage

/** \u4ece\u67d0\u4e00\u8f6e\u5206\u652f\u3001\u4ece\u67d0\u4e00\u53e5\u91cd\u65b0\u95ee\u3002 */
internal class ChatBranchOps(private val vm: ChatViewModel, private val session: ChatSession) {
    private val _ui = session._ui
    private val deleted get() = vm.deleted
    private val deleting = session.deleting
    private val _branchCopy = session._branchCopy
    private val store = vm.store
    private val activeConversations = vm.activeConversations
    private val clock = vm.clock
    private val branchWorkspace = vm.branchWorkspace
    private val branchTitle = vm.branchTitle
    private val io = vm.io

    /** \u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u6b64\u523b\u5206\u4e0d\u4e86\u652f:\u8fd8\u6ca1\u5b58\u8fc7\u3001\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u3001\u5df2\u5220\u6216\u6b63\u5728\u5220\u3001\u8f93\u5165\u6846\u6b63\u5fd9\u3002 */
    private fun branchBlocked(): Boolean {
        val id = _ui.value.conversationId ?: return true
        return id in activeConversations.value || id in deleted.value || id in deleting || session.busy()
    }

    /** \u957f\u6309\u7684\u6d88\u606f [key] \u80fd\u300c\u4ece\u8fd9\u91cc\u5206\u652f\u300d\u65f6\u8fd4\u56de\u8f6e\u6b21;\u83dc\u5355\u636e\u6b64\u663e\u793a,[branchFrom] \u7528\u7684\u662f\u540c\u4e00\u4e2a\u5224\u65ad\u3002 */
    fun branchTurn(key: String): Int? = branchableTurn(_ui.value.exchanges, key, branchBlocked())

    /** \u957f\u6309\u7684\u6d88\u606f [key] \u80fd\u300c\u4ece\u8fd9\u91cc\u91cd\u65b0\u95ee\u300d\u65f6\u8fd4\u56de\u8f6e\u6b21;\u83dc\u5355\u636e\u6b64\u663e\u793a,[branchBefore] \u7528\u7684\u662f\u540c\u4e00\u4e2a\u5224\u65ad\u3002 */
    fun retryTurn(key: String): Int? = retryableTurn(_ui.value.exchanges, key, branchBlocked())

    /** \u6e05\u6389\u4e0a\u6b21\u5206\u652f\u590d\u5236\u5de5\u4f5c\u533a\u7684\u63d0\u793a\u3002 */
    fun clearBranchCopy() {
        _branchCopy.value = null
    }

    /**
     * \u4ece\u5f53\u524d\u5bf9\u8bdd\u7684\u7b2c [throughTurn] \u8f6e(0 \u8d77,\u542b\u8fd9\u4e00\u8f6e)\u5206\u652f:\u590d\u5236\u8f6e\u6b21\u548c\u6807\u9898/\u7f51\u9875\u6765\u6e90,\u518d\u590d\u5236\u5de5\u4f5c\u533a inbox/,\u6210\u529f\u540e\u5207\u5230\u65b0\u5bf9\u8bdd\u3002
     * \u8fd4\u56de\u65b0\u5bf9\u8bdd\u7f16\u53f7;[canBranchAt] \u4e0d\u6210\u7acb(\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u3001\u6b63\u5728\u5220\u3001\u8f93\u5165\u6846\u6b63\u5fd9\u3001\u8f6e\u6b21\u8d8a\u754c\u3001\u8fd9\u4e00\u8f6e\u8fd8\u6ca1\u7ed3\u675f)\u6216\u590d\u5236\u5931\u8d25\u65f6\u4e3a null\u3002
     * \u5de5\u4f5c\u533a\u590d\u5236\u7684\u7ed3\u679c(\u8d85\u8fc7\u4e0a\u9650\u7b49)\u653e\u5728 [branchCopy] \u91cc,\u4e0d\u5f53\u4f5c\u5931\u8d25\u3002
     */
    suspend fun branchFrom(throughTurn: Int): String? =
        branchInto(throughTurn, afterTurn = true, allowed = ::canBranchAt)

    /**
     * \u4ece\u5f53\u524d\u5bf9\u8bdd\u7684\u7b2c [turn] \u6761\u7528\u6237\u6d88\u606f\u300c\u91cd\u65b0\u95ee\u300d:\u590d\u5236\u8fd9\u4e00\u8f6e\u4e4b\u524d\u7684\u8f6e\u6b21,\u8fd4\u56de\u65b0\u5bf9\u8bdd\u7f16\u53f7\u548c\u8981\u9884\u586b\u7684\u6587\u5b57,\u4e0d\u81ea\u52a8\u53d1\u9001\u3002
     * \u539f\u6d88\u606f\u7684\u9644\u4ef6/\u5c4f\u5e55\u4e0d\u4f1a\u5e26\u8fdb\u8f93\u5165\u6846,\u7528 [BranchRetry.needsReattach] \u544a\u8bc9\u754c\u9762\u63d0\u793a\u91cd\u65b0\u6dfb\u52a0\u3002
     * [canRetryAt] \u4e0d\u6210\u7acb(\u540c [branchFrom],\u53e6\u52a0\u8fd9\u4e00\u8f6e\u7528\u6237\u7684\u8bdd\u662f\u7a7a\u7684)\u6216\u590d\u5236\u5931\u8d25\u65f6\u4e3a null\u3002
     */
    suspend fun branchBefore(turn: Int): BranchRetry? {
        val exchanges = _ui.value.exchanges
        val raw = exchanges.getOrNull(turn)?.goal.orEmpty()
        fun attachmentPaths(text: String) = AttachmentLines.parse(QuoteMessage.words(AttachedPage.words(text))).files.map { it.first }
        val paths = attachmentPaths(raw).distinct()
        val historyPaths = exchanges.take(turn.coerceAtLeast(0)).flatMap { attachmentPaths(it.goal) }.filterNot { it in paths }.distinct()
        var copied = emptyList<RetryAttachmentResult>()
        val targetId = branchInto(turn, afterTurn = false, allowed = ::canRetryAt, retryPaths = paths + historyPaths) { copied = it } ?: return null
        val restored = copied.take(paths.size).filter { it.status == RetryAttachmentStatus.COPIED && it.sizeBytes != null }
        val attachments = restored.map {
            PendingAttachment("workspace:$targetId:${it.path}", it.path.substringAfterLast('/'), it.sizeBytes!!,
                workspaceConversationId = targetId, workspacePath = it.path)
        }
        val (accepted, _) = AttachTray.add(emptyList(), attachments)
        val failures = copied.filter { it.status != RetryAttachmentStatus.COPIED || it.sizeBytes == null } +
            restored.drop(accepted.size).map { it.copy(status = RetryAttachmentStatus.OVER_LIMIT) }
        val prefill = retryText(raw)
        session.updateDraft(targetId) {
            it.copy(input = prefill, attachments = accepted,
                rejected = if (_ui.value.conversationId == targetId) emptyList() else failures.map { failure ->
                    AttachmentFailure(failure.path.substringAfterLast('/'), AttachmentFailureReason.IO_ERROR)
                })
        }
        val screen = UserScreenMessage.parse(AttachmentMessage.parse(QuoteMessage.words(AttachedPage.words(raw))).words).hasScreen
        return BranchRetry(targetId, prefill, screen || failures.isNotEmpty(), failures, screenNeedsReattach = screen)
    }

    /**
     * [branchFrom] \u548c [branchBefore] \u5171\u7528:[allowed] \u6210\u7acb\u65f6\u65b0\u5efa\u5bf9\u8bdd,\u590d\u5236\u5230\u7b2c [turn] \u8f6e([afterTurn] \u65f6\u542b\u8fd9\u4e00\u8f6e,\u5426\u5219\u53ea\u5230\u5b83\u4e4b\u524d)\u3001
     * \u6807\u9898\u52a0\u540e\u7f00\u3001\u5199\u5206\u652f\u6765\u6e90,\u518d\u590d\u5236\u5de5\u4f5c\u533a inbox/,\u7136\u540e\u5207\u5230\u65b0\u5bf9\u8bdd\u3002\u8fd4\u56de\u65b0\u5bf9\u8bdd\u7f16\u53f7;\u4e0d\u5141\u8bb8\u6216\u590d\u5236\u5931\u8d25\u4e3a null,\u4e0d\u5207\u8d70\u3002
     */
    private suspend fun branchInto(
        turn: Int, afterTurn: Boolean, allowed: (List<Exchange>, Int, Boolean) -> Boolean,
        retryPaths: List<String>? = null, onRetryCopied: (List<RetryAttachmentResult>) -> Unit = {},
    ): String? {
        session.refreshParallel()
        _branchCopy.value = null
        val ui = _ui.value
        val sourceId = ui.conversationId ?: return null
        if (!allowed(ui.exchanges, turn, branchBlocked())) return null
        val targetId = store.newConversation()
        val base = withContext(io) { store.title(sourceId) }?.takeIf { it.isNotBlank() }
            ?: ChatCopy.title(ui.exchanges).ifBlank { tr(R.string.chat_new) }
        val origin = BranchOrigin(sourceId, turn, afterTurn, at = clock())
        val created = withContext(io) {
            if (afterTurn) store.branch(sourceId, targetId, turn, branchTitle(base), origin)
            else store.branchBefore(sourceId, targetId, turn, branchTitle(base), origin)
        }
        if (!created) return null
        if (!retryPaths.isNullOrEmpty()) {
            val failed = retryPaths.map { RetryAttachmentResult(it, RetryAttachmentStatus.FAILED) }
            val results = try {
                branchWorkspace?.copyInboxForRetry(sourceId, targetId, retryPaths) ?: failed
            } catch (e: CancellationException) { throw e } catch (e: Exception) { failed }
            onRetryCopied(if (results.map { it.path } == retryPaths) results else failed)
        } else {
            _branchCopy.value = try { branchWorkspace?.copyInbox(sourceId, targetId) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        }
        if (_ui.value.conversationId == sourceId && !branchBlocked()) vm.chats.openConversation(targetId)
        return targetId
    }
}
