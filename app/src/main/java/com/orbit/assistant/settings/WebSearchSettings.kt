package com.orbit.assistant.settings

import android.content.Context
import android.content.SharedPreferences
import com.orbit.assistant.core.search.DeepSeekSearch
import com.orbit.assistant.core.search.ExaSearch
import com.orbit.assistant.core.search.JinaSearch
import com.orbit.assistant.core.search.SearxngSearch
import com.orbit.assistant.core.search.WebSearch
import com.orbit.assistant.core.search.WebSearchProvider
import com.orbit.assistant.core.search.YouSearch
import java.util.Base64

/** \u4e00\u5bb6\u641c\u7d22\u670d\u52a1\u81ea\u5df1\u7684\u8bbe\u7f6e:\u5730\u5740(\u53ea\u6709\u8981\u586b\u5730\u5740\u7684\u90a3\u51e0\u5bb6\u7528)\u548c\u5bc6\u94a5\u3002 */
data class WebSearchEntry(val endpoint: String = "", val apiKey: String = "")

/** Whether Google Search grounding is available for the current main model. */
data class GroundingStatus(
    val available: Boolean = false,
    val providerName: String? = null,
)

/**
 * \u7f51\u9875\u641c\u7d22\u8bbe\u7f6e\u3002\u9ed8\u8ba4\u5173\u95ed;\u53ea\u6709\u7528\u6237\u660e\u786e\u9009\u597d\u670d\u52a1\u5546\u3001\u586b\u597d\u5b83\u8981\u7684\u4e1c\u897f\u5e76\u542f\u7528\u540e\u624d\u521b\u5efa\u670d\u52a1\u3002
 * \u5404\u5bb6\u7684\u5730\u5740\u548c\u5bc6\u94a5\u5206\u5f00\u5b58([entries]),\u5207\u6362\u670d\u52a1\u5546\u4e0d\u4f1a\u628a\u4e00\u5bb6\u7684\u5bc6\u94a5\u53d1\u7ed9\u53e6\u4e00\u5bb6\u3002
 */
data class WebSearchConfig(
    val enabled: Boolean = false,
    val provider: WebSearchProvider = WebSearchProvider.You,
    val entries: Map<WebSearchProvider, WebSearchEntry> = emptyMap(),
    val grounding: GroundingStatus = GroundingStatus(),
) {
    val current: WebSearchEntry get() = entries[provider] ?: WebSearchEntry()

    /**
     * \u9009\u4e2d\u7684\u90a3\u4e00\u5bb6\u6b64\u523b\u7684\u95ee\u9898;\u80fd\u4fdd\u5b58\u4e3a null\u3002\u5fc5\u987b\u6709\u5bc6\u94a5\u7684\u90a3\u51e0\u5bb6\u6ca1\u586b\u5bc6\u94a5\u4e00\u5f8b\u4e0d\u8ba9\u4fdd\u5b58(\u5f00\u6ca1\u5f00\u90fd\u4e00\u6837);
     * \u5730\u5740\u53ea\u5728\u542f\u7528\u65f6\u624d\u67e5\u3002
     */
    val problem: WebSearchProvider.Problem? get() = when {
        provider.keyRequired && current.apiKey.isBlank() -> WebSearchProvider.Problem.Key
        enabled -> provider.problem(current.endpoint, current.apiKey, grounding.available)
        else -> null
    }
}

