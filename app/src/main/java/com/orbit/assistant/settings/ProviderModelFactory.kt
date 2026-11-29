package com.orbit.assistant.settings

import com.orbit.assistant.core.agent.GroupPool
import com.orbit.assistant.core.agent.PoolMember
import com.orbit.assistant.core.model.MemberKey
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.AnthropicModel
import com.orbit.assistant.core.model.KeyPoolManager
import com.orbit.assistant.core.model.BearerToken
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.ClientHeaders
import com.orbit.assistant.core.model.GeminiModel
import com.orbit.assistant.core.model.ModelEndpoint
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.core.model.OpenAiCompatModel
import com.orbit.assistant.core.model.ResponsesModel
import com.orbit.assistant.core.model.usage.UsagePurpose
import com.orbit.assistant.core.model.usage.UsageSource
import com.orbit.assistant.core.model.usage.metered
import java.util.concurrent.TimeUnit
import com.orbit.assistant.settings.ProviderStore.Companion.http
import com.orbit.assistant.settings.ProviderStore.Companion.XAI_ACCOUNT
import com.orbit.assistant.settings.ProviderStore.Companion.adapterFor
import com.orbit.assistant.settings.ProviderStore.Companion.get

// \u670d\u52a1\u5546\u5b58\u50a8:\u6309\u7528\u9014\u3001\u914d\u7f6e\u4e0e\u6a21\u578b\u7ec4\u9020\u51fa\u53ef\u8c03\u7528\u7684\u6a21\u578b\u53ca\u5907\u7528\u94fe
/**
 * \u8fd9\u4e2a\u7528\u9014\u5b9e\u9645\u7528\u7684\u914d\u7f6e;\u6ca1\u9009\u3001\u4e0d\u7528\u65f6\u4e3a null\u3002\u770b\u56fe\u6807\u8bb0\u6309\u5f53\u4e0b\u63a8\u51fa\u6765,\u4e0d\u770b\u5b58\u7740\u7684\u5217\u8868\u6570\u636e\u6709\u6ca1\u6709\u5199:
 * \u770b\u56fe\u8fd9\u4e00\u8def\u603b\u662f true(\u7528\u6237\u9009\u4e86\u5b83\u6765\u770b\u56fe);\u522b\u7684\u7528\u9014\u6309 [ModelOptions.seesImages]——\u7528\u6237\u5728\u8fd9\u4e2a\u6a21\u578b\u4e0a\u8bf4\u8fc7\u7684\u4e3a\u51c6,
 * \u6ca1\u8bf4\u8fc7\u800c\u770b\u56fe\u4e5f\u7528\u8fd9\u6761\u914d\u7f6e(\u9009\u4e86\u540c\u4e00\u4e2a\u6a21\u578b,\u6216\u300c\u7528\u4e3b\u6a21\u578b\u300d)\u7684,\u540c\u6837\u7b97\u80fd\u770b,\u622a\u56fe\u76f4\u63a5\u9644\u7ed9\u5b83,\u4e0d\u5fc5\u53e6\u8c03\u4e00\u6b21\u770b\u56fe\u3002
 */
fun ProviderStore.configFor(role: ModelRole): ProviderConfig? = configFor(role, _roles.value)

/** \u6309\u4e00\u4efd\u6709\u6548\u7684\u89d2\u8272\u9009\u62e9\u89e3\u6790\u4ee3\u8868\u914d\u7f6e\uff1b\u5bf9\u8bdd\u8986\u76d6\u4e0d\u4f1a\u5199\u56de\u5168\u5c40\u89d2\u8272\u3002 */
internal fun ProviderStore.configFor(role: ModelRole, choices: RoleChoices): ProviderConfig? {
    // \u7ec4\u6309\u300c\u6392\u5728\u6700\u524d\u7684\u542f\u7528\u6210\u5458\u300d\u7ed9\u754c\u9762\u4e00\u4e2a\u4ee3\u8868;\u771f\u6b63\u7684\u8def\u7531\u5728 modelFor \u91cc\u6309\u6210\u5458\u8d70
    val id = choices.resolveConfig(role)
        ?: choices.resolveGroup(role)?.let(::group)?.enabledMembers?.firstOrNull()?.configId ?: return null
    val cfg = _configs.value.firstOrNull { it.id == id } ?: return null
    val sees = role == ModelRole.Vision || ModelOptions.seesImages(cfg.capabilities.vision,
        provider(cfg.providerId)?.visionOverrides?.get(cfg.model), usedForVision = choices.resolveConfig(ModelRole.Vision) == cfg.id)
    return if (sees == cfg.capabilities.vision) cfg else cfg.copy(capabilities = cfg.capabilities.copy(vision = sees))
}

