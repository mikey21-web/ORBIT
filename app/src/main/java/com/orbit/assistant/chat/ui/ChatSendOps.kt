package com.orbit.assistant.chat.ui
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.chat.RetryAttachmentStatus
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.cap.sandbox.ImportResult
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.Problem
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import com.orbit.assistant.task.unconsumed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.orbit.assistant.chat.ui.ChatReduce.state
import com.orbit.assistant.chat.ui.ChatReduce.withAttachments

/** \u53d1\u51fa\u53bb:\u4ea4\u7ed9\u524d\u53f0\u3001\u56de\u7b54\u3001\u5e26\u9644\u4ef6\u5f00\u4efb\u52a1\u3001\u5f15\u7528,\u6392\u961f\u6761\u3001\u505c\u6b62\u3001\u63a5\u7ba1\u7b49\u4efb\u52a1\u6309\u94ae\u548c\u753b\u4e2d\u753b\u3002 */
internal class ChatSendOps(private val vm: ChatViewModel, private val session: ChatSession) {
    private val _ui = session._ui
    private val libraryImports = session.libraryImports
    private var sharedDraftSerial by session::sharedDraftSerial
    private val _deleted = session._deleted
    private var liveIndex by session::liveIndex
    private var lingerJob by session::lingerJob
    private var pendingStart by session::pendingStart
    private var screenSeen by session::screenSeen
    private var pipClosed by session::pipClosed
    private val scope = vm.scope
    private val actions = vm.actions
    private val store = vm.store
    private val serviceBusy = vm.serviceBusy
    private val activeConversations = vm.activeConversations
    private val importAttachments = vm.importAttachments
    private val clock = vm.clock
    private val branchWorkspace = vm.branchWorkspace
    private val sharedDrafts = vm.sharedDrafts
    private val teaching = vm.teaching
    private val paused = vm.paused
    private val onTeachingBlocked = vm.onTeachingBlocked
    private val projectStore = vm.projectStore
    private val workspaceResolver = vm.workspaceResolver

    /** \u957f\u6309\u6d88\u606f\u9009\u4e86\u300c\u5f15\u7528\u300d:\u5f15\u7684\u5185\u5bb9\u653e\u5230\u8f93\u5165\u6846\u4e0a\u65b9,\u968f\u4e0b\u4e00\u53e5\u8bdd\u53d1\u51fa\u53bb(\u65b0\u4efb\u52a1\u3001\u63d2\u8bdd\u3001\u56de\u7b54\u90fd\u5e26)\u3002\u7a7a\u7684\u4e0d\u5f15\u3002 */
    fun quote(from: QuoteMessage.From, text: String) {
        val t = text.trim()
        if (t.isNotEmpty()) {
            session.draftConversation()
            _ui.update { it.copy(quote = QuoteMessage.Quote(from, t)) }
        }
    }

    fun clearQuote() = _ui.update { it.copy(quote = null) }

    /**
     * \u53d1\u9001\u8f93\u5165\u6846\u91cc\u7684\u8bdd;\u6709\u5f15\u7528\u65f6\u5f15\u7528\u5199\u5728\u8bdd\u7684\u524d\u9762(\u89c1 [QuoteMessage]),\u53d1\u51fa\u53bb\u540e\u6e05\u6389\u3002\u8fd4\u56de false \u8868\u793a\u6ca1\u53d1\u51fa\u53bb(\u6761\u4ef6\u4e0d\u6ee1\u8db3)\u3002
     * \u53bb\u5411\u6309\u5148\u540e:\u901a\u8bdd\u5728\u7b49\u4e3b\u4eba\u56de\u8bdd\u65f6\u4ea4\u7ed9\u901a\u8bdd;\u4efb\u52a1\u5728\u7b49\u56de\u7b54\u65f6\u662f\u56de\u7b54;\u5e26\u9644\u4ef6\u65f6\u6d3e\u6210\u524d\u53f0\u8ddf\u7740\u7684\u4e00\u4ef6\u65b0\u4efb\u52a1(\u4e0d\u7ecf\u524d\u53f0\u6a21\u578b);
     * \u5176\u4f59\u90fd\u4ea4\u7ed9\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0(\u524d\u53f0\u5728\u56de\u8bdd\u65f6\u7167\u6837\u80fd\u53d1,\u4e0d\u53d8\u6210\u300c\u4efb\u52a1\u5728\u8dd1\u300d)\u3002\u6b63\u5728\u8ddf\u7528\u6237\u5b66\u4e60\u3001\u6216\u7528\u6237\u6682\u505c\u4e86 Orbit \u65f6\u4e00\u5f8b\u4e0d\u53d1\u3002
     * \u524d\u53f0\u6d3e\u51fa\u7684\u5b50\u4efb\u52a1\u7684\u5bf9\u8bdd\u4e0d\u8d70\u524d\u53f0(\u89c1 [ChatDesk.handles]):\u4efb\u52a1\u5728\u8dd1\u65f6\u8fd9\u53e5\u63d2\u7ed9\u5b83,\u7a7a\u7740\u65f6\u5f00\u65b0\u7684\u4e00\u4ef6,\u5e26\u9644\u4ef6\u65f6\u968f\u65b0\u4efb\u52a1\u5f00\u3002
     */
    fun send(text: String, check: Prerequisites.Check): Boolean {
        if (paused()) {
            vm.onPausedBlocked()
            return false
        }
        if (teaching()) {
            onTeachingBlocked()
            return false
        }
        session.refreshParallel()
        val ui = _ui.value
        if (ui.importing) return false
        val routed = route(text.trim(), ui, check)
        if (routed == Routed.Sent) {
            _ui.value.conversationId?.let(vm::flushPendingMainModel)
            clearSent(ui, text)
        }
        return routed != Routed.NotSent
    }

