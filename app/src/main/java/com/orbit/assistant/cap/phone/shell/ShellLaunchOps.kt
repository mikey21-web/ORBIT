package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Bundle
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import com.orbit.assistant.core.screen.uistate.AppCopies
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TAG
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.PER_USER_RANGE
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.START_OK
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.START_IN_USE_ON_MAIN
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.START_NOT_FOUND
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.START_ERROR
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.START_OK_COLD_IGNORED
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.START_INVALID_LINK
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.START_IN_USE_BY_OTHER
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.PROFILE_API_VISIBILITY_HIDDEN
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TASK_INFO
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.USER_CURRENT
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.sameCopy

// \u52a9\u624b\u670d\u52a1:\u542f\u52a8\u5e94\u7528\u3001\u5206\u8eab\u4e0e\u591a\u7528\u6237\u3001\u81ea\u5bb6\u9875\u9762
/**
 * \u5728 [userId] \u90a3\u4efd\u7528\u6237\u91cc\u542f\u52a8 [packageName](\u89c1 [startApp]);\u5360\u7528\u53ea\u770b\u8fd9\u4e00\u4efd(\u5305\u540d + \u7528\u6237)\u3002
 * [userId] \u662f Orbit \u81ea\u5df1\u7684\u7528\u6237\u65f6\u6309\u539f\u6765\u7684\u65b9\u5f0f\u542f\u52a8(USER_CURRENT\u3001\u5305\u7ba1\u7406\u5668\u7ed9\u7684\u5165\u53e3);\u522b\u7684\u7528\u6237\u5148\u5728\u90a3\u4efd\u7528\u6237\u91cc\u67e5\u542f\u52a8\u5165\u53e3,
 * \u518d\u4ee5\u90a3\u4efd\u7528\u6237\u542f\u52a8,\u63a5\u53e3\u4e0d\u53ef\u7528\u65f6\u9000\u56de `am start --user`\u3002
 */
internal fun ShellService.start(displayId: Int, packageName: String, userId: Int): Int = synchronized(launchLock) {
    if (!ownDisplay(displayId)) return START_ERROR
    try {
        if (inUseOnMainScreen(packageName, userId)) return START_IN_USE_ON_MAIN
        if (onOtherOwnDisplay(listOf(packageName), displayId, userId)) return START_IN_USE_BY_OTHER
    } catch (t: Throwable) {
        // \u770b\u4e0d\u6e05\u4e3b\u5c4f\u72b6\u6001\u65f6\u5b81\u53ef\u4e0d\u542f\u52a8,\u4e5f\u4e0d\u5192\u9669\u6253\u6270\u7528\u6237
        Log.e(TAG, "cannot inspect main-screen tasks", t)
        return START_ERROR
    }
    // \u4e0a\u6b21\u4efb\u52a1\u7559\u4e0b\u7684\u90a3\u4e2a\u4efb\u52a1\u8fd8\u5728\u4e3b\u5c4f\u540e\u9762:\u6574\u4e2a\u632a\u56de\u6765,\u63a5\u7740\u90a3\u4e00\u9875\u505a,\u4e0d\u53e6\u5f00\u4e00\u4e2a\u4ece\u5934\u6765
    if (resumeKept(displayId, packageName, userId)) return START_OK
    val intent = launchIntent(packageName, userId) ?: return START_NOT_FOUND
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
    // \u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684\u5148\u8d70\u684c\u9762\u6253\u5f00\u56fe\u6807\u7684\u90a3\u6761\u8def:\u6709\u7684\u7cfb\u7edf\u5bf9\u7a0b\u5e8f\u542f\u52a8\u7684\u53e6\u4e00\u4efd\u5148\u5f39\u300c\u7528\u54ea\u4e00\u4e2a\u6253\u5f00\u300d,\u684c\u9762\u8fd9\u6761\u8def\u4e0d\u5f39
    val component = intent.component
    if (userId != myUser && component != null && startAsLauncher(component, userId, options)) return START_OK
    val ok = try {
        val start = taskManager.javaClass.methods.first { it.name == "startActivityAsUser" && it.parameterTypes.size == 12 }
        // (caller, callingPackage, callingFeatureId, intent, resolvedType, resultTo, resultWho,
        //  requestCode, flags, profilerInfo, options, userId)
        val result = start.invoke(
            taskManager, null, ShellContext.SHELL_PACKAGE, null, intent, null, null, null,
            0, 0, null, options, if (userId == myUser) USER_CURRENT else userId,
        ) as Int
        if (result < 0) Log.w(TAG, "startActivityAsUser($packageName, user $userId) -> $result")
        result >= 0
    } catch (t: Throwable) {
        Log.w(TAG, "startActivityAsUser unavailable, falling back to am start", t)
        val component = intent.component?.flattenToShortString() ?: return START_NOT_FOUND
        val user = if (userId == myUser) emptyArray() else arrayOf("--user", "$userId")
        exec("am", "start", *user, "--display", "$displayId", "-n", component) == 0
    }
    if (ok) START_OK else START_ERROR
}

