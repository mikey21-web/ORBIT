package com.orbit.assistant.about

import com.orbit.assistant.core.device.adb.ConnectCandidates
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.PairingDiscovery
import com.orbit.assistant.core.device.shell.PhoneSetupFlow
import com.orbit.assistant.core.device.shell.A11yLossRecord
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.core.device.shell.HelperRestoreReport
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import com.orbit.assistant.core.device.shell.SetupInputs
import com.orbit.assistant.core.device.shell.SetupStep
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.ChatGptSignInFailureRecord
import java.net.URI

/**
 * \u300c\u590d\u5236\u8bca\u65ad\u4fe1\u606f\u300d\u90a3\u4e00\u523b\u8bfb\u5230\u7684\u72b6\u6001\u3002\u53ea\u653e\u6392\u67e5\u8981\u7528\u7684:\u7248\u672c\u3001\u673a\u578b\u3001\u624b\u673a\u64cd\u4f5c\u6bcf\u4e00\u6b65\u7684\u72b6\u6001\u3001\u6a21\u578b\u7684\u63a5\u53e3\u7c7b\u578b\u548c\u5730\u5740\u3001
 * \u6700\u8fd1\u51e0\u6b21\u8fd0\u884c\u7684\u7ed3\u5c40;\u4e0d\u653e Key\u3001\u767b\u5f55\u3001\u804a\u5929\u5185\u5bb9\u3001\u4efb\u52a1\u76ee\u6807\u548c\u5c4f\u5e55\u5185\u5bb9,\u4e5f\u4e0d\u653e IP\u3001\u7aef\u53e3\u548c Wi-Fi \u540d\u3002
 * \u5f15\u5bfc\u9875\u7684\u51e0\u9879\u76f4\u63a5\u662f\u5f15\u5bfc\u9875\u81ea\u5df1\u7684\u8f93\u5165 [setup](\u540c\u4e00\u4efd\u72b6\u6001\u673a\u7b97\u51fa\u6b65\u9aa4),\u4e0d\u53e6\u7b97\u4e00\u904d\u3002
 */
