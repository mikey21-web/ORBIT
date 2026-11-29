package com.orbit.assistant.cap.web

import android.os.SystemClock
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.screen.uistate.CdpKeys
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.Verification
import com.orbit.assistant.core.cap.web.DEVTOOLS_UNAVAILABLE
import com.orbit.assistant.core.cap.web.WebPoint
import com.orbit.assistant.cap.web.cdp.WebDevtools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import com.orbit.assistant.cap.phone.PhoneServices

/**
 * \u771f\u673a\u6d4b\u8bd5:\u6709 DevTools \u4f1a\u8bdd\u65f6\u70b9\u51fb\u3001\u60ac\u505c\u3001\u62d6\u52a8\u3001\u4e0b\u62c9\u9009\u62e9\u3001\u7ec4\u5408\u952e\u3001\u63d2\u5165\u6587\u5b57\u90fd\u662f\u53ef\u4fe1\u7684\u9f20\u6807\u952e\u76d8\u4e8b\u4ef6;
 * \u4f1a\u8bdd\u5f3a\u5236\u4e3a\u7a7a\u65f6\u9000\u56de\u539f\u751f\u8f93\u5165,\u539f\u6709\u884c\u4e3a\u7167\u65e7(\u89e6\u6478\u5e26\u624b\u6307\u7c7b\u578b,\u60ac\u505c\u3001\u62d6\u52a8\u3001\u4e0b\u62c9\u62a5 devtools_unavailable)\u3002
 * \u6709\u4f1a\u8bdd\u7684\u51e0\u9879\u8981\u7b49\u8fde\u63a5\u63a5\u5165(devtools.provider)\u540e\u624d\u8dd1,\u6ca1\u6709\u4f1a\u8bdd\u65f6\u8df3\u8fc7\u3002
 */
