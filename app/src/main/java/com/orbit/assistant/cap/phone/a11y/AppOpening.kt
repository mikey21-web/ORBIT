package com.orbit.assistant.cap.phone.a11y

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.AppWait
import com.orbit.assistant.core.screen.uistate.LaunchChooser
import com.orbit.assistant.cap.phone.shell.ShellService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * \u6253\u5f00 App / \u5206\u4eab / \u94fe\u63a5:\u542f\u52a8\u5230\u865a\u62df\u5c4f,\u7b49\u5b83\u5230\u524d\u53f0,\u8ba4\u7cfb\u7edf\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u7684\u9009\u62e9\u6846\u3002
 * \u5171\u4eab [AndroidScreen] \u7684\u5b57\u6bb5\u4e0e\u65b9\u6cd5\u7ecf [screen] \u540e\u5411\u5f15\u7528\u8bbf\u95ee\u3002
 */
internal class AppOpening(private val screen: AndroidScreen) {

    suspend fun openApp(packageName: String, cold: Boolean): ActionResult = open(packageName, null, cold)

    /**
     * \u6253\u5f00\u88c5\u5728\u53e6\u4e00\u4efd\u7528\u6237 [userId] \u91cc\u7684\u90a3\u4efd(\u8c03\u7528\u65b9\u5148\u6309 [appCopies] \u6838\u5bf9\u8fc7):\u5185\u7f6e\u52a9\u624b\u542f\u52a8\u524d\u518d\u6309\u540c\u4e00\u89c4\u5219\u6838\u4e00\u6b21\u90a3\u4efd\u7528\u6237\u80fd\u4e0d\u80fd\u7528,
     * \u4e0d\u80fd\u7528\u4e3a copy_not_found;\u5360\u7528\u3001\u51b7\u542f\u52a8\u90fd\u53ea\u770b\u8fd9\u4e00\u4efd\u3002[userId] \u5c31\u662f Orbit \u81ea\u5df1\u7684\u7528\u6237\u65f6\u7b49\u4e8e [openApp]\u3002
     */
    suspend fun openAppCopy(packageName: String, userId: Int, cold: Boolean): ActionResult =
        open(packageName, userId.takeIf { it != AndroidScreen.myUser }, cold)

    /**
     * \u7b49\u522b\u7684\u4efb\u52a1\u653e\u5f00 [packageName](\u6a21\u578b\u6253\u5f00\u5b83\u65f6\u8981\u4e86\u7b49):\u653e\u5f00\u6307\u522b\u7684\u5c4f\u4e0a\u5df2\u7ecf\u6ca1\u6709\u5b83\u3001\u5360\u7528\u767b\u8bb0\u91cc\u4e5f\u6ca1\u6709\u522b\u7684\u4efb\u52a1\u5360\u7740\u3002
     * \u53ea\u5728\u5e76\u884c\u4efb\u52a1\u65f6\u6709\u610f\u4e49,\u5426\u5219\u6ca1\u6709\u522b\u7684\u4efb\u52a1\u548c\u5b83\u4e89\u3002
     */
    suspend fun awaitAppFree(packageName: String, userId: Int?, timeoutMs: Long): AppWait {
        if (!screen.checkOtherTasks) return AppWait.Unsupported
        val user = userId?.takeIf { it != AndroidScreen.myUser }
        return screen.awaitApp(packageName, user, timeoutMs) {
            withContext(Dispatchers.IO) { !onOtherDisplay(packageName, user) && screen.appFree(packageName, user) }
        }
    }

    /** \u8fd9\u4e2a\u5305([user] \u90a3\u4efd)\u6b64\u523b\u5f00\u5728 Orbit \u7684\u53e6\u4e00\u5757\u5c4f\u4e0a(\u522b\u7684\u4efb\u52a1\u624b\u91cc)\u3002 */
    internal fun onOtherDisplay(packageName: String, user: Int?): Boolean {
        val other = runCatching { if (user == null) screen.shell.displayOfPackage(packageName) else screen.shell.displayOfPackageInUser(packageName, user) }.getOrDefault(-1)
        return other >= 0 && other != screen.display.current?.displayId
    }

