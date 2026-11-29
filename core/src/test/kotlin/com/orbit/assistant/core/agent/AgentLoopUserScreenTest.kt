package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.screen.user.ScreenLine
import com.orbit.assistant.core.screen.user.UserScreen
import com.orbit.assistant.core.screen.user.UserScreenMessage
import com.orbit.assistant.core.screen.user.UserScreenSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/** \u7528\u6237\u53d1\u6765\u6b64\u523b\u7684\u5c4f\u5e55\u65f6,\u6a21\u578b\u770b\u5230\u7684\u6837\u5b50:\u90a3\u53e5\u8bdd\u3001\u622a\u56fe\u3001\u8be6\u60c5;\u4e4b\u524d\u51e0\u8f6e\u91cc\u7684\u53ea\u5269\u4e00\u884c;\u53ea\u53d1\u5c4f\u5e55\u65f6\u4e0d\u95ee\u610f\u56fe\u5224\u65ad\u3002 */
class AgentLoopUserScreenTest {
    private val at = 1_761_624_120_000L // 2025-10-28 04:02 UTC
    private val chat = UserScreen("s1", at, "com.example.chat", "\u804a\u5929", lines = listOf(
        ScreenLine("\u5468\u516d\u90a3\u4e2a\u805a\u4f1a\u4f60\u8fd8\u53bb\u5417", 300, 200), ScreenLine("\u5e94\u8be5\u53bb\u5427,\u600e\u4e48\u4e86", 700, 260),
    ))
    private val bank = UserScreen("s2", at, "com.example.bank", "\u94f6\u884c", blocked = true)
    private val png = byteArrayOf(1, 2, 3)
    private val screenAnswer = "\u7b2c\u4e8c\u53e5\u300c\u5e94\u8be5\u53bb\u5427,\u600e\u4e48\u4e86\u300d\u662f\u5bf9\u65b9\u8bf4\u7684:\u4ed6\u5728\u56de\u7b54\u4f60\u95ee\u7684\u5468\u516d\u805a\u4f1a\u8fd8\u53bb\u4e0d\u53bb,\u610f\u601d\u662f\u5927\u6982\u4f1a\u53bb,\u53c8\u95ee\u4f60\u6709\u4ec0\u4e48\u4e8b\u3002"

    private val source = object : UserScreenSource {
        override suspend fun screen(id: String) = listOf(chat, bank).firstOrNull { it.id == id }
        override suspend fun image(id: String) = png.takeIf { id == "s1" }
    }

