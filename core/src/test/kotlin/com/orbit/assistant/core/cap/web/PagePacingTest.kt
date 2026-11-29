package com.orbit.assistant.core.cap.web

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import com.orbit.assistant.core.screen.uistate.IdleScroll
import com.orbit.assistant.core.screen.uistate.PageLimitReached
import com.orbit.assistant.core.screen.uistate.PlacePace
import com.orbit.assistant.core.screen.uistate.dwellStopped
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** \u4e00\u9875\u4e00\u9875\u770b\u7684\u8282\u594f:\u7b2c\u4e00\u9875\u4e0d\u7b49\u3001\u505c\u591f\u4e86\u4e0d\u7b49\u3001\u6362\u7f51\u7ad9\u4e0d\u7b49,\u505c\u7559\u6709\u4e0a\u4e0b\u9650\u4e14\u968f\u770b\u8fc7\u7684\u9875\u6570\u53d8\u957f\u3002 */
class PagePacingTest {
    private val limits = PagePacing.Limits()

    @Test
    fun `first page on a site has no dwell`() {
        val p = PagePacing.human(Random(1))
        assertEquals(0, p.waitBefore("shop.example.com", 0))
        assertEquals(0, p.noteLoad("https://shop.example.com/", 0))
        assertEquals(0, p.waitBefore("shop.example.com", 10))
    }

    @Test
    fun `second page dwell is within the first range and counts elapsed time`() {
        repeat(50) { seed ->
            val p = PagePacing.human(Random(seed))
            p.noteLoad("https://shop.example.com/", 0)
            val dwell = p.noteLoad("https://shop.example.com/list?page=2", 1_000)
            assertTrue("$dwell", dwell in limits.firstDwellMs)
            assertEquals(dwell, p.waitBefore("shop.example.com", 1_000))
            // \u6a21\u578b\u81ea\u5df1\u60f3\u3001\u8bfb\u82b1\u6389\u7684\u65f6\u95f4\u7b97\u5728\u505c\u7559\u91cc
            assertEquals(dwell - 1_500, p.waitBefore("shop.example.com", 2_500))
            assertEquals(0, p.waitBefore("shop.example.com", 1_000 + dwell))
            assertEquals(0, p.waitBefore("shop.example.com", 100_000))
        }
    }

    @Test
    fun `dwell grows with pages seen and never passes the cap`() {
        val p = PagePacing.human(Random(7))
        var last = 0L
        var t = 0L
        for (n in 1..30) {
            val d = p.noteLoad("https://shop.example.com/p$n", t)
            if (n >= 2) {
                val extra = (n - 2).toLong()
                val lo = (limits.firstDwellMs.first + extra * limits.perPageMs.first).coerceAtMost(limits.maxDwellMs)
                assertTrue("page $n: $d", d in lo..limits.maxDwellMs)
            }
            last = d
            t += 15_000
        }
        assertEquals(limits.maxDwellMs, last)
        assertTrue(p.waitBefore("shop.example.com", t - 15_000) <= limits.maxDwellMs)
    }

    @Test
    fun `another site does not wait and subdomains are the same site`() {
        val p = PagePacing.human(Random(3))
        p.noteLoad("https://www.shop.example.com/", 0)
        p.noteLoad("https://m.shop.example.com/item/1", 100)
        // \u540c\u4e00\u4e2a\u53ef\u6ce8\u518c\u57df\u540d:\u7b2c\u4e8c\u9875
        assertTrue(p.waitBefore("example.com", 200) > 0)
        // \u522b\u7684\u7f51\u7ad9:\u4e0d\u7b49;\u5230\u4e86\u522b\u7684\u7f51\u7ad9\u4e4b\u540e,\u56de\u539f\u7f51\u7ad9\u7684\u52a8\u4f5c\u4e5f\u4e0d\u6309\u539f\u7f51\u7ad9\u90a3\u4e00\u9875\u7b49
        assertEquals(0, p.waitBefore("news.example.org", 200))
        assertEquals(0, p.noteLoad("https://news.example.org/", 300))
        assertEquals(0, p.waitBefore("shop.example.com", 400))
    }

