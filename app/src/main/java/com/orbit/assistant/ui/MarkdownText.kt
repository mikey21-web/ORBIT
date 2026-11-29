package com.orbit.assistant.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.runtime.Immutable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes

/** \u6309 Markdown \u663e\u793a\u4e00\u6bb5\u56de\u7b54\uff1b\u6d41\u5f0f\u8349\u7a3f\u7528\u4e34\u65f6\u95ed\u5408\u7684\u8bed\u6cd5\u9884\u89c8\u3002 */
private val LocalReportStyle = staticCompositionLocalOf { false }

/**
 * \u9875\u5185\u67e5\u627e\u8981\u5728 Markdown \u91cc\u6807\u51fa\u7684\u8bcd:\u547d\u4e2d\u7684\u5b57\u90fd\u6807 [soft]\u3002
 * [focus] \u6307\u5411\u7684\u90a3\u4e00\u6bb5\u6587\u5b57(\u6309\u5bf9\u8c61\u672c\u8eab\u8ba4)\u91cc\u7684\u7b2c [focusIndex] \u5904\u6807 [strong];\u5176\u4f59\u547d\u4e2d\u4e0d\u53d7\u5f71\u54cd\u3002
 * \u4e3a null \u65f6\u548c\u5e73\u5e38\u4e00\u6837,\u6240\u4ee5\u5bf9\u8bdd\u91cc\u663e\u793a\u56de\u7b54\u4e0d\u4f1a\u591a\u82b1\u4e00\u70b9\u529b\u6c14\u3002
 */
internal class FindHighlight(
    val query: String,
    val soft: Color,
    val strong: Color,
    val focus: CharSequence? = null,
    val focusIndex: Int = 0,
)

internal val LocalFindHighlight = compositionLocalOf<FindHighlight?> { null }

/**
 * \u67d0\u4e00\u5904\u754c\u9762\u91cc Markdown \u7684\u6392\u7248\u53e3\u5473;\u4e0d\u63d0\u4f9b\u65f6\u5c31\u662f\u5404\u5904\u901a\u7528\u7684\u9ed8\u8ba4\u6837\u5b50\u3002
 * \u804a\u5929\u9875\u7684\u56de\u7b54\u7528\u5b83:\u6b63\u6587\u6df1\u7070\u3001\u52a0\u7c97\u7eaf\u9ed1,\u6807\u9898\u4e0d\u653e\u5927,\u5217\u8868\u70b9\u6de1,\u5f15\u7528\u662f\u6d45\u8272\u5e95\u5757\u800c\u4e0d\u662f\u7ad6\u7ebf\u3002
 */
@Immutable
data class MarkdownLook(
    /** \u6bb5\u4e0e\u6bb5\u4e4b\u95f4\u7684\u8ddd\u79bb(dp)\u3002 */
    val gap: Int = 8,
    /** \u6807\u9898\u548c\u6b63\u6587\u5dee\u4e0d\u591a\u5927,\u53ea\u9760\u52a0\u7c97\u533a\u5206\u3002 */
    val flatHeadings: Boolean = false,
    /** \u6b63\u6587\u989c\u8272:\u7ed9\u4e86\u5c31\u66ff\u6362\u6389\u8c03\u7528\u65b9\u7ed9\u7684\u4e3b\u6587\u5b57\u8272\u3002 */
    val bodyInk: Color = Color.Unspecified,
    /** \u52a0\u7c97\u5b57\u7684\u989c\u8272\u3002 */
    val strongInk: Color = Color.Unspecified,
    /** \u5217\u8868\u70b9\u3001\u5e8f\u53f7\u7684\u989c\u8272\u3002 */
    val markerInk: Color = Color.Unspecified,
    /** \u5f15\u7528\u7684\u5e95\u8272;\u7ed9\u4e86\u5c31\u753b\u6210\u6d45\u8272\u5e95\u5757,\u4e0d\u753b\u5de6\u8fb9\u7ad6\u7ebf\u3002 */
    val quoteFill: Color = Color.Unspecified,
    /** \u884c\u5185\u4ee3\u7801\u7684\u5e95\u8272\u3002 */
    val codeFill: Color = Color.Unspecified,
)

