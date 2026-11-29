package com.orbit.assistant.task

import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.orbit.assistant.R
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.DeliveryState
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.takeover.TakeoverActivity
import com.orbit.assistant.chat.ui.ScreenCopy
import com.orbit.assistant.settings.ui.StatusCopy
import kotlinx.coroutines.cancel
import com.orbit.assistant.task.TaskService.Companion.openApp
import com.orbit.assistant.task.TaskService.Companion.INPUT_TIMEOUT_MINUTES
import com.orbit.assistant.task.TaskService.Companion.ACTION_CANCEL
import com.orbit.assistant.task.TaskService.Companion.ACTION_RESUME
import com.orbit.assistant.task.TaskService.Companion.ACTION_TAKE_OVER
import com.orbit.assistant.task.TaskService.Companion.ACTION_HAND_BACK
import com.orbit.assistant.task.TaskService.Companion.ACTION_FINISHED_MYSELF
import com.orbit.assistant.task.TaskService.Companion.ACTION_SKIP
import com.orbit.assistant.task.TaskService.Companion.EXTRA_WAIT_KEY
import com.orbit.assistant.task.TaskService.Companion.ACTION_ANSWER
import com.orbit.assistant.task.TaskService.Companion.ACTION_APPROVE
import com.orbit.assistant.task.TaskService.Companion.ACTION_DECLINE
import com.orbit.assistant.task.TaskService.Companion.FAILURE_STREAK_NOTICE
import com.orbit.assistant.task.TaskService.Companion.EXTRA_ANSWER
import com.orbit.assistant.task.TaskService.Companion.EXTRA_RUN
import com.orbit.assistant.task.TaskService.Companion.KEY_REPLY
import com.orbit.assistant.task.TaskService.Companion.CHANNEL_ATTENTION
import com.orbit.assistant.task.TaskService.Companion.CHANNEL_PROGRESS
import com.orbit.assistant.task.TaskService.Companion.ID_PROGRESS
import com.orbit.assistant.task.TaskService.Companion.SLOT_STRIDE
import com.orbit.assistant.task.TaskService.Companion.TAKEOVER_QUEUED
import com.orbit.assistant.task.TaskService.Companion.TAG
import com.orbit.assistant.task.TaskService.Companion.PREPARING
import com.orbit.assistant.task.TaskService.Companion.cancel
import com.orbit.assistant.task.TaskService.Companion.send
import com.orbit.assistant.task.TaskService.Companion.resultDelivery
import com.orbit.assistant.task.TaskService.Companion.describe

// \u4efb\u52a1\u670d\u52a1:\u8fdb\u5ea6\u3001\u9700\u8981\u5904\u7406\u4e0e\u7ed3\u679c\u901a\u77e5
/** \u5df2\u4ea4\u8fd8\u3001\u5faa\u73af\u8fd8\u6ca1\u5f80\u4e0b\u8d70\u7684\u90a3\u4e00\u5c0f\u6bb5:\u4e0d\u518d\u663e\u793a\u63a5\u7ba1\u6309\u94ae\u3002 */
internal fun TaskService.awaitingUser(run: TaskRun, state: TaskState) =
    state !is TaskState.WaitingTakeover || run.takeoverStage.value != Takeover.Stage.None

/** \u4e3b\u5c4f\u4e00\u6b21\u53ea\u4ea4\u4e00\u4e2a App:\u63a5\u7ba1\u6392\u5728\u522b\u7684\u4efb\u52a1\u540e\u9762\u65f6\u5148\u4e0d\u7ed9\u63a5\u7ba1\u6309\u94ae\u3002 */
internal fun TaskService.takeoverFirst(run: TaskRun) = run.takeover?.let(takeoverQueue::isFirst) ?: true

/** \u7528 [run] \u7684\u8fdb\u5ea6\u901a\u77e5\u7f16\u53f7\u8fdb\u524d\u53f0;\u8fd8\u6ca1\u6709\u4efb\u52a1\u5bf9\u8c61\u65f6\u7528\u7b2c\u4e00\u4e2a\u69fd\u4f4d\u7684\u3002 */
internal fun TaskService.startInForeground(run: TaskRun?, n: Notification) {
    val nid = run?.let { id(ID_PROGRESS, it) } ?: ID_PROGRESS
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(nid, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
        startForeground(nid, n)
    }
}

