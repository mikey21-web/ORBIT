package com.orbit.assistant.core.device.shell

import com.orbit.assistant.core.device.shell.HelperHandoff.Reject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

class HelperHandoffTest {
    private class MemStore : NonceStore {
        var slots = NonceSlots()
        override fun load() = slots
        override fun save(slots: NonceSlots) { this.slots = slots }
    }

    private var now = 1_000L
    private var wall = 1_700_000_000_000L

    private fun nonces(store: NonceStore = MemStore()): HandoffNonces {
        var n = 0
        return HandoffNonces(store, clock = { now }, wallClock = { wall }) { "n${++n}" }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun usbScriptIsRewrittenWithAFreshNonceWhenNoncesAreClearedWhileNoHelperIsConnected() = runTest {
        var n = 0
        val gate = HandoffNonces(MemStore(), clock = { now }, wallClock = { wall }) { "f00d%04d".format(++n) }
        val helper = MutableStateFlow<Any?>(null)
        val written = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            HelperHandoff.usbScriptWrites(helper, gate.resets).collect { connected ->
                written += HelperHandoff.usbFile(connected, "/a.apk", "p", 1, { "pin" }, gate::usbNonce, "/s.sh")
            }
        }
        assertEquals(1, written.size)
        val stale = gate.usbNonce()
        assertTrue(written[0].contains(stale))
        // \u89e3\u9664\u914d\u5bf9:\u52a9\u624b\u4e00\u76f4\u4e0d\u5728,\u4e5f\u8981\u91cd\u5199,\u65b0\u811a\u672c\u91cc\u662f\u65b0\u53e3\u4ee4,\u65e7\u7684\u4e0d\u518d\u8ba4
        gate.clear()
        assertEquals(2, written.size)
        assertFalse(written[1].contains(stale))
        assertFalse(gate.matches(stale))
        assertTrue(gate.matches(gate.usbNonce()))
        assertTrue(written[1].contains(gate.usbNonce()))
    }

    @Test
    fun onlyShellWithMatchingIdsAndCurrentApkPasses() {
        fun check(uid: Int = 2000, pid: Int = 77, rUid: Int = uid, rPid: Int = pid, apk: String? = "/a.apk", binder: Boolean = true) =
            HelperHandoff.check(uid, pid, rUid, rPid, apk, "/a.apk", binder)
        assertNull(check())
        assertEquals(Reject.NotShell, check(uid = 10123))
        assertEquals(Reject.NotShell, check(uid = 0))
        assertEquals(Reject.IdMismatch, check(rPid = 78))
        assertEquals(Reject.IdMismatch, check(rUid = 0))
        assertEquals(Reject.StaleApk, check(apk = "/old.apk"))
        assertEquals(Reject.StaleApk, check(apk = null))
        assertEquals(Reject.NoBinder, check(binder = false))
    }

    @Test
    fun rejectionDiagnosticsAreScopedAndClassifyTheCallerWithoutNumericUids() {
        val diagnostics = HandoffDiagnostics()
        diagnostics.reject(Reject.NotShell, callingUid = 0)
        assertEquals("NotShell(caller=Root)", diagnostics.lastRejection)

        diagnostics.launchStarted()
        assertNull(diagnostics.lastRejection)
        diagnostics.reject(Reject.NotShell, callingUid = 102_000)
        assertEquals("NotShell(caller=ShellOtherUser)", diagnostics.lastRejection)
        diagnostics.reject(Reject.NotShell, callingUid = 10_123)
        assertEquals("NotShell(caller=OrdinaryApp)", diagnostics.lastRejection)
        assertFalse(diagnostics.lastRejection!!.contains("10123"))
        diagnostics.reject(Reject.NotShell, callingUid = 1_000)
        assertEquals("NotShell(caller=Other)", diagnostics.lastRejection)
        diagnostics.reject(Reject.StaleApk, callingUid = 0)
        assertEquals("StaleApk", diagnostics.lastRejection)

        diagnostics.clear()
        assertNull(diagnostics.lastRejection)
        assertEquals(HelperHandoff.CallerClass.Shell, HelperHandoff.callerClass(2_000))
    }

