package com.orbit.assistant.task.ui

import java.text.DateFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

data class Time12Hour(val hour12: Int, val minute: Int, val isPm: Boolean)

/** \u8ddd\u79bb\u4e0b\u4e00\u6b21\u8fd8\u6709\u591a\u4e45,\u62c6\u6210\u5929\u3001\u5c0f\u65f6\u3001\u5206\u949f(\u5206\u949f\u5411\u4e0a\u53d6\u6574;\u6ee1\u4e00\u5929\u540e\u4e0d\u518d\u5199\u5206\u949f),\u7531\u754c\u9762\u6309\u8bed\u8a00\u62fc\u6210\u6587\u5b57\u3002 */
data class DurationParts(val days: Long, val hours: Long, val minutes: Long)

/**
 * \u65f6\u533a\u9009\u62e9\u5668\u91cc\u7684\u4e00\u9879\u3002[city] \u662f\u672c\u5730\u5316\u7684\u4ee3\u8868\u57ce\u5e02(\u53d6\u4e0d\u5230\u65f6\u7528\u7f16\u53f7\u91cc\u7684\u5730\u540d),[displayName] \u662f\u672c\u5730\u5316\u7684\u65f6\u533a\u540d,
 * [offsetLabel] \u6309\u5efa\u7d22\u5f15\u90a3\u4e00\u523b\u7b97(\u590f\u4ee4\u65f6\u671f\u95f4\u5c31\u662f\u590f\u4ee4\u65f6\u7684\u504f\u79fb)\u3002
 */
data class ZoneEntry(
    val id: String,
    val city: String,
    val displayName: String,
    val offsetLabel: String,
    val offsetSeconds: Int,
) {
    internal val haystack: String =
        listOf(id, id.replace('_', ' '), city, displayName, offsetLabel)
            .joinToString("\u0000").lowercase(Locale.ROOT)
}

/**
 * \u8ba1\u5212\u7f16\u8f91\u5668\u4e0e\u8ba1\u5212\u9875\u5171\u7528\u7684\u65f6\u95f4\u663e\u793a\u3002\u53ea\u7ba1\u663e\u793a,\u5b58\u50a8\u683c\u5f0f\u4e0d\u53d8(\u949f\u70b9\u4ecd\u662f `HH:mm`)\u3002
 * 12/24 \u5c0f\u65f6\u5236\u7531\u8c03\u7528\u65b9\u6309\u7cfb\u7edf\u8bbe\u7f6e\u4f20\u5165;\u949f\u70b9\u683c\u5f0f\u53d6\u754c\u9762\u8bed\u8a00\u7684\u77ed\u65f6\u95f4\u683c\u5f0f\u518d\u6362\u6210\u8981\u7684\u5c0f\u65f6\u5236,\u4e0a\u5348/\u4e0b\u5348\u653e\u54ea\u8fb9\u8ddf\u8bed\u8a00\u8d70\u3002
 */
internal object PlanTimeFormat {
    fun to12Hour(time: LocalTime): Time12Hour {
        val raw = time.hour % 12
        return Time12Hour(hour12 = if (raw == 0) 12 else raw, minute = time.minute, isPm = time.hour >= 12)
    }

    fun from12Hour(hour12: Int, minute: Int, isPm: Boolean): LocalTime {
        require(hour12 in 1..12) { "hour12 must be 1..12, got $hour12" }
        require(minute in 0..59) { "minute must be 0..59, got $minute" }
        return LocalTime.of(hour12 % 12 + if (isPm) 12 else 0, minute)
    }

