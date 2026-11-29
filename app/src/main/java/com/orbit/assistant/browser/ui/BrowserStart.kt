package com.orbit.assistant.browser.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.browser.CustomSearchEngine
import com.orbit.assistant.browser.FavoriteSite
import com.orbit.assistant.browser.PageBookmark
import com.orbit.assistant.browser.RecentItem
import com.orbit.assistant.browser.SearchEngine
import com.orbit.assistant.browser.SearchEngineSpec
import com.orbit.assistant.browser.SiteFace
import com.orbit.assistant.browser.StartPageModel
import com.orbit.assistant.browser.Suggestion
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.ui.components.BarIconButton
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.components.cardSurface
import com.orbit.assistant.ui.components.keepsKeyboard
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSpace
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.settings.ui.models.Page

val BROWSER_SEARCH_HINT: String get() = tr(R.string.browser_search_hint)
val BROWSER_LOGIN_LEGEND: String get() = tr(R.string.browser_login_legend)
val BROWSER_ADD_HINT: String get() = tr(R.string.browser_add_hint)
private const val COLUMNS = 4

/** \u8d77\u59cb\u9875\u4e0a\u6700\u591a\u5217\u51fa\u51e0\u6761\u4e66\u7b7e,\u66f4\u591a\u7684\u5728\u300c\u5168\u90e8\u300d\u91cc\u3002 */
private const val MAX_BOOKMARKS = 5

/**
 * \u6d4f\u89c8\u5668\u7684\u8d77\u59cb\u9875:\u9876\u680f\u662f\u8fd4\u56de\u3001\u4e0b\u8f7d\u3001\u66f4\u591a\u548c\u300c\u6d4f\u89c8\u5668\u300d;\u4e00\u4e2a\u5927\u641c\u7d22\u6846(\u7528 [engine] \u641c\u7d22,\u4e0b\u9762\u4e00\u884c\u5c0f\u5b57\u70b9\u5f00\u6362\u5f15\u64ce\u3001\u52a0\u81ea\u5df1\u7684\u5f15\u64ce),
 * \u8f93\u5165\u65f6\u4e0b\u9762\u662f\u8054\u60f3(\u5148\u662f\u641c\u8fd9\u53e5\u8bdd\u6216\u6253\u5f00\u8fd9\u4e2a\u7f51\u5740,\u518d\u662f\u6700\u8fd1\u6253\u5f00\u91cc\u5bf9\u5f97\u4e0a\u7684);
 * \u300c\u5e38\u7528\u7f51\u7ad9\u300d\u4e00\u884c\u56db\u4e2a(\u56fe\u6807\u3001\u540d\u5b57,\u767b\u5f55\u7740\u7684\u5e26\u5c0f\u7eff\u70b9,\u6700\u540e\u4e00\u683c\u300c\uff0b\u300d),\u300c\u6574\u7406\u300d\u6216\u957f\u6309\u8fdb\u6574\u7406(\u56fe\u6807\u8f7b\u8f7b\u6296,× \u79fb\u9664,\u300c\u5b8c\u6210\u300d\u9000\u51fa);
 * \u300c\u4e66\u7b7e\u300d\u6700\u8fd1\u52a0\u5165\u7684\u51e0\u6761,\u300c\u5168\u90e8\u300d\u6253\u5f00\u4e66\u7b7e\u9875;
 * \u300c\u6700\u8fd1\u6253\u5f00\u300d\u6700\u8fd1 10 \u6761(\u53f3\u8fb9\u662f\u65f6\u95f4,\u6807\u9898\u53f3\u8fb9\u300c\u5168\u90e8\u300d\u6253\u5f00\u5b8c\u6574\u5386\u53f2)\u3002\u6574\u7406\u548c\u8f93\u5165\u4e2d\u6309\u8fd4\u56de\u5148\u9000\u51fa\u5b83\u4eec\u3002
 */
