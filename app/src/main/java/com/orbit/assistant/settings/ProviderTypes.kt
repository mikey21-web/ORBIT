package com.orbit.assistant.settings

import com.orbit.assistant.core.agent.ContextLimits
import com.orbit.assistant.core.model.chatgpt.ChatGptSession
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ClientHeaders
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelEndpoint
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelProtocol
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.OpenAiServiceTier
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * \u4e00\u4e2a\u6a21\u578b\u63a5\u5165:\u5c5e\u4e8e\u54ea\u4e2a\u670d\u52a1\u5546([providerId])\u3001\u6a21\u578b\u540d\u3001\u80fd\u529b\u3002\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u548c\u540d\u5b57\u7167\u6284\u6240\u5c5e\u670d\u52a1\u5546(\u5efa\u6a21\u578b\u65f6\u7528);
 * Key \u5b58\u5728\u670d\u52a1\u5546\u4e0a\u3002\u8fd9\u662f\u5b58\u50a8\u5185\u90e8\u7684\u4e00\u5c42:\u7528\u6237\u9009\u300c\u54ea\u4e2a\u7528\u9014\u7528\u54ea\u4e2a\u6a21\u578b\u300d\u6216\u628a\u6a21\u578b\u52a0\u8fdb\u7ec4,\u914d\u7f6e\u968f\u9009\u62e9\u5efa;\u6ca1\u4eba\u7528\u3001\u4e5f\u4e0d\u5728\u4efb\u4f55\u7ec4\u91cc\u5c31\u5220\u3002
 */
data class ProviderConfig(
    val id: String,
    val kind: Kind,
    val baseUrl: String,
    val model: String,
    val capabilities: Capabilities,
    /** \u754c\u9762\u4e0a\u663e\u793a\u7684\u540d\u5b57\u3002 */
    val name: String = "",
    /** \u6240\u5c5e [Provider] \u7684 id;\u4e3a\u7a7a\u65f6\u7531 [ProviderStore.save] \u6309\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u548c\u540d\u5b57\u5f52\u5230\u5bf9\u5e94\u670d\u52a1\u5546\u3002 */
    val providerId: String = "",
) {
    /**
     * \u63a5\u53e3\u7c7b\u578b\u3002[OpenAiResponses] \u7528\u5728\u6a21\u578b\u5217\u8868\u7ed9\u67d0\u4e2a\u6a21\u578b\u5199\u660e Responses \u534f\u8bae\u65f6\u3001\u9884\u8bbe\u300cOpenAI\u300d,\u4ee5\u53ca\u6dfb\u52a0\u81ea\u5b9a\u4e49\u670d\u52a1\u5546\u65f6\u9009\u4e86\u5b83;
     * [ChatGpt] \u662f\u7528 ChatGPT \u8d26\u53f7\u767b\u5f55\u3001\u7528\u5957\u9910\u989d\u5ea6\u8c03\u7528\u7684\u90a3\u4e00\u5bb6:\u51ed\u636e\u662f\u767b\u5f55(\u89c1 [ChatGptSession]),\u4e0d\u662f API Key\u3002
     * [Xai] \u540c\u6837\u662f\u8d26\u53f7\u767b\u5f55(\u8bbe\u5907\u7801),\u51ed\u636e\u662f\u767b\u5f55\u4e0d\u662f API Key,\u8c03\u7528 xAI \u81ea\u5df1\u7684 Responses \u63a5\u53e3\u3002
     */
    enum class Kind {
        OpenAiCompat, Anthropic, Gemini, OpenAiResponses, ChatGpt, Xai;

        /**
         * \u8fd9\u4e2a\u63a5\u53e3\u7c7b\u578b\u53d1\u8bf7\u6c42\u8d70\u54ea\u79cd\u534f\u8bae\u3002\u7528\u5b83\u7b5b\u6389\u63a5\u53e3\u5199\u660e\u4e86\u4e0d\u652f\u6301\u7684\u6a21\u578b,\u89c1 [com.orbit.assistant.settings.ui.models.ModelSetupViewModel]
         * \u7684\u8bd5\u8c03\u7528\u3002\u8d26\u53f7\u767b\u5f55\u7684\u4e24\u5bb6(ChatGpt\u3001Xai)\u90fd\u8d70 Responses;\u8fd9\u4e24\u5bb6\u4e0d\u8d70\u90a3\u5f20\u8868\u5355\u7684\u8bd5\u8c03\u7528(\u767b\u5f55\u65f6\u5df2\u7ecf\u6838\u5bf9\u8fc7),
         * \u6240\u4ee5\u8fd9\u91cc\u53ea\u6c42\u5199\u5bf9,\u4e0d\u5f71\u54cd\u7b5b\u8c01\u3002
         */
        val protocol: ModelProtocol
            get() = when (this) {
                OpenAiCompat -> ModelProtocol.ChatCompletions
                Anthropic -> ModelProtocol.Messages
                Gemini -> ModelProtocol.GenerateContent
                OpenAiResponses, ChatGpt, Xai -> ModelProtocol.Responses
            }

        companion object {
            /** \u6a21\u578b\u5355\u72ec\u6307\u5b9a\u7684\u534f\u8bae\u7528\u54ea\u79cd\u63a5\u53e3\u7c7b\u578b\u7684\u9002\u914d\u5668\u3002 */
            fun of(protocol: ModelProtocol): Kind = when (protocol) {
                ModelProtocol.ChatCompletions -> OpenAiCompat
                ModelProtocol.Messages -> Anthropic
                ModelProtocol.GenerateContent -> Gemini
                ModelProtocol.Responses -> OpenAiResponses
            }

            /** \u6dfb\u52a0\u81ea\u5b9a\u4e49\u670d\u52a1\u5546\u65f6\u53ef\u9009\u7684\u63a5\u53e3\u7c7b\u578b(\u586b\u5730\u5740\u548c API Key \u7684)\u3002Responses \u6392\u6700\u540e,\u548c README \u91cc\u7684\u6b21\u5e8f\u4e00\u81f4\u3002 */
            val withApiKey: List<Kind> = listOf(OpenAiCompat, Anthropic, Gemini, OpenAiResponses)
        }
    }
}

