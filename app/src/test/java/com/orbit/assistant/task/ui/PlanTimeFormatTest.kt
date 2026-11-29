package com.orbit.assistant.task.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

class PlanTimeFormatTest {
    @Test
    fun roundTripsAll24HoursThrough12HourAmPm() {
        for (h in 0..23) {
            for (m in listOf(0, 15, 30, 59)) {
                val original = LocalTime.of(h, m)
                val converted = PlanTimeFormat.to12Hour(original)
                assertTrue(converted.hour12 in 1..12)
                assertEquals(h >= 12, converted.isPm)
                assertEquals(original, PlanTimeFormat.from12Hour(converted.hour12, converted.minute, converted.isPm))
            }
        }
    }

    @Test
    fun handlesMidnightAndNoonEdgeCases() {
        assertEquals(Time12Hour(12, 0, isPm = false), PlanTimeFormat.to12Hour(LocalTime.MIDNIGHT))
        assertEquals(LocalTime.MIDNIGHT, PlanTimeFormat.from12Hour(12, 0, isPm = false))
        assertEquals(Time12Hour(12, 0, isPm = true), PlanTimeFormat.to12Hour(LocalTime.NOON))
        assertEquals(LocalTime.NOON, PlanTimeFormat.from12Hour(12, 0, isPm = true))
        assertEquals(LocalTime.of(0, 30), PlanTimeFormat.from12Hour(12, 30, isPm = false))
        assertEquals(LocalTime.of(12, 30), PlanTimeFormat.from12Hour(12, 30, isPm = true))
    }

    /** \u7a84\u4e0d\u6362\u884c\u7a7a\u683c(JDK \u65b0\u7248 CLDR \u5728 AM/PM \u524d\u7528\u5b83)\u6309\u666e\u901a\u7a7a\u683c\u6bd4\u3002 */
    private fun fmt(time: LocalTime, use24Hour: Boolean, locale: Locale) =
        PlanTimeFormat.formatTime(time, use24Hour, locale).replace('\u202F', ' ').replace('\u00A0', ' ')

    @Test
    fun followsTheRequestedHourCycleInsteadOfTheLocaleDefault() {
        val morning = LocalTime.of(9, 5)
        val evening = LocalTime.of(21, 30)
        // \u82f1\u8bed\u9ed8\u8ba4 12 \u5c0f\u65f6\u5236;\u7cfb\u7edf\u8bbe\u6210 24 \u5c0f\u65f6\u5236\u65f6\u7167\u6837\u7ed9 24 \u5c0f\u65f6
        assertEquals("9:05 AM", fmt(morning, use24Hour = false, Locale.US))
        assertEquals("9:30 PM", fmt(evening, use24Hour = false, Locale.US))
        assertEquals("09:05", fmt(morning, use24Hour = true, Locale.US))
        assertEquals("21:30", fmt(evening, use24Hour = true, Locale.US))
        // \u5fb7\u8bed\u9ed8\u8ba4 24 \u5c0f\u65f6\u5236;\u7cfb\u7edf\u8bbe\u6210 12 \u5c0f\u65f6\u5236\u65f6\u8865\u4e0a\u4e0a\u5348/\u4e0b\u5348,\u5199\u5728\u540e\u9762
        assertEquals("21:30", fmt(evening, use24Hour = true, Locale.GERMANY))
        assertEquals("h:mm a", PlanTimeFormat.timePattern(Locale.GERMANY, use24Hour = false))
    }

    @Test
    fun dayPeriodGoesWhereTheLanguagePutsIt() {
        // \u4e2d\u6587\u9ed8\u8ba4 24 \u5c0f\u65f6\u5236:\u6362\u6210 12 \u5c0f\u65f6\u5236\u65f6\u300c\u4e0a\u5348\u300d\u5728\u524d
        assertEquals("21:30", fmt(LocalTime.of(21, 30), use24Hour = true, Locale.SIMPLIFIED_CHINESE))
        assertEquals("\u4e0a\u53489:05", fmt(LocalTime.of(9, 5), use24Hour = false, Locale.SIMPLIFIED_CHINESE))
        assertTrue(PlanTimeFormat.dayPeriodFirst(Locale.SIMPLIFIED_CHINESE))
        // \u97e9\u8bed\u672c\u8eab\u5c31\u662f\u300c오전 9:05\u300d;24 \u5c0f\u65f6\u5236\u65f6\u53bb\u6389\u4e0a\u5348/\u4e0b\u5348\u548c\u591a\u51fa\u6765\u7684\u7a7a\u683c
        assertEquals("09:05", fmt(LocalTime.of(9, 5), use24Hour = true, Locale.KOREA))
        assertTrue(PlanTimeFormat.dayPeriodFirst(Locale.KOREA))
        assertFalse(PlanTimeFormat.dayPeriodFirst(Locale.US))
        assertEquals(listOf("\u4e0a\u5348", "\u4e0b\u5348"), PlanTimeFormat.amPm(Locale.SIMPLIFIED_CHINESE))
    }

