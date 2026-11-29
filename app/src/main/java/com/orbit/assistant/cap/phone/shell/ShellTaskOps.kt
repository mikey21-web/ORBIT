package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.content.ComponentName
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Display
import com.orbit.assistant.cap.phone.shell.ShellService.Behind
import com.orbit.assistant.cap.phone.shell.ShellService.Sorting
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TAG
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.MAX_TASKS
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.PER_USER_RANGE
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TASK_INFO
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.WCT
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.ACTIVITY_TYPE_UNDEFINED
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.ACTIVITY_TYPE_STANDARD
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.resolveTargetUid
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.sameCopy

// \u52a9\u624b\u670d\u52a1:\u4efb\u52a1\u6808\u67e5\u8be2\u3001\u632a\u5c4f\u3001\u7559\u5728\u540e\u53f0\u4e0e\u6536\u5c3e\u5173\u95ed
/** \u8be5\u5305\u5728\u4e3b\u5c4f\u6709\u53ef\u89c1\u4efb\u52a1,\u6216\u8005\u5c31\u662f\u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u3002[userId] \u4e0d\u4e3a\u7a7a\u65f6\u53ea\u770b\u90a3\u4efd\u7528\u6237\u91cc\u7684(\u89c1 [sameCopy])\u3002 */
internal fun ShellService.inUseOnMainScreen(packageName: String, userId: Int? = null): Boolean {
    val visibleField = runCatching { TASK_INFO.getField("isVisible") }.getOrNull()
    return tasksOn(Display.DEFAULT_DISPLAY).withIndex().any { (index, task) ->
        isCopy(task, packageName, userId) && (visibleField?.getBoolean(task) ?: (index == 0))
    }
}

/**
 * IActivityTaskManager.getTasks:\u6309\u6700\u8fd1\u4f7f\u7528\u6392\u5e8f,shell \u6301\u6709 REAL_GET_TASKS,\u80fd\u770b\u5230\u6240\u6709 App \u7684\u4efb\u52a1\u3002
 * API 33+ \u6709\u5e26 displayId \u7684\u91cd\u8f7d,\u4f18\u5148\u7528\u5b83;\u66f4\u65e9\u7684\u7248\u672c\u53d6\u5168\u90e8\u518d\u6309 TaskInfo.displayId \u8fc7\u6ee4\u3002
 */
internal fun ShellService.tasksOn(displayId: Int): List<Any> {
    val methods = taskManager.javaClass.methods.filter { it.name == "getTasks" }
    val withDisplay = methods.firstOrNull { it.parameterTypes.size == 4 }
    val tasks = if (withDisplay != null) {
        withDisplay.invoke(taskManager, MAX_TASKS, false, false, displayId)
    } else {
        methods.first { it.parameterTypes.size == 3 }.invoke(taskManager, MAX_TASKS, false, false)
    } as List<*>
    val displayField = TASK_INFO.getField("displayId")
    return tasks.filterNotNull().filter { displayField.getInt(it) == displayId }
}

/** \u6240\u6709\u5c4f\u4e0a\u7684\u4efb\u52a1:\u5e26\u5c4f\u53f7\u7684\u91cd\u8f7d\u4f20 INVALID_DISPLAY \u5373\u4e0d\u6309\u5c4f\u8fc7\u6ee4\u3002 */
internal fun ShellService.allTasks(): List<Any> {
    val methods = taskManager.javaClass.methods.filter { it.name == "getTasks" }
    val withDisplay = methods.firstOrNull { it.parameterTypes.size == 4 }
    val tasks = if (withDisplay != null) {
        withDisplay.invoke(taskManager, MAX_TASKS, false, false, Display.INVALID_DISPLAY)
    } else {
        methods.first { it.parameterTypes.size == 3 }.invoke(taskManager, MAX_TASKS, false, false)
    } as List<*>
    return tasks.filterNotNull()
}

internal fun ShellService.task(taskId: Int): Any? {
    val idField = TASK_INFO.getField("taskId")
    return allTasks().firstOrNull { idField.getInt(it) == taskId }
}

