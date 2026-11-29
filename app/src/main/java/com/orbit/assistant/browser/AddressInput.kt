package com.orbit.assistant.browser

import com.orbit.assistant.core.cap.web.WebUrlPolicy

/**
 * \u5730\u5740\u680f\u548c\u9996\u9875\u641c\u7d22\u6846\u91cc\u8f93\u5165\u7684\u4e00\u53e5\u8bdd → \u8981\u6253\u5f00\u7684\u7f51\u5740\u3002
 * - \u5e26 `://` \u7684\u539f\u6837\u6253\u5f00(\u80fd\u4e0d\u80fd\u6253\u5f00\u7531 [WebUrlPolicy.checkNavigable] \u518d\u5224);
 * - localhost\u3001IPv4\u3001\u65b9\u62ec\u53f7\u91cc\u7684 IPv6(\u53ef\u5e26\u7aef\u53e3\u548c\u8def\u5f84)\u8865\u4e0a http://;
 * - \u50cf\u57df\u540d\u7684(\u7531\u70b9\u9694\u5f00\u7684\u82f1\u6587\u5b57\u6bcd\u3001\u6570\u5b57\u3001\u8fde\u5b57\u7b26,\u6700\u540e\u4e00\u6bb5\u662f\u81f3\u5c11\u4e24\u4e2a\u5b57\u6bcd\u6216 xn-- \u5f00\u5934,\u53ef\u5e26\u7aef\u53e3\u548c\u8def\u5f84)\u8865\u4e0a https://;
 * - \u5176\u4f59(\u542b\u7a7a\u683c\u3001\u4e2d\u6587\u3001\u53ea\u6709\u4e00\u4e2a\u8bcd\u3001\u90ae\u7bb1\u8fd9\u7c7b)\u7528 [engine] \u641c\u7d22,\u9ed8\u8ba4\u5fc5\u5e94\u3002
 */
object AddressInput {
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
    private val LABEL = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    private val TLD = Regex("^([A-Za-z]{2,63}|xn--[A-Za-z0-9-]{1,59})$")
    private val IPV4 = Regex("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$")
    private val IPV6 = Regex("^\\[[0-9A-Fa-f:.]+]$")
    private val PORT = Regex("^\\d{1,5}$")

    /** \u8f93\u5165\u4e3a\u7a7a(\u53ea\u6709\u7a7a\u767d)\u65f6\u4e3a null\u3002 */
    fun resolve(input: String, engine: SearchEngineSpec = SearchEngine.Bing): String? {
        val s = input.trim()
        if (s.isEmpty()) return null
        if (s.any { it.isWhitespace() }) return search(s, engine)
        if (SCHEME.containsMatchIn(s)) return s
        val (host, port) = authority(s) ?: return search(s, engine)
        if (port != null && (!PORT.matches(port) || port.toInt() !in 1..65535)) return search(s, engine)
        return when {
            host.equals("localhost", ignoreCase = true) || IPV4.matches(host) || IPV6.matches(host) -> "http://$s"
            domain(host) -> "https://$s"
            else -> search(s, engine)
        }
    }

    fun search(query: String, engine: SearchEngineSpec = SearchEngine.Bing): String = engine.searchUrl(query)

    /** \u7f51\u5740\u662f [engines] \u91cc\u67d0\u4e2a\u641c\u7d22\u5f15\u64ce\u7684\u641c\u7d22\u7ed3\u679c\u9875\u65f6\u4e3a\u641c\u7684\u8bcd,\u5426\u5219\u4e3a null\u3002 */
    fun searchQuery(url: String, engines: List<SearchEngineSpec> = SearchEngine.entries): String? =
        SearchEngineSpec.match(url, engines)?.second

    /** \u5f00\u5934\u5230\u7b2c\u4e00\u4e2a / ? # \u4e3a\u6b62\u7684\u4e3b\u673a\u540d\u548c\u7aef\u53e3;\u91cc\u9762\u5e26 @ \u7b49\u4e0d\u50cf\u4e3b\u673a\u540d\u7684\u5b57\u7b26\u65f6\u4e3a null\u3002 */
    private fun authority(s: String): Pair<String, String?>? {
        val auth = s.substringBefore('/').substringBefore('?').substringBefore('#')
        if (auth.isEmpty() || '@' in auth) return null
        if (auth.startsWith("[")) {
            val end = auth.indexOf(']')
            if (end < 0) return null
            val rest = auth.substring(end + 1)
            if (rest.isNotEmpty() && !rest.startsWith(":")) return null
            return auth.substring(0, end + 1) to rest.removePrefix(":").ifEmpty { null }
        }
        val parts = auth.split(':')
        return when (parts.size) {
            1 -> parts[0] to null
            2 -> parts[0] to parts[1]
            else -> null
        }
    }

    private fun domain(host: String): Boolean {
        val labels = host.split('.')
        if (labels.size < 2) return false
        return labels.all { LABEL.matches(it) } && TLD.matches(labels.last())
    }
}
