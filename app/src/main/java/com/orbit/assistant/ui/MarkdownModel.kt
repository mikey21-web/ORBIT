package com.orbit.assistant.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.LinkReferenceDefinition
import org.commonmark.node.ListBlock
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import com.orbit.assistant.ui.theme.LightColors
import java.net.URLDecoder
import com.orbit.assistant.ui.theme.OrbitColors

/** \u56de\u7b54\u91cc\u7684 Markdown \u89e3\u6790\u6210\u7684\u663e\u793a\u6a21\u578b:\u5757\u7ea7\u7ed3\u6784 + \u5e26\u6837\u5f0f\u7684\u884c\u5185\u6587\u5b57\u3002\u7eaf\u6570\u636e,\u4e0d\u4f9d\u8d56\u754c\u9762\u3002 */
sealed interface MdBlock {
    data class Para(val text: AnnotatedString) : MdBlock
    data class Heading(val level: Int, val text: AnnotatedString) : MdBlock
    data class Code(val info: String, val code: String) : MdBlock {
        /** \u9876\u680f\u663e\u793a\u7684\u8bed\u8a00\u6807\u7b7e:CommonMark info \u4e32\u9996\u4e2a\u7a7a\u767d\u5206\u9694\u8bcd(\u5982 `kotlin {1}` \u53d6 `kotlin`),\u65e0\u5219\u4e3a\u7a7a\u3002 */
        val language: String get() = info.trim().takeWhile { !it.isWhitespace() }
    }
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    /** [start] \u4e3a null \u662f\u65e0\u5e8f\u5217\u8868;\u6bcf\u4e2a\u5217\u8868\u9879\u662f\u4e00\u7ec4\u5757\u3002 */
    data class ListBlock(val start: Int?, val tight: Boolean, val items: List<List<MdBlock>>) : MdBlock
    /** \u6bcf\u884c\u7684\u683c\u6570\u90fd\u8865\u9f50\u5230\u8868\u5934\u7684\u5217\u6570\u3002 */
    data class Table(val header: List<AnnotatedString>, val rows: List<List<AnnotatedString>>) : MdBlock
    data object Rule : MdBlock
}

object MarkdownModel {
    /** \u5d4c\u5957\u518d\u6df1\u7684\u5f15\u7528\u3001\u5217\u8868\u5c31\u6309\u7eaf\u6587\u5b57\u663e\u793a,\u514d\u5f97\u9012\u5f52\u592a\u6df1\u3002 */
    private const val MAX_DEPTH = 12
    private val LINK_SCHEMES = setOf("http", "https", "mailto", "tel")

    /** \u884c\u5185\u4ee3\u7801\u548c\u94fe\u63a5\u7684\u6837\u5f0f;\u989c\u8272\u8ddf\u7740\u6df1\u6d45\u8272,\u7531\u663e\u793a\u7684\u5730\u65b9\u6309\u5f53\u524d\u914d\u8272\u7ed9\u3002 */
    class Styles(
        val code: SpanStyle, val link: TextLinkStyles, val strong: FontWeight = FontWeight.SemiBold,
        /** \u52a0\u7c97\u5b57\u7684\u989c\u8272;\u4e0d\u6307\u5b9a\u65f6\u8ddf\u6b63\u6587\u540c\u8272\u3002 */
        val strongColor: Color = Color.Unspecified,
    ) {
        companion object {
            fun of(c: OrbitColors, strong: FontWeight = FontWeight.SemiBold, strongColor: Color = Color.Unspecified, codeFill: Color = c.fill) = Styles(
                code = SpanStyle(fontFamily = FontFamily.Monospace, background = codeFill),
                link = TextLinkStyles(SpanStyle(color = c.accent)),
                strong = strong,
                strongColor = strongColor,
            )

            val Light = of(LightColors)
        }
    }

    private val parser: Parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
        .build()

    /** \u89e3\u6790\u5931\u8d25(\u5305\u62ec\u5199\u5230\u4e00\u534a\u7684\u6d41\u5f0f\u6587\u5b57\u5bfc\u81f4\u7684\u4efb\u4f55\u610f\u5916)\u65f6,\u6574\u6bb5\u6309\u7eaf\u6587\u5b57\u4e00\u6bb5\u663e\u793a\u3002 */
    fun parse(markdown: String, styles: Styles = Styles.Light): List<MdBlock> = try {
        blocks(parser.parse(markdown), 0, styles)
    } catch (e: Exception) {
        plain(markdown)
    } catch (e: StackOverflowError) {
        plain(markdown)
    }