internal fun ShellService.sortAndMove(displayId: Int, keep: Array<String>?, close: Array<String>?): Sorting {
    val closed = ArrayList<String>()
    val notes = LinkedHashSet<String>()
    // \u5df2\u632a\u5230\u4e3b\u5c4f\u540e\u9762\u7684;\u4e2d\u9014\u51fa\u9519\u4e5f\u7167\u8bb0,\u4e0b\u6b21\u6253\u5f00\u63a5\u5f97\u4e0a
    val moved = ArrayList<AppsAfterTask.Fate>()
    val hidden = HashSet<Int>()
    try {
        val playing = playingUids()
        if (playing == null) notes += AppsAfterTask.NOTE_PLAYBACK_UNKNOWN
        val rows = tasksOn(displayId)
        val idField = TASK_INFO.getField("taskId")
        val byId = rows.associateBy { idField.getInt(it) }
        val fates = AppsAfterTask.decide(rows.map { afterTaskRow(it, playing) },
            AppsAfterTask.normalize(keep, myUser), AppsAfterTask.normalize(close, myUser))
        var supported = true
        for (f in fates) {
            if (!f.keep) { closed += AppsAfterTask.closedEntry(f); continue }
            if (!supported) { closed += AppsAfterTask.closedEntry(f.copy(keep = false, why = AppsAfterTask.Why.MoveUnsupported)); continue }
            when (keepBehind(byId.getValue(f.task.id))) {
                Behind.OK -> moved += f
                Behind.HIDDEN -> { moved += f; hidden += f.task.id }
                Behind.UNSUPPORTED -> {
                    supported = false
                    notes += AppsAfterTask.NOTE_MOVE_UNSUPPORTED
                    closed += AppsAfterTask.closedEntry(f.copy(keep = false, why = AppsAfterTask.Why.MoveUnsupported))
                }
            }
        }
        // \u632a\u8fc7\u53bb\u4e4b\u540e\u53c8\u51fa\u58f0\u7684(\u6ca1\u6807\u8fc7 keep):\u632a\u56de\u8fd9\u5757\u5c4f,\u968f\u5c4f\u5173\u6389;\u632a\u4e0d\u56de\u5c31\u76f4\u63a5\u5173
        val playingNow = if (moved.isEmpty()) null else playingUids()
        val nowLoud = moved.map { f -> AppsAfterTask.recheck(f, task(f.task.id)?.let { playingIn(it, playingNow) }) }.filter { !it.keep }
        for (f in nowLoud) {
            sendBackToClose(f.task.id, displayId)
            moved.removeAll { it.task.id == f.task.id }
            closed += AppsAfterTask.closedEntry(f)
        }
    } catch (t: Throwable) {
        Log.e(TAG, "finishDisplay: cannot inspect tasks, closing the rest with the display", t)
        notes += "error ${t.javaClass.simpleName}"
    }
    return Sorting(moved, closed, notes, hidden)
}

/**
 * [finishDisplay] \u7684\u6700\u540e\u4e00\u6bb5,\u5728\u9501\u91cc:\u6309 [SettleBehind.closeOut] \u518d\u5b9a\u4e00\u6b21\u3002\u7b49\u5230\u8d85\u65f6\u8fd8\u770b\u5f97\u89c1\u7684\u632a\u56de\u8fd9\u5757\u5c4f\u968f\u5c4f\u5173\u6389
 * (\u548c\u632a\u8fc7\u53bb\u53c8\u51fa\u58f0\u7684\u540c\u4e00\u6761\u8def,\u4e0d\u7559\u5728\u7528\u6237\u773c\u524d),\u8bb0\u6210\u6ca1\u7559\u4e0b([AppsAfterTask.Why.StillInFront]);\u5df2\u4e0d\u5728\u4e3b\u5c4f\u7684\u4e0d\u518d\u8bb0;
 * \u8bb0\u4e0b\u7559\u4e0b\u7684,\u91ca\u653e\u5c4f\u3002\u6ca1\u80fd\u7b49(\u8bfb\u4e0d\u4e86\u4efb\u52a1\u5217\u8868,[settled] \u4e3a null)\u65f6\u7167\u7559,\u7ed3\u679c\u91cc\u5199\u660e\u6ca1\u6838\u5bf9\u4e0a\u3002
 */
