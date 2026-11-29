package com.orbit.assistant.core.proactive

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestPoolTest {
    private val utc = ZoneOffset.UTC
    private val day = LearnTuning.DAY_MS
    private val t0 = 20_000 * day + 9 * 3_600_000L
    private var n = 0
    private fun pool(data: DigestData = DigestData()) = DigestPool(data) { "d${++n}" }
    private fun entry(at: Long, title: String = "\u5bb6\u957f\u7fa4", pkg: String = "com.chat") = NoticeEntry(pkg, at, title, "\u738b\u8001\u5e08", "x", keyId = "k", sig = at.toInt())

    @Test fun notesCarryTheirGroundsNotTheText() {
        val p = pool()
        val entries = listOf(entry(t0), entry(t0 + 60_000), entry(t0 + 120_000, title = "\u53e6\u4e00\u4e2a\u7fa4"))
        assertEquals(2, p.add("com.chat", entries, listOf(NoteSignal(listOf(0, 1), "\u738b\u8001\u5e08\u901a\u77e5\u660e\u5929\u5f00\u4f1a"), NoteSignal(listOf(1, 2, 9), "\u4e24\u4e2a\u7fa4\u90fd\u5728\u8bf4\u6625\u6e38")), utc))
        val (a, b) = p.notes(20_000)
        assertEquals(DigestNote("d1", "com.chat", 20_000, t0, t0 + 60_000, 2, "\u5bb6\u957f\u7fa4", "\u738b\u8001\u5e08\u901a\u77e5\u660e\u5929\u5f00\u4f1a"), a)
        // \u4f9d\u636e\u7684\u51e0\u6bb5\u4e0d\u662f\u540c\u4e00\u4e2a\u4f1a\u8bdd:\u4e0d\u5199\u4f1a\u8bdd\u540d
        assertNull(b.title)
        assertEquals(3 - 1, b.count)
        // \u6ca1\u6709\u4f9d\u636e\u3001\u6ca1\u6709\u6587\u5b57\u7684\u4e0d\u8bb0
        assertEquals(0, p.add("com.chat", entries, listOf(NoteSignal(listOf(7), "x"), NoteSignal(listOf(0), " ")), utc))
    }

    // \u65e5\u5b50\u53d6\u4f9d\u636e\u7684\u901a\u77e5\u91cc\u6700\u65b0\u90a3\u6bb5\u7684;\u4f1a\u8bdd\u540d\u8981\u8fc7\u548c\u8054\u7cfb\u4eba\u663e\u793a\u540d\u4e00\u6837\u7684\u68c0\u67e5(\u53f7\u7801\u3001\u7f51\u5740\u4e0d\u5f53\u540d\u5b57\u5b58)
    @Test fun dayAndTitle() {
        val p = pool()
        p.add("com.chat", listOf(entry(t0 + day - 9 * 3_600_000L - 1), entry(t0 + day)), listOf(NoteSignal(listOf(0, 1), "\u8de8\u4e86\u5348\u591c")), utc)
        assertEquals(20_001L, p.all().single().day)
        p.add("com.sms", listOf(entry(t0, title = "13812345678", pkg = "com.sms")), listOf(NoteSignal(listOf(0), "\u6709\u4eba\u53d1\u6765\u77ed\u4fe1")), utc)
        assertNull(p.all().last().title)
    }

    @Test fun purgeExpireAndRoundTrip() {
        val p = pool()
        p.add("com.chat", listOf(entry(t0)), listOf(NoteSignal(listOf(0), "a")), utc)
        p.add("com.mail", listOf(entry(t0 + day, pkg = "com.mail")), listOf(NoteSignal(listOf(0), "b")), utc)
        assertEquals(p.all(), pool(p.data()).all())
        assertFalse(p.expire(20_000 + LearnTuning.NOTES_KEEP_DAYS))
        assertTrue(p.expire(20_001 + LearnTuning.NOTES_KEEP_DAYS))
        assertEquals(listOf("b"), p.all().map { it.text })
        assertTrue(p.removePackages { it != "com.mail" })
        assertTrue(p.all().isEmpty())
        assertFalse(p.clear())
        p.add("com.chat", listOf(entry(t0)), listOf(NoteSignal(listOf(0), "c")), utc)
        assertTrue(p.delete(p.all().single().id))
    }

    private fun seeded(): DigestPool = pool().also { p ->
        p.add("com.chat", listOf(entry(t0)), listOf(NoteSignal(listOf(0), "\u804a\u5929\u7684\u4e8b")), utc)
        p.add("com.mail", listOf(entry(t0 + 60_000, pkg = "com.mail")), listOf(NoteSignal(listOf(0), "\u90ae\u4ef6\u7684\u4e8b")), utc)
        p.add("com.chat", listOf(entry(t0 + day)), listOf(NoteSignal(listOf(0), "\u7b2c\u4e8c\u5929\u7684\u4e8b")), utc)
    }

    // \u8be5\u505a\u54ea\u4e00\u5929:\u4eca\u5929\u4e4b\u524d\u3001\u6709\u53e5\u5b50\u3001\u8fd8\u6ca1\u6709\u5b8c\u6574\u5f52\u7eb3\u3001\u90a3\u5929\u7684\u901a\u77e5\u90fd\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3\u7684\u6700\u65e9\u4e00\u5929
    @Test fun dueDayIsTheEarliestSettledPastDayWithoutAFullDigest() {
        val p = seeded()
        assertNull(p.dueDay(20_000) { true })
        assertEquals(20_000L, p.dueDay(20_001) { true })
        assertNull(p.dueDay(20_001) { false })
        assertEquals(20_000L, p.dueDay(20_005) { true })
        // \u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u90a3\u4efd\u4e0d\u7b97\u505a\u5b8c;\u5b8c\u6574\u7684\u505a\u8fc7\u4e4b\u540e\u8f6e\u5230\u4e0b\u4e00\u5929;\u4e00\u53e5\u90fd\u6ca1\u6709\u7684\u4e5f\u7b97\u505a\u8fc7
        p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "x")), t0, partial = true)
        assertEquals(20_000L, p.dueDay(20_005) { true })
        p.setDay(20_000, p.dayInput(20_000), emptyList(), t0, partial = false)
        assertEquals(20_001L, p.dueDay(20_005) { true })
        assertEquals(emptyList<DigestLine>(), p.day(20_000)!!.lines)
        // \u90a3\u5929\u7684\u901a\u77e5\u8fd8\u6709\u6ca1\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3\u7684:\u5148\u7b49\u7b49,\u4e0d\u8df3\u5230\u540e\u4e00\u5929\u53bb
        assertNull(p.dueDay(20_005) { it != 20_001L })
    }

    // \u5f53\u65e5\u5f52\u7eb3\u7684\u6bcf\u53e5\u8bb0\u7740\u4f9d\u636e\u7684\u53e5\u5b50\u548c\u5b83\u4eec\u6765\u81ea\u54ea\u4e9b App;\u6307\u4e0d\u4e0a\u4f9d\u636e\u7684\u4e0d\u8bb0
    @Test fun dayLinesKeepTheirGrounds() {
        val p = seeded()
        val input = p.dayInput(20_000)
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0, 1), "\u4e24\u4ef6\u4e8b"), NoteSignal(listOf(7), "\u6ca1\u4f9d\u636e"), NoteSignal(listOf(1), " ")), t0 + 5, partial = false)
        val d = p.day(20_000)!!
        assertEquals(listOf(DigestLine("\u4e24\u4ef6\u4e8b", input.map { it.id }, listOf("com.chat", "com.mail"))), d.lines)
        assertEquals(2, d.noteCount)
        assertEquals(t0 + 5, d.madeAtMs)
        assertEquals(listOf(20_000L), p.days().map { it.day })
        assertEquals(p.data(), pool(p.data()).data())
    }

    // \u4e0d\u518d\u5f52\u7eb3\u7684 App:\u5b83\u7684\u53e5\u5b50\u53bb\u6389,\u5f53\u65e5\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u90a3\u51e0\u53e5\u4e5f\u53bb\u6389(\u54ea\u6015\u540c\u65f6\u4f9d\u636e\u4e86\u522b\u7684 App)
    @Test fun purgingAnAppRemovesTheDayLinesThatDrewOnIt() {
        val p = seeded()
        val input = p.dayInput(20_000)
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0, 1), "\u4e24\u4e2a App \u7684"), NoteSignal(listOf(1), "\u53ea\u6709\u90ae\u4ef6\u7684")), t0, partial = false)
        assertTrue(p.removePackages { it != "com.chat" })
        assertEquals(listOf("\u53ea\u6709\u90ae\u4ef6\u7684"), p.day(20_000)!!.lines.map { it.text })
        assertEquals(listOf("\u90ae\u4ef6\u7684\u4e8b"), p.all().map { it.text })
        assertFalse(p.removePackages { it != "com.chat" })
    }

    @Test fun daysExpireAndCanBeDeleted() {
        val p = seeded()
        p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "x")), t0, partial = false)
        assertTrue(p.expire(20_000 + LearnTuning.NOTES_KEEP_DAYS + 1))
        assertEquals(1, p.days().size)
        assertTrue(p.expire(20_000 + LearnTuning.DAYS_KEEP + 1))
        assertTrue(p.days().isEmpty())
        p.setDay(20_010, emptyList(), emptyList(), t0, partial = false)
        assertTrue(p.deleteDay(20_010))
        assertFalse(p.deleteDay(20_010))
        p.setDay(20_011, emptyList(), emptyList(), t0, partial = false)
        assertTrue(p.clear())
        assertTrue(p.days().isEmpty())
    }

    // \u89e3\u9501\u65f6\u5148\u505a\u4e86\u6628\u5929\u7684\u5f52\u7eb3,\u6628\u665a\u7684\u901a\u77e5\u4e4b\u540e\u624d\u8865\u6536\u8fdb\u6765\u3001\u5199\u6210\u4e86\u53e5\u5b50:\u90a3\u4e00\u5929\u8981\u91cd\u505a\u4e00\u4efd,\u800c\u4e14\u53ea\u91cd\u505a\u4e00\u6b21
    @Test fun aDayIsRedoneWhenNotesAreWrittenAfterItsDigest() {
        val p = seeded()
        p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u65e9\u4e0a\u505a\u7684")), 1_000, partial = false)
        assertEquals(20_001L, p.dueDay(20_005) { true })
        p.add("com.chat", listOf(entry(t0 + 3_600_000)), listOf(NoteSignal(listOf(0), "\u540e\u6765\u624d\u8865\u6536\u5230\u7684")), utc, nowMs = 2_000)
        assertEquals(20_000L, p.dueDay(20_005) { true })
        p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(2), "\u91cd\u505a\u7684")), 3_000, partial = false)
        assertEquals(20_001L, p.dueDay(20_005) { true })
        // \u53e5\u5b50\u591a\u8fc7\u4e00\u6b21\u80fd\u653e\u8fdb\u8bf7\u6c42\u7684\u6570\u91cf\u65f6\u4e5f\u4e0d\u4f1a\u4e00\u76f4\u91cd\u505a(\u770b\u7684\u662f\u6709\u6ca1\u6709\u65b0\u5199\u4e0b\u7684\u53e5\u5b50,\u4e0d\u662f\u6570\u91cf\u5bf9\u4e0d\u5bf9\u5f97\u4e0a)
        val busy = pool()
        repeat(LearnTuning.DAY_NOTES_MAX + 5) { i -> busy.add("com.chat", listOf(entry(t0 + i)), listOf(NoteSignal(listOf(0), "n$i")), utc, nowMs = 10) }
        busy.setDay(20_000, busy.dayInput(20_000), emptyList(), 20, partial = false)
        assertNull(busy.dueDay(20_005) { true })
    }

    // \u56db\u7ea7\u7559\u5b58\u662f\u540c\u4e00\u4e2a\u7b97\u6cd5:\u4ece\u7ba1\u7684\u6700\u540e\u4e00\u5929\u7b97\u8d77\u7559\u6ee1 N \u5929,\u7b2c N+1 \u5929\u53bb\u6389
    @Test fun everyLevelIsKeptTheSameWayCountedFromItsLastDay() {
        val today = 20_000L
        fun line() = listOf(DigestLine("x", apps = listOf("com.chat")))
        val week = DigestPool.weekOf(today - 300)
        val month = DigestPool.monthOf(today - 800)
        val monthEnd = java.time.LocalDate.ofEpochDay(month).plusMonths(1).toEpochDay() - 1
        val data = DigestData(
            notes = listOf(DigestNote("n", "com.chat", today, 1L, 1L, 1, text = "x", madeAtMs = 1L)),
            days = listOf(DayDigest(today, 1L, line())),
            weeks = listOf(SpanDigest(week, 1L, line())),
            months = listOf(SpanDigest(month, 1L, line())),
        )
        // \u6bcf\u4e00\u7ea7:\u6700\u540e\u4e00\u5929\u4e4b\u540e\u7b2c N \u5929\u8fd8\u5728,\u7b2c N+1 \u5929\u6ca1\u4e86
        fun alive(at: Long) = pool(data).also { it.expire(at) }
        assertEquals(1, alive(today + LearnTuning.NOTES_KEEP_DAYS).all().size)
        assertEquals(0, alive(today + LearnTuning.NOTES_KEEP_DAYS + 1).all().size)
        assertEquals(1, alive(today + LearnTuning.DAYS_KEEP).days().size)
        assertEquals(0, alive(today + LearnTuning.DAYS_KEEP + 1).days().size)
        assertEquals(1, alive(week + 6 + LearnTuning.WEEKS_KEEP_DAYS).spans(SpanKind.Week).size)
        assertEquals(0, alive(week + 6 + LearnTuning.WEEKS_KEEP_DAYS + 1).spans(SpanKind.Week).size)
        // \u6708\u5f52\u7eb3\u4ece\u90a3\u4e2a\u6708\u7684\u6700\u540e\u4e00\u5929\u7b97(\u4ece\u6708\u521d\u7b97\u7684\u8bdd,\u65e9\u5220\u5c06\u8fd1\u4e00\u4e2a\u6708)
        assertEquals(1, alive(monthEnd + LearnTuning.MONTHS_KEEP_DAYS).spans(SpanKind.Month).size)
        assertEquals(0, alive(monthEnd + LearnTuning.MONTHS_KEEP_DAYS + 1).spans(SpanKind.Month).size)
        assertEquals(1, alive(month + LearnTuning.MONTHS_KEEP_DAYS + 1).spans(SpanKind.Month).size)
    }

    // \u4e00\u5929\u7684\u53e5\u5b50\u591a\u8fc7\u4e00\u6b21\u8bf7\u6c42\u653e\u5f97\u4e0b\u7684:\u5404\u4e2a App \u8f6e\u6d41\u53d6\u3001\u6bcf\u4e2a App \u7559\u65b0\u7684(\u8bdd\u591a\u7684 App \u4e0d\u628a\u522b\u7684\u6324\u5149),\u6ca1\u653e\u8fdb\u53bb\u7684\u8bb0\u6570;
    // \u8bb0\u4e86\u6570\u4e0d\u7b49\u4e8e\u8981\u91cd\u505a(\u90a3\u6837\u4f1a\u4e00\u76f4\u91cd\u505a)
    @Test fun aDayWithTooManyNotesKeepsEveryAppAndCountsWhatWasLeftOut() {
        val p = pool()
        val max = LearnTuning.DAY_NOTES_MAX
        // \u4e0a\u5348:\u522b\u7684 App \u5404\u4e00\u53e5;\u4e4b\u540e\u804a\u5929 App \u4e00\u53e3\u6c14\u5199\u4e86\u6bd4\u4e0a\u9650\u8fd8\u591a\u7684\u53e5\u5b50
        p.add("com.mail", listOf(entry(t0, pkg = "com.mail")), listOf(NoteSignal(listOf(0), "\u4e0a\u5348\u7684\u90ae\u4ef6")), utc, nowMs = 10)
        p.add("com.bank", listOf(entry(t0 + 1, pkg = "com.bank")), listOf(NoteSignal(listOf(0), "\u4e0a\u5348\u7684\u5230\u8d26")), utc, nowMs = 10)
        repeat(max + 10) { i -> p.add("com.chat", listOf(entry(t0 + 100 + i)), listOf(NoteSignal(listOf(0), "\u804a\u5929 $i")), utc, nowMs = 10) }
        val input = p.dayInput(20_000)
        assertEquals(max, input.size)
        assertTrue(input.any { it.text == "\u4e0a\u5348\u7684\u90ae\u4ef6" } && input.any { it.text == "\u4e0a\u5348\u7684\u5230\u8d26" })
        // \u804a\u5929 App \u7559\u7684\u662f\u65b0\u7684\u90a3\u4e9b;\u6574\u4efd\u6309\u65f6\u95f4\u7531\u65e7\u5230\u65b0
        assertTrue(input.any { it.text == "\u804a\u5929 ${max + 9}" })
        assertFalse(input.any { it.text == "\u804a\u5929 0" })
        assertEquals(input.sortedBy { it.fromMs }, input)
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0), "\u8fd9\u4e00\u5929")), 20, partial = false)
        assertEquals(12, p.day(20_000)!!.leftOut)
        assertEquals(max, p.day(20_000)!!.noteCount)
        assertNull(p.dueDay(20_005) { true })
        // \u653e\u5f97\u4e0b\u7684\u4e00\u5929:\u6ca1\u6709\u6f0f\u7684
        val small = seeded()
        small.setDay(20_000, small.dayInput(20_000), emptyList(), 20, partial = false)
        assertEquals(0, small.day(20_000)!!.leftOut)
    }

    // \u5468(\u6708)\u5f52\u7eb3\u7684\u8f93\u5165\u653e\u4e0d\u4e0b\u65f6\u540c\u6837\u8bb0\u6570
    @Test fun aSpanRecordsHowManyLowerLinesDidNotFit() {
        val long = "\u957f".repeat(LearnTuning.SPAN_INPUT_CHARS / 2 - 10)
        val week = DigestPool.weekOf(20_000)
        val p = pool(DigestData(days = (0..2).map { d -> DayDigest(week + d, 1L, listOf(DigestLine("$d$long", apps = listOf("com.chat")))) }))
        val input = p.spanInput(SpanKind.Week, week, withPartial = false)
        assertEquals(2, input.size)
        p.setSpan(SpanKind.Week, week, input, listOf(NoteSignal(listOf(0), "\u8fd9\u4e00\u5468")), 5, partial = false)
        assertEquals(1, p.spans(SpanKind.Week).single().leftOut)
        // \u8fd9\u4e00\u5468\u7684\u53e5\u5b50\u90fd\u653e\u5f97\u4e0b,\u4f46\u5176\u4e2d\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u81ea\u5df1\u505a\u7684\u65f6\u5019\u6f0f\u4e86 7 \u53e5:\u8fd9\u4e00\u5468\u4e5f\u4e0d\u7b97\u770b\u5168\u4e86;\u6708\u5f52\u7eb3\u63a5\u7740\u5f80\u4e0a\u5e26
        val month = DigestPool.monthOfWeek(week)
        val q = pool(DigestData(days = listOf(
            DayDigest(week, 1L, listOf(DigestLine("\u5468\u4e00", apps = listOf("com.chat"))), leftOut = 7),
            DayDigest(week + 1, 1L, listOf(DigestLine("\u5468\u4e8c", apps = listOf("com.chat")))),
        )))
        q.setSpan(SpanKind.Week, week, q.spanInput(SpanKind.Week, week, withPartial = false), listOf(NoteSignal(listOf(0, 1), "\u8fd9\u4e00\u5468")), 5, partial = false)
        assertEquals(7, q.spans(SpanKind.Week).single().leftOut)
        q.setSpan(SpanKind.Month, month, q.spanInput(SpanKind.Month, month, withPartial = false), listOf(NoteSignal(listOf(0), "\u8fd9\u4e2a\u6708")), 6, partial = false)
        assertEquals(7, q.spans(SpanKind.Month).single().leftOut)
    }

    // \u53ea\u5728\u5468\u3001\u6708\u5f52\u7eb3\u91cc\u8fd8\u6709\u5b83\u7684\u53e5\u5b50\u7684 App(\u5f53\u65e5\u7684\u90a3\u51e0\u53e5\u5df2\u7ecf\u8fc7\u671f):\u6e05\u6389\u5b83\u65f6\u8fd9\u4e9b\u53e5\u5b50\u4e5f\u53bb\u6389,\u522b\u7684 App \u7684\u7559\u7740
    @Test fun purgingAnAppAlsoDropsWeekAndMonthLinesThatCiteOnlyThem() {
        val p = pool(DigestData(
            weeks = listOf(SpanDigest(19_999, 1L, listOf(DigestLine("\u804a\u5929\u7684\u4e00\u5468", apps = listOf("com.chat")), DigestLine("\u90ae\u4ef6\u7684\u4e00\u5468", apps = listOf("com.mail"))))),
            months = listOf(SpanDigest(19_980, 1L, listOf(DigestLine("\u4e24\u4e2a\u5408\u5728\u4e00\u8d77\u7684", apps = listOf("com.chat", "com.mail"))))),
        ))
        assertTrue(p.removePackages { it != "com.chat" })
        assertEquals(listOf("\u90ae\u4ef6\u7684\u4e00\u5468"), p.spans(SpanKind.Week).single().lines.map { it.text })
        assertTrue(p.spans(SpanKind.Month).single().lines.isEmpty())
        assertFalse(p.removePackages { it != "com.chat" })
    }

    // \u8bf7\u6c42\u5728\u9014\u65f6\u67d0\u4e2a App \u88ab\u6e05\u6389\u4e86:\u5408\u5e76\u4e86\u5b83\u7684\u90a3\u4e00\u53e5\u6574\u53e5\u4e0d\u8981(\u6587\u5b57\u91cc\u8fd8\u5e26\u7740\u5b83\u7684\u4e8b),\u4e0d\u662f\u53ea\u628a\u5b83\u4ece\u4f9d\u636e\u91cc\u5212\u6389
    @Test fun aLineThatDrewOnAPurgedNoteIsDroppedWhole() {
        val p = seeded()
        val input = p.dayInput(20_000)
        p.removePackages { it != "com.mail" }
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0, 1), "\u804a\u5929\u548c\u90ae\u4ef6\u5408\u5728\u4e00\u8d77\u7684"), NoteSignal(listOf(0), "\u53ea\u6709\u804a\u5929\u7684")), t0, partial = false)
        assertEquals(listOf("\u53ea\u6709\u804a\u5929\u7684"), p.day(20_000)!!.lines.map { it.text })
        assertEquals(listOf("com.chat"), p.day(20_000)!!.lines.single().apps)
    }

    // \u7528\u6237\u5220\u6389\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3:\u5f53\u65e5\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50\u4e5f\u53bb\u6389(\u54ea\u6015\u540c\u65f6\u4f9d\u636e\u4e86\u522b\u7684\u53e5\u5b50);\u522b\u7684\u53e5\u5b50\u7559\u7740,\u8fd9\u4e00\u5929\u4e5f\u4e0d\u56e0\u6b64\u91cd\u505a
    @Test fun deletingANoteRemovesTheDayLinesBuiltOnIt() {
        val p = pool()
        p.add("com.chat", listOf(entry(t0), entry(t0 + 1), entry(t0 + 2)),
            listOf(NoteSignal(listOf(0), "\u7b2c\u4e00\u53e5"), NoteSignal(listOf(1), "\u7b2c\u4e8c\u53e5"), NoteSignal(listOf(2), "\u7b2c\u4e09\u53e5")), utc, nowMs = t0 + 10)
        val input = p.dayInput(20_000)
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0, 1), "\u5408\u4e86\u4e00\u4e8c"), NoteSignal(listOf(2), "\u53ea\u6709\u4e09")), t0 + 20, partial = false)
        assertTrue(p.delete(input[0].id))
        assertEquals(listOf("\u53ea\u6709\u4e09"), p.day(20_000)!!.lines.map { it.text })
        assertEquals(2, p.notes(20_000).size)
        assertNull(p.dueDay(20_001) { true })
        // \u6ca1\u6709\u8fd9\u4e00\u53e5:\u4ec0\u4e48\u90fd\u4e0d\u52a8
        assertFalse(p.delete("nope"))
    }


    // ---- \u4e00\u4efd\u5f52\u7eb3\u7684\u4e00\u53e5\u6982\u8ff0 ----

    // \u8bb0\u4e0b\u3001\u8bfb\u56de;\u8001\u7684\u5b58\u76d8\u91cc\u6ca1\u6709\u8fd9\u4e2a\u5b57\u6bb5,\u8bfb\u51fa\u6765\u662f\u7a7a\u7684
    @Test fun theBriefIsStoredWithTheDigestAndSurvivesARoundTrip() {
        val p = seeded()
        val input = p.dayInput(20_000)
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0), "\u804a\u5929\u7684"), NoteSignal(listOf(1), "\u90ae\u4ef6\u7684")), t0, partial = false, brief = "\u804a\u5929\u548c\u90ae\u4ef6\u5404\u4e00\u4ef6")
        assertEquals("\u804a\u5929\u548c\u90ae\u4ef6\u5404\u4e00\u4ef6", p.day(20_000)!!.brief)
        assertEquals("\u804a\u5929\u548c\u90ae\u4ef6\u5404\u4e00\u4ef6", pool(p.data()).day(20_000)!!.brief)
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString(DigestData.serializer(), """{"days":[{"day":20000,"madeAtMs":1,"lines":[{"text":"x"}]}]}""")
        assertEquals("", pool(old).day(20_000)!!.brief)
        // \u6ca1\u7ed9\u7684\u3001\u91cd\u505a\u65f6\u6ca1\u7ed9\u7684:\u7a7a\u7684(\u4e0d\u7559\u7740\u4e0a\u4e00\u4efd\u7684)
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0), "\u804a\u5929\u7684")), t0 + 1, partial = false)
        assertEquals("", p.day(20_000)!!.brief)
    }

    // \u6536\u4e0b\u7684\u53e5\u5b50\u6bd4\u7ed9\u7684\u5c11(\u4f9d\u636e\u4e0d\u5728\u4e86\u3001\u6307\u4e0d\u4e0a\u4f9d\u636e)\u3001\u6216\u4e00\u53e5\u90fd\u6ca1\u6709:\u6982\u8ff0\u4e0d\u7559
    @Test fun theBriefIsNotKeptWhenALineWasNotStored() {
        val p = seeded()
        val input = p.dayInput(20_000)
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0), "\u804a\u5929\u7684"), NoteSignal(listOf(7), "\u6ca1\u4f9d\u636e")), t0, partial = false, brief = "\u4e24\u4ef6\u4e8b")
        assertEquals("", p.day(20_000)!!.brief)
        p.setDay(20_000, input, emptyList(), t0, partial = false, brief = "\u6ca1\u4ec0\u4e48\u4e8b")
        assertEquals("", p.day(20_000)!!.brief)
        // \u8bf7\u6c42\u5728\u9014\u65f6\u90a3\u4e2a App \u88ab\u6e05\u6389\u4e86:\u4f9d\u636e\u8fc7\u5b83\u7684\u90a3\u53e5\u6574\u53e5\u4e0d\u8981,\u6982\u8ff0\u4e5f\u4e0d\u8981
        p.removePackages { it != "com.mail" }
        p.setDay(20_000, input, listOf(NoteSignal(listOf(0), "\u804a\u5929\u7684"), NoteSignal(listOf(1), "\u90ae\u4ef6\u7684")), t0, partial = false, brief = "\u804a\u5929\u548c\u90ae\u4ef6")
        assertEquals(listOf("\u804a\u5929\u7684"), p.day(20_000)!!.lines.map { it.text })
        assertEquals("", p.day(20_000)!!.brief)
    }

    // \u8fd9\u4e00\u4efd\u91cc\u6709\u53e5\u5b50\u88ab\u53bb\u6389:\u6982\u8ff0\u4e00\u5e76\u6e05\u6389(\u5220\u4e86\u7684\u4e8b\u4e0d\u80fd\u8fd8\u7559\u5728\u6982\u8ff0\u91cc);\u6ca1\u52a8\u5230\u7684\u90a3\u4e00\u4efd\u4e0d\u6e05
    @Test fun removingALineClearsThatDigestsBrief() {
        fun fresh() = seeded().also { p ->
            p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u804a\u5929\u7684"), NoteSignal(listOf(1), "\u90ae\u4ef6\u7684")), t0, partial = false, brief = "\u5934\u4e00\u5929")
            p.setDay(20_001, p.dayInput(20_001), listOf(NoteSignal(listOf(0), "\u7b2c\u4e8c\u5929\u7684")), t0 + day, partial = false, brief = "\u7b2c\u4e8c\u5929")
        }
        // \u5220\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3
        fresh().let { p ->
            assertTrue(p.delete(p.notes(20_000).first().id))
            assertEquals(listOf("\u90ae\u4ef6\u7684"), p.day(20_000)!!.lines.map { it.text })
            assertEquals("", p.day(20_000)!!.brief)
            assertEquals("\u7b2c\u4e8c\u5929", p.day(20_001)!!.brief)
        }
        // \u6e05\u6389\u4e00\u4e2a App
        fresh().let { p ->
            assertTrue(p.removePackages { it != "com.mail" })
            assertEquals("", p.day(20_000)!!.brief)
            assertEquals("\u7b2c\u4e8c\u5929", p.day(20_001)!!.brief)
        }
        // \u5220\u6389\u7684\u90a3\u53e5\u6ca1\u6709\u88ab\u54ea\u4e00\u53e5\u5b58\u7740\u7684\u53e5\u5b50\u4f9d\u636e\u8fc7(\u6a21\u578b\u5199\u591a\u4e86\u3001\u6ca1\u5b58\u4e0b\u6765\u7684\u90a3\u51e0\u53e5\u53ef\u80fd\u8bf4\u8fc7\u5b83):\u6982\u8ff0\u7167\u6837\u6e05
        seeded().let { p ->
            p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u53ea\u5199\u4e86\u804a\u5929\u7684")), t0, partial = false, brief = "\u804a\u5929\u548c\u90ae\u4ef6")
            val mail = p.notes(20_000).single { it.packageName == "com.mail" }
            assertTrue(p.delete(mail.id))
            assertEquals(listOf("\u53ea\u5199\u4e86\u804a\u5929\u7684"), p.day(20_000)!!.lines.map { it.text })
            assertEquals("", p.day(20_000)!!.brief)
        }
        seeded().let { p ->
            p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u53ea\u5199\u4e86\u804a\u5929\u7684")), t0, partial = false, brief = "\u804a\u5929\u548c\u90ae\u4ef6")
            assertTrue(p.removePackages { it != "com.mail" })
            assertEquals(1, p.day(20_000)!!.lines.size)
            assertEquals("", p.day(20_000)!!.brief)
        }
        // \u8bf7\u6c42\u5728\u9014\u65f6\u5220\u4e86\u4e00\u53e5,\u56de\u590d\u91cc\u5b58\u4e0b\u7684\u53e5\u5b50\u4e00\u53e5\u6ca1\u5c11(\u90fd\u53ea\u5f15\u4e86\u8fd8\u5728\u7684\u90a3\u53e5),\u6982\u8ff0\u5374\u662f\u7167\u7740\u5168\u90e8\u5199\u7684:\u4e0d\u8981
        seeded().let { p ->
            val sent = p.dayInput(20_000)
            assertTrue(p.delete(sent.single { it.packageName == "com.mail" }.id))
            val chat = sent.indexOfFirst { it.packageName == "com.chat" }
            p.setDay(20_000, sent, listOf(NoteSignal(listOf(chat), "\u53ea\u5199\u4e86\u804a\u5929\u7684")), t0, partial = false, brief = "\u804a\u5929\u548c\u90ae\u4ef6")
            assertEquals(listOf("\u53ea\u5199\u4e86\u804a\u5929\u7684"), p.day(20_000)!!.lines.map { it.text })
            assertEquals("", p.day(20_000)!!.brief)
        }
        // \u5468\u5f52\u7eb3\u7684\u8bf7\u6c42\u5728\u9014\u65f6\u5220\u4e86\u5176\u4e2d\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3:\u540c\u6837\u4e0d\u8981\u6982\u8ff0(\u5220\u5468\u5f52\u7eb3\u65f6\u5728\u9014\u7684\u6708\u5f52\u7eb3\u4e5f\u4e00\u6837)
        seeded().let { p ->
            p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u7b2c\u4e00\u5929\u7684\u4e8b")), t0, partial = false)
            p.setDay(20_001, p.dayInput(20_001), listOf(NoteSignal(listOf(0), "\u7b2c\u4e8c\u5929\u7684\u4e8b")), t0 + LearnTuning.DAY_MS, partial = false)
            val week = DigestPool.weekOf(20_000)
            val sent = p.spanInput(SpanKind.Week, week, true)
            assertEquals(2, sent.size)
            assertTrue(p.deleteDay(20_000))
            val kept = sent.indexOfFirst { it.line.text == "\u7b2c\u4e8c\u5929\u7684\u4e8b" }
            p.setSpan(SpanKind.Week, week, sent, listOf(NoteSignal(listOf(kept), "\u53ea\u5199\u4e86\u7b2c\u4e8c\u5929")), t0 + 2 * LearnTuning.DAY_MS, partial = true, brief = "\u4e24\u5929\u7684\u4e8b")
            assertEquals(listOf("\u53ea\u5199\u4e86\u7b2c\u4e8c\u5929"), p.span(SpanKind.Week, week)!!.lines.map { it.text })
            assertEquals("", p.span(SpanKind.Week, week)!!.brief)
        }
        // \u5206\u6bb5\u5f52\u7eb3\u5230\u671f\u4e4b\u540e\u518d\u6e05 App:\u90a3\u51e0\u5929\u6709\u8fc7\u54ea\u4e9b App \u5df2\u7ecf\u67e5\u4e0d\u5230\u4e86,\u5b58\u4e0b\u7684\u53e5\u5b50\u4e5f\u6ca1\u5f15\u8fc7\u5b83(\u6a21\u578b\u5199\u591a\u4e86\u7684\u90a3\u51e0\u53e5\u5f15\u8fc7)\u3002
        // \u6982\u8ff0\u81ea\u5df1\u8bb0\u7740\u662f\u7167\u7740\u54ea\u4e9b App \u7684\u53e5\u5b50\u5199\u7684,\u7167\u6837\u6e05;\u522b\u7684 App \u4e0d\u53d7\u5f71\u54cd
        seeded().let { p ->
            p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u53ea\u5199\u4e86\u804a\u5929\u7684")), t0, partial = false, brief = "\u804a\u5929\u548c\u90ae\u4ef6")
            p.setDay(20_001, p.dayInput(20_001), listOf(NoteSignal(listOf(0), "\u7b2c\u4e8c\u5929\u7684")), t0 + day, partial = false, brief = "\u7b2c\u4e8c\u5929")
            assertEquals(listOf("com.chat", "com.mail"), p.day(20_000)!!.briefApps)
            assertTrue(p.expire(20_000 + LearnTuning.NOTES_KEEP_DAYS + 2))
            assertTrue(p.all().isEmpty())
            assertFalse("\u548c\u8fd9\u51e0\u4efd\u90fd\u65e0\u5173\u7684 App:\u4ec0\u4e48\u90fd\u4e0d\u52a8", p.removePackages { it != "com.other" })
            assertTrue(p.removePackages { it != "com.mail" })
            assertEquals(listOf("\u53ea\u5199\u4e86\u804a\u5929\u7684"), p.day(20_000)!!.lines.map { it.text })
            assertEquals("", p.day(20_000)!!.brief)
            assertEquals("\u7b2c\u4e8c\u5929", p.day(20_001)!!.brief)
        }
        // \u5468\u5f52\u7eb3\u7684\u6982\u8ff0\u4e5f\u8bb0\u7740\u6765\u6e90
        seeded().let { p ->
            p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u804a\u5929\u7684"), NoteSignal(listOf(1), "\u90ae\u4ef6\u7684")), t0, partial = false)
            val week = DigestPool.weekOf(20_000)
            val sent = p.spanInput(SpanKind.Week, week, true)
            val chat = sent.indexOfFirst { it.line.apps == listOf("com.chat") }
            p.setSpan(SpanKind.Week, week, sent, listOf(NoteSignal(listOf(chat), "\u53ea\u5199\u4e86\u804a\u5929\u7684")), t0 + day, partial = true, brief = "\u804a\u5929\u548c\u90ae\u4ef6")
            // \u6ca1\u6709\u54ea\u53e5\u8fd8\u5b58\u7740\u7684\u5468\u5f52\u7eb3\u53e5\u5b50\u5f15\u8fc7\u90ae\u4ef6;\u5f53\u65e5\u5f52\u7eb3\u91cc\u7684\u90a3\u53e5\u4f1a\u88ab\u53bb\u6389,\u5468\u5f52\u7eb3\u7684\u6982\u8ff0\u6309\u6765\u6e90\u6e05
            assertTrue(p.removePackages { it != "com.mail" })
            assertEquals(listOf("\u53ea\u5199\u4e86\u804a\u5929\u7684"), p.span(SpanKind.Week, week)!!.lines.map { it.text })
            assertEquals("", p.span(SpanKind.Week, week)!!.brief)
        }
        // \u6ca1\u8bb0\u6765\u6e90\u7684\u6982\u8ff0(\u52a0\u8fd9\u4e00\u9879\u4e4b\u524d\u5b58\u4e0b\u7684):\u6e05\u4efb\u4f55\u4e00\u4e2a App \u65f6\u4e00\u5e76\u6e05\u6389
        pool(DigestData(days = listOf(DayDigest(20_000, t0, listOf(DigestLine("\u804a\u5929\u7684", apps = listOf("com.chat"))), brief = "\u4ee5\u524d\u5b58\u4e0b\u7684\u6982\u8ff0")))).let { p ->
            assertTrue(p.removePackages { it != "com.mail" })
            assertEquals("", p.day(20_000)!!.brief)
            assertEquals(1, p.day(20_000)!!.lines.size)
        }
        // \u5206\u6bb5\u5f52\u7eb3\u5230\u671f\u53ea\u662f\u5212\u6389\u53e5\u5b50\u4e0a\u8bb0\u7684\u4f9d\u636e,\u53e5\u5b50\u8fd8\u5728:\u6982\u8ff0\u7559\u7740
        fresh().let { p ->
            assertTrue(p.expire(20_000 + LearnTuning.NOTES_KEEP_DAYS + 1))
            assertEquals(2, p.day(20_000)!!.lines.size)
            assertEquals("\u5934\u4e00\u5929", p.day(20_000)!!.brief)
        }
    }

    // ---- \u4eca\u5929\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u90a3\u4e00\u4efd\u81ea\u52a8\u505a ----

    /** \u7ed9\u4eca\u5929(20_000)\u8bb0\u4e0b [n] \u53e5\u5206\u6bb5\u5f52\u7eb3,\u90fd\u662f [madeAt] \u5199\u4e0b\u7684\u3002 */
    private fun today(p: DigestPool, n: Int, madeAt: Long) {
        val entries = (0 until n).map { entry(t0 + it) }
        p.add("com.chat", entries, entries.indices.map { NoteSignal(listOf(it), "\u7b2c ${p.all().size + it + 1} \u53e5") }, utc, nowMs = madeAt)
    }

    // \u53e5\u5b50\u6512\u591f\u4e86\u3001\u6216\u8005\u6512\u4e86\u4e24\u53e5\u4ee5\u4e0a\u5e76\u4e14\u7b49\u5f97\u591f\u4e45\u4e86,\u624d\u81ea\u52a8\u505a;\u4e00\u53e5\u4e0d\u505a
    @Test fun todaysDigestIsDueOnceEnoughNotesHaveGatheredOrWaited() {
        val hour = 3_600_000L
        val p = pool()
        assertFalse(p.todayAutoDue(20_000, t0))
        today(p, 1, t0)
        assertFalse("\u53ea\u6709\u4e00\u53e5", p.todayAutoDue(20_000, t0 + 10 * hour))
        today(p, 1, t0 + hour)
        assertFalse("\u4e24\u53e5,\u6700\u65e9\u7684\u624d\u7b49\u4e86\u4e00\u4e2a\u591a\u5c0f\u65f6", p.todayAutoDue(20_000, t0 + LearnTuning.TODAY_AUTO_WAIT_MS - 1))
        assertTrue("\u4e24\u53e5,\u6700\u65e9\u7684\u7b49\u591f\u4e86", p.todayAutoDue(20_000, t0 + LearnTuning.TODAY_AUTO_WAIT_MS))
        today(p, LearnTuning.TODAY_AUTO_READY_NOTES - 2, t0 + hour)
        assertTrue("\u591f\u6570\u4e86\u5c31\u4e0d\u7528\u7b49", p.todayAutoDue(20_000, t0 + hour))
        // \u522b\u7684\u65e5\u5b50\u7684\u53e5\u5b50\u4e0d\u7b97\u4eca\u5929\u7684
        assertFalse(p.todayAutoDue(20_001, t0 + 10 * hour))
    }

    // \u505a\u8fc7\u4e00\u4efd\u4e4b\u540e:\u8981\u6709\u65b0\u53e5\u5b50,\u800c\u4e14\u79bb\u4e0a\u4e00\u4efd\u591f\u4e45
    @Test fun afterOneDigestTheNextWaitsForNewNotesAndTheInterval() {
        val hour = 3_600_000L
        val p = pool()
        today(p, LearnTuning.TODAY_AUTO_READY_NOTES, t0)
        p.setDay(20_000, p.dayInput(20_000), listOf(NoteSignal(listOf(0), "\u5230\u73b0\u5728\u4e3a\u6b62")), t0 + hour, partial = true)
        assertFalse("\u6ca1\u6709\u65b0\u53e5\u5b50", p.todayAutoDue(20_000, t0 + 20 * hour))
        today(p, LearnTuning.TODAY_AUTO_READY_NOTES, t0 + 2 * hour)
        assertFalse("\u6709\u65b0\u53e5\u5b50,\u4f46\u79bb\u4e0a\u4e00\u4efd\u8fd8\u4e0d\u591f\u4e45", p.todayAutoDue(20_000, t0 + hour + LearnTuning.TODAY_AUTO_INTERVAL_MS - 1))
        assertTrue(p.todayAutoDue(20_000, t0 + hour + LearnTuning.TODAY_AUTO_INTERVAL_MS))
        // \u7528\u6237\u5220\u6389\u4e86\u4eca\u5929\u7684:\u4e0d\u81ea\u52a8\u505a\u56de\u6765
        assertTrue(p.deleteDay(20_000))
        assertFalse(p.todayAutoDue(20_000, t0 + 20 * hour))
    }
}
