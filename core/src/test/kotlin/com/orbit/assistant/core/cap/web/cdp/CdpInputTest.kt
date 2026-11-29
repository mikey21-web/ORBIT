package com.orbit.assistant.core.cap.web.cdp

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.screen.uistate.CdpKey
import com.orbit.assistant.core.screen.uistate.CdpKeys
import com.orbit.assistant.core.screen.uistate.KeyCombo
import com.orbit.assistant.core.screen.uistate.KeyModifier

class CdpInputTest {
    private fun test(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = runBlocking { withTimeout(30_000) { block() } }

    /** \u6309\u65b9\u6cd5\u540d\u56de\u7ed3\u679c;\u6ca1\u5199\u7684\u56de\u7a7a\u5bf9\u8c61\u3002 */
    private fun server(handler: (FakeDevTools.Conn, JsonObject) -> JsonElement? = { _, _ -> null }) = FakeDevTools().apply {
        onMessage = { c, m -> c.reply(m, handler(c, m) ?: JsonObject(emptyMap())) }
    }

    private suspend fun session(s: FakeDevTools) = CdpSession.connect(s, "webview_devtools_remote_1", "/devtools/page/A")

    private fun JsonObject.method() = getValue("method").jsonPrimitive.content
    private fun JsonObject.p(k: String) = getValue("params").jsonObject[k]?.jsonPrimitive?.contentOrNull
    private fun FakeDevTools.sent() = connections.single().received.toList()
    private suspend fun <T> CdpSession.ok(block: suspend InputTrack.() -> T): T {
        val r = input(3_000, block)
        if (r !is InputOutcome.Done) throw AssertionError("expected Done, got $r")
        return r.value
    }

    // ---------- \u952e\u8868 ----------

    @Test fun everyWebPressKeyHasACdpKey() {
        // \u7f51\u9875\u4e0a press_key \u653e\u884c\u7684\u952e(\u5de5\u5177\u5c42 WEB_KEYS)\u90fd\u8981\u80fd\u8d70 DevTools,\u4e14\u952e\u7801\u5bf9\u5f97\u4e0a
        val expected = mapOf(
            66 to Triple("Enter", "Enter", 13), 160 to Triple("Enter", "NumpadEnter", 13), 67 to Triple("Backspace", "Backspace", 8),
            112 to Triple("Delete", "Delete", 46), 61 to Triple("Tab", "Tab", 9), 19 to Triple("ArrowUp", "ArrowUp", 38),
            20 to Triple("ArrowDown", "ArrowDown", 40), 21 to Triple("ArrowLeft", "ArrowLeft", 37), 22 to Triple("ArrowRight", "ArrowRight", 39),
            92 to Triple("PageUp", "PageUp", 33), 93 to Triple("PageDown", "PageDown", 34),
        )
        for ((android, t) in expected) {
            val k = CdpKeys.forAndroid(android)
            assertNotNull("$android", k)
            assertEquals("$android", t, Triple(k!!.key, k.code, k.keyCode))
            assertEquals(android, k.androidKeyCode)
        }
        assertEquals("\r", CdpKeys.forAndroid(66)!!.text)
        // \u7cfb\u7edf\u952e\u4e0d\u4ea4\u7ed9\u7f51\u9875
        assertNull(CdpKeys.forAndroid(4)); assertNull(CdpKeys.forAndroid(3)); assertNull(CdpKeys.forAndroid(24))
    }

    @Test fun lettersAndDigits() {
        val a = CdpKeys.named("a")!!
        assertEquals(CdpKey("a", "KeyA", 65, "a", 29), a)
        assertEquals(CdpKey("z", "KeyZ", 90, "z", 54), CdpKeys.named("Z"))
        assertEquals(CdpKey("7", "Digit7", 55, "7", 14), CdpKeys.named("7"))
        assertEquals("Space", CdpKeys.named("space")!!.code)
        assertNull(CdpKeys.named("F13")); assertNull(CdpKeys.named("é")); assertNull(CdpKeys.named(""))
    }

    @Test fun parseCombos() {
        val c = CdpKeys.parseCombo("Control+A")!!
        assertEquals(listOf(KeyModifier.Control), c.modifiers); assertEquals("KeyA", c.key.code)
        assertEquals(2, c.bits); assertNull(c.text)
        assertEquals(0x1000 or 0x2000, c.androidMeta)
        val st = CdpKeys.parseCombo(" shift + tab ")!!
        assertEquals(listOf(KeyModifier.Shift), st.modifiers); assertEquals("Tab", st.key.key); assertEquals(8, st.bits)
        assertEquals("A", CdpKeys.parseCombo("Shift+a")!!.text)
        assertEquals(KeyModifier.Meta, CdpKeys.parseCombo("cmd+Enter")!!.modifiers.single())
        assertEquals(1 or 2 or 8, CdpKeys.parseCombo("Ctrl+Alt+Shift+Delete")!!.bits)
        assertEquals("Escape", CdpKeys.parseCombo("Esc")!!.key.key)
        for (bad in listOf("", "+", "Control+", "Control+Control+A", "Hyper+A", "Control+Shift", "A+B", "Control++")) {
            assertNull(bad, CdpKeys.parseCombo(bad))
        }
    }

    // ---------- \u5750\u6807 ----------

    @Test fun viewPixelsToCssPixels() {
        // \u624b\u673a\u7248:view 1080 \u5bbd\u3001\u89c6\u53e3 411 CSS \u50cf\u7d20(dpr \u7ea6 2.63)
        val phone = CdpGeometry.scale(1080, 411.0)
        assertEquals(205.5, CdpGeometry.toCss(540, phone), 0.01)
        // \u684c\u9762\u7248:\u4eff\u771f\u89c6\u53e3 1280 \u5bbd,\u6bd4 view \u8fd8\u5bbd,\u4e00\u4e2a CSS \u50cf\u7d20\u4e0d\u5230\u4e00\u4e2a view \u50cf\u7d20
        val desktop = CdpGeometry.scale(1080, 1280.0)
        assertEquals(0.84375, desktop, 1e-9)
        assertEquals(640.0, CdpGeometry.toCss(540, desktop), 1e-9)
        assertEquals(1280.0, CdpGeometry.toCss(1080, desktop), 1e-9)
        // \u548c view \u50cf\u7d20 = CSS × scale \u4e92\u9006
        assertEquals(333, Math.round(CdpGeometry.toCss(333, desktop) * desktop).toInt())
        // \u8bfb\u4e0d\u5230\u89c6\u53e3\u5bbd\u65f6\u4e0d\u6362\u7b97
        assertEquals(1.0, CdpGeometry.scale(1080, 0.0), 0.0)
        assertEquals(1.0, CdpGeometry.scale(0, 1280.0), 0.0)
    }

    // ---------- \u9f20\u6807\u3001\u952e\u76d8 ----------

    @Test fun clickIsMoveThenPressThenRelease() = test {
        val srv = server(); val s = session(srv)
        s.ok { mouseClick(10.5, 20.0) }
        val sent = srv.sent()
        assertEquals(listOf("mouseMoved", "mousePressed", "mouseReleased"), sent.map { it.p("type") })
        assertTrue(sent.all { it.method() == "Input.dispatchMouseEvent" && it.p("x") == "10.5" && it.p("y") == "20.0" && it.p("pointerType") == "mouse" })
        assertEquals(listOf("none", "left", "left"), sent.map { it.p("button") })
        assertEquals(listOf("0", "1", "1"), sent.map { it.p("clickCount") })
        assertEquals(listOf("0", "1", "0"), sent.map { it.p("buttons") })
        s.close()
    }

    /** \u4e0d\u56de\u5e94 [stuck] \u91cc\u7684\u547d\u4ee4(\u6309 Input \u4e8b\u4ef6\u7c7b\u578b\u6216\u65b9\u6cd5\u540d),\u5176\u4f59\u56de\u7a7a\u5bf9\u8c61\u3002 */
    private fun hanging(vararg stuck: String) = FakeDevTools().apply {
        onMessage = { c, m -> if (m.p("type") !in stuck && m.method() !in stuck) c.reply(m, JsonObject(emptyMap())) }
    }

    private fun refusing(vararg refused: String) = FakeDevTools().apply {
        onMessage = { c, m -> if (m.p("type") in refused || m.method() in refused) c.replyError(m, -32000, "refused") else c.reply(m, JsonObject(emptyMap())) }
    }

    @Test fun firstEventRefusedMeansNothingWasSent() = test {
        val srv = refusing("mouseMoved"); val s = session(srv)
        val r = s.input(3_000) { mouseClick(1.0, 1.0) }
        assertTrue("$r", r is InputOutcome.NotSent)
        // \u6ca1\u6709\u63a5\u7740\u6309\u4e0b,\u4e5f\u4e0d\u7528\u62ac\u8d77
        assertEquals(listOf("mouseMoved"), srv.sent().map { it.p("type") })
        s.close()
    }

    @Test fun readOnlyQueriesFailingMeansNothingWasSent() = test {
        val srv = hanging("Page.getLayoutMetrics"); val s = session(srv)
        val r = s.input(200) { viewportCssWidth(); mouseClick(1.0, 1.0) }
        assertTrue("$r", r is InputOutcome.NotSent)
        assertTrue(srv.sent().none { it.method() == "Input.dispatchMouseEvent" })
        s.close()
    }

    @Test fun closedSessionMeansNothingWasSent() = test {
        val srv = server(); val s = session(srv)
        s.close()
        val r = s.input(200) { insertText("x") }
        assertTrue("$r", r is InputOutcome.NotSent)
    }

    @Test fun timeoutOnFirstEventIsUncertain() = test {
        // \u8d85\u65f6\u7684\u90a3\u4e00\u53d1\u53ef\u80fd\u5df2\u7ecf\u5230\u4e86\u9875\u9762:\u4e0d\u80fd\u5f53\u4f5c\u6ca1\u53d1
        val srv = hanging("mouseMoved"); val s = session(srv)
        val r = s.input(200) { mouseClick(1.0, 1.0) }
        assertTrue("$r", r is InputOutcome.Uncertain)
        assertTrue((r as InputOutcome.Uncertain).error is CdpTimeoutException)
        assertTrue(srv.sent().none { it.p("type") == "mousePressed" })
        s.close()
    }

    @Test fun clickStuckAfterPressReleasesTheButton() = test {
        val srv = hanging("mousePressed"); val s = session(srv)
        val r = s.input(200) { mouseClick(3.0, 4.0) }
        assertTrue("$r", r is InputOutcome.Uncertain)
        val sent = srv.sent().map { it.p("type") }
        assertEquals(listOf("mouseMoved", "mousePressed", "mouseReleased"), sent)
        assertEquals("0", srv.sent().last().p("buttons")); assertEquals("3.0", srv.sent().last().p("x"))
        s.close()
    }

    @Test fun laterEventRefusedIsUncertain() = test {
        val srv = refusing("mouseReleased"); val s = session(srv)
        assertTrue(s.input(3_000) { mouseClick(1.0, 1.0) } is InputOutcome.Uncertain)
        // \u62ac\u8d77\u88ab\u62d2\u540e\u518d\u5c3d\u529b\u62ac\u4e00\u6b21
        assertEquals(listOf("mouseMoved", "mousePressed", "mouseReleased", "mouseReleased"), srv.sent().map { it.p("type") })
        s.close()
    }

    @Test fun comboStuckReleasesKeysInReverse() = test {
        val srv = FakeDevTools().apply {
            // \u4e3b\u952e\u6309\u4e0b\u540e\u7684\u62ac\u8d77\u4e0d\u56de\u5e94
            onMessage = { c, m -> if (!(m.p("type") == "keyUp" && m.p("key") == "a" && m.p("modifiers") == "2")) c.reply(m, JsonObject(emptyMap())) }
        }
        val s = session(srv)
        val r = s.input(200) { pressCombo(CdpKeys.parseCombo("Control+A")!!) }
        assertTrue("$r", r is InputOutcome.Uncertain)
        val sent = srv.sent().map { "${it.p("type")}:${it.p("key")}" }
        assertEquals(listOf("rawKeyDown:Control", "rawKeyDown:a", "keyUp:a", "keyUp:a", "keyUp:Control"), sent)
        s.close()
    }

    @Test fun insertTextTimeoutIsUncertain() = test {
        val srv = hanging("Input.insertText"); val s = session(srv)
        assertTrue(s.input(200) { insertText("hello") } is InputOutcome.Uncertain)
        assertEquals(1, srv.sent().size)
        s.close()
    }

    @Test fun clearStuckOnSecondComboIsUncertain() = test {
        val srv = FakeDevTools().apply { onMessage = { c, m -> if (m.p("key") != "Backspace") c.reply(m, JsonObject(emptyMap())) } }
        val s = session(srv)
        val r = s.input(200) {
            pressCombo(CdpKeys.parseCombo("Control+A")!!)
            pressCombo(CdpKeys.parseCombo("Backspace")!!)
        }
        assertTrue("$r", r is InputOutcome.Uncertain)
        assertEquals("keyUp", srv.sent().last().p("type")); assertEquals("Backspace", srv.sent().last().p("key"))
        s.close()
    }

    @Test fun dragStuckMidwayReleasesTheButton() = test {
        var moves = 0
        val srv = FakeDevTools().apply {
            onMessage = { c, m -> if (!(m.p("type") == "mouseMoved" && m.p("buttons") == "1" && ++moves == 2)) c.reply(m, JsonObject(emptyMap())) }
        }
        val s = session(srv)
        val r = s.input(200) { mouseDrag(0.0, 0.0, 100.0, 0.0, 4, stepDelayMs = 0) }
        assertTrue("$r", r is InputOutcome.Uncertain)
        val sent = srv.sent()
        val release = sent.last { it.p("type") == "mouseReleased" }
        assertEquals("0.0", release.p("x"))
        assertEquals("false", sent.last { it.method() == "Input.setInterceptDrags" }.p("enabled"))
        s.close()
    }

    @Test fun nativeDragStuckCancelsTheDrag() = test {
        val srv = FakeDevTools().apply {
            onMessage = { c, m ->
                if (m.p("type") == "mouseMoved" && m.p("buttons") == "1") c.event("Input.dragIntercepted", buildJsonObject { put("data", buildJsonObject { put("dragOperationsMask", 1) }) })
                if (m.p("type") != "drop") c.reply(m, JsonObject(emptyMap()))
            }
        }
        val s = session(srv)
        val r = s.input(200) { mouseDrag(0.0, 0.0, 10.0, 10.0, 3, stepDelayMs = 20) }
        assertTrue("$r", r is InputOutcome.Uncertain)
        assertTrue(srv.sent().any { it.method() == "Input.cancelDragging" })
        s.close()
    }

    @Test fun viewportWidthComesFromLayoutMetrics() = test {
        val srv = server { _, m ->
            if (m.method() == "Page.getLayoutMetrics") buildJsonObject {
                put("cssLayoutViewport", buildJsonObject { put("clientWidth", 1280); put("clientHeight", 800) })
                put("cssVisualViewport", buildJsonObject { put("clientWidth", 1279.5); put("clientHeight", 799) })
            } else null
        }
        val s = session(srv)
        assertEquals(1279.5, s.ok { viewportCssWidth() }, 0.0)
        // \u4e0d\u7ecf\u9875\u9762\u811a\u672c
        assertTrue(srv.sent().none { it.method() == "Runtime.evaluate" })
        s.close()
    }

    @Test fun controlAPressesModifierAroundRawKey() = test {
        val srv = server(); val s = session(srv)
        s.ok { pressCombo(CdpKeys.parseCombo("Control+A")!!) }
        val sent = srv.sent()
        assertTrue(sent.all { it.method() == "Input.dispatchKeyEvent" })
        assertEquals(listOf("rawKeyDown:Control:2", "rawKeyDown:a:2", "keyUp:a:2", "keyUp:Control:null"),
            sent.map { "${it.p("type")}:${it.p("key")}:${it.p("modifiers")}" })
        assertEquals("65", sent[1].p("windowsVirtualKeyCode")); assertEquals("KeyA", sent[1].p("code"))
        // \u5feb\u6377\u952e\u4e0d\u51fa\u5b57
        assertNull(sent[1].p("text"))
        s.close()
    }

    @Test fun enterAndShiftLetterCarryText() = test {
        val srv = server(); val s = session(srv)
        s.ok { pressCombo(KeyCombo(emptyList(), CdpKeys.forAndroid(66)!!)) }
        s.ok { pressCombo(CdpKeys.parseCombo("Shift+b")!!) }
        val sent = srv.sent()
        assertEquals("keyDown", sent[0].p("type")); assertEquals("\r", sent[0].p("text")); assertEquals("13", sent[0].p("windowsVirtualKeyCode"))
        assertEquals("keyUp", sent[1].p("type")); assertNull(sent[1].p("text"))
        val down = sent.first { it.p("code") == "KeyB" }
        assertEquals("keyDown", down.p("type")); assertEquals("B", down.p("text")); assertEquals("B", down.p("key")); assertEquals("8", down.p("modifiers"))
        s.close()
    }

    @Test fun arrowsAreRawKeys() = test {
        val srv = server(); val s = session(srv)
        s.ok { pressCombo(KeyCombo(emptyList(), CdpKeys.forAndroid(20)!!)) }
        assertEquals(listOf("rawKeyDown", "keyUp"), srv.sent().map { it.p("type") })
        s.close()
    }

    @Test fun insertText() = test {
        val srv = server(); val s = session(srv)
        s.ok { insertText("hello \u4f60\u597d") }
        val m = srv.sent().single()
        assertEquals("Input.insertText", m.method()); assertEquals("hello \u4f60\u597d", m.p("text"))
        s.close()
    }

    @Test fun hoverOnlyMoves() = test {
        val srv = server(); val s = session(srv)
        s.ok { mouseMove(5.0, 6.0) }
        val m = srv.sent().single()
        assertEquals("mouseMoved", m.p("type")); assertEquals("none", m.p("button"))
        s.close()
    }

    @Test fun pointerDragWhenPageDoesNotStartNativeDrag() = test {
        val srv = server(); val s = session(srv)
        val native = s.ok { mouseDrag(0.0, 0.0, 100.0, 50.0, 4, stepDelayMs = 0) }
        assertFalse(native)
        val sent = srv.sent()
        assertEquals("Input.setInterceptDrags", sent.first().method()); assertEquals("true", sent.first().p("enabled"))
        assertEquals("Input.setInterceptDrags", sent.last().method()); assertEquals("false", sent.last().p("enabled"))
        val mouse = sent.filter { it.method() == "Input.dispatchMouseEvent" }
        assertEquals(listOf("mouseMoved", "mousePressed", "mouseMoved", "mouseMoved", "mouseMoved", "mouseMoved", "mouseReleased"), mouse.map { it.p("type") })
        // \u79fb\u52a8\u65f6\u6309\u7740\u5de6\u952e
        assertTrue(mouse.drop(2).dropLast(1).all { it.p("buttons") == "1" && it.p("button") == "left" })
        assertEquals("50.0", mouse[3].p("x")); assertEquals("25.0", mouse[3].p("y"))
        assertEquals("100.0", mouse.last().p("x")); assertEquals("50.0", mouse.last().p("y"))
        s.close()
    }

    @Test fun nativeDragAndDropIsReplayedAtTarget() = test {
        val data = buildJsonObject { put("items", buildJsonArray { add(buildJsonObject { put("mimeType", "text/plain"); put("data", "x") }) }); put("dragOperationsMask", 1) }
        val srv = server { c, m ->
            // \u7b2c\u4e00\u6b21\u6309\u4f4f\u79fb\u52a8\u540e\u6d4f\u89c8\u5668\u628a\u62d6\u52a8\u4ea4\u51fa\u6765
            if (m.method() == "Input.dispatchMouseEvent" && m.p("type") == "mouseMoved" && m.p("buttons") == "1") {
                c.event("Input.dragIntercepted", buildJsonObject { put("data", data) })
            }
            null
        }
        val s = session(srv)
        val native = s.ok { mouseDrag(0.0, 0.0, 100.0, 50.0, 5, stepDelayMs = 20) }
        assertTrue(native)
        val sent = srv.sent()
        val drags = sent.filter { it.method() == "Input.dispatchDragEvent" }
        assertEquals(listOf("dragEnter", "dragOver", "drop"), drags.map { it.p("type") })
        assertTrue(drags.all { it.p("x") == "100.0" && it.p("y") == "50.0" })
        assertEquals(data, drags.last().getValue("params").jsonObject["data"])
        // \u539f\u751f\u62d6\u653e\u7ed3\u675f\u4e8e drop,\u4e0d\u518d\u53d1\u62ac\u8d77
        assertTrue(sent.none { it.p("type") == "mouseReleased" })
        assertEquals("false", sent.last().p("enabled"))
        s.close()
    }

    @Test fun dragWorksWhereInterceptIsUnsupported() = test {
        val srv = FakeDevTools().apply {
            onMessage = { c, m -> if (m.method() == "Input.setInterceptDrags") c.replyError(m, -32601, "not found") else c.reply(m, JsonObject(emptyMap())) }
        }
        val s = session(srv)
        assertFalse(s.ok { mouseDrag(0.0, 0.0, 10.0, 10.0, 2, stepDelayMs = 0) })
        val sent = srv.sent()
        assertEquals(1, sent.count { it.method() == "Input.setInterceptDrags" })
        assertEquals("mouseReleased", sent.last().p("type"))
        s.close()
    }

    // ---------- \u4e0b\u62c9\u6846 ----------

    @Test fun optionMatching() {
        val o = listOf(SelectOption("\u8bf7\u9009\u62e9", "", false), SelectOption("\u5317\u4eac", "bj", false), SelectOption("Shanghai", "sh", false), SelectOption("bj", "x", false))
        assertEquals(1, SelectMatch.indexOf(o, "bj"))
        assertEquals(1, SelectMatch.indexOf(o, " \u5317\u4eac "))
        assertEquals(2, SelectMatch.indexOf(o, "shanghai"))
        assertEquals(2, SelectMatch.indexOf(o, "SH"))
        assertNull(SelectMatch.indexOf(o, "\u5e7f\u5dde"))
    }

    /** \u5047\u9875\u9762\u4e0a\u7684\u4e00\u4e2a select:\u65b9\u5411\u952e\u6539 selectedIndex(\u8df3\u8fc7\u7981\u7528\u9879),[keysWork] \u4e3a false \u65f6\u9875\u9762\u62e6\u4e86\u6309\u952e\u3002 */
    private class FakeSelect(val options: List<SelectOption>, var index: Int, val keysWork: Boolean = true, val isSelect: Boolean = true) {
        val log = mutableListOf<String>()
        fun handle(m: JsonObject): JsonElement? {
            val p = m.getValue("params").jsonObject
            return when (m.getValue("method").jsonPrimitive.content) {
                "DOM.getNodeForLocation" -> buildJsonObject { put("backendNodeId", 42); put("frameId", "F") }
                "DOM.resolveNode" -> buildJsonObject { put("object", buildJsonObject { put("type", "object"); put("objectId", "node-1") }) }
                "Runtime.callFunctionOn" -> {
                    val fn = p.getValue("functionDeclaration").jsonPrimitive.content
                    val arg = p["arguments"]?.jsonArray?.firstOrNull()?.jsonObject?.get("value")?.jsonPrimitive?.int
                    when {
                        "tagName" in fn -> buildJsonObject {
                            put("result", if (isSelect) buildJsonObject { put("type", "object"); put("objectId", "sel-1") }
                            else buildJsonObject { put("type", "object"); put("subtype", "null"); put("value", kotlinx.serialization.json.JsonNull) })
                        }
                        "options:" in fn -> buildJsonObject {
                            put("result", buildJsonObject {
                                put("type", "object")
                                put("value", buildJsonObject {
                                    put("disabled", false); put("multiple", false); put("index", index)
                                    put("options", buildJsonArray { options.forEach { o -> add(buildJsonObject { put("text", o.text); put("value", o.value); put("disabled", o.disabled) }) } })
                                })
                            })
                        }
                        "dispatchEvent" in fn -> { log += "script $arg"; index = arg!!; buildJsonObject { put("result", buildJsonObject { put("type", "number"); put("value", index) }) } }
                        else -> buildJsonObject { put("result", buildJsonObject { put("type", "number"); put("value", index) }) }
                    }
                }
                "Input.dispatchKeyEvent" -> {
                    val type = p.getValue("type").jsonPrimitive.content
                    val key = p.getValue("key").jsonPrimitive.content
                    if (type == "rawKeyDown") {
                        log += key
                        if (keysWork) {
                            val step = if (key == "ArrowDown") 1 else -1
                            var i = index + step
                            while (i in options.indices && options[i].disabled) i += step
                            if (i in options.indices) index = i
                        }
                    }
                    null
                }
                "DOM.focus" -> { log += "focus"; null }
                else -> null
            }
        }
    }

    private val cities = listOf(SelectOption("\u8bf7\u9009\u62e9", "", false), SelectOption("\u5317\u4eac", "bj", false), SelectOption("\u5929\u6d25", "tj", true), SelectOption("\u4e0a\u6d77", "sh", false))

    @Test fun selectMovesWithArrowKeysAndReadsBack() = test {
        val sel = FakeSelect(cities, 0)
        val srv = server { _, m -> sel.handle(m) }
        val s = session(srv)
        val r = s.ok { selectOptionAt(100.0, 200.0, "\u4e0a\u6d77") }
        assertEquals(SelectOutcome.Selected(3, "\u4e0a\u6d77", changed = true, byScript = false), r)
        // \u805a\u7126\u540e\u6309\u4e0b\u4e24\u6b21(\u7b2c\u4e8c\u6b21\u8df3\u8fc7\u7981\u7528\u7684\u5929\u6d25),\u6ca1\u7528\u811a\u672c
        assertEquals(listOf("focus", "ArrowDown", "ArrowDown"), sel.log)
        val loc = srv.sent().first { it.method() == "DOM.getNodeForLocation" }
        assertEquals("100", loc.p("x")); assertEquals("200", loc.p("y"))
        assertEquals("Runtime.releaseObject", srv.sent().last().method())
        s.close()
    }

    @Test fun selectUpwardsAndAlreadySelected() = test {
        val sel = FakeSelect(cities, 3)
        val s = session(server { _, m -> sel.handle(m) })
        assertEquals(SelectOutcome.Selected(1, "\u5317\u4eac", changed = true, byScript = false), s.ok { selectOptionAt(1.0, 1.0, "bj") })
        // \u5f80\u4e0a\u4e00\u6b21\u5c31\u8df3\u8fc7\u7981\u7528\u7684\u5929\u6d25
        assertEquals(listOf("focus", "ArrowUp"), sel.log)
        sel.log.clear()
        assertEquals(SelectOutcome.Selected(1, "\u5317\u4eac", changed = false, byScript = false), s.ok { selectOptionAt(1.0, 1.0, "\u5317\u4eac") })
        assertTrue(sel.log.isEmpty())
        s.close()
    }

    @Test fun selectFallsBackToScriptWhenKeysAreSwallowed() = test {
        val sel = FakeSelect(cities, 0, keysWork = false)
        val s = session(server { _, m -> sel.handle(m) })
        assertEquals(SelectOutcome.Selected(3, "\u4e0a\u6d77", changed = true, byScript = true), s.ok { selectOptionAt(1.0, 1.0, "\u4e0a\u6d77") })
        // \u6309\u4e86\u4e00\u6b21\u6ca1\u52a8\u5c31\u4e0d\u518d\u6309
        assertEquals(listOf("focus", "ArrowDown", "script 3"), sel.log)
        s.close()
    }

    @Test fun selectErrors() = test {
        val sel = FakeSelect(cities, 0)
        val s = session(server { _, m -> sel.handle(m) })
        assertEquals(SelectOutcome.NoSuchOption(listOf("\u8bf7\u9009\u62e9", "\u5317\u4eac", "\u5929\u6d25", "\u4e0a\u6d77")), s.ok { selectOptionAt(1.0, 1.0, "\u5e7f\u5dde") })
        assertEquals(SelectOutcome.OptionDisabled("\u5929\u6d25"), s.ok { selectOptionAt(1.0, 1.0, "\u5929\u6d25") })
        assertTrue(sel.log.isEmpty())
        s.close()
        val notSel = FakeSelect(cities, 0, isSelect = false)
        val s2 = session(server { _, m -> notSel.handle(m) })
        assertEquals(SelectOutcome.NotASelect, s2.ok { selectOptionAt(1.0, 1.0, "\u5317\u4eac") })
        s2.close()
    }
}
