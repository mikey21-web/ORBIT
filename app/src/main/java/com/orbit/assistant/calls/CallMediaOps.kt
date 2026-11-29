package com.orbit.assistant.calls

import android.media.AudioManager
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.R
import com.orbit.assistant.shell.IOrbitShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.orbit.assistant.calls.CallRuntime.CallProblem
import com.orbit.assistant.calls.CallRuntime.MediaStage
import com.orbit.assistant.calls.CallRuntime.Tracked
import com.orbit.assistant.calls.CallRuntime.Work
import com.orbit.assistant.calls.CallRuntime.Companion.MAX_MEDIA_DIAGNOSTICS
import com.orbit.assistant.calls.CallRuntime.Companion.MUTE_ACK_MS
import com.orbit.assistant.calls.CallRuntime.Companion.FAREWELL_ENDING

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u901a\u8bdd\u97f3\u9891\u6865\u63a5\u3001\u9759\u97f3\u79df\u7ea6\u4e0e\u6062\u590d
internal suspend fun CallRuntime.probeAudio(): Boolean {
    val helper = shell ?: return false
    val mode = settings.state.value.audioMode
    val epoch = ++probeEpoch
    val probe = withContext(Dispatchers.IO) { runCatching { helper.probeCallAudio(mode.wire) }.getOrNull() }
    if (helper !== shell || mode != settings.state.value.audioMode) return false
    val ready = probe?.getBoolean("ready") == true
    if (epoch == probeEpoch) {
        audioReady = ready
        audioDetail = if (ready) "\u97f3\u9891\u8def\u5f84\u5177\u5907\u8fd0\u884c\u6761\u4ef6\uff0c\u4ecd\u9700\u53cc\u5411\u5b9e\u673a\u9a8c\u8bc1"
            else probe?.getString("reason")?.take(160)?.takeIf { it.isNotBlank() } ?: "\u5185\u7f6e\u52a9\u624b\u65e0\u6cd5\u68c0\u6d4b\u7535\u8bdd\u97f3\u9891"
        publish()
    }
    return ready
}

