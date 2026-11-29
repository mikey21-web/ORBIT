package com.orbit.assistant.cap.web

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import android.os.SystemClock
import android.view.WindowManager
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.cap.web.cdp.CdpDiscovery
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.CdpStream
import com.orbit.assistant.core.cap.web.cdp.CdpTransport
import com.orbit.assistant.core.cap.web.cdp.evaluate
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.cap.web.CapturedResponse
import com.orbit.assistant.core.cap.web.WaitKind
import com.orbit.assistant.cap.web.cdp.NetworkTracker
import com.orbit.assistant.cap.web.cdp.WebDevtools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.util.UUID
import kotlin.coroutines.resume
import com.orbit.assistant.cap.phone.PhoneServices

/**
 * \u771f\u673a\u6d4b\u8bd5:\u7f51\u9875\u6807\u7b7e\u7ecf DevTools \u8bb0\u7f51\u7edc\u3001\u52a8\u4f5c\u540e\u7b49\u7f51\u7edc\u7a7a\u95f2\u3001\u53d6 fetch \u7684 JSON \u6b63\u6587\u3001web_wait_for \u7684\u5404\u79cd\u6761\u4ef6\u3002
 * \u9875\u9762\u548c\u63a5\u53e3\u90fd\u7531\u6d4b\u8bd5\u7ecf WebViewAssetLoader \u7684\u8def\u5f84\u5904\u7406\u5668\u7ed9\u51fa(https \u7684\u672c\u5730\u5047\u57df\u540d,\u4e0d\u8d70\u771f\u7f51\u7edc,\u4e5f\u4e0d\u53d7\u660e\u6587 HTTP \u9650\u5236);
 * DevTools \u4f1a\u8bdd\u7531\u6d4b\u8bd5\u81ea\u5df1\u8fde\u672c\u8fdb\u7a0b\u7684\u8c03\u8bd5\u5957\u63a5\u5b57\u5efa\u597d,\u4ea4\u7ed9 [devtools.provider]\u3002
 */
