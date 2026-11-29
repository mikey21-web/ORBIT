package com.orbit.assistant.task

import android.app.Service.STOP_FOREGROUND_REMOVE

import com.orbit.assistant.i18n.tr
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.agent.Conversation
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import com.orbit.assistant.core.cap.web.KeptPageClose
import com.orbit.assistant.task.TaskService.Companion.openApp
import com.orbit.assistant.task.TaskService.Companion.ACTION_CLOSE_KEPT_PAGE
import com.orbit.assistant.task.TaskService.Companion.CHANNEL_PROGRESS
import com.orbit.assistant.task.TaskService.Companion.ID_PROGRESS
import com.orbit.assistant.task.TaskService.Companion.ID_KEPT
import com.orbit.assistant.task.TaskService.Companion.REQUEST_CLOSE_KEPT
import com.orbit.assistant.task.TaskService.Companion.TAG
import com.orbit.assistant.task.TaskService.Companion.cancel
import com.orbit.assistant.task.TaskService.Companion.answer

// \u4efb\u52a1\u670d\u52a1:\u8fd0\u884c\u7ed3\u675f\u6536\u5c3e\u3001\u7559\u7740\u7684\u9875\u9762\u4e0e\u5bf9\u8bdd\u8bb0\u5f55
/**
 * \u505c\u6b62\u4e4b\u540e\u5199\u4ea4\u4ee3,\u8bb0\u6210\u8fd9\u4e00\u8f6e\u7684\u56de\u7b54(\u7ed3\u5c40\u7167\u65e7\u662f\u53d6\u6d88)\u3002\u7528\u8fdb\u7a0b\u7ea7\u4f5c\u7528\u57df\u5728\u540e\u53f0\u5199:\u4e0d\u6321\u7740\u6536\u5c3e\u3001\u4e0b\u4e00\u4ef6\u4e8b\u548c\u518d\u70b9\u505c\u6b62,\u670d\u52a1\u9000\u51fa\u4e5f\u5199\u5b8c\u3002
 * \u5199\u597d\u6216\u5199\u4e0d\u6210\u90fd\u4ece\u300c\u6b63\u5728\u6574\u7406\u300d\u91cc\u62ff\u6389\u3002
 */
internal fun TaskService.summarizeStop(run: TaskRun, runId: String, draft: String?, store: ConversationStore) {
    MemoryRuntime.of(this).scope.launch(store.meter(run.conversationId)) {
        try {
            val text = runCatching { run.stopSummary(draft) }.onFailure { Log.w(TAG, "stop summary failed", it) }.getOrNull()
            if (text != null) withContext(Dispatchers.IO) {
                runCatching { store.updateTurn(run.conversationId, runId) { it.copy(outcome = text, outcomeSystemType = null) } }
                    .onFailure { Log.w(TAG, "could not save stop summary", it) }
            }
        } finally {
            taskState._summarizing.update { it - runId }
        }
    }
}

/** \u5931\u8d25\u901a\u77e5\u4ecd\u53ea\u7ed9\u77ed\u539f\u56e0;\u5bf9\u8bdd\u91cc\u8865\u4e0a\u5df2\u786e\u8ba4\u7684\u8fdb\u5ea6,\u4e0b\u4e00\u6b21\u300c\u7ee7\u7eed\u300d\u4e0d\u4f1a\u628a\u5b83\u5f53\u6210\u6ca1\u505a\u8fc7\u3002 */
internal fun TaskService.summarizeFailure(run: TaskRun, runId: String, reason: String, store: ConversationStore) {
    MemoryRuntime.of(this).scope.launch {
        val text = runCatching { run.checkpointSummary() }
            .onFailure { if (it is CancellationException) throw it; Log.w(TAG, "failure summary failed", it) }.getOrNull()
        if (text != null) withContext(Dispatchers.IO) {
            runCatching { store.updateTurn(run.conversationId, runId) { it.copy(outcome = reason + "\n" + text) } }
                .onFailure { Log.w(TAG, "could not save failure summary", it) }
        }
    }
}

