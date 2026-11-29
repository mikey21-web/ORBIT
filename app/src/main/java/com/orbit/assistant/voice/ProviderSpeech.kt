package com.orbit.assistant.voice

import com.orbit.assistant.core.model.ModelError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** \u5f55\u97f3\u5668\u7684\u6700\u5c0f\u63a5\u53e3:[PcmRecorder] \u5b9e\u73b0\u5b83,\u6d4b\u8bd5\u6362\u6210\u5047\u7684\u3002 */
interface Recorder {
    val level: StateFlow<Float>
    fun start(): Boolean
    fun stop(): ShortArray
    fun cancel()
}

/**
 * \u670d\u52a1\u5546\u90a3\u6761\u8def:\u6309\u7740\u65f6\u5f55\u97f3\u3001\u53ea\u53d1 [SpeechEvent.Level];\u677e\u5f00\u540e\u53d1 [SpeechEvent.Converting],
 * \u628a\u6574\u6bb5\u5f55\u97f3\u4ea4\u7ed9 [transcribe](WAV \u8fdb\u3001\u6587\u5b57\u51fa,\u5931\u8d25\u629b [ModelError]),\u7ed9\u51fa Final \u6216 Failed(Provider)\u3002
 * \u6784\u9020\u65f6\u5c31\u5f00\u59cb\u5f55;\u5f55\u97f3\u4e0d\u8db3 [MIN_MS] \u5f53\u6ca1\u542c\u6e05,\u4e0d\u53bb\u8c03\u670d\u52a1\u5546\u3002
 * \u8f6c\u5199\u6700\u591a\u7b49 [timeoutMs](\u9ed8\u8ba4 [TRANSCRIBE_TIMEOUT_MS]),\u8d85\u65f6\u5f53\u7f51\u7edc\u4e0d\u901a\u7ed9 Failed(Network),\u754c\u9762\u4e0d\u4f1a\u4e00\u76f4\u8f6c\u5708\u3002
 */
class ProviderSpeech(
    private val recorder: Recorder,
    private val transcribe: suspend (wav: ByteArray) -> String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val timeoutMs: Long = TRANSCRIBE_TIMEOUT_MS,
) : SpeechSession {
    private val out = SessionEvents()
    override val events: Flow<SpeechEvent> = out.flow
    override val live = false

    private var levels: Job? = null
    private var work: Job? = null
    private var released = false

    init {
        if (!recorder.start()) {
            out.finish(SpeechEvent.Failed(SpeechFailure.MicUnavailable))
        } else {
            levels = scope.launch { recorder.level.collect { out.send(SpeechEvent.Level(it)) } }
        }
    }

    @Synchronized
    override fun release() {
        if (released || out.finished || out.cancelled) return
        released = true
        levels?.cancel()
        // stop \u4f1a\u7b49\u8bfb\u5faa\u73af\u9000\u51fa(\u77ed\u6682\u963b\u585e),\u653e\u5230\u540e\u53f0\u7ebf\u7a0b,\u522b\u5361\u4f4f\u4e3b\u7ebf\u7a0b
        work = scope.launch {
            val pcm = recorder.stop()
            if (pcm.size < Wav.RATE * MIN_MS / 1000) {
                out.finish(SpeechEvent.Final(""))
                return@launch
            }
            out.send(SpeechEvent.Converting)
            val wav = Wav.encode(pcm)
            // \u8fde\u63a5\u4e00\u76f4\u4e0d\u56de(\u5ba2\u6237\u7aef\u53ea\u6709\u5f88\u957f\u7684\u8bfb\u8d85\u65f6\u3001\u6ca1\u6709\u6574\u4f53\u8d85\u65f6):\u5230\u70b9\u5c31\u4e0d\u7b49\u4e86\u3002
            // \u51fa\u9519\u5728\u8d85\u65f6\u5757\u91cc\u9762\u5c31\u63a5\u4f4f,\u539f\u6837\u7684\u9519\u8bef\u4ea4\u51fa\u53bb(\u4e0d\u8de8\u534f\u7a0b\u8fb9\u754c,\u4e0d\u4f1a\u88ab\u6362\u6210\u62f7\u8d1d)
            val result = withTimeoutOrNull(timeoutMs) {
                try {
                    SpeechEvent.Final(transcribe(wav))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ModelError) {
                    SpeechEvent.Failed(SpeechFailure.Provider(e))
                } catch (e: Exception) {
                    SpeechEvent.Failed(SpeechFailure.Provider(ModelError.BadResponse(e.message.orEmpty(), e)))
                }
            } ?: SpeechEvent.Failed(SpeechFailure.Network)
            out.finish(result)
        }
    }

    @Synchronized
    override fun cancel() {
        if (!out.cancel()) return
        levels?.cancel()
        work?.cancel()
        recorder.cancel()
    }

    companion object {
        /** \u6bd4\u8fd9\u77ed\u7684\u5f55\u97f3\u591a\u534a\u662f\u8bef\u89e6,\u76f4\u63a5\u5f53\u6ca1\u542c\u6e05\u3002 */
        const val MIN_MS = 500

        /** \u677e\u5f00\u540e\u7b49\u670d\u52a1\u5546\u8f6c\u5199\u7684\u4e0a\u9650;\u4e00\u6bb5\u6700\u591a 60 \u79d2\u7684\u5f55\u97f3,\u6b63\u5e38\u51e0\u79d2\u5185\u8f6c\u597d\u3002 */
        const val TRANSCRIBE_TIMEOUT_MS = 30_000L
    }
}
