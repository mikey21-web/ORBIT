package com.orbit.assistant.core.model

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiCompatModelTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun caps(vision: Boolean = false) = Capabilities(true, vision, 32000, false)
    private fun model(vision: Boolean = false, key: String? = "sk-x") =
        OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), key, "m", caps(vision), OkHttpClient())
    private val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.Orbit))
    private fun ok(body: String) = MockResponse().setResponseData(body)
    private fun MockResponse.setResponseData(b: String) = setHeader("Content-Type", "application/json").setBody(b)

    private fun body(): kotlinx.serialization.json.JsonObject =
        Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject

    /** Key \u91cc\u7684\u6362\u884c\u6216\u4e2d\u6587\u4e0d\u80fd\u5728\u6784\u9020\u8bf7\u6c42\u65f6\u628a\u8fdb\u7a0b\u6253\u6389,\u4e5f\u4e0d\u80fd\u628a Key \u53d1\u51fa\u53bb\u3002 */
    @Test fun illegalApiKeyFailsBeforeAnyRequest() = runTest {
        val newline = runCatching { model(key = "sk-\nabc").complete("s", user, emptyList()) }.exceptionOrNull()
        val chinese = runCatching { model(key = "\u5bc6\u94a5\uff1ask").complete("s", user, emptyList()) }.exceptionOrNull()
        assertTrue(newline is ModelError.IllegalHeader)
        assertTrue(chinese is ModelError.IllegalHeader)
        assertEquals(0, server.requestCount)
    }

    /** \u5bc6\u94a5\u88ab\u62d2\u7684\u56de\u8c03\u8981\u5e26\u4e0a HTTP \u72b6\u6001\u7801(\u63a5\u7ebf\u5904\u636e\u6b64\u533a\u5206 429 \u51b7\u5374\u4e0e 401/403 \u8017\u5c3d),\u5e76\u5c31\u5730\u6362\u4e0b\u4e00\u628a key \u91cd\u8bd5\u3002 */
    @Test fun keyRejectionCallbackCarriesStatusAndRotates() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        server.enqueue(ok("""{"choices":[{"message":{"content":"hi"}}]}"""))
        val keys = ArrayDeque(listOf("sk-bad", "sk-good"))
        val rejected = mutableListOf<Triple<String, Long?, Int>>()
        val m = OpenAiCompatModel(
            server.url("/v1").toString().trimEnd('/'), "sk-static", "m", caps(), OkHttpClient(),
            keySupplier = { keys.removeFirstOrNull() },
            onKeyRejected = { key, retryMs, status -> rejected += Triple(key, retryMs, status) },
        )
        val r = m.complete("sys", user, emptyList())
        assertEquals(listOf(Triple("sk-bad", null, 401)), rejected)
        assertEquals("Bearer sk-bad", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer sk-good", server.takeRequest().getHeader("Authorization"))
        assertEquals("hi", r.parts.filterIsInstance<Part.Text>().joinToString("") { it.text })
    }

    @Test fun keyRejectionCallbackReportsRateLimitStatus() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("retry-after", "7"))
        server.enqueue(ok("""{"choices":[{"message":{"content":"hi"}}]}"""))
        val keys = ArrayDeque(listOf("sk-a", "sk-b"))
        val rejected = mutableListOf<Triple<String, Long?, Int>>()
        val m = OpenAiCompatModel(
            server.url("/v1").toString().trimEnd('/'), null, "m", caps(), OkHttpClient(),
            keySupplier = { keys.removeFirstOrNull() },
            onKeyRejected = { key, retryMs, status -> rejected += Triple(key, retryMs, status) },
        )
        m.complete("sys", user, emptyList())
        assertEquals(listOf(Triple("sk-a", 7_000L, 429)), rejected)
    }

    @Test fun parsesToolCalls() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"tool_calls","message":{"content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"phone_tap","arguments":"{\"ref\":\"a1\"}"}}]}}],"usage":{"prompt_tokens":10,"completion_tokens":3,"prompt_tokens_details":{"cached_tokens":4}}}"""))
        val r = model().complete("sys", user, listOf(ToolSpec("phone_tap", "d", """{"type":"object"}""")))
        assertTrue(r.parts.contains(Part.ToolCall("c1", "phone_tap", """{"ref":"a1"}""")))
        assertEquals(StopReason.ToolUse, r.stopReason)
        assertEquals(Usage(10, 3, 4), r.usage)
        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer sk-x", req.getHeader("Authorization"))
        val j = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("system", j["messages"]!!.jsonArray[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("function", j["tools"]!!.jsonArray[0].jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test fun omitsToolsAndAuthWhenEmpty() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"length","message":{"content":"x"}}]}"""))
        val r = model(key = null).complete("s", user, emptyList())
        assertEquals(StopReason.MaxTokens, r.stopReason)
        assertNull(r.usage)
        val req = server.takeRequest()
        assertNull(req.getHeader("Authorization"))
        assertFalse(req.body.readUtf8().contains("\"tools\""))
    }

    /**
     * \u975e\u6d41\u5f0f\u8bf7\u6c42\u5199\u660e `stream:false`\u3001\u8981\u4e00\u4efd JSON;\u6d41\u5f0f\u8bf7\u6c42\u8981 SSE\u3002\u7701\u6389 `stream` \u65f6\u6709\u7684\u517c\u5bb9\u7aef\u70b9(\u672c\u5730\u3001\u5c40\u57df\u7f51\u4e0a\u7684
     * \u81ea\u5efa\u670d\u52a1\u4e00\u7c7b)\u7167\u6837\u56de SSE,\u5ba2\u6237\u7aef\u6309 JSON \u89e3\u6790\u5c31\u53ea\u770b\u5230 `data: …`\u3002
     */
    @Test fun nonStreamRequestAsksForJsonInsteadOfEvents() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        model().complete("s", user, emptyList())
        val req = server.takeRequest()
        assertTrue(req.body.readUtf8().contains("\"stream\":false"))
        assertEquals("application/json", req.getHeader("Accept"))
    }

    /** \u670d\u52a1\u7aef\u4e0d\u542c `stream:false`\u3001\u7167\u6837\u56de SSE \u65f6:\u6309\u6d41\u8bfb\u5b8c\u518d\u62fc,\u4e0d\u5f53\u6210\u574f JSON\u3002 */
    @Test fun readsEventStreamReplyToANonStreamRequest() = runTest {
        val events = listOf(
            """{"choices":[{"delta":{"content":"\u5148\u770b"}}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"phone_tap","arguments":"{\"ref\":\"a1\"}"}}]},"finish_reason":"tool_calls"}]}""",
            "[DONE]",
        )
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(events.joinToString("") { "data: $it\n\n" }),
        )
        val r = model().complete("s", user, tools)
        assertEquals(listOf(Part.Text("\u5148\u770b"), Part.ToolCall("c1", "phone_tap", """{"ref":"a1"}""")), r.parts)
        assertEquals(StopReason.ToolUse, r.stopReason)
    }

    /** \u6d41\u5f0f\u8bf7\u6c42\u8d85\u957f:\u56de 400 \u7684\u7167\u5e38\u8ba4;\u56de 200\u3001\u5728\u4e8b\u4ef6\u6d41\u91cc\u7ed9\u4e00\u5e27\u9519\u8bef\u7684,\u8bf4\u7684\u662f\u8d85\u957f\u4e5f\u8ba4\u6210\u8d85\u957f,\u522b\u7684\u9519\u8bef\u7167\u65e7\u3002 */
    @Test fun contextTooLongIsRecognizedWhenStreaming() = runTest {
        suspend fun streamError(resp: MockResponse): ModelError {
            server.enqueue(resp)
            return try { model().completeStreaming("s", user, emptyList()) {}; throw AssertionError("no error") } catch (e: ModelError) { e }
        }
        assertTrue(streamError(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"request (25123 tokens) exceeds the available context size (16384 tokens), try increasing it","type":"exceed_context_size_error","n_prompt_tokens":25123,"n_ctx":16384}}""")) is ModelError.ContextTooLong)
        fun frame(message: String) = MockResponse().setHeader("Content-Type", "text/event-stream")
            .setBody("data: {\"error\":{\"object\":\"error\",\"message\":\"$message\",\"type\":\"BadRequestError\",\"param\":null,\"code\":400}}\n\ndata: [DONE]\n\n")
        assertTrue(streamError(frame("The input (25123 tokens) is longer than the model's context length (16384 tokens).")) is ModelError.ContextTooLong)
        assertTrue(streamError(frame("bad input")) is ModelError.BadResponse)
    }

    @Test fun streamingRateLimitAndOverloadErrorsAreClassified() = runTest {
        suspend fun streamError(type: String): ModelError {
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "data: {\"error\":{\"type\":\"$type\",\"message\":\"busy\"}}\n\ndata: [DONE]\n\n",
            ))
            return try {
                model().completeStreaming("s", user, emptyList()) {}
                throw AssertionError("expected ModelError")
            } catch (e: ModelError) { e }
        }

        assertTrue(streamError("rate_limit_error") is ModelError.RateLimited)
        val overloaded = streamError("overloaded_error") as ModelError.Server
        assertEquals(529, overloaded.status)
        assertTrue(overloaded.message.orEmpty().contains("busy"))
    }

    /** \u6574\u4efd\u56de\u590d\u5df2\u7ecf\u6536\u5168,\u53ea\u662f\u6ca1\u53d1 `[DONE]`:\u7167\u5e38\u8bf4\u5b8c,\u4e0d\u5f53\u6210\u6d41\u63d0\u524d\u65ad\u4e86\u3002 */
    @Test fun eventStreamWithoutDoneStillFinishes() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"choices\":[{\"delta\":{\"content\":\"\u597d\"},\"finish_reason\":\"stop\"}]}\n\n"),
        )
        val r = model().complete("s", user, emptyList())
        assertEquals(listOf(Part.Text("\u597d")), r.parts)
        assertEquals(StopReason.EndTurn, r.stopReason)
    }

    /** \u6ca1\u6709\u53c2\u6570\u7684\u5de5\u5177,\u6709\u7684\u9002\u914d\u5668\u7ed9 `""`:\u5f53\u6210 `{}`,\u514d\u5f97\u8c03\u7528\u65b9\u6309 JSON \u89e3\u6790\u5931\u8d25\u3002 */
    @Test fun blankToolCallArgumentsBecomeEmptyObject() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"tool_calls","message":{"content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"get_time","arguments":""}}]}}]}"""))
        val r = model().complete("s", user, tools)
        assertEquals(Part.ToolCall("c1", "get_time", "{}"), r.parts.filterIsInstance<Part.ToolCall>().single())
    }

    @Test fun readsReasoningContent() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok","reasoning_content":"\u60f3\u4e00\u60f3"}}]}"""))
        val r = model().complete("s", user, emptyList())
        assertEquals("\u60f3\u4e00\u60f3", r.parts.filterIsInstance<Part.Thinking>().single().text)
        assertTrue(r.parts.contains(Part.Text("ok")))
        assertEquals(StopReason.EndTurn, r.stopReason)
    }

    private val withImage = listOf(Message(Role.User, listOf(Part.Text("look"), Part.Image("QUJD")), Author.Orbit))

    @Test fun sendsImagesOnlyWhenVision() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        model(vision = false).complete("s", withImage, emptyList())
        val off = server.takeRequest().body.readUtf8()
        assertFalse(off.contains("image_url"))
        assertTrue(off.contains("[screenshot omitted: the current model cannot see images]"))

        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        model(vision = true).complete("s", withImage, emptyList())
        assertTrue(server.takeRequest().body.readUtf8().contains("data:image/png;base64,QUJD"))
    }

    @Test fun sendsJpegMime() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        val jpeg = listOf(Message(Role.User, listOf(Part.Image("QUJD", mime = "image/jpeg")), Author.Orbit))
        model(vision = true).complete("s", jpeg, emptyList())
        assertTrue(server.takeRequest().body.readUtf8().contains("data:image/jpeg;base64,QUJD"))
    }

    private suspend fun errorFor(resp: MockResponse): ModelError {
        server.enqueue(resp)
        return try { model().complete("s", user, emptyList()); throw AssertionError("no error") } catch (e: ModelError) { e }
    }

    @Test fun mapsErrors() = runTest {
        assertTrue(errorFor(MockResponse().setResponseCode(401)) is ModelError.Auth)
        assertTrue(errorFor(MockResponse().setResponseCode(402)) is ModelError.QuotaExceeded)
        assertTrue(errorFor(MockResponse().setResponseCode(403).setBody("""{"error":{"code":"insufficient_quota"}}""")) is ModelError.QuotaExceeded)
        val rl = errorFor(MockResponse().setResponseCode(429).setHeader("retry-after", "2")) as ModelError.RateLimited
        assertEquals(2000L, rl.retryAfterMs)
        val rlBody = errorFor(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Rate limit reached. Please try again in 15s."}}""")) as ModelError.RateLimited
        assertEquals(15000L, rlBody.retryAfterMs)
        assertTrue(errorFor(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Rate limit reached, limit: 60"}}""")) is ModelError.RateLimited)
        // \u8fd9\u4e2a\u6a21\u578b\u989d\u5ea6\u4e3a\u96f6(Gemini \u7684 OpenAI \u517c\u5bb9\u5165\u53e3\u56de\u6570\u7ec4):\u6362\u6a21\u578b\u624d\u884c
        val zero = errorFor(MockResponse().setResponseCode(429).setBody("""[{"error":{"code":429,"message":"Quota exceeded for metric: free_tier_requests, limit: 0","status":"RESOURCE_EXHAUSTED"}}]"""))
        assertTrue(zero is ModelError.ModelNotAvailable)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("context_length_exceeded")) is ModelError.ContextTooLong)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("exceeds the maximum context")) is ModelError.ContextTooLong)
        // \u672c\u673a\u8dd1\u7684\u670d\u52a1\u8bf4\u8d85\u51fa\u4e0a\u4e0b\u6587\u7684\u539f\u8bdd(\u7b2c\u4e8c\u53e5\u662f\u5b83\u4e0d\u80fd\u5207\u5206\u7684\u8bf7\u6c42):\u8bf4\u4e0a\u4e0b\u6587\u7684\u5927\u5c0f\u3001\u957f\u5ea6,\u4e0d\u8bf4 context_length
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"request (25123 tokens) exceeds the available context size (16384 tokens), try increasing it","type":"exceed_context_size_error","n_prompt_tokens":25123,"n_ctx":16384}}""")) is ModelError.ContextTooLong)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"code":400,"message":"input (25123 tokens) is larger than the max context size (16384 tokens). skipping","type":"exceed_context_size_error","n_prompt_tokens":25123,"n_ctx":16384}}""")) is ModelError.ContextTooLong)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"object":"error","message":"The input (25123 tokens) is longer than the model's context length (16384 tokens).","type":"BadRequestError","param":null,"code":400}""")) is ModelError.ContextTooLong)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"Your input exceeds the context window of this model. Please adjust your input and try again."}}""")) is ModelError.ContextTooLong)
        // \u5e26\u56fe\u7684\u8bf7\u6c42\u5728\u670d\u52a1\u7aef\u5c55\u5f00\u6210\u56fe\u7247 token \u540e\u624d\u8d85:\u8bf4\u7684\u662f\u6a21\u578b\u957f\u5ea6
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"The decoder prompt (length 25123) is longer than the maximum model length of 16384. Make sure that `max_model_len` is no smaller than the number of text tokens plus multimodal tokens. For image inputs, the number of image tokens depends on the number of images, and possibly their aspect ratios as well.","type":"BadRequestError","param":null,"code":400}}""")) is ModelError.ContextTooLong)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":"Trying to keep the first 15857 tokens when context the overflows. However, the model is loaded with context length of only 4096 tokens, which is not enough. Try to load the model with a larger context length, or provide a shorter input. Error Data: n/a, Additional Data: n/a"}""")) is ModelError.ContextTooLong)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":"The number of tokens to keep from the initial prompt is greater than the context length. Try to load the model with a larger context length, or provide a shorter input. Error Data: n/a, Additional Data: n/a"}""")) is ModelError.ContextTooLong)
        // \u63d0\u5230 context\u3001\u8bf4\u7684\u5374\u4e0d\u662f\u8d85\u957f:\u7167\u65e7;\u62a5\u9519\u91cc\u56de\u663e\u4e86\u8bf7\u6c42\u91cc\u7684\u300ccontext window\u300d\u4e5f\u4e0d\u7b97
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"Invalid value for 'context': expected a string"}}""")) is ModelError.Server)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"Invalid type for 'messages[1].content': expected a string","input":"how big is your context window?"}}""")) is ModelError.Server)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"Invalid 'tools[3].function.name': string too long. Expected a string with maximum length 64, but got a string with length 67 instead."}}""")) is ModelError.Server)
        assertEquals("m", (errorFor(MockResponse().setResponseCode(404)) as ModelError.ModelNotFound).model)
        // \u7f51\u5173\u56de\u7684 404 \u4e0d\u4e00\u5b9a\u662f\u6a21\u578b\u540d\u4e0d\u5bf9:\u5e26\u4e0a\u5b83 JSON \u91cc\u7684\u539f\u8bdd;HTML \u9875\u4e0d\u5f53\u539f\u8bdd
        val gateway = errorFor(MockResponse().setResponseCode(404).setBody("""{"error":{"type":"not_found_error","message":"none of group/rpa's models is ready"}}""")) as ModelError.ModelNotFound
        assertEquals("none of group/rpa's models is ready", gateway.detail)
        assertEquals("", (errorFor(MockResponse().setResponseCode(404).setBody("<html><body>404 Not Found</body></html>")) as ModelError.ModelNotFound).detail)
        assertEquals(503, (errorFor(MockResponse().setResponseCode(503)) as ModelError.Server).status)
        // \u8fd9\u4e2a\u8d26\u53f7\u6ca1\u5f00\u901a\u8fd9\u4e2a\u6a21\u578b:\u4e0d\u5f53\u6210 Key \u6216\u8bf7\u6c42\u7684\u95ee\u9898
        val na = errorFor(MockResponse().setResponseCode(400).setBody("""{"code":"InvalidParameter","message":"The product is not activated."}""")) as ModelError.ModelNotAvailable
        assertEquals("m", na.model)
        assertEquals("The product is not activated.", na.detail)
        assertTrue(errorFor(MockResponse().setResponseCode(403).setBody("""{"error":{"message":"not authorized to access this model"}}""")) is ModelError.ModelNotAvailable)
        assertTrue(errorFor(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"m does not support tools"}}""")) is ModelError.ToolsUnsupported)
        assertTrue(errorFor(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)) is ModelError.Network)
    }

    @Test fun badResponses() = runTest {
        assertTrue(errorFor(ok("not json")) is ModelError.BadResponse)
        assertTrue(errorFor(ok("""{"choices":[]}""")) is ModelError.BadResponse)
        assertTrue(errorFor(ok("""{"foo":1}""")) is ModelError.BadResponse)
    }

    @Test fun toolResultRoundTrip() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        val hist = listOf(
            Message(Role.User, listOf(Part.Text("go")), Author.Orbit),
            Message(Role.Assistant, listOf(Part.Thinking("secret"), Part.ToolCall("c1", "phone_tap", """{"ref":"a1"}""")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("c1", "done", false)), Author.Orbit),
        )
        model().complete("s", hist, emptyList())
        val raw = server.takeRequest().body.readUtf8()
        assertFalse(raw.contains("secret"))
        val msgs: JsonArray = Json.parseToJsonElement(raw).jsonObject["messages"]!!.jsonArray
        val asst = msgs[2].jsonObject
        assertEquals("assistant", asst["role"]!!.jsonPrimitive.content)
        assertEquals("c1", asst["tool_calls"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
        assertEquals("""{"ref":"a1"}""", asst["tool_calls"]!!.jsonArray[0].jsonObject["function"]!!.jsonObject["arguments"]!!.jsonPrimitive.content)
        val tool = msgs[3].jsonObject
        assertEquals("tool", tool["role"]!!.jsonPrimitive.content)
        assertEquals("c1", tool["tool_call_id"]!!.jsonPrimitive.content)
        assertEquals("done", tool["content"]!!.jsonPrimitive.content)
    }

    private val tools = listOf(ToolSpec("phone_tap", "d", """{"type":"object"}"""))
    private val endpoint get() = server.url("/v1/chat/completions").toString()
    private fun texts(parts: List<Part>) = parts.map { if (it is Part.Thinking) it.text else it }

    /** \u4efb\u4f55\u5730\u5740\u6536\u5230\u7684 reasoning_content:\u5e26\u5de5\u5177\u7684\u8bf7\u6c42\u539f\u6837\u653e\u56de\u540c\u4e00\u4e2a\u5b57\u6bb5;\u522b\u5904\u6765\u7684\u601d\u8003\u4e0d\u53d1;\u4e0d\u5e26\u5de5\u5177\u4e0d\u56de\u4f20\u3002 */
    @Test fun reasoningContentReceivedHereIsReplayedWithTools() = runTest {
        val m = model()
        server.enqueue(ok("""{"choices":[{"finish_reason":"tool_calls","message":{"content":null,"reasoning_content":"\u5148\u627e\u5165\u53e3","tool_calls":[{"id":"c1","type":"function","function":{"name":"phone_tap","arguments":"{}"}}]}}]}"""))
        val first = m.complete("s", user, tools)
        assertEquals(listOf<Any>("\u5148\u627e\u5165\u53e3", Part.ToolCall("c1", "phone_tap", "{}")), texts(first.parts))
        server.takeRequest()

        val history = user + listOf(
            Message(Role.Assistant, first.parts, Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("c1", "done", false)), Author.Orbit),
            // \u6765\u5386\u4e0d\u660e\u7684(\u522b\u7684\u9002\u914d\u5668\u7ed9\u7684\u3001\u65e7\u7248\u672c\u5b58\u4e0b\u7684)\u4e0d\u53d1
            Message(Role.Assistant, listOf(Part.Thinking("\u522b\u5904\u60f3\u7684"), Part.Text("\u5df2\u6253\u5f00")), Author.Orbit),
            Message(Role.User, listOf(Part.Text("\u518d\u770b\u4e00\u4e0b")), Author.User),
        )
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        m.complete("s", history, tools)
        val messages = body()["messages"]!!.jsonArray.map { it.jsonObject }
        assertEquals("\u5148\u627e\u5165\u53e3", messages[2]["reasoning_content"]!!.jsonPrimitive.content)
        assertFalse("reasoning" in messages[2])
        assertEquals(JsonNull, messages[2]["content"])
        assertEquals("c1", messages[2]["tool_calls"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
        assertFalse("reasoning_content" in messages[4])

        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        m.complete("s", history, emptyList())
        assertFalse("reasoning_content" in body()["messages"]!!.jsonArray[2].jsonObject)
    }

    /** \u601d\u8003\u5728 `reasoning` \u5b57\u6bb5\u91cc\u6536\u5230\u7684,\u653e\u56de `reasoning`(\u4e0d\u6539\u6210 reasoning_content)\u3002 */
    @Test fun reasoningFieldIsReplayedUnderItsOwnName() = runTest {
        val m = model()
        server.enqueue(ok("""{"choices":[{"finish_reason":"tool_calls","message":{"content":"","reasoning":"\u60f3\u60f3","tool_calls":[{"id":"c1","type":"function","function":{"name":"phone_tap","arguments":"{}"}}]}}]}"""))
        val first = m.complete("s", user, tools)
        assertEquals("\u60f3\u60f3", (first.parts.first() as Part.Thinking).text)
        server.takeRequest()
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        m.complete("s", user + Message(Role.Assistant, first.parts, Author.Orbit) +
            Message(Role.Tool, listOf(Part.ToolResult("c1", "done", false)), Author.Orbit), tools)
        val assistant = body()["messages"]!!.jsonArray[2].jsonObject
        assertEquals("\u60f3\u60f3", assistant["reasoning"]!!.jsonPrimitive.content)
        assertFalse("reasoning_content" in assistant)
    }

    /** \u53e6\u4e00\u4e2a\u5730\u5740\u6536\u5230\u7684\u601d\u8003(\u6362\u4e86\u670d\u52a1\u5546)\u4e0d\u53d1\u7ed9\u8fd9\u4e00\u5bb6:\u5b83\u53ef\u80fd\u4e0d\u8ba4\u8fd9\u4e2a\u5b57\u6bb5\u3002 */
    @Test fun reasoningReceivedFromAnotherEndpointIsNotSent() = runTest {
        val elsewhere = Part.Thinking("\u90a3\u8fb9\u60f3\u7684", ReasoningVia.ReasoningContent.tag("https://other.example/v1/chat/completions"))
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        model().complete("s", user + Message(Role.Assistant, listOf(elsewhere, Part.Text("next")), Author.Orbit), tools)
        val assistant = body()["messages"]!!.jsonArray[2].jsonObject
        assertFalse("reasoning_content" in assistant)
        assertFalse("reasoning" in assistant)
        // \u540c\u4e00\u4e2a\u5730\u5740\u6536\u5230\u7684\u5c31\u53d1
        val here = Part.Thinking("\u8fd9\u8fb9\u60f3\u7684", ReasoningVia.ReasoningContent.tag(endpoint))
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        model().complete("s", user + Message(Role.Assistant, listOf(here, Part.Text("next")), Author.Orbit), tools)
        assertEquals("\u8fd9\u8fb9\u60f3\u7684", body()["messages"]!!.jsonArray[2].jsonObject["reasoning_content"]!!.jsonPrimitive.content)
    }

    /** \u6a21\u578b\u5217\u8868\u5199\u660e\u4e86\u601d\u8003\u5b57\u6bb5\u7684,\u6765\u5386\u4e0d\u660e\u7684\u601d\u8003(\u65e7\u7248\u672c\u5b58\u4e0b\u7684\u5386\u53f2)\u4e5f\u6309\u5b83\u56de\u4f20\u3002 */
    @Test fun modelsListedWithReasoningContentFieldReplayItWithTools() = runTest {
        val m = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "kimi-k3", caps(), OkHttpClient(), "reasoning_content")
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        val history = user + Message(Role.Assistant, listOf(Part.Thinking("\u5148\u60f3"), Part.Text("next")), Author.Orbit)
        m.complete("s", history, tools)
        assertEquals("\u5148\u60f3", body()["messages"]!!.jsonArray[2].jsonObject["reasoning_content"]!!.jsonPrimitive.content)
    }

    /** `content` \u662f\u5206\u5757\u6570\u7ec4:\u6587\u5b57\u5757\u662f\u56de\u7b54\u3001thinking \u5757\u662f\u601d\u8003;\u56de\u653e\u65f6\u6574\u6761\u6309\u5206\u5757\u653e\u56de,\u601d\u8003\u5757\u5728\u524d\u3002 */
    @Test fun chunkedContentIsParsedAndReplayedAsChunks() = runTest {
        val m = model()
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":[{"type":"thinking","thinking":[{"type":"text","text":"\u5148\u60f3"},{"type":"text","text":"\u518d\u60f3"}]},{"type":"text","text":"\u7b54\u6848"}]}}]}"""))
        val first = m.complete("s", user, tools)
        assertEquals(listOf<Any>("\u5148\u60f3\u518d\u60f3", Part.Text("\u7b54\u6848")), texts(first.parts))
        server.takeRequest()
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        m.complete("s", user + Message(Role.Assistant, first.parts, Author.Orbit) + Message(Role.User, listOf(Part.Text("\u63a5\u7740")), Author.User), tools)
        val content = body()["messages"]!!.jsonArray[2].jsonObject["content"]!!.jsonArray.map { it.jsonObject }
        assertEquals("thinking", content[0]["type"]!!.jsonPrimitive.content)
        assertEquals("\u5148\u60f3\u518d\u60f3", content[0]["thinking"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("text", content[1]["type"]!!.jsonPrimitive.content)
        assertEquals("\u7b54\u6848", content[1]["text"]!!.jsonPrimitive.content)
    }

    @Test fun readsPromptCacheHitTokens() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"prompt_tokens":900,"completion_tokens":10,"prompt_cache_hit_tokens":640,"prompt_cache_miss_tokens":260}}"""))
        assertEquals(Usage(900, 10, 640), model().complete("sys", user, emptyList()).usage)
        // \u7f3a prompt_tokens \u65f6\u7528\u547d\u4e2d + \u672a\u547d\u4e2d\u4e4b\u548c
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"completion_tokens":10,"prompt_cache_hit_tokens":640,"prompt_cache_miss_tokens":260}}"""))
        assertEquals(Usage(900, 10, 640), model().complete("sys", user, emptyList()).usage)
    }

    @Test fun readsCachedTokensDetails() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"prompt_tokens":500,"completion_tokens":7,"prompt_tokens_details":{"cached_tokens":128}}}"""))
        assertEquals(Usage(500, 7, 128), model().complete("sys", user, emptyList()).usage)
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"prompt_tokens":500,"completion_tokens":7}}"""))
        assertEquals(Usage(500, 7, 0), model().complete("sys", user, emptyList()).usage)
    }

    @Test fun readsReasoningTokensDetails() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"prompt_tokens":500,"completion_tokens":70,"completion_tokens_details":{"reasoning_tokens":64}}}"""))
        assertEquals(Usage(500, 70, 0, reasoningTokens = 64), model().complete("sys", user, emptyList()).usage)
        // \u62a5\u5f97\u6bd4\u8f93\u51fa\u8fd8\u591a\u7684\u6309\u8f93\u51fa\u622a
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"prompt_tokens":500,"completion_tokens":7,"completion_tokens_details":{"reasoning_tokens":64}}}"""))
        assertEquals(Usage(500, 7, 0, reasoningTokens = 7), model().complete("sys", user, emptyList()).usage)
    }

    @Test fun cachedTakesLargerFieldClampedToInput() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"prompt_tokens":900,"completion_tokens":1,"prompt_tokens_details":{"cached_tokens":100},"prompt_cache_hit_tokens":640}}"""))
        assertEquals(Usage(900, 1, 640), model().complete("sys", user, emptyList()).usage)
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}],"usage":{"prompt_tokens":900,"completion_tokens":1,"prompt_tokens_details":{"cached_tokens":1000}}}"""))
        assertEquals(Usage(900, 1, 900), model().complete("sys", user, emptyList()).usage)
    }

    // \u663e\u5f0f\u7f13\u5b58:\u7cfb\u7edf\u63d0\u793a\u8bcd\u548c\u6700\u540e\u4e00\u6761\u80fd\u6807\u7684\u6d88\u606f\u4e0a\u5e26 cache_control;\u524d\u9762\u7684\u6d88\u606f\u539f\u6837,\u4e24\u6b21\u8bf7\u6c42\u7684\u5f00\u5934\u9010\u5b57\u76f8\u540c
    @Test fun explicitCachingMarksSystemAndLastMessage() = runTest {
        val m = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m",
            Capabilities(true, true, 32000, false, promptCaching = PromptCaching.Explicit), OkHttpClient())
        val history = listOf(
            Message(Role.User, listOf(Part.Text("\u4efb\u52a1")), Author.Orbit),
            Message(Role.Assistant, listOf(Part.ToolCall("c1", "phone_observe", "{}")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("c1", "\u5c4f\u5e55", false)), Author.Orbit),
        )
        val reply = """{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}],"usage":{"prompt_tokens":3000,"completion_tokens":5,"prompt_tokens_details":{"cached_tokens":2048,"cache_creation_input_tokens":900}}}"""
        server.enqueue(ok(reply)); server.enqueue(ok(reply))
        val r = m.complete("SYS", history, emptyList())
        assertEquals(Usage(3000, 5, 2048), r.usage)
        val first = body()["messages"]!!.jsonArray.map { it.jsonObject }
        fun marks(msgs: List<kotlinx.serialization.json.JsonObject>) = msgs.mapIndexedNotNull { i, msg ->
            (msg["content"] as? JsonArray)?.takeIf { c -> c.any { "cache_control" in it.jsonObject } }?.let { i }
        }
        assertEquals(listOf(0, 3), marks(first))
        assertEquals("ephemeral", first[0]["content"]!!.jsonArray.last().jsonObject["cache_control"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("\u5c4f\u5e55", first[3]["content"]!!.jsonArray.single().jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("tool", first[3]["role"]!!.jsonPrimitive.content)

        // \u4e0b\u4e00\u6b65:\u591a\u4e86\u4e00\u8f6e;\u6807\u8bb0\u632a\u5230\u65b0\u7684\u6700\u540e\u4e00\u6761,\u4e4b\u524d\u90a3\u6761\u6062\u590d\u539f\u6837(\u670d\u52a1\u7aef\u6309\u5185\u5bb9\u627e\u5f00\u5934,\u6807\u8bb0\u672c\u8eab\u4e0d\u7b97\u5185\u5bb9)
        m.complete("SYS", history + Message(Role.Assistant, listOf(Part.ToolCall("c2", "phone_tap", "{}")), Author.Orbit) +
            Message(Role.Tool, listOf(Part.ToolResult("c2", "\u70b9\u4e86", false)), Author.Orbit), emptyList())
        val second = body()["messages"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf(0, 5), marks(second))
        assertEquals(first.subList(1, 3), second.subList(1, 3))
    }

    // \u6ca1\u6709 uncached \u6d88\u606f\u65f6\u8bf7\u6c42\u9010\u5b57\u4e0d\u53d8(\u9501\u4f4f\u52a0 uncached \u4e4b\u524d\u7684\u8bf7\u6c42\u5f62\u72b6),\u663e\u5f0f\u3001\u9690\u5f0f\u7f13\u5b58\u90fd\u770b
    @Test fun requestShapeWithoutUncachedIsUnchanged() = runTest {
        val history = listOf(
            Message(Role.User, listOf(Part.Text("goal")), Author.User),
            Message(Role.Assistant, listOf(Part.Text("ok"), Part.ToolCall("t1", "a", "{}")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("t1", "r1", false)), Author.Orbit),
            Message(Role.User, listOf(Part.Text("state 1")), Author.Orbit),
            Message(Role.Assistant, listOf(Part.Text("done")), Author.Orbit),
        )
        val tools = listOf(ToolSpec("a", "d", """{"type":"object"}"""), ToolSpec("b", "d", """{"type":"object"}"""))
        val explicit = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m",
            Capabilities(true, true, 32000, false, promptCaching = PromptCaching.Explicit), OkHttpClient())
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        explicit.complete("SYS", history, tools)
        val rawExplicit = server.takeRequest().body.readUtf8()
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        model().complete("SYS", history, tools)
        val rawImplicit = server.takeRequest().body.readUtf8()
        assertEquals(GOLDEN_OPENAI_EXPLICIT, rawExplicit)
        assertEquals(GOLDEN_OPENAI_IMPLICIT, rawImplicit)
    }

    // \u672b\u5c3e\u7684 uncached \u6d88\u606f\u4e0d\u5e26\u79fb\u52a8\u6807\u8bb0:\u6807\u8bb0\u843d\u5728\u5b83\u524d\u9762\u6700\u540e\u4e00\u6761\u80fd\u6807\u7684\u6d88\u606f\u4e0a,uncached \u90a3\u6761\u539f\u6837\u53d1
    @Test fun explicitCachingSkipsTrailingUncachedMessages() = runTest {
        val m = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m",
            Capabilities(true, true, 32000, false, promptCaching = PromptCaching.Explicit), OkHttpClient())
        val history = listOf(
            Message(Role.User, listOf(Part.Text("\u4efb\u52a1")), Author.User),
            Message(Role.Assistant, listOf(Part.ToolCall("c1", "a", "{}")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("c1", "\u5c4f\u5e55", false)), Author.Orbit),
        )
        val notes = listOf(
            Message(Role.User, listOf(Part.Text("board v1")), Author.Orbit, uncached = true),
            Message(Role.User, listOf(Part.Text("memory")), Author.Orbit, uncached = true),
        )
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        m.complete("SYS", history + notes, emptyList())
        val sent = body()["messages"]!!.jsonArray.map { it.jsonObject }
        val marks = sent.mapIndexedNotNull { i, msg ->
            (msg["content"] as? JsonArray)?.takeIf { c -> c.any { "cache_control" in it.jsonObject } }?.let { i }
        }
        assertEquals(listOf(0, 3), marks)
        assertEquals("tool", sent[3]["role"]!!.jsonPrimitive.content)
        assertEquals(listOf("board v1", "memory"), sent.drop(4).map { it["content"]!!.jsonPrimitive.content })
    }

    @Test fun implicitCachingSendsNoMarks() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""))
        model().complete("SYS", user, emptyList())
        assertFalse(body().toString().contains("cache_control"))
    }

    @Test fun sendsReasoningEffortOnlyWhenChosen() = runTest {
        val reply = """{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""
        server.enqueue(ok(reply))
        OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "sk-x", "m", caps(), OkHttpClient(), reasoningEffort = "high")
            .complete("s", user, emptyList())
        assertEquals("high", body()["reasoning_effort"]!!.jsonPrimitive.content)

        server.enqueue(ok(reply))
        model().complete("s", user, emptyList())
        assertFalse(body().containsKey("reasoning_effort"))
    }

    // \u63d2\u8bdd\u6253\u65ad\u540e:\u534a\u622a\u56de\u590d\u662f\u4e00\u6761\u53ea\u6709\u6587\u5b57\u7684 assistant \u6d88\u606f,\u4e0d\u5e26\u8c03\u7528\u548c\u601d\u8003\u5b57\u6bb5;\u540e\u9762\u4e24\u6761 user \u6d88\u606f\u5404\u81ea\u539f\u6837\u53d1\u51fa
    @Test fun interruptedReplyIsAPlainAssistantMessageBeforeTheSteer() = runTest {
        server.enqueue(ok("""{"choices":[{"finish_reason":"stop","message":{"content":"\u597d"}}]}"""))
        model().complete("s", InterruptedHistory.messages, emptyList())
        val msgs = body()["messages"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("system", "user", "assistant", "user", "user"), msgs.map { it["role"]!!.jsonPrimitive.content })
        assertEquals(setOf("role", "content"), msgs[2].keys)
        assertEquals(InterruptedHistory.PARTIAL, msgs[2]["content"]!!.jsonPrimitive.content)
        assertEquals(InterruptedHistory.STEER, msgs[3]["content"]!!.jsonPrimitive.content)
        assertEquals(InterruptedHistory.RUNTIME, msgs[4]["content"]!!.jsonPrimitive.content)
    }

    private companion object {
        const val GOLDEN_OPENAI_EXPLICIT =
            """{"model":"m","messages":[{"role":"system","content":[{"type":"text","text":"SYS","cache_control":{"type":"ephemeral"}}]},{"role":"user","content":"goal"},{"role":"assistant","content":"ok","tool_calls":[{"id":"t1","type":"function","function":{"name":"a","arguments":"{}"}}]},{"role":"tool","tool_call_id":"t1","content":"r1"},{"role":"user","content":[{"type":"text","text":"state 1","cache_control":{"type":"ephemeral"}}]},{"role":"assistant","content":"done"}],"tools":[{"type":"function","function":{"name":"a","description":"d","parameters":{"type":"object"}}},{"type":"function","function":{"name":"b","description":"d","parameters":{"type":"object"}}}],"stream":false}"""
        const val GOLDEN_OPENAI_IMPLICIT =
            """{"model":"m","messages":[{"role":"system","content":"SYS"},{"role":"user","content":"goal"},{"role":"assistant","content":"ok","tool_calls":[{"id":"t1","type":"function","function":{"name":"a","arguments":"{}"}}]},{"role":"tool","tool_call_id":"t1","content":"r1"},{"role":"user","content":"state 1"},{"role":"assistant","content":"done"}],"tools":[{"type":"function","function":{"name":"a","description":"d","parameters":{"type":"object"}}},{"type":"function","function":{"name":"b","description":"d","parameters":{"type":"object"}}}],"stream":false}"""
    }
}
