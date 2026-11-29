package com.orbit.assistant.settings

import com.orbit.assistant.core.model.ListedModel
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// \u670d\u52a1\u5546\u5b58\u50a8:\u8fde\u63a5\u3001\u8bb0\u4f4f\u6a21\u578b\u3001\u9a8c\u8bc1\u72b6\u6001\u4e0e\u79fb\u9664\u670d\u52a1\u5546
/**
 * \u65b0\u589e\u6216\u66ff\u6362\u540c id \u7684\u6a21\u578b\u914d\u7f6e(\u65b0\u589e\u7684\u8981\u518d\u4ea4\u7ed9 [choose],\u5426\u5219\u4e0b\u6b21\u8bfb\u5165\u65f6\u6ca1\u4eba\u7528\u4f1a\u88ab\u5220\u6389)\u3002
 * \u914d\u7f6e\u6302\u5230 [ProviderConfig.providerId] \u6307\u7684\u670d\u52a1\u5546\u4e0b(\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u3001\u540d\u5b57\u4ee5\u670d\u52a1\u5546\u7684\u4e3a\u51c6);
 * \u6ca1\u6307\u6216\u6307\u7684\u4e0d\u5b58\u5728,\u5c31\u6309\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u548c\u540d\u5b57\u627e\u5bf9\u5e94\u7684\u670d\u52a1\u5546,\u627e\u4e0d\u5230\u65b0\u5efa\u4e00\u4e2a\u3002
 * [apiKey] \u662f\u90a3\u4e2a\u670d\u52a1\u5546\u7684 Key:null \u8868\u793a\u4e0d\u6539,\u7a7a\u4e32\u8868\u793a\u6e05\u9664\u3002
 */
fun ProviderStore.save(cfg: ProviderConfig, apiKey: String?) {
    synchronized(this) {
        val p = provider(cfg.providerId) ?: findOrAddProvider(ProviderConnection.displayName(cfg), cfg.kind, cfg.baseUrl)
        val attached = cfg.copy(providerId = p.id, kind = p.kind, baseUrl = p.baseUrl, name = p.name)
        val list = _configs.value
        val i = list.indexOfFirst { it.id == cfg.id }
        if (attached.id in _roles.value.referenced && !attached.canUseForChat()) {
            require(list.getOrNull(i)?.let { it.providerId == p.id && it.model == attached.model } == true)
        }
        _configs.value = if (i >= 0) list.toMutableList().also { it[i] = attached } else list + attached
        if (apiKey != null) setKey(p.id, apiKey)
        writeConfig()
    }
}

/**
 * \u300c\u6d4b\u8bd5\u5e76\u4fdd\u5b58\u300d\u8fde\u4e0a\u4e86\u4e00\u4e2a\u670d\u52a1\u5546:\u5b58\u4e0b\u5b83(\u540d\u5b57\u3001\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u3001Key)\u548c\u5217\u51fa\u7684\u6a21\u578b\u3002
 * \u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u548c\u540d\u5b57\u90fd\u76f8\u540c\u7684\u670d\u52a1\u5546\u5df2\u7ecf\u6709\u4e86,\u5c31\u66f4\u65b0\u90a3\u4e00\u4e2a(\u6362 Key\u3001\u6362\u5217\u8868),\u4e0d\u91cd\u590d\u6dfb\u52a0\u3002
 * [apiKey] \u4e3a null \u65f6\u4e0d\u6539\u5df2\u5b58\u7684 Key\u3002[verified] \u662f\u8fd9\u6b21\u8bd5\u8c03\u7528\u5f97\u5230\u56de\u590d\u7684\u6a21\u578b\u540d,\u8bb0\u8fdb [Provider.verifiedModels];
 * [typed] \u662f\u5176\u4e2d\u7528\u6237\u624b\u586b\u7684,\u8bb0\u8fdb [Provider.typedModels]\u3002
 * [signIn] \u662f Key \u7684\u6765\u5386(\u89c1 [Provider.signIn]):\u7528\u6237\u81ea\u5df1\u586b Key \u7684\u4e3a null,\u6388\u6743\u6765\u7684\u4e3a\u90a3\u4e00\u5bb6\u7684\u6807\u8bb0\u3002
 * \u4e24\u79cd\u6765\u5386\u5404\u662f\u5404\u7684\u670d\u52a1\u5546(\u5730\u5740\u3001\u540d\u5b57\u4e00\u6837\u4e5f\u4e0d\u5408\u5e76):\u6388\u6743\u4e0d\u4f1a\u9876\u6389\u7528\u6237\u81ea\u5df1\u586b\u7684 Key,\u9000\u51fa\u767b\u5f55\u4e5f\u53ea\u5220\u6388\u6743\u6765\u7684\u90a3\u628a\u3002
 * [untested] \u4e3a\u771f\u662f\u7528\u6237\u8df3\u8fc7\u6d4b\u8bd5\u76f4\u63a5\u5b58\u4e0b\u7684(\u89c1 [Provider.savedUntested]):\u4e00\u4e2a\u6a21\u578b\u90fd\u6ca1\u5217\u3001\u4e5f\u6ca1\u8bd5\u8c03\u7528\u3002
 * \u5df2\u7ecf\u6709\u8fd9\u4e00\u5bb6\u3001\u800c\u4e14\u5b83\u5217\u8fc7\u6a21\u578b\u6216\u6838\u5b9e\u8fc7\u65f6,\u4e0d\u4f1a\u56e0\u4e3a\u8fd9\u4e2a\u53c2\u6570\u88ab\u91cd\u65b0\u6807\u6210\u6ca1\u6d4b\u8fc7\u3002
 */
