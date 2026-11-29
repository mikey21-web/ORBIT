package com.orbit.assistant.selfcheck

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.R
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.a11y.AndroidScreen
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.cap.phone.a11y.SystemPickers
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.cap.phone.display.FrameMath
import com.orbit.assistant.cap.phone.display.LazyAgentDisplay
import com.orbit.assistant.cap.phone.setup.DeveloperSettings
import com.orbit.assistant.cap.phone.shell.ShellBinding
import com.orbit.assistant.cap.phone.shell.ShellService
import com.orbit.assistant.cap.sandbox.AndroidSandbox
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.cap.web.WebHost
import com.orbit.assistant.cap.web.WebScreen
import com.orbit.assistant.cap.web.WebTabPool
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.selfcheck.Advice
import com.orbit.assistant.core.selfcheck.CheckOutcome
import com.orbit.assistant.core.selfcheck.CheckStatus
import com.orbit.assistant.core.selfcheck.DeviceFacts
import com.orbit.assistant.core.selfcheck.SelfCheck
import com.orbit.assistant.core.selfcheck.SelfCheckPort
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.PhoneSetupFlow
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.UiTreeNode
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.shell.IOrbitShell
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u517c\u5bb9\u6027\u81ea\u68c0\u7684\u5b89\u5353\u5b9e\u73b0\u3002\u624b\u673a\u8fd9\u51e0\u9879\u8d70\u4efb\u52a1\u7528\u7684\u540c\u4e00\u5957:\u8fdb\u7a0b\u91cc\u5171\u7528\u7684\u90a3\u6761\u52a9\u624b\u8fde\u63a5([PhoneServices.sharedShell])\u3001
 * [AgentDisplay] \u5efa\u5c4f\u3001[AndroidScreen] \u6253\u5f00\u9875\u9762\u3001\u8bfb\u5c4f\u3001\u70b9\u6309\u3001\u6253\u5b57\u3001\u6eda\u52a8\u3001\u8fd4\u56de;\u7f51\u9875\u8d70\u5185\u7f6e\u6d4f\u89c8\u5668\u7684 [WebScreen];
 * \u6c99\u7bb1\u8d70 [AndroidSandbox]\u3002\u53ea\u78b0 Orbit \u81ea\u5df1\u7684\u81ea\u68c0\u9875\u548c\u7cfb\u7edf\u8bbe\u7f6e(\u53ea\u6253\u5f00\u3001\u4e0d\u70b9),\u4e0d\u6539\u8bbe\u7f6e\u3001\u4e0d\u8054\u7f51\u3002
 * \u62a5\u544a\u91cc\u7684\u4e8b\u5b9e\u53ea\u5199\u72b6\u6001\u548c\u6570\u5b57,\u4e0d\u5199\u522b\u7684 App \u7684\u5305\u540d\u3001\u8d26\u53f7\u548c\u7528\u6237\u7684\u5185\u5bb9\u3002
 * [status] \u662f\u754c\u9762\u90a3\u8fb9\u6b64\u523b\u7684\u7cfb\u7edf\u72b6\u6001(\u65e0\u969c\u788d\u3001\u901a\u77e5\u3001\u5185\u7f6e\u52a9\u624b)\u3002
 */
class AndroidSelfCheck(context: Context, private val status: () -> SystemStatus) : SelfCheckPort {
    private val app = context.applicationContext
    private val phone = PhoneServices.of(app)

    @Volatile private var connection: ShellBinding? = null
    @Volatile private var shell: IOrbitShell? = null
    @Volatile private var display: AgentDisplay? = null
    @Volatile private var screen: AndroidScreen? = null
    @Volatile private var web: Web? = null

    /** \u5f00\u8dd1\u65f6\u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1;\u4e4b\u540e\u6bcf\u5230\u4e00\u4e2a\u8282\u70b9\u518d\u770b\u4e00\u6b21,\u53d8\u4e86\u7684\u8282\u70b9\u8bb0\u4e0b\u6765\u3002 */
    private var mainBefore: Int? = null
    private val mainChanged = mutableListOf<String>()

    private class Web(val host: WebHost, val pool: WebTabPool, val screen: WebScreen) {
        fun close() {
            runCatching { pool.closeAll(TASK) }
            runCatching { pool.close() }
            runCatching { host.close() }
        }
    }

    override suspend fun facts(): DeviceFacts = withContext(Dispatchers.IO) {
        val mem = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val m = metrics()
        val st = status()
        val devPageMissing = DeveloperSettings.developerOptionsPageMissing(app.packageManager)
        val wirelessMissing = DeveloperSettings.wirelessDebuggingMissing(app.contentResolver)
        DeviceFacts(
            Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.toList(),
            mem.totalMem, m.widthPixels, m.heightPixels,
            wirelessDebugging = !wirelessMissing,
            appVersion = BuildConfig.VERSION_NAME, appBuild = BuildConfig.GIT_HASH,
            developerOptionsPage = !devPageMissing,
            phoneControlUnavailable = PhoneSetupFlow.unavailable(devPageMissing, wirelessMissing, st.builtinShell, st.helperRestart),
        )
    }

    override suspend fun check(check: SelfCheck): CheckOutcome = when (check) {
        SelfCheck.DEVICE -> error("judged from facts()")
        SelfCheck.PERMISSIONS -> permissions()
        SelfCheck.HELPER -> helper()
        SelfCheck.VIRTUAL_DISPLAY -> virtualDisplay()
        SelfCheck.APP_LAUNCH -> appLaunch()
        SelfCheck.SCREEN_READING -> screenReading()
        SelfCheck.ACTIONS -> actions()
        SelfCheck.STAYS_ALIVE -> staysAlive()
        SelfCheck.MAIN_SCREEN -> mainScreen()
        SelfCheck.BROWSER -> browser()
        SelfCheck.SANDBOX -> sandbox()
        SelfCheck.APP_COPIES -> appCopies()
    }

    // ---------- \u7184\u5c4f\u81ea\u68c0(\u624b\u52a8\u8bca\u65ad) ----------