@Composable
fun BrowserStart(
    sites: List<FavoriteSite>,
    recent: List<RecentItem>,
    face: (String) -> SiteFace,
    onBack: () -> Unit,
    onSubmit: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenSite: (FavoriteSite) -> Unit,
    onRemoveSite: (FavoriteSite) -> Unit,
    onAddHint: () -> Unit,
    onClearRecent: () -> Unit = {},
    bookmarks: List<PageBookmark> = emptyList(),
    onOpenBookmark: (PageBookmark) -> Unit = {},
    onShowBookmarks: () -> Unit = {},
    onDownloads: () -> Unit = {},
    tabsCount: Int = 0,
    onMenu: () -> Unit = {},
    onHistory: () -> Unit = {},
    engine: SearchEngineSpec = SearchEngine.Bing,
    custom: List<CustomSearchEngine> = emptyList(),
    onPickEngine: (SearchEngineSpec) -> Unit = {},
    onAddEngine: (CustomSearchEngine) -> Unit = {},
    onRemoveEngine: (CustomSearchEngine) -> Unit = {},
    now: Long = System.currentTimeMillis(),
) {
    val c = OrbitTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var pickingEngine by rememberSaveable { mutableStateOf(false) }
    var addingEngine by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = editing || query.isNotEmpty()) {
        if (editing) editing = false else query = ""
    }
    Column(Modifier.fillMaxSize()) {
        if (editing) {
            TopBar(tr(R.string.browser_edit_favorites), right = {
                Text(
                    tr(R.string.done), Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button) { editing = false }.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = OrbitType.BodyStrong, color = c.accent,
                )
            })
        } else {
            TopBar(tr(R.string.drawer_browser), OrbitIcons.Back, onBack, tr(R.string.back), right = {
                BarIconButton(OrbitIcons.Download, tr(R.string.browser_downloads), onDownloads)
                BarIconButton(OrbitIcons.More, tr(R.string.more), onMenu, badge = tabsCount > 0)
            })
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = OrbitSpace.Page),
        ) {
            if (editing) {
                SectionHeader(tr(R.string.browser_tap_x))
                SiteGrid(sites, face, editing = true, onOpen = {}, onRemove = onRemoveSite, onEdit = {}, onAdd = null)
                Legend(tr(R.string.browser_long_press), dot = false)
            } else {
                Spacer(Modifier.height(OrbitSpace.S20))
                BigSearchField(query, { query = it }, onGo = {
                    if (query.isNotBlank()) {
                        val q = query
                        query = ""
                        onSubmit(q)
                    }
                })
                if (query.isBlank()) {
                    EngineNote(engine) { pickingEngine = true }
                    SectionHeader(tr(R.string.browser_favorites), if (sites.isEmpty()) null else tr(R.string.browser_edit)) { editing = true }
                    SiteGrid(sites, face, editing = false, onOpen = onOpenSite, onRemove = {}, onEdit = { editing = true }, onAdd = onAddHint)
                    if (sites.any { it.loggedIn }) Legend(BROWSER_LOGIN_LEGEND, dot = true)
                    SectionHeader(tr(R.string.browser_bookmarks), if (bookmarks.isEmpty()) null else tr(R.string.browser_all), onShowBookmarks)
                    BookmarkCard(bookmarks, face, onOpenBookmark)
                    SectionHeader(tr(R.string.browser_recent_source), if (recent.isEmpty()) null else tr(R.string.browser_all), onHistory)
                    RecentCard(recent, face, now, onOpenUrl)
                } else {
                    val suggestions = remember(query, recent, engine) { StartPageModel.suggestions(query, recent, engine) }
                    SuggestionCard(suggestions, face) { s ->
                        query = ""
                        onOpenUrl(s.url)
                    }
                    Caption(tr(R.string.browser_typing_note, engine.displayName))
                }
            }
            Spacer(Modifier.height(OrbitSpace.S24))
        }
        if (pickingEngine) {
            EnginePicker(
                engine, custom,
                onPick = { pickingEngine = false; onPickEngine(it) },
                onAdd = { pickingEngine = false; addingEngine = true },
                onRemove = onRemoveEngine,
                onDismiss = { pickingEngine = false },
            )
        }
        if (addingEngine) {
            CustomEngineDialog(
                onSave = { addingEngine = false; onAddEngine(it) },
                onDismiss = { addingEngine = false },
            )
        }
    }
}

/** \u5927\u641c\u7d22\u6846:52 \u9ad8\u7684\u767d\u8272\u80f6\u56ca,\u805a\u7126\u65f6\u4e00\u5708\u5f3a\u8c03\u8272;\u952e\u76d8\u4e0a\u662f\u300c\u524d\u5f80\u300d\u3002 */
@Composable
private fun BigSearchField(value: String, onChange: (String) -> Unit, onGo: () -> Unit) {
    val c = OrbitTheme.colors
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(52.dp).keepsKeyboard().cardSurface(c, OrbitShapes.Pill)
            .then(if (focused) Modifier.border(1.5.dp, c.accent, OrbitShapes.Pill) else Modifier)
            .padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(OrbitIcons.Search, null, Modifier.size(20.dp), tint = c.ink3)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(BROWSER_SEARCH_HINT, style = BigText, color = c.ink3, maxLines = 1)
            BasicTextField(
                value, onChange,
                Modifier.fillMaxWidth().testTag("browser-search").onFocusChanged { focused = it.isFocused },
                singleLine = true,
                textStyle = BigText.copy(color = c.ink, textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable(onClickLabel = tr(R.string.browser_clear_input), role = Role.Button) { onChange("") },
                contentAlignment = Alignment.Center,
            ) { Icon(OrbitIcons.Close, tr(R.string.browser_clear_input), Modifier.size(16.dp), tint = c.ink3) }
        }
    }
}

