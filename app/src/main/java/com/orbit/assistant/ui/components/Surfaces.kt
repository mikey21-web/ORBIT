package com.orbit.assistant.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.LocalSkinBackdrop
import com.orbit.assistant.ui.theme.SkinBackdrop
import com.orbit.assistant.ui.theme.rememberSkinBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy

/**
 * \u9875\u9762\u5e95:\u5e72\u51c0\u7684\u8fd1\u767d(\u6df1\u8272\u4e0b\u8fd1\u9ed1),\u4e0d\u52a0\u6e10\u53d8\u3002
 * \u8bbe\u4e86\u80cc\u666f\u56fe\u7247\u65f6\u94fa\u6ee1\u56fe\u7247\u3001\u518d\u76d6\u4e00\u5c42\u540c\u8272\u906e\u7f69(\u89c1 [SkinBackdrop]),\u5361\u7247\u548c\u6587\u5b57\u7167\u65e7\u3002
 */
@Composable
fun PageBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val backdrop = rememberSkinBackdrop()
    // \u6709\u6ca1\u6709\u56fe\u90fd\u662f\u540c\u4e00\u4e2a\u7ed3\u6784:\u56fe\u662f\u5f02\u6b65\u8bfb\u7684,\u6362\u7ed3\u6784\u4f1a\u8ba9\u91cc\u9762\u7684\u9875\u9762\u6574\u4e2a\u91cd\u5efa\u3001\u4e22\u6389\u72b6\u6001
    Box(
        modifier.fillMaxSize().background(OrbitTheme.colors.bg).then(
            if (backdrop == null) Modifier else Modifier
                .onGloballyPositioned { backdrop.pageOrigin = it.positionInRoot(); backdrop.pageSize = it.size }
                .drawBehind { backdrop.draw(this, backdrop.pageOrigin) },
        ),
    ) {
        CompositionLocalProvider(LocalSkinBackdrop provides backdrop) { content() }
    }
}

/**
 * \u9875\u9762\u5e95\u8272:\u9876\u680f\u3001\u8f93\u5165\u680f\u5e95\u4e0b\u7684\u6e10\u9690\u8fd9\u4e9b\u8981\u6321\u4f4f\u6eda\u52a8\u5185\u5bb9\u7684\u5730\u65b9\u7528\u5b83\u3002
 * \u6709\u80cc\u666f\u56fe\u7247\u4e14 [color] \u5c31\u662f\u9875\u9762\u5e95\u8272\u65f6,\u7167\u7740\u540c\u4e00\u4f4d\u7f6e\u753b\u4e00\u5757\u9875\u9762\u80cc\u666f,\u548c\u9875\u9762\u5e95\u8fde\u6210\u4e00\u7247;
 * [fade] \u662f\u4ece\u900f\u660e\u5230\u9875\u9762\u5e95\u8272\u7684\u6e10\u53d8,\u6709\u80cc\u666f\u56fe\u7247\u65f6\u5f53\u4f5c\u900f\u660e\u5ea6\u7684\u906e\u7f69\u7528\u3002
 */
fun Modifier.pageBackground(color: Color, fade: Brush? = null): Modifier = composed {
    val backdrop = LocalSkinBackdrop.current
    if (backdrop == null || color != OrbitTheme.colors.bg) return@composed if (fade != null) background(fade) else background(color)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val placed = onGloballyPositioned { origin = it.positionInRoot() }
    if (fade == null) {
        placed.drawBehind { backdrop.draw(this, origin) }
    } else {
        // \u5148\u753b\u80cc\u666f,\u518d\u6309\u6e10\u53d8\u7684\u900f\u660e\u5ea6\u88c1\u6389:\u4e0a\u9762\u900f\u660e\u3001\u4e0b\u9762\u5b9e
        placed.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                backdrop.draw(this, origin)
                drawRect(fade, blendMode = BlendMode.DstIn)
            }
    }
}

/** \u5361\u7247\u7684\u5e95:\u767d\u5e95 + \u9ed1 5% \u63cf\u8fb9 + \u6781\u6de1\u9634\u5f71;\u6df1\u8272\u4e0b\u53ea\u6709\u63cf\u8fb9\u3002 */
fun Modifier.cardSurface(colors: OrbitColors, shape: Shape = OrbitShapes.Card): Modifier =
    (if (colors.cardShadow.alpha > 0f) {
        shadow(6.dp, shape, clip = false, ambientColor = colors.cardShadow.copy(alpha = 0.45f), spotColor = colors.cardShadow.copy(alpha = 0.16f))
    } else this)
        .background(colors.surface, shape)
        .border(0.5.dp, colors.edge, shape)

