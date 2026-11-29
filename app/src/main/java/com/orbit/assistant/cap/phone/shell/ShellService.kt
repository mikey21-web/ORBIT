package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AppOpsManager
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.Uri
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import com.orbit.assistant.core.device.shell.DevtoolsSocket
import com.orbit.assistant.core.screen.uistate.AppCopies
import com.orbit.assistant.core.screen.uistate.PressKeys
import java.io.File
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import com.orbit.assistant.shell.IOrbitShell

/**
 * \u4ee5 shell \u8eab\u4efd(uid 2000)\u5e38\u9a7b,\u6301\u6709 Agent \u7684\u865a\u62df\u5c4f,\u8dd1\u5728\u5185\u7f6e\u52a9\u624b\u8fdb\u7a0b([HelperMain])\u91cc\u3002
 * \u8fdb\u7a0b\u7ed3\u675f\u65f6\u865a\u62df\u5c4f\u53ca\u5176\u4e0a\u7684 App \u4e00\u5e76\u9500\u6bc1,\u6240\u4ee5\u5fc5\u987b\u5e38\u9a7b\u800c\u4e0d\u662f\u4e00\u6b21\u6027\u547d\u4ee4\u3002
 *
 * \u9690\u85cf\u63a5\u53e3\u4e00\u5f8b\u53cd\u5c04\u8c03\u7528,\u53cd\u5c04\u5931\u8d25\u65f6\u9000\u56de\u5230\u540c\u7b49\u6548\u679c\u7684 shell \u547d\u4ee4\u3002
 */
