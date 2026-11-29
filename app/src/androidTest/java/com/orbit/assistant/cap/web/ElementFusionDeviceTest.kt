package com.orbit.assistant.cap.web

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.cap.web.cdp.CdpDiscovery
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.CdpStream
import com.orbit.assistant.core.cap.web.cdp.CdpTransport
import com.orbit.assistant.core.cap.web.cdp.evaluate
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.cap.web.cdp.WebDevtools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import com.orbit.assistant.cap.phone.PhoneServices

/**
 * \u771f\u673a\u6d4b\u8bd5:\u6709 DevTools \u4f1a\u8bdd\u65f6,\u8bfb\u5c4f\u628a\u9875\u9762\u811a\u672c\u7684\u5143\u7d20\u8868\u548c\u65e0\u969c\u788d\u6811\u5408\u8d77\u6765\u3002
 * \u6d4b\u8bd5\u9875(fusion.html)\u6709\u666e\u901a\u6309\u94ae\u3001\u53ea\u6302\u76d1\u542c\u5668\u7684 div\u3001\u5f00\u653e\u4e0e\u5c01\u95ed\u7684 shadow \u6309\u94ae\u3001\u540c\u6e90\u6846\u67b6\u548c\u8de8\u6e90\u6846\u67b6\u91cc\u7684\u6309\u94ae
 * (\u8de8\u6e90\u6846\u67b6\u7528\u7b2c\u4e8c\u4e2a\u8d44\u6e90\u57df\u540d fixtures2.androidplatform.net \u7ed9\u51fa,\u4e0d\u8d70\u7f51\u7edc;\u672c\u673a\u56de\u73af\u660e\u6587 HTTP \u88ab\u7f51\u7edc\u5b89\u5168\u7b56\u7565\u62e6\u7740,\u7528\u4e0d\u4e0a)\u3002
 * DevTools \u4f1a\u8bdd:\u4ea7\u54c1\u7684\u5165\u53e3\u7ed9\u4e0d\u51fa\u65f6,\u6d4b\u8bd5\u81ea\u5df1\u7ecf\u672c\u8fdb\u7a0b\u7684\u62bd\u8c61\u5957\u63a5\u5b57\u8fde\u4e0a(\u627e\u76ee\u6807\u9760\u7ed9\u9875\u9762\u6253\u8bb0\u53f7)\u3002\u8fde\u4e0d\u4e0a\u5c31\u8df3\u8fc7\u3002
 */
