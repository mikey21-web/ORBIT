package com.orbit.assistant.capsule

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.orbit.assistant.chat.ConversationStore
import kotlinx.coroutines.withContext
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.task.TaskService.Companion.isActive
import com.orbit.assistant.chat.ui.ScreenCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import com.orbit.assistant.capsule.CapsuleController.Companion.IME_SHRINK_JUMP_DP

// \u80f6\u56ca:\u7a7a\u95f2\u5bf9\u8bdd\u7684\u52a0\u8f7d\u3001\u7ffb\u5386\u53f2\u4e0e\u5b9a\u65f6\u6de1\u51fa
/** \u70b9\u5f00\u7a7a\u95f2\u56fe\u6807:\u5148\u8bfb\u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd([loadIdle]),\u518d\u5c55\u5f00(\u6765\u56de\u7531 [updateThread] \u8bfb)\u3002 */
internal fun CapsuleController.openIdle() {
    scope.launch {
        idle = loadIdle()
        open()
        refresh()
    }
}

/**
 * \u7a7a\u95f2\u5361\u7247\u63a5\u7740\u7684\u90a3\u6bb5\u5bf9\u8bdd:\u7528\u6237\u5728 App \u91cc\u6240\u5728\u7684\u90a3\u4e2a,\u6ca1\u6709\u8bb0\u5f55\u65f6\u63a5\u7740\u6700\u8fd1\u90a3\u4e2a(\u89c1 [CapsuleIdle]);\u4e00\u4e2a\u90fd\u6ca1\u6709\u65f6\u5f00\u65b0\u5bf9\u8bdd\u3002
 * \u4e0d\u6309\u5bf9\u8bdd\u6587\u4ef6\u7684\u65f6\u95f4\u731c:\u65b0\u5f00\u7684\u5bf9\u8bdd\u8fd8\u6ca1\u6709\u6587\u4ef6,\u731c\u5230\u7684\u662f\u4e0a\u4e00\u4e2a\u3002
 */
internal suspend fun CapsuleController.loadIdle(): CardView.Chat = withContext(Dispatchers.IO) {
    runCatching {
        val store = ConversationStore.shared(context)
        val recent = store.list().firstOrNull()?.let { CardView.Chat(it.id, title = it.title?.let(ScreenCopy::plain)) }
        CapsuleIdle.chat(store.currentChat(), recent) { id ->
            // \u548c\u4fa7\u680f\u4e00\u6837:\u7528\u6237\u8d77\u7684\u540d\u5b57\u6216\u7b2c\u4e00\u53e5\u8bdd
            (store.title(id) ?: store.turns(id).firstOrNull()?.userText)?.let(ScreenCopy::plain)
        }
    }.getOrElse { CardView.Chat(null) }
}

/**
 * \u5bf9\u8bdd\u5361\u7247\u8981\u7684\u6765\u56de:\u6362\u4e86\u5bf9\u8bdd\u4ece\u5934\u8bfb(\u5148\u8bfb\u6700\u8fd1 [CapsuleThreads.PAGE] \u8f6e);\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4efb\u52a1\u51fa\u73b0\u3001\u7ed3\u675f\u3001\u62ff\u6389\u65f6\u91cd\u8bfb\u8bb0\u4e0b\u7684\u8f6e\u6b21
 * (\u4efb\u52a1\u7ed3\u675f\u540e\u90a3\u4e00\u8f6e\u624d\u8bb0\u8fdb\u5bf9\u8bdd);\u5176\u4f59\u65f6\u5019\u53ea\u6309\u6b64\u523b\u7684\u4efb\u52a1\u91cd\u6392(\u5728\u56de\u7b54\u7684\u5b57\u8ddf\u7740\u957f)\u3002\u4e0d\u662f\u5bf9\u8bdd\u5361\u7247\u65f6\u6e05\u6389\u3002
 */