data class DiagnosticsSnapshot(
    val generatedAtMs: Long,
    val app: App,
    val device: Device,
    val setup: SetupInputs,
    val phone: Phone,
    val recovery: Recovery,
    val models: Models,
    val runs: List<Run>,
    val update: Update,
    /** \u8bed\u97f3\u8f6c\u6587\u5b57:\u9009\u4e86\u4ec0\u4e48\u3001\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u7684\u60c5\u51b5;\u65e7\u7684\u8c03\u7528\u5904\u4e0d\u7ed9\u5c31\u4e0d\u5199\u8fd9\u4e00\u6bb5\u3002 */
    val speech: Speech? = null,
) {
    data class App(val versionName: String, val build: String, val installer: String?, val language: String)

    data class Device(
        val manufacturer: String,
        val model: String,
        val androidRelease: String,
        val sdk: Int,
        val abis: List<String>,
        /** \u6c99\u7bb1(\u8fd0\u884c\u73af\u5883)\u7684\u72b6\u6001:\u4e0d\u652f\u6301\u65f6\u5199\u539f\u56e0\u3002 */
        val sandbox: String,
    )

    data class Phone(
        val accessibility: AccessibilityState,
        /** \u7cfb\u7edf\u8bbe\u7f6e\u91cc\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u90a3\u4e00\u9879;\u8fd9\u4e00\u9879\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
        val wirelessDebuggingSetting: Boolean?,
        val connect: ConnectCandidates?,
        /** \u7cfb\u7edf\u91cc\u5df2\u6709\u7684\u914d\u5bf9\u7801\u901a\u77e5\u9891\u9053(id \u5230\u91cd\u8981\u7a0b\u5ea6);\u4e00\u4e2a\u90fd\u6ca1\u5efa\u4e3a\u7a7a\u3002\u662f\u5426\u53ef\u7528\u4ee5 [SetupInputs.pairingChannel] \u4e3a\u51c6\u3002 */
        val pairingChannels: Map<String, Int>,
        val attentionChannelImportance: Int?,
        val wifiConnected: Boolean?,
        /** \u6700\u8fd1\u4e00\u6b21\u914d\u5bf9\u6216\u8fde\u63a5\u5931\u8d25\u7684\u539f\u6587(\u6e32\u67d3\u65f6\u8131\u654f)\u3002 */
        val lastError: String?,
        /**
         * \u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684 App(\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599):\u5185\u7f6e\u52a9\u624b\u5bf9\u6bcf\u4efd\u522b\u7684\u7528\u6237\u7684\u5224\u5b9a(\u7f16\u53f7\u3001\u6807\u8bb0\u3001\u7c7b\u578b\u3001\u8d44\u6599\u7ec4,\u4e0d\u542b\u540d\u5b57)\u548c\u80fd\u6253\u5f00\u7684\u53e6\u4e00\u4efd\u6709\u51e0\u4e2a;
         * \u52a9\u624b\u6ca1\u8fde\u7740\u6216\u95ee\u4e0d\u5230\u4e3a null\u3002
         */
        val appCopies: String? = null,
        /** \u914d\u5bf9\u94a5\u5319\u5728\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u7684\u72b6\u51b5(\u6ca1\u7528\u8fc7\u3001\u8bfb\u56de\u3001\u65b0\u5efa\u3001\u8bfb\u4e0d\u51fa\u53ca\u539f\u56e0);\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
        val adbKey: String? = null,
        /** \u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u6700\u8fd1\u4e00\u6b21\u4efb\u52a1\u7ed3\u675f\u65f6 Orbit \u5c4f\u4e0a\u7684 App \u7559\u4e0b\u3001\u5173\u6389\u4e86\u51e0\u4e2a(\u53ea\u6709\u4e2a\u6570,\u4e0d\u5217\u5305\u540d);\u8fd8\u6ca1\u6709\u8fc7\u4e3a null\u3002 */
        val appsAfterTask: String? = null,
        /** \u6700\u8fd1\u542f\u52a8\u52a9\u624b\u5230\u8fbe\u7684\u56fa\u5b9a\u9636\u6bb5;\u8fd9\u6b21\u8fdb\u7a0b\u8fd8\u6ca1\u542f\u52a8\u8fc7\u4e3a null\u3002 */
        val helperLaunchStage: String? = null,
        /** \u672c\u6b21\u542f\u52a8\u5c1d\u8bd5\u7684 Binder \u4ea4\u63a5\u62d2\u7edd;NotShell \u53ea\u5e26\u56fa\u5b9a\u8c03\u7528\u65b9\u7c7b\u522b,\u6ca1\u6709\u5177\u4f53 UID\u3002 */
        val helperHandoffRejection: String? = null,
    )

    data class Recovery(
        val consent: RecoveryConsent,
        val writeSecureSettings: Boolean,
        /** \u7cfb\u7edf\u7535\u6c60\u4f18\u5316\u91cc Orbit \u662f\u4e0d\u662f\u4e0d\u53d7\u9650\u5236;\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
        val ignoringBatteryOptimizations: Boolean?,
        val lastRestore: String?,
        /** \u5185\u7f6e\u52a9\u624b\u5728 Orbit \u88ab\u6740\u540e\u628a\u5b83\u62c9\u8d77\u6765\u7684\u8bb0\u5f55(\u52a9\u624b\u4ea4\u63a5\u65f6\u62a5\u6765);\u6ca1\u6709\u4e3a null\u3002 */
        val helperRestores: HelperRestoreReport? = null,
        /** \u4e0a\u4e00\u6b21 Orbit \u542f\u52a8\u65f6\u53d1\u73b0\u65e0\u969c\u788d\u670d\u52a1\u88ab\u62ff\u6389\u6216\u6ca1\u7ed1\u5b9a;\u6ca1\u6709\u4e3a null\u3002 */
        val lastA11yLoss: A11yLossRecord? = null,
    )

    data class Models(
        val providers: List<Provider>,
        val main: RoleModel?,
        val vision: RoleModel?,
        val light: RoleModel?,
        val chatGptSignedIn: Boolean,
        /** \u8fd9\u6b21\u8fd0\u884c\u4ee5\u6765\u6700\u8fd1\u4e00\u6b21\u7528 ChatGPT \u767b\u5f55\u5931\u8d25(\u8bf4\u660e\u5df2\u8131\u654f);\u6ca1\u6709\u4e3a null\u3002 */
        val chatGptLastFailure: ChatGptSignInFailureRecord? = null,
        /** \u8d26\u53f7\u767b\u5f55(xAI)\u6700\u8fd1\u4e00\u6b21\u767b\u5f55\u5931\u8d25;\u6ca1\u6709\u4e3a null\u3002 */
        val accountLastFailure: ChatGptSignInFailureRecord? = null,
    )

    /** \u4e00\u4e2a\u670d\u52a1\u5546:\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740(\u53ea\u53d6\u4e3b\u673a\u540d)\u3001\u5217\u8fc7\u51e0\u4e2a\u6a21\u578b(\u6ca1\u5217\u8fc7\u4e3a null)\u3002 */
    data class Provider(val kind: String, val baseUrl: String, val listedModels: Int?)

    data class RoleModel(val model: String, val baseUrl: String)

    /** \u4e00\u6b21\u8fd0\u884c:\u5f00\u59cb\u65f6\u95f4\u3001\u7ed3\u5c40\u3001\u5931\u8d25\u7684\u7c7b\u522b(\u4e0d\u662f\u539f\u8bdd)\u3001\u8d70\u4e86\u51e0\u6b65\u3001\u7528\u7684\u6a21\u578b\u3002 */
    data class Run(val startedAtMs: Long, val outcome: String, val failKind: String?, val judged: String?, val steps: Int, val model: String?)

    data class Update(val status: String, val latest: String?, val available: String?)

    /**
     * [choice] \u662f\u7528\u6237\u7684\u9009\u62e9(auto\u3001system\u3001off,\u6216\u670d\u52a1\u5546\u6a21\u578b\u300c\u6a21\u578b @ \u5730\u5740\u300d);[systemAvailable]\u3001[onDevice] \u662f\u7cfb\u7edf\u8bf4\u7684\u80fd\u529b,
     * [silent] \u662f\u8bb0\u6210\u4e86\u4e0d\u54cd\u5e94;[remembered] \u662f\u70b9\u540d\u8bd5\u901a\u8fc7\u7684\u8bc6\u522b\u670d\u52a1;[services] \u662f\u624b\u673a\u4e0a\u767b\u8bb0\u7684\u8bc6\u522b\u670d\u52a1,\u6bcf\u4e2a\u4e00\u884c
     * (\u5e26\u7740\u5b83\u6240\u5728\u7684\u5e94\u7528\u6709\u6ca1\u6709\u5f55\u97f3\u6743\u9650);[defaultService] \u662f\u7cfb\u7edf\u8bbe\u7684\u9ed8\u8ba4\u8bc6\u522b\u670d\u52a1(\u6ca1\u8bbe\u3001\u8bfb\u4e0d\u51fa\u6765\u4e3a null)\u3002
     */
    data class Speech(
        val choice: String,
        val systemAvailable: Boolean,
        val onDevice: Boolean,
        val silent: Boolean,
        val remembered: String?,
        val services: List<String>,
        val defaultService: String? = null,
    )
}

