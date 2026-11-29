package com.orbit.assistant.browser.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.rememberCoroutineScope
import com.orbit.assistant.browser.PageAskMode
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.orbit.assistant.browser.BrowserFavorites
import com.orbit.assistant.browser.ChooserMimeTypes
import com.orbit.assistant.browser.RecentPages
import com.orbit.assistant.browser.SiteLooks
import com.orbit.assistant.browser.StartPageModel
import com.orbit.assistant.browser.UserBrowser
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.core.screen.uistate.PageDialog
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.theme.OrbitType

/**
 * \u6d4f\u89c8\u5668\u9875(\u4fa7\u680f\u300c\u6d4f\u89c8\u5668\u300d):\u6ca1\u6709\u6253\u5f00\u7684\u7f51\u9875\u65f6\u662f\u8d77\u59cb\u9875([BrowserStart]:\u641c\u7d22\u6846\u3001\u5e38\u7528\u7f51\u7ad9\u3001\u6700\u8fd1\u6253\u5f00),
 * \u6253\u5f00\u4e86\u662f\u7f51\u9875([BrowserPageBar] + \u7f51\u9875 + [BrowserToolbar],\u300c\u66f4\u591a\u300d\u662f [BrowserMoreSheet])\u3002
 * \u7f51\u9875\u5e95\u4e0b\u662f\u300c\u95ee\u95ee Orbit\u300d([PageAskBar]):\u5bf9\u7740\u8fd9\u4e00\u9875\u95ee,\u8fd9\u4e00\u9875\u501f\u7ed9\u90a3\u4e2a\u4efb\u52a1\u5f53\u5b83\u7684\u5f53\u524d\u7f51\u9875\u6807\u7b7e;\u5e72\u6d3b\u65f6\u7f51\u9875\u4e0b\u534a\u622a\u76d6\u4e00\u5757\u5bf9\u8bdd\u9762\u677f
 * ([PagePanel]),\u9875\u9762\u56db\u5468\u4eae\u4e00\u5708\u5149\u8fb9([PageGlow]);\u4f60\u4e00\u6478\u9875\u9762 Orbit \u5c31\u6682\u505c,\u9762\u677f\u6536\u6210\u5c0f\u5361\u7247([PageCard]),\u9876\u4e0a\u4e00\u6761\u300c\u7ee7\u7eed\u300d([PausedBanner])\u3002
 * \u9009\u4e2d\u7f51\u9875\u4e0a\u7684\u6587\u5b57\u65f6,\u6587\u5b57\u9009\u62e9\u83dc\u5355\u91cc\u591a\u4e00\u9879\u300c\u95ee Orbit\u300d,\u9009\u4e2d\u7684\u5b57\u5e26\u8fdb\u53bb\u3002\u72b6\u6001\u5728 [PageChat]\u3002
 * \u7cfb\u7edf\u8fd4\u56de\u952e\u5148\u5728\u7f51\u9875\u91cc\u540e\u9000,\u9000\u4e0d\u4e86\u56de\u5230\u8d77\u59cb\u9875,\u8d77\u59cb\u9875\u4e0a\u518d\u6309\u56de\u5230\u8fdb\u6765\u7684\u5730\u65b9\u3002
 * \u7f51\u9875\u89c6\u56fe\u653e\u5728\u8fdb\u7a0b\u91cc([UserBrowser]),\u8f6c\u5c4f\u65f6\u63a5\u7740\u7528;\u79bb\u5f00\u8fd9\u4e00\u9875(\u4e0d\u662f\u8f6c\u5c4f\u3001\u4e5f\u6ca1\u6709\u522b\u5904\u7684\u6d4f\u89c8\u5668\u9875)\u65f6\u5173\u6389\u3002
 */
