package com.orbit.assistant.chat.ui
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.chat.DeleteBatch
import com.orbit.assistant.chat.DeleteImpact
import com.orbit.assistant.chat.Project
import com.orbit.assistant.chat.ProjectDeleteImpact
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.orbit.assistant.settings.ui.models.refresh

/** \u5bf9\u8bdd\u4e0e\u9879\u76ee:\u6253\u5f00\u3001\u5207\u6362\u3001\u65b0\u5efa\u3001\u8df3\u8f6c\u3001\u5220\u9664\u3001\u5f52\u6863\u3001\u6539\u540d\u3001\u7f6e\u9876\u3002 */
internal class ChatConversationOps(private val vm: ChatViewModel, private val session: ChatSession) {
    private val _ui = session._ui
    private val _jump = session._jump
    private var jumpSerial by session::jumpSerial
    private val drafts = session.drafts
    private var draftStateChanged by session::draftStateChanged
    private val deviceImports = session.deviceImports
    private val _deleted = session._deleted
    private val deleting = session.deleting
    private var liveIndex by session::liveIndex
    private var lingerJob by session::lingerJob
    private var pendingStart by session::pendingStart
    private var screenSeen by session::screenSeen
    private var pipClosed by session::pipClosed
    private val _deleteBatch = session._deleteBatch
    private val scope = vm.scope
    private val actions = vm.actions
    private val store = vm.store
    private val activeConversations = vm.activeConversations
    private val clock = vm.clock
    private val deletionImpact = vm.deletionImpact
    private val removeConversation = vm.removeConversation
    private val sharedDrafts = vm.sharedDrafts
    private val projectStore = vm.projectStore
    private val projectDeletionImpact = vm.projectDeletionImpact
    private val removeProject = vm.removeProject
    private val workspaceResolver = vm.workspaceResolver

    /**
     * \u5207\u5230\u67d0\u4e2a\u5bf9\u8bdd(\u5e76\u884c\u65f6\u4efb\u52a1\u5728\u8dd1\u4e5f\u80fd\u5207):\u8f7d\u5165\u5b83\u7684\u5386\u53f2;\u5b83\u6709\u4efb\u52a1\u5728\u8dd1\u5c31\u8ba9\u670d\u52a1\u663e\u793a\u90a3\u4e2a\u4efb\u52a1,\u5e76\u63a5\u4e0a\u5b83\u6b64\u523b\u7684\u72b6\u6001\u3002
     * \u5f00\u5173\u5173\u7740\u65f6\u540c [openConversation]\u3002
     */
    fun switchTo(conversationId: String) {
        session.refreshParallel()
        if (!session.parallel()) return openConversation(conversationId)
        if (conversationId == _ui.value.conversationId) return
        if (_ui.value.conversationId == null) vm.clearUnnumberedMainChoice()
        vm.drafting.cancelPendingSharedDraft()
        session.keepDraft()
        lingerJob?.cancel()
        if (conversationId != _ui.value.conversationId) vm.live.parkLive()
        val past = session.saved(conversationId)
        liveIndex = -1
        // \u6ca1\u6709\u4efb\u52a1\u7684\u5bf9\u8bdd\u4e0d\u5e26\u522b\u7684\u4efb\u52a1\u7684\u63a5\u7ba1\u8fdb\u5ea6;\u8f93\u5165\u5185\u5bb9\u53ea\u6062\u590d\u76ee\u6807\u5bf9\u8bdd\u81ea\u5df1\u7684\u8349\u7a3f\u3002
        _ui.update { session.restoreDraft(it.rebuildForConversation(conversationId = conversationId, exchanges = past, projectId = session.projectFor(conversationId))) }
        vm.refreshMainModel()
        session.markCurrent(CurrentChat.Open(conversationId))
        if (conversationId !in activeConversations.value) { vm.live.unpark(conversationId); actions.drainFollowUps(conversationId); return }
        vm.live.follow(conversationId, vm.live.unpark(conversationId))
    }

