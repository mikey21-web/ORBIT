package com.orbit.assistant.chat

import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.core.run.record.RunMetrics
import com.orbit.assistant.core.run.record.RunMetricsStore
import com.orbit.assistant.core.model.usage.ConversationUsage
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.chat.GeneratedAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ConversationStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    // \u524d\u53f0\u6d3e\u51fa\u53bb\u7684\u540e\u53f0\u4efb\u52a1\u7f16\u53f7\u968f\u90a3\u4e00\u8f6e\u5b58\u4e0b,\u8bfb\u56de\u6765\u4e0d\u53d8;\u6ca1\u6709\u8fd9\u4e00\u9879\u7684\u65e7\u8bb0\u5f55\u8bfb\u6210\u7a7a
    @Test fun turnTasksRoundTrip() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        val turn = Turn("\u5e2e\u6211\u8ba2\u7968", "\u597d\u7684,\u5728\u529e", "succeeded", atMs = 1, deskTasks = listOf("c1", "c2"))
        store.append("p", turn)
        assertEquals(listOf(turn), ConversationStore(dir).turns("p"))
        File(dir, "old.json").writeText("""[{"userText":"\u95ee\u9898","outcome":"\u7ed3\u679c","status":"succeeded"}]""")
        assertEquals(emptyList<String>(), ConversationStore(dir).turns("old").single().deskTasks)
        // \u6ca1\u6709\u4efb\u52a1\u7f16\u53f7\u5c31\u4e0d\u5199\u8fd9\u4e00\u9879
        store.append("plain", Turn("\u95ee\u9898", "\u7ed3\u679c", "succeeded"))
        assertFalse("deskTasks" in File(dir, "plain.json").readText())
    }

    // \u524d\u53f0\u6d3e\u6d3b\u5f00\u7684\u5b50\u5bf9\u8bdd\u8bb0\u7740\u5b83\u7684\u524d\u53f0\u5bf9\u8bdd,\u4e0d\u51fa\u73b0\u5728\u5bf9\u8bdd\u5217\u8868\u91cc;\u5220\u6389\u5b50\u5bf9\u8bdd\u8fde\u540c\u8fd9\u6761\u5173\u8054\u4e00\u8d77\u5220
    @Test fun deskChildrenHiddenFromList() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        store.append("p", Turn("\u5e2e\u6211\u8ba2\u7968", "\u5728\u529e", "succeeded"))
        store.append("c1", Turn("\u8ba2\u660e\u65e9\u7684\u7968", "\u8ba2\u597d\u4e86", "succeeded"))
        assertNull(store.deskParent("c1"))
        store.setDeskParent("c1", "p")
        assertEquals("p", store.deskParent("c1"))
        assertEquals("p", ConversationStore(dir).deskParent("c1"))
        assertEquals(listOf("p"), ConversationStore(dir).list(includeArchived = true).map { it.id })
        assertNull(store.deskParent("p"))
        store.delete("c1")
        assertFalse(File(dir, "c1.desk_parent").exists())
    }

    // \u5b50\u5bf9\u8bdd\u53ea\u5728\u524d\u53f0\u5bf9\u8bdd\u8fd8\u5728\u65f6\u85cf\u8d77\u6765:\u524d\u53f0\u5bf9\u8bdd\u5220\u4e86(\u6216\u91cd\u542f\u540e\u627e\u4e0d\u5230),\u5b50\u5bf9\u8bdd\u56de\u5230\u5217\u8868\u91cc,\u4e0d\u4f1a\u518d\u4e5f\u627e\u4e0d\u5230
    @Test fun deskChildShownOnceParentIsGone() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        store.append("c1", Turn("\u8ba2\u660e\u65e9\u7684\u7968", "\u8ba2\u597d\u4e86", "succeeded"))
        // \u524d\u53f0\u5bf9\u8bdd\u8fd9\u4e00\u8f6e\u8fd8\u6ca1\u5b58\u4e0b\u6765,\u4f46\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u521a\u6d3e\u8fc7\u6d3b:\u7167\u6837\u85cf\u7740
        store.setDeskParent("c1", "p")
        assertEquals(emptyList<String>(), store.list().map { it.id })
        store.append("p", Turn("\u5e2e\u6211\u8ba2\u7968", "\u5728\u529e", "desk"))
        assertEquals(listOf("p"), ConversationStore(dir).list().map { it.id })
        store.delete("p")
        assertEquals(listOf("c1"), store.list().map { it.id })
        assertEquals(listOf("c1"), ConversationStore(dir).list().map { it.id })
        // \u91cd\u542f\u540e\u524d\u53f0\u5bf9\u8bdd\u4ece\u6ca1\u5b58\u4e0b\u6765\u8fc7:\u5b50\u5bf9\u8bdd\u4e5f\u5217\u51fa\u6765
        store.append("c2", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setDeskParent("c2", "never-saved")
        assertTrue("c2" in ConversationStore(dir).list().map { it.id })
    }

    @Test fun failedFileDeletionKeepsHistoryAndAllowsRetry() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        store.append("a", Turn("\u95ee\u9898", "\u7ed3\u679c", "succeeded"))
        store.setCurrent(CurrentChat.Open("a"))
        val blocker = File(dir, "a.json.tmp")
        assertTrue(blocker.mkdir())
        val child = File(blocker, "keep")
        child.writeText("data")

        assertThrows(IOException::class.java) { store.delete("a") }
        assertEquals(CurrentChat.Open("a"), store.currentChat())
        assertEquals(listOf("a"), ConversationStore(dir).list().map { it.id })
        assertTrue(store.rename("a", "\u4fdd\u7559\u7684\u5bf9\u8bdd"))
        assertTrue(child.isFile)

        assertTrue(child.delete())
        assertTrue(blocker.delete())
        store.delete("a")
        assertTrue(ConversationStore(dir).list().isEmpty())
        assertNull(store.currentChat())
    }

    @Test fun usageSurvivesHistoryPruningAndNeverChargesAnotherChat() {
        val dir = tmp.newFolder("chats")
        val store = ConversationStore(dir)
        val history = RunMetricsStore(File(dir.parentFile, RunMetricsStore.FILE_NAME), keep = 1)
        store.append("a", Turn("one", "ok", "succeeded", runId = "r1"))
        history.append(RunMetrics(runId = "r1", allInputTokens = 80, allOutputTokens = 4))
        val live = store.meter("a")
        live.record(Usage(100, 10, 40), 1)
        history.append(RunMetrics(runId = "r2"))
        store.append("a", Turn("two", "ok", "succeeded", runId = "r2"))
        live.record(Usage(5, 1), 1)
        val saved = ConversationStore(dir).usageSnapshot("a")
        assertEquals(185L, saved.input)
        assertEquals(15L, saved.output)
        assertTrue(saved.partial)
        assertEquals(0.4, saved.cacheRate!!, 0.00001)
        assertTrue(store.branch("a", "b", 0, origin = BranchOrigin("a", 0, true, 1)))
        assertEquals(ConversationUsage(), store.usageSnapshot("b"))
        val branch = store.meter("b")
        branch.record(Usage(20, 3, cacheReported = true), 1)
        assertEquals(0.0, store.usageSnapshot("b").cacheRate!!, 0.0)
        assertEquals(saved, store.usageSnapshot("a"))
        store.delete("a")
        live.record(Usage(2, 1), 1)
        assertEquals(ConversationUsage(), store.usageSnapshot("a"))
        assertFalse(File(dir, "a.json.usage").exists())
    }

    @Test fun overlappingAuxiliaryCallsAccumulateOnce() {
        val store = ConversationStore(tmp.newFolder())
        val meter = store.meter("chat")
        val jobs = List(4) { Thread { repeat(10) { meter.record(Usage(6, 1), 1) } } }
        jobs.forEach(Thread::start)
        jobs.forEach(Thread::join)
        assertEquals(ConversationUsage(input = 240, output = 40), store.usageSnapshot("chat"))
    }

    @Test fun persistsAcrossInstances() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        a.append(id, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        a.append(id, Turn("\u8ba2\u7968", "\u9a8c\u8bc1\u7801\n\"\u8fc7\u4e0d\u53bb\"", "failed"))
        val b = ConversationStore(dir)
        assertEquals(listOf(Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"), Turn("\u8ba2\u7968", "\u9a8c\u8bc1\u7801\n\"\u8fc7\u4e0d\u53bb\"", "failed")), b.turns(id).map { it.copy(atMs = null) })
        assertEquals(emptyList<Turn>(), b.turns(b.newConversation()))
        assertNotEquals(id, b.newConversation())
    }

    @Test fun appendStampsNewTurnsAndPreservesExplicitTimes() {
        val dir = tmp.newFolder("times")
        var now = 1_000L
        val store = ConversationStore(dir, clock = { now })
        store.append("c", Turn("\u4e00", "\u7532", "succeeded"))
        now = 2_000L
        store.append("c", Turn("\u4e8c", "\u4e59", "succeeded", atMs = 42L))
        now = 3_000L
        store.append("c", Turn("\u4e09", "\u4e19", "succeeded"))
        assertEquals(listOf(1_000L, 42L, 3_000L), ConversationStore(dir).turns("c").map { it.atMs })
        val saved = Json.parseToJsonElement(java.io.File(dir, "c.json").readText()) as JsonArray
        assertEquals(listOf("1000", "42", "3000"), saved.map { (it as JsonObject).getValue("atMs").toString() })
    }

    @Test fun oldTurnKeepsUnknownTimeWhenANewTurnIsAppended() {
        val dir = tmp.newFolder("old")
        java.io.File(dir, "c.json").writeText("""[{"userText":"\u65e7","outcome":"\u597d","status":"succeeded"}]""")
        val store = ConversationStore(dir, clock = { 99L })
        assertNull(store.turns("c").single().atMs)
        store.append("c", Turn("\u65b0", "\u4e5f\u597d", "succeeded"))
        val read = ConversationStore(dir).turns("c")
        assertEquals(listOf(null, 99L), read.map { it.atMs })
        val saved = Json.parseToJsonElement(java.io.File(dir, "c.json").readText()) as JsonArray
        assertFalse("atMs" in (saved[0] as JsonObject))
        assertEquals("99", (saved[1] as JsonObject).getValue("atMs").toString())
    }

    @Serializable
    private data class LegacyTurn(val userText: String, val outcome: String, val status: String)

    @Test fun oldReaderIgnoresTheNewOptionalTimeField() {
        val dir = tmp.newFolder("compat")
        ConversationStore(dir).append("c", Turn("\u95ee\u9898", "\u7b54\u6848", "succeeded", atMs = 123L))
        val raw = java.io.File(dir, "c.json").readText()
        val old = Json { ignoreUnknownKeys = true }.decodeFromString<List<LegacyTurn>>(raw)
        assertEquals(listOf(LegacyTurn("\u95ee\u9898", "\u7b54\u6848", "succeeded")), old)
    }

    /** \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875(\u7ad9\u70b9)\u548c\u5b83\u540e\u6765\u5173\u6389\u7684\u539f\u56e0\u8ddf\u7740\u90a3\u4e00\u8f6e\u5b58\u4e0b;\u6ca1\u7559\u9875\u7684\u8f6e\u6b21\u4e0d\u5199\u8fd9\u4e24\u4e2a\u5b57\u6bb5\u3002 */
    @Test fun persistsKeptPage() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        a.append(id, Turn("\u64ad\u653e\u8bfe\u7a0b,\u6302\u7740\u522b\u5173", "\u5f00\u59cb\u64ad\u653e\u4e86", "succeeded", runId = "r1", keptPage = "course.example.com"))
        a.append(id, Turn("\u8c22\u8c22", "\u4e0d\u5ba2\u6c14", "succeeded", runId = "r2"))
        assertEquals(listOf("course.example.com", null), ConversationStore(dir).turns(id).map { it.keptPage })
        a.updateTurn(id, "r1") { it.copy(keptPageClosed = "expired") }
        assertEquals("expired", ConversationStore(dir).turns(id).first().keptPageClosed)
        assertFalse("keptPage" in java.io.File(dir, "$id.json").readText().substringAfter("\u8c22\u8c22"))
    }

    /** \u8fd9\u4e00\u8f6e\u7528\u8fc7\u7684\u80fd\u529b\u7ec4\u8ddf\u7740\u5b58\u4e0b(\u4e0b\u4e00\u8f6e\u5f00\u5c40\u636e\u6b64\u9884\u5148\u5c55\u5f00);\u6ca1\u7528\u8fc7\u7684\u4e0d\u5199\u8fd9\u4e2a\u5b57\u6bb5\u3002 */
    @Test fun persistsUsedGroups() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        a.append(id, Turn("\u6253\u5f00\u8bbe\u7f6e", "\u597d\u4e86", "succeeded", groups = listOf("phone", "web")))
        a.append(id, Turn("\u8c22\u8c22", "\u4e0d\u5ba2\u6c14", "succeeded"))
        assertEquals(listOf(listOf("phone", "web"), emptyList()), ConversationStore(dir).turns(id).map { it.groups })
        assertFalse("groups" in java.io.File(dir, "$id.json").readText().substringAfter("\u8c22\u8c22"))
    }

    /** \u63d2\u8bdd\u6253\u65ad\u7684\u90a3\u6bb5\u56de\u590d\u548c\u63d2\u8bdd\u4e00\u4e00\u5bf9\u5e94\u5b58\u4e0b;\u6ca1\u6253\u65ad\u8fc7\u7684\u8f6e\u6b21\u4e0d\u5199\u8fd9\u4e2a\u5b57\u6bb5,\u65e7\u6587\u4ef6\u8bfb\u51fa\u6765\u662f\u7a7a\u7684\u3002 */
    @Test fun persistsInterruptedReplies() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        a.append(id, Turn("\u67e5\u5929\u6c14", "\u660e\u5929\u591a\u4e91", "succeeded", steers = listOf("\u6539\u6210\u67e5\u660e\u5929", "\u987a\u4fbf\u770b\u770b\u540e\u5929"), interruptedReplies = listOf("\u4eca\u5929\u6674", "")))
        a.append(id, Turn("\u8c22\u8c22", "\u4e0d\u5ba2\u6c14", "succeeded", steers = listOf("\u597d")))
        val read = ConversationStore(dir).turns(id)
        assertEquals(listOf(listOf("\u4eca\u5929\u6674", ""), emptyList()), read.map { it.interruptedReplies })
        assertEquals(listOf("\u6539\u6210\u67e5\u660e\u5929", "\u987a\u4fbf\u770b\u770b\u540e\u5929"), read.first().steers)
        assertFalse("interruptedReplies" in java.io.File(dir, "$id.json").readText().substringAfter("\u8c22\u8c22"))
    }

    /** \u53d6\u6d88\u5360\u4f4d\u7ed3\u679c\u7684\u6765\u6e90\u8ddf\u7740\u5b58\u4e0b;\u540e\u7eed\u6458\u8981\u6e05\u6389\u6765\u6e90,\u65e7\u6587\u4ef6\u548c\u666e\u901a\u8f6e\u6b21\u8bfb\u51fa\u6765\u4e3a\u7a7a\u3002 */
    @Test fun persistsOutcomeSystemType() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        a.append(id, Turn("\u67e5\u8d44\u6599", "\u5df2\u53d6\u6d88", "cancelled", runId = "r1", outcomeSystemType = "task_cancelled"))
        a.append(id, Turn("\u8c22\u8c22", "\u5df2\u53d6\u6d88", "succeeded", runId = "r2"))
        assertEquals(listOf("task_cancelled", null), ConversationStore(dir).turns(id).map { it.outcomeSystemType })
        assertFalse("outcomeSystemType" in java.io.File(dir, "$id.json").readText().substringAfter("\u8c22\u8c22"))
        a.updateTurn(id, "r1") { it.copy(outcome = "\u627e\u5230\u4e24\u7bc7", outcomeSystemType = null) }
        assertEquals(null, ConversationStore(dir).turns(id).first().outcomeSystemType)
    }

    /** \u63d2\u8bdd\u4e4b\u524d\u5df2\u7ecf\u8bf4\u5b8c\u7684\u56de\u590d\u540c\u6837\u4e00\u4e00\u5bf9\u5e94\u5b58\u4e0b;\u6ca1\u6709\u65f6\u4e0d\u5199\u8fd9\u4e2a\u5b57\u6bb5\u3002 */
    @Test fun persistsFinishedReplies() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        a.append(id, Turn("\u67e5\u5929\u6c14", "\u660e\u5929\u591a\u4e91", "succeeded", steers = listOf("\u6539\u6210\u67e5\u660e\u5929"), finishedReplies = listOf("\u4eca\u5929\u6674,\u6700\u9ad8 25 \u5ea6\u3002")))
        a.append(id, Turn("\u8c22\u8c22", "\u4e0d\u5ba2\u6c14", "succeeded", steers = listOf("\u597d")))
        assertEquals(listOf(listOf("\u4eca\u5929\u6674,\u6700\u9ad8 25 \u5ea6\u3002"), emptyList()), ConversationStore(dir).turns(id).map { it.finishedReplies })
        assertFalse("finishedReplies" in java.io.File(dir, "$id.json").readText().substringAfter("\u8c22\u8c22"))
    }

    /** \u5220\u5bf9\u8bdd:\u5bf9\u8bdd\u6587\u4ef6\u3001\u6807\u9898\u3001\u632a\u5230\u4e00\u8fb9\u7684\u635f\u574f\u6587\u4ef6\u3001\u4e34\u65f6\u6587\u4ef6\u90fd\u5220\u6389,\u5217\u8868\u91cc\u6ca1\u6709\u4e86,\u522b\u7684\u5bf9\u8bdd\u4e0d\u52a8;\u5220\u5b8c\u53d1\u4e00\u6b21\u6539\u52a8\u3002 */
    @Test fun deleteRemovesTheConversationAndItsSidecars() = kotlinx.coroutines.runBlocking {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val id = store.newConversation()
        val other = store.newConversation()
        store.append(id, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setTitle(id, "\u5929\u6c14")
        store.setPinned(id, true, at = 5L)
        store.setProject(id, "proj-sidecar")
        java.io.File(dir, "$id.json.corrupt-1").writeText("x")
        java.io.File(dir, "$id.json.tmp").writeText("x")
        store.append(other, Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
        val changes = mutableListOf<String>()
        val deletions = mutableListOf<String>()
        val job = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { store.changes.collect { changes += it } }
        val gone = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { store.deletions.collect { deletions += it } }
        store.delete(id)
        kotlinx.coroutines.yield()
        job.cancel()
        gone.cancel()
        assertEquals(listOf(id), changes)
        assertEquals(listOf(id), deletions)
        assertEquals(listOf("$other.json"), dir.list()!!.sorted())
        assertEquals(listOf(other), store.list().map { it.id })
        assertEquals(emptyList<Turn>(), store.turns(id))
        assertEquals(null, store.title(id))
        assertEquals(null, store.pinnedAt(id))
    }

    /** \u7528\u6237\u6539\u7684\u540d\u5b57\u8bf4\u4e86\u7b97:\u540e\u53f0\u8d77\u6807\u9898\u665a\u5230\u4e5f\u4e0d\u76d6\u6389;\u8d77\u597d\u4e86\u7684\u6807\u9898\u7528\u6237\u7167\u6837\u80fd\u6539;\u7a7a\u7684\u4e0d\u6539\u3002 */
    @Test fun renameByUserWinsOverAutoTitle() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val id = store.newConversation()
        store.append(id, Turn("\u67e5\u4e00\u4e0b\u660e\u5929\u4e0a\u6d77\u7684\u5929\u6c14", "\u6674", "succeeded"))
        assertTrue(store.rename(id, "  \u5929\u6c14  "))
        assertFalse(store.setTitle(id, "\u4e0a\u6d77\u5929\u6c14"))
        assertEquals("\u5929\u6c14", ConversationStore(dir).title(id))

        val other = store.newConversation()
        store.append(other, Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
        assertTrue(store.setTitle(other, "\u8ba2\u9ad8\u94c1\u7968"))
        assertTrue(store.rename(other, "\u56de\u5bb6\u7684\u7968"))
        assertFalse(store.rename(other, "   "))
        assertEquals("\u56de\u5bb6\u7684\u7968", store.title(other))
        assertEquals(setOf("\u5929\u6c14", "\u56de\u5bb6\u7684\u7968"), store.list().map { it.title }.toSet())

        store.delete(other)
        assertFalse(store.rename(other, "\u518d\u6539"))
    }

    /** \u7f6e\u9876\u8bb0\u5728 `.pin` \u91cc(\u7f6e\u9876\u7684\u65f6\u95f4),\u91cd\u5f00\u8fd8\u5728;\u5217\u8868\u5e26\u4e0a\u7f6e\u9876\u65f6\u95f4,\u4e0d\u6539\u5bf9\u8bdd\u7684\u5148\u540e;\u53d6\u6d88\u7f6e\u9876\u5c31\u6ca1\u4e86\u3002 */
    @Test fun pinPersistsAndShowsInTheList() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        store.append("a", Turn("\u4e00", "\u597d", "succeeded"))
        store.append("b", Turn("\u4e8c", "\u597d", "succeeded"))
        assertTrue(store.setPinned("a", true, at = 123L))
        val again = ConversationStore(dir)
        assertEquals(123L, again.pinnedAt("a"))
        assertEquals(null, again.pinnedAt("b"))
        assertEquals(mapOf("a" to 123L, "b" to null), again.list().associate { it.id to it.pinnedAt })
        assertTrue(again.setPinned("a", false))
        assertEquals(null, again.pinnedAt("a"))
        assertFalse(java.io.File(dir, "a.pin").exists())
        // \u5220\u6389\u7684\u5bf9\u8bdd\u4e0d\u518d\u7f6e\u9876\u56de\u6765
        again.delete("b")
        assertFalse(again.setPinned("b", true))
    }

    /** \u5220\u4e4b\u540e\u624d\u5230\u7684\u8865\u5199(\u540e\u53f0\u8d77\u597d\u7684\u6807\u9898\u3001\u6536\u5c3e\u540e\u8865\u7684\u7ed3\u5c40)\u4e0d\u628a\u5bf9\u8bdd\u5199\u56de\u6765;\u518d\u5b58\u8fdb\u4e00\u8f6e\u5c31\u662f\u91cd\u65b0\u7528\u8fd9\u4e2a\u7f16\u53f7\u3002 */
    @Test fun lateWritesDoNotReviveADeletedConversation() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val id = store.newConversation()
        store.append(id, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded", runId = "r1"))
        store.delete(id)
        assertFalse(store.setTitle(id, "\u5929\u6c14"))
        store.updateTurn(id, "r1") { it.copy(outcome = "\u8865\u4e0a\u7684") }
        assertTrue(dir.list()!!.isEmpty())

        store.append(id, Turn("\u518d\u6765", "\u597d", "succeeded"))
        assertTrue(store.setTitle(id, "\u518d\u6765"))
        assertEquals(listOf("\u518d\u6765"), store.list().map { it.title })
    }

    @Test fun corruptFileReadsAsEmpty() {
        val dir = tmp.newFolder("c")
        val s = ConversationStore(dir)
        java.io.File(dir, "x.json").writeText("{not json")
        assertEquals(emptyList<Turn>(), s.turns("x"))
        s.append("x", Turn("a", "b", "cancelled"))
        assertEquals(1, s.turns("x").size)
    }

    @Test fun corruptFileIsMovedAsideNotOverwritten() {
        val dir = tmp.newFolder("c")
        val s = ConversationStore(dir)
        java.io.File(dir, "x.json").writeText("{not json")
        s.append("x", Turn("a", "b", "cancelled"))
        val aside = dir.listFiles().orEmpty().filter { it.name.startsWith("x.json.corrupt-") }
        assertEquals(1, aside.size)
        assertEquals("{not json", aside.single().readText())
        assertEquals(listOf(Turn("a", "b", "cancelled")), s.turns("x").map { it.copy(atMs = null) })
        assertEquals(listOf("x"), s.list().map { it.id })
    }

    @Test fun listsConversationsNewestFirst() {
        val dir = tmp.newFolder("c")
        val s = ConversationStore(dir)
        val a = s.newConversation()
        val b = s.newConversation()
        s.append(a, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        s.append(b, Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
        s.append(b, Turn("\u6539\u7b7e", "\u597d\u4e86", "succeeded"))
        java.io.File(dir, "$a.json").setLastModified(1_000)
        java.io.File(dir, "$b.json").setLastModified(2_000)
        java.io.File(dir, "broken.json").writeText("{")
        assertEquals(listOf(b to "\u8ba2\u7968", a to "\u67e5\u5929\u6c14"), s.list().map { it.id to it.title })
    }

    @Test fun unverifiedTurnKeepsItsNote() {
        val dir = tmp.newFolder()
        val id = ConversationStore(dir).let { s -> s.newConversation().also { s.append(it, Turn("\u67e5\u4f59\u989d", "\u4f59\u989d 10 \u5143", "unverified", note = "\u9632\u622a\u5c4f")) } }
        assertEquals(listOf(Turn("\u67e5\u4f59\u989d", "\u4f59\u989d 10 \u5143", "unverified", note = "\u9632\u622a\u5c4f")), ConversationStore(dir).turns(id).map { it.copy(atMs = null) })
    }

    @Test fun turnKeepsItsRunId() {
        val dir = tmp.newFolder()
        val s = ConversationStore(dir)
        val id = s.newConversation()
        s.append(id, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded", runId = "20261023-120000-abc123"))
        s.append(id, Turn("\u65e7\u7684", "\u597d", "succeeded"))
        assertEquals(listOf("20261023-120000-abc123", null), ConversationStore(dir).turns(id).map { it.runId })
    }

    @Test fun memoryNotesStoredWithoutContentAndStripped() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        val note = com.orbit.assistant.core.learn.memory.MemoryNote(com.orbit.assistant.core.learn.memory.NoteKind.added, "m1", "t1", null)
        val other = com.orbit.assistant.core.learn.memory.MemoryNote(com.orbit.assistant.core.learn.memory.NoteKind.pending, "m2", "t2", "m2")
        store.append("c1", Turn("\u70b9\u5916\u5356", "ok", "succeeded", runId = "r1"))
        store.updateTurn("c1", "r1") { it.copy(memoryNotes = listOf(note, other), usedMemory = listOf("m1", "m3")) }
        val raw = java.io.File(dir, "c1.json").readText()
        assertTrue(raw.contains("\"memoryId\":\"m1\""))
        assertFalse(raw.contains("text"))
        assertEquals(listOf(note, other), ConversationStore(dir).turns("c1").single().memoryNotes)
        store.stripMemory(setOf("m1"))
        val t = ConversationStore(dir).turns("c1").single()
        assertEquals(listOf(other), t.memoryNotes)
        assertEquals(listOf("m3"), t.usedMemory)
        store.stripMemory(null)
        assertTrue(ConversationStore(dir).turns("c1").single().memoryNotes.isEmpty())
    }

    @Test fun filesKeptPerTurn() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        val f = SharedFile("\u56fe.png", 1234, "Download/Orbit/\u56fe.png", "content://media/external/downloads/7")
        a.append(id, Turn("\u753b\u56fe", "\u597d\u4e86", "succeeded"), listOf(f))
        a.append(id, Turn("\u518d\u6765", "\u597d", "succeeded"))
        val b = ConversationStore(dir)
        assertEquals(listOf(listOf(f), emptyList()), b.records(id).map { it.second })
        assertEquals(2, b.turns(id).size)
    }

    // \u4efb\u52a1\u7ed3\u675f\u540e\u8865\u8bb0\u5fc6\u63d0\u793a\u3001\u5220\u8bb0\u5fc6\u65f6,\u8fd9\u4e00\u8f6e\u7684\u6587\u4ef6\u5361\u7247\u4e0d\u80fd\u4e22
    @Test fun filesSurviveNoteUpdatesAndStrip() {
        val dir = tmp.newFolder("d")
        val store = ConversationStore(dir)
        val f = SharedFile("\u8868.csv", 10, "Download/Orbit/\u8868.csv", "content://media/external/downloads/8")
        store.append("c1", Turn("\u5bfc\u51fa", "\u597d\u4e86", "succeeded", runId = "r1"), listOf(f))
        val note = com.orbit.assistant.core.learn.memory.MemoryNote(com.orbit.assistant.core.learn.memory.NoteKind.added, "m1", "t1", null)
        store.updateTurn("c1", "r1") { it.copy(memoryNotes = listOf(note)) }
        store.stripMemory(null)
        val r = ConversationStore(dir).records("c1").single()
        assertEquals(listOf(f), r.second)
        assertTrue(r.first.memoryNotes.isEmpty())
    }

    // \u5199\u8fc7\u54ea\u4e2a\u5bf9\u8bdd\u5c31\u53d1\u51fa\u5b83\u7684\u7f16\u53f7:\u5b58\u8fdb\u4e00\u8f6e\u3001\u6539\u4e00\u8f6e\u3001\u53bb\u6389\u8bb0\u5fc6\u63d0\u793a
    @Test fun announcesChangedConversations() = kotlinx.coroutines.test.runTest {
        val s = ConversationStore(tmp.newFolder("c"))
        val seen = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { s.changes.collect { seen += it } }
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { s.deletions.collect { deleted += it } }
        s.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded", runId = "r1", usedMemory = listOf("m1")))
        s.append("b", Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
        s.updateTurn("a", "r1") { it.copy(outcome = "\u6674\u8f6c\u591a\u4e91") }
        s.updateTurn("a", "missing") { it }
        s.stripMemory(setOf("m1"))
        assertEquals(listOf("a", "b", "a", "a"), seen)
        // \u53ea\u6709\u5220\u5bf9\u8bdd\u624d\u53d1 deletions
        assertEquals(emptyList<String>(), deleted)
    }

    /** \u4ece\u54ea\u4e00\u9875\u5f00\u59cb\u7684\u5bf9\u8bdd:\u8bb0\u5728\u65c1\u8fb9\u7684 .page \u6587\u4ef6\u91cc,\u5217\u8868\u91cc\u5e26\u7740;\u65e7\u5bf9\u8bdd\u6ca1\u6709\u5b83\u7167\u5e38\u8bfb;\u5220\u5bf9\u8bdd\u4e00\u8d77\u5220\u6389\u3002 */
    @Test fun pageOriginPersistsAndIsOptional() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val plain = a.newConversation()
        a.append(plain, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        val paged = a.newConversation()
        assertTrue(a.setPageOrigin(paged, PageOrigin("https://shop.example.com/s?k=1", "shop.example.com", "\u641c\u7d22")))
        a.append(paged, Turn("\u6311\u4e00\u4e2a", "\u597d", "succeeded"))
        val b = ConversationStore(dir)
        assertEquals(PageOrigin("https://shop.example.com/s?k=1", "shop.example.com", "\u641c\u7d22"), b.pageOrigin(paged))
        assertEquals(null, b.pageOrigin(plain))
        val listed = b.list().associateBy { it.id }
        assertEquals("shop.example.com", listed.getValue(paged).page?.host)
        assertEquals(null, listed.getValue(plain).page)
        // \u5bf9\u8bdd\u6587\u4ef6\u7684\u683c\u5f0f\u4e0d\u53d8:\u6ca1\u6709\u591a\u51fa\u6765\u7684\u5b57\u6bb5
        assertFalse(java.io.File(dir, "$paged.json").readText().contains("shop.example.com"))
        // \u574f\u4e86\u7684 .page \u5f53\u4f5c\u6ca1\u6709
        java.io.File(dir, "$plain.page").writeText("{not json")
        assertEquals(null, b.pageOrigin(plain))
        b.delete(paged)
        assertFalse(java.io.File(dir, "$paged.page").exists())
        assertFalse(b.setPageOrigin(paged, PageOrigin("https://a.example/", "a.example")))
    }

    /**
     * \u300c\u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd\u300d\u4e5f\u8bb0\u4e0b\u6765:\u8fdb\u7a0b\u91cd\u542f\u540e\u80f6\u56ca\u636e\u6b64\u63a5\u7740\u90a3\u4e2a\u5bf9\u8bdd,\u800c\u4e0d\u662f\u9760\u6587\u4ef6\u65f6\u95f4\u731c\u6700\u8fd1\u7684;
     * \u65b0\u5f00\u8fd8\u6ca1\u8bf4\u8bdd\u7684\u5bf9\u8bdd\u8bb0\u6210 [CurrentChat.Fresh];\u5220\u6389\u5b83\u65f6\u4e00\u8d77\u6e05\u6389;\u8fd9\u4e2a\u6587\u4ef6\u4e0d\u8fdb\u5bf9\u8bdd\u5217\u8868\u3002
     */
    @Test fun remembersTheConversationOnScreen() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        a.append(id, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        assertEquals(null, a.currentChat())

        a.setCurrent(CurrentChat.Fresh)
        assertEquals(CurrentChat.Fresh, a.currentChat())
        // \u65b0\u5f00\u7684\u5bf9\u8bdd\u8fd8\u6ca1\u6709\u5bf9\u8bdd\u6587\u4ef6,\u91cd\u542f\u540e\u7167\u6837\u8bfb\u5f97\u56de\u6765
        assertEquals(CurrentChat.Fresh, ConversationStore(dir).currentChat())
        assertEquals(listOf(id), ConversationStore(dir).list().map { it.id })

        a.setCurrent(CurrentChat.Open(id))
        assertEquals(CurrentChat.Open(id), ConversationStore(dir).currentChat())
        assertEquals(CurrentChat.Open(id), ConversationStore(dir).current.value)
        // \u8bb0\u5728\u65c1\u8fb9\u7684 current \u6587\u4ef6\u91cc,\u4e0d\u52a8\u5bf9\u8bdd\u6587\u4ef6\u3001\u4e0d\u8fdb\u5217\u8868
        assertEquals(setOf("$id.json", "current"), dir.list()!!.toSet())
        assertEquals(listOf(id), a.list().map { it.id })

        // \u5220\u6389\u8fd9\u4e2a\u5bf9\u8bdd:\u6307\u5411\u5b83\u7684\u8bb0\u5f55\u4e00\u8d77\u6e05\u6389,\u80f6\u56ca\u56de\u843d\u5230\u6700\u8fd1\u90a3\u4e2a
        a.delete(id)
        assertEquals(null, ConversationStore(dir).currentChat())
    }

    /** \u5206\u652f\u590d\u5236\u5230\u9009\u5b9a\u7684\u90a3\u4e00\u8f6e(\u542b\u5728\u5185),\u4e4b\u540e\u7684\u4e0d\u590d\u5236;\u6e90\u5bf9\u8bdd\u539f\u6837\u4e0d\u52a8\u3002 */
    @Test fun branchCopiesThroughTheChosenTurn() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded", atMs = 11L))
        store.append(source, Turn("\u4e8c", "\u4e59", "succeeded", atMs = 22L))
        store.append(source, Turn("\u4e09", "\u4e19", "succeeded", atMs = 33L))
        val target = store.newConversation()
        assertTrue(store.branch(source, target, throughTurn = 1))
        assertEquals(
            listOf(Turn("\u4e00", "\u7532", "succeeded", atMs = 11L), Turn("\u4e8c", "\u4e59", "succeeded", atMs = 22L)),
            ConversationStore(dir).turns(target),
        )
        // \u6e90\u5bf9\u8bdd\u4ecd\u662f\u4e09\u8f6e
        assertEquals(listOf("\u4e00", "\u4e8c", "\u4e09"), store.turns(source).map { it.userText })
    }

    /** \u5206\u652f\u5e26\u8d70\u6807\u9898\u3001\u7f51\u9875\u6765\u6e90\u548c\u5206\u652f\u6765\u6e90,\u4e0d\u5e26\u8d70\u7f6e\u9876\u3002 */
    @Test fun branchCopiesTitlePageAndOriginButNotPin() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setTitle(source, "\u539f\u5bf9\u8bdd")
        store.setPinned(source, true, at = 1L)
        val page = PageOrigin("https://a.example/", "a.example", "\u793a\u4f8b")
        store.setPageOrigin(source, page)
        val target = store.newConversation()
        val origin = BranchOrigin(source, 0, afterTurn = true, at = 123L)
        assertTrue(store.branch(source, target, 0, title = "\u539f\u5bf9\u8bdd · \u5206\u652f", origin = origin))
        val again = ConversationStore(dir)
        assertEquals("\u539f\u5bf9\u8bdd · \u5206\u652f", again.title(target))
        assertEquals(page, again.pageOrigin(target))
        assertEquals(origin, again.branchOrigin(target))
        assertEquals(null, again.pinnedAt(target))
    }

    /** \u6e90\u4e0d\u5b58\u5728\u3001\u6e90\u6587\u4ef6\u635f\u574f\u3001\u8f6e\u6b21\u8d8a\u754c\u3001\u76ee\u6807\u5df2\u6709\u5bf9\u8bdd\u6587\u4ef6:\u90fd\u8fd4\u56de false,\u4ec0\u4e48\u90fd\u4e0d\u5199\u3002 */
    @Test fun branchRejectsBadInput() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        store.append(source, Turn("\u4e8c", "\u4e59", "succeeded"))
        val target = store.newConversation()

        assertFalse(store.branch("missing", target, 0))
        assertFalse(java.io.File(dir, "$target.json").exists())

        java.io.File(dir, "broken.json").writeText("{not json")
        assertFalse(store.branch("broken", target, 0))

        assertFalse(store.branch(source, target, throughTurn = 2))
        assertFalse(store.branch(source, target, throughTurn = -1))
        assertFalse(java.io.File(dir, "$target.json").exists())
        assertFalse(java.io.File(dir, "$target.branch").exists())

        store.append(target, Turn("\u5df2\u6709", "\u597d", "succeeded"))
        assertFalse(store.branch(source, target, 0))
        assertEquals(listOf("\u5df2\u6709"), store.turns(target).map { it.userText })
    }

    /** \u5206\u652f\u53ef\u4ee5\u518d\u5206\u652f,\u8f6e\u6570\u6309\u4e0a\u4e00\u7ea7\u7684\u5206\u652f\u5185\u5bb9\u7b97,\u6765\u6e90\u6307\u5411\u4e0a\u4e00\u4e2a\u5bf9\u8bdd\u3002 */
    @Test fun branchOfBranchWorks() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        store.append(source, Turn("\u4e8c", "\u4e59", "succeeded"))
        store.append(source, Turn("\u4e09", "\u4e19", "succeeded"))
        val middle = store.newConversation()
        assertTrue(store.branch(source, middle, 2, origin = BranchOrigin(source, 2, afterTurn = true, at = 1L)))
        val leaf = store.newConversation()
        assertTrue(store.branch(middle, leaf, 0, origin = BranchOrigin(middle, 0, afterTurn = true, at = 2L)))
        assertEquals(listOf("\u4e00"), store.turns(leaf).map { it.userText })
        assertEquals(middle, store.branchOrigin(leaf)?.parentId)
        assertEquals(source, store.branchOrigin(middle)?.parentId)
    }

    /** \u5220\u5bf9\u8bdd\u65f6\u5206\u652f\u6765\u6e90\u4e00\u8d77\u5220\u6389\u3002 */
    @Test fun deleteRemovesBranchSidecar() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        val target = store.newConversation()
        assertTrue(store.branch(source, target, 0, origin = BranchOrigin(source, 0, afterTurn = true, at = 1L)))
        val origin = java.io.File(dir, "$target.branch")
        assertTrue(origin.isFile)
        store.delete(target)
        assertFalse(origin.exists())
        assertEquals(null, store.branchOrigin(target))
    }

    /** \u5217\u8868\u5e26\u4e0a\u5206\u652f\u6765\u6e90;\u666e\u901a\u5bf9\u8bdd\u3001\u6ca1\u6709 .branch \u7684\u65e7\u5bf9\u8bdd\u4e3a null\u3002 */
    @Test fun listExposesBranchOrigin() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        val target = store.newConversation()
        val origin = BranchOrigin(source, 0, afterTurn = true, at = 9L)
        assertTrue(store.branch(source, target, 0, origin = origin))
        val listed = ConversationStore(dir).list().associateBy { it.id }
        assertEquals(origin, listed.getValue(target).branchOf)
        assertEquals(null, listed.getValue(source).branchOf)
    }

    /** \u4ece\u7528\u6237\u6d88\u606f\u91cd\u65b0\u95ee:\u53ea\u590d\u5236\u8fd9\u4e00\u8f6e\u4e4b\u524d\u7684\u8f6e\u6b21,\u6765\u6e90\u8bb0 after=false\u3002 */
    @Test fun branchBeforeCopiesOnlyEarlierTurns() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        store.append(source, Turn("\u4e8c", "\u4e59", "succeeded"))
        store.append(source, Turn("\u4e09", "\u4e19", "succeeded"))
        val page = PageOrigin("https://a.example/", "a.example", "\u793a\u4f8b")
        store.setPageOrigin(source, page)
        val target = store.newConversation()
        val origin = BranchOrigin(source, 1, afterTurn = false, at = 2L)

        assertTrue(store.branchBefore(source, target, beforeTurn = 1, title = "\u539f\u5bf9\u8bdd · \u5206\u652f", origin = origin))

        assertEquals(listOf("\u4e00"), ConversationStore(dir).turns(target).map { it.userText })
        assertEquals(origin, store.branchOrigin(target))
        assertEquals(page, store.pageOrigin(target))
        assertEquals(listOf("\u4e00", "\u4e8c", "\u4e09"), store.turns(source).map { it.userText })
    }

    /** \u7b2c\u4e00\u8f6e\u4e4b\u524d\u6ca1\u6709\u8f6e\u6b21:\u5206\u652f\u662f\u7a7a\u7684,\u4e0d\u8fdb\u4fa7\u680f;\u6807\u9898\u548c\u6765\u6e90\u5df2\u7ecf\u5199\u597d,\u7b2c\u4e00\u53e5\u8bdd\u5b58\u8fdb\u6765\u540e\u63a5\u7740\u7528\u3002 */
    @Test fun branchBeforeTheFirstTurnMakesAnEmptyBranch() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        val target = store.newConversation()
        val origin = BranchOrigin(source, 0, afterTurn = false, at = 3L)

        assertTrue(store.branchBefore(source, target, beforeTurn = 0, title = "\u4e00 · \u5206\u652f", origin = origin))

        assertEquals(emptyList<Turn>(), store.turns(target))
        assertTrue(java.io.File(dir, "$target.json").isFile)
        assertTrue(store.list().none { it.id == target })
        assertEquals("\u4e00 · \u5206\u652f", store.title(target))
        assertEquals(origin, store.branchOrigin(target))
        store.append(target, Turn("\u6362\u4e2a\u95ee\u6cd5", "\u53e6\u4e00\u4e2a\u7b54", "succeeded"))
        assertEquals(listOf("\u6362\u4e2a\u95ee\u6cd5"), store.turns(target).map { it.userText })
        assertTrue(store.list().any { it.id == target })
    }

    /** \u91cd\u65b0\u95ee\u4e5f\u62d2\u7edd\u574f\u8f93\u5165:\u6e90\u4e0d\u5b58\u5728\u3001\u8f6e\u6b21\u8d8a\u754c\u3001\u76ee\u6807\u5df2\u6709\u6587\u4ef6\u3002 */
    /** \u4eba\u683c\u7ed1\u5b9a\u8bfb\u5f97\u56de\u6765;\u5207\u6362\u53ea\u8bb0\u53d8\u5316,\u540c\u4e00\u4e2a\u518d\u5199\u4e0d\u91cd\u590d\u8bb0;null \u8868\u793a\u56de\u5230\u9ed8\u8ba4\u3002 */
    @Test fun personaBindingRoundTripsAndRecordsSwitches() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val id = store.newConversation()
        assertNull(store.persona(id))
        assertTrue(store.setPersona(id, "p1", at = 10L))
        assertEquals("p1", ConversationStore(dir).persona(id)?.personaId)
        assertEquals(emptyList<PersonaSwitch>(), store.persona(id)?.history)
        assertTrue(store.setPersona(id, "p2", at = 20L))
        assertEquals(listOf(PersonaSwitch(20L, "p1", "p2")), store.persona(id)?.history)
        assertTrue(store.setPersona(id, "p2", at = 30L))
        assertEquals(1, store.persona(id)?.history?.size)
        assertTrue(store.setPersona(id, null))
        assertNull(store.persona(id))
        assertFalse(java.io.File(dir, "$id.persona").exists())
    }

    /** \u5206\u652f\u590d\u5236\u5f53\u524d\u4eba\u683c,\u4e0d\u590d\u5236\u5207\u6362\u8bb0\u5f55;\u5220\u5bf9\u8bdd\u8fde\u65c1\u6587\u4ef6\u4e00\u8d77\u5220\u3002 */
    @Test fun personaBindingFollowsBranchesAndDeletion() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        store.append(source, Turn("\u4e8c", "\u4e59", "succeeded"))
        store.setPersona(source, "p1", at = 10L)
        store.setPersona(source, "p2", at = 20L)
        val target = store.newConversation()
        assertTrue(store.branch(source, target, throughTurn = 0))
        assertEquals("p2", store.persona(target)?.personaId)
        assertEquals(emptyList<PersonaSwitch>(), store.persona(target)?.history)
        store.delete(source)
        assertFalse(java.io.File(dir, "$source.persona").exists())
    }

    /** \u4e0d\u5408\u6cd5\u7684\u4eba\u683c id \u4e0d\u5199;\u65c1\u6587\u4ef6\u91cc\u7684\u574f id \u5f53\u6ca1\u6709\u3002 */
    @Test fun personaBindingRejectsBadIds() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val id = store.newConversation()
        assertFalse(store.setPersona(id, "../escape"))
        assertNull(store.persona(id))
        java.io.File(dir, "$id.persona").writeText("""{"current":"../escape"}""")
        assertNull(store.persona(id))
    }

    /** \u5f52\u6863\u7684\u5bf9\u8bdd\u9ed8\u8ba4\u4e0d\u8fdb\u4fa7\u680f;\u8981\u5168\u90e8\u65f6\u7528 includeArchived;\u6362\u4e2a\u5b9e\u4f8b\u4e5f\u8fd8\u5728,\u53d6\u6d88\u5f52\u6863\u540e\u56de\u6765\u3002 */
    @Test fun archivedConversationsHiddenUntilRequested() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.append("b", Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))

        assertTrue(store.setArchived("a", true, at = 123L))
        assertEquals(123L, store.archivedAt("a"))
        assertEquals(listOf("b"), store.list().map { it.id })
        assertEquals(setOf("a", "b"), store.list(includeArchived = true).map { it.id }.toSet())
        assertEquals(123L, store.list(includeArchived = true).first { it.id == "a" }.archivedAt)

        val reopened = ConversationStore(dir)
        assertEquals(123L, reopened.archivedAt("a"))
        assertEquals(listOf("b"), reopened.list().map { it.id })

        assertTrue(reopened.setArchived("a", false))
        assertNull(reopened.archivedAt("a"))
        assertEquals(setOf("a", "b"), reopened.list().map { it.id }.toSet())
    }

    /** \u53d6\u6d88\u5f52\u6863\u8bb0\u4e0b\u6062\u590d\u65f6\u95f4(\u81ea\u52a8\u5f52\u6863\u636e\u6b64\u7ed9\u4e00\u6bb5\u5bbd\u9650);\u5220\u5bf9\u8bdd\u65f6\u4e00\u8d77\u5220\u3002 */
    @Test fun unarchiveRecordsTheRestoreTime() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setArchived("a", true, at = 1L)

        assertTrue(store.setArchived("a", false, at = 456L))
        assertEquals(456L, store.restoredAt("a"))
        assertEquals(456L, ConversationStore(dir).list(includeArchived = true).single().restoredAt)

        store.delete("a")
        assertFalse(File(dir, "a.restored").exists())
        assertNull(ConversationStore(dir).restoredAt("a"))
    }

    /** \u5220\u6389\u5f52\u6863\u7684\u5bf9\u8bdd\u65f6,\u65c1\u6587\u4ef6\u4e00\u8d77\u5220;\u7528\u65b0\u5b9e\u4f8b\u770b,\u514d\u5f97\u8fdb\u7a0b\u91cc\u7684\u5220\u9664\u8bb0\u5f55\u6321\u4f4f\u3002 */
    @Test fun deleteRemovesArchiveSidecar() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setArchived("a", true, at = 1L)
        assertTrue(File(dir, "a.archive").isFile)

        store.delete("a")

        assertFalse(File(dir, "a.archive").exists())
        assertNull(ConversationStore(dir).archivedAt("a"))
        assertTrue(ConversationStore(dir).list(includeArchived = true).isEmpty())
    }

    /** \u4ece\u5f52\u6863\u7684\u5bf9\u8bdd\u5206\u51fa\u6765\u7684\u5206\u652f\u662f\u65b0\u7684\u3001\u6d3b\u8dc3\u7684,\u4e0d\u7ee7\u627f\u5f52\u6863\u3002 */
    @Test fun branchDoesNotInheritArchive() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        val source = store.newConversation()
        store.append(source, Turn("\u4e00", "\u7532", "succeeded"))
        store.setArchived(source, true, at = 1L)
        val target = store.newConversation()

        assertTrue(store.branch(source, target, 0))

        assertNull(store.archivedAt(target))
        assertTrue(store.list().any { it.id == target })
        assertTrue(store.list().none { it.id == source })
    }

    /** \u5f52\u6863\u65c1\u6587\u4ef6\u8bfb\u4e0d\u61c2\u65f6\u5f53\u4f5c\u6ca1\u5f52\u6863,\u4e0d\u6321\u4f4f\u5217\u8868\u3002 */
    @Test fun corruptArchiveFileIsTreatedAsActive() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        File(dir, "a.archive").writeText("not-a-time")

        assertNull(store.archivedAt("a"))
        assertEquals(listOf("a"), store.list().map { it.id })
    }

    /** \u5f52\u6863\u7684\u5bf9\u8bdd\u6765\u4e86\u65b0\u7684\u4e00\u8f6e\u5c31\u81ea\u52a8\u53d6\u6d88\u5f52\u6863;\u53ea\u6539\u5df2\u6709\u90a3\u4e00\u8f6e\u3001\u53ea\u6539\u6807\u9898\u4e0d\u7b97\u3002 */
    @Test fun appendClearsArchiveButEditingAnExistingTurnDoesNot() {
        val dir = tmp.newFolder("c")
        val store = ConversationStore(dir)
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        store.setArchived("a", true, at = 1L)

        store.updateTurn("a", runId = "missing") { it }
        store.setTitle("a", "\u5929\u6c14")
        assertEquals(1L, store.archivedAt("a"))

        store.append("a", Turn("\u90a3\u660e\u5929\u5462", "\u4e5f\u6674", "succeeded"))

        assertNull(store.archivedAt("a"))
        assertTrue(store.list().any { it.id == "a" })
    }

    @Test fun generatedAudiosSurviveReopen() {
        val dir = tmp.newFolder("audio")
        val store = ConversationStore(dir)
        val audios = listOf(
            GeneratedAudio("/workspace/out/audio/line.wav", 1_200L, "\u4f60\u597d", 42L),
            GeneratedAudio("/workspace/out/audio/two.mp3", null, null, null),
        )
        store.append("a", Turn("\u8bf4\u4e00\u6bb5", "\u597d", "succeeded", audios = audios))
        assertEquals(audios, ConversationStore(dir).turns("a").single().audios)
    }

    @Test fun projectSidecarPersistsInheritsOnBranchAndCleansOnDelete() {
        val dir = tmp.newFolder("project-sidecar")
        val store = ConversationStore(dir)
        val a = store.newConversation()
        store.append(a, Turn("\u7b2c\u4e00\u8f6e", "\u597d\u4e86", "succeeded"))
        assertTrue(store.setProject(a, "proj-1"))
        assertFalse(store.setProject(a, "../bad"))
        assertEquals("proj-1", ConversationStore(dir).projectId(a))
        assertEquals("proj-1", store.list().single { it.id == a }.projectId)

        val branched = store.newConversation()
        assertTrue(store.branch(a, branched, 0))
        assertEquals("proj-1", ConversationStore(dir).projectId(branched))

        // \u5220\u9664\u6e90\u5bf9\u8bdd\u8fde\u5e26\u6e05\u6389\u5b83\u7684 .project \u65c1\u6587\u4ef6,\u5206\u652f\u4fdd\u7559
        store.delete(a)
        assertNull(store.projectId(a))
        assertFalse(File(dir, "$a.project").exists())
        assertFalse(store.setProject(a, "proj-2"))
        assertEquals("proj-1", store.projectId(branched))

        // \u89e3\u7ed1\u56de\u5230\u72ec\u7acb\u5bf9\u8bdd
        assertTrue(store.setProject(branched, null))
        assertNull(store.projectId(branched))
        assertFalse(File(dir, "$branched.project").exists())
    }

    // \u901a\u8bdd\u91cc\u8bf4\u7684\u8f6e\u6b21\u8bb0\u7740\u662f\u54ea\u4e00\u901a;\u901a\u8bdd\u8bb0\u5f55\u540c\u7f16\u53f7\u66ff\u6362\u3001\u6309\u63a5\u901a\u65f6\u523b\u6392,\u91cd\u5f00\u8bfb\u56de\u6765\u4e0d\u53d8,\u5220\u5bf9\u8bdd\u8fde\u540c\u8bb0\u5f55\u4e00\u8d77\u5220
    @Test fun callRecordsRoundTrip() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        val turn = Turn("\u51e0\u70b9\u4e86", "\u4e5d\u70b9", "desk", atMs = 300, callId = "a")
        store.append("p", turn)
        assertEquals("a", ConversationStore(dir).turns("p").single().callId)
        store.append("plain", Turn("\u95ee\u9898", "\u7ed3\u679c", "succeeded"))
        assertFalse("callId" in File(dir, "plain.json").readText())

        store.recordCall("p", ConversationCall("b", 500))
        store.recordCall("p", ConversationCall("a", 200))
        store.recordCall("p", ConversationCall("a", 200, 400, ConversationCall.END_IDLE, spoke = true))
        val calls = ConversationStore(dir).calls("p")
        assertEquals(listOf("a", "b"), calls.map { it.id })
        assertEquals(400L, calls.first().endMs)
        assertEquals(ConversationCall.END_IDLE, calls.first().endReason)
        assertEquals(emptyList<ConversationCall>(), store.calls("plain"))

        store.delete("p")
        assertEquals(emptyList<ConversationCall>(), ConversationStore(dir).calls("p"))
        assertFalse(dir.listFiles().orEmpty().any { it.name.endsWith(".calls") })
    }

    @Test fun generatedVideosSurviveReopen() {
        val dir = tmp.newFolder("video")
        val store = ConversationStore(dir)
        val videos = listOf(
            com.orbit.assistant.core.chat.GeneratedVideo("/workspace/out/video/take.mp4", 5_000L, 1280, 720, "\u6d77\u8fb9\u65e5\u843d", 42L),
            com.orbit.assistant.core.chat.GeneratedVideo("/workspace/out/video/raw.mp4"),
        )
        store.append("a", Turn("\u751f\u6210\u4e00\u6bb5", "\u597d", "succeeded", videos = videos))
        assertEquals(videos, ConversationStore(dir).turns("a").single().videos)
    }
}