class WebSearchSettings(
    private val prefs: SharedPreferences,
    private val cipher: KeyCipher = KeystoreKeyCipher("orbit-web-search-key"),
    private val groundingStatus: () -> GroundingStatus = { GroundingStatus() },
    private val googleSearch: () -> WebSearch? = { null },
) {
    fun get(): WebSearchConfig {
        val grounding = groundingStatus()
        val stored = WebSearchProvider.entries.associateWith { p ->
            WebSearchEntry(
                if (p.needsEndpoint) prefs.getString(endpointKey(p), null).orEmpty() else "",
                if (p.takesKey) decrypt(prefs.getString(apiKeyKey(p), null)) else "",
            )
        }
        val enabled = prefs.getBoolean(ENABLED, false)
        val saved = WebSearchProvider.of(prefs.getString(PROVIDER, null))
        if (saved != null) return WebSearchConfig(enabled, saved, stored, grounding)
        // \u5347\u7ea7\u524d\u7684\u8bbe\u7f6e:\u90a3\u65f6\u53ea\u6709\u4e00\u4e2a\u300c\u641c\u7d22\u7aef\u70b9\u7f51\u5740 + \u53ef\u9009\u5bc6\u94a5\u300d\u3002\u7f51\u5740\u662f Exa\u3001Jina \u7684\u5b98\u65b9\u63a5\u53e3\u65f6\u5f52\u5230\u90a3\u4e00\u5bb6\u3001\u5bc6\u94a5\u8ddf\u8fc7\u53bb
        // (\u539f\u6765\u7684\u8bf7\u6c42\u65b9\u5f0f\u5b83\u4eec\u4e0d\u8ba4,\u8fd9\u6837\u5347\u7ea7\u540e\u76f4\u63a5\u80fd\u7528)\u3002\u522b\u7684\u7f51\u5740\u6ca1\u6709\u5bf9\u5e94\u7684\u670d\u52a1\u5546:\u5f52\u5230 You.com \u4f46\u5148\u5173\u6389\u3001\u65e7\u5bc6\u94a5\u4e0d\u8981,
        // \u514d\u5f97\u7528\u6237\u4e0d\u77e5\u9053\u5c31\u628a\u641c\u7d22\u8bcd\u6539\u53d1\u7ed9\u53e6\u4e00\u5bb6\u3001\u628a\u7ed9\u522b\u5bb6\u7684\u5bc6\u94a5\u53d1\u51fa\u53bb\u3002\u4e0b\u6b21\u4fdd\u5b58\u65f6\u5199\u6210\u65b0\u7684\u6837\u5b50,\u65e7\u7684\u4e24\u4e2a\u952e\u968f\u4e4b\u5220\u6389\u3002
        val legacyEndpoint = prefs.getString(LEGACY_ENDPOINT, null).orEmpty()
        val official = legacyOfficial(legacyEndpoint)
        return when {
            official != null -> WebSearchConfig(
                enabled,
                official,
                stored + (official to WebSearchEntry(apiKey = decrypt(prefs.getString(LEGACY_API_KEY, null)))),
                grounding,
            )
            legacyEndpoint.isNotBlank() -> WebSearchConfig(false, WebSearchProvider.You, stored, grounding)
            grounding.available -> WebSearchConfig(false, WebSearchProvider.Google, stored, grounding)
            else -> WebSearchConfig(enabled, WebSearchProvider.You, stored, grounding)
        }
    }

    @Synchronized
    fun set(config: WebSearchConfig) {
        require(config.problem == null) { "Invalid web search configuration: ${config.problem}" }
        val edit = prefs.edit().putBoolean(ENABLED, config.enabled).putString(PROVIDER, config.provider.wire)
            .remove(LEGACY_ENDPOINT).remove(LEGACY_API_KEY)
        for (p in WebSearchProvider.entries) {
            val entry = config.entries[p] ?: continue
            if (p.needsEndpoint) edit.putString(endpointKey(p), entry.endpoint.trim())
            if (p.takesKey) {
                val key = entry.apiKey.trim()
                if (key.isEmpty()) edit.remove(apiKeyKey(p))
                else edit.putString(apiKeyKey(p), Base64.getEncoder().encodeToString(cipher.encrypt(key.toByteArray(Charsets.UTF_8))))
            }
        }
        check(edit.commit()) { "Cannot save web search settings" }
    }

    /** \u6bcf\u6b21\u4efb\u52a1\u91cd\u8bfb\u8bbe\u7f6e;\u5173\u95ed\u3001\u6ca1\u586b\u597d\u6216\u914d\u7f6e\u635f\u574f\u65f6\u8fd4\u56de null,\u4efb\u52a1\u53ea\u4f1a\u8d70\u6d4f\u89c8\u5668\u3002 */
    fun service(): WebSearch? {
        val config = get()
        if (!config.enabled || config.problem != null) return null
        val entry = config.current
        return when (config.provider) {
            WebSearchProvider.Google -> if (config.grounding.available) googleSearch() else null
            WebSearchProvider.You -> YouSearch(entry.apiKey)
            WebSearchProvider.Jina -> JinaSearch(entry.apiKey)
            WebSearchProvider.Exa -> ExaSearch(entry.apiKey)
            WebSearchProvider.DeepSeek -> DeepSeekSearch(entry.apiKey)
            WebSearchProvider.SearXNG -> SearxngSearch(checkNotNull(WebSearch.parseEndpoint(entry.endpoint)))
        }
    }

    /** \u5347\u7ea7\u524d\u586b\u7684\u7f51\u5740\u662f\u4e0d\u662f Exa\u3001Jina \u7684\u5b98\u65b9\u63a5\u53e3\u3002 */
    private fun legacyOfficial(endpoint: String): WebSearchProvider? = when (WebSearch.parseEndpoint(endpoint)?.host) {
        "api.exa.ai" -> WebSearchProvider.Exa
        "s.jina.ai" -> WebSearchProvider.Jina
        else -> null
    }

    private fun decrypt(encoded: String?): String = encoded?.let {
        runCatching { String(cipher.decrypt(Base64.getDecoder().decode(it)), Charsets.UTF_8) }.getOrDefault("")
    }.orEmpty()

    companion object {
        private const val PREFS = "web_search"
        private const val ENABLED = "enabled"
        private const val PROVIDER = "provider"
        // \u5347\u7ea7\u524d\u53ea\u6709\u4e00\u4e2a\u7aef\u70b9\u7f51\u5740\u548c\u4e00\u4e2a\u5bc6\u94a5;\u53ea\u5728\u8fc1\u79fb\u65f6\u8bfb,\u4fdd\u5b58\u65f6\u5220\u6389
        private const val LEGACY_ENDPOINT = "endpoint"
        private const val LEGACY_API_KEY = "api_key_encrypted"

        private fun endpointKey(p: WebSearchProvider) = "endpoint_${p.wire}"
        private fun apiKeyKey(p: WebSearchProvider) = "api_key_encrypted_${p.wire}"

        fun get(context: Context): WebSearchSettings {
            val app = context.applicationContext
            val providers = { (app as? ProviderStore.Owner)?.providers }
            return WebSearchSettings(
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
                groundingStatus = { providers()?.groundingStatus() ?: GroundingStatus() },
                googleSearch = { providers()?.googleGroundingSearch() },
            )
        }
    }
}
