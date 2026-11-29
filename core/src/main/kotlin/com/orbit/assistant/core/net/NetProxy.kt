package com.orbit.assistant.core.net

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.net.Authenticator as JavaAuthenticator
import okhttp3.Authenticator as OkAuthenticator

/** \u8d70\u7f51\u7edc\u4ee3\u7406\u65f6\u51fa\u7684\u9519,\u548c\u670d\u52a1\u5546\u90a3\u8fb9\u7684\u9519\u5206\u5f00\u8bf4\u3002 */
enum class ProxyFailure {
    /** \u8fde\u4e0d\u4e0a\u4ee3\u7406,\u6216\u4ee3\u7406\u6ca1\u6709\u8f6c\u53d1\u8fd9\u4e2a\u8bf7\u6c42\u3002 */
    Unreachable,
    /** \u4ee3\u7406\u8981\u8d26\u53f7\u5bc6\u7801,\u7ed9\u7684\u4e0d\u5bf9(\u6216\u6ca1\u7ed9)\u3002 */
    AuthFailed,
}

/**
 * Orbit \u81ea\u5df1\u7684\u7f51\u7edc\u8fde\u63a5(\u8c03\u6a21\u578b\u3001\u5217\u6a21\u578b\u3001\u8d26\u53f7\u767b\u5f55\u6362\u4ee4\u724c\u3001\u4e0b\u66f4\u65b0\u3001\u5185\u7f6e\u6d4f\u89c8\u5668\u4e0b\u8f7d)\u7528\u7684\u7f51\u7edc\u4ee3\u7406\u3002
 * [source] \u6bcf\u6b21\u7ed9\u51fa\u6b64\u523b\u5b58\u7740\u7684\u4ee3\u7406\u5730\u5740(\u7a7a\u4e32\u4e0d\u7528);\u6309\u539f\u6587\u7f13\u5b58\u89e3\u6790\u7ed3\u679c,\u6539\u4e86\u8bbe\u7f6e\u540e\u8c03 [changed]\u3002
 *
 * - \u7ecf [client] \u5efa\u7684 OkHttp \u5ba2\u6237\u7aef\u6bcf\u4e2a\u8bf7\u6c42\u90fd\u95ee [selector]:\u672c\u673a\u3001\u5c40\u57df\u7f51\u5730\u5740([LocalHosts.bypassesProxy])\u76f4\u8fde,\u522b\u7684\u8d70\u4ee3\u7406;
 *   \u6ca1\u8bbe\u4ee3\u7406\u6216\u4ee3\u7406\u4e0d\u9002\u7528([ProxyAddress.forApp] \u4e3a\u5047)\u65f6\u76f4\u8fde\u3002\u6d41\u5f0f\u56de\u590d\u7167\u65e7\u9010\u6bb5\u8bfb,\u4e0d\u7ecf\u8fc7\u7f13\u51b2\u3002
 * - HTTP \u4ee3\u7406\u7684\u8d26\u53f7\u5bc6\u7801\u5728\u4ee3\u7406\u8981\u6c42\u65f6(\u4ee5\u53ca\u5efa\u96a7\u9053\u524d)\u5e26\u4e0a `Proxy-Authorization`;\u540c\u4e00\u8bf7\u6c42\u5e26\u8fc7\u8fd8\u88ab\u62d2\u5c31\u4e0d\u518d\u91cd\u8bd5\u3002
 * - SOCKS \u4ee3\u7406\u7684\u8d26\u53f7\u5bc6\u7801\u53ea\u80fd\u7ecf\u5168\u8fdb\u7a0b\u4e00\u4e2a\u7684 [java.net.Authenticator] \u7ed9:[installSocksAuth] \u88c5\u4e0a\u7684\u90a3\u4e2a
 *   \u53ea\u56de\u7b54\u53d1\u7ed9\u5f53\u524d SOCKS \u4ee3\u7406(\u4e3b\u673a\u3001\u7aef\u53e3\u90fd\u5bf9\u4e0a)\u7684\u8be2\u95ee,\u522b\u7684\u4e00\u5f8b\u4e0d\u7b54\u3002
 */
class NetProxy(private val source: () -> String) {
    private class Parsed(val raw: String, val address: ProxyAddress?)

