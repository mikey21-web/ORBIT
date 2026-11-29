package com.orbit.assistant.settings

import android.content.Context
import android.content.SharedPreferences
import com.orbit.assistant.core.model.ImageAspect
import com.orbit.assistant.core.model.ImageCapabilities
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

/** \u56fe\u7247\u670d\u52a1\u7684\u63a5\u53e3\u5f62\u6001\u3002\u5b58\u540d\u5b57\uff0c\u53ea\u80fd\u5f80\u540e\u52a0\u3001\u4e0d\u80fd\u6539\u540d\u6216\u5220\uff0c\u65e7\u8bbe\u7f6e\u624d\u8bfb\u5f97\u56de\u6765\u3002 */
enum class ImageProtocol(val wire: String) {
    /** OpenAI Images\uff1a`/images/generations` \u4e0e `/images/edits`\u3002 */
    OpenAiImages("openai-images"),

    /** Gemini \u56fe\u50cf\u6a21\u578b\uff1agenerateContent + responseModalities\u3002 */
    GeminiImage("gemini-image");

    companion object {
        fun of(wire: String?): ImageProtocol? = entries.firstOrNull { it.wire == wire }
    }
}

/** \u7528\u6237\u4e3a\u56fe\u7247\u751f\u6210\u9009\u7684\u670d\u52a1\u5546\u3001\u6a21\u578b\u548c\u63a5\u53e3\uff1bKey \u4ecd\u7531 [ProviderStore] \u6309\u670d\u52a1\u5546\u4fdd\u5b58\uff0c\u4e0d\u590d\u5236\u5230\u8fd9\u91cc\u3002 */
data class ImageChoice(val providerId: String, val model: String, val protocol: ImageProtocol)

/**
 * \u56fe\u7247\u76f8\u5173\u7684\u8bbe\u7f6e\uff0c\u5b58\u5728 [FeatureFlags] \u90a3\u4efd\u8bbe\u7f6e\u91cc\uff0c\u4e00\u4e2a\u952e\u3001\u4e00\u6bb5 JSON\uff1b\u8bfb\u4e0d\u51fa\u6765\u4e00\u5f8b\u5f53\u9ed8\u8ba4\u503c\u3002
 * [enabled] \u662f\u603b\u5f00\u5173\uff0c\u9ed8\u8ba4\u5173\uff1b\u6ca1\u6709\u9009\u6a21\u578b\u65f6\u5de5\u5177\u4e5f\u4e0d\u63d0\u4f9b\u3002\u4fdd\u5b58\u5230\u76f8\u518c\u53e6\u6709\u4e00\u4e2a\u5f00\u5173\uff0c\u9ed8\u8ba4\u5173\uff1b
 * [askBeforeSave] \u9ed8\u8ba4\u5f00\uff0c\u6bcf\u6b21\u4fdd\u5b58\u90fd\u8d70\u73b0\u6709\u7684\u5ba1\u6279\u5361\uff1b[askBeforeGenerate] \u9ed8\u8ba4\u5173\uff0c\u907f\u514d\u6bcf\u5f20\u56fe\u90fd\u6253\u65ad\u3002
 */
data class ImageSettingsState(
    val enabled: Boolean = false,
    val choice: ImageChoice? = null,
    val maxPerTask: Int = DEFAULT_MAX_PER_TASK,
    val saveEnabled: Boolean = false,
    val askBeforeSave: Boolean = true,
    val askBeforeGenerate: Boolean = false,
    /** \u670d\u52a1\u5546/\u6a21\u578b\u4e0d\u652f\u6301\u6539\u56fe\u65f6\u7528\u6237\u5728\u8bbe\u7f6e\u91cc\u5173\u6389\uff1b\u5173\u6389\u540e image_edit \u4e0d\u53d1\u7ed9\u6a21\u578b\u3002 */
    val supportsEdit: Boolean = true,
) {
    companion object {
        const val DEFAULT_MAX_PER_TASK = 8
        const val MAX_PER_TASK_LIMIT = 50
    }
}

class ImageModelSettings(private val prefs: SharedPreferences) {
    private val _state = MutableStateFlow(read())
    val state: StateFlow<ImageSettingsState> = _state.asStateFlow()

    fun setEnabled(on: Boolean) = update { copy(enabled = on) }

