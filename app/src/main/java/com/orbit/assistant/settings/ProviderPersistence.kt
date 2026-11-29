package com.orbit.assistant.settings

import com.orbit.assistant.core.model.GroupMember
import com.orbit.assistant.core.model.GroupLimits
import com.orbit.assistant.core.model.GroupStrategy
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.KeyPoolManager
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelEndpoint
import com.orbit.assistant.core.model.ModelProtocol
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.OpenAiServiceTier
import com.orbit.assistant.core.model.PromptCaching
import com.orbit.assistant.core.model.usage.TokenBudgetLimits
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import com.orbit.assistant.settings.ProviderStore.Companion.LEGACY_DEFAULT_CONTEXT_TOKENS
import com.orbit.assistant.settings.ProviderStore.Companion.USE_MODEL
import com.orbit.assistant.settings.ProviderStore.Companion.USE_GROUP
import com.orbit.assistant.settings.ProviderStore.Companion.USE_MAIN
import com.orbit.assistant.settings.ProviderStore.Companion.USE_NONE
import com.orbit.assistant.settings.ProviderStore.Companion.get

// \u670d\u52a1\u5546\u5b58\u50a8:\u8bfb\u5199\u914d\u7f6e\u6587\u4ef6\u3001\u8fc1\u79fb\u4e0e\u4fee\u590d\u65e7\u6570\u636e
/** \u5220\u6389\u6ca1\u6709\u7528\u9014\u3001\u7ec4\u6216\u5bf9\u8bdd\u5728\u7528\u7684\u6a21\u578b\u914d\u7f6e\u3002Key \u5b58\u5728\u670d\u52a1\u5546\u4e0a,\u4e0d\u53d7\u5f71\u54cd\u3002 */
internal fun ProviderStore.prune() {
    val used = _roles.value.referenced + _groups.value.flatMap { g -> g.members.map { it.configId } } + externalConfigReferences()
    _configs.value = _configs.value.filter { it.id in used }
}

