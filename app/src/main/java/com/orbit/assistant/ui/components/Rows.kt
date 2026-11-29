package com.orbit.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlin.math.roundToInt

/** \u5206\u7ec4\u5c0f\u6807\u9898:13 / 500,\u8f85\u52a9\u6587\u5b57\u8272\u3002 */
@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 8.dp, bottom = 8.dp), style = OrbitType.Label, color = OrbitTheme.colors.ink3)
}

/** \u5206\u7ec4\u4e0b\u9762\u7684\u8bf4\u660e,\u548c\u5361\u7247\u91cc\u7684\u6587\u5b57\u5bf9\u9f50\u3002 */
@Composable
fun FooterNote(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Text(
        text, modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        style = OrbitType.Hint, color = color.takeOrElse { OrbitTheme.colors.ink3 },
    )
}

/** \u4e00\u884c\u6458\u8981 + \u53ef\u5c55\u5f00\u7684\u300c\u8be6\u60c5\u300d:\u9ed8\u8ba4\u53ea\u663e\u793a [summary],\u70b9\u300c\u8be6\u60c5\u300d\u5c55\u5f00 [detail] \u5168\u6587\u3002\u95f4\u8ddd\u7531\u8c03\u7528\u65b9\u7528 [modifier] \u7ed9\u3002 */
@Composable
fun DetailNote(summary: String, detail: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Text(summary, style = OrbitType.Hint, color = OrbitTheme.colors.ink3)
        if (detail.isNotBlank()) {
            Row(
                Modifier.clickable { open = !open }.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DirectionalIcon(
                    OrbitIcons.Chevron, null,
                    Modifier.size(OrbitSize.SmallIcon).rotate(if (open) 90f else 0f),
                    tint = OrbitTheme.colors.accent,
                )
                Text(
                    tr(R.string.details), Modifier.padding(start = 2.dp),
                    style = OrbitType.Hint.copy(fontWeight = FontWeight.SemiBold), color = OrbitTheme.colors.accent,
                )
            }
            if (open) {
                Text(detail, Modifier.padding(top = 6.dp), style = OrbitType.Hint, color = OrbitTheme.colors.ink2)
            }
        }
    }
}

/** \u56fe\u6807\u5757\u7684\u5e95\u8272\u548c\u56fe\u5f62\u8272\u3002\u9ed8\u8ba4\u4e2d\u6027;\u53ea\u6709\u72b6\u6001\u624d\u4e0a\u8272\u3002 */
enum class TileTone {
    Neutral, Accent, Ok, Warn, Bad;

    fun colors(c: OrbitColors): Pair<Color, Color> = when (this) {
        Neutral -> c.neutralSoft to c.ink
        Accent -> c.accentSoft to c.accent
        Ok -> c.okSoft to c.ok
        Warn -> c.warnSoft to c.warn
        Bad -> c.badSoft to c.bad
    }
}

/**
 * \u884c\u5de6\u8fb9\u7684\u56fe\u6807\u5757:30dp\u3001\u5706\u89d2 9,\u91cc\u9762\u56fe\u5f62 18dp\u3002
 * [brandTile] \u975e\u7a7a\u65f6\u662f\u81ea\u7740\u8272\u7684\u54c1\u724c\u6807:\u5e95\u8272\u7528\u5b83(\u4e24\u79cd\u6a21\u5f0f\u4e00\u81f4),\u56fe\u5f62\u4fdd\u7559\u81ea\u8eab\u989c\u8272\u3002
 */
@Composable
fun IconTile(icon: ImageVector, tone: TileTone = TileTone.Neutral, brandTile: Color? = null) {
    val (bg, fg) = if (brandTile != null) (brandTile to Color.Unspecified) else tone.colors(OrbitTheme.colors)
    // \u7b80\u7ea6\u5217\u8868:\u56fe\u6807\u76f4\u63a5\u753b,\u4e0d\u57ab\u5e95\u5757;\u5360\u4f4d\u5bbd\u5ea6\u4e0d\u53d8,\u5206\u9694\u7ebf\u548c\u6587\u5b57\u4ecd\u5bf9\u9f50
    if (brandTile == null && LocalPlainList.current) {
        Box(Modifier.size(OrbitSize.Tile), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = if (tone == TileTone.Neutral || tone == TileTone.Ok) OrbitTheme.colors.ink else fg)
        }
        return
    }
    Box(Modifier.size(OrbitSize.Tile).background(bg, OrbitShapes.Tile), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(OrbitSize.TileIcon), tint = fg)
    }
}

