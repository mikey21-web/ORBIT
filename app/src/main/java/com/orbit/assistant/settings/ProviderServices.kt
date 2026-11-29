package com.orbit.assistant.settings

import com.orbit.assistant.core.model.ApiKeyText
import com.orbit.assistant.core.model.KeyPoolManager
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.GeminiTtsModel
import com.orbit.assistant.core.model.OpenAiSpeechModel
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsModel
import com.orbit.assistant.core.model.GeminiImageModel
import com.orbit.assistant.core.model.ImageCapabilities
import com.orbit.assistant.core.model.ImageModel
import com.orbit.assistant.core.model.OpenAiImagesModel
import com.orbit.assistant.core.model.VideoEndpoint
import com.orbit.assistant.core.model.VideoModel
import com.orbit.assistant.core.model.ListFailure
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelCatalog
import com.orbit.assistant.core.model.ModelEndpoint
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelListResult
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.search.GoogleGroundingSearch
import com.orbit.assistant.core.search.WebSearch
import com.orbit.assistant.core.model.usage.ProactiveBudget
import com.orbit.assistant.core.proactive.ProactiveCall
import com.orbit.assistant.core.proactive.TargetedModel
import com.orbit.assistant.core.proactive.TriageTarget
import com.orbit.assistant.core.model.usage.DeepSeekPriceTable
import com.orbit.assistant.core.model.usage.UsagePurpose
import com.orbit.assistant.core.model.usage.UsageSource
import com.orbit.assistant.core.model.usage.metered
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.TimeUnit
import com.orbit.assistant.settings.ProviderStore.GroundingTarget
import com.orbit.assistant.settings.ProviderStore.Companion.http
import com.orbit.assistant.settings.ProviderStore.Companion.modelHttp
import com.orbit.assistant.settings.ProviderStore.Companion.PROBE_ID
import com.orbit.assistant.settings.ProviderStore.Companion.PROBE_SYSTEM
import com.orbit.assistant.settings.ProviderStore.Companion.PROBE_TEXT
import com.orbit.assistant.settings.ProviderStore.Companion.PROBE_TOOL
import com.orbit.assistant.settings.ProviderStore.Companion.PROBE_MAX_TOKENS
import com.orbit.assistant.settings.ProviderStore.Companion.adapterFor
import com.orbit.assistant.settings.ProviderStore.Companion.get

// \u670d\u52a1\u5546\u5b58\u50a8:\u4e3b\u52a8\u4efb\u52a1\u8ba1\u91cf\u3001\u641c\u7d22\u63a5\u5730\u3001\u8bed\u97f3\u4e0e\u56fe\u50cf\u6a21\u578b\u3001\u63a2\u6d4b\u4e0e\u5217\u6a21\u578b
/**
 * \u4e3b\u52a8\u80fd\u529b\u7528\u7684\u6a21\u578b:\u8f7b\u91cf\u6a21\u578b,\u6ca1\u6709\u65f6\u7528\u4e3b\u6a21\u578b;\u7528\u91cf\u8bb0\u5728 [UsagePurpose.Proactive] \u540d\u4e0b\u3002
 * \u6bcf\u6b21\u8bf7\u6c42\u524d\u53ea\u67e5\u4e3b\u52a8\u80fd\u529b\u81ea\u5df1\u7684\u6bcf\u65e5\u9884\u7b97(\u89c1 [ProactiveBudget]),\u4e0d\u67e5\u4e5f\u4e0d\u5360\u670d\u52a1\u5546\u7684\u6bcf\u65e5\u9884\u7b97\u3002
 */
fun ProviderStore.proactiveModel(session: ModelSession = ModelSession.fresh(), call: ProactiveCall = ProactiveCall.Triage): ChatModel? =
    proactiveTargeted(call, session)?.model

