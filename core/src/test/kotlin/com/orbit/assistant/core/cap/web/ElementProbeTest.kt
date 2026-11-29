package com.orbit.assistant.core.cap.web

import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.FakeDevTools
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import com.orbit.assistant.core.screen.uistate.WebInfo

class ElementProbeTest {
    private val info = WebInfo("https://a.test/", "t", "t1", null)

    // \u4e3b\u6587\u6863:\u6309\u94ae(29)\u3001\u8de8\u6e90\u6846\u67b6\u5360\u4f4d(8,\u91cc\u9762\u662f\u5e27 X);\u8de8\u6e90\u6846\u67b6\u91cc\u6709\u4e00\u4e2a\u6309\u94ae(79)
    private val page = PageTree.parse(
        """{"els":[{"r":"button","n":"","x":10,"y":10,"w":100,"h":40,"c":1},
            {"r":"text","n":"\u5c55\u5f00","x":10,"y":60,"w":100,"h":20},
            {"r":"frame","n":"\u5185\u5d4c\u9875\u9762:x.test","x":0,"y":100,"w":300,"h":100}],
            "vw":400,"vh":800,"dpr":2,"trunc":false,"mut":0}""",
        800, 1600, "w1-1", info,
    )

    private fun json(s: String): JsonElement = Json.parseToJsonElement(s)

    /** \u4e00\u4e2a\u6309\u65b9\u6cd5\u540d\u56de\u8bdd\u7684\u5047 DevTools;[routes] \u8fd4\u56de null \u8868\u793a\u4e0d\u56de(\u6a21\u62df\u6302\u4f4f)\u3002 */
    private fun server(routes: (String, JsonObject) -> String?): FakeDevTools {
        val s = FakeDevTools()
        s.onMessage = { c, m ->
            val method = m.getValue("method").jsonPrimitive.content
            val params = m["params"]?.jsonObject ?: JsonObject(emptyMap())
            routes(method, params)?.let { c.reply(m, json(it)) }
        }
        return s
    }

    private val axMain = """{"nodes":[
        {"nodeId":"1","ignored":false,"role":{"value":"RootWebArea"},"childIds":["2","3","4"]},
        {"nodeId":"2","ignored":false,"role":{"value":"button"},"name":{"value":"\u5173\u95ed"},"backendDOMNodeId":29,"parentId":"1"},
        {"nodeId":"3","ignored":false,"role":{"value":"generic"},"backendDOMNodeId":31,"parentId":"1"},
        {"nodeId":"4","ignored":false,"role":{"value":"Iframe"},"backendDOMNodeId":8,"parentId":"1"}]}"""
    private val axCross = """{"nodes":[
        {"nodeId":"10","ignored":false,"role":{"value":"RootWebArea"},"childIds":["11"]},
        {"nodeId":"11","ignored":false,"role":{"value":"button"},"name":{"value":"CrossChild"},"backendDOMNodeId":79,"parentId":"10","childIds":["12"],
         "properties":[{"name":"focusable","value":{"type":"booleanOrUndefined","value":true}}]},
        {"nodeId":"12","ignored":false,"role":{"value":"StaticText"},"name":{"value":"CrossChild"},"backendDOMNodeId":80,"parentId":"11"}]}"""

    private fun quad(l: Int, t: Int, r: Int, b: Int) = "[$l,$t,$r,$t,$r,$b,$l,$b]"

    private fun routes(crossBox: String = quad(10, 110, 130, 150), hitAt: (Int, Int) -> Int? = { _, _ -> 80 }, listenerOn: String = "o1"): (String, JsonObject) -> String? = { method, p ->
        when (method) {
            "Runtime.evaluate" -> """{"result":{"type":"object","subtype":"array","objectId":"arr"}}"""
            "Runtime.getProperties" -> """{"result":[
                {"name":"0","value":{"type":"object","subtype":"node","objectId":"o0"}},
                {"name":"1","value":{"type":"object","subtype":"node","objectId":"o1"}},
                {"name":"2","value":{"type":"object","subtype":"node","objectId":"o2"}},
                {"name":"length","value":{"type":"number","value":3}}]}"""
            "DOM.describeNode" -> when (p.getValue("objectId").jsonPrimitive.content) {
                "o0" -> """{"node":{"backendNodeId":29,"nodeName":"BUTTON"}}"""
                "o1" -> """{"node":{"backendNodeId":31,"nodeName":"DIV"}}"""
                else -> """{"node":{"backendNodeId":8,"nodeName":"IFRAME","frameId":"X"}}"""
            }
            "Page.getFrameTree" -> """{"frameTree":{"frame":{"id":"M"},"childFrames":[{"frame":{"id":"X","parentId":"M"}}]}}"""
            "Accessibility.getFullAXTree" -> if (p.getValue("frameId").jsonPrimitive.content == "X") axCross else axMain
            "DOM.getBoxModel" -> when (p.getValue("backendNodeId").jsonPrimitive.int) {
                79 -> """{"model":{"border":$crossBox,"content":$crossBox}}"""
                8 -> """{"model":{"border":${quad(0, 100, 300, 200)},"content":${quad(2, 102, 298, 198)}}}"""
                else -> null
            }
            "DOM.getNodeForLocation" -> hitAt(p.getValue("x").jsonPrimitive.int, p.getValue("y").jsonPrimitive.int)
                ?.let { """{"backendNodeId":$it}""" } ?: """{"backendNodeId":1}"""
            "DOMDebugger.getEventListeners" -> if (p.getValue("objectId").jsonPrimitive.content == listenerOn) {
                """{"listeners":[{"type":"click","useCapture":false}]}"""
            } else """{"listeners":[]}"""
            "DOM.scrollIntoViewIfNeeded", "Runtime.releaseObjectGroup" -> "{}"
            else -> "{}"
        }
    }