    /** [locale] \u7684\u949f\u70b9\u683c\u5f0f,\u6362\u6210 [use24Hour] \u8981\u7684\u5c0f\u65f6\u5236;\u5f15\u53f7\u91cc\u7684\u5b57\u9762\u6587\u5b57(\u5982\u52a0\u62ff\u5927\u6cd5\u8bed\u7684 'h')\u539f\u6837\u4fdd\u7559\u3002 */
    fun timePattern(locale: Locale, use24Hour: Boolean): String {
        val base = DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale)
        val hasDayPeriod = unquoted(base).any { it in DAY_PERIOD }
        val out = StringBuilder()
        var quoted = false
        var i = 0
        while (i < base.length) {
            val ch = base[i]
            if (ch == '\'') {
                quoted = !quoted
                out.append(ch)
                i++
                continue
            }
            if (quoted) {
                out.append(ch)
                i++
                continue
            }
            var j = i
            while (j < base.length && base[j] == ch) j++
            when (ch) {
                in HOURS -> out.append(
                    when {
                        use24Hour -> "HH"
                        (ch == 'h' || ch == 'K') && j - i >= 2 -> "hh"
                        else -> "h"
                    },
                )
                in DAY_PERIOD -> if (!use24Hour) out.append('a')
                else -> out.append(base, i, j)
            }
            i = j
        }
        val pattern = out.toString().trim { it.isWhitespace() || Character.isSpaceChar(it) }
        return when {
            use24Hour || hasDayPeriod -> pattern
            dayPeriodLeads(locale) -> "a$pattern"
            else -> "$pattern a"
        }
    }

    fun formatTime(time: LocalTime, use24Hour: Boolean, locale: Locale): String =
        DateTimeFormatter.ofPattern(timePattern(locale, use24Hour), locale).format(time)

    /** 12 \u5c0f\u65f6\u5236\u4e0b,\u8fd9\u79cd\u8bed\u8a00\u628a\u4e0a\u5348/\u4e0b\u5348\u5199\u5728\u5c0f\u65f6\u524d\u9762(\u9009\u62e9\u5668\u636e\u6b64\u6392\u6eda\u8f6e)\u3002 */
    fun dayPeriodFirst(locale: Locale): Boolean {
        val p = unquoted(timePattern(locale, use24Hour = false))
        val a = p.indexOf('a')
        return a >= 0 && a < p.indexOf('h')
    }

    /** \u672c\u5730\u5316\u7684\u300c\u4e0a\u5348\u300d\u300c\u4e0b\u5348\u300d,\u4e0b\u6807 0 \u662f\u4e0a\u5348\u3002 */
    fun amPm(locale: Locale): List<String> = DateFormatSymbols.getInstance(locale).amPmStrings.toList()

    fun formatFriendlyDate(date: LocalDate, today: LocalDate, todayLabel: String, tomorrowLabel: String, locale: Locale): String =
        when (date) {
            today -> todayLabel
            today.plusDays(1) -> tomorrowLabel
            else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
        }

    fun durationParts(deltaMs: Long): DurationParts {
        val totalMinutes = (deltaMs.coerceAtLeast(0L) + 59_999L) / 60_000L
        val days = totalMinutes / (24 * 60)
        val hours = totalMinutes / 60 % 24
        return DurationParts(days, hours, if (days > 0) 0 else totalMinutes % 60)
    }

    fun zoneOffsetLabel(zoneId: ZoneId, now: Instant = Instant.now()): String {
        val offset = zoneId.rules.getOffset(now)
        return if (offset.totalSeconds == 0) "GMT" else "GMT$offset"
    }

    /**
     * \u9009\u62e9\u5668\u91cc\u53ef\u9009\u7684\u65f6\u533a:\u5730\u7406\u533a\u57df\u4e0b\u7684 IANA \u7f16\u53f7\u548c UTC,\u4e0d\u5217 Etc/\u3001SystemV/\u3001US/ \u8fd9\u7c7b\u522b\u540d;\u6309\u6b64\u523b\u504f\u79fb\u3001\u518d\u6309\u57ce\u5e02\u6392\u3002
     * \u57ce\u5e02\u540d\u7531 [cityName] \u7ed9(\u5b89\u5353\u4e0a\u7528 ICU \u7684\u672c\u5730\u5316\u57ce\u5e02\u540d);\u6574\u4efd\u5728\u540e\u53f0\u7ebf\u7a0b\u5efa\u4e00\u6b21,\u641c\u7d22\u53ea\u5728\u8fd9\u4efd\u91cc\u7b5b\u3002
     */
    fun zoneIndex(
        locale: Locale,
        now: Instant = Instant.now(),
        availableIds: Set<String> = ZoneId.getAvailableZoneIds(),
        cityName: (String) -> String? = { null },
    ): List<ZoneEntry> = availableIds.asSequence()
        .filter { id -> id == "UTC" || REGIONS.any { id.startsWith(it) } }
        .mapNotNull { id -> runCatching { ZoneId.of(id) }.getOrNull() }
        .map { zone ->
            ZoneEntry(
                id = zone.id,
                city = cityName(zone.id)?.takeIf { it.isNotBlank() } ?: zone.id.substringAfterLast('/').replace('_', ' '),
                displayName = zone.getDisplayName(TextStyle.FULL, locale),
                offsetLabel = zoneOffsetLabel(zone, now),
                offsetSeconds = zone.rules.getOffset(now).totalSeconds,
            )
        }
        .sortedWith(compareBy<ZoneEntry> { it.offsetSeconds }.thenBy { it.city })
        .toList()

    /**
     * \u6309\u7f16\u53f7\u3001\u57ce\u5e02\u3001\u65f6\u533a\u540d\u7b5b;\u8f93\u5165\u7684\u662f\u504f\u79fb(\u300c+8\u300d\u300cGMT+8\u300d\u300cUTC+5:30\u300d\u300c+08:00\u300d)\u65f6\u6309\u504f\u79fb\u7cbe\u786e\u7b5b,
     * \u300c+1\u300d\u4e0d\u4f1a\u628a +10\u3001+11 \u4e5f\u5e26\u51fa\u6765\u3002\u5f53\u524d\u9009\u4e2d\u7684\u6392\u7b2c\u4e00\u3002
     */
    fun searchZones(index: List<ZoneEntry>, query: String, preferredZoneId: String): List<ZoneEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        val offset = parseOffsetQuery(q)
        val matched = when {
            q.isEmpty() -> index
            offset != null -> index.filter { it.offsetSeconds == offset }
            else -> index.filter { q in it.haystack }
        }
        val preferred = matched.firstOrNull { it.id == preferredZoneId } ?: return matched
        return listOf(preferred) + matched.filter { it !== preferred }
    }

    private val HOURS = setOf('h', 'H', 'k', 'K')
    private val DAY_PERIOD = setOf('a', 'b', 'B')
    private val REGIONS = listOf(
        "Africa/", "America/", "Antarctica/", "Arctic/", "Asia/", "Atlantic/", "Australia/", "Europe/", "Indian/", "Pacific/",
    )

    /** \u4e2d\u65e5\u97e9\u7684 12 \u5c0f\u65f6\u5236\u628a\u4e0a\u5348/\u4e0b\u5348\u5199\u5728\u524d\u9762(\u300c\u4e0a\u53489:05\u300d)\u3002\u53ea\u5728\u8fd9\u79cd\u8bed\u8a00\u9ed8\u8ba4 24 \u5c0f\u65f6\u5236\u3001\u8981\u8865\u4e0a\u5348/\u4e0b\u5348\u65f6\u7528\u3002 */
    private fun dayPeriodLeads(locale: Locale) = locale.language in setOf("zh", "ja", "ko")

    private val OFFSET_QUERY = Regex("""^(?:gmt|utc)?\s*([+-])\s*(\d{1,2})(?::?(\d{2}))?$""")

    /** \u300c+8\u300d\u300cgmt-5\u300d\u300cutc+5:30\u300d\u300c+0545\u300d→ \u504f\u79fb\u79d2\u6570;\u4e0d\u50cf\u504f\u79fb\u7684\u8fd4\u56de null\u3002 */
    internal fun parseOffsetQuery(query: String): Int? {
        val m = OFFSET_QUERY.matchEntire(query.trim().lowercase(Locale.ROOT)) ?: return null
        val hours = m.groupValues[2].toInt()
        val minutes = m.groupValues[3].ifEmpty { "0" }.toInt()
        if (hours > 18 || minutes > 59) return null
        val total = hours * 3600 + minutes * 60
        return if (m.groupValues[1] == "-") -total else total
    }

    private fun unquoted(pattern: String): String =
        pattern.split('\'').filterIndexed { i, _ -> i % 2 == 0 }.joinToString("")
}
