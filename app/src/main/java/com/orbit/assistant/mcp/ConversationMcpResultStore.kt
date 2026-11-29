package com.orbit.assistant.mcp

import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.core.cap.mcp.McpResultStore
import com.orbit.assistant.core.workspace.SandboxPaths
import java.util.UUID

/**
 * \u5916\u90e8 MCP \u5de5\u5177\u7684\u957f\u7ed3\u679c\u5199\u8fdb\u5f53\u524d\u4efb\u52a1\u5de5\u4f5c\u533a,\u6a21\u578b\u53ef\u4ee5\u7528 read_file \u8bfb\u3002
 * \u53ea\u5199 `mcp-results/`,\u6587\u4ef6\u540d\u91cc\u7684 server/tool \u53ea\u4fdd\u7559\u5b89\u5168\u5b57\u7b26\u3002
 */
class ConversationMcpResultStore(
    private val dirs: SandboxDirs,
    private val workspace: WorkspaceKey,
) : McpResultStore {
    constructor(dirs: SandboxDirs, conversationId: String) : this(dirs, WorkspaceKey.Conversation(conversationId))

    override fun save(serverId: String, toolName: String, content: String): String {
        val ws = dirs.workspace(workspace)
        dirs.ensureBindSources(ws)
        val server = serverId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        val tool = toolName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        val rel = "mcp-results/$server-$tool-${UUID.randomUUID()}.txt"
        dirs.gate.createNew(ws, rel).use { it.write(content.toByteArray(Charsets.UTF_8)) }
        return "${SandboxPaths.WORKSPACE}/$rel"
    }
}
