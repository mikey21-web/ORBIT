package com.orbit.assistant.task.ui

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import com.orbit.assistant.settings.ui.models.use

class TaskReportExportTest {
    private val report = TaskReport(TimelineHeader("\u67e5\u8be2 <\u8f66\u7968> & \u65f6\u95f4", emptyList(), "\u5df2\u5b8c\u6210", verdict = "", duration = "2 \u5206\u949f", modelCalls = 1),
        "## \u7ed3\u679c\n\n**\u6700\u4f4e\u7968\u4ef7\uff1a **302 \u5143\u3002**\u6b63\u5e38\u7c97\u4f53**\n\n| \u8f66\u6b21 | \u7968\u4ef7 |\n| --- | --- |\n| G6042 | ¥302 |\n\n- \u4e2d\u6587\u9879\u76ee\n- \u7b2c\u4e8c\u9879\n\n[\u6765\u6e90](https://example.com/?a=1&b=2)\n\n```\na < b && c\nline2\n```", emptyList())

    @Test fun markdownAndPlainTextKeepFullAnswerAndUnicode() {
        val md = ByteArrayOutputStream().also { TaskReportExport.write(report, TaskReportExport.Format.Markdown, it) }.toString("UTF-8")
        assertTrue(md.contains("| **G6042** | **¥302** |"))
        assertTrue(md.contains("**\u6700\u4f4e\u7968\u4ef7\uff1a** **302 \u5143**"))
        assertTrue(md.contains("**\u6b63\u5e38\u7c97\u4f53**"))
        val txt = ByteArrayOutputStream().also { TaskReportExport.write(report, TaskReportExport.Format.Text, it) }.toString("UTF-8")
        assertTrue(txt.contains("G6042\t¥302"))
        assertTrue(txt.contains("\u4e2d\u6587\u9879\u76ee")); assertFalse(txt.contains("**"))
        assertTrue(txt.contains("a < b && c\nline2"))
    }

    @Test fun docxContainsValidPackageUnicodeStylesListsAndTables() {
        val bytes = ByteArrayOutputStream().also { TaskReportExport.write(report, TaskReportExport.Format.Word, it) }.toByteArray()
        val parts = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) { val entry = zip.nextEntry ?: break; parts[entry.name] = zip.readBytes() }
        }
        assertEquals(setOf("[Content_Types].xml", "_rels/.rels", "word/document.xml", "word/styles.xml", "word/_rels/document.xml.rels"), parts.keys)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        parts.forEach { (_, bytes) -> factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes)) }
        val document = factory.newDocumentBuilder().parse(ByteArrayInputStream(parts.getValue("word/document.xml")))
        val text = document.documentElement.textContent
        assertTrue(text.contains("\u67e5\u8be2 <\u8f66\u7968> & \u65f6\u95f4"))
        assertTrue(text.contains("\u4e2d\u6587\u9879\u76ee")); assertTrue(text.contains("https://example.com/?a=1&b=2"))
        val ns = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        assertEquals(1, document.getElementsByTagNameNS(ns, "tbl").length)
        assertTrue(document.getElementsByTagNameNS(ns, "b").length > 0)
        assertTrue(document.getElementsByTagNameNS(ns, "br").length > 0)
    }
    @Test fun copiedPlainTextKeepsHeaderAndAnswerWithoutMarkup() {
        val text = TaskReportExport.text(report)
        assertTrue(text.startsWith("\u67e5\u8be2 <\u8f66\u7968> & \u65f6\u95f4"))
        assertTrue(text.contains("\u5df2\u5b8c\u6210 · 2 \u5206\u949f"))
        assertTrue(text.contains("G6042"))
        assertTrue(text.contains("\u4e2d\u6587\u9879\u76ee"))
        assertFalse(text.contains("**"))
        assertFalse(text.contains("## "))
    }

    @Test fun literalMarkdownInsideCodeIsNeverRewritten() {
        val source = "`**\u539f\u6837\uff1a **`\n\n```text\n**\u539f\u6837\uff1a **\n```"
        assertEquals(source, TaskReportExport.displayMarkdown(source))
    }

    @Test fun requestedFactsAreEmphasizedWithoutChangingLinksOrExistingBold() {
        val source = "**\u7ed3\u8bba\uff1a**\u4f18\u5148 G6042\uff0c11\u670812\u65e5 18:18\uff0c¥302\u3002[\u94fe\u63a5](https://example.com/18:18)"
        val display = TaskReportExport.displayMarkdown(source, "\u627e\u6700\u4f4e\u4ef7\u8f66\u7968\uff0c\u544a\u8bc9\u6211\u51fa\u53d1\u65f6\u95f4")
        assertTrue(display.contains("**\u7ed3\u8bba\uff1a** \u4f18\u5148 **G6042**"))
        assertTrue(display.contains("**11\u670812\u65e5** **18:18**\uff0c**¥302**"))
        assertTrue(display.contains("https://example.com/18:18"))
        assertFalse(display.contains("****"))
    }

}