/**
 * \u4e00\u4e2a\u5df2\u8fde\u63a5\u7684\u670d\u52a1\u5546:\u540d\u5b57\u3001\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740;Key \u5355\u72ec\u52a0\u5bc6\u4fdd\u5b58\u3002
 * [models] \u662f\u6700\u8fd1\u4e00\u6b21\u5217\u51fa\u7684\u6a21\u578b(\u300c\u6d4b\u8bd5\u5e76\u4fdd\u5b58\u300d\u6216\u5237\u65b0\u65f6\u8bb0\u4e0b,\u548c\u914d\u7f6e\u5b58\u5728\u540c\u4e00\u4e2a\u6587\u4ef6\u91cc);
 * \u4e3a null \u8868\u793a\u8fd8\u6ca1\u5217\u8fc7,\u7a7a\u5217\u8868\u8868\u793a\u5217\u8fc7\u4f46\u670d\u52a1\u4e0d\u63d0\u4f9b\u5217\u8868(\u6216\u4e00\u4e2a\u4e5f\u6ca1\u6709)\u3002
 * [sessionHeader] \u662f\u5b83\u8981\u6c42\u653e\u5bf9\u8bdd\u4f1a\u8bdd\u53f7\u7684\u8bf7\u6c42\u5934\u540d(\u6765\u81ea\u9884\u8bbe,\u89c1 [ProviderPreset.sessionHeader]);\u4e0d\u8981\u7684\u4e3a null\u3002
 * [verifiedModels] \u662f\u5728\u8fd9\u5bb6\u8bd5\u8c03\u7528(\u89c1 [ProviderStore.probe])\u5f97\u5230\u8fc7\u56de\u590d\u7684\u6a21\u578b\u540d:\u4e0d\u63d0\u4f9b\u5217\u8868\u7684\u670d\u52a1\u5546,\u6a21\u578b\u540d\u662f\u624b\u586b\u7684,
 * \u6ca1\u5728\u8fd9\u91cc\u7684\u5c31\u6ca1\u6838\u5b9e\u8fc7(\u65e7\u7248\u672c\u5b58\u4e0b\u7684\u90fd\u6ca1\u6709,\u90a3\u65f6\u4e0d\u63d0\u4f9b\u5217\u8868\u7684\u670d\u52a1\u5546\u4e0d\u8bd5\u8c03\u7528)\u3002
 * [typedModels] \u662f\u7528\u6237\u624b\u586b\u3001\u8bd5\u8c03\u7528\u901a\u8fc7\u540e\u52a0\u8fdb\u6765\u7684\u6a21\u578b\u540d(\u5217\u8868\u91cc\u6ca1\u6709\u3001\u6216\u8fd9\u5bb6\u5217\u4e0d\u51fa\u6a21\u578b):\u5237\u65b0\u5217\u8868\u4e0d\u4e22,\u9009\u6a21\u578b\u65f6\u6807\u300c\u624b\u586b\u300d\u3002
 * [savedUntested] \u662f\u7528\u6237\u8df3\u8fc7\u6d4b\u8bd5\u76f4\u63a5\u5b58\u4e0b\u7684\u4e00\u5bb6(\u89c1 [ProviderStore.connect]):\u65e2\u6ca1\u5217\u8fc7\u6a21\u578b\u3001\u4e5f\u6ca1\u8bd5\u8c03\u7528\u8fc7,
 * \u6240\u4ee5 [models] \u662f\u7a7a\u5217\u8868\u3001[verifiedModels] \u662f\u7a7a\u7684,\u4f46\u90a3\u4e9b\u300c\u8fd9\u5bb6\u4e0d\u63d0\u4f9b\u5217\u8868\u300d\u7684\u8bf4\u6cd5\u5bf9\u5b83\u4e0d\u6210\u7acb\u3002
 * \u4e4b\u540e\u6210\u529f\u5217\u8fc7\u4e00\u6b21\u6a21\u578b\u6216\u8bd5\u901a\u8fc7\u4e00\u6b21\u5c31\u6e05\u6389(\u89c1 [ProviderStore.rememberModels]\u3001[ProviderStore.markVerified])\u3002
 */
