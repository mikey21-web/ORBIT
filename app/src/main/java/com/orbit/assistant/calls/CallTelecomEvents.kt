package com.orbit.assistant.calls

import android.os.SystemClock
import android.telecom.Call
import android.view.accessibility.AccessibilityEvent
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import kotlinx.coroutines.launch
import com.orbit.assistant.calls.CallRuntime.Tracked
import com.orbit.assistant.calls.CallRuntime.Work
import com.orbit.assistant.calls.CallRuntime.Companion.disconnected

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u7cfb\u7edf\u901a\u8bdd\u4e8b\u4ef6\u4e0e\u81ea\u52a8\u63a5\u542c\u89e6\u53d1
internal fun CallRuntime.onCallAdded(service: OrbitInCallService, call: Call) {
    unobservedManagedCall = false
    tracked.getOrPut(call) { Tracked(call, service) }
    onCallChanged(service, call)
}

internal fun CallRuntime.onCallChanged(service: OrbitInCallService, call: Call) {
    val t = tracked[call]?.takeIf { it.service === service } ?: return
    if (call.state == Call.STATE_DISCONNECTED) t.taskBinding.end()
    if (t.phase == CallPhase.RINGING && t.initialRingPolicy == null) {
        t.initialRingPolicy = settings.state.value
        t.ringObservedAt = SystemClock.elapsedRealtime()
        t.ringUptime = SystemClock.uptimeMillis()
        t.ringObservedWallMs = System.currentTimeMillis()
        if (autoPauseWriting || !canAutomaticallyAnswerHere()) t.autoTried = true
    }
    val calls = liveCalls()
    if (calls.isNotEmpty()) lockedDial?.takeUnless { work?.lockedDialTicket === it.ticket && work?.placed == true }
        ?.let { finishLockedDial(it, "\u68c0\u6d4b\u5230\u53e6\u4e00\u901a\u7535\u8bdd\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
    if (calls.size > 1) calls.filter { it.phase == CallPhase.RINGING }.forEach { it.autoTried = true }
    val active = work
    if (active != null) {
        if (active.track == null && active.placed && matchesOutgoing(active, t)) {
            active.track = t
            t.taskBinding.bind(active.task)
        }
        val target = active.track
        if (target === t && active.direction == CallDirection.OUTGOING &&
            call.state in setOf(Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_ACTIVE)) {
            if (active.lockedDialTicket != null) lockedDialDetail = "Android \u5df2\u786e\u8ba4\u9501\u5c4f\u62e8\u51fa"
            active.result.complete(ok("Android \u5df2\u786e\u8ba4\u62e8\u53f7\uff1b\u662f\u5426\u63a5\u901a\u8bf7\u67e5\u770b\u5b9e\u65f6\u72b6\u6001"))
        }
        when {
            calls.size > 1 -> cancelWork("\u68c0\u6d4b\u5230\u591a\u8def\u901a\u8bdd\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf\u62e8\u53f7\u5668")
            target === t && disconnected(call) -> cancelWork(callEndMessage(t))
            target === t && active.direction == CallDirection.INCOMING && !active.answerSent && t.phase != CallPhase.RINGING ->
                cancelWork(if (t.phase == CallPhase.ACTIVE || t.phase == CallPhase.CONNECTING || t.phase == CallPhase.HOLDING)
                    "\u5df2\u7531\u7cfb\u7edf\u7535\u8bdd\u5904\u7406\uff0cAI \u672a\u4ecb\u5165" else "\u6765\u7535\u4e0d\u518d\u54cd\u94c3\uff0cAI \u672a\u63a5\u542c")
            target === t && active.direction == CallDirection.INCOMING && !active.answerSent &&
                (t.direction != CallDirection.INCOMING || !carrierCall(t.call)) ->
                cancelWork("\u6765\u7535\u5df2\u53d8\u5316\uff0cAI \u672a\u63a5\u542c")
            target === t && active.automatic && !active.answerSent &&
                !CallPolicy.callerAllowed(settings.state.value, t.number, type = t.type, isStranger = confirmedStranger(t)) -> cancelWork("\u6765\u7535\u5df2\u4e0d\u7b26\u5408\u81ea\u52a8\u63a5\u542c\u89c4\u5219")
            target === t && t.phase != CallPhase.ACTIVE && active.bridging ->
                cancelWork("\u901a\u8bdd\u5df2\u5207\u6362\uff0cAI \u97f3\u9891\u5df2\u505c\u6b62")
        }
    }
    publish()
    maybeStartAutoAnswer()
}

internal fun CallRuntime.onCallerLabelEvent(service: ScreenAccessibility, event: AccessibilityEvent) {
    if (tracked.isEmpty()) return
    val config = settings.state.value
    if (!config.enabled || !config.autoAnswer || config.incomingScope != IncomingScope.TYPES) return
    when (event.eventType) {
        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
        AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> Unit
        else -> return
    }
    val t = liveCalls().singleOrNull() ?: return
    val initial = t.initialRingPolicy ?: return
    if (!initial.enabled || !initial.autoAnswer || initial.incomingScope != IncomingScope.TYPES ||
        t.phase != CallPhase.RINGING || t.direction != CallDirection.INCOMING || t.suppressed ||
        event.eventTime < t.ringUptime || t.number == null || !carrierCall(t.call) ||
        CallPolicy.isBypassed(config, t.number) || CallPolicy.isBypassed(initial, t.number)) return
    val pending = work?.let { it.automatic && it.track === t && !it.answerSent } == true
    if (!pending && (t.autoTried || SystemClock.elapsedRealtime() - t.ringObservedAt > CallPolicy.AUTO_START_WINDOW_MS)) return
    val changed = try {
        if (t.labelService !== service) {
            t.labelService = service
            t.evidence = IncomingTypeEvidence()
        }
        val reader = t.labelReader ?: IncomingCallLabels(app).also { t.labelReader = it }
        reader.read(service, event, t.number, t.evidence)
    } catch (_: RuntimeException) {
        // The dialer can remove its window while accessibility is reading it.
        false
    }
    if (changed) {
        onCallChanged(t.service, t.call)
    }
}

internal fun CallRuntime.maybeStartAutoAnswer() {
    if (work != null || lockedDial != null || autoPauseWriting || !canAutomaticallyAnswerHere()) return
    val t = liveCalls().singleOrNull() ?: return
    val initial = t.initialRingPolicy ?: return
    if (t.phase != CallPhase.RINGING || t.direction != CallDirection.INCOMING || t.suppressed || t.autoTried) return
    val config = settings.state.value
    val needsLookup = initial.incomingScope == IncomingScope.STRANGERS || config.incomingScope == IncomingScope.STRANGERS
    if (!CallPolicy.canStartAutoAnswer(initial, config, t.number,
            SystemClock.elapsedRealtime() - t.ringObservedAt,
            ringObservedWallMs = t.ringObservedWallMs, type = t.type, isStranger = needsLookup)) return
    if (autoAnswerBlocker(config) != null || !t.service.tracks(t.call) || !carrierCall(t.call)) return
    if (needsLookup && !confirmedStranger(t)) {
        val number = t.number ?: return
        if (t.lookupNumber != number && hasContactsAccess()) {
            t.contactLookup?.cancel()
            t.lookupNumber = number
            t.unsavedNumber = null
            t.contactLookup = scope.launch {
                if (isUnsavedNumber(number) && tracked[t.call] === t && t.number == number) {
                    t.unsavedNumber = number
                    maybeStartAutoAnswer()
                }
            }
        }
        return
    }
    t.autoTried = true
    startWork(Work(CallDirection.INCOMING, config, track = t, auto = true))
}

internal fun CallRuntime.onCallRemoved(service: OrbitInCallService, call: Call) {
    val removed = tracked[call]?.takeIf { it.service === service } ?: return
    removed.taskBinding.end()
    removed.contactLookup?.cancel()
    tracked.remove(call)
    if (work?.track === removed) cancelWork(
        if (confirmedEnded(removed)) callEndMessage(removed) else "Android \u901a\u8bdd\u72b6\u6001\u5df2\u65ad\u5f00\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406",
    )
    publish()
}

internal fun CallRuntime.onTelecomMuteChanged(service: OrbitInCallService, muted: Boolean) {
    val current = work ?: return
    if (current.track?.service === service && current.muteLease?.observeTelecomMute(muted) == true) {
        cancelWork("\u7cfb\u7edf\u901a\u8bdd\u9759\u97f3\u5df2\u89e3\u9664\uff0cAI \u5df2\u4ea4\u8fd8\u901a\u8bdd")
    }
}
