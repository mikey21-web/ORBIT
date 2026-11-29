package com.orbit.assistant.cap.phone.shell

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.SystemAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u6d4b\u8bd5:\u7cfb\u7edf\u52a8\u4f5c\u7684 intent \u5728\u8fd9\u53f0\u624b\u673a\u4e0a\u6709\u6ca1\u6709 App \u63a5(\u6ca1\u6709\u5c31\u8df3\u8fc7,\u4e0d\u7b97\u5931\u8d25),\u6709\u7684\u8bdd\u6253\u5f00\u95f9\u949f\u5217\u8868\u843d\u5728 Orbit \u7684\u5c4f\u4e0a\u3001
 * \u7528\u6237\u7684\u4e3b\u5c4f\u4e0d\u52a8\u3002\u4e0d\u8bbe\u771f\u7684\u95f9\u949f\u3001\u8ba1\u65f6\u5668,\u4e0d\u5efa\u65e5\u7a0b\u3002
 */
@RunWith(AndroidJUnit4::class)
class SystemActionDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val agent = DeviceSupport.newAgent()

    @After
    fun tearDown() = agent.release()

    private fun handlers(a: SystemAction): List<SystemIntents.Handler> =
        context.packageManager.queryIntentActivities(SystemIntents.toIntent(SystemIntents.spec(a)), PackageManager.MATCH_DEFAULT_ONLY).map {
            SystemIntents.Handler(it.activityInfo.packageName, it.activityInfo.name, it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0)
        }

    @Test
    fun intentsResolveOrAreSkipped() {
        val all = listOf(SystemAction.SetAlarm(9, 40), SystemAction.SetTimer(60), SystemAction.ShowAlarms, SystemAction.AddCalendarEvent("t", 0))
        val resolved = all.associateWith { handlers(it) }
        assumeTrue("no app on this phone takes these actions: $resolved", resolved.values.any { it.isNotEmpty() })
        // \u63a5\u5f97\u4f4f\u7684\u90fd\u80fd\u6311\u51fa\u4e00\u4e2a\u76f4\u63a5\u6307\u5b9a\u7684\u9875\u9762
        for ((a, h) in resolved) if (h.isNotEmpty()) assertTrue("$a", SystemIntents.choose(h, null) in h)
    }

    @Test
    fun alarmListOpensOnOrbitsScreenOnly() = runBlocking<Unit> {
        val h = handlers(SystemAction.ShowAlarms)
        assumeTrue("no clock app takes SHOW_ALARMS", h.isNotEmpty())
        val shell = DeviceSupport.shell()
        val main = DeviceSupport.mainScreenState(shell)
        val r = agent.screen.systemAction(SystemAction.ShowAlarms)
        assertTrue("$r", r.result is ActionResult.Ok)
        assertTrue("${r.handledBy}", r.handledBy in h.map { it.packageName })
        assertEquals(r.handledBy, agent.screen.snapshot().packageName)
        assertEquals(main, DeviceSupport.mainScreenState(shell))
    }
}
