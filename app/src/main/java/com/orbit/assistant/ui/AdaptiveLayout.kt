package com.orbit.assistant.ui

/** \u5168\u90e8\u4f7f\u7528\u7a97\u53e3\u5185\u5bb9\u533a\u57df\u5185\u7684 dp\uff1b\u4e0d\u4f9d\u8d56\u8bbe\u5907\u578b\u53f7\u3001\u5c4f\u5e55\u65b9\u5411\u6216 Android Rect\uff0c\u65b9\u4fbf\u9a8c\u8bc1\u8fb9\u754c\u3002 */
internal data class PaneBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

internal data class FoldObstacle(val bounds: PaneBounds, val vertical: Boolean)

internal data class AdaptiveLayout(
    val content: PaneBounds,
    val navigationWidth: Float = 0f,
    val hingeGap: Float = 0f,
    val fixedNavigation: Boolean = false,
) {
    val hasNavigation get() = navigationWidth > 0f
}

/**
 * 640dp \u8d77\u5e38\u9a7b 280dp \u4fa7\u680f\uff0c840dp \u8d77\u4fa7\u680f\u52a0\u5bbd\u5230 304dp\u3002\u7ad6\u6298\u5c4f\u6309\u771f\u5b9e\u94f0\u94fe\u5206\u680f\u3002
 * \u81f3\u5c11\u7ed9\u5217\u8868 280dp\u3001\u804a\u5929 360dp\uff0c\u517c\u987e\u5c55\u5f00\u540e\u4ecd\u4e0d\u8db3 840dp \u7684\u6298\u53e0\u5c4f\u3002
 * \u6a2a\u5411\u6298\u75d5\u3001\u591a\u4e2a\u94f0\u94fe\u6216\u4efb\u610f\u4e00\u680f\u592a\u7a84\u65f6\uff0c\u9009\u62e9\u6700\u5927\u7684\u5b8c\u6574\u533a\u57df\uff1b\u540c\u9762\u79ef\u4f18\u5148\u5de6\u4fa7/\u4e0a\u4fa7\u3002
 * \u975e\u5206\u9694\u3001\u65e0\u906e\u6321\u7684\u5e73\u5c55\u6298\u75d5\u7531\u8c03\u7528\u65b9\u8fc7\u6ee4\uff0c\u4e0d\u5e94\u6d6a\u8d39\u53ef\u7528\u7a7a\u95f4\u3002
 */
internal fun adaptiveLayout(width: Float, height: Float, folds: List<FoldObstacle>, navigation: Boolean): AdaptiveLayout {
    val full = PaneBounds(0f, 0f, width.coerceAtLeast(0f), height.coerceAtLeast(0f))
    val relevant = folds.filter { fold ->
        val b = fold.bounds
        if (fold.vertical) b.left < width && b.right > 0 && b.bottom > 0 && b.top < height
        else b.top < height && b.bottom > 0 && b.right > 0 && b.left < width
    }
    if (navigation && relevant.size == 1) {
        val fold = relevant.single()
        val b = fold.bounds
        if (fold.vertical && b.left >= 280f && width - b.right >= 360f && height >= 480f) {
            return AdaptiveLayout(full, b.left, (b.right - b.left).coerceAtLeast(0f), fixedNavigation = true)
        }
    }
    var panes = listOf(full)
    for (fold in relevant) {
        val b = fold.bounds
        panes = panes.flatMap { p ->
            if (b.left >= p.right || b.right <= p.left || b.top >= p.bottom || b.bottom <= p.top) listOf(p)
            else if (fold.vertical) listOf(
                p.copy(right = b.left.coerceIn(p.left, p.right)),
                p.copy(left = b.right.coerceIn(p.left, p.right)),
            ) else listOf(
                p.copy(bottom = b.top.coerceIn(p.top, p.bottom)),
                p.copy(top = b.bottom.coerceIn(p.top, p.bottom)),
            )
        }
    }
    val pane = panes.maxByOrNull { it.width * it.height } ?: full
    val navWidth = when {
        !navigation || pane.height < 480f || pane.width < 640f -> 0f
        pane.width < 840f -> 280f
        else -> 304f
    }
    return AdaptiveLayout(pane, navWidth)
}

internal const val SplitHandleWidth = 16f
internal fun splitNavigationWidth(layout: AdaptiveLayout, requested: Float?): Float =
    if (!layout.hasNavigation || layout.fixedNavigation) layout.navigationWidth
    else (requested ?: layout.navigationWidth).coerceIn(280f, (layout.content.width - 320f - SplitHandleWidth).coerceAtLeast(280f))