    @Test
    fun keepsQuotedLiteralsWhenChangingTheHourCycle() {
        // \u52a0\u62ff\u5927\u6cd5\u8bed\u5199\u300c21 h 30\u300d,\u5f15\u53f7\u91cc\u7684 h \u662f\u5b57\u9762\u6587\u5b57,\u4e0d\u80fd\u5f53\u6210\u5c0f\u65f6\u5b57\u6bb5\u6362\u6389
        val pattern24 = PlanTimeFormat.timePattern(Locale.CANADA_FRENCH, use24Hour = true)
        val pattern12 = PlanTimeFormat.timePattern(Locale.CANADA_FRENCH, use24Hour = false)
        if ("'h'" in pattern24) {
            assertTrue(pattern12, "'h'" in pattern12)
            assertEquals("21 h 30", fmt(LocalTime.of(21, 30), use24Hour = true, Locale.CANADA_FRENCH))
        }
        assertTrue(pattern12, pattern12.replace("'h'", "").contains('a'))
        assertFalse(pattern24, pattern24.replace("'h'", "").contains('a'))
    }

    @Test
    fun formatsFriendlyDateAndSplitsDurations() {
        val today = LocalDate.of(2026, 11, 25)
        assertEquals("Today", PlanTimeFormat.formatFriendlyDate(today, today, "Today", "Tomorrow", Locale.US))
        assertEquals("Tomorrow", PlanTimeFormat.formatFriendlyDate(today.plusDays(1), today, "Today", "Tomorrow", Locale.US))
        assertTrue(PlanTimeFormat.formatFriendlyDate(today.plusDays(5), today, "Today", "Tomorrow", Locale.US).contains("30"))
        assertEquals(DurationParts(0, 0, 15), PlanTimeFormat.durationParts(15 * 60_000L))
        assertEquals(DurationParts(0, 2, 30), PlanTimeFormat.durationParts(150 * 60_000L))
        // \u4e0d\u8db3\u4e00\u5206\u949f\u5411\u4e0a\u53d6\u6574;\u6ee1\u4e00\u5929\u540e\u53ea\u5199\u5929\u548c\u5c0f\u65f6
        assertEquals(DurationParts(0, 0, 1), PlanTimeFormat.durationParts(1_000L))
        assertEquals(DurationParts(1, 2, 0), PlanTimeFormat.durationParts(26 * 3_600_000L + 59 * 60_000L))
        assertEquals(DurationParts(0, 0, 0), PlanTimeFormat.durationParts(-5_000L))
    }

    @Test
    fun indexesOnlyRegionalZonesAndSearchesByCityNameOrOffset() {
        val now = Instant.parse("2026-01-15T12:00:00Z")
        val index = PlanTimeFormat.zoneIndex(Locale.US, now, cityName = { id -> if (id == "Asia/Shanghai") "\u4e0a\u6d77" else null })
        assertFalse(index.any { it.id.startsWith("Etc/") || it.id.startsWith("SystemV/") || it.id.startsWith("US/") })
        assertTrue(index.any { it.id == "UTC" })
        // \u6309\u504f\u79fb\u6392
        assertEquals(index.map { it.offsetSeconds }.sorted(), index.map { it.offsetSeconds })

        assertTrue(PlanTimeFormat.searchZones(index, "tokyo", "UTC").any { it.id == "Asia/Tokyo" })
        assertTrue(PlanTimeFormat.searchZones(index, "new york", "UTC").any { it.id == "America/New_York" })
        assertEquals("Asia/Shanghai", PlanTimeFormat.searchZones(index, "\u4e0a\u6d77", "UTC").single().id)
        for (q in listOf("+8", "GMT+8", "utc+8", "+08:00")) {
            val hits = PlanTimeFormat.searchZones(index, q, "UTC")
            assertTrue(q, hits.any { it.id == "Asia/Shanghai" })
            assertTrue(q, hits.all { it.offsetSeconds == 8 * 3600 })
        }
        assertTrue(PlanTimeFormat.searchZones(index, "-5", "UTC").any { it.id == "America/New_York" })
        // \u534a\u5c0f\u65f6\u504f\u79fb
        assertTrue(PlanTimeFormat.searchZones(index, "+5:30", "UTC").any { it.id == "Asia/Kolkata" })

        val all = PlanTimeFormat.searchZones(index, "", "Europe/London")
        assertEquals("Europe/London", all.first().id)
        assertEquals(index.size, all.size)
        assertEquals("GMT", PlanTimeFormat.zoneOffsetLabel(ZoneId.of("UTC"), now))
    }

    @Test
    fun offsetsFollowDaylightSavingAtTheGivenInstant() {
        val winter = PlanTimeFormat.zoneIndex(Locale.US, Instant.parse("2026-01-15T12:00:00Z")).first { it.id == "America/New_York" }
        val summer = PlanTimeFormat.zoneIndex(Locale.US, Instant.parse("2026-07-15T12:00:00Z")).first { it.id == "America/New_York" }
        assertEquals("GMT-05:00", winter.offsetLabel)
        assertEquals("GMT-04:00", summer.offsetLabel)
    }
}