internal fun TaskService.progressNotification(run: TaskRun, state: TaskState): Notification {
    val stage = run.chipStages.current
    val chip = if (Build.VERSION.SDK_INT >= 36) taskChip(run.provenance.origin, state, stage) else null
    val text = if (chip != null && state is TaskState.Running) chipDetail(state, stage)
        else describe(state) { ConfirmationNotifier.appLabel(this, it) }.second
    val warning = run.muteFailedFor?.let { "\n" + tr(R.string.task_may_make_sound) }.orEmpty() +
        (if (state is TaskState.WaitingTakeover && !takeoverFirst(run)) "\n$TAKEOVER_QUEUED" else "")
    val b = Notification.Builder(this, CHANNEL_PROGRESS)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(tr(R.string.task_notif_title, ScreenCopy.plain(run.triggerCondition ?: run.goal)))
        .setContentText(text + warning)
        .setStyle(Notification.BigTextStyle().bigText(text + warning))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openApp(run.conversationId))
    if (Build.VERSION.SDK_INT >= 36 && chip != null) {
        b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        b.setShortCriticalText(chip)
        // The public EXTRA_REQUEST_PROMOTED_ONGOING constant is exposed by SDK 36.1.
        b.extras.putBoolean("android.requestPromotedOngoing", true)
    }
    val active = center.running().size
    if (active >= 2) b.setSubText(trPlural(R.plurals.task_active, active))
    when (state) {
        is TaskState.WaitingTakeover ->
            if (awaitingUser(run, state) && takeoverFirst(run)) takeoverActions(run).forEach(b::addAction)
            else b.addAction(action(run, tr(R.string.chat_stop), ACTION_CANCEL, 2))
        is TaskState.WaitingInput -> {
            b.addAction(replyAction(run, state.options))
            b.addAction(action(run, tr(R.string.chat_stop), ACTION_CANCEL, 2))
        }
        else -> {
            if (state is TaskState.Held && state.reason.resumable) b.addAction(action(run, tr(R.string.chat_continue), ACTION_RESUME, 1))
            b.addAction(action(run, tr(R.string.chat_stop), ACTION_CANCEL, 2))
        }
    }
    return b.build()
}

/** \u5fd9\u7740\u5374\u8fd8\u6ca1\u6709\u4efb\u52a1\u5bf9\u8c61\u65f6(\u6536\u5c3e\u88ab\u6253\u65ad\u7b49)\u4e5f\u5f97\u9a6c\u4e0a\u8fdb\u524d\u53f0\u3002 */
internal fun TaskService.preparingNotification(): Notification = Notification.Builder(this, CHANNEL_PROGRESS)
    .setSmallIcon(R.drawable.ic_notification)
    .setContentTitle("Orbit")
    .setContentText(PREPARING)
    .setOngoing(true)
    .setOnlyAlertOnce(true)
    .setContentIntent(openApp())
    .build()

internal fun TaskService.answerTooLate() = Handler(Looper.getMainLooper()).post {
    Toast.makeText(this, getString(R.string.input_too_late, INPUT_TIMEOUT_MINUTES), Toast.LENGTH_LONG).show()
}

/**
 * \u7b49\u5f85\u63a5\u7ba1\u6216\u56de\u7b54\u65f6\u53e6\u53d1\u7684\u9192\u76ee\u901a\u77e5;\u5176\u4f59\u72b6\u6001\u6ca1\u6709\u3002
 * \u60ac\u6d6e\u80f6\u56ca\u6b63\u663e\u793a\u5728\u4eae\u7740\u7684\u5c4f\u5e55\u4e0a\u65f6\u7167\u53d1,\u4f46\u5b89\u9759\u5730\u8fdb\u901a\u77e5\u680f(\u80f6\u56ca\u5df2\u7ecf\u53d8\u6a59,\u89c1 [alertQuietly]);\u9501\u5c4f\u3001\u80f6\u56ca\u5173\u7740\u6216\u753b\u4e0d\u51fa\u6765\u65f6\u7167\u65e7\u5f39\u51fa\u3002
 */
