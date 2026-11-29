package com.orbit.assistant.task

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.a11y.OrbitAccessibilityService
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.cap.phone.setup.DeveloperSettings
import com.orbit.assistant.core.device.shell.BuiltinShellControl
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.PermissionCommands
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RepairPhase
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.OrbitPause
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u300c\u6682\u505c Orbit\u300d:\u7528\u6237\u4eb2\u624b\u8ba9 Orbit \u6574\u4e2a\u505c\u4e0b,\u76f4\u5230\u4eb2\u624b\u6062\u590d\u3002
 *
 * \u6682\u505c\u505a\u7684\u4e8b\u53ea\u6709\u8fd9\u4e9b,\u754c\u9762\u4e0a\u7684\u8bf4\u6cd5\u4e5f\u53ea\u627f\u8bfa\u8fd9\u4e9b:
 * - \u5199\u4e0b\u6301\u4e45\u7684\u6682\u505c\u6807\u8bb0([OrbitPause]),\u4e4b\u540e\u4efb\u52a1\u670d\u52a1\u3001\u5b9a\u65f6\u3001\u6e20\u9053\u3001\u7535\u8111\u4ea4\u6765\u7684\u4efb\u52a1\u3001\u5de5\u4f5c\u6d41\u3001\u81ea\u52a8\u4fee\u590d\u90fd\u6309\u5b83\u6321\u4f4f\u65b0\u5de5\u4f5c;
 * - \u505c\u4e0b\u5728\u8dd1\u548c\u6392\u7740\u7684\u4efb\u52a1,\u6301\u4e45\u6392\u961f\u6e05\u7a7a;
 * - \u505c\u4e0b\u5185\u7f6e\u52a9\u624b\u548c\u914d\u5bf9\u76d1\u542c,\u770b\u95e8\u72d7\u4e0d\u518d\u628a\u5b83\u8d77\u56de\u6765;
 * - \u5173\u6389 Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1\u548c\u65e0\u7ebf\u8c03\u8bd5\u3002
 * \u914d\u5bf9\u94a5\u5319\u3001\u7aef\u53e3\u7f13\u5b58\u548c\u300c\u5df2\u914d\u5bf9\u300d\u6807\u8bb0\u4e00\u5f8b\u4e0d\u52a8:\u6682\u505c\u4e0d\u662f\u89e3\u9664\u914d\u5bf9,[BuiltinShellControl.unpair] \u5728\u8fd9\u91cc\u7edd\u4e0d\u80fd\u8c03\u3002
 *
 * \u6709\u4e24\u4ef6\u4e8b App \u4e0d\u4e00\u5b9a\u505a\u5f97\u4e86,\u6062\u590d\u65f6\u505a\u4e0d\u6210\u7684\u8981\u5217\u6210\u6b65\u9aa4\u4ea4\u7ed9\u7528\u6237:
 * - \u65e0\u969c\u788d\u670d\u52a1:App \u6709\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743\u3001\u6216\u52a9\u624b\u91cd\u8fde\u4e0a\u65f6,\u81ea\u52a8\u4fee\u590d([com.orbit.assistant.core.device.shell.AccessibilityRepair])
 *   \u4f1a\u628a\u5b83\u6253\u5f00;\u6ca1\u6709\u8fd9\u4e24\u6761\u8def(\u6216\u4fee\u4e86\u6ca1\u8fde\u4e0a)\u65f6,\u5b89\u5353\u53ea\u8ba9\u7528\u6237\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u6253\u5f00\u3002\u6240\u4ee5\u6062\u590d\u540e\u5148\u7b49\u4fee\u7684\u90a3\u4e00\u8fb9\u6709\u4e2a\u7ed3\u679c
 *   ([awaitAccessibilityRepair]),\u518d\u51b3\u5b9a\u8981\u4e0d\u8981\u5217\u8fd9\u4e00\u6b65;
 * - \u65e0\u7ebf\u8c03\u8bd5\u7684\u5f00\u5173\u53ea\u6709\u62ff\u5230\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743\u65f6\u624d\u5199\u5f97\u8fdb\u53bb,\u5199\u4e0d\u8fdb\u53bb\u5c31\u5f97\u7528\u6237\u53bb\u5f00\u53d1\u8005\u9009\u9879\u91cc\u6253\u5f00\u3002
 *
 * \u6682\u505c\u6807\u8bb0\u7684\u5199\u76d8([OrbitPause.set] \u540c\u6b65\u843d\u76d8)\u653e\u5728 IO \u7ebf\u7a0b,\u4e0d\u5361\u4e3b\u7ebf\u7a0b;\u5176\u4f59\u6b65\u9aa4\u5728\u4e3b\u7ebf\u7a0b\u505a\u3002
 *
 * \u7531 PR #804(Vagif Novruzov)\u7684\u300cBanking mode\u300d\u6539\u5199\u800c\u6765\u3002
 */
