package com.orbit.assistant.task

import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.RunPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRegistryTest {
    private data class Run(val conversationId: String, val goal: String) {
        val key = "$conversationId/$goal"
    }

    private var limit = ParallelLimit(2, null)
    private val registry = TaskRegistry({ limit }, { it.conversationId }, { it.key }) { c, g -> Run(c, g) }

    @Test fun secondConversationStartsWhenLimitTwo() {
        val a = registry.tryStart("a", "\u8bbe\u7f6e\u7248\u672c\u53f7")
        val b = registry.tryStart("b", "\u65b0\u5efa\u95f9\u949f")
        assertTrue(a is StartResult.Started)
        assertTrue(b is StartResult.Started)
        assertEquals(listOf("a", "b"), registry.running().map { it.conversationId })
        assertEquals(Run("b", "\u65b0\u5efa\u95f9\u949f"), registry.byConversation("b"))
    }

    @Test fun sameConversationQueues() {
        registry.tryStart("a", "\u4e00")
        // \u540c\u4e00\u5bf9\u8bdd\u91cc\u5df2\u6709\u4efb\u52a1:\u7167 M1 \u89c4\u5219\u4ea4\u7ed9\u5bf9\u8bdd\u81ea\u5df1\u6392\u961f,\u767b\u8bb0\u5904\u4e0d\u6536
        assertSame(StartResult.AlreadyRunningInConversation, registry.tryStart("a", "\u4e8c"))
        assertEquals(1, registry.runs().size)
    }

    @Test fun scheduledRunsQueueBehindSameConversationEvenWithFreeParallelSlot() {
        val first = (registry.tryStart("a", "\u73b0\u5728\u7684\u4efb\u52a1") as StartResult.Started).run
        val scheduled = registry.tryStart("a", "\u5230\u70b9\u7684\u4efb\u52a1", queueInConversation = true) as StartResult.Queued
        assertEquals(listOf(first), registry.running())
        assertEquals(listOf(scheduled.run), registry.queued())
        assertEquals(listOf(scheduled.run), registry.onEnded(first))
    }

    @Test fun overLimitQueues() {
        limit = ParallelLimit(1, null)
        registry.tryStart("a", "\u4e00")
        val b = registry.tryStart("b", "\u4e8c")
        val c = registry.tryStart("c", "\u4e09")
        assertEquals(1, (b as StartResult.Queued).position)
        assertEquals(2, (c as StartResult.Queued).position)
        assertEquals(listOf("a"), registry.running().map { it.conversationId })
        assertEquals(listOf("b", "c"), registry.queued().map { it.conversationId })
        assertTrue(registry.isQueued(b.run))
        // \u6392\u7740\u961f\u7684\u5bf9\u8bdd\u4e5f\u4e0d\u80fd\u518d\u6536\u7b2c\u4e8c\u4e2a
        assertSame(StartResult.AlreadyRunningInConversation, registry.tryStart("c", "\u56db"))
    }

    @Test fun endedRunStartsQueued() {
        limit = ParallelLimit(1, null)
        val a = (registry.tryStart("a", "\u4e00") as StartResult.Started).run
        val b = (registry.tryStart("b", "\u4e8c") as StartResult.Queued).run
        registry.tryStart("c", "\u4e09")
        assertEquals(listOf(b), registry.onEnded(a))
        assertEquals(listOf("b"), registry.running().map { it.conversationId })
        assertEquals(listOf("c"), registry.queued().map { it.conversationId })
        assertNull(registry.byConversation("a"))
        // \u6392\u961f\u4e2d\u7684\u88ab\u53d6\u6d88:\u4e0d\u653e\u51fa\u65b0\u7684,\u961f\u4f0d\u5f80\u524d\u632a
        val c = registry.byConversation("c")!!
        assertEquals(emptyList<Run>(), registry.onEnded(c))
        assertEquals(emptyList<Run>(), registry.queued())
    }

    // \u4e24\u4e2a\u4efb\u52a1\u540c\u65f6\u8981\u5f00\u540c\u4e00\u4e2a App:\u5148\u5360\u5230\u7684\u90a3\u4e2a\u624d\u80fd\u5f00,\u53e6\u4e00\u4e2a\u62ff\u5230\u300c\u522b\u7684\u4efb\u52a1\u5728\u7528\u300d
    @Test fun sameAppReservedByFirstRun() {
        val a = (registry.tryStart("a", "\u4e00") as StartResult.Started).run
        val b = (registry.tryStart("b", "\u4e8c") as StartResult.Started).run
        assertTrue(registry.reserve("settings", a.key) { true })
        assertTrue(registry.reserve("settings", a.key) { true })
        assertFalse(registry.reserve("settings", b.key) { true })
        // \u5360\u7740\u7684\u4efb\u52a1\u5df2\u4e0d\u5728\u7528\u5b83(App \u81ea\u5df1\u5173\u4e86):\u653e\u7ed9\u540e\u6765\u7684
        assertTrue(registry.reserve("settings", b.key) { false })
        assertFalse(registry.reserve("settings", a.key) { true })
        // \u4efb\u52a1\u7ed3\u675f,\u5360\u7684\u5305\u4e00\u8d77\u653e\u6389
        registry.onEnded(b)
        assertTrue(registry.reserve("settings", a.key) { true })
    }

    @Test fun centerUsesItsResourceSchedulerForMainScreenAndClipboard() {
        assertSame(registry.resources.takeoverQueue, registry.takeoverQueue)
        assertSame(registry.resources.clipboard, registry.clipLock)
    }

    @Test fun cancelIfQueuedOnlyTakesQueuedRuns() {
        limit = ParallelLimit(1, null)
        val a = (registry.tryStart("a", "\u4e00") as StartResult.Started).run
        val b = (registry.tryStart("b", "\u4e8c") as StartResult.Queued).run
        assertFalse(registry.cancelIfQueued(a))
        assertTrue(registry.cancelIfQueued(b))
        assertFalse(registry.cancelIfQueued(b))
        assertEquals(emptyList<Run>(), registry.onEnded(a))
        assertEquals(RunPhase.Ended, registry.store.get(RunId(b.key))?.phase)
    }

    @Test fun centerStoresTransitionsBeforeAndAfterDelivery() {
        limit = ParallelLimit(1, null)
        val a = (registry.tryStart("a", "\u4e00") as StartResult.Started).run
        val b = (registry.tryStart("b", "\u4e8c") as StartResult.Queued).run
        assertEquals(RunPhase.Preparing, registry.store.get(RunId(a.key))?.phase)
        assertEquals(RunPhase.Queued, registry.store.get(RunId(b.key))?.phase)
        registry.markRunning(a)
        assertEquals(true, registry.store.get(RunId(a.key))?.roundInProgress)
        registry.markResult(a, "\u597d\u4e86")
        assertEquals("\u597d\u4e86", registry.store.get(RunId(a.key))?.reply)
        registry.markDelivered(a)
        assertEquals(RunPhase.Ended, registry.store.get(RunId(a.key))?.phase)
        registry.onEnded(a)
        assertEquals(RunPhase.Preparing, registry.store.get(RunId(b.key))?.phase)
    }

    @Test fun channelMessageIsExecutedOnlyOnceAndKeepsItsReplyAddress() {
        val peer = ChannelPeer("wechat", "owner", "thread")
        val first = registry.tryStart("thread", "\u4efb\u52a1", queueInConversation = true,
            channelPeer = peer, channelMessageId = "message-1")
        val duplicate = registry.tryStart("thread", "\u4efb\u52a1", queueInConversation = true,
            channelPeer = peer, channelMessageId = "message-1")
        assertTrue(first is StartResult.Started)
        assertSame(StartResult.DuplicateChannelMessage, duplicate)
        val key = (first as StartResult.Started).run.key
        assertEquals(peer, registry.store.get(RunId(key))?.channelPeer)
        assertEquals("message-1", registry.store.get(RunId(key))?.channelMessageId)
        assertEquals(1, registry.runs().size)
    }

    @Test fun consecutiveChannelMessagesQueueInOrderWithoutMergingOrRepeatingRedeliveries() {
        val peer = ChannelPeer("wechat", "owner", "thread")
        val first = registry.tryStart("thread", "\u76f8\u540c\u7684\u8bdd", queueInConversation = true,
            channelPeer = peer, channelMessageId = "message-1")
        val second = registry.tryStart("thread", "\u76f8\u540c\u7684\u8bdd", queueInConversation = true,
            channelPeer = peer, channelMessageId = "message-2")
        val redelivered = registry.tryStart("thread", "\u76f8\u540c\u7684\u8bdd", queueInConversation = true,
            channelPeer = peer, channelMessageId = "message-2")

        assertTrue(first is StartResult.Started)
        assertTrue(second is StartResult.Queued)
        assertSame(StartResult.DuplicateChannelMessage, redelivered)
        assertEquals(listOf("\u76f8\u540c\u7684\u8bdd", "\u76f8\u540c\u7684\u8bdd"), registry.runs().map { it.goal })
    }

    @Test fun messagesAtFinishingBoundaryAreKeptInOrder() {
        val run = (registry.tryStart("thread", "\u539f\u6765\u7684") as StartResult.Started).run
        assertFalse(registry.deferOrStart("thread", "first", "id-1"))
        assertFalse(registry.deferOrStart("thread", "second", "id-2"))
        // \u5bf9\u8bdd\u8fd8\u6709\u4efb\u52a1:\u4e0d\u4ea4\u51fa
        assertEquals(emptyList<QueuedFollowUp>(), registry.takeReady())
        registry.onEnded(run)
        // \u540c\u4e00\u5bf9\u8bdd\u4e00\u6b21\u53ea\u53d6\u4e00\u4ef6;\u7b2c\u4e00\u4ef6\u8dd1\u5b8c\u4e4b\u524d\u7b2c\u4e8c\u4ef6\u7ee7\u7eed\u6392\u7740
        assertEquals(listOf("first"), registry.takeReady().map { it.text })
        assertEquals(listOf("second"), registry.takeReady().map { it.text })
        assertEquals(emptyList<QueuedFollowUp>(), registry.takeReady())
    }

    // \u6536\u5c3e\u548c\u7559\u8bdd\u540c\u65f6\u53d1\u751f:\u8981\u4e48\u5f53\u573a\u5f00\u59cb,\u8981\u4e48\u7559\u4e0b\u540e\u5728\u6536\u5c3e\u65f6\u4ea4\u51fa,\u4e0d\u4f1a\u4e24\u5934\u90fd\u843d\u7a7a
    @Test fun deferRacingWithEndNeverStrandsTheMessage() {
        repeat(200) { i ->
            val run = (registry.tryStart("t$i", "\u539f\u6765\u7684") as StartResult.Started).run
            var startedNow = false
            val t = Thread { startedNow = registry.deferOrStart("t$i", "\u63d2\u8bdd", "id-$i") }
            t.start()
            registry.onEnded(run)
            t.join()
            val handedOut = registry.takeReady().any { it.conversationId == "t$i" }
            assertTrue("message $i lost or duplicated", startedNow != handedOut)
        }
    }

    // \u7559\u4e0b\u7684\u8bdd\u53ea\u7b49\u81ea\u5df1\u7684\u5bf9\u8bdd\u7a7a\u51fa\u6765,\u4e0d\u7b49\u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1
    @Test fun deferredMessageStartsWhenItsConversationIsFree() {
        val a = (registry.tryStart("a", "\u4e00") as StartResult.Started).run
        registry.tryStart("b", "\u522b\u7684\u5bf9\u8bdd")
        assertFalse(registry.deferOrStart("a", "\u4e0b\u4e00\u4ef6", "id-a"))
        registry.onEnded(a)
        assertEquals(listOf("\u4e0b\u4e00\u4ef6"), registry.takeReady().map { it.text })
        assertTrue(registry.deferOrStart("c", "\u7a7a\u7740\u7684\u5bf9\u8bdd", "id-c"))
    }

    @Test fun sameWorkspaceConversationsSerializeWhileOtherWorkspacesRunInParallel() {
        val workspaces = mapOf("p1-a" to "p:proj-1", "p1-b" to "p:proj-1", "p1-c" to "p:proj-1", "other" to "other")
        val shared = TaskRegistry<Run>(
            { ParallelLimit(2, null) },
            { it.conversationId },
            { it.key },
            workspaceOf = { workspaces[it.conversationId] ?: it.conversationId },
            resolveWorkspace = { workspaces[it] ?: it },
        ) { c, g -> Run(c, g) }

        val first = (shared.tryStart("p1-a", "\u6b651") as StartResult.Started).run
        val second = (shared.tryStart("p1-b", "\u6b652") as StartResult.Queued)
        val third = (shared.tryStart("p1-c", "\u6b653") as StartResult.Queued)
        val other = (shared.tryStart("other", "\u72ec\u7acb\u4efb\u52a1") as StartResult.Started).run

        assertEquals(1, second.position)
        assertEquals(2, third.position)
        assertEquals(listOf(first, other), shared.running())

        // \u7ed3\u675f other \u65f6\uff0cp1-b/p1-c \u4ecd\u9700\u7b49 p1-a \u5b8c\u6210\uff0c\u4e0d\u80fd\u5e76\u53d1\u8dd1\u8fdb p:proj-1
        assertEquals(emptyList<Run>(), shared.onEnded(other))
        assertEquals(listOf(first), shared.running())

        // \u7ed3\u675f p1-a \u65f6\u4ec5\u6309 FIFO \u653e\u51fa p1-b\uff0cp1-c \u7ee7\u7eed\u6392\u961f
        assertEquals(listOf(second.run), shared.onEnded(first))
        assertEquals(listOf(second.run), shared.running())
        assertEquals(listOf(third.run), shared.queued())

        assertEquals(listOf(third.run), shared.onEnded(second.run))
        assertEquals(listOf(third.run), shared.running())
    }
}