/** \u884c\u4e0e\u884c\u4e4b\u95f4\u7684\u5206\u9694\u7ebf,\u4ece [start] \u753b\u5230\u53f3\u8fb9;\u5206\u7ec4\u9996\u884c([first])\u4e0d\u753b\u3002 */
private fun Modifier.topHairline(first: Boolean, start: Dp, color: Color): Modifier =
    if (first) this
    else drawBehind {
        val y = 0.25.dp.toPx()
        drawLine(color, Offset(start.toPx(), y), Offset(size.width, y), strokeWidth = 0.5.dp.toPx())
    }

/** \u6709\u56fe\u6807\u5757\u65f6\u6587\u5b57\u4ece\u8fd9\u91cc\u5f00\u59cb:\u5de6\u8fb9\u8ddd 16 + \u56fe\u6807\u5757 30 + \u95f4\u8ddd 14\u3002 */
private val TextStartWithIcon = 60.dp
private val TextStartPlain = 16.dp

/**
 * \u5217\u8868\u884c:\u5de6\u8fb9\u56fe\u6807\u5757\u53ef\u9009,\u4e2d\u95f4\u6807\u9898\u548c\u8bf4\u660e,\u53f3\u8fb9\u662f [trailing](\u503c\u3001\u80f6\u56ca\u3001\u5f00\u5173\u3001\u7bad\u5934)\u3002
 * [detail] \u662f\u8bf4\u660e\u4e0b\u9762\u518d\u4e00\u884c\u7684\u5c0f\u5b57(\u5982\u300c\u4e0a\u6b21\u7ed3\u679c\u300d),\u989c\u8272\u7531 [detailColor] \u5b9a\u3002
 * [first] \u4e3a\u5206\u7ec4\u9996\u884c\u65f6\u4e0d\u753b\u4e0a\u5206\u9694\u7ebf;[onClick] \u4e3a\u7a7a\u65f6\u6574\u884c\u4e0d\u53ef\u70b9\u3002
 */
@Composable
fun ListRow(
    icon: ImageVector?,
    title: String,
    subtitle: String? = null,
    first: Boolean = false,
    titleColor: Color = Color.Unspecified,
    tone: TileTone = TileTone.Neutral,
    brandTile: Color? = null,
    detail: String? = null,
    detailColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** \u6807\u9898\u6700\u591a\u51e0\u884c,\u8d85\u51fa\u7701\u7565(\u5217\u8868\u91cc\u7684\u957f\u6807\u9898\u7528 1)\u3002 */
    titleMaxLines: Int = Int.MAX_VALUE,
    /** \u89e3\u91ca\u8fd9\u4e00\u884c\u662f\u4ec0\u4e48\u7684\u8bf4\u660e:\u7b80\u7ea6\u5217\u8868\u91cc\u6536\u5230\u5361\u7247\u4e0b\u9762\u5f53\u811a\u6ce8,\u522b\u5904\u7167\u65e7\u663e\u793a\u5728\u6807\u9898\u4e0b\u3002 */
    note: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = OrbitTheme.colors
    val noteInCard = rememberCardNote(title, note)
    val icon = if (brandTile != null) icon else rememberCardIcon(icon)
    val sub = listOfNotNull(subtitle?.takeIf { it.isNotEmpty() }, note?.takeIf { !noteInCard && it.isNotEmpty() }).joinToString("\n").ifEmpty { null }
    Row(
        modifier.fillMaxWidth()
            .topHairline(first, if (icon != null) TextStartWithIcon else TextStartPlain, c.hair)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = OrbitSize.RowMin)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            IconTile(icon, tone, brandTile)
            Spacer(Modifier.width(RowGap))
        }
        Column(Modifier.weight(1f).padding(vertical = 11.dp)) {
            Text(title, style = OrbitType.Body, color = titleColor.takeOrElse { c.ink },
                maxLines = titleMaxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (!sub.isNullOrEmpty()) Text(sub, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3)
            if (!detail.isNullOrEmpty()) Text(detail, Modifier.padding(top = 2.dp), style = OrbitType.Hint, color = detailColor.takeOrElse { c.ink3 })
        }
        // \u884c\u5c3e\u6700\u591a\u5360\u6807\u9898\u65c1\u53ef\u7528\u5bbd\u5ea6\u7684\u4e00\u534a\u51fa\u5934:\u503c\u518d\u957f\u4e5f\u53ea\u7701\u7565\u503c,\u6807\u9898\u4e0d\u88ab\u6324\u6ca1
        Row(
            Modifier.trailingSlot(TrailingMaxFraction, RowGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RowGap),
            content = trailing,
        )
    }
}

