package com.orbit.assistant.chat.ui

import androidx.compose.foundation.gestures.scrollBy
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.ui.components.DirectionalIcon
import com.orbit.assistant.ui.components.GlassSurface
import com.orbit.assistant.voicecall.ui.CallRecordsSheet
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTaskView
import com.orbit.assistant.chat.ChecklistSource
import com.orbit.assistant.chat.SavedChecklistStore
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.RecommendedTask
import com.orbit.assistant.settings.TaskTemplate
import com.orbit.assistant.settings.RecommendedTaskStore
import com.orbit.assistant.ui.components.ActionSheet
import com.orbit.assistant.ui.components.SheetAction
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitLogo
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.ScrollToBottomButton
import com.orbit.assistant.ui.components.glassSource
import com.orbit.assistant.ui.components.rememberGlassBackdrop
import com.orbit.assistant.ui.components.scrollListToBottom
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitMotion
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.WordmarkWeight
import com.orbit.assistant.voice.HoldToTalk
import com.orbit.assistant.voice.VoiceSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.orbit.assistant.files.ui.DeviceFileBrowser
import com.orbit.assistant.settings.ui.PhoneSetupLine
import com.orbit.assistant.settings.ui.StatusCopy
import com.orbit.assistant.task.ui.RecommendedTaskDialog
import com.orbit.assistant.task.ui.SavedChecklistsScreen
import com.orbit.assistant.task.ui.TaskFillDialog
import com.orbit.assistant.ui.LocalAdaptiveLayout
import com.orbit.assistant.voice.ui.voiceDim
import com.orbit.assistant.workflow.ui.WorkflowsScreen

/**
 * \u5bf9\u8bdd\u9875:\u9876\u680f(\u5de6\u8fb9\u6253\u5f00\u4fa7\u680f\u3001\u4e2d\u95f4\u5bf9\u8bdd\u6807\u9898\u548c\u6b64\u523b\u5728\u505a\u4ec0\u4e48\u3001\u53f3\u8fb9\u65b0\u5bf9\u8bdd),\u5bf9\u8bdd\u5728\u9876\u680f\u548c\u73bb\u7483\u8f93\u5165\u680f\u4e4b\u95f4\u6eda\u52a8\u3002
 * \u8fdb\u884c\u4e2d\u662f\u4e00\u884c\u72b6\u6001\u52a0\u4e00\u6761\u7ad6\u7ebf\u6b65\u9aa4,\u4e0d\u5957\u5361\u7247;\u8981\u4f60\u5904\u7406\u65f6\u505c\u5728\u5f53\u524d\u6b65,\u4e0b\u9762\u4e00\u5f20\u767d\u5361;\u5b8c\u6210\u540e\u8fc7\u7a0b\u6536\u6210\u4e00\u884c,\u56de\u7b54\u76f4\u63a5\u6392\u5728\u80cc\u666f\u4e0a\u3002
 * Agent \u7684\u865a\u62df\u5c4f\u4ee5\u60ac\u6d6e\u5c0f\u7a97([AgentPip])\u76d6\u5728\u5bf9\u8bdd\u4e0a,\u4e0d\u5360\u5e03\u5c40\u3002
 */
