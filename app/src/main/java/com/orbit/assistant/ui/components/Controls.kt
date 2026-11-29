package com.orbit.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.ui.theme.OrbitMotion
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import androidx.compose.runtime.getValue

// ---------- \u5f00\u5173 ----------

/**
 * \u5f00\u5173:44×26,\u6253\u5f00\u65f6\u5f3a\u8c03\u84dd\u3002\u52a8\u753b 200ms \u51cf\u901f,\u7cfb\u7edf\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u5230\u4f4d\u3002
 * [onCheckedChange] \u4e3a\u7a7a\u65f6\u53ea\u663e\u793a(\u6574\u884c\u53ef\u70b9\u65f6\u7528)\u3002
 */
@Composable
fun OrbitSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = OrbitTheme.colors
    val reduce = OrbitTheme.reduceMotion
    val position by animateFloatAsState(if (checked) 1f else 0f, OrbitMotion.switch(reduce), label = "switch")
    // \u7b80\u7ea6\u5217\u8868\u91cc\u6253\u5f00\u662f\u9ed1\u8272(\u6df1\u8272\u4e0b\u53cd\u8fc7\u6765:\u6d45\u8272\u5e95\u3001\u6df1\u8272\u5706\u94ae),\u4e0d\u7528\u5f3a\u8c03\u8272
    val plain = LocalPlainList.current
    val on = if (plain) c.ink else c.accent
    val track by animateColorAsState(if (checked) on else c.greySoft, OrbitMotion.switch(reduce), label = "switch-track")
    val thumb = if (plain && c.isDark && checked) c.surface else c.thumb
    val ring = c.floatShadow.copy(alpha = 0.12f)
    Box(
        modifier
            .then(
                if (onCheckedChange != null) Modifier.minimumInteractiveComponentSize()
                    .toggleable(checked, enabled = enabled, role = Role.Switch, interactionSource = null, indication = null, onValueChange = onCheckedChange)
                else Modifier,
            )
            .size(44.dp, 26.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .drawBehind {
                drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
                val r = 11.dp.toPx()
                val inset = 2.dp.toPx()
                val cx = inset + r + (size.width - 2 * (inset + r)) * position
                val center = Offset(cx, size.height / 2)
                drawCircle(ring, r + 0.6.dp.toPx(), center.copy(y = center.y + 0.5.dp.toPx()))
                drawCircle(thumb, r, center)
            },
    )
}

// ---------- \u80f6\u56ca ----------

enum class PillTone { Ok, Warn, Neutral, Accent }

/** \u72b6\u6001\u80f6\u56ca:\u53ef\u7528\u3001\u9700\u8981\u4f60\u3001\u5df2\u505c\u7528;\u5f3a\u8c03\u8272\u7684\u6807\u660e\u300c\u5728\u7528\u300d(\u4f8b\u5982\u6a21\u578b\u5728\u7ed9\u54ea\u4e2a\u7528\u9014\u5e72\u6d3b)\u3002 */
@Composable
fun StatusPill(text: String, tone: PillTone = PillTone.Neutral, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    // \u7b80\u7ea6\u5217\u8868:\u72b6\u6001\u5199\u6210\u7070\u5b57,\u53ea\u6709\u8981\u4f60\u5904\u7406\u7684\u7528\u6a59\u8272
    if (LocalPlainList.current) {
        Text(text, modifier, style = OrbitType.Value, color = if (tone == PillTone.Warn) c.warn else c.ink3, maxLines = 1)
        return
    }
    val (bg, fg) = when (tone) {
        PillTone.Ok -> c.okSoft to c.ok
        PillTone.Warn -> c.warnSoft to c.warn
        PillTone.Accent -> c.accentSoft to c.accent
        PillTone.Neutral -> c.greySoft to c.ink2
    }
    Text(
        text, modifier.background(bg, OrbitShapes.Pill).padding(horizontal = 9.dp, vertical = 3.dp),
        style = PillText, color = fg, maxLines = 1,
    )
}

private val PillText = OrbitType.Hint.copy(fontWeight = FontWeight.SemiBold)

// ---------- \u6309\u94ae ----------

/** \u4e3b\u6309\u94ae(\u5f3a\u8c03\u84dd\u5b9e\u5e95)\u3001\u6d45\u8272\u6b21\u6309\u94ae(\u767d\u5e95\u84dd\u5b57)\u3001\u6d45\u586b\u5145\u6309\u94ae\u3001\u6587\u5b57\u6309\u94ae\u3002 */
enum class ButtonKind { Primary, Secondary, Tonal, Text }

/** \u5927:\u9875\u9762\u5e95\u90e8 52;\u4e2d:\u5361\u7247\u91cc\u5e76\u6392 42;\u5c0f:\u884c\u5185 32 \u7684\u80f6\u56ca\u3002 */
enum class ButtonSize(val height: Dp, val shape: RoundedCornerShape, val text: TextStyle, val padding: Dp) {
    Large(OrbitSize.Button, OrbitShapes.Button, OrbitType.BodyStrong, 20.dp),
    Medium(42.dp, OrbitShapes.Chip, OrbitType.Body.copy(fontWeight = FontWeight.SemiBold), 14.dp),
    Small(32.dp, OrbitShapes.Card, OrbitType.Caption.copy(fontWeight = FontWeight.SemiBold), 14.dp),
}

