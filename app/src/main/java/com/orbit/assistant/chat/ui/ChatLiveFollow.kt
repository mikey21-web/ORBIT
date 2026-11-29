package com.orbit.assistant.chat.ui
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import com.orbit.assistant.task.unconsumed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.orbit.assistant.chat.ui.ChatReduce.actionsOf
import com.orbit.assistant.chat.ui.ChatReduce.active
import com.orbit.assistant.chat.ui.ChatReduce.needsUser
import com.orbit.assistant.chat.ui.ChatReduce.reduce
import com.orbit.assistant.chat.ui.ChatReduce.rows
import com.orbit.assistant.chat.ui.ChatReduce.state
import com.orbit.assistant.settings.ui.models.refresh

/** \u8ddf\u7740\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1:\u72b6\u6001\u3001\u6b65\u9aa4\u3001\u6587\u4ef6\u3001\u63d2\u8bdd\u7684\u53bb\u5411,\u5207\u8d70\u65f6\u505c\u5230\u4e00\u8fb9,\u5207\u56de\u6765\u63a5\u4e0a\u3002 */
internal class ChatLiveFollow(private val vm: ChatViewModel, private val session: ChatSession) {
    private var autoReadKey by session::autoReadKey
    private val _ui = session._ui
    private val _deleted = session._deleted
    private val parked = session.parked
    private val parkedJobs = session.parkedJobs
    private var liveIndex by session::liveIndex
    private var lingerJob by session::lingerJob
    private var pendingStart by session::pendingStart
    private var screenSeen by session::screenSeen
    private var pipClosed by session::pipClosed
    private val scope = vm.scope
    private val takeoverStage = vm.takeoverStage
    private val actions = vm.actions
    private val appLabel = vm.appLabel
    private val screenOpen = vm.screenOpen
    private val endedRunId = vm.endedRunId
    private val liveRunId = vm.liveRunId
    private val endedRunIds = vm.endedRunIds
    private val shownTask = vm.shownTask
    private val activeConversations = vm.activeConversations
    private val runGoal = vm.runGoal
    private val runState = vm.runState
    private val runNotes = vm.runNotes
    private val sharedFiles = vm.sharedFiles
    private val generatedAudios = vm.generatedAudios
    private val generatedPhotos = vm.generatedPhotos
    private val generatedVideos = vm.generatedVideos
    private val toolLabels = vm.toolLabels
    private val activities = vm.activities
    private val steers = vm.steers
    private val clock = vm.clock
    private val autoRead = vm.autoRead

    private fun maybeAutoRead(ex: Exchange) {
        if (!autoRead.value) return
        val status = ex.status as? ExchangeStatus.Done ?: return
        val key = ex.runId ?: "${ex.startedAt}-${status.answer.hashCode()}"
        if (key == autoReadKey) return
        autoReadKey = key
        vm.speak(status.answer)
    }

    /** \u628a\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u6b63\u5728\u8ddf\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u505c\u5230\u4e00\u8fb9(\u6362\u5230\u522b\u7684\u5bf9\u8bdd\u4e4b\u524d\u8c03\u7528)\u3002 */
    fun parkLive() {
        val ui = _ui.value
        val id = ui.conversationId ?: return
        val live = ui.exchanges.getOrNull(liveIndex) ?: return
        if (!live.status.active() || (id !in activeConversations.value && pendingStart?.isActive != true)) return
        parked[id] = Parked(live, screenSeen, pipClosed)
        parkedJobs.remove(id)?.cancel()
        val flow = runState(id) ?: return
        parkedJobs[id] = scope.launch {
            flow.collect { s ->
                if (!s.active()) {
                    if (s != TaskState.Idle) { parked.remove(id); parkedJobs.remove(id)?.cancel() }
                    return@collect
                }
                parked[id]?.let { p -> parked[id] = Parked(reduce(p.exchange, s, appLabel, toolLabels::label), p.screenSeen, p.pipClosed) }
            }
        }
    }

    fun unpark(id: String): Parked? {
        parkedJobs.remove(id)?.cancel()
        return parked.remove(id)
    }

