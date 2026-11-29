package com.orbit.assistant.calls

import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.util.Log
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.R
import com.orbit.assistant.voice.cascade.CallUse
import com.orbit.assistant.voice.cascade.CascadeCallProvider
import com.orbit.assistant.voice.model.VoiceErrorCategory
import com.orbit.assistant.voice.model.VoiceModelError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.orbit.assistant.calls.CallRuntime.CallProblem
import com.orbit.assistant.calls.CallRuntime.MediaStage
import com.orbit.assistant.calls.CallRuntime.Work
import com.orbit.assistant.calls.CallRuntime.Companion.MAX_MEDIA_DIAGNOSTICS
import com.orbit.assistant.calls.CallRuntime.Companion.PHONE_DTMF_PROMPT
import com.orbit.assistant.calls.CallRuntime.Companion.FAREWELL_ENDING
import com.orbit.assistant.calls.CallRuntime.Companion.TOKEN

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u4e00\u6b21 AI \u901a\u8bdd\u7684\u6267\u884c\u3001\u5524\u9192\u9501\u4e0e\u53d6\u6d88
internal fun CallRuntime.startWork(attempt: Work) {
    check(work == null)
    work = attempt
    detail = app.getString(
        if (attempt.automatic) R.string.calls_answer_pending else R.string.calls_notification_preparing,
    )
    if (attempt.automatic) {
        attempt.autoDelayEndsAt = SystemClock.elapsedRealtime() + attempt.config.autoAnswerDelaySeconds * 1_000L
    }
    attempt.job = scope.launch(start = CoroutineStart.LAZY) { runWork(attempt) }
    publish()
    attempt.job?.start()
}

internal suspend fun CallRuntime.waitAutoAnswerDelay(w: Work) {
    while (w.automatic) {
        val remaining = (w.autoDelayEndsAt ?: break) - SystemClock.elapsedRealtime()
        if (remaining <= 0L) break
        withTimeoutOrNull(minOf(1_000L, remaining)) { w.skipAutoDelay.await() }
        publish()
    }
    w.autoDelayEndsAt = null
    detail = app.getString(R.string.calls_notification_answer_preparing)
    publish()
}

/** A user-confirmed outgoing attempt owns a temporary lease, independent of auto-answer. */
internal suspend fun CallRuntime.ensureOutgoingForegroundService(w: Work) {
    if (standbyService == null) {
        if (!requestCallForegroundService(incoming = false)) {
            throw CallProblem(standbyStartError ?: "\u5916\u547c\u540e\u53f0\u7535\u8bdd\u670d\u52a1\u672a\u80fd\u542f\u52a8\uff0c\u672a\u62e8\u53f7")
        }
        if (!awaitCallForegroundReady(
                isStarting = { standbyStarting },
                isReady = { work === w && standbyService?.leaseAvailable == true },
            )) {
            throw CallProblem(standbyStartError ?: "Android \u672a\u786e\u8ba4\u5916\u547c\u540e\u53f0\u7535\u8bdd\u670d\u52a1\u542f\u52a8\uff0c\u672a\u62e8\u53f7")
        }
    }
    requireOutgoingForegroundService(w)
}

internal fun CallRuntime.requireOutgoingForegroundService(w: Work) {
    val leaseReady = standbyService?.leaseAvailable == true && CallStandbyService.notificationsAvailable(app)
    if (work !== w || !leaseReady || !hasOutgoingForegroundWork()) {
        throw CallProblem(standbyStartError ?: "\u5916\u547c\u540e\u53f0\u7535\u8bdd\u670d\u52a1\u4e0d\u53ef\u7528\uff0cAI \u672a\u6267\u884c\u540e\u7eed\u64cd\u4f5c")
    }
}

