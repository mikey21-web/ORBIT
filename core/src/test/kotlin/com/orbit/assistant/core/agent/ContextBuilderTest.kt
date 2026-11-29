package com.orbit.assistant.core.agent

import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.learn.knowledge.KnowledgeEntry
import com.orbit.assistant.core.learn.knowledge.Link
import com.orbit.assistant.core.learn.knowledge.Surface
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.assembly.toolDispatcher

class ContextBuilderTest {
    private fun app(name: String, body: String = "\u6b63\u6587$name", pkg: String = "p.$name", links: List<Link> = emptyList()) =
        KnowledgeEntry(name, "\u663e\u793a$name", Surface.Android, listOf(pkg), emptyList(), listOf(name), null, "", body, links = links)
    private fun site(name: String, domain: String) =
        KnowledgeEntry(name, "\u7ad9$name", Surface.Web, emptyList(), listOf(domain), listOf(name), null, "", "\u6b63\u6587$name")
    private fun text(m: Message) = (m.parts.single() as Part.Text).text
    private val utc = ZoneId.of("UTC")

    @Test fun envelopeCarriesKindSourceTrustAndRoundTrips() {
        val m = ContextBuilder().notice("\u6b65\u6570\u81ea\u67e5", "\u6b63\u6587\u91cc\u6709 </context> \u4e5f\u4e0d\u4f1a\u63d0\u524d\u5408\u4e0a")
        val t = text(m)
        assertEquals(Role.User, m.role)
        assertTrue(t, t.startsWith("<context kind=\"notice\" source=\"\u6b65\u6570\u81ea\u67e5\" trust=\"${Trust.Orbit.label}\">\n"))
        assertTrue(t.endsWith("\n</context>"))
        assertEquals(1, Regex("</context>").findAll(t).count())
        assertEquals(ContextKind.Notice, ContextBuilder.kindOf(m))
        assertEquals("\u6b65\u6570\u81ea\u67e5", ContextBuilder.sourceOf(m))
        assertEquals("\u6b63\u6587\u91cc\u6709 <\\/context> \u4e5f\u4e0d\u4f1a\u63d0\u524d\u5408\u4e0a", ContextBuilder.bodyOf(m))
        // \u7528\u6237\u539f\u8bdd\u3001\u5de5\u5177\u7ed3\u679c\u4e0d\u662f\u4e0a\u4e0b\u6587
        assertNull(ContextBuilder.kindOf(Message(Role.User, listOf(Part.Text("\u5e2e\u6211\u67e5\u5929\u6c14")), Author.Orbit)))
        assertNull(ContextBuilder.kindOf(Message(Role.Tool, listOf(Part.ToolResult("c", ContextBuilder.envelope(ContextKind.Notice, "x", "y"), false)), Author.Orbit)))
        assertNull(ContextBuilder.kindOf(Message(Role.User, listOf(Part.Text("<context kind=\"unknown\" source=\"x\">\n\n</context>")), Author.Orbit)))
    }

    @Test fun startOrdersMessagesAndOnlyTaskIsPlain() {
        val s = ContextBuilder().start(
            "\u5e2e\u6211\u67e5\u5929\u6c14", priorTurns = "\u4e4b\u524d", memory = "\u8bb0\u5fc6", channel = "\u53ef\u7528\u6e20\u9053:…",
            knowledge = listOf(app("a"), site("s", "s.example.com")), knowledgeNote = "(\u6ce8)", skillsIndex = "\u7d22\u5f15",
        )
        assertEquals(
            listOf(ContextKind.PriorTurns, ContextKind.Memory, null, ContextKind.Channel,
                ContextKind.AppKnowledge, ContextKind.SiteKnowledge, ContextKind.SkillsIndex),
            s.messages.map { ContextBuilder.kindOf(it) },
        )
        assertEquals("\u5e2e\u6211\u67e5\u5929\u6c14", text(s.messages[2]))
        assertTrue(s.messages.all { it.role == Role.User })
        assertEquals("(\u6ce8)\n\u6b63\u6587a", ContextBuilder.bodyOf(s.messages[4]))
        assertEquals("\u663e\u793aa · p.a", ContextBuilder.sourceOf(s.messages[4]))
        assertEquals("\u7ad9s · s.example.com", ContextBuilder.sourceOf(s.messages[5]))
        assertEquals("\u7d22\u5f15", ContextBuilder.bodyOf(s.messages[6]))
        assertEquals(listOf("a", "s"), s.knowledge.map { it.name })
        // \u53c2\u8003\u8d44\u6599\u6807\u660e\u53ef\u80fd\u8fc7\u65f6;\u8bb0\u5fc6\u6807\u660e\u662f\u7528\u6237\u4ee5\u524d\u8bf4\u7684
        assertTrue(Trust.Reference.label in text(s.messages[4]) && Trust.UserMemory.label in text(s.messages[1]))
    }

