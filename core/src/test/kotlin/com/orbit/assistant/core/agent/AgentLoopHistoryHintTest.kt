package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunRecords
import com.orbit.assistant.core.run.record.RunSummary
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopHistoryHintTest {
    private val records = object : RunRecords {
        override suspend fun summary(runId: String) = RunSummary(runId, "goal", startedAtMs = 0)
        override suspend fun events(runId: String) = emptyList<RunEvent>()
    }

    private fun firstMessage(prior: List<Turn>, withRecords: Boolean): String {
        val model = FakeModel(answerReply("\u597d\u7684"))
        val tools = toolDispatcher(FakeScreen(), runSpec = RunSpec(RunId("now"), "\u7ee7\u7eed", "thread", priorTurns = prior),
            runRecords = records.takeIf { withRecords })
        runBlocking { AgentLoop(model, tools, "B").run("\u7ee7\u7eed", prior) }
        return model.requests.first().withoutRuntime().first().plainText()
    }

    @Test fun earlierTurnsMentionTheHistoryToolWhenRecordsCanBeRead() {
        val prior = listOf(Turn("\u67e5\u4e09\u5bb6\u5e97\u7684\u4ef7\u683c", "\u5df2\u53d6\u6d88", "cancelled", runId = "run-a"))
        val hint = Feedback.format("history_hint", "turns" to "").trim()
        val text = firstMessage(prior, withRecords = true)
        assertTrue(text.startsWith(Conversation.HEADER))
        assertTrue(text.endsWith(hint))
        assertFalse(firstMessage(prior, withRecords = false).contains(hint))
        // \u4e4b\u524d\u7684\u8f6e\u6b21\u90fd\u6ca1\u8bb0\u8fc7\u8fd0\u884c:\u4e0d\u63d0
        assertFalse(firstMessage(listOf(Turn("\u4f60\u597d", "\u4f60\u597d!", "succeeded")), withRecords = true).contains(hint))
    }
}
