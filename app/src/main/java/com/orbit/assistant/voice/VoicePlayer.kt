package com.orbit.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import com.orbit.assistant.core.model.StreamingTtsModel
import com.orbit.assistant.core.model.TtsAudioPart
import com.orbit.assistant.core.model.TtsModel
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.core.model.TtsResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File

/** Orbit \u6b64\u523b\u7684\u6717\u8bfb\u72b6\u6001\u3002 */
sealed interface VoicePlayback {
    data object Idle : VoicePlayback
    data object Loading : VoicePlayback
    data object Playing : VoicePlayback
    data class Error(val message: String) : VoicePlayback
}

/**
 * \u672c\u673a\u6717\u8bfb\u3002\u6d41\u5f0f PCM \u6570\u636e\u5230\u8fbe\u540e\u9001\u5165 AudioTrack\uff0c\u5df2\u5408\u6210\u7684\u97f3\u9891\u5199\u7f13\u5b58\u6587\u4ef6\u4ea4\u7ed9 MediaPlayer\u3002
 * \u540c\u4e00\u65f6\u95f4\u53ea\u64ad\u4e00\u6761,\u65b0\u7684\u66ff\u6362\u65e7\u7684:\u6bcf\u6b21\u5f00\u64ad\u9886\u4e00\u4e2a\u4ee3\u6b21,prepare \u5728\u8def\u4e0a\u7684\u56de\u8c03\u3001\u65e7\u64ad\u653e\u5668\u4e0a\u7684\u56de\u8c03\u4e00\u5f8b\u4e0d\u843d\u5730\u3002
 * \u7533\u8bf7\u7cfb\u7edf\u97f3\u9891\u7126\u70b9(\u8bed\u97f3\u5185\u5bb9\u3001\u77ed\u6682\u72ec\u5360),\u6765\u7535\u6216\u522b\u7684 App \u51fa\u58f0\u65f6\u6682\u505c/\u964d\u4f4e,\u64ad\u653e\u7ed3\u675f\u3001\u51fa\u9519\u6216\u88ab\u505c\u4e0b\u6765\u65f6\u91ca\u653e\u3002
 */
class VoicePlayer(private val context: Context) {
    private val _state = MutableStateFlow<VoicePlayback>(VoicePlayback.Idle)
    val state: StateFlow<VoicePlayback> = _state.asStateFlow()

    private var player: MediaPlayer? = null
    private var pcmTrack: PcmAudioTrack? = null
    private var pendingPlayback: Job? = null
    private var file: File? = null
    private var focus: AudioFocusRequest? = null
    private val tickets = PlaybackTickets()
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    /** \u64ad\u4e00\u6bb5\u5408\u6210\u597d\u7684\u97f3\u9891;\u683c\u5f0f\u4ece [mime] \u731c\u6269\u5c55\u540d,MediaPlayer \u6309\u6587\u4ef6\u5185\u5bb9\u89e3\u7801\u3002 */
    suspend fun play(bytes: ByteArray, mime: String) = loadAndPlay { ticket ->
        prepareFile(ticket, bytes, mime)
    }

    /** \u5728\u670d\u52a1\u652f\u6301\u65f6\u8fb9\u5408\u6210\u8fb9\u64ad\uff0c\u5176\u4ed6\u670d\u52a1\u6216\u8bed\u901f\u7ee7\u7eed\u4f7f\u7528\u5b8c\u6574\u97f3\u9891\u54cd\u5e94\u3002 */
    suspend fun play(
        model: TtsModel,
        request: TtsRequest,
        streaming: Boolean,
        onStarted: () -> Unit = {},
    ) = playRequests(model, listOf(request), streaming, onStarted)

