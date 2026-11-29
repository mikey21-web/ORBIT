package com.orbit.assistant.core.run

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread

class RemoteSteerInboxTest {
    @Test fun currentTaskSteerWakesTheSameInboxAndPreservesItsScope() = runBlocking {
        val inbox = RunInbox()
        assertEquals(InputReceipt.Accepted, inbox.steerCurrent("remote", "\u53ea\u770b\u4eca\u5929\n\u4e0d\u8981\u53d1\u9001"))
        assertEquals(InputReceipt.Accepted, inbox.send(RunInput.Steer("ui", "also read yesterday")))
        assertTrue(inbox.signal.pending.value)
        assertTrue(inbox.redirects.tryReceive().isSuccess)
        val messages = inbox.takeSteers()
        assertEquals(listOf("remote", "ui"), messages.map { it.messageId })
        assertEquals(listOf(true, false), messages.map { it.currentTaskOnly })
        assertEquals("\u53ea\u770b\u4eca\u5929\n\u4e0d\u8981\u53d1\u9001", messages.first().text)
        assertFalse(inbox.signal.pending.value)
        assertTrue(inbox.closeUnlessSteered())
        assertEquals(InputReceipt.Closed, inbox.steerCurrent("late", "more"))
        assertTrue(inbox.handoffUnconsumed().isEmpty())
        // \u624b\u673a\u539f\u6709\u7684\u7eed\u804a\u884c\u4e3a\u4e0d\u53d8\u3002
        assertEquals(InputReceipt.NextTask, inbox.send(RunInput.Steer("next", "next task")))
    }

    @Test fun cancellationRejectsRemoteInstructionsEvenBeforeTheLoopCloses() {
        val inbox = RunInbox()
        inbox.cancel()
        assertEquals(InputReceipt.Closed, inbox.steerCurrent("late", "continue"))
        assertFalse(inbox.hasSteers())
        assertTrue(inbox.handoffUnconsumed().isEmpty())
    }

    @Test fun unconsumedRemoteMessagesRemainMarkedAsCurrentTaskOnly() = runBlocking {
        val inbox = RunInbox()
        inbox.steerCurrent("remote", "more")
        inbox.send(RunInput.Steer("ui", "next"))
        val left = inbox.handoffUnconsumed()
        assertEquals(listOf("ui"), left.filterNot { it.currentTaskOnly }.map { it.messageId })
        assertEquals(listOf("remote"), left.filter { it.currentTaskOnly }.map { it.messageId })
        assertEquals(InputReceipt.Closed, inbox.steerCurrent("too-late", "more"))
        assertTrue(inbox.handoffUnconsumed().isEmpty())
    }

    @Test fun deliveryAndFinalCloseHaveOneWinner() {
        repeat(100) {
            val inbox = RunInbox()
            val barrier = CyclicBarrier(2)
            var receipt: InputReceipt? = null
            var closed = false
            val writer = thread { barrier.await(); receipt = inbox.steerCurrent("m", "more") }
            val finisher = thread { barrier.await(); closed = inbox.closeUnlessSteered() }
            writer.join(); finisher.join()
            if (closed) {
                assertEquals(InputReceipt.Closed, receipt)
                assertTrue(inbox.handoffUnconsumed().isEmpty())
            } else {
                assertEquals(InputReceipt.Accepted, receipt)
                assertEquals(listOf("m"), inbox.takeSteers().map { it.messageId })
            }
        }
    }
}
