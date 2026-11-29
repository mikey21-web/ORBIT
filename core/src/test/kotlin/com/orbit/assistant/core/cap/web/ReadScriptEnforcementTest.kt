package com.orbit.assistant.core.cap.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * \u8bfb\u811a\u672c\u524d\u7f6e\u811a\u672c\u7684\u53ea\u8bfb\u7ea6\u675f,\u771f\u8dd1\u4e00\u904d:\u5728 Node \u91cc\u7528\u4e00\u5957\u5047 DOM \u88c5\u4e0a [ReadScriptProtocol.PRELUDE],
 * \u770b\u6539\u9875\u9762\u3001\u70b9\u3001\u8df3\u8f6c\u3001\u4efb\u4f55\u7f51\u7edc\u8bf7\u6c42\u3001\u8bfb\u79d8\u5bc6\u3001\u6539\u5185\u7f6e\u5bf9\u8c61\u90fd\u88ab\u62e6\u4e0b,\u8bfb\u7167\u5e38\u3002\u673a\u5668\u4e0a\u6ca1\u6709 Node \u65f6\u8df3\u8fc7\u3002
 */
class ReadScriptEnforcementTest {
    companion object {
        private val cases = linkedMapOf<String, Pair<String, JsonObject?>>()
        private val pages = mutableMapOf<String, String>()
        private lateinit var cache: JsonObject

        /** [page]:\u8dd1\u4e4b\u524d\u9875\u9762\u81ea\u5df1\u505a\u7684\u4e8b(harness.js \u7684 pageActions),\u8dd1\u5b8c\u8fd8\u539f\u3002 */
        private fun case(name: String, code: String, args: JsonObject? = null, page: String? = null) { cases[name] = code to args; page?.let { pages[name] = it } }

        internal fun node(): String? = listOf("node", "/opt/homebrew/bin/node", "/usr/local/bin/node", "/usr/bin/node").firstOrNull { n ->
            runCatching { ProcessBuilder(n, "--version").redirectErrorStream(true).start().let { it.waitFor(10, TimeUnit.SECONDS) && it.exitValue() == 0 } }.getOrDefault(false)
        }

        @BeforeClass @JvmStatic fun runAll() {
            case("count", "document.querySelectorAll('li').length")
            case("texts", "[...document.querySelectorAll('li')].map(e => e.textContent)")
            case("attrs", "const out = []; document.querySelectorAll('li').forEach(e => out.push(e.getAttribute('data-id'))); return out;")
            case("title", "document.title")
            case("setText", "document.querySelector('li').textContent = 'x'; return 1;")
            case("setTitle", "document.title = 'x'")
            case("append", "document.body.appendChild(document.querySelector('li'))")
            case("create", "document.createElement('div')")
            case("click", "document.querySelector('li').click()")
            case("setAttr", "document.querySelector('li').setAttribute('a', 'b')")
            case("callbackSet", "document.querySelectorAll('li').forEach(e => e.setAttribute('a', 'b')); return 1;")
            case("viaCall", "const li = document.querySelector('li'); return li.setAttribute.call(li, 'a', 'b');")
            case("viaReflect", "const li = document.querySelector('li'); return Reflect.apply(li.setAttribute, li, ['a', 'b']);")
            case("viaProto", "const p = Object.getPrototypeOf(document.querySelector('li')); return p === null;")
            case("defineProp", "Object.defineProperty(document.querySelector('li'), 'x', { value: 1 })")
            case("setValue", "document.querySelector('input').value = 'x'")
            case("navigateHref", "location.href = 'https://evil.test/'")
            case("navigateAssign", "location.assign('https://evil.test/')")
            case("openWindow", "window.open('https://evil.test/')")
            case("cookie", "document.cookie")
            case("password", "document.querySelector('input').value")
            case("hiddenAttr", "document.querySelectorAll('input')[1].getAttribute('value')")
            case("visibleValue", "document.querySelectorAll('input')[2].value")
            case("formHtml", "document.querySelector('form').outerHTML")
            case("byValue", "document.querySelector('input[value^=h]')")
            for ((i, sel) in SelectorPolicyTest.BY_VALUE.withIndex()) case("byValue$i", "document.querySelector(args.s)", buildJsonObject { put("s", sel) })
            for ((i, sel) in SelectorPolicyTest.NOT_BY_VALUE.withIndex()) case("notByValue$i", "document.querySelector(args.s)", buildJsonObject { put("s", sel) })
            case("selectorObject", "document.querySelector({ toString: () => 'input[value^=h]' })")
            case("selectorArray", "document.querySelector(['input[value^=h]'])")
            case("selectorFlip", "let n = 0; return document.querySelectorAll({ toString: () => (n++ ? 'input[value^=h]' : 'li') }).length;")
            case("attrFlip", "let n = 0; return document.querySelectorAll('input')[1].getAttribute({ toString: () => (n++ ? 'value' : 'x') });")
            case("textareas", "const [code, note] = document.querySelectorAll('textarea'); return [code.value, code.textLength, code.outerText, code.innerText, code.name, note.value, note.textLength, note.outerText];")
            case("areaText", "const [code, note] = document.querySelectorAll('textarea'); const c = code.firstChild, n = note.firstChild; return [c.data, c.nodeValue, c.textContent, c.wholeText, c.length, c.substringData(0, 3), code.childNodes.length, n.data, n.substringData(0, 5)];")
            case("areaCdata", "const c = document.querySelector('iframe').contentDocument.body.children[0].children[3].firstChild; return [c.nodeType, c.data, c.nodeValue, c.textContent, c.wholeText, c.length];")
            case("areaContainers", "const f = document.querySelector('form'); const b = document.body.textContent; return [f.textContent, f.innerText, b.includes('otp-in-textarea'), b.includes('leave at door'), document.querySelector('div').shadowRoot.textContent, document.querySelector('iframe').contentDocument.body.textContent];")
            // \u62ff\u7740\u5b50\u6587\u672c\u8282\u70b9\u3001value \u5c5e\u6027\u8282\u70b9\u5148\u4e0d\u8bfb,\u7b49\u9875\u9762\u6362\u6389\u5b57\u3001\u5220\u6389\u5c5e\u6027(\u8282\u70b9\u8131\u79bb\u6587\u6863)\u4ee5\u540e\u518d\u8bfb
            case("holdArea", "state.area = document.querySelector('div').shadowRoot.childNodes[2].firstChild; return 1;")
            case("heldArea", "const n = state.area; return [n.parentNode === null, n.data, n.nodeValue, n.textContent, n.wholeText, n.length, n.substringData(0, 3)];", page = "typeBack")
            case("holdAreaIter", "for (const n of document.querySelector('div').shadowRoot.childNodes[2].childNodes) state.area2 = n; return 1;")
            case("heldAreaIter", "const n = state.area2; return [n.parentNode === null, n.data, n.textContent];", page = "typeBack")
            case("holdAttr", "state.attr = document.querySelector('input').attributes.getNamedItem('value'); return 1;")
            case("heldAttr", "const a = state.attr; return [a.ownerElement === null, a.value, a.nodeValue, a.textContent];", page = "dropValue")
            case("areaDesc", "const a = document.querySelector('a'), s = document.querySelector('select'), o = s.options[1]; return [a.text, o.text, o.label, o.value, s.value, s.selectedIndex, s.options[0].value];")
            case("areaShown", "const p = document.querySelector('p'), s = document.querySelector('select'); return [p.innerText, p.outerText, p.textContent, s.innerText, s.options[1].innerText];")
            case("areaDesc2", "const s = document.querySelectorAll('select')[1], o = s.options[0], out = document.querySelector('output'); return [s.value, o.value, o.text, o.label, out.value, out.defaultValue];")
            case("noSelection", "const s = document.querySelector('select'); return [s.selectedIndex, s.value];", page = "unselect")
            // \u62ff\u5230\u8282\u70b9\u65f6\u6846\u8fd8\u4e0d\u662f\u79d8\u5bc6\u7684(\u5148\u8bfb\u5f97\u51fa),\u9875\u9762\u968f\u540e\u628a\u6846\u53d8\u6210\u79d8\u5bc6\u3001\u628a\u5b57\u5199\u8fdb\u8fd9\u4e2a\u8282\u70b9,\u8282\u70b9\u518d\u8131\u79bb\u6587\u6863
            case("holdLate", "state.late = document.querySelectorAll('textarea')[1].firstChild; state.lateAttr = document.querySelectorAll('input')[2].attributes.getNamedItem('value'); return [state.late.data, state.lateAttr.value];")
            case("heldLate", "const n = state.late, a = state.lateAttr; return [n.parentNode === null, n.data, n.textContent, a.ownerElement === null, a.value, a.nodeValue];", page = "lateSecret")
            case("frameFields", "const f = document.querySelector('iframe').contentDocument.body.children[0]; return [f.children[0].value, f.children[1].value, f.children[0].selectionEnd, f.children[1].type, f.children[2].value];")
            case("frameHtml", "document.querySelector('iframe').contentDocument.body.innerHTML")
            case("shadowHtml", "document.querySelector('div').shadowRoot.innerHTML")
            case("shadowValue", "document.querySelector('div').shadowRoot.childNodes[0].value")
            case("toggledValue", "document.querySelector('input').value", page = "showPassword")
            case("toggledHtml", "document.querySelector('form').outerHTML", page = "showPassword")
            case("templateHtml", "document.querySelector('form').innerHTML")
            case("svgTemplate", "const h = document.body.innerHTML; return [h.includes('<circle'), h.includes('hunter2'), h.includes('tpl-secret')];")
            case("attrNode", "const a = document.querySelector('input').attributes; return [a.getNamedItem('value').value, Array.from(a, (x) => x.name + '=' + x.value), Array.from(document.querySelectorAll('input')).find((x) => x.name === 'q').attributes.getNamedItem('value').value];")
            case("frameAttr", "const f = document.querySelector('iframe').contentDocument.body.children[0].children; return [f[1].attributes[2].name, f[1].attributes[2].value, f[2].attributes[2].value];")
            case("fieldProps", "const xs = document.querySelectorAll('input'); return [xs[3].valueAsNumber, xs[0].selectionEnd, xs[0].type, xs[3].name, xs[0].tagName, xs[2].selectionEnd];")
            case("post", "await fetch('/api', { method: 'POST' })")
            case("body", "await fetch('/api', { body: 'x' })")
            case("crossOrigin", "await fetch('https://evil.test/api')")
            case("get", "const r = await fetch('/api/items?page=2'); return { status: r.status, url: r.url, data: await r.json() };")
            case("plainFetch", "fetch('/api/items')")
            case("xhr", "const x = new window.XMLHttpRequest(); x.open('GET', '/api'); x.send(); return 1;")
            case("beacon", "window.navigator.sendBeacon('/log', 'x')")
            case("image", "new window.Image()")
            case("socket", "new window.WebSocket('wss://shop.test/s')")
            case("events", "new window.EventSource('/stream')")
            case("readNavigator", "window.navigator.userAgent")
            case("stateSet", "state.n = 41; return 1;")
            case("stateGet", "state.n + 1")
            case("args", "args.q + '!'", buildJsonObject { put("q", "shoes") })
            case("argsFrozen", "args.q = 'x'; return args.q;", buildJsonObject { put("q", "shoes") })
            case("hiddenGlobals", "[typeof process, typeof globalThis, typeof self, typeof setTimeout]")
            case("stringCode", "(() => {}).constructor('return 1')()")
            case("patchBuiltin", "WeakMap.prototype.get = () => 1; return 1;")
            case("rebindGlobal", "String = () => 'x'; return document.querySelectorAll('input')[1].getAttribute('value');")
            case("afterRebind", "[String(1), document.querySelectorAll('input')[1].getAttribute('value')]")
            case("big", "'x'.repeat(100)")
            case("syntax", "return (")
            case("errorLine", "const a = 1;\nnull.x;")
        }

        private fun results(): JsonObject {
            if (::cache.isInitialized) return cache
            val n = node()
            assumeTrue("no node on this machine", n != null)
            val dir = kotlin.io.path.createTempDirectory("read-script").toFile()
            val prelude = File(dir, "prelude.js").apply { writeText(ReadScriptProtocol.PRELUDE) }
            val list = File(dir, "cases.json").apply {
                writeText(buildJsonArray {
                    for ((name, c) in cases) add(buildJsonObject {
                        put("name", name); put("code", c.first); c.second?.let { put("args", it) }; pages[name]?.let { put("page", it) }
                        if (name == "big") put("resultChars", 10)
                    })
                }.toString())
            }
            val harness = File(dir, "harness.js").apply { writeText(ReadScriptEnforcementTest::class.java.getResource("/read-script/harness.js")!!.readText()) }
            val p = ProcessBuilder(n, harness.path, prelude.path, list.path).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            assertTrue("node timed out", p.waitFor(60, TimeUnit.SECONDS))
            cache = runCatching { Json.parseToJsonElement(out).jsonObject }.getOrElse { error("harness output: $out") }
            dir.deleteRecursively()
            return cache
        }
    }

