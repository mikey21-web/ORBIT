package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.FakeSandbox
import com.orbit.assistant.core.model.AnthropicModel
import com.orbit.assistant.core.model.BearerToken
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.GeminiModel
import com.orbit.assistant.core.model.OpenAiCompatModel
import com.orbit.assistant.core.model.PromptCaching
import com.orbit.assistant.core.model.ResponsesModel
import com.orbit.assistant.core.testing.Screen
import com.orbit.assistant.core.testing.ScriptedScreen
import com.orbit.assistant.core.testing.label
import com.orbit.assistant.core.screen.uistate.ScreenPort
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList

/**
 * [PrefixStabilityTest] \u7684\u540c\u4e00\u4e2a\u5047\u4efb\u52a1,\u6362\u6210\u53e6\u5916\u51e0\u79cd\u63a5\u53e3\u7684\u9002\u914d\u5668(Responses\u3001Anthropic\u3001Gemini,\u4ee5\u53ca\u5e26\u663e\u5f0f\u7f13\u5b58\u6807\u8bb0\u7684
 * OpenAI \u517c\u5bb9\u63a5\u53e3),\u6309\u7ebf\u4e0a\u5b57\u8282\u67e5\u540c\u6837\u51e0\u6761:\u533a 0(\u7cfb\u7edf\u63d0\u793a\u8bcd\u3001\u5de5\u5177)\u53ea\u5728\u5c55\u5f00\u4e00\u7ec4\u65f6\u53d8,\u5c55\u5f00\u65f6\u6392\u5728\u524d\u9762\u7684\u5de5\u5177\u9010\u5b57\u4e0d\u53d8;
 * \u5386\u53f2\u53ea\u8ffd\u52a0,\u53ea\u6709\u538b\u7f29\u7684\u90a3\u51e0\u6b21\u6539\u5199;\u56de\u653e\u7684\u601d\u8003(\u52a0\u5bc6\u601d\u8003\u3001\u5e26\u7b7e\u540d\u7684\u601d\u8003\u3001thoughtSignature)\u6bcf\u4e00\u6b65\u90fd\u5e26\u9f50;
 * \u533a 0 \u548c\u6d88\u606f\u4ee5\u5916\u7684\u9876\u5c42\u5b57\u6bb5(\u601d\u8003\u6863\u4f4d\u3001\u8f93\u51fa\u4e0a\u9650\u7b49)\u6bcf\u6b21\u76f8\u540c\u3002
 * \u7f13\u5b58\u6807\u8bb0(cache_control)\u6bcf\u6b21\u632a\u5230\u6700\u540e\u4e00\u6761,\u6807\u8bb0\u672c\u8eab\u4e0d\u8fdb\u7f13\u5b58\u7684\u952e,\u6bd4\u5bf9\u524d\u53bb\u6389;Anthropic \u4e00\u6b21\u8bf7\u6c42\u7684\u6807\u8bb0\u4e0d\u8d85\u8fc7 4 \u4e2a\u3002
 */
class PrefixStabilityAdaptersTest {
    private val servers = mutableListOf<MockWebServer>()
    private val pad = "\u7b2c\u51e0\u9879\u5185\u5bb9".repeat(30)

    @After fun tearDown() = servers.forEach { it.shutdown() }

