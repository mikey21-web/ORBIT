package com.orbit.assistant.calls

import android.Manifest
import android.content.pm.PackageManager
import android.provider.ContactsContract.PhoneLookup
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.telecom.Call
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.VideoProfile
import android.telephony.SubscriptionManager
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.R
import com.orbit.assistant.voice.cascade.CallUse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.orbit.assistant.calls.CallRuntime.CarrierSim
import com.orbit.assistant.calls.CallRuntime.Tracked
import com.orbit.assistant.calls.CallRuntime.Work
import com.orbit.assistant.calls.CallRuntime.Companion.TOKEN

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u72b6\u6001\u53d1\u5e03\u3001\u524d\u7f6e\u6761\u4ef6\u4e0e\u901a\u8bdd\u5224\u5b9a
internal fun CallRuntime.publish() {
    dtmf.invalidate()
    val config = settings.state.value
    val enabled = config.enabled
    val calls = if (enabled) liveCalls() else emptyList()
    val current = calls.firstOrNull()
    val soleCall = calls.singleOrNull()
    val soleCallId = soleCall?.id
    if (soleCallId != liveTranscriptCallId) {
        liveTranscriptCallId = soleCallId
        liveTranscript.clear()
    }
    val active = work.takeIf { enabled }
    val notificationReady = enabled && notifications.ready()
    val pending = current != null && active != null && isPendingAutoAnswer(active, current) && calls.size == 1
    val countdown = active?.autoDelayEndsAt?.takeIf { pending }
        ?.let { it - SystemClock.elapsedRealtime() }?.takeIf { it > 0L }?.let { ((it + 999) / 1_000).toInt() }
    val pauseSeconds = if (enabled && config.autoAnswer) {
        CallPolicy.autoAnswerPauseRemainingMs(config, System.currentTimeMillis())
            .takeIf { it > 0L }?.let { 1L + (it - 1L) / 1000L }
    } else null
    val standbyNotify = enabled && config.autoAnswer && CallStandbyService.notificationsAvailable(app)
    val baseBlocker = if (enabled && config.autoAnswer) autoAnswerBlocker(config, notificationReady) else null
    val standbyBlocked = if (enabled && config.autoAnswer) when {
        !userUnlocked() -> "\u624b\u673a\u91cd\u542f\u540e\u987b\u5148\u7531\u673a\u4e3b\u89e3\u9501"
        !standbyNotify -> "\u8bf7\u5141\u8bb8\u540e\u53f0\u5f85\u547d\u901a\u77e5"
        baseBlocker != null -> baseBlocker
        pauseSeconds != null -> "\u81ea\u52a8\u63a5\u542c\u5df2\u6682\u505c"
        standbyStarting && standbyIncomingRequested -> null
        !isIncomingStandbyRunning() -> standbyStartError ?: "\u8bf7\u5728\u7535\u8bdd\u9875\u9762\u542f\u52a8\u540e\u53f0\u5f85\u547d"
        else -> null
    } else null
    val blocker = if (enabled && config.autoAnswer) baseBlocker ?: if (!canAutomaticallyAnswerHere()) {
        standbyBlocked ?: "\u540e\u53f0\u5f85\u547d\u6b63\u5728\u542f\u52a8"
    } else null else null
    val autoStage = when {
        countdown != null -> CallAutoAnswerStage.COUNTDOWN
        pending -> CallAutoAnswerStage.PREPARING
        active?.automatic == true && active.answerSent && active.stopReason.value == null && !active.aiActive ->
            CallAutoAnswerStage.ANSWERING
        !enabled || !config.autoAnswer -> CallAutoAnswerStage.OFF
        pauseSeconds != null -> CallAutoAnswerStage.PAUSED
        blocker != null -> CallAutoAnswerStage.BLOCKED
        calls.isNotEmpty() || active != null || unobservedManagedCall -> CallAutoAnswerStage.BUSY
        else -> CallAutoAnswerStage.STANDBY
    }
    val profile = activeVoiceProfile()
    val serviceReady = profile.credentialsConfigured && profile.connectionTested
    val deviceReady = enabled && armed && shell != null && audioReady
    val manualReady = deviceReady && serviceReady && prerequisite(ignoreWork = true, notificationReady = notificationReady) == null
    val dialReady = manualReady && sims.isNotEmpty()
    val autoAnswerReady = manualReady && config.audioVerified && CallStandbyService.notificationsAvailable(app) &&
        config.hasIncomingSelection && (config.incomingScope != IncomingScope.STRANGERS || hasContactsAccess()) &&
        (config.incomingScope != IncomingScope.TYPES || ScreenAccessibility.instance.value != null)
    mutable.value = CallRuntimeState(
        prepared = enabled && armed && !configuring,
        phase = current?.phase ?: when {
            active?.direction == CallDirection.OUTGOING -> CallPhase.DIALING
            enabled && unobservedManagedCall -> CallPhase.UNKNOWN
            else -> CallPhase.IDLE
        },
        direction = current?.direction ?: active?.direction,
        callId = calls.singleOrNull()?.id,
        number = current?.number ?: active?.requestedNumber,
        aiActive = active?.aiActive == true,
        voiceStage = active?.takeIf { it.aiActive }?.voiceStage,
        detail = if (enabled && unobservedManagedCall && current == null) "Android \u6b63\u5728\u901a\u8bdd\uff0c\u4f46 Orbit \u5c1a\u672a\u6536\u5230\u8be5\u901a\u8bdd\u7684\u56de\u8c03" else detail,
        pendingAutoAnswer = pending,
        autoAnswerStage = autoStage,
        autoAnswerRemainingSeconds = countdown,
        autoAnswerPauseRemainingSeconds = pauseSeconds,
        autoAnswerBlockedReason = blocker.takeIf { autoStage == CallAutoAnswerStage.BLOCKED },
        liveTranscript = liveTranscript.toList(),
        activeTask = soleCall?.taskBinding?.visibleFor(soleCall.call,
            soleCall.service.tracks(soleCall.call), carrierCall(soleCall.call)),
        historyWriteFailed = records.writeFailed.value,
        simOptions = sims.map { it.info },
        shellConnected = shell != null,
        notificationsAvailable = notificationReady,
        audioReady = enabled && audioReady,
        serviceReady = serviceReady,
        deviceReady = deviceReady,
        manualReady = manualReady,
        dialReady = dialReady,
        autoAnswerReady = autoAnswerReady,
        audioDetail = audioDetail,
        canAnswer = enabled && current?.phase == CallPhase.RINGING && current.direction == CallDirection.INCOMING &&
            !current.suppressed && calls.size == 1 && (active == null || active.track === current && !active.answerSent && active.stopReason.value == null) &&
            prerequisite(ignoreWork = true, notificationReady = notificationReady) == null && carrierCall(current.call),
        canHangUp = enabled && armed && current != null && current.phase != CallPhase.DISCONNECTING &&
            calls.size == 1 && carrierCall(current.call),
        canTakeOver = active != null && active.stopReason.value == null,
        canSendDtmf = enabled && current != null && current.phase == CallPhase.ACTIVE &&
            calls.size == 1 && current.service.tracks(current.call) && carrierCall(current.call),
        dtmfBusy = dtmf.busy,
        backgroundStandbyRunning = isIncomingStandbyRunning(),
        backgroundStandbyStarting = standbyStarting && standbyIncomingRequested,
        backgroundStandbyBlockedReason = standbyBlocked,
        lockedDialRequestId = lockedDial?.ticket?.id,
        lockedDialRemainingSeconds = lockedDial?.let(::remainingSeconds),
        lockedDialPreparing = lockedDial?.claimed == true,
        lockedDialDetail = lockedDialDetail,
    )
    changes.value++
}