/** \u6309\u94ae\u3002\u5bbd\u5ea6\u7531 [modifier] \u5b9a(\u94fa\u6ee1\u3001\u6309\u6743\u91cd\u5206\u6216\u5305\u4f4f\u6587\u5b57)\u3002 */
@Composable
fun OrbitButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Primary,
    size: ButtonSize = ButtonSize.Large,
    enabled: Boolean = true,
    maxLines: Int = 1,
) {
    val c = OrbitTheme.colors
    val shape = size.shape
    val (bg, fg) = when (kind) {
        ButtonKind.Primary -> c.accent to c.onAccent
        ButtonKind.Secondary -> c.surface to c.accent
        ButtonKind.Tonal -> c.fill to c.ink
        ButtonKind.Text -> Color.Transparent to c.accent
    }
    Box(
        modifier
            .then(if (kind == ButtonKind.Secondary) Modifier.cardSurface(c, shape) else Modifier.background(bg, shape))
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (maxLines == 1) Modifier.height(size.height).padding(horizontal = size.padding)
                else Modifier.heightIn(min = size.height).padding(horizontal = size.padding, vertical = 4.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = size.text, color = fg, textAlign = TextAlign.Center, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- \u5206\u6bb5\u63a7\u4ef6 ----------

/** \u5206\u6bb5\u63a7\u4ef6:\u6d45\u586b\u5145\u5e95,\u9009\u4e2d\u7684\u4e00\u6bb5\u662f\u767d\u8272\u6d6e\u8d77\u3002[tags] \u662f\u5404\u6bb5\u7684\u6d4b\u8bd5\u6807\u7b7e\u3002 */
@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tags: List<String>? = null,
) {
    val c = OrbitTheme.colors
    Row(modifier.fillMaxWidth().background(c.fill, SegmentOuter).padding(2.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(32.dp)
                    .then(
                        if (on) Modifier.shadow(1.dp, SegmentInner, clip = false, ambientColor = c.cardShadow, spotColor = c.cardShadow)
                            .background(c.surface, SegmentInner)
                        else Modifier,
                    )
                    .clip(SegmentInner)
                    .selectable(on, role = Role.Tab) { onSelect(i) }
                    .then(if (tags != null) Modifier.testTag(tags[i]) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = SegmentText, color = if (on) c.ink else c.ink2, maxLines = 1)
            }
        }
    }
}

private val SegmentOuter = OrbitShapes.Tile
private val SegmentInner = OrbitShapes.Tile
private val SegmentText = OrbitType.Caption.copy(fontWeight = FontWeight.Medium)

/** Mirrors horizontal navigation symbols in RTL while leaving non-directional artwork unchanged. */
@Composable
fun DirectionalIcon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val mirror = rtl && (icon == OrbitIcons.Back || icon == OrbitIcons.Forward || icon == OrbitIcons.Chevron)
    Icon(icon, contentDescription, modifier.graphicsLayer { if (mirror) scaleX = -1f }, tint = tint)
}

// ---------- \u9876\u680f ----------

/**
 * \u9876\u680f\u4e0a\u7684\u5706\u5f62\u56fe\u6807\u6309\u94ae,40dp\u3002[glass] \u4e3a\u771f\u65f6\u662f\u6d6e\u5728\u5185\u5bb9\u4e0a\u7684\u767d\u8272\u73bb\u7483\u5706\u3002
 * [badge] \u4e3a\u771f\u65f6\u53f3\u4e0a\u89d2\u4e00\u4e2a\u5f3a\u8c03\u8272\u5c0f\u5706\u70b9(\u6709\u522b\u7684\u4e8b\u5728\u8fdb\u884c);[enabled] \u4e3a\u5047\u65f6\u53d8\u6de1\u3001\u4e0d\u53ef\u70b9\u3002
 */
@Composable
fun BarIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    glass: Boolean = false,
    enabled: Boolean = true,
    badge: Boolean = false,
) {
    val c = OrbitTheme.colors
    Box(
        Modifier.size(OrbitSize.IconButton)
            .then(if (glass) Modifier.floatShadow(c, CircleShape).background(c.surface, CircleShape) else Modifier)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        DirectionalIcon(icon, label, Modifier.size(OrbitSize.Icon).alpha(if (enabled) 1f else 0.35f), tint = c.ink)
        if (badge) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 7.dp).size(8.dp)
                    .background(c.bg, CircleShape).padding(1.dp).background(c.accent, CircleShape),
            )
        }
    }
}

