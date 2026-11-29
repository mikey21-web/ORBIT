package com.orbit.assistant.voice.model

import com.orbit.assistant.calls.OpenAiCallProtocol
import com.orbit.assistant.calls.VolcRealtimeConfig
import com.orbit.assistant.calls.VolcRealtimeProtocol
import com.orbit.assistant.voice.AsrLanguage
import com.orbit.assistant.voice.BailianProtocol
import com.orbit.assistant.voice.BailianRegion
import com.orbit.assistant.voice.DoubaoProtocol
import com.orbit.assistant.voice.FunAsrProtocol
import java.net.URI
import java.security.MessageDigest

/**
 * A known kind of voice service and only the fields it needs. [VoicePresets.plan] turns it into ordinary catalog
 * entries, so a preset never adds a code path the custom form does not have.
 */
sealed interface VoicePreset {
    /** Volcano Engine speech: one account (an API key, or App ID + access token) for streaming input and realtime calls. */
    data class Volc(
        val apiKey: String = "",
        val appId: String = "",
        val accessToken: String = "",
        val stt: Boolean = true,
        val sttPlan: VolcSttPlan = VolcSttPlan.Duration,
        val realtime: Boolean = true,
    ) : VoicePreset

    /** Alibaba Cloud Bailian streaming recognition: one API key and a region. */
    data class Bailian(
        val apiKey: String,
        val region: BailianRegion = BailianRegion.Beijing,
        val workspace: String = "",
        val model: String = BailianProtocol.DEFAULT_MODEL,
    ) : VoicePreset

    /**
     * Any service speaking the OpenAI audio APIs; each blank model is left out. [ttsVoice] is the voice the speech
     * model uses until the user picks one (a self-hosted server has its own voice ids and refuses a request without
     * one); [realtimeVoice] is the same for the realtime model.
     */
    data class OpenAiCompatible(
        val name: String,
        val baseUrl: String,
        val apiKey: String,
        val sttModel: String = "",
        val ttsModel: String = "",
        val realtimeModel: String = "",
        val ttsVoice: String = "",
        val realtimeVoice: String = "",
    ) : VoicePreset

    /**
     * A self-hosted streaming recognition server on the local network; no account.
     * [language] is what the server is told to expect; [AsrLanguage.Auto] tells it nothing and lets it decide.
     */
    data class SelfHostedStt(val url: String, val language: AsrLanguage = AsrLanguage.Auto) : VoicePreset
}

enum class VolcSttPlan(val resourceId: String) {
    Duration(DoubaoProtocol.DURATION),
    Concurrent(DoubaoProtocol.CONCURRENT),
}

/** What a preset writes: one service, its secret if it has one, and the models it unlocks. */
data class VoicePresetPlan(
    val service: VoiceService,
    val credentials: VoiceCredentials?,
    val models: List<VoiceModel>,
) {
    val refs: List<VoiceModelRef>
        get() = models.flatMap { model -> model.capabilities.map { VoiceModelRef(model.serviceId, model.id, it) } }
}

object VoicePresets {
    const val VOLC_SERVICE = "volc"
    const val VOLC_STT_MODEL = "doubao-streaming"
    private val HTTP_SCHEMES = setOf("http", "https")
    private val SECRET_ID_UNSAFE = Regex("[^A-Za-z0-9._:-]")

    /** Builds the catalog entries; throws [VoiceModelError.IncompleteConfig] naming what is missing. */
    fun plan(preset: VoicePreset): VoicePresetPlan = when (preset) {
        is VoicePreset.Volc -> volc(preset)
        is VoicePreset.Bailian -> bailian(preset)
        is VoicePreset.OpenAiCompatible -> openAiCompatible(preset)
        is VoicePreset.SelfHostedStt -> selfHosted(preset)
    }

    /** Saves a plan; models are replaced in place so re-saving a preset edits it instead of adding copies. */
    fun apply(manager: VoiceAccountManager, catalog: VoiceCatalogStore, plan: VoicePresetPlan): List<VoiceModelRef> {
        manager.saveVoiceAccount(plan.service, plan.credentials)
        val keep = plan.models.map { it.id }.toSet()
        // \u62c9\u53d6\u5230\u7684\u3001\u624b\u586b\u7684\u6a21\u578b\u4e0d\u5c5e\u4e8e\u9884\u8bbe,\u6362 key \u65f6\u7559\u7740(\u4e0b\u4e00\u6b21\u5237\u65b0\u4f1a\u6309\u65b0\u8d26\u53f7\u91cd\u62c9)
        catalog.state.value.models.filter {
            it.serviceId == plan.service.id && it.id !in keep && it.origin == VoiceModelOrigin.Builtin
        }.forEach { stale ->
            stale.capabilities.forEach { catalog.deleteModel(VoiceModelRef(stale.serviceId, stale.id, it)) }
        }
        plan.models.forEach(catalog::upsertModel)
        return plan.refs
    }