internal fun CallRuntime.report(message: String): CallActionResult {
    detail = message
    publish()
    return fail(message)
}

internal fun CallRuntime.autoAnswerBlocker(config: CallConfig, notificationReady: Boolean? = null): String? = when {
    !config.audioVerified -> "\u8bf7\u5148\u786e\u8ba4\u5f53\u524d\u6a21\u5f0f\u7684\u53cc\u5411\u901a\u8bdd\u97f3\u9891"
    config.incomingScope == IncomingScope.STRANGERS && !hasContactsAccess() -> app.getString(R.string.calls_strangers_note)
    !config.hasIncomingSelection -> if (config.incomingScope == IncomingScope.TYPES)
        app.getString(R.string.calls_pick_types) else "\u81ea\u52a8\u63a5\u542c\u540d\u5355\u4e3a\u7a7a"
    config.incomingScope == IncomingScope.TYPES && ScreenAccessibility.instance.value == null ->
        app.getString(R.string.calls_type_accessibility)
    else -> prerequisite(ignoreWork = true, notificationReady = notificationReady)
        ?: if (!audioReady) audioDetail ?: "\u8bbe\u5907\u901a\u8bdd\u97f3\u9891\u5c1a\u672a\u51c6\u5907\u597d" else null
}

internal fun CallRuntime.prerequisite(
    ignoreWork: Boolean = false,
    notificationReady: Boolean? = null,
): String? = when {
    !settings.state.value.enabled -> "AI \u7535\u8bdd\u5df2\u5173\u95ed"
    configuring -> "AI \u7535\u8bdd\u6b63\u5728\u914d\u7f6e"
    !armed || !access.hasPhonePermissions() -> "\u8bf7\u5148\u51c6\u5907 AI \u7535\u8bdd"
    // Also shown on the standby checklist the blocked-standby notification opens (FlashPhone v1.1.15).
    shell == null -> app.getString(R.string.calls_setup_shell)
    standardCalls && cascade.blocker(CallUse.Phone) != null -> "\u8bf7\u5148\u5728\u8bed\u97f3\u8bbe\u7f6e\u91cc\u9009\u597d\u901a\u8bdd\u7684\u542c\u5199\u3001\u6717\u8bfb\u548c\u601d\u8003\u6a21\u578b"
    !activeVoiceProfile().credentialsConfigured -> "\u8bf7\u5148\u914d\u7f6e\u5b9e\u65f6\u8bed\u97f3\u51ed\u636e"
    !activeVoiceProfile().connectionTested -> "\u8bf7\u5148\u6d4b\u8bd5\u5b9e\u65f6\u8bed\u97f3\u8fde\u63a5"
    !(notificationReady ?: notifications.ready()) -> "\u8bf7\u5141\u8bb8 AI \u7535\u8bdd\u901a\u77e5\uff0c\u4ee5\u4fbf\u53d6\u6d88\u6216\u63a5\u7ba1"
    !ignoreWork && work?.direction == CallDirection.OUTGOING -> "\u5df2\u5728\u5904\u7406\u53e6\u4e00\u901a\u7535\u8bdd"
    else -> null
}