internal fun ShellService.closeOut(displayId: Int, sorting: Sorting, settled: SettleBehind.Plan.Done?): Bundle {
    val (moved, closed, notes) = Triple(sorting.moved, sorting.closed, sorting.notes)
    if (settled == null) notes += AppsAfterTask.NOTE_SETTLE_UNKNOWN
    else try {
        // \u7b49\u7684\u65f6\u5019\u4e0d\u5360\u9501:\u56de\u5230\u9501\u91cc\u518d\u770b\u4e00\u6b21,\u522b\u7684\u4efb\u52a1\u8fd9\u4f1a\u513f\u628a\u5b83\u62ff\u8d70\u4e86\u3001\u6216\u5df2\u7ecf\u843d\u5b9a\u7684,\u90fd\u4e0d\u52a8
        val ids = moved.mapTo(LinkedHashSet()) { it.task.id }
        val final = SettleBehind.closeOut(ids, settled.fallback, seenOnMain(ids))
        for (f in moved.filter { it.task.id in final.fallback }) {
            Log.w(TAG, "task ${f.task.id} is still in front on the main screen, closing it with display $displayId")
            sendBackToClose(f.task.id, displayId)
            closed += AppsAfterTask.closedEntry(f.copy(keep = false, why = AppsAfterTask.Why.StillInFront))
        }
        if (final.fallback.isNotEmpty()) notes += AppsAfterTask.NOTE_STILL_IN_FRONT
        if (final.gone.isNotEmpty()) Log.i(TAG, "tasks ${final.gone} left the main screen while settling; not keeping them")
        moved.removeAll { it.task.id !in final.kept }
    } catch (t: Throwable) {
        Log.e(TAG, "finishDisplay: cannot recheck the main screen", t)
        notes += "error ${t.javaClass.simpleName}"
    }
    // \u53d6\u6d88\u9690\u85cf\u6ca1\u505a\u6210\u7684:\u7559\u5728\u4e3b\u5c4f\u4f46\u6700\u8fd1\u4efb\u52a1\u91cc\u770b\u4e0d\u89c1,\u4e0b\u6b21\u6253\u5f00\u540c\u4e00\u4efd\u65f6 resumeKept \u632a\u56de\u6765\u8865\u4e0a\u53d6\u6d88\u9690\u85cf
    val hidden = moved.count { it.task.id in sorting.hidden }
    if (hidden > 0) notes += "$hidden ${AppsAfterTask.NOTE_LEFT_HIDDEN}"
    synchronized(kept) { moved.forEach { kept[it.task.id] = it.key } }
    releaseDisplay(displayId)
    return Bundle().apply {
        putStringArray(AppsAfterTask.KEY_KEPT, moved.map { it.key }.toTypedArray())
        putStringArray(AppsAfterTask.KEY_CLOSED, closed.toTypedArray())
        putString(AppsAfterTask.KEY_NOTE, notes.joinToString("; ").ifEmpty { null })
    }
}

/** \u4e0d\u7559\u7684\u4efb\u52a1\u632a\u56de Orbit \u7684\u5c4f [displayId],\u968f\u5c4f\u5173\u6389;\u632a\u4e0d\u56de\u5c31\u76f4\u63a5\u5173\u3002 */
internal fun ShellService.sendBackToClose(taskId: Int, displayId: Int) {
    if (!moveRoot(taskId, displayId)) removeTask(taskId)
}

/** \u4efb\u52a1\u7684\u4e00\u884c\u7ed9 [AppsAfterTask.decide]:\u952e\u3001\u662f\u4e0d\u662f\u666e\u901a App \u7684\u9875\u9762\u3001\u662f\u4e0d\u662f Orbit \u81ea\u5df1\u7684\u3001\u6b64\u523b\u51fa\u4e0d\u51fa\u58f0\u3002 */
internal fun ShellService.afterTaskRow(t: Any, playing: Map<Int, Set<String>>?): AppsAfterTask.Task {
    val user = runCatching { TASK_INFO.getField("userId").getInt(t) }.getOrDefault(myUser)
    val pkgs = packagesOf(t).distinct()
    val type = runCatching { TASK_INFO.getField("topActivityType").getInt(t) }.getOrNull()
    return AppsAfterTask.Task(
        id = TASK_INFO.getField("taskId").getInt(t),
        keys = pkgs.map { AppsAfterTask.keyOf(it, user, myUser) },
        standard = type == null || type == ACTIVITY_TYPE_UNDEFINED || type == ACTIVITY_TYPE_STANDARD,
        own = pkgs.any { it in ownPackages },
        playing = playingIn(t, playing),
        muted = synchronized(muted) { pkgs.any { muted.contains(AppsAfterTask.keyOf(it, user, myUser)) } },
    )
}

