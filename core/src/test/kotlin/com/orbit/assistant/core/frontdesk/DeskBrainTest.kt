package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.StreamingChatModel
import com.orbit.assistant.core.model.ToolSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskBrainTest {
    /** \u5047\u7684\u6d41\u5f0f\u6a21\u578b\uff1a\u8bb0\u4e0b\u6bcf\u6b21\u6536\u5230\u7684 messages\uff0c\u56de\u4e00\u53e5\u56fa\u5b9a\u7684\u8bdd\u3002 */
    private class FakeModel(val answer: String = "\u597d\u7684") : StreamingChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 8000, reasoning = false)
        val seen = mutableListOf<List<Message>>()
        val systems = mutableListOf<String>()
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>) = error("unused")
        override suspend fun completeStreaming(
            system: String, messages: List<Message>, tools: List<ToolSpec>, onText: (String) -> Unit,
        ): ModelReply {
            seen += messages
            systems += system
            onText(answer)
            return ModelReply(listOf(Part.Text(answer)), StopReason.EndTurn, null)
        }
    }

    private class Recorder : ReplyContext {
        val said = StringBuilder()
        override suspend fun say(delta: String) { said.append(delta) }
        override suspend fun callTool(name: String, arguments: JsonObject): JsonObject? = null
    }

    private fun Message.text() = parts.filterIsInstance<Part.Text>().joinToString("") { it.text }

    @Test
    fun noticeIsAddedAsOrbitNoteAndAnswered() = runBlocking {
        val model = FakeModel("\u8ba2\u597d\u4e86\uff0c\u4e03\u70b9\u3002")
        val ctx = Recorder()
        LlmBrain(model, "rules", emptyList()).notice("Task A finished: booked", ctx)
        val last = model.seen.single().last()
        assertEquals(Role.User, last.role)
        assertEquals(Author.Orbit, last.author)
        assertTrue(last.text().startsWith("[update] "))
        assertEquals("[update] Task A finished: booked", last.text())
        assertEquals("\u8ba2\u597d\u4e86\uff0c\u4e03\u70b9\u3002", ctx.said.toString())
    }

    @Test
    fun seedPutsPriorTurnsBeforeFirstReply() = runBlocking {
        val model = FakeModel()
        val brain = LlmBrain(model, "rules", emptyList())
        brain.seed(listOf(Turn("\u8ba2\u65e5\u6599", "\u597d\uff0c\u6211\u8ba9\u540e\u9762\u53bb\u8ba2", "desk")))
        brain.reply("\u51e0\u70b9\uff1f", Recorder())
        val messages = model.seen.single()
        assertEquals(listOf(Role.User, Role.Assistant, Role.User), messages.map { it.role })
        assertEquals(listOf("\u8ba2\u65e5\u6599", "\u597d\uff0c\u6211\u8ba9\u540e\u9762\u53bb\u8ba2", "\u51e0\u70b9\uff1f"), messages.map { it.text() })
        assertEquals(Author.User, messages[0].author)
    }

    @Test
    fun seedMergesSameRoleNeighboursAndDropsALeadingAssistantMessage() = runBlocking {
        val model = FakeModel()
        val brain = LlmBrain(model, "rules", emptyList())
        // \u5bf9\u8bdd\u5f00\u5934\u662f\u540e\u53f0\u5199\u56de\u7684\u8fdb\u5c55(\u53ea\u6709\u7ed3\u679c\u3001\u6ca1\u6709\u7528\u6237\u539f\u8bdd),\u4e2d\u95f4\u6709\u4e00\u8f6e\u7528\u6237\u8bf4\u4e86\u8bdd\u4f46\u6ca1\u6709\u56de\u7b54
        brain.seed(listOf(
            Turn("", "\u4efb\u52a1\u5f00\u59cb\u4e86", "desk"),
            Turn("\u8ba2\u65e5\u6599", "", "desk"),
            Turn("\u4e03\u70b9\u7684", "\u597d\uff0c\u6211\u8ba9\u540e\u9762\u53bb\u8ba2", "desk"),
            Turn("", "\u8ba2\u597d\u4e86", "desk"),
        ))
        brain.reply("\u51e0\u70b9\uff1f", Recorder())
        val messages = model.seen.single()
        assertEquals(listOf(Role.User, Role.Assistant, Role.User), messages.map { it.role })
        assertEquals(listOf("\u8ba2\u65e5\u6599\n\u4e03\u70b9\u7684", "\u597d\uff0c\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\n\u8ba2\u597d\u4e86", "\u51e0\u70b9\uff1f"), messages.map { it.text() })
        assertEquals(Author.User, messages[0].author)
    }

    @Test
    fun seedEndingOnUnansweredUserTurnMergesTheNextUserMessage() = runBlocking {
        val model = FakeModel()
        val brain = LlmBrain(model, "rules", emptyList())
        // \u4e0a\u4e00\u8f6e\u524d\u53f0\u53ea\u6d3e\u4e86\u6d3b\u3001\u6ca1\u8bf4\u8bdd(\u6216\u8005\u5931\u8d25\u3001\u88ab\u505c\u4e0b):\u5b58\u4e0b\u6765\u7684\u6700\u540e\u4e00\u884c\u53ea\u6709\u7528\u6237\u539f\u8bdd
        brain.seed(listOf(Turn("\u8ba2\u65e5\u6599", "\u597d\uff0c\u6211\u8ba9\u540e\u9762\u53bb\u8ba2", "desk"), Turn("\u518d\u67e5\u4e0b\u5929\u6c14", "", "desk")))
        brain.reply("\u51e0\u70b9\uff1f", Recorder())
        val messages = model.seen.single()
        assertEquals(listOf(Role.User, Role.Assistant, Role.User), messages.map { it.role })
        assertEquals(listOf("\u8ba2\u65e5\u6599", "\u597d\uff0c\u6211\u8ba9\u540e\u9762\u53bb\u8ba2", "\u518d\u67e5\u4e0b\u5929\u6c14\n\u51e0\u70b9\uff1f"), messages.map { it.text() })
        assertEquals(Author.User, messages.last().author)
    }

    @Test
    fun noticeAfterUnansweredUserTurnKeepsRolesAlternating() = runBlocking {
        val model = FakeModel()
        val brain = LlmBrain(model, "rules", emptyList())
        brain.seed(listOf(Turn("\u518d\u67e5\u4e0b\u5929\u6c14", "", "desk")))
        brain.notice("Task A finished: sunny", Recorder())
        val messages = model.seen.single()
        assertEquals(listOf(Role.User), messages.map { it.role })
        assertEquals("\u518d\u67e5\u4e0b\u5929\u6c14\n[update] Task A finished: sunny", messages.single().text())
        // \u6709\u7528\u6237\u539f\u8bdd\u7684\u90a3\u6761\u4ecd\u7b97\u7528\u6237\u8bf4\u7684,\u622a\u65ad\u5386\u53f2\u65f6\u4e0d\u4f1a\u88ab\u5f53\u6210\u524d\u53f0\u7684\u8bf4\u660e\u4e22\u6389
        assertEquals(Author.User, messages.single().author)
    }

    @Test
    fun seedAfterHistoryIsIgnored() = runBlocking {
        val model = FakeModel("\u4f60\u597d")
        val brain = LlmBrain(model, "rules", emptyList())
        brain.reply("\u5728\u5417", Recorder())
        brain.seed(listOf(Turn("\u8ba2\u65e5\u6599", "\u597d\uff0c\u6211\u8ba9\u540e\u9762\u53bb\u8ba2", "succeeded")))
        brain.reply("\u51e0\u70b9\uff1f", Recorder())
        assertEquals(listOf("\u5728\u5417", "\u4f60\u597d", "\u51e0\u70b9\uff1f"), model.seen.last().map { it.text() })
    }

    // \u521a\u5199\u8fdb\u5bf9\u8bdd\u7684\u957f\u7ed3\u679c,\u7528\u6237\u6b63\u770b\u7740\u5b83\u8ffd\u95ee:\u6700\u8fd1\u4e00\u6761\u5e26\u5168\u6587,\u66f4\u65e9\u7684\u7167\u65e7\u622a\u77ed
    @Test
    fun seedKeepsTheLatestResultWholeAndClipsOlderOnes() = runBlocking {
        val model = FakeModel()
        val brain = LlmBrain(model, "rules", emptyList())
        val older = "\u65e7".repeat(DESK_RESULT_MAX_CHARS + 500)
        val latest = "\u65b0".repeat(DESK_RESULT_MAX_CHARS * 3) + "\u7b2c\u516b\u6761"
        brain.seed(listOf(
            Turn("\u67e5\u4e00\u4e0b\u4e0a\u5468\u7684", "", "desk"),
            Turn("", older, "desk_report"),
            Turn("\u518d\u5217\u4e00\u4efd\u6e05\u5355", "\u597d\uff0c\u6211\u53bb\u5217", "desk"),
            Turn("", latest, "desk_report"),
        ))
        brain.reply("\u7b2c\u516b\u6761\u662f\u4ec0\u4e48\uff1f", Recorder())
        val texts = model.seen.single().map { it.text() }
        assertTrue(texts.any { it.endsWith(latest) })
        assertTrue(texts.none { older in it })
        assertTrue(texts.any { it.endsWith(older.take(DESK_RESULT_MAX_CHARS)) })
    }

    @Test
    fun seedClipsEvenTheLatestResultAtItsOwnCap() = runBlocking {
        val model = FakeModel()
        val brain = LlmBrain(model, "rules", emptyList())
        brain.seed(listOf(Turn("\u5217\u4e00\u4efd\u5f88\u957f\u7684", "\u957f".repeat(DESK_SEED_LATEST_MAX_CHARS + 100), "desk")))
        brain.reply("\u8fd8\u6709\u5417\uff1f", Recorder())
        assertEquals("\u957f".repeat(DESK_SEED_LATEST_MAX_CHARS), model.seen.single()[1].text())
    }

    @Test
    fun backgroundIsTrailingNoteNotSystemNorHistory() = runBlocking {
        val model = FakeModel()
        val asked = mutableListOf<String>()
        var version = 0
        val background = DeskBackground { last -> asked += last; "BOARD v${++version}" }
        val brain = LlmBrain(model, "rules", emptyList(), background = background)
        brain.reply("\u8ba2\u65e5\u6599", Recorder())
        brain.notice("Task A started", Recorder())
        brain.reply("\u51e0\u70b9\uff1f", Recorder())

        // system \u6bcf\u6b21\u4e00\u5b57\u4e0d\u5dee,\u7f13\u5b58\u524d\u7f00\u7a33\u5b9a\u3002
        assertEquals(listOf("rules", "rules", "rules"), model.systems)
        assertEquals(listOf("\u8ba2\u65e5\u6599", "\u8ba2\u65e5\u6599", "\u51e0\u70b9\uff1f"), asked)
        model.seen.forEachIndexed { i, messages ->
            val last = messages.last()
            assertEquals(Role.User, last.role)
            assertEquals(Author.Orbit, last.author)
            assertTrue(last.uncached)
            assertTrue(last.text().startsWith(LlmBrain.BACKGROUND_PREFIX))
            assertTrue(last.text().endsWith("BOARD v${i + 1}"))
            // \u80cc\u666f\u53ea\u5728\u6700\u540e\u4e00\u6761,\u4e4b\u524d\u7684(\u5305\u62ec\u4e0a\u4e00\u6b21\u7684\u80cc\u666f)\u90fd\u4e0d\u5728\u3002
            messages.dropLast(1).forEach { assertFalse(it.text().contains("BOARD")); assertFalse(it.uncached) }
        }
        // \u4e0b\u4e00\u6b21\u7684\u524d\u7f00\u5c31\u662f\u4e0a\u4e00\u6b21\u53bb\u6389\u80cc\u666f\u540e\u7684\u5386\u53f2\u518d\u5f80\u540e\u63a5\u3002
        assertEquals(model.seen[0].dropLast(1), model.seen[1].take(model.seen[0].size - 1))
    }

    @Test
    fun noBackgroundKeepsSystemAsIs() = runBlocking {
        val model = FakeModel()
        LlmBrain(model, "rules", emptyList(), background = DeskBackground { null }).reply("\u5728\u5417", Recorder())
        LlmBrain(model, "rules", emptyList()).reply("\u5728\u5417", Recorder())
        assertEquals(listOf("rules", "rules"), model.systems)
        assertEquals(listOf(listOf("\u5728\u5417"), listOf("\u5728\u5417")), model.seen.map { m -> m.map { it.text() } })
    }

    @Test
    fun backgroundWithoutUserTurnGetsEmptyText() = runBlocking {
        val model = FakeModel()
        val asked = mutableListOf<String>()
        LlmBrain(model, "rules", emptyList(), background = DeskBackground { asked += it; null }).notice("Task A started", Recorder())
        assertEquals(listOf(""), asked)
    }

    // \u80cc\u666f\u753b\u4e0d\u51fa\u6765(\u4efb\u52a1\u677f\u6216\u8bb0\u5fc6\u6e90\u629b\u9519)\u53ea\u5c11\u8fd9\u6761\u9644\u6ce8,\u8fd9\u6b21\u56de\u8bdd\u7167\u5e38\u8bf4\u5b8c\u3002
    @Test
    fun throwingBackgroundDoesNotFailReply() = runBlocking {
        val model = FakeModel()
        val said = Recorder()
        val logged = mutableListOf<String>()
        LlmBrain(model, "rules", emptyList(), background = DeskBackground { error("board broke") }, log = { logged += it })
            .reply("\u5728\u5417", said)
        assertEquals("\u597d\u7684", said.said.toString())
        assertTrue(logged.single().contains("board broke"))
        assertEquals(listOf(listOf("\u5728\u5417")), model.seen.map { m -> m.map { it.text() } })
    }
}
