package com.orbit.assistant.settings

import android.content.Context
import android.content.SharedPreferences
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
import kotlinx.serialization.json.put

/**
 * \u7528\u6237\u9009\u7684\u89c6\u9891\u670d\u52a1\u5546\u3001\u6a21\u578b\u548c\u534f\u8bae;Key \u4ecd\u7531 [ProviderStore] \u6309\u670d\u52a1\u5546\u4fdd\u5b58\u3002
 * [backendId] \u662f [com.orbit.assistant.core.model.VideoBackend.id]:\u670d\u52a1\u5546\u5730\u5740\u540e\u6765\u6539\u4e86\u3001\u4e0d\u518d\u8bf4\u8fd9\u79cd\u534f\u8bae\u65f6,
 * [VideoProviders.resolve] \u8ba4\u51fa\u6765,\u4e0d\u628a\u8bf7\u6c42\u53d1\u9519\u5730\u65b9\u3002
 */
data class VideoChoice(val providerId: String, val model: String, val backendId: String)

/**
 * \u89c6\u9891\u751f\u6210\u8bbe\u7f6e\u3002\u9ed8\u8ba4\u5173;\u6253\u5f00\u5e76\u9009\u4e86\u80fd\u751f\u6210\u89c6\u9891\u7684\u670d\u52a1\u5546\u548c\u6a21\u578b\u540e\u624d\u63d0\u4f9b video_generate\u3002
 * [maxPerTask] \u662f\u6bcf\u4efb\u52a1\u6700\u591a\u751f\u6210\u51e0\u4e2a(\u9ed8\u8ba4 1),\u9632\u6b62\u6a21\u578b\u5faa\u73af\u70e7\u94b1\u3002
 * \u65f6\u957f\u3001\u5bbd\u9ad8\u6bd4\u3001\u6e05\u6670\u5ea6\u662f\u7528\u6237\u504f\u597d;\u6a21\u578b\u4e0d\u652f\u6301\u65f6\u7531\u5de5\u5177\u9000\u56de\u6a21\u578b\u652f\u6301\u7684\u503c(\u80fd\u529b\u89c1 [VideoProviders.resolve])\u3002
 */
data class VideoSettingsState(
    val enabled: Boolean = false,
    val choice: VideoChoice? = null,
    val maxPerTask: Int = 1,
    val durationSec: Int = 5,
    val aspect: String = "16:9",
    val resolution: String = "720p",
) {
    companion object {
        const val DEFAULT_MAX_PER_TASK = 1
        const val MAX_PER_TASK_LIMIT = 4
    }
}

class VideoSettings(private val prefs: SharedPreferences) {
    private val _state = MutableStateFlow(read())
    val state: StateFlow<VideoSettingsState> = _state.asStateFlow()

    fun setEnabled(on: Boolean) = update { copy(enabled = on) }
    fun setChoice(choice: VideoChoice?) = update { copy(choice = choice) }
    fun setMaxPerTask(n: Int) = update { copy(maxPerTask = n.coerceIn(1, VideoSettingsState.MAX_PER_TASK_LIMIT)) }
    fun setDurationSec(n: Int) = update { copy(durationSec = n.coerceIn(1, 60)) }
    fun setAspect(a: String) = update { copy(aspect = a) }
    fun setResolution(r: String) = update { copy(resolution = r) }

    private fun update(block: VideoSettingsState.() -> VideoSettingsState) {
        val next = _state.value.block()
        prefs.edit().putString(KEY, encode(next).toString()).apply()
        _state.value = next
    }

    private fun read(): VideoSettingsState {
        val raw = prefs.getString(KEY, null) ?: return VideoSettingsState()
        return runCatching { decode(Json.parseToJsonElement(raw).jsonObject) }.getOrNull() ?: VideoSettingsState()
    }

    private fun encode(state: VideoSettingsState): JsonObject = buildJsonObject {
        put("enabled", state.enabled)
        put("maxPerTask", state.maxPerTask)
        put("durationSec", state.durationSec)
        put("aspect", state.aspect)
        put("resolution", state.resolution)
        state.choice?.let { c ->
            put("providerId", c.providerId)
            put("model", c.model)
            put("protocol", c.backendId)
        }
    }

    private fun decode(obj: JsonObject): VideoSettingsState {
        fun bool(key: String, fallback: Boolean) = (obj[key] as? JsonPrimitive)?.booleanOrNull ?: fallback
        val providerId = (obj["providerId"] as? JsonPrimitive)?.contentOrNull
        val model = (obj["model"] as? JsonPrimitive)?.contentOrNull
        // \u8ba4\u4e0d\u8ba4\u5f97\u8fd9\u79cd\u534f\u8bae\u3001\u670d\u52a1\u5546\u8fd8\u5bf9\u4e0d\u5bf9\u5f97\u4e0a,\u4ea4\u7ed9 [VideoProviders.resolve];\u8fd9\u91cc\u539f\u6837\u8bfb\u56de\u6765
        val backendId = (obj["protocol"] as? JsonPrimitive)?.contentOrNull
        val choice = if (providerId.isNullOrBlank() || backendId.isNullOrBlank()) null
        else VideoChoice(providerId, model.orEmpty(), backendId)
        return VideoSettingsState(
            enabled = bool("enabled", false),
            choice = choice,
            maxPerTask = ((obj["maxPerTask"] as? JsonPrimitive)?.intOrNull ?: VideoSettingsState.DEFAULT_MAX_PER_TASK)
                .coerceIn(1, VideoSettingsState.MAX_PER_TASK_LIMIT),
            durationSec = ((obj["durationSec"] as? JsonPrimitive)?.intOrNull ?: 5).coerceIn(1, 60),
            aspect = (obj["aspect"] as? JsonPrimitive)?.contentOrNull ?: "16:9",
            resolution = (obj["resolution"] as? JsonPrimitive)?.contentOrNull ?: "720p",
        )
    }

    companion object {
        private const val KEY = "video_settings"

        fun get(context: Context) = VideoSettings(
            context.applicationContext.getSharedPreferences(FeatureFlags.PREFS, Context.MODE_PRIVATE),
        )
    }
}