    /** \u6309\u987a\u5e8f\u6717\u8bfb\u540c\u4e00\u6761\u56de\u7b54\u7684\u5404\u6bb5\u3002 */
    internal suspend fun playRequests(
        model: TtsModel,
        requests: List<TtsRequest>,
        streaming: Boolean,
        onStarted: () -> Unit = {},
    ) = loadAndPlay { ticket ->
        val fallback = if (streaming && model is StreamingTtsModel) {
            val response = playStreams(ticket, model, requests, onStarted)
            drainPcm(if (response == null) VoicePlayback.Idle else VoicePlayback.Loading)
            response ?: return@loadAndPlay
        } else {
            null
        }
        // \u56de\u9000\u540e\u9010\u6bb5\u5408\u6210\uff0c\u7b49\u5f53\u524d\u6587\u4ef6\u64ad\u5b8c\u518d\u53d6\u4e0b\u4e00\u6bb5\u3002
        for (index in (fallback?.index ?: 0)..requests.lastIndex) {
            val audio = if (fallback?.index == index) fallback.response else model.synthesize(requests[index])
            _state.value = VoicePlayback.Loading
            val completion = if (index < requests.lastIndex) CompletableDeferred<VoicePlayback>() else null
            prepareFile(ticket, audio.bytes, audio.mime, { if (index == 0) onStarted() }, completion)
            val result = completion?.await()
            if (result is VoicePlayback.Error) error(result.message)
        }
    }

    private suspend fun loadAndPlay(block: suspend (Long) -> Unit) = withContext(Dispatchers.Main.immediate) {
        stop()
        // \u5148\u9886\u4ee3\u6b21\u518d\u6302\u8d77:\u5408\u6210/\u5199\u6587\u4ef6\u671f\u95f4\u6765\u4e86\u65b0\u8bf7\u6c42,\u672c\u6b21\u4ee3\u6b21\u5373\u4f5c\u5e9f,\u540e\u7eed\u56de\u8c03\u4e00\u5f8b\u4e0d\u843d\u5730
        val ticket = tickets.begin()
        val job = currentCoroutineContext().job
        pendingPlayback = job
        _state.value = VoicePlayback.Loading
        try {
            block(ticket)
        } catch (e: CancellationException) {
            if (pendingPlayback === job) release(VoicePlayback.Idle)
            throw e
        } catch (e: Exception) {
            if (pendingPlayback === job) release(VoicePlayback.Error(e.message ?: "cannot play audio"))
            throw e
        } finally {
            if (pendingPlayback === job) pendingPlayback = null
        }
    }

    private sealed interface StreamEvent {
        data class Pcm(val index: Int, val part: TtsAudioPart.Pcm) : StreamEvent
        data class Fallback(val index: Int, val response: TtsResponse) : StreamEvent
        data class Failed(val error: Exception) : StreamEvent
    }

    private suspend fun playStreams(
        ticket: Long,
        model: StreamingTtsModel,
        requests: List<TtsRequest>,
        onStarted: () -> Unit,
    ): StreamEvent.Fallback? {
        var playingIndex = -1
        var fallback: StreamEvent.Fallback? = null
        streamRequests(model, requests).collect { event ->
            when (event) {
                is StreamEvent.Pcm -> {
                    val part = event.part
                    val current = pcmTrack
                    if (event.index != playingIndex && current != null) {
                        if (current.sampleRate == part.sampleRate && current.channels == part.channels) {
                            current.writeSilence(SEGMENT_PAUSE_MS)
                        } else {
                            drainPcm(VoicePlayback.Loading)
                        }
                    }
                    playPcmChunk(ticket, part) { if (event.index == 0) onStarted() }
                    playingIndex = event.index
                }
                is StreamEvent.Fallback -> fallback = event
                is StreamEvent.Failed -> {
                    pcmTrack?.drain()
                    throw event.error
                }
            }
        }
        return fallback
    }