    @Test
    fun launchNonceIsSingleUseAndRotates() {
        val g = nonces()
        val launch = g.issueLaunch()
        assertFalse(g.matches("nope"))
        assertFalse(g.matches(null))
        assertTrue(g.matches(launch))
        val next = g.accept(launch)
        assertNotNull(next)
        assertNotEquals(launch, next)
        // \u7528\u8fc7\u5c31\u4e0d\u8ba4\u4e86
        assertNull(g.accept(launch))
        // \u6362\u53d1\u7684\u53e3\u4ee4\u4e5f\u53ea\u80fd\u7528\u4e00\u6b21
        val after = g.accept(next)
        assertNotNull(after)
        assertNull(g.accept(next))
    }

    @Test
    fun acceptingEitherSlotVoidsTheOther() {
        val g = nonces()
        val resume = g.accept(g.issueLaunch())!!
        val launch = g.issueLaunch()
        // \u65e7\u52a9\u624b\u5148\u4ea4\u63a5:\u65b0\u8d77\u7684\u90a3\u4e2a\u53e3\u4ee4\u4f5c\u5e9f,\u5b83\u4f1a\u88ab\u62d2\u7edd\u5e76\u81ea\u5df1\u9000\u51fa
        assertNotNull(g.accept(resume))
        assertNull(g.accept(launch))

        val resume2 = g.accept(g.issueLaunch())!!
        val launch2 = g.issueLaunch()
        assertNotNull(g.accept(launch2))
        assertNull(g.accept(resume2))
    }

    @Test
    fun resumeNonceSurvivesProcessRestart() {
        val store = MemStore()
        val resume = nonces(store).accept(nonces(store).issueLaunch())
        // \u65b0\u8fdb\u7a0b:\u65b0\u5bf9\u8c61\u8bfb\u540c\u4e00\u4efd\u5b58\u50a8
        assertNotNull(nonces(store).accept(resume))
    }

    @Test
    fun clearVoidsEverything() {
        val g = nonces()
        val launch = g.issueLaunch()
        g.clear()
        assertNull(g.accept(launch))
    }

    @Test
    fun randomNoncesAreLongAndDistinct() {
        val a = HandoffNonces.randomNonce()
        assertEquals(64, a.length)
        assertNotEquals(a, HandoffNonces.randomNonce())
    }

    @Test
    fun unusedLaunchNonceExpires() {
        val g = nonces()
        val launch = g.issueLaunch()
        now += HandoffNonces.LAUNCH_TTL_MS
        assertTrue(g.matches(launch))
        now += 1
        assertFalse(g.matches(launch))
        assertNull(g.accept(launch))
    }

    @Test
    fun launchNonceFromTheFutureIsNotTrusted() {
        // \u8bb0\u5f55\u7684\u7b7e\u53d1\u65f6\u95f4\u665a\u4e8e\u73b0\u5728(\u6bd4\u5982\u91cd\u542f\u540e\u65f6\u949f\u4ece\u96f6\u5f00\u59cb):\u5f53\u4f5c\u8fc7\u671f
        val store = MemStore()
        val launch = nonces(store).issueLaunch()
        now -= 1
        assertFalse(nonces(store).matches(launch))
    }

    @Test
    fun resumeNonceDoesNotExpire() {
        val g = nonces()
        val resume = g.accept(g.issueLaunch())
        now += 10 * HandoffNonces.LAUNCH_TTL_MS
        assertNotNull(g.accept(resume))
    }

    @Test
    fun commandRunsHelperDetachedAndFeedsNonceThroughStdin() {
        val cmd = HelperHandoff.command("/data/app/~~x/com.orbit.assistant-y/base.apk", "com.orbit.assistant", 10234, "ab'cd")
        assertEquals(
            "read n; (echo \"\$n\" | CLASSPATH='/data/app/~~x/com.orbit.assistant-y/base.apk' setsid app_process /system/bin " +
                "--nice-name='com.orbit.assistant:helper' com.orbit.assistant.shell.HelperMain " +
                "'com.orbit.assistant' 10234 'ab'\\''cd' >/dev/null 2>&1 &); read _",
            cmd,
        )
        assertEquals("com.orbit.assistant.helper", HelperHandoff.authority("com.orbit.assistant"))
    }

    @Test
    fun nonceGoesOnItsOwnLine() {
        assertEquals("abc\n", String(HelperHandoff.stdinLine("abc"), Charsets.UTF_8))
    }

