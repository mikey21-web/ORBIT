package com.orbit.assistant.chat

import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RoleChoices
import com.orbit.assistant.settings.effectiveRoles

/**
 * \u7528\u91cf\u9762\u677f\u300c\u5f53\u524d\u6a21\u578b\u300d\u533a\u8981\u663e\u793a\u7684\u5185\u5bb9:\u4e3b\u6a21\u578b\u7684\u663e\u793a\u540d,\u548c\u5b83\u76f8\u5173\u7684\u670d\u52a1\u5546(\u4f59\u989d\u6309\u670d\u52a1\u5546\u67e5)\u3002
 */
data class CurrentModelAllowance(
    val modelLabel: String,
    val providers: List<Provider>,
)

/**
 * \u4e3b\u6a21\u578b\u662f\u5177\u4f53\u6a21\u578b\u65f6\u663e\u793a\u5b83\u7684\u6a21\u578b\u6807\u8bc6\uff08\u548c\u8bbe\u7f6e\u91cc\u6a21\u578b\u884c\u7684\u53e3\u5f84\u4e00\u81f4\uff0c\u89c1 [com.orbit.assistant.settings.ui.models.ModelsCopy.modelLine]\uff1b
 * `ProviderConfig.name` \u5728 `use()` \u5efa\u7684\u914d\u7f6e\u91cc\u5c31\u662f\u670d\u52a1\u5546\u540d\uff0c\u4e0d\u80fd\u5f53\u6a21\u578b\u540d\u7528\uff09\uff0c\u4f59\u989d\u53ea\u67e5\u5b83\u670d\u52a1\u5546\u4e00\u5bb6;
 * \u662f\u6a21\u578b\u7ec4\u65f6\u663e\u793a\u7ec4\u540d,\u4f59\u989d\u6309\u542f\u7528\u6210\u5458\u7684\u670d\u52a1\u5546\u53bb\u91cd\u663e\u793a\u3002\u6ca1\u9009\u4e3b\u6a21\u578b\u3001\u5f15\u7528\u7684\u914d\u7f6e\u6216\u670d\u52a1\u5546
 * \u5df2\u4e0d\u5728(\u5220\u4e86 Key\u3001prune \u4e86\u914d\u7f6e)\u65f6\u8fd4\u56de null,\u9762\u677f\u4e0d\u663e\u793a\u8fd9\u4e2a\u533a\u3002
 */
fun currentModelAllowance(
    roles: RoleChoices, configs: List<ProviderConfig>, groups: List<ModelGroup>, providers: List<Provider>,
): CurrentModelAllowance? {
    val configId = roles.resolveConfig(ModelRole.Main)
    if (configId != null) {
        val config = configs.firstOrNull { it.id == configId } ?: return null
        val provider = providers.firstOrNull { it.id == config.providerId } ?: return null
        return CurrentModelAllowance(config.model, listOf(provider))
    }
    val groupId = roles.resolveGroup(ModelRole.Main) ?: return null
    val group = groups.firstOrNull { it.id == groupId } ?: return null
    val used = group.enabledMembers
        .mapNotNull { member -> configs.firstOrNull { it.id == member.configId } }
        .mapNotNull { config -> providers.firstOrNull { it.id == config.providerId } }
        .distinctBy { it.id }
    if (group.name.isBlank() && used.isEmpty()) return null
    return CurrentModelAllowance(group.name, used)
}

/**
 * \u672c\u5bf9\u8bdd\u6b64\u523b\u7684\u4e3b\u6a21\u578b:[mainOverride] \u662f\u5bf9\u8bdd\u81ea\u5df1\u5b58\u7684\u9009\u62e9(\u8f93\u5165\u6846\u4e0a\u65b9\u7684\u4e3b\u6a21\u578b\u5165\u53e3),\u8ddf\u4efb\u52a1\u542f\u52a8\u65f6
 * \u8d70\u540c\u4e00\u4e2a\u89e3\u6790\u5165\u53e3(`ProviderStore.effectiveRoles`)——\u9762\u677f\u663e\u793a\u7684\u6a21\u578b\u5fc5\u987b\u548c\u8fd9\u4e2a\u5bf9\u8bdd\u4e0b\u4e00\u6b21\u4efb\u52a1
 * \u771f\u6b63\u7528\u7684\u4e00\u81f4;\u9009\u62e9\u5df2\u5931\u6548(\u914d\u7f6e\u88ab\u5220\u3001\u7ec4\u4e0d\u53ef\u7528)\u65f6\u7531\u5b83\u9000\u56de\u5168\u5c40\u4e3b\u6a21\u578b\u3002
 */
fun currentModelAllowance(store: ProviderStore, mainOverride: ModelChoice? = null): CurrentModelAllowance? =
    currentModelAllowance(store.effectiveRoles(mainOverride), store.configs.value, store.groups.value, store.providers.value)
