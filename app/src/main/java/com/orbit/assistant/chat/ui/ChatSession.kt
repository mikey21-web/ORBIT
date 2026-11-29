package com.orbit.assistant.chat.ui
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.chat.BranchCopyResult
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.chat.DeleteBatch
import com.orbit.assistant.chat.SharedDraft
import com.orbit.assistant.chat.SharedDraftAttachment
import com.orbit.assistant.memory.RunNotes
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import com.orbit.assistant.chat.ui.ChatReduce.fromTurn
import com.orbit.assistant.files.ui.LibraryFileHandle

/** \u5171\u7528\u72b6\u6001:\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u754c\u9762\u72b6\u6001\u3001\u5404\u5bf9\u8bdd\u8349\u7a3f\u3001\u5728\u8ddf\u7684\u4efb\u52a1\u3001\u5220\u9664\u4e2d\u7684\u5bf9\u8bdd,\u4ee5\u53ca\u5404\u5757\u90fd\u8981\u7528\u7684\u8349\u7a3f\u4e0e\u5bf9\u8bdd\u5c0f\u5de5\u5177\u3002 */
internal class ChatSession(private val vm: ChatViewModel) {
    private val store = vm.store
    private val parallelFlag = vm.parallelFlag
    private val shownTask = vm.shownTask
    private val activeConversations = vm.activeConversations
    private val runNotes = vm.runNotes
    private val summarizing = vm.summarizing
    private val sharedDrafts = vm.sharedDrafts
    private val sharedDraftUri = vm.sharedDraftUri
    private val projectStore = vm.projectStore
    private val workspaceResolver = vm.workspaceResolver

    /** \u5df2\u7ecf\u81ea\u52a8\u6717\u8bfb\u8fc7\u7684\u90a3\u6761\u56de\u7b54;\u540c\u4e00\u6761\u4e0d\u91cd\u590d\u8bfb\u3002 */
    var autoReadKey: String? = null
    val _ui = MutableStateFlow(ChatUi())

    /** \u4ece\u641c\u7d22\u6216\u6587\u4ef6\u5e93\u8fc7\u6765\u7684\u4e00\u6b21\u6027\u8df3\u8f6c;\u804a\u5929\u9875\u6eda\u5230\u76ee\u6807\u540e\u6e05\u6389\u3002 */
    val _jump = MutableStateFlow<ChatJump?>(null)
    var jumpSerial = 0L
    val drafts = MutableStateFlow<Map<String, ComposerDraft>>(emptyMap())
    var draftStateChanged = false
    val libraryCopies = mutableMapOf<String, () -> Unit>()
    val librarySources = mutableMapOf<String, LibraryFileHandle>()
    val libraryImports = mutableMapOf<String, Int>()
    val deviceImports = mutableMapOf<String, kotlinx.coroutines.Job>()

    /** \u53ea\u56de\u6536\u672c\u8fdb\u7a0b\u767b\u8bb0\u7684\u526f\u672c\uff1b\u5bfc\u5165\u4e2d\u6216\u4efb\u4f55\u8349\u7a3f\u5f15\u7528\u4e2d\u7684 URI \u7ee7\u7eed\u4fdd\u7559\u3002 */
    fun releaseUnusedLibraryCopies() {
        val referenced = _ui.value.attachments.map { it.uri }.toSet() +
            drafts.value.values.flatMap { it.attachments.map(PendingAttachment::uri) } + libraryImports.keys
        val unused = libraryCopies.keys.filter { it !in referenced }
        unused.forEach { uri ->
            librarySources.remove(uri)
            libraryCopies.remove(uri)?.let { runCatching { it() } }
        }
    }

    /** \u6bcf\u6b21\u6709\u5206\u4eab\u653e\u8fdb\u5f53\u524d\u4f1a\u8bdd\u5c31\u52a0\u4e00;\u5f02\u6b65\u64cd\u4f5c\u9760\u5b83\u5206\u8fa8\u8349\u7a3f\u662f\u88ab\u65b0\u5206\u4eab\u6362\u6389\u4e86,\u8fd8\u662f\u7528\u6237\u53ea\u6539\u4e86\u6587\u5b57\u3002 */
    var sharedDraftSerial = 0L
    var pendingSharedFailures: List<AttachmentFailure> = emptyList()
    var pendingSharedOverLimit: Int = 0

