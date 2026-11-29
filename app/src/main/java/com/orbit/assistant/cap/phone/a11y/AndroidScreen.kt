package com.orbit.assistant.cap.phone.a11y

import android.accounts.AccountManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.core.cap.phone.GesturePacing
import com.orbit.assistant.core.cap.phone.TypingPacing
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.media.ShareableFile
import com.orbit.assistant.core.screen.uistate.APP_IN_USE_BY_OTHER_TASK
import com.orbit.assistant.core.screen.uistate.AppWait
import com.orbit.assistant.core.screen.uistate.AppCopy
import com.orbit.assistant.core.screen.uistate.AppProfiles
import com.orbit.assistant.core.screen.uistate.LaunchChoice
import com.orbit.assistant.core.screen.uistate.LaunchChooser
import com.orbit.assistant.core.screen.uistate.OpenedElsewhere
import com.orbit.assistant.core.screen.uistate.UnseenField
import com.orbit.assistant.core.screen.uistate.normalize
import com.orbit.assistant.core.screen.uistate.Relocation
import com.orbit.assistant.core.screen.uistate.ScreenCheck
import com.orbit.assistant.core.screen.uistate.ScreenDiagnosis
import com.orbit.assistant.core.screen.uistate.ScreenFacts
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenEvent
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.VisibleTextLine
import com.orbit.assistant.core.screen.uistate.SystemCommandResult
import com.orbit.assistant.core.screen.uistate.SystemAction
import com.orbit.assistant.core.screen.uistate.SystemActionResult
import com.orbit.assistant.core.screen.uistate.WheelOutcome
import com.orbit.assistant.cap.phone.shell.AsciiTextKeys
import com.orbit.assistant.cap.phone.shell.SystemIntents
import com.orbit.assistant.core.screen.visual.FrameGrid
import com.orbit.assistant.core.screen.uistate.Verification
import com.orbit.assistant.core.screen.uistate.TextField
import com.orbit.assistant.core.screen.uistate.typeAndVerify
import com.orbit.assistant.core.screen.uistate.relocate
import com.orbit.assistant.core.screen.uistate.RELOCATE_MAX_SHIFT
import com.orbit.assistant.core.screen.uistate.BackAffordance
import com.orbit.assistant.cap.phone.display.FrameMath
import com.orbit.assistant.cap.phone.display.LazyAgentDisplay
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.cap.phone.shell.MainScreenWatch
import com.orbit.assistant.cap.phone.shell.ShellService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.Lock
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * [ScreenPort] \u7684\u5b89\u5353\u5b9e\u73b0:\u8bfb Agent \u865a\u62df\u5c4f\u7684\u65e0\u969c\u788d\u7a97\u53e3,\u5728\u8fd9\u5757\u5c4f\u4e0a\u64cd\u4f5c\u3002
 * \u6bcf\u4e2a\u52a8\u4f5c\u4e4b\u540e\u7b49\u754c\u9762\u5b89\u9759\u4e0b\u6765,\u7528\u63a7\u4ef6\u6811\u6307\u7eb9(\u8f85\u4ee5\u753b\u9762)\u6838\u5b9e\u6709\u6ca1\u6709\u751f\u6548,\u5e76\u68c0\u67e5\u524d\u53f0\u662f\u5426\u88ab\u522b\u7684 App \u5207\u8d70\u3002
 * \u865a\u62df\u5c4f\u7528\u5230\u65f6\u624d\u5efa(\u7b2c\u4e00\u6b21 launch_app,\u6216\u7cfb\u7edf\u547d\u4ee4\u3001\u4e8b\u4ef6\u5de5\u5177):\u6ca1\u5efa\u4e4b\u524d\u8bfb\u5c4f\u662f\u4e00\u5757\u7a7a\u5c4f,\u5176\u4f59\u52a8\u4f5c\u5931\u8d25 [NO_APP_OPEN],\u8fd9\u4e9b\u52a8\u4f5c\u81ea\u5df1\u4e0d\u4f1a\u53bb\u5efa\u5c4f\u3002
 * \u5c4f\u5efa\u597d\u4e0d\u7b49\u4e8e\u6253\u5f00\u8fc7 App:\u53ea\u8dd1\u7cfb\u7edf\u547d\u4ee4\u7684\u4efb\u52a1\u5c4f\u4e0a\u662f\u7a7a\u7684\u3002
 */