/** \u4efb\u52a1\u6536\u5c3e\u4e4b\u540e:\u90fd\u7ed3\u675f\u4e86\u5c31\u9000\u51fa\u524d\u53f0;\u8fd8\u6709\u522b\u7684\u4efb\u52a1\u5c31\u628a\u524d\u53f0\u4ea4\u7ed9\u5b83\u4eec,\u5e76\u653e\u51fa\u6392\u961f\u7684\u4efb\u52a1\u3002 */
internal fun TaskService.onRunEnded(run: TaskRun, store: ConversationStore) {
    val wasShown = taskState.shownRun === run
    val started = center.onEnded(run)
    // \u6536\u5c3e\u65f6\u66ff\u63a5\u73ed\u7684\u62ff\u7740\u7684\u5c4f\u5e55\u9501\u4ea4\u7ed9\u7b2c\u4e00\u4e2a\u653e\u51fa\u6765\u7684;\u6ca1\u6709\u653e\u51fa\u6765\u7684(\u6392\u7740\u7684\u88ab\u53d6\u6d88\u3001\u540c\u4e00\u5bf9\u8bdd\u8fd8\u6709\u4efb\u52a1\u5728\u8dd1)\u5c31\u653e\u5f00
    run.wakeHandoff?.let { lease ->
        run.wakeHandoff = null
        started.firstOrNull()?.let { it.wakeHandoff = lease } ?: lease.release()
    }
    publishRuns()
    if (wasShown) started.firstOrNull { it.conversationId == run.conversationId }?.show()
    // \u5bf9\u8bdd\u7a7a\u51fa\u6765\u5c31\u5f00\u59cb\u7559\u7ed9\u5b83\u7684\u4e0b\u4e00\u4ef6,\u4e0d\u7b49\u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1
    val ready = center.takeReady(run.conversationId)
    if (center.runs().isEmpty()) {
        if (ready.isNotEmpty()) {
            ready.forEach(::startFollowUp)
            return
        }
        // \u8fd8\u7559\u7740\u4e00\u9875\u5728\u540e\u53f0\u8fd0\u884c:\u524d\u53f0\u901a\u77e5\u6362\u6210\u5b83\u7684,\u670d\u52a1\u4e0d\u9000(\u8fdb\u7a0b\u9760\u5b83\u6491\u7740);\u5173\u6389\u65f6\u7531 [onKeptPage] \u9000\u51fa
        val kept = keeper.page.value
        if (kept != null) {
            synchronized(notifyLock) {
                startForeground(ID_KEPT, keptNotification(kept))
                getSystemService(NotificationManager::class.java).cancel(id(ID_PROGRESS, run))
            }
            foreground = null
            taskState._busy.value = false
            return
        }
        if (workflowStarts.get() > 0) {
            foreground = null
            taskState._busy.value = false
            keepForeground()
            return
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        // \u5148\u53d6\u7f16\u53f7\u518d\u653e\u5f00:\u653e\u5f00\u4e4b\u540e\u624d\u5230\u7684\u65b0\u4efb\u52a1\u4f1a\u5e26\u6765\u66f4\u65b0\u7684\u7f16\u53f7,\u8fd9\u91cc\u7684 stopSelf \u5c31\u4e0d\u4f1a\u628a\u5b83\u505c\u6389
        val id = lastStartId
        taskState._busy.value = false
        stopSelf(id)
        return
    }
    // \u5148\u6362\u6210\u300c\u6b63\u5728\u51c6\u5907\u300d:\u653e\u51fa\u6765\u7684\u4efb\u52a1\u53ef\u80fd\u6b63\u597d\u63a5\u8fc7\u524d\u53f0,\u901a\u77e5\u4e0d\u80fd\u8fd8\u5199\u7740\u6392\u961f
    started.forEach { it.dequeue() }
    if (foreground === run) center.running().firstOrNull()?.let { next ->
        foreground = next
        startInForeground(next, progressNotification(next, next.state.value))
    }
    synchronized(notifyLock) { getSystemService(NotificationManager::class.java).cancel(id(ID_PROGRESS, run)) }
    started.forEach {
        launch(it, store)
        refreshNotifications(it)
    }
    center.queued().forEachIndexed { i, q -> q.queue(i + 1) }
    center.running().forEach(::refreshNotifications)
    ready.forEach(::startFollowUp)
}

/**
 * \u7559\u7740\u7684\u90a3\u4e00\u9875\u53d8\u4e86:\u8fd8\u7559\u7740\u5c31\u53d1(\u6216\u6362)\u5b83\u7684\u5e38\u9a7b\u901a\u77e5——\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u5b83\u5c31\u662f\u524d\u53f0\u901a\u77e5;\u5173\u6389\u4e86\u5c31\u64a4\u6389\u901a\u77e5,
 * \u8fd9\u65f6\u6ca1\u6709\u4efb\u52a1\u5c31\u9000\u51fa\u524d\u53f0\u3001\u505c\u6389\u670d\u52a1\u3002
 */
internal fun TaskService.onKeptPage(page: com.orbit.assistant.cap.web.KeptPage?) {
    val nm = getSystemService(NotificationManager::class.java)
    synchronized(notifyLock) {
        val idle = center.runs().isEmpty()
        if (page != null) {
            if (idle && foreground == null) startForeground(ID_KEPT, keptNotification(page)) else nm.notify(ID_KEPT, keptNotification(page))
            return
        }
        nm.cancel(ID_KEPT)
        if (!idle || taskState._busy.value || workflowStarts.get() > 0) return
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)
    }
}