data class Provider(
    val id: String,
    val name: String,
    val kind: ProviderConfig.Kind,
    val baseUrl: String,
    val models: List<ListedModel>? = null,
    val sessionHeader: String? = null,
    val verifiedModels: Set<String> = emptySet(),
    val typedModels: Set<String> = emptySet(),
    /**
     * Key \u662f\u600e\u4e48\u6765\u7684:\u7528\u8d26\u53f7\u6388\u6743\u6362\u6765\u7684(\u76ee\u524d\u53ea\u6709 [ProviderStore.OPENROUTER_SIGN_IN])\u4e3a\u90a3\u4e00\u5bb6\u7684\u6807\u8bb0,\u7528\u6237\u81ea\u5df1\u586b\u7684\u4e3a null\u3002
     * \u6807\u4e86\u7684\u670d\u52a1\u5546\u8be6\u60c5\u91cc\u662f\u8d26\u53f7\u767b\u5f55\u7684\u6837\u5b50(\u9000\u51fa\u767b\u5f55\u3001\u5230\u5bf9\u65b9\u9875\u9762\u5220 Key),\u4e0d\u662f\u300c\u66f4\u6362 Key\u300d\u3002
     */
    val signIn: String? = null,
    val savedUntested: Boolean = false,
    /** \u6309\u6a21\u578b\u540d\u4fdd\u7559\uff0c\u7528\u9014\u5207\u6362\u540e\u4e5f\u80fd\u627e\u56de\u3002 */
    val contextSettings: Map<String, ModelContextSettings> = emptyMap(),
    /** \u7528\u6237\u8bf4\u7684\u67d0\u4e2a\u6a21\u578b\u80fd\u4e0d\u80fd\u770b\u56fe(\u6309\u6a21\u578b\u540d):\u6bd4\u5217\u8868\u548c\u9884\u8bbe\u521d\u503c\u90fd\u7b97\u6570,\u89c1 [ModelOptions.seesImages]\u3002 */
    val visionOverrides: Map<String, Boolean> = emptyMap(),
    /** \u8fd9\u5bb6\u6bcf\u5929\u6240\u6709\u6a21\u578b\u3001\u7528\u9014\u5408\u8ba1\u7684\u5df2\u62a5\u544a Token \u9884\u7b97\uff1bnull \u4e0d\u9650\u5236\u3002 */
    val dailyTokenBudget: Long? = null,
    /** OpenAI \u76f4\u8fde\u548c ChatGPT \u767b\u5f55\u7684\u901f\u5ea6\u6863\u4f4d\uff0c\u6309\u6a21\u578b\u540d\u4fdd\u5b58\u3002 */
    val serviceTiers: Map<String, OpenAiServiceTier> = emptyMap(),
    /** \u7528\u6237\u6807\u4e3a TTS \u7684\u6a21\u578b\u540d\uff0c\u72ec\u7acb\u4e8e\u5bf9\u8bdd\u7528\u9014\u548c\u670d\u52a1\u5546\u6a21\u578b\u5217\u8868\u3002 */
    val ttsModels: Set<String> = emptySet(),
    /**
     * \u7528\u6237\u7ed9\u8fd9\u4e2a\u8d26\u53f7\u8d77\u7684\u5907\u6ce8(\u5982\u300c\u5de5\u4f5c\u300d\u300c\u4e2a\u4eba\u300d),\u53ea\u7528\u6765\u663e\u793a,\u754c\u9762\u4e0a\u5199\u6210\u300c\u540d\u5b57(\u5907\u6ce8)\u300d(\u89c1 ModelsCopy.providerName)\u3002
     * \u4e0d\u8fdb [key]\u3001\u4e0d\u8fdb id,\u4e5f\u4e0d\u53c2\u4e0e\u627e\u540c\u4e00\u5bb6\u670d\u52a1\u5546:\u6539\u5907\u6ce8\u4e0d\u4f1a\u65b0\u5efa\u670d\u52a1\u5546,\u4e5f\u78b0\u4e0d\u5230 Key\u3002\u6ca1\u8d77\u4e3a null;\u5b58\u4e4b\u524d\u7ecf [cleanNickname]\u3002
     */
    val nickname: String? = null,
) {
    val key: String get() = ProviderConnection.keyOf(kind, baseUrl, name)

    companion object {
        /** \u5907\u6ce8\u6700\u591a\u51e0\u4e2a\u5b57(\u6309\u7801\u70b9\u7b97)\u3002 */
        const val MAX_NICKNAME = 32

        /** \u5907\u6ce8\u7edf\u4e00\u8fd9\u6837\u6574\u7406:\u53bb\u6389\u63a7\u5236\u5b57\u7b26\u548c\u9996\u5c3e\u7a7a\u767d,\u622a\u5230 [MAX_NICKNAME] \u4e2a\u5b57;\u7a7a\u7684\u7b97\u6ca1\u8d77(null)\u3002 */
        fun cleanNickname(raw: String?): String? {
            val text = raw?.filterNot { it.isISOControl() }?.trim()?.ifEmpty { null } ?: return null
            val n = text.codePointCount(0, text.length)
            return if (n <= MAX_NICKNAME) text else text.substring(0, text.offsetByCodePoints(0, MAX_NICKNAME)).trimEnd()
        }
    }

    fun supportsServiceTier(model: String, endpoint: ModelEndpoint? = models?.firstOrNull { it.id == model }?.endpoint): Boolean {
        if (kind != ProviderConfig.Kind.OpenAiResponses && kind != ProviderConfig.Kind.ChatGpt) return false
        if (endpoint != null && endpoint.protocol != ModelProtocol.Responses) return false
        val url = (endpoint?.adapterBaseUrl ?: baseUrl).toHttpUrlOrNull()
        return url?.isHttps == true && url.host == "api.openai.com"
    }

    internal fun requestedServiceTier(model: String, endpoint: ModelEndpoint?): OpenAiServiceTier? =
        serviceTiers[model]?.takeIf { supportsServiceTier(model, endpoint) }

    /**
     * [model] \u5728\u8fd9\u5bb6\u8fd8\u6ca1\u6d4b\u8bd5\u901a\u8fc7:\u8fd9\u5bb6\u6ca1\u6709\u53ef\u7528\u7684\u5217\u8868(\u4e0d\u63d0\u4f9b,\u6216\u8df3\u8fc7\u6d4b\u8bd5\u5b58\u4e0b\u65f6\u6ca1\u5217\u8fc7),\u6a21\u578b\u540d\u662f\u624b\u586b\u7684,\u53c8\u6ca1\u5728
     * [verifiedModels] \u91cc\u3002\u8d26\u53f7\u767b\u5f55\u7684\u90a3\u51e0\u5bb6\u6a21\u578b\u540d\u662f\u56fa\u5b9a\u7684,\u4e0d\u7b97\u3002\u670d\u52a1\u5546\u9875\u5bf9\u8fd9\u6837\u5728\u7528\u7684\u6a21\u578b\u7ed9\u300c\u91cd\u65b0\u6d4b\u8bd5\u300d\u3002
     */
    fun untested(model: String): Boolean =
        kind != ProviderConfig.Kind.ChatGpt && kind != ProviderConfig.Kind.Xai && models?.isEmpty() == true && model !in verifiedModels
}

