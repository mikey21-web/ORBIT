package com.orbit.assistant.core.self

/**
 * \u7528\u6237\u6d4f\u89c8\u5668\u80fd\u4ee3\u5f00\u7684\u5730\u5740:\u53ea http/https\u3001\u4e0d\u8981\u8d26\u53f7\u5bc6\u7801\u3001\u957f\u5ea6\u6709\u9650\u3002
 * \u6838\u5fc3\u4e0d\u5f15\u7528\u7f51\u9875\u80fd\u529b(\u4f9d\u8d56\u65b9\u5411:\u80fd\u529b → \u6838\u5fc3),\u6240\u4ee5\u8fd9\u91cc\u53ea\u505a\u57fa\u672c\u68c0\u67e5;
 * App \u4fa7\u6253\u5f00\u65f6 [com.orbit.assistant.core.self.SelfPort] \u7684\u5b9e\u73b0\u8fd8\u4f1a\u7ecf\u6d4f\u89c8\u5668\u81ea\u5df1\u7684 WebUrlPolicy \u518d\u67e5\u4e00\u904d\u3002
 */
object SelfUrlPolicy {
    const val MAX_URL = 2048

    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")

    /** null = \u53ef\u4ee5;\u5426\u5219\u662f\u7ed9\u6a21\u578b\u770b\u7684\u539f\u56e0\u3002 */
    fun check(url: String): String? {
        val u = url.trim()
        if (u.length > MAX_URL) return "the URL is longer than $MAX_URL characters"
        if (u.isEmpty()) return "the URL is empty"
        if (u.any { it.isWhitespace() || it.isISOControl() }) return "the URL must not contain spaces or control characters"
        val scheme = SCHEME.find(u)?.groupValues?.get(1)?.lowercase()
            ?: return "the URL must start with http:// or https://"
        if (scheme != "http" && scheme != "https") return "only http/https URLs can be opened, not $scheme:"
        val authority = u.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty()) return "the URL has no domain"
        if ('@' in authority) return "URLs with a username or password are not allowed"
        return null
    }

    /** \u4e3b\u673a\u540d(\u5c0f\u5199\u3001\u53bb\u6389\u5f00\u5934\u7684 www.);\u89e3\u6790\u4e0d\u51fa\u4e3a null\u3002 */
    fun host(url: String): String? = runCatching {
        val authority = url.trim().substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || '@' in authority) return@runCatching null
        val h = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
        h.trim().trimEnd('.').lowercase().removePrefix("www.").takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** \u7528\u6237\u7ed9\u7684\u4e3b\u673a\u540d\u6216\u7f51\u5740 → \u4e3b\u673a\u540d\u3002 */
    fun hostOf(input: String): String? {
        val s = input.trim()
        return host(if ("://" in s) s else "https://$s")
    }
}