    /** \u6d41\u5f0f\u7247\u6bb5\u53ef\u505c\u5728\u8bed\u6cd5\u4e2d\u95f4\uff1b\u53ea\u5728\u663e\u793a\u65f6\u8865\u5168\u5c3e\u90e8\uff0c\u4e0d\u4fee\u6539\u5b9e\u9645\u56de\u7b54\u3002 */
    fun parseStreaming(markdown: String, styles: Styles = Styles.Light): List<MdBlock> = parse(StreamingMarkdown.preview(markdown), styles)

    /**
     * \u56de\u7b54\u53bb\u6389 Markdown \u7b26\u53f7\u540e\u7684\u7eaf\u6587\u5b57(\u590d\u5236\u3001\u5f15\u7528\u7528):\u6bb5\u843d\u3001\u6807\u9898\u3001\u4ee3\u7801\u7167\u539f\u6587,\u5404\u5757\u4e4b\u95f4\u7a7a\u4e00\u884c;
     * \u5217\u8868\u6bcf\u9879\u4e00\u884c,\u524d\u9762\u300c• \u300d\u6216\u300c1. \u300d;\u5f15\u7528\u6bcf\u884c\u524d\u9762\u300c> \u300d;\u8868\u683c\u6bcf\u884c\u4e00\u884c\u3001\u683c\u5b50\u4e4b\u95f4\u7528\u5236\u8868\u7b26;\u5206\u9694\u7ebf\u4e0d\u8981\u3002
     */
    fun toPlainText(markdown: String): String = blocksText(parse(markdown)).trim()

    /**
     * \u56de\u590d\u91cc Markdown \u56fe\u7247 `![..]` \u4e0e\u94fe\u63a5 `[..]` \u7684\u5730\u5740\u4e2d\u4ee5 `/workspace` \u5f00\u5934\u8005,\u6309\u51fa\u73b0\u987a\u5e8f\u53bb\u91cd\u8fd4\u56de\u3002
     * \u5730\u5740\u91cc\u7684\u767e\u5206\u53f7\u8f6c\u4e49\u89e3\u51fa\u6765(\u5e26\u7a7a\u683c\u3001\u975e ASCII \u7684\u6587\u4ef6\u540d\u6309 CommonMark \u8981\u5199\u6210 `%20`\u3001`%E6` \u8fd9\u6837\u7684\u5f62\u5f0f);
     * \u89e3\u4e0d\u4e86\u7684\u975e\u6cd5\u5e8f\u5217\u539f\u6837\u4fdd\u7559,\u5b57\u9762 `+` \u4e5f\u4e0d\u662f\u7a7a\u683c\u3002
     */
    fun workspaceRefs(markdown: String): List<String> = try {
        val out = LinkedHashSet<String>()
        fun visit(n: Node) {
            val dest = when (n) {
                is Image -> n.destination
                is Link -> n.destination
                else -> null
            }
            if (dest != null && dest.startsWith("/workspace")) out.add(percentDecoded(dest))
            var c = n.firstChild
            while (c != null) { visit(c); c = c.next }
        }
        visit(parser.parse(markdown))
        out.toList()
    } catch (e: Exception) {
        emptyList()
    } catch (e: StackOverflowError) {
        emptyList()
    }

    /** \u94fe\u63a5\u5730\u5740\u662f\u6309 URI \u89c4\u5219\u5199\u7684:\u5408\u6cd5 `%HH` \u6309 UTF-8 \u89e3;\u975e\u6cd5\u8f6c\u4e49\u4e0d\u52a8,`+` \u662f\u6587\u4ef6\u540d\u91cc\u7684\u5b57\u9762\u52a0\u53f7,\u4e0d\u5f53\u7a7a\u683c\u3002 */
    private fun percentDecoded(dest: String): String =
        runCatching { URLDecoder.decode(dest.replace("+", "%2B"), "UTF-8") }.getOrDefault(dest)

    private fun blocksText(blocks: List<MdBlock>, sep: String = "\n\n"): String = blocks.mapNotNull { b ->
        when (b) {
            is MdBlock.Para -> b.text.text
            is MdBlock.Heading -> b.text.text
            is MdBlock.Code -> b.code
            is MdBlock.Quote -> blocksText(b.blocks).lines().joinToString("\n") { "> $it".trimEnd() }
            is MdBlock.ListBlock -> b.items.mapIndexed { i, item ->
                val mark = if (b.start == null) "• " else "${b.start + i}. "
                mark + blocksText(item, "\n").lines().joinToString("\n" + " ".repeat(mark.length))
            }.joinToString("\n")
            is MdBlock.Table -> (listOf(b.header) + b.rows).joinToString("\n") { r -> r.joinToString("\t") { it.text } }
            MdBlock.Rule -> null
        }?.takeIf { it.isNotBlank() }
    }.joinToString(sep)

