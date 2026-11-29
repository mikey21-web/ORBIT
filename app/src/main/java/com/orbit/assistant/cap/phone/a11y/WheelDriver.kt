package com.orbit.assistant.cap.phone.a11y

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.orbit.assistant.core.cap.phone.WheelDrags
import com.orbit.assistant.core.cap.phone.WheelMath
import com.orbit.assistant.core.cap.phone.WheelSteps
import com.orbit.assistant.core.screen.uistate.VisibleTextLine
import com.orbit.assistant.core.screen.uistate.WheelOutcome
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * \u628a\u4e00\u4e2a\u6eda\u8f6e\u8f6c\u5230\u4e00\u4e2a\u503c,\u5728\u4e00\u6b21\u8c03\u7528\u91cc\u505a\u5b8c\u3002\u6309\u63a7\u4ef6\u80fd\u505a\u4ec0\u4e48\u4f9d\u6b21\u8bd5(\u80fd\u505a\u5c31\u505a,\u505a\u4e0d\u5230\u9000\u5230\u4e0b\u4e00\u79cd):
 * 1. \u6eda\u8f6e\u91cc\u6709\u8f93\u5165\u6846(\u539f\u7248\u7684\u6570\u5b57\u6eda\u8f6e\u6709):\u76f4\u63a5\u628a\u503c\u5199\u8fdb\u53bb,\u8ba9\u5b83\u5931\u53bb\u7126\u70b9\u786e\u8ba4,\u8bfb\u56de\u6765;
 * 2. \u6eda\u8f6e\u80fd\u65e0\u969c\u788d\u300c\u5f80\u524d/\u5f80\u540e\u6eda\u300d(\u539f\u7248\u7684\u6570\u5b57\u6eda\u8f6e\u4e00\u4e0b\u4e00\u683c):\u8bfb\u51fa\u5f53\u524d\u503c,\u6309 [WheelSteps] \u5b9a\u65b9\u5411\u548c\u4e0b\u6570,\u4e00\u6279\u4e00\u6279\u6eda,\u6bcf\u6279\u8bfb\u56de;
 * 3. \u90fd\u4e0d\u884c(App \u81ea\u5df1\u753b\u7684\u6eda\u8f6e):\u8bfb\u8fd9\u4e00\u5217\u770b\u5f97\u5230\u7684\u51e0\u9879(\u65e0\u969c\u788d\u8bfb\u4e0d\u5230\u5c31\u8ba4\u5c4f\u4e0a\u7684\u5b57)\u4f30\u4e00\u683c\u591a\u9ad8\u548c\u5f53\u524d\u503c,\u5728\u8fd9\u4e00\u5217\u4e0a\u6162\u6162\u62d6
 *    (\u4e0d\u7529,\u514d\u5f97\u8f6c\u8fc7\u5934),\u8bfb\u56de\u6765\u518d\u6821\u6b63;\u62d6\u4e86\u503c\u4e0d\u52a8\u5c31\u62d6\u8fdc\u4e00\u70b9\u3001\u6362\u5feb\u4e00\u70b9\u518d\u8bd5,\u8fd8\u4e0d\u52a8\u62a5 not_moving \u4ea4\u56de\u6a21\u578b\u3002
 *
 * \u7ed9\u7684\u7f16\u53f7\u53ef\u4ee5\u662f\u6eda\u8f6e,\u4e5f\u53ef\u4ee5\u662f\u5b83\u663e\u793a\u7684\u67d0\u4e00\u9879(\u5e38\u662f\u9009\u4e2d\u7684\u90a3\u4e00\u9879):\u8fd9\u65f6\u6eda\u8f6e\u662f\u548c\u8fd9\u4e00\u9879\u6a2a\u5411\u5bf9\u9f50\u7684\u90a3\u4e00\u5217,
 * \u540c\u4e00\u5757\u91cc\u5e76\u6392\u7684\u522b\u7684\u6eda\u8f6e(\u65f6\u65c1\u8fb9\u7684\u5206)\u4e0d\u8bfb\u3001\u4e0d\u62d6\u3002
 * \u8bfb\u503c\u3001\u62d6\u52a8\u3001\u7b49\u754c\u9762\u5b89\u9759\u90fd\u7531 [AndroidScreen] \u6ce8\u5165,\u8fd9\u91cc\u53ea\u7ba1\u6b65\u9aa4\u3002
 */
