package com.orbit.assistant.cap.web

import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import com.orbit.assistant.core.cap.web.WebUrlPolicy

/**
 * \u9000\u51fa\u7f51\u7ad9:\u5c3d\u529b\u800c\u4e3a\u3002\u7cfb\u7edf\u63a5\u53e3\u53ea\u80fd\u6309\u7f51\u5740\u8bfb\u5230 Cookie \u7684\u540d\u5b57,\u8bfb\u4e0d\u5230\u8def\u5f84\u3001\u57df\u4e0e HttpOnly \u7ec6\u8282,
 * \u6240\u4ee5\u5bf9\u8fd9\u4e2a\u4e3b\u673a\u540d\u53ca\u5404\u7ea7\u4e0a\u7ea7\u57df(\u5230\u53ef\u6ce8\u518c\u57df\u540d\u4e3a\u6b62)\u8bfb\u5230\u7684\u6bcf\u4e2a Cookie,\u5206\u522b\u6309\u300c\u53ea\u5c5e\u4e8e\u4e3b\u673a\u300d\u548c\u300c\u5c5e\u4e8e\u6574\u4e2a\u57df\u300d\u5199\u4e00\u6761\u8fc7\u671f\u8bb0\u5f55,
 * \u518d\u6e05\u6389\u8fd9\u4e9b\u6765\u6e90\u7684\u7f51\u9875\u5b58\u50a8\u3002\u4e2a\u522b\u7f51\u7ad9\u7684\u767b\u5f55\u53ef\u80fd\u4ecd\u5728,\u5f7b\u5e95\u6e05\u9664\u7528 [logoutAll]\u3002
 * [cookies]\u3001[storage] \u7528 orbit \u7f51\u9875\u914d\u7f6e\u7684(\u89c1 [WebTab.cookieManager]);\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
 */
class WebLogin(private val cookies: CookieManager, private val storage: WebStorage, private val registry: SiteRegistry?) {

    /** \u8fd4\u56de\u8fc7\u671f\u6389\u7684 Cookie \u4e2a\u6570(\u6309\u540d\u5b57\u8ba1)\u3002 */
    fun logout(host: String): Int {
        val h = WebUrlPolicy.host("https://${host.trim()}") ?: return 0
        var expired = 0
        for (d in domainsFor(h)) {
            for (scheme in listOf("https", "http")) {
                val url = "$scheme://$d/"
                val names = cookieNames(cookies.getCookie(url))
                for (name in names) expiryLines(name, d).forEach { cookies.setCookie(url, it) }
                if (scheme == "https") expired += names.size
                storage.deleteOrigin("$scheme://$d")
            }
            storage.deleteOrigin("https://www.$d")
        }
        cookies.flush()
        registry?.remove(h)
        return expired
    }

    /**
     * \u5168\u90e8\u9000\u51fa\u5e76\u6e05\u9664\u7f51\u9875\u6570\u636e:\u6240\u6709 Cookie(\u542b\u4f1a\u8bdd Cookie)\u3001\u6240\u6709\u7f51\u9875\u5b58\u50a8\u3001[views] \u7684\u7f13\u5b58(\u7f13\u5b58\u662f\u6574\u4e2a\u7f51\u9875\u914d\u7f6e\u5171\u7528\u7684,
     * \u7ed9\u4e00\u4e2a\u89c6\u56fe\u5c31\u6e05\u6389\u5168\u90e8)\u3001[database] \u91cc\u8bb0\u4f4f\u7684 HTTP \u8ba4\u8bc1\u8d26\u53f7,\u7ad9\u70b9\u767b\u8bb0\u8868\u6e05\u7a7a\u3002\u4ecd\u662f\u5c3d\u529b\u800c\u4e3a\u3002
     */
    fun logoutAll(views: List<WebView> = emptyList(), database: WebViewDatabase? = null) {
        cookies.removeSessionCookies(null)
        cookies.removeAllCookies(null)
        cookies.flush()
        storage.deleteAllData()
        views.forEach { runCatching { it.clearCache(true) } }
        database?.let { runCatching { it.clearHttpAuthUsernamePassword() } }
        registry?.clear()
    }

    companion object {
        /** \u4e3b\u673a\u540d\u548c\u5b83\u7684\u5404\u7ea7\u4e0a\u7ea7\u57df,\u5230\u53ef\u6ce8\u518c\u57df\u540d\u4e3a\u6b62;\u8ba4\u4e0d\u51fa\u53ef\u6ce8\u518c\u57df\u540d\u65f6\u53ea\u6709\u5b83\u81ea\u5df1\u3002 */
        fun domainsFor(host: String): List<String> {
            val top = WebUrlPolicy.registrable(host) ?: return listOf(host)
            val out = mutableListOf<String>()
            var d = host
            while (true) {
                out += d
                if (d == top || !d.contains('.')) break
                d = d.substringAfter('.')
            }
            return out
        }

        /** Cookie \u5934\u91cc\u7684\u540d\u5b57,\u53bb\u91cd,\u4fdd\u6301\u987a\u5e8f\u3002 */
        fun cookieNames(header: String?): List<String> =
            header.orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.distinct()

        /** \u8ba9\u4e00\u4e2a Cookie \u8fc7\u671f\u7684\u4e24\u6761\u5199\u6cd5:\u53ea\u5c5e\u4e8e\u4e3b\u673a\u7684,\u548c\u5c5e\u4e8e\u6574\u4e2a\u57df\u7684\u3002 */
        fun expiryLines(name: String, domain: String) = listOf(
            "$name=; Max-Age=0; Path=/",
            "$name=; Max-Age=0; Path=/; Domain=.$domain",
        )
    }
}