/** [proactiveModel] \u5b9e\u9645\u4f1a\u7528\u7684\u670d\u52a1\u5546\u548c\u6a21\u578b(\u540c\u6837\u5148\u8f7b\u91cf\u3001\u540e\u4e3b\u6a21\u578b);\u4e0d\u5efa\u6a21\u578b\u3001\u4e0d\u8bfb Key\u3002\u754c\u9762\u636e\u6b64\u8bf7\u7528\u6237\u786e\u8ba4\u3002 */
fun ProviderStore.proactiveTarget(): TriageTarget? = proactiveConfig()?.let { (_, cfg) -> targetOf(cfg) }

/**
 * \u4e3b\u52a8\u80fd\u529b\u7684\u6a21\u578b(\u540c [proactiveModel]),\u8fde\u540c\u5efa\u5b83\u7528\u7684\u90a3\u6761\u914d\u7f6e\u5bf9\u5e94\u7684\u670d\u52a1\u5546\u548c\u6a21\u578b:\u4e24\u6837\u51fa\u81ea\u540c\u4e00\u6b21\u8bfb\u914d\u7f6e\u3002
 * \u53d1\u8bf7\u6c42\u524d\u5bf9\u7740\u8fd9\u4e2a\u76ee\u6807\u67e5\u540c\u610f,\u4e2d\u95f4\u6362\u4e86\u6a21\u578b\u4e5f\u4e0d\u4f1a\u628a\u901a\u77e5\u6587\u5b57\u53d1\u7ed9\u6ca1\u540c\u610f\u8fc7\u7684\u90a3\u4e2a\u3002
 * [call] \u662f\u8fd9\u6b21\u8981\u53d1\u54ea\u4e00\u79cd\u8bf7\u6c42:\u56de\u590d\u4e0a\u9650\u8ddf\u7740\u5b83\u5b9a(\u89c1 [ProactiveModelSetup])\u3002\u6ca1\u6709\u9ed8\u8ba4\u503c:\u6f0f\u4e86\u5b83,\u56de\u590d\u957f\u7684\u90a3\u51e0\u79cd\u5c31\u4f1a\u6084\u6084\u7528\u4e0a\u77ed\u4e0a\u9650\u3002
 */
fun ProviderStore.proactiveTargeted(call: ProactiveCall, session: ModelSession = ModelSession.fresh()): TargetedModel? =
    proactiveConfig()?.let { (role, cfg) ->
        TargetedModel(targetOf(cfg), meteredWith(cfg, role, session, UsagePurpose.Proactive, ::checkProactiveBudget, call, ::checkProactiveRetry))
    }

/** \u4e3b\u52a8\u80fd\u529b\u7528\u7684\u90a3\u6761\u914d\u7f6e\u548c\u5b83\u7684\u7528\u9014:\u8f7b\u91cf\u6a21\u578b,\u6ca1\u6709\u65f6\u7528\u4e3b\u6a21\u578b\u3002\u53ea\u8bfb\u4e00\u6b21\u914d\u7f6e\u3002 */
internal fun ProviderStore.proactiveConfig(): Pair<ModelRole, ProviderConfig>? =
    configFor(ModelRole.Light)?.let { ModelRole.Light to it } ?: configFor(ModelRole.Main)?.let { ModelRole.Main to it }

internal fun ProviderStore.targetOf(cfg: ProviderConfig) = TriageTarget(cfg.providerId, provider(cfg.providerId)?.name ?: cfg.name, cfg.model)

internal fun ProviderStore.meteredFor(
    role: ModelRole, session: ModelSession, purpose: UsagePurpose, beforeCall: (UsageSource) -> Unit,
): ChatModel? = configFor(role)?.let { cfg -> meteredWith(cfg, role, session, purpose, beforeCall) }

