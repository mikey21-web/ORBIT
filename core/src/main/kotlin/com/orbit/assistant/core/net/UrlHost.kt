package com.orbit.assistant.core.net

import java.net.IDN
import java.net.URI
import java.net.URLDecoder

/** \u7f51\u5740\u91cc\u7684\u4e3b\u673a\u540d\u4e0e\u7ad9\u70b9:\u300c\u5728\u54ea\u4e2a\u7f51\u7ad9\u300d\u7684\u8bf4\u6cd5(\u8bfb\u5c4f\u3001\u8fd0\u884c\u72b6\u6001\u3001\u77e5\u8bc6\u5339\u914d\u3001\u6280\u80fd\u8349\u7a3f)\u90fd\u6309\u5b83\u7b97\u3002 */
object UrlHost {
    /** \u5e38\u89c1\u7684\u4e24\u6bb5\u516c\u5171\u540e\u7f00\u3002 */
    private val TWO_PART_SUFFIXES = setOf(
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn", "ac.cn",
        "com.hk", "com.tw", "com.mo", "com.sg", "com.au", "com.br",
        "co.uk", "org.uk", "ac.uk", "co.jp", "ne.jp", "or.jp", "co.kr", "co.in", "co.nz",
    )

    /** \u6258\u7ba1\u5e73\u53f0:\u6bcf\u4e2a\u7528\u6237\u7684\u5b50\u57df\u540d\u662f\u4e0d\u540c\u7684\u7ad9\u70b9,\u5e73\u53f0\u57df\u540d\u672c\u8eab\u5f53\u516c\u5171\u540e\u7f00\u3002 */
    private val PRIVATE_SUFFIXES = setOf(
        "github.io", "vercel.app", "pages.dev", "netlify.app", "blogspot.com", "herokuapp.com",
        "amazonaws.com", "workers.dev", "web.app", "appspot.com", "firebaseapp.com",
    )

    /** \u56fd\u5bb6\u9876\u7ea7\u57df\u540d\u4e0b\u5e38\u4f5c\u7b2c\u4e8c\u6bb5\u516c\u5171\u540e\u7f00\u7684\u8bcd\u3002 */
    private val GENERIC_SECOND_LEVEL = setOf("co", "com", "net", "org", "gov", "edu", "ac", "or", "ne", "go")

    /** \u5c0f\u5199 ASCII \u57df\u540d(\u56fd\u9645\u5316\u57df\u540d\u8f6c\u6210 xn-- \u5f62\u5f0f),\u53bb\u6389\u7aef\u53e3\u548c\u5f00\u5934\u7684 www.;\u89e3\u6790\u4e0d\u51fa\u4e3a null\u3002 */
    fun of(url: String): String? = raw(url)?.removePrefix("www.")?.ifEmpty { null }

    /**
     * \u4e24\u4e2a\u5730\u5740\u662f\u5426\u540c\u4e00\u7ad9\u70b9:\u4e3b\u673a\u540d\u76f8\u540c(\u4e0d\u8ba1 www),\u6216\u540c\u5c5e\u4e00\u4e2a\u80fd\u786e\u5b9a\u7684\u53ef\u6ce8\u518c\u57df\u540d\u3002
     * \u4e0d\u770b\u534f\u8bae\u548c\u7aef\u53e3\u3002\u62ff\u4e0d\u51c6\u7684\u540e\u7f00\u4e00\u5f8b\u5224\u4e3a\u4e0d\u540c\u7ad9\u70b9\u3002
     */
    fun sameSite(a: String, b: String): Boolean {
        val ha = of(a) ?: return false
        val hb = of(b) ?: return false
        if (ha == hb) return true
        val sa = registrable(ha) ?: return false
        return sa == registrable(hb)
    }

    internal fun raw(url: String): String? {
        val u = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        // \u542b\u975e ASCII \u5b57\u7b26\u7684\u4e3b\u673a\u540d URI \u89e3\u6790\u4e0d\u51fa host,\u4ece authority \u91cc\u53d6
        val h = u.host ?: u.rawAuthority?.let(::hostOfAuthority) ?: return null
        val ascii = runCatching { IDN.toASCII(h.trimEnd('.')) }.getOrNull()?.lowercase() ?: return null
        return ascii.ifEmpty { null }
    }

    private fun hostOfAuthority(authority: String): String? {
        val a = URLDecoder.decode(authority.substringAfterLast('@'), "UTF-8")
        if (a.startsWith("[")) return a.substringBefore(']') + "]"
        return a.substringBefore(':').ifEmpty { null }
    }

    /** \u53ef\u6ce8\u518c\u57df\u540d(\u516c\u5171\u540e\u7f00\u518d\u52a0\u4e00\u6bb5);\u540e\u7f00\u62ff\u4e0d\u51c6\u3001\u6216\u4e3b\u673a\u540d\u5c31\u662f\u540e\u7f00\u672c\u8eab\u65f6\u4e3a null\u3002 */
    fun registrable(host: String): String? {
        if (host.startsWith("[") || host.all { it.isDigit() || it == '.' }) return null
        val labels = host.split('.')
        if (labels.size < 2 || labels.any { it.isEmpty() }) return null
        fun tail(n: Int) = labels.takeLast(n).joinToString(".")
        val suffixLen = when {
            tail(2) in PRIVATE_SUFFIXES || tail(2) in TWO_PART_SUFFIXES -> 2
            labels.last().length == 2 && labels.size >= 2 &&
                (labels[labels.size - 2].length <= 3 || labels[labels.size - 2] in GENERIC_SECOND_LEVEL) -> 2
            else -> 1
        }
        if (labels.size <= suffixLen) return null
        return tail(suffixLen + 1)
    }
}
