package com.orbit.assistant.cap.phone.a11y

import android.hardware.display.DisplayManager
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.cap.phone.shell.ShellService
import com.orbit.assistant.core.device.shell.HelperHandoff
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.Verification
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** \u8d70\u4e00\u904d\u771f\u5b9e\u7684\u5185\u7f6e\u52a9\u624b\u3001\u865a\u62df\u5c4f\u548c\u65e0\u969c\u788d\u8def\u5f84,\u4e0d\u7528\u6a21\u578b,\u4e5f\u4e0d\u5f80\u5916\u53d1\u6d88\u606f\u3002 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 31, maxSdkVersion = 32)
class LegacyPhoneDeviceTest {
    @Test
    fun usbHelperOpensReadsAndTypesOnLegacyDisplay() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val phone = PhoneServices.of(context)
        val script = File(context.getExternalFilesDir(null), HelperHandoff.USB_SCRIPT)
        if (phone.hub.shell.value == null) {
            phone.shellManager.usbScript.refresh()
            assertNotNull("USB helper script", DeviceSupport.pollUntil(5_000) {
                script.takeIf { it.exists() && it.readText().contains(context.applicationInfo.sourceDir) }
            })
            DeviceSupport.sh("sh ${script.absolutePath}")
        }
        val shell = withTimeoutOrNull(15_000) { phone.hub.shell.filterNotNull().first() }
            ?: error("USB helper did not hand off: ${phone.shellControl.status.value}")
        assertEquals(2000, shell.identity()[0])

        val display = AgentDisplay(shell, 720, 1600, 320, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java))
        try {
            val shown = context.getSystemService(DisplayManager::class.java).getDisplay(display.displayId)
            assertEquals("legacy display must be public", 0, shown.flags and Display.FLAG_PRIVATE)
            val testPackage = instrumentation.context.packageName
            assertEquals("launch test app", ShellService.START_OK, shell.startApp(display.displayId, testPackage))
            assertNotNull("rendered frame", DeviceSupport.pollUntil(5_000) { display.latestFramePng() })
            val service = withTimeoutOrNull(15_000) { ScreenAccessibility.instance.filterNotNull().first() }
                ?: error("Helper/display work but accessibility service is not connected")
            val screen = AndroidScreen(service, shell, DeviceSupport.ready(display))
            DeviceSupport.sh("am start --display ${display.displayId} -n $testPackage/${FieldsTestActivity::class.java.name}")
            val snapshot = DeviceSupport.pollUntil(5_000) {
                runBlocking { screen.snapshot() }.takeIf { s -> s.elements.any { it.editable } }
            }
            assertNotNull("test fields readable", snapshot)
            assertEquals(testPackage, snapshot!!.packageName)
            val reveal = snapshot.elements.first { it.name == "\u5047\u641c\u7d22\u6846" && it.clickable }
            val tapped = screen.tapRef(reveal.ref, snapshot.snapshotId)
            assertTrue("tap result: $tapped", tapped is ActionResult.Ok)
            val revealed = screen.snapshot()
            val field = revealed.elements.first { it.editable && it.name == "\u771f\u6b63\u7684\u8f93\u5165\u6846" }
            val typed = screen.typeText(field.ref, revealed.snapshotId, "Orbit \u517c\u5bb9\u8f93\u5165\u6d4b\u8bd5")
            assertTrue("type result: $typed", typed is ActionResult.Ok)
            assertEquals(Verification.MATCH, (typed as ActionResult.Ok).verification)
            val after = screen.snapshot()
            assertTrue(after.elements.any { it.editable && it.name == "Orbit \u517c\u5bb9\u8f93\u5165\u6d4b\u8bd5" })
        } finally {
            display.release()
        }
    }
}
