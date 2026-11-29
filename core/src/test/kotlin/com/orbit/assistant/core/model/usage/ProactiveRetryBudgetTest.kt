package com.orbit.assistant.core.model.usage

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.BearerToken
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.ResponsesModel
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.Usage
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * \u4e3b\u52a8\u80fd\u529b\u7684\u8bf7\u6c42\u6b21\u6570\u4e0a\u9650\u6309\u5b9e\u9645\u53d1\u51fa\u7684 HTTP \u8bf7\u6c42\u7b97\u3002\u9002\u914d\u5668\u5728\u4e00\u6b21\u8c03\u7528\u91cc\u4f1a\u81ea\u5df1\u518d\u53d1(\u8fd9\u91cc\u7528\u7684\u662f\u4e0d\u8ba4 include \u53c2\u6570\u7684\u670d\u52a1:
 * \u7b2c\u4e00\u4e2a\u8bf7\u6c42 400,\u53bb\u6389\u53c2\u6570\u518d\u53d1\u4e00\u4e2a),\u8fd9\u4e9b\u8981\u7b49\u8c03\u7528\u7ed3\u675f\u624d\u8bb0\u8fdb\u8d26\u672c——\u518d\u53d1\u4e4b\u524d\u5f97\u628a\u5b83\u4eec\u52a0\u4e0a\u518d\u67e5\u4e00\u6b21\u4e0a\u9650\u3002
 */
class ProactiveRetryBudgetTest {
    private val limit = ProactiveBudget.DEFAULT_DAILY_LIMIT
    private val cap = ProactiveBudget.callLimit(limit)
    private val ok = "data: " + """{"type":"response.output_text.delta","delta":"ok"}""" + "\n\n" +
        "data: " + """{"type":"response.completed","response":{"status":"completed","usage":{"input_tokens":1,"output_tokens":1}}}""" + "\n\n"
    private val rejectsInclude = """{"error":{"param":"include","message":"reasoning.encrypted_content unsupported"}}"""

    private class Run(val server: MockWebServer, var calls: Long, limit: Long) {
        var checks = 0
        var retryChecks = 0
        private val sink = object : UsageSink {
            override fun record(source: UsageSource, usage: Usage?) = Unit
            override fun record(source: UsageSource, usage: Usage?, httpAttempts: Int) { calls += httpAttempts }
        }
        val model = ResponsesModel(
            server.url("/v1").toString().trimEnd('/'), BearerToken.fixed("local-test-key"), "test-model",
            Capabilities(toolCalls = true, vision = false, contextTokens = 32_000, reasoning = false), OkHttpClient(),
        ).metered(
            UsageSource("p", "local test", "test-model", UsagePurpose.Proactive), sink,
            beforeCall = { checks++; ProactiveBudget.check(0, limit, calls) },
            beforeRetry = { _, started -> retryChecks++; ProactiveBudget.check(0, limit, calls + started) },
        )
        suspend fun ask() = model.complete("s", listOf(Message(Role.User, listOf(Part.Text("hi")), Author.Orbit)), emptyList())
    }

    // \u53ea\u5269\u6700\u540e\u4e00\u6b21\u989d\u5ea6:\u7b2c\u4e00\u4e2a\u8bf7\u6c42\u53d1\u51fa\u53bb\u4e86,\u670d\u52a1\u4e0d\u8ba4\u53c2\u6570\u8981\u518d\u53d1\u4e00\u4e2a——\u4e0d\u53d1,\u6b21\u6570\u505c\u5728\u4e0a\u9650\u4e0a
    @Test fun aRetryInsideOneCallDoesNotGoPastTheLastRemainingRequest() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setResponseCode(400).setBody(rejectsInclude))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(ok))
            val run = Run(server, cap - 1, limit)
            try {
                run.ask()
                fail("should have stopped at the cap")
            } catch (e: ModelError.ProactiveBudgetExceeded) {
                assertTrue(e.byCalls)
            }
            assertEquals(1, server.requestCount)
            assertEquals("\u53d1\u51fa\u53bb\u7684\u90a3\u4e00\u4e2a\u7167\u5b9e\u8bb0\u8d26", cap, run.calls)
            assertEquals(1, run.checks)
            assertEquals(1, run.retryChecks)
        } finally {
            server.shutdown()
        }
    }

    // \u989d\u5ea6\u591f\u7684\u65f6\u5019\u7167\u5e38\u91cd\u53d1,\u4e24\u4e2a\u8bf7\u6c42\u90fd\u8bb0\u8d26
    @Test fun aRetryStillGoesOutWhileThereIsRoom() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setResponseCode(400).setBody(rejectsInclude))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(ok))
            val run = Run(server, cap - 2, limit)
            run.ask()
            assertEquals(2, server.requestCount)
            assertEquals(cap, run.calls)
            assertEquals(1, run.retryChecks)
        } finally {
            server.shutdown()
        }
    }
}