internal fun CallRuntime.isCurrentCall(target: Tracked, expectedCallId: String?): Boolean =
    liveCalls().singleOrNull() === target && (expectedCallId == null || target.id == expectedCallId)

internal fun CallRuntime.isPendingAutoAnswer(w: Work, target: Tracked): Boolean =
    w.automatic && w.track === target && target.phase == CallPhase.RINGING && !target.suppressed &&
        !w.answerSent && w.stopReason.value == null

internal fun CallRuntime.hasContactsAccess() =
    app.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

internal fun CallRuntime.confirmedStranger(t: Tracked?): Boolean =
    t?.unsavedNumber != null && t.unsavedNumber == t.number && hasContactsAccess() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || t.call.details.contactDisplayName.isNullOrBlank())

/** Only a successful, empty phone lookup qualifies. Never infer contact status from a missing name. */
internal suspend fun CallRuntime.isUnsavedNumber(number: String): Boolean = withContext(Dispatchers.IO) {
    if (!hasContactsAccess()) return@withContext false
    val uri = Uri.withAppendedPath(PhoneLookup.ENTERPRISE_CONTENT_FILTER_URI, Uri.encode(number))
    try {
        app.contentResolver.query(uri, arrayOf(PhoneLookup._ID), null, null, null)
            ?.use { !it.moveToFirst() } == true
    } catch (_: RuntimeException) {
        false
    }
}

internal fun CallRuntime.liveCalls() = tracked.values.filter { it.call.state != Call.STATE_DISCONNECTED }

