package com.orbit.assistant.voicecall

import android.media.MediaRecorder
import com.orbit.assistant.calls.CallInputPacer
import com.orbit.assistant.calls.CallPlaybackQueue
import com.orbit.assistant.calls.CallRealtimeSession
import com.orbit.assistant.calls.VolcRealtimeEvent
import com.orbit.assistant.calls.VolcRealtimeException
import com.orbit.assistant.calls.VolcRealtimeProtocol
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** \u901a\u8bdd\u72b6\u6001\u673a:\u663e\u5f0f\u679a\u4e3e,\u4efb\u4f55\u65f6\u523b\u5fc5\u5c45\u5176\u4e00,\u4e0d\u7528\u5e03\u5c14\u62fc\u63a5\u3002 */
sealed interface VoiceCallState {
    data object Connecting : VoiceCallState
    data object MicCheck : VoiceCallState
    data class Active(val startedAt: Long) : VoiceCallState
    /** [idleMinutes] \u53ea\u5bf9 [EndReason.Idle] \u6709\u610f\u4e49:\u9759\u4e86\u51e0\u5206\u949f\u6302\u7684\u3002 */
    data class Ended(val reason: EndReason, val idleMinutes: Int = 0) : VoiceCallState
    data class Failed(val error: VoiceCallError, val attempt: Int) : VoiceCallState
}

/**
 * \u63a5\u901a\u540e\u8fd9\u4e00\u523b\u8f6e\u5230\u8c01:\u542c(\u7b49\u4f60\u5f00\u53e3/\u4f60\u5728\u8bf4)\u3001\u60f3(\u4f60\u8bf4\u5b8c\u4e86,\u7b49\u56de\u7b54)\u3001\u8bf4(Orbit \u7684\u58f0\u97f3\u6b63\u5728\u64ad)\u3002
 * \u53ea\u5728 [VoiceCallState.Active] \u91cc\u6709\u610f\u4e49;\u901a\u8bdd\u9875\u636e\u6b64\u7ed9\u51fa\u300c\u5728\u542c\u4f60\u8bf4 / \u5728\u60f3 / Orbit \u5728\u8bf4\u300d\u3002
 */
enum class VoiceCallTurn { Listening, Thinking, Speaking }

/** [Idle]:\u901a\u8bdd\u91cc\u597d\u4e00\u9635\u6ca1\u6709\u65b0\u5185\u5bb9(\u8c01\u90fd\u6ca1\u8bf4\u8bdd\u3001\u6ca1\u6253\u5b57\u3001\u4efb\u52a1\u4e5f\u6ca1\u8fdb\u5c55),\u5230\u4e86\u8bbe\u7f6e\u7684\u65f6\u957f\u81ea\u52a8\u6302\u65ad\u3002 */
enum class EndReason { Hangup, Notification, IncomingCall, Idle, Background;

    /** \u8bb0\u8fdb\u901a\u8bdd\u8bb0\u5f55([com.orbit.assistant.chat.ConversationCall.endReason])\u7684\u7ebf\u4e0a\u503c\u3002 */
    val wire: String get() = when (this) {
        Idle -> com.orbit.assistant.chat.ConversationCall.END_IDLE
        Hangup -> com.orbit.assistant.chat.ConversationCall.END_HANGUP
        else -> name.lowercase()
    }
}

enum class VoiceCallError { Auth, ConnectTimeout, Disconnected, RateLimited, Provider, MicSilent, AudioFocus, Playback, Busy }