val LocalMarkdownLook = staticCompositionLocalOf { MarkdownLook() }

@Composable
fun MarkdownText(markdown: String, style: TextStyle, modifier: Modifier = Modifier, streaming: Boolean = false, reportStyle: Boolean = false) {
    val look = LocalMarkdownLook.current
    val colors = OrbitTheme.colors
    val body = if (look.bodyInk.isSpecified && style.color == colors.ink) style.copy(color = look.bodyInk) else style
    MarkdownDocument(markdown, streaming, reportStyle) { blocks ->
        MarkdownBlocks(blocks, body, modifier, gap = if (reportStyle) 16 else look.gap)
    }
}

@Composable
internal fun MarkdownDocument(markdown: String, streaming: Boolean = false, reportStyle: Boolean = false, content: @Composable (List<MdBlock>) -> Unit) {
    // \u6d41\u5f0f\u7247\u6bb5\u66f4\u65b0\u9891\u7e41\uff0c\u5728\u540e\u53f0\u89e3\u6790\uff1b\u4e0a\u4e00\u5e27\u4fdd\u7559\u5230\u65b0\u7247\u6bb5\u51c6\u5907\u597d\uff0c\u907f\u514d\u4e3b\u7ebf\u7a0b\u5361\u987f\u548c\u6587\u5b57\u95ea\u7a7a\u3002
    val colors = OrbitTheme.colors
    val look = LocalMarkdownLook.current
    val styles = remember(colors, reportStyle, look) {
        MarkdownModel.Styles.of(
            colors, if (reportStyle) FontWeight.Bold else FontWeight.SemiBold,
            strongColor = look.strongInk, codeFill = look.codeFill.takeOrElse { colors.fill },
        )
    }
    val blocks = if (streaming) {
        val parsed by produceState<List<MdBlock>>(emptyList(), markdown, styles) {
            value = withContext(Dispatchers.Default) { MarkdownModel.parseStreaming(markdown, styles) }
        }
        parsed
    } else remember(markdown, styles) { MarkdownModel.parse(markdown, styles) }
    val context = LocalContext.current
    val uriHandler = remember(context) {
        object : UriHandler {
            override fun openUri(uri: String) {
                // \u7f51\u9875\u94fe\u63a5\u8fdb\u5185\u7f6e\u6d4f\u89c8\u5668
                if ((uri.startsWith("https://", true) || uri.startsWith("http://", true)) && InAppLinks.open?.invoke(uri) == true) return
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, tr(R.string.no_app_for_link), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides uriHandler, LocalReportStyle provides reportStyle) {
        content(blocks)
    }
}

@Composable
internal fun MarkdownBlocks(blocks: List<MdBlock>, style: TextStyle, modifier: Modifier = Modifier, depth: Int = 0, gap: Int = 8) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        blocks.forEach { Block(it, style, depth) }
    }
}

/** \u5355\u72ec\u4e00\u5757 Markdown:\u7ed9\u8981\u6309\u5757\u61d2\u52a0\u8f7d\u7684\u5730\u65b9(\u6587\u4ef6\u67e5\u770b\u9875)\u7528,\u5757\u91cc\u7684\u6837\u5f0f\u548c [MarkdownText] \u4e00\u6837\u3002 */
@Composable
internal fun MarkdownBlock(b: MdBlock, style: TextStyle) {
    Block(b, style, depth = 0)
}

/** \u547d\u4e2d\u5904\u6807\u5e95\u8272;[FindHighlight.focus] \u90a3\u4e00\u5904\u7528\u66f4\u6df1\u7684\u989c\u8272,\u597d\u8ba9\u4eba\u4e00\u773c\u770b\u5230\u300c\u4e0b\u4e00\u5904\u300d\u8df3\u5230\u4e86\u54ea\u91cc\u3002 */
private fun CharSequence.withFind(find: FindHighlight?): AnnotatedString {
    val base = this as? AnnotatedString ?: AnnotatedString(toString())
    if (find == null || find.query.isEmpty()) return base
    val ranges = findRanges(this, find.query, FIND_LIMIT)
    if (ranges.isEmpty()) return base
    val focus = if (this === find.focus) ranges.getOrNull(find.focusIndex) else null
    return buildAnnotatedString {
        append(base)
        ranges.forEach {
            addStyle(SpanStyle(background = if (it == focus) find.strong else find.soft), it.first, it.last + 1)
        }
    }
}

