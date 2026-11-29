package com.orbit.assistant.core.trigger

import com.orbit.assistant.core.run.PauseFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6682\u505c\u671f\u95f4\u5230\u70b9\u7684\u8ba1\u5212:\u8bb0\u6210\u300c\u56e0\u6682\u505c\u8df3\u8fc7\u300d,\u6062\u590d\u540e\u4e0d\u8865\u8dd1;\u6062\u590d\u53ea\u653e\u884c\u4ee5\u540e\u7684\u65f6\u6bb5\u3002 */
class TriggerPauseTest {
    @Test fun dueWindowWhilePausedIsSkippedAndNotReplayedAfterResume() {
        val store = MemoryTriggerStore()
        store.upsert(TriggerDefinition("daily", "t", "do", 1_000, intervalMs = 10_000))
        store.upsert(TriggerDefinition("once", "t", "do", 1_000))
        var paused = true
        val sent = mutableListOf<Pair<String, Long>>()
        val engine = TriggerEngine(store, {}, paused = PauseFlag { paused }) { t, w -> sent += t.id to w.dueAtMs }

        engine.fire(1_000)
        assertTrue(sent.isEmpty())
        val skipped = store.windows()
        assertEquals(2, skipped.size)
        assertTrue(skipped.all { it.state == TriggerWindowState.Skipped && it.reason == PauseFlag.REASON })

        paused = false
        // \u6062\u590d\u540e\u540c\u4e00\u65f6\u523b\u518d\u54cd\u4e00\u6b21(\u95f9\u949f\u91cd\u6392\u3001\u8fdb\u7a0b\u91cd\u542f\u540e\u8865 fire):\u8df3\u8fc7\u7684\u65f6\u6bb5\u4e0d\u518d\u6d3e\u53d1
        engine.fire(1_000)
        engine.fire(5_000)
        assertTrue(sent.isEmpty())
        // \u4e00\u6b21\u6027\u8ba1\u5212\u7684\u65f6\u6bb5\u5df2\u7ecf\u8bb0\u8fc7\u8d26,\u6062\u590d\u4e5f\u4e0d\u4f1a\u518d\u8dd1
        assertEquals(false, store.get("once")!!.enabled)

        // \u6062\u590d\u4ee5\u540e\u7684\u65b0\u65f6\u6bb5\u7167\u5e38\u8dd1
        engine.fire(11_000)
        assertEquals(listOf("daily" to 11_000L), sent)
    }

    @Test fun idleOnlyPlanIsSkippedWhilePausedInsteadOfWaitingForResume() {
        val store = MemoryTriggerStore()
        store.upsert(TriggerDefinition("idle", "t", "do", 1_000, idleOnly = true))
        var paused = true
        val sent = mutableListOf<String>()
        val engine = TriggerEngine(store, {}, isIdle = { false }, paused = PauseFlag { paused }) { t, _ -> sent += t.id }

        engine.fire(1_000)
        assertEquals(TriggerWindowState.Skipped, store.windows().single().state)
        paused = false
        engine.fire(2_000)
        assertTrue(sent.isEmpty())
    }
}
