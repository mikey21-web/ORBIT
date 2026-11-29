package com.orbit.assistant.core.agent

import com.orbit.assistant.core.learn.knowledge.KnowledgeEntry
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.learn.knowledge.Surface
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.map.ScreenGraph
import com.orbit.assistant.core.screen.map.ScreenMapStore
import com.orbit.assistant.core.screen.map.ScreenNode
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.assembly.toolDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5e26\u56fa\u5b9a\u5143\u7d20\u7684\u4e00\u5c4f,peek \u4e5f\u8fd4\u56de\u540c\u4e00\u5c4f,\u8ba4\u5c4f\u8ba4\u5f97\u51fa\u3002 */
private class MapScreen(private val els: List<UiElement>, private val pkg: String = "p.a") : ScreenPort by FakeScreen() {
    var peekCount = 0
    override suspend fun snapshot() = ScreenSnapshot("s", pkg, els, 1080, 2400)
    override suspend fun peek(): ScreenSnapshot {
        peekCount++
        return ScreenSnapshot("peek", pkg, els, 1080, 2400)
    }
}

private class MemMapStore(private val graphs: Map<String, ScreenGraph>) : ScreenMapStore {
    override fun load(app: String) = graphs[app]
    override fun save(app: String, graph: ScreenGraph) {}
    override fun apps() = graphs.keys.toList()
}

class AgentLoopScreenMapTest {
    private val graph = ScreenGraph("p.a", mapOf(
        "home" to ScreenNode("home", "p.a", anchors = mapOf("\u9996\u9875" to 1, "\u6211\u7684" to 1)),
        "search" to ScreenNode("search", "p.a", anchors = mapOf("\u641c\u7d22" to 1, "\u7ed3\u679c" to 1)),
    ))

    private fun el(id: String, name: String) =
        UiElement(id, "text", name, 100, 100, listOf(0, 0, 999, 60), null, true, false, false)

    private fun call(name: String, args: String = "{}") = Part.ToolCall("k$name${args.hashCode()}", name, args)
    private fun reply(vararg c: Part.ToolCall) = com.orbit.assistant.core.model.ModelReply(
        c.toList(), com.orbit.assistant.core.model.StopReason.ToolUse, null)

    private fun run(screen: ScreenPort, store: ScreenMapStore?, vararg script: Any): List<Message> {
        val knowledge = KnowledgeStore(listOf(KnowledgeEntry("alpha", "alpha", Surface.Android, listOf("p.a"),
            emptyList(), listOf("alpha"), null, "", "APP.md\u6b63\u6587")))
        val model = FakeModel(*script)
        runBlocking { AgentLoop(model, toolDispatcher(screen), "B", knowledge = knowledge, screenMaps = store).run("\u968f\u4fbf") }
        return model.requests.last()
    }

    private fun List<Message>.screenMaps() = filter { ContextBuilder.kindOf(it) == ContextKind.ScreenMap }
        .map { "${ContextBuilder.sourceOf(it)}\n${ContextBuilder.bodyOf(it)}" }

    private val finish = com.orbit.assistant.core.testing.answerReply("ok")

    @Test fun injectsScreenMapAfterAppKnowledgeOnForeground() {
        val msgs = run(MapScreen(listOf(el("@h", "\u9996\u9875"), el("@m", "\u6211\u7684"))), MemMapStore(mapOf("p.a" to graph)),
            reply(call("phone_observe")), reply(call("phone_list_elements")), finish)
        assertTrue(msgs.refs().toString(), msgs.refs().any { it.contains("APP.md\u6b63\u6587") })
        val maps = msgs.screenMaps()
        assertEquals(1, maps.size)
        val map = maps.single()
        assertTrue(map.contains("\u5c4f\uff082\uff09"))
        assertTrue(map.contains("\u9996\u9875"))
        assertTrue(map.contains("\u6211\u7684"))
        assertTrue(map.contains("\u641c\u7d22"))
        assertTrue(map.contains("\u7ed3\u679c"))
        assertTrue(map.contains("\u73b0\u5728\u5728\u300c")) // \u8ba4\u5f97\u51fa\u5f53\u524d\u5c4f → \u5e26\u4f4d\u7f6e
    }

    @Test fun noScreenMapWhenNoGraph() {
        val msgs = run(MapScreen(listOf(el("@h", "\u9996\u9875"))), MemMapStore(emptyMap()),
            reply(call("phone_observe")), reply(call("phone_list_elements")), finish)
        assertTrue(msgs.refs().any { it.contains("APP.md\u6b63\u6587") })
        assertEquals(0, msgs.screenMaps().size)
    }

    @Test fun noScreenMapWhenScreenUnreadable() {
        // \u8bfb\u4e0d\u5230\u5c4f\uff08peek \u629b\u5f02\u5e38 → ScreenSession \u515c\u5e95\u4e3a null\uff09\uff0c\u4e0d\u6ce8\u5165\u5c4f\u56fe\uff0c\u4efb\u52a1\u7167\u5e38
        val unreadable = object : ScreenPort by FakeScreen() {
            override suspend fun peek(): ScreenSnapshot = throw RuntimeException("unreadable")
        }
        val msgs = run(unreadable, MemMapStore(mapOf("p.a" to graph)),
            reply(call("phone_observe")), reply(call("phone_list_elements")), finish)
        assertEquals(0, msgs.screenMaps().size)
    }

    @Test fun doesNotReReadScreenAfterInjection() {
        // \u6ce8\u8fc7\u4e00\u6b21\u5c4f\u56fe\u4e4b\u540e,\u540c App \u540e\u7eed\u6b65\u9aa4\u4e0d\u518d\u8bfb\u5c4f\u8bfb\u76d8(\u53bb\u91cd\u5728\u524d,\u522b\u6bcf\u6b65\u90fd peek)
        val screen = MapScreen(listOf(el("@h", "\u9996\u9875"), el("@m", "\u6211\u7684")))
        val msgs = run(screen, MemMapStore(mapOf("p.a" to graph)),
            reply(call("phone_observe")), reply(call("phone_list_elements")), finish)
        assertEquals(1, msgs.screenMaps().size)
        assertEquals(1, screen.peekCount)
    }

    @Test fun screenMapSurvivesCompression() {
        val model = FakeModel(reply(call("phone_observe")),
            *(1..15).map { reply(call("wait", """{"seconds":${it / 10.0}}""")) }.toTypedArray(), finish, contextTokens = 100)
        runBlocking {
            AgentLoop(model, toolDispatcher(MapScreen(listOf(el("@h", "\u9996\u9875"), el("@m", "\u6211\u7684")))),
                "B", knowledge = KnowledgeStore(listOf(KnowledgeEntry("alpha", "alpha", Surface.Android, listOf("p.a"),
                    emptyList(), listOf("alpha"), null, "", "APP.md\u6b63\u6587"))),
                screenMaps = MemMapStore(mapOf("p.a" to graph))).run("\u968f\u4fbf")
        }
        val last = model.requests.last()
        assertEquals(1, last.screenMaps().size)
        assertTrue(last.any { m -> m.plainText().startsWith(ContextCompressor.HEADER) })
    }

    private fun List<Message>.refs() = filter { ContextBuilder.kindOf(it) == ContextKind.AppKnowledge }
        .map { "${ContextBuilder.sourceOf(it)}\n${ContextBuilder.bodyOf(it)}" }
}