// CJK \u8868\u610f\u6587\u5b57\u3001\u5047\u540d\u3002\u6807\u70b9(\u3001\u3002\uff1a\u7b49\u5168\u89d2\u7b26\u53f7)\u4e0d\u7b97,\u95f4\u8ddd\u53ea\u5728\u5b57\u4e0e\u5b57\u4e4b\u95f4\u62c9\u3002
private fun isCjkLetter(cp: Int) =
    cp in 0x3040..0x30FF || cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF ||
        cp in 0xF900..0xFAFF || cp in 0x20000..0x3FFFF

private val TextStyle.justified: Boolean get() = textAlign == TextAlign.Justify

/**
 * \u884c\u5185\u53ef\u4ee5\u644a\u5f00\u7684\u4f4d\u7f6e:\u76f8\u90bb\u4e24\u4e2a\u6c49\u5b57(\u6216\u5047\u540d)\u4e4b\u95f4,\u8fd4\u56de\u524d\u4e00\u4e2a\u5b57\u7684\u533a\u95f4\u3002
 * \u6807\u70b9\u3001\u62c9\u4e01\u5b57\u6bcd\u3001\u6570\u5b57\u65c1\u8fb9\u4e0d\u644a——\u90a3\u662f\u6392\u7248\u91cc\u6700\u4e0d\u8be5\u62c9\u5bbd\u7684\u5730\u65b9\u3002
 */
internal fun cjkGapRanges(text: String, start: Int, end: Int): List<IntRange> {
    val out = ArrayList<IntRange>()
    var i = start
    while (i < end) {
        val cp = text.codePointAt(i)
        val n = Character.charCount(cp)
        val next = i + n
        if (isCjkLetter(cp) && next < end && isCjkLetter(text.codePointAt(next))) out += i until next
        i = next
    }
    return out
}

/**
 * \u4e2d\u6587\u4e24\u7aef\u5bf9\u9f50\u3002
 *
 * \u4e3a\u4ec0\u4e48\u4e0d\u7528 `TextAlign.Justify`:Android 35 \u4e4b\u524d\u5b83\u53ea\u62c9\u8bcd\u4e0e\u8bcd\u4e4b\u95f4\u7684\u7a7a\u683c,\u4e2d\u6587\u6574\u884c\u6ca1\u6709\u7a7a\u683c,
 * \u884c\u5c3e\u4f9d\u65e7\u53c2\u5dee\u4e0d\u9f50,\u53ea\u6709\u5939\u7740\u82f1\u6587\u7684\u90a3\u884c\u88ab\u786c\u751f\u751f\u62c9\u5f00\u3002
 *
 * \u505a\u6cd5:\u5148\u6309\u540c\u6837\u7684\u5bbd\u5ea6\u91cf\u4e00\u904d,\u62ff\u5230\u6bcf\u4e00\u884c\u79bb\u53f3\u8fb9\u8fd8\u5dee\u591a\u5c11,\u628a\u4f59\u91cf\u644a\u5230\u8fd9\u4e00\u884c\u76f8\u90bb\u6c49\u5b57\u7684\u5b57\u8ddd\u4e0a;
 * \u518d\u8ba9 [Text] \u7528\u540c\u4e00\u5bbd\u5ea6\u6392\u7248\u3002\u6587\u6848\u672c\u8eab\u4e0d\u52a8(\u4e0d\u63d2\u5b57\u7b26\u3001\u4e0d\u52a0\u6362\u884c),\u9009\u4e2d\u3001\u590d\u5236\u3001\u67e5\u627e\u3001\u6717\u8bfb\u90fd\u4e0d\u53d7\u5f71\u54cd\u3002
 */