/** \u8fd9\u4e2a\u4efb\u52a1\u7684 App(\u540c\u4e00\u4efd\u7528\u6237\u91cc\u7684)\u6b64\u523b\u5728\u51fa\u58f0;\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
internal fun ShellService.playingIn(task: Any, playing: Map<Int, Set<String>>?): Boolean? {
    playing ?: return null
    val user = runCatching { TASK_INFO.getField("userId").getInt(task) }.getOrNull()
    val pkgs = packagesOf(task)
    return playing.any { (uid, owners) -> (user == null || uid / PER_USER_RANGE == user) && pkgs.any { it in owners } }
}

/**
 * \u6b64\u523b\u6b63\u5728\u64ad\u653e\u7684 uid → \u8fd9\u4e2a uid \u7684\u5305\u3002\u5148\u95ee\u97f3\u9891\u670d\u52a1(AudioManager.getActivePlaybackConfigurations,
 * \u5e26 MODIFY_AUDIO_ROUTING \u65f6\u624d\u7ed9\u51fa uid);\u62ff\u5230\u7684 uid \u88ab\u9690\u53bb\u65f6\u6539\u8bfb `dumpsys audio`\u3002\u53ea\u8ba4\u64ad\u653e\u5668\u72b6\u6001\u4e3a started \u7684
 * (\u88ab Orbit \u9759\u97f3\u7684\u7167\u6837\u7b97\u5728\u64ad:\u9759\u97f3\u53ea\u662f\u6ca1\u58f0,\u8fd8\u539f\u5c31\u54cd)\u3002\u90fd\u8bfb\u4e0d\u5230\u4e3a null\u3002
 */
internal fun ShellService.playingUids(): Map<Int, Set<String>>? {
    val uids = runCatching {
        val configs = context.getSystemService(AudioManager::class.java).activePlaybackConfigurations
        val uidOf = AudioPlaybackConfiguration::class.java.getMethod("getClientUid")
        val stateOf = AudioPlaybackConfiguration::class.java.getMethod("getPlayerState")
        val rows = configs.map { (uidOf.invoke(it) as Int) to (stateOf.invoke(it) as Int) }
        if (rows.any { it.first < 0 }) null
        else rows.filter { it.second == AppsAfterTask.PLAYER_STATE_STARTED }.map { it.first }.toSet()
    }.onFailure { Log.w(TAG, "playback configurations unavailable", it) }.getOrNull()
        ?: sh("dumpsys", "audio").takeIf { it.first == 0 }?.second?.let(AppsAfterTask::playingUids)
        ?: return null
    return uids.associateWith { uid ->
        runCatching { context.packageManager.getPackagesForUid(uid)?.toSet() }.getOrNull().orEmpty()
    }
}

/**
 * \u628a Orbit \u5c4f\u4e0a\u7684\u4efb\u52a1 [row] \u632a\u5230\u4e3b\u5c4f\u6700\u540e\u9762\u3002\u79fb\u52a8\u6210\u529f\u540e reorder/\u53d6\u6d88\u9690\u85cf\u6ca1\u505a\u6210\u4e5f\u4e0d\u5220\u4efb\u52a1:\u8fd8\u770b\u5f97\u89c1\u7684\u4ea4\u7ed9 [settleBehind] \u7b49\u8fc7\u6e21\u3001
 * \u518d\u6392\u5230\u540e\u9762;\u4e00\u76f4\u85cf\u7740\u7684\u8fd4\u56de [Behind.HIDDEN],\u7ed3\u679c\u91cc\u5199\u660e,\u4e0b\u6b21 [resumeKept] \u632a\u56de\u6765\u65f6\u53d6\u6d88\u9690\u85cf\u3002
 */