@Composable
fun BrowserScreen(
    browser: UserBrowser,
    onBack: () -> Unit,
    /** \u4ece\u522b\u5904\u7684\u94fe\u63a5\u6253\u5f00\u65f6\u4e3a\u771f:\u8fd9\u9875\u9000\u5230\u5934\u5c31\u5173\u6389\u6807\u7b7e\u56de\u539f\u6765\u7684\u9875\u9762,\u4e0d\u505c\u5728\u6d4f\u89c8\u5668\u9996\u9875\u3002 */
    returnOnClose: Boolean = false,
) {
    val context = LocalContext.current
    var filePickerId by rememberSaveable { mutableStateOf<String?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = filePickerId
        filePickerId = null
        if (id != null) browser.answerFileChooser(id, uri?.let { listOf(it) })
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val id = filePickerId
        filePickerId = null
        if (id != null) browser.answerFileChooser(id, uris)
    }
    var mediaPermissionId by rememberSaveable { mutableStateOf<String?>(null) }
    var locationPermissionId by rememberSaveable { mutableStateOf<String?>(null) }
    val askMediaPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val id = mediaPermissionId
        mediaPermissionId = null
        if (id != null) browser.answerPagePermission(id, granted.isNotEmpty() && granted.values.all { it })
    }
    val askLocationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val id = locationPermissionId
        locationPermissionId = null
        if (id != null) browser.answerGeolocation(id, granted.values.any { it })
    }
    val page by browser.page.collectAsState()
    val dialog by browser.dialog.collectAsState()
    val notice by browser.notice.collectAsState()
    val filePick by browser.filePick.collectAsState()
    val pagePermission by browser.pagePermission.collectAsState()
    val geoPermission by browser.geoPermission.collectAsState()
    val registry by browser.sites.entries.collectAsState()
    val recentPages by browser.recent.entries.collectAsState()
    val edits by browser.favorites.edits.collectAsState()
    val bookmarks by browser.bookmarks.entries.collectAsState()
    val looks by browser.looks.entries.collectAsState()
    val tabs by browser.tabs.collectAsState()
    val find by browser.find.collectAsState()
    val fullscreen by browser.fullscreen.collectAsState()
    val searchEngines by browser.searchEngine.choices.collectAsState()
    val activity = remember(context) { context.findActivity() }
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    var bookmarksOpen by rememberSaveable { mutableStateOf(false) }
    var downloadsOpen by rememberSaveable { mutableStateOf(false) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var tabsOpen by rememberSaveable { mutableStateOf(false) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var clearOpen by rememberSaveable { mutableStateOf(false) }

    val face = remember(looks) { { host: String -> SiteLooks.faceOf(host, looks, browser.looks::iconFile) } }
    val favorites = remember(edits, registry) { BrowserFavorites.combine(edits, registry) }
    val allRecent = remember(recentPages, looks, searchEngines) { StartPageModel.recentRows(recentPages, { face(it).name }, searchEngines.all) }
    val recent = remember(allRecent) { allRecent.take(RecentPages.START_LIMIT) }
    val toast: (String) -> Unit = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    val scope = rememberCoroutineScope()
    val chat = remember(browser) { PageChat(context.applicationContext, browser, scope) }
    // \u6362\u4e86\u4e00\u9875(\u8fd8\u6ca1\u5728\u8fd9\u4e00\u9875\u4e0a\u95ee\u8fc7\u65f6)\u91cd\u65b0\u627e\u63a5\u7740\u7684\u5bf9\u8bdd;\u5173\u4e86\u7f51\u9875\u56de\u5230\u4ec0\u4e48\u90fd\u6ca1\u6709
    val pageUrl = page?.url
    LaunchedEffect(pageUrl) { chat.onPage(pageUrl) }
    // \u7cfb\u7edf\u9009\u62e9\u5668\u8fd4\u56de\u524d\u5148\u4fdd\u7559\u539f\u8bf7\u6c42 ID\uff0c\u65b0\u7684\u8bf7\u6c42\u7b49\u539f\u9009\u62e9\u5668\u7ed3\u675f\u518d\u5f39\u3002
    LaunchedEffect(filePick, filePickerId) {
        val request = filePick ?: return@LaunchedEffect
        if (filePickerId != null || request.started || browser.filePick.value?.id != request.id) return@LaunchedEffect
        request.started = true
        filePickerId = request.id
        val params = request.params
        val types = chooserMimeTypes(params)
        if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) pickFiles.launch(types) else pickFile.launch(types)
    }

    // \u8fd9\u4e00\u5904\u6d4f\u89c8\u5668\u9875:\u8fdb\u6765\u65f6\u767b\u8bb0,\u56de\u5230\u524d\u53f0\u65f6\u628a\u7f51\u9875\u89c6\u56fe\u8981\u8fc7\u6765(\u754c\u9762\u6709\u4e24\u4e2a\u5b9e\u4f8b\u65f6\u6302\u5728\u770b\u5f97\u89c1\u7684\u90a3\u4e2a\u4e0a),
    // \u79bb\u5f00\u65f6\u4ea4\u8fd8;\u6700\u540e\u4e00\u5904\u79bb\u5f00(\u4e0d\u662f\u8f6c\u5c4f)\u624d\u5173\u7f51\u9875
    val place = remember(browser, activity) { browser.newHost(activity ?: context.applicationContext) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(browser, place, lifecycle) {
        browser.openHost(place)
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) browser.hostStarted(place) }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            browser.closeHost(place, keepPage = activity?.isChangingConfigurations == true)
        }
    }
    BackHandler(enabled = page != null || tabs.isNotEmpty()) {
        val leave = returnOnClose && !browser.canGoBackInTab()
        browser.systemBack()
        if (leave) onBack()
    }
    BackHandler(enabled = find.active) { browser.stopFind() }
    LaunchedEffect(notice) {
        notice?.let {
            toast(it)
            browser.noticeShown()
        }
    }

    PageBackground {
        val p = page
        if (p == null) {
            LaunchedEffect(Unit) { moreOpen = false }
            BrowserStart(
                sites = favorites, recent = recent, face = face,
                onBack = onBack,
                onSubmit = { input -> browser.submit(input)?.let(toast) },
                onOpenUrl = { url -> browser.open(url)?.let(toast) },
                onOpenSite = { site -> browser.openFavorite(site)?.let(toast) },
                onRemoveSite = { site ->
                    browser.favorites.remove(site.host)
                    toast(tr(R.string.browser_removed, face(site.host).name))
                },
                onAddHint = { toast(BROWSER_ADD_HINT) },
                onClearRecent = browser.recent::clear,
                bookmarks = bookmarks,
                onOpenBookmark = { b -> browser.open(b.url)?.let(toast) },
                onShowBookmarks = { bookmarksOpen = true },
                onDownloads = { downloadsOpen = true },
                tabsCount = tabs.size,
                onMenu = { menuOpen = true },
                onHistory = { historyOpen = true },
                engine = searchEngines.selected,
                custom = searchEngines.custom,
                onPickEngine = browser.searchEngine::set,
                onAddEngine = browser.searchEngine::addCustom,
                onRemoveEngine = { browser.searchEngine.removeCustom(it.id) },
            )
        } else {
            val host = WebUrlPolicy.host(p.url)
            val loginBanner = p.loginFor != null && !BrowserFavorites.loggedIn(registry, p.loginFor)
            Column(Modifier.fillMaxSize()) {
                BrowserPageBar(
                    p, host?.let(face),
                    onClose = browser::closeActiveTab,
                    onSubmit = { input -> browser.submit(input)?.let(toast) },
                    onReload = browser::reload, onStop = browser::stop,
                    engines = searchEngines.all,
                )
                if (find.active) {
                    BrowserFindBar(
                        find, browser::setFindQuery,
                        onPrev = { browser.findNext(false) }, onNext = { browser.findNext(true) }, onClose = browser::stopFind,
                    )
                }
                if (loginBanner) LoginBanner(desktop = p.desktop, onDone = browser::confirmLogin)
                val mode = chat.mode
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // \u7f51\u9875\u89c6\u56fe\u7531 UserBrowser \u653e\u8fdb\u8fd9\u4e2a\u5bb9\u5668(\u6362\u4e86\u6807\u7b7e\u4e5f\u653e\u8fdb\u540c\u4e00\u4e2a);\u624b\u6307\u6309\u4e0b\u544a\u8bc9\u501f\u7740\u9875\u9762\u7684\u4efb\u52a1,\u9009\u4e2d\u6587\u5b57\u65f6\u83dc\u5355\u91cc\u6709\u300c\u95ee Orbit\u300d
                    AndroidView(
                        factory = { ctx ->
                            PageFrame(ctx, onTouch = chat::touched, onAsk = { done ->
                                browser.readSelection { text ->
                                    done()
                                    text?.let(chat::askAbout)
                                }
                            }).also { browser.setContainer(place, it) }
                        },
                        modifier = Modifier.fillMaxSize().testTag("browser-page"),
                        onRelease = { browser.setContainer(place, null) },
                    )
                    PageAskOverlay(chat, site = host?.let { face(it).name } ?: p.url, pageTitle = p.title)
                }
                if (mode == PageAskMode.Bar && p.loginFor == null) PageAskBar(chat, Modifier.imePadding())
                BrowserToolbar(
                    p, onBackPage = browser::back, onForward = browser::forward, onHome = browser::closeActiveTab,
                    onShare = { share(context, p.url, p.title)?.let(toast) },
                    onMore = { moreOpen = true },
                )
            }
            if (moreOpen) {
                val favorite = host != null && BrowserFavorites.contains(favorites, host)
                val bookmarked = bookmarks.any { it.url.trim().substringBefore('#') == p.url.trim().substringBefore('#') }
                BrowserMoreSheet(
                    face = host?.let(face), host = host, favorite = favorite, desktop = p.desktop,
                    onDismiss = { moreOpen = false },
                    onReload = browser::reload,
                    onCopy = {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(p.title.ifBlank { p.url }, p.url))
                        toast(tr(R.string.browser_link_copied))
                    },
                    onOpenOutside = { openOutside(context, p.url)?.let(toast) },
                    bookmarked = bookmarked,
                    onToggleBookmark = {
                        if (bookmarked) {
                            browser.bookmarks.remove(p.url)
                            toast(tr(R.string.browser_unbookmarked))
                        } else if (browser.bookmarks.add(p.url, p.title)) {
                            toast(tr(R.string.browser_bookmarked))
                        }
                    },
                    onDownloads = { downloadsOpen = true },
                    onToggleFavorite = {
                        if (host == null) return@BrowserMoreSheet
                        if (favorite) {
                            browser.favorites.remove(host)
                            toast(tr(R.string.browser_unfavorited))
                        } else {
                            browser.favorites.add(host)
                            toast(tr(R.string.browser_favorited))
                        }
                    },
                    onToggleDesktop = {
                        browser.setDesktop(!p.desktop)
                        toast(if (p.desktop) tr(R.string.browser_switched_mobile) else tr(R.string.browser_switched_desktop))
                    },
                    onTabs = { tabsOpen = true },
                    tabsCount = tabs.size,
                    onHistory = { historyOpen = true },
                    onFind = browser::startFind,
                    onClearData = { clearOpen = true },
                )
            }
        }
    }

    if (bookmarksOpen) {
        BookmarksSheet(
            bookmarks = bookmarks, face = face,
            onDismiss = { bookmarksOpen = false },
            onOpen = { b -> bookmarksOpen = false; browser.open(b.url)?.let(toast) },
            onRemove = { b -> browser.bookmarks.remove(b.url); toast(tr(R.string.browser_unbookmarked)) },
            onRename = { b, title -> browser.bookmarks.rename(b.url, title) },
        )
    }
    if (downloadsOpen) {
        DownloadsSheet(browser.downloads, onDismiss = { downloadsOpen = false })
    }
    val askingAndroid = mediaPermissionId != null || locationPermissionId != null
    pagePermission?.takeUnless { askingAndroid }?.let { req ->
        WebPermissionDialog(
            site = req.origin,
            what = mediaPermissionText(req.value.resources),
            onAllow = allow@{
                if (mediaPermissionId != null || locationPermissionId != null) return@allow
                if (browser.pagePermission.value?.id != req.id) return@allow
                val missing = mediaAndroidPermissions(req.value.resources)
                    .filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isEmpty()) browser.answerPagePermission(req.id, true) else {
                    mediaPermissionId = req.id
                    askMediaPermissions.launch(missing.toTypedArray())
                }
            },
            onDeny = { browser.answerPagePermission(req.id, false) },
        )
    }
    geoPermission?.takeUnless { askingAndroid || pagePermission != null }?.let { req ->
        WebPermissionDialog(
            site = req.origin,
            what = tr(R.string.browser_permission_location),
            onAllow = allow@{
                if (mediaPermissionId != null || locationPermissionId != null) return@allow
                if (browser.geoPermission.value?.id != req.id) return@allow
                val missing = LOCATION_PERMISSIONS.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isEmpty()) browser.answerGeolocation(req.id, true) else {
                    locationPermissionId = req.id
                    askLocationPermission.launch(missing.toTypedArray())
                }
            },
            onDeny = { browser.answerGeolocation(req.id, false) },
        )
    }
    if (menuOpen) {
        BrowserMenuSheet(
            tabsCount = tabs.size,
            onDismiss = { menuOpen = false },
            onTabs = { menuOpen = false; tabsOpen = true },
            onHistory = { menuOpen = false; historyOpen = true },
            onClearData = { menuOpen = false; clearOpen = true },
        )
    }
    if (tabsOpen) {
        TabsSheet(
            tabs = tabs,
            onDismiss = { tabsOpen = false },
            onSelect = { id -> tabsOpen = false; browser.selectTab(id) },
            onClose = browser::closeTab,
            onNew = { tabsOpen = false; browser.newTab() },
        )
    }
    if (historyOpen) {
        HistorySheet(
            pages = allRecent, now = System.currentTimeMillis(),
            onDismiss = { historyOpen = false },
            onOpen = { r -> historyOpen = false; browser.open(r.url)?.let(toast) },
            onRemove = { r -> browser.recent.remove(r.url) },
            onClear = browser.recent::clear,
        )
    }
    if (clearOpen) {
        ClearDataSheet(onDismiss = { clearOpen = false }) { history, siteData, cache ->
            browser.clearBrowsingData(history, siteData, cache)
            clearOpen = false
            toast(tr(R.string.browser_data_cleared))
        }
    }

    fullscreen?.let { f ->
        key(f) {
            Dialog(
                onDismissRequest = { browser.exitFullscreen() },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            ) {
                val view = LocalView.current
                val controller = remember(view) { ViewCompat.getWindowInsetsController(view) }
                DisposableEffect(view) {
                    controller?.hide(WindowInsetsCompat.Type.systemBars())
                    controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
                }
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).also {
                                (f.view.parent as? ViewGroup)?.removeView(f.view)
                                it.addView(f.view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        onRelease = { it.removeView(f.view) },
                    )
                }
            }
        }
    }

    dialog?.let { d -> PageDialogBox(d, browser::answerDialog) }
}

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