@Composable
private fun JustifiedText(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val dense = LocalDensity.current
    // \u5bbd\u5ea6\u4ece\u6587\u5b57\u81ea\u5df1\u7684\u6392\u7248\u91cc\u62ff:\u4e0d\u80fd\u5305 BoxWithConstraints,\u5f15\u7528\u5757\u5916\u9762\u662f\u6309\u5185\u5bb9\u91cf\u9ad8\u7684 Row,\u5b50\u7ec4\u5408\u91cf\u4e0d\u4e86 intrinsic\u3002
    var widthPx by remember { mutableIntStateOf(0) }
    val spaced = remember(text, style, widthPx, measurer) {
        if (widthPx <= 0) return@remember text
        val probe = measurer.measure(
            text,
            style.copy(textAlign = TextAlign.Start),
            constraints = Constraints(maxWidth = widthPx),
            softWrap = true,
            maxLines = Int.MAX_VALUE,
        )
        if (probe.lineCount <= 1) return@remember text
        val fontPx = with(dense) { style.fontSize.toPx() }
        if (fontPx <= 0f) return@remember text
        val plain = text.text
        val out = AnnotatedString.Builder(text)
        for (line in 0 until probe.lineCount - 1) {
            // \u6700\u540e\u4e00\u884c\u4e0d\u62c9:\u548c\u4e66\u4e0a\u7684\u6bb5\u843d\u4e00\u6837,\u672b\u884c\u4fdd\u6301\u81ea\u7136\u957f\u5ea6
            val start = probe.getLineStart(line)
            val end = probe.getLineEnd(line, visibleEnd = true)
            val used = probe.getLineRight(line) - probe.getLineLeft(line)
            // \u7559\u4e00\u6210\u4f59\u91cf,\u514d\u5f97\u56db\u820d\u4e94\u5165\u628a\u884c\u5c3e\u7684\u5b57\u6324\u5230\u4e0b\u4e00\u884c
            val slack = (widthPx - used) * 0.9f
            if (slack < 0.5f) continue
            val gaps = cjkGapRanges(plain, start, end)
            if (gaps.isEmpty()) continue
            // \u6bcf\u5904\u6700\u591a\u62c9\u5230 0.25 \u5b57,\u592a\u5bbd\u53cd\u800c\u96be\u770b
            val em = (slack / gaps.size / fontPx).coerceAtMost(0.25f)
            if (em <= 0f) continue
            gaps.forEach { out.addStyle(SpanStyle(letterSpacing = em.em), it.first, it.last + 1) }
        }
        out.toAnnotatedString()
    }
    Text(
        spaced,
        style = style.copy(textAlign = TextAlign.Start),
        modifier = modifier.fillMaxWidth().onSizeChanged { widthPx = it.width },
    )
}

