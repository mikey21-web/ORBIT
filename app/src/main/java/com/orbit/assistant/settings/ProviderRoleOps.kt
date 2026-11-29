package com.orbit.assistant.settings

import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.OpenAiServiceTier
import com.orbit.assistant.core.model.usage.TokenBudgetLimits
import kotlinx.serialization.json.add
import java.io.IOException

// \u670d\u52a1\u5546\u5b58\u50a8:\u7528\u9014\u9009\u62e9\u3001\u5907\u7528\u94fe\u3001\u6a21\u578b\u7ec4\u4e0e\u5404\u6a21\u578b\u8bbe\u7f6e
/**
 * \u5b9a\u4e00\u4e2a\u7528\u9014:\u7528\u6237\u9009\u4ec0\u4e48\u5c31\u662f\u4ec0\u4e48,\u4e0d\u770b\u80fd\u529b\u6807\u8bb0\u3002\u9009\u5177\u4f53\u6a21\u578b\u5f53\u4e3b\u6a21\u578b\u65f6\u628a\u5de5\u5177\u8c03\u7528\u6807\u8bb0\u8bb0\u4e3a true(\u8fd0\u884c\u65f6\u636e\u6b64\u53d1\u5de5\u5177\u5b9a\u4e49);
 * \u770b\u56fe\u6807\u8bb0\u4e0d\u6539\u5b58\u7740\u7684,\u5728 [configFor] \u91cc\u6309\u5f53\u4e0b\u7684\u9009\u62e9\u63a8\u51fa\u6765,\u6362\u8d70\u4e86\u5c31\u8ddf\u7740\u56de\u53bb\u3002\u4e4b\u540e\u6ca1\u4eba\u7528\u7684\u914d\u7f6e\u5220\u6389\u3002
 * \u914d\u7f6e\u4e0d\u5b58\u5728\u3001\u6a21\u578b\u540d\u4e3a\u7a7a\u6216\u8fd9\u4e2a\u7528\u9014\u4e0d\u63a5\u53d7\u8fd9\u79cd\u9009\u62e9(\u89c1 [RoleChoices.with])\u65f6\u8fd4\u56de false\u3002
 */
fun ProviderStore.choose(role: ModelRole, choice: RoleChoice): Boolean {
    return synchronized(this) {
        if (choice is RoleChoice.Model && configById(choice.configId)?.canUseForChat() != true) return false
        if (choice is RoleChoice.Group && !groupUsable(choice.groupId, role)) return false
        val next = _roles.value.with(role, choice) ?: return false
        if (choice is RoleChoice.Model) {
            _configs.value = _configs.value.map { c ->
                if (c.id != choice.configId) c
                else if (role == ModelRole.Main) c.copy(capabilities = c.capabilities.copy(toolCalls = true))
                else c
            }
        }
        _roles.value = next
        dropMainFromFallbacks()
        prune()
        writeConfig()
        return true
    }
}

/**
 * \u628a\u670d\u52a1\u5546 [providerId] \u4e0b\u7684 [model] \u5907\u6210\u4e00\u6761\u914d\u7f6e(\u6ca1\u6709\u5c31\u6309 [caps] \u5efa;\u5de5\u5177\u8c03\u7528\u6807\u8bb0\u8bb0\u4e3a true,\u5b83\u8981\u80fd\u5f53\u4e3b\u6a21\u578b\u7528),
 * \u8fd4\u56de\u914d\u7f6e id;\u4e0d\u6d3e\u7ed9\u4efb\u4f55\u7528\u9014\u3002\u670d\u52a1\u5546\u4e0d\u5b58\u5728\u8fd4\u56de null\u3002
 */
