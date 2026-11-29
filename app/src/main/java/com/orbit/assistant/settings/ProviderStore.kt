package com.orbit.assistant.settings

import android.content.Context
import com.orbit.assistant.core.agent.GroupWeights
import com.orbit.assistant.core.agent.ModelHealthRegistry
import com.orbit.assistant.core.agent.StickyTable
import com.orbit.assistant.core.model.chatgpt.ChatGptAuth
import com.orbit.assistant.core.model.chatgpt.ChatGptTokens
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.ClientHeaders
import com.orbit.assistant.core.model.ModelCatalog
import com.orbit.assistant.core.model.ModelEndpoint
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelListResult
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.net.NetProxy
import com.orbit.assistant.core.model.oauth.AccountTokens
import com.orbit.assistant.core.model.oauth.OpenRouterAuth
import com.orbit.assistant.core.model.oauth.XaiAuth
import com.orbit.assistant.core.model.usage.ProactiveBudget
import com.orbit.assistant.core.model.usage.UsageSink
import com.orbit.assistant.core.model.usage.metered
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient

/**
 * \u670d\u52a1\u5546\u3001\u6a21\u578b\u914d\u7f6e\u7684\u5b58\u53d6\u4e0e\u7528\u9014\u9009\u62e9\u3002\u914d\u7f6e\u5b58\u6210 JSON \u6587\u4ef6,API Key \u7ecf [KeyCipher] \u52a0\u5bc6\u540e\u53e6\u5b58\u4e00\u4e2a\u6587\u4ef6,\u6bcf\u4e2a\u670d\u52a1\u5546\u4e00\u4efd\u3002
 *
 * \u7528\u6237\u7ba1\u4e09\u5c42:\u8fde\u4e86\u54ea\u4e9b\u670d\u52a1\u5546\u3001\u6bcf\u4e2a\u7528\u9014([RoleChoices])\u7528\u54ea\u4e2a\u6a21\u578b\u6216\u6a21\u578b\u7ec4\u3001\u6a21\u578b\u7ec4\u91cc\u6709\u54ea\u4e9b\u6a21\u578b\u3002
 * \u6a21\u578b\u914d\u7f6e([ProviderConfig])\u662f\u5185\u90e8\u7684\u4e00\u5c42:\u9009\u6a21\u578b\u6216\u7528\u8fdb\u7ec4\u65f6\u5f53\u573a\u5efa,\u6ca1\u6709\u7528\u9014\u3001\u4e5f\u6ca1\u6709\u7ec4\u518d\u7528\u5b83\u5c31\u5220\u6389
 * (\u89c1 [prune];Key \u6309\u670d\u52a1\u5546\u5b58,\u5220\u914d\u7f6e\u4e0d\u52a8 Key)\u3002\u9009\u5177\u4f53\u6a21\u578b\u65f6\u628a\u5bf9\u5e94\u7684\u80fd\u529b\u6807\u8bb0\u8bb0\u4e3a true(\u89c1 [choose])\u3002
 *
 * \u65e7\u7248\u672c\u7684\u6587\u4ef6:\u53ea\u6709\u6a21\u578b\u914d\u7f6e\u3001Key \u6309\u914d\u7f6e id \u5b58\u7684,\u8bfb\u5165\u65f6\u6309 [ProviderConnection.keyOf] \u5f52\u6210\u670d\u52a1\u5546,
 * Key \u53d6\u90a3\u7ec4\u91cc\u4efb\u4e00\u6761\u7684,\u539f\u6765\u6309\u914d\u7f6e id \u5b58\u7684 Key \u6e05\u6389(\u89c1 [migrate]);\u7528\u9014\u53ea\u8bb0\u4e86\u663e\u5f0f\u6307\u5b9a\u7684,
 * \u8bfb\u5165\u65f6\u628a\u90a3\u65f6\u5b9e\u9645\u751f\u6548\u7684\u5206\u914d\u4e00\u6b21\u5199\u660e(\u89c1 [migrateRoles])\u3002\u5df2\u8fc1\u79fb\u597d\u7684\u4e0d\u518d\u52a8,\u91cd\u590d\u6267\u884c\u6ca1\u6709\u526f\u4f5c\u7528\u3002
 *
 * \u62ff\u6765\u8c03\u7528\u7684\u6a21\u578b\u53ea\u4ece [modelFor] \u51fa\u53bb,\u51fa\u53bb\u524d\u4e00\u5f8b\u5957\u4e0a\u8ba1\u91cf(\u89c1 [metered]),\u6bcf\u6b21\u8c03\u7528\u90fd\u8bb0\u5230 [usage]:
 * \u8c01\u8c03\u7528\u3001\u8c03\u7528\u51e0\u6b21\u90fd\u4e0d\u7528\u5404\u81ea\u8bb0\u8d26\u3002
 */
