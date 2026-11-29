package com.orbit.assistant.calls

import android.app.KeyguardManager
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.calls.CallRuntime.CallProblem
import com.orbit.assistant.calls.CallRuntime.PendingLockedDial
import com.orbit.assistant.calls.CallRuntime.Work

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u9501\u5c4f\u65f6\u6392\u961f\u62e8\u51fa
/** Takes effect only after the owner confirms this specific task while the app is visible. */
suspend fun CallRuntime.queueLockedDial(number: String, simId: String? = null, task: CallTaskBrief): CallActionResult = onMain {
    if (!interactiveForeground() || !userUnlocked()) return@onMain fail("\u8bf7\u89e3\u9501\u624b\u673a\u5e76\u5728\u7535\u8bdd\u9875\u9762\u786e\u8ba4\u672c\u6b21\u62e8\u53f7")
    if (!secureDeviceLock()) return@onMain fail("\u8bf7\u5148\u4e3a\u624b\u673a\u8bbe\u7f6e PIN\u3001\u56fe\u6848\u6216\u5bc6\u7801\u9501")
    if (lockedDial != null) return@onMain fail("\u5df2\u6709\u4e00\u6b21\u9501\u5c4f\u62e8\u51fa\uff0c\u8bf7\u5148\u53d6\u6d88")
    val snapshot = try { task.validatedSnapshot() } catch (e: IllegalArgumentException) {
        return@onMain fail(e.message ?: "\u672c\u6b21\u62e8\u6253\u4ea4\u4ee3\u65e0\u6548")
    }
    prerequisite()?.let { return@onMain fail(it) }
    val normalized = CallPolicy.outgoingNumber(number) ?: return@onMain fail("\u4ec5\u652f\u6301\u666e\u901a\u53f7\u7801\uff0c\u4e0d\u652f\u6301\u7d27\u6025\u53f7\u7801\u3001\u77ed\u53f7\u6216\u63a7\u5236\u4ee3\u7801")
    if (isEmergency(normalized) != false) return@onMain fail("\u7d27\u6025\u53f7\u7801\u6216\u65e0\u6cd5\u786e\u8ba4\u5b89\u5168\u7684\u53f7\u7801\u4e0d\u80fd\u62e8\u6253")
    if (!lockedDialIdle()) return@onMain fail("\u5df2\u6709\u901a\u8bdd\u6216\u65e0\u6cd5\u786e\u8ba4\u7a7a\u95f2\uff0c\u672a\u5b89\u6392\u62e8\u53f7")
    readSims()
    if (!withContext(Dispatchers.IO) { access.ready() }) return@onMain fail("\u7cfb\u7edf\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u4e0d\u53ef\u7528")
    if (!interactiveForeground() || !userUnlocked() || !secureDeviceLock()) {
        return@onMain fail("\u8bf7\u5728\u624b\u673a\u89e3\u9501\u65f6\u786e\u8ba4\u5b89\u6392\u9501\u5c4f\u62e8\u51fa")
    }
    prerequisite()?.let { return@onMain fail(it) }
    if (lockedDial != null || !lockedDialIdle()) return@onMain fail("\u5df2\u6709\u62e8\u53f7\u5b89\u6392\u6216\u901a\u8bdd\uff0c\u672a\u5b89\u6392\u62e8\u53f7")
    val config = settings.state.value
    val picked = CallPolicy.chooseOutgoingSim(sims.map { it.info }, simId, config.defaultOutgoingSimId)
        ?: return@onMain fail(if (simId == null && config.defaultOutgoingSimId != null) "\u4fdd\u5b58\u7684\u9ed8\u8ba4\u62e8\u53f7 SIM \u5df2\u4e0d\u53ef\u7528\uff0c\u8bf7\u91cd\u65b0\u9009\u62e9"
            else "\u8bf7\u9009\u62e9\u4e00\u5f20\u6709\u6548\u7684 SIM\uff0c\u6216\u660e\u786e\u9009\u62e9\u53ef\u7528\u7684\u7cfb\u7edf\u9ed8\u8ba4 SIM")
    val sim = sims.single { it.info.id == picked.id }
    if (!CallStandbyService.notificationsAvailable(app, create = true)) return@onMain fail("\u8bf7\u5141\u8bb8\u540e\u53f0\u5f85\u547d\u901a\u77e5\uff0c\u4ee5\u4fbf\u53d6\u6d88\u9501\u5c4f\u62e8\u51fa")
    val ticket = lockedDialGate.arm(normalized, picked.id, snapshot) ?: return@onMain fail("\u672a\u80fd\u5b89\u6392\u672c\u6b21\u9501\u5c4f\u62e8\u51fa")
    val pending = PendingLockedDial(ticket, config, sim, settings.credentialsRevision.value)
    lockedDial = pending
    lockedDialDetail = "\u5df2\u5b89\u6392\u9501\u5c4f\u62e8\u51fa\uff0c\u8bf7\u5728 45 \u79d2\u5185\u9501\u5c4f"
    // A short one-shot lock keeps the confirmation window ticking as the screen turns off.
    // There is no indefinite standby wake lock and no attempt to wake or unlock the display.
    pending.wakeLock = runCatching {
        val power = checkNotNull(app.getSystemService(PowerManager::class.java))
        power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Orbit:LockedDial").apply {
            setReferenceCounted(false)
            acquire((ticket.expiresAtMs - SystemClock.elapsedRealtime() + 1_000L).coerceIn(1L, 46_000L))
        }
    }.getOrNull()
    if (pending.wakeLock == null) {
        finishLockedDial(pending, "\u65e0\u6cd5\u4fdd\u6301\u9501\u5c4f\u62e8\u53f7\u786e\u8ba4\u7a97\u53e3\uff0c\u672a\u5b89\u6392\u62e8\u53f7")
        return@onMain fail(lockedDialDetail.orEmpty())
    }
    if (standbyService == null && !requestCallForegroundService(incoming = false)) {
        return@onMain fail(lockedDialDetail ?: "\u540e\u53f0\u7535\u8bdd\u670d\u52a1\u672a\u542f\u52a8")
    }
    pending.job = scope.launch(start = CoroutineStart.LAZY) { observeLockedDial(pending) }
    pending.job?.start()
    publish()
    if (lockedDial === pending) ok("\u5df2\u5b89\u6392\u4e00\u6b21\u9501\u5c4f\u62e8\u51fa\uff1bAndroid \u5c1a\u672a\u62e8\u53f7")
    else fail(lockedDialDetail ?: "\u672c\u6b21\u9501\u5c4f\u62e8\u51fa\u672a\u5b89\u6392")
}

