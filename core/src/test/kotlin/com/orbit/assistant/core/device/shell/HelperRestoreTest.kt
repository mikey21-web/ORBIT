package com.orbit.assistant.core.device.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelperRestoreTest {
    private val orbit = PermissionCommands.accessibilityService("com.orbit.assistant")
    private val other = "com.example.reader/.ReaderService"
    private val yes = RestoreWish(revive = true, accessibility = true)

    @Test
    fun wishFollowsCapsuleModeTasksAndAccessibility() {
        assertTrue(RestoreWish.of(capsuleAlways = true, taskRunning = false, accessibilityWanted = true, accessibilityOn = false).revive)
        assertTrue(RestoreWish.of(capsuleAlways = false, taskRunning = true, accessibilityWanted = true, accessibilityOn = false).revive)
        // \u65e0\u969c\u788d\u8fd8\u5f00\u7740:\u5f02\u5e38\u6b7b\u4ea1\u540e\u4e5f\u8981\u56de\u6765\u5e76\u6062\u590d\u6388\u6743,\u4e0d\u80fd\u53ea\u5728\u5e38\u9a7b\u80f6\u56ca\u6216\u6709\u4efb\u52a1\u65f6\u624d\u4fee
        val accessibility = RestoreWish.of(capsuleAlways = false, taskRunning = false, accessibilityWanted = true, accessibilityOn = true)
        assertTrue(accessibility.revive)
        assertTrue(accessibility.accessibility)
        assertEquals(RestoreWish.NONE, RestoreWish.of(capsuleAlways = false, taskRunning = false, accessibilityWanted = true, accessibilityOn = false))
    }

    @Test
    fun explicitExitSuppressesEveryRestorePath() {
        for (input in listOf(
            RestoreWish.of(capsuleAlways = true, taskRunning = false, accessibilityWanted = true, accessibilityOn = true, userExited = true),
            RestoreWish.of(capsuleAlways = false, taskRunning = true, accessibilityWanted = true, accessibilityOn = true, userExited = true),
            RestoreWish.of(capsuleAlways = false, taskRunning = false, accessibilityWanted = true, accessibilityOn = true, userExited = true),
        )) assertEquals(RestoreWish.NONE, input)
    }

    @Test
    fun accessibilityOnlyWhenWantedAndOn() {
        assertTrue(RestoreWish.of(true, false, accessibilityWanted = true, accessibilityOn = true).accessibility)
        // \u7528\u6237\u5728 Orbit \u91cc\u5173\u6389\u4e86\u66ff\u6211\u6253\u5f00\u65e0\u969c\u788d
        assertFalse(RestoreWish.of(true, false, accessibilityWanted = false, accessibilityOn = true).accessibility)
        // \u7528\u6237\u8d81 Orbit \u6d3b\u7740\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u5173\u6389\u4e86
        assertFalse(RestoreWish.of(true, false, accessibilityWanted = true, accessibilityOn = false).accessibility)
    }

    @Test
    fun flagsRoundTrip() {
        for (w in listOf(RestoreWish.NONE, yes, RestoreWish(true, false), RestoreWish(false, true))) {
            assertEquals(w, RestoreWish.fromFlags(w.flags))
        }
        assertEquals(0, RestoreWish.NONE.flags)
        assertEquals(RestoreWish.REVIVE or RestoreWish.ACCESSIBILITY, yes.flags)
    }

    @Test
    fun senderSendsOnNewShellOrChangedWish() {
        val sent = mutableListOf<Pair<String, RestoreWish>>()
        val sender = RestoreWishSender<String> { s, w -> sent += s to w; true }
        val a = "helper-a"
        sender.update(null, yes)
        assertTrue("\u6ca1\u6709\u52a9\u624b\u5c31\u4e0d\u4ea4", sent.isEmpty())
        sender.update(a, yes)
        sender.update(a, yes)
        assertEquals(listOf(a to yes), sent)
        sender.update(a, RestoreWish.NONE)
        assertEquals(a to RestoreWish.NONE, sent.last())
        // \u52a9\u624b\u6362\u4e86\u4e00\u4e2a(\u65b0\u7684 Binder):\u518d\u4ea4\u4e00\u6b21,\u54ea\u6015\u5fc3\u613f\u6ca1\u53d8
        val b = String(charArrayOf('h'))
        sender.update(b, RestoreWish.NONE)
        assertEquals(3, sent.size)
        // \u52a9\u624b\u6ca1\u4e86\u53c8\u56de\u6765:\u518d\u4ea4
        sender.update(null, RestoreWish.NONE)
        sender.update(b, RestoreWish.NONE)
        assertEquals(4, sent.size)
    }

    @Test
    fun senderRetriesAfterFailure() {
        var ok = false
        var calls = 0
        val sender = RestoreWishSender<String> { _, _ -> calls++; ok }
        sender.update("h", yes)
        ok = true
        sender.update("h", yes)
        sender.update("h", yes)
        assertEquals("\u5931\u8d25\u7684\u4e0d\u7b97\u4ea4\u8fc7,\u4e0b\u6b21\u518d\u4ea4;\u4ea4\u5230\u4e86\u5c31\u4e0d\u91cd\u590d", 2, calls)
    }

    @Test
    fun policyDoesNotRestoreForceStopButRecoversAfterManualLaunch() {
        val p = HelperRestorePolicy()
        assertEquals(HelperRestorePolicy.Decision.ForceStopped, p.decide(yes, appBack = false, now = 1_000, forceStopped = true))
        assertTrue("\u5f3a\u505c\u4e0d\u6d88\u8017\u5f02\u5e38\u6062\u590d\u6b21\u6570", p.report(1_000).empty)
        // \u624b\u52a8\u6253\u5f00\u4f1a\u7531\u7cfb\u7edf\u6e05\u6389 stopped \u6807\u8bb0;\u4e4b\u540e\u518d\u6b21\u53d1\u751f\u5f02\u5e38\u6b7b\u4ea1,\u6b63\u5e38\u6062\u590d\u4ecd\u7136\u53ef\u7528
        assertEquals(HelperRestorePolicy.Decision.Restore, p.decide(yes, appBack = false, now = 2_000, forceStopped = false))
    }

    @Test
    fun policyRestoresOnlyWhenWantedAndAppNotBack() {
        val p = HelperRestorePolicy()
        assertEquals(HelperRestorePolicy.Decision.NotWanted, p.decide(RestoreWish.NONE, appBack = false, now = 1_000))
        assertEquals(HelperRestorePolicy.Decision.AppBack, p.decide(yes, appBack = true, now = 1_000))
        assertTrue("\u6ca1\u62c9\u8fc7", p.report(1_000).empty)
        assertEquals(HelperRestorePolicy.Decision.Restore, p.decide(yes, appBack = false, now = 2_000))
        assertEquals(HelperRestoreReport(2_000, 1, 0), p.report(2_000))
    }

    @Test
    fun policyBacksOffWithinWindowThenAllowsAgain() {
        val p = HelperRestorePolicy(maxAttempts = 3, windowMs = 600_000)
        repeat(3) { assertEquals(HelperRestorePolicy.Decision.Restore, p.decide(yes, false, now = 10_000L + it * 30_000)) }
        // \u62c9\u8d77\u6765\u53c8\u9a6c\u4e0a\u6b7b:\u7a97\u53e3\u5185\u7b2c\u56db\u6b21\u4e0d\u62c9
        assertEquals(HelperRestorePolicy.Decision.BackedOff, p.decide(yes, false, now = 100_000))
        assertEquals(HelperRestoreReport(70_000, 3, 100_000), p.report(100_000))
        // \u7b2c\u4e00\u6b21\u6ed1\u51fa\u7a97\u53e3\u540e\u53c8\u80fd\u62c9\u4e00\u6b21
        assertEquals(HelperRestorePolicy.Decision.Restore, p.decide(yes, false, now = 610_000))
        assertEquals(3, p.report(610_000).recent)
        assertEquals(0, p.report(10 * 600_000L).recent)
    }

    @Test
    fun policyIgnoresClockGoingBack() {
        val p = HelperRestorePolicy(maxAttempts = 1, windowMs = 600_000)
        assertEquals(HelperRestorePolicy.Decision.Restore, p.decide(yes, false, now = 500_000))
        assertEquals(HelperRestorePolicy.Decision.Restore, p.decide(yes, false, now = 1_000))
    }

    @Test
    fun accessibilityCommandsAppendWithoutDuplicates() {
        assertEquals(
            listOf("settings put secure enabled_accessibility_services '$other:$orbit'", "settings put secure accessibility_enabled 1"),
            RestoreCommands.accessibility(other, orbit),
        )
        assertEquals(
            listOf("settings put secure enabled_accessibility_services '$orbit'", "settings put secure accessibility_enabled 1"),
            RestoreCommands.accessibility("null", orbit),
        )
        // \u5df2\u7ecf\u5728\u5217\u8868\u91cc(\u54ea\u79cd\u5199\u6cd5\u90fd\u7b97):\u4e0d\u91cd\u5199\u5217\u8868,\u53ea\u5f00\u603b\u5f00\u5173
        assertEquals(listOf(RestoreCommands.ENABLE_ACCESSIBILITY), RestoreCommands.accessibility("$orbit:$other", orbit))
        assertEquals(
            listOf(RestoreCommands.ENABLE_ACCESSIBILITY),
            RestoreCommands.accessibility("com.orbit.assistant/com.orbit.assistant.a11y.OrbitAccessibilityService", orbit),
        )
    }

    @Test
    fun startCheckClassifiesLoss() {
        val removed = A11yObservation(enabled = false, connected = false)
        val unbound = A11yObservation(enabled = true, connected = false)
        val fine = A11yObservation(enabled = true, connected = true)
        assertEquals(A11yLoss.Removed, A11yStartCheck.loss(removed, connectedSoon = false, expected = true))
        // \u8d77\u6765\u65f6\u88ab\u62ff\u6389,\u968f\u540e\u4fee\u597d\u4e86:\u7167\u6837\u8bb0\u4e00\u6b21\u88ab\u62ff\u6389
        assertEquals(A11yLoss.Removed, A11yStartCheck.loss(removed, connectedSoon = true, expected = true))
        assertEquals(A11yLoss.Unbound, A11yStartCheck.loss(unbound, connectedSoon = false, expected = true))
        assertNull("\u51e0\u79d2\u5185\u7cfb\u7edf\u81ea\u5df1\u7ed1\u4e0a\u4e86", A11yStartCheck.loss(unbound, connectedSoon = true, expected = true))
        assertNull(A11yStartCheck.loss(fine, connectedSoon = true, expected = true))
        assertNull("\u4ece\u6ca1\u8fde\u4e0a\u8fc7(\u8fd8\u6ca1\u8bbe\u7f6e)\u4e0d\u7b97", A11yStartCheck.loss(removed, connectedSoon = false, expected = false))
    }
}