/** \u4e00\u4e2a\u8986\u76d6\u6b64\u523b\u662f\u5426\u4ecd\u80fd\u5f53\u4e3b\u6a21\u578b\uff1b\u5931\u6548\u8986\u76d6\u4fdd\u7559\u5728\u5bf9\u8bdd\u65c1\u6587\u4ef6\u91cc\uff0c\u4ec5\u89e3\u6790\u65f6\u9000\u56de\u5168\u5c40\u3002 */
fun ProviderStore.usableMainChoice(choice: ModelChoice?): ModelChoice? = when (choice) {
    is ModelChoice.Model -> choice.takeIf { c ->
        _configs.value.any { it.id == c.configId && it.canUseForChat() && it.capabilities.toolCalls }
    }
    is ModelChoice.Group -> choice.takeIf { groupUsable(it.groupId, ModelRole.Main) }
    null -> null
}

/** \u4e3b\u6a21\u578b\u3001SameAsMain\u3001\u5907\u63f4\u548c\u63d0\u793a\u5143\u6570\u636e\u5171\u7528\u7684\u552f\u4e00\u8986\u76d6\u89e3\u6790\u5165\u53e3\u3002 */
internal fun ProviderStore.effectiveRoles(mainOverride: ModelChoice? = null): RoleChoices {
    val current = _roles.value
    return when (val usable = usableMainChoice(mainOverride)) {
        is ModelChoice.Model -> current.copy(main = usable.configId, mainGroup = null)
        is ModelChoice.Group -> current.copy(main = null, mainGroup = usable.groupId)
        null -> current
    }
}

/** \u4e3b\u6a21\u578b\u5728\u5b83\u90a3\u5bb6\u8fd8\u6ca1\u6d4b\u8bd5\u901a\u8fc7\u65f6\u7ed9\u51fa\u90a3\u4e00\u5bb6\uff1b\u4f7f\u7528\u4e0e\u672c\u6b21\u8fd0\u884c\u76f8\u540c\u7684\u8986\u76d6\u89e3\u6790\u3002 */
fun ProviderStore.untestedMainProvider(mainOverride: ModelChoice? = null): Provider? {
    val choices = effectiveRoles(mainOverride)
    val cfg = configFor(ModelRole.Main, choices) ?: return null
    val candidates = choices.resolveGroup(ModelRole.Main)?.let(::group)?.enabledMembers
        ?.mapNotNull { m -> _configs.value.firstOrNull { it.id == m.configId } } ?: listOf(cfg)
    return candidates.firstNotNullOfOrNull { c -> provider(c.providerId)?.takeIf { it.untested(c.model) } }
}

