package com.orbit.assistant.capsule

import com.orbit.assistant.i18n.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import com.orbit.assistant.chat.ui.ScreenCopy
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitLogo
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlin.math.ceil

/** \u80f6\u56ca\u5916\u9762\u7559\u7ed9\u9634\u5f71\u7684\u8fb9:\u6d6e\u5c42\u7a97\u53e3\u6309\u5185\u5bb9\u5927\u5c0f,\u9634\u5f71\u753b\u5728\u7a97\u53e3\u91cc\u9762;\u7559\u5f97\u8d8a\u5c11,\u7a97\u53e3\u6321\u4f4f\u4e0b\u9762 App \u7684\u900f\u660e\u8fb9\u8d8a\u7a84\u3002 */
internal val CapsuleShadowRoom = 8.dp
private val CapsuleHeight = 40.dp
private val BarHeight = 48.dp
private val LogoSize = 30.dp
private const val FADE_MS = 400
/** \u622a\u5230\u5c4f\u5e55\u65f6\u4e00\u9897\u4e0a\u90a3\u4e00\u95ea:\u591a\u4eae\u3001\u591a\u4e45\u9000\u6389\u3002 */
private const val FLASH_ALPHA = 0.8f
private const val FLASH_MS = 320
/** \u4e00\u9897\u5c55\u5f00\u6210\u80f6\u56ca\u3001\u7f29\u56de\u4e00\u9897\u7684\u65f6\u957f\u3002 */
private const val MORPH_MS = 260
/** \u957f\u6309\u8bf4\u8bdd\u65f6\u653e\u5927\u591a\u5c11\u3001\u5916\u5708\u591a\u7c97\u3001\u53d8\u8fc7\u53bb\u591a\u4e45\u3002 */
private const val HOLD_SCALE = 0.06f
private val HoldRing = 3.dp
private const val HOLD_MS = 180
/** \u5e72\u6d3b\u4e2d\u7684\u5708\u8f6c\u4e00\u5468\u7684\u65f6\u957f\u3002 */
private const val SPIN_MS = 1_200
private val CapsuleText = TextStyle(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
private val BarDetail = TextStyle(fontSize = 11.5.sp, lineHeight = 15.sp)
private val CountText = TextStyle(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold)

/** \u80f6\u56ca\u4e0a\u7684\u56fa\u5b9a\u8bf4\u6cd5\u3002 */
object CapsuleCopy {
    val STOP: String get() = tr(R.string.capsule_stop)
    val EXPAND: String get() = tr(R.string.capsule_expand)
    val TALK: String get() = tr(R.string.capsule_talk)
    val SWAP_SIDE: String get() = tr(R.string.capsule_swap_side)
    const val IDLE = "Orbit"

    /** \u8bfb\u5c4f\u65f6\u4e00\u9897\u56fe\u6807\u7684\u8bf4\u6cd5:\u5728\u505a\u4ec0\u4e48\u3001\u8981\u4e0d\u8981\u4f60\u5904\u7406\u3001\u7ed3\u679c;\u597d\u51e0\u4ef6\u65f6\u7684\u4ef6\u6570\u5df2\u5728 [CapsuleView.Shown.text] \u91cc\u3002 */
    fun describe(view: CapsuleView.Shown): String = when {
        view.kind == CapsuleKind.Idle -> IDLE
        view.kind == CapsuleKind.Notice -> tr(R.string.notice_hint_capsule_desc, view.count)
        view.kind.needsYou -> tr(R.string.capsule_desc_needs, view.text)
        view.kind == CapsuleKind.Running -> tr(R.string.capsule_desc_running, view.text)
        view.kind == CapsuleKind.Held || view.kind == CapsuleKind.Cancelled -> tr(R.string.capsule_desc_other, view.text)
        else -> "Orbit ${view.text}"
    }
}

/**
 * \u60ac\u6d6e\u80f6\u56ca,\u4e0d\u5e26\u72b6\u6001:\u5e73\u65f6\u662f\u4e00\u9897 Orbit \u56fe\u6807,\u72b6\u6001\u753b\u5728\u5916\u5708\u548c\u89d2\u6807\u4e0a(\u5e72\u6d3b\u4e2d\u84dd\u5f27\u7ed5\u7740\u8f6c\u3001\u7b49\u6761\u4ef6\u7070\u5708\u3001\u8981\u4f60\u5904\u7406\u6574\u9897\u53d8\u6a59\u3001
 * \u5916\u5708\u4e00\u547c\u4e00\u5438;\u597d\u51e0\u4ef6\u65f6\u89d2\u4e0a\u5199\u4ef6\u6570;\u529e\u597d\u4e86\u7eff\u52fe,\u6ca1\u529e\u6210\u3001\u5df2\u505c\u6b62\u7070\u8272\u89d2\u6807;\u7a7a\u95f2\u65f6\u4ec0\u4e48\u90fd\u6ca1\u6709);
 * [CapsuleView.Shown.pill] \u65f6\u5c55\u5f00\u6210\u4e00\u884c\u5b57\u7684\u80f6\u56ca(\u8981\u4f60\u5904\u7406\u3001\u521a\u529e\u5b8c),\u5bbd\u5ea6\u6162\u6162\u53d8,\u56fe\u6807\u8d34\u7740\u505c\u9760\u7684\u90a3\u4e00\u8fb9([side])\u4e0d\u52a8;
 * App \u4ea4\u5230\u4f60\u624b\u4e0a\u65f6\u662f\u9876\u90e8\u90a3\u4e00\u6761\u300c\u4f60\u6765\u5904\u7406 · \u4e0d\u505a\u4e86 · \u5904\u7406\u597d\u4e86\u300d\u3002
 * \u80f6\u56ca\u53ea\u4e00\u884c\u5b57,\u6700\u5bbd\u5230\u5c4f\u5e55\u7684 60%,\u8d85\u51fa\u622a\u65ad;\u540c\u4e00\u4e2a [CapsuleView.Shown.widthEpoch] \u91cc\u53ea\u53d8\u5bbd\u4e0d\u53d8\u7a84\u3002
 * \u70b9\u4e00\u9897\u6216\u80f6\u56ca\u4ea4\u7ed9 [onTap](\u5c55\u5f00\u5361\u7247),\u8bfb\u5c4f\u65f6\u8fd9\u4e00\u4e0b\u7684\u8bf4\u6cd5\u662f [tapLabel];\u90a3\u4e00\u6761\u4e0a\u7684\u4e24\u4e2a\u6309\u94ae\u4ea4\u7ed9 [onStop]\u3001[onHandBack]\u3002
 * [onSwapSide] \u7ed9\u4e86\u65f6\u8bfb\u5c4f\u8f6f\u4ef6\u591a\u4e00\u4e2a\u300c\u79fb\u5230\u5c4f\u5e55\u53e6\u4e00\u8fb9\u300d,\u4ee3\u66ff\u62d6\u52a8\u3002[alpha] \u53ea\u6de1\u5e95\u548c\u56fe\u6807,\u5916\u5708\u548c\u89d2\u6807\u4fdd\u6301\u5b9e\u8272\u3002
 * \u53cc\u51fb\u7531\u8c03\u7528\u65b9\u4ece\u4e24\u6b21 [onTap] \u8ba4\u51fa\u6765;\u8bfb\u5c4f\u8f6f\u4ef6\u7684\u53cc\u51fb\u5c31\u662f\u70b9\u6309,\u6240\u4ee5 [onSendScreen] \u7ed9\u4e86\u65f6\u53e6\u6709\u4e00\u4e2a\u622a\u5c4f\u64cd\u4f5c\u3002
 * \u4e24\u79cd\u622a\u5c4f\u5165\u53e3\u90fd\u53ea\u628a\u5c4f\u5e55\u653e\u8fdb\u5361\u7247\u9884\u89c8,\u660e\u786e\u6309\u53d1\u9001\u540e\u624d\u8fdb\u5bf9\u8bdd\u3002
 * [flash] \u6bcf\u52a0\u4e00,\u4e00\u9897\u4e0a\u95ea\u4e00\u4e0b(\u622a\u5230\u4e86\u5c4f\u5e55)\u3002
 * [holding] \u65f6\u662f\u957f\u6309\u8bf4\u8bdd\u4e2d:\u80f6\u56ca\u7a0d\u5fae\u653e\u5927\u3001\u5916\u9762\u4e00\u5708\u84dd\u8fb9\u3002[onTalk] \u7ed9\u4e86\u65f6\u8bfb\u5c4f\u8f6f\u4ef6\u591a\u4e00\u4e2a\u8bf4\u8bdd\u7684\u64cd\u4f5c([talkLabel]),\u4ee3\u66ff\u957f\u6309:
 * \u70b9\u4e00\u4e0b\u5f00\u59cb\u3001\u518d\u70b9\u4e00\u4e0b\u53d1\u51fa\u3002
 */
@Composable
fun CapsuleContent(
    view: CapsuleView.Shown,
    onTap: () -> Unit,
    onStop: () -> Unit,
    onHandBack: () -> Unit,
    modifier: Modifier = Modifier,
    side: DockSide = DockSide.Right,
    tapLabel: String = CapsuleCopy.EXPAND,
    onSwapSide: (() -> Unit)? = null,
    alpha: Float = 1f,
    onSendScreen: (() -> Unit)? = null,
    flash: Int = 0,
    holding: Boolean = false,
    onTalk: (() -> Unit)? = null,
    talkLabel: String = "",
) {
    // \u6de1\u4e0b\u53bb\u3001\u6062\u590d\u90fd\u6162\u6162\u6765;\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u6362
    val shown = if (OrbitTheme.reduceMotion) alpha else animateFloatAsState(alpha, tween(FADE_MS), label = "fade").value
    val a11y = Modifier.semantics {
        customActions = listOfNotNull(
            onSwapSide?.let { f -> CustomAccessibilityAction(CapsuleCopy.SWAP_SIDE) { f(); true } },
            onSendScreen?.let { f -> CustomAccessibilityAction(ScreenCopy.SEND_SCREEN) { f(); true } },
            onTalk?.let { f -> CustomAccessibilityAction(talkLabel) { f(); true } },
        )
    }
    Box(modifier.padding(CapsuleShadowRoom)) {
        if (view.kind == CapsuleKind.HandedOver) TakeoverBar(view, onStop, onHandBack)
        else Capsule(view, side == DockSide.Right, onTap, tapLabel, a11y, shown, flash, holding)
    }
}

/** \u4e00\u9897\u6216\u5c55\u5f00\u7684\u80f6\u56ca:\u540c\u4e00\u5757\u73bb\u7483\u5e95,\u770b\u5f97\u89c1\u7684\u5bbd\u5ea6\u5728\u4e24\u8005\u4e4b\u95f4\u6162\u6162\u53d8(\u53ea\u5728\u753b\u7684\u65f6\u5019\u53d8,\u89c1 [Morph]);[end] \u65f6\u8d34\u53f3\u8fb9(\u56fe\u6807\u5728\u53f3)\u3002 */
@Composable
private fun Capsule(view: CapsuleView.Shown, end: Boolean, onTap: () -> Unit, tapLabel: String, a11y: Modifier, alpha: Float, flash: Int, holding: Boolean) {
    val c = OrbitTheme.colors
    // \u957f\u6309\u8bf4\u8bdd\u4e2d:\u653e\u5927\u4e00\u70b9\u3001\u5916\u9762\u4e00\u5708\u84dd\u8fb9(\u753b\u5728\u9634\u5f71\u8fb9\u91cc,\u7a97\u53e3\u5927\u5c0f\u4e0d\u53d8)
    val press = if (OrbitTheme.reduceMotion) (if (holding) 1f else 0f)
        else animateFloatAsState(if (holding) 1f else 0f, tween(HOLD_MS), label = "hold").value
    val need = view.kind.needsYou || view.needCount > 0
    // \u622a\u5230\u5c4f\u5e55:\u767d\u5149\u4ece\u4eae\u5230\u65e0,\u548c\u622a\u56fe\u65f6\u5c4f\u5e55\u95ea\u4e00\u4e0b\u4e00\u4e2a\u610f\u601d;\u5173\u4e86\u52a8\u753b\u65f6\u4e0d\u95ea
    val glow = remember { Animatable(0f) }
    val still = OrbitTheme.reduceMotion
    val morph = rememberMorph(animate = !still)
    LaunchedEffect(flash) {
        if (flash == 0 || still) return@LaunchedEffect
        glow.snapTo(FLASH_ALPHA)
        glow.animateTo(0f, tween(FLASH_MS))
    }
    Box(
        Modifier.graphicsLayer {
            scaleX = 1f + HOLD_SCALE * press
            scaleY = 1f + HOLD_SCALE * press
        }.drawBehind {
            if (press <= 0f) return@drawBehind
            val ring = HoldRing.toPx()
            val r = size.height / 2 + ring / 2
            drawRoundRect(
                c.accent.copy(alpha = press), Offset(-ring / 2, -ring / 2), Size(size.width + ring, size.height + ring),
                CornerRadius(r, r), style = Stroke(ring),
            )
        }.then(if (holding) Modifier.testTag("capsule-holding") else Modifier),
    ) {
        Box(
            Modifier.testTag(if (view.pill) "capsule" else "capsule-ball")
                .morphGlass(morph, end, c, need, alpha)
                .clickable(onClickLabel = tapLabel, role = Role.Button, onClick = onTap)
                .then(if (view.pill) Modifier else Modifier.semantics { contentDescription = CapsuleCopy.describe(view) })
                .then(a11y)
                .morphLayout(morph, end),
        ) {
            if (view.pill) PillRow(view, end, need)
            else Box(Modifier.size(CapsuleHeight), contentAlignment = Alignment.Center) { CapsuleLogo() }
            if (glow.value > 0f) Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color.White.copy(alpha = glow.value)))
        }
        // \u5916\u5708\u548c\u89d2\u6807\u4e0d\u968f\u5e95\u6de1\u4e0b\u53bb;\u7f29\u56de\u65f6\u8d34\u7740\u56fe\u6807\u90a3\u4e00\u8fb9,\u4e0d\u8ddf\u7740\u8fd8\u6ca1\u6536\u5b8c\u7684\u5bbd\u5ea6\u8d70
        if (!view.pill) Box(Modifier.align(if (end) Alignment.CenterEnd else Alignment.CenterStart).size(CapsuleHeight)) {
            Ring(view.kind, need, Modifier.matchParentSize())
            Badge(view, need, Modifier.align(Alignment.TopEnd).offset(3.dp, (-3).dp))
        }
    }
}

