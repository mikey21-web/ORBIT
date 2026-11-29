package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.device.access.AppAccessPolicy
import com.orbit.assistant.core.screen.uistate.AfterTaskMarks
import com.orbit.assistant.core.screen.uistate.AppCopy
import com.orbit.assistant.core.screen.uistate.AppWait
import com.orbit.assistant.core.screen.uistate.ScreenCheck
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.ScreenEvent
import com.orbit.assistant.core.screen.uistate.VisibleTextLine
import com.orbit.assistant.core.screen.uistate.SystemCommandResult
import com.orbit.assistant.core.screen.uistate.SystemAction
import com.orbit.assistant.core.screen.uistate.SystemActionResult
import com.orbit.assistant.core.screen.uistate.WheelOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** \u64cd\u4f5c\u624b\u673a App \u9700\u8981\u7684(\u5185\u7f6e\u52a9\u624b\u3001\u65e0\u969c\u788d)\u6b64\u523b\u6ca1\u6709;[hint] \u662f\u544a\u8bc9\u6a21\u578b\u548c\u7528\u6237\u600e\u4e48\u5f04\u597d\u7684\u4e00\u53e5\u8bdd\u3002 */
class PhoneUnavailable(val hint: String) : Exception(hint)

/**
 * \u7528\u5230\u65f6\u624d\u63a5\u4e0a\u7684\u624b\u673a\u7aef\u53e3:\u7b2c\u4e00\u6b21 launch_app / open_link,\u6216\u7cfb\u7edf\u547d\u4ee4\u3001\u4e8b\u4ef6\u5de5\u5177\u65f6\u624d\u8c03 [acquire](\u8fde\u5185\u7f6e\u52a9\u624b\u3001\u7b49\u65e0\u969c\u788d\u3001\u5907\u597d\u865a\u62df\u5c4f;\u5c4f\u5728\u8fd9\u4e9b\u52a8\u4f5c\u7528\u5230\u65f6\u624d\u5efa);
 * \u53ea\u7528\u7f51\u9875\u6216\u6c99\u7bb1\u7684\u4efb\u52a1\u4ece\u5934\u5230\u5c3e\u4e0d\u9700\u8981\u5185\u7f6e\u52a9\u624b\u548c\u65e0\u969c\u788d\u3002\u6ca1\u63a5\u4e0a\u4e4b\u524d\u8bfb\u5c4f\u662f\u4e00\u5757\u7a7a\u5c4f\u3001\u5176\u4f59\u52a8\u4f5c\u62a5 no_app_open,
 * \u548c\u63a5\u4e0a\u540e\u8fd8\u6ca1\u6253\u5f00 App \u65f6\u4e00\u6837\u3002\u63a5\u4e0d\u4e0a\u65f6\u8fd9\u6b21\u52a8\u4f5c\u62a5 phone_unavailable(\u9644\u600e\u4e48\u5f04\u597d),\u4e0b\u6b21\u518d\u8bd5\u3002
 * \u88c5\u4e86\u54ea\u4e9b App \u53ea\u95ee\u5305\u7ba1\u7406\u5668([listApps]),\u4e0d\u7528\u63a5\u4e0a;\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684 App \u6ca1\u63a5\u4e0a\u65f6\u95ee [appCopies](\u5185\u7f6e\u52a9\u624b\u5df2\u8fde\u7740\u624d\u6709,\u4e0d\u4e3a\u5b83\u53bb\u63a5)\u3002
 */