/**
 * \u8fd9\u4e2a\u7528\u9014\u7528\u7684\u6a21\u578b,\u5957\u597d\u8ba1\u91cf;\u6ca1\u9009\u3001\u4e0d\u7528\u65f6\u4e3a null\u3002\u7528\u91cf\u8bb0\u5728 [role] \u540d\u4e0b:\u300c\u7528\u4e3b\u6a21\u578b\u300d\u7684\u770b\u56fe\u3001\u8f7b\u91cf\u8c03\u7528
 * \u8bb0\u4f5c\u770b\u56fe\u3001\u8f7b\u91cf,\u670d\u52a1\u5546\u548c\u6a21\u578b\u662f\u4e3b\u6a21\u578b\u90a3\u6761\u914d\u7f6e\u7684\u3002\u8fd9\u662f App \u91cc\u5efa\u53ef\u8c03\u7528\u6a21\u578b\u7684\u552f\u4e00\u5165\u53e3(\u4e3b\u52a8\u80fd\u529b\u8d70 [proactiveModel])\u3002
 * \u9009\u4e86\u6a21\u578b\u7ec4\u65f6\u8fd4\u56de [GroupPool]:\u6210\u5458\u5404\u81ea\u8ba1\u91cf,\u7ec4\u672c\u8eab\u53ea\u8d1f\u8d23\u9009\u62e9\u548c\u8f6c\u79fb\u3002
 * [session] \u662f\u8fd9\u6b21\u8c03\u7528\u5c5e\u4e8e\u7684\u5bf9\u8bdd(\u540c\u4e00\u6bb5\u5bf9\u8bdd\u91cc\u5efa\u7684\u6a21\u578b\u90fd\u7ed9\u540c\u4e00\u4e2a);\u670d\u52a1\u5546\u58f0\u660e\u4e86\u4f1a\u8bdd\u5934\u7684,\u6bcf\u4e2a\u8bf7\u6c42\u90fd\u5e26\u4e0a\u5b83\u3002
 */
fun ProviderStore.modelFor(
    role: ModelRole,
    session: ModelSession = ModelSession.fresh(),
    mainOverride: ModelChoice? = null,
): ChatModel? {
    val choices = effectiveRoles(mainOverride)
    // \u65e0\u8bba\u7ec4\u6765\u81ea\u5bf9\u8bdd\u8986\u76d6\u8fd8\u662f\u5168\u5c40\u8bbe\u7f6e\uff0c\u90fd\u5fc5\u987b\u6ee1\u8db3\u8fd9\u4e2a\u7528\u9014\uff08\u4f8b\u5982 Vision \u81f3\u5c11\u4e00\u4e2a\u6210\u5458\u80fd\u770b\u56fe\uff09\u3002
    choices.resolveGroup(role)?.let(::group)?.let { group ->
        if (!groupUsable(group, role)) return null
        return groupModelFor(role, group, session, choices)
    }
    val cfg = configFor(role, choices) ?: return null
    val effort = choices.reasoningEffort(role)?.takeIf { ReasoningOptions.of(cfg, listedOf(cfg))?.levels?.contains(it) == true }
    return meteredWith(cfg, role, session, UsagePurpose.of(role), ::checkDailyBudget,
        effortOverride = effort, useRoleEffort = false)
}

/** \u6309\u7ec4\u7684\u6210\u5458\u987a\u5e8f\u5efa\u51fa\u6bcf\u4e2a\u6210\u5458;\u6210\u5458\u7684\u4e0a\u4e0b\u6587\u8bbe\u7f6e\u3001\u601d\u8003\u6863\u4f4d\u3001\u8bf7\u6c42\u5934\u90fd\u6309\u5404\u81ea\u7684\u914d\u7f6e\u6765\u3002 */
internal fun ProviderStore.groupModelFor(
    role: ModelRole,
    group: ModelGroup,
    session: ModelSession,
    choices: RoleChoices = _roles.value,
): ChatModel? {
    val members = group.members.filter { it.enabled }.mapNotNull { m ->
        val cfg = _configs.value.firstOrNull { it.id == m.configId } ?: return@mapNotNull null
        val p = provider(cfg.providerId) ?: return@mapNotNull null
        val effort = memberReasoningEffort(cfg, p, m.reasoningEffort ?: choices.reasoningEffort(role))
        val model = meteredWith(cfg, role, session, UsagePurpose.of(role), ::checkDailyBudget,
            effortOverride = effort, useRoleEffort = false)
        PoolMember(
            key = MemberKey(p.id, cfg.model), model = model, priority = m.priority,
            weight = m.weight.takeIf { it > 0 } ?: 1, costRank = m.costRank, providerName = p.name,
        )
    }
    if (members.isEmpty()) return null
    return GroupPool(
        group, members, health, sticky,
        stickyKey = "${group.id}/${session.id}",
        weightedWeights = weights.forGroup(group.id),
    )
}