/** \u7528 [cfg](\u5df2\u6309 [role] \u53d6\u51fa\u7684\u90a3\u6761\u914d\u7f6e)\u5efa\u6a21\u578b,\u5957\u597d\u8ba1\u91cf\u3002[effortOverride] \u4e3a\u7ec4\u91cc\u6210\u5458\u5404\u81ea\u7684\u601d\u8003\u6863\u4f4d\u3002 */
internal fun ProviderStore.meteredWith(
    cfg: ProviderConfig, role: ModelRole, session: ModelSession, purpose: UsagePurpose, beforeCall: (UsageSource) -> Unit,
    call: ProactiveCall = ProactiveCall.Triage,
    beforeRetry: (UsageSource, Int) -> Unit = { _, _ -> },
    effortOverride: String? = null,
    useRoleEffort: Boolean = true,
): ChatModel {
    val p = provider(cfg.providerId)
    val listed = listedOf(cfg)
    val source = UsageSource(cfg.providerId, p?.name ?: cfg.name, cfg.model, purpose,
        deepSeekDirect = DeepSeekPriceTable.isOfficialEndpoint(adapterFor(cfg, listed?.endpoint).second))
    val settings = p?.contextSettings?.get(cfg.model)
    val configured = if (settings == null) cfg.copy(capabilities = cfg.capabilities.copy(
        compactionEveryRounds = TEMP_COMPACTION_EVERY_ROUNDS,
    )) else cfg.copy(capabilities = cfg.capabilities.copy(
        contextTokens = settings.windowTokens ?: cfg.capabilities.contextTokens,
        compactionTriggerTokens = settings.triggerTokens,
        compactionEveryRounds = TEMP_COMPACTION_EVERY_ROUNDS,
    ))
    val roleEffort = if (useRoleEffort) effortOverride ?: _roles.value.reasoningEffort(role) else effortOverride
    // \u4e3b\u52a8\u80fd\u529b:\u601d\u8003\u53d6\u670d\u52a1\u5546\u5199\u660e\u7684\u6700\u4f4e\u6863;\u56de\u590d\u77ed\u7684\u90a3\u4e24\u79cd\u8bf7\u6c42\u53e6\u8bbe\u4e0a\u9650(\u89c1 ProactiveModelSetup)
    val (effort, cap) = if (purpose == UsagePurpose.Proactive) {
        ProactiveModelSetup.of(adapterFor(cfg, listed?.endpoint).first, ReasoningOptions.of(cfg, listed), roleEffort, call)
    } else roleEffort to null
    return modelFactory(configured, apiKey(cfg.id), listed?.endpoint, ClientSetup(
        headers(p?.sessionHeader, session), maxOutputTokens = cap, reasoningEffort = effort,
        thinkingTypes = listed?.thinkingTypes, readTimeoutSeconds = settings?.readTimeoutSeconds,
        serviceTier = p?.requestedServiceTier(cfg.model, listed?.endpoint),
    )).metered(source, usage, beforeRetry = beforeRetry, beforeCall = beforeCall)
}

/**
 * \u4e3b\u52a8\u80fd\u529b\u7684\u8c03\u7528\u53ea\u67e5\u5b83\u81ea\u5df1\u7684\u6bcf\u65e5\u9884\u7b97:\u6574\u4efd\u7684\u786c\u4e0a\u9650(Token \u4e0a\u9650,\u548c\u8ddf\u7740\u5b83\u7b97\u7684\u8bf7\u6c42\u6b21\u6570\u4e0a\u9650,\u89c1 [ProactiveBudget.check])\u3002
 * \u5224\u5b9a\u53ea\u7528\u5176\u4e2d\u7684\u4e00\u90e8\u5206,\u90a3\u662f [com.orbit.assistant.proactive.TriageRunner] \u81ea\u5df1\u5148\u505c,\u4e0d\u5728\u8fd9\u91cc\u3002
 */
@Suppress("UNUSED_PARAMETER")
internal fun ProviderStore.checkProactiveBudget(source: UsageSource) = ProactiveBudget.check(proactiveUsage(), proactiveLimit(), proactiveCalls())