/** OkHttp \u628a\u8d85\u65f6\u6362\u7b97\u4e3a Int \u6beb\u79d2\uff0c\u79d2\u6570\u5fc5\u987b\u5728\u6362\u7b97\u540e\u4ecd\u80fd\u5b58\u4e0b\u3002 */
internal val MODEL_READ_TIMEOUT_SECONDS = 1..(Int.MAX_VALUE / 1_000)

/** \u5404\u7528\u9014\u5907\u63f4\u94fe\u6700\u957f\u51e0\u4f4d\u3002\u652f\u6301\u591a\u8fbe 8 \u5c42\u7011\u5e03\u7ea7\u8054\uff08Waterfall Cascade\uff09\u3002 */
internal const val MAX_MAIN_FALLBACKS = 8
internal const val MAX_FALLBACKS = 8

/**
 * \u4e34\u65f6:\u771f\u673a\u9a8c\u8bc1\u300c\u6298\u53e0\u540e\u4efb\u52a1\u8fd8\u80fd\u5e72\u5b8c\u300d\u4e4b\u524d,\u7ed9\u6240\u6709\u6a21\u578b\u6bcf 16 \u8f6e\u6298\u4e00\u6b21\u5386\u53f2(\u8d85\u51fa keepRecent \u540e);
 * \u9a8c\u8bc1\u901a\u8fc7\u540e\u6539\u4e3a\u8bbe\u7f6e\u9879\u6216\u6309\u6a21\u578b\u8c03,\u518d\u5220\u6389\u8fd9\u4e2a\u5e38\u91cf\u3002
 */
