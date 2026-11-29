package com.orbit.assistant.capsule

import com.orbit.assistant.cap.phone.a11y.OverlayArea
import kotlin.math.roundToInt

enum class DockSide { Left, Right }

/** \u80f6\u56ca\u505c\u5728\u54ea:[side] \u8d34\u54ea\u4e00\u8fb9,[fraction] \u662f\u9ad8\u5ea6\u5728\u53ef\u6446\u8303\u56f4\u91cc\u7684\u6bd4\u4f8b(0 \u6700\u4e0a,1 \u6700\u4e0b),\u6309\u6bd4\u4f8b\u8bb0,\u8f6c\u5c4f\u540e\u7167\u6837\u6446\u56de\u539f\u5904\u3002 */
data class CapsuleDock(val side: DockSide = DockSide.Right, val fraction: Float = 0f)

/**
 * \u80f6\u56ca\u7a97\u53e3\u80fd\u6446\u7684\u8303\u56f4,\u90fd\u662f\u7a97\u53e3\u5750\u6807(\u50cf\u7d20,\u7a97\u53e3\u542b\u56db\u5468\u7559\u7ed9\u9634\u5f71\u7684\u8fb9):\u505c\u9760\u65f6\u7a97\u53e3\u5de6\u8fb9\u5728 [left],\u6216\u53f3\u8fb9\u5728 [right];
 * \u4e0a\u4e0b\u5728 [top]..[bottom] \u4e4b\u95f4(\u907f\u5f00\u72b6\u6001\u680f\u3001\u5218\u6d77\u548c\u5e95\u90e8\u624b\u52bf\u6761)\u3002\u62d6\u52a8\u65f6\u5de6\u53f3\u53ef\u4ee5\u4e00\u76f4\u62d6\u5230 [edgeLeft]..[edgeRight]
 * (\u770b\u5f97\u89c1\u7684\u80f6\u56ca\u8d34\u5230\u5c4f\u5e55\u8fb9)\u3002
 */
data class DockArea(
    val width: Int, val left: Int, val top: Int, val right: Int, val bottom: Int,
    val edgeLeft: Int, val edgeRight: Int,
) {
    /**
     * \u8f93\u5165\u6cd5\u5f39\u51fa\u65f6(\u4e0a\u8fb9\u5728 [imeTop],\u5c4f\u5e55\u5750\u6807)\u53ef\u6446\u7684\u8303\u56f4\u6536\u5230\u5b83\u4e0a\u9762,\u770b\u5f97\u89c1\u7684\u90e8\u5206\u79bb\u5b83 [gap];[room] \u662f\u9634\u5f71\u8fb9\u3002
     * \u6ca1\u5f39\u51fa([imeTop] \u4e3a null)\u65f6\u4e0d\u53d8\u3002
     */
    fun above(imeTop: Int?, gap: Int, room: Int): DockArea =
        if (imeTop == null) this else copy(bottom = minOf(bottom, imeTop - gap + room).coerceAtLeast(top))

    companion object {
        /**
         * \u4ece\u5c4f\u5e55\u548c\u7cfb\u7edf\u680f\u7b97\u51fa\u6765:\u505c\u9760\u65f6\u770b\u5f97\u89c1\u7684\u80f6\u56ca\u79bb\u5c4f\u5e55\u5de6\u53f3\u8fb9 [margin]\u3001\u79bb\u72b6\u6001\u680f\u548c\u5e95\u90e8\u624b\u52bf\u6761 [gap];
         * [room] \u662f\u7a97\u53e3\u91cc\u7559\u7ed9\u9634\u5f71\u7684\u90a3\u5708\u8fb9\u3002
         */
        fun of(area: OverlayArea, margin: Int, gap: Int, room: Int) = DockArea(
            width = area.width,
            left = area.insetLeft + margin - room,
            top = area.insetTop + gap - room,
            right = area.width - area.insetRight - margin + room,
            bottom = area.height - area.insetBottom - gap + room,
            edgeLeft = area.insetLeft - room,
            edgeRight = area.width - area.insetRight + room,
        )
    }
}