/**
 * \u540c\u4e00\u6b21\u8c03\u7528\u91cc\u518d\u53d1\u4e00\u4e2a\u8bf7\u6c42\u4e4b\u524d:\u8fd9\u6b21\u8c03\u7528\u5df2\u7ecf\u53d1\u51fa\u7684 [started] \u4e2a\u8fd8\u6ca1\u8bb0\u8fdb\u8d26\u672c,\u52a0\u4e0a\u518d\u67e5\u3002
 * \u4e0d\u7136\u53ea\u5269\u6700\u540e\u4e00\u6b21\u989d\u5ea6\u65f6,\u4e00\u6b21\u8c03\u7528\u91cc\u7684\u517c\u5bb9\u91cd\u8bd5\u4f1a\u628a\u6b21\u6570\u4e0a\u9650\u9876\u8fc7\u53bb\u3002
 */
@Suppress("UNUSED_PARAMETER")
internal fun ProviderStore.checkProactiveRetry(source: UsageSource, started: Int) =
    ProactiveBudget.check(proactiveUsage(), proactiveLimit(), proactiveCalls() + started)

/** Returns a stored Gemini Developer API key (`Kind.Gemini` only). */
fun ProviderStore.geminiDeveloperApiKey(): String? {
    return synchronized(this) {
        fun validKey(providerId: String): String? = providerKey(providerId)
            ?.trim()
            ?.takeIf { it.isNotBlank() && ApiKeyText.isHeaderLegal(it) && it.all { ch -> ch.code in 33..126 } }
        val mainCfg = configFor(ModelRole.Main)
        if (mainCfg?.kind == ProviderConfig.Kind.Gemini) {
            validKey(mainCfg.providerId)?.let { return it }
        }
        return _providers.value
            .asSequence()
            .filter { it.kind == ProviderConfig.Kind.Gemini }
            .firstNotNullOfOrNull { validKey(it.id) }
    }
}

internal fun ProviderStore.resolveGrounding(): GroundingTarget? {
    val cfg = configFor(ModelRole.Main) ?: return null
    val p = provider(cfg.providerId)
    val providerName = p?.name?.ifBlank { null } ?: ProviderConnection.displayName(cfg)
    val endpoint = listedOf(cfg)?.endpoint
    val (kind, baseUrl) = adapterFor(cfg, endpoint)
    return when (kind) {
        ProviderConfig.Kind.Gemini -> {
            val key = apiKey(cfg.id)?.trim().orEmpty()
            val cleanModel = cfg.model.trim().removePrefix("models/").trim()
            val cleanBase = baseUrl.trim()
            val validUrl = cleanBase.isNotEmpty() &&
                cleanModel.isNotEmpty() &&
                (cleanBase.trimEnd('/') + "/v1beta/models/$cleanModel:generateContent").toHttpUrlOrNull() != null
            if (key.isBlank() || !ApiKeyText.isHeaderLegal(key) || !validUrl) {
                GroundingTarget.Unsupported(providerName)
            } else {
                GroundingTarget.Gemini(providerName, cleanBase, key, cfg.model, p?.sessionHeader)
            }
        }
        else -> GroundingTarget.Unsupported(providerName)
    }
}

/** Whether Google Search grounding is available for the active main model. */
fun ProviderStore.groundingStatus(): GroundingStatus = when (val target = resolveGrounding()) {
    null -> GroundingStatus(available = false, providerName = null)
    is GroundingTarget.Unsupported -> GroundingStatus(available = false, providerName = target.providerName)
    is GroundingTarget.Gemini -> GroundingStatus(available = true, providerName = target.providerName)
}

/** Builds a Google Search grounding client for the main model, or null when unsupported/unconfigured. */
fun ProviderStore.googleGroundingSearch(session: ModelSession = ModelSession.fresh()): WebSearch? =
    when (val target = resolveGrounding()) {
        null, is GroundingTarget.Unsupported -> null
        is GroundingTarget.Gemini -> GoogleGroundingSearch.forGemini(
            baseUrl = target.baseUrl,
            apiKey = target.apiKey,
            model = target.model,
            client = http,
            headers = headers(target.sessionHeader, session),
        )
    }

