package com.orbit.assistant.core.device.shell

import com.orbit.assistant.core.device.adb.AdbConnectionException
import com.orbit.assistant.core.device.adb.AdbKeyUnreadableException
import com.orbit.assistant.core.device.adb.AdbPairingException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinShellEngineTest {
    private val helper = MutableStateFlow<Any?>(null)

    private inner class FakePlatform : BuiltinShellPlatform {
        var pairedFlag = false
        var wireless: Boolean? = true
        var wifi = true
        var pairingPort: Int? = 37000
        var pairError: AdbPairingException.Reason? = null
        /** \u6bcf\u6b21\u8d77\u52a9\u624b\u7684\u7ed3\u679c:null = \u6210\u529f\u5e76\u4ea4\u63a5,\u5176\u4f59\u629b\u5bf9\u5e94\u5f02\u5e38;\u7528\u5b8c\u540e\u4e00\u76f4\u6210\u529f\u3002 */
        val launchResults = ArrayDeque<AdbConnectionException.Reason?>()
        var deliverOnLaunch = true
        var keyUnreadable = false
        val calls = mutableListOf<String>()

        override fun paired() = pairedFlag
        override fun setPaired(paired: Boolean) { pairedFlag = paired; calls += "paired=$paired" }
        override fun wirelessDebugging() = wireless
        override fun wifiConnected() = wifi
        /** \u914d\u5bf9\u7a97\u53e3\u6ca1\u5f00([pairingPort] \u4e3a null)\u65f6\u627e\u6ee1\u65f6\u9650\u624d\u8bf4\u6ca1\u627e\u5230\u3002 */
        override suspend fun findPairingPort(timeoutMs: Long) = pairingPort ?: run { delay(timeoutMs); null }
        override fun pair(port: Int, code: String) {
            calls += "pair $port $code"
            pairError?.let { throw AdbPairingException(it, "x") }
        }
        override suspend fun launchHelper() {
            calls += "launch"
            if (keyUnreadable) throw AdbKeyUnreadableException("cannot unwrap adbkey.bin")
            launchResults.removeFirstOrNull()?.let { throw AdbConnectionException(it, "x") }
            if (deliverOnLaunch) helper.value = "binder"
        }
        override fun stopHelper() { calls += "stop"; helper.value = null }
        override fun forget() { calls += "forget" }
        var usb = false
        override fun usbStarted() = usb
        override fun setUsbStarted(on: Boolean) { usb = on }

        /** \u300c\u7528 root \u542f\u52a8\u300d:\u662f\u5426\u8bf7\u6c42\u8fc7\u3001\u6709\u6ca1\u6709 su\u3001su \u8bb0\u4e0b\u7684\u660e\u786e\u7b54\u590d;[suAnswers] \u662f\u6bcf\u6b21\u7ecf su \u8d77\u52a9\u624b\u65f6 su \u7684\u7b54\u590d,\u7528\u5b8c\u540e\u4e00\u76f4\u7b54\u5e94\u3002 */
        var rootOn = false
        var suPresent = true
        var answered: SuAnswer? = null
        val suAnswers = ArrayDeque<SuAnswer>()
        fun enableRoot() {
            rootOn = true
            answered = SuAnswer.Granted
        }
        override fun rootStart() = RootStart.of(rootOn, suPresent, answered)
        override suspend fun launchHelperAsRoot(): SuAnswer? {
            calls += "su"
            if (!suPresent) return null
            val a = suAnswers.removeFirstOrNull() ?: SuAnswer.Granted
            if (a == SuAnswer.Granted && deliverOnLaunch) helper.value = "root"
            return a
        }
        override fun setRootAnswer(answer: SuAnswer?) { answered = answer }
        override fun requestRootStart(): Boolean {
            calls += "ask"
            answered = SuAnswer.Granted
            return true
        }

        var transportMode: ShellTransport = ShellTransport.Auto
        var shizuku = ShizukuPlatformState.Unavailable
        val shizukuResults = ArrayDeque<BuiltinShellFailure?>()
        var deliverOnShizukuLaunch = true

        override fun transport() = transportMode
        override fun setTransport(transport: ShellTransport) {
            transportMode = transport
            calls += "transport=$transport"
        }
        override fun shizukuState() = shizuku
        override suspend fun launchHelperViaShizuku(): BuiltinShellFailure? {
            calls += "shizuku"
            val failure = shizukuResults.removeFirstOrNull()
            if (failure != null) return failure
            if (deliverOnShizukuLaunch) helper.value = "shizuku"
            return null
        }
    }

    private val platform = FakePlatform()

    private fun TestScope.engine(
        backoff: Backoff = Backoff(baseMs = 1_000, maxMs = 8_000, maxAttempts = 3),
        autoOn: WirelessDebuggingAutoOn? = null,
    ) =
        BuiltinShellEngine(
            // \u4e0d\u7528 backgroundScope:advanceUntilIdle \u4e0d\u7b49\u540e\u53f0\u4efb\u52a1,\u770b\u95e8\u72d7\u7684\u91cd\u8bd5\u4f1a\u88ab\u8df3\u8fc7
            platform, helper, CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)),
            StandardTestDispatcher(testScheduler), backoff,
            graceMs = 3_000, handoffTimeoutMs = 10_000, autoOn = autoOn,
        )

    /** \u66ff\u7528\u6237\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5:\u5199\u7684\u662f\u5047\u5e73\u53f0\u7684\u5f00\u5173;[revert] \u4e3a true \u65f6\u50cf\u4e0d\u5141\u8bb8\u7684 Wi-Fi \u90a3\u6837,\u5199\u5b8c\u9a6c\u4e0a\u88ab\u7cfb\u7edf\u62e8\u56de\u3002 */
    private var wants = true
    private var revert = false
    private var switchWrites = 0

    private fun TestScope.autoOn() = WirelessDebuggingAutoOn(
        wants = { wants }, canWrite = { true },
        read = { platform.wireless.also { if (revert) platform.wireless = false } },
        write = { switchWrites++; platform.wireless = true; true },
        now = { testScheduler.currentTime },
    )

    private fun launches() = platform.calls.count { it == "launch" }
    private fun suCalls() = platform.calls.count { it == "su" }
    private fun shizukuCalls() = platform.calls.count { it == "shizuku" }

    @Test
    fun backoffDoublesAndStops() {
        val b = Backoff(baseMs = 1_000, maxMs = 5_000, maxAttempts = 4)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, null), (1..4).map { b.delayAfter(it) })
        assertEquals(5_000L, Backoff(baseMs = 1_000, maxMs = 5_000, maxAttempts = 10).delayAfter(6))
    }

    @Test
    fun failureReasonsMapToWhatTheUserShouldDo() {
        assertEquals(BuiltinShellFailure.WrongCode, BuiltinShellFailures.ofPairing(AdbPairingException.Reason.WRONG_CODE))
        assertEquals(BuiltinShellFailure.PairingWindowClosed, BuiltinShellFailures.ofPairing(AdbPairingException.Reason.CONNECT_FAILED))
        assertEquals(BuiltinShellFailure.Unknown, BuiltinShellFailures.ofPairing(AdbPairingException.Reason.TLS_FAILED))
        assertEquals(BuiltinShellFailure.NotLocal, BuiltinShellFailures.ofPairing(AdbPairingException.Reason.NOT_LOCAL))
        assertEquals(BuiltinShellFailure.AuthorizationRevoked, BuiltinShellFailures.ofConnection(AdbConnectionException.Reason.UNAUTHORIZED))
        assertEquals(BuiltinShellFailure.ConnectFailed, BuiltinShellFailures.ofConnection(AdbConnectionException.Reason.CONNECT_FAILED))
        assertEquals(BuiltinShellFailure.ConnectFailed, BuiltinShellFailures.ofConnection(AdbConnectionException.Reason.TLS_FAILED))
        assertEquals(BuiltinShellFailure.NotLocal, BuiltinShellFailures.ofConnection(AdbConnectionException.Reason.NOT_LOCAL))
        assertEquals(false, BuiltinShellFailures.retryable(BuiltinShellFailure.NotLocal))
    }

    @Test
    fun notPairedNeverLaunches() = runTest {
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
        e.need()
        advanceUntilIdle()
        assertEquals(0, launches())
    }

    @Test
    fun pairingThenLaunchEndsRunning() = runTest {
        val e = engine()
        e.startPairing("123456", null)
        assertEquals(listOf("pair 37000 123456", "paired=true", "launch"), platform.calls)
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun pairingFailuresAreReported() = runTest {
        val e = engine()
        platform.pairError = AdbPairingException.Reason.WRONG_CODE
        e.startPairing("123456", 40000)
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.WrongCode), e.status.value)
        assertEquals(false, platform.pairedFlag)
        platform.pairingPort = null
        e.startPairing("123456", null)
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.PairingWindowClosed), e.status.value)
    }

    /** \u8bca\u65ad\u4fe1\u606f\u7528\u7684\u6700\u8fd1\u4e00\u6b21\u51fa\u9519:\u5f02\u5e38\u7c7b\u522b\u3001\u539f\u56e0\u548c\u8bf4\u660e;\u8fde\u4e0a\u540e\u6e05\u7a7a\u3002 */
    @Test
    fun lastErrorRecordedAndClearedOnSuccess() = runTest {
        val e = engine()
        platform.pairError = AdbPairingException.Reason.WRONG_CODE
        e.startPairing("123456", 40000)
        assertEquals("AdbPairingException(WRONG_CODE): x", e.lastError)
        platform.pairError = null
        platform.launchResults += AdbConnectionException.Reason.UNAUTHORIZED
        e.startPairing("123456", 40000)
        assertEquals("AdbConnectionException(UNAUTHORIZED): x", e.lastError)
        e.retry()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(null, e.lastError)
    }

    @Test
    fun startupWaitsForRedeliveryBeforeLaunching() = runTest {
        platform.pairedFlag = true
        val e = engine()
        e.start()
        runCurrent()
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        advanceTimeBy(2_000)
        // \u8fd8\u6d3b\u7740\u7684\u52a9\u624b\u5728\u5bbd\u9650\u671f\u5185\u4ea4\u63a5\u4e86:\u4e0d\u7528\u518d\u7ecf adbd \u8d77
        helper.value = "old"
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(0, launches())
    }

    @Test
    fun startupLaunchesAfterGraceWhenNobodyDelivers() = runTest {
        platform.pairedFlag = true
        val e = engine()
        e.start()
        advanceTimeBy(2_999)
        assertEquals(0, launches())
        advanceUntilIdle()
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun deathIsFollowedByRestartWithBackoff() = runTest {
        platform.pairedFlag = true
        helper.value = "first"
        val e = engine()
        e.start()
        runCurrent()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        platform.launchResults += listOf(AdbConnectionException.Reason.CONNECT_FAILED, AdbConnectionException.Reason.CONNECT_FAILED)
        helper.value = null
        runCurrent()
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        advanceTimeBy(1_001)
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ConnectFailed), e.status.value)
        // \u7b2c 1 \u6b21\u5931\u8d25\u540e\u7b49 1 s,\u7b2c 2 \u6b21\u5931\u8d25\u540e\u7b49 2 s
        advanceTimeBy(1_001)
        assertEquals(2, launches())
        advanceTimeBy(1_000)
        assertEquals(2, launches())
        advanceUntilIdle()
        assertEquals(3, launches())
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun retriesStopAfterMaxAttemptsUntilAskedAgain() = runTest {
        platform.pairedFlag = true
        platform.launchResults += List(10) { AdbConnectionException.Reason.CONNECT_FAILED }
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(3, launches())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ConnectFailed), e.status.value)
        e.retry()
        assertEquals(4, launches())
    }

    @Test
    fun unreadableKeyAsksToPairAgainAndIsNotRetried() = runTest {
        platform.pairedFlag = true
        platform.keyUnreadable = true
        val e = engine()
        e.retry()
        advanceUntilIdle()
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.KeyUnreadable, BuiltinShellFix.RePair), e.status.value)
        assertTrue(e.lastError!!.startsWith("AdbKeyUnreadableException"))
    }

    @Test
    fun notLocalIsNotRetriedAsANetworkFailure() = runTest {
        platform.pairedFlag = true
        platform.wifi = false // \u4e5f\u4e0d\u80fd\u88ab\u4e8c\u6b21\u5f52\u6210 NoWifi
        platform.launchResults += AdbConnectionException.Reason.NOT_LOCAL
        val e = engine()
        e.retry()
        advanceUntilIdle()
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.NotLocal), e.status.value)
    }

    @Test
    fun revokedKeyAndMissingWifiAreNotRetriedAutomatically() = runTest {
        platform.pairedFlag = true
        platform.launchResults += AdbConnectionException.Reason.UNAUTHORIZED
        val e = engine()
        e.retry()
        advanceUntilIdle()
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.AuthorizationRevoked, BuiltinShellFix.RePair), e.status.value)

        platform.wifi = false
        platform.launchResults += AdbConnectionException.Reason.CONNECT_FAILED
        e.retry()
        advanceUntilIdle()
        assertEquals(2, launches())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.NoWifi), e.status.value)
    }

    @Test
    fun wifiComingBackRetriesAfterNoWifi() = runTest {
        platform.pairedFlag = true
        platform.wifi = false
        platform.launchResults += AdbConnectionException.Reason.CONNECT_FAILED
        val e = engine()
        e.retry()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.NoWifi), e.status.value)

        platform.wifi = true
        e.wifiAvailable()
        advanceUntilIdle()
        assertEquals(2, launches())
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun wifiComingBackIgnoredUnlessWaitingForWifi() = runTest {
        platform.pairedFlag = true
        platform.launchResults += AdbConnectionException.Reason.UNAUTHORIZED
        val e = engine()
        e.retry()
        advanceUntilIdle()
        e.wifiAvailable()
        advanceUntilIdle()
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.AuthorizationRevoked, BuiltinShellFix.RePair), e.status.value)
    }

    @Test
    fun wirelessDebuggingOffWaitsForTheSwitch() = runTest {
        platform.pairedFlag = true
        platform.wireless = false
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.WirelessDebuggingOff, e.status.value)
        assertEquals(0, launches())
        platform.wireless = true
        e.wirelessDebuggingChanged()
        advanceUntilIdle()
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun wirelessDebuggingOffIsTurnedOnWhenTheHelperIsNeeded() = runTest {
        platform.pairedFlag = true
        platform.wireless = false
        val e = engine(autoOn = autoOn())
        e.start()
        advanceUntilIdle()
        assertEquals(1, switchWrites)
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun revertedOnThisWifiStopsAndSaysSoUntilWifiChanges() = runTest {
        platform.pairedFlag = true
        platform.wireless = false
        revert = true
        val e = engine(autoOn = autoOn())
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.WifiNotAllowed), e.status.value)
        assertEquals(1, switchWrites)
        assertEquals(0, launches())

        // \u8981\u7528\u52a9\u624b\u3001\u5f00\u5173\u53c8\u53d8\u4e86:\u4e0d\u518d\u5199(\u6bcf\u5199\u4e00\u6b21\u7cfb\u7edf\u5c31\u5f39\u4e00\u6b21\u6846)
        e.need()
        e.wirelessDebuggingChanged()
        advanceUntilIdle()
        assertEquals(1, switchWrites)
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.WifiNotAllowed), e.status.value)

        // \u6362\u5230\u4e86\u5141\u8bb8\u8fc7\u7684 Wi-Fi:\u518d\u5199\u4e00\u6b21,\u8fd9\u6b21\u5f00\u7740
        revert = false
        e.wifiAvailable()
        advanceUntilIdle()
        assertEquals(2, switchWrites)
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun userRetryWritesAgainAfterARevert() = runTest {
        platform.pairedFlag = true
        platform.wireless = false
        revert = true
        val e = engine(autoOn = autoOn())
        e.retry()
        assertEquals(1, switchWrites)
        // \u7528\u6237\u5728\u7cfb\u7edf\u5f39\u6846\u91cc\u5141\u8bb8\u4e86\u3001\u518d\u70b9\u91cd\u8bd5
        revert = false
        e.retry()
        assertEquals(2, switchWrites)
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun switchOffInOrbitNeverWrites() = runTest {
        platform.pairedFlag = true
        platform.wireless = false
        wants = false
        val e = engine(autoOn = autoOn())
        e.start()
        advanceUntilIdle()
        e.wifiAvailable()
        e.need()
        advanceUntilIdle()
        assertEquals(0, switchWrites)
        assertEquals(BuiltinShellStatus.WirelessDebuggingOff, e.status.value)
    }

    @Test
    fun withoutWifiWaitsAndTurnsOnWhenWifiComesBack() = runTest {
        platform.pairedFlag = true
        platform.wireless = false
        platform.wifi = false
        val e = engine(autoOn = autoOn())
        e.start()
        advanceUntilIdle()
        assertEquals(0, switchWrites)
        assertEquals(BuiltinShellStatus.WirelessDebuggingOff, e.status.value)

        platform.wifi = true
        e.wifiAvailable()
        advanceUntilIdle()
        assertEquals(1, switchWrites)
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun launchedButNeverHandedOffIsHelperStartFailed() = runTest {
        platform.pairedFlag = true
        platform.deliverOnLaunch = false
        val e = engine(Backoff(maxAttempts = 1))
        e.retry()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.HelperStartFailed), e.status.value)
    }

    @Test
    fun needLaunchesOnceEvenIfCalledRepeatedly() = runTest {
        platform.pairedFlag = true
        val e = engine()
        e.need()
        e.need()
        advanceUntilIdle()
        assertEquals(1, launches())
    }

    @Test
    fun unpairStopsHelperAndForgets() = runTest {
        platform.pairedFlag = true
        helper.value = "h"
        val e = engine()
        e.start()
        runCurrent()
        e.unpair()
        advanceUntilIdle()
        assertTrue(platform.calls.containsAll(listOf("stop", "forget", "paired=false")))
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
        assertEquals(0, launches())
    }

    /** \u7535\u8111\u7ecf USB \u8d77\u7684\u52a9\u624b\u6ca1\u914d\u5bf9\u4e5f\u6536\u4e0b:\u72b6\u6001\u662f\u8fd0\u884c\u4e2d,\u5e76\u8bb0\u4e0b\u300c\u662f\u7535\u8111\u8d77\u7684\u300d;\u624b\u673a\u64cd\u4f5c\u548c\u914d\u5bf9\u8fc7\u7684\u4e00\u6837\u53ef\u7528\u3002 */
    @Test
    fun usbStartedHelperRunsWithoutPairing() = runTest {
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
        helper.value = "usb"
        runCurrent()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertTrue(platform.usb)
        assertEquals(false, e.paired)
        assertEquals(0, launches())
    }

    /** \u6ca1\u914d\u5bf9\u65f6\u7535\u8111\u8d77\u7684\u52a9\u624b\u505c\u4e86:\u4e0d\u5f53\u4f5c\u4ece\u6ca1\u8bbe\u7f6e\u8fc7,\u8bf4\u5b83\u505c\u4e86;Orbit \u81ea\u5df1\u4e0d\u53bb\u8d77(\u8d77\u4e0d\u6765)\u3002 */
    @Test
    fun usbHelperStoppingSaysSoAndDoesNotLaunch() = runTest {
        val e = engine()
        e.start()
        helper.value = "usb"
        runCurrent()
        helper.value = null
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.UsbHelperStopped), e.status.value)
        e.need()
        e.retry()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.UsbHelperStopped), e.status.value)
        assertEquals(0, launches())
        // \u518d\u8fd0\u884c\u4e00\u6b21\u547d\u4ee4,\u4e0d\u662f\u53bb\u914d\u5bf9\u65e0\u7ebf\u8c03\u8bd5
        assertEquals(BuiltinShellFix.RunUsbCommand, (e.status.value as BuiltinShellStatus.Failed).fix)
        assertEquals(HelperRestart.UsbCommand, e.restart)
    }

    /** \u7528\u7740\u7528\u7740\u65ad\u4e86(\u6bd4\u5982\u52a9\u624b\u6b63\u5728\u6362\u4e00\u4e2a\u65b0\u7684\u6765\u4ea4\u63a5):\u5148\u663e\u793a\u6b63\u5728\u8fde\u63a5,\u7b49\u4e00\u4f1a\u513f\u8fd8\u6ca1\u56de\u6765\u624d\u8bf4\u505c\u4e86\u3002 */
    @Test
    fun usbHelperDropMidRunGetsAGraceBeforeStopped() = runTest {
        val e = engine()
        e.start()
        helper.value = "usb"
        runCurrent()
        helper.value = null
        runCurrent()
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        advanceTimeBy(2_000)
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        // \u6362\u624b\u5b8c\u6210:\u65b0\u7684\u52a9\u624b\u6765\u4ea4\u63a5,\u4e00\u76f4\u6ca1\u6709\u95ea\u6210\u300c\u5df2\u505c\u6b62\u300d
        helper.value = "usb2"
        runCurrent()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(0, launches())
    }

    /** \u52a9\u624b\u505c\u4e86\u4ee5\u540e\u9760\u4ec0\u4e48\u518d\u8d77\u6765:\u6ca1\u8bbe\u7f6e\u3001\u53ea\u7528 USB \u547d\u4ee4\u8d77\u8fc7\u3001\u914d\u5bf9\u8fc7\u65e0\u7ebf\u8c03\u8bd5(\u914d\u5bf9\u8fc7\u4f18\u5148,\u54ea\u6015\u4e0a\u6b21\u662f\u7528\u547d\u4ee4\u8d77\u7684)\u3002 */
    @Test
    fun restartRouteFollowsHowTheHelperCameUp() = runTest {
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(HelperRestart.None, e.restart)
        helper.value = "usb"
        runCurrent()
        assertEquals(HelperRestart.UsbCommand, e.restart)
        platform.pairedFlag = true
        assertEquals(HelperRestart.Wireless, e.restart)
    }

    /** \u91cd\u542f\u540e(\u65b0\u8fdb\u7a0b)\u52a9\u624b\u6ca1\u6765\u4ea4\u63a5:\u5148\u7b49\u4e00\u4f1a\u513f(\u8fd8\u6d3b\u7740\u7684\u4f1a\u81ea\u5df1\u6765),\u7b49\u4e0d\u5230\u624d\u8bf4\u5b83\u505c\u4e86\u3002 */
    @Test
    fun afterRestartUsbHelperGetsAGraceThenStopped() = runTest {
        platform.usb = true
        val e = engine()
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        e.start()
        advanceTimeBy(2_000)
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.UsbHelperStopped), e.status.value)
        assertEquals(0, launches())
    }

    @Test
    fun usbHelperComingBackWithinGraceIsRunning() = runTest {
        platform.usb = true
        val e = engine()
        e.start()
        advanceTimeBy(1_000)
        helper.value = "usb"
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    /** \u914d\u5bf9\u8fc7\u5c31\u7167\u65e7\u7531\u770b\u95e8\u72d7\u7ecf\u65e0\u7ebf\u8c03\u8bd5\u91cd\u8d77,\u4e0d\u63d0\u793a\u8dd1\u547d\u4ee4\u3002 */
    @Test
    fun pairedUsbHelperIsRestartedWireless() = runTest {
        platform.usb = true
        platform.pairedFlag = true
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(1, launches())
    }

    /** \u89e3\u9664\u914d\u5bf9\u628a\u300c\u7535\u8111\u8d77\u8fc7\u300d\u4e5f\u5fd8\u6389:\u4e4b\u540e\u662f\u6ca1\u8bbe\u7f6e,\u4e0d\u662f\u300c\u505c\u4e86\u300d\u3002 */
    @Test
    fun unpairForgetsUsbStart() = runTest {
        val e = engine()
        e.start()
        helper.value = "usb"
        runCurrent()
        e.unpair()
        advanceUntilIdle()
        assertEquals(false, platform.usb)
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
    }

    @Test
    fun discoveryReportsFoundPort() = runTest {
        val e = engine()
        e.startDiscovery()
        assertEquals(PairingDiscovery.Searching, e.pairingDiscovery.value)
        advanceUntilIdle()
        assertEquals(PairingDiscovery.Found(37000), e.pairingDiscovery.value)
        e.stopDiscovery()
        assertEquals(PairingDiscovery.Idle, e.pairingDiscovery.value)
    }

    /** \u8fd8\u5728\u627e\u65f6\u518d\u5f00\u59cb\u4e00\u6b21(\u7528\u6237\u53c8\u56de\u5230\u914d\u5bf9\u8fd9\u4ef6\u4e8b\u4e0a),\u627e\u7684\u65f6\u9650\u4ece\u8fd9\u65f6\u91cd\u65b0\u7b97,\u4e0d\u6309\u7b2c\u4e00\u6b21\u5f00\u59cb\u7684\u65f6\u5019\u6536\u5de5\u3002 */
    @Test
    fun startingDiscoveryAgainRestartsTheSearchTime() = runTest {
        val e = engine()
        platform.pairingPort = null
        e.startDiscovery()
        advanceTimeBy(9 * 60_000L)
        e.startDiscovery()
        advanceTimeBy(9 * 60_000L)
        assertEquals(PairingDiscovery.Searching, e.pairingDiscovery.value)
        advanceTimeBy(2 * 60_000L)
        assertEquals(PairingDiscovery.Idle, e.pairingDiscovery.value)
    }

    /** \u6253\u5f00\u4e86\u300c\u7528 root \u542f\u52a8\u300d:\u6ca1\u914d\u5bf9\u4e5f\u7531\u770b\u95e8\u72d7\u7ecf su \u8d77\u52a9\u624b,\u4e0d\u78b0\u65e0\u7ebf\u8c03\u8bd5;\u4e0d\u8bb0\u6210\u300c\u7535\u8111\u8d77\u7684\u300d\u3002 */
    @Test
    fun rootStartLaunchesWithoutPairing() = runTest {
        platform.enableRoot()
        platform.wireless = false
        val e = engine()
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        assertTrue(e.rootStart)
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(1, suCalls())
        assertEquals(0, launches())
        assertEquals(false, platform.usb)
    }

    /** \u52a9\u624b\u6b7b\u4e86(\u6216\u91cd\u542f\u540e)\u7531\u770b\u95e8\u72d7\u7ecf su \u81ea\u5df1\u518d\u8d77,\u4e0d\u7528\u914d\u5bf9\u3001\u4e0d\u7528\u7535\u8111\u3002 */
    @Test
    fun rootRestartsTheHelperAfterItDies() = runTest {
        platform.enableRoot()
        val e = engine()
        e.start()
        advanceUntilIdle()
        helper.value = null
        runCurrent()
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(2, suCalls())
    }

    /** \u51e0\u6761\u8def\u90fd\u6709\u65f6\u5148\u8d70 root;root \u8d77\u4e0d\u6765(\u8fd9\u91cc\u662f\u4ea4\u63a5\u8d85\u65f6)\u4e14\u914d\u8fc7\u5bf9,\u63a5\u7740\u8d70\u65e0\u7ebf\u8c03\u8bd5\u3002 */
    @Test
    fun rootIsPreferredAndWirelessIsTheFallback() = runTest {
        platform.enableRoot()
        platform.pairedFlag = true
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(listOf("su"), platform.calls)
        helper.value = null
        platform.deliverOnLaunch = false
        advanceTimeBy(1_000)
        runCurrent()
        platform.deliverOnLaunch = true
        advanceUntilIdle()
        // \u7b2c\u4e8c\u6b21:su \u7b54\u5e94\u4e86\u5374\u6ca1\u7b49\u5230\u4ea4\u63a5,\u6362\u65e0\u7ebf\u8c03\u8bd5\u8d77\u6765
        assertEquals(listOf("su", "su", "launch"), platform.calls)
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    /** su \u62d2\u7edd\u4e86:\u8bb0\u4e0b\u6765,\u62a5\u300croot \u88ab\u62d2\u7edd\u300d,\u4e4b\u540e\u4e0d\u518d\u81ea\u5df1\u53bb\u95ee su(\u52a9\u624b\u9700\u8981\u65f6\u4e5f\u4e0d\u95ee),\u76f4\u5230\u7528\u6237\u70b9\u91cd\u8bd5\u3002 */
    @Test
    fun rootDenialIsRecordedAndNotRetriedUntilTheUserAsks() = runTest {
        platform.enableRoot()
        platform.suAnswers += SuAnswer.Denied
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.RootDenied), e.status.value)
        assertEquals(SuAnswer.Denied, platform.answered)
        assertEquals(false, e.rootStart)
        e.need()
        advanceTimeBy(120_000)
        advanceUntilIdle()
        assertEquals(1, suCalls())
        assertEquals(BuiltinShellFix.Retry, (e.status.value as BuiltinShellStatus.Failed).fix)
        // \u7528\u6237\u70b9\u4e86\u91cd\u8bd5:\u5e73\u53f0\u5f02\u6b65\u518d\u8bf7\u6c42\u6388\u6743,\u6b64\u65f6\u5c1a\u672a\u76f4\u63a5\u8d77\u52a9\u624b
        e.retry()
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)
        assertEquals(1, suCalls())
        assertEquals("ask", platform.calls.last())
        // \u6388\u6743\u5b8c\u6210\u540e\u5e73\u53f0\u901a\u77e5\u5f15\u64ce,\u624d\u6309\u65b0\u7b54\u590d\u542f\u52a8
        e.rootChanged()
        advanceUntilIdle()
        assertEquals(2, suCalls())
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    /** su \u4e0d\u56de\u8bdd\u3001\u5207\u4e0d\u5230 shell \u8eab\u4efd\u4e5f\u4e00\u6837\u4e0d\u53cd\u590d\u53bb\u95ee,\u5404\u81ea\u62a5\u81ea\u5df1\u7684\u539f\u56e0\u3002 */
    @Test
    fun rootNoAnswerAndWrongUidStopAndSaySo() = runTest {
        platform.enableRoot()
        platform.suAnswers += SuAnswer.NoAnswer
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.RootNoAnswer), e.status.value)
        platform.suAnswers += SuAnswer.WrongUid
        e.retry()
        e.rootChanged()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.RootNoShellUid), e.status.value)
        e.need()
        advanceUntilIdle()
        assertEquals(2, suCalls())
    }

    /** \u914d\u8fc7\u5bf9\u65f6 su \u62d2\u7edd\u4e86\u5c31\u8d70\u65e0\u7ebf\u8c03\u8bd5,\u72b6\u6001\u662f\u8fd0\u884c\u4e2d(root \u7684\u95ee\u9898\u5728\u8bbe\u7f6e\u91cc\u90a3\u4e00\u9879\u8bf4)\u3002 */
    @Test
    fun rootDeniedButPairedRunsOverWireless() = runTest {
        platform.enableRoot()
        platform.pairedFlag = true
        platform.suAnswers += SuAnswer.Denied
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(listOf("su", "launch"), platform.calls)
        helper.value = null
        advanceUntilIdle()
        // \u62d2\u7edd\u4e4b\u540e\u4e0d\u518d\u95ee su
        assertEquals(listOf("su", "launch", "launch"), platform.calls)
    }

    /** \u6253\u5f00\u4e86\u300c\u7528 root \u542f\u52a8\u300d,su \u5374\u6ca1\u4e86:\u6ca1\u914d\u5bf9\u65f6\u8bf4 root \u7528\u4e0d\u4e86\u4e86\u3002 */
    @Test
    fun rootGoneSaysSo() = runTest {
        platform.enableRoot()
        platform.suPresent = false
        val e = engine()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.RootUnavailable), e.status.value)
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.RootUnavailable), e.status.value)
        assertEquals(0, suCalls())
    }

    /** \u53ea\u8bb0\u5f55\u8fc7\u7528\u6237\u60f3\u7528\u65f6\u4ecd\u4e0d\u80fd\u81ea\u52a8\u95ee su;\u5fc5\u987b\u5df2\u6709\u660e\u786e\u7684\u6388\u6743\u7b54\u590d\u3002 */
    @Test
    fun rootStartNeverAsksWithoutStoredAuthorization() = runTest {
        platform.rootOn = true
        platform.answered = null
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
        assertEquals(0, suCalls())
    }

    /** \u7528\u6237\u5728\u8bbe\u7f6e\u91cc\u6388\u6743\u6216\u505c\u6b62\u81ea\u52a8\u542f\u52a8:\u52a9\u624b\u4e0d\u5728\u65f6\u6309\u65b0\u7684\u60c5\u51b5\u9a6c\u4e0a\u5904\u7406\u3002 */
    @Test
    fun rootSwitchChangesTakeEffectRightAway() = runTest {
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
        platform.enableRoot()
        e.rootChanged()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(1, suCalls())
        platform.rootOn = false
        helper.value = null
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
        assertEquals(1, suCalls())
    }

    // ---- Shizuku \u901a\u9053\u4e0e\u5207\u6362 ----

    @Test
    fun shellTransportParseDefaultsToAuto() {
        assertEquals(ShellTransport.Auto, ShellTransport.parse(null))
        assertEquals(ShellTransport.Auto, ShellTransport.parse(""))
        assertEquals(ShellTransport.Auto, ShellTransport.parse("unknown"))
        assertEquals(ShellTransport.Auto, ShellTransport.parse("auto"))
        assertEquals(ShellTransport.WirelessDebugging, ShellTransport.parse("WirelessDebugging"))
        assertEquals(ShellTransport.WirelessDebugging, ShellTransport.parse("wirelessdebugging"))
        assertEquals(ShellTransport.Shizuku, ShellTransport.parse(" shizuku "))
    }

    @Test
    fun shizukuPlatformStateMapsReadyAndFailures() {
        assertFalse(ShizukuPlatformState.Unavailable.ready)
        assertEquals(BuiltinShellFailure.ShizukuNotInstalled, ShizukuPlatformState.Unavailable.failure())
        assertEquals(
            BuiltinShellFailure.ShizukuNotRunning,
            ShizukuPlatformState(installed = true, running = false, permissionGranted = false).failure(),
        )
        assertEquals(
            BuiltinShellFailure.ShizukuPermissionNeeded,
            ShizukuPlatformState(installed = true, running = true, permissionGranted = false).failure(),
        )
        val ready = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        assertTrue(ready.ready)
        assertEquals(BuiltinShellFailure.ShizukuBindFailed, ready.failure())
        assertTrue(BuiltinShellFailures.retryable(BuiltinShellFailure.ShizukuBindFailed))
        assertFalse(BuiltinShellFailures.retryable(BuiltinShellFailure.ShizukuNotInstalled))
        assertFalse(BuiltinShellFailures.retryable(BuiltinShellFailure.ShizukuNotRunning))
        assertFalse(BuiltinShellFailures.retryable(BuiltinShellFailure.ShizukuPermissionNeeded))
    }

    @Test
    fun autoModeConnectsViaShizukuWithoutWifiOrPairing() = runTest {
        platform.wifi = false
        platform.wireless = false
        platform.pairedFlag = false
        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        val e = engine()
        assertEquals(ShellTransport.Auto, e.transport)
        assertTrue(e.shizukuStart)
        assertEquals(HelperRestart.Shizuku, e.restart)
        assertEquals(BuiltinShellStatus.Connecting, e.status.value)

        e.start()
        runCurrent()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals(1, shizukuCalls())
        assertEquals(0, launches())
        assertEquals(0, suCalls())
        assertFalse(platform.usb)
        assertEquals(null, e.lastError)
    }

    @Test
    fun autoModeFallsBackToWirelessWhenShizukuNotRunningPermissionMissingOrBindFails() = runTest {
        platform.pairedFlag = true
        platform.shizuku = ShizukuPlatformState(installed = true, running = false, permissionGranted = true)
        val scope1 = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val e1 = BuiltinShellEngine(platform, helper, scope1, StandardTestDispatcher(testScheduler), Backoff(baseMs = 1_000, maxMs = 8_000, maxAttempts = 3), graceMs = 3_000, handoffTimeoutMs = 10_000)
        assertEquals(HelperRestart.Wireless, e1.restart)
        e1.start()
        advanceUntilIdle()
        assertEquals(0, shizukuCalls())
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Running, e1.status.value)
        scope1.coroutineContext[kotlinx.coroutines.Job]?.cancel()

        helper.value = null
        platform.calls.clear()
        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = false)
        val scope2 = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val e2 = BuiltinShellEngine(platform, helper, scope2, StandardTestDispatcher(testScheduler), Backoff(baseMs = 1_000, maxMs = 8_000, maxAttempts = 3), graceMs = 3_000, handoffTimeoutMs = 10_000)
        e2.start()
        advanceUntilIdle()
        assertEquals(0, shizukuCalls())
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Running, e2.status.value)
        scope2.coroutineContext[kotlinx.coroutines.Job]?.cancel()

        helper.value = null
        platform.calls.clear()
        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        platform.shizukuResults += BuiltinShellFailure.ShizukuBindFailed
        val e3 = engine()
        e3.start()
        advanceUntilIdle()
        assertEquals(listOf("shizuku", "launch"), platform.calls)
        assertEquals(BuiltinShellStatus.Running, e3.status.value)
        assertEquals(null, e3.lastError)
    }

    @Test
    fun autoModeStopsInFlightShizukuBeforeFallingBackToWirelessOnTimeout() = runTest {
        platform.pairedFlag = true
        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        platform.deliverOnShizukuLaunch = false
        platform.deliverOnLaunch = true
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(listOf("shizuku", "stop", "launch"), platform.calls)
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals("binder", helper.value)
        assertEquals(null, e.lastError)
    }

    @Test
    fun autoModeReportsShizukuNotRunningWhenInstalledAndUnpairedThenConnectsOnRetryAndShizukuChanged() = runTest {
        platform.pairedFlag = false
        platform.shizuku = ShizukuPlatformState(installed = true, running = false, permissionGranted = true)
        val e = engine()
        assertEquals(HelperRestart.Shizuku, e.restart)
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuNotRunning), e.status.value)
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuNotRunning), e.status.value)
        assertEquals(BuiltinShellFix.Retry, (e.status.value as BuiltinShellStatus.Failed).fix)
        assertEquals(0, shizukuCalls())
        assertEquals(0, launches())

        // Shizuku \u542f\u52a8\u540e\u70b9 retry \u76f4\u63a5\u8fde\u4e0a
        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        e.retry()
        advanceUntilIdle()
        assertEquals(1, shizukuCalls())
        assertEquals(BuiltinShellStatus.Running, e.status.value)

        // \u4e4b\u540e Shizuku \u505c\u4e86\u4e14\u52a9\u624b\u65ad\u5f00:\u62a5 ShizukuNotRunning,\u7b49 Shizuku \u518d\u8d77\u6765\u901a\u77e5\u5f15\u64ce\u540e\u81ea\u52a8\u8fde\u4e0a
        platform.shizuku = ShizukuPlatformState(installed = true, running = false, permissionGranted = true)
        helper.value = null
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuNotRunning), e.status.value)
        assertFalse(platform.usb)

        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        e.shizukuChanged()
        advanceUntilIdle()
        assertEquals(2, shizukuCalls())
        assertEquals(BuiltinShellStatus.Running, e.status.value)
    }

    @Test
    fun shizukuModeReportsAllShizukuFailuresWithoutWirelessOrRootFallback() = runTest {
        platform.transportMode = ShellTransport.Shizuku
        platform.pairedFlag = true
        platform.enableRoot()

        platform.shizuku = ShizukuPlatformState.Unavailable
        val notInstalled = engine()
        assertEquals(HelperRestart.Shizuku, notInstalled.restart)
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuNotInstalled), notInstalled.status.value)
        notInstalled.start()
        advanceUntilIdle()
        notInstalled.retry()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuNotInstalled), notInstalled.status.value)
        assertEquals(0, launches())
        assertEquals(0, suCalls())
        assertEquals(0, shizukuCalls())

        platform.shizuku = ShizukuPlatformState(installed = true, running = false, permissionGranted = false)
        val notRunning = engine()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuNotRunning), notRunning.status.value)

        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = false)
        val noPerm = engine()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuPermissionNeeded), noPerm.status.value)

        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        platform.shizukuResults += List(10) { BuiltinShellFailure.ShizukuBindFailed }
        val bindFailed = engine()
        bindFailed.start()
        advanceUntilIdle()
        assertEquals(3, shizukuCalls())
        assertEquals(0, launches())
        assertEquals(0, suCalls())
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuBindFailed), bindFailed.status.value)
        assertEquals("shizuku: ShizukuBindFailed", bindFailed.lastError)

        // \u8c03\u8d77\u8fd4\u56de null \u5374\u4e00\u76f4\u6ca1\u4ea4\u63a5\u8fc7\u6765\u65f6,\u8d85\u65f6\u62a5 ShizukuBindFailed
        platform.calls.clear()
        platform.shizukuResults.clear()
        platform.deliverOnShizukuLaunch = false
        val handoffTimeout = engine(backoff = Backoff(maxAttempts = 1))
        handoffTimeout.retry()
        assertEquals(BuiltinShellStatus.Failed(BuiltinShellFailure.ShizukuBindFailed), handoffTimeout.status.value)
        assertEquals("helper handoff timed out (shizuku)", handoffTimeout.lastError)
        assertEquals(0, launches())
        assertEquals(0, suCalls())
    }

    @Test
    fun wirelessDebuggingModeIgnoresReadyShizuku() = runTest {
        platform.transportMode = ShellTransport.WirelessDebugging
        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        platform.pairedFlag = false
        val unpaired = engine()
        assertEquals(ShellTransport.WirelessDebugging, unpaired.transport)
        assertFalse(unpaired.shizukuStart)
        assertEquals(HelperRestart.None, unpaired.restart)
        unpaired.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.NotPaired, unpaired.status.value)
        unpaired.shizukuChanged()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.NotPaired, unpaired.status.value)
        assertEquals(0, shizukuCalls())

        platform.pairedFlag = true
        val paired = engine()
        assertFalse(paired.shizukuStart)
        assertEquals(HelperRestart.Wireless, paired.restart)
        paired.start()
        advanceUntilIdle()
        assertEquals(0, shizukuCalls())
        assertEquals(1, launches())
        assertEquals(BuiltinShellStatus.Running, paired.status.value)
    }

    @Test
    fun selectTransportSwitchesBetweenShizukuAndWirelessDebugging() = runTest {
        platform.pairedFlag = true
        platform.shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)
        val e = engine()
        e.start()
        advanceUntilIdle()
        assertEquals(BuiltinShellStatus.Running, e.status.value)
        assertEquals("shizuku", helper.value)
        assertEquals(1, shizukuCalls())

        // \u5207\u5230\u540c\u4e00\u901a\u9053\u4e0d\u91cd\u542f\u52a9\u624b
        e.selectTransport(ShellTransport.Auto)
        advanceUntilIdle()
        assertEquals(0, platform.calls.count { it == "stop" })

        // \u5207\u5230\u4ec5\u65e0\u7ebf\u8c03\u8bd5:\u505c\u6389 Shizuku \u8d77\u7684\u52a9\u624b,\u7acb\u5373\u7ecf\u65e0\u7ebf\u8c03\u8bd5\u91cd\u8d77
        e.selectTransport(ShellTransport.WirelessDebugging)
        runCurrent()
        assertEquals(1, launches())
        assertEquals("binder", helper.value)
        assertEquals(BuiltinShellStatus.Running, e.status.value)

        // \u5207\u5230\u4ec5 Shizuku:\u505c\u6389\u65e0\u7ebf\u8c03\u8bd5\u52a9\u624b,\u7acb\u5373\u7ecf Shizuku \u91cd\u8d77
        e.selectTransport(ShellTransport.Shizuku)
        runCurrent()
        assertEquals(2, shizukuCalls())
        assertEquals("shizuku", helper.value)
        assertEquals(BuiltinShellStatus.Running, e.status.value)

        // \u6ca1\u914d\u5bf9\u65f6\u5207\u5230\u4ec5\u65e0\u7ebf\u8c03\u8bd5:\u505c\u6389\u52a9\u624b,\u56de\u5230 NotPaired
        platform.pairedFlag = false
        e.selectTransport(ShellTransport.WirelessDebugging)
        advanceUntilIdle()
        assertEquals(null, helper.value)
        assertEquals(BuiltinShellStatus.NotPaired, e.status.value)
    }
}
