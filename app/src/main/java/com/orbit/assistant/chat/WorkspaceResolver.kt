package com.orbit.assistant.chat

import android.content.Context
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import java.util.concurrent.ConcurrentHashMap

/**
 * \u628a\u5bf9\u8bdd\u7f16\u53f7\u89e3\u6790\u6210\u5b83\u6b64\u523b\u8be5\u7528\u7684\u6c99\u7bb1\u5de5\u4f5c\u533a([WorkspaceKey]):
 * - \u5df2\u7ed1\u5b9a\u6216\u8349\u7a3f\u9009\u5b9a\u6709\u6548\u9879\u76ee -> [WorkspaceKey.Project]
 * - \u672a\u5f52\u5c5e\u9879\u76ee\u6216\u9879\u76ee\u5df2\u4e0d\u5b58\u5728 -> [WorkspaceKey.Conversation]
 */
class WorkspaceResolver(
    private val conversations: ConversationStore,
    private val projects: ProjectStore,
    private val draftProject: (String) -> String? = { null },
) {
    private val draftProjects = ConcurrentHashMap<String, String>()

    fun setDraftProject(conversationId: String, projectId: String?) {
        if (projectId == null) draftProjects.remove(conversationId)
        else draftProjects[conversationId] = projectId
    }

    fun projectIdOf(conversationId: String): String? =
        (conversations.projectId(conversationId) ?: draftProjects[conversationId] ?: draftProject(conversationId))
            ?.takeIf { projects.get(it) != null }

    fun resolve(conversationId: String): WorkspaceKey =
        projectIdOf(conversationId)?.let(WorkspaceKey::Project) ?: WorkspaceKey.Conversation(conversationId)

    fun isShared(conversationId: String): Boolean = projectIdOf(conversationId) != null

    companion object {
        fun resolveFor(context: Context, conversationId: String): WorkspaceKey =
            (context.applicationContext as? OrbitApp)?.workspaceResolver?.resolve(conversationId)
                ?: WorkspaceKey.Conversation(conversationId)

        fun resolver(context: Context): (String) -> WorkspaceKey = { id -> resolveFor(context, id) }
    }
}
