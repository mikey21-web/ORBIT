package com.orbit.assistant.task

import com.orbit.assistant.i18n.tr
import android.app.Notification
import android.app.NotificationManager
import com.orbit.assistant.R
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import com.orbit.assistant.task.TaskService.Companion.ensureChannels
import com.orbit.assistant.task.TaskService.Companion.openApp
import com.orbit.assistant.task.TaskService.Companion.nextResultId
import com.orbit.assistant.task.TaskService.Companion.CHANNEL_ATTENTION
import com.orbit.assistant.task.TaskService.Companion.ID_RELOCK
import com.orbit.assistant.task.TaskService.Companion.RELOCK_IDLE_GRACE_MS
import com.orbit.assistant.task.TaskService.Companion.RELOCK_POLL_TRIES
import com.orbit.assistant.task.TaskService.Companion.RELOCK_POLL_MS
import com.orbit.assistant.task.TaskService.Companion.cancel

// \u4efb\u52a1\u670d\u52a1:\u4efb\u52a1\u671f\u95f4\u89e3\u9501\u4e0e\u7ed3\u675f\u540e\u91cd\u65b0\u4e0a\u9501
/** \u4e00\u6b21\u4efb\u52a1\u9a71\u52a8\u7684\u89e3\u9501\u5b8c\u6210:\u4ee5\u6b64\u523b\u7684\u4e3b\u5c4f\u4ea4\u4e92\u8ba1\u6570\u4e3a\u57fa\u7ebf,\u5e76\u6302\u4e0a\u5e38\u9a7b\u63d0\u9192(\u89c1 [startUnlockGuard])\u3002 */
internal fun TaskService.noteTaskUnlock() = taskRelock.unlocked(
    com.orbit.assistant.cap.phone.a11y.ScreenAccessibility.mainInteractionCount())

/**
 * \u4efb\u52a1\u6536\u5c3e\u65f6\u8c03\u7528([ignore] \u662f\u6b63\u5728\u6536\u5c3e\u7684\u8fd9\u4e2a)\u3002\u8fd8\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u5c31\u7b49;\u90fd\u7ed3\u675f\u4e86\u624d\u88c1\u51b3:
 * \u5df2\u9501→\u4e86\u7ed3;\u4e0d\u80fd\u9501(\u65e0\u969c\u788d\u4e0d\u5728\u3001\u6216\u8fd8\u7559\u7740\u4e00\u9875)→\u8b66\u544a;\u7b49\u5f85\u671f\u91cc\u7528\u6237\u52a8\u4e86\u4e3b\u5c4f→\u7b49\u4e00\u6bb5\u7a7a\u95f2\u518d\u88c1;
 * \u5426\u5219\u7ecf\u5168\u5c40\u52a8\u4f5c\u56de\u9501,\u5e76\u8f6e\u8be2\u7b49\u7cfb\u7edf\u786e\u8ba4,\u4e24\u6b21\u4e0d\u786e\u8ba4\u5c31\u6362\u6210\u5e38\u9a7b\u8b66\u544a\u3002
 */
internal suspend fun TaskService.finishTaskRelock(ignore: TaskRun? = null) = relockMutex.withLock {
    val keyguard = getSystemService(android.app.KeyguardManager::class.java)
    fun count() = com.orbit.assistant.cap.phone.a11y.ScreenAccessibility.mainInteractionCount()
    fun runsRemain() = center.runs().any { it !== ignore }
    fun accessibility() = com.orbit.assistant.cap.phone.a11y.ScreenAccessibility.instance.value
    fun decision() = taskRelock.decide(
        runsRemain = runsRemain(), locked = systemLockConfirmed(keyguard), interactions = count(),
        canLock = accessibility() != null && keeper.page.value == null,
    )
    var result = decision()
    if (result == TaskRelock.Decision.WAIT_IDLE) {
        val before = count()
        delay(RELOCK_IDLE_GRACE_MS)
        if (!taskRelock.acceptIdle(before, count())) { notifyRelockFailed(); return@withLock }
        result = decision()
    }
    when (result) {
        TaskRelock.Decision.NONE -> { clearUnlockGuardIfSafe(); return@withLock }
        TaskRelock.Decision.WAIT -> return@withLock
        TaskRelock.Decision.WARN, TaskRelock.Decision.WAIT_IDLE -> { notifyRelockFailed(); return@withLock }
        TaskRelock.Decision.LOCK -> Unit
    }
    repeat(2) {
        // \u91cd\u8bd5\u95f4\u9699\u91cc\u6765\u4e86\u65b0\u4efb\u52a1\u3001\u6216\u7528\u6237\u52a8\u4e86\u624b\u673a:\u8fd9\u6b21\u56de\u9501\u4e00\u5f8b\u8ba9\u4f4d,\u91cd\u65b0\u88c1\u51b3
        when (decision()) {
            TaskRelock.Decision.NONE -> { clearUnlockGuardIfSafe(); return@withLock }
            TaskRelock.Decision.WAIT -> return@withLock
            TaskRelock.Decision.WARN, TaskRelock.Decision.WAIT_IDLE -> { notifyRelockFailed(); return@withLock }
            TaskRelock.Decision.LOCK -> Unit
        }
        val accepted = accessibility()?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true
        if (accepted) repeat(RELOCK_POLL_TRIES) {
            if (systemLockConfirmed(keyguard)) {
                taskRelock.confirmed()
                clearUnlockGuardIfSafe()
                return@withLock
            }
            delay(RELOCK_POLL_MS)
        }
    }
    notifyRelockFailed()
}

