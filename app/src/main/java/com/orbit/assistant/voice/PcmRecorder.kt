package com.orbit.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.IOException
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

/**
 * \u5f55 16k \u5355\u58f0\u9053 16 \u4f4d PCM\u3002start \u540e\u6bcf\u7ea6 [chunkMs] \u6beb\u79d2\u66f4\u65b0\u4e00\u6b21 [level](0..1,\u6309\u6bcf\u5757 RMS \u5f52\u4e00\u5316),
 * \u6bcf\u5757\u8bfb\u4e00\u6b21 [android.media.AudioRecordingConfiguration.isClientSilenced] \u66f4\u65b0 [silenced](\u7cfb\u7edf\u628a\u9ea6\u514b\u98ce\u9759\u97f3\u7f6e true,\u6bd4\u5982\u522b\u7684\u7ec4\u4ef6\u5360\u7528\u65f6);
 * stop \u8fd4\u56de\u5230\u76ee\u524d\u4e3a\u6b62\u7684\u5168\u90e8 PCM;\u5f55\u6ee1 [maxMs] \u81ea\u52a8\u505c\u6b62,\u4e4b\u540e\u518d stop \u4ecd\u8fd4\u56de\u5df2\u5f55\u7684\u5185\u5bb9\u3002
 * \u5f55\u97f3\u6743\u9650\u7531\u8c03\u7528\u65b9\u5148\u68c0\u67e5,\u8fd9\u91cc\u62ff\u4e0d\u5230\u9ea6\u514b\u98ce\u5c31\u8fd4\u56de false\u3002stop \u4f1a\u77ed\u6682\u963b\u585e(\u7b49\u8bfb\u5faa\u73af\u9000\u51fa),\u522b\u5728\u4e3b\u7ebf\u7a0b\u8c03\u3002
 */
