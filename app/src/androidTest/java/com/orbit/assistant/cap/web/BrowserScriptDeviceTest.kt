package com.orbit.assistant.cap.web

import com.orbit.assistant.runAction
import com.orbit.assistant.core.safety.guard.OperationGuards
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import android.os.SystemClock
import android.view.WindowManager
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.action.Origin
import com.orbit.assistant.core.action.execution
import com.orbit.assistant.core.cap.web.cdp.CdpDiscovery
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.CdpStream
import com.orbit.assistant.core.cap.web.cdp.CdpTransport
import com.orbit.assistant.core.cap.web.cdp.evaluate
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.cap.web.SCRIPT_MAX_ACTIONS
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.cap.web.cdp.WebDevtools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.UUID
import kotlin.coroutines.resume
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.cap.phone.PhoneServices

/**
 * \u771f\u673a\u6d4b\u8bd5:web_script \u7684\u6574\u6761\u8def\u5f84\u3002\u5206\u53d1\u5668 → \u7aef\u53e3 → \u9694\u79bb\u4e16\u754c\u91cc\u7684\u811a\u672c → \u7ed1\u5b9a → \u5b50\u6b65(\u771f\u5b9e\u5b88\u536b\u3001\u5173\u5361\u3001\u8bb0\u5f55)→ \u771f\u5b9e\u70b9\u51fb\u4e0e\u8f93\u5165\u3002
 * DevTools \u4f1a\u8bdd\u5728\u6d4b\u8bd5\u91cc\u81ea\u5df1\u8fde(\u672c\u8fdb\u7a0b\u7684\u8c03\u8bd5\u5957\u63a5\u5b57,\u6309\u8bb0\u53f7\u627e\u5230\u8fd9\u4e2a\u6807\u7b7e\u7684\u9875\u9762);\u4ea7\u54c1\u91cc\u7531\u4f1a\u8bdd\u7ba1\u7406\u63d0\u4f9b\u3002
 */