/** \u5c55\u5f00\u7684\u80f6\u56ca\u91cc\u90a3\u4e00\u884c:\u56fe\u6807\u3001\u72b6\u6001\u6807\u8bb0\u3001\u5b57;\u8d34\u53f3\u8fb9\u65f6\u56fe\u6807\u5728\u6700\u53f3,\u548c\u4e00\u9897\u65f6\u7684\u4f4d\u7f6e\u4e00\u6837\u3002 */
@Composable
private fun PillRow(view: CapsuleView.Shown, end: Boolean, need: Boolean) {
    val c = OrbitTheme.colors
    val maxWidth = (LocalConfiguration.current.screenWidthDp * 0.6f).dp
    // \u540c\u4e00\u4ef6\u4e8b\u3001\u540c\u4e00\u4e2a\u72b6\u6001\u91cc\u6362\u53e5\u53ea\u53d8\u5bbd:\u8bb0\u4e0b\u8fd9\u4e00\u6bb5\u91cc\u6700\u5bbd\u7684\u65f6\u5019
    var widest by remember(view.widthEpoch) { mutableIntStateOf(0) }
    val minWidth = with(LocalDensity.current) { widest.toDp() }
    Row(
        Modifier.widthIn(min = minWidth.coerceAtMost(maxWidth), max = maxWidth)
            .onSizeChanged { if (it.width > widest) widest = it.width }
            .height(CapsuleHeight)
            .padding(start = if (end) 13.dp else 5.dp, end = if (end) 5.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (end) Alignment.End else Alignment.Start),
    ) {
        if (!end) CapsuleLogo()
        Leading(view.kind)
        Text(
            view.text, Modifier.weight(1f, fill = false), style = CapsuleText,
            color = if (need) c.warn else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (end) CapsuleLogo()
    }
}

/** \u6587\u5b57\u524d\u9762\u7684\u72b6\u6001\u6807\u8bb0:\u8981\u4f60\u5904\u7406\u662f\u547c\u5438\u70b9,\u529e\u597d\u4e86\u662f\u52fe,\u6ca1\u529e\u6210\u662f\u53f9\u53f7,\u5df2\u505c\u6b62\u662f\u505c\u6b62,\u540e\u53f0\u7f51\u9875\u8fd0\u884c\u4e2d\u662f\u7eff\u70b9\u3002 */
@Composable
private fun Leading(kind: CapsuleKind) {
    val c = OrbitTheme.colors
    when {
        kind.needsYou -> BreathingDot(c)
        kind == CapsuleKind.Done -> Icon(OrbitIcons.Check, null, Modifier.size(16.dp), tint = c.ok)
        kind == CapsuleKind.Failed -> Icon(OrbitIcons.Exclaim, null, Modifier.size(16.dp), tint = c.ink3)
        kind == CapsuleKind.Cancelled -> Icon(OrbitIcons.Stop, null, Modifier.size(16.dp), tint = c.ink3)
        kind == CapsuleKind.KeptPage -> LiveDot(c)
        else -> Unit
    }
}

/** \u540e\u53f0\u7f51\u9875\u8fd0\u884c\u4e2d:\u7eff\u8272\u5706\u70b9,\u5916\u9762\u4e00\u5708\u6de1\u7eff\u3002 */
@Composable
private fun LiveDot(c: OrbitColors) {
    Box(Modifier.size(14.dp).testTag("capsule-live-dot"), contentAlignment = Alignment.Center) {
        Box(Modifier.size(14.dp).background(c.okSoft, OrbitShapes.Pill))
        Box(Modifier.size(8.dp).background(c.ok, OrbitShapes.Pill))
    }
}

/** \u9700\u8981\u4f60:\u6a59\u8272\u5706\u70b9,\u5916\u9762\u4e00\u5708\u6de1\u6a59\u4e00\u547c\u4e00\u5438;\u5173\u4e86\u52a8\u753b\u65f6\u4e0d\u52a8\u3002 */
@Composable
private fun BreathingDot(c: OrbitColors) {
    val halo = breathe(still = 0f)
    Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(14.dp).graphicsLayer { alpha = halo }.background(c.warnSoft, OrbitShapes.Pill))
        Box(Modifier.size(8.dp).background(c.warnSolid, OrbitShapes.Pill))
    }
}

