package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TAG
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TASK_INFO
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.FLAG_OWN_DISPLAY_GROUP
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.displayFlags
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.IME_POLICY

// \u52a9\u624b\u670d\u52a1:\u865a\u62df\u5c4f\u521b\u5efa\u3001\u4eae\u5c4f\u4fdd\u6d3b\u3001\u65b9\u5411\u540c\u6b65\u4e0e\u7a97\u53e3\u6a21\u5f0f
internal fun ShellService.createVirtualDisplay(surface: Surface, width: Int, height: Int, dpi: Int, trusted: Boolean): Int {
    val flags = displayFlags(Build.VERSION.SDK_INT, trusted)
    val vd = displayManager.createVirtualDisplay("orbit-agent", width, height, dpi, surface, flags)
    val id = vd.display.displayId
    synchronized(displays) { displays[id] = vd }
    setFullscreenWindowingMode(id)
    ensureOrientationWatch()
    setImePolicy(id)
    if (DisplayAwake.needed(flags, FLAG_OWN_DISPLAY_GROUP, displayGroup(id))) awake.start(id)
    return id
}

internal fun ShellService.pokeDisplay(displayId: Int): Boolean {
    val (power, method) = userActivity ?: return false
    return try {
        method.invoke(power, displayId, SystemClock.uptimeMillis(), DisplayAwake.EVENT_TOUCH, 0)
        true
    } catch (t: Throwable) {
        Log.w(TAG, "userActivity failed, display keep-awake off", t)
        false
    }
}

/** \u8fd9\u5757\u5c4f\u6240\u5728\u7684\u663e\u793a\u7ec4(DisplayInfo.displayGroupId,\u9690\u85cf\u5b57\u6bb5);\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
@SuppressLint("PrivateApi")
internal fun ShellService.displayGroup(displayId: Int): Int? = runCatching {
    val global = Class.forName("android.hardware.display.DisplayManagerGlobal").getMethod("getInstance").invoke(null)!!
    val info = global.javaClass.getMethod("getDisplayInfo", Int::class.java).invoke(global, displayId)!!
    info.javaClass.getField("displayGroupId").getInt(info)
}.getOrNull()

/** \u53ea\u5f80\u8fd9\u4e2a\u670d\u52a1\u81ea\u5df1\u5efa\u7684\u865a\u62df\u5c4f\u4e0a\u542f\u52a8,\u8c03\u7528\u65b9\u4f20\u9519\u5c4f\u53f7(\u6bd4\u5982\u4e3b\u5c4f)\u4e5f\u4e0d\u4f1a\u6253\u6270\u7528\u6237\u3002 */
internal fun ShellService.ownDisplay(displayId: Int): Boolean = synchronized(displays) { displayId in displays }

/**
 * STEAL_TOP_FOCUS_DISABLED \u4fdd\u4f4f\u4e3b\u5c4f\u7126\u70b9,\u4f46\u6709\u7684\u7cfb\u7edf\u56e0\u6b64\u4e0d\u518d\u91c7\u7eb3\u540e\u53f0 Activity \u7684\u8f6c\u5c4f\u8bf7\u6c42\u3002
 * \u6709 Orbit \u7684\u5c4f\u65f6\u5f00\u4e00\u4e2a\u65b9\u5411\u76d1\u542c,\u53ea\u7ea0\u6b63\u81ea\u5df1\u8fd9\u5757\u5c4f\u7684\u65b9\u5411,\u4fdd\u7559\u539f\u6765\u7684\u7126\u70b9\u9694\u79bb\u3002
 * \u76d1\u542c\u5728\u9501\u5916\u5efa(\u6ce8\u518c\u8981\u8d70 binder);\u4e24\u6b21\u5efa\u5c4f\u540c\u65f6\u8fdb\u6765\u65f6\u53ea\u7559\u4e00\u4e2a,\u591a\u51fa\u6765\u7684\u5173\u6389\u3002
 */
internal fun ShellService.ensureOrientationWatch() {
    if (Build.VERSION.SDK_INT < 34 || synchronized(displays) { orientationWatch != null }) return
    val watch = runCatching {
        DisplayOrientationWatch(
            taskManager,
            active = { synchronized(displays) { displays.isNotEmpty() } },
            onRequestedOrientation = { taskId, orientation -> requestedOrientations[taskId] = orientation },
            onTaskRemoved = { taskId -> requestedOrientations.remove(taskId) },
            sync = ::syncDisplayOrientations,
        )
    }.onFailure { Log.w(TAG, "display orientation watcher unavailable", it) }.getOrNull() ?: return
    val spare = synchronized(displays) {
        if (orientationWatch == null && displays.isNotEmpty()) { orientationWatch = watch; null } else watch
    }
    spare?.close()
}

/**
 * \u6309\u5404\u5c4f\u6700\u4e0a\u9762\u4efb\u52a1\u7684\u5e94\u7528\u7a97\u53e3\u6bd4\u4f8b\u7ea0\u6b63\u5c4f\u65b9\u5411\u3002\u9501\u91cc\u53ea\u62cd\u4e00\u4efd\u5c4f\u7684\u5feb\u7167;
 * \u67e5\u4efb\u52a1\u3001\u8bfb\u5b57\u6bb5\u3001freezeDisplayRotation \u548c\u9000\u56de\u7684 `wm` \u547d\u4ee4\u90fd\u5728\u9501\u5916,\u4e0d\u6321\u5efa\u5c4f\u3001\u653e\u5c4f\u548c\u542f\u52a8\u3002
 */
