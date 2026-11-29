package com.orbit.assistant.core.proactive

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5468\u5f52\u7eb3(\u7b2c 3 \u7ea7)\u3001\u6708\u5f52\u7eb3(\u7b2c 4 \u7ea7)\u5728 [DigestPool] \u91cc\u7684\u90a3\u90e8\u5206:\u8be5\u505a\u54ea\u4e00\u4efd\u3001\u8f93\u5165\u3001\u8bb0\u4e0b\u3001\u5220\u9664\u5f80\u4e0a\u4f20\u3001\u7559\u591a\u4e45\u3002 */
class DigestSpanTest {
    private val utc = ZoneOffset.UTC
    private val dayMs = LearnTuning.DAY_MS
    private var n = 0
    private fun pool(data: DigestData = DigestData()) = DigestPool(data) { "d${++n}" }
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    // 2024-09-30 \u662f\u5468\u4e00;\u8fd9\u4e00\u5468\u5230 10-06(\u5468\u65e5),\u7b97\u5341\u6708\u7684
    private val mon = day(2024, 9, 30)
    private val nextMon = mon + 7
    private val oct = day(2024, 10, 1)
    private val nov = day(2024, 11, 1)

    private val noWait = { _: Long, _: Boolean -> false }
    private val waitIfOwed = { _: Long, owed: Boolean -> owed }
    private val noSkip = { _: Long -> false }

    /** \u7ed9 [day] \u8fd9\u4e00\u5929\u8bb0\u4e0b\u51e0\u53e5\u5206\u6bb5\u5f52\u7eb3(\u4e00\u53e5\u4e00\u6bb5\u901a\u77e5),\u4e0d\u505a\u5f53\u65e5\u5f52\u7eb3\u3002\u8fd4\u56de\u8fd9\u51e0\u53e5\u3002 */
    private fun notes(p: DigestPool, day: Long, vararg texts: String, pkg: String = "com.chat", madeAt: Long = day * dayMs + 20 * 3_600_000L): List<DigestNote> {
        val before = p.all().map { it.id }.toSet()
        val entries = texts.indices.map { NoticeEntry(pkg, day * dayMs + 9 * 3_600_000L + it, "\u7fa4", "\u7532", "x", keyId = "k", sig = it) }
        p.add(pkg, entries, texts.mapIndexed { i, t -> NoteSignal(listOf(i), "\u53e5:$t") }, utc, nowMs = madeAt)
        return p.all().filter { it.id !in before }
    }

    /** \u7ed9 [day] \u8fd9\u4e00\u5929\u8bb0\u4e0b\u5206\u6bb5\u5f52\u7eb3,\u5e76\u505a\u4e00\u4efd\u5f53\u65e5\u5f52\u7eb3:\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3\u4e00\u53e5(\u6587\u5b57\u5c31\u662f [texts])\u3002 */
    private fun dayWith(p: DigestPool, day: Long, vararg texts: String, pkg: String = "com.chat", partial: Boolean = false, madeAt: Long = day * dayMs + 23 * 3_600_000L): List<DigestNote> {
        val added = notes(p, day, *texts, pkg = pkg, madeAt = madeAt - 1)
        val input = p.dayInput(day)
        p.setDay(day, input, input.indices.map { NoteSignal(listOf(it), input[it].text.removePrefix("\u53e5:")) }, madeAt, partial)
        return added
    }

    private fun week(p: DigestPool, start: Long, at: Long, partial: Boolean = false, pick: (List<SpanInput>) -> List<NoteSignal> = { all -> all.indices.map { NoteSignal(listOf(it), "\u5468:" + all[it].line.text) } }) {
        val input = p.spanInput(SpanKind.Week, start, withPartial = partial)
        p.setSpan(SpanKind.Week, start, input, pick(input), at, partial)
    }

    @Test fun weeksRunMondayToSundayAndBelongToTheMonthTheyEndIn() {
        assertEquals(mon, DigestPool.weekOf(mon))
        assertEquals(mon, DigestPool.weekOf(mon + 6))
        assertEquals(nextMon, DigestPool.weekOf(mon + 7))
        assertEquals(mon - 7, DigestPool.weekOf(mon - 1))
        // 1970-01-01 \u662f\u5468\u56db:\u5b83\u90a3\u4e00\u5468\u7684\u5468\u4e00\u5728\u7eaa\u5143\u4e4b\u524d
        assertEquals(-3L, DigestPool.weekOf(0))
        assertEquals(oct, DigestPool.monthOf(day(2024, 10, 31)))
        assertEquals(nov, DigestPool.monthOf(nov))
        // 9-30 \u5f00\u59cb\u7684\u4e00\u5468\u5728 10-06 \u7ed3\u675f:\u7b97\u5341\u6708\u7684;10-28 \u5f00\u59cb\u7684\u4e00\u5468\u5728 11-03 \u7ed3\u675f:\u7b97\u5341\u4e00\u6708\u7684
        assertEquals(oct, DigestPool.monthOfWeek(mon))
        assertEquals(nov, DigestPool.monthOfWeek(day(2024, 10, 28)))
    }

    // \u8be5\u505a\u54ea\u4e00\u5468:\u5df2\u7ecf\u8fc7\u5b8c\u3001\u6709\u5b8c\u6574\u7684\u5f53\u65e5\u5f52\u7eb3\u3001\u8fd8\u6ca1\u6709\u5b8c\u6574\u5468\u5f52\u7eb3\u7684\u6700\u65e9\u4e00\u5468;\u91cc\u9762\u8fd8\u6b20\u7740\u5f53\u65e5\u5f52\u7eb3\u7684\u65e5\u5b50\u5148\u7b49\u5b83
    @Test fun dueWeekIsTheEarliestFinishedWeekWhoseDaysAreDone() {
        val p = pool()
        dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
        dayWith(p, mon + 2, "\u5468\u4e09\u7684\u4e8b")
        dayWith(p, nextMon, "\u4e0b\u5468\u4e00\u7684\u4e8b")
        // \u8fd9\u4e00\u5468\u8fd8\u6ca1\u8fc7\u5b8c
        assertNull(p.dueWeek(mon + 6, waitIfOwed, noSkip))
        assertEquals(mon, p.dueWeek(nextMon, waitIfOwed, noSkip))
        // \u5468\u4e94\u6709\u53e5\u5b50\u8fd8\u6ca1\u505a\u5f53\u65e5\u5f52\u7eb3:\u5148\u7b49;\u8bf4\u4e86\u4e0d\u7b49(\u8bd5\u4e86\u51e0\u6b21\u90fd\u4e0d\u6210)\u5c31\u505a
        notes(p, mon + 4, "\u5468\u4e94\u7684\u4e8b")
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        assertEquals(mon, p.dueWeek(nextMon, noWait, noSkip))
        // \u8c03\u7528\u65b9\u81ea\u5df1\u4e5f\u53ef\u4ee5\u53eb\u5b83\u7b49(\u90a3\u5929\u8fd8\u6709\u901a\u77e5\u6ca1\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3)
        assertNull(p.dueWeek(nextMon, { d, _ -> d == mon + 5 }, noSkip))
        assertNull(p.dueWeek(nextMon, noWait) { it == mon })
        // \u505a\u5b8c\u4e4b\u540e\u8f6e\u5230\u4e0b\u4e00\u5468(\u5b83\u8fc7\u5b8c\u4e86\u7684\u8bdd)
        week(p, mon, at = nextMon * dayMs)
        assertNull(p.dueWeek(nextMon + 6, noWait, noSkip))
        assertEquals(nextMon, p.dueWeek(nextMon + 7, noWait, noSkip))
    }