    private fun volc(p: VoicePreset.Volc): VoicePresetPlan {
        val key = p.apiKey.trim()
        val appId = p.appId.trim()
        val token = p.accessToken.trim()
        val credentials = when {
            key.isNotEmpty() -> VoiceCredentials(apiKey = key)
            appId.isNotEmpty() && token.isNotEmpty() -> VoiceCredentials(appId = appId, accessKey = token)
            else -> throw VoiceModelError.IncompleteConfig("Enter an API key, or both App ID and access token")
        }
        if (!p.stt && !p.realtime) throw VoiceModelError.IncompleteConfig("Choose at least one capability")
        val service = VoiceService(VOLC_SERVICE, "Volcano Engine", VoiceAccount.VoiceOwned("preset:$VOLC_SERVICE"))
        val models = buildList {
            if (p.stt) add(
                VoiceModel(
                    VOLC_SERVICE, VOLC_STT_MODEL, "Doubao Streaming",
                    stt = SttBinding(SttProtocol.DoubaoStreaming, resourceId = p.sttPlan.resourceId),
                ),
            )
            if (p.realtime) add(
                VoiceModel(
                    VOLC_SERVICE, VolcRealtimeConfig.MODEL, "Doubao Realtime",
                    realtime = RealtimeBinding(RealtimeProtocol.VolcDuplex, VolcRealtimeProtocol.ENDPOINT, VolcRealtimeConfig.DEFAULT_SPEAKER),
                ),
            )
        }
        return VoicePresetPlan(service, credentials, models)
    }

    private fun bailian(p: VoicePreset.Bailian): VoicePresetPlan {
        val key = p.apiKey.trim().ifEmpty { throw VoiceModelError.IncompleteConfig("Enter the API key") }
        val workspace = BailianProtocol.workspace(p.workspace)
            ?: throw VoiceModelError.IncompleteConfig("Business space ID is not valid")
        val model = p.model.trim().ifEmpty { BailianProtocol.DEFAULT_MODEL }
        val id = "bailian:${p.region.name.lowercase()}"
        val service = VoiceService(id, "Bailian ${p.region.name}", VoiceAccount.VoiceOwned("preset:$id"))
        val stt = VoiceModel(
            id, model, model,
            stt = SttBinding(
                SttProtocol.BailianStreaming, endpoint = p.region.endpoint(workspace), region = p.region.name, businessSpace = workspace,
            ),
        )
        return VoicePresetPlan(service, VoiceCredentials(apiKey = key), listOf(stt))
    }

