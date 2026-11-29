package com.orbit.assistant.chat.ui
import com.orbit.assistant.chat.SharedDraft
import com.orbit.assistant.chat.SharedDraftAttachment
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.cap.sandbox.AttachmentFailureReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.orbit.assistant.files.ui.LibraryAddPlan
import com.orbit.assistant.files.ui.LibraryAttachmentResult
import com.orbit.assistant.files.ui.LibraryFileHandle
import com.orbit.assistant.files.ui.LibraryMergeResult
import com.orbit.assistant.files.ui.LibraryStaged

/** \u8f93\u5165\u6846\u4e0a\u65b9\u7684\u9644\u4ef6:\u76f8\u673a\u76f8\u518c\u6587\u4ef6\u3001\u8bbe\u5907\u6587\u4ef6\u3001\u6587\u4ef6\u5e93\u3002 */
internal class ChatAttachmentOps(private val vm: ChatViewModel, private val session: ChatSession) {
    private val _ui = session._ui
    private val drafts = session.drafts
    private var draftStateChanged by session::draftStateChanged
    private val libraryCopies = session.libraryCopies
    private val librarySources = session.librarySources
    private val libraryImports = session.libraryImports
    private val deviceImports = session.deviceImports
    private var sharedDraftSerial by session::sharedDraftSerial
    private val _deleted = session._deleted
    private val deleting = session.deleting
    private val scope = vm.scope
    private val activeConversations = vm.activeConversations
    private val sandboxReady = vm.sandboxReady
    private val describeAttachments = vm.describeAttachments
    private val sharedDrafts = vm.sharedDrafts

    /** \u4ece\u76f8\u673a\u3001\u76f8\u518c\u3001\u6587\u4ef6\u9009\u62e9\u5668\u62ff\u5230\u7684\u6587\u4ef6:\u80fd\u52a0\u9644\u4ef6\u65f6(\u89c1 [ChatSession.canAttach])\u3001\u6c99\u7bb1\u5c31\u7eea\u65f6\u624d\u6536;\u8bfb\u51fa\u540d\u5b57\u548c\u5927\u5c0f\u540e\u6302\u5728\u8f93\u5165\u6846\u4e0a\u65b9,\u968f\u4e0b\u4e00\u53e5\u8bdd\u53d1\u51fa\u53bb\u3002 */
    fun attach(uris: List<String>, conversationId: String? = _ui.value.conversationId) {
        if (uris.isEmpty() || conversationId != _ui.value.conversationId || !session.canAttach(_ui.value)) return
        val id = session.draftConversation()
        val sharedBefore = _ui.value.sharedDraft
        val serialBefore = sharedDraftSerial
        // \u4e0d\u8d70\u524d\u53f0\u65f6(\u6ca1\u63a5\u524d\u53f0\u3001\u5b50\u4efb\u52a1\u7684\u5bf9\u8bdd)\u9644\u4ef6\u968f\u65b0\u4efb\u52a1\u76f4\u63a5\u5f00:\u8bfb\u6587\u4ef6\u671f\u95f4\u8fd9\u6761\u4f1a\u8bdd\u5f00\u59cb\u4e86\u4efb\u52a1\u5c31\u4e0d\u6536\u4e86;\u8d70\u524d\u53f0\u65f6\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u90fd\u6536
        val wasIdle = vm.deskFor(id) == null && _ui.value.composer == ComposerMode.Idle
        scope.launch {
            val items = try { describeAttachments(uris) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            if (wasIdle && _ui.value.composer != ComposerMode.Idle) return@launch
            if (_ui.value.conversationId == id && (!session.canAttach(_ui.value) || sharedDraftSerial != serialBefore)) return@launch
            if (_ui.value.conversationId != id && drafts.value[id]?.sharedDraft != sharedBefore) return@launch
            session.updateDraft(id) { draft ->
                val (all, dropped) = AttachTray.add(draft.attachments, items)
                draft.copy(attachments = all, overLimit = dropped, rejected = emptyList())
            }
        }
    }

    /** Copy selected device files into the conversation that opened the browser. */
    internal fun importDeviceAttachments(conversationId: String, paths: List<String>,
        copy: suspend (String, String) -> com.orbit.assistant.core.workspace.DeviceFileImport) {
        if (_ui.value.conversationId != conversationId || !session.canAttach(_ui.value) || paths.isEmpty()) return
        val slots = (AttachTray.LIMIT - _ui.value.attachments.size).coerceAtLeast(0)
        val selected = paths.distinct().take(slots)
        val dropped = (paths.distinct().size - selected.size).coerceAtLeast(0)
        if (selected.isEmpty()) {
            session.updateDraft(conversationId) { it.copy(overLimit = dropped) }
            return
        }
        session.updateDraft(conversationId) { it.copy(importing = true, rejected = emptyList(), overLimit = dropped) }
        val job = scope.launch {
            val added = mutableListOf<PendingAttachment>()
            val failures = mutableListOf<AttachmentFailure>()
            try {
                for (path in selected) {
                    if (conversationId in _deleted.value || conversationId in deleting) break
                    try {
                        val result = copy(path, conversationId)
                        added += PendingAttachment("workspace:$conversationId:${result.path}", result.path.substringAfterLast('/'), result.size,
                            workspaceConversationId = conversationId, workspacePath = result.path)
                    } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        val reason = when ((e as? com.orbit.assistant.core.workspace.SandboxError)?.code) {
                            "too_large" -> AttachmentFailureReason.TOO_LARGE
                            "low_device_space" -> AttachmentFailureReason.LOW_DEVICE_SPACE
                            "workspace_limit" -> AttachmentFailureReason.WORKSPACE_LIMIT
                            else -> AttachmentFailureReason.IO_ERROR
                        }
                        failures += AttachmentFailure(path.substringAfterLast('/'), reason)
                    }
                }
            } finally {
                session.updateDraft(conversationId) { draft ->
                    val (merged, overflow) = AttachTray.add(draft.attachments, added)
                    draft.copy(importing = false, attachments = merged, rejected = failures, overLimit = draft.overLimit + overflow)
                }
            }
        }
        deviceImports[conversationId] = job
        job.invokeOnCompletion { deviceImports.remove(conversationId, job) }
    }