/** \u628a [DiagnosticsSnapshot] \u5199\u6210\u4e00\u6bb5\u7eaf\u6587\u672c:\u5206\u6bb5\u987a\u5e8f\u56fa\u5b9a,\u82f1\u6587\u952e,\u53d1\u5230\u5fae\u4fe1\u6216 GitHub \u90fd\u597d\u8bfb\u3002\u6700\u540e\u6574\u6bb5\u518d\u8fc7\u4e00\u904d\u8131\u654f\u3002 */
object Diagnostics {
    const val HEADER = "Orbit \u8bca\u65ad\u4fe1\u606f / Orbit diagnostics"

    fun render(s: DiagnosticsSnapshot): String = sanitize(buildString {
        appendLine(HEADER)
        appendLine("generated: ${java.time.Instant.ofEpochMilli(s.generatedAtMs).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)}")

        section("App")
        line("version", "${s.app.versionName} (build ${s.app.build})")
        line("installer", s.app.installer ?: "unknown")
        line("language", s.app.language)

        section("Device")
        val d = s.device
        line("model", if (d.model.startsWith(d.manufacturer, ignoreCase = true)) d.model else "${d.manufacturer} ${d.model}")
        line("android", "${d.androidRelease} (SDK ${d.sdk})")
        line("abi", d.abis.joinToString(", ").ifEmpty { "unknown" })
        line("arm64 sandbox", if ("arm64-v8a" in d.abis) "supported (${d.sandbox})" else "not supported (${d.sandbox})")

        section("Phone control")
        phone(s)

        section("Recovery")
        val r = s.recovery
        for (c in RecoveryCapability.entries) line(capability(c), consent(r.consent, c))
        line("write secure settings", if (r.writeSecureSettings) "granted" else "not granted")
        line("battery optimization", when (r.ignoringBatteryOptimizations) { true -> "unrestricted"; false -> "restricted"; null -> "unreadable" })
        line("last reboot restore", r.lastRestore ?: "none")
        line("restored by helper", r.helperRestores?.let { h ->
            (if (h.lastRestoredAtMs > 0) "${ago(s.generatedAtMs - h.lastRestoredAtMs)}, ${h.recent} recently" else "never") +
                (if (h.gaveUpAtMs > 0) ", backed off ${ago(s.generatedAtMs - h.gaveUpAtMs)}" else "")
        } ?: "never")
        line("accessibility on start", r.lastA11yLoss?.let { "${it.loss.name.lowercase()} ${ago(s.generatedAtMs - it.atMs)}" } ?: "ok")

        section("Models")
        val m = s.models
        line("providers", if (m.providers.isEmpty()) "none" else "${m.providers.size}")
        m.providers.forEach { p -> appendLine("- ${p.kind} ${host(p.baseUrl)}" + (p.listedModels?.let { " ($it models listed)" } ?: "")) }
        line("main", m.main?.let(::role) ?: "not set")
        line("vision", m.vision?.let(::role) ?: "off")
        line("light", m.light?.let(::role) ?: "off")
        line("ChatGPT sign-in", yes(m.chatGptSignedIn))
        m.chatGptLastFailure?.let { f ->
            line("ChatGPT last sign-in failure", "${ago(s.generatedAtMs - f.atMs)}: ${f.kind}" +
                (f.code?.let { " (code $it)" } ?: "") + f.detail.takeIf { it.isNotBlank() }?.let { " — ${it.take(MAX_ERROR)}" }.orEmpty())
        }
        m.accountLastFailure?.let { f ->
            line("account last sign-in failure", "${ago(s.generatedAtMs - f.atMs)}: ${f.kind}" +
                (f.code?.let { " (code $it)" } ?: "") + f.detail.takeIf { it.isNotBlank() }?.let { " — ${it.take(MAX_ERROR)}" }.orEmpty())
        }

        s.speech?.let { v ->
            section("Speech")
            line("speech to text", v.choice)
            line("built-in recognition", if (!v.systemAvailable) "none" else "present" + (if (v.onDevice) ", on-device" else "") + (if (v.silent) ", marked no response" else ""))
            v.remembered?.let { line("recognition service used", it) }
            line("default recognition service", v.defaultService ?: "not set")
            line("recognition services", if (v.services.isEmpty()) "none" else "${v.services.size}")
            v.services.forEach { appendLine("- $it") }
        }

        section("Recent runs")
        if (s.runs.isEmpty()) appendLine("none")
        s.runs.forEach { run ->
            appendLine(
                "- ${ago(s.generatedAtMs - run.startedAtMs)}: ${run.outcome}" +
                    (run.failKind?.let { " ($it)" } ?: "") + (run.judged?.let { ", judged $it" } ?: "") +
                    ", ${run.steps} steps" + (run.model?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""),
            )
        }

        section("Update")
        line("last check", s.update.status)
        line("latest seen", s.update.latest ?: "none")
        line("update available", s.update.available ?: "no")
    }.trimEnd() + "\n")

