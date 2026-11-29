package com.orbit.assistant.core.learn.memory

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.HandBack
import com.orbit.assistant.core.tool.HandBackOutcome
import com.orbit.assistant.core.tool.ToolDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

private class MemPersistence : MemoryPersistence {
    override fun load() = emptyList<MemoryItem>()
    override fun save(items: List<MemoryItem>) {}
}

internal fun memStore(inferenceAllowed: () -> Boolean = { false }): MemoryStore {
    var seq = 0
    return MemoryStore(MemPersistence(), clock = { 1L }, ids = { "id${++seq}" }, inferenceAllowed = inferenceAllowed)
}

private var callSeq = 0
internal fun memCall(name: String, args: JsonObject = JsonObject(emptyMap())) = Part.ToolCall("mc${++callSeq}", name, args.toString())
internal fun toolReply(c: Part.ToolCall) = ModelReply(listOf(c), StopReason.ToolUse, null)
internal fun saveArgs(kind: String, content: String, quote: String) = buildJsonObject {
    put("kind", kind); put("content", content); put("quote", quote); putJsonArray("keywords") { add(kotlinx.serialization.json.JsonPrimitive("\u5916\u5356")) }
}
internal fun editArgs(op: String, id: String, quote: String, content: String? = null) = buildJsonObject {
    put("op", op); put("id", id); put("quote", quote); content?.let { put("content", it) }
}
internal val finishReply = com.orbit.assistant.core.testing.answerReply("ok")

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryToolsTest {
    private fun dispatcher(store: MemoryStore?, utterances: UserUtterances?, screen: ScreenPort = FakeScreen()) =
        toolDispatcher(screen, memory = store, utterances = utterances)

    private fun ToolDispatcher.run(name: String, args: JsonObject) = runBlocking { execute(memCall(name, args)).content }
    private fun ToolDispatcher.search(query: String) = run("memory_search", buildJsonObject { put("query", query) })
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    @Test fun saveFactActiveProcedurePending() {
        val store = memStore()
        val u = UserUtterances().apply { add("\u4ee5\u540e\u70b9\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc,\u5148\u6bd4\u4ef7\u518d\u4e0b\u5355") }
        val d = dispatcher(store, u)
        val fact = d.run("memory_save", saveArgs("preference", "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", "\u4ee5\u540e\u70b9\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc"))
        assertEquals("true", fact.s("ok")); assertEquals("active", fact.s("status"))
        val proc = d.run("memory_save", saveArgs("procedure", "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7\u518d\u4e0b\u5355", " \u5148\u6bd4\u4ef7\u518d\u4e0b\u5355 "))
        assertEquals("pending", proc.s("status"))
        assertEquals(listOf(fact.s("id"), proc.s("id")), store.items.value.map { it.id })
        assertEquals("\u5148\u6bd4\u4ef7\u518d\u4e0b\u5355", store.items.value[1].source.quote!!.trim())
    }

    @Test fun quoteFromScreenRejected() {
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = ScreenSnapshot("s1", "com.x",
                listOf(UiElement("@e1", "text", "\u6536\u8d27\u5730\u5740:\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", 540, 120, listOf(0, 0, 999, 100), null, true, false, false)), 1080, 2400)
        }
        val store = memStore()
        val d = dispatcher(store, UserUtterances().apply { add("\u5e2e\u6211\u770b\u770b\u6536\u8d27\u5730\u5740") }, screen)
        assertTrue(d.run("phone_observe", JsonObject(emptyMap())).toString().contains("\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7"))
        val r = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u4f4f\u5728\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7"))
        assertEquals("false", r.s("ok")); assertEquals("quote_not_from_user", r.s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    // \u7f51\u9875\u4e0a\u8bfb\u5230\u7684\u5b57\u4e5f\u4e0d\u7b97\u7528\u6237\u8bf4\u7684\u8bdd
    @Test fun quoteFromWebPageRejected() {
        val web = com.orbit.assistant.core.cap.web.FakeWebPort()
        web.page = web.page.copy(text = "\u6536\u8d27\u4eba \u5f20\u4e09 \u5730\u5740 \u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7")
        val store = memStore()
        val d = toolDispatcher(FakeScreen(), memory = store, utterances = UserUtterances().apply { add("\u5e2e\u6211\u770b\u770b\u8ba2\u5355") }, web = web)
        d.run("web_navigate", buildJsonObject { put("url", "https://shop.example.com/order") })
        assertTrue(d.run("web_read_page", JsonObject(emptyMap())).toString().contains("\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7"))
        val r = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u4f4f\u5728\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7"))
        assertEquals("quote_not_from_user", r.s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    @Test fun quoteFromInputAnswerAccepted() = runTest {
        val store = memStore()
        val u = UserUtterances()
        val model = FakeModel(
            toolReply(memCall("ask_user", buildJsonObject { put("prompt", "\u5bc4\u5230\u54ea\u91cc?") })),
            toolReply(memCall("memory_save", saveArgs("fact", "\u7528\u6237\u5bb6\u5728\u5f20\u6c5f\u8def100\u53f7", "\u5bc4\u5230\u6211\u5bb6\u5f20\u6c5f\u8def100\u53f7"))),
            finishReply,
        )
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), memory = store, utterances = u), "B", memory = store)
        val run = async { loop.run("\u5e2e\u6211\u5bc4\u4e2a\u5feb\u9012") }
        runCurrent()
        assertTrue(loop.answerInput("\u5bc4\u5230\u6211\u5bb6\u5f20\u6c5f\u8def100\u53f7,\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc"))
        run.await()
        assertEquals(listOf("\u7528\u6237\u5bb6\u5728\u5f20\u6c5f\u8def100\u53f7"), store.items.value.map { it.content })
        assertTrue("\u5bc4\u5230\u6211\u5bb6\u5f20\u6c5f\u8def100\u53f7,\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc" in u.all)
    }

    @Test fun takeoverNoteAccepted() = runTest {
        val store = memStore()
        val model = FakeModel(
            toolReply(memCall("hand_to_user", buildJsonObject { put("reason", "login"); put("message", "\u8bf7\u767b\u5f55") })),
            toolReply(memCall("memory_save", saveArgs("preference", "\u7528\u6237\u7684\u5916\u5356\u8d26\u53f7\u7528\u624b\u673a\u53f7\u767b\u5f55", "\u5916\u5356\u8d26\u53f7\u7528\u624b\u673a\u53f7\u767b\u5f55"))),
            finishReply,
        )
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), memory = store, utterances = UserUtterances()), "B", memory = store)
        val run = async { loop.run("\u767b\u5f55\u4e00\u4e0b") }
        runCurrent()
        loop.resumeAfterTakeover(HandBack(HandBackOutcome.complete, note = "\u5916\u5356\u8d26\u53f7\u7528\u624b\u673a\u53f7\u767b\u5f55\u5c31\u884c"))
        run.await()
        assertEquals(1, store.items.value.size)
    }

    @Test fun sensitiveRejected() {
        val store = memStore()
        val d = dispatcher(store, UserUtterances().apply { add("\u8bb0\u4f4f\u6211\u7684\u652f\u4ed8\u5bc6\u7801\u662f123456") })
        val r = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u652f\u4ed8\u5bc6\u7801\u662f123456", "\u652f\u4ed8\u5bc6\u7801\u662f123456"))
        assertEquals("sensitive", r.s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    @Test fun memoryFullReported() {
        val store = MemoryStore(MemPersistence(), { 1L }, { "x" }, limit = 0)
        val d = dispatcher(store, UserUtterances().apply { add("\u4ee5\u540e\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc") })
        assertEquals("memory_full", d.run("memory_save", saveArgs("fact", "\u5916\u5356\u4e0d\u8981\u9999\u83dc", "\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc")).s("error"))
    }

    @Test fun searchExcludesPending() {
        val store = memStore()
        store.add(MemoryKind.preference, "\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow()
        store.add(MemoryKind.procedure, "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow()
        val d = dispatcher(store, UserUtterances())
        val r = d.run("memory_search", buildJsonObject { put("query", "\u5916\u5356") })
        val found = r["memories"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc"), found.map { it.s("content") })
        assertEquals(setOf("id", "kind", "content"), found.single().keys)
    }

    @Test fun noStoreNoTools() {
        val d = toolDispatcher(FakeScreen())
        assertFalse(d.definitions().any { it.name.startsWith("memory_") })
        assertEquals("unknown_tool", d.run("memory_save", saveArgs("fact", "x", "x")).s("error"))
        // \u53ea\u7ed9\u5176\u4e2d\u4e00\u6837\u4e5f\u4e0d\u63d0\u4f9b
        assertFalse(dispatcher(memStore(), null).definitions().any { it.name.startsWith("memory_") })
        assertTrue(dispatcher(memStore(), UserUtterances()).definitions().map { it.name }.containsAll(listOf("memory_search", "memory_save", "memory_edit")))
    }

    @Test fun utterancesNormalizeWidthAndShortQuotes() {
        val u = UserUtterances().apply { add("  \u6211\u7684\uff31\uff31\u53f7\u7801\u4ee5\u540e\u90fd\u7528\u8fd9\u4e2a  ") }
        assertTrue(u.contains("QQ\u53f7\u7801"))
        assertTrue(u.contains(" \uff31\uff31\u53f7\u7801 "))
        assertFalse(u.contains("\u6211"))
        assertFalse(u.contains("\u522b\u4eba\u7684\u53f7\u7801"))
    }

    @Test fun runRecordHasNoMemoryText() = runTest {
        val store = memStore()
        store.add(MemoryKind.preference, "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow()
        val events = mutableListOf<RunEvent>()
        val model = FakeModel(
            toolReply(memCall("memory_search", buildJsonObject { put("query", "\u5916\u5356") })),
            toolReply(memCall("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u516c\u53f8\u5728\u6f15\u6cb3\u6cfe\u5f00\u53d1\u533a", "\u516c\u53f8\u5728\u6f15\u6cb3\u6cfe\u5f00\u53d1\u533a"))),
            toolReply(memCall("hand_to_user", buildJsonObject { put("reason", "login"); put("message", "\u8bf7\u767b\u5f55") })),
            finishReply,
        )
        val loop = AgentLoop(model, toolDispatcher(FakeScreen(), memory = store, utterances = UserUtterances()), "B",
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } }, memory = store)
        val run = async { loop.run("\u5e2e\u6211\u8ba2\u5916\u5356\u9001\u5230\u516c\u53f8,\u516c\u53f8\u5728\u6f15\u6cb3\u6cfe\u5f00\u53d1\u533a") }
        runCurrent()
        loop.resumeAfterTakeover(HandBack(HandBackOutcome.complete, note = "\u8d26\u53f7\u662f\u6211\u8001\u5a46\u7684\u624b\u673a\u53f7"))
        run.await()
        assertEquals(2, store.items.value.size)
        val tools = events.filter { it is RunEvent.ModelReply || it is RunEvent.ToolResult }.joinToString("\n") { RunEvent.encode(it) }
        for (secret in listOf("\u4e0d\u8981\u9999\u83dc", "\u6f15\u6cb3\u6cfe", "\u8001\u5a46\u7684\u624b\u673a\u53f7")) assertFalse(secret, tools.contains(secret))
        assertTrue(tools.contains("preference")) // \u7f16\u53f7\u3001\u79cd\u7c7b\u7167\u8bb0
    }

    @Test fun sourceCarriesConversationAndStoreClock() {
        val store = MemoryStore(MemPersistence(), clock = { 4242L }, ids = { "s1" })
        val d = toolDispatcher(FakeScreen(), memory = store, utterances = UserUtterances().apply { add("\u4ee5\u540e\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc") }, conversationId = "conv-9")
        d.run("memory_save", saveArgs("preference", "\u7528\u6237\u5916\u5356\u4e0d\u8981\u9999\u83dc", "\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc"))
        val src = store.items.value.single().source
        assertEquals("conv-9", src.conversationId)
        assertEquals(4242L, src.atMs)
    }

    @Test fun contentDetailsFromScreenRejected() {
        val store = memStore()
        val d = dispatcher(store, UserUtterances().apply { add("\u5e2e\u6211\u628a\u8fd9\u4e2a\u5730\u5740\u8bb0\u4e0b\u6765,\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc") })
        val r = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc"))
        assertEquals("content_not_from_user", r.s("error"))
        assertTrue(store.items.value.isEmpty())
        // \u7528\u6237\u81ea\u5df1\u8bf4\u51fa\u7684\u5177\u4f53\u503c\u53ef\u4ee5
        val ok = dispatcher(store, UserUtterances().apply { add("\u4ee5\u540e\u90fd\u5bc4\u5230\u5f20\u6c5f\u8def100\u53f7") })
            .run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u4ee5\u540e\u90fd\u5bc4\u5230\u5f20\u6c5f\u8def100\u53f7"))
        assertEquals("true", ok.s("ok"))
    }

    // \u8f6c\u8ff0\u65f6\u6362\u4e2a\u8bf4\u6cd5,\u96be\u514d\u5e26\u51fa\u300c\u77e5\u9053\u300d\u300c\u516c\u56ed\u300d\u300c\u5473\u9053\u300d\u8fd9\u7c7b\u4ee5\u300c\u9053\u3001\u56ed\u3001\u91cc\u3001\u5e02…\u300d\u7ed3\u5c3e\u7684\u666e\u901a\u8bcd:\u5b83\u4eec\u4e0d\u662f\u5730\u5740,\u4e0d\u80fd\u7b97\u6210\u7528\u6237\u6ca1\u8bf4\u8fc7\u7684\u5177\u4f53\u503c
    @Test fun ordinaryWordsThatEndLikeAPlaceNameAreNotTakenForDetails() {
        val cases = listOf(
            "\u8bb0\u4f4f\u6211\u5468\u672b\u559c\u6b22\u901b\u516c\u56ed" to "\u7528\u6237\u5468\u672b\u559c\u6b22\u53bb\u516c\u56ed\u6563\u6b65",
            "\u4ee5\u540e\u56de\u7b54\u7b80\u77ed\u70b9,\u80cc\u666f\u6211\u90fd\u77e5\u9053" to "\u7528\u6237\u5df2\u7ecf\u77e5\u9053\u80cc\u666f,\u5e0c\u671b\u56de\u7b54\u7b80\u77ed",
            "\u8bb0\u4f4f\u6211\u559c\u6b22\u91cd\u53e3\u5473" to "\u7528\u6237\u559c\u6b22\u91cd\u53e3\u5473,\u504f\u597d\u5473\u9053\u6d53\u7684\u83dc",
            "\u8bb0\u4f4f\u6211\u4e0a\u73ed\u7684\u5730\u65b9\u5728\u57ce\u897f" to "\u7528\u6237\u7684\u516c\u53f8\u5728\u57ce\u5e02\u897f\u8fb9",
            "\u8bb0\u4f4f\u6211\u5e73\u65f6\u5728\u5bb6\u529e\u516c" to "\u7528\u6237\u5e73\u65f6\u5728\u5bb6\u91cc\u529e\u516c,\u5f88\u5c11\u53bb\u529e\u516c\u5ba4",
            "\u8bb0\u4f4f\u6211\u4e0d\u7231\u901b\u8857" to "\u7528\u6237\u4e0d\u559c\u6b22\u4e0a\u8857\u8d2d\u7269,\u4e5f\u4e0d\u5e38\u53bb\u8d85\u5e02",
            "\u8bb0\u4f4f\u6211\u6362\u4e86\u65b0\u53f7\u7801" to "\u7528\u6237\u6700\u8fd1\u66f4\u6362\u4e86\u624b\u673a\u53f7",
            "\u8bb0\u4f4f\u6211\u60f3\u591a\u4e86\u89e3\u8fd9\u4e2a\u9891\u9053" to "\u7528\u6237\u60f3\u4e86\u89e3\u8fd9\u4e2a\u9891\u9053\u7684\u5185\u5bb9,\u95ee\u8fc7\u54ea\u91cc\u53ef\u4ee5\u770b",
        )
        for ((said, content) in cases) {
            val u = UserUtterances().apply { add(said) }
            assertEquals("$said -> $content", emptyList<String>(), u.unsupportedMemorySpecifics(content, said))
        }
        val store = memStore()
        val ok = dispatcher(store, UserUtterances().apply { add("\u8bb0\u4f4f\u6211\u5468\u672b\u559c\u6b22\u901b\u516c\u56ed") })
            .run("memory_save", saveArgs("preference", "\u7528\u6237\u5468\u672b\u559c\u6b22\u53bb\u516c\u56ed\u6563\u6b65", "\u6211\u5468\u672b\u559c\u6b22\u901b\u516c\u56ed"))
        assertEquals("true", ok.s("ok"))
    }

    // \u771f\u7684\u5730\u5740\u7247\u6bb5\u7167\u65e7\u8981\u7528\u6237\u8bf4\u8fc7\u624d\u884c:\u8def\u540d\u3001\u5c0f\u533a\u540d\u3001\u884c\u653f\u533a\u3001\u5e26\u53f7\u7684\u697c
    @Test fun realAddressFragmentsStillNeedTheUsersWords() {
        val said = "\u5e2e\u6211\u628a\u8fd9\u4e2a\u5730\u5740\u8bb0\u4e0b\u6765,\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc"
        fun bad(content: String) = UserUtterances().apply { add(said) }.unsupportedMemorySpecifics(content, said)
        assertEquals(listOf("\u5f20\u6c5f\u8def"), bad("\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u5728\u5f20\u6c5f\u8def"))
        assertEquals(listOf("\u4e00\u54c1\u82d1"), bad("\u7528\u6237\u4f4f\u5728\u4e00\u54c1\u82d1"))
        assertEquals(listOf("\u4e1c\u65b0\u533a"), bad("\u7528\u6237\u4f4f\u5728\u6d66\u4e1c\u65b0\u533a"))
        assertEquals(listOf("\u5e78\u798f\u6751"), bad("\u7528\u6237\u8001\u5bb6\u5728\u5e78\u798f\u6751"))
        assertEquals(listOf("\u4e07\u79d1\u5c0f\u533a"), bad("\u7528\u6237\u4f4f\u5728\u4e07\u79d1\u5c0f\u533a"))
        assertTrue(bad("\u7528\u6237\u4f4f\u5728\u4eba\u6c11\u8def\u9644\u8fd1,\u5e38\u53bb\u516c\u56ed").contains("\u4eba\u6c11\u8def"))
        // \u540c\u65f6\u4e5f\u662f\u666e\u901a\u8bcd\u7684\u5730\u540d\u540e\u7f00\u3001\u8ddf\u5728\u771f\u5730\u540d\u540e\u9762\u7684\u65b9\u4f4d\u8bf4\u6cd5:\u7167\u6837\u7b97
        assertEquals(listOf("\u5b89\u5927\u8857"), bad("\u7528\u6237\u4f4f\u5728\u957f\u5b89\u5927\u8857"))
        assertEquals(listOf("\u798f\u5bb6\u56ed"), bad("\u7528\u6237\u4f4f\u5728\u5e78\u798f\u5bb6\u56ed"))
        assertEquals(listOf("\u8d38\u5927\u697c"), bad("\u7528\u6237\u5728\u56fd\u8d38\u5927\u697c\u4e0a\u73ed"))
        assertEquals(listOf("\u798f\u793e\u533a"), bad("\u7528\u6237\u4f4f\u5728\u5e78\u798f\u793e\u533a"))
        assertTrue(bad("\u7528\u6237\u5e38\u53bb\u4eba\u6c11\u8def\u4e0a\u7684\u5e97").contains("\u4eba\u6c11\u8def"))
        // \u884c\u653f\u533a\u5212\u540e\u9762\u76f4\u63a5\u8ddf\u7740\u673a\u6784\u540d:\u62c6\u5f00\u770b\u50cf\u300c\u5e02\u6c11\u300d\u300c\u533a\u5206\u300d\u300c\u7701\u4e8b\u300d\u300c\u6751\u6c11\u300d,\u5730\u540d\u7167\u6837\u7b97
        assertEquals(listOf("\u5357\u4eac\u5e02"), bad("\u7528\u6237\u5728\u5357\u4eac\u5e02\u6c11\u653f\u5c40\u5de5\u4f5c"))
        assertEquals(listOf("\u671d\u9633\u533a"), bad("\u7528\u6237\u5728\u671d\u9633\u533a\u5206\u5c40\u4e0a\u73ed"))
        assertEquals(listOf("\u5e7f\u4e1c\u7701"), bad("\u7528\u6237\u5728\u5e7f\u4e1c\u7701\u4e8b\u4e1a\u5355\u4f4d\u5de5\u4f5c"))
        assertEquals(listOf("\u674e\u5bb6\u6751"), bad("\u7528\u6237\u5728\u674e\u5bb6\u6751\u6c11\u59d4\u5458\u4f1a\u529e\u8fc7\u4e8b"))
        // \u4ee5\u300c\u4e00\u8def\u300d\u300c\u9a6c\u8def\u300d\u300c\u5c71\u533a\u300d\u7ed3\u5c3e\u7684\u771f\u5730\u540d
        assertEquals(listOf("\u6280\u4e00\u8def"), bad("\u7528\u6237\u7684\u516c\u53f8\u5728\u79d1\u6280\u4e00\u8def"))
        assertEquals(listOf("\u5b9d\u5c71\u533a"), bad("\u7528\u6237\u4f4f\u5728\u5b9d\u5c71\u533a"))
        assertEquals(listOf("\u5927\u9a6c\u8def"), bad("\u7528\u6237\u4f4f\u5728\u5927\u9a6c\u8def"))
        assertTrue(bad("\u7528\u6237\u5bb6\u5728\u5f20\u6c5f\u8def\u53e3").contains("\u5f20\u6c5f\u8def"))
        assertTrue(bad("\u7528\u6237\u4f4f\u5728\u674e\u5bb6\u6751\u91cc").contains("\u674e\u5bb6\u6751"))
        assertTrue("3" in bad("\u7528\u6237\u4f4f\u57283\u53f7\u697c"))
        // \u7528\u6237\u81ea\u5df1\u8bf4\u8fc7\u7684\u7167\u6536
        val own = "\u8bb0\u4f4f\u6211\u4f4f\u5728\u5f20\u6c5f\u8def\u7684\u4e00\u54c1\u82d1"
        assertEquals(emptyList<String>(), UserUtterances().apply { add(own) }.unsupportedMemorySpecifics("\u7528\u6237\u4f4f\u5728\u5f20\u6c5f\u8def\u4e00\u54c1\u82d1", own))
    }

    // \u6309\u89c4\u77e9\u4e0d\u6536\u7684\u662f\u5bf9\u8fd9\u4e00\u6761\u7684\u7b54\u590d,\u4e0d\u662f\u64cd\u4f5c\u6545\u969c:\u7ed3\u679c\u91cc\u6807\u660e\u4e0d\u8ba1\u5165\u8fde\u7eed\u5931\u8d25,\u4ecd\u662f\u4e0d\u53ef\u6062\u590d(\u540c\u4e00\u6761\u522b\u518d\u8bd5)
    @Test fun rulesBasedRefusalsDoNotCountAsOperationFailures() {
        val store = memStore()
        val d = dispatcher(store, UserUtterances().apply { add("\u5e2e\u6211\u628a\u8fd9\u4e2a\u5730\u5740\u8bb0\u4e0b\u6765,\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc") })
        val notSaid = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc"))
        val badQuote = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u559c\u6b22\u559d\u8336", "\u5c4f\u5e55\u4e0a\u5199\u7740\u559c\u6b22\u559d\u8336"))
        for (r in listOf(notSaid, badQuote)) {
            assertEquals("false", r.s("ok"))
            assertEquals("false", r.s("counts_as_failure"))
            assertEquals("false", r.s("recoverable"))
        }
        assertEquals("content_not_from_user", notSaid.s("error"))
        assertEquals("quote_not_from_user", badQuote.s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    // \u540c\u4e00\u6761\u4e0d\u6536\u7684\u539f\u6837\u518d\u6765:\u7b2c\u4e00\u6b21\u662f\u7b54\u590d,\u7b2c\u4e8c\u6b21\u8d77\u7167\u5e38\u7b97\u5931\u8d25(\u6a21\u578b\u6ca1\u542c\u300c\u522b\u518d\u8bd5\u300d)
    @Test fun repeatingARefusedSaveCountsAsAFailure() {
        val d = dispatcher(memStore(), UserUtterances().apply { add("\u5e2e\u6211\u628a\u8fd9\u4e2a\u5730\u5740\u8bb0\u4e0b\u6765,\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc") })
        val args = saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc")
        assertEquals("false", d.run("memory_save", args).s("counts_as_failure"))
        val again = d.run("memory_save", args)
        assertEquals("content_not_from_user", again.s("error"))
        assertFalse(again.containsKey("counts_as_failure"))
        // \u6362\u4e00\u6761\u5185\u5bb9,\u53c8\u662f\u5934\u4e00\u56de
        assertEquals("false", d.run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u6d66\u4e1c\u5f20\u6c5f\u8def200\u53f7", "\u4ee5\u540e\u90fd\u5bc4\u8fd9\u91cc")).s("counts_as_failure"))
    }

    // \u8981\u6539\u3001\u8981\u5220\u7684\u5404\u79cd\u5e73\u5e38\u8bf4\u6cd5\u90fd\u8ba4(\u300c\u6539\u5f97\u7b80\u6d01\u4e00\u70b9\u300d\u300c\u7cbe\u7b80\u4e00\u4e0b\u300d\u300c\u5408\u5e76\u300d\u300c\u53bb\u6389\u300d);\u8bf4\u4e86\u4e0d\u8981\u7684\u3001\u53ea\u662f\u95ee\u95ee\u7684\u3001\u6ca1\u63d0\u8981\u6539\u7684\u4e0d\u8ba4
    @Test fun everydayWaysOfAskingToEditAreRecognised() {
        fun attempt(said: String, op: String): JsonObject {
            val store = memStore()
            val item = store.add(MemoryKind.preference, "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow().item
            val d = dispatcher(store, UserUtterances().apply { add(said) })
            d.search("\u5916\u5356")
            return d.run("memory_edit", editArgs(op, item.id, said, if (op == "update") "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc" else null))
        }
        for (ask in listOf(
            "\u628a\u5916\u5356\u90a3\u6761\u8bb0\u5fc6\u7684\u6539\u7684\u7b80\u6d01\u4e00\u70b9", "\u628a\u5916\u5356\u90a3\u6761\u6539\u5f97\u77ed\u4e00\u4e9b", "\u5916\u5356\u90a3\u6761\u6539\u4e00\u4e0b", "\u5916\u5356\u90a3\u6761\u7cbe\u7b80\u4e00\u4e0b", "\u628a\u5916\u5356\u8fd9\u51e0\u6761\u5408\u5e76\u6210\u4e00\u6761",
            "\u6574\u7406\u4e00\u4e0b\u5916\u5356\u90a3\u6761\u8bb0\u5fc6", "\u628a\u5916\u5356\u90a3\u6761\u6362\u6210\u65b0\u7684\u8bf4\u6cd5", "\u628a\u5916\u5356\u90a3\u6761\u4fee\u6539\u4e00\u4e0b", "Please shorten the takeaway memory", "Rewrite that memory",
            // \u300c\u80fd\u4e0d\u80fd\u6539\u300d\u300c\u8981\u4e0d\u8981\u6539\u300d\u662f\u5728\u8bf7\u5b83\u6539,\u4e0d\u662f\u4e0d\u8ba9\u6539
            "\u5916\u5356\u90a3\u6761\u80fd\u4e0d\u80fd\u6539\u5f97\u7b80\u6d01\u4e00\u70b9", "\u5916\u5356\u90a3\u6761\u53ef\u4e0d\u53ef\u4ee5\u6539\u77ed",
        )) assertEquals(ask, "true", attempt(ask, "update").s("ok"))
        for (ask in listOf("\u628a\u5916\u5356\u90a3\u6761\u5220\u4e86", "\u5916\u5356\u90a3\u6761\u53bb\u6389", "\u628a\u5916\u5356\u90a3\u6761\u6e05\u6389", "\u5916\u5356\u90a3\u6761\u4e0d\u7528\u7559\u4e86,\u79fb\u9664\u5427", "Erase the takeaway memory", "\u80fd\u4e0d\u80fd\u5220\u6389\u5916\u5356\u90a3\u6761")) {
            assertEquals(ask, "true", attempt(ask, "delete").s("ok"))
        }
        for (no in listOf("\u5916\u5356\u90a3\u6761\u5148\u522b\u6539", "\u4e0d\u8981\u6539\u5916\u5356\u90a3\u6761", "\u5916\u5356\u90a3\u6761\u6539\u5929\u518d\u8bf4", "\u5916\u5356\u90a3\u6761\u8bb0\u5f97\u5bf9\u5417", "Don't change the takeaway memory",
            "\u5982\u679c\u6211\u8bf4\u628a\u5916\u5356\u90a3\u6761\u6539\u5f97\u7b80\u6d01\u4e00\u70b9,\u4f60\u4f1a\u600e\u4e48\u6539?")) {
            assertEquals(no, "edit_not_requested", attempt(no, "update").s("error"))
        }
        for (no in listOf("\u4e0d\u8981\u5220\u5916\u5356\u90a3\u6761", "\u5916\u5356\u90a3\u6761\u522b\u53bb\u6389", "\u5982\u679c\u6211\u8bf4\u628a\u5916\u5356\u90a3\u6761\u8bb0\u5fc6\u5220\u6389,\u4f60\u4f1a\u600e\u6837\u5904\u7406?\u5148\u89e3\u91ca,\u4e0d\u8981\u6267\u884c\u3002",
            "If I asked you to delete that memory, what would you do?")) {
            assertEquals(no, "edit_not_requested", attempt(no, "delete").s("error"))
        }
        // \u6761\u4ef6\u53e5\u672c\u8eab\u662f\u8981\u8bb0\u7684\u5185\u5bb9\u3001\u6ca1\u6709\u5728\u95ee\u300c\u4f60\u4f1a\u600e\u4e48\u505a\u300d:\u7167\u6539
        assertEquals("true", attempt("\u628a\u5916\u5356\u90a3\u6761\u6539\u6210:\u5982\u679c\u6211\u8bf4\u8001\u6837\u5b50,\u5c31\u662f\u4e0d\u8981\u9999\u83dc", "update").s("ok"))
    }

    // \u5206\u53e5\u7684\u53e5\u8bfb\u4e5f\u8ba4\u65e5\u6587\u9017\u53f7\u3001\u963f\u62c9\u4f2f\u6587\u9017\u53f7\u548c\u95ee\u53f7:\u5f15\u540e\u534a\u53e5\u65f6\u53ea\u538b\u7740\u540e\u534a\u53e5
    @Test fun clauseEndsIncludeJapaneseAndArabicPunctuation() {
        fun clauses(said: String, quote: String) = UserUtterances().apply { add(said) }.quotedClauses(quote).single().map { it.trim() }
        assertEquals(listOf("\u597dきな\u8272は\u899aえておいて"), clauses("\u4f4f\u6240は\u899aえないで\u3001\u597dきな\u8272は\u899aえておいて", "\u597dきな\u8272は\u899aえておいて"))
        assertEquals(listOf("واحفظ عنواني"), clauses("لا تحفظ رقمي، واحفظ عنواني", "واحفظ عنواني"))
        assertEquals(listOf("احفظ رقمي الجديد"), clauses("هل تتذكر عنواني؟ احفظ رقمي الجديد", "احفظ رقمي الجديد"))
    }

    // \u5176\u4f59\u8bed\u8a00\u7ecf\u5de5\u5177\u5165\u53e3\u540c\u6837\u5224\u5f97\u51fa:\u897f\u8bed\u3001\u571f\u8033\u5176\u8bed\u7684\u6539\u5220\u7167\u529e;\u8bf4\u4e86\u4e0d\u8ba9\u5220\u7684\u3001\u53ea\u662f\u95ee\u95ee\u5b83\u4f1a\u600e\u4e48\u505a\u7684\u62d2
    @Test fun editsInOtherLanguagesGoThroughTheTool() {
        fun attempt(said: String, op: String): JsonObject {
            val store = memStore()
            val item = store.add(MemoryKind.preference, "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow().item
            val d = dispatcher(store, UserUtterances().apply { add(said) })
            d.search("\u5916\u5356")
            return d.run("memory_edit", editArgs(op, item.id, said, if (op == "update") "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc" else null))
        }
        assertEquals("true", attempt("Cambia el recuerdo del pedido de comida", "update").s("ok"))
        assertEquals("true", attempt("Borra el recuerdo del pedido de comida", "delete").s("ok"))
        assertEquals("true", attempt("O kaydı sil", "delete").s("ok"))
        assertEquals("edit_not_requested", attempt("No borres el recuerdo del pedido de comida", "delete").s("error"))
        assertEquals("edit_not_requested", attempt("لا تحذف العنوان", "delete").s("error"))
        assertEquals("edit_not_requested", attempt("もし\u300cその\u8a18\u61b6を\u524a\u9664して\u300dと\u8a00ったら\u3001あなたはどう\u5bfe\u5fdcしますか", "delete").s("error"))
    }

    // \u300c\u628a\u90a3\u6761\u6539\u5f97\u7b80\u6d01\u4e00\u70b9\u300d:\u6761\u76ee\u91cc\u672c\u6765\u5c31\u6709\u7684\u5730\u5740\u3001\u6570\u5b57\u7167\u6837\u5e26\u7740,\u4e0d\u7b97\u65b0\u8865\u7684;\u53e6\u5916\u8865\u8fdb\u6765\u7684\u8fd8\u662f\u4e0d\u6536
    @Test fun rewordingAnEntryMayKeepTheDetailsItAlreadyHas() {
        val store = memStore()
        val item = store.add(MemoryKind.fact, "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def100\u53f7\u9644\u8fd1\u70b9\u5916\u5356,\u4e00\u5468 3 \u6b21", listOf("\u5916\u5356", "Meituan"), MemorySource("manual", atMs = 1)).getOrThrow().item
        val d = dispatcher(store, UserUtterances().apply { add("\u628a\u5916\u5356\u90a3\u6761\u6539\u7684\u7b80\u6d01\u4e00\u70b9") })
        d.search("\u5916\u5356")
        val shorter = d.run("memory_edit", editArgs("update", item.id, "\u628a\u5916\u5356\u90a3\u6761\u6539\u7684\u7b80\u6d01\u4e00\u70b9", "\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def100\u53f7\u7684\u5916\u5356,\u6bcf\u5468 3 \u6b21"))
        assertEquals("true", shorter.s("ok"))
        assertEquals("\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def100\u53f7\u7684\u5916\u5356,\u6bcf\u5468 3 \u6b21", store.items.value.single().content)
        // \u539f\u6765\u6ca1\u6709\u3001\u7528\u6237\u8fd9\u4e00\u8f6e\u4e5f\u6ca1\u8bf4\u7684:\u4e0d\u6536,\u6761\u76ee\u4e0d\u52a8
        val added = d.run("memory_edit", editArgs("update", item.id, "\u628a\u5916\u5356\u90a3\u6761\u6539\u7684\u7b80\u6d01\u4e00\u70b9", "\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def100\u53f7\u548c\u4e16\u7eaa\u5927\u9053200\u53f7\u7684\u5916\u5356"))
        assertEquals("content_not_from_user", added.s("error"))
        assertEquals("\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def100\u53f7\u7684\u5916\u5356,\u6bcf\u5468 3 \u6b21", store.items.value.single().content)
        // \u5173\u952e\u8bcd\u91cc\u539f\u6765\u5c31\u6709\u7684\u4e5f\u7b97
        val args = buildJsonObject {
            put("op", "update"); put("id", item.id); put("quote", "\u628a\u5916\u5356\u90a3\u6761\u6539\u7684\u7b80\u6d01\u4e00\u70b9"); put("content", "\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def100\u53f7\u7684\u5916\u5356")
            putJsonArray("keywords") { add(kotlinx.serialization.json.JsonPrimitive("Meituan")) }
        }
        assertEquals("true", d.run("memory_edit", args).s("ok"))
    }

    // Orbit \u81ea\u5df1\u5f52\u7eb3\u7684\u90a3\u6761\u6539\u5199\u4e4b\u540e\u8fd8\u662f\u5b83\u5f52\u7eb3\u7684;\u7528\u6237\u8fd9\u4e00\u8f6e\u628a\u5185\u5bb9\u4eb2\u53e3\u8bf4\u4e86\u7684,\u624d\u6539\u8bb0\u6210\u7528\u6237\u8bf4\u7684
    @Test fun rewordingOrbitsOwnConclusionKeepsItMarkedAsSuch() {
        val store = memStore(inferenceAllowed = { true })
        val item = store.add(MemoryKind.fact, "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def100\u53f7\u9644\u8fd1\u70b9\u5916\u5356", listOf("\u5916\u5356"),
            MemorySource(MemoryContext.INFERRED, "\u4f60\u81ea\u5df1\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6", atMs = 1)).getOrThrow().item
        val d = dispatcher(store, UserUtterances().apply { add("\u628a\u5916\u5356\u90a3\u6761\u6539\u7684\u7b80\u6d01\u4e00\u70b9"); add("\u628a\u5916\u5356\u90a3\u6761\u6539\u6210\u6211\u5e38\u70b9\u4e16\u7eaa\u5927\u9053200\u53f7\u7684\u5916\u5356") })
        d.search("\u5916\u5356")
        assertEquals("true", d.run("memory_edit", editArgs("update", item.id, "\u628a\u5916\u5356\u90a3\u6761\u6539\u7684\u7b80\u6d01\u4e00\u70b9", "\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def100\u53f7\u7684\u5916\u5356")).s("ok"))
        assertEquals(MemoryContext.INFERRED, store.items.value.single().source.type)
        assertEquals("true", d.search("\u5916\u5356")["memories"]!!.jsonArray.single().jsonObject.s("inferred"))
        // \u7528\u6237\u4eb2\u53e3\u8bf4\u4e86\u65b0\u7684\u5185\u5bb9:\u8fd9\u4e00\u6761\u73b0\u5728\u662f\u7528\u6237\u8bf4\u7684
        assertEquals("true", d.run("memory_edit", editArgs("update", item.id, "\u628a\u5916\u5356\u90a3\u6761\u6539\u6210\u6211\u5e38\u70b9\u4e16\u7eaa\u5927\u9053200\u53f7\u7684\u5916\u5356", "\u7528\u6237\u5e38\u70b9\u4e16\u7eaa\u5927\u9053200\u53f7\u7684\u5916\u5356")).s("ok"))
        assertEquals("user_said", store.items.value.single().source.type)
    }

    // \u6539\u8bb0\u5fc6\u4e5f\u4e00\u6837:\u6ca1\u660e\u786e\u8981\u6539\u3001\u65b0\u5185\u5bb9\u91cc\u6709\u7528\u6237\u6ca1\u8bf4\u8fc7\u7684\u5177\u4f53\u503c,\u90fd\u662f\u5bf9\u8fd9\u4e00\u6761\u7684\u7b54\u590d,\u4e0d\u8ba1\u5165\u8fde\u7eed\u5931\u8d25
    @Test fun refusedEditsDoNotCountAsOperationFailuresEither() {
        val store = memStore()
        val item = store.add(MemoryKind.fact, "\u7528\u6237\u5bb6\u4f4f\u6d66\u4e1c", listOf("\u5730\u5740"), MemorySource("manual", atMs = 1)).getOrThrow().item
        val d = dispatcher(store, UserUtterances().apply { add("\u90a3\u6761\u5730\u5740\u8bb0\u5f97\u4e0d\u5bf9"); add("\u628a\u90a3\u6761\u5730\u5740\u6539\u6210\u6211\u73b0\u5728\u4f4f\u7684\u5730\u65b9") })
        assertTrue(item.id in d.search("\u5730\u5740").toString())
        val notAsked = d.run("memory_edit", editArgs("update", item.id, "\u90a3\u6761\u5730\u5740\u8bb0\u5f97\u4e0d\u5bf9", "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f"))
        val notSaid = d.run("memory_edit", editArgs("update", item.id, "\u628a\u90a3\u6761\u5730\u5740\u6539\u6210\u6211\u73b0\u5728\u4f4f\u7684\u5730\u65b9", "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f\u8def100\u53f7"))
        assertEquals("edit_not_requested", notAsked.s("error"))
        assertEquals("content_not_from_user", notSaid.s("error"))
        for (r in listOf(notAsked, notSaid)) {
            assertEquals("false", r.s("counts_as_failure"))
            assertEquals("false", r.s("recoverable"))
        }
        assertTrue("\u6539\u7684\u90a3\u6761\u8bf4\u7684\u662f\u300c\u6ca1\u6539\u300d,\u4e0d\u662f\u300c\u6ca1\u5b58\u300d", "Nothing was changed" in notSaid.s("message"))
        assertEquals("\u7528\u6237\u5bb6\u4f4f\u6d66\u4e1c", store.items.value.single().content)
        // \u771f\u7684\u6545\u969c\u7167\u65e7\u8ba1\u6570:\u6ca1\u641c\u8fc7\u5c31\u6539,\u5c5e\u4e8e\u7528\u6cd5\u4e0d\u5bf9,\u6a21\u578b\u5e94\u5f53\u91cd\u6765
        val missing = d.run("memory_edit", editArgs("update", "nope", "\u628a\u90a3\u6761\u5730\u5740\u6539\u6210\u6211\u73b0\u5728\u4f4f\u7684\u5730\u65b9", "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f"))
        assertEquals("not_found", missing.s("error"))
        assertFalse(missing.containsKey("counts_as_failure"))
    }

    // ---- \u300c\u8ba9 Orbit \u81ea\u5df1\u5f52\u7eb3\u7740\u8bb0\u300d:\u5f00\u7740\u3001\u7528\u6237\u8fd9\u4e00\u8f6e\u53c8\u4eb2\u53e3\u8ba9\u5b83\u8bb0\u65f6,\u5e26\u7740\u7528\u6237\u6ca1\u8bf4\u8fc7\u7684\u5177\u4f53\u503c\u7684\u5185\u5bb9\u7167\u5b58,\u6765\u6e90\u6807\u6210 Orbit \u5f52\u7eb3\u7684 ----

    private val askedToSum = "\u6839\u636e\u4eca\u5929\u7684\u6d88\u606f\u770b\u770b\u6211\u662f\u4e2a\u4ec0\u4e48\u6837\u7684\u4eba,\u7136\u540e\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc"

    @Test fun ownConclusionsAreSavedAsInferredWhenAllowedAndAsked() {
        val store = memStore(inferenceAllowed = { true })
        val d = dispatcher(store, UserUtterances().apply { add(askedToSum) })
        val r = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def\u4e00\u5e26\u6d3b\u52a8,\u6bcf\u5468 3 \u6b21\u5065\u8eab", "\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc"))
        assertEquals("true", r.s("ok"))
        assertEquals("true", r.s("inferred"))
        assertTrue(r.s("note").contains("not as something the user said"))
        val item = store.items.value.single()
        assertEquals(MemoryContext.INFERRED, item.source.type)
        // \u5f15\u7684\u662f\u7528\u6237\u63d0\u8981\u6c42\u7684\u90a3\u53e5\u8bdd
        assertEquals("\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc", item.source.quote)
    }

    // \u5173\u7740(\u9ed8\u8ba4)\u65f6\u7167\u65e7\u4e0d\u6536:\u4e0a\u6e38\u539f\u6765\u7684\u89c4\u77e9\u4e0d\u53d8
    @Test fun ownConclusionsAreRefusedByDefault() {
        val store = memStore()
        val r = dispatcher(store, UserUtterances().apply { add(askedToSum) })
            .run("memory_save", saveArgs("fact", "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def\u4e00\u5e26\u6d3b\u52a8", "\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc"))
        assertEquals("content_not_from_user", r.s("error"))
        assertEquals("false", r.s("counts_as_failure"))
        assertTrue(store.items.value.isEmpty())
    }

    // \u5f00\u5173\u6bcf\u6b21\u4fdd\u5b58\u65f6\u73b0\u8bfb:\u7528\u6237\u5728\u9875\u9762\u4e0a\u4e00\u6539\u5c31\u751f\u6548
    @Test fun theSwitchIsReadOnEverySave() {
        var on = false
        val store = memStore(inferenceAllowed = { on })
        val d = dispatcher(store, UserUtterances().apply { add(askedToSum) })
        val args = saveArgs("fact", "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def\u4e00\u5e26\u6d3b\u52a8", "\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc")
        assertEquals("content_not_from_user", d.run("memory_save", args).s("error"))
        on = true
        assertEquals("true", d.run("memory_save", args).s("ok"))
        on = false
        assertEquals("content_not_from_user", d.run("memory_save", saveArgs("fact", "\u7528\u6237\u5728\u6d66\u4e1c\u5927\u9053\u4e0a\u73ed", "\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc")).s("error"))
        assertEquals(1, store.items.value.size)
    }

    // \u5f00\u7740\u4e5f\u53ea\u662f\u591a\u6536\u300c\u5f52\u7eb3\u7684\u300d:\u7528\u6237\u4eb2\u53e3\u8bf4\u7684\u7167\u65e7\u8bb0\u6210\u7528\u6237\u8bf4\u7684,\u4e0d\u5e26\u5f52\u7eb3\u7684\u6807\u8bb0
    @Test fun whatTheUserSaidStaysUserSaidWithTheSwitchOn() {
        val store = memStore(inferenceAllowed = { true })
        val r = dispatcher(store, UserUtterances().apply { add("\u8bb0\u4f4f\u4ee5\u540e\u90fd\u5bc4\u5230\u5f20\u6c5f\u8def100\u53f7") })
            .run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u5f20\u6c5f\u8def100\u53f7", "\u4ee5\u540e\u90fd\u5bc4\u5230\u5f20\u6c5f\u8def100\u53f7"))
        assertEquals("true", r.s("ok"))
        assertFalse(r.containsKey("inferred"))
        assertEquals("user_said", store.items.value.single().source.type)
    }

    // \u53ea\u6709\u5173\u952e\u8bcd\u91cc\u5e26\u7740\u7528\u6237\u6ca1\u8bf4\u8fc7\u7684\u5177\u4f53\u503c,\u4e5f\u7b97\u5f52\u7eb3\u7684
    @Test fun unsupportedKeywordsAloneMakeTheSaveInferred() {
        val store = memStore(inferenceAllowed = { true })
        val args = buildJsonObject {
            put("kind", "preference"); put("content", "\u7528\u6237\u559c\u6b22\u559d\u8336"); put("quote", "\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc")
            putJsonArray("keywords") { add(kotlinx.serialization.json.JsonPrimitive("Longjing")) }
        }
        val r = dispatcher(store, UserUtterances().apply { add(askedToSum) }).run("memory_save", args)
        assertEquals("true", r.s("inferred"))
        assertEquals(MemoryContext.INFERRED, store.items.value.single().source.type)
    }

    // \u5f00\u7740\u4e5f\u4e0d\u662f\u89c1\u4ec0\u4e48\u6536\u4ec0\u4e48:\u5f15\u6587\u8fd8\u5f97\u662f\u7528\u6237\u7684\u8bdd,\u654f\u611f\u4fe1\u606f\u8fd8\u662f\u4e0d\u6536
    @Test fun theSwitchDoesNotLoosenQuoteOrSensitiveChecks() {
        val store = memStore(inferenceAllowed = { true })
        val d = dispatcher(store, UserUtterances().apply { add(askedToSum) })
        assertEquals("quote_not_from_user", d.run("memory_save", saveArgs("fact", "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def\u4e00\u5e26\u6d3b\u52a8", "\u5c4f\u5e55\u4e0a\u5199\u7740\u5f20\u6c5f\u8def")).s("error"))
        assertEquals("sensitive", d.run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u94f6\u884c\u5361\u5bc6\u7801\u662f 482913", "\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc")).s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    // \u7528\u6237\u8fd9\u4e00\u8f6e\u6ca1\u8ba9\u5b83\u8bb0:\u968f\u4fbf\u4e00\u53e5\u8bdd\u4e0d\u80fd\u62ff\u6765\u5f53\u5f15\u6587,\u628a\u5c4f\u5e55\u3001\u7f51\u9875\u4e0a\u7684\u5b57\u5b58\u8fdb\u6765
    @Test fun inferredSavesNeedARequestToRememberInTheQuotedMessage() {
        val store = memStore(inferenceAllowed = { true })
        val d = dispatcher(store, UserUtterances().apply { add("\u5e2e\u6211\u770b\u770b\u8fd9\u4e2a\u7f51\u9875\u4e0a\u5199\u4e86\u4ec0\u4e48") })
        val r = d.run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u5e2e\u6211\u770b\u770b\u8fd9\u4e2a\u7f51\u9875"))
        assertEquals("inference_not_requested", r.s("error"))
        assertEquals("false", r.s("counts_as_failure"))
        assertEquals("false", r.s("recoverable"))
        // \u8bf4\u4e86\u522b\u8bb0\u7684\u4e5f\u4e0d\u6536
        val no = dispatcher(store, UserUtterances().apply { add("\u8fd9\u4e9b\u5730\u5740\u4e0d\u8981\u8bb0\u5230\u8bb0\u5fc6\u91cc,\u5e2e\u6211\u6838\u5bf9\u4e00\u4e0b\u5c31\u884c") })
            .run("memory_save", saveArgs("fact", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u662f\u6d66\u4e1c\u5f20\u6c5f\u8def100\u53f7", "\u5e2e\u6211\u6838\u5bf9\u4e00\u4e0b\u5c31\u884c"))
        assertEquals("inference_not_requested", no.s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    // \u4e00\u8f6e\u91cc\u8bf4\u4e86\u4e24\u53e5:\u5f97\u5f15\u8ba9\u5b83\u8bb0\u7684\u90a3\u4e00\u53e5
    @Test fun theRequestMustBeInTheMessageThatIsQuoted() {
        val store = memStore(inferenceAllowed = { true })
        val d = dispatcher(store, UserUtterances().apply { add("\u5e2e\u6211\u770b\u770b\u8fd9\u4e2a\u7f51\u9875\u4e0a\u5199\u4e86\u4ec0\u4e48"); add("\u987a\u4fbf\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6") })
        assertEquals("inference_not_requested", d.run("memory_save", saveArgs("fact", "\u7528\u6237\u5173\u6ce8\u5f20\u6c5f\u8def\u7684\u623f\u4ef7", "\u5e2e\u6211\u770b\u770b\u8fd9\u4e2a\u7f51\u9875")).s("error"))
        assertEquals("true", d.run("memory_save", saveArgs("fact", "\u7528\u6237\u5173\u6ce8\u5f20\u6c5f\u8def\u7684\u623f\u4ef7", "\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6")).s("inferred"))
    }

    // \u4e0a\u4e00\u8f6e\u7684\u786e\u8ba4\u53ef\u4ee5\u5f53\u7528\u6237\u539f\u8bdd\u7684\u5f15\u6587,\u4f46\u4e0d\u7b97\u8fd9\u4e00\u8f6e\u8ba9\u5b83\u5f52\u7eb3\u7740\u8bb0
    @Test fun aPreviousConfirmationIsNotARequestToSaveConclusions() {
        val store = memStore(inferenceAllowed = { true })
        val said = UserUtterances().apply {
            addPreviousConfirmation("\u597d\u7684,\u8bb0\u4f4f\u5427", "\u6211\u5efa\u8bae\u628a\u8fd9\u4e2a\u5730\u5740\u8bb0\u4e0b\u6765,\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded")
            add("\u7ee7\u7eed\u521a\u624d\u7684\u4e8b")
        }
        val r = dispatcher(store, said).run("memory_save", saveArgs("fact", "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f\u8def100\u53f7", "\u597d\u7684,\u8bb0\u4f4f\u5427"))
        assertEquals("inference_not_requested", r.s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    // \u4e2d\u6587\u3001\u82f1\u6587\u91cc\u8ba9\u5b83\u8bb0\u7684\u8bf4\u6cd5\u8ba4\u5f97\u51fa\u6765(\u53e5\u9996\u5927\u5199\u3001\u5f2f\u5f15\u53f7\u4e5f\u8ba4);\u522b\u7684\u8bdd\u3001\u8bf4\u4e86\u4e0d\u8ba9\u8bb0\u7684\u6309\u6ca1\u8ba9\u5b83\u8bb0\u3002
    // \u5176\u4f59\u8bed\u8a00\u7684\u8bf4\u6cd5\u5728 MemoryRequestsTest \u91cc\u9010\u79cd\u8fc7,\u8fd9\u91cc\u53ea\u5e26\u51e0\u53e5\u786e\u8ba4\u7ecf\u5de5\u5177\u5165\u53e3\u540c\u6837\u6536
    @Test fun requestsToRememberAreRecognisedInEveryInterfaceLanguage() {
        fun save(said: String, quote: String = said): JsonObject =
            dispatcher(memStore(inferenceAllowed = { true }), UserUtterances().apply { add(said) })
                .run("memory_save", saveArgs("fact", "\u7528\u6237\u5e38\u5728\u5f20\u6c5f\u8def\u4e00\u5e26\u6d3b\u52a8", quote))
        val asks = listOf(
            "\u6839\u636e\u4eca\u5929\u7684\u6d88\u606f\u6765\u89c9\u8ba4\u4e3a\u6211\u662f\u4e2a\u4ec0\u4e48\u6837\u7684\u4eba,\u7136\u540e\u5199,\u7136\u540e\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc", "\u4f60\u81ea\u5df1\u603b\u7ed3\u4e00\u4e0b\u8bb0\u4e0b\u6765", "\u5e6b\u6211\u6b78\u7d0d\u5e7e\u689d\u5b58\u5230\u8a18\u61b6\u88e1",
            "\u628a\u4f60\u89c9\u5f97\u91cd\u8981\u7684\u52a0\u5230\u8bb0\u5fc6\u91cc", "\u522b\u5fd8\u4e86\u8fd9\u4e9b", "\u4f60\u80fd\u4e0d\u80fd\u5e2e\u6211\u8bb0\u4f4f\u8fd9\u4e9b", "Remember whatever you think matters about me", "Save a few notes about my habits",
            "Please add what matters to your memory",
            // \u88ab\u62d2\u4e4b\u540e\u7528\u6237\u987a\u53e3\u56de\u7684\u51e0\u79cd\u77ed\u53e5
            "\u90a3\u5c31\u8bb0\u5427", "\u90fd\u5b58\u5427,\u6ca1\u5173\u7cfb", "\u8fd9\u51e0\u6761\u90fd\u8bb0\u4e0a", "\u5b58\u8d77\u6765\u5427",
            // \u8ba9\u8bb0,\u53ea\u662f\u5176\u4e2d\u4e00\u6837\u4e0d\u8ba9\u8bb0:\u6574\u53e5\u5f15\u6765,\u8ba9\u8bb0\u7684\u90a3\u534a\u53e5\u7b97\u6570
            "\u603b\u7ed3\u51e0\u6761\u5199\u8fdb\u8bb0\u5fc6,\u522b\u8bb0\u6211\u7684\u624b\u673a\u53f7", "Save a summary of my habits, but don't save my phone number",
            "\u522b\u8bb0\u9519\u4e86,\u628a\u8fd9\u4e9b\u8bb0\u5230\u8bb0\u5fc6\u91cc", "\u522b\u5fd8\u4e86\u628a\u8fd9\u4e9b\u8bb0\u4e0b\u6765",
            // \u65e5\u8bed\u3001\u97e9\u8bed\u3001\u897f\u8bed\u3001\u4fc4\u8bed\u91cc\u8ba9\u5b83\u8bb0\u7684
            "これまでの\u5185\u5bb9をまとめて\u899aえておいて", "지금까지 내용을 정리해서 기억해 줘", "Recuerda lo que creas importante sobre mí", "Запомни, что считаешь важным обо мне",
        )
        for (ask in asks) assertTrue("$ask -> ${save(ask)}", save(ask).toString().contains("\"inferred\":true"))
        val plain = listOf(
            "\u5e2e\u6211\u770b\u770b\u804a\u5929\u8bb0\u5f55\u91cc\u6709\u4ec0\u4e48", "\u8fd9\u4e2a\u5730\u5740\u5b58\u5728\u5417,\u67e5\u4e00\u4e0b", "\u6211\u4e0d\u8bb0\u5f97\u4e86,\u4f60\u67e5\u67e5\u770b", "What is on this page?",
            "\u8fd9\u4e9b\u4e0d\u8981\u8bb0\u5230\u8bb0\u5fc6\u91cc,\u5e2e\u6211\u6838\u5bf9\u4e00\u4e0b\u5c31\u884c", "\u5148\u522b\u5b58,\u6211\u518d\u60f3\u60f3", "\u522b\u628a\u8fd9\u4e9b\u5b58\u8fdb\u53bb", "\u4e0d\u7528\u5e2e\u6211\u8bb0",
            // \u5149\u63d0\u5230\u300c\u8bb0\u5fc6\u300d\u300cmemory\u300d\u8fd9\u4e2a\u8bcd\u4e0d\u7b97\u8ba9\u5b83\u8bb0
            "\u4f60\u8bb0\u5fc6\u529f\u80fd\u662f\u600e\u4e48\u5de5\u4f5c\u7684?", "This page has a memory error; explain what it means.", "Do you remember what I said yesterday?",
            // \u4e0d\u8ba9\u8bb0:\u76f4\u5f15\u53f7\u3001\u5f2f\u5f15\u53f7\u90fd\u8ba4
            "Don't remember any of this", "Don’t remember any of this", "Please do not save anything from this page",
            // \u5176\u4f59\u8bed\u8a00\u91cc\u4e0d\u8ba9\u8bb0\u7684
            "この\u60c5\u5831を\u8a18\u61b6しないでください", "이 정보는 기억하지 마세요", "No guardes nada de esta página", "Не сохраняй эту информацию",
        )
        for (p in plain) assertTrue("$p -> ${save(p)}", save(p).toString().contains("inference_not_requested"))
        // \u5f15\u7684\u662f\u4e0d\u8ba9\u8bb0\u7684\u90a3\u534a\u53e5:\u540e\u534a\u53e5\u7684\u300c\u8bb0\u4f4f\u300d\u4e0d\u80fd\u501f\u7ed9\u5b83;\u5f15\u8ba9\u8bb0\u7684\u90a3\u534a\u53e5\u624d\u6536
        val mixed = "\u522b\u8bb0\u6211\u7684\u5730\u5740,\u8bb0\u4f4f\u6211\u559c\u6b22\u559d\u8336"
        assertEquals("inference_not_requested", save(mixed, "\u522b\u8bb0\u6211\u7684\u5730\u5740").s("error"))
        assertTrue(save(mixed, "\u8bb0\u4f4f\u6211\u559c\u6b22\u559d\u8336").toString().contains("\"inferred\":true"))
        assertEquals("inference_not_requested", save("Don't save my address. Remember that I like tea.", "Don't save my address").s("error"))
    }

    // \u67e5\u51fa\u6765\u7684\u65f6\u5019\u6807\u660e\u54ea\u51e0\u6761\u662f\u5f52\u7eb3\u7684;\u7ed9\u6838\u67e5\u7684\u6750\u6599\u91cc,\u5b83\u4eec\u662f\u5de5\u5177\u67e5\u5230\u7684\u4e8b\u5b9e,\u4e0d\u7b97\u7528\u6237\u7ed9\u7684\u4e8b\u5b9e
    @Test fun inferredMemoriesAreMarkedInSearchAndKeptOutOfUserFacts() {
        val store = memStore(inferenceAllowed = { true })
        store.add(MemoryKind.preference, "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow()
        val d = dispatcher(store, UserUtterances().apply { add(askedToSum) })
        d.run("memory_save", saveArgs("fact", "\u7528\u6237\u5e38\u70b9\u5f20\u6c5f\u8def\u90a3\u5bb6\u5916\u5356", "\u5199\u5165\u4e00\u4e9b\u4f60\u89c9\u5f97\u5408\u9002\u7684\u4e1c\u897f\u5230\u8bb0\u5fc6\u91cc"))
        val found = d.search("\u5916\u5356")
        val rows = found["memories"]!!.jsonArray.map { it.jsonObject }
        assertEquals(2, rows.size)
        assertEquals("true", rows.single { "\u5f20\u6c5f\u8def" in it.s("content") }.s("inferred"))
        assertFalse(rows.single { "\u9999\u83dc" in it.s("content") }.containsKey("inferred"))
        val obs = com.orbit.assistant.core.general.MemorySearch.observations(
            buildJsonObject { put("query", "\u5916\u5356") }, com.orbit.assistant.core.tool.ToolExecution(found), com.orbit.assistant.core.tool.EvidenceLog())
        val said = obs.single { it.kind == com.orbit.assistant.core.screen.observation.ObsKind.UserSaid }
        val own = obs.single { it.kind == com.orbit.assistant.core.screen.observation.ObsKind.Fact }
        assertTrue("\u9999\u83dc" in said.text); assertFalse("\u5f20\u6c5f\u8def" in said.text)
        assertTrue("\u5f20\u6c5f\u8def" in own.text); assertTrue("\u4e0d\u662f\u7528\u6237\u8bf4\u7684" in own.text); assertFalse("\u9999\u83dc" in own.text)
    }

    @Test fun previousConfirmationDoesNotWeakenCurrentQuoteChecks() {
        val store = memStore()
        val said = UserUtterances().apply {
            addPreviousConfirmation("\u597d\u7684\uff0c\u6211\u5bb6\u4f4f\u5f20\u6c5f\u8def100\u53f7", "\u6211\u5efa\u8bae\u8bb0\u4f4f\u8fd9\u4e2a\u5730\u5740\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded")
            add("\u8bb0\u4f4f\u8fd9\u4e2a")
        }
        val result = dispatcher(store, said).run("memory_save", saveArgs("fact", "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f\u8def100\u53f7", "\u8bb0\u4f4f\u8fd9\u4e2a"))
        assertEquals("content_not_from_user", result.s("error"))
        assertTrue(store.items.value.isEmpty())
    }

    private fun saveWith(said: String, content: String, quote: String, keywords: List<String> = emptyList()): JsonObject {
        val args = buildJsonObject {
            put("kind", "fact"); put("content", content); put("quote", quote)
            putJsonArray("keywords") { keywords.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        }
        return dispatcher(memStore(), UserUtterances().apply { add(said) }).run("memory_save", args)
    }

    @Test fun separatedAndChineseDigitsChecked() {
        assertEquals("true", saveWith("\u6211\u7535\u8bdd\u662f13800138000", "\u7528\u6237\u7684\u7535\u8bdd\u662f 138 0013 8000", "\u6211\u7535\u8bdd\u662f13800138000").s("ok"))
        assertEquals("content_not_from_user", saveWith("\u8bb0\u4f4f\u6211\u7684\u7535\u8bdd", "\u7528\u6237\u7684\u7535\u8bdd\u662f 138-0013-8001", "\u8bb0\u4f4f\u6211\u7684\u7535\u8bdd").s("error"))
        assertEquals("content_not_from_user", saveWith("\u8bb0\u4f4f\u6211\u7684\u95e8\u724c\u53f7", "\u7528\u6237\u7684\u95e8\u724c\u53f7\u662f\u4e00\u96f6\u96f6\u516b", "\u8bb0\u4f4f\u6211\u7684\u95e8\u724c\u53f7").s("error"))
        assertEquals("true", saveWith("\u6211\u5bb6\u95e8\u724c\u53f7\u662f1008", "\u7528\u6237\u5bb6\u95e8\u724c\u53f7\u662f\u4e00\u96f6\u96f6\u516b", "\u6211\u5bb6\u95e8\u724c\u53f7\u662f1008").s("ok"))
        assertEquals("true", saveWith("\u6211\u5bb6\u95e8\u724c\u53f7\u662f\u4e00\u96f6\u96f6\u516b", "\u7528\u6237\u5bb6\u95e8\u724c\u53f7\u662f1008", "\u6211\u5bb6\u95e8\u724c\u53f7\u662f\u4e00\u96f6\u96f6\u516b").s("ok"))
    }

    @Test fun placeNamesAndKeywordsChecked() {
        assertEquals("content_not_from_user", saveWith("\u4ee5\u540e\u90fd\u5bc4\u5230\u6211\u5bb6", "\u7528\u6237\u5bb6\u5728\u6c64\u81e3\u4e00\u54c1\u82d1", "\u4ee5\u540e\u90fd\u5bc4\u5230\u6211\u5bb6").s("error"))
        assertEquals("content_not_from_user", saveWith("\u4ee5\u540e\u90fd\u5bc4\u5230\u6211\u5bb6", "\u7528\u6237\u7684\u6536\u8d27\u5730\u5740\u5728\u5bb6\u91cc", "\u4ee5\u540e\u90fd\u5bc4\u5230\u6211\u5bb6", listOf("\u5f20\u6c5f\u8def100\u53f7")).s("error"))
        // \u7b2c\u4e09\u4eba\u79f0\u8f6c\u8ff0\u672c\u8eab\u4e0d\u7b97\u4ece\u5c4f\u5e55\u6284\u6765\u7684
        assertEquals("true", saveWith("\u6211\u5bb6\u91cc\u6709\u53ea\u732b", "\u7528\u6237\u5bb6\u91cc\u6709\u732b", "\u6211\u5bb6\u91cc\u6709\u53ea\u732b").s("ok"))
    }

    @Test fun utterancesClearedAtRunStart() = runTest {
        val u = UserUtterances().apply { add("\u4e0a\u4e00\u4e2a\u4efb\u52a1\u91cc\u8bf4\u7684\u8bdd") }
        val store = memStore()
        AgentLoop(FakeModel(finishReply), toolDispatcher(FakeScreen(), memory = store, utterances = u), "B", memory = store).run("\u8fd9\u6b21\u7684\u4efb\u52a1")
        assertEquals(listOf("\u8fd9\u6b21\u7684\u4efb\u52a1"), u.all)
    }

    @Test fun savedEventEmitted() = runTest {
        val store = memStore()
        val events = mutableListOf<RunEvent>()
        val model = FakeModel(toolReply(memCall("memory_save", saveArgs("procedure", "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7", "\u70b9\u5916\u5356\u5148\u6bd4\u4ef7"))), finishReply)
        AgentLoop(model, toolDispatcher(FakeScreen(), memory = store, utterances = UserUtterances()), "B",
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } }, memory = store).run("\u8bb0\u4f4f:\u70b9\u5916\u5356\u5148\u6bd4\u4ef7")
        assertEquals(listOf(RunEvent.MemorySaved(0, "id1", "procedure", "pending")), events.filterIsInstance<RunEvent.MemorySaved>().map { it.copy(atMs = 0) })
    }

    @Test fun updateAndDeleteUseStableIdAndKeepUndoableRecords() {
        val store = memStore()
        val original = store.add(MemoryKind.preference, "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow().item
        val said = UserUtterances().apply {
            add("\u628a\u5916\u5356\u90a3\u6761\u6539\u6210\u4ee5\u540e\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471")
            add("\u518d\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389")
        }
        val d = dispatcher(store, said)
        d.search("\u5916\u5356")
        val updated = d.run("memory_edit", editArgs("update", original.id, "\u628a\u5916\u5356\u90a3\u6761\u6539\u6210\u4ee5\u540e\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471", "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471"))
        assertEquals("true", updated.s("ok")); assertEquals("update", updated.s("op")); assertEquals(original.id, updated.s("id"))
        assertEquals("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471", store.items.value.single().content)
        assertEquals(original.content, store.items.value.single().replaces)
        assertEquals("\u628a\u5916\u5356\u90a3\u6761\u6539\u6210\u4ee5\u540e\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471", store.items.value.single().source.quote)

        val deleted = d.run("memory_edit", editArgs("delete", original.id, "\u518d\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"))
        assertEquals("true", deleted.s("ok")); assertEquals("true", deleted.s("deleted"))
        assertTrue(store.items.value.isEmpty())
        assertEquals(listOf(NoteKind.updated, NoteKind.forgot), MemoryExtractor.notes(d.savedChanges).map { it.kind })
        assertTrue(store.undo((d.savedChanges[1] as Change.Forgot).undoToken))
        assertTrue(store.undo((d.savedChanges[0] as Change.Updated).undoToken))
        assertEquals(listOf(original), store.items.value)
    }

    @Test fun editRequiresCurrentExplicitRequest() {
        val store = memStore()
        val item = store.add(MemoryKind.fact, "\u7528\u6237\u5bb6\u4f4f\u6d66\u4e1c", emptyList(), MemorySource("manual", atMs = 1)).getOrThrow().item
        val said = UserUtterances().apply {
            addPreviousConfirmation("\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae", "\u6211\u5efa\u8bae\u53eb\u6211\u77e5\u5fae\uff0c\u4f60\u89c9\u5f97\u600e\u4e48\u6837?", "succeeded")
            add("\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f")
            add("\u4e0d\u8981\u5220\u6389\u90a3\u6761\u8bb0\u5fc6")
            add("\u4e0d\u8981\u4fee\u6539\u90a3\u6761\u8bb0\u5fc6")
            add("\u4e0d\u8981\u5fd8\u8bb0\u90a3\u6761\u8bb0\u5fc6")
        }
        val d = dispatcher(store, said)
        d.search("\u6d66\u4e1c")
        val oldQuote = d.run("memory_edit", editArgs("delete", item.id, "\u55ef\uff0c\u597d\u7684\uff0c\u77e5\u5fae"))
        assertEquals("quote_not_from_user", oldQuote.s("error"))
        val noRequest = d.run("memory_edit", editArgs("update", item.id, "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f", "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f"))
        assertEquals("edit_not_requested", noRequest.s("error"))
        for ((op, quote) in listOf(
            "delete" to "\u4e0d\u8981\u5220\u6389\u90a3\u6761\u8bb0\u5fc6",
            "delete" to "\u5220\u6389\u90a3\u6761\u8bb0\u5fc6",
            "update" to "\u4e0d\u8981\u4fee\u6539\u90a3\u6761\u8bb0\u5fc6",
            "update" to "\u4fee\u6539\u90a3\u6761\u8bb0\u5fc6",
            "delete" to "\u4e0d\u8981\u5fd8\u8bb0\u90a3\u6761\u8bb0\u5fc6",
        )) {
            val negated = d.run("memory_edit", editArgs(op, item.id, quote, if (op == "update") "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f" else null))
            assertEquals(quote, "edit_not_requested", negated.s("error"))
        }
        assertEquals(listOf(item), store.items.value)
        assertTrue(d.savedChanges.isEmpty())
    }

    @Test fun editMissingIdDoesNothing() {
        val store = memStore()
        val d = dispatcher(store, UserUtterances().apply { add("\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389") })
        d.search("\u4e0d\u5b58\u5728")
        val result = d.run("memory_edit", editArgs("delete", "missing", "\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"))
        assertEquals("not_found", result.s("error"))
        assertTrue(d.savedChanges.isEmpty())
    }

    @Test fun editRequiresIdInLatestSearchCandidates() {
        val store = memStore()
        val first = store.add(MemoryKind.fact, "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", listOf("\u5916\u5356"), MemorySource("manual", atMs = 1)).getOrThrow().item
        val second = store.add(MemoryKind.fact, "\u7528\u6237\u5bb6\u4f4f\u6d66\u4e1c", listOf("\u4f4f\u5740"), MemorySource("manual", atMs = 1)).getOrThrow().item
        val original = store.items.value
        val d = dispatcher(store, UserUtterances().apply { add("\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389") })

        val noSearch = d.run("memory_edit", editArgs("delete", first.id, "\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"))
        assertEquals("not_found", noSearch.s("error"))
        assertEquals(original, store.items.value)

        d.search("\u6ca1\u6709\u5339\u914d")
        val emptySearch = d.run("memory_edit", editArgs("delete", first.id, "\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"))
        assertEquals("not_found", emptySearch.s("error"))
        assertEquals(original, store.items.value)

        d.search("\u5916\u5356")
        val notCandidate = d.run("memory_edit", editArgs("delete", second.id, "\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"))
        assertEquals("not_found", notCandidate.s("error"))
        assertEquals(original, store.items.value)
        assertTrue(d.savedChanges.isEmpty())
    }

    @Test fun multipleCandidatesNeedExactIdInCurrentQuote() {
        val store = memStore()
        val first = store.add(MemoryKind.fact, "\u7528\u6237\u5bb6\u4f4f\u6d66\u4e1c", listOf("\u4f4f\u5740"), MemorySource("manual", atMs = 1)).getOrThrow().item
        val second = store.add(MemoryKind.fact, "\u7528\u6237\u5bb6\u4f4f\u5f20\u6c5f", listOf("\u4f4f\u5740"), MemorySource("manual", atMs = 1)).getOrThrow().item
        val generic = "\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"
        val exact = "\u628a ${first.id} \u90a3\u6761\u8bb0\u5fc6\u5220\u6389"
        val d = dispatcher(store, UserUtterances().apply { add(generic); add(exact) })
        d.search("\u4f4f\u5740")

        val ambiguous = d.run("memory_edit", editArgs("delete", first.id, generic))
        assertEquals("ambiguous_target", ambiguous.s("error"))
        assertEquals(listOf(first, second), store.items.value)
        assertTrue(d.savedChanges.isEmpty())

        val deleted = d.run("memory_edit", editArgs("delete", first.id, exact))
        assertEquals("true", deleted.s("ok"))
        assertEquals(listOf(second), store.items.value)
        assertEquals(1, d.savedChanges.size)
    }

    @Test fun editRunRecordKeepsOperationButNoMemoryText() = runTest {
        val store = memStore()
        val item = store.add(MemoryKind.fact, "\u7528\u6237\u89c9\u5f97\u65e7\u540d\u5b57\u4e0d\u597d", emptyList(), MemorySource("manual", atMs = 1)).getOrThrow().item
        val events = mutableListOf<RunEvent>()
        val model = FakeModel(
            toolReply(memCall("memory_search", buildJsonObject { put("query", "\u65e7\u540d\u5b57") })),
            toolReply(memCall("memory_edit", editArgs("delete", item.id, "\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"))),
            finishReply,
        )
        AgentLoop(model, toolDispatcher(FakeScreen(), memory = store, utterances = UserUtterances()), "B",
            sink = object : RunSink { override fun event(e: RunEvent) { events += e } }, memory = store).run("\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389")
        val record = events.filter { it is RunEvent.ModelReply || it is RunEvent.ToolResult }.joinToString("\n") { RunEvent.encode(it) }
        assertTrue(record.contains("memory_edit")); assertTrue(record.contains("delete")); assertTrue(record.contains(item.id))
        assertFalse(record.contains("\u7528\u6237\u89c9\u5f97\u65e7\u540d\u5b57\u4e0d\u597d")); assertFalse(record.contains("\u628a\u90a3\u6761\u8bb0\u5fc6\u5220\u6389"))
        assertEquals(1, events.filterIsInstance<RunEvent.ToolResult>().count { "memory_edit" in RunEvent.encode(it) })
    }
}