/** \u4e00\u547c\u4e00\u5438(0..1 \u6765\u56de);\u5173\u4e86\u52a8\u753b\u65f6\u505c\u5728 [still]\u3002 */
@Composable
private fun breathe(still: Float): Float = if (OrbitTheme.reduceMotion) still else rememberInfiniteTransition(label = "breathe").animateFloat(
    0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "breathe",
).value

/** \u4e00\u9897\u56fe\u6807\u7684\u5916\u5708:\u5e72\u6d3b\u4e2d\u4e00\u6bb5\u84dd\u5f27\u7ed5\u7740\u8f6c(\u5173\u4e86\u52a8\u753b\u65f6\u662f\u4e00\u6574\u5708\u4e0d\u52a8),\u7b49\u6761\u4ef6\u7070\u8272\u4e00\u6574\u5708,\u8981\u4f60\u5904\u7406\u6a59\u8272\u4e00\u6574\u5708\u4e00\u547c\u4e00\u5438;\u5176\u4f59\u6ca1\u6709\u3002 */
@Composable
private fun Ring(kind: CapsuleKind, need: Boolean, modifier: Modifier) {
    val c = OrbitTheme.colors
    val color = when {
        need -> c.warnSolid
        kind == CapsuleKind.Running -> c.accent
        kind == CapsuleKind.Held -> c.ink3
        else -> return
    }
    val spin = kind == CapsuleKind.Running && !need && !OrbitTheme.reduceMotion
    val angle = if (!spin) 0f else rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(SPIN_MS, easing = LinearEasing)), label = "spin",
    ).value
    val strength = if (need) 0.45f + 0.55f * breathe(still = 1f) else 1f
    Canvas(modifier.testTag("capsule-ring")) {
        val stroke = 2.dp.toPx()
        val topLeft = Offset(stroke / 2, stroke / 2)
        val box = Size(size.width - stroke, size.height - stroke)
        if (spin) {
            drawArc(c.accentSoft, 0f, 360f, useCenter = false, topLeft = topLeft, size = box, style = Stroke(stroke))
            drawArc(color, angle - 90f, 100f, useCenter = false, topLeft = topLeft, size = box, style = Stroke(stroke, cap = StrokeCap.Round))
        } else {
            drawArc(color.copy(alpha = strength), 0f, 360f, useCenter = false, topLeft = topLeft, size = box, style = Stroke(stroke))
        }
    }
}