    private enum class Routed { NotSent, Sent, Importing }

    private fun withConversationMainModel(check: Prerequisites.Check): Prerequisites.Check {
        if (Problem.NoModel !in check.problems) return check
        val choice = vm.effectiveMainModelChoice(_ui.value.conversationId)
        if (vm.mainModels?.usable(choice) == null) return check
        return Prerequisites.Check(check.problems.filterNot { it == Problem.NoModel })
    }

    private fun route(words: String, ui: ChatUi, check: Prerequisites.Check): Routed {
        val goal = QuoteMessage.compose(ui.quote, words)
        val desk = vm.deskFor(ui.conversationId)
        // \u901a\u8bdd\u91cc\u5728\u7b49\u4e3b\u4eba\u56de\u8bdd:\u8fd9\u53e5\u5c31\u662f\u56de\u8bdd,\u4ea4\u7ed9\u901a\u8bdd(\u5b83\u4f1a\u8bb0\u8fdb\u8fd9\u4e2a\u5bf9\u8bdd);\u5e26\u7740\u9644\u4ef6\u4e5f\u5148\u4ea4\u7ed9\u901a\u8bdd,\u9644\u4ef6\u7559\u5728\u8f93\u5165\u6846
        if (words.isNotEmpty() && ui.conversationId?.let { vm.ownerAnswer(it, goal) } == true) return Routed.Sent
        // \u4efb\u52a1\u5728\u7b49\u56de\u7b54:\u8fd9\u53e5\u5c31\u662f\u56de\u7b54
        if (words.isNotEmpty() && ui.composer == ComposerMode.Answer) {
            act({ actions.answer(goal) }) { actions.answerIn(it, goal) }
            return Routed.Sent
        }
        // \u53ea\u6709\u300c\u6ca1\u4e3b\u6a21\u578b\u300d\u53ef\u4ee5\u7531\u672c\u5bf9\u8bdd\u7684\u6709\u6548\u9009\u62e9\u8865\u8db3\uff1b\u5176\u4f59\u524d\u7f6e\u6761\u4ef6\u539f\u6837\u4fdd\u7559\u3002
        val check = withConversationMainModel(check)
        // \u5e26\u9644\u4ef6:\u5148\u590d\u5236\u8fdb\u8fd9\u6761\u4f1a\u8bdd\u7684\u5de5\u4f5c\u533a,\u518d\u6d3e\u6210\u524d\u53f0\u8ddf\u7740\u7684\u4e00\u4ef6\u65b0\u4efb\u52a1(\u6587\u4ef6\u968f\u5b83\u590d\u5236\u8fdb\u5b50\u4f1a\u8bdd),\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u90fd\u4e00\u6837;
        // \u4e0d\u8d70\u524d\u53f0\u65f6\u7167\u65e7\u968f\u65b0\u4efb\u52a1\u76f4\u63a5\u5f00,\u4efb\u52a1\u5728\u8dd1\u65f6\u4e0d\u53d1
        if (ui.attachments.isNotEmpty()) {
            if (desk == null && ui.composer != ComposerMode.Idle) return Routed.NotSent
            return if (sendWithAttachments(goal, ui.attachments, check)) Routed.Importing else Routed.NotSent
        }
        // \u53ea\u6709\u5f15\u7528\u3001\u6ca1\u5199\u8bdd\u65f6\u4e0d\u53d1
        if (words.isEmpty()) return Routed.NotSent
        if (!check.canStartTask) {
            _ui.update { it.copy(blocked = check.blockers) }
            return Routed.NotSent
        }
        val id = ui.conversationId ?: store.newConversation()
        if (ui.conversationId == null) vm.bindPendingMainModel(id)
        if (desk != null) {
            claim(id)
            val accepted = desk.line(id).send(goal)
            if (!accepted && ui.conversationId == null) {
                vm.unbindPendingMainModel(id)
                vm.refreshMainModel()
            }
            return if (accepted) Routed.Sent else Routed.NotSent
        }
        // \u4e0d\u8d70\u524d\u53f0:\u4efb\u52a1\u5728\u8dd1\u65f6\u8fd9\u53e5\u63d2\u7ed9\u5b83(\u4e0d\u53e6\u5f00),\u7a7a\u7740\u65f6\u7167\u65e7\u5f00\u65b0\u4efb\u52a1
        if (ui.composer == ComposerMode.Busy) return if (steer(id, goal)) Routed.Sent else Routed.NotSent
        if (ui.composer != ComposerMode.Idle) return Routed.NotSent
        begin(goal, id)
        return Routed.Sent
    }