    private fun StringBuilder.phone(s: DiagnosticsSnapshot) {
        val i = s.setup
        val p = s.phone
        val view = PhoneSetupFlow.view(i)
        line("helper", shell(i.status))
        line("helper restart", when (i.restart) {
            HelperRestart.Wireless -> "wireless debugging (paired)"
            HelperRestart.UsbCommand -> "USB start command"
            HelperRestart.Shizuku -> "Shizuku"
            HelperRestart.None -> "not set up"
        })
        line("setup", "phase=${view.phase}" + (view.current?.let { ", current=${step(it)}" } ?: ""))
        line("steps", SetupStep.entries.joinToString(", ") { "${it.ordinal + 1} ${view.marks[it]}" })
        view.suspect?.let { line("suspect", step(it.step) + if (it.unreadable) " (switch unreadable)" else "") }
        line("confirmed by user", i.confirmed.sortedBy { it.ordinal }.joinToString(", ") { step(it) }.ifEmpty { "none" })
        if (i.accessibilitySkipped) line("accessibility step", "skipped")
        if (i.repair) line("repair", "yes")
        line("developer options", onOff(i.developerOptions))
        if (i.developerSettingsMissing) line("developer options page", "missing")
        if (i.wirelessMissing) line("wireless debugging setting", "missing")
        line("USB debugging", onOff(i.usbDebugging))
        line("wireless debugging", p.wirelessDebuggingSetting?.let(::onOff) ?: "unreadable")
        line("accessibility", when (p.accessibility) {
            AccessibilityState.On -> "on (bound)"
            AccessibilityState.EnabledNotRunning -> "enabled, not bound"
            AccessibilityState.Off -> "off"
        })
        line("restricted settings", if (i.restrictedSettings) "may block" else "no")
        line("pairing service", when (i.discovery) {
            is PairingDiscovery.Found -> "found"
            PairingDiscovery.Searching -> "searching"
            PairingDiscovery.Idle -> "not found / not searching"
        })
        line("connect service", p.connect?.let { c ->
            "cached ${c.cache}, property ${c.property}, mDNS ${c.mdns} candidates; " +
                (if (c.scanned) "scan: ${c.scanOpen} open, ${c.scanAdb} adb; " else "scan: not run; ") +
                "manual: " + (if (c.manual) "yes" else "no") + "; " +
                if (c.connected) "connected" else "none connected"
        } ?: "not tried in this session")
        line("notifications", if (i.notificationsAllowed) "allowed" else "blocked")
        line("pairing channel", "${i.pairingChannel} (" +
            (if (p.pairingChannels.isEmpty()) "not created" else p.pairingChannels.entries.joinToString(", ") { "${it.key}=${importance(it.value)}" }) + ")")
        view.notifyIssue?.let { line("pairing notification issue", it.name) }
        line("attention channel", importance(p.attentionChannelImportance))
        line("Wi-Fi", when (p.wifiConnected) { true -> "connected"; false -> "not connected"; null -> "unknown" })
        line("last error", p.lastError?.takeIf { it.isNotBlank() }?.take(MAX_ERROR) ?: "none")
        line("helper launch stage", p.helperLaunchStage ?: "not tried in this session")
        line("helper handoff rejection", p.helperHandoffRejection ?: "none")
        line("adb key status", p.adbKey ?: "unknown")
        line("app copies", p.appCopies ?: "unknown")
        p.appsAfterTask?.let { line("apps after task", it) }
    }

