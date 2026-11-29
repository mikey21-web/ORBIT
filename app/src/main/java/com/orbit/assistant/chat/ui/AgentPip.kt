package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import android.view.Display
import android.util.DisplayMetrics
import android.hardware.display.DisplayManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.orbit.assistant.ui.theme.OrbitType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.chat.ui.PipPhysics.Corner
import com.orbit.assistant.cap.phone.display.PipInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.components.floatShadow
import androidx.compose.ui.unit.Dp

/** \u5c0f\u7a97\u5bbd\u5ea6:\u6536\u8d77 / \u5c55\u5f00\u3002\u9ad8\u5ea6\u6309\u753b\u9762(\u6ca1\u6709\u753b\u9762\u65f6\u6309\u4e3b\u5c4f)\u7684\u957f\u5bbd\u6bd4\u7b97,\u6574\u5c4f\u5b8c\u6574\u663e\u793a\u3001\u4e0d\u88c1\u5e95\u90e8\u3002 */
private val CollapsedWidth = 96.dp
private val ExpandedWidth = 220.dp

/** \u4e3b\u5c4f\u7684\u9ad8\u5bbd\u6bd4(\u6309\u771f\u5b9e\u50cf\u7d20,\u542b\u7cfb\u7edf\u680f):\u865a\u62df\u5c4f\u6309\u4e3b\u5c4f\u5c3a\u5bf8\u5efa,\u8fd8\u6ca1\u6709\u753b\u9762\u65f6\u5c0f\u7a97\u5148\u6309\u5b83\u5b9a\u5927\u5c0f\u3002 */
private fun mainScreenAspect(context: Context): Float {
    val m = DisplayMetrics()
    context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.getRealMetrics(m)
    return if (m.widthPixels > 0 && m.heightPixels > 0) m.heightPixels.toFloat() / m.widthPixels else DEFAULT_ASPECT
}

private const val DEFAULT_ASPECT = 2.2f
private val Ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/**
 * \u60ac\u6d6e\u753b\u4e2d\u753b:\u76d6\u5728\u5bf9\u8bdd\u4e0a,\u53ea\u663e\u793a Agent \u865a\u62df\u5c4f\u7684\u5b9e\u65f6\u753b\u9762,\u53ea\u770b\u4e0d\u70b9;\u4e0a\u9762\u4e0d\u653e\u6587\u5b57\u548c\u6309\u94ae,\u8981\u4f60\u505a\u7684\u4e8b\u90fd\u5728\u5bf9\u8bdd\u5361\u7247\u91cc\u3002
 * \u72b6\u6001\u53ea\u9760\u8fb9\u6846\u5149:\u5e72\u6d3b\u4e2d\u7ec6\u7eff\u8fb9,\u9700\u8981\u4f60\u65f6\u6a59\u8272\u547c\u5438\u5149\u6655(\u63a5\u7ba1\u5f00\u59cb\u65f6\u7531 [ChatViewModel] \u81ea\u52a8\u5c55\u5f00)\u3002
 * \u5e73\u65f6\u505c\u5728\u53f3\u4e0b\u89d2\u3001\u8f93\u5165\u680f\u4e0a\u65b9,\u4e0d\u6321\u9876\u680f\u548c\u6700\u65b0\u7684\u6d88\u606f\u3002
 * \u62d6\u52a8 1:1 \u8ddf\u624b;\u677e\u624b\u6309\u901f\u5ea6\u6295\u5c04\u843d\u70b9\u5438\u5230\u6700\u8fd1\u7684\u89d2(\u4e34\u754c\u963b\u5c3c\u5f39\u7c27,\u89c1 [PipPhysics]);
 * \u70b9\u4e00\u4e0b\u5c55\u5f00,\u70b9 × \u6216\u5916\u9762\u6536\u8d77;\u9700\u8981\u4f60\u65f6\u70b9\u4e00\u4e0b\u4ea4\u7ed9 [onAttention](\u6536\u8d77\u5e76\u6eda\u5230\u90a3\u5f20\u5361\u7247)\u3002
 * \u5c55\u5f00\u65f6\u5de6\u4e0a\u89d2\u300c\u5173\u6389\u5c0f\u753b\u9762\u300d([onClose]):\u8fd9\u4e2a\u4efb\u52a1\u7ed3\u675f\u524d\u53ea\u5269\u53f3\u4e0b\u89d2\u4e00\u4e2a\u5c0f\u6309\u94ae([PipUi.closed]),
 * \u70b9\u5b83\u518d\u6253\u5f00([onReopen]);\u8981\u4f60\u5904\u7406\u65f6\u5c0f\u6309\u94ae\u53d8\u6a59\u8272\u3001\u547c\u5438,\u70b9\u5b83\u540c\u6837\u4ea4\u7ed9 [onAttention]\u3002
 * [reduceMotion] \u65f6(\u7cfb\u7edf\u5173\u4e86\u52a8\u753b)\u4e0d\u505a\u5f39\u7c27\u3001\u7f29\u653e\u548c\u547c\u5438,\u76f4\u63a5\u5230\u4f4d\u3002
 * [topInset]/[bottomInset] \u662f\u9876\u680f\u548c\u8f93\u5165\u6846\u5360\u7684\u50cf\u7d20\u9ad8\u5ea6,\u5c0f\u7a97\u4e0d\u4f1a\u505c\u5728\u5b83\u4eec\u4e0b\u9762\u3002
 */