/**
 * \u50cf\u684c\u9762\u90a3\u6837\u6253\u5f00\u53e6\u4e00\u4efd\u7528\u6237 [userId] \u91cc\u7684\u542f\u52a8\u9875 [component]:ILauncherApps.startActivityAsUser(LauncherApps.startMainActivity
 * \u80cc\u540e\u7684\u63a5\u53e3),\u5e26\u540c\u6837\u7684 [options](\u542f\u52a8\u5230 Orbit \u7684\u5c4f)\u3002\u7cfb\u7edf\u90a3\u8fb9\u6309\u8c03\u7528\u65b9\u67e5\u80fd\u4e0d\u80fd\u78b0\u90a3\u4efd\u7528\u6237:shell \u6709\u8de8\u7528\u6237\u7684\u6743\u9650,
 * \u5305\u540d\u4e5f\u5bf9\u5f97\u4e0a\u81ea\u5df1\u7684 uid\u3002\u63a5\u53e3\u4e0d\u5728\u3001\u6216\u88ab\u62d2(\u629b\u9519)\u8fd4\u56de false,\u8c03\u7528\u65b9\u6539\u8d70 startActivityAsUser\u3002
 */
internal fun ShellService.startAsLauncher(component: ComponentName, userId: Int, options: Bundle): Boolean = try {
    val la = launcherApps ?: throw IllegalStateException("no launcherapps service")
    val user = UserHandle.getUserHandleForUid(userId * PER_USER_RANGE)
    // \u5b89\u5353 11 \u8d77:(caller, callingPackage, callingFeatureId, component, sourceBounds, opts, user);\u66f4\u65e9\u6ca1\u6709 callingFeatureId
    val m = la.javaClass.methods.first { it.name == "startActivityAsUser" && it.parameterTypes.size in 6..7 && ComponentName::class.java in it.parameterTypes }
    val args: Array<Any?> = if (m.parameterTypes.size == 7) arrayOf(null, ShellContext.SHELL_PACKAGE, null, component, null, options, user)
    else arrayOf(null, ShellContext.SHELL_PACKAGE, component, null, options, user)
    m.invoke(la, *args)
    true
} catch (t: Throwable) {
    Log.w(TAG, "launcher-style start of ${component.flattenToShortString()} in user $userId failed", t)
    false
}

/**
 * \u6253\u5f00 [packageName] \u7528\u7684 intent:Orbit \u81ea\u5df1\u7684\u7528\u6237\u91cc\u5c31\u662f\u5305\u7ba1\u7406\u5668\u7ed9\u7684\u5165\u53e3;\u522b\u7684\u7528\u6237\u91cc\u67e5\u90a3\u4efd\u7528\u6237\u7684\u542f\u52a8\u9875
 * (\u9690\u85cf\u63a5\u53e3 queryIntentActivitiesAsUser,\u4e0d\u884c\u6539\u95ee `cmd package query-activities --user`)\u3002\u67e5\u4e0d\u5230\u4e3a null\u3002
 */
@SuppressLint("PrivateApi")
internal fun ShellService.launchIntent(packageName: String, userId: Int): Intent? {
    if (userId == myUser) return context.packageManager.getLaunchIntentForPackage(packageName)
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
    val found = try {
        val pm = context.packageManager
        val m = pm.javaClass.getMethod("queryIntentActivitiesAsUser", Intent::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        (m.invoke(pm, query, 0, userId) as List<*>).filterIsInstance<ResolveInfo>().map { it.activityInfo.packageName to it.activityInfo.name }
    } catch (t: Throwable) {
        Log.w(TAG, "queryIntentActivitiesAsUser failed, asking the package service", t)
        val args = ActivityQuery.args(Intent.ACTION_MAIN, category = Intent.CATEGORY_LAUNCHER, packageName = packageName, user = "$userId")
        sh(*args.toTypedArray()).takeIf { it.first == 0 }?.second?.let(ActivityQuery::parse)
    }
    val (pkg, cls) = found?.firstOrNull { it.first == packageName } ?: return null
    return Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName(pkg, cls))
}

