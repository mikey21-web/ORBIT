package com.orbit.assistant.cap.phone.a11y

import android.accounts.AccountManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.core.screen.uistate.LaunchChoice
import com.orbit.assistant.core.screen.uistate.LaunchChooser
import com.orbit.assistant.core.screen.uistate.OpenedElsewhere
import com.orbit.assistant.cap.phone.shell.MainScreenWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u300cApp \u88ab\u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u300d\u7684\u6574\u5757\u5904\u7406:\u52a8\u4f5c\u524d\u540e\u76ef\u68a2\u4e3b\u5c4f\u5192\u51fa\u6765\u7684\u4efb\u52a1,\u628a\u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684 App \u632a\u56de Orbit \u7684\u5c4f,
 * \u6216\u7b49\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009\u5b8c/\u4eb2\u624b\u5904\u7406\u5b8c\u3002\u5171\u4eab [AndroidScreen] \u7684\u5b57\u6bb5\u4e0e\u65b9\u6cd5\u7ecf [screen] \u540e\u5411\u5f15\u7528\u8bbf\u95ee\u3002
 */
internal class ScreenSpill(private val screen: AndroidScreen) {

    /** \u4e00\u6b21\u52a8\u4f5c\u7684\u76ef\u68a2:[since] \u5f00\u59cb\u7684\u65f6\u523b,[topBefore] \u90a3\u65f6\u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1,[agentTopBefore] \u90a3\u65f6 Orbit \u5c4f\u4e0a\u6700\u4e0a\u9762\u7684\u4efb\u52a1,
     * [userActiveBefore] \u52a8\u4f5c\u5f00\u59cb\u524d\u7528\u6237\u521a\u5728\u4e3b\u5c4f\u4e0a\u52a8\u8fc7\u624b\u3002 */
    internal class Watch(val since: Long, val topBefore: Int, val agentTopBefore: Int, val userActiveBefore: Boolean)

    /** \u632a\u56de\u6765\u7684 App \u548c(\u7cfb\u7edf\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u65f6)\u8ba4\u51fa\u7684\u9009\u9879\u3002 */
    internal class Spill(val opened: OpenedElsewhere, val chooser: LaunchChoice?)

    /** \u6700\u8fd1\u4e00\u6b21\u52a8\u4f5c\u7684\u76ef\u68a2;\u8fc7\u4e86 [AndroidScreen.SPILL_WINDOW_MS] \u6e05\u6389\u3002 */
    @Volatile internal var watch: Watch? = null

    /** \u5df2\u7ecf\u5224\u8fc7\u7684\u8bb0\u5f55\u5230\u54ea\u4e2a\u65f6\u523b:\u540c\u4e00\u6761\u4e0d\u5224\u4e24\u6b21\u3002 */
    @Volatile internal var consumed = 0L

    /** \u4ece\u7528\u6237\u4e3b\u5c4f\u632a\u56de Orbit \u5c4f\u4e0a\u7684\u4efb\u52a1,\u548c\u4ece\u5b83\u4eec\u91cc\u9762\u6253\u5f00\u7684:\u5b83\u4eec\u5728\u6700\u4e0a\u9762\u7b97\u76ee\u6807 App \u6253\u5f00\u7684,\u4e0d\u7b97\u88ab\u5207\u8d70\u3002 */
    internal val adopted: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    internal val _userPick = MutableStateFlow<AndroidScreen.UserPick?>(null)
    /** \u6b63\u7b49\u7740\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009;\u4efb\u52a1\u636e\u6b64\u505c\u4f4f,\u80f6\u56ca\u4e0a\u8bf7\u7528\u6237\u9009\u4e00\u4e0b\u3002 */
    internal val userPick: StateFlow<AndroidScreen.UserPick?> = _userPick.asStateFlow()

    /** \u7b49\u7528\u6237\u7684\u90a3\u4e9b\u4e8b\u529e\u5b8c\u4e4b\u540e\u8981\u544a\u8bc9\u6a21\u578b\u7684,\u4e0b\u4e00\u6b21\u8bfb\u5c4f\u6216\u52a8\u4f5c\u65f6\u62a5\u51fa\u53bb\u3002 */
    @Volatile internal var pendingReport: Spill? = null

    /** \u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u70b9\u4e1c\u897f\u7684\u65f6\u523b\u548c\u5305(\u53ea\u5728\u52a8\u4f5c\u524d\u540e\u90a3\u4e00\u5c0f\u6bb5\u91cc\u8bb0)\u3002 */
    internal val userTaps = java.util.concurrent.ConcurrentLinkedDeque<MainScreenSpill.Tap>()

    /** \u4e0a\u4e00\u6b21\u52a8\u4f5c\u5f00\u59cb\u65f6\u4e3b\u5c4f\u4ea4\u4e92\u8ba1\u6570;\u4e24\u6b21\u52a8\u4f5c\u4e4b\u95f4\u8ba1\u6570\u53d8\u4e86,\u8bf4\u660e\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u52a8\u8fc7\u624b(\u52a8\u4f5c\u524d\u7684\u70b9\u6309,\u65f6\u95f4\u70b9\u62ff\u4e0d\u5230)\u3002 */
    @Volatile internal var lastInteractions = -1L
    internal val spillScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile internal var tapWatch: Job? = null
    @Volatile internal var tapWatchUntil = 0L

