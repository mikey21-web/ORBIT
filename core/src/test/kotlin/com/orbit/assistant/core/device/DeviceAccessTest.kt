package com.orbit.assistant.core.device

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DeviceAccessTest {
    private class Store : DeviceAccessStore {
        override var enabled = true
        override var localEnabled = false
        override val credentialConfigured get() = kind != null
        override var attemptBlocked = false
        var localBlocked = false
        var kind: CredentialKind? = CredentialKind.Pin
        var last: DeviceCredential? = null
        var beginHook: () -> Unit = {}
        var beginLocalHook: () -> Unit = {}
        override fun credential() = kind?.let { DeviceCredential(it, if (it == CredentialKind.Pin) "123456".toCharArray() else "Test pass!".toCharArray()).also { last = it } }
        override fun beginAttempt(credential: DeviceCredential): Boolean {
            if (attemptBlocked || !enabled) return false
            attemptBlocked = true
            beginHook()
            return true
        }
        override fun beginLocalAttempt(): Boolean {
            if (localBlocked || !localEnabled) return false
            localBlocked = true
            beginLocalHook()
            return true
        }
        override fun completeAttempt(credential: DeviceCredential) { attemptBlocked = false; localBlocked = false }
    }
    private class Port : DeviceAccessPort {
        var current = DeviceState(false, true, true, true, true, true)
        var wakes = 0
        var dismisses = 0
        var reveals = 0
        var fallbacks = 0
        var entries = 0
        var inputWorks = true
        var readyTarget = true
        var suspendInput = false
        var falselyReportsWake = false
        var wakeHook: () -> Unit = {}
        var targetHook: () -> Unit = {}
        var visibleKind: CredentialKind? = null
        var detect: (() -> CredentialKind?)? = null
        var diagnostics: List<String> = emptyList()
        override suspend fun detectedCredentialKind() = detect?.invoke() ?: visibleKind
        override suspend fun credentialDiagnostics() = diagnostics
        override suspend fun state() = current
        override suspend fun wake(): Boolean {
            wakes++
            if (!falselyReportsWake) current = current.copy(interactive = true)
            wakeHook()
            return true
        }
        override suspend fun dismiss(): Boolean {
            dismisses++
            if (!current.secure) current = current.copy(keyguardShowing = false, deviceLocked = false)
            return true
        }
        override suspend fun revealCredential(): Boolean { reveals++; return true }
        override suspend fun revealCredentialFallback(): Boolean { fallbacks++; return true }
        override suspend fun credentialReady(kind: CredentialKind): Boolean { targetHook(); return readyTarget && (visibleKind == null || visibleKind == kind) }
        override suspend fun enter(credential: DeviceCredential): Boolean {
            entries++
            if (suspendInput) awaitCancellation()
            delay(20)
            if (inputWorks) current = current.copy(keyguardShowing = false, deviceLocked = false)
            return true
        }
    }

    @Test fun disabledAndUnavailableNeverSendInput() = runTest {
        val p = Port(); val s = Store(); val d = DeviceAccess(p, s)
        s.enabled = false
        assertEquals("disabled", d.unlock().status)
        s.enabled = true; p.current = p.current.copy(helperAvailable = false)
        assertEquals("helper_unavailable", d.unlock().status)
        p.current = p.current.copy(helperAvailable = true, userUnlocked = false)
        assertEquals("first_unlock_required", d.unlock().status)
        assertEquals(0, p.wakes + p.dismisses + p.entries)
    }

    @Test fun sourceAuthorizationCannotGrantOrChangeTheDevicePermission() = runTest {
        val p = Port(); val s = Store(); val d = DeviceAccess(p, s)
        assertEquals("disabled", d.unlock { false }.status)
        assertTrue(s.enabled)
        s.enabled = false
        assertEquals("disabled", d.unlock { true }.status)
        assertEquals(0, p.wakes + p.dismisses + p.reveals + p.entries)
        assertNull(s.last)
        // \u62d2\u7edd\u67d0\u4e2a\u6765\u6e90\u4e0d\u4f1a\u5f71\u54cd\u5df2\u6709\u7684\u5b9a\u65f6\u4efb\u52a1/MCP \u8c03\u7528\u3002
        s.enabled = true
        assertEquals("unlocked", d.unlock().status)
        assertEquals(1, p.entries)
    }

    @Test fun sourceRevokedWhileQueuedIsCheckedAfterAcquiringTheMutex() = runTest {
        var authorized = true
        val p = Port().apply { suspendInput = true }
        val s = Store(); val d = DeviceAccess(p, s)
        val first = launch { d.unlock() }
        runCurrent()
        val queued = async { d.unlock { authorized } }
        runCurrent()
        authorized = false
        first.cancel(); first.join()
        assertEquals("disabled", queued.await().status)
        assertEquals(1, p.wakes)
        assertEquals(1, p.dismisses)
        assertEquals(1, p.entries)
        assertTrue(s.attemptBlocked)
    }

    @Test fun sourceRevokedDuringWakeDoesNotDismissOrLoadTheCredential() = runTest {
        var authorized = true
        val p = Port().apply { wakeHook = { authorized = false } }
        val s = Store()
        assertEquals("disabled", DeviceAccess(p, s).unlock { authorized }.status)
        assertEquals(1, p.wakes)
        assertEquals(0, p.dismisses + p.reveals + p.entries)
        assertNull(s.last)
        assertFalse(s.attemptBlocked)
    }

    @Test fun sourceRevokedDuringTargetPollingDoesNotRevealOrEnter() = runTest {
        var authorized = true
        var polls = 0
        val p = Port().apply {
            readyTarget = false
            targetHook = { if (++polls == 2) authorized = false }
        }
        val s = Store()
        assertEquals("disabled", DeviceAccess(p, s, 10, 50).unlock { authorized }.status)
        assertEquals(0, p.reveals + p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun sourceRevokedWhenTargetBecomesReadyDoesNotStartAnAttempt() = runTest {
        var authorized = true
        val p = Port().apply { targetHook = { authorized = false } }
        val s = Store()
        assertEquals("disabled", DeviceAccess(p, s).unlock { authorized }.status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun sourceRevokedAfterAttemptReservationKeepsTheLatchWithoutTyping() = runTest {
        var authorized = true
        val p = Port()
        val s = Store().apply { beginHook = { authorized = false } }
        assertEquals("disabled", DeviceAccess(p, s).unlock { authorized }.status)
        assertEquals(0, p.entries)
        assertTrue(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    /** \u672c\u673a\u5f00\u5173\u4e0e\u8fdc\u7a0b\u5f00\u5173\u5404\u81ea\u72ec\u7acb:local \u5206\u6d41\u53ea\u8ba4 localEnabled,remote \u5206\u6d41\u53ea\u8ba4 enabled\u3002 */
    @Test fun localPermissionIsCheckedIndependentlyFromTheRemoteSwitch() = runTest {
        // \u53ea\u5f00\u672c\u673a\u5f00\u5173:remote \u5206\u6d41\u4ecd\u62d2,local \u5206\u6d41\u653e\u884c
        val localOnlyPort = Port()
        val localOnlyStore = Store().apply { enabled = false; localEnabled = true }
        val d = DeviceAccess(localOnlyPort, localOnlyStore)
        assertEquals("disabled", d.unlock().status)
        assertEquals(0, localOnlyPort.wakes + localOnlyPort.dismisses + localOnlyPort.entries)
        assertEquals("unlocked", d.unlockLocal().status)
        assertEquals(1, localOnlyPort.entries)
        assertFalse(localOnlyStore.attemptBlocked)
        assertFalse(localOnlyStore.localBlocked)
        // \u53ea\u5f00\u8fdc\u7a0b\u5f00\u5173:local \u5206\u6d41\u62d2\u7edd,\u4e00\u6b21\u64cd\u4f5c\u90fd\u4e0d\u505a
        val remoteOnlyPort = Port()
        val remoteOnlyStore = Store().apply { enabled = true; localEnabled = false }
        assertEquals("disabled", DeviceAccess(remoteOnlyPort, remoteOnlyStore).unlockLocal().status)
        assertEquals(0, remoteOnlyPort.wakes + remoteOnlyPort.dismisses + remoteOnlyPort.reveals + remoteOnlyPort.entries)
        assertNull(remoteOnlyStore.last)
    }

    /** \u5524\u9192\u9014\u4e2d\u7528\u6237\u5173\u6389\u672c\u673a\u5f00\u5173:\u6bcf\u6b21\u64cd\u4f5c\u524d\u91cd\u8bfb,\u6d41\u7a0b\u5fc5\u987b\u5728\u51ed\u636e\u8f93\u5165\u524d\u4e2d\u6b62\u3002 */
    @Test fun localSwitchOffDuringWakeStopsBeforeLoadingTheCredential() = runTest {
        val s = Store().apply { enabled = false; localEnabled = true }
        val p = Port().apply { wakeHook = { s.localEnabled = false } }
        assertEquals("disabled", DeviceAccess(p, s).unlockLocal().status)
        assertEquals(1, p.wakes)
        assertEquals(0, p.dismisses + p.reveals + p.entries)
        assertNull(s.last)
        assertFalse(s.localBlocked)
    }

    /** \u7184\u5c4f\u4f46\u672c\u6765\u6ca1\u5b89\u5168\u9501:\u672c\u673a\u6d41\u7a0b\u5524\u9192\u5373\u5e26\u5230\u53ef\u7528,\u7b97\u8fd9\u6b21\u89e3\u7684(woke || !wasSecure)\u3002 */
    @Test fun localWakeOnAnUnsecuredScreenCountsAsOurUnlock() = runTest {
        val p = Port().apply { current = DeviceState(false, true, false, false, true, true) }
        val s = Store().apply { enabled = false; localEnabled = true; kind = null }
        val result = DeviceAccess(p, s).unlockLocal()
        assertEquals("unlocked", result.status)
        assertTrue(result.performedUnlock)
        assertEquals(0, p.entries)
        assertFalse(s.localBlocked)
    }

    @Test fun wakeIsIdempotentAndDoesNotDismissOrEnter() = runTest {
        val p = Port(); val d = DeviceAccess(p, Store())
        repeat(2) { assertEquals("awake", d.wake().status) }
        assertEquals(1, p.wakes)
        assertEquals(0, p.dismisses + p.entries)
    }

    @Test fun commandSuccessDoesNotMeanTheScreenWoke() = runTest {
        val p = Port().apply { falselyReportsWake = true }
        assertEquals("wake_failed", DeviceAccess(p, Store(), 10, 30).wake().status)
        assertEquals(0, p.entries)
    }

    @Test fun swipeLockNeedsNoCredential() = runTest {
        val p = Port().apply { current = current.copy(secure = false) }
        val s = Store().apply { kind = null }
        assertEquals("unlocked", DeviceAccess(p, s).unlock().status)
        assertEquals(0, p.entries)
    }

    /** \u56de\u9501\u4e49\u52a1\u7684\u4f9d\u636e:\u53ea\u6709\u8fd9\u6b21\u6d41\u7a0b\u771f\u7684\u628a\u624b\u673a\u4ece\u7184\u5c4f/\u9501\u5c4f\u5e26\u5230\u53ef\u7528,\u624d\u6807\u8bb0 performedUnlock\u3002 */
    @Test fun performedUnlockOnlyWhenThisFlowUnlocked() = runTest {
        // \u672c\u6765\u5c31\u53ef\u7528:\u4e0d\u662f\u8fd9\u6b21\u89e3\u7684
        val already = Port().apply { current = DeviceState(true, false, false, true, true, true) }
        assertFalse(DeviceAccess(already, Store()).unlock().performedUnlock)
        assertEquals(0, already.wakes + already.dismisses + already.entries)
        // \u7184\u5c4f\u5524\u9192 + \u4e0a\u6ed1(\u65e0\u5b89\u5168\u9501):\u8fd9\u6b21\u6d41\u7a0b\u5e26\u5230\u7684
        val swipe = Port().apply { current = DeviceState(false, true, false, false, true, true) }
        assertTrue(DeviceAccess(swipe, Store().apply { kind = null }).unlock().performedUnlock)
        // \u4eae\u7740\u4f46\u9501\u5c4f(\u6ed1\u52a8\u9501):\u8fd9\u6b21\u6d41\u7a0b\u4e0a\u6ed1\u89e3\u5f00\u7684
        val dismissed = Port().apply { current = DeviceState(true, true, false, false, true, true) }
        assertTrue(DeviceAccess(dismissed, Store().apply { kind = null }).unlock().performedUnlock)
        // \u8f93\u5165\u51ed\u636e\u89e3\u5f00:\u8fd9\u6b21\u6d41\u7a0b\u89e3\u7684
        val typed = Port()
        assertTrue(DeviceAccess(typed, Store()).unlock().performedUnlock)
    }

    @Test fun manualUnlockDuringOurFlowIsNotOurUnlock() = runTest {
        // \u7b49\u51ed\u636e\u9875\u671f\u95f4\u7528\u6237\u81ea\u5df1\u89e3\u4e86:\u6211\u4eec\u6ca1\u6ce8\u5165,\u4e0d\u7b97\u8fd9\u6b21\u89e3\u7684
        val manual = Port().apply {
            readyTarget = false
            targetHook = { current = current.copy(keyguardShowing = false, deviceLocked = false) }
        }
        assertFalse(DeviceAccess(manual, Store(), 10, 30).unlock().performedUnlock)
        // enter \u62a5\u5931\u8d25\u4f46\u7cfb\u7edf\u5df2\u53ef\u7528(\u7528\u6237\u540c\u65f6\u89e3\u7684):\u4e5f\u4e0d\u7b97\u8fd9\u6b21\u89e3\u7684
        val raced = object : DeviceAccessPort {
            private var s = DeviceState(true, true, true, true, true, true)
            override suspend fun state() = s
            override suspend fun wake() = true
            override suspend fun dismiss() = true
            override suspend fun credentialReady(kind: CredentialKind) = true
            override suspend fun enter(credential: DeviceCredential): Boolean {
                s = s.copy(keyguardShowing = false, deviceLocked = false)
                return false
            }
        }
        assertFalse(DeviceAccess(raced, Store()).unlock().performedUnlock)
    }

    @Test fun pinAndPasswordAreWipedAfterVerifiedSuccess() = runTest {
        for (kind in CredentialKind.entries) {
            val p = Port(); val s = Store().apply { this.kind = kind }
            assertEquals("unlocked", DeviceAccess(p, s).unlock().status)
            assertEquals(1, p.entries)
            assertFalse(s.attemptBlocked)
            assertTrue(s.last!!.value.all { it == '\u0000' })
            assertFalse(s.last.toString().contains("123456"))
        }
    }

    @Test fun failedAuthenticationIsLatchedAndNeverRetried() = runTest {
        val p = Port().apply { inputWorks = false }; val s = Store(); val d = DeviceAccess(p, s, 10, 30)
        assertEquals("unlock_failed", d.unlock().status)
        assertEquals("attempt_blocked", d.unlock().status)
        assertEquals(1, p.entries)
        assertTrue(s.attemptBlocked)
    }

    @Test fun unknownTargetAndMissingCredentialNeverEnter() = runTest {
        val p = Port().apply { readyTarget = false }; val s = Store(); val d = DeviceAccess(p, s, 10, 30)
        assertEquals("unsupported_keyguard", d.unlock().status)
        assertFalse(s.attemptBlocked)
        s.kind = null
        assertEquals("credential_required", d.unlock().status)
        assertEquals(0, p.entries)
    }

    @Test fun unsupportedKeyguardReturnsDiagnosticsWithoutCredentials() = runTest {
        val p = Port().apply {
            readyTarget = false
            diagnostics = listOf("systemui_windows=1", "field[id=com.android.systemui:id/pinEntry,match=none]")
        }
        val s = Store()
        val result = DeviceAccess(p, s, 10, 30).unlock()
        assertEquals("unsupported_keyguard", result.status)
        assertEquals(p.diagnostics, result.keyguardDiagnostics)
        assertEquals(p.diagnostics, result.toJson()["keyguard_diagnostics"]?.let { json ->
            (json as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }
        })
        val wire = result.toJson().toString()
        assertFalse(wire.contains("123456"))
        assertFalse(s.attemptBlocked)
        assertEquals(0, p.entries)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun wrongStoredKindIsReportedWithoutSubmittingOrBlockingTheCredential() = runTest {
        for (stored in CredentialKind.entries) {
            val visible = CredentialKind.entries.single { it != stored }
            val p = Port().apply { visibleKind = visible }
            val s = Store().apply { kind = stored }
            val result = DeviceAccess(p, s, 10, 30).unlock()
            assertEquals("credential_kind_mismatch", result.status)
            assertEquals(stored, result.storedKind)
            assertEquals(visible, result.detectedKind)
            val json = result.toJson()
            assertEquals(kotlinx.serialization.json.JsonPrimitive(stored.name.lowercase()), json["stored_kind"])
            assertEquals(kotlinx.serialization.json.JsonPrimitive(visible.name.lowercase()), json["detected_kind"])
            assertTrue(json["message"].toString().contains("Re-enter"))
            assertFalse(json.toString().contains("123456"))
            assertFalse(json.toString().contains("Test pass!"))
            assertEquals(0, p.entries)
            assertFalse(s.attemptBlocked)
            assertTrue(s.last!!.value.all { it == '\u0000' })
        }
    }

    @Test fun cancellingTypeDetectionWipesTheCredentialWithoutStartingAnAttempt() = runTest {
        val p = Port().apply {
            readyTarget = false
            detect = { throw kotlinx.coroutines.CancellationException("cancelled") }
        }
        val s = Store()
        try {
            DeviceAccess(p, s, 10, 30).unlock()
            fail("cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) { }
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun typeDetailsAreAbsentFromOrdinaryStateAndWakeResponses() = runTest {
        val d = DeviceAccess(Port(), Store())
        for (r in listOf(d.state(), d.wake())) {
            assertNull(r.storedKind)
            assertNull(r.detectedKind)
            assertTrue(r.keyguardDiagnostics.isEmpty())
            assertFalse(r.toJson().containsKey("stored_kind"))
            assertFalse(r.toJson().containsKey("detected_kind"))
            assertFalse(r.toJson().containsKey("keyguard_diagnostics"))
            assertFalse(r.toJson().containsKey("message"))
        }
    }

    @Test fun recognizedButUnreadyMatchingFieldStillReportsUnsupported() = runTest {
        val p = Port().apply { readyTarget = false; visibleKind = CredentialKind.Pin }
        val s = Store()
        assertEquals("unsupported_keyguard", DeviceAccess(p, s, 10, 30).unlock().status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun secureKeyguardGetsOneGenericRevealBeforeReportingUnsupported() = runTest {
        val p = Port().apply { readyTarget = false }
        val s = Store()
        val d = DeviceAccess(p, s, 10, 30)
        assertEquals("unsupported_keyguard", d.unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(0, p.entries)
        // \u4e0b\u4e00\u6b21\u660e\u786e\u8c03\u7528\u662f\u65b0\u7684\u4e00\u6b21\u89e3\u9501\u6d41\u7a0b,\u53ef\u4ee5\u91cd\u65b0\u5bfc\u822a;\u540c\u4e00\u6b21\u7edd\u4e0d\u53cd\u590d\u6ed1\u3002
        assertEquals("unsupported_keyguard", d.unlock().status)
        assertEquals(2, p.reveals)
        assertFalse(s.attemptBlocked)
    }

    @Test fun revealCanExposeTheAlreadyStoredCredentialKind() = runTest {
        val p = Port().apply {
            readyTarget = false
            targetHook = { if (reveals > 0) readyTarget = true }
        }
        val s = Store()
        assertEquals("unlocked", DeviceAccess(p, s, 10, 50).unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(1, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun biometricFirstPageGetsOneSwipeThenOneFallbackTapBeforeUnsupported() = runTest {
        val p = Port().apply { readyTarget = false }
        val s = Store()
        assertEquals("unsupported_keyguard", DeviceAccess(p, s, 10, 30).unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(1, p.fallbacks)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun fallbackTapCanExposeTheCredentialKind() = runTest {
        val p = Port().apply {
            readyTarget = false
            targetHook = { if (fallbacks > 0) readyTarget = true }
        }
        val s = Store()
        assertEquals("unlocked", DeviceAccess(p, s, 10, 50).unlock().status)
        assertEquals(1, p.reveals)
        assertEquals(1, p.fallbacks)
        assertEquals(1, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun readyKeyguardIsNotSwipedOrTapped() = runTest {
        val p = Port()
        assertEquals("unlocked", DeviceAccess(p, Store(), 10, 30).unlock().status)
        assertEquals(0, p.reveals)
        assertEquals(0, p.fallbacks)
        assertEquals(1, p.entries)
    }

    @Test fun readyOrManuallyUnlockedKeyguardIsNotNeedlesslySwiped() = runTest {
        val ready = Port()
        assertEquals("unlocked", DeviceAccess(ready, Store(), 10, 30).unlock().status)
        assertEquals(0, ready.reveals)
        val manual = Port().apply {
            readyTarget = false
            targetHook = { current = current.copy(keyguardShowing = false, deviceLocked = false) }
        }
        assertEquals("unlocked", DeviceAccess(manual, Store(), 10, 30).unlock().status)
        assertEquals(0, manual.reveals)
        assertEquals(0, manual.entries)
    }

    @Test fun concurrentRequestsSubmitTheCredentialOnlyOnce() = runTest {
        val p = Port(); val d = DeviceAccess(p, Store())
        val a = async { d.unlock() }; val b = async { d.unlock() }
        assertEquals("unlocked", a.await().status)
        assertEquals("unlocked", b.await().status)
        assertEquals(1, p.entries)
    }

    @Test fun manualUnlockWhileWaitingForTheCredentialPageDoesNotType() = runTest {
        val p = Port().apply {
            readyTarget = false
            targetHook = { current = current.copy(keyguardShowing = false, deviceLocked = false) }
        }
        val s = Store()
        assertEquals("unlocked", DeviceAccess(p, s, 10, 30).unlock().status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun disablingWhileWaitingForTheCredentialPageStopsBeforeInput() = runTest {
        val s = Store(); val p = Port().apply { readyTarget = false; targetHook = { s.enabled = false } }
        assertEquals("disabled", DeviceAccess(p, s, 10, 30).unlock().status)
        assertEquals(0, p.entries)
        assertFalse(s.attemptBlocked)
    }

    @Test fun cancellationAfterStartingInputKeepsTheLatchAndWipesTheCredential() = runTest {
        val p = Port().apply { suspendInput = true }; val s = Store(); val d = DeviceAccess(p, s)
        val job = launch { d.unlock() }
        runCurrent()
        assertEquals(1, p.entries)
        job.cancel(); job.join()
        assertTrue(s.attemptBlocked)
        assertTrue(s.last!!.value.all { it == '\u0000' })
    }

    @Test fun localUnlockRetriesDismissOnceRightAfterWake() = runTest {
        var dismissAttempts = 0
        val p = object : DeviceAccessPort {
            var stateNow = DeviceState(interactive = false, keyguardShowing = true, deviceLocked = false, secure = false, helperAvailable = true, userUnlocked = true)
            override suspend fun state() = stateNow
            override suspend fun wake(): Boolean { stateNow = stateNow.copy(interactive = true); return true }
            override suspend fun dismiss(): Boolean {
                dismissAttempts++
                if (dismissAttempts == 1) return false
                stateNow = stateNow.copy(keyguardShowing = false)
                return true
            }
            override suspend fun credentialReady(kind: CredentialKind) = false
            override suspend fun enter(credential: DeviceCredential) = false
        }
        val s = Store().apply { localEnabled = true }
        val res = DeviceAccess(p, s, pollMs = 10, waitMs = 100).unlockLocal()
        assertEquals("unlocked", res.status)
        assertTrue(res.performedUnlock)
        assertEquals(2, dismissAttempts)
    }

    private class FlakyDismissPort(var failures: Int, interactive: Boolean) : DeviceAccessPort {
        var dismissAttempts = 0
        var stateNow = DeviceState(interactive = interactive, keyguardShowing = true, deviceLocked = false, secure = false, helperAvailable = true, userUnlocked = true)
        override suspend fun state() = stateNow
        override suspend fun wake(): Boolean { stateNow = stateNow.copy(interactive = true); return true }
        override suspend fun dismiss(): Boolean {
            dismissAttempts++
            if (dismissAttempts <= failures) return false
            stateNow = stateNow.copy(keyguardShowing = false)
            return true
        }
        override suspend fun credentialReady(kind: CredentialKind) = false
        override suspend fun enter(credential: DeviceCredential) = false
    }

    @Test fun dismissRetryAfterWakeIsBoundedByTheWaitWindow() = runTest {
        val p = FlakyDismissPort(failures = Int.MAX_VALUE, interactive = false)
        val res = DeviceAccess(p, Store().apply { localEnabled = true }, pollMs = 10, waitMs = 50).unlockLocal()
        assertEquals("dismiss_failed", res.status)
        assertEquals(6, p.dismissAttempts)
    }

    @Test fun dismissIsNotRetriedWhenTheScreenWasAlreadyOn() = runTest {
        val p = FlakyDismissPort(failures = 1, interactive = true)
        val res = DeviceAccess(p, Store().apply { localEnabled = true }, pollMs = 10, waitMs = 100).unlockLocal()
        assertEquals("dismiss_failed", res.status)
        assertEquals(1, p.dismissAttempts)
    }

    @Test fun dismissRetryStopsAsSoonAsAuthorizationIsRevoked() = runTest {
        val p = FlakyDismissPort(failures = Int.MAX_VALUE, interactive = false)
        val access = DeviceAccess(p, Store().apply { localEnabled = true }, pollMs = 10, waitMs = 1_000)
        val res = access.unlockLocal { p.dismissAttempts < 2 }
        assertEquals("disabled", res.status)
        assertEquals(2, p.dismissAttempts)
    }
}
