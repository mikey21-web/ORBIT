package com.orbit.assistant.browser.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.browser.AddressInput
import com.orbit.assistant.browser.SearchEngine
import com.orbit.assistant.browser.SearchEngineSpec
import com.orbit.assistant.browser.BrowserPage
import com.orbit.assistant.browser.PageBookmark
import com.orbit.assistant.browser.SiteFace
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.ui.components.BarIconButton
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.orbit.assistant.settings.ui.models.refresh

val BROWSER_DESKTOP_TAG: String get() = tr(R.string.browser_desktop)
val BROWSER_LOGIN_DONE: String get() = tr(R.string.browser_login_done)

internal val MiniShape = OrbitShapes.Tile
internal val InitialSmall = OrbitType.Caption.copy(fontWeight = FontWeight.Bold)

/**
 * \u7f51\u7ad9\u7684\u65b9\u5757:\u6709\u5b58\u4e0b\u7684\u7f51\u7ad9\u56fe\u6807\u5c31\u753b\u5728\u767d\u5e95\u4e0a;\u6ca1\u6709\u65f6\u662f\u6309\u4e3b\u673a\u540d\u5b9a\u7684\u5e95\u8272\u52a0\u540d\u5b57\u7684\u7b2c\u4e00\u4e2a\u5b57\u3002
 * \u56fe\u6807\u6587\u4ef6\u5728\u540e\u53f0\u8bfb,\u8bfb\u8fc7\u7684\u7559\u5728\u8fdb\u7a0b\u91cc\u7684\u5c0f\u7f13\u5b58\u91cc(\u6309\u6587\u4ef6\u548c\u4fdd\u5b58\u65f6\u95f4)\u3002
 */
@Composable
fun SiteTile(face: SiteFace, size: Dp, shape: Shape, initialStyle: TextStyle) {
    val c = OrbitTheme.colors
    val icon = rememberSiteIcon(face)
    if (icon != null) {
        Box(Modifier.size(size).background(Color.White, shape).border(0.5.dp, c.edge, shape).clip(shape), contentAlignment = Alignment.Center) {
            Image(icon, null, Modifier.size(size * 0.62f))
        }
    } else {
        Box(Modifier.size(size).background(Color(face.color), shape), contentAlignment = Alignment.Center) {
            Text(face.initial, style = initialStyle, color = Color.White, maxLines = 1)
        }
    }
}

private object SiteIcons {
    val cache = LruCache<String, ImageBitmap>(64)
}

@Composable
private fun rememberSiteIcon(face: SiteFace): ImageBitmap? {
    val file = face.icon
    val key = file?.let { "${it.path}@${face.iconAtMs}" }
    val icon by produceState(key?.let { SiteIcons.cache.get(it) }, key) {
        if (file == null || key == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull() }
            ?.also { SiteIcons.cache.put(key, it) }
    }
    return icon
}

/**
 * \u7f51\u9875\u7684\u9876\u680f:\u5173\u95ed(\u56de\u8d77\u59cb\u9875)\u3001\u5730\u5740\u680f\u3001\u5237\u65b0(\u52a0\u8f7d\u65f6\u662f\u505c\u6b62),\u4e0b\u9762\u4e00\u6761 2dp \u7684\u8fdb\u5ea6\u6761\u3002
 * \u5730\u5740\u680f\u5e73\u65f6\u53ea\u663e\u793a\u9501\u548c\u7f51\u7ad9\u540d(\u641c\u7d22\u7ed3\u679c\u9875\u662f\u641c\u7684\u8bcd),\u7535\u8111\u7248\u65f6\u5e26\u4e00\u4e2a\u300c\u7535\u8111\u7248\u300d\u5c0f\u6807\u7b7e;\u70b9\u4e86\u5c55\u5f00\u6210\u5b8c\u6574\u7f51\u5740\u53ef\u6539,\u53f3\u8fb9\u300c\u53d6\u6d88\u300d\u6536\u56de\u3002
 */