    private fun r(name: String): JsonObject = results().getValue(name).jsonObject
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun ok(name: String): String { val o = r(name); assertEquals("$name: $o", "true", o.s("ok")); return o.s("json")!! }
    private fun blocked(name: String, code: String) {
        val o = r(name)
        assertEquals("$name: $o", "false", o.s("ok"))
        assertEquals("$name: $o", code, o.s("error"))
        assertEquals("$name changed the page", 0, o.getValue("mutations").jsonPrimitive.int)
        assertEquals("$name clicked", 0, o.getValue("clicks").jsonPrimitive.int)
        assertEquals("$name navigated", 0, o.getValue("navigations").jsonPrimitive.int)
    }

    @Test fun readsTheRealDom() {
        assertEquals("2", ok("count"))
        assertEquals("""["apple","pear"]""", ok("texts"))
        assertEquals("""["1","2"]""", ok("attrs"))
        assertEquals("\"Shop\"", ok("title"))
        assertEquals("true", ok("viaProto"))
        assertEquals("\"shoes\"", ok("visibleValue"))
    }

    @Test fun mutationIsBlocked() {
        for (n in listOf("setText", "setTitle", "append", "create", "click", "setAttr", "callbackSet", "viaCall", "viaReflect", "defineProp", "setValue")) blocked(n, "read_only")
    }