@Composable
fun AgentPip(
    pip: PipUi,
    frame: Bitmap?,
    webContent: Boolean,
    /** \u5c0f\u7a97\u76f4\u63a5\u64cd\u4f5c\u7684\u53e3\u5b50(\u70b9/\u6ed1/\u8fd4\u56de\u6ce8\u5165\u5230\u865a\u62df\u5c4f);\u5c4f\u6ca1\u5efa\u597d\u6216\u4efb\u52a1\u7ed3\u675f\u65f6\u4e3a null\u3002 */
    pipInput: PipInput? = null,
    /** \u76ee\u6807 App \u7684\u58f0\u97f3\u88ab\u7528\u6237\u6062\u590d\u8fc7:\u6309\u94ae\u663e\u793a\u300c\u9759\u97f3\u300d,\u518d\u6309\u4e00\u6b21\u9759\u56de\u53bb;\u5426\u5219\u300c\u6062\u590d\u58f0\u97f3\u300d\u3002 */
    soundOn: Boolean = false,
    /** \u7528\u6237\u5728\u8bbe\u7f6e\u91cc\u5f00\u4e86\u300c\u5141\u8bb8\u6211\u5728\u5c0f\u7a97\u91cc\u76f4\u63a5\u64cd\u4f5c\u300d\u3002 */
    operateEnabled: Boolean = false,
    reduceMotion: Boolean,
    topInset: Float,
    bottomInset: Float,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onAttention: () -> Unit,
    onClose: () -> Unit = {},
    onReopen: () -> Unit = {},
    onToggleSound: () -> Unit = {},
    /** \u753b\u9762\u5de6\u4e0b\u89d2\u5199\u7684\u4e8b\u60c5\u540d\u5b57(\u524d\u53f0\u540c\u65f6\u529e\u7740\u51e0\u4ef6\u65f6\u8bf4\u660e\u8fd9\u662f\u54ea\u4ef6);\u4e3a null \u4e0d\u5199\u3002 */
    label: String? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fade = if (reduceMotion) tween<Float>(150) else tween(300)
        // \u5173\u6389\u4e86:\u53ea\u7559\u53f3\u4e0b\u89d2\u7684\u5c0f\u6309\u94ae(\u4efb\u52a1\u505a\u5b8c\u90a3\u51e0\u79d2\u4e0d\u7559)
        AnimatedVisibility(
            pip.visible && pip.closed && pip.mode != PipMode.Done, Modifier.align(Alignment.BottomEnd),
            enter = fadeIn(fade), exit = fadeOut(fade),
        ) {
            val bottom = with(LocalDensity.current) { bottomInset.toDp() }
            ClosedPip(pip.mode == PipMode.NeedsYou, reduceMotion, Modifier.padding(end = 12.dp, bottom = bottom + 12.dp), onReopen, onAttention)
        }
        AnimatedVisibility(pip.visible && !pip.closed && pip.expanded, enter = fadeIn(fade), exit = fadeOut(fade)) {
            Box(Modifier.fillMaxSize().background(OrbitTheme.colors.floatShadow.copy(alpha = 0.12f)).pointerInput(Unit) { detectTapGestures { onCollapse() } })
        }
        AnimatedVisibility(pip.visible && !pip.closed, enter = fadeIn(fade), exit = fadeOut(if (reduceMotion) tween(150) else tween(500))) {
            PipWindow(
                pip, frame, webContent, pipInput, soundOn, operateEnabled, reduceMotion,
                areaWidth = constraints.maxWidth.toFloat(), areaHeight = constraints.maxHeight.toFloat(),
                topInset = topInset, bottomInset = bottomInset, onExpand = onExpand, onCollapse = onCollapse, onAttention = onAttention,
                onClose = onClose,
                onToggleSound = onToggleSound,
                label = label,
            )
        }
    }
}