/** \u62d6\u52a8\u3001\u8d34\u8fb9\u3001\u6309\u6bd4\u4f8b\u6446\u9ad8\u5ea6\u7684\u7b97\u6cd5(\u7eaf\u51fd\u6570,\u50cf\u7d20)\u3002 */
object CapsuleDocking {
    /** \u9ad8\u4e3a [h] \u7684\u7a97\u53e3\u6309 [fraction] \u6446\u65f6\u7684\u4e0a\u8fb9\u3002 */
    fun y(fraction: Float, area: DockArea, h: Int): Int = area.top + (fraction.coerceIn(0f, 1f) * range(area, h)).roundToInt()

    /**
     * \u8fd9\u4e00\u8f6e\u8f93\u5165\u6cd5\u5f39\u51fa\u671f\u95f4\u6446\u5361\u7247\u7528\u7684\u4e0a\u8fb9:\u4e0a\u8fb9\u8d8a\u5c0f,\u952e\u76d8\u8d8a\u9ad8(\u62fc\u97f3\u5019\u9009\u884c\u3001\u5de5\u5177\u680f\u591a\u51fa\u6765\u4e00\u884c)\u3002
     * \u53d8\u9ad8\u65f6\u9a6c\u4e0a\u8ddf,\u5361\u7247\u4e0b\u6cbf\u4e0d\u4f1a\u88ab\u8f93\u5165\u6cd5\u76d6\u4f4f;\u53d8\u77ee\u65f6\u53ea\u6709\u4e00\u4e0b\u77ee\u8fc7 [jump](\u6362\u4e86\u8868\u60c5\u9762\u677f\u8fd9\u7c7b)\u624d\u8ddf,
     * \u5019\u9009\u884c\u591a\u4e00\u884c\u5c11\u4e00\u884c\u4e0d\u8ddf,\u5361\u7247\u5c31\u4e0d\u8ddf\u7740\u53cd\u590d\u53d8\u9ad8\u77ee\u3002\u8f93\u5165\u6cd5\u6536\u8d77([top] \u4e3a null)\u65f6\u6e05\u6389,\u4e0b\u6b21\u91cd\u65b0\u8bb0\u3002
     */
    fun tallestImeTop(seen: Int?, top: Int?, jump: Int): Int? = when {
        top == null -> null
        seen == null -> top
        top <= seen -> top
        top - seen > jump -> top
        else -> seen
    }

    /** \u4e0a\u8fb9\u5728 [y] \u65f6\u7684\u9ad8\u5ea6\u6bd4\u4f8b\u3002 */
    fun fraction(y: Int, area: DockArea, h: Int): Float {
        val r = range(area, h)
        return if (r == 0) 0f else ((y - area.top).toFloat() / r).coerceIn(0f, 1f)
    }

    /** \u9ad8\u4e3a [h] \u7684\u7a97\u53e3(\u5361\u7247\u6bd4\u80f6\u56ca\u9ad8)\u4ece [y] \u5f80\u4e0b\u653e\u4e0d\u4e0b\u65f6\u5f80\u4e0a\u632a,\u4e0d\u8d8a\u8fc7\u72b6\u6001\u680f\u548c\u5e95\u90e8\u3002 */
    fun fitY(y: Int, area: DockArea, h: Int): Int = y.coerceIn(area.top, maxOf(area.top, area.bottom - h))

    /** \u62d6\u52a8\u4e2d\u7a97\u53e3\u7684\u5de6\u8fb9:\u6700\u591a\u8ba9\u770b\u5f97\u89c1\u7684\u80f6\u56ca\u8d34\u5230\u5c4f\u5e55\u8fb9\u3002 */
    fun dragX(x: Int, area: DockArea, w: Int): Int = x.coerceIn(area.edgeLeft, maxOf(area.edgeLeft, area.edgeRight - w))

    /** \u505c\u9760\u5728 [side] \u65f6\u7a97\u53e3\u7684\u5de6\u8fb9\u3002 */
    fun dockedX(side: DockSide, area: DockArea, w: Int): Int = if (side == DockSide.Left) area.left else area.right - w

    /** \u505c\u9760\u5728 [side] \u65f6\u79bb\u90a3\u6761\u8fb9\u7684\u8ddd\u79bb(\u7a97\u53e3\u6309\u5de6\u8fb9\u6216\u53f3\u8fb9\u5bf9\u9f50\u65f6\u7684 x)\u3002 */
    fun edgeOffset(side: DockSide, area: DockArea): Int = if (side == DockSide.Left) area.left else area.width - area.right

