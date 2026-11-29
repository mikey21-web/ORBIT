package com.orbit.assistant.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.orbit.assistant.ui.components.DetailNote
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.cap.web.WebProxy
import com.orbit.assistant.core.net.ProxyAddress
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.NetProxyStore
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/**
 * \u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406 \u7684\u6587\u6848(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002\u5730\u5740\u53ea\u5199\u534f\u8bae\u3001\u4e3b\u673a\u3001\u7aef\u53e3,\u4e0d\u5e26\u8d26\u53f7\u5bc6\u7801(\u8fd9\u4e00\u884c\u968f\u65f6\u770b\u5f97\u5230)\u3002
 * \u53ea\u5728\u8bbe\u7f6e\u9996\u9875\u8fd9\u4e00\u5904\u6539;\u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883\u9875\u90a3\u4e00\u884c\u53ea\u662f\u5f15\u8fc7\u6765\u770b\u3002
 */
object NetProxyCopy {
    val TITLE: String get() = tr(R.string.net_proxy)
    val SUMMARY: String get() = tr(R.string.net_proxy_summary)
    val HINT: String get() = tr(R.string.net_proxy_hint)
    val INVALID: String get() = tr(R.string.net_proxy_invalid)

    /** \u8bbe\u7f6e\u9996\u9875\u90a3\u4e00\u884c\u53f3\u8fb9:\u6ca1\u8bbe\u5199\u300c\u672a\u8bbe\u7f6e\u300d,\u8bbe\u4e86\u5199\u5730\u5740\u3002 */
    fun value(proxy: String): String = NetProxyStore.display(proxy).ifEmpty { tr(R.string.settings_not_set) }

    /**
     * \u90a3\u4e00\u884c\u4e0b\u9762\u7684\u8bf4\u660e:\u5e73\u65f6\u8bf4\u5b83\u7ba1\u54ea\u4e9b\u8fde\u63a5;\u53ea\u7ed9\u5bb9\u5668\u7528\u7684\u5199\u6cd5\u3001\u6d4f\u89c8\u5668\u7528\u4e0d\u4e0a\u65f6\u7167\u5b9e\u8bf4\u3002
     * [browser] \u4e3a\u7a7a\u8868\u793a\u8fd8\u6ca1\u67e5\u51fa\u6d4f\u89c8\u5668\u8fd9\u8fb9\u7684\u60c5\u51b5\u3002
     */
    fun subtitle(proxy: String, browser: WebProxy.Mode?): String {
        val address = ProxyAddress.parse(proxy)
        return when {
            address != null && !address.forApp -> tr(R.string.net_proxy_container_only)
            browser == WebProxy.Mode.Unsupported -> tr(R.string.net_proxy_browser_unsupported)
            browser == WebProxy.Mode.SocksWithCredentials -> tr(R.string.net_proxy_browser_socks_auth)
            else -> tr(R.string.net_proxy_row_sub)
        }
    }
}

/** \u6539\u7f51\u7edc\u4ee3\u7406:\u4e00\u4e2a\u8f93\u5165\u6846,\u7a7a\u7740\u8868\u793a\u4e0d\u7528;\u5199\u5f97\u4e0d\u5bf9\u65f6\u5c31\u5730\u8bf4\u600e\u4e48\u5199,\u4e0d\u5b58\u3002 */
@Composable
fun NetProxyDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val ok = NetProxyStore.valid(text)
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(NetProxyCopy.TITLE) },
        text = {
            Column {
                DetailNote(NetProxyCopy.SUMMARY, NetProxyCopy.HINT, Modifier.padding(bottom = 4.dp))
                OrbitTextField(
                    text, { text = it }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("net-proxy-input"),
                    singleLine = true, isError = !ok, placeholder = { Text("http://127.0.0.1:7890") },
                )
                if (!ok) Text(NetProxyCopy.INVALID, Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = OrbitTheme.colors.bad)
            }
        },
        confirmButton = { TextButton({ onSave(text) }, enabled = ok) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
