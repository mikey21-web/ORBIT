package com.orbit.assistant.proactive

import com.orbit.assistant.proactive.ProactiveLockPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProactiveLockPolicyTest {
    // \u4e0b\u9762\u4e09\u4e2a:\u7167\u7740\u8fd4\u56de\u7684\u52a8\u4f5c\u505a,\u7ed9\u4e86\u8865\u6536\u5c31\u5f53\u901a\u77e5\u680f\u8bfb\u6210\u4e86(\u8fd0\u884c\u65f6\u8bfb\u6210\u4e4b\u540e\u4f1a\u8bf4\u4e00\u58f0 caughtUp)\u3002\u8bfb\u4e0d\u6210\u7684\u60c5\u51b5\u53e6\u6709\u6d4b\u8bd5
    private fun ProactiveLockPolicy.startOk(locked: Boolean, connected: Boolean) = start(locked, connected).also { if (Action.CatchUp in it) caughtUp() }
    private fun ProactiveLockPolicy.unlockedOk(connected: Boolean) = unlocked(connected).also { if (Action.CatchUp in it) caughtUp() }
    private fun ProactiveLockPolicy.connectedOk(locked: Boolean, nowMs: Long) = connected(locked, nowMs).also { if (Action.CatchUp in it) caughtUp() }

    @Test fun startUnlockedRebinds() = assertEquals(listOf(Action.Rebind), ProactiveLockPolicy(0).start(locked = false, connected = false))

    @Test fun startLockedKeepsTheStoredLockTime() {
        val p = ProactiveLockPolicy(100)
        assertEquals(emptyList<Action>(), p.startOk(locked = true, connected = false))
        assertEquals(100L, p.lockedAtMs)
        // \u540c\u4e00\u6bb5\u9501\u7740\u91cc\u518d\u770b\u5230\u9501\u7740,\u4e0d\u6539\u9501\u5c4f\u65f6\u95f4
        assertEquals(emptyList<Action>(), p.locked(500, connected = false))
        assertEquals(100L, p.lockedAtMs)
        assertEquals(listOf(Action.Rebind), p.unlockedOk(connected = false))
    }

    @Test fun lockPersistsOnceAndUnbinds() {
        val p = ProactiveLockPolicy(0)
        p.startOk(locked = false, connected = true)
        assertEquals(listOf(Action.PersistLockedAt(1_000), Action.Unbind), p.locked(1_000, connected = true))
        assertEquals(listOf(Action.Unbind), p.locked(2_000, connected = true))
        assertEquals(emptyList<Action>(), p.locked(3_000, connected = false))
        assertEquals(1_000L, p.lockedAtMs)
    }

    @Test fun unlockRebindsOrCatchesUpWhenStillConnected() {
        val p = ProactiveLockPolicy(0)
        p.startOk(locked = false, connected = true)
        p.locked(1_000, connected = true)
        assertEquals(listOf(Action.Rebind), p.unlockedOk(connected = false))
        assertEquals(emptyList<Action>(), p.unlockedOk(connected = false)) // \u5df2\u7ecf\u89e3\u9501,\u4e0d\u91cd\u590d
        p.locked(2_000, connected = true)
        // \u89e3\u7ed1\u6ca1\u6210\u529f\u3001\u4e00\u76f4\u8fde\u7740:\u4e0d\u4f1a\u518d\u6709\u300c\u8fde\u4e0a\u300d,\u76f4\u63a5\u8865\u6536
        assertEquals(listOf(Action.CatchUp), p.unlockedOk(connected = true))
    }

    @Test fun connectedWhileUnlockedCatchesUpAndWhileLockedUnbinds() {
        val p = ProactiveLockPolicy(0)
        p.startOk(locked = false, connected = false)
        assertEquals(listOf(Action.CatchUp), p.connectedOk(locked = false, nowMs = 10))
        assertEquals(listOf(Action.PersistLockedAt(20), Action.Unbind), p.connectedOk(locked = true, nowMs = 20))
    }

    @Test fun postIgnoredBeforeTheLockBroadcastMovesTheLockTimeBack() {
        val p = ProactiveLockPolicy(0)
        p.startOk(locked = false, connected = true)
        // \u670d\u52a1\u5148\u8bfb\u5230\u9501\u7740,\u7565\u8fc7\u4e86 900 \u53d1\u51fa\u7684\u901a\u77e5;\u5e7f\u64ad\u5728 1000 \u624d\u5230
        assertEquals(listOf(Action.PersistLockedAt(899), Action.Unbind), p.ignoredWhileLocked(900, connected = true))
        assertEquals(emptyList<Action>(), p.locked(1_000, connected = false))
        assertEquals(899L, p.lockedAtMs)
        // \u66f4\u65e9\u7684\u4e00\u6761\u518d\u5f80\u524d\u632a,\u66f4\u665a\u7684\u4e0d\u52a8
        assertEquals(listOf(Action.PersistLockedAt(799)), p.ignoredWhileLocked(800, connected = false))
        assertEquals(emptyList<Action>(), p.ignoredWhileLocked(950, connected = false))
        assertEquals(799L, p.lockedAtMs)
    }

    // ---- \u6b20\u7740\u7684\u8865\u6536:\u9501\u5c4f\u65f6\u95f4\u7559\u5728\u6700\u65e9\u90a3\u6bb5\u8fd8\u6ca1\u8865\u6536\u7684\u9501\u7740\u7684\u5f00\u5934 ----

    // \u9501(\u89e3\u7ed1)→ \u901a\u77e5 N \u53d1\u51fa → \u89e3\u9501(\u8bf7\u91cd\u7ed1)→ \u8fde\u4e0a\u4e4b\u524d\u53c8\u9501\u4e86 → \u9501\u7740\u65f6\u8fde\u4e0a(\u53ea\u89e3\u7ed1)→ \u89e3\u9501\u3001\u8fde\u4e0a:\u8865\u6536\u8981\u76d6\u4f4f N
    @Test fun relockBeforeTheListenerConnectsKeepsTheEarlierLockTime() {
        val p = ProactiveLockPolicy(0)
        assertEquals(listOf(Action.CatchUp), p.startOk(locked = false, connected = true))
        assertEquals(listOf(Action.PersistLockedAt(1_000), Action.Unbind), p.locked(1_000, connected = true))
        val postedN = 2_000L
        assertEquals(listOf(Action.Rebind), p.unlockedOk(connected = false))
        // \u8fd8\u6ca1\u8fde\u4e0a\u5c31\u53c8\u9501\u4e86:\u4e0d\u5f80\u540e\u632a,\u4e5f\u4e0d\u5b58
        assertEquals(emptyList<Action>(), p.locked(3_000, connected = false))
        assertEquals(listOf(Action.Unbind), p.connectedOk(locked = true, nowMs = 3_500))
        assertEquals(1_000L, p.lockedAtMs)
        assertEquals(listOf(Action.Rebind), p.unlockedOk(connected = false))
        assertEquals(listOf(Action.CatchUp), p.connectedOk(locked = false, nowMs = 4_000))
        assertTrue("\u8865\u6536\u4ece N \u4e4b\u524d\u7b97\u8d77", p.lockedAtMs < postedN)
        // \u8865\u6536\u8fc7\u4e86:\u4e0b\u4e00\u6b21\u9501\u5c4f\u7167\u5e38\u8bb0\u65b0\u7684\u9501\u5c4f\u65f6\u95f4
        assertEquals(listOf(Action.PersistLockedAt(5_000), Action.Unbind), p.locked(5_000, connected = true))
        assertEquals(5_000L, p.lockedAtMs)
    }

    // \u8fdb\u7a0b\u8d77\u6765\u65f6\u6ca1\u9501,\u7b2c\u4e00\u6b21\u8fde\u4e0a\u4e4b\u524d\u9501\u4e86:\u6cbf\u7528\u5b58\u7740\u7684\u9501\u5c4f\u65f6\u95f4,\u76f4\u5230\u771f\u7684\u8865\u6536\u8fc7
    @Test fun lockBeforeTheFirstConnectAfterStartKeepsTheStoredLockTime() {
        val p = ProactiveLockPolicy(100)
        assertEquals(listOf(Action.Rebind), p.startOk(locked = false, connected = false))
        assertEquals(emptyList<Action>(), p.locked(500, connected = false))
        assertEquals(100L, p.lockedAtMs)
        assertEquals(listOf(Action.Rebind), p.unlockedOk(connected = false))
        assertEquals(listOf(Action.CatchUp), p.connectedOk(locked = false, nowMs = 600))
        assertEquals(100L, p.lockedAtMs)
        assertEquals(listOf(Action.PersistLockedAt(900)), p.locked(900, connected = false))
    }

    @Test fun severalFlapsBeforeAConnectKeepTheFirstLockTime() {
        val p = ProactiveLockPolicy(0)
        p.startOk(locked = false, connected = true)
        p.locked(1_000, connected = true)
        for (t in listOf(2_000L, 3_000L, 4_000L)) {
            assertEquals(listOf(Action.Rebind), p.unlockedOk(connected = false))
            assertEquals(emptyList<Action>(), p.locked(t, connected = false))
        }
        assertEquals(listOf(Action.Unbind), p.connectedOk(locked = true, nowMs = 4_500))
        p.unlockedOk(connected = false)
        assertEquals(listOf(Action.CatchUp), p.connectedOk(locked = false, nowMs = 5_000))
        assertEquals(1_000L, p.lockedAtMs)
    }

    // \u666e\u901a\u7684\u4e00\u9501\u4e00\u89e3:\u6bcf\u6b21\u8865\u6536\u8fc7\u540e,\u4e0b\u4e00\u6b21\u9501\u5c4f\u90fd\u5b58\u65b0\u7684\u65f6\u95f4
    @Test fun eachLockAfterACatchUpPersistsItsOwnTime() {
        val p = ProactiveLockPolicy(0)
        p.startOk(locked = false, connected = true)
        for (t in listOf(1_000L, 2_000L, 3_000L)) {
            assertEquals(listOf(Action.PersistLockedAt(t), Action.Unbind), p.locked(t, connected = true))
            assertEquals(listOf(Action.Rebind), p.unlockedOk(connected = false))
            assertEquals(listOf(Action.CatchUp), p.connectedOk(locked = false, nowMs = t + 100))
            assertEquals(t, p.lockedAtMs)
        }
        // \u89e3\u7ed1\u6ca1\u6210\u529f\u3001\u4e00\u76f4\u8fde\u7740\u65f6\u89e3\u9501\u5c31\u8865\u6536,\u540c\u6837\u7b97\u8865\u6536\u8fc7
        p.locked(4_000, connected = true)
        assertEquals(listOf(Action.CatchUp), p.unlockedOk(connected = true))
        assertEquals(listOf(Action.PersistLockedAt(5_000)), p.locked(5_000, connected = false))
    }

    // \u6b20\u7740\u8865\u6536\u65f6,\u7565\u8fc7\u7684\u901a\u77e5\u53ea\u80fd\u628a\u9501\u5c4f\u65f6\u95f4\u5f80\u524d\u632a
    @Test fun ignoredWhileOwedOnlyMovesTheTimeEarlier() {
        val p = ProactiveLockPolicy(1_000)
        p.startOk(locked = false, connected = false)
        assertEquals(emptyList<Action>(), p.ignoredWhileLocked(1_500, connected = false))
        assertEquals(1_000L, p.lockedAtMs)
        assertEquals(listOf(Action.PersistLockedAt(799)), p.ignoredWhileLocked(800, connected = false))
        assertEquals(799L, p.lockedAtMs)
        p.unlockedOk(connected = false)
        assertEquals(listOf(Action.Unbind), p.ignoredWhileLocked(900, connected = true))
        assertEquals(799L, p.lockedAtMs)
    }

    // \u8865\u6536\u65f6\u901a\u77e5\u680f\u8bfb\u4e0d\u51fa\u6765(\u76d1\u542c\u521a\u65ad\u5f00\u3001\u7cfb\u7edf\u629b\u5f02\u5e38):\u8fd9\u4e00\u6b21\u7b49\u4e8e\u6ca1\u8865,\u8fd8\u6b20\u7740\u3002
    // \u4e0b\u4e00\u6b21\u9501\u5c4f\u4e0d\u80fd\u628a\u9501\u5c4f\u65f6\u95f4\u5f80\u540e\u632a——\u8fd8\u5728\u901a\u77e5\u680f\u91cc\u7684\u90a3\u6279\u662f\u5728\u5b83\u4e4b\u524d\u53d1\u51fa\u7684,\u5f80\u540e\u632a\u5c31\u518d\u4e5f\u8865\u4e0d\u56de\u6765
    @Test fun aCatchUpThatCouldNotReadTheShadeIsStillOwed() {
        val p = ProactiveLockPolicy(100_000)
        p.start(locked = true, connected = false)
        assertEquals(listOf(Action.Rebind), p.unlocked(connected = false))
        // \u8fde\u4e0a\u4e86,\u7ed9\u51fa\u8865\u6536——\u4f46\u8bfb\u901a\u77e5\u680f\u5931\u8d25,\u6ca1\u6709\u4eba\u8bf4 caughtUp
        assertEquals(listOf(Action.CatchUp), p.connected(locked = false, nowMs = 160_000))
        assertTrue(p.catchUpOwed)
        // \u53c8\u9501\u4e86:\u9501\u5c4f\u65f6\u95f4\u7559\u5728\u539f\u6765\u90a3\u4e00\u6bb5\u7684\u5f00\u5934,\u4e0d\u5b58\u65b0\u7684
        assertEquals(listOf(Action.Unbind), p.locked(nowMs = 200_000, connected = true))
        assertEquals(100_000L, p.lockedAtMs)
        // \u518d\u89e3\u9501\u3001\u8fde\u4e0a:\u8fd9\u56de\u8bfb\u6210\u4e86,150 \u79d2\u65f6\u53d1\u51fa\u7684\u90a3\u6761\u5728\u300c\u9501\u5c4f\u4e4b\u540e\u300d\u7684\u8303\u56f4\u91cc
        p.unlocked(connected = false)
        assertEquals(listOf(Action.CatchUp), p.connected(locked = false, nowMs = 260_000))
        val earlier = com.orbit.assistant.core.proactive.NoticeRecord("k", "com.chat", 150_000, "t", "x")
        assertEquals(listOf(earlier), com.orbit.assistant.core.proactive.CatchUp.select(listOf(earlier), enabledAtMs = 0, lastLockedAtMs = p.lockedAtMs - 5_000))
        p.caughtUp()
        assertEquals(false, p.catchUpOwed)
        // \u8fd8\u4e0a\u4e4b\u540e,\u4e0b\u4e00\u6b21\u9501\u5c4f\u624d\u8bb0\u81ea\u5df1\u7684\u65f6\u95f4
        assertEquals(listOf(Action.PersistLockedAt(300_000), Action.Unbind), p.locked(nowMs = 300_000, connected = true))
    }

    // \u8fd8\u6b20\u7740\u7684\u65f6\u5019\u6709\u673a\u4f1a\u5c31\u518d\u8bd5:\u6ca1\u9501\u3001\u76d1\u542c\u8fde\u7740\u624d\u8bd5;\u9501\u7740\u7684\u7b49\u89e3\u9501,\u6ca1\u8fde\u4e0a\u7684\u7b49\u8fde\u4e0a,\u8fd8\u4e0a\u4e86\u7684\u4e0d\u8bd5
    @Test fun anOwedCatchUpIsRetriedWhenPossible() {
        val p = ProactiveLockPolicy(0)
        p.start(locked = false, connected = true)
        assertTrue(p.catchUpOwed)
        assertEquals(listOf(Action.CatchUp), p.retry(locked = false, connected = true))
        assertEquals(emptyList<Action>(), p.retry(locked = true, connected = true))
        assertEquals(emptyList<Action>(), p.retry(locked = false, connected = false))
        p.caughtUp()
        assertEquals(emptyList<Action>(), p.retry(locked = false, connected = true))
        // \u9501\u7740\u7684\u90a3\u4e00\u6bb5\u91cc\u4e0d\u8bd5
        p.locked(1_000, connected = true)
        assertEquals(emptyList<Action>(), p.retry(locked = false, connected = true))
    }
}
