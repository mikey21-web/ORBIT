package com.orbit.assistant.core.screen.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** \u5185\u5b58\u91cc\u7684\u5c4f\u56fe\u4ed3\u5e93,\u8bb0\u5f55\u5199\u5165,\u53ef\u914d\u7f6e save \u629b\u9519\u3002 */
private class MemStore(private val graphs: MutableMap<String, ScreenGraph> = mutableMapOf()) : ScreenMapStore {
    var failSave = false
    override fun load(app: String) = graphs[app]
    override fun save(app: String, graph: ScreenGraph) {
        if (failSave) throw RuntimeException("write failed")
        graphs[app] = graph
    }
    override fun apps() = graphs.keys.toList()
}

class ScreenMapGrowerTest {
    private fun node(id: String, app: String, anchors: Map<String, Int>) =
        ScreenNode(id = id, app = app, anchors = anchors)

    @Test fun growMergesFragmentIntoStoredGraph() {
        val store = MemStore(mutableMapOf(
            "p.a" to ScreenGraph("p.a", mapOf("home" to node("home", "p.a", mapOf("\u9996\u9875" to 2)))),
        ))
        val fragment = ScreenGraph("p.a", mapOf(
            "home" to node("home", "p.a", mapOf("\u9996\u9875" to 1, "\u6211\u7684" to 1)),
            "editor" to node("editor", "p.a", mapOf("\u65b0\u7b14\u8bb0" to 1)),
        ))
        ScreenMapGrower.grow(store, mapOf("p.a" to fragment))
        val g = store.load("p.a")!!
        assertEquals(setOf("home", "editor"), g.nodes.keys)
        assertEquals(mapOf("\u9996\u9875" to 3, "\u6211\u7684" to 1), g.nodes["home"]!!.anchors)
    }

    @Test fun growCreatesGraphWhenNoneStored() {
        val store = MemStore()
        ScreenMapGrower.grow(store, mapOf("p.a" to ScreenGraph("p.a", mapOf("home" to node("home", "p.a", mapOf("\u9996\u9875" to 1))))))
        assertNotNull(store.load("p.a"))
    }

    @Test fun growSkipsEmptyFragment() {
        val store = MemStore()
        ScreenMapGrower.grow(store, mapOf("p.a" to ScreenGraph("p.a", emptyMap())))
        assertNull(store.load("p.a"))
    }

    @Test fun growLeavesOtherAppsUntouched() {
        val store = MemStore(mutableMapOf("p.other" to ScreenGraph("p.other", mapOf("x" to node("x", "p.other", mapOf("\u5b57" to 1))))))
        ScreenMapGrower.grow(store, mapOf("p.a" to ScreenGraph("p.a", mapOf("home" to node("home", "p.a", mapOf("\u9996\u9875" to 1))))))
        assertEquals(1, store.load("p.other")!!.nodes.size)
    }
}