@Composable
fun ChatScreen(
    vm: ChatViewModel,
    check: Prerequisites.Check,
    frames: StateFlow<Bitmap?>,
    webOpen: StateFlow<Boolean>,
    /** \u5c0f\u7a97\u76f4\u63a5\u64cd\u4f5c\u7684\u5165\u53e3(\u70b9/\u6ed1/\u8fd4\u56de\u6ce8\u5165\u5230\u865a\u62df\u5c4f);\u5c4f\u6ca1\u5efa\u597d\u6216\u4efb\u52a1\u7ed3\u675f\u65f6\u4e3a null\u3002 */
    pipInput: StateFlow<com.orbit.assistant.cap.phone.display.PipInput?> = MutableStateFlow(null),
    /** \u6b64\u523b\u6709\u865a\u62df\u5c4f(\u6216\u5f00\u7740\u7f51\u9875)\u7684\u4efb\u52a1\u6240\u5728\u7684\u4f1a\u8bdd:\u524d\u53f0\u6d3e\u51fa\u53bb\u7684\u4e8b\u6709\u753b\u9762\u65f6\u5c0f\u7a97\u8ddf\u5b83\u3002 */
    screens: StateFlow<Set<String>> = MutableStateFlow(emptySet()),
    /** \u5c0f\u7a97\u76ee\u6807 App \u7684\u58f0\u97f3\u88ab\u7528\u6237\u6062\u590d\u8fc7:\u58f0\u97f3\u6309\u94ae\u663e\u793a\u300c\u9759\u97f3\u300d,\u5426\u5219\u300c\u6062\u590d\u58f0\u97f3\u300d\u3002 */
    pipSoundOn: StateFlow<Boolean> = MutableStateFlow(false),
    /** \u7528\u6237\u5728\u8bbe\u7f6e\u91cc\u5f00\u4e86\u300c\u5141\u8bb8\u6211\u5728\u5c0f\u7a97\u91cc\u76f4\u63a5\u64cd\u4f5c\u300d\u3002 */
    pipOperateEnabled: Boolean = false,
    reduceMotion: Boolean,
    /** \u5de6\u4e0a\u89d2\u83dc\u5355:\u6253\u5f00\u4fa7\u680f\u3002 */
    onOpenDrawer: () -> Unit,
    /** \u88ab\u62e6\u4e0b\u7684\u63d0\u793a\u91cc\u7684\u300c\u53bb\u8bbe\u7f6e\u300d\u3002 */
    openSettings: () -> Unit,
    /** \u7528\u91cf\u9762\u677f\u91cc\u7684\u300c\u67e5\u770b Token \u7528\u91cf\u300d:\u8df3\u5230\u8bbe\u7f6e\u91cc\u7684 Token \u7528\u91cf\u9875\u3002 */
    openUsage: () -> Unit = {},
    /** \u300c\uff0b\u300d\u9762\u677f\u91cc\u7684\u300c\u6d4f\u89c8\u5668\u300d:\u6253\u5f00\u5185\u7f6e\u6d4f\u89c8\u5668\u3002 */
    onOpenBrowser: () -> Unit = {},
    openRun: (String) -> Unit = {},
    /** \u4efb\u52a1\u8981\u7528\u624b\u673a\u800c\u624b\u673a\u64cd\u4f5c\u6ca1\u51c6\u5907\u597d:\u5728\u90a3\u8f6e\u95ee\u7b54\u4e0b\u9762\u653e\u4e00\u884c\u53bb\u8bbe\u7f6e(\u914d\u4e0d\u4e0a\u5177\u4f53\u8f6e\u6b21\u65f6\u6302\u5728\u6700\u540e)\u3002 */
    phoneSetupNeed: com.orbit.assistant.cap.phone.setup.PhoneSetupPrompt.Need? = null,
    openPhoneSetup: () -> Unit = {},
    /** \u8f93\u5165\u680f\u6309\u4f4f\u8bf4\u8bdd\u4ece\u8fd9\u91cc\u5f00\u4f1a\u8bdd;null \u65f6\u53ea\u80fd\u6253\u5b57\u3002 */
    voice: VoiceSource? = null,
    /** \u300c\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165\u300d\u91cc\u7684\u300c\u53bb\u9009\u300d\u3002 */
    openSpeechModel: () -> Unit = {},
    /** \u8f93\u5165\u6846\u91cc\u8fd8\u6ca1\u53d1\u51fa\u7684\u5b57\uff0c\u4ea4\u7ed9\u300c\u6559 Orbit\u300d\u9884\u586b\uff0c\u4e0d\u4f1a\u81ea\u5df1\u5f00\u59cb\u3002 */
    onOpenTeach: (String) -> Unit = {},
    /** \u9996\u9875\u63a8\u8350\u4efb\u52a1\u3002\u4e0d\u4f20\u65f6\u7528\u672c\u673a\u4fdd\u5b58\u7684\u90a3\u4e00\u4efd;\u6d4b\u8bd5\u4f20\u5165\u5355\u72ec\u7684\u5b58\u50a8,\u907f\u514d\u6539\u5230\u7528\u6237\u7684\u6570\u636e\u3002 */
    recommendations: RecommendedTaskStore? = null,
    checklists: SavedChecklistStore? = null,
    workflows: com.orbit.assistant.workflow.WorkflowRuntime? = null,
    /** \u4eba\u683c\u9009\u62e9\u5668\u91cc\u7684\u300c\u7ba1\u7406\u4eba\u683c\u300d:\u6253\u5f00\u8bbe\u7f6e\u91cc\u7684\u4eba\u683c\u9875\u3002 */
    onOpenPersonas: () -> Unit = {},
    /** \u8f93\u5165\u680f\u7684\u542c\u7b52\u6309\u94ae:\u8fdb\u8bed\u97f3\u901a\u8bdd;\u4e3a null \u65f6\u4e0d\u663e\u793a(\u6b63\u5e38\u5e38\u9a7b,\u4e0d\u53ef\u7528\u65f6\u8fdb\u95e8\u7981\u9875\u5f15\u5bfc)\u3002 */
    onVoiceCall: (() -> Unit)? = null,
    /** \u524d\u53f0\u6d3e\u51fa\u7684\u4e00\u4ef6\u7684\u300c\u67e5\u770b\u8be6\u7ec6\u8fc7\u7a0b\u300d:\u6253\u5f00\u5b83\u8fd9\u6b21\u8fd0\u884c\u7684\u8fc7\u7a0b,\u627e\u4e0d\u5230\u8fd0\u884c\u65f6\u6253\u5f00\u5b83\u7684\u5bf9\u8bdd(\u9636\u6bb5\u51b3\u5b9a\u8ba4\u54ea\u6b21\u8fd0\u884c)\u3002 */
    openDeskRun: (taskId: String, phase: com.orbit.assistant.core.frontdesk.DeskTaskPhase) -> Unit = { _, _ -> },
    /** \u53f3\u4e0a\u89d2 ⋯ \u91cc\u7684\u300c\u901a\u8bdd\u8bbe\u7f6e\u300d\u3002 */
    openCallSettings: () -> Unit = {},
) {
    val checklistStore = checklists ?: (LocalContext.current.applicationContext as? OrbitApp)?.savedChecklists
    val workflowRuntime = workflows ?: (LocalContext.current.applicationContext as? OrbitApp)?.workflows
    val recommendationStore = recommendations
        ?: (LocalContext.current.applicationContext as? OrbitApp)?.recommendedTasks
    val appContext = LocalContext.current.applicationContext
    val recommendedTasksFlow = remember(recommendationStore) {
        recommendationStore?.also {
            it.ensureLoaded(seed = { ChatCopy.recommendationSeeds() }, retired = { ChatCopy.retiredRecommendationSeeds(appContext) })
        }?.tasks
            ?: MutableStateFlow<List<RecommendedTask>>(emptyList())
    }
    val recommendedTasks by recommendedTasksFlow.collectAsState()
    val ui by vm.ui.collectAsState()
    val projects by vm.projects.collectAsState()
    val currentProject = remember(projects, ui.projectId) { ui.projectId?.let { pid -> projects.firstOrNull { it.id == pid } } }
    var deviceBrowserConversation by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ui.conversationId, deviceBrowserConversation) {
        if (deviceBrowserConversation != null && deviceBrowserConversation != vm.ui.value.conversationId) deviceBrowserConversation = null
    }
    deviceBrowserConversation?.takeIf { it == ui.conversationId }?.let { id ->
        DeviceFileBrowser(vm, id) { deviceBrowserConversation = null }
    }
    val pendingJump by vm.jump.collectAsState()
    val callLog by remember(ui.conversationId) { vm.calls(ui.conversationId) }.collectAsState(emptyList())
    val calls = remember(ui.exchanges, callLog) { callMarks(ui.exchanges, callLog) }
    val others by vm.otherRunning.collectAsState()
    val keptAny by vm.keptPage.collectAsState()
    // \u53ea\u7ba1\u8fd9\u4e2a\u5bf9\u8bdd\u7559\u4e0b\u7684\u90a3\u4e00\u9875
    val kept = keptAny?.takeIf { it.conversationId == ui.conversationId }
    val live by frames.collectAsState()
    val webLive by webOpen.collectAsState()
    val pipInputLive by pipInput.collectAsState()
    // \u4efb\u52a1\u4e00\u7ed3\u675f\u865a\u62df\u5c4f\u5c31\u91ca\u653e\u4e86;\u5b8c\u6210\u65f6\u5c0f\u7a97\u8fd8\u8981\u505c\u7559\u51e0\u79d2\u6253\u52fe,\u7ee7\u7eed\u663e\u793a\u6700\u540e\u4e00\u5e27
    var lastFrame by remember { mutableStateOf<Bitmap?>(null) }
    var lastFrameWasWeb by remember { mutableStateOf(false) }
    LaunchedEffect(live, webLive, ui.pip.mode) {
        live?.let {
            lastFrame = it
            if (webLive) lastFrameWasWeb = true
            else if (ui.pip.mode != PipMode.Done) lastFrameWasWeb = false
        }
    }
    val frame = live ?: lastFrame.takeIf { ui.pip.visible && ui.pip.mode == PipMode.Done }
    val webContent = if (ui.pip.mode == PipMode.Done) lastFrameWasWeb else webLive
    // \u524d\u53f0\u63a5\u7684\u4f1a\u8bdd\u81ea\u5df1\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u65f6,\u5c0f\u7a97\u8ddf\u5b83\u6d3e\u51fa\u53bb\u7684\u4e8b:\u5728\u505a\u6216\u8981\u4f60\u5904\u7406\u3001\u6709\u753b\u9762\u7684\u51e0\u4ef6\u91cc,\u8981\u4f60\u5904\u7406\u7684\u4f18\u5148,\u518d\u53d6\u6700\u8fd1\u52a8\u8fc7\u7684;
    // \u8ba9\u670d\u52a1\u663e\u793a\u5b83,\u753b\u9762\u8ddf\u7740\u6362\u3002\u653e\u5927\u3001\u5173\u6389\u8bb0\u5728\u9875\u9762\u91cc,\u6309\u4e8b\u60c5\u5206\u5f00;\u4e0d\u6b62\u4e00\u4ef6\u5728\u529e\u65f6\u5c0f\u7a97\u4e0a\u5199\u662f\u54ea\u4ef6
    val screenTasks by screens.collectAsState()
    val deskPip = if (ui.pip.visible) null else ui.deskTasks
        .filter { (it.state == DeskTaskPhase.Running || it.state == DeskTaskPhase.NeedsYou) && it.taskId in screenTasks }
        .sortedWith(compareBy<DeskTaskView> { if (it.state == DeskTaskPhase.NeedsYou) 0 else 1 }.thenByDescending { it.updatedAt })
        .firstOrNull()
    LaunchedEffect(deskPip?.taskId) { deskPip?.let { vm.showDeskScreen(it.taskId) } }
    var deskPipExpanded by remember(ui.conversationId) { mutableStateOf<String?>(null) }
    var deskPipClosed by remember(ui.conversationId) { mutableStateOf(emptySet<String>()) }
    val pip = deskPip?.let {
        PipUi(
            visible = true, mode = if (it.state == DeskTaskPhase.NeedsYou) PipMode.NeedsYou else PipMode.Running,
            expanded = deskPipExpanded == it.taskId && it.taskId !in deskPipClosed, closed = it.taskId in deskPipClosed,
        )
    } ?: ui.pip
    val pipLabel = deskPip?.title?.takeIf { trayOrder(ui.deskTasks).size > 1 }
    // \u6ce8\u518c\u6587\u5b57\u7684 Android \u72b6\u6001\u4fdd\u5b58;\u5e73\u65f6\u7531\u8fdb\u7a0b\u5185\u7684 ViewModel \u7ba1\u7406\u5b8c\u6574\u4f1a\u8bdd\u8349\u7a3f\u3002
    rememberSaveable(vm, saver = androidx.compose.runtime.saveable.listSaver(
        save = { model: ChatViewModel -> model.saveDraftTexts() },
        restore = { saved -> vm.also { it.restoreDraftTexts(saved) } },
    )) { vm }
    val input = ui.input
    // \u63a8\u8350\u4efb\u52a1\u53ef\u4ee5\u76f4\u63a5\u586b\u8fdb\u7a7a\u8f93\u5165\u6846;\u5df2\u6709\u5185\u5bb9\u65f6\u5148\u786e\u8ba4,\u4e0d\u80fd\u56e0\u8bef\u89e6\u628a\u8349\u7a3f\u6362\u6389\u3002
    var pendingExample by rememberSaveable(ui.conversationId) { mutableStateOf<String?>(null) }
    var showUsage by rememberSaveable(ui.conversationId) { mutableStateOf(false) }
    var showRecords by rememberSaveable(ui.conversationId) { mutableStateOf(false) }
    var showTasks by rememberSaveable(ui.conversationId) { mutableStateOf(false) }
    var showChecklists by remember(ui.conversationId) { mutableStateOf(false) }
    var checklistIncoming by remember(ui.conversationId) { mutableStateOf<ChecklistSource?>(null) }
    var pendingChecklistDraft by remember(ui.conversationId) { mutableStateOf<String?>(null) }
    var showWorkflows by rememberSaveable { mutableStateOf(false) }
    // \u9762\u677f\u5f00\u7740\u65f6\u9009\u7167\u7247\u4f1a\u628a\u9996\u9875\u7684\u8349\u7a3f\u63d0\u5347\u6210\u5bf9\u8bdd(id \u4ece null \u53d8\u6210\u65b0\u503c),\u6240\u4ee5\u4e0d\u8ddf\u5bf9\u8bdd id \u7ed1;\u6362\u5bf9\u8bdd\u65f6\u7528\u6237\u672c\u6765\u5c31\u4f1a\u5148\u5173\u6389
    var showPlus by rememberSaveable { mutableStateOf(false) }
    var showMainModel by rememberSaveable(ui.conversationId) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var saveTaskPrompt by remember(ui.conversationId) { mutableStateOf<String?>(null) }
    var fillTaskPrompt by rememberSaveable(ui.conversationId) { mutableStateOf<String?>(null) }
    var fillTaskTitle by rememberSaveable(ui.conversationId) { mutableStateOf("") }
    val fillDraft: (String) -> Unit = { prompt ->
        if (vm.ui.value.input.isEmpty()) vm.input(prompt) else pendingExample = prompt
    }
    val pickTask: (RecommendedTask) -> Unit = { task ->
        if (task.fillIn && TaskTemplate.fields(task.prompt).isNotEmpty()) {
            fillTaskTitle = task.title
            fillTaskPrompt = task.prompt
        } else fillDraft(task.prompt)
    }
    // \u63a8\u5e7f\u5361\u70b9\u4e86\u76f4\u63a5\u53d1;\u8f93\u5165\u6846\u91cc\u5df2\u7ecf\u6709\u8349\u7a3f\u3001\u9644\u4ef6\u6216\u5f15\u7528,\u6216\u8005\u6b64\u523b\u53d1\u4e0d\u51fa\u53bb(\u8fd8\u6ca1\u914d\u597d\u6a21\u578b\u3001\u6b63\u5728\u5b66\u4e60……)\u65f6,\u9000\u56de\u586b\u8fdb\u8f93\u5165\u6846
    val sendTask: (RecommendedTask) -> Unit = { task ->
        val now = vm.ui.value
        val clean = now.input.isEmpty() && now.attachments.isEmpty() && now.quote == null
        if (!clean || !vm.send(task.prompt, check)) pickTask(task)
    }
    var retryFailures by remember { mutableStateOf<Pair<String, String>?>(null) }
    var voiceHolding by remember { mutableStateOf(false) }
    var editRequest by remember { mutableIntStateOf(0) }
    var composerHeight by rememberSaveable { mutableIntStateOf(0) }
    var topHeight by rememberSaveable { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // \u4ece\u641c\u7d22\u6216\u6587\u4ef6\u5e93\u8df3\u8fc7\u6765\u65f6,\u77ed\u6682\u9ad8\u4eae\u76ee\u6807\u884c;\u65b0\u8df3\u8f6c\u5e26\u65b0 serial,\u4f1a\u91cd\u65b0\u8ba1\u65f6\u3002
    var jumpHighlight by remember { mutableStateOf<ChatJump?>(null) }
    LaunchedEffect(jumpHighlight) {
        val active = jumpHighlight ?: return@LaunchedEffect
        delay(JUMP_HIGHLIGHT_MS)
        if (jumpHighlight == active) jumpHighlight = null
    }

    var cardFlash by remember { mutableStateOf<CardFlash?>(null) }
    LaunchedEffect(cardFlash) {
        val active = cardFlash ?: return@LaunchedEffect
        delay(JUMP_HIGHLIGHT_MS)
        if (cardFlash == active) cardFlash = null
    }

    // \u53ea\u6709\u539f\u672c\u8ddf\u7740\u6700\u65b0\u6d88\u606f\u65f6\u624d\u7ee7\u7eed\u8ddf\u968f\u3002\u8fd9\u4e2a\u72b6\u6001\u4e0e\u5217\u8868\u4f4d\u7f6e\u4e00\u8d77\u8de8\u9875\u9762\u4fdd\u5b58\u3002
    var followingTail by rememberSaveable { mutableStateOf(true) }
    var scrollingToBottom by remember(ui.conversationId) { mutableStateOf(false) }
    var scrollToBottomJob by remember(ui.conversationId) { mutableStateOf<Job?>(null) }
    var previousScrollMarker by rememberSaveable { mutableStateOf<String?>(null) }
    var previousConversation by rememberSaveable { mutableStateOf<String?>(null) }
    val tailThresholdPx = with(density) { 240.dp.roundToPx() }
    LaunchedEffect(listState, tailThresholdPx) {
        var wasScrolling = false
        snapshotFlow { listState.isScrollInProgress to listState.nearTail(tailThresholdPx) }.collect { (scrolling, nearTail) ->
            if (!scrollingToBottom && (scrolling || wasScrolling)) followingTail = nearTail
            wasScrolling = scrolling
        }
    }

    // \u8fd4\u56de\u804a\u5929\u65f6\u540c\u4e00\u6761\u5185\u5bb9\u4e0d\u91cd\u65b0\u6eda\u52a8\uff1b\u65b0\u8fdb\u5c55\u4ec5\u5728\u8ddf\u968f\u672b\u5c3e\u65f6\u6eda\u52a8\u3002
    // \u76ee\u6807\u884c\u76f4\u63a5\u7531\u5f53\u524d UI \u72b6\u6001\u8ba1\u7b97:layoutInfo \u8fd8\u662f\u4e0a\u4e00\u5e27\u7684\u6d4b\u91cf\u7ed3\u679c,\u53d1\u9001\u540e\u7acb\u5373\u8bfb\u5b83\u4f1a\u6eda\u5230\u65e7\u7684\u672b\u5c3e\u3002
    val last = ui.exchanges.lastOrNull()
    val setupRow = phoneSetupRow(phoneSetupNeed, ui.conversationId, ui.exchanges)
    // \u524d\u53f0\u6d3e\u51fa\u53bb\u3001\u6b64\u523b\u5728\u7b49\u4f60\u7684\u51e0\u4ef6:\u5bf9\u8bdd\u672b\u5c3e\u5404\u4e00\u5f20\u95ee\u9898\u5361
    val needs = ui.deskTasks.filter { it.need != null }.map { it.taskId }
    val rowCount = chatItemCount(ui.exchanges, kept, setupRow, hasBlocked = ui.blocked != null, calls, needs)
    val canScrollForward by remember { derivedStateOf { listState.canScrollForward } }
    val showScrollToBottom = ui.exchanges.isNotEmpty() && !followingTail && canScrollForward
    val scrollMarker = "${ui.conversationId}:${ui.exchanges.size}:${last?.steps?.size}:${last?.steers?.size}:${last?.status?.hashCode()}:${ui.blocked?.hashCode()}" +
        ":${callLog.size}:${callLog.lastOrNull()?.endMs}"
    val jump = pendingJump?.takeIf { it.conversationId == ui.conversationId }
    // \u76ee\u6807\u884c\u7684\u9ad8\u4eae:\u53ea\u5728\u76ee\u6807\u8fd8\u662f\u5f53\u524d\u5bf9\u8bdd\u65f6\u7b97\u3002
    val highlightKey = cardFlash?.takeIf { it.conversationId == ui.conversationId }?.key ?: jumpHighlight
        ?.takeIf { it.conversationId == ui.conversationId }
        ?.let { chatTargetKey(ui.exchanges, it.target) }
    val openDeskTask: (String) -> Unit = { id ->
        val view = ui.deskTasks.firstOrNull { it.taskId == id }
        openDeskRun(id, view?.state ?: DeskTaskPhase.Done)
    }
    // \u6eda\u5230\u524d\u53f0\u6d3e\u51fa\u7684\u4e00\u4ef6\u4efb\u52a1\u7684\u95ee\u9898\u5361\u5e76\u77ed\u6682\u9ad8\u4eae;\u5b83\u6b64\u523b\u4e0d\u5728\u7b49\u4f60(\u6ca1\u6709\u95ee\u9898\u5361)\u65f6\u8fd4\u56de false
    val jumpToNeed: (String) -> Boolean = { taskId ->
        val key = needCardKey(taskId)
        val index = chatItemKeys(ui.exchanges, kept, setupRow, hasBlocked = ui.blocked != null, calls, needs).indexOf(key)
        if (index < 0) false
        else {
            scrollToBottomJob?.cancel()
            followingTail = false
            scope.launch { if (reduceMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index) }
            cardFlash = CardFlash(ui.conversationId, key, System.nanoTime())
            true
        }
    }
    LaunchedEffect(scrollMarker, jump) {
        // \u4ece\u641c\u7d22\u6216\u6587\u4ef6\u5e93\u8fc7\u6765:\u5148\u6eda\u5230\u76ee\u6807\u6d88\u606f,\u671f\u95f4\u4e0d\u8981\u8ddf\u672b\u5c3e;\u76ee\u6807\u4e0d\u5728\u4e86\u5c31\u9000\u56de\u539f\u6765\u7684\u903b\u8f91\u3002
        if (jump != null) {
            val keys = chatItemKeys(ui.exchanges, kept, setupRow, hasBlocked = ui.blocked != null, calls, needs)
            val index = chatTargetKey(ui.exchanges, jump.target)?.let(keys::indexOf) ?: -1
            if (index >= 0) {
                previousScrollMarker = scrollMarker
                previousConversation = ui.conversationId
                scrollToBottomJob?.cancel()
                followingTail = false
                listState.scrollToItem(index)
                jumpHighlight = jump
                vm.consumeJump(jump)
                return@LaunchedEffect
            }
            vm.consumeJump(jump)
        }
        if (previousScrollMarker == scrollMarker) return@LaunchedEffect
        val firstEntry = previousScrollMarker == null
        val changedConversation = previousConversation != ui.conversationId
        previousScrollMarker = scrollMarker
        previousConversation = ui.conversationId
        if (changedConversation) {
            scrollToBottomJob?.cancel()
            followingTail = true
        }
        if (!firstEntry && !changedConversation && !followingTail) return@LaunchedEffect
        if (rowCount > 0) {
            if (firstEntry || changedConversation || reduceMotion) listState.scrollToItem(rowCount - 1)
            else listState.animateScrollToItem(rowCount - 1)
        }
    }
    // \u6d41\u5f0f\u6587\u5b57\u589e\u957f\u65f6\u8ddf\u4f4f\u5e95\u90e8\uff1b\u7528\u6237\u4e3b\u52a8\u5411\u4e0a\u7ffb\u770b\u8fc7\u7a0b\u65f6\u4e0d\u62c9\u56de\u53bb\u3002
    LaunchedEffect(last?.draft?.length) {
        if (last?.draft.isNullOrEmpty() || !followingTail || listState.isScrollInProgress) return@LaunchedEffect
        val layout = listState.layoutInfo
        val end = layout.totalItemsCount - 1
        val draft = layout.visibleItemsInfo.firstOrNull { it.index == end } ?: return@LaunchedEffect
        val tailGap = draft.offset + draft.size - layout.viewportEndOffset
        if (tailGap > with(density) { 240.dp.roundToPx() }) return@LaunchedEffect
        val viewport = layout.viewportEndOffset - layout.viewportStartOffset
        val offset = (draft.size - viewport + with(density) { 12.dp.roundToPx() }).coerceAtLeast(0)
        listState.scrollToItem(end, offset)
    }

    // \u8f93\u5165\u680f\u53d8\u9ad8(\u591a\u534a\u662f\u8f93\u5165\u6cd5\u5f39\u8d77,\u4e5f\u53ef\u80fd\u662f\u9644\u4ef6\u3001\u591a\u884c\u8f93\u5165):\u539f\u672c\u8ddf\u7740\u6700\u65b0\u6d88\u606f\u65f6,\u5bf9\u8bdd\u6d41\u4e00\u8d77\u5f80\u4e0a\u9876\u540c\u6837\u7684\u8ddd\u79bb,
    // \u6700\u540e\u4e00\u6761\u4ecd\u8d34\u7740\u8f93\u5165\u680f;\u7528\u6237\u6b63\u5f80\u4e0a\u7ffb\u770b\u65f6\u4e0d\u52a8\u3002\u53d8\u77ee\u65f6\u5217\u8868\u5230\u5e95\u81ea\u5df1\u4f1a\u6536\u56de\u6765\u3002
    var lastComposerHeight by remember { mutableIntStateOf(composerHeight) }
    LaunchedEffect(composerHeight) {
        val grown = composerHeight - lastComposerHeight
        lastComposerHeight = composerHeight
        if (grown > 0 && followingTail && !listState.isScrollInProgress) listState.scrollBy(grown.toFloat())
    }

    val context = LocalContext.current

    val c = OrbitTheme.colors
    val backdrop = rememberGlassBackdrop()
    /** \u957f\u6309\u4e86\u7684\u90a3\u6761\u6d88\u606f;\u83dc\u5355\u5f00\u7740(\u6536\u8d77\u7684\u52a8\u753b\u653e\u5b8c\u624d\u6e05\u6389)\u3002 */
    var menu by remember { mutableStateOf<MessageTarget?>(null) }
    var queueActions by remember(ui.conversationId) { mutableStateOf<com.orbit.assistant.task.QueuedFollowUp?>(null) }
    /** \u9009\u4e86\u300c\u9009\u62e9\u6587\u5b57\u300d\u7684\u90a3\u6761:\u5b83\u6362\u56de\u7cfb\u7edf\u7684\u957f\u6309\u9009\u4e2d;\u6362\u5bf9\u8bdd\u65f6\u6e05\u6389\u3002 */
    var selecting by remember(ui.conversationId) { mutableStateOf<String?>(null) }
    /** \u83dc\u5355\u51fa\u73b0\u7684\u8fdb\u5ea6:0 \u662f\u6ca1\u6709,1 \u662f\u5b8c\u5168\u51fa\u6765;\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u5230\u4f4d\u3002 */
    val lift = remember { Animatable(0f) }
    val adaptive = LocalAdaptiveLayout.current
    val screenDocked = LocalOperationScreenDocked.current
    LaunchedEffect(adaptive) {
        menu = null
        lift.snapTo(0f)
    }
    LaunchedEffect(menu) {
        if (menu != null) {
            if (reduceMotion) lift.snapTo(1f) else lift.animateTo(1f, tween(MENU_IN_MS, easing = OrbitMotion.Decelerate))
        }
    }
    LaunchedEffect(ui.pendingSharedDraft, ui.sharedDraft) {
        if (ui.pendingSharedDraft != null || ui.sharedDraft != null) {
            pendingExample = null
            fillTaskPrompt = null
            pendingChecklistDraft = null
            showChecklists = false
            showWorkflows = false
            if (menu != null) {
                lift.snapTo(0f)
                menu = null
            }
        }
    }
    /** \u6536\u8d77\u83dc\u5355:\u5012\u7740\u653e\u4e00\u904d\u51fa\u73b0\u7684\u52a8\u753b,\u653e\u5b8c\u518d\u6e05\u6389;[then] \u5f53\u573a\u505a\u3002 */
    fun closeMenu(then: () -> Unit = {}) {
        then()
        scope.launch {
            if (reduceMotion) lift.snapTo(0f) else lift.animateTo(0f, tween(MENU_OUT_MS, easing = OrbitMotion.Decelerate))
            menu = null
        }
    }
    val menuHost = remember(selecting) { MessageMenuHost(selecting) { menu = it } }
    val menuOpen = menu != null
    /** \u7a7a\u5bf9\u8bdd:\u53ea\u6709\u95ee\u5019\u548c\u63a8\u8350\u5361\u7247,\u5de6\u53f3\u4e0d\u5957\u6d88\u606f\u5217\u8868\u90a3\u5708\u7559\u767d,\u7531\u5361\u7247\u81ea\u5df1\u548c\u8f93\u5165\u680f\u5bf9\u9f50\u3002 */
    val emptyConversation = ui.exchanges.isEmpty() && ui.blocked == null && calls.isEmpty()
    PageBackground {
        CompositionLocalProvider(LocalMessageMenu provides menuHost) {
            LazyColumn(
                Modifier.fillMaxSize().testTag("chat-list").behindMenu(menuOpen) { lift.value }.voiceDim(voiceHolding, reduceMotion).glassSource(backdrop),
                state = listState,
                contentPadding = with(density) {
                    PaddingValues(
                        start = if (emptyConversation) 0.dp else 16.dp, end = if (emptyConversation) 0.dp else 16.dp,
                        top = topHeight.toDp() + 4.dp, bottom = composerHeight.toDp() + 12.dp,
                    )
                },
            ) {
                if (emptyConversation) {
                    item("empty") {
                        EmptyState(ui.conversationId, Modifier.fillParentMaxHeight(), reduceMotion = reduceMotion, onPick = pickTask, onSend = sendTask)
                    }
                }
                ui.exchanges.forEachIndexed { i, ex ->
                    callMarkRows(calls.before(i), highlightKey, reduceMotion)
                    timeMarkAt(ui.exchanges, i, calls)?.let { at -> item(timeMarkKey(i)) { TimeMarkLine(at, timeMarkKey(i)) } }
                    val backgroundNote = i == ui.exchanges.lastIndex && ui.operatingPhone && !screenDocked
                    exchange(
                        i, ex, ui.conversationId, ui.takeoverStage, vm, reduceMotion, backgroundNote, openRun, kept,
                        highlightKey = highlightKey,
                        joinedAbove = replyJoinsAbove(ui.exchanges, i, calls),
                        joinedBelow = replyJoinsAbove(ui.exchanges, i + 1, calls),
                        recover = { resume ->
                            val label = if (resume) R.string.chat_resume_request else R.string.chat_restart_request
                            vm.send(context.getString(label, ex.goal), check)
                        },
                    )
                    // \u300c\u53bb\u8bbe\u7f6e\u300d\u6302\u5728\u53d1\u73b0\u624b\u673a\u6ca1\u5c31\u7eea\u7684\u90a3\u4e00\u8f6e\u540e\u9762;\u914d\u4e0d\u4e0a\u5177\u4f53\u8f6e\u6b21\u65f6(\u4e0b\u9762)\u7167\u65e7\u6302\u5728\u6700\u540e
                    if (setupRow == i) item("ps$i") { PhoneSetupLine(openPhoneSetup) }
                }
                callMarkRows(calls.tail, highlightKey, reduceMotion)
                deskNeedRows(ui.deskTasks, highlightKey, reduceMotion, vm::answerDeskTask, vm::cancelDeskTask, vm)
                if (setupRow == -1) item("phone-setup") { PhoneSetupLine(openPhoneSetup) }
                ui.blocked?.let { problems ->
                    item("blocked") {
                        NeedCard(
                            stringResource(R.string.chat_cannot_start),
                            stringResource(R.string.chat_missing, problems.joinToString(stringResource(R.string.list_sep)) { StatusCopy.banner(it).title }),
                        ) {
                            CardButton(stringResource(R.string.ok_got_it), onClick = vm::dismissBlocked)
                            CardButton(stringResource(R.string.chat_go_settings), primary = true, onClick = { vm.dismissBlocked(); openSettings() })
                        }
                    }
                }
            }
        }

        Column(Modifier.behindMenu(menuOpen) { lift.value }.onSizeChanged { topHeight = it.height }) {
            // \u60ac\u6d6e\u73bb\u7483\u4e09\u5757:\u5de6\u7ec4(\u83dc\u5355\u3001\u65b0\u5bf9\u8bdd) / \u6807\u9898 / \u53f3\u7ec4(\u901a\u8bdd\u3001\u66f4\u591a),\u4e0d\u94fa\u4e00\u6574\u6761
            Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)) {
                // \u6807\u9898\u6309\u6574\u884c\u5c45\u4e2d,\u4e0d\u8ddf\u7740\u4e24\u8fb9\u6324
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    // \u5de6\u53f3\u5404\u4e00\u5757\u73bb\u7483,\u7ec4\u91cc\u51e0\u4e2a\u56fe\u6807\u5171\u7528\u8fd9\u4e00\u5757\u5e95:\u5de6\u8fb9\u83dc\u5355 + \u65b0\u5bf9\u8bdd,\u53f3\u8fb9\u901a\u8bdd + \u66f4\u591a
                    GlassSurface(backdrop = backdrop, modifier = Modifier.align(Alignment.CenterStart), shape = TopBarShape) {
                        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            // \u522b\u7684\u5bf9\u8bdd\u91cc\u8fd8\u6709\u4efb\u52a1\u5728\u8dd1(\u5e76\u884c\u65f6):\u83dc\u5355\u53f3\u4e0a\u89d2\u4e00\u4e2a\u5c0f\u5706\u70b9,\u4fa7\u680f\u300c\u8fdb\u884c\u4e2d\u300d\u91cc\u80fd\u5207\u8fc7\u53bb
                            if (!adaptive.hasNavigation || screenDocked) {
                                TopBarIcon(OrbitIcons.Menu, stringResource(R.string.chat_menu), "chat-menu", badge = others.isNotEmpty(), onClick = onOpenDrawer)
                            }
                            TopBarIcon(OrbitIcons.New, stringResource(R.string.chat_new), "chat-new", enabled = vm.canSwitch()) { vm.newConversation() }
                        }
                    }
                    GlassSurface(backdrop = backdrop, modifier = Modifier.align(Alignment.Center), shape = TopBarShape) {
                        Row(Modifier.clip(TopBarShape).clickable(role = Role.Button, onClickLabel = stringResource(R.string.chat_usage_title)) { showUsage = true }
                            .testTag("chat-usage-title").height(OrbitSize.IconButton + 4.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OrbitLogo(22.dp, Modifier.padding(horizontal = 2.dp))
                        }
                    }
                    GlassSurface(backdrop = backdrop, modifier = Modifier.align(Alignment.CenterEnd), shape = TopBarShape) {
                        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            // \u8bed\u97f3\u901a\u8bdd\u662f\u6574\u6bb5\u5bf9\u8bdd\u7684\u4e8b,\u5165\u53e3\u653e\u9876\u680f,\u4e0d\u6324\u5728\u8f93\u5165\u6846\u91cc
                            if (onVoiceCall != null) {
                                TopBarIcon(OrbitIcons.Handset, stringResource(R.string.voicecall_menu), "chat-call", onClick = onVoiceCall)
                            }
                            ChatMoreMenu(
                                backdrop, canSwitch = vm.canSwitch(),
                                onNew = { vm.newConversation() },
                                onRecords = { showRecords = true },
                                onTasks = { showTasks = true },
                                onCallSettings = openCallSettings,
                                bare = true,
                            )
                        }
                    }
                }
                if (currentProject != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        GlassSurface(backdrop = backdrop, modifier = Modifier.testTag("chat-project-pill")) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(OrbitIcons.Folder, stringResource(R.string.chat_project_shared), Modifier.size(12.dp), tint = c.ink2)
                                Text(currentProject.name, style = OrbitType.Hint, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        Composer(
            Modifier.align(Alignment.BottomCenter).behindMenu(menuOpen) { lift.value }.onSizeChanged { composerHeight = it.height },
            backdrop = backdrop,
            text = input,
            draftKey = ui.conversationId,
            onText = vm::input,
            mode = ui.composer,
            hasHistory = ui.exchanges.isNotEmpty(),
            onSend = { vm.send(input, check) },
            onStop = vm::stopAll,
            working = ui.deskTasks.any { it.inProgress } || ui.exchanges.any { it.deskReply != null && it.status == ExchangeStatus.Working },
            queued = ui.queued,
            onQueueActions = { queueActions = it },
            onCancelQueued = { id ->
                if (!vm.cancelQueued(id)) Toast.makeText(context, context.getString(R.string.follow_up_already_started), Toast.LENGTH_SHORT).show()
            },
            onEditQueued = { id -> vm.editQueued(id)?.let { editRequest++ } },
            onStartQueued = vm::startQueued,
            onPlus = if (ui.attachEnabled) ({
                focusManager.clearFocus()
                keyboardController?.hide()
                showPlus = true
            }) else null,
            // \u63a5\u4e86\u524d\u53f0\u65f6\u968f\u65f6\u80fd\u52a0\u9644\u4ef6;\u6ca1\u63a5\u524d\u53f0\u65f6\u9644\u4ef6\u8ddf\u7740\u4e00\u4ef6\u76f4\u63a5\u5f00\u8dd1\u7684\u4efb\u52a1\u8d70,\u8fd9\u6761\u4f1a\u8bdd\u81ea\u5df1\u5728\u8dd1\u4efb\u52a1\u65f6\u52a0\u4e0d\u4e86(\u89c1 [ChatSession.canAttach])
            attachBlocked = ui.attachEnabled && !ui.importing && vm.deskFor(ui.conversationId) == null && ui.composer != ComposerMode.Idle,
            attachments = ui.attachments,
            importing = ui.importing,
            rejected = ui.rejectedAttachments,
            overLimit = ui.overLimit,
            reduceMotion = reduceMotion,
            onRemove = vm::removeAttachment,
            onDismissRejected = vm::dismissRejected,
            quote = ui.quote,
            onRemoveQuote = vm::clearQuote,
            mainModel = ui.mainModel,
            onMainModel = { showMainModel = true },
            voice = voice,
            // \u8bf4\u7684\u8bdd\u63a5\u5728\u5df2\u6709\u7684\u5b57\u540e\u9762;\u4efb\u52a1\u5728\u8dd1\u65f6\u5148\u4f5c\u4e3a\u8865\u5145\u6d88\u606f\u6392\u961f
            onVoiceText = { vm.input(HoldToTalk.join(vm.ui.value.input, it)) },
            // \u677e\u5f00\u5728\u300c\u5728\u542c\u300d\u5361\u7247\u91cc:\u63a5\u4e0a\u5df2\u6709\u7684\u5b57\u76f4\u63a5\u53d1\u51fa;\u53d1\u4e0d\u51fa\u53bb(\u6bd4\u5982\u8fd8\u5728\u5bfc\u5165\u9644\u4ef6)\u5c31\u7559\u5728\u8f93\u5165\u6846\u91cc
            onVoiceSend = {
                val text = HoldToTalk.join(vm.ui.value.input, it)
                vm.input(text)
                vm.send(text, check)
            },
            onPickSpeech = openSpeechModel,
            steerTarget = null,
            onVoiceHolding = { voiceHolding = it },
            editRequest = editRequest,
            deskTasks = ui.deskTasks,
            onStopTask = vm::cancelDeskTask,
            onTaskDetail = openDeskTask,
        )

        val pipOccupiesCorner = !screenDocked && pip.visible && pip.mode != PipMode.Done
        val composerBottomDp = with(density) { composerHeight.toDp() }
        ScrollToBottomButton(
            visible = showScrollToBottom,
            onClick = {
                if (rowCount <= 0) return@ScrollToBottomButton
                scrollToBottomJob?.cancel()
                followingTail = true
                scrollToBottomJob = scope.launch {
                    scrollingToBottom = true
                    try {
                        scrollListToBottom(listState, density, reduceMotion)
                        followingTail = listState.nearTail(tailThresholdPx)
                    } finally {
                        scrollingToBottom = false
                    }
                }
            },
            modifier = Modifier
                .align(if (pipOccupiesCorner) Alignment.BottomCenter else Alignment.BottomEnd)
                .behindMenu(menuOpen) { lift.value }
                .voiceDim(voiceHolding, reduceMotion)
                .padding(
                    end = if (pipOccupiesCorner) 0.dp else 16.dp,
                    bottom = composerBottomDp + 8.dp,
                ),
            backdrop = backdrop,
            reduceMotion = reduceMotion,
        )

        if (showMainModel) {
            MainModelSheet(
                ui = ui.mainModel,
                onPick = vm::chooseMainModel,
                onMore = openSettings,
                onDismiss = { showMainModel = false },
            )
        }
        if (showPlus) {
            ChatPlusSheet(
                selected = ui.attachments,
                onDismiss = { showPlus = false },
                onPicked = { uris ->
                    vm.attach(uris, ui.conversationId)
                    showPlus = false
                },
                onToggle = vm::toggleAttachment,
                onFull = { Toast.makeText(context, AttachCopy.FULL, Toast.LENGTH_SHORT).show() },
                onDeviceFiles = if (FeatureFlags.get(context).deviceFiles()) ({
                    showPlus = false
                    deviceBrowserConversation = vm.libraryTargetConversation()
                }) else null,
                onPaste = {
                    val pasted = readClipboardText(context)
                    if (pasted.isNullOrBlank()) {
                        Toast.makeText(context, context.getString(R.string.plus_clipboard_empty), Toast.LENGTH_SHORT).show()
                    } else {
                        showPlus = false
                        val now = vm.ui.value.input
                        vm.input(if (now.isEmpty()) pasted else now.trimEnd() + "\n" + pasted)
                        editRequest++
                    }
                },
                onTeach = if (ui.composer == ComposerMode.Idle) ({
                    showPlus = false
                    onOpenTeach(vm.ui.value.input.trim())
                }) else null,
                onChecklists = { showPlus = false; showChecklists = true },
                onWorkflows = { showPlus = false; showWorkflows = true },
                tasks = recommendedTasks,
                onPickTask = { showPlus = false; pickTask(it) },
                onPickSkill = { skill ->
                    showPlus = false
                    val prefix = context.getString(R.string.plus_skill_directive, skill.display)
                    vm.input(prefix + vm.ui.value.input)
                    editRequest++
                },
            )
        }

        // \u9762\u677f\u91cc\u7684\u300c\u5f53\u524d\u6a21\u578b\u300d\u8ddf\u7740\u672c\u5bf9\u8bdd\u5728\u4e3b\u6a21\u578b\u5165\u53e3\u91cc\u5b58\u7684\u9009\u62e9\u8d70,\u548c\u8fd9\u4e2a\u5bf9\u8bdd\u4e0b\u4e00\u6b21\u4efb\u52a1\u7528\u7684\u4e00\u81f4
        if (showUsage) ConversationUsageSheet(ui.conversationId, onDismiss = { showUsage = false }, onOpenUsage = openUsage,
            mainOverride = ui.mainModel.override)
    if (showRecords) {
        CallRecordsSheet(
            callLog, current = callLog.lastOrNull { it.endMs == null }?.id.orEmpty(),
            onPick = { call -> showRecords = false; ui.conversationId?.let { vm.openConversationAt(it, ChatTarget.Call(call)) } },
            onDismiss = { showRecords = false },
        )
    }
    if (showTasks) {
        val items = remember(ui.exchanges, ui.deskTasks) { deskTaskItems(ui.exchanges, ui.deskTasks) }
        val titles by produceState(emptyMap<String, String>(), items) { value = vm.deskTaskTitles(items.map { it.taskId }) }
        DeskTasksSheet(items, titles, onPick = { showTasks = false; openDeskTask(it.taskId) }, onDismiss = { showTasks = false })
    }

        if (!screenDocked) AgentPip(
            pip = pip,
            frame = frame,
            webContent = webContent,
            pipInput = pipInputLive,
            soundOn = pipSoundOn.collectAsState().value,
            operateEnabled = pipOperateEnabled,
            reduceMotion = reduceMotion,
            topInset = topHeight.toFloat(),
            bottomInset = composerHeight.toFloat(),
            onExpand = { if (deskPip != null) deskPipExpanded = deskPip.taskId else vm.expandPip() },
            onCollapse = { if (deskPip != null) deskPipExpanded = null else vm.collapsePip() },
            // \u5173\u6389\u5c0f\u753b\u9762:\u8fd9\u4e2a\u4efb\u52a1\u7ed3\u675f\u524d\u53ea\u5269\u53f3\u4e0b\u89d2\u7684\u5c0f\u6309\u94ae;\u63d0\u793a\u4e00\u53e5\u8fd8\u80fd\u53bb\u54ea\u770b
            onClose = {
                if (deskPip != null) {
                    deskPipClosed = deskPipClosed + deskPip.taskId
                    deskPipExpanded = null
                } else vm.closePip()
                Toast.makeText(context, context.getString(R.string.pip_closed_hint), Toast.LENGTH_SHORT).show()
            },
            onReopen = { if (deskPip != null) deskPipClosed = deskPipClosed - deskPip.taskId else vm.reopenPip() },
            onToggleSound = { if (deskPip != null) vm.togglePipSoundIn(deskPip.taskId) else vm.togglePipSound() },
            // \u8981\u4f60\u5904\u7406\u65f6\u70b9\u5c0f\u7a97:\u6536\u8d77,\u6eda\u5230\u8981\u4f60\u5904\u7406\u7684\u90a3\u5f20\u5361\u7247\u3002Orbit \u5728\u529e\u7684\u4e8b\u6eda\u5230\u5b83\u7684\u95ee\u9898\u5361(\u6ca1\u6709\u5c31\u6253\u5f00\u5b83\u7684\u8fc7\u7a0b\u8bb0\u5f55);
            // \u81ea\u5df1\u7684\u4efb\u52a1\u7684\u5361\u7247\u5728\u6700\u540e\u4e00\u95ee\u4e00\u7b54\u91cc,\u5b83\u540e\u9762\u53ea\u53ef\u80fd\u8fd8\u6709\u6587\u4ef6\u5361\u7247\u548c\u53bb\u8bbe\u7f6e\u90a3\u4e00\u884c
            onAttention = {
                if (deskPip != null) {
                    deskPipExpanded = null
                    if (!jumpToNeed(deskPip.taskId)) openDeskTask(deskPip.taskId)
                } else {
                    vm.attendPip()
                    val count = listState.layoutInfo.totalItemsCount
                    val after = (if (last?.files?.isNotEmpty() == true) 1 else 0) + (if (setupRow == ui.exchanges.lastIndex || setupRow == -1) 1 else 0)
                    val card = count - 1 - after
                    if (card >= 0) scope.launch { if (reduceMotion) listState.scrollToItem(card) else listState.animateScrollToItem(card) }
                }
            },
            label = pipLabel,
        )

        queueActions?.let { item ->
            ActionSheet(
                ChatCopy.plainTitle(item.text),
                buildList {
                    if (editableSteer(item.text)) add(SheetAction(stringResource(R.string.follow_up_edit)) {
                        vm.editQueued(item.id)?.let { editRequest++ }
                    })
                    add(SheetAction(stringResource(R.string.follow_up_cancel), destructive = true) {
                        if (!vm.cancelQueued(item.id)) Toast.makeText(context, context.getString(R.string.follow_up_already_started), Toast.LENGTH_SHORT).show()
                    })
                },
                onDismiss = { queueActions = null },
            )
        }

        // \u957f\u6309\u6d88\u606f\u7684\u83dc\u5355\u76d6\u5728\u6700\u4e0a\u9762:\u590d\u5236\u7eaf\u6587\u5b57;\u5f15\u7528\u653e\u5230\u8f93\u5165\u6846\u4e0a\u65b9;\u9009\u62e9\u6587\u5b57\u8ba9\u90a3\u6761\u6362\u56de\u7cfb\u7edf\u7684\u957f\u6309\u9009\u4e2d;
        // \u5df2\u7ecf\u7b54\u5b8c\u7684\u4e00\u8f6e\u8fd8\u80fd\u4ece\u8fd9\u91cc\u5206\u652f
        menu?.let { m ->
            val pending = withdrawableSteer(ui.exchanges, m.key)
            val canEdit = input.isBlank() && ui.quote == null && ui.attachments.isEmpty() && !ui.importing
            val branchTurn = vm.branchTurn(m.key)
            val retryTurn = vm.retryTurn(m.key)
            MessageMenu(
                m, progress = { lift.value },
                onSaveTask = if (recommendationStore != null && m.from == QuoteMessage.From.You && m.text.isNotBlank()) ({
                    closeMenu { saveTaskPrompt = m.text }
                }) else null,
                onSaveChecklist = if (checklistStore != null && m.from == QuoteMessage.From.Orbit && m.text.isNotBlank() && ui.conversationId != null) ({
                    closeMenu {
                        checklistIncoming = ChecklistSource(ui.conversationId!!, m.key, m.text)
                        showChecklists = true
                    }
                }) else null,
                onCopy = { closeMenu { copyMessage(context, m.text) } },
                onQuote = { closeMenu { vm.quote(m.from, m.text) } },
                onSelect = {
                    closeMenu {
                        selecting = m.key
                        Toast.makeText(context, context.getString(R.string.chat_select_hint), Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { closeMenu() },
                onBranch = branchTurn?.let { turn -> {
                    closeMenu {
                        scope.launch {
                            val id = vm.branchFrom(turn)
                            val copy = vm.branchCopy.value
                            val message = when {
                                id == null -> R.string.chat_branch_failed
                                copy?.truncated == true -> R.string.chat_branch_attachments_skipped
                                else -> R.string.chat_branch_done
                            }
                            Toast.makeText(context, context.getString(message), Toast.LENGTH_SHORT).show()
                            vm.clearBranchCopy()
                        }
                    }
                } },
                onBranchRetry = retryTurn?.let { turn -> {
                    closeMenu {
                        scope.launch {
                            val result = vm.branchBefore(turn)
                            val message = when {
                                result == null -> R.string.chat_branch_failed
                                result.needsReattach -> R.string.chat_branch_attachments_readd
                                vm.branchCopy.value?.truncated == true -> R.string.chat_branch_attachments_skipped
                                else -> R.string.chat_branch_done
                            }
                            if (result != null && result.failures.isNotEmpty() && vm.ui.value.conversationId == result.conversationId) {
                                val details = result.failures.joinToString("\n") { failure ->
                                    val reason = when (failure.status) {
                                        com.orbit.assistant.chat.RetryAttachmentStatus.MISSING -> R.string.chat_retry_missing
                                        com.orbit.assistant.chat.RetryAttachmentStatus.OVER_LIMIT -> R.string.chat_retry_limit
                                        else -> R.string.chat_retry_failed
                                    }
                                    context.getString(reason, failure.path.substringAfterLast('/'))
                                }
                                val screenHint = if (result.screenNeedsReattach) "\n" + context.getString(R.string.chat_branch_attachments_readd) else ""
                                retryFailures = result.conversationId to (details + screenHint)
                            } else if (result == null || vm.ui.value.conversationId == result.conversationId) {
                                Toast.makeText(context, context.getString(message), Toast.LENGTH_SHORT).show()
                            }
                            vm.clearBranchCopy()
                        }
                    }
                } },
                onEdit = if (pending != null && canEdit && editableSteer(pending.text)) ({ closeMenu {
                    vm.editSteer(pending.id)?.let { editRequest++ }
                } }) else null,
                onWithdraw = pending?.let { n -> ({ closeMenu { vm.withdrawSteer(n.id) } }) },
            )
        }
    }

    retryFailures?.takeIf { it.first == ui.conversationId }?.let { (_, details) ->
        OrbitDialog(
            onDismissRequest = { retryFailures = null },
            title = { Text(stringResource(R.string.chat_branch_attachments_skipped)) },
            text = { Text(details) },
            confirmButton = { TextButton({ retryFailures = null }) { Text(stringResource(R.string.ok_got_it)) } },
        )
    }

    if (showChecklists && checklistStore != null) androidx.compose.ui.window.Dialog(
        onDismissRequest = { showChecklists = false; checklistIncoming = null },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            SavedChecklistsScreen(checklistStore, incoming = checklistIncoming,
                onBack = { showChecklists = false; checklistIncoming = null },
                onUseDraft = { text ->
                    showChecklists = false; checklistIncoming = null
                    if (vm.ui.value.input.isEmpty()) vm.input(text) else pendingChecklistDraft = text
                })
        }
    }
    pendingChecklistDraft?.let { text ->
        OrbitDialog(
            onDismissRequest = { pendingChecklistDraft = null },
            title = { Text(stringResource(R.string.chat_example_replace_title)) },
            text = { Text(stringResource(R.string.share_draft_replace_body)) },
            confirmButton = { TextButton({ vm.input(text); pendingChecklistDraft = null }, Modifier.testTag("checklist-replace-draft")) {
                Text(stringResource(R.string.chat_example_replace_action))
            } },
            dismissButton = { TextButton({ pendingChecklistDraft = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showWorkflows && workflowRuntime != null) androidx.compose.ui.window.Dialog(
        onDismissRequest = { showWorkflows = false },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            WorkflowsScreen(workflowRuntime, onBack = { showWorkflows = false },
                onOpenConversation = { id -> showWorkflows = false; vm.openWorkflowConversation(id) },
                onUseResult = { text ->
                    showWorkflows = false
                    if (vm.ui.value.input.isEmpty()) vm.input(text) else pendingExample = text
                })
        }
    }
    saveTaskPrompt?.let { prompt ->
        recommendationStore?.let { store ->
            RecommendedTaskDialog(store, initial = null, onDismiss = { saveTaskPrompt = null }, seedPrompt = prompt)
        }
    }

    fillTaskPrompt?.let { prompt ->
        TaskFillDialog(fillTaskTitle, prompt, onDismiss = { fillTaskPrompt = null }, onFill = { filled ->
            fillTaskPrompt = null
            fillDraft(filled)
        })
    }

    pendingExample?.let { example ->
        OrbitDialog(
            onDismissRequest = { pendingExample = null },
            title = { Text(stringResource(R.string.chat_example_replace_title)) },
            text = { Text(stringResource(R.string.chat_example_replace_body)) },
            confirmButton = {
                TextButton(
                    onClick = { vm.input(example); pendingExample = null },
                    Modifier.testTag("confirm-replace-draft"),
                ) { Text(stringResource(R.string.chat_example_replace_action)) }
            },
            dismissButton = { TextButton({ pendingExample = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (ui.pendingSharedDraft != null) {
        OrbitDialog(
            onDismissRequest = vm::cancelPendingSharedDraft,
            title = { Text(stringResource(R.string.chat_example_replace_title)) },
            text = { Text(stringResource(R.string.share_draft_replace_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!vm.confirmPendingSharedDraft()) {
                            Toast.makeText(context, R.string.share_draft_failed, Toast.LENGTH_SHORT).show()
                        }
                    },
                    Modifier.testTag("confirm-replace-shared-draft"),
                ) { Text(stringResource(R.string.chat_example_replace_action)) }
            },
            dismissButton = {
                TextButton(
                    onClick = vm::cancelPendingSharedDraft,
                    Modifier.testTag("cancel-replace-shared-draft"),
                ) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** \u6700\u540e\u4e00\u9879\u53ef\u80fd\u662f\u4e00\u6bb5\u5f88\u957f\u7684\u7b54\u590d\uff0c\u4ec5\u4ec5\u770b\u5230\u5b83\u7684\u5f00\u5934\u4e0d\u4ee3\u8868\u7528\u6237\u6b63\u5728\u770b\u672b\u5c3e\u3002 */
private fun LazyListState.nearTail(thresholdPx: Int): Boolean {
    val layout = layoutInfo
    val end = layout.totalItemsCount - 1
    val tail = layout.visibleItemsInfo.firstOrNull { it.index == end } ?: return false
    return tail.offset + tail.size - layout.viewportEndOffset <= thresholdPx
}

// ---------- \u7a7a\u5bf9\u8bdd ----------

/** \u8df3\u5230\u4e00\u5f20\u4efb\u52a1\u5361\u7247\u540e\u7684\u77ed\u6682\u9ad8\u4eae:\u54ea\u4e2a\u5bf9\u8bdd\u3001\u54ea\u4e00\u884c;[at] \u8ba9\u8fde\u70b9\u540c\u4e00\u5f20\u4e5f\u91cd\u65b0\u8ba1\u65f6\u3002 */
private data class CardFlash(val conversationId: String?, val key: String, val at: Long)
