package com.orbit.assistant.task

import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.effectiveRoles
import com.orbit.assistant.settings.lightFallbackChain
import com.orbit.assistant.settings.mainFallbackChain
import com.orbit.assistant.settings.mainProviderId
import com.orbit.assistant.settings.modelFor
import com.orbit.assistant.settings.untestedMainProvider
import com.orbit.assistant.settings.usableMainChoice
import com.orbit.assistant.settings.visionFallbackChain

/** \u4e00\u6b21\u4efb\u52a1\u4e0d\u53ef\u53d8\u7684\u6a21\u578b\u8def\u7531\uff1b\u4efb\u52a1\u5f00\u59cb\u540e\u8bbe\u7f6e\u6216\u5bf9\u8bdd\u8986\u76d6\u518d\u53d8\u4e5f\u4e0d\u4f1a\u6539\u8fd9\u4efd\u5b9e\u4f8b\u3002 */
data class TaskModelSnapshot(
    val main: ChatModel?,
    val light: ChatModel?,
    val vision: ChatModel?,
    val mainFallbacks: List<ChatModel> = emptyList(),
    val mainProviderIds: List<String?> = emptyList(),
    val lightFallbacks: List<ChatModel> = emptyList(),
    val visionFallbacks: List<ChatModel> = emptyList(),
    val retestProvider: Provider? = null,
    val routeLightSeparately: Boolean = true,
    val conversationChoice: ModelChoice? = null,
) {
    companion object {
        /** \u5728\u540c\u4e00\u4e2a ProviderStore \u9501\u5185\u89e3\u6790\u4e00\u6b21\u5b8c\u6574\u8def\u7531\uff0c\u907f\u514d\u8bbe\u7f6e\u5199\u5165\u62fc\u51fa\u534a\u65b0\u534a\u65e7\u7684\u5feb\u7167\u3002 */
        fun capture(store: ProviderStore, session: ModelSession, mainOverride: ModelChoice? = null): TaskModelSnapshot =
            synchronized(store) {
                val choices = store.effectiveRoles(mainOverride)
                val (mainFallbacks, fallbackProviders) = store.mainFallbackChain(session, mainOverride)
                TaskModelSnapshot(
                    main = store.modelFor(ModelRole.Main, session, mainOverride),
                    light = store.modelFor(ModelRole.Light, session, mainOverride),
                    vision = store.modelFor(ModelRole.Vision, session, mainOverride),
                    mainFallbacks = mainFallbacks.toList(),
                    mainProviderIds = (listOf(store.mainProviderId(mainOverride)) + fallbackProviders).toList(),
                    lightFallbacks = store.lightFallbackChain(session, mainOverride).toList(),
                    visionFallbacks = store.visionFallbackChain(session, mainOverride).toList(),
                    retestProvider = store.untestedMainProvider(mainOverride),
                    routeLightSeparately = !choices.sameModel(ModelRole.Main, ModelRole.Light),
                    conversationChoice = store.usableMainChoice(mainOverride),
                )
            }
    }
}