    fun onActivities(list: List<RunEvent.Activity>) {
        if (liveIndex < 0) return
        _ui.update { ui ->
            val exchanges = ui.exchanges.toMutableList()
            if (liveIndex in exchanges.indices) {
                val ex = exchanges[liveIndex].copy(activities = list)
                exchanges[liveIndex] = ex.copy(
                    steps = rows(ex, toolLabels::label, appLabel),
                    stepActions = actionsOf(list, appLabel, toolLabels::label),
                )
            }
            ui.copy(exchanges = exchanges)
        }
    }

    /**
     * \u63d2\u8bdd\u7684\u53bb\u5411\u6309\u7f16\u53f7\u6539\u5230\u5b83\u6240\u5728\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u4e0a(\u4efb\u52a1\u6536\u5c3e\u540e\u5b83\u53ef\u80fd\u5df2\u7ecf\u4e0d\u662f\u5728\u8ddf\u7684\u90a3\u6761)\u3002
     * \u522b\u5904(\u60ac\u6d6e\u80f6\u56ca)\u63d2\u7ed9\u6b63\u5728\u8ddf\u7684\u4efb\u52a1\u7684\u8bdd,\u8fd9\u91cc\u8fd8\u6ca1\u6709\u7684,\u6302\u5230\u6b63\u5728\u8ddf\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u4e0b\u9762\u3002
     */
    fun onSteers(list: List<SteerNote>) {
        val byId = list.associateBy { it.id }
        _ui.update { ui ->
            val shown = ui.exchanges.flatMap { ex -> ex.steers.map { it.id } }.toSet()
            val added = list.filter { it.id !in shown }
            ui.copy(exchanges = ui.exchanges.mapIndexed { i, ex ->
                val updated = if (ex.steers.none { it.id in byId }) ex
                    else ex.copy(steers = ex.steers.map { n -> byId[n.id]?.let { n.copy(state = it.state, interrupted = it.interrupted ?: n.interrupted, finished = it.finished ?: n.finished) } ?: n })
                if (i == liveIndex && added.isNotEmpty() && ex.status.active()) updated.copy(steers = updated.steers + added) else updated
            })
        }
    }

    fun onAudios(audios: List<com.orbit.assistant.core.chat.GeneratedAudio>) {
        if (liveIndex < 0) return
        _ui.update { ui ->
            val exchanges = ui.exchanges.toMutableList()
            if (liveIndex in exchanges.indices) exchanges[liveIndex] = exchanges[liveIndex].copy(audios = audios)
            ui.copy(exchanges = exchanges)
        }
    }

    fun onSharedFiles(files: List<SharedFile>) {
        if (liveIndex < 0) return
        _ui.update { ui ->
            val exchanges = ui.exchanges.toMutableList()
            if (liveIndex in exchanges.indices) exchanges[liveIndex] = exchanges[liveIndex].copy(files = files)
            ui.copy(exchanges = exchanges)
        }
    }

    fun onPhotos(photos: List<com.orbit.assistant.core.chat.GeneratedPhoto>) {
        if (liveIndex < 0) return
        _ui.update { ui ->
            val exchanges = ui.exchanges.toMutableList()
            if (liveIndex in exchanges.indices) exchanges[liveIndex] = exchanges[liveIndex].copy(photos = photos)
            ui.copy(exchanges = exchanges)
        }
    }

    fun onVideos(videos: List<com.orbit.assistant.core.chat.GeneratedVideo>) {
        if (liveIndex < 0) return
        _ui.update { ui ->
            val exchanges = ui.exchanges.toMutableList()
            if (liveIndex in exchanges.indices) exchanges[liveIndex] = exchanges[liveIndex].copy(videos = videos)
            ui.copy(exchanges = exchanges)
        }
    }

    fun onScreenOpened() {
        if (liveIndex < 0 || screenSeen) return
        screenSeen = true
        _ui.update { ui ->
            val live = ui.exchanges.getOrNull(liveIndex)
            if (live != null && live.status.active()) ui.copy(pip = session.gated(ui.pip.copy(visible = true))) else ui
        }
    }

