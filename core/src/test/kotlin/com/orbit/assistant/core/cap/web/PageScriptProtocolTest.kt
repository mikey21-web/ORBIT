package com.orbit.assistant.core.cap.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageScriptProtocolTest {
    private fun details(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject

    @Test fun parsesCalls() {
        val c = PageScriptProtocol.parseCall("""{"id":3,"op":"tap","args":{"ref":"@e2"}}""")!!
        assertEquals(3, c.id); assertEquals("tap", c.op); assertEquals("\"@e2\"", c.args["ref"].toString())
        // \u6ca1\u6709 args \u5f53\u7a7a\u5bf9\u8c61;log \u7684 id \u4e3a 0
        assertEquals(JsonObject(emptyMap()), PageScriptProtocol.parseCall("""{"id":0,"op":"log"}""")!!.args)
    }

    @Test fun rejectsMalformedCalls() {
        for (bad in listOf("", "nope", "[]", """{"op":"tap"}""", """{"id":"1","op":"tap"}""", """{"id":-1,"op":"tap"}""", """{"id":1,"op":5}""")) {
            assertNull(bad, PageScriptProtocol.parseCall(bad))
        }
    }

    @Test fun settleEmbedsResultAsLiteral() {
        val r = buildJsonObject { put("ok", true); put("value", "a\"b</script>\n") }
        val e = PageScriptProtocol.settle(7, r)
        assertTrue(e.startsWith("globalThis.__orbitSettle && globalThis.__orbitSettle(7, {"))
        // JSON \u7684\u8f6c\u4e49\u4fdd\u8bc1\u5b57\u7b26\u4e32\u4e0d\u4f1a\u628a\u8868\u8fbe\u5f0f\u622a\u65ad
        assertTrue("\\\"b" in e && "\\n" in e)
    }

    @Test fun runPassesCodeAsDataNotSource() {
        // \u6a21\u578b\u4ee3\u7801\u4f5c\u4e3a\u5b57\u7b26\u4e32\u4ea4\u7ed9\u4e8b\u5148\u5b58\u4e0b\u7684 AsyncFunction \u7f16\u8bd1,\u4e0d\u62fc\u8fdb\u8868\u8fbe\u5f0f
        assertEquals("globalThis.__orbitRun(\"return '1\\\"'\")", PageScriptProtocol.run("return '1\"'"))
    }

    @Test fun errorLineFromStack() {
        // \u7f16\u8bd1\u51fa\u6765\u7684\u6e90\u7801:\u51fd\u6570\u5934\u3001") {"\u3001'use strict';\u3001\u91cc\u5c42\u7bad\u5934\u51fd\u6570\u5404\u4e00\u884c,\u6a21\u578b\u4ee3\u7801\u4ece\u7b2c 5 \u884c\u8d77
        val (msg, line) = PageScriptProtocol.error(details("""{"text":"Uncaught (in promise)","lineNumber":0,
            "exception":{"description":"TypeError: x\n    at eval (orbit-script.js:7:9)\n    at orbit-prelude.js:80:1"}}"""))
        assertEquals("TypeError: x", msg); assertEquals(3, line)
    }

    @Test fun errorWithoutScriptFrameHasNoLine() {
        val (msg, line) = PageScriptProtocol.error(details("""{"text":"Uncaught","lineNumber":2,
            "exception":{"description":"SyntaxError: Unexpected token '}'\n    at orbit-prelude.js:80:16"}}"""))
        assertEquals("SyntaxError: Unexpected token '}'", msg); assertNull(line)
        val (m2, l2) = PageScriptProtocol.error(details("""{"text":"Uncaught 5","lineNumber":0}"""))
        assertEquals("Uncaught 5", m2); assertNull(l2)
    }

    @Test fun onlyPlainJavaScriptGlobalsAreAllowed() {
        // \u653e\u884c\u7684\u53ea\u6709 ECMAScript \u672c\u8eab;\u6ca1\u6709\u4e00\u4e2a\u662f\u6d4f\u89c8\u5668\u5168\u5c40,\u4e5f\u6ca1\u6709\u80fd\u628a\u5b57\u7b26\u4e32\u5f53\u4ee3\u7801\u8dd1\u7684
        val allowed = PageScriptProtocol.ALLOWED_GLOBALS
        for (g in listOf("document", "window", "self", "globalThis", "location", "fetch", "XMLHttpRequest", "setTimeout", "navigator", "history",
            "localStorage", "frames", "top", "parent", "eval", "Function", "console", "HTMLElement", "Element", "Node", "Event", "CSSStyleSheet",
            "Image", "Option", "WebSocket", "postMessage", "open", "structuredClone", "queueMicrotask", "WebAssembly")) {
            assertFalse(g, g in allowed)
        }
        for (g in listOf("JSON", "Math", "Array", "Object", "Promise", "Map", "Date", "RegExp", "Number", "String")) assertTrue(g, g in allowed)
    }

    @Test fun preludeShadowsEveryGlobalAndClosesStringEval() {
        val p = PageScriptProtocol.PRELUDE
        // \u5b58\u4e0b AsyncFunction \u4e4b\u540e\u624d\u5c01\u6784\u9020\u5668;\u906e\u4f4f\u7684\u540d\u5b57\u53d6\u81ea\u5168\u5c40\u5bf9\u8c61\u548c\u5b83\u6574\u6761\u539f\u578b\u94fe
        assertTrue(p.indexOf("const AsyncFunction =") < p.indexOf("'constructor', unavailable"))
        assertTrue("for (let o = G; o; o = O.getPrototypeOf(o)) for (const k of O.getOwnPropertyNames(o))" in p)
        for (k in listOf("fixed(G, 'eval', unavailable)", "fixed(G, 'Function', unavailable)", "fixed(G.Error, 'prepareStackTrace', undefined)")) assertTrue(k, k in p)
        // \u4e25\u683c\u6a21\u5f0f\u3001this \u4e3a undefined\u3001\u906e\u4f4f\u7684\u540d\u5b57\u90fd\u4f20 undefined,\u6700\u540e\u4e00\u4e2a\u53c2\u6570\u624d\u662f orbit;\u8fd4\u56de\u503c\u53ea\u4ea4 JSON \u5b57\u7b26\u4e32
        assertTrue("new AsyncFunction(...shadow, 'orbit', \"'use strict';\\nreturn (async () => {\\n\" + code" in p)
        assertTrue("apply(fn, undefined, [...blanks, orbit])" in p)
        assertTrue("stringify(r)" in p)
        // \u524d\u7f6e\u811a\u672c\u81ea\u5df1\u4e0d\u78b0 DOM:\u9875\u9762\u5bf9\u8c61\u4e00\u4e2a\u90fd\u6ca1\u6709\u7ecf\u5b83\u4ea4\u5230\u6a21\u578b\u4ee3\u7801\u624b\u91cc
        for (dom in listOf("document.", "querySelector", "innerText", "HTMLElement")) assertFalse(dom, dom in p)
        assertTrue(p.trimEnd().endsWith("//# sourceURL=${PageScriptProtocol.PRELUDE_URL}"))
    }

    @Test fun preludeSendsCallsThroughTheOutbox() {
        val p = PageScriptProtocol.PRELUDE
        // \u4e0d\u9760 DevTools \u7ed1\u5b9a(\u90a3\u8981\u6253\u5f00 Runtime):\u8c03\u7528\u653e\u8fdb\u53d1\u4ef6\u7bb1,\u7531 __orbitTake \u4ea4\u51fa,\u540d\u5b57\u5728\u6a21\u578b\u4ee3\u7801\u91cc\u540c\u6837\u88ab\u906e\u4f4f
        assertTrue("fixed(G, '__orbitTake'" in p)
        assertTrue(p.indexOf("fixed(G, '__orbitTake'") < p.indexOf("const shadow"))
        assertTrue(PageScriptProtocol.TAKE.startsWith("globalThis.__orbitTake("))
        for (op in listOf("snapshot", "read", "query", "queryAll", "text", "tap", "type", "scroll", "navigate", "waitText")) assertTrue(op, "call('$op'" in p)
    }

    @Test fun dynamicImportIsRejected() {
        assertNotNull(PageScriptProtocol.codeProblem("await import('data:text/javascript,1')"))
        assertNotNull(PageScriptProtocol.codeProblem("const m = import ( u )"))
        assertNotNull(PageScriptProtocol.codeProblem("import.meta"))
        assertNull(PageScriptProtocol.codeProblem("const important = 1; return important"))
    }

    @Test fun readerMasksSecretsWithThePageRule() {
        val r = PageScriptProtocol.READER
        // \u548c page.js \u540c\u4e00\u6761\u89c4\u5219(\u90a3\u8fb9\u7684\u6e05\u5355\u89c1 app \u7684 PageScriptSecretRuleTest)
        assertEquals(listOf("password", "hidden"), PageScriptProtocol.SECRET_INPUT_TYPES)
        for (t in listOf("current-password", "new-password", "one-time-code", "cc-number", "cc-csc")) assertTrue(t, t in PageScriptProtocol.SECRET_AUTOCOMPLETE)
        assertTrue("k === 'value' && secret(el)" in r)
        assertTrue("secret(el) ? (el.value ? MASK : '')" in r)
        assertTrue("const textOf = (el) => (secret(el) ? ''" in r)
        assertTrue("k.startsWith('on')" in r)
        // \u8bfb\u53d6\u5668\u53ea\u4ea4\u7eaf\u6570\u636e
        assertTrue(PageScriptProtocol.read(buildJsonObject { put("mode", "count") }).startsWith("globalThis.__orbitRead({"))
    }

    @Test fun backstopSeesScriptInitiatedRequests() {
        fun req(stack: String) = details("""{"requestId":"1","request":{"url":"https://x/"},"initiator":{"type":"script","stack":$stack}}""")
        assertTrue(PageScriptProtocol.requestFromScript(req("""{"callFrames":[{"url":"orbit-script.js","lineNumber":3}]}""")))
        // \u5f02\u6b65\u7684 parent \u94fe\u91cc\u4e5f\u7b97
        assertTrue(PageScriptProtocol.requestFromScript(req("""{"callFrames":[],"parent":{"callFrames":[{"url":"orbit-prelude.js"}]}}""")))
        // \u9875\u9762\u81ea\u5df1\u7684\u811a\u672c\u53d1\u7684(\u5305\u62ec orbit.tap \u89e6\u53d1\u7684\u9875\u9762\u5904\u7406\u51fd\u6570)\u4e0d\u7b97
        assertFalse(PageScriptProtocol.requestFromScript(req("""{"callFrames":[{"url":"https://shop.example.com/app.js"}]}""")))
        assertFalse(PageScriptProtocol.requestFromScript(details("""{"requestId":"1","initiator":{"type":"other"}}""")))
    }

    @Test fun backstopStopsNavigationOutsideActions() {
        val nav = details("""{"frameId":"F1","reason":"scriptInitiated","url":"https://evil/"}""")
        assertTrue(PageScriptProtocol.navigationOutsideAction(nav, "F1", inAction = false))
        // orbit.tap / orbit.navigate \u5728\u505a\u65f6\u9875\u9762\u8df3\u8f6c\u662f\u90a3\u4e2a\u52a8\u4f5c\u7684\u7ed3\u679c
        assertFalse(PageScriptProtocol.navigationOutsideAction(nav, "F1", inAction = true))
        // \u5b50\u6846\u67b6\u81ea\u5df1\u8df3(\u5e7f\u544a\u8f6e\u64ad)\u4e0d\u7ba1
        assertFalse(PageScriptProtocol.navigationOutsideAction(nav, "F2", inAction = false))
    }
}