/**
 * \u5e94\u7528\u5185\u5b9e\u65f6\u8bed\u97f3\u901a\u8bdd\u7f16\u6392\u3002\u4e00\u6b21\u63a5\u901a\u7684\u5168\u94fe:\u7b49\u524d\u53f0 RESUMED → \u7535\u8bdd\u5fd9\u68c0\u6d4b → \u97f3\u9891\u7126\u70b9 → \u8fde\u63a5\u5b9e\u65f6\u4f1a\u8bdd →
 * \u5f00\u9ea6\u6821\u9a8c(VOICE_COMMUNICATION \u521d\u59cb\u5316\u5931\u8d25\u5728\u7f16\u6392\u5c42\u56de\u9000 MIC)→ \u8d77\u64ad → \u672c\u5730\u4e24\u97f3\u63d0\u793a\u97f3 →
 * \u4e91\u7aef\u95ee\u5019\u8bed(\u6bcf\u4f1a\u8bdd\u53ea\u64ad\u4e00\u6b21)→ Active\u3002
 *
 * Active \u540e\u4e09\u8def\u5e76\u884c:\u4e8b\u4ef6\u6d88\u8d39(\u4e0b\u884c\u97f3\u9891\u8fdb 20 \u79d2\u4e0a\u9650\u7684 [CallPlaybackQueue];barge-in \u4ee3\u6b21\u4f5c\u5e9f + \u786c\u4ef6 flush;
 * \u524d\u53f0\u5de5\u5177\u8c03\u7528\u51e1\u5e26\u7528\u6237\u539f\u8bdd\u7684,\u5148\u767b\u8bb0\u5f53\u8f6e\u8f6c\u5199\u518d\u8fc7\u5b89\u5168\u95f8)\u3001\u91c7\u96c6\u4e0a\u884c(20ms \u5e27\u7edd\u5bf9 deadline pacing)\u3001\u9759\u9ed8\u6302\u65ad(\u6ca1\u6709\u603b\u65f6\u957f\u4e0a\u9650,\u89c1 [idleMs])\u3002
 * \u7528\u6237\u63d2\u8bdd\u53ea\u6253\u65ad\u52a9\u624b\u6b63\u5728\u8bf4\u7684\u8bdd,\u4e0d\u78b0\u540e\u53f0\u4efb\u52a1\u3002
 * \u6536\u5c3e\u5e42\u7b49:\u6302\u65ad/\u7ed3\u675f/\u5931\u8d25\u7edf\u4e00\u8d70 finally \u91ca\u653e\u7126\u70b9\u3001\u91c7\u96c6\u3001\u64ad\u653e\u4e0e\u5b9e\u65f6\u4f1a\u8bdd;\u5916\u90e8\u53d6\u6d88\u4e0d\u7b97\u5931\u8d25\u3002
 *
 * \u5b89\u5168\u95f8([requestGate])\u6bcf\u4f1a\u8bdd\u65b0\u5efa\u3001\u8de8\u91cd\u8bd5\u4e0d\u91cd\u7f6e:callId \u4e00\u6b21\u6027\u8981\u625b\u4f4f\u91cd\u8fde\u91cd\u653e\u3002
 */