    /** \u4e00\u79cd\u63a5\u53e3:\u600e\u4e48\u5efa\u9002\u914d\u5668\u3001\u8bf7\u6c42\u600e\u4e48\u62c6\u6210\u533a 0 \u4e0e\u9010\u6761\u6d88\u606f\u3001\u600e\u4e48\u56de\u5de5\u5177\u8c03\u7528\u548c\u6700\u7ec8\u56de\u7b54\u3002 */
    private interface Api {
        fun model(url: String, vision: Boolean, contextTokens: Int): ChatModel
        /** \u533a 0 \u4e0e\u9010\u6761\u6d88\u606f\u5360\u7684\u9876\u5c42\u5b57\u6bb5;\u5176\u4f59\u9876\u5c42\u5b57\u6bb5\u6bcf\u6b21\u8bf7\u6c42\u90fd\u8be5\u4e00\u6837\u3002 */
        val keys: Set<String>
        /** \u5047\u56de\u590d\u91cc\u6bcf\u4e00\u6b65\u56de\u653e\u503c\u7684\u524d\u7f00(\u7b2c n \u6b65\u662f\u524d\u7f00\u52a0 n);\u6ca1\u6709\u56de\u653e\u7684\u63a5\u53e3\u4e3a null\u3002 */
        val replay: String?
        /** 80K \u7a97\u53e3\u4e0b\u6539\u5199\u524d\u7f00\u7684\u8bf7\u6c42(\u538b\u7f29),\u89c1 [PrefixStabilityTest.compaction]\u3002 */
        val compactions: List<Int>
        fun zone0(body: JsonObject): String
        /** \u9010\u6761\u6d88\u606f(\u6761\u76ee),\u53bb\u6389\u4e86\u7f13\u5b58\u6807\u8bb0\u3002 */
        fun messages(body: JsonObject): List<String>
        /** \u9010\u4e2a\u5de5\u5177\u7684\u539f\u6837\u5b57\u8282\u4e0e\u540d\u5b57\u3002 */
        fun tools(body: JsonObject): List<Pair<String, String>>
        fun call(step: Int, name: String, args: JsonObject, promptTokens: Int): MockResponse
        fun answer(promptTokens: Int): MockResponse
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
    private fun sse(vararg data: String) = MockResponse().setHeader("Content-Type", "text/event-stream")
        .setBody(data.joinToString("") { "data: $it\n\n" })

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    private fun strip(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.filterKeys { it != "cache_control" }.mapValues { strip(it.value) })
        is JsonArray -> JsonArray(e.map(::strip))
        else -> e
    }

    private val responses = object : Api {
        override fun model(url: String, vision: Boolean, contextTokens: Int) = ResponsesModel(
            "$url/v1", BearerToken.fixed("k"), "m", Capabilities(true, vision, contextTokens, true), OkHttpClient(), reasoningEffort = "medium",
        )
        override val keys = setOf("instructions", "tools", "input")
        override val replay = "ENC"
        override val compactions = listOf(12, 21, 30)
        override fun zone0(body: JsonObject) = body["instructions"].toString() + body["tools"]
        override fun messages(body: JsonObject) = body["input"]!!.jsonArray.map { it.toString() }
        override fun tools(body: JsonObject) = body["tools"]!!.jsonArray.map { it.toString() to it.jsonObject.str("name")!! }
        override fun call(step: Int, name: String, args: JsonObject, promptTokens: Int): MockResponse {
            val call = buildJsonObject {
                put("type", "function_call"); put("id", "fc_$step"); put("call_id", "call_$step"); put("name", name); put("arguments", args.toString())
            }
            return sse(
                """{"type":"response.output_item.done","item":{"type":"reasoning","id":"rs_$step","summary":[],"encrypted_content":"ENC$step"}}""",
                """{"type":"response.output_item.done","item":$call}""",
                completed(promptTokens),
            )
        }
        override fun answer(promptTokens: Int) = sse(
            """{"type":"response.output_item.done","item":{"type":"message","role":"assistant","content":[{"type":"output_text","text":"\u770b\u5b8c\u4e86"}]}}""",
            completed(promptTokens),
        )
        private fun completed(promptTokens: Int) =
            """{"type":"response.completed","response":{"status":"completed","usage":{"input_tokens":$promptTokens,"output_tokens":10}}}"""
    }

