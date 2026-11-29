package com.orbit.assistant.core.device.shell

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
/**
 * \u6682\u505c Orbit \u65f6\u5185\u7f6e\u52a9\u624b\u7684\u6295\u5f71:\u6682\u505c\u6807\u8bb0(\u552f\u4e00\u771f\u76f8\u6765\u6e90)\u7531\u6d4b\u8bd5\u6301\u6709,\u5f15\u64ce\u6bcf\u6b21\u90fd\u73b0\u8bfb\u5b83;
 * [BuiltinShellEngine.pauseChanged] \u53ea\u662f\u901a\u77e5\u5b83\u6309\u6807\u8bb0\u91cd\u65b0\u6295\u5f71\u3002
 */
class BuiltinShellEnginePauseTest {
    private class StubPlatform(
        val helper: MutableStateFlow<Any?>,
        var pairedFlag: Boolean = false,
    ) : BuiltinShellPlatform {
        var usbFlag = false
        var currentTransport: ShellTransport = ShellTransport.Auto
        var shizuku: ShizukuPlatformState = ShizukuPlatformState.Unavailable
        var launchGate: CompletableDeferred<Unit>? = null
        var autoAttachOnLaunch = true
        val calls = mutableListOf<String>()

        override fun paired(): Boolean = pairedFlag
        override fun setPaired(paired: Boolean) { pairedFlag = paired }
        var wireless = true
        override fun wirelessDebugging(): Boolean = wireless
        override fun wifiConnected(): Boolean = true
        override suspend fun findPairingPort(timeoutMs: Long): Int? = null
        override fun pair(port: Int, code: String) { calls += "pair $code" }
        override suspend fun launchHelper() {
            calls += "launch"
            launchGate?.await()
            if (autoAttachOnLaunch) {
                helper.value = "helper-${calls.size}"
            }
        }
        override fun stopHelper() {
            calls += "stop"
            helper.value = null
        }
        override fun forget() { calls += "forget" }
        override fun usbStarted(): Boolean = usbFlag
        override fun setUsbStarted(on: Boolean) { usbFlag = on }
        override fun transport(): ShellTransport = currentTransport
        override fun setTransport(transport: ShellTransport) { currentTransport = transport }
        override fun shizukuState(): ShizukuPlatformState = shizuku
    }

    /** \u6682\u505c\u6807\u8bb0,\u50cf\u771f\u673a\u4e0a\u7684\u6301\u4e45\u5f00\u5173\u4e00\u6837\u7531\u5f15\u64ce\u4e4b\u5916\u6301\u6709\u3002 */
    private var pausedFlag = false

    private fun BuiltinShellEngine.pause() { pausedFlag = true; pauseChanged() }
    private fun BuiltinShellEngine.resume() { pausedFlag = false; pauseChanged() }

    private fun TestScope.makeEngine(paired: Boolean = false, initialHelper: Any? = null, autoOn: ((StubPlatform) -> WirelessDebuggingAutoOn)? = null): Pair<BuiltinShellEngine, StubPlatform> {
        val helper = MutableStateFlow(initialHelper)
        val platform = StubPlatform(helper, pairedFlag = paired)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = BuiltinShellEngine(
            platform = platform,
            helper = helper,
            scope = CoroutineScope(SupervisorJob() + dispatcher),
            io = dispatcher,
            graceMs = 0,
            pausedFlag = { pausedFlag },
            autoOn = autoOn?.invoke(platform),
        )
        return engine to platform
    }

    @Test
    fun pauseStopsHelperAndWatchdogWithoutForgetting() = runTest {
        val (e, platform) = makeEngine(paired = true, initialHelper = "first")
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)

        e.pause()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        assertTrue(e.paused)
        assertTrue(e.paired)
        assertEquals(listOf("stop"), platform.calls.filter { it == "stop" })
        assertFalse(platform.calls.any { it == "forget" })