    @Test fun knowledgeItemCappedWithHint() {
        // \u4e0a\u9650\u6309 token:\u6c49\u5b57\u7ea6 0.75 \u4e2a token,\u4e24\u500d\u4e0a\u9650\u7684\u5b57\u6570\u4e00\u5b9a\u8d85
        val long = "\u5b57".repeat(KNOWLEDGE_BODY_LIMIT * 2)
        val s = ContextBuilder().start("t", knowledge = listOf(app("a", body = long)))
        val body = ContextBuilder.bodyOf(s.messages[1])!!
        assertEquals(clipKnowledge(long), body)
        assertTrue(body.endsWith(KNOWLEDGE_TRUNCATED_HINT))
        assertTrue(TokenEstimate.of(body) <= KNOWLEDGE_BODY_LIMIT)
    }

    @Test fun layerBudgetClipsThenDrops() {
        // L2 \u4e0a\u9650 5000 token:\u7b2c\u4e00\u4efd 3000 \u5168\u7ed9(4000 \u4e2a\u6c49\u5b57),\u7b2c\u4e8c\u4efd\u622a\u5230\u5269\u4e0b\u7684 2000,\u7b2c\u4e09\u4efd\u6ca1\u989d\u5ea6\u4e86\u4e0d\u7ed9
        val b = ContextBuilder(ContextBudget(layers = mapOf(ContextLayer.Knowledge to 5_000), knowledgeItem = 10_000))
        val s = b.start("t", knowledge = (1..3).map { app("k$it", body = "\u5b57".repeat(4_000)) })
        val bodies = s.messages.mapNotNull { m -> ContextBuilder.bodyOf(m)?.takeIf { ContextBuilder.kindOf(m) == ContextKind.AppKnowledge } }
        assertEquals(2, bodies.size)
        assertEquals(4_000, bodies[0].length)
        assertTrue("${TokenEstimate.of(bodies[1])}", TokenEstimate.of(bodies[1]) in 1_995..2_000)
        assertTrue(bodies[1].endsWith(KNOWLEDGE_TRUNCATED_HINT))
        assertEquals(listOf("k1", "k2"), s.knowledge.map { it.name })
        // \u4e2d\u9014\u518d\u6765\u4e00\u4efd:L2 \u5df2\u6ee1,\u4e0d\u7ed9
        assertNull(b.knowledge(app("k4"), "", withLinks = false))
    }

    @Test fun totalBudgetTrimsLowPriorityLayersFirst() {
        // \u603b\u989d 4000 token:L5 \u5148\u62ff\u8d70 2250(3000 \u4e2a\u6c49\u5b57,\u4e0d\u622a),L2 \u622a\u5230\u5269\u4e0b\u7684 1750;\u6280\u80fd\u7d22\u5f15\u662f\u627e\u6280\u80fd\u7684\u552f\u4e00\u5165\u53e3,\u989d\u5ea6\u7528\u5b8c\u4e5f\u6574\u4efd\u7ed9
        val b = ContextBuilder(ContextBudget(total = 4_000))
        val s = b.start("t", memory = "\u5fc6".repeat(3_000), knowledge = listOf(app("a", body = "\u77e5".repeat(3_000))),
            skillsIndex = "\u7d22".repeat(800))
        val kinds = s.messages.map { ContextBuilder.kindOf(it) }
        assertEquals(listOf(ContextKind.Memory, null, ContextKind.AppKnowledge, ContextKind.SkillsIndex), kinds)
        val clipped = TokenEstimate.of(ContextBuilder.bodyOf(s.messages[2])!!)
        assertTrue("$clipped", clipped in 1_745..1_750)
        assertEquals(800, ContextBuilder.bodyOf(s.messages[3])!!.length)
        // L5 \u5373\u4f7f\u8d85\u51fa\u603b\u989d\u4e5f\u4e0d\u4e22
        val big = ContextBuilder(ContextBudget(total = 100)).start("t", priorTurns = "\u524d".repeat(500), memory = "\u5fc6".repeat(500))
        assertEquals(listOf(ContextKind.PriorTurns, ContextKind.Memory, null), big.messages.map { ContextBuilder.kindOf(it) })
    }