    /**
     * \u53ea\u6536\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u7684\u72b6\u6001;\u754c\u9762\u521a\u8d77\u6765\u8fd8\u6ca1\u6709\u5bf9\u8bdd\u65f6\u63a5\u4e0a\u6b63\u5728\u8dd1\u7684\u90a3\u4e2a(\u8fde\u540c\u90a3\u4e2a\u5bf9\u8bdd\u5b58\u4e0b\u7684\u8f6e\u6b21)\u3002
     * \u670d\u52a1\u6362\u53bb\u663e\u793a\u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1(\u522b\u5904\u521a\u5f00\u59cb\u4e86\u4e00\u4e2a)\u65f6,\u8fd9\u91cc\u6b63\u5728\u8ddf\u7684\u4efb\u52a1\u8fd8\u5728\u8dd1\u5c31\u8ba9\u670d\u52a1\u663e\u793a\u56de\u6765,\u4e0d\u8ba9\u5b83\u505c\u5728\u534a\u8def\u3002
     */
    fun onShown(conversationId: String, s: TaskState) {
        // \u5220\u6389\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1\u6b63\u5728\u505c\u4e0b:\u4e0d\u63a5\u5230\u5c4f\u4e0a
        if (conversationId in _deleted.value) return
        val current = _ui.value.conversationId
        when {
            current == null -> {
                if (!s.active()) return
                _ui.update {
                    it.copy(
                        conversationId = conversationId,
                        exchanges = session.saved(conversationId),
                        projectId = session.projectFor(conversationId),
                    )
                }
            }
            current != conversationId -> {
                val live = _ui.value.exchanges.getOrNull(liveIndex)
                if (live != null && live.status.active() && current in activeConversations.value && pendingStart?.isActive != true) actions.show(current)
                return
            }
        }
        onState(s)
    }

    /**
     * \u63a5\u4e0a\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1(\u4e0d\u8bba\u4ece\u54ea\u91cc\u5f00\u59cb\u7684:\u8fd9\u91cc\u3001\u60ac\u6d6e\u80f6\u56ca\u3001\u5b9a\u65f6\u4efb\u52a1)\u3002\u6ca1\u5728\u8ddf\u65f6\u5148\u6446\u597d\u90a3\u4e00\u95ee\u4e00\u7b54
     * (\u5207\u8d70\u65f6\u505c\u7740\u7684 [p],\u6216\u6309\u4efb\u52a1\u7684\u539f\u8bdd\u65b0\u8d77\u4e00\u6761),\u518d\u8ba9\u670d\u52a1\u663e\u793a\u5b83,\u5e76\u6309\u670d\u52a1\u6b64\u523b\u5bf9\u5916\u7684\u5404\u9879\u8865\u9f50\u3002
     */
    fun follow(conversationId: String, p: Parked? = null) {
        val fresh = liveIndex < 0
        if (fresh) {
            // \u5148\u628a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u6446\u597d,\u518d\u8ba9\u670d\u52a1\u663e\u793a\u5b83:\u670d\u52a1\u4e00\u6362\u663e\u793a,\u72b6\u6001\u53ef\u80fd\u5f53\u573a\u5c31\u9001\u8fdb\u6765(onShown),
            // \u90a3\u65f6\u8fd9\u4e00\u95ee\u4e00\u7b54\u5fc5\u987b\u5df2\u7ecf\u5728,\u4e0d\u7136\u4f1a\u53e6\u8d77\u4e00\u6761\u6ca1\u6709\u539f\u8bdd\u7684
            val live = p?.exchange ?: Exchange(runGoal(conversationId).orEmpty(), emptyList(), ExchangeStatus.Working, live = true, startedAt = clock())
            screenSeen = p?.screenSeen ?: false
            pipClosed = p?.pipClosed ?: false
            _ui.update {
                liveIndex = it.exchanges.size
                it.copy(exchanges = it.exchanges + live, composer = ComposerMode.Busy, pip = session.gated(PipUi(visible = true)),
                    queued = it.queued.filterNot { q -> q.text == live.goal })
            }
        }
        actions.show(conversationId)
        val shown = shownTask.value?.takeIf { it.first == conversationId } ?: return
        // \u6b63\u5728\u8ddf\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u4e0d\u62ff\u670d\u52a1\u91cc\u5df2\u6536\u5c3e\u7684\u72b6\u6001\u53bb\u7ed3\u675f\u5b83(\u90a3\u53ef\u80fd\u662f\u4e0a\u4e00\u4e2a\u4efb\u52a1\u7684)
        if (!fresh && !shown.second.active()) return
        // \u670d\u52a1\u5bf9\u5916\u7684\u8fd9\u51e0\u9879\u6b64\u523b\u90fd\u662f\u8fd9\u4e2a\u4efb\u52a1\u7684\u4e86:\u6309\u5b83\u4eec\u8865\u9f50(\u72b6\u6001\u6d41\u53ea\u5728\u53d8\u5316\u65f6\u9001,\u5207\u8fc7\u6765\u4e0d\u4e00\u5b9a\u518d\u9001\u4e00\u6b21)
        if (!screenSeen && screenOpen.value) screenSeen = true
        _ui.update { it.copy(takeoverStage = takeoverStage.value) }
        onSharedFiles(sharedFiles.value)
        onAudios(generatedAudios.value)
        onPhotos(generatedPhotos.value)
        onVideos(generatedVideos.value)
        onActivities(activities.value)
        onSteers(steers.value)
        onState(shown.second)
    }

