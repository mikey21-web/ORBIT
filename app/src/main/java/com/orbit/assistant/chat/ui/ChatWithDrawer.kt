package com.orbit.assistant.chat.ui

import android.graphics.Bitmap
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable

import com.orbit.assistant.R
import com.orbit.assistant.export.ExportConversationDialog
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import androidx.compose.runtime.mutableStateOf
import com.orbit.assistant.chat.DeleteImpact
import com.orbit.assistant.chat.Project
import com.orbit.assistant.chat.ProjectDeleteImpact
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.orbit.assistant.chat.ConversationSearch
import com.orbit.assistant.chat.ConversationSummary
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.ui.components.GlassBlurSupported
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlin.math.roundToInt
import com.orbit.assistant.ui.theme.OrbitMotion
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.orbit.assistant.browser.ui.findActivity
import com.orbit.assistant.ui.LocalAdaptiveLayout

/**
 * \u5bf9\u8bdd\u9875\u548c\u5b83\u7684\u4fa7\u680f:\u5de6\u4e0a\u89d2\u83dc\u5355\u4ece\u5de6\u8fb9\u6ed1\u51fa\u4fa7\u680f,\u5916\u9762\u4e00\u5c42\u906e\u7f69;\u70b9\u906e\u7f69\u3001\u5f80\u5de6\u6ed1\u3001\u6309\u8fd4\u56de\u90fd\u5173\u4e0a\u3002
 * \u5bf9\u8bdd\u5217\u8868\u5728\u540e\u53f0\u9884\u70ed\u548c\u5237\u65b0\u3002\u8fdb\u4e86\u522b\u7684\u9875\u9762\u518d\u56de\u6765,\u6309 [reopen] \u5f53\u573a\u6062\u590d\u4fa7\u680f\u3002[content] \u62ff\u5230\u300c\u6253\u5f00\u4fa7\u680f\u300d\u653e\u5230\u83dc\u5355\u6309\u94ae\u4e0a\u3002
 */
