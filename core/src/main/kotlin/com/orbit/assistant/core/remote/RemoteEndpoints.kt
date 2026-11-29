package com.orbit.assistant.core.remote

import com.orbit.assistant.core.device.DeviceAccess
import com.orbit.assistant.core.mcp.McpRpc
import com.orbit.assistant.core.mcp.McpTaskTools
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetAddress

/**
 * HTTP \u4e0e MCP \u6bcf\u6b21\u8bf7\u6c42\u90fd\u4ece\u540c\u4e00\u4e2a\u5df2\u8ba4\u8bc1\u5f52\u5c5e\u6784\u9020\u4efb\u52a1\u670d\u52a1,\u907f\u514d\u67d0\u6761\u534f\u8bae\u8def\u5f84\u7ed5\u8fc7\u4efb\u52a1\u3001\u6587\u4ef6\u6216\u5bfc\u51fa\u6743\u9650\u3002
 * \u53ea\u8bfb Web \u63a7\u5236\u53f0([RemoteCompanion])\u4e0e\u4efb\u52a1 API \u5e76\u5217,\u540c\u6837\u8d70\u8fd9\u91cc\u7684\u8ba4\u8bc1\u5165\u53e3\u3002
 */
class RemoteEndpoints(
    private val tasks: RemoteTasks,
    private val serverVersion: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val device: DeviceAccess? = null,
    private val history: RemoteHistory? = null,
    private val records: RunExportSource? = null,
    private val calls: com.orbit.assistant.core.calls.PhoneCallPort? = null,
    private val companion: RemoteCompanion? = null,
    /** \u7528\u6237\u6682\u505c\u4e86 Orbit:MCP \u4e0e CLI \u63a5\u53e3\u5171\u7528\u8fd9\u4e00\u4e2a\u6807\u8bb0([refuseRemote])\u3002 */
    private val paused: com.orbit.assistant.core.run.PauseFlag = com.orbit.assistant.core.run.PauseFlag.Never,
) {
    private val companionApi = companion?.let(::CompanionApi)
    private val clients = LinkedHashMap<String, Long>()
    private val mutable = MutableStateFlow(RemoteActivity())
    val activity = mutable.asStateFlow()

    fun handle(req: HttpRequest, deviceAccess: Boolean = true, historyAccess: Boolean = true): HttpResponse {
        // Relay adapters do not carry the phone's bearer token. They still get one isolated task namespace,
        // never the internal unscoped view and never local history.
        val owner = req.accessOwner ?: "relay"
        val scopedTasks = tasks.scope(owner)
        val service = RemoteTaskService(scopedTasks, records = records?.scope(owner), paused = paused)
        val rpc = McpRpc(McpTaskTools(service, device.takeIf { deviceAccess }, calls.takeIf { deviceAccess }), serverVersion) { remote, name -> seen(remote, name) }
        if (req.path == McpRpc.PATH) return rpc.handle(req)
        if (req.path == RemoteTaskApi.ROOT || req.path.startsWith("${RemoteTaskApi.ROOT}/")) {
            seen(req.remote, req.header("x-orbit-client")?.take(64))
            if (companionApi != null && CompanionApi.owns(req.path)) return companionApi.handle(req)
            val api = RemoteTaskApi(service, serverVersion, device.takeIf { deviceAccess }, history.takeIf { historyAccess }, companion = companion != null)
            return api.handle(req)
        }
        return RemoteTaskApi.error(404, "not_found", "No such endpoint")
    }

    private fun seen(remote: InetAddress, name: String?) {
        val now = clock()
        synchronized(this) {
            val who = remote.hostAddress ?: "?"
            val key = if (name != null) "$who|$name" else clients.keys.lastOrNull { it.startsWith("$who|") } ?: "$who|"
            clients.remove(key); clients[key] = now
            clients.entries.removeAll { now - it.value > RemoteHost.RECENT_MS }
            mutable.value = RemoteActivity(clients.size, now)
        }
    }
}
