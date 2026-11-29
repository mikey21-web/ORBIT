package com.orbit.assistant.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitMotion
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme

/**
 * \u5217\u8868\u4e0a\u6ed1\u8131\u79bb\u672b\u5c3e\u540e\u6d6e\u51fa\u7684\u5706\u5f62\u78e8\u7802\u73bb\u7483\u300c\u56de\u5230\u5e95\u90e8\u300d\u6309\u94ae\u3002
 */
@Composable
fun ScrollToBottomButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = null,
    reduceMotion: Boolean = OrbitTheme.reduceMotion,
    buttonSize: Dp = OrbitSize.IconButton,
    iconSize: Dp = 20.dp,
    tag: String = "scroll-to-bottom",
) {
    val c = OrbitTheme.colors
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reduceMotion) fadeIn(tween(150)) else fadeIn(tween(180)) + scaleIn(tween(180, easing = OrbitMotion.Decelerate), initialScale = 0.85f),
        exit = if (reduceMotion) fadeOut(tween(120)) else fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f),
    ) {
        val label = stringResource(R.string.chat_scroll_to_bottom)
        GlassSurface(
            modifier = Modifier.size(buttonSize).testTag(tag),
            backdrop = backdrop,
            shape = CircleShape,
        ) {
            Box(
                Modifier.fillMaxSize().clip(CircleShape)
                    .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(OrbitIcons.Down, label, Modifier.size(iconSize), tint = c.ink)
            }
        }
    }
}

private const val END_OFFSET = 1_000_000
private const val PRE_JUMP_ITEM_GAP = 25
private const val PRE_JUMP_KEEP_ITEMS = 10
private const val APPROACH_RATE = 8.5f
private const val RAMP_SECONDS = 0.07f

/**
 * \u8fde\u7eed\u5e73\u6ed1\u6eda\u56de\u5217\u8868\u771f\u6b63\u7684\u672b\u5c3e\uff1a
 * \u4e0d\u7ecf\u8fc7\u300c\u5148\u505c\u5728\u6700\u540e\u4e00\u9879\u9876\u90e8\u3001\u518d\u4e8c\u6b21\u8865\u6eda\u5230\u5e95\u90e8\u300d\u7684\u5206\u6bb5\u8df3\u8f6c\uff0c\u5168\u7a0b\u5728\u540c\u4e00\u5e27\u5faa\u73af\u91cc\u5e73\u6ed1\u52a0\u901f\u5e76\u51cf\u901f\u843d\u5230\u5e95\u90e8\u8fb9\u7f18\u3002
 */
internal suspend fun scrollListToBottom(listState: LazyListState, density: Density, reduceMotion: Boolean) {
    val initialLayout = listState.layoutInfo
    val initialEnd = initialLayout.totalItemsCount - 1
    if (initialEnd < 0 || !listState.canScrollForward) return
    if (reduceMotion) {
        listState.scrollToItem(initialEnd, END_OFFSET)
        return
    }
    val lastVisibleIndex = initialLayout.visibleItemsInfo.lastOrNull()?.index ?: 0
    // \u53ea\u6709\u8ddd\u79bb\u7279\u522b\u8fdc\uff08\u8d85\u8fc7 25 \u6761\uff09\u65f6\u5148\u4e00\u6b21\u6027\u8df3\u5230\u8fd1\u5904\uff0c\u907f\u514d\u8d85\u957f\u5386\u53f2\u6eda\u597d\u51e0\u79d2\uff1b\u6b63\u5e38\u7ffb\u770b\u5168\u7a0b\u8fde\u7eed\u6ed1\u52a8\u3002
    if (initialEnd - lastVisibleIndex > PRE_JUMP_ITEM_GAP) {
        listState.scrollToItem((initialEnd - PRE_JUMP_KEEP_ITEMS).coerceAtLeast(0))
    }
    val minSpeedPx = with(density) { 420.dp.toPx() }
    val maxSpeedPx = with(density) { 9000.dp.toPx() }
    listState.scroll {
        var lastNanos = withFrameNanos { it }
        var elapsed = 0f
        while (listState.canScrollForward) {
            val now = withFrameNanos { it }
            val dt = ((now - lastNanos) / 1e9f).coerceIn(0.001f, 0.05f)
            lastNanos = now
            elapsed += dt
            val layout = listState.layoutInfo
            val end = layout.totalItemsCount - 1
            if (end < 0) break
            val viewportBottom = layout.viewportEndOffset - layout.afterContentPadding
            val tail = layout.visibleItemsInfo.firstOrNull { it.index == end }
            val targetRemaining = if (tail != null) {
                (tail.offset + tail.size - viewportBottom).toFloat().coerceAtLeast(0f)
            } else {
                val items = layout.visibleItemsInfo
                val lastVisible = items.lastOrNull()
                val avgSize = if (items.isEmpty()) 200f else items.sumOf { it.size }.toFloat() / items.size
                val hiddenTail = lastVisible?.let { (it.offset + it.size - viewportBottom).coerceAtLeast(0) } ?: 0
                val remainingItems = (end - (lastVisible?.index ?: 0)).coerceAtLeast(1)
                (hiddenTail + remainingItems * avgSize).coerceAtLeast((viewportBottom - layout.viewportStartOffset) * 0.5f)
            }
            if (tail != null && targetRemaining <= 0.5f) {
                if (targetRemaining > 0f) scrollBy(targetRemaining)
                break
            }
            val ramp = (elapsed / RAMP_SECONDS).coerceIn(0.12f, 1f)
            val speed = (targetRemaining * APPROACH_RATE).coerceIn(minSpeedPx, maxSpeedPx) * ramp
            val step = (speed * dt).coerceAtMost(targetRemaining)
            val consumed = scrollBy(step)
            if (consumed <= 0.1f && !listState.canScrollForward) break
        }
    }
}