    /** [openApp] / [openAppCopy] \u7684\u5171\u540c\u90e8\u5206;[user] \u4e3a\u7a7a\u662f\u672c\u6765\u90a3\u4efd\u3002 */
    internal suspend fun open(packageName: String, user: Int?, cold: Boolean): ActionResult = withContext(Dispatchers.IO) {
        // \u540c\u4e00\u4e2a App \u4e0d\u80fd\u540c\u65f6\u5728\u4e24\u5757\u5c4f\u4e0a:\u7cfb\u7edf\u4f1a\u628a\u6574\u4e2a\u4efb\u52a1\u632a\u8fc7\u6765,\u7b49\u4e8e\u4ece\u53e6\u4e00\u4e2a\u4efb\u52a1\u624b\u91cc\u62a2\u8d70\u5b83\u3002\u88c5\u4e86\u4e24\u4efd\u7684,\u4e24\u4efd\u5404\u7b97\u5404\u7684
        if (screen.checkOtherTasks) {
            if (onOtherDisplay(packageName, user)) return@withContext AndroidScreen.IN_USE_BY_OTHER
            if (!(if (user == null) screen.reserve(packageName) else screen.reserveCopy(packageName, user))) return@withContext AndroidScreen.IN_USE_BY_OTHER
        }
        // \u6253\u5f00\u524d\u6700\u4e0a\u9762\u7684\u7a97\u53e3:\u4e4b\u540e\u5192\u51fa\u6765\u7684\u624d\u53ef\u80fd\u662f\u8fd9\u6b21\u6253\u5f00\u5f15\u8d77\u7684\u9009\u62e9\u6846(\u4e0a\u6b21\u6ca1\u9009\u3001\u53c8\u6253\u5f00\u4e00\u6b21\u65f6\u8fd8\u662f\u540c\u4e00\u4e2a\u9009\u62e9\u6846)
        val before = if (screen.hasDisplay) screen.topWindowPackage().takeIf { it != screen.chooserPackage } else null
        val id = screen.display.get().displayId
        // \u753b\u9762\u65b0\u9c9c\u5ea6\u4ece\u8fd9\u6b21\u542f\u52a8\u5f00\u59cb\u7b97:\u4e4b\u540e\u7684\u622a\u56fe\u3001\u8ba4\u5b57\u53ea\u8ba4\u8fd9\u4e4b\u540e\u5230\u7684\u5e27(\u89c1 FrameFreshness)
        val startedAt = System.nanoTime()
        screen.beforeOpen(packageName, user)
        fun launch() = when {
            user != null -> screen.shell.startAppInUser(id, packageName, user, cold)
            cold -> screen.shell.restartApp(id, packageName)
            else -> screen.shell.startApp(id, packageName)
        }
        var code = launch()
        val retryUntil = SystemClock.uptimeMillis() + AndroidScreen.IN_USE_RETRY_MS
        while (code == ShellService.START_IN_USE_ON_MAIN && SystemClock.uptimeMillis() < retryUntil) {
            delay(AndroidScreen.IN_USE_POLL_MS)
            code = launch()
        }
        if (code != ShellService.START_OK && code != ShellService.START_OK_COLD_IGNORED) screen.notOpened(packageName, user)
        when (code) {
            ShellService.START_OK, ShellService.START_OK_COLD_IGNORED -> Unit
            ShellService.START_IN_USE_ON_MAIN -> return@withContext ActionResult.Failed("app_in_use_by_user")
            ShellService.START_IN_USE_BY_OTHER -> return@withContext AndroidScreen.IN_USE_BY_OTHER
            ShellService.START_NOT_FOUND -> return@withContext ActionResult.Failed("app_not_found")
            ShellService.START_USER_NOT_ALLOWED -> return@withContext ActionResult.Failed(AndroidScreen.COPY_NOT_FOUND)
            else -> return@withContext ActionResult.Failed("launch_failed")
        }
        // \u540c\u4e00\u4e2a App \u53ea\u662f\u56de\u5230\u5df2\u6709\u9759\u6001\u9875\u65f6\u53ef\u80fd\u4e0d\u4f1a\u6765\u65b0\u5e27,\u65e7\u5e27\u4ecd\u5c31\u662f\u5f53\u524d\u753b\u9762;\u51b7\u542f\u52a8\u3001\u53e6\u4e00\u4efd\u7528\u6237\u6216\u6362 App \u5fc5\u987b\u7b49\u65b0\u5e27\u3002
        val needsNewFrame = cold || user != null || before != packageName
        awaitOpened(packageName, before, hint = if (code == ShellService.START_OK_COLD_IGNORED) AndroidScreen.HINT_COLD_IGNORED else null, user = user,
            launchedAt = if (needsNewFrame) startedAt else 0L)
    }