    /**
     * \u63d2\u8bdd\u7ed9\u8fd9\u6761\u4f1a\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1:\u6302\u5728\u8fdb\u884c\u4e2d\u7684\u90a3\u4e00\u95ee\u4e0b\u9762(\u5148\u663e\u793a\u300c\u5f85\u9001\u8fbe\u300d),\u4ea4\u7ed9\u670d\u52a1\u3002
     * \u4efb\u52a1\u8fd8\u5728\u7b49\u524d\u4e00\u4ef6\u8ba9\u51fa\u670d\u52a1(\u8fd8\u6ca1\u771f\u6b63\u5f00\u59cb)\u65f6\u4e0d\u53d1,\u8bdd\u7559\u5728\u8f93\u5165\u6846\u91cc\u3002
     */
    private fun steer(id: String, text: String): Boolean {
        if (liveIndex !in _ui.value.exchanges.indices || pendingStart?.isActive == true) return false
        val note = SteerNote(java.util.UUID.randomUUID().toString(), text, SteerState.Pending)
        _ui.update { ui ->
            if (liveIndex !in ui.exchanges.indices) return@update ui
            val exchanges = ui.exchanges.toMutableList()
            exchanges[liveIndex] = exchanges[liveIndex].let { it.copy(steers = it.steers + note) }
            ui.copy(exchanges = exchanges)
        }
        actions.steer(id, note.id, text)
        return true
    }

    /** \u53d1\u51fa\u53bb\u4e86:\u6e05\u6389\u8f93\u5165\u6846\u91cc\u8fd9\u53e5\u8bdd\u548c\u5f15\u7528;\u7cfb\u7edf\u5206\u4eab\u7684\u8349\u7a3f\u6ca1\u6709\u9644\u4ef6\u5c31\u6574\u4efd\u4e22\u6389,\u6709\u9644\u4ef6\u53ea\u6e05\u6587\u5b57\u3002 */
    private fun clearSent(ui: ChatUi, text: String) {
        val shared = ui.sharedDraft
        if (shared != null) {
            if (shared.attachments.isEmpty()) {
                vm.drafting.discardSharedDraft(shared)
            } else {
                val textCleared = shared.copy(text = "")
                sharedDrafts?.save(textCleared)
                _ui.update { if (it.sharedDraft == shared) it.copy(sharedDraft = textCleared) else it }
            }
        }
        _ui.update {
            it.copy(input = if (it.input == text) "" else it.input, quote = null)
        }
    }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u7684\u7f16\u53f7\u5b9a\u4e0b\u6765\u4e86:\u7ed1\u4e0a\u8349\u7a3f\u65f6\u9009\u7684\u9879\u76ee,\u544a\u8bc9\u60ac\u6d6e\u80f6\u56ca\u6b64\u523b\u5728\u8fd9\u4e2a\u5bf9\u8bdd(\u65b0\u5f00\u7684\u5bf9\u8bdd\u5230\u8fd9\u4e00\u523b\u624d\u6709\u7f16\u53f7)\u3002 */
    private fun claim(id: String) {
        val boundProject = (_ui.value.projectId ?: store.projectId(id))?.takeIf { projectStore == null || projectStore.get(it) != null }
        if (boundProject != null && store.projectId(id) != boundProject) {
            runCatching { store.setProject(id, boundProject) }
        }
        workspaceResolver?.setDraftProject(id, null)
        session.markCurrent(CurrentChat.Open(id))
    }

