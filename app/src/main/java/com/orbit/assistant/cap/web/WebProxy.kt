package com.orbit.assistant.cap.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.orbit.assistant.core.net.LocalHosts
import com.orbit.assistant.core.net.NetProxy
import com.orbit.assistant.core.net.ProxyAddress

/**
 * \u5185\u7f6e\u6d4f\u89c8\u5668(\u672c\u8fdb\u7a0b\u6240\u6709 WebView)\u7684\u7f51\u7edc\u4ee3\u7406,\u8ddf\u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406 \u8d70\u540c\u4e00\u4e2a\u5730\u5740\u3002
 * \u5b89\u5353\u7684 WebView \u53ea\u6709\u652f\u6301\u300c\u4ee3\u7406\u8986\u76d6\u300d(androidx.webkit \u7684 [ProxyController])\u65f6\u624d\u80fd\u5355\u72ec\u7ed9 App \u8bbe\u4ee3\u7406;
 * \u4e0d\u652f\u6301\u7684\u3001\u6216\u4ee3\u7406\u662f\u5e26\u8d26\u53f7\u5bc6\u7801\u7684 SOCKS(\u6d4f\u89c8\u5668\u5185\u6838\u4e0d\u652f\u6301 SOCKS \u8ba4\u8bc1)\u65f6,\u6d4f\u89c8\u5668\u76f4\u8fde,\u8bbe\u7f6e\u9875\u5199\u660e\u3002
 * \u672c\u673a\u3001\u5c40\u57df\u7f51\u5730\u5740\u7167\u65e7\u76f4\u8fde;HTTP \u4ee3\u7406\u8981\u8d26\u53f7\u5bc6\u7801\u65f6\u7531 [credentialsFor] \u56de\u7b54(\u89c1 `WebTab`)\u3002
 */
object WebProxy {
    /** \u6d4f\u89c8\u5668\u8fd9\u8fb9\u6b64\u523b\u7684\u60c5\u51b5\u3002 */
    enum class Mode {
        /** \u6ca1\u8bbe\u4ee3\u7406(\u6216\u4ee3\u7406\u53ea\u7ed9\u5bb9\u5668\u7528):\u76f4\u8fde\u3002 */
        Off,
        /** \u6d4f\u89c8\u5668\u8d70\u4ee3\u7406\u3002 */
        Applied,
        /** \u8fd9\u53f0\u624b\u673a\u7684 WebView \u4e0d\u652f\u6301\u5355\u72ec\u8bbe\u4ee3\u7406:\u76f4\u8fde\u3002 */
        Unsupported,
        /** \u5e26\u8d26\u53f7\u5bc6\u7801\u7684 SOCKS \u4ee3\u7406\u6d4f\u89c8\u5668\u7528\u4e0d\u4e86:\u76f4\u8fde\u3002 */
        SocksWithCredentials,
    }

    private const val TAG = "OrbitWebProxy"
    @Volatile private var overridden = false

    /** \u6309\u6b64\u523b\u7684\u8bbe\u7f6e\u51b3\u5b9a\u6d4f\u89c8\u5668\u600e\u4e48\u8fde(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002 */
    fun mode(address: ProxyAddress?, supported: Boolean): Mode = when {
        address == null -> Mode.Off
        !supported -> Mode.Unsupported
        address.socks && address.hasCredentials -> Mode.SocksWithCredentials
        else -> Mode.Applied
    }

    /** \u6d4f\u89c8\u5668\u5185\u6838\u8ba4\u7684\u4ee3\u7406\u89c4\u5219\u5199\u6cd5\u3002SOCKS \u6709\u7684\u5185\u6838\u53ea\u8ba4 `socks://`,\u5148\u8bd5 `socks5://`\u3002 */
    fun rules(address: ProxyAddress): List<String> {
        val host = if (address.host.contains(':')) "[${address.host}]" else address.host
        return if (address.socks) listOf("socks5://$host:${address.port}", "socks://$host:${address.port}")
        else listOf("http://$host:${address.port}")
    }

