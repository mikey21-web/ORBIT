package com.orbit.assistant.task.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.ui.MarkdownModel
import com.orbit.assistant.ui.MdBlock

/** \u7eaf\u672c\u5730\u5bfc\u51fa\uff1b\u590d\u7528 Markdown \u6a21\u578b\uff0cDOCX \u4f7f\u7528\u6807\u51c6 OOXML ZIP\uff0c\u4e0d\u628a HTML \u6539\u540e\u7f00\u3002 */
object TaskReportExport {
    enum class Format(val extension: String, val mime: String) {
        Markdown("md", "text/markdown"), Word("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"), Text("txt", "text/plain")
    }

    // \u6a21\u578b\u5076\u5c14\u5728\u7c97\u4f53\u7ed3\u675f\u7b26\u524d\u7559\u4e0b\u7a7a\u683c\u3002\u53ea\u4fee\u6b63\u663e\u793a\u6807\u8bb0\uff0c\u4e0d\u66f4\u6539\u56de\u7b54\u6587\u5b57\u6216\u539f\u59cb\u8bb0\u5f55\u3002
    fun displayMarkdown(answer: String, goal: String = ""): String {
        var fence: String? = null
        val important = buildList {
            if (Regex("\u7968|\u4ef7|\u9884\u7b97|\u8d39\u7528|\u9152\u5e97|price|cost|budget|fare|hotel", RegexOption.IGNORE_CASE).containsMatchIn(goal))
                add("[¥\uffe5$€]\\s?\\d[\\d,.]*(?:\u5143)?|\\d[\\d,.]*\\s?(?:\u5143|\u4eba\u6c11\u5e01)")
            if (Regex("\u65f6\u95f4|\u65e5\u671f|\u8f66|\u7968|\u9152\u5e97|\u884c\u7a0b|\u51fa\u53d1|\u5230\u8fbe|\u9884\u8ba2|\u51e0\u70b9|\u5468\u672b|\u65c5\u884c|\u653b\u7565|time|date|train|hotel|schedule", RegexOption.IGNORE_CASE).containsMatchIn(goal))
                add("(?:\\d{4}\u5e74)?\\d{1,2}\u6708(?:\\d{1,2}\u65e5)?|\\d{1,2}[:\uff1a]\\d{2}|[GDKTZC]\\d{2,5}")
        }.takeIf { it.isNotEmpty() }?.let { Regex(it.joinToString("|")) }
        fun normalize(text: String): String {
            val repaired = Regex("\\*\\*([^*\\n]+)\\*\\*").replace(text) { match ->
                val body = match.groupValues[1]
                val trimmed = body.trimEnd()
                val next = text.getOrNull(match.range.last + 1)
                val gap = body.takeLast(body.length - trimmed.length).ifEmpty {
                    if (trimmed.lastOrNull()?.let { it in "\uff1a:\uff0c,\u3002\uff01\uff1f!?\uff1b;" } == true && next != null && !next.isWhitespace()) " " else ""
                }
                "**$trimmed**$gap"
            }
            if (important == null) return repaired
            return buildString {
                var end = 0
                // \u5df2\u52a0\u7c97\u7684\u5185\u5bb9\u548c\u94fe\u63a5\u5730\u5740\u4e0d\u518d\u5d4c\u5957 Markdown \u6807\u8bb0\u3002
                Regex("\\*\\*[^*]+\\*\\*|\\]\\([^)]*\\)").findAll(repaired).forEach {
                    append(important.replace(repaired.substring(end, it.range.first)) { m -> "**${m.value}**" })
                    append(it.value); end = it.range.last + 1
                }
                append(important.replace(repaired.substring(end)) { m -> "**${m.value}**" })
            }
        }
        return answer.lines().joinToString("\n") { line ->
            val marker = Regex("^ {0,3}(`{3,}|~{3,})").find(line)?.groupValues?.get(1)
            if (marker != null) {
                val active = fence
                if (active == null) fence = marker
                else if (marker.first() == active.first() && marker.length >= active.length) fence = null
                line
            } else if (fence != null) line else buildString {
                var end = 0
                Regex("(`+).*?\\1").findAll(line).forEach {
                    append(normalize(line.substring(end, it.range.first))); append(it.value); end = it.range.last + 1
                }
                append(normalize(line.substring(end)))
            }
        }
    }

    fun markdown(report: TaskReport): String = buildString {
        append("# ").append(report.header.goal.replace('\n', ' ')).append("\n\n")
        append(report.header.outcome)
        report.header.duration?.let { append(" · ").append(it) }
        append("\n\n")
        if (report.header.criteria.isNotEmpty()) {
            report.header.criteria.forEach { append("- ").append(it).append('\n') }
            append('\n')
        }
        append(displayMarkdown(report.answer, report.header.goal)).append('\n')
    }

    /** \u7eaf\u6587\u672c\u6b63\u6587:\u53bb\u6389 Markdown \u6807\u8bb0,\u4f9b\u590d\u5236\u548c\u5206\u4eab\u76f4\u63a5\u7c98\u8d34\u5230\u804a\u5929\u3001\u90ae\u4ef6\u548c\u7b14\u8bb0\u3002 */
    fun text(report: TaskReport): String = MarkdownModel.toPlainText(markdown(report))

    fun write(report: TaskReport, format: Format, output: OutputStream) {
        val md = markdown(report)
        when (format) {
            Format.Markdown -> output.write(md.toByteArray(Charsets.UTF_8))
            Format.Text -> output.write(text(report).toByteArray(Charsets.UTF_8))
            Format.Word -> writeDocx(MarkdownModel.parse(md), output)
        }
    }