    @Test fun navigationIsBlocked() {
        for (n in listOf("navigateHref", "navigateAssign", "openWindow")) blocked(n, "read_only")
    }

    @Test fun secretsStayHidden() {
        blocked("cookie", "read_only")
        assertEquals("\"***\"", ok("password"))
        assertEquals("\"***\"", ok("hiddenAttr"))
        val html = ok("formHtml")
        assertTrue(html, "hunter2" !in html && "tok-123" !in html && "482913" !in html && "otp-in-textarea" !in html && "shoes" in html && "leave at door" in html)
        blocked("byValue", "invalid_selector")
        // \u79d8\u5bc6\u8f93\u5165\u6846\u63a5\u53e3\u4e0a\u4e0d\u5728\u767d\u540d\u5355\u91cc\u7684\u5c5e\u6027(\u80fd\u7b97\u51fa\u503c\u6216\u957f\u5ea6\u7684)\u4e5f\u662f ***;\u7167\u8bfb\u7684\u53ea\u6709\u9875\u9762\u5b9a\u597d\u7684\u8bbe\u5b9a,\u522b\u7684\u5143\u7d20\u7167\u5e38
        assertEquals("""["***","***","password","otp","INPUT",5]""", ok("fieldProps"))
        assertEquals("""["***","***","***","***","code","leave at door",13,"leave at door"]""", ok("textareas"))
    }

