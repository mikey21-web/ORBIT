package com.orbit.assistant.proactive

import com.orbit.assistant.R
import com.orbit.assistant.core.proactive.DayDigest
import com.orbit.assistant.core.proactive.DigestLine
import com.orbit.assistant.core.proactive.DigestNote
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.SpanDigest
import com.orbit.assistant.core.proactive.SpanKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u300cOrbit \u77e5\u9053\u4e86\u4ec0\u4e48\u300d\u5206\u7ea7\u9875\u9762\u7684\u7eaf\u903b\u8f91:\u7d22\u5f15\u4e0a\u5217\u54ea\u4e9b,\u67d0\u4e00\u9875\u6307\u7684\u4e1c\u897f\u8fd8\u5728\u4e0d\u5728\u3002 */
class KnowPagesTest {
    private val today = 20_000L
    private val week = DigestPool.weekOf(today)
    private val month = DigestPool.monthOf(today)
    private fun note(id: String, day: Long) = DigestNote(id, "com.chat", day, 1, 2, 1, "\u7fa4", "\u53e5 $id")
    private val line = DigestLine("\u4e00\u53e5", notes = listOf("n1"), apps = listOf("com.chat"))
    private fun data(
        canMake: Boolean = false, notes: List<DigestNote> = emptyList(), days: List<DayDigest> = emptyList(),
        weeks: List<SpanDigest> = emptyList(), months: List<SpanDigest> = emptyList(),
    ) = KnowData(today, canMake, notes, days, weeks, months)

    // \u6bcf\u5929:\u6709\u5f53\u65e5\u5f52\u7eb3\u7684\u3001\u53ea\u6709\u5206\u6bb5\u5f52\u7eb3\u7684(\u5f52\u7eb3\u8fd8\u6ca1\u505a\u51fa\u6765\u6216\u88ab\u5220\u4e86)\u90fd\u5217;\u80fd\u505a\u65f6\u4eca\u5929\u603b\u6709\u4e00\u884c;\u65b0\u7684\u5728\u524d,\u4e0d\u91cd\u590d
    @Test fun theIndexListsDaysWithADigestOrNotesAndTodayWhenItCanBeMade() {
        assertTrue(data().dayKeys().isEmpty())
        assertEquals(listOf(today), data(canMake = true).dayKeys())
        val d = data(
            notes = listOf(note("a", today - 3), note("b", today - 1), note("c", today - 1)),
            days = listOf(DayDigest(today - 1, 1, listOf(line)), DayDigest(today - 9, 1, emptyList())),
        )
        assertEquals(listOf(today - 1, today - 3, today - 9), d.dayKeys())
        assertEquals(listOf(today, today - 1), data(canMake = true, days = listOf(DayDigest(today - 1, 1, listOf(line)))).dayKeys())
    }

    // \u6bcf\u5468\u3001\u6bcf\u6708:\u5b58\u7740\u7684;\u80fd\u505a\u65f6\u672c\u5468\u3001\u672c\u6708\u5404\u6709\u4e00\u884c
    @Test fun theIndexListsStoredSpansAndTheCurrentOnesWhenTheyCanBeMade() {
        val old = SpanDigest(week - 14, 1, listOf(line))
        assertEquals(listOf(week - 14), data(weeks = listOf(old)).spanKeys(SpanKind.Week))
        assertEquals(listOf(week, week - 14), data(canMake = true, weeks = listOf(old)).spanKeys(SpanKind.Week))
        assertEquals(listOf(month), data(canMake = true).spanKeys(SpanKind.Month))
        assertTrue(data().spanKeys(SpanKind.Month).isEmpty())
    }