/** [pushOwnerTask]:\u5b9e\u65f6\u901a\u8bdd\u91cc\u6240\u5c5e\u4efb\u52a1\u7684\u72b6\u6001\u53d8\u4e86\u8981\u63a8\u4e00\u53e5(\u6807\u51c6\u901a\u8bdd\u6bcf\u8f6e\u9644\u6ce8\u91cc\u5c31\u6709,\u4e0d\u7528\u63a8);[canCue]:\u89c1 [PhoneDesk.canCue]\u3002 */
internal suspend fun CallRuntime.runAudio(w: Work, helper: IOrbitShell, session: CallRealtimeSession, pushOwnerTask: Boolean = false,
                                         canCue: Boolean = true) {
    val greeting = CallPolicy.spokenGreeting(w.config.greeting, hasTask = w.task != null)
    val notification = app.getString(
        if (greeting.isBlank()) R.string.calls_notification_connected_waiting else R.string.calls_notification_connected,
    )
    if (!notifications.show(w.id, app.getString(R.string.calls_notification_connecting_audio), ringing = false)) {
        throw CallProblem("\u7535\u8bdd\u901a\u77e5\u4e0d\u53ef\u7528\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
    }
    // Capture is never started while ringing, dialing, held, or in a different call.
    val target = w.track ?: throw CallProblem("\u901a\u8bdd\u5df2\u7ed3\u675f")
    if (!sameActiveMuteTarget(w, target) || target.suppressed || shell !== helper) {
        throw CallProblem("\u901a\u8bdd\u72b6\u6001\u5df2\u53d8\u66f4\uff0cAI \u672a\u63a5\u5165\u97f3\u9891")
    }
    w.mediaStage = MediaStage.MUTE_ACQUIRE
    val mute = acquireTelecomMute(w, target, helper)
    if (!sameActiveMuteTarget(w, target) || target.suppressed || shell !== helper ||
        !settings.state.value.enabled || !mute.isConfirmed(target.service.telecomMuted, microphoneMuted())) {
        throw CallProblem("\u901a\u8bdd\u72b6\u6001\u6216\u9759\u97f3\u5df2\u53d8\u66f4\uff0cAI \u672a\u63a5\u5165\u97f3\u9891")
    }
    w.mediaStage = MediaStage.SHELL_OPEN
    w.audioHelper = helper
    val audioAccount = target.call.details?.accountHandle
    val channel = awaitCallAudioOpen(
        isCurrent = {
            sameActiveMuteTarget(w, target) && !target.suppressed && shell === helper &&
                target.call.details?.accountHandle == audioAccount &&
                (w.direction != CallDirection.OUTGOING || (audioAccount != null && audioAccount == w.sim?.handle)) &&
                settings.state.value.enabled && w.config.audioMode == settings.state.value.audioMode &&
                mute.isConfirmed(target.service.telecomMuted, microphoneMuted())
        },
        nowMs = SystemClock::elapsedRealtime,
    ) {
        // A successful attempt transfers every descriptor to Work before cancellation can run cleanup.
        // Only the helper's resource-free readiness rejection can request another attempt.
        withContext(NonCancellable + Dispatchers.IO) {
            val result = helper.openCallAudio(w.config.audioMode.wire, w.audioOwner)
            if (result?.getBoolean("ready") != true) {
                if (result?.getString("errorCode") == "cellular_audio_not_ready") return@withContext null
                throw CallProblem(result?.getString("reason")?.take(160)?.takeIf { it.isNotBlank() } ?: "\u6b64\u8bbe\u5907\u672a\u5efa\u7acb\u53cc\u5411\u7535\u8bdd\u97f3\u9891")
            }
            val down = result.fd("downlink")
            val up = result.fd("uplink")
            if (down == null || up == null ||
                result.getInt("captureRate") != session.inputSampleRate ||
                result.getInt("playRate") != session.outputSampleRate) {
                runCatching { down?.close() }
                runCatching { up?.close() }
                throw CallProblem("\u5185\u7f6e\u52a9\u624b\u7684\u7535\u8bdd\u97f3\u9891\u683c\u5f0f\u4e0d\u517c\u5bb9")
            }
            val capture = ParcelFileDescriptor.AutoCloseInputStream(down)
            val playback = ParcelFileDescriptor.AutoCloseOutputStream(up)
            w.capture = capture
            w.playback = playback
            CallPcmBridge(capture, playback) {
                withContext(Dispatchers.IO) { runCatching { helper.flushCallAudio(w.audioOwner) }.getOrDefault(false) }
            }
        }
    }
    if (!sameActiveMuteTarget(w, target) || target.suppressed || shell !== helper ||
        !settings.state.value.enabled || !mute.isConfirmed(target.service.telecomMuted, microphoneMuted())) {
        throw CallProblem("\u901a\u8bdd\u72b6\u6001\u6216\u9759\u97f3\u5df2\u53d8\u66f4\uff0c\u672a\u53d1\u9001\u8bed\u97f3")
    }
    // 0 = \u4e0d\u9650\u65f6\u957f:\u8d85\u65f6\u957f\u6309\u300c\u6c38\u4e0d\u89e6\u53d1\u300d\u7ed9(\u5e93\u5bf9 Long.MAX_VALUE \u7684\u7b49\u5f85\u6709\u7279\u5224,\u4e0d\u4f1a\u6392\u95f9\u949f)
    val remaining = w.config.maxCallSeconds.takeIf { it > 0 }
        ?.let { (it * 1_000L - (SystemClock.elapsedRealtime() - w.activeElapsed)).coerceAtLeast(1) }
    w.mediaStage = MediaStage.PCM_BRIDGE
    // \u7535\u8bdd\u524d\u53f0:\u53ea\u80fd\u8bf7\u793a\u4e3b\u4eba;\u4e3b\u4eba\u7684\u56de\u590d\u548c\u4efb\u52a1\u72b6\u6001\u53ea\u5f53\u63d0\u793a\u4ea4\u7ed9\u6a21\u578b\u8f6c\u8ff0,\u4e0d\u539f\u6837\u5ff5\u7ed9\u5bf9\u65b9;
    // \u5230\u6302\u65ad\u8fd8\u6ca1\u4ea4\u7ed9\u6a21\u578b\u7684\u56de\u590d\u8bb0\u8fdb\u901a\u8bdd\u8bb0\u5f55(\u56de\u8c03\u53ef\u80fd\u6765\u81ea\u522b\u7684\u7ebf\u7a0b,\u56de\u4e3b\u7ebf\u7a0b\u5199)
    val desk = PhoneDesk(
        ownerTask = { w.ownerTask },
        ask = OwnerAskNotifier(app, app.ownerQuestions, w.ownerConversationId),
        cue = { text, ended -> session.sendCue(text, ended) },
        unrelayed = { reply -> scope.launch { appendTranscript(w.transcript, CallTranscriptLine.OWNER_UNRELAYED, reply) } },
        context = { text -> session.sendContext(text) },
        canCue = canCue,
    )
    try {
        withTimeoutOrNull(remaining ?: Long.MAX_VALUE) {
            coroutineScope {
                val ownerTaskPush = if (pushOwnerTask) launch { desk.pushOwnerTaskChanges() } else null
                // \u5230\u70b9\u524d\u8ba9 AI \u5148\u8bf4\u53e5\u9053\u522b(\u4e24\u5bb6\u4f9b\u5e94\u5546\u90fd\u7167\u5b57\u9762\u64ad);\u9053\u522b\u8d70\u81ea\u7136\u6302\u65ad\u65f6\u8fd9\u91cc\u63d0\u524d\u6536\u5c3e
                val closingJob = CallPolicy.closingDelayMs(remaining)?.let { closingAt ->
                    launch {
                        delay(closingAt)
                        if (work === w && w.stopReason.value == null && w.aiActive &&
                            !target.suppressed && sameActiveMuteTarget(w, target)) {
                            runCatching { session.sendGreeting(CallPolicy.CLOSING_LINE) }
                        }
                    }
                }
                val watchdog = launch {
                    var lastBytes = -1L
                    var stalled = 0
                    while (true) {
                        delay(if (w.aiActive) 1_500 else 350)
                        // \u9501\u6709\u81ea\u7136\u5230\u671f(\u5c24\u5176\u4e0d\u9650\u65f6\u957f\u6309\u65f6\u957f\u6863\u62ff\u7684\u9884\u7b97),\u5230\u671f\u5c31\u91cd\u65b0\u62ff,\u901a\u8bdd\u6ca1\u5b8c\u4e0d\u80fd\u653e
                        if (w.wakeLock?.isHeld == false) acquireCallWakeLock(w)
                        val stats = withContext(Dispatchers.IO) {
                            runCatching { helper.callAudioStats(w.audioOwner) }.getOrNull()
                        }
                        if (stats?.getBoolean("active") != true) {
                            throw CallMediaFailure(shellAudioStopDiagnostic(stats?.getString("reason"))
                                ?: "\u8bbe\u5907\u5df2\u505c\u6b62\u53cc\u5411\u97f3\u9891\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                        }
                        val bytes = stats.getLong("downBytes")
                        if (!w.aiActive) {
                            if (callAudioHasStarted(greeting, bytes, stats.getLong("upBytes"))) {
                                if (!notifications.show(w.id, notification, ringing = false)) {
                                    throw CallProblem("\u7535\u8bdd\u901a\u77e5\u4e0d\u53ef\u7528\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
                                }
                                w.aiActive = true
                                detail = notification
                                if (w.direction == CallDirection.INCOMING) {
                                    w.result.complete(ok(if (greeting.isBlank()) "Android \u5df2\u63a5\u542c\uff0cAI \u6b63\u5728\u7b49\u5f85\u5bf9\u65b9\u8bf4\u8bdd"
                                        else "Android \u5df2\u63a5\u542c\uff0c\u53cc\u5411\u97f3\u9891\u6865\u5df2\u5f00\u59cb\u4f20\u8f93"))
                                }
                                publish()
                            } else if (SystemClock.elapsedRealtime() - w.activeElapsed >= 7_000) {
                                throw CallMediaFailure("\u53cc\u5411\u97f3\u9891\u672a\u80fd\u53ca\u65f6\u5efa\u7acb\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                            }
                        } else {
                            stalled = if (lastBytes == bytes) stalled + 1 else 0
                            if (stalled >= 2) throw CallMediaFailure("\u8fd0\u8425\u5546\u97f3\u9891\u8f93\u5165\u65e0\u8fdb\u5c55\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                        }
                        lastBytes = bytes
                    }
                }
                try {
                    channel.run(
                        session, greeting, counters = w.mediaCounters,
                        onTranscript = { role, text -> appendTranscript(w.transcript, role, text) },
                        onStage = { stage ->
                            if (work === w && w.voiceStage != stage) {
                                w.voiceStage = stage
                                publish()
                            }
                        },
                        sendDtmf = { digits -> onMain { sendCallDtmf(target, digits, owner = w) } },
                        desk = desk::execute,
                        onFinalTranscript = { role, text ->
                            if (work === w && w.stopReason.value == null && target.phase == CallPhase.ACTIVE &&
                                liveCalls().singleOrNull() === target && liveTranscriptCallId == target.id &&
                                appendTranscript(liveTranscript, role, text)) {
                                publish()
                            }
                        },
                        playedOutputFrames = {
                            withContext(Dispatchers.IO) {
                                val stats = helper.callAudioStats(w.audioOwner)
                                if (stats?.getBoolean("upPlaybackHeadFresh") == true && stats.getBoolean("upPlaybackRouteReady")) {
                                    (stats.getLong("upPlaybackHeadFrames") - stats.getLong("upPlaybackPrimeFrames"))
                                        .coerceIn(0L, stats.getLong("upPlaybackEpochDataBytes") / 2L)
                                } else 0L
                            }
                        },
                        awaitFarewellDrain = { fence ->
                            if (!sameActiveMuteTarget(w, target) || target.suppressed || work !== w) false
                            else awaitFarewellPlayback(helper, w, fence)
                        },
                        commitFarewell = {
                            // No suspension: speech can still cancel the waiter up to this point.
                            if (target.suppressed || w.stopReason.value != null || shell !== helper ||
                                !settings.state.value.enabled || !sameActiveMuteTarget(w, target) ||
                                !mute.isConfirmed(target.service.telecomMuted, microphoneMuted())) false
                            else if (runCatching { target.call.disconnect() }.isSuccess) w.stopReason.record(FAREWELL_ENDING)
                            else false
                        },
                    )
                } finally {
                    watchdog.cancel()
                    closingJob?.cancel()
                    ownerTaskPush?.cancel()
                }
            }
        }
    } finally {
        // \u901a\u8bdd\u7ed3\u675f:\u64a4\u6389\u5f85\u56de\u7684\u95ee\u9898\u548c\u901a\u77e5,\u8fdf\u5230\u7684\u56de\u590d\u4e0d\u518d\u8f6c\u8fdb\u6765
        desk.close()
    }
    // A natural ending already issued the owner-bound disconnect with media still running.
    if (w.stopReason.value == FAREWELL_ENDING) return
    // \u4e0d\u9650\u65f6\u957f:\u6865\u6b63\u5e38\u8fd4\u56de\u53ea\u53ef\u80fd\u662f\u81ea\u7136\u7ed3\u675f(\u4e0a\u9762\u5df2\u63a5\u4f4f),\u5230\u8fd9\u91cc\u5c31\u662f\u5f02\u5e38\u4e4b\u5916\u7684\u515c\u5e95,\u522b\u8c0e\u62a5\u65f6\u957f\u4e0a\u9650
    if (w.config.maxCallSeconds <= 0) return
    val ending = "\u5df2\u8fbe\u5230 AI \u901a\u8bdd\u65f6\u957f\u4e0a\u9650"
    if (!w.stopReason.record(ending)) return
    w.mediaStage = MediaStage.RELEASE
    w.session?.close()
    val restored = restoreAudio(w)
    w.aiActive = false
    w.bridging = false
    if (!restored || work !== w || target.suppressed || !sameActiveMuteTarget(w, target)) return
    // \u6302\u65ad\u53ef\u80fd\u6ca1\u88ab\u786e\u8ba4:\u591a\u8bd5\u51e0\u6b21,\u522b\u5934\u4e00\u6b21\u6ca1\u786e\u8ba4\u5c31\u628a\u6d3b\u7535\u8bdd\u585e\u56de\u7528\u6237\u624b\u91cc
    var ended = false
    repeat(CallPolicy.HANGUP_ATTEMPTS) {
        if (ended || work !== w || target.suppressed || !sameActiveMuteTarget(w, target)) return@repeat
        ended = runCatching { target.call.disconnect() }.isSuccess &&
            (waitFor(CallPolicy.CONTROL_TIMEOUT_MS) { confirmedEnded(target) } || confirmedEnded(target))
    }
    w.stopReason.refine(ending, if (ended) "\u8fbe\u5230\u65f6\u957f\u4e0a\u9650\uff0cAndroid \u5df2\u6302\u65ad"
        else "\u8fbe\u5230\u65f6\u957f\u4e0a\u9650\uff0cAndroid \u672a\u786e\u8ba4\u6302\u65ad\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
}

internal suspend fun CallRuntime.awaitFarewellPlayback(helper: IOrbitShell, w: Work, fence: CallFarewellFence): Boolean {
    suspend fun reached(): Boolean {
        val stats = withContext(Dispatchers.IO) { runCatching { helper.callAudioStats(w.audioOwner) }.getOrNull() }
        return stats?.getBoolean("active") == true && fence.reached(
            playedEpoch = stats.getLong("upPlaybackEpoch", -1L),
            acceptedBytes = stats.getLong("upPlaybackEpochDataBytes", -1L),
            primeFrames = stats.getLong("upPlaybackPrimeFrames", -1L),
            playedFrames = stats.getLong("upPlaybackHeadFrames", -1L),
            fresh = stats.getBoolean("upPlaybackHeadFresh"),
            routed = stats.getBoolean("upPlaybackRouteReady"),
        )
    }
    return withTimeoutOrNull(10_000L) {
        while (!reached()) delay(100L)
        // Keep the collector live through the quiet tail; any new speech cancels this waiter.
        delay(if (fence.explicit) 1_000L else 3_500L)
        reached()
    } == true
}

internal fun CallRuntime.appendTranscript(lines: MutableList<CallTranscriptLine>, role: String, text: String): Boolean {
    val line = CallTranscriptLine(role, text.trim().take(CallHistory.MAX_LINE_LENGTH))
    if (line.text.isEmpty() || lines.lastOrNull() == line) return false
    if (lines.size >= CallHistory.MAX_LINES) lines.removeAt(0)
    lines.add(line)
    return true
}

internal suspend fun CallRuntime.acquireTelecomMute(w: Work, target: Tracked, helper: IOrbitShell): TelecomMuteLease {
    val service = target.service
    val lease = awaitTelecomMuteBaseline(
        isCurrent = { sameActiveMuteTarget(w, target) && !target.suppressed && settings.state.value.enabled &&
            shell === helper && runCatching { helper.asBinder().isBinderAlive }.getOrDefault(false) &&
            settings.state.value.credentialsConfigured && w.config.audioMode == settings.state.value.audioMode },
        nowMs = SystemClock::elapsedRealtime,
        sample = { TelecomMuteBaseline(
            cellularModeReady = runCatching { app.getSystemService(AudioManager::class.java)?.mode == AudioManager.MODE_IN_CALL }.getOrDefault(false),
            telecomMuted = service.telecomMuted,
            hardwareMuted = microphoneMuted(),
            observationRevision = service.muteObservationRevision,
        ) },
    )
    w.muteLease = lease
    if (lease.needsMuteRequest) {
        // Mark before the Binder request: an in-flight mute still needs a compensating
        // unmute if the acknowledgement times out while this exact call remains active.
        lease.markMuteRequested()
        if (!service.requestMute(target.call, true)) {
            throw CallProblem("Android \u672a\u63a5\u53d7\u672c\u6b21\u901a\u8bdd\u9759\u97f3\u8bf7\u6c42")
        }
    }
    val confirmed = awaitMute {
        sameActiveMuteTarget(w, target) && !target.suppressed &&
            lease.isConfirmed(service.telecomMuted, microphoneMuted())
    }
    if (!confirmed) throw CallProblem("Android \u672a\u786e\u8ba4\u901a\u8bdd\u9ea6\u514b\u98ce\u9759\u97f3\uff0cAI \u672a\u63a5\u5165\u97f3\u9891")
    return lease
}

internal fun CallRuntime.sameActiveMuteTarget(w: Work, target: Tracked): Boolean =
    target.phase == CallPhase.ACTIVE && sameMuteTarget(w, target)

internal fun CallRuntime.sameMuteTarget(w: Work, target: Tracked): Boolean =
    work === w && w.track === target && isCurrentCall(target, target.id) &&
        (target.phase == CallPhase.ACTIVE || target.phase == CallPhase.HOLDING) && target.service.tracks(target.call)

internal fun CallRuntime.microphoneMuted(): Boolean? = runCatching {
    app.getSystemService(AudioManager::class.java)?.isMicrophoneMute
}.getOrNull()

internal suspend fun CallRuntime.awaitMute(ready: () -> Boolean): Boolean = withTimeoutOrNull(MUTE_ACK_MS) {
    while (!ready()) delay(40)
    true
} == true

internal suspend fun CallRuntime.shellAudioFailure(w: Work): String? = withContext(Dispatchers.IO) {
    val helper = w.audioHelper ?: return@withContext null
    val stats = runCatching { helper.callAudioStats(w.audioOwner) }.getOrNull() ?: return@withContext null
    if (stats.getBoolean("active")) null else shellAudioStopDiagnostic(stats.getString("reason"))
}

internal suspend fun CallRuntime.restoreAudio(w: Work): Boolean {
    // Release and flush hardware media before making the handset microphone available again.
    val shellRestored = restoreShellAudio(w)
    val muteRestored = restoreTelecomMute(w)
    return shellRestored && muteRestored
}

internal suspend fun CallRuntime.restoreTelecomMute(w: Work): Boolean {
    val lease = w.muteLease ?: return true
    val target = w.track
    fun sameCall() = target != null && sameMuteTarget(w, target)
    val plan = lease.beginRelease(sameCall())
    if (plan == TelecomMuteLease.Release.REQUEST_UNMUTE && target != null) {
        // No suspension since sameCall() above. Do not send a global mute command on a
        // different call, even if this service is still bound after the original call ended.
        target.service.requestMute(target.call, false)
    }
    val restored = awaitMute {
        plan.confirmed(sameCall(), target?.service?.telecomMuted, microphoneMuted())
    }
    if (restored) w.muteLease = null
    return restored
}

internal suspend fun CallRuntime.restoreShellAudio(w: Work): Boolean = withContext(Dispatchers.IO) {
    val helper = w.audioHelper
    runCatching { w.capture?.close() }.onFailure { debugMediaException(w, it) }
    runCatching { w.playback?.close() }.onFailure { debugMediaException(w, it) }
    w.capture = null
    w.playback = null
    if (helper == null) return@withContext true
    runCatching {
        helper.stopCallAudio(w.audioOwner)
        val stats = helper.callAudioStats(w.audioOwner) ?: return@runCatching false
        w.mediaCounters.outputShellAccepted(
            bytes = stats.getLong("upBytes", -1L),
            zeroCount = stats.getLong("upWriteZeroCount", -1L),
            zeroMaxMs = stats.getLong("upWriteZeroMaxMs", -1L),
            lastWriteAgeMs = stats.getLong("upLastWriteAgeMs", -1L),
            playbackHeadFrames = stats.getLong("upPlaybackHeadFrames", -1L),
            flushMaxMs = stats.getLong("upFlushMaxMs", -1L),
            captureSilencedMs = if (stats.getBoolean("clientSilencedKnown")) stats.getLong("clientSilencedMaxMs", -1L) else -1L,
            playbackRebuilds = stats.getLong("upPlaybackRebuilds", -1L),
            rebuildDroppedBytes = stats.getLong("upRebuildDroppedBytes", -1L),
        )
        !stats.getBoolean("active") && stats.getBoolean("microphoneRestored")
    }.onFailure { debugMediaException(w, it) }.getOrDefault(false).also {
        if (it) w.audioHelper = null
    }
}

internal fun CallRuntime.debugMediaException(w: Work, error: Throwable) {
    if (!BuildConfig.DEBUG || w.mediaDiagnosticCount >= MAX_MEDIA_DIAGNOSTICS) return
    w.mediaDiagnosticCount++
    val type = error.javaClass.simpleName.take(64).ifBlank { "Exception" }
    Log.d("OrbitCallMedia", "stage=${w.mediaStage.name} exception=$type")
}

/** Never spend the outgoing ringing interval with an unattended cloud session. */
internal fun CallRuntime.validateSessionTarget(w: Work, helper: IOrbitShell) {
    prerequisite(ignoreWork = true)?.let { throw CallProblem(it) }
    if (shell !== helper || w.config.audioMode != settings.state.value.audioMode) {
        throw CallProblem("\u901a\u8bdd\u97f3\u9891\u8bbe\u7f6e\u6216\u5185\u7f6e\u52a9\u624b\u5df2\u53d8\u5316\uff0cAI \u672a\u63a5\u5165")
    }
    if (w.direction == CallDirection.INCOMING) {
        validateTarget(w)
    } else {
        requireOutgoingForegroundService(w)
        val target = w.track ?: throw CallProblem("\u5916\u547c\u901a\u8bdd\u5df2\u7ed3\u675f\uff0cAI \u672a\u63a5\u5165")
        val account = target.call.details?.accountHandle
        if (!sameActiveMuteTarget(w, target) || target.suppressed || !carrierCall(target.call) ||
            target.direction != CallDirection.OUTGOING || account == null || account != w.sim?.handle) {
            throw CallProblem("\u5916\u547c\u901a\u8bdd\u5df2\u53d8\u5316\uff0cAI \u672a\u63a5\u5165")
        }
    }
}

internal fun CallRuntime.validateTarget(w: Work) {
    if (w.direction == CallDirection.INCOMING) {
        val t = w.track
        if (t == null || !isCurrentCall(t, w.expectedCallId) || t.phase != CallPhase.RINGING ||
            t.direction != CallDirection.INCOMING || t.suppressed || !t.service.tracks(t.call) || !carrierCall(t.call)) {
            throw CallProblem("\u6765\u7535\u5df2\u53d8\u5316\uff0cAI \u672a\u63a5\u542c")
        }
        if (w.automatic) {
            if (!canAutomaticallyAnswerHere()) throw CallProblem("\u540e\u53f0\u5f85\u547d\u4e0d\u53ef\u7528\uff0c\u672c\u6b21\u6765\u7535\u7531\u7cfb\u7edf\u7535\u8bdd\u5904\u7406")
            val config = settings.state.value
            val initial = t.initialRingPolicy
            if (autoPauseWriting || initial == null ||
                !CallPolicy.callerAllowed(initial, t.number, t.ringObservedWallMs, t.type, confirmedStranger(t)) ||
                !CallPolicy.callerAllowed(config, t.number, type = t.type, isStranger = confirmedStranger(t)) || config.audioMode != w.config.audioMode ||
                SystemClock.elapsedRealtime() - t.ringObservedAt > CallPolicy.AUTO_ANSWER_WINDOW_MS) {
                throw CallProblem("\u6765\u7535\u5df2\u8d85\u65f6\u6216\u4e0d\u518d\u7b26\u5408\u81ea\u52a8\u63a5\u542c\u89c4\u5219")
            }
        }
    } else {
        if (liveCalls().isNotEmpty()) throw CallProblem("\u5df2\u6709\u901a\u8bdd\uff0c\u672a\u62e8\u53f7")
        validateLockedDial(w)
    }
}
