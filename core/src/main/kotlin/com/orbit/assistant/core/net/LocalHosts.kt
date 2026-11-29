package com.orbit.assistant.core.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * \u5730\u5740\u662f\u4e0d\u662f\u5728\u672c\u673a\u6216\u5c40\u57df\u7f51\u91cc\u3002\u53ea\u770b\u5730\u5740\u672c\u8eab,\u4e0d\u505a\u57df\u540d\u89e3\u6790\u3002
 * - [isLocal](\u4e25\u683c):\u672c\u673a(localhost\u3001127.0.0.0/8\u3001::1)\u3001\u79c1\u6709\u7f51\u6bb5(10/8\u3001172.16/12\u3001192.168/16\u3001IPv6 \u7684 fc00::/7)\u3001
 *   \u94fe\u8def\u672c\u5730(169.254/16\u3001fe80::/10)\u548c `.local` \u540d\u5b57\u3002\u7528\u6765\u5224\u65ad\u660e\u6587 http \u5b89\u4e0d\u5b89\u5168\u8fd9\u7c7b\u4e8b\u3002
 * - [bypassesProxy](\u5bbd\u4e00\u4e9b):\u8d70\u7f51\u7edc\u4ee3\u7406\u65f6\u7167\u65e7\u76f4\u8fde\u7684\u5730\u5740——[isLocal] \u4e4b\u5916,\u8fd8\u6709\u4e0d\u5e26\u70b9\u7684\u4e3b\u673a\u540d(\u5c40\u57df\u7f51\u91cc\u7684\u673a\u5668\u540d)\u3001
 *   \u5c40\u57df\u7f51\u5e38\u7528\u7684\u540e\u7f00(`.lan`\u3001`.home.arpa`\u3001`.internal`)\u548c\u8fd0\u8425\u5546\u7ea7 NAT \u7684\u5171\u4eab\u7f51\u6bb5 100.64/10(\u7ec4\u7f51\u5de5\u5177\u5e38\u7ed9\u8bbe\u5907\u5206\u8fd9\u6bb5)\u3002
 *   \u672c\u673a\u3001\u5c40\u57df\u7f51\u91cc\u8dd1\u7684\u6a21\u578b\u670d\u52a1\u4ee3\u7406\u591a\u534a\u5230\u4e0d\u4e86,\u6240\u4ee5\u76f4\u8fde\u3002
 */
object LocalHosts {
    fun isLocal(host: String): Boolean {
        val h = normalize(host)
        if (h.isEmpty()) return false
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local")) return true
        ipv4(h)?.let { (a, b) -> return privateIpv4(a, b) }
        if (':' in h) {
            // ::1 \u7684\u5b8c\u6574\u5199\u6cd5\u4e5f\u662f\u672c\u673a\u56de\u73af
            if (h == "::1" || h == "0:0:0:0:0:0:0:1") return true
            // ::ffff:a.b.c.d \u662f IPv4-mapped IPv6,\u6309\u91cc\u9762\u90a3\u6bb5 IPv4 \u5224\u65ad;\u672c\u673a\u6a21\u578b\u670d\u52a1\u5e38\u8fd9\u6837\u5199
            if (h.startsWith("::ffff:")) {
                val (a, b) = ipv4(h.removePrefix("::ffff:")) ?: return false
                return privateIpv4(a, b)
            }
            val first = h.substringBefore(':').toIntOrNull(16) ?: return false
            return first and 0xfe00 == 0xfc00 || first and 0xffc0 == 0xfe80
        }
        return false
    }

