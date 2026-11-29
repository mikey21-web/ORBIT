package com.orbit.assistant.task

import android.content.Context
import com.orbit.assistant.core.model.decision.DecisionModel
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.settings.DecisionSettings
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.lightFallbackChain
import com.orbit.assistant.settings.modelFor
import com.orbit.assistant.settings.visionFallbackChain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * \u4efb\u52a1\u4ece App \u62ff\u7684:\u6a21\u578b\u4ece\u54ea\u6765\u3001\u8bc4\u6d4b\u94a9\u5b50\u3001\u663e\u793a\u4e2d\u7684\u4efb\u52a1\u6b64\u523b\u6709\u6ca1\u6709\u5c4f\u5e55\u753b\u9762\u3002\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd,\u7531 App \u7ed9\u51fa;
 * \u6d4b\u8bd5\u6362\u6389\u91cc\u9762\u7684\u6a21\u578b\u6765\u6e90\u4e0e\u94a9\u5b50\u3002
 */
class TaskEnvironment {
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u7684\u865a\u62df\u5c4f\u7f16\u53f7;\u6ca1\u6709\u4efb\u52a1\u3001\u6216\u8fd8\u6ca1\u5efa\u8fc7\u5c4f(\u7528\u5230\u7cfb\u7edf\u547d\u4ee4\u3001\u4e8b\u4ef6\u5de5\u5177\u6216\u7b2c\u4e00\u6b21\u6253\u5f00 App \u65f6\u624d\u5efa)\u65f6\u4e3a -1\u3002 */
    val agentDisplayId = MutableStateFlow(-1)
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u5df2\u7ecf\u5728\u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u8fc7 App(\u5c4f\u5efa\u597d\u4e86\u4e0d\u7b97:\u53ea\u8dd1\u7cfb\u7edf\u547d\u4ee4\u65f6\u5c4f\u662f\u7a7a\u7684)\u3002 */
    val agentAppShown = MutableStateFlow(false)
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u6b63\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668(\u753b\u4e2d\u753b\u8981\u663e\u793a\u7f51\u9875\u753b\u9762)\u3002 */
    val webScreenOpen = MutableStateFlow(false)
    /** \u753b\u4e2d\u753b\u6709\u753b\u9762\u53ef\u770b:\u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u8fc7 App,\u6216\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668\u3002\u53ea\u5efa\u4e86\u7a7a\u5c4f\u7684\u4efb\u52a1\u4e0d\u7b97\u3002 */
    val previewOpen: Flow<Boolean> = combine(agentAppShown, webScreenOpen) { app, web -> app || web }

    // \u4e09\u4e2a\u5de5\u5382\u7684 ModelSession \u662f\u8fd9\u6b21\u8c03\u7528\u5c5e\u4e8e\u7684\u5bf9\u8bdd(ModelSession.of(\u5bf9\u8bdd id)):\u540c\u4e00\u6bb5\u5bf9\u8bdd\u91cc\u5efa\u7684\u6a21\u578b\u90fd\u7ed9\u540c\u4e00\u4e2a,
    // \u670d\u52a1\u5546\u8981\u4f1a\u8bdd\u53f7\u7684\u5c31\u7167\u5b83\u8def\u7531\u3001\u590d\u7528\u7f13\u5b58

    /** \u4e3b\u6a21\u578b\u6765\u81ea\u8bbe\u7f6e\u91cc\u7684\u6a21\u578b\u914d\u7f6e;\u6d4b\u8bd5\u53ef\u6362\u6210\u811a\u672c\u6a21\u578b\u3002 */
    @Volatile var modelFactory: (Context, ModelSession) -> ChatModel? = defaultModelFactory
    /** \u8f7b\u91cf\u6a21\u578b(\u5217\u6210\u529f\u6807\u51c6\u7b49);\u4e3a\u7a7a\u65f6\u7531\u4e3b\u6a21\u578b\u517c\u4efb\u3002\u6d4b\u8bd5\u6362\u4e3b\u6a21\u578b\u65f6\u4e00\u5e76\u6362\u6389,\u514d\u5f97\u8c03\u5230\u8bbe\u7f6e\u91cc\u7684\u771f\u6a21\u578b\u3002 */
    @Volatile var lightModelFactory: (Context, ModelSession) -> ChatModel? = defaultLightModelFactory
    /** \u89c6\u89c9\u6a21\u578b(\u6838\u67e5\u65f6\u770b\u622a\u56fe);\u8bbe\u7f6e\u91cc\u6ca1\u6709\u80fd\u770b\u56fe\u7684\u6a21\u578b\u65f6\u4e3a\u7a7a\u3002 */
    @Volatile var visionModelFactory: (Context, ModelSession) -> ChatModel? = defaultVisionModelFactory
    /** \u89c6\u89c9\u6a21\u578b\u5907\u63f4\u94fe */
    @Volatile var visionFallbackFactory: (Context, ModelSession) -> List<ChatModel> = defaultVisionFallbackFactory
    /** \u8f7b\u91cf\u6a21\u578b\u5907\u63f4\u94fe */
    @Volatile var lightFallbackFactory: (Context, ModelSession) -> List<ChatModel> = defaultLightFallbackFactory
    /** \u72ec\u7acb\u7684\u51b3\u7b56\u63a5\u53e3,\u4e0d\u5360\u4e3b/\u89c6\u89c9/\u8f7b\u91cf\u7528\u9014\u3002\u6d4b\u8bd5\u53ef\u6ce8\u5165;\u66ff\u6362\u4e3b\u6a21\u578b\u65f6\u4e0d\u9690\u5f0f\u8c03\u7528\u771f\u5b9e\u51b3\u7b56\u670d\u52a1\u3002 */
    @Volatile var decisionModelFactory: (Context) -> DecisionModel? = defaultDecisionModelFactory