@Composable
private fun Block(b: MdBlock, style: TextStyle, depth: Int) {
    val find = LocalFindHighlight.current
    val look = LocalMarkdownLook.current
    when (b) {
        is MdBlock.Para -> {
            val text = remember(b.text, find) { b.text.withFind(find) }
            if (style.justified) JustifiedText(text, style, Modifier.fillMaxWidth()) else Text(text, style = style)
        }
        is MdBlock.Heading -> Text(
            remember(b.text, find) { b.text.withFind(find) },
            Modifier.padding(top = if (LocalReportStyle.current) 12.dp else if (look.flatHeadings) 4.dp else 2.dp),
            style = style.copy(
                color = look.strongInk.takeOrElse { style.color },
                fontSize = if (look.flatHeadings) (style.fontSize.value + if (b.level <= 2) 1f else 0.5f).sp
                    else when (b.level) { 1 -> 19.sp; 2 -> 17.5.sp; 3 -> 16.sp; else -> style.fontSize },
                lineHeight = if (look.flatHeadings) style.lineHeight
                    else when (b.level) { 1 -> 25.sp; 2 -> 23.sp; else -> style.lineHeight },
                fontWeight = if (LocalReportStyle.current) FontWeight.Bold else FontWeight.SemiBold,
                // \u6807\u9898\u4fdd\u6301\u5de6\u5bf9\u9f50:\u4e24\u7aef\u5bf9\u9f50\u4f1a\u628a\u4e24\u884c\u4ee5\u4e0a\u7684\u6807\u9898\u4e5f\u62c9\u6ee1,\u6807\u9898\u4e0d\u8be5\u88ab\u6491\u5f00
                textAlign = TextAlign.Start,
            ),
        )
        is MdBlock.Code -> CodeBlock(b, style)
        is MdBlock.Quote -> if (look.quoteFill.isSpecified) {
            MarkdownBlocks(
                b.blocks, style.copy(color = OrbitTheme.colors.ink2),
                Modifier.fillMaxWidth().background(look.quoteFill, OrbitShapes.Button).padding(horizontal = 11.dp, vertical = 7.dp), depth + 1, look.gap,
            )
        } else Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(OrbitTheme.colors.hair, OrbitShapes.Micro))
            MarkdownBlocks(b.blocks, style.copy(color = OrbitTheme.colors.ink2), Modifier.padding(start = 10.dp), depth + 1)
        }
        is MdBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(if (b.tight) (if (look.flatHeadings) 4.dp else 3.dp) else look.gap.dp)) {
            b.items.forEachIndexed { i, item ->
                val reportItem = LocalReportStyle.current && depth == 0
                Row(Modifier.then(if (reportItem) Modifier.fillMaxWidth().clip(OrbitShapes.Button)
                    .background(OrbitTheme.colors.bg).padding(14.dp) else Modifier)) {
                    val marker = if (b.start != null) "${b.start + i}." else if (depth % 2 == 0) "•" else "◦"
                    Text(marker, Modifier.widthIn(min = 18.dp).padding(end = 6.dp), style = style.copy(color = if (reportItem) OrbitTheme.colors.accent else look.markerInk.takeOrElse { OrbitTheme.colors.ink2 }))
                    MarkdownBlocks(item, style, depth = depth + 1, gap = if (b.tight) 3 else 8)
                }
            }
        }
        is MdBlock.Table -> TableBlock(b, style)
        MdBlock.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(0.5.dp).background(OrbitTheme.colors.hair))
    }
}

/** \u8868\u683c:\u5404\u5217\u53d6\u672c\u5217\u6700\u5bbd\u7684\u683c(\u6709\u4e0a\u9650,\u8d85\u4e86\u6362\u884c),\u5404\u884c\u53d6\u672c\u884c\u6700\u9ad8\u7684\u683c;\u6574\u5f20\u8868\u53ef\u5de6\u53f3\u6ed1\u52a8\u3002 */
@Composable
private fun TableBlock(t: MdBlock.Table, style: TextStyle) {
    val report = LocalReportStyle.current
    val find = LocalFindHighlight.current
    val cols = t.header.size
    if (cols == 0) return
    // \u5355\u5143\u683c\u6309\u5de6\u5bf9\u9f50:\u8868\u683c\u5217\u5bbd\u672c\u6765\u5c31\u662f\u5b9a\u7684,\u4e24\u7aef\u5bf9\u9f50\u53ea\u4f1a\u628a\u77ed\u53e5\u4e5f\u62c9\u6ee1
    val cellStyle = style.copy(fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Start)
    val rows = listOf(t.header) + t.rows
    Box(Modifier.then(if (report) Modifier.clip(OrbitShapes.Card).background(OrbitTheme.colors.surface) else Modifier)
        .horizontalScroll(rememberScrollState())) {
        Layout(
            content = {
                rows.forEachIndexed { r, row ->
                    row.forEach { cell ->
                        Box(
                            Modifier.then(if (report) Modifier else Modifier.border(0.5.dp, OrbitTheme.colors.hair))
                                .then(if (r == 0) Modifier.background(OrbitTheme.colors.fill) else Modifier)
                                .padding(horizontal = if (report) 12.dp else 9.dp, vertical = if (report) 12.dp else 6.dp),
                        ) {
                            Text(
                                remember(cell, find) { cell.withFind(find) },
                                style = if (r == 0) cellStyle.copy(fontWeight = FontWeight.SemiBold) else cellStyle,
                            )
                        }
                    }
                }
            },
            modifier = if (report) Modifier else Modifier.border(0.5.dp, OrbitTheme.colors.hair, OrbitShapes.Micro),
        ) { measurables, _ ->
            val maxCol = 240.dp.roundToPx()
            val minCol = 48.dp.roundToPx()
            val widths = IntArray(cols)
            measurables.forEachIndexed { i, m ->
                val c = i % cols
                widths[c] = maxOf(widths[c], m.maxIntrinsicWidth(Constraints.Infinity).coerceIn(minCol, maxCol))
            }
            val heights = measurables.chunked(cols).map { row -> row.withIndex().maxOf { (c, m) -> m.minIntrinsicHeight(widths[c]) } }
            // \u540c\u4e00\u884c\u7684\u683c\u4e00\u6837\u9ad8,\u8fb9\u6846\u548c\u8868\u5934\u5e95\u8272\u624d\u5bf9\u9f50
            val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixed(widths[i % cols], heights[i / cols])) }
            layout(widths.sum(), heights.sum()) {
                var y = 0
                placeables.chunked(cols).forEachIndexed { r, row ->
                    var x = 0
                    row.forEachIndexed { c, p ->
                        p.place(x, y)
                        x += widths[c]
                    }
                    y += heights[r]
                }
            }
        }
    }
}

