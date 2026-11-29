package com.orbit.assistant.browser

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * \u300c\u6700\u8fd1\u6253\u5f00\u300d\u7684\u4e00\u884c:\u641c\u7d22\u5199\u6210\u300c\u641c\u7d22\uff1a<\u8bcd>\u300d(\u526f\u6807\u9898\u662f\u7528\u7684\u641c\u7d22\u5f15\u64ce),\u7f51\u9875\u662f\u6807\u9898(\u8bfb\u4e0d\u5230\u65f6\u7528\u7f51\u7ad9\u540d)\u548c\u7f51\u7ad9\u540d\u3002
 * [host] \u662f\u7f51\u9875\u7684\u4e3b\u673a\u540d(\u753b\u56fe\u6807\u7528),\u641c\u7d22\u4e3a null\u3002
 */
data class RecentItem(val url: String, val title: String, val subtitle: String, val host: String?, val search: Boolean, val openedAtMs: Long)

/** \u8f93\u5165\u65f6\u4e0b\u9762\u7684\u4e00\u6761\u8054\u60f3:[search] \u4e3a\u771f\u662f\u7528\u5f53\u524d\u641c\u7d22\u5f15\u64ce\u641c\u8f93\u5165\u7684\u8fd9\u53e5,\u5426\u5219\u6253\u5f00 [url]\u3002 */
data class Suggestion(val title: String, val subtitle: String, val url: String, val search: Boolean, val host: String?)

/** \u8d77\u59cb\u9875\u4e0a\u7684\u6392\u6cd5:\u6700\u8fd1\u6253\u5f00\u3001\u8f93\u5165\u8054\u60f3\u3001\u76f8\u5bf9\u65f6\u95f4\u3002\u90fd\u662f\u7eaf\u51fd\u6570,\u540d\u5b57\u7531\u8c03\u7528\u65b9\u6309\u4e3b\u673a\u540d\u7ed9(\u89c1 [SiteLooks.face])\u3002 */
object StartPageModel {
    val RECENT_SOURCE: String get() = tr(R.string.browser_recent_source)
    /** \u8054\u60f3\u91cc\u6700\u8fd1\u6253\u5f00\u7684\u81f3\u591a\u51e0\u6761\u3002 */
    const val MAX_RECENT_SUGGESTIONS = 5

    /** \u6700\u8fd1\u6253\u5f00\u6392\u6210\u884c:\u540c\u4e00\u7f51\u5740(\u4e0d\u8ba1 # \u540e\u9762)\u53ea\u7559\u6700\u8fd1\u7684\u4e00\u6761,\u6700\u8fd1\u7684\u5728\u524d\u3002 */
    fun recentRows(
        pages: List<RecentPage>,
        nameOf: (String) -> String,
        engines: List<SearchEngineSpec> = SearchEngine.entries,
    ): List<RecentItem> {
        val seen = HashSet<String>()
        return pages.sortedByDescending { it.openedAtMs }.filter { seen.add(it.url.trim().substringBefore('#')) }.map { p ->
            val match = SearchEngineSpec.match(p.url, engines)
            if (match != null) {
                RecentItem(p.url, tr(R.string.browser_search_colon, match.second), match.first.displayName, null, true, p.openedAtMs)
            } else {
                val host = WebUrlPolicy.host(p.url)
                val site = host?.let(nameOf) ?: p.url
                RecentItem(p.url, p.title.ifBlank { site }, site, host, false, p.openedAtMs)
            }
        }
    }

    /**
     * \u8f93\u5165\u65f6\u7684\u8054\u60f3:\u7b2c\u4e00\u6761\u662f\u8fd9\u53e5\u8bdd\u672c\u8eab——\u50cf\u7f51\u5740\u7684\u6253\u5f00\u5b83,\u5176\u4f59\u7528 [engine] \u641c;\u540e\u9762\u662f\u6700\u8fd1\u6253\u5f00\u91cc\u6807\u9898\u6216\u7f51\u5740\u5305\u542b\u8fd9\u53e5\u8bdd\u7684(\u4e0d\u5206\u5927\u5c0f\u5199)\u3002
     * \u7a7a\u8f93\u5165\u6ca1\u6709\u8054\u60f3\u3002
     */
    fun suggestions(input: String, recent: List<RecentItem>, engine: SearchEngineSpec = SearchEngine.Bing): List<Suggestion> {
        val q = input.trim()
        if (q.isEmpty()) return emptyList()
        val target = AddressInput.resolve(q, engine) ?: return emptyList()
        val first = if (engine.queryOf(target) != null) Suggestion(tr(R.string.browser_search_q, q), engine.displayName, target, true, null)
        else Suggestion(q, tr(R.string.browser_open_url), target, false, WebUrlPolicy.host(target))
        val hits = recent.filter { it.title.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true) }
            .filter { it.url != target }
            .take(MAX_RECENT_SUGGESTIONS)
            .map { Suggestion(it.title, RECENT_SOURCE, it.url, false, it.host) }
        return listOf(first) + hits
    }

    /** \u76f8\u5bf9\u65f6\u95f4:\u300c\u521a\u521a\u300d\u300c10 \u5206\u949f\u524d\u300d\u300c\u4eca\u5929 11:20\u300d\u300c\u6628\u5929\u300d\u300c10 \u6708 21 \u65e5\u300d,\u4e0d\u5728\u4eca\u5e74\u7684\u5e26\u5e74\u4efd\u3002 */
    fun relativeTime(atMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val diff = nowMs - atMs
        if (diff in 0 until 60_000) return tr(R.string.browser_just_now)
        if (diff in 60_000 until 3_600_000) return trPlural(R.plurals.browser_minutes_ago, (diff / 60_000).toInt())
        val then = Instant.ofEpochMilli(atMs).atZone(zone)
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val days = ChronoUnit.DAYS.between(then.toLocalDate(), now.toLocalDate())
        return when {
            days == 0L -> tr(R.string.browser_today_at, "%02d:%02d".format(then.hour, then.minute))
            days == 1L -> tr(R.string.drawer_yesterday)
            then.year == now.year -> tr(R.string.date_month_day, then.monthValue, then.month.getDisplayName(java.time.format.TextStyle.SHORT, uiLocale()), then.dayOfMonth)
            else -> tr(R.string.date_year_month_day, then.year, then.monthValue, then.month.getDisplayName(java.time.format.TextStyle.SHORT, uiLocale()), then.dayOfMonth)
        }
    }
}
