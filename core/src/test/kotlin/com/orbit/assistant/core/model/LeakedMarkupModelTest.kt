package com.orbit.assistant.core.model

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * \u7aef\u5230\u7aef:\u670d\u52a1\u5546\u628a\u5de5\u5177\u8c03\u7528\u6807\u8bb0\u5199\u5728 content \u91cc(\u800c\u4e0d\u662f tool_calls)\u65f6,
 * \u9002\u914d\u5668\u8981\u628a\u5b83\u8fd8\u539f\u6210\u771f\u6b63\u7684\u5de5\u5177\u8c03\u7528,\u754c\u9762\u4e0a\u4e0d\u80fd\u51fa\u73b0\u6807\u8bb0\u672c\u8eab\u3002
 */
class LeakedMarkupModelTest {
    private lateinit var server: MockWebServer
    private val caps = Capabilities(true, false, 32000, false)
    private val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun model() = OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m", caps, OkHttpClient())
    private fun event(data: String) = "data: $data\n\n"

    private val leaked = "<\uff5c\uff5cDSML\uff5c\uff5c calls>" +
        "<\uff5c\uff5cDSML\uff5c\uff5c invoke name=\"phone_observe\">" +
        "<\uff5c\uff5cDSML\uff5c\uff5c parameter name=\"scope\" string=\"true\">screen</\uff5c\uff5cDSML\uff5c\uff5c parameter>" +
        "</\uff5c\uff5cDSML\uff5c\uff5c invoke></\uff5c\uff5cDSML\uff5c\uff5c calls>"

    private fun body(content: String) = buildJsonObject {
        putJsonArray("choices") {
            add(buildJsonObject {
                put("finish_reason", "stop")
                putJsonObject("message") { put("content", content) }
            })
        }
    }.toString()

    @Test fun nonStreamingContentWithDsmlBecomesToolCall() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(body("\u6211\u5148\u770b\u4e00\u773c$leaked")))
        val reply = model().complete("s", user, listOf(ToolSpec("phone_observe", "d", """{"type":"object"}""")))
        val call = reply.parts.filterIsInstance<Part.ToolCall>().single()
        assertEquals("phone_observe", call.name)
        assertEquals("screen", kotlinx.serialization.json.Json.parseToJsonElement(call.argsJson)
            .let { (it as kotlinx.serialization.json.JsonObject)["scope"]!!.toString().trim('"') })
        assertEquals(StopReason.ToolUse, reply.stopReason)
        val text = reply.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }
        assertEquals("\u6211\u5148\u770b\u4e00\u773c", text)
    }

    @Test fun streamingNeverShowsMarkupAndRecoversCall() = runTest {
        val chunks = listOf(
            "\u6211\u5148",
            "\u67e5\u4e00\u4e0b<\uff5c\uff5cDSML\uff5c\uff5c invoke name=\"phone_observe\">",
            "<\uff5c\uff5cDSML\uff5c\uff5c parameter name=\"scope\" string=\"true\">screen</\uff5c\uff5cDSML\uff5c\uff5c parameter>",
            "</\uff5c\uff5cDSML\uff5c\uff5c invoke>",
        )
        val data = chunks + listOf("[DONE]")
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(data.joinToString("") { event(if (it == "[DONE]") it else chunkJson(it)) }),
        )
        val updates = mutableListOf<String>()
        val reply = model().completeStreaming("s", user, listOf(ToolSpec("phone_observe", "d", "{}")), updates::add)
        assertTrue(updates.none { it.contains("DSML") || it.contains("invoke") })
        assertEquals("phone_observe", reply.parts.filterIsInstance<Part.ToolCall>().single().name)
        assertEquals(StopReason.ToolUse, reply.stopReason)
        val text = reply.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }
        assertFalse(text.contains("DSML"))
        assertEquals("\u6211\u5148\u67e5\u4e00\u4e0b", text)
    }

    private fun chunkJson(text: String) = buildJsonObject {
        putJsonArray("choices") { add(buildJsonObject { putJsonObject("delta") { put("content", text) } }) }
    }.toString()
}