    /**
     * \u5bf9\u8bdd\u9875\u91cd\u65b0\u770b\u5f97\u89c1\u65f6(\u56de\u5230\u524d\u53f0\u3001\u4ece\u522b\u7684\u9875\u9762\u56de\u6765):\u522b\u5904\u5b58\u8fdb\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u8f6e\u6b21\u8865\u4e0a;
     * \u8fd9\u4e2a\u5bf9\u8bdd\u6709\u4efb\u52a1\u5728\u8dd1(\u4ece\u60ac\u6d6e\u80f6\u56ca\u3001\u5b9a\u65f6\u4efb\u52a1\u5f00\u59cb\u7684)\u800c\u8fd9\u91cc\u6ca1\u5728\u8ddf,\u6216\u670d\u52a1\u663e\u793a\u7684\u6362\u6210\u4e86\u522b\u7684\u4efb\u52a1,\u5c31\u63a5\u4e0a\u5b83\u3002
     */
    fun refresh() {
        session.refreshParallel()
        val id = _ui.value.conversationId ?: return
        syncSaved(id)
        if (id !in activeConversations.value) { actions.drainFollowUps(id); return }
        if (pendingStart?.isActive == true) return
        // \u5f00\u5173\u5173\u7740\u3001\u8fd9\u91cc\u6ca1\u5728\u8ddf\u4efb\u52a1\u65f6\u6362\u5bf9\u8bdd\u8981\u7b49\u4efb\u52a1\u7ed3\u675f:\u90a3\u65f6\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u5c31\u662f\u670d\u52a1\u91cc\u552f\u4e00\u5728\u8dd1\u7684
        follow(id, if (session.parallel()) unpark(id) else null)
    }

    /**
     * \u5b58\u50a8\u91cc\u8fd9\u4e2a\u5bf9\u8bdd\u53d8\u4e86(\u522b\u5904\u8dd1\u5b8c\u5b58\u8fdb\u4e00\u8f6e\u3001\u6539\u4e86\u67d0\u4e00\u8f6e):\u5c4f\u4e0a\u6309\u5b58\u4e0b\u7684\u90a3\u4efd\u91cd\u6392\u3002\u8fd9\u91cc\u8ddf\u8fc7\u7684\u90a3\u51e0\u8f6e\u6309\u8fd0\u884c\u7f16\u53f7\u8ba4
     * (\u6ca1\u6709\u7f16\u53f7\u7684\u6309\u539f\u8bdd),\u7528\u8fd9\u91cc\u7684\u90a3\u4efd(\u5e26\u6b65\u9aa4\u548c\u7528\u65f6),\u4e0d\u91cd\u590d;\u8fd8\u6ca1\u5b58\u8fdb\u53bb\u7684\u63a5\u5728\u540e\u9762;\u6b63\u5728\u8ddf\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u7559\u5728\u6700\u540e\u3002
     */
    fun syncSaved(conversationId: String) {
        val stored = session.saved(conversationId)
        _ui.update { ui ->
            if (ui.conversationId != conversationId) return@update ui
            val live = ui.exchanges.getOrNull(liveIndex)
            val tracked = ui.exchanges.filterIndexed { i, ex -> ex.live && i != liveIndex }.toMutableList()
            // \u4ece\u6700\u8fd1\u7684\u5f80\u524d\u914d:\u540c\u4e00\u53e5\u539f\u8bdd\u8bf4\u8fc7\u597d\u51e0\u6b21\u65f6,\u914d\u4e0a\u7684\u662f\u6700\u8fd1\u90a3\u6b21
            val merged = stored.asReversed().map { s ->
                val mine = tracked.lastOrNull { if (s.runId != null) it.runId == s.runId else it.runId == null && it.goal == s.goal }
                    ?: return@map s
                tracked.remove(mine)
                // \u505c\u6b62\u540e\u8865\u4e0a\u7684\u4ea4\u4ee3\u8bb0\u5728\u5b58\u4e0b\u7684\u90a3\u4efd\u91cc
                val m = if (mine.status is ExchangeStatus.Cancelled && s.status is ExchangeStatus.Cancelled && s.status.summary != null) mine.copy(status = s.status) else mine
                // \u7559\u9875\u7684\u8bb0\u5f55(\u7559\u4e0b\u7684\u7ad9\u70b9\u3001\u540e\u6765\u5173\u6389\u7684\u539f\u56e0)\u4e5f\u53ea\u5728\u5b58\u4e0b\u7684\u90a3\u4efd\u91cc
                val k = if (s.keptPage != null) m.copy(keptPage = s.keptPage, keptPageClosed = s.keptPageClosed) else m
                if (k.goal.isEmpty()) k.copy(goal = s.goal) else k
            }.asReversed()
            val exchanges = merged + tracked + listOfNotNull(live)
            if (exchanges == ui.exchanges) return@update ui
            liveIndex = if (live != null) exchanges.lastIndex else -1
            ui.copy(exchanges = exchanges)
        }
    }