@SuppressLint("PrivateApi")
internal fun ShellService.syncDisplayOrientations() {
    val ours = synchronized(displays) { displays.toMap() }
    if (ours.isEmpty()) return
    val top = allTasks().groupBy { TASK_INFO.getField("displayId").getInt(it) }
    for ((id, vd) in ours) runCatching {
        val task = top[id]?.firstOrNull() ?: return@runCatching
        val taskId = TASK_INFO.getField("taskId").getInt(task)
        val compat = runCatching { TASK_INFO.getField("appCompatTaskInfo").get(task) }.getOrNull() ?: task
        val cls = compat.javaClass
        // \u5b89\u5353 15 \u8d77\u53e6\u6709\u660e\u786e\u7684 letterbox \u6807\u5fd7;14 \u7684\u5bbd\u9ad8\u53ea\u5728\u90e8\u5206 letterbox \u6a21\u5f0f\u4e0b\u586b\u5145\u3002
        if (runCatching { cls.getField("topActivityBoundsLetterboxed").getBoolean(compat) }.getOrDefault(true).not()) return@runCatching
        val width = runCatching { cls.getField("topActivityLetterboxWidth").getInt(compat) }.getOrDefault(0)
        val height = runCatching { cls.getField("topActivityLetterboxHeight").getInt(compat) }.getOrDefault(0)
        val display = vd.display
        val mode = display.mode
        val rotation = DisplayOrientation.rotation(
            mode.physicalWidth, mode.physicalHeight, display.rotation, width, height,
            requestedOrientations[taskId] ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
        ) ?: return@runCatching
        // \u5feb\u7167\u4e4b\u540e\u8fd9\u5757\u5c4f\u53ef\u80fd\u5df2\u7ecf\u653e\u6389\u4e86
        if (!ownDisplay(id)) return@runCatching
        val ok = runCatching {
            val wm = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null)!!
            val method = wm.javaClass.methods.first { it.name == "freezeDisplayRotation" }
            if (method.parameterTypes.size == 3) method.invoke(wm, id, rotation, "orbit") else method.invoke(wm, id, rotation)
        }.isSuccess
        if (!ok) exec("wm", "user-rotation", "-d", "$id", "lock", "$rotation")
    }.onFailure { Log.w(TAG, "orientation sync failed on display $id", it) }
}

/**
 * \u53ea\u8bbe\u7f6e\u521a\u5efa\u597d\u7684 Orbit \u5c4f,\u4e0d\u6539\u4e3b\u5c4f\u3002\u6709\u7684\u7cfb\u7edf\u4f1a\u628a\u65b0\u5efa\u7684\u5916\u63a5/\u865a\u62df\u5c4f\u9ed8\u8ba4\u8bbe\u6210 freeform,
 * App \u56e0\u6b64\u7f29\u6210\u5c0f\u7a97,\u65e0\u969c\u788d\u5750\u6807\u8fd8\u4f1a\u53d7\u7a97\u53e3\u7f29\u653e\u5f71\u54cd\u3002\u5efa\u5c4f\u540e\u3001\u542f\u52a8\u4efb\u4f55\u9875\u9762\u524d\u660e\u786e\u4f7f\u7528\u5168\u5c4f\u6a21\u5f0f,
 * \u540e\u7eed\u7684 App \u542f\u52a8\u3001\u9875\u9762\u8df3\u8f6c\u548c\u4ece\u4e3b\u5c4f\u632a\u56de\u6765\u7684\u4efb\u52a1\u90fd\u6cbf\u7528\u8fd9\u5757\u5c4f\u7684\u7b56\u7565\u3002
 */
@SuppressLint("PrivateApi")
internal fun ShellService.setFullscreenWindowingMode(displayId: Int) {
    runCatching {
        val wm = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null)!!
        // WindowConfiguration.WINDOWING_MODE_FULLSCREEN = 1 (\u9690\u85cf\u5e38\u91cf)
        wm.javaClass.getMethod("setWindowingMode", Int::class.java, Int::class.java).invoke(wm, displayId, 1)
    }.onFailure {
        Log.w(TAG, "setWindowingMode failed, falling back to wm", it)
        if (exec("wm", "set-display-windowing-mode", "-d", "$displayId", "1") != 0) {
            Log.w(TAG, "could not set fullscreen windowing mode on display $displayId")
        }
    }
}

/** IWindowManager.setDisplayImePolicy:\u8f93\u5165\u6cd5\u4e0d\u5f39\u5230\u7528\u6237\u7684\u4e3b\u5c4f\u3002\u9009\u54ea\u79cd\u7b56\u7565\u89c1 IME_POLICY\u3002 */
@SuppressLint("PrivateApi")
internal fun ShellService.setImePolicy(displayId: Int) {
    runCatching {
        val wm = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null)!!
        wm.javaClass.getMethod("setDisplayImePolicy", Int::class.java, Int::class.java).invoke(wm, displayId, IME_POLICY)
    }.onFailure { Log.w(TAG, "setDisplayImePolicy failed", it) }
}