    /**
     * \u628a\u6587\u5b57\u5206\u4eab\u7ed9 [packageName]:\u548c [openApp] \u4e00\u6837\u7b2c\u4e00\u6b21\u7528\u65f6\u624d\u5efa\u5c4f\u3001\u7528\u6237\u6b63\u5728\u4e3b\u5c4f\u7528\u5b83\u65f6\u4e0d\u6253\u5f00,\u6253\u5f00\u540e\u540c\u6837\u7b49\u5b83\u5230\u524d\u53f0\u3001
     * \u8ba4\u7cfb\u7edf\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u3002\u8fd9\u4e2a App \u4e0d\u6536\u6587\u5b57\u5206\u4eab\u4e3a cannot_share\u3002\u53ea\u6253\u5f00\u5206\u4eab\u9875,\u53d1\u4e0d\u53d1\u7531\u6a21\u578b\u5728\u90a3\u4e00\u9875\u4e0a\u70b9\u3002
     */
    suspend fun shareText(packageName: String, text: String): ActionResult = withContext(Dispatchers.IO) {
        if (screen.checkOtherTasks) {
            val other = runCatching { screen.shell.displayOfPackage(packageName) }.getOrDefault(-1)
            if (other >= 0 && other != screen.display.current?.displayId) return@withContext AndroidScreen.IN_USE_BY_OTHER
            if (!screen.reserve(packageName)) return@withContext AndroidScreen.IN_USE_BY_OTHER
        }
        val before = if (screen.hasDisplay) screen.topWindowPackage().takeIf { it != screen.chooserPackage } else null
        val id = screen.display.get().displayId
        val startedAt = System.nanoTime()
        screen.beforeOpen(packageName, null)
        val code = runCatching { screen.shell.startShare(id, packageName, text) }.getOrDefault(ShellService.START_ERROR)
        if (code != ShellService.START_OK) screen.notOpened(packageName, null)
        when (code) {
            ShellService.START_OK -> Unit
            ShellService.START_IN_USE_ON_MAIN -> return@withContext ActionResult.Failed("app_in_use_by_user")
            ShellService.START_IN_USE_BY_OTHER -> return@withContext AndroidScreen.IN_USE_BY_OTHER
            ShellService.START_UNRESOLVED -> return@withContext ActionResult.Failed("cannot_share")
            else -> return@withContext ActionResult.Failed("launch_failed")
        }
        awaitOpened(packageName, before, hint = null, sharing = true, launchedAt = startedAt)
    }

    val canShareAudio: Boolean get() = screen.shareAudioFile != null
    val canShareImage: Boolean get() = screen.shareImageFile != null
    val canShareVideo: Boolean get() = screen.shareVideoFile != null

    /** \u548c [shareText] \u76f8\u540c\u7684\u6253\u5f00/\u5360\u7528/\u7b49\u5f85\u6d41\u7a0b;\u97f3\u9891\u5148\u7531 [screen.shareAudioFile] \u53d8\u6210 content URI\u3002\u53ea\u6253\u5f00\u5206\u4eab\u9875,\u4e0d\u53d1\u51fa\u3002 */
    suspend fun shareAudio(packageName: String, path: String, text: String?): ActionResult = withContext(Dispatchers.IO) {
        val share = screen.shareAudioFile?.invoke(path) ?: return@withContext ActionResult.Failed("unsupported")
        if (screen.checkOtherTasks) {
            val other = runCatching { screen.shell.displayOfPackage(packageName) }.getOrDefault(-1)
            if (other >= 0 && other != screen.display.current?.displayId) return@withContext AndroidScreen.IN_USE_BY_OTHER
            if (!screen.reserve(packageName)) return@withContext AndroidScreen.IN_USE_BY_OTHER
        }
        val before = if (screen.hasDisplay) screen.topWindowPackage().takeIf { it != screen.chooserPackage } else null
        val id = screen.display.get().displayId
        val startedAt = System.nanoTime()
        screen.beforeOpen(packageName, null)
        val code = runCatching { screen.shell.startShareFile(id, packageName, share.uri.toString(), share.mime, text.orEmpty()) }
            .getOrDefault(ShellService.START_ERROR)
        if (code != ShellService.START_OK) screen.notOpened(packageName, null)
        when (code) {
            ShellService.START_OK -> Unit
            ShellService.START_IN_USE_ON_MAIN -> return@withContext ActionResult.Failed("app_in_use_by_user")
            ShellService.START_IN_USE_BY_OTHER -> return@withContext AndroidScreen.IN_USE_BY_OTHER
            ShellService.START_UNRESOLVED -> return@withContext ActionResult.Failed("cannot_share")
            else -> return@withContext ActionResult.Failed("launch_failed")
        }
        awaitOpened(packageName, before, hint = null, sharing = true, launchedAt = startedAt)
    }

