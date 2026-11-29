@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.orbit.assistant.chat.ui

import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DragScope
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.theme.OrbitMotion
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.max

internal const val CHAT_DRAWER_OPEN_FRACTION = 0.4f
private const val MIN_FLING_FRACTION = 0.15f

/** Material \u62bd\u5c49\u6ca1\u6709\u53ef\u914d\u7f6e\u7684\u8ddd\u79bb\u9608\u503c;\u4fdd\u7559\u540c\u6837\u7684\u951a\u70b9\u62d6\u52a8,\u4ee5\u5c55\u5f00\u884c\u7a0b\u7684 40% \u4e3a\u5206\u754c\u3002 */
@Stable
internal class ChatDrawerState(initial: DrawerValue, density: Density) {
    var density by mutableStateOf(density)
    var widthPx by mutableIntStateOf(0)
        private set
    val drag: AnchoredDraggableState<DrawerValue> = AnchoredDraggableState(
        initialValue = initial,
        positionalThreshold = { distance ->
            // Foundation \u4f1a\u5728\u62d6\u52a8\u4e2d\u9014\u66f4\u65b0 currentValue\u3002\u53cd\u5411\u8ddd\u79bb\u987b\u7528 60%,
            // \u624d\u80fd\u59cb\u7ec8\u4ee5\u7edd\u5bf9\u5c55\u5f00\u4f4d\u7f6e 40% \u5206\u754c,\u907f\u514d 45% \u5c55\u5f00\u300155% \u53cd\u800c\u56de\u5f39\u3002
            distance * if (isCurrentAnchorOpen()) 1f - CHAT_DRAWER_OPEN_FRACTION else CHAT_DRAWER_OPEN_FRACTION
        },
        velocityThreshold = { with(this.density) { 400.dp.toPx() } },
        snapAnimationSpec = tween<Float>(256, easing = OrbitMotion.Decelerate),
        decayAnimationSpec = exponentialDecay(),
    )
    private fun isCurrentAnchorOpen(): Boolean = drag.currentValue == DrawerValue.Open
    val currentOffset get() = drag.offset
    val targetValue get() = drag.targetValue
    val isOpen get() = drag.settledValue == DrawerValue.Open
    private var gestureStartOffset = 0f

    // \u62d6\u52a8\u4ecd\u4f7f\u7528\u540c\u4e00\u4efd\u951a\u70b9\u72b6\u6001\u548c\u4e92\u65a5\u9501,\u6293\u4f4f\u6b63\u5728\u64ad\u653e\u7684\u52a8\u753b\u65f6\u53ef\u4ee5\u539f\u5730\u63a5\u624b\u3002
    // \u677e\u624b\u4e0d\u8d70 animateToWithDecay:\u5f53\u524d Foundation \u5bf9\u96f6\u70b9\u7ec8\u70b9\u7684\u60ef\u6027\u5224\u5b9a\u4f1a\u76f4\u63a5\u7ed3\u675f\u9996\u5e27\u3002
    val touch = object : DraggableState {
        override suspend fun drag(dragPriority: MutatePriority, block: suspend DragScope.() -> Unit) {
            this@ChatDrawerState.drag.anchoredDrag(dragPriority) { anchors ->
                val anchoredScope = this
                gestureStartOffset = currentOffset
                block(object : DragScope {
                    override fun dragBy(pixels: Float) {
                        anchoredScope.dragTo((currentOffset + pixels).coerceIn(anchors.minAnchor(), anchors.maxAnchor()))
                    }
                })
            }
        }

        override fun dispatchRawDelta(delta: Float) {
            this@ChatDrawerState.drag.dispatchRawDelta(delta)
        }
    }

    suspend fun settle(velocity: Float) {
        val reveal = (widthPx + currentOffset).coerceIn(0f, widthPx.toFloat())
        val minFlingDistance = max(widthPx * MIN_FLING_FRACTION, with(density) { 24.dp.toPx() })
        val intentionalFling = abs(velocity) >= with(density) { 400.dp.toPx() } &&
            abs(currentOffset - gestureStartOffset) >= minFlingDistance
        val target = when {
            intentionalFling -> if (velocity > 0f) DrawerValue.Open else DrawerValue.Closed
            reveal >= widthPx * CHAT_DRAWER_OPEN_FRACTION -> DrawerValue.Open
            else -> DrawerValue.Closed
        }
        // Tween \u4e0d\u628a\u7529\u52a8\u901f\u5ea6\u5e26\u6210\u51b2\u523a,\u5269\u4f59\u8def\u7a0b\u59cb\u7ec8\u6709\u53ef\u89c1\u7684\u51cf\u901f\u8fc7\u7a0b\u3002
        drag.animateTo(target)
    }

    fun resize(width: Int) {
        widthPx = width
        drag.updateAnchors(DraggableAnchors {
            DrawerValue.Closed at -width.toFloat()
            DrawerValue.Open at 0f
        })
    }

    suspend fun open() = drag.animateTo(DrawerValue.Open)
    suspend fun close() = drag.animateTo(DrawerValue.Closed)
    suspend fun snapTo(value: DrawerValue) = drag.snapTo(value)
}

@Composable
internal fun rememberChatDrawerState(initial: DrawerValue = DrawerValue.Closed): ChatDrawerState {
    val density = LocalDensity.current
    val state = remember { ChatDrawerState(initial, density) }
    SideEffect { state.density = density }
    return state
}

/** \u4fa7\u680f\u5728\u4e0b\u3001\u804a\u5929\u5361\u7247\u5728\u4e0a;\u624b\u52bf\u3001RTL\u3001\u8fd4\u56de\u53ef\u8bbf\u95ee\u6027\u548c\u70b9\u51fb\u6536\u8d77\u5171\u7528\u540c\u4e00\u4efd\u4f4d\u7f6e\u3002 */
@Composable
internal fun ChatNavigationDrawer(
    drawerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    drawerState: ChatDrawerState,
    gesturesEnabled: Boolean,
    contentOffset: () -> Float,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val title = stringResource(R.string.chat_menu)
    val collapse = stringResource(R.string.collapse)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier.fillMaxSize().draggable(
        state = drawerState.touch,
        orientation = Orientation.Horizontal,
        enabled = gesturesEnabled,
        reverseDirection = rtl,
        startDragImmediately = drawerState.drag.isAnimationRunning,
        onDragStopped = { drawerState.settle(it) },
    )) {
        Box(Modifier.onSizeChanged { drawerState.resize(it.width) }.offset {
            val offset = drawerState.currentOffset
            IntOffset(if (offset.isFinite()) offset.roundToInt() else if (drawerState.isOpen) 0 else -drawerState.widthPx, 0)
        }.semantics {
            paneTitle = title
            if (drawerState.isOpen) dismiss {
                onDismiss()
                true
            }
        }) { drawerContent() }
        content()
        if (drawerState.isOpen) {
            Box(Modifier.fillMaxSize().offset {
                IntOffset(contentOffset().roundToInt(), 0)
            }.clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                enabled = gesturesEnabled, role = Role.Button, onClickLabel = collapse,
            ) { onDismiss() }.semantics { contentDescription = collapse })
        }
    }
}