    /**
     * \u677e\u624b:[x] \u662f\u7a97\u53e3\u5de6\u8fb9,[y] \u662f\u7a97\u53e3\u4e0a\u8fb9\u3002\u4e2d\u7ebf\u5728\u5c4f\u5e55\u5de6\u534a\u8fb9\u8d34\u5de6\u8fb9,\u5426\u5219\u8d34\u53f3\u8fb9\u3002
     * \u9ad8\u5ea6\u6bd4\u4f8b\u59cb\u7ec8\u6309\u6ca1\u8ba9\u8f93\u5165\u6cd5\u7684 [fractionArea] \u8bb0\u4e0b;[area] \u662f\u6b64\u523b\u5b9e\u9645\u53ef\u62d6\u7684\u8303\u56f4(\u53ef\u80fd\u5df2\u6536\u5230\u8f93\u5165\u6cd5\u4e0a\u9762)\u3002
     * \u8fd9\u6837\u540e\u7eed place \u4e5f\u6309\u5b8c\u6574\u533a\u57df\u8fd8\u539f\u65f6,\u5148\u5f97\u5230\u7684\u6b63\u662f\u8fd9\u6b21\u677e\u624b\u9ad8\u5ea6,\u518d\u6309\u5f53\u524d\u8f93\u5165\u6cd5\u8303\u56f4\u5939\u4f4f,\u4e0d\u4f1a\u4e8c\u6b21\u504f\u79fb\u3002
     */
    fun release(x: Int, y: Int, w: Int, h: Int, area: DockArea, fractionArea: DockArea = area): CapsuleDock {
        val side = if (x + w / 2 < area.width / 2) DockSide.Left else DockSide.Right
        return CapsuleDock(side, fraction(fitY(y, area, h), fractionArea, h))
    }

    private fun range(area: DockArea, h: Int) = maxOf(0, area.bottom - area.top - h)
}

/**
 * \u5c55\u5f00\u7684\u5361\u7247\u6446\u5728\u54ea\u3001\u591a\u9ad8(\u7eaf\u51fd\u6570,\u50cf\u7d20):\u5361\u7247\u5f88\u5bbd,\u5de6\u53f3\u5c45\u4e2d\u3001\u53ea\u4e0a\u4e0b\u62d6\u3002\u5bf9\u8bdd\u5361\u7247\u56fa\u5b9a [maxHeight] \u9ad8;\u4efb\u52a1\u5361\u7247\u6309\u5185\u5bb9\u9ad8,
 * \u6700\u591a\u4e5f\u662f [maxHeight],\u8d85\u8fc7\u7684\u5728\u91cc\u9762\u6eda\u3002\u4f4d\u7f6e\u6309\u5361\u7247\u7684\u4e0a\u8fb9\u8bb0:\u4e0a\u8fb9\u5728\u53ef\u6446\u8303\u56f4\u91cc\u7684\u6bd4\u4f8b([release]),\u548c\u80f6\u56ca\u5206\u5f00\u8bb0;
 * \u4e0a\u8fb9\u80fd\u6446\u7684\u8303\u56f4\u6309\u6700\u9ad8\u7684\u5361\u7247(\u7a97\u53e3\u9ad8 [full],\u5373 [maxHeight] \u52a0\u4e0a\u4e0b\u9634\u5f71\u8fb9)\u7b97,\u6240\u4ee5\u9ad8\u77ee\u4e0d\u540c\u7684\u5361\u7247\u6309\u540c\u4e00\u4e2a\u6bd4\u4f8b\u4e0a\u8fb9\u5bf9\u9f50,
 * \u6362\u5361\u7247\u65f6\u4e0a\u8fb9\u4e0d\u52a8\u3001\u5f80\u4e0b\u957f\u6216\u7f29;\u5f80\u4e0b\u653e\u4e0d\u4e0b(\u5e95\u90e8\u624b\u52bf\u6761\u3001\u8f93\u5165\u6cd5)\u65f6\u5f80\u4e0a\u632a\u5230\u521a\u597d\u653e\u4e0b\u3002\u8f6c\u5c4f\u540e\u6309\u6bd4\u4f8b\u6446\u56de\u3002
 */