internal const val TEMP_COMPACTION_EVERY_ROUNDS = 16

/** \u7559\u7a7a\u7684\u7a97\u53e3\u6cbf\u7528\u6240\u9009\u6a21\u578b\u914d\u7f6e\uff0c\u7559\u7a7a\u7684\u89e6\u53d1\u70b9\u4ea4\u7ed9\u6838\u5fc3\u81ea\u52a8\u8ba1\u7b97\uff0c\u7559\u7a7a\u7684\u8bfb\u8d85\u65f6\u7528\u5168\u5c40\u9ed8\u8ba4(120 \u79d2)\u3002 */
data class ModelContextSettings(val windowTokens: Int? = null, val triggerTokens: Int? = null, val readTimeoutSeconds: Int? = null) {
    fun limits(modelWindow: Int): ContextLimits = ContextLimits.of(windowTokens ?: modelWindow, triggerTokens)

    fun validFor(modelWindow: Int): Boolean = (windowTokens == null || windowTokens > 0) &&
        (triggerTokens == null || (triggerTokens > 0 && triggerTokens == limits(modelWindow).trigger)) &&
        (readTimeoutSeconds == null || readTimeoutSeconds in MODEL_READ_TIMEOUT_SECONDS)
}

/** \u5bf9\u8bdd\u91cc\u5bf9\u4e3b\u6a21\u578b\u7684\u8986\u76d6\uff1a\u4e00\u4e2a\u5177\u4f53\u6a21\u578b\u6216\u4e00\u4e2a\u6a21\u578b\u7ec4\uff1bnull \u8868\u793a\u8ddf\u968f\u5168\u5c40\u3002 */
sealed interface ModelChoice {
    data class Model(val configId: String) : ModelChoice
    data class Group(val groupId: String) : ModelChoice
}

/** \u4e00\u4e2a\u7528\u9014\u9009\u4e86\u4ec0\u4e48:\u4e00\u4e2a\u5177\u4f53\u6a21\u578b\u3001\u4e00\u4e2a\u6a21\u578b\u7ec4\u3001\u7528\u4e3b\u6a21\u578b,\u6216\u4e0d\u7528(\u53ea\u6709\u770b\u56fe\u53ef\u4ee5\u4e0d\u7528)\u3002 */
sealed interface RoleChoice {
    /** \u7528 [configId] \u8fd9\u6761\u6a21\u578b\u914d\u7f6e\u3002 */
    data class Model(val configId: String) : RoleChoice
    /** \u7528 [groupId] \u8fd9\u4e2a\u6a21\u578b\u7ec4(\u6309\u7ec4\u6210\u5458\u548c\u7b56\u7565\u8def\u7531)\u3002 */
    data class Group(val groupId: String) : RoleChoice
    data object SameAsMain : RoleChoice
    data object Off : RoleChoice
}

