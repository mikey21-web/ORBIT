package com.orbit.assistant.calls

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Pipes carry 16 kHz input and 24 kHz output, PCM16 LE mono. Nothing is written to storage. */
internal class CallPcmBridge(
    private val capture: InputStream,
    private val playback: OutputStream,
    private val interruptPlayback: suspend () -> Boolean,
) {
    suspend fun run(
        session: CallRealtimeSession,
        greeting: String,
        counters: CallMediaCounters?,
        onTranscript: (String, String) -> Unit,
        onFinalTranscript: (String, String) -> Unit = { _, _ -> },
        playedOutputFrames: suspend () -> Long = { 0L },
        awaitFarewellDrain: suspend (CallFarewellFence) -> Boolean = { false },
        commitFarewell: () -> Boolean = { false },
        sendDtmf: suspend (String) -> CallDtmfResult = { CallDtmfResult.rejected("unavailable", it.length) },
        onStage: (CallVoiceStage) -> Unit = {},
        /** \u62e8\u53f7\u952e\u4ee5\u5916\u7684\u5de5\u5177\u4ea4\u7ed9\u7535\u8bdd\u524d\u53f0([PhoneDesk.execute]);\u6ca1\u6709\u524d\u53f0\u65f6\u4e00\u5f8b unsupported\u3002 */
        desk: (suspend (String, JsonObject) -> JsonObject)? = null,
    ): Unit = coroutineScope {
        var stage = CallVoiceStage.Listening
        val playbackQueue = CallPlaybackQueue()
        val writerLock = Mutex()
        val assistantText = StringBuilder()
        val farewell = CallFarewellPlayback()
        val finished = CompletableDeferred<Unit>()
        var toolJob: Job? = null
        var farewellWaiter: Job? = null
        fun cancelFarewellWaiter() { farewellWaiter?.cancel(); farewellWaiter = null }
        fun checkFarewell() {
            if (toolJob?.isActive == true) return
            val fence = farewell.takeFence() ?: return
            farewellWaiter = launch {
                if (awaitFarewellDrain(fence) && commitDrainedFarewell(commitFarewell)) finished.complete(Unit)
            }
        }

        fun flushAssistantText(completed: Boolean = false) {
            if (assistantText.isNotBlank()) {
                val text = assistantText.toString()
                onTranscript("assistant", text)
                if (completed) onFinalTranscript("assistant", text)
            }
            assistantText.clear()
        }
        // The separate writer leaves model event collection responsive when a pipe is full.
        val output = launch(Dispatchers.IO) {
            val pcm = ByteArray(CallPlaybackQueue.WRITE_BYTES)
            while (true) {
                val block = playbackQueue.take(pcm) ?: break
                try {
                    writerLock.withLock {
                        if (playbackQueue.isCurrent(block)) {
                            callPipeIo { playback.write(pcm, 0, block.byteCount) }
                            counters?.outputWritten(block.byteCount)
                        }
                    }
                } finally {
                    playbackQueue.release(block)
                }
            }
        }
        try {
            if (!session.setMuted(false) || (greeting.isNotBlank() && !session.sendGreeting(greeting))) {
                throw CallMediaFailure("\u8bed\u97f3\u670d\u52a1\u672a\u63a5\u53d7\u672c\u6b21\u901a\u8bdd\u7684\u5f00\u573a\u767d")
            }
            val input = launch(Dispatchers.IO) {
                val inputPacer = CallInputPacer(session.inputChunkBytes, session.inputSampleRate)
                val frame = ByteArray(session.inputChunkBytes)
                var position = 0
                while (true) {
                    val count = callPipeIo { capture.read(frame, position, frame.size - position) }
                    if (count < 0) throw CallMediaFailure("\u8fd0\u8425\u5546\u97f3\u9891\u8f93\u5165\u5df2\u65ad\u5f00")
                    if (count == 0) continue
                    position += count
                    if (position == frame.size) {
                        if (!inputPacer.send { session.sendPcm16(frame) }) throw CallMediaFailure("\u8bed\u97f3\u670d\u52a1\u97f3\u9891\u8f93\u5165\u5df2\u4e2d\u65ad")
                        counters?.inputAccepted(frame, System.nanoTime())
                        position = 0
                    }
                }
            }
            val eventReader = launch {
                try {
                    session.events.collect { event ->
                        counters?.eventReceived(event)
                        CallVoiceStage.after(stage, event).takeIf { it != stage }?.let { stage = it; onStage(it) }
                        when (event) {
                            is VolcRealtimeEvent.Audio -> {
                                val queuedBytes = playbackQueue.offer(event.pcm)
                                if (queuedBytes == null) {
                                    counters?.outputRejected()
                                    throw CallMediaFailure("\u901a\u8bdd\u5f85\u64ad\u97f3\u9891\u79ef\u538b\u8d85\u8fc7\u5b89\u5168\u4e0a\u9650\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
                                }
                                cancelFarewellWaiter()
                                farewell.audio(event.pcm.size)
                                counters?.outputQueued(queuedBytes)
                            }
                            VolcRealtimeEvent.UserSpeaking, VolcRealtimeEvent.AssistantInterrupted -> {
                                cancelFarewellWaiter()
                                farewell.cancelCandidate()
                                if (farewell.hasPlaybackSinceFlush) {
                                    playbackQueue.invalidate()
                                    val truncation = session.playbackTruncation?.takeIf { it.hasAudio }
                                    val heardFrames = if (truncation != null) playedOutputFrames() else 0L
                                    // First release any writer blocked on a full pipe. Flush again under
                                    // the writer lock to remove the last chunk that raced the first flush.
                                    val cleared = interruptPlayback() && withTimeoutOrNull(750) {
                                        writerLock.withLock { interruptPlayback() }
                                    } == true
                                    if (!cleared) throw CallMediaFailure("\u901a\u8bdd\u97f3\u9891\u65e0\u6cd5\u53ca\u65f6\u505c\u6b62\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
                                    farewell.afterPairedFlush()
                                    if (truncation?.interrupt(heardFrames) == false) {
                                        throw CallMediaFailure("\u65e0\u6cd5\u540c\u6b65\u5df2\u64ad\u653e\u7684\u7535\u8bdd\u97f3\u9891\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
                                    }
                                }
                                // Some providers report a second cancellation after user speech starts.
                                // Without newly accepted PCM, another flush would only reset the route.
                                flushAssistantText()
                            }
                            is VolcRealtimeEvent.UserTranscript -> {
                                if (event.isCurrentTurn) cancelFarewellWaiter()
                                if (event.isFinal) {
                                    if (event.isCurrentTurn) farewell.callerFinal(event.text, event.isCompleteFinal && !event.hasUnresolvedPriorTurn)
                                    onTranscript("caller", event.text)
                                    onFinalTranscript("caller", event.text)
                                } else if (event.isCurrentTurn) farewell.cancelCandidate()
                            }
                            VolcRealtimeEvent.AssistantAudioStarted -> {
                                cancelFarewellWaiter()
                                farewell.audioStarted()
                            }
                            VolcRealtimeEvent.AssistantAudioEnded -> {
                                farewell.audioEnded()
                                checkFarewell()
                            }
                            is VolcRealtimeEvent.AssistantTranscript -> {
                                val room = CallHistory.MAX_LINE_LENGTH - assistantText.length
                                if (room > 0) assistantText.append(event.delta.take(room))
                            }
                            VolcRealtimeEvent.AssistantTextEnded -> {
                                farewell.assistantFinal(assistantText.toString())
                                flushAssistantText(completed = true)
                                checkFarewell()
                            }
                            is VolcRealtimeEvent.FunctionCall -> {
                                // Tool execution must not block the microphone or incoming audio/events.
                                // A function request invalidates any pending natural-hangup candidate.
                                cancelFarewellWaiter()
                                farewell.cancelCandidate()
                                if (callToolRoute(event.name) == CallToolRoute.Desk) {
                                    // \u524d\u53f0\u5de5\u5177\u7acb\u523b\u8fd4\u56de(\u8bf7\u793a\u4e3b\u4eba\u4e0d\u7b49\u56de\u590d),\u4e5f\u653e\u5728\u65c1\u8fb9\u8dd1,\u4e0d\u6321\u97f3\u9891
                                    launch {
                                        val result = try {
                                            desk?.invoke(event.name, event.arguments) ?: buildJsonObject { put("status", "unsupported") }
                                        } catch (cancelled: CancellationException) { throw cancelled }
                                        catch (_: Exception) { buildJsonObject { put("status", "failed") } }
                                        if (!session.sendToolResult(event.callId, result)) throw CallMediaFailure("\u7535\u8bdd\u524d\u53f0\u7ed3\u679c\u65e0\u6cd5\u56de\u4f20\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
                                    }
                                    return@collect
                                }
                                val digits = event.arguments["digits"]?.jsonPrimitive?.content.orEmpty()
                                fun reply(result: CallDtmfResult) {
                                    if (!session.sendToolResult(event.callId, buildJsonObject {
                                        put("status", result.status)
                                        put("sent_digits", result.sentDigits)
                                        put("requested_digits", result.requestedDigits)
                                        put("remote_confirmed", false)
                                        put("next", "Wait for the next phone prompt; never retry uncertain or partial input automatically.")
                                    })) throw CallMediaFailure("\u7535\u8bdd\u6309\u952e\u7ed3\u679c\u65e0\u6cd5\u56de\u4f20\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
                                }
                                if (digits.isEmpty() || digits.length > 32 ||
                                    digits.any { it !in "0123456789*#" }) {
                                    reply(CallDtmfResult.rejected("invalid_digits"))
                                } else if (toolJob?.isActive == true) {
                                    reply(CallDtmfResult.rejected("busy", digits.length))
                                } else {
                                    toolJob = launch {
                                        val result = try { sendDtmf(digits) }
                                        catch (cancelled: CancellationException) { throw cancelled }
                                        catch (_: Exception) { CallDtmfResult.rejected("execution_uncertain", digits.length) }
                                        // No raw entered identifiers are copied into transcripts or diagnostics.
                                        reply(result)
                                        farewell.cancelCandidate()
                                    }
                                }
                            }
                            is VolcRealtimeEvent.Failed -> throw event.error
                            VolcRealtimeEvent.Closed -> throw CallMediaFailure("\u5b9e\u65f6\u8bed\u97f3\u4f1a\u8bdd\u5df2\u7ed3\u675f\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                            else -> Unit
                        }
                    }
                    throw CallMediaFailure("\u5b9e\u65f6\u8bed\u97f3\u8fde\u63a5\u5df2\u65ad\u5f00\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406")
                } finally {
                    input.cancel()
                    flushAssistantText()
                }
            }
            try {
                // Keep the event reader active until the waiter actually issues the hangup.
                finished.await()
                eventReader.cancelAndJoin()
            } finally {
                cancelFarewellWaiter()
                toolJob?.cancel()
                eventReader.cancel()
            }
        } finally {
            // Closing both FDs is what releases a blocking read or write in a cancelled child.
            playbackQueue.close()
            output.cancel()
            runCatching { capture.close() }
            runCatching { playback.close() }
        }
    }
}

/** \u901a\u8bdd\u91cc\u6a21\u578b\u8c03\u7684\u5de5\u5177\u4ea4\u7ed9\u8c01:\u62e8\u53f7\u952e\u7531\u6865\u81ea\u5df1\u6309,\u5176\u4f59(\u8bf7\u793a\u4e3b\u4eba\u3001\u7f16\u9020\u6216\u4e0d\u5c5e\u4e8e\u7535\u8bdd\u7684\u540d\u5b57)\u90fd\u4ea4\u7ed9\u7535\u8bdd\u524d\u53f0\u3002 */
internal enum class CallToolRoute { Dtmf, Desk }

internal fun callToolRoute(name: String): CallToolRoute =
    if (name == VolcRealtimeProtocol.DTMF_FUNCTION) CallToolRoute.Dtmf else CallToolRoute.Desk

/** No suspension between checking for cancellation and committing on the call dispatcher. */
internal suspend fun commitDrainedFarewell(commit: () -> Boolean): Boolean {
    currentCoroutineContext().ensureActive()
    return commit()
}

/** Bounded by time at 24 kHz PCM16 mono, independent of cloud packet boundaries. */
internal class CallPlaybackQueue(capacityBytes: Int = MAX_PENDING_BYTES) {
    data class Block(val generation: Int, val byteCount: Int)

    private val lock = Any()
    private val pcm = ByteArray(capacityBytes)
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private var head = 0
    private var pending = 0
    private var writing = 0
    @Volatile private var generation = 0
    private var closed = false

    init { require(capacityBytes > 0 && capacityBytes % 2 == 0) }

    /** Returns occupied bytes, including the in-flight block; null means the packet did not fit. */
    fun offer(bytes: ByteArray): Int? = synchronized(lock) {
        if (closed || bytes.size % 2 != 0 || bytes.size > pcm.size - pending - writing) return null
        if (bytes.isEmpty()) return pending + writing
        val tail = (head + pending) % pcm.size
        val first = minOf(pcm.size - tail, bytes.size)
        bytes.copyInto(pcm, tail, 0, first)
        if (first < bytes.size) bytes.copyInto(pcm, 0, first)
        pending += bytes.size
        signal.trySend(Unit)
        pending + writing
    }

    /** One writer, at most one 20 ms block outside the ring. */
    suspend fun take(into: ByteArray): Block? {
        require(into.isNotEmpty() && into.size % 2 == 0)
        while (true) {
            synchronized(lock) {
                if (closed) return null
                check(writing == 0)
                if (pending > 0) {
                    val count = minOf(pending, into.size, WRITE_BYTES)
                    val first = minOf(pcm.size - head, count)
                    pcm.copyInto(into, 0, head, head + first)
                    if (first < count) pcm.copyInto(into, first, 0, count - first)
                    head = (head + count) % pcm.size
                    pending -= count
                    writing = count
                    return Block(generation, count)
                }
            }
            if (signal.receiveCatching().isClosed) return null
        }
    }

    fun isCurrent(block: Block): Boolean = generation == block.generation

    fun release(block: Block) = synchronized(lock) {
        if (isCurrent(block)) writing = 0
    }

    fun invalidate() = synchronized(lock) {
        generation++
        head = 0
        pending = 0
        writing = 0
    }

    fun close() = synchronized(lock) {
        closed = true
        invalidate()
        signal.close()
        Unit
    }

    companion object {
        private const val BYTES_PER_SECOND = VolcRealtimeClient.OUTPUT_SAMPLE_RATE * 2
        const val WRITE_BYTES = BYTES_PER_SECOND / 50
        // \u4e91\u7aef\u6309 24kHz \u5b9e\u65f6\u751f\u6210\uff0c\u64ad\u653e\u5fc5\u987b\u8ddf\u4e0a\u3002\u4e2a\u522b\u624b\u673a(\u89c1 #695)\u7684\u7535\u8bdd AudioTrack \u4f1a\u53cd\u590d\u6b7b/\u91cd\u5efa\u3001
        // \u64ad\u653e\u7ebf\u7a0b\u6b20\u8f7d\uff0c\u6d88\u8d39\u9636\u6bb5\u6027\u843d\u540e\u4e8e\u751f\u6210\uff1b8 \u79d2\u592a\u5c0f\uff0c\u4f1a\u628a\u8fd9\u53ef\u6062\u590d\u7684\u8bbe\u5907\u6296\u52a8\u5347\u7ea7\u6210\u300c\u79ef\u538b\u8d85\u9650\u300d\u3002
        // \u653e\u5bbd\u5230 20 \u79d2\u5438\u6536\u7d2f\u8ba1\u7f3a\u53e3\uff0c\u540c\u65f6\u4fdd\u7559\u786c\u4e0a\u9650\uff1a\u771f\u5361\u6b7b\u4ecd\u4f1a\u4ea4\u8fd8\u7cfb\u7edf\uff0c\u4e0d\u4f1a\u8ba9\u97f3\u9891\u65e0\u9650\u5ef6\u8fdf\u3002
        const val MAX_PENDING_BYTES = BYTES_PER_SECOND * 20
    }
}

internal fun callAudioHasStarted(greeting: String, downBytes: Long, upBytes: Long): Boolean =
    downBytes > 0 && (greeting.isBlank() || upBytes > 0)

/** Closing a cancelled worker's pipe is expected; its IOException must not replace the cancellation. */
internal suspend inline fun <T> callPipeIo(action: () -> T): T {
    val context = currentCoroutineContext()
    context.ensureActive()
    val value = try {
        action()
    } catch (closed: IOException) {
        // Still surface real I/O faults while the call is active.
        context.ensureActive()
        throw closed
    }
    // A concurrently closed stream may report EOF instead of throwing.
    context.ensureActive()
    return value
}

internal class CallMediaFailure(message: String) : Exception(message)