internal fun CapsuleController.updateThread(chat: CardView.Chat?, runs: List<CapsuleRun>) {
    val id = chat?.target
    if (id == null) {
        threadJob?.cancel()
        threadOf = null
        past = null
        threadMark = null
        shownTurns = CapsuleThreads.PAGE
        // \u7a7a\u95f2\u5361\u7247\u7684\u65b0\u5bf9\u8bdd:\u6765\u56de\u662f\u7a7a\u7684
        thread = if (chat != null) ChatThread(emptyList()) else null
        return
    }
    val mark = runs.filter { it.conversationId == id }.map { it.key to it.state.isActive() }
    if (id != threadOf) {
        threadOf = id
        past = null
        shownTurns = CapsuleThreads.PAGE
        thread = null
    }
    if (mark != threadMark) {
        threadMark = mark
        loadPast(id)
    }
    rebuildThread()
}

/** \u6309\u8bb0\u4e0b\u7684\u8f6e\u6b21\u548c\u5361\u7247\u91cc\u6b64\u523b\u7684\u4efb\u52a1\u6392\u51fa\u6765\u56de;\u8bb0\u4e0b\u7684\u8fd8\u6ca1\u8bfb\u5230\u65f6\u5148\u7a7a\u7740\u3002 */
internal fun CapsuleController.rebuildThread() {
    val id = threadOf ?: return
    val p = past ?: return
    val live = CapsuleThreads.liveTail(model.cardRuns(), id, p.mapNotNull { it.turn.runId }.toSet())
    val built = CapsuleThreads.build(p, shownTurns, live, tasks.summarizing.value) { CapsuleThreads.places(it.run.exchange?.activities.orEmpty(), ::appLabel) }
    thread = pastTitle?.let { built.copy(title = it) } ?: built
}

/** \u540e\u53f0\u8bfb\u5bf9\u8bdd [id] \u8bb0\u4e0b\u7684\u8f6e\u6b21,\u8fde\u540c\u8981\u6392\u51fa\u6765\u7684\u90a3\u51e0\u8f6e\u64cd\u4f5c\u8fc7\u7684 App \u548c\u7f51\u7ad9(\u4ece\u8fd0\u884c\u8bb0\u5f55\u91cc\u8bfb,\u8bfb\u8fc7\u7684\u8bb0\u7740),\u8bfb\u5230\u540e\u91cd\u6392\u3002 */
internal fun CapsuleController.loadPast(id: String) {
    threadJob?.cancel()
    val known = HashMap(placesOf)
    val n = shownTurns
    threadJob = scope.launch {
        val (turns, found) = withContext(Dispatchers.IO) {
            val turns = runCatching { ConversationStore.shared(context).turns(id) }.getOrDefault(emptyList())
            turns to turns.takeLast(n).mapNotNull { it.runId }.filter { it !in known }.associateWith(::placesIn)
        }
        val title = withContext(Dispatchers.IO) { ConversationStore.shared(context).title(id) }
        placesOf += found
        if (threadOf != id) return@launch
        pastTitle = title
        past = turns.map { PastTurn(it, it.runId?.let(placesOf::get).orEmpty()) }
        rebuildThread()
    }
}

/** \u90a3\u6b21\u8fd0\u884c\u64cd\u4f5c\u8fc7\u7684 App \u548c\u7f51\u7ad9;\u8bb0\u5f55\u5df2\u6e05\u6389\u6216\u8bfb\u4e0d\u4e86\u65f6\u4e3a\u7a7a(\u5f53\u4f5c\u7eaf\u804a\u5929)\u3002\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03\u3002 */
internal fun CapsuleController.placesIn(runId: String): List<String> = runCatching {
    CapsuleThreads.places(runStore.events(runId).filterIsInstance<RunEvent.Activity>()) { ConfirmationNotifier.appLabel(context, it) }
}.getOrDefault(emptyList())

/** \u6eda\u5230\u4e86\u9876:\u5f80\u524d\u591a\u6392 [CapsuleThreads.PAGE] \u8f6e(\u5148\u8bfb\u51fa\u5b83\u4eec\u64cd\u4f5c\u8fc7\u7684 App)\u3002 */
internal fun CapsuleController.loadEarlier() {
    val id = threadOf ?: return
    val p = past ?: return
    if (p.size <= shownTurns) return
    shownTurns += CapsuleThreads.PAGE
    loadPast(id)
}