    /** \u7528\u6237\u56de\u4e3b\u5c4f\u684c\u9762\u7684\u5bfc\u822a\u8bc1\u636e\uff1b\u684c\u9762 App \u6309 HOME \u89e3\u6790\uff0c\u4e0d\u5199\u6b7b\u3002 */
    internal val homeApps: Set<String> by lazy {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        runCatching { screen.a11y.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName } }.getOrDefault(emptyList()).toSet()
    }

    /** \u4e0d\u7b97\u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684:Orbit \u81ea\u5df1\u3001\u684c\u9762 App\u3002 */
    internal val notSpills: Set<String> by lazy { homeApps + screen.a11y.packageName }

    /** \u52a8\u4f5c\u4e4b\u524d:\u8bf7\u5185\u7f6e\u52a9\u624b\u76ef\u7740\u4e3b\u5c4f,\u8bb0\u4e0b\u6b64\u523b\u4e24\u5757\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1;\u6ca1\u6709\u5c4f\u3001\u63a5\u7ba1\u4e2d\u6216\u52a9\u624b\u4e0d\u652f\u6301\u65f6\u4e3a null(\u4e0d\u76ef)\u3002 */
    internal fun armSpillWatch(): Watch? {
        if (!screen.hasDisplay || screen.handedOver()) return null
        val count = ScreenAccessibility.mainInteractionCount()
        val userActiveBefore = lastInteractions >= 0 && count != lastInteractions
        lastInteractions = count
        val since = SystemClock.uptimeMillis()
        watchUserTaps(since + AndroidScreen.SPILL_WINDOW_MS)
        val top = runCatching { screen.shell.watchMainScreen(AndroidScreen.SPILL_WINDOW_MS.toInt()) }.getOrNull() ?: return null
        val agentTop = runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)
        return Watch(since, top, agentTop, userActiveBefore).also { watch = it }
    }

    /** \u76ef\u68a2\u671f\u95f4\u8bb0\u4e0b\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u7684\u70b9\u6309(Orbit \u81ea\u5df1\u7684\u6d6e\u5c42\u4e0d\u7b97);\u5230\u671f\u81ea\u5df1\u505c\u3002 */
    internal fun watchUserTaps(until: Long) {
        tapWatchUntil = maxOf(tapWatchUntil, until)
        if (tapWatch?.isActive == true) return
        tapWatch = spillScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val collecting = launch(start = CoroutineStart.UNDISPATCHED) {
                screen.a11y.eventsFor(Display.DEFAULT_DISPLAY).collect { e ->
                    val systemTouch = e.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START
                    if (MainScreenSpill.isUserTap(e.eventType) &&
                        // Orbit \u6d6e\u5c42\u81ea\u5df1\u7684\u63a7\u4ef6\u70b9\u51fb\u4e0d\u662f\u7528\u6237\u6253\u5f00\u4e86\u522b\u7684 App;\u7cfb\u7edf\u89e6\u6478\u4e8b\u4ef6\u6ca1\u6709\u8fd9\u79cd\u5305\u540d\u6b67\u4e49
                        (systemTouch || e.packageName?.toString() != screen.a11y.packageName)
                    ) {
                        // \u7cfb\u7edf\u89e6\u6478\u4e8b\u4ef6\u5e26\u6709\u771f\u5b9e\u53d1\u751f\u65f6\u523b;\u901a\u77e5\u680f\u3001\u684c\u9762\u7b49\u4e0d\u53d1\u63a7\u4ef6\u70b9\u51fb\u4e8b\u4ef6\u7684\u5165\u53e3\u4e5f\u4e0d\u80fd\u6f0f\u6389
                        val at = if (systemTouch) e.eventTime else SystemClock.uptimeMillis()
                        userTaps.addLast(MainScreenSpill.Tap(at, e.packageName?.toString()))
                        while (userTaps.size > AndroidScreen.MAX_USER_TAPS) userTaps.pollFirst()
                    }
                }
            }
            while (true) {
                val left = tapWatchUntil - SystemClock.uptimeMillis()
                if (left <= 0) break
                delay(left)
            }
            collecting.cancel()
        }
    }

    /**
     * \u52a8\u4f5c\u4e4b\u540e:\u95ee\u5185\u7f6e\u52a9\u624b\u8fd9\u6b21\u52a8\u4f5c\u5f00\u59cb\u540e\u4e3b\u5c4f\u5192\u51fa\u6765\u7684\u4efb\u52a1,\u6309 [MainScreenSpill] \u5224;\u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684\u632a\u56de Orbit \u7684\u5c4f,
     * \u5f00\u5728\u7528\u6237\u6b63\u7528\u7740\u7684 App \u91cc\u7684\u53ea\u62a5\u4e0d\u52a8\u3002\u6ca1\u6709\u4e3a null\u3002
     */
    internal suspend fun takeSpill(w: Watch?): Spill? {
        if (w == null || screen.handedOver()) return null
        val b = runCatching { screen.shell.mainArrivals(maxOf(w.since, consumed + 1)) }.getOrNull() ?: return null
        val arrivals = parseArrivals(b)
        arrivals.maxOfOrNull { it.at }?.let { consumed = maxOf(consumed, it) }
        var last: Spill? = null
        for (v in MainScreenSpill.decide(arrivals, w.since, AndroidScreen.SPILL_WINDOW_MS, w.topBefore, notSpills, userTaps.toList(), homeApps, w.userActiveBefore)) {
            val a = v.arrival
            val pkg = a.packageName ?: continue
            // \u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u7684\u4e0d\u5728\u5e94\u7528\u8bbf\u95ee\u8fb9\u754c\u770b\u7684\u90a3\u5757\u5c4f\u4e0a:\u88ab\u7981\u7528\u7684\u4e0d\u632a\u3001\u4e0d\u8bfb
            screen.appAccess.current().denial(pkg)?.let { throw it }
            last = when (v) {
                // \u7cfb\u7edf\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u7684\u5148\u6309\u9009\u62e9\u6846\u5904\u7406;\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u7684\u5f39\u7a97(\u767b\u5f55\u9a8c\u8bc1\u3001\u8d26\u53f7\u786e\u8ba4\u4e00\u7c7b)\u7559\u5728\u4e3b\u5c4f,\u4e0d\u632a\u5230 Orbit \u7684\u5c4f\u4e0a
                is MainScreenSpill.PullBack -> leaveForUser(a, pkg, w) ?: leavePopup(a, pkg) ?: pullBack(a, pkg) ?: last
                is MainScreenSpill.InUse -> Spill(OpenedElsewhere(pkg, screen.appLabel(pkg), pulledBack = false, inProfile = inProfileOf(pkg, a.userId)), null)
            }
        }
        if (last != null) Log.i(AndroidScreen.TAG, "opened on the main screen after an action: ${last.opened}")
        return last
    }

    /**
     * \u4e0a\u4e00\u6b21\u52a8\u4f5c\u7684\u76ef\u68a2\u8fd8\u6ca1\u8fc7\u671f\u65f6\u518d\u95ee\u4e00\u6b21(\u90a3\u4e2a\u52a8\u4f5c\u8fc7\u4e86\u4e00\u4f1a\u513f\u624d\u5f00\u51fa\u6765\u7684);\u8fc7\u671f\u4e86\u5c31\u6e05\u6389\u3002
     * \u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009\u5b8c\u3001\u5904\u7406\u5b8c\u4e4b\u540e\u8981\u8bf4\u7684,\u5148\u8bf4\u8fd9\u4e2a\u3002
     */
    internal suspend fun lateSpill(): Spill? {
        pendingReport?.let { pendingReport = null; return it }
        val w = watch ?: return null
        val spill = takeSpill(w)
        if (SystemClock.uptimeMillis() > w.since + AndroidScreen.SPILL_WINDOW_MS) watch = null
        return spill
    }

    /**
     * \u5192\u5230\u4e3b\u5c4f\u4e0a\u7684\u662f\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u7684\u5f39\u7a97(\u767b\u5f55\u9a8c\u8bc1\u3001\u8d26\u53f7\u786e\u8ba4\u3001\u4ed8\u6b3e\u786e\u8ba4\u4e00\u7c7b):\u4e0d\u632a,\u7559\u5728\u7528\u6237\u5c4f\u4e0a\u3002
     * \u5224\u636e:\u7cfb\u7edf\u8d26\u53f7\u767b\u5f55\u670d\u52a1(\u767b\u8bb0\u4e86\u8d26\u53f7\u8ba4\u8bc1\u5668\u3001\u6ca1\u6709\u684c\u9762\u56fe\u6807\u7684\u5305)\u7684\u9875\u9762,\u9876\u5c42\u7a97\u53e3\u4e0d\u662f\u6574\u5c4f(\u5bf9\u8bdd\u6846\u3001\u5e95\u90e8\u5f39\u5c42),\u7a97\u53e3\u91cc\u6709\u5bc6\u7801\u6846,\u6216\u9875\u9762\u672c\u8eab\u4e0d\u8fdb\u6700\u8fd1\u4efb\u52a1(excludeFromRecents)\u3002
     * \u8fd9\u7c7b\u7a97\u53e3\u632a\u5230 Orbit \u7684\u5c4f\u4e0a\u5c31\u4ece\u7528\u6237\u773c\u524d\u6d88\u5931,\u7528\u6237\u4e5f\u5c31\u6ca1\u6cd5\u5728\u4e3b\u5c4f\u4e0a\u70b9\u786e\u8ba4\u3002\u4e0d\u662f\u4e3a null\u3002
     * noHistory \u4e0d\u7b97:\u5f88\u591a App \u7684\u5f00\u5c4f\u9875\u5e26\u7740\u5b83,\u7b97\u8fdb\u6765\u5c31\u628a\u666e\u901a App \u5f53\u6210\u4e86\u5f39\u7a97\u3002
     */
    internal suspend fun leavePopup(a: MainScreenSpill.Arrival, pkg: String): Spill? =
        if (needsUserWindow(a, pkg)) popup(a, pkg) else null

    /** \u4e3b\u5c4f\u4e0a\u8fd9\u4e2a\u4efb\u52a1\u7684\u9876\u5c42\u7a97\u53e3\u662f\u4e0d\u662f\u4e00\u4e2a\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u7684\u5f39\u7a97(\u89c1 [leavePopup])\u3002\u6700\u591a\u591a\u7b49\u4e24\u6b21 [AndroidScreen.POPUP_SETTLE_MS]\u3002 */
    internal suspend fun needsUserWindow(a: MainScreenSpill.Arrival, pkg: String): Boolean {
        if (isAuthenticatorUi(pkg)) return true
        val activity = a.topActivity?.let {
            runCatching { screen.a11y.packageManager.getActivityInfo(ComponentName(pkg, it), 0) }.getOrNull()
        }
        if (activity != null && activity.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0) return true
        val metrics = screen.a11y.resources.displayMetrics
        // \u521a\u5192\u51fa\u6765\u7684\u7a97\u53e3\u53ef\u80fd\u8fd8\u5728\u5f00\u573a\u52a8\u753b\u91cc(\u753b\u5f97\u6bd4\u6574\u5c4f\u5c0f),\u7b49\u5b83\u505c\u7a33\u518d\u770b\u4e00\u6b21,\u514d\u5f97\u628a\u666e\u901a App \u5f53\u6210\u5f39\u7a97
        var window = topWindowOf(pkg)
        if (window == null) {
            delay(AndroidScreen.POPUP_SETTLE_MS)
            window = topWindowOf(pkg) ?: return false
        }
        if (isNarrow(window, metrics)) {
            delay(AndroidScreen.POPUP_SETTLE_MS)
            val settled = topWindowOf(pkg) ?: return false
            if (isNarrow(settled, metrics)) return true
            window = settled
        }
        return ScreenReader.read(listOf(window), metrics.widthPixels, metrics.heightPixels).passwordField
    }

    internal fun topWindowOf(pkg: String): AccessibilityWindowInfo? =
        ScreenReader.contentWindows(screen.a11y.windowsOn(Display.DEFAULT_DISPLAY)).firstOrNull { it.root?.packageName?.toString() == pkg }

    /**
     * \u8fd9\u4e2a\u5305\u662f\u4e0d\u662f\u7cfb\u7edf\u7684\u8d26\u53f7\u767b\u5f55\u670d\u52a1:\u767b\u8bb0\u4e86\u8d26\u53f7\u8ba4\u8bc1\u5668(AccountManager.authenticatorTypes,\u5e73\u53f0\u6570\u636e),\u81ea\u5df1\u53c8\u6ca1\u6709\u684c\u9762\u56fe\u6807
     * (\u6ca1\u6709 LAUNCHER \u5165\u53e3)\u3002\u8fd9\u79cd\u5305\u6ca1\u6709\u81ea\u5df1\u7684\u9996\u9875,\u5192\u5230\u4e3b\u5c4f\u4e0a\u7684\u53ea\u4f1a\u662f\u52a0\u8d26\u53f7\u3001\u767b\u5f55\u3001\u9a8c\u8bc1\u3001\u9a8c\u8bc1\u7801\u4e00\u7c7b\u9875\u9762,\u672c\u8eab\u5c31\u662f\u7528\u6237\u7684\u4e8b,
     * \u6574\u5c4f\u3001\u6ca1\u6709\u5bc6\u7801\u6846\u4e5f\u4e0d\u80fd\u632a\u5230 Orbit \u7684\u5c4f\u4e0a\u3002\u6709\u684c\u9762\u56fe\u6807\u7684\u8ba4\u8bc1\u5668\u5305(\u540c\u6b65\u8054\u7cfb\u4eba\u7684\u804a\u5929 App\u3001\u90ae\u7bb1 App \u7b49)\u4e0d\u7b97,
     * \u5b83\u4eec\u7684\u4f1a\u8bdd\u3001\u5206\u4eab\u3001\u5199\u4fe1\u9875\u7167\u5e38\u632a\u56de\u3002\u8ba4\u8bc1\u5668\u8868\u6bcf\u6b21\u73b0\u8bfb:\u65b0\u88c5\u7684\u8ba4\u8bc1\u5668\u4e5f\u8ba4\u5f97\u51fa,\u8fd9\u4e00\u6b65\u53ea\u5728\u6709\u9875\u9762\u5192\u5230\u4e3b\u5c4f\u65f6\u624d\u8d70\u3002
     */
    internal fun isAuthenticatorUi(pkg: String): Boolean {
        val authenticators = runCatching { AccountManager.get(screen.a11y).authenticatorTypes.mapNotNull { it.packageName }.toSet() }
            .getOrDefault(emptySet())
        if (pkg !in authenticators) return false
        // \u6709\u684c\u9762\u56fe\u6807\u7684\u5305\u5bf9 Orbit \u4e00\u5b9a\u770b\u5f97\u89c1(\u6e05\u5355\u91cc\u67e5\u4e86 LAUNCHER);\u67e5\u4e0d\u5230\u624d\u7b97\u6ca1\u6709
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val hasLauncher = runCatching { screen.a11y.packageManager.queryIntentActivities(launcher, 0).isNotEmpty() }.getOrDefault(true)
        return MainScreenSpill.authenticatorUi(pkg, authenticators, hasLauncher)
    }

    /** \u7a97\u53e3\u6ca1\u6709\u906e\u4f4f\u6574\u5757\u5c4f:\u5bf9\u8bdd\u6846\u3001\u5e95\u90e8\u5f39\u5c42\u3001\u60ac\u6d6e\u7a97\u4e00\u7c7b\u3002 */
    internal fun isNarrow(window: AccessibilityWindowInfo, metrics: android.util.DisplayMetrics): Boolean {
        val bounds = Rect()
        window.getBoundsInScreen(bounds)
        return bounds.width() < metrics.widthPixels * AndroidScreen.FULL_SCREEN_SHARE || bounds.height() < metrics.heightPixels * AndroidScreen.FULL_SCREEN_SHARE
    }

    internal suspend fun popup(a: MainScreenSpill.Arrival, pkg: String): Spill =
        Spill(OpenedElsewhere(pkg, screen.appLabel(pkg), pulledBack = false, inProfile = inProfileOf(pkg, a.userId), needsUser = true), null)

    /**
     * \u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684\u662f\u7cfb\u7edf\u95ee\u300c\u7528\u54ea\u4e00\u4e2a\u6253\u5f00\u300d\u7684\u7a97\u53e3(\u7cfb\u7edf\u7684\u9009\u62e9\u5668,\u6216\u7cfb\u7edf\u5305\u7684\u7a97\u53e3\u91cc\u7684\u9009\u9879\u5bf9\u5f97\u4e0a\u88c5\u4e86\u4e24\u4efd\u7684 App;
     * \u5404\u7cfb\u7edf\u7684\u9009\u62e9\u6846\u4e0d\u4e00\u5b9a\u662f\u539f\u7248\u90a3\u4e2a):\u4e0d\u632a,\u7559\u7ed9\u7528\u6237\u5728\u81ea\u5df1\u5c4f\u4e0a\u9009,\u8bb0\u4e0b\u6765\u8ba9\u4efb\u52a1\u7b49\u7740\u3002\u4e0d\u662f\u4e3a null\u3002
     */
    internal suspend fun leaveForUser(a: MainScreenSpill.Arrival, pkg: String, w: Watch): Spill? {
        val system = screen.isSystemPackage(pkg)
        val choice = if (system) mainChooser(pkg) else null
        if (MainScreenSpill.handling(system, pkg in screen.systemPickers, choice != null) != MainScreenSpill.Handling.LeaveForUser) return null
        val app = choice?.options?.firstOrNull()?.label ?: screen.appLabel(pkg)
        _userPick.value = AndroidScreen.UserPick(a.taskId, pkg, app, w.topBefore, w.agentTopBefore, a.at)
        return Spill(OpenedElsewhere(pkg, app, pulledBack = false, picker = true), choice)
    }

    /** \u628a\u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684\u4efb\u52a1\u632a\u5230 Orbit \u7684\u5c4f(\u53ea\u632a,\u4e0d\u66ff\u5b83\u91cd\u65b0\u6253\u5f00),\u7b49\u5b83\u5230\u6700\u4e0a\u9762;\u632a\u4e0d\u52a8\u4e3a null\u3002 */
    internal suspend fun pullBack(a: MainScreenSpill.Arrival, pkg: String, byUser: Boolean = false): Spill? {
        if (!runCatching { screen.shell.moveTask(a.taskId, screen.displayId) }.getOrDefault(false)) {
            Log.w(AndroidScreen.TAG, "could not move task ${a.taskId} ($pkg) from the main screen")
            return null
        }
        adopted += a.taskId
        // \u4e8b\u5148\u4e0d\u77e5\u9053\u4f1a\u5f00\u51fa\u54ea\u4e2a App:\u632a\u56de\u6765\u540e\u518d\u5360;\u5360\u4e0d\u5230\u4e5f\u4e0d\u64a4\u56de
        if (screen.checkOtherTasks) screen.reserve(pkg)
        val deadline = SystemClock.uptimeMillis() + AndroidScreen.LAUNCH_WAIT_MS
        while (runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1) != a.taskId && SystemClock.uptimeMillis() < deadline) delay(AndroidScreen.POLL_MS)
        screen.waitStable(AndroidScreen.SETTLE_CAP_MS)
        val profile = if (screen.isSystemPackage(pkg)) null else inProfileOf(pkg, a.userId)
        return Spill(OpenedElsewhere(pkg, screen.appLabel(pkg), pulledBack = true, inProfile = profile, byUser = byUser), null)
    }

    /**
     * \u4e3b\u5c4f\u4e0a\u8fd9\u4e2a\u7cfb\u7edf\u5305\u7684\u7a97\u53e3\u662f\u4e0d\u662f\u5728\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a:\u4e8b\u5148\u4e0d\u77e5\u9053\u662f\u4e3a\u54ea\u4e2a App \u95ee\u7684,\u62ff\u88c5\u4e86\u4e24\u4efd\u7684 App \u7684\u540d\u5b57\u53bb\u5bf9\u7a97\u53e3\u91cc\u7684\u9009\u9879
     * (\u540c\u4e00\u4e2a App \u88c5\u4e86\u4e24\u4efd\u6b63\u662f\u4f1a\u8fd9\u6837\u95ee\u7684\u60c5\u5f62);\u53ea\u8bfb\u8fd9\u4e2a\u7cfb\u7edf\u7a97\u53e3,\u5bf9\u4e0d\u4e0a\u4e3a null\u3002
     */
    internal suspend fun mainChooser(pkg: String): LaunchChoice? {
        val w = ScreenReader.contentWindows(screen.a11y.windowsOn(Display.DEFAULT_DISPLAY)).firstOrNull { it.root?.packageName?.toString() == pkg } ?: return null
        val elements = ScreenReader.read(listOf(w), screen.display.width, screen.display.height).entries.map { it.element }
        for ((app, names) in screen.otherProfiles()) {
            val label = screen.appLabel(app) ?: continue
            LaunchChooser.options(label, elements, names)?.let { return LaunchChoice(pkg, it) }
        }
        return null
    }

    /**
     * \u4efb\u52a1\u5728\u4e0b\u4e00\u4e2a\u6539\u52a8\u5c4f\u5e55\u7684\u52a8\u4f5c\u524d\u8c03:\u7b49\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009\u5b8c(\u9009\u4e4b\u524d\u4e00\u76f4\u76ef\u7740\u4e3b\u5c4f)\u3002\u9009\u5b8c\u540e,\u5f00\u5230\u4e3b\u5c4f\u4e0a\u7684\u666e\u901a\u9875\u9762\u632a\u56de Orbit \u7684\u5c4f
     * (\u53ea\u632a,\u6253\u5f00\u5b83\u7684\u4ecd\u662f\u539f\u6765\u90a3\u4e2a App);\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u7684(\u8981\u8f93\u5bc6\u7801\u3001\u7a97\u53e3\u8bfb\u4e0d\u5230,\u50cf\u4ed8\u6b3e\u3001\u6307\u7eb9)\u7559\u5728\u4e3b\u5c4f,\u8fd4\u56de [AndroidScreen.PickResult.NeedsUser];
     * \u5f00\u5728\u4e86 Orbit \u5c4f\u4e0a\u7684\u4e00\u5e76\u7b97\u8fdb\u6765;\u7528\u6237\u628a\u95ee\u9898\u5173\u4e86\u5c31\u7167\u5b9e\u8bf4\u3002\u6ca1\u5728\u7b49\u65f6\u4e3a null\u3002
     */
    suspend fun awaitUserPick(): AndroidScreen.PickResult? = withContext(Dispatchers.IO) {
        val p = _userPick.value ?: return@withContext null
        try {
            while (runCatching { screen.shell.displayOfTask(p.taskId) }.getOrDefault(-1) == Display.DEFAULT_DISPLAY) {
                runCatching { screen.shell.watchMainScreen(AndroidScreen.SPILL_WINDOW_MS.toInt()) }
                delay(AndroidScreen.PICK_POLL_MS)
            }
            val gone = SystemClock.uptimeMillis()
            runCatching { screen.shell.watchMainScreen(AndroidScreen.SPILL_WINDOW_MS.toInt()) }
            val deadline = gone + AndroidScreen.PICK_WAIT_MS
            while (true) {
                val arrivals = runCatching { screen.shell.mainArrivals(p.since) }.getOrNull()?.let(::parseArrivals).orEmpty()
                val opened = MainScreenSpill.picked(arrivals, p.taskId, gone, AndroidScreen.PICK_SLACK_MS, AndroidScreen.PICK_WAIT_MS, p.topBefore, notSpills, homeApps)
                arrivals.maxOfOrNull { it.at }?.let { consumed = maxOf(consumed, it) }
                if (opened != null) {
                    val pkg = opened.packageName!!
                    if (needsUser(pkg) || needsUserWindow(opened, pkg)) {
                        return@withContext AndroidScreen.PickResult.NeedsUser(opened.taskId, pkg, screen.appLabel(pkg) ?: p.app, opened.userId)
                    }
                    pendingReport = pullBack(opened, pkg)
                    return@withContext AndroidScreen.PickResult.Settled
                }
                // \u9009\u4e2d\u7684 App \u5f00\u5728\u4e86 Orbit \u7684\u5c4f\u4e0a(\u4ece\u90a3\u8fb9\u6253\u5f00\u7684)
                val top = runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)
                if (top >= 0 && top != p.agentTop && top !in adopted) {
                    adopted += top
                    screen.waitStable(AndroidScreen.SETTLE_CAP_MS)
                    val pkg = runCatching { screen.shell.packageOfTask(top) }.getOrNull() ?: p.packageName
                    val profile = inProfileOf(pkg, runCatching { screen.shell.userOfTask(top) }.getOrDefault(-1))
                    pendingReport = Spill(OpenedElsewhere(pkg, screen.appLabel(pkg), pulledBack = true, inProfile = profile), null)
                    return@withContext AndroidScreen.PickResult.Settled
                }
                if (SystemClock.uptimeMillis() >= deadline) break
                delay(AndroidScreen.POLL_MS)
            }
            pendingReport = Spill(OpenedElsewhere(p.packageName, p.app, pulledBack = false, picker = true, closed = true), null)
            AndroidScreen.PickResult.Settled
        } finally {
            _userPick.value = null
        }
    }

    /** \u7528\u6237\u5904\u7406\u5b8c([AndroidScreen.PickResult.NeedsUser])\u70b9\u4e86\u7ee7\u7eed:\u5b83\u8fd8\u5728\u4e3b\u5c4f\u4e0a\u5c31\u632a\u56de Orbit \u7684\u5c4f\u63a5\u7740\u505a,\u5df2\u7ecf\u5173\u4e86\u5c31\u7167\u5b9e\u8bf4\u3002 */
    suspend fun afterUserStep(r: AndroidScreen.PickResult.NeedsUser) = withContext(Dispatchers.IO) {
        val still = runCatching { screen.shell.displayOfTask(r.taskId) }.getOrDefault(-1) == Display.DEFAULT_DISPLAY
        val moved = if (still) pullBack(MainScreenSpill.Arrival(r.taskId, r.packageName, r.userId, 0, Display.DEFAULT_DISPLAY, false, true, Display.DEFAULT_DISPLAY), r.packageName, byUser = true) else null
        pendingReport = moved ?: Spill(OpenedElsewhere(r.packageName, r.app, pulledBack = false, byUser = true), null)
    }

    /**
     * \u4e3b\u5c4f\u4e0a\u8fd9\u4e2a App \u7684\u7a97\u53e3\u8981\u7528\u6237\u4eb2\u624b\u5904\u7406:\u6709\u5bc6\u7801\u6846,\u6216\u6811\u91cc\u8bfb\u4e0d\u51fa\u4e1c\u897f\u800c\u622a\u4e3b\u5c4f\u65f6\u7cfb\u7edf\u62a5\u9632\u622a\u5c4f\u7a97\u53e3(\u622a\u5230\u7684\u753b\u9762\u4e0d\u7559,\u9a6c\u4e0a\u4e22\u6389)\u3002
     * \u53ea\u770b\u6709\u6ca1\u6709,\u4e0d\u8bfb\u91cc\u9762\u5199\u4e86\u4ec0\u4e48\u3002
     */
    internal suspend fun needsUser(pkg: String): Boolean {
        // \u8bfb\u7684\u662f\u7528\u6237\u4e3b\u5c4f\u4e0a\u7684\u7a97\u53e3,\u5e94\u7528\u8bbf\u95ee\u8fb9\u754c\u770b\u4e0d\u5230:\u88ab\u7981\u7528\u7684\u4e0d\u8bfb
        screen.appAccess.current().denial(pkg)?.let { throw it }
        // \u521a\u4e0a\u6765\u7684\u7a97\u53e3\u8981\u4e00\u4f1a\u513f\u624d\u8bfb\u5f97\u5230:\u8bfb\u5f97\u5230\u5185\u5bb9(\u6216\u770b\u5230\u5bc6\u7801\u6846)\u5c31\u4e0b\u7ed3\u8bba,\u5230\u65f6\u9650\u8fd8\u8bfb\u4e0d\u5230\u518d\u770b\u662f\u4e0d\u662f\u9632\u622a\u5c4f
        val deadline = SystemClock.uptimeMillis() + AndroidScreen.PICK_READ_MS
        while (true) {
            val mine = ScreenReader.contentWindows(screen.a11y.windowsOn(Display.DEFAULT_DISPLAY)).filter { it.root?.packageName?.toString() == pkg }
            val r = mine.takeIf { it.isNotEmpty() }?.let { ScreenReader.read(it, screen.display.width, screen.display.height) }
            val readable = r?.entries?.any { it.element.meaningful } == true
            if (r?.passwordField == true || readable) return MainScreenSpill.needsUser(r?.passwordField == true, readable, secureWindow = false)
            if (SystemClock.uptimeMillis() >= deadline) {
                val shot = runCatching { screen.a11y.takeMainScreenshot() }.getOrNull()
                (shot as? ScreenAccessibility.MainShot.Ok)?.bitmap?.recycle()
                return MainScreenSpill.needsUser(passwordField = false, readable = false, secureWindow = shot is ScreenAccessibility.MainShot.Secure)
            }
            delay(AndroidScreen.POLL_MS * 2)
        }
    }

    /**
     * \u52a8\u4f5c\u4e4b\u524d Orbit \u5c4f\u4e0a\u6700\u4e0a\u9762\u7684\u662f\u632a\u56de\u6765\u7684\u4efb\u52a1(\u6216\u4ece\u5b83\u91cc\u9762\u6253\u5f00\u7684),\u52a8\u4f5c\u4e4b\u540e\u6700\u4e0a\u9762\u6362\u6210\u4e86\u53e6\u4e00\u4e2a\u4efb\u52a1:
     * \u8fd9\u4e2a\u4e5f\u662f\u90a3\u6761\u8def\u4e0a\u6253\u5f00\u7684,\u4e00\u5e76\u7b97\u8fdb\u6765\u3002\u88c5\u4e86\u4e24\u4efd\u7684 App \u62a5\u5f00\u7684\u662f\u54ea\u4e00\u4efd\u3002
     */
    internal suspend fun adoptFromAdopted(w: Watch?): String? {
        if (w == null || w.agentTopBefore !in adopted) return null
        val top = runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)
        if (top < 0 || top == w.agentTopBefore || top in adopted || top == screen._target.value?.taskId) return null
        adopted += top
        val pkg = runCatching { screen.shell.packageOfTask(top) }.getOrNull() ?: return null
        return inProfileOf(pkg, runCatching { screen.shell.userOfTask(top) }.getOrDefault(-1))
    }

    /** \u88c5\u4e86\u4e24\u4efd\u7684 App \u5f00\u7684\u662f\u54ea\u4e00\u4efd:\u548c Orbit \u540c\u4e00\u4e2a\u7528\u6237\u7684\u662f\u672c\u6765\u90a3\u4efd;\u53ea\u88c5\u4e86\u4e00\u4efd\u6216\u770b\u4e0d\u51fa\u4e3a null\u3002 */
    internal suspend fun inProfileOf(pkg: String, userId: Int): String? {
        if (userId < 0 || pkg !in screen.otherProfiles()) return null
        return if (userId == AndroidScreen.myUser) OpenedElsewhere.MAIN_PROFILE else OpenedElsewhere.OTHER_PROFILE
    }

    internal fun parseArrivals(b: Bundle): List<MainScreenSpill.Arrival> {
        val tasks = b.getIntArray(MainScreenWatch.KEY_TASK) ?: return emptyList()
        val packages = b.getStringArray(MainScreenWatch.KEY_PACKAGE)
        val users = b.getIntArray(MainScreenWatch.KEY_USER)
        val at = b.getLongArray(MainScreenWatch.KEY_AT)
        val from = b.getIntArray(MainScreenWatch.KEY_FROM)
        val same = b.getBooleanArray(MainScreenWatch.KEY_SAME_TASK)
        val standard = b.getBooleanArray(MainScreenWatch.KEY_STANDARD)
        val activity = b.getStringArray(MainScreenWatch.KEY_ACTIVITY)
        val now = b.getIntArray(MainScreenWatch.KEY_NOW)
        if (packages == null || users == null || at == null || from == null || same == null || standard == null || now == null) return emptyList()
        return tasks.indices.map { i ->
            MainScreenSpill.Arrival(tasks[i], packages[i], users[i], at[i], from[i], same[i], standard[i], now[i], activity?.getOrNull(i))
        }
    }

    internal fun hintLateSpill(o: OpenedElsewhere): String {
        val name = "${o.app ?: o.packageName} (${o.packageName})"
        val copy = when (o.inProfile) {
            OpenedElsewhere.OTHER_PROFILE -> " It is the other copy of the app (clone or other profile): if the user did not ask for that copy, go back and pick the other option."
            OpenedElsewhere.MAIN_PROFILE -> " It is the main copy of the app."
            else -> ""
        }
        return when {
            o.closed -> "The user closed the system's question on their screen without picking, so nothing was opened. Decide what to do next; do not simply repeat the action."
            o.byUser && !o.pulledBack -> "$name needed the user; they handled it on their own screen and tapped continue, and it has closed. Observe before acting."
            o.byUser -> "$name needed the user; they handled it on their own screen and tapped continue. It is now in front on Orbit's screen. Observe before acting."
            o.needsUser && o.onUserScreen -> "It was $name: a popup on the user's screen that needs them (a sign-in, verification or confirmation step). " +
                "It was left there on purpose; do not repeat the action. Call hand_to_user so they can finish it, then observe before acting."
            o.pulledBack -> "It was $name, now in front on Orbit's screen.$copy Observe before acting."
            else -> "It was $name, which the user is using on their own screen, so it was left there. " +
                "Do not repeat the previous action: call hand_to_user with reason other so the user can do that step there, or wait and try again later."
        }
    }
}