class VoiceCallSession(
    private val scope: CoroutineScope,
    private val audio: VoiceCallAudio,
    private val foregroundResumed: StateFlow<Boolean>,
    private val connect: suspend (attempt: Int) -> CallRealtimeSession,
    private val greeting: String,
    private val echoWindow: RingBuffer<String> = RingBuffer(ECHO_WINDOW_CAPACITY_CHARS),
    private val requestGate: VoiceCallRequest = VoiceCallRequest(echoWindow),
    /** \u6a21\u578b\u8c03\u7684\u524d\u53f0\u5de5\u5177(\u5e26\u539f\u8bdd\u7684\u5df2\u8fc7\u5b89\u5168\u95f8,\u539f\u8bdd\u6362\u6210\u653e\u884c\u7684\u5f53\u8f6e\u8f6c\u5199);\u88c5\u914d\u65b9\u6267\u884c\u540e\u7528\u540c\u4e00 callId \u56de\u7ed3\u679c\u3002 */
    private val onDeskCall: (callId: String, name: String, args: JsonObject) -> Unit = { _, _, _ -> },
    /** \u6253\u7684\u5b57\u4f1a\u8bdd\u63a5\u4e0d\u4e86(\u5b9e\u65f6\u4f1a\u8bdd\u4e0d\u6536\u6587\u5b57)\u65f6\u4ea4\u7ed9\u88c5\u914d\u65b9\u76f4\u63a5\u6d3e\u5355,\u7ed3\u679c\u5728\u672c\u5730\u663e\u793a\u3002 */
    private val onTypedText: (text: String) -> Unit = {},
    private val onUserTranscript: (text: String, isFinal: Boolean) -> Unit = { _, _ -> },
    private val onAssistantTranscript: (text: String, isFinal: Boolean) -> Unit = { _, _ -> },
    /** \u52a9\u624b\u8fd9\u4e00\u8f6e\u5230\u76ee\u524d\u4e3a\u6b62\u7684\u6587\u5b57(\u9010\u6bb5\u7d2f\u79ef),\u4f9b\u901a\u8bdd\u9875\u5b9e\u65f6\u663e\u793a;\u843d\u5b9a\u4ecd\u8d70 [onAssistantTranscript]\u3002 */
    private val onAssistantDraft: (text: String) -> Unit = {},
    /**
     * \u901a\u8bdd\u91cc\u591a\u4e45\u6ca1\u6709\u65b0\u5185\u5bb9\u5c31\u6302\u65ad;null \u4e0d\u81ea\u52a8\u6302\u3002\u65b0\u5185\u5bb9:\u4f60\u5f00\u53e3(\u8bf4\u5230\u4e00\u534a\u4e5f\u7b97)\u3001\u6253\u5b57\u3001Orbit \u8bf4\u8bdd\u3001\u4efb\u52a1\u6709\u8fdb\u5c55([onActivity])\u3002
     * \u5230\u70b9\u524d [IDLE_WARNING_MS] \u5148\u95ee\u4e00\u53e5\u8fd8\u5728\u4e0d\u5728:\u80fd\u8ba9\u6a21\u578b\u63a5\u7740\u56de\u8bdd\u7684\u4f1a\u8bdd\u4ea4 [idleCue] \u7531\u5b83\u8f6c\u8ff0,\u4e0d\u80fd\u7684\u7167\u5ff5 [idleLine];
     * \u8fd9\u53e5\u63d0\u9192\u672c\u8eab\u4e0d\u7b97\u65b0\u5185\u5bb9\u3002
     */
    private val idleMs: Long? = DEFAULT_IDLE_MS,
    private val idleCue: String = "",
    private val idleLine: String = "",
    private val resumedTimeoutMs: Long = RESUMED_TIMEOUT_MS,
    private val micCheckTimeoutMs: Long = MIC_CHECK_TIMEOUT_MS,
    private val clockNanos: () -> Long = System::nanoTime,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<VoiceCallState>(VoiceCallState.Connecting)
    val state: StateFlow<VoiceCallState> = _state
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel
    private val _speakerLevel = MutableStateFlow(0f)
    val speakerLevel: StateFlow<Float> = _speakerLevel
    private val _turn = MutableStateFlow(VoiceCallTurn.Listening)
    val turn: StateFlow<VoiceCallTurn> = _turn
    private val _muted = MutableStateFlow(false)

    /** \u9759\u97f3:\u9ea6\u514b\u98ce\u7167\u5e38\u91c7\u96c6,\u4e0a\u884c\u6539\u9001\u9759\u97f3\u5e27(\u4fdd\u6301\u8282\u594f,\u670d\u52a1\u7aef\u53ea\u5f53\u4f60\u6ca1\u8bf4\u8bdd),\u7535\u5e73\u5f52\u96f6\u3002\u8de8\u91cd\u8bd5\u4fdd\u7559\u3002 */
    val muted: StateFlow<Boolean> = _muted

    /** \u6700\u8fd1\u4e00\u6b21\u771f\u6b63\u5199\u8fdb\u64ad\u653e\u8f68\u7684\u4e91\u7aef\u97f3\u9891\u65f6\u523b(clockNanos);\u64ad\u653e\u505c\u4e0b\u4e00\u9635\u540e\u8f6e\u56de\u5230\u542c\u3002 */
    @Volatile private var lastSpokeNanos = 0L

    /** \u6700\u8fd1\u4e00\u6b21\u6709\u65b0\u5185\u5bb9\u7684\u65f6\u523b(clockNanos);\u9759\u9ed8\u8ba1\u65f6\u4ece\u8fd9\u91cc\u7b97\u3002 */
    @Volatile private var lastActivityNanos = 0L

    /** \u5df2\u7ecf\u95ee\u8fc7\u300c\u8fd8\u5728\u5417\u300d\u3001\u8fd8\u6ca1\u7b49\u5230\u4f60\u6216\u4efb\u52a1\u7684\u65b0\u52a8\u9759:\u8fd9\u671f\u95f4 Orbit \u81ea\u5df1\u8bf4\u7684\u8bdd\u4e0d\u91cd\u65b0\u8ba1\u65f6(\u90a3\u5c31\u662f\u5728\u5ff5\u63d0\u9192)\u3002 */
    @Volatile private var idleWarned = false

    private val lock = Any()
    private var runJob: Job? = null
    private var terminal = false
    private var retryScheduled = false
    private var greeted = false

    init {
        startAttempt(1)
    }

    fun hangup() = end(EndReason.Hangup)

    /** \u901a\u8bdd\u5916\u6765\u7684\u65b0\u5185\u5bb9(\u6d3e\u51fa\u53bb\u7684\u4efb\u52a1\u6709\u4e86\u8fdb\u5c55):\u9759\u9ed8\u8ba1\u65f6\u91cd\u6765\u3002 */
    fun onActivity() = markActivity(fromOrbit = false)

    private fun markActivity(fromOrbit: Boolean) {
        if (fromOrbit && idleWarned) return
        if (!fromOrbit) idleWarned = false
        lastActivityNanos = clockNanos()
    }

    fun setMuted(muted: Boolean) {
        _muted.value = muted
        if (muted) _micLevel.value = 0f
    }

    /**
     * \u56de\u590d\u5df2\u5728\u672c\u5730\u663e\u793a(\u6253\u5b57\u8bf7\u6c42\u7684\u7ed3\u679c\u53ea\u8fdb\u8f6c\u5199/\u9762\u677f,\u4e91\u7aef\u4e0d\u4f1a\u64ad\u62a5):\u4e0d\u4f1a\u518d\u6709\u64ad\u653e\u628a\u300c\u5728\u60f3\u300d\u5e26\u56de\u300c\u5728\u542c\u300d,
     * \u7531\u88c5\u914d\u65b9\u663e\u793a\u540e\u544a\u8bc9\u4f1a\u8bdd\u3002\u6b63\u5728\u64ad\u62a5\u65f6\u4e0d\u52a8,\u64ad\u5b8c\u81ea\u7136\u56de\u5230\u542c\u3002
     */
    fun onLocalReply() {
        _turn.compareAndSet(VoiceCallTurn.Thinking, VoiceCallTurn.Listening)
    }

    /** \u6b64\u523b\u63a5\u901a\u7684\u4f1a\u8bdd;\u6ca1\u63a5\u901a\u65f6\u4e3a null\u3002 */
    @Volatile private var live: CallRealtimeSession? = null

    /**
     * \u901a\u8bdd\u9762\u677f\u7684\u6587\u5b57\u8f93\u5165:\u6253\u5b57\u4e0e\u8bf4\u8bdd\u540c\u8def——\u767b\u8bb0\u8fdb\u8f6c\u5199(\u95ee),\u4e5f\u767b\u8bb0\u6210\u5f53\u8f6e\u8f6c\u5199(\u4e4b\u540e\u6a21\u578b\u636e\u6b64\u8c03\u5de5\u5177\u7167\u6837\u8fc7\u95f8)\u3002
     * \u4f1a\u8bdd\u80fd\u63a5\u6587\u5b57(\u6807\u51c6\u6a21\u5f0f)\u5c31\u5f53\u4e00\u53e5\u8bdd\u4ea4\u7ed9\u5b83\u56de;\u63a5\u4e0d\u4e86(\u5b9e\u65f6\u6a21\u5f0f)\u5c31\u628a\u8fd9\u6bb5\u5b57\u8bb0\u6210\u7528\u6237\u4eb2\u8ff0\u7684\u539f\u8bdd,
     * \u4ea4\u7ed9 [onTypedText] \u76f4\u63a5\u6d3e\u5355\u3002\u4ec5 Active \u6001\u53d7\u7406,\u7a7a\u767d\u5ffd\u7565\u3002
     */
    fun sendUserText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (_state.value !is VoiceCallState.Active) return
        markActivity(fromOrbit = false)
        onUserTranscript(clean, true)
        _turn.value = VoiceCallTurn.Thinking
        requestGate.onUserTranscript(clean)
        if (live?.sendUserText(clean) == true) return
        requestGate.acceptTyped(clean)
        onTypedText(clean)
    }

    /**
     * \u7ec8\u6001\u8f6c\u6362:\u5df2\u7ec8\u6001\u65f6\u518d\u8c03\u662f no-op(\u6536\u5c3e\u5e42\u7b49)\u3002\u552f\u4e00\u4f8b\u5916\u662f Failed → Ended:
     * \u5931\u8d25\u540e\u7528\u6237\u4e0d\u91cd\u8bd5\u3001\u76f4\u63a5\u79bb\u5f00\u65f6\u901a\u8bdd\u9875\u8d1f\u8d23\u6536\u573a,\u524d\u53f0\u670d\u52a1\u636e\u6b64\u6536\u5de5;\u843d\u4e86 Ended \u540e retry \u4e0d\u518d\u6709\u6548\u3002
     */
    fun end(reason: EndReason) {
        val job = synchronized(lock) {
            if (terminal) {
                if (_state.value is VoiceCallState.Failed) _state.value = endedFor(reason)
                return
            }
            terminal = true
            _state.value = endedFor(reason)
            runJob
        }
        job?.cancel()
    }

    /**
     * \u7b49\u5f53\u524d\u8fd9\u6b21\u5c1d\u8bd5\u7684\u6536\u5c3e\u8dd1\u5b8c(\u6302\u65ad\u540e\u4ecd\u6709\u4e00\u8def finally:\u5173\u5b9e\u65f6\u4f1a\u8bdd\u3001\u505c\u91c7\u96c6\u4e0e\u64ad\u653e)\u3002
     * \u9875\u9762\u9500\u6bc1\u65f6\u5148\u7b49\u5b83,\u6700\u540e\u4e00\u6bb5\u8f6c\u5199\u624d\u4e0d\u4f1a\u4e22;\u4e0d\u80fd\u5728\u672c\u4f1a\u8bdd\u81ea\u5df1\u7684\u534f\u7a0b\u57df\u91cc\u8c03(\u4f1a\u81ea\u7b49)\u3002
     */
    suspend fun awaitFinished() {
        val job = synchronized(lock) { runJob }
        job?.join()
    }

    /** \u5c31\u5730\u91cd\u8bd5:\u4ec5 Failed \u6001\u6709\u6548,attempt++ \u540e\u91cd\u8dd1\u6574\u4e2a\u8fde\u63a5\u6d41\u7a0b;\u5b89\u5168\u95f8\u4e0e\u56de\u58f0\u7a97\u4e0d\u91cd\u7f6e\u3002 */
    fun retry() {
        val oldJob: Job?
        val attempt: Int
        synchronized(lock) {
            val failed = _state.value as? VoiceCallState.Failed ?: return
            if (!terminal || retryScheduled) return
            retryScheduled = true
            oldJob = runJob
            attempt = failed.attempt
        }
        val job = scope.launch {
            oldJob?.join() // \u7b49\u4e0a\u4e00\u6b21\u5c1d\u8bd5\u7684\u6536\u5c3e\u8dd1\u5b8c\u518d\u91cd\u65b0\u5360\u97f3\u9891\u8bbe\u5907
            runAttempt(attempt + 1)
        }
        synchronized(lock) { runJob = job }
    }

    private fun startAttempt(attempt: Int) {
        val job = scope.launch { runAttempt(attempt) }
        synchronized(lock) { runJob = job }
    }

    private fun fail(error: VoiceCallError, attempt: Int) {
        val job = synchronized(lock) {
            if (terminal) return
            terminal = true
            _state.value = VoiceCallState.Failed(error, attempt)
            runJob
        }
        job?.cancel()
    }

    private suspend fun runAttempt(attempt: Int) {
        var realtime: CallRealtimeSession? = null
        try {
            synchronized(lock) {
                retryScheduled = false
                // \u542f\u52a8\u7ade\u901f:\u4e0a\u4e00\u7ec8\u6001\u5df2\u88ab end/hangup \u843d\u4e0b\u65f6,\u672c\u6b21\u5c1d\u8bd5\u76f4\u63a5\u653e\u5f03
                if (terminal && _state.value !is VoiceCallState.Failed) return
                terminal = false
            }
            _state.value = VoiceCallState.Connecting
            _turn.value = VoiceCallTurn.Listening
            if (!awaitResumed()) {
                end(EndReason.Background)
                return
            }
            if (audio.isTelephonyBusy()) throw VoiceCallFailure(VoiceCallError.Busy)
            if (!audio.requestCallAudio()) throw VoiceCallFailure(VoiceCallError.AudioFocus)
            audio.onFocusLost = { fail(VoiceCallError.AudioFocus, attempt) }
            realtime = connect(attempt)
            _state.value = VoiceCallState.MicCheck
            startCaptureWithFallback()
            checkMic()
            if (!audio.startPlayback()) throw VoiceCallFailure(VoiceCallError.Playback)
            if (!realtime.setMuted(false)) throw VoiceCallFailure(VoiceCallError.Provider)
            playTone()
            greetOnce(realtime)
            _state.value = VoiceCallState.Active(nowMillis())
            live = realtime
            runActive(realtime)
        } catch (cancelled: CancellationException) {
            throw cancelled // \u5916\u90e8\u53d6\u6d88\u4e0d\u662f\u5931\u8d25,\u7ec8\u6001\u7531\u53d6\u6d88\u65b9\u51b3\u5b9a
        } catch (failure: VoiceCallFailure) {
            fail(failure.error, attempt)
        } catch (error: VolcRealtimeException) {
            fail(error.kind.toVoiceCallError(), attempt)
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            fail(VoiceCallError.Provider, attempt)
        } finally {
            audio.onFocusLost = null
            live = null
            runCatching { realtime?.close() }
            audio.stopCapture()
            audio.stopPlayback()
            audio.abandonCallAudio()
            _micLevel.value = 0f
            _speakerLevel.value = 0f
        }
    }

    private suspend fun awaitResumed(): Boolean {
        if (foregroundResumed.value) return true
        return withTimeoutOrNull(resumedTimeoutMs) {
            foregroundResumed.first { it }
            true
        } ?: false
    }

    /** VOICE_COMMUNICATION \u89e6\u53d1\u5e73\u53f0 AEC/NS;\u521d\u59cb\u5316\u5931\u8d25\u7684\u56de\u9000\u94fe\u653e\u5728\u7f16\u6392\u5c42,\u4e0d\u653e\u91c7\u96c6\u5b9e\u73b0\u91cc\u3002 */
    private fun startCaptureWithFallback() {
        if (audio.startCapture(MediaRecorder.AudioSource.VOICE_COMMUNICATION)) return
        if (audio.startCapture(MediaRecorder.AudioSource.MIC)) return
        throw VoiceCallFailure(VoiceCallError.MicSilent)
    }

    /**
     * \u5f00\u9ea6\u6821\u9a8c:\u9650\u65f6\u5185\u8981\u6536\u5230\u4e00\u5757\u6709\u58f0\u97f3\u7684\u97f3\u9891,\u4e14\u672a\u88ab\u7cfb\u7edf\u9759\u97f3\u3002
     * \u521a\u5207\u8fdb\u901a\u8bdd\u6a21\u5f0f\u65f6\u4e0d\u5c11\u97f3\u9891\u786c\u4ef6\u4f1a\u5148\u7ed9\u51e0\u5757\u5168\u96f6(\u9884\u70ed),\u6240\u4ee5\u5168\u96f6\u5757\u8df3\u8fc7\u3001\u53ea\u5728\u6574\u4e2a\u7a97\u53e3\u90fd\u6ca1\u58f0\u97f3\u65f6\u624d\u5224\u5931\u8d25\u3002
     */
    private suspend fun checkMic() {
        val heard = withTimeoutOrNull(micCheckTimeoutMs) {
            var chunk: ShortArray
            do {
                chunk = audio.captureChunks.receiveCatching().getOrNull()
                    ?: throw VoiceCallFailure(VoiceCallError.MicSilent)
                if (audio.micSilenced.value) throw VoiceCallFailure(VoiceCallError.MicSilent)
            } while (chunk.all { it == 0.toShort() })
            chunk
        } ?: throw VoiceCallFailure(VoiceCallError.MicSilent)
        _micLevel.value = levelOf(heard)
    }

    /** \u63d0\u793a\u97f3\u76f4\u63a5\u5199\u64ad\u653e\u8f68,\u4e0d\u8fdb\u64ad\u653e\u961f\u5217\u3001\u4e0d\u8ba1\u7535\u5e73\u3002 */
    private suspend fun playTone() {
        val tone = VoiceCallTone.connectTonePcm()
        try {
            audio.writePlayback(tone, tone.size)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            throw VoiceCallFailure(VoiceCallError.Playback)
        }
    }

    private fun greetOnce(realtime: CallRealtimeSession) {
        if (greeted || greeting.isBlank()) return
        if (!realtime.sendGreeting(greeting)) throw VoiceCallFailure(VoiceCallError.Provider)
        echoWindow.append(greeting) // \u95ee\u5019\u8bed\u4e5f\u662f\u52a9\u624b\u5df2\u8bf4\u5185\u5bb9,\u8fdb\u56de\u58f0\u7a97
        greeted = true
    }

    private suspend fun runActive(realtime: CallRealtimeSession) {
        val queue = CallPlaybackQueue()
        try {
            coroutineScope {
                launch { writeLoop(queue) }
                launch { pumpMic(realtime) }
                launch { watchSpeaking() }
                idleMs?.let { limit -> launch { watchIdle(realtime, limit) } }
                // \u7cfb\u7edf\u901a\u8bdd(\u6765\u7535/\u53bb\u7535)\u4f1a\u9876\u6389\u6211\u4eec\u7684\u901a\u8bdd:\u901a\u8bdd\u4e2d\u8f6e\u8be2\u97f3\u9891\u6a21\u5f0f,\u8fdb\u6765\u5c31\u4ee5\u300c\u6765\u7535\u300d\u6536\u573a
                launch {
                    while (true) {
                        delay(PHONE_CALL_POLL_MS)
                        if (audio.isTelephonyBusy()) {
                            end(EndReason.IncomingCall)
                            return@launch
                        }
                    }
                }
                readEvents(realtime, queue)
            }
        } finally {
            queue.close()
        }
    }

    /** \u9759\u9ed8\u6302\u65ad:\u5230 [IDLE_WARNING_MS] \u524d\u95ee\u4e00\u53e5,\u4e00\u76f4\u6ca1\u52a8\u9759\u5230\u70b9\u5c31\u6302;\u77ed\u4e8e\u4e00\u5206\u949f\u7684\u63d0\u9192\u65f6\u957f\u6309\u4e00\u534a\u7b97\u3002 */
    private suspend fun watchIdle(realtime: CallRealtimeSession, limit: Long) {
        val warnAfter = (limit - IDLE_WARNING_MS).coerceAtLeast(limit / 2)
        idleWarned = false
        lastActivityNanos = clockNanos()
        while (true) {
            delay(IDLE_POLL_MS)
            val quietMs = (clockNanos() - lastActivityNanos) / 1_000_000L
            if (quietMs >= limit) {
                end(EndReason.Idle)
                return
            }
            if (quietMs >= warnAfter && !idleWarned) {
                idleWarned = true
                if (idleCue.isNotBlank() && realtime.sendCue(idleCue)) continue
                if (idleLine.isNotBlank() && realtime.sendNotice(idleLine)) echoWindow.append(idleLine)
            }
        }
    }

    private suspend fun readEvents(realtime: CallRealtimeSession, queue: CallPlaybackQueue) {
        val assistantText = StringBuilder()
        fun flushAssistantText(final: Boolean) {
            if (assistantText.isEmpty()) return
            val text = assistantText.toString()
            assistantText.clear()
            echoWindow.append(text)
            onAssistantTranscript(text, final)
        }
        fun listen() {
            _turn.value = VoiceCallTurn.Listening
        }
        realtime.events.collect { event ->
            when (event) {
                is VolcRealtimeEvent.Audio -> {
                    markActivity(fromOrbit = true)
                    if (queue.offer(event.pcm) == null) throw VoiceCallFailure(VoiceCallError.Playback)
                }
                VolcRealtimeEvent.UserSpeaking, VolcRealtimeEvent.AssistantInterrupted -> {
                    if (event == VolcRealtimeEvent.UserSpeaking) markActivity(fromOrbit = false)
                    // \u7528\u6237\u53c8\u5f00\u53e3:\u4e0a\u4e00\u53e5\u8bdd\u6388\u6743\u7684\u8c03\u7528\u5230\u6b64\u4e3a\u6b62
                    if (event == VolcRealtimeEvent.UserSpeaking) requestGate.onUserTurnStart()
                    queue.invalidate()
                    audio.interruptPlayback()
                    _speakerLevel.value = 0f
                    flushAssistantText(final = false)
                    listen()
                }
                is VolcRealtimeEvent.UserTranscript -> {
                    markActivity(fromOrbit = false)
                    onUserTranscript(event.text, event.isFinal)
                    if (event.isFinal && event.isCurrentTurn) _turn.value = VoiceCallTurn.Thinking
                    // \u5148\u767b\u8bb0\u5f53\u8f6e final+complete \u8f6c\u5199,\u4e4b\u540e\u7684 function_call \u624d\u6709\u8d44\u683c\u8fc7\u95f8
                    if (event.isFinal && event.isCompleteFinal && event.isCurrentTurn && !event.hasUnresolvedPriorTurn) {
                        requestGate.onUserTranscript(event.text)
                    }
                }
                is VolcRealtimeEvent.AssistantTranscript -> {
                    markActivity(fromOrbit = true)
                    val room = MAX_ASSISTANT_TURN_CHARS - assistantText.length
                    if (room > 0) {
                        assistantText.append(event.delta.take(room))
                        onAssistantDraft(assistantText.toString())
                    }
                }
                VolcRealtimeEvent.AssistantTextEnded -> flushAssistantText(final = true)
                VolcRealtimeEvent.UserTranscriptionEmpty, VolcRealtimeEvent.UserTranscriptionFailed -> listen()
                is VolcRealtimeEvent.FunctionCall -> handleFunctionCall(realtime, event)
                is VolcRealtimeEvent.Failed -> throw event.error
                VolcRealtimeEvent.Closed -> throw VolcRealtimeException(VolcRealtimeException.Kind.NETWORK)
                else -> Unit
            }
        }
        throw VolcRealtimeException(VolcRealtimeException.Kind.NETWORK)
    }

    /**
     * \u5e26\u539f\u8bdd(words)\u7684\u524d\u53f0\u5de5\u5177\u5148\u8fc7\u5b89\u5168\u95f8,\u653e\u884c\u7684\u539f\u8bdd\u6838\u5bf9\u8fc7\u843d\u5728\u5f53\u8f6e\u8f6c\u5199\u91cc,\u6362\u6210\u6574\u53e5\u4ea4\u51fa\u53bb;
     * \u4e0d\u5e26\u539f\u8bdd\u7684\u7167\u6837\u4ea4\u51fa\u53bb,\u7531\u524d\u53f0\u6267\u884c\u5668\u62d2\u6389(\u56db\u4e2a\u5de5\u5177\u90fd\u8981\u539f\u8bdd)\u3002
     */
    private fun handleFunctionCall(realtime: CallRealtimeSession, event: VolcRealtimeEvent.FunctionCall) {
        if (event.name !in VolcRealtimeProtocol.deskToolNames) return
        val words = event.arguments["words"] ?: return onDeskCall(event.callId, event.name, event.arguments)
        val utterance = (words as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        when (val decision = requestGate.offer(event.callId, utterance)) {
            is VoiceCallDecision.Accept ->
                onDeskCall(event.callId, event.name, JsonObject(event.arguments + ("words" to JsonPrimitive(decision.text))))
            VoiceCallDecision.Reject -> realtime.sendToolResult(event.callId, buildJsonObject {
                put("status", "rejected")
                put("reason", "words_not_verified")
                put("next", "Do not act on this. Only if the user says it again as a new utterance, call the tool once more with their words; the retry must use the new call_id.")
            })
        }
    }

    private suspend fun pumpMic(realtime: CallRealtimeSession) {
        val frameBytes = realtime.inputChunkBytes
        val pacer = CallInputPacer(frameBytes, realtime.inputSampleRate, nowNanos = clockNanos)
        val frame = ByteArray(frameBytes)
        var position = 0
        while (true) {
            val chunk = audio.captureChunks.receiveCatching().getOrNull()
                ?: throw VoiceCallFailure(VoiceCallError.MicSilent)
            val muted = _muted.value
            _micLevel.value = if (muted) 0f else levelOf(chunk)
            var index = 0
            while (index < chunk.size) {
                val count = minOf(chunk.size - index, (frameBytes - position) / 2)
                for (k in 0 until count) {
                    val sample = if (muted) 0 else chunk[index + k].toInt()
                    frame[position + 2 * k] = (sample and 0xFF).toByte()
                    frame[position + 2 * k + 1] = (sample shr 8 and 0xFF).toByte()
                }
                position += count * 2
                index += count
                if (position == frameBytes) {
                    if (!pacer.send { realtime.sendPcm16(frame) }) {
                        throw VolcRealtimeException(VolcRealtimeException.Kind.NETWORK)
                    }
                    position = 0
                }
            }
        }
    }

    /** barge-in \u4f5c\u5e9f\u4ee3\u6b21\u540e,\u8fdf\u5230\u7684\u65e7\u4ee3\u6b21\u5757\u5728\u5199\u5165\u524d\u88ab isCurrent \u62e6\u4e0b,\u7edd\u4e0d\u5165\u8033\u3002 */
    private suspend fun writeLoop(queue: CallPlaybackQueue) {
        val pcm = ByteArray(CallPlaybackQueue.WRITE_BYTES)
        while (true) {
            val block = queue.take(pcm) ?: break
            try {
                if (queue.isCurrent(block)) {
                    audio.writePlayback(pcm, block.byteCount)
                    _speakerLevel.value = levelOf(pcm, block.byteCount)
                    lastSpokeNanos = clockNanos()
                    markActivity(fromOrbit = true)
                    _turn.value = VoiceCallTurn.Speaking
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                throw VoiceCallFailure(VoiceCallError.Playback)
            } finally {
                queue.release(block)
            }
        }
    }

    /** \u64ad\u653e\u505c\u4e0b [SPEAKING_IDLE_MS] \u8fd8\u6ca1\u65b0\u97f3\u9891,\u5c31\u5f53\u8fd9\u8f6e\u8bf4\u5b8c\u4e86,\u8f6e\u56de\u5230\u542c\u3002 */
    private suspend fun watchSpeaking() {
        while (true) {
            delay(TURN_POLL_MS)
            if (_turn.value == VoiceCallTurn.Speaking && clockNanos() - lastSpokeNanos >= SPEAKING_IDLE_MS * 1_000_000L) {
                _turn.value = VoiceCallTurn.Listening
                _speakerLevel.value = 0f
            }
        }
    }

    private fun levelOf(chunk: ShortArray): Float {
        if (chunk.isEmpty()) return 0f
        var sum = 0.0
        for (sample in chunk) sum += sample.toDouble() * sample
        return (sqrt(sum / chunk.size) / LEVEL_FULL_SCALE).coerceIn(0.0, 1.0).toFloat()
    }

    private fun levelOf(pcm: ByteArray, byteCount: Int): Float {
        val samples = byteCount / 2
        if (samples <= 0) return 0f
        var sum = 0.0
        for (i in 0 until samples) {
            val sample = ((pcm[2 * i].toInt() and 0xFF) or (pcm[2 * i + 1].toInt() shl 8)).toShort()
            sum += sample.toDouble() * sample
        }
        return (sqrt(sum / samples) / LEVEL_FULL_SCALE).coerceIn(0.0, 1.0).toFloat()
    }

    private fun endedFor(reason: EndReason) = VoiceCallState.Ended(
        reason,
        idleMinutes = if (reason == EndReason.Idle) idleMs?.let { ((it + 30_000L) / 60_000L).toInt().coerceAtLeast(1) } ?: 0 else 0,
    )

    private class VoiceCallFailure(val error: VoiceCallError) : Exception()

    companion object {
        /** \u9ed8\u8ba4\u9759\u4e86 5 \u5206\u949f\u6302\u65ad\u3002 */
        const val DEFAULT_IDLE_MS = 5 * 60_000L
        /** \u6302\u65ad\u524d\u591a\u4e45\u5148\u95ee\u4e00\u53e5\u8fd8\u5728\u4e0d\u5728\u3002 */
        const val IDLE_WARNING_MS = 30_000L
        const val IDLE_POLL_MS = 1_000L
        const val RESUMED_TIMEOUT_MS = 3_000L
        const val MIC_CHECK_TIMEOUT_MS = 3_000L
        /** \u901a\u8bdd\u4e2d\u67e5\u7cfb\u7edf\u97f3\u9891\u6a21\u5f0f\u7684\u95f4\u9694:\u6765\u7535/\u53bb\u7535\u62a2\u8d70\u901a\u8bdd\u97f3\u9891\u65f6\u5c3d\u5feb\u6536\u573a\u3002 */
        const val PHONE_CALL_POLL_MS = 1_000L
        /** \u64ad\u653e\u505c\u4e86\u591a\u4e45\u7b97\u8fd9\u8f6e\u8bf4\u5b8c\u3002 */
        const val SPEAKING_IDLE_MS = 700L
        const val TURN_POLL_MS = 100L
        private const val MAX_ASSISTANT_TURN_CHARS = 1_024
        private const val LEVEL_FULL_SCALE = 8_000.0
    }
}

private fun VolcRealtimeException.Kind.toVoiceCallError(): VoiceCallError = when (this) {
    VolcRealtimeException.Kind.AUTH -> VoiceCallError.Auth
    VolcRealtimeException.Kind.TIMEOUT -> VoiceCallError.ConnectTimeout
    VolcRealtimeException.Kind.RATE_LIMITED -> VoiceCallError.RateLimited
    VolcRealtimeException.Kind.NETWORK -> VoiceCallError.Disconnected
    VolcRealtimeException.Kind.PROTOCOL,
    VolcRealtimeException.Kind.PROVIDER,
    VolcRealtimeException.Kind.BACKPRESSURE,
    -> VoiceCallError.Provider
}
