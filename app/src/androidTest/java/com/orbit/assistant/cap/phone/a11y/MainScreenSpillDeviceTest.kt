package com.orbit.assistant.cap.phone.a11y

import android.content.Intent
import android.os.SystemClock
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.TEST_PACKAGE
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.cap.phone.shell.MainScreenWatch
import com.orbit.assistant.core.screen.uistate.ActionResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u6d4b\u8bd5:Orbit \u5c4f\u4e0a\u7684\u9875\u9762\u7ecf\u53e6\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u7684\u670d\u52a1\u6253\u5f00\u53e6\u4e00\u4e2a App(\u548c\u4ece\u540e\u53f0\u6253\u5f00\u4e00\u6837),\u7cfb\u7edf\u628a\u5b83\u653e\u5230\u4e3b\u5c4f;
 * \u70b9\u7684\u90a3\u4e00\u4e0b\u7684\u7ed3\u679c\u8981\u62a5 opened\u3001\u5b83\u8981\u88ab\u632a\u56de Orbit \u7684\u5c4f,\u4e3b\u5c4f\u6700\u4e0a\u9762\u56de\u5230\u539f\u6765\u90a3\u4e2a\u3002
 * \u6253\u5f00\u54ea\u4e2a App \u7531\u4eea\u5668\u53c2\u6570 spillTarget \u6307\u5b9a(\u9ed8\u8ba4\u7cfb\u7edf\u8bbe\u7f6e);\u5b83\u5df2\u7ecf\u6709\u4efb\u52a1\u65f6\u4e0d\u8dd1(\u632a\u8fc7\u6765\u518d\u968f\u5c4f\u9500\u6bc1\u4f1a\u4e22\u6389\u90a3\u4e2a\u4efb\u52a1)\u3002
 * \u88c5\u4e86\u4e24\u4efd\u7684 App \u4f1a\u5148\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a:\u90a3\u4e2a\u95ee\u9898\u4e0d\u632a\u3001\u7559\u5728\u4e3b\u5c4f,\u62a5 picker\u3001onUserScreen,\u4efb\u52a1\u7b49\u7528\u6237\u9009;
 * \u4eea\u5668\u53c2\u6570 pickOption \u7ed9\u4e86\u65f6\u6d4b\u8bd5\u5f53\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009(\u6216 back \u5173\u6389),\u518d\u770b\u9009\u51fa\u6765\u7684\u88ab\u632a\u56de Orbit \u7684\u5c4f\u3001\u62a5\u5f00\u7684\u662f\u54ea\u4e00\u4efd\u3002
 */
@RunWith(AndroidJUnit4::class)
class MainScreenSpillDeviceTest {
    // \u548c\u4efb\u52a1\u91cc\u4e00\u6837,\u5c4f\u7684\u5c3a\u5bf8\u3001\u5bc6\u5ea6\u540c\u4e3b\u5c4f:\u632a\u8fc7\u6765\u7684\u9875\u9762\u4e0d\u5fc5\u56e0\u5c3a\u5bf8\u53d8\u4e86\u91cd\u5efa(\u7cfb\u7edf\u7684\u9009\u62e9\u6846\u91cd\u5efa\u65f6\u4f1a\u81ea\u5df1\u5173\u6389)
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
    private val target = InstrumentationRegistry.getArguments().getString("spillTarget") ?: SETTINGS

    @After
    fun tearDown() {
        // \u6ca1\u632a\u56de\u6765\u65f6,\u628a\u7559\u5728\u4e3b\u5c4f\u4e0a\u7684\u90a3\u4e2a\u632a\u5230 Orbit \u7684\u5c4f,\u968f\u5c4f\u4e00\u8d77\u9500\u6bc1
        val main = shell.topTaskId(Display.DEFAULT_DISPLAY)
        // \u4e2d\u9014\u5931\u8d25\u3001\u95ee\u9898\u8fd8\u7559\u5728\u4e3b\u5c4f\u4e0a:\u6309\u8fd4\u56de\u5173\u6389\u5b83
        screen.userPick.value?.let { p -> if (main >= 0 && shell.packageOfTask(main) == p.packageName) sh("input keyevent 4") }
        if (main >= 0 && shell.packageOfTask(main) == target) shell.moveTask(main, agent.display.displayId)
        agent.release()
    }

    /** \u4eea\u5668\u53c2\u6570 allowExisting=true \u65f6\u4e5f\u8dd1(\u90a3\u4e2a\u4efb\u52a1\u4f1a\u88ab\u632a\u8fc7\u6765\u3001\u968f\u5c4f\u5173\u6389,\u548c\u4ece\u6700\u8fd1\u4efb\u52a1\u91cc\u5212\u6389\u4e00\u6837)\u3002 */
    private fun noTaskYet() {
        if (InstrumentationRegistry.getArguments().getString("allowExisting") == "true") return
        assumeFalse("$target already has a task",
            sh("dumpsys activity recents").lines().any { val l = it.trim(); l.startsWith("* Recent") && " A=" in l && l.substringAfter(" A=").substringAfter(':').startsWith(target) })
    }