/** \u60ac\u6d6e\u5143\u7d20\u7684\u9634\u5f71(\u8f93\u5165\u680f\u3001\u6d6e\u5728\u5185\u5bb9\u4e0a\u7684\u6309\u94ae)\u3002 */
fun Modifier.floatShadow(colors: OrbitColors, shape: Shape): Modifier =
    shadow(14.dp, shape, clip = false, ambientColor = colors.floatShadow.copy(alpha = 0.3f), spotColor = colors.floatShadow.copy(alpha = 0.35f))

/** \u4e00\u5f20\u5361\u7247,\u5185\u5bb9\u88c1\u5728\u5706\u89d2\u91cc(\u884c\u7684\u6309\u538b\u6548\u679c\u4e0d\u51fa\u89d2)\u3002 */
@Composable
fun OrbitCard(modifier: Modifier = Modifier, shape: Shape = if (LocalPlainList.current) PlainCardShape else OrbitShapes.Card, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().cardSurface(OrbitTheme.colors, shape).clip(shape), content = content)
}

/**
 * \u5206\u7ec4\u5361\u7247:\u4e00\u7ec4 [ListRow]\u3002\u4e0b\u9762\u81ea\u5e26 12dp \u95f4\u8ddd,\u548c\u4e0b\u4e00\u7ec4\u7684 [GroupLabel](\u4e0a 8)\u5408\u8d77\u6765\u662f\u5206\u7ec4\u4e4b\u95f4\u7684 20\u3002
 * \u884c\u4e0e\u884c\u7684\u5206\u9694\u7ebf\u7531\u884c\u81ea\u5df1\u753b,\u4ece\u6587\u5b57\u5904\u5f00\u59cb\u3002
 */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (!LocalPlainList.current) {
        OrbitCard(modifier.padding(bottom = 12.dp), content = content)
        return
    }
    // \u7b80\u7ea6\u5217\u8868:\u884c\u7684\u8bf4\u660e([ListRow] / [RadioRow] \u7684 note)\u4e0d\u8fdb\u884c\u91cc,\u6536\u5230\u5361\u7247\u4e0b\u9762\u5f53\u811a\u6ce8
    val notes = remember { CardNotes() }
    Column(modifier.padding(bottom = 12.dp)) {
        CompositionLocalProvider(LocalCardNotes provides notes) { OrbitCard(content = content) }
        val text = notes.footnote()
        if (text != null) {
            Text(text, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                style = OrbitType.Hint, color = OrbitTheme.colors.ink3)
        }
    }
}

/** \u4e00\u5f20\u5361\u7247\u91cc\u5404\u884c\u4ea4\u4e0a\u6765\u7684\u8bf4\u660e\u3002 */
class CardNotes {
    internal class Note(val title: String, val text: String, val selected: Boolean?)
    internal val items = androidx.compose.runtime.mutableStateMapOf<Any, Note>()
    /** \u5404\u884c\u7684\u56fe\u6807(\u6ca1\u6709\u56fe\u6807\u8bb0 null)\u3002 */
    internal val icons = androidx.compose.runtime.mutableStateMapOf<Any, Any?>()

    /** \u540c\u4e00\u7ec4\u91cc\u540c\u4e00\u4e2a\u56fe\u6807\u51fa\u73b0\u4e09\u6b21\u4ee5\u4e0a,\u6216\u6709\u7684\u884c\u6709\u56fe\u6807\u6709\u7684\u6ca1\u6709,\u6574\u7ec4\u90fd\u4e0d\u653e\u56fe\u6807:\u56fe\u6807\u53ea\u5728\u80fd\u5e2e\u4f60\u533a\u5206\u65f6\u51fa\u73b0\u3002 */
    internal val hideIcons: Boolean
        get() {
            val all = icons.values.toList()
            if (all.size < 2) return false
            val shown = all.filterNotNull()
            return shown.isNotEmpty() && (shown.size < all.size || shown.groupingBy { it }.eachCount().values.any { it >= 3 })
        }

    /** \u5355\u9009\u7ec4\u53ea\u8bf4\u9009\u4e2d\u90a3\u9879;\u53ea\u6709\u4e00\u6761\u5c31\u76f4\u63a5\u8bf4;\u591a\u6761\u6309\u300c\u6807\u9898:\u8bf4\u660e\u300d\u9010\u884c\u5217\u51fa\u3002 */
    internal fun footnote(): String? {
        val all = items.values.toList()
        if (all.isEmpty()) return null
        all.firstOrNull { it.selected == true }?.let { return it.text }
        if (all.any { it.selected != null }) return null
        if (all.size == 1) return all[0].text
        return all.joinToString("\n") { "${it.title}:${it.text}" }
    }
}

