package com.orbit.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsModel
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.core.model.TtsResponse
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.voice.model.VoiceErrorCategory
import com.orbit.assistant.voice.model.VoiceModelError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale

/**
 * \u7528\u7cfb\u7edf [TextToSpeech] \u5408\u6210\u5b8c\u6574 WAV \u7684\u975e\u6d41\u5f0f\u58f0\u97f3\u6a21\u578b\u3002\u6bcf\u6b21\u5408\u6210\u65b0\u5efa\u4e00\u4e2a\u5f15\u64ce\u3001\u521d\u59cb\u5316\u540e\u5408\u6210\u5230\u4e34\u65f6\u6587\u4ef6\u3001
 * \u7b49 [SystemTtsEngine.setOnUtteranceProgressListener] \u7684\u5b8c\u6210\u56de\u8c03\u518d\u8bfb\u51fa\u5b57\u8282,\u5b8c\u6210\u3001\u51fa\u9519\u6216\u53d6\u6d88\u90fd\u4e00\u5b9a stop/shutdown\u3002
 * \u4ea4\u56de [TtsResponse] \u540e\u7531\u73b0\u6709 [VoicePlayer] \u64ad\u653e,\u4e0d\u53e6\u5f00\u64ad\u653e\u8def\u5f84\u6216\u540e\u53f0\u670d\u52a1\u3002\u521d\u59cb\u5316\u548c\u5408\u6210\u5404\u6709\u4e0a\u9650,
 * \u5f15\u64ce\u4e0d\u54cd\u5e94\u6216\u4e2d\u9014\u6b7b\u6389\u65f6\u6309\u8d85\u65f6\u5931\u8d25\u3002\u7528\u54ea\u4e2a\u5f15\u64ce\u7531 [engineFactory] \u51b3\u5b9a(\u9002\u914d\u5668\u6309\u76ee\u5f55\u91cc\u7684 [com.orbit.assistant.voice.model.TtsBinding.engine] \u5efa)\u3002
 */
class SystemTtsModel(
    private val context: Context,
    private val engineFactory: (Context) -> SystemTtsEngine,
    private val resolvedLanguage: () -> AppLanguage,
    private val outputDir: () -> File,
    private val maxChars: Int = TtsCapabilities().maxChars,
    private val initTimeoutMs: Long = INIT_TIMEOUT_MS,
    private val synthesisTimeoutMs: Long = SYNTHESIS_TIMEOUT_MS,
) : TtsModel {
    override val name: String = "system-tts"
    override val capabilities: TtsCapabilities = TtsCapabilities(voices = null, maxChars = maxChars, formats = setOf("wav"))

    override suspend fun synthesize(request: TtsRequest): TtsResponse {
        val engine = engineFactory(context)
        return try {
            val ready = CompletableDeferred<Int>()
            engine.init { ready.complete(it) }
            // \u5f15\u64ce\u6ca1\u54cd\u5e94(\u8fdb\u7a0b\u8d77\u4e0d\u6765\u3001\u88ab\u6740)\u65f6\u4e0d\u4e00\u76f4\u7b49
            val status = withTimeoutOrNull(initTimeoutMs) { ready.await() }
                ?: throw VoiceModelError.Protocol(
                    VoiceErrorCategory.TIMEOUT, "System text-to-speech engine did not respond",
                )
            if (status != TextToSpeech.SUCCESS) {
                throw VoiceModelError.Protocol(
                    VoiceErrorCategory.SYSTEM_UNAVAILABLE, "System text-to-speech engine is unavailable",
                )
            }

            // \u7528\u6237\u9009\u7684\u97f3\u8272\u81ea\u5e26\u8bed\u8a00,\u7528\u4e0a\u4e86\u5c31\u4e0d\u518d\u6309\u754c\u9762\u8bed\u8a00\u6311;\u8fd9\u4e2a\u5f15\u64ce\u6ca1\u6709\u5b83(\u6362\u8fc7\u5f15\u64ce\u3001\u65e7\u8bbe\u7f6e\u7559\u4e0b\u7684\u522b\u5bb6\u97f3\u8272\u540d\u3001
            // \u97f3\u8272\u6570\u636e\u88ab\u5220)\u65f6\u6309\u754c\u9762\u8bed\u8a00\u7528\u5f15\u64ce\u9ed8\u8ba4\u7684\u97f3\u8272
            val voiceName = request.voice?.trim().orEmpty()
            val voiceApplied = voiceName.isNotEmpty() && when (engine.setVoice(voiceName)) {
                SystemVoiceResult.Applied -> true
                SystemVoiceResult.NotOffered -> false
                SystemVoiceResult.Failed -> throw VoiceModelError.Protocol(
                    VoiceErrorCategory.SYSTEM_UNAVAILABLE, "System text-to-speech could not use the selected voice",
                )
            }
            if (!voiceApplied) {
                val locale = resolvedLanguage().speechTag?.let(Locale::forLanguageTag) ?: Locale.getDefault()
                when (engine.setLanguage(locale)) {
                    TextToSpeech.LANG_MISSING_DATA -> throw VoiceModelError.Protocol(
                        VoiceErrorCategory.SYSTEM_UNAVAILABLE, "System text-to-speech language data is missing",
                    )
                    TextToSpeech.LANG_NOT_SUPPORTED -> throw VoiceModelError.Protocol(
                        VoiceErrorCategory.SYSTEM_UNAVAILABLE, "System text-to-speech does not support this language",
                    )
                }
            }
            engine.setSpeechRate(request.speed ?: 1f)

            val dir = outputDir()
            dir.mkdirs()
            val file = File(dir, "orbit-tts-${System.nanoTime()}.wav")
            val utteranceId = "orbit-tts-${System.nanoTime()}"

            try {
                val complete = CompletableDeferred<Unit>()
                engine.setOnUtteranceProgressListener(
                    onDone = { complete.complete(Unit) },
                    onError = {
                        complete.completeExceptionally(
                            VoiceModelError.Protocol(
                                VoiceErrorCategory.SYSTEM_UNAVAILABLE, "System text-to-speech synthesis failed",
                            ),
                        )
                    },
                )
                if (engine.synthesizeToFile(request.text, file, utteranceId) != TextToSpeech.SUCCESS) {
                    throw VoiceModelError.Protocol(
                        VoiceErrorCategory.SYSTEM_UNAVAILABLE, "System text-to-speech synthesis failed",
                    )
                }
                // \u5408\u6210\u4e2d\u9014\u5f15\u64ce\u6b7b\u6389\u65f6\u8fdb\u5ea6\u56de\u8c03\u4e0d\u4f1a\u518d\u6765
                withTimeoutOrNull(synthesisTimeoutMs) { complete.await() }
                    ?: throw VoiceModelError.Protocol(
                        VoiceErrorCategory.TIMEOUT, "System text-to-speech engine stopped responding",
                    )

                val bytes = runCatching { file.readBytes() }.getOrDefault(ByteArray(0))
                if (bytes.isEmpty()) {
                    throw VoiceModelError.Protocol(
                        VoiceErrorCategory.PROTOCOL_ERROR, "System text-to-speech produced no audio",
                    )
                }
                TtsResponse(bytes, "audio/wav")
            } finally {
                runCatching { file.delete() }
            }
        } finally {
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }
    }

    companion object {
        const val INIT_TIMEOUT_MS = 10_000L
        const val SYNTHESIS_TIMEOUT_MS = 60_000L
    }
}
