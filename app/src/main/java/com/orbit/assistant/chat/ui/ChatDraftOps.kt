package com.orbit.assistant.chat.ui
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.chat.ConversationSummary
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.chat.SharedDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import com.orbit.assistant.chat.ui.ChatReduce.state

/** \u8f93\u5165\u6846\u8349\u7a3f\u4e0e\u7cfb\u7edf\u5206\u4eab\u8fdb\u6765\u7684\u8349\u7a3f\u3002 */
internal class ChatDraftOps(private val vm: ChatViewModel, private val session: ChatSession) {
    private val _ui = session._ui
    private val drafts = session.drafts
    private var draftStateChanged by session::draftStateChanged
    private var sharedDraftSerial by session::sharedDraftSerial
    private val draftConversations get() = vm.draftConversations
    private var liveIndex by session::liveIndex
    private var lingerJob by session::lingerJob
    private var pendingStart by session::pendingStart
    private var screenSeen by session::screenSeen
    private var pipClosed by session::pipClosed
    private val store = vm.store
    private val sharedDrafts = vm.sharedDrafts

    fun withDrafts(history: List<ConversationSummary>): List<ConversationSummary> =
        draftConversations.value.filter { draft -> history.none { it.id == draft.id } }.map {
            it.copy(title = store.title(it.id) ?: it.title, pinnedAt = store.pinnedAt(it.id),
                page = store.pageOrigin(it.id), branchOf = store.branchOrigin(it.id), archivedAt = store.archivedAt(it.id),
                restoredAt = store.restoredAt(it.id), projectId = store.projectId(it.id) ?: it.projectId)
        } + history

    fun input(text: String) {
        if (text == _ui.value.input) return
        val id = session.draftConversation()
        val currentShared = _ui.value.sharedDraft
        val updatedShared = currentShared?.copy(text = text)?.takeIf { it.text.isNotBlank() || it.attachments.isNotEmpty() }
        if (currentShared != null) {
            if (updatedShared == null) sharedDrafts?.clear(id)
            else sharedDrafts?.save(updatedShared)
        }
        _ui.update { it.copy(input = text, sharedDraft = updatedShared) }
    }

    /** \u548c\u539f\u8f93\u5165\u6846\u4e00\u6837\u901a\u8fc7 Android saved state \u6062\u590d\u6587\u5b57;\u9644\u4ef6\u6388\u6743\u4ecd\u53ea\u5728\u5f53\u524d\u8fdb\u7a0b\u4fdd\u7559\u3002 */
    internal fun saveDraftTexts(): List<String> {
        val ui = _ui.value
        val texts = drafts.value.mapValues { it.value.input } + listOfNotNull(ui.conversationId?.let { it to ui.input }).toMap()
        return listOf(ui.conversationId.orEmpty()) + texts.flatMap { (id, text) -> listOf(id, text) }
    }

    internal fun restoreDraftTexts(saved: List<String>) {
        // Activity \u91cd\u5efa\u65f6\u8fdb\u7a0b\u91cc\u7684\u72b6\u6001\u66f4\u65b0\u5f97\u66f4\u8fd1,\u4e0d\u62ff\u65e7\u5feb\u7167\u76d6\u56de\u53bb\u3002
        if (draftStateChanged || saved.isEmpty()) return
        draftStateChanged = true
        saved.drop(1).chunked(2).filter { it.size == 2 }.forEach { (id, text) ->
            session.updateDraft(id) { it.copy(input = text) }
        }
        val id = saved.first().takeIf { it.isNotEmpty() } ?: return
        if (_ui.value.conversationId == null) {
            _ui.value = session.restoreDraft(_ui.value.copy(conversationId = id, exchanges = session.saved(id)))
            session.markCurrent(CurrentChat.Open(id))
        }
    }