/** \u884c\u91cc\u56fe\u6807\u5757\u3001\u6807\u9898\u3001\u884c\u5c3e\u4e4b\u95f4\u7684\u95f4\u8ddd\u3002 */
private val RowGap = 14.dp

/** \u884c\u5c3e([ListRow] \u7684 trailing)\u6700\u591a\u5360\u56fe\u6807\u5757\u4ee5\u5916\u5bbd\u5ea6\u7684\u6bd4\u4f8b\u3002 */
private const val TrailingMaxFraction = 0.52f

/**
 * \u884c\u5c3e\u7684\u4f4d\u7f6e:\u5bbd\u5ea6\u4e0d\u8d85\u8fc7\u7236\u5e03\u5c40\u7ed9\u7684\u6700\u5927\u5bbd\u5ea6\u7684 [fraction](\u5bbd\u5ea6\u4e0d\u53d7\u9650\u65f6\u4e0d\u7ba1),\u6709\u5185\u5bb9\u65f6\u524d\u9762\u7a7a\u51fa [gap],
 * \u6ca1\u5185\u5bb9\u65f6\u6574\u5757\u4e0d\u5360\u5730\u65b9(\u548c\u4ee5\u524d\u4e00\u6837,\u6807\u9898\u4e00\u76f4\u6392\u5230\u884c\u5c3e)\u3002\u4e00\u6b21\u6d4b\u91cf,\u4e0d\u7528\u5b50\u7ec4\u5408\u3002
 */
private fun Modifier.trailingSlot(fraction: Float, gap: Dp) = layout { measurable, constraints ->
    val gapPx = gap.roundToPx()
    val c = if (constraints.hasBoundedWidth) {
        val max = ((constraints.maxWidth * fraction).roundToInt() - gapPx).coerceAtLeast(0)
        constraints.copy(minWidth = 0, maxWidth = max)
    } else constraints.copy(minWidth = 0)
    val p = measurable.measure(c)
    if (p.width == 0) layout(0, p.height) {}
    else layout(p.width + gapPx, p.height) { p.placeRelative(gapPx, 0) }
}

enum class ValueTone { Plain, Ok, Warn, Bad, Link }

