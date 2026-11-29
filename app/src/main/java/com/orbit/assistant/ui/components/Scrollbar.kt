package com.orbit.assistant.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.delay

/**
 * \u7ed9\u7ad6\u5411\u7684\u61d2\u52a0\u8f7d\u5217\u8868\u753b\u4e00\u6761\u7ec6\u6eda\u52a8\u6761:\u8d34\u5728\u53f3\u8fb9,\u957f\u77ed\u53cd\u6620\u770b\u5f97\u89c1\u7684\u90e8\u5206\u5360\u6574\u4e2a\u5217\u8868\u7684\u591a\u5c11,\u4f4d\u7f6e\u53cd\u6620\u6eda\u5230\u54ea\u3002
 * \u5217\u8868\u653e\u5f97\u4e0b\u65f6\u4e0d\u753b;\u6eda\u52a8\u65f6\u548c\u5185\u5bb9\u521a\u53d8\u5316\u65f6\u51fa\u73b0,\u505c\u4e0b\u6765\u4e00\u4f1a\u513f\u540e\u6de1\u51fa\u3002\u753b\u5728\u5185\u5bb9\u4e0a\u9762,\u4e0d\u5360\u5e03\u5c40\u3002
 * \u603b\u957f\u6309\u5df2\u663e\u793a\u90a3\u51e0\u9879\u7684\u5e73\u5747\u9ad8\u5ea6\u4f30\u7b97,\u5404\u9879\u9ad8\u5ea6\u5dee\u5f97\u4e0d\u5927\u65f6\u8db3\u591f\u51c6\u3002
 */
@Composable
fun Modifier.lazyListScrollbar(
    state: LazyListState,
    color: Color = OrbitTheme.colors.ink3,
    width: Dp = 3.dp,
    edge: Dp = 2.dp,
): Modifier {
    val scrolling = state.isScrollInProgress
    val count = state.layoutInfo.totalItemsCount
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(scrolling, count) {
        if (scrolling) {
            shown = true
        } else {
            delay(IDLE_MS)
            shown = false
        }
    }
    val alpha by animateFloatAsState(if (shown) THUMB_ALPHA else 0f, tween(if (shown) 120 else 400), label = "scrollbar")
    return drawWithContent {
        drawContent()
        if (alpha <= 0f) return@drawWithContent
        val info = state.layoutInfo
        val items = info.visibleItemsInfo
        if (items.isEmpty()) return@drawWithContent
        val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
        val average = items.sumOf { it.size }.toFloat() / items.size
        val total = average * info.totalItemsCount
        if (viewport <= 0f || total <= viewport + 1f) return@drawWithContent
        val w = width.toPx()
        val thumb = (viewport * viewport / total).coerceAtLeast(MIN_THUMB.toPx()).coerceAtMost(viewport)
        val scrolled = state.firstVisibleItemIndex * average + state.firstVisibleItemScrollOffset
        val y = (scrolled / (total - viewport)).coerceIn(0f, 1f) * (viewport - thumb)
        drawRoundRect(
            color, Offset(size.width - w - edge.toPx(), y), Size(w, thumb), CornerRadius(w / 2), alpha = alpha,
        )
    }
}

private const val IDLE_MS = 900L
private const val THUMB_ALPHA = 0.55f
private val MIN_THUMB = 24.dp