    private fun plain(s: String): List<MdBlock> = if (s.isBlank()) emptyList() else listOf(MdBlock.Para(AnnotatedString(s.trim())))

    private fun children(n: Node): Sequence<Node> = generateSequence(n.firstChild) { it.next }

    private fun blocks(parent: Node, depth: Int, s: Styles): List<MdBlock> = children(parent).mapNotNull { block(it, depth, s) }.toList()

    private fun block(n: Node, depth: Int, s: Styles): MdBlock? {
        if (depth > MAX_DEPTH) return MdBlock.Para(AnnotatedString(plainText(n)))
        return when (n) {
            is Paragraph -> MdBlock.Para(inlines(n, s))
            is org.commonmark.node.Heading -> MdBlock.Heading(n.level, inlines(n, s))
            is FencedCodeBlock -> MdBlock.Code(n.info.orEmpty().trim(), n.literal.orEmpty().trimEnd('\n'))
            is IndentedCodeBlock -> MdBlock.Code("", n.literal.orEmpty().trimEnd('\n'))
            is HtmlBlock -> MdBlock.Para(AnnotatedString(n.literal.orEmpty().trimEnd('\n')))
            is BlockQuote -> MdBlock.Quote(blocks(n, depth + 1, s))
            is ListBlock -> MdBlock.ListBlock(
                start = (n as? OrderedList)?.let { it.markerStartNumber ?: 1 },
                tight = n.isTight,
                items = children(n).filterIsInstance<ListItem>().map { blocks(it, depth + 1, s) }.toList(),
            )
            is TableBlock -> table(n, s)
            is ThematicBreak -> MdBlock.Rule
            is LinkReferenceDefinition -> null
            else -> plainText(n).takeIf { it.isNotBlank() }?.let { MdBlock.Para(AnnotatedString(it)) }
        }
    }

    private fun table(t: TableBlock, s: Styles): MdBlock.Table {
        val rows = mutableListOf<List<AnnotatedString>>()
        var header: List<AnnotatedString> = emptyList()
        for (section in children(t)) for (row in children(section).filterIsInstance<TableRow>()) {
            val cells = children(row).filterIsInstance<TableCell>().map { inlines(it, s) }.toList()
            if (section is TableHead && header.isEmpty()) header = cells else rows += cells
        }
        val cols = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
        fun pad(r: List<AnnotatedString>) = r + List(cols - r.size) { AnnotatedString("") }
        return MdBlock.Table(pad(header), rows.map(::pad))
    }

    private fun inlines(parent: Node, s: Styles): AnnotatedString = buildAnnotatedString { appendInlines(parent, s) }

    private fun AnnotatedString.Builder.appendInlines(parent: Node, s: Styles) {
        for (n in children(parent)) when (n) {
            is Text -> append(n.literal)
            is SoftLineBreak, is HardLineBreak -> append('\n')
            is Code -> withStyle(s.code) { append(n.literal) }
            is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInlines(n, s) }
            is StrongEmphasis -> withStyle(SpanStyle(fontWeight = s.strong, color = s.strongColor)) { appendInlines(n, s) }
            is Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInlines(n, s) }
            is Link -> link(n.destination, s) { appendInlines(n, s) }
            // \u804a\u5929\u91cc\u4e0d\u663e\u793a\u56fe\u7247,\u53ea\u7559\u66ff\u4ee3\u6587\u5b57(\u6709\u53ef\u6253\u5f00\u7684\u5730\u5740\u5c31\u505a\u6210\u94fe\u63a5)
            is Image -> link(n.destination, s) { if (n.firstChild != null) appendInlines(n, s) else append(n.destination.orEmpty()) }
            is HtmlInline -> append(n.literal)
            else -> appendInlines(n, s)
        }
    }

    private inline fun AnnotatedString.Builder.link(dest: String?, s: Styles, content: AnnotatedString.Builder.() -> Unit) {
        val url = dest?.trim().orEmpty()
        if (url.substringBefore(':', "").lowercase() in LINK_SCHEMES) withLink(LinkAnnotation.Url(url, s.link)) { content() } else content()
    }

    private fun plainText(n: Node): String = buildString {
        fun walk(x: Node) {
            when (x) {
                is Text -> append(x.literal)
                is Code -> append(x.literal)
                is FencedCodeBlock -> append(x.literal)
                is IndentedCodeBlock -> append(x.literal)
                is HtmlBlock -> append(x.literal)
                is HtmlInline -> append(x.literal)
                is SoftLineBreak, is HardLineBreak -> append('\n')
                else -> {
                    children(x).forEach(::walk)
                    if (x is Paragraph || x is org.commonmark.node.Heading) append('\n')
                }
            }
        }
        walk(n)
    }.trim()
}