    fun setChoice(choice: ImageChoice?) = update { copy(choice = choice) }

    fun setMaxPerTask(n: Int) = update {
        copy(maxPerTask = n.coerceIn(1, ImageSettingsState.MAX_PER_TASK_LIMIT))
    }

    fun setSaveEnabled(on: Boolean) = update { copy(saveEnabled = on) }

    fun setAskBeforeSave(on: Boolean) = update { copy(askBeforeSave = on) }

    fun setAskBeforeGenerate(on: Boolean) = update { copy(askBeforeGenerate = on) }

    fun setSupportsEdit(on: Boolean) = update { copy(supportsEdit = on) }

    /** \u8fd9\u6b21\u9009\u7684\u670d\u52a1\u5546/\u6a21\u578b\u80fd\u505a\u4ec0\u4e48\u3002\u80fd\u529b\u6309\u534f\u8bae\u7ed9\u521d\u503c\uff0c\u7528\u6237\u53ef\u518d\u5173\u6389\u6539\u56fe\u3002 */
    fun capabilities(): ImageCapabilities? {
        val choice = _state.value.choice ?: return null
        val base = when (choice.protocol) {
            ImageProtocol.OpenAiImages -> ImageCapabilities(
                supportsEdit = true, maxReferences = 4, maxCount = 4,
                aspects = setOf(ImageAspect.Square, ImageAspect.Portrait, ImageAspect.Landscape),
            )
            ImageProtocol.GeminiImage -> ImageCapabilities(
                supportsEdit = true, maxReferences = 4, maxCount = 4,
                aspects = ImageAspect.entries.toSet(),
            )
        }
        return if (_state.value.supportsEdit) base else base.copy(supportsEdit = false, maxReferences = 0)
    }

    private fun update(block: ImageSettingsState.() -> ImageSettingsState) {
        val next = _state.value.block()
        prefs.edit().putString(KEY, encode(next).toString()).apply()
        _state.value = next
    }

    private fun read(): ImageSettingsState {
        val raw = prefs.getString(KEY, null) ?: return ImageSettingsState()
        return runCatching { decode(Json.parseToJsonElement(raw).jsonObject) }.getOrNull() ?: ImageSettingsState()
    }

    private fun encode(state: ImageSettingsState): JsonObject = buildJsonObject {
        put("enabled", state.enabled)
        put("maxPerTask", state.maxPerTask)
        put("saveEnabled", state.saveEnabled)
        put("askBeforeSave", state.askBeforeSave)
        put("askBeforeGenerate", state.askBeforeGenerate)
        put("supportsEdit", state.supportsEdit)
        state.choice?.let { choice ->
            put("providerId", choice.providerId)
            put("model", choice.model)
            put("protocol", choice.protocol.wire)
        }
    }

    private fun decode(obj: JsonObject): ImageSettingsState {
        fun bool(key: String, fallback: Boolean) = (obj[key] as? JsonPrimitive)?.booleanOrNull ?: fallback
        val providerId = (obj["providerId"] as? JsonPrimitive)?.contentOrNull
        val model = (obj["model"] as? JsonPrimitive)?.contentOrNull
        val protocol = ImageProtocol.of((obj["protocol"] as? JsonPrimitive)?.contentOrNull)
        val choice = if (providerId.isNullOrBlank() || model.isNullOrBlank() || protocol == null) null
        else ImageChoice(providerId, model, protocol)
        return ImageSettingsState(
            enabled = bool("enabled", false),
            choice = choice,
            maxPerTask = ((obj["maxPerTask"] as? JsonPrimitive)?.intOrNull ?: ImageSettingsState.DEFAULT_MAX_PER_TASK)
                .coerceIn(1, ImageSettingsState.MAX_PER_TASK_LIMIT),
            saveEnabled = bool("saveEnabled", false),
            askBeforeSave = bool("askBeforeSave", true),
            askBeforeGenerate = bool("askBeforeGenerate", false),
            supportsEdit = bool("supportsEdit", true),
        )
    }

    companion object {
        private const val KEY = "image_settings"

        fun get(context: Context) = ImageModelSettings(
            context.applicationContext.getSharedPreferences(FeatureFlags.PREFS, Context.MODE_PRIVATE),
        )
    }
}
