package com.orbit.assistant.cap.phone.a11y

import android.graphics.Rect
import android.os.SystemClock
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.shell.MainScreenWatch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u6d4b\u8bd5:\u540e\u53f0\u8fdb\u7a0b\u5728\u4e3b\u5c4f\u4e0a\u6253\u5f00\u4e00\u4e2a\u5bf9\u8bdd\u6846\u6837\u5f0f\u7684\u9875\u9762(\u767b\u5f55\u9a8c\u8bc1\u3001\u8d26\u53f7\u786e\u8ba4\u4e00\u7c7b\u8981\u7528\u6237\u5728\u4e3b\u5c4f\u70b9\u786e\u8ba4\u7684\u5f39\u7a97)\u3002
 * \u8fd9\u79cd\u5f39\u7a97\u8981\u7559\u5728\u4e3b\u5c4f\u7ed9\u7528\u6237;Orbit \u7684\u5c4f\u4e0d\u8be5\u88ab\u5b83\u76d6\u4f4f,\u4e5f\u4e0d\u8be5\u628a\u5b83\u632a\u5230\u540e\u53f0\u5c4f\u4e0a\u3002
 */
@RunWith(AndroidJUnit4::class)
class DialogSpillDeviceTest {
    // \u548c\u4efb\u52a1\u91cc\u4e00\u6837,\u5c4f\u7684\u5c3a\u5bf8\u3001\u5bc6\u5ea6\u540c\u4e3b\u5c4f:\u632a\u8fc7\u6765\u7684\u9875\u9762\u4e0d\u5fc5\u56e0\u5c3a\u5bf8\u53d8\u4e86\u91cd\u5efa
    private val agent = run {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val m = android.util.DisplayMetrics().also {
            @Suppress("DEPRECATION")
            ctx.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
        }
        val shell = DeviceSupport.shell()
        val d = com.orbit.assistant.cap.phone.display.AgentDisplay(shell, m.widthPixels, m.heightPixels, m.densityDpi, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java))
        DeviceSupport.Agent(d, AndroidScreen(DeviceSupport.service(), shell, DeviceSupport.ready(d)))
    }
    private val screen get() = agent.screen
    private val shell = DeviceSupport.shell()

    @After
    fun tearDown() {
        // \u5931\u8d25\u65f6\u5f39\u7a97\u53ef\u80fd\u8fd8\u7559\u5728\u4e3b\u5c4f:\u5173\u6389\u5b83
        val main = shell.topTaskId(Display.DEFAULT_DISPLAY)
        if (main >= 0 && shell.packageOfTask(main) == DeviceSupport.TEST_PACKAGE) DeviceSupport.sh("input keyevent 4")
        agent.release()
    }

    /** \u4e3b\u5c4f\u4e0a\u5404\u7a97\u53e3\u7684\u7c7b\u578b\u3001\u5305\u548c\u8303\u56f4:\u5bf9\u8bdd\u6846\u6837\u5f0f\u7684\u7a97\u53e3\u660e\u663e\u6bd4\u6574\u5c4f\u5c0f\u3002 */
    private fun dumpMainWindows(label: String) {
        val service = DeviceSupport.service()
        for (w in service.windowsOn(Display.DEFAULT_DISPLAY)) {
            val b = Rect()
            w.getBoundsInScreen(b)
            println("$label window type=${w.type} pkg=${w.root?.packageName} bounds=$b")
        }
    }

    @Test
    fun dialogOnTheMainScreenIsLeftForTheUser() = runBlocking<Unit> {
        // \u5148\u5355\u72ec\u770b\u4e00\u773c\u8fd9\u79cd\u5bf9\u8bdd\u6846\u5728\u4e3b\u5c4f\u4e0a\u7684\u7a97\u53e3(\u4e0d\u7ecf\u8fc7 Orbit \u7684\u52a8\u4f5c)
        DeviceSupport.sh("am start -n ${DeviceSupport.TEST_PACKAGE}/${DialogSpillTestActivity::class.java.name}")
        DeviceSupport.pollUntil(5_000) {
            shell.topActivity(Display.DEFAULT_DISPLAY)?.takeIf { it.contains("DialogSpillTestActivity") }
        }
        dumpMainWindows("dialog")
        DeviceSupport.sh("input keyevent 4")
        delay(500)

        screen.ensureDisplay()
        val vd = agent.display.displayId
        DeviceSupport.sh(
            "am start --display $vd -n ${DeviceSupport.TEST_PACKAGE}/${SpillTestActivity::class.java.name}" +
                " --es ${SpillTestActivity.EXTRA_DIALOG} ${DialogSpillTestActivity::class.java.name}",
        )
        val s = DeviceSupport.pollUntil(5_000) {
            runBlocking { screen.snapshot() }.takeIf { it.elements.any { e -> e.name == "open dialog" } }
        }
        assertNotNull("spill page did not come up", s)
        val mainBefore = shell.topTaskId(Display.DEFAULT_DISPLAY)
        val vdBefore = shell.topTaskId(vd)
        val since = SystemClock.uptimeMillis()
        val button = s!!.elements.first { it.name == "open dialog" }
        val r = screen.tapRef(button.ref, s.snapshotId)
        println("tap result: $r")

        // \u4ece\u52a9\u624b\u7684\u8bb0\u5f55\u91cc\u8ba4\u8fd9\u6b21\u5192\u5230\u4e3b\u5c4f\u4e0a\u7684\u5f39\u7a97\u4efb\u52a1(\u632a\u8d70\u540e\u4efb\u52a1\u53f7\u4e0d\u53d8)
        val b = shell.mainArrivals(since)
        val packages = b?.getStringArray(MainScreenWatch.KEY_PACKAGE)
        val tasks = b?.getIntArray(MainScreenWatch.KEY_TASK)
        val dialogTask = packages?.indices?.firstOrNull { packages[it] == DeviceSupport.TEST_PACKAGE }?.let { tasks?.get(it) }
        assertNotNull("no arrival on the main screen was reported for the popup", dialogTask)
        dumpMainWindows("after action")

        // \u8ba9 Orbit \u6709\u673a\u4f1a\u5904\u7406\u8fd9\u6b21\u5192\u5230\u4e3b\u5c4f\u4e0a\u7684\u4efb\u52a1(\u52a8\u4f5c\u91cc\u6ca1\u8d76\u4e0a\u7684,\u8bfb\u5c4f\u65f6\u4f1a\u8865)
        delay(1_500)
        val now = screen.snapshot()
        delay(500)
        val opened = now.opened ?: (r as? com.orbit.assistant.core.screen.uistate.ActionResult.Ok)?.opened
        val stillThere = DeviceSupport.service().windowsOn(Display.DEFAULT_DISPLAY)
            .any { it.root?.packageName?.toString() == DeviceSupport.TEST_PACKAGE }
        println(
            "after: opened=$opened main top=${shell.topTaskId(Display.DEFAULT_DISPLAY)} " +
                "dialogTask=$dialogTask stillOnMain=$stillThere vd top=${shell.topTaskId(vd)} (before $vdBefore, main before $mainBefore)",
        )
        // \u5f39\u7a97\u8fd8\u5728\u4e3b\u5c4f,\u7528\u6237\u80fd\u63a5\u7740\u70b9\u786e\u8ba4
        assertTrue("the dialog was moved off the user's screen", stillThere)
        // Orbit \u7684\u5c4f\u8fd8\u662f\u539f\u6765\u90a3\u4e00\u9875
        assertEquals("Orbit's screen changed", vdBefore, shell.topTaskId(vd))
        assertNotNull("the popup was not reported to the model", opened)
        assertEquals(DeviceSupport.TEST_PACKAGE, opened!!.packageName)
        assertTrue("the popup was reported as pulled back: $opened", !opened.pulledBack && opened.onUserScreen && opened.needsUser)
    }
}
