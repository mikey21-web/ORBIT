package com.orbit.assistant.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.vision.hamming
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** \u56fe\u50cf\u5904\u7406\u5728\u771f\u673a Bitmap \u4e0a\u7684\u884c\u4e3a;\u54c8\u5e0c\u4e24\u9879\u5728 Agent \u865a\u62df\u5c4f\u4e0a\u53ea\u8bfb\u6d4f\u89c8\u7cfb\u7edf\u8bbe\u7f6e(\u9700\u8981\u5185\u7f6e\u52a9\u624b\u4e0e\u65e0\u969c\u788d\u670d\u52a1)\u3002 */
@RunWith(AndroidJUnit4::class)
class BitmapImageOpsTest {
    private val ops = BitmapImageOps
    private var agent: DeviceSupport.Agent? = null

    @After
    fun tearDown() {
        agent?.release()
    }

    private fun newAgent() = DeviceSupport.newAgent().also { agent = it }

    private fun png(w: Int, h: Int, color: (x: Int, y: Int) -> Int): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) for (x in 0 until w) bmp.setPixel(x, y, color(x, y))
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().also { bmp.recycle() }
    }

    private fun DeviceSupport.Agent.snapUntil(test: (ScreenSnapshot) -> Boolean): ScreenSnapshot = runBlocking {
        val end = System.currentTimeMillis() + 5_000
        var s = screen.snapshot()
        while (!test(s) && System.currentTimeMillis() < end) {
            Thread.sleep(200)
            s = screen.snapshot()
        }
        assertTrue("screen never matched: ${s.elements.map { it.name }}", test(s))
        s
    }

    /** \u7b49\u753b\u9762\u7a33\u5b9a(\u8fc7\u6e21\u52a8\u753b\u7ed3\u675f)\u540e\u53d6\u4e00\u5e27\u3002 */
    private fun DeviceSupport.Agent.settledFrame(): ByteArray {
        Thread.sleep(1_000)
        val png = runBlocking { screen.screenshotPng() }
        assertNotNull("no frame from the agent display", png)
        return png!!
    }

    private fun DeviceSupport.Agent.openSettingsHome(): ScreenSnapshot {
        val r = runBlocking { screen.openApp(SETTINGS) }
        assertTrue("openApp: $r", r is ActionResult.Ok)
        return snapUntil { s -> s.elements.any { it.name.startsWith("WLAN") && it.clickable } }
    }

    @Test
    fun aHashChangesAfterNavigation() {
        val a = newAgent()
        val home = a.openSettingsHome()
        val homeHash = ops.aHash(a.settledFrame())
        val wlanEntry = home.elements.first { it.clickable && it.name.startsWith("WLAN") }
        val r = runBlocking { a.screen.tapRef(wlanEntry.ref, home.snapshotId) }
        assertTrue("tap: $r", r is ActionResult.Ok)
        a.snapUntil { s -> s.elements.any { it.role == "Switch" } }
        val d = hamming(homeHash, ops.aHash(a.settledFrame()))
        assertTrue("home vs WLAN distance $d", d > 8)
    }

    @Test
    fun drawFrameDrawsRed() {
        val img = png(200, 100) { _, _ -> Color.WHITE }
        val out = ops.drawFrame(img, intArrayOf(250, 250, 749, 749))
        val bmp = BitmapFactory.decodeByteArray(out, 0, out.size)
        assertEquals(200 to 100, bmp.width to bmp.height)
        // \u6846 [50,25]–[149,74] \u5916\u6269 3 \u50cf\u7d20,\u56db\u6761\u8fb9\u90fd\u662f 4 \u50cf\u7d20\u5bbd\u3001\u90fd\u753b\u5728\u5916\u6269\u540e\u7684\u6846\u5185:x 47..50 / 149..152,y 22..25 / 74..77
        assertEquals(Color.RED, bmp.getPixel(48, 50))
        assertEquals(Color.RED, bmp.getPixel(100, 23))
        assertEquals(Color.RED, bmp.getPixel(47, 50))
        assertEquals(Color.WHITE, bmp.getPixel(46, 50))
        assertEquals(Color.RED, bmp.getPixel(149, 50))
        assertEquals(Color.RED, bmp.getPixel(152, 50))
        assertEquals(Color.WHITE, bmp.getPixel(153, 50))
        assertEquals(Color.WHITE, bmp.getPixel(148, 50))
        assertEquals(Color.RED, bmp.getPixel(100, 74))
        assertEquals(Color.RED, bmp.getPixel(100, 77))
        assertEquals(Color.WHITE, bmp.getPixel(100, 78))
        assertEquals(Color.WHITE, bmp.getPixel(100, 73))
        assertEquals(Color.WHITE, bmp.getPixel(100, 50))
        assertEquals(Color.WHITE, bmp.getPixel(10, 10))
        bmp.recycle()
    }

    @Test
    fun toJpegShrinks() {
        // \u50cf\u7167\u7247\u7684\u56fe:\u5e73\u6ed1\u7684\u660e\u6697\u52a0\u566a\u70b9\u3002\u89c4\u5219\u7684\u6e10\u53d8 PNG \u538b\u5f97\u6bd4 JPEG \u8fd8\u5c0f,\u6bd4\u4e0d\u51fa\u7f29\u5c0f
        val noise = java.util.Random(7)
        val img = png(1440, 3200) { x, y ->
            val n = noise.nextInt(48) - 24
            Color.rgb((x * 160 / 1440 + n + 40).coerceIn(0, 255), (y * 160 / 3200 + n + 60).coerceIn(0, 255), (120 + n).coerceIn(0, 255))
        }
        val jpeg = ops.toJpeg(img)
        val (w, h) = ops.size(jpeg)
        assertEquals(1280, h)
        assertEquals(576, w)
        assertTrue("jpeg ${jpeg.size} >= png ${img.size}", jpeg.size < img.size)
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
        assertEquals("image/jpeg", o.outMimeType)
    }
}