class ShellService(
    /** \u53ea\u63a5\u53d7\u8fd9\u4e2a uid(Orbit)\u7684\u8c03\u7528\u3002 */
    internal val allowedUid: Int,
    /** \u9759\u97f3\u8bb0\u5f55\u653e\u7684\u76ee\u5f55;shell \u8eab\u4efd\u80fd\u5199\u7684\u4f4d\u7f6e\u3002 */
    stateDir: File = File("/data/local/tmp"),
) : IOrbitShell.Stub() {
    internal val context: Context = ShellContext.create()
    internal val displays = HashMap<Int, VirtualDisplay>()
    internal var orientationWatch: DisplayOrientationWatch? = null
    internal val requestedOrientations = ConcurrentHashMap<Int, Int>()
    /** \u88ab\u9759\u97f3\u7684\u5305 → \u9759\u97f3\u524d\u7684 PLAY_AUDIO \u6a21\u5f0f("default" \u8868\u793a\u539f\u5148\u672a\u8bbe\u7f6e),\u843d\u5728 [stateDir] \u91cc,\u8fdb\u7a0b\u88ab\u6740\u540e\u4e0b\u6b21\u542f\u52a8\u63a5\u7740\u6062\u590d\u3002 */
    internal val muted = AudioMuteLedger(File(stateDir, "orbit_audio_mute_$allowedUid"))
    internal val callAudio = ShellCallAudio(context)
    // Bundle \u5c06\u5d4c\u5957\u7684 PFD \u590d\u5236\u5230 reply\uff0c\u4f46\u4e0d\u4f1a\u5173\u6389\u670d\u52a1\u7aef\u539f\u4ef6\u3002\u5199\u5b8c reply \u540e\u5173\u95ed\uff0c
    // \u5426\u5219\u5ba2\u6237\u7aef\u5173\u6389\u7ba1\u9053\u65f6\uff0c\u97f3\u9891\u7ebf\u7a0b\u6c38\u8fdc\u6536\u4e0d\u5230 EOF\u3002
    internal val returnedCallPipes = ThreadLocal<List<ParcelFileDescriptor>>()
    internal data class FilePolicyState(val session: String, val revision: Long, val roots: List<String>, val recursive: List<Boolean>, val policy: DeviceFilePolicy)
    internal val filePolicyLock = Any()
    @Volatile internal var filePolicy: FilePolicyState? = null
    /** Orbit \u6240\u5728\u7684\u7528\u6237:\u672c\u6765\u90a3\u4efd App \u88c5\u5728\u8fd9\u91cc;\u522b\u7684\u7528\u6237\u91cc\u7684\u662f\u53e6\u4e00\u4efd(\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599)\u3002 */
    internal val myUser = allowedUid / PER_USER_RANGE

    // \u4e0d\u80fd\u7528 getSystemService:\u90a3\u6837\u62ff\u5230\u7684 DisplayManager \u7ed1\u7684\u662f\u7cfb\u7edf\u4e0a\u4e0b\u6587,\u5305\u540d\u4e0e shell uid \u5bf9\u4e0d\u4e0a
    @SuppressLint("PrivateApi")
    internal val displayManager: DisplayManager =
        DisplayManager::class.java.getDeclaredConstructor(Context::class.java)
            .apply { isAccessible = true }.newInstance(context)

    // \u526a\u8d34\u677f\u8981\u4ee5 shell \u5305\u540d\u8bbf\u95ee(\u7cfb\u7edf\u53ea\u5bf9\u6765\u81ea shell \u7684\u526a\u8d34\u677f\u8ba4\u300c\u4e0d\u5f39\u5df2\u590d\u5236\u6d6e\u5c42\u300d\u7684\u6807\u8bb0);\u8bfb\u53d6\u7ed5\u5f00 ClipboardManager \u91cc shell \u8fdb\u7a0b\u8d70\u4e0d\u901a\u7684 Settings \u67e5\u8be2
    internal val clipboard = ShellClipboard(context)
    internal val clipLock = Any()
    /** \u67e5\u5360\u7528\u548c\u542f\u52a8\u4e4b\u95f4\u4e0d\u80fd\u63d2\u8fdb\u53e6\u4e00\u4e2a\u4efb\u52a1\u7684\u542f\u52a8:\u4e24\u4e2a\u4efb\u52a1\u540c\u65f6\u5f00\u540c\u4e00\u4e2a App \u65f6\u53ea\u6709\u4e00\u4e2a\u80fd\u6210\u3002 */
    internal val launchLock = Any()
    /** setClipText \u4e4b\u524d\u7528\u6237\u7684\u526a\u8d34\u677f(null \u8868\u793a\u539f\u5148\u786e\u5b9e\u662f\u7a7a\u7684,\u8bfb\u4e0d\u5230\u7684\u4e0d\u4f1a\u6362\u51fa);[clipSaved] \u4e3a false \u8868\u793a\u6ca1\u6709\u5f85\u8fd8\u539f\u7684\u3002 */
    internal var savedClip: ClipData? = null
    internal var clipSaved = false
    /** Orbit \u6700\u540e\u653e\u8fdb\u53bb\u7684\u6587\u5b57;\u8fd8\u539f\u524d\u636e\u6b64\u5224\u65ad\u526a\u8d34\u677f\u8fd8\u662f\u4e0d\u662f Orbit \u7684(\u7528\u6237\u4e2d\u9014\u590d\u5236\u4e86\u522b\u7684\u5c31\u4e0d\u52a8)\u3002 */
    internal var ourText: String? = null

    internal val taskManager: Any by lazy {
        Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)!!
    }

    override fun createDisplay(surface: Surface, width: Int, height: Int, dpi: Int): Int = try {
        createVirtualDisplay(surface, width, height, dpi, trusted = true)
    } catch (t: Throwable) {
        if (!retryWithoutTrust(t)) {
            Log.e(TAG, "createDisplay failed", t)
            -1
        } else {
            // shell \u6ca1\u6709 ADD_TRUSTED_DISPLAY \u65f6(\u6709\u7684\u7cfb\u7edf\u4e0d\u7ed9):\u53bb\u6389\u53ea\u5bf9\u53ef\u4fe1\u5c4f\u53ef\u7528\u7684\u51e0\u9879\u518d\u5efa\u4e00\u6b21\u3002
            // \u9000\u56de\u540e\u8fd9\u5757\u5c4f\u6ca1\u6709\u81ea\u5df1\u7684\u7126\u70b9,\u81ea\u68c0\u9875\u8bfb\u5b83\u7684\u6807\u5fd7\u4f1a\u62a5\u300cown focus no\u300d\u5e76\u7ed9\u51fa\u4e3b\u5c4f\u7126\u70b9\u53ef\u80fd\u53d7\u5f71\u54cd\u7684\u63d0\u793a(Advice.FocusShared)\u3002
            Log.w(TAG, "createDisplay without trusted display flags, retrying", t)
            try {
                createVirtualDisplay(surface, width, height, dpi, trusted = false)
            } catch (t: Throwable) {
                Log.e(TAG, "createDisplay failed", t)
                -1
            }
        }
    }

    override fun resizeDisplay(displayId: Int, surface: Surface, width: Int, height: Int, dpi: Int): Boolean = synchronized(displays) {
        val vd = displays[displayId] ?: return@synchronized false
        if (width !in 1..4096 || height !in 1..4096 || dpi !in 72..1000 || !surface.isValid) return@synchronized false
        val old = android.util.DisplayMetrics().also { vd.display.getRealMetrics(it) }
        val oldMode = vd.display.mode
        val oldSurface = vd.surface
        try {
            vd.resize(width, height, dpi)
            vd.surface = surface
            oldSurface?.release()
            true
        } catch (e: Exception) {
            runCatching { vd.resize(oldMode.physicalWidth, oldMode.physicalHeight, old.densityDpi); vd.surface = oldSurface }
            Log.w(TAG, "resizeDisplay failed", e)
            false
        }
    }

    /** \u81ea\u6210\u4e00\u7ec4\u7684\u865a\u62df\u5c4f\u4e00\u76f4\u4e0d\u7761,\u89c1 [DisplayAwake]\u3002 */
    internal val awake by lazy {
        val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "orbit-display-awake").apply { isDaemon = true } }
        DisplayAwake(::pokeDisplay) { r ->
            val f = timer.scheduleWithFixedDelay(r, 0, DisplayAwake.PERIOD_MS, TimeUnit.MILLISECONDS)
            return@DisplayAwake { f.cancel(false) }
        }
    }

    /** IPowerManager \u548c\u5b83\u6309\u5c4f\u62a5\u7528\u6237\u64cd\u4f5c\u7684\u65b9\u6cd5;\u62ff\u4e0d\u5230\u4e3a null(\u53ea\u8bb0\u4e00\u6b21,\u5c4f\u7167\u5e38\u7528,\u53ea\u662f\u6ca1\u4eba\u66ff\u5b83\u7eed\u4eae)\u3002 */
    @get:SuppressLint("PrivateApi")
    internal val userActivity: Pair<Any, Method>? by lazy {
        runCatching {
            val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "power")
            val power = Class.forName("android.os.IPowerManager\$Stub").getMethod("asInterface", android.os.IBinder::class.java).invoke(null, binder)!!
            power to (DisplayAwake.userActivityMethod(power.javaClass) ?: error("no per-display userActivity"))
        }.onFailure { Log.w(TAG, "display keep-awake unavailable: ${it.message}") }.getOrNull()
    }

    override fun releaseDisplay(displayId: Int) {
        awake.stop(displayId)
        // \u9501\u91cc\u53ea\u6458\u4e0b\u6765,\u5173\u76d1\u542c(binder)\u548c\u653e\u5c4f\u5728\u9501\u5916\u505a
        val (vd, watch) = synchronized(displays) {
            displays.remove(displayId) to (if (displays.isEmpty()) orientationWatch.also { orientationWatch = null } else null)
        }
        watch?.close()
        if (watch != null) requestedOrientations.clear()
        vd?.release()
    }

    /**
     * \u5148\u786e\u8ba4\u7528\u6237\u6ca1\u5728\u4e3b\u5c4f\u7528\u8fd9\u4e2a App:\u82e5\u5b83\u5728\u4e3b\u5c4f\u6709\u53ef\u89c1\u7684\u4efb\u52a1\u5c31\u4e0d\u542f\u52a8(\u8fd4\u56de [START_IN_USE_ON_MAIN]),
     * \u5426\u5219\u7cfb\u7edf\u4f1a\u628a\u7528\u6237\u6b63\u5728\u770b\u7684\u754c\u9762\u632a\u8d70\u6216\u6253\u65ad\u3002\u540e\u53f0\u4efb\u52a1\u53ef\u4ee5\u88ab\u62c9\u5230\u865a\u62df\u5c4f\u4e0a\u3002
     * \u518d\u89e3\u6790\u542f\u52a8\u5165\u53e3(\u5305\u91cc\u6709\u4e9b Activity \u662f\u8df3\u677f,\u76f4\u63a5\u542f\u52a8\u4f1a\u7acb\u523b\u8df3\u8d70\u3001\u53ea\u5728\u865a\u62df\u5c4f\u7559\u4e0b\u7a7a\u4efb\u52a1),
     * \u4ee5 shell \u5305\u540d\u8c03\u7528 IActivityTaskManager.startActivityAsUser,\u5e26 ActivityOptions.setLaunchDisplayId\u3002
     * \u5360\u7528\u53ea\u770b\u672c\u6765\u90a3\u4efd(Orbit \u6240\u5728\u7528\u6237\u91cc\u7684):\u7528\u6237\u5728\u4e3b\u5c4f\u7528\u7740\u88c5\u5728\u522b\u7684\u7528\u6237\u91cc\u7684\u90a3\u4efd\u65f6,\u4e0d\u6321\u8fd9\u4e00\u4efd\u3002
     */
    override fun startApp(displayId: Int, packageName: String): Int = start(displayId, packageName, myUser)

    /** ILauncherApps(LauncherApps \u80cc\u540e\u7684\u7cfb\u7edf\u670d\u52a1);\u62ff\u4e0d\u5230\u4e3a null\u3002 */
    internal val launcherApps: Any? by lazy {
        runCatching {
            val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "launcherapps")
            Class.forName("android.content.pm.ILauncherApps\$Stub").getMethod("asInterface", android.os.IBinder::class.java).invoke(null, binder)
        }.onFailure { Log.w(TAG, "launcherapps service unavailable", it) }.getOrNull()
    }

    /**
     * \u53ea\u6709\u8fd9\u4e2a App \u7684\u4efb\u52a1\u5168\u5728 Orbit \u7684\u5c4f\u4e0a\u65f6\u624d\u7ed3\u675f\u8fdb\u7a0b\u518d\u542f\u52a8(\u56de\u5230\u521d\u59cb\u9875\u9762)\u3002
     * \u5b83\u5728\u522b\u7684\u5c4f\u4e0a\u8fd8\u6709\u4efb\u52a1(\u7528\u6237\u7684\u72b6\u6001)\u5c31\u7edd\u4e0d\u7ed3\u675f,\u6539\u4e3a\u666e\u901a\u542f\u52a8\u5e76\u8fd4\u56de [START_OK_COLD_IGNORED];
     * \u7528\u6237\u6b63\u5728\u4e3b\u5c4f\u7528\u5b83\u65f6\u4e0d\u542f\u52a8\u3002
     */
    override fun restartApp(displayId: Int, packageName: String): Int = restart(displayId, packageName, myUser)

    /** \u5728\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u6253\u5f00:\u53ea\u8ba4 [appCopyUsers] \u5224\u4e3a\u80fd\u7528\u7684\u90a3\u51e0\u4efd(\u79c1\u5bc6\u7a7a\u95f4\u3001\u522b\u4eba\u7684\u7528\u6237\u4e00\u5f8b\u4e0d\u78b0),\u89c4\u5219\u89c1 [AppCopies]\u3002 */
    override fun startAppInUser(displayId: Int, packageName: String, userId: Int, cold: Boolean): Int {
        if (userId == myUser) return if (cold) restartApp(displayId, packageName) else startApp(displayId, packageName)
        if (!ownDisplay(displayId)) return START_ERROR
        val usable = try {
            users()?.let { AppCopies.usable(myUser, it) }
        } catch (t: Throwable) {
            Log.e(TAG, "cannot read users", t)
            null
        } ?: return START_ERROR
        if (userId !in usable) {
            Log.w(TAG, "refused to start $packageName in user $userId")
            return START_USER_NOT_ALLOWED
        }
        return if (cold) restart(displayId, packageName, userId) else start(displayId, packageName, userId)
    }

    override fun appCopyUsers(): Bundle? = try {
        users()?.let { users ->
            Bundle().apply {
                putIntArray(KEY_COPY_USERS, AppCopies.usable(myUser, users).toIntArray())
                putString(KEY_COPY_SUMMARY, AppCopies.summary(myUser, users))
            }
        }
    } catch (t: Throwable) {
        Log.e(TAG, "appCopyUsers failed", t)
        null
    }

    /**
     * \u6253\u5f00\u94fe\u63a5\u6216\u8bbe\u7f6e\u9875\u3002\u5916\u58f3\u8fd9\u8fb9\u518d\u6309 [ShellLinks] \u67e5\u4e00\u6b21\u94fe\u63a5;\u89e3\u6790\u4e0d\u5230\u8fd4\u56de [START_UNRESOLVED]\u3002
     * \u80fd\u6253\u5f00\u5b83\u7684 App \u5728\u4e3b\u5c4f\u6709\u4efb\u52a1\u5c31\u4e0d\u542f\u52a8:\u5e26 NEW_TASK \u7684\u94fe\u63a5\u53ef\u80fd\u843d\u8fdb\u90a3\u4e2a\u4efb\u52a1,\u51fa\u73b0\u5728\u7528\u6237\u773c\u524d\u3002
     * \u53ea\u6709\u4e00\u4e2a App \u80fd\u6253\u5f00\u65f6\u76f4\u63a5\u6307\u5b9a\u5230\u90a3\u4e2a\u9875\u9762,\u514d\u5f97\u7cfb\u7edf\u53e6\u9009\u3002
     */
    override fun startView(displayId: Int, action: String?, uri: String?, packageName: String?): Int = synchronized(launchLock) {
        if (!ownDisplay(displayId)) return START_ERROR
        ShellLinks.refuse(action, uri, packageName)?.let { return it }
        val intent = Intent(action ?: Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        uri?.let { intent.data = Uri.parse(it) }
        packageName?.let { intent.setPackage(it) }
        // \u7f51\u9875\u5f0f\u94fe\u63a5\u53ea\u4ea4\u7ed9\u58f0\u660e\u4e86\u53ef\u4ece\u94fe\u63a5\u6253\u5f00\u7684\u9875\u9762,\u4e0d\u78b0 App \u7684\u5185\u90e8\u9875\u9762
        if (action == null) intent.addCategory(Intent.CATEGORY_BROWSABLE)
        val candidates = activitiesFor(intent, null) ?: return START_ERROR
        if (candidates.isEmpty()) return START_UNRESOLVED
        try {
            val onMain = tasksOn(Display.DEFAULT_DISPLAY).flatMap(::packagesOf).toSet()
            if (ShellLinks.inUse(candidates.map { it.first }.distinct(), onMain)) return START_IN_USE_ON_MAIN
            if (onOtherOwnDisplay(candidates.map { it.first }.distinct(), displayId)) return START_IN_USE_BY_OTHER
        } catch (t: Throwable) {
            Log.e(TAG, "cannot inspect main-screen tasks", t)
            return START_ERROR
        }
        candidates.singleOrNull()?.let { (pkg, cls) -> intent.component = ComponentName(pkg, cls) }
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
        val ok = try {
            val start = taskManager.javaClass.methods.first { it.name == "startActivityAsUser" && it.parameterTypes.size == 12 }
            val result = start.invoke(
                taskManager, null, ShellContext.SHELL_PACKAGE, null, intent, null, null, null,
                0, 0, null, options, USER_CURRENT,
            ) as Int
            if (result < 0) Log.w(TAG, "startActivityAsUser(link) -> $result")
            result >= 0
        } catch (t: Throwable) {
            Log.w(TAG, "startActivityAsUser unavailable, falling back to am start", t)
            val target = intent.component?.let { listOf("-n", it.flattenToShortString()) }
                ?: (listOf("-a", intent.action!!) + listOfNotNull(uri?.let { "-d" }, uri) + listOfNotNull(packageName?.let { "-p" }, packageName) +
                    (if (action == null) listOf("-c", Intent.CATEGORY_BROWSABLE) else emptyList()))
            exec("am", "start", "--display", "$displayId", *target.toTypedArray()) == 0
        }
        if (ok) START_OK else START_ERROR
    }

    /**
     * \u628a\u6587\u5b57\u5206\u4eab\u7ed9 [packageName]:ACTION_SEND text/plain \u5e26 EXTRA_TEXT,\u53ea\u4ea4\u7ed9\u8fd9\u4e2a\u5305\u3002\u5b83\u6ca1\u6709\u6536\u6587\u5b57\u5206\u4eab\u7684\u9875\u9762\u8fd4\u56de [START_UNRESOLVED];
     * \u548c [startApp] \u4e00\u6837,\u7528\u6237\u5728\u4e3b\u5c4f\u7528\u7740\u5b83\u65f6\u4e0d\u542f\u52a8\u3002\u53ea\u6709\u4e00\u4e2a\u6536\u5206\u4eab\u7684\u9875\u9762\u65f6\u76f4\u63a5\u6307\u5b9a,\u6709\u51e0\u4e2a\u65f6\u7531\u7cfb\u7edf\u95ee\u7528\u54ea\u4e00\u4e2a\u3002
     */
    override fun startShare(displayId: Int, packageName: String, text: String): Int = synchronized(launchLock) {
        if (!ownDisplay(displayId)) return START_ERROR
        val intent = ShareIntent.of(packageName, text)
        val candidates = activitiesFor(intent, ShareIntent.TYPE) ?: return START_ERROR
        if (candidates.isEmpty()) return START_UNRESOLVED
        try {
            if (inUseOnMainScreen(packageName)) return START_IN_USE_ON_MAIN
            if (onOtherOwnDisplay(listOf(packageName), displayId)) return START_IN_USE_BY_OTHER
        } catch (t: Throwable) {
            Log.e(TAG, "cannot inspect main-screen tasks", t)
            return START_ERROR
        }
        candidates.singleOrNull()?.let { (pkg, cls) -> intent.component = ComponentName(pkg, cls) }
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
        val ok = try {
            val start = taskManager.javaClass.methods.first { it.name == "startActivityAsUser" && it.parameterTypes.size == 12 }
            val result = start.invoke(
                taskManager, null, ShellContext.SHELL_PACKAGE, null, intent, ShareIntent.TYPE, null, null,
                0, 0, null, options, USER_CURRENT,
            ) as Int
            if (result < 0) Log.w(TAG, "startActivityAsUser(share) -> $result")
            result >= 0
        } catch (t: Throwable) {
            Log.w(TAG, "startActivityAsUser unavailable, falling back to am start", t)
            exec(*ShareIntent.amArgs(displayId, packageName, text, intent.component?.flattenToShortString()).toTypedArray()) == 0
        }
        if (ok) START_OK else START_ERROR
    }

    /**
     * \u628a\u4e00\u4e2a\u5de5\u4f5c\u533a\u6587\u4ef6\u5206\u4eab\u7ed9 [packageName]:ACTION_SEND + EXTRA_STREAM,content URI \u5141\u8bb8\u5bf9\u65b9\u8bfb,\u53ea\u4ea4\u7ed9\u8fd9\u4e2a\u5305\u3002
     * \u5b83\u6ca1\u6709\u6536\u8fd9\u7c7b\u5206\u4eab\u7684\u9875\u9762\u8fd4\u56de [START_UNRESOLVED];\u7528\u6237\u5728\u4e3b\u5c4f\u7528\u7740\u5b83\u65f6\u4e0d\u542f\u52a8\u3002\u53ea\u6253\u5f00\u5206\u4eab\u9875,\u53d1\u4e0d\u53d1\u7531\u6a21\u578b\u5728\u90a3\u4e00\u9875\u4e0a\u70b9\u3002
     */
    override fun startShareFile(displayId: Int, packageName: String, uri: String, mime: String, text: String): Int = synchronized(launchLock) {
        if (!ownDisplay(displayId)) return START_ERROR
        val target = Uri.parse(uri)
        val intent = ShareIntent.ofFile(packageName, target, mime, text)
        val candidates = activitiesFor(intent, mime) ?: return START_ERROR
        if (candidates.isEmpty()) return START_UNRESOLVED
        try {
            if (inUseOnMainScreen(packageName)) return START_IN_USE_ON_MAIN
            if (onOtherOwnDisplay(listOf(packageName), displayId)) return START_IN_USE_BY_OTHER
        } catch (t: Throwable) {
            Log.e(TAG, "cannot inspect main-screen tasks", t)
            return START_ERROR
        }
        candidates.singleOrNull()?.let { (pkg, cls) -> intent.component = ComponentName(pkg, cls) }
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
        val ok = try {
            val start = taskManager.javaClass.methods.first { it.name == "startActivityAsUser" && it.parameterTypes.size == 12 }
            val result = start.invoke(
                taskManager, null, ShellContext.SHELL_PACKAGE, null, intent, mime, null, null,
                0, 0, null, options, USER_CURRENT,
            ) as Int
            if (result < 0) Log.w(TAG, "startActivityAsUser(share file) -> $result")
            result >= 0
        } catch (t: Throwable) {
            Log.w(TAG, "startActivityAsUser unavailable, falling back to am start", t)
            exec(*ShareIntent.amArgsFile(displayId, packageName, target, mime, text, intent.component?.flattenToShortString()).toTypedArray()) == 0
        }
        if (ok) START_OK else START_ERROR
    }

    /**
     * \u7cfb\u7edf\u52a8\u4f5c(\u89c1 [SystemIntents]):\u53ea\u653e\u884c\u90a3\u51e0\u79cd intent\u3002\u6ca1\u6709\u9875\u9762\u63a5\u8fd4\u56de [START_UNRESOLVED];\u548c [startView] \u4e00\u6837,
     * \u63a5\u624b\u7684 App \u5728\u4e3b\u5c4f\u6709\u4efb\u52a1\u5c31\u4e0d\u542f\u52a8\u3002\u5148\u4ee5 shell \u8eab\u4efd\u542f\u52a8;\u4e0d\u6210(\u63a5\u624b\u7684\u9875\u9762\u8981\u6c42 shell \u6ca1\u6709\u7684\u6743\u9650,\u5982\u8bbe\u95f9\u949f)\u65f6\u53d1\u51fa Orbit \u505a\u597d\u7684
     * [asOrbit]:\u4ee5 Orbit \u7684\u8eab\u4efd\u542f\u52a8(\u6743\u9650\u6309 Orbit \u67e5),\u5c4f\u548c\u540e\u53f0\u542f\u52a8\u6309\u53d1\u51fa\u7684\u8fd9\u4e00\u65b9(shell)\u67e5,\u4ecd\u843d\u5728\u8fd9\u5757\u5c4f\u4e0a\u3002
     */
    override fun startSystemAction(displayId: Int, intent: Intent, asOrbit: android.app.PendingIntent?): Int = synchronized(launchLock) {
        if (!ownDisplay(displayId)) return START_ERROR
        // Orbit \u81ea\u5df1\u7684\u517c\u5bb9\u6027\u81ea\u68c0\u9875:\u4ee5 shell \u8eab\u4efd\u76f4\u63a5\u5f00\u5230\u8fd9\u5757\u5c4f
        if (intent.component?.className == SystemIntents.OWN_PAGE_CLASS) return startOwnPage(displayId, intent)
        if (!SystemIntents.allowed(intent.action, intent.dataString)) return START_INVALID_LINK
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val candidates = activitiesFor(intent, intent.type) ?: return START_ERROR
        if (candidates.isEmpty()) return START_UNRESOLVED
        try {
            val onMain = tasksOn(Display.DEFAULT_DISPLAY).flatMap(::packagesOf).toSet()
            if (ShellLinks.inUse(candidates.map { it.first }.distinct(), onMain)) return START_IN_USE_ON_MAIN
            if (onOtherOwnDisplay(candidates.map { it.first }.distinct(), displayId)) return START_IN_USE_BY_OTHER
        } catch (t: Throwable) {
            Log.e(TAG, "cannot inspect main-screen tasks", t)
            return START_ERROR
        }
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        val asShell = try {
            val start = taskManager.javaClass.methods.first { it.name == "startActivityAsUser" && it.parameterTypes.size == 12 }
            val result = start.invoke(
                taskManager, null, ShellContext.SHELL_PACKAGE, null, intent, intent.type, null, null,
                0, 0, null, options.toBundle(), USER_CURRENT,
            ) as Int
            if (result < 0) Log.w(TAG, "startActivityAsUser(${intent.action}) -> $result")
            result >= 0
        } catch (t: Throwable) {
            Log.w(TAG, "startActivityAsUser(${intent.action}) refused as shell", t)
            false
        }
        if (asShell) return START_OK
        if (asOrbit == null) return START_ERROR
        // \u5b89\u5353 14 \u8d77 PendingIntent \u7684\u53d1\u51fa\u65b9\u8981\u660e\u8bf4\u5141\u8bb8\u5b83\u4ece\u540e\u53f0\u542f\u52a8\u9875\u9762
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        return try {
            asOrbit.send(context, 0, null, null, null, null, options.toBundle())
            START_OK
        } catch (t: Throwable) {
            Log.w(TAG, "sending ${intent.action} as Orbit failed", t)
            START_ERROR
        }
    }

    override fun displayOfTask(taskId: Int): Int = try {
        task(taskId)?.let { TASK_INFO.getField("displayId").getInt(it) } ?: -1
    } catch (t: Throwable) {
        Log.e(TAG, "displayOfTask failed", t)
        -1
    }

    override fun displayOfPackage(packageName: String): Int = try {
        val ours = synchronized(displays) { displays.keys.toSet() }
        val displayField = TASK_INFO.getField("displayId")
        allTasks().filter { packageName in packagesOf(it) }.map { displayField.getInt(it) }.firstOrNull { it in ours } ?: -1
    } catch (t: Throwable) {
        Log.e(TAG, "displayOfPackage failed", t)
        -1
    }

    override fun displayOfPackageInUser(packageName: String, userId: Int): Int = try {
        val ours = synchronized(displays) { displays.keys.toSet() }
        val displayField = TASK_INFO.getField("displayId")
        allTasks().filter { isCopy(it, packageName, userId) }.map { displayField.getInt(it) }.firstOrNull { it in ours } ?: -1
    } catch (t: Throwable) {
        Log.e(TAG, "displayOfPackageInUser failed", t)
        -1
    }

    override fun packageOfTask(taskId: Int): String? = try {
        task(taskId)?.let { t ->
            listOf("topActivity", "baseActivity").firstNotNullOfOrNull { (TASK_INFO.getField(it).get(t) as? ComponentName)?.packageName }
        }
    } catch (t: Throwable) {
        Log.e(TAG, "packageOfTask failed", t)
        null
    }

    override fun findTaskForPackage(packageName: String, userId: Int, displayId: Int): IntArray? = try {
        val user = TASK_INFO.getField("userId")
        val display = TASK_INFO.getField("displayId")
        val appUser = userId.takeIf { it >= 0 } ?: myUser
        val current = allTasks().asSequence()
            .filter { user.getInt(it) == appUser && packageName in packagesOf(it) }
            .minByOrNull {
                when (display.getInt(it)) {
                    displayId -> 0
                    Display.DEFAULT_DISPLAY -> 1
                    else -> 2
                }
            }
        if (current == null) intArrayOf()
        else intArrayOf(TASK_INFO.getField("taskId").getInt(current), display.getInt(current))
    } catch (e: Exception) {
        Log.w(TAG, "findTaskForPackage failed", e)
        null
    }

    override fun topTaskId(displayId: Int): Int = try {
        tasksOn(displayId).firstOrNull()?.let { TASK_INFO.getField("taskId").getInt(it) } ?: -1
    } catch (t: Throwable) {
        Log.e(TAG, "topTaskId failed", t)
        -1
    }

    override fun topActivity(displayId: Int): String? = try {
        if (!ownDisplay(displayId)) null else tasksOn(displayId).firstOrNull()?.let {
            (TASK_INFO.getField("topActivity").get(it) as? ComponentName)?.className
        }
    } catch (t: Throwable) {
        Log.e(TAG, "topActivity failed", t)
        null
    }

    /**
     * IActivityTaskManager.moveRootTaskToDisplay(taskId, displayId),\u5373 `am display move-stack` \u80cc\u540e\u7684\u8c03\u7528\u3002
     * \u771f\u673a(\u5b89\u5353 14)\u624b\u52a8\u9a8c\u8bc1:\u4efb\u52a1\u5728\u865a\u62df\u5c4f\u4e0e\u4e3b\u5c4f\u4e4b\u95f4\u53cc\u5411\u90fd\u80fd\u632a\u3002Orbit \u542f\u52a8\u7684\u4efb\u52a1\u90fd\u662f\u6839\u4efb\u52a1\u3002
     */
    override fun moveTask(taskId: Int, displayId: Int): Boolean = try {
        taskManager.javaClass.getMethod("moveRootTaskToDisplay", Int::class.java, Int::class.java)
            .invoke(taskManager, taskId, displayId)
        true
    } catch (t: Throwable) {
        Log.w(TAG, "moveRootTaskToDisplay unavailable, falling back to am", t)
        exec("am", "display", "move-stack", "$taskId", "$displayId") == 0
    }

    /**
     * \u4efb\u52a1\u7ed3\u675f\u65f6\u7559\u5728\u4e3b\u5c4f\u540e\u9762\u7684\u4efb\u52a1:\u4efb\u52a1\u7f16\u53f7 → \u952e([AppsAfterTask.keyOf])\u3002\u4e0b\u6b21 Orbit \u6253\u5f00\u540c\u4e00\u4efd App \u65f6\u628a\u5b83\u632a\u56de\u6765([resumeKept])\u3002
     * \u53ea\u5728\u5185\u5b58\u91cc:\u52a9\u624b\u91cd\u542f\u540e\u4e0d\u8ba4\u5f97,\u6253\u5f00\u65f6\u7167\u5e38\u8d70\u542f\u52a8\u5165\u53e3(\u7cfb\u7edf\u591a\u534a\u4e5f\u4f1a\u628a\u8fd9\u4e2a\u540e\u53f0\u4efb\u52a1\u62c9\u8fc7\u6765)\u3002
     */
    internal val kept = HashMap<Int, String>()

    /**
     * \u4efb\u52a1\u7ed3\u675f:\u6309 [AppsAfterTask] \u5b9a\u4e0b\u8fd9\u5757\u5c4f\u4e0a\u6bcf\u4e2a\u4efb\u52a1\u7684\u53bb\u7559,\u7559\u4e0b\u7684\u632a\u5230\u4e3b\u5c4f\u6700\u540e\u9762,\u518d\u91ca\u653e\u8fd9\u5757\u5c4f(\u5c4f\u5e26\u7740
     * FLAG_DESTROY_CONTENT_ON_REMOVAL,\u6ca1\u632a\u8d70\u7684\u968f\u5c4f\u5173\u6389)\u3002\u987a\u5e8f:\u5b9a\u53bb\u7559 → \u632a\u7559\u4e0b\u7684 → \u518d\u770b\u4e00\u773c\u51fa\u58f0\u7684 → \u7b49\u5b83\u4eec\u9000\u5230\u770b\u4e0d\u89c1([SettleBehind])
     * → \u8fd8\u770b\u5f97\u89c1\u7684\u632a\u56de\u8fd9\u5757\u5c4f → \u91ca\u653e\u3002\u9759\u97f3\u7531 Orbit \u5728\u8fd9\u4e4b\u540e\u8fd8\u539f,\u7559\u4e0b\u7684 App \u4e0d\u4f1a\u5728\u8fd8\u539f\u65f6\u7a81\u7136\u51fa\u58f0\u3002
     *
     * \u632a\u5230\u6700\u540e\u9762\u7684\u505a\u6cd5(\u90fd\u662f\u5b89\u5353\u539f\u7248\u7684\u63a5\u53e3):\u5148\u7528 WindowContainerTransaction.setHidden \u628a\u4efb\u52a1\u85cf\u8d77\u6765,
     * \u518d moveRootTaskToDisplay \u632a\u5230\u4e3b\u5c4f(\u7cfb\u7edf\u603b\u662f\u628a\u5b83\u653e\u5728\u6700\u4e0a\u9762,\u85cf\u7740\u5c31\u4e0d\u663e\u793a\u3001\u4e0d\u62ff\u7126\u70b9\u3001\u4e0d\u8ba9\u7528\u6237\u6b63\u5728\u7528\u7684\u9875\u9762\u6682\u505c),
     * \u63a5\u7740\u5728\u540c\u4e00\u4e2a\u4e8b\u52a1\u91cc reorder \u5230\u6700\u540e\u9762\u5e76\u53d6\u6d88\u9690\u85cf\u3002\u9690\u85cf\u6216\u79fb\u52a8\u672c\u8eab\u5931\u8d25\u65f6\u7167\u65e7\u968f\u5c4f\u5173\u6389\u3002
     *
     * \u632a\u548c\u6536\u5c3e\u5728 [launchLock] \u91cc\u505a;\u4e2d\u95f4\u7b49\u8fc7\u6e21(\u6700\u591a [SettleBehind.TIMEOUT_MS])\u4e0d\u5360\u7740\u9501,\u522b\u7684\u4efb\u52a1\u7167\u5e38\u80fd\u6253\u5f00 App\u3002
     * \u8fd9\u6bb5\u65f6\u95f4\u91cc\u88ab\u522b\u7684\u4efb\u52a1\u62ff\u5230\u5b83\u5c4f\u4e0a\u7684\u4e0d\u518d\u7ba1;\u7559\u4e0b\u7684\u4efb\u52a1\u4e5f\u8981\u7b49\u6536\u5c3e\u65f6\u624d\u8bb0\u8fdb [kept],\u7b49\u7684\u65f6\u5019 [resumeKept] \u4e0d\u4f1a\u62ff\u5b83\u3002
     */
    override fun finishDisplay(displayId: Int, keep: Array<String>?, close: Array<String>?): Bundle? {
        val sorting = synchronized(launchLock) {
            if (!ownDisplay(displayId)) return null
            sortAndMove(displayId, keep, close)
        }
        val settled = settleBehind(sorting.moved.mapTo(LinkedHashSet()) { it.task.id })
        return synchronized(launchLock) { closeOut(displayId, sorting, settled) }
    }

    /** [finishDisplay] \u7684\u7b2c\u4e00\u6bb5:\u7559\u4e0b\u7684([moved])\u5df2\u632a\u5230\u4e3b\u5c4f;[hidden] \u662f\u632a\u8fc7\u53bb\u4ee5\u540e\u53d6\u6d88\u9690\u85cf\u6ca1\u505a\u6210\u7684\u3002 */
    internal class Sorting(
        val moved: MutableList<AppsAfterTask.Fate>,
        val closed: MutableList<String>,
        val notes: MutableSet<String>,
        val hidden: Set<Int>,
    )

    /** OK:\u632a\u5230\u4e3b\u5c4f\u6700\u540e\u9762\u4e86;HIDDEN:\u632a\u8fc7\u53bb\u4e86,\u4f46\u53d6\u6d88\u9690\u85cf\u6ca1\u505a\u6210,\u8fd8\u85cf\u7740;UNSUPPORTED:\u8fd9\u53f0\u7cfb\u7edf\u632a\u4e0d\u4e86\u3002 */
    internal enum class Behind { OK, HIDDEN, UNSUPPORTED }

    internal val ownPackages: Set<String> by lazy {
        runCatching { context.packageManager.getPackagesForUid(allowedUid)?.toSet() }.getOrNull().orEmpty()
    }

    /** \u4e3b\u5c4f\u4efb\u52a1\u7684\u8bb0\u5f55:Agent \u52a8\u4f5c\u524d\u5f00\u59cb\u76ef,\u89c1 [MainScreenWatch]\u3002\u7b2c\u4e00\u6b21\u7528\u5230\u624d\u5efa(\u7ebf\u7a0b\u3001\u4efb\u52a1\u6808\u76d1\u542c)\u3002 */
    internal val mainWatch by lazy { MainScreenWatch({ taskManager }, ::taskRows) }

    override fun watchMainScreen(windowMs: Int): Int = try {
        mainWatch.watch(windowMs)
    } catch (t: Throwable) {
        Log.e(TAG, "watchMainScreen failed", t)
        -1
    }

    override fun mainArrivals(sinceUptimeMs: Long): Bundle? = try {
        mainWatch.arrivals(sinceUptimeMs)
    } catch (t: Throwable) {
        Log.e(TAG, "mainArrivals failed", t)
        null
    }

    override fun userOfTask(taskId: Int): Int = try {
        task(taskId)?.let { TASK_INFO.getField("userId").getInt(it) } ?: -1
    } catch (t: Throwable) {
        Log.e(TAG, "userOfTask failed", t)
        -1
    }

    override fun injectKey(displayId: Int, keyCode: Int): Boolean {
        // \u4e0e press_key \u540c\u4e00\u5f20\u767d\u540d\u5355:\u5373\u4fbf\u8c03\u7528\u65b9\u51fa\u9519,\u4e5f\u4e0d\u4ece\u8fd9\u91cc\u53d1\u51fa\u97f3\u91cf\u3001\u7535\u6e90\u3001Home \u4e4b\u7c7b\u7684\u6574\u673a\u6309\u952e
        if (!PressKeys.isAllowed(keyCode)) {
            Log.w(TAG, "refused key $keyCode")
            return false
        }
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0, VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
        val up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP)
        // \u6309\u952e\u7531\u7cfb\u7edf\u6309\u8f93\u5165\u7126\u70b9\u8def\u7531,\u4e0d\u8ba4 event \u4e0a\u7684 displayId:\u4e0d\u5b9a\u5411\u7684\u8bdd\u4f1a\u6295\u5230\u4e3b\u5c4f\u7126\u70b9,\u865a\u62df\u5c4f\u4e0a\u7684 App \u6536\u4e0d\u5230\u8fd4\u56de\u952e\u3002
        // \u89e3\u6790\u5230\u865a\u62df\u5c4f\u9876\u90e8\u4efb\u52a1\u7684 uid \u65f6\u5b9a\u5411\u6295\u7ed9\u5b83;\u5b9a\u5411\u6ca1\u6295\u51fa\u53bb\u518d\u9000\u56de\u975e\u5b9a\u5411\u6ce8\u5165(\u548c\u65e7\u8def\u5f84\u4e00\u81f4),\u6700\u540e\u624d\u8d70 shell \u547d\u4ee4\u3002
        // \u9010\u7ea7\u5b9e\u9645\u8d70\u7684\u901a\u9053\u8bb0\u8fdb\u65e5\u5fd7,\u65b9\u4fbf\u5728\u771f\u673a\u4e0a\u5b9a\u4f4d back \u6ce8\u5165\u5931\u6548(#622)\u3002
        val uid = topTaskUid(displayId)
        var channel = if (uid != null) "targeted" else "nontargeted"
        val ok = if (uid != null) {
            injectPairTo(down, up, displayId, uid) {
                channel = "nontargeted"
                injectPair(down, up, displayId) {
                    channel = "shell"
                    exec("input", "-d", "$displayId", "keyevent", "$keyCode") == 0
                }
            }
        } else {
            injectPair(down, up, displayId) {
                channel = "shell"
                exec("input", "-d", "$displayId", "keyevent", "$keyCode") == 0
            }
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            Log.i(TAG, "injectKey BACK display=$displayId uid=$uid channel=$channel ok=$ok")
        }
        return ok
    }

    /** \u81ea\u6709\u865a\u62df\u5c4f\u4e0a\u7684 Ctrl+A / Ctrl+V,\u540c\u65f6\u53d1\u9001\u4fee\u9970\u952e\u6309\u4e0b\u548c\u62ac\u8d77;\u677e\u5f00\u4fee\u9970\u952e\u5931\u8d25\u4e0d\u4f1a\u628a\u5df2\u7ecf\u53d1\u51fa\u7684\u6b63\u6587\u5224\u6210\u672a\u53d1\u9001\u3002 */
    override fun injectCtrlKey(displayId: Int, keyCode: Int): Int {
        if (!ownDisplay(displayId)) return AsciiTextKeys.NOT_SENT
        if (keyCode != KeyEvent.KEYCODE_A && keyCode != KeyEvent.KEYCODE_V) {
            Log.w(TAG, "refused ctrl key $keyCode")
            return AsciiTextKeys.NOT_SENT
        }
        val now = SystemClock.uptimeMillis()
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        fun event(code: Int, action: Int, modifiers: Int) = KeyEvent(
            now, SystemClock.uptimeMillis(), action, code, 0, modifiers,
            VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
        )
        var modifierDown = false
        try {
            if (!inject(event(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.ACTION_DOWN, 0), displayId)) return AsciiTextKeys.NOT_SENT
            modifierDown = true
            if (!inject(event(keyCode, KeyEvent.ACTION_DOWN, meta), displayId)) return AsciiTextKeys.NOT_SENT
            val up = event(keyCode, KeyEvent.ACTION_UP, meta)
            return if (inject(up, displayId) || inject(up, displayId)) AsciiTextKeys.DISPATCHED else AsciiTextKeys.UNCONFIRMED
        } finally {
            if (modifierDown) {
                val up = event(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.ACTION_UP, 0)
                if (ownDisplay(displayId) && !inject(up, displayId) && !inject(up, displayId)) {
                    Log.w(TAG, "could not release Ctrl on display $displayId")
                }
            }
        }
    }

    @SuppressLint("DiscouragedPrivateApi")
    override fun injectAsciiText(displayId: Int, taskId: Int, packageName: String, text: String): Int {
        if (displayId <= Display.DEFAULT_DISPLAY || !ownDisplay(displayId) || taskId < 0 || !AsciiTextKeys.supports(text)) {
            return AsciiTextKeys.NOT_SENT
        }
        val (events, targetUid) = runCatching {
            val task = tasksOn(displayId).firstOrNull() ?: return AsciiTextKeys.NOT_SENT
            val top = TASK_INFO.getField("topActivity").get(task) as? ComponentName
            if (TASK_INFO.getField("taskId").getInt(task) != taskId || top?.packageName != packageName) {
                return AsciiTextKeys.NOT_SENT
            }
            val uid = if (Build.VERSION.SDK_INT >= 33) {
                val user = TASK_INFO.getField("userId").getInt(task)
                val pm = context.packageManager
                (pm.javaClass.getMethod("getPackageUidAsUser", String::class.java, Int::class.java, Int::class.java)
                    .invoke(pm, packageName, 0, user) as Int).takeIf { it >= 0 } ?: return AsciiTextKeys.NOT_SENT
            } else null
            val keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())
                ?.takeIf { it.isNotEmpty() } ?: return AsciiTextKeys.NOT_SENT
            keys to uid
        }.getOrElse { return AsciiTextKeys.NOT_SENT }

        for (event in events) {
            if (!ownDisplay(displayId) || (targetUid == null && topTaskId(displayId) != taskId)) {
                return AsciiTextKeys.UNCONFIRMED
            }
            event.source = InputDevice.SOURCE_KEYBOARD
            val sent = if (targetUid != null) injectTo(event, displayId, targetUid)
                else inject(event, displayId, waitForFinish = true)
            // A failed dispatch can leave a prefix. Never replay it through another input route.
            if (!sent) return AsciiTextKeys.UNCONFIRMED
        }
        return AsciiTextKeys.DISPATCHED
    }

    override fun listUsers(): String? = sh("pm", "list", "users").takeIf { it.first == 0 }?.second

    override fun listPackages(userId: Int): String? =
        sh("pm", "list", "packages", "--user", "$userId").takeIf { it.first == 0 }?.second

    override fun isSystemPackage(packageName: String): Boolean = try {
        val flags = context.packageManager.getApplicationInfo(packageName, 0).flags
        flags and (android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    override fun injectTap(displayId: Int, x: Int, y: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat(), 0)
        val up = MotionEvent.obtain(now, now + TAP_MS, MotionEvent.ACTION_UP, x.toFloat(), y.toFloat(), 0)
        return try {
            down.source = InputDevice.SOURCE_TOUCHSCREEN
            up.source = InputDevice.SOURCE_TOUCHSCREEN
            injectPair(down, up, displayId) { exec("input", "-d", "$displayId", "tap", "$x", "$y") == 0 }
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    /**
     * \u4e00\u6839\u624b\u6307\u7684\u4e00\u7b14:\u6309\u4e0b\u3001\u6309 [times] \u9010\u70b9\u79fb\u52a8\u3001\u5728\u6700\u540e\u4e00\u70b9\u62ac\u8d77;\u6bcf\u4e2a\u4e8b\u4ef6\u5230\u4e86\u5b83\u7684\u65f6\u523b\u624d\u6ce8\u5165(\u4e8b\u4ef6\u65f6\u95f4\u5c31\u662f\u90a3\u4e00\u523b),
     * App \u770b\u5230\u7684\u901f\u5ea6\u5c31\u662f Orbit \u6392\u597d\u7684\u5feb\u6162\u3002\u53ea\u53d1\u5230 Orbit \u81ea\u5df1\u7684\u5c4f\u3002\u6309\u4e0b\u6ca1\u6ce8\u5165\u6210\u529f\u8fd4\u56de false(\u8c03\u7528\u65b9\u6539\u8d70\u522b\u7684\u8def);
     * \u6309\u4e0b\u4e4b\u540e\u4e2d\u9014\u54ea\u4e2a\u70b9\u6ca1\u6ce8\u5165\u6210\u529f\u4e5f\u7167\u6837\u5f80\u4e0b\u8d70,\u6700\u540e\u4e00\u5b9a\u8865\u53d1\u62ac\u8d77,\u4e0d\u8ba9\u624b\u6307\u4e00\u76f4\u6309\u7740\u3002
     */
    override fun injectStroke(displayId: Int, xs: IntArray, ys: IntArray, times: LongArray): Boolean {
        if (!ownDisplay(displayId)) return false
        val n = times.size
        if (n < 2 || n > STROKE_MAX_POINTS || xs.size != n || ys.size != n || times[0] != 0L ||
            times.last() > STROKE_MAX_MS || (1 until n).any { times[it] < times[it - 1] }
        ) return false
        val down = SystemClock.uptimeMillis()
        fun event(i: Int, action: Int): MotionEvent {
            val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
            val coords = MotionEvent.PointerCoords().apply { x = xs[i].toFloat(); y = ys[i].toFloat(); pressure = 1f; size = 1f }
            return MotionEvent.obtain(down, down + times[i], action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        }
        fun send(i: Int, action: Int): Boolean {
            val wait = down + times[i] - SystemClock.uptimeMillis()
            if (wait > 0) SystemClock.sleep(wait)
            val e = event(i, action)
            return try { inject(e, displayId) } finally { e.recycle() }
        }
        if (!send(0, MotionEvent.ACTION_DOWN)) return false
        for (i in 1 until n) send(i, MotionEvent.ACTION_MOVE)
        return send(n - 1, MotionEvent.ACTION_UP) || send(n - 1, MotionEvent.ACTION_UP)
    }

    /**
     * `appops set <pkg> PLAY_AUDIO deny`;\u9996\u6b21\u9759\u97f3\u65f6\u8bb0\u4e0b\u539f\u6a21\u5f0f(\u540c\u65f6\u843d\u6587\u4ef6),\u53d6\u6d88\u9759\u97f3\u65f6\u6062\u590d\u3002
     * \u7528 deny \u800c\u4e0d\u662f ignore:`ignore` \u53ea\u662f\u628a\u58f0\u97f3\u538b\u6389,App \u4ecd\u5904\u4e8e\u300c\u5728\u64ad\u300d\u3001\u4ecd\u6301\u6709\u97f3\u9891\u7126\u70b9,\u4f1a\u62a2\u8d70\u524d\u53f0\u6b63\u5728\u64ad\u7684 App \u7684\u58f0\u97f3(#483/#228);
     * `deny` \u8ba9\u5b83\u7684\u97f3\u9891\u8d77\u4e0d\u6765,\u4e5f\u5c31\u4e0d\u5360\u7126\u70b9\u3002\u539f\u6765\u6ca1\u8bbe\u7f6e\u8fc7\u7684\u6062\u590d\u6210 allow,\u4e0d\u5199 default(\u89c1 [AudioMuteLedger.restoreMode])\u3002
     * \u547d\u4ee4\u5931\u8d25\u8fd4\u56de false,\u4e14\u4e0d\u8bb0\u5f55\u539f\u6a21\u5f0f(\u8bfb\u4e0d\u5230\u539f\u503c\u5c31\u4e0d\u6539)\u3002\u4f5c\u7528\u5728 Orbit \u6240\u5728\u7684\u7528\u6237\u4e0a(\u672c\u6765\u90a3\u4efd)\u3002
     */
    override fun setAudioMuted(packageName: String, muted: Boolean): Boolean = audioMuted(packageName, null, muted)

    /** \u540c [setAudioMuted],\u4f5c\u7528\u5728 [userId] \u90a3\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd(\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599);\u8bb0\u5f55\u6309 [AppAudioKey] \u5206\u5f00\u8bb0\u3002 */
    override fun setAudioMutedInUser(packageName: String, userId: Int, muted: Boolean): Boolean {
        if (userId == myUser) return audioMuted(packageName, null, muted)
        return audioMuted(packageName, otherUser(userId) ?: return false, muted)
    }

    /** \u542f\u52a8\u65f6\u628a\u4e0a\u6b21\u6ca1\u6765\u5f97\u53ca\u6062\u590d\u7684\u5305\u8fd8\u539f(\u53ea\u52a8\u8bb0\u5f55\u91cc\u7684)\u3002 */
    fun recoverMuted() {
        synchronized(muted) { muted.restoreAll(::writeRecorded) }
    }

    override fun getAudioMode(packageName: String): String? = audioMode(packageName, null)

    override fun getAudioModeInUser(packageName: String, userId: Int): String? {
        if (userId == myUser) return audioMode(packageName, null)
        return audioMode(packageName, otherUser(userId) ?: return null)
    }

    /** "default"(\u6ca1\u8bbe\u7f6e\u8fc7)\u6309 allow \u5199,\u7406\u7531\u540c [AudioMuteLedger.restoreMode]\u3002 */
    override fun setAudioMode(packageName: String, mode: String): Boolean = audioMode(packageName, null, mode)

    override fun setAudioModeInUser(packageName: String, userId: Int, mode: String): Boolean {
        if (userId == myUser) return audioMode(packageName, null, mode)
        return audioMode(packageName, otherUser(userId) ?: return false, mode)
    }

    /**
     * \u8be5\u5305([userId] \u90a3\u4efd\u7528\u6237\u91cc\u7684)\u5728\u4e3b\u5c4f\u4e0a\u6709\u770b\u5f97\u89c1\u7684\u4efb\u52a1:\u7528\u6237\u6b63\u5728\u4e3b\u5c4f\u7528\u5b83\u3002\u9759\u97f3\u6309\u5305\u4f5c\u7528,\u8fd9\u65f6\u9759\u4e86\u5b83\u7528\u6237\u624b\u4e0a\u7684\u4e5f\u6ca1\u58f0\u4e86,
     * Orbit \u636e\u6b64\u4e0d\u53bb\u9759\u5b83\u3002\u770b\u4e0d\u6e05\u4e3b\u5c4f\u65f6\u6309\u300c\u5728\u7528\u300d\u7b54,\u5b81\u53ef\u4e0d\u9759\u4e5f\u4e0d\u628a\u7528\u6237\u6b63\u5728\u7528\u7684\u9759\u4e86\u3002
     */
    override fun visibleOnMainScreen(packageName: String, userId: Int): Boolean =
        try {
            inUseOnMainScreen(packageName, userId)
        } catch (t: Throwable) {
            Log.e(TAG, "cannot inspect main-screen tasks", t)
            true
        }

    /**
     * \u53ea\u6709\u8bfb\u5f97\u5230\u7528\u6237\u539f\u6765\u7684\u526a\u8d34\u677f\u624d\u52a8\u5b83:\u8bfb\u4e0d\u5230\u5c31\u5206\u4e0d\u6e05\u300c\u539f\u6765\u662f\u7a7a\u7684\u300d\u548c\u300c\u6709\u5185\u5bb9\u4f46\u770b\u4e0d\u5230\u300d,
     * \u8986\u76d6\u4e86\u5c31\u8fd8\u539f\u4e0d\u56de\u53bb,\u8fd9\u65f6\u8fd4\u56de [CLIP_UNREADABLE],\u526a\u8d34\u677f\u4fdd\u6301\u539f\u6837\u3002
     */
    override fun setClipText(text: String): Int = synchronized(clipLock) {
        try {
            // \u4e0a\u6b21\u8fd8\u539f\u56e0\u8bfb\u4e0d\u5230\u800c\u6ca1\u5b8c\u6210\u65f6,\u5148\u518d\u8fd8\u539f\u4e00\u6b21;\u4ecd\u8bfb\u4e0d\u5230\u5c31\u4e0d\u80fd\u8986\u76d6\u6b64\u523b\u53ef\u80fd\u5c5e\u4e8e\u7528\u6237\u7684\u65b0\u5185\u5bb9\u3002
            if (clipSaved && !restoreClip()) return CLIP_UNREADABLE
            if (!clipSaved) {
                if (!canReadClipboard()) return CLIP_UNREADABLE
                val prior = clipboard.primaryClip
                // \u8bfb\u5230\u7a7a\u4e0d\u4e00\u5b9a\u662f\u7a7a:\u7cfb\u7edf\u53ef\u80fd\u6084\u6084\u62e6\u4e0b\u4e86\u8bfb\u53d6,\u8fd9\u65f6\u6709\u65e0\u3001\u63cf\u8ff0\u8fd8\u4f1a\u8bf4\u6709\u5185\u5bb9
                when (ShellClip.read(prior != null, clipboard.hasPrimaryClip(), clipboard.primaryClipDescription != null)) {
                    ShellClip.Read.Unreadable -> {
                        Log.i(TAG, "setClipText: clip present but unreadable, not replacing")
                        return CLIP_UNREADABLE
                    }
                    ShellClip.Read.Empty -> Log.i(TAG, "setClipText: user clipboard was empty")
                    ShellClip.Read.Has -> Log.i(TAG, "setClipText: user clipboard saved")
                }
                savedClip = prior
                clipSaved = true
            }
            val clip = ClipData.newPlainText(CLIP_LABEL, text)
            suppressOverlay(clip)
            markSensitive(clip)
            clipboard.setPrimaryClip(clip)
            ourText = text
            // Android can silently decline the write. Never paste a clipboard we didn't set.
            if (nowState(text) == ShellClip.Now.Ours) CLIP_SET else CLIP_FAILED
        } catch (t: Throwable) {
            Log.w(TAG, "setClipText failed", t)
            CLIP_FAILED
        }
    }

    override fun restoreClip(): Boolean = synchronized(clipLock) {
        if (!clipSaved) return true
        val finished = runCatching {
            val prior = savedClip
            val now = nowState(ourText)
            val action = ShellClip.restore(prior == null, now)
            Log.i(TAG, "restoreClip: now=$now action=$action")
            when (action) {
                ShellClip.Restore.PutBack -> clipboard.setPrimaryClip(suppressOverlay(prior!!))
                ShellClip.Restore.Clear -> clipboard.clearPrimaryClip()
                ShellClip.Restore.Leave -> Unit
            }
            // \u5199\u5165\u4e5f\u53ef\u80fd\u88ab\u7cfb\u7edf\u6084\u6084\u62d2\u7edd:\u518d\u8bfb\u4e00\u6b21,\u4ecd\u662f Orbit \u7684\u6216\u6b64\u523b\u8bfb\u4e0d\u5230\u90fd\u4fdd\u7559\u8bb0\u5f55,\u4e0b\u6b21\u7ee7\u7eed\u5c1d\u8bd5\u3002
            // \u7528\u6237\u5df2\u7ecf\u590d\u5236\u4e86\u522b\u7684\u5185\u5bb9\u65f6\u4fdd\u7559\u7528\u6237\u7684\u65b0\u5185\u5bb9,\u7559\u5e95\u53ef\u4ee5\u6e05\u6389\u3002
            val after = nowState(ourText)
            after != ShellClip.Now.Ours && after != ShellClip.Now.Unreadable
        }.onFailure { Log.w(TAG, "restoreClip failed", it) }.getOrDefault(false)
        if (finished) {
            savedClip = null
            clipSaved = false
            ourText = null
        }
        finished
    }

    override fun savedClipText(): String? = synchronized(clipLock) {
        if (!clipSaved) return null
        runCatching { savedClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() }.getOrNull().orEmpty()
    }

    override fun restoreClipText(original: String, ours: String): Boolean = synchronized(clipLock) {
        runCatching {
            val now = nowState(ours)
            val action = ShellClip.restore(original.isEmpty(), now)
            Log.i(TAG, "restoreClipText: now=$now action=$action")
            when (action) {
                ShellClip.Restore.PutBack -> clipboard.setPrimaryClip(suppressOverlay(ClipData.newPlainText("", original)))
                ShellClip.Restore.Clear -> clipboard.clearPrimaryClip()
                ShellClip.Restore.Leave -> Unit
            }
            val after = nowState(ours)
            after != ShellClip.Now.Ours && after != ShellClip.Now.Unreadable
        }.onFailure { Log.w(TAG, "restoreClipText failed", it) }.getOrDefault(false)
    }

    public override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        // \u5185\u7f6e\u52a9\u624b\u7684\u8fdb\u7a0b\u4e0d\u8ddf\u7740 Orbit \u7ed3\u675f,Binder \u4e5f\u53ef\u80fd\u88ab\u522b\u4eba\u62ff\u5230:\u53ea\u6709 Orbit \u80fd\u8c03\u7528\u63a5\u53e3\u65b9\u6cd5
        if (code in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION &&
            Binder.getCallingUid() != allowedUid
        ) {
            throw SecurityException("caller ${Binder.getCallingUid()} is not allowed")
        }
        try {
            return super.onTransact(code, data, reply, flags)
        } finally {
            returnedCallPipes.get()?.let { pipes ->
                returnedCallPipes.remove()
                pipes.forEach { runCatching { it.close() } }
            }
        }
    }

    override fun setDeviceFilePolicy(protocol: Int, session: String?, revision: Long, roots: Array<out String>?, recursive: BooleanArray?): Bundle = asCallAudioShell {
        synchronized(filePolicyLock) {
            fun reply(status: String) = Bundle().apply { putString("status", status); putInt("protocol", 1); putString("session", session); putLong("revision", revision) }
            if (protocol != 1 || session.isNullOrBlank() || session.length > 64 || revision < 0 || roots == null || recursive == null) return@synchronized reply("invalid")
            val previous = filePolicy?.takeIf { it.session == session }
            val paths = roots.toList()
            val flags = recursive.toList()
            if (previous != null && (revision < previous.revision || (revision == previous.revision && (paths != previous.roots || flags != previous.recursive)))) {
                return@synchronized reply("stale_policy")
            }
            if (previous != null && revision == previous.revision) return@synchronized reply("ok")
            val policy = try { DeviceFilePolicy.create(roots, recursive, myUser) } catch (_: Exception) { return@synchronized reply("invalid") }
            filePolicy = FilePolicyState(session, revision, paths, flags, policy)
            reply("ok")
        }
    }

    override fun listFiles(path: String?, afterName: String?, limit: Int): Bundle =
        deviceFileCall { ShellFiles.list(path, afterName, limit, myUser, it) }

    override fun searchFiles(path: String?, name: String?, extension: String?, modifiedAfter: Long, modifiedBefore: Long, maxDepth: Int, maxEntries: Int, timeoutMs: Int): Bundle =
        deviceFileCall { ShellFiles.search(path, name, extension, modifiedAfter, modifiedBefore, maxDepth, maxEntries, timeoutMs, myUser, it) }

    override fun openFile(path: String?): Bundle = deviceFileCall { ShellFiles.open(path, myUser, it) }

    override fun probeCallAudio(mode: Int): Bundle = asCallAudioShell { callAudio.probe(mode) }

    override fun openCallAudio(mode: Int, owner: IBinder): Bundle = asCallAudioShell {
        callAudio.open(mode, owner).also { result ->
            if (result.getBoolean("ready")) {
                val down = result.getParcelable<ParcelFileDescriptor>("downlink")
                val up = result.getParcelable<ParcelFileDescriptor>("uplink")
                returnedCallPipes.set(listOfNotNull(down, up))
            }
        }
    }

    override fun stopCallAudio(owner: IBinder) = asCallAudioShell { callAudio.stop(owner) }

    override fun flushCallAudio(owner: IBinder): Boolean = asCallAudioShell { callAudio.flush(owner) }

    override fun callAudioStats(owner: IBinder): Bundle = asCallAudioShell { callAudio.stats(owner) }

    override fun identity(): IntArray = intArrayOf(Process.myUid(), Process.myPid())

    override fun runSystemCommand(displayId: Int, command: String): Bundle {
        if (!ownDisplay(displayId)) return commandResult(-1, "No task display is active.")
        return exec(command, displayId)
    }

    override fun runCommand(command: String): Bundle = exec(command, null)

    /** \u52a9\u624b\u8fdb\u7a0b\u770b Orbit \u4ea4\u6765\u7684\u5fc3\u613f(\u89c1 [setRestoreWish]);Orbit \u6b7b\u540e\u636e\u6b64\u51b3\u5b9a\u8981\u4e0d\u8981\u628a\u5b83\u62c9\u8d77\u6765\u3002 */
    @Volatile var onRestoreWish: ((Int) -> Unit)? = null

    override fun setRestoreWish(flags: Int) {
        onRestoreWish?.invoke(flags)
    }

    internal val deviceUnlock by lazy { DeviceUnlockInput(context,
        inject = { inject(it, Display.DEFAULT_DISPLAY, waitForFinish = true) },
        injectTo = { event, uid -> injectTo(event, Display.DEFAULT_DISPLAY, uid) },
        command = { exec(*it.toTypedArray()) == 0 }) }

    override fun wakeDevice(): Boolean = deviceUnlock.wake()
    override fun dismissDeviceKeyguard(): Boolean = deviceUnlock.dismiss()
    override fun revealDeviceCredential(): Boolean = deviceUnlock.reveal()
    override fun revealDeviceCredentialTap(x: Int, y: Int): Boolean = deviceUnlock.tap(x, y)
    override fun enterDeviceCredential(kind: Int, credential: ByteArray, clear: Int): Boolean = deviceUnlock.enter(kind, credential, clear)

    override fun openDevtoolsSocket(name: String): ParcelFileDescriptor? {
        val pid = DevtoolsSocket.pidOf(name) ?: return null
        // \u53ea\u8fde Orbit \u81ea\u5df1\u8fdb\u7a0b\u7684\u8c03\u8bd5\u5957\u63a5\u5b57:\u522b\u7684 App \u7684\u7f51\u9875\u4e0d\u7ecf\u8fd9\u91cc
        val uid = runCatching { DevtoolsSocket.procUid(File("/proc/$pid/status").readText()) }.getOrNull()
        if (uid != allowedUid) {
            Log.w(TAG, "devtools socket refused: pid $pid is not Orbit's (uid $uid)")
            return null
        }
        val socket = LocalSocket()
        return try {
            socket.connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT))
            ParcelFileDescriptor.dup(socket.fileDescriptor)
        } catch (e: Exception) {
            Log.w(TAG, "devtools socket $name: ${e.message}")
            null
        } finally {
            // \u4ea4\u51fa\u53bb\u7684\u662f\u590d\u5236\u7684 fd,\u8fd9\u4e00\u4efd\u5173\u6389
            runCatching { socket.close() }
        }
    }

    override fun releaseAll() {
        synchronized(filePolicyLock) { filePolicy = null }
        asCallAudioShell { callAudio.stopAll() }
        restoreClip()
        synchronized(muted) { muted.packages() }.forEach { key ->
            AppAudioKey.parse(key)?.let { (pkg, user) -> audioMuted(pkg, user, false) } ?: synchronized(muted) { muted.remove(key) }
        }
        awake.stopAll()
        val (all, watch) = synchronized(displays) {
            displays.values.toList().also { displays.clear() } to orientationWatch.also { orientationWatch = null }
        }
        watch?.close()
        all.forEach { it.release() }
    }

    override fun destroy() {
        releaseAll()
        exitProcess(0)
    }

    companion object {
        internal const val TAG = "OrbitShell"
        internal const val MAX_TASKS = 100
        internal const val TAP_MS = 50L
        // injectStroke \u4e00\u7b14\u7684\u4e0a\u9650:\u70b9\u6570\u3001\u4ece\u6309\u4e0b\u5230\u62ac\u8d77\u7684\u6beb\u79d2\u6570
        internal const val STROKE_MAX_POINTS = 1_024
        internal const val STROKE_MAX_MS = 10_000L
        internal const val CMD_TIMEOUT_S = 10L
        internal const val COMMAND_OUTPUT_MAX = 64 * 1024
        internal const val READER_JOIN_MS = 1_000L
        internal val MODE_RE = Regex("[a-z_]+")
        internal const val PER_USER_RANGE = 100_000

        const val START_OK = 0
        const val START_IN_USE_ON_MAIN = 1
        const val START_NOT_FOUND = 2
        const val START_ERROR = 3
        /** \u51b7\u542f\u52a8\u88ab\u6539\u6210\u4e86\u666e\u901a\u542f\u52a8:App \u5728 Orbit \u7684\u5c4f\u4ee5\u5916\u8fd8\u6709\u4efb\u52a1\u3002 */
        const val START_OK_COLD_IGNORED = 4
        /** startView:\u6ca1\u6709 App \u80fd\u6253\u5f00\u8fd9\u4e2a\u94fe\u63a5\u3002 */
        const val START_UNRESOLVED = 5
        /** startView:\u94fe\u63a5\u4e0d\u5141\u8bb8\u6253\u5f00(\u89c1 [ShellLinks])\u3002 */
        const val START_INVALID_LINK = 6
        /** \u8fd9\u4e2a App \u6b63\u5728 Orbit \u7684\u53e6\u4e00\u5757\u5c4f\u4e0a\u7ed9\u522b\u7684\u4efb\u52a1\u7528\u3002 */
        const val START_IN_USE_BY_OTHER = 7
        /** startAppInUser:\u90a3\u4efd\u7528\u6237\u4e0d\u5728\u80fd\u7528\u4e4b\u5217(\u89c1 [AppCopies])\u3002 */
        const val START_USER_NOT_ALLOWED = 8

        // appCopyUsers \u7684 Bundle
        const val KEY_COPY_USERS = "users"
        const val KEY_COPY_SUMMARY = "summary"
        // UserProperties.PROFILE_API_VISIBILITY_HIDDEN
        internal const val PROFILE_API_VISIBILITY_HIDDEN = 1

        // setClipText \u7684\u7ed3\u679c
        const val CLIP_SET = 0
        const val CLIP_UNREADABLE = 1
        const val CLIP_FAILED = 2
        internal const val CLIP_LABEL = "Orbit"
        // AppOpsManager \u91cc\u8fd9\u4e2a\u540d\u5b57\u662f\u9690\u85cf\u7684
        internal const val OPSTR_READ_CLIPBOARD = "android:read_clipboard"
        internal const val READ_CLIPBOARD_IN_BACKGROUND = "android.permission.READ_CLIPBOARD_IN_BACKGROUND"

        internal val TASK_INFO: Class<*> by lazy { Class.forName("android.app.TaskInfo") }
        internal val WCT: Class<*> by lazy { Class.forName("android.window.WindowContainerTransaction") }
        internal const val INJECT_MODE_ASYNC = 0 // InputManager.INJECT_INPUT_EVENT_MODE_ASYNC
        internal const val INJECT_MODE_WAIT_FOR_RESULT = 1 // InputManager.INJECT_INPUT_EVENT_MODE_WAIT_FOR_RESULT
        internal const val INJECT_MODE_WAIT_FOR_FINISH = 2 // InputManager.INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH
        internal const val VIRTUAL_KEYBOARD = -1 // KeyCharacterMap.VIRTUAL_KEYBOARD
        internal const val USER_CURRENT = -2 // UserHandle.USER_CURRENT
        // WindowConfiguration.ACTIVITY_TYPE_*:\u684c\u9762\u3001\u6700\u8fd1\u4efb\u52a1\u3001\u52a9\u7406\u7b49\u662f\u522b\u7684\u79cd\u7c7b
        internal const val ACTIVITY_TYPE_UNDEFINED = 0
        internal const val ACTIVITY_TYPE_STANDARD = 1

        // DisplayManager.VIRTUAL_DISPLAY_FLAG_*(\u90e8\u5206\u4e3a\u9690\u85cf\u5e38\u91cf)
        internal const val FLAG_PUBLIC = 1 shl 0
        internal const val FLAG_OWN_CONTENT_ONLY = 1 shl 3
        internal const val FLAG_SUPPORTS_TOUCH = 1 shl 6
        internal const val FLAG_ROTATES_WITH_CONTENT = 1 shl 7
        internal const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        internal const val FLAG_TRUSTED = 1 shl 10
        internal const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11
        internal const val FLAG_ALWAYS_UNLOCKED = 1 shl 12
        internal const val FLAG_TOUCH_FEEDBACK_DISABLED = 1 shl 13
        internal const val FLAG_OWN_FOCUS = 1 shl 14
        internal const val FLAG_STEAL_TOP_FOCUS_DISABLED = 1 shl 16

        /**
         * \u5efa\u865a\u62df\u5c4f\u7528\u7684\u6807\u5fd7\u3002[trusted] \u4e3a false \u65f6\u53bb\u6389\u4f9d\u8d56\u53ef\u4fe1\u5c4f\u7684\u90a3\u51e0\u9879:\u6709\u7684\u7cfb\u7edf\u91cc shell \u6ca1\u6709
         * ADD_TRUSTED_DISPLAY,\u5e26\u4e0a TRUSTED \u4f1a\u88ab\u7cfb\u7edf\u4ee5 SecurityException \u62d2\u7edd;OWN_DISPLAY_GROUP\u3001ALWAYS_UNLOCKED
         * \u548c OWN_FOCUS/STEAL_TOP_FOCUS_DISABLED \u540c\u6837\u53ea\u5bf9\u53ef\u4fe1\u5c4f\u53ef\u7528\u3002\u5176\u4f59\u51e0\u9879\u4e0e\u53ef\u4fe1\u4e0e\u5426\u65e0\u5173,\u7167\u65e7\u3002
         */
        internal fun displayFlags(sdk: Int, trusted: Boolean): Int {
            var flags = FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or
                FLAG_ROTATES_WITH_CONTENT or FLAG_DESTROY_CONTENT_ON_REMOVAL
            if (sdk >= Build.VERSION_CODES.TIRAMISU) {
                flags = flags or FLAG_TOUCH_FEEDBACK_DISABLED
                if (trusted) flags = flags or FLAG_TRUSTED or FLAG_OWN_DISPLAY_GROUP or FLAG_ALWAYS_UNLOCKED
            }
            // \u53ea\u6709 OWN_FOCUS \u65f6,\u865a\u62df\u5c4f\u4e0a\u542f\u52a8 App \u6216 App \u81ea\u5df1\u5f00\u65b0\u9875\u9762\u90fd\u4f1a\u8ba9\u5b83\u6210\u4e3a\u300c\u6700\u4e0a\u5c42\u7126\u70b9\u5c4f\u300d,
            // \u4e3b\u5c4f\u7684\u7126\u70b9\u7a97\u53e3\u968f\u4e4b\u6e05\u7a7a;STEAL_TOP_FOCUS_DISABLED(\u9700\u540c\u65f6\u6709 OWN_FOCUS\u3001TRUSTED)\u8ba9\u5b83\u4e0d\u62a2\u4e3b\u5c4f\u7684\u7126\u70b9
            if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && trusted) {
                flags = flags or FLAG_OWN_FOCUS or FLAG_STEAL_TOP_FOCUS_DISABLED
            }
            return flags
        }

        /**
         * \u6ce8\u5165\u65b9\u5f0f\u3002\u6309\u952e\u7b49\u5230\u7cfb\u7edf\u5b9a\u4e0b\u6295\u7ed9\u8c01(WAIT_FOR_RESULT):\u5c4f\u4e0a\u6ca1\u6709\u80fd\u63a5\u6309\u952e\u7684\u7a97\u53e3\u65f6\u6ce8\u5165\u62a5\u5931\u8d25,\u8c03\u7528\u65b9\u624d\u4f1a\u9000\u56de shell \u547d\u4ee4
         * \u6216\u62a5\u52a8\u4f5c\u5931\u8d25,\u4e0d\u518d\u300c\u53d1\u4e86\u5c31\u7b97\u6210\u300d;\u53ea\u7b49\u6d3e\u53d1\u3001\u4e0d\u7b49 App \u5904\u7406\u5b8c,\u6700\u591a\u7b49\u5230\u7cfb\u7edf\u81ea\u5df1\u7684\u6ce8\u5165\u8d85\u65f6\u3002
         * \u89e6\u6478\u7167\u65e7\u4e0d\u7b49(ASYNC):\u4e00\u7b14\u5212\u8981\u6309\u65f6\u95f4\u9010\u70b9\u9001,\u7b49\u6d3e\u53d1\u4f1a\u6253\u4e71\u5feb\u6162\u3002[waitForFinish] \u7684(\u4e3b\u5c4f\u89e3\u9501\u8f93\u5165)\u7b49 App \u5904\u7406\u5b8c\u3002
         */
        internal fun injectMode(key: Boolean, waitForFinish: Boolean): Int = when {
            waitForFinish -> INJECT_MODE_WAIT_FOR_FINISH
            key -> INJECT_MODE_WAIT_FOR_RESULT
            else -> INJECT_MODE_ASYNC
        }

        /**
         * \u4e00\u5bf9\u6309\u4e0b/\u62ac\u8d77:\u53ea\u6709\u6309\u4e0b\u5c31\u6ca1\u6ce8\u5165\u6210\u529f\u65f6\u624d\u8d70 [fallback](shell \u547d\u4ee4);\u6309\u4e0b\u5df2\u9001\u8fbe\u540e\u518d\u9000\u56de\u4f1a\u9020\u6210\u4e00\u6b21\u591a\u4f59\u7684\u5b8c\u6574\u70b9\u51fb/\u6309\u952e,
         * \u8fd9\u65f6\u53ea\u8865\u53d1\u62ac\u8d77(\u5931\u8d25\u91cd\u8bd5\u4e00\u6b21)\u3002
         */
        internal inline fun sendPair(down: () -> Boolean, up: () -> Boolean, fallback: () -> Boolean): Boolean {
            if (!down()) return fallback()
            return up() || up()
        }

        /**
         * \u6709\u6ca1\u6709\u53ef\u5b9a\u5411\u6ce8\u5165\u7684\u76ee\u6807 uid\u3002\u5b89\u5353 13 \u8d77\u624d\u6709\u5b9a\u5411\u6ce8\u5165\u91cd\u8f7d(`injectInputEvent(event, mode, targetUid)`),
         * \u66f4\u65e9\u53ea\u80fd\u8d70\u975e\u5b9a\u5411\u6ce8\u5165;\u5305\u540d\u7f3a\u5931\u6216 uid \u89e3\u6790\u4e3a\u8d1f(\u672a\u88c5)\u4e5f\u89c6\u4e3a\u4e0d\u53ef\u5b9a\u5411\u3002
         */
        internal fun resolveTargetUid(sdkInt: Int, packageName: String?, userId: Int, uidLookup: (String, Int) -> Int): Int? =
            if (sdkInt < 33 || packageName == null) null else uidLookup(packageName, userId).takeIf { it >= 0 }

        /** \u53ea\u6709\u7f3a\u6743\u9650(SecurityException,\u5982 shell \u6ca1\u6709 ADD_TRUSTED_DISPLAY)\u624d\u503c\u5f97\u53bb\u6389\u53ef\u4fe1\u6807\u5fd7\u518d\u8bd5;\u522b\u7684\u5931\u8d25\u7167\u65e7\u62a5\u9519\u3002 */
        internal fun retryWithoutTrust(t: Throwable): Boolean = t is SecurityException

        // WindowManager.DISPLAY_IME_POLICY_LOCAL = 0, _FALLBACK_DISPLAY = 1, _HIDE = 2\u3002
        // \u771f\u673a(\u5b89\u5353 14)\u5b9e\u6d4b LOCAL:\u5728\u865a\u62df\u5c4f\u805a\u7126\u8f93\u5165\u6846\u540e\u8f93\u5165\u6cd5\u7a97\u53e3\u51fa\u73b0\u5728\u865a\u62df\u5c4f\u4e0a,\u4e3b\u5c4f\u7126\u70b9\u4e0d\u53d8,\u65e0\u9700 HIDE\u3002
        internal const val IME_POLICY = 0

        // SystemUI \u7684\u7ea6\u5b9a:\u6765\u81ea shell \u7684\u526a\u8d34\u677f\u5e26\u4e0a\u5b83\u5c31\u4e0d\u663e\u793a\u300c\u5df2\u590d\u5236\u300d\u6d6e\u5c42(\u5426\u5219\u4f1a\u5f39\u5728\u7528\u6237\u7684\u4e3b\u5c4f\u4e0a)
        internal const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE" // ClipDescription.EXTRA_IS_SENSITIVE(API 33)
        internal const val EXTRA_SUPPRESS_CLIPBOARD_OVERLAY = "com.android.systemui.SUPPRESS_CLIPBOARD_OVERLAY"

        /**
         * \u4e00\u4e2a\u4efb\u52a1(\u9875\u9762\u6240\u5728\u7684\u5305 [taskPackages]\u3001\u6240\u5c5e\u7528\u6237 [taskUser],\u8bfb\u4e0d\u5230\u4e3a null)\u662f\u4e0d\u662f [packageName] \u5728 [userId] \u90a3\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd\u3002
         * [userId] \u4e3a\u7a7a\u65f6\u4e0d\u5206\u54ea\u4e00\u4efd;\u4efb\u52a1\u7684\u7528\u6237\u8bfb\u4e0d\u5230\u65f6\u7b97\u662f(\u5b81\u53ef\u5f53\u6210\u5360\u7528,\u4e0d\u5192\u9669\u6253\u6270\u7528\u6237)\u3002
         */
        internal fun sameCopy(taskPackages: Collection<String>, taskUser: Int?, packageName: String, userId: Int?): Boolean =
            packageName in taskPackages && (userId == null || taskUser == null || taskUser == userId)

        /** \u89e3\u6790 `appops get <pkg> PLAY_AUDIO`:"PLAY_AUDIO: ignore; time=..." → "ignore";\u672a\u8bbe\u7f6e → "default"\u3002 */
        internal fun parsePlayAudioMode(output: String): String = AudioMuteLedger.parseSetMode(output) ?: "default"
    }
}
