package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.DayDigest
import com.orbit.assistant.core.proactive.DigestLine
import com.orbit.assistant.core.proactive.DigestNote
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.NoteSignal
import com.orbit.assistant.core.proactive.NoticeEntry
import com.orbit.assistant.core.proactive.SpanKind
import com.orbit.assistant.core.proactive.ObservedContact
import com.orbit.assistant.core.proactive.ObservedTopic
import com.orbit.assistant.core.proactive.SpanDigest
import com.orbit.assistant.core.proactive.TopicKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u300c\u6e05\u7a7a\u6765\u81ea\u5b83\u7684\u300d\u5217\u54ea\u4e9b App:\u53ea\u5728\u5f52\u7eb3\u91cc\u51fa\u73b0\u8fc7\u7684 App \u4e5f\u8981\u5217\u51fa\u6765(\u53ea\u770b\u8bdd\u9898\u548c\u8054\u7cfb\u4eba\u7684\u8bdd,\u90a3\u6837\u7684 App \u6ca1\u6709\u5165\u53e3)\u3002 */
class ClearableAppsTest {
    @Test fun appsThatOnlyAppearInDigestsAreListedToo() {
        val topic = ObservedTopic("k1", TopicKind.Interest, "\u5f92\u6b65", 1L, 1L).copy(evidence = mapOf("com.topic" to listOf(20_000L)))
        val contact = ObservedContact("c1", "com.contact", "\u5f20\u4e09", 1L, 1L)
        val note = DigestNote("d1", "com.note", 20_000L, 1L, 1L, 1, text = "\u4e00\u53e5", madeAtMs = 1L)
        val day = DayDigest(20_000, 1L, listOf(DigestLine("\u5f53\u65e5\u7684\u4e00\u53e5", apps = listOf("com.day", "com.note"))))
        val week = SpanDigest(19_999, 1L, listOf(DigestLine("\u8fd9\u4e00\u5468\u7684\u4e00\u53e5", apps = listOf("com.week"))))
        val month = SpanDigest(19_980, 1L, listOf(DigestLine("\u8fd9\u4e2a\u6708\u7684\u4e00\u53e5", apps = listOf("com.month"))))
        assertEquals(
            setOf("com.topic", "com.contact", "com.note", "com.day", "com.week", "com.month"),
            clearableApps(listOf(topic), listOf(contact), listOf(note), listOf(day), listOf(week, month)),
        )
        assertEquals(setOf("com.day", "com.note"), clearableApps(emptyList(), emptyList(), emptyList(), listOf(day), emptyList()))
        assertEquals(emptySet<String>(), clearableApps(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
        // \u53ea\u7559\u7740\u901a\u77e5\u539f\u6587\u3001\u8fd8\u6ca1\u5f52\u7eb3\u51fa\u4efb\u4f55\u4e1c\u897f\u7684 App \u4e5f\u5217\u51fa\u6765
        assertEquals(setOf("com.day", "com.note", "com.raw"), clearableApps(emptyList(), emptyList(), emptyList(), listOf(day), emptyList(), setOf("com.raw", "com.note")))
    }

    // \u4e00\u4e2a App \u53ea\u5269\u5728\u67d0\u4e00\u4efd\u5f52\u7eb3\u7684\u6982\u8ff0\u91cc(\u5b58\u4e0b\u7684\u53e5\u5b50\u6ca1\u5f15\u8fc7\u5b83,\u5b83\u7684\u5206\u6bb5\u5f52\u7eb3\u3001\u90a3\u4e00\u5929\u7684\u5f52\u7eb3\u90fd\u5230\u671f\u4e86):\u7167\u6837\u5217\u51fa\u6765\u3002
    // \u6e05\u6389\u5b83\u4e4b\u540e\u90a3\u4efd\u6982\u8ff0\u6e05\u7a7a,\u548c\u5b83\u65e0\u5173\u7684\u53e5\u5b50\u7559\u7740,\u5217\u8868\u91cc\u4e5f\u4e0d\u518d\u6709\u5b83\u3002\u65e5\u3001\u5468\u3001\u6708\u5404\u8d70\u4e00\u904d\u771f\u7684\u6c60\u5b50
    @Test fun appsThatOnlySurviveInAnOverviewAreListedAndCanBeCleared() {
        val utc = java.time.ZoneOffset.UTC
        val day = 20_000L
        val at = day * LearnTuning.DAY_MS + 9 * 3_600_000L
        var n = 0
        fun pool() = DigestPool(newId = { "n${++n}" }).also { p ->
            p.add("com.a", listOf(NoticeEntry("com.a", at, "A \u7684\u4f1a\u8bdd", text = "x")), listOf(NoteSignal(listOf(0), "A \u7684\u4e8b")), utc, nowMs = at)
            p.add("com.b", listOf(NoticeEntry("com.b", at + 60_000, "B \u7684\u4f1a\u8bdd", text = "y")), listOf(NoteSignal(listOf(0), "B \u7684\u4e8b")), utc, nowMs = at + 60_000)
        }
        fun listed(p: DigestPool) = clearableApps(emptyList(), emptyList(), p.all(), p.days(), p.spans(SpanKind.Week) + p.spans(SpanKind.Month))
        fun both(p: DigestPool) = p.dayInput(day).let { input -> input.indices.map { NoteSignal(listOf(it), input[it].text) } }

        // \u5f53\u65e5\u5f52\u7eb3:\u5b58\u4e0b\u7684\u53e5\u5b50\u53ea\u5f15\u4e86 B,\u6982\u8ff0\u662f\u7167\u7740 A\u3001B \u5199\u7684;\u5206\u6bb5\u5f52\u7eb3\u5230\u671f
        pool().let { p ->
            val input = p.dayInput(day)
            p.setDay(day, input, listOf(NoteSignal(listOf(input.indexOfFirst { it.packageName == "com.b" }), "\u53ea\u5199\u4e86 B \u7684")), at, partial = false, brief = "A \u548c B \u7684\u4e8b")
            assertTrue(p.expire(day + LearnTuning.NOTES_KEEP_DAYS + 2))
            assertTrue(p.all().isEmpty())
            assertEquals(setOf("com.b", "com.a"), listed(p))
            assertTrue(p.removePackages { it != "com.a" })
            assertEquals("", p.days().single().brief)
            assertEquals(listOf("\u53ea\u5199\u4e86 B \u7684"), p.days().single().lines.map { it.text })
            assertEquals(setOf("com.b"), listed(p))
        }
        // \u5468\u5f52\u7eb3:\u90a3\u4e00\u5929\u7684\u5f52\u7eb3\u4e5f\u5230\u671f\u4e86,A \u53ea\u5269\u5728\u5468\u5f52\u7eb3\u7684\u6982\u8ff0\u91cc
        pool().let { p ->
            p.setDay(day, p.dayInput(day), both(p), at, partial = false)
            val week = DigestPool.weekOf(day)
            val input = p.spanInput(SpanKind.Week, week, true)
            p.setSpan(SpanKind.Week, week, input, listOf(NoteSignal(listOf(input.indexOfFirst { it.line.apps == listOf("com.b") }), "\u8fd9\u4e00\u5468\u53ea\u5199\u4e86 B \u7684")),
                at + LearnTuning.DAY_MS, partial = false, brief = "\u8fd9\u4e00\u5468 A \u548c B \u7684\u4e8b")
            assertTrue(p.expire(day + 40))
            assertTrue(p.all().isEmpty() && p.days().isEmpty())
            assertEquals(setOf("com.b", "com.a"), listed(p))
            assertTrue(p.removePackages { it != "com.a" })
            assertEquals("", p.spans(SpanKind.Week).single().brief)
            assertEquals(listOf("\u8fd9\u4e00\u5468\u53ea\u5199\u4e86 B \u7684"), p.spans(SpanKind.Week).single().lines.map { it.text })
            assertEquals(setOf("com.b"), listed(p))
        }
        // \u6708\u5f52\u7eb3:\u5468\u5f52\u7eb3\u4e5f\u5230\u671f\u4e86,A \u53ea\u5269\u5728\u6708\u5f52\u7eb3\u7684\u6982\u8ff0\u91cc
        pool().let { p ->
            p.setDay(day, p.dayInput(day), both(p), at, partial = false)
            val week = DigestPool.weekOf(day)
            val days = p.spanInput(SpanKind.Week, week, true)
            p.setSpan(SpanKind.Week, week, days, days.indices.map { NoteSignal(listOf(it), days[it].line.text) }, at + LearnTuning.DAY_MS, partial = false)
            val month = DigestPool.monthOfWeek(week)
            val input = p.spanInput(SpanKind.Month, month, true)
            p.setSpan(SpanKind.Month, month, input, listOf(NoteSignal(listOf(input.indexOfFirst { it.line.apps == listOf("com.b") }), "\u8fd9\u4e2a\u6708\u53ea\u5199\u4e86 B \u7684")),
                at + 2 * LearnTuning.DAY_MS, partial = false, brief = "\u8fd9\u4e2a\u6708 A \u548c B \u7684\u4e8b")
            assertTrue(p.expire(day + 260))
            assertTrue(p.all().isEmpty() && p.days().isEmpty() && p.spans(SpanKind.Week).isEmpty())
            assertEquals(setOf("com.b", "com.a"), listed(p))
            assertTrue(p.removePackages { it != "com.a" })
            assertEquals("", p.spans(SpanKind.Month).single().brief)
            assertEquals(listOf("\u8fd9\u4e2a\u6708\u53ea\u5199\u4e86 B \u7684"), p.spans(SpanKind.Month).single().lines.map { it.text })
            assertEquals(setOf("com.b"), listed(p))
        }
    }

    // \u6982\u8ff0\u5df2\u7ecf\u6e05\u6389\u3001\u53ea\u5269\u65e7\u7684\u6765\u6e90\u8bb0\u5f55:\u4e0d\u80fd\u51ed\u5b83\u628a App \u5217\u51fa\u6765(\u5df2\u7ecf\u6ca1\u4e1c\u897f\u53ef\u6e05\u4e86)
    @Test fun aClearedOverviewsLeftoverSourcesAreNotListed() {
        val lines = listOf(DigestLine("\u53ea\u5199\u4e86 B \u7684", apps = listOf("com.b")))
        val day = DayDigest(20_000, 1L, lines, brief = "", briefApps = listOf("com.a", "com.b"))
        val span = SpanDigest(19_996, 1L, lines, brief = "", briefApps = listOf("com.a", "com.b"))
        assertEquals(setOf("com.b"), clearableApps(emptyList(), emptyList(), emptyList(), listOf(day), listOf(span)))
        // \u6982\u8ff0\u8fd8\u5728\u65f6\u624d\u7b97
        assertEquals(setOf("com.b", "com.a"), clearableApps(emptyList(), emptyList(), emptyList(), listOf(day.copy(brief = "A \u548c B")), emptyList()))
        assertEquals(setOf("com.b", "com.a"), clearableApps(emptyList(), emptyList(), emptyList(), emptyList(), listOf(span.copy(brief = "A \u548c B"))))
    }

    // \u300c\u5f52\u7eb3\u5230\u73b0\u5728\u300d\u505a\u4e0d\u4e86\u7684\u51e0\u79cd\u60c5\u51b5\u90fd\u6709\u4e00\u53e5\u8bdd\u53ef\u8bf4;\u505a\u5f97\u4e86\u65f6\u6ca1\u6709
    @Test fun manualDigestSaysWhyItCannotRun() {
        assertEquals(null, makeBlocked(budgetOut = false, status = LearnStatus.Idle))
        assertEquals(null, makeBlocked(budgetOut = false, status = LearnStatus.Waiting))
        assertEquals(com.orbit.assistant.R.string.proactive_learn_state_budget, makeBlocked(budgetOut = true, status = LearnStatus.Idle))
        // \u8d26\u672c\u4e0a\u8fd8\u6709\u3001\u4f46\u8bf7\u6c42\u65f6\u88ab\u62d2\u8fc7(\u6267\u884c\u5668\u8bb0\u7740\u4eca\u5929\u4e0d\u518d\u53d1)
        assertEquals(com.orbit.assistant.R.string.proactive_learn_state_budget, makeBlocked(budgetOut = false, status = LearnStatus.BudgetUsedUp))
        assertEquals(com.orbit.assistant.R.string.proactive_status_access, makeBlocked(budgetOut = false, status = LearnStatus.Suspended))
        assertEquals(com.orbit.assistant.R.string.proactive_status_access, makeBlocked(budgetOut = true, status = LearnStatus.Suspended))
    }
}