fun ProviderStore.connect(
    name: String, kind: ProviderConfig.Kind, baseUrl: String, apiKey: String?, models: List<ListedModel>,
    sessionHeader: String? = ProviderPresets.forBaseUrl(baseUrl)?.sessionHeader,
    verified: Set<String> = emptySet(),
    signIn: String? = null,
    typed: Set<String> = emptySet(),
    untested: Boolean = false,
    nickname: String? = null,
): Provider {
    return synchronized(this) {
        val found = findOrAddProvider(name, kind, baseUrl, signIn)
        // \u8df3\u8fc7\u6d4b\u8bd5\u65f6\u6ca1\u6709\u5217\u8868\u53ef\u5b58:\u8fd9\u5bb6\u4e4b\u524d\u5217\u8fc7\u7684\u7559\u7740,\u4e0d\u8981\u7528\u7a7a\u8868\u628a\u5df2\u6709\u7684\u5217\u8868\u76d6\u6389
        val listed = if (untested && models.isEmpty()) found.models ?: models else models
        val p = found.copy(
            models = listed, sessionHeader = sessionHeader,
            verifiedModels = found.verifiedModels + verified, typedModels = found.typedModels + typed,
            // \u8fd9\u6b21\u6ca1\u6d4b\u3001\u8fd9\u5bb6\u4e5f\u6ca1\u6709\u6838\u5b9e\u8fc7\u7684\u6a21\u578b\u3001\u4e5f\u6ca1\u5217\u8fc7\u5217\u8868,\u624d\u662f\u300c\u6ca1\u6d4b\u8fc7\u300d;\u522b\u7684\u60c5\u51b5\u4e00\u5f8b\u6309\u6d4b\u8fc7
            savedUntested = untested && verified.isEmpty() && found.verifiedModels.isEmpty() && listed.isEmpty(),
            // \u8fd9\u6b21\u6ca1\u586b\u5907\u6ce8\u5c31\u7559\u7740\u539f\u6765\u7684;\u5907\u6ce8\u4e0d\u53c2\u4e0e\u627e\u540c\u4e00\u5bb6(\u89c1 [Provider.nickname])
            nickname = Provider.cleanNickname(nickname) ?: found.nickname,
        )
        _providers.value = _providers.value.map { if (it.id == p.id) p else it }
        repairUnavailableReasoningEfforts()
        if (apiKey != null) setKey(p.id, apiKey)
        writeConfig()
        return p
    }
}

/** \u6539\u8fd9\u5bb6\u7684\u5907\u6ce8(\u89c1 [Provider.nickname]);\u7a7a\u7684\u5c31\u662f\u53bb\u6389\u5907\u6ce8\u3002\u548c\u5176\u5b83\u6539\u52a8\u4e00\u6837\u5728\u9501\u91cc\u6539\u3001\u5199\u540c\u4e00\u4e2a\u914d\u7f6e\u6587\u4ef6\u3002 */
fun ProviderStore.setProviderNickname(providerId: String, nickname: String?) {
    synchronized(this) {
        val p = provider(providerId) ?: return
        val clean = Provider.cleanNickname(nickname)
        if (p.nickname == clean) return
        _providers.value = _providers.value.map {
            if (it.id == providerId) it.copy(nickname = clean) else it
        }
        writeConfig()
    }
}

/** \u8bb0\u4e0b\u670d\u52a1\u5546\u6700\u8fd1\u4e00\u6b21\u5217\u51fa\u7684\u6a21\u578b\u3002\u5217\u51fa\u6765\u4e86,\u5c31\u8bf4\u660e\u300c\u6ca1\u6d4b\u8fc7\u300d\u4e0d\u518d\u6210\u7acb(\u8df3\u8fc7\u6d4b\u8bd5\u5b58\u4e0b\u7684\u90a3\u5bb6\u5728\u8fd9\u91cc\u6e05\u6389\u6807\u8bb0)\u3002 */
fun ProviderStore.rememberModels(providerId: String, models: List<ListedModel>) {
    synchronized(this) {
        if (provider(providerId) == null) return
        _providers.value = _providers.value.map {
            if (it.id == providerId) it.copy(models = models, savedUntested = false) else it
        }
        repairUnavailableReasoningEfforts()
        writeConfig()
    }
}