internal fun ProviderStore.load() {
    if (configFile.isFile) runCatching {
        val root = json.parseToJsonElement(configFile.readText()).jsonObject
        _providers.value = root["services"]?.jsonArray?.mapNotNull { runCatching { providerOf(it.jsonObject) }.getOrNull() }.orEmpty()
        _configs.value = root["providers"]?.jsonArray?.mapNotNull { runCatching { configOf(it.jsonObject) }.getOrNull() }.orEmpty()
        _groups.value = root["groups"]?.jsonArray?.mapNotNull { runCatching { groupOf(it.jsonObject) }.getOrNull() }.orEmpty()
        val uses = root["uses"]?.jsonObject
        _roles.value = if (uses != null) choicesOf(uses) else migrateRoles(root["roles"]?.jsonObject)
    }
    if (keyFile.isFile) runCatching {
        keys = json.parseToJsonElement(keyFile.readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
        keys.forEach { (pid, _) ->
            providerKey(pid)?.let { rawKey -> KeyPoolManager.shared.register(pid, rawKey) }
        }
    }
    migrate()
    repairStaleContextDefaults()
    // \u7ec4\u6210\u5458\u6307\u5411\u7684\u914d\u7f6e\u4e0d\u5728\u4e86(\u65e7\u6587\u4ef6\u3001\u670d\u52a1\u5546\u88ab\u5220):\u4ece\u7ec4\u91cc\u53bb\u6389;\u6210\u5458\u5168\u6ca1\u4e86\u7684\u7ec4\u5220\u6389
    val validConfigIds = _configs.value.map { it.id }.toSet()
    _groups.value = _groups.value
        .map { g -> g.copy(members = g.members.filter { it.configId in validConfigIds }) }
        .filter { it.members.isNotEmpty() }
    repairGroupRoles()
    // \u6307\u5411\u4e0d\u5b58\u5728\u7684\u914d\u7f6e/\u7ec4\u7684\u9009\u62e9\u9000\u56de\u9ed8\u8ba4,\u6ca1\u4eba\u7528\u7684\u914d\u7f6e\u5220\u6389;\u548c\u6587\u4ef6\u91cc\u7684\u4e0d\u4e00\u6837(\u542b\u521a\u8fc1\u79fb\u7684\u7528\u9014)\u624d\u5199\u56de
    _roles.value = _roles.value.keepOnly(validConfigIds, usableGroupIds())
    dropMainFromFallbacks()
    repairUnavailableReasoningEfforts()
    prune()
    if (configFile.isFile) {
        val text = configJson()
        if (runCatching { configFile.readText() }.getOrNull() != text) writeAtomically(configFile, text)
    }
}

/**
 * \u65e7\u7248\u672c\u7684 `roles` \u53ea\u8bb0\u663e\u5f0f\u6307\u5b9a\u7684\u914d\u7f6e id,\u6ca1\u6307\u5b9a\u7684\u6309\u9ed8\u8ba4\u89c4\u5219\u5206\u914d:\u4e3b\u6a21\u578b\u53d6\u7b2c\u4e00\u4e2a\u914d\u7f6e,\u770b\u56fe\u5728\u4e3b\u6a21\u578b\u80fd\u770b\u56fe\u65f6\u7531\u5b83\u517c\u4efb,
 * \u8f7b\u91cf\u8ddf\u968f\u4e3b\u6a21\u578b\u3002\u8fd9\u91cc\u628a\u90a3\u65f6\u5b9e\u9645\u751f\u6548\u7684\u5206\u914d\u5199\u660e\u6210 [RoleChoices],\u4e4b\u540e\u4e0d\u518d\u6709\u9690\u542b\u7684\u89c4\u5219\u3002
 */
internal fun ProviderStore.migrateRoles(old: JsonObject?): RoleChoices {
    val ids = _configs.value.map { it.id }.toSet()
    fun explicit(role: ModelRole) = old?.get(role.name)?.jsonPrimitive?.content?.takeIf { it in ids }
    val main = explicit(ModelRole.Main) ?: _configs.value.firstOrNull()?.id
    val mainSees = _configs.value.firstOrNull { it.id == main }?.capabilities?.vision == true
    return RoleChoices(
        main = main,
        vision = explicit(ModelRole.Vision)?.let(RoleChoice::Model) ?: if (mainSees) RoleChoice.SameAsMain else RoleChoice.Off,
        light = explicit(ModelRole.Light)?.let(RoleChoice::Model) ?: RoleChoice.SameAsMain,
    )
}

/**
 * \u628a\u6ca1\u6709\u5f52\u5c5e\u7684\u6a21\u578b\u914d\u7f6e(\u65e7\u7248\u672c\u7684\u6587\u4ef6)\u5f52\u5230\u670d\u52a1\u5546\u4e0b:\u6309 [ProviderConnection.keyOf] \u5206\u7ec4,\u6bcf\u7ec4\u4e00\u4e2a\u670d\u52a1\u5546,
 * Key \u53d6\u7ec4\u91cc\u4efb\u4e00\u6761\u6309\u914d\u7f6e id \u5b58\u7684(\u5bc6\u6587\u539f\u6837\u642c\u8fc7\u53bb)\u3002\u5148\u5199\u542b\u65b0\u65e7\u4e24\u4efd\u7684 Key \u6587\u4ef6,\u518d\u5199\u914d\u7f6e,\u6700\u540e\u6e05\u6389\u4e0d\u5c5e\u4e8e\u4efb\u4f55\u670d\u52a1\u5546\u7684 Key;
 * \u4e2d\u9014\u65ad\u6389\u7684\u8bdd,\u4e0b\u6b21\u8bfb\u5165\u65f6\u6ca1\u5f52\u5c5e\u7684\u914d\u7f6e\u8fd8\u5728,\u4f1a\u91cd\u505a\u3002\u90fd\u5f52\u597d\u4e86\u5c31\u53ea\u6e05\u7406\u6b8b\u7559\u7684 Key\u3002
 */
internal fun ProviderStore.migrate() {
    val known = _providers.value.map { it.id }.toSet()
    val orphans = _configs.value.filter { it.providerId !in known }
    if (orphans.isNotEmpty()) {
        val attachedTo = mutableMapOf<String, Provider>()
        orphans.groupBy { ProviderConnection.keyOf(it.kind, it.baseUrl, ProviderConnection.displayName(it)) }.values.forEach { group ->
            val first = group.first()
            val p = findOrAddProvider(ProviderConnection.displayName(first), first.kind, first.baseUrl)
            group.forEach { attachedTo[it.id] = p }
            if (p.id !in keys) group.firstNotNullOfOrNull { keys[it.id] }?.let { keys = keys + (p.id to it) }
        }
        writeAtomically(keyFile, keysJson())
        _configs.value = _configs.value.map { c ->
            attachedTo[c.id]?.let { p -> c.copy(providerId = p.id, kind = p.kind, baseUrl = p.baseUrl, name = p.name) } ?: c
        }
        writeConfig()
    }
    val ids = _providers.value.map { it.id }.toSet()
    if (keys.keys.any { it !in ids }) {
        keys = keys.filterKeys { it in ids }
        writeAtomically(keyFile, keysJson())
    }
}

/**
 * \u6a21\u578b\u76ee\u5f55\u6216\u5ba2\u6237\u7aef\u8ba4\u8bc6\u7684\u6863\u4f4d\u53d8\u5316\u540e,\u65e7\u9009\u62e9\u4e0d\u80fd\u7ee7\u7eed\u539f\u6837\u53d1\u7ed9\u670d\u52a1\u7aef:\u80fd\u786e\u5b9a\u5f53\u524d\u9009\u9879\u65f6,\u5931\u6548\u9879\u9000\u56de\u9ed8\u8ba4;
 * \u6ca1\u6709\u6863\u4f4d\u5143\u6570\u636e\u3001\u534f\u8bae\u672c\u5c31\u4e0d\u63d0\u4f9b\u8fd9\u9879\u8bbe\u7f6e\u7684\u65e7\u914d\u7f6e\u4e0d\u52a8,\u907f\u514d\u628a\u4ecd\u53ef\u7531\u670d\u52a1\u7aef\u5904\u7406\u7684\u503c\u8bef\u5220\u3002
 */
internal fun ProviderStore.repairUnavailableReasoningEfforts() {
    val repaired = _roles.value.reasoningEfforts.mapNotNull { (role, effort) ->
        // \u7ec4\u91cc\u53ea\u8981\u6709\u4e00\u4e2a\u6210\u5458\u652f\u6301\u8fd9\u4e2a\u6863\u4f4d\u5c31\u7559\u7740:\u8def\u7531\u5230\u4e0d\u652f\u6301\u7684\u6210\u5458\u65f6\u7531 memberReasoningEffort \u53bb\u6389
        val cfgs = groupFor(role)?.enabledMembers?.mapNotNull { m -> _configs.value.firstOrNull { it.id == m.configId } }
            ?: listOfNotNull(configFor(role))
        if (cfgs.isEmpty()) return@mapNotNull null
        val supported = cfgs.any { cfg ->
            val listed = provider(cfg.providerId)?.models?.firstOrNull { it.id == cfg.model }
            val options = ReasoningOptions.of(cfg, listed)
            options != null && effort in options.levels
        }
        if (supported) role to effort else null
    }.toMap()
    _roles.value = _roles.value.copy(reasoningEfforts = repaired)
}

/**
 * \u9884\u8bbe\u7684\u9ed8\u8ba4\u4e0a\u4e0b\u6587\u66f4\u65b0\u540e,\u628a\u5f53\u5e74\u6309\u65e7\u9ed8\u8ba4\u5b58\u4e0b\u7684\u914d\u7f6e\u8ddf\u4e0a\u53bb:\u4ec5\u5f53\u5b58\u7740\u7684\u6b63\u662f\u65e7\u9ed8\u8ba4\u3001\u8fd9\u5bb6\u9884\u8bbe\u73b0\u5728\u7684\u9ed8\u8ba4\u5df2\u7ecf\u4e0d\u540c\u3001
 * \u7528\u6237\u6ca1\u7ed9\u8fd9\u4e2a\u6a21\u578b\u5355\u72ec\u5199\u8fc7\u7a97\u53e3\u65f6\u624d\u6539;\u7528\u6237\u6539\u8fc7\u7684\u4efb\u4f55\u503c\u4e00\u5f8b\u4e0d\u52a8\u3002\u53ea\u5728 [load] \u8bfb\u5165\u540e\u8dd1\u4e00\u6b21,
 * \u6539\u52a8\u968f\u8bfb\u5165\u540e\u7684\u7edf\u4e00\u5199\u56de\u843d\u76d8\u3002\u7a97\u53e3\u6309\u65e7\u503c 64k \u65f6,\u538b\u7f29\u4f1a\u9891\u7e41\u6539\u5199\u8bf7\u6c42\u524d\u7f00,\u670d\u52a1\u5546\u7684\u524d\u7f00\u7f13\u5b58\u6574\u6bb5\u5931\u6548(\u89c1 [ProviderPresets])\u3002
 */
internal fun ProviderStore.repairStaleContextDefaults() {
    val fixed = _configs.value.mapNotNull { c ->
        val now = ProviderPresets.forBaseUrl(c.baseUrl)?.capabilities?.contextTokens
            ?.takeIf { it != LEGACY_DEFAULT_CONTEXT_TOKENS }
        if (now != null && c.capabilities.contextTokens == LEGACY_DEFAULT_CONTEXT_TOKENS &&
            provider(c.providerId)?.contextSettings?.get(c.model)?.windowTokens == null
        ) c.id to now else null
    }.toMap()
    if (fixed.isEmpty()) return
    _configs.value = _configs.value.map { c ->
        fixed[c.id]?.let { window -> c.copy(capabilities = c.capabilities.copy(contextTokens = window)) } ?: c
    }
}

internal fun ProviderStore.providerOf(o: JsonObject) = Provider(
    id = o.str("id"),
    name = o.str("name"),
    kind = ProviderConfig.Kind.valueOf(o.str("kind")),
    baseUrl = o.str("baseUrl"),
    // \u65e7\u7248\u672c\u5b58\u4e0b\u7684\u6ca1\u6709\u8fd9\u4e00\u9879:\u6309\u5730\u5740\u5bf9\u5f97\u4e0a\u7684\u9884\u8bbe\u8865\u4e0a(\u8bfb\u5165\u540e\u5199\u56de\u6587\u4ef6\u65f6\u8bb0\u8fdb\u53bb)
    sessionHeader = o["sessionHeader"]?.jsonPrimitive?.content ?: ProviderPresets.forBaseUrl(o.str("baseUrl"))?.sessionHeader,
    signIn = o["signIn"]?.jsonPrimitive?.content,
    dailyTokenBudget = o.positiveLong("dailyTokenBudget")?.takeIf(TokenBudgetLimits::valid),
    serviceTiers = (o["serviceTiers"] as? JsonObject).orEmpty().mapNotNull { (model, raw) ->
        val value = (raw as? JsonPrimitive)?.contentOrNull
        OpenAiServiceTier.entries.firstOrNull { it.requestValue == value }?.let { model to it }
    }.toMap(),
    verifiedModels = o["verifiedModels"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty(),
    contextSettings = (o["contextSettings"] as? JsonObject).orEmpty().mapNotNull { (model, raw) ->
        val entry = raw as? JsonObject ?: return@mapNotNull null
        val settings = ModelContextSettings(entry.positiveInt("windowTokens"), entry.positiveInt("triggerTokens"),
            entry.positiveInt("readTimeoutSeconds")?.takeIf { it in MODEL_READ_TIMEOUT_SECONDS })
        if (settings == ModelContextSettings()) null else model to settings
    }.toMap(),
    visionOverrides = (o["visionOverrides"] as? JsonObject).orEmpty().mapNotNull { (model, raw) ->
        (raw as? JsonPrimitive)?.booleanOrNull?.let { model to it }
    }.toMap(),
    typedModels = o["typedModels"]?.jsonArray?.map { it.jsonPrimitive.content }?.filter { it.isNotBlank() }?.toSet().orEmpty(),
    ttsModels = (o["ttsModels"] as? JsonArray).orEmpty().mapNotNull {
        (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content?.trim()?.takeIf(String::isNotEmpty)
    }.toSet(),
    // \u65e7\u7248\u672c\u5b58\u4e0b\u7684\u6ca1\u6709\u8fd9\u4e00\u9879:\u6ca1\u8d77\u5907\u6ce8
    nickname = Provider.cleanNickname((o["nickname"] as? JsonPrimitive)?.takeIf { it.isString }?.content),
    // \u65e7\u7248\u672c\u5b58\u4e0b\u7684\u6ca1\u6709\u8fd9\u4e00\u9879:\u90a3\u65f6\u6bcf\u4e00\u5bb6\u90fd\u8d70\u8fc7\u300c\u6d4b\u8bd5\u5e76\u4fdd\u5b58\u300d,\u6309\u6d4b\u8fc7\u7b97
    savedUntested = o["untested"]?.jsonPrimitive?.booleanOrNull ?: false,
    models = o["models"]?.jsonArray?.map { e ->
        val m = e.jsonObject
        ListedModel(
            id = m.str("id"),
            displayName = m["displayName"]?.jsonPrimitive?.content.orEmpty(),
            toolCalls = m["toolCalls"]?.jsonPrimitive?.booleanOrNull,
            vision = m["vision"]?.jsonPrimitive?.booleanOrNull,
            contextTokens = m["contextTokens"]?.jsonPrimitive?.intOrNull,
            reasoning = m["reasoning"]?.jsonPrimitive?.booleanOrNull,
            reasoningEfforts = m["reasoningEfforts"]?.jsonArray?.map { it.jsonPrimitive.content },
            thinkingTypes = m["thinkingTypes"]?.jsonArray?.map { it.jsonPrimitive.content },
            chat = m["chat"]?.jsonPrimitive?.booleanOrNull,
            endpoint = (m["api"] as? JsonObject)?.let { a ->
                ModelProtocol.of(a["protocol"]?.jsonPrimitive?.content)?.let { protocol ->
                    ModelEndpoint(protocol, a.str("baseUrl"), a["reasoningField"]?.jsonPrimitive?.content)
                }
            },
            unsupportedApis = m["unsupportedApis"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
            protocols = m["protocols"]?.jsonArray?.mapNotNull { ModelProtocol.of(it.jsonPrimitive.content) }?.takeIf { it.isNotEmpty() },
        )
    },
)

internal fun ProviderStore.configOf(o: JsonObject) = ProviderConfig(
    id = o.str("id"),
    kind = ProviderConfig.Kind.valueOf(o.str("kind")),
    baseUrl = o.str("baseUrl"),
    model = o.str("model"),
    capabilities = Capabilities(
        toolCalls = o["toolCalls"]!!.jsonPrimitive.boolean,
        vision = o["vision"]!!.jsonPrimitive.boolean,
        contextTokens = o["contextTokens"]!!.jsonPrimitive.int,
        reasoning = o["reasoning"]!!.jsonPrimitive.boolean,
        groundingVerified = o["groundingVerified"]?.jsonPrimitive?.boolean ?: false,
        promptCaching = PromptCaching.of(o["promptCaching"]?.jsonPrimitive?.content),
    ),
    name = o["name"]?.jsonPrimitive?.content.orEmpty(),
    providerId = o["providerId"]?.jsonPrimitive?.content.orEmpty(),
)

internal fun ProviderStore.groupOf(o: JsonObject) = ModelGroup(
    id = o.str("id"),
    name = o.str("name"),
    strategy = GroupStrategy.of(o["strategy"]?.jsonPrimitive?.content),
    sticky = o["sticky"]?.jsonPrimitive?.booleanOrNull ?: true,
    raceReadOnly = o["raceReadOnly"]?.jsonPrimitive?.booleanOrNull ?: false,
    members = o["members"]?.jsonArray?.mapNotNull { e ->
        val m = e as? JsonObject ?: return@mapNotNull null
        val config = m["config"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        GroupMember(
            configId = config,
            priority = (m["priority"] as? JsonPrimitive)?.intOrNull ?: 0,
            weight = ((m["weight"] as? JsonPrimitive)?.intOrNull ?: 1).coerceIn(1, 100),
            enabled = m["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
            reasoningEffort = m["reasoningEffort"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
            costRank = (m["costRank"] as? JsonPrimitive)?.intOrNull,
        )
    }.orEmpty(),
    limits = (o["limits"] as? JsonObject)?.let { l ->
        GroupLimits(
            requestsPerMinute = (l["requestsPerMinute"] as? JsonPrimitive)?.intOrNull,
            maxConcurrent = (l["maxConcurrent"] as? JsonPrimitive)?.intOrNull,
            dailyTokens = (l["dailyTokens"] as? JsonPrimitive)?.longOrNull,
            dailyCostMicros = (l["dailyCostMicros"] as? JsonPrimitive)?.longOrNull,
        )
    } ?: GroupLimits(),
)

/** `uses` \u91cc\u7684\u4e00\u4e2a\u7528\u9014:`{"use":"model","config":id}`\u3001`{"use":"group","group":id}`\u3001`{"use":"main"}` \u6216 `{"use":"none"}`;\u8ba4\u4e0d\u51fa\u7684\u6309\u9ed8\u8ba4\u3002 */
internal fun ProviderStore.choicesOf(o: JsonObject): RoleChoices {
    fun choice(role: ModelRole): RoleChoice? {
        val c = runCatching { o[role.name]?.jsonObject }.getOrNull() ?: return null
        return when (c["use"]?.jsonPrimitive?.content) {
            USE_MODEL -> c["config"]?.jsonPrimitive?.content?.let(RoleChoice::Model)
            USE_GROUP -> c["group"]?.jsonPrimitive?.content?.let(RoleChoice::Group)
            USE_MAIN -> RoleChoice.SameAsMain
            USE_NONE -> RoleChoice.Off
            else -> null
        }
    }
    var r = RoleChoices()
    ModelRole.entries.forEach { role -> choice(role)?.let { c -> r.with(role, c)?.let { r = it } } }
    r = r.copy(mainFallbacks = runCatching {
        o["MainFallbacks"]?.jsonArray?.mapNotNull { el -> runCatching { el.jsonPrimitive.content }.getOrNull() }
            ?.distinct()?.take(MAX_FALLBACKS)
    }.getOrNull().orEmpty())
    val vf = runCatching {
        o["VisionFallbacks"]?.jsonArray?.mapNotNull { el -> runCatching { el.jsonPrimitive.content }.getOrNull() }
            ?.distinct()?.take(MAX_FALLBACKS)
    }.getOrNull().orEmpty()
    val lf = runCatching {
        o["LightFallbacks"]?.jsonArray?.mapNotNull { el -> runCatching { el.jsonPrimitive.content }.getOrNull() }
            ?.distinct()?.take(MAX_FALLBACKS)
    }.getOrNull().orEmpty()
    r = r.copy(visionFallbacks = vf, lightFallbacks = lf)
    return r.copy(reasoningEfforts = ModelRole.entries.mapNotNull { role ->
        val effort = runCatching { o[role.name]?.jsonObject?.get("reasoningEffort")?.jsonPrimitive?.content }.getOrNull()
        if ((r[role] is RoleChoice.Model || r[role] is RoleChoice.Group) && !effort.isNullOrBlank()) role to effort else null
    }.toMap())
}

internal fun ProviderStore.writeConfig() = writeAtomically(configFile, configJson())

internal fun ProviderStore.configJson(
    providers: List<Provider> = _providers.value,
    configs: List<ProviderConfig> = _configs.value,
    roles: RoleChoices = _roles.value,
    groups: List<ModelGroup> = _groups.value,
): String {
    val root = buildJsonObject {
        putJsonArray("services") {
            providers.forEach { p ->
                addJsonObject {
                    put("id", p.id); put("name", p.name); put("kind", p.kind.name); put("baseUrl", p.baseUrl)
                    p.sessionHeader?.let { put("sessionHeader", it) }
                    p.signIn?.let { put("signIn", it) }
                    p.nickname?.let { put("nickname", it) }
                    p.dailyTokenBudget?.let { put("dailyTokenBudget", it) }
                    if (p.serviceTiers.isNotEmpty()) putJsonObject("serviceTiers") {
                        for ((model, tier) in p.serviceTiers) put(model, tier.requestValue)
                    }
                    if (p.savedUntested) put("untested", true)
                    if (p.verifiedModels.isNotEmpty()) putJsonArray("verifiedModels") { p.verifiedModels.forEach { add(it) } }
                    if (p.contextSettings.isNotEmpty()) putJsonObject("contextSettings") {
                        for ((model, settings) in p.contextSettings) putJsonObject(model) {
                            settings.windowTokens?.let { put("windowTokens", it) }
                            settings.triggerTokens?.let { put("triggerTokens", it) }
                            settings.readTimeoutSeconds?.let { put("readTimeoutSeconds", it) }
                        }
                    }
                    if (p.visionOverrides.isNotEmpty()) putJsonObject("visionOverrides") {
                        for ((model, sees) in p.visionOverrides) put(model, sees)
                    }
                    if (p.typedModels.isNotEmpty()) putJsonArray("typedModels") { p.typedModels.forEach { add(it) } }
                    if (p.ttsModels.isNotEmpty()) putJsonArray("ttsModels") { p.ttsModels.forEach { add(it) } }
                    p.models?.let { models ->
                        putJsonArray("models") {
                            models.forEach { m ->
                                addJsonObject {
                                    put("id", m.id)
                                    if (m.displayName.isNotEmpty()) put("displayName", m.displayName)
                                    m.toolCalls?.let { put("toolCalls", it) }
                                    m.vision?.let { put("vision", it) }
                                    m.contextTokens?.let { put("contextTokens", it) }
                                    m.reasoning?.let { put("reasoning", it) }
                                    m.reasoningEfforts?.let { levels -> putJsonArray("reasoningEfforts") { levels.forEach { add(it) } } }
                                    m.thinkingTypes?.let { types -> putJsonArray("thinkingTypes") { types.forEach { add(it) } } }
                                    m.chat?.let { put("chat", it) }
                                    m.endpoint?.let { e ->
                                        putJsonObject("api") {
                                            put("protocol", e.protocol.wire); put("baseUrl", e.baseUrl)
                                            e.reasoningField?.let { put("reasoningField", it) }
                                        }
                                    }
                                    if (m.unsupportedApis.isNotEmpty()) putJsonArray("unsupportedApis") { m.unsupportedApis.forEach { add(it) } }
                                    m.protocols?.takeIf { it.isNotEmpty() }?.let { ps -> putJsonArray("protocols") { ps.forEach { add(it.wire) } } }
                                }
                            }
                        }
                    }
                }
            }
        }
        putJsonArray("providers") {
            configs.forEach { c ->
                addJsonObject {
                    put("id", c.id); put("providerId", c.providerId); put("name", c.name); put("kind", c.kind.name)
                    put("baseUrl", c.baseUrl); put("model", c.model)
                    put("toolCalls", c.capabilities.toolCalls); put("vision", c.capabilities.vision)
                    put("contextTokens", c.capabilities.contextTokens); put("reasoning", c.capabilities.reasoning)
                    put("groundingVerified", c.capabilities.groundingVerified)
                    put("promptCaching", c.capabilities.promptCaching.wire)
                }
            }
        }
        if (groups.isNotEmpty()) putJsonArray("groups") {
            groups.forEach { g ->
                addJsonObject {
                    put("id", g.id); put("name", g.name); put("strategy", g.strategy.wire); put("sticky", g.sticky)
                    if (g.raceReadOnly) put("raceReadOnly", true)
                    putJsonArray("members") {
                        g.members.forEach { m ->
                            addJsonObject {
                                put("config", m.configId); put("priority", m.priority); put("weight", m.weight)
                                if (!m.enabled) put("enabled", false)
                                m.reasoningEffort?.let { put("reasoningEffort", it) }
                                m.costRank?.let { put("costRank", it) }
                            }
                        }
                    }
                    val l = g.limits
                    if (l != GroupLimits()) putJsonObject("limits") {
                        l.requestsPerMinute?.let { put("requestsPerMinute", it) }
                        l.maxConcurrent?.let { put("maxConcurrent", it) }
                        l.dailyTokens?.let { put("dailyTokens", it) }
                        l.dailyCostMicros?.let { put("dailyCostMicros", it) }
                    }
                }
            }
        }
        putJsonObject("uses") {
            ModelRole.entries.forEach { role ->
                when (val c = roles[role]) {
                    is RoleChoice.Model -> putJsonObject(role.name) {
                        put("use", USE_MODEL); put("config", c.configId)
                        roles.reasoningEfforts[role]?.let { put("reasoningEffort", it) }
                    }
                    is RoleChoice.Group -> putJsonObject(role.name) {
                        put("use", USE_GROUP); put("group", c.groupId)
                        roles.reasoningEfforts[role]?.let { put("reasoningEffort", it) }
                    }
                    RoleChoice.SameAsMain -> putJsonObject(role.name) { put("use", USE_MAIN) }
                    RoleChoice.Off -> putJsonObject(role.name) { put("use", USE_NONE) }
                    null -> Unit
                }
            }
            if (roles.mainFallbacks.isNotEmpty()) putJsonArray("MainFallbacks") {
                roles.mainFallbacks.forEach { add(it) }
            }
            if (roles.visionFallbacks.isNotEmpty()) putJsonArray("VisionFallbacks") {
                roles.visionFallbacks.forEach { add(it) }
            }
            if (roles.lightFallbacks.isNotEmpty()) putJsonArray("LightFallbacks") {
                roles.lightFallbacks.forEach { add(it) }
            }
        }
    }
    return root.toString()
}

internal fun ProviderStore.keysJson() = buildJsonObject { keys.forEach { (id, v) -> put(id, v) } }.toString()

internal fun ProviderStore.writeAtomically(f: File, text: String) {
    val tmp = File(f.parentFile, f.name + ".tmp")
    tmp.writeText(text)
    Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal fun ProviderStore.encode(b: ByteArray) = Base64.getEncoder().encodeToString(b)

internal fun ProviderStore.decode(s: String) = Base64.getDecoder().decode(s)
