package com.orbit.assistant.about

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.a11y.AppCopyReader
import com.orbit.assistant.cap.phone.a11y.launchableApps
import com.orbit.assistant.cap.phone.setup.DeveloperSettings
import com.orbit.assistant.cap.phone.setup.PairingChannel
import com.orbit.assistant.cap.phone.shell.ShellService
import com.orbit.assistant.cap.phone.shell.adb.AndroidAdb
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.device.shell.PairingDiscovery
import com.orbit.assistant.core.device.shell.PermissionCommands
import com.orbit.assistant.core.device.shell.SetupInputs
import com.orbit.assistant.core.device.shell.SetupStep
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.settings.chatGptProvider
import com.orbit.assistant.settings.configFor
import com.orbit.assistant.settings.hasKey
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SystemSpeech

/** \u5f15\u5bfc\u9875\u7684\u8f93\u5165:\u7531\u7cfb\u7edf\u72b6\u6001\u52a0\u4e0a\u5f15\u5bfc\u9875\u81ea\u5df1\u8bb0\u7684\u51e0\u9879(\u7528\u6237\u786e\u8ba4\u8fc7\u7684\u3001\u8df3\u8fc7\u7684\u3001\u56de\u5934\u91cd\u505a\u7684)\u7ec4\u6210\u3002\u5f15\u5bfc\u9875\u548c\u8bca\u65ad\u4fe1\u606f\u5171\u7528\u8fd9\u4e00\u4efd\u3002 */
fun SystemStatus.setupInputs(
    discovery: PairingDiscovery,
    repair: Boolean,
    accessibilitySkipped: Boolean = false,
    confirmed: Set<SetupStep> = emptySet(),
    revisit: SetupStep? = null,
    stalledMs: Long = 0L,
    usbAsked: Boolean = false,
) = SetupInputs(
    developerOptions = developerOptions, wirelessDebugging = wirelessDebugging,
    status = builtinShell, discovery = discovery, notificationsAllowed = notificationsAllowed,
    pairingChannel = pairingChannel, repair = repair,
    usbDebugging = usbDebugging, accessibility = accessibility == AccessibilityState.On,
    accessibilitySkipped = accessibilitySkipped, restrictedSettings = restrictedSettings,
    confirmed = confirmed, revisit = revisit,
    wirelessMissing = wirelessDebuggingMissing, stalledMs = stalledMs, usbAsked = usbAsked,
    restart = helperRestart, developerSettingsMissing = developerSettingsMissing,
)

/**
 * \u4ece App \u91cc\u5404\u5904\u73b0\u6210\u7684\u72b6\u6001\u6536\u4e00\u4efd [DiagnosticsSnapshot]:\u7cfb\u7edf\u72b6\u6001\u3001\u5185\u7f6e\u52a9\u624b\u3001\u81ea\u52a8\u6062\u590d\u3001\u6a21\u578b\u914d\u7f6e\u3001\u8fd0\u884c\u8bb0\u5f55\u3001\u68c0\u67e5\u66f4\u65b0\u3002
 * \u8981\u8bfb\u76d8(\u8fd0\u884c\u8bb0\u5f55),\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03\u3002[setup] \u662f\u5f15\u5bfc\u9875\u6b64\u523b\u7684\u8f93\u5165;\u4e0d\u5728\u5f15\u5bfc\u9875\u65f6\u6309\u7cfb\u7edf\u72b6\u6001\u73b0\u5efa\u4e00\u4efd(\u6ca1\u6709\u7528\u6237\u786e\u8ba4\u8fc7\u7684\u6b65\u9aa4)\u3002
 */
object DiagnosticsCollector {
    private const val RECENT_RUNS = 3

