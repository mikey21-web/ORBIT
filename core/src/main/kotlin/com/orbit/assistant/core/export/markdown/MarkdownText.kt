package com.orbit.assistant.core.export.markdown

import java.net.URLEncoder

/** \u5bfc\u51fa Markdown \u65f6\u7684\u8f6c\u4e49:\u666e\u901a\u6587\u5b57\u5f53\u7eaf\u6587\u672c,\u94fe\u63a5\u76ee\u7684\u5730\u5355\u72ec\u5904\u7406\u3002 */
internal object MarkdownText {
    private val SPECIAL = setOf('\\', '`', '*', '_', '[', ']', '<', '>', '|', '#', '!')

    /** \u7528\u6237\u539f\u8bdd\u3001\u6807\u9898\u3001\u8bf4\u660e\u8fd9\u7c7b\u7eaf\u6587\u672c:\u8f6c\u4e49\u4f1a\u88ab Markdown \u89e3\u91ca\u6210\u7ed3\u6784\u6216 HTML \u7684\u5b57\u7b26\u3002 */
    fun plain(text: String): String = buildString(text.length) {
        for (ch in text) {
            if (ch in SPECIAL) append('\\')
            append(ch)
        }
    }

    /** \u884c\u5185\u4ee3\u7801:\u7528\u6bd4\u5185\u5bb9\u91cc\u6700\u957f\u53cd\u5f15\u53f7\u4e32\u66f4\u957f\u7684\u56f4\u680f,\u5185\u5bb9\u91cc\u7684\u53cd\u5f15\u53f7\u4e0d\u4f1a\u63d0\u524d\u7ed3\u675f\u3002 */
    fun codeSpan(text: String): String {
        val longest = Regex("`+").findAll(text).maxOfOrNull { it.value.length } ?: 0
        val fence = "`".repeat(maxOf(1, longest + 1))
        return "$fence$text$fence"
    }

    /** \u53ea\u5141\u8bb8 http/https;\u7528\u5c16\u62ec\u53f7\u5305\u4f4f,\u514d\u5f97\u5730\u5740\u91cc\u7684\u62ec\u53f7/\u7a7a\u683c\u628a\u94fe\u63a5\u63d0\u524d\u7ed3\u675f\u3002 */
    fun destination(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) return null
        val safe = trimmed.replace("<", "%3C").replace(">", "%3E").replace("\r", "").replace("\n", "%0A")
        return "<$safe>"
    }

    /** \u5305\u5185\u8d44\u4ea7\u8def\u5f84:\u6587\u4ef6\u540d\u6309 UTF-8 \u767e\u5206\u53f7\u7f16\u7801,\u62ec\u53f7\u7b49\u4e0d\u4f1a\u8df3\u51fa\u94fe\u63a5\u3002 */
    fun assetPath(fileName: String): String = "assets/" + URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")

    /** \u5de5\u5177\u8f93\u51fa\u53ef\u80fd\u542b\u4efb\u610f\u957f\u5ea6\u7684\u53cd\u5f15\u53f7\u4e32;\u56f4\u680f\u81f3\u5c11\u6bd4\u6700\u957f\u7684\u4e00\u4e32\u591a\u4e00\u4e2a\u3002 */
    fun codeFence(text: String): String {
        val longest = Regex("`+").findAll(text).maxOfOrNull { it.value.length } ?: 0
        return "`".repeat(maxOf(3, longest + 1))
    }

    /**
     * \u56de\u7b54\u6b63\u6587\u4fdd\u7559 Markdown,\u4f46\u56f4\u680f\u4ee3\u7801\u5757\u4ee5\u5916\u4e0d\u539f\u6837\u653e\u884c HTML:
     * \u6a21\u578b\u8f93\u51fa\u53ef\u80fd\u88ab\u7f51\u9875\u5185\u5bb9\u5f15\u5bfc,\u5bfc\u51fa\u7684\u6587\u4ef6\u53c8\u4f1a\u88ab\u522b\u7684\u6e32\u67d3\u5668\u6253\u5f00\u3002
     * \u56f4\u680f\u53ea\u8ba4 0–3 \u4e2a\u7a7a\u683c\u7f29\u8fdb(CommonMark);\u884c\u5185\u4ee3\u7801\u91cc\u7684 `<` \u4e0d\u5904\u7406,\u514d\u5f97\u628a\u4ee3\u7801\u663e\u793a\u6539\u574f\u3002
     */
    fun safeHtml(text: String): String {
        val out = StringBuilder(text.length)
        var fenceChar: Char? = null
        var fenceLength = 0
        for (line in text.lineSequence()) {
            val trimmed = line.dropWhile { it == ' ' }
            val indent = line.length - trimmed.length
            val current = fenceChar
            if (current == null) {
                val open = openingFence(trimmed, indent)
                if (open != null) {
                    fenceChar = open.first
                    fenceLength = open.second
                    out.append(line).append('\n')
                } else {
                    out.append(escapeInlineHtml(line)).append('\n')
                }
            } else if (closesFence(trimmed, indent, current, fenceLength)) {
                fenceChar = null
                fenceLength = 0
                out.append(line).append('\n')
            } else {
                out.append(line).append('\n')
            }
        }
        return out.toString().trimEnd('\n')
    }

    private fun openingFence(trimmed: String, indent: Int): Pair<Char, Int>? {
        if (indent > 3 || trimmed.isEmpty()) return null
        val ch = trimmed[0]
        if (ch != '`' && ch != '~') return null
        var length = 0
        while (length < trimmed.length && trimmed[length] == ch) length++
        if (length < 3) return null
        // \u53cd\u5f15\u53f7\u56f4\u680f\u7684 info string \u91cc\u4e0d\u80fd\u518d\u6709\u53cd\u5f15\u53f7,\u5426\u5219\u5b83\u4e0d\u662f\u56f4\u680f,\u4e0d\u80fd\u62ff\u5b83\u6765\u5173\u95ed\u8f6c\u4e49\u3002
        if (ch == '`' && '`' in trimmed.substring(length)) return null
        return ch to length
    }

    private fun closesFence(trimmed: String, indent: Int, ch: Char, length: Int): Boolean {
        if (indent > 3) return false
        var n = 0
        while (n < trimmed.length && trimmed[n] == ch) n++
        return n >= length && trimmed.substring(n).isBlank()
    }

    /** \u884c\u5185\u4ee3\u7801\u91cc\u7684 `<` \u539f\u6837\u4fdd\u7559;\u4ee3\u7801\u4ee5\u5916\u7684 `<` \u8f6c\u4e49,\u907f\u514d\u5f62\u6210 HTML \u6807\u7b7e\u3002 */
    private fun escapeInlineHtml(line: String): String {
        val out = StringBuilder(line.length)
        var i = 0
        while (i < line.length) {
            if (line[i] == '`') {
                var run = 1
                while (i + run < line.length && line[i + run] == '`') run++
                val marker = "`".repeat(run)
                val close = line.indexOf(marker, i + run)
                if (close >= 0) {
                    out.append(line, i, close + run)
                    i = close + run
                    continue
                }
            }
            val ch = line[i]
            if (ch == '<') out.append("&lt;") else out.append(ch)
            i++
        }
        return out.toString()
    }
}