    /** \u548c [shareAudio] \u76f8\u540c,\u53ea\u662f\u628a\u56fe\u7247\u4ea4\u7ed9\u76ee\u6807 App\u3002 */
    suspend fun shareImage(packageName: String, path: String, text: String?): ActionResult = withContext(Dispatchers.IO) {
        val share = screen.shareImageFile?.invoke(path) ?: return@withContext ActionResult.Failed("unsupported")
        if (screen.checkOtherTasks) {
            val other = runCatching { screen.shell.displayOfPackage(packageName) }.getOrDefault(-1)
            if (other >= 0 && other != screen.display.current?.displayId) return@withContext AndroidScreen.IN_USE_BY_OTHER
            if (!screen.reserve(packageName)) return@withContext AndroidScreen.IN_USE_BY_OTHER
        }
        val before = if (screen.hasDisplay) screen.topWindowPackage().takeIf { it != screen.chooserPackage } else null
        val id = screen.display.get().displayId
        val startedAt = System.nanoTime()
        screen.beforeOpen(packageName, null)
        val code = runCatching { screen.shell.startShareFile(id, packageName, share.uri.toString(), share.mime, text.orEmpty()) }
            .getOrDefault(ShellService.START_ERROR)
        if (code != ShellService.START_OK) screen.notOpened(packageName, null)
        when (code) {
            ShellService.START_OK -> Unit
            ShellService.START_IN_USE_ON_MAIN -> return@withContext ActionResult.Failed("app_in_use_by_user")
            ShellService.START_IN_USE_BY_OTHER -> return@withContext AndroidScreen.IN_USE_BY_OTHER
            ShellService.START_UNRESOLVED -> return@withContext ActionResult.Failed("cannot_share")
            else -> return@withContext ActionResult.Failed("launch_failed")
        }
        awaitOpened(packageName, before, hint = null, sharing = true, launchedAt = startedAt)
    }

    /** \u548c [shareAudio] \u76f8\u540c,\u53ea\u662f\u628a\u89c6\u9891\u4ea4\u7ed9\u76ee\u6807 App\u3002 */
    suspend fun shareVideo(packageName: String, path: String, text: String?): ActionResult = withContext(Dispatchers.IO) {
        val share = screen.shareVideoFile?.invoke(path) ?: return@withContext ActionResult.Failed("unsupported")
        if (screen.checkOtherTasks) {
            val other = runCatching { screen.shell.displayOfPackage(packageName) }.getOrDefault(-1)
            if (other >= 0 && other != screen.display.current?.displayId) return@withContext AndroidScreen.IN_USE_BY_OTHER
            if (!screen.reserve(packageName)) return@withContext AndroidScreen.IN_USE_BY_OTHER
        }
        val before = if (screen.hasDisplay) screen.topWindowPackage().takeIf { it != screen.chooserPackage } else null
        val id = screen.display.get().displayId
        val startedAt = System.nanoTime()
        screen.beforeOpen(packageName, null)
        val code = runCatching { screen.shell.startShareFile(id, packageName, share.uri.toString(), share.mime, text.orEmpty()) }
            .getOrDefault(ShellService.START_ERROR)
        if (code != ShellService.START_OK) screen.notOpened(packageName, null)
        when (code) {
            ShellService.START_OK -> Unit
            ShellService.START_IN_USE_ON_MAIN -> return@withContext ActionResult.Failed("app_in_use_by_user")
            ShellService.START_IN_USE_BY_OTHER -> return@withContext AndroidScreen.IN_USE_BY_OTHER
            ShellService.START_UNRESOLVED -> return@withContext ActionResult.Failed("cannot_share")
            else -> return@withContext ActionResult.Failed("launch_failed")
        }
        awaitOpened(packageName, before, hint = null, sharing = true, launchedAt = startedAt)
    }

