package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS

class HistoryPrunerTest {
    private fun decoded(raw: String) = Regex("\\\\u([0-9a-fA-F]{4})").replace(raw) { it.groupValues[1].toInt(16).toChar().toString() }
    private val big = """[{"ref":"@e1","name":"${"x".repeat(500)}"}]"""
    private val task = Message(Role.User, listOf(Part.Text("task")), Author.User)
    private fun obs(id: String) = listOf(
        Message(Role.Assistant, listOf(Part.ToolCall(id, "phone_observe", "{}")), Author.Orbit),
        Message(Role.Tool, listOf(Part.ToolResult(id, """{"ok":true,"currentApp":"com.x","snapshotId":"s$id","elements":$big}""", false)), Author.Orbit),
    )
    private fun tap(id: String) = listOf(
        Message(Role.Assistant, listOf(Part.ToolCall(id, "phone_tap", "{}")), Author.Orbit),
        Message(Role.Tool, listOf(Part.ToolResult(id, """{"ok":true,"changed":true}""", false)), Author.Orbit),
    )
    private fun act(id: String, sid: String) = listOf(
        Message(Role.Assistant, listOf(Part.ToolCall(id, "phone_tap", "{}")), Author.Orbit),
        Message(Role.Tool, listOf(Part.ToolResult(id,
            """{"ok":true,"screen":{"snapshotId":"$sid","base":"x","full":false,"added":$big,"removed":[],"changed":[],"unchanged":3}}""", false)), Author.Orbit),
    )
    private fun shot(id: Int) = Message(Role.User, listOf(Part.Text("screen"), Part.Image("AAAA", "image/jpeg", 580, 1280, screenshotId = id)), Author.Orbit)

    /** [n] \u6b21\u8bfb\u5c4f\u5f80\u8fd4\u3002 */
    private fun observations(n: Int) = listOf(task) + (1..n).flatMap { obs("c$it") }
    private fun results(ms: List<Message>) = ms.flatMap { it.parts }.filterIsInstance<Part.ToolResult>()
    /** \u7ebf\u524d\u7559\u6700\u8fd1 2 \u6b21\u5f80\u8fd4\u539f\u6837(\u538b\u7f29\u65f6\u7528\u7684\u7ebf\u7531 [ContextCompressor] \u5b9a,\u8fd9\u91cc\u53ea\u6d4b\u88c1\u6cd5)\u3002 */
    private val cut = HistoryPruner.Cut(2)
    private fun full(ms: List<Message>) = results(ms).filter { "@e1" in it.content }.map { it.callId }

    @Test fun cutLineKeepsTheLastWindowRounds() {
        assertEquals(listOf(0, 0, 1, 2, 3), (1..5).map { cut.before(it) })
        assertEquals(listOf(0, 1, 2), (1..3).map { HistoryPruner.LAST.before(it) })
    }

    @Test fun beforeTheLineShrinksExceptLatestFullRead() {
        val h = observations(7)
        val out = HistoryPruner.prune(h, TOOLS, cut)
        // \u7ebf\u5728\u7b2c 5 \u6b21\u4e4b\u540e:c1–c4 \u88c1\u6389,\u7ebf\u524d\u6700\u8fd1\u7684\u5168\u91cf c5 \u548c\u7ebf\u540e\u7684 c6\u3001c7 \u539f\u6837
        assertEquals(listOf("c5", "c6", "c7"), full(out))
        val first = results(out).first { it.callId == "c1" }.content
        assertTrue(HistoryPruner.OMITTED in first && "\"snapshotId\":\"sc1\"" in first && "\"currentApp\":\"com.x\"" in first)
        assertEquals(h.size, out.size)
        assertEquals(results(h).map { it.callId }, results(out).map { it.callId })
        // \u539f\u5386\u53f2\u4e0d\u53d8
        assertTrue("@e1" in results(h).first { it.callId == "c1" }.content)
    }