suspend fun CallRuntime.cancelLockedDial(requestId: String): CallActionResult = onMain {
    val pending = lockedDial?.takeIf { it.ticket.id == requestId }
        ?: return@onMain fail("\u8be5\u9501\u5c4f\u62e8\u51fa\u5df2\u7ed3\u675f\u6216\u5df2\u63d0\u4ea4\u7cfb\u7edf")
    finishLockedDial(pending, "\u5df2\u53d6\u6d88\u672c\u6b21\u9501\u5c4f\u62e8\u51fa")
    ok("\u5df2\u53d6\u6d88\u672c\u6b21\u9501\u5c4f\u62e8\u51fa")
}

internal fun CallRuntime.secureDeviceLock(): Boolean =
    runCatching { app.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true }.getOrDefault(false)

internal fun CallRuntime.lockedDialIdle(pending: PendingLockedDial? = null): Boolean =
    (work == null || pending != null && work?.lockedDialTicket === pending.ticket) &&
        liveCalls().isEmpty() && managedCallPresent() == false

internal fun CallRuntime.lockedDialEligible(pending: PendingLockedDial): Boolean = userUnlocked() && secureDeviceLock() &&
    (standbyService != null || standbyStarting) && settings.state.value.audioMode == pending.config.audioMode &&
    settings.credentialsRevision.value == pending.credentialsRevision &&
    prerequisite(ignoreWork = true) == null && CallStandbyService.notificationsAvailable(app) && lockedDialIdle(pending)

