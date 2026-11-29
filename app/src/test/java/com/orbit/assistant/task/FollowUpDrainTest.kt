package com.orbit.assistant.task

import com.orbit.assistant.core.run.RunPhase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowUpDrainTest {
    private data class Run(val conversationId: String, val goal: String) {
        val key = "$conversationId/$goal"
    }

    private var limit = ParallelLimit(1, null)
    private val queue = FollowUpQueue()
    private val registry = TaskCenter({ limit }, { it.conversationId }, { it.key }, followUps = queue) { c, g -> Run(c, g) }

    private fun item(id: String, conversation: String = "a", text: String = id) =
        QueuedFollowUp(id, conversation, text, 0L)

    @Test fun queuedFollowUpWaitsForItsOwnConversation() {
        val a = (registry.tryStart("a", "\u73b0\u5728\u7684") as StartResult.Started).run
        registry.tryStart("b", "\u522b\u7684\u5bf9\u8bdd")
        assertFalse(registry.deferOrStart("a", "\u4e0b\u4e00\u4ef6", "id-a"))
        assertEquals(emptyList<QueuedFollowUp>(), registry.takeReady("a"))
        registry.onEnded(a)
        assertEquals(listOf("\u4e0b\u4e00\u4ef6"), registry.takeReady("a").map { it.text })
    }

    @Test fun takeReadyTakesOnePerConversation() {
        val a = (registry.tryStart("a", "\u73b0\u5728\u7684") as StartResult.Started).run
        registry.deferOrStart("a", "\u4e00", "id-1")
        registry.deferOrStart("a", "\u4e8c", "id-2")
        registry.onEnded(a)
        val first = registry.takeReady("a").single()
        assertEquals("\u4e00", first.text)
        // \u670d\u52a1\u9a6c\u4e0a\u628a\u7b2c\u4e00\u4ef6\u767b\u8bb0\u6210\u65b0\u4efb\u52a1:\u7b2c\u4e8c\u4ef6\u7ee7\u7eed\u6392\u7740
        val next = (registry.tryStart("a", first.text) as StartResult.Started).run
        assertEquals(emptyList<QueuedFollowUp>(), registry.takeReady("a"))
        registry.onEnded(next)
        assertEquals(listOf("\u4e8c"), registry.takeReady("a").map { it.text })
    }

    @Test fun tryStartPutsTheFollowUpBackWhenTheConversationIsBusy() {
        val a = (registry.tryStart("a", "\u73b0\u5728\u7684") as StartResult.Started).run
        val item = item("id-a", "a", "\u4e0b\u4e00\u4ef6")
        val result = registry.tryStart("a", "\u4e0b\u4e00\u4ef6", followUp = item)
        assertSame(StartResult.AlreadyRunningInConversation, result)
        assertTrue(registry.followUps.contains("a"))
        // \u8fd9\u4e2a\u5bf9\u8bdd\u8fd8\u5728\u8dd1,\u53d6\u4e0d\u51fa\u6765
        assertEquals(emptyList<QueuedFollowUp>(), registry.takeReady("a"))
        registry.onEnded(a)
        assertEquals(listOf("id-a"), registry.takeReady("a").map { it.id })
    }

    @Test fun startingAFollowUpRemovesItOnlyWhenExecutionStarts() {
        val item = item("id-b", "b", "\u4e0b\u4e00\u4ef6")
        registry.followUps.add(item)
        val started = registry.tryStart("b", "\u4e0b\u4e00\u4ef6", followUp = item) as StartResult.Started
        assertTrue(registry.followUps.contains("b"))
        assertEquals("id-b", registry.store.all().single().followUpId)
        registry.markRunning(started.run)
        assertFalse(registry.followUps.contains("b"))
        assertEquals(emptyList<QueuedFollowUp>(), registry.takeReady("b"))
    }

    @Test fun recoveryDoesNotRunAnAlreadyRegisteredFollowUpTwice() {
        val item = item("id-r", "r", "\u4e0d\u80fd\u91cd\u590d")
        registry.followUps.add(item)
        registry.tryStart("r", "\u4e0d\u80fd\u91cd\u590d", followUp = item)

        // \u8fdb\u7a0b\u5728\u767b\u8bb0\u540e\u3001\u771f\u6b63\u6267\u884c\u524d\u6d88\u5931\uff1a\u8d26\u672c\u548c\u6301\u4e45\u961f\u5217\u90fd\u8fd8\u5728\uff0c\u6062\u590d\u53ea\u6e05\u7406\u6392\u961f\u9879\uff0c\u4e0d\u518d\u6b21\u8ba4\u9886\u3002
        val recovered = TaskCenter({ limit }, { it.conversationId }, { it.key }, store = registry.store,
            followUps = registry.followUps) { c, g -> Run(c, g) }
        assertEquals(emptyList<QueuedFollowUp>(), recovered.takeReady("r"))
        assertFalse(recovered.followUps.contains("r"))
    }

    @Test fun capacityQueueKeepsDurableItemUntilRunOrCancellation() {
        limit = ParallelLimit(1, null)
        registry.tryStart("a", "\u5360\u7528\u5e76\u884c\u4f4d")
        val item = item("id-capacity", "b", "\u7b49\u5e76\u884c\u4f4d")
        registry.followUps.add(item)
        val queued = (registry.tryStart("b", item.text, followUp = item) as StartResult.Queued).run
        assertTrue(registry.followUps.contains("b"))
        assertEquals(RunPhase.Queued, registry.store.all().single { it.followUpId == item.id }.phase)
        assertTrue(registry.cancelIfQueued(queued))
        assertFalse(registry.followUps.contains("b"))
        assertEquals(emptyList<QueuedFollowUp>(), registry.takeReady("b"))
    }

    @Test fun failedDeferredSaveIsNotReportedAsQueued() {
        val failing = FollowUpQueue(object : FollowUpQueueStore {
            override fun load(): List<QueuedFollowUp> = emptyList()
            override fun save(items: List<QueuedFollowUp>) = error("disk full")
        })
        val center = TaskCenter({ limit }, { it.conversationId }, { it.key }, followUps = failing) { c, g -> Run(c, g) }
        center.tryStart("a", "\u5f53\u524d")
        // true \u8ba9\u670d\u52a1\u8d70 persistFollowUp/startFollowUp \u7684\u53d7\u4fdd\u62a4\u91cd\u8bd5,\u800c\u4e0d\u662f\u5ba3\u79f0\u5df2\u7ecf\u6392\u4e0a\u3002
        assertTrue(center.deferOrStart("a", "\u4e0b\u4e00\u4ef6", "id-failed"))
        assertFalse(center.followUps.contains("a"))
        assertEquals(emptyList<QueuedFollowUp>(), center.takeReady("a"))
    }

    @Test fun capacityCancelDoesNotDropTheNextFollowUp() {
        limit = ParallelLimit(1, null)
        val a = (registry.tryStart("a", "\u4e00") as StartResult.Started).run
        val b = (registry.tryStart("b", "\u4e8c") as StartResult.Queued).run
        registry.deferOrStart("b", "\u4e0b\u4e00\u4ef6", "id-b")
        assertTrue(registry.cancelIfQueued(b))
        // \u5bb9\u91cf\u961f\u5217\u91cc\u7684\u4efb\u52a1\u88ab\u53d6\u6d88\u540e,\u8f6e\u5230\u5b83\u5bf9\u8bdd\u7684\u4e0b\u4e00\u4ef6\u5e94\u8be5\u80fd\u88ab\u53d6\u51fa
        assertEquals(listOf("id-b"), registry.takeReady("b").map { it.id })
        registry.onEnded(a)
    }
}
