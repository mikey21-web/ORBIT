package com.orbit.assistant.voice

import android.content.Context
import android.content.SharedPreferences
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.settings.KeystoreKeyCipher
import com.orbit.assistant.voice.model.LegacySpeechSnapshot
import com.orbit.assistant.voice.model.VoiceCredentials
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** \u7528\u6237\u4e3a\u300c\u8bed\u97f3\u8f6c\u6587\u5b57\u300d\u505a\u7684\u9009\u62e9,\u4ee5\u53ca\u5b83\u5728\u8bbe\u7f6e\u91cc\u7684\u5b58\u53d6\u3002\u5177\u4f53\u7528\u54ea\u4e2a\u5f15\u64ce\u7531 [SpeechResolver] \u7ed3\u5408\u624b\u673a\u80fd\u529b\u518d\u5b9a\u3002 */
sealed interface SpeechChoice {
    /** \u6ca1\u9009\u8fc7:\u6709\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u5c31\u7528\u5b83\u3002 */
    data object Auto : SpeechChoice

    /** \u660e\u786e\u9009\u4e86\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u3002 */
    data object System : SpeechChoice

    /** \u4e0d\u7528\u8bed\u97f3\u8f93\u5165\u3002 */
    data object Off : SpeechChoice

    /** \u7528\u67d0\u4e2a\u670d\u52a1\u5546\u7684\u67d0\u4e2a\u6a21\u578b\u8f6c\u5199,[method] \u51b3\u5b9a\u8bf7\u6c42\u600e\u4e48\u53d1\u3002 */
    data class Provider(val providerId: String, val model: String, val method: TranscribeMethod) : SpeechChoice

    /** Native streaming ASR, with credentials stored separately from this non-secret selection. */
    data class Doubao(val resourceId: String = "volc.seedasr.sauc.duration") : SpeechChoice

    /** \u81ea\u5efa\u7684 Fun-ASR \u5b9e\u65f6\u670d\u52a1;[url] \u662f\u89c4\u8303\u8fc7\u7684 ws(s) \u5730\u5740(\u89c1 [FunAsrProtocol.normalize]),\u4e0d\u542b\u5bc6\u94a5\u3002 */
    data class FunAsr(val url: String, val language: AsrLanguage = AsrLanguage.Auto) : SpeechChoice

    /**
     * \u963f\u91cc\u4e91\u767e\u70bc\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b;API Key \u6309\u5730\u57df\u53e6\u5916\u52a0\u5bc6\u5b58,\u8fd9\u91cc\u53ea\u6709\u6a21\u578b\u3001\u5730\u57df\u548c\u4e1a\u52a1\u7a7a\u95f4 ID([workspace],
     * \u89c4\u8303\u8fc7\u7684,\u89c1 [BailianProtocol.workspace];\u7a7a\u4e32\u7528\u901a\u7528\u63a5\u5165\u70b9)\u3002
     */
    data class Bailian(
        val model: String = BailianProtocol.DEFAULT_MODEL,
        val region: BailianRegion = BailianRegion.Beijing,
        val workspace: String = "",
        val language: AsrLanguage = AsrLanguage.Auto,
    ) : SpeechChoice
}

/**
 * \u670d\u52a1\u5546\u8f6c\u5199\u97f3\u9891\u7684\u63a5\u53e3\u5f62\u6001\u3002\u5b58\u7684\u662f\u540d\u5b57,\u53ea\u80fd\u5f80\u540e\u52a0\u3001\u4e0d\u80fd\u6539\u540d\u6216\u5220,\u65e7\u8bbe\u7f6e\u624d\u8bfb\u5f97\u56de\u6765\u3002
 * \u5e26 ChatInputAudio \u524d\u7f00\u7684\u4e09\u79cd\u90fd\u662f\u5bf9\u8bdd\u63a5\u53e3\u91cc\u7684 input_audio,\u53ea\u662f\u5199\u6cd5\u4e0d\u540c,\u9009\u6a21\u578b\u8bd5\u8f6c\u65f6\u4f9d\u6b21\u90fd\u8bd5:
 * [ChatInputAudio] \u7684 data \u653e\u88f8 base64 \u5e76\u9644\u4e00\u53e5\u8f6c\u5199\u6307\u4ee4;[ChatInputAudioUri] \u7684 data \u6362\u6210
 * `data:audio/wav;base64,...` \u7684 data URI(\u6709\u7684\u670d\u52a1\u53ea\u8ba4\u8fd9\u79cd);[ChatInputAudioOnly] \u4e5f\u7528 data URI,
 * \u4f46\u53ea\u53d1\u97f3\u9891\u4e0d\u5e26\u6307\u4ee4(\u4e13\u505a\u8f6c\u5199\u7684\u6a21\u578b\u4e0d\u6536\u6587\u5b57\u5757)\u3002
 */
