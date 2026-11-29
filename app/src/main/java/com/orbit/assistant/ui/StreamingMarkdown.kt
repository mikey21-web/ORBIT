package com.orbit.assistant.ui

/** \u8ba9\u8fd8\u6ca1\u8f93\u51fa\u5b8c\u7684\u884c\u4e5f\u80fd\u6309 Markdown \u9884\u89c8\uff1b\u8fd9\u4e9b\u4e34\u65f6\u5b57\u7b26\u4e0d\u4f1a\u8fdb\u5165\u6d88\u606f\u8bb0\u5f55\u3002 */
internal object StreamingMarkdown {
    private data class Open(val marker: String, val index: Int)
    private val unfinishedLink = Regex("""!?\[([^\]\n]*)\]\([^\)\n]*$""")
    private val unfinishedLabel = Regex("""!?\[([^\]\n]*)$""")
    private val fenceLine = Regex("""^ {0,3}(`{3,}|~{3,})(.*)$""")

    fun preview(markdown: String): String {
        if (markdown.isEmpty()) return markdown
        // \u4ee3\u7801\u5757\u91cc\u7684\u6807\u70b9\u5c31\u662f\u5185\u5bb9\uff0c\u4e0d\u80fd\u628a\u5c1a\u672a\u95ed\u5408\u7684\u94fe\u63a5\u6216\u8868\u683c\u5f53\u6392\u7248\u8bed\u6cd5\u6539\u6389\u3002
        if (insideFence(markdown)) return markdown
        // URL \u5c1a\u672a\u6536\u5b8c\u65f6\u5148\u663e\u793a\u94fe\u63a5\u6587\u5b57\uff0c\u907f\u514d [\u6587\u5b57](https://... \u76f4\u63a5\u9732\u51fa\u6765\u3002
        val link = unfinishedLink.find(markdown) ?: unfinishedLabel.find(markdown)
        val visible = if (link == null) markdown else markdown.replaceRange(link.range, link.groupValues[1])
        return closeInline(softenPendingTable(visible))
    }

    private fun insideFence(source: String): Boolean {
        var fence: String? = null
        for (line in source.lineSequence()) {
            val marker = fenceLine.matchEntire(line) ?: continue
            val run = marker.groupValues[1]
            if (fence == null) fence = run
            else if (run.first() == fence.first() && run.length >= fence.length && marker.groupValues[2].isBlank()) fence = null
        }
        return fence != null
    }

    private fun softenPendingTable(source: String): String {
        val lines = source.split('\n').toMutableList()
        if (lines.size >= 2 && lines.zipWithNext().any { (header, separator) ->
                header.trimStart().startsWith('|') && completeDivider(separator, cells(header).size)
            }) return source
        val last = lines.lastIndex
        val current = lines[last]
        if (last > 0 && current.trim().all { it in "|:- " } && lines[last - 1].trimStart().startsWith('|')) {
            lines[last - 1] = cells(lines[last - 1]).joinToString(" · ")
            lines[last] = ""
        } else if (current.trimStart().startsWith('|')) {
            lines[last] = cells(current).joinToString(" · ")
        }
        return lines.joinToString("\n")
    }

    private fun cells(line: String): List<String> = line.trim().trim('|').split('|').map(String::trim)

    private fun completeDivider(line: String, columns: Int): Boolean = columns > 0 &&
        cells(line).let { parts -> parts.size == columns && parts.all { it.matches(Regex(""":?-+:?""")) } }

    private fun runLength(source: String, start: Int, c: Char): Int {
        var end = start
        while (end < source.length && source[end] == c) end++
        return end - start
    }

    private fun closeInline(source: String): String {
        val opened = mutableListOf<Open>()
        var fence: String? = null
        var code: String? = null
        var i = 0
        var lineStart = true
        while (i < source.length) {
            if (lineStart) {
                val end = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                val marker = fenceLine.matchEntire(source.substring(i, end))
                if (marker != null) {
                    val run = marker.groupValues[1]
                    if (fence == null) fence = run
                    else if (run.first() == fence.first() && run.length >= fence.length && marker.groupValues[2].isBlank()) fence = null
                    i = end
                    lineStart = true
                    continue
                }
            }
            val c = source[i]
            if (c == '\n') { lineStart = true; i++; continue }
            lineStart = false
            if (fence != null) { i++; continue }
            if (c == '\\') { i = (i + 2).coerceAtMost(source.length); continue }
            if (c == ']' && source.getOrNull(i + 1) == '(') {
                // \u5df2\u95ed\u5408\u94fe\u63a5\u7684\u5730\u5740\u4e0d\u662f\u53ef\u89c1\u6b63\u6587\uff0c\u91cc\u9762\u7684\u5f3a\u8c03\u7b26\u53f7\u4e0d\u7528\u5904\u7406\u3002
                val end = source.indexOf(')', i + 2)
                if (end >= 0) { i = end + 1; continue }
            }
            if (c == '`') {
                val count = runLength(source, i, '`')
                val marker = "`".repeat(count)
                if (code == marker) { opened.removeAt(opened.lastIndex); code = null }
                else if (code == null) { opened += Open(marker, i); code = marker }
                i += count
                continue
            }
            if (code != null || c !in "*_~") { i++; continue }
            val count = runLength(source, i, c)
            val previous = source.getOrNull(i - 1)
            val next = source.getOrNull(i + count)
            val canClose = previous != null && !previous.isWhitespace()
            val canOpen = (next == null || !next.isWhitespace()) &&
                (previous == null || previous.isWhitespace() || previous in "([{>.,:;!?")
            var remaining = count
            var offset = 0
            while (remaining > 0) {
                val top = opened.lastOrNull()
                val width = if (canClose && top != null && top.marker.first() == c && top.marker.length <= remaining) {
                    opened.removeAt(opened.lastIndex)
                    top.marker.length
                } else {
                    val n = if (remaining >= 2) 2 else 1
                    if (canOpen && !(c == '~' && n == 1)) opened += Open(c.toString().repeat(n), i + offset)
                    n
                }
                remaining -= width
                offset += width
            }
            i += count
        }
        var result = source
        for (open in opened.asReversed()) {
            result = if (open.index + open.marker.length == result.length) result.dropLast(open.marker.length)
            else result + open.marker
        }
        return result
    }
}