/**
 * \u4e00\u9897\u56fe\u6807\u89d2\u4e0a\u7684\u6807:\u597d\u51e0\u4ef6\u65f6\u5199\u4ef6\u6570(\u8981\u4f60\u5904\u7406\u6a59\u3001\u7b49\u6761\u4ef6\u7070\u3001\u5176\u4f59\u84dd);\u53ea\u4e00\u4ef6\u65f6\u529e\u597d\u4e86\u7eff\u52fe,\u6ca1\u529e\u6210\u3001\u5df2\u505c\u6b62\u7070\u8272\u3002
 * \u503c\u5f97\u63d0\u9192([CapsuleKind.Notice])\u65f6\u5199\u8fd8\u6ca1\u770b\u7684\u6761\u6570,\u4e00\u6761\u4e5f\u5199\u3002
 */
@Composable
private fun Badge(view: CapsuleView.Shown, need: Boolean, modifier: Modifier) {
    val c = OrbitTheme.colors
    if (view.count >= 2 || (view.kind == CapsuleKind.Notice && view.count >= 1)) {
        val fill = when {
            need -> c.warnSolid
            view.kind == CapsuleKind.Held -> c.ink3
            else -> c.accent
        }
        Box(
            modifier.testTag("capsule-count").background(c.surface, OrbitShapes.Pill).padding(1.5.dp)
                .sizeIn(minWidth = 15.dp, minHeight = 15.dp).background(fill, OrbitShapes.Pill).padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("${view.count}", style = CountText, color = c.onAccent, maxLines = 1)
        }
        return
    }
    val (icon, tint) = when (view.kind) {
        CapsuleKind.Done -> OrbitIcons.Check to c.ok
        CapsuleKind.Failed -> OrbitIcons.Exclaim to c.ink3
        CapsuleKind.Cancelled -> OrbitIcons.Stop to c.ink3
        else -> return
    }
    Box(
        modifier.testTag("capsule-badge").size(16.dp).background(c.surface, OrbitShapes.Pill).padding(1.5.dp)
            .background(tint, OrbitShapes.Pill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(9.dp), tint = c.surface)
    }
}

