package com.orbit.assistant.voicecall

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.orbit.assistant.calls.VolcRealtimeClient
import com.orbit.assistant.voice.PcmRecorder
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * \u901a\u8bdd\u97f3\u9891\u8bbe\u5907\u7684\u5168\u90e8\u62bd\u8c61:\u91c7\u96c6\u3001\u64ad\u653e\u3001\u97f3\u9891\u7126\u70b9\u4e0e\u901a\u8bdd\u6a21\u5f0f\u3002
 * \u7f16\u6392\u5c42\u53ea\u4f9d\u8d56\u672c\u63a5\u53e3,\u6d4b\u8bd5\u7528\u624b\u5199 fake,\u751f\u4ea7\u5b9e\u73b0\u662f [AndroidVoiceCallAudio]\u3002
 */
interface VoiceCallAudio {
    /** \u7cfb\u7edf\u628a\u9ea6\u514b\u98ce\u9759\u97f3(\u88ab\u522b\u7684\u7ec4\u4ef6\u5360\u7528\u7b49)\u65f6\u7f6e true\u3002 */
    val micSilenced: StateFlow<Boolean>

    /** \u91c7\u96c6\u5757\u6d41:16kHz \u5355\u58f0\u9053 PCM16,\u7ea6 20ms \u4e00\u5757;\u91c7\u96c6\u505c\u6b62\u6216\u51fa\u9519\u65f6 channel \u5173\u95ed\u3002 */
    val captureChunks: ReceiveChannel<ShortArray>

    /** \u97f3\u9891\u7126\u70b9\u88ab\u62a2\u65f6\u56de\u8c03(\u4efb\u610f\u7ebf\u7a0b);\u7f16\u6392\u5c42\u636e\u6b64\u7ed3\u675f\u901a\u8bdd\u3002 */
    var onFocusLost: (() -> Unit)?

    /** \u7535\u8bdd\u529f\u80fd\u5fd9(\u901a\u8bdd\u4e2d\u6216\u54cd\u94c3)\u65f6\u4e0d\u5141\u8bb8\u5f00\u59cb\u8bed\u97f3\u901a\u8bdd\u3002 */
    fun isTelephonyBusy(): Boolean

    /** \u8fdb\u5165\u901a\u8bdd\u97f3\u9891\u6a21\u5f0f\u5e76\u7533\u8bf7\u97f3\u9891\u7126\u70b9;\u5931\u8d25\u8fd4\u56de false\u3002 */
    fun requestCallAudio(): Boolean

    /** \u653e\u5f03\u97f3\u9891\u7126\u70b9\u5e76\u6062\u590d\u666e\u901a\u97f3\u9891\u6a21\u5f0f;\u53ef\u91cd\u590d\u8c03\u7528\u3002 */
    fun abandonCallAudio()

    /**
     * \u4ee5\u6307\u5b9a\u97f3\u6e90([android.media.MediaRecorder.AudioSource])\u5f00\u59cb\u91c7\u96c6;\u521d\u59cb\u5316\u5931\u8d25\u8fd4\u56de false,
     * \u662f\u5426\u6362\u97f3\u6e90\u91cd\u8bd5\u7531\u7f16\u6392\u5c42\u51b3\u5b9a(\u56de\u9000\u94fe\u4e0d\u653e\u8fd9\u91cc)\u3002
     */
    fun startCapture(inputSource: Int): Boolean

    /** \u505c\u6b62\u91c7\u96c6\u5e76\u91ca\u653e\u9ea6\u514b\u98ce;\u53ef\u91cd\u590d\u8c03\u7528\u3002 */
    fun stopCapture()

    /** \u5efa\u597d\u5e76\u542f\u52a8 24kHz \u5355\u58f0\u9053 PCM16 \u64ad\u653e\u8f68;\u5931\u8d25\u8fd4\u56de false\u3002 */
    fun startPlayback(): Boolean

    /** \u963b\u585e\u5199\u4e00\u6574\u5757 24kHz \u5355\u58f0\u9053 PCM16;\u8f68\u6b7b\u4e86\u629b [IOException]\u3002 */
    suspend fun writePlayback(pcm: ByteArray, byteCount: Int)

    /** barge-in:pause/flush/play,\u628a\u5df2\u5728\u786c\u4ef6\u7f13\u51b2\u91cc\u7684\u65e7\u97f3\u9891\u7acb\u523b\u4e22\u6389\u3002 */
    fun interruptPlayback()