/** \u8fd9\u4e9b\u5305\u91cc\u6709\u5728 Orbit \u53e6\u4e00\u5757\u5c4f(\u4e0d\u662f [displayId])\u4e0a\u7684\u4efb\u52a1:\u90a3\u662f\u522b\u7684\u4efb\u52a1\u6b63\u5728\u7528\u7684 App\u3002[userId] \u4e0d\u4e3a\u7a7a\u65f6\u53ea\u770b\u90a3\u4efd\u7528\u6237\u91cc\u7684\u3002 */
internal fun ShellService.onOtherOwnDisplay(packages: Collection<String>, displayId: Int, userId: Int? = null): Boolean {
    val others = synchronized(displays) { displays.keys.toSet() } - displayId
    if (others.isEmpty()) return false
    val displayField = TASK_INFO.getField("displayId")
    return allTasks().any { t -> displayField.getInt(t) in others && packages.any { isCopy(t, it, userId) } }
}

/** \u4efb\u52a1\u662f [packageName] \u5728 [userId] \u90a3\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd(\u89c4\u5219\u89c1 [sameCopy])\u3002 */
internal fun ShellService.isCopy(task: Any, packageName: String, userId: Int?): Boolean =
    sameCopy(packagesOf(task), runCatching { TASK_INFO.getField("userId").getInt(task) }.getOrNull(), packageName, userId)

/** [restartApp] \u4f5c\u7528\u5728 [userId] \u90a3\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd:\u53ea\u770b\u8fd9\u4e00\u4efd\u7684\u4efb\u52a1\u3001\u53ea\u7ed3\u675f\u8fd9\u4efd\u7528\u6237\u91cc\u7684\u8fdb\u7a0b,\u88c5\u5728\u522b\u7684\u7528\u6237\u91cc\u7684\u53e6\u4e00\u4efd\u4e0d\u52a8\u3002 */
internal fun ShellService.restart(displayId: Int, packageName: String, userId: Int): Int = synchronized(launchLock) {
    // \u4e0d\u662f\u81ea\u5df1\u5efa\u7684\u5c4f(\u542b\u4e3b\u5c4f)\u4e00\u5f8b\u4e0d\u52a8,\u66f4\u4e0d\u80fd\u5148\u7ed3\u675f\u8fdb\u7a0b
    if (!ownDisplay(displayId)) return START_ERROR
    val decision = try {
        // \u522b\u7684\u4efb\u52a1\u6b63\u5728 Orbit \u53e6\u4e00\u5757\u5c4f\u4e0a\u7528\u5b83:\u7edd\u4e0d\u7ed3\u675f\u5b83\u7684\u8fdb\u7a0b
        if (onOtherOwnDisplay(listOf(packageName), displayId, userId)) return START_IN_USE_BY_OTHER
        // \u8981\u4ece\u5934\u5f00:\u4e0a\u6b21\u4efb\u52a1\u7559\u5728\u4e3b\u5c4f\u540e\u9762\u7684\u90a3\u4efd\u662f Orbit \u81ea\u5df1\u7559\u4e0b\u7684,\u5148\u5173\u6389,\u4e0d\u7b97\u7528\u6237\u7684\u72b6\u6001
        dropKept(packageName, userId)
        val displayField = TASK_INFO.getField("displayId")
        val taskDisplays = allTasks().filter { isCopy(it, packageName, userId) }.map { displayField.getInt(it) }
        ColdStart.decide(taskDisplays, displayId, inUseOnMainScreen(packageName, userId))
    } catch (t: Throwable) {
        Log.e(TAG, "cannot inspect tasks", t)
        return START_ERROR
    }
    if (launchIntent(packageName, userId) == null) return START_NOT_FOUND
    when (decision) {
        ColdStart.IN_USE -> START_IN_USE_ON_MAIN
        ColdStart.WARM -> start(displayId, packageName, userId).let { if (it == START_OK) START_OK_COLD_IGNORED else it }
        ColdStart.RESTART -> {
            val user = if (userId == myUser) "current" else "$userId"
            if (exec("am", "force-stop", "--user", user, packageName) != 0) return START_ERROR
            start(displayId, packageName, userId)
        }
    }
}