    private val anthropic = object : Api {
        override fun model(url: String, vision: Boolean, contextTokens: Int) =
            AnthropicModel(url, "k", "m", Capabilities(true, vision, contextTokens, true), OkHttpClient(), reasoningEffort = "medium")
        override val keys = setOf("system", "tools", "messages")
        override val replay = "SIG"
        override val compactions = listOf(12, 21, 30)
        override fun zone0(body: JsonObject) = strip(body["system"]!!).toString() + strip(body["tools"]!!)
        override fun messages(body: JsonObject) = body["messages"]!!.jsonArray.map { strip(it).toString() }
        override fun tools(body: JsonObject) = body["tools"]!!.jsonArray.map { strip(it).toString() to it.jsonObject.str("name")!! }
        override fun call(step: Int, name: String, args: JsonObject, promptTokens: Int) = json(
            """{"content":[{"type":"thinking","thinking":"\u60f3\u7b2c${step}\u6b65","signature":"SIG$step"},""" +
                """{"type":"tool_use","id":"tu_$step","name":"$name","input":$args}],""" +
                """"stop_reason":"tool_use","usage":{"input_tokens":$promptTokens,"output_tokens":10}}""",
        )
        override fun answer(promptTokens: Int) = json(
            """{"content":[{"type":"text","text":"\u770b\u5b8c\u4e86"}],"stop_reason":"end_turn","usage":{"input_tokens":$promptTokens,"output_tokens":10}}""",
        )
    }

    private val gemini = object : Api {
        override fun model(url: String, vision: Boolean, contextTokens: Int) =
            GeminiModel(url, "k", "m", Capabilities(true, vision, contextTokens, true), OkHttpClient(), reasoningEffort = "medium")
        override val keys = setOf("systemInstruction", "tools", "contents")
        override val replay = "TS"
        // \u8bf7\u6c42\u5b57\u8282\u6bd4\u53e6\u5916\u4e09\u79cd\u7565\u5c11,\u79bb\u89e6\u53d1\u70b9\u53ea\u5dee\u4e00\u70b9:\u63d0\u793a\u8bcd\u6216\u5de5\u5177\u8bf4\u660e\u957f\u77ed\u4e00\u53d8,\u8d8a\u8fc7\u89e6\u53d1\u70b9\u7684\u90a3\u4e00\u6b65\u5c31\u53ef\u80fd\u548c\u53e6\u5916\u4e09\u79cd\u5dee\u4e00\u6b65
        // (\u66fe\u7ecf\u662f 13\u300124);\u73b0\u5728\u548c\u53e6\u5916\u4e09\u79cd\u540c\u4e00\u6b65\u8d8a\u8fc7
        override val compactions = listOf(12, 21, 30)
        override fun zone0(body: JsonObject) = body["systemInstruction"].toString() + body["tools"]
        override fun messages(body: JsonObject) = body["contents"]!!.jsonArray.map { it.toString() }
        override fun tools(body: JsonObject) = body["tools"]!!.jsonArray.flatMap { t ->
            t.jsonObject["functionDeclarations"]!!.jsonArray.map { it.toString() to it.jsonObject.str("name")!! }
        }
        override fun call(step: Int, name: String, args: JsonObject, promptTokens: Int) =
            reply("""{"functionCall":{"name":"$name","args":$args},"thoughtSignature":"TS$step"}""", promptTokens)
        override fun answer(promptTokens: Int) = reply("""{"text":"\u770b\u5b8c\u4e86"}""", promptTokens)
        private fun reply(part: String, promptTokens: Int) = json(
            """{"candidates":[{"content":{"role":"model","parts":[$part]},"finishReason":"STOP"}],""" +
                """"usageMetadata":{"promptTokenCount":$promptTokens,"candidatesTokenCount":10}}""",
        )
    }