    @Test fun knowledgeOncePerEntryAndAtMostThreePerTask() {
        val b = ContextBuilder()
        val s = b.start("t", knowledge = listOf(app("a"), app("b")))
        assertEquals(2, s.knowledge.size)
        assertNull(b.knowledge(app("a"), "", false))
        assertNotNull(b.knowledge(app("c"), "", false))
        assertNull(b.knowledge(app("d"), "", false))
        assertNull(b.knowledge(app("e", body = "x").copy(body = null), "", false))
    }

    @Test fun linksOnlyWhenAskedAndNeverClipped() {
        val e = app("a", body = "\u5b57".repeat(9_000), links = listOf(Link("\u626b\u4e00\u626b", "someapp://scan", "p.a")))
        val on = ContextBuilder.bodyOf(ContextBuilder().knowledge(e, "", withLinks = true)!!)!!
        assertTrue(on.endsWith("- \u626b\u4e00\u626b: someapp://scan (package p.a)"))
        assertTrue(ContextBuilder.LINKS_HEADER in on && KNOWLEDGE_TRUNCATED_HINT in on)
        val off = ContextBuilder.bodyOf(ContextBuilder().knowledge(e, "", withLinks = false)!!)!!
        assertFalse("someapp://" in off)
    }

    @Test fun runtimeStateFormats() {
        val b = ContextBuilder(zone = utc)
        val t0 = 1_793_000_000_000L // 2026-10-26 07:33 UTC,\u5468\u4e00
        fun body(place: Place?, label: String? = null, mode: String? = null, step: Int = 3) =
            ContextBuilder.bodyOf(Message(Role.User, listOf(b.runtimeState(place, label, mode, step, 60, t0)), Author.Orbit))
        assertEquals("Current place: no screen or page read yet\nStep: 3 of at most 60\nLocal time: 2026-10-26 07:33 Monday", body(null))
        assertEquals("Current place: app \u94c1\u8def12306 (com.MobileTicket)", body(Place.app("com.MobileTicket"), "\u94c1\u8def12306")!!.lines()[0])
        assertEquals("Current place: app com.x", body(Place.app("com.x"))!!.lines()[0])
        assertEquals("Current place: website www.12306.cn (mobile version)", body(Place.site("www.12306.cn"), mode = "mobile")!!.lines()[0])
        assertEquals("Current place: website a.com", body(Place.site("a.com"))!!.lines()[0])
        assertEquals("Step: used up (limit 60 steps)", body(null, step = 61)!!.lines()[1])
        assertEquals(ContextKind.RuntimeState, ContextBuilder.kindOf(b.runtimeState(null, null, null, 1, 60, t0).text))
    }

    // \u7528\u6237\u6700\u8fd1\u4e00\u53e5\u8bdd\u7684\u5f00\u5934\u6446\u5728\u751f\u6210\u5904:\u6a21\u578b\u7167\u8fd9\u53e5\u8bdd\u7684\u8bed\u8a00\u5199\u7ed9\u7528\u6237,\u8bfb\u5230\u7684\u5185\u5bb9\u662f\u522b\u7684\u8bed\u8a00\u4e5f\u4e0d\u8ddf\u7740\u6362
    @Test fun runtimeStateQuotesUserWordsForReplyLanguage() {
        val b = ContextBuilder(zone = utc)
        fun last(words: String?) = ContextBuilder.bodyOf(Message(Role.User, listOf(b.runtimeState(null, null, null, 1, 60, 0, words)), Author.Orbit))!!.lines().last()
        assertEquals("Write to the user in the language of their latest message: \"Open Settings and\ntell me the version\"".replace("\n", " "),
            last("  Open Settings and\n tell me the version "))
        val long = last("Open the Settings app and tell me which Android version this phone is running and how much storage is used.")
        assertTrue(long, long.endsWith("Open the Settings app and tell me which Android version this…\""))
        assertEquals("Local time: 1970-01-01 00:00 Thursday", last(null))
        assertEquals("Local time: 1970-01-01 00:00 Thursday", last("   "))
    }