    /**
     * \u5e26\u7740\u9644\u4ef6\u53d1\u51fa\u53bb:\u5148\u628a\u9644\u4ef6\u590d\u5236\u8fdb\u5bf9\u8bdd\u5de5\u4f5c\u533a\u7684 inbox/(\u671f\u95f4\u8f93\u5165\u6846\u4e0a\u65b9\u663e\u793a\u6b63\u5728\u6dfb\u52a0),
     * \u5168\u90e8\u590d\u5236\u6210\u529f\u540e,\u628a\u6bcf\u4e2a\u9644\u4ef6\u5199\u6210\u4e00\u884c\u300c\u9644\u4ef6:<\u8def\u5f84>(<\u5927\u5c0f>)\u300d\u63a5\u5728\u8bdd\u540e\u9762,\u4ea4\u7ed9\u524d\u53f0\u6d3e\u6210\u4e00\u4ef6\u65b0\u4efb\u52a1
     * (\u89c1 [DeskChatOps.sendFiles]);\u6ca1\u63a5\u524d\u53f0\u65f6\u7167\u65e7\u5728\u8fd9\u6761\u4f1a\u8bdd\u91cc\u5f00\u59cb\u4efb\u52a1\u3002
     * \u6709\u9644\u4ef6\u6ca1\u6536\u4e0b\u65f6\u4fdd\u7559\u8349\u7a3f\u5e76\u5217\u51fa\u5931\u8d25\u9879,\u7531\u7528\u6237\u91cd\u8bd5\u6216\u79fb\u9664\u540e\u518d\u53d1\u9001\u3002
     * \u590d\u5236\u671f\u95f4\u6362\u4e86\u5bf9\u8bdd\u6216\u5f00\u59cb\u4e86\u522b\u7684\u4efb\u52a1\u5c31\u4e0d\u53d1\u4e86(\u590d\u5236\u8fdb\u53bb\u7684\u6587\u4ef6\u7559\u5728\u539f\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u91cc)\u3002
     */
    private fun sendWithAttachments(text: String, items: List<PendingAttachment>, check: Prerequisites.Check): Boolean {
        if (!check.canStartTask) {
            _ui.update { it.copy(blocked = check.blockers) }
            return false
        }
        val id = session.draftConversation()
        val submitted = _ui.value.draft()
        val serialBefore = sharedDraftSerial
        val importingFileNames = submitted.sharedDraft?.attachments?.map { it.fileName }.orEmpty()
        sharedDrafts?.setImporting(importingFileNames, true)
        val importedUris = items.map { it.uri }.distinct()
        importedUris.forEach { uri -> libraryImports[uri] = (libraryImports[uri] ?: 0) + 1 }
        _ui.update { it.copy(importing = true, rejectedAttachments = emptyList(), overLimit = 0) }
        val desk = vm.deskFor(id)
        val preparing = scope.launch(start = if (desk != null) CoroutineStart.UNDISPATCHED else CoroutineStart.DEFAULT) {
            val r = try {
                val workspaceItems = items.filter { it.workspacePath != null }
                val checks = if (workspaceItems.all { it.workspaceConversationId == id }) {
                    branchWorkspace?.checkInboxAttachments(id, workspaceItems.map { it.workspacePath!! }).orEmpty()
                } else emptyList()
                if (workspaceItems.isEmpty()) {
                    importAttachments(id, items.map { it.uri })
                } else if (checks.size != workspaceItems.size || checks.any { it.status != RetryAttachmentStatus.COPIED || it.sizeBytes == null }) {
                    ImportResult(emptyList(), workspaceItems.map { it.name })
                } else {
                    var checked = 0
                    val added = mutableListOf<Pair<String, Long>>()
                    val rejected = mutableListOf<String>()
                    val failures = mutableListOf<AttachmentFailure>()
                    for (item in items) {
                        if (item.workspacePath != null) {
                            val result = checks[checked++]
                            added += result.path to result.sizeBytes!!
                        } else {
                            val result = importAttachments(id, listOf(item.uri))
                            added += result.added
                            rejected += result.rejected
                            failures += result.failures
                        }
                    }
                    ImportResult(added, rejected, failures)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportResult(emptyList(), items.map { it.name })
            } finally {
                sharedDrafts?.setImporting(importingFileNames, false)
                importedUris.forEach { uri ->
                    val count = (libraryImports[uri] ?: 1) - 1
                    if (count == 0) libraryImports.remove(uri) else libraryImports[uri] = count
                }
                session.updateDraft(id) { it.copy(importing = false) }
                session.releaseUnusedLibraryCopies()
            }
            session.updateDraft(id) { it.copy(importing = false, rejected = r.failures) }
            if (r.rejected.isNotEmpty()) return@launch
            val goal = withAttachments(text, r.added)
            val now = _ui.value
            if (goal.isEmpty() || now.conversationId != id || id in _deleted.value) return@launch
            val currentAttachments = now.attachments
            val draftReplaced = sharedDraftSerial != serialBefore
            val keepNewerAttachments = draftReplaced || currentAttachments != submitted.attachments
            // \u4ea4\u7ed9\u524d\u53f0\u65f6\u4e0d\u770b\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1;\u4e0d\u8d70\u524d\u53f0\u65f6\u7167\u65e7:\u590d\u5236\u671f\u95f4\u5f00\u59cb\u4e86\u522b\u7684\u4efb\u52a1\u5c31\u4e0d\u53d1\u4e86,\u8349\u7a3f\u548c\u9644\u4ef6\u7559\u7740
            val accepted = desk != null || now.composer == ComposerMode.Idle
            if (accepted && desk != null) {
                if (!keepNewerAttachments) vm.drafting.discardSharedDraft()
                claim(id)
                desk.line(id).sendFiles(text, goal, r.added, deskTitle(text, items))
            } else if (accepted) {
                begin(goal, id, clearDraftAttachments = !keepNewerAttachments)
            }
            if (accepted) {
                vm.flushPendingMainModel(id)
                if (!draftReplaced) vm.drafting.discardSharedDraft()
                _ui.update {
                    it.copy(
                        input = if (!draftReplaced && it.input == submitted.input) "" else it.input,
                        quote = if (!draftReplaced && it.quote == submitted.quote) null else it.quote,
                        attachments = if (keepNewerAttachments) currentAttachments else emptyList(),
                    )
                }
                session.releaseUnusedLibraryCopies()
            }
        }
        desk?.line(id)?.trackAttachmentImport(preparing)
        return true
    }

    /** \u5e26\u9644\u4ef6\u90a3\u4ef6\u4efb\u52a1\u5361\u7247\u4e0a\u7684\u6807\u9898:\u7528\u6237\u7684\u8bdd(\u4e0d\u5e26\u5f15\u7528);\u53ea\u53d1\u4e86\u6587\u4ef6\u65f6\u662f\u6587\u4ef6\u540d\u3002 */
    private fun deskTitle(text: String, items: List<PendingAttachment>): String =
        QuoteMessage.words(text).trim().ifBlank { items.joinToString("\u3001") { it.name } }

    /** \u5728\u5bf9\u8bdd [id] \u91cc\u5f00\u59cb\u65b0\u4efb\u52a1 [goal]:\u754c\u9762\u4e0a\u52a0\u4e00\u95ee\u4e00\u7b54,\u4ea4\u7ed9\u670d\u52a1(\u5e76\u884c\u5173\u7740\u3001\u670d\u52a1\u8fd8\u5fd9\u65f6\u6392\u5728\u5b83\u6536\u5c3e\u540e\u9762)\u3002 */
    private fun begin(goal: String, id: String, clearDraftAttachments: Boolean = true) {
        lingerJob?.cancel()
        // \u771f\u6b63\u5f00\u59cb\u4efb\u52a1\u540e,\u8349\u7a3f\u9644\u4ef6\u5df2\u5728\u5de5\u4f5c\u533a,\u53ef\u4ee5\u6e05\u6389\u79c1\u6709\u6682\u5b58\u526f\u672c\u3002
        if (clearDraftAttachments) vm.drafting.discardSharedDraft()
        claim(id)
        // \u4e0a\u4e00\u4e2a\u4efb\u52a1\u6536\u5c3e\u65f6\u5148\u64a4\u5c4f\u518d\u62a5\u7ed3\u675f,\u8fd9\u91cc\u8bfb\u5230\u7684\u5c31\u662f\u65b0\u4efb\u52a1\u5f00\u59cb\u524d\u7684\u6837\u5b50;
        // \u5e76\u884c\u65f6\u90a3\u662f\u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1\u7684\u5c4f,\u65b0\u4efb\u52a1\u8fd8\u6ca1\u6709\u5c4f
        // \u65b0\u6d88\u606f\u5f00\u59cb\u65f6\u4e0d\u80fd\u7ee7\u627f\u4e0a\u4e00\u6b21\u8fd0\u884c\u7684\u5c4f\uff1b\u771f\u6b63\u5efa\u597d\u672c\u6b21\u7684\u5c4f\u540e\u7531 screenOpen \u6253\u5f00\u5c0f\u7a97\u3002
        screenSeen = false
        pipClosed = false
        _ui.update {
            liveIndex = it.exchanges.size
            val nextAttachments = if (clearDraftAttachments) emptyList() else it.attachments
            it.copy(
                conversationId = id,
                exchanges = it.exchanges + Exchange(goal, emptyList(), ExchangeStatus.Working, live = true, startedAt = clock()),
                blocked = null,
                attachments = nextAttachments,
                pip = session.gated(PipUi(visible = true)),
                composer = ComposerMode.Busy,
                // \u8fd9\u4e00\u53e5\u5982\u679c\u672c\u6765\u5728\u6392\u961f\u6761\u4e0a\u4e50\u89c2\u6302\u7740\u3001\u73b0\u5728\u5df2\u7ecf\u5f00\u59cb,\u5c31\u4e0d\u80fd\u518d\u663e\u793a\u4e00\u884c
                queued = it.queued.filterNot { q -> q.text == goal },
            )
        }
        // \u5e76\u884c\u65f6\u670d\u52a1\u5fd9\u7740(\u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1\u5728\u8dd1)\u4e5f\u76f4\u63a5\u4ea4\u7ed9\u5b83
        if (serviceBusy.value && !session.parallel()) {
            // \u7b49\u7740\u7684\u8fd9\u6bb5\u65f6\u95f4\u8bf4\u6e05\u695a\u5728\u7b49\u4ec0\u4e48,\u4e0d\u8ba9\u5b83\u770b\u7740\u50cf\u5361\u4f4f\u4e86;\u4ea4\u7ed9\u670d\u52a1\u540e\u7531\u4efb\u52a1\u81ea\u5df1\u7684\u72b6\u6001\u63a5\u7740\u5199
            _ui.update { ui ->
                val exchanges = ui.exchanges.toMutableList()
                exchanges[liveIndex] = exchanges[liveIndex].copy(line = tr(R.string.chat_wait_previous_task))
                ui.copy(exchanges = exchanges)
            }
            // \u4ea4\u8fc7\u53bb\u65f6\u522b\u5904(\u5b9a\u65f6\u3001\u7535\u8111)\u53ef\u80fd\u521a\u597d\u5148\u5f00\u59cb\u4e86\u4e00\u4e2a:\u670d\u52a1\u628a\u5b83\u6392\u5728\u90a3\u4e2a\u540e\u9762,\u4e0d\u4e22
            pendingStart = scope.launch {
                serviceBusy.first { !it }
                pendingStart = null
                actions.start(goal, id)
                // \u6392\u961f\u9879\u65e9\u5df2\u6301\u4e45\u5316;\u539f\u8bdd\u4efb\u52a1\u6536\u5c3e\u65f6\u670d\u52a1\u6309 FIFO \u53d6\u51fa,\u4e0d\u5728\u8fd9\u91cc\u91cd\u5199\u6216\u62a2\u8dd1
            }
        } else {
            actions.start(goal, id)
        }
    }

    /** \u5f53\u524d\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u65f6,\u628a\u6392\u961f\u7684\u7b2c\u4e00\u4ef6\u5f00\u59cb(\u6392\u961f\u6761\u4e0a\u7684\u300c\u73b0\u5728\u5f00\u59cb\u300d)\u3002 */
    fun startQueued() {
        val id = _ui.value.conversationId ?: return
        actions.drainFollowUps(id)
    }

    /** \u53d6\u6d88\u4e00\u6761\u8fd8\u6ca1\u5f00\u59cb\u7684\u6301\u4e45\u6392\u961f;\u5df2\u7ecf\u8f6e\u5230\u4e86\u8fd4\u56de false\u3002 */
    fun cancelQueued(id: String): Boolean {
        val conversationId = _ui.value.conversationId ?: return false
        if (!actions.cancelFollowUp(conversationId, id)) return false
        _ui.update { it.copy(queued = it.queued.filterNot { q -> q.id == id }) }
        return true
    }

    /**
     * \u53d6\u56de\u4e00\u6761\u6392\u961f:\u5148\u53d6\u6d88,\u6210\u529f\u624d\u628a\u6587\u5b57\u653e\u56de\u8f93\u5165\u6846(\u5f15\u7528\u7167\u65e7\u89e3\u6790)\u3002\u5e26\u5c4f\u5e55/\u9875\u9762\u6807\u8bb0\u7684\u53ea\u80fd\u53d6\u6d88,\u4e0d\u80fd\u7f16\u8f91\u3002
     */
    fun editQueued(id: String): String? {
        val ui = _ui.value
        if (ui.input.isNotBlank() || ui.quote != null || ui.attachments.isNotEmpty() || ui.importing) return null
        val item = ui.queued.firstOrNull { it.id == id } ?: return null
        if (!editableSteer(item.text)) return null
        if (!cancelQueued(id)) return null
        val parsed = QuoteMessage.parse(item.text)
        _ui.update { it.copy(input = parsed.words, quote = parsed.quote) }
        return parsed.words
    }

    fun withdrawSteer(messageId: String): Boolean {
        val ui = _ui.value
        val id = ui.conversationId ?: return false
        val note = ui.exchanges.getOrNull(liveIndex)?.steers?.firstOrNull { it.id == messageId } ?: return false
        if (!note.state.unconsumed || note.remote) return false
        if (!actions.withdrawSteer(id, messageId)) return false
        _ui.update { now -> now.copy(exchanges = now.exchanges.map { ex ->
            ex.copy(steers = ex.steers.map { if (it.id == messageId) it.copy(state = SteerState.Withdrawn) else it })
        }) }
        return true
    }

    fun editSteer(messageId: String): String? {
        val ui = _ui.value
        if (ui.input.isNotBlank() || ui.quote != null || ui.attachments.isNotEmpty() || ui.importing) return null
        val note = ui.exchanges.getOrNull(liveIndex)?.steers?.firstOrNull { it.id == messageId } ?: return null
        if (!editableSteer(note.text) || !withdrawSteer(messageId)) return null
        val parsed = QuoteMessage.parse(note.text)
        _ui.update { it.copy(input = parsed.words, quote = parsed.quote) }
        return parsed.words
    }

    fun dismissBlocked() = _ui.update { it.copy(blocked = null) }

    /** \u505c\u6b62:\u4efb\u52a1\u8fde\u540c\u8fd8\u6ca1\u4ea4\u5230\u5b83\u624b\u91cc\u7684\u63d2\u8bdd\u4e00\u8d77\u4f5c\u5e9f(\u63d2\u8bdd\u4e0d\u518d\u5f53\u6210\u4e0b\u4e00\u4ef6\u4e8b)\u3002 */
    fun cancel() {
        _ui.update { ui ->
            val exchanges = ui.exchanges.toMutableList()
            if (liveIndex in exchanges.indices) exchanges[liveIndex] = exchanges[liveIndex].let { ex ->
                ex.copy(steers = ex.steers.map { if (it.state.unconsumed) it.copy(state = SteerState.Cancelled) else it })
            }
            ui.copy(exchanges = exchanges)
        }
        val pending = pendingStart
        if (pending == null || !pending.isActive) {
            // \u8fd9\u4e2a\u5bf9\u8bdd\u5728\u670d\u52a1\u91cc\u6709\u4efb\u52a1(\u5728\u8dd1\u6216\u6392\u7740\u961f)\u5c31\u53ea\u505c\u5b83:\u4e0d\u5e26\u7f16\u53f7\u7684\u505c\u6b62\u6309\u670d\u52a1\u663e\u793a\u4e2d\u7684\u4efb\u52a1\u7b97,
            // \u8fd9\u6761\u8fd8\u6392\u5728\u522b\u5904\u5f00\u59cb\u7684\u4efb\u52a1\u540e\u9762\u65f6,\u505c\u6389\u7684\u4f1a\u662f\u90a3\u4e2a\u4efb\u52a1
            val id = _ui.value.conversationId
            if (id != null && id in activeConversations.value) actions.cancelIn(id) else act({ actions.cancel() }) { actions.cancelIn(it) }
            return
        }
        // \u4efb\u52a1\u8fd8\u6ca1\u4ea4\u7ed9\u670d\u52a1:\u4f5c\u5e9f\u8fd9\u6b21\u5f00\u59cb;\u670d\u52a1\u91cc\u6b63\u5728\u6536\u5c3e\u7684\u662f\u4e0a\u4e00\u4e2a\u4efb\u52a1,\u4e0d\u53bb\u78b0\u5b83
        pending.cancel()
        pendingStart = null
        _ui.update { ui ->
            val exchanges = ui.exchanges.toMutableList()
            if (liveIndex in exchanges.indices) exchanges[liveIndex] = exchanges[liveIndex].copy(status = ExchangeStatus.Cancelled())
            // \u660e\u786e\u6392\u961f\u7684\u4e0b\u4e00\u4ef6\u6709\u72ec\u7acb\u6301\u4e45\u751f\u547d\u5468\u671f,\u53d6\u6d88\u539f\u8bdd\u5f00\u59cb\u4e5f\u4e0d\u5220\u5b83\u3002
            ui.copy(exchanges = exchanges, pip = PipUi(), composer = ComposerMode.Idle)
        }
        liveIndex = -1
    }

    fun resume() = act({ actions.resume() }) { actions.resumeIn(it) }

    fun takeOver() = act({ actions.takeOver() }) { actions.takeOverIn(it) }

    fun handBack() = act({ actions.handBack() }) { actions.handBackIn(it) }

    fun finishedMyself() = act({ actions.finishedMyself() }) { actions.finishedMyselfIn(it) }

    fun skip() = act({ actions.skip() }) { actions.skipIn(it) }

    fun answer(text: String) = act({ actions.answer(text) }) { actions.answerIn(it, text) }

    fun approve(key: Int) = act({ actions.approve(key) }) { actions.approveIn(it, key) }

    fun decline(key: Int) = act({ actions.decline(key) }) { actions.declineIn(it, key) }

    /**
     * \u5e94\u7528\u5185\u7684\u6309\u94ae:\u5f00\u5173\u5173\u7740\u65f6\u4f5c\u7528\u4e8e\u670d\u52a1\u663e\u793a\u4e2d\u7684\u4efb\u52a1(M1);\u5e76\u884c\u65f6\u5e26\u4e0a\u6309\u4e0b\u90a3\u4e00\u523b\u5c4f\u4e0a\u7684\u5bf9\u8bdd,\u53ea\u4f5c\u7528\u4e8e\u5b83\u7684\u4efb\u52a1,
     * \u8fd9\u4e2a\u5bf9\u8bdd\u6ca1\u6709\u4efb\u52a1\u5c31\u4e0d\u53d1\u3002
     */
    private inline fun act(serial: () -> Unit, scoped: (String) -> Unit) {
        if (!session.parallel()) return serial()
        val id = _ui.value.conversationId ?: return
        if (id in activeConversations.value) scoped(id)
    }

    fun expandPip() = _ui.update { if (it.pip.visible) it.copy(pip = it.pip.copy(expanded = true)) else it }

    /** \u8981\u4f60\u5904\u7406\u65f6\u70b9\u753b\u4e2d\u753b:\u6536\u8d77\u5b83,\u7531\u754c\u9762\u6eda\u5230\u8981\u4f60\u5904\u7406\u7684\u90a3\u5f20\u5361\u7247\u3002 */
    fun attendPip() = collapsePip()

    fun collapsePip() = _ui.update { it.copy(pip = it.pip.copy(expanded = false)) }

    /** \u7528\u6237\u5173\u6389\u8fd9\u4e2a\u4efb\u52a1\u7684\u5c0f\u753b\u9762:\u53ea\u7559\u53f3\u4e0b\u89d2\u7684\u5c0f\u6309\u94ae,\u8fd9\u4e2a\u4efb\u52a1\u7ed3\u675f\u524d\u4e0d\u518d\u81ea\u5df1\u6d6e\u51fa\u6765\u3002 */
    fun closePip() {
        if (liveIndex < 0) return
        pipClosed = true
        _ui.update { it.copy(pip = session.gated(it.pip)) }
    }

    /** \u70b9\u5c0f\u6309\u94ae:\u628a\u8fd9\u4e2a\u4efb\u52a1\u7684\u5c0f\u753b\u9762\u518d\u6253\u5f00\u3002 */
    fun reopenPip() {
        pipClosed = false
        _ui.update { it.copy(pip = session.gated(it.pip)) }
    }

    /** \u6d6e\u5c42\u7684\u58f0\u97f3\u5f00\u5173:\u53ea\u53d1\u771f\u5b9e\u97f3\u9891\u52a8\u4f5c,\u65b9\u5411\u7531\u4efb\u52a1\u91cc\u7684\u771f\u5b9e\u8bb0\u5f55\u5b9a,\u4e0d\u5728\u754c\u9762\u4f2a\u9020\u5f00\u5173\u72b6\u6001\u3002 */
    fun togglePipSound() {
        val id = _ui.value.conversationId ?: return
        actions.togglePipSoundIn(id)
    }

    /** \u5206\u4eab\u5207\u8d70\u524d,\u628a\u4ecd\u5728\u7b49\u4e32\u884c\u670d\u52a1\u7a7a\u95f2\u7684\u539f\u4efb\u52a1\u4ea4\u7ed9\u670d\u52a1\u6392\u961f;\u53ea\u53d6\u6d88\u754c\u9762\u91cc\u7684\u7b49\u5f85\u534f\u7a0b,\u4e0d\u53d6\u6d88\u4efb\u52a1\u3002 */
    fun handOffPendingStart() {
        val pending = pendingStart?.takeIf { it.isActive } ?: return
        val id = _ui.value.conversationId
        val live = _ui.value.exchanges.getOrNull(liveIndex)
        pendingStart = null
        pending.cancel()
        if (id == null || live == null) return
        actions.start(live.goal, id)
    }
}