internal fun ShellService.keepBehind(row: Any): Behind {
    val id = TASK_INFO.getField("taskId").getInt(row)
    val token = runCatching { TASK_INFO.getField("token").get(row) }.getOrNull() ?: return Behind.UNSUPPORTED
    if (!transact { wct -> wctCall(wct, "setHidden", token, true) }) return Behind.UNSUPPORTED
    if (!moveRoot(id, Display.DEFAULT_DISPLAY)) {
        transact { wct -> wctCall(wct, "setHidden", token, false) }
        return Behind.UNSUPPORTED
    }
    // \u9690\u85cf\u7740 reorder \u518d\u53d6\u6d88\u9690\u85cf,\u5426\u5219\u7cfb\u7edf\u4e0d\u632a\u5b83;\u4e24\u6b65\u653e\u5728\u540c\u4e00\u4e2a\u4e8b\u52a1\u91cc\u3002
    val placed = transact { wct ->
        wctCall(wct, "reorder", token, false)
        wctCall(wct, "setHidden", token, false)
    }
    if (placed) return Behind.OK
    // \u522b\u628a\u5b83\u7559\u5728\u9690\u85cf\u72b6\u6001;\u53d6\u6d88\u9690\u85cf\u540e\u5728\u4e0a\u9762\u7684,\u4ea4\u7ed9 settleBehind \u518d\u6392\u5230\u540e\u9762\u3002
    if (transact { wct -> wctCall(wct, "setHidden", token, false) }) return Behind.OK
    Log.w(TAG, "task $id is still hidden on the main screen; resumeKept will unhide it")
    return Behind.HIDDEN
}

/** [ids] \u91cc\u6b64\u523b\u8fd8\u5728\u4e3b\u5c4f\u4e0a\u7684\u4efb\u52a1,\u548c\u5b83\u4eec\u770b\u4e0d\u770b\u5f97\u89c1;\u8bfb\u4e0d\u5230 isVisible \u65f6\u6309\u300c\u662f\u4e0d\u662f\u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u300d\u770b(\u90a3\u91cc\u7684\u4efb\u52a1\u6309\u6700\u8fd1\u4f7f\u7528\u6392,\u53ea\u4f5c\u9000\u8def)\u3002 */
internal fun ShellService.seenOnMain(ids: Set<Int>): List<SettleBehind.Seen> {
    if (ids.isEmpty()) return emptyList()
    val idField = TASK_INFO.getField("taskId")
    val visibleField = runCatching { TASK_INFO.getField("isVisible") }.getOrNull()
    return tasksOn(Display.DEFAULT_DISPLAY).withIndex().mapNotNull { (index, row) ->
        val id = idField.getInt(row)
        if (id !in ids) null else SettleBehind.Seen(id, onMain = true, visible = visibleField?.getBoolean(row) ?: (index == 0))
    }
}

/**
 * \u7b49\u632a\u5230\u4e3b\u5c4f\u7684\u4efb\u52a1 [moved] \u9000\u5230\u7528\u6237\u770b\u4e0d\u89c1\u7684\u5730\u65b9,\u89c4\u5219\u89c1 [SettleBehind]\u3002\u4e0d\u5728 [launchLock] \u91cc\u8c03:\u8981\u7b49\u6700\u591a [SettleBehind.TIMEOUT_MS]\u3002
 * \u8bfb\u4e0d\u4e86\u4efb\u52a1\u5217\u8868\u65f6\u8fd4\u56de null(\u8c03\u7528\u65b9\u7167\u7559,\u7ed3\u679c\u91cc\u5199\u660e\u6ca1\u6838\u5bf9\u4e0a)\u3002
 */
internal fun ShellService.settleBehind(moved: Set<Int>): SettleBehind.Plan.Done? = try {
    val start = SystemClock.uptimeMillis()
    var lastReorder: Long? = null
    var watching = moved
    val gone = LinkedHashSet<Int>()
    var done: SettleBehind.Plan.Done? = null
    while (done == null) {
        val now = SystemClock.uptimeMillis()
        when (val plan = SettleBehind.plan(watching, seenOnMain(watching), now - start, lastReorder?.let { now - it })) {
            is SettleBehind.Plan.Done -> done = plan.copy(gone = plan.gone + gone)
            is SettleBehind.Plan.Wait -> {
                gone += plan.gone
                watching = watching - plan.gone
                if (plan.reorder.isNotEmpty()) {
                    lastReorder = now
                    sendToBack(plan.reorder)
                }
                Thread.sleep(SettleBehind.POLL_MS)
            }
        }
    }
    if (done.fallback.isNotEmpty()) Log.w(TAG, "moved tasks ${done.fallback} are still visible on the main screen after ${SettleBehind.TIMEOUT_MS}ms")
    done
} catch (t: Throwable) {
    Log.e(TAG, "cannot watch moved tasks settle on the main screen", t)
    null
}

