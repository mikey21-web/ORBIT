package com.orbit.assistant.cap.phone.a11y

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.TEST_PACKAGE
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.ScreenState
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.Verification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u673a\u6d4b\u8bd5:\u5728 Agent \u865a\u62df\u5c4f\u4e0a\u7528\u7cfb\u7edf\u8bbe\u7f6e\u9a8c\u8bc1\u8bfb\u5c4f\u3001\u64cd\u4f5c\u548c\u5404\u9879\u6838\u5b9e\u673a\u5236\u3002 */
@RunWith(AndroidJUnit4::class)
class AndroidScreenTest {
    private val agent = DeviceSupport.newAgent()
    private val screen get() = agent.screen

    @After
    fun tearDown() = agent.release()

    private suspend fun openSettings(): ScreenSnapshot {
        val r = screen.openApp(SETTINGS)
        assertTrue("openApp: $r", r is ActionResult.Ok)
        assertNull((r as ActionResult.Ok).appSwitched)
        return snapUntil { s -> s.elements.any { it.name.startsWith("WLAN") && it.clickable } }
    }

    private suspend fun snapUntil(timeoutMs: Long = 5_000, test: (ScreenSnapshot) -> Boolean): ScreenSnapshot {
        val end = System.currentTimeMillis() + timeoutMs
        var s = screen.snapshot()
        while (!test(s) && System.currentTimeMillis() < end) {
            Thread.sleep(200)
            s = screen.snapshot()
        }
        assertTrue("screen never matched: ${s.elements.map { it.name }}", test(s))
        return s
    }

    private fun ScreenSnapshot.clickable(prefix: String): UiElement =
        elements.first { it.clickable && it.name.startsWith(prefix) }

    private fun ok(r: ActionResult): ActionResult.Ok {
        assertTrue("expected Ok, got $r", r is ActionResult.Ok)
        return r as ActionResult.Ok
    }

    @Test
    fun systemCommandUsesTaskDisplayAndKeepsMainScreen() = runBlocking<Unit> {
        val shell = DeviceSupport.shell()
        val main = DeviceSupport.mainScreenState(shell)
        screen.ensureDisplay()
        val blank = screen.snapshot()
        assertNull(blank.packageName)
        assertFalse(blank.hasWindow)
        val command = screen.systemCommand("printf '%s' \"\$ORBIT_DISPLAY_ID\"")
        assertNotNull(command)
        assertEquals(0, command!!.exitCode)
        assertEquals(agent.display.displayId.toString(), command.output)
        assertEquals(main, DeviceSupport.mainScreenState(shell))
    }

    @Test
    fun opensAndReadsSettings() = runBlocking<Unit> {
        val s = openSettings()
        assertEquals(SETTINGS, s.packageName)
        assertEquals(720, s.width); assertEquals(1600, s.height)
        assertTrue(s.snapshotId.isNotBlank())
        assertFalse(s.protected)
        s.elements.forEachIndexed { i, e ->
            assertEquals("@e${i + 1}", e.ref)
            assertTrue("$e", e.bounds.size == 4 && e.bounds.all { it in 0..999 })
            assertTrue("$e", e.centerX in 0 until 720 && e.centerY in 0 until 1600)
        }
        assertNotNull(screen.screenshotPng())
        assertEquals(ScreenState.NORMAL, screen.checkScreen().state)
    }

    @Test
    fun tapReportsChangedAndUnchanged() = runBlocking<Unit> {
        val s = openSettings()
        // \u6807\u9898\u6587\u5b57\u4e0d\u53ef\u70b9,\u70b9\u4e0a\u53bb\u9875\u9762\u4e0d\u53d8
        val title = s.elements.first { !it.clickable && !it.editable && !it.scrollable && it.name == "\u8bbe\u7f6e" }
        val miss = ok(screen.tapXY(title.centerX, title.centerY))
        assertEquals(false, miss.changed)

        val hit = ok(screen.tapRef(s.clickable("WLAN").ref, s.snapshotId))
        assertEquals(true, hit.changed)
        assertFalse(hit.relocated)

        assertEquals(true, ok(screen.back()).changed)
    }