fun ProviderStore.ensureConfigId(providerId: String, model: String, caps: Capabilities): String? {
    return synchronized(this) {
        val p = provider(providerId) ?: return null
        val name = model.trim()
        if (name.isEmpty()) return null
        val existing = _configs.value.firstOrNull { it.providerId == p.id && it.model == name }
        if (existing != null) {
            if (!existing.capabilities.toolCalls) {
                _configs.value = _configs.value.map { c ->
                    if (c.id == existing.id) c.copy(capabilities = c.capabilities.copy(toolCalls = true)) else c
                }
                writeConfig()
            }
            return existing.id
        }
        val id = newId()
        save(ProviderConfig(id, p.kind, p.baseUrl, name, caps.copy(toolCalls = true), p.name, p.id), null)
        return id
    }
}

/** \u5907\u63f4\u94fe\u91cc\u6df7\u8fdb\u7684\u89d2\u8272\u81ea\u8eab\u914d\u7f6e\u6e05\u6389\u3002 */
internal fun ProviderStore.dropRoleFromFallbacks(role: ModelRole) {
    val roleId = _roles.value.resolve(role) ?: return
    val current = _roles.value.fallbacks(role)
    if (roleId !in current) return
    _roles.value = _roles.value.withFallbacks(role, current.filter { it != roleId })
}

internal fun ProviderStore.dropMainFromFallbacks() {
    dropRoleFromFallbacks(ModelRole.Main)
}

/** [providerId] \u4e0b\u7684 [model] \u662f\u4e0d\u662f\u5f53\u524d\u4e3b\u6a21\u578b(\u5907\u63f4\u624b\u586b\u65f6\u6321\u4e0b\u7528,MK-1 D1)\u3002 */
fun ProviderStore.isMainModel(providerId: String, model: String): Boolean =
    configFor(ModelRole.Main)?.let { it.providerId == providerId && it.model == model } == true

/**
 * \u6539\u6307\u5b9a\u89d2\u8272\u5907\u63f4\u94fe\u7684\u7b2c [slot] \u4f4d: [configId] \u4e3a null \u662f\u64a4\u6389\u8fd9\u4e00\u4f4d(\u540e\u9762\u7684\u5f80\u524d\u8865);
 * \u5df2\u5728\u94fe\u91cc\u7684\u914d\u7f6e\u662f\u79fb\u52a8\u5230\u76ee\u6807\u4f4d(\u4e0d\u91cd\u590d\u5360\u4f4d);\u65b0\u914d\u7f6e\u5728\u76ee\u6807\u4f4d\u6709\u7a7a\u4f4d\u65f6\u66ff\u6362\u3001\u94fe\u672a\u6ee1\u65f6\u63a5\u5728\u672b\u5c3e
 * (\u4e2d\u95f4\u6709\u7a7a\u69fd\u4e5f\u7167\u63a5,\u4e0d\u7559\u7a7a\u4f4d)\u3002\u94fe\u6700\u957f [MAX_FALLBACKS]\u3002
 */
fun ProviderStore.setFallback(role: ModelRole, slot: Int, configId: String?): Boolean {
    return synchronized(this) {
        if (slot < 0 || slot >= MAX_FALLBACKS) return false
        if (configId != null && configById(configId)?.canUseForChat() != true) return false
        val current = _roles.value.fallbacks(role)
        val next = when {
            configId == null -> if (slot in current.indices) current.toMutableList().apply { removeAt(slot) } else return true
            configId in current -> {
                val rest = current.filter { it != configId }
                rest.toMutableList().apply { add(minOf(slot, rest.size), configId) }
            }
            slot in current.indices -> current.toMutableList().apply { this[slot] = configId }
            current.size < MAX_FALLBACKS -> current + configId
            else -> return false
        }
        if (next == current) return true
        _roles.value = _roles.value.withFallbacks(role, next)
        dropRoleFromFallbacks(role)
        prune()
        writeConfig()
        return true
    }
}

/** \u4fdd\u6301\u65e7\u65b9\u6cd5\u7b7e\u540d\u5b8c\u5168\u517c\u5bb9 */
fun ProviderStore.setMainFallback(slot: Int, configId: String?): Boolean = synchronized(this) { setFallback(ModelRole.Main, slot, configId) }

