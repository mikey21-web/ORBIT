package com.orbit.assistant.core.device.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryPermissionsTest {
    // \u5305\u540d\u7531\u8c03\u7528\u65b9\u7ed9,\u4e0d\u662f\u5199\u6b7b\u7684
    private val pkg = "org.example.app"
    private val orbit = PermissionCommands.accessibilityService(pkg)
    private val other = "com.example.reader/.ReaderService"

    private class Store(initial: RecoveryConsent = RecoveryConsent()) : RecoveryConsentStore {
        override val consent = MutableStateFlow(initial)
        override fun save(consent: RecoveryConsent) { this.consent.value = consent }
    }

    /** \u5047\u7684\u6267\u884c\u5668:\u8bb0\u4e0b\u8dd1\u8fc7\u7684\u547d\u4ee4(\u53bb\u6389\u9000\u51fa\u7801\u5305\u88c5),[a11y] \u662f\u7cfb\u7edf\u91cc\u7684\u65e0\u969c\u788d\u5217\u8868;[failAt] \u662f\u8ba9\u7b2c\u51e0\u6761\u547d\u4ee4(\u4ece 1 \u6570)\u5931\u8d25\u3002 */
    private class FakeShell(var a11y: String? = null, val failOn: String? = null, val failAt: Int? = null) : ShellCommandRunner {
        private val PUT_LIST = "settings put secure enabled_accessibility_services "
        private val DELETE_LIST = "settings delete secure enabled_accessibility_services"
        val ran = mutableListOf<String>()
        override suspend fun exec(command: String): String {
            if (command == PermissionCommands.READ_ACCESSIBILITY) return (a11y ?: "null") + "\n"
            val bare = command.substringBefore(" 2>&1;")
            ran += bare
            val code = if (failOn != null && bare.contains(failOn) || ran.size == failAt) 255 else 0
            // \u5199\u6210\u529f\u7684\u5217\u8868\u7167\u5b9e\u7559\u4e0b,\u4e4b\u540e\u518d\u8bfb\u5c31\u662f\u65b0\u7684
            if (code == 0 && bare.startsWith(PUT_LIST)) a11y = bare.removePrefix(PUT_LIST).trim('\'')
            if (code == 0 && bare == DELETE_LIST) a11y = null
            return (if (code == 0) "" else "Exception occurred\n") + PermissionCommands.EXIT_MARK + code + "\n"
        }
    }

    @Test
    fun accessibilityComponentKeepsTheClassNamespaceWithAnApplicationIdSuffix() {
        assertEquals("com.orbit.assistant/.a11y.OrbitAccessibilityService", PermissionCommands.accessibilityService("com.orbit.assistant"))
        assertEquals(
            "com.orbit.assistant.compat/com.orbit.assistant.a11y.OrbitAccessibilityService",
            PermissionCommands.accessibilityService("com.orbit.assistant.compat"),
        )
    }

    @Test
    fun commandsAreTheExpectedShellCommands() {
        assertEquals("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS", PermissionCommands.grantWriteSecureSettings(pkg))
        assertEquals("pm revoke $pkg android.permission.WRITE_SECURE_SETTINGS", PermissionCommands.revokeWriteSecureSettings(pkg))
        assertEquals("cmd deviceidle whitelist +$pkg", PermissionCommands.whitelistAdd(pkg))
        assertEquals("cmd deviceidle whitelist -$pkg", PermissionCommands.whitelistRemove(pkg))
        assertEquals(
            listOf("settings put secure enabled_accessibility_services '$other:$orbit'", "settings put secure accessibility_enabled 1"),
            PermissionCommands.writeAccessibility("$other:$orbit"),
        )
        // \u5217\u8868\u7a7a\u4e86:\u5220\u6389\u8fd9\u4e00\u9879\u5e76\u5173\u6389\u603b\u5f00\u5173,\u4e0d\u7559\u7a7a\u5b57\u7b26\u4e32
        assertEquals(
            listOf("settings delete secure enabled_accessibility_services", "settings put secure accessibility_enabled 0"),
            PermissionCommands.writeAccessibility(""),
        )
    }

    @Test
    fun quotingSurvivesOddCharacters() {
        assertEquals("'a\$b'", PermissionCommands.quote("a\$b"))
        assertEquals("'it'\\''s'", PermissionCommands.quote("it's"))
    }

    @Test
    fun exitCodeParsing() {
        assertEquals(0, PermissionCommands.exitCode("Added: x\n${PermissionCommands.EXIT_MARK}0\n"))
        assertEquals(255, PermissionCommands.exitCode("boom\n${PermissionCommands.EXIT_MARK}255"))
        assertEquals(null, PermissionCommands.exitCode("no marker at all"))
        assertTrue(PermissionCommands.checked("pm grant x y").endsWith("2>&1; echo ${PermissionCommands.EXIT_MARK}\$?"))
    }

    private val all = RecoveryCapability.entries.toSet()
    private val a11y = RecoveryCapability.Accessibility
    private val battery = RecoveryCapability.BatteryWhitelist
    private val restore = RecoveryCapability.RestoreAfterReboot
    private val autoOn = RecoveryCapability.AutoWirelessDebugging

    @Test
    fun turningOnRunsItsCommandsAndRecordsIt() = runTest {
        val shell = FakeShell(a11y = other)
        val store = Store(RecoveryConsent(declined = all))
        val p = RecoveryPermissions({ shell }, store, pkg)

        assertEquals(PermissionResult.Done, p.set(a11y, true))
        assertEquals(PermissionCommands.writeAccessibility("$other:$orbit"), shell.ran)
        assertEquals(PermissionResult.Done, p.set(battery, true))
        assertEquals(PermissionResult.Done, p.set(restore, true))
        assertEquals(RecoveryConsent(applied = setOf(a11y, battery, restore), declined = setOf(autoOn)), store.consent.value)
        assertTrue(PermissionCommands.whitelistAdd(pkg) in shell.ran)
        assertTrue(PermissionCommands.grantWriteSecureSettings(pkg) in shell.ran)
    }

    @Test
    fun switchOffRevertsOnlyThatOneThingAndRemembersTheChoice() = runTest {
        val shell = FakeShell(a11y = "$other:$orbit")
        val store = Store(RecoveryConsent(applied = setOf(a11y, battery, restore), declined = setOf(autoOn)))
        val p = RecoveryPermissions({ shell }, store, pkg)

        assertEquals(PermissionResult.Done, p.set(battery, false))
        assertEquals(listOf(PermissionCommands.whitelistRemove(pkg)), shell.ran)
        assertEquals(RecoveryConsent(applied = setOf(a11y, restore), declined = setOf(battery, autoOn)), store.consent.value)

        shell.ran.clear()
        p.set(restore, false)
        assertEquals(listOf(PermissionCommands.revokeWriteSecureSettings(pkg)), shell.ran)

        shell.ran.clear()
        p.set(a11y, false)
        assertEquals(PermissionCommands.writeAccessibility(other), shell.ran)
        assertEquals(RecoveryConsent(declined = all), store.consent.value)
    }

    @Test
    fun withoutRunnerChoicesAreRecordedButNothingRuns() = runTest {
        val store = Store(RecoveryConsent(declined = setOf(a11y)))
        val p = RecoveryPermissions({ null }, store, pkg)
        // \u6253\u5f00:\u5148\u8bb0\u4e0b\u8981,\u63d0\u793a\u5148\u5b8c\u6210\u8bbe\u7f6e,\u7b49\u8fde\u63a5\u53ef\u7528\u65f6\u8865\u4e0a
        assertEquals(PermissionResult.NoRunner, p.set(a11y, true))
        assertTrue(store.consent.value.wants(a11y))
        assertEquals(listOf(a11y, battery, restore, autoOn), store.consent.value.pending)
        // \u5173\u6389\u4e00\u9879\u6ca1\u751f\u6548\u8fc7\u7684:\u6ca1\u6709\u8981\u6536\u56de\u7684,\u8bb0\u4e0b\u5c31\u7b97\u5b8c\u6210
        assertEquals(PermissionResult.Done, p.set(battery, false))
        assertEquals(RecoveryConsent(declined = setOf(battery)), store.consent.value)
    }

    @Test
    fun withoutRunnerAnAppliedOneCannotBeTurnedOff() = runTest {
        val store = Store(RecoveryConsent(applied = setOf(battery)))
        assertEquals(PermissionResult.NoRunner, RecoveryPermissions({ null }, store, pkg).set(battery, false))
        assertEquals(RecoveryConsent(applied = setOf(battery)), store.consent.value)
    }

    @Test
    fun failedCommandKeepsTheOldState() = runTest {
        val store = Store(RecoveryConsent(declined = setOf(restore)))
        val p = RecoveryPermissions({ FakeShell(failOn = "pm grant") }, store, pkg)
        val r = p.set(restore, true)
        assertTrue(r is PermissionResult.Failed)
        assertEquals(RecoveryConsent(declined = setOf(restore)), store.consent.value)
    }

    @Test
    fun runnerThatThrowsIsAFailureNotACrash() = runTest {
        val store = Store()
        val p = RecoveryPermissions({ ShellCommandRunner { error("connection closed") } }, store, pkg)
        assertTrue(p.set(battery, true) is PermissionResult.Failed)
        assertEquals(RecoveryConsent(), store.consent.value)
    }

    @Test
    fun applyPendingTurnsOnUntouchedOnesOnly() = runTest {
        val shell = FakeShell(a11y = other)
        // \u7535\u6c60\u767d\u540d\u5355\u7528\u6237\u4eb2\u624b\u5173\u6389\u4e86;\u8981\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u6388\u6743\u7684\u4e24\u9879\u65e9\u5df2\u751f\u6548
        val store = Store(RecoveryConsent(applied = setOf(restore, autoOn), declined = setOf(battery)))
        val p = RecoveryPermissions({ shell }, store, pkg)

        assertEquals(PermissionResult.Done, p.applyPending())
        assertEquals(PermissionCommands.writeAccessibility("$other:$orbit"), shell.ran)
        assertEquals(RecoveryConsent(applied = setOf(a11y, restore, autoOn), declined = setOf(battery)), store.consent.value)
        assertTrue(p.autoFailed.value.isEmpty())

        // \u90fd\u751f\u6548\u4e86:\u518d\u6765\u4e00\u6b21\u4ec0\u4e48\u90fd\u4e0d\u8dd1
        shell.ran.clear()
        assertEquals(PermissionResult.Done, p.applyPending())
        assertTrue(shell.ran.isEmpty())
    }

    @Test
    fun applyPendingWithoutRunnerDoesNothing() = runTest {
        val store = Store()
        val p = RecoveryPermissions({ null }, store, pkg)
        assertEquals(PermissionResult.NoRunner, p.applyPending())
        assertEquals(RecoveryConsent(), store.consent.value)
        assertTrue(p.autoFailed.value.isEmpty())
    }

    @Test
    fun applyPendingRecordsFailuresQuietlyAndClearsThemLater() = runTest {
        var shell = FakeShell(failOn = "deviceidle")
        val store = Store()
        val p = RecoveryPermissions({ shell }, store, pkg)

        assertTrue(p.applyPending() is PermissionResult.Failed)
        // \u4e00\u9879\u5931\u8d25\u4e0d\u6321\u4f4f\u5176\u4f59\u51e0\u9879
        assertEquals(RecoveryConsent(applied = setOf(a11y, restore, autoOn)), store.consent.value)
        assertEquals(setOf(battery), p.autoFailed.value)

        shell = FakeShell()
        assertEquals(PermissionResult.Done, p.applyPending())
        assertEquals(listOf(PermissionCommands.whitelistAdd(pkg)), shell.ran)
        assertTrue(p.autoFailed.value.isEmpty())
    }

    @Test
    fun appliesEachTimeTheHelperBecomesRunning() = runTest {
        val shell = FakeShell()
        val status = MutableStateFlow<BuiltinShellStatus>(BuiltinShellStatus.NotPaired)
        val store = Store(RecoveryConsent(declined = setOf(a11y, restore, autoOn)))
        val p = RecoveryPermissions({ shell }, store, pkg)
        val job = launch { p.applyWhenRunning(status) }

        runCurrent()
        assertTrue(shell.ran.isEmpty())
        status.value = BuiltinShellStatus.Connecting
        runCurrent()
        assertTrue(shell.ran.isEmpty())

        status.value = BuiltinShellStatus.Running
        runCurrent()
        assertEquals(listOf(PermissionCommands.whitelistAdd(pkg)), shell.ran)

        // \u6389\u7ebf\u53c8\u91cd\u8d77:\u8fd9\u671f\u95f4\u6536\u56de\u8fc7(\u6bd4\u5982\u89e3\u9664\u914d\u5bf9\u53c8\u914d\u4e0a),\u518d\u8865\u4e00\u6b21
        status.value = BuiltinShellStatus.Connecting
        runCurrent()
        store.save(store.consent.value.copy(applied = emptySet()))
        status.value = BuiltinShellStatus.Running
        runCurrent()
        assertEquals(listOf(PermissionCommands.whitelistAdd(pkg), PermissionCommands.whitelistAdd(pkg)), shell.ran)
        job.cancel()
    }

    @Test
    fun explicitExitDefersAutomaticPermissionsUntilManualLaunch() = runTest {
        val shell = FakeShell()
        val status = MutableStateFlow(BuiltinShellStatus.Running)
        val active = MutableStateFlow(false)
        val store = Store(RecoveryConsent(declined = setOf(a11y, restore, autoOn)))
        val p = RecoveryPermissions({ shell }, store, pkg)
        val job = launch { p.applyWhenRunning(status, active) }
        runCurrent()
        assertTrue(shell.ran.isEmpty())
        active.value = true
        runCurrent()
        assertEquals(listOf(PermissionCommands.whitelistAdd(pkg)), shell.ran)
        job.cancel()
    }

    @Test
    fun unpairRevokesEverythingThatWasApplied() = runTest {
        val shell = FakeShell(a11y = "$orbit:$other")
        val store = Store(RecoveryConsent(applied = all))
        val p = RecoveryPermissions({ shell }, store, pkg)

        assertEquals(PermissionResult.Done, p.revokeAll())
        assertEquals(RecoveryConsent(), store.consent.value)
        assertTrue(PermissionCommands.revokeWriteSecureSettings(pkg) in shell.ran)
        assertTrue(PermissionCommands.whitelistRemove(pkg) in shell.ran)
        assertTrue(shell.ran.containsAll(PermissionCommands.writeAccessibility(other)))
    }

    @Test
    fun theTwoSwitchesThatTurnOnWirelessDebuggingShareOnePermission() = runTest {
        val shell = FakeShell()
        val store = Store(RecoveryConsent(applied = setOf(restore, autoOn)))
        val p = RecoveryPermissions({ shell }, store, pkg)

        // \u53e6\u4e00\u9879\u8fd8\u8981\u7528\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743:\u5173\u6389\u8fd9\u4e00\u9879\u53ea\u8bb0\u4e0b,\u4e0d\u6536\u56de
        assertEquals(PermissionResult.Done, p.set(restore, false))
        assertEquals(emptyList<String>(), shell.ran)
        assertEquals(RecoveryConsent(applied = setOf(autoOn), declined = setOf(restore)), store.consent.value)
        // \u4e24\u9879\u90fd\u5173\u6389\u624d\u6536\u56de
        assertEquals(PermissionResult.Done, p.set(autoOn, false))
        assertEquals(listOf(PermissionCommands.revokeWriteSecureSettings(pkg)), shell.ran)
        assertEquals(RecoveryConsent(declined = setOf(restore, autoOn)), store.consent.value)
        // \u6253\u5f00\u4efb\u4e00\u9879\u90fd\u8981\u8fd9\u4efd\u6388\u6743
        shell.ran.clear()
        assertEquals(PermissionResult.Done, p.set(autoOn, true))
        assertEquals(listOf(PermissionCommands.grantWriteSecureSettings(pkg)), shell.ran)
    }

    @Test
    fun unpairRevokesTheSharedPermissionOnce() = runTest {
        val shell = FakeShell()
        val p = RecoveryPermissions({ shell }, Store(RecoveryConsent(applied = setOf(restore, autoOn))), pkg)
        assertEquals(PermissionResult.Done, p.revokeAll())
        assertEquals(listOf(PermissionCommands.revokeWriteSecureSettings(pkg)), shell.ran)
    }

    @Test
    fun unpairLeavesAloneWhatOrbitNeverTurnedOn() = runTest {
        // \u7528\u6237\u81ea\u5df1\u5728\u7cfb\u7edf\u91cc\u5f00\u7684\u65e0\u969c\u788d\u3001\u81ea\u5df1\u52a0\u7684\u7535\u6c60\u767d\u540d\u5355,\u4e0d\u662f\u8fd9\u91cc\u7ed9\u7684,\u89e3\u9664\u914d\u5bf9\u4e0d\u53bb\u52a8
        val shell = FakeShell(a11y = "$orbit:$other")
        val p = RecoveryPermissions({ shell }, Store(), pkg)
        p.revokeAll()
        assertEquals(listOf(PermissionCommands.revokeWriteSecureSettings(pkg)), shell.ran)
    }

    @Test
    fun unpairThenRePairKeepsTheUsersChoices() = runTest {
        val shell = FakeShell(a11y = other)
        val store = Store(RecoveryConsent(applied = setOf(a11y, restore), declined = setOf(battery)))
        val p = RecoveryPermissions({ shell }, store, pkg)

        p.revokeAll()
        // \u6536\u56de\u7684\u662f\u751f\u6548\u72b6\u6001,\u4e0d\u662f\u7528\u6237\u7684\u9009\u62e9:\u6ca1\u5173\u6389\u7684\u4e0d\u4f1a\u56e0\u6b64\u53d8\u6210\u300c\u4eb2\u624b\u5173\u6389\u300d
        assertEquals(RecoveryConsent(declined = setOf(battery)), store.consent.value)

        shell.ran.clear()
        shell.a11y = other
        assertEquals(PermissionResult.Done, p.applyPending())
        assertEquals(RecoveryConsent(applied = setOf(a11y, restore, autoOn), declined = setOf(battery)), store.consent.value)
        assertFalse(PermissionCommands.whitelistAdd(pkg) in shell.ran)
    }

    @Test
    fun unpairClearsAppliedEvenWithoutRunnerOrOnFailure() = runTest {
        val store = Store(RecoveryConsent(applied = setOf(a11y, restore)))
        assertEquals(PermissionResult.NoRunner, RecoveryPermissions({ null }, store, pkg).revokeAll())
        assertEquals(RecoveryConsent(), store.consent.value)

        val store2 = Store(RecoveryConsent(applied = setOf(battery, restore)))
        val shell = FakeShell(failOn = "deviceidle")
        assertTrue(RecoveryPermissions({ shell }, store2, pkg).revokeAll() is PermissionResult.Failed)
        assertEquals(RecoveryConsent(), store2.consent.value)
        // \u4e00\u9879\u5931\u8d25\u4e0d\u6321\u4f4f\u5176\u4f59\u51e0\u9879
        assertTrue(PermissionCommands.revokeWriteSecureSettings(pkg) in shell.ran)
    }

    @Test
    fun consentHelpers() {
        // \u4ec0\u4e48\u90fd\u6ca1\u8bb0:\u6bcf\u9879\u90fd\u9ed8\u8ba4\u8981\u3001\u90fd\u8fd8\u6ca1\u751f\u6548
        val fresh = RecoveryConsent()
        assertTrue(RecoveryCapability.entries.all(fresh::wants))
        assertEquals(RecoveryCapability.entries, fresh.pending)

        val c = fresh.chose(battery, false).withApplied(a11y, true)
        assertFalse(c.wants(battery))
        assertTrue(c.isApplied(a11y))
        assertEquals(listOf(restore, autoOn), c.pending)
        assertEquals(fresh, c.chose(battery, true).withApplied(a11y, false))
    }

    @Test
    fun restartAccessibilityRemovesThenAddsBackKeepingOthers() = runTest {
        val shell = FakeShell(a11y = "$other:$orbit:com.example.b/.B")
        val store = Store(RecoveryConsent(applied = setOf(a11y)))
        val p = RecoveryPermissions({ shell }, store, pkg)

        assertEquals(PermissionResult.Done, p.restartAccessibility(gapMs = 1_000))
        assertEquals(
            PermissionCommands.writeAccessibility("$other:com.example.b/.B") +
                PermissionCommands.writeAccessibility("$other:com.example.b/.B:$orbit"),
            shell.ran,
        )
        // \u4e0d\u662f\u6253\u5f00\u6216\u6536\u56de\u80fd\u529b:\u8bb0\u5f55\u4e0d\u53d8
        assertEquals(RecoveryConsent(applied = setOf(a11y)), store.consent.value)
    }

    @Test
    fun restartAccessibilityWhenOrbitIsTheOnlyService() = runTest {
        val shell = FakeShell(a11y = orbit)
        assertEquals(PermissionResult.Done, RecoveryPermissions({ shell }, Store(), pkg).restartAccessibility(0))
        assertEquals(PermissionCommands.writeAccessibility("") + PermissionCommands.writeAccessibility(orbit), shell.ran)
    }

    @Test
    fun restartAccessibilityAddsItBackWhenMissing() = runTest {
        val shell = FakeShell(a11y = other)
        assertEquals(PermissionResult.Done, RecoveryPermissions({ shell }, Store(), pkg).restartAccessibility(0))
        assertEquals(PermissionCommands.writeAccessibility("$other:$orbit"), shell.ran)
        assertEquals(PermissionResult.NoRunner, RecoveryPermissions({ null }, Store(), pkg).restartAccessibility(0))
    }

    @Test
    fun restartAccessibilityStopsWhenRemovalFails() = runTest {
        val shell = FakeShell(a11y = "$other:$orbit", failOn = "enabled_accessibility_services")
        assertTrue(RecoveryPermissions({ shell }, Store(), pkg).restartAccessibility(0) is PermissionResult.Failed)
        assertEquals(1, shell.ran.size)
    }

    @Test
    fun restartAccessibilityRestoresTheListWhenAddingBackFails() = runTest {
        // \u53bb\u6389\u6210\u529f(\u7b2c 1\u30012 \u6761),\u52a0\u56de\u65f6\u7b2c 3 \u6761\u5931\u8d25:\u628a\u539f\u6765\u7684\u5217\u8868\u8fde\u540c\u603b\u5f00\u5173\u5199\u56de,\u7ed3\u679c\u4ecd\u62a5\u5931\u8d25
        val shell = FakeShell(a11y = "$other:$orbit", failAt = 3)
        assertTrue(RecoveryPermissions({ shell }, Store(), pkg).restartAccessibility(0) is PermissionResult.Failed)
        assertEquals(
            PermissionCommands.writeAccessibility(other) + PermissionCommands.writeAccessibility("$other:$orbit").first() +
                PermissionCommands.writeAccessibility("$other:$orbit"),
            shell.ran,
        )
        assertEquals("$other:$orbit", shell.a11y)
    }

    @Test
    fun pausedOrbitGetsNothingTurnedOnOrRestarted() = runTest {
        val shell = FakeShell(a11y = "$other:$orbit")
        // \u9ed8\u8ba4\u6bcf\u4e00\u9879\u90fd\u8981\u3001\u90fd\u8fd8\u6ca1\u6253\u5f00:\u4e0d\u6682\u505c\u65f6 applyPending \u4f1a\u53bb\u5f00\u5b83\u4eec\u3002
        val p = RecoveryPermissions({ shell }, Store(), pkg, paused = { true })
        assertTrue(p.applyPending() is PermissionResult.Failed)
        assertTrue(p.restartAccessibility(0) is PermissionResult.Failed)
        assertTrue(shell.ran.isEmpty())
    }

    @Test
    fun pausingDuringTheRestartGapLeavesAccessibilityOff() = runTest {
        // \u53bb\u6389 Orbit(\u524d\u4e24\u6761\u547d\u4ee4)\u4e4b\u540e\u3001\u52a0\u56de\u4e4b\u524d\u7528\u6237\u6682\u505c\u4e86 Orbit:\u4e0d\u52a0\u56de\u3002
        val shell = FakeShell(a11y = "$other:$orbit")
        val p = RecoveryPermissions({ shell }, Store(), pkg, paused = { shell.ran.size >= 2 })
        assertTrue(p.restartAccessibility(gapMs = 1_000) is PermissionResult.Failed)
        assertEquals(PermissionCommands.writeAccessibility(other), shell.ran)
        assertEquals(other, shell.a11y)
    }
}