/**
 * \u4e09\u4e2a\u7528\u9014\u5404\u9009\u4e86\u4ec0\u4e48,\u90fd\u662f\u7528\u6237\u660e\u8bf4\u7684,\u6ca1\u6709\u6309\u80fd\u529b\u63a8\u65ad\u7684\u9ed8\u8ba4\u5206\u914d\u3002
 * [main] \u662f\u4e3b\u6a21\u578b\u7684\u914d\u7f6e id,[mainGroup] \u662f\u4e3b\u6a21\u578b\u7ec4\u7684 id,\u6700\u591a\u4e00\u4e2a\u975e\u7a7a;\u90fd\u4e3a null \u8868\u793a\u8fd8\u6ca1\u9009\u3002
 * \u770b\u56fe\u9ed8\u8ba4\u4e0d\u7528,\u8f7b\u91cf\u9ed8\u8ba4\u7528\u4e3b\u6a21\u578b\u3002\u6240\u6709\u89d2\u8272 (Main, Vision, Light) \u90fd\u6709\u72ec\u7acb\u7684\u5907\u63f4\u94fe (Waterfall Chain)\u3002
 */
data class RoleChoices(
    val main: String? = null,
    val mainGroup: String? = null,
    val vision: RoleChoice = RoleChoice.Off,
    val light: RoleChoice = RoleChoice.SameAsMain,
    /** \u4e3b\u6a21\u578b\u7684\u5907\u63f4\u914d\u7f6e id(\u9879\u76ee 3),\u6309\u63a5\u624b\u987a\u5e8f;\u4e3b\u6a21\u578b\u5931\u8d25\u65f6\u6362\u4e0d\u6362\u7531 Failover \u7684\u51b3\u7b56\u8868\u5b9a\u3002 */
    val mainFallbacks: List<String> = emptyList(),
    /** \u89c6\u89c9\u6a21\u578b\u7684\u5907\u63f4\u914d\u7f6e id\uff0c\u6309\u63a5\u624b\u987a\u5e8f\u3002 */
    val visionFallbacks: List<String> = emptyList(),
    /** \u8f7b\u91cf\u6a21\u578b\u7684\u5907\u63f4\u914d\u7f6e id\uff0c\u6309\u63a5\u624b\u987a\u5e8f\u3002 */
    val lightFallbacks: List<String> = emptyList(),
    /** \u6309\u7528\u9014\u4fdd\u5b58,\u540c\u4e00\u4e2a\u6a21\u578b\u53ef\u5728\u4e0d\u540c\u7528\u9014\u9009\u4e0d\u540c\u6863\u4f4d;\u300c\u7528\u4e3b\u6a21\u578b\u300d\u8fde\u540c\u5b83\u7684\u6863\u4f4d\u4e00\u8d77\u8ddf\u968f\u3002 */
    val reasoningEfforts: Map<ModelRole, String> = emptyMap(),
) {
    /** \u83b7\u53d6\u6307\u5b9a\u89d2\u8272\u7684\u5907\u63f4\u914d\u7f6e\u5217\u8868 */
    fun fallbacks(role: ModelRole): List<String> = when (role) {
        ModelRole.Main -> mainFallbacks
        ModelRole.Vision -> visionFallbacks
        ModelRole.Light -> lightFallbacks
    }

    /** \u66f4\u65b0\u6307\u5b9a\u89d2\u8272\u7684\u5907\u63f4\u914d\u7f6e\u5217\u8868 */
    fun withFallbacks(role: ModelRole, list: List<String>): RoleChoices = when (role) {
        ModelRole.Main -> copy(mainFallbacks = list)
        ModelRole.Vision -> copy(visionFallbacks = list)
        ModelRole.Light -> copy(lightFallbacks = list)
    }

    /** \u4e3b\u6a21\u578b\u9009\u4e86\u6ca1\u6709:\u5177\u4f53\u6a21\u578b\u6216\u6a21\u578b\u7ec4\u90fd\u7b97\u3002 */
    val hasMain: Boolean get() = main != null || mainGroup != null

    /** \u8fd9\u4e2a\u7528\u9014\u7684\u9009\u62e9;\u4e3b\u6a21\u578b\u6ca1\u9009\u65f6\u4e3a null\u3002 */
    operator fun get(role: ModelRole): RoleChoice? = when (role) {
        ModelRole.Main -> mainGroup?.let(RoleChoice::Group) ?: main?.let(RoleChoice::Model)
        ModelRole.Vision -> vision
        ModelRole.Light -> light
    }

    /** \u8fd9\u4e2a\u7528\u9014\u5b9e\u9645\u7528\u7684\u914d\u7f6e id:\u300c\u7528\u4e3b\u6a21\u578b\u300d\u53d6\u4e3b\u6a21\u578b\u7684;\u7ec4\u3001\u4e0d\u7528\u3001\u6216\u4e3b\u6a21\u578b\u8fd8\u6ca1\u9009\u65f6\u4e3a null\u3002 */
    fun resolveConfig(role: ModelRole): String? = when (val c = get(role)) {
        is RoleChoice.Model -> c.configId
        RoleChoice.SameAsMain -> resolveConfig(ModelRole.Main)
        is RoleChoice.Group, RoleChoice.Off, null -> null
    }

    /** \u4e24\u4e2a\u7528\u9014\u662f\u5426\u89e3\u6790\u5230\u540c\u4e00\u6761\u914d\u7f6e;\u4efb\u4e00\u7528\u9014\u6ca1\u914d\u65f6\u4e0d\u7b97\u76f8\u540c\u3002 */
    fun sameModel(first: ModelRole, second: ModelRole): Boolean {
        val a = resolve(first) ?: return false
        return a == resolve(second)
    }

    /** \u8fd9\u4e2a\u7528\u9014\u5b9e\u9645\u7528\u7684\u7ec4 id:\u300c\u7528\u4e3b\u6a21\u578b\u300d\u53d6\u4e3b\u6a21\u578b\u7684;\u5177\u4f53\u6a21\u578b\u3001\u4e0d\u7528\u3001\u6216\u4e3b\u6a21\u578b\u8fd8\u6ca1\u9009\u65f6\u4e3a null\u3002 */
    fun resolveGroup(role: ModelRole): String? = when (val c = get(role)) {
        is RoleChoice.Group -> c.groupId
        RoleChoice.SameAsMain -> resolveGroup(ModelRole.Main)
        is RoleChoice.Model, RoleChoice.Off, null -> null
    }

    /** \u6709\u7528\u9014\u5728\u7528\u7684\u914d\u7f6e id;\u5176\u4f59\u7684\u914d\u7f6e\u6ca1\u4eba\u7528,\u4f1a\u88ab\u5220\u6389\u3002 */
    val referenced: Set<String> get() = ModelRole.entries.mapNotNull(::resolve).toSet() + mainFallbacks + visionFallbacks + lightFallbacks

    /** \u517c\u5bb9\u65e7\u8c03\u7528\u65b9:\u8fd9\u4e2a\u7528\u9014\u5b9e\u9645\u7528\u7684\u914d\u7f6e id\u3002 */
    fun resolve(role: ModelRole): String? = resolveConfig(role)

    /** \u6539\u4e00\u4e2a\u7528\u9014;\u8fd9\u4e2a\u7528\u9014\u4e0d\u63a5\u53d7\u7684\u9009\u62e9(\u4e3b\u6a21\u578b\u53ea\u80fd\u662f\u5177\u4f53\u6a21\u578b\u6216\u7ec4,\u8f7b\u91cf\u4e0d\u80fd\u4e0d\u7528)\u8fd4\u56de null\u3002 */
    fun with(role: ModelRole, choice: RoleChoice): RoleChoices? = (when (role) {
        ModelRole.Main -> when (choice) {
            is RoleChoice.Model -> copy(main = choice.configId, mainGroup = null)
            is RoleChoice.Group -> copy(main = null, mainGroup = choice.groupId)
            RoleChoice.SameAsMain, RoleChoice.Off -> null
        }
        ModelRole.Vision -> copy(vision = choice)
        ModelRole.Light -> if (choice == RoleChoice.Off) null else copy(light = choice)
    })?.let { next ->
        if (get(role) == choice) next else next.copy(reasoningEfforts = reasoningEfforts - role)
    }

    fun reasoningEffort(role: ModelRole): String? = when (get(role)) {
        is RoleChoice.Model, is RoleChoice.Group -> reasoningEfforts[role]
        RoleChoice.SameAsMain -> reasoningEfforts[ModelRole.Main]
        else -> null
    }

    /**
     * \u6307\u5411 [validConfigs] / [validGroups] \u4e4b\u5916\u7684\u9009\u62e9\u9000\u56de\u9ed8\u8ba4:\u4e3b\u6a21\u578b\u53d8\u6210\u6ca1\u9009,\u770b\u56fe\u4e0d\u7528,\u8f7b\u91cf\u7528\u4e3b\u6a21\u578b\u3002
     * \u7ec4\u4e3a\u7a7a\u3001\u6216\u7ec4\u91cc\u6ca1\u6709\u53ef\u7528\u6210\u5458\u65f6\u7531\u8c03\u7528\u65b9\u628a\u5b83\u4ece [validGroups] \u91cc\u62ff\u6389\u3002
     */
    fun keepOnly(validConfigs: Set<String>, validGroups: Set<String> = emptySet()): RoleChoices {
        fun RoleChoice.gone() = when (this) {
            is RoleChoice.Model -> configId !in validConfigs
            is RoleChoice.Group -> groupId !in validGroups
            else -> false
        }
        val mainModel = main?.takeIf { it in validConfigs }
        val mainGroupId = mainGroup?.takeIf { it in validGroups }
        return RoleChoices(
            main = mainModel,
            mainGroup = if (mainModel == null) mainGroupId else null,
            vision = if (vision.gone()) RoleChoice.Off else vision,
            light = if (light.gone()) RoleChoice.SameAsMain else light,
            mainFallbacks = mainFallbacks.filter { it in validConfigs },
            visionFallbacks = visionFallbacks.filter { it in validConfigs },
            lightFallbacks = lightFallbacks.filter { it in validConfigs },
            reasoningEfforts = reasoningEfforts.filterKeys { role ->
                when (val c = get(role)) {
                    is RoleChoice.Model -> c.configId in validConfigs
                    is RoleChoice.Group -> c.groupId in validGroups
                    else -> false
                }
            },
        )
    }
}

