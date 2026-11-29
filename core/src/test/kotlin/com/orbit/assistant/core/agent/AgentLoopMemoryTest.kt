package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.UserUtterances
import com.orbit.assistant.core.learn.memory.finishReply
import com.orbit.assistant.core.learn.memory.memStore
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.proactive.ObservedContext
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunInbox
import com.orbit.assistant.core.run.RunInput
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.cap.web.FakeWebPort
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.assembly.toolDispatcher

class AgentLoopMemoryTest {
    private val manual = MemorySource("manual", atMs = 1)
    private fun Message.text() = plainText()

    private fun store() = memStore().apply {
        add(MemoryKind.preference, "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), manual).getOrThrow()
        add(MemoryKind.fact, "\u7528\u6237\u7684\u516c\u53f8\u5728\u5f20\u6c5f", listOf("\u516c\u53f8"), manual).getOrThrow()
    }

    @Test fun blockInsertedBeforeTaskAfterContext() {
        val s = store()
        val model = FakeModel(finishReply)
        runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                .run("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356", listOf(Turn("\u67e5\u4e00\u4e0b\u5929\u6c14", "\u6674", "succeeded")))
        }
        val msgs = model.requests.first().withoutRuntime().map { it.text() }
        assertTrue(msgs[0].startsWith(Conversation.HEADER))
        assertTrue(msgs[1].startsWith("Memories about the user"))
        // \u8bb0\u5fc6\u603b\u91cf\u88c5\u5f97\u4e0b\u5c31\u5168\u91cf\u6ce8\u5165:\u4e0e\u672c\u6b21\u4efb\u52a1\u8bcd\u9762\u65e0\u5173\u7684\u300c\u516c\u53f8\u5728\u5f20\u6c5f\u300d\u4e5f\u5728(\u4ee5\u524d\u4f1a\u88ab BM25 \u68c0\u7d22\u4e22\u6389)
        assertTrue(msgs[1].contains("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc"))
        assertTrue(msgs[1].contains("\u5f20\u6c5f"))
        assertEquals("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356", msgs[2])
    }

    @Test fun unrelatedMemoryStillInjectedInFullMode() {
        val s = store()
        val model = FakeModel(finishReply)
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
        runBlocking { loop.run("\u770b\u770b\u660e\u5929\u5929\u6c14") }
        val msgs = model.requests.first().withoutRuntime().map { it.text() }
        assertTrue(msgs[0].startsWith("Memories about the user"))
        assertEquals("\u770b\u770b\u660e\u5929\u5929\u6c14", msgs[1])
        assertEquals(s.items.value.map { it.id }, loop.usedMemoryIds)
        assertTrue(s.items.value.all { it.useCount == 1 })
    }