class PcmRecorder(
    private val maxMs: Int = 60_000,
    private val streaming: Boolean = false,
    /** \u6d41\u5f0f\u65f6\u4e0d\u7559\u6574\u6bb5\u5f55\u97f3\u3001\u5f55\u591a\u4e45\u90fd\u884c(\u4e0d\u9884\u7559 [maxMs] \u7684\u7f13\u51b2,\u4e5f\u4e0d\u5230\u70b9\u81ea\u505c);[stop] \u8fd4\u56de\u7a7a\u3002\u7528\u4e8e\u4e0d\u5c01\u9876\u7684\u4f1a\u8bdd\u3002 */
    private val unbounded: Boolean = false,
    internal val inputSource: Int = MediaRecorder.AudioSource.MIC,
    chunkMs: Int = 50,
) : StreamingRecorder {
    internal val chunkSamples: Int = Wav.RATE * chunkMs / 1000
    // At most five seconds while a connection is opening. Never silently drop a sample.
    private val audio = Channel<ShortArray>(100)
    override val chunks: ReceiveChannel<ShortArray> = audio
    private val _level = MutableStateFlow(0f)
    override val level: StateFlow<Float> = _level
    private val _silenced = MutableStateFlow(false)
    val silenced: StateFlow<Boolean> = _silenced

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var record: AudioRecord? = null
    private var job: Job? = null
    private var pcm = ShortArray(0)
    private var size = 0

    @SuppressLint("MissingPermission") // \u6743\u9650\u7531\u8c03\u7528\u65b9\u5728 start \u4e4b\u524d\u68c0\u67e5
    override fun start(): Boolean {
        synchronized(lock) {
            if (record != null) return false
            val minBuf = AudioRecord.getMinBufferSize(Wav.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) return false
            val chunk = chunkSamples
            val rec = try {
                AudioRecord(
                    inputSource, Wav.RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf, chunk * 2 * 4),
                )
            } catch (_: SecurityException) {
                return false
            } catch (_: IllegalArgumentException) {
                return false
            }
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }
            try {
                rec.startRecording()
            } catch (_: IllegalStateException) {
                rec.release()
                return false
            }
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                rec.release()
                return false
            }
            pcm = ShortArray(if (unbounded && streaming) 0 else Wav.RATE * maxMs / 1000)
            size = 0
            _level.value = 0f
            record = rec
            job = scope.launch { readLoop(rec, chunk) }
            return true
        }
    }

    private fun readLoop(rec: AudioRecord, chunk: Int) {
        val buf = ShortArray(chunk)
        while (scope.isActive) {
            val n = rec.read(buf, 0, chunk)
            if (n <= 0) {
                synchronized(lock) {
                    if (streaming && record === rec) audio.close(IOException("Audio capture failed"))
                }
                break // \u8bfb\u5931\u8d25\u6216\u5df2\u88ab\u505c\u6389
            }
            var sum = 0.0
            for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
            val lvl = (sqrt(sum / n) / 8000.0).coerceIn(0.0, 1.0).toFloat()
            val full = synchronized(lock) {
                if (record !== rec) return // \u5df2\u88ab stop/cancel
                // \u5728\u9501\u91cc\u3001\u786e\u8ba4\u8fd8\u6ca1\u88ab\u505c\u6389\u4e4b\u540e\u624d\u5199,\u514d\u5f97 cancel \u521a\u5f52\u96f6\u53c8\u88ab\u8fd9\u4e00\u5757\u7684\u97f3\u91cf\u76d6\u56de\u53bb
                _level.value = lvl
                // API 29 \u8d77;\u914d\u7f6e\u5076\u5c14\u53d6\u4e0d\u5230\u65f6\u4fdd\u7559\u4e0a\u6b21\u7684\u503c
                rec.activeRecordingConfiguration?.let { _silenced.value = it.isClientSilenced }
                val take = if (unbounded && streaming) n else minOf(n, pcm.size - size)
                if (!(unbounded && streaming)) {
                    System.arraycopy(buf, 0, pcm, size, take)
                    size += take
                }
                if (streaming && audio.trySend(buf.copyOf(take)).isFailure) {
                    audio.close(IOException("Audio stream buffer exceeded"))
                    return@synchronized true
                }
                !(unbounded && streaming) && size >= pcm.size
            }
            if (full) break
        }
        // \u5f55\u6ee1\u81ea\u52a8\u505c:\u91ca\u653e\u9ea6\u514b\u98ce,\u5df2\u5f55\u5185\u5bb9\u7559\u7ed9\u4e4b\u540e\u7684 stop \u53d6
        synchronized(lock) {
            if (record === rec) {
                release(rec)
                record = null
                _level.value = 0f // \u4e0d\u5f55\u4e86,\u6ce2\u5f62\u522b\u505c\u5728\u6700\u540e\u4e00\u5757\u7684\u97f3\u91cf\u4e0a
            }
        }
        if (streaming) audio.close()
    }

    /** \u505c\u6b62\u5e76\u8fd4\u56de\u5230\u76ee\u524d\u4e3a\u6b62\u5f55\u5230\u7684\u5168\u90e8 PCM;\u6ca1\u5728\u5f55(\u542b\u5df2\u81ea\u52a8\u505c\u6b62)\u4e5f\u5b89\u5168\u3002 */
    override fun stop(): ShortArray {
        val (rec, j) = synchronized(lock) {
            val r = record
            record = null
            if (r != null) release(r)
            r to job.also { job = null }
        }
        // \u7b49\u8bfb\u5faa\u73af\u9000\u51fa,\u4fdd\u8bc1\u4e4b\u540e\u53d6\u5230\u7684 PCM \u4e0d\u518d\u53d8
        if (rec != null) runBlocking { j?.join() }
        if (streaming) audio.close()
        return synchronized(lock) {
            val out = pcm.copyOf(size)
            pcm = ShortArray(0)
            size = 0
            _level.value = 0f
            out
        }
    }

    /** \u653e\u5f03\u8fd9\u6b21\u5f55\u97f3,\u4e22\u6389\u5df2\u5f55\u5185\u5bb9;\u53ef\u91cd\u590d\u8c03\u7528\u3002 */
    override fun cancel() {
        synchronized(lock) {
            record?.let { release(it) }
            record = null
            job?.cancel()
            job = null
            pcm = ShortArray(0)
            size = 0
            _level.value = 0f
            audio.cancel()
        }
    }

    private fun release(rec: AudioRecord) {
        try { rec.stop() } catch (_: IllegalStateException) {}
        rec.release()
    }
}