/** \u884c\u5c3e\u7684\u503c\u3002\u653e\u4e0d\u4e0b\u65f6\u7701\u7565,\u628a\u4f4d\u7f6e\u5148\u8ba9\u7ed9\u540c\u4e00\u884c\u5c3e\u7684\u5f00\u5173\u3001\u7bad\u5934\u3002 */
@Composable
fun RowScope.RowValue(text: String, tone: ValueTone = ValueTone.Plain, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Text(
        text, modifier.weight(1f, fill = false), style = OrbitType.Value,
        fontWeight = if (tone == ValueTone.Link) FontWeight.Medium else FontWeight.Normal,
        color = when (tone) {
            ValueTone.Plain -> c.ink3
            // \u7b80\u7ea6\u5217\u8868\u91cc\u300c\u6b63\u5e38\u300d\u4e0d\u4e0a\u8272,\u53ea\u6709\u8981\u4f60\u5904\u7406\u7684\u624d\u6709\u989c\u8272
            ValueTone.Ok -> if (LocalPlainList.current) c.ink3 else c.ok
            ValueTone.Warn -> c.warn
            ValueTone.Bad -> c.bad
            ValueTone.Link -> c.accent
        },
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
}

/** \u884c\u5c3e\u7684\u5c0f\u7bad\u5934:\u70b9\u8fdb\u53bb\u8fd8\u6709\u4e00\u9875\u3002 */
@Composable
fun RowChevron() {
    DirectionalIcon(OrbitIcons.Chevron, null, Modifier.size(OrbitSize.SmallIcon), tint = OrbitTheme.colors.ink3)
}

/** \u5355\u9009\u884c:\u5de6\u8fb9\u5706\u5708,\u9009\u4e2d\u65f6\u5b9e\u5fc3\u5f3a\u8c03\u8272\u3002\u5206\u9694\u7ebf\u4ece\u6587\u5b57\u5904\u5f00\u59cb\u3002 */
@Composable
fun RadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    first: Boolean = false,
    enabled: Boolean = true,
    titleStyle: TextStyle = OrbitType.Body,
    /** \u6807\u9898\u4e0b\u9762\u7684\u9644\u52a0\u5185\u5bb9(\u4f8b\u5982\u80fd\u529b\u5c0f\u6807\u7b7e)\u3002 */
    below: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** \u8fd9\u4e00\u9879\u7684\u8bf4\u660e:\u7b80\u7ea6\u5217\u8868\u91cc\u53ea\u5728\u9009\u4e2d\u65f6\u663e\u793a\u5728\u5361\u7247\u4e0b\u9762,\u522b\u5904\u663e\u793a\u5728\u6807\u9898\u4e0b\u3002 */
    note: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = OrbitTheme.colors
    val noteInCard = rememberCardNote(title, note, selected)
    val sub = listOfNotNull(subtitle?.takeIf { it.isNotEmpty() }, note?.takeIf { !noteInCard && it.isNotEmpty() }).joinToString("\n").ifEmpty { null }
    Row(
        modifier.fillMaxWidth()
            .topHairline(first, 50.dp, c.hair)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioMark(selected, enabled)
        Column(Modifier.weight(1f).padding(vertical = 9.dp)) {
            Text(title, style = titleStyle, color = if (enabled) c.ink else c.ink3)
            if (!sub.isNullOrEmpty()) Text(sub, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3)
            if (below != null) Box(Modifier.padding(top = 4.dp)) { below() }
        }
        trailing()
    }
}

@Composable
private fun RadioMark(selected: Boolean, enabled: Boolean = true) {
    val c = OrbitTheme.colors
    if (selected && enabled) {
        // \u7b80\u7ea6\u5217\u8868\u91cc\u9009\u4e2d\u7528\u6b63\u6587\u8272(\u548c\u9ed1\u8272\u5f00\u5173\u4e00\u81f4),\u522b\u5904\u7528\u5f3a\u8c03\u8272
        val fill = if (LocalPlainList.current) c.ink else c.accent
        Box(Modifier.size(22.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).background(if (LocalPlainList.current) c.surface else c.onAccent, CircleShape))
        }
    } else {
        Box(Modifier.size(22.dp).border(1.6.dp, c.hair, CircleShape))
    }
}

