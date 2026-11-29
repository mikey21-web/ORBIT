package com.orbit.assistant.cap.web

import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.coroutines.resume

/**
 * \u771f\u673a\u6d4b\u8bd5:\u7f51\u9875\u5728 App \u81ea\u5efa\u7684\u79c1\u6709\u865a\u62df\u663e\u793a\u4e0a\u540e\u53f0\u6e32\u67d3\u3002\u4e0d\u9700\u8981\u5185\u7f6e\u52a9\u624b,\u4e5f\u4e0d\u78b0\u4e3b\u5c4f\u3002
 * \u5939\u5177\u5728\u6d4b\u8bd5\u5305\u7684 assets \u91cc,\u7ecf WebViewAssetLoader \u4ee5 https \u5730\u5740\u63d0\u4f9b,\u4e0d\u4f9d\u8d56\u5916\u7f51\u3002
 */
@RunWith(AndroidJUnit4::class)
class WebHostTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private lateinit var host: WebHost
    private lateinit var tab: WebTab

    private val fixture = "https://appassets.androidplatform.net/assets/web-fixtures/host.html"

    @Before
    fun setUp() {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val dpi = ctx.resources.displayMetrics.densityDpi
        instr.runOnMainSync {
            host = WebHost(ctx, bounds.width(), bounds.height(), dpi)
            // \u5939\u5177\u5728\u6d4b\u8bd5\u5305\u91cc,\u6240\u4ee5\u7528\u6d4b\u8bd5\u5305\u7684 context \u8bfb assets
            val loader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(instr.context))
                .build()
            tab = WebTab(ctx, "t1", "task-1", listOf(loader))
            host.attach(tab)
        }
    }

    @After
    fun tearDown() {
        instr.runOnMainSync {
            host.detach(tab.view)
            tab.destroy()
            host.close()
        }
    }

    private suspend fun js(script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    private suspend fun num(expr: String): Int {
        val raw = js(expr)
        return raw.toIntOrNull() ?: throw AssertionError("$expr is not a number: $raw")
    }

    private fun topResumed(): String? {
        val lines = DeviceSupport.sh("dumpsys activity activities").lines().map { it.trim() }
        return lines.firstOrNull { it.startsWith("topResumedActivity") || it.startsWith("mTopResumedActivity") }
            // \u6709\u7684\u5b89\u5353 11\u300112 \u7cfb\u7edf\u53ea\u5728\u6458\u8981\u91cc\u7ed9\u51fa\u5f53\u524d\u524d\u53f0\u7684 Activity
            ?: lines.firstOrNull { it.startsWith("ResumedActivity:") }
    }

    @Test
    fun rendersInBackgroundWithoutTouchingMainScreen() = runBlocking<Unit> {
        val before = topResumed()
        assertNotNull("topResumedActivity not found in dumpsys", before)
        assertTrue(tab.load(fixture))
        assertEquals("\"host\"", js("document.title"))
        assertEquals(before, topResumed())
        assertNotEquals(HostMode.Detached, host.mode)
    }

    @Test
    fun pageThinksItIsVisible() = runBlocking<Unit> {
        assertTrue(tab.load(fixture))
        assertEquals("\"visible\"", js("document.visibilityState"))
    }

    @Test
    fun timersAndAnimationFramesRun() = runBlocking<Unit> {
        assertTrue(tab.load(fixture))
        val t0 = num("window.ticks")
        val f0 = num("window.frames")
        Thread.sleep(2_000)
        val ticks = num("window.ticks") - t0
        val frames = num("window.frames") - f0
        assertTrue("ticks=$ticks", ticks >= 10)
        assertTrue("frames=$frames", frames >= 10)
    }

    @Test
    fun frameIsNotBlack() = runBlocking<Unit> {
        assertTrue(tab.load(fixture))
        val png = DeviceSupport.pollUntil(5_000) { host.latestFramePng()?.takeIf { isMostlyRed(it) } }
        assertNotNull("no red frame; mode=${host.mode} last=${host.latestFramePng()?.size}", png)
    }

    @Test
    fun touchProducesTrustedClick() = runBlocking<Unit> {
        assertTrue(tab.load(fixture))
        // CSS \u50cf\u7d20 × (\u89c6\u56fe\u5bbd / innerWidth) = WebView \u89c6\u56fe\u50cf\u7d20(\u684c\u9762\u7248\u4eff\u771f\u628a 1280 CSS \u50cf\u7d20\u7f29\u8fdb\u89c6\u56fe\u5bbd\u5ea6,\u4e0d\u80fd\u7528 devicePixelRatio)
        val viewW = withContext(Dispatchers.Main) { tab.view.width }
        val c = js(
            "(function(){var r=document.getElementById('btn').getBoundingClientRect();" +
                "var d=$viewW/window.innerWidth;return [(r.left+r.width/2)*d,(r.top+r.height/2)*d].join(',');})()"
        ).trim('"').split(',').map { it.toFloat() }
        val down = SystemClock.uptimeMillis()
        withContext(Dispatchers.Main) {
            MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, c[0], c[1], 0).also { tab.view.dispatchTouchEvent(it) }.recycle()
        }
        Thread.sleep(50)
        withContext(Dispatchers.Main) {
            MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, c[0], c[1], 0)
                .also { tab.view.dispatchTouchEvent(it) }.recycle()
        }
        val trusted = DeviceSupport.pollUntil(3_000) { runBlocking { js("window.clickTrusted") }.takeIf { it != "null" } }
        assertEquals("true", trusted)
    }

    private fun isMostlyRed(png: ByteArray): Boolean {
        val bmp = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return false
        var red = 0
        var total = 0
        for (y in 0 until bmp.height step bmp.height / 20) for (x in 0 until bmp.width step bmp.width / 20) {
            val p = bmp.getPixel(x, y)
            total++
            if (Color.red(p) > 200 && Color.green(p) < 60 && Color.blue(p) < 60) red++
        }
        return red * 2 > total
    }
}