internal suspend fun CallRuntime.observeLockedDial(pending: PendingLockedDial) {
    while (lockedDial === pending) {
        val remaining = pending.ticket.expiresAtMs - SystemClock.elapsedRealtime()
        if (remaining <= 0L) {
            finishLockedDial(pending, "\u9501\u5c4f\u62e8\u51fa\u5b89\u6392\u5df2\u8fc7\u671f\uff0c\u672a\u62e8\u53f7")
            return
        }
        val deviceLocked = keyguardLocked()
        val eligible = lockedDialEligible(pending)
        if (pending.claimed) {
            if (!deviceLocked || !eligible || standbyService == null) {
                finishLockedDial(pending, "\u624b\u673a\u5df2\u89e3\u9501\u6216\u901a\u8bdd\u6761\u4ef6\u53d8\u5316\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa")
                return
            }
        } else when (val decision = lockedDialGate.poll(pending.ticket, deviceLocked && standbyService != null, eligible)) {
            LockedDialGate.Decision.WaitingForLock -> Unit
            is LockedDialGate.Decision.Rejected -> {
                finishLockedDial(pending, if (decision.reason == LockedDialGate.Rejection.EXPIRED) "\u9501\u5c4f\u62e8\u51fa\u5b89\u6392\u5df2\u8fc7\u671f\uff0c\u672a\u62e8\u53f7"
                    else "\u7535\u8bdd\u6761\u4ef6\u53d8\u5316\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa")
                return
            }
            is LockedDialGate.Decision.Claimed -> {
                pending.claimed = true
                lockedDialDetail = "\u624b\u673a\u5df2\u9501\u5c4f\uff0c\u6b63\u5728\u51c6\u5907\u62e8\u53f7"
                val request = decision.request
                startWork(Work(CallDirection.OUTGOING, pending.config, requestedNumber = request.number,
                    sim = pending.sim, task = request.task, lockedDialTicket = pending.ticket))
            }
        }
        if (mutable.value.lockedDialRemainingSeconds != remainingSeconds(pending)) publish()
        delay(minOf(250L, remaining))
    }
}

internal fun CallRuntime.remainingSeconds(pending: PendingLockedDial): Int =
    ((pending.ticket.expiresAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L) + 999L).div(1_000L).toInt()

internal fun CallRuntime.finishLockedDial(pending: PendingLockedDial, reason: String, cancelUnplacedWork: Boolean = true) {
    if (lockedDial !== pending) return
    lockedDial = null
    lockedDialGate.cancel(pending.ticket)
    pending.job?.cancel()
    runCatching { pending.wakeLock?.takeIf { it.isHeld }?.release() }
    pending.wakeLock = null
    lockedDialDetail = reason
    if (cancelUnplacedWork && work?.let { it.lockedDialTicket === pending.ticket && !it.placed } == true) cancelWork(reason)
    stopBackgroundStandbyIfUnneeded()
    publish()
}

internal fun CallRuntime.validateLockedDial(w: Work) {
    val ticket = w.lockedDialTicket ?: return
    val pending = lockedDial?.takeIf { it.ticket === ticket && it.claimed }
        ?: throw CallProblem("\u9501\u5c4f\u62e8\u51fa\u5df2\u53d6\u6d88\uff0c\u672a\u62e8\u53f7")
    when (lockedDialGate.submissionRejection(ticket) {
        standbyService != null && lockedDialEligible(pending) && keyguardLocked()
    }) {
        LockedDialGate.Rejection.EXPIRED -> throw CallProblem("\u9501\u5c4f\u62e8\u51fa\u5b89\u6392\u5df2\u8fc7\u671f\uff0c\u672a\u62e8\u53f7")
        null -> Unit
        else -> throw CallProblem("\u624b\u673a\u5df2\u89e3\u9501\u6216\u901a\u8bdd\u6761\u4ef6\u53d8\u5316\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa")
    }
}