    /**
     * \u624b\u52a8\u8bca\u65ad:\u4e3b\u5c4f\u7184\u5c4f\u4e14\u9501\u5b9a\u4e4b\u540e,\u4efb\u52a1\u7528\u7684\u90a3\u4e00\u5957(\u5185\u7f6e\u52a9\u624b\u3001\u865a\u62df\u5c4f\u3001\u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e\u3001\u8bfb\u6811\u3001\u622a\u56fe\u3001\u70b9\u6309)\u8fd8\u80fd\u4e0d\u80fd\u5de5\u4f5c\u3002
     * \u7528\u771f\u673a\u7aef\u53e3,\u4f46\u6301\u7684\u662f PARTIAL \u5524\u9192\u9501:\u4e0d\u70b9\u4eae\u4e3b\u5c4f\u3001\u4e0d\u8d70\u4efb\u52a1\u89e3\u9501\u3002\u76d1\u89c6\u6302\u4e0a\u4e4b\u540e,\u4e3b\u5c4f\u4eae\u8d77\u3001\u7528\u6237\u56de\u5230\u624b\u673a\u3001
     * \u6216\u6709\u4efb\u52a1\u5f00\u8dd1,\u8fd9\u6b21\u81ea\u68c0\u5c31\u4f5c\u5e9f,\u5982\u5b9e\u62a5\u300c\u88ab\u6253\u65ad\u300d\u3002\u6bcf\u6bb5\u7ed3\u679c\u7ecf [report] \u4ea4\u7ed9\u754c\u9762\u3002
     */
    internal suspend fun checkScreenOff(taskBusy: () -> Boolean, report: (Int, CheckOutcome) -> Unit) {
        val displays = app.getSystemService(DisplayManager::class.java)
        val power = app.getSystemService(PowerManager::class.java)
        val keyguard = app.getSystemService(KeyguardManager::class.java)
        fun screenOff() = displays.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_OFF
        fun lockedAndOff() = screenOff() && keyguard.isDeviceLocked
        val armed = AtomicBoolean()
        val invalidated = AtomicBoolean()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (armed.get()) invalidated.set(true)
            }
        }
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY && armed.get() && !lockedAndOff()) invalidated.set(true)
            }
        }
        val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Orbit:ScreenOffSelfCheck")
        fun valid() = !invalidated.get() && !taskBusy() && lockedAndOff()
        val waitStage = R.string.selfcheck_screen_off_lock
        val finalStage = R.string.selfcheck_screen_off_start
        var stage = waitStage
        var registeredReceiver = false
        var registeredListener = false
        var completed = false
        var firstProblem: Pair<Int, CheckOutcome>? = null
        fun reportStep(label: Int, outcome: CheckOutcome) {
            if (outcome.status != CheckStatus.Pass && firstProblem == null) firstProblem = label to outcome
            report(label, outcome)
        }
        try {
            ContextCompat.registerReceiver(app, receiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            registeredReceiver = true
            displays.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
            registeredListener = true
            lock.acquire(SCREEN_OFF_WAKE_LOCK_MS)
            // \u7b49\u7528\u6237\u6309\u7535\u6e90\u952e\u7184\u5c4f\u5e76\u9501\u5b9a;\u671f\u95f4\u6709\u4efb\u52a1\u5f00\u8dd1\u5c31\u4e0d\u5f00\u59cb
            val ready = withTimeoutOrNull(SCREEN_OFF_READY_MS) {
                while (!lockedAndOff() && !taskBusy()) delay(POLL_MS)
                !taskBusy()
            }
            if (ready != true) {
                reportStep(stage, CheckOutcome.fail(
                    if (taskBusy()) tr(R.string.selfcheck_task_running) else tr(R.string.selfcheck_advice_timeout),
                    Advice.TimedOut,
                ))
                return
            }
            armed.set(true)
            reportStep(stage, CheckOutcome.pass(tr(R.string.selfcheck_status_pass)))
            val finished = withTimeoutOrNull(SCREEN_OFF_STAGES_MS) {
                completed = runScreenOffStages(::valid, { stage = it }, ::reportStep)
                true
            }
            if (finished != true && valid()) reportStep(stage, CheckOutcome.fail(tr(R.string.selfcheck_advice_timeout), Advice.TimedOut))
        } catch (e: CancellationException) {
            throw e
        } catch (_: ScreenOffInterrupted) {
            // \u4e3b\u5c4f\u72b6\u6001\u53d8\u4e86:\u6536\u5c3e\u91ca\u653e\u865a\u62df\u5c4f\u4e4b\u540e\u7edf\u4e00\u62a5\u300c\u88ab\u6253\u65ad\u300d
        } catch (e: Exception) {
            reportStep(stage, CheckOutcome.fail(e.javaClass.simpleName, Advice.Error))
        } finally {
            try {
                release()
                withContext(Dispatchers.Main.immediate) {
                    if (armed.get() && !valid()) {
                        report(finalStage, CheckOutcome.fail(tr(R.string.selfcheck_screen_off_interrupted), Advice.MainScreenChanged))
                    } else {
                        val problem = firstProblem
                        if (problem != null) {
                            val (label, outcome) = problem
                            report(finalStage, outcome.copy(detail = tr(label)))
                        } else if (completed) {
                            report(finalStage, CheckOutcome.pass(tr(R.string.selfcheck_status_pass)))
                        }
                    }
                }
            } finally {
                if (registeredListener) displays.unregisterDisplayListener(listener)
                if (registeredReceiver) app.unregisterReceiver(receiver)
                if (lock.isHeld) lock.release()
            }
        }
    }

    /** \u4e3b\u5c4f\u72b6\u6001\u4e00\u53d8\u5c31\u4e2d\u65ad\u5728\u8dd1\u7684\u9636\u6bb5;\u771f\u6b63\u7684\u300c\u88ab\u6253\u65ad\u300d\u62a5\u544a\u5728\u865a\u62df\u5c4f\u653e\u6389\u4e4b\u540e\u624d\u53d1\u3002 */
    private class ScreenOffInterrupted : Exception()

    /**
     * \u7184\u5c4f\u81ea\u68c0\u7684\u51e0\u6bb5,\u987a\u5e8f\u548c\u6b63\u5e38\u81ea\u68c0\u4e00\u81f4:\u5185\u7f6e\u52a9\u624b → \u865a\u62df\u5c4f → \u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e → \u8bfb\u6811\u548c\u622a\u56fe → \u70b9\u6309\u641c\u7d22\u3002
     * \u6bcf\u6b65\u524d\u540e\u90fd\u6838\u4e00\u6b21\u4e3b\u5c4f\u72b6\u6001,\u53d8\u4e86\u7acb\u5373\u4e2d\u65ad;\u4efb\u4f55\u4e00\u6b65\u4e0d\u8fc7\u5c31\u505c\u3002
     */
    private suspend fun runScreenOffStages(
        valid: () -> Boolean,
        starting: (Int) -> Unit,
        report: (Int, CheckOutcome) -> Unit,
    ): Boolean {
        fun verifyLock() {
            if (!valid()) throw ScreenOffInterrupted()
        }
        suspend fun step(label: Int, work: suspend () -> CheckOutcome): Boolean {
            starting(label)
            verifyLock()
            val outcome = work()
            verifyLock()
            report(label, outcome)
            return outcome.status == CheckStatus.Pass
        }
        if (!step(R.string.selfcheck_check_helper, ::helper)) return false
        if (!step(R.string.selfcheck_check_display, ::virtualDisplay)) return false
        val sh = checkNotNull(shell)
        val d = checkNotNull(display)
        val settings = SystemPickers.settingsPackage(app.packageManager)
        var deviceScreen: AndroidScreen? = null
        // \u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e(\u53ea\u6253\u5f00\u3001\u4e0d\u70b9):\u4e3b\u5c4f\u7184\u7740,\u8bbe\u7f6e\u8981\u5f00\u5728\u521a\u5efa\u597d\u7684\u865a\u62df\u5c4f\u4e0a
        if (!step(R.string.selfcheck_check_launch) {
            val a11y = ScreenAccessibility.instance.value
            if (a11y == null || settings == null) {
                return@step CheckOutcome.fail("Settings or accessibility unavailable", Advice.LaunchFailed)
            }
            val s = AndroidScreen(a11y, sh, LazyAgentDisplay(d.width, d.height) { d }.also { it.get() })
            screen = s
            deviceScreen = s
            verifyLock()
            // \u5f00\u5728\u65b0\u5efa\u597d\u7684\u865a\u62df\u5c4f\u4e0a;\u4e0d\u53bb force-stop \u7cfb\u7edf\u8bbe\u7f6e
            val opened = s.openApp(settings, cold = false)
            if (opened is ActionResult.Ok && poll(PAGE_WAIT_MS) {
                    verifyLock()
                    topPackage(sh, d.displayId) == settings
                }) CheckOutcome.pass("Settings opened on the virtual display")
            else CheckOutcome.fail("Settings: ${reason(opened)}", Advice.LaunchFailed)
        }) return false
        val s = checkNotNull(deviceScreen)
        val pkg = checkNotNull(settings)
        val treeReadable = step(R.string.selfcheck_check_reading) {
            var readFailure = R.string.selfcheck_screen_off_no_app_window
            val readable = poll(PAGE_WAIT_MS) {
                verifyLock()
                val snapshot = s.peek()
                val settingsWindow = selfCheckWindowContent(snapshot, pkg)
                readFailure = when {
                    !snapshot.hasWindow -> R.string.selfcheck_screen_off_no_app_window
                    settingsWindow == null && snapshot.windows.any {
                        it.type == "application" && it.packageName == null
                    } -> R.string.selfcheck_screen_off_no_root
                    settingsWindow == null -> R.string.selfcheck_screen_off_no_settings_window
                    else -> R.string.selfcheck_screen_off_no_elements
                }
                settingsWindow?.elements?.isNotEmpty() == true
            }
            if (readable) CheckOutcome.pass(tr(R.string.selfcheck_screen_off_tree_readable))
            else CheckOutcome.fail(tr(readFailure), Advice.ReadFailed)
        }
        val frameReadable = step(R.string.selfcheck_screen_off_capture) {
            val frame = awaitFrame(d)
                ?: return@step CheckOutcome.fail(tr(R.string.selfcheck_screen_off_no_frame), Advice.BlankFrames)
            val black = try { FrameMath.isBlack(frame.width, frame.height, frame::getPixel) }
                finally { frame.recycle() }
            if (black) CheckOutcome.fail(tr(R.string.selfcheck_screen_off_black_frame), Advice.BlankFrames)
            else CheckOutcome.pass(tr(R.string.selfcheck_screen_off_frame_readable))
        }
        if (!treeReadable || !frameReadable) return false
        return step(R.string.selfcheck_check_actions) {
            val window = selfCheckWindowContent(s.snapshot(), pkg)
                ?: return@step CheckOutcome.fail("Settings window is no longer readable", Advice.ReadFailed)
            val search = window.elements.firstOrNull { element ->
                element.clickable && !element.editable && !element.secret &&
                    (element.resourceId?.substringAfterLast('/') in SETTINGS_SEARCH_IDS ||
                        element.name in SETTINGS_SEARCH_LABELS)
            } ?: return@step CheckOutcome.partial("Settings search button not identified", Advice.ActionFailed)
            verifyLock()
            if (s.tapRef(search.ref, window.snapshotId) !is ActionResult.Ok) {
                return@step CheckOutcome.fail("Settings search tap failed", Advice.ActionFailed)
            }
            val changed = poll(PAGE_WAIT_MS) {
                verifyLock()
                val target = topPackage(sh, d.displayId)
                target != null && systemPackage(target) &&
                    selfCheckWindowContent(s.peek(), target)?.elements.orEmpty().any { element ->
                        element.editable && !element.secret &&
                            (element.searchField || element.focused) &&
                            window.elements.none { old -> old.editable && old.resourceId == element.resourceId && old.name == element.name }
                    }
            }
            if (changed) CheckOutcome.pass("Tapping Settings search opened a search field")
            else CheckOutcome.fail("Settings search did not open", Advice.ActionFailed)
        }
    }

    // ---------- 2 \u6743\u9650 ----------

    private fun permissions(): CheckOutcome {
        val s = status()
        val battery = runCatching { app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName) }.getOrNull()
        val detail = "accessibility " + when (s.accessibility) {
            AccessibilityState.On -> "on (bound)"
            AccessibilityState.EnabledNotRunning -> "enabled, not bound"
            AccessibilityState.Off -> "off"
        } + ", notifications " + (if (s.notificationsAllowed) "allowed" else "blocked") +
            ", battery " + when (battery) { true -> "unrestricted"; false -> "restricted"; null -> "unreadable" }
        return when {
            s.accessibility == AccessibilityState.Off -> CheckOutcome.fail(detail, Advice.TurnOnAccessibility)
            s.accessibility == AccessibilityState.EnabledNotRunning -> CheckOutcome.fail(detail, Advice.RestartAccessibility)
            !s.notificationsAllowed -> CheckOutcome.partial(detail, Advice.AllowNotifications)
            battery == false -> CheckOutcome.partial(detail, Advice.AllowBattery)
            else -> CheckOutcome.pass(detail)
        }
    }

    // ---------- 3 \u5185\u7f6e\u52a9\u624b ----------

    private suspend fun helper(): CheckOutcome {
        val st = status().builtinShell
        // \u6ca1\u914d\u8fc7\u5bf9\u5c31\u4e0d\u53bb\u8fde(\u8fde\u7684\u65f6\u5019\u4f1a\u63d0\u793a\u53bb\u8bbe\u7f6e);\u914d\u8fc7\u5bf9\u7684,\u770b\u95e8\u72d7\u53ef\u80fd\u6b63\u5728\u8d77\u5b83,\u7b49\u4e00\u4f1a\u513f
        if (st == BuiltinShellStatus.NotPaired && !phone.shellControl.paired) return CheckOutcome.fail("not set up ($st)", Advice.SetUpPhoneControl)
        val conn = connection ?: phone.sharedShell.acquire().also { connection = it }
        val sh = withTimeoutOrNull(HELPER_WAIT_MS) { conn.shell.filterNotNull().first() }
            ?: return CheckOutcome.fail("not running (${phone.shellControl.status.value})", Advice.SetUpPhoneControl)
        shell = sh
        return withContext(Dispatchers.IO) {
            val uid = sh.identity().getOrNull(0) ?: -1
            val path = when {
                uid == ROOT_UID -> "root"
                phone.shellControl.paired -> "paired wireless debugging"
                else -> "started from a computer (USB)"
            }
            val who = when (uid) { SHELL_UID -> "shell"; ROOT_UID -> "root"; else -> "uid $uid" }
            val times = List(LATENCY_CALLS) {
                val t0 = SystemClock.elapsedRealtimeNanos()
                sh.identity()
                (SystemClock.elapsedRealtimeNanos() - t0) / 1_000
            }.sorted()
            mainBefore = mainTop(sh)
            CheckOutcome.pass("running as $who, $path, round trip ${format(times[times.size / 2] / 1000.0)} ms")
        }
    }

    // ---------- 4 \u865a\u62df\u5c4f ----------

    private suspend fun virtualDisplay(): CheckOutcome {
        val sh = shell ?: return CheckOutcome.fail("no helper", Advice.SetUpPhoneControl)
        val m = metrics()
        // \u5efa\u5c4f\u4e0d\u4e2d\u9014\u6253\u65ad:\u5efa\u597d\u7684\u4e00\u5b9a\u8bb0\u4e0b,\u6536\u5c3e\u65f6\u653e\u6389
        val made = withContext(NonCancellable + Dispatchers.IO) {
            runCatching { AgentDisplay(sh, m.widthPixels, m.heightPixels, m.densityDpi, app.getSystemService(DisplayManager::class.java)) }.onSuccess { display = it }
        }
        val d = made.getOrElse { return CheckOutcome.fail("could not be created (${it.javaClass.simpleName})", Advice.DisplayFailed) }
        val flags = runCatching { app.getSystemService(DisplayManager::class.java).getDisplay(d.displayId)?.flags }.getOrNull()
        val own = flags?.let { it and ownFocusFlag() != 0 }
        val detail = "created ${d.width}x${d.height}, own focus " + when (own) { true -> "yes"; false -> "no"; null -> "unknown" }
        return when {
            Build.VERSION.SDK_INT < DeviceFacts.OWN_FOCUS_SDK -> CheckOutcome.partial("$detail (own focus needs Android 14)", Advice.FocusShared)
            own == false -> CheckOutcome.partial(detail, Advice.FocusShared)
            else -> CheckOutcome.pass(detail)
        }
    }

    /** \u5b89\u5353 14 \u8d77\u663e\u793a\u7684\u300c\u81ea\u5df1\u7684\u7126\u70b9\u300d\u6807\u5fd7;\u5e38\u91cf\u6ca1\u516c\u5f00,\u5148\u6309\u540d\u5b57\u53d6,\u53d6\u4e0d\u5230\u7528\u539f\u7248\u7684\u503c\u3002 */
    private fun ownFocusFlag(): Int = runCatching { Display::class.java.getField("FLAG_OWN_FOCUS").getInt(null) }.getOrDefault(1 shl 11)

    // ---------- 5 \u6253\u5f00\u9875\u9762 ----------

    private suspend fun appLaunch(): CheckOutcome {
        val sh = shell ?: return CheckOutcome.fail("no helper", Advice.SetUpPhoneControl)
        val d = display ?: return CheckOutcome.fail("no display", Advice.DisplayFailed)
        val a11y = ScreenAccessibility.instance.value ?: return CheckOutcome.fail("accessibility service not connected", Advice.RestartAccessibility)
        val s = screen ?: AndroidScreen(a11y, sh, LazyAgentDisplay(d.width, d.height) { d }.also { it.get() }).also { screen = it }
        val own = s.openOwnPage(SelfCheckTargetActivity.intent(app))
        if (own !is ActionResult.Ok || topPackage(sh, d.displayId) != app.packageName) {
            return CheckOutcome.fail("Orbit's test page did not open on Orbit's display (${reason(own)})", Advice.LaunchFailed)
        }
        sampleMain(sh, "test page")
        // \u5148\u5173\u6389\u81ea\u68c0\u9875\u518d\u5f00\u7cfb\u7edf\u8bbe\u7f6e:\u4e4b\u540e\u4ece\u5934\u5f00\u4e00\u9875,\u4e0d\u9760\u628a\u65e7\u7684\u90a3\u4e00\u9875\u7ffb\u56de\u524d\u9762
        withContext(Dispatchers.Main) { SelfCheckTargetActivity.finishOpen() }
        val settings = SystemPickers.settingsPackage(app.packageManager)
        val settingsNote = if (settings == null) "no system Settings app found" else when (val r = s.openApp(settings, cold = false)) {
            is ActionResult.Failed -> if (r.reason == "app_in_use_by_user") SETTINGS_IN_USE else "Settings did not open (${r.reason})"
            is ActionResult.Ok -> {
                val onOrbit = withContext(Dispatchers.IO) { topPackage(sh, d.displayId) } == settings
                val onMain = withContext(Dispatchers.IO) { mainTop(sh)?.let { runCatching { sh.packageOfTask(it) }.getOrNull() } } == settings
                sampleMain(sh, "Settings")
                // \u53ea\u770b\u4e0d\u70b9:\u8fd4\u56de\u4e00\u6b21\u79bb\u5f00\u5b83
                s.back()
                when {
                    onMain -> SETTINGS_ON_MAIN
                    !onOrbit -> "Settings did not come to the front of Orbit's display"
                    else -> null
                }
            }
        }
        // \u540e\u9762\u51e0\u9879\u5728\u81ea\u68c0\u9875\u4e0a\u505a:\u91cd\u65b0\u6253\u5f00\u4e00\u6b21,\u4ece\u5934\u6765
        val again = s.openOwnPage(SelfCheckTargetActivity.intent(app))
        if (again !is ActionResult.Ok || !poll { withContext(Dispatchers.IO) { isTestPageOnTop(sh, d.displayId) } }) {
            return CheckOutcome.fail("Orbit's test page did not reopen after Settings (${reason(again)})", Advice.LaunchFailed)
        }
        return when (settingsNote) {
            null -> CheckOutcome.pass("Orbit's test page and Settings opened on Orbit's display")
            SETTINGS_ON_MAIN -> CheckOutcome.fail("test page ok; $settingsNote", Advice.OpenedOnMainScreen)
            SETTINGS_IN_USE -> CheckOutcome.partial("test page ok; $settingsNote", Advice.SettingsInUse)
            else -> CheckOutcome.partial("test page ok; $settingsNote", Advice.LaunchFailed)
        }
    }

    // ---------- 6 \u8bfb\u5c4f ----------

    private suspend fun screenReading(): CheckOutcome {
        val s = screen ?: return CheckOutcome.fail("no screen", Advice.LaunchFailed)
        val sh = shell ?: return CheckOutcome.fail("no helper", Advice.SetUpPhoneControl)
        val d = display ?: return CheckOutcome.fail("no display", Advice.DisplayFailed)
        s.waitStable(SETTLE_MS)
        // \u9875\u9762\u521a\u5f00\u51fa\u6765\u65f6\u6811\u53ef\u80fd\u8fd8\u6ca1\u9f50:\u53ea\u8ba4 Orbit \u81ea\u5df1\u7a97\u53e3\u91cc\u7684\u63a7\u4ef6,\u6700\u591a\u7b49\u4e00\u4f1a\u513f\u3002
        // \u7cfb\u7edf\u8986\u76d6\u7a97\u53e3\u4e0d\u5c5e\u4e8e\u65b0\u4efb\u52a1;\u5b8c\u6574\u7cfb\u7edf\u5e94\u7528\u5219\u4f1a\u6210\u4e3a\u6700\u4e0a\u5c42\u4efb\u52a1,\u4e0d\u80fd\u4e00\u5e76\u5bb9\u5fcd\u3002
        suspend fun inspect(source: ScreenSnapshot) = readSelfCheckWindow(
            source, app.packageName, withContext(Dispatchers.IO) { topPackage(sh, d.displayId) }, EXPECTED, ::systemPackage,
        ) { key -> find(key) }
        var snap = s.snapshot()
        var inspected = inspect(snap)
        poll(PAGE_WAIT_MS) {
            snap = s.snapshot()
            inspected = inspect(snap)
            inspected.ready
        }
        val result = inspected
        if (!result.ready) {
            val wrongApp = if (result.wrongAppOnTop) "; another app is above Orbit" else ""
            return CheckOutcome.fail(
                "missing ${result.missing.joinToString().ifEmpty { "none" }}; ${seen(result.content ?: snap)}$wrongApp",
                Advice.ReadFailed,
            )
        }
        val content = result.content ?: return CheckOutcome.fail("Orbit's window is not readable", Advice.ReadFailed)
        val frame = awaitFrame(d) ?: return CheckOutcome.fail("tree ok; no screenshot from the display", Advice.BlankFrames)
        val blank = try {
            val grid = FrameMath.lumaGrid(frame.width, frame.height, frame::getPixel)
            FrameMath.isBlack(frame.width, frame.height, frame::getPixel) || grid.max() - grid.min() < BLANK_SPREAD
        } finally {
            frame.recycle()
        }
        if (blank) return CheckOutcome.fail("tree ok; screenshot is blank or black", Advice.BlankFrames)
        return CheckOutcome.pass("${content.elements.size} Orbit-window elements, all expected found; screenshot not blank")
    }

    // ---------- 7 \u52a8\u4f5c ----------

    private suspend fun actions(): CheckOutcome {
        val s = screen ?: return CheckOutcome.fail("no screen", Advice.LaunchFailed)
        val sh = shell ?: return CheckOutcome.fail("no helper", Advice.SetUpPhoneControl)
        val d = display ?: return CheckOutcome.fail("no display", Advice.DisplayFailed)
        val ok = mutableListOf<String>()
        val bad = mutableListOf<String>()
        fun mark(name: String, passed: Boolean) { if (passed) ok += name else bad += name }
        // \u7cfb\u7edf\u8986\u76d6\u7a97\u53e3\u5b58\u5728\u65f6\u4e5f\u53ea\u5bf9 Orbit \u7684\u63a7\u4ef6\u505a\u52a8\u4f5c;\u7f16\u53f7\u4ecd\u5c5e\u4e8e\u539f\u59cb\u5feb\u7167,\u53ef\u76f4\u63a5\u4ea4\u7ed9\u52a8\u4f5c\u7aef\u53e3\u3002
        fun own(source: ScreenSnapshot) = ownContent(source) ?: source.copy(elements = emptyList(), windows = emptyList())

        // \u70b9\u6309:\u8ba1\u6570\u52a0\u4e00
        var snap = own(s.snapshot())
        val before = snap.find(COUNT)?.number()
        val button = snap.find(BUTTON)
        if (button != null && before != null) {
            s.tapRef(button.ref, snap.snapshotId)
            mark("tap", poll { own(s.peek()).find(COUNT)?.number() == before + 1 })
        } else mark("tap", false)

        // \u6253\u5b57:\u82f1\u6587\u548c\u4e2d\u6587\u5404\u6253\u4e00\u6b21,\u56de\u8bfb\u8f93\u5165\u6846
        snap = own(s.snapshot())
        mark("type ASCII", snap.find(INPUT)?.let { typed(s, it, snap, ASCII) } == true)
        snap = own(s.snapshot())
        mark("type Chinese", snap.find(INPUT)?.let { typed(s, it, snap, CHINESE) } == true)

        // \u6eda\u52a8:\u770b\u5f97\u89c1\u7684\u884c\u6362\u4e86
        snap = own(s.snapshot())
        val rowsBefore = snap.rows()
        val list = snap.find(LIST)
        if (list != null && rowsBefore.isNotEmpty()) {
            s.scroll(list.ref, snap.snapshotId, down = true)
            mark("scroll", poll { own(s.peek()).rows().let { it.isNotEmpty() && it.first() != rowsBefore.first() } })
        } else mark("scroll", false)

        // \u8fd4\u56de:\u81ea\u68c0\u9875\u79bb\u5f00 Orbit \u5c4f\u7684\u6700\u4e0a\u9762\u3002\u521a\u6253\u5b8c\u5b57\u8f93\u5165\u6cd5\u591a\u534a\u8fd8\u5f39\u7740,\u90a3\u51e0\u4e0b\u662f\u6536\u8d77\u8f93\u5165\u6cd5(\u5b89\u5353\u672c\u6765\u5982\u6b64),\u4e0d\u7b97\u5728\u6b21\u6570\u91cc
        val gone = BackPresses.until(
            tries = BACK_TRIES,
            maxPresses = BACK_MAX_PRESSES,
            keyboardUp = { withContext(Dispatchers.IO) { s.keyboardUp() } },
            press = { s.back() },
            left = { poll { withContext(Dispatchers.IO) { !isTestPageOnTop(sh, d.displayId) } } },
        )
        mark("back", gone)
        sampleMain(sh, "actions")

        val detail = (ok.map { "$it ok" } + bad.map { "$it failed" }).joinToString(", ")
        return when {
            bad.isEmpty() -> CheckOutcome.pass(detail)
            bad == listOf("type Chinese") -> CheckOutcome.partial(detail, Advice.ActionFailed)
            else -> CheckOutcome.fail(detail, Advice.ActionFailed)
        }
    }

    private suspend fun typed(s: AndroidScreen, field: UiElement, snap: ScreenSnapshot, text: String): Boolean {
        s.clearText(field.ref, snap.snapshotId)
        val fresh = ownContent(s.snapshot()) ?: return false
        val f = fresh.find(INPUT) ?: return false
        s.typeText(f.ref, fresh.snapshotId, text)
        return poll { ownContent(s.peek())?.find(INPUT)?.name?.let { SelfCheckText.contains(it, text) } == true }
    }

    // ---------- 8 \u4e00\u76f4\u5728\u52a8 ----------

    private suspend fun staysAlive(): CheckOutcome {
        val s = screen ?: return CheckOutcome.fail("no screen", Advice.LaunchFailed)
        val d = display ?: return CheckOutcome.fail("no display", Advice.DisplayFailed)
        if (s.openOwnPage(SelfCheckTargetActivity.intent(app)) !is ActionResult.Ok) {
            return CheckOutcome.fail("Orbit's test page did not reopen", Advice.LaunchFailed)
        }
        val start = SystemClock.uptimeMillis()
        var lastChange = start
        var prev = frameHash(d)
        var lastTick = s.peek().find(TICK)?.number()
        var treeLostAt: Long? = null
        while (SystemClock.uptimeMillis() - start < ALIVE_MS) {
            delay(ALIVE_STEP_MS)
            val now = SystemClock.uptimeMillis()
            val h = frameHash(d)
            if (h != null && h != prev) lastChange = now
            prev = h
            if (now - lastChange > STALL_MS) {
                return CheckOutcome.fail("frames stopped after ${(lastChange - start + 500) / 1000} s", Advice.FramesStopped)
            }
            val tick = s.peek().find(TICK)?.number()
            if (tick == null || tick == lastTick) {
                if (treeLostAt == null) treeLostAt = now
            } else treeLostAt = null
            lastTick = tick
            treeLostAt?.let { lost ->
                if (now - lost > STALL_MS) return CheckOutcome.fail("tree stopped updating after ${(lost - start + 500) / 1000} s", Advice.FramesStopped)
            }
        }
        return CheckOutcome.pass("frames and tree kept changing for ${ALIVE_MS / 1000} s")
    }

    // ---------- 9 \u4e3b\u5c4f ----------

    private suspend fun mainScreen(): CheckOutcome {
        val sh = shell ?: return CheckOutcome.fail("no helper", Advice.SetUpPhoneControl)
        val before = mainBefore ?: return CheckOutcome.fail("main screen was not readable at the start", Advice.Error)
        sampleMain(sh, "end")
        val who = if (withContext(Dispatchers.IO) { runCatching { sh.packageOfTask(before) }.getOrNull() } == app.packageName) "Orbit" else "another app"
        return if (mainChanged.isEmpty()) CheckOutcome.pass("top task unchanged ($who stayed on top)")
        else CheckOutcome.fail("top task changed during: ${mainChanged.joinToString()}", Advice.MainScreenChanged)
    }

    // ---------- 10 \u5185\u7f6e\u6d4f\u89c8\u5668 ----------

    private suspend fun browser(): CheckOutcome {
        if (runCatching { WebViewCompat.getCurrentWebViewPackage(app) == null }.getOrDefault(true)) return CheckOutcome.fail("no WebView on this device", Advice.NoWebView)
        val m = metrics()
        // \u548c\u4efb\u52a1\u4e00\u6837\u5728\u4e3b\u7ebf\u7a0b\u5efa;\u5efa\u597d\u7684\u4e00\u5b9a\u8bb0\u4e0b,\u6536\u5c3e\u65f6\u5173\u6389\u3002\u8bbf\u95ee\u4e0d\u8bb0\u8fdb\u7f51\u7ad9\u5217\u8868(\u4e0d\u7ed9 registry)
        val built = withContext(NonCancellable + Dispatchers.Main) {
            runCatching {
                val host = WebHost(app, m.widthPixels, m.heightPixels, m.densityDpi)
                try {
                    val loader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(app)).build()
                    val pool = WebTabPool(app, host, assetLoaders = listOf(loader))
                    Web(host, pool, WebScreen(pool, TASK, host, SystemClock::uptimeMillis)).also { web = it }
                } catch (e: Exception) {
                    host.close()
                    throw e
                }
            }
        }
        val w = built.getOrElse { return CheckOutcome.fail("browser could not start (${it.javaClass.simpleName})", Advice.WebFailed) }
        val isArabic = AppLanguage.resources(app).configuration.locales[0].language == "ar"
        val pageUrl = if (isArabic) WEB_PAGE_AR else WEB_PAGE
        val clickedText = if (isArabic) WEB_CLICKED_AR else WEB_CLICKED
        val nav = w.screen.navigate(pageUrl, newTab = false)
        if (!nav.loaded) return CheckOutcome.fail("local page did not load (${nav.netError ?: "not loaded"})", Advice.WebFailed)
        val read = w.screen.readPage(MAX_CHARS, 0, scrollLazy = false).text
        if (!SelfCheckText.contains(read, WEB_MARKER)) return CheckOutcome.fail("page loaded but its text was not read", Advice.WebFailed)
        val snap = w.screen.snapshot()
        val button = snap.elements.firstOrNull { it.resourceId == WEB_BUTTON }
            ?: return CheckOutcome.fail("text read; button not found", Advice.WebFailed)
        w.screen.tapRef(button.ref, snap.snapshotId)
        val clicked = poll { SelfCheckText.contains(w.screen.readPage(MAX_CHARS, 0, scrollLazy = false).text, clickedText) }
        return if (clicked) CheckOutcome.pass("local page loaded, text read, button tap verified")
        else CheckOutcome.fail("text read; button tap did not change the page", Advice.WebFailed)
    }

    // ---------- 11 \u6c99\u7bb1 ----------

    private suspend fun sandbox(): CheckOutcome {
        val state = SandboxState.get(app)
        when (val st = state.status.value) {
            is SandboxStatus.Unsupported -> return CheckOutcome.skipped("not supported on ${Build.SUPPORTED_ABIS.firstOrNull() ?: "this device"}", Advice.SandboxUnsupported)
            is SandboxStatus.Ready -> Unit
            // \u4e0d\u4e3a\u81ea\u68c0\u73b0\u88c5\u8fd0\u884c\u73af\u5883(\u8981\u597d\u51e0\u5206\u949f)
            else -> return CheckOutcome.partial("runtime not prepared (${st.javaClass.simpleName})", Advice.SandboxNotPrepared)
        }
        val box = AndroidSandbox(app, state)
        // \u547d\u4ee4\u51fa\u9519(\u6bd4\u5982\u65ad\u7f51\u8fc7\u6ee4\u88c5\u4e0d\u4e0a\u88ab\u62d2)\u7167\u5b9e\u8bb0\u4e0b;\u53d6\u6d88\u7167\u5e38\u5f80\u5916\u629b
        suspend fun run(argv: List<String>): Result<CommandResult> = try {
            Result.success(box.run(SANDBOX_WORKSPACE, argv, null, COMMAND_MS) {})
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        val echo = run(listOf("sh", "-c", "echo ok"))
        val echoOk = echo.getOrNull()?.let { it.exitCode == 0 && it.output.trim() == "ok" } == true
        val py = run(listOf("python3", "-c", "print(1+1)"))
        val pyOk = py.getOrNull()?.let { it.exitCode == 0 && it.output.trim() == "2" } == true
        fun what(r: Result<CommandResult>) = r.fold(
            { if (it.timedOut) "timed out" else "exit ${it.exitCode}, ${it.durationMs} ms" }, { "error ${it.javaClass.simpleName}" },
        )
        val detail = "echo ${if (echoOk) "ok" else "failed"} (${what(echo)}), python3 ${if (pyOk) "ok" else "failed"} (${what(py)})"
        return when {
            echoOk && pyOk -> CheckOutcome.pass(detail)
            echoOk -> CheckOutcome.partial(detail, Advice.SandboxFailed)
            else -> CheckOutcome.fail(detail, Advice.SandboxFailed)
        }
    }

    // ---------- 12 \u53e6\u4e00\u4efd App ----------

    private suspend fun appCopies(): CheckOutcome {
        val sh = shell ?: return CheckOutcome.fail("no helper", Advice.SetUpPhoneControl)
        val users = withContext(Dispatchers.IO) { runCatching { sh.appCopyUsers()?.getIntArray(ShellService.KEY_COPY_USERS) }.getOrNull() }
            ?: return CheckOutcome.partial("other users could not be read", Advice.Error)
        return CheckOutcome.pass("${users.size} usable other profile(s)")
    }

    // ---------- \u6536\u5c3e ----------

    override suspend fun release() {
        withContext(NonCancellable) {
            withContext(Dispatchers.Main) {
                runCatching { SelfCheckTargetActivity.finishOpen() }
                web?.close()
                web = null
            }
            withContext(Dispatchers.IO) {
                display?.release()
                display = null
            }
            screen = null
            shell = null
            connection?.let {
                connection = null
                phone.sharedShell.release()
            }
        }
    }

    // ---------- \u5c0f\u5de5\u5177 ----------

    private fun metrics(): DisplayMetrics = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    /** \u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1;\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
    private fun mainTop(sh: IOrbitShell): Int? = runCatching { sh.topTaskId(Display.DEFAULT_DISPLAY) }.getOrNull()?.takeIf { it >= 0 }

    private suspend fun sampleMain(sh: IOrbitShell, stage: String) {
        val before = mainBefore ?: return
        val now = withContext(Dispatchers.IO) { mainTop(sh) }
        if (now != before && stage !in mainChanged) mainChanged += stage
    }

    private fun topPackage(sh: IOrbitShell, displayId: Int): String? = runCatching {
        sh.topTaskId(displayId).takeIf { it >= 0 }?.let(sh::packageOfTask)
    }.getOrNull()

    private fun isTestPageOnTop(sh: IOrbitShell, displayId: Int): Boolean =
        runCatching { sh.topActivity(displayId) }.getOrNull()?.contains(SelfCheckTargetActivity::class.java.simpleName) == true

    private suspend fun awaitFrame(d: AgentDisplay): Bitmap? {
        repeat(FRAME_TRIES) {
            d.latestFrameBitmap()?.let { return it }
            delay(POLL_MS)
        }
        return null
    }

    /** \u5b9e\u65f6\u753b\u9762(\u7f29\u5c0f\u7684\u90a3\u4e00\u4efd)\u7684\u6307\u7eb9;\u8fd8\u6ca1\u6709\u753b\u9762\u4e3a null\u3002 */
    private fun frameHash(d: AgentDisplay): Int? {
        val bmp = d.frames.value ?: return null
        return runCatching {
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            px.contentHashCode()
        }.getOrNull()
    }

    private suspend fun poll(timeoutMs: Long = VERIFY_MS, block: suspend () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (block()) return true
            delay(POLL_MS)
        }
        return block()
    }

    private fun ownContent(source: ScreenSnapshot): ScreenSnapshot? = selfCheckWindowContent(source, app.packageName)

    /**
     * \u81ea\u68c0\u9875\u4e0a\u7684\u4e00\u4e2a\u63a7\u4ef6:\u5148\u6309\u8d44\u6e90 id(\u8bfb\u5c4f\u7ed9\u7684\u662f\u77ed\u540d,\u4e5f\u8ba4\u5b8c\u6574\u5199\u6cd5\u7684\u7ed3\u5c3e),\u518d\u6309\u9875\u9762\u4e0a\u7684\u6587\u5b57(\u6709\u5b57\u7684\u63a7\u4ef6\u8bfb\u5c4f\u65f6\u4e0d\u5e26\u8d44\u6e90 id)\u3002
     * \u6587\u5b57\u548c\u81ea\u68c0\u9875\u4e00\u6837\u6309 App \u8bed\u8a00\u53d6;\u6bd4\u7684\u65f6\u5019\u4e0d\u5206\u5927\u5c0f\u5199\u3001\u4e0d\u8ba1\u8f83\u7a7a\u767d(\u89c1 [SelfCheckText])\u3002
     */
    private fun ScreenSnapshot.find(key: String): UiElement? =
        elements.firstOrNull { e -> e.resourceId?.let { it == key || it.endsWith("/$key") } == true }
            ?: elements.firstOrNull { e ->
                when (key) {
                    TITLE -> SelfCheckText.same(e.name, tr(R.string.selfcheck_target_title))
                    COUNT -> tapsText.matches(e.name)
                    BUTTON -> e.clickable && SelfCheckText.same(e.name, tr(R.string.selfcheck_target_button))
                    INPUT -> e.editable
                    TICK -> tickText.matches(e.name)
                    LIST -> e.scrollable
                    else -> false
                }
            }

    /** \u81ea\u68c0\u9875\u4e0a\u770b\u5f97\u89c1\u7684\u884c(\u6309\u4ece\u4e0a\u5230\u4e0b)\u3002 */
    private fun ScreenSnapshot.rows(): List<String> =
        elements.filter { rowText.matches(it.name) }.sortedBy { it.centerY }.map { it.name }

    /**
     * \u8bfb\u5c4f\u6ca1\u627e\u5230\u81ea\u68c0\u9875\u65f6\u5199\u8fdb\u62a5\u544a\u7684\u300c\u770b\u5230\u4e86\u4ec0\u4e48\u300d:\u662f\u81ea\u68c0\u9875\u5c31\u5199\u5305\u540d\u548c\u524d\u51e0\u4e2a\u63a7\u4ef6;\u662f\u7cfb\u7edf\u754c\u9762\u53ea\u5199\u5305\u540d\u3001\u4e2a\u6570\u548c\u63a7\u4ef6\u7684\u79cd\u7c7b\u6216 id
     * (\u7cfb\u7edf\u8bbe\u7f6e\u9876\u4e0a\u53ef\u80fd\u6709\u7528\u6237\u7684\u540d\u5b57,\u4e0d\u5199\u6587\u5b57);\u522b\u7684 App \u8fde\u5305\u540d\u90fd\u4e0d\u5199\u3002
     */
    private fun seen(snap: ScreenSnapshot): String {
        val pkg = snap.packageName
        val n = snap.elements.size
        val first = snap.elements.take(SEEN_ELEMENTS)
        return when {
            pkg == app.packageName -> "saw Orbit, $n elements: " + first.joinToString { (it.resourceId ?: it.name).take(SEEN_CHARS) }
            pkg == null -> "saw no readable window, $n elements"
            systemPackage(pkg) -> "saw $pkg, $n elements: " + first.joinToString { (it.resourceId ?: it.role).take(SEEN_CHARS) }
            else -> "saw another app, $n elements"
        }
    }

    private fun systemPackage(pkg: String): Boolean = pkg == SystemPickers.settingsPackage(app.packageManager) || runCatching {
        app.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0
    }.getOrDefault(false)

    /** \u5e26\u4e00\u4e2a\u6570\u5b57\u7684\u6587\u5b57(\u300c\u70b9\u4e86 %d \u6b21\u300d\u300c\u8ba1\u65f6 %d\u300d\u300c\u7b2c %d \u884c\u300d):\u6309 App \u8bed\u8a00\u53d6,\u7528\u6765\u8ba4\u63a7\u4ef6\u3002 */
    private fun numbered(res: Int) = SelfCheckText.Numbered(tr(res, SENTINEL), SENTINEL.toString())

    private val tapsText by lazy { numbered(R.string.selfcheck_target_taps) }
    private val tickText by lazy { numbered(R.string.selfcheck_target_tick) }
    private val rowText by lazy { numbered(R.string.selfcheck_target_row) }

    private fun UiElement.number(): Int? = Regex("\\d+").findAll(SelfCheckText.digitsToAscii(name)).lastOrNull()?.value?.toIntOrNull()

    private fun reason(r: ActionResult): String = (r as? ActionResult.Failed)?.reason ?: "not on top"

    private fun format(ms: Double) = String.format(java.util.Locale.ROOT, "%.1f", ms)

    private companion object {
        const val TASK = "self-check"
        const val SANDBOX_WORKSPACE = "self-check"
        const val SHELL_UID = 2000
        const val ROOT_UID = 0
        const val HELPER_WAIT_MS = 10_000L
        const val LATENCY_CALLS = 5
        const val SETTLE_MS = 2_000L
        const val VERIFY_MS = 2_000L
        const val POLL_MS = 100L
        const val FRAME_TRIES = 20
        const val BLANK_SPREAD = 8
        const val BACK_TRIES = 2
        /** \u8fde\u6536\u8d77\u8f93\u5165\u6cd5\u5728\u5185\u6700\u591a\u6309\u8fd9\u4e48\u591a\u4e0b\u3002 */
        const val BACK_MAX_PRESSES = 5
        const val ALIVE_MS = 15_000L
        const val ALIVE_STEP_MS = 500L
        /** \u8fd9\u4e48\u4e45\u753b\u9762\u4e00\u70b9\u6ca1\u53d8\u5c31\u7b97\u505c\u4e86(\u9875\u9762\u4e0a\u7684\u6570\u5b57\u6bcf 250 \u6beb\u79d2\u8df3\u4e00\u6b21)\u3002 */
        const val STALL_MS = 3_000L
        const val COMMAND_MS = 8_000L
        const val MAX_CHARS = 4_000
        const val SETTINGS_IN_USE = "Settings is open on the main screen, so it was not opened"
        const val SETTINGS_ON_MAIN = "Settings opened on the main screen"
        /** \u8ba4\u7cfb\u7edf\u8bbe\u7f6e\u7684\u641c\u7d22\u5165\u53e3:\u6309\u8d44\u6e90 id \u7684\u672b\u6bb5,\u6216\u6309\u5165\u53e3\u540d\u5b57(\u4e2d\u82f1\u6587)\u3002 */
        val SETTINGS_SEARCH_IDS = setOf("search", "search_icon", "search_action_bar_title", "search_button")
        val SETTINGS_SEARCH_LABELS = setOf("Search", "Search settings", "\u641c\u7d22", "\u641c\u7d22\u8bbe\u7f6e", "\u641c\u5c0b", "\u641c\u5c0b\u8a2d\u5b9a")
        /** \u7184\u5c4f\u81ea\u68c0:\u5524\u9192\u9501\u4e0a\u9650(\u4e0d\u70b9\u4eae\u4e3b\u5c4f)\u3001\u7b49\u7184\u5c4f\u9501\u5b9a\u7684\u8d85\u65f6\u3001\u5404\u9636\u6bb5\u7684\u603b\u9884\u7b97\u3002 */
        const val SCREEN_OFF_WAKE_LOCK_MS = 90_000L
        const val SCREEN_OFF_READY_MS = 45_000L
        const val SCREEN_OFF_STAGES_MS = 35_000L

        const val COUNT = "selfcheck_count"
        const val BUTTON = "selfcheck_button"
        const val INPUT = "selfcheck_input"
        const val TICK = "selfcheck_tick"
        const val LIST = "selfcheck_list"
        const val TITLE = "selfcheck_title"
        val EXPECTED = listOf(TITLE, COUNT, BUTTON, INPUT, TICK, LIST)
        const val ASCII = "Orbit 123"
        const val CHINESE = "\u4f60\u597d\u7c73\u5361"
        const val SENTINEL = 987_654_321
        /** \u8bfb\u5c4f\u4e00\u9879\u7b49\u81ea\u68c0\u9875\u51fa\u73b0\u6700\u591a\u8fd9\u4e48\u4e45\u3002 */
        const val PAGE_WAIT_MS = 5_000L
        const val SEEN_ELEMENTS = 5
        const val SEEN_CHARS = 24

        const val WEB_PAGE = "https://appassets.androidplatform.net/assets/selfcheck/page.html"
        const val WEB_PAGE_AR = "https://appassets.androidplatform.net/assets/selfcheck/page-ar.html"
        const val WEB_MARKER = "SELFCHECK-READ-OK"
        const val WEB_BUTTON = "#selfcheck-button"
        const val WEB_CLICKED = "Clicked 1"
        const val WEB_CLICKED_AR = "عدد النقرات: 1"
    }
}

