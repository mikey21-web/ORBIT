package com.orbit.assistant.cap.phone.a11y

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.core.screen.uistate.ActionResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u673a\u6d4b\u8bd5:\u7f16\u53f7\u53ea\u5728\u6240\u5c5e\u5feb\u7167\u6709\u6548,\u9875\u9762\u6362\u4e86\u4ee5\u540e\u65e7\u7f16\u53f7\u627e\u4e0d\u56de\u5c31\u662f ref_expired\u3002 */
@RunWith(AndroidJUnit4::class)
class StaleNodeIdTest {
    private val agent = DeviceSupport.newAgent()

    @After
    fun tearDown() = agent.release()

    @Test
    fun oldIdAfterNavigationFails() = runBlocking<Unit> {
        val screen = agent.screen
        assertTrue(screen.openApp(SETTINGS) is ActionResult.Ok)
        val home = DeviceSupport.pollUntil(5_000) {
            runBlocking { screen.snapshot() }.takeIf { s -> s.elements.any { it.clickable && it.name.startsWith("\u84dd\u7259") } }
        }!!
        val bluetooth = home.elements.first { it.clickable && it.name.startsWith("\u84dd\u7259") }
        val wlan = home.elements.first { it.clickable && it.name.startsWith("WLAN") }

        val went = screen.tapRef(wlan.ref, home.snapshotId)
        assertTrue("$went", went is ActionResult.Ok && went.changed == true)
        val page = screen.snapshot()

        // \u9996\u9875\u7684\u300c\u84dd\u7259\u300d\u5728 WLAN \u9875\u91cc\u6ca1\u6709\u5bf9\u5e94\u5143\u7d20
        assertEquals(ActionResult.Failed("ref_expired"), screen.tapRef(bluetooth.ref, home.snapshotId))
        assertEquals(ActionResult.Failed("ref_expired"), screen.tapRef("@e1", "no-such-snapshot"))
        assertEquals(ActionResult.Failed("ref_expired"), screen.tapRef("@e${page.elements.size + 1}", page.snapshotId))
    }
}