    @Test
    fun `pages outside the window no longer count`() {
        val p = PagePacing.human(Random(5))
        p.noteLoad("https://shop.example.com/", 0)
        // \u8fc7\u4e86\u65f6\u95f4\u7a97,\u518d\u6765\u53c8\u662f\u8fd9\u4e2a\u7f51\u7ad9\u7684\u7b2c\u4e00\u9875
        assertEquals(0, p.noteLoad("https://shop.example.com/again", limits.windowMs + 1))
    }

    @Test
    fun `off never waits`() {
        val p = PagePacing.Off
        p.noteLoad("https://shop.example.com/", 0)
        p.noteLoad("https://shop.example.com/2", 1)
        assertEquals(0, p.waitBefore("shop.example.com", 2))
    }

    @Test
    fun `dwell waits only for the rest and only on url changes`() = runBlocking {
        var now = 0L
        val slept = mutableListOf<Long>()
        val waited = mutableListOf<Long>()
        val d = PageDwell(PagePacing.human(Random(11)), clock = { now }, sleep = { slept += it; now += it })
        d.onWait = { waited += it }
        d.seen("https://shop.example.com/")
        assertEquals(0, d.before())
        // \u540c\u4e00\u9875(\u53ea\u5dee #)\u4e0d\u7b97\u65b0\u7684\u4e00\u9875
        d.seen("https://shop.example.com/#top")
        assertEquals(0, d.before())
        d.seen("https://shop.example.com/list?page=2")
        now += 1_000
        val w = d.before()
        assertTrue("$w", w in (limits.firstDwellMs.first - 1_000)..(limits.firstDwellMs.last - 1_000))
        assertEquals(listOf(w), slept)
        assertEquals(listOf(w), waited)
        // \u505c\u591f\u4e86:\u4e0b\u4e00\u4e2a\u52a8\u4f5c\u4e0d\u518d\u7b49
        assertEquals(0, d.before())
        // \u52a0\u8f7d\u4e86\u66f4\u591a:\u53c8\u662f\u4e00\u9875
        d.loadedMore()
        assertTrue(d.before() > 0)
        // \u6253\u5f00\u522b\u7684\u7f51\u7ad9\u4e0d\u7b49
        d.seen("https://shop.example.com/list?page=3")
        assertEquals(0, d.before("https://news.example.org/"))
    }

    @Test
    fun `careful sites dwell longer within their own cap`() {
        val c = PagePacing.Limits.CAREFUL
        repeat(30) { seed ->
            val p = PagePacing.human(Random(seed))
            var t = 0L
            for (n in 1..20) {
                val d = p.noteLoad("https://jobs.example.com/p$n", t, PlacePace.CAREFUL)
                if (n == 2) assertTrue("$d", d in c.firstDwellMs)
                if (n >= 2) assertTrue("page $n: $d", d in c.firstDwellMs.first..c.maxDwellMs)
                t += 40_000
            }
        }
        // \u666e\u901a\u7f51\u7ad9\u7684\u8303\u56f4\u4e0d\u53d8
        val p = PagePacing.human(Random(2))
        p.noteLoad("https://shop.example.com/", 0)
        assertTrue(p.noteLoad("https://shop.example.com/2", 1) in limits.firstDwellMs)
        assertTrue(c.firstDwellMs.first > limits.firstDwellMs.last && c.maxDwellMs > limits.maxDwellMs)
    }

    /** \u8bbe\u4e86\u4e0a\u9650\u7684\u8282\u594f:\u666e\u901a\u7f51\u7ad9 [CAP] \u9875,\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684\u7f51\u7ad9 [CAREFUL_CAP] \u9875\u3002 */
    private fun capped(seed: Int) = PagePacing.human(
        Random(seed), limits = PagePacing.Limits(pageCap = CAP), careful = PagePacing.Limits.CAREFUL.copy(pageCap = CAREFUL_CAP),
    )

    @Test
    fun `no page cap by default so reading tasks and unattended runs can finish`() {
        assertEquals(null, limits.pageCap)
        assertEquals(null, PagePacing.Limits.CAREFUL.pageCap)
        val p = PagePacing.human(Random(3))
        repeat(200) { p.noteLoad("https://jobs.example.com/p$it", it * 1_000L, PlacePace.CAREFUL) }
        assertFalse(p.capReached("jobs.example.com", PlacePace.CAREFUL))
        assertFalse(p.capReached("jobs.example.com"))
    }