    @Test
    fun staleRefRelocatesAfterMinorChange() = runBlocking<Unit> {
        val old = openSettings()
        // \u5c4f\u5e55\u4e2d\u90e8\u4e00\u4e2a\u6709\u540d\u5b57\u3001\u540d\u5b57\u552f\u4e00\u7684\u53ef\u70b9\u6761\u76ee
        val target = old.elements.first { e ->
            e.clickable && e.name.isNotBlank() && e.centerY in 800..1300 && old.elements.count { it.clickable && it.name == e.name } == 1
        }
        // \u6162\u6162\u5f80\u4e0a\u62d6\u4e00\u5c0f\u6bb5,\u754c\u9762\u8f7b\u5fae\u632a\u52a8;\u518d\u8bfb\u4e00\u6b21\u5c4f,\u65e7\u5feb\u7167\u5c31\u8fc7\u671f\u4e86
        ok(screen.swipe(360, 1000, 360, 960))
        val now = screen.snapshot()
        val moved = now.elements.first { it.clickable && it.name == target.name }
        assertTrue("moved too far: $target -> $moved", kotlin.math.abs(moved.centerY - target.centerY) < 100)

        val r = ok(screen.tapRef(target.ref, old.snapshotId))
        assertTrue(r.relocated)
        assertEquals(true, r.changed)
        snapUntil { s -> s.elements.none { it.name.startsWith("WLAN") && it.clickable } }
    }

    @Test
    fun typeTextVerifiesReadback() = runBlocking<Unit> {
        val s = openSettings()
        val field = s.elements.first { it.editable }
        val r = ok(screen.typeText(field.ref, s.snapshotId, "\u84dd\u7259"))
        assertEquals(r.toString(), Verification.MATCH, r.verification)
        val after = snapUntil { snap -> snap.elements.any { it.editable && it.name == "\u84dd\u7259" } }

        ok(screen.clearText(after.elements.first { it.editable }.ref, after.snapshotId))
        snapUntil { snap -> snap.elements.none { it.editable && it.name == "\u84dd\u7259" } }
    }

    @Test
    fun typeTextWithoutFocusFails() = runBlocking<Unit> {
        openSettings()
        val r = screen.typeText(null, null, "WLAN")
        assertEquals(ActionResult.Failed("no_focus"), r)
    }

    @Test
    fun peekDoesNotRegisterRefsAndReportsFocus() = runBlocking<Unit> {
        val s = openSettings()
        val p = screen.peek()
        val wlan = p.elements.first { it.clickable && it.name.startsWith("WLAN") }
        // peek \u7684\u8bfb\u5c4f\u4e0d\u8fdb\u7f16\u53f7\u767b\u8bb0\u8868
        assertEquals(ActionResult.Failed("ref_expired"), screen.tapRef(wlan.ref, p.snapshotId))
        val search = s.elements.first { it.editable || it.name.contains("\u641c\u7d22") }
        ok(screen.tapRef(search.ref, s.snapshotId))
        // \u641c\u7d22\u6846\u62ff\u5230\u8f93\u5165\u7126\u70b9\u540e,\u8bfb\u5c4f\u6807\u51fa focused
        assertNotNull("no focused field", pollUntil(5_000) { runBlocking { screen.peek() }.elements.firstOrNull { it.editable && it.focused } })
    }

    @Test
    fun typeTextInSearch() = runBlocking<Unit> {
        val s = openSettings()
        val search = s.elements.first { it.editable || it.name.contains("\u641c\u7d22") }
        ok(screen.tapRef(search.ref, s.snapshotId))
        // \u641c\u7d22\u9875\u7684\u8f93\u5165\u6846\u62ff\u5230\u7126\u70b9\u540e\u76f4\u63a5\u5f80\u7126\u70b9\u6846\u91cc\u6253\u5b57
        val typed = pollUntil(5_000) {
            runBlocking { screen.typeText(null, null, "WLAN") }.takeIf { it is ActionResult.Ok }
        }
        assertNotNull("no focused search field", typed)
        assertEquals(Verification.MATCH, (typed as ActionResult.Ok).verification)
        snapUntil { snap -> snap.elements.any { it.editable && it.name == "WLAN" } }
    }