@RunWith(AndroidJUnit4::class)
class CdpInputDeviceTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    /** \u672c\u6d4b\u8bd5\u81ea\u5df1\u7684\u4e00\u4efd:\u6362\u4f1a\u8bdd\u6765\u6e90\u3001\u8fde\u6cd5\u90fd\u4e0d\u5f71\u54cd\u522b\u7684\u6d4b\u8bd5\u3002 */
    private val devtools = WebDevtools(PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext).hub::openDevtoolsSocket)
    private lateinit var host: WebHost
    private lateinit var tab: WebTab
    private lateinit var screen: WebScreen

    @Before
    fun setUp() {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val dpi = ctx.resources.displayMetrics.densityDpi
        instr.runOnMainSync {
            host = WebHost(ctx, bounds.width(), bounds.height(), dpi)
            val assets = WebViewAssetLoader.AssetsPathHandler(instr.context)
            val main = WebViewAssetLoader.Builder().addPathHandler("/assets/", assets).build()
            tab = WebTab(ctx, "t1", "task-1", listOf(main), devtools = devtools)
            host.attach(tab)
        }
        screen = WebScreen({ tab }, host, SystemClock::uptimeMillis)
        runBlocking { assertTrue(tab.load("https://appassets.androidplatform.net/assets/web-fixtures/interact.html")) }
    }

    @After
    fun tearDown() {
        instr.runOnMainSync {
            tab.destroy()
            host.close()
        }
    }

    private suspend fun js(script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    private fun ScreenSnapshot.ref(resourceId: String): String {
        val e = elements.firstOrNull { it.resourceId == resourceId }
        assertNotNull("$resourceId not in ${elements.map { it.resourceId to it.name }}", e)
        return e!!.ref
    }

    /** \u8fde\u63a5\u662f\u5f02\u6b65\u5efa\u7684:\u7b49\u4e00\u4f1a\u513f;\u7b49\u4e0d\u5230\u5c31\u8df3\u8fc7\u9700\u8981\u4f1a\u8bdd\u7684\u6d4b\u8bd5\u3002 */
    private suspend fun requireSession(): CdpSession {
        val s = withTimeoutOrNull(10_000) {
            var s: CdpSession? = null
            while (s == null) { s = devtools.session(tab); if (s == null) delay(200) }
            s
        }
        assumeTrue("this tab has no DevTools session", s != null)
        return s!!
    }

    private fun noSession() { devtools.provider = { null } }

    /** \u5143\u7d20\u4e2d\u5fc3\u7684 view \u50cf\u7d20(\u9875\u9762 CSS \u50cf\u7d20 × view \u5bbd ÷ \u89c6\u53e3\u5bbd),\u7ed9\u6309\u5750\u6807\u7684\u843d\u70b9\u7528\u3002 */
    private suspend fun viewCenter(id: String, dx: Double = 0.0): WebPoint.Xy {
        val r = js("(function(){var b=document.getElementById('$id').getBoundingClientRect();return [b.left+b.width/2,b.top+b.height/2,innerWidth].join(',')})()")
            .trim('"').split(',').map(String::toDouble)
        val k = withContext(Dispatchers.Main) { tab.view.width } / r[2]
        return WebPoint.Xy(((r[0] + dx) * k).roundToInt(), (r[1] * k).roundToInt())
    }

    /** \u9875\u9762\u811a\u672c\u6ca1\u628a\u6ed1\u5757\u5217\u6210\u5143\u7d20\u65f6\u6309\u5750\u6807\u3002 */
    private suspend fun knob(s: ScreenSnapshot): WebPoint =
        s.elements.firstOrNull { it.resourceId == "#knob" }?.let { WebPoint.Ref(it.ref, s.snapshotId) } ?: viewCenter("knob")

    // ---------- \u6709\u4f1a\u8bdd ----------

    @Test
    fun clickIsATrustedMouseClick() = runBlocking<Unit> {
        requireSession()
        val s = screen.snapshot()
        val r = screen.tapRef(s.ref("#btn"), s.snapshotId)
        assertTrue("$r", r is ActionResult.Ok && r.changed == true)
        assertEquals("1", js("window.clicks"))
        assertEquals("true", js("window.lastTrusted"))
        assertEquals("\"mouse\"", js("window.lastPointer"))
        // \u6309\u5750\u6807\u70b9\u4e5f\u4e00\u6837
        assertTrue(screen.tapXY(viewCenter("btn").x, viewCenter("btn").y) is ActionResult.Ok)
        assertEquals("2", js("window.clicks"))
    }

    @Test
    fun hoverOpensACssMenu() = runBlocking<Unit> {
        requireSession()
        val s = screen.snapshot()
        val r = screen.hover(WebPoint.Ref(s.ref("#menu"), s.snapshotId))
        assertTrue("$r", r is ActionResult.Ok)
        assertEquals("\"block\"", js("getComputedStyle(document.querySelector('#menu .items')).display"))
        val s2 = screen.snapshot()
        assertTrue(screen.tapRef(s2.ref("#item"), s2.snapshotId) is ActionResult.Ok)
        assertEquals("1", js("window.itemClicks"))
    }

    @Test
    fun selectPicksTheOptionWithTrustedChange() = runBlocking<Unit> {
        requireSession()
        val s = screen.snapshot()
        val r = screen.selectOption(s.ref("#city"), s.snapshotId, "\u4e0a\u6d77")
        assertTrue("$r", r is ActionResult.Ok)
        assertEquals(Verification.MATCH, (r as ActionResult.Ok).verification)
        assertEquals("\"sh\"", js("document.getElementById('city').value"))
        assertEquals("\"sh:true\"", js("window.change"))
        val s2 = screen.snapshot()
        val missing = screen.selectOption(s2.ref("#city"), s2.snapshotId, "\u5e7f\u5dde")
        assertEquals("no_such_option", (missing as ActionResult.Failed).reason)
        assertTrue(missing.hint!!, missing.hint!!.contains("\u5317\u4eac"))
        assertEquals("not_a_select", (screen.selectOption(s2.ref("#btn"), s2.snapshotId, "x") as ActionResult.Failed).reason)
    }

    @Test
    fun typingAndKeyCombos() = runBlocking<Unit> {
        requireSession()
        val s = screen.snapshot()
        val r = screen.typeText(s.ref("#text"), s.snapshotId, "hello \u4f60\u597d")
        assertEquals(Verification.MATCH, (r as ActionResult.Ok).verification)
        assertEquals("\"hello \u4f60\u597d\"", js("document.getElementById('text').value"))
        assertTrue(screen.pressCombo(CdpKeys.parseCombo("Control+A")!!) is ActionResult.Ok)
        assertTrue(screen.pressCombo(CdpKeys.parseCombo("Backspace")!!) is ActionResult.Ok)
        assertEquals("\"\"", js("document.getElementById('text').value"))
        assertTrue(js("window.keys.join('|')"), js("window.keys.join('|')").contains("Control+a:true"))
        assertTrue(screen.pressKey(android.view.KeyEvent.KEYCODE_ENTER) is ActionResult.Ok)
        assertTrue(js("window.keys.join('|')").contains("Enter:true"))
    }

    @Test
    fun dragMovesAPointerSlider() = runBlocking<Unit> {
        requireSession()
        val s = screen.snapshot()
        val to = viewCenter("knob", dx = 200.0)
        val r = screen.drag(knob(s), to, 10)
        assertTrue("$r", r is ActionResult.Ok)
        assertEquals("true", js("window.dragDone"))
        assertTrue(js("window.dragX"), js("window.dragX").toDouble() > 150)
    }

    // ---------- \u6ca1\u6709\u4f1a\u8bdd:\u8001\u8def ----------

    @Test
    fun withoutSessionTapsAreFingerTouches() = runBlocking<Unit> {
        noSession()
        val s = screen.snapshot()
        assertTrue(screen.tapRef(s.ref("#btn"), s.snapshotId) is ActionResult.Ok)
        assertEquals("1", js("window.clicks"))
        assertEquals("true", js("window.lastTrusted"))
        assertEquals("\"touch\"", js("window.lastPointer"))
    }

    @Test
    fun withoutSessionMouseOnlyActionsSayUnavailable() = runBlocking<Unit> {
        noSession()
        val s = screen.snapshot()
        assertEquals(DEVTOOLS_UNAVAILABLE, (screen.hover(WebPoint.Ref(s.ref("#menu"), s.snapshotId)) as ActionResult.Failed).reason)
        assertEquals(DEVTOOLS_UNAVAILABLE, (screen.drag(knob(s), viewCenter("knob", 200.0), 5) as ActionResult.Failed).reason)
        assertEquals(DEVTOOLS_UNAVAILABLE, (screen.selectOption(s.ref("#city"), s.snapshotId, "\u4e0a\u6d77") as ActionResult.Failed).reason)
        assertEquals("\"\"", js("document.getElementById('city').value"))
    }

    @Test
    fun withoutSessionTypingAndCombosUseNativeKeys() = runBlocking<Unit> {
        noSession()
        val s = screen.snapshot()
        val r = screen.typeText(s.ref("#text"), s.snapshotId, "hello \u4f60\u597d")
        assertEquals(Verification.MATCH, (r as ActionResult.Ok).verification)
        assertTrue(screen.pressCombo(CdpKeys.parseCombo("Control+A")!!) is ActionResult.Ok)
        assertTrue(screen.pressCombo(CdpKeys.parseCombo("Backspace")!!) is ActionResult.Ok)
        assertEquals("\"\"", js("document.getElementById('text').value"))
        assertTrue(js("window.keys.join('|')"), js("window.keys.join('|')").contains("Control+a:true"))
    }
}
