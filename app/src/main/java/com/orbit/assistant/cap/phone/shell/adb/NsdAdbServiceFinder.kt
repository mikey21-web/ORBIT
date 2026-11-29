package com.orbit.assistant.cap.phone.shell.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.orbit.assistant.core.device.adb.AdbServiceFinder
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * \u7528\u7cfb\u7edf mDNS(NsdManager)\u627e\u672c\u673a adbd \u516c\u5e03\u7684\u7aef\u53e3\u3002\u53ea\u8ba4\u5730\u5740\u5c5e\u4e8e\u672c\u673a\u7f51\u5361\u7684\u7ed3\u679c,
 * \u540c\u4e00\u5c40\u57df\u7f51\u91cc\u522b\u7684\u624b\u673a\u4e5f\u4f1a\u516c\u5e03\u540c\u540d\u670d\u52a1\u3002\u62ff\u5230\u7aef\u53e3\u540e\u7531\u8c03\u7528\u65b9\u8fde 127.0.0.1\u3002
 * \u67e5\u5230\u7b2c\u4e00\u4e2a\u540e\u518d\u591a\u7b49 [SETTLE_MS] \u6536\u9f50\u540c\u65f6\u516c\u5e03\u7684\u51e0\u6761(\u65e7\u7684\u5931\u6548\u8bb0\u5f55\u548c\u65b0\u7684\u53ef\u80fd\u4e00\u8d77\u56de\u6765),\u9010\u4e2a\u89e3\u6790(\u65e7\u7248\u7cfb\u7edf\u4e00\u6b21\u53ea\u89e3\u6790\u4e00\u4e2a)\u3002
 */
class NsdAdbServiceFinder(context: Context) : AdbServiceFinder {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)

    override suspend fun findPorts(serviceType: String, timeoutMs: Long): List<Int> {
        val services = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) { services.trySend(info) }
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { services.close() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        val ports = LinkedHashSet<Int>()
        try {
            withTimeoutOrNull(timeoutMs) {
                var settleUntil = Long.MAX_VALUE
                while (System.currentTimeMillis() < settleUntil) {
                    val info = withTimeoutOrNull((settleUntil - System.currentTimeMillis()).coerceAtMost(timeoutMs)) {
                        services.receiveCatching().getOrNull()
                    } ?: break
                    resolve(info)?.let {
                        ports += it
                        if (settleUntil == Long.MAX_VALUE) settleUntil = System.currentTimeMillis() + SETTLE_MS
                    }
                }
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        return ports.toList()
    }

    /** \u89e3\u6790\u4e00\u6761\u670d\u52a1,\u662f\u672c\u673a\u7684\u5c31\u7ed9\u51fa\u7aef\u53e3;\u89e3\u6790\u5931\u8d25\u6216\u4e0d\u662f\u672c\u673a\u4e3a null\u3002 */
    private suspend fun resolve(info: NsdServiceInfo): Int? {
        val done = Channel<Int?>(1)
        @Suppress("DEPRECATION")
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) { done.trySend(null) }
            override fun onServiceResolved(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                done.trySend(info.port.takeIf { isLocal(info.host) })
            }
        })
        return withTimeoutOrNull(RESOLVE_MS) { done.receive() }
    }

    private fun isLocal(host: InetAddress?): Boolean {
        if (host == null) return false
        if (host.isLoopbackAddress) return true
        return runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence().any { nic -> nic.inetAddresses.asSequence().any { it == host } }
        }.getOrDefault(false)
    }

    private companion object {
        const val SETTLE_MS = 400L
        const val RESOLVE_MS = 1_500L
    }
}