    fun draftConversation(): String {
        draftStateChanged = true
        return _ui.value.conversationId ?: store.newConversation().also { id ->
            workspaceResolver?.setDraftProject(id, _ui.value.projectId)
            vm.bindPendingMainModel(id)
            _ui.update { it.copy(conversationId = id) }
            markCurrent(CurrentChat.Open(id))
        }
    }

    fun keepDraft() {
        draftStateChanged = true
        val ui = _ui.value
        val id = ui.conversationId ?: return
        val shared = ui.sharedDraft?.copy(text = ui.input)?.takeIf { it.text.isNotBlank() || it.attachments.isNotEmpty() }
        if (ui.sharedDraft != null) {
            if (shared == null) sharedDrafts?.clear(id)
            else sharedDrafts?.save(shared)
        }
        val draft = ui.draft().copy(sharedDraft = shared)
        drafts.update { if (draft.hasContent) it + (id to draft) else it - id }
    }

    fun restoreDraft(ui: ChatUi): ChatUi {
        val id = ui.conversationId ?: return ui
        val draft = drafts.value[id] ?: return ui
        drafts.update { it - id }
        return draft.applyTo(ui)
    }

    fun updateDraft(id: String, change: (ComposerDraft) -> ComposerDraft) {
        if (id in _deleted.value) return
        if (_ui.value.conversationId == id) _ui.update { change(it.draft()).applyTo(it) }
        else drafts.update { saved ->
            val draft = change(saved[id] ?: ComposerDraft())
            if (draft.hasContent) saved + (id to draft) else saved - id
        }
    }

    /** \u5220\u6389\u4e86(\u6216\u6b63\u5728\u5220)\u7684\u5bf9\u8bdd:\u4fa7\u680f\u5f53\u573a\u4e0d\u518d\u5217\u51fa,\u4e0d\u7b49\u5220\u5b8c\u3002 */
    val _deleted = MutableStateFlow<Set<String>>(emptySet())

    /** \u8fd8\u6ca1\u5220\u5b8c\u7684\u3002 */
    val deleting = mutableSetOf<String>()

    /** \u6700\u8fd1\u4e00\u6b21\u5206\u652f\u590d\u5236\u5de5\u4f5c\u533a\u7684\u7ed3\u679c(\u8d85\u8fc7\u4e0a\u9650\u3001\u76ee\u6807\u5df2\u6709 inbox \u7b49);\u754c\u9762\u63d0\u793a\u5b8c\u8c03 [clearBranchCopy]\u3002 */
    val _branchCopy = MutableStateFlow<BranchCopyResult?>(null)
    val parked = mutableMapOf<String, Parked>()
    val parkedJobs = mutableMapOf<String, Job>()

    /** \u5f00\u5173\u5728\u6ca1\u6709\u4efb\u52a1\u65f6\u91cd\u8bfb,\u5f00\u59cb\u4efb\u52a1\u3001\u6362\u5bf9\u8bdd\u65f6\u4e5f\u91cd\u8bfb([refreshParallel]):\u8fd9\u91cc\u5728\u8ddf\u7684\u4efb\u52a1\u4e2d\u9014\u6539\u5f00\u5173\u4e0d\u6539\u8fd9\u4e00\u8f6e\u7684\u884c\u4e3a\u3002 */
    var parallelOn = parallelFlag()

    fun parallel(): Boolean {
        if (liveIndex < 0 && activeConversations.value.isEmpty()) parallelOn = parallelFlag()
        return parallelOn
    }

    /**
     * \u5f00\u59cb\u4efb\u52a1\u3001\u6362\u5bf9\u8bdd\u65f6\u91cd\u8bfb\u5f00\u5173(\u8fd9\u4e2a\u754c\u9762\u6ca1\u5728\u8ddf\u4efb\u52a1\u65f6):\u8bbe\u7f6e\u91cc\u521a\u6539\u7684\u5f00\u5173\u4e0d\u7528\u91cd\u5efa\u754c\u9762\u5c31\u751f\u6548,
     * \u548c\u670d\u52a1\u6bcf\u6b21\u5f00\u59cb\u4efb\u52a1\u65f6\u91cd\u8bfb\u4e00\u81f4\u3002\u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1\u7167\u65e7\u8dd1,\u5b83\u4eec\u5728\u670d\u52a1\u91cc\u6309\u5404\u81ea\u5f00\u59cb\u65f6\u7684\u5f00\u5173\u3002
     */
    fun refreshParallel() {
        if (liveIndex < 0) parallelOn = parallelFlag()
    }

