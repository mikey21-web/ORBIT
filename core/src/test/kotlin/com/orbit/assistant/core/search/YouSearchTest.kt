package com.orbit.assistant.core.search

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouSearchTest {
    private val body = """{"results":{"web":[
        {"url":"https://example.com/a","title":"\u6807\u9898","description":"\u6458\u8981","snippets":["\u7b2c\u4e00\u6bb5"]},
        {"url":"https://example.com/b","title":"B","description":"","snippets":["\u53ea\u6709\u7247\u6bb5"]},
        {"title":"\u6ca1\u6709\u7f51\u5740"}
    ]},"metadata":{}}"""

    private fun withServer(response: MockResponse, block: suspend (MockWebServer) -> Unit) = runTest {
        val server = MockWebServer()
        server.enqueue(response)
        server.start()
        try { block(server) } finally { server.shutdown() }
    }

    private fun ok(b: String = body) = MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(b)

    private fun you(server: MockWebServer, key: String? = null) =
        YouSearch(key, OkHttpClient(), keylessUrl = server.url("/v1/agents/search"), keyedUrl = server.url("/v1/search"))

    @Test fun keylessIsAGetWithQueryAndCount() = withServer(ok()) { server ->
        val result = you(server).search("\u5b89\u5353 agent", 3)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/v1/agents/search?query=%E5%AE%89%E5%8D%93%20agent&count=3", request.path)
        assertNull(request.getHeader("X-API-Key"))
        assertNull(request.getHeader("Authorization"))
        assertEquals(
            listOf(WebSearchHit("\u6807\u9898", "https://example.com/a", "\u6458\u8981"), WebSearchHit("B", "https://example.com/b", "\u53ea\u6709\u7247\u6bb5")),
            (result as WebSearchResult.Success).hits,
        )
    }

    @Test fun keyIsAPostWithXApiKeyAndCountIsCapped() = withServer(ok()) { server ->
        you(server, " secret ").search("query", 500)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/search", request.path)
        assertEquals("secret", request.getHeader("X-API-Key"))
        val sent = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("query", sent["query"]!!.jsonPrimitive.content)
        assertEquals(WebSearch.MAX_COUNT, sent["count"]!!.jsonPrimitive.int)
    }

    @Test fun resultsBeyondCountAreDropped() = withServer(ok()) { server ->
        assertEquals(1, (you(server).search("q", 1) as WebSearchResult.Success).hits.size)
    }

    @Test fun longSnippetIsShortened() = withServer(ok("""{"results":{"web":[{"url":"https://e.com","title":"t","description":"${"\u5b57".repeat(2000)}"}]}}""")) { server ->
        val snippet = (you(server).search("q", 1) as WebSearchResult.Success).hits.single().snippet
        assertTrue(snippet.length < 700)
        assertTrue(snippet.endsWith("…"))
    }

    @Test fun wrongShapeIsInvalidResponse() = withServer(ok("""{"results":[]}""")) { server ->
        assertEquals("invalid_response", (you(server).search("q", 5) as WebSearchResult.Failure).code)
    }

    @Test fun noHitsIsAnEmptySuccessNotAFailure() = withServer(ok("""{"results":{},"metadata":{"query":"q"}}""")) { server ->
        // \u514d\u8d39\u63a5\u53e3\u96f6\u547d\u4e2d\u65f6\u7684\u771f\u5b9e\u8fd4\u56de:results \u91cc\u6ca1\u6709 web
        assertEquals(WebSearchResult.Success(emptyList()), you(server).search("q", 5))
    }

    @Test fun nullWebIsAlsoNoHits() = withServer(ok("""{"results":{"web":null}}""")) { server ->
        assertEquals(WebSearchResult.Success(emptyList()), you(server).search("q", 5))
    }

    @Test fun webThatIsNotAListIsInvalid() = withServer(ok("""{"results":{"web":{}}}""")) { server ->
        assertEquals("invalid_response", (you(server).search("q", 5) as WebSearchResult.Failure).code)
    }

    @Test fun missingResultsIsInvalid() = withServer(ok("""{"metadata":{}}""")) { server ->
        assertEquals("invalid_response", (you(server).search("q", 5) as WebSearchResult.Failure).code)
    }

    @Test fun forbiddenKeyIsAuthenticationFailure() = withServer(MockResponse().setResponseCode(403).setBody("""{"message":"Forbidden"}""")) { server ->
        assertEquals("authentication_failed", (you(server, "bad").search("q", 5) as WebSearchResult.Failure).code)
    }

    @Test fun rateLimitCarriesRetryAfter() = withServer(MockResponse().setResponseCode(429).setHeader("Retry-After", "30").setBody("{}")) { server ->
        val failure = you(server).search("q", 5) as WebSearchResult.Failure
        assertEquals("rate_limited", failure.code)
        assertEquals(30L, failure.retryAfterSeconds)
    }

    @Test fun quotaIsReported() = withServer(MockResponse().setResponseCode(402).setBody("{}")) { server ->
        assertEquals("quota_exhausted", (you(server).search("q", 5) as WebSearchResult.Failure).code)
    }
}