private val BigText = OrbitType.Body

@Composable
private fun Caption(text: String) {
    Text(
        text, Modifier.fillMaxWidth().padding(top = 8.dp), style = OrbitType.Hint, color = OrbitTheme.colors.ink3, textAlign = TextAlign.Center,
    )
}

/** \u641c\u7d22\u6846\u4e0b\u7684\u4e00\u884c\u5c0f\u5b57\u300c\u7528\u5fc5\u5e94\u641c\u7d22\u300d:\u70b9\u4e00\u4e0b\u6362\u641c\u7d22\u5f15\u64ce\u3002 */
@Composable
private fun EngineNote(engine: SearchEngineSpec, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Text(
        tr(R.string.browser_engine_note, engine.displayName),
        Modifier.fillMaxWidth().clip(OrbitShapes.Pill)
            .clickable(role = Role.Button, onClickLabel = tr(R.string.browser_engine_choose), onClick = onClick)
            .padding(top = 8.dp, bottom = 2.dp).testTag("browser-engine"),
        style = OrbitType.Hint, color = c.ink3, textAlign = TextAlign.Center,
    )
}

/** \u6362\u641c\u7d22\u5f15\u64ce\u7684\u5f39\u7a97:\u5185\u7f6e\u548c\u81ea\u5b9a\u4e49\u7684\u6392\u6210\u4e00\u5217\u5355\u9009\u9879,\u9009\u4e2d\u5c31\u6536\u8d77;\u4e0b\u9762\u53ef\u4ee5\u518d\u52a0\u4e00\u4e2a,\u81ea\u5b9a\u4e49\u7684\u80fd\u5220\u3002 */
@Composable
private fun EnginePicker(
    engine: SearchEngineSpec,
    custom: List<CustomSearchEngine>,
    onPick: (SearchEngineSpec) -> Unit,
    onAdd: () -> Unit,
    onRemove: (CustomSearchEngine) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = OrbitTheme.colors
    val engines: List<SearchEngineSpec> = SearchEngine.entries + custom
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.browser_engine_choose)) },
        text = {
            Column(Modifier.testTag("browser-engine-picker")) {
                engines.forEachIndexed { i, e ->
                    RadioRow(
                        e.displayName, selected = e.id == engine.id, onClick = { onPick(e) }, first = i == 0,
                        trailing = {
                            if (e is CustomSearchEngine) {
                                val remove = tr(R.string.browser_engine_custom_remove, e.displayName)
                                Box(
                                    Modifier.size(36.dp).clip(CircleShape)
                                        .clickable(role = Role.Button, onClickLabel = remove) { onRemove(e) }
                                        .testTag("browser-engine-remove"),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(OrbitIcons.Close, remove, Modifier.size(16.dp), tint = c.ink3) }
                            }
                        },
                    )
                }
                TextButton(onClick = onAdd, modifier = Modifier.testTag("browser-engine-add")) {
                    Text(tr(R.string.browser_engine_custom_add))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.done)) } },
    )
}

