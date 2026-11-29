package com.orbit.assistant.browser

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

/**
 * \u4e00\u4e2a\u641c\u7d22\u5f15\u64ce:\u8d77\u59cb\u9875\u548c\u5730\u5740\u680f\u663e\u793a\u540d\u5b57([displayName]),\u641c\u7d22\u8bcd\u6362\u6210\u641c\u7d22\u7f51\u5740([searchUrl]),
 * \u518d\u4ece\u7f51\u5740\u8bfb\u56de\u641c\u7d22\u8bcd([queryOf],\u7528\u6765\u5728\u300c\u6700\u8fd1\u6253\u5f00\u300d\u548c\u5730\u5740\u680f\u91cc\u663e\u793a\u641c\u7684\u8bcd)\u3002
 * \u5185\u7f6e\u7684\u51e0\u4e2a\u662f [SearchEngine],\u7528\u6237\u81ea\u5df1\u52a0\u7684\u662f [CustomSearchEngine]\u3002
 */
sealed interface SearchEngineSpec {
    val id: String
    val displayName: String

    fun searchUrl(query: String): String

    /** \u7f51\u5740\u662f\u8fd9\u4e2a\u5f15\u64ce\u7684\u641c\u7d22\u7ed3\u679c\u9875\u65f6\u4e3a\u641c\u7684\u8bcd,\u5426\u5219\u4e3a null\u3002 */
    fun queryOf(url: String): String?

    companion object {
        /** \u7f51\u5740\u662f [engines] \u91cc\u54ea\u4e2a\u5f15\u64ce\u7684\u641c\u7d22\u7ed3\u679c\u9875\u3001\u641c\u7684\u662f\u4ec0\u4e48;\u90fd\u4e0d\u662f\u4e3a null\u3002\u53ea\u89e3\u7801\u4e00\u6b21\u3002 */
        fun match(url: String, engines: List<SearchEngineSpec>): Pair<SearchEngineSpec, String>? =
            engines.firstNotNullOfOrNull { e -> e.queryOf(url)?.let { e to it } }

        /** \u7f51\u5740\u662f [engines] \u91cc\u54ea\u4e2a\u5f15\u64ce\u7684\u641c\u7d22\u7ed3\u679c\u9875;\u90fd\u4e0d\u662f\u4e3a null\u3002 */
        fun of(url: String, engines: List<SearchEngineSpec>): SearchEngineSpec? = match(url, engines)?.first
    }
}

/**
 * \u5185\u7f6e\u7684\u641c\u7d22\u5f15\u64ce\u3002\u6bcf\u4e2a\u53ea\u662f\u4e00\u4e2a\u524d\u7f00:\u641c\u7d22\u7f51\u5740\u662f\u524d\u7f00\u52a0\u7f16\u7801\u540e\u7684\u8bcd,\u53cd\u8fc7\u6765\u4ece\u7f51\u5740\u8ba4\u51fa\u641c\u7684\u662f\u4ec0\u4e48\u3002
 * \u540d\u5b57\u6309\u754c\u9762\u8bed\u8a00\u53d6:\u54c1\u724c\u540d\u591a\u6570\u8bed\u8a00\u7167\u5199,\u7b80\u4e2d\u5199\u300c\u5fc5\u5e94\u300d\u300c\u8c37\u6b4c\u300d\u300c\u767e\u5ea6\u300d\u3002
 */
enum class SearchEngine(override val id: String, private val nameRes: Int, private val prefix: String) : SearchEngineSpec {
    Bing("bing", R.string.browser_engine_bing, "https://www.bing.com/search?q="),
    Google("google", R.string.browser_engine_google, "https://www.google.com/search?q="),
    DuckDuckGo("duckduckgo", R.string.browser_engine_duckduckgo, "https://duckduckgo.com/?q="),
    Baidu("baidu", R.string.browser_engine_baidu, "https://www.baidu.com/s?wd=");

    override val displayName: String get() = tr(nameRes)

    override fun searchUrl(query: String): String = prefix + URLEncoder.encode(query.trim(), "UTF-8")

    override fun queryOf(url: String): String? {
        if (!url.startsWith(prefix)) return null
        val q = url.removePrefix(prefix).substringBefore('&').substringBefore('#')
        return decode(q)
    }

    companion object {
        fun fromId(id: String?): SearchEngine? = entries.firstOrNull { it.id == id }
    }
}