    private suspend fun spillPage(): com.orbit.assistant.core.screen.uistate.ScreenSnapshot {
        screen.ensureDisplay()
        sh("am start --display ${agent.display.displayId} -n $TEST_PACKAGE/${SpillTestActivity::class.java.name} --es ${SpillTestActivity.EXTRA_TARGET} $target")
        val s = pollUntil(5_000) { runBlocking { screen.snapshot() }.takeIf { it.elements.any { e -> e.name == "open elsewhere" } } }
        assertNotNull("spill page did not come up", s)
        return s!!
    }

    /** \u5bf9\u7167:\u4e0d\u7ecf Orbit \u7684\u52a8\u4f5c\u3001\u76f4\u63a5\u5f80 Orbit \u7684\u5c4f\u4e0a\u6ce8\u5165\u4e00\u4e0b\u70b9\u6309,\u5f00\u51fa\u6765\u7684\u843d\u5728\u4e3b\u5c4f(\u8fd9\u5c31\u662f\u8981\u4fee\u7684\u73b0\u8c61)\u3002 */
    @Test
    fun withoutTheWatchTheLaunchLandsOnTheMainScreen() = runBlocking<Unit> {
        noTaskYet()
        val s = spillPage()
        val vd = agent.display.displayId
        val mainBefore = shell.topTaskId(Display.DEFAULT_DISPLAY)
        val b = s.elements.first { it.name == "open elsewhere" }
        val vdBefore = shell.topTaskId(vd)
        assertTrue(shell.injectTap(vd, b.centerX, b.centerY))
        val landed = pollUntil(5_000) { shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { it != mainBefore } }
        println("before: main top $mainBefore -> $landed (${landed?.let { shell.packageOfTask(it) }}), Orbit screen top $vdBefore -> ${shell.topTaskId(vd)}")
        assertNotNull("launch did not land on the main screen", landed)
        assertEquals("Orbit's screen changed", vdBefore, shell.topTaskId(vd))
    }

    @Test
    fun appOpenedOnTheMainScreenIsPulledBack() = runBlocking<Unit> {
        noTaskYet()
        val s = spillPage()
        val vd = agent.display.displayId
        val mainBefore = shell.topTaskId(Display.DEFAULT_DISPLAY)
        val button = s.elements.first { it.name == "open elsewhere" }
        val r = screen.tapRef(button.ref, s.snapshotId)
        assertTrue("expected Ok, got $r", r is ActionResult.Ok)
        val opened = (r as ActionResult.Ok).opened
        assertNotNull("tap did not report opened: $r", opened)
        val now = screen.snapshot()
        println("spill result: $r; on Orbit's screen (${now.packageName}): ${now.elements.filter { it.clickable }.map { it.name }}")
        if (!opened!!.picker) {
            assertTrue("not pulled back: $opened", opened.pulledBack)
            assertEquals(target, shell.packageOfTask(shell.topTaskId(vd)))
            assertEquals("main screen top did not come back", mainBefore, pollUntil(3_000) { shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { it == mainBefore } })
            return@runBlocking
        }
        // \u7cfb\u7edf\u5728\u7528\u6237\u5c4f\u4e0a\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a:\u4e0d\u632a\u3001\u4e0d\u91cd\u5f00,\u7559\u5728\u4e3b\u5c4f\u7b49\u7528\u6237\u9009
        assertTrue("question was moved: $opened", !opened.pulledBack && opened.onUserScreen)
        val chooserTask = shell.topTaskId(Display.DEFAULT_DISPLAY)
        assertEquals("question is not on the main screen", opened.packageName, shell.packageOfTask(chooserTask))
        assertNotNull("run is not waiting for the user", screen.userPick.value)
        assertEquals("Orbit's screen changed", SpillTestActivity::class.java.name, shell.topActivity(vd))
        // \u4eea\u5668\u53c2\u6570 pickOption=<\u7b2c\u51e0\u4e2a,\u4ece 0 \u8d77> \u6216 back:\u8fd9\u65f6\u6d4b\u8bd5\u5f53\u7528\u6237,\u5728\u4e3b\u5c4f\u4e0a\u70b9\u90a3\u4e2a\u9009\u9879(\u6216\u6309\u8fd4\u56de\u5173\u6389\u95ee\u9898)
        val pick = InstrumentationRegistry.getArguments().getString("pickOption") ?: return@runBlocking
        if (pick == "back") sh("input keyevent 4")
        else {
            val label = r.chooser?.options?.firstOrNull()?.label
            val nodes = ScreenReader.contentWindows(DeviceSupport.service().windowsOn(Display.DEFAULT_DISPLAY))
                .filter { it.root?.packageName?.toString() == opened.packageName }
                .flatMap { w -> ScreenReader.read(listOf(w), agent.display.width, agent.display.height).entries.map { it.element } }
                .filter { it.clickable && it.name == label }
            val option = nodes.getOrNull(pick.toInt())
            assertNotNull("no option $pick: ${nodes.map { it.name }}", option)
            sh("input tap ${option!!.centerX} ${option.centerY}")
        }
        val settled = screen.awaitUserPick()
        // \u9009\u51fa\u6765\u7684\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406:\u8fd9\u65f6\u6d4b\u8bd5\u5f53\u7528\u6237\u70b9\u4e86\u7ee7\u7eed
        if (settled is AndroidScreen.PickResult.NeedsUser) screen.afterUserStep(settled)
        val after = screen.snapshot()
        val top = shell.topTaskId(vd)
        println("after the user ($pick): $settled; opened=${after.opened}; Orbit's screen top ${shell.packageOfTask(top)} user ${shell.userOfTask(top)}; " +
            "main top ${shell.topTaskId(Display.DEFAULT_DISPLAY)} (before $mainBefore)")
        if (pick == "back") assertTrue("not reported closed: ${after.opened}", after.opened?.closed == true)
        else {
            assertTrue("not pulled back: ${after.opened}", after.opened?.pulledBack == true && (after.opened?.inProfile != null || after.opened?.byUser == true))
            assertEquals(target, shell.packageOfTask(top))
        }
        assertEquals("main screen top did not come back", mainBefore, pollUntil(3_000) { shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { it == mainBefore } })
    }