    /** WebView \u652f\u4e0d\u652f\u6301\u5355\u72ec\u8bbe\u4ee3\u7406;\u67e5\u8be2\u672c\u8eab\u4f1a\u52a0\u8f7d WebView,\u653e\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03\u3002 */
    fun supported(): Boolean = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }.getOrDefault(false)

    /** \u6b64\u523b\u6d4f\u89c8\u5668\u8fd9\u8fb9\u7684\u60c5\u51b5(\u4f1a\u52a0\u8f7d WebView,\u653e\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03)\u3002 */
    fun mode(): Mode = NetProxy.shared.current().let { mode(it, it != null && supported()) }

    /**
     * \u6309\u6b64\u523b\u7684\u8bbe\u7f6e\u7ed9\u672c\u8fdb\u7a0b\u7684 WebView \u8bbe\u4e0a(\u6216\u64a4\u6389)\u4ee3\u7406\u3002\u6ca1\u8bbe\u4ee3\u7406\u3001\u4e5f\u6ca1\u8bbe\u8fc7\u65f6\u4ec0\u4e48\u90fd\u4e0d\u505a(\u4e0d\u4e3a\u6b64\u52a0\u8f7d WebView)\u3002
     * \u5728\u4e3b\u7ebf\u7a0b\u4e0a\u505a;\u53ef\u4ee5\u4ece\u4efb\u4f55\u7ebf\u7a0b\u8c03\u3002
     */
    fun apply(context: Context) {
        val address = NetProxy.shared.current()
        if (address == null && !overridden) return
        Handler(Looper.getMainLooper()).post {
            runCatching { applyNow(address) }.onFailure { Log.w(TAG, "proxy override failed: ${it.javaClass.simpleName}") }
        }
    }

    private fun applyNow(address: ProxyAddress?) {
        if (!supported()) return
        val controller = ProxyController.getInstance()
        if (mode(address, true) != Mode.Applied || address == null) {
            if (overridden) controller.clearProxyOverride({ it.run() }, {})
            overridden = false
            return
        }
        for (rule in rules(address)) {
            val config = ProxyConfig.Builder().addProxyRule(rule).bypassSimpleHostnames().apply {
                LocalHosts.BYPASS_RULES.forEach { addBypassRule(it) }
            }.build()
            val ok = runCatching { controller.setProxyOverride(config, { it.run() }, {}) }.isSuccess
            if (ok) {
                overridden = true
                return
            }
        }
    }

    /** \u6d4f\u89c8\u5668\u95ee\u8d26\u53f7\u5bc6\u7801\u65f6:\u95ee\u7684\u662f\u5f53\u524d HTTP \u4ee3\u7406\u624d\u56de\u7b54,\u522b\u7684\u4e3b\u673a(\u7f51\u7ad9\u81ea\u5df1\u7684\u767b\u5f55\u6846)\u4e0d\u7b54\u3002 */
    fun credentialsFor(host: String?): Pair<String, String>? {
        val p = NetProxy.shared.current() ?: return null
        if (p.socks || !p.hasCredentials || host == null) return null
        if (!host.removeSurrounding("[", "]").equals(p.host, ignoreCase = true)) return null
        return p.user to p.password
    }
}

/** \u6bcf\u4e2a\u6807\u7b7e\u7684\u4e3b\u6587\u6863\u6700\u591a\u66ff\u4ee3\u7406\u7b54\u4e09\u6b21;\u4e0b\u4e00\u6b21\u5bfc\u822a\u91cd\u65b0\u8ba1\u6570,\u6539\u5bf9\u8bbe\u7f6e\u540e\u4e0d\u5fc5\u5173\u6389\u6807\u7b7e\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u4f7f\u7528\u3002 */
internal class WebProxyAuth {
    private var answers = 0

    fun onPageStarted() { answers = 0 }

    fun credentialsFor(host: String?): Pair<String, String>? {
        val credentials = WebProxy.credentialsFor(host) ?: return null
        if (answers >= 3) return null
        answers++
        return credentials
    }
}