val LocalCardNotes = androidx.compose.runtime.staticCompositionLocalOf<CardNotes?> { null }

/** \u628a\u8fd9\u4e00\u884c\u7684\u8bf4\u660e\u4ea4\u7ed9\u6240\u5728\u5361\u7247;\u4e0d\u5728\u7b80\u7ea6\u5217\u8868\u7684\u5361\u7247\u91cc\u65f6\u8fd4\u56de false,\u7531\u884c\u81ea\u5df1\u663e\u793a\u3002 */
@Composable
internal fun rememberCardNote(title: String, note: String?, selected: Boolean? = null): Boolean {
    val sink = LocalCardNotes.current ?: return false
    if (note.isNullOrEmpty()) return true
    val key = remember { Any() }
    androidx.compose.runtime.DisposableEffect(sink, key) { onDispose { sink.items.remove(key) } }
    androidx.compose.runtime.SideEffect { sink.items[key] = CardNotes.Note(title, note, selected) }
    return true
}

/** \u72b6\u6001\u5361:\u5de6\u8fb9\u5706\u5f62\u56fe\u6807,\u53f3\u8fb9\u6807\u9898\u548c\u8bf4\u660e\u3002\u7528\u4e8e\u9875\u9762\u9876\u4e0a\u7684\u603b\u72b6\u6001\u3002 */
@Composable
fun StateCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    tone: TileTone = TileTone.Neutral,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = OrbitTheme.colors
    OrbitCard(modifier.padding(bottom = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val (bg, fg) = tone.colors(c)
            if (LocalPlainList.current) {
                // \u7b80\u7ea6\u5217\u8868:\u4e0d\u753b\u5706\u5e95;\u6b63\u5e38\u72b6\u6001\u7528\u6b63\u6587\u8272,\u53ea\u6709\u8981\u4f60\u5904\u7406\u7684\u624d\u4e0a\u8272
                val tint = if (tone == TileTone.Neutral || tone == TileTone.Ok) c.ink else fg
                Icon(icon, null, Modifier.size(22.dp), tint = tint)
            } else Box(Modifier.size(36.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = fg)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = OrbitType.BodyStrong, color = c.ink)
                if (!subtitle.isNullOrEmpty()) Text(subtitle, style = OrbitType.Caption, color = c.ink3)
            }
            trailing()
        }
    }
}

// ---------- \u60ac\u6d6e\u73bb\u7483 ----------

/** \u80fd\u505a\u80cc\u666f\u6a21\u7cca(\u5b89\u5353 12 \u8d77\u6709 RenderEffect);\u4e0d\u80fd\u65f6\u73bb\u7483\u9000\u56de\u4e0d\u900f\u660e\u7684\u5361\u7247\u5e95\u3002 */
val GlassBlurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** \u73bb\u7483\u540e\u9762\u90a3\u5c42\u5185\u5bb9\u7684\u753b\u9762:\u5185\u5bb9\u7528 [glassSource] \u753b\u8fdb\u6765,[GlassBar] \u53d6\u5b83\u6a21\u7cca\u540e\u57ab\u5728\u81ea\u5df1\u5e95\u4e0b\u3002 */
@Stable
class GlassBackdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
}

