package com.orbit.assistant.core.model

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AnthropicModelTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun model(
        vision: Boolean = false, maxTokens: Int? = null, reasoningEffort: String? = null, thinkingTypes: List<String>? = null,
    ) = AnthropicModel(
        server.url("/").toString().trimEnd('/'), "sk-ant", "claude-x",
        Capabilities(true, vision, 200000, false), OkHttpClient(), maxTokens,
        reasoningEffort = reasoningEffort, thinkingTypes = thinkingTypes,
    )
    private val endpoint get() = server.url("/").toString().trimEnd('/') + "/v1/messages"
    private val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.Orbit))
    private fun ok(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
    private fun JsonObject.arr(k: String) = this[k]!!.jsonArray
    private fun JsonObject.str(k: String) = this[k]!!.jsonPrimitive.content
    private fun sentBody() = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject

    @Test fun parsesToolUseBlocks() = runTest {
        server.enqueue(ok("""{"content":[{"type":"text","text":"ok"},{"type":"tool_use","id":"t1","name":"phone_observe","input":{}}],"stop_reason":"tool_use","usage":{"input_tokens":10,"output_tokens":3,"cache_read_input_tokens":7}}"""))
        val r = model().complete("sys", user, listOf(ToolSpec("phone_observe", "d", """{"type":"object"}""")))
        assertEquals(listOf(Part.Text("ok"), Part.ToolCall("t1", "phone_observe", "{}")), r.parts)
        assertEquals(StopReason.ToolUse, r.stopReason)
        assertEquals(Usage(17, 3, 7), r.usage)
        val req = server.takeRequest()
        assertEquals("/v1/messages", req.path)
        assertEquals("sk-ant", req.getHeader("x-api-key"))
        assertEquals("2023-06-01", req.getHeader("anthropic-version"))
        val j = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("4096", j.str("max_tokens"))
        assertEquals("claude-x", j.str("model"))
    }

    @Test fun parsesThinkingBlocksAndStopReasons() = runTest {
        server.enqueue(ok("""{"content":[{"type":"thinking","thinking":"\u60f3","signature":"s"},{"type":"text","text":"\u597d"}],"stop_reason":"end_turn"}"""))
        val r = model().complete("s", user, emptyList())
        assertEquals(listOf(Part.Thinking("\u60f3", SignedThinking.signed(endpoint, "s")), Part.Text("\u597d")), r.parts)
        assertEquals(StopReason.EndTurn, r.stopReason)
        server.enqueue(ok("""{"content":[{"type":"redacted_thinking","data":"xyz"}],"stop_reason":"end_turn"}"""))
        assertEquals(listOf(Part.Thinking("", SignedThinking.redacted(endpoint, "xyz"))), model().complete("s", user, emptyList()).parts)
        server.enqueue(ok("""{"content":[{"type":"text","text":"x"}],"stop_reason":"max_tokens"}"""))
        assertEquals(StopReason.MaxTokens, model().complete("s", user, emptyList()).stopReason)
        server.enqueue(ok("""{"content":[{"type":"text","text":"x"}],"stop_reason":"refusal"}"""))
        assertEquals(StopReason.Other, model().complete("s", user, emptyList()).stopReason)
    }

    @Test fun sendsAdaptiveThinkingWithEffortOnlyWhenChosen() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model(reasoningEffort = "high").complete("s", user, emptyList())
        val j = sentBody()
        assertEquals("adaptive", j["thinking"]!!.jsonObject.str("type"))
        assertEquals("summarized", j["thinking"]!!.jsonObject.str("display"))
        assertEquals("high", j["output_config"]!!.jsonObject.str("effort"))
        // \u5f00\u601d\u8003\u65f6\u601d\u8003\u4e5f\u5360\u8f93\u51fa\u4e0a\u9650,\u9ed8\u8ba4\u4e0a\u9650\u653e\u5927
        assertEquals("16000", j.str("max_tokens"))

        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model().complete("s", user, emptyList())
        val plain = sentBody()
        assertFalse(plain.containsKey("thinking"))
        assertEquals("4096", plain.str("max_tokens"))

        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model(reasoningEffort = "none").complete("s", user, emptyList())
        val off = sentBody()
        assertEquals("disabled", off["thinking"]!!.jsonObject.str("type"))
        assertFalse(off.containsKey("output_config"))
    }

    // \u5217\u8868\u5199\u660e\u4e86\u601d\u8003\u65b9\u5f0f\u7684:\u4e0d\u63a5\u53d7\u81ea\u9002\u5e94\u601d\u8003\u7684\u6a21\u578b\u4e0d\u53d1\u6863\u4f4d,\u4e0d\u63a5\u53d7\u5173\u6389\u601d\u8003\u7684\u4e0d\u53d1 disabled(\u4ec0\u4e48\u90fd\u4e0d\u53d1,\u6309\u670d\u52a1\u7aef\u9ed8\u8ba4)
    @Test fun sendsOnlyTheThinkingTypesTheModelAccepts() = runTest {
        repeat(4) { server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}""")) }
        model(reasoningEffort = "high", thinkingTypes = listOf("enabled", "disabled")).complete("s", user, emptyList())
        val budgetOnly = sentBody()
        assertFalse(budgetOnly.containsKey("thinking"))
        assertFalse(budgetOnly.containsKey("output_config"))
        assertEquals("4096", budgetOnly.str("max_tokens"))

        model(reasoningEffort = "none", thinkingTypes = listOf("adaptive")).complete("s", user, emptyList())
        assertFalse(sentBody().containsKey("thinking"))

        model(reasoningEffort = "high", thinkingTypes = listOf("adaptive", "disabled")).complete("s", user, emptyList())
        assertEquals("adaptive", sentBody()["thinking"]!!.jsonObject.str("type"))
        model(reasoningEffort = "none", thinkingTypes = listOf("adaptive", "disabled")).complete("s", user, emptyList())
        assertEquals("disabled", sentBody()["thinking"]!!.jsonObject.str("type"))
    }

    private fun signedHistory(endpoint: String) = listOf(
        Message(Role.User, listOf(Part.Text("go")), Author.Orbit),
        Message(Role.Assistant, listOf(
            Part.Thinking("\u60f3", SignedThinking.signed(endpoint, "sig-1")), Part.Thinking("", SignedThinking.redacted(endpoint, "xyz")),
            // \u522b\u7684\u670d\u52a1\u5546\u7559\u4e0b\u7684\u601d\u8003\u4e0d\u80fd\u88ab\u5f53\u6210\u672c\u5bb6\u7684\u7b7e\u540d\u53d1\u51fa\u53bb
            Part.Thinking("\u65e7", """{"endpoint":"https://other.test","via":"reasoning"}"""),
            Part.Text("a"), Part.ToolCall("t1", "phone_tap", "{}"),
        ), Author.Orbit),
        Message(Role.Tool, listOf(Part.ToolResult("t1", "done", false)), Author.Orbit),
    )

    private fun sentAssistantBlocks() = sentBody().arr("messages")[1].jsonObject.arr("content").map { it.jsonObject }

    // \u5e26\u5de5\u5177\u8c03\u7528\u7684\u56de\u5408\u8981\u628a\u7b7e\u540d\u601d\u8003\u5757\u539f\u6837\u5e26\u56de:\u9009\u4e86\u6863\u4f4d\u548c\u6ca1\u9009(\u670d\u52a1\u7aef\u9ed8\u8ba4\u53ef\u80fd\u4e5f\u5728\u601d\u8003)\u90fd\u5e26;\u660e\u786e\u5173\u6389\u601d\u8003\u65f6\u4e0d\u5e26
    @Test fun replaysSignedThinkingBlocksUnlessThinkingIsTurnedOff() = runTest {
        val history = signedHistory(endpoint)
        repeat(3) { server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}""")) }
        model(reasoningEffort = "high").complete("s", history, emptyList())
        val asst = sentAssistantBlocks()
        assertEquals(listOf("thinking", "redacted_thinking", "text", "tool_use"), asst.map { it.str("type") })
        assertEquals("\u60f3", asst[0].str("thinking"))
        assertEquals("sig-1", asst[0].str("signature"))
        assertEquals("xyz", asst[1].str("data"))

        model(reasoningEffort = null).complete("s", history, emptyList())
        assertEquals(listOf("thinking", "redacted_thinking", "text", "tool_use"), sentAssistantBlocks().map { it.str("type") })

        model(reasoningEffort = "none").complete("s", history, emptyList())
        assertEquals(listOf("text", "tool_use"), sentAssistantBlocks().map { it.str("type") })
    }

    // \u7b7e\u540d\u53ea\u6709\u53d1\u5b83\u7684\u670d\u52a1\u8ba4:\u53e6\u4e00\u4e2a\u5730\u5740\u6536\u5230\u7684\u601d\u8003\u5757(\u6362\u4e86 Anthropic \u517c\u5bb9\u670d\u52a1)\u4e0d\u56de\u4f20
    @Test fun doesNotReplaySignaturesToAnotherEndpoint() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model(reasoningEffort = "high").complete("s", signedHistory("https://other-gateway.test/v1/messages"), emptyList())
        assertEquals(listOf("text", "tool_use"), sentAssistantBlocks().map { it.str("type") })
    }

    // \u5de5\u5177\u8c03\u7528\u524d\u7684\u8fdb\u5ea6\u8bf4\u660e\u662f\u5355\u72ec\u7684\u601d\u8003\u5757,\u6392\u5728\u6587\u5b57\u540e\u9762:\u56de\u4f20\u65f6\u7167\u6536\u5230\u7684\u987a\u5e8f,\u4e0d\u632a\u5230\u6700\u524d\u9762
    @Test fun replaysBlocksInTheOrderReceived() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        val history = listOf(
            Message(Role.User, listOf(Part.Text("go")), Author.Orbit),
            Message(Role.Assistant, listOf(
                Part.Thinking("\u60f3", SignedThinking.signed(endpoint, "sig-1")), Part.Text("\u5148\u6253\u5f00\u8bbe\u7f6e"),
                Part.Thinking("", SignedThinking.signed(endpoint, "sig-2")), Part.ToolCall("t1", "phone_launch_app", "{}"),
            ), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("t1", "done", false)), Author.Orbit),
        )
        model().complete("s", history, emptyList())
        val asst = sentAssistantBlocks()
        assertEquals(listOf("thinking", "text", "thinking", "tool_use"), asst.map { it.str("type") })
        assertEquals(listOf("sig-1", "sig-2"), asst.filter { it.str("type") == "thinking" }.map { it.str("signature") })
    }

    private fun staleThinking() = MockResponse().setResponseCode(400).setBody(
        """{"type":"error","error":{"type":"invalid_request_error","message":"messages.1.content.0: Invalid `signature` in `thinking` block. The block is bound to a different conversation. Remove the block, or set `thinking.block_binding.prefix_mismatch_behavior` to \"drop_block\"."}}""",
    )

    // \u5c55\u5f00\u4e00\u7ec4\u5de5\u5177\u3001\u538b\u7f29\u5386\u53f2\u4ee5\u540e,\u7b7e\u540d\u7ed1\u7740\u4e4b\u524d\u8bf7\u6c42\u524d\u7f00\u7684\u601d\u8003\u5757\u88ab\u62d2:\u8fd9\u6b21\u5e26\u7684\u90fd\u53bb\u6389\u91cd\u53d1\u4e00\u6b21,\u4e4b\u540e\u4e5f\u4e0d\u518d\u5e26;\u91cd\u53d1\u540e\u6536\u5230\u7684\u7167\u5e38\u56de\u4f20
    @Test fun dropsRejectedThinkingAndSendsAgainOnce() = runTest {
        val m = model(reasoningEffort = "high")
        server.enqueue(staleThinking())
        server.enqueue(ok("""{"content":[{"type":"thinking","thinking":"\u518d\u60f3","signature":"sig-2"},{"type":"tool_use","id":"t2","name":"phone_tap","input":{}}],"stop_reason":"tool_use"}"""))
        val reply = m.complete("s", signedHistory(endpoint), emptyList())
        assertEquals(listOf("thinking", "redacted_thinking", "text", "tool_use"), sentAssistantBlocks().map { it.str("type") })
        assertEquals(listOf("text", "tool_use"), sentAssistantBlocks().map { it.str("type") })
        assertEquals(StopReason.ToolUse, reply.stopReason)

        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        val next = signedHistory(endpoint) + Message(Role.Assistant, reply.parts, Author.Orbit) +
            Message(Role.Tool, listOf(Part.ToolResult("t2", "done", false)), Author.Orbit)
        m.complete("s", next, emptyList())
        val sent = sentBody().arr("messages").map { msg -> msg.jsonObject.arr("content").map { it.jsonObject } }
        assertEquals(listOf("text", "tool_use"), sent[1].map { it.str("type") })
        assertEquals(listOf("thinking", "tool_use"), sent[3].map { it.str("type") })
        assertEquals("sig-2", sent[3][0].str("signature"))
        assertEquals(3, server.requestCount)
    }

    @Test fun streamingAlsoSendsAgainWithoutRejectedThinking() = runTest {
        val sse = """
            event: content_block_start
            data: {"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"\u597d"}}

            event: content_block_stop
            data: {"type":"content_block_stop","index":0}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":1}}

            event: message_stop
            data: {"type":"message_stop"}

        """.trimIndent() + "\n\n"
        server.enqueue(staleThinking())
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sse))
        val shown = mutableListOf<String>()
        // \u6ca1\u9009\u601d\u8003\u5f3a\u5ea6(\u670d\u52a1\u7aef\u9ed8\u8ba4\u53ef\u80fd\u4e5f\u5728\u601d\u8003)\u65f6\u540c\u6837\u56de\u4f20\u3001\u540c\u6837\u53bb\u6389\u91cd\u53d1
        val r = model().completeStreaming("s", signedHistory(endpoint), emptyList()) { shown += it }
        assertEquals(listOf(Part.Text("\u597d")), r.parts)
        assertEquals(listOf("\u597d"), shown)
        assertEquals(listOf("thinking", "redacted_thinking", "text", "tool_use"), sentAssistantBlocks().map { it.str("type") })
        assertEquals(listOf("text", "tool_use"), sentAssistantBlocks().map { it.str("type") })
    }

    // \u522b\u7684 400 \u7167\u5e38\u62a5\u9519;\u7b7e\u540d\u672c\u8eab\u574f\u4e86(\u53ea\u6709\u524d\u534a\u53e5)\u4e0d\u91cd\u53d1;\u8fd9\u6b21\u6ca1\u5e26\u601d\u8003\u5757(\u5173\u6389\u4e86\u601d\u8003)\u65f6\u4e0d\u91cd\u53d1;\u53bb\u6389\u4ee5\u540e\u8fd8\u88ab\u62d2\u7684\u4e0d\u518d\u53d1\u7b2c\u4e09\u6b21
    @Test fun otherRejectionsAreNotSentAgain() = runTest {
        suspend fun rejected(m: AnthropicModel) =
            try { m.complete("s", signedHistory(endpoint), emptyList()); null } catch (e: ModelError.Server) { e }
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"type":"error","error":{"type":"invalid_request_error","message":"tools.0.name: invalid"}}"""))
        assertTrue(rejected(model(reasoningEffort = "high")) != null)
        assertEquals(1, server.requestCount)
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"type":"error","error":{"type":"invalid_request_error","message":"messages.1.content.0: Invalid `signature` in `thinking` block."}}"""))
        assertTrue(rejected(model(reasoningEffort = "high")) != null)
        assertEquals(2, server.requestCount)
        server.enqueue(staleThinking())
        assertTrue(rejected(model(reasoningEffort = "none")) != null)
        assertEquals(3, server.requestCount)
        repeat(2) { server.enqueue(staleThinking()) }
        assertTrue(rejected(model(reasoningEffort = "high")) != null)
        assertEquals(5, server.requestCount)
    }

    @Test fun streamsThinkingSignatureForReplay() = runTest {
        val sse = """
            event: content_block_start
            data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"\u60f3"}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"sig"}}

            event: content_block_stop
            data: {"type":"content_block_stop","index":0}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":2}}

            event: message_stop
            data: {"type":"message_stop"}

        """.trimIndent() + "\n\n"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sse))
        val r = model(reasoningEffort = "high").completeStreaming("s", user, emptyList()) {}
        assertEquals(listOf(Part.Thinking("\u60f3", SignedThinking.signed(endpoint, "sig"))), r.parts)
    }

    @Test fun streamingRateLimitAndOverloadErrorsAreClassified() = runTest {
        suspend fun streamError(type: String): ModelError {
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "event: error\ndata: {\"type\":\"error\",\"error\":{\"type\":\"$type\",\"message\":\"busy\"}}\n\n",
            ))
            return try {
                model().completeStreaming("s", user, emptyList()) {}
                fail("expected ModelError")
                error("unreachable")
            } catch (e: ModelError) { e }
        }

        assertTrue(streamError("rate_limit_error") is ModelError.RateLimited)
        val overloaded = streamError("overloaded_error") as ModelError.Server
        assertEquals(529, overloaded.status)
        assertTrue(overloaded.message.orEmpty().contains("busy"))
    }

    @Test fun marksCacheOnSystemAndTools() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        val tools = listOf(ToolSpec("a", "d", """{"type":"object"}"""), ToolSpec("b", "d", """{"type":"object"}"""))
        model().complete("SYS", user, tools)
        val j = sentBody()
        val sys = j.arr("system")[0].jsonObject
        assertEquals("SYS", sys.str("text"))
        assertEquals("ephemeral", sys["cache_control"]!!.jsonObject.str("type"))
        val t = j.arr("tools")
        assertFalse(t[0].jsonObject.containsKey("cache_control"))
        assertEquals("ephemeral", t[1].jsonObject["cache_control"]!!.jsonObject.str("type"))
        assertEquals("object", t[0].jsonObject["input_schema"]!!.jsonObject.str("type"))
    }

    // \u5bf9\u8bdd\u53ea\u5728\u6700\u540e\u4e00\u6761 user \u6d88\u606f\u7684\u6700\u540e\u4e00\u5757\u4e0a\u6807\u7f13\u5b58;\u524d\u9762\u7684\u6d88\u606f\u539f\u6837,\u4e24\u6b21\u8bf7\u6c42\u7684\u5f00\u5934\u9010\u5b57\u76f8\u540c
    @Test fun marksCacheOnLastUserMessage() = runTest {
        val first = listOf(
            Message(Role.User, listOf(Part.Text("goal")), Author.User),
            Message(Role.Assistant, listOf(Part.ToolCall("t1", "a", "{}")), Author.Orbit),
            Message(Role.User, listOf(Part.ToolResult("t1", "r1", false), Part.Text("state 1")), Author.Orbit),
        )
        val second = first + listOf(
            Message(Role.Assistant, listOf(Part.ToolCall("t2", "a", "{}")), Author.Orbit),
            Message(Role.User, listOf(Part.ToolResult("t2", "r2", false), Part.Text("state 2")), Author.Orbit),
        )
        repeat(2) { server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}""")) }
        model().complete("SYS", first, emptyList())
        val a = sentBody().arr("messages")
        model().complete("SYS", second, emptyList())
        val b = sentBody().arr("messages")

        fun marked(ms: JsonArray) = ms.flatMapIndexed { i, m ->
            m.jsonObject.arr("content").mapIndexedNotNull { j, c -> if ("cache_control" in c.jsonObject) i to j else null }
        }
        assertEquals(listOf(2 to 1), marked(a))
        assertEquals(listOf(4 to 1), marked(b))
        assertEquals("ephemeral", b[4].jsonObject.arr("content")[1].jsonObject["cache_control"]!!.jsonObject.str("type"))
        // \u4e0a\u4e00\u6b21\u6807\u8bb0\u7684\u90a3\u5757\u5728\u4e0b\u4e00\u6b21\u8bf7\u6c42\u91cc\u4e0d\u5e26\u6807\u8bb0,\u5176\u4f59\u9010\u5b57\u76f8\u540c
        assertEquals(a[0], b[0]); assertEquals(a[1], b[1])
        assertEquals(a[2].jsonObject.arr("content")[0], b[2].jsonObject.arr("content")[0])
    }

    // \u6ca1\u6709 uncached \u6d88\u606f\u65f6\u8bf7\u6c42\u9010\u5b57\u4e0d\u53d8(\u9501\u4f4f\u52a0 uncached \u4e4b\u524d\u7684\u8bf7\u6c42\u5f62\u72b6)
    @Test fun requestShapeWithoutUncachedIsUnchanged() = runTest {
        val history = listOf(
            Message(Role.User, listOf(Part.Text("goal")), Author.User),
            Message(Role.Assistant, listOf(Part.Text("ok"), Part.ToolCall("t1", "a", "{}")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("t1", "r1", false)), Author.Orbit),
            Message(Role.User, listOf(Part.Text("state 1")), Author.Orbit),
            Message(Role.Assistant, listOf(Part.Text("done")), Author.Orbit),
        )
        val tools = listOf(ToolSpec("a", "d", """{"type":"object"}"""), ToolSpec("b", "d", """{"type":"object"}"""))
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model().complete("SYS", history, tools)
        val raw = server.takeRequest().body.readUtf8()
        assertEquals(GOLDEN_ANTHROPIC, raw)
    }

    // \u672b\u5c3e\u7684 uncached \u6d88\u606f\u4e0d\u5e26\u79fb\u52a8\u6807\u8bb0:\u6807\u8bb0\u843d\u5728\u5b83\u524d\u9762\u6700\u540e\u4e00\u5757\u80fd\u6807\u7684\u4e0a;uncached \u7684\u5757\u539f\u6837\u8ddf\u5728\u540e\u9762\u3001\u5408\u8fdb\u540c\u4e00\u6761 user \u6d88\u606f
    @Test fun trailingUncachedMessageShiftsMarkToPrecedingBlock() = runTest {
        val history = listOf(
            Message(Role.User, listOf(Part.Text("goal")), Author.User),
            Message(Role.Assistant, listOf(Part.ToolCall("t1", "a", "{}")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("t1", "r1", false)), Author.Orbit),
        )
        val note = Message(Role.User, listOf(Part.Text("board v1")), Author.Orbit, uncached = true)
        val tools = listOf(ToolSpec("a", "d", """{"type":"object"}"""))
        repeat(2) { server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}""")) }
        model().complete("SYS", history + note, tools)
        val j = sentBody()
        val ms = j.arr("messages")
        fun marked(ms: JsonArray) = ms.flatMapIndexed { i, m ->
            m.jsonObject.arr("content").mapIndexedNotNull { k, c -> if ("cache_control" in c.jsonObject) i to k else null }
        }
        assertEquals(listOf(2 to 0), marked(ms))
        assertEquals("tool_result", ms[2].jsonObject.arr("content")[0].jsonObject.str("type"))
        assertEquals("board v1", ms[2].jsonObject.arr("content")[1].jsonObject.str("text"))
        // \u4e00\u5171\u7684\u65ad\u70b9\u4e0d\u8d85\u8fc7 4 \u4e2a:\u5de5\u5177\u3001system\u3001\u5bf9\u8bdd\u5404\u4e00\u4e2a
        assertEquals(3, j.toString().split("cache_control").size - 1)

        // \u53ea\u6709 uncached \u524d\u9762\u4e00\u6761 user \u65f6,\u6807\u5728\u90a3\u6761\u4e0a;\u591a\u6761\u672b\u5c3e uncached \u90fd\u8df3\u8fc7
        val notes = listOf(note, Message(Role.User, listOf(Part.Text("memory")), Author.Orbit, uncached = true))
        model().complete("SYS", listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User)) + notes, emptyList())
        val b = sentBody().arr("messages")
        assertEquals(listOf(0 to 0), marked(b))
        assertEquals(3, b[0].jsonObject.arr("content").size)
    }

    @Test fun toolResultIsUserMessageAndRolesAlternate() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        val history = listOf(
            Message(Role.User, listOf(Part.Text("go")), Author.Orbit),
            Message(Role.Assistant, listOf(Part.Thinking("t"), Part.Text("a"), Part.ToolCall("t1", "phone_tap", """{"ref":"x"}""")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("t1", "done", false)), Author.Orbit),
            Message(Role.User, listOf(Part.Text("then")), Author.Orbit),
        )
        model().complete("s", history, emptyList())
        val msgs = sentBody().arr("messages")
        assertEquals(listOf("user", "assistant", "user"), msgs.map { it.jsonObject.str("role") })
        val asst = msgs[1].jsonObject.arr("content")
        assertEquals(listOf("text", "tool_use"), asst.map { it.jsonObject.str("type") })
        assertEquals("x", asst[1].jsonObject["input"]!!.jsonObject.str("ref"))
        val u = msgs[2].jsonObject.arr("content")
        assertEquals("tool_result", u[0].jsonObject.str("type"))
        assertEquals("t1", u[0].jsonObject.str("tool_use_id"))
        assertEquals("done", u[0].jsonObject.str("content"))
        assertEquals("false", u[0].jsonObject.str("is_error"))
        assertEquals("then", u[1].jsonObject.str("text"))
    }

    @Test fun imagesOnlyWhenVision() = runTest {
        val m = listOf(Message(Role.User, listOf(Part.Text("look"), Part.Image("QUJD")), Author.Orbit))
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model(vision = true).complete("s", m, emptyList())
        val img = sentBody().arr("messages")[0].jsonObject.arr("content")[1].jsonObject
        assertEquals("image", img.str("type"))
        assertEquals("QUJD", img["source"]!!.jsonObject.str("data"))
        assertEquals("image/png", img["source"]!!.jsonObject.str("media_type"))
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model(vision = false).complete("s", m, emptyList())
        val raw = server.takeRequest().body.readUtf8()
        assertFalse(raw.contains("\"image\""))
        assertTrue(raw.contains("screenshot omitted"))
    }

    @Test fun sendsJpegMime() = runTest {
        val m = listOf(Message(Role.User, listOf(Part.Image("QUJD", mime = "image/jpeg")), Author.Orbit))
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model(vision = true).complete("s", m, emptyList())
        val img = sentBody().arr("messages")[0].jsonObject.arr("content")[0].jsonObject
        assertEquals("image/jpeg", img["source"]!!.jsonObject.str("media_type"))
    }

    @Test fun systemMessagesMergeIntoSystemText() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model().complete("S1", listOf(Message(Role.System, listOf(Part.Text("S2")), Author.Orbit), user[0]), emptyList())
        val j = sentBody()
        assertEquals("S1\n\nS2", j.arr("system")[0].jsonObject.str("text"))
        assertEquals(1, j.arr("messages").size)
    }

    private suspend fun errorOf(status: Int, body: String): ModelError {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))
        try { model().complete("s", user, emptyList()) } catch (e: ModelError) { return e }
        fail("expected ModelError"); throw IllegalStateException()
    }

    @Test fun mapsErrors() = runTest {
        assertTrue(errorOf(401, "{}") is ModelError.Auth)
        assertTrue(errorOf(403, "{}") is ModelError.Auth)
        assertTrue(errorOf(404, "{}") is ModelError.ModelNotFound)
        assertEquals("model: claude-x", (errorOf(404, """{"type":"error","error":{"type":"not_found_error","message":"model: claude-x"}}""") as ModelError.ModelNotFound).detail)
        assertTrue(errorOf(403, """{"error":{"type":"permission_error","message":"Your organization does not have access to the model"}}""") is ModelError.ModelNotAvailable)
        assertTrue(errorOf(413, "{}") is ModelError.ContextTooLong)
        assertTrue(errorOf(400, """{"error":{"type":"invalid_request_error","message":"prompt is too long: 250000 tokens"}}""") is ModelError.ContextTooLong)
        // \u5b98\u65b9\u63a5\u53e3\u300c\u8f93\u5165 + max_tokens\u300d\u8d85\u51fa\u7a97\u53e3(\u539f\u8bdd\u53d6\u81ea\u7b2c\u4e09\u65b9\u5ba2\u6237\u7aef\u91cc\u7684\u8bb0\u5f55),\u548c\u672c\u673a\u8dd1\u7684\u670d\u52a1\u5f00\u7684\u540c\u5f62\u63a5\u53e3:\u548c OpenAI \u517c\u5bb9\u63a5\u53e3\u540c\u4e00\u6761\u89c4\u5219
        assertTrue(errorOf(400, """{"type":"error","error":{"type":"invalid_request_error","message":"input length and max_tokens exceed context limit: 199926 + 21333 > 200000"}}""") is ModelError.ContextTooLong)
        assertTrue(errorOf(400, """{"error":{"code":400,"message":"request (25123 tokens) exceeds the available context size (16384 tokens), try increasing it","type":"exceed_context_size_error","n_prompt_tokens":25123,"n_ctx":16384}}""") is ModelError.ContextTooLong)
        assertTrue(errorOf(400, """{"error":{"message":"Your credit balance is too low"}}""") is ModelError.QuotaExceeded)
        server.enqueue(MockResponse().setResponseCode(429).setHeader("retry-after", "2").setBody("{}"))
        val rl = try { model().complete("s", user, emptyList()); null } catch (e: ModelError.RateLimited) { e }
        assertEquals(2000L, rl!!.retryAfterMs)
        assertEquals(529, (errorOf(529, """{"error":{"type":"overloaded_error"}}""") as ModelError.Server).status)
        assertEquals(502, (errorOf(502, "x") as ModelError.Server).status)
    }

    @Test fun usageInputIsTotalIncludingCache() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn","usage":{"input_tokens":5,"output_tokens":2,"cache_read_input_tokens":100,"cache_creation_input_tokens":20}}"""))
        assertEquals(Usage(125, 2, 100), model().complete("s", user, emptyList()).usage)
    }

    @Test fun omitsSystemWhenBlank() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model().complete("", user, emptyList())
        assertFalse(sentBody().containsKey("system"))
    }

    // \u63d2\u8bdd\u6253\u65ad\u540e:\u534a\u622a\u56de\u590d\u662f\u53ea\u6709\u4e00\u4e2a\u6587\u5b57\u5757\u7684 assistant \u6d88\u606f(\u6ca1\u6709\u601d\u8003\u5757);\u63d2\u8bdd\u548c\u8fd0\u884c\u65f6\u72b6\u6001\u5e76\u8fdb\u4e0b\u4e00\u6761 user \u6d88\u606f,\u89d2\u8272\u4ea4\u66ff
    @Test fun interruptedReplyIsATextOnlyAssistantTurnBeforeTheSteer() = runTest {
        server.enqueue(ok("""{"content":[],"stop_reason":"end_turn"}"""))
        model().complete("s", InterruptedHistory.messages, emptyList())
        val msgs = sentBody().arr("messages").map { it.jsonObject }
        assertEquals(listOf("user", "assistant", "user"), msgs.map { it.str("role") })
        val asst = msgs[1].arr("content").map { it.jsonObject }
        assertEquals(listOf("text"), asst.map { it.str("type") })
        assertEquals(InterruptedHistory.PARTIAL, asst[0].str("text"))
        val texts = msgs[2].arr("content").map { it.jsonObject.str("text") }
        assertEquals(listOf(InterruptedHistory.STEER, InterruptedHistory.RUNTIME), texts)
    }

    private companion object {
        const val GOLDEN_ANTHROPIC =
            """{"model":"claude-x","max_tokens":4096,"system":[{"type":"text","text":"SYS","cache_control":{"type":"ephemeral"}}],"tools":[{"name":"a","description":"d","input_schema":{"type":"object"}},{"name":"b","description":"d","input_schema":{"type":"object"},"cache_control":{"type":"ephemeral"}}],"messages":[{"role":"user","content":[{"type":"text","text":"goal"}]},{"role":"assistant","content":[{"type":"text","text":"ok"},{"type":"tool_use","id":"t1","name":"a","input":{}}]},{"role":"user","content":[{"type":"tool_result","tool_use_id":"t1","content":"r1","is_error":false},{"type":"text","text":"state 1","cache_control":{"type":"ephemeral"}}]},{"role":"assistant","content":[{"type":"text","text":"done"}]}]}"""
    }
}