private fun mediaAndroidPermissions(resources: Array<String>): List<String> = buildList {
    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in resources) add(Manifest.permission.RECORD_AUDIO)
    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in resources) add(Manifest.permission.CAMERA)
}

private fun mediaPermissionText(resources: Array<String>): String = when {
    PermissionRequest.RESOURCE_AUDIO_CAPTURE in resources && PermissionRequest.RESOURCE_VIDEO_CAPTURE in resources ->
        tr(R.string.browser_permission_camera_mic)
    PermissionRequest.RESOURCE_VIDEO_CAPTURE in resources -> tr(R.string.browser_permission_camera)
    else -> tr(R.string.browser_permission_microphone)
}

/** \u7f51\u9875\u7ed9\u7684\u6587\u4ef6\u7c7b\u578b\u6362\u6210\u7cfb\u7edf\u9009\u62e9\u5668\u8ba4\u7684 MIME;\u6269\u5c55\u540d\u67e5\u7cfb\u7edf\u8868,\u6ca1\u6709\u5c31\u7528\u5168\u90e8\u7c7b\u578b\u3002 */
private fun chooserMimeTypes(params: WebChromeClient.FileChooserParams): Array<String> =
    ChooserMimeTypes.of(params.acceptTypes.toList()) { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }.toTypedArray()