    private fun openAiCompatible(p: VoicePreset.OpenAiCompatible): VoicePresetPlan {
        val base = p.baseUrl.trim().trimEnd('/')
        // \u81ea\u5df1\u5728\u672c\u673a\u3001\u5c40\u57df\u7f51\u8dd1\u7684\u670d\u52a1\u591a\u534a\u53ea\u6709 http,\u548c\u6dfb\u52a0\u804a\u5929\u670d\u52a1\u5546\u65f6\u4e00\u6837\u6536\u4e0b;Key \u7167\u65e7\u5fc5\u586b\u3001\u7167\u65e7\u52a0\u5bc6\u4fdd\u5b58
        val uri = runCatching { URI(base) }.getOrNull()
            ?.takeIf { it.scheme?.lowercase() in HTTP_SCHEMES && !it.host.isNullOrBlank() }
            ?: throw VoiceModelError.IncompleteConfig("Address must start with http:// or https://")
        // query\u3001fragment\u3001\u8d26\u53f7\u5bc6\u7801\u4e0d\u77e5\u9053\u670d\u52a1\u60f3\u62ff\u5b83\u4eec\u505a\u4ec0\u4e48,\u4e0d\u731c,\u4e00\u5f8b\u4e0d\u6536
        if (uri.rawQuery != null || uri.rawFragment != null || uri.rawUserInfo != null) {
            throw VoiceModelError.IncompleteConfig("Address must not contain a query, fragment or user info")
        }
        val key = p.apiKey.trim().ifEmpty { throw VoiceModelError.IncompleteConfig("Enter the API key") }
        // \u540c\u4e00\u53f0\u673a\u5668\u4e0a\u4e0d\u540c\u7aef\u53e3\u662f\u4e0d\u540c\u7684\u670d\u52a1(\u5404\u5b58\u5404\u7684,\u540e\u5b58\u7684\u4e0d\u9876\u6389\u5148\u5b58\u7684);\u6ca1\u5199\u7aef\u53e3\u3001\u6216\u5199\u7684\u5c31\u662f\u9ed8\u8ba4\u7aef\u53e3\u7684,\u7f16\u53f7\u548c\u4ee5\u524d\u4e00\u6837
        val defaultPort = if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
        val host = uri.host + if (uri.port >= 0 && uri.port != defaultPort) ":${uri.port}" else ""
        val id = "compat:$host${uri.path.orEmpty().trimEnd('/')}"
        val name = p.name.trim().ifEmpty { host }
        val service = VoiceService(id, name, VoiceAccount.VoiceOwned(secretId(id)))
        val stt = p.sttModel.trim()
        val tts = p.ttsModel.trim()
        val realtime = p.realtimeModel.trim()
        if (stt.isEmpty() && tts.isEmpty() && realtime.isEmpty()) throw VoiceModelError.IncompleteConfig("Enter at least one model")
        // \u540c\u540d\u6a21\u578b\u5408\u5e76\u6210\u4e00\u6761,\u591a\u79cd\u80fd\u529b\u6302\u5728\u540c\u4e00\u4e2a\u6a21\u578b\u4e0a
        val byId = linkedMapOf<String, VoiceModel>()
        fun put(modelId: String, change: (VoiceModel) -> VoiceModel) {
            byId[modelId] = change(byId[modelId] ?: VoiceModel(id, modelId, modelId))
        }
        if (stt.isNotEmpty()) put(stt) { it.copy(stt = SttBinding(SttProtocol.AudioTranscriptions, endpoint = base)) }
        if (tts.isNotEmpty()) put(tts) { it.copy(tts = TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = base, voice = p.ttsVoice.trim())) }
        if (realtime.isNotEmpty()) put(realtime) {
            it.copy(realtime = RealtimeBinding(
                RealtimeProtocol.OpenAiRealtime, realtimeEndpoint(uri), p.realtimeVoice.trim().ifEmpty { OpenAiCallProtocol.VOICE },
            ))
        }
        return VoicePresetPlan(service, VoiceCredentials(apiKey = key), byId.values.toList())
    }

    /**
     * \u5b58\u8fd9\u4e2a\u670d\u52a1\u7684 Key \u7528\u7684\u7f16\u53f7\u3002\u51ed\u636e\u7f16\u53f7\u53ea\u6536\u5b57\u6bcd\u3001\u6570\u5b57\u548c `._:-`,\u800c\u5e26\u8def\u5f84\u7684\u5730\u5740(…/v1)\u505a\u6210\u7684\u670d\u52a1\u7f16\u53f7\u91cc\u6709 `/`:
     * \u80fd\u76f4\u63a5\u7528\u7684\u7167\u65e7(\u4ee5\u524d\u5b58\u4e0b\u7684 Key \u8fd8\u627e\u5f97\u5230);\u4e0d\u80fd\u7684\u628a\u522b\u7684\u5b57\u7b26\u6362\u6210 `_`\u3001\u622a\u77ed,\u518d\u63a5\u4e00\u6bb5\u670d\u52a1\u7f16\u53f7\u7684\u6458\u8981,
     * \u4e24\u4e2a\u5730\u5740\u4e0d\u4f1a\u6362\u51fa\u540c\u4e00\u4e2a\u7f16\u53f7\u3002
     */
    internal fun secretId(serviceId: String): String {
        val plain = "preset:$serviceId"
        if (VoiceCredentialStore.validSecretId(plain)) return plain
        val digest = MessageDigest.getInstance("SHA-256").digest(serviceId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(12)
        return "preset:" + serviceId.replace(SECRET_ID_UNSAFE, "_").take(120) + "." + digest
    }

    /** The OpenAI realtime socket lives next to the REST API: same host and path, `wss` and `/realtime`. */
    internal fun realtimeEndpoint(base: URI): String =
        "wss://${base.authority}${base.path.orEmpty().trimEnd('/')}/realtime"

    private fun selfHosted(p: VoicePreset.SelfHostedStt): VoicePresetPlan {
        val endpoint = FunAsrProtocol.normalize(p.url) ?: throw VoiceModelError.IncompleteConfig("Address is not valid")
        val host = runCatching { URI(endpoint).authority }.getOrNull().orEmpty().ifEmpty { endpoint }
        val id = "selfhosted:$host"
        val service = VoiceService(id, host, VoiceAccount.None)
        val model = VoiceModel(
            id, "funasr", "Fun-ASR Streaming",
            stt = SttBinding(SttProtocol.FunAsrStreaming, endpoint = endpoint, language = p.language.code),
        )
        return VoicePresetPlan(service, null, listOf(model))
    }
}
