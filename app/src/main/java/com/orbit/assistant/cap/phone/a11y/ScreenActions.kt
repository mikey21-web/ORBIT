package com.orbit.assistant.cap.phone.a11y

import android.graphics.Rect
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.BackAffordance
import com.orbit.assistant.core.screen.uistate.DEFAULT_SWIPE_MS
import com.orbit.assistant.core.screen.uistate.SystemCommandResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * \u70b9 / \u6ed1 / \u6eda / \u8fd4\u56de\u7b49\u52a8\u4f5c:\u4e0b\u53d1\u89e6\u6478\u3001\u70b9\u51fb\u3001\u6eda\u52a8\u3001\u6309\u952e,\u5e76\u6838\u5bf9\u7ed3\u679c\u3002
 * \u5171\u4eab [AndroidScreen] \u7684\u5b57\u6bb5\u4e0e\u65b9\u6cd5\u7ecf [screen] \u540e\u5411\u5f15\u7528\u8bbf\u95ee\u3002
 */
internal class ScreenActions(private val screen: AndroidScreen) {

    suspend fun systemCommand(command: String): SystemCommandResult? = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext null
        val result = screen.shell.runSystemCommand(screen.displayId, command)
        SystemCommandResult(result.getInt("exitCode", -1), result.getString("output").orEmpty())
    }

    // ---------- \u52a8\u4f5c ----------

    suspend fun tapRef(ref: String, snapshotId: String): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        val (node, relocatedTo) = screen.resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
        val target = screen.ancestorOrSelf(node) { screen.isClickableTarget(it) }
        val rect = Rect().also(node::getBoundsInScreen)
        val touchFallback: suspend (AndroidScreen.EventClock) -> Boolean = { clock ->
            clock.mark()
            screen.touch(screen.pacing.within(rect.left, rect.top, rect.right, rect.bottom))
        }
        if (target == null) return@withContext screen.verified(relocatedTo = relocatedTo) {
            screen.touch(screen.pacing.within(rect.left, rect.top, rect.right, rect.bottom))
        }
        val outward = ClickFallback.mayBeOutward(ScreenReader.labelOf(node), node.viewIdResourceName) ||
            ClickFallback.mayBeOutward(ScreenReader.labelOf(target), target.viewIdResourceName)
        screen.verified(relocatedTo = relocatedTo, fallback = touchFallback, retryWhenUnchanged = !outward) {
            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }

    suspend fun tapXY(x: Int, y: Int): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        screen.verified(fallback = { clock -> screen.clickNodeAt(x, y, clock) }) { screen.tapAt(x, y) }
    }

    suspend fun doubleTapRef(ref: String, snapshotId: String): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        val target = screen.resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
        val rect = android.graphics.Rect().also { target.first.getBoundsInScreen(it) }
        screen.verified(relocatedTo = target.second) { doubleTapAt(screen.pacing.within(rect.left, rect.top, rect.right, rect.bottom)) }
    }

    suspend fun doubleTapXY(x: Int, y: Int): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        screen.verified { doubleTapAt(screen.pacing.near(x, y)) }
    }

    // \u53cc\u51fb\u53ea\u80fd\u662f\u4e00\u6b21\u624b\u52bf\u91cc\u7684\u4e24\u7b14:\u5206\u4e24\u6b21\u4e0b\u53d1,\u4e2d\u95f4\u7684\u56de\u8c03\u5ef6\u8fdf\u53ef\u80fd\u8d85\u8fc7\u7cfb\u7edf\u8ba4\u53cc\u51fb\u7684\u65f6\u9650
    internal suspend fun doubleTapAt(at: Pair<Int, Int>): Boolean {
        delay(screen.pacing.approach())
        return screen.a11y.taps(screen.displayId, at.first.toFloat(), at.second.toFloat(), 2, screen.pacing.doublePress(), screen.pacing.doubleGap())
    }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = DEFAULT_SWIPE_MS): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        screen.verified { screen.drag(listOf(x1 to y1, x2 to y2), durationMs, bow = true) }
    }

    suspend fun gesture(paths: List<List<Pair<Int, Int>>>, durationMs: Long): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        if (paths.isEmpty() || paths.size > 2 || paths.any { it.size < 2 || it.size > 32 }) return@withContext ActionResult.Failed("invalid_gesture")
        screen.verified {
            // \u4e00\u6839\u624b\u6307\u7167\u7740\u753b\u597d\u7684\u8def\u5f84\u8d70,\u6309\u8282\u594f\u6392\u5feb\u6162;\u51e0\u6839\u624b\u6307\u4e00\u8d77\u52a8\u7684\u53ea\u8ba9\u65f6\u957f\u6d6e\u52a8\u4e00\u70b9
            if (paths.size == 1) return@verified screen.drag(paths.single(), durationMs, bow = false)
            delay(screen.pacing.approach())
            screen.a11y.gesture(screen.displayId, paths.map(screen::pathOf), screen.pacing.duration(durationMs))
        }
    }

    suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        var relocatedTo: String? = null
        val start = if (ref != null && snapshotId != null) {
            val target = screen.resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
            relocatedTo = target.second
            target.first
        } else {
            screen.read().entries.firstOrNull { it.element.scrollable }?.node
        }
        val node = start?.let { screen.ancestorOrSelf(it) { n -> n.isScrollable } }
        if (node == null) {
            // \u6ca1\u6709\u53ef\u6eda\u52a8\u7684\u63a7\u4ef6\u65f6\u7528\u5c4f\u5e55\u4e2d\u90e8\u7684\u6ed1\u52a8\u4ee3\u66ff
            val cx = screen.screenWidth / 2
            val (from, to) = if (down) screen.screenHeight * 3 / 4 to screen.screenHeight / 4 else screen.screenHeight / 4 to screen.screenHeight * 3 / 4
            val r = swipe(cx, from, cx, to)
            return@withContext if (r is ActionResult.Ok && relocatedTo != null) r.copy(relocated = true, relocatedTo = relocatedTo) else r
        }
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        screen.verified(relocatedTo = relocatedTo) { node.performAction(action) }
    }

    /**
     * \u505c\u7559\u65f6\u987a\u624b\u8f7b\u8f7b\u6eda\u4e00\u4e0b:\u5728\u5360\u4e86\u5927\u534a\u5c4f\u7684\u90a3\u5757\u53ef\u6eda\u52a8\u5185\u5bb9(\u4fe1\u606f\u6d41\u3001\u6b63\u6587)\u6b63\u4e2d\u6162\u6162\u5212 [fraction] \u4e2a\u5c4f\u9ad8,\u505c\u7a33\u518d\u62ac\u624b\u3001\u4e0d\u7529\u3002
     * \u5f39\u7740\u8f93\u5165\u6cd5\u3001\u8f93\u5165\u6846\u62ff\u7740\u7126\u70b9\u3001\u4e0a\u9762\u76d6\u7740\u522b\u7684\u7a97\u53e3(\u5f39\u6846\u3001\u6d6e\u5c42)\u3001\u6ca1\u6709\u591f\u5927\u7684\u53ef\u6eda\u52a8\u5185\u5bb9\u65f6\u4e0d\u6eda\u3002
     */
    suspend fun idleScroll(fraction: Double): Boolean = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay || screen.textInput.imeBox() != null || screen.focusedEditable() != null) return@withContext false
        if (ScreenReader.contentWindows(screen.windows()).count { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } > 1) return@withContext false
        val area = screen.read().entries.filter { it.element.scrollable }
            .map { e -> android.graphics.Rect().also { e.node.getBoundsInScreen(it) } }
            .maxByOrNull { it.width().toLong() * it.height() } ?: return@withContext false
        if (area.width().toLong() * area.height() < screen.screenWidth.toLong() * screen.screenHeight * AndroidScreen.IDLE_MIN_AREA) return@withContext false
        val dist = (screen.screenHeight * kotlin.math.abs(fraction)).roundToInt().coerceAtMost(area.height() / 2)
        if (dist < AndroidScreen.IDLE_MIN_PX) return@withContext false
        val cx = area.centerX()
        val mid = area.centerY()
        // \u5f80\u4e0b\u770b(fraction \u4e3a\u6b63)\u624b\u6307\u5f80\u4e0a\u5212
        val (from, to) = if (fraction > 0) mid + dist / 2 to mid - dist / 2 else mid - dist / 2 to mid + dist / 2
        screen.drag(listOf(cx to from, cx to to), AndroidScreen.IDLE_SCROLL_MS, bow = true)
    }

    suspend fun back(): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        // \u6309\u952e\u6ce8\u5165 → \u70b9\u5c4f\u4e0a\u8fd4\u56de\u63a7\u4ef6\u3002\u9010\u7ea7\u964d\u7ea7,\u4e0d\u628a\u67d0\u4e2a\u8bbe\u5907\u4e0a\u7684\u5355\u70b9\u5931\u8d25\u5f53\u6574\u4f53\u4e0d\u53ef\u7528\u3002
        // \u4e0d\u518d\u9000\u56de performGlobalAction(GLOBAL_ACTION_BACK):\u5b83\u4f5c\u7528\u5728\u670d\u52a1\u5f53\u524d\u805a\u7126\u7684\u5c4f,\u7126\u70b9\u5728\u4e3b\u5c4f\u65f6\u4f1a\u628a\u4e3b\u5c4f\u9000\u6389\u4e00\u5c42(#789)\u3002
        screen.verified(fallback = { clock -> tapBackControl(clock) }) {
            screen.shell.injectKey(screen.displayId, KeyEvent.KEYCODE_BACK)
        }
    }

    /** back \u6ce8\u5165\u6ca1\u751f\u6548\u65f6,\u70b9\u5c4f\u4e0a\u53ef\u89c1\u7684\u8fd4\u56de\u63a7\u4ef6\u3002\u8ba4\u4e0d\u5230\u8fd4\u56de\u63a7\u4ef6\u5c31 false,\u4e0d\u786c\u70b9\u3002 */
    internal suspend fun tapBackControl(clock: AndroidScreen.EventClock): Boolean {
        val c = BackAffordance.find(screen.peek().elements, screen.screenWidth, screen.screenHeight) ?: return false
        clock.mark()
        return screen.tapAt(c.centerX, c.centerY)
    }

    suspend fun pressKey(keyCode: Int): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        screen.verified { screen.shell.injectKey(screen.displayId, keyCode) }
    }
}
