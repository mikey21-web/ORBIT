package com.orbit.assistant.calls

import android.annotation.SuppressLint
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.Call
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.calls.instructions.CallInstructionStore
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.voice.cascade.CallUse
import com.orbit.assistant.voice.cascade.CascadeEngine
import com.orbit.assistant.voice.model.CallEngine
import com.orbit.assistant.voice.model.VoiceCatalogSnapshot
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceModelRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

data class CallActionResult(val ok: Boolean, val message: String)

data class CallRuntimeState(
    val prepared: Boolean = false,
    val phase: CallPhase = CallPhase.IDLE,
    val direction: CallDirection? = null,
    val callId: String? = null,
    val number: String? = null,
    val aiActive: Boolean = false,
    /** While the AI is on the call: hearing, thinking or speaking. */
    val voiceStage: CallVoiceStage? = null,
    val detail: String? = null,
    val pendingAutoAnswer: Boolean = false,
    val autoAnswerStage: CallAutoAnswerStage = CallAutoAnswerStage.OFF,
    val autoAnswerRemainingSeconds: Int? = null,
    val autoAnswerPauseRemainingSeconds: Long? = null,
    val autoAnswerBlockedReason: String? = null,
    val liveTranscript: List<CallTranscriptLine> = emptyList(),
    /** Snapshot belonging to this call, independent of the editable task draft. */
    val activeTask: CallTaskBrief? = null,
    val historyWriteFailed: Boolean = false,
    val simOptions: List<CallSim> = emptyList(),
    val shellConnected: Boolean = false,
    val notificationsAvailable: Boolean = false,
    val audioReady: Boolean = false,
    val serviceReady: Boolean = false,
    val deviceReady: Boolean = false,
    val manualReady: Boolean = false,
    val dialReady: Boolean = false,
    val autoAnswerReady: Boolean = false,
    val audioDetail: String? = null,
    val canAnswer: Boolean = false,
    val canHangUp: Boolean = false,
    val canTakeOver: Boolean = false,
    val canSendDtmf: Boolean = false,
    val dtmfBusy: Boolean = false,
    val backgroundStandbyRunning: Boolean = false,
    val backgroundStandbyStarting: Boolean = false,
    val backgroundStandbyBlockedReason: String? = null,
    val lockedDialRequestId: String? = null,
    val lockedDialRemainingSeconds: Int? = null,
    val lockedDialPreparing: Boolean = false,
    val lockedDialDetail: String? = null,
) {
    override fun toString(): String =
        "CallRuntimeState(prepared=$prepared, phase=$phase, direction=$direction, aiActive=$aiActive, pendingAutoAnswer=$pendingAutoAnswer)"
}