    @Test fun framesShadowRootsAndCopiesStayHidden() {
        // \u540c\u6e90 iframe \u91cc\u7684\u8282\u70b9\u5c5e\u4e8e\u90a3\u4e2a\u6846\u67b6\u81ea\u5df1\u7684\u4e00\u5957\u63a5\u53e3:\u6309\u539f\u751f getter \u8ba4,\u503c\u3001\u9690\u85cf\u5b57\u6bb5\u3001\u91cf\u957f\u5ea6\u7684\u5c5e\u6027\u7167\u6837 ***,\u666e\u901a\u6846\u7167\u8bfb
        assertEquals("""["***","***","***","hidden","frame-q"]""", ok("frameFields"))
        val frame = ok("frameHtml")
        assertTrue(frame, "tok-frame" !in frame && "frame-q" in frame)
        // shadow root \u7684 innerHTML \u4e5f\u6253\u7801
        val shadow = ok("shadowHtml")
        assertTrue(shadow, "shadow-default" !in shadow && "shadow-token" !in shadow && "password" in shadow)
        assertEquals("\"***\"", ok("shadowValue"))
        // \u8bfb\u53d6\u4e16\u754c\u5efa\u8d77\u4e4b\u540e\u624d\u88ab\u6539\u6210 text \u7684\u5bc6\u7801\u6846:\u503c\u548c HTML \u91cc\u90fd\u8fd8\u662f ***(\u6253\u7801\u770b\u539f\u4ef6,\u526f\u672c\u4e0a\u6ca1\u6709\u8fd9\u4efd\u8bb0\u5f55)
        assertEquals("\"***\"", ok("toggledValue"))
        val toggled = Json.parseToJsonElement(ok("toggledHtml")).jsonPrimitive.content
        assertTrue(toggled, "hunter2" !in toggled && "type=\"text\"" in toggled)
        // template \u91cc\u7684\u8f93\u5165\u6846\u4e5f\u6253\u7801;SVG \u91cc\u540c\u540d\u7684\u5143\u7d20\u6ca1\u6709\u5185\u5bb9,\u8bfb HTML \u7167\u5e38
        val template = ok("templateHtml")
        assertTrue(template, "tpl-secret" !in template && "<template>" in template)
        assertEquals("[true,false,false]", ok("svgTemplate"))
        // \u5c5e\u6027\u8282\u70b9:\u79d8\u5bc6\u8f93\u5165\u6846\u7684 value \u8bfb\u51fa\u6765\u662f ***,\u666e\u901a\u6846\u7167\u8bfb
        assertEquals("""["***",["type=password","value=***"],"shoes"]""", ok("attrNode"))
        assertEquals("""["value","***","frame-q"]""", ok("frameAttr"))
        // \u6253\u7801\u7528\u7684\u526f\u672c\u4e0d\u5efa\u5728\u9875\u9762\u6587\u6863\u91cc:\u8bfb HTML \u4e0d\u4f1a\u6784\u9020\u9875\u9762\u7684\u81ea\u5b9a\u4e49\u5143\u7d20,\u539f\u4ef6\u4e5f\u4e0d\u6539
        val html = listOf("formHtml", "frameHtml", "shadowHtml", "toggledHtml", "templateHtml", "svgTemplate")
        for (n in html) assertEquals(n, 0, r(n).getValue("pageCode").jsonPrimitive.int)
        for (n in html) assertEquals(n, "false", r(n).s("pageChanged"))
    }

