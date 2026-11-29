package com.orbit.assistant.calls.briefing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import com.orbit.assistant.calls.CallPlaybackTruncation
import com.orbit.assistant.calls.CallTaskBrief
import com.orbit.assistant.calls.VolcRealtimeClient
import com.orbit.assistant.calls.VolcRealtimeConfig
import com.orbit.assistant.calls.VolcRealtimeCredentials
import com.orbit.assistant.calls.VolcRealtimeEvent
import com.orbit.assistant.calls.VolcRealtimeSession
import com.orbit.assistant.calls.VolcRealtimeProtocol
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class VoiceBriefingActivity { IDLE, CONNECTING, LISTENING, CLOSING, AUTHORIZED }

data class VoiceBriefingState(
    val activity: VoiceBriefingActivity = VoiceBriefingActivity.IDLE,
    val targetKey: String = "",
    val ownerTranscript: String = "",
    val ownerPartial: String = "",
    val assistantTranscript: String = "",
    val message: String? = null,
) {
    val active: Boolean get() = activity in setOf(
        VoiceBriefingActivity.CONNECTING, VoiceBriefingActivity.LISTENING, VoiceBriefingActivity.CLOSING,
    )
}

internal interface VoiceBriefingConnection {
    val playbackTruncation: CallPlaybackTruncation? get() = null
    val events: Flow<VolcRealtimeEvent>
    fun send(bytes: ByteArray): Boolean
    fun greet(): Boolean
    suspend fun closeAndAwait()
}

internal interface VoiceBriefingAudio {
    suspend fun start(
        scope: CoroutineScope,
        mayUseAudio: () -> Boolean,
        send: (ByteArray) -> Boolean,
        onFailure: (String) -> Unit,
    )
    fun enqueue(pcm: ByteArray)
    fun interrupt(): Long
    fun stopImmediately()
    suspend fun close()
}

/** Screen-owned, foreground-only. Call methods on the UI thread; gates may be read on IO.
 * The caller must cancel on lifecycle STOP, a changed number/SIM, or any non-IDLE call state.
 * canContinue must additionally reject those conditions until onAuthorized is invoked.
 */