/** \u628a\u4e3b\u5c4f\u4e0a\u7684\u8fd9\u4e9b\u4efb\u52a1\u518d\u6392\u5230\u6700\u540e\u9762(\u8fc7\u6e21\u8fd8\u6ca1\u5b8c\u7684\u4e0d\u7b97\u5931\u8d25,\u4e0b\u4e00\u8f6e\u518d\u770b)\u3002 */
internal fun ShellService.sendToBack(ids: Set<Int>) {
    val idField = TASK_INFO.getField("taskId")
    for (row in tasksOn(Display.DEFAULT_DISPLAY)) {
        val id = idField.getInt(row)
        if (id !in ids) continue
        Log.w(TAG, "moved task $id is still visible on the main screen, sending it back")
        val token = runCatching { TASK_INFO.getField("token").get(row) }.getOrNull() ?: continue
        transact { wct -> wctCall(wct, "reorder", token, false) }
    }
}

/** IActivityTaskManager.moveRootTaskToDisplay;\u63a5\u53e3\u4e0d\u5728\u65f6\u9000\u56de `am display move-stack`(\u540c\u4e00\u4e2a\u8c03\u7528)\u3002 */
internal fun ShellService.moveRoot(taskId: Int, displayId: Int): Boolean = moveTask(taskId, displayId)

/** IActivityTaskManager.removeTask(\u5173\u6389\u4efb\u52a1,\u548c\u6700\u8fd1\u4efb\u52a1\u91cc\u5212\u6389\u4e00\u6837);\u4e0d\u884c\u9000\u56de `am stack remove`\u3002 */
internal fun ShellService.removeTask(taskId: Int): Boolean = try {
    taskManager.javaClass.getMethod("removeTask", Int::class.java).invoke(taskManager, taskId) as Boolean
} catch (t: Throwable) {
    Log.w(TAG, "removeTask unavailable, falling back to am", t)
    exec("am", "stack", "remove", "$taskId") == 0
}

/** \u5efa\u4e00\u4e2a WindowContainerTransaction,\u7ecf IWindowOrganizerController.applyTransaction \u4ea4\u7ed9\u7cfb\u7edf;\u54ea\u4e00\u6b65\u4e0d\u884c\u8fd4\u56de false\u3002 */
@SuppressLint("PrivateApi")
internal fun ShellService.transact(build: (Any) -> Unit): Boolean = try {
    val wct = WCT.getConstructor().newInstance()
    build(wct)
    val controller = taskManager.javaClass.getMethod("getWindowOrganizerController").invoke(taskManager)!!
    controller.javaClass.methods.first { it.name == "applyTransaction" && it.parameterTypes.size == 1 }.invoke(controller, wct)
    true
} catch (t: Throwable) {
    Log.w(TAG, "window container transaction failed", t)
    false
}

@SuppressLint("PrivateApi")
internal fun ShellService.wctCall(wct: Any, method: String, token: Any, flag: Boolean) {
    WCT.getMethod(method, Class.forName("android.window.WindowContainerToken"), Boolean::class.javaPrimitiveType).invoke(wct, token, flag)
}

/** \u4e3b\u5c4f\u4e0a(\u6ca1\u5728\u7528\u6237\u773c\u524d)\u7684\u3001\u4e0a\u6b21\u4efb\u52a1\u7559\u4e0b\u7684\u8fd9\u4efd App \u7684\u4efb\u52a1\u3002 */
internal fun ShellService.keptOnMain(packageName: String, userId: Int): List<Any> {
    val ids = synchronized(kept) { kept.keys.toSet() }
    if (ids.isEmpty()) return emptyList()
    val idField = TASK_INFO.getField("taskId")
    val displayField = TASK_INFO.getField("displayId")
    val visibleField = runCatching { TASK_INFO.getField("isVisible") }.getOrNull()
    val all = allTasks()
    // \u5df2\u7ecf\u4e0d\u5728\u7684\u4efb\u52a1\u4e0d\u518d\u8bb0\u7740
    synchronized(kept) { kept.keys.retainAll(all.map { idField.getInt(it) }.toSet()) }
    return all.filter { t ->
        idField.getInt(t) in ids && displayField.getInt(t) == Display.DEFAULT_DISPLAY && isCopy(t, packageName, userId) &&
            visibleField?.getBoolean(t) != true
    }
}