/**
 * \u4e00\u9897\u548c\u80f6\u56ca\u4e4b\u95f4\u5bbd\u5ea6\u6162\u6162\u53d8,\u53ea\u53d8\u753b\u51fa\u6765\u7684\u90a3\u5757\u73bb\u7483,\u4e0d\u9010\u5e27\u6539\u5e03\u5c40:\u6d6e\u5c42\u7a97\u53e3\u8ddf\u7740\u5185\u5bb9\u5927\u5c0f,\u5e03\u5c40\u4e00\u53d8\u7a97\u53e3\u5c31\u8981\u8ddf\u7740\u91cd\u6392\u3001\u6362\u753b\u5e03,
 * \u9010\u5e27\u53d8\u5c31\u4e00\u5361\u4e00\u5361\u3002[target] \u662f\u5185\u5bb9\u6b64\u523b\u7684\u5bbd,[width] \u662f\u770b\u5f97\u89c1\u7684\u5bbd(\u52a8\u753b),[hold] \u662f\u52a8\u753b\u671f\u95f4\u5e03\u5c40\u5360\u7684\u5bbd——\u8d77\u70b9\u548c\u7ec8\u70b9\u91cc\u5bbd\u7684\u90a3\u4e2a,
 * \u6240\u4ee5\u53d8\u5bbd\u65f6\u7a97\u53e3\u4e00\u4e0b\u5230\u6700\u5bbd\u3001\u53d8\u7a84\u65f6\u7b49\u753b\u5b8c\u624d\u7f29,\u4e00\u6b21\u53d8\u5f62\u7a97\u53e3\u81f3\u591a\u53d8\u4e00\u6b21\u3002\u7b2c\u4e00\u6b21\u51fa\u73b0\u548c\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u662f\u5185\u5bb9\u7684\u5bbd\u5ea6\u3002
 */