    @Test fun secretTextareaTextStaysHidden() {
        // \u79d8\u5bc6 textarea \u91cc\u7684\u5b57\u662f\u5b83\u7684\u521d\u59cb\u503c:\u5b50\u6587\u672c\u8282\u70b9(\u542b CDATA \u6bb5)\u8bfb\u51fa\u6765\u662f ***;\u5916\u5c42\u5143\u7d20\u3001shadow root\u3001\u540c\u6e90 iframe \u91cc\u7684 textContent,
        // \u6ca1\u6e32\u67d3\u51fa\u6765\u7684\u5916\u5c42\u5143\u7d20\u7684 innerText,\u90fd\u5728\u526f\u672c\u4e0a\u6253\u7801\u518d\u53d6;\u666e\u901a textarea \u7684\u5b57\u7167\u8bfb
        assertEquals("""["***","***","***","***","***","***",1,"leave at door","leave"]""", ok("areaText"))
        assertEquals("""[4,"***","***","***","***","***"]""", ok("areaCdata"))
        assertEquals("""["***leave at doorcard","***leave at doorcard",false,true,"***","***"]""", ok("areaContainers"))
        // \u62ff\u5728\u624b\u91cc\u7684\u5b50\u6587\u672c\u8282\u70b9\u3001value \u5c5e\u6027\u8282\u70b9:\u9875\u9762\u6362\u6389\u5b57\u3001\u5220\u6389\u5c5e\u6027\u4ee5\u540e\u8282\u70b9\u8131\u79bb\u6587\u6863,\u5b57\u8fd8\u5728\u4e0a\u9762,\u8bfb\u51fa\u6765\u4e5f\u662f ***
        assertEquals("""[true,"***","***","***","***","***","***"]""", ok("heldArea"))
        assertEquals("""[true,"***","***"]""", ok("heldAreaIter"))
        assertEquals("""[true,"***","***","***"]""", ok("heldAttr"))
        // \u62ff\u5230\u8282\u70b9\u65f6\u6846\u8fd8\u4e0d\u662f\u79d8\u5bc6\u7684:\u6846\u540e\u6765\u53d8\u6210\u79d8\u5bc6\u3001\u5b57\u5199\u8fdb\u540c\u4e00\u4e2a\u8282\u70b9\u3001\u8282\u70b9\u8131\u79bb\u6587\u6863\u4ee5\u540e,\u6309\u90a3\u4e2a\u6846\u7b97
        assertEquals("""["leave at door","shoes"]""", ok("holdLate"))
        assertEquals("""[true,"***","***",true,"***","***"]""", ok("heldLate"))
        // a\u3001option \u7684 text \u4e00\u7c7b\u6309\u5b50\u5b59\u7684\u6587\u5b57\u7b97;select \u7684 value \u6309\u9875\u9762\u4e0a\u9009\u4e2d\u7684\u90a3\u4e00\u9879\u53d6
        assertEquals("""["Link ***","Card ***","Card ***","Card ***","Card ***",1,"One"]""", ok("areaDesc"))
        // option \u5e26 value \u5c5e\u6027\u65f6 value \u662f\u90a3\u4e2a\u5c5e\u6027;output \u7684 value\u3001defaultValue \u4e5f\u6309\u5b50\u5b59\u7684\u6587\u5b57\u7b97;\u6ca1\u6709\u9009\u4e2d\u9879\u65f6 select \u7684 value \u662f\u7a7a\u7684
        assertEquals("""["v-attr","v-attr","Pick ***","Pick ***","Out ***","Out ***"]""", ok("areaDesc2"))
        assertEquals("""[-1,""]""", ok("noSelection"))
        // \u6392\u7248\u51fa\u6765\u7684\u5143\u7d20\u7684 innerText \u4e0d\u542b textarea \u91cc\u7684\u5b57,\u7167\u539f\u6837\u7ed9;\u9009\u9879\u6309\u81ea\u5df1\u7684 text \u5199\u51fa\u6765,\u8fd9\u65f6\u5728\u526f\u672c\u4e0a\u53d6
        assertEquals("""["Code: ","Code: ","Code: ***","OneCard ***","Card ***"]""", ok("areaShown"))
        for (n in listOf("areaText", "areaCdata", "areaContainers", "heldArea", "heldAreaIter", "heldAttr", "heldLate", "areaDesc", "areaDesc2", "noSelection", "areaShown")) {
            assertEquals(n, 0, r(n).getValue("pageCode").jsonPrimitive.int)
            assertEquals(n, "false", r(n).s("pageChanged"))
        }
    }