/** \u628a\u7559\u5728\u4e3b\u5c4f\u540e\u9762\u7684\u90a3\u4e2a\u4efb\u52a1\u632a\u56de Orbit \u7684\u5c4f;\u6ca1\u6709\u3001\u6216\u632a\u4e0d\u4e86\u8fd4\u56de false(\u8c03\u7528\u65b9\u7167\u5e38\u542f\u52a8)\u3002 */
internal fun ShellService.resumeKept(displayId: Int, packageName: String, userId: Int): Boolean {
    val row = runCatching { keptOnMain(packageName, userId).firstOrNull() }.getOrNull() ?: return false
    val id = TASK_INFO.getField("taskId").getInt(row)
    if (!moveRoot(id, displayId)) return false
    // \u6536\u5c3e\u65f6\u6ca1\u6765\u5f97\u53ca\u53d6\u6d88\u9690\u85cf\u7684,\u632a\u56de\u6765\u8865\u4e00\u6b21\u3002
    val token = runCatching { TASK_INFO.getField("token").get(row) }.getOrNull()
    if (token != null && !transact { wct -> wctCall(wct, "setHidden", token, false) }) {
        Log.w(TAG, "task $id is still hidden after moving it back to display $displayId")
    }
    synchronized(kept) { kept.remove(id) }
    return true
}

/** \u51b7\u542f\u52a8\u524d\u5173\u6389\u4e0a\u6b21\u4efb\u52a1\u7559\u5728\u4e3b\u5c4f\u540e\u9762\u7684\u90a3\u4efd(Orbit \u81ea\u5df1\u7559\u4e0b\u7684,\u4e0d\u662f\u7528\u6237\u7684\u72b6\u6001)\u3002 */
internal fun ShellService.dropKept(packageName: String, userId: Int) {
    keptOnMain(packageName, userId).forEach { t ->
        val id = TASK_INFO.getField("taskId").getInt(t)
        if (removeTask(id)) synchronized(kept) { kept.remove(id) }
    }
}

/** \u6240\u6709\u5c4f\u4e0a\u7684\u4efb\u52a1,\u6362\u6210 [MainScreenLog.Task];\u9875\u9762\u79cd\u7c7b\u8bfb\u4e0d\u5230\u65f6\u5f53\u4f5c\u666e\u901a App \u7684\u9875\u9762\u3002 */
internal fun ShellService.taskRows(): List<MainScreenLog.Task> {
    val id = TASK_INFO.getField("taskId")
    val display = TASK_INFO.getField("displayId")
    val user = runCatching { TASK_INFO.getField("userId") }.getOrNull()
    val type = runCatching { TASK_INFO.getField("topActivityType") }.getOrNull()
    return allTasks().map { t ->
        val top = TASK_INFO.getField("topActivity").get(t) as? ComponentName
        MainScreenLog.Task(
            taskId = id.getInt(t),
            displayId = display.getInt(t),
            packageName = top?.packageName ?: (TASK_INFO.getField("baseActivity").get(t) as? ComponentName)?.packageName,
            userId = user?.getInt(t) ?: -1,
            topActivity = top?.className,
            standard = type?.getInt(t)?.let { it == ACTIVITY_TYPE_UNDEFINED || it == ACTIVITY_TYPE_STANDARD } ?: true,
        )
    }
}

/** \u865a\u62df\u5c4f\u9876\u90e8\u4efb\u52a1\u7684 uid(\u5b9a\u5411\u6ce8\u5165\u7684\u76ee\u6807);\u89e3\u6790\u4e0d\u5230\u8fd4\u56de null(\u9000\u56de\u975e\u5b9a\u5411\u6ce8\u5165)\u3002 */
internal fun ShellService.topTaskUid(displayId: Int): Int? = try {
    val task = tasksOn(displayId).firstOrNull() ?: return null
    val top = TASK_INFO.getField("topActivity").get(task) as? ComponentName
    val packageName = top?.packageName ?: return null
    val userId = TASK_INFO.getField("userId").getInt(task)
    resolveTargetUid(Build.VERSION.SDK_INT, packageName, userId) { pkg, user ->
        val pm = context.packageManager
        pm.javaClass.getMethod("getPackageUidAsUser", String::class.java, Int::class.java, Int::class.java)
            .invoke(pm, pkg, 0, user) as Int
    }
} catch (t: Throwable) {
    Log.w(TAG, "resolve top task uid on display $displayId failed", t)
    null
}
