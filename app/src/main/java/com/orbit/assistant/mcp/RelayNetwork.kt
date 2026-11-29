package com.orbit.assistant.mcp

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network

/** \u53ea\u5728\u8fdc\u7a0b\u8bbf\u95ee\u5f00\u542f\u671f\u95f4\u89c2\u5bdf\u9ed8\u8ba4\u7f51\u7edc,\u4e0d\u521b\u5efa VPN\u3001\u4e0d\u7ed1\u5b9a\u6216\u6539\u53d8\u5176\u4ed6\u6a21\u5757\u7684\u7f51\u7edc\u3002 */
internal class RelayNetwork(context: Context, private val changed: () -> Unit) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    @Synchronized fun start() {
        if (callback != null) return
        val observer = object : ConnectivityManager.NetworkCallback() {
            private var initialized = false
            private var current: Network? = null
            override fun onAvailable(network: Network) {
                val different = initialized && current != network
                initialized = true; current = network
                if (different) changed()
            }
            override fun onLost(network: Network) { if (current == network) { current = null; changed() } }
        }
        runCatching { connectivity.registerDefaultNetworkCallback(observer); callback = observer }
    }

    @Synchronized fun stop() {
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        callback = null
    }
}