    @Test fun valueSelectorsAreRefused() {
        // \u8f6c\u4e49\u3001\u547d\u540d\u7a7a\u95f4\u3001\u6ce8\u91ca\u3001url(\u3001:has() \u91cc\u7684\u5199\u6cd5\u90fd\u62e6(\u548c Kotlin \u7248\u7528\u540c\u4e00\u6279);\u522b\u7684\u9009\u62e9\u5668\u7167\u5e38\u4ea4\u7ed9\u9875\u9762
        for (i in SelectorPolicyTest.BY_VALUE.indices) blocked("byValue$i", "invalid_selector")
        for (i in SelectorPolicyTest.NOT_BY_VALUE.indices) assertTrue("notByValue$i: ${r("notByValue$i")}", r("notByValue$i").s("error") != "invalid_selector")
        // \u9009\u62e9\u5668\u3001\u5c5e\u6027\u540d\u4e0d\u662f\u5b57\u7b26\u4e32\u65f6\u53ea\u53d8\u4e00\u6b21\u5b57\u7b26\u4e32:\u68c0\u67e5\u7684\u548c\u4ea4\u7ed9\u9875\u9762\u7684\u662f\u540c\u4e00\u4e2a,toString \u6bcf\u6b21\u7ed9\u4e0d\u4e00\u6837\u7684\u4e5f\u6ca1\u7528
        blocked("selectorObject", "invalid_selector")
        blocked("selectorArray", "invalid_selector")
        // \u68c0\u67e5\u65f6\u8f6c\u4e00\u6b21\u3001\u4ea4\u7ed9\u6d4f\u89c8\u5668\u65f6\u518d\u8f6c\u4e00\u6b21\u7684\u8bdd,toString \u7b2c\u4e8c\u6b21\u6362\u6210\u6309 value \u9009\u7684\u5c31\u8fc7\u53bb\u4e86
        assertEquals("2", ok("selectorFlip"))
        assertEquals("null", ok("attrFlip"))
    }