    // \u5468\u5f52\u7eb3\u505a\u5b8c\u4e4b\u540e,\u5b83\u91cc\u9762\u67d0\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u53c8\u91cd\u505a\u8fc7(\u8865\u6536\u5230\u4e86\u901a\u77e5):\u8fd9\u4e00\u5468\u8ddf\u7740\u91cd\u505a\u4e00\u6b21,\u800c\u4e14\u53ea\u4e00\u6b21
    @Test fun aWeekIsRedoneWhenOneOfItsDaysIsRedoneLater() {
        val p = pool()
        dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
        week(p, mon, at = nextMon * dayMs)
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        p.setDay(mon, p.dayInput(mon), listOf(NoteSignal(listOf(0), "\u91cd\u505a\u7684\u5468\u4e00")), nextMon * dayMs + 5, partial = false)
        assertEquals(mon, p.dueWeek(nextMon, waitIfOwed, noSkip))
        week(p, mon, at = nextMon * dayMs + 9)
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        assertEquals(listOf("\u5468:\u91cd\u505a\u7684\u5468\u4e00"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
        // \u505a\u7684\u65f6\u95f4\u4e0d\u65e9\u4e8e\u4e0b\u4e00\u7ea7:\u54ea\u6015\u65f6\u949f\u5f80\u56de\u62e8\u4e86,\u4e5f\u4e0d\u4f1a\u4e00\u76f4\u91cd\u505a
        p.setDay(mon, p.dayInput(mon), emptyList(), nextMon * dayMs + 100, partial = false)
        week(p, mon, at = 5)
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        assertEquals(nextMon * dayMs + 100, p.span(SpanKind.Week, mon)!!.madeAtMs)
    }

    // \u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u90a3\u4efd:\u81ea\u52a8\u505a\u7684\u4e0d\u62ff\u534a\u622a\u7684\u5f53\u65e5\u5f52\u7eb3\u5f53\u8f93\u5165;\u4e00\u5468\u8fc7\u5b8c,\u5230\u73b0\u5728\u4e3a\u6b62\u7684\u5468\u5f52\u7eb3\u8981\u91cd\u505a\u6210\u5b8c\u6574\u7684
    @Test fun partialsAreOnlyForTheUserAndAreRedoneOnceThePeriodEnds() {
        val p = pool()
        dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
        dayWith(p, mon + 1, "\u5468\u4e8c\u5230\u73b0\u5728\u7684", partial = true)
        assertEquals(listOf("\u5468\u4e00\u7684\u4e8b"), p.spanInput(SpanKind.Week, mon, withPartial = false).map { it.line.text })
        assertEquals(listOf(mon to "\u5468\u4e00\u7684\u4e8b", mon + 1 to "\u5468\u4e8c\u5230\u73b0\u5728\u7684"), p.spanInput(SpanKind.Week, mon, withPartial = true).map { it.from to it.line.text })
        week(p, mon, at = (mon + 1) * dayMs + 1, partial = true)
        assertTrue(p.span(SpanKind.Week, mon)!!.partial)
        assertEquals(2, p.span(SpanKind.Week, mon)!!.inputCount)
        // \u5468\u4e8c\u8fc7\u5b8c\u4e4b\u524d,\u8fd9\u4e00\u5468\u8fd8\u6b20\u7740\u5f53\u65e5\u5f52\u7eb3
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        p.setDay(mon + 1, p.dayInput(mon + 1), listOf(NoteSignal(listOf(0), "\u5468\u4e8c\u5b8c\u6574\u7684")), (mon + 2) * dayMs, partial = false)
        assertEquals(mon, p.dueWeek(nextMon, waitIfOwed, noSkip))
        // \u53ea\u6709\u534a\u622a\u7684\u5f53\u65e5\u5f52\u7eb3\u7684\u4e00\u5468:\u6ca1\u6709\u53ef\u4ee5\u81ea\u52a8\u505a\u7684
        val q = pool()
        dayWith(q, mon, "\u5230\u73b0\u5728\u7684", partial = true)
        assertNull(q.dueWeek(nextMon, noWait, noSkip))
    }

    // \u8f93\u5165\u592a\u957f:\u5404\u5929\u8f6e\u6d41\u53d6,\u6bcf\u5929\u7559\u4f4f\u6392\u5728\u524d\u9762\u7684\u53e5\u5b50,\u800c\u4e0d\u662f\u53ea\u5269\u6700\u524d\u9762\u51e0\u5929
    @Test fun longInputKeepsTheFirstLinesOfEveryDay() {
        val p = pool()
        val long = "\u957f".repeat(280)
        for (d in 0 until 7) dayWith(p, mon + d, *(0 until 15).map { "$d-$it$long" }.toTypedArray())
        val input = p.spanInput(SpanKind.Week, mon, withPartial = false)
        assertTrue(input.sumOf { it.line.text.length } <= LearnTuning.SPAN_INPUT_CHARS)
        val perDay = input.groupBy { it.from }.mapValues { it.value.size }
        assertEquals((0 until 7).map { mon + it }.toSet(), perDay.keys)
        assertTrue(perDay.toString(), perDay.values.max() - perDay.values.min() <= 1)
        // \u6bcf\u5929\u7559\u4e0b\u7684\u662f\u6392\u5728\u524d\u9762\u7684,\u6309\u5929\u3001\u6309\u539f\u6765\u7684\u6b21\u5e8f\u6392
        assertEquals(input.map { it.from }, input.map { it.from }.sorted())
        assertTrue(input.filter { it.from == mon }.mapIndexed { i, l -> l.line.text.startsWith("0-$i") }.all { it })
        // \u4e0d\u957f\u7684\u65f6\u5019\u5168\u653e
        val q = pool()
        dayWith(q, mon, "a", "b", "c")
        assertEquals(3, q.spanInput(SpanKind.Week, mon, withPartial = false).size)
    }

    // \u5468\u5f52\u7eb3\u7684\u6bcf\u53e5\u5f80\u4e0b\u8bb0\u5230\u5e95:\u54ea\u51e0\u5929\u3001\u54ea\u4e9b\u5206\u6bb5\u5f52\u7eb3\u3001\u54ea\u4e9b App\u3002\u6307\u4e0d\u4e0a\u4f9d\u636e\u7684\u3001\u4f9d\u636e\u5df2\u7ecf\u4e0d\u5728\u4e86\u7684\u6574\u53e5\u4e0d\u8981
    @Test fun weekLinesKeepTheirGroundsAllTheWayDown() {
        val p = pool()
        val a = dayWith(p, mon, "\u5468\u4e00\u804a\u5929\u7684\u4e8b")
        val b = dayWith(p, mon + 2, "\u5468\u4e09\u90ae\u4ef6\u7684\u4e8b", pkg = "com.mail")
        val input = p.spanInput(SpanKind.Week, mon, withPartial = false)
        p.setSpan(SpanKind.Week, mon, input, listOf(NoteSignal(listOf(0, 1), "\u4e24\u5929\u5408\u8d77\u6765"), NoteSignal(listOf(9), "\u6ca1\u4f9d\u636e"), NoteSignal(listOf(1), " ")), 77, partial = false)
        val w = p.span(SpanKind.Week, mon)!!
        assertEquals(
            listOf(DigestLine("\u4e24\u5929\u5408\u8d77\u6765", notes = (a + b).map { it.id }, apps = listOf("com.chat", "com.mail"), days = listOf(mon, mon + 2))),
            w.lines,
        )
        assertEquals(2, w.inputCount)
        assertEquals(listOf(mon), p.spans(SpanKind.Week).map { it.start })
        assertEquals(p.data(), pool(p.data()).data())
        // \u8bf7\u6c42\u5728\u9014\u65f6\u5468\u4e09\u90a3\u53e5\u88ab\u5220\u4e86(\u5b83\u4f9d\u636e\u7684\u5206\u6bb5\u5f52\u7eb3\u88ab\u7528\u6237\u5220\u6389):\u5408\u4e86\u5b83\u7684\u90a3\u53e5\u6574\u53e5\u4e0d\u8981
        p.delete(b.single().id)
        p.setSpan(SpanKind.Week, mon, input, listOf(NoteSignal(listOf(0, 1), "\u4e24\u5929\u5408\u8d77\u6765"), NoteSignal(listOf(0), "\u53ea\u6709\u5468\u4e00")), 78, partial = false)
        assertEquals(listOf("\u53ea\u6709\u5468\u4e00"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
    }

    /** \u4e24\u5468\u3001\u5404\u6709\u5468\u5f52\u7eb3,\u518d\u5408\u6210\u5341\u6708\u7684\u6708\u5f52\u7eb3(\u6bcf\u53e5\u5468\u5f52\u7eb3\u4e00\u53e5)\u3002 */
    private fun twoWeeksAndAMonth(p: DigestPool): Pair<List<DigestNote>, List<DigestNote>> {
        val first = dayWith(p, mon, "\u7b2c\u4e00\u5468\u804a\u5929\u7684\u4e8b") + dayWith(p, mon + 1, "\u7b2c\u4e00\u5468\u90ae\u4ef6\u7684\u4e8b", pkg = "com.mail")
        val second = dayWith(p, nextMon, "\u7b2c\u4e8c\u5468\u804a\u5929\u7684\u4e8b")
        week(p, mon, at = nextMon * dayMs)
        week(p, nextMon, at = (nextMon + 7) * dayMs)
        val input = p.spanInput(SpanKind.Month, oct, withPartial = false)
        p.setSpan(SpanKind.Month, oct, input, input.indices.map { NoteSignal(listOf(it), "\u6708:" + input[it].line.text) } +
            NoteSignal(input.indices.toList(), "\u6708:\u4e09\u4ef6\u4e8b\u5408\u5728\u4e00\u8d77"), nov * dayMs, partial = false)
        return first to second
    }

    // \u6708\u5f52\u7eb3:\u8f93\u5165\u662f\u7ed3\u675f\u5728\u8fd9\u4e2a\u6708\u7684\u5404\u5468\u7684\u5468\u5f52\u7eb3;\u6bcf\u53e5\u8bb0\u7740\u54ea\u51e0\u5468\u3001\u54ea\u51e0\u5929\u3001\u54ea\u4e9b\u5206\u6bb5\u5f52\u7eb3\u3001\u54ea\u4e9b App
    @Test fun monthLinesAreBuiltFromTheWeeksThatEndInTheMonth() {
        val p = pool()
        val (first, second) = twoWeeksAndAMonth(p)
        val m = p.span(SpanKind.Month, oct)!!
        assertEquals(listOf("\u6708:\u5468:\u7b2c\u4e00\u5468\u804a\u5929\u7684\u4e8b", "\u6708:\u5468:\u7b2c\u4e00\u5468\u90ae\u4ef6\u7684\u4e8b", "\u6708:\u5468:\u7b2c\u4e8c\u5468\u804a\u5929\u7684\u4e8b", "\u6708:\u4e09\u4ef6\u4e8b\u5408\u5728\u4e00\u8d77"), m.lines.map { it.text })
        assertEquals(DigestLine("\u6708:\u5468:\u7b2c\u4e00\u5468\u90ae\u4ef6\u7684\u4e8b", notes = listOf(first[1].id), apps = listOf("com.mail"), days = listOf(mon + 1), weeks = listOf(mon)), m.lines[1])
        val all = m.lines[3]
        assertEquals(listOf(mon, nextMon), all.weeks)
        assertEquals(listOf(mon, mon + 1, nextMon), all.days)
        assertEquals((first + second).map { it.id }, all.notes)
        assertEquals(listOf("com.chat", "com.mail"), all.apps)
        assertEquals(p.data(), pool(p.data()).data())
    }

    // \u8be5\u505a\u54ea\u4e2a\u6708:\u5df2\u7ecf\u8fc7\u5b8c\u3001\u6709\u5b8c\u6574\u7684\u5468\u5f52\u7eb3\u3001\u8fd8\u6ca1\u6709\u5b8c\u6574\u6708\u5f52\u7eb3\u7684\u6700\u65e9\u4e00\u4e2a\u6708;\u5b83\u91cc\u9762\u8fd8\u6b20\u7740\u5468\u5f52\u7eb3\u7684\u5468\u5148\u7b49
    @Test fun dueMonthWaitsForItsWeeks() {
        val p = pool()
        dayWith(p, mon, "\u7b2c\u4e00\u5468\u7684\u4e8b")
        dayWith(p, nextMon, "\u7b2c\u4e8c\u5468\u7684\u4e8b")
        week(p, mon, at = nextMon * dayMs)
        // \u5341\u6708\u8fd8\u6ca1\u8fc7\u5b8c
        assertNull(p.dueMonth(day(2024, 10, 31), waitIfOwed, noSkip))
        // \u7b2c\u4e8c\u5468\u7684\u5468\u5f52\u7eb3\u8fd8\u6ca1\u505a:\u5148\u7b49;\u8bf4\u4e86\u4e0d\u7b49\u5c31\u505a
        assertNull(p.dueMonth(nov, waitIfOwed, noSkip))
        assertEquals(oct, p.dueMonth(nov, noWait, noSkip))
        assertNull(p.dueMonth(nov, noWait) { it == oct })
        week(p, nextMon, at = (nextMon + 7) * dayMs)
        assertEquals(oct, p.dueMonth(nov, waitIfOwed, noSkip))
        // \u8fd9\u4e2a\u6708\u91cc\u6709\u4e00\u5468\u53ea\u6709\u53e5\u5b50\u3001\u8fde\u5f53\u65e5\u5f52\u7eb3\u90fd\u8fd8\u6ca1\u505a:\u4e5f\u7b49(\u505a\u5b8c\u4e4b\u540e\u90a3\u4e00\u5468\u5c31\u8981\u505a\u5468\u5f52\u7eb3\u4e86)
        notes(p, nextMon + 7, "\u7b2c\u4e09\u5468\u7684\u4e8b")
        assertNull(p.dueMonth(nov, waitIfOwed, noSkip))
        assertEquals(oct, p.dueMonth(nov, noWait, noSkip))
        val input = p.spanInput(SpanKind.Month, oct, withPartial = false)
        p.setSpan(SpanKind.Month, oct, input, emptyList(), nov * dayMs, partial = false)
        assertNull(p.dueMonth(nov, noWait, noSkip))
        // \u4e4b\u540e\u67d0\u4e00\u5468\u91cd\u505a\u4e86:\u8fd9\u4e2a\u6708\u8ddf\u7740\u91cd\u505a
        week(p, mon, at = nov * dayMs + 5)
        assertEquals(oct, p.dueMonth(nov, noWait, noSkip))
    }

    // \u5220\u9664\u5f80\u4e0a\u4f20:\u5220\u6389\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3,\u5404\u7ea7\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50\u90fd\u53bb\u6389;\u522b\u7684\u4e0d\u52a8
    @Test fun deletingANoteRemovesEveryLineBuiltOnIt() {
        val p = pool()
        val (first, _) = twoWeeksAndAMonth(p)
        assertTrue(p.delete(first[1].id))
        assertTrue(p.day(mon + 1)!!.lines.isEmpty())
        assertEquals(listOf("\u5468:\u7b2c\u4e00\u5468\u804a\u5929\u7684\u4e8b"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
        assertEquals(listOf("\u6708:\u5468:\u7b2c\u4e00\u5468\u804a\u5929\u7684\u4e8b", "\u6708:\u5468:\u7b2c\u4e8c\u5468\u804a\u5929\u7684\u4e8b"), p.span(SpanKind.Month, oct)!!.lines.map { it.text })
        // \u4e0d\u56e0\u6b64\u91cd\u505a(\u4e0b\u4e00\u7ea7\u6ca1\u6709\u91cd\u505a\u8fc7)
        assertNull(p.dueWeek(nov, waitIfOwed, noSkip))
        assertNull(p.dueMonth(nov + 31, waitIfOwed, noSkip))
    }

    // \u5220\u6389\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3:\u5468\u3001\u6708\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fc7\u8fd9\u4e00\u5929\u7684\u53e5\u5b50\u53bb\u6389;\u5220\u6389\u4e00\u5468\u7684\u5468\u5f52\u7eb3:\u6708\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u53bb\u6389
    @Test fun deletingADayOrAWeekRemovesTheLinesAbove() {
        val p = pool()
        twoWeeksAndAMonth(p)
        assertTrue(p.deleteDay(mon))
        assertEquals(listOf("\u5468:\u7b2c\u4e00\u5468\u90ae\u4ef6\u7684\u4e8b"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
        assertEquals(listOf("\u6708:\u5468:\u7b2c\u4e00\u5468\u90ae\u4ef6\u7684\u4e8b", "\u6708:\u5468:\u7b2c\u4e8c\u5468\u804a\u5929\u7684\u4e8b"), p.span(SpanKind.Month, oct)!!.lines.map { it.text })
        assertTrue(p.deleteSpan(SpanKind.Week, nextMon))
        assertNull(p.span(SpanKind.Week, nextMon))
        assertEquals(listOf("\u6708:\u5468:\u7b2c\u4e00\u5468\u90ae\u4ef6\u7684\u4e8b"), p.span(SpanKind.Month, oct)!!.lines.map { it.text })
        assertFalse(p.deleteSpan(SpanKind.Week, nextMon))
        assertTrue(p.deleteSpan(SpanKind.Month, oct))
        assertTrue(p.spans(SpanKind.Month).isEmpty())
        // \u5220\u6708\u5f52\u7eb3\u4e0d\u52a8\u4e0b\u9762\u7684
        assertEquals(1, p.spans(SpanKind.Week).size)
    }

    // \u6e05\u6389\u67d0\u4e2a App:\u5404\u7ea7\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50\u90fd\u53bb\u6389(\u54ea\u6015\u540c\u65f6\u4f9d\u636e\u4e86\u522b\u7684 App)
    @Test fun purgingAnAppReachesEveryLevel() {
        val p = pool()
        twoWeeksAndAMonth(p)
        assertTrue(p.removePackages { it != "com.mail" })
        assertEquals(listOf("\u5468:\u7b2c\u4e00\u5468\u804a\u5929\u7684\u4e8b"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
        assertEquals(listOf("\u6708:\u5468:\u7b2c\u4e00\u5468\u804a\u5929\u7684\u4e8b", "\u6708:\u5468:\u7b2c\u4e8c\u5468\u804a\u5929\u7684\u4e8b"), p.span(SpanKind.Month, oct)!!.lines.map { it.text })
        assertFalse(p.removePackages { it != "com.mail" })
        assertTrue(p.clear())
        assertTrue(p.spans(SpanKind.Week).isEmpty() && p.spans(SpanKind.Month).isEmpty())
    }

    // \u5230\u671f\u4e0d\u5f80\u4e0a\u4f20:\u4e0b\u9762\u7684\u5230\u671f\u5220\u6389\u4e86,\u4e0a\u9762\u7684\u53e5\u5b50\u7559\u7740(\u53ea\u662f\u4e0d\u518d\u8bb0\u7740\u5df2\u7ecf\u6ca1\u4e86\u7684\u5206\u6bb5\u5f52\u7eb3),\u4e5f\u4e0d\u56e0\u6b64\u91cd\u505a;\u5404\u7ea7\u5404\u6709\u5404\u7684\u671f\u9650
    @Test fun expiryDoesNotTravelUpward() {
        val p = pool()
        twoWeeksAndAMonth(p)
        assertTrue(p.expire(nextMon + LearnTuning.NOTES_KEEP_DAYS + 1))
        assertTrue(p.all().isEmpty())
        assertEquals(4, p.span(SpanKind.Month, oct)!!.lines.size)
        assertTrue((p.days().flatMap { it.lines } + p.spans(SpanKind.Week).flatMap { it.lines } + p.spans(SpanKind.Month).flatMap { it.lines }).all { it.notes.isEmpty() })
        assertTrue(p.expire(nextMon + LearnTuning.DAYS_KEEP + 1))
        assertTrue(p.days().isEmpty())
        assertEquals(2, p.spans(SpanKind.Week).size)
        assertNull(p.dueWeek(nextMon + 100, waitIfOwed, noSkip))
        assertNull(p.dueMonth(nextMon + 100, waitIfOwed, noSkip))
        // \u5468\u5f52\u7eb3\u6309\u5b83\u7ed3\u675f\u7684\u90a3\u5929\u7b97,\u7559 WEEKS_KEEP_DAYS \u5929;\u6708\u5f52\u7eb3\u6309\u90a3\u4e2a\u6708\u7684\u6700\u540e\u4e00\u5929\u7b97,\u7559 MONTHS_KEEP_DAYS \u5929
        assertFalse(p.expire(mon + 6 + LearnTuning.WEEKS_KEEP_DAYS))
        assertTrue(p.expire(mon + 6 + LearnTuning.WEEKS_KEEP_DAYS + 1))
        assertEquals(listOf(nextMon), p.spans(SpanKind.Week).map { it.start })
        assertTrue(p.expire(nextMon + 6 + LearnTuning.WEEKS_KEEP_DAYS + 1))
        assertEquals(4, p.span(SpanKind.Month, oct)!!.lines.size)
        val octEnd = java.time.LocalDate.ofEpochDay(oct).plusMonths(1).toEpochDay() - 1
        assertFalse(p.expire(octEnd + LearnTuning.MONTHS_KEEP_DAYS))
        assertTrue(p.expire(octEnd + LearnTuning.MONTHS_KEEP_DAYS + 1))
        assertTrue(p.spans(SpanKind.Month).isEmpty())
    }

    // \u5f80\u4e0a\u5f52\u7eb3\u4e4b\u524d,\u4eca\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u8981\u4e0d\u8981\u5148(\u91cd)\u505a:\u4eca\u5929\u6709\u53e5\u5b50\u800c\u6ca1\u6709\u5f52\u7eb3,\u6216\u505a\u5b8c\u4e4b\u540e\u53c8\u6765\u4e86\u65b0\u53e5\u5b50
    @Test fun todayIsStaleWhenNotesCameAfterItsDigest() {
        val p = pool()
        assertFalse(p.todayStale(mon))
        notes(p, mon, "\u65e9\u4e0a\u7684\u4e8b", madeAt = 100)
        assertTrue(p.todayStale(mon))
        p.setDay(mon, p.dayInput(mon), listOf(NoteSignal(listOf(0), "\u5230\u73b0\u5728\u7684")), 200, partial = true)
        assertFalse(p.todayStale(mon))
        notes(p, mon, "\u4e0b\u5348\u7684\u4e8b", madeAt = 300)
        assertTrue(p.todayStale(mon))
    }

    // \u65e7\u7248\u672c\u5b58\u4e0b\u6765\u7684(\u6ca1\u6709\u5468\u3001\u6708,\u53e5\u5b50\u4e0a\u6ca1\u6709 days\u3001weeks):\u7167\u6837\u8bfb\u5f97\u51fa\u6765
    @Test fun olderFilesStillDecode() {
        val old = """{"version":1,"notes":[],"days":[{"day":$mon,"madeAtMs":5,"lines":[{"text":"\u65e7\u7684\u4e00\u53e5","notes":["d1"],"apps":["com.chat"]}],"noteCount":1}]}"""
        val data = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(DigestData.serializer(), old)
        val p = pool(data)
        assertEquals(DigestLine("\u65e7\u7684\u4e00\u53e5", listOf("d1"), listOf("com.chat")), p.day(mon)!!.lines.single())
        assertTrue(p.spans(SpanKind.Week).isEmpty())
        assertEquals(mon, p.dueWeek(nextMon, waitIfOwed, noSkip))
    }

    // \u5468\u5f52\u7eb3\u7684\u8bf7\u6c42\u5728\u9014\u65f6,\u5206\u6bb5\u5f52\u7eb3\u5230\u671f\u5220\u6389\u4e86(\u53e5\u5b50\u4e0a\u8bb0\u7684 id \u88ab\u5212\u6389):\u53e5\u5b50\u672c\u8eab\u8fd8\u5728,\u7ed3\u679c\u7167\u5e38\u8bb0\u4e0b,\u4e0d\u80fd\u5f53\u6210\u300c\u4f9d\u636e\u6ca1\u4e86\u300d\u6574\u4efd\u4e22\u6389
    @Test fun notesExpiringDuringARequestDoNotDropTheResult() {
        val p = pool()
        dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
        val input = p.spanInput(SpanKind.Week, mon, withPartial = false)
        assertTrue(p.expire(mon + LearnTuning.NOTES_KEEP_DAYS + 1))
        assertTrue(p.day(mon)!!.lines.single().notes.isEmpty())
        p.setSpan(SpanKind.Week, mon, input, listOf(NoteSignal(listOf(0), "\u5468:\u5468\u4e00\u7684\u4e8b")), 5, partial = false)
        val line = p.span(SpanKind.Week, mon)!!.lines.single()
        assertEquals("\u5468:\u5468\u4e00\u7684\u4e8b", line.text)
        assertTrue(line.notes.isEmpty())
        assertEquals(listOf(mon), line.days)
    }

    // \u6708\u5f52\u7eb3\u5b9e\u9645\u7ba1\u5230\u54ea\u51e0\u5929:\u4ece\u7b97\u8fdb\u5b83\u7684\u7b2c\u4e00\u5468\u7684\u5468\u4e00,\u5230\u7b97\u8fdb\u5b83\u7684\u6700\u540e\u4e00\u5468\u7684\u5468\u65e5
    @Test fun aMonthCoversTheWeeksThatEndInIt() {
        // 2024 \u5e74 10 \u6708:10-01 \u662f\u5468\u4e8c,\u5b83\u90a3\u4e00\u5468\u4ece 9-30 \u5f00\u59cb;10-31 \u662f\u5468\u56db,\u5b83\u90a3\u4e00\u5468\u5728 11-03 \u7ed3\u675f,\u7b97\u5341\u4e00\u6708\u7684,\u6240\u4ee5\u5341\u6708\u7ba1\u5230 10-27
        assertEquals(day(2024, 9, 30)..day(2024, 10, 27), DigestPool.monthCover(oct))
        // 11-30 \u662f\u5468\u516d,\u5b83\u90a3\u4e00\u5468\u5728 12-01 \u7ed3\u675f,\u7b97\u5341\u4e8c\u6708\u7684:\u5341\u4e00\u6708\u7ba1\u5230 11-24
        assertEquals(day(2024, 10, 28)..day(2024, 11, 24), DigestPool.monthCover(nov))
        // \u6708\u5e95\u6b63\u597d\u662f\u5468\u65e5:\u7ba1\u5230\u6708\u5e95;\u4e00\u53f7\u6b63\u597d\u662f\u5468\u4e00:\u4ece\u4e00\u53f7\u8d77
        assertEquals(day(2025, 8, 31), DigestPool.monthCover(day(2025, 8, 1)).last)
        assertEquals(day(2025, 9, 1), DigestPool.monthCover(day(2025, 9, 1)).first)
        // \u6bcf\u4e00\u5929\u90fd\u6b63\u597d\u843d\u5728\u4e00\u4e2a\u6708\u91cc,\u548c monthOfWeek \u7684\u8bf4\u6cd5\u4e00\u81f4
        for (d in day(2024, 1, 1)..day(2026, 12, 31)) {
            val m = DigestPool.monthOfWeek(DigestPool.weekOf(d))
            assertTrue("$d", d in DigestPool.monthCover(m))
        }
    }

    // ---- \u5220\u4e86\u5c31\u4e0d\u518d\u81ea\u52a8\u505a ----

    // \u5220\u6389\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3:\u8bfb\u7684\u4eba\u770b\u4e0d\u5230\u5b83;\u5b83\u8fd8\u6709\u53e5\u5b50\u3001\u4e4b\u540e\u53c8\u8865\u6536\u5230\u65b0\u53e5\u5b50,\u90fd\u4e0d\u518d\u81ea\u52a8\u505a;\u5b58\u4e0b\u6765\u8bfb\u56de\u6765\u8fd8\u662f\u8fd9\u6837
    @Test fun aDeletedDayIsNotMadeAgain() {
        val p = pool()
        dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
        assertTrue(p.deleteDay(mon))
        assertFalse(p.deleteDay(mon))
        assertNull(p.day(mon))
        assertTrue(p.days().isEmpty())
        assertTrue(p.dayRemoved(mon))
        assertEquals(1, p.notes(mon).size)
        assertNull(p.dueDay(mon + 1) { true })
        // \u4e4b\u540e\u53c8\u8865\u6536\u5230\u8fd9\u4e00\u5929\u7684\u901a\u77e5\u3001\u5199\u6210\u4e86\u53e5\u5b50
        notes(p, mon, "\u540e\u6765\u8865\u6536\u5230\u7684", madeAt = (mon + 1) * dayMs + 5)
        assertNull(p.dueDay(mon + 1) { true })
        val back = pool(p.data())
        assertNull(back.dueDay(mon + 1) { true })
        assertTrue(back.dayRemoved(mon) && back.days().isEmpty())
        // \u6ca1\u505a\u8fc7\u7684\u90a3\u4e00\u5929\u6ca1\u6709\u4e1c\u897f\u53ef\u5220
        assertFalse(p.deleteDay(mon + 3))
        // \u7528\u6237\u81ea\u5df1\u518d\u8981\u4e00\u6b21:\u505a\u51fa\u6765,\u8bb0\u53f7\u6ca1\u4e86;\u90a3\u662f\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684,\u8fc7\u5b8c\u4e4b\u540e\u7167\u5e38\u8865\u6210\u5b8c\u6574\u7684
        p.setDay(mon, p.dayInput(mon), listOf(NoteSignal(listOf(0), "\u91cd\u65b0\u8981\u7684")), (mon + 1) * dayMs + 9, partial = true)
        assertFalse(p.dayRemoved(mon))
        assertEquals(listOf("\u91cd\u65b0\u8981\u7684"), p.day(mon)!!.lines.map { it.text })
        assertEquals(mon, p.dueDay(mon + 1) { true })
    }

    // \u5220\u6389\u7684\u90a3\u4e00\u5929\u5bf9\u5468\u5f52\u7eb3\u6765\u8bf4\u5c31\u662f\u4e0d\u5728:\u4e0d\u5f53\u8f93\u5165,\u4e0d\u56e0\u4e3a\u5b83\u91cd\u505a,\u53ea\u5269\u5b83\u7684\u90a3\u4e00\u5468\u4e5f\u4e0d\u4f1a\u88ab\u8bb0\u6210\u300c\u505a\u8fc7\u4e86\u3001\u6ca1\u4e1c\u897f\u300d
    @Test fun aDeletedDayIsInvisibleToItsWeek() {
        val p = pool()
        dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
        dayWith(p, mon + 2, "\u5468\u4e09\u7684\u4e8b")
        week(p, mon, at = nextMon * dayMs)
        assertTrue(p.deleteDay(mon + 2))
        assertEquals(listOf("\u5468:\u5468\u4e00\u7684\u4e8b"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        assertEquals(listOf("\u5468\u4e00\u7684\u4e8b"), p.spanInput(SpanKind.Week, mon, withPartial = true).map { it.line.text })
        // \u8bf7\u6c42\u5728\u9014\u65f6\u90a3\u4e00\u5929\u88ab\u5220\u4e86:\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50\u4e0d\u5199\u56de\u6765
        val q = pool()
        dayWith(q, mon, "\u5468\u4e00\u7684\u4e8b")
        dayWith(q, mon + 2, "\u5468\u4e09\u7684\u4e8b")
        val input = q.spanInput(SpanKind.Week, mon, withPartial = false)
        q.deleteDay(mon + 2)
        q.setSpan(SpanKind.Week, mon, input, listOf(NoteSignal(listOf(0, 1), "\u4e24\u5929\u5408\u7684"), NoteSignal(listOf(0), "\u53ea\u6709\u5468\u4e00")), nextMon * dayMs, partial = false)
        assertEquals(listOf("\u53ea\u6709\u5468\u4e00"), q.span(SpanKind.Week, mon)!!.lines.map { it.text })
        // \u4e00\u5468\u91cc\u552f\u4e00\u7684\u4e00\u5929\u88ab\u5220\u4e86:\u8fd9\u4e00\u5468\u6ca1\u6709\u53ef\u505a\u7684,\u4e5f\u4e0d\u6b20\u7740
        val r = pool()
        dayWith(r, mon, "\u5468\u4e00\u7684\u4e8b")
        r.deleteDay(mon)
        assertNull(r.dueWeek(nextMon, waitIfOwed, noSkip))
        assertTrue(r.spanInput(SpanKind.Week, mon, withPartial = true).isEmpty())
        assertTrue(r.spans(SpanKind.Week).isEmpty())
    }

    // \u5220\u6389\u4e00\u5468\u7684\u5468\u5f52\u7eb3:\u4e0d\u518d\u81ea\u52a8\u505a——\u54ea\u6015\u4e4b\u540e\u5b83\u91cc\u9762\u67d0\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u53c8\u91cd\u505a\u4e86;\u5b58\u4e0b\u6765\u8bfb\u56de\u6765\u8fd8\u662f\u8fd9\u6837;\u7528\u6237\u518d\u8981\u4e00\u6b21\u624d\u56de\u6765
    @Test fun aDeletedWeekIsNotMadeAgain() {
        val p = pool()
        dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
        week(p, mon, at = nextMon * dayMs)
        assertTrue(p.deleteSpan(SpanKind.Week, mon))
        assertFalse(p.deleteSpan(SpanKind.Week, mon))
        assertNull(p.span(SpanKind.Week, mon))
        assertTrue(p.spans(SpanKind.Week).isEmpty())
        assertEquals(setOf(mon), p.removedSpans(SpanKind.Week))
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        // \u4e0b\u4e00\u7ea7\u540e\u6765\u91cd\u505a\u8fc7
        p.setDay(mon, p.dayInput(mon), listOf(NoteSignal(listOf(0), "\u91cd\u505a\u7684\u5468\u4e00")), nextMon * dayMs + 50, partial = false)
        assertNull(p.dueWeek(nextMon, waitIfOwed, noSkip))
        val back = pool(p.data())
        assertNull(back.dueWeek(nextMon, waitIfOwed, noSkip))
        assertEquals(setOf(mon), back.removedSpans(SpanKind.Week))
        // \u6ca1\u505a\u8fc7\u7684\u5468\u5f52\u7eb3\u6ca1\u6709\u4e1c\u897f\u53ef\u5220
        assertFalse(p.deleteSpan(SpanKind.Week, nextMon))
        // \u7528\u6237\u81ea\u5df1\u518d\u8981\u4e00\u6b21
        week(p, mon, at = nextMon * dayMs + 60, partial = true)
        assertTrue(p.removedSpans(SpanKind.Week).isEmpty())
        assertEquals(listOf("\u5468:\u91cd\u505a\u7684\u5468\u4e00"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
    }

    // \u5220\u6389\u7684\u90a3\u4e00\u5468\u5bf9\u6708\u5f52\u7eb3\u6765\u8bf4\u5c31\u662f\u4e0d\u5728:\u6708\u5f52\u7eb3\u4e0d\u7b49\u5b83\u3001\u4e0d\u62ff\u5b83\u5f53\u8f93\u5165\u3001\u4e0d\u56e0\u4e3a\u5b83\u91cd\u505a;\u5220\u6389\u7684\u6708\u5f52\u7eb3\u4e5f\u4e0d\u518d\u81ea\u52a8\u505a
    @Test fun aDeletedWeekIsInvisibleToItsMonthAndADeletedMonthStaysDeleted() {
        val p = pool()
        twoWeeksAndAMonth(p)
        assertTrue(p.deleteSpan(SpanKind.Week, nextMon))
        assertEquals(listOf("\u6708:\u5468:\u7b2c\u4e00\u5468\u804a\u5929\u7684\u4e8b", "\u6708:\u5468:\u7b2c\u4e00\u5468\u90ae\u4ef6\u7684\u4e8b"), p.span(SpanKind.Month, oct)!!.lines.map { it.text })
        assertNull(p.dueMonth(nov, waitIfOwed, noSkip))
        assertEquals(listOf(mon, mon), p.spanInput(SpanKind.Month, oct, withPartial = true).map { it.from })
        // \u6708\u5f52\u7eb3\u8fd8\u6ca1\u505a\u7684\u65f6\u5019:\u5220\u6389\u7684\u90a3\u4e00\u5468\u4e0d\u8ba9\u5b83\u4e00\u76f4\u7b49
        val q = pool()
        dayWith(q, mon, "\u7b2c\u4e00\u5468\u7684\u4e8b")
        dayWith(q, nextMon, "\u7b2c\u4e8c\u5468\u7684\u4e8b")
        week(q, mon, at = nextMon * dayMs)
        week(q, nextMon, at = (nextMon + 7) * dayMs)
        q.deleteSpan(SpanKind.Week, nextMon)
        assertEquals(oct, q.dueMonth(nov, waitIfOwed, noSkip))
        assertEquals(listOf("\u5468:\u7b2c\u4e00\u5468\u7684\u4e8b"), q.spanInput(SpanKind.Month, oct, withPartial = false).map { it.line.text })
        // \u4e00\u4e2a\u6708\u91cc\u552f\u4e00\u7684\u4e00\u5468\u88ab\u5220\u4e86:\u8fd9\u4e2a\u6708\u6ca1\u6709\u53ef\u505a\u7684,\u4e0d\u4f1a\u88ab\u8bb0\u6210\u300c\u505a\u8fc7\u4e86\u3001\u6ca1\u4e1c\u897f\u300d
        val r = pool()
        dayWith(r, mon, "\u7b2c\u4e00\u5468\u7684\u4e8b")
        week(r, mon, at = nextMon * dayMs)
        r.deleteSpan(SpanKind.Week, mon)
        assertNull(r.dueMonth(nov, noWait, noSkip))
        assertTrue(r.spanInput(SpanKind.Month, oct, withPartial = true).isEmpty())
        // \u5220\u6389\u6708\u5f52\u7eb3:\u4e4b\u540e\u67d0\u4e00\u5468\u91cd\u505a\u4e86\u4e5f\u4e0d\u518d\u81ea\u52a8\u505a;\u8bfb\u56de\u6765\u8fd8\u662f\u8fd9\u6837
        assertTrue(p.deleteSpan(SpanKind.Month, oct))
        assertEquals(setOf(oct), p.removedSpans(SpanKind.Month))
        week(p, mon, at = nov * dayMs + 5)
        assertNull(p.dueMonth(nov, noWait, noSkip))
        assertNull(pool(p.data()).dueMonth(nov, noWait, noSkip))
        assertTrue(p.spans(SpanKind.Month).isEmpty())
    }

    // \u4eca\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u88ab\u5220\u4e86:\u8981\u672c\u5468\u3001\u672c\u6708\u5230\u73b0\u5728\u7684,\u4e0d\u987a\u5e26\u628a\u5b83\u505a\u56de\u6765;\u8bb0\u53f7\u548c\u90a3\u4e00\u7ea7\u7559\u5f97\u4e00\u6837\u4e45,\u6e05\u7a7a\u5168\u90e8\u65f6\u4e00\u8d77\u6e05\u6389
    @Test fun deletedMarkersDoNotDragTodayBackAndExpireWithTheirLevel() {
        val p = pool()
        dayWith(p, mon, "\u4eca\u5929\u7684\u4e8b", partial = true)
        p.deleteDay(mon)
        notes(p, mon, "\u540e\u6765\u7684", madeAt = mon * dayMs + 23 * 3_600_000L + 5)
        assertFalse(p.todayStale(mon))
        assertTrue(p.dayRemoved(mon))
        assertTrue(p.expire(mon + LearnTuning.DAYS_KEEP + 1))
        assertFalse(p.dayRemoved(mon))
        val q = pool()
        dayWith(q, mon, "\u5468\u4e00\u7684\u4e8b")
        week(q, mon, at = nextMon * dayMs)
        q.deleteSpan(SpanKind.Week, mon)
        q.deleteDay(mon)
        assertTrue(q.clear())
        assertTrue(q.removedSpans(SpanKind.Week).isEmpty() && !q.dayRemoved(mon))
    }


    // \u5468\u3001\u6708\u5f52\u7eb3\u7684\u6982\u8ff0:\u8bb0\u4e0b;\u5220\u6389\u5b83\u4f9d\u636e\u7684\u4e00\u5929(\u4e00\u5468)\u3001\u6e05\u6389\u4e00\u4e2a App \u65f6,\u53bb\u6389\u4e86\u53e5\u5b50\u7684\u90a3\u4e00\u4efd\u4e00\u5e76\u6e05\u6389
    @Test fun spanBriefsAreStoredAndClearedWithTheLinesTheyDescribed() {
        fun fresh() = pool().also { p ->
            dayWith(p, mon, "\u5468\u4e00\u7684\u4e8b")
            dayWith(p, mon + 1, "\u5468\u4e8c\u7684\u4e8b", pkg = "com.mail")
            val w = p.spanInput(SpanKind.Week, mon, withPartial = false)
            p.setSpan(SpanKind.Week, mon, w, w.indices.map { NoteSignal(listOf(it), "\u5468:" + w[it].line.text) }, (mon + 7) * dayMs, partial = false, brief = "\u8fd9\u4e00\u5468\u4e24\u4ef6\u4e8b")
            val m = p.spanInput(SpanKind.Month, oct, withPartial = true)
            p.setSpan(SpanKind.Month, oct, m, m.indices.map { NoteSignal(listOf(it), "\u6708:" + m[it].line.text) }, (mon + 8) * dayMs, partial = true, brief = "\u8fd9\u4e2a\u6708\u4e24\u4ef6\u4e8b")
        }
        fresh().let { p ->
            assertEquals("\u8fd9\u4e00\u5468\u4e24\u4ef6\u4e8b", p.span(SpanKind.Week, mon)!!.brief)
            assertEquals("\u8fd9\u4e2a\u6708\u4e24\u4ef6\u4e8b", p.span(SpanKind.Month, oct)!!.brief)
            assertEquals("\u8fd9\u4e00\u5468\u4e24\u4ef6\u4e8b", pool(p.data()).span(SpanKind.Week, mon)!!.brief)
        }
        // \u5220\u6389\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3:\u5468\u3001\u6708\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50\u53bb\u6389,\u6982\u8ff0\u6e05\u6389
        fresh().let { p ->
            assertTrue(p.deleteDay(mon))
            assertEquals(listOf("\u5468:\u5468\u4e8c\u7684\u4e8b"), p.span(SpanKind.Week, mon)!!.lines.map { it.text })
            assertEquals("", p.span(SpanKind.Week, mon)!!.brief)
            assertEquals("", p.span(SpanKind.Month, oct)!!.brief)
        }
        // \u5220\u6389\u5468\u5f52\u7eb3:\u6708\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50\u53bb\u6389,\u6982\u8ff0\u6e05\u6389
        fresh().let { p ->
            assertTrue(p.deleteSpan(SpanKind.Week, mon))
            assertEquals("", p.span(SpanKind.Month, oct)!!.brief)
        }
        // \u6e05\u6389\u4e00\u4e2a App
        fresh().let { p ->
            assertTrue(p.removePackages { it != "com.mail" })
            assertEquals("", p.span(SpanKind.Week, mon)!!.brief)
            assertEquals("", p.span(SpanKind.Month, oct)!!.brief)
        }
        // \u5220\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3:\u7ba1\u7740\u90a3\u4e00\u5929\u7684\u5468\u3001\u6708\u6982\u8ff0\u90fd\u6e05\u6389,\u54ea\u6015\u6ca1\u6709\u53e5\u5b50\u56e0\u6b64\u88ab\u53bb\u6389(\u5206\u6bb5\u5f52\u7eb3\u5df2\u7ecf\u5230\u671f\u3001\u53e5\u5b50\u4e0a\u4e0d\u518d\u8bb0\u7740\u5b83\u7684\u65f6\u5019)
        fresh().let { p ->
            val extra = notes(p, mon + 2, "\u6ca1\u8fdb\u5f53\u65e5\u5f52\u7eb3\u7684\u4e00\u53e5").single()
            assertTrue(p.delete(extra.id))
            assertEquals(2, p.span(SpanKind.Week, mon)!!.lines.size)
            assertEquals("", p.span(SpanKind.Week, mon)!!.brief)
            assertEquals("", p.span(SpanKind.Month, oct)!!.brief)
        }
        // \u6536\u4e0b\u7684\u53e5\u5b50\u6bd4\u7ed9\u7684\u5c11:\u4e0d\u7559
        fresh().let { p ->
            val w = p.spanInput(SpanKind.Week, mon, withPartial = false)
            p.setSpan(SpanKind.Week, mon, w, listOf(NoteSignal(listOf(0), "\u53ea\u6709\u4e00\u53e5"), NoteSignal(listOf(9), "\u6ca1\u4f9d\u636e")), (mon + 9) * dayMs, partial = false, brief = "\u4e24\u4ef6\u4e8b")
            assertEquals("", p.span(SpanKind.Week, mon)!!.brief)
        }
    }
}
