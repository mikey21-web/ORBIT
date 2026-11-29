package com.orbit.assistant.chat.ui


import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.chat.Project
import com.orbit.assistant.i18n.trPlural

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.orbit.assistant.chat.ConversationHit
import com.orbit.assistant.chat.ConversationSummary
import com.orbit.assistant.settings.Prerequisites
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as DateTextStyle
import java.time.temporal.TemporalAdjusters
import com.orbit.assistant.i18n.uiLocale

/** \u4fa7\u680f\u91cc\u7684\u4e00\u6761\u5bf9\u8bdd\u3002[id] \u4e3a null \u662f\u8fd8\u6ca1\u5b58\u8fdb\u5bf9\u8bdd\u5217\u8868\u7684\u5f53\u524d\u5bf9\u8bdd\u3002 */
data class DrawerConversation(
    val id: String?,
    val title: String,
    val subtitle: String,
    val running: Boolean,
    val current: Boolean,
    val enabled: Boolean,
    /** \u6700\u540e\u6539\u52a8\u7684\u65f6\u95f4(\u5199\u5728\u6807\u9898\u53f3\u8fb9);\u8fd8\u6ca1\u5b58\u8fdb\u5bf9\u8bdd\u5217\u8868\u7684\u4e3a\u7a7a\u3002 */
    val time: String = "",
    /** \u7f6e\u9876\u4e86:\u6807\u9898\u524d\u4e00\u4e2a\u5c0f\u56fe\u9489,\u957f\u6309\u83dc\u5355\u91cc\u662f\u300c\u53d6\u6d88\u7f6e\u9876\u300d\u3002 */
    val pinned: Boolean = false,
    /** \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u5f00\u59cb\u7684\u5bf9\u8bdd:\u90a3\u4e2a\u7f51\u7ad9(\u4e3b\u673a\u540d),\u6807\u9898\u540e\u9762\u4e00\u4e2a\u300c\u7f51\u9875\u300d\u5c0f\u6807\u7b7e;\u4e0d\u662f\u4e3a null\u3002 */
    val site: String? = null,
    /** \u4ece\u53e6\u4e00\u4e2a\u5bf9\u8bdd\u5206\u652f\u51fa\u6765\u7684:\u6807\u9898\u524d\u4e00\u4e2a\u5c0f\u5206\u652f\u56fe\u6807\u3002 */
    val branch: Boolean = false,
    /** \u5f52\u6863\u4e86:\u6807\u9898\u524d\u4e00\u4e2a\u5c0f\u76d2\u5b50\u56fe\u6807,\u957f\u6309\u83dc\u5355\u91cc\u662f\u300c\u53d6\u6d88\u5f52\u6863\u300d\u3002 */
    val archived: Boolean = false,
    /** \u5df2\u7ecf\u5b58\u8fdb\u5bf9\u8bdd\u5217\u8868(\u6709\u5bf9\u8bdd\u6587\u4ef6);\u8fd8\u6ca1\u8bf4\u8fc7\u8bdd\u7684\u8349\u7a3f\u4e3a false,\u4e0d\u80fd\u5f52\u6863\u3002 */
    val saved: Boolean = true,
    /** \u5f52\u6863\u7684\u65f6\u95f4;\u5f52\u6863\u89c6\u56fe\u91cc\u6309\u5b83\u5206\u7ec4\u3001\u7b97\u300c\u5f52\u6863\u4e8e\u51e0\u5929\u524d\u300d\u3002 */
    val archivedAt: Long? = null,
    /** \u641c\u7d22\u7ed3\u679c\u547d\u4e2d\u4e86\u6b63\u6587:\u6253\u5f00\u5bf9\u8bdd\u540e\u8df3\u5230\u8fd9\u6761\u6d88\u606f;\u53ea\u6709\u6807\u9898\u547d\u4e2d\u65f6\u4e3a null\u3002 */
    val target: ChatTarget? = null,
    /** \u6240\u5c5e\u9879\u76ee\u5206\u7ec4 id;\u672a\u5f52\u5c5e\u9879\u76ee\u65f6\u4e3a null\u3002 */
    val projectId: String? = null,
    /** \u6240\u5c5e\u9879\u76ee\u5206\u7ec4\u540d\u79f0(\u7528\u4e8e\u5728\u5df2\u5f52\u6863\u3001\u641c\u7d22\u548c\u8fdb\u884c\u4e2d\u5217\u8868\u91cc\u76f4\u63a5\u6807\u660e\u5f52\u5c5e)\u3002 */
    val projectName: String? = null,
)

