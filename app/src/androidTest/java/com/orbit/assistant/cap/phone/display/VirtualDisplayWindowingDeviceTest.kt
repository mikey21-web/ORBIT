package com.orbit.assistant.cap.phone.display

import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.selfcheck.SelfCheckTargetActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** \u6709\u7684\u7cfb\u7edf\u9ed8\u8ba4\u628a\u865a\u62df\u5c4f\u4e0a\u7684 App \u5f00\u6210\u5c0f\u7a97:Orbit \u7684\u5c4f\u8981\u662f\u5168\u5c4f\u6a21\u5f0f;\u540c\u65f6\u68c0\u67e5\u65e0\u969c\u788d\u8bfb\u5230\u7684\u5b9e\u9645\u7a97\u53e3\u8303\u56f4,\u4e0d\u53ea\u68c0\u67e5\u5c4f\u7684\u5206\u8fa8\u7387\u3002 */
@RunWith(AndroidJUnit4::class)
class VirtualDisplayWindowingDeviceTest {
    @Test
    fun testPageFillsVirtualDisplay() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shell = DeviceSupport.shell()
        val a11y = DeviceSupport.service()
        val metrics = DisplayMetrics().also {
            @Suppress("DEPRECATION")
            context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
        }
        val display = AgentDisplay(shell, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, context.getSystemService(DisplayManager::class.java))
        val mainTask = shell.topTaskId(Display.DEFAULT_DISPLAY)
        try {
            assertEquals(0, shell.startSystemAction(display.displayId, SelfCheckTargetActivity.intent(context), null))
            var lastBounds: Rect? = null
            // \u7b49\u542f\u52a8\u52a8\u753b\u7ed3\u675f,\u4e0d\u80fd\u628a\u4ece\u5c0f\u7a97\u5c55\u5f00\u8fc7\u7a0b\u4e2d\u7684\u7b2c\u4e00\u5e27\u5f53\u6210\u6700\u7ec8\u7a97\u53e3\u5927\u5c0f\u3002
            val bounds = DeviceSupport.pollUntil(5_000) {
                a11y.windowsOn(display.displayId).firstOrNull { it.root?.packageName == context.packageName }
                    ?.let { Rect().apply { it.getBoundsInScreen(this) } }
                    ?.also { lastBounds = it }
                    ?.takeIf {
                        it.left in 0..(display.width / 40) && it.right in (display.width * 39 / 40)..display.width &&
                            it.height() >= display.height * 0.9
                    }
            }
            assertNotNull("window $lastBounds does not fill ${display.width}x${display.height}", bounds)
            assertEquals("main screen task changed", mainTask, shell.topTaskId(Display.DEFAULT_DISPLAY))
        } finally {
            display.release()
        }
    }
}