/** \u4e0d\u652f\u6301\u6a21\u7cca\u65f6\u4e3a null,[GlassBar] \u5c31\u7528\u4e0d\u900f\u660e\u5e95\u3002 */
@Composable
fun rememberGlassBackdrop(): GlassBackdrop? {
    if (!GlassBlurSupported) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** \u628a\u8fd9\u5757\u5185\u5bb9\u8bb0\u6210\u73bb\u7483\u7684\u80cc\u666f\u3002\u73bb\u7483\u672c\u8eab\u4e0d\u80fd\u5728\u8fd9\u5757\u5185\u5bb9\u91cc\u9762\u3002 */
fun Modifier.glassSource(backdrop: GlassBackdrop?): Modifier =
    if (backdrop == null) this
    else onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

private val GlassBlur = BlurEffect(30f, 30f, TileMode.Clamp)

/**
 * \u73bb\u7483\u8f93\u5165\u680f\u7684\u5916\u58f3:\u534a\u900f\u660e\u5e95 + \u80cc\u666f\u6a21\u7cca + \u60ac\u6d6e\u9634\u5f71,\u9ad8\u81f3\u5c11 52\u3002
 * [backdrop] \u4e3a null(\u4e0d\u652f\u6301\u6a21\u7cca\u3001\u6216\u540e\u9762\u6ca1\u6709\u5185\u5bb9)\u65f6\u7528\u4e0d\u900f\u660e\u5e95\u3002
 */
@Composable
fun GlassBar(
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = null,
    shape: Shape = OrbitShapes.Composer,
    content: @Composable RowScope.() -> Unit,
) {
    val c = OrbitTheme.colors
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier.floatShadow(c, shape).clip(shape)
            .then(if (backdrop != null) Modifier.onGloballyPositioned { origin = it.positionInRoot() } else Modifier),
    ) {
        if (backdrop != null) {
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer { renderEffect = GlassBlur; clip = true }
                    .drawBehind {
                        val d = backdrop.origin - origin
                        translate(d.x, d.y) { drawLayer(backdrop.layer) }
                    },
            )
        }
        Row(
            Modifier.fillMaxWidth().background(if (backdrop != null) c.glass else c.surface)
                .border(0.5.dp, c.glassEdge, shape)
                .heightIn(min = OrbitSize.Composer).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

/**
 * \u4e00\u5c0f\u5757\u60ac\u6d6e\u78e8\u7802\u73bb\u7483:\u767d 72% + \u80cc\u666f\u6a21\u7cca + \u7ec6\u63cf\u8fb9 + \u60ac\u6d6e\u9634\u5f71,\u5c3a\u5bf8\u968f\u5185\u5bb9(\u9876\u680f\u7684\u83dc\u5355/\u6807\u9898/\u65b0\u5efa\u6309\u94ae\u7528)\u3002
 * [backdrop] \u4e3a null(\u4e0d\u652f\u6301\u6a21\u7cca\u3001\u6216\u540e\u9762\u6ca1\u6709\u5185\u5bb9)\u65f6\u7528\u4e0d\u900f\u660e\u5e95\u3002
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = null,
    shape: Shape = OrbitShapes.Pill,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = OrbitTheme.colors
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier.floatShadow(c, shape).clip(shape)
            .then(if (backdrop != null) Modifier.onGloballyPositioned { origin = it.positionInRoot() } else Modifier),
    ) {
        if (backdrop != null) {
            Box(
                Modifier.matchParentSize().graphicsLayer { renderEffect = GlassBlur; clip = true }
                    .drawBehind {
                        val d = backdrop.origin - origin
                        translate(d.x, d.y) { drawLayer(backdrop.layer) }
                    },
            )
        }
        Box(
            Modifier.background(if (backdrop != null) c.glass else c.surface)
                .border(0.5.dp, c.glassEdge, shape),
            content = content,
        )
    }
}

/** \u7b80\u7ea6\u5217\u8868\u98ce\u683c\u5f00\u7740:\u5206\u7ec4\u662f\u5927\u5706\u89d2\u7eaf\u767d\u5361\u7247,\u56fe\u6807\u4e0d\u57ab\u5e95\u5757,\u72b6\u6001\u80f6\u56ca\u5199\u6210\u7070\u5b57\u3002 */
val LocalPlainList = androidx.compose.runtime.staticCompositionLocalOf { false }

/** \u7b80\u7ea6\u5217\u8868\u91cc\u5206\u7ec4\u5361\u7247\u7684\u5706\u89d2\u3002 */
val PlainCardShape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)

/** \u8bbe\u7f6e\u3001AI \u7535\u8bdd\u8fd9\u7c7b\u5217\u8868\u9875:\u6362\u6210\u7b80\u7ea6\u5217\u8868\u7684\u914d\u8272\u548c\u6837\u5f0f\u3002 */
@Composable
fun PlainListTheme(content: @Composable () -> Unit) {
    val base = OrbitTheme.colors
    val colors = androidx.compose.runtime.remember(base) { base.forPlainList() }
    androidx.compose.runtime.CompositionLocalProvider(
        com.orbit.assistant.ui.theme.LocalOrbitColors provides colors,
        LocalPlainList provides true,
        content = content,
    )
}

/** \u4ea4\u4e0a\u8fd9\u4e00\u884c\u7684\u56fe\u6807,\u8fd4\u56de\u8fd9\u4e00\u884c\u5b9e\u9645\u8be5\u753b\u7684\u56fe\u6807(\u6240\u5728\u7ec4\u51b3\u5b9a\u4e0d\u653e\u56fe\u6807\u65f6\u4e3a null)\u3002 */
@Composable
internal fun rememberCardIcon(icon: androidx.compose.ui.graphics.vector.ImageVector?): androidx.compose.ui.graphics.vector.ImageVector? {
    val sink = LocalCardNotes.current ?: return icon
    val key = remember { Any() }
    androidx.compose.runtime.DisposableEffect(sink, key) { onDispose { sink.icons.remove(key) } }
    androidx.compose.runtime.SideEffect { sink.icons[key] = icon }
    return if (sink.hideIcons) null else icon
}
