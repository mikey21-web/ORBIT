package com.orbit.assistant.chat

import android.content.Context
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.core.screen.user.CapturedScreen
import com.orbit.assistant.core.screen.user.UserScreen
import com.orbit.assistant.core.screen.user.UserScreenJson
import com.orbit.assistant.core.screen.user.UserScreenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * \u7528\u6237\u53d1\u6765\u7684\u5c4f\u5e55\u8ddf\u7740\u5bf9\u8bdd\u5b58:\u653e\u5728\u90a3\u4e2a\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u91cc(`/workspace/screens/<\u7f16\u53f7>.jpg` \u548c `.json`),\u548c\u9644\u4ef6\u540c\u4e00\u5904,
 * \u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u5220\u6389\u65f6\u4e00\u8d77\u6ca1\u4e86;\u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u4e5f\u8bfb\u5f97\u5230\u8fd9\u5f20\u56fe\u3002\u8bfb\u5199\u90fd\u7ecf\u5de5\u4f5c\u533a\u7684\u6587\u4ef6\u95f8\u95e8(\u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u6362\u6210\u94fe\u63a5\u4e5f\u8bfb\u5199\u4e0d\u5230\u522b\u5904),
 * \u5199\u65f6\u62ff\u7740\u6811\u9501\u7684\u8bb8\u53ef(\u548c\u91cd\u7f6e\u4e92\u65a5)\u3002
 */
class UserScreenFiles(
    private val dirs: SandboxDirs,
    private val resolveWorkspace: (String) -> WorkspaceKey = WorkspaceKey::Conversation,
) {
    constructor(context: Context) : this(SandboxDirs(context), WorkspaceResolver.resolver(context))

    /** \u5b58\u8fdb\u5bf9\u8bdd [conversationId],\u8fd4\u56de\u5e26\u7f16\u53f7\u7684\u8bf4\u660e\u3002 */
    suspend fun save(conversationId: String, shot: CapturedScreen): UserScreen = dirs.tree.shared {
        withContext(Dispatchers.IO) {
            val id = "s" + UUID.randomUUID().toString().replace("-", "").take(12)
            val screen = shot.screen.copy(id = id)
            val ws = dirs.workspace(resolveWorkspace(conversationId))
            ws.mkdirs()
            shot.jpeg?.let { dirs.gate.replace(ws, "$DIR/$id.jpg", it) }
            dirs.gate.replace(ws, "$DIR/$id.json", UserScreenJson.encode(screen).toByteArray())
            screen
        }
    }

    suspend fun screen(conversationId: String, id: String): UserScreen? = read(conversationId, "$id.json")?.let { UserScreenJson.decode(String(it)) }

    suspend fun image(conversationId: String, id: String): ByteArray? = read(conversationId, "$id.jpg")

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u5c4f\u5e55,\u4ea4\u7ed9\u4efb\u52a1\u6309\u7f16\u53f7\u53d6\u3002 */
    fun source(conversationId: String): UserScreenSource = object : UserScreenSource {
        override suspend fun screen(id: String) = this@UserScreenFiles.screen(conversationId, id)
        override suspend fun image(id: String) = this@UserScreenFiles.image(conversationId, id)
    }

    private suspend fun read(conversationId: String, name: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!SAFE.matches(name)) return@withContext null
        runCatching {
            dirs.gate.openRead(dirs.workspace(resolveWorkspace(conversationId)), "$DIR/$name").use { f ->
                if (f.size > MAX_BYTES) null else f.read(0, f.size.toInt())
            }
        }.getOrNull()
    }

    private companion object {
        const val DIR = "screens"
        const val MAX_BYTES = 20L shl 20
        val SAFE = Regex("^[A-Za-z0-9_-]{1,64}\\.(jpg|json)$")
    }
}
