package com.orbit.assistant.core.remote

import com.orbit.assistant.core.mcp.McpRpc
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.security.MessageDigest

/**
 * \u7535\u8111\u8fde\u63a5\u7684\u95e8\u53e3:\u6bcf\u4e2a\u8bf7\u6c42\u5148\u8fc7\u8fd9\u91cc,\u8fc7\u4e86\u624d\u4ea4\u7ed9\u534f\u8bae\u5c42\u3002\u987a\u5e8f\u56fa\u5b9a:
 * \u6d4f\u89c8\u5668\u6765\u7684(\u5e26 Origin)\u4e00\u5f8b 403;\u540c\u4e00\u5730\u5740\u8ba4\u8bc1\u5931\u8d25\u592a\u591a\u6b21\u5148 429;\u8bbf\u95ee\u4ee4\u724c\u4e0d\u5bf9 401\u3002\u8def\u7531\u548c\u9519\u8bef\u5e8f\u5217\u5316\u4ea4\u7ed9\u5165\u53e3\u9002\u914d\u5668\u3002
 * \u4ee4\u724c\u6309\u5e38\u91cf\u65f6\u95f4\u6bd4\u8f83;\u5931\u8d25\u6b21\u6570\u6309\u8bf7\u6c42\u7684\u6765\u6e90([HttpRequest.source])\u8bb0,[clock] \u53ef\u6362,\u6d4b\u8bd5\u91cc\u62e8\u65f6\u95f4\u3002
 * \u51b7\u5374\u671f\u95f4\u6b63\u786e\u4ee4\u724c\u4e5f\u4e0d\u653e\u884c:\u653e\u884c\u5c31\u7b49\u4e8e\u544a\u8bc9\u731c\u7684\u4eba\u300c\u8fd9\u56de\u731c\u5bf9\u4e86\u300d,\u51b7\u5374\u5c31\u6321\u4e0d\u4f4f\u731c\u4ee4\u724c\u3002
 * \u7ecf\u7f51\u5173\u8f6c\u53d1\u7684\u8bf7\u6c42\u6309\u7f51\u5173\u770b\u5230\u7684\u8c03\u7528\u65b9\u5206\u5f00\u8bb0,\u4e00\u4e2a\u533f\u540d\u8c03\u7528\u65b9\u731c\u9519\u53ea\u51b7\u5374\u5b83\u81ea\u5df1\u3002
 * [token] \u4ece\u54ea\u91cc\u6765\u7684\u8fde\u63a5\u90fd\u8ba4;[loopbackToken](\u7ecf USB \u7684\u7535\u8111\u8fde\u63a5\u7528\u7684\u90a3\u4e2a)\u53ea\u8ba4\u672c\u673a\u56de\u73af\u6765\u7684\u8fde\u63a5\u3002
 */