class AndroidScreen(
    internal val a11y: ScreenAccessibility,
    internal val shell: IOrbitShell,
    internal val display: LazyAgentDisplay,
    /** \u526a\u8d34\u677f\u6682\u65f6\u6362\u6210 Orbit \u7684\u6587\u5b57\u65f6\u4e3a true,\u8fd8\u539f\u540e\u4e3a false;\u4efb\u52a1\u670d\u52a1\u636e\u6b64\u8bb0\u4e0b,\u8fdb\u7a0b\u610f\u5916\u7ed3\u675f\u540e\u4e0b\u6b21\u542f\u52a8\u8fd8\u539f\u3002 */
    internal val clipHeld: (Boolean) -> Unit = {},
    /** \u526a\u8d34\u677f\u662f\u5168\u5c40\u7684:\u51e0\u4e2a\u4efb\u52a1\u540c\u65f6\u8dd1\u65f6\u7c98\u8d34\u515c\u5e95\u5171\u7528\u4e00\u628a\u9501\u3002 */
    internal val clipLock: Lock = ReentrantLock(),
    /** \u5e76\u884c\u4efb\u52a1\u65f6\u4e3a true:\u6253\u5f00 App \u524d\u5148\u67e5\u5b83\u662f\u4e0d\u662f\u6b63\u5728 Orbit \u7684\u53e6\u4e00\u5757\u5c4f\u4e0a\u7ed9\u522b\u7684\u4efb\u52a1\u7528\u3002 */
    internal val checkOtherTasks: Boolean = false,
    /** \u5e76\u884c\u4efb\u52a1\u65f6\u66ff\u672c\u4efb\u52a1\u5360\u4e0b\u8fd9\u4e2a\u5305;\u522b\u7684\u4efb\u52a1\u5df2\u5360\u7740(\u4e14\u8fd8\u5728\u7528)\u65f6\u8fd4\u56de false\u3002 */
    internal val reserve: (String) -> Boolean = { true },
    /** \u540c [reserve],\u5360\u7684\u662f\u88c5\u5728\u53e6\u4e00\u4efd\u7528\u6237(\u7528\u6237\u7f16\u53f7)\u91cc\u7684\u90a3\u4efd:\u548c\u672c\u6765\u90a3\u4efd\u5206\u5f00\u5360,\u4e24\u4e2a\u4efb\u52a1\u80fd\u5404\u7528\u4e00\u4efd\u3002 */
    internal val reserveCopy: (String, Int) -> Boolean = { _, _ -> true },
    /** \u6362\u526a\u8d34\u677f\u6210\u529f\u540e\u4ea4\u51fa\u7528\u6237\u539f\u6765\u7684\u6587\u5b57\u548c Orbit \u653e\u8fdb\u53bb\u7684\u6587\u5b57,\u4f9b\u52a0\u5bc6\u7559\u5e95(\u8fdb\u7a0b\u88ab\u6740\u540e\u636e\u6b64\u8fd8\u539f)\u3002 */
    internal val clipSaved: (original: String, ours: String) -> Unit = { _, _ -> },
    /** App \u6b64\u523b\u5728\u7528\u6237\u624b\u4e0a(\u63a5\u7ba1\u4e2d):\u8fd9\u65f6\u4e3b\u5c4f\u4e0a\u5f00\u51fa\u4ec0\u4e48\u90fd\u662f\u7528\u6237\u7684\u4e8b,\u4e0d\u53bb\u632a\u3002 */
    internal val handedOver: () -> Boolean = { false },
    /** \u624b\u52bf\u7684\u8282\u594f:\u843d\u6307\u524d\u7684\u505c\u987f\u3001\u6309\u4f4f\u65f6\u957f\u3001\u843d\u70b9\u504f\u5dee\u3001\u6ed1\u52a8\u7684\u5f27\u7ebf\u548c\u5feb\u6162(\u89c1 [GesturePacing])\u3002 */
    internal val pacing: GesturePacing = GesturePacing.human(),
    /** \u5728\u8fd9\u4e2a\u5305\u540d\u7684 App \u91cc\u6253\u5b57\u7684\u8282\u594f(\u89c1 [TypingPacing]);\u9ed8\u8ba4\u4e00\u6b21\u5199\u5165\u5168\u6587\u3002 */
    internal val typing: (String?) -> TypingPacing = { TypingPacing.Instant },
    /** \u53d1\u51fa\u542f\u52a8\u4e4b\u524d:\u8981\u5f00\u7684\u662f [packageName](\u88c5\u5728 [user] \u90a3\u4efd\u7528\u6237\u91cc\u7684;null \u4e3a\u672c\u6765\u90a3\u4efd)\u3002\u4efb\u52a1\u670d\u52a1\u636e\u6b64\u5148\u9759\u4e0a,\u5f00\u5934\u5c31\u6ca1\u58f0\u3002 */
    internal val beforeOpen: (packageName: String, user: Int?) -> Unit = { _, _ -> },
    /** \u542f\u52a8\u88ab\u62d2\u3001\u6ca1\u5f00\u51fa\u6765:\u64a4\u56de [beforeOpen] \u63d0\u524d\u505a\u7684\u3002 */
    internal val notOpened: (packageName: String, user: Int?) -> Unit = { _, _ -> },
    override val appAccess: com.orbit.assistant.core.device.access.AppAccessPolicy = com.orbit.assistant.core.device.access.AppAccessPolicy.ALLOW,
    /** \u628a\u5de5\u4f5c\u533a\u91cc\u7684\u97f3\u9891\u53d8\u6210\u53ef\u5206\u4eab\u7684 content URI;\u4e3a\u7a7a\u65f6\u8fd9\u4e2a\u5c4f\u4e0d\u652f\u6301\u97f3\u9891\u5206\u4eab\u3002 */
    internal val shareAudioFile: (suspend (path: String) -> ShareableFile?)? = null,
    /** \u628a\u5de5\u4f5c\u533a\u91cc\u7684\u56fe\u7247\u53d8\u6210\u53ef\u5206\u4eab\u7684 content URI;\u4e3a\u7a7a\u65f6\u8fd9\u4e2a\u5c4f\u4e0d\u652f\u6301\u56fe\u7247\u5206\u4eab\u3002 */
    internal val shareImageFile: (suspend (path: String) -> ShareableFile?)? = null,
    /** \u628a\u5de5\u4f5c\u533a\u91cc\u7684\u89c6\u9891\u53d8\u6210\u53ef\u5206\u4eab\u7684 content URI;\u4e3a\u7a7a\u65f6\u8fd9\u4e2a\u5c4f\u4e0d\u652f\u6301\u89c6\u9891\u5206\u4eab\u3002 */
    internal val shareVideoFile: (suspend (path: String) -> ShareableFile?)? = null,
    /** \u5e76\u884c\u4efb\u52a1\u65f6:\u6309\u5360\u7528\u767b\u8bb0,\u672c\u4efb\u52a1\u6b64\u523b\u80fd\u4e0d\u80fd\u5360\u8fd9\u4e2a\u5305([user] \u90a3\u4efd;null \u4e3a\u672c\u6765\u90a3\u4efd)\u3002\u53ea\u67e5\u4e0d\u5360\u3002 */
    internal val appFree: (packageName: String, user: Int?) -> Boolean = { _, _ -> true },
    /**
     * \u5e76\u884c\u4efb\u52a1\u65f6:\u7b49\u522b\u7684\u4efb\u52a1\u653e\u5f00\u8fd9\u4e2a\u5305,\u6700\u591a\u90a3\u4e48\u4e45;[free] \u662f\u5b8c\u6574\u7684\u5224\u65ad(\u522b\u7684\u5c4f\u4e0a\u6ca1\u6709\u5b83\u3001\u767b\u8bb0\u91cc\u4e5f\u6ca1\u4eba\u5360)\u3002
     * \u4efb\u52a1\u670d\u52a1\u636e\u6b64\u767b\u8bb0\u300c\u8c01\u5728\u7b49\u8c01\u300d\u3001\u8ba4\u51fa\u4e92\u76f8\u7b49,\u7b49\u7684\u65f6\u5019\u754c\u9762\u5199\u300c\u7b49\u53e6\u4e00\u4e2a\u4efb\u52a1\u7528\u5b8c\u67d0 App\u300d\u3002
     */
    internal val awaitApp: suspend (packageName: String, user: Int?, timeoutMs: Long, free: suspend () -> Boolean) -> AppWait =
        { _, _, _, _ -> AppWait.Unsupported },
) : ScreenPort {
    /** \u5c4f\u8fd8\u6ca1\u5efa\u65f6\u4e3a -1;\u53ea\u5728\u786e\u8ba4\u5c4f\u5df2\u5efa\u597d\u4e4b\u540e\u7528\u3002 */
    internal val displayId get() = display.current?.displayId ?: -1
    /** \u5c4f\u5df2\u7ecf\u5efa\u597d(\u4e0d\u7b49\u4e8e\u6253\u5f00\u8fc7 App)\u3002 */
    internal val hasDisplay get() = display.current != null
    internal val screenWidth get() = display.current?.width ?: display.width
    internal val screenHeight get() = display.current?.height ?: display.height
    internal val ids = NodeIds()

    /** \u6700\u8fd1\u4e00\u6b21 launch_app \u6210\u529f\u6253\u5f00\u7684\u5305,\u7528\u4e8e\u5224\u65ad\u662f\u5426\u88ab\u5207\u8d70\u3002 */
    @Volatile internal var targetPackage: String? = null

    /** \u6700\u8fd1\u4e00\u6b21\u6253\u5f00 App \u65f6\u7cfb\u7edf\u95ee\u300c\u6253\u5f00\u54ea\u4e00\u4e2a\u300d\u7684\u90a3\u4e2a\u7a97\u53e3\u6240\u5728\u7684\u5305:\u5b83\u5728\u524d\u53f0\u4e0d\u7b97\u88ab\u5207\u8d70\u3002 */
    @Volatile internal var chooserPackage: String? = null

    /**
     * Agent \u6b63\u5728\u7528\u7684 App \u53ca\u5176\u4efb\u52a1\u7f16\u53f7(\u6253\u5f00\u65f6\u4e0d\u5728\u6700\u4e0a\u9762\u5219\u4e3a -1);\u4efb\u52a1\u670d\u52a1\u636e\u6b64\u9759\u97f3\u3001\u76d1\u89c6\u662f\u5426\u88ab\u632a\u8d70\u3002
     * [userId] \u662f\u90a3\u4e2a\u4efb\u52a1\u6240\u5c5e\u7684\u7528\u6237(\u88c5\u4e86\u4e24\u4efd\u65f6\u5206\u5f97\u51fa\u662f\u54ea\u4e00\u4efd);\u8bfb\u4e0d\u5230\u4e3a -1\u3002
     */
    data class TargetApp(val packageName: String, val taskId: Int, val userId: Int = -1)

    internal val _target = MutableStateFlow<TargetApp?>(null)
    val target: StateFlow<TargetApp?> = _target.asStateFlow()

    internal val systemPickers: Set<String> by lazy { SystemPickers.resolve(a11y.packageManager) }

    /** \u7cfb\u7edf\u8bbe\u7f6e\u6240\u5728\u7684\u5305(\u6309 Settings.ACTION_SETTINGS \u89e3\u6790):\u76ee\u6807 App \u5728\u81ea\u5df1\u4efb\u52a1\u91cc\u6253\u5f00\u7684\u8bbe\u7f6e\u9875\u4e0d\u7b97\u88ab\u5207\u8d70\u3002 */
    internal val settingsPackage: String? by lazy { SystemPickers.settingsPackage(a11y.packageManager) }

    // ---------- \u8bfb\u5c4f / \u622a\u56fe / \u4e8b\u4ef6 ----------

    /** \u8bfb\u5c4f / \u622a\u56fe / \u4e8b\u4ef6\u7684\u5b50\u5bf9\u8c61,\u89c1 [ScreenCapture]\u3002 */
    internal val capture = ScreenCapture(this)

    internal fun windows() = capture.windows()
    internal fun read() = capture.read()
    internal fun treeHash() = capture.treeHash()

    suspend fun accessPackages(): List<String?> = capture.accessPackages()
    suspend fun ensureDisplay() { capture.ensureDisplay() }

    override suspend fun snapshot(): ScreenSnapshot = capture.snapshot()
    override suspend fun peek(): ScreenSnapshot = capture.peek()
    internal suspend fun smsSnapshot(register: Boolean): ScreenSnapshot = capture.smsSnapshot(register)
    internal fun foregroundTaskPackage(): String? = capture.foregroundTaskPackage()
    fun foregroundApps(): Flow<TargetApp> = capture.foregroundApps()
    override suspend fun screenshotPng(): ByteArray? = capture.screenshotPng()
    internal fun frameServable(): Boolean = capture.frameServable()
    internal suspend fun awaitFrameAfter(startedAt: Long) = capture.awaitFrameAfter(startedAt)
    override suspend fun readVisibleText(): List<VisibleTextLine>? = capture.readVisibleText()
    override suspend fun frameGrid(): FrameGrid? = capture.frameGrid()
    override suspend fun checkScreen(): ScreenCheck = capture.checkScreen()
    override suspend fun waitStable(timeoutMs: Long): Boolean = capture.waitStable(timeoutMs)
    override suspend fun awaitChange(timeoutMs: Long): Boolean = capture.awaitChange(timeoutMs)
    override suspend fun waitFor(condition: String, value: String?, timeoutMs: Long): Boolean = capture.waitFor(condition, value, timeoutMs)
    internal fun containsText(node: com.orbit.assistant.core.screen.uistate.UiTreeNode, text: String): Boolean = capture.containsText(node, text)
    override suspend fun nextEvent(kind: String, packageName: String?, timeoutMs: Long): ScreenEvent? = capture.nextEvent(kind, packageName, timeoutMs)
    override suspend fun watchEvents(kind: String, packageName: String?, durationMs: Long, maxEvents: Int): List<ScreenEvent> = capture.watchEvents(kind, packageName, durationMs, maxEvents)


    /** \u6700\u8fd1\u4e00\u6b21\u542f\u52a8\u5f00\u59cb\u7684\u5355\u8c03\u65f6\u949f\u65f6\u523b\uff08\u7eb3\u79d2\uff09\uff0c\u4e0e\u865a\u62df\u5c4f\u751f\u4ea7\u8005\u7684\u5e27\u65f6\u95f4\u6233\u6bd4\u8f83\u3002 */
    @Volatile internal var frameGuardSince: Long? = null


    // ---------- \u52a8\u4f5c ----------

    /** \u70b9 / \u6ed1 / \u6eda / \u8fd4\u56de\u7b49\u52a8\u4f5c,\u89c1 [ScreenActions]\u3002 */
    internal val actions = ScreenActions(this)

    override suspend fun systemCommand(command: String): SystemCommandResult? = actions.systemCommand(command)
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult = actions.tapRef(ref, snapshotId)
    override suspend fun tapXY(x: Int, y: Int): ActionResult = actions.tapXY(x, y)
    override suspend fun doubleTapRef(ref: String, snapshotId: String): ActionResult = actions.doubleTapRef(ref, snapshotId)
    override suspend fun doubleTapXY(x: Int, y: Int): ActionResult = actions.doubleTapXY(x, y)
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): ActionResult = actions.swipe(x1, y1, x2, y2, durationMs)
    override suspend fun gesture(paths: List<List<Pair<Int, Int>>>, durationMs: Long): ActionResult = actions.gesture(paths, durationMs)
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean): ActionResult = actions.scroll(ref, snapshotId, down)
    override suspend fun idleScroll(fraction: Double): Boolean = actions.idleScroll(fraction)
    override suspend fun back(): ActionResult = actions.back()
    override suspend fun pressKey(keyCode: Int): ActionResult = actions.pressKey(keyCode)


    /** \u6253\u5b57 / \u7c98\u8d34 / \u6e05\u7a7a,\u89c1 [TextInput]\u3002 */
    internal val textInput = TextInput(this)

    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult = textInput.typeText(ref, snapshotId, text)

    override suspend fun clearText(ref: String?, snapshotId: String?): ActionResult = textInput.clearText(ref, snapshotId)

    override suspend fun typeAt(x: Int, y: Int, text: String): ActionResult = textInput.typeAt(x, y, text)

    override suspend fun clearAt(x: Int, y: Int): ActionResult = textInput.clearAt(x, y)

    fun keyboardUp(): Boolean = textInput.keyboardUp()


    /** \u77ed\u4fe1\u767b\u5f55,\u89c1 [SmsLogin]\u3002 */
    internal val smsLogin = SmsLogin(this)

    suspend fun prepareSmsLogin(p: com.orbit.assistant.core.cap.phone.sms.SmsLoginProfile, authorize: (() -> Boolean) -> Boolean): Boolean = smsLogin.prepareSmsLogin(p, authorize)
    suspend fun submitSmsLogin(p: com.orbit.assistant.core.cap.phone.sms.SmsLoginProfile, code: CharArray, authorize: (() -> Boolean) -> Boolean): Boolean = smsLogin.submitSmsLogin(p, code, authorize)
    suspend fun smsLoginOutcome(p: com.orbit.assistant.core.cap.phone.sms.SmsLoginProfile, code: CharArray): com.orbit.assistant.core.cap.phone.sms.SmsLoginOutcome = smsLogin.smsLoginOutcome(p, code)
    suspend fun fillSmsLoginCode(p: com.orbit.assistant.core.cap.phone.sms.SmsLoginProfile, code: CharArray, authorize: (() -> Boolean) -> Boolean): Boolean = smsLogin.fillSmsLoginCode(p, code, authorize)
    suspend fun requestSmsLoginCode(p: com.orbit.assistant.core.cap.phone.sms.SmsLoginProfile, authorize: (() -> Boolean) -> Boolean): Boolean = smsLogin.requestSmsLoginCode(p, authorize)


    /**
     * \u542f\u52a8\u5230\u865a\u62df\u5c4f;[cold] \u65f6\u5148\u7ed3\u675f\u8fdb\u7a0b,\u56de\u5230 App \u7684\u521d\u59cb\u9875\u9762\u3002\u7528\u6237\u6b63\u5728\u4e3b\u5c4f\u7528\u8fd9\u4e2a App \u65f6\u4e0d\u542f\u52a8\u4e5f\u4e0d\u7ed3\u675f\u5b83,
     * \u7a0d\u7b49\u540e\u91cd\u8bd5,\u4ecd\u4e0d\u884c\u5c31\u4ea4\u7ed9 Agent \u53bb\u6682\u505c\u6216\u8bf7\u7528\u6237\u63a5\u7ba1\u3002\u865a\u62df\u5c4f\u5728\u8fd9\u91cc\u7b2c\u4e00\u6b21\u7528\u5230\u65f6\u624d\u5efa\u3002
     */
    // ---------- \u6253\u5f00 / \u5206\u4eab / \u94fe\u63a5 ----------

    /** \u6253\u5f00 App / \u5206\u4eab / \u94fe\u63a5,\u89c1 [AppOpening]\u3002 */
    internal val opening = AppOpening(this)

    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult = opening.openApp(packageName, cold)
    override suspend fun openAppCopy(packageName: String, userId: Int, cold: Boolean): ActionResult = opening.openAppCopy(packageName, userId, cold)
    override suspend fun awaitAppFree(packageName: String, userId: Int?, timeoutMs: Long): AppWait = opening.awaitAppFree(packageName, userId, timeoutMs)
    override suspend fun shareText(packageName: String, text: String): ActionResult = opening.shareText(packageName, text)
    override suspend fun shareAudio(packageName: String, path: String, text: String?): ActionResult = opening.shareAudio(packageName, path, text)
    override val canShareAudio: Boolean get() = opening.canShareAudio
    override suspend fun shareImage(packageName: String, path: String, text: String?): ActionResult = opening.shareImage(packageName, path, text)
    override val canShareImage: Boolean get() = opening.canShareImage
    override suspend fun shareVideo(packageName: String, path: String, text: String?): ActionResult = opening.shareVideo(packageName, path, text)
    override val canShareVideo: Boolean get() = opening.canShareVideo
    suspend fun openOwnPage(intent: Intent): ActionResult = opening.openOwnPage(intent)

    /**
     * \u6253\u5f00\u94fe\u63a5\u6216\u8bbe\u7f6e\u9875\u3002\u548c [openApp] \u4e00\u6837\u7b2c\u4e00\u6b21\u7528\u65f6\u624d\u5efa\u5c4f;\u7528\u6237\u5728\u4e3b\u5c4f\u7528\u7740\u90a3\u4e2a App \u65f6\u4e0d\u6253\u5f00\u3002
     * \u8bbe\u7f6e\u9875\u9884\u671f\u843d\u5728\u7cfb\u7edf\u8bbe\u7f6e\u6240\u5728\u7684\u5305,\u6307\u5b9a\u4e86 App \u7684\u843d\u5728\u90a3\u4e2a App;\u843d\u5230\u522b\u5904(\u7cfb\u7edf\u9009\u62e9\u5668\u3001\u8df3\u8f6c\u9875)\u7167\u6837\u6210\u529f,\u5e26\u63d0\u793a\u3002
     */
    override suspend fun openLink(action: String?, uri: String?, packageName: String?): ActionResult = withContext(Dispatchers.IO) {
        // \u6307\u5b9a\u4e86 App \u7684\u7531\u5e94\u7528\u8bbf\u95ee\u8fb9\u754c\u770b\u8fc7;\u6ca1\u6307\u5b9a\u7684,\u540d\u5355\u975e\u7a7a\u65f6\u5728\u8fd9\u91cc\u6311\u4e00\u4e2a\u6ca1\u88ab\u7981\u7528\u7684\u63a5\u624b
        val pinned = packageName ?: allowedLinkHandler(action, uri)
        val id = display.get().displayId
        val expected = pinned ?: settingsPackage.takeIf { action != null }
        if (checkOtherTasks && expected != null && !reserve(expected)) return@withContext IN_USE_BY_OTHER
        val before = ScreenReader.topPackage(windows())
        val beforeTree = treeHash()
        val startedAt = System.nanoTime()
        // \u4e8b\u5148\u77e5\u9053\u7531\u8c01\u6253\u5f00\u7684(\u6307\u5b9a\u4e86 App\u3001\u8bbe\u7f6e\u9875\u3001\u53ea\u6709\u4e00\u4e2a App \u63a5\u7684\u94fe\u63a5):\u542f\u52a8\u524d\u5148\u9759\u4e0a
        val early = expected ?: linkHandler(action, uri)
        early?.let { beforeOpen(it, null) }
        val code = shell.startView(id, action, uri, pinned)
        if (code != ShellService.START_OK) early?.let { notOpened(it, null) }
        when (code) {
            ShellService.START_OK -> Unit
            ShellService.START_IN_USE_ON_MAIN -> return@withContext ActionResult.Failed("app_in_use_by_user")
            ShellService.START_IN_USE_BY_OTHER -> return@withContext IN_USE_BY_OTHER
            ShellService.START_UNRESOLVED -> return@withContext ActionResult.Failed("link_unresolved")
            ShellService.START_INVALID_LINK -> return@withContext ActionResult.Failed("invalid_link")
            else -> return@withContext ActionResult.Failed("launch_failed")
        }
        // \u94fe\u63a5\u53ef\u80fd\u843d\u5230\u53e6\u4e00\u4e2a App\u3001\u7cfb\u7edf\u9009\u62e9\u5668\u6216\u540c App \u7684\u65b0\u9875\u9762,\u540c\u6837\u4e0d\u80fd\u628a\u542f\u52a8\u524d\u7684\u5e27\u4ea4\u51fa\u53bb\u3002
        frameGuardSince = startedAt
        fun landed(): Boolean {
            val top = ScreenReader.topPackage(windows())
            return if (expected != null) top == expected else top != null && (top != before || treeHash() != beforeTree)
        }
        val deadline = SystemClock.uptimeMillis() + LAUNCH_WAIT_MS
        while (!landed() && SystemClock.uptimeMillis() < deadline) delay(POLL_MS)
        waitStable(SETTLE_CAP_MS)
        val top = ScreenReader.topPackage(windows())
        val changed = top != before || treeHash() != beforeTree
        if (changed) awaitFrameAfter(startedAt) else frameGuardSince = null
        // \u53ea\u8ba4\u771f\u6b63\u6253\u5f00\u94fe\u63a5\u7684 App:\u843d\u5728\u7cfb\u7edf\u9009\u62e9\u5668\u6216\u522b\u5904\u65f6\u4e0d\u628a\u5b83\u5f53\u6210\u76ee\u6807
        val opened = top?.takeIf { if (expected != null) it == expected else it !in systemPickers }
        if (opened != null) {
            // \u4e8b\u5148\u4e0d\u77e5\u9053\u7531\u8c01\u6253\u5f00\u7684\u94fe\u63a5,\u843d\u5730\u540e\u518d\u5360;\u5360\u4e0d\u5230\u4e5f\u4e0d\u64a4\u56de(\u5916\u58f3\u90a3\u8fb9\u5df2\u67e5\u8fc7\u522b\u7684\u5c4f)
            if (checkOtherTasks) reserve(opened)
            targetPackage = opened
            requestedUser = null
            val task = shell.topTaskId(displayId)
            _target.value = TargetApp(opened, task, userOf(task))
        }
        ok(hint = if (expected != null && top != expected) hintLinkElsewhere(top, expected) else null)
    }

    /**
     * \u7981\u7528\u540d\u5355\u975e\u7a7a\u3001\u94fe\u63a5\u6ca1\u6307\u5b9a App \u65f6\u7531\u8c01\u6253\u5f00:\u7cfb\u7edf\u9ed8\u8ba4\u7684\u90a3\u4e2a\u6ca1\u88ab\u7981\u7528\u5c31\u7528\u5b83,\u4e0d\u7136\u7528\u7b2c\u4e00\u4e2a\u6ca1\u88ab\u7981\u7528\u7684;\u80fd\u63a5\u7684\u5168\u88ab\u7981\u7528\u5c31\u62d2\u7edd\u3002
     * \u540d\u5355\u4e3a\u7a7a\u3001\u6216\u6ca1\u6709 App \u80fd\u63a5\u65f6\u4e3a null(\u7167\u5e38\u4ea4\u7ed9\u7cfb\u7edf,\u4e0d\u591a\u67e5\u4e00\u6b21)\u3002
     */
    internal fun allowedLinkHandler(action: String?, uri: String?): String? {
        val access = appAccess.current()
        if (access.blocked.isEmpty()) return null
        val intent = Intent(action ?: Intent.ACTION_VIEW).apply {
            uri?.let { data = android.net.Uri.parse(it) }
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        val pm = a11y.packageManager
        val candidates = runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }.distinct() }
            .getOrDefault(emptyList())
        if (candidates.isEmpty()) return null
        val allowed = candidates.filter { access.denial(it) == null }
        if (allowed.isEmpty()) access.denial(candidates.first())?.let { throw it }
        val default = runCatching { pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
        return default?.takeIf { it in allowed } ?: allowed.first()
    }

    /** \u6ca1\u6307\u5b9a App \u7684\u94fe\u63a5\u7531\u8c01\u6253\u5f00:\u7cfb\u7edf\u76f4\u63a5\u5b9a\u4e0b\u7684\u90a3\u4e00\u4e2a;\u8981\u95ee\u7528\u6237\u9009(\u843d\u5728\u7cfb\u7edf\u9009\u62e9\u5668)\u6216\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
    internal fun linkHandler(action: String?, uri: String?): String? = runCatching {
        if (action != null || uri == null) return null
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE)
        a11y.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()?.takeIf { it !in systemPickers }

    internal fun hintLinkElsewhere(top: String?, expected: String) =
        "The link opened, but the screen shows ${top ?: "no app yet"} instead of $expected: a system chooser or a redirect page may have taken it. Observe before acting."

    /**
     * \u6709\u4efb\u52a1\u88ab\u632a\u56de\u8fd9\u5757\u5c4f\u540e,\u7b49\u5b83\u7684\u7a97\u53e3\u51fa\u73b0\u5728\u65e0\u969c\u788d\u7a97\u53e3\u5217\u8868\u91cc\u518d\u8ba9 Agent \u8bfb\u5c4f;
     * \u5426\u5219\u7d27\u63a5\u7740\u7684 observe \u53ef\u80fd\u8bfb\u5230\u4e00\u5757\u7a7a\u5c4f\u3002\u7b49\u4e0d\u5230\u4e5f\u8fd4\u56de,\u7531 Agent \u81ea\u5df1\u8bfb\u5c4f\u5224\u65ad\u3002
     */
    suspend fun awaitContent(): Boolean = withContext(Dispatchers.IO) {
        if (!hasDisplay) return@withContext false
        val deadline = SystemClock.uptimeMillis() + LAUNCH_WAIT_MS
        while (ScreenReader.topPackage(windows()) == null && SystemClock.uptimeMillis() < deadline) delay(POLL_MS)
        waitStable(SETTLE_CAP_MS)
        ScreenReader.topPackage(windows()) != null
    }

    override suspend fun listApps(): List<Pair<String, String>> = withContext(Dispatchers.IO) { launchableApps(a11y.packageManager, a11y.packageName) }

    // ---------- \u7cfb\u7edf\u52a8\u4f5c ----------

    /**
     * \u7ecf\u5b89\u5353\u6807\u51c6 intent \u505a\u7cfb\u7edf\u52a8\u4f5c(\u89c1 [SystemIntents])\u3002\u5148\u5728 Orbit \u8fd9\u8fb9\u67e5\u8c01\u63a5(\u80fd\u529b\u68c0\u6d4b,\u4e0d\u7528\u5efa\u5c4f):\u6ca1\u6709\u5c31 not_supported;
     * \u6709\u51e0\u4e2a\u65f6\u6309 [SystemIntents.choose] \u76f4\u63a5\u6307\u5b9a\u4e00\u4e2a\u3002\u518d\u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b\u542f\u52a8\u5230 Orbit \u7684\u5c4f(\u7b2c\u4e00\u6b21\u7528\u65f6\u5efa\u5c4f),\u52a8\u4f5c\u524d\u540e\u7167\u5e38\u76ef\u7740\u4e3b\u5c4f\u3002
     * \u95f9\u949f\u3001\u8ba1\u65f6\u5668\u672c\u8be5\u6084\u6084\u8bbe\u597d:\u4e4b\u540e\u8bfb\u7cfb\u7edf\u7684\u4e0b\u4e00\u4e2a\u95f9\u949f\u6838\u5bf9;App \u5374\u5f00\u4e86\u754c\u9762\u65f6\u7167\u5b9e\u62a5\u3002\u95f9\u949f\u5217\u8868\u3001\u65b0\u65e5\u7a0b\u8981\u7b49\u90a3\u4e2a App \u5230\u6700\u4e0a\u9762\u3002
     */
    override suspend fun systemAction(action: SystemAction): SystemActionResult = withContext(Dispatchers.IO) {
        val intent = SystemIntents.toIntent(SystemIntents.spec(action))
        val pm = a11y.packageManager
        val handlers = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map {
                SystemIntents.Handler(it.activityInfo.packageName, it.activityInfo.name, (it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
            }
        }.getOrDefault(emptyList())
        val default = runCatching { pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
        // \u7531\u8c01\u63a5\u53ea\u6709\u8fd9\u91cc\u77e5\u9053:\u8df3\u8fc7\u88ab\u7981\u7528\u7684;\u80fd\u63a5\u7684\u5168\u88ab\u7981\u7528\u5c31\u62d2\u7edd
        val access = appAccess.current()
        val allowedHandlers = if (access.blocked.isEmpty()) handlers else handlers.filter { access.denial(it.packageName) == null }
        if (handlers.isNotEmpty() && allowedHandlers.isEmpty()) access.denial(handlers.first().packageName)?.let { throw it }
        val handler = SystemIntents.choose(allowedHandlers, default)
            ?: return@withContext SystemActionResult(ActionResult.Failed(SystemActionResult.NOT_SUPPORTED))
        val pkg = handler.packageName
        intent.component = android.content.ComponentName(pkg, handler.className)
        if (checkOtherTasks && !action.silent && !reserve(pkg)) return@withContext SystemActionResult(IN_USE_BY_OTHER, pkg)
        val alarms = a11y.getSystemService(AlarmManager::class.java)
        val alarmBefore = runCatching { alarms?.nextAlarmClock?.triggerTime }
        val id = display.get().displayId
        val topBefore = ScreenReader.topPackage(windows())
        val beforeTree = treeHash()
        val startedAt = System.nanoTime()
        val w = spill.armSpillWatch()
        // \u63a5\u624b\u7684\u9875\u9762\u8981\u6c42\u7684\u6743\u9650(\u8bbe\u95f9\u949f)shell \u53ef\u80fd\u6ca1\u6709:\u5907\u4e00\u4e2a\u4ee5 Orbit \u8eab\u4efd\u542f\u52a8\u7684
        val asOrbit = PendingIntent.getActivity(a11y, SYSTEM_ACTION_REQUEST, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // \u6084\u6084\u8bbe\u597d\u7684(\u95f9\u949f\u3001\u8ba1\u65f6\u5668)\u4e0d\u5f00\u754c\u9762,\u4e0d\u53bb\u9759\u5b83:\u65f6\u949f\u5230\u70b9\u8981\u54cd
        if (!action.silent) beforeOpen(pkg, null)
        val code = runCatching { shell.startSystemAction(id, intent, asOrbit) }.getOrDefault(ShellService.START_ERROR)
        if (code != ShellService.START_OK && !action.silent) notOpened(pkg, null)
        when (code) {
            ShellService.START_OK -> Unit
            ShellService.START_IN_USE_ON_MAIN -> return@withContext SystemActionResult(ActionResult.Failed("app_in_use_by_user"), pkg)
            ShellService.START_IN_USE_BY_OTHER -> return@withContext SystemActionResult(IN_USE_BY_OTHER, pkg)
            ShellService.START_UNRESOLVED -> return@withContext SystemActionResult(ActionResult.Failed(SystemActionResult.NOT_SUPPORTED))
            else -> return@withContext SystemActionResult(ActionResult.Failed("launch_failed"), pkg)
        }
        if (!action.silent) frameGuardSince = startedAt
        fun top() = ScreenReader.topPackage(windows())
        var alarmAfter = alarmBefore.getOrNull()
        if (action is SystemAction.SetAlarm && alarmBefore.isSuccess) {
            // \u65f6\u949f App \u591a\u534a\u5728\u540e\u53f0\u5199\u597d\u518d\u767b\u8bb0:\u7b49\u7cfb\u7edf\u7684\u4e0b\u4e00\u4e2a\u95f9\u949f\u53d8\u4e86,\u6700\u591a\u7b49\u4e00\u4f1a\u513f
            val deadline = SystemClock.uptimeMillis() + ALARM_WAIT_MS
            while (SystemClock.uptimeMillis() < deadline) {
                alarmAfter = runCatching { alarms?.nextAlarmClock?.triggerTime }.getOrNull()
                if (alarmAfter != alarmBefore.getOrNull()) break
                delay(ALARM_POLL_MS)
            }
        } else if (!action.silent) {
            val deadline = SystemClock.uptimeMillis() + LAUNCH_WAIT_MS
            while (top() != pkg && SystemClock.uptimeMillis() < deadline) delay(POLL_MS)
        }
        waitStable(SETTLE_CAP_MS)
        val landed = top() == pkg
        // \u672c\u8be5\u6084\u6084\u8bbe\u597d\u7684,\u5c4f\u4e0a\u5374\u591a\u4e86\u90a3\u4e2a App \u7684\u754c\u9762
        val showing = action.silent && landed && topBefore != pkg
        if (!action.silent || showing) {
            val changed = top() != topBefore || treeHash() != beforeTree
            if (changed) awaitFrameAfter(startedAt) else frameGuardSince = null
        }
        if (landed && (!action.silent || showing)) {
            targetPackage = pkg
            requestedUser = null
            val task = runCatching { shell.topTaskId(displayId) }.getOrDefault(-1)
            _target.value = TargetApp(pkg, task, userOf(task))
        }
        val hint = if (!action.silent && !landed) hintNotInFront(top(), pkg) else null
        SystemActionResult(
            ok(hint = hint, spill = spill.takeSpill(w)), handledBy = pkg,
            nextAlarmBefore = alarmBefore.getOrNull(), nextAlarmAfter = alarmAfter, alarmReadable = alarmBefore.isSuccess, showing = showing,
        )
    }

    override suspend fun bulkCalendarInsert(events: List<SystemAction.AddCalendarEvent>): SystemActionResult =
        withContext(Dispatchers.IO) { CalendarBulkWriter.insert(a11y, events) }

    internal fun hintNotInFront(top: String?, expected: String) =
        "$expected took the action, but the screen shows ${top ?: "no app yet"}. Observe before acting."

    // ---------- \u6eda\u8f6e ----------

    override suspend fun setWheel(ref: String, snapshotId: String, value: String): WheelOutcome = withContext(Dispatchers.IO) {
        if (!hasDisplay) return@withContext WheelOutcome(false, null, null, 0, "none", error = "no_app_open")
        val (node, _) = resolve(ref, snapshotId) ?: return@withContext WheelOutcome(false, null, null, 0, "none", error = "ref_expired")
        val driver = WheelDriver(
            screenWidth, screenHeight,
            quiet = { q, cap -> withEventClock { it.awaitQuiet(q, cap) } },
            // \u6162\u62d6:\u6309\u8282\u594f\u8d70\u65f6\u672b\u5c3e\u51cf\u901f\u5230\u505c\u3001\u677e\u624b\u4e0d\u7529,\u514d\u5f97\u8f6c\u8fc7\u5934;\u6162\u62d6\u62d6\u4e0d\u52a8\u65f6\u6362\u6210\u5feb\u5feb\u5212\u4e00\u4e0b
            drag = { points, slow -> drag(points, if (slow) WHEEL_DRAG_MS else WHEEL_SWIPE_MS, bow = false) },
            ocr = { readVisibleText() },
            imeShown = { textInput.imeBox() != null },
            back = { runCatching { shell.injectKey(displayId, KeyEvent.KEYCODE_BACK) }.getOrDefault(false) },
        )
        driver.set(node, value)
    }

    // ---------- \u6253\u5f00\u54ea\u4e00\u4e2a ----------

    /** \u6700\u4e0a\u9762\u4e00\u4e2a\u8bfb\u5f97\u5230\u7684\u7a97\u53e3(\u4e0d\u8bba\u7c7b\u578b:\u7cfb\u7edf\u7684\u9009\u62e9\u6846\u6709\u7684\u662f\u5e94\u7528\u7a97\u53e3,\u6709\u7684\u662f\u7cfb\u7edf\u7a97\u53e3)\u6240\u5728\u7684\u5305\u3002 */
    internal fun topWindowPackage(): String? =
        ScreenReader.contentWindows(windows()).firstNotNullOfOrNull { it.root?.packageName?.toString() }

    /**
     * \u6253\u5f00 [packageName] \u540e\u7cfb\u7edf\u5728\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a:\u6700\u4e0a\u9762\u6362\u6210\u4e86\u522b\u7684\u7cfb\u7edf\u5305\u7684\u7a97\u53e3([before] \u662f\u6253\u5f00\u524d\u6700\u4e0a\u9762\u7684),\u7a97\u53e3\u91cc\u7684\u9009\u9879\u63d0\u5230\u8fd9\u4e2a App \u7684\u540d\u5b57\u3002
     * \u4e0d\u662f\u4e3a null\u3002\u53ea\u8ba4\u7cfb\u7edf\u5305:\u522b\u7684 App \u7684\u7a97\u53e3\u63d0\u5230\u8fd9\u4e2a\u540d\u5b57\u4e0d\u7b97\u3002
     */
    internal fun chooserOf(packageName: String, before: String?): LaunchChoice? {
        val w = ScreenReader.contentWindows(windows()).firstOrNull { it.root != null } ?: return null
        val pkg = w.root?.packageName?.toString() ?: return null
        if (pkg == packageName || pkg == before || !isSystemPackage(pkg)) return null
        val label = appLabel(packageName) ?: return null
        val elements = ScreenReader.read(listOf(w), screenWidth, screenHeight).entries.map { it.element }
        val options = LaunchChooser.options(label, elements, profiles?.get(packageName).orEmpty()) ?: return null
        return LaunchChoice(pkg, options)
    }

    /** \u6700\u4e0a\u9762\u4e00\u4e2a\u8bfb\u5f97\u5230\u7684\u7a97\u53e3\u6362\u6210\u4e86\u7cfb\u7edf\u5305\u7684(\u4e0d\u662f [packageName]\u3001\u4e5f\u4e0d\u662f\u542f\u52a8\u524d\u7684 [before]):\u90a3\u4e2a\u5305;\u4e0d\u662f\u4e3a null\u3002 */
    internal fun systemPickerOf(packageName: String, before: String?): String? {
        val pkg = topWindowPackage() ?: return null
        return pkg.takeIf { it != packageName && it != before && isSystemPackage(it) }
    }

    internal val systemPackages = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** \u7cfb\u7edf\u81ea\u5e26\u7684\u5305;Orbit \u81ea\u5df1\u770b\u4e0d\u5230\u7684\u5305(\u5b89\u5353 11 \u8d77\u7684\u5305\u53ef\u89c1\u6027)\u95ee\u5185\u7f6e\u52a9\u624b\u3002 */
    internal fun isSystemPackage(pkg: String): Boolean = pkg in systemPickers || systemPackages.getOrPut(pkg) {
        val flags = runCatching { a11y.packageManager.getApplicationInfo(pkg, 0).flags }.getOrNull()
        if (flags != null) flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        else runCatching { shell.isSystemPackage(pkg) }.getOrDefault(false)
    }

    internal fun appLabel(pkg: String): String? = runCatching {
        val pm = a11y.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** \u4e5f\u88c5\u5728\u522b\u7684\u7528\u6237\u91cc\u7684 App(\u5305\u540d → \u90a3\u51e0\u4efd\u7528\u6237\u7684\u540d\u5b57);\u7b2c\u4e00\u6b21\u95ee\u5185\u7f6e\u52a9\u624b,\u4e4b\u540e\u7528\u8fd9\u4efd\u3002\u95ee\u4e0d\u5230\u65f6\u4e0d\u8bb0,\u4e0b\u6b21\u518d\u95ee\u3002 */
    @Volatile internal var profiles: Map<String, List<String>>? = null

    override suspend fun otherProfiles(): Map<String, List<String>> = withContext(Dispatchers.IO) {
        profiles ?: readProfiles()?.also { profiles = it }.orEmpty()
    }

    internal fun readProfiles(): Map<String, List<String>>? {
        val me = myUser
        val users = AppProfiles.parseUsers(runCatching { shell.listUsers() }.getOrNull() ?: return null).filter { it.id != me && it.running }
        return AppProfiles.alsoIn(users.associateWith { u ->
            AppProfiles.parsePackages(runCatching { shell.listPackages(u.id) }.getOrNull() ?: return null)
        })
    }

    /** \u80fd\u6253\u5f00\u7684\u53e6\u4e00\u4efd App(\u89c4\u5219\u89c1 [AppCopies],\u5185\u7f6e\u52a9\u624b\u5224\u54ea\u51e0\u4efd\u7528\u6237\u80fd\u7528);\u6bcf\u6b21\u73b0\u95ee,\u95ee\u4e0d\u5230\u4e3a\u7a7a\u3002 */
    override suspend fun appCopies(): List<AppCopy> = withContext(Dispatchers.IO) {
        runCatching { AppCopyReader.read(shell, listApps()) }.getOrNull().orEmpty()
            .also { copies -> copiedPackages = copiedPackages + copies.map { it.packageName } }
    }

    /** \u5217\u51fa\u8fc7\u53e6\u4e00\u4efd\u7684\u5305:\u6362\u6ca1\u6362\u6210\u53e6\u4e00\u4efd([switchedTo])\u53ea\u5bf9\u5b83\u4eec\u95ee\u3002 */
    @Volatile internal var copiedPackages: Set<String> = emptySet()

    /** \u4efb\u52a1\u6240\u5c5e\u7684\u7528\u6237;\u4efb\u52a1\u4e0d\u5b58\u5728\u6216\u95ee\u4e0d\u5230\u4e3a -1\u3002 */
    internal fun userOf(task: Int): Int = if (task < 0) -1 else runCatching { shell.userOfTask(task) }.getOrDefault(-1)

    // ---------- \u6838\u5b9e ----------

    /**
     * \u6267\u884c\u52a8\u4f5c,\u7b49\u754c\u9762\u5b89\u9759\u540e\u6bd4\u5bf9\u524d\u540e\u6307\u7eb9;\u518d\u770b\u524d\u53f0\u6709\u6ca1\u6709\u88ab\u5207\u8d70\u3002\u52a8\u4f5c\u524d\u540e\u76ef\u7740\u4e3b\u5c4f:\u52a8\u4f5c\u8ba9 App \u5f00\u5230\u4e86\u7528\u6237\u4e3b\u5c4f\u4e0a\u5c31\u632a\u56de\u6765,
     * \u7ed3\u679c\u91cc\u62a5 opened(\u89c1 [takeSpill])\u3002\u4e0a\u4e00\u4e2a\u52a8\u4f5c\u8fc7\u4e86\u4e00\u4f1a\u513f\u624d\u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684,\u8fd9\u4e00\u4e2a\u52a8\u4f5c\u4e0d\u505a,\u5148\u8bf4\u5c4f\u5e55\u53d8\u4e86\u3002
     */
    internal suspend fun verified(
        relocatedTo: String? = null,
        fallback: (suspend (EventClock) -> Boolean)? = null,
        retryWhenUnchanged: Boolean = true,
        action: suspend () -> Boolean,
    ): ActionResult {
        spill.lateSpill()?.let { return ActionResult.Failed("opened_elsewhere", spill.hintLateSpill(it.opened)) }
        val beforeTree = treeHash()
        val beforeFrame = frameSignature()
        // \u53ea\u6709\u53ef\u80fd\u8865\u70b9\u7684\u52a8\u4f5c\u624d\u9700\u8981\u5728\u52a8\u4f5c\u524d\u8bb0\u4f4f\u524d\u53f0\u5305\u540d\u548c\u8f93\u5165\u6cd5\u8fb9\u754c,\u5176\u4f59\u52a8\u4f5c\u4e0d\u767d\u8bfb\u4e24\u6b21\u7a97\u53e3
        val backup = fallback?.takeIf { retryWhenUnchanged }
        val beforePkg = backup?.let { ScreenReader.topPackage(windows()) }
        val beforeIme = if (backup != null) textInput.imeBounds() else null
        val w = spill.armSpillWatch()
        val changed = withEventClock { clock ->
            clock.mark()
            if (action()) {
                val retry: (suspend () -> Boolean)? = if (backup != null) {
                    {
                        if (!handedOver() && ScreenReader.topPackage(windows()) == beforePkg && textInput.imeBounds() == beforeIme) {
                            backup(clock)
                        } else false
                    }
                } else null
                awaitChange(clock, beforeTree, beforeFrame, retry)
            } else if (fallback != null) {
                if (fallback(clock)) awaitChange(clock, beforeTree, beforeFrame) else null
            } else {
                null
            }
        } ?: return ActionResult.Failed("action_failed")
        // \u4ece\u632a\u56de\u6765\u7684\u4efb\u52a1\u91cc\u53c8\u6253\u5f00\u4e86\u4e00\u4e2a\u7684,\u4e00\u5e76\u7b97\u8fdb\u6765
        val profile = spill.adoptFromAdopted(w)
        val spilled = spill.takeSpill(w)
        return ok(changed = changed || spilled?.opened?.pulledBack == true, relocatedTo = relocatedTo, spill = spilled, inProfile = profile)
    }

    // ---------- \u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u7684 ----------

    /**
     * \u7cfb\u7edf\u5728\u7528\u6237\u4e3b\u5c4f\u4e0a\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u3001\u7b49\u7528\u6237\u9009\u7684\u90a3\u4e00\u6b21:[taskId] \u95ee\u7684\u90a3\u4e2a\u7a97\u53e3\u7684\u4efb\u52a1,[packageName] \u5b83\u7684\u5305,[app] \u95ee\u7684\u662f\u54ea\u4e2a App,
     * [topBefore] \u5b83\u51fa\u6765\u524d\u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1,[agentTop] \u90a3\u65f6 Orbit \u5c4f\u4e0a\u6700\u4e0a\u9762\u7684\u4efb\u52a1,[since] \u5b83\u51fa\u6765\u7684\u65f6\u523b\u3002
     * \u9009\u62e9\u6846\u4ece\u4e0d\u632a:\u632a\u4e86\u5c4f\u5b83\u8981\u6309\u65b0\u5c4f\u91cd\u5efa,\u6709\u7684\u91cd\u5efa\u65f6\u81ea\u5df1\u5173\u6389;Orbit \u4e5f\u4e0d\u66ff\u522b\u7684 App \u91cd\u65b0\u6253\u5f00\u5b83(\u6253\u5f00\u7684\u4e00\u65b9\u5f97\u662f\u539f\u6765\u90a3\u4e2a App)\u3002
     */
    class UserPick(val taskId: Int, val packageName: String, val app: String?, val topBefore: Int, val agentTop: Int, val since: Long)

    /** \u7528\u6237\u9009\u5b8c\u4e4b\u540e:\u9009\u51fa\u6765\u7684 App \u8981\u7528\u6237\u4eb2\u624b\u5904\u7406([NeedsUser],\u7559\u5728\u4e3b\u5c4f),\u5176\u4f59\u7684\u5df2\u7ecf\u529e\u597d(\u7ed3\u679c\u5728\u4e0b\u4e00\u6b21\u8bfb\u5c4f\u6216\u52a8\u4f5c\u91cc\u62a5)\u3002 */
    sealed interface PickResult {
        data object Settled : PickResult
        class NeedsUser(val taskId: Int, val packageName: String, val app: String?, val userId: Int) : PickResult
    }

    /** \u300cApp \u88ab\u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u300d\u7684\u5b50\u5bf9\u8c61:\u632a\u56de / \u7b49\u7528\u6237\u9009,\u89c1 [ScreenSpill]\u3002 */
    internal val spill = ScreenSpill(this)

    /** \u6b63\u7b49\u7740\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009;\u4efb\u52a1\u636e\u6b64\u505c\u4f4f,\u80f6\u56ca\u4e0a\u8bf7\u7528\u6237\u9009\u4e00\u4e0b\u3002 */
    val userPick: StateFlow<UserPick?> get() = spill.userPick

    /**
     * \u4efb\u52a1\u5728\u4e0b\u4e00\u4e2a\u6539\u52a8\u5c4f\u5e55\u7684\u52a8\u4f5c\u524d\u8c03:\u7b49\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009\u5b8c(\u9009\u4e4b\u524d\u4e00\u76f4\u76ef\u7740\u4e3b\u5c4f)\u3002\u9009\u5b8c\u540e,\u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684\u666e\u901a\u9875\u9762\u632a\u56de Orbit \u7684\u5c4f
     * (\u53ea\u632a,\u6253\u5f00\u5b83\u7684\u4ecd\u662f\u539f\u6765\u90a3\u4e2a App);\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u7684(\u8981\u8f93\u5bc6\u7801\u3001\u7a97\u53e3\u8bfb\u4e0d\u5230,\u50cf\u4ed8\u6b3e\u3001\u6307\u7eb9)\u7559\u5728\u4e3b\u5c4f,\u8fd4\u56de [PickResult.NeedsUser];
     * \u5f00\u5728\u4e86 Orbit \u5c4f\u4e0a\u7684\u4e00\u5e76\u7b97\u8fdb\u6765;\u7528\u6237\u628a\u95ee\u9898\u5173\u4e86\u5c31\u7167\u5b9e\u8bf4\u3002\u6ca1\u5728\u7b49\u65f6\u4e3a null\u3002
     */
    suspend fun awaitUserPick(): PickResult? = spill.awaitUserPick()

    /** \u7528\u6237\u5904\u7406\u5b8c([PickResult.NeedsUser])\u70b9\u4e86\u7ee7\u7eed:\u5b83\u8fd8\u5728\u4e3b\u5c4f\u4e0a\u5c31\u632a\u56de Orbit \u7684\u5c4f\u63a5\u7740\u505a,\u5df2\u7ecf\u5173\u4e86\u5c31\u7167\u5b9e\u8bf4\u3002 */
    suspend fun afterUserStep(r: PickResult.NeedsUser) = spill.afterUserStep(r)

    /** \u7b49\u754c\u9762\u7a33\u5b9a\u540e\u6bd4\u5bf9\u6307\u7eb9(\u89c4\u5219\u89c1 [ChangeWait]);\u786e\u8ba4\u53d8\u4e86\u7acb\u5373\u8fd4\u56de true\u3002 */
    internal suspend fun awaitChange(
        clock: EventClock,
        beforeTree: Long,
        beforeFrame: IntArray?,
        fallback: (suspend () -> Boolean)? = null,
    ): Boolean =
        ChangeWait.awaitStableChange(
            now = SystemClock::uptimeMillis,
            sleep = { delay(it) },
            frame = ::frameSignature,
            quietForMs = clock::quietForMs,
            treeChanged = { treeHash() != beforeTree },
            beforeFrame = beforeFrame,
            fallback = fallback,
        )

    /** \u524d\u53f0\u4e0d\u662f\u76ee\u6807 App\u3001\u4e5f\u4e0d\u662f\u5b83\u8c03\u8d77\u7684\u7cfb\u7edf\u9875\u9762\u6216\u7cfb\u7edf\u9009\u62e9\u5668\u65f6,\u8fd4\u56de\u5f53\u524d\u524d\u53f0\u5305\u540d\u53ca\u662f\u5426\u7531\u76ee\u6807 App \u6253\u5f00\u3002 */
    internal fun switchedTo(): AppSwitch.Switch? {
        val target = _target.value
        return AppSwitch.switchedTo(
            targetPackage,
            ScreenReader.topPackage(windows()),
            // \u4ece\u7528\u6237\u4e3b\u5c4f\u632a\u56de\u6765\u7684(\u53ca\u4ece\u5b83\u4eec\u91cc\u9762\u6253\u5f00\u7684)\u4e5f\u662f\u76ee\u6807 App \u8fd9\u4e00\u8def\u6253\u5f00\u7684
            sameTask = {
                val top = runCatching { shell.topTaskId(displayId) }.getOrDefault(-1)
                top >= 0 && (target != null && target.taskId == top || top in spill.adopted)
            },
            partOfTask = chooserPackage?.let { systemPickers + it } ?: systemPickers,
            settingsPage = { it == settingsPackage },
            // \u540c\u4e00\u4e2a App \u88c5\u4e86\u4e24\u4efd:\u6700\u4e0a\u9762\u6362\u6210\u4e86\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd(\u4e0d\u662f\u76ee\u6807\u4efb\u52a1\u3001\u4e5f\u4e0d\u662f\u632a\u56de\u6765\u7684)\u4e5f\u7b97\u88ab\u5207\u8d70
            // \u53ea\u5728\u76ee\u6807\u662f\u53e6\u4e00\u4efd\u3001\u6216\u8fd9\u4e2a App \u5217\u51fa\u8fc7\u53e6\u4e00\u4efd\u65f6\u624d\u95ee\u4efb\u52a1(\u53ea\u88c5\u4e00\u4efd\u7684 App \u6bcf\u4e2a\u52a8\u4f5c\u4e0d\u591a\u95ee\u4e24\u6b21)
            otherCopy = {
                target != null && target.userId >= 0 && (target.userId != myUser || target.packageName in copiedPackages) && run {
                    val top = runCatching { shell.topTaskId(displayId) }.getOrDefault(-1)
                    top >= 0 && top != target.taskId && top !in spill.adopted && userOf(top).let { it >= 0 && it != target.userId }
                }
            },
        )
    }

    /**
     * \u6253\u5f00\u65f6\u76ee\u6807 App \u8fd8\u6ca1\u5230\u524d\u53f0(\u7cfb\u7edf\u5148\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u3001\u542f\u52a8\u6162),\u4e4b\u540e\u5b83\u5230\u4e86\u6700\u4e0a\u9762:\u8bb0\u4e0b\u5b83\u7684\u4efb\u52a1\u7f16\u53f7,
     * \u4efb\u52a1\u670d\u52a1\u624d\u80fd\u636e\u6b64\u9759\u97f3\u3001\u76ef\u7740\u5b83\u6709\u6ca1\u6709\u88ab\u632a\u8d70\u3002
     */
    internal suspend fun adoptTargetTask(): String? {
        val t = _target.value ?: return null
        if (t.taskId >= 0 || foregroundTaskPackage() != t.packageName) return null
        val task = runCatching { shell.topTaskId(displayId) }.getOrDefault(-1)
        if (task < 0) return null
        val user = userOf(task)
        _target.value = TargetApp(t.packageName, task, user)
        // \u7cfb\u7edf\u95ee\u8fc7\u6253\u5f00\u54ea\u4e00\u4e2a(\u88c5\u4e86\u4e24\u4efd):\u62a5\u5f00\u7684\u662f\u54ea\u4e00\u4efd
        return spill.inProfileOf(t.packageName, user)
    }

    /** \u5e26\u4e0a\u300c\u662f\u5426\u88ab\u5207\u8d70\u300d\u7684\u52a8\u4f5c\u7ed3\u679c;[spill] \u662f\u8fd9\u4e2a\u52a8\u4f5c\u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u7684 App,[inProfile] \u89c1 [ActionResult.Ok.inProfile]\u3002 */
    internal suspend fun ok(
        changed: Boolean? = null, relocatedTo: String? = null, verification: Verification? = null,
        hint: String? = null, secret: Boolean = false, spill: ScreenSpill.Spill? = null, inProfile: String? = null,
    ): ActionResult.Ok {
        val adopted = adoptTargetTask()
        val shown = shownCopy()
        val profile = adopted ?: inProfile ?: shown?.first
        val sw = switchedTo()
        return ActionResult.Ok(
            changed = changed, appSwitched = sw?.packageName, switchedByTarget = sw?.byTarget == true,
            relocated = relocatedTo != null, relocatedTo = relocatedTo, verification = verification, hint = hint, secret = secret,
            chooser = spill?.chooser, opened = spill?.opened, inProfile = profile,
            profileUser = shown?.second, requestedUser = requestedUser.takeIf { shown != null },
        )
    }

    /** \u6253\u5f00 App \u65f6\u8981\u7684\u90a3\u4efd\u7528\u6237(\u53e6\u4e00\u4efd);\u8981\u7684\u662f\u672c\u6765\u90a3\u4efd\u3001\u6216\u8fd9\u6b21\u4e0d\u662f\u6253\u5f00 App \u4e3a null\u3002 */
    @Volatile internal var requestedUser: Int? = null

    /**
     * \u76ee\u6807 App \u88c5\u4e86\u4e24\u4efd(\u5217\u51fa\u8fc7\u53e6\u4e00\u4efd\u3001\u8981\u7684\u5c31\u662f\u53e6\u4e00\u4efd,\u6216\u6253\u5f00\u7684\u5c31\u662f\u53e6\u4e00\u4efd)\u65f6,\u6b64\u523b Orbit \u5c4f\u4e0a\u662f\u54ea\u4e00\u4efd:(inProfile, \u6240\u5c5e\u7528\u6237)\u3002
     * \u53ea\u88c5\u4e00\u4efd\u3001\u6700\u4e0a\u9762\u4e0d\u662f\u5b83\u6216\u8bfb\u4e0d\u5230\u4e3a null;\u53ea\u88c5\u4e00\u4efd\u7684 App \u4e0d\u591a\u95ee\u3002
     */
    internal fun shownCopy(): Pair<String, Int>? {
        val t = _target.value ?: return null
        if (requestedUser == null && t.packageName !in copiedPackages && (t.userId < 0 || t.userId == myUser)) return null
        if (foregroundTaskPackage() != t.packageName) return null
        val user = userOf(runCatching { shell.topTaskId(displayId) }.getOrDefault(-1)).takeIf { it >= 0 } ?: return null
        return (if (user == myUser) OpenedElsewhere.MAIN_PROFILE else OpenedElsewhere.OTHER_PROFILE) to user
    }

    // ---------- \u7f16\u53f7\u89e3\u6790 ----------

    /**
     * \u628a\u7f16\u53f7\u89e3\u6790\u6210\u53ef\u64cd\u4f5c\u7684\u8282\u70b9;\u7ecf\u8fc7\u91cd\u5b9a\u4f4d\u65f6\u7b2c\u4e8c\u4e2a\u503c\u662f\u627e\u56de\u7684\u5143\u7d20\u73b0\u5728\u7684\u540d\u5b57,\u5426\u5219\u4e3a null\u3002
     * \u6700\u65b0\u5feb\u7167\u91cc\u7684\u8282\u70b9\u8fd8\u5728\u4e14\u6ca1\u53d8\u5c31\u76f4\u63a5\u7528;\u5feb\u7167\u8fc7\u671f\u6216\u8282\u70b9\u53d8\u4e86,\u6309\u539f\u5143\u7d20\u7279\u5f81\u5728\u5f53\u524d\u754c\u9762\u91cc\u627e\u552f\u4e00\u5bf9\u5e94\u8005\u3002
     */
    internal fun resolve(ref: String, snapshotId: String): Pair<AccessibilityNodeInfo, String?>? {
        val (entry, snapshot) = when (val l = ids.lookup(ref, snapshotId)) {
            is NodeIds.Lookup.Unknown -> return null
            is NodeIds.Lookup.Current -> {
                if (unchanged(l.entry)) return l.entry.node to null
                l.entry to l.snapshot
            }
            is NodeIds.Lookup.Old -> l.entry to l.snapshot
        }
        val now = read()
        return when (val r = relocate(entry.locator, snapshot.locators, now.entries.map { it.locator }, min(screenWidth, screenHeight))) {
            is Relocation.Found -> now.entries[r.index].let { it.node to it.element.name }
            else -> null
        }
    }

    /** \u8282\u70b9\u8fd8\u5728,\u4e14\u7c7b\u578b\u3001\u540d\u5b57\u3001\u8d44\u6e90 ID\u3001\u4f4d\u7f6e\u90fd\u548c\u5feb\u7167\u65f6\u4e00\u6837(\u5217\u8868\u590d\u7528\u540e\u540c\u4e00\u4e2a\u8282\u70b9\u53ef\u80fd\u6362\u4e86\u5185\u5bb9)\u3002 */
    internal fun unchanged(entry: NodeEntry): Boolean {
        val n = entry.node
        if (!n.refresh()) return false
        val now = ScreenReader.locatorOf(n, screenWidth, screenHeight) ?: return false
        return now == entry.locator.copy(context = null)
    }

    internal sealed interface Field {
        /** [tapped]:\u7ed9\u7684\u5143\u7d20\u672c\u8eab\u4e0d\u662f\u8f93\u5165\u6846,\u70b9\u4e86\u5b83\u4e4b\u540e\u624d\u51fa\u73b0(\u6216\u805a\u7126\u4e86)\u771f\u6b63\u7684\u8f93\u5165\u6846\u3002 */
        class Found(val node: AccessibilityNodeInfo, val tapped: Boolean = false, val relocatedTo: String? = null) : Field
        class Missing(val reason: String) : Field
    }

    /**
     * \u627e\u8981\u8f93\u5165\u7684\u6846\u3002\u7ed9\u4e86\u7f16\u53f7:\u5143\u7d20\u672c\u8eab\u6216\u5b83\u91cc\u9762\u7684\u8f93\u5165\u6846;\u90fd\u4e0d\u662f\u3001\u800c\u5b83\u770b\u4e0a\u53bb\u662f\u8f93\u5165\u5165\u53e3(\u9996\u9875\u90a3\u6761\u300c\u5047\u641c\u7d22\u6846\u300d:
     * \u53ef\u70b9\u3001\u4e0d\u662f\u6309\u94ae\u3001\u5e26\u63d0\u793a\u8bed\u6216\u540d\u5b57\u50cf\u641c\u7d22)\u65f6\u5148\u70b9\u5b83,\u70b9\u6210\u529f\u4e14\u51fa\u73b0\u4e86\u4e00\u4e2a\u70b9\u4e4b\u524d\u6ca1\u6709\u7684\u3001\u62ff\u7740\u7126\u70b9\u7684\u8f93\u5165\u6846,\u624d\u7528\u90a3\u4e2a\u6846\u3002
     * \u6ca1\u7ed9\u7f16\u53f7:\u5f53\u524d\u62ff\u7740\u8f93\u5165\u7126\u70b9\u7684\u6846\u3002
     */
    internal suspend fun findField(ref: String?, snapshotId: String?, tapToFocus: Boolean = true): Field {
        if (ref != null && snapshotId != null) {
            val (node, relocatedTo) = resolve(ref, snapshotId) ?: return Field.Missing("ref_expired")
            val editable = if (ScreenReader.canSetText(node)) node
                else descendant(node) { ScreenReader.canSetText(it) && visibleInputTarget(it) }
            if (editable != null) {
                if (!editable.refresh() || !visibleInputTarget(editable)) return Field.Missing(EDITOR_NOT_VISIBLE)
                return Field.Found(editable, relocatedTo = relocatedTo)
            }
            if (!tapToFocus || !looksLikeInputEntry(node)) return Field.Missing("not_editable")
            val focusedBefore = focusedEditable()
            val clicked = withEventClock { clock ->
                clock.mark()
                click(node).also { if (it) clock.awaitQuiet(QUIET_MS, FOCUS_WAIT_MS) }
            }
            val now = focusedField()
            return when {
                clicked && now is Field.Found && now.node != focusedBefore ->
                    Field.Found(now.node, tapped = true, relocatedTo = relocatedTo)
                clicked && now is Field.Missing && now.reason == EDITOR_NOT_VISIBLE -> now
                else -> Field.Missing("not_editable")
            }
        }
        return focusedField()
    }

    /** \u8ba4\u300c\u540c\u4e00\u4e2a\u8f93\u5165\u6846\u300d\u7528\u7684\u7279\u5f81:\u7c7b\u578b\u3001\u8d44\u6e90 ID\u3001\u4f4d\u7f6e\u5927\u5c0f\u3002 */
    internal data class FieldShape(
        val pkg: String?, val windowId: Int, val cls: String?, val rid: String?, val rect: Rect,
    ) {
        companion object {
            fun of(n: AccessibilityNodeInfo) =
                FieldShape(n.packageName?.toString(), n.windowId, n.className?.toString(), n.viewIdResourceName,
                    Rect().also(n::getBoundsInScreen))
        }
    }

    internal fun sameField(a: FieldShape, n: AccessibilityNodeInfo): Boolean {
        val b = FieldShape.of(n)
        if (a.pkg != b.pkg || a.windowId != b.windowId || a.cls != b.cls || a.rid != b.rid) return false
        // \u5927\u5c0f\u8981\u51e0\u4e4e\u4e00\u6837;\u4f4d\u7f6e\u5141\u8bb8\u6574\u9875\u632a\u52a8\u4e00\u70b9(\u8f93\u5165\u65f6\u9875\u9762\u5e38\u4f1a\u4e0a\u79fb),\u548c\u7f16\u53f7\u627e\u56de\u7528\u540c\u4e00\u4e2a\u4e0a\u9650
        val short = min(screenWidth, screenHeight)
        val sizeTol = short * SAME_FIELD_SIZE
        val moveTol = short * RELOCATE_MAX_SHIFT
        return kotlin.math.abs(a.rect.width() - b.rect.width()) <= sizeTol && kotlin.math.abs(a.rect.height() - b.rect.height()) <= sizeTol &&
            kotlin.math.hypot((a.rect.centerX() - b.rect.centerX()).toDouble(), (a.rect.centerY() - b.rect.centerY()).toDouble()) <= moveTol
    }

    /** \u50cf\u8f93\u5165\u5165\u53e3:\u53ef\u70b9,\u4e0d\u662f\u6309\u94ae\u7c7b,\u4e14\u5e26\u63d0\u793a\u8bed\u6216\u540d\u5b57\u50cf\u641c\u7d22\u3002 */
    internal fun looksLikeInputEntry(n: AccessibilityNodeInfo): Boolean {
        val target = ancestorOrSelf(n) { it.isClickable } ?: return false
        val cls = target.className?.toString().orEmpty()
        if (cls.endsWith("Button")) return false
        if (ScreenReader.placeholderOf(n) != null || !n.hintText.isNullOrBlank()) return true
        val name = ScreenReader.ownLabel(n) ?: ScreenReader.ownLabel(target) ?: return false
        return SEARCH_WORDS.any { name.contains(it, ignoreCase = true) }
    }

    /**
     * \u8fd9\u5757\u5c4f\u4e0a\u6709\u4e1c\u897f\u62ff\u7740\u8f93\u5165\u7126\u70b9(\u54ea\u6015\u4e0d\u662f\u6811\u91cc\u7684\u8f93\u5165\u6846,\u6bd4\u5982 App \u81ea\u5df1\u753b\u7684\u754c\u9762\u6574\u5757\u62ff\u7740\u7126\u70b9),\u6216\u5f39\u7740\u8f93\u5165\u6cd5\u3002
     * \u90fd\u6ca1\u6709\u65f6\u6309\u952e\u6ca1\u6709\u6846\u53ef\u53bb:\u6811\u91cc\u770b\u4e0d\u5230\u7684\u8f93\u5165\u6846\u4e5f\u53ea\u6709\u62ff\u7740\u7126\u70b9\u624d\u6536\u5f97\u5230\u7c98\u8d34\u3002
     */
    internal fun somethingHoldsInputFocus(): Boolean =
        textInput.imeBounds() != null || focusedInput() != null

    internal fun focusedInput(): AccessibilityNodeInfo? {
        val content = ScreenReader.contentWindows(windows())
        val focusedWindow = content.firstOrNull { it.isFocused }
        if (focusedWindow != null) return focusedWindow.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        return content.firstNotNullOfOrNull { it.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
    }

    internal fun visibleInputTarget(node: AccessibilityNodeInfo): Boolean =
        node.isEnabled && ScreenReader.locatorOf(node, screenWidth, screenHeight) != null

    /** Keep a known hidden native editor distinct from a custom editor absent from the tree. */
    internal fun focusedField(): Field {
        val focus = focusedInput() ?: return Field.Missing(NO_FOCUS)
        val editor = if (ScreenReader.canSetText(focus)) focus
            else descendant(focus) { it.isFocused && ScreenReader.canSetText(it) } ?: return Field.Missing(NO_FOCUS)
        return if (editor.refresh() && visibleInputTarget(editor)) Field.Found(editor) else Field.Missing(EDITOR_NOT_VISIBLE)
    }

    internal fun focusedEditable(): AccessibilityNodeInfo? = (focusedField() as? Field.Found)?.node

    internal fun blockedFocusedEditor(): Boolean = (focusedField() as? Field.Missing)?.reason == EDITOR_NOT_VISIBLE

    // ---------- \u5e95\u5c42\u64cd\u4f5c ----------

    internal fun isClickableTarget(node: AccessibilityNodeInfo): Boolean =
        node.isEnabled && (node.isClickable || node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK })

    /** \u5750\u6807\u70b9\u51fb\u65e0\u53cd\u5e94\u65f6,\u53cd\u67e5\u8be5\u70b9\u5904\u6700\u5c0f\u7684\u53ef\u70b9\u63a7\u4ef6\u6539\u8d70\u65e0\u969c\u788d\u70b9\u51fb;\u547d\u4e2d\u5bf9\u5916/\u4e0d\u53ef\u9006\u6309\u94ae\u6216\u5927\u5bb9\u5668\u65f6\u4e0d\u8865\u70b9\u3002 */
    internal fun clickNodeAt(x: Int, y: Int, clock: EventClock): Boolean {
        if (!hasDisplay || handedOver() || textInput.imeBounds()?.contains(x, y) == true) return false
        val window = ScreenReader.contentWindows(windows()).firstOrNull {
            Rect().also(it::getBoundsInScreen).contains(x, y)
        }?.takeIf { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } ?: return false
        val entries = ScreenReader.read(listOf(window), screenWidth, screenHeight).entries
        val rect = Rect()
        val hitEntries = entries.filter { entry ->
            entry.node.getBoundsInScreen(rect)
            rect.intersect(0, 0, screenWidth, screenHeight) && rect.contains(x, y)
        }
        if (hitEntries.isEmpty()) return false
        if (hitEntries.any { ClickFallback.mayBeOutward(it.element.name, it.locator.resourceId, clickable = it.element.clickable) }) return false
        val seen = HashSet<AccessibilityNodeInfo>()
        val candidates = mutableListOf<ClickFallback.Candidate<AccessibilityNodeInfo>>()
        for (entry in hitEntries) {
            val target = ancestorOrSelf(entry.node) { isClickableTarget(it) } ?: continue
            if (!seen.add(target) || !target.isVisibleToUser) continue
            target.getBoundsInScreen(rect)
            if (!rect.intersect(0, 0, screenWidth, screenHeight) || rect.isEmpty) continue
            candidates += ClickFallback.Candidate(
                item = target,
                left = rect.left, top = rect.top, right = rect.right, bottom = rect.bottom,
                label = ScreenReader.labelOf(target).ifBlank { entry.element.name.ifBlank { null } },
                resourceId = target.viewIdResourceName ?: entry.locator.resourceId,
                scrollable = target.isScrollable,
                webView = target.className == WEB_VIEW,
            )
        }
        val picked = ClickFallback.pickTarget(x, y, screenWidth, screenHeight, candidates) ?: return false
        clock.mark()
        return picked.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** \u4f18\u5148\u5bf9\u8282\u70b9(\u6216\u6700\u8fd1\u7684\u53ef\u70b9\u7956\u5148)\u53d1\u70b9\u51fb;\u4e0d\u884c\u518d\u5728\u5176\u4e2d\u5fc3\u505a\u624b\u52bf,\u6700\u540e\u6ce8\u5165\u89e6\u6478\u3002 */
    internal suspend fun click(node: AccessibilityNodeInfo): Boolean {
        val target = ancestorOrSelf(node) { isClickableTarget(it) }
        if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val rect = android.graphics.Rect().also { node.getBoundsInScreen(it) }
        return touch(pacing.within(rect.left, rect.top, rect.right, rect.bottom))
    }

    internal suspend fun tapAt(x: Int, y: Int): Boolean = touch(pacing.near(x, y))

    /** \u5728\u8fd9\u4e00\u70b9\u4e0a\u70b9\u4e00\u4e0b:\u5148\u505c\u4e00\u4f1a\u513f\u518d\u843d\u6307,\u6309\u4f4f\u968f\u673a\u7684\u4e00\u5c0f\u4f1a\u513f\u3002\u65e0\u969c\u788d\u624b\u52bf\u4e0d\u884c\u65f6\u7531\u5185\u7f6e\u52a9\u624b\u6ce8\u5165\u89e6\u6478\u3002 */
    internal suspend fun touch(at: Pair<Int, Int>): Boolean {
        val (x, y) = at
        delay(pacing.approach())
        val press = pacing.press()
        if (a11y.gesture(displayId, Path().apply { moveTo(x.toFloat(), y.toFloat()) }, press)) return true
        if (pacing.paced && injectStroke(listOf(GesturePacing.Point(x.toDouble(), y.toDouble(), 0), GesturePacing.Point(x.toDouble(), y.toDouble(), press)))) return true
        return shell.injectTap(displayId, x, y)
    }

    /**
     * \u4e00\u6839\u624b\u6307\u6cbf [points] \u6ed1\u52a8\u3002\u6709\u8282\u594f\u65f6\u6309 [GesturePacing.stroke] \u6392\u597d\u6bcf\u4e2a\u70b9\u7684\u65f6\u523b,\u7531\u5185\u7f6e\u52a9\u624b\u9010\u70b9\u6ce8\u5165(App \u770b\u5230\u5148\u5feb\u540e\u6162\u7684\u771f\u5b9e\u901f\u5ea6);
     * \u52a9\u624b\u6ce8\u4e0d\u4e86\u65f6\u9000\u56de\u65e0\u969c\u788d\u624b\u52bf\u6cbf\u540c\u4e00\u6761\u5f27\u7ebf\u8d70(\u7cfb\u7edf\u6309\u8def\u5f84\u5300\u901f\u8d70,\u53ea\u5c11\u4e86\u5feb\u6162)\u3002\u4e0d\u52a0\u8282\u594f\u65f6\u548c\u4ee5\u524d\u4e00\u6837:\u65e0\u969c\u788d\u624b\u52bf\u6309\u7ed9\u5b9a\u65f6\u957f\u5300\u901f\u8d70\u6298\u7ebf\u3002
     */
    internal suspend fun drag(points: List<Pair<Int, Int>>, durationMs: Long, bow: Boolean): Boolean {
        if (!pacing.paced) return a11y.gesture(displayId, pathOf(points), durationMs)
        delay(pacing.approach())
        val stroke = pacing.stroke(points.map { it.first.toDouble() to it.second.toDouble() }, durationMs, bow, screenWidth to screenHeight)
        if (injectStroke(stroke.points)) return true
        return a11y.gesture(displayId, pathOf(stroke.points.map { it.x.roundToInt() to it.y.roundToInt() }), stroke.durationMs)
    }

    internal fun injectStroke(points: List<GesturePacing.Point>): Boolean = runCatching {
        shell.injectStroke(
            displayId,
            IntArray(points.size) { points[it].x.roundToInt() },
            IntArray(points.size) { points[it].y.roundToInt() },
            LongArray(points.size) { points[it].t },
        )
    }.getOrDefault(false)

    internal fun pathOf(points: List<Pair<Int, Int>>) = Path().apply {
        moveTo(points.first().first.toFloat(), points.first().second.toFloat())
        points.drop(1).forEach { lineTo(it.first.toFloat(), it.second.toFloat()) }
    }

    /**
     * \u7f51\u9875\u91cc\u7684\u7f16\u8f91\u533a(contenteditable)\u53ea\u8ba4\u771f\u5b9e\u8f93\u5165:SET_TEXT \u53ea\u6539\u4e86\u7f51\u9875\u4e0a\u7684\u5b57,\u7f16\u8f91\u5668\u6536\u4e0d\u5230 input \u4e8b\u4ef6,
     * App \u4f1a\u5f53\u4f5c\u6ca1\u8f93\u5165(\u300c\u5b8c\u6210\u300d\u4e0d\u4eae\u3001\u9000\u51fa\u4e0d\u4fdd\u5b58)\u3002\u8fd9\u7c7b\u8f93\u5165\u6846\u6539\u7528\u9009\u4e2d\u539f\u5185\u5bb9\u518d\u7c98\u8d34\u6216\u6309\u5220\u9664\u952e\u3002
     */
    internal fun inWebView(node: AccessibilityNodeInfo) = ancestorOrSelf(node) { it.className == WEB_VIEW } != null

    /**
     * \u9009\u4e2d\u539f\u5185\u5bb9\u540e\u7c98\u8d34(\u6216\u6309\u5220\u9664\u952e\u6e05\u7a7a)\u3002\u8fd4\u56de null \u8868\u793a\u526a\u8d34\u677f\u4e0d\u80fd\u5b89\u5168\u4f7f\u7528,\u6ca1\u6709\u6539\u52a8\u4efb\u4f55\u6587\u5b57;
     * \u5176\u4f59\u7ed3\u679c\u7528 [AsciiTextKeys] \u4e09\u6001\u8868\u793a\u3002\u9009\u62e9\u5931\u8d25\u65f6\u4e0d\u53d1\u5220\u9664\u6216\u7c98\u8d34,\u907f\u514d\u53ea\u5220\u4e00\u4e2a\u5b57\u7b26\u6216\u5728\u5149\u6807\u5904\u63d2\u5165\u3002
     */
    internal fun inputText(node: AccessibilityNodeInfo, text: String): Int? {
        if (!node.refresh() || !visibleInputTarget(node)) return AsciiTextKeys.NOT_SENT
        val before = node.text?.toString().orEmpty()
        fun selectAll(): Boolean {
            if (!node.refresh() || !visibleInputTarget(node) || node.text?.toString().orEmpty() != before) return false
            if (before.isEmpty()) return true
            val range = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, before.length)
            }
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, range)
        }
        if (text.isEmpty()) {
            if (before.isEmpty()) return AsciiTextKeys.DISPATCHED
            if (!selectAll()) return AsciiTextKeys.NOT_SENT
            if (!node.refresh() || !visibleInputTarget(node)) return AsciiTextKeys.NOT_SENT
            return if (shell.injectKey(displayId, KeyEvent.KEYCODE_DEL)) AsciiTextKeys.DISPATCHED else AsciiTextKeys.UNCONFIRMED
        }
        return withClipboardText(text) {
            if (!selectAll()) return@withClipboardText AsciiTextKeys.NOT_SENT
            if (!node.refresh() || !visibleInputTarget(node)) return@withClipboardText AsciiTextKeys.NOT_SENT
            // \u6807\u51c6\u52a8\u4f5c\u8fd4\u56de false \u65f6\u4e5f\u53ef\u80fd\u5df2\u7ecf\u4ea7\u751f\u6548\u679c;\u6309\u4e0d\u786e\u5b9a\u5904\u7406,\u4e0d\u8865\u53d1\u5feb\u6377\u952e\u3002
            if (!node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return@withClipboardText AsciiTextKeys.UNCONFIRMED
            // App \u662f\u5f02\u6b65\u53bb\u8bfb\u526a\u8d34\u677f\u7684:\u7b49\u5b57\u53d8\u4e86\u518d\u8fd8\u539f,\u6700\u591a\u7b49\u4e00\u4f1a\u513f
            val deadline = SystemClock.uptimeMillis() + PASTE_WAIT_MS
            while (SystemClock.uptimeMillis() < deadline) {
                if (node.refresh() && node.text?.toString().orEmpty() != before) break
                Thread.sleep(POLL_MS)
            }
            AsciiTextKeys.DISPATCHED
        }
    }

    /** \u6301\u6709\u5168\u5c40\u526a\u8d34\u677f\u9501\u540c\u6b65\u6267\u884c;\u8bbe\u7f6e\u540e\u4e0d\u8bba\u7ed3\u679c\u90fd\u5c3d\u91cf\u7559\u5e95,\u53ea\u6709\u786e\u8ba4\u6062\u590d\u5b8c\u6210\u624d\u6e05\u9664\u6301\u6709\u6807\u8bb0\u548c\u52a0\u5bc6\u7559\u5e95\u3002 */
    internal fun withClipboardText(text: String, action: () -> Int): Int? {
        clipLock.lock()
        try {
            clipHeld(true)
            val set = runCatching { shell.setClipText(text) }.getOrDefault(ShellService.CLIP_FAILED)
            runCatching { shell.savedClipText() }.getOrNull()?.let { clipSaved(it, text) }
            if (set != ShellService.CLIP_SET) return null
            return action()
        } finally {
            val restored = runCatching { shell.restoreClip() }.getOrDefault(false)
            try {
                if (restored) clipHeld(false)
            } finally {
                clipLock.unlock()
            }
        }
    }

    internal fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        if (!node.refresh() || !visibleInputTarget(node)) return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    internal inline fun ancestorOrSelf(node: AccessibilityNodeInfo, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        var depth = 0
        while (n != null && depth <= MAX_ANCESTORS) {
            if (test(n)) return n
            n = n.parent
            depth++
        }
        return null
    }

    internal fun descendant(node: AccessibilityNodeInfo, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(node) }
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 500) {
            val n = queue.removeFirst()
            if (test(n)) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
        }
        return null
    }

    // ---------- \u753b\u9762 ----------

    /** \u9884\u89c8\u5e27\u7684\u7c97\u7c92\u5ea6\u4eae\u5ea6\u683c\u5b50;\u6ca1\u6709\u753b\u9762\u65f6\u4e3a null\u3002 */
    internal fun frameSignature(): IntArray? {
        val bmp = display.current?.frames?.value ?: return null
        return runCatching { FrameMath.lumaGrid(bmp.width, bmp.height, bmp::getPixel) }.getOrNull()
    }

    /** \u753b\u9762\u662f\u5426\u5168\u9ed1;\u5b89\u5168\u7a97\u53e3\u548c\u865a\u62df\u5c4f\u5408\u6210\u5931\u8d25\u90fd\u53ef\u80fd\u4ea7\u751f\u8fd9\u79cd\u5e27,\u4e0d\u80fd\u5355\u9760\u5b83\u5224\u539f\u56e0\u3002 */
    internal fun frameBlack(): Boolean? {
        val bmp = display.current?.frames?.value ?: return null
        return runCatching { FrameMath.isBlack(bmp.width, bmp.height, bmp::getPixel) }.getOrNull()
    }

    // ---------- \u4e8b\u4ef6\u65f6\u949f ----------

    /** \u8bb0\u5f55\u8fd9\u5757\u5c4f\u4e0a\u6700\u8fd1\u4e00\u6b21\u754c\u9762\u4e8b\u4ef6\u7684\u65f6\u95f4\u3002 */
    internal class EventClock {
        internal val last = AtomicLong(SystemClock.uptimeMillis())
        fun mark() = last.set(SystemClock.uptimeMillis())
        fun quietForMs() = SystemClock.uptimeMillis() - last.get()

        /** \u7b49\u5230\u8fde\u7eed [quietMs] \u6ca1\u6709\u754c\u9762\u4e8b\u4ef6;[capMs] \u5185\u7b49\u5230\u8fd4\u56de true\u3002 */
        suspend fun awaitQuiet(quietMs: Long, capMs: Long): Boolean {
            val deadline = SystemClock.uptimeMillis() + capMs.coerceAtLeast(0)
            while (true) {
                val now = SystemClock.uptimeMillis()
                val quietFor = now - last.get()
                if (quietFor >= quietMs) return true
                if (now >= deadline) return false
                delay(min(quietMs - quietFor, deadline - now).coerceIn(10, 100))
            }
        }
    }

    /** \u5728\u8ba2\u9605\u8be5\u5c4f\u65e0\u969c\u788d\u4e8b\u4ef6\u671f\u95f4\u6267\u884c [block];\u8ba2\u9605\u5148\u4e8e block \u5efa\u7acb,\u4e0d\u4f1a\u6f0f\u6389\u52a8\u4f5c\u5f15\u8d77\u7684\u7b2c\u4e00\u6279\u4e8b\u4ef6\u3002 */
    internal suspend fun <T> withEventClock(block: suspend (EventClock) -> T): T = coroutineScope {
        val clock = EventClock()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            a11y.eventsFor(displayId).collect { if (it.eventType and IGNORED_EVENTS == 0) clock.mark() }
        }
        try {
            block(clock)
        } finally {
            job.cancel()
        }
    }

    internal companion object {
        const val TAG = "OrbitScreen"
        /** \u52a8\u4f5c\u5f00\u59cb\u540e\u591a\u4e45\u4e4b\u5185\u4e3b\u5c4f\u5192\u51fa\u6765\u7684\u4efb\u52a1\u7b97\u8fd9\u4e2a\u52a8\u4f5c\u5f00\u51fa\u6765\u7684\u3002 */
        const val SPILL_WINDOW_MS = 6_000L
        /**
         * \u7a97\u53e3\u7684\u5bbd\u3001\u9ad8\u90fd\u81f3\u5c11\u6709\u4e3b\u5c4f\u7684\u8fd9\u4e48\u591a\u624d\u7b97\u6574\u5c4f\u7684\u9875\u9762;\u6bd4\u8fd9\u5c0f\u7684\u662f\u5bf9\u8bdd\u6846\u3001\u5e95\u90e8\u5f39\u5c42\u4e00\u7c7b\u3002
         * \u7559\u5f97\u5bbd\u4e00\u4e9b:\u72b6\u6001\u680f\u3001\u5bfc\u822a\u680f\u3001\u6316\u5b54\u4f1a\u8ba9\u6574\u5c4f App \u7684\u7a97\u53e3\u4e5f\u6bd4\u5c4f\u5c0f\u4e00\u622a,\u6a2a\u5c4f\u65f6\u5bfc\u822a\u680f\u8fd8\u5728\u4fa7\u8fb9\u3002
         */
        const val FULL_SCREEN_SHARE = 0.8f
        /** \u521a\u5192\u51fa\u6765\u7684\u7a97\u53e3\u53ef\u80fd\u8fd8\u5728\u5f00\u573a\u52a8\u753b\u91cc:\u7b49\u8fd9\u4e48\u4e45\u518d\u770b\u4e00\u6b21,\u786e\u8ba4\u5b83\u662f\u4e0d\u662f\u4e00\u76f4\u4e0d\u662f\u6574\u5c4f\u3002 */
        const val POPUP_SETTLE_MS = 300L
        const val MAX_USER_TAPS = 32
        /** \u7528\u6237\u5728\u4e3b\u5c4f\u7684\u9009\u62e9\u6846\u91cc\u9009\u4e86\u4e4b\u540e,\u7b49\u9009\u4e2d\u7684 App \u4e0a\u6765\u6700\u591a\u591a\u4e45;\u7b49\u7740\u7528\u6237\u9009\u65f6\u591a\u4e45\u770b\u4e00\u6b21\u3002 */
        const val PICK_WAIT_MS = 3_000L
        const val PICK_POLL_MS = 300L
        /** \u9009\u62e9\u6846\u5173\u6389\u4e4b\u524d\u591a\u4e45\u5192\u51fa\u6765\u7684\u4e5f\u7b97\u9009\u51fa\u6765\u7684(\u770b\u9009\u62e9\u6846\u5173\u6ca1\u5173\u662f\u9694\u4e00\u4f1a\u513f\u770b\u4e00\u6b21\u7684)\u3002 */
        const val PICK_SLACK_MS = 1_000L
        /** \u9009\u51fa\u6765\u7684 App \u4e0a\u6765\u540e,\u81f3\u591a\u7b49\u8fd9\u4e48\u4e45\u8bfb\u5b83\u7684\u7a97\u53e3,\u770b\u8981\u4e0d\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u3002 */
        const val PICK_READ_MS = 2_000L
        val NO_APP_OPEN = ActionResult.Failed("no_app_open")
        const val NO_FOCUS = "no_focus"
        const val EDITOR_NOT_VISIBLE = "editor_not_visible"
        const val PER_USER_RANGE = 100_000
        /** Orbit \u6240\u5728\u7684\u7528\u6237:\u672c\u6765\u90a3\u4efd App \u5728\u8fd9\u91cc\u3002 */
        val myUser: Int get() = AppCopyReader.myUser
        const val COPY_NOT_FOUND = "copy_not_found"
        const val COPY_NOT_OPENED = "copy_not_opened"
        const val PASTE_UNAVAILABLE = "paste_unavailable"
        const val INPUT_NOT_SENT = "input_not_sent"
        const val HINT_PASTE_BLOCKED = "The clipboard could not be used safely right now. " +
            "Call hand_to_user so the user can type in this field."
        val IN_USE_BY_OTHER = ActionResult.Failed(APP_IN_USE_BY_OTHER_TASK)

        const val QUIET_MS = 500L

        /** \u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u7684\u90a3\u5757\u53ef\u6eda\u52a8\u5185\u5bb9\u81f3\u5c11\u5360\u5c4f\u5e55\u8fd9\u4e48\u5927\u3002 */
        const val IDLE_MIN_AREA = 0.5

        /** \u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u4e00\u4e0b\u81f3\u5c11\u8fd9\u4e48\u591a\u50cf\u7d20(\u518d\u5c11\u770b\u4e0d\u51fa)\u3002 */
        const val IDLE_MIN_PX = 8

        /** \u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u4e00\u4e0b\u7684\u65f6\u957f:\u591f\u6162,\u5f53\u6162\u62d6,\u505c\u7a33\u518d\u62ac\u624b\u3002 */
        const val IDLE_SCROLL_MS = 900L
        const val CHECK_CAP_MS = 1_500L
        const val SECOND_LOOK_QUIET_MS = 300L
        const val SECOND_LOOK_CAP_MS = 800L
        const val SETTLE_CAP_MS = 2_000L
        const val READBACK_QUIET_MS = 200L
        const val READBACK_CAP_MS = 800L
        const val LAUNCH_WAIT_MS = 5_000L
        const val IN_USE_RETRY_MS = 3_000L
        const val IN_USE_POLL_MS = 500L
        const val POLL_MS = 100L
        /** \u8bbe\u95f9\u949f\u540e\u7b49\u7cfb\u7edf\u7684\u4e0b\u4e00\u4e2a\u95f9\u949f\u53d8,\u6700\u591a\u8fd9\u4e48\u4e45\u3001\u8fd9\u4e48\u4e45\u770b\u4e00\u6b21\u3002 */
        const val ALARM_WAIT_MS = 3_000L
        const val ALARM_POLL_MS = 150L
        const val SYSTEM_ACTION_REQUEST = 0x5A
        /** \u62d6\u6eda\u8f6e\u7684\u65f6\u957f:\u4e0d\u77ed\u4e8e\u8282\u594f\u91cc\u7684\u6162\u62d6\u65f6\u957f,\u677e\u624b\u65f6\u5df2\u7ecf\u505c\u4f4f\u3002 */
        const val WHEEL_DRAG_MS = 1_000L
        /** \u6162\u62d6\u62d6\u4e0d\u52a8\u65f6\u5feb\u5212\u4e00\u4e0b\u7684\u65f6\u957f(\u50cf\u4eba\u624b\u5212\u6eda\u8f6e)\u3002 */
        const val WHEEL_SWIPE_MS = 400L
        const val TYPE_ATTEMPTS = 2
        const val WEB_VIEW = "android.webkit.WebView"
        const val PASTE_WAIT_MS = 1_500L
        const val PASTE_MENU_MIN_HOLD_MS = 800L
        const val PASTE_MENU_WAIT_MS = 3_000L
        const val HINT_PASTE_UNAVAILABLE = "This field only receives real input (it needs a paste), but the clipboard could not be used safely, " +
            "so the text may only be displayed and the app may not have received it. Check that the app reacted (e.g. its save button became enabled) " +
            "before relying on it; if it did not, call hand_to_user so the user can type it."
        const val HINT_TAPPED_TO_FOCUS = "The element you gave is not a text field itself, so it was tapped first and the text went into the field that got focus after the tap (often a separate search page). Check which field holds your text before submitting."
        const val HINT_FIELD_REPLACED = "Tapping the field opened a new input in its place (often a separate search page), so the text went into the field that holds focus now. Check which field holds your text before submitting."
        const val HINT_FOCUS_UNCONFIRMED = "The field did not confirm input focus after both focus and tap, so the text was written directly. Trust the readback verification, not the focus state."
        const val FOCUS_WAIT_MS = 2_000L
        const val SAME_FIELD_SIZE = 0.03
        val SEARCH_WORDS = listOf("\u641c\u7d22", "\u641c\u4e00\u641c", "\u67e5\u627e", "search")
        const val HINT_READBACK_FROZEN = "The field keeps reporting the same text, so what was typed could not be read back; " +
            "but new text containing it appeared on the screen after typing (e.g. suggestions), so the app seems to have received it. Observe to check before submitting."
        const val HINT_SHARE_PICKER = "The system is asking which of the app's share screens to use (the screen lists them). " +
            "Tap the one the task needs (for a message, the one that sends to a contact or chat); do not share again."
        const val HINT_COLD_IGNORED = "coldIgnored: app has a task outside Orbit's screen, so it was not restarted (that would wipe the user's state there). It was opened as-is; navigate back to its start screen yourself if needed."
        const val MAX_ANCESTORS = 8

        // \u60ac\u505c\u3001\u89e6\u6478\u63a2\u7d22\u3001\u624b\u52bf\u8bc6\u522b\u3001\u65e0\u969c\u788d\u7126\u70b9\u8fd9\u4e9b\u4e0d\u662f\u754c\u9762\u5185\u5bb9\u7684\u53d8\u5316
        const val IGNORED_EVENTS = AccessibilityEvent.TYPE_VIEW_HOVER_ENTER or AccessibilityEvent.TYPE_VIEW_HOVER_EXIT or
            AccessibilityEvent.TYPE_TOUCH_EXPLORATION_GESTURE_START or AccessibilityEvent.TYPE_TOUCH_EXPLORATION_GESTURE_END or
            AccessibilityEvent.TYPE_GESTURE_DETECTION_START or AccessibilityEvent.TYPE_GESTURE_DETECTION_END or
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START or AccessibilityEvent.TYPE_TOUCH_INTERACTION_END or
            AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED or AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED
    }
}

/** \u684c\u9762\u4e0a\u80fd\u6253\u5f00\u7684 App(\u5305\u540d, \u663e\u793a\u540d),\u4e0d\u542b Orbit \u81ea\u5df1;\u53ea\u7528\u5305\u7ba1\u7406\u5668,\u4e0d\u8981\u5185\u7f6e\u52a9\u624b\u548c\u65e0\u969c\u788d\u3002 */
fun launchableApps(pm: android.content.pm.PackageManager, ownPackage: String): List<Pair<String, String>> {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcher, 0)
        .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        .filter { it.first != ownPackage }
        .distinctBy { it.first }
        .sortedBy { it.second }
}