/** \u4e00\u6b21\u6279\u91cf\u5f52\u6863\u7684\u7ed3\u679c:\u5f52\u6863\u4e86\u51e0\u4e2a\u3001\u51e0\u4e2a\u56e0\u4e3a\u5728\u8dd1\u4efb\u52a1\u6216\u662f\u5f53\u524d\u5bf9\u8bdd\u6ca1\u52a8\u3002 */
data class ArchiveBatch(val archived: Int, val skipped: Int)

/** \u521a\u5f52\u6863\u7684\u90a3\u4e00\u6761:\u5e95\u90e8\u7ed9\u51e0\u79d2\u949f\u7684\u300c\u64a4\u9500\u300d\u3002 */
data class ArchiveUndo(val id: String, val title: String)

/** \u5f52\u6863\u89c6\u56fe\u91cc\u7684\u65f6\u95f4\u6bb5:\u672c\u5468\u5f52\u6863\u7684\u3001\u672c\u6708\u65e9\u4e9b\u65f6\u5019\u7684\u3001\u66f4\u65e9\u7684\u3002 */
enum class ArchivePeriod { ThisWeek, ThisMonth, Earlier }

/** \u5f52\u6863\u89c6\u56fe\u91cc\u7684\u4e00\u7ec4\u3002[rows] \u4fdd\u6301\u4f20\u8fdb\u6765\u7684\u987a\u5e8f(\u6309\u5f52\u6863\u65f6\u95f4\u5012\u5e8f)\u3002 */
data class ArchiveGroup(val period: ArchivePeriod, val rows: List<DrawerConversation>)

/** \u4fa7\u680f\u91cc\u7684\u4e00\u4e2a\u9879\u76ee\u5206\u7ec4\u53ca\u5176\u6210\u5458\u5bf9\u8bdd\u3002 */
data class DrawerProjectGroup(val project: Project, val rows: List<DrawerConversation>)

/** \u4fa7\u680f\u91cc\u7684\u5bf9\u8bdd\u5206\u6bb5:\u8fdb\u884c\u4e2d\u3001\u9879\u76ee\u5206\u7ec4\u3001\u7f6e\u9876\u3001\u6700\u8fd1\u3002 */
data class DrawerSections(
    val running: List<DrawerConversation>,
    val recent: List<DrawerConversation>,
    val pinned: List<DrawerConversation> = emptyList(),
    val projects: List<DrawerProjectGroup> = emptyList(),
)

/** \u591a\u9009\u80fd\u52fe\u7684\u5bf9\u8bdd:\u666e\u901a\u4fa7\u680f\u662f\u6b64\u523b\u5217\u51fa\u6765\u7684;\u5f52\u6863\u89c6\u56fe\u91cc\u662f\u6536\u8d77\u6765\u7684\u90a3\u4e9b\u3002\u6ca1\u6709\u7f16\u53f7\u7684\u884c\u52fe\u4e0d\u4e86\u3002 */
fun drawerSelectableIds(
    sections: DrawerSections,
    archived: List<DrawerConversation>,
    archivedView: Boolean,
): Set<String> =
    if (archivedView) archived.mapNotNull { it.id }.toSet()
    else (sections.running + sections.pinned + sections.recent + sections.projects.flatMap { it.rows }).mapNotNull { it.id }.toSet()

/** \u641c\u7d22\u5019\u9009:\u5220\u6389\u7684\u5f53\u573a\u4e0d\u641c;\u518d\u6309\u5f52\u6863\u72b6\u6001\u7b5b,\u5168\u90e8\u65f6\u5f52\u6863\u7684\u4e5f\u641c(\u7ed3\u679c\u884c\u5e26\u5f52\u6863\u6807\u8bb0)\u3002 */
internal fun drawerSearchCandidates(
    all: List<ConversationSummary>,
    deleted: Set<String>,
    filter: SearchArchiveFilter,
): List<ConversationSummary> =
    all.asSequence()
        .filter { it.id !in deleted }
        .filter {
            when (filter) {
                SearchArchiveFilter.All -> true
                SearchArchiveFilter.Active -> it.archivedAt == null
                SearchArchiveFilter.Archived -> it.archivedAt != null
            }
        }
        .map { it.copy(title = ChatCopy.plainTitle(it.title)) }
        .toList()