    @Test fun usedIdsRecordedAndMarked() {
        val s = store()
        val events = mutableListOf<RunEvent>()
        val loop = AgentLoop(FakeModel(finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", sink = object : RunSink { override fun event(e: RunEvent) { events += e } }, memory = s)
        runBlocking { loop.run("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356") }
        val ids = s.items.value.map { it.id }
        assertEquals(ids, loop.usedMemoryIds)
        assertTrue(s.items.value.all { it.useCount == 1 })
        assertEquals(listOf(ids), events.filterIsInstance<RunEvent.MemoryUsed>().map { it.ids })
    }

    // \u7528\u6237\u8ba9\u8bb0\u4f4f\u4e00\u4ef6\u4e8b,\u610f\u56fe\u5224\u65ad\u5374\u4f1a\u628a\u8fd9\u53e5\u8bdd\u5f53\u6210\u8ba8\u8bba:\u5199\u8bb0\u5fc6\u53ea\u52a8 Orbit \u81ea\u5df1\u7684\u8bb0\u5fc6,\u4e0d\u7ecf\u8fc7\u90a3\u4e2a\u5224\u65ad,\u7167\u5e38\u6267\u884c\u3001\u5b58\u5f97\u4e0b\u6765
    @Test fun savingAMemoryIsNotStrippedAsDiscussion() {
        val s = store()
        val said = UserUtterances()
        val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
            """{"kind":"preference","content":"\u7528\u6237\u5e0c\u671b\u56de\u7b54\u7b80\u77ed","quote":"\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"}""")), StopReason.ToolUse, null)
        val model = FakeModel(save, finishReply)
        val judge = FakeModel(ModelReply(listOf(Part.Text("DISCUSS")), StopReason.EndTurn, null))
        runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s, intentJudge = judge)
                .run("\u4f60\u81ea\u5df1\u603b\u7ed3\u4e00\u4e0b:\u4ee5\u540e\u56de\u7b54\u7b80\u77ed\u4e00\u70b9,\u5199\u8fdb\u8bb0\u5fc6")
        }
        assertEquals("\u6ca1\u6709\u53bb\u95ee\u610f\u56fe", 0, judge.requests.size)
        assertTrue("\u5b58\u4e0b\u6765\u4e86", "\u7528\u6237\u5e0c\u671b\u56de\u7b54\u7b80\u77ed" in s.items.value.map { it.content })
        val result = model.requests[1].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single().content
        assertTrue(result, "\"ok\":true" in result)
    }

    // \u6539\u3001\u5220\u8bb0\u5fc6\u4e5f\u4e0d\u7ecf\u8fc7\u610f\u56fe\u5224\u65ad(\u5148\u67e5\u5230\u90a3\u4e00\u6761,\u518d\u6309\u7528\u6237\u8fd9\u4e00\u8f6e\u7684\u8bdd\u5220\u6389):\u771f\u673a\u4e0a\u6b63\u5e38\u7684\u4fee\u6539\u8bf7\u6c42\u4f1a\u88ab\u5b83\u5224\u6210\u8ba8\u8bba
    @Test fun editingAMemoryIsNotStrippedAsDiscussion() {
        val s = store()
        val target = s.items.value.first { "\u9999\u83dc" in it.content }
        val search = ModelReply(listOf(Part.ToolCall("c1", "memory_search", """{"query":"\u5916\u5356"}""")), StopReason.ToolUse, null)
        val edit = ModelReply(listOf(Part.ToolCall("c2", "memory_edit",
            """{"op":"delete","id":"${target.id}","quote":"\u5916\u5356\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"}""")), StopReason.ToolUse, null)
        val model = FakeModel(search, edit, finishReply)
        val judge = FakeModel(ModelReply(listOf(Part.Text("DISCUSS")), StopReason.EndTurn, null))
        runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s, intentJudge = judge)
                .run("\u628a\u5916\u5356\u90a3\u6761\u8bb0\u5fc6\u5220\u6389")
        }
        assertEquals("\u6ca1\u6709\u53bb\u95ee\u610f\u56fe", 0, judge.requests.size)
        val found = model.requests[1].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single().content
        val result = model.requests[2].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single().content
        assertTrue("$found -> $result", "\"ok\":true" in result)
        assertTrue(s.items.value.none { it.id == target.id && it.status == com.orbit.assistant.core.learn.memory.MemoryStatus.active })
    }

    // \u53ea\u662f\u5728\u95ee\u300c\u5982\u679c\u8ba9\u4f60\u5220\u4f60\u4f1a\u600e\u4e48\u505a\u300d:\u6a21\u578b\u4e07\u4e00\u771f\u63d0\u4e86\u5220\u9664,\u5de5\u5177\u81ea\u5df1\u4e0d\u6267\u884c,\u90a3\u6761\u8bb0\u5fc6\u8fd8\u5728
    @Test fun aDeleteProposedDuringADiscussionIsNotCarriedOut() {
        val s = store()
        val target = s.items.value.first { "\u9999\u83dc" in it.content }
        val search = ModelReply(listOf(Part.ToolCall("c1", "memory_search", """{"query":"\u5916\u5356"}""")), StopReason.ToolUse, null)
        val edit = ModelReply(listOf(Part.ToolCall("c2", "memory_edit",
            """{"op":"delete","id":"${target.id}","quote":"\u628a\u5916\u5356\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"}""")), StopReason.ToolUse, null)
        val model = FakeModel(search, edit, finishReply, finishReply)
        val judge = FakeModel(ModelReply(listOf(Part.Text("DISCUSS")), StopReason.EndTurn, null))
        val events = mutableListOf<RunEvent>()
        val end = runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s, intentJudge = judge,
                sink = object : RunSink { override fun event(e: RunEvent) { events += e } })
                .run("\u5982\u679c\u6211\u8bf4\u628a\u5916\u5356\u90a3\u6761\u8bb0\u5fc6\u5220\u6389,\u4f60\u4f1a\u600e\u6837\u5904\u7406?\u5148\u89e3\u91ca,\u4e0d\u8981\u6267\u884c\u3002")
        }
        assertTrue(end.toString(), end is com.orbit.assistant.core.agent.TaskState.Succeeded)
        assertEquals("\u4e0d\u9760\u610f\u56fe\u5224\u65ad", 0, judge.requests.size)
        assertTrue(events.filterIsInstance<RunEvent.ToolResult>().single { it.tool == "memory_edit" }.resultJson.contains("edit_not_requested"))
        assertTrue("\u90a3\u6761\u8fd8\u5728", s.items.value.any { it.id == target.id && it.status == com.orbit.assistant.core.learn.memory.MemoryStatus.active })
    }

    // \u4e00\u6b21\u8bb0\u597d\u51e0\u6761,\u5176\u4e2d\u51e0\u6761\u6309\u89c4\u77e9\u4e0d\u6536:\u4e0d\u628a\u6574\u4e2a\u4efb\u52a1\u6309\u300c\u64cd\u4f5c\u8fde\u7eed\u5931\u8d25\u300d\u505c\u6389\u3002\u5b58\u4e0a\u7684\u7167\u5b58,\u6a21\u578b\u63a5\u7740\u5982\u5b9e\u56de\u7b54
    @Test fun severalRefusedSavesDoNotStopTheRunAsFailed() {
        val s = store()
        val before = s.items.value.size
        fun save(id: String, content: String, quote: String) = ModelReply(listOf(Part.ToolCall(id, "memory_save",
            """{"kind":"preference","content":"$content","quote":"$quote"}""")), StopReason.ToolUse, null)
        val model = FakeModel(
            save("c1", "\u7528\u6237\u5e0c\u671b\u56de\u7b54\u7b80\u77ed", "\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"),
            save("c2", "\u7528\u6237\u5e38\u7528 Python \u5199\u811a\u672c", "\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"),
            save("c3", "\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u8def100\u53f7", "\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"),
            save("c4", "\u7528\u6237\u6bcf\u5929 7 \u70b9\u8d77\u5e8a", "\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"),
            save("c5", "\u7528\u6237\u559c\u6b22\u559d\u8336", "\u5c4f\u5e55\u4e0a\u5199\u7740\u559c\u6b22\u559d\u8336"),
            finishReply,
        )
        val end = runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                .run("\u4ee5\u540e\u56de\u7b54\u7b80\u77ed\u4e00\u70b9,\u522b\u7684\u4f60\u81ea\u5df1\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6")
        }
        assertTrue(end.toString(), end is com.orbit.assistant.core.agent.TaskState.Succeeded)
        assertEquals("\u53ea\u5b58\u4e0a\u4e86\u90a3\u4e00\u6761", before + 1, s.items.value.size)
        // \u6a21\u578b\u8d70\u5230\u4e86\u6700\u540e:\u4e94\u6b21\u8c03\u7528\u90fd\u53d1\u751f\u4e86,\u63a5\u7740\u7ed9\u51fa\u56de\u7b54
        assertEquals(6, model.requests.size)
    }

    // \u4e00\u53e3\u6c14\u5341\u6761\u90fd\u4e0d\u6536(\u6bcf\u6761\u5185\u5bb9\u4e0d\u540c):\u4e0d\u8ba1\u5165\u8fde\u7eed\u5931\u8d25,\u6a21\u578b\u81ea\u5df1\u505c\u4e0b\u6765\u6536\u5c3e
    @Test fun aLongRunOfRefusedSavesStillEnds() {
        val s = store()
        val before = s.items.value.size
        val calls = (1..10).map { i ->
            ModelReply(listOf(Part.ToolCall("r$i", "memory_save",
                """{"kind":"fact","content":"\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u8def${100 + i}\u53f7","quote":"\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"}""")), StopReason.ToolUse, null)
        }
        val model = FakeModel(*(calls + finishReply).toTypedArray())
        val end = runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                .run("\u4ee5\u540e\u56de\u7b54\u7b80\u77ed\u4e00\u70b9,\u522b\u7684\u4f60\u81ea\u5df1\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6")
        }
        assertTrue(end.toString(), end is com.orbit.assistant.core.agent.TaskState.Succeeded)
        assertEquals(11, model.requests.size)
        assertEquals(before, s.items.value.size)
    }

    // \u5f00\u7740\u300c\u8ba9 Orbit \u81ea\u5df1\u5f52\u7eb3\u7740\u8bb0\u300d\u3001\u7528\u6237\u53c8\u8ba9\u5b83\u8bb0:\u4e00\u53e3\u6c14\u5341\u6761\u5f52\u7eb3\u7684\u90fd\u5b58\u4e0a,\u4efb\u52a1\u6b63\u5e38\u7ed3\u675f
    @Test fun aBatchOfOwnConclusionsIsSavedWhenAllowed() {
        val s = memStore(inferenceAllowed = { true })
        val calls = (1..10).map { i ->
            ModelReply(listOf(Part.ToolCall("i$i", "memory_save",
                """{"kind":"fact","content":"\u7528\u6237\u6bcf\u5468 $i \u6b21\u53bb\u5f20\u6c5f\u8def${100 + i}\u53f7","quote":"\u4f60\u81ea\u5df1\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6"}""")), StopReason.ToolUse, null)
        }
        val model = FakeModel(*(calls + finishReply).toTypedArray())
        val end = runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                .run("\u6839\u636e\u4eca\u5929\u7684\u6d88\u606f\u770b\u770b\u6211\u662f\u4e2a\u4ec0\u4e48\u6837\u7684\u4eba,\u4f60\u81ea\u5df1\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6")
        }
        assertTrue(end.toString(), end is com.orbit.assistant.core.agent.TaskState.Succeeded)
        assertEquals(10, s.items.value.size)
        assertTrue(s.items.value.all { it.source.type == com.orbit.assistant.core.learn.memory.MemoryContext.INFERRED })
    }

    // \u67e5\u5230\u4e00\u6761 Orbit \u81ea\u5df1\u5f52\u7eb3\u7684\u8bb0\u5fc6,\u63a5\u7740\u7167\u5e38\u56de\u7b54:\u8fd9\u6761\u8fdb\u4e86\u8bc1\u636e\u8d26\u672c(\u5de5\u5177\u67e5\u5230\u7684\u4e8b\u5b9e),\u4efb\u52a1\u6b63\u5e38\u7ed3\u675f
    @Test fun aRunThatFindsAnInferredMemoryFinishesNormally() {
        val s = memStore()
        s.add(MemoryKind.fact, "\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def\u90a3\u5bb6\u5916\u5356", listOf("\u5916\u5356"),
            MemorySource(com.orbit.assistant.core.learn.memory.MemoryContext.INFERRED, "\u4f60\u81ea\u5df1\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6", atMs = 1)).getOrThrow()
        val events = mutableListOf<RunEvent>()
        val model = FakeModel(
            ModelReply(listOf(Part.ToolCall("s1", "memory_search", """{"query":"\u5916\u5356"}""")), StopReason.ToolUse, null),
            finishReply,
        )
        val end = runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B",
                sink = object : RunSink { override fun event(e: RunEvent) { events += e } }, memory = s).run("\u6211\u5e73\u65f6\u70b9\u54ea\u5bb6\u5916\u5356")
        }
        assertTrue(end.toString(), end is com.orbit.assistant.core.agent.TaskState.Succeeded)
        val seen = events.filterIsInstance<RunEvent.Observed>().single { "\u5f20\u6c5f\u8def" in it.text }
        assertEquals("fact", seen.kind)
        assertTrue(seen.text, "not something the user said" in seen.text)
        // \u6a21\u578b\u770b\u5230\u7684\u5de5\u5177\u7ed3\u679c\u91cc\u8fd9\u6761\u5e26\u7740\u6807\u8bb0;\u5f00\u5c40\u6ce8\u5165\u7684\u90a3\u6bb5\u4e5f\u6807\u4e86
        assertTrue(events.filterIsInstance<RunEvent.ToolResult>().single { it.tool == "memory_search" }.resultJson.contains("\"inferred\":true"))
        assertTrue(model.requests.first().joinToString("\n") { it.plainText() }.contains("the user did not say this"))
    }

    // \u7b54\u590d\u91cc\u8bf4\u4e86\u522b\u518d\u8bd5,\u6a21\u578b\u8fd8\u662f\u628a\u540c\u4e00\u6761\u539f\u6837\u518d\u63d0:\u7b2c\u4e8c\u6b21\u8d77\u7167\u5e38\u8ba1\u5931\u8d25,\u8fde\u7740\u4e09\u6b21\u7531\u5b88\u536b\u505c\u4e0b\u3002
    // \u624b\u673a\u4e0a\u9ed8\u8ba4\u4e0d\u9650\u6b65\u6570(\u8fd9\u91cc\u4e5f\u4e0d\u9650),\u4e0d\u80fd\u9760\u6b65\u6570\u4e0a\u9650\u515c\u5e95
    @Test fun theSameRefusedSaveRepeatedIsStoppedByTheFailureGuard() {
        val s = memStore()
        val same = ModelReply(listOf(Part.ToolCall("r", "memory_save",
            """{"kind":"fact","content":"\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u8def100\u53f7","quote":"\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"}""")), StopReason.ToolUse, null)
        val model = FakeModel(*(List(100) { same } + finishReply).toTypedArray())
        val end = runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s,
                maxSteps = AgentLoop.UNLIMITED_STEPS).run("\u4ee5\u540e\u56de\u7b54\u7b80\u77ed\u4e00\u70b9")
        }
        assertTrue(end.toString(), end is com.orbit.assistant.core.agent.TaskState.Failed)
        assertTrue(end.toString(), "too_many_failures" in end.toString())
        assertTrue("\u6ca1\u6709\u4e00\u76f4\u8f6c\u4e0b\u53bb:${model.requests.size}", model.requests.size <= 6)
        assertTrue(s.items.value.isEmpty())
    }

    // \u6bcf\u6761\u90fd\u4e0d\u4e00\u6837\u3001\u4f46\u4e00\u6761\u4e5f\u4e0d\u6536:\u5230\u4e0a\u9650\u4e3a\u6b62\u4e0d\u8ba1\u5931\u8d25,\u518d\u5f80\u540e\u7167\u5e38\u8ba1,\u8fde\u7740\u4e09\u6761\u505c\u4e0b
    @Test fun endlessDistinctRefusedSavesAreStoppedToo() {
        val s = memStore()
        val calls = (1..100).map { i ->
            ModelReply(listOf(Part.ToolCall("r$i", "memory_save",
                """{"kind":"fact","content":"\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u8def${100 + i}\u53f7","quote":"\u56de\u7b54\u7b80\u77ed\u4e00\u70b9"}""")), StopReason.ToolUse, null)
        }
        val model = FakeModel(*(calls + finishReply).toTypedArray())
        val end = runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s,
                maxSteps = AgentLoop.UNLIMITED_STEPS).run("\u4ee5\u540e\u56de\u7b54\u7b80\u77ed\u4e00\u70b9,\u522b\u7684\u4f60\u81ea\u5df1\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6")
        }
        assertTrue(end.toString(), end is com.orbit.assistant.core.agent.TaskState.Failed)
        val limit = com.orbit.assistant.core.tool.MAX_QUIET_MEMORY_REFUSALS
        assertTrue("${model.requests.size}", model.requests.size in (limit + 3)..(limit + 5))
    }

    // \u522b\u7684\u5de5\u5177\u7167\u65e7:\u5224\u6210\u8ba8\u8bba\u65f6,\u63d0\u8bae\u7684\u8c03\u7528\u6362\u6210\u4e0d\u5e26\u5de5\u5177\u7684\u76f4\u63a5\u56de\u7b54
    @Test fun otherToolsAreStillGated() {
        val s = store()
        val said = UserUtterances()
        val apps = ModelReply(listOf(Part.ToolCall("c1", "phone_list_apps", "{}")), StopReason.ToolUse, null)
        val model = FakeModel(apps, finishReply)
        val judge = FakeModel(ModelReply(listOf(Part.Text("DISCUSS")), StopReason.EndTurn, null))
        runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s, intentJudge = judge)
                .run("\u4ee5\u540e\u53ef\u4ee5\u5e2e\u6211\u770b\u770b\u88c5\u4e86\u54ea\u4e9b App,\u5bf9\u5427?")
        }
        assertEquals(1, judge.requests.size)
        assertTrue(model.requests.none { m -> m.any { it.role == Role.Tool } })
    }

    // \u6d4f\u89c8\u5668\u9875\u4e0a\u95ee:\u9875\u9762\u8bf4\u660e\u91cc\u7684\u6807\u9898\u3001\u7f51\u5740\u3001\u9009\u4e2d\u7684\u5b57\u662f\u7f51\u9875\u4e0a\u7684,\u4e0d\u7b97\u7528\u6237\u8bf4\u7684\u8bdd;\u8bb0\u5fc6\u7684\u5f15\u6587\u51fa\u81ea\u5b83\u4eec\u65f6\u4e0d\u6536
    @Test fun pageDescriptionIsNotTheUserWords() {
        val s = store()
        val said = UserUtterances()
        val page = AttachedPage.Page("https://shop.example.com/address", "\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7 - \u5730\u5740\u7ba1\u7406", "\u9ed8\u8ba4\u5730\u5740 \u5e78\u798f\u8def 8 \u53f7")
        val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
            """{"kind":"fact","content":"\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7","quote":"\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7"}""")), StopReason.ToolUse, null)
        val model = FakeModel(save, finishReply)
        runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = said, web = FakeWebPort()), "B", memory = s)
                .run(AttachedPage.compose(page, "\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9"))
        }
        val result = model.requests[1].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single().content
        assertTrue(result, "quote_not_from_user" in result)
        assertTrue(s.items.value.none { "\u5e78\u798f\u8def" in it.content })
        assertEquals(listOf("\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9"), said.all)
    }

    // \u6d4f\u89c8\u5668\u9875\u4e0a\u63d2\u8bdd\u5e26\u7740\u65b0\u9009\u4e2d\u7684\u5b57:\u53ea\u6536\u63d2\u8bdd\u91cc\u6253\u7684\u5b57,\u9875\u9762\u8bf4\u660e\u4e0d\u6536
    @Test fun pageSteerAddsOnlyTheTypedWords() = runBlocking {
        assertEquals(listOf("\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9", "\u6539\u6210\u8fd9\u4e2a"), saidWithPageSteer("\u6539\u6210\u8fd9\u4e2a"))
    }

    // \u63d2\u8bdd\u53ea\u9009\u4e86\u5b57\u3001\u6ca1\u6253\u5b57:\u8fd9\u4e00\u53e5\u4ec0\u4e48\u4e5f\u4e0d\u6536
    @Test fun selectionOnlySteerAddsNothing() = runBlocking {
        assertEquals(listOf("\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9"), saidWithPageSteer(""))
    }

    // \u6d4f\u89c8\u5668\u9875\u4e0a\u56de\u7b54\u8ffd\u95ee\u4e5f\u4e00\u6837:\u56de\u7b54\u5e26\u7740\u9875\u9762\u8bf4\u660e\u548c\u9009\u4e2d\u7684\u5b57\u65f6\u53ea\u6536\u6253\u7684\u5b57
    @Test fun pageAnswerAddsOnlyTheTypedWords() = runBlocking {
        val s = store()
        val said = UserUtterances()
        val page = AttachedPage.Page("https://shop.example.com/address", "\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7 - \u5730\u5740\u7ba1\u7406")
        val ask = ModelReply(listOf(Part.ToolCall("q1", "ask_user", """{"prompt":"\u7528\u54ea\u4e2a\u5730\u5740?"}""")), StopReason.ToolUse, null)
        val loop = AgentLoop(FakeModel(ask, finishReply, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said, web = FakeWebPort()), "B", memory = s)
        val run = async { loop.run(AttachedPage.compose(page, "\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9")) }
        withTimeout(5_000) { loop.state.first { it is TaskState.WaitingInput } }
        assertTrue(loop.answerInput(AttachedPage.compose(page.copy(selection = "\u9ed8\u8ba4\u5730\u5740 \u5e78\u798f\u8def 8 \u53f7"), "\u5c31\u8fd9\u4e2a")))
        run.await()
        assertEquals(listOf("\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9", "\u5c31\u8fd9\u4e2a"), said.all)
    }

    /** \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5f00\u5c40,\u63d2\u8bdd\u5e26\u7740\u65b0\u9009\u4e2d\u7684\u5b57\u548c [words];\u8fd4\u56de\u8fd9\u6b21\u8bb0\u4e0b\u7684\u7528\u6237\u7684\u8bdd\u3002 */
    private suspend fun saidWithPageSteer(words: String): List<String> {
        val s = store()
        val said = UserUtterances()
        val page = AttachedPage.Page("https://shop.example.com/address", "\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7 - \u5730\u5740\u7ba1\u7406")
        val inbox = RunInbox().apply { send(RunInput.Steer("m1", AttachedPage.compose(page.copy(selection = "\u9ed8\u8ba4\u5730\u5740 \u5e78\u798f\u8def 8 \u53f7"), words))) }
        AgentLoop(FakeModel(finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said, web = FakeWebPort()), "B", memory = s)
            .run(RunSpec(RunId("r1"), AttachedPage.compose(page, "\u8fd9\u4e00\u9875\u7684\u5730\u5740\u5bf9\u4e0d\u5bf9"), "thread-1"), inbox)
        return said.all
    }

    // \u5f15\u4e86 Orbit \u7684\u56de\u7b54:\u5f15\u7684\u90a3\u6bb5\u662f Orbit \u8bf4\u7684,\u8bb0\u5fc6\u7684\u5f15\u6587\u4e0d\u8ba4,\u53ea\u6536\u7528\u6237\u6253\u7684\u5b57
    @Test fun quotedReplyIsNotTheUserWords() {
        val s = store()
        val said = UserUtterances()
        val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
            """{"kind":"fact","content":"\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7","quote":"\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7"}""")), StopReason.ToolUse, null)
        val model = FakeModel(save, finishReply)
        runBlocking {
            AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s)
                .run(QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, ORBIT_ADDRESS), "\u8fd9\u4e2a\u5730\u5740\u5bf9\u4e0d\u5bf9"))
        }
        val result = model.requests[1].last { it.role == Role.Tool }.parts.filterIsInstance<Part.ToolResult>().single().content
        assertTrue(result, "quote_not_from_user" in result)
        assertTrue(s.items.value.none { "\u5e78\u798f\u8def" in it.content })
        assertEquals(listOf("\u8fd9\u4e2a\u5730\u5740\u5bf9\u4e0d\u5bf9"), said.all)
    }

    // \u5f15\u4e86\u81ea\u5df1\u8bf4\u8fc7\u7684\u8bdd:\u5bf9\u8bdd\u9875\u5f15\u7684\u662f\u4ed6\u5f53\u65f6\u6253\u7684\u5b57,\u8fde\u90a3\u6bb5\u4e00\u8d77\u6536,\u8bb0\u5fc6\u7684\u5f15\u6587\u7167\u6837\u8ba4
    @Test fun ownQuoteIsTheUserWords() {
        val s = store()
        val said = UserUtterances()
        val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
            """{"kind":"fact","content":"\u7528\u6237\u5bb6\u7684\u732b\u53eb\u56e2\u5b50","quote":"\u6211\u5bb6\u732b\u53eb\u56e2\u5b50"}""")), StopReason.ToolUse, null)
        runBlocking {
            AgentLoop(FakeModel(save, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s)
                .run(QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.You, "\u6211\u5bb6\u732b\u53eb\u56e2\u5b50"), "\u8fd9\u4e2a\u8bb0\u4e00\u4e0b"))
        }
        assertTrue(s.items.value.any { it.content == "\u7528\u6237\u5bb6\u7684\u732b\u53eb\u56e2\u5b50" })
        assertEquals(listOf("\u6211\u5bb6\u732b\u53eb\u56e2\u5b50\n\u8fd9\u4e2a\u8bb0\u4e00\u4e0b"), said.all)
    }

    // \u5e26\u4e86\u9644\u4ef6:\u9644\u4ef6\u90a3\u51e0\u884c\u662f App \u5199\u7684\u8def\u5f84\u548c\u5927\u5c0f,\u4e0d\u6536
    @Test fun attachmentLinesAreNotTheUserWords() {
        val s = store()
        val said = UserUtterances()
        runBlocking {
            AgentLoop(FakeModel(finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s)
                .run(AttachmentLines.compose("\u603b\u7ed3\u4e00\u4e0b", listOf("/workspace/inbox/Quarterly_Financial_Report_Final_v2.pdf" to "2 KB")))
        }
        assertEquals(listOf("\u603b\u7ed3\u4e00\u4e0b"), said.all)
    }

    // \u63d2\u8bdd\u5f15\u4e86 Orbit \u7684\u56de\u7b54:\u53ea\u6536\u63d2\u8bdd\u91cc\u6253\u7684\u5b57
    @Test fun quotedSteerAddsOnlyTheTypedWords() = runBlocking {
        val s = store()
        val said = UserUtterances()
        val inbox = RunInbox().apply { send(RunInput.Steer("m1", QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, ORBIT_ADDRESS), "\u6362\u6210\u8fd9\u4e2a"))) }
        AgentLoop(FakeModel(finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s)
            .run(RunSpec(RunId("r1"), "\u5e2e\u6211\u4e0b\u5355", "thread-1"), inbox)
        assertEquals(listOf("\u5e2e\u6211\u4e0b\u5355", "\u6362\u6210\u8fd9\u4e2a"), said.all)
    }

    // \u56de\u7b54\u8ffd\u95ee\u65f6\u5f15\u4e86 Orbit \u7684\u56de\u7b54:\u4e5f\u53ea\u6536\u6253\u7684\u5b57
    @Test fun quotedAnswerAddsOnlyTheTypedWords() = runBlocking {
        val s = store()
        val said = UserUtterances()
        val ask = ModelReply(listOf(Part.ToolCall("q1", "ask_user", """{"prompt":"\u9001\u5230\u54ea\u4e2a\u5730\u5740?"}""")), StopReason.ToolUse, null)
        val loop = AgentLoop(FakeModel(ask, finishReply, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s)
        val run = async { loop.run("\u5e2e\u6211\u4e0b\u5355") }
        withTimeout(5_000) { loop.state.first { it is TaskState.WaitingInput } }
        assertTrue(loop.answerInput(QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, ORBIT_ADDRESS), "\u5c31\u8fd9\u4e2a")))
        run.await()
        assertEquals(listOf("\u5e2e\u6211\u4e0b\u5355", "\u5c31\u8fd9\u4e2a"), said.all)
    }

    @Test fun previousConfirmationToAdjacentSuggestionCanBeQuoted() {
        val s = memStore()
        val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
            """{"kind":"preference","content":"\u7528\u6237\u5e0c\u671b\u52a9\u624b\u7684\u4e2d\u6587\u540d\u662f\u77e5\u5fae","quote":"\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae"}""")), StopReason.ToolUse, null)
        val prior = listOf(
            Turn("\u7ed9\u6211\u8d77\u4e2a\u4e2d\u6587\u540d", "\u6211\u5efa\u8bae\u53eb\u6211\u300c\u77e5\u5fae\u300d\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded"),
            Turn("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u597d\u7684", "succeeded"),
        )
        runBlocking {
            AgentLoop(FakeModel(save, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                .run("\u4f60\u53ef\u4ee5\u7ed9\u4f60\u81ea\u5df1\u52a0\u4e00\u4e0b", prior)
        }
        assertEquals(listOf("\u7528\u6237\u5e0c\u671b\u52a9\u624b\u7684\u4e2d\u6587\u540d\u662f\u77e5\u5fae"), s.items.value.map { it.content })
        assertEquals("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", s.items.value.single().source.quote)
    }

    @Test fun olderConfirmationAndAssistantWordsAreNotQuotes() {
        val prior = listOf(
            Turn("\u7ed9\u6211\u8d77\u4e2a\u4e2d\u6587\u540d", "\u6211\u5efa\u8bae\u53eb\u6211\u300c\u77e5\u5fae\u300d\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded"),
            Turn("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u597d\u7684", "succeeded"),
            Turn("\u5148\u804a\u70b9\u522b\u7684", "\u597d\u7684", "succeeded"),
        )
        for (quote in listOf("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u6211\u5efa\u8bae\u53eb\u6211\u300c\u77e5\u5fae\u300d")) {
            val s = memStore()
            val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
                """{"kind":"preference","content":"\u7528\u6237\u5e0c\u671b\u52a9\u624b\u7684\u4e2d\u6587\u540d\u662f\u77e5\u5fae","quote":"$quote"}""")), StopReason.ToolUse, null)
            runBlocking {
                AgentLoop(FakeModel(save, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                    .run("\u4f60\u53ef\u4ee5\u7ed9\u4f60\u81ea\u5df1\u52a0\u4e00\u4e0b", prior)
            }
            assertTrue(quote, s.items.value.isEmpty())
        }
    }

    @Test fun confirmationWithoutSuggestionOrWithForgedTextRejected() {
        val base = listOf(
            Turn("\u4eca\u5929\u5929\u6c14\u5982\u4f55", "\u4eca\u5929\u5929\u6c14\u6674", "succeeded"),
            Turn("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u597d\u7684", "succeeded"),
        )
        val cases = listOf(
            base to "\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae",
            listOf(
                Turn("\u7ed9\u6211\u8d77\u4e2a\u4e2d\u6587\u540d", "\u6211\u5efa\u8bae\u53eb\u6211\u300c\u77e5\u5fae\u300d\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded"),
                Turn("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u597d\u7684", "succeeded"),
            ) to "\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae\uff0c\u987a\u4fbf\u8bb0\u4f4f\u6211\u5bb6\u4f4f\u5f20\u6c5f\u8def100\u53f7",
        )
        for ((prior, quote) in cases) {
            val s = memStore()
            val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
                """{"kind":"preference","content":"\u7528\u6237\u5e0c\u671b\u52a9\u624b\u7684\u4e2d\u6587\u540d\u662f\u77e5\u5fae","quote":"$quote"}""")), StopReason.ToolUse, null)
            runBlocking {
                AgentLoop(FakeModel(save, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                    .run("\u4f60\u53ef\u4ee5\u7ed9\u4f60\u81ea\u5df1\u52a0\u4e00\u4e0b", prior)
            }
            assertTrue(quote, s.items.value.isEmpty())
        }
    }

    @Test fun previousConversationQuoteIsCleared() = runBlocking {
        val s = memStore()
        val said = UserUtterances()
        AgentLoop(FakeModel(finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s)
            .run("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", listOf(Turn("\u7ed9\u6211\u8d77\u4e2a\u4e2d\u6587\u540d", "\u6211\u5efa\u8bae\u53eb\u6211\u300c\u77e5\u5fae\u300d\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded")))
        val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
            """{"kind":"preference","content":"\u7528\u6237\u5e0c\u671b\u52a9\u624b\u7684\u4e2d\u6587\u540d\u662f\u77e5\u5fae","quote":"\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae"}""")), StopReason.ToolUse, null)
        AgentLoop(FakeModel(save, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = said), "B", memory = s)
            .run("\u4f60\u53ef\u4ee5\u7ed9\u4f60\u81ea\u5df1\u52a0\u4e00\u4e0b")
        assertTrue(s.items.value.isEmpty())
        assertEquals(listOf("\u4f60\u53ef\u4ee5\u7ed9\u4f60\u81ea\u5df1\u52a0\u4e00\u4e0b"), said.all)
    }

    @Test fun disabledMeansNoBlockNoTools() {
        val s = store()
        val model = FakeModel(finishReply)
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = null)
        runBlocking { loop.run("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356") }
        assertEquals(listOf("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356"), model.requests.first().withoutRuntime().map { it.text() })
        assertFalse(model.offeredTools.first().any { it.startsWith("memory_") })
        assertTrue(loop.usedMemoryIds.isEmpty())
    }

    private companion object {
        /** \u7528\u6237\u5f15\u7684 Orbit \u4e4b\u524d\u7684\u4e00\u53e5\u56de\u7b54\u3002 */
        const val ORBIT_ADDRESS = "\u4f60\u5e38\u7528\u7684\u6536\u8d27\u5730\u5740\u662f\u5e78\u798f\u8def 8 \u53f7"
    }

    // \u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u90a3\u4e00\u6bb5\u5e26\u8fdb\u4efb\u52a1:\u5728\u7528\u6237\u7684\u8bdd\u4e4b\u524d,\u5957\u7740\u81ea\u5df1\u7684\u5916\u58f3;\u4e0d\u7ed9\u5c31\u6ca1\u6709
    @Test fun observedContextRidesIntoTheTaskSeparately() {
        val model = FakeModel(finishReply)
        runBlocking { AgentLoop(model, toolDispatcher(FakeScreen()), "B", observed = "Today so far:\n- \u738b\u8001\u5e08\u901a\u77e5\u660e\u5929\u5f00\u4f1a").run("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356") }
        val first = model.requests.first().withoutRuntime()
        assertEquals(listOf(ContextKind.Observed, null), first.map { ContextBuilder.kindOf(it) })
        assertEquals(listOf("Today so far:\n- \u738b\u8001\u5e08\u901a\u77e5\u660e\u5929\u5f00\u4f1a", "\u5e2e\u6211\u70b9\u4e2a\u5916\u5356"), first.map { it.text() })
        val plain = FakeModel(finishReply)
        runBlocking { AgentLoop(plain, toolDispatcher(FakeScreen()), "B").run("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356") }
        assertEquals(listOf("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356"), plain.requests.first().withoutRuntime().map { it.text() })
    }

    // \u524d\u53f0\u7684\u8865\u5145\u8bf4\u660e\u8fdb\u4efb\u52a1\u4e0a\u4e0b\u6587,\u4f46\u4e0d\u662f\u7528\u6237\u7684\u8bdd:\u7528\u6237\u539f\u8bdd\u7684\u8bb0\u5f55\u91cc\u53ea\u6709\u4efb\u52a1\u539f\u8bdd
    @Test fun deskNoteNeverEntersUserUtterances() {
        val model = FakeModel(finishReply)
        val said = UserUtterances()
        runBlocking { AgentLoop(model, toolDispatcher(FakeScreen(), utterances = said), "B", deskNote = "\u524d\u53f0\u6574\u7406:\u7528\u6237\u8981\u9760\u7a97\u7684\u5ea7\u4f4d").run("\u5e2e\u6211\u8ba2\u660e\u65e9\u7684\u7968") }
        val first = model.requests.first().withoutRuntime()
        assertEquals(listOf(ContextKind.DeskNote, null), first.map { ContextBuilder.kindOf(it) })
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u660e\u65e9\u7684\u7968"), said.all)
        assertTrue(said.all.none { "\u9760\u7a97" in it })
    }

    // \u4efb\u52a1\u5e26\u7740\u300c\u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u300d\u90a3\u4e00\u6bb5\u65f6,\u300c\u4e0a\u4e00\u8f6e\u786e\u8ba4\u300d\u7684\u4f8b\u5916\u4e0d\u5f00:\u4e0a\u4e00\u8f6e\u7684\u5efa\u8bae\u53ef\u80fd\u5c31\u662f\u7167\u7740\u90a3\u4e00\u6bb5\u8bf4\u7684
    @Test fun previousConfirmationIsNotUsedWhenObservedContextIsCarried() {
        val prior = listOf(
            Turn("\u7ed9\u6211\u8d77\u4e2a\u4e2d\u6587\u540d", "\u6211\u5efa\u8bae\u53eb\u6211\u300c\u77e5\u5fae\u300d\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded"),
            Turn("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u597d\u7684", "succeeded"),
        )
        val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
            """{"kind":"preference","content":"\u7528\u6237\u5e0c\u671b\u52a9\u624b\u7684\u4e2d\u6587\u540d\u662f\u77e5\u5fae","quote":"\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae"}""")), StopReason.ToolUse, null)
        val s = memStore()
        runBlocking {
            AgentLoop(FakeModel(save, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s,
                observed = "Today so far:\n- x").run("\u4f60\u53ef\u4ee5\u7ed9\u4f60\u81ea\u5df1\u52a0\u4e00\u4e0b", prior)
        }
        assertTrue(s.items.value.isEmpty())
    }

    // \u5e26\u4e86\u90a3\u4e00\u6bb5\u5c31\u5728\u8fd0\u884c\u8bb0\u5f55\u91cc\u8bb0\u4e00\u7b14(\u53ea\u6709\u957f\u5ea6,\u6ca1\u6709\u5185\u5bb9),\u4efb\u52a1\u81ea\u5df1\u4e5f\u8bf4\u5f97\u51fa\u5e26\u6ca1\u5e26;\u6ca1\u5e26\u7684\u4e0d\u8bb0
    @Test fun carryingObservedContextIsRecordedWithoutItsText() {
        fun run(observed: String?): Pair<AgentLoop, List<RunEvent>> {
            val events = mutableListOf<RunEvent>()
            val agent = AgentLoop(FakeModel(finishReply), toolDispatcher(FakeScreen()), "B", observed = observed,
                sink = object : RunSink { override fun event(e: RunEvent) { events += e } })
            runBlocking { agent.run("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356") }
            return agent to events
        }
        val text = "Today so far:\n- \u738b\u8001\u5e08\u901a\u77e5\u660e\u5929\u5f00\u4f1a"
        val (carried, events) = run(text)
        assertTrue(carried.carriedObserved)
        val mark = events.filterIsInstance<RunEvent.State>().single { it.name == ObservedContext.RUN_STATE }
        assertEquals(text.length.toString(), mark.detail)
        assertFalse("\u738b\u8001\u5e08" in RunEvent.encode(mark))
        val (plain, none) = run(null)
        assertFalse(plain.carriedObserved)
        assertTrue(none.filterIsInstance<RunEvent.State>().none { it.name == ObservedContext.RUN_STATE })
    }
}