    private fun StringBuilder.section(name: String) {
        appendLine()
        appendLine("[$name]")
    }

    private fun StringBuilder.line(key: String, value: String) {
        appendLine("$key: $value")
    }

    private fun step(s: SetupStep) = "${s.ordinal + 1} ${s.name}"

    private fun shell(s: BuiltinShellStatus): String = when (s) {
        is BuiltinShellStatus.Failed -> "Failed (reason=${s.reason}, fix=${s.fix})"
        else -> s.toString()
    }

    private fun capability(c: RecoveryCapability) = when (c) {
        RecoveryCapability.Accessibility -> "auto accessibility"
        RecoveryCapability.BatteryWhitelist -> "battery whitelist"
        RecoveryCapability.RestoreAfterReboot -> "restore after reboot"
        RecoveryCapability.AutoWirelessDebugging -> "auto wireless debugging"
    }

    private fun consent(r: RecoveryConsent, c: RecoveryCapability) =
        (if (r.wants(c)) "on" else "off by user") + ", " + (if (r.isApplied(c)) "applied" else "not applied")

    private fun role(r: DiagnosticsSnapshot.RoleModel) = "${r.model} @ ${host(r.baseUrl)}"

    /** \u5730\u5740\u53ea\u7559\u4e3b\u673a\u540d(\u8def\u5f84\u3001\u67e5\u8be2\u91cc\u53ef\u80fd\u6709\u522b\u7684\u4e1c\u897f);\u89e3\u6790\u4e0d\u4e86\u5c31\u4e0d\u5199\u3002 */
    fun host(url: String): String = runCatching { URI(url.trim()).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "(unparsed host)"

    private fun onOff(b: Boolean) = if (b) "on" else "off"

    private fun yes(b: Boolean) = if (b) "yes" else "no"

    /** \u901a\u77e5\u9891\u9053\u7684\u91cd\u8981\u7a0b\u5ea6,\u6309\u7cfb\u7edf\u7684\u53d6\u503c:0 \u5173\u30011 \u6700\u4f4e\u30012 \u4f4e\u30013 \u9ed8\u8ba4\u30014 \u9ad8\u3002 */
    private fun importance(i: Int?) = when (i) {
        null -> "not created"
        0 -> "off"
        1 -> "min"
        2 -> "low"
        3 -> "default"
        4, 5 -> "high"
        else -> "$i"
    }

    fun ago(ms: Long): String {
        val m = (ms / 60_000).coerceAtLeast(0)
        return when {
            m < 1 -> "just now"
            m < 60 -> "${m}m ago"
            m < 48 * 60 -> "${m / 60}h ago"
            else -> "${m / (24 * 60)}d ago"
        }
    }

    private const val MAX_ERROR = 200

    private val IP = Regex("""\b\d{1,3}(\.\d{1,3}){3}\b(:\d{1,5})?""")
    /** \u5b8c\u6574\u5199\u6cd5(\u81f3\u5c11\u4e94\u6bb5)\u6216\u5e26\u300c::\u300d\u7684\u7f29\u5199;\u65f6\u95f4\u91cc\u7684 12:30:05 \u4e0d\u7b97\u3002 */
    private val IPV6 = Regex("""\[?(?:\b(?:[0-9A-Fa-f]{1,4}:){4,7}[0-9A-Fa-f]{1,4}\b|[0-9A-Fa-f]{0,4}::[0-9A-Fa-f:]*[0-9A-Fa-f])(?:%\w+)?\]?(:\d{1,5})?""")
    private val PORT = Regex("""(?i)\bport\s*[=:]?\s*\d{2,5}\b""")
    private val EMAIL = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val SECRET_PAIR = Regex("""(?i)\b(api[_-]?key|key|token|secret|password|passwd|authorization|cookie)\b(\s*[=:]\s*)\S+""")

    /** \u6700\u540e\u4e00\u904d:IP(\u5e26\u7aef\u53e3)\u3001IPv6\u3001\u7aef\u53e3\u53f7\u3001\u90ae\u7bb1\u3001\u50cf\u51ed\u636e\u7684\u300c\u540d=\u503c\u300d,\u518d\u4ea4\u7ed9 [Redactor](Key\u3001JWT\u3001\u53c8\u957f\u53c8\u6742\u7684\u4e32)\u3002 */
    fun sanitize(text: String): String {
        var out = IP.replace(text, "<ip>")
        out = IPV6.replace(out, "<ip>")
        out = PORT.replace(out, "port <n>")
        out = EMAIL.replace(out, "<email>")
        out = SECRET_PAIR.replace(out) { m -> m.groupValues[1] + m.groupValues[2] + Redactor.MASK }
        return Redactor.pageData(out)
    }
}
