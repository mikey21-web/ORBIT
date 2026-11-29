package com.orbit.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale

/** \u6309\u540d\u5b57\u8bbe\u97f3\u8272\u7684\u7ed3\u679c:\u7528\u4e0a\u4e86\u3001\u8fd9\u4e2a\u5f15\u64ce\u6ca1\u6709\u8fd9\u4e2a\u97f3\u8272(\u6216\u97f3\u8272\u6570\u636e\u6ca1\u88c5)\u3001\u5f15\u64ce\u51fa\u9519\u3002 */
enum class SystemVoiceResult { Applied, NotOffered, Failed }

/**
 * \u7cfb\u7edf [TextToSpeech] \u7684\u4e00\u6b21\u6027\u95e8\u9762\u3002\u6bcf\u4e2a\u5408\u6210\u64cd\u4f5c\u65b0\u5efa\u4e00\u4e2a\u5f15\u64ce\u3001\u7528\u5b8c\u5373 [shutdown]\uff0c
 * \u6240\u4ee5\u8fd9\u91cc\u628a\u5f15\u64ce\u505a\u6210\u53ef\u6ce8\u5165\u7684\u63a5\u53e3:JVM \u6d4b\u8bd5\u7528\u4e00\u4e2a\u5047\u5f15\u64ce\u9a71\u52a8\u5408\u6210\u72b6\u6001\u673a,\u771f\u673a\u624d\u78b0 [TextToSpeech]\u3002
 * \u63a5\u53e3\u53ea\u7528 JVM \u7c7b\u578b(Locale/File/\u51fd\u6570),\u56de\u8c03\u662f\u666e\u901a\u7684 lambda,\u4e0d\u5728\u63a5\u53e3\u91cc\u51fa\u73b0 Android \u76d1\u542c\u5668\u3002
 */
interface SystemTtsEngine {
    /** \u5f02\u6b65\u521d\u59cb\u5316;\u5b8c\u6210\u540e\u56de\u8c03\u4e00\u6b21 [onInit](TextToSpeech.SUCCESS \u6216 TextToSpeech.ERROR)\u3002 */
    fun init(onInit: (status: Int) -> Unit)

    /** \u8fd4\u56de TextToSpeech.LANG_AVAILABLE / LANG_MISSING_DATA / LANG_NOT_SUPPORTED\u3002 */
    fun setLanguage(locale: Locale): Int

    fun setSpeechRate(rate: Float): Int

    /** \u6309 [android.speech.tts.Voice.getName] \u8bbe\u97f3\u8272\u3002 */
    fun setVoice(voiceName: String): SystemVoiceResult

    /** \u6ce8\u518c\u5408\u6210\u8fdb\u5ea6\u56de\u8c03;[onError] \u53ea\u5e26 utteranceId,\u9519\u8bef\u7801\u7531\u771f\u5b9e\u5f15\u64ce\u81ea\u884c\u5f52\u4e00\u3002 */
    fun setOnUtteranceProgressListener(onDone: (utteranceId: String) -> Unit, onError: (utteranceId: String) -> Unit)

    /** \u5408\u6210\u5230 [file];\u8fd4\u56de TextToSpeech.SUCCESS \u6216 TextToSpeech.ERROR\u3002 */
    fun synthesizeToFile(text: String, file: File, utteranceId: String): Int

    fun stop()

    fun shutdown()
}

/**
 * \u771f\u5b9e\u5b9e\u73b0:\u6bcf\u4e2a\u5b9e\u4f8b\u6301\u6709\u81ea\u5df1\u7684 [TextToSpeech],\u8c03\u7528\u65b9\u4fdd\u8bc1\u4e00\u6b21\u5408\u6210\u7528\u5b8c\u5373\u5173\u3002
 * [enginePackage] \u4e3a\u7a7a\u7528\u624b\u673a\u7684\u9ed8\u8ba4\u5f15\u64ce;\u6307\u5b9a\u7684\u5f15\u64ce\u6ca1\u88c5\u65f6 [TextToSpeech] \u81ea\u5df1\u4f1a\u8fde\u9ed8\u8ba4\u5f15\u64ce,
 * \u8fde\u4e0a\u4e86\u5374\u521d\u59cb\u5316\u5931\u8d25\u65f6\u8fd9\u91cc\u518d\u9000\u56de\u9ed8\u8ba4\u5f15\u64ce\u8bd5\u4e00\u6b21\u3002
 */
class AndroidSystemTtsEngine(
    context: Context,
    private val enginePackage: String? = null,
) : SystemTtsEngine {
    private val context = context.applicationContext
    private var tts: TextToSpeech? = null

    override fun init(onInit: (status: Int) -> Unit) {
        val engine = enginePackage?.takeIf { it.isNotBlank() }
        if (engine == null) {
            tts = TextToSpeech(context) { status -> onInit(status) }
            return
        }
        tts = TextToSpeech(context, { status ->
            if (status == TextToSpeech.SUCCESS) {
                onInit(status)
            } else {
                runCatching { tts?.shutdown() }
                tts = TextToSpeech(context) { fallback -> onInit(fallback) }
            }
        }, engine)
    }

    override fun setLanguage(locale: Locale): Int = tts?.setLanguage(locale) ?: TextToSpeech.ERROR

    override fun setVoice(voiceName: String): SystemVoiceResult {
        val t = tts ?: return SystemVoiceResult.Failed
        return try {
            val voice = t.voices?.firstOrNull { it.name == voiceName && !it.notInstalled() }
                ?: return SystemVoiceResult.NotOffered
            if (t.setVoice(voice) == TextToSpeech.SUCCESS) SystemVoiceResult.Applied else SystemVoiceResult.Failed
        } catch (e: RuntimeException) {
            // \u5f15\u64ce\u8fdb\u7a0b\u6b7b\u6389\u65f6 getVoices/setVoice \u53ef\u80fd\u76f4\u63a5\u629b
            SystemVoiceResult.Failed
        }
    }

    override fun setSpeechRate(rate: Float): Int = tts?.setSpeechRate(rate) ?: TextToSpeech.ERROR

    override fun setOnUtteranceProgressListener(onDone: (String) -> Unit, onError: (String) -> Unit) {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) = onDone(utteranceId)
            override fun onError(utteranceId: String) = onError(utteranceId)
            override fun onError(utteranceId: String, errorCode: Int) = onError(utteranceId)
        })
    }

    override fun synthesizeToFile(text: String, file: File, utteranceId: String): Int =
        tts?.synthesizeToFile(text, null, file, utteranceId) ?: TextToSpeech.ERROR

    override fun stop() {
        runCatching { tts?.stop() }
    }

    override fun shutdown() {
        runCatching { tts?.shutdown() }
        tts = null
    }
}

/** \u5f15\u64ce\u8bf4\u8fd9\u4e2a\u97f3\u8272\u7684\u6570\u636e\u8fd8\u6ca1\u4e0b\u8f7d\u5230\u624b\u673a\u4e0a\u3002 */
internal fun android.speech.tts.Voice.notInstalled(): Boolean =
    features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true
