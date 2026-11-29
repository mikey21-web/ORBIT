package com.orbit.assistant.task

import org.junit.Assert.assertEquals
import org.junit.Test

class SteerJoinTest {
    private val notes = listOf(
        SteerNote("m1", "\u6539\u6210\u67e5\u660e\u5929", SteerState.Received),
        SteerNote("m2", "\u987a\u4fbf\u770b\u770b\u540e\u5929", SteerState.Received),
    )

    // \u4e00\u6279\u4e24\u53e5\u63d2\u8bdd\u4e00\u8d77\u4ea4\u7ed9\u6a21\u578b:\u6253\u65ad\u7684\u90a3\u6bb5\u5b57\u53ea\u6302\u5728\u7b2c\u4e00\u53e5\u4e0a,\u7b2c\u4e8c\u53e5\u6ca1\u6709
    @Test fun interruptedReplyGoesToTheFirstSteerOfTheBatch() {
        val join = SteerJoin()
        join.interrupted("\u4eca\u5929\u6674")
        val after = join.joined(join.joined(notes, "m1"), "m2")
        assertEquals(listOf(SteerState.Joined, SteerState.Joined), after.map { it.state })
        assertEquals(listOf("\u4eca\u5929\u6674", null), after.map { it.interrupted })
    }

    // \u6ca1\u6709\u6253\u65ad\u4ec0\u4e48\u65f6\u53ea\u6539\u53bb\u5411
    @Test fun steerWithoutInterruptionOnlyChangesState() {
        val after = SteerJoin().joined(notes, "m2")
        assertEquals(listOf(SteerState.Received, SteerState.Joined), after.map { it.state })
        assertEquals(listOf(null, null), after.map { it.interrupted })
    }

    // \u7528\u8fc7\u5373\u6e05:\u4e0b\u4e00\u6279\u63d2\u8bdd\u4e0d\u4f1a\u518d\u6302\u4e0a\u4e0a\u4e00\u6b21\u7684\u90a3\u6bb5\u5b57
    @Test fun interruptedReplyIsUsedOnce() {
        val join = SteerJoin()
        join.interrupted("\u4eca\u5929\u6674")
        val first = join.joined(notes, "m1")
        val second = join.joined(first + SteerNote("m3", "\u7b97\u4e86", SteerState.Received), "m3")
        assertEquals(listOf("\u4eca\u5929\u6674", null, null), second.map { it.interrupted })
    }

    // \u63d2\u8bdd\u4e4b\u524d\u5df2\u7ecf\u8bf4\u5b8c\u7684\u56de\u590d\u540c\u6837\u6302\u5230\u8fd9\u4e00\u6279\u7684\u7b2c\u4e00\u53e5\u4e0a,\u548c\u88ab\u6253\u65ad\u7684\u5206\u5f00\u8bb0
    @Test fun finishedReplyGoesToTheFirstSteerAndIsUsedOnce() {
        val join = SteerJoin()
        join.finished("\u5149\u5408\u4f5c\u7528\u662f……\u7684\u8fc7\u7a0b\u3002")
        val after = join.joined(join.joined(notes, "m1"), "m2")
        assertEquals(listOf("\u5149\u5408\u4f5c\u7528\u662f……\u7684\u8fc7\u7a0b\u3002", null), after.map { it.finished })
        assertEquals(listOf(null, null), after.map { it.interrupted })
    }

    @Test fun remoteStatusExcludesLocalMessagesAndDistinguishesReceiptConsumptionAndDiscard() {
        val local = SteerNote("local", "phone-only text", SteerState.Joined)
        val remote = SteerNote("remote", "only today", SteerState.Received, remote = true)
        assertEquals(listOf(com.orbit.assistant.core.remote.RemoteSteer("remote", "received")), remoteSteers(listOf(local, remote)))
        val joined = SteerJoin().joined(listOf(local, remote), "remote")
        assertEquals(listOf(com.orbit.assistant.core.remote.RemoteSteer("remote", "joined")), remoteSteers(joined))
        assertEquals(listOf(com.orbit.assistant.core.remote.RemoteSteer("remote", "not_applied")),
            remoteSteers(listOf(remote.copy(state = SteerState.Cancelled))))
        assertEquals(listOf(com.orbit.assistant.core.remote.RemoteSteer("remote", "not_applied")),
            remoteSteers(listOf(local, remote), finished = true))
        assertEquals(listOf(com.orbit.assistant.core.remote.RemoteSteer("remote", "joined")),
            remoteSteers(joined, finished = true))
    }

    // \u8fdc\u7a0b\u63d2\u8bdd\u672c\u6765\u64a4\u4e0d\u56de;\u4e07\u4e00\u662f\u64a4\u56de\u72b6\u6001\u4e5f\u53ea\u62a5\u6ca1\u7528\u4e0a,\u4e0d\u591a\u51fa\u4e00\u79cd\u5bf9\u5916\u72b6\u6001;\u624b\u673a\u4e0a\u64a4\u56de\u7684\u4e0d\u62a5\u7ed9\u7535\u8111
    @Test fun withdrawnMapsToNotAppliedAndLocalWithdrawalsStayHidden() {
        val remote = SteerNote("remote", "only today", SteerState.Withdrawn, remote = true)
        val local = SteerNote("local", "phone-only text", SteerState.Withdrawn)
        assertEquals(listOf(com.orbit.assistant.core.remote.RemoteSteer("remote", "not_applied")), remoteSteers(listOf(local, remote)))
        assertEquals(listOf(com.orbit.assistant.core.remote.RemoteSteer("remote", "not_applied")),
            remoteSteers(listOf(local, remote), finished = true))
    }
}