internal fun CallRuntime.confirmedEnded(t: Tracked): Boolean = t.call.state == Call.STATE_DISCONNECTED ||
    (t.call !in tracked && managedCallPresent() == false)

internal fun CallRuntime.managedCallPresent(): Boolean? = try {
    telecom?.isInManagedCall
} catch (_: SecurityException) {
    null
} catch (_: RuntimeException) {
    null
}

internal fun CallRuntime.isEmergency(number: String): Boolean? = runCatching { telephony?.isEmergencyNumber(number) }.getOrNull()

internal fun CallRuntime.carrierCall(call: Call): Boolean {
    val d = call.details ?: return false
    if (d.videoState != VideoProfile.STATE_AUDIO_ONLY ||
        d.callProperties and (Call.Details.PROPERTY_SELF_MANAGED or Call.Details.PROPERTY_IS_EXTERNAL_CALL or
            Call.Details.PROPERTY_NETWORK_IDENTIFIED_EMERGENCY_CALL or Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE or
            Call.Details.PROPERTY_CONFERENCE or Call.Details.PROPERTY_RTT) != 0 ||
        call.parent != null || call.children.isNotEmpty()) return false
    val number = d.handle?.let { rawHandle ->
        if (rawHandle.scheme != PhoneAccount.SCHEME_TEL) return false
        CallPolicy.incomingNumber(rawHandle.schemeSpecificPart) ?: return false
    }
    val handle = d.accountHandle ?: return false
    if (subscription(handle) == null) return false
    return number == null || isEmergency(number) == false
}

internal fun CallRuntime.matchesOutgoing(w: Work, tracked: Tracked): Boolean = OutgoingCallMatch.matches(
    requestedNumber = w.requestedNumber,
    observedNumber = tracked.number,
    direction = tracked.direction,
    accountMatches = w.sim?.handle?.let { it == tracked.call.details?.accountHandle } == true,
    requestedToken = w.id,
    observedToken = runCatching { tracked.call.details?.intentExtras?.getString(TOKEN) }.getOrNull(),
)

internal suspend fun CallRuntime.readSims() {
    sims = if (!access.hasPhonePermissions()) emptyList() else withContext(Dispatchers.IO) {
        try {
            val service = telecom ?: return@withContext emptyList()
            val preferred = service.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
            val subscriptionService = app.getSystemService(SubscriptionManager::class.java)
            service.callCapablePhoneAccounts.mapNotNull { handle ->
                val id = subscription(handle) ?: return@mapNotNull null
                val sim = subscriptionService?.getActiveSubscriptionInfo(id) ?: return@mapNotNull null
                CarrierSim(CallSim("sim-$id", sim.displayName?.toString()?.take(80)
                    ?.ifBlank { null } ?: "SIM ${sim.simSlotIndex + 1}", handle == preferred), handle)
            }.distinctBy { it.info.id }
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }
}

// \u6309\u901a\u8bdd\u8d26\u6237\u53d6 SIM \u7684\u8ba2\u9605\u53f7\u8981 Android 11;\u66f4\u65e9\u7684\u7cfb\u7edf\u8bfb\u4e0d\u5230,\u5f53\u4f5c\u6ca1\u6709\u53ef\u9009\u7684 SIM\u3002
internal fun CallRuntime.subscription(handle: PhoneAccountHandle): Int? =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) null else runCatching {
        telephony?.createForPhoneAccountHandle(handle)?.subscriptionId?.takeIf { it >= 0 }
    }.getOrNull()

internal fun CallRuntime.callEndMessage(call: Tracked): String = when (call.call.details?.disconnectCause?.code) {
    android.telecom.DisconnectCause.BUSY -> "\u5bf9\u65b9\u5360\u7ebf\uff0c\u901a\u8bdd\u5df2\u7ed3\u675f"
    android.telecom.DisconnectCause.ERROR, android.telecom.DisconnectCause.RESTRICTED -> "Android \u62a5\u544a\u901a\u8bdd\u5931\u8d25"
    android.telecom.DisconnectCause.MISSED -> "\u6765\u7535\u672a\u63a5"
    else -> "\u901a\u8bdd\u5df2\u7ed3\u675f"
}
