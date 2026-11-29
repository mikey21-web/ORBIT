package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.runAction
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.TEST_PACKAGE
import com.orbit.assistant.core.cap.phone.sms.SmsLoginMatcher
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.Verification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u673a\u6d4b\u8bd5:\u4e0d\u91cd\u8981\u8282\u70b9\u80fd\u8bfb\u5230\u3001\u7126\u70b9\u53d8\u5316\u7b97\u53d8\u5316\u3001\u63d0\u793a\u8bed\u6709\u6807\u8bb0\u3001\u8f93\u5165\u63a7\u4ef6\u88ab\u6362\u6389\u540e\u4ecd\u80fd\u6838\u5b9e\u3002 */
@RunWith(AndroidJUnit4::class)
class ScreenAccuracyTest {
    private val agent = DeviceSupport.newAgent()
    private val screen get() = agent.screen

    @After
    fun tearDown() = agent.release()

    private suspend fun snapUntil(timeoutMs: Long = 5_000, test: (ScreenSnapshot) -> Boolean): ScreenSnapshot {
        val end = System.currentTimeMillis() + timeoutMs
        var s = screen.snapshot()
        while (!test(s) && System.currentTimeMillis() < end) {
            Thread.sleep(200)
            s = screen.snapshot()
        }
        assertTrue("screen never matched: ${s.packageName} ${s.elements.map { "${it.role}:${it.name}" }}", test(s))
        return s
    }

    private fun ok(r: ActionResult): ActionResult.Ok {
        assertTrue("expected Ok, got $r", r is ActionResult.Ok)
        return r as ActionResult.Ok
    }

    private suspend fun openFields(): ScreenSnapshot {
        DeviceSupport.startTestActivity(agent.display.displayId, FieldsTestActivity::class.java)
        return snapUntil { s -> s.packageName == TEST_PACKAGE && s.elements.any { it.name == "7" } }
    }

    private fun ScreenSnapshot.named(name: String): UiElement = elements.first { it.name == name }

    @Test
    fun smsLoginSnapshotKeepsFullNativeResourceIds() = runBlocking<Unit> {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 30)
        val ordinary = openFields()
        assertEquals("verification_code", ordinary.named("\u7a7a\u8f93\u5165\u6846").resourceId)
        assertEquals(null, ordinary.named("7").resourceId)

