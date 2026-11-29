package com.orbit.assistant.capsule

import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.GestureTapTestActivity
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.FeatureFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** \u771f\u5b9e\u7684\u4e24\u4e2a\u6d6e\u5c42\u7a97\u53e3:\u6536\u8d77\u540e\u65e0\u969c\u788d\u8282\u70b9\u6d88\u5931\u8fd8\u4e0d\u591f,\u7cfb\u7edf\u753b\u5e03\u4e0a\u4e5f\u4e0d\u80fd\u7559\u4e0b\u534a\u5f20\u5361\u7247\u3002 */
@RunWith(AndroidJUnit4::class)
class CapsuleWindowDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as OrbitApp
    private val flags = FeatureFlags.get(app)

    @Test fun closedCardLeavesNoPixelsBehind() {
        val service = DeviceSupport.service()
        val oldMode = flags.capsuleMode()
        val oldQuit = flags.quitRequested()
        val oldHideAtEdge = flags.capsuleHideAtEdge()
        try {
            flags.setQuitRequested(false)
            flags.setCapsuleHideAtEdge(false)
            flags.setCapsuleMode(CapsuleMode.Always)
            instrumentation.runOnMainSync { app.capsule.resume() } // \u80f6\u56ca\u63a7\u5236\u5668\u53ea\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u52a8\u7a97\u53e3
            DeviceSupport.startTestActivity(Display.DEFAULT_DISPLAY, GestureTapTestActivity::class.java)
            assertNotNull("test page did not open", pollUntil(5_000) { findText(service, "taps:0") })
            Thread.sleep(300) // \u7b49\u9875\u9762\u8fdb\u5165\u52a8\u753b\u7ed3\u675f,\u518d\u8bb0\u5f55\u7528\u4e8e\u5224\u65ad\u6b8b\u5e27\u7684\u9759\u6001\u57fa\u51c6
            assertNotNull("idle capsule did not appear", pollUntil(15_000) { find(service, CapsuleCopy.IDLE) })
            Thread.sleep(3_500) // \u7b49\u80f6\u56ca\u5165\u573a\u52a8\u6548(\u7ea6 272ms)\u7ed3\u675f\u5e76\u8d70\u5b8c\u7a7a\u95f2\u6de1\u51fa(CapsuleFade.IDLE_MS=3s,alpha 1→0.4);\u5426\u5219\u57fa\u51c6\u662f\u5168\u4e0d\u900f\u660e,\u800c\u5173\u5361\u7247\u8017\u65f6>3s \u65f6\u80f6\u56ca\u5df2\u6de1\u51fa,\u4f1a\u88ab\u8bef\u5224\u6210\u6b8b\u5e27
            val baseline = screenshot()

            assertTrue("idle capsule was not clickable", click(service, CapsuleCopy.IDLE))
            assertNotNull("card did not open", pollUntil(5_000) { find(service, CardCopy.COLLAPSE) })
            val opened = pollUntil(5_000) { changedFraction(baseline, screenshot()).takeIf { it > 0.002f } }
            assertNotNull("card did not visibly change the page", opened)

            assertTrue("card close button was not clickable", click(service, CardCopy.COLLAPSE))
            assertNotNull("card accessibility nodes did not close", pollUntil(5_000) {
                true.takeIf { find(service, CardCopy.COLLAPSE) == null }
            })
            val remaining = pollUntil(5_000) { changedFraction(baseline, screenshot()).takeIf { it <= 0.002f } }
            assertNotNull("card pixels remained after closing", remaining)
            Thread.sleep(300)
            assertTrue(
                "card pixels returned after closing",
                changedFraction(baseline, screenshot()) <= 0.002f,
            )
        } finally {
            find(service, CardCopy.COLLAPSE)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            flags.setCapsuleHideAtEdge(oldHideAtEdge)
            flags.setCapsuleMode(oldMode)
            flags.setQuitRequested(oldQuit)
            instrumentation.runOnMainSync { app.capsule.resume() } // \u80f6\u56ca\u63a7\u5236\u5668\u53ea\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u52a8\u7a97\u53e3
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    /** \u5c55\u5f00\u540e\u7684\u5361\u7247\u8981\u843d\u5230\u5b8c\u6574\u51e0\u4f55:\u6574\u5f20\u5728\u5c4f\u5185\u3001\u6c34\u5e73\u5c45\u4e2d\u3001\u9ad8\u5ea6\u5230\u4f4d,\u4e0d\u505c\u5728\u534a\u5f00\u7684\u7f29\u653e\u4e0a(#323 \u7b2c 1 \u70b9)\u3002 */
    @Test fun openedCardReachesFullCenteredGeometry() {
        val service = DeviceSupport.service()
        val oldMode = flags.capsuleMode()
        val oldQuit = flags.quitRequested()
        val oldHideAtEdge = flags.capsuleHideAtEdge()
        try {
            flags.setQuitRequested(false)
            flags.setCapsuleHideAtEdge(false)
            flags.setCapsuleMode(CapsuleMode.Always)
            instrumentation.runOnMainSync { app.capsule.resume() } // \u80f6\u56ca\u63a7\u5236\u5668\u53ea\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u52a8\u7a97\u53e3
            DeviceSupport.startTestActivity(Display.DEFAULT_DISPLAY, GestureTapTestActivity::class.java)
            assertNotNull("test page did not open", pollUntil(5_000) { findText(service, "taps:0") })
            assertNotNull("idle capsule did not appear", pollUntil(15_000) { find(service, CapsuleCopy.IDLE) })
            assertTrue("idle capsule was not clickable", click(service, CapsuleCopy.IDLE))
            assertNotNull("card did not open", pollUntil(5_000) { find(service, CardCopy.COLLAPSE) })

            // \u53c2\u7167 = \u6d4b\u8bd5\u9875\u7a97\u53e3(\u94fa\u6ee1\u4e3b\u5c4f\u53ef\u7528\u533a);\u5361\u7247\u7a97\u53e3 = \u91cc\u9762\u6709\u6536\u8d77\u6309\u94ae(×)\u7684\u90a3\u4e2a\u6d6e\u5c42\u7a97\u53e3
            val screen = windowBounds(service) { it.text?.toString() == "taps:0" } ?: error("test page window not found")
            val card = pollUntil(5_000) { windowBounds(service) { it.contentDescription?.toString() == CardCopy.COLLAPSE } }
                ?: error("card window not found")
            assertTrue("card extends past the screen: $card vs $screen", card.left >= screen.left - 8 && card.right <= screen.right + 8)
            val drift = abs(card.centerX() - screen.centerX())
            assertTrue("card is not centered: drift ${drift}px of ${screen.width()}px", drift <= screen.width() * 0.06f)
            assertTrue(
                "card is shorter than a fully opened card: ${card.height()}px of ${screen.height()}px",
                card.height() >= screen.height() * 0.45f,
            )
        } finally {
            find(service, CardCopy.COLLAPSE)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            flags.setCapsuleHideAtEdge(oldHideAtEdge)
            flags.setCapsuleMode(oldMode)
            flags.setQuitRequested(oldQuit)
            instrumentation.runOnMainSync { app.capsule.resume() } // \u80f6\u56ca\u63a7\u5236\u5668\u53ea\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u52a8\u7a97\u53e3
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    /** \u5f00\u542f\u300c\u8d34\u8fb9\u81ea\u52a8\u9690\u85cf\u300d\u540e,\u521d\u6b21\u51fa\u73b0\u4e0e\u7184\u5c4f\u5524\u9192\u91cd\u65b0\u51fa\u73b0\u90fd\u5e94\u76f4\u63a5\u4fdd\u6301\u8d34\u8fb9\u534a\u5706\u4e0e\u95f2\u7f6e\u900f\u660e\u5ea6,\u4e0d\u518d\u5148\u5f39\u51fa\u5b8c\u6574\u56fe\u6807 3 \u79d2\u3002 */
    @Test fun edgeAutoHideStaysTuckedOnAppearAndScreenWake() {
        val service = DeviceSupport.service()
        val oldMode = flags.capsuleMode()
        val oldQuit = flags.quitRequested()
        val oldHideAtEdge = flags.capsuleHideAtEdge()
        val oldOpacity = flags.capsuleIdleOpacity()
        val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val revealLabel = tr(R.string.capsule_edge_reveal)
        fun readTuckState(): Pair<Boolean, Float> {
            var hidden = false
            var currentAlpha = 1f
            instrumentation.runOnMainSync {
                hidden = app.capsule.edgeHidden
                currentAlpha = app.capsule.alpha
            }
            return hidden to currentAlpha
        }
        try {
            DeviceSupport.sh("input keyevent 224")
            DeviceSupport.sh("wm dismiss-keyguard")
            flags.setCapsuleMode(CapsuleMode.Off)
            assertNotNull("capsule did not hide before test", pollUntil(5_000) { true.takeIf { !app.capsule.showing.value } })
            DeviceSupport.startTestActivity(Display.DEFAULT_DISPLAY, GestureTapTestActivity::class.java)
            assertNotNull("test page did not open", pollUntil(5_000) { findText(service, "taps:0") })
            flags.setQuitRequested(false)
            flags.setCapsuleIdleOpacity(CapsuleIdleOpacity.P40)
            flags.setCapsuleHideAtEdge(true)
            flags.setCapsuleMode(CapsuleMode.Always)
            instrumentation.runOnMainSync { app.capsule.resume() }
            assertNotNull("capsule did not show on start", pollUntil(15_000) { true.takeIf { app.capsule.showing.value } })

            val (initialHidden, initialAlpha) = readTuckState()
            assertTrue("capsule should appear tucked at edge without waiting 3s", initialHidden)
            assertEquals(CapsuleIdleOpacity.P40.alpha, initialAlpha, 0.001f)
            val edgeBounds = pollUntil(5_000) { windowBounds(service) { it.contentDescription?.toString() == revealLabel } }
                ?: error("edge capsule reveal node not found on appear")
            assertTrue("edge window should be narrower than tall: $edgeBounds", edgeBounds.width() < edgeBounds.height())
            assertNull("full idle ball should not appear on start", find(service, CapsuleCopy.IDLE))

            assertTrue("edge capsule was not clickable", click(service, revealLabel))
            assertNotNull("idle ball did not reveal on tap", pollUntil(5_000) { find(service, CapsuleCopy.IDLE) })
            assertFalse("capsule should no longer be edge-hidden after tap", readTuckState().first)

            DeviceSupport.sh("input keyevent 223")
            assertNotNull("screen did not turn off", pollUntil(5_000) { true.takeIf { !power.isInteractive && !app.capsule.showing.value } })

            DeviceSupport.sh("input keyevent 224")
            DeviceSupport.sh("wm dismiss-keyguard")
            assertNotNull("capsule did not resume after wake", pollUntil(10_000) { true.takeIf { power.isInteractive && app.capsule.showing.value } })

            val (wakeHidden, wakeAlpha) = readTuckState()
            assertTrue("capsule should stay tucked on screen wake without waiting 3s", wakeHidden)
            assertEquals(CapsuleIdleOpacity.P40.alpha, wakeAlpha, 0.001f)
            assertNotNull("edge capsule reveal node not found after wake", pollUntil(5_000) { find(service, revealLabel) })
            assertNull("full idle ball should not pop out on screen wake", find(service, CapsuleCopy.IDLE))

            assertTrue("edge capsule was not clickable after wake", click(service, revealLabel))
            assertNotNull("idle ball did not reveal on tap after wake", pollUntil(5_000) { find(service, CapsuleCopy.IDLE) })
            assertNotNull("revealed ball did not tuck again after idle delay", pollUntil(6_000) {
                true.takeIf { readTuckState().first && find(service, revealLabel) != null }
            })
        } finally {
            DeviceSupport.sh("input keyevent 224")
            DeviceSupport.sh("wm dismiss-keyguard")
            flags.setCapsuleIdleOpacity(oldOpacity)
            flags.setCapsuleHideAtEdge(oldHideAtEdge)
            flags.setCapsuleMode(oldMode)
            flags.setQuitRequested(oldQuit)
            instrumentation.runOnMainSync { app.capsule.resume() }
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    /** \u7b2c\u4e00\u4e2a\u6709\u8282\u70b9\u6ee1\u8db3 [match] \u7684\u7a97\u53e3\u7684\u5c4f\u5e55\u8fb9\u754c;\u6ca1\u6709\u4e3a null\u3002\u6d6e\u5c42\u7a97\u53e3\u4e0d\u7ecf uiautomator,\u53ea\u6709\u81ea\u5df1\u670d\u52a1\u770b\u5f97\u89c1\u3002 */
    private fun windowBounds(service: ScreenAccessibility, match: (AccessibilityNodeInfo) -> Boolean): android.graphics.Rect? {
        for (window in service.windowsOn(Display.DEFAULT_DISPLAY)) {
            val root = window.root ?: continue
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            var hit = false
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                if (node.isVisibleToUser && match(node)) {
                    hit = true
                    break
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            }
            if (hit) return android.graphics.Rect().also { window.getBoundsInScreen(it) }
        }
        return null
    }

    /** \u81ea\u5df1\u670d\u52a1\u7684\u6d6e\u5c42\u4e5f\u5728\u7a97\u53e3\u5217\u8868\u91cc;\u53ea\u627e\u7528\u6237\u770b\u5f97\u89c1\u7684\u8282\u70b9,\u4e0d\u53ef\u89c1\u7a97\u53e3\u91cc\u7684\u65e7 Compose \u6811\u4e0d\u7b97\u3002 */
    private fun find(service: ScreenAccessibility, description: String): AccessibilityNodeInfo? {
        for (window in service.windowsOn(Display.DEFAULT_DISPLAY)) {
            val root = window.root ?: continue
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                if (node.isVisibleToUser && node.contentDescription?.toString() == description) return node
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            }
        }
        return null
    }

    private fun findText(service: ScreenAccessibility, text: String): AccessibilityNodeInfo? {
        for (window in service.windowsOn(Display.DEFAULT_DISPLAY)) {
            val root = window.root ?: continue
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                if (node.isVisibleToUser && node.text?.toString() == text) return node
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            }
        }
        return null
    }

    private fun click(service: ScreenAccessibility, description: String): Boolean =
        find(service, description)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    /** \u9875\u9762\u4e2d\u6bb5\u7684\u50cf\u7d20;\u907f\u5f00\u72b6\u6001\u680f\u3001\u9876\u90e8\u80f6\u56ca\u548c\u5e95\u90e8\u5bfc\u822a\u6761\u3002 */
    private fun screenshot(): IntArray {
        val bitmap = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()
        try {
            val x = bitmap.width / 10
            val y = bitmap.height / 3
            val width = bitmap.width * 8 / 10
            val height = bitmap.height / 3
            return IntArray(width * height).also { bitmap.getPixels(it, 0, width, x, y, width, height) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun changedFraction(before: IntArray, after: IntArray): Float {
        if (before.size != after.size) return 1f
        var changed = 0
        for (i in before.indices) {
            val a = before[i]
            val b = after[i]
            val difference = maxOf(
                abs(((a shr 16) and 0xff) - ((b shr 16) and 0xff)),
                abs(((a shr 8) and 0xff) - ((b shr 8) and 0xff)),
                abs((a and 0xff) - (b and 0xff)),
            )
            if (difference > 32) changed++
        }
        return changed.toFloat() / before.size
    }
}