@RunWith(Parameterized::class)
class ElementFusionDeviceTest(private val mobile: Boolean) {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    /** \u672c\u6d4b\u8bd5\u81ea\u5df1\u7684\u4e00\u4efd:\u6362\u4f1a\u8bdd\u6765\u6e90\u3001\u8fde\u6cd5\u90fd\u4e0d\u5f71\u54cd\u522b\u7684\u6d4b\u8bd5\u3002 */
    private val devtools = WebDevtools(PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext).hub::openDevtoolsSocket)
    private lateinit var host: WebHost
    private lateinit var tab: WebTab
    private lateinit var screen: WebScreen
    private var session: CdpSession? = null
    private val savedProvider = devtools.provider

    private fun fixture(name: String) = "https://appassets.androidplatform.net/assets/web-fixtures/$name"

    @Before
    fun setUp() {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val dpi = ctx.resources.displayMetrics.densityDpi
        instr.runOnMainSync {
            WebView.setWebContentsDebuggingEnabled(true)
            host = WebHost(ctx, bounds.width(), bounds.height(), dpi)
            val assets = WebViewAssetLoader.AssetsPathHandler(instr.context)
            val main = WebViewAssetLoader.Builder().addPathHandler("/assets/", assets).build()
            val other = WebViewAssetLoader.Builder().setDomain("fixtures2.androidplatform.net").addPathHandler("/assets/", assets).build()
            tab = WebTab(ctx, "t1", "task-1", listOf(main, other), devtools = devtools)
            host.attach(tab)
        }
        screen = WebScreen({ tab }, host, SystemClock::uptimeMillis)
        // \u684c\u9762\u7248(\u4eff\u771f\u5bbd\u89c6\u53e3\u3001Input \u5750\u6807\u53e6\u6709\u500d\u6570)\u4e0e\u624b\u673a\u7248\u5404\u8dd1\u4e00\u904d
        devtools.setSiteMode(SITE, mobile)
        runBlocking {
            assertTrue("load", tab.load(fixture("fusion.html")))
            // \u6d4b\u8bd5\u9875\u81ea\u5df1\u7684\u811a\u672c\u4e2d\u9014\u51fa\u9519\u65f6,\u540e\u9762\u7684\u65ad\u8a00\u4f1a\u8bef\u62a5\u6210\u4ea7\u54c1\u95ee\u9898:\u5148\u786e\u8ba4\u5b83\u8dd1\u5b8c\u4e86
            assertTrue("fixture script did not finish", js("window.__ready === true") == "true")
        }
        if (runBlocking { devtools.awaitSession(tab) } == null && devtools.session(tab) == null) {
            session = runBlocking { connectOwn() }
            devtools.provider = { t -> if (t === tab) session else savedProvider(t) }
        }
        assumeTrue("no DevTools session for the tab", devtools.session(tab) != null)
        // \u4ea7\u54c1\u81ea\u5df1\u7684\u4f1a\u8bdd\u624d\u6709\u7ad9\u70b9\u6a21\u5f0f:\u786e\u8ba4\u8fd9\u4e00\u904d\u771f\u662f\u8981\u6d4b\u7684\u6a21\u5f0f
        if (session == null) {
            val vw = runBlocking { js("innerWidth") }.toDouble()
            assertTrue("mobile=$mobile innerWidth=$vw", if (mobile) vw < 1000 else vw >= 1000)
        }
    }

    @After
    fun tearDown() {
        devtools.setSiteMode(SITE, mobile = false)
        session?.close()
        instr.runOnMainSync {
            tab.destroy()
            host.close()
        }
    }

    @Test
    fun mergedSnapshotListsShadowFrameAndListenerElements() = runBlocking<Unit> {
        val s = readFused()
        val plain = s.named("Plain")
        val lis = s.named("Listener only")
        assertTrue("\u76d1\u542c\u5668\u4f50\u8bc1\u53ef\u70b9:$lis", lis.clickable && lis.role == "button")
        s.named("Shadow")
        s.named("Closed shadow")
        s.named("SameChild")
        val cross = s.named("CrossChild")
        assertTrue("$cross", cross.clickable && cross.role == "button")
        assertNotNull("\u8de8\u6e90\u6846\u67b6\u91cc\u7684\u5143\u7d20\u767b\u8bb0\u4e86\u8282\u70b9\u53f7", screen.backendNodeId(cross.ref, s.snapshotId))
        assertNotNull(screen.backendNodeId(plain.ref, s.snapshotId))
        // \u4e2d\u5fc3\u70b9\u4e0e\u9875\u9762\u91cc\u91cf\u7684\u4e00\u81f4(\u8de8\u6e90\u6846\u67b6\u5185\u6309\u94ae\u5728\u6846\u67b6\u91cc 10,10 \u8d77 120x40)
        val css = JSONObject(js("(function(){var f=document.getElementById('cross').getBoundingClientRect();return {x:f.left+70,y:f.top+30,vw:innerWidth};})()"))
        val k = s.width / css.getDouble("vw")
        val ex = (css.getDouble("x") * k).toInt()
        val ey = (css.getDouble("y") * k).toInt()
        assertTrue("cross center ${cross.centerX},${cross.centerY} expected ~$ex,$ey", abs(cross.centerX - ex) <= 8 && abs(cross.centerY - ey) <= 8)
        s.elements.forEach { assertTrue("$it", it.centerX in 0 until s.width && it.centerY in 0 until s.height) }
    }

    @Test
    fun tapsReachShadowAndCrossOriginElements() = runBlocking<Unit> {
        for ((name, logged) in listOf("CrossChild" to "xclick", "Closed shadow" to "closed", "Shadow" to "shadow", "Listener only" to "lis")) {
            val s = readFused()
            val r = screen.tapRef(s.named(name).ref, s.snapshotId)
            assertTrue("$name: $r", r is ActionResult.Ok)
            val log = waitLog(logged)
            assertTrue("$name: log=$log", logged in log)
        }
    }

    @Test
    fun fusionStaysWithinBudget() = runBlocking<Unit> {
        screen.snapshot()
        val times = (1..5).map {
            val t = SystemClock.elapsedRealtime()
            screen.snapshot()
            SystemClock.elapsedRealtime() - t
        }
        Log.i(TAG, "snapshot with fusion ms=$times")
        assertTrue("$times", times.max() < 2_500)
    }

    /** \u8de8\u6e90\u6846\u67b6\u52a0\u8f7d\u5b8c\u3001\u5408\u5e76\u7ed3\u679c\u91cc\u6709\u5b83\u7684\u6309\u94ae\u518d\u8bfb;\u6700\u591a\u7b49 5 \u79d2\u3002 */
    private suspend fun readFused(): ScreenSnapshot {
        val end = SystemClock.elapsedRealtime() + 5_000
        var s = screen.snapshot()
        while (s.elements.none { it.name == "CrossChild" } && SystemClock.elapsedRealtime() < end) {
            delay(200)
            s = screen.snapshot()
        }
        Log.i(TAG, "elements: ${s.elements.map { "${it.ref} ${it.role} ${it.name} (${it.centerX},${it.centerY})" }}")
        return s
    }

    private fun ScreenSnapshot.named(name: String): UiElement {
        val e = elements.firstOrNull { it.name == name }
        assertNotNull("$name not in ${elements.map { it.role to it.name }}", e)
        return e!!
    }

    private suspend fun waitLog(want: String): String {
        val end = SystemClock.elapsedRealtime() + 3_000
        var log = ""
        while (SystemClock.elapsedRealtime() < end) {
            log = js("JSON.stringify(window.__log)")
            if (want in log) return log
            delay(100)
        }
        return log
    }

    private suspend fun js(script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    /** \u672c\u8fdb\u7a0b WebView \u7684 DevTools \u62bd\u8c61\u5957\u63a5\u5b57;\u7ed9\u9875\u9762\u6253\u8bb0\u53f7,\u9010\u4e2a\u76ee\u6807\u6c42\u503c\u627e\u5230\u8fd9\u4e2a\u6807\u7b7e\u3002 */
    private suspend fun connectOwn(): CdpSession? {
        val socket = "webview_devtools_remote_${Process.myPid()}"
        val transport = LocalTransport()
        val marker = UUID.randomUUID().toString()
        js("window.__fusionMarker='$marker'")
        val targets = runCatching { CdpDiscovery.list(transport, socket) }.getOrElse {
            Log.w(TAG, "devtools socket unavailable", it)
            return null
        }
        for (t in targets) {
            val ws = t.webSocketDebuggerUrl ?: continue
            if (t.type != "page") continue
            val s = runCatching { CdpSession.connect(transport, socket, CdpDiscovery.webSocketPath(ws)) }.getOrNull() ?: continue
            val v = runCatching { s.evaluate("window.__fusionMarker||''", timeoutMs = 3_000)["value"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            if (v == marker) return s
            s.close()
        }
        return null
    }

    private class LocalTransport : CdpTransport {
        override fun open(endpoint: String): CdpStream {
            val s = LocalSocket()
            s.connect(LocalSocketAddress(endpoint, LocalSocketAddress.Namespace.ABSTRACT))
            return object : CdpStream {
                override val input: InputStream = s.inputStream
                override val output: OutputStream = s.outputStream
                override fun close() {
                    runCatching { s.shutdownInput() }
                    runCatching { s.close() }
                }
            }
        }
    }

    companion object {
        private const val TAG = "ElementFusionTest"
        private const val SITE = "appassets.androidplatform.net"

        @JvmStatic
        @Parameterized.Parameters(name = "mobile={0}")
        fun modes() = listOf(false, true)
    }
}