@RunWith(AndroidJUnit4::class)
class NetworkCaptureDeviceTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    /** \u672c\u6d4b\u8bd5\u81ea\u5df1\u7684\u4e00\u4efd:\u6362\u4f1a\u8bdd\u6765\u6e90\u3001\u8fde\u6cd5\u90fd\u4e0d\u5f71\u54cd\u522b\u7684\u6d4b\u8bd5\u3002 */
    private val devtools = WebDevtools(PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext).hub::openDevtoolsSocket)
    private lateinit var host: WebHost
    private lateinit var tab: WebTab
    private lateinit var screen: WebScreen
    private var session: CdpSession? = null

    private val socketName = "webview_devtools_remote_${Process.myPid()}"
    private val transport = CdpTransport { name -> LocalStream(name) }

    @Before
    fun setUp() {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        instr.runOnMainSync {
            WebView.setWebContentsDebuggingEnabled(true)
            host = WebHost(ctx, bounds.width(), bounds.height(), ctx.resources.displayMetrics.densityDpi)
            val loader = WebViewAssetLoader.Builder().addPathHandler("/net/", WebViewAssetLoader.PathHandler { serve(it) }).build()
            tab = WebTab(ctx, "t1", "task-1", listOf(loader), devtools = devtools)
            host.attach(tab)
        }
        runBlocking { assertTrue(tab.load("https://appassets.androidplatform.net/net/page.html")) }
        session = runBlocking { connect() }
        devtools.provider = { if (it === tab) session else null }
        screen = WebScreen({ tab }, host, SystemClock::uptimeMillis)
    }

    @After
    fun tearDown() {
        NetworkTracker.release(tab)
        session?.close()
        instr.runOnMainSync {
            tab.destroy()
            host.close()
        }
    }

    @Test
    fun tapWaitsForFetchAndCapturesJson() = runBlocking<Unit> {
        val s = screen.snapshot()
        val load = s.elements.first { it.resourceId == "#load" }
        val r = screen.tapRef(load.ref, s.snapshotId)
        assertTrue("$r", r is ActionResult.Ok)
        assertEquals(true, (r as ActionResult.Ok).settled)
        // \u81ea\u52a8\u7b49\u5f85\u7b49\u5230\u4e86\u63a5\u53e3\u8fd4\u56de\u3001\u9875\u9762\u5199\u5b8c
        assertEquals("\"n=42\"", js("document.getElementById('out').textContent"))

        val list = screen.captures("data.json", null, sinceLastAction = true)
        assertEquals(1, list.size)
        val c = list.single()
        assertEquals(CapturedResponse.State.DONE, c.state)
        assertEquals(200, c.status)
        assertEquals("application/json", c.mime)
        val got = screen.capture(c.id)
        assertNotNull(got)
        assertEquals(DATA, got!!.body)
    }

    @Test
    fun hangingRequestHitsTheCap() = runBlocking<Unit> {
        val s = screen.snapshot()
        val t0 = SystemClock.uptimeMillis()
        val r = screen.tapRef(s.elements.first { it.resourceId == "#hang" }.ref, s.snapshotId) as ActionResult.Ok
        val took = SystemClock.uptimeMillis() - t0
        assertEquals(false, r.settled)
        assertTrue("took $took", took < 9_000)
        assertTrue(screen.captures("hang", null, false).any { it.state == CapturedResponse.State.PENDING })
    }

    @Test
    fun waitConditions() = runBlocking<Unit> {
        assertTrue(screen.waitFor(WaitKind.NETWORK_IDLE, null, 3_000).met)
        assertTrue(screen.waitFor(WaitKind.URL_CONTAINS, "page.html", 1_000).met)
        js("setTimeout(function(){document.getElementById('out').textContent='later'}, 700)")
        val w = screen.waitFor(WaitKind.TEXT_PRESENT, "later", 5_000)
        assertTrue(w.met)
        assertTrue("${w.waitedMs}", w.waitedMs >= 500)
        assertFalse(screen.waitFor(WaitKind.TEXT_ABSENT, "later", 800).met)
    }

    @Test
    fun withoutSessionBehavesAsBefore() = runBlocking<Unit> {
        devtools.provider = { null }
        val s = screen.snapshot()
        val r = screen.tapRef(s.elements.first { it.resourceId == "#load" }.ref, s.snapshotId) as ActionResult.Ok
        assertEquals(null, r.settled)
        assertTrue(runCatching { screen.captures(null, null, false) }.exceptionOrNull() is com.orbit.assistant.core.cap.web.DevtoolsUnavailable)
    }

    // ---------- \u8fde\u63a5 ----------

    /** \u672c\u8fdb\u7a0b\u8c03\u8bd5\u5957\u63a5\u5b57\u4e0a\u627e\u5230\u8fd9\u4e2a\u6807\u7b7e\u7684\u9875\u9762:\u5148\u5728\u9875\u9762\u91cc\u5199\u4e2a\u8bb0\u53f7,\u518d\u9010\u4e2a\u76ee\u6807\u8bfb\u56de\u6765\u5bf9\u3002 */
    private suspend fun connect(): CdpSession {
        val mark = UUID.randomUUID().toString()
        js("window.__netTestMark='$mark'")
        val targets = CdpDiscovery.list(transport, socketName).filter { it.type == "page" && it.webSocketDebuggerUrl != null }
        for (t in targets) {
            val s = CdpSession.connect(transport, socketName, CdpDiscovery.webSocketPath(t.webSocketDebuggerUrl!!))
            val v = runCatching { (s.evaluate("window.__netTestMark", timeoutMs = 3_000)["value"] as? JsonPrimitive)?.content }.getOrNull()
            if (v == mark) return s
            s.close()
        }
        error("no DevTools target for the tab among ${targets.map { it.url }}")
    }

    private class LocalStream(name: String) : CdpStream {
        private val sock = LocalSocket().apply { connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT)) }
        override val input = sock.inputStream
        override val output = sock.outputStream
        override fun close() {
            runCatching { sock.shutdownInput() }
            sock.close()
        }
    }

    private suspend fun js(script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    private fun serve(path: String): WebResourceResponse {
        val (type, body) = when (path.substringBefore('?')) {
            "page.html" -> "text/html" to PAGE
            "data.json" -> {
                Thread.sleep(800)
                "application/json" to DATA
            }
            "hang" -> {
                Thread.sleep(8_000)
                "text/plain" to "late"
            }
            else -> "text/plain" to "not found"
        }
        return WebResourceResponse(type, "utf-8", ByteArrayInputStream(body.toByteArray()))
    }

    private companion object {
        const val DATA = """{"ok":true,"n":42}"""
        val PAGE = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width"><title>net</title></head><body>
            <button id="load" onclick="fetch('/net/data.json').then(function(r){return r.json()}).then(function(j){document.getElementById('out').textContent='n='+j.n})">\u52a0\u8f7d\u6570\u636e</button>
            <button id="hang" onclick="fetch('/net/hang')">\u4e00\u76f4\u7b49</button>
            <p id="out">\u7a7a</p>
            </body></html>
        """.trimIndent()
    }
}