internal fun TaskService.attentionNotification(run: TaskRun, state: TaskState): Notification? {
    if (!awaitingUser(run, state)) return null
    val quiet = (application as com.orbit.assistant.OrbitApp).capsule.showing.value
    if (state is TaskState.WaitingConfirmation) {
        return ConfirmationNotifier.build(
            this, CHANNEL_ATTENTION, state, TaskService::class.java, ACTION_APPROVE, ACTION_DECLINE, openApp(run.conversationId),
            codeOffset = SLOT_STRIDE * run.slot, runExtra = EXTRA_RUN to run.key, quiet = quiet,
        )
    }
    if (state is TaskState.WaitingTakeover && !takeoverFirst(run)) return null
    val (title, text) = when (state) {
        is TaskState.WaitingTakeover -> {
            val extra = when (run.takeover?.problem?.value) {
                Takeover.Problem.MoveToMainFailed -> getString(R.string.takeover_move_to_main_failed)
                Takeover.Problem.WebBusy -> getString(R.string.takeover_web_busy)
                Takeover.Problem.MoveBackFailed -> getString(R.string.takeover_move_back_failed)
                null -> if (run.takeoverStage.value == Takeover.Stage.HandedOver) getString(R.string.takeover_handed_over_hint) else null
            }
            val payment = StatusCopy.paymentLines(state.item, state.amount, state.address)
            val behind = run.takeover?.let(takeoverQueue::behind) ?: 0
            val waiting = if (behind > 0) trPlural(R.plurals.task_behind, behind) else null
            takeoverTitle(state.reason) to listOfNotNull(state.message, payment, extra, waiting).joinToString("\n")
        }
        is TaskState.WaitingInput -> getString(R.string.input_title) to
            "${state.prompt}\n${getString(R.string.no_answer_note, INPUT_TIMEOUT_MINUTES)}"
        else -> return null
    }
    val b = Notification.Builder(this, CHANNEL_ATTENTION)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(Notification.BigTextStyle().bigText(text))
        .setCategory(Notification.CATEGORY_REMINDER)
        .setOnlyAlertOnce(true) // \u540c\u4e00\u6b21\u7b49\u5f85\u91cc\u6362\u6309\u94ae\u4e0d\u518d\u54cd\u94c3;\u79bb\u5f00\u7b49\u5f85\u65f6\u64a4\u6389,\u4e0b\u4e00\u6b21\u4f1a\u91cd\u65b0\u63d0\u9192
        .setContentIntent(openApp(run.conversationId))
    if (quiet) b.alertQuietly()
    when (state) {
        is TaskState.WaitingTakeover -> takeoverActions(run).forEach(b::addAction)
        is TaskState.WaitingInput -> {
            b.addAction(replyAction(run, state.options))
            // \u5b89\u5353\u901a\u77e5\u6700\u591a\u663e\u793a 3 \u4e2a\u6309\u94ae,\u6240\u4ee5\u662f\u300c\u56de\u590d\u300d+ \u524d\u4e24\u4e2a\u9009\u9879;
            // \u5168\u90e8\u9009\u9879\u90fd\u653e\u8fdb\u56de\u590d\u7684\u5feb\u6377\u9009\u9879(RemoteInput choices),\u591a\u51fa\u7684\u9009\u9879\u5728\u90a3\u91cc\u80fd\u9009\u5230
            state.options.orEmpty().take(2).forEachIndexed { i, o -> b.addAction(answerAction(run, o, i)) }
        }
        else -> Unit
    }
    return b.build()
}

internal fun TaskService.takeoverTitle(reason: String): String {
    val label = when (reason) {
        "captcha" -> R.string.takeover_reason_captcha
        "login" -> R.string.takeover_reason_login
        "access_blocked" -> R.string.takeover_reason_access_blocked
        "payment" -> R.string.takeover_reason_payment
        "decision" -> R.string.takeover_reason_decision
        else -> return getString(R.string.takeover_title)
    }
    return getString(R.string.takeover_title_reason, getString(label))
}

internal fun TaskService.takeoverActions(run: TaskRun): List<Notification.Action> {
    val cancel = action(run, getString(R.string.action_cancel_task), ACTION_CANCEL, 2)
    return if (run.takeoverStage.value == Takeover.Stage.HandedOver) listOf(
        takeoverAction(run, getString(R.string.action_hand_back), ACTION_HAND_BACK, 4),
        takeoverAction(run, getString(R.string.action_finished_myself), ACTION_FINISHED_MYSELF, 5),
        cancel,
    ) else listOf(
        takeoverAction(run, getString(R.string.action_take_over), ACTION_TAKE_OVER, 3),
        takeoverAction(run, getString(R.string.action_skip), ACTION_SKIP, 7),
        cancel,
    )
}