/** \u6210\u5458\u4e0d\u652f\u6301\u89d2\u8272\u9009\u7684\u6863\u4f4d\u65f6\u4f20 null,\u514d\u5f97\u628a\u4e00\u4e2a\u670d\u52a1\u5546\u4e0d\u8ba4\u7684\u503c\u53d1\u51fa\u53bb\u3002 */
internal fun ProviderStore.memberReasoningEffort(cfg: ProviderConfig, p: Provider, effort: String?): String? {
    if (effort == null) return null
    val levels = ReasoningOptions.of(cfg, listedOf(cfg))?.levels ?: return null
    return effort.takeIf { it in levels }
}

/** [configId] \u8fd9\u6761\u914d\u7f6e\u672c\u8eab(\u4e0d\u6309\u7528\u9014\u63a8\u770b\u56fe\u6807\u8bb0);\u4e0d\u5b58\u5728\u4e3a null\u3002 */
fun ProviderStore.configById(configId: String): ProviderConfig? = _configs.value.firstOrNull { it.id == configId }

/** \u8fd9\u6761\u914d\u7f6e\u5f53\u6307\u5b9a\u89d2\u8272\u7528\u65f6\u7684\u6837\u5b50: \u770b\u56fe\u6807\u8bb0\u6309\u89d2\u8272\u89c4\u77e9\u63a8\u5bfc\u3002 */
internal fun ProviderStore.asRole(cfg: ProviderConfig, role: ModelRole): ProviderConfig {
    val sees = role == ModelRole.Vision || ModelOptions.seesImages(cfg.capabilities.vision,
        provider(cfg.providerId)?.visionOverrides?.get(cfg.model), usedForVision = _roles.value.resolve(ModelRole.Vision) == cfg.id)
    return if (sees == cfg.capabilities.vision) cfg else cfg.copy(capabilities = cfg.capabilities.copy(vision = sees))
}

internal fun ProviderStore.asMain(cfg: ProviderConfig): ProviderConfig = asRole(cfg, ModelRole.Main)

/**
 * \u6309\u914d\u7f6e id \u5efa\u4e00\u4e2a\u5f53\u6307\u5b9a\u89d2\u8272\u7528\u7684\u6a21\u578b(\u5907\u63f4\u94fe\u7528):\u8ba1\u91cf\u3001\u6bcf\u65e5\u9884\u7b97\u68c0\u67e5\u90fd\u548c\u8be5\u89d2\u8272\u540c\u4e00\u6761\u8def\u3002
 * \u914d\u7f6e\u4e0d\u5b58\u5728\u4e3a null\u3002
 */
fun ProviderStore.modelForRoleConfig(role: ModelRole, configId: String, session: ModelSession = ModelSession.fresh()): ChatModel? {
    val raw = configById(configId) ?: return null
    if (!raw.canUseForChat() && configId !in _roles.value.referenced) return null
    val p = provider(raw.providerId)
    val source = UsageSource(raw.providerId, p?.name ?: raw.name, raw.model, UsagePurpose.of(role))
    val listed = listedOf(raw)
    val settings = p?.contextSettings?.get(raw.model)
    val adjusted = asRole(raw, role)
    val configured = if (settings == null) adjusted.copy(capabilities = adjusted.capabilities.copy(
        compactionEveryRounds = TEMP_COMPACTION_EVERY_ROUNDS,
    )) else adjusted.copy(capabilities = adjusted.capabilities.copy(
        contextTokens = settings.windowTokens ?: adjusted.capabilities.contextTokens,
        compactionTriggerTokens = settings.triggerTokens,
        compactionEveryRounds = TEMP_COMPACTION_EVERY_ROUNDS,
    ))
    val roleEffort = _roles.value.reasoningEffort(role)
    val effort = roleEffort?.takeIf { ReasoningOptions.of(configured, listed)?.levels?.contains(it) == true }
    return modelFactory(configured, apiKey(raw.id), listed?.endpoint, ClientSetup(
        headers(p?.sessionHeader, session), reasoningEffort = effort, thinkingTypes = listed?.thinkingTypes,
        readTimeoutSeconds = settings?.readTimeoutSeconds,
        serviceTier = p?.requestedServiceTier(raw.model, listed?.endpoint),
    )).metered(source, usage, beforeCall = ::checkDailyBudget)
}