/** \u4ee3\u7801\u5757:\u9876\u90e8\u4e00\u6761\u8f7b\u91cf\u9876\u680f(\u5de6\u663e\u793a\u8bed\u8a00\u6807\u7b7e,\u53f3\u653e\u300c\u590d\u5236 / \u5df2\u590d\u5236\u300d\u6309\u94ae),\u4e0b\u9762\u6a2a\u5411\u6eda\u52a8\u663e\u793a\u4ee3\u7801\u6b63\u6587\u3002 */
@Composable
private fun CodeBlock(b: MdBlock.Code, style: TextStyle) {
    val c = OrbitTheme.colors
    val find = LocalFindHighlight.current
    val context = LocalContext.current
    var copyVersion by remember(b.code) { mutableIntStateOf(0) }
    val copied = copyVersion > 0
    LaunchedEffect(copyVersion) {
        if (copyVersion > 0) {
            delay(2_000)
            copyVersion = 0
        }
    }
    val shape = OrbitShapes.Tile
    val language = b.language
    Column(Modifier.fillMaxWidth().clip(shape).background(c.fill)) {
        // \u5305\u8fdb SelectionContainer(\u5982\u300c\u9009\u62e9\u6587\u5b57\u300d\u6a21\u5f0f\u6216\u4e2a\u4eba\u52a9\u7406\u56de\u7b54)\u65f6,\u9876\u680f\u6807\u7b7e\u548c\u6309\u94ae\u4e0d\u53c2\u4e0e\u62d6\u9009\u3002
        DisableSelection {
            Row(
                Modifier.fillMaxWidth().padding(start = 11.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (language.isNotEmpty()) {
                    Text(
                        text = language,
                        modifier = Modifier.weight(1f).padding(end = 8.dp).testTag("code-block-language"),
                        style = OrbitType.Hint.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                        color = c.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                val label = stringResource(if (copied) R.string.chat_copied else R.string.chat_copy)
                val tint = if (copied) c.ok else c.ink2
                Row(
                    Modifier
                        .clip(RoundedCornerShape(OrbitRadius.BubbleTail))
                        .alpha(if (b.code.isNotEmpty()) 1f else 0.4f)
                        .clickable(
                            enabled = b.code.isNotEmpty(),
                            role = Role.Button,
                            onClick = {
                                context.getSystemService(ClipboardManager::class.java)
                                    ?.setPrimaryClip(ClipData.newPlainText(language.ifEmpty { "code" }, b.code))
                                copyVersion++
                            },
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("code-block-copy"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(if (copied) OrbitIcons.Check else OrbitIcons.Copy, contentDescription = null, modifier = Modifier.size(14.dp), tint = tint)
                    Text(label, style = OrbitType.Hint.copy(fontWeight = FontWeight.Medium), color = tint, maxLines = 1)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair))
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp, vertical = 9.dp)) {
            Text(remember(b.code, find) { b.code.withFind(find) }, style = style.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp), softWrap = false)
        }
    }
}