    /** \u4e3a\u5f53\u524d\u65b0\u4f1a\u8bdd\u5206\u914d\u8349\u7a3f\u7f16\u53f7\uff1b\u8c03\u7528\u65b9\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
    fun libraryTargetConversation(): String = session.draftConversation()

    /** \u76ee\u6807\u8349\u7a3f\u6b64\u523b\u80fd\u4e0d\u80fd\u6536\u6587\u4ef6\u5e93\u7684\u6587\u4ef6\uff1b\u4e0d\u80fd\u65f6\u8fd4\u56de null\u3002\u8c03\u7528\u65b9\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
    private fun libraryDraft(conversationId: String): ComposerDraft? {
        if (conversationId.isBlank() || conversationId in _deleted.value || conversationId in deleting || !sandboxReady.value)
            return null
        val current = _ui.value.takeIf { it.conversationId == conversationId }
        if (current != null && !session.canAttach(current)) return null
        val draft = current?.draft() ?: drafts.value[conversationId] ?: ComposerDraft()
        if (draft.importing || (current == null && conversationId in activeConversations.value)) return null
        return draft
    }

    /**
     * \u6279\u91cf\u52a0\u5165\u524d\u7684\u89c4\u5212:\u6309\u4f20\u5165\u987a\u5e8f\u53bb\u6389\u76ee\u6807\u8349\u7a3f\u91cc\u5df2\u6709\u7684\u6765\u6e90,\u518d\u622a\u5230\u5269\u4f59\u69fd\u4f4d\u3002
     * \u4e0d\u590d\u5236\u6587\u4ef6\uff1b\u5408\u5e76\u65f6\u4f1a\u6309\u5f53\u65f6\u7684\u76ee\u6807\u72b6\u6001\u518d\u6821\u9a8c\u4e00\u6b21\u3002\u8c03\u7528\u65b9\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
     */
    fun planLibraryAttachments(conversationId: String, sources: List<LibraryFileHandle>): LibraryAddPlan? {
        val draft = libraryDraft(conversationId) ?: return null
        var slots = (AttachTray.LIMIT - draft.attachments.size).coerceAtLeast(0)
        var duplicates = 0
        var overLimit = 0
        val accepted = mutableListOf<LibraryFileHandle>()
        val seen = mutableSetOf<LibraryFileHandle>()
        for (source in sources) {
            val duplicate = !seen.add(source) || draft.attachments.any { librarySources[it.uri] == source }
            when {
                duplicate -> duplicates++
                slots <= 0 -> overLimit++
                else -> {
                    accepted += source
                    slots--
                }
            }
        }
        return LibraryAddPlan(accepted, duplicates, overLimit)
    }

    /**
     * \u628a\u5df2\u7ecf\u590d\u5236\u597d\u7684\u4e00\u6279\u6587\u4ef6\u5408\u5e76\u5230\u76ee\u6807\u8349\u7a3f\uff1b\u53ea\u66f4\u65b0\u4e00\u6b21\u8349\u7a3f\u3002
     * \u6536\u4e0b\u7684\u526f\u672c\u767b\u8bb0\u5728 [libraryCopies] \u91cc\uff0c\u6ca1\u6536\u4e0b\u7684\u5f53\u573a\u91ca\u653e\u3002\u8c03\u7528\u65b9\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
     */
    fun addLibraryAttachments(conversationId: String, items: List<LibraryStaged>, overLimit: Int = 0): LibraryMergeResult {
        val draft = libraryDraft(conversationId)
        if (draft == null) {
            items.forEach { runCatching { it.release() } }
            return LibraryMergeResult(0, 0, 0, unavailable = true)
        }
        var attachments = draft.attachments
        var added = 0
        var duplicates = 0
        var full = 0
        val accepted = mutableListOf<LibraryStaged>()
        for (item in items) {
            if (attachments.any { librarySources[it.uri] == item.source }) {
                duplicates++
                runCatching { item.release() }
                continue
            }
            val (merged, dropped) = AttachTray.add(attachments, listOf(item.attachment))
            if (dropped != 0) {
                full++
                runCatching { item.release() }
                continue
            }
            attachments = merged
            added++
            accepted += item
        }
        if (added > 0) {
            draftStateChanged = true
            accepted.forEach { item ->
                libraryCopies.putIfAbsent(item.attachment.uri, item.release)
                librarySources.putIfAbsent(item.attachment.uri, item.source)
            }
            session.updateDraft(conversationId) {
                it.copy(attachments = attachments, rejected = emptyList(), overLimit = overLimit + full)
            }
        }
        return LibraryMergeResult(added, duplicates, full, unavailable = false)
    }

