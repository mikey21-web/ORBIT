package com.orbit.assistant.cap.phone.a11y

import android.accounts.AccountManager
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.shell.MainScreenWatch
import com.orbit.assistant.core.screen.uistate.ActionResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u6d4b\u8bd5:\u6d4b\u8bd5\u5305\u4e34\u65f6\u767b\u8bb0\u6210\u8d26\u53f7\u8ba4\u8bc1\u5668(\u89c1 TestAuthenticatorService,\u6e05\u5355\u91cc\u9ed8\u8ba4\u5173\u7740,\u8fd9\u91cc\u6253\u5f00\u3001\u6d4b\u5b8c\u5173\u6389),
 * \u6d4b\u8bd5\u5305\u6ca1\u6709\u684c\u9762\u56fe\u6807,\u5c31\u548c\u7cfb\u7edf\u7684\u8d26\u53f7\u767b\u5f55\u670d\u52a1\u4e00\u6837\u3002\u5b83\u7684\u6574\u5c4f\u767b\u5f55\u9875\u6ca1\u6709\u5bf9\u8bdd\u6846\u4e3b\u9898\u3001\u6ca1\u6709\u5bc6\u7801\u6846\u3001\u4e5f\u6ca1\u6709
 * excludeFromRecents,\u5f62\u72b6\u4e0a\u548c\u666e\u901a App \u9875\u9762\u4e00\u6837;\u53ea\u6709\u300c\u6240\u5728\u7684\u5305\u662f\u6ca1\u6709\u684c\u9762\u56fe\u6807\u7684\u8d26\u53f7\u8ba4\u8bc1\u5668\u300d\u8fd9\u6761\u80fd\u8ba4\u51fa\u5b83
 * \u8981\u7528\u6237\u4eb2\u624b\u5904\u7406,\u5e94\u8be5\u7559\u5728\u4e3b\u5c4f,\u4e0d\u80fd\u88ab\u632a\u5230 Orbit \u7684\u5c4f\u4e0a\u3002
 */
@RunWith(AndroidJUnit4::class)
class AuthSpillDeviceTest {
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

    private val authenticatorService = "${DeviceSupport.TEST_PACKAGE}/${TestAuthenticatorService::class.java.name}"

    @After
    fun tearDown() {
        val main = shell.topTaskId(Display.DEFAULT_DISPLAY)
        if (main >= 0 && shell.packageOfTask(main) == DeviceSupport.TEST_PACKAGE) DeviceSupport.sh("input keyevent 4")
        // \u5173\u56de\u53bb,\u7b49\u5b83\u4ece\u8ba4\u8bc1\u5668\u8868\u91cc\u4e0b\u53bb:\u522b\u7684\u632a\u56de\u6d4b\u8bd5\u91cc\u6d4b\u8bd5\u5305\u7684\u9875\u9762\u4e0d\u80fd\u88ab\u5f53\u6210\u8d26\u53f7\u767b\u5f55\u9875
        DeviceSupport.sh("pm disable $authenticatorService")
        DeviceSupport.pollUntil(10_000) { (!testAuthenticatorListed()).takeIf { it } }
        agent.release()
    }

    private fun testAuthenticatorListed(): Boolean {
        val am = AccountManager.get(InstrumentationRegistry.getInstrumentation().targetContext)
        return runCatching { am.authenticatorTypes.any { it.packageName == DeviceSupport.TEST_PACKAGE } }.getOrDefault(false)
    }

    /** \u6253\u5f00\u6d4b\u8bd5\u5305\u7684\u8ba4\u8bc1\u5668,\u7b49\u5b83\u51fa\u73b0\u5728\u7cfb\u7edf\u7684\u8d26\u53f7\u8ba4\u8bc1\u5668\u8868\u91cc,\u8fd9\u6761\u7528\u4f8b\u624d\u6709\u610f\u4e49\u3002 */
    private fun registerTestAuthenticator(): Boolean {
        DeviceSupport.sh("pm enable $authenticatorService")
        return DeviceSupport.pollUntil(10_000) { testAuthenticatorListed().takeIf { it } } == true
    }

    /** \u6d4b\u8bd5\u5305\u6ca1\u6709 LAUNCHER \u5165\u53e3(\u6e05\u5355\u91cc\u6ca1\u6709),\u5224\u636e\u8981\u7684\u6b63\u662f\u8fd9\u4e00\u6761\u3002 */
    private fun testPackageHasNoLauncher(): Boolean {
        val pm = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
        val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(DeviceSupport.TEST_PACKAGE)
        return pm.queryIntentActivities(launcher, 0).isEmpty()
    }

    @Test
    fun authenticatorFullScreenPageStaysOnTheMainScreen() = runBlocking<Unit> {
        assertTrue("the test package has a launcher entry", testPackageHasNoLauncher())
        assertTrue("the test package is not registered as an account authenticator", registerTestAuthenticator())
        screen.ensureDisplay()
        val vd = agent.display.displayId
        DeviceSupport.sh(
            "am start --display $vd -n ${DeviceSupport.TEST_PACKAGE}/${SpillTestActivity::class.java.name}" +
                " --es ${SpillTestActivity.EXTRA_AUTH} ${FullScreenAuthTestActivity::class.java.name}",
        )
        val s = DeviceSupport.pollUntil(5_000) {
            runBlocking { screen.snapshot() }.takeIf { it.elements.any { e -> e.name == "open auth" } }
        }
        assertNotNull("spill page did not come up", s)
        val vdBefore = shell.topTaskId(vd)
        val since = android.os.SystemClock.uptimeMillis()
        val button = s!!.elements.first { it.name == "open auth" }
        val r = screen.tapRef(button.ref, s.snapshotId)
        println("tap result: $r")

        // \u670d\u52a1\u7684\u8fdb\u7a0b\u53ef\u80fd\u662f\u51b7\u7684,\u5f39\u7a97\u4f1a\u665a\u4e00\u4e24\u79d2\u624d\u51fa\u6765;\u7b49\u5b83\u8fdb\u4e86\u52a9\u624b\u7684\u8bb0\u5f55
        val b = DeviceSupport.pollUntil(5_000) {
            val arr = shell.mainArrivals(since)
            val pkgs = arr?.getStringArray(MainScreenWatch.KEY_PACKAGE)
            if (pkgs?.contains(DeviceSupport.TEST_PACKAGE) == true) arr else null
        }
        assertNotNull("no arrival on the main screen was reported for the auth page", b)
        delay(500)
        val now = screen.snapshot()
        delay(500)
        val opened = now.opened ?: (r as? ActionResult.Ok)?.opened
        val stillThere = DeviceSupport.service().windowsOn(Display.DEFAULT_DISPLAY)
            .any { it.root?.packageName?.toString() == DeviceSupport.TEST_PACKAGE }
        println("after: opened=$opened stillOnMain=$stillThere vd top=${shell.topTaskId(vd)} (before $vdBefore)")
        assertTrue("the authenticator page was moved off the user's screen", stillThere)
        assertEquals("Orbit's screen changed", vdBefore, shell.topTaskId(vd))
        assertNotNull("the auth page was not reported to the model", opened)
        assertTrue("the auth page was reported as pulled back: $opened",
            !opened!!.pulledBack && opened.onUserScreen && opened.needsUser)
    }
}
