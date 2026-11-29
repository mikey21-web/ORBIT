package com.orbit.assistant.calls

import com.orbit.assistant.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import com.orbit.assistant.calls.CallRuntime.Tracked
import com.orbit.assistant.calls.CallRuntime.Work
import com.orbit.assistant.calls.CallRuntime.Companion.CALL_CHANGED

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u62e8\u53f7\u3001\u63a5\u542c\u3001\u6309\u952e\u3001\u6302\u65ad\u4e0e\u63a5\u7ba1
/** [ownerConversationId]:\u53d1\u8d77\u8fd9\u901a\u7535\u8bdd\u7684\u4efb\u52a1\u6240\u5728\u7684\u5bf9\u8bdd;\u8fd9\u65f6\u5c31\u8ba4\u5b9a\u8fd9\u4ef6\u4efb\u52a1,\u7535\u8bdd\u91cc\u7684\u524d\u53f0\u8bfb\u5b83\u7684\u72b6\u6001\u3002 */
suspend fun CallRuntime.dial(
    number: String,
    simId: String? = null,
    task: CallTaskBrief? = null,
    ownerConversationId: String? = null,
): CallActionResult = onMain {
    val taskSnapshot = try {
        task?.validatedSnapshot()
    } catch (e: IllegalArgumentException) {
        return@onMain report(e.message ?: "\u672c\u6b21\u62e8\u6253\u4ea4\u4ee3\u65e0\u6548")
    }
    prerequisite()?.let { return@onMain report(it) }
    if (lockedDial != null) return@onMain report("\u8bf7\u5148\u53d6\u6d88\u5df2\u5b89\u6392\u7684\u9501\u5c4f\u62e8\u51fa")
    val normalized = CallPolicy.outgoingNumber(number) ?: return@onMain report("\u4ec5\u652f\u6301\u666e\u901a\u53f7\u7801\uff0c\u4e0d\u652f\u6301\u7d27\u6025\u53f7\u7801\u3001\u77ed\u53f7\u6216\u63a7\u5236\u4ee3\u7801")
    if (isEmergency(normalized) != false) return@onMain report("\u7d27\u6025\u53f7\u7801\u6216\u65e0\u6cd5\u786e\u8ba4\u5b89\u5168\u7684\u53f7\u7801\u4e0d\u80fd\u62e8\u6253")
    if (liveCalls().isNotEmpty() || work != null || managedCallPresent() != false) {
        return@onMain report("\u5df2\u6709\u901a\u8bdd\u6216\u65e0\u6cd5\u786e\u8ba4\u7a7a\u95f2\uff0c\u672a\u62e8\u53f7")
    }
    readSims()
    prerequisite()?.let { return@onMain report(it) }
    if (lockedDial != null) return@onMain report("\u8bf7\u5148\u53d6\u6d88\u5df2\u5b89\u6392\u7684\u9501\u5c4f\u62e8\u51fa")
    if (liveCalls().isNotEmpty() || work != null || managedCallPresent() != false) {
        return@onMain report("\u5df2\u6709\u901a\u8bdd\u6216\u65e0\u6cd5\u786e\u8ba4\u7a7a\u95f2\uff0c\u672a\u62e8\u53f7")
    }
    val config = settings.state.value
    val picked = CallPolicy.chooseOutgoingSim(sims.map { it.info }, simId, config.defaultOutgoingSimId)
        ?: return@onMain report(when {
            simId == null && config.defaultOutgoingSimId != null -> "\u4fdd\u5b58\u7684\u9ed8\u8ba4\u62e8\u53f7 SIM \u5df2\u4e0d\u53ef\u7528\uff0c\u8bf7\u91cd\u65b0\u9009\u62e9"
            sims.isEmpty() -> "\u6ca1\u6709\u53ef\u7528\u4e8e\u8fd0\u8425\u5546\u901a\u8bdd\u7684 SIM"
            else -> "\u8bf7\u9009\u62e9\u4e00\u5f20\u6709\u6548\u7684 SIM\uff0c\u6216\u660e\u786e\u9009\u62e9\u7cfb\u7edf\u9ed8\u8ba4 SIM"
        })
    val sim = sims.single { it.info.id == picked.id }
    val ownerTask = ownerConversationId?.let { app.taskState.run(it)?.state }
    // \u524d\u53f0\u6d3e\u51fa\u7684\u4efb\u52a1\u8dd1\u5728\u85cf\u8d77\u6765\u7684\u5b50\u4f1a\u8bdd\u91cc,\u4e3b\u4eba\u770b\u7684\u662f\u5b83\u7684\u524d\u53f0\u4f1a\u8bdd
    val ownerConversation = ownerConversationId?.let { app.conversations.deskParent(it) ?: it }
    val attempt = Work(CallDirection.OUTGOING, config, requestedNumber = normalized, sim = sim, task = taskSnapshot,
        ownerTask = ownerTask, ownerConversationId = ownerConversation)
    startWork(attempt)
    awaitResult(attempt)
}