/**
 * \u9876\u680f:56 \u9ad8,\u5de6\u53f3\u5404\u4e00\u4e2a\u56fe\u6807\u6309\u94ae\u4f4d,\u6807\u9898\u5c45\u4e2d,\u53ef\u5e26\u4e00\u884c\u526f\u6807\u9898\u3002
 * \u5e95\u8272\u9ed8\u8ba4\u662f\u9875\u9762\u5e95\u8272,\u5185\u5bb9\u5728\u5b83\u4e0b\u9762\u6eda\u52a8\u65f6\u4e0d\u900f\u5b57\u3002
 */
@Composable
fun TopBar(
    title: String,
    left: ImageVector? = null,
    onLeft: () -> Unit = {},
    leftLabel: String = "",
    /** \u5de6\u8fb9\u6309\u94ae\u4e0a\u7684\u5c0f\u5706\u70b9,\u89c1 [BarIconButton]\u3002 */
    leftBadge: Boolean = false,
    right: (@Composable RowScope.() -> Unit)? = null,
    subtitle: String? = null,
    subtitleColor: Color = Color.Unspecified,
    background: Color = OrbitTheme.colors.bg,
    titleModifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    Box(Modifier.fillMaxWidth().pageBackground(background).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            Modifier.fillMaxWidth().height(OrbitSize.TopBar).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (left != null) BarIconButton(left, leftLabel, onLeft, badge = leftBadge) else Spacer(Modifier.size(OrbitSize.IconButton))
            Column(Modifier.weight(1f).padding(horizontal = 4.dp).then(titleModifier), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Text(title, style = OrbitType.Title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrEmpty()) {
                    Text(
                        subtitle, style = OrbitType.Hint, fontWeight = FontWeight.Medium,
                        color = if (subtitleColor == Color.Unspecified) c.ink3 else subtitleColor, maxLines = 1,
                    )
                }
            }
            if (right != null) Row(verticalAlignment = Alignment.CenterVertically, content = right)
            else Spacer(Modifier.size(OrbitSize.IconButton))
        }
    }
}

// ---------- \u9009\u62e9\u80f6\u56ca ----------

/** \u53ef\u9009\u7684\u80f6\u56ca(\u670d\u52a1\u5546\u3001\u63a5\u53e3\u7c7b\u578b):34 \u9ad8,\u767d\u5361\u5e95;\u9009\u4e2d\u65f6\u6df1\u8272\u5b9e\u5e95\u3001\u53cd\u8272\u5b57\u3002[small] \u662f\u884c\u5185\u7684\u5c0f\u53f7\u3002 */
@Composable
fun SelectChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    enabled: Boolean = true,
) {
    val c = OrbitTheme.colors
    val shape = if (small) SmallChipShape else OrbitShapes.Pill
    Box(
        modifier
            .then(
                when {
                    selected && !enabled -> Modifier.background(c.ink.copy(alpha = 0.38f), shape)
                    selected -> Modifier.background(c.ink, shape)
                    small -> Modifier.background(c.fill, shape)
                    else -> Modifier.cardSurface(c, shape)
                },
            )
            .clip(shape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .height(if (small) 28.dp else 34.dp)
            .padding(horizontal = if (small) 10.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, style = if (small) SmallChipText else ChipText, maxLines = 1, softWrap = false,
            color = when {
                selected -> c.bg
                !enabled -> c.ink.copy(alpha = 0.38f)
                else -> c.ink
            },
        )
    }
}

private val SmallChipShape = OrbitShapes.Tile
private val ChipText = OrbitType.Body.copy(fontWeight = FontWeight.Medium)
private val SmallChipText = OrbitType.Hint.copy(fontWeight = FontWeight.Medium)

// ---------- \u5c0f\u6807\u7b7e ----------

enum class TagTone { Neutral, Accent }

/** \u80fd\u529b\u5c0f\u6807\u7b7e(\u5de5\u5177\u8c03\u7528\u3001\u770b\u56fe\u300164K):11 / 600,\u5706\u89d2 7\u3002 */
@Composable
fun CapabilityTag(text: String, tone: TagTone = TagTone.Neutral) {
    val c = OrbitTheme.colors
    val (bg, fg) = if (tone == TagTone.Accent) c.accentSoft to c.accent else c.greySoft to c.ink2
    Text(text, Modifier.background(bg, TagShape).padding(horizontal = 7.dp, vertical = 2.dp), style = TagText, color = fg, maxLines = 1)
}

private val TagShape = OrbitShapes.Tile
private val TagText = OrbitType.Micro.copy(fontWeight = FontWeight.SemiBold)

// ---------- \u5206\u9875\u70b9 ----------

/** \u4e0a\u624b\u6d41\u7a0b\u5e95\u90e8\u7684\u5206\u9875\u70b9:\u5f53\u524d\u4e00\u6b65\u662f 18 \u5bbd\u7684\u5f3a\u8c03\u8272\u77ed\u6761,\u5176\u4f59\u662f 6 \u7684\u7070\u70b9\u3002 */
@Composable
fun ProgressDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        repeat(count) { i ->
            Box(Modifier.size(if (i == current) 18.dp else 6.dp, 6.dp).background(if (i == current) c.accent else c.hair, CircleShape))
        }
    }
}
