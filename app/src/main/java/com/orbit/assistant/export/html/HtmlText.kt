package com.orbit.assistant.export.html

import org.commonmark.renderer.html.DefaultUrlSanitizer
import org.commonmark.renderer.html.UrlSanitizer
import java.net.URLEncoder

/** HTML \u91cc\u6240\u6709\u6765\u81ea\u5bf9\u8bdd\u3001\u7f51\u9875\u3001\u5de5\u5177\u6216\u6587\u4ef6\u7684\u6587\u5b57\u90fd\u4ece\u8fd9\u91cc\u8fc7\u3002 */
internal object HtmlText {
    fun escape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    /** \u5916\u90e8\u94fe\u63a5\u53ea\u5141\u8bb8 http/https\uff0c\u8fd4\u56de\u503c\u5df2\u7ecf\u8fc7\u5c5e\u6027\u8f6c\u4e49\u3002 */
    fun link(url: String): String? {
        val trimmed = url.trim()
        if (!isRemote(trimmed)) return null
        return escape(trimmed)
    }

    /** \u5305\u5185\u8def\u5f84\u4fdd\u7559\u5355\u6bb5\u6587\u4ef6\u540d\uff0c\u5206\u9694\u7b26\u548c HTML \u5b57\u7b26\u5168\u90e8\u767e\u5206\u53f7\u7f16\u7801\u3002 */
    fun assetPath(fileName: String): String =
        "assets/" + URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")

    /**
     * CommonMark \u81ea\u5e26\u7684 sanitizer \u4f1a\u4fdd\u7559\u76f8\u5bf9\u5730\u5740\u3002\u6a21\u578b\u6b63\u6587\u53ea\u5141\u8bb8\u660e\u786e\u7684 http/https \u94fe\u63a5\uff0c
     * \u4ee5\u53ca\u672c\u7c7b\u767d\u540d\u5355\u5185\u7684\u5b89\u5168 data \u56fe\u7247\uff1b\u76f8\u5bf9\u8def\u5f84\u53ea\u7531\u672c\u540e\u7aef\u4e3a\u5305\u5185\u8d44\u4ea7\u751f\u6210\u3002
     */
    fun urlSanitizer(): UrlSanitizer {
        val delegate = DefaultUrlSanitizer(listOf("http", "https"))
        return object : UrlSanitizer {
            override fun sanitizeLinkUrl(url: String): String =
                if (isRemote(url.trim())) delegate.sanitizeLinkUrl(url) else ""

            override fun sanitizeImageUrl(url: String): String {
                val trimmed = url.trim()
                if (SAFE_DATA_IMAGE.containsMatchIn(trimmed)) return trimmed
                return if (isRemote(trimmed)) delegate.sanitizeImageUrl(url) else ""
            }
        }
    }

    private val SAFE_DATA_IMAGE = Regex("^data:image/(?:png|gif|jpeg|webp)(?:[;,]|$)", RegexOption.IGNORE_CASE)

    private fun isRemote(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
}