        val sms = screen.smsSnapshot(register = true)
        val codeId = "$TEST_PACKAGE:id/verification_code"
        assertEquals(codeId, sms.named("\u7a7a\u8f93\u5165\u6846").resourceId)
        assertEquals("$TEST_PACKAGE:id/send_code", sms.named("7").resourceId)
        assertTrue(SmsLoginMatcher.target(sms, TEST_PACKAGE, codeId))
    }

    @Test
    fun notImportantResultTextIsReadAndItsChangeCounts() = runBlocking<Unit> {
        val s = openFields()
        assertTrue("result text not read: ${s.elements.map { it.name }}", s.elements.any { it.name == "0" })
        val r = ok(screen.tapRef(s.named("7").ref, s.snapshotId))
        assertEquals(true, r.changed)
        snapUntil { snap -> snap.elements.any { it.name == "07" } }
    }

    @Test
    fun focusingAFieldCountsAsChange() = runBlocking<Unit> {
        val s = openFields()
        val r = ok(screen.tapRef(s.named("\u7a7a\u8f93\u5165\u6846").ref, s.snapshotId))
        assertEquals(true, r.changed)
    }

    @Test
    fun hintTextIsMarked() = runBlocking<Unit> {
        val s = openFields()
        val field = s.named("\u70ed\u8bcd\u793a\u4f8b")
        assertTrue("$field", field.editable && field.hint)
        assertFalse(s.named("7").hint)
        assertEquals(Verification.MATCH, ok(screen.typeText(field.ref, s.snapshotId, "\u5496\u5561")).verification)
        val after = snapUntil { snap -> snap.elements.any { it.name == "\u5496\u5561" } }
        assertFalse(after.named("\u5496\u5561").hint)
    }

    @Test
    fun readbackFollowsAReplacedInputView() = runBlocking<Unit> {
        val s = openFields()
        val r = ok(screen.typeText(s.named("\u4f1a\u6362\u7684\u6846").ref, s.snapshotId, "\u5929\u6c14"))
        assertEquals(Verification.MATCH, r.verification)
    }

    @Test
    fun typingIntoAFakeSearchBarTapsItAndUsesTheFocusedField() = runBlocking<Unit> {
        val s = openFields()
        val fake = s.named("\u5047\u641c\u7d22\u6846")
        assertFalse(fake.editable)
        val r = ok(screen.typeText(fake.ref, s.snapshotId, "\u5496\u5561"))
        assertEquals(Verification.MATCH, r.verification)
        assertTrue("${r.hint}", r.hint?.contains("tapped") == true)
        snapUntil { snap -> snap.elements.any { it.editable && it.name == "\u5496\u5561" } }
    }

    @Test
    fun typingIntoAButtonDoesNotTapIt() = runBlocking<Unit> {
        val s = openFields()
        assertEquals(
            ActionResult.Failed("not_editable", "If this is a visible input box, give its point instead."),
            screen.typeText(s.named("7").ref, s.snapshotId, "\u5496\u5561"),
        )
        // \u6ca1\u6709\u70b9\u4e0b\u53bb:\u7ed3\u679c\u4ecd\u662f 0
        assertTrue(screen.snapshot().elements.any { it.name == "0" })
    }

    /** scroll down \u8981\u770b\u5230\u66f4\u4e0b\u9762\u7684\u5185\u5bb9:\u8bbe\u7f6e\u9996\u9875\u539f\u6765\u6700\u4e0b\u9762\u90a3\u4e00\u9879\u5f80\u4e0a\u632a(\u6216\u51fa\u73b0\u4e86\u539f\u6765\u6ca1\u6709\u7684\u9879)\u3002 */
    @Test
    fun scrollDownShowsContentFurtherDown() = runBlocking<Unit> {
        ok(screen.openApp(DeviceSupport.SETTINGS, cold = true))
        val before = snapUntil { s -> s.elements.any { it.clickable && it.name.startsWith("WLAN") } }
        val tools = com.orbit.assistant.core.assembly.toolDispatcher(screen)
        val r = tools.runAction(com.orbit.assistant.core.model.Part.ToolCall("c1", "phone_scroll", """{"direction":"down"}""")).content
        assertEquals(r.toString(), "true", r["changed"].toString())
        assertEquals(r.toString(), "\"up\"", r["fingerMoved"].toString())
        val after = screen.snapshot()
        val newNames = after.elements.map { it.name }.toSet() - before.elements.map { it.name }.toSet()
        val wlan = after.elements.firstOrNull { it.name.startsWith("WLAN") }
        val wlanBefore = before.elements.first { it.name.startsWith("WLAN") }
        assertTrue("content did not move up: new=$newNames", newNames.isNotEmpty() && (wlan == null || wlan.centerY < wlanBefore.centerY))
    }

    /** \u7cfb\u7edf\u8ba1\u7b97\u5668(\u6309 AOSP \u7684\u8ba1\u7b97\u5668\u7c7b\u522b\u627e,\u6ca1\u6709\u5c31\u8df3\u8fc7):\u6309\u6570\u5b57\u540e\u8bfb\u5f97\u5230\u663e\u793a\u533a\u7684\u503c\u3002\u53ea\u5728\u865a\u62df\u5c4f\u4e0a\u7528\u3002 */
    @Test
    fun calculatorDisplayIsRead() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pkg = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
            .let { ctx.packageManager.resolveActivity(it, 0)?.activityInfo?.packageName }
        assumeTrue("no calculator app", pkg != null)
        ok(screen.openApp(pkg!!, cold = true))
        var s = snapUntil(8_000) { snap -> snap.elements.any { it.clickable && it.name == "1" } }
        // \u8ba1\u7b97\u5668\u4f1a\u4fdd\u7559\u4e0a\u6b21\u7684\u8f93\u5165,\u53ea\u8981\u6c42\u6309\u5b8c\u540e\u51fa\u73b0\u4e00\u4e2a\u4ee5 123 \u7ed3\u5c3e\u3001\u4e4b\u524d\u6ca1\u6709\u7684\u663e\u793a\u503c
        val before = s.elements.map { it.name }.toSet()
        for (digit in listOf("1", "2", "3")) {
            val key = s.elements.first { it.clickable && it.name == digit }
            val r = ok(screen.tapRef(key.ref, s.snapshotId))
            assertEquals("tap $digit", true, r.changed)
            s = screen.snapshot()
        }
        // \u663e\u793a\u533a\u53ef\u80fd\u5e26\u5343\u5206\u4f4d\u7b49\u683c\u5f0f,\u53ea\u6bd4\u6570\u5b57
        snapUntil { snap -> snap.elements.any { e -> e.name !in before && e.name.filter(Char::isDigit).endsWith("123") } }
    }
}