    /**
     * \u5728 Orbit \u7684\u5c4f\u4e0a\u6253\u5f00 Orbit \u7684\u517c\u5bb9\u6027\u81ea\u68c0\u9875([intent] \u6307\u660e\u7ec4\u4ef6;\u53ea\u7ed9\u517c\u5bb9\u6027\u81ea\u68c0\u7528)\u3002\u90a3\u4e00\u9875\u53ea\u5bf9 shell \u8fd9\u4e00\u7ea7\u7684\u8c03\u7528\u65b9\u5f00\u653e,
     * \u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b\u4ee5 shell \u8eab\u4efd\u76f4\u63a5\u542f\u52a8\u5230\u8fd9\u5757\u5c4f(\u52a9\u624b\u53ea\u8ba4\u8fd9\u4e00\u4e2a\u7ec4\u4ef6);shell \u542f\u52a8\u4e0d\u53d7\u540e\u53f0\u542f\u52a8\u9875\u9762\u7684\u9650\u5236,Orbit \u5728\u4e0d\u5728\u524d\u53f0\u90fd\u4e00\u6837\u3002
     * \u4e4b\u540e\u548c [openApp] \u4e00\u6837\u7b49\u5b83\u5230 Orbit \u5c4f\u7684\u6700\u4e0a\u9762;\u7b2c\u4e00\u6b21\u7528\u65f6\u5efa\u5c4f\u3002
     */
    suspend fun openOwnPage(intent: Intent): ActionResult = withContext(Dispatchers.IO) {
        val before = if (screen.hasDisplay) screen.topWindowPackage().takeIf { it != screen.chooserPackage } else null
        val id = screen.display.get().displayId
        val startedAt = System.nanoTime()
        when (runCatching { screen.shell.startSystemAction(id, intent, null) }.getOrDefault(ShellService.START_ERROR)) {
            ShellService.START_OK -> Unit
            ShellService.START_INVALID_LINK -> return@withContext ActionResult.Failed("own_page_not_allowed")
            else -> return@withContext ActionResult.Failed("launch_failed")
        }
        awaitOpened(screen.a11y.packageName, before, hint = null, launchedAt = if (before != screen.a11y.packageName) startedAt else 0L)
    }