    @Test fun oldScreenDropsTreeAndOtherLargeStructuresNotJustElements() {
        val long = "x".repeat(500)
        val structured = listOf(
            Message(Role.Assistant, listOf(Part.ToolCall("structured", "phone_observe", "{}")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("structured",
                """{"ok":true,"snapshotId":"old","elements":$big,"tree":[{"id":1,"nodes":[{"role":"TextView","text":"$long"}]}],"screenMap":{"rows":["$long"]}}""",
                false)), Author.Orbit),
        )
        // c2 \u662f\u7ebf\u524d\u4fdd\u7559\u7684\u6700\u8fd1\u5168\u5c4f,\u56e0\u6b64 structured \u5fc5\u987b\u6309\u65e7\u754c\u9762\u7f29\u77ed\u3002
        val h = listOf(task) + structured + obs("c2") + (1..6).flatMap { tap("t$it") }
        val old = results(HistoryPruner.prune(h, TOOLS, cut)).single { it.callId == "structured" }.content
        assertTrue(old, "\"snapshotId\":\"old\"" in old && "\"ok\":true" in old)
        assertTrue(old, "\"elements\":\"${HistoryPruner.OMITTED}\"" in old)
        assertTrue(old, "\"tree\":\"${HistoryPruner.OMITTED}\"" in old)
        assertTrue(old, "\"screenMap\":\"${HistoryPruner.OMITTED}\"" in old)
        assertTrue("old tree/read-aid payload survived pruning", long !in old)
    }

    @Test fun oldSmallTableIsOmittedAtTheSamePressureBoundaryAsElements() {
        val packed = obs("p").map { m -> m.copy(parts = m.parts.map { p ->
            if (p is Part.ToolResult) p.copy(content = """{"ok":true,"snapshotId":"s1","elementTables":[{"columns":["ref"],"rows":[["@e1"]]}]}""") else p
        }) }
        val h = listOf(task) + packed + obs("latest") + (1..5).flatMap { tap("t$it") }
        val visible = results(HistoryPruner.prune(h, TOOLS, cut))
        assertTrue(HistoryPruner.OMITTED in visible.first().content)
        assertTrue("@e1" in visible[1].content)
    }

    @Test fun smallResultsAndHeadUntouched() {
        val h = listOf(task) + (1..8).flatMap { obs("c$it") + tap("t$it") }
        val out = HistoryPruner.prune(h, TOOLS, cut)
        assertEquals(results(h).filter { it.callId.startsWith("t") }, results(out).filter { it.callId.startsWith("t") })
        assertEquals(task, out[0])
        assertEquals(observations(2), HistoryPruner.prune(observations(2), TOOLS, cut))
    }

    @Test fun neverBreaksToolPairs() {
        for (n in 1..14) {
            val h = observations(n)
            val out = HistoryPruner.prune(h, TOOLS, cut)
            assertEquals(h.map { it.role }, out.map { it.role })
            assertEquals(results(h).map { it.callId }, results(out).map { it.callId })
            assertTrue(full(out).isNotEmpty())
        }
    }

    @Test fun diffChainKeepsItsBase() {
        val h = listOf(task) + obs("c1") + (1..6).flatMap { act("a$it", "d$it") }
        val r = results(HistoryPruner.prune(h, TOOLS, cut))
        // \u7ebf\u524d\u6700\u8fd1\u7684\u5168\u91cf c1 \u662f\u5dee\u5f02\u7684\u5e95,\u4e0d\u88c1;\u7ebf\u524d\u7684\u5dee\u5f02\u88c1\u6389(\u77ed\u5b57\u6bb5\u7559\u7740),\u7ebf\u540e\u7684\u539f\u6837
        assertTrue("@e1" in r.first { it.callId == "c1" }.content)
        val diffs = r.filter { it.callId.startsWith("a") }
        assertTrue(diffs.take(4).all { HistoryPruner.OMITTED in it.content && "@e1" !in it.content && "\"ok\":true" in it.content })
        assertTrue(diffs.drop(4).all { "@e1" in it.content })
        // \u5168\u91cf\u7684 screen \u7ed3\u679c\u4e5f\u7b97\u5168\u91cf\u8bfb\u5c4f:\u7ebf\u524d\u6700\u8fd1\u7684\u5168\u91cf\u662f f,c1 \u7167\u5e38\u88c1
        val withFull = listOf(task) + obs("c1") +
            listOf(Message(Role.Assistant, listOf(Part.ToolCall("f", "phone_back", "{}")), Author.Orbit),
                Message(Role.Tool, listOf(Part.ToolResult("f", """{"ok":true,"screen":{"snapshotId":"z","full":true,"elements":$big}}""", false)), Author.Orbit)) +
            (1..5).flatMap { act("a$it", "d$it") }
        val r2 = results(HistoryPruner.prune(withFull, TOOLS, cut))
        assertTrue("@e1" !in r2.first { it.callId == "c1" }.content)
        assertTrue("@e1" in r2.first { it.callId == "f" }.content)
    }