    /** \u5408\u5e76\u6587\u4ef6\u5e93\u526f\u672c\u5230\u6307\u5b9a\u4f1a\u8bdd\u7684\u8349\u7a3f\uff0c\u4e0d\u5207\u6362\u4f1a\u8bdd\u6216\u8986\u76d6\u5df2\u6709\u5185\u5bb9\u3002\u8c03\u7528\u65b9\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
    fun addLibraryAttachment(conversationId: String, item: PendingAttachment, source: LibraryFileHandle? = null,
                             release: () -> Unit = {}): LibraryAttachmentResult {
        val draft = libraryDraft(conversationId) ?: return LibraryAttachmentResult.Unavailable
        val duplicate = source != null && draft.attachments.any { librarySources[it.uri] == source }
        if (duplicate) {
            val referenced = item.uri in libraryImports || item.uri in libraryCopies ||
                _ui.value.attachments.any { it.uri == item.uri } ||
                drafts.value.values.any { saved -> saved.attachments.any { it.uri == item.uri } }
            if (!referenced) runCatching { release() }
            return LibraryAttachmentResult.Added
        }
        val (items, dropped) = AttachTray.add(draft.attachments, listOf(item))
        if (dropped != 0) return LibraryAttachmentResult.Full
        draftStateChanged = true
        libraryCopies.putIfAbsent(item.uri, release)
        if (source != null) librarySources.putIfAbsent(item.uri, source)
        session.updateDraft(conversationId) { it.copy(attachments = items, rejected = emptyList(), overLimit = 0) }
        return LibraryAttachmentResult.Added
    }

    /** \u9762\u677f\u91cc\u6700\u8fd1\u7684\u7167\u7247\u70b9\u4e00\u4e0b:\u9009\u4e0a\u6216\u53d6\u6d88;\u5df2\u7ecf\u6ee1\u4e86\u8fd4\u56de false\u3002 */
    fun toggleAttachment(item: PendingAttachment): Boolean {
        val ui = _ui.value
        if (!session.canAttach(ui)) return true
        session.draftConversation()
        val t = AttachTray.toggle(ui.attachments, item)
        if (ui.attachments.any { it.uri == item.uri } && t.items.none { it.uri == item.uri }) removeAttachment(item.uri)
        else _ui.update { it.copy(attachments = t.items) }
        return !t.full
    }

    fun clearSharedAttachments(draft: SharedDraft) {
        val currentText = _ui.value.input
        if (currentText.isBlank()) {
            sharedDrafts?.clear(draft.conversationId)
        } else {
            val updated = draft.copy(text = currentText, attachments = emptyList())
            if (sharedDrafts?.save(updated) != true) sharedDrafts?.removeAttachment(draft.conversationId)
        }
        _ui.update { current ->
            if (current.sharedDraft == draft) {
                current.copy(sharedDraft = draft.copy(text = current.input, attachments = emptyList()).takeIf { it.text.isNotBlank() })
            } else current
        }
    }

    private fun removeSharedAttachment(draft: SharedDraft, target: SharedDraftAttachment) {
        val currentText = _ui.value.input
        val remaining = draft.attachments.filterNot { it.fileName == target.fileName }
        val nextShared = draft.copy(text = currentText, attachments = remaining)
            .takeIf { it.text.isNotBlank() || it.attachments.isNotEmpty() }
        if (nextShared == null) {
            sharedDrafts?.clear(draft.conversationId)
        } else if (sharedDrafts?.save(nextShared) != true) {
            sharedDrafts?.removeAttachment(draft.conversationId, target.fileName)
        }
        _ui.update { current ->
            if (current.sharedDraft == draft) {
                current.copy(sharedDraft = draft.copy(text = current.input, attachments = remaining)
                    .takeIf { it.text.isNotBlank() || it.attachments.isNotEmpty() })
            } else current
        }
    }

    fun removeAttachment(uri: String) {
        val draft = _ui.value.sharedDraft
        val matched = draft?.attachments?.firstOrNull { session.attachmentUri(it) == uri }
        if (draft != null && matched != null) {
            removeSharedAttachment(draft, matched)
        }
        _ui.update { ui -> ui.copy(attachments = ui.attachments.filterNot { it.uri == uri }) }
        session.releaseUnusedLibraryCopies()
    }

    fun dismissRejected() = _ui.update { it.copy(rejectedAttachments = emptyList(), overLimit = 0) }
}
