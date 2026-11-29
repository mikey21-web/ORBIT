package com.orbit.assistant.cap.phone.setup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.core.device.shell.A11yLossRecord
import com.orbit.assistant.core.device.shell.A11yObservation
import com.orbit.assistant.core.device.shell.A11yStartCheck
import com.orbit.assistant.core.device.shell.AccessibilityList
import com.orbit.assistant.core.device.shell.AccessibilityRepair
import com.orbit.assistant.core.device.shell.BootRestore
import com.orbit.assistant.core.device.shell.BuiltinShellControl
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.PermissionCommands
import com.orbit.assistant.core.device.shell.PermissionResult
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryInputs
import com.orbit.assistant.core.device.shell.RecoveryPermissions
import com.orbit.assistant.core.device.shell.RecoveryPolicy
import com.orbit.assistant.core.device.shell.RestoreOutcome
import com.orbit.assistant.core.device.shell.ShellCommandRunner
import com.orbit.assistant.core.device.shell.ShellTransport
import com.orbit.assistant.settings.OrbitPause
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.RecoverySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u5185\u7f6e\u52a9\u624b\u7684\u81ea\u52a8\u6062\u590d\u548c\u90a3\u51e0\u9879\u80fd\u529b\u3002\u8dd1 shell \u547d\u4ee4\u7528 [runner](\u7ecf\u52a9\u624b\u6216\u5df2\u914d\u5bf9\u7684\u8fde\u63a5;\u4e24\u6837\u90fd\u6ca1\u6709\u65f6\u4e0d\u7ed9);
 * \u80fd\u529b\u4e0e\u5f00\u673a\u7ed3\u679c\u8bb0\u5728 [settings];[control] \u662f\u5185\u7f6e\u52a9\u624b\u672c\u8eab\u3002\u7531 [com.orbit.assistant.cap.phone.PhoneServices] \u5efa\u4e00\u4efd,
 * App \u542f\u52a8\u65f6\u7531 [start] \u5f00\u59cb\u770b\u7740\u8fde\u63a5\u3002
 */
