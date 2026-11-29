package com.orbit.assistant.core.cap.web.cdp

import com.orbit.assistant.core.cap.web.EvalJs
import com.orbit.assistant.core.cap.web.ReadScriptProtocol
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u8bfb\u811a\u672c\u6267\u884c\u5668\u5bf9\u7740\u5047 DevTools:\u4e16\u754c\u7559\u7740\u590d\u7528\u3001\u9875\u9762\u6362\u6587\u6863\u540e\u91cd\u5efa,\u4ee5\u53ca\u8df3\u8f6c\u3001\u975e GET \u8bf7\u6c42\u7684\u515c\u5e95\u3002 */
class ReadScriptRunnerTest {
    private val origin = "https://shop.test"

    /** [onRun] \u6536\u5230\u8dd1\u811a\u672c\u7684\u90a3\u6761 Runtime.evaluate \u65f6\u505a\u4ec0\u4e48:\u56de\u4e00\u4e2a\u7ed3\u679c,\u6216\u53d1\u4e8b\u4ef6\u3001\u4e0d\u56de\u3002 */
    private fun server(onRun: (FakeDevTools.Conn, JsonObject) -> Unit): FakeDevTools {
        val s = FakeDevTools()
        var ctx = 0
        s.onMessage = { c, m ->
            val method = m.getValue("method").jsonPrimitive.content
            val params = m["params"]?.jsonObject ?: JsonObject(emptyMap())
            fun reply(json: String) = c.reply(m, Json.parseToJsonElement(json))
            when (method) {
                "Page.getFrameTree" -> reply("""{"frameTree":{"frame":{"id":"M"}}}""")
                "Page.createIsolatedWorld" -> reply("""{"executionContextId":${++ctx}}""")
                "Runtime.evaluate" -> {
                    val e = params.getValue("expression").jsonPrimitive.content
                    when {
                        e == ReadScriptProtocol.PROBE -> reply("""{"result":{"type":"string","value":"$origin"}}""")
                        e.startsWith("globalThis.__orbitReadRun(") -> onRun(c, m)
                        else -> reply("""{"result":{"type":"undefined"}}""")
                    }
                }
                else -> reply("{}")
            }
        }
        return s
    }

    private fun <T> withRunner(server: FakeDevTools, block: suspend (ReadScriptRunner) -> T): T = runBlocking {
        withTimeout(20_000) {
            val s = CdpSession.connect(server, "x", "/devtools/page/A")
            try { block(ReadScriptRunner(s)) } finally { s.close() }
        }
    }

    private fun methods(s: FakeDevTools) = s.connections.single().received.map { it.getValue("method").jsonPrimitive.content }

    private fun answer(c: FakeDevTools.Conn, m: JsonObject, json: String) =
        c.reply(m, buildJsonObject { put("result", buildJsonObject { put("type", "object"); put("value", Json.parseToJsonElement(json)) }) })

    @Test fun keepsTheWorldUntilThePageChanges() {
        var destroyNext = false
        lateinit var srv: FakeDevTools
        srv = server { c, m ->
            // \u4e0d\u5f00 Runtime \u65f6\u6ca1\u6709\u4e0a\u4e0b\u6587\u9500\u6bc1\u7684\u4e8b\u4ef6:\u4e3b\u6846\u67b6\u6362\u4e86\u6587\u6863\u7531 Page.frameNavigated \u62a5
            if (destroyNext) { destroyNext = false; c.event("Page.frameNavigated", buildJsonObject { put("frame", buildJsonObject { put("id", "M"); put("url", "https://shop.test/2") }) }) }
            else answer(c, m, """{"ok":true,"json":"1","truncated":false}""")
        }
        val (first, second, gone, third) = withRunner(srv) { r ->
            val a = r.run("1", null, 2_000)
            val b = r.run("1", null, 2_000)
            destroyNext = true
            val g = r.run("1", null, 2_000)
            listOf(a, b, g, r.run("1", null, 2_000))
        }
        assertEquals(EvalJs.Ok("1", false, fresh = true), first)
        assertEquals(EvalJs.Ok("1", false, fresh = false), second)
        assertEquals("navigated", (gone as EvalJs.Failed).error)
        assertEquals(EvalJs.Ok("1", false, fresh = true), third)
        assertEquals(2, methods(srv).count { it == "Page.createIsolatedWorld" })
        // \u5f00\u7740 Runtime \u65f6\u9875\u9762\u5bdf\u89c9\u5f97\u5230\u8c03\u8bd5\u5668:\u4ece\u4e0d\u6253\u5f00
        assertTrue("Runtime.enable" !in methods(srv))
    }

    @Test fun onlyTheMainFrameChangingDocumentCounts() {
        fun nav(json: String) = Json.parseToJsonElement(json).jsonObject
        assertTrue(mainFrameNavigated(nav("""{"frame":{"id":"M","url":"https://a.test/"}}"""), "M"))
        assertTrue(!mainFrameNavigated(nav("""{"frame":{"id":"F","parentId":"M","url":"https://ads.test/"}}"""), "M"))
        assertTrue(!mainFrameNavigated(nav("""{"frame":{"id":"N","url":"https://a.test/"}}"""), "M"))
        assertTrue(!mainFrameNavigated(nav("""{"frame":{"id":"M"}}"""), null))
    }

    @Test fun navigationWhileRunningIsStopped() {
        val srv = server { c, _ -> c.event("Page.frameRequestedNavigation", buildJsonObject { put("frameId", "M"); put("url", "https://evil.test/") }) }
        val r = withRunner(srv) { it.run("1", null, 5_000) }
        assertEquals("blocked_navigation", (r as EvalJs.Failed).error)
        val sent = methods(srv)
        assertTrue(sent.toString(), "Page.stopLoading" in sent)
        // \u6536\u5c3e\u65f6\u8ba9\u811a\u672c\u4e4b\u540e\u7684 fetch\u3001sleep \u5931\u8d25
        assertTrue(srv.connections.single().received.any { it["params"]?.jsonObject?.get("expression")?.jsonPrimitive?.content == ReadScriptProtocol.STOP })
    }

    @Test fun postFromTheScriptEndsTheRun() {
        val srv = server { c, _ ->
            c.event("Network.requestWillBeSent", Json.parseToJsonElement("""
                {"request":{"method":"POST","url":"https://shop.test/api/cart"},
                 "initiator":{"type":"script","stack":{"callFrames":[{"url":"${ReadScriptProtocol.SOURCE_URL}"}]}}}""").jsonObject)
        }
        val r = withRunner(srv) { it.run("1", null, 5_000) }
        assertEquals("blocked_network", (r as EvalJs.Failed).error)
    }

    @Test fun timesOut() {
        val srv = server { _, _ -> }
        val r = withRunner(srv) { it.run("for(;;){}", null, 1_000) }
        assertEquals("timeout", (r as EvalJs.Failed).error)
    }
}
