package com.orbit.assistant.settings

import android.content.Context
import android.content.SharedPreferences
import com.orbit.assistant.core.model.TtsCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** \u58f0\u97f3\u670d\u52a1\u7684\u63a5\u53e3\u5f62\u6001\u3002\u5b58\u540d\u5b57\uff0c\u53ea\u80fd\u5f80\u540e\u52a0\u3001\u4e0d\u80fd\u6539\u540d\u6216\u5220\u3002 */
enum class TtsProtocol(val wire: String) {
    /** OpenAI Speech:POST /audio/speech\u3002 */
    OpenAiSpeech("openai-speech"),

    /** Gemini TTS:generateContent + responseModalities AUDIO\u3002 */
    GeminiTts("gemini-tts"),

    /** \u5185\u7f6e Android \u7cfb\u7edf\u8bed\u97f3\u5408\u6210;\u53ea\u7528\u4e8e\u76ee\u5f55\u80fd\u529b\u63d0\u793a,\u65e7\u7248\u9009\u62e9\u4ece\u4e0d\u843d\u6210\u5b83\u3002 */
    AndroidSystem("android-system");

    companion object {
        fun of(wire: String?): TtsProtocol? = entries.firstOrNull { it.wire == wire }
    }
}

internal fun normalizeVoiceSpeed(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0.25f, 4f) else 1f

/** \u7528\u6237\u9009\u7684\u58f0\u97f3\u3001\u6a21\u578b\u548c\u63a5\u53e3\uff1bKey \u4ecd\u7531 [ProviderStore] \u6309\u670d\u52a1\u5546\u4fdd\u5b58\u3002 */
data class VoiceChoice(
    val providerId: String,
    val model: String,
    val protocol: TtsProtocol,
    val voice: String = "",
    val speed: Float = 1.0f,
    val streaming: Boolean = false,
)

/**
 * \u58f0\u97f3\u8bbe\u7f6e\u3002\u9ed8\u8ba4\u5141\u8bb8\u6717\u8bfb\uff08\u7528\u6237\u70b9\u6309\u94ae\u624d\u4f1a\u5408\u6210\uff09\uff0c\u4f46\u4e0d\u81ea\u52a8\u6717\u8bfb\u3001\u4e0d\u7ed9 speak \u5de5\u5177\uff1a
 * [enabled] \u662f\u603b\u5f00\u5173\uff1b[autoRead] \u6253\u5f00\u540e\u5b8c\u6210\u7684\u56de\u7b54\u81ea\u52a8\u8bfb\uff1b[speakTool] \u6253\u5f00\u540e\u6a21\u578b\u53ef\u4ee5\u4e3b\u52a8\u8bf4\u4e00\u53e5\uff1b
 * [maxCharsPerSpeak] \u662f\u5355\u6b21\u6717\u8bfb\u7684\u5b57\u6570\u4e0a\u9650\uff0c\u9632\u6b62\u8bef\u8bfb\u6574\u7bc7\u957f\u6587\u70e7\u94b1\u3002
 */
data class VoiceSettingsState(
    val enabled: Boolean = true,
    val choice: VoiceChoice? = null,
    /** \u8fc1\u79fb\u540e\u7684\u97f3\u8272/\u8bed\u901f/\u6d41\u5f0f\u4f7f\u7528\u504f\u597d;\u6a21\u578b\u9009\u62e9\u5728\u76ee\u5f55\u91cc,\u8fd9\u91cc\u53ea\u7559\u4f7f\u7528\u504f\u597d\u3002 */
    val voice: String = "",
    val speed: Float = 1.0f,
    val streaming: Boolean = false,
    val autoRead: Boolean = false,
    val speakTool: Boolean = false,
    /** \u5141\u8bb8\u628a\u751f\u6210\u7684\u97f3\u9891\u5b58\u8fdb\u624b\u673a\u97f3\u4e50\u5e93;\u9ed8\u8ba4\u5173\u3002 */
    val saveEnabled: Boolean = false,
    /** \u6bcf\u6b21\u4fdd\u5b58\u524d\u662f\u5426\u95ee\u7528\u6237;\u9ed8\u8ba4\u95ee\u3002 */
    val askBeforeSave: Boolean = true,
    val maxCharsPerSpeak: Int = DEFAULT_MAX_CHARS,
) {
    companion object {
        const val DEFAULT_MAX_CHARS = 2000
        const val MAX_CHARS_LIMIT = 20_000
    }
}