internal class WheelDriver(
    private val width: Int,
    private val height: Int,
    /** \u7b49\u5230\u754c\u9762\u8fde\u7eed\u5b89\u9759 quietMs,\u6700\u591a\u7b49 capMs\u3002 */
    private val quiet: suspend (quietMs: Long, capMs: Long) -> Unit,
    /** \u4e00\u6839\u624b\u6307\u6cbf\u8fd9\u51e0\u70b9\u62d6(\u50cf\u7d20):[slow] \u4e3a true \u65f6\u6162\u62d6\u3001\u677e\u624b\u524d\u505c\u4f4f\u4e0d\u7529;false \u65f6\u50cf\u4eba\u5feb\u5feb\u5212\u4e00\u4e0b\u3002 */
    private val drag: suspend (points: List<Pair<Int, Int>>, slow: Boolean) -> Boolean,
    /** \u8ba4\u5c4f\u4e0a\u7684\u5b57(0–999 \u7684\u5750\u6807);\u6ca1\u6709\u4e3a null\u3002 */
    private val ocr: suspend () -> List<VisibleTextLine>?,
    /** \u8fd9\u5757\u5c4f\u4e0a\u5f39\u7740\u8f93\u5165\u6cd5\u3002 */
    private val imeShown: () -> Boolean,
    /** \u6309\u4e00\u4e0b\u8fd4\u56de(\u6536\u8d77\u8f93\u5165\u6cd5)\u3002 */
    private val back: () -> Boolean,
) {
    private var attempts = 0

    /** \u4e00\u6b21\u8bfb\u503c:\u9009\u4e2d\u7684\u90a3\u4e00\u9879 [current](\u8bfb\u4e0d\u51fa\u4e3a null)\u548c\u8fd9\u4e00\u5217\u770b\u5f97\u5230\u7684\u51e0\u9879(\u4ece\u4e0a\u5230\u4e0b),[selected] \u662f\u9009\u4e2d\u9879\u7684\u4e0b\u6807\u3002 */
    private class Reading(val current: String?, val items: List<WheelMath.Item>, val selected: Int) {
        val texts get() = items.map { it.text }
    }

    /**
     * \u8981\u8f6c\u7684\u90a3\u4e00\u5217:\u4ece [root] \u5f80\u4e0b\u8bfb,\u53ea\u8ba4\u6a2a\u5411\u843d\u5728 [left]..[right] \u91cc\u7684\u9879;[mid] \u662f\u9009\u4e2d\u90a3\u4e00\u683c\u7684\u4e2d\u7ebf;
     * [rowHeight] \u662f\u4e00\u683c\u591a\u9ad8\u4f30\u4e0d\u51fa\u6765\u65f6\u7684\u9000\u8def(\u7ed9\u7684\u662f\u4e00\u9879\u65f6\u5c31\u662f\u5b83\u81ea\u5df1\u7684\u9ad8\u5ea6)\u3002
     */
    private class Column(val root: AccessibilityNodeInfo, val box: Rect, val left: Int, val right: Int, val mid: Int, val rowHeight: Int)

    suspend fun set(start: AccessibilityNodeInfo, value: String): WheelOutcome {
        val startBox = Rect().also(start::getBoundsInScreen)
        if (startBox.isEmpty) return outcome(false, null, null, "none", "not_a_wheel")
        val wheel = scrollableWheel(start, startBox)
        val col = columnOf(start, startBox, wheel)
        var now = read(col)
        val from = now.current
        if (from == null && now.items.size < 2) {
            val scrollable = wheel != null || start.isScrollable
            return outcome(false, null, null, "none", if (scrollable) "unknown_value" else "not_a_wheel")
        }
        if (WheelMath.matches(from, value)) return outcome(true, from, from, "none")

        // 1. \u76f4\u63a5\u8f93\u5165
        editableOf(wheel ?: start)?.let { field ->
            if (typeInto(field, value)) {
                now = settled(col)
                if (WheelMath.matches(now.current, value)) return outcome(true, now.current, from, "text")
            }
        }

        // 2. \u65e0\u969c\u788d\u6eda\u52a8
        if (wheel != null && canStep(wheel)) {
            val steps = WheelSteps(value, cap = MAX_STEPS)
            var stopped: String? = null
            var rechecks = 0
            loop@ while (true) {
                when (val s = steps.next(now.current, now.texts)) {
                    WheelSteps.Step.Done -> {
                        // \u8bfb\u5230\u76ee\u6807\u65f6\u6eda\u8f6e\u53ef\u80fd\u8fd8\u5728\u52a8:\u505c\u7a33\u4e86\u518d\u6838\u5bf9\u4e00\u6b21,\u4e0d\u5bf9\u5c31\u63a5\u7740\u6eda
                        now = settled(col)
                        if (WheelMath.matches(now.current, value)) return outcome(true, now.current, from, "actions")
                        if (++rechecks > MAX_RECHECKS) { stopped = "not_reached"; break@loop }
                    }
                    is WheelSteps.Step.Stop -> { stopped = s.reason; break@loop }
                    is WheelSteps.Step.Act -> {
                        val action = if (s.forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                        var done = 0
                        repeat(s.count) { if (wheel.performAction(action)) done++ }
                        attempts += s.count
                        quiet(STEP_QUIET_MS, STEP_CAP_MS)
                        wheel.refresh()
                        now = settled(col)
                        // \u4e00\u4e0b\u90fd\u6ca1\u6eda\u52a8:\u8fd9\u4e00\u8fb9\u5230\u5934\u4e86(\u6216\u8fd9\u4e00\u8fb9\u4e0d\u8ba9\u6eda)
                        if (done == 0 && !WheelMath.matches(now.current, value)) { stopped = "at_end"; break@loop }
                    }
                }
            }
            if (stopped == "at_end" || stopped == "unknown_value") return outcome(false, now.current, from, "actions", stopped)
        }

        // 3. \u62d6\u52a8
        return dragTo(col, value, from, now)
    }

    private suspend fun dragTo(col: Column, value: String, from: String?, first: Reading): WheelOutcome {
        var now = first
        val plan = WheelDrags(value, rowHeight = col.rowHeight)
        var dragged = 0
        var rechecks = 0
        while (true) {
            when (val s = plan.next(now.texts, now.selected, now.items.map { it.centerY }, dragged)) {
                WheelDrags.Step.Done -> {
                    // \u505c\u7a33\u4e86\u518d\u6838\u5bf9\u4e00\u6b21(\u677e\u624b\u540e\u6eda\u8f6e\u8fd8\u4f1a\u5438\u9644\u5230\u6700\u8fd1\u7684\u4e00\u683c)
                    now = settled(col)
                    if (WheelMath.matches(now.current, value)) return outcome(true, now.current, from, "drag")
                    if (++rechecks > MAX_RECHECKS) return outcome(false, now.current, from, "drag", "not_reached")
                }
                is WheelDrags.Step.Stop -> return outcome(false, now.current, from, "drag", s.reason)
                is WheelDrags.Step.Drag -> {
                    dragged = dragSteps(col, now, s.steps, plan.itemHeight, s.boost, s.slow)
                        ?: return outcome(false, now.current, from, "drag", "not_reached")
                    now = settled(col)
                }
            }
        }
    }

    /**
     * \u5728\u8fd9\u4e00\u5217\u4e0a\u62d6\u8fc7 [steps] \u683c(\u6b63\u6570\u624b\u6307\u5f80\u4e0a = \u524d\u8fdb),\u6bcf\u683c [itemHeight]\u3001\u518d\u4e58 [boost];\u8fd4\u56de\u624b\u6307\u5b9e\u9645\u8d70\u8fc7\u7684\u50cf\u7d20(\u5f80\u4e0a\u4e3a\u6b63),
     * \u62d6\u4e0d\u51fa\u53bb\u4e3a null\u3002\u624b\u6307\u843d\u5728\u8fd9\u4e00\u5217\u7684\u6a2a\u5411\u6b63\u4e2d,\u5f80\u4e0a\u62d6\u4ece\u8fd9\u4e00\u5217\u9760\u4e0b\u7684\u5730\u65b9\u8d77\u3001\u5f80\u4e0b\u62d6\u4ece\u9760\u4e0a\u7684\u5730\u65b9\u8d77,\u53ef\u4ee5\u62d6\u51fa\u8fd9\u4e00\u5217(\u624b\u6307\u6ca1\u62ac\u8d77,
     * \u6eda\u8f6e\u7167\u6837\u8ddf\u7740\u8d70),\u53ea\u5939\u5728\u5c4f\u5185\u3002
     */
    private suspend fun dragSteps(col: Column, r: Reading, steps: Int, itemHeight: Int, boost: Double, slow: Boolean): Int? {
        val h = itemHeight.coerceAtLeast(1)
        val x = r.items.map { it.centerX }.sorted().getOrNull(r.items.size / 2) ?: (col.left + col.right) / 2
        val top = r.items.minOfOrNull { it.centerY - h / 2 } ?: (col.mid - h / 2)
        val bottom = r.items.maxOfOrNull { it.centerY + h / 2 } ?: (col.mid + h / 2)
        val maxDrag = maxOf(bottom - top - h, h * MIN_DRAG_ROWS)
        var dragged = 0
        for (piece in WheelMath.drags(steps, h, maxDrag)) {
            val len = maxOf((abs(piece) * boost).roundToInt(), MIN_DRAG_PX)
            val up = piece > 0
            val y0 = (if (up) bottom - h / 2 else top + h / 2).coerceIn(maxOf(top + 1, 1), minOf(bottom - 1, height - 2).coerceAtLeast(maxOf(top + 1, 1)))
            val y1 = (if (up) y0 - len else y0 + len).coerceIn(1, height - 2)
            if (!drag(listOf(x.coerceIn(0, width - 1) to y0, x.coerceIn(0, width - 1) to y1), slow)) return null
            attempts++
            dragged += y0 - y1
            quiet(DRAG_QUIET_MS, DRAG_CAP_MS)
        }
        return dragged
    }

    /** \u5f80\u6eda\u8f6e\u91cc\u7684\u8f93\u5165\u6846\u5199\u503c\u5e76\u786e\u8ba4(\u5931\u53bb\u7126\u70b9\u65f6\u539f\u7248\u6eda\u8f6e\u6309\u5199\u8fdb\u53bb\u7684\u503c\u5b9a\u4e0b\u6765);\u56e0\u6b64\u5f39\u51fa\u7684\u8f93\u5165\u6cd5\u6536\u8d77\u6765\u3002 */
    private suspend fun typeInto(field: AccessibilityNodeInfo, value: String): Boolean {
        val imeBefore = imeShown()
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        val set = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        attempts++
        field.performAction(AccessibilityNodeInfo.ACTION_CLEAR_FOCUS)
        quiet(STEP_QUIET_MS, STEP_CAP_MS)
        if (!imeBefore && imeShown()) {
            back()
            quiet(STEP_QUIET_MS, STEP_CAP_MS)
        }
        return set
    }

    // ---------- \u8bfb ----------

    /**
     * \u505c\u7a33\u540e\u7684\u8bfb\u6570:\u6eda\u52a8\u3001\u62d6\u52a8\u4e4b\u540e\u6eda\u8f6e\u8fd8\u4f1a\u8f6c\u4e00\u4f1a\u513f\u3001\u5438\u9644\u5230\u6700\u8fd1\u7684\u4e00\u683c(\u539f\u7248\u6570\u5b57\u6eda\u8f6e\u4e00\u683c\u7684\u52a8\u753b\u7ea6 0.3 \u79d2),
     * \u4e5f\u4e0d\u4e00\u5b9a\u53d1\u65e0\u969c\u788d\u4e8b\u4ef6\u3002\u9694 [SETTLE_MS] \u8fde\u8bfb\u4e24\u6b21\u503c\u76f8\u540c\u624d\u7b97\u505c\u7a33,\u81f3\u591a\u8bfb [MAX_SETTLE_READS] \u6b21\u3002
     */
    private suspend fun settled(col: Column): Reading {
        var last = read(col)
        repeat(MAX_SETTLE_READS - 1) {
            delay(SETTLE_MS)
            val again = read(col)
            if (again.current == last.current) return again
            last = again
        }
        return last
    }

    private suspend fun read(col: Column): Reading {
        col.root.refresh()
        col.root.getBoundsInScreen(col.box)
        val found = treeItems(col)
        if (found.isNotEmpty()) {
            val h = WheelMath.itemHeight(found.map { it.centerY })
            val anchor = WheelMath.selectedIndex(found, col.mid, h)
            val items = if (anchor >= 0) WheelMath.column(found, anchor) else found
            val i = WheelMath.selectedIndex(items, col.mid, WheelMath.itemHeight(items.map { it.centerY }) ?: h)
            if (i >= 0) return Reading(items[i].text, items, i)
            // \u6ca1\u6709\u54ea\u4e00\u9879\u76d6\u4f4f\u4e2d\u7ebf:\u53ef\u80fd\u662f\u4e2d\u95f4\u90a3\u4e00\u683c\u6ca1\u62a5\u51fa\u6765(\u53ea\u62a5\u4e86\u4e0a\u4e0b\u4e24\u683c),\u6309\u4e0a\u4e0b\u7d27\u6328\u7740\u7684\u4e24\u9879\u63a8\u51fa\u4e2d\u95f4\u90a3\u4e00\u683c;
            // \u63a8\u4e0d\u51fa\u65f6\u9000\u56de\u79bb\u4e2d\u7ebf\u6700\u8fd1\u7684\u90a3\u4e00\u9879
            val below = items.indexOfFirst { it.centerY > col.mid }
            val mid = (if (below > 0) WheelMath.between(items[below - 1].text, items[below].text) else null) ?: run {
                val j = WheelMath.selected(items.map { it.centerY }, col.mid, WheelMath.itemHeight(items.map { it.centerY }) ?: h)
                return Reading(items.getOrNull(j)?.text, items, j)
            }
            val withMid = items.toMutableList().apply {
                add(below, WheelMath.Item(mid, (items[below - 1].centerX + items[below].centerX) / 2, col.mid, selected = true))
            }
            return Reading(mid, withMid, below)
        }
        // \u81ea\u5df1\u753b\u7684\u6eda\u8f6e:\u8ba4\u8fd9\u4e00\u5217\u91cc\u7684\u5b57
        val lines = ocr().orEmpty().mapNotNull { l ->
            val cx = px((l.bounds[0] + l.bounds[2]) / 2, width)
            val cy = px((l.bounds[1] + l.bounds[3]) / 2, height)
            if (!col.box.contains(cx, cy) || cx !in col.left..col.right || l.text.isBlank() || l.text.trim().length > MAX_ITEM_CHARS) null
            else WheelMath.Item(l.text.trim(), cx, cy)
        }.sortedBy { it.centerY }
        val i = WheelMath.selected(lines.map { it.centerY }, col.mid, WheelMath.itemHeight(lines.map { it.centerY }))
        return Reading(lines.getOrNull(i)?.text, lines, i)
    }

    /** \u8fd9\u4e00\u5217\u91cc\u770b\u5f97\u5230\u3001\u5e26\u5b57\u7684\u51e0\u9879(\u5f80\u4e0b\u627e\u51e0\u5c42),\u4ece\u4e0a\u5230\u4e0b;\u540c\u4e00\u9879\u4e0d\u91cd\u590d\u3002 */
    private fun treeItems(col: Column): List<WheelMath.Item> {
        val out = mutableListOf<WheelMath.Item>()
        val r = Rect()
        fun add(n: AccessibilityNodeInfo): Boolean {
            val label = itemLabel(n) ?: return false
            n.getBoundsInScreen(r)
            if (r.isEmpty || !col.box.contains(r.centerX(), r.centerY()) || r.centerX() !in col.left..col.right) return false
            if (out.none { it.text == label && abs(it.centerY - r.centerY()) < 4 }) out += WheelMath.Item(label, r.centerX(), r.centerY(), n.isSelected, r.height())
            return true
        }
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            for (i in 0 until n.childCount) {
                val c = n.getChild(i) ?: continue
                if (!c.isVisibleToUser) continue
                if (!add(c) && depth < MAX_DOWN) walk(c, depth + 1)
            }
        }
        if (col.root.childCount == 0) add(col.root) else walk(col.root, 0)
        return out.sortedBy { it.centerY }
    }

    /** \u4e00\u9879\u7684\u540d\u5b57;\u7cfb\u7edf\u5355\u72ec\u62a5\u7684\u72b6\u6001(stateDescription,\u5982\u300c\u5df2\u9009\u4e2d\u300d)\u82e5\u88ab\u62fc\u8fdb\u4e86\u540d\u5b57,\u5148\u62ff\u6389\u3002\u592a\u957f\u7684\u4e0d\u7b97\u4e00\u9879\u3002 */
    private fun itemLabel(n: AccessibilityNodeInfo): String? {
        var label = ScreenReader.ownLabel(n) ?: return null
        // stateDescription \u662f\u5b89\u5353 11 \u8d77\u624d\u6709\u7684;\u66f4\u65e9\u7684\u7cfb\u7edf\u6ca1\u6709\u5355\u72ec\u62a5\u7684\u72b6\u6001\u3002
        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) n.stateDescription?.toString()?.trim() else null
        if (!state.isNullOrEmpty() && label != state && label.contains(state)) {
            label = label.replace(state, "").trim { it.isWhitespace() || !it.isLetterOrDigit() }.ifEmpty { label }
        }
        return label.takeIf { it.length <= MAX_ITEM_CHARS }
    }

    // ---------- \u8ba4\u6eda\u8f6e ----------

    /**
     * \u80fd\u65e0\u969c\u788d\u6eda\u7684\u6eda\u8f6e:\u7ed9\u7684\u8282\u70b9\u81ea\u5df1\u3001\u5f80\u4e0a\u51e0\u5c42\u91cc\u80fd\u6eda\u7684\u90a3\u4e2a(\u7ed9\u7684\u662f\u6eda\u8f6e\u91cc\u7684\u4e00\u9879\u65f6),\u6216\u5f80\u4e0b\u627e\u5230\u7684;
     * \u5f80\u4e0a\u627e\u5230\u7684\u8981\u6a2a\u5411\u7f69\u7740\u7ed9\u7684\u90a3\u4e00\u9879\u7684\u6b63\u4e2d(\u6574\u9875\u7684\u6eda\u52a8\u533a\u7f69\u7740\u51e0\u4e2a\u5e76\u6392\u7684\u6eda\u8f6e,\u4e0d\u80fd\u62ff\u6765\u6eda)\u3002\u6ca1\u6709\u4e3a null\u3002
     */
    private fun scrollableWheel(start: AccessibilityNodeInfo, startBox: Rect): AccessibilityNodeInfo? {
        if (scrollable(start)) return start
        val r = Rect()
        var p = start.parent
        var depth = 0
        while (p != null && depth++ < MAX_UP) {
            if (scrollable(p)) {
                p.getBoundsInScreen(r)
                return p.takeIf { r.centerX() in startBox.left..startBox.right }
            }
            p = p.parent
        }
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(start) }
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 60) {
            val c = queue.removeFirst()
            if (scrollable(c)) return c
            for (i in 0 until c.childCount) c.getChild(i)?.let(queue::add)
        }
        return null
    }

    /**
     * \u8981\u8bfb\u7684\u90a3\u4e00\u5217\u3002\u7ed9\u7684\u662f\u6eda\u8f6e(\u80fd\u6eda\u7684)\u6216\u91cc\u9762\u88c5\u7740\u51e0\u9879:\u5c31\u662f\u5b83\u3002\u7ed9\u7684\u662f\u4e00\u9879(\u81ea\u5df1\u753b\u7684\u6eda\u8f6e\u5e38\u8fd9\u6837):
     * \u5f80\u4e0a\u627e\u6700\u8fd1\u7684\u3001\u91cc\u9762\u548c\u5b83\u6a2a\u5411\u5bf9\u9f50\u7684\u9879\u4e0d\u5c11\u4e8e\u4e09\u9879\u7684\u90a3\u4e00\u5c42,\u53ea\u8ba4\u6a2a\u5411\u548c\u5b83\u5bf9\u9f50\u7684\u9879,\u6240\u4ee5\u65c1\u8fb9\u7684\u6eda\u8f6e\u4e0d\u7b97\u8fdb\u6765\u3002
     */
    private fun columnOf(start: AccessibilityNodeInfo, startBox: Rect, wheel: AccessibilityNodeInfo?): Column {
        val ownHeight = startBox.height().coerceAtLeast(1)
        if (wheel != null && wheel != start && Rect().also(wheel::getBoundsInScreen).let { it.width() <= startBox.width() * 2 }) {
            // \u7ed9\u7684\u662f\u6eda\u8f6e\u91cc\u7684\u4e00\u9879\u3001\u6eda\u8f6e\u5c31\u8fd9\u4e00\u5217\u5bbd:\u8bfb\u6574\u4e2a\u6eda\u8f6e
            val box = Rect().also(wheel::getBoundsInScreen)
            return Column(wheel, box, box.left, box.right, startBox.centerY(), ownHeight)
        }
        if (start.childCount > 0) {
            val own = Column(start, Rect(startBox), startBox.left, startBox.right, startBox.centerY(), startBox.height() / ASSUMED_ROWS)
            if (treeItems(own).size >= 2) return own
        }
        var best: Column? = null
        var p = start.parent
        var depth = 0
        while (p != null && depth++ < MAX_UP) {
            val box = Rect().also(p::getBoundsInScreen)
            val c = Column(p, box, startBox.left, startBox.right, startBox.centerY(), ownHeight)
            val n = treeItems(c).size
            if (n >= 3) return c
            if (n >= 2 && best == null) best = c
            p = p.parent
        }
        return best ?: Column(start, Rect(startBox), startBox.left, startBox.right, startBox.centerY(), ownHeight)
    }

    private fun scrollable(n: AccessibilityNodeInfo): Boolean = n.isScrollable || canStep(n)

    private fun canStep(n: AccessibilityNodeInfo): Boolean = n.actionList.any {
        it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
    }

    /** \u6eda\u8f6e\u81ea\u5df1\u6216\u91cc\u9762\u4e00\u5c42\u7684\u8f93\u5165\u6846(\u539f\u7248\u6570\u5b57\u6eda\u8f6e\u4e2d\u95f4\u90a3\u4e00\u683c\u5c31\u662f)\u3002 */
    private fun editableOf(wheel: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (wheel.isEditable) return wheel
        for (i in 0 until wheel.childCount) {
            val c = wheel.getChild(i) ?: continue
            if (c.isEditable && c.isVisibleToUser) return c
        }
        return null
    }

    private fun px(n: Int, size: Int) = (n * (size - 1) / 999.0).roundToInt()

    private fun outcome(reached: Boolean, value: String?, from: String?, method: String, error: String? = null) =
        WheelOutcome(reached, WheelMath.clean(value), WheelMath.clean(from), attempts, method, if (reached) null else error ?: "not_reached")

    private companion object {
        const val MAX_STEPS = 80
        const val MAX_UP = 5
        const val MAX_DOWN = 4
        /** \u4e00\u9879\u7684\u540d\u5b57\u5e38\u5e26\u7740\u72b6\u6001\u8bcd(\u300c\u5df2\u9009\u4e2d\uff0c21\u300d\u300cSelected, 21\u300d),\u653e\u5bbd\u4e00\u4e9b\u3002 */
        const val MAX_ITEM_CHARS = 24
        /** \u4e00\u683c\u591a\u9ad8\u4f30\u4e0d\u51fa\u6765\u65f6\u6309\u4e00\u5c4f\u4e94\u884c\u7b97\u3002 */
        const val ASSUMED_ROWS = 5
        /** \u4e00\u6b21\u62d6\u81f3\u5c11\u80fd\u62d6\u8fd9\u4e48\u591a\u683c(\u5217\u8868\u53ea\u8bfb\u5230\u4e00\u4e24\u9879\u65f6\u4e5f\u62d6\u5f97\u5f00)\u3001\u81f3\u5c11\u8fd9\u4e48\u591a\u50cf\u7d20(\u62d6\u5f97\u592a\u77ed\u4f1a\u88ab\u5f53\u6210\u70b9\u6309)\u3002 */
        const val MIN_DRAG_ROWS = 3
        const val MIN_DRAG_PX = 48
        /** \u5224\u505c\u7a33:\u9694\u8fd9\u4e48\u4e45\u8fde\u8bfb\u4e24\u6b21\u503c\u76f8\u540c;\u81f3\u591a\u8bfb\u51e0\u6b21;\u8bfb\u5230\u76ee\u6807\u540e\u505c\u7a33\u4e86\u5374\u4e0d\u5bf9,\u81f3\u591a\u518d\u63a5\u7740\u8f6c\u51e0\u6b21\u3002 */
        const val SETTLE_MS = 350L
        const val MAX_SETTLE_READS = 5
        const val MAX_RECHECKS = 2
        const val STEP_QUIET_MS = 150L
        const val STEP_CAP_MS = 700L
        const val DRAG_QUIET_MS = 300L
        const val DRAG_CAP_MS = 1_500L
    }
}