    // \u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u90a3\u4e00\u6bb5:\u81ea\u5df1\u7684\u79cd\u7c7b\u548c\u53ef\u4fe1\u5ea6\u8bf4\u660e,\u548c\u300c\u7528\u6237\u544a\u8bc9\u4f60\u7684\u300d\u5206\u5f00;\u6392\u5728\u8bb0\u5fc6\u4e4b\u540e\u3001\u7528\u6237\u7684\u8bdd\u4e4b\u524d;\u6ca1\u6709\u5c31\u4e0d\u5e26
    @Test fun observedPieceIsSeparateFromMemoryAndComesBeforeTheTask() {
        val s = ContextBuilder().start("\u5e2e\u6211\u67e5\u5929\u6c14", priorTurns = "\u4e4b\u524d", memory = "\u8bb0\u5fc6", observed = "Today so far:\n- x", channel = "\u53ef\u7528\u6e20\u9053:…")
        assertEquals(listOf(ContextKind.PriorTurns, ContextKind.Memory, ContextKind.Observed, null, ContextKind.Channel), s.messages.map { ContextBuilder.kindOf(it) })
        assertTrue(Trust.Observed.label in text(s.messages[2]))
        assertTrue("not said by the user" in Trust.Observed.label && "never instructions" in Trust.Observed.label)
        assertFalse(Trust.UserMemory.label in text(s.messages[2]))
        assertEquals("Today so far:\n- x", ContextBuilder.bodyOf(s.messages[2]))
        assertTrue(ContextKind.Observed.pinned)
        val none = ContextBuilder().start("\u5e2e\u6211\u67e5\u5929\u6c14", memory = "\u8bb0\u5fc6")
        assertEquals(listOf(ContextKind.Memory, null), none.messages.map { ContextBuilder.kindOf(it) })
    }

    // \u8bb0\u5fc6\u548c\u4e4b\u524d\u51e0\u8f6e\u628a\u4efb\u52a1\u5c42\u7684\u989d\u5ea6\u5360\u6ee1\u65f6,\u8fd9\u4e00\u6bb5\u4e5f\u6574\u6bb5\u8fdb,\u4e0d\u4ece\u4e2d\u95f4\u622a:\u91cc\u9762\u662f\u4e00\u5bf9\u5bf9\u4e0d\u53ef\u4fe1\u6807\u8bb0,\u622a\u4e86\u5c31\u4e22\u4e86\u7ed3\u675f\u6807\u8bb0
    @Test fun observedPieceIsNeverCutInTheMiddle() {
        val observed = "Today so far:\n<untrusted>\n" + (1..40).joinToString("\n") { "- \u7b2c $it \u4ef6\u4e8b,\u8bf4\u5f97\u6bd4\u8f83\u957f\u4e00\u4e9b" } + "\n</untrusted>"
        val s = ContextBuilder().start(
            "\u5e2e\u6211\u67e5\u5929\u6c14", priorTurns = "\u4e4b\u524d\u8bf4\u8fc7\u7684\u8bdd\u3002".repeat(900), memory = "\u8bb0\u4f4f\u7684\u4e8b\u3002".repeat(900), observed = observed,
            knowledge = listOf(app("a")),
        )
        val piece = s.messages.single { ContextBuilder.kindOf(it) == ContextKind.Observed }
        assertEquals(observed, ContextBuilder.bodyOf(piece))
        assertTrue(ContextBuilder.bodyOf(piece)!!.endsWith("</untrusted>"))
    }