    // \u4e00\u9875\u6307\u7684\u4e1c\u897f\u4e0d\u5728\u4e86\u5c31\u4e0d\u7b97\u6570(\u9875\u9762\u9000\u56de\u4e0a\u4e00\u7ea7):\u6309\u54ea\u4e00\u5929\u3001\u54ea\u4e00\u53e5\u8ba4,\u4e0d\u6309\u4f4d\u7f6e
    @Test fun aPageIsValidOnlyWhileWhatItPointsAtIsStillThere() {
        val other = DigestLine("\u53e6\u4e00\u53e5", notes = listOf("n2"), apps = listOf("com.chat"))
        val d = data(
            notes = listOf(note("n1", today - 1)), days = listOf(DayDigest(today - 1, 1, listOf(line))),
            weeks = listOf(SpanDigest(week, 1, listOf(line))),
        )
        for (always in listOf(KnowPage.Topics, KnowPage.Contacts, KnowPage.Clear)) assertTrue(data().valid(always))
        assertTrue(d.valid(KnowPage.Day(today - 1)))
        assertFalse(d.valid(KnowPage.Day(today - 2)))
        assertFalse("\u4eca\u5929\u8fd8\u6ca1\u6709\u4e1c\u897f\u3001\u4e5f\u505a\u4e0d\u4e86", d.valid(KnowPage.Day(today)))
        assertTrue(data(canMake = true).valid(KnowPage.Day(today)))
        assertTrue(d.valid(KnowPage.DayLine(today - 1, line)))
        // \u90a3\u4e00\u53e5\u88ab\u53bb\u6389\u3001\u6362\u6210\u4e86\u522b\u7684\u4e00\u53e5:\u539f\u6765\u90a3\u4e00\u9875\u4e0d\u518d\u7b97\u6570,\u4e0d\u4f1a\u843d\u5230\u73b0\u5728\u6392\u5728\u90a3\u4e2a\u4f4d\u7f6e\u4e0a\u7684\u53e6\u4e00\u53e5\u5934\u4e0a
        val replaced = data(days = listOf(DayDigest(today - 1, 2, listOf(other))))
        assertFalse(replaced.valid(KnowPage.DayLine(today - 1, line)))
        assertTrue(replaced.valid(KnowPage.DayLine(today - 1, other)))
        assertTrue(d.valid(KnowPage.Span(SpanKind.Week, week)))
        assertFalse(d.valid(KnowPage.Span(SpanKind.Month, month)))
        assertTrue(d.valid(KnowPage.SpanLine(SpanKind.Week, week, line)))
        assertFalse(d.valid(KnowPage.SpanLine(SpanKind.Week, week, other)))
        assertFalse(d.valid(KnowPage.SpanLine(SpanKind.Month, month, line)))
        assertTrue(d.valid(KnowPage.Note("n1")))
        assertFalse(d.valid(KnowPage.Note("n9")))
    }

    // \u8bf4\u300c\u4f1a\u81ea\u52a8\u5f52\u7eb3\u300d\u300c\u70b9\u4e0b\u9762\u8fd9\u4e00\u884c\u300d\u7684\u90a3\u51e0\u53e5,\u53ea\u5728\u73b0\u5728\u771f\u80fd\u505a\u7684\u65f6\u5019\u624d\u7528;\u505a\u4e0d\u4e86\u65f6\u53ea\u8bf4\u300c\u8fd8\u6ca1\u6709\u300d
    @Test fun theNoteOverADaysDigestOnlyPromisesWhatCanHappen() {
        val full = DayDigest(today, 1, listOf(line))
        val empty = DayDigest(today, 1, emptyList())
        for (canMake in listOf(true, false)) for (isToday in listOf(true, false)) {
            assertEquals(null, dayNote(full, removed = false, isToday = isToday, canMake = canMake))
            assertEquals(R.string.proactive_learn_day_nothing, dayNote(empty, false, isToday, canMake))
        }
        assertEquals(R.string.proactive_learn_day_none, dayNote(null, removed = false, isToday = true, canMake = true))
        assertEquals(R.string.proactive_know_day_pending, dayNote(null, removed = false, isToday = false, canMake = true))
        assertEquals(R.string.proactive_learn_empty, dayNote(null, removed = false, isToday = true, canMake = false))
        assertEquals(R.string.proactive_learn_empty, dayNote(null, removed = false, isToday = false, canMake = false))
        // \u5220\u6389\u4e86\u7684:\u53ea\u6709\u4eca\u5929\u3001\u800c\u4e14\u80fd\u505a\u7684\u65f6\u5019\u624d\u8bf4\u300c\u60f3\u8981\u7684\u8bdd\u70b9\u4e0b\u9762\u8fd9\u4e00\u884c\u300d
        assertEquals(R.string.proactive_learn_span_removed, dayNote(null, removed = true, isToday = true, canMake = true))
        assertEquals(R.string.proactive_know_removed, dayNote(null, removed = true, isToday = true, canMake = false))
        assertEquals(R.string.proactive_know_removed, dayNote(null, removed = true, isToday = false, canMake = true))
    }

    @Test fun theNoteOverASpansDigestOnlyPromisesWhatCanHappen() {
        assertEquals(null, spanNote(SpanDigest(week, 1, listOf(line)), false, SpanKind.Week, true))
        assertEquals(R.string.proactive_learn_span_nothing, spanNote(SpanDigest(week, 1, emptyList()), false, SpanKind.Week, false))
        assertEquals(R.string.proactive_learn_week_none, spanNote(null, false, SpanKind.Week, canMake = true))
        assertEquals(R.string.proactive_learn_month_none, spanNote(null, false, SpanKind.Month, canMake = true))
        assertEquals(R.string.proactive_learn_empty, spanNote(null, false, SpanKind.Week, canMake = false))
        assertEquals(R.string.proactive_learn_span_removed, spanNote(null, true, SpanKind.Month, canMake = true))
        assertEquals(R.string.proactive_know_removed, spanNote(null, true, SpanKind.Month, canMake = false))
    }
}
