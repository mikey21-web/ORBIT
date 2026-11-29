package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.OpenAiCompatModel
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.FakeSandbox
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.testing.Screen
import com.orbit.assistant.core.testing.ScriptedScreen
import com.orbit.assistant.core.testing.label
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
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
import com.orbit.assistant.core.assembly.toolDispatcher

/**
 * 30 \u6b65\u7684\u5047\u4efb\u52a1(\u8bfb\u5c4f\u3001\u70b9\u3001\u8dd1\u547d\u4ee4\u8f6e\u6d41),\u7ecf\u771f\u7684 OpenAI \u517c\u5bb9\u9002\u914d\u5668\u53d1\u5230\u5047\u670d\u52a1\u7aef,\u6309\u7ebf\u4e0a\u5b57\u8282\u6bd4\u5bf9\u76f8\u90bb\u4e24\u6b21\u8bf7\u6c42:
 * \u7cfb\u7edf\u63d0\u793a\u8bcd\u4e0e\u5de5\u5177\u53ea\u5728\u5c55\u5f00\u4e00\u7ec4\u4e4b\u540e\u7684\u90a3\u6b21\u8bf7\u6c42\u53d8(\u7b2c 1 \u6b65\u8bfb\u5c4f\u5c55\u5f00\u624b\u673a\u3001\u7b2c 3 \u6b65\u8dd1\u547d\u4ee4\u5c55\u5f00\u6c99\u7bb1,\u6bcf\u7ec4\u4e00\u6b21),
 * \u53d8\u7684\u65f6\u5019\u5de5\u5177\u5217\u8868\u91cc\u6392\u5728\u90a3\u4e00\u7ec4\u524d\u9762\u7684\u90e8\u5206\u9010\u5b57\u4e0d\u53d8,\u5176\u4f59\u8bf7\u6c42\u9010\u5b57\u76f8\u540c;
 * \u5386\u53f2\u53ea\u8ffd\u52a0:\u4f30\u7b97\u6ca1\u8d8a\u8fc7\u538b\u7f29\u89e6\u53d1\u70b9\u65f6\u4e00\u6b21\u4e5f\u4e0d\u6539\u5199,\u53ea\u6709\u538b\u7f29\u7684\u90a3\u4e00\u6b21\u8bf7\u6c42\u6539\u5199,
 * \u4e14\u7b2c\u4e00\u6761\u6539\u5199\u7684\u6d88\u606f\u5c31\u662f\u88ab\u7f29\u77ed(\u6216\u6298\u8fdb\u6458\u8981)\u7684\u90a3\u6761\u3002
 */
class PrefixStabilityTest {
    private val servers = mutableListOf<MockWebServer>()
    private val pad = "\u7b2c\u51e0\u9879\u5185\u5bb9".repeat(30)

    @After fun tearDown() = servers.forEach { it.shutdown() }