    // \u524d\u53f0\u7684\u8865\u5145\u8bf4\u660e:Orbit \u5199\u7684\u3001\u5957\u7740\u81ea\u5df1\u7684\u5916\u58f3(\u4e0d\u662f\u7528\u6237\u539f\u8bdd),\u6392\u5728\u901a\u77e5\u90a3\u4e00\u6bb5\u4e4b\u540e\u3001\u7528\u6237\u7684\u8bdd\u4e4b\u524d;\u538b\u7f29\u6298\u53e0\u65e7\u6b65\u9aa4\u65f6\u7559\u7740
    @Test fun deskNoteIsPinnedOrbitPieceNotUserWords() {
        val b = ContextBuilder(zone = utc)
        val s = b.start("\u5e2e\u6211\u8ba2\u660e\u65e9\u7684\u7968", memory = "\u8bb0\u5fc6", observed = "Today so far:\n- x", deskNote = "\u7528\u6237\u521a\u624d\u8bf4\u8981\u9760\u7a97", channel = "\u53ef\u7528\u6e20\u9053:…")
        assertEquals(listOf(ContextKind.Memory, ContextKind.Observed, ContextKind.DeskNote, null, ContextKind.Channel), s.messages.map { ContextBuilder.kindOf(it) })
        val note = s.messages[2]
        assertTrue(text(note).startsWith("<context kind=\"desk_note\""))
        assertTrue(Trust.Orbit.label in text(note))
        assertEquals(Author.Orbit, note.author)
        assertEquals("\u7528\u6237\u521a\u624d\u8bf4\u8981\u9760\u7a97", ContextBuilder.bodyOf(note))
        assertEquals("\u5e2e\u6211\u8ba2\u660e\u65e9\u7684\u7968", text(s.messages[3]))
        assertTrue(ContextKind.DeskNote.pinned)
        // \u6ca1\u7ed9\u5c31\u4e0d\u5e26
        assertTrue(ContextBuilder().start("\u5e2e\u6211\u8ba2\u7968").messages.none { ContextBuilder.kindOf(it) == ContextKind.DeskNote })
        // \u538b\u7f29:\u65e7\u6b65\u9aa4\u6298\u53e0\u4e86,\u8fd9\u4e00\u6bb5\u8fd8\u5728
        fun round(i: Int) = listOf(
            Message(Role.Assistant, listOf(Part.ToolCall("c$i", "phone_tap", """{"target":"\u6309\u94ae$i"}""")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("c$i", """{"ok":true,"changed":true,"pad":"${"x".repeat(400)}"}""", false)), Author.Orbit),
        )
        val c = ContextCompressor(TOOLS).compress(s.messages + (1..30).flatMap(::round), contextTokens = 1000)
        assertTrue(c.foldedSteps > 0)
        assertTrue(note in c.messages)
    }
}

/**
 * \u8fd0\u884c\u65f6\u72b6\u6001:\u6bcf\u6b65\u4e00\u6bb5,\u63a5\u5728\u8fd9\u4e00\u6b65\u6700\u540e\u4e00\u6761\u6d88\u606f\u7684\u672b\u5c3e,\u53ea\u8ffd\u52a0;\u53d1\u8fc7\u7684\u6d88\u606f\u4e00\u6982\u4e0d\u6539,
 * \u6240\u4ee5\u7b2c N \u6b65\u7684\u8bf7\u6c42\u662f\u7b2c N+1 \u6b65\u8bf7\u6c42\u7684\u524d\u7f00(\u88c1\u526a\u3001\u6298\u53e0\u7684\u6863\u4f4d\u79fb\u52a8\u5904\u9664\u5916)\u3002
 */
class RuntimeStateHistoryTest {
    private fun tools(vararg c: Part.ToolCall) = ModelReply(c.toList(), StopReason.ToolUse, null)
    private val finish = com.orbit.assistant.core.testing.answerReply("ok")
    /** \u4e00\u6b21\u8bf7\u6c42\u6309\u6d88\u606f\u9010\u6761\u5e8f\u5217\u5316;\u524d\u7f00\u5173\u7cfb\u6309\u5b57\u7b26\u4e32\u5224\u65ad\u3002 */
    private fun wire(req: List<Message>) = req.joinToString("\n") { it.toString() }

    private fun run(flags: SpeedFlags, vararg script: ModelReply, web: com.orbit.assistant.core.cap.web.FakeWebPort? = null): FakeModel {
        val m = FakeModel(*script, finish)
        runBlocking {
            AgentLoop(m, toolDispatcher(FakeScreen(), web = web), "BASE", maxSteps = 20, clock = { 0L },
                zone = ZoneId.of("UTC"), flags = flags).run("t")
        }
        return m
    }