/** \u7ecf\u7531\u4e0d\u663e\u793a\u754c\u9762\u7684 Activity:\u4ece\u901a\u77e5\u542f\u52a8 Activity \u624d\u4f1a\u6536\u8d77\u901a\u77e5\u680f\u3002 */
internal fun TaskService.takeoverAction(run: TaskRun, title: String, action: String, code: Int): Notification.Action {
    val pi = PendingIntent.getActivity(
        this, code + SLOT_STRIDE * run.slot, Intent(this, TakeoverActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_RUN, run.key)
            .apply { run.takeover?.let { putExtra(EXTRA_WAIT_KEY, it.waitKey) } },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return Notification.Action.Builder(null, title, pi).build()
}

internal fun TaskService.replyAction(run: TaskRun, options: List<String>?): Notification.Action {
    val input = RemoteInput.Builder(KEY_REPLY).setLabel(getString(R.string.reply_hint))
        .apply { if (!options.isNullOrEmpty()) setChoices(options.toTypedArray()) }
        .build()
    // \u56de\u590d\u5185\u5bb9\u8981\u7531\u7cfb\u7edf\u586b\u8fdb Intent,\u53ea\u80fd\u7528\u53ef\u53d8\u7684 PendingIntent(Intent \u662f\u663e\u5f0f\u7684)
    val pi = PendingIntent.getService(
        this, 6 + SLOT_STRIDE * run.slot, Intent(this, TaskService::class.java).setAction(ACTION_ANSWER).putExtra(EXTRA_RUN, run.key),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return Notification.Action.Builder(null, getString(R.string.action_reply), pi).addRemoteInput(input).build()
}

internal fun TaskService.answerAction(run: TaskRun, option: String, index: Int): Notification.Action {
    val pi = PendingIntent.getService(
        this, 10 + index + SLOT_STRIDE * run.slot,
        Intent(this, TaskService::class.java).setAction(ACTION_ANSWER).putExtra(EXTRA_ANSWER, option).putExtra(EXTRA_RUN, run.key),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return Notification.Action.Builder(null, option, pi).build()
}

internal suspend fun TaskService.prepareResult(run: TaskRun, end: TaskState, deliveryId: String): Delivery.Result {
    val result = resultDelivery(deliveryId, run.conversationId, end, failureStreak(run, end))
    val peer = run.channelPeer ?: ChannelPeer(LocalChannel.ID, "phone-owner", run.conversationId)
    ResultDelivery.prepare(outbox, channelFor(peer, run.triggerWindowKey != null), peer, result, run.sharedFiles.value)
    return result
}

internal suspend fun TaskService.notifyResult(run: TaskRun, result: Delivery.Result): DeliveryState {
    val peer = run.channelPeer ?: ChannelPeer(LocalChannel.ID, "phone-owner", run.conversationId)
    val started = SystemClock.elapsedRealtime()
    val delivered = ResultDelivery.send(outbox, channelFor(peer, run.triggerWindowKey != null), peer, result)
    val finished = SystemClock.elapsedRealtime()
    val sinceReady = if (run.resultReadyAtMs > 0) finished - run.resultReadyAtMs else -1
    Log.i(TAG, "result $delivered: delivery ${finished - started} ms, since ready $sinceReady ms")
    return delivered
}

/**
 * \u5b9a\u65f6\u4efb\u52a1\u8fd9\u6b21\u53c8\u6ca1\u6210,\u8fde\u4e0a\u4e4b\u524d\u63a5\u8fde\u5931\u8d25\u7684\u5230\u4e86 [FAILURE_STREAK_NOTICE] \u6b21\u53ca\u4ee5\u4e0a\u65f6\u662f\u603b\u6b21\u6570(\u542b\u8fd9\u6b21):
 * \u901a\u77e5\u6807\u9898\u5199\u660e\u8fde\u7740\u5931\u8d25\u4e86\u51e0\u6b21\u3001\u63d0\u9192\u53bb\u6682\u505c\u6216\u4fee\u6539,\u514d\u5f97\u6bcf\u6b21\u53ea\u770b\u5230\u4e00\u6761\u666e\u901a\u7684\u5931\u8d25\u3002\u67e5\u4e0d\u5230\u8bb0\u5f55\u65f6\u6309\u6ca1\u6709\u8fde\u7eed\u5931\u8d25\u7b97\u3002
 */
internal fun TaskService.failureStreak(run: TaskRun, end: TaskState): Int? {
    val key = run.triggerWindowKey ?: return null
    if (end is TaskState.Succeeded || end == TaskState.Cancelled) return null
    val streak = runCatching { TriggerRuntime.failureStreakBefore(this, key) }.getOrDefault(0) + 1
    return streak.takeIf { it >= FAILURE_STREAK_NOTICE }
}

internal fun TaskService.action(run: TaskRun, title: String, action: String, code: Int): Notification.Action {
    val pi = PendingIntent.getService(
        this, code + SLOT_STRIDE * run.slot, Intent(this, TaskService::class.java).setAction(action).putExtra(EXTRA_RUN, run.key),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return Notification.Action.Builder(null, title, pi).build()
}

internal fun TaskService.openApp(threadId: String? = null) = openApp(this, threadId)