    @Test
    fun `page cap counts pages per site in the task and resets when the user answers`() {
        val p = capped(4)
        repeat(CAP - 1) { p.noteLoad("https://shop.example.com/p$it", it * 60_000L) }
        assertFalse(p.capReached("shop.example.com"))
        p.noteLoad("https://www.shop.example.com/last", 3_000_000)
        // \u8fc7\u4e86\u65f6\u95f4\u7a97\u7684\u9875\u4e5f\u7b97:\u4e0a\u9650\u6309\u6574\u4e2a\u4efb\u52a1\u6570
        assertTrue(p.capReached("m.shop.example.com"))
        assertEquals(CAP, p.pagesOn("shop.example.com"))
        // \u522b\u7684\u7f51\u7ad9\u53e6\u7b97
        assertFalse(p.capReached("news.example.org"))
        p.userAnswered()
        assertFalse(p.capReached("shop.example.com"))
        // \u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684\u7f51\u7ad9\u4e0a\u9650\u66f4\u4f4e
        repeat(CAREFUL_CAP) { p.noteLoad("https://jobs.example.com/p$it", it.toLong(), PlacePace.CAREFUL) }
        assertTrue(p.capReached("jobs.example.com", PlacePace.CAREFUL))
        // \u4e0d\u8bbe\u8282\u594f\u65f6\u4e5f\u4e0d\u8bbe\u4e0a\u9650
        repeat(50) { PagePacing.Off.noteLoad("https://shop.example.com/p$it", 0) }
        assertFalse(PagePacing.Off.capReached("shop.example.com"))
    }

    @Test
    fun `page cap is lifted for a site once an outward action was done there`() {
        val p = capped(5)
        repeat(CAP) { p.noteLoad("https://jobs.example.com/p$it", it * 1_000L) }
        repeat(CAP) { p.noteLoad("https://shop.example.org/p$it", it * 1_000L) }
        assertTrue(p.capReached("jobs.example.com"))
        p.outwardDone("www.jobs.example.com")
        // \u505a\u8fc7\u5bf9\u5916\u52a8\u4f5c:\u8fd9\u4e2a\u7f51\u7ad9(\u540c\u4e00\u53ef\u6ce8\u518c\u57df\u540d)\u4e0d\u518d\u8bbe\u4e0a\u9650,\u505c\u7559\u7167\u65e7
        assertFalse(p.capReached("m.jobs.example.com"))
        val d = p.noteLoad("https://jobs.example.com/more", 100_000)
        assertTrue("$d", d > 0)
        assertEquals(d, p.waitBefore("jobs.example.com", 100_000))
        // \u7528\u6237\u7b54\u8bdd\u540e\u7167\u6837\u4e0d\u8bbe;\u522b\u7684\u7f51\u7ad9\u4e0d\u53d7\u5f71\u54cd
        p.userAnswered()
        repeat(CAP * 2) { p.noteLoad("https://jobs.example.com/x$it", 200_000L + it) }
        assertFalse(p.capReached("jobs.example.com"))
        repeat(CAP) { p.noteLoad("https://shop.example.org/y$it", 300_000L + it) }
        assertTrue(p.capReached("shop.example.org"))
    }

    @Test
    fun `the outward action itself passes the cap and only a done one lifts it`() = runBlocking {
        var now = 0L
        val d = PageDwell(PagePacing.human(Random(9), limits = PagePacing.Limits(pageCap = 2)), clock = { now }, sleep = { now += it })
        for (i in 1..2) { d.seen("https://jobs.example.com/p$i"); now += 60_000 }
        assertTrue(runCatching { d.before() }.exceptionOrNull() is PageLimitReached)
        // \u6b63\u5728\u505a\u7684\u5bf9\u5916\u52a8\u4f5c\u4e0d\u62e6;\u6ca1\u505a\u6210\u7684\u4e0d\u89e3\u9664\u4e0a\u9650
        d.outwardStart("jobs.example.com")
        d.before()
        d.outwardEnd("jobs.example.com", done = false)
        assertTrue(runCatching { d.before() }.exceptionOrNull() is PageLimitReached)
        d.outwardStart("jobs.example.com")
        d.outwardEnd("jobs.example.com", done = true)
        d.seen("https://jobs.example.com/p3")
        // \u89e3\u9664\u4e4b\u540e\u7167\u6837\u8865\u8db3\u505c\u7559
        assertTrue(d.before() > 0)
    }