    private fun <T> withSession(server: FakeDevTools, block: suspend (CdpSession) -> T): T = runBlocking {
        withTimeout(20_000) {
            val s = CdpSession.connect(server, "x", "/devtools/page/A")
            try { block(s) } finally { s.close() }
        }
    }

    @Test fun fusesCrossOriginFrameAndListeners() {
        val server = server(routes())
        val out = withSession(server) { ElementProbe(it).enrich(page, "refs()", 2.0) }
        assertTrue("$out", out is ElementProbe.Outcome.Fused)
        val f = out as ElementProbe.Outcome.Fused
        val r = f.result
        assertEquals(listOf("\u5173\u95ed", "\u5c55\u5f00", "\u5185\u5d4c\u9875\u9762:x.test", "CrossChild"), r.elements.map { it.name })
        assertEquals(listOf("button", "button", "frame", "button"), r.elements.map { it.role })
        val cross = r.elements[3]
        assertTrue(abs(cross.centerX - 140) <= 2 && abs(cross.centerY - 260) <= 2)
        assertEquals(79, r.backendIds["@e4"])
        assertNull(r.pageRefs["@e4"])
        val anchor = f.anchors.getValue("@e4")
        assertEquals(ElementProbe.Anchor(79, setOf(79, 80), 8), anchor)
        val conn = server.connections.single()
        val methods = conn.received.map { it.getValue("method").jsonPrimitive.content }
        assertTrue("\u4e0d\u53d6\u6574\u68f5 DOM", "DOM.getDocument" !in methods)
        assertTrue("\u91ca\u653e\u5bf9\u8c61\u7ec4", "Runtime.releaseObjectGroup" in methods)
        // \u547d\u4e2d\u68c0\u6d4b\u70b9\u5728\u6846\u4e0e\u5360\u4f4d\u53ef\u89c1\u90e8\u5206\u76f8\u4ea4\u5904\u7684\u4e2d\u5fc3
        val hit = conn.received.first { it.getValue("method").jsonPrimitive.content == "DOM.getNodeForLocation" }.getValue("params").jsonObject
        assertEquals(70, hit.getValue("x").jsonPrimitive.int)
        assertEquals(130, hit.getValue("y").jsonPrimitive.int)
    }

    @Test fun frameLocalBoxesAreShiftedByTheFrameContentOrigin() {
        // \u6846\u6309\u6846\u67b6\u5185\u5750\u6807\u7ed9\u51fa(10,10..130,50):\u9876\u5c42\u5750\u6807\u5904\u547d\u4e2d\u4e0d\u5230,\u52a0\u4e0a\u6846\u67b6\u5185\u5bb9\u533a\u5de6\u4e0a\u89d2(2,102)\u540e\u547d\u4e2d
        val server = server(routes(crossBox = quad(10, 10, 130, 50), hitAt = { x, y -> if (y > 100) 80 else 1 }))
        val out = withSession(server) { ElementProbe(it).enrich(page, "refs()", 2.0) } as ElementProbe.Outcome.Fused
        val cross = out.result.elements.single { it.name == "CrossChild" }
        // CSS (12..132, 112..152) → \u89c6\u56fe\u4e2d\u5fc3 (144, 264)
        assertTrue("${cross.centerX},${cross.centerY}", abs(cross.centerX - 144) <= 2 && abs(cross.centerY - 264) <= 2)
    }

    @Test fun hangingCallGivesUpWithinTheBudget() {
        val base = routes()
        val server = server { m, p -> if (m == "Accessibility.getFullAXTree") null else base(m, p) }
        val t0 = System.nanoTime()
        val out = withSession(server) { ElementProbe(it, timeoutMs = 400).enrich(page, "refs()", 2.0) }
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("$out", out is ElementProbe.Outcome.Skipped)
        assertTrue((out as ElementProbe.Outcome.Skipped).reason.contains("timeout"))
        assertTrue("took ${ms}ms", ms < 3_000)
    }