object CardDocking {
    /** \u5361\u7247\u6700\u9ad8\u5360\u5c4f\u5e55\u9ad8\u5ea6\u7684\u6bd4\u4f8b\u3002 */
    const val SHARE = 0.58f
    /** \u6ca1\u8bb0\u8fc7\u65f6\u5361\u7247\u4e0a\u8fb9\u7684\u6bd4\u4f8b:\u6700\u9ad8\u7684\u5361\u7247\u6446\u5728\u53ef\u6446\u8303\u56f4\u7684\u6b63\u4e2d\u3002 */
    const val DEFAULT_FRACTION = 0.5f

    /**
     * \u770b\u5f97\u89c1\u7684\u5361\u7247\u6700\u9ad8\u591a\u9ad8(\u5bf9\u8bdd\u5361\u7247\u5c31\u662f\u8fd9\u4e48\u9ad8):\u5c4f\u5e55\u9ad8 [screenHeight] \u7684 [SHARE],\u4f46\u4e0d\u8d85\u8fc7 [area] \u91cc\u653e\u5f97\u4e0b\u7684
     * (\u4e0a\u4e0b\u5404\u8ba9\u51fa\u9634\u5f71\u8fb9 [room]);\u8f93\u5165\u6cd5\u5f39\u51fa\u65f6 [area] \u5df2\u6536\u5230\u5b83\u4e0a\u9762,\u5361\u7247\u8ddf\u7740\u53d8\u77ee,\u4e2d\u95f4\u90a3\u6bb5\u7f29,\u8f93\u5165\u6846\u4ecd\u770b\u5f97\u89c1\u3002
     */
    fun maxHeight(screenHeight: Int, area: DockArea, room: Int): Int =
        minOf((screenHeight * SHARE).roundToInt(), area.bottom - area.top - 2 * room).coerceAtLeast(0)

    /**
     * \u6309\u6bd4\u4f8b [fraction] \u6446\u3001\u9ad8\u4e3a [h] \u7684\u5361\u7247\u7a97\u53e3\u7684\u4e0a\u8fb9:\u5148\u5728\u6ca1\u8ba9\u8f93\u5165\u6cd5\u7684\u8303\u56f4 [base] \u91cc\u6309\u6700\u9ad8\u7684\u5361\u7247(\u7a97\u53e3\u9ad8 [full])\u5b9a\u4e0a\u8fb9,
     * \u518d\u632a\u8fdb\u6b64\u523b\u7684\u8303\u56f4 [area](\u5f80\u4e0b\u653e\u4e0d\u4e0b\u5c31\u5f80\u4e0a\u632a)\u3002
     */
    fun y(fraction: Float, base: DockArea, area: DockArea, full: Int, h: Int): Int =
        CapsuleDocking.fitY(base.top + (fraction.coerceIn(0f, 1f) * topRange(base, full)).roundToInt(), area, h)

    /** \u62d6\u7740\u6807\u9898\u680f\u65f6\u7a97\u53e3\u7684\u4e0a\u8fb9:\u624b\u6307\u79fb\u4e86 [dy],\u4e0a\u8fb9\u4e0d\u51fa [base] \u91cc\u80fd\u6446\u7684\u8303\u56f4,\u6574\u5f20\u4e0d\u51fa [area]\u3002 */
    fun dragY(startY: Int, dy: Float, base: DockArea, area: DockArea, full: Int, h: Int): Int =
        CapsuleDocking.fitY(minOf(startY + dy.roundToInt(), base.top + topRange(base, full)), area, h)

    /** \u677e\u624b\u65f6\u8bb0\u4e0b\u7684\u4e0a\u8fb9\u6bd4\u4f8b(\u6309\u6ca1\u8ba9\u8f93\u5165\u6cd5\u7684\u8303\u56f4 [base] \u7b97,\u8f93\u5165\u6cd5\u6536\u8d77\u540e\u8fd8\u5728\u539f\u5904)\u3002 */
    fun release(y: Int, base: DockArea, full: Int): Float {
        val r = topRange(base, full)
        return if (r == 0) 0f else ((y - base.top).toFloat() / r).coerceIn(0f, 1f)
    }

    /** \u4e0a\u8fb9\u80fd\u632a\u591a\u8fdc:\u6700\u9ad8\u7684\u5361\u7247\u4ece\u9876\u5230\u5e95\u3002 */
    private fun topRange(base: DockArea, full: Int) = maxOf(0, base.bottom - base.top - full)
}
