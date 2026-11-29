package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.groupUsable
import com.orbit.assistant.settings.usableMainChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** \u5bf9\u8bdd\u9875\u6a21\u578b\u9762\u677f\u7684\u4e00\u9879\uff1b[choice] \u53ea\u5141\u8bb8\u5177\u4f53\u914d\u7f6e\u6216\u6a21\u578b\u7ec4\u3002 */
data class MainModelOption(
    val choice: ModelChoice,
    val title: String,
    val subtitle: String? = null,
    val group: Boolean = false,
    val memberCount: Int = 0,
)

/** chip \u7684\u663e\u793a\u72b6\u6001\uff1b\u5931\u6548\u7684 [override] \u4fdd\u7559\u7528\u4e8e\u6062\u590d/\u5ba1\u8ba1\uff0c[label] \u663e\u793a\u5b9e\u9645\u56de\u9000\u3002 */
data class MainModelUi(
    val available: Boolean = false,
    val override: ModelChoice? = null,
    val label: String? = null,
    val group: Boolean = false,
    val fallback: Boolean = false,
    val globalLabel: String? = null,
    val options: List<MainModelOption> = emptyList(),
)

interface MainModelCatalog {
    val changes: Flow<Unit>
    fun options(): List<MainModelOption>
    fun usable(choice: ModelChoice?): ModelChoice?
    fun label(choice: ModelChoice): String?
    fun globalLabel(): String?
    fun isGroup(choice: ModelChoice): Boolean
}

/** \u5168\u5c40 ProviderStore \u7684\u53ea\u8bfb\u76ee\u5f55\uff1b\u4efb\u4f55\u914d\u7f6e\u3001\u7ec4\u6216\u89d2\u8272\u53d8\u5316\u90fd\u901a\u77e5\u5f53\u524d\u5bf9\u8bdd\u91cd\u7b97\u3002 */
class ProviderMainModelCatalog(private val store: ProviderStore) : MainModelCatalog {
    override val changes: Flow<Unit> =
        combine(store.providers, store.configs, store.groups, store.roles) { _, _, _, _ -> }

    override fun options(): List<MainModelOption> {
        val providerOrder = store.providers.value.withIndex().associate { (i, p) -> p.id to i }
        val groups = store.groups.value
            .filter { store.groupUsable(it, ModelRole.Main) }
            .sortedBy { it.name }
            .map { MainModelOption(ModelChoice.Group(it.id), it.name, group = true, memberCount = it.enabledMembers.size) }
        val models = store.configs.value
            .filter { cfg -> store.usableMainChoice(ModelChoice.Model(cfg.id)) != null }
            .sortedWith(compareBy(
                { providerOrder[it.providerId] ?: Int.MAX_VALUE },
                { if (it.capabilities.toolCalls) 0 else 1 },
                { it.model },
            ))
            .map { cfg -> MainModelOption(ModelChoice.Model(cfg.id), cfg.model, store.provider(cfg.providerId)?.name) }
        return groups + models
    }

    override fun usable(choice: ModelChoice?): ModelChoice? = store.usableMainChoice(choice)

    override fun label(choice: ModelChoice): String? = when (choice) {
        is ModelChoice.Model -> store.configs.value.firstOrNull { it.id == choice.configId }?.model
        is ModelChoice.Group -> store.groups.value.firstOrNull { it.id == choice.groupId }?.name
    }

    override fun globalLabel(): String? {
        val roles = store.roles.value
        roles.resolveGroup(ModelRole.Main)?.let { id ->
            store.groups.value.firstOrNull { it.id == id }?.name?.let { return it }
        }
        return roles.resolveConfig(ModelRole.Main)?.let { id -> store.configs.value.firstOrNull { it.id == id }?.model }
    }

    override fun isGroup(choice: ModelChoice): Boolean = choice is ModelChoice.Group
}
