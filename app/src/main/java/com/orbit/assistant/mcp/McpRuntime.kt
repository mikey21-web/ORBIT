package com.orbit.assistant.mcp

import com.orbit.assistant.core.mcp.McpRpc
import android.content.Context
import android.content.Intent
import android.util.Log
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.core.remote.RemoteAccess
import com.orbit.assistant.core.remote.RemoteActivity
import com.orbit.assistant.core.remote.RemoteHost
import com.orbit.assistant.core.remote.RemoteEndpoints
import com.orbit.assistant.core.remote.RelayClient
import com.orbit.assistant.core.remote.RelayGateway
import com.orbit.assistant.settings.RelaySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.orbit.assistant.core.mcp.McpUsb
import com.orbit.assistant.core.device.shell.HelperHandoff
import com.orbit.assistant.device.AndroidDeviceAccess
import com.orbit.assistant.core.remote.RemoteTasks
import com.orbit.assistant.core.remote.RunExportSource
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.task.RemoteRunExport
import com.orbit.assistant.task.RemoteTaskHub
import com.orbit.assistant.settings.McpSettings
import com.orbit.assistant.settings.McpUsbSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/** \u7535\u8111\u8fde\u63a5\u6b64\u523b\u7684\u6837\u5b50:\u5173\u7740\u3001\u5728\u76d1\u542c\u54ea\u4e2a\u7aef\u53e3\u3001\u6216\u6ca1\u80fd\u5f00\u8d77\u6765(\u7aef\u53e3\u88ab\u5360\u7b49)\u3002 */
sealed interface McpServerState {
    data object Off : McpServerState
    data class Listening(val port: Int) : McpServerState
    data class Failed(val message: String) : McpServerState
}

/**
 * \u7535\u8111\u8fde\u63a5(MCP)\u7684\u5f00\u5173\u4e0e\u670d\u52a1:\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd\u3002\u5c40\u57df\u7f51([settings])\u548c USB([usb])\u7684\u76d1\u542c\u8303\u56f4\u89c1 [McpModes],
 * \u8fdc\u7a0b\u7f51\u5173([relaySettings])\u4f7f\u7528\u72ec\u7acb\u51fa\u7ad9\u901a\u9053\u3002\u6709\u4e00\u79cd\u5f00\u7740\u5c31\u8d77 [McpService] \u524d\u53f0\u670d\u52a1,
 * \u7531\u5404\u81ea\u5f00\u5173\u51b3\u5b9a\u672c\u5730\u76d1\u542c\u548c\u51fa\u7ad9\u8fde\u63a5;\u90fd\u5173\u4e86\u5c31\u505c\u6b62\u3002\u4e09\u79cd\u65b9\u5f0f\u7684\u4efb\u52a1\u5171\u7528 [tasks] \u548c\u540c\u4e00\u534f\u8bae\u5165\u53e3\u3002
 */