    @Test fun refTableOfWrongSizeIsSkipped() {
        val base = routes()
        val server = server { m, p ->
            if (m == "Runtime.getProperties") """{"result":[{"name":"0","value":{"type":"object","subtype":"node","objectId":"o0"}}]}""" else base(m, p)
        }
        val out = withSession(server) { ElementProbe(it).enrich(page, "refs()", 2.0) }
        assertTrue(out is ElementProbe.Outcome.Skipped)
    }

    @Test fun missingPageScriptIsSkipped() {
        val base = routes()
        val server = server { m, p -> if (m == "Runtime.evaluate") """{"result":{"type":"object","subtype":"null","value":null}}""" else base(m, p) }
        val out = withSession(server) { ElementProbe(it).enrich(page, "refs()", 2.0) }
        assertTrue(out is ElementProbe.Outcome.Skipped)
    }

    @Test fun axErrorsStillGiveAMatchedList() {
        val server = FakeDevTools()
        val base = routes()
        server.onMessage = { c, m ->
            val method = m.getValue("method").jsonPrimitive.content
            if (method == "Accessibility.getFullAXTree") c.replyError(m, -32000, "Frame with the given id was not found.")
            else base(method, m["params"]?.jsonObject ?: JsonObject(emptyMap()))?.let { c.reply(m, json(it)) }
        }
        val out = withSession(server) { ElementProbe(it).enrich(page, "refs()", 2.0) } as ElementProbe.Outcome.Fused
        assertEquals(3, out.result.elements.size)
        assertEquals(mapOf("@e1" to 29, "@e2" to 31, "@e3" to 8), out.result.backendIds)
    }

    @Test fun locateScrollsThenPlaces() {
        val server = server(routes())
        val p = withSession(server) { ElementProbe(it).locate(ElementProbe.Anchor(79, setOf(79, 80), 8)) }
        assertEquals(ElementFusion.Box(10.0, 110.0, 130.0, 150.0), p!!.box)
        assertEquals(true, p.onTop)
        assertEquals(70.0 to 130.0, p.x to p.y)
        val methods = server.connections.single().received.map { it.getValue("method").jsonPrimitive.content }
        assertEquals("DOM.scrollIntoViewIfNeeded", methods.first())
    }

    @Test fun locateTapsTheVisiblePartInsideTheFrame() {
        // \u6309\u94ae\u4e00\u534a\u4f38\u51fa\u6846\u67b6\u5185\u5bb9\u533a(2..298):\u70b9\u53d6\u9732\u5728\u6846\u67b6\u91cc\u90a3\u90e8\u5206\u7684\u4e2d\u5fc3
        val server = server(routes(crossBox = quad(250, 110, 400, 150)))
        val p = withSession(server) { ElementProbe(it).locate(ElementProbe.Anchor(79, setOf(79, 80), 8)) }!!
        assertEquals(274.0 to 130.0, p.x to p.y)
    }

    @Test fun locateGoneNodeIsNull() {
        val server = FakeDevTools()
        server.onMessage = { c, m -> c.replyError(m, -32000, "No node with given id found") }
        assertNull(withSession(server) { ElementProbe(it).locate(ElementProbe.Anchor(5, setOf(5), null)) })
    }

    @Test fun axTreeOrderFollowsChildIds() {
        val nodes = Json.parseToJsonElement(
            """[{"nodeId":"3","role":{"value":"button"},"parentId":"1","backendDOMNodeId":3},
                {"nodeId":"1","role":{"value":"RootWebArea"},"childIds":["2","3"]},
                {"nodeId":"2","role":{"value":"link"},"name":{"value":"a"},"parentId":"1","childIds":["4"],
                 "properties":[{"name":"disabled","value":{"type":"boolean","value":true}},{"name":"checked","value":{"type":"tristate","value":"false"}},
                               {"name":"editable","value":{"type":"token","value":"plaintext"}}]},
                {"nodeId":"4","role":{"value":"StaticText"},"parentId":"2","ignored":true}]""",
        ).let { (it as kotlinx.serialization.json.JsonArray).map { e -> e.jsonObject } }
        val ax = ElementProbe.parseAxTree(nodes, "F")
        assertEquals(listOf("1", "2", "4", "3"), ax.sortedBy { it.order }.map { it.id })
        val link = ax.single { it.id == "2" }
        assertEquals(setOf("disabled", "editable"), link.states)
        assertEquals("F", link.frameId)
        assertTrue(ax.single { it.id == "4" }.ignored)
        assertEquals("1", ax.single { it.id == "3" }.parent)
    }

    @Test fun frameTreeIsPreorder() {
        val t = Json.parseToJsonElement(
            """{"frame":{"id":"M"},"childFrames":[{"frame":{"id":"A","parentId":"M"},"childFrames":[{"frame":{"id":"A1","parentId":"A"}}]},{"frame":{"id":"B","parentId":"M"}}]}""",
        ).jsonObject
        assertEquals(
            listOf(ElementFusion.Frame("M", null), ElementFusion.Frame("A", "M"), ElementFusion.Frame("A1", "A"), ElementFusion.Frame("B", "M")),
            ElementProbe.parseFrameTree(t),
        )
    }
}
