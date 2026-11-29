package com.orbit.assistant.ui

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownModelTest {
    private fun para(md: String) = (MarkdownModel.parse(md).single() as MdBlock.Para).text

    @Test
    fun inlineStyles() {
        val t = para("a **\u7c97** *\u659c* ~~\u5220~~ `code` b")
        assertEquals("a \u7c97 \u659c \u5220 code b", t.text)
        fun styleOf(word: String) = t.spanStyles.single { t.text.substring(it.start, it.end) == word }.item
        assertEquals(FontWeight.SemiBold, styleOf("\u7c97").fontWeight)
        assertEquals(FontStyle.Italic, styleOf("\u659c").fontStyle)
        assertEquals(TextDecoration.LineThrough, styleOf("\u5220").textDecoration)
        assertEquals(FontFamily.Monospace, styleOf("code").fontFamily)
    }

    @Test
    fun linksOnlyForOpenableSchemes() {
        val t = para("[\u5b98\u7f51](https://example.com) \u548c [\u811a\u672c](javascript:alert(1))")
        assertEquals("\u5b98\u7f51 \u548c \u811a\u672c", t.text)
        val links = t.getLinkAnnotations(0, t.length)
        assertEquals(1, links.size)
        assertEquals("https://example.com", (links.single().item as LinkAnnotation.Url).url)
        assertEquals("\u5b98\u7f51", t.text.substring(links.single().start, links.single().end))
    }

    @Test
    fun lineBreaksKept() {
        assertEquals("\u7b2c\u4e00\u884c\n\u7b2c\u4e8c\u884c\n\u7b2c\u4e09\u884c", para("\u7b2c\u4e00\u884c\n\u7b2c\u4e8c\u884c  \n\u7b2c\u4e09\u884c").text)
    }

    @Test
    fun headingsCodeQuoteRule() {
        val b = MarkdownModel.parse("# \u6807\u9898\n\n## \u5c0f\u6807\u9898\n\n```kotlin\nval x = 1\n```\n\n> \u5f15\u7528\n\n---\n")
        assertEquals(MdBlock.Heading::class, b[0]::class)
        assertEquals(1, (b[0] as MdBlock.Heading).level)
        assertEquals(2, (b[1] as MdBlock.Heading).level)
        assertEquals(MdBlock.Code("kotlin", "val x = 1"), b[2])
        assertEquals("\u5f15\u7528", ((b[3] as MdBlock.Quote).blocks.single() as MdBlock.Para).text.text)
        assertEquals(MdBlock.Rule, b[4])
    }

    @Test
    fun codeBlockLanguageTag() {
        val fenced = MarkdownModel.parse("```bash -e\necho hi\n```").single() as MdBlock.Code
        assertEquals("bash -e", fenced.info)
        assertEquals("bash", fenced.language)

        val plain = MarkdownModel.parse("```\n{\"ok\": true}\n```").single() as MdBlock.Code
        assertEquals("", plain.info)
        assertEquals("", plain.language)

        val indented = MarkdownModel.parse("    val a = 1").single() as MdBlock.Code
        assertEquals("", indented.language)
    }

    @Test
    fun nestedLists() {
        val l = MarkdownModel.parse("1. \u4e00\n   - \u7532\n   - \u4e59\n2. \u4e8c\n").single() as MdBlock.ListBlock
        assertEquals(1, l.start)
        assertTrue(l.tight)
        assertEquals(2, l.items.size)
        val inner = l.items[0][1] as MdBlock.ListBlock
        assertNull(inner.start)
        assertEquals(listOf("\u7532", "\u4e59"), inner.items.map { (it.single() as MdBlock.Para).text.text })
        assertEquals(3, (MarkdownModel.parse("3. \u4e09\n4. \u56db").single() as MdBlock.ListBlock).start)
    }

    @Test
    fun tableRowsPaddedToHeader() {
        val t = MarkdownModel.parse("| \u540d\u79f0 | \u4ef7\u683c |\n|---|---|\n| **\u82f9\u679c** | 5 |\n| \u68a8 |\n").single() as MdBlock.Table
        assertEquals(listOf("\u540d\u79f0", "\u4ef7\u683c"), t.header.map { it.text })
        assertEquals(listOf(listOf("\u82f9\u679c", "5"), listOf("\u68a8", "")), t.rows.map { r -> r.map { it.text } })
    }

    /** \u6d41\u5f0f\u8f93\u51fa\u5199\u5230\u4e00\u534a\u3001\u6216\u683c\u5f0f\u5199\u574f\u4e86,\u90fd\u7167\u5e38\u51fa\u7ed3\u679c,\u4e0d\u629b\u5f02\u5e38\u3002 */
    @Test
    fun partialAndMalformedInputNeverThrows() {
        val code = MarkdownModel.parse("\u770b\u8fd9\u91cc:\n```py\nprint(1)").last() as MdBlock.Code
        assertEquals("print(1)", code.code)
        assertEquals("**\u6ca1\u5199\u5b8c", para("**\u6ca1\u5199\u5b8c").text)
        assertEquals("| a | b |\n|--", para("| a | b |\n|--").text)
        assertEquals(emptyList<MdBlock>(), MarkdownModel.parse(""))
        val deep = MarkdownModel.parse(">".repeat(500) + " \u5f88\u6df1")
        assertTrue(deep.isNotEmpty())
        MarkdownModel.parse("[x](  \n ![](<) <div> \u0000 ` `` *_*_ \\")
    }

    @Test
    fun streamingPreviewFormatsUnclosedInlineSyntax() {
        val bold = (MarkdownModel.parseStreaming("\u5148\u8bf4 **\u91cd\u70b9").single() as MdBlock.Para).text
        assertEquals("\u5148\u8bf4 \u91cd\u70b9", bold.text)
        assertEquals(FontWeight.SemiBold, bold.spanStyles.single().item.fontWeight)
        assertEquals("\u5148\u8bf4", (MarkdownModel.parseStreaming("\u5148\u8bf4 **").single() as MdBlock.Para).text.text)

        val code = (MarkdownModel.parseStreaming("\u7528 `command").single() as MdBlock.Para).text
        assertEquals("\u7528 command", code.text)
        assertEquals(FontFamily.Monospace, code.spanStyles.single().item.fontFamily)

        val strike = (MarkdownModel.parseStreaming("~~\u65e7\u5185\u5bb9").single() as MdBlock.Para).text
        assertEquals("\u65e7\u5185\u5bb9", strike.text)
        assertEquals(TextDecoration.LineThrough, strike.spanStyles.single().item.textDecoration)
    }

    @Test
    fun streamingPreviewHidesIncompleteLinksAndKeepsBlockLayout() {
        val link = (MarkdownModel.parseStreaming("\u770b [\u5b98\u7f51](https://exam").single() as MdBlock.Para).text
        assertEquals("\u770b \u5b98\u7f51", link.text)
        assertTrue(link.getLinkAnnotations(0, link.length).isEmpty())
        assertEquals("\u770b \u5b98\u7f51", (MarkdownModel.parseStreaming("\u770b [\u5b98\u7f51").single() as MdBlock.Para).text.text)

        val heading = MarkdownModel.parseStreaming("# \u6807\u9898\n\n- \u5217\u8868\u9879")
        assertTrue(heading[0] is MdBlock.Heading)
        assertTrue(heading[1] is MdBlock.ListBlock)
        assertEquals(MdBlock.Code("kotlin", "val x = 1"), MarkdownModel.parseStreaming("```kotlin\nval x = 1").single())
        assertEquals(MdBlock.Code("", "[x](https://unfinished"), MarkdownModel.parseStreaming("```\n[x](https://unfinished").single())

        val pendingTable = (MarkdownModel.parseStreaming("| \u540d\u79f0 | \u4ef7\u683c |\n|---").single() as MdBlock.Para).text
        assertEquals("\u540d\u79f0 · \u4ef7\u683c", pendingTable.text)
        assertTrue(MarkdownModel.parseStreaming("| \u540d\u79f0 | \u4ef7\u683c |\n|---|---|\n| \u82f9\u679c | 5 |").single() is MdBlock.Table)
    }

    @Test
    fun workspaceRefsExtractsImageAndLink() {
        assertEquals(
            listOf("/workspace/a.png", "/workspace/b.csv"),
            MarkdownModel.workspaceRefs("\u770b\u56fe ![\u56fe](/workspace/a.png) \u548c [\u62a5\u544a](/workspace/b.csv)"),
        )
    }

    @Test
    fun workspaceRefsIgnoresBareTextAndHttp() {
        assertEquals(emptyList<String>(), MarkdownModel.workspaceRefs("\u6587\u4ef6\u5728 /workspace/c \u91cc\uff0c\u5916\u94fe https://x.com/a.png"))
    }

    @Test
    fun workspaceRefsDeduplicates() {
        assertEquals(listOf("/workspace/a.png"), MarkdownModel.workspaceRefs("![x](/workspace/a.png) ![y](/workspace/a.png)"))
    }

    @Test
    fun workspaceRefsDecodesPercentEscapes() {
        assertEquals(
            listOf("/workspace/my report.csv", "/workspace/\u62a5\u544a.png"),
            MarkdownModel.workspaceRefs("[a](/workspace/my%20report.csv) ![\u56fe](/workspace/%E6%8A%A5%E5%91%8A.png)"),
        )
        // \u540c\u4e00\u4e2a\u6587\u4ef6\u4e00\u4e2a\u7f16\u7801\u4e00\u4e2a\u88f8\u5199,\u89e3\u7801\u540e\u53ea\u7559\u4e00\u5f20\u5361
        assertEquals(
            listOf("/workspace/a b.png"),
            MarkdownModel.workspaceRefs("![x](/workspace/a%20b.png) ![y](</workspace/a b.png>)"),
        )
    }

    @Test
    fun workspaceRefsKeepsLiteralPlusAndInvalidEscape() {
        assertEquals(
            listOf("/workspace/a+b.png", "/workspace/100%.csv"),
            MarkdownModel.workspaceRefs("[a](/workspace/a+b.png) [b](</workspace/100%.csv>)"),
        )
    }
}