/**
 * \u6309\u914d\u7f6e id \u5efa\u4e00\u4e2a\u5f53\u4e3b\u6a21\u578b\u7528\u7684\u6a21\u578b(\u5907\u63f4\u94fe\u7528,\u89c1 [RoleChoices.mainFallbacks]):\u8ba1\u91cf\u3001\u6bcf\u65e5\u9884\u7b97\u68c0\u67e5\u90fd\u548c\u4e3b\u6a21\u578b\u540c\u4e00\u6761\u8def,
 * \u7528\u91cf\u8bb0\u5728\u4e3b\u6a21\u578b\u540d\u4e0b\u3002\u914d\u7f6e\u4e0d\u5b58\u5728\u4e3a null\u3002
 */
fun ProviderStore.modelForConfig(configId: String, session: ModelSession = ModelSession.fresh()): ChatModel? =
    modelForRoleConfig(ModelRole.Main, configId, session)

/**
 * \u6309\u6307\u5b9a\u89d2\u8272\u7684\u5907\u63f4\u94fe\u987a\u5e8f\u8fd4\u56de\u5907\u63f4\u6a21\u578b\u53ca\u5176\u670d\u52a1\u5546 ID\uff0c\u4f9b\u6545\u969c\u8f6c\u79fb\u5224\u65ad\u9884\u7b97\u5f52\u5c5e\u3002
 * \u914d\u7f6e\u6ca1\u4e86\u3001\u5efa\u4e0d\u51fa\u7684\u4f4d\u5b50\u8df3\u8fc7,\u94fe\u77ed\u4e00\u70b9\u7167\u6837\u80fd\u8dd1\u3002
 */
fun ProviderStore.fallbackChain(
    role: ModelRole,
    session: ModelSession = ModelSession.fresh(),
    mainOverride: ModelChoice? = null,
): Pair<List<ChatModel>, List<String?>> {
    val models = ArrayList<ChatModel>()
    val providerIds = ArrayList<String>()
    val choices = effectiveRoles(mainOverride)
    val rolePrimaryId = choices.resolve(role)
    for (id in choices.fallbacks(role)) {
        if (id == rolePrimaryId) continue
        val cfg = configById(id) ?: continue
        val m = modelForRoleConfig(role, id, session) ?: continue
        models += m
        providerIds += cfg.providerId
    }
    return models to providerIds
}

/**
 * \u6309 [RoleChoices.mainFallbacks] \u7684\u987a\u5e8f\u8fd4\u56de\u5907\u63f4\u6a21\u578b\u53ca\u5176\u670d\u52a1\u5546 ID\uff0c\u4f9b\u6545\u969c\u8f6c\u79fb\u5224\u65ad\u9884\u7b97\u5f52\u5c5e\u3002
 */
fun ProviderStore.mainFallbackChain(
    session: ModelSession = ModelSession.fresh(),
    mainOverride: ModelChoice? = null,
): Pair<List<ChatModel>, List<String?>> = fallbackChain(ModelRole.Main, session, mainOverride)

/** \u89c6\u89c9\u6a21\u578b\u5907\u63f4\u94fe\uff1bSameAsMain \u6309\u672c\u6b21\u6709\u6548\u4e3b\u6a21\u578b\u6392\u9664\u4e3b\u914d\u7f6e\u81ea\u8eab\u3002 */
fun ProviderStore.visionFallbackChain(
    session: ModelSession = ModelSession.fresh(),
    mainOverride: ModelChoice? = null,
): List<ChatModel> = fallbackChain(ModelRole.Vision, session, mainOverride).first