suspend fun CallRuntime.answer(expectedCallId: String? = null): CallActionResult = onMain {
    prerequisite()?.let { return@onMain report(it) }
    val call = liveCalls().singleOrNull()
    if (expectedCallId != null && call?.id != expectedCallId) return@onMain report(CALL_CHANGED)
    if (call == null || call.direction != CallDirection.INCOMING || call.phase != CallPhase.RINGING ||
        call.suppressed || !carrierCall(call.call)) {
        return@onMain report("\u6ca1\u6709\u53ef\u63a5\u542c\u7684\u5355\u8def\u8fd0\u8425\u5546\u6765\u7535")
    }
    work?.let {
        if (it.track === call && it.direction == CallDirection.INCOMING && it.stopReason.value == null) {
            // An explicit answer for this exact call takes priority over a scheduled answer.
            if (!it.answerSent) {
                it.manualAnswerRequested = true
                it.autoDelayEndsAt = null
                it.skipAutoDelay.complete(Unit)
                detail = app.getString(R.string.calls_notification_answer_preparing)
                publish()
            }
            return@onMain awaitResult(it)
        }
        return@onMain report("\u5df2\u6709 AI \u901a\u8bdd\u6b63\u5728\u8fdb\u884c")
    }
    val attempt = Work(CallDirection.INCOMING, settings.state.value, track = call, expectedCallId = expectedCallId)
    startWork(attempt)
    awaitResult(attempt)
}

/** Explicitly bound to the displayed carrier call; remains usable after AI handoff. */
suspend fun CallRuntime.sendDtmf(expectedCallId: String, digits: String): CallActionResult = onMain {
    val target = liveCalls().singleOrNull()?.takeIf { it.id == expectedCallId }
        ?: return@onMain fail(CALL_CHANGED)
    val result = sendCallDtmf(target, digits)
    CallActionResult(result.status == "submitted", dtmfMessage(result))
}

internal suspend fun CallRuntime.sendCallDtmf(target: Tracked, digits: String, owner: Work? = null): CallDtmfResult {
    fun owned(): Boolean = settings.state.value.enabled && tracked[target.call] === target &&
        target.phase == CallPhase.ACTIVE && liveCalls().singleOrNull() === target &&
        target.service.tracks(target.call) && carrierCall(target.call) &&
        (owner == null || (work === owner && owner.track === target && owner.bridging &&
            owner.stopReason.value == null && !target.suppressed && sameActiveMuteTarget(owner, target)))
    val result = try {
        dtmf.send(digits, stillOwned = ::owned,
            play = { digit -> target.call.playDtmfTone(digit) },
            stop = { target.call.stopDtmfTone() },
            budget = if (owner != null) target.dtmfBudget else null)
    } catch (cancelled: CancellationException) {
        recordDtmfStatus(target, owner, "\u6309\u952e\u53d1\u9001\u5df2\u505c\u6b62")
        throw cancelled
    }
    recordDtmfStatus(target, owner, dtmfMessage(result))
    return result
}

internal fun CallRuntime.recordDtmfStatus(target: Tracked, owner: Work?, message: String) {
    // Deliberately keep the keys out of transcript, history, notifications and logs.
    owner?.let { appendTranscript(it.transcript, "system", message) }
    if (tracked[target.call] === target && liveCalls().singleOrNull() === target) {
        if (liveTranscriptCallId == target.id) appendTranscript(liveTranscript, "system", message)
        if (target.phase == CallPhase.ACTIVE) detail = message
        publish()
    }
}

internal fun CallRuntime.dtmfMessage(result: CallDtmfResult): String = when (result.status) {
    "submitted" -> "\u5df2\u63d0\u4ea4 ${result.sentDigits} \u4e2a\u6309\u952e\uff0c\u7b49\u5f85\u5bf9\u65b9\u54cd\u5e94"
    "partial" -> "\u5df2\u63d0\u4ea4 ${result.sentDigits}/${result.requestedDigits} \u4e2a\u6309\u952e\uff0c\u53d1\u9001\u5df2\u4e2d\u65ad"
    "invalid_digits" -> "\u8bf7\u8f93\u5165 1 \u81f3 32 \u4e2a\u6309\u952e\uff0c\u4ec5\u9650 0–9\u3001*\u3001#"
    "busy" -> "\u6b63\u5728\u53d1\u9001\u6309\u952e\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5"
    "budget_exceeded" -> "\u672c\u901a AI \u6309\u952e\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650\uff0c\u53ef\u4eba\u5de5\u63a5\u7ba1\u540e\u4f7f\u7528\u952e\u76d8"
    "unavailable" -> "\u901a\u8bdd\u6216 AI \u63a7\u5236\u6743\u5df2\u53d8\u5316\uff0c\u5df2\u505c\u6b62\u53d1\u9001\u6309\u952e"
    else -> "\u672a\u80fd\u5b8c\u6210\u6309\u952e\u53d1\u9001\uff0c\u8bf7\u7b49\u5f85\u5bf9\u65b9\u54cd\u5e94\u540e\u518d\u64cd\u4f5c"
}

