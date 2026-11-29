package com.orbit.assistant.calls

import android.app.KeyguardManager
import android.os.PowerManager
import android.os.UserManager
import androidx.annotation.MainThread
import com.orbit.assistant.settings.FeatureFlags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import com.orbit.assistant.calls.CallRuntime.Companion.STANDBY_START_MS

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u540e\u53f0\u5f85\u547d\u524d\u53f0\u670d\u52a1\u4e0e\u81ea\u52a8\u63a5\u542c\u6682\u505c
/** Initial authorization comes only from this explicit action in the unlocked phone UI. */
suspend fun CallRuntime.startBackgroundStandby(): CallActionResult = onMain {
    val config = settings.state.value
    if (!interactiveForeground() || !userUnlocked()) return@onMain fail("\u8bf7\u89e3\u9501\u624b\u673a\u5e76\u5728\u7535\u8bdd\u9875\u9762\u542f\u52a8\u540e\u53f0\u5f85\u547d")
    if (!CallStandbyPolicy.optedIn(config, userUnlocked())) return@onMain fail("\u8bf7\u5148\u5f00\u542f\u81ea\u52a8\u63a5\u542c\u5e76\u5b8c\u6210\u901a\u8bdd\u914d\u7f6e")
    autoAnswerBlocker(config)?.let { return@onMain fail(it) }
    if (!CallStandbyService.notificationsAvailable(app, create = true)) return@onMain fail("\u8bf7\u5141\u8bb8\u540e\u53f0\u5f85\u547d\u901a\u77e5")
    if (isIncomingStandbyRunning()) return@onMain ok("\u540e\u53f0\u5f85\u547d\u5df2\u542f\u52a8")
    if (standbyStarting) return@onMain fail("Android \u6b63\u5728\u542f\u52a8\u540e\u53f0\u5f85\u547d")
    if (!settings.authorizeBackgroundStandby()) return@onMain fail("\u65e0\u6cd5\u4fdd\u5b58\u540e\u53f0\u63a5\u542c\u6388\u6743\uff0c\u8bf7\u91cd\u8bd5")
    if (!requestCallForegroundService(incoming = true)) return@onMain fail(standbyStartError ?: "\u540e\u53f0\u5f85\u547d\u672a\u542f\u52a8")
    state.first { !it.backgroundStandbyStarting }
    if (isIncomingStandbyRunning()) ok("\u540e\u53f0\u5f85\u547d\u5df2\u542f\u52a8") else fail(standbyStartError ?: "\u540e\u53f0\u5f85\u547d\u672a\u542f\u52a8")
}

internal fun CallRuntime.requestCallForegroundService(incoming: Boolean): Boolean {
    if (standbyStarting) return !incoming || standbyIncomingRequested
    standbyIncomingRequested = incoming
    standbyStarting = true
    standbyStartError = null
    val startId = UUID.randomUUID().toString()
    standbyStartId = startId
    publish()
    if (runCatching {
        val intent = CallStandbyService.startIntent(app, startId)
        if (standbyService != null) app.startService(intent) else app.startForegroundService(intent)
    }.getOrNull() == null) {
        onStandbyStartFailed("Android \u672a\u5141\u8bb8\u542f\u52a8\u540e\u53f0\u5f85\u547d\uff0c\u8bf7\u5728\u5e94\u7528\u4e2d\u91cd\u8bd5")
        return false
    }
    // This deadline belongs to the runtime, even if the initiating screen is dismissed.
    standbyStartTimeout = scope.launch {
        delay(STANDBY_START_MS)
        if (standbyStarting) {
            standbyStartTimeout = null
            onStandbyStartFailed("Android \u5c1a\u672a\u786e\u8ba4\u540e\u53f0\u5f85\u547d\u542f\u52a8\uff0c\u8bf7\u91cd\u8bd5")
        }
    }
    return true
}

internal fun CallRuntime.isStandbyOptedIn(): Boolean = CallStandbyPolicy.optedIn(settings.state.value, userUnlocked())

/** A full exit withdraws the grant until the owner opens Orbit again, so nothing revives standby meanwhile. */
internal fun CallRuntime.hasAuthorizedIncomingStandby(): Boolean = isStandbyOptedIn() &&
    settings.state.value.backgroundStandbyAuthorized && !FeatureFlags.get(app).quitRequested()