@Composable
private fun WebPermissionDialog(site: String, what: String, onAllow: () -> Unit, onDeny: () -> Unit) {
    OrbitDialog(
        onDismissRequest = onDeny,
        title = { Text(site) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(R.string.browser_permission_ask))
                Text(what, style = OrbitType.BodyStrong)
            }
        },
        confirmButton = { TextButton(onClick = onAllow) { Text(tr(R.string.browser_permission_allow)) } },
        dismissButton = { TextButton(onClick = onDeny) { Text(tr(R.string.browser_permission_block)) } },
    )
}

/** \u7cfb\u7edf\u5206\u4eab\u9762\u677f:\u7f51\u5740,\u6807\u9898\u4f5c\u4e3b\u9898\u3002\u6253\u4e0d\u5f00\u65f6\u8fd4\u56de\u539f\u56e0\u3002 */
private fun share(context: Context, url: String, title: String): String? {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
    if (title.isNotBlank()) send.putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TITLE, title)
    return try {
        context.startActivity(Intent.createChooser(send, null))
        null
    } catch (e: ActivityNotFoundException) {
        tr(R.string.browser_no_share_app)
    }
}

/** \u4ea4\u7ed9\u7cfb\u7edf\u9ed8\u8ba4\u7684\u6d4f\u89c8\u5668\u6253\u5f00\u3002\u6253\u4e0d\u5f00\u65f6\u8fd4\u56de\u539f\u56e0\u3002 */
private fun openOutside(context: Context, url: String): String? = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    null
} catch (e: ActivityNotFoundException) {
    tr(R.string.browser_no_other_browser)
}