suspend fun CallRuntime.hangup(expectedCallId: String? = null): CallActionResult = onMain {
    if (!settings.state.value.enabled || !armed) return@onMain report("AI \u7535\u8bdd\u5c1a\u672a\u51c6\u5907\u597d")
    val call = liveCalls().singleOrNull()
    if (expectedCallId != null && call?.id != expectedCallId) return@onMain report(CALL_CHANGED)
    if (call == null || call.phase == CallPhase.DISCONNECTING || !carrierCall(call.call)) {
        return@onMain report("\u6ca1\u6709\u53ef\u6302\u65ad\u7684\u5355\u8def\u8fd0\u8425\u5546\u901a\u8bdd")
    }
    // Shared by local and validated remote hangup; stop keys before waiting for AI cleanup.
    dtmf.cancelPending()
    call.suppressed = true
    val active = cancelWork("\u7528\u6237\u6302\u65ad")
    val cleaned = awaitCleanup(active)
    val endedMessage = if (cleaned) "Android \u5df2\u786e\u8ba4\u901a\u8bdd\u7ed3\u675f" else "Android \u5df2\u786e\u8ba4\u901a\u8bdd\u7ed3\u675f\uff1b\u97f3\u9891\u6062\u590d\u5c1a\u672a\u786e\u8ba4"
    if (confirmedEnded(call)) return@onMain ok(endedMessage)
    if (!isCurrentCall(call, expectedCallId) || call.phase == CallPhase.DISCONNECTING) return@onMain report(CALL_CHANGED)
    if (runCatching {
            if (call.phase == CallPhase.RINGING) call.call.reject(false, null) else call.call.disconnect()
        }.isFailure) return@onMain report("Android \u672a\u80fd\u53d1\u51fa\u6302\u65ad\u8bf7\u6c42")
    val ended = waitFor(CallPolicy.CONTROL_TIMEOUT_MS) { confirmedEnded(call) } || confirmedEnded(call)
    if (ended) ok(endedMessage) else report("Android \u5c1a\u672a\u786e\u8ba4\u901a\u8bdd\u7ed3\u675f\uff0c\u8bf7\u67e5\u770b\u7cfb\u7edf\u7535\u8bdd\u754c\u9762")
}

suspend fun CallRuntime.cancelAutoAnswer(expectedCallId: String? = null): CallActionResult = onMain {
    val current = work
    val target = current?.track
    if (current == null || target == null || !isPendingAutoAnswer(current, target) ||
        !isCurrentCall(target, expectedCallId)) {
        return@onMain fail("\u6ca1\u6709\u53ef\u53d6\u6d88\u7684\u8fd9\u6b21\u81ea\u52a8\u63a5\u542c")
    }
    val active = cancelWork("\u5df2\u53d6\u6d88\u672c\u6b21 AI \u63a5\u542c")
    if (!awaitCleanup(active)) return@onMain fail("\u5df2\u53d6\u6d88 AI \u63a5\u542c\uff0c\u6e05\u7406\u5c1a\u672a\u786e\u8ba4")
    if (isCurrentCall(target, expectedCallId) && target.phase == CallPhase.RINGING) ok("\u5df2\u53d6\u6d88 AI \u63a5\u542c\uff0c\u7535\u8bdd\u7ee7\u7eed\u54cd\u94c3")
    else ok("\u5df2\u53d6\u6d88\u672c\u6b21 AI \u63a5\u542c")
}

suspend fun CallRuntime.takeover(): CallActionResult = takeover(null)

internal suspend fun CallRuntime.takeover(callId: String?): CallActionResult = onMain {
    val current = work
    if (current == null || (callId != null && callId != current.id)) return@onMain fail("\u8fd9\u6b21 AI \u901a\u8bdd\u5df2\u7ed3\u675f")
    dtmf.cancelPending()
    current.track?.suppressed = true
    val active = cancelWork(if (current.pendingRing) "\u5df2\u53d6\u6d88\u672c\u6b21 AI \u63a5\u542c" else "\u5df2\u505c\u6b62 AI\uff0c\u901a\u8bdd\u4ea4\u7ed9\u7cfb\u7edf\u62e8\u53f7\u5668")
    if (awaitCleanup(active)) ok(detail ?: "\u5df2\u505c\u6b62 AI")
    else report("AI \u5df2\u505c\u6b62\uff0c\u901a\u8bdd\u97f3\u9891\u6062\u590d\u5c1a\u672a\u786e\u8ba4\uff0c\u8bf7\u67e5\u770b\u7cfb\u7edf\u7535\u8bdd\u754c\u9762")
}
