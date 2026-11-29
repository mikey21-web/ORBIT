package com.orbit.assistant.ui.viewer

/** \u5185\u7f6e\u67e5\u770b\u5668\u80fd\u663e\u793a\u7684\u51e0\u7c7b\u6587\u4ef6;\u4e0d\u5728\u8fd9\u91cc\u7684\u4ea4\u7ed9\u522b\u7684 App\u3002 */
enum class ViewerKind { Html, Markdown, Pdf, Image, Text }

object ViewerKinds {
    private val images = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
    private val texts = setOf(
        "txt", "text", "log", "csv", "tsv", "json", "jsonl", "ndjson", "xml", "yaml", "yml", "toml", "ini", "conf", "cfg",
        "properties", "env", "kt", "kts", "java", "py", "js", "mjs", "ts", "tsx", "jsx", "sh", "bash", "zsh", "c", "h", "cpp",
        "hpp", "cc", "go", "rs", "rb", "php", "swift", "sql", "css", "scss", "gradle", "diff", "patch", "srt", "vtt",
    )
    private val imageMimes = images.map { if (it == "jpg") "image/jpeg" else "image/$it" }.toSet() + "image/x-ms-bmp"
    private val textMimes = setOf(
        "application/json", "application/xml", "application/javascript", "application/x-javascript", "application/x-yaml",
        "application/yaml", "application/x-sh", "application/toml", "application/sql",
    )

    /**
     * \u6309\u5185\u5bb9\u63d0\u4f9b\u65b9\u7ed9\u7684 MIME \u7c7b\u578b\u8ba4,\u8ba4\u4e0d\u51fa(\u7a7a\u3001`application/octet-stream`\u3001\u6cdb\u6cdb\u7684 `text/plain`)\u65f6\u770b\u6269\u5c55\u540d\u3002
     * \u660e\u786e\u7684 HTML / Markdown / PDF / \u56fe\u7247\u7c7b\u578b\u76f4\u63a5\u5b9a;`text/plain` \u7684 .md \u4ecd\u6309 Markdown \u663e\u793a\u3002\u90fd\u4e0d\u662f\u8fd4\u56de null\u3002
     */
    fun of(mime: String?, name: String): ViewerKind? {
        val m = mime?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        when {
            m == "text/html" || m == "application/xhtml+xml" -> return ViewerKind.Html
            m == "text/markdown" || m == "text/x-markdown" -> return ViewerKind.Markdown
            m == "application/pdf" -> return ViewerKind.Pdf
            m in imageMimes -> return ViewerKind.Image
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext == "html" || ext == "htm" || ext == "xhtml" -> ViewerKind.Html
            ext == "md" || ext == "markdown" -> ViewerKind.Markdown
            ext == "pdf" -> ViewerKind.Pdf
            ext in images -> ViewerKind.Image
            ext in texts -> ViewerKind.Text
            m.startsWith("image/") -> null
            m.startsWith("text/") || m in textMimes || m.endsWith("+json") || m.endsWith("+xml") -> ViewerKind.Text
            else -> null
        }
    }
}
