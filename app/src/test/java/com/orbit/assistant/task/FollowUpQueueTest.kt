package com.orbit.assistant.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowUpQueueTest {
    private fun item(id: String, conversation: String = "c", text: String = id, source: QueuedSource = QueuedSource.Explicit) =
        QueuedFollowUp(id, conversation, text, 0L, source)

    @Test fun fifoPerConversationAndOneAtATime() {
        val q = FollowUpQueue()
        q.add(item("a1"))
        q.add(item("a2"))
        q.add(item("b1", "b"))
        // \u6bcf\u4e2a\u5bf9\u8bdd\u53ea\u53d6\u6700\u65e9\u7684\u4e00\u6761
        assertEquals(listOf("a1", "b1"), q.claimNext({ true }).map { it.id })
        // \u53d6\u8d70\u7684\u7b2c\u4e00\u6761\u8fd8\u7559\u5728 changes \u91cc(claimed),\u4e0d\u4f1a\u518d\u88ab\u53d6;\u7b2c\u4e8c\u6761\u7ee7\u7eed\u6392\u7740
        assertEquals(listOf("a2"), q.claimNext({ true }, "c").map { it.id })
        assertEquals(emptyList<QueuedFollowUp>(), q.claimNext({ true }, "c"))
        assertEquals(listOf("a1", "a2", "b1"), q.changes.value.map { it.id })
        assertEquals(listOf("a1", "a2", "b1"), q.changes.value.map { it.id })
        q.remove("a1")
        assertEquals(listOf("a2", "b1"), q.changes.value.map { it.id })
    }

    @Test fun onlyFreeConversationsAreClaimed() {
        val q = FollowUpQueue()
        q.add(item("a1", "a"))
        q.add(item("b1", "b"))
        assertEquals(listOf("b1"), q.claimNext({ it == "b" }).map { it.id })
        assertEquals(emptyList<QueuedFollowUp>(), q.claimNext({ it == "b" }))
        assertTrue(q.contains("a"))
    }

    @Test fun claimedCannotBeCancelledButUnclaimedCan() {
        val q = FollowUpQueue()
        q.add(item("a1"))
        assertEquals(listOf("a1"), q.claimNext({ true }).map { it.id })
        assertNull(q.cancel("a1"))
        assertTrue(q.remove("a1"))
        q.add(item("a2"))
        assertEquals("a2", q.cancel("a2")?.id)
        assertFalse(q.contains("c"))
    }

    @Test fun addIsIdempotentAndUnclaims() {
        val q = FollowUpQueue()
        q.add(item("a1", text = "\u65e7"))
        q.claimNext({ true })
        q.add(item("a1", text = "\u65b0"))
        assertEquals(listOf("\u65b0"), q.changes.value.map { it.text })
        assertEquals(listOf("a1"), q.claimNext({ true }).map { it.id })
    }

    @Test fun dropConversationRemovesOnlyThatConversation() {
        val q = FollowUpQueue()
        q.add(item("a1", "a"))
        q.add(item("b1", "b"))
        q.dropConversation("a")
        assertEquals(listOf("b"), q.changes.value.map { it.conversationId })
        assertFalse(q.contains("a"))
        assertTrue(q.contains("b"))
    }

    @Test fun failedSaveIsNotReportedAsDurableQueue() {
        val failing = object : FollowUpQueueStore {
            override fun load(): List<QueuedFollowUp> = emptyList()
            override fun save(items: List<QueuedFollowUp>) = error("disk full")
        }
        val q = FollowUpQueue(failing)
        assertFalse(q.add(item("a1")))
        assertEquals(emptyList<QueuedFollowUp>(), q.changes.value)
        assertFalse(q.contains("c"))
        assertEquals(emptyList<QueuedFollowUp>(), q.claimNext({ true }))
    }

    @Test fun failedCancellationSaveKeepsTheItemVisibleAndPending() {
        val store = MemoryFollowUpQueueStore()
        val q = FollowUpQueue(store)
        q.add(item("a1"))
        val failing = object : FollowUpQueueStore {
            override fun load() = store.load()
            override fun save(items: List<QueuedFollowUp>) = error("read only")
        }
        val reopened = FollowUpQueue(failing)
        assertNull(reopened.cancel("a1"))
        assertEquals(listOf("a1"), reopened.pendingFor("c").map { it.id })
    }

    @Test fun clearDropsEverythingIncludingClaimedSoNothingRunsAfterResume() {
        val q = FollowUpQueue()
        q.add(item("a1"))
        q.add(item("a2"))
        q.add(item("b1", "b"))
        q.claimNext({ true })
        assertEquals(listOf("a1", "a2", "b1"), q.clear().map { it.id })
        assertTrue(q.changes.value.isEmpty())
        assertEquals(emptyList<QueuedFollowUp>(), q.claimNext({ true }))
        assertEquals(emptyList<QueuedFollowUp>(), q.clear())
    }
}