class RemoteAccess(
    private val token: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxFailures: Int = 5,
    private val windowMs: Long = 60_000,
    private val lockMs: Long = 60_000,
    private val loopbackToken: () -> String? = { null },
) {
    sealed interface Verdict {
        data class Pass(val owner: String) : Verdict
        data class Reject(val status: Int, val message: String, val headers: Map<String, String> = emptyMap()) : Verdict
    }

    private class Failures(var count: Int, var since: Long, var lockedUntil: Long)
    private val failures = HashMap<String, Failures>()

    fun check(req: HttpRequest): Verdict {
        // \u6d4f\u89c8\u5668\u7684\u8bf7\u6c42\u603b\u5e26 Origin;\u7535\u8111\u4e0a\u7684 MCP \u5ba2\u6237\u7aef\u4e0d\u5e26\u3002\u7f51\u9875\u4e0d\u8be5\u80fd\u78b0\u5230\u8fd9\u4e2a\u7aef\u53e3(\u9632 DNS \u91cd\u7ed1\u5b9a)
        if (req.header("origin") != null) return Verdict.Reject(403, "Browser requests are not allowed")
        val who = req.source
        val now = clock()
        synchronized(failures) {
            val f = failures[who]
            if (f != null && f.lockedUntil > now) {
                val wait = ((f.lockedUntil - now + 999) / 1000).coerceAtLeast(1)
                return Verdict.Reject(429, "Too many failed attempts", mapOf("Retry-After" to wait.toString()))
            }
        }
        val given = presented(req)
        val loopback = if (req.remote.isLoopbackAddress) loopbackToken() else null
        // \u4e24\u4e2a\u90fd\u6bd4,\u4e0d\u56e0\u5bf9\u4e0a\u4e86\u7b2c\u4e00\u4e2a\u5c31\u5c11\u6bd4\u4e00\u6b21\u3002
        val networkMatch = given != null && matches(given, token())
        val usbMatch = given != null && matches(given, loopback)
        if (given == null || !(networkMatch || usbMatch)) {
            fail(who, now)
            return Verdict.Reject(401, "Missing or wrong access token", mapOf("WWW-Authenticate" to "Bearer"))
        }
        synchronized(failures) { failures.remove(who) }

        return Verdict.Pass(if (networkMatch) RemoteOwnership.of(given) else RemoteOwnership.USB)
    }

    /** \u672c\u5730\u76d1\u542c\u4e0e\u8fdc\u7a0b\u8f6c\u53d1\u5171\u7528\u9274\u6743\u548c\u534f\u8bae\u9519\u8bef;\u53ea\u6709\u901a\u8fc7\u540e\u624d\u8fdb\u5165\u4efb\u52a1\u5c42\u3002 */
    fun handle(req: HttpRequest, next: (HttpRequest) -> HttpResponse): HttpResponse = when (val verdict = check(req)) {
        is Verdict.Reject -> if (req.path == McpRpc.PATH)
            McpRpc.transportError(verdict.status, verdict.message, verdict.headers)
        else RemoteTaskApi.error(verdict.status, "access_denied", verdict.message, verdict.headers)
        is Verdict.Pass -> next(req.ownedBy(verdict.owner))
    }

    private fun presented(req: HttpRequest) = req.header("authorization")?.let { h ->
        if (h.length > 7 && h.substring(0, 7).equals("Bearer ", ignoreCase = true)) h.substring(7).trim() else null
    }

    private fun matches(given: String, expected: String?) = !expected.isNullOrEmpty() && same(given, expected)

    private fun fail(who: String, now: Long) = synchronized(failures) {
        val f = failures.getOrPut(who) { Failures(0, now, 0) }
        if (now - f.since > windowMs) { f.count = 0; f.since = now }
        f.count++
        if (f.count >= maxFailures) { f.lockedUntil = now + lockMs; f.count = 0; f.since = now }
        // \u5730\u5740\u591a\u4e86\u53ea\u7559\u6700\u8fd1\u7684,\u4e0d\u8ba9\u8868\u65e0\u9650\u957f
        if (failures.size > 256) failures.entries.minByOrNull { it.value.since }?.let { failures.remove(it.key) }
    }

    companion object {
        /** \u5e38\u91cf\u65f6\u95f4\u6bd4\u8f83:\u5148\u5404\u81ea\u6458\u8981\u6210\u7b49\u957f,\u518d\u9010\u5b57\u8282\u6bd4,\u8017\u65f6\u4e0d\u968f\u524d\u9762\u5bf9\u4e0a\u4e86\u51e0\u4e2a\u5b57\u7b26\u53d8\u3002 */
        fun same(a: String, b: String): Boolean {
            val d = MessageDigest.getInstance("SHA-256")
            val x = d.digest(a.toByteArray(Charsets.UTF_8))
            val y = d.digest(b.toByteArray(Charsets.UTF_8))
            return MessageDigest.isEqual(x, y)
        }

        /**
         * \u6536\u4e0d\u6536\u8fd9\u4e2a\u5730\u5740\u7684\u8fde\u63a5:\u672c\u673a\u56de\u73af\u3001\u5c40\u57df\u7f51\u79c1\u6709\u6bb5(10/8\u3001172.16/12\u3001192.168/16)\u3001
         * \u79c1\u6709\u7ec4\u7f51\u5e38\u7528\u7684\u8fd0\u8425\u5546\u7ea7 NAT \u6bb5(100.64/10)\u3001IPv4 \u94fe\u8def\u672c\u5730,\u4ee5\u53ca IPv6 \u7684\u552f\u4e00\u672c\u5730(fc00::/7)\u548c\u94fe\u8def\u672c\u5730(fe80::/10)\u3002
         * \u516c\u7f51\u5730\u5740(\u6bd4\u5982\u8d70\u79fb\u52a8\u6570\u636e\u65f6)\u4e00\u5f8b\u4e0d\u6536\u3002
         */
        fun privateAddress(a: InetAddress): Boolean {
            val v4 = when (a) {
                is Inet4Address -> a.address
                is Inet6Address -> a.address.let { b ->
                    // IPv4 \u6620\u5c04\u6210 IPv6 \u7684\u5199\u6cd5(::ffff:a.b.c.d)\u6309 IPv4 \u770b
                    if ((0 until 10).all { b[it] == 0.toByte() } && b[10] == 0xff.toByte() && b[11] == 0xff.toByte()) b.copyOfRange(12, 16) else null
                }
                else -> null
            }
            if (v4 != null) {
                val o0 = v4[0].toInt() and 0xff
                val o1 = v4[1].toInt() and 0xff
                return o0 == 127 || o0 == 10 || (o0 == 172 && o1 in 16..31) || (o0 == 192 && o1 == 168) ||
                    (o0 == 100 && o1 in 64..127) || (o0 == 169 && o1 == 254)
            }
            if (a.isLoopbackAddress) return true
            val b0 = a.address[0].toInt() and 0xff
            val b1 = a.address[1].toInt() and 0xff
            return (b0 and 0xfe) == 0xfc || (b0 == 0xfe && (b1 and 0xc0) == 0x80)
        }
    }
}