    fun collect(context: Context, status: SystemStatus, setup: SetupInputs? = null): DiagnosticsSnapshot {
        val app = context.applicationContext as OrbitApp
        val phone = PhoneServices.of(app)
        val inputs = setup ?: status.setupInputs(phone.shellControl.pairingDiscovery.value, phone.pairing.repairing.value)
        return DiagnosticsSnapshot(
            generatedAtMs = System.currentTimeMillis(),
            app = DiagnosticsSnapshot.App(BuildConfig.VERSION_NAME, BuildConfig.GIT_HASH, installer(app), language(app)),
            device = DiagnosticsSnapshot.Device(
                Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.toList(),
                sandbox(SandboxState.get(app).status.value),
            ),
            setup = inputs,
            phone = DiagnosticsSnapshot.Phone(
                accessibility = status.accessibility,
                wirelessDebuggingSetting = runCatching {
                    Settings.Global.getString(app.contentResolver, DeveloperSettings.ADB_WIFI_ENABLED)?.let { it == "1" }
                }.getOrNull(),
                connect = phone.shellManager.lastConnectCandidates,
                pairingChannels = PairingChannel.IDS.mapNotNull { id -> channel(app, id)?.let { id to it } }.toMap(),
                attentionChannelImportance = channel(app, TaskService.CHANNEL_ATTENTION),
                wifiConnected = wifi(app),
                lastError = phone.shellManager.engine.lastError,
                appCopies = appCopies(app, phone),
                adbKey = adbKey(app),
                appsAfterTask = com.orbit.assistant.task.AppsAfterTaskEnd.lastLine,
                helperLaunchStage = phone.shellManager.lastHelperLaunchStage,
                helperHandoffRejection = phone.hub.lastHandoffRejection,
            ),
            recovery = DiagnosticsSnapshot.Recovery(
                consent = phone.recoverySettings.consent.value,
                writeSecureSettings = app.checkSelfPermission(PermissionCommands.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED,
                ignoringBatteryOptimizations = runCatching {
                    app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)
                }.getOrNull(),
                lastRestore = phone.recoverySettings.lastRestore.value?.name,
                helperRestores = phone.hub.restores.value,
                lastA11yLoss = phone.recoverySettings.lastA11yLoss.value,
            ),
            models = models(app),
            runs = runs(app),
            update = app.updates.state.value.let { u ->
                DiagnosticsSnapshot.Update(u.status.name, u.latest?.version, u.update?.version)
            },
            speech = speech(app),
        )
    }

    /** \u5185\u7f6e\u52a9\u624b\u8fde\u7740\u65f6\u95ee\u5b83\u6bcf\u4efd\u522b\u7684\u7528\u6237\u7684\u5224\u5b9a,\u518d\u6570\u80fd\u6253\u5f00\u7684\u53e6\u4e00\u4efd\u6709\u51e0\u4e2a(\u53ea\u6570,\u4e0d\u5217\u5305\u540d);\u95ee\u4e0d\u5230\u4e3a null\u3002 */
    private fun appCopies(app: OrbitApp, phone: PhoneServices): String? = runCatching {
        val shell = phone.hub.shell.value ?: return null
        val summary = shell.appCopyUsers()?.getString(ShellService.KEY_COPY_SUMMARY) ?: return null
        val copies = AppCopyReader.read(shell, launchableApps(app.packageManager, app.packageName))
        "$summary; ${copies?.size ?: "?"} app copies"
    }.getOrNull()

