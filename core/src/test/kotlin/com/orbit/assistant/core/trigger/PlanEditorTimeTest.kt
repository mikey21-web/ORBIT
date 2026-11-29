package com.orbit.assistant.core.trigger

import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanEditorTimeTest {
    private val now = Instant.parse("2026-11-13T00:00:00Z").toEpochMilli()
    private val due = Instant.parse("2026-11-13T01:30:45.123Z").toEpochMilli()

    private fun plan(intervalMs: Long? = null) = TriggerDefinition(
        "plan", "thread", "old goal", due, intervalMs = intervalMs,
    )

    @Test fun contentEditsPreserveTheExactOneShotAndIntervalTimes() {
        for (interval in listOf(null, 60_000L)) {
            val original = plan(interval)
            val edited = edit(original, original.toPlanDraft().copy(content = "new goal"))

            assertEquals("new goal", edited.goal)
            assertEquals(due, edited.nextAtMs)
            assertEquals(interval, edited.intervalMs)
            assertEquals(due, upcoming(edited, now, 3).first())
        }
    }

    @Test fun aFutureTimeInTheCurrentMinuteCanStillBeEdited() {
        val original = plan()
        val edited = edit(original, original.toPlanDraft().copy(content = "new goal"), due - 1_000)

        assertEquals(due, edited.nextAtMs)
    }

    @Test fun editingAnOverduePlanKeepsItsExistingTimeAndLedgerWindow() {
        for (interval in listOf(null, 60_000L)) {
            val original = plan(interval).copy(enabled = false)
            val window = TriggerWindow(original.id, due, due, state = TriggerWindowState.Delivered)
            val store = MemoryTriggerStore(TriggerSnapshot(listOf(original), listOf(window)))
            val edited = edit(original, original.toPlanDraft().copy(content = "new goal"), due + 1_000)

            assertTrue(store.edit(edited))
            assertEquals(due, store.get(original.id)!!.nextAtMs)
            assertFalse(store.get(original.id)!!.enabled)
            assertEquals(listOf(window), store.windows())
            assertTrue(store.get(original.id)!!.slotTaken(store.windows()))
        }
    }

    @Test fun changingTheLocalTimeUsesTheNewMinute() {
        val original = plan()
        val draft = original.toPlanDraft()
        val newTime = Instant.parse("2026-11-13T02:15:00Z").toEpochMilli()
        val edited = edit(original, draft.copy(firstAt = formatPlanEditorTime(newTime, draft.zone)))

        assertEquals(newTime, edited.nextAtMs)
    }

    @Test fun changingTheZoneReinterpretsTheLocalTime() {
        val original = plan()
        val draft = original.toPlanDraft()
        val local = Instant.ofEpochMilli(due).atZone(ZoneId.of(draft.zone)).toLocalDateTime()
            .withSecond(0).withNano(0)
        val zone = if (ZoneId.of(draft.zone).rules == ZoneId.of("UTC").rules) "Asia/Shanghai" else "UTC"
        val edited = edit(original, draft.copy(zone = zone), now - 86_400_000)

        assertEquals(local.atZone(ZoneId.of(zone)).toInstant().toEpochMilli(), edited.nextAtMs)
    }

    @Test fun anExplicitIsoTimeCanChangeTheSecondsWithinTheSameMinute() {
        val original = plan()
        val newTime = Instant.parse("2026-11-13T01:30:00Z")
        val edited = edit(original, original.toPlanDraft().copy(firstAt = newTime.toString()))

        assertEquals(newTime.toEpochMilli(), edited.nextAtMs)
    }

    /** \u65e5\u671f/\u65f6\u95f4\u9009\u62e9\u5668\u8bfb\u7f16\u8f91\u6846:\u5f53\u5730\u683c\u5f0f\u548c ISO \u90fd\u8981\u8ba4,\u586b\u9519\u7684\u8fd4\u56de\u7a7a\u8ba9\u7528\u6237\u7ee7\u7eed\u6539\u3002 */
    @Test fun pickersReadLocalAndIsoEditorTimes() {
        assertEquals(
            LocalDateTime.of(2026, 11, 13, 9, 30),
            parsePlanEditorTime("2026-11-13 09:30", "Asia/Shanghai"),
        )
        assertEquals(
            LocalDateTime.of(2026, 11, 13, 9, 30, 45),
            parsePlanEditorTime("2026-11-13T01:30:45Z", "Asia/Shanghai"),
        )
        assertNull(parsePlanEditorTime("2026-02-30 08:30", "Asia/Shanghai"))
        assertNull(parsePlanEditorTime("", "Asia/Shanghai"))
        assertNull(parsePlanEditorTime("2026-11-13 09:30", "not/a zone"))
    }

    /** \u65f6\u523b\u82af\u7247\u7684\u89e3\u6790\u548c\u5199\u56de\u4e0e\u4fdd\u5b58\u89c4\u5219\u4e00\u81f4:\u6392\u5e8f\u3001\u53bb\u91cd\u3001\u8865\u96f6;\u6709\u574f\u6761\u76ee\u5c31\u4e0d\u51fa\u82af\u7247\u3002 */
    @Test fun clockChipsRoundTripTheSameTextTheEditorSaves() {
        assertEquals(
            listOf(LocalTime.of(8, 0), LocalTime.of(12, 30), LocalTime.of(20, 0)),
            planClockEntries("12:30\uff0c08:00\u300120:00"),
        )
        assertEquals("08:00, 09:30", normalizedClockText(listOf(LocalTime.of(9, 30), LocalTime.of(8, 0), LocalTime.of(9, 30))))
        assertEquals("00:05", normalizedClockText(listOf(LocalTime.of(0, 5))))
        assertNull(planClockEntries("25:00"))
        assertNull(planClockEntries("08:00, later"))
        assertNull(planClockEntries(""))
    }

    @Test fun preservingTheTimeDoesNotAllowResumingAnOverduePlan() {
        val original = plan().copy(enabled = false)
        val result = runCatching {
            edit(original, original.toPlanDraft().copy(enabled = true), due + 1_000)
        }

        assertTrue(result.exceptionOrNull() is PlanValidationException)
        assertEquals(PlanValidation.TimeNotFuture, (result.exceptionOrNull() as PlanValidationException).reason)
    }

    private fun edit(original: TriggerDefinition, draft: PlanDraft, at: Long = now) =
        editedTrigger(draft, original, "unused", "unused", at)
}