    /** \u505c\u6b62\u5e76\u91ca\u653e\u64ad\u653e\u8f68;\u53ef\u91cd\u590d\u8c03\u7528\u3002 */
    fun stopPlayback()
}

/** \u751f\u4ea7\u5b9e\u73b0:AudioRecord(\u7ecf [PcmRecorder])\u3001AudioTrack \u4e0e AudioManager \u7684\u76f4\u63a5\u5c01\u88c5,\u65e0\u4efb\u4f55\u7b56\u7565\u3002 */
@SuppressLint("MissingPermission") // RECORD_AUDIO \u7531\u901a\u8bdd\u9762\u677f\u5728\u542f\u52a8\u4f1a\u8bdd\u524d\u8bf7\u6c42
class AndroidVoiceCallAudio(context: Context) : VoiceCallAudio {
    private val manager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val _micSilenced = MutableStateFlow(false)
    override val micSilenced: StateFlow<Boolean> = _micSilenced
    private val noCapture = Channel<ShortArray>(Channel.RENDEZVOUS).also { it.close() }
    override val captureChunks: ReceiveChannel<ShortArray>
        get() = recorder?.chunks ?: noCapture
    @Volatile override var onFocusLost: (() -> Unit)? = null

    private var recorder: PcmRecorder? = null
    private var track: AudioTrack? = null
    private var focusRequest: AudioFocusRequest? = null
    private val silencedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var silencedJob: Job? = null

    override fun isTelephonyBusy(): Boolean {
        val mode = manager.mode
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_RINGTONE
    }

    override fun requestCallAudio(): Boolean {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    onFocusLost?.invoke()
                }
            }
            .build()
        if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focusRequest = request
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        return true
    }

    override fun abandonCallAudio() {
        focusRequest?.let { manager.abandonAudioFocusRequest(it) }
        focusRequest = null
        manager.mode = AudioManager.MODE_NORMAL
    }

    override fun startCapture(inputSource: Int): Boolean {
        val next = PcmRecorder(streaming = true, unbounded = true, inputSource = inputSource, chunkMs = 20)
        if (!next.start()) return false
        recorder = next
        _micSilenced.value = false
        silencedJob = silencedScope.launch { next.silenced.collect { _micSilenced.value = it } }
        return true
    }

    override fun stopCapture() {
        silencedJob?.cancel()
        silencedJob = null
        recorder?.cancel()
        recorder = null
        _micSilenced.value = false
    }

    override fun startPlayback(): Boolean {
        val minBuffer = AudioTrack.getMinBufferSize(
            VolcRealtimeClient.OUTPUT_SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) return false
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(VolcRealtimeClient.OUTPUT_SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val next = try {
            AudioTrack(attributes, format, maxOf(minBuffer, WRITE_BUFFER_BYTES), AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE)
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (next.state != AudioTrack.STATE_INITIALIZED) {
            next.release()
            return false
        }
        return try {
            next.play()
            track = next
            true
        } catch (_: IllegalStateException) {
            next.release()
            false
        }
    }

    override suspend fun writePlayback(pcm: ByteArray, byteCount: Int) {
        val output = track ?: throw IOException("Voice call playback is not started")
        var written = 0
        while (written < byteCount) {
            currentCoroutineContext().ensureActive()
            when (val n = output.write(pcm, written, byteCount - written, AudioTrack.WRITE_NON_BLOCKING)) {
                0 -> delay(2)
                in 1..Int.MAX_VALUE -> written += n
                else -> throw IOException("Voice call playback write failed ($n)")
            }
        }
    }

    override fun interruptPlayback() {
        val output = track ?: return
        try {
            output.pause()
        } catch (_: IllegalStateException) {
            return
        }
        output.flush()
        try {
            output.play()
        } catch (_: IllegalStateException) {
            // \u4e0b\u4e00\u6b21 writePlayback \u4f1a\u4ee5\u8f68\u72b6\u6001\u9519\u8bef\u5931\u8d25,\u7531\u7f16\u6392\u5c42\u5f52\u7c7b\u4e3a\u64ad\u653e\u9519\u8bef
        }
    }

    override fun stopPlayback() {
        track?.let { output ->
            try {
                output.pause()
                output.flush()
            } catch (_: IllegalStateException) {
            }
            output.release()
        }
        track = null
    }

    private companion object {
        const val WRITE_BUFFER_BYTES = VolcRealtimeClient.OUTPUT_SAMPLE_RATE * 2 / 25 // 40ms
    }
}
