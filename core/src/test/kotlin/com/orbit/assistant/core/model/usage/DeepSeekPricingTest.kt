package com.orbit.assistant.core.model.usage

import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.core.run.record.ConversationTokens
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunMetrics
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class DeepSeekPricingTest {
    @Test fun calculatesCachePricesAndOnlyShowsARangeInPossiblePeakWindows() {
        val usage = Usage(1_000_000, 1_000_000, 500_000)
        val cost = DeepSeekRunCost()
        // \u5317\u4eac\u65f6\u95f4\u5468\u4e00 09:00\u300112:00 \u548c\u5468\u65e5 09:00\uff0c\u53ea\u6709\u7b2c\u4e00\u7b14\u5728\u53ef\u80fd\u7684\u9ad8\u5cf0\u7a97\u53e3\u5185\u3002
        cost.add("deepseek-flash", Instant.parse("2026-11-02T01:00:00Z"), usage, 1)
        cost.add("deepseek-flash", Instant.parse("2026-11-02T04:00:00Z"), usage, 1)
        cost.add("deepseek-v4-flash", Instant.parse("2026-11-01T01:00:00Z"), usage, 1)
        assertEquals(DeepSeekCost("12", "16"), cost.estimate(checkNotNull(DeepSeekPriceTable.parse(markdown))))
    }

    @Test fun marksUnpricedRequestsAndMissingUsageWithoutCountingThemAsFree() {
        val table = checkNotNull(DeepSeekPriceTable.parse(markdown))
        val cost = DeepSeekRunCost()
        cost.add(null, time, Usage(100, 100), 1)
        assertNull(cost.estimate(table))
        cost.add("deepseek-unknown", time, Usage(100, 100), 1)
        assertEquals(DeepSeekCost(partial = true), cost.estimate(table))
        cost.add("deepseek-flash", time, Usage(1_000_000, 1_000_000, 500_000), 2)
        cost.add("deepseek-flash", time, null, 1)
        assertEquals(DeepSeekCost("4", "4", partial = true), cost.estimate(table))
        assertEquals(DeepSeekCost(partial = true), cost.estimate(null))
    }

    @Test fun failsClosedOnChangedTableOrTariffPolicyAndRejectsRelays() {
        assertNull(DeepSeekPriceTable.parse(markdown.replace("14:00", "15:00")))
        assertNull(DeepSeekPriceTable.parse(markdown.replace("0.20\u5143", "USD 0.20")))
        assertNull(DeepSeekPriceTable.parse(markdown.lineSequence().filterNot { "\u7a7a\u95f2\u65f6\u6bb5 | 3\u5143" in it }.joinToString("\n")))
        assertTrue(DeepSeekPriceTable.isOfficialEndpoint("https://api.deepseek.com/v1/"))
        assertFalse(DeepSeekPriceTable.isOfficialEndpoint("https://api.deepseek.com.example.test/v1"))
        assertFalse(DeepSeekPriceTable.isOfficialEndpoint("https://api.deepseek.com/v1?proxy=1"))
    }

    @Test fun cachesVerifiedPricesAndSendsNoAuthorization() = runTest {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setBody(markdown))
            server.enqueue(MockResponse().setBody("<html>temporarily unavailable</html>"))
            server.enqueue(MockResponse().setResponseCode(503))
            var now = time
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                chain.proceed(request.newBuilder().url(server.url(request.url.encodedPath)).build())
            }.build()
            val cache = DeepSeekPriceCache(http) { now }
            val first = checkNotNull(cache.prices())
            val request = server.takeRequest()
            assertEquals("/zh-cn/quick_start/pricing.md", request.path)
            assertNull(request.getHeader("Authorization"))
            assertEquals(first, cache.prices())
            now = time.plusSeconds(3_601)
            assertEquals(first, cache.prices())
            assertEquals(first, cache.prices())
            assertEquals(2, server.requestCount)
            now = time.plusSeconds(86_400)
            assertNull(cache.prices())
            assertEquals(3, server.requestCount)
        }
    }

    @Test fun preservesOptionalCostInRunRecordsAndAlignsTheDisplayedTokens() {
        val tally = RunUsageTally()
        tally.add(Usage(10, 5), 1)
        tally.add(Usage(4, 2), 1)
        val cost = DeepSeekCost("0.1", "0.2")
        val event = tally.event(10, cost)
        val decoded = RunEvent.decode(RunEvent.encode(event)) as RunEvent.ModelCalls
        assertEquals(cost, decoded.deepSeekCost)
        val metrics = checkNotNull(RunMetrics.of(listOf(
            RunEvent.TaskStarted(0, "\u67e5\u5929\u6c14", "deepseek-flash"),
            RunEvent.ModelReply(5, 1, "", null, null, 10, 5, 0, 4),
            decoded,
        )))
        assertEquals(cost, metrics.deepSeekCost)
        assertEquals(15L, ConversationTokens.turn(metrics))
        assertEquals(21L, ConversationTokens.turn(metrics, includeSideCalls = true))
        assertNull((RunEvent.decode(RunEvent.encode(tally.event(10))) as RunEvent.ModelCalls).deepSeekCost)
    }

    private val time = Instant.parse("2026-11-01T01:00:00Z")
    private val markdown = """
        | \u6a21\u578b | \u6a21\u578b | \u6a21\u578b | deepseek-flash(1) | deepseek-v4-pro |
        | --- | --- | --- | --- | --- |
        | \u4ef7\u683c(2) | \u767e\u4e07tokens\u8f93\u5165 / \uff08\u7f13\u5b58\u547d\u4e2d\uff09 | \u7a7a\u95f2\u65f6\u6bb5 | 0.20\u5143 | 0.80\u5143 |
        | \u4ef7\u683c(2) | \u767e\u4e07tokens\u8f93\u5165 / \uff08\u7f13\u5b58\u547d\u4e2d\uff09 | \u9ad8\u5cf0\u65f6\u6bb5 | 0.40\u5143 | 1.60\u5143 |
        | \u4ef7\u683c(2) | \u767e\u4e07tokens\u8f93\u5165 / \uff08\u7f13\u5b58\u672a\u547d\u4e2d\uff09 | \u7a7a\u95f2\u65f6\u6bb5 | 1.80\u5143 | 3\u5143 |
        | \u4ef7\u683c(2) | \u767e\u4e07tokens\u8f93\u5165 / \uff08\u7f13\u5b58\u672a\u547d\u4e2d\uff09 | \u9ad8\u5cf0\u65f6\u6bb5 | 3.60\u5143 | 6\u5143 |
        | \u4ef7\u683c(2) | \u767e\u4e07tokens\u8f93\u51fa | \u7a7a\u95f2\u65f6\u6bb5 | 3\u5143 | 8\u5143 |
        | \u4ef7\u683c(2) | \u767e\u4e07tokens\u8f93\u51fa | \u9ad8\u5cf0\u65f6\u6bb5 | 6\u5143 | 16\u5143 |

        (1) \u65e7\u540d `deepseek-v4-flash` \u6309 Flash \u4ef7\u683c\u8ba1\u8d39\u3002
        (2) \u5317\u4eac\u65f6\u95f4\u5468\u4e00\u81f3\u5468\u4e94\uff08\u4e0d\u542b\u4e2d\u56fd\u6cd5\u5b9a\u8282\u5047\u65e5\uff099:00 - 12:00\u300114:00 - 18:00 \u4e3a\u9ad8\u5cf0\u65f6\u6bb5\u3002
    """.trimIndent().let { raw ->
        Regex("\\\\u([0-9a-fA-F]{4})").replace(raw) { it.groupValues[1].toInt(16).toChar().toString() }
    }
}