private class Morph {
    val width = Animatable(0f)
    var target by mutableIntStateOf(0)
    var hold by mutableIntStateOf(0)
}

@Composable
private fun rememberMorph(animate: Boolean): Morph {
    val m = remember { Morph() }
    LaunchedEffect(m.target, animate) {
        val t = m.target
        if (t == 0) return@LaunchedEffect
        if (!animate || m.width.value == 0f) m.width.snapTo(t.toFloat())
        else {
            m.hold = maxOf(ceil(m.width.value).toInt(), t)
            m.width.animateTo(t.toFloat(), tween(MORPH_MS))
        }
        m.hold = t
    }
    return m
}

/** \u5e03\u5c40\u5360 [Morph.hold] \u548c\u5185\u5bb9\u91cc\u5bbd\u7684\u90a3\u4e2a,\u5185\u5bb9\u8d34\u7740\u505c\u9760\u7684\u90a3\u4e00\u8fb9\u6446([end] \u65f6\u8d34\u53f3\u8fb9):\u5411\u91cc\u957f\u3001\u5411\u8fb9\u6536,\u56fe\u6807\u4e0d\u52a8\u3002 */
private fun Modifier.morphLayout(m: Morph, end: Boolean): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0))
    if (p.width != m.target) m.target = p.width
    val w = maxOf(m.hold, p.width)
    layout(w, p.height) { p.place(if (end) w - p.width else 0, 0) }
}

