package com.orbit.assistant.cap.phone.shell

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.core.screen.uistate.ActionResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a:\u6709\u80fd\u7528\u7684\u53e6\u4e00\u4efd\u7528\u6237(\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599)\u65f6,\u628a\u88c5\u5728\u90a3\u91cc\u7684\u4e00\u4e2a App \u5f00\u5230 Orbit \u7684\u5c4f\u4e0a,\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u5c5e\u4e8e\u90a3\u4efd\u7528\u6237,\u4e3b\u5c4f\u4e0d\u53d8\u3002
 * \u8981\u6d4b\u54ea\u4e00\u4e2a\u7531\u53c2\u6570\u5b9a:`-Pandroid.testInstrumentationRunnerArguments.copyPackage=<\u5305\u540d>`(\u53ef\u518d\u7ed9 copyUser=<\u7528\u6237\u7f16\u53f7>);
 * \u4e0d\u7ed9\u5c31\u7528\u5217\u51fa\u7684\u7b2c\u4e00\u4efd\u3002\u7cfb\u7edf\u5148\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u65f6,\u7531\u6253\u5f00\u90a3\u4e00\u6b65\u81ea\u5df1\u70b9\u9009\u9879\u3001\u8ba4\u51fa\u8981\u7684\u90a3\u4efd\u3002
 * \u6ca1\u6709\u53e6\u4e00\u4efd\u7528\u6237\u3001\u6216\u90a3\u91cc\u6ca1\u6709\u8981\u7684 App \u65f6\u8df3\u8fc7\u3002\u53ea\u6253\u5f00,\u4e0d\u5728 App \u91cc\u505a\u4efb\u4f55\u64cd\u4f5c\u3002
 */
@RunWith(AndroidJUnit4::class)
class AppCopyDeviceTest {
    private val agent = DeviceSupport.newAgent()

    @After
    fun tearDown() = agent.release()

    @Test
    fun launchesTheCopyInItsUserOnOrbitsDisplay() = runBlocking<Unit> {
        val shell = DeviceSupport.shell()
        val users = shell.appCopyUsers()?.getIntArray(ShellService.KEY_COPY_USERS)
        assumeTrue("no usable other user on this device: ${shell.appCopyUsers()?.getString(ShellService.KEY_COPY_SUMMARY)}", users != null && users.isNotEmpty())
        val args = InstrumentationRegistry.getArguments()
        val wantPackage = args.getString("copyPackage")
        val wantUser = args.getString("copyUser")?.toIntOrNull()
        val copies = agent.screen.appCopies()
        val copy = copies.firstOrNull { (wantPackage == null || it.packageName == wantPackage) && (wantUser == null || it.userId == wantUser) }
        assumeTrue("no such copy (asked for ${wantPackage ?: "any"} in user ${wantUser ?: "any"}); listed: $copies", copy != null)
        copy!!
        val main = DeviceSupport.mainScreenState(shell)
        val r = agent.screen.openAppCopy(copy.packageName, copy.userId)
        assertTrue("open ${copy.packageName} in user ${copy.userId}: $r", r is ActionResult.Ok)
        r as ActionResult.Ok
        assertEquals("result must say which copy is showing: $r", copy.userId, r.profileUser)
        val top = shell.topTaskId(agent.display.displayId)
        assertEquals(copy.packageName, shell.packageOfTask(top))
        assertEquals(copy.userId, shell.userOfTask(top))
        assertEquals(copy.userId, agent.screen.target.value?.userId)
        assertEquals("main screen changed", main, DeviceSupport.mainScreenState(shell))
        // \u4e0d\u5728\u80fd\u7528\u4e4b\u5217\u7684\u7528\u6237\u4e00\u5f8b\u4e0d\u542f\u52a8
        assertEquals(ShellService.START_USER_NOT_ALLOWED, shell.startAppInUser(agent.display.displayId, copy.packageName, 99_999, false))
    }
}