class ProviderStore(
    dir: File,
    internal val cipher: KeyCipher,
    internal val usage: UsageSink = UsageSink { _, _ -> },
    /** \u6bcf\u6b21\u8bf7\u6c42\u524d\u5b9e\u65f6\u67e5\u8be2\u8fd9\u5bb6\u5f53\u524d\u672c\u5730\u65e5\u7684\u5df2\u62a5\u544a Token\uff1b\u9ed8\u8ba4\u4e0d\u542f\u7528\u6bcf\u65e5\u9650\u5236\u3002 */
    internal val dailyUsage: (String) -> Long = { 0L },
    internal val newId: () -> String = { UUID.randomUUID().toString() },
    /** \u53d1\u7ed9\u6a21\u578b\u670d\u52a1\u7684 User-Agent;App \u7ed9 `Orbit/<\u7248\u672c>`\u3002 */
    internal val userAgent: String = "Orbit",
    /** \u5217\u6a21\u578b:\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u3001Key\u3001\u6bcf\u4e2a\u8bf7\u6c42\u90fd\u5e26\u7684\u5934\u3002 */
    internal val modelLister: suspend (ProviderConfig.Kind, String, String?, Map<String, String>) -> ModelListResult = ::listAvailable,
    /** \u300c\u7528 ChatGPT \u767b\u5f55\u300d\u7684\u6388\u6743\u670d\u52a1(\u6362\u4ee4\u724c\u3001\u5237\u65b0\u3001\u6ce8\u9500)\u3002 */
    val chatGptAuth: ChatGptAuth = defaultChatGptAuth,
    /** xAI \u8ba2\u9605\u767b\u5f55(\u8bbe\u5907\u7801\u3001\u5237\u65b0)\u3002 */
    val xaiAuth: XaiAuth = defaultXaiAuth,
    /** OpenRouter \u8d26\u53f7\u6388\u6743(\u6362 Key)\u3002 */
    val openRouterAuth: OpenRouterAuth = defaultOpenRouterAuth,
    /** \u4e3b\u52a8\u80fd\u529b\u4eca\u5929\u5df2\u62a5\u544a\u7684 Token(\u5404\u670d\u52a1\u5546\u5408\u8ba1)\u3001\u5b83\u7684\u6bcf\u65e5\u9884\u7b97\u3001\u4eca\u5929\u5df2\u53d1\u51fa\u7684\u8bf7\u6c42\u6570;\u6bcf\u6b21\u8bf7\u6c42\u524d\u5b9e\u65f6\u8bfb\u3002 */
    internal val proactiveUsage: () -> Long = { 0L },
    internal val proactiveLimit: () -> Long = { ProactiveBudget.DEFAULT_DAILY_LIMIT },
    internal val proactiveCalls: () -> Long = { 0L },
    /** \u89d2\u8272\u548c\u7ec4\u4ee5\u5916\u4ecd\u62e5\u6709\u914d\u7f6e\u7684\u5916\u90e8\u5f15\u7528\uff1b\u7ec4\u5408\u6839\u53ea\u63d0\u4f9b id \u96c6\uff0c\u4e0d\u8ba9\u8bbe\u7f6e\u5c42\u4f9d\u8d56\u804a\u5929\u6216\u754c\u9762\u3002 */
    internal val externalConfigReferences: () -> Set<String> = { emptySet() },
    /**
     * \u5efa\u53ef\u8c03\u7528\u7684\u6a21\u578b:\u914d\u7f6e\u3001Key\u3001\u670d\u52a1\u5546\u5217\u8868\u91cc\u7ed9\u8fd9\u4e2a\u6a21\u578b\u5355\u72ec\u6307\u5b9a\u7684\u63a5\u53e3(\u6ca1\u6709\u4e3a null,\u6309\u914d\u7f6e\u7684\u63a5\u53e3\u7c7b\u578b\u548c\u5730\u5740)\u3001\u8bf7\u6c42\u5934\u7b49\u3002
     * \u4e3a null \u65f6\u7528\u5185\u7f6e\u7684\u9002\u914d\u5668(\u6d4b\u8bd5\u91cc\u6362\u6210\u5047\u7684)\u3002
     */
    modelFactory: ((ProviderConfig, String?, ModelEndpoint?, ClientSetup) -> ChatModel)? = null,
) {
    internal val modelFactory: (ProviderConfig, String?, ModelEndpoint?, ClientSetup) -> ChatModel = modelFactory ?: ::buildModel
    /** \u6bcf\u4e2a ChatGPT \u670d\u52a1\u5546\u4e00\u4efd:\u540c\u4e00\u65f6\u523b\u53ea\u6709\u4e00\u4e2a\u5728\u6362\u4ee4\u724c\u3002 */
    internal val chatGptTokens = mutableMapOf<String, ChatGptTokens>()
    /** \u6bcf\u4e2a\u8ba2\u9605\u8d26\u53f7\u4e00\u4efd,\u548c ChatGPT \u4e00\u6837\u540c\u4e00\u65f6\u523b\u53ea\u6709\u4e00\u4e2a\u5728\u6362\u4ee4\u724c\u3002 */
    internal val accountTokens = mutableMapOf<String, AccountTokens>()
    internal val configFile = File(dir, CONFIG_FILE)
    internal val keyFile = File(dir, KEY_FILE)
    internal val chatGptHostFile = File(dir, CHATGPT_HOST_FILE)
    internal val json = Json { ignoreUnknownKeys = true }

    internal val _providers = MutableStateFlow<List<Provider>>(emptyList())
    /** \u5df2\u8fde\u63a5\u7684\u670d\u52a1\u5546,\u6309\u8fde\u63a5\u7684\u5148\u540e\u3002 */
    val providers: StateFlow<List<Provider>> = _providers.asStateFlow()

    // \u6362 Key \u65f6\u670d\u52a1\u5546\u5217\u8868\u53ef\u80fd\u6ca1\u53d8\uff0c\u989d\u5ea6\u9875\u7528\u7248\u672c\u53f7\u4f5c\u5e9f\u65e7\u7ed3\u679c\u3002
    internal val _providerKeyRevisions = MutableStateFlow<Map<String, Long>>(emptyMap())
    internal val providerKeyRevisions = _providerKeyRevisions.asStateFlow()

    internal val _configs = MutableStateFlow<List<ProviderConfig>>(emptyList())
    val configs: StateFlow<List<ProviderConfig>> = _configs.asStateFlow()

    internal val _roles = MutableStateFlow(RoleChoices())
    /** \u4e09\u4e2a\u7528\u9014\u5404\u9009\u4e86\u4ec0\u4e48;\u6307\u5411\u7684\u914d\u7f6e\u90fd\u5728 [configs] \u91cc\u3002 */
    val roles: StateFlow<RoleChoices> = _roles.asStateFlow()

    internal val _groups = MutableStateFlow<List<ModelGroup>>(emptyList())
    /** \u6a21\u578b\u7ec4,\u6309\u521b\u5efa/\u4fdd\u5b58\u7684\u5148\u540e\u3002 */
    val groups: StateFlow<List<ModelGroup>> = _groups.asStateFlow()

    /** \u7ec4\u6210\u5458\u5065\u5eb7\u72b6\u6001,\u8fdb\u7a0b\u5185\u5171\u4eab:\u540c\u4e00\u670d\u52a1\u5546\u7684\u540c\u4e00\u6a21\u578b\u51b7\u5374\u4e00\u6b21\u5c31\u591f\u3002 */
    internal val health = ModelHealthRegistry()
    /** \u540c\u4e00\u5bf9\u8bdd\u56fa\u5b9a\u6210\u5458,\u8fdb\u7a0b\u5185;\u91cd\u542f\u6e05\u7a7a\u3002 */
    internal val sticky = StickyTable()
    /** \u52a0\u6743\u8f6e\u8be2\u7684\u7d2f\u8ba1\u503c,\u6309\u7ec4\u5171\u4eab;\u6bcf\u4e2a\u4efb\u52a1\u65b0\u5efa\u6c60\u65f6\u6cbf\u7528\u3002 */
    internal val weights = GroupWeights()

    /** \u670d\u52a1\u5546 id → \u52a0\u5bc6\u540e\u7684 Key\u3002 */
    internal var keys: Map<String, String> = emptyMap()

    init {
        dir.mkdirs()
        load()
    }

    fun list(): List<ProviderConfig> = _configs.value

    fun provider(id: String): Provider? = _providers.value.firstOrNull { it.id == id }

    internal fun ProviderConfig.canUseForChat(): Boolean = model.isNotBlank()

    internal sealed interface GroundingTarget {
        val providerName: String

        class Gemini(
            override val providerName: String,
            val baseUrl: String,
            val apiKey: String,
            val model: String,
            val sessionHeader: String?,
        ) : GroundingTarget

        class Unsupported(override val providerName: String) : GroundingTarget
    }

    internal fun JsonObject.str(k: String) = this[k]!!.jsonPrimitive.content
    internal fun JsonObject.positiveInt(k: String) = (this[k] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
    internal fun JsonObject.positiveLong(k: String) = (this[k] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }

    /** \u7ed9\u51fa\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u7684 Application\u3002 */
    interface Owner {
        val providers: ProviderStore
    }

    /**
     * \u4fdd\u5b58\u7528\u6237\u9009\u5b9a\u7684\u6a21\u578b\u7528\u9014\u3002
     */
    @Synchronized
    fun use(role: ModelRole, providerId: String, model: String, caps: Capabilities): Boolean {
        val p = provider(providerId) ?: return false
        val name = model.trim()
        if (name.isEmpty()) return false
        val existing = _configs.value.firstOrNull { it.providerId == p.id && it.model == name }
        val config = existing ?: ProviderConfig(newId(), p.kind, p.baseUrl, name, caps, p.name, p.id)
        val selected = if (role == ModelRole.Main) config.copy(capabilities = config.capabilities.copy(toolCalls = true)) else config
        var roles = _roles.value.with(role, RoleChoice.Model(config.id)) ?: return false
        roles.main?.let { roles = roles.copy(mainFallbacks = roles.mainFallbacks - it) }
        val configs = if (existing == null) _configs.value + selected else _configs.value.map {
            if (it.id == existing.id) selected else it
        }
        // \u6ca1\u6709\u7528\u9014\u3001\u7ec4\u6216\u5bf9\u8bdd\u5f15\u7528\u7684\u914d\u7f6e\u5220\u6389(\u548c [prune] \u4e00\u6837)
        val used = roles.referenced + _groups.value.flatMap { g -> g.members.map { it.configId } } + externalConfigReferences()
        return saveRoleSelection(_providers.value, configs.filter { it.id in used }, roles)
    }

    companion object {
        internal const val CONFIG_FILE = "providers.json"
        internal const val KEY_FILE = "provider-keys.json"
        internal const val CHATGPT_HOST_FILE = "chatgpt-host.json"

        /** \u5404\u5bb6\u9884\u8bbe\u6cbf\u7528\u7684\u65e7\u4e0a\u4e0b\u6587\u9ed8\u8ba4\u503c;\u9884\u8bbe\u6539\u4e86\u9ed8\u8ba4\u540e,\u5b58\u7740\u8fd9\u4e2a\u503c\u7684\u914d\u7f6e\u7531 [repairStaleContextDefaults] \u8ddf\u4e0a\u53bb\u3002 */
        internal const val LEGACY_DEFAULT_CONTEXT_TOKENS = 64_000

        /** `uses` \u91cc\u6bcf\u4e2a\u7528\u9014\u7684 `use`:\u5177\u4f53\u6a21\u578b(\u53e6\u8bb0 `config`)\u3001\u6a21\u578b\u7ec4(\u53e6\u8bb0 `group`)\u3001\u7528\u4e3b\u6a21\u578b\u3001\u4e0d\u7528\u3002\u65e7\u7248\u672c\u7684\u6587\u4ef6\u91cc\u53ea\u6709 `roles`\u3002 */
        internal const val USE_MODEL = "model"
        internal const val USE_GROUP = "group"
        internal const val USE_MAIN = "main"
        internal const val USE_NONE = "none"

        // \u8fde\u670d\u52a1\u5546\u7684\u5ba2\u6237\u7aef\u90fd\u7ecf NetProxy \u5efa:\u8d70\u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406,\u672c\u673a\u3001\u5c40\u57df\u7f51\u5730\u5740(\u672c\u5730\u6a21\u578b)\u76f4\u8fde
        internal val http by lazy { NetProxy.shared.client(OkHttpClient.Builder().readTimeout(120, TimeUnit.SECONDS)) }

        /** \u548c\u5bf9\u8bdd\u6a21\u578b\u5171\u7528\u7684\u8fde\u63a5\u6c60;\u540c\u4e00\u670d\u52a1\u5546\u7684\u5176\u4ed6\u8bf7\u6c42(\u5982\u8bed\u97f3\u8f6c\u5199)\u4e5f\u7528\u5b83\u3002 */
        val modelHttp: OkHttpClient get() = http

        /** \u5217\u6a21\u578b\u3001\u8d26\u53f7\u767b\u5f55\u6362\u4ee4\u724c\u7528\u7684:\u8bfb\u8d85\u65f6\u77ed\u4e00\u4e9b,\u540c\u6837\u8d70\u7f51\u7edc\u4ee3\u7406\u3002 */
        internal val shortHttp by lazy { NetProxy.shared.client(OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS)) }

        internal val catalog by lazy { ModelCatalog(shortHttp) }

        internal val defaultChatGptAuth by lazy { ChatGptAuth(shortHttp) }
        internal val defaultOpenRouterAuth by lazy { OpenRouterAuth(shortHttp) }
        internal val defaultXaiAuth by lazy { XaiAuth(shortHttp) }

        /** ChatGPT \u670d\u52a1\u5546\u7684\u540d\u5b57(\u54c1\u724c\u540d,\u4e0d\u968f\u754c\u9762\u8bed\u8a00\u53d8)\u3002 */
        const val CHATGPT_NAME = "ChatGPT"
        /** \u7528 xAI \u8d26\u53f7\u767b\u5f55\u7684\u670d\u52a1\u5546\u7684\u540d\u5b57(\u54c1\u724c\u540d,\u4e0d\u968f\u754c\u9762\u8bed\u8a00\u53d8)\u3002\u548c\u586b Key \u7684\u300cxAI\u300d\u9884\u8bbe\u4e0d\u662f\u540c\u4e00\u5bb6\u3002 */
        const val XAI_NAME = "xAI / Grok"
        /** \u7528 OpenRouter \u8d26\u53f7\u6388\u6743\u7684\u670d\u52a1\u5546:\u540d\u5b57\u548c\u9884\u8bbe\u4e00\u6837,[Provider.signIn] \u6807\u6210\u8fd9\u4e2a\u3002 */
        const val OPENROUTER_NAME = "OpenRouter"
        const val OPENROUTER_SIGN_IN = "openrouter"
        /** \u51fa\u9519\u8bf4\u660e\u91cc\u600e\u4e48\u79f0\u547c\u8fd9\u5bb6\u7684\u767b\u5f55\u3002 */
        internal const val XAI_ACCOUNT = "xAI"

        /**
         * \u8bd5\u8c03\u7528:\u4e34\u65f6\u914d\u7f6e\u7684 id\u3001\u7cfb\u7edf\u63d0\u793a\u3001\u90a3\u53e5\u8bdd\u3001\u8bd5\u7528\u7684\u5de5\u5177\u3001\u56de\u590d\u4e0a\u9650\u3002
         * \u4e0a\u9650\u7559\u5f97\u591f\u4e00\u6b21\u5de5\u5177\u8c03\u7528,\u8fde\u540c\u5fc5\u987b\u5148\u60f3\u4e00\u60f3\u7684\u6a21\u578b\u7684\u601d\u8003(Messages\u3001generateContent \u628a\u601d\u8003\u4e5f\u7b97\u5728\u4e0a\u9650\u91cc)\u3002
         */
        internal const val PROBE_ID = "probe"
        internal const val PROBE_SYSTEM = "This is a connection test. Call the get_time tool now. Do not answer with text."
        internal const val PROBE_TEXT = "What time is it? Use the get_time tool."
        internal val PROBE_TOOL = ToolSpec("get_time", "Returns the current time.", """{"type":"object","properties":{}}""")
        internal const val PROBE_MAX_TOKENS = 1024

        /**
         * \u5217\u6a21\u578b\u7684\u63a5\u53e3:OpenAI \u517c\u5bb9\u3001Responses\u3001ChatGPT \u548c xAI \u90fd\u662f `GET {base}/models`(Bearer;\u8ba2\u9605\u767b\u5f55\u7684 [apiKey] \u662f\u8bbf\u95ee\u4ee4\u724c)\u3002
         * [headers] \u6bcf\u4e2a\u8bf7\u6c42\u90fd\u5e26(\u89c1 [ClientHeaders])\u3002
         */
        suspend fun listAvailable(kind: ProviderConfig.Kind, baseUrl: String, apiKey: String?, headers: Map<String, String>): ModelListResult =
            when (kind) {
                ProviderConfig.Kind.OpenAiCompat, ProviderConfig.Kind.OpenAiResponses, ProviderConfig.Kind.ChatGpt, ProviderConfig.Kind.Xai ->
                    catalog.openAiCompat(baseUrl, apiKey, headers)
                ProviderConfig.Kind.Anthropic -> catalog.anthropic(baseUrl, apiKey.orEmpty(), headers)
                ProviderConfig.Kind.Gemini -> catalog.gemini(baseUrl, apiKey.orEmpty(), headers)
            }

        /**
         * \u8c03\u7528\u8fd9\u4e2a\u6a21\u578b\u7528\u54ea\u79cd\u9002\u914d\u5668\u3001\u4ea4\u7ed9\u5b83\u4ec0\u4e48 Base URL\u3002\u5efa\u6a21\u578b([buildModel])\u548c\u7ed9\u601d\u8003\u6863\u4f4d([ReasoningOptions])\u90fd\u6309\u5b83\u3002
         * \u8ba2\u9605\u767b\u5f55(xAI)\u56fa\u5b9a\u8d70\u8fd9\u4e00\u5bb6\u7684\u63a5\u53e3,\u4e0d\u8ddf\u6a21\u578b\u5217\u8868\u91cc\u5199\u7684\u522b\u7684\u534f\u8bae\u8d70,\u514d\u5f97\u628a\u8ba2\u9605\u8f6c\u53bb\u53e6\u4e00\u4e2a\u63a5\u53e3\u3002
         */
        internal fun adapterFor(cfg: ProviderConfig, endpoint: ModelEndpoint?): Pair<ProviderConfig.Kind, String> =
            if (endpoint == null || cfg.kind == ProviderConfig.Kind.Xai) cfg.kind to cfg.baseUrl
            else ProviderConfig.Kind.of(endpoint.protocol) to endpoint.adapterBaseUrl

        /** \u4ea7\u54c1\u91cc\u7684\u90a3\u4efd(App \u5efa):\u914d\u7f6e\u5728 files/settings \u4e0b,Key \u7528 Android \u5bc6\u94a5\u5e93\u52a0\u5bc6,\u7528\u91cf\u8bb0\u5230 [usage]\u3002 */
        fun create(
            context: Context, usage: UsageSink, userAgent: String, dailyUsage: (String) -> Long = { 0L },
            proactiveUsage: () -> Long = { 0L }, proactiveLimit: () -> Long = { ProactiveBudget.DEFAULT_DAILY_LIMIT },
            proactiveCalls: () -> Long = { 0L }, externalConfigReferences: () -> Set<String> = { emptySet() },
        ): ProviderStore =
            ProviderStore(File(context.applicationContext.filesDir, "settings"), KeystoreKeyCipher(), usage,
                dailyUsage = dailyUsage, userAgent = userAgent, proactiveUsage = proactiveUsage, proactiveLimit = proactiveLimit,
                proactiveCalls = proactiveCalls, externalConfigReferences = externalConfigReferences)

        /** App \u5185\u5171\u7528\u7684\u90a3\u4efd(\u7ecf [Owner] \u7ed9\u51fa)\u3002 */
        fun get(context: Context): ProviderStore = (context.applicationContext as? Owner)?.providers
            ?: error("the Application (${context.applicationContext.javaClass.name}) must implement ProviderStore.Owner to give the model settings")
    }
}