/** \u52a0\u81ea\u5b9a\u4e49\u641c\u7d22\u5f15\u64ce:\u540d\u5b57\u548c\u4e00\u4e2a\u7528 %s \u4ee3\u8868\u641c\u7d22\u8bcd\u7684\u7f51\u5740\u6a21\u677f;\u4e0d\u5408\u6cd5\u65f6\u63d0\u793a,\u4e0d\u6536\u8d77\u3002 */
@Composable
private fun CustomEngineDialog(onSave: (CustomSearchEngine) -> Unit, onDismiss: () -> Unit) {
    val c = OrbitTheme.colors
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.browser_engine_custom_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OrbitTextField(
                    name, { name = it; invalid = false }, Modifier.fillMaxWidth().testTag("browser-engine-name"),
                    singleLine = true, placeholder = { Text(tr(R.string.browser_engine_custom_name)) },
                )
                OrbitTextField(
                    url, { url = it; invalid = false }, Modifier.fillMaxWidth().testTag("browser-engine-url"),
                    singleLine = true, placeholder = { Text(tr(R.string.browser_engine_custom_url)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                )
                Text(tr(R.string.browser_engine_custom_hint), style = OrbitType.Hint, color = c.ink3)
                if (invalid) Text(tr(R.string.browser_engine_custom_invalid), style = OrbitType.Hint, color = c.warn)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val engine = CustomSearchEngine.create(name, url)
                    if (engine == null) invalid = true else onSave(engine)
                },
                modifier = Modifier.testTag("browser-engine-save"),
            ) { Text(tr(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

/** \u5206\u7ec4\u6807\u9898,\u53f3\u8fb9\u53ef\u5e26\u4e00\u4e2a\u5c0f\u5b57\u94fe\u63a5([action])\u3002 */
@Composable
private fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = OrbitType.Label, color = c.ink3)
        if (action != null) {
            Text(
                action, Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 6.dp, vertical = 2.dp),
                style = OrbitType.Label, color = c.accent,
            )
        }
    }
}

@Composable
private fun Legend(text: String, dot: Boolean) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (dot) Box(Modifier.size(9.dp).background(c.ok, CircleShape))
        Text(text, style = OrbitType.Hint, color = c.ink3)
    }
}

