package com.orbit.assistant.knowledge

import com.orbit.assistant.core.learn.replay.Anchors
import com.orbit.assistant.core.learn.replay.MAX_ROUTE_STEPS
import com.orbit.assistant.core.learn.replay.Route
import com.orbit.assistant.core.learn.replay.RouteStep
import org.junit.Assert.assertThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileRouteStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun route(id: String, pkg: String, used: Long) = Route(id, "\u6a21\u677f$id", 0, listOf(pkg), emptyMap(), emptyList(), lastUsedMs = used)

    @Test fun evictsLeastRecentlyUsedBeyondMax() {
        val dir = tmp.newFolder("routes")
        val store = FileRouteStore(dir, max = 2)
        store.put(route("a", "com.a", 10))
        store.put(route("b", "com.b", 5))
        store.put(route("c", "com.a", 20))
        assertEquals(setOf("a", "c"), store.all().map { it.id }.toSet())
        assertEquals(2, store.count())
        assertTrue(File(dir, "com.a/c.json").isFile)
        // \u6362\u4e00\u4e2a\u5b9e\u4f8b\u8bfb\u56de\u6765\u4e5f\u4e00\u6837
        assertEquals(setOf("a", "c"), FileRouteStore(dir, max = 2).all().map { it.id }.toSet())
    }

    @Test fun putSameIdReplaces() {
        val store = FileRouteStore(tmp.newFolder("routes"))
        store.put(route("a", "com.a", 1))
        store.put(route("a", "com.b", 2))
        assertEquals(listOf("com.b"), store.all().single().packages)
    }

    @Test fun clearRemovesAll() {
        val dir = tmp.newFolder("routes")
        val store = FileRouteStore(dir)
        store.put(route("a", "com.a", 1)); store.put(route("b", "com.b", 2))
        store.remove("a")
        assertEquals(listOf("b"), store.all().map { it.id })
        store.clear()
        assertEquals(0, store.count())
        assertTrue(store.all().isEmpty())
    }

    @Test fun putReplacingKeepsSuccessesAndDropsOld() {
        val store = FileRouteStore(tmp.newFolder("routes"))
        store.put(route("old", "com.a", 1).copy(template = "\u6253\u5f00A", successes = 3))
        store.putReplacing(route("new", "com.b", 2).copy(template = "\u6253\u5f00A"))
        val r = store.all().single()
        assertEquals("new", r.id); assertEquals(3, r.successes)
    }

    @Test fun tooLargeRouteRefusedAndOldKept() {
        val store = FileRouteStore(tmp.newFolder("routes"))
        store.put(route("a", "com.a", 1))
        val step = RouteStep("phone_back", "{}", null, Anchors(null, emptyList()), Anchors(null, emptyList()))
        val big = route("a", "com.a", 2).copy(steps = List(MAX_ROUTE_STEPS + 1) { step })
        assertThrows(IllegalArgumentException::class.java) { store.put(big) }
        assertEquals(1L, store.all().single().lastUsedMs)
    }

    @Test fun brokenFileIsDropped() {
        val dir = tmp.newFolder("routes")
        File(dir, "com.a").mkdirs(); File(dir, "com.a/x.json").writeText("{")
        val store = FileRouteStore(dir)
        store.put(route("a", "com.a", 1))
        assertEquals(listOf("a"), store.all().map { it.id })
    }

    // \u4e24\u4e2a\u4efb\u52a1\u540c\u65f6\u7ed9\u540c\u4e00\u6761\u8def\u7ebf\u8bb0\u6570:\u8bfb\u6539\u5199\u4e00\u6b21\u5b8c\u6210,\u4e00\u6b21\u4e5f\u4e0d\u4e22
    @Test fun updateIsAtomicAcrossThreads() {
        val store = FileRouteStore(tmp.newFolder("routes"))
        store.put(route("a", "p.one", 1))
        val threads = List(2) { Thread { repeat(50) { store.update("a") { it.copy(successes = it.successes + 1) } } } }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertEquals(100, store.all().single().successes)
        // \u6ca1\u6709\u8fd9\u6761\u3001\u6216\u4e0d\u6539\u65f6\u4ec0\u4e48\u4e5f\u4e0d\u505a
        store.update("missing") { error("not called") }
        store.update("a") { null }
        assertEquals(100, store.all().single().successes)
    }
}