    fun onState(s: TaskState) {
        if (liveIndex < 0) {
            // \u4efb\u52a1\u4e0d\u662f\u4ece\u8fd9\u91cc\u5f00\u59cb\u7684(\u6bd4\u5982\u754c\u9762\u91cd\u5efa\u524d\u5c31\u5728\u8dd1):\u63a5\u7740\u663e\u793a,\u53ea\u662f\u6ca1\u6709\u7528\u6237\u90a3\u53e5\u8bdd
            if (!s.active()) return
            screenSeen = screenOpen.value
            pipClosed = false
            _ui.update {
                liveIndex = it.exchanges.size
                // \u539f\u8bdd\u3001\u6587\u4ef6\u6309\u5bf9\u8bdd\u53d6:\u8fd9\u6761\u72b6\u6001\u5c5e\u4e8e\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1
                val goal = it.conversationId?.let(runGoal).orEmpty()
                val files = if (session.ownTask()) sharedFiles.value else emptyList()
                val audios = if (session.ownTask()) generatedAudios.value else emptyList()
                val photos = if (session.ownTask()) generatedPhotos.value else emptyList()
                val videos = if (session.ownTask()) generatedVideos.value else emptyList()
                val ex = Exchange(goal, emptyList(), ExchangeStatus.Working, live = true, files = files, audios = audios, photos = photos, videos = videos, startedAt = clock())
                it.copy(exchanges = it.exchanges + ex,
                    queued = it.queued.filterNot { q -> q.text == goal })
            }
        }
        _ui.update { ui ->
            val old = ui.exchanges[liveIndex]
            val ex = reduce(withGoal(old, ui.conversationId), s, appLabel, toolLabels::label).let {
                if (it.status.active() || !old.status.active()) {
                    // \u8dd1\u7684\u65f6\u5019\u5c31\u6302\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u7684\u7f16\u53f7,\u300c\u8fd0\u884c\u8fc7\u7a0b\u300d\u5f53\u573a\u53ef\u7528;\u7ed3\u675f\u90a3\u4e00\u4e0b\u4ecd\u8d70\u4e0b\u9762\u90a3\u4e00\u652f
                    val live = if (it.status.active() && it.runId == null) ui.conversationId?.let(liveRunId) else null
                    if (live != null) it.copy(runId = live) else it
                }
                // \u6536\u5c3e\u65f6\u8fd8\u6ca1\u4ea4\u5230\u4efb\u52a1\u624b\u91cc\u7684\u63d2\u8bdd:\u670d\u52a1\u628a\u5b83\u5f53\u6210\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4e0b\u4e00\u4ef6\u4e8b
                else session.withSummarizing(session.withNotes(it.copy(runId = endedRunFor(ui.conversationId), elapsedMs = elapsedOf(old),
                    steers = it.steers.map { n -> if (n.state.unconsumed) n.copy(state = SteerState.Next) else n }), runNotes.value))
            }
            val exchanges = ui.exchanges.toMutableList().also { it[liveIndex] = ex }
            ui.copy(
                exchanges = exchanges,
                pip = session.gated(pipFor(ui.pip, old.status, ex)),
                composer = when {
                    ex.status is ExchangeStatus.NeedsInput -> ComposerMode.Answer
                    ex.status.active() -> ComposerMode.Busy
                    else -> ComposerMode.Idle
                },
            )
        }
        _ui.value.exchanges.getOrNull(liveIndex)?.let(::maybeAutoRead)
        if (!s.active() && s != TaskState.Idle) {
            liveIndex = -1
            // \u8fd9\u4e00\u8f6e\u53ef\u80fd\u5df2\u5148\u4e00\u6b65\u5b58\u8fdb\u5bf9\u8bdd\u3001\u8865\u5230\u4e86\u5c4f\u4e0a:\u6309\u8fd0\u884c\u7f16\u53f7\u5e76\u6210\u4e00\u6761
            _ui.value.conversationId?.let(::syncSaved)
            if (s is TaskState.Succeeded) {
                lingerJob = scope.launch {
                    delay(ChatViewModel.DONE_LINGER_MS)
                    _ui.update { it.copy(pip = it.pip.copy(visible = false, expanded = false)) }
                }
            }
        }
    }