    /** \u5047\u670d\u52a1\u7aef:\u6309\u8bf7\u6c42\u672b\u5c3e\u8fd0\u884c\u65f6\u72b6\u6001\u91cc\u7684\u6b65\u6570\u51b3\u5b9a\u8fd9\u662f\u7b2c\u51e0\u6b65(\u6298\u53e0\u540e\u52a9\u624b\u6d88\u606f\u4f1a\u53d8\u5c11),\u7167\u5267\u672c\u56de;[fail] \u91cc\u7684\u6b65\u7b2c\u4e00\u6b21\u56de 429\u3002 */
    private inner class Wire(val fail: Set<Int> = emptySet()) {
        val bodies = CopyOnWriteArrayList<JsonObject>()
        private val tried = mutableSetOf<Int>()
        val server = MockWebServer().also { servers += it }.apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                    bodies += body
                    val msgs = body["messages"]!!.jsonArray.map { it.jsonObject }
                    val step = STEP.findAll(msgs.last().toString()).last().groupValues[1].toInt()
                    if (step in fail && tried.add(step)) return MockResponse().setResponseCode(429).setHeader("retry-after", "0")
                    return MockResponse().setBody(reply(step, msgs, TokenEstimate.of(body.toString())).toString())
                }
            }
            start()
        }

        fun model(vision: Boolean, contextTokens: Int) =
            OpenAiCompatModel(server.url("/v1").toString().trimEnd('/'), "k", "m", Capabilities(true, vision, contextTokens, false), OkHttpClient())
    }

    /** [promptTokens]:\u50cf\u771f\u670d\u52a1\u5546\u4e00\u6837\u6309\u8fd9\u6b21\u8bf7\u6c42\u7684\u5927\u5c0f\u62a5\u8f93\u5165\u7528\u91cf(\u538b\u7f29\u65f6\u673a\u6309\u771f\u5b9e\u7528\u91cf\u7b97,\u89c1 [UsageMeter])\u3002 */
    private fun reply(step: Int, msgs: List<JsonObject>, promptTokens: Int): JsonObject {
        // \u6700\u540e\u4e00\u6b65\u4e0d\u5e26\u8c03\u7528,\u53ea\u56de\u6587\u5b57:\u5c31\u662f\u6700\u7ec8\u56de\u7b54
        if (step > STEPS) return buildJsonObject {
            putJsonArray("choices") {
                add(buildJsonObject {
                    put("finish_reason", "stop")
                    putJsonObject("message") { put("content", "\u770b\u5b8c\u4e86") }
                })
            }
            putJsonObject("usage") { put("prompt_tokens", promptTokens); put("completion_tokens", 10) }
        }
        val (name, args) = when {
            step % 3 == 1 -> "phone_observe" to buildJsonObject {}
            step % 3 == 2 -> lastRead(msgs).let { (ref, snap) -> "phone_tap" to buildJsonObject { put("ref", ref); put("snapshotId", snap) } }
            else -> "run_command" to buildJsonObject { put("command", "cat part$step.txt") }
        }
        return buildJsonObject {
            putJsonArray("choices") {
                add(buildJsonObject {
                    put("finish_reason", "tool_calls")
                    putJsonObject("message") {
                        put("content", JsonPrimitive(null as String?))
                        putJsonArray("tool_calls") {
                            add(buildJsonObject {
                                put("id", "call_$step"); put("type", "function")
                                putJsonObject("function") { put("name", name); put("arguments", args.toString()) }
                            })
                        }
                    }
                })
            }
            putJsonObject("usage") { put("prompt_tokens", promptTokens); put("completion_tokens", 10) }
        }
    }

    /** \u6700\u8fd1\u4e00\u6b21\u8bfb\u5c4f\u91cc\u7b2c\u4e00\u4e2a\u5143\u7d20\u7684\u7f16\u53f7\u4e0e\u8bfb\u5c4f\u7f16\u53f7(\u5e26\u5dee\u5f02\u5c4f\u5e55\u65f6\u7f16\u53f7\u4f1a\u91cd\u6392,\u4e0d\u80fd\u5199\u6b7b)\u3002 */
    private fun lastRead(msgs: List<JsonObject>): Pair<String, String> {
        val c = msgs.filter { it.str("role") == "tool" }.map { it.str("content").orEmpty() }.last { "\"elements\":[{" in it }
        return c.substringAfter("\"ref\":\"").substringBefore('"') to c.substringAfter("\"snapshotId\":\"").substringBefore('"')
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    private class Setup(val vision: Boolean = false, val inline: Boolean = false, val fail: Set<Int> = emptySet(),
                        val light: Boolean = false, val contextTokens: Int = 1_000_000,
                        /** \u4e0a\u4e00\u8f6e\u7528\u8fc7\u7684\u7ec4:\u5f00\u5c40\u5c31\u5c55\u5f00\u3002 */
                        val prior: List<String> = emptyList())

    /** \u8dd1\u4e00\u904d,\u8fd4\u56de\u5404\u4e2a\u670d\u52a1\u7aef\u6536\u5230\u7684\u8bf7\u6c42(\u4e3b\u6a21\u578b\u5728\u524d)\u3002 */
    private fun run(s: Setup): List<List<JsonObject>> {
        val screens = (1..40).map { n -> Screen("com.x", (1..12).map { label("@e$it", "\u7b2c${n}\u5c4f\u7b2c${it}\u9879$pad", 100 + it * 50) }) }
        val scripted = ScriptedScreen(screens)
        val port: ScreenPort = if (!s.vision) scripted else object : ScreenPort by scripted { override suspend fun screenshotPng() = byteArrayOf(1, 2, 3) }
        val sb = FakeSandbox().apply { next = { r -> CommandResult(0, false, false, 10, "\u8f93\u51fa${r.argv}" + "\u884c".repeat(6000), 0, false) } }
        val main = Wire(s.fail)
        val light = if (s.light) Wire() else null
        val mainModel = main.model(s.vision, s.contextTokens)
        val lightModel = light?.model(false, s.contextTokens)
        runTest {
            AgentLoop(mainModel, toolDispatcher(port, sandbox = sb, workspace = { "w" }, inlineScreen = s.inline, visionEnabled = s.vision),
                SystemPrompt.identity(), STEPS + 5, clock = { 0L }, zone = ZoneOffset.UTC,
                flags = SpeedFlags(inlineScreen = s.inline, lightSteps = s.light), router = lightModel?.let { ModelRouter(mainModel, it) },
            ).run("\u628a\u6bcf\u4e00\u5c4f\u90fd\u770b\u4e00\u904d", if (s.prior.isEmpty()) emptyList() else listOf(Turn("\u4e0a\u4e00\u8f6e", "\u597d", "succeeded", groups = s.prior))).also { assertTrue("$it", it is TaskState.Succeeded) }
        }
        return listOfNotNull(main, light).map { it.bodies.toList() }
    }

    /** \u7ebf\u4e0a\u4e00\u6b21\u8bf7\u6c42:\u533a 0(\u7cfb\u7edf\u63d0\u793a\u8bcd\u3001\u5de5\u5177)\u4e0e\u9010\u6761\u6d88\u606f,\u5404\u81ea\u662f\u53d1\u51fa\u7684\u539f\u6837\u5b57\u8282;[tools] \u662f\u9010\u4e2a\u5de5\u5177\u7684\u539f\u6837\u5b57\u8282\u3002 */
    private class Req(val zone0: String, val msgs: List<String>, val raw: List<JsonObject>, val tools: List<String>)

    private fun wire(body: JsonObject): Req {
        val msgs = body["messages"]!!.jsonArray.map { it.jsonObject }
        return Req(msgs.first().toString() + body["tools"].toString(), msgs.drop(1).map { it.toString() }, msgs.drop(1),
            body["tools"]!!.jsonArray.map { it.toString() })
    }

    /** \u7ebf\u4e0a\u4e00\u4e2a\u5de5\u5177\u5b9a\u4e49\u7684\u540d\u5b57\u3002 */
    private fun nameOf(tool: String) = Json.parseToJsonElement(tool).jsonObject["function"]!!.jsonObject.str("name")

    /** \u6536\u7740\u65f6\u4e5f\u7ed9\u7684\u5165\u53e3\u5de5\u5177:\u5c55\u5f00\u65f6\u7b2c\u4e00\u4e2a\u53d8\u7684\u5de5\u5177\u53ea\u80fd\u662f\u5b83\u4eec\u4e4b\u4e00(\u6216\u6392\u5728\u6700\u540e\u7684\u65b0\u5de5\u5177)\u3002 */
    private val entries = setOf("phone_launch_app", "phone_list_apps", "phone_set_alarm", "phone_set_timer", "phone_add_calendar_event", "phone_calendar_bulk_insert", "web_navigate", "web_read_page", "run_command")

    private val markers = listOf(HistoryPruner.OMITTED, HistoryPruner.OMITTED_READ, HistoryPruner.olderImage(0).substringBefore(";"), HistoryPruner.OMITTED_IMAGE, ContextCompressor.HEADER)

    /**
     * \u7ebf\u4e0a\u5b57\u8282\u91cc\u76f8\u90bb\u4e24\u6b21\u8bf7\u6c42\u7684\u516c\u5171\u524d\u7f00:Σ \u516c\u5171\u524d\u7f00\u957f ÷ Σ \u8bf7\u6c42\u957f(\u6309\u5b57\u7b26)\u3002\u5c55\u5f00\u4e00\u7ec4\u7684\u90a3\u51e0\u6b21([skip],\u524d\u7f00\u6309\u8bbe\u8ba1\u5931\u6548\u4e00\u6b21)\u4e0d\u8ba1,
     * \u53e6\u7531 [check] \u67e5\u5b83\u4eec\u53ea\u6539\u4e86\u90a3\u4e00\u7ec4\u8d77\u7684\u90e8\u5206\u3002
     */
    private fun prefixShare(reqs: List<Req>, skip: List<Int> = emptyList()): Double {
        val full = reqs.map { it.zone0 + it.msgs.joinToString("") }
        val pairs = full.zipWithNext().withIndex().filter { (i, _) -> i + 1 !in skip }.map { it.value }
        val common = pairs.sumOf { (a, b) -> a.commonPrefixWith(b).length.toLong() }
        return common.toDouble() / pairs.sumOf { (_, b) -> b.length.toLong() }
    }

    private class Result(val pairs: Int, val changed: List<Int>, val share: Double, val opened: List<Int>)

    /** [appendOnly]:\u6ca1\u8d8a\u8fc7\u89e6\u53d1\u70b9,\u4e00\u6b21\u4e5f\u4e0d\u8be5\u6539\u5199;\u538b\u7f29\u65f6\u7531\u8c03\u7528\u65b9\u7ed9\u51fa\u786e\u5207\u7684\u671f\u671b\u3002 */
    private fun check(bodies: List<JsonObject>, label: String, appendOnly: Boolean = true): Result {
        val reqs = bodies.map(::wire)
        // \u533a 0 \u53ea\u5728\u5c55\u5f00\u4e00\u7ec4\u65f6\u53d8,\u81f3\u591a\u4e24\u6b21(\u624b\u673a\u3001\u6c99\u7bb1);\u53d8\u7684\u65f6\u5019\u524d\u9762\u7684\u5de5\u5177\u9010\u5b57\u4e0d\u53d8,\u7b2c\u4e00\u4e2a\u53d8\u7684\u662f\u90a3\u4e00\u7ec4\u7684\u5165\u53e3
        val opened = (1 until reqs.size).filter { reqs[it].zone0 != reqs[it - 1].zone0 }
        assertTrue("$label:\u533a 0 \u53d8\u4e86 $opened \u6b21", opened.size <= 2)
        for (i in opened) {
            val (a, b) = reqs[i - 1].tools to reqs[i].tools
            val same = a.zip(b).takeWhile { (x, y) -> x == y }.size
            assertTrue("$label \u7b2c ${i + 1} \u6b21\u8bf7\u6c42:\u5c55\u5f00\u65f6\u6539\u4e86\u4e00\u7ec4\u524d\u9762\u7684\u5de5\u5177 ${a.getOrNull(same)?.let(::nameOf)}", same == a.size || nameOf(a[same]) in entries)
            assertTrue("$label \u7b2c ${i + 1} \u6b21\u8bf7\u6c42:\u5c55\u5f00\u53ea\u52a0\u4e0d\u51cf", b.size > a.size)
        }
        val changed = mutableListOf<Int>()
        for (i in 1 until reqs.size) {
            val (a, b) = reqs[i - 1] to reqs[i]
            val same = a.msgs.zip(b.msgs).takeWhile { (x, y) -> x == y }.size
            if (same == a.msgs.size) continue
            changed += i
            // \u7b2c\u4e00\u6761\u6539\u5199\u7684\u5c31\u662f\u88ab\u88c1\u526a\u7ebf\u88c1\u6389(\u6216\u6298\u8fdb\u6458\u8981)\u7684\u90a3\u6761
            val first = b.msgs[same]
            assertTrue("$label \u7b2c ${i + 1} \u6b21\u8bf7\u6c42\u7b2c $same \u6761\u6539\u5199\u4e0d\u662f\u538b\u7f29:$first", markers.any { it in first && it !in a.msgs[same] } || ContextCompressor.HEADER in first)
        }
        if (appendOnly) assertEquals("$label:\u6ca1\u8d8a\u8fc7\u89e6\u53d1\u70b9\u5374\u6539\u5199\u4e86\u524d\u7f00", emptyList<Int>(), changed)
        return Result(reqs.size - 1, changed, prefixShare(reqs, opened), opened)
    }

    // \u8bfb\u5c4f\u3001\u5927\u7ed3\u679c\u3001\u753b\u9762\u90fd\u53ea\u8ffd\u52a0:30 \u6b65\u91cc\u4e00\u6b21\u4e5f\u4e0d\u6539\u5199
    @Test fun textOnly() {
        val r = check(run(Setup()).single(), "text")
        // \u7b2c 1 \u6b65\u8bfb\u5c4f\u4e4b\u540e\u7684\u90a3\u6b21\u8bf7\u6c42\u5c55\u5f00\u624b\u673a,\u7b2c 3 \u6b65\u8dd1\u547d\u4ee4\u4e4b\u540e\u7684\u5c55\u5f00\u6c99\u7bb1
        assertEquals(listOf(1, 3), r.opened)
        assertTrue("${r.share}", r.share > 0.95)
    }

    // \u4e0a\u4e00\u8f6e\u7528\u8fc7\u624b\u673a\u548c\u6c99\u7bb1:\u5f00\u5c40\u5c31\u5c55\u5f00,30 \u6b65\u91cc\u533a 0 \u4e00\u6b21\u4e5f\u4e0d\u53d8
    @Test fun preloadedGroupsNeverChangeZoneZero() {
        val r = check(run(Setup(prior = listOf("phone", "sandbox"))).single(), "preloaded")
        assertEquals(emptyList<Int>(), r.opened)
        assertTrue("${r.share}", r.share > 0.95)
    }

    @Test fun withVisionImages() {
        val r = check(run(Setup(vision = true)).single(), "vision")
        assertTrue("${r.share}", r.share > 0.95)
    }

    @Test fun withInlineScreens() {
        val r = check(run(Setup(inline = true)).single(), "inline")
        assertTrue("${r.share}", r.share > 0.95)
    }

    @Test fun retriedRequestsAreIdentical() {
        val bodies = run(Setup(fail = setOf(5, 14))).single()
        // \u91cd\u8bd5\u7684\u90a3\u6b21\u548c\u88ab\u62d2\u7684\u90a3\u6b21\u9010\u5b57\u76f8\u540c
        assertEquals(33, bodies.size)
        check(bodies, "retry")
    }

    @Test fun lightModelRouting() {
        val (main, light) = run(Setup(light = true))
        assertTrue("\u8f7b\u91cf\u6a21\u578b\u5e94\u5f53\u63a5\u8fc7\u51e0\u6b65", light.isNotEmpty())
        check(main, "main")
        check(light, "light")
    }

    @Test fun compaction() {
        val bodies = run(Setup(contextTokens = 80_000)).single()
        val r = check(bodies, "compaction", appendOnly = false)
        assertTrue(bodies.any { ContextCompressor.HEADER in it.toString() })
        // \u8d8a\u8fc7\u89e6\u53d1\u70b9\u7684\u90a3\u4e00\u6b21\u538b\u7f29\u4e00\u6b21(\u6539\u5199\u4e00\u6b21),\u4e4b\u540e\u53ea\u8ffd\u52a0,\u518d\u957f\u4e00\u4e2a\u4f59\u91cf\u8d8a\u8fc7\u65f6\u624d\u518d\u538b:30 \u6b65\u91cc\u6539\u5199\u4e24\u6b21
        // (80K \u7a97\u53e3:\u63d0\u793a\u8bcd\u548c\u5c55\u5f00\u7684\u5de5\u5177\u7ea6 20K,\u89e6\u53d1\u70b9 47K,\u538b\u5230 30K \u4ee5\u4e0b;\u65b0\u589e\u5de5\u5177\u8bf4\u660e\u4f1a\u8ba9\u540e\u7eed\u8d8a\u8fc7\u89e6\u53d1\u70b9\u63d0\u524d)
        assertEquals(listOf(12, 21, 30), r.changed)
        assertTrue("${r.share}", r.share > 0.85)
    }

    private companion object {
        const val STEPS = 30
        val STEP = Regex("Step: (\\d+) of at most")
    }
}