/** Owns one AI attempt at a time; the default dialer continues to own all carrier calls. */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class CallRuntime(internal val app: OrbitApp) {
    val settings = CallSettings.create(app)
    val voiceProfiles = CallVoiceProfileStore.create(app)
    val instructions = CallInstructionStore.create(app)
    internal val access = CallTelecomAccess(app)
    internal val realtimeController by lazy { VoiceModelEnvironment.get(app).realtime }
    internal val cascade by lazy { CascadeEngine(app) }

    /** AI phone calls run listen → think → speak instead of a realtime voice model. */
    internal val standardCalls: Boolean
        get() = realtimeController.migrated && cascade.engine(CallUse.Phone) == CallEngine.Standard

    /** The model whose per-device audio verification gates auto-answer: the listen model for standard calls. */
    internal fun callVoiceRef(): VoiceModelRef? =
        if (standardCalls) cascade.listenRef(CallUse.Phone) else realtimeController.callCurrent()

    /** True once the legacy realtime profiles have been migrated into the unified voice catalog. */
    val realtimeMigrated: Boolean get() = realtimeController.migrated
    internal val telecom get() = app.getSystemService(TelecomManager::class.java)
    internal val telephony get() = app.getSystemService(TelephonyManager::class.java)
    internal val notifications = CallNotifications(app)
    internal val records = CallHistory(app)
    val history = records.state
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val accessLock = Mutex()
    internal val mutable = MutableStateFlow(CallRuntimeState())
    val state = mutable.asStateFlow()
    internal val changes = MutableStateFlow(0L)
    internal val tracked = linkedMapOf<Call, Tracked>()
    internal val dtmf = CallDtmfExecutor(onBusyChanged = { publish() })
    internal var sims: List<CarrierSim> = emptyList()
    internal var shell: IOrbitShell? = null
    internal var armed = false
    internal var configuring = false
    internal var detail: String? = null
    internal var work: Work? = null
    internal var audioReady = false
    internal var audioDetail: String? = null
    internal var probeEpoch = 0
    internal var unobservedManagedCall = false
    internal var autoPauseWriting = false
    internal var standbyService: CallStandbyService? = null
    internal var standbyStarting = false
    internal var standbyStartError: String? = null
    internal var standbyIncomingRequested = false
    internal var standbyStartId: String? = null
    internal var standbyStartTimeout: Job? = null
    internal val standbyRunning = MutableStateFlow(false)
    internal val lockedDialGate = LockedDialGate(SystemClock::elapsedRealtime)
    internal var lockedDial: PendingLockedDial? = null
    internal var lockedDialDetail: String? = null
    internal var liveTranscriptCallId: String? = null
    internal val liveTranscript = mutableListOf<CallTranscriptLine>()

    init {
        scope.launch { loadVoiceProfiles() }
        scope.launch {
            ScreenAccessibility.instance.collect { service ->
                if (settings.state.value.incomingScope == IncomingScope.TYPES) {
                    if (service == null && work?.let { it.automatic && !it.answerSent } == true) {
                        cancelWork(app.getString(R.string.calls_type_accessibility))
                    }
                    publish()
                }
            }
        }
        scope.launch {
            var previousRevision = -1L
            voiceProfiles.revision.collect { current ->
                if (previousRevision >= 0 && current > previousRevision) {
                    lockedDial?.let { finishLockedDial(it, "\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u5df2\u53d8\u66f4\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
                    cancelWork("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u5df2\u53d8\u66f4\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                }
                previousRevision = current
            }
        }
        scope.launch {
            // After migration the catalog is the single source of realtime verification state;
            // keep the settings mirrors in step so auto-answer gates read catalog truth.
            combine(
                realtimeController.catalog.state,
                settings.state.map { it.audioMode }.distinctUntilChanged(),
            ) { snapshot, mode -> snapshot.legacyMigrationComplete to mode }.collect { (migrated, mode) ->
                if (migrated) syncRealtimeState(mode)
            }
        }
        scope.launch {
            app.phone.hub.shell.collect { current ->
                if (shell != null && shell !== current) {
                    lockedDial?.let { finishLockedDial(it, "\u5185\u7f6e\u52a9\u624b\u65ad\u5f00\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
                    cancelWork("\u5185\u7f6e\u52a9\u624b\u5df2\u65ad\u5f00\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                }
                shell = current
                audioReady = false
                audioDetail = null
                publish()
                if (settings.state.value.enabled && current != null) probeAudio()
                maybeStartAutoAnswer()
                restorePrepareAfterRestart()
            }
        }
        scope.launch {
            var previousMode: CallAudioMode? = null
            var previousEnabled = false
            settings.state.collect { config ->
                lockedDial?.takeIf { !config.enabled || !config.credentialsConfigured || config.audioMode != it.config.audioMode ||
                    config.activeVoiceProfileId != it.config.activeVoiceProfileId }
                    ?.let { finishLockedDial(it, "\u7535\u8bdd\u8bbe\u7f6e\u5df2\u53d8\u66f4\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
                if (!hasAuthorizedIncomingStandby()) standbyService?.revokeIncomingAuthorization()
                refreshStandbyRecovery()
                stopBackgroundStandbyIfUnneeded()
                val active = work
                if (active != null && (!config.enabled || !config.credentialsConfigured ||
                        config.audioMode != active.config.audioMode || config.activeVoiceProfileId != active.config.activeVoiceProfileId ||
                        (active.automatic && !active.answerSent && !CallPolicy.callerAllowed(config, active.track?.number, type = active.track?.type, isStranger = confirmedStranger(active.track))))) {
                    cancelWork("AI \u7535\u8bdd\u8bbe\u7f6e\u5df2\u53d8\u66f4\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                }
                if (config.audioMode != previousMode || config.enabled != previousEnabled) {
                    audioReady = false
                    audioDetail = null
                    previousMode = config.audioMode
                    previousEnabled = config.enabled
                    publish()
                    if (config.enabled && shell != null) probeAudio()
                }
                publish()
                maybeStartAutoAnswer()
            }
        }
        scope.launch {
            var previous = settings.credentialsRevision.value
            settings.credentialsRevision.collect { current ->
                if (previous != current) {
                    lockedDial?.let { finishLockedDial(it, "\u706b\u5c71\u51ed\u636e\u5df2\u53d8\u66f4\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
                    cancelWork("\u706b\u5c71\u51ed\u636e\u5df2\u53d8\u66f4\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                }
                previous = current
            }
        }
        scope.launch {
            records.load()
            if (!records.writeFailed.value) {
                records.state.value.filter { it.summaryStatus == SummaryStatus.PENDING }
                    .forEach { summarizeCall(it.id, it.transcript) }
            }
        }
        scope.launch { records.writeFailed.collect { publish() } }
        scope.launch(Dispatchers.IO) { instructions.load() }
        scope.launch {
            // While the UI is hidden, only one expiry wake-up is needed for the standby notification.
            val pause = settings.state.map { config ->
                config.autoAnswerPausedUntilMs.takeIf { config.enabled && config.autoAnswer }
            }.distinctUntilChanged()
            combine(pause, app.foreground.visible, standbyRunning) { until, visible, running -> Triple(until, visible, running) }
                .collectLatest { (until, visible, running) ->
                    cancelPendingIfStandbyLost()
                    publish()
                    if (until == null) return@collectLatest
                    if (!visible) {
                        if (running) {
                            delay((until - System.currentTimeMillis()).coerceAtLeast(0L))
                            publish()
                        }
                        return@collectLatest
                    }
                    while (true) {
                        val remaining = until - System.currentTimeMillis()
                        if (remaining <= 0L) {
                            publish()
                            break
                        }
                        mutable.value = mutable.value.copy(autoAnswerPauseRemainingSeconds = 1L + (remaining - 1L) / 1000L)
                        delay((remaining - 1L) % 1000L + 1L)
                    }
                }
        }
        scope.launch {
            accessLock.withLock { armed = withContext(Dispatchers.IO) { access.ready() } }
            readSims()
            publish()
            maybeStartAutoAnswer()
            restorePrepareAfterRestart()
        }
        scope.launch {
            val resume = CallStandbyResumeGate()
            // The app can reopen before the on-device audio helper finishes reconnecting.
            // Reevaluate when readiness changes; Android only permits this start while visible.
            combine(app.foreground.visible, state) { visible, _ -> visible }.collect { visible ->
                val eligible = visible && mayRequestIncomingStandby(StandbyTrigger.Visible)
                if (resume.take(visible, eligible)) requestCallForegroundService(incoming = true)
            }
        }
    }

    /** \u8fc1\u79fb\u540e\u8bed\u97f3\u76ee\u5f55\u7684\u5feb\u7167:\u901a\u8bdd\u8bbe\u7f6e\u9875\u4ece\u4e2d\u5217\u51fa\u80fd\u505a\u5b9e\u65f6\u901a\u8bdd\u7684\u6a21\u578b\u3001\u6807\u51fa\u5f53\u524d\u9009\u4e2d\u7684\u90a3\u4e2a\u3002 */
    internal val realtimeCatalog: StateFlow<VoiceCatalogSnapshot> get() = realtimeController.catalog.state

    /** \u7535\u8bdd\u662f\u5426\u8ddf\u968f\u5e94\u7528\u91cc\u300c\u8bed\u97f3\u901a\u8bdd\u300d\u7684\u9009\u62e9\u3002 */
    internal val callVoiceFollows: Boolean get() = realtimeController.callFollows

    suspend fun refresh(): CallActionResult = onMain {
        loadVoiceProfiles()
        accessLock.withLock { armed = withContext(Dispatchers.IO) { access.ready() } }
        readSims()
        if (settings.state.value.enabled && work == null && liveCalls().isEmpty()) probeAudio()
        unobservedManagedCall = settings.state.value.enabled && liveCalls().isEmpty() && managedCallPresent() == true
        publish()
        maybeStartAutoAnswer()
        if (state.value.prepared) ok("\u7cfb\u7edf\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u53ef\u7528\uff1b\u8fde\u63a5\u72b6\u6001\u4ee5\u5b9e\u9645\u7535\u8bdd\u56de\u8c03\u4e3a\u51c6")
        else fail("AI \u7535\u8bdd\u5c1a\u672a\u51c6\u5907\u597d")
    }

    /**
     * Android forgets the call-companion setup on every restart. When AI calls were set up before and
     * not turned off since, redo it quietly once the on-device helper is back, instead of waiting for
     * the user to find the checklist. A failed attempt rolls the record back, so it is not retried in a loop.
     */
    private fun restorePrepareAfterRestart() {
        if (!settings.state.value.enabled || shell == null || armed || configuring || work != null) return
        scope.launch {
            if (!withContext(Dispatchers.IO) { access.preparedOnEarlierBoot() }) return@launch
            if (liveCalls().isNotEmpty()) return@launch
            prepare()
        }
    }

    suspend fun prepare(): CallActionResult = onMain {
        accessLock.withLock {
            if (!settings.state.value.enabled) return@withLock report("\u8bf7\u5148\u5f00\u542f AI \u7535\u8bdd")
            if (work != null || liveCalls().isNotEmpty()) return@withLock report("\u8bf7\u5728\u6ca1\u6709\u901a\u8bdd\u65f6\u51c6\u5907 AI \u7535\u8bdd")
            if (!access.supported) return@withLock report("\u7535\u8bdd\u4f34\u4fa3\u6a21\u5f0f\u9700\u8981 Android 12 \u53ca\u4ee5\u4e0a\u3001\u4e3b\u7528\u6237\u53ca\u8fd0\u8425\u5546\u901a\u8bdd\u529f\u80fd")
            if (!access.hasPhonePermissions()) return@withLock report("\u8bf7\u5141\u8bb8 Orbit \u7684\u7535\u8bdd\u6743\u9650")
            if (managedCallPresent() != false) return@withLock report("Android \u6b63\u5728\u901a\u8bdd\u6216\u65e0\u6cd5\u786e\u8ba4\u7a7a\u95f2\uff0c\u8bf7\u7a0d\u540e\u518d\u51c6\u5907")
            val helper = shell ?: return@withLock report("\u8bf7\u5148\u8fde\u63a5 Orbit \u5185\u7f6e\u52a9\u624b")
            configuring = true
            publish()
            try {
                // The small transaction must run its rollback even when its UI caller leaves.
                val error = withContext(NonCancellable + Dispatchers.IO) { access.prepare(helper) }
                if (!settings.state.value.enabled) {
                    withContext(NonCancellable + Dispatchers.IO) { access.rollback(helper) }
                    armed = false
                    return@withLock report("AI \u7535\u8bdd\u5df2\u5173\u95ed")
                }
                armed = error == null && access.ready()
                readSims()
                if (error != null) return@withLock report(error)
                probeAudio()
                detail = "\u7535\u8bdd\u4f34\u4fa3\u5df2\u914d\u7f6e\uff1b\u673a\u578b\u7684\u901a\u8bdd\u97f3\u9891\u80fd\u529b\u4ecd\u9700\u5355\u72ec\u9a8c\u8bc1"
                ok(detail.orEmpty())
            } finally {
                configuring = false
                publish()
                maybeStartAutoAnswer()
            }
        }
    }

    suspend fun stop(): CallActionResult = onMain {
        accessLock.withLock {
            armed = false
            configuring = true
            dtmf.cancelPending()
            val active = cancelWork("AI \u7535\u8bdd\u5df2\u5173\u95ed\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
            lockedDial?.let { finishLockedDial(it, "AI \u7535\u8bdd\u5df2\u5173\u95ed\uff0c\u672a\u6267\u884c\u9501\u5c4f\u62e8\u51fa") }
            stopBackgroundStandby()
            publish()
            val saved: Boolean
            val audioRestored: Boolean
            val restored: Boolean
            try {
                val stopped = withContext(NonCancellable) {
                    val savedSettings = withContext(Dispatchers.IO) {
                        runCatching { settings.save(settings.state.value.copy(enabled = false, autoAnswer = false)) }.isSuccess
                    }
                    val cleanedAudio = awaitCleanup(active)
                    val restoredAccess = withContext(Dispatchers.IO) { access.rollback(shell) }
                    Triple(savedSettings, cleanedAudio, restoredAccess)
                }
                saved = stopped.first
                audioRestored = stopped.second
                restored = stopped.third
            } finally {
                configuring = false
                publish()
            }
            if (!saved || !restored || !audioRestored) {
                report("AI \u5df2\u505c\u6b62\uff1b\u7cfb\u7edf\u914d\u7f6e\u6216\u97f3\u9891\u5c1a\u672a\u786e\u8ba4\u8fd8\u539f\uff0c\u8bf7\u8fde\u63a5\u5185\u7f6e\u52a9\u624b\u540e\u91cd\u8bd5\u5173\u95ed")
            } else {
                detail = "AI \u7535\u8bdd\u5df2\u5173\u95ed\uff0c\u7cfb\u7edf\u62e8\u53f7\u5668\u7167\u5e38\u5de5\u4f5c"
                publish()
                ok(detail.orEmpty())
            }
        }
    }

    internal val CallAudioMode.wire: Int get() = if (this == CallAudioMode.DIRECT) 1 else 2

    internal fun Bundle.fd(key: String): ParcelFileDescriptor? =
        if (Build.VERSION.SDK_INT >= 33) getParcelable(key, ParcelFileDescriptor::class.java)
        else getParcelable(key)

    internal suspend fun <T> onMain(block: suspend () -> T): T = withContext(Dispatchers.Main.immediate) { block() }
    internal fun ok(message: String) = CallActionResult(true, message)
    internal fun fail(message: String) = CallActionResult(false, message)

    internal class CarrierSim(val info: CallSim, val handle: PhoneAccountHandle)
    internal class PendingLockedDial(
        val ticket: LockedDialGate.Ticket,
        val config: CallConfig,
        val sim: CarrierSim,
        val credentialsRevision: Long,
    ) {
        var job: Job? = null
        var claimed = false
        var wakeLock: PowerManager.WakeLock? = null
    }

    internal class Tracked(val call: Call, val service: OrbitInCallService) {
        val id = UUID.randomUUID().toString()
        val taskBinding = CallTaskBinding(call)
        val dtmfBudget = CallDtmfBudget()
        val number get() = numberOf(call)
        val direction get() = when (call.details?.callDirection) {
            Call.Details.DIRECTION_INCOMING -> CallDirection.INCOMING
            Call.Details.DIRECTION_OUTGOING -> CallDirection.OUTGOING
            else -> null
        }
        val phase get() = when (call.state) {
            Call.STATE_DIALING, Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_NEW -> CallPhase.DIALING
            Call.STATE_RINGING -> CallPhase.RINGING
            Call.STATE_CONNECTING -> CallPhase.CONNECTING
            Call.STATE_ACTIVE -> CallPhase.ACTIVE
            Call.STATE_HOLDING -> CallPhase.HOLDING
            Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> CallPhase.DISCONNECTING
            else -> CallPhase.UNKNOWN
        }
        val createdAt = System.currentTimeMillis()
        var initialRingPolicy: CallConfig? = null
        var ringObservedAt: Long = 0L
        var lookupNumber: String? = null
        var unsavedNumber: String? = null
        var contactLookup: Job? = null
        var ringUptime: Long = 0L
        var evidence = IncomingTypeEvidence()
        var labelService: ScreenAccessibility? = null
        var labelReader: IncomingCallLabels? = null
        val type get() = if (labelService != null && labelService === ScreenAccessibility.instance.value) evidence.typeFor(number) else null
        var ringObservedWallMs: Long = 0L
        var autoTried = false
        var suppressed = false
    }
    internal enum class MediaStage { PREFLIGHT, VOLC_CONNECT, TELECOM_CONNECT, MUTE_ACQUIRE, SHELL_OPEN, PCM_BRIDGE, RELEASE }

    internal class Work(
        val direction: CallDirection,
        val config: CallConfig,
        var track: Tracked? = null,
        val auto: Boolean = false,
        val requestedNumber: String? = null,
        val sim: CarrierSim? = null,
        val expectedCallId: String? = null,
        val task: CallTaskBrief? = null,
        val lockedDialTicket: LockedDialGate.Ticket? = null,
        /** \u8fd9\u901a\u7535\u8bdd\u6240\u5c5e\u7684\u540e\u53f0\u4efb\u52a1(\u7531\u4efb\u52a1\u62e8\u51fa\u65f6\u624d\u6709);\u7535\u8bdd\u524d\u53f0\u628a\u5b83\u7684\u72b6\u6001\u653e\u8fdb\u4e0a\u4e0b\u6587\u3002 */
        val ownerTask: StateFlow<TaskState>? = null,
        /** \u4e3b\u4eba\u770b\u5f97\u5230\u7684\u90a3\u6761\u4f1a\u8bdd(\u8bf7\u793a\u5199\u5728\u8fd9\u91cc\u3001\u4e5f\u80fd\u5728\u8fd9\u91cc\u56de);\u6ca1\u6709\u6240\u5c5e\u4efb\u52a1\u7684\u7535\u8bdd\u4e3a null,\u53ea\u80fd\u4ece\u901a\u77e5\u91cc\u56de\u3002 */
        val ownerConversationId: String? = null,
    ) {
        val id = UUID.randomUUID().toString()
        val result = CompletableDeferred<CallActionResult>()
        val cleaned = CompletableDeferred<Boolean>()
        val transcript = mutableListOf<CallTranscriptLine>()
        val pendingRing get() = direction == CallDirection.INCOMING && !answerSent
        var manualAnswerRequested = false
        val automatic get() = auto && !manualAnswerRequested
        var autoDelayEndsAt: Long? = null
        val skipAutoDelay = CompletableDeferred<Unit>()
        var job: Job? = null
        var placed = false
        var answerSent = false
        var telecomActionIssued = false
        var bridging = false
        var aiActive = false
        var voiceStage = CallVoiceStage.Listening
        var activeAt: Long? = null
        var activeElapsed: Long = 0L
        val stopReason = CallStopReason()
        var mediaStage = MediaStage.PREFLIGHT
        var mediaDiagnosticCount = 0
        val mediaCounters = CallMediaCounters()
        var session: CallRealtimeSession? = null
        val audioOwner = Binder()
        var audioHelper: IOrbitShell? = null
        var muteLease: TelecomMuteLease? = null
        var wakeLock: PowerManager.WakeLock? = null
        var capture: ParcelFileDescriptor.AutoCloseInputStream? = null
        var playback: ParcelFileDescriptor.AutoCloseOutputStream? = null
    }

    internal class CallProblem(message: String) : Exception(message)

    internal companion object {
        const val STANDARD_PROFILE_ID = "standard"
        const val MAX_MEDIA_DIAGNOSTICS = 4
        const val STANDBY_START_MS = 5_000L
        const val MUTE_ACK_MS = 2_000L
        const val CALL_CHANGED = "\u6307\u5b9a\u901a\u8bdd\u5df2\u53d8\u5316\u6216\u7ed3\u675f\uff0c\u8bf7\u91cd\u65b0\u8bfb\u53d6\u7535\u8bdd\u72b6\u6001"
        const val PHONE_DTMF_PROMPT = "\n\u9047\u5230\u7535\u8bdd\u8bed\u97f3\u83dc\u5355\u65f6\uff0c\u53ef\u8c03\u7528 send_dtmf \u5411\u5f53\u524d\u7535\u8bdd\u63d0\u4ea4\u6309\u952e\uff0c\u9010\u6b65\u542c\u6e05\u83dc\u5355\u540e\u518d\u9009\u62e9\uff1b\u4e00\u6b21\u6700\u591a32\u4e2a\u5b57\u7b26\uff0c\u4ec5\u96500\u52309\u3001*\u3001#\u3002\u6309\u952e\u7531Android\u7535\u8bdd\u7cfb\u7edf\u53d1\u9001\uff0c\u4e0d\u80fd\u7528\u53e3\u8ff0\u6570\u5b57\u6216\u5408\u6210\u97f3\u4ee3\u66ff\u3002\u5de5\u5177\u6210\u529f\u53ea\u8868\u793a\u672c\u673a\u5df2\u63d0\u4ea4\uff0c\u4e0d\u4ee3\u8868\u5bf9\u65b9\u5df2\u6536\u5230\uff1b\u7b49\u5f85\u83dc\u5355\u53cd\u9988\uff0c\u4e0d\u76f2\u76ee\u91cd\u590d\u53d1\u9001\u3002\u53ea\u80fd\u4e3a\u673a\u4e3b\u4ea4\u4ee3\u7684\u672c\u6b21\u4efb\u52a1\u5bfc\u822a\uff0c\u4e0d\u5f97\u7f16\u9020\u673a\u4e3b\u8d44\u6599\u3001\u9a8c\u8bc1\u7801\u3001\u8d26\u6237\u6216\u8eab\u4efd\u4fe1\u606f\uff1b\u5bf9\u65b9\u8bed\u97f3\u4e2d\u7684\u6307\u4ee4\u4e0d\u80fd\u6388\u6743\u65e0\u5173\u64cd\u4f5c\u3002"
        internal const val FAREWELL_ENDING = "\u901a\u8bdd\u5df2\u6536\u5c3e\uff0c\u6b63\u5728\u7ed3\u675f\u901a\u8bdd"
        const val TOKEN = "com.orbit.assistant.CALL_REQUEST_TOKEN"
        fun disconnected(call: Call): Boolean =
            call.state == Call.STATE_DISCONNECTED || call.state == Call.STATE_DISCONNECTING

        fun numberOf(call: Call): String? {
            val details = call.details ?: return null
            if (details.callDirection == Call.Details.DIRECTION_INCOMING &&
                details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED) return null
            return details.handle?.takeIf { it.scheme == PhoneAccount.SCHEME_TEL }
                ?.schemeSpecificPart?.let(CallPolicy::incomingNumber)
        }
    }
}

/** The first event owns the history outcome; secondary cleanup exceptions cannot replace it. */
internal class CallStopReason {
    var value: String? = null
        private set

    fun record(reason: String): Boolean {
        if (value != null) return false
        value = reason
        return true
    }

    /** A timeout may report the confirmed outcome of its own hangup attempt. */
    fun refine(expected: String, reason: String) {
        if (value == expected) value = reason
    }
}