/**
 * \u5efa\u4e00\u4e2a\u6a21\u578b\u5ba2\u6237\u7aef\u65f6\u989d\u5916\u7ed9\u7684:[headers] \u6bcf\u4e2a\u8bf7\u6c42\u90fd\u5e26(\u5ba2\u6237\u7aef\u6807\u8bc6\u3001\u4f1a\u8bdd\u53f7,\u89c1 [ClientHeaders]);
 * [maxOutputTokens] \u9650\u5236\u56de\u590d\u957f\u5ea6(\u8fde\u63a5\u6d4b\u8bd5\u7528),null \u6309\u9002\u914d\u5668\u9ed8\u8ba4;[reasoningEffort] \u662f\u8fd9\u4e2a\u7528\u9014\u9009\u7684\u601d\u8003\u5f3a\u5ea6;
 * [thinkingTypes] \u662f\u6a21\u578b\u5217\u8868\u5199\u660e\u8fd9\u4e2a\u6a21\u578b\u63a5\u53d7\u7684\u601d\u8003\u65b9\u5f0f(\u89c1 [ListedModel.thinkingTypes]),\u6ca1\u8bf4\u4e3a null;
 * [readTimeoutSeconds] \u662f\u8fd9\u6761\u914d\u7f6e\u5355\u72ec\u7684\u8bfb\u8d85\u65f6,\u6162\u901f\u672c\u5730\u63a8\u7406(#295)\u53ef\u8c03\u5927,null \u7528\u5168\u5c40\u9ed8\u8ba4(120 \u79d2)\u3002
 */