class VoiceSettings(private val prefs: SharedPreferences) {
    interface Owner {
        val voiceSettings: VoiceSettings
    }

    private val _state = MutableStateFlow(read())
    val state: StateFlow<VoiceSettingsState> = _state.asStateFlow()

    /** Usage preferences remain in this store; migration reads but never rewrites them. */
    internal fun legacySnapshot(): VoiceSettingsState = state.value

    /** \u65e7\u7248\u5728\u58f0\u97f3\u9875\u76f4\u63a5\u586b\u5199\u6a21\u578b\u3002\u9996\u6b21\u5347\u7ea7\u65f6\u4fdd\u7559\u8fd9\u4e2a\u9009\u62e9\u53ca\u5176\u97f3\u8272\u548c\u534f\u8bae;\u9009\u62e9\u7ecf\u7edf\u4e00\u76ee\u5f55\u8fc1\u79fb,\u8fd9\u91cc\u4e0d\u518d\u6309\u6807\u8bb0\u8fc7\u6ee4\u3002 */
    internal fun reconcileTtsChoice(store: ProviderStore) {
        val choice = state.value.choice
        if (!prefs.getBoolean(KEY_TTS_ROLE_MIGRATED, false)) {
            if (choice != null && store.provider(choice.providerId) != null) {
                val model = choice.model.trim()
                if (model != choice.model) setChoice(choice.copy(model = model))
            }
            prefs.edit().putBoolean(KEY_TTS_ROLE_MIGRATED, true).apply()
        }
    }

    fun setEnabled(on: Boolean) = update { copy(enabled = on) }

    fun setChoice(choice: VoiceChoice?) = update {
        val normalized = choice?.copy(
            speed = normalizeVoiceSpeed(choice.speed),
            streaming = choice.streaming && choice.protocol == TtsProtocol.OpenAiSpeech,
        )
        copy(
            choice = normalized,
            voice = normalized?.voice.orEmpty(),
            speed = normalized?.speed ?: 1f,
            streaming = normalized?.streaming ?: false,
        )
    }

    fun setVoice(voice: String) = update { copy(voice = voice, choice = choice?.copy(voice = voice)) }

    fun setSpeed(speed: Float) = update {
        val normalized = normalizeVoiceSpeed(speed)
        copy(speed = normalized, choice = choice?.copy(speed = normalized))
    }

    fun setStreaming(on: Boolean) = update {
        copy(streaming = on, choice = choice?.copy(streaming = on && choice.protocol == TtsProtocol.OpenAiSpeech))
    }

    fun setAutoRead(on: Boolean) = update { copy(autoRead = on) }

    fun setSpeakTool(on: Boolean) = update { copy(speakTool = on) }

    fun setSaveEnabled(on: Boolean) = update { copy(saveEnabled = on) }

    fun setAskBeforeSave(on: Boolean) = update { copy(askBeforeSave = on) }

    fun setMaxChars(n: Int) = update { copy(maxCharsPerSpeak = n.coerceIn(1, VoiceSettingsState.MAX_CHARS_LIMIT)) }

    /** \u6309\u5f53\u524d\u534f\u8bae\u7ed9\u7684\u80fd\u529b\u3002\u97f3\u8272\u4e0d\u9650\u5236\uff08\u7531\u670d\u52a1\u5546\u6821\u9a8c\uff09\uff1bOpenAI \u652f\u6301\u591a\u79cd\u5bb9\u5668\uff0cGemini \u8fd9\u91cc\u7edf\u4e00\u56de\u5230 WAV\u3002 */
    fun capabilities(): TtsCapabilities? {
        val choice = _state.value.choice ?: return null
        return capabilities(choice.protocol)
    }

