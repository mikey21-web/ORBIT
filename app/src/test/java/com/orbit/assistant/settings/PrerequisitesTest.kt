package com.orbit.assistant.settings

import com.orbit.assistant.core.device.shell.BuiltinShellFailure
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.ShellTransport
import com.orbit.assistant.core.device.shell.ShizukuPlatformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrerequisitesTest {
    private val ready = SystemStatus(
        sdkInt = 34,
        builtinShell = BuiltinShellStatus.Running,
        accessibility = AccessibilityState.On,
        notificationsAllowed = true,
    )

    @Test
    fun allReadyCanStart() {
        val c = Prerequisites.check(ready, hasMainModel = true)
        assertTrue(c.canStartTask)
        assertTrue(c.problems.isEmpty())
    }

    @Test
    fun android11CanStartWithoutPhoneControl() {
        val c = Prerequisites.check(ready.copy(sdkInt = 30), hasMainModel = true)
        assertTrue(c.canStartTask)
        assertTrue(c.blockers.isEmpty())
        assertFalse(c.phoneReady)
        assertEquals(listOf(Problem.SystemTooOld), c.problems)
    }

    @Test
    fun oldAndroidDoesNotAskToSetUpUnsupportedPhoneFeatures() {
        val c = Prerequisites.check(
            ready.copy(sdkInt = 30, builtinShell = BuiltinShellStatus.NotPaired, accessibility = AccessibilityState.Off),
            hasMainModel = true,
        )
        assertTrue(c.canStartTask)
        assertFalse(c.phoneReady)
        assertEquals(listOf(Problem.SystemTooOld), c.problems)
    }

    @Test
    fun oldAndroidStillNeedsAMainModel() {
        val c = Prerequisites.check(ready.copy(sdkInt = 30), hasMainModel = false)
        assertFalse(c.canStartTask)
        assertFalse(c.phoneReady)
        assertEquals(listOf(Problem.NoModel), c.blockers)
    }

    @Test
    fun noMainModelBlocksStart() {
        val c = Prerequisites.check(ready, hasMainModel = false)
        assertFalse(c.canStartTask)
        assertEquals(listOf(Problem.NoModel), c.blockers)
    }

    @Test
    fun accessibilityOnlyNeededForPhoneApps() {
        for (a in listOf(AccessibilityState.Off, AccessibilityState.EnabledNotRunning)) {
            val c = Prerequisites.check(ready.copy(accessibility = a), hasMainModel = true)
            assertTrue(c.canStartTask)
            assertFalse(c.phoneReady)
            assertEquals(listOf(Problem.Accessibility(a)), c.problems)
        }
    }

    @Test
    fun restrictedSettingsStateReachesTheAccessibilityProblem() {
        val c = Prerequisites.check(
            ready.copy(accessibility = AccessibilityState.EnabledNotRunning, restrictedSettings = true),
            hasMainModel = true,
        )
        assertEquals(
            listOf(Problem.Accessibility(AccessibilityState.EnabledNotRunning, restrictedSettings = true)),
            c.problems,
        )
    }

    @Test
    fun notificationsOffOnlyWarns() {
        val c = Prerequisites.check(ready.copy(notificationsAllowed = false), hasMainModel = true)
        assertTrue(c.canStartTask)
        assertEquals(listOf(Problem.NotificationsOff), c.problems)
        assertTrue(c.blockers.isEmpty())
    }

    @Test
    fun android12And13CanControlAppsWithAFocusWarning() {
        for (sdk in 31..33) {
            val c = Prerequisites.check(ready.copy(sdkInt = sdk), hasMainModel = true)
            assertTrue(c.canStartTask)
            assertTrue(c.phoneReady)
            assertEquals(listOf(Problem.FocusMayLeak), c.problems)
        }
        assertTrue(Prerequisites.check(ready.copy(sdkInt = 34), hasMainModel = true).problems.isEmpty())
        assertEquals(listOf(Problem.SystemTooOld), Prerequisites.check(ready.copy(sdkInt = 30), hasMainModel = true).problems)
    }

    @Test
    fun android12StillNeedsHelperAndAccessibilityForPhoneControl() {
        for (sdk in 31..32) {
            val c = Prerequisites.check(
                ready.copy(sdkInt = sdk, builtinShell = BuiltinShellStatus.NotPaired, accessibility = AccessibilityState.Off),
                hasMainModel = true,
            )
            assertTrue(c.canStartTask)
            assertFalse(c.phoneReady)
            assertEquals(listOf(Problem.PhoneHelper(BuiltinShellStatus.NotPaired), Problem.Accessibility(AccessibilityState.Off), Problem.FocusMayLeak), c.problems)
        }
    }

    @Test
    fun problemsOrderedBySeverity() {
        val c = Prerequisites.check(
            SystemStatus(33, BuiltinShellStatus.NotPaired, AccessibilityState.Off, false), hasMainModel = false,
        )
        assertEquals(
            listOf(
                Problem.PhoneHelper(BuiltinShellStatus.NotPaired), Problem.Accessibility(AccessibilityState.Off),
                Problem.NoModel, Problem.NotificationsOff, Problem.FocusMayLeak,
            ),
            c.problems,
        )
    }

    // \u4fee\u590d 1 M4:\u300c\u9700\u8981\u4f60\u300d\u63d0\u9192\u88ab\u7528\u6237\u6216\u7cfb\u7edf\u8c03\u4f4e\u65f6\u63d0\u793a,\u4f46\u4e0d\u6321\u4efb\u52a1
    @Test
    fun attentionLoweredIsAWarning() {
        val c = Prerequisites.check(ready.copy(attentionLowered = true), hasMainModel = true)
        assertEquals(listOf<Problem>(Problem.AttentionLowered(attention = true, result = false)), c.problems)
        assertTrue(c.canStartTask)
    }

    // \u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u548c\u300c\u4efb\u52a1\u7ed3\u679c\u300d\u4e24\u4e2a\u9891\u9053\u5404\u79cd\u7ec4\u5408:\u4e00\u5904\u5224\u65ad,\u5e26\u4e0a\u662f\u54ea\u4e2a\u88ab\u8c03\u4f4e
    @Test
    fun loweredChannelCombinations() {
        fun problems(attention: Boolean, result: Boolean) =
            Prerequisites.check(ready.copy(attentionLowered = attention, resultLowered = result), hasMainModel = true).problems
        assertEquals(emptyList<Problem>(), problems(false, false))
        assertEquals(listOf<Problem>(Problem.AttentionLowered(true, false)), problems(true, false))
        assertEquals(listOf<Problem>(Problem.AttentionLowered(false, true)), problems(false, true))
        assertEquals(listOf<Problem>(Problem.AttentionLowered(true, true)), problems(true, true))
        assertTrue(Prerequisites.check(ready.copy(resultLowered = true), hasMainModel = true).canStartTask)
    }

    // \u603b\u5f00\u5173\u5173\u7740\u65f6\u53ea\u62a5\u300c\u901a\u77e5\u672a\u5141\u8bb8\u300d,\u4e0d\u91cd\u590d\u63d0\u793a\u9891\u9053
    @Test
    fun masterSwitchOffHidesChannelProblems() {
        val c = Prerequisites.check(
            ready.copy(notificationsAllowed = false, attentionLowered = true, resultLowered = true), hasMainModel = true,
        )
        assertEquals(listOf<Problem>(Problem.NotificationsOff), c.problems)
    }

    // \u7f51\u9875\u3001\u6c99\u7bb1\u4efb\u52a1\u4e0d\u9700\u8981\u5185\u7f6e\u52a9\u624b:\u7167\u6837\u80fd\u5f00\u59cb,\u7528\u5230\u624b\u673a\u65f6\u624d\u62a5 phone_unavailable;\u95ee\u9898\u7167\u6837\u5217\u51fa\u6765\u63d0\u793a
    @Test
    fun phoneHelperOnlyNeededForPhoneApps() {
        listOf(
            BuiltinShellStatus.NotPaired, BuiltinShellStatus.WirelessDebuggingOff, BuiltinShellStatus.Connecting,
            BuiltinShellStatus.Failed(BuiltinShellFailure.WrongCode),
        ).forEach { s ->
            val c = Prerequisites.check(ready.copy(builtinShell = s), hasMainModel = true)
            assertTrue(c.canStartTask)
            assertFalse(c.phoneReady)
            assertEquals(listOf<Problem>(Problem.PhoneHelper(s)), c.problems)
        }
        // \u5b89\u5353 12 \u4ee5\u4e0b\u53ea\u62a5\u7cfb\u7edf\u592a\u65e7
        assertEquals(
            listOf<Problem>(Problem.SystemTooOld),
            Prerequisites.check(ready.copy(sdkInt = 30, builtinShell = BuiltinShellStatus.NotPaired), hasMainModel = true).problems,
        )
    }

    @Test
    fun shizukuTransportFieldsAndPhoneHelperGating() {
        val shizukuStatus = ready.copy(
            shellTransport = ShellTransport.Shizuku,
            shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true),
            wirelessPaired = false,
            shizukuStart = true,
        )
        val ok = Prerequisites.check(shizukuStatus, hasMainModel = true)
        assertTrue(ok.canStartTask)
        assertTrue(ok.phoneReady)
        assertTrue(ok.problems.isEmpty())

        val needPerm = BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuPermissionNeeded)
        val blocked = Prerequisites.check(
            shizukuStatus.copy(
                builtinShell = needPerm,
                shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = false),
            ),
            hasMainModel = true,
        )
        assertTrue(blocked.canStartTask)
        assertFalse(blocked.phoneReady)
        assertEquals(listOf<Problem>(Problem.PhoneHelper(needPerm)), blocked.problems)
    }
}
