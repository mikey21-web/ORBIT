package com.orbit.assistant.core.learn.replay

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteCodecTest {
    @Test fun roundTrip() {
        val r = Route(
            id = "r1", template = "\u5728\u5907\u5fd8\u5f55\u91cc\u5199{1}", slots = 1, packages = listOf("com.notes"),
            appVersions = mapOf("com.notes" to "5.2"),
            steps = listOf(
                RouteStep("phone_launch_app", """{"package":"com.notes"}""", null, Anchors(null, emptyList()), Anchors("com.notes", listOf("\u5907\u5fd8\u5f55"))),
                RouteStep("phone_tap", "{}", Selector("button", "\u65b0\u5efa", "n:id/new", listOf(1, 2, 3, 4), 0), Anchors("com.notes", listOf("\u5907\u5fd8\u5f55")), Anchors("com.notes", listOf("\u5b8c\u6210"))),
            ),
            successes = 2, consecutiveMisses = 1, missStep = 1, disabled = false, lastUsedMs = 123,
        )
        assertEquals(r, RouteCodec.decode(RouteCodec.encode(r)))
    }

    @Test fun replacingKeepsSuccessesOfSameTemplate() {
        val store = object : RouteStore {
            val m = linkedMapOf<String, Route>()
            override fun all() = m.values.toList()
            override fun put(r: Route) { m[r.id] = r }
            override fun remove(id: String) { m.remove(id) }
            override fun clear() = m.clear()
            override fun count() = m.size
        }
        fun route(id: String, t: String, s: Int) = Route(id, t, 0, listOf("com.a"), emptyMap(), emptyList(), successes = s, lastUsedMs = 1)
        store.put(route("old", "\u6253\u5f00A", 4))
        store.put(route("other", "\u6253\u5f00B", 1))
        store.putReplacing(route("new", "\u6253\u5f00A", 0))
        assertEquals(setOf("new", "other"), store.all().map { it.id }.toSet())
        assertEquals(4, store.all().first { it.id == "new" }.successes)
    }

    @Test fun samePathKeepsMissCountersChangedPathResets() {
        val step = RouteStep("phone_back", "{}", null, Anchors(null, emptyList()), Anchors(null, listOf("\u7532")))
        val old = Route("o", "t", 0, emptyList(), emptyMap(), listOf(step), successes = 2, consecutiveMisses = 2, missStep = 0, disabled = true, lastUsedMs = 1)
        // \u951a\u70b9\u7565\u6709\u4e0d\u540c\u4ecd\u662f\u540c\u4e00\u6761\u8def
        val same = replacing(old.copy(id = "n", successes = 0, consecutiveMisses = 0, missStep = null, disabled = false,
            steps = listOf(step.copy(after = Anchors(null, listOf("\u4e59"))))), listOf(old))
        assertEquals(listOf(2, 2, 0), listOf(same.successes, same.consecutiveMisses, same.missStep))
        assertEquals(true, same.disabled)
        val changed = replacing(Route("n", "t", 0, emptyList(), emptyMap(), listOf(step.copy(tool = "phone_press_key", argsJson = """{"key":"enter"}""")), lastUsedMs = 2), listOf(old))
        assertEquals(listOf(2, 0, null), listOf(changed.successes, changed.consecutiveMisses, changed.missStep))
        assertEquals(false, changed.disabled)
    }
}
