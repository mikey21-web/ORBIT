package com.orbit.assistant.chat.ui


import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import com.orbit.assistant.chat.DeleteBatch
import com.orbit.assistant.chat.Project
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape

import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.orbit.assistant.chat.ConversationSearch
import com.orbit.assistant.settings.Prerequisites
import androidx.compose.ui.geometry.Rect
import com.orbit.assistant.ui.components.OrbitLogo
import com.orbit.assistant.ui.components.lazyListScrollbar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.WordmarkWeight

/**
 * \u4fa7\u680f:\u4ece\u8d77\u59cb\u8fb9\u968f\u804a\u5929\u5361\u7247\u4e00\u8d77\u6ed1\u51fa\u3002\u9876\u90e8\u662f\u6807\u5fd7\u548c\u72b6\u6001;\u5bfc\u822a\u5165\u53e3;\u4e2d\u95f4\u662f\u8fdb\u884c\u4e2d(\u6bb5\u6807\u9898\u53f3\u8fb9\u8fdb\u300c\u540e\u53f0\u5c4f\u300d\u9875)\u548c\u6700\u8fd1\u7684\u5bf9\u8bdd;\u6700\u5e95\u4e0b\u8bbe\u7f6e\u548c\u5173\u4e8e\u5e76\u6392\u3002
 * \u6253\u5f00\u548c\u5173\u4e0a\u7531\u5916\u9762\u7684\u62bd\u5c49\u7ba1,\u8fd9\u91cc\u53ea\u6446\u5185\u5bb9,\u70b9\u4e86\u4ec0\u4e48\u4ea4\u7ed9\u56de\u8c03\u3002
 */