        advanceUntilIdle()
        e.need()
        e.retry()
        e.wifiAvailable()
        e.wirelessDebuggingChanged()
        advanceUntilIdle()
        assertEquals(0, platform.calls.count { it == "launch" })
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
    }

    @Test
    fun resumeReconnectsWithSavedPairing() = runTest {
        val (e, platform) = makeEngine(paired = true, initialHelper = "first")
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)

        e.pause()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        e.resume()
        assertFalse(e.paused)
        advanceUntilIdle()
        assertEquals(1, platform.calls.count { it == "launch" })
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertFalse(platform.calls.any { it.startsWith("pair ") })
    }

    @Test
    fun pauseBeforeStartKeepsHelperStopped() = runTest {
        val (e, platform) = makeEngine(paired = true)
        e.pause()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        assertEquals(0, platform.calls.count { it == "launch" })

        e.resume()
        advanceUntilIdle()
        assertEquals(1, platform.calls.count { it == "launch" })
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun resumeWithoutPairingDoesNotLaunch() = runTest {
        val (e, platform) = makeEngine(paired = false)
        e.pause()
        e.resume()
        advanceUntilIdle()
        assertEquals(0, platform.calls.count { it == "launch" })
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
    }

    @Test
    fun pauseDuringInFlightLaunchStopsLateAttachingHelper() = runTest {
        val (e, platform) = makeEngine(paired = true)
        val gate = CompletableDeferred<Unit>()
        platform.launchGate = gate
        platform.autoAttachOnLaunch = false

        e.start()
        runCurrent()
        assertEquals(1, platform.calls.count { it == "launch" })

        e.pause()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        assertEquals(1, platform.calls.count { it == "stop" })

        gate.complete(Unit)
        runCurrent()
        platform.helper.value = "late-helper"
        advanceUntilIdle()

        assertTrue(platform.calls.count { it == "stop" } >= 2)
        assertNull(platform.helper.value)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
    }

    @Test
    fun shizukuChangedAndSelectTransportWhilePausedKeepPausedStatus() = runTest {
        val (e, platform) = makeEngine(paired = false)
        platform.currentTransport = ShellTransport.Auto
        platform.shizuku = ShizukuPlatformState(installed = true, running = false, permissionGranted = false)
        e.start()
        advanceUntilIdle()

        e.pause()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)

        e.shizukuChanged()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)

        e.selectTransport(ShellTransport.Shizuku)
        advanceUntilIdle()
        assertEquals(ShellTransport.Shizuku, platform.currentTransport)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)

        e.shizukuChanged()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        assertEquals(0, platform.calls.count { it == "launch" })
    }

    @Test
    fun persistedPauseFlagGatesWatchdogFromStartupAndBlocksDiscoveryAndPairing() = runTest {
        pausedFlag = true
        val (e, platform) = makeEngine(paired = true)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        assertTrue(e.paused)

        e.start()
        advanceUntilIdle()
        assertEquals(0, platform.calls.count { it == "launch" })
        assertEquals(BuiltinShellStatus.Paused, e.status.value)

        e.need()
        e.shizukuChanged()
        e.startDiscovery()
        e.startPairing("123456", 37000)
        advanceUntilIdle()
        assertEquals(0, platform.calls.count { it == "launch" })
        assertEquals(0, platform.calls.count { it.startsWith("pair ") })
        assertEquals(PairingDiscovery.Idle, e.pairingDiscovery.value)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)

        e.resume()
        advanceUntilIdle()
        assertEquals(1, platform.calls.count { it == "launch" })
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun lateHandoffAfterFlagFlipsIsStoppedEvenBeforeTheEngineIsNotified() = runTest {
        // \u6807\u8bb0\u5df2\u7ecf\u5199\u6210\u300c\u6682\u505c\u300d,\u901a\u77e5\u5f15\u64ce\u4e4b\u524d\u7535\u8111\u90a3\u8fb9\u6070\u597d\u4ea4\u63a5\u6765\u4e00\u4e2a\u52a9\u624b:\u5f15\u64ce\u73b0\u8bfb\u6807\u8bb0,\u5f53\u573a\u505c\u6389\u5b83\u3002
        val (e, platform) = makeEngine(paired = true)
        platform.autoAttachOnLaunch = false
        e.start()
        advanceUntilIdle()

        pausedFlag = true
        platform.helper.value = "late-helper"
        advanceUntilIdle()

        assertNull(platform.helper.value)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        e.retry()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
    }

    @Test
    fun resumeKeepsPairingAndNeverAsksForANewCode() = runTest {
        val (e, platform) = makeEngine(paired = true, initialHelper = "first")
        e.start()
        advanceUntilIdle()
        e.pause()
        advanceUntilIdle()
        assertTrue(e.paired)
        e.resume()
        advanceUntilIdle()
        assertTrue(e.paired)
        assertTrue(platform.pairedFlag)
        assertFalse(platform.calls.any { it == "forget" || it.startsWith("pair ") })
    }

    private var switchOffWrites = 0

    /** \u66ff\u7528\u6237\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5:\u5199\u7684\u662f\u5047\u5e73\u53f0\u7684\u5f00\u5173\u3002 */
    private fun TestScope.autoOn(platform: StubPlatform) = WirelessDebuggingAutoOn(
        wants = { true }, canWrite = { true },
        read = { platform.wireless },
        write = { platform.wireless = true; true },
        writeOff = { switchOffWrites++; platform.wireless = false; true },
        now = { testScheduler.currentTime },
    )

    @Test
    fun pauseWhileWaitingForWirelessDebuggingAbortsAndTurnsItBackOff() = runTest {
        val (e, platform) = makeEngine(paired = true, autoOn = { autoOn(it) })
        platform.wireless = false
        e.start()
        runCurrent()
        // \u65e0\u7ebf\u8c03\u8bd5\u5df2\u5199\u6210\u6253\u5f00,\u6b63\u7b49\u7cfb\u7edf\u5904\u7406(\u8fd8\u6ca1\u53bb\u8fde)
        assertTrue(platform.wireless)
        assertEquals(0, platform.calls.count { it == "launch" })

        e.pause()
        advanceUntilIdle()

        assertEquals(0, platform.calls.count { it == "launch" })
        assertFalse(platform.wireless)
        assertEquals(1, switchOffWrites)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
        assertTrue(e.paired)
    }

    @Test
    fun pauseMidConnectAfterTurningWirelessOnStopsAndTurnsItBackOff() = runTest {
        val (e, platform) = makeEngine(paired = true, autoOn = { autoOn(it) })
        platform.wireless = false
        val gate = CompletableDeferred<Unit>()
        platform.launchGate = gate
        e.start()
        advanceTimeBy(WirelessDebuggingAutoOn.SETTLE_MS + 1_000)
        runCurrent()
        assertEquals(1, platform.calls.count { it == "launch" })

        e.pause()
        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(platform.helper.value)
        assertFalse(platform.wireless)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
    }

    @Test
    fun pauseWithoutTurningWirelessOnLeavesTheSwitchAlone() = runTest {
        // \u65e0\u7ebf\u8c03\u8bd5\u672c\u6765\u5c31\u5f00\u7740:\u6682\u505c\u4e2d\u65ad\u8fde\u63a5\u65f6\u4e0d\u53bb\u52a8\u5b83(\u5173\u5b83\u662f\u6682\u505c\u9875\u7684\u4e8b)\u3002
        val (e, platform) = makeEngine(paired = true, autoOn = { autoOn(it) })
        val gate = CompletableDeferred<Unit>()
        platform.launchGate = gate
        e.start()
        runCurrent()
        e.pause()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(0, switchOffWrites)
        assertEquals(BuiltinShellStatus.Paused, e.status.value)
    }
}