    private fun streamRequests(model: StreamingTtsModel, requests: List<TtsRequest>): Flow<StreamEvent> =
        flow<StreamEvent> {
            for ((index, request) in requests.withIndex()) {
                var complete: TtsResponse? = null
                var receivedPcm = false
                model.streamAudio(request).collect { part ->
                    check(complete == null) { "unexpected audio after a complete response" }
                    when (part) {
                        is TtsAudioPart.Pcm -> {
                            emit(StreamEvent.Pcm(index, part))
                            receivedPcm = true
                        }
                        is TtsAudioPart.Complete -> {
                            check(!receivedPcm) { "unexpected complete audio after PCM" }
                            complete = part.response
                        }
                    }
                }
                val response = complete
                check(receivedPcm || response != null) { "empty audio stream" }
                if (response != null) {
                    emit(StreamEvent.Fallback(index, response))
                    return@flow
                }
            }
        }.catch { error ->
            // \u64ad\u5b8c\u5df2\u7ecf\u6536\u5230\u7684 PCM\uff0c\u518d\u62a5\u544a\u540e\u7eed\u5408\u6210\u5931\u8d25\u3002
            if (error is CancellationException || error !is Exception) throw error
            emit(StreamEvent.Failed(error))
        }.buffer(PCM_LOOKAHEAD_CHUNKS)

    private suspend fun drainPcm(nextState: VoicePlayback = VoicePlayback.Idle) {
        val audio = pcmTrack ?: return
        audio.drain()
        // \u53ea\u6536 PCM \u8d44\u6e90:\u6d41\u5f0f\u4f1a\u8bdd\u53ef\u80fd\u8fd8\u5728\u7ee7\u7eed(\u683c\u5f0f\u53d8\u5316/\u56de\u9000\u5230\u6574\u6bb5),\u4ee3\u6b21\u4e0d\u80fd\u4f5c\u5e9f
        pcmTrack = null
        runCatching { audio.close() }
        focus?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        focus = null
        _state.value = nextState
    }