/**
 * \u58f0\u97f3\u6a21\u578b:\u5730\u5740\u3001Key\u3001\u8bf7\u6c42\u5934\u53d6\u8fd9\u5bb6\u670d\u52a1\u5546;\u4e0d\u5957\u5bf9\u8bdd\u6a21\u578b\u7684\u8ba1\u91cf(\u6717\u8bfb\u7528\u91cf\u7531\u8c03\u7528\u65b9\u53e6\u8bb0)\u3002
 * \u670d\u52a1\u5546\u4e0d\u5b58\u5728\u6216\u5730\u5740\u4e0d\u5408\u6cd5\u65f6\u4e3a null\u3002\u5408\u6210\u6bd4\u4e00\u53e5\u8bdd\u6162\uff0c\u8bfb\u8d85\u65f6\u653e\u5230 120 \u79d2\u3002
 */
fun ProviderStore.ttsModel(choice: VoiceChoice, capabilities: TtsCapabilities): TtsModel? {
    val p = provider(choice.providerId) ?: return null
    val model = choice.model.trim()
    if (p.baseUrl.trim().toHttpUrlOrNull() == null) return null
    val client = modelHttp.newBuilder().readTimeout(120, TimeUnit.SECONDS).build()
    val header = headers(p.sessionHeader, ModelSession.fresh())
    val key = activeApiKey(p.id) ?: providerKey(p.id)?.let { KeyPoolManager.shared.parseKeys(it).firstOrNull() }
    return when (choice.protocol) {
        TtsProtocol.OpenAiSpeech -> OpenAiSpeechModel(p.baseUrl, key, model, capabilities, client, header)
        TtsProtocol.GeminiTts -> GeminiTtsModel(p.baseUrl, key.orEmpty(), model, capabilities, client, header)
        TtsProtocol.AndroidSystem -> null
    }
}

/**
 * \u56fe\u7247\u751f\u6210\u7528\u7684\u6a21\u578b:\u5730\u5740\u3001Key\u3001\u8bf7\u6c42\u5934\u90fd\u53d6\u8fd9\u5bb6\u670d\u52a1\u5546;\u4e0d\u5957\u5bf9\u8bdd\u6a21\u578b\u7684\u8ba1\u91cf(\u56fe\u7247\u7528\u91cf\u7531\u8c03\u7528\u65b9\u53e6\u8bb0)\u3002
 * \u670d\u52a1\u5546\u3001\u6a21\u578b\u6216\u534f\u8bae\u7f3a\u5931\u65f6\u4e3a null\u3002\u56fe\u6bd4\u4e00\u53e5\u8bdd\u6162,\u8bfb\u8d85\u65f6\u653e\u5230 180 \u79d2\u3002
 */
fun ProviderStore.imageModel(choice: ImageChoice, capabilities: ImageCapabilities): ImageModel? {
    val p = provider(choice.providerId) ?: return null
    if (choice.model.isBlank()) return null
    val client = modelHttp.newBuilder().readTimeout(180, TimeUnit.SECONDS).build()
    val header = headers(p.sessionHeader, ModelSession.fresh())
    val key = providerKey(p.id)
    return when (choice.protocol) {
        ImageProtocol.OpenAiImages -> OpenAiImagesModel(p.baseUrl, key, choice.model, capabilities, client, header)
        ImageProtocol.GeminiImage -> GeminiImageModel(p.baseUrl, key.orEmpty(), choice.model, capabilities, client, header)
    }
}

