package com.orbit.assistant.core.search

/**
 * \u7f51\u9875\u641c\u7d22\u7531\u54ea\u5bb6\u670d\u52a1\u63d0\u4f9b\u3002\u5404\u5bb6\u7684\u8bf7\u6c42\u65b9\u5f0f\u548c\u8fd4\u56de\u683c\u5f0f\u5404\u4e0d\u76f8\u540c,\u6ca1\u6709\u901a\u7528\u7ea6\u5b9a,\u6240\u4ee5\u6309\u670d\u52a1\u5546\u5206\u522b\u5b9e\u73b0,\u4e0d\u8bbe\u300c\u81ea\u5b9a\u4e49\u7aef\u70b9\u300d:
 * \u8981\u63a5\u522b\u7684\u641c\u7d22,\u53ef\u4ee5\u81ea\u5efa SearXNG(\u5b83\u672c\u8eab\u5c31\u80fd\u805a\u5408\u51e0\u5341\u4e2a\u641c\u7d22\u5f15\u64ce),\u6216\u8005\u63a5\u4e00\u4e2a\u63d0\u4f9b\u641c\u7d22\u5de5\u5177\u7684 MCP \u670d\u52a1\u5668\u3002
 * \u51e0\u5bb6\u6258\u7ba1\u7684\u670d\u52a1\u5730\u5740\u56fa\u5b9a,\u53ea\u586b\u5bc6\u94a5;SearXNG \u586b\u5b9e\u4f8b\u5730\u5740\u3001\u4e0d\u8981\u5bc6\u94a5\u3002[wire] \u5b58\u8fdb\u8bbe\u7f6e,\u53ea\u80fd\u5f80\u540e\u52a0\u3001\u4e0d\u80fd\u6539\u540d\u6216\u5220\u3002
 */
enum class WebSearchProvider(val wire: String) {
    /** Google Search grounding via Gemini API (`tools: [{googleSearch: {}}]`). */
    Google("google"),
    /** You.com:\u4e0d\u586b\u5bc6\u94a5\u8d70\u514d\u8d39\u63a5\u53e3(\u6bcf\u5929 100 \u6b21),\u586b\u4e86\u8d70\u4ed8\u8d39\u63a5\u53e3\u3002 */
    You("you"),
    /** Jina \u641c\u7d22(s.jina.ai):\u5fc5\u987b\u6709\u5bc6\u94a5\u3002 */
    Jina("jina"),
    /** Exa \u641c\u7d22(api.exa.ai):\u5fc5\u987b\u6709\u5bc6\u94a5\u3002 */
    Exa("exa"),
    /** DeepSeek \u641c\u7d22(api.deepseek.com/v1/tools/search):\u5fc5\u987b\u6709\u5bc6\u94a5,\u548c\u5bf9\u8bdd\u7528\u7684\u662f\u540c\u4e00\u4e2a DeepSeek API Key\u3002 */
    DeepSeek("deepseek"),
    /** \u81ea\u5efa\u7684 SearXNG \u5b9e\u4f8b:\u586b\u5b9e\u4f8b\u5730\u5740,\u4e0d\u8981\u5bc6\u94a5;\u5b9e\u4f8b\u8981\u6253\u5f00 JSON \u8f93\u51fa\u3002 */
    SearXNG("searxng");

    /** \u8981\u7528\u6237\u586b\u5730\u5740:SearXNG \u7684\u5b9e\u4f8b\u5730\u5740\u3002 */
    val needsEndpoint: Boolean get() = this == SearXNG

    /** \u6709\u5bc6\u94a5\u6846\u3002 */
    val takesKey: Boolean get() = this != SearXNG && this != Google

    /** \u4e0d\u586b\u5bc6\u94a5\u4e0d\u80fd\u7528,\u4e5f\u4e0d\u8ba9\u4fdd\u5b58\u3002 */
    val keyRequired: Boolean get() = this == Jina || this == Exa || this == DeepSeek

    /** \u7167 [endpoint]\u3001[apiKey]\u3001[groundingAvailable] \u8fd9\u4e00\u5bb6\u80fd\u4e0d\u80fd\u7528;\u80fd\u7528\u4e3a null\u3002 */
    fun problem(endpoint: String, apiKey: String, groundingAvailable: Boolean = true): Problem? = when {
        this == Google && !groundingAvailable -> Problem.UnsupportedProvider
        needsEndpoint && WebSearch.parseEndpoint(endpoint) == null -> Problem.Endpoint
        keyRequired && apiKey.isBlank() -> Problem.Key
        else -> null
    }

    enum class Problem { Endpoint, Key, UnsupportedProvider }

    companion object {
        /** \u8bbe\u7f6e\u91cc\u5b58\u7684\u503c;\u8ba4\u4e0d\u51fa\u65f6\u4e3a null\u3002 */
        fun of(wire: String?): WebSearchProvider? = entries.firstOrNull { it.wire == wire }
    }
}