    private suspend fun playPcmChunk(ticket: Long, chunk: TtsAudioPart.Pcm, onStarted: () -> Unit) {
        val first = pcmTrack == null
        val audio = pcmTrack ?: PcmAudioTrack(attributes, chunk.sampleRate, chunk.channels).also { track ->
            pcmTrack = track
            check(requestFocus { change ->
                // \u4ee3\u6b21\u4f5c\u5e9f\u6216\u6362\u4e86\u65b0\u8f68\u9053\u540e,\u65e7\u8f68\u9053\u4e0a\u7684\u7126\u70b9\u56de\u8c03\u4e00\u5f8b\u5ffd\u7565
                if (pcmTrack === track && tickets.owns(ticket)) {
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS -> stop()
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> track.pause()
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> track.setVolume(0.2f)
                        AudioManager.AUDIOFOCUS_GAIN -> {
                            track.setVolume(1f)
                            track.resume()
                        }
                    }
                }
            }) { "audio focus is not available" }
            track.resume()
        }
        check(audio.sampleRate == chunk.sampleRate && audio.channels == chunk.channels) { "PCM format changed during playback" }
        audio.write(chunk.bytes)
        if (first) {
            _state.value = VoicePlayback.Playing
            onStarted()
        }
    }

    private suspend fun prepareFile(
        ticket: Long,
        bytes: ByteArray,
        mime: String,
        onStarted: () -> Unit = {},
        completion: CompletableDeferred<VoicePlayback>? = null,
    ) {
        fun finishSegment(result: VoicePlayback) {
            release(if (completion != null && result == VoicePlayback.Idle) VoicePlayback.Loading else result)
            completion?.complete(result)
        }

        val dir = File(context.cacheDir, "voice")
        val f = File(dir, "tts-${System.nanoTime()}.${extensionOf(mime)}")
        try {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                f.writeBytes(bytes)
            }
            // \u5199\u6587\u4ef6\u671f\u95f4\u6765\u4e86\u65b0\u8bf7\u6c42:\u672c\u6b21\u4ee3\u6b21\u4f5c\u5e9f,\u4e0d\u5efa\u64ad\u653e\u5668\u3001\u4e0d\u78b0\u72b6\u6001(\u6587\u4ef6\u7531 finally \u6e05\u6389)
            if (!tickets.owns(ticket)) return
            file = f
            val mp = MediaPlayer().apply {
                setAudioAttributes(attributes)
                setDataSource(f.absolutePath)
                setOnPreparedListener { prepared ->
                    if (!tickets.owns(ticket) || player !== prepared) return@setOnPreparedListener
                    if (requestFocus(ticket, prepared)) {
                        _state.value = VoicePlayback.Playing
                        onStarted()
                        prepared.start()
                    } else {
                        finishSegment(VoicePlayback.Error("audio focus is not available"))
                    }
                }
                setOnCompletionListener { if (tickets.owns(ticket) && player === it) finishSegment(VoicePlayback.Idle) }
                setOnErrorListener { failed, what, extra ->
                    if (tickets.owns(ticket) && player === failed) finishSegment(VoicePlayback.Error("player error $what/$extra"))
                    true
                }
            }
            player = mp
            mp.prepareAsync()
        } catch (e: CancellationException) {
            if (tickets.owns(ticket)) release(VoicePlayback.Idle)
            throw e
        } catch (e: Exception) {
            // \u4ee3\u6b21\u5df2\u4f5c\u5e9f\u7684\u65e7\u8bf7\u6c42\u51fa\u9519\u65f6\u9759\u9ed8\u6536\u5c3e,\u4e0d\u76d6\u6389\u65b0\u8bf7\u6c42\u7684\u72b6\u6001
            if (tickets.owns(ticket)) finishSegment(VoicePlayback.Error(e.message ?: "cannot play audio"))
        } finally {
            // \u6ca1\u843d\u5730\u7684\u4e34\u65f6\u6587\u4ef6(\u88ab\u65b0\u8bf7\u6c42\u9876\u66ff\u3001\u4e2d\u9014\u53d6\u6d88)\u4e0d\u7559\u76d8\u4e0a
            if (file !== f) f.delete()
        }
    }

    /** \u505c\u4e0b\u6765\u5e76\u91ca\u653e\u3002 */
    fun stop() = finish(VoicePlayback.Idle)

    fun fail(message: String) = finish(VoicePlayback.Error(message))

    private fun requestFocus(ticket: Long, mp: MediaPlayer): Boolean {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change ->
                // \u7126\u70b9\u56de\u8c03\u6302\u5728\u65e7\u64ad\u653e\u5668\u4e0a\u65f6,\u4ee3\u6b21\u548c\u5b9e\u4f8b\u90fd\u5bf9\u4e0d\u4e0a,\u76f4\u63a5\u5ffd\u7565
                if (!tickets.owns(ticket) || player !== mp) return@setOnAudioFocusChangeListener
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (mp.isPlaying) mp.pause()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> mp.setVolume(0.2f, 0.2f)
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        mp.setVolume(1f, 1f)
                        if (!mp.isPlaying) runCatching { mp.start() }
                    }
                }
            }
            .build()
        focus = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun requestFocus(onFocusChange: (Int) -> Unit): Boolean {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { onFocusChange(it) }
            .build()
        focus = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun finish(state: VoicePlayback) {
        val job = pendingPlayback
        pendingPlayback = null
        job?.cancel()
        release(state)
    }

    private fun release(state: VoicePlayback) {
        // \u4f5c\u5e9f\u5f53\u524d\u4ee3\u6b21:prepare \u5728\u8def\u4e0a\u7684\u56de\u8c03\u3001\u65e7\u64ad\u653e\u5668\u4e0a\u7684\u56de\u8c03\u6b64\u540e\u4e00\u5f8b\u4e22\u5f03
        tickets.invalidate()
        val oldPlayer = player
        player = null
        runCatching { oldPlayer?.release() }
        runCatching { pcmTrack?.close() }
        pcmTrack = null
        focus?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        focus = null
        file?.delete()
        file = null
        _state.value = state
    }

    private fun extensionOf(mime: String): String = when (mime.substringAfter('/', "").lowercase()) {
        "mpeg", "mp3" -> "mp3"
        "ogg", "opus" -> "ogg"
        "aac" -> "aac"
        "flac" -> "flac"
        "wav", "x-wav" -> "wav"
        else -> "wav"
    }

    private companion object {
        // \u6bcf\u5757\u6700\u591a 8 KiB\uff0c44.1 kHz \u5355\u58f0\u9053\u5927\u7ea6\u53ef\u9884\u8bfb 2.2 \u79d2\u3002
        const val PCM_LOOKAHEAD_CHUNKS = 24
        const val SEGMENT_PAUSE_MS = 90
    }
}
