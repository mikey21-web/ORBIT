package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.chat.ProjectStore

/**
 * \u6c99\u7bb1\u5de5\u4f5c\u533a\u6807\u8bc6:\u8981\u4e48\u5f52\u5c5e\u5355\u6761\u5bf9\u8bdd([Conversation]),\u8981\u4e48\u5f52\u5c5e\u6574\u4e2a\u9879\u76ee([Project])\u3002
 *
 * \u5bf9\u8bdd\u4e0e\u5185\u7f6e\u56fa\u5b9a\u5de5\u4f5c\u533a(`self-check`\u3001`mcp-settings`)\u6cbf\u7528\u539f ID \u4f5c\u4e3a\u4f20\u8f93\u6807\u8bc6([wire]),
 * \u5bbf\u4e3b\u76ee\u5f55\u4e3a `c-<id>`(\u6216 `h-<hash>`);\u9879\u76ee\u5de5\u4f5c\u533a\u4f7f\u7528 `p:<id>` \u4f5c\u4e3a\u4f20\u8f93\u6807\u8bc6,\u5bbf\u4e3b\u76ee\u5f55\u4e3a `p-<id>`\u3002
 * \u5408\u6cd5\u5bf9\u8bdd\u7f16\u53f7\u4e0d\u542b `:`,\u4e24\u8005\u5728\u78c1\u76d8\u76ee\u5f55\u548c\u5e8f\u5217\u5316\u952e\u4e0a\u4e0d\u4f1a\u649e\u540d\u3002
 */
sealed interface WorkspaceKey {
    val wire: String

    data class Conversation(val id: String) : WorkspaceKey {
        override val wire: String get() = id
    }

    data class Project(val id: String) : WorkspaceKey {
        init {
            require(ProjectStore.isValidId(id)) { "invalid project workspace id: $id" }
        }

        override val wire: String get() = "$PROJECT_PREFIX$id"
    }

    companion object {
        private const val PROJECT_PREFIX = "p:"

        fun parse(wire: String): WorkspaceKey =
            if (wire.startsWith(PROJECT_PREFIX)) {
                val id = wire.removePrefix(PROJECT_PREFIX)
                if (ProjectStore.isValidId(id)) Project(id) else Conversation(wire)
            } else {
                Conversation(wire)
            }
    }
}