/** \u641c\u7d22\u62ff\u5230\u7684\u539f\u59cb\u547d\u4e2d;\u663e\u793a\u524d\u518d\u6309\u6b64\u523b\u7684\u7f6e\u9876\u3001\u8fd0\u884c\u3001\u65f6\u95f4\u6362\u6210\u4fa7\u680f\u91cc\u7684\u884c\u3002 */
internal data class SearchOutcome(
    val query: String,
    val hits: List<ConversationHit>,
    val searching: Boolean,
    val truncated: Boolean = false,
)

/** \u5f53\u524d\u5bf9\u8bdd\u5728\u4fa7\u680f\u91cc\u7684\u6837\u5b50:\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u3001\u6807\u9898\u3001\u526f\u6807\u9898(\u5728\u505a\u4ec0\u4e48)\u3002 */
data class CurrentConversation(val id: String?, val running: Boolean, val title: String, val subtitle: String)

/**
 * \u4fa7\u680f\u7684\u4e09\u6bb5:\u300c\u8fdb\u884c\u4e2d\u300d\u662f\u5f53\u524d\u5bf9\u8bdd(\u6709\u4efb\u52a1\u65f6)\u548c\u522b\u7684\u6709\u4efb\u52a1\u5728\u8dd1\u7684\u5bf9\u8bdd;\u300c\u7f6e\u9876\u300d\u662f\u5176\u4f59\u7f6e\u9876\u4e86\u7684\u5bf9\u8bdd,\u6700\u8fd1\u7f6e\u9876\u7684\u5728\u524d;
 * \u300c\u6700\u8fd1\u300d\u662f\u5269\u4e0b\u7684\u5bf9\u8bdd,\u6700\u8fd1\u6539\u8fc7\u7684\u5728\u524d\u3002\u6bcf\u4e2a\u5bf9\u8bdd\u53ea\u51fa\u73b0\u5728\u4e00\u6bb5\u91cc:\u7f6e\u9876\u7684\u5bf9\u8bdd\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u5217\u5728\u8fdb\u884c\u4e2d(\u5e26\u56fe\u9489),\u8dd1\u5b8c\u56de\u5230\u7f6e\u9876\u3002
 * \u5f52\u6863\u7684\u5bf9\u8bdd\u4e0d\u8fdb\u7f6e\u9876\u548c\u6700\u8fd1,\u4f46\u4ecd\u7136\u5728\u8dd1\u4efb\u52a1\u65f6\u5217\u5728\u8fdb\u884c\u4e2d;\u5f53\u524d\u6b63\u5728\u770b\u7684\u90a3\u4e2a\u5373\u4f7f\u5f52\u6863\u4e86\u4e5f\u7559\u7740,\u65b9\u4fbf\u77e5\u9053\u81ea\u5df1\u5728\u54ea\u3002
 * [canSwitch] \u4e3a\u5047(\u4efb\u52a1\u8fdb\u884c\u4e2d\u3001\u6ca1\u5f00\u5e76\u884c)\u65f6\u53ea\u6709\u5f53\u524d\u5bf9\u8bdd\u53ef\u70b9\u3002
 */
