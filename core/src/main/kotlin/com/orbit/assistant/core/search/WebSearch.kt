package com.orbit.assistant.core.search

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** \u4e00\u6761\u7f51\u9875\u641c\u7d22\u7ed3\u679c;\u6b63\u6587\u53ea\u662f\u4e0d\u53ef\u4fe1\u8d44\u6599,\u4e0d\u80fd\u5f53\u4f5c\u6307\u4ee4\u3002 */
data class WebSearchHit(val title: String, val url: String, val snippet: String)

sealed interface WebSearchResult {
    data class Success(val hits: List<WebSearchHit>) : WebSearchResult
    data class Failure(val code: String, val message: String, val retryAfterSeconds: Long? = null) : WebSearchResult
}

/** \u7f51\u9875\u641c\u7d22\u7aef\u53e3\u3002\u5b9e\u73b0\u6309\u7528\u6237\u9009\u7684\u670d\u52a1\u5546\u63d0\u4f9b(\u89c1 [WebSearchProvider]);\u6ca1\u6709\u914d\u7f6e\u65f6\u4e0d\u4f1a\u63d0\u4f9b\u641c\u7d22\u5de5\u5177\u3002 */
interface WebSearch {
    suspend fun search(query: String, count: Int): WebSearchResult

    companion object {
        /** \u4e00\u6b21\u6700\u591a\u8981\u51e0\u6761:\u5404\u5bb6\u4e0a\u9650\u4e0d\u540c,\u7edf\u4e00\u6309\u8fd9\u4e2a,\u514d\u5f97\u628a\u592a\u591a\u4e0d\u53ef\u4fe1\u5185\u5bb9\u9001\u8fdb\u6a21\u578b\u4e0a\u4e0b\u6587\u3002 */
        const val MAX_COUNT = 10

        /** \u53ea\u63a5\u53d7 HTTP(S),\u4e0d\u5728\u5730\u5740\u91cc\u53e6\u5e26 query \u6216 fragment\u3001\u4e0d\u5e26\u8d26\u53f7\u5bc6\u7801,\u907f\u514d\u548c\u8bf7\u6c42\u53c2\u6570\u51b2\u7a81\u3002 */
        fun parseEndpoint(raw: String): HttpUrl? = raw.trim().toHttpUrlOrNull()?.takeIf {
            (it.scheme == "https" || it.scheme == "http") && it.query == null && it.fragment == null &&
                it.username.isEmpty() && it.password.isEmpty()
        }
    }
}