    @Test
    fun `dwell refuses page changes past the cap but still scrolls`() = runBlocking {
        var now = 0L
        val d = PageDwell(PagePacing.human(Random(9), limits = PagePacing.Limits(pageCap = 3)), clock = { now }, sleep = { now += it })
        for (i in 1..3) { d.seen("https://shop.example.com/p$i"); now += 60_000; d.before(gate = false) }
        val e = runCatching { d.before() }.exceptionOrNull()
        assertTrue("$e", e is PageLimitReached && e.pages == 3 && e.cap == 3 && e.site == "shop.example.com")
        val result = dwellStopped(e as PageLimitReached).content
        assertEquals(JsonPrimitive("page_limit"), result["error"])
        assertTrue(result["message"].toString().contains("Orbit reached its per-task web page budget"))
        val budget = result["navigationBudget"] as JsonObject
        assertEquals(JsonPrimitive("web_pages"), budget["scope"])
        assertEquals(JsonPrimitive("shop.example.com"), budget["target"])
        assertEquals(JsonPrimitive(3), budget["used"])
        assertEquals(JsonPrimitive(3), budget["limit"])
        assertTrue(runCatching { d.before("https://shop.example.com/p4") }.exceptionOrNull() is PageLimitReached)
        // \u5f80\u4e0b\u6eda(\u4e0d\u770b\u4e0a\u9650)\u548c\u522b\u7684\u7f51\u7ad9\u7167\u5e38
        assertEquals(0, d.before(gate = false))
        assertEquals(0, d.before("https://news.example.org/"))
        // \u7528\u6237\u7b54\u8fc7\u8bdd:\u63a5\u7740\u770b
        d.userAnswered()
        assertEquals(0, d.before())
    }

    @Test
    fun `site pace comes from the lookup by host`() = runBlocking {
        var now = 0L
        val asked = mutableListOf<String>()
        val d = PageDwell(PagePacing.human(Random(6)), pace = { asked += it; if (it.endsWith("jobs.example.com")) PlacePace.CAREFUL else PlacePace.NORMAL },
            clock = { now }, sleep = { now += it })
        d.seen("https://www.jobs.example.com/a")
        d.seen("https://www.jobs.example.com/b")
        val w = d.before()
        assertTrue("$w", w in PagePacing.Limits.CAREFUL.firstDwellMs)
        // \u540c\u4e00\u4e2a\u4e3b\u673a\u53ea\u95ee\u4e00\u6b21
        assertEquals(listOf("jobs.example.com"), asked)
    }

    @Test
    fun `idle scrolls happen inside a long dwell only when a port is given`() = runBlocking {
        var now = 0L
        val slept = mutableListOf<Long>()
        val port = FakeWebPort()
        var idled = 0
        val d = PageDwell(PagePacing.human(Random(12)), idle = IdleScroll(Random(3)), clock = { now }, sleep = { slept += it; now += it })
        d.onIdleScroll = { idled += it }
        d.seen("https://shop.example.com/")
        d.seen("https://shop.example.com/2")
        val w = d.before(port = port)
        // \u505c\u591f\u7684\u603b\u65f6\u957f\u4e0d\u53d8,\u6eda\u4e86 1–3 \u4e0b
        assertEquals(w, slept.sum())
        val scrolls = port.calls.filter { it.startsWith("idle ") }
        assertTrue("$scrolls", scrolls.size in 1..3)
        assertEquals(scrolls.size, idled)
        // \u6309\u5750\u6807\u505a\u7684\u52a8\u4f5c(\u4e0d\u7ed9\u7aef\u53e3)\u4e0d\u6eda
        d.seen("https://shop.example.com/3")
        port.calls.clear()
        d.before()
        assertTrue(port.calls.isEmpty())
        // \u7aef\u53e3\u8bf4\u8fd9\u4f1a\u513f\u4e0d\u4fbf\u6eda:\u6eda\u4e00\u4e0b\u90fd\u4e0d\u6210\u5c31\u4e0d\u518d\u8bd5,\u7167\u6837\u505c\u591f
        d.seen("https://shop.example.com/4")
        port.calls.clear(); slept.clear(); idled = 0
        port.idleOk = false
        val w2 = d.before(port = port)
        assertEquals(w2, slept.sum())
        assertTrue(port.calls.size <= 1)
        assertEquals(0, idled)
    }

    private companion object {
        const val CAP = 20
        const val CAREFUL_CAP = 12
    }
}