enum class TranscribeMethod { AudioTranscriptions, ChatInputAudio, GeminiInline, ChatInputAudioUri, ChatInputAudioOnly }

/**
 * \u9009\u62e9\u5b58\u5728 [FeatureFlags] \u90a3\u4efd\u8bbe\u7f6e\u91cc,\u4e00\u4e2a\u952e\u3001\u4e00\u6bb5 JSON;\u8bfb\u4e0d\u51fa\u6765\u4e00\u5f8b\u5f53 [SpeechChoice.Auto]\u3002
 * \u53e6\u8bb0\u4e00\u4e2a\u300c\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u4e0d\u54cd\u5e94\u300d([systemSilent]):\u6309\u4f4f\u8bf4\u8bdd\u65f6\u670d\u52a1\u4e00\u76f4\u4e0d\u56de\u8bdd,\u8fde\u7740 [SILENT_STRIKES] \u6b21\u624d\u8bb0\u4e0a
 * (\u4e00\u6b21\u5361\u4f4f\u591a\u534a\u662f\u8bc6\u522b\u670d\u52a1\u51b7\u542f\u52a8\u6162,\u4e0d\u8be5\u4ece\u6b64\u5173\u6389\u8fd9\u6761\u8def);\u4e2d\u95f4\u4efb\u4f55\u4e00\u6b21\u56de\u4e86\u8bdd\u5c31\u91cd\u65b0\u6570\u3002
 * \u7528\u6237\u5728\u8bbe\u7f6e\u91cc\u9009\u300c\u81ea\u52a8\u300d\u6216\u300c\u624b\u673a\u81ea\u5e26\u300d\u65f6\u8bb0\u53f7\u548c\u6b21\u6570\u90fd\u6e05\u6389,\u597d\u8ba9\u6362\u4e86\u8bc6\u522b\u670d\u52a1\u3001\u66f4\u65b0\u8fc7\u7cfb\u7edf\u7684\u624b\u673a\u80fd\u518d\u8bd5\u3002
 */
class SpeechSettings(private val prefs: SharedPreferences, private val cipher: KeyCipher = KeystoreKeyCipher("orbit-speech-keys")) {
    private val _choice = MutableStateFlow(read())
    val choice: StateFlow<SpeechChoice> = _choice.asStateFlow()

    val hasDoubaoCredentials: Boolean get() = prefs.contains(DOUBAO_KEY)

    /** Save without making a billable network request. Both authentication generations are supported. */
    internal fun saveDoubao(credentials: DoubaoCredentials, resourceId: String) {
        require(credentials.valid && resourceId in DoubaoProtocol.resources)
        val json = buildJsonObject {
            put("apiKey", JsonPrimitive(credentials.apiKey))
            put("appId", JsonPrimitive(credentials.appId))
            put("accessKey", JsonPrimitive(credentials.accessKey))
        }.toString().toByteArray(Charsets.UTF_8)
        val encrypted = Base64.getEncoder().encodeToString(cipher.encrypt(json))
        val selected = SpeechChoice.Doubao(resourceId)
        prefs.edit().putString(DOUBAO_KEY, encrypted).putString(KEY, encode(selected).toString()).apply()
        _choice.value = selected
    }

