package com.orbit.assistant.core.device.shell

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WirelessDebuggingAutoOnTest {
    /** \u5047\u7684\u7cfb\u7edf\u5f00\u5173:[revert] \u4e3a true \u65f6\u5199\u4e86\u6253\u5f00\u8fc7\u4e00\u4f1a\u513f\u53c8\u88ab\u7cfb\u7edf\u62e8\u56de\u5173\u7740(\u4e0d\u5141\u8bb8\u7684 Wi-Fi)\u3002 */
    private inner class FakeSwitch {
        var on: Boolean? = false
        var revert = false
        var refuse = false
        var throws = false
        var writes = 0
        private var readsSinceWrite = 0

        fun read(): Boolean? {
            // \u539f\u7248\u6536\u5230\u8bbe\u7f6e\u53d8\u5316\u540e\u624d\u62e8\u56de:\u5199\u5b8c\u5148\u8bfb\u5230\u6253\u5f00,\u968f\u540e\u8bfb\u5230\u5173\u7740
            if (revert && on == true && ++readsSinceWrite > 1) on = false
            return on
        }

        fun write(): Boolean {
            writes++
            if (throws) throw SecurityException("denied")
            if (refuse) return false
            on = true
            readsSinceWrite = 0
            return true
        }
    }

    private val switch = FakeSwitch()
    private var wants = true
    private var canWrite = true
    private var clock = 0L

    private fun TestScope.autoOn() = WirelessDebuggingAutoOn(
        wants = { wants }, canWrite = { canWrite }, read = switch::read, write = switch::write,
        now = { clock + testScheduler.currentTime },
    )

    @Test
    fun decideNeedsConsentPermissionAndWifi() {
        fun d(wants: Boolean = true, canWrite: Boolean = true, wifi: Boolean = true, blocked: AutoOnBlock? = null, writes: Int = 0, since: Long = Long.MAX_VALUE) =
            WirelessDebuggingAutoOn.decide(wants, canWrite, wifi, blocked, writes, since)

        assertEquals(AutoOnGate.Act, d())
        // \u7528\u6237\u5173\u6389\u4e86\u8fd9\u4e00\u9879:\u4e0d\u7ba1\u522b\u7684,\u4e00\u5f8b\u4e0d\u5199
        assertEquals(AutoOnGate.Skip(AutoOnSkip.Declined), d(wants = false, blocked = AutoOnBlock.NotAllowedHere, wifi = false))
        assertEquals(AutoOnGate.Skip(AutoOnSkip.NoPermission), d(canWrite = false))
        assertEquals(AutoOnGate.Skip(AutoOnSkip.NoWifi), d(wifi = false))
        AutoOnBlock.entries.forEach { assertEquals(AutoOnGate.Skip(AutoOnSkip.Blocked), d(blocked = it)) }
        assertEquals(AutoOnGate.Skip(AutoOnSkip.Blocked), d(writes = WirelessDebuggingAutoOn.MAX_WRITES))
    }

    @Test
    fun writesAreSpacedOutWithBackoff() {
        assertEquals(
            listOf(0L, 10_000L, 20_000L, 40_000L),
            (0..3).map(WirelessDebuggingAutoOn::gapAfter),
        )
        assertEquals(WirelessDebuggingAutoOn.MAX_GAP_MS, WirelessDebuggingAutoOn.gapAfter(30))
        assertEquals(AutoOnGate.Wait(6_000), WirelessDebuggingAutoOn.decide(true, true, true, null, 1, 4_000))
        assertEquals(AutoOnGate.Act, WirelessDebuggingAutoOn.decide(true, true, true, null, 1, 10_000))
    }

    @Test
    fun turnsOnAndStaysOnOnAnAllowedNetwork() = runTest {
        val a = autoOn()
        assertEquals(AutoOnGate.Act, a.gate(wifi = true))
        assertTrue(a.turnOn())
        assertEquals(true, switch.on)
        assertNull(a.blocked.value)
        assertFalse(a.writing)
        // \u7d27\u63a5\u7740\u53c8\u8981\u5199:\u6309\u9000\u907f\u7b49
        assertTrue(a.gate(wifi = true) is AutoOnGate.Wait)
    }

    @Test
    fun revertedBySystemStopsUntilReset() = runTest {
        switch.revert = true
        val a = autoOn()
        assertFalse(a.turnOn())
        assertEquals(AutoOnBlock.NotAllowedHere, a.blocked.value)
        assertEquals(false, switch.on)
        // \u505c\u4e0b\u540e\u8fc7\u591a\u4e45\u90fd\u4e0d\u518d\u5199(\u6bcf\u5199\u4e00\u6b21\u7cfb\u7edf\u5c31\u5f39\u4e00\u6b21\u6846)
        clock += 3_600_000
        assertEquals(AutoOnGate.Skip(AutoOnSkip.Blocked), a.gate(wifi = true))
        assertEquals(1, switch.writes)

        // \u6362\u4e86 Wi-Fi\u3001\u7528\u6237\u4eb2\u624b\u6253\u5f00\u6216\u70b9\u4e86\u91cd\u8bd5:\u4ece\u5934\u7b97
        a.reset()
        assertNull(a.blocked.value)
        assertEquals(AutoOnGate.Act, a.gate(wifi = true))
    }

    @Test
    fun refusedWriteStops() = runTest {
        switch.refuse = true
        val a = autoOn()
        assertFalse(a.turnOn())
        assertEquals(AutoOnBlock.Refused, a.blocked.value)

        a.reset()
        switch.refuse = false
        switch.throws = true
        assertFalse(a.turnOn())
        assertEquals(AutoOnBlock.Refused, a.blocked.value)
        assertFalse(a.writing)
    }

    @Test
    fun givesUpAfterTooManyWritesWithoutTheHelper() = runTest {
        val a = autoOn()
        repeat(WirelessDebuggingAutoOn.MAX_WRITES) {
            clock += 3_600_000
            assertEquals(AutoOnGate.Act, a.gate(wifi = true))
            assertTrue(a.turnOn())
            // \u7cfb\u7edf(\u6216\u522b\u7684\u539f\u56e0)\u53c8\u628a\u5b83\u5173\u4e86,\u52a9\u624b\u6ca1\u8d77\u6765
            switch.on = false
        }
        clock += 3_600_000
        assertEquals(AutoOnGate.Skip(AutoOnSkip.Blocked), a.gate(wifi = true))
        assertEquals(AutoOnBlock.GaveUp, a.blocked.value)
        // \u52a9\u624b\u8d77\u6765\u4e86(\u5f15\u64ce\u8c03 reset):\u91cd\u65b0\u8ba1\u6570
        a.reset()
        assertEquals(AutoOnGate.Act, a.gate(wifi = true))
    }

    @Test
    fun consentOffNeverWrites() = runTest {
        wants = false
        val a = autoOn()
        assertEquals(AutoOnGate.Skip(AutoOnSkip.Declined), a.gate(wifi = true))
        assertEquals(0, switch.writes)
    }
}