    @Test
    fun certPinIsSha256HexAndIgnoresSignerOrder() {
        val a = "abc".toByteArray()
        val b = "xyz".toByteArray()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", HelperHandoff.certPin(listOf(a)))
        assertEquals(HelperHandoff.certPin(listOf(a, b)), HelperHandoff.certPin(listOf(b, a)))
        assertNotEquals(HelperHandoff.certPin(listOf(a)), HelperHandoff.certPin(listOf(a, b)))
        assertNull(HelperHandoff.certPin(emptyList()))
        assertNull(HelperHandoff.certPin(null))
    }

    // ---------- \u7528\u7535\u8111\u7ecf USB \u542f\u52a8 ----------

    private val apk = "/data/app/~~x/com.orbit.assistant-y/base.apk"
    private val scriptPath = "/storage/emulated/0/Android/data/com.orbit.assistant/files/usb-start.sh"

    @Test
    fun usbCommandUsesTheShortSdcardPathForTheMainUser() {
        assertEquals("adb shell sh /sdcard/Android/data/com.orbit.assistant/files/usb-start.sh", HelperHandoff.usbCommand(scriptPath))
        // \u522b\u7684\u7528\u6237\u7684\u5b58\u50a8\u7167\u5b9e\u9645\u8def\u5f84\u5199
        assertEquals(
            "adb shell sh /storage/emulated/10/Android/data/com.orbit.assistant/files/usb-start.sh",
            HelperHandoff.usbCommand("/storage/emulated/10/Android/data/com.orbit.assistant/files/usb-start.sh"),
        )
    }

    @Test
    fun usbScriptStartsTheSameHelperDetachedWithTheNonceOnStdin() {
        val script = HelperHandoff.usbScript(apk, "com.orbit.assistant", 10234, "ab'cd", "f00d", scriptPath)
        assertTrue(script.startsWith("#!/system/bin/sh\n"))
        // \u548c\u65e0\u7ebf\u8c03\u8bd5\u540c\u4e00\u4e2a\u5165\u53e3\u3001\u540c\u6837\u7684\u53c2\u6570;\u6307\u7eb9\u91cc\u7684\u5355\u5f15\u53f7\u8f6c\u4e49\u597d;\u5ffd\u7565\u6302\u65ad\u4fe1\u53f7\u3001\u53e6\u8d77\u4f1a\u8bdd\u3001\u653e\u5230\u540e\u53f0\u3001\u8f93\u51fa\u4e22\u6389
        assertTrue(
            script,
            script.contains(
                "(echo \"\$n\" | CLASSPATH='$apk' nohup setsid app_process /system/bin --nice-name='com.orbit.assistant:helper' " +
                    "com.orbit.assistant.shell.HelperMain 'com.orbit.assistant' 10234 'ab'\\''cd' >/dev/null 2>&1 &)",
            ),
        )
        // \u53e3\u4ee4\u53ea\u5728\u53d8\u91cf\u91cc,\u7ecf\u5185\u5efa echo \u8d70\u7ba1\u9053,\u4e0d\u8fdb\u547d\u4ee4\u884c\u53c2\u6570
        assertTrue(script.contains("\nn='f00d'\n"))
        assertEquals(1, script.split("f00d").size - 1)
        // \u53ea\u6709 shell \u8eab\u4efd\u624d\u8d77;APK \u4e0d\u5728(\u66f4\u65b0\u8fc7)\u5c31\u8bf7\u7528\u6237\u5148\u6253\u5f00 Orbit
        assertTrue(script.contains("if [ \"\$(id -u)\" != \"2000\" ]; then"))
        assertTrue(script.contains("if [ ! -f '$apk' ]; then"))
        // \u7b49 setsid \u751f\u6548\u518d\u8fd4\u56de,\u5e76\u8bf4\u6e05\u7ed3\u679c\u548c\u600e\u4e48\u786e\u8ba4
        assertTrue(script.contains("\nsleep 2\n"))
        assertTrue(script.contains("if pidof 'com.orbit.assistant:helper' >/dev/null 2>&1; then"))
        assertTrue(script.contains("Orbit helper starting... Open Orbit to confirm"))
        assertTrue(script.contains("adb shell sh /sdcard/Android/data/com.orbit.assistant/files/usb-start.sh"))
        assertTrue(script.endsWith("fi\n"))
    }