    private fun installer(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(context.packageName)
        }
    }.getOrNull()

    private fun language(context: Context): String {
        val shown = context.resources.configuration.locales.takeUnless { it.isEmpty }?.get(0)?.toLanguageTag() ?: "?"
        return "${AppLanguage.current(context).name} ($shown)"
    }

    private fun sandbox(s: SandboxStatus): String = when (s) {
        is SandboxStatus.Unsupported -> "Unsupported: ${s.reason}"
        is SandboxStatus.Installing -> "Installing ${s.percent}%"
        is SandboxStatus.Ready -> "Ready"
        is SandboxStatus.Broken -> "Broken: ${s.reason}"
        SandboxStatus.NotInstalled -> "NotInstalled"
    }

    private fun channel(context: Context, id: String): Int? =
        runCatching { context.getSystemService(NotificationManager::class.java).getNotificationChannel(id)?.importance }.getOrNull()

    /** \u53ea\u770b\u72b6\u51b5,\u4e0d\u4e3a\u4e86\u8bca\u65ad\u53bb\u8bfb\u94a5\u5319\u3002 */
    private fun adbKey(context: Context): String? = runCatching {
        val src = AndroidAdb.identities(context)
        src.state.name + (src.problem?.let { " ($it)" } ?: "")
    }.getOrNull()

    private fun wifi(context: Context): Boolean? = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }.getOrNull()

    private fun models(app: OrbitApp): DiagnosticsSnapshot.Models {
        val store = app.providers
        fun role(r: ModelRole) = store.configFor(r)?.let { DiagnosticsSnapshot.RoleModel(it.model, it.baseUrl) }
        val chatGpt = store.chatGptProvider()
        return DiagnosticsSnapshot.Models(
            providers = store.providers.value.map { DiagnosticsSnapshot.Provider(it.kind.name, it.baseUrl, it.models?.size) },
            main = role(ModelRole.Main),
            vision = role(ModelRole.Vision),
            light = role(ModelRole.Light),
            chatGptSignedIn = chatGpt != null && store.hasKey(chatGpt.id),
            chatGptLastFailure = app.chatGptSignIn.lastFailure,
            accountLastFailure = app.chatGptSignIn.lastAccountFailure,
        )
    }

    /** \u8bed\u97f3\u8f6c\u6587\u5b57:\u9009\u62e9\u3001\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u7684\u80fd\u529b\u548c\u8bb0\u53f7\u3001\u624b\u673a\u4e0a\u767b\u8bb0\u7684\u8bc6\u522b\u670d\u52a1(\u7ec4\u4ef6\u540d\u3001\u5f00\u4e0d\u5f00\u653e\u3001\u8981\u7684\u6743\u9650)\u3002 */
    private fun speech(app: OrbitApp): DiagnosticsSnapshot.Speech? = runCatching {
        val settings = app.speech
        val cap = SystemSpeech.capability(app, settings.systemSilent.value)
        val choice = when (val c = settings.choice.value) {
            SpeechChoice.Auto -> "auto"
            SpeechChoice.System -> "system"
            SpeechChoice.Off -> "off"
            is SpeechChoice.Doubao -> "doubao-asr-2.0 / ${c.resourceId}"
            is SpeechChoice.FunAsr -> "funasr-ws @ ${Diagnostics.host(c.url)}"
            is SpeechChoice.Bailian -> "bailian-asr / ${c.model} / ${c.region.name}" + if (c.workspace.isNotEmpty()) " / workspace" else ""
            is SpeechChoice.Provider -> c.model + (app.providers.providers.value.firstOrNull { it.id == c.providerId }?.let { " @ ${Diagnostics.host(it.baseUrl)}" } ?: " (provider removed)")
        }
        DiagnosticsSnapshot.Speech(
            choice = choice,
            systemAvailable = cap.available,
            onDevice = cap.onDevice,
            silent = settings.systemSilent.value,
            remembered = settings.systemService,
            services = SystemSpeech.services(app).map { svc ->
                // \u5b83\u6240\u5728\u7684\u5e94\u7528\u81ea\u5df1\u6709\u6ca1\u6709\u5f55\u97f3\u6743\u9650:\u8bc6\u522b\u670d\u52a1\u8bf4\u6ca1\u6709\u6743\u9650\u65f6,\u7f3a\u7684\u5e38\u5e38\u662f\u8fd9\u4e00\u4e2a,\u4e0d\u662f Orbit \u7684
                val mic = when (com.orbit.assistant.voice.SpeechServiceMic.state(app, svc.component.substringBefore('/'))) {
                    com.orbit.assistant.voice.ServiceMic.Granted -> "granted"
                    com.orbit.assistant.voice.ServiceMic.Missing -> "NOT granted"
                    com.orbit.assistant.voice.ServiceMic.NotRequested -> "not requested"
                    com.orbit.assistant.voice.ServiceMic.Unknown -> "unknown"
                }
                svc.component + (if (svc.open) "" else " (not exported)") + (svc.permission?.let { " needs $it" } ?: "") + ", its own mic permission: $mic"
            },
            defaultService = com.orbit.assistant.voice.SpeechServiceMic.defaultService(app)?.flattenToShortString(),
        )
    }.getOrNull()

    /** \u6700\u8fd1\u51e0\u6b21\u8fd0\u884c:\u7ed3\u5c40\u548c\u6b65\u6570\u53d6\u5c0f\u7ed3,\u6a21\u578b\u53d6\u6982\u8981;\u76ee\u6807\u3001\u56de\u7b54\u3001\u5931\u8d25\u539f\u8bdd\u90fd\u4e0d\u53d6\u3002 */
    private fun runs(app: OrbitApp): List<DiagnosticsSnapshot.Run> = runCatching {
        val store = RunStore(app)
        val models = store.list().take(RECENT_RUNS * 2).associate { it.id to it.model }
        store.metrics.recent(RECENT_RUNS).reversed().map { m ->
            DiagnosticsSnapshot.Run(m.startedAtMs, m.outcome, m.failKind, m.judged, m.steps, models[m.runId])
        }
    }.getOrDefault(emptyList())
}