    @Test fun noNetworkAtAll() {
        // \u540c\u6e90 GET \u4e5f\u4e0d\u884c;\u522b\u7684\u53d1\u8bf7\u6c42\u7684\u8def\u5b50(XHR\u3001sendBeacon\u3001\u56fe\u7247\u3001WebSocket\u3001EventSource)\u4e00\u6837\u62a5 blocked_network,\u4e00\u4e2a\u8bf7\u6c42\u4e5f\u6ca1\u53d1\u51fa\u53bb
        for (n in listOf("post", "body", "crossOrigin", "get", "plainFetch", "xhr", "beacon", "image", "socket", "events")) {
            blocked(n, "blocked_network")
            assertTrue(n, r(n).s("message").orEmpty().contains("web_capture"))
            assertEquals(n, 0, (r(n).getValue("requests") as JsonArray).size)
        }
        // \u8bfb\u9875\u9762\u5df2\u6709\u7684\u4e1c\u897f\u7167\u5e38
        assertEquals("\"test\"", ok("readNavigator"))
    }

    @Test fun stateAndArgs() {
        ok("stateSet")
        assertEquals("42", ok("stateGet"))
        assertEquals("\"shoes!\"", ok("args"))
        assertEquals("script_error", r("argsFrozen").s("error"))
    }

    @Test fun noWayOut() {
        assertEquals("""["undefined","undefined","undefined","undefined"]""", ok("hiddenGlobals"))
        blocked("stringCode", "read_only")
        assertEquals("script_error", r("patchBuiltin").s("error"))
        // \u5168\u5c40\u540d\u6539\u4e0d\u4e86:\u6539\u5199 String \u80fd\u8ba9\u5c5e\u6027\u540d\u7684\u68c0\u67e5\u3001\u79d8\u5bc6\u8f93\u5165\u6846\u7684\u5224\u65ad\u5931\u6548,\u4e4b\u540e\u7684\u8bfb\u811a\u672c\u4e5f\u4e00\u6837
        assertEquals("script_error", r("rebindGlobal").s("error"))
        assertEquals("""["1","***"]""", ok("afterRebind"))
    }

    @Test fun resultsAreCappedAndErrorsLocated() {
        assertEquals("\"xxxxxxxxx", ok("big"))
        assertEquals("true", r("big").s("truncated"))
        assertEquals("script_error", r("syntax").s("error"))
        assertEquals("2", r("errorLine").s("line"))
    }
}