/** \u5e38\u7528\u7f51\u7ad9\u4e00\u884c\u56db\u683c;[onAdd] \u4e0d\u4e3a null \u65f6\u6700\u540e\u4e00\u683c\u662f\u300c\uff0b\u300d\u3002 */
@Composable
private fun SiteGrid(
    sites: List<FavoriteSite>,
    face: (String) -> SiteFace,
    editing: Boolean,
    onOpen: (FavoriteSite) -> Unit,
    onRemove: (FavoriteSite) -> Unit,
    onEdit: () -> Unit,
    onAdd: (() -> Unit)?,
) {
    val cells: List<FavoriteSite?> = sites + if (onAdd != null) listOf(null) else emptyList()
    Column(Modifier.fillMaxWidth().testTag("browser-sites"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        cells.chunked(COLUMNS).forEachIndexed { row, chunk ->
            Row(Modifier.fillMaxWidth()) {
                chunk.forEachIndexed { col, site ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        if (site == null) AddCell(onAdd!!)
                        else SiteCell(site, face(site.host), editing, (row * COLUMNS + col) % 2 == 0, { onOpen(site) }, { onRemove(site) }, onEdit)
                    }
                }
                repeat(COLUMNS - chunk.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteCell(
    site: FavoriteSite,
    face: SiteFace,
    editing: Boolean,
    even: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onEdit: () -> Unit,
) {
    val c = OrbitTheme.colors
    val reduce = OrbitTheme.reduceMotion
    val angle = if (editing && !reduce) {
        rememberInfiniteTransition(label = "wiggle").animateFloat(
            -WIGGLE_DEG, WIGGLE_DEG, infiniteRepeatable(tween(WIGGLE_MS), RepeatMode.Reverse), label = "wiggle-angle",
        ).value
    } else 0f
    Column(
        Modifier.graphicsLayer { rotationZ = if (even) angle else -angle }
            .clip(OrbitShapes.Chip)
            .combinedClickable(
                onClickLabel = if (editing) null else tr(R.string.browser_open_site, face.name),
                onLongClickLabel = if (editing) null else tr(R.string.browser_edit_favorites),
                onClick = { if (!editing) onOpen() },
                onLongClick = { if (!editing) onEdit() },
            )
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box {
            SiteTile(face, 54.dp, TileShape, InitialLarge)
            if (site.loggedIn) {
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(15.dp)
                        .background(c.bg, CircleShape).padding(2.5.dp).background(c.ok, CircleShape).testTag("browser-site-logged-in"),
                )
            }
            if (editing) {
                Box(
                    Modifier.align(Alignment.TopStart).offset((-6).dp, (-6).dp).size(22.dp).clip(CircleShape)
                        .background(c.ink2).clickable(onClickLabel = tr(R.string.browser_remove_site, face.name), role = Role.Button, onClick = onRemove)
                        .testTag("browser-site-remove"),
                    contentAlignment = Alignment.Center,
                ) { Icon(OrbitIcons.Close, tr(R.string.browser_remove_site, face.name), Modifier.size(11.dp), tint = c.bg) }
            }
        }
        Text(face.name, style = OrbitType.Hint, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun AddCell(onAdd: () -> Unit) {
    val c = OrbitTheme.colors
    Column(
        Modifier.clip(OrbitShapes.Chip).clickable(onClickLabel = tr(R.string.browser_add_favorite), role = Role.Button, onClick = onAdd)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(54.dp).cardSurface(c, TileShape), contentAlignment = Alignment.Center) {
            Icon(OrbitIcons.Plus, null, Modifier.size(24.dp), tint = c.ink3)
        }
        Text(tr(R.string.add), style = OrbitType.Hint, color = c.ink2, maxLines = 1)
    }
}

@Composable
private fun RecentCard(recent: List<RecentItem>, face: (String) -> SiteFace, now: Long, onOpen: (String) -> Unit) {
    val c = OrbitTheme.colors
    GroupCard {
        if (recent.isEmpty()) {
            Text(tr(R.string.browser_no_recent), Modifier.fillMaxWidth().padding(16.dp), style = OrbitType.Body, color = c.ink3)
        }
        recent.forEachIndexed { i, r ->
            if (i > 0) Hairline(start = 56.dp)
            SmallRow(
                r.title, r.subtitle, onClick = { onOpen(r.url) },
                lead = { if (r.search || r.host == null) SearchMini() else SiteTile(face(r.host), 28.dp, MiniShape, InitialSmall) },
                trailing = { Text(StartPageModel.relativeTime(r.openedAtMs, now), style = OrbitType.Hint, color = c.ink3, maxLines = 1) },
            )
        }
    }
}

/** \u8d77\u59cb\u9875\u4e0a\u7684\u4e66\u7b7e:\u6700\u8fd1\u52a0\u5165\u7684\u81f3\u591a [MAX_BOOKMARKS] \u6761;\u6ca1\u6709\u65f6\u8bf4\u660e\u600e\u4e48\u52a0\u3002 */
@Composable
private fun BookmarkCard(bookmarks: List<PageBookmark>, face: (String) -> SiteFace, onOpen: (PageBookmark) -> Unit) {
    val c = OrbitTheme.colors
    GroupCard {
        if (bookmarks.isEmpty()) {
            Text(tr(R.string.browser_bookmark_empty), Modifier.fillMaxWidth().padding(16.dp), style = OrbitType.Body, color = c.ink3)
        }
        bookmarks.take(MAX_BOOKMARKS).forEachIndexed { i, b ->
            if (i > 0) Hairline(start = 56.dp)
            val host = WebUrlPolicy.host(b.url)
            val site = host?.let { face(it).name } ?: b.url
            SmallRow(
                b.title.ifBlank { site }, host ?: b.url, onClick = { onOpen(b) },
                lead = { if (host != null) SiteTile(face(host), 28.dp, MiniShape, InitialSmall) else SearchMini(OrbitIcons.Bookmark) },
            )
        }
    }
}

@Composable
private fun SuggestionCard(list: List<Suggestion>, face: (String) -> SiteFace, onPick: (Suggestion) -> Unit) {
    if (list.isEmpty()) return
    GroupCard(Modifier.padding(top = 8.dp).testTag("browser-suggestions")) {
        list.forEachIndexed { i, s ->
            if (i > 0) Hairline(start = 56.dp)
            SmallRow(
                s.title, s.subtitle, onClick = { onPick(s) },
                lead = {
                    when {
                        s.search -> SearchMini()
                        s.host != null -> SiteTile(face(s.host), 28.dp, MiniShape, InitialSmall)
                        else -> SearchMini(OrbitIcons.Globe)
                    }
                },
            )
        }
    }
}

/** \u8d77\u59cb\u9875\u4e0a\u7684\u4e00\u884c:\u5de6\u8fb9 28 \u7684\u5c0f\u56fe\u6807,\u6807\u9898(\u4e00\u884c)\u548c\u5c0f\u5b57,\u53f3\u8fb9\u53ef\u653e\u65f6\u95f4\u3002 */
@Composable
internal fun SmallRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    lead: @Composable () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        lead()
        Column(Modifier.weight(1f).padding(vertical = 9.dp)) {
            Text(title, style = OrbitType.Body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3, maxLines = 1)
        }
        trailing()
    }
}

@Composable
private fun SearchMini(icon: ImageVector = OrbitIcons.Search) {
    val c = OrbitTheme.colors
    Box(Modifier.size(28.dp).background(c.neutralSoft, MiniShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(16.dp), tint = c.ink2)
    }
}

private val TileShape = OrbitShapes.Card
private val InitialLarge = OrbitType.Title.copy(fontWeight = FontWeight.Bold)
private const val WIGGLE_DEG = 1.5f
private const val WIGGLE_MS = 250