@Composable
fun ChatDrawer(
    check: Prerequisites.Check,
    sections: DrawerSections,
    canSwitch: Boolean,
    /** \u641c\u7d22\u6846\u91cc\u7684\u5b57;\u975e\u7a7a\u65f6\u4fa7\u680f\u8fdb\u5165\u641c\u7d22\u7ed3\u679c,\u5165\u53e3\u533a\u8ba9\u4f4d\u7ed9\u7ed3\u679c\u3002 */
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    /** \u5f53\u524d\u67e5\u8be2\u7684\u7ed3\u679c;\u8fd8\u6ca1\u641c\u5b8c\u65f6 [DrawerSearch.searching] \u4e3a\u771f\u3002 */
    search: DrawerSearch? = null,
    /** \u6709\u5bf9\u8bdd\u53ef\u641c\u65f6\u624d\u663e\u793a\u641c\u7d22\u6846\u3002 */
    canSearch: Boolean = false,
    /** \u641c\u7d22\u7ed3\u679c\u7684\u5f52\u6863\u7b5b\u9009:\u5168\u90e8 / \u53ea\u770b\u672a\u5f52\u6863 / \u53ea\u770b\u5df2\u5f52\u6863\u3002 */
    searchFilter: SearchArchiveFilter = SearchArchiveFilter.All,
    onSearchFilterChange: (SearchArchiveFilter) -> Unit = {},
    onNew: () -> Unit,
    onPersonal: () -> Unit = {},
    onPlans: () -> Unit = {},
    onMemory: () -> Unit = {},
    onBrowser: () -> Unit = {},
    onTeach: () -> Unit = {},
    onCalls: () -> Unit = {},
    onScreens: () -> Unit = {},
    onSettings: () -> Unit,
    onOpen: (DrawerConversation) -> Unit,
    onAbout: () -> Unit = {},
    /** \u6709\u65b0\u7248\u672c:\u300c\u5173\u4e8e Orbit\u300d\u5e26\u5c0f\u7ea2\u70b9\u3002 */
    aboutDot: Boolean = false,
    /** \u957f\u6309\u4e00\u6761\u5b58\u8fc7\u7684\u5bf9\u8bdd:\u5728\u5b83\u539f\u5730\u5f39\u51fa\u64cd\u4f5c\u83dc\u5355(\u7f6e\u9876\u3001\u6539\u540d\u3001\u5220\u9664);\u5e26\u4e0a\u90a3\u4e00\u884c\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f\u3002 */
    onActions: (DrawerConversation, Rect) -> Unit = { _, _ -> },
    /** \u591a\u9009\u6a21\u5f0f:\u6bcf\u884c\u5de6\u8fb9\u51fa\u73b0\u52fe\u9009\u6846,\u70b9\u4e00\u884c\u662f\u52fe\u9009;\u5e95\u90e8\u6362\u6210\u300c\u5df2\u9009 N \u6761 / \u5168\u9009 / \u5220\u9664\u300d\u3002 */
    selecting: Boolean = false,
    selected: Set<String> = emptySet(),
    onExitSelect: () -> Unit = {},
    onToggleSelect: (DrawerConversation) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    /** \u5f52\u6863\u89c6\u56fe\u91cc\u591a\u9009\u540e\u300c\u53d6\u6d88\u5f52\u6863\u300d;\u666e\u901a\u4fa7\u680f\u91cc\u7528\u4e0d\u5230\u3002 */
    onUnarchiveSelected: () -> Unit = {},
    /** \u666e\u901a\u4fa7\u680f\u91cc\u591a\u9009\u540e\u300c\u5f52\u6863\u300d;\u5f52\u6863\u89c6\u56fe\u91cc\u7528\u4e0d\u5230\u3002 */
    onArchiveSelected: () -> Unit = {},
    /** \u6279\u91cf\u5220\u9664\u7684\u8fdb\u5ea6\u548c\u7ed3\u679c;\u5728\u5e95\u90e8\u663e\u793a,\u5220\u5b8c\u8fc7\u51e0\u79d2\u7531\u5916\u9762\u6e05\u6389\u3002 */
    deleteBatch: DeleteBatch? = null,
    /** \u6279\u91cf\u5f52\u6863\u7684\u7ed3\u679c;\u5728\u5e95\u90e8\u663e\u793a,\u8fc7\u51e0\u79d2\u7531\u5916\u9762\u6e05\u6389\u3002 */
    archiveBatch: ArchiveBatch? = null,
    /** \u521a\u5f52\u6863\u7684\u90a3\u4e00\u6761;\u5e95\u90e8\u663e\u793a\u300c\u64a4\u9500\u300d,\u8fc7\u51e0\u79d2\u7531\u5916\u9762\u6e05\u6389\u3002 */
    archiveUndo: ArchiveUndo? = null,
    onUndoArchive: () -> Unit = {},
    /** \u5f52\u6863\u89c6\u56fe\u91cc\u5217\u51fa\u7684\u5bf9\u8bdd;\u6309\u5f52\u6863\u65f6\u95f4\u5012\u5e8f\u3002 */
    archived: List<DrawerConversation> = emptyList(),
    /** \u6b63\u5728\u770b\u5f52\u6863\u89c6\u56fe:\u5217\u8868\u6362\u6210\u5f52\u6863\u5bf9\u8bdd,\u641c\u7d22\u6846\u548c\u5bfc\u822a\u5165\u53e3\u6536\u8d77\u3002 */
    archivedView: Boolean = false,
    onOpenArchive: () -> Unit = {},
    onExitArchive: () -> Unit = {},
    showProjectsSection: Boolean = false,
    collapsedProjects: Set<String> = emptySet(),
    onToggleProject: (String) -> Unit = {},
    onNewProject: () -> Unit = {},
    onNewInProject: (String) -> Unit = {},
    onProjectActions: (Project, Rect) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    containerColor: Color = OrbitTheme.colors.bg,
    permanent: Boolean = false,
    onShowScreen: (() -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    // \u80fd\u52fe\u7684\u5c31\u662f\u6b64\u523b\u5217\u5728\u4fa7\u680f\u91cc\u3001\u5df2\u7ecf\u5b58\u8fc7\u7684\u5bf9\u8bdd(\u8fd8\u6ca1\u5b58\u8fc7\u7684\u5f53\u524d\u8349\u7a3f\u6ca1\u6709\u7f16\u53f7,\u5220\u4e0d\u4e86);\u5f52\u6863\u89c6\u56fe\u91cc\u662f\u5f52\u6863\u7684\u90a3\u4e9b
    val selectableIds = remember(sections, archived, archivedView) {
        drawerSelectableIds(sections, archived, archivedView)
    }
    val selectedCount = selected.count { it in selectableIds }
    val allSelected = selectableIds.isNotEmpty() && selectedCount == selectableIds.size
    // \u641c\u7d22\u65f6\u628a\u51e0\u4e2a\u5165\u53e3\u6536\u8d77\u6765\uff0c\u628a\u9ad8\u5ea6\u8ba9\u7ed9\u7ed3\u679c;\u6e05\u7a7a\u540e\u539f\u6837\u56de\u6765\u3002\u641c\u7d22\u6846\u5728\u5165\u53e3\u4e0a\u9762\uff0c\u4f4d\u7f6e\u4e0d\u8df3
    val searchActive = canSearch && !selecting && !archivedView && query.isNotBlank()
    Column(
        modifier.fillMaxHeight().then(if (permanent) Modifier else Modifier.widthIn(max = DrawerWidth)).fillMaxWidth()
            .background(containerColor)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars))
            .testTag("drawer"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OrbitLogo(32.dp, corner = 9.dp)
            Text("Orbit", Modifier.weight(1f), style = OrbitType.Title.copy(fontWeight = WordmarkWeight), color = c.ink)
            // \u65b0\u5bf9\u8bdd\u653e\u5728\u6807\u9898\u53f3\u8fb9;\u641c\u7d22\u3001\u591a\u9009\u3001\u5f52\u6863\u65f6\u6536\u8d77
            if (!searchActive && !selecting && !archivedView) NewConversationButton(canSwitch, onNew)
            // \u591a\u9009\u4ece\u957f\u6309\u83dc\u5355\u8fdb;\u8fdb\u53bb\u4ee5\u540e\u8fd9\u91cc\u6362\u6210\u300c\u53d6\u6d88\u300d,\u8fd4\u56de\u952e\u540c\u6837\u80fd\u9000\u51fa
            if (selecting) HeaderAction(stringResource(R.string.cancel), "drawer-select-cancel", c.ink2, onExitSelect)
        }
        if (!searchActive && !selecting && !archivedView) {
            // \u4e09\u9879\u4e3b\u8981\u80fd\u529b\u5e38\u9a7b\u5728\u9876\u4e0a;\u5176\u4f59\u529f\u80fd\u5728\u8bbe\u7f6e\u91cc
            DrawerShortcuts(onBrowser, onTeach, onCalls, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            if (permanent) onShowScreen?.let {
                Column(Modifier.padding(horizontal = 12.dp)) { NavEntry(OrbitIcons.Screens, stringResource(R.string.screens_preview), onClick = it) }
            }
        }
        if (canSearch && !selecting && !archivedView) {
            DrawerSearchField(query, onQueryChange, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
        }
        // \u641c\u7d22\u65f6\u641c\u7d22\u6846\u4e0b\u9762\u6309\u5f52\u6863\u72b6\u6001\u7b5b;\u5f52\u6863\u89c6\u56fe\u91cc\u6ca1\u6709\u641c\u7d22,\u81ea\u7136\u4e5f\u6ca1\u6709\u8fd9\u4e00\u884c
        if (searchActive) SearchArchiveFilterRow(searchFilter, onSearchFilterChange)
        // \u4fa7\u680f\u5173\u7740\u65f6\u5217\u8868\u53ea\u5269\u672b\u5c3e\u90a3\u4e00\u9879;\u6253\u5f00\u65f6\u5bf9\u8bdd\u63d2\u5728\u5b83\u524d\u9762,\u5217\u8868\u4f1a\u6309\u539f\u6765\u90a3\u4e00\u9879\u505c\u5728\u6700\u5e95\u4e0b\u3002\u6700\u4e0a\u9762\u4e00\u9879\u53d8\u4e86\u5c31\u56de\u5230\u9876\u4e0a
        val list = rememberLazyListState()
        val first = when {
            archivedView -> "h-archive"
            searchActive -> "h-search"
            sections.running.isNotEmpty() -> "h-running"
            showProjectsSection -> "h-projects"
            sections.pinned.isNotEmpty() -> "h-pinned"
            sections.recent.isNotEmpty() -> "h-recent"
            else -> "end"
        }
        LaunchedEffect(first) { list.requestScrollToItem(0) }
        val terms = remember(query) { ConversationSearch.termsOf(query) }
        // \u5f52\u6863\u89c6\u56fe\u6309\u672c\u5468 / \u672c\u6708 / \u66f4\u65e9\u5206\u7ec4;\u5206\u7ec4\u4e5f\u8ddf\u7740\u5217\u8868\u8d70
        val archiveGrouping = remember(archived) { archiveGroups(archived, System.currentTimeMillis()) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).lazyListScrollbar(list), state = list) {
            if (searchActive) {
                item("h-search") { SectionLabel(stringResource(R.string.drawer_search_results)) }
                if (!canSwitch) {
                    item("search-busy") {
                        Text(
                            stringResource(R.string.drawer_busy), Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp),
                            style = OrbitType.Hint, color = c.ink3,
                        )
                    }
                }
                // \u626b\u6b63\u6587\u671f\u95f4\u4e00\u76f4\u63d0\u793a;\u6807\u9898\u547d\u4e2d\u5df2\u7ecf\u5217\u51fa\u6765\u65f6\u4e5f\u63d0\u793a,\u8868\u793a\u7ed3\u679c\u8fd8\u4f1a\u8865\u5168
                if (search?.searching != false) item("searching") { SearchHint(stringResource(R.string.drawer_searching)) }
                items(search?.hits.orEmpty(), key = { "s-${it.id}" }) {
                    // \u300c\u53ea\u770b\u5df2\u5f52\u6863\u300d\u65f6\u6bcf\u4e00\u884c\u90fd\u662f\u5f52\u6863\u7684,\u4e0d\u7528\u518d\u6807;\u5176\u4f59\u7b5b\u9009\u7528\u5f52\u6863\u5c0f\u56fe\u6807\u628a\u6536\u8d77\u6765\u7684\u5bf9\u8bdd\u6807\u51fa\u6765
                    ConversationEntry(it, onOpen, onActions, terms, showArchivedMark = searchFilter != SearchArchiveFilter.Archived, showProjectMark = true)
                }
                if (search != null && !search.searching && search.hits.isEmpty()) {
                    item("search-empty") { SearchEmpty(query) }
                }
                if (search?.truncated == true) {
                    item("search-more") { SearchHint(stringResource(R.string.drawer_search_truncated, ConversationSearch.MAX_HITS)) }
                }
            } else if (archivedView) {
                item("h-archive") { ArchiveHeader(archived.size, onExitArchive) }
                if (archived.isEmpty()) item("archive-empty") { ArchiveEmpty() }
                archiveGrouping.forEach { group ->
                    item("h-archive-${group.period.name}") { SectionLabel(archivePeriodLabel(group.period)) }
                    items(group.rows, key = { "a-${it.id}" }) {
                        ConversationEntry(
                            it, onOpen, onActions, showArchivedMark = false, showProjectMark = true,
                            selecting = selecting, selected = it.id in selected, onToggleSelect = onToggleSelect,
                        )
                    }
                }
            } else {
                if (sections.running.isNotEmpty()) {
                    // \u300c\u8fdb\u884c\u4e2d\u300d\u8fd9\u4e00\u6bb5\u7684\u53f3\u8fb9\u8fdb\u300c\u540e\u53f0\u5c4f\u300d\u9875:\u770b\u6bcf\u4e2a\u5728\u8dd1\u7684\u4efb\u52a1\u6b63\u5728\u7528\u54ea\u4e2a App\u3001\u5b9e\u65f6\u753b\u9762
                    item("h-running") { RunningLabel(onScreens) }
                    items(sections.running, key = { "r-${it.id}" }) {
                        ConversationEntry(it, onOpen, onActions, selecting = selecting, selected = it.id in selected, onToggleSelect = onToggleSelect, showProjectMark = true)
                    }
                }
                if (showProjectsSection) {
                    item("h-projects") { ProjectsHeader(enabled = canSwitch, onNewProject = onNewProject) }
                    sections.projects.forEach { group ->
                        val collapsed = group.project.id in collapsedProjects
                        item("proj-h-${group.project.id}") {
                            ProjectGroupHeader(
                                project = group.project,
                                count = group.rows.size,
                                collapsed = collapsed,
                                canCreate = canSwitch,
                                onToggle = { onToggleProject(group.project.id) },
                                onNewChat = { onNewInProject(group.project.id) },
                                onActions = { bounds -> onProjectActions(group.project, bounds) },
                            )
                        }
                        if (!collapsed) {
                            if (group.rows.isEmpty()) {
                                item("proj-empty-${group.project.id}") {
                                    Text(
                                        stringResource(R.string.drawer_project_empty),
                                        Modifier.padding(start = 36.dp, end = 20.dp, top = 2.dp, bottom = 6.dp),
                                        style = OrbitType.Hint, color = c.ink3,
                                    )
                                }
                            } else {
                                items(group.rows, key = { "proj-${group.project.id}-${it.id}" }) {
                                    ConversationEntry(
                                        it, onOpen, onActions, selecting = selecting, selected = it.id in selected,
                                        onToggleSelect = onToggleSelect,
                                    )
                                }
                            }
                        }
                    }
                }
                // \u6362\u4e0d\u4e86\u5bf9\u8bdd\u65f6\u7684\u8bf4\u660e\u653e\u5728\u7b2c\u4e00\u6bb5\u5b58\u7740\u7684\u5bf9\u8bdd(\u7f6e\u9876\u6216\u6700\u8fd1)\u4e0a\u9762
                val busyNote: LazyListScope.() -> Unit = {
                    if (!canSwitch) {
                        item("busy") {
                            Text(
                                stringResource(R.string.drawer_busy), Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp),
                                style = OrbitType.Hint, color = c.ink3,
                            )
                        }
                    }
                }
                if (sections.pinned.isNotEmpty()) {
                    item("h-pinned") { SectionLabel(stringResource(R.string.drawer_pinned)) }
                    busyNote()
                    items(sections.pinned, key = { "p-${it.id}" }) {
                        ConversationEntry(
                            it, onOpen, onActions, selecting = selecting, selected = it.id in selected,
                            onToggleSelect = onToggleSelect,
                        )
                    }
                }
                if (sections.recent.isNotEmpty()) {
                    item("h-recent") { SectionLabel(stringResource(R.string.drawer_recent)) }
                    if (sections.pinned.isEmpty()) busyNote()
                    items(sections.recent, key = { "c-${it.id}" }) {
                        ConversationEntry(
                            it, onOpen, onActions, selecting = selecting, selected = it.id in selected,
                            onToggleSelect = onToggleSelect,
                        )
                    }
                }
            }
            if (!searchActive && !selecting && !archivedView && archived.isNotEmpty()) {
                item("archive-entry") { ArchiveEntry(archived.size, onOpenArchive) }
            }
            item("end") { Box(Modifier.height(12.dp)) }
        }
        // \u6279\u91cf\u5220\u9664\u7684\u8fdb\u5ea6 / \u7ed3\u679c\u5728\u5e95\u90e8\u505c\u7559\u51e0\u79d2
        deleteBatch?.let { DeleteStatusBar(it) }
        archiveBatch?.let { ArchiveStatusBar(it) }
        if (!selecting) archiveUndo?.let { ArchiveUndoBar(it, onUndoArchive) }
        if (selecting) {
            SelectBar(selectedCount, allSelected, onSelectAll, archivedView, onArchiveSelected, onUnarchiveSelected, onDeleteSelected)
        } else {
            // \u8bbe\u7f6e\u56fa\u5b9a\u5728\u4fa7\u680f\u6700\u5e95\u4e0b\u9760\u5de6;\u6709\u65b0\u7248\u65f6\u53f3\u8fb9\u624d\u51fa\u73b0\u300c\u66f4\u65b0\u300d\u5e26\u7ea2\u70b9,\u70b9\u5b83\u8fdb\u300c\u5173\u4e8e Orbit\u300d
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp).testTag("drawer-footer"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsEntry(onSettings)
                // \u53f3\u8fb9:\u6709\u65b0\u7248\u65f6\u662f\u300c\u66f4\u65b0\u300d,\u5426\u5219\u662f\u6b64\u523b\u7684\u72b6\u6001
                if (aboutDot) NavEntry(OrbitIcons.Refresh, stringResource(R.string.drawer_update), Modifier, dot = true, onClick = onAbout)
                else {
                    val (state, ok) = readiness(check)
                    Row(
                        Modifier.height(46.dp).padding(horizontal = 12.dp).testTag("drawer-status"),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.size(6.dp).background(if (ok) c.ok else c.warnSolid, CircleShape))
                        Text(state, style = OrbitType.Hint, color = if (ok) c.ink3 else c.warn)
                    }
                }
            }
        }
    }
}
