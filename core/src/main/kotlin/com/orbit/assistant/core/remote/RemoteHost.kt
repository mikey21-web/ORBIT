package com.orbit.assistant.core.remote

import com.orbit.assistant.core.device.DeviceAccess
import java.net.InetAddress
import java.net.InetSocketAddress

/** \u8bbe\u7f6e\u9875\u4e0a\u663e\u793a\u7684\u4e00\u70b9\u70b9\u52a8\u9759:\u6700\u8fd1\u8fde\u8fc7\u7684\u5ba2\u6237\u7aef\u6709\u51e0\u4e2a\u3001\u6700\u540e\u4e00\u6b21\u8bf7\u6c42\u662f\u4ec0\u4e48\u65f6\u5019\u3002 */
data class RemoteActivity(val recentClients: Int = 0, val lastRequestAtMs: Long? = null)

/**
 * \u7535\u8111\u8fde\u63a5\u7684\u7ec4\u5408\u5165\u53e3:\u5171\u7528 HTTP \u76d1\u542c\u4e0e\u9274\u6743,\u666e\u901a\u4efb\u52a1 API \u548c MCP \u5e76\u5217\u63a5\u5165\u540c\u4e00\u4efd [RemoteTaskService]\u3002
 * \u53ea\u76d1\u542c [port];[allowAllInterfaces] \u4e3a false \u65f6\u53ea\u7ed1\u672c\u673a\u56de\u73af 127.0.0.1(\u7ecf USB \u7684\u7535\u8111\u8fde\u63a5\u3001\u6d4b\u8bd5),\u4e3a true \u65f6\u7ed1\u6240\u6709\u7f51\u5361,
 * \u4f46\u53ea\u6536\u4e24\u7aef\u90fd\u662f\u79c1\u6709\u5730\u5740\u7684\u8fde\u63a5(\u5c40\u57df\u7f51\u3001\u79c1\u6709\u7ec4\u7f51),\u516c\u7f51\u6765\u7684\u5f53\u573a\u65ad\u5f00\u3002
 * [token] \u54ea\u91cc\u6765\u7684\u8fde\u63a5\u90fd\u8ba4;[loopbackToken] \u53ea\u8ba4\u672c\u673a\u56de\u73af\u6765\u7684(\u7535\u8111\u7ecf `adb forward` \u8fdb\u6765\u5c31\u662f\u56de\u73af)\u3002
 */
class RemoteHost(
    tasks: RemoteTasks,
    private val token: () -> String?,
    private val port: Int,
    private val allowAllInterfaces: Boolean,
    serverVersion: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onError: (Throwable) -> Unit = {},
    loopbackToken: () -> String? = { null },
    device: DeviceAccess? = null,
    history: RemoteHistory? = null,
    records: RunExportSource? = null,
    private val endpoints: RemoteEndpoints = RemoteEndpoints(tasks, serverVersion, clock, device, history, records),
) {
    private val access = RemoteAccess(token, clock, loopbackToken = loopbackToken)
    val activity get() = endpoints.activity
    private var server: MiniHttpServer? = null

    val boundPort: Int get() = server?.port ?: -1

    fun handle(req: HttpRequest): HttpResponse = access.handle(req, endpoints::handle)

    /** \u5f00\u59cb\u76d1\u542c;\u7aef\u53e3\u88ab\u5360\u7b49\u7ed1\u5b9a\u5931\u8d25\u65f6\u629b\u51fa\u5f02\u5e38\u3002 */
    fun start() {
        val s = MiniHttpServer(bindAddress(allowAllInterfaces, port), ::handle, accept = { local, remote ->
            RemoteAccess.privateAddress(local) && RemoteAccess.privateAddress(remote)
        }, onError = onError)
        s.start()
        server = s
    }

    fun stop() {
        server?.stop()
        server = null
    }

    companion object {
        const val RECENT_MS = 10 * 60_000L

        /**
         * \u76d1\u542c\u7684\u5730\u5740:\u6240\u6709\u7f51\u5361,\u6216\u53ea\u6709 IPv4 \u56de\u73af 127.0.0.1\u3002\u56de\u73af\u5199\u6b7b\u6210 IPv4:\u5b89\u5353\u4e0a `InetAddress.getLoopbackAddress()` \u53ef\u80fd\u7ed9 ::1,
         * \u800c `adb forward` \u8fde\u7684\u662f 127.0.0.1\u3002
         */
        fun bindAddress(allowAllInterfaces: Boolean, port: Int): InetSocketAddress =
            if (allowAllInterfaces) InetSocketAddress(port) else InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), port)
    }
}