    /** \u8fc1\u79fb\u540e\u6309\u76ee\u5f55\u6a21\u578b\u7684\u534f\u8bae\u7ed9\u80fd\u529b;\u5b57\u6570\u4e0a\u9650\u4ecd\u53d6\u8fd9\u91cc\u7684\u4f7f\u7528\u504f\u597d\u3002 */
    fun capabilities(protocol: TtsProtocol): TtsCapabilities = when (protocol) {
        TtsProtocol.OpenAiSpeech -> TtsCapabilities(
            voices = null,
            maxChars = _state.value.maxCharsPerSpeak,
            formats = setOf("wav", "mp3", "opus", "aac", "flac", "pcm"),
        )
        TtsProtocol.GeminiTts -> TtsCapabilities(
            voices = null,
            maxChars = _state.value.maxCharsPerSpeak,
            formats = setOf("wav"),
        )
        TtsProtocol.AndroidSystem -> TtsCapabilities(
            voices = null,
            maxChars = _state.value.maxCharsPerSpeak,
            formats = setOf("wav"),
        )
    }

    private fun update(block: VoiceSettingsState.() -> VoiceSettingsState) {
        val next = _state.value.block()
        prefs.edit().putString(KEY, encode(next).toString()).apply()
        _state.value = next
    }

    private fun read(): VoiceSettingsState {
        val raw = prefs.getString(KEY, null) ?: return VoiceSettingsState()
        return runCatching { decode(Json.parseToJsonElement(raw).jsonObject) }.getOrNull() ?: VoiceSettingsState()
    }

    private fun encode(state: VoiceSettingsState): JsonObject = buildJsonObject {
        put("enabled", state.enabled)
        put("autoRead", state.autoRead)
        put("speakTool", state.speakTool)
        put("saveEnabled", state.saveEnabled)
        put("askBeforeSave", state.askBeforeSave)
        put("maxCharsPerSpeak", state.maxCharsPerSpeak)
        put("voice", state.voice)
        put("speed", state.speed)
        put("streaming", state.streaming)
        state.choice?.let { c ->
            put("providerId", c.providerId)
            put("model", c.model)
            put("protocol", c.protocol.wire)
        }
    }

    private fun decode(obj: JsonObject): VoiceSettingsState {
        fun bool(key: String, fallback: Boolean) = (obj[key] as? JsonPrimitive)?.booleanOrNull ?: fallback
        val providerId = (obj["providerId"] as? JsonPrimitive)?.contentOrNull
        val model = (obj["model"] as? JsonPrimitive)?.contentOrNull
        val protocol = TtsProtocol.of((obj["protocol"] as? JsonPrimitive)?.contentOrNull)
        val voice = (obj["voice"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val speed = normalizeVoiceSpeed((obj["speed"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull() ?: 1f)
        val streaming = bool("streaming", false)
        val choice = if (providerId.isNullOrBlank() || model.isNullOrBlank() || protocol == null) null
        else VoiceChoice(
            providerId = providerId,
            model = model,
            protocol = protocol,
            voice = voice,
            speed = speed,
            streaming = protocol == TtsProtocol.OpenAiSpeech && streaming,
        )
        return VoiceSettingsState(
            enabled = bool("enabled", true),
            choice = choice,
            voice = voice,
            speed = speed,
            streaming = streaming,
            autoRead = bool("autoRead", false),
            speakTool = bool("speakTool", false),
            saveEnabled = bool("saveEnabled", false),
            askBeforeSave = bool("askBeforeSave", true),
            maxCharsPerSpeak = ((obj["maxCharsPerSpeak"] as? JsonPrimitive)?.intOrNull ?: VoiceSettingsState.DEFAULT_MAX_CHARS)
                .coerceIn(1, VoiceSettingsState.MAX_CHARS_LIMIT),
        )
    }

    companion object {
        private const val KEY = "voice_settings"
        private const val KEY_TTS_ROLE_MIGRATED = "voice_tts_role_migrated"

        fun get(context: Context): VoiceSettings =
            (context.applicationContext as? Owner)?.voiceSettings
                ?: error("the Application must implement VoiceSettings.Owner")
    }
}