/**
 * \u8bb0\u4e0b [model] \u5728\u8fd9\u5bb6\u8bd5\u8c03\u7528\u5f97\u5230\u4e86\u56de\u590d(\u89c1 [Provider.verifiedModels])\u3002
 * \u8bd5\u901a\u8fc7\u4e86\u5c31\u8bf4\u660e\u300c\u6ca1\u6d4b\u8fc7\u300d\u4e0d\u518d\u6210\u7acb,\u8df3\u8fc7\u6d4b\u8bd5\u5b58\u4e0b\u7684\u90a3\u5bb6\u5728\u8fd9\u91cc\u6e05\u6389\u6807\u8bb0——\u8fd9\u4e2a\u6a21\u578b\u672c\u6765\u5c31\u5728
 * [Provider.verifiedModels] \u91cc\u65f6\u4e5f\u8981\u6e05,\u4e0d\u80fd\u76f4\u63a5\u8fd4\u56de\u3002
 */
fun ProviderStore.markVerified(providerId: String, model: String) {
    synchronized(this) {
        val p = provider(providerId) ?: return
        if (model in p.verifiedModels && !p.savedUntested) return
        _providers.value = _providers.value.map {
            if (it.id == providerId) it.copy(verifiedModels = it.verifiedModels + model, savedUntested = false) else it
        }
        writeConfig()
    }
}

/** \u8bb0\u4e0b\u7528\u6237\u5728\u8fd9\u5bb6\u624b\u586b\u7684 [model](\u89c1 [Provider.typedModels])\u3002 */
fun ProviderStore.markTyped(providerId: String, model: String) {
    synchronized(this) {
        val p = provider(providerId) ?: return
        if (model in p.typedModels) return
        _providers.value = _providers.value.map { if (it.id == providerId) it.copy(typedModels = it.typedModels + model) else it }
        writeConfig()
    }
}

/**
 * \u5220\u6389\u4e00\u4e2a\u670d\u52a1\u5546:\u5b83\u4e0b\u9762\u7684\u6a21\u578b\u914d\u7f6e\u548c Key \u4e00\u8d77\u5220\u3002\u7528\u7740\u5b83\u7684\u7528\u9014\u9000\u56de\u9ed8\u8ba4(\u4e3b\u6a21\u578b\u53d8\u6210\u6ca1\u9009,\u770b\u56fe\u4e0d\u7528,\u8f7b\u91cf\u7528\u4e3b\u6a21\u578b);
 * \u754c\u9762\u4e0a\u5220\u9664\u524d\u5df2\u7ecf\u8bf4\u660e\u54ea\u4e9b\u7528\u9014\u8981\u91cd\u65b0\u9009\u3002\u5220\u7684\u662f ChatGPT \u7684,\u8fde\u6ce8\u518c\u5230\u7684 client_id \u4e00\u8d77\u5fd8\u6389(\u672c\u673a\u6807\u8bc6\u7559\u7740):
 * \u4e0b\u6b21\u767b\u5f55\u91cd\u65b0\u6ce8\u518c,\u53ef\u4ee5\u6362\u4e00\u4e2a\u8d26\u53f7\u3002
 */
fun ProviderStore.removeProvider(providerId: String) {
    synchronized(this) {
        if (provider(providerId)?.kind == ProviderConfig.Kind.ChatGpt) {
            writeAtomically(chatGptHostFile, buildJsonObject { put("hostId", chatGptRegistration().first) }.toString())
        }
        _providers.value = _providers.value.filterNot { it.id == providerId }
        val gone = _configs.value.filter { it.providerId == providerId }.map { it.id }.toSet()
        _configs.value = _configs.value.filterNot { it.providerId == providerId }
        // \u7ec4\u5931\u53bb\u8fd9\u4e9b\u6210\u5458;\u6210\u5458\u5168\u6ca1\u4e86\u7684\u7ec4\u5220\u6389,\u7528\u5b83\u7684\u7528\u9014\u9000\u56de\u9ed8\u8ba4
        _groups.value = _groups.value
            .map { g -> g.copy(members = g.members.filterNot { it.configId in gone }) }
            .filter { it.members.isNotEmpty() }
        repairGroupRoles()
        _roles.value = _roles.value.keepOnly(_configs.value.map { it.id }.toSet(), usableGroupIds())
        prune()
        if (providerId in keys) setKey(providerId, "")
        _providerKeyRevisions.value -= providerId
        writeConfig()
    }
}

internal fun ProviderStore.findOrAddProvider(name: String, kind: ProviderConfig.Kind, baseUrl: String, signIn: String? = null): Provider {
    val key = ProviderConnection.keyOf(kind, baseUrl, name)
    _providers.value.firstOrNull { it.key == key && it.signIn == signIn }?.let { return it }
    val p = Provider(newId(), name.trim(), kind, baseUrl.trim(), signIn = signIn)
    _providers.value = _providers.value + p
    return p
}