    // \u538b\u7f29\u65f6\u7ebf\u4e4b\u524d\u7684\u56fe\u6362\u5360\u4f4d;\u5e73\u5e38\u53ea\u6709\u56fe\u7684\u5f20\u6570\u8d85\u8fc7\u670d\u52a1\u5546\u4e0a\u9650\u65f6\u624d\u6362
    @Test fun imagesDroppedBeforeTheLineAndAtTheProviderLimit() {
        val file = Message(Role.User, listOf(Part.Text("file"), Part.Image("BBBB", "image/jpeg")), Author.Orbit)
        val h = listOf(task) + tap("t0") + file + (1..6).flatMap { tap("t$it") + shot(it) }
        fun ids(out: List<Message>) = out.flatMap { it.parts }.filterIsInstance<Part.Image>().map { it.screenshotId }
        assertEquals(h, HistoryPruner.limitImages(h, Int.MAX_VALUE))
        // \u538b\u7f29:\u7ebf\u5728\u7b2c 6 \u6b21\u5f80\u8fd4\u4e4b\u540e,\u753b\u9762 1–5 \u6362\u6210\u53ef\u56de\u770b\u7684\u5360\u4f4d,\u8bfb\u5230\u7684\u56fe\u7247\u6587\u4ef6\u6362\u6210\u7701\u7565
        val tight = HistoryPruner.prune(h, TOOLS, HistoryPruner.LAST)
        assertEquals(listOf<Int?>(6), ids(tight))
        val texts = tight.flatMap { it.parts }.filterIsInstance<Part.Text>().map { it.text }
        assertTrue((1..5).all { HistoryPruner.olderImage(it) in texts } && HistoryPruner.OMITTED_IMAGE in texts)
        // \u670d\u52a1\u5546\u660e\u786e\u7ed9\u51fa\u4e0a\u9650\u540e,\u53ea\u4ece\u6700\u65e9\u7684\u52a9\u624b\u753b\u9762\u5f00\u59cb\u6362,\u7559\u4e0b\u6700\u591a 4 \u5f20
        assertEquals(listOf<Int?>(3, 4, 5, 6), ids(HistoryPruner.limitImages(h, 4)))
        val early = listOf(task) + tap("t0") + file + (1..5).flatMap { tap("t$it") + shot(it) }
        assertEquals(listOf<Int?>(2, 3, 4, 5), ids(HistoryPruner.limitImages(early, 4)))
    }