class BuiltinShellRecovery(
    context: Context,
    private val runner: ShellCommandRunner,
    private val settings: RecoverySettings,
    private val control: BuiltinShellControl,
) {
    private val app = context.applicationContext

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    val permissions: RecoveryPermissions by lazy {
        // \u52a9\u624b\u5728\u8fd0\u884c(\u4e0d\u8bba\u600e\u4e48\u8d77\u7684)\u6216\u914d\u5bf9\u8fc7,\u547d\u4ee4\u5c31\u6709\u8def\u53ef\u8d70
        RecoveryPermissions({ runner.takeIf { control.status.value == BuiltinShellStatus.Running || control.paired } }, settings, app.packageName,
            paused = OrbitPause.get(app)::paused)
    }

    /**
     * \u65e0\u969c\u788d\u670d\u52a1\u6ca1\u5728\u8fd0\u884c\u65f6\u81ea\u52a8\u6253\u5f00\u5b83;\u7ed3\u679c([AccessibilityRepair.last])\u7ed9\u8bbe\u7f6e\u9875\u8bf4\u4e00\u53e5\u3002
     * App \u81ea\u5df1\u6709\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743(\u300c\u91cd\u542f\u540e\u81ea\u52a8\u6062\u590d\u300d\u7ed9\u7684)\u5c31\u76f4\u63a5\u5199,\u4e0d\u5fc5\u7b49\u52a9\u624b;\u6ca1\u6709\u624d\u7ecf\u52a9\u624b\u3002
     */
    val accessibilityRepair = AccessibilityRepair(
        restart = { gap -> if (canWriteSecure()) restartDirectly(gap) else permissions.restartAccessibility(gap) },
        consent = { settings.consent.value },
        direct = ::canWriteSecure,
        allowed = { !FeatureFlags.get(app).quitRequested() },
        paused = OrbitPause.get(app)::paused,
    )

    private fun canWriteSecure() =
        app.checkSelfPermission(PermissionCommands.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** \u548c [RecoveryPermissions.restartAccessibility] \u540c\u6837\u7684\u6b65\u9aa4,\u53ea\u662f\u7531 App \u81ea\u5df1\u5199\u7cfb\u7edf\u8bbe\u7f6e:\u6ca1\u6709\u5c31\u52a0\u4e0a,\u6709\u5374\u6ca1\u7ed1\u5b9a\u5c31\u53bb\u6389\u518d\u52a0\u56de\u3002 */
    private suspend fun restartDirectly(gapMs: Long): PermissionResult = withContext(Dispatchers.IO) {
        val cr = app.contentResolver
        val me = PermissionCommands.accessibilityService(app.packageName)
        fun read() = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        fun write(list: String) {
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.ifEmpty { null })
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, if (list.isEmpty()) 0 else 1)
        }
        try {
            val current = read()
            if (AccessibilityList.contains(current, me)) {
                write(AccessibilityList.without(current, me))
                withContext(NonCancellable) {
                    delay(gapMs)
                    // \u53bb\u6389\u4e4b\u540e\u3001\u52a0\u56de\u4e4b\u524d\u7528\u6237\u6682\u505c\u4e86 Orbit:\u4e0d\u52a0\u56de,\u6682\u505c\u672c\u6765\u5c31\u8981\u65e0\u969c\u788d\u5173\u7740
                    if (OrbitPause.get(app).paused()) return@withContext
                    // \u52a0\u56de\u5931\u8d25\u65f6\u628a\u539f\u6765\u7684\u5217\u8868(\u8fde\u540c\u603b\u5f00\u5173)\u5199\u56de,\u4e0d\u8ba9 Orbit \u4ece\u5217\u8868\u91cc\u6d88\u5931;\u8fd9\u6b21\u4ecd\u6309\u52a0\u56de\u5931\u8d25\u62a5
                    try {
                        write(AccessibilityList.with(read(), me))
                    } catch (e: Exception) {
                        runCatching { write(current.orEmpty()) }
                        throw e
                    }
                }
            } else {
                if (OrbitPause.get(app).paused()) return@withContext PermissionResult.Failed("paused")
                write(AccessibilityList.with(current, me))
            }
            if (OrbitPause.get(app).paused()) PermissionResult.Failed("paused") else PermissionResult.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PermissionResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * \u52a9\u624b\u6bcf\u6b21\u53d8\u6210\u8fd0\u884c\u4e2d(\u521a\u914d\u5bf9\u5b8c\u3001\u6389\u7ebf\u540e\u91cd\u8d77\u3001App \u542f\u52a8\u65f6\u672c\u6765\u5c31\u914d\u8fc7\u5bf9\u3001\u5f00\u673a\u81ea\u52a8\u6062\u590d\u8fde\u4e0a),\u5c31\u628a\u9ed8\u8ba4\u6253\u5f00\u3001
     * \u7528\u6237\u6ca1\u5173\u6389\u3001\u8fd8\u6ca1\u751f\u6548\u7684\u51e0\u9879\u8865\u4e0a\u3002\u8fd9\u51e0\u6761\u8def\u6700\u540e\u90fd\u843d\u5230\u540c\u4e00\u4e2a\u72b6\u6001,\u6240\u4ee5\u53ea\u5728\u8fd9\u91cc\u770b,\u4e0d\u5728\u5404\u5904\u5206\u522b\u8c03\u3002
     * \u540c\u65f6\u770b\u7740\u65e0\u969c\u788d\u670d\u52a1:\u6ca1\u5728\u8fd0\u884c\u3001\u53c8\u6709\u529e\u6cd5\u5199\u7cfb\u7edf\u8bbe\u7f6e(App \u81ea\u5df1\u6709\u6388\u6743\u6216\u52a9\u624b\u5728\u8fd0\u884c)\u65f6,\u81ea\u52a8\u6253\u5f00\u5b83\u3002
     */
    @Synchronized
    fun start() {
        if (started) return
        started = true
        // \u5b8c\u5168\u9000\u51fa\u6216\u6682\u505c\u4e86 Orbit \u671f\u95f4\u90fd\u4e0d\u52a8\u7cfb\u7edf\u8bbe\u7f6e;\u6062\u590d\u65f6\u8fd9\u4e24\u4e2a\u6d41\u4f1a\u91cd\u65b0\u5224\u65ad
        val active = combine(FeatureFlags.get(app).quitChanges(), OrbitPause.get(app).state) { quit, paused -> !quit && !paused }
        scope.launch { permissions.applyWhenRunning(control.status, active) }
        val service = accessibility
        // \u542f\u52a8\u65f6\u770b\u4e00\u773c:\u88ab\u5f3a\u884c\u505c\u6b62\u540e\u7cfb\u7edf\u4f1a\u628a\u670d\u52a1\u4ece\u5217\u8868\u91cc\u62ff\u6389,\u6216\u8005\u5728\u5217\u8868\u91cc\u5374\u8fdf\u8fdf\u4e0d\u7ed1\u5b9a;\u8bb0\u4e0b\u6765\u7ed9\u8bca\u65ad\u4fe1\u606f
        val initial = service.value
        val seen = settings.accessibilitySeen
        scope.launch {
            val connected = withTimeoutOrNull(A11yStartCheck.CONNECT_WAIT_MS) { service.first { it.connected } } != null
            A11yStartCheck.loss(initial, connected, seen)?.let {
                settings.recordA11yLoss(A11yLossRecord(it, System.currentTimeMillis()))
            }
        }
        scope.launch { service.collect { if (it.connected) settings.accessibilitySeen = true } }
        scope.launch { accessibilityRepair.watch(service, control.status, userUnlocked, active) }
    }

    /**
     * \u5f00\u673a\u540e\u7528\u6237\u89e3\u9501\u8fc7\u6ca1\u6709([UserManager.isUserUnlocked]):\u6ca1\u89e3\u9501\u65f6\u65e0\u969c\u788d\u670d\u52a1\u672c\u6765\u5c31\u7ed1\u4e0d\u4e0a,\u81ea\u52a8\u4fee\u590d\u5148\u4e0d\u52a8;
     * \u6536\u5230 [Intent.ACTION_USER_UNLOCKED] \u65f6\u91cd\u8bfb\u4e00\u6b21,\u8ba9\u81ea\u52a8\u4fee\u590d\u518d\u5224\u65ad\u3002\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd\u3002
     */
    private val userUnlocked: StateFlow<Boolean> by lazy {
        fun read() = runCatching { app.getSystemService(UserManager::class.java)?.isUserUnlocked }.getOrNull() != false
        callbackFlow {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { trySend(read()) }
            }
            val filter = IntentFilter(Intent.ACTION_USER_UNLOCKED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else app.registerReceiver(receiver, filter)
            trySend(read()) // \u6ce8\u518c\u524d\u540e\u4e4b\u95f4\u7684\u53d8\u5316
            awaitClose { runCatching { app.unregisterReceiver(receiver) } }
        }.stateIn(scope, SharingStarted.Eagerly, read())
    }

    /** \u7cfb\u7edf\u5217\u8868\u91cc\u6709\u6ca1\u6709 Orbit(\u8ddf\u7740\u7cfb\u7edf\u8bbe\u7f6e\u7684\u53d8\u5316)\u548c\u670d\u52a1\u5b9e\u4f8b\u662f\u5426\u8fde\u7740(\u8ddf\u7740\u8fde\u4e0a\u3001\u65ad\u5f00)\u3002\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd\u3002 */
    val accessibility: StateFlow<A11yObservation> by lazy { serviceObservations() }

    private fun serviceObservations(): StateFlow<A11yObservation> {
        val cr = app.contentResolver
        val me = PermissionCommands.accessibilityService(app.packageName)
        fun enabled() = AccessibilityList.contains(Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), me)
        val listChanges = callbackFlow {
            val observer = object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) { trySend(Unit) }
            }
            cr.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, observer)
            send(Unit)
            awaitClose { cr.unregisterContentObserver(observer) }
        }
        return combine(listChanges, ScreenAccessibility.instance) { _, service -> A11yObservation(enabled(), service != null) }
            .stateIn(scope, SharingStarted.Eagerly, A11yObservation(enabled(), ScreenAccessibility.instance.value != null))
    }

    /** \u89e3\u9664\u914d\u5bf9:\u5148\u8d81\u8fde\u63a5\u8fd8\u5728\u6536\u56de\u6388\u6743,\u518d\u5220\u914d\u5bf9\u3002 */
    suspend fun unpair() {
        val a11yApplied = settings.consent.value.isApplied(RecoveryCapability.Accessibility)
        val result = permissions.revokeAll()
        // \u8fde\u63a5\u5df2\u7ecf\u4e0d\u5728\u65f6,\u65e0\u969c\u788d\u670d\u52a1\u81f3\u5c11\u80fd\u81ea\u5df1\u5173\u6389;\u7535\u6c60\u767d\u540d\u5355\u548c\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743\u53ea\u80fd\u9760\u8fde\u63a5\u6536\u56de
        if (result != PermissionResult.Done && a11yApplied) {
            runCatching { ScreenAccessibility.instance.value?.disableSelf() }
        }
        control.unpair()
    }

    /** \u5f00\u673a\u540e\u6309\u5df2\u751f\u6548\u7684\u300c\u91cd\u542f\u540e\u81ea\u52a8\u6062\u590d\u300d\u91cd\u65b0\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5\u5e76\u91cd\u8d77\u52a9\u624b;\u4e0d\u9700\u8981\u52a8\u624b\u65f6\u8fd4\u56de null\u3002 */
    suspend fun restoreAfterBoot(): RestoreOutcome? {
        // \u7528\u6237\u6682\u505c\u4e86 Orbit:\u5f00\u673a\u4e5f\u4e0d\u66ff\u4ed6\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5\u3001\u4e0d\u91cd\u8d77\u52a9\u624b
        if (OrbitPause.get(app).paused()) return null
        // \u6ca1\u914d\u5bf9\u8fc7(\u52a9\u624b\u662f\u7535\u8111\u7ecf USB \u8d77\u7684):Orbit \u81ea\u5df1\u8d77\u4e0d\u6765\u52a9\u624b,\u4e0d\u53bb\u52a8\u65e0\u7ebf\u8c03\u8bd5;
        // \u7528 root \u542f\u52a8\u3001Shizuku \u6a21\u5f0f\u6216 Shizuku \u5df2\u5c31\u7eea\u65f6,\u4e5f\u4e0d\u53bb\u52a8\u65e0\u7ebf\u8c03\u8bd5
        if (!control.paired || control.rootStart || control.shizukuStart || control.transport == ShellTransport.Shizuku) return null
        val holds = app.checkSelfPermission(PermissionCommands.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        when (BootRestore.gate(Build.VERSION.SDK_INT, settings.consent.value, holds)) {
            BootRestore.Gate.Skip -> return null
            BootRestore.Gate.PermissionMissing -> return RestoreOutcome.PermissionMissing.also(settings::recordRestore)
            BootRestore.Gate.Act -> Unit
        }
        val cr = app.contentResolver
        // \u80fd\u529b\u68c0\u6d4b:\u5199\u5165\u88ab\u62d2(\u629b\u5f02\u5e38/\u8fd4\u56de false)\u6216\u5199\u4e86\u8bfb\u56de\u6765\u4e0d\u662f 1,\u90fd\u5f53\u8fd9\u53f0\u624b\u673a\u4e0d\u652f\u6301
        val written = DeveloperSettings.turnOnWirelessDebugging(cr) && DeveloperSettings.wirelessDebugging(cr)
        if (!written) return RestoreOutcome.SettingUnavailable.also(settings::recordRestore)

        val outcome = withTimeoutOrNull(BOOT_BUDGET_MS) {
            RecoveryPolicy.recover(
                inputs = {
                    RecoveryInputs(
                        paired = control.paired,
                        // \u4e0d\u5728\u4fe1\u4efb\u7684 Wi-Fi \u4e0a\u65f6\u7cfb\u7edf\u4f1a\u628a\u5f00\u5173\u62e8\u56de\u53bb:\u6bcf\u8f6e\u91cd\u8bfb,\u62e8\u56de\u53bb\u5c31\u505c
                        wirelessDebugging = DeveloperSettings.wirelessDebugging(cr),
                        status = control.status.value,
                    )
                },
                attempt = { control.retry() },
            )
        }
        val result = if (outcome?.recovered == true) RestoreOutcome.Restored else RestoreOutcome.NotRecovered
        return result.also(settings::recordRestore)
    }

    private companion object {
        /** \u5f00\u673a\u5e7f\u64ad goAsync \u4e4b\u540e\u7ea6\u6709\u4e00\u5206\u949f;\u7559\u4f59\u91cf\u3002 */
        const val BOOT_BUDGET_MS = 50_000L
    }
}