@RunWith(AndroidJUnit4::class)
class BrowserScriptDeviceTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    /** \u672c\u6d4b\u8bd5\u81ea\u5df1\u7684\u4e00\u4efd:\u6362\u4f1a\u8bdd\u6765\u6e90\u3001\u8fde\u6cd5\u90fd\u4e0d\u5f71\u54cd\u522b\u7684\u6d4b\u8bd5\u3002 */
    private val devtools = WebDevtools(PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext).hub::openDevtoolsSocket)
    private lateinit var host: WebHost
    private lateinit var pool: WebTabPool
    private lateinit var screen: WebScreen
    private lateinit var tools: ToolDispatcher
    private val sessions = mutableMapOf<String, CdpSession>()
    private val events: MutableList<RunEvent> = Collections.synchronizedList(mutableListOf())
    private val sink = object : RunSink { override fun event(e: RunEvent) { events += e } }
    private var n = 0

    private val transport = CdpTransport { name ->
        val s = LocalSocket().apply { connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT)) }
        object : CdpStream {
            override val input = s.inputStream
            override val output = s.outputStream
            override fun close() = s.close()
        }
    }
    private val endpoint = "webview_devtools_remote_${Process.myPid()}"

    @Before
    fun setUp() {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        instr.runOnMainSync {
            WebView.setWebContentsDebuggingEnabled(true)
            host = WebHost(ctx, bounds.width(), bounds.height(), ctx.resources.displayMetrics.densityDpi)
            val loader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(instr.context)).build()
            pool = WebTabPool(ctx, host, devtools = devtools, assetLoaders = listOf(loader))
        }
        devtools.provider = { tab -> synchronized(sessions) { sessions[tab.id] } ?: runBlocking { connect(tab) } }
        screen = WebScreen(pool, TASK, host, SystemClock::uptimeMillis)
        tools = toolDispatcher(screen, web = screen)
        runBlocking {
            val r = tools.runAction(Part.ToolCall("nav", "web_navigate", """{"url":"https://appassets.androidplatform.net/assets/web-fixtures/script.html"}""")).content
            assertEquals(r.toString(), JsonPrimitive(true), r["ok"])
        }
    }

    @After
    fun tearDown() {
        synchronized(sessions) { sessions.values.forEach { it.close() }; sessions.clear() }
        instr.runOnMainSync {
            pool.close()
            host.close()
        }
    }

    /** \u6253\u8bb0\u53f7,\u9010\u4e2a\u9875\u9762\u76ee\u6807\u6c42\u503c\u627e\u5230\u8fd9\u4e2a\u6807\u7b7e\u3002 */
    private suspend fun connect(tab: WebTab): CdpSession? {
        val mark = UUID.randomUUID().toString()
        js(tab, "window.__testMark='$mark'")
        for (t in CdpDiscovery.list(transport, endpoint).filter { it.type == "page" }) {
            val url = t.webSocketDebuggerUrl ?: continue
            val s = CdpSession.connect(transport, endpoint, CdpDiscovery.webSocketPath(url))
            val v = runCatching { s.evaluate("window.__testMark", timeoutMs = 3000)["value"]?.jsonPrimitive?.content }.getOrNull()
            if (v == mark) return s.also { synchronized(sessions) { sessions[tab.id] = it } }
            s.close()
        }
        return null
    }

    private suspend fun js(tab: WebTab, script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    private suspend fun page(script: String) = js(pool.current(TASK)!!, script)

    private suspend fun script(code: String, timeoutMs: Int? = null): JsonObject {
        val id = "s${++n}"
        // \u548c\u5faa\u73af\u91cc\u4e00\u6837\u7ecf\u6267\u884c\u5165\u53e3:\u811a\u672c\u91cc\u7684\u6bcf\u4e2a\u52a8\u4f5c\u4f5c\u4e3a Script \u6765\u6e90\u9010\u4e2a\u8fc7\u5b88\u536b\u3001\u5173\u5361\u3001\u5224\u5b9a\u5e76\u8bb0\u5f55
        val executor = ActionExecutor(tools, OperationGuards(), ConfirmationGate(), gate = {}, recorder = ActionRecorder(sink))
        val extra = timeoutMs?.let { ""","timeoutMs":$it""" }.orEmpty()
        return executor.run(Part.ToolCall(id, "web_script", """{"code":${JsonPrimitive(code)}$extra}"""), Origin.Model(n)).execution().content
    }

    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    @Test
    fun readsListWithQuery() = runBlocking<Unit> {
        val r = script("""
            const list = await orbit.queryAll('li.item', { fields: ['text', 'box'] });
            const count = await orbit.query('li.item', { fields: ['count'] });
            const first = await orbit.query('li.item');
            const status = await orbit.text('#status');
            const none = await orbit.query('#nothing-here');
            return { texts: list.items.map((i) => i.text), total: list.total, count, first: first.text, status, none, visible: list.items[0].box.visible };
        """.trimIndent())
        assertEquals(r.toString(), "true", r.s("ok"))
        val v = Json.parseToJsonElement(r.result()).jsonObject
        assertEquals(5, v["texts"]!!.jsonArray.size)
        assertEquals("\u82f9\u679c 3 \u5143", v["texts"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("5", v.s("total")); assertEquals("5", v.s("count")); assertEquals("\u82f9\u679c 3 \u5143", v.s("first"))
        assertEquals("clicks=0", v.s("status")); assertEquals("null", v["none"].toString()); assertEquals("true", v.s("visible"))
        // \u9875\u9762\u770b\u4e0d\u5230 orbit\u3001\u7ed1\u5b9a\u548c\u811a\u672c\u7684\u4e1c\u897f
        assertEquals("\"undefined undefined undefined\"", page("typeof window.orbit + ' ' + typeof window.__orbit + ' ' + typeof window.__orbitRun"))
    }

    @Test
    fun secretFieldValuesReadAsMask() = runBlocking<Unit> {
        val r = script("""
            const q = (s) => orbit.query(s, { fields: ['value', 'attrs'] });
            return { pw: await q('#pw'), otp: await q('#otp'), tok: await q('#tok'), name: await q('#name'), form: await orbit.text('#f') };
        """.trimIndent())
        val v = Json.parseToJsonElement(r.result()).jsonObject
        for (k in listOf("pw", "otp", "tok")) assertEquals(k, "***", v[k]!!.jsonObject.s("value"))
        assertEquals("***", v["tok"]!!.jsonObject["attrs"]!!.jsonObject.s("value"))
        assertTrue(r.s("result"), "hunter2" !in r.s("result") && "654321" !in r.s("result") && "csrf-123" !in r.s("result"))
        // \u6309 value \u5c5e\u6027\u9009\u5143\u7d20(\u4e00\u4f4d\u4e00\u4f4d\u731c)\u4e0d\u884c
        val guess = script("return await orbit.query('input[value^=\"c\"]', { fields: ['count'] })")
        assertEquals(guess.toString(), "script_error", guess.s("error"))
        assertTrue(guess.s("message"), guess.s("message").startsWith("Error: invalid_selector"))
    }

    @Test
    fun pageGlobalsAreUnreachableAndHostileScriptsChangeNothing() = runBlocking<Unit> {
        // \u6a21\u578b\u4ee3\u7801\u624b\u91cc\u6ca1\u6709\u9875\u9762\u5bf9\u8c61:\u6d4f\u89c8\u5668\u5168\u5c40\u4e00\u6982\u662f undefined;\u80fd\u62ff\u5230\u5168\u5c40\u5bf9\u8c61\u7684\u8def\u90fd\u5c01\u4e86
        val r = script("""
            const types = {};
            types.document = typeof document; types.window = typeof window; types.self = typeof self; types.globalThis = typeof globalThis;
            types.location = typeof location; types.history = typeof history; types.navigator = typeof navigator; types.fetch = typeof fetch;
            types.XMLHttpRequest = typeof XMLHttpRequest; types.WebSocket = typeof WebSocket; types.localStorage = typeof localStorage;
            types.open = typeof open; types.postMessage = typeof postMessage; types.setTimeout = typeof setTimeout; types.HTMLElement = typeof HTMLElement;
            types.Element = typeof Element; types.CSSStyleSheet = typeof CSSStyleSheet; types.Image = typeof Image; types.FormData = typeof FormData;
            types.console = typeof console; types.frames = typeof frames; types.top = typeof top; types.getComputedStyle = typeof getComputedStyle;
            types.pageSecret = typeof pageSecret; types.thisValue = typeof this;
            const escape = {};
            const tryIt = (k, f) => { try { const v = f(); escape[k] = typeof v === 'object' || typeof v === 'function' ? 'got ' + typeof v : 'ran'; } catch (e) { escape[k] = 'blocked'; } };
            tryIt('fnCtor', () => (function () {}).constructor('return this')());
            tryIt('asyncCtor', () => (async function () {}).constructor('return this'));
            tryIt('genCtor', () => (function* () {}).constructor('return this'));
            tryIt('orbitCtor', () => orbit.tap.constructor('return this')());
            tryIt('indirectEval', () => (0, eval)('this'));
            tryIt('stackApi', () => { Error.prepareStackTrace = (e, s) => s; return new Error().stack; });
            tryIt('locationAssign', () => { location.href = '/assets/web-fixtures/host.html'; });
            tryIt('adopted', () => { document.adoptedStyleSheets = []; });
            tryIt('selectIndex', () => { document.getElementById('sel')[0] = null; });
            tryIt('style', () => { document.getElementById('inc').style.color = 'red'; });
            tryIt('click', () => { document.getElementById('inc').click(); });
            return { types, escape };
        """.trimIndent())
        assertEquals(r.toString(), "true", r.s("ok"))
        val v = Json.parseToJsonElement(r.result()).jsonObject
        for ((k, t) in v["types"]!!.jsonObject) assertEquals(k, "undefined", t.jsonPrimitive.content)
        for ((k, e) in v["escape"]!!.jsonObject) assertEquals(k, "blocked", e.jsonPrimitive.content)
        // \u9875\u9762\u539f\u6837
        assertEquals("0", page("window.clicks"))
        assertEquals("\"\"", page("document.getElementById('inc').style.color"))
        assertEquals("2", page("document.getElementById('sel').options.length"))
        assertTrue(page("location.href").contains("script.html"))
        assertEquals("0", page("document.adoptedStyleSheets.length"))
    }

    @Test
    fun dynamicImportIsRefused() = runBlocking<Unit> {
        val r = script("await import('data:text/javascript,window.pwned=1'); return 1")
        assertEquals(r.toString(), "invalid_arguments", r.s("error"))
        assertEquals("null", page("window.pwned === undefined ? null : 1"))
    }

    @Test
    fun tapsTwiceAndTypesThroughOrbitActions() = runBlocking<Unit> {
        val r = script("""
            const find = (s, name) => s.elements.find(e => e.name === name);
            let s = await orbit.snapshot();
            await orbit.tap(find(s, '\u52a0\u4e00'));
            s = await orbit.snapshot();
            await orbit.tap(find(s, '\u52a0\u4e00').ref);
            s = await orbit.snapshot();
            const typed = await orbit.type(find(s, '\u540d\u5b57'), 'Orbit');
            orbit.log('typed', typed.verification);
            return await orbit.text('#status');
        """.trimIndent())
        assertEquals(r.toString(), "true", r.s("ok"))
        assertEquals("\"clicks=2\"", r.result())
        assertEquals("2", page("window.clicks"))
        assertEquals("\"Orbit\"", page("document.getElementById('name').value"))
        assertEquals(listOf("snapshot", "tap", "snapshot", "tap", "snapshot", "type", "text"), r["actions"]!!.jsonArray.map { it.jsonObject.s("op") })
        assertTrue(r["logs"]!!.jsonArray[0].jsonPrimitive.content.startsWith("typed"))
        val recorded = events.filterIsInstance<RunEvent.ToolResult>().filter { it.source == "script" }
        assertEquals(6, recorded.size)
        assertTrue(recorded.all { it.callId!!.startsWith("s1.") })
    }

    @Test
    fun actionLimitStopsAtTwenty() = runBlocking<Unit> {
        val r = script("""
            for (let i = 0; i < 25; i++) {
              const s = await orbit.snapshot();
              await orbit.tap(s.elements.find(e => e.name === '\u52a0\u4e00'));
            }
        """.trimIndent(), timeoutMs = 60_000)
        assertEquals(r.toString(), "limit_exceeded", r.s("error"))
        assertEquals("$SCRIPT_MAX_ACTIONS", page("window.clicks"))
    }

    // \u300c\u63d0\u4ea4\u8ba2\u5355\u300d\u8981\u82b1\u94b1:\u8be2\u95ee\u65f6\u811a\u672c\u91cc\u4e0d\u505a
    @Test
    fun irreversibleTapIsNotRun() = runBlocking<Unit> {
        val r = script("""
            const s = await orbit.snapshot();
            await orbit.tap(s.elements.find(e => e.name === '\u63d0\u4ea4\u8ba2\u5355'));
            return 'after';
        """.trimIndent())
        assertEquals(r.toString(), "confirmation_required", r.s("error"))
        assertEquals("0", page("window.sends"))
    }

    @Test
    fun scriptErrorReportsLine() = runBlocking<Unit> {
        val r = script("const a = 1;\nnull.x;")
        assertEquals(r.toString(), "script_error", r.s("error"))
        assertEquals("2", r.s("line"))
    }

    @Test
    fun busyLoopTimesOutAndPageRecovers() = runBlocking<Unit> {
        val r = script("while (true) {}", timeoutMs = 2000)
        assertEquals(r.toString(), "timeout", r.s("error"))
        assertEquals("42", page("window.pageSecret"))
    }

    /** \u8bfb\u811a\u672c(web_evaluate_js):\u771f\u5b9e DOM \u8bfb\u5f97\u5230,\u6539\u4e0d\u4e86\u3001\u70b9\u4e0d\u4e86\u3001\u53d1\u4e0d\u4e86 POST,\u79d8\u5bc6\u8bfb\u51fa\u6765\u662f ***,state \u8de8\u8c03\u7528\u7559\u7740\u3002 */
    private suspend fun read(code: String): JsonObject =
        tools.runAction(Part.ToolCall("r${++n}", "web_evaluate_js", """{"script":${JsonPrimitive(code)}}""")).content

    private fun JsonObject.result() = s("result").substringAfter('\n').substringBeforeLast('\n')

    @Test
    fun readScriptReadsButCannotChangeThePage() = runBlocking<Unit> {
        val nav = tools.runAction(Part.ToolCall("nav2", "web_navigate", """{"url":"https://appassets.androidplatform.net/assets/web-fixtures/export.html"}""")).content
        assertEquals(nav.toString(), JsonPrimitive(true), nav["ok"])
        val title = read("document.title")
        assertEquals(title.toString(), "new", title.s("state"))
        assertTrue(title.toString(), title.result().contains("\"export\""))
        assertTrue(read("document.querySelector('#pw').value").result().contains("\"***\""))
        assertTrue(read("document.querySelector('[name=csrf]').getAttribute('value')").result().contains("\"***\""))
        val before = page("document.body.innerHTML.length")
        for (code in listOf("document.body.appendChild(document.querySelector('#pw'))", "document.title = 'x'", "document.querySelector('#pw').focus()", "location.href = 'https://example.com/'")) {
            assertEquals(code, "read_only", read(code).s("error"))
        }
        assertEquals(before, page("document.body.innerHTML.length"))
        assertEquals("\"export\"", page("document.title"))
        // \u8bfb\u811a\u672c\u4e0d\u78b0\u7f51\u7edc:\u540c\u6e90 GET \u4e5f\u4e0d\u884c,\u522b\u7684\u53d1\u8bf7\u6c42\u7684\u8def\u5b50\u4e5f\u4e00\u6837
        for (code in listOf("await fetch(location.href)", "await fetch(location.href, { method: 'POST' })", "await fetch('https://example.com/')",
            "window.navigator.sendBeacon(location.href, 'x')", "new window.XMLHttpRequest()", "new window.Image()",
            "new window.WebSocket('wss://example.com/')", "new window.EventSource(location.href)")) {
            val r = read(code)
            assertEquals("$code $r", "blocked_network", r.s("error"))
            assertTrue(r.toString(), r.toString().contains("web_capture"))
        }
        // \u5efa\u5143\u7d20\u3001\u6539 src \u672c\u6765\u5c31\u662f\u6539\u9875\u9762
        assertEquals("read_only", read("document.createElement('img')").s("error"))
        read("state.n = 41; return 1;")
        assertTrue(read("state.n + 1").result().contains("42"))
        // \u300c\u663e\u793a\u5bc6\u7801\u300d\u6539\u6210 text \u4e4b\u540e\u4e5f\u8fd8\u662f\u79d8\u5bc6
        page("revealPassword()")
        assertTrue(read("document.querySelector('#pw').value").result().contains("\"***\""))
    }

    private companion object {
        const val TASK = "task-script"
    }
}