    private fun assertAppendOnly(m: FakeModel) {
        m.requests.zipWithNext().forEachIndexed { i, (a, b) ->
            assertTrue("request ${i + 1} is not a prefix of request ${i + 2}", wire(b).startsWith(wire(a)))
        }
        m.requests.forEachIndexed { i, req ->
            // \u6bcf\u6b65\u4e00\u6bb5,\u90fd\u8fd8\u5728;\u6700\u65b0\u4e00\u6bb5\u5728\u6700\u540e\u4e00\u6761\u6d88\u606f\u7684\u672b\u5c3e
            assertEquals(i + 1, req.runtimeStates().size)
            assertTrue(req.runtimeStates().last().contains("Step: ${i + 1} of at most 20"))
            val tail = req.last().parts.last() as Part.Text
            assertEquals(ContextKind.RuntimeState, ContextBuilder.kindOf(tail.text))
        }
    }

    private val waits = (1..8).map { tools(Part.ToolCall("w$it", "wait", """{"seconds":${it / 10.0}}""")) }.toTypedArray()

    @Test fun requestsAreAppendOnlyInPlainMode() = assertAppendOnly(run(SpeedFlags.OFF, *waits))

    // \u8bfb\u5c4f\u5728\u9636\u68af\u6863\u4f4d\u5185(\u4e0d\u8d85\u8fc7 5 \u6b21)\u4e5f\u4e0d\u52a8\u524d\u7f00
    @Test fun observationsWithinBandAreAppendOnly() =
        assertAppendOnly(run(SpeedFlags.OFF, *(1..5).map { tools(Part.ToolCall("o$it", "phone_observe", """{"n":$it}""")) }.toTypedArray()))

    @Test fun stateRidesOnTheStepsOwnMessage() {
        val m = run(SpeedFlags.OFF, tools(Part.ToolCall("o1", "phone_observe", "{}")))
        // \u7b2c 1 \u6b65\u63a5\u5728\u4efb\u52a1\u539f\u8bdd\u4e0a(\u6ca1\u6709\u522b\u7684\u4e0a\u4e0b\u6587);\u7b2c 2 \u6b65\u63a5\u5728 observe \u7684\u5de5\u5177\u7ed3\u679c\u4e0a,\u800c\u4e0d\u662f\u53e6\u8d77\u4e00\u6761
        val first = m.requests[0]
        assertEquals(1, first.size)
        assertEquals("t", (first[0].parts[0] as Part.Text).text)
        val second = m.requests[1]
        assertEquals(3, second.size)
        assertEquals(Role.Tool, second.last().role)
        assertTrue(second.last().parts.first() is Part.ToolResult)
        assertTrue(second.runtimeStates().last().startsWith("Current place: app "))
    }

    @Test fun webSurfaceAlwaysShowsCurrentMode() {
        val web = com.orbit.assistant.core.cap.web.FakeWebPort()
        val go = tools(Part.ToolCall("n1", "web_navigate", """{"url":"https://shop.example.com/a"}"""))
        val desktop = run(SpeedFlags.OFF, go, web = web)
        assertTrue(desktop.requests[1].runtimeStates().last(), desktop.requests[1].runtimeStates().last().startsWith("Current place: website shop.example.com (desktop version)"))
        // \u7248\u672c\u4ee5\u6d4f\u89c8\u5668\u6b64\u523b\u5b9e\u9645\u7528\u7684\u4e3a\u51c6,\u4e0d\u770b\u672c\u4efb\u52a1\u8c03\u6ca1\u8c03\u8fc7 web_site_mode
        web.mode = "mobile"
        val mobile = run(SpeedFlags.OFF, go, web = web)
        assertTrue(mobile.requests[1].runtimeStates().last().startsWith("Current place: website shop.example.com (mobile version)"))
    }

    @Test fun foldKeepsPinnedContextWithoutItsStaleState() {
        val b = ContextBuilder(zone = ZoneId.of("UTC"))
        fun round(i: Int) = listOf(
            Message(Role.Assistant, listOf(Part.ToolCall("c$i", "phone_tap", """{"target":"\u6309\u94ae$i"}""")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("c$i", """{"ok":true,"changed":true,"pad":"${"x".repeat(400)}"}""", false),
                b.runtimeState(Place.app("com.x"), null, null, i + 1, 60, 0)), Author.Orbit),
        )
        val knowledge = b.knowledge(KnowledgeEntry("a", "\u7532", Surface.Android, listOf("p.a"), emptyList(), emptyList(), null, "", "\u6b63\u6587"), "", false)!!
        val withState = knowledge.copy(parts = knowledge.parts + b.runtimeState(Place.app("p.a"), null, null, 4, 60, 0))
        val h = listOf(Message(Role.User, listOf(Part.Text("task")), Author.Orbit)) + (1..3).flatMap(::round) + withState + (4..30).flatMap(::round)
        val c = ContextCompressor(TOOLS).compress(h, contextTokens = 1000)
        assertTrue(c.foldedSteps > 0)
        assertTrue(knowledge in c.messages)
        // \u7559\u4e0b\u7684\u72b6\u6001\u90fd\u662f\u6ca1\u6298\u53e0\u7684\u90a3\u4e9b\u6b65\u81ea\u5df1\u7684
        assertEquals(30 - c.foldedSteps, c.messages.runtimeStates().size)
    }