/**
 * \u8fd9\u53f0\u624b\u673a\u7684\u7528\u6237,\u6309\u5b89\u5353\u539f\u7248\u7684 UserInfo / UserProperties \u8bfb(\u9690\u85cf\u63a5\u53e3\u53cd\u5c04):\u6807\u8bb0\u3001\u7c7b\u578b\u3001\u8d44\u6599\u7ec4\u3001\u662f\u5426\u5728\u8fd0\u884c\u3001\u5b89\u9759\u6a21\u5f0f\u3001
 * \u662f\u5426\u548c\u5f53\u524d\u7528\u6237\u5171\u7528\u5a92\u4f53\u3001\u662f\u5426\u5bf9\u522b\u7684 App \u9690\u85cf\u3002\u8bfb\u4e0d\u5230\u7528\u6237\u5217\u8868\u4e3a null;\u5355\u9879\u8bfb\u4e0d\u5230\u7684\u7559\u7a7a(\u6309\u4e0d\u6ee1\u8db3\u7b97,\u89c1 [AppCopies])\u3002
 */
@SuppressLint("PrivateApi")
internal fun ShellService.users(): List<AppCopies.User>? {
    val um = runCatching { context.getSystemService(UserManager::class.java) }.getOrNull()
        ?: UserManager::class.java.getMethod("get", Context::class.java).invoke(null, context) as UserManager
    val list = (runCatching { um.javaClass.getMethod("getAliveUsers").invoke(um) }.getOrNull()
        ?: runCatching { um.javaClass.getMethod("getUsers").invoke(um) }.getOrNull()) as? List<*> ?: return null
    val info = Class.forName("android.content.pm.UserInfo")
    // \u7cfb\u7edf\u81ea\u5df1\u7ed9\u6807\u8bb0\u8d77\u7684\u540d\u5b57(dumpsys user \u7528\u7684\u540c\u4e00\u4e2a UserInfo.flagsToString,\u542b\u7cfb\u7edf\u81ea\u5b9a\u4e49\u7684\u6807\u8bb0);\u53cd\u5c04\u4e0d\u884c\u65f6\u8bfb dumpsys user
    val flagsToString = runCatching { info.getMethod("flagsToString", Int::class.javaPrimitiveType) }.getOrNull()
    val dumped by lazy { sh("dumpsys", "user").takeIf { it.first == 0 }?.second?.let(AppCopies::parseDumpsys).orEmpty() }
    return list.filterNotNull().map { u ->
        val id = info.getField("id").getInt(u)
        val flags = info.getField("flags").getInt(u)
        val handle = UserHandle.getUserHandleForUid(id * PER_USER_RANGE)
        val props = runCatching { um.javaClass.getMethod("getUserProperties", UserHandle::class.java).invoke(um, handle) }.getOrNull()
        fun prop(name: String): Any? = props?.let { p -> runCatching { p.javaClass.getMethod(name).invoke(p) }.getOrNull() }
        val names = flagsToString?.let { m -> runCatching { (m.invoke(null, flags) as? String)?.let(::flagNames) }.getOrNull() }
            ?: dumped[id]?.flagNames
        val group = runCatching { info.getField("profileGroupId").getInt(u) }.getOrDefault(AppCopies.NO_PROFILE_GROUP)
        val running = runCatching { um.isUserRunning(handle) }.getOrDefault(false)
        AppCopies.User(
            id = id,
            flags = flags,
            type = runCatching { info.getField("userType").get(u) as? String }.getOrNull(),
            profileGroupId = group,
            running = running,
            unlocked = running && runCatching { um.isUserUnlocked(handle) }.getOrDefault(false),
            quiet = runCatching { um.isQuietModeEnabled(handle) }.getOrDefault(false),
            mediaShared = prop("isMediaSharedWithParent") as? Boolean,
            hidden = (prop("getProfileApiVisibility") as? Int)?.let { it == PROFILE_API_VISIBILITY_HIDDEN },
            flagNames = names,
            // dumpsys \u91cc\u7684 parentId \u5c31\u662f\u8d44\u6599\u7ec4(\u4e0d\u662f\u81ea\u5df1\u3001\u4e5f\u4e0d\u662f\u300c\u4e0d\u5728\u7ec4\u91cc\u300d\u65f6\u624d\u5199);\u8bfb\u5230\u4e86\u4e00\u5e76\u5e26\u4e0a
            parentId = group.takeIf { it != id && it != AppCopies.NO_PROFILE_GROUP } ?: if (flagsToString == null) dumped[id]?.parentId else null,
        )
    }
}

/** flagsToString \u7684\u7ed3\u679c(\u5982 "CLONED_PROFILE|FULL|INITIALIZED",\u6709\u7684\u7248\u672c\u5e26\u82b1\u62ec\u53f7)\u62c6\u6210\u540d\u5b57\u3002 */
internal fun ShellService.flagNames(s: String): List<String> = s.trim('{', '}', ' ').split('|', ' ', ',').map(String::trim).filter(String::isNotEmpty)