    /**
     * \u7cfb\u7edf\u5206\u4eab\u8fdb\u5165\u5bf9\u8bdd\u8349\u7a3f:\u53ea\u9884\u586b\u8f93\u5165\u6846/\u9644\u4ef6,\u5206\u4eab\u5185\u5bb9\u672c\u8eab\u7edd\u4e0d\u542f\u52a8\u4efb\u52a1\u3002
     * - [inCurrentConversation] \u4e3a false(\u754c\u9762\u672a\u5728\u540e\u53f0\u5b58\u6d3b\u65f6\u7684\u51b7\u542f\u52a8\u5206\u4eab):\u8fdb\u5165\u5168\u65b0\u7684\u5bf9\u8bdd\u8349\u7a3f,\u65e7\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u539f\u5730\u4fdd\u7559\u3002
     * - [inCurrentConversation] \u4e3a true(\u754c\u9762\u5df2\u5728\u540e\u53f0\u5b58\u6d3b):\u653e\u5165\u5f53\u524d\u5df2\u6253\u5f00\u7684\u4f1a\u8bdd;\u82e5\u5f53\u524d\u4f1a\u8bdd\u5df2\u6709\u8349\u7a3f\u5219\u6302\u5165 [ChatUi.pendingSharedDraft],
     *   \u7531\u754c\u9762\u5f39\u7a97\u8ba9\u7528\u6237\u9009\u62e9\u300c\u66ff\u6362\u300d\u6216\u300c\u53d6\u6d88\u300d\u3002
     */
    fun openSharedDraft(
        prepared: SharedDraft,
        inCurrentConversation: Boolean = false,
        rejected: List<AttachmentFailure> = emptyList(),
        overLimit: Int = 0,
    ): Boolean {
        val drafts = sharedDrafts ?: return false
        session.refreshParallel()
        if (inCurrentConversation) {
            val hasUnsentDraft = !_ui.value.importing && _ui.value.draft().hasContent
            if (!hasUnsentDraft) return applySharedDraftToCurrent(prepared, rejected, overLimit)
            val id = session.draftConversation()
            val pending = prepared.copy(conversationId = id)
            // Replacing the pending draft and cleaning up its old attachments happen after the new draft is saved.
            if ((pending.attachments.isNotEmpty() && session.sharedAttachments(pending).size != pending.attachments.size) || !drafts.savePending(pending)) {
                drafts.discard(pending.attachments)
                return false
            }
            session.pendingSharedFailures = rejected
            session.pendingSharedOverLimit = overLimit
            _ui.update { it.copy(pendingSharedDraft = pending) }
            return true
        }
        if (pendingStart?.isActive == true &&
            (_ui.value.conversationId == null || _ui.value.exchanges.getOrNull(liveIndex) == null)
        ) {
            drafts.discard(prepared.attachments)
            return false
        }
        val id = store.newConversation()
        val (draft, attachments) = persistSharedDraft(id, prepared) ?: return false
        cancelPendingSharedDraft()
        session.keepDraft()
        val previous = _ui.value
        if (previous.conversationId == null) vm.bindPendingMainModel(id)
        if (previous.conversationId != id) vm.live.parkLive()
        // \u539f\u4efb\u52a1\u8fd8\u5728\u7b49\u670d\u52a1\u6536\u5c3e\u65f6,\u76f4\u63a5\u6309\u670d\u52a1\u65e2\u6709\u7684\u6392\u961f\u80fd\u529b\u4ea4\u8fc7\u53bb;\u5b83\u7684\u5f00\u59cb\u548c\u63d2\u8bdd\u4e0d\u80fd\u8ddf\u7740\u65b0\u8349\u7a3f\u8d70\u3002
        vm.sending.handOffPendingStart()
        lingerJob?.cancel()
        liveIndex = -1
        screenSeen = false
        pipClosed = false
        _ui.update {
            it.rebuildForConversation(
                conversationId = id,
                sharedDraft = draft,
                input = draft.text,
                attachments = attachments,
            ).copy(rejectedAttachments = rejected, overLimit = overLimit)
        }
        vm.refreshMainModel()
        session.markCurrent(CurrentChat.Open(id))
        return true
    }