class McpRuntime(
    private val context: Context, val settings: McpSettings, val usb: McpUsbSettings, private val tasks: RemoteTasks,
    val device: AndroidDeviceAccess,
    val relaySettings: RelaySettings,
    private val history: com.orbit.assistant.core.remote.RemoteHistory? = null,
    calls: com.orbit.assistant.core.calls.PhoneCallPort? = null,
    companion: com.orbit.assistant.core.remote.RemoteCompanion? = null,
) {
    private val _state = MutableStateFlow<McpServerState>(McpServerState.Off)
    val state: StateFlow<McpServerState> = _state.asStateFlow()
    @Volatile private var host: RemoteHost? = null
    private var hostListen = McpModes.Listen.Off
    private val records: RunExportSource? = (tasks as? RemoteTaskHub)?.let { hub -> RemoteRunExport(hub) { RunStore(context) } }
    private val endpoints = RemoteEndpoints(tasks, BuildConfig.VERSION_NAME, device = device.access, history = history, records = records, calls = calls, companion = companion,
        paused = com.orbit.assistant.settings.OrbitPause.get(context))
    private val relayAccess = RemoteAccess(token = { if (relaySettings.config.value.enabled) settings.token() else null })
    // \u7ecf\u7f51\u5173\u6765\u7684\u8bf7\u6c42\u8981\u53e6\u5f00\u300c\u5141\u8bb8\u7ecf\u7f51\u5173\u5524\u9192\u548c\u89e3\u9501\u300d\u624d\u770b\u5f97\u5230\u5c4f\u5e55\u80fd\u529b;\u624b\u673a\u4e0a\u7684\u8fdc\u7a0b\u4eae\u5c4f\u4e0e\u89e3\u9501\u8bb8\u53ef\u7167\u6837\u8981\u5f00\u3002
    private val relay = RelayClient(CoroutineScope(SupervisorJob() + Dispatchers.IO), { req ->
        relayAccess.handle(req) { endpoints.handle(it, deviceAccess = relaySettings.config.value.deviceAccess, historyAccess = false) }
    })
    private val relayNetwork = RelayNetwork(context, relay::networkChanged)
    val relayState get() = relay.state
    private val active get() = listen() != McpModes.Listen.Off || relaySettings.config.value.enabled

    /** \u6700\u8fd1\u8fde\u8fc7\u7684\u5ba2\u6237\u7aef\u548c\u6700\u540e\u4e00\u6b21\u8bf7\u6c42;\u6ca1\u5728\u76d1\u542c\u65f6\u4e3a\u7a7a\u3002 */
    val activity: RemoteActivity get() = if (active) endpoints.activity.value else RemoteActivity()

    /** \u914d\u5bf9\u53ea\u4fdd\u5b58\u51ed\u636e,\u5fc5\u987b\u7528\u6237\u53e6\u884c\u5f00\u542f\u8fdc\u7a0b\u8bbf\u95ee\u3002 */
    suspend fun pairRelay(gateway: String, code: String) {
        check(!relaySettings.config.value.paired) { "Unpair the previous gateway first" }
        val remote = RelayGateway(RelayGateway.parse(gateway), RelayGateway.http())
        val paired = remote.pair(code)
        try { relaySettings.save(paired) }
        catch (e: Exception) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { runCatching { remote.unpair(paired.deviceToken) } }
            throw e
        }
    }

    fun setRelayDeviceAccess(on: Boolean) = relaySettings.setDeviceAccess(on)

    fun setRelayEnabled(on: Boolean) {
        if (!on) { relayNetwork.stop(); relay.stop() }
        try { relaySettings.setEnabled(on) } finally { if (!on) apply() }
        if (on) apply()
    }

    suspend fun unpairRelay() {
        setRelayEnabled(false)
        relaySettings.pairing()?.let { RelayGateway(RelayGateway.parse(it.gateway), RelayGateway.http()).unpair(it.deviceToken) }
        relaySettings.clear()
    }

    fun listen(): McpModes.Listen = McpModes.listen(settings.enabled.value, usb.enabled.value)

    /** \u8bbe\u7f6e\u9875\u4e0a\u5c40\u57df\u7f51\u90a3\u79cd\u7684\u5f00\u5173\u3002 */
    fun setEnabled(on: Boolean) {
        settings.setEnabled(on)
        apply()
    }

    /** \u8bbe\u7f6e\u9875\u4e0a USB \u90a3\u79cd\u7684\u5f00\u5173(\u7535\u8111\u7ecf adb \u5f00\u5173\u7684\u8d70 [McpService] \u7684\u52a8\u4f5c,\u540c\u4e00\u5957)\u3002 */
    fun setUsbEnabled(on: Boolean) {
        if (on) usb.enable() else usb.disable()
        apply()
    }

    /** \u6362\u76d1\u542c\u7aef\u53e3:\u5b58\u4e0b\u3001\u6309\u65b0\u7aef\u53e3\u91cd\u5199\u7535\u8111\u4e0a\u8dd1\u7684\u811a\u672c;\u6709\u4e00\u79cd\u8fde\u63a5\u5f00\u7740\u5c31\u91cd\u8d77\u670d\u52a1\u6309\u65b0\u7aef\u53e3\u91cd\u7ed1\u5e76\u91cd\u53d1\u8fde\u63a5\u4fe1\u606f\u3002 */
    fun setPort(port: Int) {
        settings.setPort(port)
        writeUsbScript()
        apply()
    }

    /** \u5f00\u5173\u53d8\u4e86:\u8fd8\u6709\u4e00\u79cd\u5f00\u7740\u5c31\u8ba9\u670d\u52a1\u6309\u65b0\u7684\u5f00\u5173\u91cd\u65b0\u76d1\u542c,\u90fd\u5173\u4e86\u5c31\u505c\u670d\u52a1\u3002 */
    private fun apply() {
        if (active) ensureRunning() else {
            context.stopService(Intent(context, McpService::class.java))
            _state.value = McpServerState.Off
        }
    }

    /**
     * \u6709\u4e00\u79cd\u5f00\u7740\u5c31\u628a\u670d\u52a1\u8d77\u6765(\u5df2\u7ecf\u5728\u8dd1\u5c31\u8ba9\u5b83\u6309\u5f00\u5173\u91cd\u65b0\u5bf9\u4e00\u904d)\u3002\u4ece\u540e\u53f0\u8d77\u524d\u53f0\u670d\u52a1\u53ef\u80fd\u88ab\u7cfb\u7edf\u62d2\u7edd,\u8fd9\u65f6\u8bb0\u6210\u6ca1\u5f00\u8d77\u6765,
     * \u7b49\u4e0b\u6b21\u6253\u5f00 Orbit \u7684\u754c\u9762\u518d\u8d77\u3002
     */
    fun ensureRunning() {
        if (!active || com.orbit.assistant.settings.FeatureFlags.get(context).quitRequested()) return
        runCatching { context.startForegroundService(Intent(context, McpService::class.java)) }
            .onFailure { e ->
                Log.w(TAG, "could not start computer access service", e)
                _state.value = McpServerState.Failed(e.message ?: e::class.simpleName.orEmpty())
            }
    }

    /**
     * \u7531 [McpService] \u8c03:\u540c\u6b65\u672c\u5730\u76d1\u542c\u548c\u8fdc\u7a0b\u901a\u9053\u3002\u76d1\u542c\u8303\u56f4\u6ca1\u53d8\u65f6\u590d\u7528\u670d\u52a1,USB \u5f00\u7740\u65f6\u53d1\u5e03\u8fde\u63a5\u4fe1\u606f\u3002
     * \u672c\u5730\u76d1\u542c\u548c\u8fdc\u7a0b\u901a\u9053\u5747\u672a\u542f\u7528\u6216\u672a\u80fd\u542f\u52a8\u65f6\u8fd4\u56de false\u3002
     */
    @Synchronized internal fun sync(): Boolean {
        if (com.orbit.assistant.settings.FeatureFlags.get(context).quitRequested()) return false
        val want = listen()
        // \u7aef\u53e3\u6539\u4e86\u4e5f\u8981\u91cd\u7ed1(RemoteHost \u7ed1\u7cbe\u786e\u7aef\u53e3,boundPort \u5c31\u662f\u5b9e\u9645\u76d1\u542c\u7684\u53e3)
        if (host != null && (hostListen != want || host!!.boundPort != settings.port)) stopListener()
        if (want == McpModes.Listen.Off) _state.value = McpServerState.Off
        val ok = want != McpModes.Listen.Off && (host != null || startServer(want))
        if (ok && usb.enabled.value) runCatching { usb.publish(host!!.boundPort) }.onFailure { Log.w(TAG, "cannot write USB connection info", it) }
        else usb.unpublish()
        val remoteOn = relaySettings.config.value.enabled
        if (remoteOn) {
            val pairing = relaySettings.pairing()
            if (pairing != null) { relayNetwork.start(); relay.start(pairing) }
            else { relayNetwork.stop(); relay.stop(); relaySettings.setEnabled(false) }
        } else { relayNetwork.stop(); relay.stop() }
        return ok || remoteOn && relaySettings.config.value.enabled
    }

    private fun startServer(want: McpModes.Listen): Boolean {
        val network = want == McpModes.Listen.PrivateNetworks
        val h = RemoteHost(tasks, { if (settings.enabled.value) settings.token() else null }, settings.port, allowAllInterfaces = network,
            serverVersion = BuildConfig.VERSION_NAME, onError = { Log.w(TAG, "computer access server error", it) },
            loopbackToken = usb::token, device = device.access, endpoints = endpoints)
        return try {
            h.start()
            host = h
            hostListen = want
            _state.value = McpServerState.Listening(h.boundPort)
            true
        } catch (e: Exception) {
            Log.w(TAG, "could not listen on port ${settings.port}", e)
            _state.value = McpServerState.Failed(e.message ?: e::class.simpleName.orEmpty())
            false
        }
    }

    @Synchronized internal fun stopServer() {
        relayNetwork.stop()
        relay.stop()
        stopListener()
    }

    private fun stopListener() {
        host?.stop()
        host = null
        hostListen = McpModes.Listen.Off
        if (_state.value is McpServerState.Listening) _state.value = McpServerState.Off
    }

    /** \u7ed9\u7535\u8111\u8dd1\u7684\u300c\u7ecf USB \u8fde\u63a5\u300d\u811a\u672c:\u4e0d\u5e26\u79d8\u5bc6,App \u542f\u52a8\u65f6\u5199\u4e00\u6b21(\u5916\u90e8\u5b58\u50a8\u4e0d\u53ef\u7528\u5c31\u8df3\u8fc7)\u3002 */
    fun writeUsbScript() {
        val dir = context.getExternalFilesDir(null) ?: return
        val f = File(dir, McpUsb.SCRIPT)
        val text = McpUsb.script(
            scriptPath = shortPath(f.absolutePath),
            helperScript = File(dir, HelperHandoff.USB_SCRIPT).absolutePath,
            infoPath = File(dir, McpUsb.INFO_FILE).absolutePath,
            component = "${context.packageName}/${McpService::class.java.name}",
            onAction = McpModes.ACTION_USB_ON, offAction = McpModes.ACTION_USB_OFF, port = settings.port,
        )
        if (runCatching { f.readText() }.getOrNull() == text) return
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "rename failed" }
        }
    }

    /** \u7535\u8111\u4e0a\u8981\u8dd1\u7684\u90a3\u6761\u547d\u4ee4(\u8bbe\u7f6e\u9875\u663e\u793a\u7684\u5c31\u662f\u5b83)\u3002 */
    fun usbCommand(): String {
        val path = context.getExternalFilesDir(null)?.let { File(it, McpUsb.SCRIPT).absolutePath }
            ?: "/storage/emulated/0/Android/data/${context.packageName}/files/${McpUsb.SCRIPT}"
        return "adb shell sh " + shortPath(path)
    }

    /** \u6362\u4ee4\u724c:\u65e7\u7684\u5f53\u573a\u5931\u6548\u3002 */
    fun regenerateToken(): String = settings.regenerate()

    companion object {
        private const val TAG = "OrbitMcp"

        /** \u4e3b\u7528\u6237\u7684\u5916\u90e8\u5b58\u50a8\u5728 shell \u91cc\u4e5f\u53eb /sdcard;\u7ed9\u4eba\u770b\u7684\u547d\u4ee4\u7528\u77ed\u5199\u6cd5(\u548c\u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u7684\u811a\u672c\u4e00\u6837)\u3002 */
        private fun shortPath(path: String) = HelperHandoff.usbCommand(path).removePrefix("adb shell sh ")

        /** \u7535\u8111\u80fd\u8fde\u7684\u5730\u5740:\u5f00\u7740\u7684\u7f51\u5361\u4e0a\u7684\u5c40\u57df\u7f51\u3001\u79c1\u6709\u7ec4\u7f51 IPv4 \u5730\u5740\u3002 */
        fun addresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress && RemoteAccess.privateAddress(it) }
                .mapNotNull { it.hostAddress }
                .distinct()
        }.getOrDefault(emptyList())

        fun url(address: String, port: Int) = "http://$address:$port${McpRpc.PATH}"

        /** \u7ed9\u7535\u8111\u4e0a\u7684 MCP \u5ba2\u6237\u7aef\u7528\u7684\u914d\u7f6e\u7247\u6bb5:\u5730\u5740\u52a0 Authorization \u5934\u3002 */
        fun clientConfig(url: String, token: String): String = """
            {
              "mcpServers": {
                "orbit": {
                  "type": "http",
                  "url": "$url",
                  "headers": { "Authorization": "Bearer $token" }
                }
              }
            }
        """.trimIndent()
    }
}
