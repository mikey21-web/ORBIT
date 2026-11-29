package com.orbit.assistant.cap.phone.shell

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.SystemPickers
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.tool.LinkPolicy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u673a:\u767d\u540d\u5355\u91cc\u7684\u8bbe\u7f6e\u9875\u90fd\u80fd\u5728 Agent \u7684\u5c4f\u4e0a\u6253\u5f00,\u4e3b\u5c4f\u4e0d\u53d7\u5f71\u54cd;\u6ca1\u6709 App \u80fd\u6253\u5f00\u7684\u94fe\u63a5\u8fd4\u56de 5\u3002 */
@RunWith(AndroidJUnit4::class)
class OpenLinkDeviceTest {
    private val agent = DeviceSupport.newAgent()

    @After
    fun tearDown() = agent.release()

    @Test
    fun everySettingsActionOpensOnAgentDisplay() = runBlocking<Unit> {
        val shell = DeviceSupport.shell()
        val settings = SystemPickers.settingsPackage(InstrumentationRegistry.getInstrumentation().targetContext.packageManager)
        assertNotNull("no settings app on this device", settings)
        val main = DeviceSupport.mainScreenState(shell)
        val failed = mutableListOf<String>()
        for (action in LinkPolicy.SETTINGS_ACTIONS.sorted()) {
            val uri = if (action == LinkPolicy.APP_DETAILS) "package:${DeviceSupport.TEST_PACKAGE}" else null
            val r = agent.screen.openLink(action, uri, null)
            // \u67d0\u4e9b\u7cfb\u7edf\u62ff\u6389\u4e86\u4e2a\u522b\u539f\u7248\u8bbe\u7f6e\u9875:\u89e3\u6790\u4e0d\u5230\u7b97\u964d\u7ea7,\u4e0d\u7b97\u5931\u8d25;\u6253\u5f00\u4e86\u5c31\u5fc5\u987b\u843d\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc
            if (r is ActionResult.Failed && r.reason == "link_unresolved") continue
            val top = agent.screen.snapshot().packageName
            if (r !is ActionResult.Ok || top != settings) failed += "$action -> $r on $top"
            assertEquals("main screen changed after $action", main, DeviceSupport.mainScreenState(shell))
        }
        assertTrue(failed.joinToString("\n"), failed.isEmpty())
    }

    @Test
    fun unresolvableUriReturns5() {
        val shell = DeviceSupport.shell()
        val id = agent.display.displayId
        assertEquals(ShellService.START_UNRESOLVED, shell.startView(id, null, "orbit-no-such-scheme://page/1", null))
        assertEquals(ShellService.START_UNRESOLVED, shell.startView(id, null, "https://example.com/", "com.orbit.assistant.no.such.app"))
        // \u5916\u58f3\u4fa7\u518d\u67e5\u4e00\u6b21:\u7ed5\u8fc7\u5206\u53d1\u5668\u76f4\u63a5\u8c03\u4e5f\u6253\u4e0d\u5f00
        assertEquals(ShellService.START_INVALID_LINK, shell.startView(id, null, "tel:10086", null))
        val r = runBlocking { agent.screen.openLink(null, "orbit-no-such-scheme://page/1", null) }
        assertEquals(ActionResult.Failed("link_unresolved"), r)
    }
}