    /** \u6b63\u5728\u8ddf\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u8fd8\u6ca1\u6709\u539f\u8bdd(\u63a5\u4e0a\u522b\u5904\u5f00\u59cb\u7684\u4efb\u52a1\u65f6\u5b83\u8fd8\u6ca1\u767b\u8bb0):\u6309\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u8865\u4e0a\u3002 */
    fun fillGoal() = _ui.update { ui ->
        val ex = ui.exchanges.getOrNull(liveIndex) ?: return@update ui
        val filled = withGoal(ex, ui.conversationId)
        if (filled === ex) ui else ui.copy(exchanges = ui.exchanges.toMutableList().also { it[liveIndex] = filled })
    }

    private fun withGoal(ex: Exchange, conversationId: String?): Exchange {
        if (ex.goal.isNotEmpty() || !ex.status.active()) return ex
        return conversationId?.let(runGoal)?.takeIf(String::isNotEmpty)?.let { ex.copy(goal = it) } ?: ex
    }

    private fun elapsedOf(ex: Exchange): Long? = ex.startedAt.takeIf { it > 0 }?.let { (clock() - it).coerceAtLeast(0) }

    private fun endedRunFor(conversationId: String?): String? {
        // \u6ca1\u6709\u5bf9\u8bdd\u7f16\u53f7(\u63a5\u4e0a\u754c\u9762\u91cd\u5efa\u524d\u5c31\u5728\u8dd1\u7684\u4efb\u52a1)\u65f6\u53ea\u80fd\u7528\u663e\u793a\u4e2d\u7684\u90a3\u4e2a
        val byConversation = endedRunIds ?: return endedRunId.value
        return if (conversationId == null) endedRunId.value else byConversation.value[conversationId]
    }

    private fun pipFor(old: PipUi, before: ExchangeStatus, ex: Exchange): PipUi {
        val st = ex.status
        return when (st) {
            is ExchangeStatus.Done -> PipUi(true, PipMode.Done, false)
            is ExchangeStatus.Failed, is ExchangeStatus.Cancelled -> PipUi()
            else -> {
                val needs = st.needsUser()
                // \u53ea\u6709\u63a5\u7ba1\u521a\u5f00\u59cb\u65f6\u81ea\u52a8\u5c55\u5f00(\u63d0\u95ee\u3001\u6682\u505c\u8981\u8ba9\u8f93\u5165\u6846\u548c\u5361\u7247\u6309\u94ae\u7559\u5728\u773c\u524d);\u63a5\u7ba1\u7ed3\u675f\u65f6\u6536\u8d77;
                // \u540c\u4e00\u6b21\u63a5\u7ba1\u91cc\u7528\u6237\u6536\u8d77\u540e\u4e0d\u518d\u5f39\u5f00
                val takeover = st is ExchangeStatus.NeedsTakeover
                val wasTakeover = before is ExchangeStatus.NeedsTakeover
                val expanded = when {
                    takeover && !wasTakeover -> true
                    !takeover && wasTakeover -> false
                    else -> old.expanded
                }
                PipUi(true, if (needs) PipMode.NeedsYou else PipMode.Running, expanded)
            }
        }
    }
}