    /**
     * \u542f\u52a8\u53d1\u51fa\u4e4b\u540e:\u7b49 [packageName] \u5230 Orbit \u5c4f\u7684\u6700\u4e0a\u9762,\u6216\u7cfb\u7edf\u5148\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a([before] \u662f\u542f\u52a8\u524d\u6700\u4e0a\u9762\u7684\u7a97\u53e3\u6240\u5728\u7684\u5305)\u3002
     * [sharing]:\u8fd9\u6b21\u662f\u5206\u4eab(App \u6709\u51e0\u4e2a\u6536\u5206\u4eab\u7684\u9875\u9762\u65f6\u7cfb\u7edf\u95ee\u7528\u54ea\u4e00\u4e2a,\u9009\u9879\u91cc\u4e0d\u4e00\u5b9a\u6709 App \u540d):\u6700\u4e0a\u9762\u6362\u6210\u4e86\u7cfb\u7edf\u5305\u7684\u7a97\u53e3\u4e5f\u7b97\u5728\u95ee\u3002
     */
    internal suspend fun awaitOpened(
        packageName: String, before: String?, hint: String?, sharing: Boolean = false, user: Int? = null, launchedAt: Long = 0L,
    ): ActionResult {
        val beforeTree = screen.treeHash()
        screen.targetPackage = packageName
        screen.chooserPackage = null
        screen.requestedUser = user
        // \u4ece\u7b49\u5f85\u7a97\u53e3\u5230\u9876\u8d77\u5c31\u4fdd\u62a4\u6240\u6709\u8fd4\u56de\u8def\u5f84(\u5305\u62ec\u7cfb\u7edf\u9009\u62e9\u5668),\u4e0d\u662f\u53ea\u6709\u6700\u540e\u7684\u6210\u529f\u8def\u5f84\u624d\u62e6\u65e7\u5e27\u3002
        // \u540c App \u9759\u6001\u9875\u53ef\u4ee5\u4e0d\u53e6\u7b49\u65b0\u5e27,\u4f46\u4e0d\u80fd\u501f\u6b64\u6e05\u6389\u4e0a\u4e00\u6b21\u5c1a\u672a\u7531\u65b0\u5e27\u89e3\u9664\u7684\u4fdd\u62a4\u3002
        if (launchedAt > 0) screen.frameGuardSince = launchedAt
        // \u53ea\u6709\u786e\u5b9e\u8fd8\u5728\u539f\u6765\u7684\u9875\u9762,\u5931\u8d25\u540e\u624d\u80fd\u7ee7\u7eed\u7528\u539f\u6765\u7684\u9759\u6001\u5e27;\u5df2\u7ecf\u5207\u8d70\u6216\u6362\u9875\u65f6\u4ecd\u987b\u7b49\u65b0\u5e27\u3002
        fun clearGuardIfUnchanged() {
            val now = screen.foregroundTaskPackage() ?: ScreenReader.topPackage(screen.windows())
            if (now == before && screen.treeHash() == beforeTree) screen.frameGuardSince = null
        }
        // \u6253\u5f00\u4e86:Orbit \u5c4f\u4e0a\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u662f\u5b83(\u95ee\u4e0d\u5230\u4efb\u52a1\u65f6\u9000\u56de\u770b\u65e0\u969c\u788d\u8bfb\u5230\u7684\u6700\u4e0a\u9762\u7684\u7a97\u53e3);\u6307\u5b9a\u4e86\u54ea\u4e00\u4efd\u65f6\u8fd8\u5f97\u662f\u90a3\u4efd\u7528\u6237\u7684\u4efb\u52a1
        fun launched(): Boolean = (screen.foregroundTaskPackage()?.let { it == packageName } ?: (ScreenReader.topPackage(screen.windows()) == packageName)) &&
            (user == null || screen.userOf(runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)).let { it < 0 || it == user })
        fun picker(): String? = if (sharing) screen.systemPickerOf(packageName, before) else null
        val deadline = SystemClock.uptimeMillis() + AndroidScreen.LAUNCH_WAIT_MS
        // \u7cfb\u7edf\u5148\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u65f6 App \u4e0d\u4f1a\u81ea\u5df1\u5230\u524d\u53f0:\u770b\u5230\u9009\u62e9\u6846\u5c31\u4e0d\u518d\u5e72\u7b49
        while (!launched() && screen.chooserOf(packageName, before) == null && picker() == null && SystemClock.uptimeMillis() < deadline) delay(AndroidScreen.POLL_MS)
        screen.waitStable(AndroidScreen.SETTLE_CAP_MS)
        val onTop = launched()
        val task = if (onTop) screen.shell.topTaskId(screen.displayId) else -1
        screen._target.value = AndroidScreen.TargetApp(packageName, task, if (task >= 0) screen.userOf(task) else user ?: -1)
        if (!onTop && user != null) {
            // \u8981\u7684\u662f\u53e6\u4e00\u4efd,\u7cfb\u7edf\u5374\u5148\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a:\u81ea\u5df1\u9010\u4e2a\u70b9\u9009\u9879,\u8ba4\u5f00\u51fa\u6765\u7684\u662f\u54ea\u4e00\u4efd,\u4e0d\u4ea4\u7ed9\u6a21\u578b\u731c
            if (chooserTargets(packageName, before) != null) return resolveCopyChooser(packageName, user, before, hint)
                .also { if (it is ActionResult.Failed) clearGuardIfUnchanged() }
            // \u76f4\u63a5\u5f00\u51fa\u6765\u7684\u662f\u8fd9\u4e2a App \u7684\u522b\u7684\u90a3\u4efd:\u7167\u5b9e\u5931\u8d25,\u4e0d\u5f53\u6210\u8981\u7684\u90a3\u4efd
            if (screen.foregroundTaskPackage() == packageName) return copyNotOpened(user, screen.userOf(runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)))
                .also { clearGuardIfUnchanged() }
        }
        // \u7cfb\u7edf\u5728\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a(App \u88c5\u4e86\u4e24\u4efd\u7b49):\u7b97\u6253\u5f00\u4e86,\u7b49\u6a21\u578b\u9009;\u9009\u5b8c App \u5230\u4e86\u524d\u53f0,\u4e4b\u540e\u7684\u52a8\u4f5c\u7167\u5e38\u8ba4\u5b83\u662f\u76ee\u6807\u3002
        // App \u5df2\u5728\u6700\u4e0a\u9762\u65f6\u76d6\u7740\u7684\u7cfb\u7edf\u7a97\u53e3(\u6743\u9650\u6846)\u4e0d\u7b97
        if (!onTop) screen.chooserOf(packageName, before)?.let { first ->
            // \u7b2c\u4e00\u6b21\u78b0\u5230\u65f6\u624d\u53bb\u95ee\u88c5\u4e86\u51e0\u4efd,\u597d\u6807\u51fa\u54ea\u4e2a\u662f\u53e6\u4e00\u4efd
            if (screen.profiles == null) screen.otherProfiles()
            val choice = screen.chooserOf(packageName, before) ?: first
            screen.chooserPackage = choice.packageName
            return screen.ok().copy(chooser = choice, appSwitched = null, switchedByTarget = false)
        }
        // \u5206\u4eab\u65f6\u7cfb\u7edf\u95ee\u7528\u8fd9\u4e2a App \u7684\u54ea\u4e2a\u5206\u4eab\u9875:\u540c\u6837\u7b97\u6253\u5f00\u4e86,\u7b49\u6a21\u578b\u9009
        if (!onTop) picker()?.let { pkg ->
            screen.chooserPackage = pkg
            return screen.ok(hint = AndroidScreen.HINT_SHARE_PICKER).copy(appSwitched = null, switchedByTarget = false)
        }
        // \u6ca1\u6253\u5f00\u5c31\u7167\u5b9e\u8bf4,\u5e76\u8bf4\u6e05\u6b64\u523b\u6700\u4e0a\u9762\u7684\u662f\u4ec0\u4e48,\u4e0d\u62a5\u6210\u529f
        if (!onTop) {
            clearGuardIfUnchanged()
            val now = screen.foregroundTaskPackage() ?: ScreenReader.topPackage(screen.windows())
            // \u8981\u7684\u662f\u53e6\u4e00\u4efd,\u6700\u4e0a\u9762\u5374\u662f\u8fd9\u4e2a App \u7684\u522b\u7684\u90a3\u4efd
            val copy = if (user != null && now == packageName) " (a different copy of the app)" else ""
            return ActionResult.Failed("app_not_in_front", hint = now?.let { "In the foreground now: $it$copy." } ?: "Nothing came to the foreground.")
        }
        // \u6811\u7a33\u5b9a\u53ea\u662f\u7a97\u53e3\u5230\u4e86\u9876,\u753b\u9762\u53ef\u80fd\u8fd8\u6ca1\u5408\u6210:\u7b49\u8fd9\u6b21\u542f\u52a8\u4e4b\u540e\u7684\u7b2c\u4e00\u5e27;\u7b49\u4e0d\u5230\u5c31\u6301\u7eed\u62e6\u4f4f\u65e7\u5e27,
        // \u4e0d\u628a\u4e0a\u4e00\u5c4f\u7559\u5728\u7f13\u51b2\u91cc\u7684\u6b8b\u5f71\u5f53\u8fd9\u6b21\u6253\u5f00\u7684\u753b\u9762\u4ea4\u7ed9\u6a21\u578b(issue #253)
        if (launchedAt > 0) screen.awaitFrameAfter(launchedAt)
        // \u6253\u5f00\u4e86,\u4f46\u53e6\u4e00\u4e2a\u5305\u7684\u7a97\u53e3\u76d6\u5728\u4e0a\u9762(\u6743\u9650\u5f39\u7a97\u3001\u8d26\u53f7\u9009\u62e9\u5668):\u7167\u5b9e\u8bf4\u662f\u8c01,\u4ecd\u7b97\u6253\u5f00\u4e86
        val cover = ScreenReader.topPackage(screen.windows())?.takeIf { it != packageName }
        return screen.ok(hint = hint).let { if (cover != null) it.copy(coveredBy = cover, appSwitched = null, switchedByTarget = false) else it }
    }

    /**
     * \u8981\u7684\u662f\u53e6\u4e00\u4efd\u7528\u6237 [user] \u91cc\u7684\u90a3\u4efd,\u7cfb\u7edf\u5374\u5728 Orbit \u5c4f\u4e0a\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a(\u9009\u9879\u53ef\u80fd\u540d\u5b57\u4e00\u6a21\u4e00\u6837,\u770b\u4e0d\u51fa\u54ea\u4e2a\u662f\u54ea\u4efd):
     * \u9010\u4e2a\u70b9\u9009\u9879,\u7b49\u5f00\u51fa\u6765,\u8bfb\u6700\u4e0a\u9762\u4efb\u52a1\u6240\u5c5e\u7684\u7528\u6237;\u662f\u8981\u7684\u90a3\u4efd\u5c31\u7b97\u6253\u5f00\u3002\u4e0d\u662f\u5c31\u6309\u4e00\u6b21\u8fd4\u56de\u8ba9\u5b83\u9000\u5230\u540e\u53f0(\u90a3\u53ef\u80fd\u662f\u7528\u6237\u624b\u4e0a\u90a3\u4efd\u7684\u4efb\u52a1,
     * \u4e0d\u7ed3\u675f\u5b83),\u518d\u6253\u5f00\u4e00\u6b21\u3001\u70b9\u4e0b\u4e00\u4e2a\u3002\u90fd\u8bd5\u8fc7\u8fd8\u4e0d\u662f,\u7167\u5b9e\u5931\u8d25 copy_not_opened,\u8bf4\u5f00\u51fa\u6765\u7684\u662f\u54ea\u4e00\u4efd;\u4e0d\u628a\u9519\u7684\u90a3\u4efd\u5f53\u6210\u529f\u3002
     */
    internal suspend fun resolveCopyChooser(packageName: String, user: Int, before: String?, hint: String?): ActionResult {
        fun topTask() = runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)
        suspend fun opened(): ActionResult? {
            if (screen.foregroundTaskPackage() != packageName) return null
            val task = topTask()
            if (screen.userOf(task) != user) return null
            screen._target.value = AndroidScreen.TargetApp(packageName, task, user)
            return screen.ok(hint = hint)
        }
        var tried = 0
        var shown: Int? = null
        while (true) {
            val targets = chooserTargets(packageName, before) ?: break
            if (tried >= targets.size) break
            val (x, y) = targets[tried++]
            if (!runCatching { screen.shell.injectTap(screen.displayId, x, y) }.getOrDefault(false)) break
            val deadline = SystemClock.uptimeMillis() + AndroidScreen.LAUNCH_WAIT_MS
            while (screen.foregroundTaskPackage() != packageName && SystemClock.uptimeMillis() < deadline) delay(AndroidScreen.POLL_MS)
            screen.waitStable(AndroidScreen.SETTLE_CAP_MS)
            if (screen.foregroundTaskPackage() != packageName) break
            opened()?.let { return it }
            shown = screen.userOf(topTask())
            Log.i(AndroidScreen.TAG, "chooser option $tried opened user $shown, not the requested $user")
            runCatching { screen.shell.injectKey(screen.displayId, KeyEvent.KEYCODE_BACK) }
            screen.waitStable(AndroidScreen.SETTLE_CAP_MS)
            if (tried >= targets.size) break
            if (runCatching { screen.shell.startAppInUser(screen.displayId, packageName, user, false) }.getOrDefault(ShellService.START_ERROR) != ShellService.START_OK) break
            val until = SystemClock.uptimeMillis() + AndroidScreen.LAUNCH_WAIT_MS
            while (chooserTargets(packageName, before) == null && SystemClock.uptimeMillis() < until) {
                // \u8fd9\u4e00\u6b21\u76f4\u63a5\u5f00\u51fa\u4e86\u8981\u7684\u90a3\u4efd
                opened()?.let { return it }
                delay(AndroidScreen.POLL_MS)
            }
        }
        return copyNotOpened(user, shown)
    }

    /** \u8981\u7684\u90a3\u4efd [user] \u6ca1\u6253\u5f00;[shown] \u662f\u5f00\u51fa\u6765\u7684\u90a3\u4efd\u6240\u5c5e\u7684\u7528\u6237(\u6ca1\u5f00\u51fa\u6765\u6216\u8bfb\u4e0d\u5230\u4e3a null / \u8d1f\u6570)\u3002 */
    internal fun copyNotOpened(user: Int, shown: Int?): ActionResult.Failed {
        val what = when {
            shown == null || shown < 0 -> "Nothing from the app came to the front."
            shown == AndroidScreen.myUser -> "The main app opened instead (user $shown)."
            else -> "The copy in user $shown opened instead."
        }
        return ActionResult.Failed(AndroidScreen.COPY_NOT_OPENED, "$what Requested: the copy in user $user.")
    }

    /** \u7cfb\u7edf\u5728 Orbit \u5c4f\u4e0a\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a\u65f6,\u90a3\u51e0\u4e2a\u9009\u9879\u7684\u4e2d\u5fc3\u70b9(\u5c4f\u4e0a\u50cf\u7d20,\u5148\u540e\u540c\u9009\u9879);\u4e0d\u662f\u5728\u95ee\u4e3a null\u3002\u8ba4\u6cd5\u540c [chooserOf]\u3002 */
    internal fun chooserTargets(packageName: String, before: String?): List<Pair<Int, Int>>? {
        val w = ScreenReader.contentWindows(screen.windows()).firstOrNull { it.root != null } ?: return null
        val pkg = w.root?.packageName?.toString() ?: return null
        if (pkg == packageName || pkg == before || !screen.isSystemPackage(pkg)) return null
        val label = screen.appLabel(packageName) ?: return null
        val entries = ScreenReader.read(listOf(w), screen.screenWidth, screen.screenHeight).entries
        val picked = LaunchChooser.optionIndices(label, entries.map { it.element }) ?: return null
        return picked.map { i -> android.graphics.Rect().also(entries[i].node::getBoundsInScreen).let { it.centerX() to it.centerY() } }
    }
}