    private fun writeDocx(blocks: List<MdBlock>, output: OutputStream) {
        val document = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>${blocksXml(blocks)}<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="567" w:footer="567" w:gutter="0"/></w:sectPr></w:body></w:document>"""
        // \u91ca\u653e\u538b\u7f29\u5668\uff0c\u4f46\u4e0d\u63a5\u7ba1\u8c03\u7528\u65b9\u7684\u8f93\u51fa\u6d41\u3002
        ZipOutputStream(object : java.io.FilterOutputStream(output) { override fun close() { flush() } }).use { zip ->
        fun part(name: String, xml: String) {
            zip.putNextEntry(ZipEntry(name)); zip.write(xml.toByteArray(Charsets.UTF_8)); zip.closeEntry()
        }
        part("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>""")
        part("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
        part("word/document.xml", document)
        part("word/_rels/document.xml.rels", """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="styles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
        part("word/styles.xml", """<?xml version="1.0" encoding="UTF-8"?><w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Microsoft YaHei"/><w:color w:val="242936"/><w:sz w:val="22"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after="160" w:line="300" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>${(1..6).joinToString("") { level -> """<w:style w:type="paragraph" w:styleId="Heading$level"><w:name w:val="heading $level"/><w:pPr><w:keepNext/><w:spacing w:before="240" w:after="160"/><w:outlineLvl w:val="${level - 1}"/></w:pPr><w:rPr><w:b/><w:color w:val="243653"/><w:sz w:val="${if (level == 1) 36 else 28}"/></w:rPr></w:style>""" }}</w:styles>""")
        zip.finish(); zip.flush()
        }
    }

    private fun blocksXml(blocks: List<MdBlock>, depth: Int = 0): String = blocks.joinToString("") { b ->
        when (b) {
            is MdBlock.Para -> paragraph(b.text, depth = depth)
            is MdBlock.Heading -> paragraph(b.text, "Heading${b.level}", depth)
            is MdBlock.Code -> paragraph(AnnotatedString(b.code), depth = depth, code = true)
            is MdBlock.Quote -> blocksXml(b.blocks, depth + 1)
            is MdBlock.ListBlock -> b.items.mapIndexed { i, item ->
                val marker = if (b.start == null) "• " else "${b.start + i}. "
                val first = item.firstOrNull()
                if (first is MdBlock.Para) paragraph(AnnotatedString(marker) + first.text, depth = depth + 1) + blocksXml(item.drop(1), depth + 1)
                else paragraph(AnnotatedString(marker), depth = depth + 1) + blocksXml(item, depth + 1)
            }.joinToString("")
            is MdBlock.Table -> {
                val cols = b.header.size.coerceAtLeast(1)
                "<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>" +
                    listOf("top", "left", "bottom", "right", "insideH", "insideV").joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:color=\"DCE2EB\"/>" } +
                    "</w:tblBorders></w:tblPr><w:tblGrid>" + "<w:gridCol w:w=\"${9600 / cols}\"/>".repeat(cols) + "</w:tblGrid>" +
                    (listOf(b.header) + b.rows).mapIndexed { i, row ->
                        "<w:tr>" + (if (i == 0) "<w:trPr><w:tblHeader/></w:trPr>" else "") + row.joinToString("") {
                            "<w:tc><w:tcPr><w:tcW w:w=\"${9600 / cols}\" w:type=\"dxa\"/>" + (if (i == 0) "<w:shd w:fill=\"F2F5FA\"/>" else "") +
                                "</w:tcPr>" + paragraph(it, bold = i == 0) + "</w:tc>"
                        } + "</w:tr>"
                    }.joinToString("") + "</w:tbl><w:p/>"
            }
            MdBlock.Rule -> "<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"4\" w:color=\"DCE2EB\"/></w:pBdr></w:pPr></w:p>"
        }
    }

    private fun paragraph(text: AnnotatedString, style: String? = null, depth: Int = 0, bold: Boolean = false, code: Boolean = false): String {
        val cuts = (listOf(0, text.length) + text.spanStyles.flatMap { listOf(it.start, it.end) }).distinct().sorted()
        val runs = cuts.zipWithNext().joinToString("") { (start, end) ->
            val spans = text.spanStyles.filter { it.start <= start && it.end >= end }.map { it.item }
            val props = (if (bold || spans.any { (it.fontWeight?.weight ?: 0) >= FontWeight.SemiBold.weight }) "<w:b/>" else "") +
                (if (spans.any { it.fontStyle == FontStyle.Italic }) "<w:i/>" else "") +
                (if (code) "<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>" else "")
            "<w:r><w:rPr>$props</w:rPr>" + text.text.substring(start, end).split('\n').joinToString("<w:br/>") { "<w:t xml:space=\"preserve\">${xml(it)}</w:t>" } + "</w:r>"
        }
        val links = text.getLinkAnnotations(0, text.length).mapNotNull { (it.item as? LinkAnnotation.Url)?.url }.distinct()
            .filter { it !in text.text }.joinToString("") { "<w:r><w:t xml:space=\"preserve\"> (${xml(it)})</w:t></w:r>" }
        return "<w:p><w:pPr>" + (style?.let { "<w:pStyle w:val=\"$it\"/>" } ?: "") +
            (if (depth > 0) "<w:ind w:left=\"${depth * 300}\"/>" else "") + "</w:pPr>$runs$links</w:p>"
    }

    private fun xml(value: String) = value.filter { it >= ' ' || it == '\n' || it == '\t' }.replace("&", "&amp;")
        .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
}