/** \u9875\u9762\u5f39\u6846:\u63d0\u793a\u53ea\u6709\u300c\u597d\u300d;\u786e\u8ba4\u548c\u79bb\u5f00\u9875\u9762\u6709\u300c\u53d6\u6d88\u300d;\u8f93\u5165\u6846\u5f39\u6846\u5e26\u4e00\u4e2a\u8f93\u5165\u6846\u3002 */
@Composable
private fun PageDialogBox(d: PageDialog, answer: (Boolean, String?) -> Unit) {
    var input by remember(d) { mutableStateOf(d.defaultText.orEmpty()) }
    val leave = d.kind == PageDialog.BEFORE_UNLOAD
    OrbitDialog(
        onDismissRequest = { answer(false, null) },
        title = { Text(if (leave) tr(R.string.browser_leave_q) else tr(R.string.browser_page_says)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.message.isNotBlank()) Text(d.message)
                if (leave && d.message.isBlank()) Text(tr(R.string.browser_leave_body))
                if (d.kind == PageDialog.PROMPT) OrbitTextField(input, { input = it }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton({ answer(true, if (d.kind == PageDialog.PROMPT) input else null) }) { Text(if (leave) tr(R.string.browser_leave) else tr(R.string.ok_yes)) }
        },
        dismissButton = if (d.kind == PageDialog.ALERT) null else ({ TextButton({ answer(false, null) }) { Text(tr(R.string.cancel)) } }),
    )
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