    /** \u6253\u5f00\u4e2a\u4eba\u52a9\u624b\u6216\u5de5\u4f5c\u6d41\u62e5\u6709\u7684\u5bf9\u8bdd:\u53ea\u5207\u6362\u5c55\u793a,\u4e0d\u542f\u52a8\u53e6\u4e00\u9879\u5de5\u4f5c,\u5e76\u4fdd\u7559\u7528\u6237\u8349\u7a3f\u3002 */
    fun openWorkflowConversation(conversationId: String) {
        if (conversationId == _ui.value.conversationId) { vm.live.refresh(); return }
        if (_ui.value.conversationId == null) vm.clearUnnumberedMainChoice()
        session.refreshParallel()
        vm.drafting.cancelPendingSharedDraft()
        session.keepDraft()
        lingerJob?.cancel()
        vm.live.parkLive()
        val past = session.saved(conversationId)
        liveIndex = -1
        _ui.update { session.restoreDraft(it.rebuildForConversation(conversationId = conversationId, exchanges = past, projectId = session.projectFor(conversationId))) }
        vm.refreshMainModel()
        session.markCurrent(CurrentChat.Open(conversationId))
        if (conversationId !in activeConversations.value) { vm.live.unpark(conversationId); return }
        vm.live.follow(conversationId, vm.live.unpark(conversationId))
    }

    fun openPersonalTask(conversationId: String) {
        openWorkflowConversation(conversationId)
    }

    /**
     * \u6253\u5f00\u67d0\u4e2a\u5bf9\u8bdd\u5e76\u8df3\u5230\u6307\u5b9a\u6d88\u606f\u3002\u5df2\u7ecf\u5728\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u65f6\u53ea\u8bbe\u8df3\u8f6c,\u4e0d\u91cd\u65b0\u8f7d\u5165;
     * \u4efb\u52a1\u8fdb\u884c\u4e2d\u4e14\u6ca1\u5f00\u5e76\u884c\u65f6\u6253\u4e0d\u5f00,\u8df3\u8f6c\u4e5f\u4e0d\u4f1a\u7559\u4e0b,\u8c03\u7528\u65b9\u53ef\u4ee5\u7528 [ChatUi.conversationId] \u5224\u65ad\u662f\u5426\u6210\u529f\u3002
     */
    fun openConversationAt(id: String, target: ChatTarget) {
        if (_ui.value.conversationId != id) openConversation(id)
        if (_ui.value.conversationId == id) _jump.value = ChatJump(id, target, ++jumpSerial)
    }

    /** \u804a\u5929\u9875\u6eda\u5230\u76ee\u6807\u540e\u6e05\u6389\u8bf7\u6c42;\u671f\u95f4\u53c8\u6765\u4e86\u65b0\u8bf7\u6c42\u65f6\u4e0d\u8981\u8bef\u6e05\u3002 */
    fun consumeJump(jump: ChatJump) {
        _jump.update { if (it == jump) null else it }
    }

    /** \u521b\u5efa\u65b0\u9879\u76ee\u3002 */
    fun createProject(name: String): Result<Project>? = projectStore?.create(name)

    /** \u91cd\u547d\u540d\u9879\u76ee\u3002 */
    fun renameProject(projectId: String, name: String): Result<Project>? = projectStore?.rename(projectId, name)

    fun projectDeleteImpact(projectId: String): ProjectDeleteImpact = projectDeletionImpact(projectId)