/**
 * \u5c0f\u753b\u9762\u5173\u6389\u540e\u5269\u4e0b\u7684\u5c0f\u6309\u94ae:\u5e73\u65f6\u5199\u300c\u663e\u793a\u753b\u9762\u300d,\u70b9\u4e86\u518d\u6253\u5f00;\u8981\u4f60\u5904\u7406\u65f6\u6a59\u8272\u547c\u5438\u3001\u5199\u300c\u7b49\u4f60\u5904\u7406\u300d,
 * \u70b9\u4e86\u6eda\u5230\u8981\u4f60\u5904\u7406\u7684\u90a3\u5f20\u5361\u7247(\u5c0f\u753b\u9762\u5173\u7740\u4e5f\u4e0d\u6f0f\u6389\u8981\u4f60\u505a\u7684\u4e8b)\u3002
 */
@Composable
private fun ClosedPip(needsYou: Boolean, reduceMotion: Boolean, modifier: Modifier, onReopen: () -> Unit, onAttention: () -> Unit) {
    val c = OrbitTheme.colors
    val shape = OrbitShapes.Pill
    val breath = if (needsYou && !reduceMotion) {
        rememberInfiniteTransition(label = "closedBreathe").animateFloat(
            1f, 0.45f, infiniteRepeatable(tween(1000), RepeatMode.Reverse), label = "closedBreathe",
        ).value
    } else 1f
    val label = stringResource(if (needsYou) R.string.pip_closed_needs_you else R.string.pip_reopen)
    Row(
        modifier.floatShadow(c, shape).background(c.glass, shape)
            .border(if (needsYou) 2.dp else 0.5.dp, if (needsYou) c.warnSolid.copy(alpha = breath) else c.glassEdge, shape)
            .clip(shape)
            .clickable(onClickLabel = label, role = Role.Button) { if (needsYou) onAttention() else onReopen() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("pip-closed"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (needsYou) Box(Modifier.size(7.dp).alpha(breath).background(c.warnSolid, CircleShape))
        else Icon(OrbitIcons.Screens, null, Modifier.size(14.dp), tint = c.ink2)
        Text(label, style = OrbitType.Hint, color = if (needsYou) c.warn else c.ink2)
    }
}

@Composable
private fun PipWindow(
    pip: PipUi,
    frame: Bitmap?,
    webContent: Boolean,
    pipInput: PipInput?,
    soundOn: Boolean,
    operateEnabled: Boolean,
    reduceMotion: Boolean,
    areaWidth: Float,
    areaHeight: Float,
    topInset: Float,
    bottomInset: Float,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onAttention: () -> Unit,
    onClose: () -> Unit,
    onToggleSound: () -> Unit,
    label: String?,
) {
    val density = LocalDensity.current
    var expandedScale by rememberSaveable { mutableStateOf(1f) }
    var pinching by remember { mutableStateOf(false) }
    val sizeSpec = if (reduceMotion || pinching) snap() else tween<androidx.compose.ui.unit.Dp>(350, easing = Ease)
    // \u5927\u5c0f\u8ddf\u7740\u753b\u9762\u7684\u957f\u5bbd\u6bd4\u8d70:\u624b\u673a\u6e38\u620f\u548c\u684c\u9762\u7f51\u9875\u90fd\u53ef\u80fd\u6a2a\u5411,\u6309\u56fa\u5b9a\u7684\u5bbd\u5ea6\u5b9a\u9ad8\u5ea6,
    // \u753b\u9762\u6574\u5f20\u653e\u5f97\u4e0b;\u653e\u4e0d\u4e0b\u65f6\u6309\u6bd4\u4f8b\u6574\u4f53\u7f29\u5c0f
    val context = LocalContext.current
    val screenAspect = remember { mainScreenAspect(context) }
    val landscapeFrame = frame != null && frame.width > frame.height
    val aspect = frame?.let { it.height.toFloat() / it.width } ?: screenAspect
    val target = run {
        val margin = with(density) { 24.dp.toPx() }
        val availableWidth = with(density) { (areaWidth - margin).coerceAtLeast(1f).toDp() }
        val availableHeight = with(density) { (areaHeight - topInset - bottomInset - margin).coerceAtLeast(1f).toDp() }
        val base = when {
            landscapeFrame -> if (pip.expanded) 320.dp else 220.dp
            else -> if (pip.expanded) ExpandedWidth else CollapsedWidth
        }
        val inset = if (pip.expanded) 8.dp else 6.dp
        val requested = base * if (pip.expanded) PipSizing.scale(expandedScale) else 1f
        val fitted = with(density) { PipSizing.fit(requested.toPx(), aspect, availableWidth.toPx(), availableHeight.toPx(), inset.toPx()) }
        with(density) { fitted.width.toDp() to fitted.height.toDp() }
    }
    val w by animateDpAsState(target.first, sizeSpec, label = "pipW")
    val h by animateDpAsState(target.second, sizeSpec, label = "pipH")
    val wPx = with(density) { w.toPx() }
    val hPx = with(density) { h.toPx() }
    // \u6536\u8d77\u7684\u5c0f\u7a97\u8ba9\u5f00\u9876\u680f\u548c\u8f93\u5165\u680f(\u522b\u6321\u4f4f\u6253\u5b57\u548c\u9876\u680f\u7684\u6309\u94ae);\u5c55\u5f00\u65f6\u6574\u5757\u80cc\u666f\u5df2\u7ecf\u538b\u6697\u3001\u5b83\u4eec\u672c\u6765\u4e5f\u70b9\u4e0d\u5230,
    // \u5c0f\u7a97\u6539\u653e\u5230\u6574\u5c4f\u3001\u53ea\u8ba9\u5f00\u7cfb\u7edf\u680f,\u4e0d\u518d\u6324\u5728\u4e2d\u95f4\u4e00\u5c0f\u5757\u91cc\u632a\u3002\u5c55\u5f00\u6536\u8d77\u9014\u4e2d\u6309\u540c\u4e00\u4e2a\u65f6\u957f\u63d2\u503c,\u8ddf\u7740\u5927\u5c0f\u4e00\u8d77\u632a,\u4e0d\u8df3\u3002
    val collapsedShare by animateFloatAsState(
        if (pip.expanded) 0f else 1f,
        if (reduceMotion) snap() else tween<Float>(350, easing = Ease),
        label = "pipInset",
    )
    val (restTop, restBottom) = PipPhysics.restingInsets(
        collapsedTop = topInset,
        collapsedBottom = bottomInset,
        safeTop = WindowInsets.statusBars.getTop(density).toFloat(),
        safeBottom = WindowInsets.navigationBars.getBottom(density).toFloat(),
        collapsedShare = collapsedShare,
    )
    val bounds = PipPhysics.Bounds(areaWidth, areaHeight, wPx, hPx, with(density) { 12.dp.toPx() }, restTop, restBottom)
    val currentBounds by rememberUpdatedState(bounds)
    val motionOff by rememberUpdatedState(reduceMotion)
    val expanded by rememberUpdatedState(pip.expanded)
    val expand by rememberUpdatedState(onExpand)
    val needsYou by rememberUpdatedState(pip.mode == PipMode.NeedsYou)
    val attend by rememberUpdatedState(onAttention)

    var corner by rememberSaveable { mutableStateOf(Corner.BottomEnd) }
    // \u62d6\u52a8\u6216\u5f39\u7c27\u9014\u4e2d\u7684\u4f4d\u7f6e;\u4e3a\u7a7a\u8868\u793a\u8d34\u5728 corner \u4e0a(\u5c55\u5f00\u6536\u8d77\u65f6\u8ddf\u7740\u5927\u5c0f\u4e00\u8d77\u8d34\u89d2)
    var free by remember { mutableStateOf<Offset?>(null) }
    val scope = rememberCoroutineScope()
    var settle by remember { mutableStateOf<Job?>(null) }

    /** \u4ece [start] \u4ee5\u901f\u5ea6 (vx, vy) \u5f39\u5230\u89d2 [c];\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u5230\u4f4d\u3002 */
    fun springTo(c: Corner, start: Offset, vx: Float, vy: Float) {
        settle?.cancel()
        corner = c
        if (motionOff) {
            free = null
            return
        }
        settle = scope.launch {
            val spring = PipPhysics.Spring()
            var mx = PipPhysics.Motion(start.x, vx)
            var my = PipPhysics.Motion(start.y, vy)
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = (now - last) / 1e9f
                last = now
                val (tx, ty) = currentBounds.position(c)
                mx = spring.step(mx, tx, dt)
                my = spring.step(my, ty, dt)
                free = Offset(mx.position, my.position)
                if (spring.settled(mx, tx) && spring.settled(my, ty)) break
            }
            free = null
        }
    }

    fun release(vx: Float, vy: Float) {
        val start = free ?: return
        springTo(PipPhysics.snapCorner(start.x, start.y, vx, vy, currentBounds), start, vx, vy)
    }

    // \u5b8c\u6210\u65f6\u5982\u679c\u505c\u5728\u4e0b\u65b9\u4e24\u4e2a\u89d2,\u5148\u632a\u5230\u540c\u4fa7\u4e0a\u65b9,\u514d\u5f97\u76d6\u4f4f\u521a\u51fa\u6765\u7684\u7ed3\u679c\u5361\u7247
    LaunchedEffect(pip.mode) {
        if (pip.mode != PipMode.Done) return@LaunchedEffect
        val up = when (corner) {
            Corner.BottomStart -> Corner.TopStart
            Corner.BottomEnd -> Corner.TopEnd
            else -> return@LaunchedEffect
        }
        springTo(up, free ?: currentBounds.position(corner).let { (x, y) -> Offset(x, y) }, 0f, 0f)
    }

    val pos = free ?: bounds.position(corner).let { (x, y) -> Offset(x, y) }
    val outer = RoundedCornerShape(if (pip.expanded) OrbitRadius.Sheet else OrbitRadius.Card)
    val inner = RoundedCornerShape(if (pip.expanded) OrbitRadius.Bubble else OrbitRadius.Chip)
    val insetDp = if (pip.expanded) 4.dp else 3.dp
    // \u76f4\u63a5\u64cd\u4f5c:\u5f00\u4e86\u5f00\u5173\u3001\u5c0f\u7a97\u5c55\u5f00\u3001\u6709\u753b\u9762\u3001\u53e3\u5b50\u8fd8\u6d3b\u7740\u65f6\u624d\u628a\u70b9/\u6ed1\u6ce8\u5165\u5230\u865a\u62df\u5c4f
    val operate = operateEnabled && pip.expanded && frame != null && pipInput != null
    val operateInput = pipInput.takeIf { operate }
    val breath = if (pip.mode == PipMode.NeedsYou && !reduceMotion) {
        rememberInfiniteTransition(label = "breathe").animateFloat(
            1f, 0.55f, infiniteRepeatable(tween(1000), RepeatMode.Reverse), label = "breathe",
        ).value
    } else 1f

    Box(Modifier.offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }) {
        if (pip.mode == PipMode.NeedsYou) {
            // \u6a59\u8272\u5149\u6655:\u6bd4\u7a97\u53e3\u5927\u4e00\u5708,\u6a21\u7cca\u540e\u900f\u51fa\u8fb9\u7f18(\u5b89\u5353 12 \u4ee5\u4e0b\u4e0d\u6a21\u7cca,\u53ea\u662f\u4e00\u5708\u6de1\u6a59\u8272)
            Box(
                Modifier.offset((-5).dp, (-5).dp).size(w + 10.dp, h + 10.dp).alpha(breath)
                    .blur(10.dp).background(OrbitTheme.colors.warnSolid.copy(alpha = 0.55f), outer),
            )
        }
        Box(
            Modifier.testTag("pip-window").size(w, h)
                .alpha(if (pip.mode == PipMode.Done) 0.85f else 1f)
                .floatShadow(OrbitTheme.colors, outer)
                .background(OrbitTheme.colors.glass, outer)
                .border(0.5.dp, OrbitTheme.colors.glassEdge, outer)
                .then(if (operate) Modifier else Modifier.pointerInput(Unit) {
                    val tracker = VelocityTracker()
                    // \u81ea\u5df1\u6570\u4f4d\u79fb\u800c\u4e0d\u7528 detectDragGestures:\u8d8a\u8fc7\u89e6\u6478\u9608\u503c\u65f6\u628a\u9608\u503c\u5185\u7684\u90a3\u6bb5\u4e5f\u8865\u4e0a,
                    // \u7a97\u53e3\u59cb\u7ec8\u4fdd\u6301\u6309\u4e0b\u65f6\u7684\u6293\u53d6\u4f4d\u7f6e,\u771f\u6b63 1:1 \u8ddf\u624b
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val origin = free ?: currentBounds.position(corner).let { (x, y) -> Offset(x, y) }
                        var total = Offset.Zero
                        var dragging = false
                        var resized = false
                        tracker.resetTracking()
                        tracker.addPosition(down.uptimeMillis, origin + down.position)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (expanded && event.changes.count { it.pressed } >= 2) {
                                    resized = true
                                    pinching = true
                                    settle?.cancel()
                                    free = null
                                    expandedScale = PipSizing.scale(expandedScale * event.calculateZoom())
                                    event.changes.forEach { it.consume() }
                                    continue
                                }
                                // Once a pinch starts, no remaining finger can become a drag or tap.
                                if (resized) {
                                    event.changes.forEach { it.consume() }
                                    if (event.changes.none { it.pressed }) break
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                total += change.positionChange()
                                if (!dragging && total.getDistance() > viewConfiguration.touchSlop) {
                                    dragging = true
                                    settle?.cancel()
                                }
                                if (dragging) {
                                    change.consume()
                                    free = origin + total
                                    tracker.addPosition(change.uptimeMillis, origin + down.position + total)
                                }
                            }
                        } finally {
                            pinching = false
                        }
                        if (dragging && !resized) tracker.calculateVelocity().let { v -> release(v.x, v.y) }
                    }
                })
                .then(if (operate) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { if (needsYou) attend() else if (!expanded) expand() } })
                .padding(insetDp),
        ) {
            // \u753b\u9762\u6309\u957f\u5bbd\u6bd4\u585e\u6ee1\u6574\u4e2a\u5185\u6846;\u76f4\u63a5\u64cd\u4f5c\u65f6\u628a\u70b9/\u6ed1\u6309\u5185\u6846\u5f52\u4e00\u5316\u5750\u6807\u6362\u7b97\u6210\u865a\u62df\u5c4f\u5750\u6807\u6ce8\u5165
            Box(
                Modifier.fillMaxSize().clip(inner).background(OrbitTheme.colors.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (frame != null) {
                    val image = remember(frame) { frame.asImageBitmap() }
                    val fit = fittedSize(frame.width, frame.height, w - insetDp * 2, h - insetDp * 2)
                    Box(
                        Modifier.size(fit.first, fit.second).testTag("pip-frame")
                            .then(if (operateInput != null) operateInputModifier(operateInput, scope) else Modifier),
                    ) {
                        Image(image, stringResource(R.string.pip_screen), Modifier.fillMaxSize(), alignment = Alignment.Center,
                            contentScale = ContentScale.Fit)
                    }
                }
            }
            if (label != null) {
                Text(
                    label,
                    Modifier.align(Alignment.BottomStart).padding(6.dp).widthIn(max = if (pip.expanded) w * 0.5f else w - 12.dp)
                        .background(OrbitTheme.colors.glass, OrbitShapes.Pill).padding(horizontal = 7.dp, vertical = 1.dp)
                        .testTag("pip-label"),
                    style = OrbitType.Micro, color = OrbitTheme.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (pip.expanded) {
                Row(Modifier.align(Alignment.BottomEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PipSizeButton("−", stringResource(R.string.pip_size_smaller), "pip-size-smaller") {
                        expandedScale = PipSizing.scale(expandedScale / 1.2f)
                    }
                    PipSizeButton("+", stringResource(R.string.pip_size_larger), "pip-size-larger") {
                        expandedScale = PipSizing.scale(expandedScale * 1.2f)
                    }
                    PipSizeButton("↺", stringResource(R.string.pip_size_reset), "pip-size-reset") { expandedScale = 1f }
                }
                // \u5de6\u4e0a\u89d2:\u8fd4\u56de(\u76f4\u63a5\u64cd\u4f5c\u65f6)\u3001\u58f0\u97f3\u5f00\u5173(\u6062\u590d/\u518d\u9759,\u65b9\u5411\u8ddf\u7740\u4efb\u52a1\u91cc\u7684\u771f\u5b9e\u97f3\u9891\u8bb0\u5f55)\u3001\u5173\u6389\u5c0f\u753b\u9762;\u4e0d\u4f2a\u9020\u4e0e\u771f\u5b9e\u97f3\u9891\u65e0\u5173\u7684\u5f00\u5173\u72b6\u6001
                Row(Modifier.align(Alignment.TopStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (operateInput != null) {
                        PipButton(
                            icon = OrbitIcons.Back,
                            label = stringResource(R.string.pip_back),
                            onClick = { scope.launch { operateInput.back() } },
                            tag = "pip-back",
                        )
                    }
                    PipButton(
                        icon = if (soundOn) OrbitIcons.Sound else OrbitIcons.Mute,
                        label = stringResource(if (soundOn) R.string.pip_mute else R.string.pip_unmute),
                        onClick = onToggleSound,
                        tag = if (soundOn) "pip-mute" else "pip-unmute",
                    )
                    PipButton(
                        icon = OrbitIcons.EyeOff,
                        label = stringResource(R.string.pip_close),
                        onClick = onClose,
                        tag = "pip-close",
                    )
                }
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp)
                        .floatShadow(OrbitTheme.colors, CircleShape).background(OrbitTheme.colors.glass, CircleShape).clip(CircleShape)
                        .clickable(onClickLabel = stringResource(R.string.collapse), onClick = onCollapse),
                    contentAlignment = Alignment.Center,
                ) { Icon(OrbitIcons.Close, stringResource(R.string.collapse), Modifier.size(12.dp), tint = OrbitTheme.colors.ink) }
            }
        }
        // \u8fb9\u6846\u5149\u753b\u5728\u73bb\u7483\u6846\u5916\u6cbf
        val glow = when (pip.mode) {
            PipMode.Running -> OrbitTheme.colors.ok to 2.dp
            PipMode.NeedsYou -> OrbitTheme.colors.warnSolid.copy(alpha = breath) to 2.dp
            PipMode.Done -> null
        }
        if (glow != null) Box(Modifier.size(w, h).border(glow.second, glow.first, outer))
    }
}

@Composable
private fun PipButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, tag: String) {
    Box(
        Modifier.size(26.dp)
            .floatShadow(OrbitTheme.colors, CircleShape).background(OrbitTheme.colors.glass, CircleShape).clip(CircleShape)
            .clickable(onClickLabel = label, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(13.dp), tint = OrbitTheme.colors.ink) }
}