/**
 * \u73bb\u7483\u5e95(\u540c [glass]),\u53ea\u753b\u770b\u5f97\u89c1\u7684\u90a3\u4e00\u6bb5\u5bbd\u3001\u8d34\u7740\u505c\u9760\u7684\u90a3\u4e00\u8fb9:\u9634\u5f71\u3001\u88c1\u5207\u3001\u5e95\u8272\u548c\u63cf\u8fb9\u90fd\u6309\u5b83,\u5bbd\u5ea6\u53d8\u65f6\u53ea\u91cd\u753b\u56fe\u5c42\u3002
 * [alpha] \u6de1\u5e95\u548c\u91cc\u9762\u7684\u56fe\u6807\u3002
 */
private fun Modifier.morphGlass(m: Morph, end: Boolean, c: OrbitColors, need: Boolean, alpha: Float): Modifier =
    graphicsLayer {
        this.alpha = alpha
        shadowElevation = 8.dp.toPx()
        ambientShadowColor = c.floatShadow.copy(alpha = 0.25f)
        spotShadowColor = c.floatShadow.copy(alpha = 0.3f)
        shape = EdgePill(m.width.value, end)
        clip = true
    }.drawWithContent {
        val pill = EdgePill(m.width.value, end)
        val o = pill.createOutline(size, layoutDirection, this)
        drawOutline(o, c.surface.copy(alpha = 0.95f))
        if (need) drawOutline(o, c.warnSoft)
        drawContent()
        val stroke = (if (need) 1.dp else 0.5.dp).toPx()
        drawOutline(EdgePill(m.width.value, end, inset = stroke / 2).createOutline(size, layoutDirection, this),
            if (need) c.warnSolid.copy(alpha = 0.5f) else c.glassEdge, style = Stroke(stroke))
    }