internal data class SelfCheckWindowRead(
    val content: ScreenSnapshot?,
    val missing: List<String>,
    val wrongAppOnTop: Boolean,
) {
    val ready: Boolean get() = content != null && missing.isEmpty() && !wrongAppOnTop
}

/**
 * \u628a\u5408\u5e76\u8bfb\u5c4f\u7ed3\u679c\u6536\u7a84\u5230 Orbit \u81ea\u5df1\u7684\u5e94\u7528\u7a97\u53e3,\u518d\u68c0\u67e5\u63a7\u4ef6\u3002\u53ea\u6709 Orbit \u4ecd\u662f\u6700\u4e0a\u5c42\u4efb\u52a1\u65f6,
 * \u7cfb\u7edf\u5e94\u7528\u7684\u8986\u76d6\u7a97\u53e3\u624d\u4e0d\u5f71\u54cd\u81ea\u68c0;\u5b8c\u6574\u7cfb\u7edf\u5e94\u7528\u6709\u81ea\u5df1\u7684\u9876\u5c42\u4efb\u52a1,\u4ecd\u7b97\u5207\u8d70\u3002
 */
internal fun readSelfCheckWindow(
    screen: ScreenSnapshot,
    packageName: String,
    topTaskPackage: String?,
    expected: List<String>,
    isSystemPackage: (String) -> Boolean,
    find: ScreenSnapshot.(String) -> UiElement?,
): SelfCheckWindowRead {
    val content = selfCheckWindowContent(screen, packageName)
    val missing = expected.filter { key -> content?.let { it.find(key) } == null }
    val top = screen.packageName
    val wrongApp = when {
        topTaskPackage != null && topTaskPackage != packageName -> true
        top == null || top == packageName -> false
        !isSystemPackage(top) -> true
        // \u4efb\u52a1\u5f52\u5c5e\u8bfb\u4e0d\u5230\u65f6\u4e0d\u80fd\u628a\u7cfb\u7edf\u7a97\u53e3\u8ba4\u5b9a\u4e3a\u8986\u76d6\u5c42,\u4fdd\u6301\u5931\u8d25\u3002
        else -> topTaskPackage != packageName
    }
    return SelfCheckWindowRead(content, missing, wrongApp)
}

/** \u539f\u59cb\u5feb\u7167\u7684\u7f16\u53f7\u4e0d\u53d8,\u53ea\u628a\u5143\u7d20\u548c\u7a97\u53e3\u6811\u6536\u7a84\u5230\u6307\u5b9a App \u7684\u5e94\u7528\u7a97\u53e3\u3002 */
internal fun selfCheckWindowContent(screen: ScreenSnapshot, packageName: String): ScreenSnapshot? {
    val ownWindows = screen.windows.filter { it.type == "application" && it.packageName == packageName }
    if (ownWindows.isEmpty()) return null
    val refs = buildSet {
        fun visit(nodes: List<UiTreeNode>) {
            for (node in nodes) {
                node.ref?.let(::add)
                visit(node.children)
            }
        }
        ownWindows.forEach { visit(it.nodes) }
    }
    return screen.copy(
        packageName = packageName,
        elements = screen.elements.filter { it.ref in refs },
        windows = ownWindows,
    )
}
