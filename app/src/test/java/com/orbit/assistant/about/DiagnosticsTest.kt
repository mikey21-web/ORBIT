package com.orbit.assistant.about

import com.orbit.assistant.core.device.adb.ConnectCandidates
import com.orbit.assistant.core.device.shell.BuiltinShellFailure
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.core.device.shell.PairingChannelHealth
import com.orbit.assistant.core.device.shell.PairingDiscovery
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import com.orbit.assistant.core.device.shell.SetupStep
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.ChatGptSignInFailureRecord
import com.orbit.assistant.settings.SystemStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    private val now = 1_790_000_000_000L
    private val skKey = "sk-" + "live1234567890abcdefABCDEF"
    private val googleKey = "AIza" + "SyA1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6"
    private val googleAuthKey = "AQ." + "Ab8RN6Lq_x-Zt3VwP0kJ9sYcH2mE4uFgD7aB"
    private val ghToken = "ghp_" + "abcdefghijklmnopqrstuvwxyz0123456789"

    private val status = SystemStatus(
        sdkInt = 34, builtinShell = BuiltinShellStatus.Failed(BuiltinShellFailure.ConnectFailed),
        accessibility = AccessibilityState.On, notificationsAllowed = true,
        developerOptions = true, wirelessDebugging = true, usbDebugging = true, restrictedSettings = false,
    )

    private fun snapshot(
        shell: BuiltinShellStatus = status.builtinShell,
        discovery: PairingDiscovery = PairingDiscovery.Found(37123),
        confirmed: Set<SetupStep> = setOf(SetupStep.WirelessDebugging),
        lastError: String? = "AdbConnectionException(CONNECT_FAILED): failed to connect to /192.168.1.23:37451 (port 37451) key=$skKey",
        providers: List<DiagnosticsSnapshot.Provider> = listOf(
            DiagnosticsSnapshot.Provider("OpenAiCompat", "https://api.deepseek.com/v1", 5),
            DiagnosticsSnapshot.Provider("Gemini", "https://generativelanguage.googleapis.com/v1beta?key=$googleKey", null),
        ),
        runs: List<DiagnosticsSnapshot.Run> = listOf(
            DiagnosticsSnapshot.Run(now - 12 * 60_000, "failed", "model_error", null, 4, "deepseek-chat"),
            DiagnosticsSnapshot.Run(now - 3 * 3_600_000, "succeeded", null, "done", 11, "deepseek-chat"),
            DiagnosticsSnapshot.Run(now - 2 * 86_400_000, "cancelled", null, null, 2, ""),
        ),
        wirelessSetting: Boolean? = true,
        installer: String? = "com.android.packageinstaller",
        connect: ConnectCandidates? = ConnectCandidates(property = 0, mdns = 2, cache = 1, connected = false),
    ) = DiagnosticsSnapshot(
        generatedAtMs = now,
        app = DiagnosticsSnapshot.App("0.1.7", "cfa4380", installer, "System (zh-Hans)"),
        device = DiagnosticsSnapshot.Device("Google", "Pixel 8", "14", 34, listOf("arm64-v8a", "armeabi-v7a"), "Ready"),
        setup = status.copy(builtinShell = shell).setupInputs(discovery, repair = false, confirmed = confirmed),
        phone = DiagnosticsSnapshot.Phone(
            accessibility = status.accessibility, wirelessDebuggingSetting = wirelessSetting,
            connect = connect,
            pairingChannels = mapOf("pairing_alert" to 4), attentionChannelImportance = 2, wifiConnected = true, lastError = lastError,
        ),
        recovery = DiagnosticsSnapshot.Recovery(
            RecoveryConsent(applied = setOf(RecoveryCapability.BatteryWhitelist), declined = setOf(RecoveryCapability.RestoreAfterReboot)),
            writeSecureSettings = false, ignoringBatteryOptimizations = true, lastRestore = "NotRecovered",
        ),
        models = DiagnosticsSnapshot.Models(
            providers = providers,
            main = DiagnosticsSnapshot.RoleModel("deepseek-chat", "https://api.deepseek.com/v1"),
            vision = null,
            light = DiagnosticsSnapshot.RoleModel("deepseek-chat", "https://api.deepseek.com/v1"),
            chatGptSignedIn = false,
        ),
        runs = runs,
        update = DiagnosticsSnapshot.Update("Done", "0.1.8", "0.1.8"),
    )

    @Test
    fun sectionsInStableOrderAndShort() {
        val t = Diagnostics.render(snapshot())
        assertTrue(t.startsWith(Diagnostics.HEADER + "\n"))
        val sections = t.lines().filter { it.startsWith("[") }
        assertEquals(listOf("[App]", "[Device]", "[Phone control]", "[Recovery]", "[Models]", "[Recent runs]", "[Update]"), sections)
        assertTrue(t.contains("version: 0.1.7 (build cfa4380)"))
        assertTrue(t.contains("installer: com.android.packageinstaller"))
        assertTrue(t.contains("model: Google Pixel 8"))
        assertTrue(t.contains("android: 14 (SDK 34)"))
        assertTrue(t.contains("abi: arm64-v8a, armeabi-v7a"))
        assertTrue(t.contains("arm64 sandbox: supported (Ready)"))
        assertTrue(t.contains("update available: 0.1.8"))
    }

    /** \u8bed\u97f3\u8f6c\u6587\u5b57\u4e00\u6bb5:\u9009\u62e9\u3001\u81ea\u5e26\u8bc6\u522b\u7684\u60c5\u51b5\u3001\u624b\u673a\u4e0a\u767b\u8bb0\u7684\u8bc6\u522b\u670d\u52a1(\u7ec4\u4ef6\u540d\u3001\u5f00\u4e0d\u5f00\u653e\u3001\u8981\u7684\u6743\u9650);\u5728\u6a21\u578b\u4e4b\u540e\u3002 */
    @Test
    fun speechSectionListsRecognitionServices() {
        val speech = DiagnosticsSnapshot.Speech(
            choice = "auto", systemAvailable = true, onDevice = false, silent = true, remembered = null,
            services = listOf("com.example.voice/.Recognizer (not exported) needs android.permission.BIND_VOICE_INTERACTION"),
        )
        val t = Diagnostics.render(snapshot().copy(speech = speech))
        val sections = t.lines().filter { it.startsWith("[") }
        assertEquals(listOf("[App]", "[Device]", "[Phone control]", "[Recovery]", "[Models]", "[Speech]", "[Recent runs]", "[Update]"), sections)
        assertTrue(t, t.contains("speech to text: auto"))
        assertTrue(t, t.contains("built-in recognition: present, marked no response"))
        assertTrue(t, t.contains("recognition services: 1\n- com.example.voice/.Recognizer (not exported) needs android.permission.BIND_VOICE_INTERACTION"))
        // \u7cfb\u7edf\u8bbe\u7684\u9ed8\u8ba4\u8bc6\u522b\u670d\u52a1:\u6ca1\u8bbe\u65f6\u7167\u5b9e\u5199(\u767b\u8bb0\u4e86\u670d\u52a1\u4e0d\u7b49\u4e8e\u8bbe\u4e86\u9ed8\u8ba4\u7684)
        assertTrue(t, t.contains("default recognition service: not set"))
        val set = Diagnostics.render(snapshot().copy(speech = speech.copy(
            defaultService = "com.example.voice/.Recognizer",
            services = listOf("com.example.voice/.Recognizer, its own mic permission: NOT granted"),
        )))
        assertTrue(set, set.contains("default recognition service: com.example.voice/.Recognizer"))
        assertTrue(set, set.contains("- com.example.voice/.Recognizer, its own mic permission: NOT granted"))
    }

    /** \u5f15\u5bfc\u9875\u90a3\u51e0\u9879\u6765\u81ea\u540c\u4e00\u4e2a\u72b6\u6001\u673a:\u5931\u8d25\u5728\u8fde\u63a5\u4e00\u6b65,\u7528\u6237\u786e\u8ba4\u8fc7\u65e0\u7ebf\u8c03\u8bd5\u3002 */
    @Test
    fun phoneControlReadsTheSetupFlow() {
        val t = Diagnostics.render(snapshot())
        assertTrue(t, t.contains("helper: Failed (reason=ConnectFailed, fix=Retry)"))
        assertTrue(t, t.contains("setup: phase=Failed, current=6 Connect"))
        assertTrue(t, t.contains("steps: 1 Done, 2 Done, 3 Done, 4 Done, 5 Done, 6 Failed\n"))
        assertTrue(t, t.contains("confirmed by user: 4 WirelessDebugging"))
        assertTrue(t, t.contains("wireless debugging: on"))
        assertTrue(t, t.contains("accessibility: on (bound)"))
        assertTrue(t, t.contains("pairing service: found"))
        assertTrue(t, t.contains("connect service: cached 1, property 0, mDNS 2 candidates; scan: not run; manual: no; none connected"))
        assertTrue(t, t.contains("pairing channel: Ready (pairing_alert=high)"))
        assertTrue(t, t.contains("attention channel: low"))
        assertTrue(t, t.contains("Wi-Fi: connected"))
        assertTrue(t, t.contains("last error: AdbConnectionException(CONNECT_FAILED)"))
    }

    @Test
    fun helperStartupDiagnosticsSeparateLaunchTimeoutFromHandoffRejection() {
        val snap = snapshot()
        val timedOut = Diagnostics.render(snap.copy(phone = snap.phone.copy(helperLaunchStage = "handoff_timeout")))
        assertTrue(timedOut, timedOut.contains("helper launch stage: handoff_timeout"))
        assertTrue(timedOut, timedOut.contains("helper handoff rejection: none"))
        val rejected = Diagnostics.render(snap.copy(phone = snap.phone.copy(
            helperLaunchStage = "handoff_timeout", helperHandoffRejection = "StaleApk",
        )))
        assertTrue(rejected, rejected.contains("helper handoff rejection: StaleApk"))
        val shizukuRestart = Diagnostics.render(snap.copy(setup = snap.setup.copy(restart = HelperRestart.Shizuku)))
        assertTrue(shizukuRestart, shizukuRestart.contains("helper restart: Shizuku"))
    }

    /** \u626b\u8fc7\u672c\u673a\u3001\u7528\u6237\u586b\u8fc7\u7aef\u53e3:\u53ea\u5199\u4e2a\u6570\u548c\u6709\u6ca1\u6709\u586b,\u4e0d\u5199\u7aef\u53e3\u53f7\u3002 */
    @Test
    fun connectServiceShowsScanAndManualWithoutPortNumbers() {
        val c = ConnectCandidates(0, 0, 0, connected = true, scanned = true, scanOpen = 2, scanAdb = 1, manual = true)
        val t = Diagnostics.render(snapshot(connect = c))
        assertTrue(t, t.contains("connect service: cached 0, property 0, mDNS 0 candidates; scan: 2 open, 1 adb; manual: yes; connected"))
        assertTrue(t, Diagnostics.render(snapshot(connect = null)).contains("connect service: not tried in this session"))
    }

    @Test
    fun notPairedAndUnreadableSwitch() {
        val t = Diagnostics.render(snapshot(shell = BuiltinShellStatus.NotPaired, discovery = PairingDiscovery.Searching, confirmed = emptySet(), lastError = null, wirelessSetting = null, installer = null))
        assertTrue(t, t.contains("helper: NotPaired"))
        assertTrue(t, t.contains("wireless debugging: unreadable"))
        assertTrue(t, t.contains("pairing service: searching"))
        assertTrue(t, t.contains("confirmed by user: none"))
        assertTrue(t, t.contains("last error: none"))
        assertTrue(t, t.contains("installer: unknown"))
    }

    /** \u914d\u5bf9\u901a\u77e5\u9891\u9053\u88ab\u5173\u6389:\u62a5\u7684\u662f\u5f15\u5bfc\u9875\u540c\u4e00\u4efd\u72b6\u6001,\u505c\u5728\u914d\u5bf9\u4e00\u6b65\u65f6\u8fd8\u5199\u51fa\u901a\u77e5\u7684\u95ee\u9898\u3002 */
    @Test
    fun pairingChannelOff() {
        val snap = snapshot(shell = BuiltinShellStatus.NotPaired, discovery = PairingDiscovery.Searching, confirmed = emptySet())
        val off = snap.copy(
            setup = snap.setup.copy(pairingChannel = PairingChannelHealth.Off, accessibility = false, accessibilitySkipped = true),
            phone = snap.phone.copy(pairingChannels = mapOf("pairing_alert" to 0)),
        )
        val t = Diagnostics.render(off)
        assertTrue(t, t.contains("pairing channel: Off (pairing_alert=off)"))
        assertTrue(t, t.contains("pairing notification issue: ChannelOff"))
        val none = Diagnostics.render(snap.copy(phone = snap.phone.copy(pairingChannels = emptyMap())))
        assertTrue(none, none.contains("pairing channel: Ready (not created)"))
    }

    /** \u4e0d\u5e26 Key\u3001\u4ee4\u724c\u3001\u90ae\u7bb1\u3001IP\u3001\u7aef\u53e3:\u54ea\u6015\u5b83\u4eec\u85cf\u5728\u5730\u5740\u3001\u51fa\u9519\u4fe1\u606f\u91cc\u3002 */
    @Test
    fun noSecretsAddressesOrPorts() {
        val t = Diagnostics.render(
            snapshot(
                lastError = "pair failed: Bearer abcdefgh12345678 for me@example.com at 10.0.0.7:5555 via [fe80::1c2b:3a4d] token=$ghToken $googleAuthKey $googleKey",
                providers = listOf(
                    DiagnosticsSnapshot.Provider("OpenAiCompat", "https://alice%40example.com:$skKey@api.example.org/v1?api_key=$skKey", 3),
                    DiagnosticsSnapshot.Provider("OpenAiCompat", "http://192.168.1.10:11434/v1", 2),
                    DiagnosticsSnapshot.Provider("Gemini", "https://generativelanguage.googleapis.com/v1beta?key=$googleAuthKey", null),
                ),
            ),
        )
        for (secret in listOf(skKey, googleKey, googleAuthKey, ghToken, "abcdefgh12345678", "me@example.com", "alice", "10.0.0.7", "5555", "192.168.1.10", "11434", "fe80", "37123", "api_key")) {
            assertFalse("$secret leaked:\n$t", t.contains(secret))
        }
        assertTrue(t, t.contains("- OpenAiCompat api.example.org (3 models listed)"))
        assertTrue(t, t.contains("- OpenAiCompat <ip> (2 models listed)"))
        assertTrue(t, t.contains("- Gemini generativelanguage.googleapis.com"))
    }

    @Test
    fun defaultErrorNeverShowsIpOrPort() {
        val t = Diagnostics.render(snapshot())
        assertFalse(t, t.contains("192.168.1.23"))
        assertFalse(t, t.contains("37451"))
        assertFalse(t, t.contains(skKey))
        assertTrue(t, t.contains("key=***"))
    }

    /** \u6700\u8fd1\u7684\u8fd0\u884c:\u76f8\u5bf9\u65f6\u95f4\u3001\u7ed3\u5c40\u3001\u5931\u8d25\u7c7b\u522b\u3001\u6b65\u6570\u3001\u6a21\u578b;\u6ca1\u6709\u76ee\u6807\u548c\u56de\u7b54\u3002 */
    @Test
    fun recentRuns() {
        val t = Diagnostics.render(snapshot())
        assertTrue(t, t.contains("- 12m ago: failed (model_error), 4 steps, deepseek-chat"))
        assertTrue(t, t.contains("- 3h ago: succeeded, judged done, 11 steps, deepseek-chat"))
        assertTrue(t, t.contains("- 2d ago: cancelled, 2 steps\n"))
        assertTrue(Diagnostics.render(snapshot(runs = emptyList())).contains("[Recent runs]\nnone\n"))
    }

    @Test
    fun modelsAndRecovery() {
        val t = Diagnostics.render(snapshot())
        assertTrue(t, t.contains("providers: 2"))
        assertTrue(t, t.contains("- OpenAiCompat api.deepseek.com (5 models listed)"))
        assertTrue(t, t.contains("main: deepseek-chat @ api.deepseek.com"))
        assertTrue(t, t.contains("vision: off"))
        assertTrue(t, t.contains("ChatGPT sign-in: no"))
        assertTrue(t, t.contains("battery whitelist: on, applied"))
        assertTrue(t, t.contains("restore after reboot: off by user, not applied"))
        assertTrue(t, t.contains("write secure settings: not granted"))
        assertTrue(t, t.contains("battery optimization: unrestricted"))
        assertTrue(t, t.contains("last reboot restore: NotRecovered"))
    }

    /** \u5185\u7f6e\u52a9\u624b\u62c9\u8d77 Orbit \u7684\u8bb0\u5f55\u3001\u542f\u52a8\u65f6\u65e0\u969c\u788d\u670d\u52a1\u7684\u95ee\u9898:\u6709\u5c31\u5199\u4f55\u65f6\u3001\u51e0\u6b21,\u6ca1\u6709\u5199 never / ok\u3002 */
    @Test
    fun helperRestoresAndAccessibilityLoss() {
        val base = snapshot()
        val none = Diagnostics.render(base)
        assertTrue(none, none.contains("restored by helper: never"))
        assertTrue(none, none.contains("accessibility on start: ok"))
        val t = Diagnostics.render(base.copy(recovery = base.recovery.copy(
            helperRestores = com.orbit.assistant.core.device.shell.HelperRestoreReport(now - 3 * 60_000, 2, now - 60_000),
            lastA11yLoss = com.orbit.assistant.core.device.shell.A11yLossRecord(com.orbit.assistant.core.device.shell.A11yLoss.Removed, now - 2 * 3_600_000),
        )))
        assertTrue(t, t.contains("restored by helper: 3m ago, 2 recently, backed off 1m ago"))
        assertTrue(t, t.contains("accessibility on start: removed 2h ago"))
    }

    /** \u6700\u8fd1\u4e00\u6b21 ChatGPT \u767b\u5f55\u5931\u8d25:\u5199\u7c7b\u522b\u3001\u9519\u8bef\u4ee3\u7801\u548c\u8bf4\u660e;\u8bf4\u660e\u91cc\u50cf\u4ee4\u724c\u7684\u4e32\u906e\u4f4f\u3002 */
    @Test
    fun chatGptSignInFailureShowsCodeWithoutTokens() {
        val jwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1c2VyLTEyMzQ1Njc4OTAifQ.c2lnbmF0dXJlLWJ5dGVzLWhlcmUtMTIzNDU2Nzg5MA"
        val base = snapshot()
        val failure = ChatGptSignInFailureRecord(now - 5 * 60_000, "CodeExpired", "invalid_grant", "CodeExpired: invalid_grant — bad code token=$jwt")
        val t = Diagnostics.render(base.copy(models = base.models.copy(chatGptLastFailure = failure)))
        assertTrue(t, t.contains("ChatGPT last sign-in failure: 5m ago: CodeExpired (code invalid_grant) — CodeExpired: invalid_grant — bad code"))
        assertFalse(t, t.contains("eyJ"))
        assertFalse("\u6ca1\u6709\u5931\u8d25\u5c31\u4e0d\u5199\u8fd9\u4e00\u884c", Diagnostics.render(base).contains("last sign-in failure"))
    }

    /** \u8131\u654f\u4e0d\u8bef\u4f24:\u65f6\u95f4\u3001\u7248\u672c\u53f7\u3001\u578b\u53f7\u91cc\u7684\u6570\u5b57\u7167\u5199\u3002 */
    @Test
    fun sanitizeKeepsTimesAndVersions() {
        assertEquals("at 12:30:05 v0.1.7 SDK 34 Pixel 8", Diagnostics.sanitize("at 12:30:05 v0.1.7 SDK 34 Pixel 8"))
        assertEquals("<ip> and <ip>", Diagnostics.sanitize("1.2.3.4 and 127.0.0.1:37000"))
        assertEquals("password: ***", Diagnostics.sanitize("password: hunter2"))
    }

    @Test
    fun relativeTime() {
        assertEquals("just now", Diagnostics.ago(10_000))
        assertEquals("59m ago", Diagnostics.ago(59 * 60_000L))
        assertEquals("47h ago", Diagnostics.ago(47 * 3_600_000L))
        assertEquals("3d ago", Diagnostics.ago(3 * 86_400_000L))
        assertEquals("just now", Diagnostics.ago(-5_000))
    }
}
