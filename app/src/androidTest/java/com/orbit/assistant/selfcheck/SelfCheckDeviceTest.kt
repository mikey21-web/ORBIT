package com.orbit.assistant.selfcheck

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.about.Diagnostics
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.core.selfcheck.CheckStatus
import com.orbit.assistant.core.selfcheck.SelfCheckReport
import com.orbit.assistant.core.selfcheck.SelfCheckRunner
import com.orbit.assistant.core.selfcheck.SelfCheckState
import com.orbit.assistant.settings.SystemStatusMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a:\u628a\u517c\u5bb9\u6027\u81ea\u68c0\u5b8c\u6574\u8dd1\u4e00\u904d,\u548c\u8bbe\u7f6e\u91cc\u70b9\u300c\u5f00\u59cb\u81ea\u68c0\u300d\u8d70\u7684\u662f\u540c\u4e00\u4e2a [AndroidSelfCheck]\u3002
 * \u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c\u3001Orbit \u7684\u65e0\u969c\u788d\u5f00\u7740;\u62a5\u544a\u6253\u5728 logcat(\u6807\u7b7e OrbitSelfCheck)\u3002\u9ed8\u8ba4\u53ea\u8981\u6c42\u8dd1\u5b8c\u3001\u6bcf\u9879\u90fd\u6709\u7ed3\u8bba;
 * \u5e26 `-e selfcheck.strict true` \u65f6\u8fd8\u8981\u6c42\u6ca1\u6709\u4e00\u9879\u5931\u8d25\u3002
 */
@RunWith(AndroidJUnit4::class)
class SelfCheckDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val strict = InstrumentationRegistry.getArguments().getString("selfcheck.strict") == "true"

    @Test
    fun wholeSelfCheckCompletes() = runBlocking<Unit> {
        // \u548c\u522b\u7684\u771f\u673a\u6d4b\u8bd5\u4e00\u6837\u5148\u5360\u4f4f\u5171\u7528\u7684\u52a9\u624b\u8fde\u63a5\u3001\u4fc3\u4f7f\u65e0\u969c\u788d\u91cd\u7ed1(\u542f\u52a8\u6d4b\u8bd5\u65f6\u7cfb\u7edf\u4f1a\u5f3a\u505c App)
        DeviceSupport.shell()
        DeviceSupport.service()
        val monitor = SystemStatusMonitor(context, PhoneServices.of(context).shellControl)
        val runner = SelfCheckRunner(AndroidSelfCheck(context) { monitor.refresh(); monitor.status.value })
        val s = withContext(Dispatchers.Default) { runner.run() }
        val report = SelfCheckReport.render(s, Diagnostics::sanitize)
        report.lines().forEach { Log.i(TAG, it) }

        assertEquals(SelfCheckState.Phase.Done, s.phase)
        assertTrue(report, s.results.all { it.status.final })
        assertTrue(report, s.elapsedMs < SelfCheckRunner.TOTAL_BUDGET_MS + 30_000)
        if (strict) assertTrue(report, s.results.none { it.status == CheckStatus.Fail })
    }

    private companion object {
        const val TAG = "OrbitSelfCheck"
    }
}