/** \u5bbd [width](0 \u6216\u8d85\u51fa\u65f6\u6309\u6574\u5757)\u3001\u8d34\u7740\u4e00\u8fb9([end] \u65f6\u903b\u8f91\u672b\u7aef)\u7684\u80f6\u56ca\u5f62;[inset] \u5f80\u91cc\u6536(\u753b\u63cf\u8fb9\u7528)\u3002 */
private class EdgePill(private val width: Float, private val end: Boolean, private val inset: Float = 0f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = if (width > 0f) width.coerceAtMost(size.width) else size.width
        val atRight = end != (layoutDirection == LayoutDirection.Rtl)
        val left = if (atRight) size.width - w else 0f
        val r = size.height / 2 - inset
        return Outline.Rounded(RoundRect(left + inset, inset, left + w - inset, size.height - inset, CornerRadius(r, r)))
    }
}

/** App \u5728\u4f60\u624b\u4e0a\u65f6\u9876\u90e8\u90a3\u4e00\u6761:\u300c\u4f60\u6765\u5904\u7406\u300d\u548c\u4e0b\u9762\u4e00\u884c\u5c0f\u5b57,\u53f3\u8fb9\u300c\u4e0d\u505a\u4e86\u300d\u300c\u5904\u7406\u597d\u4e86\u300d\u3002 */
@Composable
private fun TakeoverBar(view: CapsuleView.Shown, onStop: () -> Unit, onHandBack: () -> Unit) {
    val c = OrbitTheme.colors
    val maxWidth = (LocalConfiguration.current.screenWidthDp - 32).coerceAtLeast(200).dp
    Row(
        Modifier.testTag("capsule-bar")
            .glass(c, OrbitShapes.Pill, need = false)
            .widthIn(max = maxWidth)
            .height(BarHeight)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CapsuleLogo()
        Column(Modifier.weight(1f, fill = false).semantics(mergeDescendants = true) {}) {
            Text(view.text, style = CapsuleText, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            view.detail?.let { Text(it, style = BarDetail, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Box(
            Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button, onClick = onStop)
                .heightIn(min = 36.dp).padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(CapsuleCopy.STOP, style = CapsuleText.copy(fontWeight = FontWeight.Normal), color = c.ink2, maxLines = 1)
        }
        OrbitButton(stringResource(R.string.action_hand_back), onHandBack, size = ButtonSize.Small)
    }
}

/** \u80f6\u56ca\u4e0a\u7684 Orbit \u56fe\u6807(\u5706\u5f62)\u3002 */
@Composable
private fun CapsuleLogo() {
    OrbitLogo(LogoSize, corner = LogoSize / 2)
}

/**
 * \u6d6e\u5728\u522b\u7684 App \u4e0a\u7684\u73bb\u7483\u5e95:\u6d6e\u5c42\u7a97\u53e3\u91cc\u62ff\u4e0d\u5230\u4e0b\u9762 App \u7684\u753b\u9762\u505a\u6a21\u7cca,\u7528\u63a5\u8fd1\u4e0d\u900f\u660e\u7684\u5361\u7247\u5e95\u3001\u7ec6\u63cf\u8fb9\u548c\u60ac\u6d6e\u9634\u5f71;
 * \u9700\u8981\u4f60\u65f6\u53e0\u4e00\u5c42\u6de1\u6a59\u3001\u63cf\u8fb9\u53d8\u6a59\u3002
 */
internal fun Modifier.glass(c: OrbitColors, shape: Shape, need: Boolean): Modifier =
    shadow(8.dp, shape, clip = false, ambientColor = c.floatShadow.copy(alpha = 0.25f), spotColor = c.floatShadow.copy(alpha = 0.3f))
        .clip(shape)
        .background(c.surface.copy(alpha = 0.95f))
        .then(if (need) Modifier.background(c.warnSoft).border(1.dp, c.warnSolid.copy(alpha = 0.5f), shape) else Modifier.border(0.5.dp, c.glassEdge, shape))