    /** OpenAI \u517c\u5bb9\u63a5\u53e3\u91cc\u8981\u6807\u7f13\u5b58\u7684\u90a3\u79cd(\u90e8\u5206\u670d\u52a1\u5546\u7684\u517c\u5bb9\u63a5\u53e3\u5982\u6b64):\u6bcf\u6b21\u628a\u6807\u8bb0\u632a\u5230\u6700\u540e\u4e00\u6761\u3002 */
    private val explicitCompat = object : Api {
        override fun model(url: String, vision: Boolean, contextTokens: Int) = OpenAiCompatModel(
            "$url/v1", "k", "m", Capabilities(true, vision, contextTokens, false, promptCaching = PromptCaching.Explicit), OkHttpClient(),
        )
        override val keys = setOf("messages", "tools")
        override val replay = null
        override val compactions = listOf(12, 21, 30)
        override fun zone0(body: JsonObject) = strip(body["messages"]!!.jsonArray.first()).toString() + body["tools"]
        override fun messages(body: JsonObject) = body["messages"]!!.jsonArray.drop(1).map { plain(strip(it).jsonObject).toString() }
        override fun tools(body: JsonObject) =
            body["tools"]!!.jsonArray.map { it.toString() to it.jsonObject["function"]!!.jsonObject.str("name")!! }

        /**
         * \u6807\u8bb0\u65f6\u5b57\u7b26\u4e32\u5185\u5bb9\u6362\u6210\u4e00\u6bb5\u6587\u5b57\u5757,\u4e0d\u518d\u662f\u6700\u540e\u4e00\u6761\u65f6\u53c8\u662f\u5b57\u7b26\u4e32:\u6bd4\u5bf9\u65f6\u5f53\u6210\u540c\u4e00\u6761\u3002\u4f9d\u636e\u662f\u67d0\u670d\u52a1\u5546\u517c\u5bb9\u63a5\u53e3\u7684
         * \u4e0a\u4e0b\u6587\u7f13\u5b58\u6587\u6863(2026-11-01 \u67e5\u7684)\u7684\u4f8b\u5b50:\u7b2c\u4e00\u6b21\u4ee5\u6570\u7ec4\u5e26\u6807\u8bb0\u53d1 system \u6d88\u606f,
         * \u7b2c\u4e8c\u6b21\u540c\u6837\u7684\u5185\u5bb9\u4ee5\u5b57\u7b26\u4e32\u53d1,\u7167\u6837\u547d\u4e2d;\u6587\u6863\u53ea\u4e3e\u4e86 system \u6d88\u606f,\u522b\u7684\u89d2\u8272\u540c\u6837\u5904\u7406\u662f\u63a8\u65ad\u3002
         */
        private fun plain(m: JsonObject): JsonObject {
            val block = (m["content"] as? JsonArray)?.singleOrNull() as? JsonObject ?: return m
            if (block.keys != setOf("type", "text") || block.str("type") != "text") return m
            return JsonObject(m + ("content" to block["text"]!!))
        }
        override fun call(step: Int, name: String, args: JsonObject, promptTokens: Int) = json(
            """{"choices":[{"finish_reason":"tool_calls","message":{"content":null,"tool_calls":[{"id":"call_$step","type":"function",""" +
                """"function":{"name":"$name","arguments":${JsonPrimitive(args.toString())}}}]}}],""" +
                """"usage":{"prompt_tokens":$promptTokens,"completion_tokens":10}}""",
        )
        override fun answer(promptTokens: Int) =
            json("""{"choices":[{"finish_reason":"stop","message":{"content":"\u770b\u5b8c\u4e86"}}],"usage":{"prompt_tokens":$promptTokens,"completion_tokens":10}}""")
    }

