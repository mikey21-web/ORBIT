package com.orbit.assistant.core.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class RunInboxTest {
    @Test fun withdrawingOneMessageLeavesTheOthersInOrder() {
        val inbox = RunInbox()
        inbox.steer("a", "\u6539\u8fd9\u53e5")
        inbox.steer("b", "\u7559\u4e0b\u8fd9\u53e5")
        assertTrue(inbox.withdrawSteer("a"))
        assertFalse(inbox.withdrawSteer("a"))
        assertEquals(listOf(RunInbox.UserSteer("b", "\u7559\u4e0b\u8fd9\u53e5")), inbox.takeSteers())
    }

    @Test fun withdrawingTheLastMessageClearsTheWakeup() {
        val inbox = RunInbox()
        inbox.steer("a", "\u64a4\u56de")
        assertTrue(inbox.withdrawSteer("a"))
        assertFalse(inbox.hasSteers())
        assertTrue(inbox.redirects.tryReceive().isFailure)
        assertTrue(inbox.close().isEmpty())
    }

    @Test fun consumedOrClosedMessagesCannotBeWithdrawn() {
        val consumed = RunInbox()
        consumed.steer("a", "\u5df2\u7ecf\u4ea4\u7ed9\u6a21\u578b")
        assertEquals(1, consumed.takeSteers().size)
        assertFalse(consumed.withdrawSteer("a"))
        val closed = RunInbox()
        closed.steer("b", "\u7559\u7ed9\u4e0b\u4e00\u4efb\u52a1")
        closed.close()
        assertFalse(closed.withdrawSteer("b"))
        assertEquals(listOf(RunInbox.UserSteer("b", "\u7559\u7ed9\u4e0b\u4e00\u4efb\u52a1")), closed.handoffUnconsumed())
    }

    // \u7535\u8111\u8ffd\u52a0\u7684\u53ea\u5f52\u5f53\u524d\u4efb\u52a1,\u64a4\u4e0d\u64a4\u7531\u7535\u8111\u5b9a:\u624b\u673a\u8fd9\u8fb9\u64a4\u4e0d\u56de,\u5b83\u7167\u6837\u4ea4\u7ed9\u6a21\u578b
    @Test fun remoteSteersCannotBeWithdrawn() {
        val inbox = RunInbox()
        inbox.steerCurrent("r", "\u7535\u8111\u8ffd\u52a0")
        inbox.steer("p", "\u624b\u673a\u63d2\u8bdd")
        assertFalse(inbox.withdrawSteer("r"))
        assertTrue(inbox.withdrawSteer("p"))
        assertTrue(inbox.hasSteers())
        assertEquals(listOf(RunInbox.UserSteer("r", "\u7535\u8111\u8ffd\u52a0", currentTaskOnly = true)), inbox.takeSteers())
    }

    @Test fun withdrawalAndModelPickupHaveOnlyOneWinner() {
        repeat(100) {
            val inbox = RunInbox()
            inbox.steer("a", "\u539f\u8bdd")
            val withdrawn = AtomicBoolean()
            val editor = Thread { withdrawn.set(inbox.withdrawSteer("a")) }
            editor.start()
            val pickedUp = inbox.takeSteers()
            editor.join()
            assertEquals(1, (if (withdrawn.get()) 1 else 0) + pickedUp.size)
        }
    }
}