/**
 * \u4ee5 shell \u8eab\u4efd\u628a Orbit \u7684\u517c\u5bb9\u6027\u81ea\u68c0\u9875([SystemIntents.OWN_PAGE_CLASS])\u5f00\u5230\u8fd9\u5757\u5c4f,\u548c [startApp] \u540c\u4e00\u6761\u8def
 * (startActivityAsUser \u5e26 setLaunchDisplayId,\u4e0d\u884c\u9000\u56de `am start --display`)\u3002\u90a3\u4e00\u9875\u53ea\u5bf9\u6301\u6709 INTERACT_ACROSS_USERS_FULL \u7684
 * \u8c03\u7528\u65b9\u5f00\u653e(shell \u6709,\u666e\u901a App \u6ca1\u6709);shell \u542f\u52a8\u4e0d\u53d7\u540e\u53f0\u542f\u52a8\u9875\u9762\u7684\u9650\u5236\u3002\u5305\u540d\u5fc5\u987b\u662f Orbit \u81ea\u5df1\u7684,\u522b\u7684\u7ec4\u4ef6\u4e00\u5f8b\u4e0d\u5f00\u3002
 */
internal fun ShellService.startOwnPage(displayId: Int, intent: Intent): Int {
    val component = intent.component ?: return START_INVALID_LINK
    val mine = runCatching { context.packageManager.getPackagesForUid(allowedUid)?.toList() }.getOrNull().orEmpty()
    // \u53ea\u6709 Orbit \u8c03\u5f97\u5230\u8fd9\u4e2a\u670d\u52a1;\u5305\u540d\u518d\u6838\u4e00\u6b21(\u67e5\u4e0d\u5230 Orbit \u7684\u5305\u540d\u65f6\u53ea\u8ba4\u7c7b\u540d)
    if (component.className != SystemIntents.OWN_PAGE_CLASS || (mine.isNotEmpty() && component.packageName !in mine)) return START_INVALID_LINK
    // \u6bcf\u6b21\u90fd\u4ece\u5934\u5f00\u4e00\u9875:\u65e7\u7684\u90a3\u4e00\u9875\u8fde\u540c\u5b83\u7684\u4efb\u52a1\u6e05\u6389,\u65b0\u7684\u4e00\u5b9a\u5728 Orbit \u5c4f\u7684\u6700\u4e0a\u9762
    val page = Intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
    val ok = try {
        val start = taskManager.javaClass.methods.first { it.name == "startActivityAsUser" && it.parameterTypes.size == 12 }
        val result = start.invoke(
            taskManager, null, ShellContext.SHELL_PACKAGE, null, page, null, null, null,
            0, 0, null, options, USER_CURRENT,
        ) as Int
        if (result < 0) Log.w(TAG, "startActivityAsUser(own page) -> $result")
        result >= 0
    } catch (t: Throwable) {
        Log.w(TAG, "startActivityAsUser unavailable, falling back to am start", t)
        exec("am", "start", "--display", "$displayId", "--activity-clear-task", "-n", component.flattenToShortString()) == 0
    }
    return if (ok) START_OK else START_ERROR
}

/**
 * \u80fd\u63a5 [intent] \u7684\u9875\u9762,(\u5305\u540d, \u5b8c\u6574\u7c7b\u540d)\u3002\u7cfb\u7edf\u63a5\u53e3\u5728\u8fd9\u4e00\u4fa7\u67e5\u4e0d\u4e86\u65f6\u6539\u95ee\u7cfb\u7edf\u670d\u52a1(\u89c1 [ActivityQuery]);\u90fd\u4e0d\u884c\u65f6\u4e3a null\u3002
 * [type] \u662f intent \u7684\u6570\u636e\u7c7b\u578b(\u547d\u4ee4\u91cc\u8981\u5355\u72ec\u7ed9)\u3002
 */
internal fun ShellService.activitiesFor(intent: Intent, type: String?): List<Pair<String, String>>? = try {
    context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName to it.activityInfo.name }
} catch (t: Throwable) {
    Log.w(TAG, "queryIntentActivities failed, asking the package service", t)
    val args = ActivityQuery.args(intent.action!!, type, intent.dataString, intent.categories?.firstOrNull(), intent.`package`)
    sh(*args.toTypedArray()).takeIf { it.first == 0 }?.second?.let(ActivityQuery::parse)
        .also { if (it == null) Log.e(TAG, "cannot resolve ${intent.action}") }
}

internal fun ShellService.packagesOf(task: Any): List<String> = listOf("baseActivity", "topActivity").mapNotNull {
    (TASK_INFO.getField(it).get(task) as? ComponentName)?.packageName
}