/** Schedules or cancels the periodic recovery check to match the current grant. */
@MainThread
internal fun CallRuntime.refreshStandbyRecovery() {
    CallStandbyRecoveryJob.reconcile(app, hasAuthorizedIncomingStandby())
}

/** Called by the periodic check: restores only the owner's incoming standby, never outgoing work. */
@MainThread
internal fun CallRuntime.restoreAuthorizedStandbyFromSystem() {
    refreshStandbyRecovery()
    if (mayRequestIncomingStandby(StandbyTrigger.Scheduled)) requestCallForegroundService(incoming = true)
}

/** Reads the runtime once and applies the shared start rule for [trigger]. */
internal fun CallRuntime.mayRequestIncomingStandby(trigger: StandbyTrigger): Boolean {
    val authorized = hasAuthorizedIncomingStandby()
    // Cheap answer first: without the grant nothing else needs reading.
    if (!authorized) return false
    return CallStandbyPolicy.mayRequestIncomingStandby(StandbyStartSnapshot(
        authorized = true,
        autoAnswerReady = autoAnswerBlocker(settings.state.value) == null,
        notificationsAllowed = CallStandbyService.notificationsAvailable(app, create = true),
        configuring = configuring,
        starting = standbyStarting,
        running = standbyService?.stickyAutoAnswer == true,
        callWork = work != null,
        lockedDial = lockedDial != null,
        liveCall = liveCalls().isNotEmpty(),
        unobservedManagedCall = unobservedManagedCall,
        outgoingForegroundWork = hasOutgoingForegroundWork(),
        interactiveForeground = trigger == StandbyTrigger.Visible && interactiveForeground(),
        systemAllowsScheduledStart = trigger == StandbyTrigger.Scheduled && CallStandbyRecoveryJob.systemAllowsScheduledStart(app),
    ), trigger)
}

internal fun CallRuntime.isIncomingStandbyRunning(): Boolean = standbyService?.stickyAutoAnswer == true && hasAuthorizedIncomingStandby()

internal fun CallRuntime.hasOutgoingForegroundWork(): Boolean = CallStandbyPolicy.foregroundOutgoing(
    userUnlocked(), settings.state.value.enabled, lockedDial != null, work?.direction,
)

internal fun CallRuntime.isStandbyStartRequested(requestId: String?): Boolean = standbyStarting && requestId != null && requestId == standbyStartId

internal fun CallRuntime.isIncomingStandbyStartRequested(): Boolean = standbyIncomingRequested

internal fun CallRuntime.onStandbyStarted(service: CallStandbyService) {
    standbyStartTimeout?.cancel()
    standbyStartTimeout = null
    standbyService = service
    standbyStarting = false
    standbyIncomingRequested = false
    standbyStartId = null
    standbyStartError = null
    standbyRunning.value = true
    publish()
}