/** \u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875\u7684\u5e38\u9a7b\u901a\u77e5:\u7ad9\u70b9\u3001\u79bb\u81ea\u52a8\u5173\u8fd8\u5269\u591a\u4e45(\u5012\u8ba1\u65f6),\u6309\u94ae\u300c\u5173\u95ed\u7f51\u9875\u300d\u300c\u6253\u5f00\u5bf9\u8bdd\u300d\u3002 */
internal fun TaskService.keptNotification(page: com.orbit.assistant.cap.web.KeptPage): Notification {
    val close = PendingIntent.getService(
        this, REQUEST_CLOSE_KEPT, Intent(this, TaskService::class.java).setAction(ACTION_CLOSE_KEPT_PAGE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return Notification.Builder(this, CHANNEL_PROGRESS)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(tr(R.string.kept_notif_title))
        .setContentText(page.host)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        // \u65f6\u95f4\u90a3\u91cc\u5012\u8ba1\u65f6\u5230\u81ea\u52a8\u5173\u7684\u90a3\u4e00\u523b(\u901a\u77e5\u6587\u5b57\u4e0d\u4f1a\u8fc7\u65f6)
        .setWhen(page.closesAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        .setContentIntent(openApp(page.conversationId))
        .addAction(Notification.Action.Builder(null, tr(R.string.kept_close), close).build())
        .addAction(Notification.Action.Builder(null, tr(R.string.kept_open_chat), openApp(page.conversationId)).build())
        .build()
}

/**
 * \u7ed9\u6a21\u578b\u7684\u4e0a\u6587\u91cc,\u7559\u9875\u90a3\u4e00\u8f6e\u7684\u9875\u9762\u6b64\u523b\u662f\u4e0d\u662f\u8fd8\u5f00\u7740:\u8bb0\u7740\u300c\u7559\u7740\u300d\u5374\u5df2\u7ecf\u4e0d\u5728\u4e86(Orbit \u4e2d\u9014\u9000\u51fa\u8fc7)\u7684,\u6309\u5df2\u5173\u7b97\u3002
 */
internal fun TaskService.withKeptState(t: Turn): Turn =
    if (t.keptPage != null && t.keptPageClosed == null && keeper.page.value?.runId != t.runId) t.copy(keptPageClosed = KeptPageClose.AppExit.wire) else t

/** \u4efb\u52a1\u7ed3\u675f\u65f6\u8bb0\u4e00\u8f6e,\u540e\u7eed\u6d88\u606f\u53ef\u5e26\u4e0a\u5b83\u4f5c\u53c2\u8003\u3002\u5199\u76d8\u5931\u8d25\u4e0d\u5f71\u54cd\u4efb\u52a1\u7ed3\u679c\u3002 */
internal fun TaskService.recordTurn(store: ConversationStore, run: TaskRun, end: TaskState, runId: String?, files: List<SharedFile> = emptyList(),
    audios: List<com.orbit.assistant.core.chat.GeneratedAudio> = emptyList(),
    photos: List<com.orbit.assistant.core.chat.GeneratedPhoto> = emptyList(),
    videos: List<com.orbit.assistant.core.chat.GeneratedVideo> = emptyList(),
    steers: List<String> = emptyList(), groups: List<String> = emptyList(), interrupted: List<String> = emptyList(),
    finished: List<String> = emptyList()) {
    val goal = run.triggerCondition ?: run.goal
    val turn = when (end) {
        // \u6ca1\u6838\u5bf9\u8fc7\u7684(\u804a\u5929\u3001\u56de\u7b54\u91cc\u6ca1\u6709\u53ef\u6838\u5bf9\u7684\u503c)\u548c\u6838\u5b9e\u8fc7\u7684\u4e00\u6837\u8bb0\u6210 succeeded;\u6838\u5bf9\u8fc7\u5374\u6ca1\u80fd\u6838\u5b9e\u7684\u624d\u8bb0 unverified
        is TaskState.Succeeded -> if (end.doubtful) Turn(goal, end.answer, "unverified", end.note, unconfirmed = end.unconfirmed, verified = false)
            else Turn(goal, end.answer, "succeeded", verified = end.verified.takeIf { end.reviewed })
        is TaskState.Failed -> Turn(goal, end.reason, "failed")
        TaskState.Cancelled -> Turn(goal, Conversation.CANCELLED_OUTCOME, "cancelled", outcomeSystemType = "task_cancelled")
        else -> return
    }.copy(runId = runId, remoteTaskId = run.mcpExternalId, steers = steers, groups = groups, interruptedReplies = interrupted, finishedReplies = finished,
        audios = audios, photos = photos, videos = videos)
        // \u8fd9\u4e00\u8f6e\u7559\u4e0b\u4e86\u4e00\u9875:\u8bb0\u4e0b\u7ad9\u70b9(\u5df2\u7ecf\u5173\u4e86\u7684\u8fde\u540c\u539f\u56e0),\u5bf9\u8bdd\u9875\u90a3\u4e00\u8f6e\u4e0b\u9762\u636e\u6b64\u663e\u793a
        .let { t -> keeper.recordFor(runId)?.let { (host, closed) -> t.copy(keptPage = host, keptPageClosed = closed) } ?: t }
    runCatching { store.append(run.conversationId, turn, files) }.onFailure { Log.w(TAG, "could not save conversation turn", it) }
}