fun drawerSections(
    all: List<ConversationSummary>,
    current: CurrentConversation,
    others: List<String>,
    otherTitle: (String) -> String?,
    canSwitch: Boolean,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    projects: List<Project> = emptyList(),
): DrawerSections {
    val byId = all.associateBy { it.id }
    val projectNames = projects.associate { it.id to it.name }
    fun timeOf(id: String?) = byId[id]?.takeIf { it.updatedAt != 0L }?.let { conversationTime(it.updatedAt, now, zone) }.orEmpty()
    fun pinned(id: String?) = byId[id]?.pinnedAt != null
    fun archived(id: String?) = byId[id]?.archivedAt != null
    fun saved(id: String?) = byId[id]?.updatedAt?.let { it != 0L } ?: false
    fun projectOf(id: String?) = byId[id]?.projectId?.takeIf { it in projectNames }
    val running = buildList {
        if (current.running) {
            val pid = projectOf(current.id)
            add(DrawerConversation(current.id, current.title.ifBlank { tr(R.string.chat_new) }, current.subtitle, true, true, true, time = timeOf(current.id), pinned = pinned(current.id), site = byId[current.id]?.page?.host, branch = byId[current.id]?.branchOf != null, archived = archived(current.id), saved = saved(current.id), projectId = pid, projectName = pid?.let(projectNames::get)))
        }
        others.filter { it != current.id }.distinct().forEach { id ->
            val title = (byId[id]?.title ?: otherTitle(id))?.let(ChatCopy::plainTitle)?.ifBlank { null } ?: tr(R.string.drawer_running_task)
            val pid = projectOf(id)
            add(DrawerConversation(id, title, tr(R.string.drawer_running), running = true, current = false, enabled = canSwitch, time = timeOf(id), pinned = pinned(id), site = byId[id]?.page?.host, branch = byId[id]?.branchOf != null, archived = archived(id), saved = saved(id), projectId = pid, projectName = pid?.let(projectNames::get)))
        }
    }
    val runningIds = running.mapNotNull { it.id }.toSet()
    fun entry(s: ConversationSummary): DrawerConversation =
        drawerEntry(s, current.id, canSwitch, running = s.id in runningIds, time = timeOf(s.id), projectName = s.projectId?.let(projectNames::get))
    // \u5f52\u6863\u7684\u5bf9\u8bdd\u4e0d\u5728\u4e3b\u5217\u8868\u91cc;\u5f53\u524d\u6b63\u5728\u770b\u7684\u90a3\u4e2a\u4f8b\u5916,\u4e0d\u7136\u6253\u5f00\u5f52\u6863\u5bf9\u8bdd\u540e\u4e0d\u77e5\u9053\u81ea\u5df1\u5728\u54ea
    val rest = all.filter { it.id !in runningIds && (it.archivedAt == null || it.id == current.id) }
    val grouped = rest.filter { it.projectId != null && it.projectId in projectNames }.groupBy { it.projectId!! }
    val projectGroups = projects.map { project ->
        val rows = grouped[project.id].orEmpty()
            .sortedWith(compareByDescending<ConversationSummary> { it.pinnedAt != null }.thenByDescending { it.pinnedAt ?: 0L }.thenByDescending { it.updatedAt })
            .map(::entry)
        DrawerProjectGroup(project, rows)
    }
    val standalone = rest.filter { it.projectId == null || it.projectId !in projectNames }
    val pinnedRows = standalone.filter { it.pinnedAt != null }.sortedByDescending { it.pinnedAt }.map(::entry)
    val recent = standalone.asSequence().filter { it.pinnedAt == null }.take(MAX_RECENT).map(::entry).toList()
    return DrawerSections(running, recent, pinnedRows, projectGroups)
}

/** \u4e00\u6761\u5bf9\u8bdd\u5728\u4fa7\u680f\u91cc\u7684\u6837\u5b50:\u4fa7\u680f\u5217\u8868\u548c\u641c\u7d22\u7ed3\u679c\u5171\u7528\uff0c\u514d\u5f97\u4e24\u5904\u89c4\u5219\u8d70\u5c94\u3002 */
internal fun drawerEntry(
    s: ConversationSummary,
    currentId: String?,
    canSwitch: Boolean,
    running: Boolean,
    time: String,
    subtitle: String = "",
    target: ChatTarget? = null,
    projectName: String? = null,
): DrawerConversation {
    val isCurrent = s.id == currentId
    return DrawerConversation(
        s.id, ChatCopy.plainTitle(s.title), subtitle, running, isCurrent, canSwitch || isCurrent, time,
        pinned = s.pinnedAt != null, site = s.page?.host, branch = s.branchOf != null,
        archived = s.archivedAt != null, saved = s.updatedAt != 0L, archivedAt = s.archivedAt, target = target,
        projectId = s.projectId, projectName = projectName,
    )
}