/**
 * \u89c6\u9891\u751f\u6210\u7528\u7684\u6a21\u578b:\u53ea\u6709\u9009\u62e9\u5bf9\u5f97\u4e0a\u4e00\u5bb6\u80fd\u751f\u6210\u89c6\u9891\u7684\u670d\u52a1\u5546([VideoProviders.resolve] \u4e3a Ready)\u624d\u5efa;
 * \u5730\u5740\u3001Key\u3001\u8bf7\u6c42\u5934\u53d6\u8fd9\u5bb6\u670d\u52a1\u5546,\u534f\u8bae\u548c\u6a21\u578b\u80fd\u529b\u7531\u5b83\u7684 [com.orbit.assistant.core.model.VideoBackend] \u51b3\u5b9a\u3002
 * \u4e0d\u5957\u5bf9\u8bdd\u6a21\u578b\u7684\u8ba1\u91cf\u3002\u6ca1\u6709 Key \u6216 Key \u542b\u6709\u4e0d\u80fd\u653e\u8fdb\u8bf7\u6c42\u5934\u7684\u5b57\u7b26\u65f6\u4e3a null\u3002\u63d0\u4ea4\u548c\u8f6e\u8be2\u90fd\u662f\u77ed\u8bf7\u6c42,\u7ed3\u679c\u53e6\u884c\u4e0b\u8f7d\u3002
 */
fun ProviderStore.videoModel(choice: VideoChoice?): VideoModel? {
    val ready = VideoProviders.resolve(choice, providers.value) as? VideoSelection.Ready ?: return null
    val p = ready.target.provider
    val key = (activeApiKey(p.id) ?: providerKey(p.id)?.let { KeyPoolManager.shared.parseKeys(it).firstOrNull() })
        ?.trim()?.takeIf { it.isNotEmpty() && ApiKeyText.isHeaderLegal(it) } ?: return null
    val client = modelHttp.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
    val header = headers(p.sessionHeader, ModelSession.fresh())
    return ready.target.backend.create(VideoEndpoint(p.baseUrl.trim(), key, ready.model, client, header))
}

/**
 * \u7528\u6237\u786e\u8ba4\u6d4b\u8bd5\u6307\u5b9a\u6a21\u578b\u540e\uff0c\u6309\u771f\u5b9e\u4efb\u52a1\u7684\u9002\u914d\u5668\u548c\u8bf7\u6c42\u5934\u5efa\u51fa [model]\uff0c
 * \u5e26\u4e00\u4e2a\u65e0\u53c2\u6570\u7684\u5de5\u5177([PROBE_TOOL])\u3001\u8bf7\u5b83\u8c03\u7528;\u56de\u590d\u9650\u5f97\u5f88\u77ed(\u534f\u8bae\u5141\u8bb8\u7684\u8bdd,\u89c1 [buildModel])\u3002
 * \u56de\u4e86\u5de5\u5177\u8c03\u7528\u4e3a [ProbeResult.ToolCalled],\u53ea\u56de\u4e86\u8bdd\u4e3a [ProbeResult.NoToolCall],\u8bf7\u6c42\u5931\u8d25\u5e26\u7740\u670d\u52a1\u7aef\u7684\u62a5\u9519\u539f\u6837\u8fd4\u56de\u3002
 * \u4e0d\u8ba1\u91cf:\u8fd9\u51e0\u4e2a token \u4e0d\u5c5e\u4e8e\u4efb\u4f55\u7528\u9014\u3002\u4f1a\u8bdd\u53f7\u7528\u65b0\u7684,\u4e0d\u5c5e\u4e8e\u4efb\u4f55\u5bf9\u8bdd\u3002\u8d85\u65f6\u7531\u8c03\u7528\u65b9\u7ba1\u3002
 */