    /** \u771f\u5b9e\u4efb\u52a1\u6808\u91cc\u5148\u56de\u684c\u9762\u3001\u518d\u6253\u5f00 App\uff1a\u5373\u4f7f\u6ca1\u6709\u8bed\u4e49\u70b9\u51fb\uff0c\u8fd9\u6761\u7528\u6237\u5bfc\u822a\u4e5f\u4e0d\u80fd\u5224\u6210 Agent \u5916\u6ea2\u3002 */
    @Test
    fun returningHomeBeforeOpeningAnAppIsUserNavigation() = runBlocking<Unit> {
        noTaskYet()
        val pm = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
        val homeApps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet()
        assertTrue("no home handler", homeApps.isNotEmpty())
        val ownPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
        sh("am start --display 0 -n $ownPackage/com.orbit.assistant.ui.MainActivity")
        assertNotNull("Orbit did not come to the main screen", pollUntil(3_000) {
            shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { shell.packageOfTask(it) == ownPackage }
        })
        val topBefore = shell.topTaskId(Display.DEFAULT_DISPLAY)
        val since = SystemClock.uptimeMillis()
        shell.watchMainScreen(6_000)
        sh("am start --display 0 -a ${Intent.ACTION_MAIN} -c ${Intent.CATEGORY_HOME}")
        assertNotNull("home did not come to the front", pollUntil(3_000) {
            shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { shell.packageOfTask(it) in homeApps }
        })
        val launch = pm.getLaunchIntentForPackage(target)
        assertNotNull("no launcher activity for $target", launch)
        sh("am start --display 0 -n ${launch!!.component!!.flattenToShortString()}")
        assertNotNull("target did not come to the front", pollUntil(3_000) {
            shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { shell.packageOfTask(it) == target }
        })

        val arrivals = arrivalsSince(since)
        assertTrue("home navigation was not recorded", arrivals.any { it.packageName in homeApps })
        val verdicts = MainScreenSpill.decide(arrivals, since, 6_000, topBefore,
            homeApps + InstrumentationRegistry.getInstrumentation().targetContext.packageName, emptyList(), homeApps)
        assertTrue("user-opened app was judged an agent spill: $verdicts", verdicts.none { it.arrival.packageName == target })
    }

    private fun arrivalsSince(since: Long): List<MainScreenSpill.Arrival> {
        val b = shell.mainArrivals(since)
        assertNotNull("no main-screen arrivals", b)
        val tasks = b!!.getIntArray(MainScreenWatch.KEY_TASK)!!
        val packages = b.getStringArray(MainScreenWatch.KEY_PACKAGE)!!
        val users = b.getIntArray(MainScreenWatch.KEY_USER)!!
        val at = b.getLongArray(MainScreenWatch.KEY_AT)!!
        val from = b.getIntArray(MainScreenWatch.KEY_FROM)!!
        val same = b.getBooleanArray(MainScreenWatch.KEY_SAME_TASK)!!
        val standard = b.getBooleanArray(MainScreenWatch.KEY_STANDARD)!!
        val now = b.getIntArray(MainScreenWatch.KEY_NOW)!!
        return tasks.indices.map { i ->
            MainScreenSpill.Arrival(tasks[i], packages[i], users[i], at[i], from[i], same[i], standard[i], now[i])
        }
    }
}