/** \u8f7b\u91cf\u6a21\u578b\u5907\u63f4\u94fe\uff1bSameAsMain \u6309\u672c\u6b21\u6709\u6548\u4e3b\u6a21\u578b\u6392\u9664\u4e3b\u914d\u7f6e\u81ea\u8eab\u3002 */
fun ProviderStore.lightFallbackChain(
    session: ModelSession = ModelSession.fresh(),
    mainOverride: ModelChoice? = null,
): List<ChatModel> = fallbackChain(ModelRole.Light, session, mainOverride).first

fun ProviderStore.mainProviderId(mainOverride: ModelChoice? = null): String? =
    configFor(ModelRole.Main, effectiveRoles(mainOverride))?.providerId

/** \u6bcf\u6b21\u5b9e\u9645\u8bf7\u6c42\u524d\u91cd\u67e5\u914d\u7f6e\u548c\u8d26\u672c\uff1b\u8fbe\u5230\u9884\u7b97\u65f6\u4e0d\u53d1\u8bf7\u6c42\uff0c\u4e5f\u4e0d\u8bb0\u4e00\u7b14\u865a\u5047\u8c03\u7528\u3002 */
internal fun ProviderStore.checkDailyBudget(source: UsageSource) {
    val p = provider(source.providerId) ?: return
    val limit = p.dailyTokenBudget ?: return
    val used = dailyUsage(source.providerId)
    if (used >= limit) throw ModelError.DailyBudgetExceeded(p.name, limit, used, providerId = source.providerId)
}

internal fun ProviderStore.headers(sessionHeader: String?, session: ModelSession) = ClientHeaders.of(userAgent, sessionHeader, session)

/** \u4e0d\u5c5e\u4e8e\u4efb\u4f55\u5bf9\u8bdd\u7684\u8bf7\u6c42(\u5982\u8bed\u97f3\u8f6c\u5199)\u7ed9\u8fd9\u5bb6\u5e26\u7684\u5934:\u5ba2\u6237\u7aef\u6807\u8bc6,\u58f0\u660e\u4e86\u4f1a\u8bdd\u5934\u7684\u7528\u65b0\u7684\u4f1a\u8bdd\u53f7\u3002 */
fun ProviderStore.clientHeaders(p: Provider): Map<String, String> = headers(p.sessionHeader, ModelSession.fresh())

/** \u6a21\u578b\u5355\u72ec\u6307\u5b9a\u4e86\u63a5\u53e3\u7684,\u6309\u5b83\u7684\u534f\u8bae\u9009\u9002\u914d\u5668\u3001\u7528\u5b83\u7684\u5730\u5740;\u5426\u5219\u6309\u914d\u7f6e\u7684\u63a5\u53e3\u7c7b\u578b\u548c\u5730\u5740\u3002Key \u90fd\u7528\u670d\u52a1\u5546\u7684\u3002 */
/**
 * \u8bf7\u6c42\u5934\u56db\u79cd\u534f\u8bae\u4e00\u6837\u5e26\u3002\u56de\u590d\u4e0a\u9650([ClientSetup.maxOutputTokens])\u53ea\u7ed9 Messages(\u672c\u6765\u5c31\u5fc5\u586b)\u548c generateContent;
 * Chat Completions \u4e0d\u7ed9(\u6709\u7684\u6a21\u578b\u53ea\u8ba4 `max_tokens`\u3001\u6709\u7684\u53ea\u8ba4 `max_completion_tokens`,\u7ed9\u9519\u4e86\u6574\u4e2a\u8bf7\u6c42\u88ab\u62d2,
 * \u8fde\u63a5\u6d4b\u8bd5\u5c31\u4f1a\u8bef\u62a5),Responses \u4e5f\u4e0d\u7ed9(ChatGPT \u5957\u9910\u90a3\u6761\u8def\u4e0d\u6536 `max_output_tokens`)\u3002
 * \u8bfb\u8d85\u65f6([ClientSetup.readTimeoutSeconds])\u914d\u7f6e\u4e86\u7684\u6309\u5b83\u6d3e\u751f client(\u5171\u4eab\u8fde\u63a5\u6c60\u4e0e\u4ee3\u7406),\u6162\u901f\u672c\u5730\u63a8\u7406\u53ef\u8c03\u5927(#295);
 * \u6ca1\u914d\u7f6e\u7528\u5168\u5c40\u9ed8\u8ba4(120 \u79d2)\u3002\u6d3e\u751f\u53ea\u5728\u5efa\u6a21\u578b\u65f6\u53d1\u751f\u4e00\u6b21,\u4e0d\u5f71\u54cd\u522b\u7684\u6a21\u578b\u3002
 */