/**
 * \u5361\u7247\u91cc\u7684\u8f93\u5165\u884c:\u5de6\u8fb9\u56fa\u5b9a\u5bbd\u7684\u6807\u9898,\u53f3\u8fb9\u5355\u884c\u8f93\u5165\u6846(\u7a7a\u65f6\u663e\u793a [placeholder])\u3002
 * [secret] \u4e3a\u771f\u65f6\u6309\u5bc6\u7801\u663e\u793a;[trailing] \u653e\u5728\u8f93\u5165\u6846\u53f3\u8fb9(\u4f8b\u5982\u300c\u663e\u793a\u300d)\u3002
 * [onClear] \u975e\u7a7a\u4e14\u8f93\u5165\u6846\u91cc\u6709\u5b57\u65f6,\u5728\u6587\u5b57\u53f3\u8fb9\u653e\u4e00\u4e2a\u6e05\u7a7a\u6309\u94ae(\u548c\u641c\u7d22\u6846\u7684\u53c9\u540c\u4e00\u5957)\u3002
 */
@Composable
fun InputRow(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    first: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    labelWidth: Dp = 84.dp,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    clearDescription: String = "",
    clearModifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().topHairline(first, TextStartPlain, c.hair).keepsKeyboard()
            .heightIn(min = OrbitSize.RowMin).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(labelWidth), style = OrbitType.Body, color = c.ink)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = OrbitType.Body, color = c.ink3, maxLines = 1)
            BasicTextField(
                value, onChange, modifier.fillMaxWidth(), singleLine = true,
                textStyle = OrbitType.Body.copy(color = c.ink, textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            )
        }
        if (onClear != null && value.isNotEmpty()) {
            FieldClearButton(clearDescription, onClear, clearModifier.padding(start = 4.dp))
        }
        if (trailing != null) Box(Modifier.padding(start = 8.dp)) { trailing() }
    }
}

/**
 * \u5361\u7247\u91cc\u548c [InputRow] \u6392\u6210\u4e00\u5217\u7684\u9009\u62e9\u884c:\u5de6\u8fb9\u540c\u6837\u5bbd\u7684\u6807\u9898,\u73b0\u5728\u9009\u7684\u503c\u4ece\u8f93\u5165\u6846\u91cc\u6587\u5b57\u7684\u4f4d\u7f6e\u8d77\u6392,\u884c\u5c3e\u4e00\u4e2a\u5c0f\u7bad\u5934;
 * \u70b9\u4e86\u7531\u8c03\u7528\u65b9\u5f39\u51fa\u9009\u62e9\u3002\u540c\u4e00\u5f20\u5361\u7247\u91cc\u65e2\u6709\u8f93\u5165\u884c\u53c8\u6709\u9009\u62e9\u884c\u65f6\u7528\u5b83,\u4e24\u79cd\u884c\u7684\u5185\u5bb9\u4e0a\u4e0b\u5bf9\u9f50\u3002
 */
@Composable
fun PickRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    first: Boolean = false,
    labelWidth: Dp = 84.dp,
    modifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    Row(
        modifier.fillMaxWidth().topHairline(first, TextStartPlain, c.hair)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = OrbitSize.RowMin).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(labelWidth), style = OrbitType.Body, color = c.ink)
        Text(
            value, Modifier.weight(1f), style = OrbitType.Body, color = c.ink,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        RowChevron()
    }
}

/** \u8f93\u5165\u6846\u672b\u5c3e\u7684\u53c9:\u70b9\u4e00\u4e0b\u6e05\u7a7a\u3002\u548c\u641c\u7d22\u6846\u7684\u6e05\u7a7a\u6309\u94ae\u540c\u4e00\u5957\u5927\u5c0f\u548c\u989c\u8272,\u53ea\u5728\u6709\u5185\u5bb9\u65f6\u7531\u8c03\u7528\u65b9\u653e\u51fa\u6765\u3002 */
@Composable
fun FieldClearButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(30.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = description) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.Close, description, Modifier.size(14.dp), tint = OrbitTheme.colors.ink3)
    }
}

/** \u5361\u7247\u91cc\u81ea\u5df1\u6392\u7248\u7684\u5757\u4e4b\u95f4\u7684\u5206\u9694\u7ebf,\u4ece [start] \u753b\u5230\u53f3\u8fb9\u3002 */
@Composable
fun Hairline(start: Dp = TextStartWithIcon) {
    Box(Modifier.fillMaxWidth().padding(start = start).height(0.5.dp).background(OrbitTheme.colors.hair))
}