/** \u753b\u9762\u6309\u957f\u5bbd\u6bd4\u585e\u8fdb innerW×innerH \u540e\u7684\u5c3a\u5bf8(\u4e0d\u88c1\u3001\u4e0d\u62c9\u4f38),\u6ca1\u753b\u9762\u6216\u5c3a\u5bf8\u5f02\u5e38\u65f6\u9000\u56de\u6574\u6846\u3002 */
private fun fittedSize(frameW: Int, frameH: Int, innerW: Dp, innerH: Dp): Pair<Dp, Dp> {
    if (frameW <= 0 || frameH <= 0) return innerW to innerH
    val a = frameW.toFloat() / frameH
    val w = if (innerW / a <= innerH) innerW else innerH * a
    return w to w / a
}

/** \u76f4\u63a5\u64cd\u4f5c\u65f6\u5c0f\u7a97\u753b\u9762\u7684\u89e6\u6478:\u6309\u4e0b\u6ca1\u52a8\u5c31\u70b9\u4e00\u4e0b,\u52a8\u4e86\u5c31\u6309\u8d70\u8fc7\u7684\u70b9\u6ed1\u4e00\u7b14;\u5750\u6807\u6309\u8fd9\u4e2a\u6846\u5f52\u4e00\u5316\u5230 0..1\u3002 */
private fun operateInputModifier(input: PipInput, scope: CoroutineScope): Modifier = Modifier.pointerInput(input) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        val points = mutableListOf(down.position)
        var lastUptime = down.uptimeMillis
        var moved = false
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            change.consume()
            points += change.position
            lastUptime = change.uptimeMillis
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
        }
        val pts = points.map { p ->
            (p.x / size.width).coerceIn(0f, 1f) to (p.y / size.height).coerceIn(0f, 1f)
        }
        if (!moved) {
            val (fx, fy) = pts.last()
            scope.launch { input.tap(fx, fy) }
        } else {
            val duration = (lastUptime - down.uptimeMillis).coerceIn(80L, 600L)
            scope.launch { input.swipe(pts, duration) }
        }
    }
}

/** Discrete controls also let a screen-reader user resize without a two-finger gesture. */
@Composable
private fun PipSizeButton(mark: String, label: String, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(26.dp).floatShadow(OrbitTheme.colors, CircleShape)
        .background(OrbitTheme.colors.glass, CircleShape).clip(CircleShape)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center) {
        Text(mark, style = OrbitType.Hint, color = OrbitTheme.colors.ink)
    }
}