internal fun ProviderStore.buildModel(cfg: ProviderConfig, apiKey: String?, endpoint: ModelEndpoint?, setup: ClientSetup): ChatModel {
    val (kind, adapterBase) = adapterFor(cfg, endpoint)
    // \u8ba2\u9605\u767b\u5f55\u7528\u670d\u52a1\u5546\u5f53\u524d\u7684\u5730\u5740(\u767b\u5f55\u65f6\u53ef\u80fd\u6362\u8fc7),\u914d\u7f6e\u91cc\u5b58\u7684\u662f\u6dfb\u52a0\u65f6\u7684
    val baseUrl = if (cfg.kind == ProviderConfig.Kind.Xai) {
        provider(cfg.providerId)?.baseUrl?.takeIf { it.isNotBlank() } ?: adapterBase
    } else adapterBase
    val defaultHttp = http
    val http = setup.readTimeoutSeconds
        ?.takeIf { it in MODEL_READ_TIMEOUT_SECONDS }
        ?.let { seconds -> defaultHttp.newBuilder().readTimeout(seconds.toLong(), TimeUnit.SECONDS).build() }
        ?: defaultHttp
    return when (kind) {
        ProviderConfig.Kind.OpenAiCompat ->
            OpenAiCompatModel(
                baseUrl, apiKey, cfg.model, cfg.capabilities, http, endpoint?.reasoningField, setup.headers,
                reasoningEffort = setup.reasoningEffort,
                keySupplier = { activeApiKey(cfg.providerId) },
                onKeyRejected = { key, retryMs, status ->
                    KeyPoolManager.shared.markRejected(cfg.providerId, key, status, retryMs)
                }
            )
        ProviderConfig.Kind.Anthropic -> AnthropicModel(
            baseUrl, apiKey.orEmpty(), cfg.model, cfg.capabilities, http,
            maxTokens = setup.maxOutputTokens,
            headers = setup.headers, reasoningEffort = setup.reasoningEffort, thinkingTypes = setup.thinkingTypes,
        )
        ProviderConfig.Kind.Gemini ->
            GeminiModel(
                baseUrl, apiKey.orEmpty(), cfg.model, cfg.capabilities, http, setup.headers, setup.maxOutputTokens,
                reasoningEffort = setup.reasoningEffort,
                keySupplier = { activeApiKey(cfg.providerId) },
                onKeyRejected = { key, retryMs, status ->
                    KeyPoolManager.shared.markRejected(cfg.providerId, key, status, retryMs)
                }
            )
        ProviderConfig.Kind.OpenAiResponses ->
            ResponsesModel(baseUrl, BearerToken.fixed(apiKey), cfg.model, cfg.capabilities, http, headers = setup.headers,
                reasoningEffort = setup.reasoningEffort, serviceTier = setup.serviceTier)
        ProviderConfig.Kind.ChatGpt ->
            ResponsesModel(baseUrl, tokensFor(cfg.providerId), cfg.model, cfg.capabilities, http, chatGptPlan = true, headers = setup.headers,
                reasoningEffort = setup.reasoningEffort, serviceTier = setup.serviceTier)
        ProviderConfig.Kind.Xai ->
            ResponsesModel(baseUrl, accountTokensFor(cfg.providerId), cfg.model, cfg.capabilities, http, headers = setup.headers,
                reasoningEffort = setup.reasoningEffort, accountLogin = XAI_ACCOUNT)
    }
}