/**
 * \u5907\u63f4\u94fe\u91cc\u7b2c [from] \u4f4d\u632a\u5230\u7b2c [to] \u4f4d,\u5176\u4f59\u6309\u539f\u6765\u7684\u5148\u540e\u6392;\u8d8a\u754c\u4e3a null,\u539f\u5730\u4e0d\u52a8\u8fd4\u56de\u539f\u94fe\u3002
 * \u7eaf\u51fd\u6570,[ProviderStore.moveFallback]\u3001\u8bed\u97f3\u5907\u63f4\u94fe(`VoiceFallbacks.moved`)\u548c\u754c\u9762\u7684\u4e0a\u79fb/\u4e0b\u79fb\u90fd\u6309\u5b83\u7b97\u3002
 */
internal fun <T> movedFallbacks(chain: List<T>, from: Int, to: Int): List<T>? {
    if (from !in chain.indices || to !in chain.indices) return null
    if (from == to) return chain
    return chain.toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * \u5728 [role] \u7684\u5907\u63f4\u94fe\u91cc\u628a\u7b2c [from] \u4f4d\u632a\u5230\u7b2c [to] \u4f4d(\u4e0a\u79fb/\u4e0b\u79fb\u662f\u76f8\u90bb\u4e24\u4f4d),\u53ea\u6539\u8fd9\u4e00\u4e2a\u7528\u9014\u7684\u94fe\u3002
 * \u8d8a\u754c\u8fd4\u56de false\u3001\u4ec0\u4e48\u4e5f\u4e0d\u6539;\u548c [setFallback] \u4e00\u6837\u5728\u9501\u91cc\u6539\u3001\u5199\u540c\u4e00\u4e2a\u914d\u7f6e\u6587\u4ef6\u3002
 */
fun ProviderStore.moveFallback(role: ModelRole, from: Int, to: Int): Boolean {
    return synchronized(this) {
        val current = _roles.value.fallbacks(role)
        val next = movedFallbacks(current, from, to) ?: return false
        if (next == current) return true
        _roles.value = _roles.value.withFallbacks(role, next)
        writeConfig()
        return true
    }
}

/** \u8fd9\u4e2a\u7ec4;\u4e0d\u5b58\u5728\u4e3a null\u3002 */
fun ProviderStore.group(id: String): ModelGroup? = _groups.value.firstOrNull { it.id == id }

/** \u8fd9\u4e2a\u7528\u9014\u7ed1\u5b9a\u7684\u7ec4;\u6ca1\u7ed1\u7ec4\u3001\u6216\u7ec4\u5df2\u4e0d\u5b58\u5728\u65f6\u4e3a null\u3002 */
fun ProviderStore.groupFor(role: ModelRole): ModelGroup? = _roles.value.resolveGroup(role)?.let(::group)

/**
 * \u7ec4\u80fd\u4e0d\u80fd\u88ab [role] \u9009\u4e2d:\u4e3b\u6a21\u578b\u8981\u6c42\u5168\u5458\u652f\u6301\u5de5\u5177,\u770b\u56fe\u8981\u6c42\u81f3\u5c11\u4e00\u4e2a\u6210\u5458\u80fd\u770b\u56fe,\u8f7b\u91cf\u4e0d\u5f3a\u5236\u3002
 * \u7ec4\u4e3a\u7a7a\u3001\u6216\u6210\u5458\u6307\u5411\u7684\u914d\u7f6e\u5df2\u7ecf\u4e0d\u5728\u65f6\u6309\u4e0d\u53ef\u7528\u7b97\u3002
 */
fun ProviderStore.groupUsable(groupId: String, role: ModelRole): Boolean =
    group(groupId)?.usableFor(role) { id -> _configs.value.firstOrNull { it.id == id }?.capabilities } == true

/** \u4e00\u4e2a\u7ec4\u80fd\u4e0d\u80fd\u7528\u4e8e\u67d0\u4e2a\u7528\u9014;UI \u7528\u5b83\u7ed9\u7ec4\u5217\u8868\u6253\u6807\u3002 */
fun ProviderStore.groupUsable(group: ModelGroup, role: ModelRole): Boolean =
    group.usableFor(role) { id -> _configs.value.firstOrNull { it.id == id }?.capabilities }

/**
 * \u65b0\u589e\u6216\u66ff\u6362\u540c id \u7684\u7ec4\u3002\u6210\u5458\u6307\u5411\u7684\u914d\u7f6e\u5fc5\u987b\u90fd\u5728;\u4e3b\u6a21\u578b\u7684\u7ec4\u5fc5\u987b\u5168\u5458\u652f\u6301\u5de5\u5177,\u770b\u56fe\u7684\u7ec4\u81f3\u5c11\u8981\u6709\u4e00\u4e2a\u80fd\u770b\u56fe\u3002
 * \u4e0d\u6ee1\u8db3\u65f6\u8fd4\u56de false,\u4e0d\u6539\u5df2\u6709\u7684\u7ec4\u3002
 */
fun ProviderStore.saveGroup(group: ModelGroup): Boolean {
    return synchronized(this) {
        if (group.members.any { m -> _configs.value.none { it.id == m.configId } }) return false
        // \u65b0\u52a0\u8fdb\u6765\u7684\u6210\u5458\u8981\u6709\u53ef\u7528\u7684\u6a21\u578b\u914d\u7f6e;\u65e7\u8bbe\u7f6e\u91cc\u5df2\u7ecf\u5728\u7ec4\u91cc\u7684\u7559\u7740,\u7531\u7528\u6237\u5728\u670d\u52a1\u5546\u8be6\u60c5\u91cc\u89e3\u51b3
        val before = group(group.id)?.members?.mapTo(hashSetOf()) { it.configId }.orEmpty()
        if (group.members.any { m -> m.configId !in before && configById(m.configId)?.canUseForChat() != true }) return false
        // \u53ea\u770b\u663e\u5f0f\u7ed1\u5b9a\u7684\u89d2\u8272;Vision/Light \u7684\u300c\u7528\u4e3b\u6a21\u578b\u300d\u4e0d\u7b97\u81ea\u5df1\u5728\u7528\u8fd9\u4e2a\u7ec4,\u4e0d\u80fd\u62ff\u5b83\u6765\u62e6\u4fdd\u5b58
        val usedRoles = ModelRole.entries.filter { role -> (_roles.value[role] as? RoleChoice.Group)?.groupId == group.id }
        if (usedRoles.any { role -> !group.usableFor(role) { id -> _configs.value.firstOrNull { it.id == id }?.capabilities } }) return false
        val i = _groups.value.indexOfFirst { it.id == group.id }
        _groups.value = if (i >= 0) _groups.value.toMutableList().also { it[i] = group } else _groups.value + group
        repairGroupRoles()
        _roles.value = _roles.value.keepOnly(_configs.value.map { it.id }.toSet(), usableGroupIds())
        prune()
        writeConfig()
        return true
    }
}

/** \u5220\u6389\u4e00\u4e2a\u7ec4;\u7528\u5b83\u5f53\u4e3b\u6a21\u578b/\u770b\u56fe/\u8f7b\u91cf\u7684\u7528\u9014\u9000\u56de\u9ed8\u8ba4\u3002\u6210\u5458\u914d\u7f6e\u6ca1\u4eba\u518d\u7528\u65f6\u4e00\u8d77\u5220\u3002 */
fun ProviderStore.deleteGroup(groupId: String) {
    synchronized(this) {
        _groups.value = _groups.value.filterNot { it.id == groupId }
        _roles.value = _roles.value.keepOnly(_configs.value.map { it.id }.toSet(), usableGroupIds())
        prune()
        writeConfig()
    }
}

/** \u5efa\u7ec4/\u52a0\u6210\u5458\u65f6\u7528:\u6709\u8fd9\u4e2a\u670d\u52a1\u5546\u7684\u8fd9\u4e2a\u6a21\u578b\u7684\u914d\u7f6e\u5c31\u590d\u7528,\u6ca1\u6709\u5c31\u6309 [caps] \u5efa\u4e00\u6761(\u4e0d\u9009\u7528\u9014)\u3002 */
fun ProviderStore.ensureConfig(providerId: String, model: String, caps: Capabilities): String? {
    return synchronized(this) {
        val p = provider(providerId) ?: return null
        if (model.isBlank()) return null
        _configs.value.firstOrNull { it.providerId == p.id && it.model == model }?.let { return it.id }
        val id = newId()
        save(ProviderConfig(id, p.kind, p.baseUrl, model, caps, p.name, p.id), null)
        return id
    }
}

internal fun ProviderStore.usableGroupIds(): Set<String> = _groups.value.filter { g ->
    g.enabledMembers.any { m -> _configs.value.any { it.id == m.configId } }
}.map { it.id }.toSet()

/** \u7ec4\u5931\u53bb\u6210\u5458\u6216\u80fd\u529b\u53d8\u5316\u540e,\u628a\u663e\u5f0f\u7ed1\u5728\u5b83\u4e0a\u9762\u3001\u5374\u5df2\u7ecf\u4e0d\u6ee1\u8db3\u89d2\u8272\u8981\u6c42\u7684\u7528\u9014\u9000\u56de\u9ed8\u8ba4\u3002 */
internal fun ProviderStore.repairGroupRoles() {
    var roles = _roles.value
    for (role in ModelRole.entries) {
        val choice = roles[role]
        if (choice !is RoleChoice.Group || groupUsable(choice.groupId, role)) continue
        roles = when (role) {
            ModelRole.Main -> roles.copy(main = null, mainGroup = null)
            ModelRole.Vision -> roles.copy(vision = RoleChoice.Off)
            ModelRole.Light -> roles.copy(light = RoleChoice.SameAsMain)
        }
    }
    _roles.value = roles
}

/** \u53ea\u6539\u8fd9\u4e2a\u7528\u9014;\u4e0d\u652f\u6301\u7684\u534f\u8bae\u3001\u8ddf\u968f\u4e3b\u6a21\u578b\u7684\u7528\u9014\u6216\u5217\u8868\u660e\u786e\u4e0d\u652f\u6301\u7684\u6863\u4f4d\u4e0d\u63a5\u53d7\u3002 */
fun ProviderStore.setReasoningEffort(role: ModelRole, effort: String?): Boolean {
    return synchronized(this) {
        if (_roles.value[role] !is RoleChoice.Model && _roles.value[role] !is RoleChoice.Group) return false
        val cfgs = groupFor(role)?.enabledMembers?.mapNotNull { m -> _configs.value.firstOrNull { it.id == m.configId } }
            ?: listOfNotNull(configFor(role))
        if (cfgs.isEmpty()) return false
        if (effort != null && cfgs.none { cfg ->
                val options = ReasoningOptions.of(cfg, listedOf(cfg))
                options != null && effort in options.levels
            }) return false
        _roles.value = _roles.value.copy(reasoningEfforts =
            if (effort == null) _roles.value.reasoningEfforts - role else _roles.value.reasoningEfforts + (role to effort))
        writeConfig()
        return true
    }
}

fun ProviderStore.setModelContext(configId: String, settings: ModelContextSettings): Boolean {
    return synchronized(this) {
        val cfg = _configs.value.firstOrNull { it.id == configId } ?: return false
        val p = provider(cfg.providerId) ?: return false
        if (!settings.validFor(cfg.capabilities.contextTokens)) return false
        val saved = if (settings == ModelContextSettings()) p.contextSettings - cfg.model
            else p.contextSettings + (cfg.model to settings)
        return saveProviderSettings(p.copy(contextSettings = saved))
    }
}

fun ProviderStore.setModelServiceTier(providerId: String, model: String, tier: OpenAiServiceTier?): Boolean {
    return synchronized(this) {
        val p = provider(providerId) ?: return false
        if (model.isBlank() || !p.supportsServiceTier(model)) return false
        val tiers = if (tier == null) p.serviceTiers - model else p.serviceTiers + (model to tier)
        return saveProviderSettings(p.copy(serviceTiers = tiers))
    }
}

/** \u4fee\u6539\u8fd9\u5bb6\u6bcf\u65e5 Token \u9884\u7b97\uff1b\u5199\u76d8\u5931\u8d25\u65f6\u4fdd\u7559\u5185\u5b58\u548c\u76d8\u4e0a\u539f\u503c\u3002 */
fun ProviderStore.setDailyTokenBudget(providerId: String, limit: Long?): Boolean {
    return synchronized(this) {
        if (limit != null && !TokenBudgetLimits.valid(limit)) return false
        val p = provider(providerId) ?: return false
        return saveProviderSettings(p.copy(dailyTokenBudget = limit))
    }
}

internal fun ProviderStore.saveProviderSettings(p: Provider): Boolean {
    val updated = _providers.value.map { if (it.id == p.id) p else it }
    try {
        writeAtomically(configFile, configJson(updated))
    } catch (_: Exception) {
        return false
    }
    _providers.value = updated
    return true
}

/** \u8bb0\u4e0b\u7528\u6237\u8bf4\u7684 [model] \u80fd\u4e0d\u80fd\u770b\u56fe(\u89c1 [Provider.visionOverrides]);\u670d\u52a1\u5546\u4e0d\u5b58\u5728\u65f6\u8fd4\u56de false\u3002 */
fun ProviderStore.setModelVision(providerId: String, model: String, sees: Boolean): Boolean {
    return synchronized(this) {
        val p = provider(providerId) ?: return false
        _providers.value = _providers.value.map { if (it.id == p.id) p.copy(visionOverrides = p.visionOverrides + (model to sees)) else it }
        writeConfig()
        return true
    }
}

internal fun ProviderStore.saveRoleSelection(
    providers: List<Provider>, configs: List<ProviderConfig>, roles: RoleChoices, groups: List<ModelGroup> = _groups.value,
): Boolean {
    try {
        writeAtomically(configFile, configJson(providers, configs, roles, groups))
    } catch (_: IOException) {
        return false
    }
    _providers.value = providers
    _configs.value = configs
    _groups.value = groups
    _roles.value = roles
    return true
}

/** \u770b\u56fe\u6a21\u578b\u7684\u300c\u770b\u56fe\u5b9a\u4f4d\u5df2\u9a8c\u8bc1\u300d(\u5f00\u53d1\u8005\u9009\u9879\u91cc\u6539);\u770b\u56fe\u7528\u4e3b\u6a21\u578b\u65f6\u6539\u7684\u662f\u4e3b\u6a21\u578b\u90a3\u6761\u914d\u7f6e\u3002\u6ca1\u6709\u770b\u56fe\u6a21\u578b\u65f6\u4e0d\u52a8\u3002 */
fun ProviderStore.setVisionGroundingVerified(verified: Boolean) {
    synchronized(this) {
        // \u770b\u56fe\u662f\u5177\u4f53\u6a21\u578b\u65f6\u6539\u90a3\u4e00\u6761;\u662f\u7ec4(\u542b\u300c\u7528\u4e3b\u6a21\u578b\u300d\u8ddf\u5230\u4e3b\u7ec4)\u65f6\u6539\u7ec4\u91cc\u6240\u6709\u542f\u7528\u6210\u5458
        val ids = _roles.value.resolveConfig(ModelRole.Vision)?.let { setOf(it) }
            ?: groupFor(ModelRole.Vision)?.enabledMembers?.map { it.configId }?.toSet()
            ?: return
        _configs.value = _configs.value.map { c ->
            if (c.id in ids) c.copy(capabilities = c.capabilities.copy(groundingVerified = verified)) else c
        }
        writeConfig()
    }
}