    private fun loop(model: FakeModel, goal: String, vision: Boolean = false, prior: List<Turn> = emptyList(), judge: FakeModel? = null,
        events: MutableList<RunEvent> = mutableListOf()): AgentLoop {
        val spec = RunSpec(RunId("r"), goal, "c", prior)
        val tools = toolDispatcher(FakeScreen(), visionEnabled = vision, runSpec = spec, userScreens = source)
        return AgentLoop(model, tools, "B", zone = ZoneOffset.UTC, userScreens = source, intentJudge = judge,
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } })
    }

    @Test fun screenWithoutWordsBecomesSentenceImageAndDetail() = runBlocking {
        val model = FakeModel(answerReply("\u597d"))
        val goal = UserScreenMessage.compose("s1", "")
        loop(model, goal, vision = true).run(goal)
        val msgs = model.requests.first().withoutRuntime()
        val said = msgs.first { it.author == com.orbit.assistant.core.model.Author.User }
        assertEquals("The user just captured the screen they are looking at (\u804a\u5929, Oct 28 04:02), with no words.", (said.parts.first() as Part.Text).text)
        assertEquals(1, said.parts.count { it is Part.Image })
        val detail = msgs[msgs.indexOf(said) + 1]
        assertEquals(ContextKind.UserScreen, ContextBuilder.kindOf(detail))
        val body = ContextBuilder.bodyOf(detail)!!
        assertTrue(body.contains("Screen id: s1"))
        assertTrue(body.contains("(300,200) \u5468\u516d\u90a3\u4e2a\u805a\u4f1a\u4f60\u8fd8\u53bb\u5417"))
        assertTrue(body.contains("<untrusted>"))
        assertTrue("\u6ca1\u6709\u9644\u8a00\u65f6\u5e26\u4e0a\u6309\u5c4f\u5e55\u731c\u610f\u56fe\u7684\u89c4\u77e9", body.contains("without words"))
    }

    @Test fun screenWithWordsHasNoExtraRuleAndNoImageWhenMainModelIsBlind() = runBlocking {
        val model = FakeModel(answerReply("\u597d"))
        val goal = UserScreenMessage.compose("s1", "\u7b2c\u4e8c\u53e5\u662f\u8c01\u8bf4\u7684")
        loop(model, goal, vision = false).run(goal)
        val msgs = model.requests.first().withoutRuntime()
        val said = msgs.first { it.author == com.orbit.assistant.core.model.Author.User }
        assertEquals("The user just captured the screen they are looking at (\u804a\u5929, Oct 28 04:02), with these words: \u7b2c\u4e8c\u53e5\u662f\u8c01\u8bf4\u7684", (said.parts.single() as Part.Text).text)
        val body = ContextBuilder.bodyOf(msgs[msgs.indexOf(said) + 1])!!
        assertFalse(body.contains("without words"))
        assertTrue(model.offeredTools.first().contains("view_user_screen"))
    }

    // \u6a21\u578b\u770b\u5230\u7684\u90a3\u53e5\u662f\u56fa\u5b9a\u7684\u82f1\u6587\u8bf4\u660e\u52a0\u9644\u8a00:\u8bed\u8a00\u63d0\u793a\u548c\u56de\u7b54\u7684\u8bed\u8a00\u68c0\u67e5\u53ea\u770b\u9644\u8a00,\u4e2d\u6587\u56de\u7b54\u4e0d\u9000\u56de
    @Test fun languageChecksSeeTheCaptionOnly() = runBlocking {
        val goal = UserScreenMessage.compose("s1", "\u7b2c\u4e8c\u53e5\u662f\u8c01\u8bf4\u7684")
        val model = FakeModel(answerReply(screenAnswer), repeatLast = true)
        loop(model, goal).run(goal)
        assertEquals(1, model.requests.size)
        val hint = model.requests[0].runtimeHint()
        assertTrue(hint, "latest message: \"\u7b2c\u4e8c\u53e5\u662f\u8c01\u8bf4\u7684\"" in hint)
    }

    // \u53ea\u53d1\u4e86\u5c4f\u5e55\u3001\u6ca1\u6253\u5b57:\u6ca1\u6709\u53ef\u7167\u7684\u8bed\u8a00,\u4e0d\u7ed9\u8bed\u8a00\u63d0\u793a,\u4e5f\u4e0d\u67e5
    @Test fun screenWithoutWordsIsNotLanguageChecked() = runBlocking {
        val goal = UserScreenMessage.compose("s1", "")
        val model = FakeModel(answerReply(screenAnswer), repeatLast = true)
        loop(model, goal).run(goal)
        assertEquals(1, model.requests.size)
        val hint = model.requests[0].runtimeHint()
        assertFalse(hint, "latest message" in hint)
    }

    private fun List<com.orbit.assistant.core.model.Message>.runtimeHint(): String =
        flatMap { it.parts }.filterIsInstance<Part.Text>().last { ContextBuilder.kindOf(it.text) == ContextKind.RuntimeState }.text

    @Test fun blockedScreenSaysItCouldNotBeCaptured() = runBlocking {
        val model = FakeModel(answerReply("\u597d"))
        val goal = UserScreenMessage.compose("s2", "")
        loop(model, goal, vision = true).run(goal)
        val msgs = model.requests.first().withoutRuntime()
        val said = msgs.first { it.author == com.orbit.assistant.core.model.Author.User }
        assertTrue((said.parts.single() as Part.Text).text.contains("does not allow screenshots"))
        assertTrue(ContextBuilder.bodyOf(msgs[msgs.indexOf(said) + 1])!!.contains("did not allow screenshots"))
    }

    @Test fun earlierScreensCollapseToOneLine() = runBlocking {
        val model = FakeModel(answerReply("\u597d"))
        val prior = listOf(Turn(UserScreenMessage.compose("s1", "\u770b\u770b\u8fd9\u4e2a"), "\u5979\u5728\u63d0\u9192\u4f60", "succeeded"))
        loop(model, "\u90a3\u6211\u600e\u4e48\u56de", prior = prior).run("\u90a3\u6211\u600e\u4e48\u56de", prior)
        val first = model.requests.first().withoutRuntime().first().plainText()
        assertTrue(first.startsWith(Conversation.HEADER))
        assertTrue(first.contains("(Screen s1 the user sent earlier: \u804a\u5929, Oct 28 04:02; the screen begins with \u300c\u5468\u516d\u90a3\u4e2a\u805a\u4f1a\u4f60\u8fd8\u53bb\u5417 \u5e94\u8be5\u53bb\u5427,\u600e\u4e48\u4e86\u300d) \u770b\u770b\u8fd9\u4e2a"))
        assertFalse(first.contains("[[screen:"))
        // \u4e4b\u524d\u51e0\u8f6e\u91cc\u6709\u5c4f\u5e55:\u80fd\u6309\u7f16\u53f7\u56de\u770b
        assertTrue(model.offeredTools.first().contains("view_user_screen"))
    }

    @Test fun noScreenNoTool() = runBlocking {
        val model = FakeModel(answerReply("\u597d"))
        loop(model, "\u770b\u770b\u5929\u6c14").run("\u770b\u770b\u5929\u6c14")
        assertFalse(model.offeredTools.first().contains("view_user_screen"))
    }

    // \u53ea\u53d1\u4e86\u5c4f\u5e55:\u6ca1\u6709\u8bdd\u53ef\u5224,\u4e0d\u95ee\u610f\u56fe\u5224\u65ad,\u63d0\u8bae\u7684\u8c03\u7528\u7167\u5e38\u505a
    @Test fun screenWithoutWordsSkipsIntentGate() = runBlocking {
        val main = FakeModel(ModelReply(listOf(Part.ToolCall("c1", "phone_list_apps", "{}")), StopReason.ToolUse, null), answerReply("\u597d"))
        val judge = FakeModel(answerReply("DISCUSS"))
        val events = mutableListOf<RunEvent>()
        val goal = UserScreenMessage.compose("s1", "")
        loop(main, goal, judge = judge, events = events).run(goal)
        assertTrue(judge.requests.isEmpty())
        assertTrue(events.any { it is RunEvent.ToolResult && it.tool == "phone_list_apps" })
    }

    @Test fun viewUserScreenReturnsTextAndImage() = runBlocking {
        val main = FakeModel(ModelReply(listOf(Part.ToolCall("c1", "view_user_screen", """{"id":"s1"}""")), StopReason.ToolUse, null), answerReply("\u597d"))
        val goal = UserScreenMessage.compose("s1", "")
        loop(main, goal, vision = true).run(goal)
        val result = main.requests[1].last { it.parts.any { p -> p is Part.ToolResult } }.parts.filterIsInstance<Part.ToolResult>().single()
        assertTrue(result.content.contains("\u5468\u516d\u90a3\u4e2a\u805a\u4f1a\u4f60\u8fd8\u53bb\u5417"))
        assertTrue(result.content.contains("\"imageAttached\":true"))
    }
}