    /** \u8dd1\u4e00\u904d [PrefixStabilityTest] \u7684\u5047\u4efb\u52a1,\u8fd4\u56de\u670d\u52a1\u7aef\u6536\u5230\u7684\u8bf7\u6c42\u3002 */
    private fun run(api: Api, vision: Boolean = false, contextTokens: Int = 1_000_000): List<JsonObject> {
        val bodies = CopyOnWriteArrayList<JsonObject>()
        val server = MockWebServer().also { servers += it }.apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val raw = request.body.readUtf8()
                    val body = Json.parseToJsonElement(raw).jsonObject
                    bodies += body
                    val msgs = api.messages(body)
                    val step = STEP.findAll(msgs.last()).last().groupValues[1].toInt()
                    val tokens = TokenEstimate.of(raw)
                    if (step > STEPS) return api.answer(tokens)
                    val (name, args) = when {
                        step % 3 == 1 -> "phone_observe" to buildJsonObject {}
                        step % 3 == 2 -> lastRead(msgs.joinToString("")).let { (ref, snap) ->
                            "phone_tap" to buildJsonObject { put("ref", ref); put("snapshotId", snap) }
                        }
                        else -> "run_command" to buildJsonObject { put("command", "cat part$step.txt") }
                    }
                    return api.call(step, name, args, tokens)
                }
            }
            start()
        }
        val model = api.model(server.url("/").toString().trimEnd('/'), vision, contextTokens)
        val screens = (1..40).map { n -> Screen("com.x", (1..12).map { label("@e$it", "\u7b2c${n}\u5c4f\u7b2c${it}\u9879$pad", 100 + it * 50) }) }
        val scripted = ScriptedScreen(screens)
        val port: ScreenPort = if (!vision) scripted else object : ScreenPort by scripted {
            override suspend fun screenshotPng() = byteArrayOf(1, 2, 3)
        }
        val sb = FakeSandbox().apply { next = { r -> CommandResult(0, false, false, 10, "\u8f93\u51fa${r.argv}" + "\u884c".repeat(6000), 0, false) } }
        runTest {
            AgentLoop(model, toolDispatcher(port, sandbox = sb, workspace = { "w" }, visionEnabled = vision),
                SystemPrompt.identity(), STEPS + 5, clock = { 0L }, zone = ZoneOffset.UTC,
            ).run("\u628a\u6bcf\u4e00\u5c4f\u90fd\u770b\u4e00\u904d").also { assertTrue("$it", it is TaskState.Succeeded) }
        }
        return bodies.toList()
    }

    /** \u6700\u8fd1\u4e00\u6b21\u8bfb\u5c4f\u91cc\u7b2c\u4e00\u4e2a\u5143\u7d20\u7684\u7f16\u53f7\u4e0e\u8bfb\u5c4f\u7f16\u53f7;\u7ed3\u679c\u5728\u5404\u5bb6\u7684\u7ebf\u4e0a\u683c\u5f0f\u91cc\u8f6c\u4e49\u5c42\u6570\u4e0d\u540c,\u6309\u8f6c\u4e49\u4e0d\u9650\u5730\u627e\u3002 */
    private fun lastRead(text: String): Pair<String, String> {
        val at = ELEMENTS.findAll(text).last().range.first
        return REF.find(text, at)!!.groupValues[1] to SNAPSHOT.findAll(text.substring(0, at)).last().groupValues[1]
    }

    private val entries = setOf(
        "phone_launch_app", "phone_list_apps", "phone_set_alarm", "phone_set_timer", "phone_add_calendar_event", "phone_calendar_bulk_insert", "web_navigate", "web_read_page", "run_command",
    )
    private val markers = listOf(
        HistoryPruner.OMITTED, HistoryPruner.OMITTED_READ, HistoryPruner.olderImage(0).substringBefore(";"), HistoryPruner.OMITTED_IMAGE, ContextCompressor.HEADER,
    )

    /**
     * \u4e24\u6761\u6d88\u606f\u91cc\u7b2c\u4e00\u5904\u4e0d\u540c:\u5185\u5bb9\u662f\u5757(\u6216 part)\u7684\u5217\u8868\u65f6\u7ec6\u5230\u5757\u3002\u540c\u4e00\u89d2\u8272\u7684\u8fde\u7eed\u6d88\u606f\u5e76\u6210\u4e00\u6761\u7684\u63a5\u53e3(Anthropic\u3001Gemini)
     * \u628a\u6458\u8981\u5e76\u8fdb\u5f00\u5934\u90a3\u6761\u7528\u6237\u6d88\u606f,\u90a3\u6761\u4e5f\u88c5\u7740\u5f00\u5c40\u4e0a\u4e0b\u6587;\u7ec6\u5230\u5757\u624d\u5206\u5f97\u6e05\u6539\u7684\u662f\u6458\u8981\u8fd8\u662f\u5f00\u5c40\u4e0a\u4e0b\u6587\u3002
     */
    private fun firstDiff(old: String, new: String): Pair<String, String> {
        val (a, b) = Json.parseToJsonElement(old).jsonObject to Json.parseToJsonElement(new).jsonObject
        val key = listOf("content", "parts").firstOrNull { a[it] is JsonArray && b[it] is JsonArray } ?: return old to new
        val (x, y) = a[key]!!.jsonArray to b[key]!!.jsonArray
        val same = x.zip(y).takeWhile { (p, q) -> p == q }.size
        return x.getOrNull(same).toString() to y.getOrNull(same).toString()
    }

    private class Result(val changed: List<Int>, val share: Double, val opened: List<Int>)

    /** \u540c [PrefixStabilityTest] \u7684\u51e0\u6761;[appendOnly]:\u6ca1\u8d8a\u8fc7\u89e6\u53d1\u70b9,\u4e00\u6b21\u4e5f\u4e0d\u8be5\u6539\u5199\u3002 */
    private fun check(api: Api, bodies: List<JsonObject>, label: String, appendOnly: Boolean = true): Result {
        val zone0 = bodies.map(api::zone0)
        val msgs = bodies.map(api::messages)
        val opened = (1 until bodies.size).filter { zone0[it] != zone0[it - 1] }
        assertTrue("$label:\u533a 0 \u53d8\u4e86 $opened \u6b21", opened.size <= 2)
        for (i in opened) {
            val (a, b) = api.tools(bodies[i - 1]) to api.tools(bodies[i])
            val same = a.zip(b).takeWhile { (x, y) -> x.first == y.first }.size
            assertTrue("$label \u7b2c ${i + 1} \u6b21\u8bf7\u6c42:\u5c55\u5f00\u65f6\u6539\u4e86\u4e00\u7ec4\u524d\u9762\u7684\u5de5\u5177 ${a.getOrNull(same)?.second}", same == a.size || a[same].second in entries)
            assertTrue("$label \u7b2c ${i + 1} \u6b21\u8bf7\u6c42:\u5c55\u5f00\u53ea\u52a0\u4e0d\u51cf", b.size > a.size)
        }
        val changed = mutableListOf<Int>()
        for (i in 1 until bodies.size) {
            val (a, b) = msgs[i - 1] to msgs[i]
            val same = a.zip(b).takeWhile { (x, y) -> x == y }.size
            if (same == a.size) continue
            changed += i
            // \u7b2c\u4e00\u5904\u6539\u5199\u7684\u5c31\u662f\u88ab\u88c1\u6389\u7684\u90a3\u6761,\u6216\u8005\u6458\u8981\u672c\u8eab(\u518d\u538b\u4e00\u6b21\u65f6\u6458\u8981\u6362\u6210\u65b0\u7684)
            val (old, new) = firstDiff(a[same], b[same])
            assertTrue("$label \u7b2c ${i + 1} \u6b21\u8bf7\u6c42\u7b2c $same \u6761\u6539\u5199\u4e0d\u662f\u538b\u7f29:${new.take(300)}",
                markers.any { it in new && it !in old } || ContextCompressor.HEADER in new)
        }
        if (appendOnly) assertEquals("$label:\u6ca1\u8d8a\u8fc7\u89e6\u53d1\u70b9\u5374\u6539\u5199\u4e86\u524d\u7f00", emptyList<Int>(), changed)
        val rest = bodies.map { b -> JsonObject(b.filterKeys { it !in api.keys }) }.distinct()
        assertEquals("$label:\u533a 0 \u548c\u6d88\u606f\u4ee5\u5916\u7684\u5b57\u6bb5\u53d8\u4e86", 1, rest.size)
        val full = bodies.indices.map { zone0[it] + msgs[it].joinToString("") }
        val pairs = full.zipWithNext().withIndex().filter { (i, _) -> i + 1 !in opened }.map { it.value }
        val share = pairs.sumOf { (a, b) -> a.commonPrefixWith(b).length.toLong() }.toDouble() / pairs.sumOf { (_, b) -> b.length.toLong() }
        return Result(changed, share, opened)
    }

    /** \u6700\u540e\u4e00\u6b21\u8bf7\u6c42\u5e26\u9f50\u4e86 30 \u6b65\u7684\u56de\u653e:\u524d\u540e\u4e24\u6b21\u4e00\u81f4\u5730\u90fd\u4e0d\u5e26,\u4e0a\u9762\u51e0\u6761\u67e5\u4e0d\u51fa\u6765\u3002 */
    private fun replaysAll(api: Api, bodies: List<JsonObject>, label: String) {
        val prefix = api.replay ?: return
        val last = bodies.last().toString()
        val missing = (1..STEPS).filter { "\"$prefix$it\"" !in last }
        assertEquals("$label:\u6700\u540e\u4e00\u6b21\u8bf7\u6c42\u7f3a\u4e86\u8fd9\u51e0\u6b65\u7684\u56de\u653e", emptyList<Int>(), missing)
    }

    // \u8bfb\u5c4f\u3001\u5927\u7ed3\u679c(\u548c\u753b\u9762):30 \u6b65\u91cc\u4e00\u6b21\u4e5f\u4e0d\u6539\u5199,\u533a 0 \u53ea\u5728\u7b2c\u4e00\u6b21\u7528\u624b\u673a\u3001\u7b2c\u4e00\u6b21\u7528\u6c99\u7bb1\u65f6\u5c55\u5f00
    private fun appendOnly(api: Api, label: String) {
        for (vision in listOf(false, true)) {
            val l = if (vision) "$label vision" else label
            val bodies = run(api, vision = vision)
            val r = check(api, bodies, l)
            assertEquals(l, listOf(1, 3), r.opened)
            assertTrue("$l ${r.share}", r.share > 0.95)
            replaysAll(api, bodies, l)
        }
    }

    // 80K \u7a97\u53e3:\u53ea\u5728\u538b\u7f29\u7684\u90a3\u51e0\u6b21\u6539\u5199,\u5e8f\u53f7\u548c [PrefixStabilityTest.compaction] \u7684\u7b97\u6cd5\u4e00\u6837(Gemini \u89c1\u5b83\u7684 compactions)
    private fun compaction(api: Api, label: String) {
        val bodies = run(api, contextTokens = 80_000)
        val r = check(api, bodies, "$label compaction", appendOnly = false)
        assertTrue(bodies.any { ContextCompressor.HEADER in it.toString() })
        assertEquals(api.compactions, r.changed)
        assertTrue("${r.share}", r.share > 0.85)
    }

    @Test fun responsesAppendOnly() = appendOnly(responses, "responses")
    @Test fun responsesCompaction() = compaction(responses, "responses")
    @Test fun anthropicAppendOnly() = appendOnly(anthropic, "anthropic")
    @Test fun anthropicCompaction() = compaction(anthropic, "anthropic")
    @Test fun geminiAppendOnly() = appendOnly(gemini, "gemini")
    @Test fun geminiCompaction() = compaction(gemini, "gemini")
    @Test fun explicitCompatAppendOnly() = appendOnly(explicitCompat, "compat explicit")
    @Test fun explicitCompatCompaction() = compaction(explicitCompat, "compat explicit")

    // \u7cfb\u7edf\u63d0\u793a\u8bcd\u3001\u6700\u540e\u4e00\u4e2a\u5de5\u5177\u3001\u6700\u540e\u4e00\u6761\u7528\u6237\u6d88\u606f\u5404\u4e00\u4e2a;Anthropic \u4e00\u6b21\u8bf7\u6c42\u6700\u591a 4 \u4e2a,\u591a\u4e86\u6574\u6b21\u8bf7\u6c42\u88ab\u62d2(400)
    @Test fun anthropicCacheMarksStayWithinLimit() {
        for (body in run(anthropic, contextTokens = 80_000)) {
            assertEquals("\u7f13\u5b58\u6807\u8bb0\u4e2a\u6570", 3, CACHE_MARK.findAll(body.toString()).count())
        }
    }

    private companion object {
        const val STEPS = 30
        val STEP = Regex("Step: (\\d+) of at most")
        val ELEMENTS = Regex("""elements\\*":\[\{""")
        val REF = Regex("""ref\\*":\\*"([^"\\]+)""")
        val SNAPSHOT = Regex("""snapshotId\\*":\\*"([^"\\]+)""")
        val CACHE_MARK = Regex("\"cache_control\"")
    }
}
