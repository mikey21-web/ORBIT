package com.orbit.assistant.core.device.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootAccessTest {
    /** \u5148\u627e PATH \u91cc\u7684,\u518d\u627e\u5e38\u89c1\u7684\u51e0\u5904;\u90fd\u6ca1\u6709\u4e3a null\u3002 */
    @Test
    fun findsSuOnPathThenInUsualPlaces() {
        assertEquals("/product/bin/su", SuProbe.find("/product/bin:/system/bin") { it == "/product/bin/su" || it == "/system/bin/su" })
        assertEquals("/system/xbin/su", SuProbe.find(null) { it == "/system/xbin/su" })
        assertEquals("/debug_ramdisk/su", SuProbe.find("", setOf("/debug_ramdisk/su")::contains))
        assertNull(SuProbe.find("/system/bin:/vendor/bin") { false })
        // PATH \u91cc\u7684\u76f8\u5bf9\u8def\u5f84\u3001\u7a7a\u6bb5\u4e0d\u7b97;\u7ed3\u5c3e\u7684\u659c\u6760\u53bb\u6389
        assertEquals("/system/bin/su", SuProbe.find("bin::/system/bin/") { it == "bin/su" || it == "/system/bin/su" })
    }

    @Test
    fun readsTheUidFromIdOutput() {
        assertEquals(0, SuProbe.uid("uid=0(root) gid=0(root) groups=0(root) context=u:r:su:s0"))
        assertEquals(2000, SuProbe.uid("uid=2000(shell) gid=2000(shell)"))
        assertEquals(2000, SuProbe.uid("2000\n"))
        assertEquals(0, SuProbe.uid("some banner\n0\n"))
        assertNull(SuProbe.uid(""))
        assertNull(SuProbe.uid("Permission denied"))
    }

    /** \u7b54\u590d:uid \u5bf9\u5c31\u662f\u7b54\u5e94\u4e86;uid \u4e0d\u5bf9\u662f\u5207\u4e0d\u8fc7\u53bb;\u6ca1\u8bfb\u5230 uid \u65f6\u770b\u662f\u4e0d\u662f\u5230\u4e86\u65f6\u9650\u3002 */
    @Test
    fun answerFromOutputAndTimeout() {
        assertEquals(SuAnswer.Granted, SuProbe.answer("uid=0(root)", timedOut = false, expectUid = 0))
        assertEquals(SuAnswer.Granted, SuProbe.answer("2000", timedOut = false, expectUid = 2000))
        assertEquals(SuAnswer.WrongUid, SuProbe.answer("0", timedOut = false, expectUid = 2000))
        assertEquals(SuAnswer.Denied, SuProbe.answer("Permission denied", timedOut = false, expectUid = 0))
        assertEquals(SuAnswer.Denied, SuProbe.answer("", timedOut = false, expectUid = 0))
        assertEquals(SuAnswer.NoAnswer, SuProbe.answer("", timedOut = true, expectUid = 0))
    }

    /** \u4ee5 shell \u8eab\u4efd\u8dd1\u65f6\u7528\u6237\u53c2\u6570\u5199\u5728 -c \u524d\u9762;\u547d\u4ee4\u662f\u4e00\u4e2a\u53c2\u6570,\u4e0d\u62c6\u5f00\u3002 */
    @Test
    fun suArguments() {
        assertEquals(listOf("/system/bin/su", "-c", "ls -l /data"), SuProbe.rootArgs("/system/bin/su", "ls -l /data"))
        assertEquals(listOf("/sbin/su", "2000", "-c", "id -u; read n"), SuProbe.shellArgs("/sbin/su", "id -u; read n"))
    }

    /** \u7528\u6237\u8bf7\u6c42\u3001su \u5728\u4e0d\u5728\u3001\u660e\u786e\u6388\u6743\u7ed3\u679c → \u80fd\u4e0d\u80fd\u81ea\u52a8\u7528 root \u8d77\u52a9\u624b;\u6ca1\u6709\u7b54\u590d\u65f6\u7edd\u4e0d\u81ea\u52a8\u6267\u884c su\u3002 */
    @Test
    fun rootStartGate() {
        assertEquals(RootStart.Off, RootStart.of(enabled = false, suPresent = true, last = SuAnswer.Granted))
        assertEquals(RootStart.Off, RootStart.of(enabled = true, suPresent = true, last = null))
        assertEquals(RootStart.Off, RootStart.of(enabled = true, suPresent = false, last = null))
        assertEquals(RootStart.Ready, RootStart.of(enabled = true, suPresent = true, last = SuAnswer.Granted))
        assertEquals(RootStart.Gone, RootStart.of(enabled = true, suPresent = false, last = SuAnswer.Granted))
        assertEquals(RootStart.Denied, RootStart.of(enabled = true, suPresent = true, last = SuAnswer.Denied))
        assertEquals(RootStart.NoAnswer, RootStart.of(enabled = true, suPresent = true, last = SuAnswer.NoAnswer))
        assertEquals(RootStart.NoShellUid, RootStart.of(enabled = true, suPresent = true, last = SuAnswer.WrongUid))
        assertNull(RootStart.Off.failure)
        assertNull(RootStart.Ready.failure)
        assertEquals(BuiltinShellFailure.RootDenied, RootStart.Denied.failure)
        assertEquals(BuiltinShellFailure.RootUnavailable, RootStart.Gone.failure)
        // \u62d2\u7edd\u3001\u4e0d\u56de\u8bdd\u53ef\u4ee5\u91cd\u8bd5;su \u6ca1\u4e86\u6216\u5207\u4e0d\u8fc7\u53bb\u8981\u6362\u522b\u7684\u529e\u6cd5
        assertEquals(BuiltinShellFix.Retry, BuiltinShellFailure.RootDenied.defaultFix)
        assertEquals(BuiltinShellFix.Retry, BuiltinShellFailure.RootNoAnswer.defaultFix)
        assertEquals(BuiltinShellFix.RePair, BuiltinShellFailure.RootUnavailable.defaultFix)
        assertTrue(!BuiltinShellFailures.retryable(BuiltinShellFailure.RootDenied))
    }

    @Test
    fun grantStateFollowsTheAnswer() {
        assertEquals(RootGrant.Unknown, RootGrant.of(null))
        assertEquals(RootGrant.Granted, RootGrant.of(SuAnswer.Granted))
        assertEquals(RootGrant.Denied, RootGrant.of(SuAnswer.Denied))
        assertEquals(RootGrant.NoAnswer, RootGrant.of(SuAnswer.NoAnswer))
        assertEquals(RootGrant.NoShellUid, RootGrant.of(SuAnswer.WrongUid))
    }

    /** \u7ecf su \u8d77\u52a9\u624b\u7684\u547d\u4ee4:\u5148\u6253 uid,\u518d\u548c\u7ecf\u65e0\u7ebf\u8c03\u8bd5\u8d77\u7684\u4e00\u6837(\u53e3\u4ee4\u4e0d\u5728\u547d\u4ee4\u91cc)\u3002 */
    @Test
    fun rootCommandPrintsTheUidFirstAndKeepsTheNonceOffTheCommandLine() {
        val c = HelperHandoff.rootCommand("/data/app/x/base.apk", "com.orbit.assistant", 10123, "ab")
        assertTrue(c.startsWith("id -u; read n; "))
        assertEquals(c, "id -u; " + HelperHandoff.command("/data/app/x/base.apk", "com.orbit.assistant", 10123, "ab"))
    }
}