class LazyPhoneScreen(
    private val width: Int,
    private val height: Int,
    private val listApps: suspend () -> List<Pair<String, String>>,
    private val appCopies: suspend () -> List<AppCopy> = { emptyList() },
    override val canShareAudio: Boolean = false,
    private val calendarBulkWriter: (suspend (List<SystemAction.AddCalendarEvent>) -> SystemActionResult)? = null,
    private val acquire: suspend () -> ScreenPort,
) : ScreenPort {
    private val lock = Mutex()
    @Volatile private var port: ScreenPort? = null

    /** \u6a21\u578b\u6807\u4e0b\u7684\u4efb\u52a1\u7ed3\u675f\u65f6\u5404 App \u7684\u53bb\u7559;\u6536\u5c3e\u65f6\u7531\u4efb\u52a1\u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b\u6267\u884c(\u6ca1\u63a5\u4e0a\u8fc7\u624b\u673a\u5c31\u6ca1\u6709\u53ef\u5904\u7406\u7684)\u3002 */
    override val afterTask = AfterTaskMarks()

    /** \u672c\u4efb\u52a1\u7528\u8fc7\u624b\u673a(\u5df2\u63a5\u4e0a)\u3002 */
    val acquired: Boolean get() = port != null

    private suspend fun built(): ScreenPort? = lock.withLock {
        port ?: try {
            acquire().also { port = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PhoneUnavailable) {
            lastProblem = e.hint
            null
        }
    }

    @Volatile private var lastProblem: String? = null

    private fun unavailable() = ActionResult.Failed(PHONE_UNAVAILABLE, lastProblem)

    override val appAccess: AppAccessPolicy get() = port?.appAccess ?: AppAccessPolicy.ALLOW
    override suspend fun checkAppAccess() { port?.checkAppAccess() }

    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult = built()?.openApp(packageName, cold) ?: unavailable()
    override suspend fun openAppCopy(packageName: String, userId: Int, cold: Boolean): ActionResult =
        built()?.openAppCopy(packageName, userId, cold) ?: unavailable()
    // \u88ab\u522b\u7684\u4efb\u52a1\u5360\u7740\u624d\u4f1a\u7b49,\u90a3\u65f6\u624b\u673a\u65e9\u5df2\u63a5\u4e0a;\u6ca1\u63a5\u4e0a\u5c31\u6ca1\u4ec0\u4e48\u53ef\u7b49
    override suspend fun awaitAppFree(packageName: String, userId: Int?, timeoutMs: Long): AppWait =
        port?.awaitAppFree(packageName, userId, timeoutMs) ?: AppWait.Unsupported
    override suspend fun openLink(action: String?, uri: String?, packageName: String?): ActionResult =
        built()?.openLink(action, uri, packageName) ?: unavailable()
    override suspend fun shareText(packageName: String, text: String): ActionResult = built()?.shareText(packageName, text) ?: unavailable()
    override suspend fun shareAudio(packageName: String, path: String, text: String?): ActionResult =
        built()?.shareAudio(packageName, path, text) ?: unavailable()
    override suspend fun systemAction(action: SystemAction): SystemActionResult = built()?.systemAction(action) ?: SystemActionResult(unavailable())
    override suspend fun bulkCalendarInsert(events: List<SystemAction.AddCalendarEvent>): SystemActionResult =
        calendarBulkWriter?.invoke(events)
            ?: built()?.bulkCalendarInsert(events)
            ?: SystemActionResult(unavailable())
    override suspend fun setWheel(ref: String, snapshotId: String, value: String): WheelOutcome =
        port?.setWheel(ref, snapshotId, value) ?: WheelOutcome(false, null, null, 0, "none", error = "no_app_open")

    // ---------- \u6ca1\u63a5\u4e0a\u4e4b\u524d:\u8fd8\u6ca1\u6709\u6253\u5f00\u7684 App ----------

    override suspend fun snapshot(): ScreenSnapshot = port?.snapshot() ?: empty()
    override suspend fun peek(): ScreenSnapshot = port?.peek() ?: empty()
    override suspend fun screenshotPng(): ByteArray? = port?.screenshotPng()
    override suspend fun readVisibleText(): List<VisibleTextLine>? = port?.readVisibleText()
    override suspend fun tapRef(ref: String, snapshotId: String) = port?.tapRef(ref, snapshotId) ?: NO_APP_OPEN
    override suspend fun tapXY(x: Int, y: Int) = port?.tapXY(x, y) ?: NO_APP_OPEN
    override suspend fun doubleTapRef(ref: String, snapshotId: String) = port?.doubleTapRef(ref, snapshotId) ?: NO_APP_OPEN
    override suspend fun doubleTapXY(x: Int, y: Int) = port?.doubleTapXY(x, y) ?: NO_APP_OPEN
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String) = port?.typeText(ref, snapshotId, text) ?: NO_APP_OPEN
    override suspend fun clearText(ref: String?, snapshotId: String?) = port?.clearText(ref, snapshotId) ?: NO_APP_OPEN
    override suspend fun typeAt(x: Int, y: Int, text: String) = port?.typeAt(x, y, text) ?: NO_APP_OPEN
    override suspend fun clearAt(x: Int, y: Int) = port?.clearAt(x, y) ?: NO_APP_OPEN
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean) = port?.scroll(ref, snapshotId, down) ?: NO_APP_OPEN
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) = port?.swipe(x1, y1, x2, y2, durationMs) ?: NO_APP_OPEN
    override suspend fun idleScroll(fraction: Double): Boolean = port?.idleScroll(fraction) ?: false
    override suspend fun gesture(paths: List<List<Pair<Int, Int>>>, durationMs: Long) = port?.gesture(paths, durationMs) ?: NO_APP_OPEN
    override suspend fun back() = port?.back() ?: NO_APP_OPEN
    override suspend fun pressKey(keyCode: Int) = port?.pressKey(keyCode) ?: NO_APP_OPEN
    override suspend fun waitStable(timeoutMs: Long) = port?.waitStable(timeoutMs) ?: true
    override suspend fun awaitChange(timeoutMs: Long): Boolean = port?.awaitChange(timeoutMs) ?: super.awaitChange(timeoutMs)
    override suspend fun waitFor(condition: String, value: String?, timeoutMs: Long) = port?.waitFor(condition, value, timeoutMs) ?: false
    override suspend fun nextEvent(kind: String, packageName: String?, timeoutMs: Long): ScreenEvent? {
        val screen = built() ?: return null
        if (kind != "notification") (screen as? AndroidScreen)?.ensureDisplay()
        return screen.nextEvent(kind, packageName, timeoutMs)
    }
    override suspend fun watchEvents(kind: String, packageName: String?, durationMs: Long, maxEvents: Int): List<ScreenEvent> {
        val screen = built() ?: return emptyList()
        if (kind != "notification") (screen as? AndroidScreen)?.ensureDisplay()
        return screen.watchEvents(kind, packageName, durationMs, maxEvents)
    }
    override suspend fun systemCommand(command: String): SystemCommandResult? {
        val screen = built() as? AndroidScreen ?: return null
        screen.ensureDisplay()
        return screen.systemCommand(command)
    }
    override suspend fun listApps(): List<Pair<String, String>> = port?.listApps() ?: listApps.invoke()
    // \u8981\u95ee\u5185\u7f6e\u52a9\u624b:\u6ca1\u63a5\u4e0a\u4e4b\u524d\u4e0d\u4e3a\u5b83\u53bb\u63a5(\u63a5\u4e0d\u4e0a\u4f1a\u8bf7\u7528\u6237\u8bbe\u7f6e),\u6253\u5f00\u8fc7 App \u4e4b\u540e\u624d\u6709
    override suspend fun otherProfiles(): Map<String, List<String>> = port?.otherProfiles() ?: emptyMap()
    override suspend fun appCopies(): List<AppCopy> = port?.appCopies() ?: appCopies.invoke()
    override suspend fun checkScreen(): ScreenCheck? = port?.checkScreen()
    override suspend fun isProtected() = port?.isProtected() ?: false
    override suspend fun frameGrid() = port?.frameGrid()

    private fun empty() = ScreenSnapshot(snapshotId(), null, emptyList(), width, height, hasWindow = false)

    companion object {
        const val PHONE_UNAVAILABLE = "phone_unavailable"
        private val NO_APP_OPEN = ActionResult.Failed("no_app_open")
    }
}