    /** \u5220\u9664\u9879\u76ee\u53ca\u5176\u5168\u90e8\u6210\u5458\u5bf9\u8bdd\u548c\u5171\u4eab\u5de5\u4f5c\u533a `p-<projectId>`\u3002 */
    fun deleteProject(projectId: String) {
        val members = store.list(includeArchived = true).filter { it.projectId == projectId }.map { it.id }
        val draftMembers = drafts.value.filterValues { it.projectId == projectId }.keys
        val openMember = _ui.value.conversationId?.takeIf {
            _ui.value.projectId == projectId || store.projectId(it) == projectId
        }
        val targets = (members + draftMembers + listOfNotNull(openMember)).distinct().filter { deleting.add(it) }
        targets.forEach { id ->
            drafts.update { it - id }
            sharedDrafts?.clear(id)
            workspaceResolver?.setDraftProject(id, null)
            _deleted.update { it + id }
            if (id == _ui.value.conversationId) startOver(id) else vm.live.unpark(id)
        }
        if (_ui.value.conversationId == null && _ui.value.projectId == projectId) {
            _ui.update { it.copy(projectId = null) }
        }
        session.releaseUnusedLibraryCopies()
        scope.launch {
            try {
                removeProject(projectId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _deleted.update { it - targets.toSet() }
            } finally {
                deleting.removeAll(targets.toSet())
            }
        }
    }

    /** \u5207\u5230\u67d0\u4e2a\u5bf9\u8bdd;\u4efb\u52a1\u5728\u8dd1\u65f6\u4e0d\u5207\u3002 */
    fun openConversation(requested: String) {
        // Orbit \u529e\u4e00\u4ef6\u4e8b\u7528\u7684\u5b50\u5bf9\u8bdd\u4e0d\u7ed9\u7528\u6237\u770b(\u901a\u77e5\u3001\u5c0f\u753b\u9762\u3001\u65e7\u94fe\u63a5\u90fd\u53ef\u80fd\u6307\u5411\u5b83):\u6253\u5f00\u5b83\u6240\u5c5e\u7684\u90a3\u6761\u804a\u5929
        val id = store.deskParent(requested) ?: requested
        if (_ui.value.conversationId == id) return
        if (_ui.value.conversationId == null) vm.clearUnnumberedMainChoice()
        session.refreshParallel()
        if (session.parallel()) return switchTo(id)
        if (session.busy()) return
        vm.drafting.cancelPendingSharedDraft()
        session.keepDraft()
        val past = session.saved(id)
        liveIndex = -1
        _ui.update {
            session.restoreDraft(it.rebuildForConversation(conversationId = id, exchanges = past, takeoverStage = it.takeoverStage, projectId = session.projectFor(id)))
        }
        vm.refreshMainModel()
        session.markCurrent(CurrentChat.Open(id))
        // \u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u662f\u522b\u5904\u5f00\u59cb\u7684(\u60ac\u6d6e\u80f6\u56ca\u3001\u5b9a\u65f6\u4efb\u52a1):\u6253\u5f00\u5c31\u63a5\u4e0a\u5b83
        if (id in activeConversations.value) vm.live.follow(id) else {
            vm.live.unpark(id)
            actions.drainFollowUps(id)
        }
    }

    fun newConversation(projectId: String? = null) {
        if (_ui.value.conversationId == null) vm.clearUnnumberedMainChoice()
        val validProject = projectId?.takeIf { projectStore == null || projectStore.get(it) != null }
        session.refreshParallel()
        if (session.parallel()) {
            vm.drafting.cancelPendingSharedDraft()
            session.keepDraft()
            // \u522b\u7684\u4efb\u52a1\u53ef\u80fd\u8fd8\u5728\u8dd1:\u5148\u7ed9\u65b0\u5bf9\u8bdd\u7f16\u53f7,\u5b83\u7684\u72b6\u6001\u5c31\u4e0d\u4f1a\u88ab\u5f53\u6210\u8fd9\u4e2a\u5bf9\u8bdd\u7684
            lingerJob?.cancel()
            vm.live.parkLive()
            liveIndex = -1
            val fresh = store.newConversation()
            workspaceResolver?.setDraftProject(fresh, validProject)
            _ui.update { it.rebuildForConversation(conversationId = fresh, projectId = validProject) }
            vm.refreshMainModel()
            // \u8fd8\u6ca1\u8bf4\u8fc7\u8bdd:\u80f6\u56ca\u4e0a\u662f\u4e00\u5f20\u65b0\u5bf9\u8bdd\u5361\u7247(\u7f16\u53f7\u7b49\u8bf4\u51fa\u6765\u518d\u5b9a,\u89c1 begin)
            session.markCurrent(CurrentChat.Fresh)
            return
        }
        if (session.busy()) return
        vm.drafting.cancelPendingSharedDraft()
        session.keepDraft()
        liveIndex = -1
        _ui.update { it.rebuildForConversation(conversationId = null, takeoverStage = it.takeoverStage, projectId = validProject) }
        vm.refreshMainModel()
        session.markCurrent(CurrentChat.Fresh)
    }

    /** \u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u6b64\u523b\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u3002 */
    fun currentRunning(): Boolean = _ui.value.conversationId?.let { it in activeConversations.value } == true

    /** \u5220\u6389 [id] \u4f1a\u8fde\u5e26\u4ec0\u4e48:\u4fa7\u680f\u7684\u786e\u8ba4\u5f39\u7a97\u636e\u6b64\u5199\u660e\u4f1a\u505c\u6389\u4efb\u52a1\u3001\u5220\u6389\u5b9a\u65f6\u4efb\u52a1\u3002 */
    fun deleteImpact(id: String): DeleteImpact = deletionImpact(id)

    /**
     * \u5220\u6389\u5bf9\u8bdd [id](\u7528\u6237\u5728\u4fa7\u680f\u786e\u8ba4\u8fc7):\u5f53\u573a\u4ece\u4fa7\u680f\u62ff\u6389;\u662f\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u5c31\u6362\u6210\u4e00\u4e2a\u65b0\u7684\u7a7a\u5bf9\u8bdd\u3002
     * \u505c\u4efb\u52a1\u3001\u5220\u5b9a\u65f6\u4efb\u52a1\u3001\u5220\u6587\u4ef6\u5728\u540e\u53f0\u505a(\u89c1 `ConversationDeleter`)\u3002
     */
    fun deleteConversation(id: String) {
        deleteConversations(listOf(id), report = false)
    }

    fun clearDeleteBatch() {
        _deleteBatch.value = null
    }

    /**
     * \u7528\u6237\u5728\u4fa7\u680f\u591a\u9009\u540e\u4e00\u6b21\u5220\u6389 [ids]:\u5f53\u573a\u628a\u5b83\u4eec\u4ece\u4fa7\u680f\u62ff\u6389,\u518d\u9010\u6761\u5728\u540e\u53f0\u5220\u3002
     * \u5220\u7684\u65f6\u5019 [deleteBatch] \u91cc\u5199\u7740\u4e00\u5171\u51e0\u6761\u3001\u5220\u5b8c\u51e0\u6761\u3001\u5931\u8d25\u51e0\u6761,\u4fa7\u680f\u636e\u6b64\u663e\u793a\u8fdb\u5ea6\u548c\u7ed3\u679c\u3002
     */
    fun deleteConversations(ids: Collection<String>) {
        deleteConversations(ids, report = true)
    }

    private fun deleteConversations(ids: Collection<String>, report: Boolean) {
        val targets = ids.filter { deleting.add(it) }
        if (targets.isEmpty()) return
        targets.forEach { id ->
            drafts.update { it - id }
            sharedDrafts?.clear(id)
            _deleted.update { it + id }
            if (id == _ui.value.conversationId) startOver(id) else vm.live.unpark(id)
        }
        session.releaseUnusedLibraryCopies()
        if (report) _deleteBatch.value = DeleteBatch(targets.size, 0, 0)
        scope.launch {
            var done = 0
            var failed = 0
            // \u4e00\u6761\u5220\u4e0d\u6389(\u5b58\u50a8\u8bfb\u5199\u5931\u8d25\u7b49)\u4e0d\u6321\u4f4f\u540e\u9762\u7684;\u6700\u540e\u7167\u5b9e\u8bf4\u51e0\u6761\u5931\u8d25
            targets.forEach { id ->
                try {
                    deviceImports[id]?.join()
                    removeConversation(id)
                } catch (e: CancellationException) {
                    val unfinished = targets.drop(done).toSet()
                    deleting.removeAll(unfinished)
                    _deleted.update { it - unfinished }
                    throw e
                } catch (_: Exception) {
                    failed++
                    _deleted.update { it - id }
                }
                deleting -= id
                done++
                if (report) _deleteBatch.value = DeleteBatch(targets.size, done, failed)
            }
        }
    }

    /** \u7528\u6237\u5728\u4fa7\u680f\u7ed9\u5bf9\u8bdd [id] \u6539\u540d:\u6362\u6210 [title](\u53bb\u6389\u4e24\u5934\u7a7a\u767d;\u7a7a\u7684\u4e0d\u6539)\u3002\u4e4b\u540e\u8d77\u597d\u7684\u6807\u9898\u4e0d\u4f1a\u518d\u76d6\u6389\u5b83\u3002 */
    fun renameConversation(id: String, title: String) {
        if (id in _deleted.value) return
        runCatching { store.rename(id, title) }
    }

    /** \u4fa7\u680f\u91cc\u7f6e\u9876\u6216\u53d6\u6d88\u7f6e\u9876\u5bf9\u8bdd [id]\u3002 */
    fun setPinned(id: String, pinned: Boolean) {
        if (id in _deleted.value) return
        runCatching { store.setPinned(id, pinned, clock()) }
    }

    /**
     * \u4fa7\u680f\u91cc\u5f52\u6863\u5bf9\u8bdd [id]:\u4ece\u5217\u8868\u6536\u8d77,\u5185\u5bb9\u3001\u5de5\u4f5c\u533a\u3001\u5b9a\u65f6\u4efb\u52a1\u90fd\u4e0d\u52a8\u3002
     * \u5f52\u6863\u7684\u662f\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u65f6,\u5148\u786e\u8ba4\u73b0\u5728\u80fd\u6362\u5bf9\u8bdd,\u518d\u6362\u6210\u4e00\u4e2a\u65b0\u7684\u7a7a\u5bf9\u8bdd(\u8349\u7a3f\u7559\u7740,\u53d6\u6d88\u5f52\u6863\u540e\u63a5\u7740\u7528)\u3002
     * \u8dd1\u7740\u6216\u6392\u7740\u4efb\u52a1\u7684\u5bf9\u8bdd\u4e0d\u5f52\u6863,\u8fd4\u56de false\u3002
     */
    fun archiveConversation(id: String): Boolean {
        if (id in _deleted.value || id in deleting) return false
        if (id in activeConversations.value) return false
        val current = _ui.value.conversationId == id
        if (current) {
            session.refreshParallel()
            if (session.busy()) return false
        }
        val ok = runCatching { store.setArchived(id, true, clock()) }.getOrDefault(false)
        // \u5148\u5f52\u6863\u518d\u6362:\u6362\u5230\u65b0\u5bf9\u8bdd\u65f6\u4fa7\u680f\u91cd\u8bfb,\u539f\u6765\u90a3\u4e2a\u5df2\u7ecf\u4e0d\u5728\u5217\u8868\u91cc\u4e86
        if (ok && current) newConversation()
        return ok
    }

    /** \u4fa7\u680f\u91cc\u53d6\u6d88\u5f52\u6863\u5bf9\u8bdd [id];\u5b83\u56de\u5230\u539f\u6765\u7684\u4f4d\u7f6e(\u7f6e\u9876\u7684\u8fd8\u56de\u7f6e\u9876)\u3002 */
    fun unarchiveConversation(id: String) {
        if (id in _deleted.value) return
        runCatching { store.setArchived(id, false) }
    }

    /** \u5f52\u6863\u89c6\u56fe\u91cc\u591a\u9009\u6062\u590d:\u4e00\u6761\u6761\u53d6\u6d88\u5f52\u6863;\u5df2\u7ecf\u5220\u6389\u7684\u8df3\u8fc7\u3002 */
    fun unarchiveConversations(ids: Collection<String>) {
        ids.filter { it !in _deleted.value }.forEach { runCatching { store.setArchived(it, false) } }
    }

    /**
     * \u666e\u901a\u4fa7\u680f\u91cc\u591a\u9009\u540e\u4e00\u6b21\u5f52\u6863 [ids]:\u672a\u4fdd\u5b58\u9996\u8f6e\u7684\u8349\u7a3f\u3001\u5728\u8dd1\u7684\u3001\u5220\u6389\u7684\u3001\u5f53\u524d\u6b63\u5728\u770b\u7684\u8df3\u8fc7
     * (\u5f53\u524d\u5bf9\u8bdd\u5f52\u6863\u8981\u6362\u65b0\u5bf9\u8bdd,\u6279\u91cf\u91cc\u4e0d\u6084\u6084\u6362)\u3002\u8fd4\u56de\u5b9e\u9645\u5f52\u6863\u4e86\u51e0\u4e2a\u3002
     */
    fun archiveConversations(ids: Collection<String>): Int {
        val current = _ui.value.conversationId
        // \u4e0e\u4fa7\u680f\u5224\u65ad\u5df2\u4fdd\u5b58\u5bf9\u8bdd\u7684\u4f9d\u636e\u4e00\u81f4,\u4e0d\u80fd\u53ea\u770b ID:\u672a\u53d1\u9001\u7684\u8349\u7a3f\u4e5f\u6709 ID\u3002
        val savedIds = store.list(includeArchived = true).mapTo(mutableSetOf()) { it.id }
        return ids.count { id ->
            id in savedIds && id != current && id !in _deleted.value && id !in deleting && id !in activeConversations.value &&
                runCatching { store.setArchived(id, true, clock()) }.getOrDefault(false)
        }
    }

    /** \u5c4f\u4e0a\u7684\u5bf9\u8bdd\u88ab\u5220\u4e86:\u4e0d\u518d\u8ddf\u5b83\u7684\u4efb\u52a1(\u8fd8\u6ca1\u4ea4\u7ed9\u670d\u52a1\u7684\u5f00\u59cb\u76f4\u63a5\u4f5c\u5e9f),\u6362\u6210\u65b0\u7684\u7a7a\u5bf9\u8bdd\u3002 */
    private fun startOver(id: String) {
        draftStateChanged = true
        vm.drafting.cancelPendingSharedDraft()
        vm.drafting.discardSharedDraft()
        lingerJob?.cancel()
        pendingStart?.cancel()
        pendingStart = null
        vm.live.unpark(id)
        liveIndex = -1
        screenSeen = false
        pipClosed = false
        val fresh = if (session.parallel()) store.newConversation() else null
        _ui.update { it.rebuildForConversation(conversationId = fresh) }
        vm.refreshMainModel()
        // \u5c4f\u4e0a\u6362\u6210\u4e86\u4e00\u4e2a\u65b0\u7684\u7a7a\u5bf9\u8bdd:\u80f6\u56ca\u4e0d\u518d\u63a5\u7740\u5220\u6389\u7684\u90a3\u4e2a
        session.markCurrent(CurrentChat.Fresh)
    }
}