data class ClientSetup(
    val headers: Map<String, String> = emptyMap(),
    val maxOutputTokens: Int? = null,
    val reasoningEffort: String? = null,
    val thinkingTypes: List<String>? = null,
    val readTimeoutSeconds: Int? = null,
    val serviceTier: OpenAiServiceTier? = null,
)

/** \u300c\u6d4b\u8bd5\u5e76\u4fdd\u5b58\u300d\u8bd5\u8c03\u7528(\u89c1 [ProviderStore.probe])\u7684\u7ed3\u679c\u3002 */
sealed interface ProbeResult {
    /** \u6a21\u578b\u8c03\u7528\u4e86\u8bd5\u7528\u7684\u5de5\u5177:\u63a5\u53e3\u901a,\u4e5f\u4f1a\u8c03\u7528\u5de5\u5177\u3002 */
    data object ToolCalled : ProbeResult
    /** \u63a5\u53e3\u901a,\u6a21\u578b\u53ea\u56de\u4e86\u8bdd\u3001\u6ca1\u8c03\u7528\u5de5\u5177:Orbit \u5e72\u6d3b\u9760\u5de5\u5177,\u8fd9\u4e2a\u6a21\u578b\u5f53\u4e0d\u4e86\u4e3b\u6a21\u578b\u3002 */
    data object NoToolCall : ProbeResult
    /** \u8bf7\u6c42\u5931\u8d25;[error] \u5e26\u7740\u670d\u52a1\u7aef\u7684\u62a5\u9519\u3002 */
    data class Failed(val error: ModelError) : ProbeResult
}
