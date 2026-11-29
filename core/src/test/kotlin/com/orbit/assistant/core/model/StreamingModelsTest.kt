package com.orbit.assistant.core.model

import com.orbit.assistant.core.agent.RetryPolicy
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StreamingModelsTest {
    private lateinit var server: MockWebServer
    private val caps = Capabilities(true, false, 32000, false)
    private val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun event(data: String) = "data: $data\n\n"
    private fun stream(vararg data: String) = MockResponse().setHeader("Content-Type", "text/event-stream")
        .setBody(data.joinToString("") { event(it) })

    @Test fun openAiStreamsTextAndAssemblesSplitToolCall() = runTest {
        server.enqueue(stream(
            """{"choices":[{"delta":{"reasoning_content":"private","content":"\u5148"}}]}""",
            """{"choices":[{"delta":{"content":"\u770b","tool_calls":[{"index":0,"id":"c1","function":{"name":"phone_","arguments":"{\"re"}}]}}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"tap","arguments":"f\":\"a1\"}"}}]},"finish_reason":"tool_calls"}]}""",
            """{"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":3}}""",
            "[DONE]",
        ))
        val updates = mutableListOf<String>()
        val model = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
        val reply = model.completeStreaming("s", user, emptyList(), updates::add)
        assertEquals(listOf("\u5148", "\u5148\u770b"), updates)
        val thinking = Part.Thinking("private", ReasoningVia.ReasoningContent.tag(server.url("/v1/chat/completions").toString()))
        assertEquals(listOf(thinking, Part.Text("\u5148\u770b"), Part.ToolCall("c1", "phone_tap", """{"ref":"a1"}""")), reply.parts)
        assertEquals(StopReason.ToolUse, reply.stopReason)
        assertEquals(Usage(10, 3), reply.usage)
        assertTrue(server.takeRequest().body.readUtf8().contains("\"stream\":true"))
    }

    /** \u6d41\u5f0f\u91cc\u601d\u8003\u5728 `reasoning` \u5b57\u6bb5\u3001\u6216 `content` \u662f\u5206\u5757\u6570\u7ec4\u7684,\u90fd\u8ba4\u51fa\u6765,\u8bb0\u4e0b\u6536\u5230\u7684\u4f4d\u7f6e\u3002 */
    @Test fun openAiStreamReadsReasoningFieldAndChunkedContent() = runTest {
        val model = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
        val endpoint = server.url("/v1/chat/completions").toString()
        server.enqueue(stream(
            """{"choices":[{"delta":{"reasoning":"\u60f3"}}]}""",
            """{"choices":[{"delta":{"reasoning":"\u597d\u4e86","content":"\u7b54"}}]}""",
            """{"choices":[{"delta":{},"finish_reason":"stop"}]}""",
            "[DONE]",
        ))
        val reply = model.completeStreaming("s", user, emptyList()) {}
        assertEquals(listOf(Part.Thinking("\u60f3\u597d\u4e86", ReasoningVia.Reasoning.tag(endpoint)), Part.Text("\u7b54")), reply.parts)

        server.enqueue(stream(
            """{"choices":[{"delta":{"content":[{"type":"thinking","thinking":[{"type":"text","text":"\u5148"}]}]}}]}""",
            """{"choices":[{"delta":{"content":[{"type":"thinking","thinking":[{"type":"text","text":"\u60f3"}]}]}}]}""",
            """{"choices":[{"delta":{"content":"\u7b54\u6848"}}]}""",
            """{"choices":[{"delta":{},"finish_reason":"stop"}]}""",
            "[DONE]",
        ))
        val updates = mutableListOf<String>()
        val chunked = model.completeStreaming("s", user, emptyList(), updates::add)
        assertEquals(listOf(Part.Thinking("\u5148\u60f3", ReasoningVia.ThinkingChunks.tag(endpoint)), Part.Text("\u7b54\u6848")), chunked.parts)
        assertEquals(listOf("\u7b54\u6848"), updates)
    }

    @Test fun anthropicStreamsTextAndToolInput() = runTest {
        server.enqueue(stream(
            """{"type":"message_start","message":{"usage":{"input_tokens":10,"output_tokens":0}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"\u597d"}}""",
            """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"t1","name":"phone_tap","input":{}}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"ref\":\"a1\"}"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":5}}""",
            """{"type":"message_stop"}""",
        ))
        val updates = mutableListOf<String>()
        val model = AnthropicModel(server.url("/").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
        val reply = model.completeStreaming("s", user, emptyList(), updates::add)
        assertEquals(listOf("\u597d"), updates)
        assertEquals(listOf(Part.Text("\u597d"), Part.ToolCall("t1", "phone_tap", """{"ref":"a1"}""")), reply.parts)
        assertEquals(Usage(10, 5), reply.usage)
    }

    /**
     * message_delta \u91cc\u7684\u7528\u91cf\u662f\u7d2f\u8ba1\u503c,\u8f93\u5165\u548c\u7f13\u5b58\u4e5f\u53ef\u80fd\u5728\u8fd9\u91cc\u66f4\u65b0(\u7b2c\u4e00\u7ec4\u6570\u503c\u53d6\u81ea\u63a5\u53e3\u6587\u6863\u91cc\u7684\u6d41\u5f0f\u793a\u4f8b):\u5e26\u4e86\u7684\u5b57\u6bb5\u4ee5\u5b83\u4e3a\u51c6,
     * \u6ca1\u5e26\u7684\u3001\u503c\u4e3a null \u6216\u4e0d\u662f\u6574\u6570\u7684\u6cbf\u7528 message_start \u7684;message_start \u5168\u662f 0 \u6216\u6ca1\u7ed9\u7528\u91cf\u65f6,\u6309 message_delta \u8bb0\u3002
     */
    @Test fun anthropicStreamTakesCumulativeUsageFromMessageDelta() = runTest {
        fun reply(start: String, delta: String) = stream(
            """{"type":"message_start","message":{$start}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"\u597d"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":$delta}""",
            """{"type":"message_stop"}""",
        )
        server.enqueue(reply(
            """"usage":{"input_tokens":2679,"cache_creation_input_tokens":0,"cache_read_input_tokens":0,"output_tokens":3}""",
            """{"input_tokens":10682,"cache_creation_input_tokens":0,"cache_read_input_tokens":0,"output_tokens":510}""",
        ))
        server.enqueue(reply(
            """"usage":{"input_tokens":10,"cache_read_input_tokens":100,"output_tokens":1}""",
            """{"output_tokens":5,"cache_read_input_tokens":null,"input_tokens":12.5}""",
        ))
        server.enqueue(reply(
            """"usage":{"input_tokens":0,"cache_creation_input_tokens":0,"cache_read_input_tokens":0,"output_tokens":0}""",
            """{"input_tokens":5,"cache_creation_input_tokens":20,"cache_read_input_tokens":100,"output_tokens":7}""",
        ))
        server.enqueue(reply("", """{"input_tokens":7,"output_tokens":2}"""))
        assertEquals(Usage(10682, 510, cacheReported = true), anthropic().completeStreaming("s", user, emptyList()) {}.usage)
        assertEquals(Usage(110, 5, 100), anthropic().completeStreaming("s", user, emptyList()) {}.usage)
        assertEquals(Usage(125, 7, 100), anthropic().completeStreaming("s", user, emptyList()) {}.usage)
        assertEquals(Usage(7, 2), anthropic().completeStreaming("s", user, emptyList()) {}.usage)
    }

    @Test fun geminiStreamsTextAndKeepsExplicitCallId() = runTest {
        server.enqueue(stream(
            """{"candidates":[{"content":{"parts":[{"text":"\u4f60"}]}}]}""",
            """{"candidates":[{"content":{"parts":[{"text":"\u597d"},{"functionCall":{"id":"call9","name":"phone_tap","args":{}}}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":7,"candidatesTokenCount":3}}""",
        ))
        val updates = mutableListOf<String>()
        val model = GeminiModel(server.url("/").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
        val reply = model.completeStreaming("s", user, emptyList(), updates::add)
        assertEquals(listOf("\u4f60", "\u4f60\u597d"), updates)
        assertEquals(listOf(Part.Text("\u4f60\u597d"), Part.ToolCall("call9", "phone_tap", "{}")), reply.parts)
        assertEquals(StopReason.ToolUse, reply.stopReason)
        assertEquals("/v1beta/models/m:streamGenerateContent?alt=sse", server.takeRequest().path)
    }

    private fun openAi() = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
    private fun anthropic() = AnthropicModel(server.url("/").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
    private fun gemini() = GeminiModel(server.url("/").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())

    /** \u6ca1\u6536\u5c3e\u5c31\u65ad\u5f00\u7684\u6d41\u4e0d\u80fd\u5f53\u6210\u56de\u7b54,\u800c\u662f\u53ef\u91cd\u8bd5\u7684\u4e00\u65f6\u6545\u969c(\u548c\u63a5\u53e3\u914d\u7f6e\u65e0\u5173)\u3002 */
    private suspend fun assertCut(model: StreamingChatModel) {
        try {
            model.completeStreaming("s", user, emptyList()) {}
            throw AssertionError("\u5e94\u62d2\u7edd\u4e0d\u5b8c\u6574\u54cd\u5e94")
        } catch (e: ModelError.StreamCut) {
            assertTrue(RetryPolicy.transient(e))
        }
    }

    @Test fun openAiStreamCutAfterOneChunkIsRetryable() = runTest {
        server.enqueue(stream("""{"choices":[{"delta":{"content":"\u534a\u53e5"}}]}"""))
        assertCut(openAi())
    }

    @Test fun anthropicStreamCutAfterOneChunkIsRetryable() = runTest {
        server.enqueue(stream(
            """{"type":"message_start","message":{"usage":{"input_tokens":10,"output_tokens":0}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"\u534a\u53e5"}}""",
        ))
        assertCut(anthropic())
    }

    @Test fun geminiStreamCutAfterOneChunkIsRetryable() = runTest {
        server.enqueue(stream("""{"candidates":[{"content":{"parts":[{"text":"\u534a\u53e5"}]}}]}"""))
        assertCut(gemini())
    }

    /** \u4e8b\u4ef6\u6d41\u4e00\u5e27\u90fd\u6ca1\u6765\u5c31\u65ad\u4e86(\u6bd4\u5982\u957f\u65f6\u95f4\u601d\u8003\u65f6\u88ab\u7f51\u5173\u6390\u65ad),\u540c\u6837\u662f\u53ef\u91cd\u8bd5\u7684\u65ad\u6d41\u3002 */
    @Test fun eventStreamCutBeforeAnyEventIsRetryable() = runTest {
        server.enqueue(stream())
        assertCut(openAi())
    }

    /** \u6210\u529f\u54cd\u5e94\u5374\u65e2\u4e0d\u662f\u4e8b\u4ef6\u6d41\u3001\u4e5f\u6ca1\u6709\u4efb\u4f55\u4e8b\u4ef6(\u5730\u5740\u6307\u5230\u4e86\u7f51\u9875):\u662f\u914d\u7f6e\u95ee\u9898,\u4e0d\u91cd\u8bd5\u3002 */
    @Test fun nonStreamBodyWithoutEventsIsBadResponse() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("<html>hi</html>"))
        try {
            openAi().completeStreaming("s", user, emptyList()) {}
            throw AssertionError("\u5e94\u62d2\u7edd\u975e\u6d41\u5f0f\u5185\u5bb9")
        } catch (e: ModelError.BadResponse) {
            assertTrue(!RetryPolicy.transient(e))
        }
    }

    /** \u6536\u5230\u7ed3\u675f\u539f\u56e0\u5c31\u7b97\u5b8c\u6574:\u6709\u7684\u7aef\u70b9\u4e0d\u53d1\u6700\u540e\u7684\u7ed3\u675f\u6807\u8bb0\u3002 */
    @Test fun openAiFinishReasonWithoutDoneIsComplete() = runTest {
        server.enqueue(stream("""{"choices":[{"delta":{"content":"\u597d\u4e86"},"finish_reason":"stop"}]}"""))
        val reply = openAi().completeStreaming("s", user, emptyList()) {}
        assertEquals(listOf(Part.Text("\u597d\u4e86")), reply.parts)
        assertEquals(StopReason.EndTurn, reply.stopReason)
    }

    @Test fun anthropicStopReasonWithoutMessageStopIsComplete() = runTest {
        server.enqueue(stream(
            """{"type":"message_start","message":{"usage":{"input_tokens":10,"output_tokens":0}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"\u597d\u4e86"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":2}}""",
        ))
        val reply = anthropic().completeStreaming("s", user, emptyList()) {}
        assertEquals(listOf(Part.Text("\u597d\u4e86")), reply.parts)
        assertEquals(StopReason.EndTurn, reply.stopReason)
    }

    @Test fun geminiFinishReasonIsComplete() = runTest {
        server.enqueue(stream("""{"candidates":[{"content":{"parts":[{"text":"\u597d\u4e86"}]},"finishReason":"STOP"}]}"""))
        val reply = gemini().completeStreaming("s", user, emptyList()) {}
        assertEquals(listOf(Part.Text("\u597d\u4e86")), reply.parts)
        assertEquals(StopReason.EndTurn, reply.stopReason)
    }

    @Test fun openAiCompatibleEndpointCanStreamWithoutUsageOption() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("unknown field stream_options"))
        server.enqueue(stream(
            """{"choices":[{"delta":{"content":"\u7ee7\u7eed"},"finish_reason":"stop"}]}""",
            "[DONE]",
        ))
        val model = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
        val updates = mutableListOf<String>()
        assertEquals(listOf(Part.Text("\u7ee7\u7eed")), model.completeStreaming("s", user, emptyList(), updates::add).parts)
        assertEquals(listOf("\u7ee7\u7eed"), updates)
        assertTrue(server.takeRequest().body.readUtf8().contains("stream_options"))
        val retried = server.takeRequest().body.readUtf8()
        assertTrue(retried.contains("\"stream\":true"))
        assertTrue(!retried.contains("stream_options"))
    }
}
