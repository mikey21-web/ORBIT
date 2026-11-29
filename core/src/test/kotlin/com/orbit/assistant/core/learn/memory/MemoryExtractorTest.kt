package com.orbit.assistant.core.learn.memory

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryExtractorTest {
    private val source = { q: String -> MemorySource("user_said", q, "conv", 1L) }
    private fun reply(json: String) = ModelReply(listOf(Part.Text(json)), StopReason.EndTurn, null)

    private fun run(json: Any, utterances: List<String>, store: MemoryStore = memStore(), model: FakeModel = FakeModel(if (json is String) reply(json) else json)): Pair<List<Change>, MemoryStore> {
        val related = MemoryExtractor.related(utterances, store.items.value)
        return runBlocking { MemoryExtractor(model).extract(utterances, related, store, source) } to store
    }

    private fun storeWith(vararg contents: Pair<MemoryKind, String>) = memStore().apply {
        contents.forEach { (k, c) -> add(k, c, listOf("\u5916\u5356"), MemorySource("manual", atMs = 0)).getOrThrow() }
    }

    @Test fun addsFactFromUserWords() {
        val (changes, store) = run("""{"ops":[{"op":"add","kind":"preference","content":"\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc","keywords":["\u5916\u5356"],"quote":"\u4ee5\u540e\u70b9\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc"}]}""",
            listOf("\u5e2e\u6211\u70b9\u5916\u5356,\u4ee5\u540e\u70b9\u5916\u5356\u90fd\u4e0d\u8981\u9999\u83dc"))
        val added = changes.single() as Change.Added
        assertEquals("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", added.item.content)
        assertEquals("conv", added.item.source.conversationId)
        val note = MemoryExtractor.notes(changes).single()
        assertEquals(MemoryNote(NoteKind.added, added.item.id, added.undoToken, null), note)
        assertEquals("\u8bb0\u4f4f\u4e86:\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", note.text(store.items.value.single()))
        assertEquals("\u8bb0\u4f4f\u4e86:\u4e00\u6761\u5df2\u5220\u9664\u7684\u8bb0\u5fc6", note.text(null))
        assertEquals(1, store.items.value.size)
    }

    @Test fun quoteNotInUtterancesDropped() {
        val (changes, store) = run("""{"ops":[{"op":"add","kind":"fact","content":"\u7528\u6237\u7684\u5730\u5740\u662f\u5f20\u6c5f\u8def100\u53f7","quote":"\u5f20\u6c5f\u8def100\u53f7"}]}""", listOf("\u5e2e\u6211\u67e5\u4e0b\u5feb\u9012"))
        assertTrue(changes.isEmpty()); assertTrue(store.items.value.isEmpty())
    }

    @Test fun updateTargetsExistingAndKeepsBefore() {
        val store = storeWith(MemoryKind.preference to "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc")
        val (changes, _) = run("""{"ops":[{"op":"update","target":"#1","kind":"preference","content":"\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471","quote":"\u4ee5\u540e\u5916\u5356\u4e5f\u522b\u653e\u8471"}]}""",
            listOf("\u70b9\u5916\u5356,\u4ee5\u540e\u5916\u5356\u4e5f\u522b\u653e\u8471"), store)
        val u = changes.single() as Change.Updated
        assertEquals("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", u.before.content)
        assertEquals("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471", store.items.value.single().content)
        assertEquals("\u66f4\u65b0\u4e86:\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc\u548c\u8471(\u539f\u6765:\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc)", MemoryExtractor.notes(changes).single().text(store.items.value.single()))
    }

    @Test fun unknownTargetDropped() {
        val store = storeWith(MemoryKind.preference to "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc")
        val (changes, _) = run("""{"ops":[{"op":"update","target":"#7","content":"\u7528\u6237\u70b9\u5916\u5356\u8981\u8fa3","quote":"\u4ee5\u540e\u5916\u5356\u8981\u8fa3"},{"op":"forget","target":"m1","quote":"\u5fd8\u6389\u5916\u5356\u7684\u4e8b"}]}""",
            listOf("\u70b9\u5916\u5356,\u4ee5\u540e\u5916\u5356\u8981\u8fa3,\u5fd8\u6389\u5916\u5356\u7684\u4e8b"), store)
        assertTrue(changes.isEmpty())
        assertEquals("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", store.items.value.single().content)
    }

    @Test fun forgetRemovesTargetAndIsUndoable() {
        val store = storeWith(MemoryKind.fact to "\u7528\u6237\u70b9\u5916\u5356\u9001\u5230\u516c\u53f8")
        val (changes, _) = run("""{"ops":[{"op":"forget","target":"#1","quote":"\u5fd8\u6389\u6211\u5916\u5356\u9001\u516c\u53f8\u7684\u4e8b"}]}""", listOf("\u70b9\u5916\u5356\u9001\u5bb6\u91cc,\u5fd8\u6389\u6211\u5916\u5356\u9001\u516c\u53f8\u7684\u4e8b"), store)
        val f = changes.single() as Change.Forgot
        assertTrue(store.items.value.isEmpty())
        assertEquals("\u5fd8\u6389\u4e86\u4e00\u6761\u8bb0\u5fc6", MemoryExtractor.notes(changes).single().text(null))
        assertTrue(store.undo(f.undoToken))
        assertEquals(1, store.items.value.size)
    }

    @Test fun forgetWithoutForgetWordsIgnored() {
        val store = storeWith(MemoryKind.fact to "\u7528\u6237\u70b9\u5916\u5356\u9001\u5230\u516c\u53f8")
        val (changes, _) = run("""{"ops":[{"op":"forget","target":"#1","quote":"\u5916\u5356\u9001\u5bb6\u91cc"}]}""", listOf("\u70b9\u5916\u5356\u9001\u5bb6\u91cc"), store)
        assertTrue(changes.isEmpty()); assertEquals(1, store.items.value.size)
    }

    @Test fun oneOffParameterNotSaved() {
        val store = storeWith(MemoryKind.preference to "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc")
        val (changes, _) = run("""{"ops":[{"op":"update","target":"#1","content":"\u7528\u6237\u70b9\u5916\u5356\u591a\u653e\u9999\u83dc","quote":"\u8fd9\u6b21\u591a\u653e\u9999\u83dc"}]}""", listOf("\u70b9\u5916\u5356,\u8fd9\u6b21\u591a\u653e\u9999\u83dc"), store)
        assertTrue(changes.isEmpty())
        assertEquals("\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", store.items.value.single().content)
    }

    @Test fun procedureGoesPending() {
        val (changes, store) = run("""{"ops":[{"op":"add","kind":"procedure","content":"\u70b9\u5916\u5356\u524d\u5148\u6bd4\u8f83\u4e24\u5bb6\u4ef7\u683c","quote":"\u4ee5\u540e\u70b9\u5916\u5356\u90fd\u5148\u6bd4\u4ef7"}]}""", listOf("\u4ee5\u540e\u70b9\u5916\u5356\u90fd\u5148\u6bd4\u4ef7"))
        val a = changes.single() as Change.Added
        assertEquals(MemoryStatus.pending, store.items.value.single().status)
        assertEquals(MemoryNote(NoteKind.pending, a.item.id, a.undoToken, a.item.id), MemoryExtractor.notes(changes).single())
        assertEquals("\u8981\u6211\u4ee5\u540e\u90fd\u8fd9\u6837\u505a\u5417?\u70b9\u5916\u5356\u524d\u5148\u6bd4\u8f83\u4e24\u5bb6\u4ef7\u683c", MemoryExtractor.notes(changes).single().text(store.items.value.single()))
    }

    @Test fun atMostFiveOps() {
        val ops = listOf("\u7ea2", "\u6a59", "\u9ec4", "\u7eff", "\u9752", "\u84dd", "\u7d2b").joinToString(",") { """{"op":"add","kind":"preference","content":"\u7528\u6237\u559c\u6b22${it}\u8272","quote":"\u6211\u559c\u6b22\u8fd9\u4e9b"}""" }
        val (changes, _) = run("""{"ops":[$ops]}""", listOf("\u6211\u559c\u6b22\u8fd9\u4e9b"))
        assertEquals(5, changes.size)
    }

    @Test fun garbageJsonGivesNoChanges() {
        assertTrue(run("\u6211\u89c9\u5f97\u6ca1\u4ec0\u4e48\u8981\u8bb0\u7684", listOf("\u4ee5\u540e\u5916\u5356\u4e0d\u8981\u9999\u83dc")).first.isEmpty())
        assertTrue(run("""{"ops":"nope"}""", listOf("\u4ee5\u540e\u5916\u5356\u4e0d\u8981\u9999\u83dc")).first.isEmpty())
    }

    @Test fun modelErrorGivesNoChanges() {
        assertTrue(run(ModelError.Auth(), listOf("\u4ee5\u540e\u5916\u5356\u4e0d\u8981\u9999\u83dc")).first.isEmpty())
    }

    @Test fun noUtterancesNoCall() {
        val model = FakeModel()
        assertTrue(runBlocking { MemoryExtractor(model).extract(emptyList(), emptyList(), memStore(), source) }.isEmpty())
        assertTrue(model.requests.isEmpty())
    }

    @Test fun promptContainsOnlyUserWords() {
        val store = storeWith(MemoryKind.preference to "\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc")
        val model = FakeModel(reply("""{"ops":[]}"""))
        run("", listOf("\u5e2e\u6211\u70b9\u5916\u5356", "\u8981\u8fa3\u7684"), store, model)
        val texts = model.requests.single().flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
        assertEquals("\u7528\u6237\u672c\u6b21\u8bf4\u7684\u8bdd:\n1. \u5e2e\u6211\u70b9\u5916\u5356\n2. \u8981\u8fa3\u7684\n\n\u5df2\u6709\u7684\u76f8\u5173\u8bb0\u5fc6:\n#1 [preference] \u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc", texts)
        assertTrue(model.offeredTools.single().isEmpty())
        assertFalse(texts.contains("phone_observe"))
    }
}
