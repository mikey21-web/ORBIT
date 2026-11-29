package com.orbit.assistant.core.export

/** \u6587\u4ef6\u540d\u4e0e\u5305\u5185\u8def\u5f84\u7684\u6e05\u6d17;\u89c4\u5219\u548c\u73b0\u6709\u5206\u4eab/\u9644\u4ef6\u4fdd\u6301\u540c\u4e00\u65b9\u5411,\u4f46\u8fd9\u91cc\u4e0d\u4f9d\u8d56\u6c99\u7bb1\u80fd\u529b\u5305\u3002 */
object ExportNames {
    const val MAX_NAME = 120
    const val MAX_NAME_BYTES = 240

    fun safeFileName(name: String, fallback: String = "attachment"): String {
        val sb = StringBuilder()
        var i = 0
        while (i < name.length) {
            val cp = name.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == '/'.code || cp == '\\'.code) continue
            if (Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT.toInt()) continue
            sb.appendCodePoint(cp)
        }
        val cleaned = sb.toString().trim().trimStart('.').ifEmpty { fallback }
        return fit(cleaned)
    }

    /** \u6309\u5b57\u7b26\u6570\u548c UTF-8 \u5b57\u8282\u6570\u622a\u77ed,\u4fdd\u7559\u6269\u5c55\u540d\u548c\u5b57\u7b26\u8fb9\u754c\u3002 */
    fun fit(name: String): String = fit(name, "")

    private fun fit(name: String, suffix: String): String {
        val suffixBytes = suffix.toByteArray(Charsets.UTF_8).size
        val suffixChars = suffix.codePointCount(0, suffix.length)
        if (suffix.isEmpty() && name.codePointCount(0, name.length) <= MAX_NAME &&
            name.toByteArray(Charsets.UTF_8).size <= MAX_NAME_BYTES) return name
        val dot = name.lastIndexOf('.')
        val extension = if (dot > 0 && name.length - dot <= 16) name.substring(dot) else ""
        val ext = extension.takeIf {
            it.toByteArray(Charsets.UTF_8).size <= 32 &&
            it.codePointCount(0, it.length) + suffixChars < MAX_NAME &&
            it.toByteArray(Charsets.UTF_8).size + suffixBytes < MAX_NAME_BYTES }.orEmpty()
        val base = if (ext.isEmpty()) name else name.substring(0, dot)
        val roomChars = (MAX_NAME - suffixChars - ext.codePointCount(0, ext.length)).coerceAtLeast(0)
        val roomBytes = (MAX_NAME_BYTES - suffixBytes - ext.toByteArray(Charsets.UTF_8).size).coerceAtLeast(0)
        val prefix = basePrefix(base, roomChars, roomBytes)
        return prefix.trimEnd() + suffix + ext
    }

    /** \u540c\u540d\u65f6\u52a0\u300c (2)\u300d\u300c (3)\u300d……,\u6269\u5c55\u540d\u7559\u5728\u6700\u540e\u3002 */
    fun unique(name: String, used: MutableSet<String>): String {
        val fitted = fit(name)
        if (used.add(fitted)) return fitted
        var n = 2
        while (true) {
            val candidate = fit(fitted, " ($n)")
            if (used.add(candidate)) return candidate
            n += 1
        }
    }

    private fun basePrefix(text: String, maxChars: Int, maxBytes: Int): String {
        val out = StringBuilder()
        var chars = 0
        var bytes = 0
        var i = 0
        while (i < text.length && chars < maxChars) {
            val cp = text.codePointAt(i)
            val size = when {
                cp <= 0x7f -> 1
                cp <= 0x7ff -> 2
                cp <= 0xffff -> 3
                else -> 4
            }
            if (bytes + size > maxBytes) break
            out.appendCodePoint(cp)
            chars++
            bytes += size
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    /** zip \u6761\u76ee\u53ea\u63a5\u53d7\u76f8\u5bf9\u8def\u5f84;\u62d2\u7edd\u7edd\u5bf9\u8def\u5f84\u3001\u53cd\u659c\u6760\u3001`.`/`..` \u6bb5\u3001\u76d8\u7b26\u548c\u7a7a\u6bb5\u3002 */
    fun entryPath(path: String): String {
        require(path.isNotBlank()) { "empty entry path" }
        require(!path.startsWith("/") && !path.startsWith("\\")) { "absolute entry path: $path" }
        require('\\' !in path) { "backslash in entry path: $path" }
        require(':' !in path.substringBefore('/')) { "drive or scheme in entry path: $path" }
        for (part in path.split('/')) {
            require(part.isNotEmpty() && part != "." && part != "..") { "bad entry path: $path" }
        }
        return path
    }
}