@Composable
fun BrowserPageBar(
    page: BrowserPage,
    face: SiteFace?,
    onClose: () -> Unit,
    onSubmit: (String) -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    engines: List<SearchEngineSpec> = SearchEngine.entries,
) {
    val c = OrbitTheme.colors
    val focus = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(c.bg).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            Modifier.fillMaxWidth().height(OrbitSize.TopBar).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (editing) {
                AddressEditor(page.url, Modifier.weight(1f).padding(start = 8.dp)) { input ->
                    editing = false
                    focus.clearFocus()
                    onSubmit(input)
                }
                Text(
                    tr(R.string.cancel), Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button) { editing = false; focus.clearFocus() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    style = OrbitType.Body, color = c.accent,
                )
            } else {
                BarIconButton(OrbitIcons.Close, tr(R.string.browser_close_page), onClose)
                AddressPill(page, face, engines, Modifier.weight(1f)) { editing = true }
                if (page.loading) BarIconButton(OrbitIcons.Stop, tr(R.string.chat_stop), onStop)
                else BarIconButton(OrbitIcons.Refresh, tr(R.string.refresh), onReload)
            }
        }
        val progress = page.takeIf { it.loading }?.progress
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (progress != null) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(5, 100) / 100f).background(c.accent).testTag("browser-progress"))
            }
        }
    }
}

@Composable
private fun AddressPill(page: BrowserPage, face: SiteFace?, engines: List<SearchEngineSpec>, modifier: Modifier, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    val query = AddressInput.searchQuery(page.url, engines)
    val shown = query ?: face?.name ?: page.url
    Row(
        modifier.height(40.dp).clip(OrbitShapes.Pill).background(c.fill)
            .clickable(onClickLabel = tr(R.string.browser_edit_url), role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp).testTag("browser-address-pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        when {
            query != null -> Icon(OrbitIcons.Search, null, Modifier.size(14.dp), tint = c.ink3)
            page.url.startsWith("https://") -> Icon(OrbitIcons.Lock, tr(R.string.browser_secure), Modifier.size(14.dp), tint = c.ink3)
        }
        Text(shown, Modifier.weight(1f, fill = false), style = OrbitType.Body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (page.desktop) {
            Text(
                BROWSER_DESKTOP_TAG, Modifier.background(c.warnSoft, RoundedCornerShape(OrbitRadius.BubbleTail)).padding(horizontal = 6.dp, vertical = 1.dp),
                style = TagText, color = c.warn, maxLines = 1,
            )
        }
    }
}

private val TagText = OrbitType.Micro.copy(fontWeight = FontWeight.SemiBold)

/** \u5c55\u5f00\u7684\u5730\u5740\u680f:\u5b8c\u6574\u7f51\u5740\u5168\u9009\u7740,\u952e\u76d8\u4e0a\u662f\u300c\u524d\u5f80\u300d\u3002 */
@Composable
private fun AddressEditor(url: String, modifier: Modifier, onGo: (String) -> Unit) {
    val c = OrbitTheme.colors
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf(TextFieldValue(url, TextRange(0, url.length))) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier.height(40.dp).background(c.surface, OrbitShapes.Pill).border(1.5.dp, c.accent, OrbitShapes.Pill).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(OrbitIcons.Lock, null, Modifier.size(14.dp), tint = c.ink3)
        BasicTextField(
            text, { text = it },
            Modifier.weight(1f).focusRequester(focus).testTag("browser-address"),
            singleLine = true,
            textStyle = OrbitType.Body.copy(color = c.ink, textDirection = androidx.compose.ui.text.style.TextDirection.Content),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { onGo(text.text) }),
        )
    }
}

/** \u7f51\u9875\u4e0b\u9762\u7684\u5de5\u5177\u680f:\u540e\u9000\u3001\u524d\u8fdb\u3001\u8d77\u59cb\u9875\u3001\u5206\u4eab\u3001\u66f4\u591a\u3002 */
@Composable
fun BrowserToolbar(
    page: BrowserPage,
    onBackPage: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
) {
    val c = OrbitTheme.colors
    Column(Modifier.fillMaxWidth().background(c.bg).windowInsetsPadding(WindowInsets.navigationBars)) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair))
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarIconButton(OrbitIcons.Back, tr(R.string.back), onBackPage, enabled = page.canBack)
            BarIconButton(OrbitIcons.Forward, tr(R.string.browser_forward), onForward, enabled = page.canForward)
            BarIconButton(OrbitIcons.Home, tr(R.string.browser_home), onHome)
            BarIconButton(OrbitIcons.Share, tr(R.string.share), onShare)
            BarIconButton(OrbitIcons.More, tr(R.string.more), onMore)
        }
    }
}