/** \u8ddf\u7740\u7528\u6237\u5c4f\u5e55\u4e0a\u7684\u8f93\u5165\u6cd5:\u5f39\u51fa\u3001\u6536\u8d77\u3001\u53d8\u9ad8\u65f6\u91cd\u65b0\u6446\u3002\u5361\u7247\u53ea\u6309\u8fd9\u4e00\u8f6e\u6700\u9ad8\u7684\u6837\u5b50\u6446,\u6253\u5b57\u65f6\u4e0d\u8ddf\u7740\u5019\u9009\u884c\u53cd\u590d\u53d8(\u89c1 [cardImeTop])\u3002 */
internal fun CapsuleController.watchIme(service: ScreenAccessibility) {
    imeJob?.cancel()
    imeJob = scope.launch {
        service.overlays().imeTop().collect {
            imeTop = it
            cardImeTop = CapsuleDocking.tallestImeTop(cardImeTop, it, dp(IME_SHRINK_JUMP_DP))
            place()
        }
    }
}

/** \u5230\u4e86\u6a21\u578b\u8bf4\u7684\u65f6\u523b\u518d\u7b97\u4e00\u6b21(\u6362\u53e5\u3001\u529e\u5b8c\u540e\u7f29\u5c0f\u3001\u6d88\u5931)\u3002 */
internal fun CapsuleController.schedule(at: Long?) {
    tick?.cancel()
    tick = at?.let { t ->
        scope.launch {
            delay((t - System.currentTimeMillis()).coerceAtLeast(0L))
            ticks.value++
        }
    }
}

/** \u78b0\u5230\u4e86:\u9a6c\u4e0a\u6062\u590d,\u4ece\u73b0\u5728\u8d77\u91cd\u65b0\u8ba1\u65f6\u3002 */
internal fun CapsuleController.wake() {
    lastActive = System.currentTimeMillis()
    fade()
}

internal fun CapsuleController.fade() {
    fadeJob?.cancel()
    val v = view ?: return
    val idleFor = if (lastActive == 0L) CapsuleFade.IDLE_MS else (System.currentTimeMillis() - lastActive).coerceAtLeast(0L)
    val before = edgeHidden
    edgeHidden = CapsuleEdge.hidden(last?.hideAtEdge == true, v.kind, v.pill, v.needCount,
        expanded || capturing, dragging, talk.active, note != null, idleFor)
    alpha = if (expanded || dragging) 1f else CapsuleFade.alpha(v.kind, v.needCount, v.pill, idleFor, last?.opacity?.alpha ?: CapsuleIdleOpacity.DEFAULT.alpha)
    if (before != edgeHidden) {
        applyDrag()
        place()
    }
    if (!expanded && idleFor < CapsuleFade.IDLE_MS) fadeJob = scope.launch {
        delay(CapsuleFade.IDLE_MS - idleFor)
        fade()
    }
}

/** \u53ea\u7ed9\u5c55\u5f00\u7684\u90a3\u4ef6\u4e8b\u6536\u753b\u9762;\u6362\u4e86\u4e00\u4ef6\u6216\u6536\u8d77\u5c31\u505c\u3002 */
internal fun CapsuleController.watchPreview(key: String?) {
    if (key == previewKey) return
    previewKey = key
    previewJob?.cancel()
    previewJob = null
    preview = null
    zoomed = false
    val run = key?.let(::runFor) ?: return
    previewJob = scope.launch {
        launch { run.frames.collect { if (it == null) preview = null } }
        run.frames.filterNotNull().previewFrames(same = ::sameFrame).flowOn(Dispatchers.Default).collect {
            preview = it.takeIf { run.frames.value != null }
        }
    }
}

/** \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875\u7684\u5361\u7247:\u6536\u5b83\u90a3\u5757\u663e\u793a\u7684\u753b\u9762(\u548c\u4efb\u52a1\u5361\u7247\u7684\u5c0f\u753b\u9762\u540c\u4e00\u4e2a\u8282\u6d41)\u3002 */
internal fun CapsuleController.watchKept(id: Long) {
    val key = "kept:$id"
    if (key == previewKey) return
    previewKey = key
    previewJob?.cancel()
    preview = null
    zoomed = false
    previewJob = scope.launch {
        keeper.frames().filterNotNull().previewFrames(same = ::sameFrame).flowOn(Dispatchers.Default).collect { preview = it }
    }
}
