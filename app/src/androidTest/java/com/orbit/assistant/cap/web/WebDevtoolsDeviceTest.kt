package com.orbit.assistant.cap.web

import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.dispatchMouseEvent
import com.orbit.assistant.core.cap.web.cdp.evaluate
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.web.cdp.WebDevtools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * \u771f\u673a\u6d4b\u8bd5:\u7f51\u9875\u6807\u7b7e\u7684 DevTools \u4f1a\u8bdd(\u76f4\u8fde\u3001\u5f3a\u5236\u4ee3\u8fde\u3001\u5f3a\u5236\u5173\u6389)\u3001\u6807\u7b7e\u4e0e\u76ee\u6807\u7684\u5bf9\u5e94\u3001\u9ed8\u8ba4\u684c\u9762\u7248\u3001\u6309\u7ad9\u70b9\u6362\u624b\u673a\u7248\u3002
 * \u4ee3\u8fde\u90a3\u4e00\u9879\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c(\u5148\u8dd1 BuiltinHelperDeviceTest),\u6ca1\u6709\u5c31\u8df3\u8fc7\u3002
 */
@RunWith(AndroidJUnit4::class)
class WebDevtoolsDeviceTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    /** \u672c\u6d4b\u8bd5\u81ea\u5df1\u7684\u4e00\u4efd:\u6362\u4f1a\u8bdd\u6765\u6e90\u3001\u8fde\u6cd5\u90fd\u4e0d\u5f71\u54cd\u522b\u7684\u6d4b\u8bd5\u3002 */
    private val devtools = WebDevtools(PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext).hub::openDevtoolsSocket)
    private lateinit var host: WebHost
    private lateinit var pool: WebTabPool
    private var phoneWidth = 0

    private fun fixture(name: String) = "https://appassets.androidplatform.net/assets/web-fixtures/$name"

    @Before
    fun setUp() {
        devtools.resetProvider()
        devtools.forceRoute = null
        devtools.resetRoute()
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        phoneWidth = bounds.width()
        instr.runOnMainSync {
            host = WebHost(ctx, bounds.width(), bounds.height(), ctx.resources.displayMetrics.densityDpi)
            val assets = WebViewAssetLoader.AssetsPathHandler(instr.context)
            val main = WebViewAssetLoader.Builder().addPathHandler("/assets/", assets).build()
            pool = WebTabPool(ctx, host, devtools = devtools, assetLoaders = listOf(main))
        }
    }

    @After
    fun tearDown() {
        instr.runOnMainSync {
            pool.close()
            host.close()
        }
        devtools.setSiteMode("appassets.androidplatform.net", mobile = false)
    }

    private fun open(task: String = "t", url: String? = fixture("elements.html")): WebTab {
        val tab = runBlocking(Dispatchers.Main) { pool.open(task, null) }
        if (url != null) assertTrue(runBlocking { tab.load(url) })
        return tab
    }

    /** \u9875\u9762\u81ea\u5df1\u770b\u5230\u7684(\u7ecf WebView \u7684\u6ce8\u5165,\u4e0d\u7ecf DevTools)\u3002 */
    private fun js(tab: WebTab, script: String): String = runBlocking(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    private fun pageFacts(tab: WebTab): JsonObject {
        val raw = js(
            tab,
            "JSON.stringify({ua:navigator.userAgent,mobile:navigator.userAgentData?navigator.userAgentData.mobile:null," +
                "platform:navigator.userAgentData?navigator.userAgentData.platform:null,navPlatform:navigator.platform," +
                "iw:innerWidth,ih:innerHeight,dpr:devicePixelRatio,vvs:visualViewport?visualViewport.scale:null})",
        )
        // evaluateJavascript \u628a\u5b57\u7b26\u4e32\u7ed3\u679c\u518d\u5305\u4e00\u5c42 JSON
        return Json.parseToJsonElement(Json.parseToJsonElement(raw).jsonPrimitive.content).jsonObject.also { Log.i(TAG, "page facts: $it") }
    }

    private fun session(tab: WebTab): CdpSession? = runBlocking { devtools.awaitSession(tab, 5_000) }

    private fun eval(s: CdpSession, expr: String): String? =
        runBlocking { s.evaluate(expr, timeoutMs = 3_000)["value"]?.jsonPrimitive?.contentOrNull }

    @Test
    fun sessionAttachesAndEvaluates() {
        val tab = open()
        val s = session(tab)
        assertNotNull("no devtools session (route ${devtools.route.value})", s)
        assertEquals(WebDevtools.Route.Direct, devtools.route.value)
        assertTrue(devtools.available.value)
        assertEquals("elements", eval(s!!, "document.title"))
        // \u540c\u4e00\u4e2a\u6807\u7b7e\u590d\u7528\u540c\u4e00\u6761\u4f1a\u8bdd
        assertTrue(s === devtools.session(tab))
        assertNotNull(devtools.targetId(tab))
        // \u6807\u8bb0\u7528\u5b8c\u5df2\u5220
        assertEquals("\"undefined\"", js(tab, "typeof window.__orbitDevtoolsMark"))
    }

    @Test
    fun sameUrlTabsMapToTheirOwnTargets() {
        val a = open("t")
        val b = open("t")
        js(a, "window.__who='a'")
        js(b, "window.__who='b'")
        val sa = session(a)!!
        val sb = session(b)!!
        assertNotEquals(devtools.targetId(a), devtools.targetId(b))
        assertEquals("a", eval(sa, "window.__who"))
        assertEquals("b", eval(sb, "window.__who"))
        // \u5bf9\u5e94\u8de8\u5bfc\u822a\u4e0d\u53d8
        assertTrue(runBlocking { a.load(fixture("inputs.html")) })
        assertEquals("inputs", eval(sa, "document.title"))
        assertEquals("elements", eval(sb, "document.title"))
    }

    @Test
    fun desktopByDefault() {
        val tab = open()
        assertNotNull(session(tab))
        val f = pageFacts(tab)
        assertTrue(f["ua"]!!.jsonPrimitive.content, "X11; Linux x86_64" in f["ua"]!!.jsonPrimitive.content)
        assertFalse(f["mobile"]!!.jsonPrimitive.boolean)
        assertEquals("Linux", f["platform"]!!.jsonPrimitive.content)
        assertEquals("Linux x86_64", f["navPlatform"]!!.jsonPrimitive.content)
        assertTrue("innerWidth ${f["iw"]}", abs(f["iw"]!!.jsonPrimitive.double - 1280) <= 2)
        // \u9ad8\u5ea6\u6309\u5bbf\u4e3b\u5bbd\u9ad8\u6bd4\u653e\u5927
        val expectH = 1280.0 * host.height / host.width
        assertTrue("innerHeight ${f["ih"]} vs $expectH", abs(f["ih"]!!.jsonPrimitive.double - expectH) <= 4)
    }

    @Test
    fun desktopTabsRenderOnADesktopSizeHost() {
        val phoneW = phoneWidth
        val tab = open()
        val s = session(tab)!!
        // \u684c\u9762\u7248:\u6302\u5728 1280×800 \u7684\u5bbf\u4e3b\u663e\u793a\u4e0a,1 CSS \u50cf\u7d20\u5bf9 1 \u89c6\u56fe\u50cf\u7d20,Input \u5750\u6807\u4e0e CSS \u4e00\u81f4
        assertEquals(1280, host.width)
        assertEquals(800, host.height)
        val viewW = runBlocking(Dispatchers.Main) { tab.view.width }
        assertEquals(1280, viewW)
        val f = pageFacts(tab)
        assertEquals(1280.0, f["iw"]!!.jsonPrimitive.double, 1.0)
        assertEquals(800.0, f["ih"]!!.jsonPrimitive.double, 2.0)
        Thread.sleep(500)
        val png = host.latestFramePng()!!
        val bmp = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size)
        Log.i(TAG, "desktop host: inputScale=${s.inputScale} frame=${bmp.width}x${bmp.height} dpr=${f["dpr"]}")
        assertEquals(1280, bmp.width)
        assertEquals(800, bmp.height)
        // \u6362\u624b\u673a\u7248:\u56de\u5230\u4e0e\u4e3b\u5c4f\u4e00\u6837\u5927\u7684\u5bbf\u4e3b\u663e\u793a;\u518d\u6362\u56de\u684c\u9762\u7248
        val screen = WebScreen(pool, "t", host, SystemClock::uptimeMillis)
        assertTrue(runBlocking { screen.setSiteMode(true) }!!.mobile)
        assertEquals(phoneW, host.width)
        assertEquals(1.0, s.inputScale, 1e-9)
        assertFalse(runBlocking { screen.setSiteMode(false) }!!.mobile)
        assertEquals(1280, host.width)
        assertEquals(1280.0, pageFacts(tab)["iw"]!!.jsonPrimitive.double, 1.0)
    }

    @Test
    fun tabAttachedOutsideThePoolFollowsItsMode() {
        val phoneW = phoneWidth
        lateinit var tab: WebTab
        instr.runOnMainSync {
            val assets = WebViewAssetLoader.AssetsPathHandler(instr.context)
            tab = WebTab(ctx, "solo", "solo-task", listOf(WebViewAssetLoader.Builder().addPathHandler("/assets/", assets).build()), devtools = devtools)
            host.attach(tab)
        }
        try {
            assertEquals(1280, host.width)
            devtools.setSiteMode("appassets.androidplatform.net", mobile = true)
            assertTrue(runBlocking { tab.load(fixture("elements.html")) })
            // \u6362\u6210\u624b\u673a\u7248:\u4e0d\u7ecf\u6807\u7b7e\u6c60,\u89c6\u56fe\u4e5f\u6362\u5230\u4e86\u4e0e\u4e3b\u5c4f\u4e00\u6837\u5927\u7684\u663e\u793a\u4e0a
            assertEquals(phoneW, host.width)
            assertTrue(pageFacts(tab)["iw"]!!.jsonPrimitive.double < 1000)
        } finally {
            instr.runOnMainSync { tab.destroy() }
        }
    }

    @Test
    fun tapsLandInDesktopLayout() {
        val tab = open()
        assertNotNull(session(tab))
        val screen = WebScreen(pool, "t", host, SystemClock::uptimeMillis)
        val snap = runBlocking { screen.snapshot() }
        val button = snap.elements.first { it.role == "button" && it.name == "\u6309\u94ae\u6587\u5b57" }
        js(tab, "window.__hits=[];document.addEventListener('click',function(e){window.__hits.push((e.target.textContent||'').trim())},true)")
        val r = runBlocking { screen.tapRef(button.ref, snap.snapshotId) }
        assertFalse("tap failed: $r", r is ActionResult.Failed)
        val hits = js(tab, "JSON.stringify(window.__hits)")
        assertTrue("clicked $hits", "\u6309\u94ae\u6587\u5b57" in hits)
        // \u8bfb\u5c4f\u5750\u6807\u5728\u89c6\u56fe\u4e4b\u5185(\u6574\u9875\u5bbd 1280 CSS \u50cf\u7d20\u7f29\u5230\u89c6\u56fe\u5bbd\u5ea6)
        assertTrue(snap.elements.all { it.centerX in 0..host.width })
    }

    @Test
    fun siteModeSwitchesToMobileAndBack() {
        val tab = open()
        assertNotNull(session(tab))
        val screen = WebScreen(pool, "t", host, SystemClock::uptimeMillis)
        val m = runBlocking { screen.setSiteMode(true) }!!
        assertEquals("appassets.androidplatform.net", m.host)
        assertTrue(m.mobile)
        assertTrue(m.reloaded)
        val mf = pageFacts(tab)
        assertTrue(mf["mobile"]!!.jsonPrimitive.boolean)
        assertFalse("X11" in mf["ua"]!!.jsonPrimitive.content)
        assertTrue("innerWidth ${mf["iw"]}", mf["iw"]!!.jsonPrimitive.double < 1000)
        // \u8bb0\u4f4f\u4e86:\u65b0\u6807\u7b7e\u6253\u5f00\u540c\u4e00\u7f51\u7ad9\u4e5f\u662f\u624b\u673a\u7248
        val other = open()
        assertTrue(pageFacts(other)["mobile"]!!.jsonPrimitive.boolean)
        val d = runBlocking { screen.setSiteMode(false) }!!
        assertFalse(d.mobile)
        assertFalse(pageFacts(other)["mobile"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun relayWhenForced() {
        assumeTrue("phone helper is not running", PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext).hub.shell.value != null)
        devtools.forceRoute = WebDevtools.Route.Relay
        devtools.resetRoute()
        val tab = open()
        val s = session(tab)
        if (s == null) {
            // \u7cfb\u7edf\u7b56\u7565\u53ef\u80fd\u4e0d\u8bb8 shell \u8fde App \u7684\u5957\u63a5\u5b57(SELinux \u5f3a\u5236\u6a21\u5f0f\u4e0b\u5b9e\u6d4b\u5982\u6b64):\u8981\u5e72\u51c0\u5730\u964d\u7ea7
            assertEquals(WebDevtools.Route.None, devtools.route.value)
            assertNull(devtools.session(tab))
            assumeTrue("the system refused the helper's connection to the devtools socket (see avc in logcat)", false)
        }
        assertEquals(WebDevtools.Route.Relay, devtools.route.value)
        Log.i(TAG, "relay session attached via the phone helper")
        assertEquals("elements", eval(s!!, "document.title"))
        assertFalse(pageFacts(tab)["mobile"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun degradesWhenForcedOff() {
        devtools.forceRoute = WebDevtools.Route.None
        devtools.resetRoute()
        val tab = open()
        assertNull(session(tab))
        assertNull(devtools.session(tab))
        assertFalse(devtools.available.value)
        assertEquals(WebDevtools.Route.None, devtools.route.value)
        // \u9000\u8def:WebView \u8bbe\u7f6e\u91cc\u7684\u684c\u9762 UA \u4ecd\u5728,\u9875\u9762\u7167\u5e38
        val f = pageFacts(tab)
        assertTrue("X11" in f["ua"]!!.jsonPrimitive.content)
        assertEquals("\"elements\"", js(tab, "document.title"))
        val screen = WebScreen(pool, "t", host, SystemClock::uptimeMillis)
        assertTrue(runBlocking { screen.snapshot() }.elements.isNotEmpty())
    }

    @Test
    fun closedTabDropsItsSession() {
        val tab = open()
        val s = session(tab)!!
        runBlocking(Dispatchers.Main) { pool.close(tab.id) }
        assertTrue(runBlocking { withTimeoutOrNull(3_000) { s.closed.first { it } } } == true)
        assertNull(devtools.session(tab))
    }

    @Test
    fun cdpMouseUsesCssPixelsUnderDesktopEmulation() {
        val tab = open()
        val s = session(tab)!!
        js(tab, "window.__p=[];document.addEventListener('pointerdown',function(e){window.__p.push(Math.round(e.clientX)+','+Math.round(e.clientY))},true)")
        runBlocking {
            s.dispatchMouseEvent("mousePressed", 640.0, 900.0, "left", 1)
            s.dispatchMouseEvent("mouseReleased", 640.0, 900.0, "left", 1)
        }
        Thread.sleep(200)
        assertEquals("\"[\\\"640,900\\\"]\"", js(tab, "JSON.stringify(window.__p)"))
    }

    private companion object {
        const val TAG = "WebDevtoolsTest"
    }
}