internal suspend fun CallRuntime.runWork(w: Work) {
    try {
        if (!notifications.show(w.id, detail.orEmpty(), ringing = w.direction == CallDirection.INCOMING)) {
            throw CallProblem("\u9700\u8981\u6253\u5f00 AI \u7535\u8bdd\u901a\u77e5\uff0c\u624d\u80fd\u968f\u65f6\u53d6\u6d88\u6216\u63a5\u7ba1")
        }
        if (!interactiveForeground()) acquireCallWakeLock(w, 20_000L)
        if (w.direction == CallDirection.OUTGOING) ensureOutgoingForegroundService(w)
        if (w.automatic) waitAutoAnswerDelay(w)
        prerequisite(ignoreWork = true)?.let { throw CallProblem(it) }
        validateTarget(w)
        val helper = shell ?: throw CallProblem("Orbit \u5185\u7f6e\u52a9\u624b\u672a\u8fde\u63a5")
        val migrated = realtimeController.migrated
        val standard = standardCalls
        // \u6807\u51c6\u901a\u8bdd:\u6240\u5c5e\u4efb\u52a1\u7684\u72b6\u6001\u6bcf\u8f6e\u4f5c\u4e3a\u5c3e\u968f\u9644\u6ce8\u7ed9\u7535\u8bdd\u524d\u53f0,\u7cfb\u7edf\u63d0\u793a\u4fdd\u6301\u5b57\u8282\u4e0d\u53d8
        val ownerBackground = w.ownerTask?.let(PhoneDesk::background)
        val provider = if (standard) CascadeCallProvider(cascade, CallUse.Phone, background = ownerBackground) else if (migrated) {
            try {
                realtimeController.callProvider()
            } catch (e: VoiceModelError) {
                throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u53ef\u7528\uff0c\u8bf7\u68c0\u67e5\u8bed\u97f3\u6a21\u578b")
            }
        } else ProfileRealtimeProvider()
        val profile = if (migrated) {
            activeVoiceProfile()
        } else {
            voiceProfiles.get(w.config.activeVoiceProfileId)
                ?: throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u53ef\u7528\uff0c\u8bf7\u91cd\u65b0\u9009\u62e9")
        }
        val credentials = if (standard) VolcRealtimeCredentials() else if (migrated) {
            try {
                realtimeController.credentials()
            } catch (e: VoiceModelError) {
                throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u51ed\u636e\u4e0d\u53ef\u7528\uff0c\u8bf7\u91cd\u65b0\u4fdd\u5b58")
            }
        } else {
            withContext(Dispatchers.IO) { voiceProfiles.credentials(profile.id) }
                ?: throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u51ed\u636e\u4e0d\u53ef\u7528\uff0c\u8bf7\u91cd\u65b0\u4fdd\u5b58")
        }
        if (!probeAudio()) throw CallProblem(audioDetail ?: "\u6b64\u8bbe\u5907\u7684\u53cc\u5411\u901a\u8bdd\u97f3\u9891\u4e0d\u53ef\u7528")
        if (shell !== helper || w.config.audioMode != settings.state.value.audioMode) {
            throw CallProblem("\u901a\u8bdd\u97f3\u9891\u8bbe\u7f6e\u5df2\u53d8\u5316\uff0c\u8bf7\u91cd\u8bd5")
        }
        validateTarget(w)
        val ownerRules = withContext(Dispatchers.IO) {
            runCatching { instructions.promptSnapshot() }
                .getOrElse { throw CallProblem("\u65e0\u6cd5\u8bfb\u53d6\u7535\u8bdd\u4ea4\u4ee3\uff0c\u672a\u7531 AI \u64cd\u4f5c\u7535\u8bdd") }
        }
        validateTarget(w)
        // \u73b0\u6709\u7535\u8bdd\u63d0\u793a\u5728\u524d,\u7535\u8bdd\u524d\u53f0\u8bf4\u660e\u5728\u540e;\u5b9e\u65f6\u901a\u8bdd\u628a\u5f00\u573a\u65f6\u6240\u5c5e\u4efb\u52a1\u7684\u72b6\u6001\u5199\u8fdb\u63d0\u793a,\u4e4b\u540e\u53d8\u4e86\u518d\u63a8
        val systemPrompt = PhoneDesk.systemPrompt(
            CallPolicy.prompt(w.config.systemPrompt, w.direction, ownerRules, task = w.task) + PHONE_DTMF_PROMPT,
            task = w.task.takeIf { w.direction == CallDirection.OUTGOING },
            openingOwnerTask = if (standard) null else PhoneDesk.renderOwnerTask(w.ownerTask?.value),
            canCue = PhoneDesk.canCue(standard, profile.protocol),
        )
        try {
            provider.validate(profile, systemPrompt, enablePhoneDtmf = true)
        } catch (_: IllegalArgumentException) {
            throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u6216\u672c\u6b21\u4ea4\u4ee3\u65e0\u6548\uff0c\u672a\u7531 AI \u64cd\u4f5c\u7535\u8bdd\uff1b\u8bf7\u68c0\u67e5\u914d\u7f6e\u6216\u7f29\u77ed\u4ea4\u4ee3")
        } catch (_: VoiceModelError) {
            throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u53ef\u7528\uff0c\u672a\u7531 AI \u64cd\u4f5c\u7535\u8bdd")
        }
        val session = startCallSession(
            direction = w.direction,
            connect = {
                validateSessionTarget(w, helper)
                w.mediaStage = MediaStage.VOLC_CONNECT
                val connected = withTimeoutOrNull(5_000L) {
                    provider.connect(profile, credentials, systemPrompt, enablePhoneDtmf = true)
                        .also { w.session = it } // Adopt before the timeout/cancellation boundary.
                } ?: throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u8fde\u63a5\u8d85\u65f6\uff0c\u672a\u7531 AI \u63a5\u7ba1")
                if (!connected.setMuted(true)) throw CallProblem("\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u672a\u8fdb\u5165\u5c31\u7eea\u72b6\u6001")
                validateSessionTarget(w, helper)
                connected
            },
            awaitCarrier = {
                if (!withContext(Dispatchers.IO) { access.ready() }) {
                    armed = false
                    throw CallProblem("\u7cfb\u7edf\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u4e0d\u53ef\u7528\uff0c\u672a\u7531 AI \u64cd\u4f5c\u7535\u8bdd")
                }
                prerequisite(ignoreWork = true)?.let { throw CallProblem(it) }
                val ringingCall = w.track
                if (w.automatic && ringingCall != null && (ringingCall.initialRingPolicy?.incomingScope == IncomingScope.STRANGERS ||
                        settings.state.value.incomingScope == IncomingScope.STRANGERS)) {
                    val number = ringingCall.number
                    if (number == null || !isUnsavedNumber(number) || ringingCall.number != number) {
                        throw CallProblem(app.getString(R.string.calls_strangers_note))
                    }
                }
                validateTarget(w)
                w.mediaStage = MediaStage.TELECOM_CONNECT
                if (w.direction == CallDirection.INCOMING) {
                    val target = w.track ?: throw CallProblem("\u6765\u7535\u5df2\u7ed3\u675f")
                    w.answerSent = true
                    w.telecomActionIssued = true
                    detail = "\u6b63\u5728\u7b49\u5f85 Android \u786e\u8ba4\u63a5\u542c"
                    if (runCatching { target.call.answer(VideoProfile.STATE_AUDIO_ONLY) }.isFailure) {
                        throw CallProblem("Android \u672a\u80fd\u53d1\u51fa\u63a5\u542c\u8bf7\u6c42")
                    }
                    publish()
                } else {
                    if (liveCalls().isNotEmpty() || managedCallPresent() != false) throw CallProblem("\u5df2\u6709\u901a\u8bdd\u6216\u65e0\u6cd5\u786e\u8ba4\u7a7a\u95f2\uff0c\u672a\u62e8\u53f7")
                    val sim = w.sim ?: throw CallProblem("\u6ca1\u6709\u53ef\u7528\u7684 SIM")
                    val number = w.requestedNumber ?: throw CallProblem("\u6ca1\u6709\u53ef\u7528\u7684\u7535\u8bdd\u53f7\u7801")
                    // Recheck the chosen account before placing the call; Telecom must not fall
                    // back to another SIM if the selection disappeared during preparation.
                    readSims()
                    if (w.lockedDialTicket != null && !withContext(Dispatchers.IO) { access.ready() }) {
                        armed = false
                        throw CallProblem("\u7cfb\u7edf\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u4e0d\u53ef\u7528\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa")
                    }
                    if (sims.none { it.handle == sim.handle }) throw CallProblem("\u9009\u5b9a\u7684\u62e8\u53f7 SIM \u5df2\u4e0d\u53ef\u7528\uff0c\u8bf7\u91cd\u65b0\u9009\u62e9")
                    prerequisite(ignoreWork = true)?.let { throw CallProblem(it) }
                    if (liveCalls().isNotEmpty() || managedCallPresent() != false) throw CallProblem("\u5df2\u6709\u901a\u8bdd\u6216\u65e0\u6cd5\u786e\u8ba4\u7a7a\u95f2\uff0c\u672a\u62e8\u53f7")
                    if (isEmergency(number) != false) throw CallProblem("\u65e0\u6cd5\u786e\u8ba4\u6b64\u53f7\u7801\u53ef\u5b89\u5168\u62e8\u6253")
                    val extras = Bundle().apply {
                        putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim.handle)
                        putBundle(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS, Bundle().apply { putString(TOKEN, w.id) })
                    }
                    validateLockedDial(w)
                    requireOutgoingForegroundService(w)
                    w.placed = true
                    w.telecomActionIssued = true
                    val issued = try {
                        checkNotNull(telecom).placeCall(Uri.fromParts(PhoneAccount.SCHEME_TEL, number, null), extras)
                        true
                    } catch (_: SecurityException) {
                        false
                    } catch (_: RuntimeException) {
                        false
                    }
                    lockedDial?.takeIf { it.ticket === w.lockedDialTicket }?.let {
                        finishLockedDial(it, if (issued) "\u6b63\u5728\u7b49\u5f85 Android \u786e\u8ba4\u9501\u5c4f\u62e8\u53f7" else "Android \u62d2\u7edd\u9501\u5c4f\u62e8\u53f7")
                    }
                    if (!issued) {
                        throw CallProblem("Android \u62d2\u7edd\u62e8\u53f7")
                    }
                    if (!waitFor(CallPolicy.DIAL_TIMEOUT_MS) { w.track != null }) {
                        throw CallProblem("\u672a\u6536\u5230\u8be5\u53f7\u7801\u7684 Android \u901a\u8bdd\u56de\u8c03\uff0c\u8bf7\u67e5\u770b\u7cfb\u7edf\u62e8\u53f7\u5668")
                    }
                }
                val limit = if (w.direction == CallDirection.INCOMING) CallPolicy.CONTROL_TIMEOUT_MS else 55_000L
                if (!waitFor(limit) { w.track?.phase == CallPhase.ACTIVE }) {
                    throw CallProblem("Android \u672a\u786e\u8ba4\u901a\u8bdd\u63a5\u901a\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                }
                val target = w.track ?: throw CallProblem("\u901a\u8bdd\u5df2\u7ed3\u675f")
                if (!carrierCall(target.call) || liveCalls().singleOrNull() !== target) {
                    throw CallProblem("\u5f53\u524d\u901a\u8bdd\u65e0\u6cd5\u7531 AI \u5b89\u5168\u63a5\u7ba1")
                }
                w.activeAt = System.currentTimeMillis()
                w.activeElapsed = SystemClock.elapsedRealtime()
                acquireCallWakeLock(w)
                w.bridging = true
                detail = "\u5df2\u63a5\u901a\uff0c\u6b63\u5728\u5efa\u7acb\u53cc\u5411\u97f3\u9891"
                publish()
            },
        )
        runAudio(w, helper, session, pushOwnerTask = !standard, canCue = PhoneDesk.canCue(standard, profile.protocol))
    } catch (e: CancellationException) {
        // Coroutine cancellation may carry a secondary descriptor-close exception.
        if (BuildConfig.DEBUG) e.suppressed.take(MAX_MEDIA_DIAGNOSTICS).forEach { debugMediaException(w, it) }
        throw e
    } catch (e: CallProblem) {
        debugMediaException(w, e)
        w.stopReason.record(e.message ?: "AI \u7535\u8bdd\u672a\u5c31\u7eea")
    } catch (e: CallMediaFailure) {
        debugMediaException(w, e)
        if (w.stopReason.value == null) {
            w.stopReason.record(shellAudioFailure(w) ?: e.message ?: "\u901a\u8bdd\u97f3\u9891\u5df2\u65ad\u5f00")
        }
    } catch (e: VolcRealtimeException) {
        debugMediaException(w, e)
        w.stopReason.record(when (e.kind) {
            VolcRealtimeException.Kind.AUTH -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u62d2\u7edd\u8ba4\u8bc1\uff0c\u8bf7\u68c0\u67e5\u7535\u8bdd\u8bed\u97f3\u51ed\u636e\u548c\u670d\u52a1\u5f00\u901a\u72b6\u6001"
            VolcRealtimeException.Kind.RATE_LIMITED -> "\u5b9e\u65f6\u8bed\u97f3\u8fbe\u5230\u670d\u52a1\u9650\u989d\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
            VolcRealtimeException.Kind.TIMEOUT, VolcRealtimeException.Kind.NETWORK -> "\u5b9e\u65f6\u8bed\u97f3\u8fde\u63a5\u4e0d\u53ef\u7528\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
            VolcRealtimeException.Kind.BACKPRESSURE -> "\u5b9e\u65f6\u97f3\u9891\u62e5\u585e\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
            else -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u672a\u80fd\u7ee7\u7eed\uff0c\u8bf7\u68c0\u67e5\u901a\u8bdd\u914d\u7f6e"
        })
    } catch (e: VoiceModelError) {
        debugMediaException(w, e)
        w.stopReason.record(when (e.category) {
            VoiceErrorCategory.AUTH_FAILED -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u62d2\u7edd\u8ba4\u8bc1\uff0c\u8bf7\u68c0\u67e5\u7535\u8bdd\u8bed\u97f3\u51ed\u636e\u548c\u670d\u52a1\u5f00\u901a\u72b6\u6001"
            VoiceErrorCategory.RATE_LIMITED -> "\u5b9e\u65f6\u8bed\u97f3\u8fbe\u5230\u670d\u52a1\u9650\u989d\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
            VoiceErrorCategory.TIMEOUT, VoiceErrorCategory.NETWORK -> "\u5b9e\u65f6\u8bed\u97f3\u8fde\u63a5\u4e0d\u53ef\u7528\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
            else -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u672a\u80fd\u7ee7\u7eed\uff0c\u8bf7\u68c0\u67e5\u901a\u8bdd\u914d\u7f6e"
        })
    } catch (e: Exception) {
        debugMediaException(w, e)
        w.stopReason.record("AI \u97f3\u9891\u8fde\u63a5\u5931\u8d25\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
    } finally {
        withContext(NonCancellable) {
            w.mediaStage = MediaStage.RELEASE
            runCatching { w.session?.close() }.onFailure { debugMediaException(w, it) }
            val restored = try { restoreAudio(w) } finally { releaseCallWakeLock(w) }
            if (w.stopReason.value == FAREWELL_ENDING) {
                val target = w.track
                val ended = target != null && (confirmedEnded(target) ||
                    waitFor(CallPolicy.CONTROL_TIMEOUT_MS) { confirmedEnded(target) } || confirmedEnded(target))
                w.stopReason.refine(FAREWELL_ENDING, if (ended) "\u901a\u8bdd\u5df2\u6536\u5c3e\uff0cAndroid \u5df2\u6302\u65ad"
                    else "\u901a\u8bdd\u5df2\u6536\u5c3e\uff0cAndroid \u672a\u786e\u8ba4\u6302\u65ad\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
            }
            val reason = w.stopReason.value ?: "AI \u5df2\u9000\u51fa\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
            if (BuildConfig.DEBUG) w.mediaCounters.playbackDiagnostic()?.let { Log.d("OrbitCallMedia", "playback $it") }
            w.track?.let {
                if (w.telecomActionIssued) {
                    val answeredByAi = w.aiActive && w.direction == CallDirection.INCOMING
                    val summaryRequested = settings.state.value.summaryEnabled && w.transcript.isNotEmpty()
                    val record = CallRecord(w.id, it.number, w.direction, w.activeAt ?: it.createdAt,
                        System.currentTimeMillis(), reason, w.transcript.toList(), task = w.task,
                        audioReport = w.mediaCounters.recordReport(),
                        summaryStatus = if (summaryRequested) SummaryStatus.PENDING else SummaryStatus.NOT_REQUESTED)
                    scope.launch {
                        records.append(record)
                        if (answeredByAi) notifications.completed(w.id, record.number, w.direction,
                            summaryPending = summaryRequested)
                        if (summaryRequested) summarizeCall(w.id, record.transcript)
                    }
                }
            }
            if (work === w) {
                lockedDial?.takeIf { it.ticket === w.lockedDialTicket }?.let {
                    finishLockedDial(it, reason, cancelUnplacedWork = false)
                }
                work = null
                detail = if (restored) reason else "$reason\uff1b\u97f3\u9891\u6062\u590d\u5c1a\u672a\u786e\u8ba4"
                if (w.lockedDialTicket != null) lockedDialDetail = detail
                stopBackgroundStandbyIfUnneeded()
                if (w.telecomActionIssued && w.track?.phase == CallPhase.ACTIVE) notifications.handoff()
                else notifications.clear()
                publish()
            }
            w.result.complete(fail(detail ?: reason))
            w.cleaned.complete(restored)
        }
    }
}

/** Only a pending AI attempt or active call can hold a timed partial wake lock. */
internal fun CallRuntime.acquireCallWakeLock(w: Work, timeoutMs: Long = CallStandbyPolicy.activeWakeBudgetMs(w.config.maxCallSeconds)) {
    releaseCallWakeLock(w)
    runCatching {
        val power = app.getSystemService(PowerManager::class.java) ?: return
        val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Orbit:ActiveCall")
        lock.setReferenceCounted(false)
        w.wakeLock = lock
        lock.acquire(timeoutMs)
    }.onFailure { debugMediaException(w, it) }
}

internal fun CallRuntime.releaseCallWakeLock(w: Work) {
    val lock = w.wakeLock ?: return
    w.wakeLock = null
    runCatching { if (lock.isHeld) lock.release() }.onFailure { debugMediaException(w, it) }
}

internal fun CallRuntime.cancelWork(reason: String): Work? {
    val active = work ?: return null
    active.stopReason.record(reason)
    active.track?.suppressed = true
    active.job?.cancel()
    publish()
    return active
}

internal suspend fun CallRuntime.awaitCleanup(w: Work?): Boolean =
    w == null || withTimeoutOrNull(CallPolicy.CONTROL_TIMEOUT_MS) { w.cleaned.await() } == true

internal suspend fun CallRuntime.awaitResult(w: Work): CallActionResult = try {
    w.result.await()
} catch (e: CancellationException) {
    if (!w.telecomActionIssued && !w.automatic && work === w) cancelWork("\u64cd\u4f5c\u5df2\u53d6\u6d88\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
    throw e
}

internal suspend fun CallRuntime.waitFor(timeout: Long, test: () -> Boolean): Boolean =
    withTimeoutOrNull(timeout) { changes.first { test() }; true } == true
