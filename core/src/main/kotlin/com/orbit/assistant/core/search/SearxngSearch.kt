package com.orbit.assistant.core.search

import com.orbit.assistant.core.net.NetProxy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * \u81ea\u5efa\u7684 SearXNG \u5b9e\u4f8b:`GET {\u5b9e\u4f8b\u5730\u5740}/search?q=&format=json`,\u7ed3\u679c\u5728 `results[]`,\u6458\u8981\u53d6 content\u3002
 * \u5b9e\u4f8b\u9ed8\u8ba4\u4e0d\u5f00 JSON \u8f93\u51fa,\u6ca1\u5f00\u65f6\u56de 403,\u8981\u5728 settings.yml \u7684 `search.formats` \u91cc\u52a0\u4e0a json;\u8fd9\u548c\u5bc6\u94a5\u65e0\u5173,\u5355\u72ec\u8bf4\u660e\u3002
 * SearXNG \u4e0d\u6309\u6761\u6570\u8fd4\u56de,\u8fd9\u91cc\u53ea\u53d6\u524d count \u6761\u3002
 */
class SearxngSearch(
    private val base: HttpUrl,
    private val client: OkHttpClient = NetProxy.shared.client(),
) : WebSearch {
    override suspend fun search(query: String, count: Int): WebSearchResult {
        val n = count.coerceIn(1, WebSearch.MAX_COUNT)
        // \u586b\u7684\u662f\u5b9e\u4f8b\u5730\u5740;\u5df2\u7ecf\u5199\u5230 /search \u7684\u4e5f\u8ba4
        // \u5199\u6210 /search/ \u65f6 pathSegments \u672b\u4f4d\u662f\u7a7a\u4e32,\u53d6\u6700\u540e\u4e00\u4e2a\u975e\u7a7a\u6bb5\u624d\u4e0d\u4f1a\u518d\u62fc\u51fa /search/search
        val path = if (base.pathSegments.lastOrNull { it.isNotEmpty() } == "search") base.newBuilder() else base.newBuilder().addPathSegment("search")
        val url = path.addQueryParameter("q", query).addQueryParameter("format", "json").build()
        return SearchHttp.call(client, Request.Builder().url(url).get().build(), special = { response ->
            if (response.code == 403) WebSearchResult.Failure(
                "json_disabled",
                "The SearXNG instance refused JSON output (HTTP 403); its owner must add json to search.formats in settings.yml. Use the browser meanwhile.",
            ) else null
        }) { root -> parse(root, n) }
    }

    private fun parse(root: JsonObject, count: Int): WebSearchResult {
        val results = root["results"] as? JsonArray
            ?: return WebSearchResult.Failure("invalid_response", "The SearXNG response has no results array.")
        return WebSearchResult.Success(results.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            SearchHttp.hit(SearchHttp.text(o, "title"), SearchHttp.text(o, "url"), SearchHttp.text(o, "content"))
        }.take(count))
    }
}
