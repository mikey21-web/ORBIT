package com.orbit.assistant.settings

import android.app.AppOpsManager
import android.app.NotificationManager
import com.orbit.assistant.task.TaskService
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.core.device.shell.BuiltinShellControl
import com.orbit.assistant.core.device.shell.ShizukuPlatformState
import com.orbit.assistant.cap.phone.setup.DeveloperSettings
import com.orbit.assistant.cap.phone.setup.PairingNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import com.orbit.assistant.a11y.OrbitAccessibilityService

/**
 * \u5b9e\u65f6\u6c47\u603b\u5f00\u59cb\u4efb\u52a1\u9700\u8981\u7684\u7cfb\u7edf\u72b6\u6001\u3002\u5185\u7f6e\u52a9\u624b\u3001\u65e0\u969c\u788d\u3001\u5f00\u53d1\u8005\u5f00\u5173\u6709\u56de\u8c03\u5c31\u8ddf\u7740\u53d8;
 * \u901a\u77e5\u6743\u9650\u6ca1\u6709\u56de\u8c03,\u754c\u9762\u56de\u5230\u524d\u53f0\u65f6\u8c03 [refresh]\u3002
 */
private const val OP_RESTRICTED_SETTINGS = "android:access_restricted_settings"

class SystemStatusMonitor(context: Context, private val shell: BuiltinShellControl) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val _status = MutableStateFlow(read())
    val status: StateFlow<SystemStatus> = _status.asStateFlow()

    private var scope: CoroutineScope? = null
    private val a11ySetting = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    fun start() {
        if (scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        app.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, a11ySetting,
        )
        ScreenAccessibility.instance.onEach { refresh() }.launchIn(s)
        // \u5f15\u5bfc\u9875\u8981\u5b9e\u65f6\u8ddf\u7740\u7cfb\u7edf\u5f00\u5173\u8d70:\u7528\u6237\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u6253\u5f00\u540e,\u56de\u6765\u5c31\u770b\u5230\u4e0b\u4e00\u6b65
        app.contentResolver.registerContentObserver(DeveloperSettings.developerOptionsUri, false, a11ySetting)
        app.contentResolver.registerContentObserver(DeveloperSettings.wirelessDebuggingUri, false, a11ySetting)
        app.contentResolver.registerContentObserver(DeveloperSettings.usbDebuggingUri, false, a11ySetting)
        shell.status.onEach { _status.value = read() }.launchIn(s)
        val manager = PhoneServices.of(app).shellManager
        manager.shizuku.state.onEach { _status.value = read() }.launchIn(s)
        manager.transport.onEach { _status.value = read() }.launchIn(s)
        refresh()
    }

    fun stop() {
        scope?.cancel()
        scope = null
        app.contentResolver.unregisterContentObserver(a11ySetting)
    }

    fun refresh() {
        (app as? PhoneServices.Owner)?.phone?.shellManager?.refreshShizukuAsync()
        _status.value = read()
    }

    private fun read(): SystemStatus {
        val shizukuState = (app as? PhoneServices.Owner)?.phone?.shellManager?.shizuku?.state?.value
            ?: ShizukuPlatformState.Unavailable
        return SystemStatus(
            sdkInt = Build.VERSION.SDK_INT,
            builtinShell = shell.status.value,
            accessibility = accessibilityState(),
            userLocked = userLocked(),
            notificationsAllowed = app.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            attentionLowered = channelLowered(TaskService.CHANNEL_ATTENTION),
            resultLowered = channelLowered(TaskService.CHANNEL_RESULT),
            // \u5148\u5efa\u597d\u9891\u9053:\u914d\u5bf9\u524d\u5c31\u80fd\u770b\u51fa\u5b83\u662f\u4e0d\u662f\u88ab\u5173\u4e86\u6216\u8c03\u4f4e\u4e86,\u4e5f\u80fd\u76f4\u63a5\u6253\u5f00\u5b83\u7684\u8bbe\u7f6e\u9875
            pairingChannel = PairingNotifier.ensureChannel(app).health,
            attentionImportance = channelImportance(TaskService.CHANNEL_ATTENTION),
            resultImportance = channelImportance(TaskService.CHANNEL_RESULT),
            progressImportance = channelImportance(TaskService.CHANNEL_PROGRESS),
            developerOptions = DeveloperSettings.developerOptions(app.contentResolver),
            wirelessDebugging = DeveloperSettings.wirelessDebugging(app.contentResolver),
            wirelessDebuggingMissing = DeveloperSettings.wirelessDebuggingMissing(app.contentResolver),
            developerSettingsMissing = DeveloperSettings.developerOptionsPageMissing(app.packageManager),
            usbDebugging = DeveloperSettings.usbDebugging(app.contentResolver),
            restrictedSettings = restrictedSettings(),
            helperRestart = shell.restart,
            rootStart = shell.rootStart,
            shellTransport = shell.transport,
            shizuku = shizukuState,
            wirelessPaired = shell.paired,
            shizukuStart = shell.shizukuStart,
        )
    }

    private fun channelImportance(id: String): Int? =
        app.getSystemService(NotificationManager::class.java).getNotificationChannel(id)?.importance

    /** \u9891\u9053\u5df2\u5efa\u597d\u3001\u4f46\u91cd\u8981\u7a0b\u5ea6\u4f4e\u4e8e\u300c\u5f39\u51fa\u300d(\u7528\u6237\u6216\u7cfb\u7edf\u8c03\u4f4e\u7684,App \u6539\u4e0d\u56de\u6765)\u3002 */
    private fun channelLowered(id: String) = app.getSystemService(NotificationManager::class.java).getNotificationChannel(id)
        ?.let { it.importance < NotificationManager.IMPORTANCE_HIGH } ?: false

    /**
     * \u7cfb\u7edf\u4f1a\u4e0d\u4f1a\u62e6\u7740\u4e0d\u8ba9\u6253\u5f00\u65e0\u969c\u788d\u3002\u6309\u80fd\u529b\u5224\u65ad:\u5b89\u5353 13 \u8d77\u6709\u300c\u53d7\u9650\u5236\u7684\u8bbe\u7f6e\u300d\u8fd9\u9879\u6743\u9650,\u8bfb\u5f97\u5230\u4e14\u5df2\u5141\u8bb8\u5c31\u4e0d\u62e6;
     * \u8bfb\u4e0d\u5230(\u7cfb\u7edf\u6ca1\u6709\u8fd9\u9879\u6216\u4e0d\u8ba9\u8bfb)\u65f6\u5f53\u4f5c\u53ef\u80fd\u4f1a\u62e6,\u53ea\u662f\u591a\u7ed9\u4e00\u4e2a\u5165\u53e3\u3002
     */
    private fun restrictedSettings(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val mode = runCatching {
            app.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(OP_RESTRICTED_SETTINGS, Process.myUid(), app.packageName)
        }.getOrNull()
        return mode != AppOpsManager.MODE_ALLOWED
    }

    private fun accessibilityState(): AccessibilityState {
        if (ScreenAccessibility.instance.value != null) return AccessibilityState.On
        val enabled = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it.trim()) }
        val me = ComponentName(app, OrbitAccessibilityService::class.java)
        return if (me in enabled) AccessibilityState.EnabledNotRunning else AccessibilityState.Off
    }

    /** \u5f00\u673a\u540e\u8fd8\u6ca1\u89e3\u9501\u8fc7\u4e00\u6b21:\u8fd9\u65f6\u65e0\u969c\u788d\u670d\u52a1\u7ed1\u4e0d\u4e0a\u662f\u7cfb\u7edf\u884c\u4e3a,\u4e0d\u662f\u6545\u969c\u3002 */
    private fun userLocked(): Boolean =
        runCatching { app.getSystemService(UserManager::class.java)?.isUserUnlocked }.getOrNull() == false
}