/** \u7cfb\u7edf\u610f\u4e49\u4e0a\u7684\u5df2\u9501:\u9501\u5c4f\u5728\u663e\u793a;\u6709\u5b89\u5168\u9501\u7684\u8fd8\u8981\u6c42\u8bbe\u5907\u5c42\u4e5f\u9501\u4e0a\u3002 */
internal fun TaskService.systemLockConfirmed(keyguard: android.app.KeyguardManager): Boolean =
    keyguard.isKeyguardLocked && (!keyguard.isKeyguardSecure || keyguard.isDeviceLocked)

/**
 * \u89e3\u9501\u671f\u95f4\u6302\u7684\u5e38\u9a7b\u63d0\u9192:\u4efb\u52a1\u88ab\u4e2d\u65ad\u3001\u8fdb\u7a0b\u6ca1\u4e86\u5b83\u4e5f\u7559\u5728\u901a\u77e5\u680f,\u63d0\u9192\u7528\u6237\u68c0\u67e5\u9501\u5c4f\u3002
 * \u901a\u77e5\u53d1\u4e0d\u51fa\u53bb(\u6743\u9650\u3001\u6e20\u9053\u88ab\u5173)\u65f6\u56de\u9501\u4e49\u52a1\u7acb\u4e0d\u4f4f,\u8c03\u7528\u65b9\u636e\u6b64\u4e0d\u53bb\u89e3\u9501\u3002
 */
internal fun TaskService.startUnlockGuard(): Boolean {
    ensureChannels(this)
    val manager = getSystemService(NotificationManager::class.java)
    val channel = manager.getNotificationChannel(CHANNEL_ATTENTION) ?: return false
    if (!manager.areNotificationsEnabled() || channel.importance == NotificationManager.IMPORTANCE_NONE) return false
    return runCatching {
        manager.notify(ID_RELOCK, Notification.Builder(this, CHANNEL_ATTENTION).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr(R.string.relock_guard_title))
            .setContentText(tr(R.string.relock_guard_body))
            .setStyle(Notification.BigTextStyle().bigText(tr(R.string.relock_guard_body)))
            .setContentIntent(openApp()).setOngoing(true).build())
        true
    }.getOrDefault(false)
}

/** \u6ca1\u6709\u6302\u7740\u7684\u56de\u9501\u4e49\u52a1\u65f6\u6458\u6389\u5e38\u9a7b\u63d0\u9192;\u4e49\u52a1\u8fd8\u6302\u7740(\u522b\u7684\u4efb\u52a1\u89e3\u7684)\u4e0d\u80fd\u6458\u3002 */
internal fun TaskService.clearUnlockGuardIfSafe() {
    if (!taskRelock.hasPending()) runCatching { getSystemService(NotificationManager::class.java).cancel(ID_RELOCK) }
}

/** \u56de\u9501\u6ca1\u80fd\u786e\u8ba4:\u540c\u4e00\u4e2a\u7f16\u53f7\u7684\u5e38\u9a7b\u8b66\u544a\u6362\u4e0a\u5c97,\u7528\u6237\u770b\u5230\u4e4b\u524d\u4e00\u76f4\u5728\u3002 */
internal fun TaskService.notifyRelockFailed() {
    ensureChannels(this)
    runCatching {
        getSystemService(NotificationManager::class.java).notify(ID_RELOCK,
            Notification.Builder(this, CHANNEL_ATTENTION).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(tr(R.string.relock_failed_title))
                .setContentText(tr(R.string.relock_failed_body))
                .setStyle(Notification.BigTextStyle().bigText(tr(R.string.relock_failed_body)))
                .setContentIntent(openApp()).setOngoing(true).build())
    }
}

/** \u89e3\u9501\u5931\u8d25\u540e\u8f6c\u4e3a\u7b49\u7528\u6237\u624b\u52a8\u89e3\u9501:\u53d1\u4e00\u6761\u53ef\u70b9\u56de\u5bf9\u8bdd\u7684\u63d0\u9192([status] \u662f\u4e0d\u542b\u51ed\u636e\u7684\u72b6\u6001\u7801)\u3002 */
internal fun TaskService.notifyUnlockRecoveryNeeded(conversationId: String, status: String) {
    ensureChannels(this)
    val safeStatus = status.takeIf { it.matches(Regex("[a-z_]{1,50}")) }.orEmpty()
    val message = tr(R.string.unlock_recovery_body) + if (safeStatus.isBlank()) "" else " ($safeStatus)"
    runCatching {
        getSystemService(NotificationManager::class.java).notify(nextResultId(),
            Notification.Builder(this, CHANNEL_ATTENTION).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(tr(R.string.unlock_recovery_title)).setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message))
                .setContentIntent(openApp(conversationId)).setAutoCancel(true).build())
    }
}