/** \u5bf9\u8bdd\u7684\u65f6\u95f4:\u4eca\u5929\u5199\u65f6\u523b,\u6628\u5929\u5199\u300c\u6628\u5929\u300d,\u4e00\u5468\u5185\u5199\u661f\u671f\u51e0,\u4eca\u5e74\u5199\u51e0\u6708\u51e0\u65e5,\u66f4\u65e9\u5e26\u5e74\u4efd\u3002 */
fun conversationTime(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = Instant.ofEpochMilli(at).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day: LocalDate = t.toLocalDate()
    val days = today.toEpochDay() - day.toEpochDay()
    return when {
        days <= 0L -> "%d:%02d".format(t.hour, t.minute)
        days == 1L -> tr(R.string.drawer_yesterday)
        days < 7L -> t.dayOfWeek.getDisplayName(DateTextStyle.SHORT, uiLocale())
        day.year == today.year -> tr(R.string.date_month_day, day.monthValue, day.month.getDisplayName(DateTextStyle.SHORT, uiLocale()), day.dayOfMonth)
        else -> tr(R.string.date_year_month_day, day.year, day.monthValue, day.month.getDisplayName(DateTextStyle.SHORT, uiLocale()), day.dayOfMonth)
    }
}

/** \u5f52\u6863\u7684\u65f6\u95f4\u843d\u5728\u54ea\u4e00\u6bb5:\u672c\u5468(\u5468\u4e00\u8d77\u7b97)\u3001\u672c\u6708\u65e9\u4e9b\u65f6\u5019\u3001\u66f4\u65e9\u3002 */
fun archivePeriod(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): ArchivePeriod {
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return when {
        !day.isBefore(weekStart) -> ArchivePeriod.ThisWeek
        day.year == today.year && day.month == today.month -> ArchivePeriod.ThisMonth
        else -> ArchivePeriod.Earlier
    }
}

/** \u5f52\u6863\u89c6\u56fe\u6309\u65f6\u95f4\u6bb5\u5206\u7ec4;\u6ca1\u8bb0\u5f52\u6863\u65f6\u95f4\u7684\u5f52\u5230\u300c\u66f4\u65e9\u300d,\u4e0d\u4f1a\u6f0f\u6389\u3002\u7a7a\u7ec4\u4e0d\u51fa\u73b0\u3002 */
fun archiveGroups(
    rows: List<DrawerConversation>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<ArchiveGroup> =
    ArchivePeriod.values().mapNotNull { period ->
        val group = rows.filter {
            (it.archivedAt?.let { at -> archivePeriod(at, now, zone) } ?: ArchivePeriod.Earlier) == period
        }
        if (group.isEmpty()) null else ArchiveGroup(period, group)
    }

/** \u5206\u7ec4\u6807\u9898:\u672c\u5468 / \u672c\u6708 / \u66f4\u65e9\u3002 */
fun archivePeriodLabel(period: ArchivePeriod): String = tr(
    when (period) {
        ArchivePeriod.ThisWeek -> R.string.drawer_archive_this_week
        ArchivePeriod.ThisMonth -> R.string.drawer_archive_this_month
        ArchivePeriod.Earlier -> R.string.drawer_archive_earlier
    }
)

/** \u300c\u5f52\u6863\u4e8e 3 \u5929\u524d\u300d;\u5f53\u5929\u5f52\u6863\u7684\u8bf4\u300c\u4eca\u5929\u5f52\u6863\u300d\u3002 */
fun archivedAgo(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val days = (today.toEpochDay() - day.toEpochDay()).coerceAtLeast(0L).toInt()
    return if (days == 0) tr(R.string.drawer_archived_today)
    else trPlural(R.plurals.drawer_archived_days_ago, days, days)
}

/** \u4fa7\u680f\u9876\u4e0a Orbit \u540d\u5b57\u4e0b\u9762\u90a3\u884c\u72b6\u6001,\u548c\u5b83\u662f\u4e0d\u662f\u597d\u7684(\u7eff\u70b9)\u8fd8\u662f\u8981\u5904\u7406(\u6a59\u70b9)\u3002 */
fun readiness(check: Prerequisites.Check): Pair<String, Boolean> = when {
    !check.canStartTask -> tr(R.string.chat_cannot_start) to false
    !check.phoneReady -> tr(R.string.drawer_phone_not_ready) to false
    else -> tr(R.string.all_ready) to true
}

private const val MAX_RECENT = 50