    @Test
    fun appSwitchDetected() = runBlocking<Unit> {
        openSettings()
        DeviceSupport.startTestActivity(agent.display.displayId, PlainTestActivity::class.java)
        snapUntil { it.packageName == TEST_PACKAGE }
        val r = ok(screen.tapXY(360, 1400))
        assertEquals(TEST_PACKAGE, r.appSwitched)
    }

    @Test
    fun checkScreenDiagnosesBlankAndSecureCapture() = runBlocking<Unit> {
        val blank = screen.checkScreen()
        assertEquals(ScreenState.BLANK, blank.state)
        assertFalse(blank.needsHuman)

        DeviceSupport.startTestActivity(agent.display.displayId, SecureTestActivity::class.java)
        snapUntil { s -> s.packageName == TEST_PACKAGE && s.elements.any { it.name == "secure page" } }
        // \u865a\u62df\u5c4f\u4e0a\u5b89\u5168\u7a97\u53e3\u5408\u6210\u51fa\u6765\u662f\u9ed1\u7684,\u4f46\u9ed1\u50cf\u7d20\u533a\u5206\u4e0d\u4e86\u300c\u9632\u622a\u5c4f\u300d\u548c\u300c\u6ca1\u5408\u6210\u51fa\u5185\u5bb9\u300d:
        // \u53ea\u62a5\u753b\u9762\u4e0d\u53ef\u7528;\u6811\u8bfb\u5f97\u5230(secure page)\u5c31\u8d70\u63a7\u4ef6,\u4e0d\u7528\u4eba\u63a5\u7ba1
        val check = pollUntil(5_000) {
            runBlocking { screen.checkScreen() }.takeIf { it.state == ScreenState.CAPTURE_UNAVAILABLE }
        }
        assertNotNull("secure page was not diagnosed as capture unavailable", check)
        assertFalse(check!!.needsHuman)
        assertEquals(TEST_PACKAGE, check.currentApp)
    }

    @Test
    fun tapNavigatesIntoWlan() = runBlocking<Unit> {
        val shell = DeviceSupport.shell()
        val main = DeviceSupport.mainScreenState(shell)
        val s = openSettings()
        val r = ok(screen.tapRef(s.clickable("WLAN").ref, s.snapshotId))
        assertEquals(true, r.changed)
        val wlan = snapUntil { snap -> snap.elements.any { it.role == "Switch" } }
        assertTrue(wlan.elements.any { it.name == "WLAN" && !it.clickable })
        assertTrue("still on the home page", wlan.elements.none { it.clickable && it.name.startsWith("\u84dd\u7259") })
        assertEquals("main screen changed", main, DeviceSupport.mainScreenState(shell))
    }

    @Test
    fun mainDisplayFocusUnchanged() = runBlocking<Unit> {
        val shell = DeviceSupport.shell()
        val main = DeviceSupport.mainScreenState(shell)
        fun check(step: String) = assertEquals("main screen changed after $step", main, DeviceSupport.mainScreenState(shell))

        val s = openSettings(); check("openApp")
        ok(screen.tapRef(s.clickable("WLAN").ref, s.snapshotId)); check("phone_tap")
        ok(screen.swipe(360, 1200, 360, 600)); check("phone_swipe")
        ok(screen.back()); check("phone_back")
        val home = snapUntil { snap -> snap.elements.any { it.editable } }
        ok(screen.typeText(home.elements.first { it.editable }.ref, home.snapshotId, "WLAN")); check("typeText")
        ok(screen.pressKey(android.view.KeyEvent.KEYCODE_BACK)); check("pressKey")
        ok(screen.openApp(SETTINGS, cold = true)); check("cold openApp")
    }

    @Test
    fun coldLaunchReturnsToFirstPage() = runBlocking<Unit> {
        val s = openSettings()
        ok(screen.tapRef(s.clickable("WLAN").ref, s.snapshotId))
        snapUntil { snap -> snap.elements.any { it.role == "Switch" } }
        // \u666e\u901a\u542f\u52a8\u56de\u5230\u4e0a\u6b21\u7684\u9875\u9762,\u51b7\u542f\u52a8\u56de\u5230\u9996\u9875
        ok(screen.openApp(SETTINGS, cold = true))
        snapUntil { snap -> snap.elements.any { it.clickable && it.name.startsWith("WLAN") } }
    }
}