class OrbitPauseControl private constructor(
    private val app: Context,
    private val pause: OrbitPause,
    private val shell: BuiltinShellControl,
    private val canWriteSecureSettings: () -> Boolean,
) {
    companion object {
        private const val HANDOFF_MS = 1_500L
        /** \u52a9\u624b\u91cd\u8fde(\u8fde\u63a5\u4e2d)\u52a0\u4e0a\u81ea\u52a8\u4fee\u590d\u6700\u574f\u7684\u60c5\u5f62,\u7559\u8db3\u4f59\u91cf;\u8fc7\u4e86\u5c31\u7167\u5b9e\u5217\u51fa\u6b65\u9aa4\u3002 */
        private const val REPAIR_WAIT_MS = 60_000L

        fun create(context: Context): OrbitPauseControl {
            val app = context.applicationContext
            return OrbitPauseControl(app, OrbitPause.get(app), PhoneServices.of(app).shellControl) {
                app.checkSelfPermission(PermissionCommands.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
            }
        }
    }

    /** \u6b64\u523b\u7684\u771f\u5b9e\u72b6\u6001:\u65e0\u969c\u788d\u3001\u65e0\u7ebf\u8c03\u8bd5\u3001\u52a9\u624b\u90fd\u76f4\u63a5\u8bfb\u7cfb\u7edf,\u4e0d\u8bfb\u7f13\u5b58\u3002 */
    fun snapshot(): PauseState {
        val instanceRunning = ScreenAccessibility.instance.value != null
        val enabled = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').mapNotNull { ComponentName.unflattenFromString(it.trim()) }
        val me = ComponentName(app, OrbitAccessibilityService::class.java)
        val accessibility = when {
            instanceRunning -> AccessibilityState.On
            me in enabled -> AccessibilityState.EnabledNotRunning
            else -> AccessibilityState.Off
        }
        return PauseState(
            paused = pause.paused(),
            accessibility = accessibility,
            wirelessDebugging = DeveloperSettings.wirelessDebugging(app.contentResolver),
            helper = shell.status.value,
            helperPaired = shell.paired,
        )
    }

    /**
     * \u6682\u505c:\u5148\u628a\u6807\u8bb0\u5199\u8fdb\u78c1\u76d8(\u5199\u4e0d\u8fdb\u53bb\u5c31\u4ec0\u4e48\u90fd\u4e0d\u52a8,\u8fd4\u56de null),\u518d\u505c\u4efb\u52a1\u3001\u505c\u52a9\u624b\u3001\u5173\u65e0\u969c\u788d\u3001\u5173\u65e0\u7ebf\u8c03\u8bd5\u3002
     * \u6807\u8bb0\u5148\u884c,\u6240\u4ee5\u4e4b\u540e\u6bcf\u4e2a\u5f02\u6b65\u4ea4\u63a5\u70b9\u91cd\u65b0\u8bfb\u5230\u7684\u90fd\u662f\u300c\u6682\u505c\u300d,\u4e2d\u9014\u51fa\u9519\u4e5f\u4fdd\u6301\u6682\u505c\u3002
     * \u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528([ScreenAccessibility.disableSelf] \u662f\u65e0\u969c\u788d\u670d\u52a1\u7684\u65b9\u6cd5);\u5199\u76d8\u90a3\u4e00\u4e0b\u5207\u5230 IO \u7ebf\u7a0b\u3002
     * \u4e00\u65e6\u5f00\u59cb\u5c31\u505a\u5b8c(\u4e0d\u968f\u754c\u9762\u79bb\u5f00\u800c\u53d6\u6d88),\u4e0d\u4f1a\u51fa\u73b0\u6807\u8bb0\u5199\u4e86\u3001\u540e\u9762\u7684\u6b65\u9aa4\u6ca1\u505a\u7684\u534a\u622a\u72b6\u6001\u3002
     */
    suspend fun pause(): PauseResult? = withContext(NonCancellable) { pauseNow() }

    private suspend fun pauseNow(): PauseResult? {
        val tasksRunning = (app as? OrbitApp)?.taskState?.runs?.value?.isNotEmpty() ?: false
        if (!withContext(Dispatchers.IO) { pause.set(true) }) return null
        val before = snapshot()
        TaskService.pauseAll(app)
        (app as? OrbitApp)?.workflows?.haltForPause()
        // \u505c\u52a9\u624b\u548c\u914d\u5bf9\u76d1\u542c:\u770b\u95e8\u72d7\u4ece\u8fd9\u4e00\u523b\u8d77\u4e0d\u518d\u91cd\u8d77\u5b83;\u914d\u5bf9\u94a5\u5319\u548c\u7aef\u53e3\u7f13\u5b58\u4e0d\u52a8\u3002
        shell.pauseChanged()
        runCatching { PhoneServices.of(app).pairing.end() }
        // \u65e0\u969c\u788d:\u670d\u52a1\u5728\u8dd1\u65f6\u80fd\u81ea\u5df1\u5173\u6389\u81ea\u5df1;\u5728\u5217\u8868\u91cc\u5374\u6ca1\u5728\u8dd1\u65f6\u53ea\u80fd\u7531\u7528\u6237\u53bb\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u5173\u3002
        var a11yOff = before.accessibility == AccessibilityState.Off
        var a11yNeedsManual = false
        if (!a11yOff) {
            val instance = ScreenAccessibility.instance.value
            if (instance != null) {
                a11yOff = runCatching { instance.disableSelf() }.isSuccess
                a11yNeedsManual = !a11yOff
            } else {
                a11yNeedsManual = true
            }
        }
        // \u65e0\u7ebf\u8c03\u8bd5:\u53ea\u5173\u5f00\u5173,\u4e0d\u89e3\u9664\u914d\u5bf9;\u5199\u4e0d\u8fdb\u53bb\u65f6\u63d0\u793a\u7528\u6237\u53bb\u5f00\u53d1\u8005\u9009\u9879\u91cc\u4eb2\u624b\u5173\u3002
        var wirelessOff = !before.wirelessDebugging
        var wirelessNeedsManual = false
        if (!wirelessOff) {
            wirelessOff = canWriteSecureSettings() &&
                DeveloperSettings.turnOffWirelessDebugging(app.contentResolver) &&
                !DeveloperSettings.wirelessDebugging(app.contentResolver)
            wirelessNeedsManual = !wirelessOff
        }
        return PauseResult(
            tasksStopped = tasksRunning,
            accessibilityOff = a11yOff,
            accessibilityNeedsManual = a11yNeedsManual,
            wirelessOff = wirelessOff,
            wirelessNeedsManual = wirelessNeedsManual,
            helperPaused = shell.status.value == BuiltinShellStatus.Paused,
        )
    }

    /**
     * \u6062\u590d:\u5148\u6e05\u6389\u6807\u8bb0(\u5199\u4e0d\u8fdb\u53bb\u8fd4\u56de null,\u4fdd\u6301\u6682\u505c),\u5df2\u914d\u5bf9\u65f6\u628a\u65e0\u7ebf\u8c03\u8bd5\u6253\u5f00(\u5199\u5f97\u8fdb\u53bb\u65f6),\u518d\u8ba9\u52a9\u624b\u6309\u5df2\u914d\u5bf9\u7684\u8fde\u63a5\u91cd\u8fde\u3002
     * \u5b9a\u65f6\u91cd\u65b0\u6392\u4e00\u6b21\u95f9\u949f(\u6682\u505c\u671f\u95f4\u5230\u671f\u7684\u7a97\u53e3\u7167\u5e38\u8bb0\u8df3\u8fc7\u3001\u63a8\u8fdb\u5230\u4e0b\u4e00\u6b21),\u4e0d\u8865\u8dd1\u3002
     * \u6682\u505c\u671f\u95f4\u88ab\u8df3\u8fc7\u7684\u5b9a\u65f6\u3001\u88ab\u56de\u7edd\u7684\u6d88\u606f\u548c\u4efb\u52a1\u90fd\u4e0d\u8865\u8dd1\u3002\u914d\u5bf9\u4e22\u4e86\u624d\u9700\u8981\u91cd\u65b0\u914d\u5bf9,\u5e73\u65f6\u7edd\u4e0d\u8d70\u90a3\u4e00\u6b65\u3002
     * \u8fd4\u56de\u65f6\u65e0\u969c\u788d\u53ef\u80fd\u8fd8\u5728\u81ea\u52a8\u4fee\u590d\u4e2d:\u8981\u7b49\u5b83\u6709\u7ed3\u679c\u518d\u5217\u6b65\u9aa4\u7684,\u63a5\u7740\u8c03 [awaitAccessibilityRepair]\u3002
     * \u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528;\u5199\u76d8\u3001\u5199\u5f00\u5173\u548c\u6392\u95f9\u949f\u5207\u5230 IO \u7ebf\u7a0b\u3002\u548c [pause] \u4e00\u6837\u4e00\u65e6\u5f00\u59cb\u5c31\u505a\u5b8c\u3002
     */
    suspend fun resume(): ResumeResult? = withContext(NonCancellable) { resumeNow() }

    private suspend fun resumeNow(): ResumeResult? {
        if (!withContext(Dispatchers.IO) { pause.set(false) }) return null
        val before = snapshot()
        if (!before.wirelessDebugging && before.helperPaired && canWriteSecureSettings()) {
            withContext(Dispatchers.IO) { DeveloperSettings.turnOnWirelessDebugging(app.contentResolver) }
        }
        shell.pauseChanged()
        withContext(Dispatchers.IO) { runCatching { TriggerRuntime.rearm(app) } }
        // \u518d\u8bfb\u4e00\u6b21\u7cfb\u7edf:\u5199\u5f00\u5173\u53ef\u80fd\u88ab\u7cfb\u7edf\u5728\u4e0d\u5141\u8bb8\u7684 Wi-Fi \u4e0a\u64a4\u56de,\u4ee5\u5b9e\u6d4b\u4e3a\u51c6\u3002
        return ResumeResult(planResumeSteps(snapshot()))
    }

    /** \u81ea\u52a8\u4fee\u590d\u6b64\u523b\u80fd\u4e0d\u80fd\u66ff\u7528\u6237\u628a\u65e0\u969c\u788d\u6253\u5f00:\u7528\u6237\u6ca1\u5173\u300c\u66ff\u6211\u6253\u5f00\u65e0\u969c\u788d\u300d,\u4e14 App \u80fd\u76f4\u63a5\u5199\u7cfb\u7edf\u8bbe\u7f6e\u6216\u52a9\u624b\u914d\u8fc7\u5bf9\u3001\u5728\u8dd1\u3002 */
    private fun accessibilityRepairPossible(): Boolean {
        val phone = PhoneServices.of(app)
        if (!phone.recoverySettings.consent.value.wants(RecoveryCapability.Accessibility)) return false
        return canWriteSecureSettings() || shell.paired || shell.status.value == BuiltinShellStatus.Running
    }

    /**
     * \u6062\u590d\u540e\u7b49\u65e0\u969c\u788d\u7684\u81ea\u52a8\u4fee\u590d\u6709\u4e2a\u7ed3\u679c:\u670d\u52a1\u8fde\u4e0a\u4e86,\u6216\u4fee\u7684\u90a3\u4e00\u8fb9\u505c\u4e0b(\u653e\u5f03\u3001\u6ca1\u8def\u53ef\u4fee\u3001\u52a9\u624b\u6ca1\u8fde\u4e0a),\u6700\u591a [REPAIR_WAIT_MS]\u3002
     * \u6ca1\u6709\u53ef\u4fee\u7684\u8def\u65f6\u7acb\u523b\u8fd4\u56de\u3002\u6682\u505c\u6807\u8bb0\u521a\u6e05\u65f6\u4fee\u7684\u90a3\u4e00\u8fb9\u8981\u8fc7\u4e00\u4f1a\u513f\u624d\u63a5\u624b,\u6240\u4ee5\u5148\u7559 [HANDOFF_MS] \u7ed9\u5b83\u3002
     */
    suspend fun awaitAccessibilityRepair() {
        if (ScreenAccessibility.instance.value != null || !accessibilityRepairPossible()) return
        val repair = PhoneServices.of(app).recovery.accessibilityRepair
        val handedOff = flow { emit(false); delay(HANDOFF_MS); emit(true) }
        withTimeoutOrNull(REPAIR_WAIT_MS) {
            combine(ScreenAccessibility.instance, shell.status, repair.phase, handedOff) { service, helper, phase, waited ->
                service != null || (waited && phase == RepairPhase.Idle && helper != BuiltinShellStatus.Connecting)
            }.first { it }
        }
    }

}

/** \u6682\u505c\u76f8\u5173\u7684\u771f\u5b9e\u72b6\u6001\u3002 */
data class PauseState(
    val paused: Boolean,
    val accessibility: AccessibilityState,
    val wirelessDebugging: Boolean,
    val helper: BuiltinShellStatus,
    val helperPaired: Boolean,
)

/** \u6682\u505c\u4e00\u6b21\u505a\u5b8c\u4e4b\u540e,\u54ea\u4e9b\u5173\u6389\u4e86\u3001\u54ea\u4e9b\u8fd8\u8981\u7528\u6237\u4eb2\u624b\u505a\u3002 */
data class PauseResult(
    val tasksStopped: Boolean,
    val accessibilityOff: Boolean,
    val accessibilityNeedsManual: Boolean,
    val wirelessOff: Boolean,
    val wirelessNeedsManual: Boolean,
    val helperPaused: Boolean,
) {
    /** \u8bf4\u597d\u8981\u5173\u7684\u90fd\u5173\u6389\u4e86\u3002 */
    val complete: Boolean get() = accessibilityOff && wirelessOff && helperPaused
}

/** \u6062\u590d\u4e00\u6b21\u505a\u5b8c\u4e4b\u540e,\u8fd8\u6709\u54ea\u4e9b\u6b65\u9aa4\u8981\u7528\u6237\u4eb2\u624b\u505a\u3002 */
data class ResumeResult(val steps: List<ResumeStep>)

/** \u6062\u590d\u65f6 App \u81ea\u5df1\u505a\u4e0d\u6210\u3001\u5fc5\u987b\u7528\u6237\u4eb2\u624b\u505a\u7684\u6b65\u9aa4\u3002 */
enum class ResumeStep {
    /** \u53bb\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u6253\u5f00 Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1:\u81ea\u52a8\u4fee\u590d\u6ca1\u8def\u53ef\u8d70\u6216\u4fee\u4e86\u6ca1\u8fde\u4e0a\u65f6\u624d\u9700\u8981\u3002 */
    OpenAccessibilitySettings,
    /** \u53bb\u5f00\u53d1\u8005\u9009\u9879\u91cc\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5:App \u5199\u4e0d\u8fdb\u53bb\u5f00\u5173\u65f6\u624d\u9700\u8981\u3002 */
    OpenWirelessDebuggingPage,
    /** \u914d\u5bf9\u5df2\u7ecf\u4e22\u4e86:\u91cd\u65b0\u8d70\u4e00\u904d\u914d\u5bf9\u6d41\u7a0b\u3002\u5e73\u65f6\u4e0d\u51fa\u73b0\u3002 */
    RePairHelper,
}

/** \u7eaf\u51fd\u6570:\u6309\u6062\u590d\u540e\u7684\u771f\u5b9e\u72b6\u6001,\u7b97\u51fa\u8fd8\u6709\u54ea\u4e9b\u6b65\u9aa4\u8981\u7528\u6237\u4eb2\u624b\u505a\u3002\u65e0\u7ebf\u8c03\u8bd5\u53ea\u5728\u52a9\u624b\u9760\u5b83\u7684\u914d\u5bf9\u8fde\u63a5\u65f6\u624d\u8981\u6c42\u6253\u5f00;\u7ecf Shizuku \u6216 root \u8d77\u7684\u52a9\u624b\u4e0d\u63d0\u914d\u5bf9\u3002 */
fun planResumeSteps(state: PauseState): List<ResumeStep> = buildList {
    if (state.accessibility != AccessibilityState.On) add(ResumeStep.OpenAccessibilitySettings)
    if (state.helperPaired && !state.wirelessDebugging) add(ResumeStep.OpenWirelessDebuggingPage)
    if (state.helper == BuiltinShellStatus.NotPaired) add(ResumeStep.RePairHelper)
}