    @Test
    fun usbScriptDoesNotPromiseThatTheHelperSurvivesUnplugging() {
        val script = HelperHandoff.usbScript(apk, "com.orbit.assistant", 10234, "pin", "f00d", scriptPath)
        assertTrue(script.contains("On most phones it keeps running after you unplug the cable"))
        assertTrue(script.contains("if phone control stopped after unplugging, plug in and run this command again"))
        assertFalse(script.contains("It keeps running after you unplug the cable."))
        // \u65b0\u63d0\u793a\u4e0d\u6362\u542f\u52a8\u673a\u5236,\u53e3\u4ee4\u4ecd\u53ea\u51fa\u73b0\u4e00\u6b21
        assertTrue(script.contains("nohup setsid app_process"))
        assertEquals(1, script.split("f00d").size - 1)
    }

    @Test
    fun usbScriptQuotesEverythingItInterpolates() {
        val script = HelperHandoff.usbScript("/a b/it's.apk", "p", 1, "pin", "n'; rm -rf /; '", scriptPath)
        assertTrue(script.contains("CLASSPATH='/a b/it'\\''s.apk'"))
        assertTrue(script.contains("n='n'\\''; rm -rf /; '\\'''"))
        assertFalse(script.contains("n='n'; rm"))
    }

    @Test
    fun connectedGetsAStubWithoutANonce() {
        var asked = 0
        val stub = HelperHandoff.usbFile(true, apk, "com.orbit.assistant", 10234, { asked++; "pin" }, { asked++; "secret" }, scriptPath)
        assertEquals(0, asked)
        assertFalse(stub.contains("secret"))
        assertFalse(stub.contains("app_process"))
        assertTrue(stub.contains("already running"))
        assertTrue(stub.contains("pidof 'com.orbit.assistant:helper'"))
        val live = HelperHandoff.usbFile(false, apk, "com.orbit.assistant", 10234, { "pin" }, { "secret" }, scriptPath)
        assertTrue(live.contains("n='secret'"))
        assertTrue(live.contains("app_process"))
    }

    @Test
    fun usbNonceIsReusedWhileFreshAndHandsOffOnce() {
        val g = nonces()
        val usb = g.usbNonce()
        // \u91cd\u5199\u811a\u672c\u65f6\u8fd8\u65b0:\u6cbf\u7528,\u7535\u8111\u6b63\u5728\u8dd1\u7684\u90a3\u4efd\u4e0d\u4f5c\u5e9f
        wall += HandoffNonces.USB_TTL_MS / 2
        assertEquals(usb, g.usbNonce())
        assertTrue(g.matches(usb))
        assertNotNull(g.accept(usb))
        // \u7528\u8fc7\u5c31\u4f5c\u5e9f;\u4e0b\u4e00\u4efd\u811a\u672c\u662f\u65b0\u53e3\u4ee4
        assertNull(g.accept(usb))
        assertNotEquals(usb, g.usbNonce())
    }

    @Test
    fun usbNonceRotatesWhenHalfUsedAndExpires() {
        val g = nonces()
        val usb = g.usbNonce()
        wall += HandoffNonces.USB_TTL_MS / 2 + 1
        val fresh = g.usbNonce()
        assertNotEquals(usb, fresh)
        assertFalse(g.matches(usb))
        wall += HandoffNonces.USB_TTL_MS
        assertTrue(g.matches(fresh))
        wall += 1
        assertFalse(g.matches(fresh))
        assertNull(g.accept(fresh))
    }

    @Test
    fun usbNonceFromTheFutureIsNotTrusted() {
        val g = nonces()
        val usb = g.usbNonce()
        wall -= 1
        assertFalse(g.matches(usb))
    }

    @Test
    fun usbNonceSurvivesARebootButNotAnotherHandoff() {
        val store = MemStore()
        val usb = nonces(store).usbNonce()
        // \u91cd\u542f\u540e\u5f00\u673a\u8ba1\u65f6\u5f52\u96f6,\u5899\u4e0a\u65f6\u949f\u7167\u8d70:\u811a\u672c\u7167\u6837\u80fd\u7528
        now = 0
        val g = nonces(store)
        assertTrue(g.matches(usb))
        // \u65e0\u7ebf\u8c03\u8bd5\u90a3\u8fb9\u8d77\u7684\u52a9\u624b\u5148\u88ab\u6536\u4e0b:\u811a\u672c\u91cc\u7684\u53e3\u4ee4\u4f5c\u5e9f
        assertNotNull(g.accept(g.issueLaunch()))
        assertFalse(g.matches(usb))
        assertNull(store.slots.usb)
    }

    @Test
    fun clearVoidsTheUsbNonce() {
        val g = nonces()
        val usb = g.usbNonce()
        g.clear()
        assertFalse(g.matches(usb))
    }
}