@Composable
fun ChatWithDrawer(
    vm: ChatViewModel,
    check: Prerequisites.Check,
    reduceMotion: Boolean,
    conversations: () -> List<ConversationSummary>,
    /** \u5b58\u50a8\u91cc\u6539\u8fc7\u7684\u5bf9\u8bdd(\u89c1 `ConversationStore.changes`);\u4fa7\u680f\u5f00\u7740\u65f6\u522b\u5904\u5b58\u8fdb\u6765\u7684\u5bf9\u8bdd\u4e5f\u5f53\u573a\u5217\u51fa\u3002 */
    conversationChanges: Flow<String> = emptyFlow(),
    /** \u5bf9\u8bdd\u8d77\u597d\u7684\u6807\u9898;\u5f53\u524d\u5bf9\u8bdd\u8fd8\u6ca1\u5b58\u8fdb\u5217\u8868\u65f6(\u4efb\u52a1\u521a\u5f00\u59cb)\u4e5f\u80fd\u53eb\u51fa\u540d\u5b57\u3002 */
    conversationTitle: (String) -> String? = { null },
    /** \u4fa7\u680f\u641c\u7d22\u7528\u7684\u7d22\u5f15;\u6ca1\u6709\u65f6\u4fa7\u680f\u4e0d\u663e\u793a\u641c\u7d22\u6846\u3002 */
    search: ConversationSearch? = null,
    onPersonal: () -> Unit = {},
    onPlans: () -> Unit = {},
    onMemory: () -> Unit = {},
    onBrowser: () -> Unit = {},
    onTeach: () -> Unit = {},
    onCalls: () -> Unit = {},
    onScreens: () -> Unit = {},
    onSettings: () -> Unit,
    onAbout: () -> Unit = {},
    /** \u6709\u65b0\u7248\u672c:\u4fa7\u680f\u300c\u5173\u4e8e Orbit\u300d\u5e26\u5c0f\u7ea2\u70b9\u3002 */
    updateAvailable: Boolean = false,
    /** \u4ece\u4fa7\u680f\u8fdb\u53bb\u7684\u9875\u9762\u521a\u9000\u56de\u6765:\u5f53\u573a\u6253\u5f00\u4fa7\u680f,\u56de\u5230\u8fdb\u53bb\u4e4b\u524d\u7684\u6837\u5b50\u3002 */
    reopen: Boolean = false,
    onReopened: () -> Unit = {},
    frames: StateFlow<Bitmap?>? = null,
    operationRun: (String) -> com.orbit.assistant.task.TaskRun? = { null },
    chatActive: Boolean = true,
    onRegularChat: () -> Unit = {},
    /** \u5916\u90e8\u8df3\u56de\u5bf9\u8bdd\u9875\u65f6\u53d8\u5316:\u82e5\u4e4b\u524d\u56e0\u8fd4\u56de\u952e\u7559\u5728\u5c55\u5f00\u7684\u4fa7\u680f,\u5f53\u573a\u6536\u8d77\u4fa7\u680f\u3002 */
    resetKey: Int = 0,
    content: @Composable (openDrawer: () -> Unit) -> Unit,
) {
    // \u804a\u5929\u9875\u7528\u7eaf\u767d\u5e95,Orbit \u7684\u56de\u7b54\u662f\u9760\u9634\u5f71\u6d6e\u8d77\u7684\u767d\u6c14\u6ce1
    val chatColors = OrbitTheme.colors.let { base -> androidx.compose.runtime.remember(base) { base.forChat() } }
    androidx.compose.runtime.CompositionLocalProvider(
        com.orbit.assistant.ui.theme.LocalOrbitColors provides chatColors,
        com.orbit.assistant.ui.LocalMarkdownLook provides androidx.compose.runtime.remember(chatColors) { chatMarkdownLook(chatColors) },
    ) {
    val adaptive = LocalAdaptiveLayout.current
    val permanent = adaptive.hasNavigation
    val ui by vm.ui.collectAsState()
    val runId = ui.exchanges.lastOrNull()?.runId
    var preferConversations by rememberSaveable(ui.conversationId, runId) { mutableStateOf(false) }
    val screenAvailable = chatActive && permanent && frames != null && ui.pip.visible
    val screenDocked = screenAvailable && !ui.pip.closed && !preferConversations
    // \u4ece\u4fa7\u680f\u9875\u9762\u8fd4\u56de\u65f6\u76f4\u63a5\u4ee5\u5c55\u5f00\u72b6\u6001\u521b\u5efa,\u4fdd\u7559\u4e0a\u6e38\u4fee\u590d\u7684\u9996\u5e27\u884c\u4e3a\u3002
    val drawer = rememberChatDrawerState(if (reopen && !permanent) DrawerValue.Open else DrawerValue.Closed)
    val backProgress = remember { Animatable(0f) }
    var drawerWidthPx by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(reopen, permanent) {
        if (permanent) drawer.snapTo(DrawerValue.Closed)
        if (reopen) {
            preferConversations = true
            onReopened()
        }
    }
    val others by vm.otherRunning.collectAsState()
    fun close(then: () -> Unit = {}) {
        scope.launch {
            if (reduceMotion) drawer.snapTo(DrawerValue.Closed) else drawer.close()
        }
        then()
    }
    /** \u53bb\u522b\u7684\u9875\u9762:\u5148\u5f53\u573a\u5173\u4e0a\u4fa7\u680f,\u56de\u6765\u65f6\u5c31\u662f\u5173\u7740\u7684\u3002 */
    fun leave(go: () -> Unit) {
        scope.launch { drawer.snapTo(DrawerValue.Closed) }
        go()
    }
    // \u4ece\u624b\u6307\u521a\u62c9\u52a8\u5c31\u51c6\u5907\u5217\u8868,\u800c\u4e0d\u662f\u8fc7\u4e86\u534a\u7a0b\u624d\u4ece\u7a7a\u767d\u8df3\u6210\u5386\u53f2\u8bb0\u5f55;\u5b8c\u5168\u6536\u56de\u624d\u6e05\u7406\u641c\u7d22\u7b49\u72b6\u6001\u3002
    val open by remember(drawer, permanent) {
        derivedStateOf {
            permanent || drawer.targetValue == DrawerValue.Open || drawer.isOpen ||
                (drawerWidthPx > 0 && drawer.currentOffset.isFinite() && drawer.currentOffset > -drawerWidthPx + 0.5f)
        }
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(open, permanent) {
        if (open && !permanent) {
            focus.clearFocus()
            keyboard?.hide()
        }
    }
    /** \u641c\u7d22\u6846\u91cc\u7684\u5b57\u548c\u5df2\u7ecf\u62ff\u5230\u7684\u7ed3\u679c;\u4fa7\u680f\u5173\u6389\u5c31\u6e05\u7a7a\u3002 */
    var query by remember { mutableStateOf("") }
    var searchOutcome by remember { mutableStateOf<SearchOutcome?>(null) }
    /** \u641c\u7d22\u7ed3\u679c\u7684\u5f52\u6863\u7b5b\u9009;\u4fa7\u680f\u5173\u6389\u56de\u5230\u300c\u5168\u90e8\u300d\u3002 */
    var searchFilter by remember { mutableStateOf(SearchArchiveFilter.All) }
    /** \u591a\u9009\u6a21\u5f0f:\u8fdb\u53bb\u4ee5\u540e\u6bcf\u884c\u53ef\u52fe\u9009,\u5e95\u90e8\u6362\u6210\u6279\u91cf\u5220\u9664\u7684\u64cd\u4f5c\u6761;\u4fa7\u680f\u5173\u4e0a\u5c31\u9000\u51fa\u3002 */
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    /** \u5f52\u6863\u89c6\u56fe:\u5217\u8868\u6362\u6210\u6536\u8d77\u6765\u7684\u5bf9\u8bdd;\u4fa7\u680f\u5173\u4e0a\u5c31\u9000\u51fa\u3002 */
    var archivedView by remember { mutableStateOf(false) }
    /** \u7b49\u7528\u6237\u786e\u8ba4\u7684\u6279\u91cf\u5220\u9664(\u5bf9\u8bdd\u7f16\u53f7)\u3002 */
    var confirmingMany by remember { mutableStateOf<List<String>?>(null) }
    val deleteBatch by vm.deleteBatch.collectAsState()
    /** \u6279\u91cf\u5f52\u6863\u7684\u7ed3\u679c;\u5728\u5e95\u90e8\u505c\u7559\u51e0\u79d2\u3002 */
    var archiveBatch by remember { mutableStateOf<ArchiveBatch?>(null) }
    LaunchedEffect(archiveBatch) {
        if (archiveBatch != null) {
            delay(3_000)
            archiveBatch = null
        }
    }
    /** \u521a\u5f52\u6863\u7684\u90a3\u4e00\u6761;\u5e95\u90e8\u7ed9\u51e0\u79d2\u949f\u7684\u300c\u64a4\u9500\u300d\u3002 */
    var archiveUndo by remember { mutableStateOf<ArchiveUndo?>(null) }
    LaunchedEffect(archiveUndo) {
        if (archiveUndo != null) {
            delay(4_000)
            archiveUndo = null
        }
    }
    /** \u5f52\u6863\u4e00\u6761\u5e76\u7ed9\u4e00\u6b21\u300c\u64a4\u9500\u300d;\u6ca1\u5f52\u6863\u6210\u529f(\u6709\u4efb\u52a1\u5728\u8dd1)\u5c31\u4e0d\u63d0\u793a\u3002 */
    fun archiveWithUndo(id: String, title: String) {
        if (vm.archiveConversation(id)) archiveUndo = ArchiveUndo(id, title)
    }
    // \u5220\u9664\u7ed3\u679c\u5728\u5e95\u90e8\u505c\u7559\u51e0\u79d2;\u4e0b\u4e00\u6279\u5f00\u59cb\u524d\u4e0d\u52a8\u5b83
    LaunchedEffect(deleteBatch) {
        val batch = deleteBatch ?: return@LaunchedEffect
        if (batch.finished) {
            delay(if (batch.failed == 0) 2_500L else 5_000L)
            vm.clearDeleteBatch()
        }
    }
    LaunchedEffect(open, search) {
        if (!open) {
            query = ""
            searchOutcome = null
            searchFilter = SearchArchiveFilter.All
            selecting = false
            selected = emptySet()
            archivedView = false
            archiveBatch = null
            archiveUndo = null
            // \u6b63\u6587\u7d22\u5f15\u53ea\u5728\u4fa7\u680f\u5f00\u7740\u65f6\u6709\u7528,\u5173\u6389\u5c31\u653e\u6389,\u957f\u65f6\u95f4\u4f7f\u7528\u4e0d\u4f1a\u4e00\u76f4\u5360\u7740\u5168\u90e8\u5bf9\u8bdd\u7684\u6b63\u6587
            search?.clear()
        }
    }
    // \u8fd4\u56de\u5148\u9000\u51fa\u591a\u9009/\u5f52\u6863/\u641c\u7d22,\u518d\u6536\u8d77\u4fa7\u680f\u3002\u5173\u7740\u65f6\u4ea4\u56de\u7cfb\u7edf,\u4e0d\u628a\u8fd4\u56de\u5f53\u4f5c\u6253\u5f00\u83dc\u5355\u3002
    // \u5bf9\u8bdd\u9875\u91cc\u9762\u677f\u3001\u753b\u4e2d\u753b\u7b49\u81ea\u5df1\u7684\u8fd4\u56de\u5728\u5185\u5c42,\u5148\u4e8e\u8fd9\u91cc\u5904\u7406\u3002
    val activity = LocalContext.current.findActivity()
    val context = LocalContext.current
    val nestedDrawerView = selecting || archivedView || query.isNotEmpty()
    BackHandler(enabled = open && nestedDrawerView) {
        when {
            selecting -> {
                selecting = false
                selected = emptySet()
            }
            archivedView -> archivedView = false
            query.isNotEmpty() -> query = ""
            else -> close()
        }
    }
    // \u4ece\u53f3\u4fa7\u9732\u51fa\u7684\u804a\u5929\u9875\u8d34\u8fb9\u5de6\u5212\u65f6,\u7cfb\u7edf\u53ef\u80fd\u5148\u63a5\u7ba1\u8fd4\u56de\u3002\u76f4\u63a5\u8ddf\u968f\u8fd4\u56de\u8fdb\u5ea6,
    // \u800c\u4e0d\u662f\u7b49\u624b\u6307\u677e\u5f00\u624d\u7a81\u7136\u542f\u52a8\u53e6\u4e00\u6bb5\u6536\u8d77\u52a8\u753b;\u53d6\u6d88\u8fd4\u56de\u5219\u5e73\u6ed1\u56de\u5230\u5c55\u5f00\u4f4d\u7f6e\u3002
    PredictiveBackHandler(enabled = !permanent && open && !nestedDrawerView) { progress ->
        try {
            progress.collect { backProgress.snapTo(it.progress) }
            if (reduceMotion) drawer.snapTo(DrawerValue.Closed) else drawer.close()
            backProgress.snapTo(0f)
        } catch (cancelled: CancellationException) {
            scope.launch {
                if (reduceMotion) backProgress.snapTo(0f)
                else backProgress.animateTo(0f, tween(180, easing = OrbitMotion.Decelerate))
            }
            throw cancelled
        }
    }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(conversationChanges) { conversationChanges.collect { revision++ } }
    val deleted by vm.deleted.collectAsState()
    /** \u957f\u6309\u4e86\u7684\u90a3\u6761\u548c\u5b83\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e;\u83dc\u5355\u5f00\u7740(\u6536\u8d77\u7684\u52a8\u753b\u653e\u5b8c\u624d\u6e05\u6389)\u3002 */
    var acting by remember { mutableStateOf<Pair<DrawerConversation, Rect>?>(null) }
    var actingProject by remember { mutableStateOf<Pair<Project, Rect>?>(null) }
    var creatingProject by remember { mutableStateOf(false) }
    var renamingProject by remember { mutableStateOf<Project?>(null) }
    var confirmingProject by remember { mutableStateOf<Pair<Project, ProjectDeleteImpact>?>(null) }
    /** \u83dc\u5355\u51fa\u73b0\u7684\u8fdb\u5ea6:0 \u662f\u6ca1\u6709,1 \u662f\u5b8c\u5168\u51fa\u6765;\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u5230\u4f4d\u3002 */
    val lift = remember { Animatable(0f) }
    LaunchedEffect(adaptive) {
        acting = null
        actingProject = null
        lift.snapTo(0f)
    }
    LaunchedEffect(acting, actingProject) {
        if (acting != null || actingProject != null) {
            if (reduceMotion) lift.snapTo(1f) else lift.animateTo(1f, tween(MENU_IN_MS, easing = OrbitMotion.Decelerate))
        }
    }
    /** \u6536\u8d77\u83dc\u5355:\u5012\u7740\u653e\u4e00\u904d\u51fa\u73b0\u7684\u52a8\u753b,\u653e\u5b8c\u518d\u6e05\u6389;[then] \u5f53\u573a\u505a(\u6539\u540d\u3001\u5220\u9664\u7684\u5f39\u7a97\u4e0d\u7528\u7b49\u83dc\u5355\u6536\u5b8c)\u3002 */
    fun closeMenu(then: () -> Unit = {}) {
        then()
        scope.launch {
            if (reduceMotion) lift.snapTo(0f) else lift.animateTo(0f, tween(MENU_OUT_MS, easing = OrbitMotion.Decelerate))
            acting = null
            actingProject = null
        }
    }
    /** \u6b63\u5728\u6539\u540d\u7684\u90a3\u6761\u3002 */
    var renaming by remember { mutableStateOf<DrawerConversation?>(null) }
    var exporting by remember { mutableStateOf<DrawerConversation?>(null) }
    /** \u8981\u5220\u7684\u90a3\u6761\u548c\u5220\u5b83\u4f1a\u8fde\u5e26\u4ec0\u4e48;\u786e\u8ba4\u5f39\u7a97\u5f00\u7740\u3002 */
    var confirming by remember { mutableStateOf<Pair<DrawerConversation, DeleteImpact>?>(null) }
    var lastReset by remember { mutableIntStateOf(resetKey) }
    LaunchedEffect(resetKey) {
        if (resetKey != lastReset) {
            lastReset = resetKey
            acting = null
            actingProject = null
            creatingProject = false
            renamingProject = null
            confirmingProject = null
            renaming = null
            confirming = null
            selecting = false
            selected = emptySet()
            archivedView = false
            confirmingMany = null
            archiveBatch = null
            archiveUndo = null
            query = ""
            searchOutcome = null
            searchFilter = SearchArchiveFilter.All
            drawer.snapTo(DrawerValue.Closed)
        }
    }
    val menuOpen = acting != null || actingProject != null
    val projects by vm.projects.collectAsState()
    val collapsedProjects by vm.collapsedProjects.collectAsState()
    val drawerColors = OrbitTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(OrbitTheme.colors.bg)) {
        // \u4e0e\u53c2\u7167\u4e00\u81f4\u5360\u624b\u673a\u5bbd\u5ea6\u7684 85%;\u7a84\u7a97\u53e3\u4e5f\u81f3\u5c11\u7559 48dp \u4f9b\u70b9\u51fb/\u5de6\u6ed1\u6536\u56de\u3002
        val drawerWidth = minOf(DrawerWidth, maxWidth * 0.85f, (maxWidth - 48.dp).coerceAtLeast(0.dp))
        AdaptiveChatNavigation(
            layout = adaptive,
            // \u83dc\u5355\u5f00\u7740\u65f6\u540e\u9762\u6574\u5c4f(\u5bf9\u8bdd\u9875\u548c\u4fa7\u680f)\u6a21\u7cca(\u5b89\u5353 12 \u8d77;\u66f4\u65e9\u7684\u53ea\u53d8\u6697),\u65e0\u969c\u788d\u4e5f\u53ea\u8bfb\u83dc\u5355
            modifier = if (!menuOpen) Modifier else Modifier
                .then(
                    if (GlassBlurSupported) Modifier.graphicsLayer {
                        val r = MenuBlur.toPx() * lift.value
                        renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                    } else Modifier,
                )
                .clearAndSetSemantics {},
            drawerContent = {
                // \u63d0\u524d\u5728 IO \u7ebf\u7a0b\u9884\u70ed\u5217\u8868,\u4e4b\u540e\u4fdd\u7559\u6700\u8fd1\u5feb\u7167;\u62d6\u52a8\u5f00\u59cb\u7684\u9996\u5e27\u4e0d\u518d\u540c\u6b65\u904d\u5386\u4f1a\u8bdd\u6587\u4ef6\u3002
                val readHistory by rememberUpdatedState(conversations)
                val history by produceState(emptyList<ConversationSummary>(), open, revision) {
                    value = withContext(Dispatchers.IO) { readHistory() }
                }
                val drafts by vm.draftConversations.collectAsState()
                val cached by produceState(emptyList<ConversationSummary>(), history, drafts, revision) {
                    // \u8349\u7a3f\u5143\u6570\u636e\u4e5f\u5728\u540e\u53f0\u5408\u5e76;\u8f93\u5165\u8349\u7a3f\u65f6\u53ea\u5408\u5e76\u5feb\u7167,\u4e0d\u4e3a\u6bcf\u4e2a\u5b57\u91cd\u65b0\u904d\u5386\u4f1a\u8bdd\u76ee\u5f55\u3002
                    value = withContext(Dispatchers.IO) { vm.withDrafts(history) }
                }
                val all = remember(open, cached) { if (open) cached else emptyList() }
                val readTitle by rememberUpdatedState(conversationTitle)
                val stored by produceState<String?>(null, open, revision, ui.conversationId) {
                    val id = ui.conversationId
                    value = if (open && id != null) withContext(Dispatchers.IO) { readTitle(id) } else null
                }
                val last = ui.exchanges.lastOrNull()
                val running = vm.busy()
                val current = CurrentConversation(
                    ui.conversationId, running,
                    stored ?: ChatCopy.title(ui.exchanges),
                    if (running) ChatCopy.subtitle(last, last?.let(vm::livePlace))?.first.orEmpty() else "",
                )
                val canSwitch = vm.canSwitch()
                // \u641c\u7d22\u5019\u9009:\u6807\u9898\u6362\u6210\u4fa7\u680f\u91cc\u663e\u793a\u7684\u6837\u5b50(\u53bb\u6389\u9644\u4ef6\u884c\u3001\u7f51\u9875\u8bf4\u660e),\u548c\u884c\u4e0a\u770b\u5230\u7684\u4e00\u81f4;\u518d\u6309\u5f52\u6863\u72b6\u6001\u7b5b\u3002
                // \u6709\u6ca1\u6709\u53ef\u641c\u7684\u5bf9\u8bdd\u770b\u5168\u90e8,\u4e0d\u770b\u5f53\u524d\u7b5b\u9009——\u7b5b\u5230\u7a7a\u7684\u65f6\u5019\u641c\u7d22\u6846\u548c\u7b5b\u9009\u6761\u8fd8\u5f97\u7559\u7740,\u4e0d\u7136\u9000\u4e0d\u56de\u6765
                val searchable = remember(all, deleted) { all.any { it.id !in deleted } }
                val candidates = remember(all, deleted, searchFilter) { drawerSearchCandidates(all, deleted, searchFilter) }
                val engine = search
                LaunchedEffect(open, query, revision, candidates, engine) {
                    val q = query.trim()
                    if (engine == null || !open || q.isEmpty()) {
                        searchOutcome = null
                        return@LaunchedEffect
                    }
                    // \u8fd9\u4e2a\u7b5b\u9009\u4e0b\u6ca1\u6709\u53ef\u641c\u7684\u5bf9\u8bdd:\u76f4\u63a5\u7ed9\u7a7a\u7ed3\u679c,\u522b\u8ba9\u754c\u9762\u4e00\u76f4\u505c\u5728\u300c\u641c\u7d22\u4e2d\u300d
                    if (candidates.isEmpty()) {
                        searchOutcome = SearchOutcome(q, emptyList(), searching = false)
                        return@LaunchedEffect
                    }
                    // \u6807\u9898\u547d\u4e2d\u4e0d\u7528\u7b49\u6b63\u6587,\u5148\u5217\u51fa\u6765;\u6b63\u6587\u626b\u5b8c\u518d\u6574\u4f53\u6362\u6389
                    searchOutcome = SearchOutcome(q, engine.titleMatches(q, candidates), searching = true)
                    delay(180)
                    val result = withContext(Dispatchers.IO) { engine.search(q, candidates) }
                    searchOutcome = SearchOutcome(q, result.hits, searching = false, truncated = result.truncated)
                }
                val byId = remember(candidates) { candidates.associateBy { it.id } }
                val now = System.currentTimeMillis()
                val runningIds = remember(others, ui.conversationId, running) {
                    (others + listOfNotNull(ui.conversationId?.takeIf { running })).toSet()
                }
                val projectNames = remember(projects) { projects.associate { it.id to it.name } }
                val searchView = searchOutcome?.takeIf { it.query == query.trim() }?.let { outcome ->
                    DrawerSearch(
                        outcome.hits.mapNotNull { hit ->
                            val s = byId[hit.id] ?: return@mapNotNull null
                            val time = if (s.updatedAt != 0L) conversationTime(s.updatedAt, now) else ""
                            drawerEntry(
                                s, ui.conversationId, canSwitch, running = hit.id in runningIds,
                                time = time, subtitle = hit.snippet.orEmpty(), target = hit.target,
                                projectName = s.projectId?.let(projectNames::get),
                            )
                        },
                        outcome.searching,
                        outcome.truncated,
                    )
                }
                // \u5220\u6389\u7684\u5bf9\u8bdd\u5f53\u573a\u4e0d\u5217,\u4e0d\u7b49\u540e\u53f0\u5220\u5b8c
                val sections = remember(all, current, others, canSwitch, deleted, projects) {
                    drawerSections(all.filter { it.id !in deleted }, current, others.filter { it !in deleted }, vm::runningGoal, canSwitch, System.currentTimeMillis(), projects = projects)
                }
                // \u5f52\u6863\u89c6\u56fe\u91cc\u7684\u884c:\u6309\u5f52\u6863\u65f6\u95f4\u5012\u5e8f,\u6700\u8fd1\u6536\u8d77\u6765\u7684\u5728\u524d;\u526f\u6807\u9898\u5199\u6e05\u6240\u5c5e\u9879\u76ee\u548c\u5f52\u6863\u4e86\u591a\u4e45
                val archivedRows = remember(all, current, canSwitch, deleted, runningIds, projectNames) {
                    val now = System.currentTimeMillis()
                    all.filter { it.id !in deleted && it.archivedAt != null }
                        .sortedByDescending { it.archivedAt }
                        .map { s ->
                            drawerEntry(
                                s, current.id, canSwitch, running = s.id in runningIds,
                                time = if (s.updatedAt != 0L) conversationTime(s.updatedAt, now) else "",
                                subtitle = s.archivedAt?.let { archivedAgo(it, now) }.orEmpty(),
                                projectName = s.projectId?.let(projectNames::get),
                            )
                        }
                }
                // \u80fd\u52fe\u7684\u5c31\u662f\u6b64\u523b\u5217\u5728\u4fa7\u680f\u91cc\u7684\u5bf9\u8bdd;\u522b\u5904\u5220\u4e86\u3001\u5217\u8868\u53d8\u4e86,\u52fe\u9009\u91cc\u5df2\u7ecf\u4e0d\u5b58\u5728\u7684\u5f53\u573a\u53bb\u6389\u3002\u5f52\u6863\u89c6\u56fe\u91cc\u6362\u6210\u5f52\u6863\u7684\u5bf9\u8bdd
                val selectableIds = remember(sections, archivedRows, archivedView) {
                    drawerSelectableIds(sections, archivedRows, archivedView)
                }
                LaunchedEffect(selectableIds) { selected = selected intersect selectableIds }
                // \u666e\u901a\u4fa7\u680f\u548c\u5f52\u6863\u89c6\u56fe\u4e4b\u95f4\u6362,\u52fe\u9009\u4e0d\u5e26\u8fc7\u53bb
                LaunchedEffect(archivedView) {
                    selecting = false
                    selected = emptySet()
                }
                ChatDrawer(
                    check, sections, canSwitch,
                    modifier = (if (permanent) Modifier else Modifier.width(drawerWidth)).onSizeChanged { drawerWidthPx = it.width }.offset {
                        val offset = drawer.currentOffset
                        val reveal = if (offset.isFinite()) (drawerWidthPx + offset).coerceIn(0f, drawerWidthPx.toFloat()) else 0f
                        IntOffset(-(reveal * backProgress.value).roundToInt(), 0)
                    },
                    // \u4e0e\u5916\u5c42\u5171\u7528\u80cc\u666f,\u8ba9\u804a\u5929\u5361\u7247\u4e0a\u4e0b\u89d2\u7684\u5916\u4fa7\u9634\u5f71\u5b8c\u6574\u663e\u793a\u3002
                    containerColor = Color.Transparent,
                    permanent = permanent,
                    onShowScreen = if (screenAvailable) ({ preferConversations = false; vm.expandPip() }) else null,
                    onPersonal = { leave(onPersonal) },
                    onPlans = { leave(onPlans) },
                    onMemory = { leave(onMemory) },
                    onBrowser = { leave(onBrowser) },
                    onTeach = { leave(onTeach) },
                    onCalls = { leave(onCalls) },
                    query = query,
                    onQueryChange = { query = it },
                    search = searchView,
                    canSearch = searchable,
                    searchFilter = searchFilter,
                    onSearchFilterChange = { searchFilter = it },
                    onNew = { close { vm.newConversation(); onRegularChat() } },
                    onSettings = { leave(onSettings) },
                    onScreens = { leave(onScreens) },
                    onAbout = { leave(onAbout) },
                    aboutDot = updateAvailable,
                    onActions = { item, bounds -> if (item.id != null) acting = item to bounds },
                    onOpen = { item ->
                        close {
                            onRegularChat()
                            val id = item.id
                            when {
                                id == null -> Unit
                                item.target != null -> vm.openConversationAt(id, item.target)
                                id == ui.conversationId -> Unit
                                item.running -> vm.switchTo(id)
                                else -> vm.openConversation(id)
                            }
                        }
                    },
                    selecting = selecting,
                    selected = selected,
                    onExitSelect = {
                        selecting = false
                        selected = emptySet()
                    },
                    onToggleSelect = { item ->
                        item.id?.let { id -> selected = if (id in selected) selected - id else selected + id }
                    },
                    onSelectAll = {
                        selected = if (selectableIds.isNotEmpty() && selectableIds.all { it in selected }) emptySet() else selectableIds
                    },
                    onDeleteSelected = {
                        val ids = selectableIds.filter { it in selected }
                        if (ids.isNotEmpty()) confirmingMany = ids
                    },
                    onUnarchiveSelected = {
                        val ids = selectableIds.filter { it in selected }
                        if (ids.isNotEmpty()) {
                            selecting = false
                            selected = emptySet()
                            vm.unarchiveConversations(ids)
                        }
                    },
                    onArchiveSelected = {
                        val ids = selectableIds.filter { it in selected }
                        if (ids.isNotEmpty()) {
                            selecting = false
                            selected = emptySet()
                            val archived = vm.archiveConversations(ids)
                            archiveBatch = ArchiveBatch(archived, ids.size - archived)
                        }
                    },
                    deleteBatch = deleteBatch,
                    archiveBatch = archiveBatch,
                    archiveUndo = archiveUndo,
                    onUndoArchive = {
                        val undo = archiveUndo
                        archiveUndo = null
                        undo?.let { vm.unarchiveConversation(it.id) }
                    },
                    archived = archivedRows,
                    archivedView = archivedView,
                    onOpenArchive = { archivedView = true },
                    onExitArchive = {
                        archivedView = false
                        selecting = false
                        selected = emptySet()
                    },
                    showProjectsSection = true,
                    collapsedProjects = collapsedProjects,
                    onToggleProject = vm::toggleProjectCollapsed,
                    onNewProject = { creatingProject = true },
                    onNewInProject = { pid -> close { vm.newConversation(pid); onRegularChat() } },
                    onProjectActions = { project, bounds -> actingProject = project to bounds },
                )
            },
            sideContent = if (screenDocked) ({
                val run = ui.conversationId?.let(operationRun)
                val liveFrame by (run?.frames ?: frames!!).collectAsState()
                var lastFrame by remember(ui.conversationId, runId) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(liveFrame) { liveFrame?.let { lastFrame = it } }
                val previewFrame = liveFrame ?: lastFrame.takeIf { ui.pip.mode == PipMode.Done }
                val showConversations = { preferConversations = true }
                val closeScreen = { preferConversations = true; vm.closePip() }
                if (run != null) InteractiveOperationScreen(run, previewFrame, ui.pip.mode, showConversations, closeScreen)
                else OperationScreenPane(previewFrame, ui.pip.mode, showConversations, closeScreen)
            }) else null,
            drawerGesturesEnabled = chatActive,
            compactContent = { navigation, detail ->
                ChatNavigationDrawer(
                    drawerContent = navigation,
                    drawerState = drawer,
                    contentOffset = {
                        val offset = drawer.currentOffset
                        val reveal = if (offset.isFinite()) (drawerWidthPx + offset).coerceIn(0f, drawerWidthPx.toFloat()) else 0f
                        reveal * (1f - backProgress.value)
                    },
                    onDismiss = { close() },
                    // \u5bf9\u8bdd\u9875\u4e0a\u4ece\u5de6\u5f80\u53f3\u5212\u62c9\u51fa\u4fa7\u680f(\u62d6\u7740\u8ddf\u624b);\u80fd\u5de6\u53f3\u6eda\u7684\u5185\u5bb9(\u5bbd\u8868\u683c\u3001\u4ee3\u7801\u5757\u7b49)\u5148\u81ea\u5df1\u6eda\u3002
                    // \u5c4f\u5e55\u8fb9\u7f18\u4fdd\u7559\u7ed9\u7cfb\u7edf\u8fd4\u56de;\u4fa7\u680f\u5f00\u7740\u65f6\u8fd4\u56de\u6536\u8d77\u4fa7\u680f,\u5173\u7740\u65f6\u4ea4\u56de\u7cfb\u7edf\u3002
                    gesturesEnabled = !menuOpen,
                ) { detail() }
            },
        ) {
            // \u4f7f\u7528\u62bd\u5c49\u540c\u4e00\u4efd\u5b9e\u65f6\u4f4d\u79fb,\u804a\u5929\u9875\u5bbd\u5ea6\u4e0d\u53d8,\u548c\u4fa7\u680f\u4e00\u8d77\u8ddf\u624b\u5e73\u79fb;\u4e0d\u80fd\u53ea\u5728\u677e\u624b\u540e\u64ad\u52a8\u753b\u3002
            // offset \u4f1a\u81ea\u52a8\u955c\u50cf RTL,\u548c Material \u62bd\u5c49\u7684\u8d77\u59cb\u8fb9\u4e00\u81f4\u3002
            Box(
                (if (permanent) Modifier else Modifier.offset {
                    val offset = drawer.currentOffset
                    val push = if (offset.isFinite()) (drawerWidthPx + offset).coerceIn(0f, drawerWidthPx.toFloat()) else 0f
                    IntOffset((push * (1f - backProgress.value)).roundToInt(), 0)
                }.fillMaxSize().graphicsLayer {
                    val offset = drawer.currentOffset
                    val progress = if (drawerWidthPx > 0 && offset.isFinite())
                        ((drawerWidthPx + offset) / drawerWidthPx).coerceIn(0f, 1f) * (1f - backProgress.value) else 0f
                    // \u73b0\u7248 Kimi \u7684\u804a\u5929\u9875\u9000\u6210\u4e00\u5f20\u6d6e\u8d77\u7684\u5361\u7247:\u4ec5\u7eb5\u5411\u7565\u7f29\u77ed,\u6587\u5b57\u4e0d\u88ab\u6a2a\u5411\u538b\u7a84\u3002
                    scaleY = 1f - 0.04f * progress
                    shape = DrawerCardShape(progress)
                    clip = progress > 0f
                    shadowElevation = 16.dp.toPx() * progress
                    // \u53c2\u8003\u56fe\u662f\u67d4\u548c\u7684\u56db\u5468\u9634\u5f71,\u51cf\u5f31 Android \u9ed8\u8ba4\u5411\u4e0b\u6295\u5c04\u7684\u91cd\u9634\u5f71\u3002
                    ambientShadowColor = drawerColors.floatShadow
                    spotShadowColor = drawerColors.floatShadow.copy(alpha = 0.18f)
                }.background(OrbitTheme.colors.bg).drawWithContent {
                    drawContent()
                    val offset = drawer.currentOffset
                    val progress = if (drawerWidthPx > 0 && offset.isFinite())
                        ((drawerWidthPx + offset) / drawerWidthPx).coerceIn(0f, 1f) * (1f - backProgress.value) else 0f
                    // \u6df1\u8272\u4e3b\u9898\u91cc\u9634\u5f71\u4e0d\u660e\u663e,\u7528\u4e3b\u9898\u7684\u7ec6\u63cf\u8fb9\u4fdd\u7559\u5361\u7247\u8fb9\u754c\u3002
                    if (drawerColors.isDark && progress > 0f) drawRoundRect(
                        color = drawerColors.edge.copy(alpha = drawerColors.edge.alpha * progress),
                        cornerRadius = CornerRadius(32.dp.toPx() * progress, 32.dp.toPx() * progress / (1f - 0.04f * progress)),
                        style = Stroke(1.dp.toPx()),
                    )
                }
                    .then(if (open) Modifier.clearAndSetSemantics {} else Modifier)
                    .testTag("drawer-chat")).fillMaxSize(),
            ) {
                CompositionLocalProvider(LocalOperationScreenDocked provides screenDocked) {
                    content {
                        preferConversations = true
                        if (!permanent) scope.launch { if (reduceMotion) drawer.snapTo(DrawerValue.Open) else drawer.open() }
                    }
                }
                // \u8ddf\u624b\u6de1\u5316\u804a\u5929\u5185\u5bb9,\u89c6\u89c9\u7126\u70b9\u7559\u5728\u4fa7\u680f;\u7ed8\u5236\u9636\u6bb5\u8bfb\u53d6\u4f4d\u79fb,\u4e0d\u8ba9\u6574\u9875\u6bcf\u5e27\u91cd\u7ec4\u3002
                if (!permanent) Box(Modifier.fillMaxSize().drawBehind {
                    val offset = drawer.currentOffset
                    val progress = if (drawerWidthPx > 0 && offset.isFinite())
                        ((drawerWidthPx + offset) / drawerWidthPx).coerceIn(0f, 1f) * (1f - backProgress.value) else 0f
                    drawRect(color = drawerColors.bg, alpha = 0.45f * progress)
                })
            }
        }
        acting?.let { (item, bounds) ->
            val id = item.id ?: return@let
            ConversationMenu(
                item, bounds, progress = { lift.value },
                onPin = { closeMenu { vm.setPinned(id, !item.pinned) } },
                onArchive = { closeMenu { archiveWithUndo(id, item.title) } },
                onUnarchive = { closeMenu { vm.unarchiveConversation(id) } },
                onRename = { closeMenu { renaming = item } },
                onTerminal = { closeMenu { activity?.let { a -> com.orbit.assistant.ui.terminal.TerminalLauncher.open(a, id, item.title) } } },
                onExport = { closeMenu { exporting = item } },
                onDelete = { closeMenu { confirming = item to vm.deleteImpact(id) } },
                onSelect = { closeMenu { archiveUndo = null; selecting = true; selected = setOf(id) } },
                onDismiss = { closeMenu() },
            )
        }
        actingProject?.let { (project, bounds) ->
            ProjectMenu(
                project, bounds, progress = { lift.value },
                onNewChat = { closeMenu { close { vm.newConversation(project.id); onRegularChat() } } },
                onRename = { closeMenu { renamingProject = project } },
                onTerminal = {
                    closeMenu {
                        activity?.let { a ->
                            com.orbit.assistant.ui.terminal.TerminalLauncher.openWorkspace(a, WorkspaceKey.Project(project.id), project.name)
                        }
                    }
                },
                onDelete = { closeMenu { confirmingProject = project to vm.projectDeleteImpact(project.id) } },
                onDismiss = { closeMenu() },
            )
        }
    }
    if (creatingProject) {
        ProjectNameDialog(
            title = stringResource(R.string.drawer_project_new_title),
            initial = "",
            confirmTag = "confirm-create-project",
            onSave = { name ->
                creatingProject = false
                vm.createProject(name)?.getOrNull()?.let { p ->
                    close { vm.newConversation(p.id); onRegularChat() }
                }
            },
            onDismiss = { creatingProject = false },
        )
    }
    renamingProject?.let { project ->
        ProjectNameDialog(
            title = stringResource(R.string.drawer_project_rename_title),
            initial = project.name,
            confirmTag = "confirm-rename-project",
            onSave = { name ->
                renamingProject = null
                vm.renameProject(project.id, name)
            },
            onDismiss = { renamingProject = null },
        )
    }
    confirmingProject?.let { (project, impact) ->
        DeleteProjectDialog(
            project = project,
            impact = impact,
            onConfirm = {
                confirmingProject = null
                vm.deleteProject(project.id)
            },
            onDismiss = { confirmingProject = null },
        )
    }
    renaming?.let { item ->
        RenameConversationDialog(
            item.title,
            onSave = { t ->
                renaming = null
                item.id?.let { vm.renameConversation(it, t) }
            },
            onDismiss = { renaming = null },
        )
    }
    confirming?.let { (item, impact) ->
        DeleteConversationDialog(
            item.title, impact,
            onConfirm = {
                confirming = null
                item.id?.let(vm::deleteConversation)
            },
            onDismiss = { confirming = null },
        )
    }
    confirmingMany?.let { ids ->
        // \u5f39\u7a97\u91cc\u8981\u5199\u51e0\u6761\u4efb\u52a1\u4f1a\u505c\u3001\u51e0\u6761\u5b9a\u65f6\u4efb\u52a1\u4fdd\u7559;\u6253\u5f00\u65f6\u7b97\u4e00\u6b21\u5c31\u591f
        val impacts = remember(ids) { ids.map(vm::deleteImpact) }
        DeleteManyConversationsDialog(
            count = ids.size,
            runningTasks = impacts.count { it.runningTask },
            schedules = impacts.sumOf { it.schedules },
            onConfirm = {
                confirmingMany = null
                selecting = false
                selected = emptySet()
                vm.deleteConversations(ids)
            },
            onDismiss = { confirmingMany = null },
        )
    }
    exporting?.let { item ->
        item.id?.let { id -> ExportConversationDialog(id, item.title, onDismiss = { exporting = null }) }
    }
}
}