    internal fun doubaoCredentials(): DoubaoCredentials? = runCatching {
        val encrypted = prefs.getString(DOUBAO_KEY, null) ?: return null
        val obj = Json.parseToJsonElement(String(cipher.decrypt(Base64.getDecoder().decode(encrypted)), Charsets.UTF_8)).jsonObject
        DoubaoCredentials(
            obj["apiKey"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            obj["appId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            obj["accessKey"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        ).takeIf { it.valid }
    }.getOrNull()

    fun clearDoubao() {
        prefs.edit().remove(DOUBAO_KEY).apply()
        if (_choice.value is SpeechChoice.Doubao) set(SpeechChoice.Off)
    }

    /** \u4e0a\u6b21\u7528\u8fc7\u7684\u81ea\u5efa Fun-ASR \u670d\u52a1\u5730\u5740,\u6362\u53bb\u522b\u7684\u5f15\u64ce\u540e\u518d\u9009\u56de\u6765\u4e0d\u7528\u91cd\u586b\u3002 */
    val funAsrUrl: String? get() = prefs.getString(FUNASR_URL, null)?.let(FunAsrProtocol::normalize)

    /** \u4e0a\u6b21\u7ed9\u81ea\u5efa\u670d\u52a1\u9009\u7684\u8bc6\u522b\u8bed\u8a00\u3002 */
    val funAsrLanguage: AsrLanguage get() = AsrLanguage.of(prefs.getString(FUNASR_LANGUAGE, null))

    /** \u9009\u7528\u8fd9\u4e2a\u81ea\u5efa Fun-ASR \u670d\u52a1(\u5730\u5740\u5148\u7ecf [FunAsrProtocol.normalize])\u3002 */
    fun saveFunAsr(url: String, language: AsrLanguage = AsrLanguage.Auto) {
        val choice = SpeechChoice.FunAsr(requireNotNull(FunAsrProtocol.normalize(url)), language)
        prefs.edit().putString(FUNASR_URL, choice.url).putString(FUNASR_LANGUAGE, language.code).putString(KEY, encode(choice).toString())
            .putString(LIVE_LAST, encode(choice).toString()).apply()
        _choice.value = choice
    }

    /** \u8fd9\u4e2a\u5730\u57df\u5b58\u6ca1\u5b58\u8fc7\u767e\u70bc\u7684 API Key(\u5317\u4eac\u3001\u65b0\u52a0\u5761\u7684 Key \u4e0d\u901a\u7528,\u5404\u5b58\u4e00\u4efd)\u3002 */
    fun hasBailianKey(region: BailianRegion): Boolean = prefs.contains(bailianKeyName(region))

    /** \u52a0\u5bc6\u5b58\u4e0b\u8fd9\u4e2a\u5730\u57df\u7684\u767e\u70bc API Key \u5e76\u9009\u7528;[apiKey] \u4e3a\u7a7a\u65f6\u6cbf\u7528\u8fd9\u4e2a\u5730\u57df\u5df2\u5b58\u7684(\u53ea\u6362\u6a21\u578b)\u3002\u4e0d\u8054\u7f51\u3002 */
    internal fun saveBailian(apiKey: String, choice: SpeechChoice.Bailian) {
        require(BailianProtocol.validModel(choice.model) && BailianProtocol.workspace(choice.workspace) == choice.workspace)
        val edit = prefs.edit()
        if (apiKey.isNotBlank()) {
            val encrypted = Base64.getEncoder().encodeToString(cipher.encrypt(apiKey.trim().toByteArray(Charsets.UTF_8)))
            edit.putString(bailianKeyName(choice.region), encrypted)
        } else require(hasBailianKey(choice.region))
        val json = encode(choice).toString()
        edit.putString(KEY, json).putString(LIVE_LAST, json).putString(bailianModelName(choice.region), choice.model)
            .putString(bailianWorkspaceName(choice.region), choice.workspace)
            .putString(bailianLanguageName(choice.region), choice.language.code).apply()
        _choice.value = choice
    }

    /** \u8fd9\u4e2a\u5730\u57df\u4e0a\u6b21\u7528\u7684\u767e\u70bc\u6a21\u578b;\u6ca1\u6709\u65f6\u662f\u9ed8\u8ba4\u7684\u3002 */
    fun bailianModel(region: BailianRegion): String =
        prefs.getString(bailianModelName(region), null)?.takeIf(BailianProtocol::validModel) ?: BailianProtocol.DEFAULT_MODEL

    /** \u8fd9\u4e2a\u5730\u57df\u4e0a\u6b21\u9009\u7684\u8bc6\u522b\u8bed\u8a00\u3002 */
    fun bailianLanguage(region: BailianRegion): AsrLanguage = AsrLanguage.of(prefs.getString(bailianLanguageName(region), null))

    /** \u8fd9\u4e2a\u5730\u57df\u4e0a\u6b21\u586b\u7684\u4e1a\u52a1\u7a7a\u95f4 ID;\u6ca1\u586b\u8fc7\u662f\u7a7a\u4e32\u3002 */
    fun bailianWorkspace(region: BailianRegion): String =
        prefs.getString(bailianWorkspaceName(region), null)?.let(BailianProtocol::workspace).orEmpty()

    internal fun bailianKey(region: BailianRegion): String? = runCatching {
        val encrypted = prefs.getString(bailianKeyName(region), null) ?: return null
        String(cipher.decrypt(Base64.getDecoder().decode(encrypted)), Charsets.UTF_8).takeIf(String::isNotBlank)
    }.getOrNull()

    /** \u5220\u6389\u8fd9\u4e2a\u5730\u57df\u7684\u767e\u70bc Key;\u6b63\u5728\u7528\u8fd9\u4e2a\u5730\u57df\u5c31\u5173\u6389\u8bed\u97f3\u8f93\u5165\u3002 */
    fun clearBailian(region: BailianRegion) {
        prefs.edit().remove(bailianKeyName(region)).remove(bailianModelName(region)).remove(bailianWorkspaceName(region)).remove(bailianLanguageName(region)).apply()
        if ((_choice.value as? SpeechChoice.Bailian)?.region == region) set(SpeechChoice.Off)
    }

    /**
     * \u300c\u5343\u95ee\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b\u300d\u4e00\u884c\u4e0a\u6b21\u9009\u7528\u7684\u662f\u54ea\u79cd(\u81ea\u5efa\u6216\u767e\u70bc\u7684\u67d0\u4e2a\u5730\u57df),\u70b9\u5706\u5708\u65f6\u6cbf\u7528\u5b83;
     * \u90a3\u79cd\u5df2\u7ecf\u7528\u4e0d\u4e86(\u5730\u5740\u8bfb\u4e0d\u51fa\u3001Key \u5220\u4e86)\u6216\u4ece\u6ca1\u9009\u8fc7\u65f6\u4e3a null,\u754c\u9762\u6539\u53bb\u8bbe\u7f6e\u9875\u3002
     */
    val lastLive: SpeechChoice? get() = runCatching {
        // \u6ca1\u8bb0\u8fc7\u4e0a\u6b21\u90a3\u79cd\u65f6,\u6b63\u5728\u7528\u7684\u5c31\u662f
        val stored = prefs.getString(LIVE_LAST, null)?.let { decode(Json.parseToJsonElement(it).jsonObject) } ?: _choice.value
        when (val c = stored) {
            is SpeechChoice.FunAsr -> c
            is SpeechChoice.Bailian -> c.takeIf { hasBailianKey(it.region) }
            else -> null
        }
    }.getOrNull()

    /** \u8fd9\u4e00\u884c\u7b97\u4e0d\u7b97\u8bbe\u7f6e\u8fc7:\u6709\u53ef\u4ee5\u6cbf\u7528\u7684\u90a3\u79cd\u3002 */
    val hasLive: Boolean get() = lastLive != null

    /** Reads all still-addressable legacy choices without changing the rollback store. */
    internal fun legacySnapshot(): LegacySpeechSnapshot {
        val selected = _choice.value
        val storedDoubao = doubaoCredentials()
        check(!hasDoubaoCredentials || storedDoubao != null) { "Legacy Doubao credentials are unreadable" }
        val doubao = storedDoubao?.let { VoiceCredentials(it.apiKey, it.appId, it.accessKey) }
        val bailianCredentials = mutableMapOf<BailianRegion, VoiceCredentials>()
        val bailianChoices = BailianRegion.entries.mapNotNull { region ->
            val active = (selected as? SpeechChoice.Bailian)?.takeIf { it.region == region }
            val hasKey = hasBailianKey(region)
            val key = if (hasKey) bailianKey(region) else null
            check(!hasKey || key != null) { "Legacy Bailian credentials are unreadable" }
            if (key != null) bailianCredentials[region] = VoiceCredentials(apiKey = key)
            if (active == null && !hasKey) return@mapNotNull null
            active ?: SpeechChoice.Bailian(
                model = bailianModel(region),
                region = region,
                workspace = bailianWorkspace(region),
                language = bailianLanguage(region),
            )
        }
        val savedFunAsr = funAsrUrl?.let { SpeechChoice.FunAsr(it, funAsrLanguage) }
        return LegacySpeechSnapshot(
            selection = selected,
            savedChoices = (listOfNotNull(savedFunAsr) + bailianChoices + listOfNotNull(lastLive)).distinct(),
            doubaoCredentials = doubao,
            bailianCredentials = bailianCredentials,
        )
    }

    private val _systemSilent = MutableStateFlow(prefs.getBoolean(SILENT, false))
    val systemSilent: StateFlow<Boolean> = _systemSilent.asStateFlow()

    fun set(choice: SpeechChoice) {
        // \u8fd9\u4e24\u79cd\u90fd\u4f1a\u53bb\u7528\u624b\u673a\u81ea\u5e26\u8bc6\u522b:\u7528\u6237\u4e3b\u52a8\u9009\u4e86,\u5c31\u518d\u7ed9\u5b83\u673a\u4f1a
        val retry = choice == SpeechChoice.System || choice == SpeechChoice.Auto
        val edit = prefs.edit().putString(KEY, encode(choice).toString())
        if (retry) edit.remove(SILENT).remove(STRIKES)
        edit.apply()
        _choice.value = choice
        if (retry) _systemSilent.value = false
    }

    /** \u91cd\u8bd5\u7cfb\u7edf\u8bc6\u522b\u65f6\u53ea\u6e05\u5065\u5eb7\u8bb0\u53f7;\u8fc1\u79fb\u540e\u65e7\u9009\u62e9\u4ecd\u4fdd\u6301\u53ea\u8bfb\u3002 */
    fun retrySystem() {
        prefs.edit().remove(SILENT).remove(STRIKES).apply()
        _systemSilent.value = false
    }

    /** \u624b\u673a\u81ea\u5e26\u8bc6\u522b\u8fd9\u6b21\u4e00\u4e2a\u56de\u8c03\u90fd\u6ca1\u7ed9:\u8fde\u7740\u7b2c [SILENT_STRIKES] \u6b21\u624d\u8bb0\u6210\u4e0d\u54cd\u5e94\u3002 */
    fun noteSystemSilent() {
        val strikes = prefs.getInt(STRIKES, 0) + 1
        val edit = prefs.edit().putInt(STRIKES, strikes)
        if (strikes >= SILENT_STRIKES) edit.putBoolean(SILENT, true)
        edit.apply()
        if (strikes >= SILENT_STRIKES) _systemSilent.value = true
    }

    /**
     * \u70b9\u540d\u8bd5\u901a\u8fc7\u7684\u8bc6\u522b\u670d\u52a1(\u7cfb\u7edf\u9ed8\u8ba4\u7684\u4e0d\u56de\u8bdd\u3001\u5b83\u56de\u4e86),\u4e0b\u6b21\u5148\u8bd5\u5b83;null \u662f\u6ca1\u6709,\u6216\u8005\u7cfb\u7edf\u9ed8\u8ba4\u7684\u5c31\u56de\u8bdd\u3002
     * \u89c1 [SystemSpeech.attempts]\u3002
     */
    val systemService: String? get() = prefs.getString(SERVICE, null)

    /** \u624b\u673a\u81ea\u5e26\u8bc6\u522b\u8fd9\u6b21\u56de\u4e86\u8bdd([service] \u662f\u56de\u8bdd\u7684\u90a3\u4e2a,null \u662f\u7cfb\u7edf\u9ed8\u8ba4\u7684):\u4e4b\u524d\u6ca1\u54cd\u5e94\u7684\u6b21\u6570\u4f5c\u5e9f,\u8bb0\u4f4f\u56de\u8bdd\u7684\u670d\u52a1\u3002 */
    fun noteSystemAnswered(service: String? = null) {
        val edit = prefs.edit()
        var changed = false
        if (prefs.getInt(STRIKES, 0) != 0) { edit.remove(STRIKES); changed = true }
        if (service != systemService) {
            if (service == null) edit.remove(SERVICE) else edit.putString(SERVICE, service)
            changed = true
        }
        if (changed) edit.apply()
    }

    private fun read(): SpeechChoice {
        val raw = prefs.getString(KEY, null) ?: return SpeechChoice.Auto
        return runCatching { decode(Json.parseToJsonElement(raw).jsonObject) }.getOrNull() ?: SpeechChoice.Auto
    }

    private fun encode(choice: SpeechChoice): JsonObject = buildJsonObject {
        when (choice) {
            SpeechChoice.Auto -> put(TYPE, JsonPrimitive("auto"))
            SpeechChoice.System -> put(TYPE, JsonPrimitive("system"))
            SpeechChoice.Off -> put(TYPE, JsonPrimitive("off"))
            is SpeechChoice.Doubao -> {
                put(TYPE, JsonPrimitive("doubao"))
                put("resourceId", JsonPrimitive(choice.resourceId))
            }
            is SpeechChoice.FunAsr -> {
                put(TYPE, JsonPrimitive("funasr"))
                put("url", JsonPrimitive(choice.url))
                if (choice.language != AsrLanguage.Auto) put("language", JsonPrimitive(choice.language.code))
            }
            is SpeechChoice.Bailian -> {
                put(TYPE, JsonPrimitive("bailian"))
                put("model", JsonPrimitive(choice.model))
                put("region", JsonPrimitive(choice.region.name))
                if (choice.workspace.isNotEmpty()) put("workspace", JsonPrimitive(choice.workspace))
                if (choice.language != AsrLanguage.Auto) put("language", JsonPrimitive(choice.language.code))
            }
            is SpeechChoice.Provider -> {
                put(TYPE, JsonPrimitive("provider"))
                put("providerId", JsonPrimitive(choice.providerId))
                put("model", JsonPrimitive(choice.model))
                put("method", JsonPrimitive(choice.method.name))
            }
        }
    }

    /** \u5b57\u6bb5\u7f3a\u4e86\u3001\u7c7b\u578b\u4e0d\u8ba4\u8bc6\u3001\u65b9\u6cd5\u540d\u4e0d\u5b58\u5728\u90fd\u8fd4\u56de null,\u7531\u8c03\u7528\u5904\u9000\u56de\u81ea\u52a8\u3002 */
    private fun decode(obj: JsonObject): SpeechChoice? = when (obj[TYPE]?.jsonPrimitive?.contentOrNull) {
        "auto" -> SpeechChoice.Auto
        "system" -> SpeechChoice.System
        "off" -> SpeechChoice.Off
        "doubao" -> obj["resourceId"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it in DoubaoProtocol.resources }?.let { SpeechChoice.Doubao(it) }
        "funasr" -> obj["url"]?.jsonPrimitive?.contentOrNull?.let(FunAsrProtocol::normalize)
            ?.let { SpeechChoice.FunAsr(it, AsrLanguage.of(obj["language"]?.jsonPrimitive?.contentOrNull)) }
        "bailian" -> {
            val model = obj["model"]?.jsonPrimitive?.contentOrNull?.takeIf(BailianProtocol::validModel)
            val region = BailianRegion.entries.firstOrNull { it.name == obj["region"]?.jsonPrimitive?.contentOrNull }
            val workspace = BailianProtocol.workspace(obj["workspace"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val language = AsrLanguage.of(obj["language"]?.jsonPrimitive?.contentOrNull)
            if (model == null || region == null || workspace == null) null else SpeechChoice.Bailian(model, region, workspace, language)
        }
        "provider" -> {
            val id = obj["providerId"]?.jsonPrimitive?.contentOrNull
            val model = obj["model"]?.jsonPrimitive?.contentOrNull
            val method = TranscribeMethod.entries.firstOrNull { it.name == obj["method"]?.jsonPrimitive?.contentOrNull }
            if (id == null || model == null || method == null) null else SpeechChoice.Provider(id, model, method)
        }
        else -> null
    }

    companion object {
        private const val KEY = "speech_choice"
        private const val DOUBAO_KEY = "speech_doubao_credentials_encrypted"
        private const val FUNASR_URL = "speech_funasr_url"
        private const val LIVE_LAST = "speech_live_last"

        private fun bailianKeyName(region: BailianRegion) = "speech_bailian_key_encrypted_${region.name.lowercase()}"
        private fun bailianModelName(region: BailianRegion) = "speech_bailian_model_${region.name.lowercase()}"
        private fun bailianWorkspaceName(region: BailianRegion) = "speech_bailian_workspace_${region.name.lowercase()}"
        private fun bailianLanguageName(region: BailianRegion) = "speech_bailian_language_${region.name.lowercase()}"
        private const val FUNASR_LANGUAGE = "speech_funasr_language"
        private const val TYPE = "type"
        private const val SILENT = "speech_system_silent"
        private const val STRIKES = "speech_system_silent_strikes"
        private const val SERVICE = "speech_system_service"

        /** \u8fde\u7740\u8fd9\u4e48\u591a\u6b21\u4e0d\u54cd\u5e94\u624d\u8bb0\u4e0b\u3002 */
        const val SILENT_STRIKES = 2

        fun get(context: Context) = SpeechSettings(
            context.applicationContext.getSharedPreferences(FeatureFlags.PREFS, Context.MODE_PRIVATE),
        )
    }
}