    /** \u6b63\u5728\u8ddf\u8e2a\u7684\u4efb\u52a1\u5728 exchanges \u91cc\u7684\u4f4d\u7f6e;-1 \u8868\u793a\u6ca1\u6709\u3002 */
    var liveIndex = -1
    var lingerJob: Job? = null

    /** \u6392\u5728\u670d\u52a1\u6536\u5c3e\u540e\u9762\u3001\u8fd8\u6ca1\u4ea4\u7ed9\u670d\u52a1\u7684\u5f00\u59cb;\u5728\u8fd9\u671f\u95f4\u70b9\u505c\u6b62\u5c31\u76f4\u63a5\u4f5c\u5e9f\u5b83\u3002 */
    var pendingStart: Job? = null

    /** \u6b63\u5728\u8ddf\u8e2a\u7684\u4efb\u52a1\u5f00\u8fc7\u5c4f;\u4e00\u65e6\u5f00\u8fc7,\u5230\u4efb\u52a1\u7ed3\u675f(\u542b\u5b8c\u6210\u540e\u505c\u7559\u7684\u90a3\u51e0\u79d2)\u90fd\u663e\u793a\u753b\u4e2d\u753b\u3002 */
    var screenSeen = false

    /** \u7528\u6237\u628a\u6b63\u5728\u8ddf\u8e2a\u7684\u8fd9\u4e2a\u4efb\u52a1\u7684\u5c0f\u753b\u9762\u5173\u6389\u4e86(\u6362\u4efb\u52a1\u65f6\u6e05\u6389,\u89c1 [PipUi.closed])\u3002 */
    var pipClosed = false

    fun attachmentUri(attachment: SharedDraftAttachment): String? =
        runCatching { sharedDraftUri(attachment) }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun sharedAttachments(draft: SharedDraft): List<PendingAttachment> = draft.attachments.mapNotNull { attachment ->
        attachmentUri(attachment)?.let { PendingAttachment(it, attachment.name, attachment.size, attachment.photo) }
    }

    /** \u505c\u6b62\u7684\u90a3\u4e00\u8f6e:\u4ea4\u4ee3\u8fd8\u5728\u5199\u65f6\u6807\u4e0a\u300c\u6b63\u5728\u6574\u7406\u300d;\u5199\u597d\u4e86\u3001\u5199\u4e0d\u6210\u5c31\u53bb\u6389\u3002 */
    fun withSummarizing(ex: Exchange, set: Set<String> = summarizing.value): Exchange {
        val st = ex.status as? ExchangeStatus.Cancelled ?: return ex
        val on = st.summary == null && ex.runId != null && ex.runId in set
        return if (st.summarizing == on) ex else ex.copy(status = st.copy(summarizing = on))
    }

    /** \u670d\u52a1\u5bf9\u5916\u7684\u90a3\u51e0\u9879(\u63a5\u7ba1\u8fdb\u5ea6\u3001\u6709\u6ca1\u6709\u5c4f\u3001\u5bfc\u51fa\u7684\u6587\u4ef6)\u6b64\u523b\u662f\u4e0d\u662f\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u7684:\u5e76\u884c\u65f6\u770b\u663e\u793a\u4e2d\u7684\u662f\u8c01\u3002 */
    fun ownTask() = !parallel() || shownTask.value?.first == _ui.value.conversationId

    fun withNotes(ex: Exchange, notes: Map<String, RunNotes>): Exchange {
        val n = ex.runId?.let(notes::get) ?: return ex
        return ex.copy(memoryNotes = n.memoryNotes, usedMemory = n.usedMemory, skillNotes = n.skillNotes)
    }

    /**
     * \u80fd\u4e0d\u80fd\u52a0\u9644\u4ef6:\u63a5\u4e86\u524d\u53f0\u65f6\u968f\u65f6\u80fd\u52a0(\u5e26\u9644\u4ef6\u7684\u4e00\u53e5\u6d3e\u6210\u4e00\u4ef6\u65b0\u4efb\u52a1,\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u90fd\u4e00\u6837);
     * \u6ca1\u63a5\u524d\u53f0(\u53ea\u5728\u6d4b\u8bd5\u91cc)\u65f6\u9644\u4ef6\u968f\u65b0\u4efb\u52a1\u76f4\u63a5\u5f00,\u53ea\u5728\u8fd9\u6761\u4f1a\u8bdd\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u80fd\u52a0\u3002
     */
    fun canAttach(ui: ChatUi) = ui.attachEnabled && !ui.importing && (vm.deskFor(ui.conversationId) != null || ui.composer == ComposerMode.Idle)