    fun decisionModel(context: Context): DecisionModel? =
        if (modelFactory !== defaultModelFactory && decisionModelFactory === defaultDecisionModelFactory) null
        else decisionModelFactory(context)

    /**
     * \u4efb\u52a1\u5f00\u59cb\u552f\u4e00\u7684\u6a21\u578b\u5feb\u7167\u3002\u9ed8\u8ba4\u6765\u6e90\u6309\u5bf9\u8bdd\u8986\u76d6\u89e3\u6790\uff1b\u66ff\u6362\u4e3b\u6a21\u578b\u7684\u6d4b\u8bd5/\u8bc4\u6d4b\u5b8c\u5168\u4e0d\u89e6\u771f\u5b9e ProviderStore\uff0c
     * \u53ea\u4f7f\u7528\u663e\u5f0f\u6ce8\u5165\u7684\u5176\u4f59\u5de5\u5382\uff0c\u907f\u514d\u9ed8\u8ba4\u5de5\u5382\u5077\u5077\u56de\u8c03\u8bbe\u7f6e\u91cc\u7684\u670d\u52a1\u5546\u3002
     */
    fun modelSnapshot(context: Context, session: ModelSession, mainOverride: ModelChoice? = null): TaskModelSnapshot {
        if (modelFactory !== defaultModelFactory) {
            return TaskModelSnapshot(
                main = modelFactory(context, session),
                light = if (lightModelFactory !== defaultLightModelFactory) lightModelFactory(context, session) else null,
                vision = if (visionModelFactory !== defaultVisionModelFactory) visionModelFactory(context, session) else null,
                lightFallbacks = if (lightFallbackFactory !== defaultLightFallbackFactory) lightFallbackFactory(context, session).toList() else emptyList(),
                visionFallbacks = if (visionFallbackFactory !== defaultVisionFallbackFactory) visionFallbackFactory(context, session).toList() else emptyList(),
                routeLightSeparately = true,
                conversationChoice = mainOverride,
            )
        }
        val captured = TaskModelSnapshot.capture(ProviderStore.get(context), session, mainOverride)
        return captured.copy(
            light = if (lightModelFactory !== defaultLightModelFactory) lightModelFactory(context, session) else captured.light,
            vision = if (visionModelFactory !== defaultVisionModelFactory) visionModelFactory(context, session) else captured.vision,
            lightFallbacks = if (lightFallbackFactory !== defaultLightFallbackFactory) lightFallbackFactory(context, session).toList() else captured.lightFallbacks,
            visionFallbacks = if (visionFallbackFactory !== defaultVisionFallbackFactory) visionFallbackFactory(context, session).toList() else captured.visionFallbacks,
        )
    }

    /** \u8bc4\u6d4b\u8dd1\u5668\u7528\u7684\u94a9\u5b50;\u4ea7\u54c1\u91cc\u5168\u662f\u9ed8\u8ba4\u503c\u3002 */
    val evalHooks = EvalHooks()

    /** \u7ed9\u51fa\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u7684 Application\u3002 */
    interface Owner {
        val tasks: TaskEnvironment
    }

    companion object {
        val defaultModelFactory: (Context, ModelSession) -> ChatModel? = { c, s -> ProviderStore.get(c).modelFor(ModelRole.Main, s) }
        val defaultLightModelFactory: (Context, ModelSession) -> ChatModel? = { c, s -> ProviderStore.get(c).modelFor(ModelRole.Light, s) }
        val defaultVisionModelFactory: (Context, ModelSession) -> ChatModel? = { c, s -> ProviderStore.get(c).modelFor(ModelRole.Vision, s) }
        val defaultVisionFallbackFactory: (Context, ModelSession) -> List<ChatModel> = { c, s -> ProviderStore.get(c).visionFallbackChain(s) }
        val defaultLightFallbackFactory: (Context, ModelSession) -> List<ChatModel> = { c, s -> ProviderStore.get(c).lightFallbackChain(s) }
        val defaultDecisionModelFactory: (Context) -> DecisionModel? = { c -> DecisionSettings.get(c).createModel() }

        fun of(context: Context): TaskEnvironment = (context.applicationContext as Owner).tasks
    }
}