/**
 * \u7528\u6237\u81ea\u5df1\u52a0\u7684\u641c\u7d22\u5f15\u64ce:\u4e00\u4e2a\u7f51\u5740\u6a21\u677f,\u7528 [PLACEHOLDER] \u4ee3\u8868\u641c\u7d22\u8bcd,\u4f8b\u5982 `https://example.com/search?q=%s`\u3002
 * \u6a21\u677f\u5fc5\u987b\u6b63\u597d\u4e00\u4e2a\u5360\u4f4d\u7b26;\u751f\u51fa\u7684\u7f51\u5740\u4ee5\u6a21\u677f\u524d\u534a\u6bb5\u5f00\u5934,\u540e\u9762(\u6709\u7684\u8bdd)\u662f\u6a21\u677f\u540e\u534a\u6bb5\u3002
 * \u4ece\u7f51\u5740\u8bfb\u56de\u641c\u7d22\u8bcd\u65f6,\u540e\u534a\u6bb5\u4e3a\u7a7a\u5c31\u53d6\u5230 `&` \u6216 `#` \u4e3a\u6b62,\u5426\u5219\u53d6\u5230\u540e\u534a\u6bb5\u51fa\u73b0\u7684\u4f4d\u7f6e\u4e3a\u6b62\u3002
 */
@ConsistentCopyVisibility
data class CustomSearchEngine private constructor(
    override val id: String,
    private val name: String,
    val template: String,
) : SearchEngineSpec {
    override val displayName: String get() = name

    private val prefix = template.substringBefore(PLACEHOLDER)
    private val suffix = template.substringAfter(PLACEHOLDER, "")

    override fun searchUrl(query: String): String =
        template.replace(PLACEHOLDER, URLEncoder.encode(query.trim(), "UTF-8"))

    override fun queryOf(url: String): String? {
        if (!url.startsWith(prefix)) return null
        val rest = url.removePrefix(prefix)
        val raw = if (suffix.isEmpty()) {
            rest.substringBefore('&').substringBefore('#')
        } else {
            rest.substring(0, suffixStart(rest) ?: return null)
        }
        return decode(raw)
    }

    /** \u6a21\u677f\u540e\u534a\u6bb5\u51fa\u73b0\u7684\u4f4d\u7f6e:\u540e\u9762\u5f97\u662f\u7ed3\u5c3e\u3001`&` \u6216 `#`,\u514d\u5f97\u641c\u7d22\u8bcd\u91cc\u6b63\u597d\u4e5f\u6709\u8fd9\u4e00\u6bb5\u65f6\u622a\u9519\u3002 */
    private fun suffixStart(rest: String): Int? {
        var from = 0
        while (true) {
            val i = rest.indexOf(suffix, from)
            if (i < 0) return null
            val after = i + suffix.length
            if (after == rest.length || rest[after] == '&' || rest[after] == '#') return i
            from = i + 1
        }
    }

    companion object {
        const val PLACEHOLDER = "%s"

        /** \u6309\u7528\u6237\u8f93\u5165\u7684\u540d\u5b57\u548c\u7f51\u5740\u5efa\u4e00\u4e2a;\u540d\u5b57\u4e3a\u7a7a\u3001\u7f51\u5740\u4e0d\u662f http(s) \u6216\u4e0d\u662f\u6b63\u597d\u4e00\u4e2a\u5360\u4f4d\u7b26\u65f6\u4e3a null\u3002 */
        fun create(name: String, template: String): CustomSearchEngine? =
            create("custom:" + UUID.randomUUID(), name, template)

        /** \u4ece\u5b58\u4e0b\u7684\u5185\u5bb9\u8fd8\u539f;\u4e0d\u5408\u6cd5(\u65e7\u7248\u672c\u3001\u6587\u4ef6\u88ab\u6539\u574f)\u65f6\u4e3a null\u3002 */
        internal fun create(id: String, name: String, template: String): CustomSearchEngine? {
            val n = name.trim()
            val t = template.trim()
            if (n.isEmpty() || id.isBlank() || !valid(t)) return null
            return CustomSearchEngine(id, n, t)
        }

        private fun valid(template: String): Boolean {
            if (Regex(PLACEHOLDER).findAll(template).count() != 1) return false
            if (!template.startsWith("http://") && !template.startsWith("https://")) return false
            if (template.any { it.isWhitespace() }) return false
            val hostStart = template.indexOf("://") + 3
            val authorityEnd = listOf(template.indexOf('/', hostStart), template.indexOf('?', hostStart), template.indexOf('#', hostStart))
                .filter { it >= 0 }.minOrNull() ?: template.length
            if (template.indexOf(PLACEHOLDER) < authorityEnd) return false
            return runCatching { URI(template.replace(PLACEHOLDER, "orbit")).rawAuthority?.isNotBlank() == true }.getOrDefault(false)
        }
    }
}

private fun decode(raw: String): String? =
    runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
