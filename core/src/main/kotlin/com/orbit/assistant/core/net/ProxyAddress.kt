package com.orbit.assistant.core.net

import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder

/**
 * \u4e00\u4e2a\u7f51\u7edc\u4ee3\u7406\u5730\u5740,\u5f62\u5982 `\u534f\u8bae://[\u7528\u6237:\u5bc6\u7801@]\u4e3b\u673a:\u7aef\u53e3`:\u534f\u8bae\u662f http\u3001https\u3001socks5\u3001socks5h \u4e4b\u4e00,\u540e\u9762\u4e0d\u5e26\u8def\u5f84\u3002
 * [toString] \u4e0d\u5e26\u8d26\u53f7\u5bc6\u7801,\u5199\u8fdb\u65e5\u5fd7\u3001\u663e\u793a\u5728\u754c\u9762\u4e0a\u90fd\u4e0d\u4f1a\u6cc4\u9732\u3002
 */
class ProxyAddress private constructor(
    val scheme: String,
    /** \u4e3b\u673a\u540d\u6216 IP;IPv6 \u4e0d\u5e26\u65b9\u62ec\u53f7\u3002 */
    val host: String,
    val port: Int,
    val user: String,
    val password: String,
) {
    val socks: Boolean get() = scheme == "socks5" || scheme == "socks5h"
    val hasCredentials: Boolean get() = user.isNotEmpty()

    /**
     * Orbit \u81ea\u5df1\u7684\u8fde\u63a5(\u8c03\u6a21\u578b\u3001\u4e0b\u66f4\u65b0\u3001\u5185\u7f6e\u6d4f\u89c8\u5668)\u80fd\u4e0d\u80fd\u8d70\u5b83\u3002https \u4ee3\u7406\u8981\u5148\u548c\u4ee3\u7406\u672c\u8eab\u63e1 TLS,
     * \u8fd9\u4e9b\u8fde\u63a5\u7528\u7684\u7f51\u7edc\u5e93\u4e0d\u652f\u6301,\u53ea\u6709\u5bb9\u5668\u91cc\u7684\u547d\u4ee4(curl \u7b49)\u7528\u5f97\u4e0a\u3002
     */
    val forApp: Boolean get() = scheme != "https"

    fun javaProxy(): Proxy = Proxy(if (socks) Proxy.Type.SOCKS else Proxy.Type.HTTP, InetSocketAddress.createUnresolved(host, port))

    /** \u7ed9\u4eba\u770b\u7684\u5199\u6cd5:\u534f\u8bae\u3001\u4e3b\u673a\u3001\u7aef\u53e3,\u4e0d\u5e26\u8d26\u53f7\u5bc6\u7801\u3002 */
    val display: String get() = "$scheme://${if (host.contains(':')) "[$host]" else host}:$port"

    override fun toString(): String = display

    companion object {
        val SCHEMES = setOf("http", "https", "socks5", "socks5h")

        /** \u89e3\u6790\u4ee3\u7406\u5730\u5740;\u7a7a\u4e32\u6216\u5199\u6cd5\u4e0d\u5bf9\u4e3a null\u3002 */
        fun parse(text: String): ProxyAddress? {
            val v = text.trim()
            if (v.isEmpty() || v.any { it.isWhitespace() }) return null
            val u = runCatching { URI(v) }.getOrNull() ?: return null
            val scheme = u.scheme?.lowercase() ?: return null
            if (scheme !in SCHEMES) return null
            val host = u.host?.removeSurrounding("[", "]")?.takeIf { it.isNotEmpty() } ?: return null
            if (u.port !in 1..65535) return null
            if (!(u.rawPath.isNullOrEmpty() || u.rawPath == "/") || u.rawQuery != null || u.rawFragment != null) return null
            val info = u.rawUserInfo.orEmpty()
            val user = decodeCredential(info.substringBefore(':'))
            val password = decodeCredential(info.substringAfter(':', ""))
            return ProxyAddress(scheme, host, u.port, user, password)
        }

        // URI \u4e2d\u7684\u52a0\u53f7\u662f\u5b57\u9762\u5b57\u7b26,\u89e3\u7801\u65f6\u4fdd\u7559\u5b83\u3002
        private fun decodeCredential(value: String): String = URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")

        /** \u7a7a\u4e32(\u4e0d\u7528\u4ee3\u7406),\u6216\u80fd\u89e3\u6790\u7684\u4ee3\u7406\u5730\u5740\u3002 */
        fun valid(text: String): Boolean = text.isBlank() || parse(text) != null
    }
}
