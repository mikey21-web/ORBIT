package com.orbit.assistant.task

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.replay.Anchors
import com.orbit.assistant.core.screen.map.ScreenGraph
import com.orbit.assistant.core.screen.map.ScreenMapStore
import com.orbit.assistant.settings.MemorySwitches
import com.orbit.assistant.core.assembly.knownTools
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** \u5185\u5b58\u91cc\u7684\u5c4f\u56fe\u4ed3\u5e93,\u53ef\u914d\u7f6e save \u629b\u9519\u3002 */
private class MemStore(private val graphs: MutableMap<String, ScreenGraph> = mutableMapOf()) : ScreenMapStore {
    var failSave = false
    override fun load(app: String) = graphs[app]
    override fun save(app: String, graph: ScreenGraph) {
        if (failSave) throw RuntimeException("write failed")
        graphs[app] = graph
    }
    override fun apps() = graphs.keys.toList()
}

class RunLearningScreenMapTest {
    private val catalog = GuideCatalog.loadBundled()

    private fun tapEvent(before: List<String>, after: List<String>, pkg: String = "p.a") = RunEvent.ActionTarget(
        atMs = 0, step = 1, tool = "tap", argsJson = "{}", target = null,
        before = Anchors(pkg, before), after = Anchors(pkg, after), effective = true,
    )

    private fun aftermath(events: () -> List<RunEvent>) = RunAftermath(
        "conv-1", "run-1", "\u70b9\u5916\u5356", TaskState.Succeeded("ok"), emptyList(), emptyList(), listOf("x"), emptySet(), knownTools(),
        events = events,
    )

    private fun learn(store: ScreenMapStore, events: List<RunEvent>) = runBlocking {
        RunLearning(MemorySwitches(), null, MapSkills(), catalog, null, null, { "id" }, screenMaps = store)
            .learn(aftermath({ events }))
    }

    @Test fun growsGraphFromRunEvents() {
        val store = MemStore()
        learn(store, listOf(tapEvent(listOf("\u9996\u9875"), listOf("\u8bbe\u7f6e"))))
        val g = store.load("p.a")!!
        assertEquals(2, g.nodes.size)
        // \u8ba4\u5f97\u51fa\u4e24\u5c4f\u5404\u5e26\u9aa8\u67b6\u951a\u70b9
        assertNotNull(g.nodes.values.firstOrNull { it.anchors.containsKey("\u9996\u9875") })
        assertNotNull(g.nodes.values.firstOrNull { it.anchors.containsKey("\u8bbe\u7f6e") })
    }

    @Test fun emptyEventsNoGraphNoThrow() {
        val store = MemStore()
        learn(store, emptyList())
        assertNull(store.load("p.a"))
    }

    @Test fun writeFailureDoesNotThrow() {
        val store = MemStore().apply { failSave = true }
        // \u4e0d\u629b\u3001\u7ed3\u5c40\u7167\u65e7(learn \u8fd4\u56de notes)
        val notes = learn(store, listOf(tapEvent(listOf("\u9996\u9875"), listOf("\u8bbe\u7f6e"))))
        assertEquals("run-1", notes.runId)
    }
}