    /**
     * \u5c0f\u753b\u9762\u4ec0\u4e48\u65f6\u5019\u7ed9:\u5c4f\u5f97\u5f00\u8fc7(\u5176\u4f59\u5b57\u6bb5\u7167\u7b97,\u5f00\u5c4f\u90a3\u4e00\u523b\u76f4\u63a5\u7528)\u3002\u7528\u6237\u5173\u6389\u4e86\u8fd9\u4e2a\u4efb\u52a1\u7684\u5c0f\u753b\u9762\u65f6\u53ea\u7559\u5c0f\u6309\u94ae,
     * \u4e5f\u4e0d\u518d\u81ea\u52a8\u5c55\u5f00(\u63a5\u7ba1\u5f00\u59cb\u65f6\u540c\u6837\u4e0d\u5f39\u5f00,\u8981\u4f60\u5904\u7406\u7684\u4e8b\u5728\u5bf9\u8bdd\u5361\u7247\u91cc,\u5c0f\u6309\u94ae\u53d8\u6a59\u8272)\u3002
     */
    fun gated(p: PipUi) = when {
        !screenSeen -> p.copy(visible = false, expanded = false, closed = false)
        pipClosed -> p.copy(expanded = false, closed = true)
        else -> p.copy(closed = false)
    }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u5b58\u4e0b\u7684\u8f6e\u6b21,\u8fde\u540c\u5404\u8f6e\u5bfc\u51fa\u7684\u6587\u4ef6\u548c\u6b64\u523b\u7684\u8bb0\u5fc6\u4e0e\u6280\u80fd\u63d0\u793a\u3002 */
    fun saved(conversationId: String): List<Exchange> =
        runCatching { store.records(conversationId) }.getOrDefault(emptyList()).map { (t, files) -> withSummarizing(withNotes(fromTurn(t).copy(files = files), runNotes.value)) }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u5b58\u4e0b\u7684\u9879\u76ee id;\u9879\u76ee\u4e0d\u5b58\u5728\u65f6\u56de\u843d\u4e3a null\u3002 */
    fun projectFor(conversationId: String?): String? =
        conversationId?.let { store.projectId(it) }?.takeIf { projectStore == null || projectStore.get(it) != null }

    /**
     * \u544a\u8bc9\u60ac\u6d6e\u80f6\u56ca\u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd([CurrentChat]):\u80f6\u56ca\u7684\u7a7a\u95f2\u5361\u7247\u63a5\u7740\u5b83,\u800c\u4e0d\u662f\u6309\u5bf9\u8bdd\u6587\u4ef6\u6700\u540e\u88ab\u8c01\u5199\u8fc7\u731c\u4e00\u4e2a\u3002
     * \u5199\u4e0d\u8fdb\u53bb\u4e0d\u5f71\u54cd\u754c\u9762\u3002
     */
    fun markCurrent(current: CurrentChat) {
        runCatching { store.setCurrent(current) }
    }

    /** \u4e00\u6b21\u6279\u91cf\u5220\u9664\u7684\u8fdb\u5ea6\u548c\u7ed3\u679c;\u4fa7\u680f\u5728\u5e95\u90e8\u663e\u793a,\u63d0\u793a\u5b8c\u8c03 [clearDeleteBatch]\u3002 */
    val _deleteBatch = MutableStateFlow<DeleteBatch?>(null)

    fun busy() = _ui.value.composer != ComposerMode.Idle
}

/**
 * \u5e76\u884c\u65f6\u5207\u8d70\u7684\u3001\u4efb\u52a1\u8fd8\u5728\u8dd1\u7684\u5bf9\u8bdd:\u90a3\u4e00\u95ee\u4e00\u7b54(\u539f\u8bdd\u3001\u6807\u51c6\u3001\u6b65\u9aa4\u3001\u6587\u4ef6)\u548c\u5f00\u6ca1\u5f00\u8fc7\u5c4f\u90fd\u7559\u7740,
 * \u540e\u53f0\u6309\u5b83\u81ea\u5df1\u4efb\u52a1\u7684\u72b6\u6001\u63a5\u7740\u66f4\u65b0\u6b65\u9aa4,\u5207\u56de\u6765\u539f\u6837\u63a5\u4e0a\u3002\u4efb\u52a1\u7ed3\u675f\u65f6\u4e22\u6389(\u90a3\u4e00\u8f6e\u7531\u670d\u52a1\u5b58\u8fdb\u5bf9\u8bdd)\u3002
 */
internal class Parked(val exchange: Exchange, val screenSeen: Boolean, val pipClosed: Boolean = false)