    @Volatile private var parsed: Parsed? = null
    private val pools = CopyOnWriteArrayList<WeakReference<okhttp3.ConnectionPool>>()

    /** \u6b64\u523b Orbit \u81ea\u5df1\u7684\u8fde\u63a5\u8981\u8d70\u7684\u4ee3\u7406;\u6ca1\u8bbe\u3001\u5199\u6cd5\u4e0d\u5bf9\u6216\u4e0d\u9002\u7528\u65f6\u4e3a null\u3002 */
    fun current(): ProxyAddress? {
        val raw = runCatching(source).getOrDefault("")
        parsed?.takeIf { it.raw == raw }?.let { return it.address }
        val address = ProxyAddress.parse(raw)?.takeIf { it.forApp }
        parsed = Parsed(raw, address)
        return address
    }

    /** \u8fde\u8fd9\u4e2a\u4e3b\u673a\u8981\u8d70\u7684\u4ee3\u7406;\u672c\u673a\u3001\u5c40\u57df\u7f51\u5730\u5740\u76f4\u8fde(\u4e3a null)\u3002 */
    fun proxyFor(host: String): ProxyAddress? = current()?.takeUnless { LocalHosts.bypassesProxy(host) }

    val selector: ProxySelector = Selector()

    val authenticator: OkAuthenticator = OkAuthenticator { route, response -> authenticate(route, response) }

    private fun authenticate(route: Route?, response: Response): Request? {
        // \u5e26\u8fc7\u8d26\u53f7\u5bc6\u7801\u8fd8\u88ab\u62d2:\u4e0d\u518d\u91cd\u8bd5,\u4ea4\u7ed9\u8c03\u7528\u65b9\u62a5\u300c\u4ee3\u7406\u7684\u8d26\u53f7\u6216\u5bc6\u7801\u4e0d\u5bf9\u300d
        if (response.request.header(PROXY_AUTHORIZATION) != null) return null
        val proxy = current() ?: return null
        if (proxy.socks || !proxy.hasCredentials) return null
        if (route != null && route.proxy.type() != Proxy.Type.HTTP) return null
        return response.request.newBuilder().header(PROXY_AUTHORIZATION, Credentials.basic(proxy.user, proxy.password)).build()
    }

    /** \u6309 [builder] \u5efa\u4e00\u4e2a\u8d70\u8fd9\u91cc\u4ee3\u7406\u8bbe\u7f6e\u7684\u5ba2\u6237\u7aef;\u5b83\u7684\u8fde\u63a5\u6c60\u4f1a\u5728\u8bbe\u7f6e\u6539\u4e86\u65f6\u6e05\u6389\u7a7a\u95f2\u8fde\u63a5\u3002 */
    fun client(builder: OkHttpClient.Builder = OkHttpClient.Builder()): OkHttpClient =
        builder.proxySelector(selector).proxyAuthenticator(authenticator).build().also { pools += WeakReference(it.connectionPool) }

    /** \u8bbe\u7f6e\u6539\u4e86:\u91cd\u65b0\u89e3\u6790,\u7a7a\u95f2\u7684\u8fde\u63a5\u5168\u90e8\u65ad\u5f00,\u4e0b\u4e00\u4e2a\u8bf7\u6c42\u6309\u65b0\u7684\u8bbe\u7f6e\u8fde(\u6b63\u5728\u8fdb\u884c\u7684\u8bf7\u6c42\u7167\u65e7\u8d70\u5b8c)\u3002 */
    fun changed() {
        parsed = null
        pools.removeAll { it.get() == null }
        pools.forEach { it.get()?.evictAll() }
    }

    /** SOCKS \u4ee3\u7406\u7684\u8d26\u53f7\u5bc6\u7801:\u53ea\u56de\u7b54\u53d1\u7ed9\u5f53\u524d SOCKS \u4ee3\u7406\u7684\u8be2\u95ee\u3002 */
    val socksAuthenticator: JavaAuthenticator = object : JavaAuthenticator() {
        override fun getPasswordAuthentication(): PasswordAuthentication? =
            socksCredentials(requestingProtocol, requestingHost, requestingPort)
    }

