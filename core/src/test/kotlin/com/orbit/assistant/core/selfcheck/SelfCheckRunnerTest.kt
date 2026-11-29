package com.orbit.assistant.core.selfcheck

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckRunnerTest {
    private val facts = DeviceFacts(
        "Acme", "Phone 7", "14", 34, listOf("arm64-v8a"), 8L * 1024 * 1024 * 1024, 1080, 2400,
        wirelessDebugging = true, appVersion = "0.1.21", appBuild = "abc1234",
    )

    /** \u5047\u7aef\u53e3:\u6309\u8868\u7ed9\u7ed3\u8bba,\u8bb0\u4e0b\u8c03\u7528\u987a\u5e8f;\u8868\u91cc\u6ca1\u5199\u7684\u7b97\u901a\u8fc7\u3002 */
    private class FakePort(
        val facts: DeviceFacts,
        val outcomes: Map<SelfCheck, suspend () -> CheckOutcome> = emptyMap(),
    ) : SelfCheckPort {
        val calls = mutableListOf<SelfCheck>()
        var released = 0
        override suspend fun facts(): DeviceFacts = facts.also { calls += SelfCheck.DEVICE }
        override suspend fun check(check: SelfCheck): CheckOutcome {
            calls += check
            return outcomes[check]?.invoke() ?: CheckOutcome.pass("ok")
        }
        override suspend fun release() { released++ }
    }

    @Test
    fun runsEveryCheckInOrderAndReleasesOnce() = runTest {
        val port = FakePort(facts)
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }).run()
        assertEquals(SelfCheck.entries, port.calls)
        assertEquals(SelfCheckState.Phase.Done, s.phase)
        assertTrue(s.results.all { it.status == CheckStatus.Pass })
        assertEquals(1, port.released)
        assertEquals(facts, s.facts)
    }

    @Test
    fun aFailedCheckSkipsTheOnesThatNeedIt() = runTest {
        val port = FakePort(facts, mapOf(SelfCheck.HELPER to { CheckOutcome.fail("helper not running", Advice.SetUpPhoneControl) }))
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }).run()
        val needHelper = setOf(SelfCheck.VIRTUAL_DISPLAY, SelfCheck.APP_LAUNCH, SelfCheck.SCREEN_READING, SelfCheck.ACTIONS,
            SelfCheck.STAYS_ALIVE, SelfCheck.MAIN_SCREEN, SelfCheck.APP_COPIES)
        for (c in needHelper) {
            assertEquals(c.name, CheckStatus.Skipped, s.of(c).status)
            assertFalse(c.name, c in port.calls)
        }
        // \u76f4\u63a5\u7f3a\u7684\u90a3\u4e00\u9879\u5199\u5728\u8df3\u8fc7\u7684\u539f\u56e0\u91cc
        assertEquals(SelfCheck.HELPER, s.of(SelfCheck.VIRTUAL_DISPLAY).blockedBy)
        assertEquals("needs helper (fail)", s.of(SelfCheck.VIRTUAL_DISPLAY).detail)
        assertEquals(SelfCheck.VIRTUAL_DISPLAY, s.of(SelfCheck.APP_LAUNCH).blockedBy)
        // \u4e0d\u9760\u52a9\u624b\u7684\u7167\u8dd1
        for (c in listOf(SelfCheck.PERMISSIONS, SelfCheck.BROWSER, SelfCheck.SANDBOX)) assertEquals(c.name, CheckStatus.Pass, s.of(c).status)
    }

    @Test
    fun partialDoesNotSkipDependents() = runTest {
        val port = FakePort(facts, mapOf(SelfCheck.PERMISSIONS to { CheckOutcome.partial("notifications blocked", Advice.AllowNotifications) }))
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }).run()
        assertEquals(CheckStatus.Partial, s.of(SelfCheck.PERMISSIONS).status)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.APP_LAUNCH).status)
    }

    @Test
    fun oldAndroidFailsDeviceAndSkipsPhoneChecksButNotBrowserOrSandbox() = runTest {
        val port = FakePort(facts.copy(androidRelease = "11", sdk = 30))
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }).run()
        assertEquals(CheckStatus.Fail, s.of(SelfCheck.DEVICE).status)
        assertEquals(Advice.PhoneTooOld, s.of(SelfCheck.DEVICE).advice)
        assertEquals(CheckStatus.Skipped, s.of(SelfCheck.HELPER).status)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.BROWSER).status)
    }

    @Test
    fun missingWirelessDebuggingIsPartial() {
        val o = SelfCheckRunner.judgeDevice(facts.copy(wirelessDebugging = false))
        assertEquals(CheckStatus.Partial, o.status)
        assertEquals(Advice.NoWirelessDebugging, o.advice)
    }

    @Test
    fun aSlowCheckTimesOutAndTheRestStillRun() = runTest {
        val port = FakePort(facts, mapOf(SelfCheck.BROWSER to { awaitCancellation() }))
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }).run()
        val b = s.of(SelfCheck.BROWSER)
        assertEquals(CheckStatus.Fail, b.status)
        assertEquals(Advice.TimedOut, b.advice)
        assertEquals("timed out after 15 s", b.detail)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.SANDBOX).status)
    }

    @Test
    fun aTimeoutInsideThePortIsAFailureNotACancel() = runTest {
        val port = FakePort(facts, mapOf(SelfCheck.SANDBOX to { withTimeout(10) { awaitCancellation() } }))
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }).run()
        assertEquals(SelfCheckState.Phase.Done, s.phase)
        assertEquals(CheckStatus.Fail, s.of(SelfCheck.SANDBOX).status)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.APP_COPIES).status)
    }

    @Test
    fun anExceptionIsAFailureWithTheClassNameOnly() = runTest {
        val port = FakePort(facts, mapOf(SelfCheck.MAIN_SCREEN to { throw IllegalStateException("secret 10.0.0.1") }))
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }).run()
        assertEquals("error: IllegalStateException", s.of(SelfCheck.MAIN_SCREEN).detail)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.BROWSER).status)
    }

    @Test
    fun theTotalBudgetSkipsWhatIsLeft() = runTest {
        // \u6bcf\u9879\u7528\u6389 4 \u79d2,\u603b\u65f6\u9650 18 \u79d2:\u524d\u56db\u9879\u8dd1\u5b8c,\u7b2c\u4e94\u9879\u53ea\u5269 2 \u79d2\u3001\u8d85\u65f6,\u4e4b\u540e\u7684\u90fd\u56e0\u65f6\u95f4\u7528\u5b8c\u8df3\u8fc7
        val port = object : SelfCheckPort {
            override suspend fun facts(): DeviceFacts { delay(4_000); return facts }
            override suspend fun check(check: SelfCheck): CheckOutcome { delay(4_000); return CheckOutcome.pass("ok") }
            override suspend fun release() {}
        }
        val s = SelfCheckRunner(port, now = { testScheduler.currentTime }, budgetMs = 18_000).run()
        for (c in listOf(SelfCheck.DEVICE, SelfCheck.PERMISSIONS, SelfCheck.HELPER, SelfCheck.VIRTUAL_DISPLAY)) assertEquals(c.name, CheckStatus.Pass, s.of(c).status)
        assertEquals("timed out after 2 s", s.of(SelfCheck.APP_LAUNCH).detail)
        assertEquals(SelfCheck.APP_LAUNCH, s.of(SelfCheck.SCREEN_READING).blockedBy)
        for (c in listOf(SelfCheck.MAIN_SCREEN, SelfCheck.BROWSER, SelfCheck.SANDBOX, SelfCheck.APP_COPIES)) {
            assertEquals(c.name, CheckStatus.Skipped, s.of(c).status)
            assertEquals(c.name, Advice.OutOfTime, s.of(c).advice)
        }
    }

    @Test
    fun cancelStopsAtOnceMarksTheRestAndReleases() = runTest {
        val entered = CompletableDeferred<Unit>()
        val port = FakePort(facts, mapOf(SelfCheck.STAYS_ALIVE to { entered.complete(Unit); awaitCancellation() }))
        val runner = SelfCheckRunner(port, now = { testScheduler.currentTime })
        val job = launch { runner.run() }
        entered.await()
        assertEquals(CheckStatus.Running, runner.state.value.of(SelfCheck.STAYS_ALIVE).status)
        job.cancel()
        job.join()
        val s = runner.state.value
        assertEquals(SelfCheckState.Phase.Cancelled, s.phase)
        assertEquals(1, port.released)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.ACTIONS).status)
        for (c in listOf(SelfCheck.STAYS_ALIVE, SelfCheck.MAIN_SCREEN, SelfCheck.APP_COPIES)) {
            assertEquals(c.name, CheckStatus.Skipped, s.of(c).status)
            assertEquals(c.name, Advice.Cancelled, s.of(c).advice)
        }
        assertFalse(SelfCheck.MAIN_SCREEN in port.calls)
    }

    @Test
    fun stateShowsPendingBeforeRunning() {
        val s = SelfCheckState()
        assertEquals(SelfCheckState.Phase.Idle, s.phase)
        assertTrue(s.results.all { it.status == CheckStatus.Pending })
        assertNull(s.facts)
    }

    @Test
    fun environmentWithoutAWayToStartTheHelperFailsDeviceAndSkipsPhoneChecks() = runTest {
        val f = facts.copy(wirelessDebugging = false, developerOptionsPage = false, phoneControlUnavailable = true)
        val o = SelfCheckRunner.judgeDevice(f)
        assertEquals(CheckStatus.Fail, o.status)
        assertEquals(Advice.PhoneControlUnavailable, o.advice)
        assertTrue(o.detail, o.detail.contains("developer options page missing"))
        val s = SelfCheckRunner(FakePort(f), now = { testScheduler.currentTime }).run()
        assertEquals(CheckStatus.Skipped, s.of(SelfCheck.HELPER).status)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.BROWSER).status)
        assertEquals(CheckStatus.Pass, s.of(SelfCheck.SANDBOX).status)
    }
}