    private fun privateIpv4(a: Int, b: Int) =
        a == 127 || a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)

    /**
     * \u662f\u4e0d\u662f\u672c\u673a\u3001\u5c40\u57df\u7f51,\u6216\u7ec4\u7f51\u5de5\u5177\u5e38\u7528\u7684 CGNAT \u7f51\u6bb5 100.64/10\u3002
     * Tailscale \u8fd9\u7c7b VPN \u7ed9\u8bbe\u5907\u5206\u8fd9\u6bb5\u5730\u5740\u3001\u6d41\u91cf\u5df2\u5728\u7f51\u7edc\u5c42\u52a0\u5bc6,\u660e\u6587 http \u4e5f\u5b89\u5168;
     * \u6240\u4ee5\u300c\u660e\u6587 http \u53ef\u4e0d\u53ef\u63a5\u53d7\u300d\u8fd9\u7c7b\u5224\u65ad\u628a\u5b83\u5f53\u79c1\u6709\u5730\u5740\u770b\u3002\u6bd4 [isLocal] \u591a\u8ba4\u8fd9\u4e00\u6bb5\u3002
     */
    fun isPrivateOrMesh(host: String): Boolean {
        if (isLocal(host)) return true
        val h = normalize(host)
        if (h.isEmpty()) return false
        ipv4(h)?.let { (a, b) -> return a == 100 && b in 64..127 }
        if (h.startsWith("::ffff:")) {
            val (a, b) = ipv4(h.removePrefix("::ffff:")) ?: return false
            return a == 100 && b in 64..127
        }
        return false
    }

    /** \u8d70\u7f51\u7edc\u4ee3\u7406\u65f6\u8fd9\u4e2a\u4e3b\u673a\u7167\u65e7\u76f4\u8fde\u3002 */
    fun bypassesProxy(host: String): Boolean {
        if (isLocal(host)) return true
        val h = normalize(host)
        if (h.isEmpty()) return false
        if (PROXY_SUFFIXES.any { h.endsWith(it) }) return true
        ipv4(h)?.let { (a, b) -> return a == 100 && b in 64..127 }
        if (':' in h) return false
        return '.' !in h
    }

    /** \u660e\u6587 http\u3001\u53c8\u4e0d\u5728\u672c\u673a\u6216\u5c40\u57df\u7f51\u7684\u5730\u5740:Key \u548c\u5bf9\u8bdd\u4f1a\u5728\u7f51\u4e0a\u4e0d\u52a0\u5bc6\u5730\u4f20\u3002\u8ba4\u4e0d\u51fa\u7684\u5730\u5740\u4e0d\u7b97\u3002 */
    fun unencryptedRemote(url: String): Boolean {
        val u = url.trim().toHttpUrlOrNull() ?: return false
        return !u.isHttps && !isLocal(u.host)
    }

    private val PROXY_SUFFIXES = listOf(".lan", ".home.arpa", ".internal")

    /**
     * \u6d4f\u89c8\u5668\u7684\u76f4\u8fde\u89c4\u5219([bypassesProxy] \u7684\u540c\u4e00\u5957,\u5199\u6210\u6d4f\u89c8\u5668\u5185\u6838\u8ba4\u7684\u683c\u5f0f);\u672c\u673a\u5730\u5740\u5185\u6838\u672c\u6765\u5c31\u76f4\u8fde,
     * \u4e0d\u5e26\u70b9\u7684\u4e3b\u673a\u540d\u53e6\u7531\u300c\u7b80\u5355\u4e3b\u673a\u540d\u76f4\u8fde\u300d\u7ba1\u3002
     */
    val BYPASS_RULES: List<String> = listOf(
        "localhost", "*.localhost", "*.local", "*.lan", "*.home.arpa", "*.internal",
        "127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16", "100.64.0.0/10",
        "fc00::/7", "fe80::/10",
    )

    /** \u7ed9\u547d\u4ee4\u884c\u5de5\u5177\u7684 no_proxy:\u9017\u53f7\u5206\u9694\u7684\u4e3b\u673a\u3001\u540e\u7f00\u548c\u7f51\u6bb5(\u4e0d\u8ba4\u7f51\u6bb5\u7684\u5de5\u5177\u4e5f\u81f3\u5c11\u8ba4\u5f97\u524d\u4e09\u4e2a)\u3002 */
    const val NO_PROXY = "localhost,127.0.0.1,::1,127.0.0.0/8,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,169.254.0.0/16,100.64.0.0/10," +
        "fc00::/7,fe80::/10,.localhost,.local,.lan,.home.arpa,.internal"

    private fun normalize(host: String) = host.trim().trimStart('[').trimEnd(']').trimEnd('.').lowercase()

    /** \u70b9\u5206\u56db\u6bb5\u7684 IPv4 \u7684\u524d\u4e24\u6bb5;\u4e0d\u662f IPv4 \u4e3a null\u3002 */
    private fun ipv4(h: String): Pair<Int, Int>? {
        val parts = h.split('.')
        if (parts.size != 4) return null
        val n = parts.map { p -> p.toIntOrNull()?.takeIf { p.isNotEmpty() && p.all(Char::isDigit) && it in 0..255 } ?: return null }
        return n[0] to n[1]
    }
}