suspend fun ProviderStore.probe(
    kind: ProviderConfig.Kind, baseUrl: String, apiKey: String?, sessionHeader: String?,
    model: String, endpoint: ModelEndpoint?, caps: Capabilities,
    providerId: String = "",
): ProbeResult {
    val probeKey = apiKey?.let { KeyPoolManager.shared.parseKeys(it).firstOrNull() ?: it }
    val cfg = ProviderConfig(PROBE_ID, kind, baseUrl, model, caps.copy(toolCalls = true), providerId = providerId)
    val m = modelFactory(cfg, probeKey, endpoint, ClientSetup(headers(sessionHeader, ModelSession.fresh()), PROBE_MAX_TOKENS))
    return try {
        val reply = m.complete(PROBE_SYSTEM, listOf(Message(Role.User, listOf(Part.Text(PROBE_TEXT)), Author.Orbit)), listOf(PROBE_TOOL))
        if (reply.parts.any { it is Part.ToolCall }) ProbeResult.ToolCalled else ProbeResult.NoToolCall
    } catch (e: ModelError) {
        ProbeResult.Failed(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ProbeResult.Failed(ModelError.BadResponse(e.message.orEmpty(), e))
    }
}

/** \u670d\u52a1\u5546\u6700\u8fd1\u4e00\u6b21\u5217\u51fa\u7684\u8fd9\u4e2a\u6a21\u578b(\u5355\u72ec\u6307\u5b9a\u7684\u63a5\u53e3\u3001\u5199\u660e\u7684\u601d\u8003\u65b9\u5f0f\u7b49);\u6bcf\u6b21\u5efa\u6a21\u578b\u65f6\u73b0\u67e5,\u91cd\u65b0\u5217\u8fc7\u5c31\u7528\u65b0\u7684\u3002 */
internal fun ProviderStore.listedOf(cfg: ProviderConfig): ListedModel? =
    provider(cfg.providerId)?.models?.firstOrNull { it.id == cfg.model }

/** \u5217\u51fa\u8fd9\u4e2a\u670d\u52a1\u5546\u7684\u53ef\u7528\u6a21\u578b(\u89c1 [ModelCatalog]);\u4e0d\u5c5e\u4e8e\u4efb\u4f55\u5bf9\u8bdd,\u58f0\u660e\u4e86\u4f1a\u8bdd\u5934\u7684\u7528\u65b0\u7684\u4f1a\u8bdd\u53f7\u3002 */
suspend fun ProviderStore.listModels(kind: ProviderConfig.Kind, baseUrl: String, apiKey: String?, sessionHeader: String? = null): ModelListResult {
    val probeKey = apiKey?.let { KeyPoolManager.shared.parseKeys(it).firstOrNull() ?: it }
    return modelLister(kind, baseUrl, probeKey, headers(sessionHeader, ModelSession.fresh()))
}

/** \u91cd\u65b0\u5217\u4e00\u4e2a\u5df2\u8fde\u63a5\u670d\u52a1\u5546\u7684\u6a21\u578b:\u7528\u5b58\u7740\u7684 Key;\u8ba2\u9605\u767b\u5f55\u7528\u8bbf\u95ee\u4ee4\u724c(\u5feb\u8fc7\u671f\u5148\u6362\u65b0\u7684)\u3002 */
suspend fun ProviderStore.listModels(p: Provider): ModelListResult {
    if (p.kind != ProviderConfig.Kind.ChatGpt && p.kind != ProviderConfig.Kind.Xai) {
        val key = activeApiKey(p.id) ?: providerKey(p.id)?.let { KeyPoolManager.shared.parseKeys(it).firstOrNull() }
        return listModels(p.kind, p.baseUrl, key, p.sessionHeader)
    }
    val token = try {
        if (p.kind == ProviderConfig.Kind.ChatGpt) tokensFor(p.id).get(fresh = false) else accountTokensFor(p.id).get(fresh = false)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: ModelError.SignInExpired) {
        return ModelListResult.Failed(ListFailure.Auth)
    } catch (e: ModelError) {
        return ModelListResult.Failed(if (e is ModelError.Network || e is ModelError.Proxy) ListFailure.of(e) else ListFailure.Server)
    }
    val base = provider(p.id)?.baseUrl ?: p.baseUrl
    return listModels(p.kind, base, token, p.sessionHeader)
}