/** \u300c\u7ed9 Orbit \u767b\u5f55\u300d\u7684\u6a2a\u5e45:\u8bf4\u660e\u8fd9\u6b21\u7528\u7684\u662f Orbit \u529e\u4e8b\u65f6\u7684\u90a3\u4e00\u7248,\u767b\u5f55\u5b8c\u70b9\u300c\u767b\u5f55\u597d\u4e86\u300d\u3002 */
@Composable
fun LoginBanner(desktop: Boolean, onDone: () -> Unit) {
    val c = OrbitTheme.colors
    val text = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(tr(R.string.browser_login_for_orbit)) }
        append(tr(R.string.browser_login_for_orbit_sub, if (desktop) tr(R.string.browser_desktop) else tr(R.string.browser_mobile)))
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
            .background(c.accentSoft, OrbitShapes.Button).padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("browser-login-banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text, Modifier.weight(1f), style = OrbitType.Caption, color = c.ink)
        OrbitButton(BROWSER_LOGIN_DONE, onDone, size = ButtonSize.Small)
    }
}

/**
 * \u300c\u66f4\u591a\u300d\u9762\u677f:\u9876\u4e0a\u662f\u8fd9\u4e2a\u7f51\u7ad9(\u56fe\u6807\u3001\u540d\u5b57\u3001\u4e3b\u673a\u540d),\u4e0b\u9762\u5237\u65b0\u3001\u590d\u5236\u94fe\u63a5\u3001\u5728\u5176\u4ed6\u6d4f\u89c8\u5668\u91cc\u6253\u5f00\u3001\u52a0\u5165\u5e38\u7528\u7f51\u7ad9(\u5df2\u5728\u5e38\u7528\u65f6\u662f\u4ece\u5e38\u7528\u79fb\u9664)\u3001
 * \u6362\u6210\u7535\u8111\u7248 / \u6362\u56de\u624b\u673a\u7248(\u8fd9\u4e2a\u7f51\u7ad9\u4e0b\u6b21\u4e5f\u8fd9\u6837)\u3002\u70b9\u4efb\u4f55\u4e00\u9879\u5148\u5173\u9762\u677f\u518d\u505a\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMoreSheet(
    face: SiteFace?,
    host: String?,
    favorite: Boolean,
    desktop: Boolean,
    onDismiss: () -> Unit,
    onReload: () -> Unit,
    onCopy: () -> Unit,
    onOpenOutside: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleDesktop: () -> Unit,
    bookmarked: Boolean = false,
    onToggleBookmark: () -> Unit = {},
    onDownloads: () -> Unit = {},
    onTabs: () -> Unit = {},
    tabsCount: Int = 0,
    onHistory: () -> Unit = {},
    onFind: () -> Unit = {},
    onClearData: () -> Unit = {},
) {
    val c = OrbitTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface, shape = OrbitShapes.SheetTop) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("browser-more")) {
            if (face != null && host != null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SiteTile(face, 28.dp, MiniShape, InitialSmall)
                    Column(Modifier.weight(1f)) {
                        Text(face.name, style = OrbitType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(host, style = OrbitType.Caption, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            fun act(f: () -> Unit): () -> Unit = { onDismiss(); f() }
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                ListRow(OrbitIcons.Refresh, tr(R.string.refresh), first = true, onClick = act(onReload))
                ListRow(OrbitIcons.Search, tr(R.string.browser_find), onClick = act(onFind))
                ListRow(OrbitIcons.Copy, tr(R.string.browser_copy_link), onClick = act(onCopy))
                ListRow(OrbitIcons.External, tr(R.string.browser_open_outside), onClick = act(onOpenOutside))
                ListRow(
                    OrbitIcons.Bookmark,
                    if (bookmarked) tr(R.string.browser_bookmark_remove) else tr(R.string.browser_bookmark_add),
                    onClick = act(onToggleBookmark),
                )
                ListRow(OrbitIcons.Download, tr(R.string.browser_downloads), onClick = act(onDownloads))
                ListRow(
                    OrbitIcons.Apps, tr(R.string.browser_tabs), detail = tabsCount.takeIf { it > 0 }?.toString(),
                    onClick = act(onTabs),
                )
                ListRow(OrbitIcons.Clock, tr(R.string.browser_history), onClick = act(onHistory))
                if (host != null) {
                    ListRow(OrbitIcons.Star, if (favorite) tr(R.string.browser_unfavorite) else tr(R.string.browser_favorite), onClick = act(onToggleFavorite))
                    ListRow(
                        if (desktop) OrbitIcons.Phone else OrbitIcons.Desktop,
                        if (desktop) tr(R.string.browser_to_mobile) else tr(R.string.browser_to_desktop),
                        subtitle = if (desktop) tr(R.string.browser_keep_mobile) else tr(R.string.browser_keep_desktop),
                        onClick = act(onToggleDesktop),
                    )
                }
                ListRow(OrbitIcons.Trash, tr(R.string.browser_clear_data), onClick = act(onClearData))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * \u4e66\u7b7e\u9762\u677f:\u5168\u90e8\u4e66\u7b7e,\u6700\u8fd1\u52a0\u5165\u7684\u5728\u524d;\u300c\u6574\u7406\u300d\u8fdb\u6574\u7406,\u70b9\u4e00\u884c\u6539\u6807\u9898,× \u79fb\u9664,\u300c\u5b8c\u6210\u300d\u9000\u51fa\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksSheet(
    bookmarks: List<PageBookmark>,
    face: (String) -> SiteFace,
    onDismiss: () -> Unit,
    onOpen: (PageBookmark) -> Unit,
    onRemove: (PageBookmark) -> Unit,
    onRename: (PageBookmark, String) -> Unit,
) {
    val c = OrbitTheme.colors
    var editing by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<PageBookmark?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("browser-bookmarks")) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr(R.string.browser_bookmarks), Modifier.weight(1f), style = OrbitType.Title, color = c.ink)
                if (bookmarks.isNotEmpty()) {
                    Text(
                        if (editing) tr(R.string.done) else tr(R.string.browser_edit),
                        Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button) { editing = !editing }.padding(horizontal = 10.dp, vertical = 8.dp),
                        style = OrbitType.BodyStrong, color = c.accent,
                    )
                }
            }
            if (bookmarks.isEmpty()) {
                Text(
                    tr(R.string.browser_bookmark_empty), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    style = OrbitType.Body, color = c.ink3,
                )
            }
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                bookmarks.forEachIndexed { i, b ->
                    if (i > 0) Hairline(start = 56.dp)
                    val host = WebUrlPolicy.host(b.url)
                    val site = host?.let { face(it).name } ?: b.url
                    SmallRow(
                        b.title.ifBlank { site }, host ?: b.url,
                        onClick = { if (editing) renaming = b else onOpen(b) },
                        lead = {
                            if (host != null) SiteTile(face(host), 28.dp, MiniShape, InitialSmall)
                            else Box(Modifier.size(28.dp).background(c.neutralSoft, MiniShape), contentAlignment = Alignment.Center) {
                                Icon(OrbitIcons.Bookmark, null, Modifier.size(15.dp), tint = c.ink3)
                            }
                        },
                        trailing = {
                            if (editing) {
                                val remove = tr(R.string.browser_remove_site, b.title.ifBlank { site })
                                Box(
                                    Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = remove) { onRemove(b) },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(OrbitIcons.Close, remove, Modifier.size(16.dp), tint = c.ink3) }
                            }
                        },
                    )
                }
            }
        }
    }
    renaming?.let { b ->
        RenameBookmarkDialog(
            bookmark = b,
            onSave = { title -> onRename(b, title); renaming = null },
            onDismiss = { renaming = null },
        )
    }
}

/** \u6539\u4e66\u7b7e\u6807\u9898:\u9884\u586b\u73b0\u5728\u7684\u6807\u9898,\u7a7a\u6807\u9898\u4e0d\u4fdd\u5b58\u3002 */
@Composable
private fun RenameBookmarkDialog(bookmark: PageBookmark, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var title by rememberSaveable(bookmark.url) { mutableStateOf(bookmark.title) }
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.browser_bookmark_rename)) },
        text = {
            OrbitTextField(title, { title = it }, singleLine = true, placeholder = { Text(tr(R.string.browser_bookmark_name)) })
        },
        confirmButton = {
            TextButton(onClick = { title.trim().takeIf { it.isNotEmpty() }?.let(onSave) }) { Text(tr(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}
