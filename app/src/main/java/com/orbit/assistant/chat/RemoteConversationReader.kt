package com.orbit.assistant.chat

import com.orbit.assistant.core.remote.RemoteCompanion
import com.orbit.assistant.core.remote.RemoteConversation
import com.orbit.assistant.core.remote.RemoteConversationPage
import com.orbit.assistant.core.remote.RemoteRunning
import com.orbit.assistant.core.remote.RemoteRunningView
import com.orbit.assistant.core.remote.RemoteText
import com.orbit.assistant.core.remote.RemoteTurn
import com.orbit.assistant.task.TaskRun

/**
 * Web \u63a7\u5236\u53f0\u8bfb\u7684\u624b\u673a\u4e00\u4fa7:\u5bf9\u8bdd\u4ece [ConversationStore] \u73b0\u8bfb,\u8fd0\u884c\u4e2d\u7684\u4efb\u52a1\u4ece\u4efb\u52a1\u4e2d\u5fc3\u73b0\u8bfb,\u4e0d\u53e6\u5b58\u4e00\u4efd\u3002
 * \u53ea\u8bfb;\u53d1\u9001\u3001\u6d3e\u5de5\u3001\u56de\u7b54\u4ecd\u8d70\u4efb\u52a1 API \u7684\u65e2\u6709\u5165\u53e3\u3002
 */
class RemoteConversationReader(
    private val store: ConversationStore,
    private val runs: () -> List<TaskRun>,
) : RemoteCompanion {

    override fun conversations(limit: Int): List<RemoteConversation> =
        store.listForConsole(limit).map { s ->
            RemoteConversation(
                id = s.id,
                title = clip(s.title, RemoteCompanion.MAX_TITLE),
                updatedAtMs = s.updatedAt,
                pinnedAtMs = s.pinnedAt,
                turnCount = s.turnCount,
            )
        }

    override fun conversation(id: String, from: Int, limit: Int): RemoteConversationPage? {
        if (!store.exists(id)) return null
        val all = store.turns(id)
        val title = store.title(id) ?: all.firstOrNull()?.userText ?: id
        val start = if (from < 0) (all.size - limit).coerceAtLeast(0) else from
        val turns = all.drop(start).take(limit).mapIndexed { offset, t ->
            val user = RemoteText.clip(t.userText, RemoteCompanion.MAX_USER_TEXT)
            val outcome = RemoteText.clip(t.outcome, RemoteCompanion.MAX_OUTCOME)
            val note = t.note?.let { RemoteText.clip(it, RemoteCompanion.MAX_NOTE) }
            val steers = t.steers.take(RemoteCompanion.MAX_STEERS).map { RemoteText.clip(it, RemoteCompanion.MAX_STEER) }
            RemoteTurn(
                index = start + offset,
                userText = user.text,
                outcome = outcome.text,
                status = t.status,
                note = note?.text,
                runId = t.runId,
                steers = steers.map { it.text },
                truncated = user.truncated || outcome.truncated || note?.truncated == true || steers.any { it.truncated },
            )
        }
        return RemoteConversationPage(id, RemoteText.clip(title, RemoteCompanion.MAX_TITLE).text, all.size, start, turns)
    }

    override fun running(): List<RemoteRunning> = runs().take(RemoteCompanion.MAX_RUNNING).map { run ->
        RemoteRunningView.of(run.conversationId, run.goal, run.state.value, run.runId.value)
    }

    private fun clip(text: String, max: Int): String = RemoteText.clip(text, max).text
}