class VoiceBriefingController internal constructor(
    private val scope: CoroutineScope,
    private val connect: suspend (VolcRealtimeCredentials, VolcRealtimeConfig) -> VoiceBriefingConnection,
    private val newAudio: () -> VoiceBriefingAudio,
    private val localGate: () -> Boolean,
    private val maxSessionMillis: Long = 180_000,
) : AutoCloseable {
    constructor(context: Context, scope: CoroutineScope, endpoint: String = VolcRealtimeProtocol.ENDPOINT) : this(
        scope,
        { credentials, config -> ProviderConnection(VolcRealtimeClient(endpoint).connect(credentials, config)) },
        { AndroidVoiceBriefingAudio(context.applicationContext) },
        {
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
                kotlin.runCatching { context.getSystemService(TelecomManager::class.java)?.isInCall == false }
                    .getOrDefault(false)
        },
    )

    private val mutable = MutableStateFlow(VoiceBriefingState())
    val state = mutable.asStateFlow()
    private var generation = 0L
    private var operation: Job? = null
    private var audio: VoiceBriefingAudio? = null
    private var closed = false

    fun start(
        targetKey: String,
        credentials: VolcRealtimeCredentials,
        config: VolcRealtimeConfig,
        initialBrief: CallTaskBrief? = null,
        canContinue: () -> Boolean,
        onAuthorized: (CallTaskBrief) -> Unit,
    ): Boolean {
        if (closed || operation != null) return false
        if (targetKey.isBlank() || !credentials.valid || !safeGate(canContinue)) {
            mutable.value = VoiceBriefingState(message = "\u8bf7\u786e\u8ba4\u53f7\u7801\u3001\u9ea6\u514b\u98ce\u6743\u9650\u53ca\u7535\u8bdd\u7a7a\u95f2\u72b6\u6001\u540e\u91cd\u8bd5")
            return false
        }
        val conversation = try { VoiceBriefingConversation(initialBrief) }
        catch (_: IllegalArgumentException) {
            mutable.value = VoiceBriefingState(message = "\u539f\u6709\u4ea4\u4ee3\u65e0\u6cd5\u5b8c\u6574\u4fdd\u5b58\uff0c\u8bf7\u5148\u4fee\u6539")
            return false
        }
        val token = ++generation
        mutable.value = VoiceBriefingState(activity = VoiceBriefingActivity.CONNECTING, targetKey = targetKey)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var provider: VoiceBriefingConnection? = null
            var localAudio: VoiceBriefingAudio? = null
            var authorized: CallTaskBrief? = null
            var cleanlyClosed = false
            var failure: String? = null
            // Audio callbacks can run off the UI thread. Latch failure before cancellation so
            // even an already buffered final, or a callback after device cleanup, cannot dial.
            val audioFailure = AtomicReference<String?>(null)
            val valid = { audioFailure.get() == null && token == generation && !closed && safeGate(canContinue) }
            try {
                withTimeout(maxSessionMillis) {
                    coroutineScope {
                        val watcher = launch {
                            while (true) {
                                if (!valid()) throw VoiceBriefingFailure("\u8bed\u97f3\u4ea4\u4ee3\u5df2\u505c\u6b62\uff0c\u672a\u62e8\u53f7")
                                delay(50)
                            }
                        }
                        try {
                            val prompt = VoiceBriefingConversation.PROMPT + initialBrief?.let {
                                "\n\u4ee5\u4e0b\u662f\u4e3b\u4eba\u5df2\u7ecf\u586b\u5199\u7684\u4ea4\u4ee3\uff0c\u53ea\u4f5c\u672c\u901a\u4e0a\u4e0b\u6587\uff1a\n\u76ee\u6807\uff1a${it.goal}\n" +
                                    "\u5fc5\u95ee\uff1a${it.questions.joinToString("\uff1b")}\n\u80cc\u666f\uff1a${it.context}\n\u9650\u5236\uff1a${it.constraints}"
                            }.orEmpty()
                            provider = connect(credentials, config.copy(systemPrompt = prompt, enablePhoneDtmf = false))
                            if (!valid()) throw VoiceBriefingFailure("\u8bed\u97f3\u4ea4\u4ee3\u5df2\u505c\u6b62\uff0c\u672a\u62e8\u53f7")
                            localAudio = newAudio().also { audio = it }
                            localAudio!!.start(this, valid,
                                send = { bytes -> valid() && provider!!.send(bytes) },
                                onFailure = { message ->
                                    audioFailure.compareAndSet(null, message)
                                    this@coroutineScope.cancel(CancellationException("Local briefing audio ended"))
                                },
                            )
                            if (!valid() || !provider!!.greet()) throw VoiceBriefingFailure("\u8bed\u97f3\u8fde\u63a5\u5df2\u4e2d\u65ad\uff0c\u8bf7\u91cd\u8bd5")
                            mutable.value = mutable.value.copy(activity = VoiceBriefingActivity.LISTENING)
                            provider!!.events.firstOrNull { event ->
                                if (!valid()) throw VoiceBriefingFailure("\u8bed\u97f3\u4ea4\u4ee3\u5df2\u505c\u6b62\uff0c\u672a\u62e8\u53f7")
                                when (event) {
                                    VolcRealtimeEvent.UserSpeaking, VolcRealtimeEvent.AssistantInterrupted -> {
                                        val heardFrames = localAudio!!.interrupt()
                                        if (provider!!.playbackTruncation?.interrupt(heardFrames) == false) {
                                            throw VoiceBriefingFailure("\u65e0\u6cd5\u540c\u6b65\u5df2\u64ad\u653e\u7684\u8bed\u97f3\uff0c\u672a\u62e8\u53f7")
                                        }
                                    }
                                    is VolcRealtimeEvent.Audio -> localAudio!!.enqueue(event.pcm)
                                    is VolcRealtimeEvent.UserTranscript -> {
                                        authorized = conversation.accept(event)
                                        mutable.value = mutable.value.copy(
                                            ownerTranscript = conversation.ownerTranscript,
                                            ownerPartial = if (event.isFinal) "" else event.text,
                                        )
                                    }
                                    is VolcRealtimeEvent.AssistantTranscript -> {
                                        val full = mutable.value.assistantTranscript + event.delta
                                        if (full.length > 16_384) throw VoiceBriefingFailure("\u5bf9\u8bdd\u5df2\u8fbe\u957f\u5ea6\u9650\u5236\uff0c\u8bf7\u91cd\u65b0\u5f00\u59cb")
                                        mutable.value = mutable.value.copy(assistantTranscript = full)
                                    }
                                    is VolcRealtimeEvent.Failed, VolcRealtimeEvent.Closed ->
                                        throw VoiceBriefingFailure("\u8bed\u97f3\u8fde\u63a5\u5df2\u7ed3\u675f\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u5f00\u59cb")
                                    // Blank recognition without prior text can be ordinary silence.
                                    // An unfinished partial may contain a constraint: never drop it
                                    // and then authorize from a later, unrelated complete final.
                                    VolcRealtimeEvent.UserTranscriptionEmpty -> {
                                        if (mutable.value.ownerPartial.isNotBlank()) {
                                            throw VoiceBriefingFailure("\u8fd9\u53e5\u8bdd\u672a\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u5b8c\u6574\u4ea4\u4ee3")
                                        }
                                    }
                                    VolcRealtimeEvent.UserTranscriptionFailed ->
                                        throw VoiceBriefingFailure("\u672c\u53e5\u672a\u80fd\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u4ea4\u4ee3")
                                    else -> Unit
                                }
                                authorized != null
                            }
                            if (authorized == null) throw VoiceBriefingFailure("\u8bed\u97f3\u8fde\u63a5\u5df2\u7ed3\u675f\uff0c\u672a\u62e8\u53f7")
                        } finally {
                            watcher.cancel()
                            localAudio?.stopImmediately()
                            // Audio workers belong to this coroutineScope and are canceled before it exits.
                            localAudio?.close()
                        }
                    }
                }
            } catch (error: CancellationException) {
                failure = if (token == generation) audioFailure.get() ?: "\u8bed\u97f3\u4ea4\u4ee3\u5df2\u5230\u65f6\u9650\u6216\u5df2\u53d6\u6d88\uff0c\u672a\u62e8\u53f7" else null
            } catch (error: VoiceBriefingFailure) {
                failure = error.safeMessage
            } catch (_: Exception) {
                failure = "\u8bed\u97f3\u4ea4\u4ee3\u4e2d\u65ad\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u68c0\u67e5\u6743\u9650\u6216\u8fde\u63a5\u540e\u91cd\u8bd5"
            } finally {
                conversation.cancel()
                if (token == generation) mutable.value = mutable.value.copy(
                    activity = VoiceBriefingActivity.CLOSING,
                    // Publish the actual stop reason while shutdown is pending. Provider cleanup
                    // may take several seconds and must not look like successful authorization.
                    message = audioFailure.get() ?: failure,
                )
                withContext(NonCancellable) {
                    // No owner instruction can escape until both devices and the provider have ended.
                    val audioClosed = runCatching { localAudio?.stopImmediately(); localAudio?.close() }.isSuccess
                    // Provider shutdown is attempted even if device cleanup reports a failure.
                    val providerClosed = runCatching { withTimeout(4_500) { provider?.closeAndAwait() } }.isSuccess
                    cleanlyClosed = audioClosed && providerClosed
                }
                if (audio === localAudio) audio = null
            }
            if (token != generation || closed) return@launch
            val brief = authorized
            if (brief != null && cleanlyClosed && failure == null && currentCoroutineContext().isActive && valid()) {
                // Invalidate callbacks/events from this session before entering the ordinary dial path.
                generation++
                mutable.value = mutable.value.copy(activity = VoiceBriefingActivity.AUTHORIZED, ownerPartial = "")
                onAuthorized(brief.validatedSnapshot())
            } else {
                mutable.value = mutable.value.copy(activity = VoiceBriefingActivity.IDLE,
                    message = audioFailure.get() ?: failure ?: "\u8bed\u97f3\u4ea4\u4ee3\u5df2\u505c\u6b62\uff0c\u672a\u62e8\u53f7")
            }
        }
        operation = job
        // Cancellation can win before a LAZY job ever enters its body. In that case its
        // finally block cannot release the operation, so completion must own that fallback.
        job.invokeOnCompletion {
            if (operation === job) {
                operation = null
                if (job.isCancelled) mutable.value = mutable.value.copy(
                    activity = VoiceBriefingActivity.IDLE,
                    message = mutable.value.message ?: "\u8bed\u97f3\u4ea4\u4ee3\u5df2\u53d6\u6d88\uff0c\u672a\u62e8\u53f7",
                )
            }
        }
        job.start()
        return true
    }

    fun cancel(message: String? = null) {
        generation++
        audio?.stopImmediately()
        operation?.cancel()
        mutable.value = mutable.value.copy(activity = if (operation != null) VoiceBriefingActivity.CLOSING else VoiceBriefingActivity.IDLE,
            ownerPartial = "", message = message)
        // A new session cannot start until cleanup (or pre-start completion) releases it.
    }

    override fun close() { closed = true; cancel() }

    private fun safeGate(caller: () -> Boolean): Boolean = runCatching { localGate() && caller() }.getOrDefault(false)
}

private class ProviderConnection(private val session: VolcRealtimeSession) : VoiceBriefingConnection {
    override val playbackTruncation get() = session.playbackTruncation
    override val events get() = session.events
    override fun send(bytes: ByteArray) = session.sendPcm16(bytes)
    override fun greet() = session.sendGreeting(VoiceBriefingConversation.GREETING)
    override suspend fun closeAndAwait() {
        session.close()
        session.awaitClosed()
    }
}