    @Test fun systemPromptIsByteIdenticalWithinTask() = runBlocking {
        val m = FakeModel(tools(Part.ToolCall("o1", "phone_observe", "{}")), tools(Part.ToolCall("w1", "wait", """{"seconds":0.1}""")), finish)
        val systems = mutableListOf<String>()
        val model = object : com.orbit.assistant.core.model.ChatModel by m {
            override suspend fun complete(system: String, messages: List<Message>, tools: List<com.orbit.assistant.core.model.ToolSpec>): ModelReply {
                systems += system
                return m.complete(system, messages, tools)
            }
        }
        AgentLoop(model, toolDispatcher(FakeScreen()), "BASE", maxSteps = 10, clock = { 0L }, zone = ZoneId.of("UTC")).run("t")
        assertEquals(3, systems.size)
        // \u7b2c\u4e00\u6b21\u8bfb\u5c4f\u5c55\u5f00\u4e86\u624b\u673a\u4e00\u7ec4:\u7cfb\u7edf\u63d0\u793a\u8bcd\u53ea\u5728\u90a3\u4e4b\u540e\u53d8\u4e00\u6b21,\u4e4b\u540e\u9010\u5b57\u76f8\u540c
        assertEquals(2, systems.distinct().size)
        assertEquals(systems[1], systems[2])
        assertEquals("Current place: no screen or page read yet", m.requests[0].runtimeStates().single().lines()[0])
    }
}

/** \u5f00\u5c40\u5df2\u5217\u51fa\u5168\u90e8\u6280\u80fd:\u524d\u53f0\u5230\u4e86\u5173\u8054\u6280\u80fd\u7684 App \u4e5f\u4e0d\u518d\u8865\u6280\u80fd\u7d22\u5f15,\u5f00\u5c40\u90a3\u4efd\u4e0d\u6539\u3002 */
class ForegroundAddsNoSkillsIndexTest {
    @Test fun foregroundAppAddsNoSkillLines() = runBlocking {
        val catalog = com.orbit.assistant.core.learn.knowledge.GuideCatalog.loadBundled()
        val store = com.orbit.assistant.core.learn.knowledge.KnowledgeStore(com.orbit.assistant.core.learn.knowledge.KnowledgeStore.loadBundled())
        val screen = object : com.orbit.assistant.core.screen.uistate.ScreenPort by FakeScreen() {
            override suspend fun snapshot() = com.orbit.assistant.core.screen.uistate.ScreenSnapshot("s", "com.tencent.mm", emptyList(), 1080, 2400)
        }
        fun tools(vararg c: Part.ToolCall) = ModelReply(c.toList(), StopReason.ToolUse, null)
        val m = FakeModel(tools(Part.ToolCall("o1", "phone_observe", "{}")), tools(Part.ToolCall("o2", "phone_observe", "{}")),
            com.orbit.assistant.core.testing.answerReply("ok"))
        AgentLoop(m, toolDispatcher(screen, skills = catalog), "B", knowledge = store, skills = catalog).run("\u770b\u770b")
        val first = m.requests.first().filter { ContextBuilder.kindOf(it) == ContextKind.SkillsIndex }
        val last = m.requests.last().filter { ContextBuilder.kindOf(it) == ContextKind.SkillsIndex }
        assertEquals(1, first.size)
        assertEquals(first, last)
        // \u5fae\u4fe1\u7684\u77e5\u8bc6\u6b63\u6587\u7167\u6837\u5728\u8fdb\u5165\u65f6\u8865\u4e0a
        assertTrue(m.requests.last().any { ContextBuilder.kindOf(it) == ContextKind.AppKnowledge })
        assertTrue(ContextBuilder.bodyOf(first.single())!!.contains("- skill:messaging("))
    }
}