internal fun CallRuntime.onStandbyStartFailed(reason: String) {
    standbyStartTimeout?.cancel()
    standbyStartTimeout = null
    standbyStarting = false
    standbyIncomingRequested = false
    standbyStartId = null
    standbyStartError = reason
    lockedDial?.let { finishLockedDial(it, "\u540e\u53f0\u7535\u8bdd\u670d\u52a1\u672a\u542f\u52a8\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
    publish()
}

internal fun CallRuntime.onStandbyStopped(service: CallStandbyService) {
    if (standbyService !== service) return
    standbyService = null
    standbyRunning.value = false
    lockedDial?.let { finishLockedDial(it, "\u540e\u53f0\u7535\u8bdd\u670d\u52a1\u505c\u6b62\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
    if (work?.let { (it.direction == CallDirection.OUTGOING) || (it.automatic && it.answerSent && !interactiveForeground()) } == true) {
        cancelWork("\u540e\u53f0\u7535\u8bdd\u670d\u52a1\u5df2\u505c\u6b62\uff0c\u901a\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
    }
    cancelPendingIfStandbyLost()
    publish()
}

internal fun CallRuntime.stopBackgroundStandby() {
    val running = standbyService != null
    standbyStartTimeout?.cancel()
    standbyStartTimeout = null
    standbyStarting = false
    standbyIncomingRequested = false
    standbyStartId = null
    standbyService = null
    standbyRunning.value = false
    // Android can crash the process if a startForegroundService request is stopped before
    // it is acknowledged with startForeground. An in-flight request acknowledges then stops itself.
    if (running) runCatching { app.stopService(CallStandbyService.startIntent(app)) }
    cancelPendingIfStandbyLost()
}

internal fun CallRuntime.stopBackgroundStandbyIfUnneeded() {
    if (!hasOutgoingForegroundWork() && (standbyService != null || standbyStarting) &&
        !(hasAuthorizedIncomingStandby() && (standbyService?.stickyAutoAnswer == true || standbyIncomingRequested))) {
        stopBackgroundStandby()
    }
}

internal fun CallRuntime.cancelPendingIfStandbyLost() {
    if (!canAutomaticallyAnswerHere() && work?.let { it.automatic && !it.answerSent && it.stopReason.value == null } == true) {
        cancelWork("\u540e\u53f0\u5f85\u547d\u4e0d\u53ef\u7528\uff0c\u672c\u6b21\u6765\u7535\u7531\u7cfb\u7edf\u7535\u8bdd\u5904\u7406")
    }
}

internal fun CallRuntime.userUnlocked(): Boolean =
    runCatching { app.getSystemService(UserManager::class.java)?.isUserUnlocked == true }.getOrDefault(false)

internal fun CallRuntime.interactiveForeground(): Boolean = runCatching {
    CallStandbyPolicy.interactiveForeground(
        visible = app.foreground.visible.value,
        interactive = app.getSystemService(PowerManager::class.java)?.isInteractive == true,
        keyguardShowing = app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false,
    )
}.getOrDefault(false)

internal fun CallRuntime.keyguardLocked(): Boolean =
    runCatching { app.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true }.getOrDefault(false)

internal fun CallRuntime.canAutomaticallyAnswerHere(): Boolean = CallStandbyPolicy.allowsAutomaticAnswer(
    userUnlocked = userUnlocked(), interactiveForeground = interactiveForeground(), serviceRunning = isIncomingStandbyRunning(),
    notificationsAllowed = standbyService != null && CallStandbyService.notificationsAvailable(app),
)

suspend fun CallRuntime.pauseAutoAnswer(minutes: Int): CallActionResult = onMain {
    if (minutes !in 1..CallPolicy.MAX_AUTO_ANSWER_PAUSE_MINUTES) {
        return@onMain fail("\u6682\u505c\u65f6\u95f4\u987b\u5728 1 \u5206\u949f\u5230 24 \u5c0f\u65f6\u4e4b\u95f4")
    }
    if (!settings.state.value.enabled || !settings.state.value.autoAnswer) {
        return@onMain fail("\u81ea\u52a8\u63a5\u542c\u5c1a\u672a\u5f00\u542f")
    }
    saveAutoPause(System.currentTimeMillis() + minutes * 60_000L)
}

suspend fun CallRuntime.resumeAutoAnswer(): CallActionResult = onMain { saveAutoPause(null) }

internal suspend fun CallRuntime.saveAutoPause(until: Long?): CallActionResult {
    if (autoPauseWriting) return fail("\u81ea\u52a8\u63a5\u542c\u8bbe\u7f6e\u6b63\u5728\u4fdd\u5b58")
    autoPauseWriting = true
    if (until != null) {
        // Existing calls handled by AI stay connected; a pending auto-answer is left alone.
        if (work?.let { it.automatic && !it.answerSent } == true) {
            cancelWork("\u81ea\u52a8\u63a5\u542c\u5df2\u6682\u505c\uff0c\u672c\u6b21\u6765\u7535\u7531\u7cfb\u7edf\u7535\u8bdd\u5904\u7406")
        }
        liveCalls().filter { it.phase == CallPhase.RINGING }.forEach { it.autoTried = true }
    }
    val saved = try {
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                synchronized(settings) {
                    settings.save(settings.state.value.copy(autoAnswerPausedUntilMs = until))
                }
            }.isSuccess
        }
    } finally {
        autoPauseWriting = false
        publish()
    }
    return if (!saved) fail("\u65e0\u6cd5\u4fdd\u5b58\u81ea\u52a8\u63a5\u542c\u6682\u505c\u8bbe\u7f6e")
    else ok(if (until == null) "\u5df2\u6062\u590d\u81ea\u52a8\u63a5\u542c\u8bbe\u7f6e" else "\u5df2\u6682\u505c\u81ea\u52a8\u63a5\u542c")
}