    // \u7f29\u77ed\u6309\u7ed3\u679c\u91cc\u8bfb\u5230\u7684\u89c2\u5bdf\u662f\u4ec0\u4e48\u6837\u7684\u4e1c\u897f,\u7f29\u77ed\u540e\u7559\u7740\u7ed3\u5c40\u548c\u89c2\u5bdf\u7f16\u53f7
    @Test fun shrinksByObservationFormAndKeepsOutcomeAndObsIds() {
        fun round(id: String, tool: String, content: String, form: com.orbit.assistant.core.screen.observation.ObsForm, obsId: Int) = listOf(
            Message(Role.Assistant, listOf(Part.ToolCall(id, tool, "{}")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult(id, content, false, listOf(com.orbit.assistant.core.screen.observation.ReadTag(obsId, form)))), Author.Orbit),
        )
        val long = "x".repeat(5000)
        val h = listOf(task) +
            round("i", "phone_launch_app", """{"ok":true,"currentApp":"com.x","note":"${"y".repeat(400)}"}""", com.orbit.assistant.core.screen.observation.ObsForm.Interface, 1) +
            round("p", "web_read_page", """{"ok":true,"url":"https://a.example.com/","text":"$long"}""", com.orbit.assistant.core.screen.observation.ObsForm.Page, 2) +
            round("s", "web_read_page", decoded("""{"ok":true,"url":"https://a.example.com/","text":"\u77ed\u7684\u6b63\u6587"}"""), com.orbit.assistant.core.screen.observation.ObsForm.Page, 3) +
            round("m", "memory_search", """{"ok":true,"memories":[{"content":"$long"}]}""", com.orbit.assistant.core.screen.observation.ObsForm.UserSaid, 4) +
            round("c", "run_command", decoded("""{"ok":false,"error":"exit_nonzero","message":"\u547d\u4ee4\u5931\u8d25","exitCode":2,"output":"$long"}"""), com.orbit.assistant.core.screen.observation.ObsForm.Command, 5) +
            (1..6).flatMap { tap("t$it") }
        val rs = results(HistoryPruner.prune(h, TOOLS, cut)).associateBy { it.callId }
        // \u754c\u9762\u72b6\u6001\u4e00\u5f8b\u7f29\u77ed;\u9875\u9762\u3001\u547d\u4ee4\u8f93\u51fa\u53ea\u5728\u5927\u65f6\u7f29\u77ed;\u7528\u6237\u8bf4\u7684\u4e0d\u7f29
        assertTrue(HistoryPruner.OMITTED in rs["i"]!!.content && "\"obsIds\":[1]" in rs["i"]!!.content && "\"currentApp\":\"com.x\"" in rs["i"]!!.content)
        assertTrue(HistoryPruner.OMITTED_READ in rs["p"]!!.content && "\"obsIds\":[2]" in rs["p"]!!.content && "https://a.example.com/" in rs["p"]!!.content)
        assertTrue("\u77ed\u7684\u6b63\u6587" in rs["s"]!!.content && "obsIds" !in rs["s"]!!.content)
        assertTrue(long in rs["m"]!!.content)
        val c = rs["c"]!!.content
        assertTrue(c, "\"ok\":false" in c && "\"error\":\"exit_nonzero\"" in c && "\u547d\u4ee4\u5931\u8d25" in c && "\"exitCode\":2" in c && "\"obsIds\":[5]" in c && long !in c)
    }

    @Test fun userMessagesNeverPruned() {
        val photo = Message(Role.User, listOf(Part.Text("\u5c31\u6309\u8fd9\u5f20\u56fe\u627e"), Part.Image("CCCC", screenshotId = 9)), Author.User)
        val h = listOf(task) + tap("t0") + photo + (1..6).flatMap { tap("t$it") }
        assertTrue(photo in HistoryPruner.prune(h, TOOLS, cut))
        val withFrames = h + shot(10) + shot(11)
        assertTrue(photo in HistoryPruner.limitImages(withFrames, 1))
    }

    @Test fun recallBeforeTheLineLosesElementText() {
        val text = "x".repeat(500)
        val recall = listOf(
            Message(Role.Assistant, listOf(Part.ToolCall("r1", "view_past_screens", """{"ids":[1]}""")), Author.Orbit),
            Message(Role.Tool, listOf(Part.ToolResult("r1", """{"ok":true,"screenshots":[{"id":1,"step":1,"app":"com.x","elementsText":"$text"}]}""", false)), Author.Orbit),
        )
        val old = results(HistoryPruner.prune(obs("c1") + recall + (2..6).flatMap { obs("c$it") }, TOOLS, cut)).first { it.callId == "r1" }.content
        assertTrue(old, HistoryPruner.OMITTED in old && text !in old && "\"id\":1" in old)
        val recent = (1..6).flatMap { obs("c$it") } + recall
        assertTrue(text in results(HistoryPruner.prune(recent, TOOLS, cut)).first { it.callId == "r1" }.content)
    }
}