    internal fun socksCredentials(protocol: String?, host: String?, port: Int): PasswordAuthentication? {
        val proxy = current() ?: return null
        if (!proxy.socks || !proxy.hasCredentials) return null
        if (protocol?.startsWith("SOCKS", ignoreCase = true) != true) return null
        if (host == null || !host.removeSurrounding("[", "]").equals(proxy.host, ignoreCase = true) || port != proxy.port) return null
        return PasswordAuthentication(proxy.user, proxy.password.toCharArray())
    }

    /** \u88c5\u4e0a [socksAuthenticator](\u5168\u8fdb\u7a0b\u4e00\u4e2a);App \u542f\u52a8\u65f6\u8c03\u4e00\u6b21\u3002 */
    fun installSocksAuth() = JavaAuthenticator.setDefault(socksAuthenticator)

    private inner class Selector : ProxySelector() {
        val owner: NetProxy get() = this@NetProxy

        override fun select(uri: URI?): List<Proxy> {
            val host = uri?.host ?: return listOf(Proxy.NO_PROXY)
            return listOf(proxyFor(host)?.javaProxy() ?: Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
    }

    companion object {
        private const val PROXY_AUTHORIZATION = "Proxy-Authorization"

        /** \u4ea7\u54c1\u91cc\u7684\u90a3\u4e00\u4efd:App \u542f\u52a8\u65f6\u628a [sharedSource] \u63a5\u5230\u5b58\u7740\u7684\u8bbe\u7f6e\u4e0a\u3002 */
        @Volatile var sharedSource: () -> String = { "" }
        val shared: NetProxy = NetProxy { sharedSource() }

        /** \u7ecf [client] \u5efa\u7684\u5ba2\u6237\u7aef\u5bf9\u5e94\u7684\u90a3\u4e00\u4efd;\u522b\u7684\u5ba2\u6237\u7aef\u4e3a null\u3002 */
        fun of(http: OkHttpClient): NetProxy? = (http.proxySelector as? Selector)?.owner

        /** \u8fd9\u6b21\u5931\u8d25\u662f\u4e0d\u662f\u4ee3\u7406\u7684\u95ee\u9898:[http] \u8fde [url] \u65f6\u8d70\u4e86\u4ee3\u7406,\u4e14\u9519\u5728\u8fde\u4ee3\u7406\u3001\u8fc7\u4ee3\u7406\u90a3\u4e00\u6bb5\u3002 */
        fun failure(http: OkHttpClient, url: HttpUrl, e: IOException): ProxyFailure? {
            of(http)?.proxyFor(url.host) ?: return null
            return classify(e)
        }

        /**
         * \u8d70\u4ee3\u7406\u65f6\u7f51\u7edc\u9519\u8bef\u7684\u5f52\u7c7b:\u4ee3\u7406\u62d2\u4e86\u8d26\u53f7\u5bc6\u7801\u7b97 [ProxyFailure.AuthFailed];\u8fde\u4e0d\u4e0a\u4ee3\u7406(\u62d2\u7edd\u8fde\u63a5\u3001\u627e\u4e0d\u5230\u4e3b\u673a\u3001\u8fde\u63a5\u8d85\u65f6)\u3001
         * \u4ee3\u7406\u5efa\u96a7\u9053\u5931\u8d25\u3001SOCKS \u63e1\u624b\u51fa\u9519\u7b97 [ProxyFailure.Unreachable];\u8bfb\u56de\u590d\u65f6\u65ad\u4e86\u4e4b\u7c7b\u7684\u4e0d\u7b97\u4ee3\u7406\u7684\u95ee\u9898(\u4e3a null)\u3002
         */
        fun classify(e: IOException): ProxyFailure? {
            val chain = generateSequence(e as Throwable) { it.cause }.take(6).toList()
            val messages = chain.map { it.message.orEmpty() }
            if (messages.any { it.contains("authenticate with proxy", true) || (it.contains("SOCKS", true) && it.contains("auth", true)) }) {
                return ProxyFailure.AuthFailed
            }
            if (messages.any { it.contains("for CONNECT", true) || it.contains("SOCKS", true) }) return ProxyFailure.Unreachable
            val connecting = chain.any {
                it is ConnectException || it is NoRouteToHostException || it is UnknownHostException ||
                    (it is SocketTimeoutException && it.message.orEmpty().contains("connect", true))
            }
            return if (connecting) ProxyFailure.Unreachable else null
        }
    }
}