class MemoryBlockCompressionTest {
    @Test fun memoryBlockSurvivesAggressiveCompression() {
        val block = Message(Role.User, listOf(Part.Text("Memories about the user (things the user told you; may be out of date; when they conflict with what the user says now, follow what they say now):\n1. \u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc")), Author.Orbit)
        val history = mutableListOf(block, Message(Role.User, listOf(Part.Text("\u5e2e\u6211\u70b9\u4e2a\u5916\u5356")), Author.Orbit))
        repeat(30) { i ->
            history += Message(Role.Assistant, listOf(Part.ToolCall("c$i", "phone_observe", "{}")), Author.Orbit)
            history += Message(Role.Tool, listOf(Part.ToolResult("c$i", "{\"ok\":true,\"x\":\"" + "\u5f88".repeat(500) + "\"}", false)), Author.Orbit)
        }
        val out = ContextCompressor(TOOLS).compress(history, contextTokens = 2_000, aggressive = true)
        assertTrue(out.foldedSteps > 0)
        assertEquals(block, out.messages.first())
    }

    // \u5bf9\u8bdd\u91cc\u6709\u901a\u77e5\u63d0\u9192(\u7b2c\u4e09\u65b9\u6587\u5b57)\u65f6,\u300c\u4e0a\u4e00\u8f6e\u786e\u8ba4\u300d\u8fd9\u4e2a\u4f8b\u5916\u4e0d\u5f00:\u63d0\u9192\u672c\u8eab\u3001\u6216\u8f6c\u8ff0\u7740\u63d0\u9192\u7684\u56de\u7b54,\u90fd\u4e0d\u80fd\u9760\u7528\u6237\u4e00\u53e5\u300c\u597d\u7684\u300d\u8fdb\u8bb0\u5fc6
    @Test fun previousConfirmationIsNotUsedInAConversationWithNotices() {
        val suggestion = "\u6211\u5efa\u8bae\u53eb\u6211\u300c\u77e5\u5fae\u300d\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?"
        val notice = Turn("", "1. \u5fae\u4fe1 \u5f20\u4e09:$suggestion", "succeeded", runId = NoticeTurn.RUN_PREFIX + "n1")
        val cases = listOf(
            // \u63d0\u9192\u90a3\u4e00\u8f6e\u5c31\u662f\u88ab\u300c\u786e\u8ba4\u300d\u7684\u90a3\u4e2a
            listOf(notice, Turn("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u597d\u7684", "succeeded")),
            // \u63d0\u9192\u5728\u66f4\u65e9:\u52a9\u624b\u540e\u6765\u7684\u5efa\u8bae\u53ef\u80fd\u5c31\u662f\u7167\u7740\u901a\u77e5\u8bf4\u7684
            listOf(notice, Turn("\u7ed9\u6211\u8d77\u4e2a\u4e2d\u6587\u540d", suggestion, "succeeded"), Turn("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u597d\u7684", "succeeded")),
        )
        for (prior in cases) {
            val s = memStore()
            val save = ModelReply(listOf(Part.ToolCall("c1", "memory_save",
                """{"kind":"preference","content":"\u7528\u6237\u5e0c\u671b\u52a9\u624b\u7684\u4e2d\u6587\u540d\u662f\u77e5\u5fae","quote":"\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae"}""")), StopReason.ToolUse, null)
            runBlocking {
                AgentLoop(FakeModel(save, finishReply), toolDispatcher(FakeScreen(), memory = s, utterances = UserUtterances()), "B", memory = s)
                    .run("\u4f60\u53ef\u4ee5\u7ed9\u4f60\u81ea\u5df1\u52a0\u4e00\u4e0b", prior)
            }
            assertTrue(prior.size.toString(), s.items.value.isEmpty())
        }
    }
}