    /** \u7528\u6237\u5728\u66ff\u6362\u8349\u7a3f\u5f39\u7a97\u91cc\u70b9\u4e86\u300c\u66ff\u6362\u300d:\u7528\u5f85\u786e\u8ba4\u7684\u5206\u4eab\u5185\u5bb9\u8986\u76d6\u5f53\u524d\u4f1a\u8bdd\u8349\u7a3f\u3002 */
    fun confirmPendingSharedDraft(): Boolean {
        val pending = _ui.value.pendingSharedDraft ?: return false
        val failures = session.pendingSharedFailures
        val overLimit = session.pendingSharedOverLimit
        return applySharedDraftToCurrent(pending, failures, overLimit)
    }

    /** \u7528\u6237\u5728\u66ff\u6362\u8349\u7a3f\u5f39\u7a97\u91cc\u70b9\u4e86\u300c\u53d6\u6d88\u300d\u6216\u5173\u95ed\u5f39\u7a97:\u4fdd\u7559\u539f\u8349\u7a3f,\u6e05\u6389\u8fd9\u6b21\u5206\u4eab\u7684\u4e34\u65f6\u9644\u4ef6\u526f\u672c\u3002 */
    fun cancelPendingSharedDraft() {
        val pending = _ui.value.pendingSharedDraft
        session.pendingSharedFailures = emptyList()
        session.pendingSharedOverLimit = 0
        if (pending != null) {
            _ui.update { if (it.pendingSharedDraft == pending) it.copy(pendingSharedDraft = null) else it }
        }
        sharedDrafts?.clearPending()
        if (pending != null) sharedDrafts?.discard(pending.attachments)
    }

    private fun applySharedDraftToCurrent(
        prepared: SharedDraft,
        rejected: List<AttachmentFailure>,
        overLimit: Int,
    ): Boolean {
        val id = _ui.value.conversationId ?: store.newConversation()
        val (draft, attachments) = persistSharedDraft(id, prepared) ?: return false
        vm.bindPendingMainModel(id)
        cancelPendingSharedDraft()
        draftStateChanged = true
        sharedDraftSerial++
        _ui.update {
            it.copy(
                conversationId = id,
                input = draft.text,
                attachments = attachments,
                sharedDraft = draft,
                quote = null,
                rejectedAttachments = rejected,
                overLimit = overLimit,
                pendingSharedDraft = null,
            )
        }
        vm.refreshMainModel()
        session.releaseUnusedLibraryCopies()
        session.markCurrent(CurrentChat.Open(id))
        return true
    }

    private fun persistSharedDraft(id: String, prepared: SharedDraft): Pair<SharedDraft, List<PendingAttachment>>? {
        val drafts = sharedDrafts ?: return null
        val draft = prepared.copy(conversationId = id)
        val attachments = session.sharedAttachments(draft)
        if ((draft.attachments.isNotEmpty() && attachments.size != draft.attachments.size) || !drafts.save(draft)) {
            drafts.discard(draft.attachments)
            return null
        }
        return draft to attachments
    }

    fun discardSharedDraft(target: SharedDraft? = _ui.value.sharedDraft) {
        val draft = target ?: return
        val isCurrent = _ui.value.sharedDraft == draft || drafts.value[draft.conversationId]?.sharedDraft == draft
        if (!isCurrent) return
        val sharedUris = draft.attachments.mapNotNull(session::attachmentUri).toSet()
        sharedDrafts?.clear(draft.conversationId)
        _ui.update { current ->
            if (current.sharedDraft == draft) current.copy(
                sharedDraft = null,
                // \u79c1\u6709\u5206\u4eab\u9644\u4ef6\u968f\u8349\u7a3f\u4e00\u8d77\u5220\u6389;\u666e\u901a\u5f85\u53d1\u9644\u4ef6\u4ecd\u5c5e\u4e8e\u5168\u5c40\u8f93\u5165\u6846\u3002
                attachments = current.attachments.filterNot { it.uri in sharedUris },
            ) else current
        }
        drafts.update { saved ->
            val existing = saved[draft.conversationId]
            if (existing?.sharedDraft != draft) saved
            else {
                val next = existing.copy(sharedDraft = null, attachments = existing.attachments.filterNot { it.uri in sharedUris })
                if (next.hasContent) saved + (draft.conversationId to next) else saved - draft.conversationId
            }
        }
    }
}
