package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.remote.RemoteCompanion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemoteConversationReaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var store: ConversationStore
    private lateinit var reader: RemoteConversationReader

    @org.junit.Before
    fun setUp() {
        store = ConversationStore(tmp.newFolder("c"))
        reader = RemoteConversationReader(store) { emptyList() }
    }

    @Test fun listsConversationsNewestFirstWithCounts() {
        val a = store.newConversation()
        val b = store.newConversation()
        store.append(a, Turn("\u7b2c\u4e00\u53e5 A", "\u56de\u7b54 A", "succeeded"))
        Thread.sleep(5)
        store.append(b, Turn("\u7b2c\u4e00\u53e5 B", "\u56de\u7b54 B", "failed", note = "\u539f\u56e0"))
        store.append(b, Turn("\u7b2c\u4e8c\u53e5 B", "\u56de\u7b54 B2", "succeeded"))
        store.setPinned(a, true, at = 123)

        val list = reader.conversations(10)
        assertEquals(listOf(b, a), list.map { it.id })
        assertEquals("\u7b2c\u4e00\u53e5 B", list[0].title)
        assertEquals(2, list[0].turnCount)
        assertEquals(123L, list[1].pinnedAtMs)
        assertEquals(1, list[1].turnCount)
        assertEquals(1, reader.conversations(1).size)
    }

    @Test fun pagesTurnsAndKeepsEmptyConversationDistinctFromMissing() {
        val id = store.newConversation()
        repeat(5) { i -> store.append(id, Turn("\u95ee\u9898 $i", "\u56de\u7b54 $i", "succeeded")) }
        val page = reader.conversation(id, from = 2, limit = 2)!!
        assertEquals(5, page.total)
        assertEquals(2, page.from)
        assertEquals(listOf(2, 3), page.turns.map { it.index })
        assertEquals("\u95ee\u9898 2", page.turns[0].userText)
        assertNull(reader.conversation("missing-id", 0, 10))
    }

    @Test fun tailReadsTheNewestTurns() {
        val id = store.newConversation()
        repeat(5) { i -> store.append(id, Turn("\u95ee\u9898 $i", "\u56de\u7b54 $i", "succeeded")) }
        val page = reader.conversation(id, RemoteCompanion.TAIL, 2)!!
        assertEquals(3, page.from)
        assertEquals(listOf(3, 4), page.turns.map { it.index })
    }

    @Test fun clipsLongFieldsAndMarksTheTurn() {
        val id = store.newConversation()
        store.append(id, Turn("\u95ee".repeat(RemoteCompanion.MAX_USER_TEXT + 10), "\u7b54".repeat(RemoteCompanion.MAX_OUTCOME + 10), "succeeded", note = "\u6ce8"))
        val turn = reader.conversation(id, 0, 10)!!.turns.single()
        assertTrue(turn.truncated)
        assertTrue(turn.userText.endsWith("…"))
        assertTrue(turn.outcome.endsWith("…"))
        assertEquals("\u6ce8", turn.note)
    }

    @Test fun runningIsEmptyWithoutTasks() {
        assertTrue(reader.running().isEmpty())
    }
}
