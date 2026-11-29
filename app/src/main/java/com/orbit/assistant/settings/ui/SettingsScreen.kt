package com.orbit.assistant.settings.ui

import android.app.ActivityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.cap.web.WebProxy
import com.orbit.assistant.capsule.CapsuleMode
import com.orbit.assistant.capsule.CapsuleSetup
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.NetProxyStore
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.Problem
import com.orbit.assistant.settings.ProviderConnection
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.settings.WebSearchConfig
import com.orbit.assistant.settings.WebSearchSettings
import com.orbit.assistant.settings.configFor
import com.orbit.assistant.settings.notificationOverview
import com.orbit.assistant.settings.setVisionGroundingVerified
import com.orbit.assistant.task.ParallelCapability
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.PageScrolls
import com.orbit.assistant.ui.components.PillTone
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.components.StateCard
import com.orbit.assistant.ui.components.StatusPill
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.wechat.WechatConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.about.ui.AboutCopy
import com.orbit.assistant.about.ui.TrailingValue
import com.orbit.assistant.backup.ui.BackupScreen
import com.orbit.assistant.calls.ui.CallSettingsScreen
import com.orbit.assistant.capsule.ui.CapsuleScreen
import com.orbit.assistant.capsule.ui.CapsuleSettingsCopy
import com.orbit.assistant.chat.ui.AutoArchiveDialog
import com.orbit.assistant.files.ui.DeviceDirectoriesScreen
import com.orbit.assistant.mcp.ui.McpScreen
import com.orbit.assistant.mcp.ui.McpServersScreen
import com.orbit.assistant.memory.ui.Link
import com.orbit.assistant.plugin.ui.PluginsScreen
import com.orbit.assistant.selfcheck.ui.SelfCheckScreen
import com.orbit.assistant.settings.ui.models.edit
import com.orbit.assistant.settings.ui.models.refresh
import com.orbit.assistant.task.ui.RecommendedTasksScreen
import com.orbit.assistant.task.ui.RunStatsScreen
import com.orbit.assistant.task.ui.SavedChecklistsScreen
import com.orbit.assistant.ui.openInBrowser
import com.orbit.assistant.wechat.ui.WechatEntryStatus
import com.orbit.assistant.wechat.ui.WechatSettingsScreen
import com.orbit.assistant.workflow.ui.WorkflowsScreen
import java.text.NumberFormat
import java.util.Locale

private const val SHIZUKU_SETUP_GUIDE_URL = "https://shizuku.rikka.app/guide/setup/"

/** \u8bbe\u7f6e\u91cc\u80fd\u8fdb\u5165\u7684\u5b50\u9875\u9762;[Home] \u662f\u8bbe\u7f6e\u9996\u9875,[Advanced] \u96c6\u4e2d\u653e\u7f6e\u8fde\u63a5\u3001\u7ef4\u62a4\u548c\u5de5\u7a0b\u80fd\u529b\u3002 */
internal enum class SettingsPage { Home, Advanced, AppAccess, SmsLogin, PhoneOps, Calls, Wechat, DuringWork, AppPace, Capsule, Language, Notifications, Recommendations, Checklists, Workflows, Sandbox, Plugins, EnvVars, Recovery, SelfCheck, ComputerAccess, McpServers, Root, Developer, DeviceDirectories, RunStats, Proactive, Backup, Pause }

/**
 * \u8bbe\u7f6e\u9875:\u603b\u72b6\u6001\u5361 + \u5e38\u7528 / \u6211\u7684\u6570\u636e / \u5176\u4ed6\u3002\u9ad8\u7ea7\u4e0e\u5176\u4ed6\u53ea\u589e\u52a0\u4e00\u5c42,\u5404\u5b50\u9875\u8fd4\u56de\u6765\u65f6\u7684\u9875\u9762\u3002
 * \u6a21\u578b\u9875\u7531 [onOpenModels]\u3001\u8bb0\u5fc6\u4e0e\u6570\u636e\u7531 [onOpenMemory]\u3001\u5173\u4e8e\u9875\u7531 [onOpenAbout] \u4ea4\u7ed9 Activity\u3002
 * \u4fee\u590d\u52a8\u4f5c\u7531 [onFix] \u4ea4\u7ed9 Activity \u53bb\u505a(\u8bf7\u6c42\u6743\u9650\u3001\u8df3\u8f6c\u7cfb\u7edf\u8bbe\u7f6e)\u3002
 */
@Composable
fun SettingsScreen(
    store: ProviderStore,
    status: SystemStatus,
    androidRelease: String,
    onFix: (Fix) -> Unit,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenMemory: (() -> Unit)? = null,
    onOpenBrowser: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
    onOpenPersonal: () -> Unit = {},
    onOpenPlans: () -> Unit = {},
    /** \u4efb\u52a1\u8fd0\u884c\u91cc\u7684\u300c\u81ea\u4e3b\u6a21\u5f0f\u300d:\u5f53\u524d\u503c\u548c\u6362\u5b83\u7684\u529e\u6cd5\u3002 */
    autonomous: Boolean = false,
    onAutonomous: (Boolean) -> Unit = {},
    /** \u67e5\u5230\u7684\u65b0\u7248\u672c\u53f7;\u6709\u5b83\u65f6\u300c\u5173\u4e8e Orbit\u300d\u4e00\u884c\u5199\u300cx \u53ef\u66f4\u65b0\u300d\u5e26\u7ea2\u70b9\u3002 */
    updateVersion: String? = null,
    onOpenAbout: () -> Unit = {},
    onOpenUsage: () -> Unit = {},
    onOpenOrbitSystems: () -> Unit = {},
    /** \u901a\u8bdd\u8bbe\u7f6e\u8fc1\u79fb\u540e\u6253\u5f00\u7edf\u4e00\u8bed\u97f3\u6a21\u578b\u76ee\u5f55\u3002 */
    onOpenVoiceCatalog: () -> Unit = {},
    /** \u5916\u90e8 MCP server \u8bbe\u7f6e(outbound);\u4e3a\u7a7a\u65f6\u4e0d\u663e\u793a\u5165\u53e3\u3002 */
    mcpServers: com.orbit.assistant.settings.McpServerStore? = null,
    /** \u4eba\u683c\u8bbe\u7f6e;\u4e3a\u7a7a\u65f6\u4e0d\u663e\u793a\u5165\u53e3\u3002 */
    onOpenPersonas: (() -> Unit)? = null,
    openPhoneOps: Boolean = false,
    onPhoneOpsOpened: () -> Unit = {},
    /** \u522b\u5904\u7684\u300c\u53bb\u6682\u505c\u9875\u300d(\u5982\u52a9\u624b\u5df2\u6682\u505c\u7684\u63d0\u793a)\u76f4\u63a5\u6253\u5f00\u300c\u6682\u505c Orbit\u300d\u9875\u3002 */
    openPause: Boolean = false,
    onPauseOpened: () -> Unit = {},
) {
    val configs by store.configs.collectAsState()
    val roles by store.roles.collectAsState()
    val groups by store.groups.collectAsState()
    // \u5f00\u53d1\u8005\u9009\u9879\u91cc\u7684\u300c\u770b\u56fe\u5b9a\u4f4d\u5df2\u9a8c\u8bc1\u300d\u8ddf\u7740\u770b\u56fe\u6a21\u578b(\u770b\u56fe\u7528\u4e3b\u6a21\u578b\u65f6\u662f\u4e3b\u6a21\u578b\u90a3\u6761\u914d\u7f6e)
    val visionConfig = remember(configs, roles) { store.configFor(ModelRole.Vision) }
    var page by rememberSaveable { mutableStateOf(
        when {
            openPhoneOps -> SettingsPage.PhoneOps
            openPause -> SettingsPage.Pause
            else -> SettingsPage.Home
        },
    ) }
    // \u8fdb\u5b50\u9875\u65f6\u5f53\u524d\u9875\u79bb\u5f00\u7ec4\u5408,\u5b83\u81ea\u5df1\u8bb0\u7684\u6eda\u52a8\u4f4d\u7f6e\u968f\u4e4b\u4e22\u6389;\u6709\u5b50\u9875\u53ef\u8fdb\u7684\u51e0\u9875\u5728\u8fd9\u91cc\u8bb0,\u56de\u6765\u63a5\u7740\u521a\u624d\u7684\u4f4d\u7f6e
    val pageScrolls = rememberSaveable(saver = PageScrolls.Saver) { PageScrolls() }
    var explaining by remember { mutableStateOf<Problem?>(null) }
    // \u300c\u5b8c\u5168\u9000\u51fa\u300d\u5148\u95ee\u4e00\u53e5:\u4efb\u52a1\u3001\u80f6\u56ca\u548c\u901a\u77e5\u90fd\u4f1a\u505c
    var confirmingQuit by remember { mutableStateOf(false) }

    LaunchedEffect(openPhoneOps) {
        if (openPhoneOps) {
            page = SettingsPage.PhoneOps
            onPhoneOpsOpened()
        }
    }
    LaunchedEffect(openPause) {
        if (openPause) {
            page = SettingsPage.Pause
            onPauseOpened()
        }
    }

    fun fix(f: Fix) = when (f) {
        Fix.AddModel -> onOpenModels()
        Fix.OpenPhoneOps -> page = SettingsPage.PhoneOps
        Fix.OpenPause -> page = SettingsPage.Pause
        else -> onFix(f)
    }
    val onProblem: (Problem) -> Unit = { p -> StatusCopy.directFix(p)?.let(::fix) ?: run { explaining = p } }

    // \u5e76\u884c\u4efb\u52a1\u7684\u4e0a\u9650\u53ea\u5728\u5b9e\u9a8c\u5f00\u5173 parallelTasks \u6253\u5f00\u65f6\u51fa\u73b0;\u8bbe\u5907\u80fd\u529b\u6309\u6b64\u523b\u7b97,\u7b2c\u4e8c\u5757\u5c4f\u5efa\u5931\u8d25\u8fc7\u5c31\u6309\u5931\u8d25\u7b97
    val context = LocalContext.current
    val recommendedTasks = remember { (context.applicationContext as com.orbit.assistant.OrbitApp).recommendedTasks }
    val savedChecklists = remember { (context.applicationContext as com.orbit.assistant.OrbitApp).savedChecklists }
    val workflows = remember { (context.applicationContext as com.orbit.assistant.OrbitApp).workflows }
    val shellManager = remember { com.orbit.assistant.cap.phone.PhoneServices.of(context).shellManager }
    val root = remember { shellManager.root }
    val rootState by root.state.collectAsState()
    LaunchedEffect(Unit) { root.refresh() }
    val wechat = remember { (context.applicationContext as com.orbit.assistant.OrbitApp).wechat }
    val wechatState by wechat.state.collectAsState()
    val orbitPaused by com.orbit.assistant.settings.OrbitPause.get(context).state.collectAsState()
    val flags = remember { FeatureFlags.get(context) }
    var personalStart by remember { mutableStateOf(flags.personalStart()) }
    var parallelMax by remember { mutableIntStateOf(flags.parallelMax()) }
    var keepScreenOn by remember { mutableStateOf(flags.keepScreenOn()) }
    val pocketPrefs = remember { context.getSharedPreferences(com.orbit.assistant.pocket.PocketGuardManager.PREFS, 0) }
    var pocketGuard by remember { mutableStateOf(pocketPrefs.getBoolean(com.orbit.assistant.pocket.PocketGuardManager.ENABLED, false)) }
    var pocketCompletionLock by remember { mutableStateOf(pocketPrefs.getBoolean(com.orbit.assistant.pocket.PocketGuardManager.LOCK_ON_COMPLETION, false)) }
    var showTaskCost by remember { mutableStateOf(flags.showTaskCost()) }
    var muteTarget by remember { mutableStateOf(flags.muteTarget()) }
    var operatingPace by remember { mutableStateOf(flags.operatingPace()) }
    var stepLimit by remember { mutableStateOf(flags.taskStepLimit()) }
    var triggerRunMinutes by remember { mutableStateOf(flags.triggerRunMinutes()) }
    var sandboxBudgetMinutes by remember { mutableStateOf(flags.sandboxBudgetMinutes()) }
    var attachmentMaxMb by remember { mutableStateOf(flags.attachmentMaxMb()) }
    var workspaceMaxGb by remember { mutableStateOf(flags.workspaceMaxGb()) }
    var tokenBudget by remember { mutableStateOf(flags.taskTokenBudget()) }
    var selfConfig by remember { mutableStateOf(flags.selfConfig()) }
    var selfOperate by remember { mutableStateOf(flags.selfOperate()) }
    var deviceFiles by remember { mutableStateOf(flags.deviceFiles()) }
    var pipOperate by remember { mutableStateOf(flags.pipOperate()) }
    var externalSchedule by remember { mutableStateOf(flags.externalSchedule()) }
    var autoArchiveDays by remember { mutableStateOf(flags.autoArchiveDays()) }
    var editingAutoArchive by remember { mutableStateOf(false) }
    val capsuleMode by remember(flags) { flags.capsuleModeChanges() }.collectAsState(flags.capsuleMode())
    var capsuleIdleOpacity by remember { mutableStateOf(flags.capsuleIdleOpacity()) }
    var capsuleCardScale by remember { mutableStateOf(flags.capsuleCardScale()) }
    // \u6362\u8bed\u8a00\u65f6\u754c\u9762\u4f1a\u91cd\u5efa,\u8fd9\u91cc\u6bcf\u6b21\u8fdb\u6765\u8bfb\u4e00\u6b21\u5373\u53ef
    val language = remember { AppLanguage.current(context) }
    val runtimeLimit by (context.applicationContext as com.orbit.assistant.OrbitApp).taskState.parallelLimit.collectAsState()
    var speed by remember { mutableStateOf(flags.speedFlags()) }
    val scope = rememberCoroutineScope()
    val sandboxStatus by remember { SandboxState.get(context) }.status.collectAsState()
    // \u7f51\u7edc\u4ee3\u7406:\u53ea\u5728\u8fd9\u91cc\u6539;\u8bfb\u8bbe\u7f6e\u8981\u89e3\u5bc6\u3001\u770b\u6d4f\u89c8\u5668\u652f\u4e0d\u652f\u6301\u8981\u52a0\u8f7d WebView,\u90fd\u653e\u5230\u540e\u53f0
    val proxies = remember { NetProxyStore.get(context) }
    var proxy by remember { mutableStateOf<String?>(null) }
    var browserProxy by remember { mutableStateOf<WebProxy.Mode?>(null) }
    var editingProxy by remember { mutableStateOf(false) }
    LaunchedEffect(proxy) {
        if (proxy == null) proxy = withContext(Dispatchers.IO) { proxies.get() }
        browserProxy = withContext(Dispatchers.IO) { WebProxy.mode() }
    }
    val searchSettings = remember { WebSearchSettings.get(context) }
    var webSearch by remember { mutableStateOf<WebSearchConfig?>(null) }
    var editingSearch by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { webSearch = withContext(Dispatchers.IO) { searchSettings.get() } }
    val mcp = remember { (context.applicationContext as com.orbit.assistant.OrbitApp).mcp }
    val mcpServerList = mcpServers?.servers?.collectAsState()?.value
    val mcpNetworkOn by mcp.settings.enabled.collectAsState()
    val mcpUsbOn by mcp.usb.enabled.collectAsState()
    val mcpOn = mcpNetworkOn || mcpUsbOn
    val pluginRegistry = remember { (context.applicationContext as com.orbit.assistant.OrbitApp).plugins }
    val pluginRecords by pluginRegistry.plugins.collectAsState()
    val parallel = if (!speed.parallelTasks) null else ParallelSetting(
        parallelMax,
        ParallelCapability.detect(
            status.sdkInt, context.getSystemService(ActivityManager::class.java).isLowRamDevice, parallelMax,
            secondDisplayFailed = runtimeLimit.reason == ParallelCapability.SECOND_DISPLAY_FAILED,
        ),
    )
    // \u5f00\u53d1\u8005\u9009\u9879\u53ea\u5728\u8c03\u8bd5\u7248\u548c\u6027\u80fd\u6d4b\u8bd5\u7248\u91cc\u5217\u51fa:\u53d1\u5e03\u7248\u7684\u5404\u5f00\u5173\u6309\u8bc4\u6d4b\u7ed3\u679c\u7edf\u4e00\u5b9a\u9ed8\u8ba4\u503c\u3002
    // \u4e3b\u52a8\u80fd\u529b\u4e0d\u5728\u91cc\u9762:\u5165\u53e3\u5728\u8bbe\u7f6e\u9996\u9875,\u6bcf\u4e2a\u7248\u672c\u90fd\u6709,\u9ed8\u8ba4\u5173\u7740
    val showDeveloper = com.orbit.assistant.record.DetailedTraces.supportedBuild
    val toHome = { page = SettingsPage.Home }
    val toAdvanced = { page = SettingsPage.Advanced }
    val back = {
        page = when (page) {
            SettingsPage.RunStats, SettingsPage.DeviceDirectories -> SettingsPage.Developer
            SettingsPage.SelfCheck -> SettingsPage.Recovery
            SettingsPage.Sandbox, SettingsPage.Recovery, SettingsPage.ComputerAccess,
            SettingsPage.McpServers, SettingsPage.Root, SettingsPage.Developer, SettingsPage.EnvVars -> SettingsPage.Advanced
            SettingsPage.AppPace -> SettingsPage.DuringWork
            else -> SettingsPage.Home
        }
    }

    if (page != SettingsPage.Home) BackHandler { back() }

    // \u8bbe\u7f6e\u641c\u7d22:\u641c\u7d22\u6846\u7684\u5b57\u8bb0\u5728\u8fd9\u91cc,\u4ece\u7ed3\u679c\u70b9\u8fdb\u5b50\u9875\u518d\u56de\u6765\u8fd8\u5728;\u80fd\u529b\u6761\u4ef6\u548c\u4e0b\u9762\u5404\u5165\u53e3\u7684\u663e\u793a\u6761\u4ef6\u4e00\u81f4
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchAvailable = buildSet {
        if (status.sdkInt >= Prerequisites.MIN_SDK) add(SettingsRequirement.Recovery)
        if (sandboxStatus !is SandboxStatus.Unsupported) add(SettingsRequirement.Sandbox)
        if (mcpServers != null) add(SettingsRequirement.McpServers)
        if (rootState.suPresent) add(SettingsRequirement.Root)
        if (showDeveloper) add(SettingsRequirement.Developer)
        if (personalStart) add(SettingsRequirement.PersonalStart)
        if (onOpenPersonas != null) add(SettingsRequirement.Personas)
        if (onOpenMemory != null) add(SettingsRequirement.Memory)
    }
    val openSearchResult: (SettingsDestination) -> Unit = { d ->
        when (d) {
            is SettingsDestination.Page -> page = d.page
            SettingsDestination.Models -> onOpenModels()
            SettingsDestination.Plans -> onOpenPlans()
            SettingsDestination.Files -> onOpenFiles()
            SettingsDestination.Personal -> onOpenPersonal()
            SettingsDestination.Personas -> onOpenPersonas?.invoke()
            SettingsDestination.Memory -> onOpenMemory?.invoke()
            SettingsDestination.AutoArchive -> editingAutoArchive = true
            SettingsDestination.About -> onOpenAbout()
            SettingsDestination.OrbitSystems -> onOpenOrbitSystems()
        }
    }

    val visiblePage = when {
        !showDeveloper && (page == SettingsPage.Developer || page == SettingsPage.DeviceDirectories || page == SettingsPage.RunStats) -> SettingsPage.Home
        page == SettingsPage.Root && !rootState.suPresent -> SettingsPage.Advanced
        else -> page
    }
    when (visiblePage) {
        SettingsPage.Home -> SettingsContent(
            status = status, androidRelease = androidRelease,
            mainModel = roles.main?.let { id -> configs.firstOrNull { it.id == id } }?.let(ProviderConnection::displayName)
                ?: roles.mainGroup?.let { id -> groups.firstOrNull { it.id == id }?.name },
            onBack = onBack, onProblem = onProblem, onOpenModels = onOpenModels,
            onOpenPhoneOps = { page = SettingsPage.PhoneOps },
            onOpenCalls = { page = SettingsPage.Calls },
            wechatState = wechatState, wechatBound = wechat.store.account() != null,
            onOpenWechat = { page = SettingsPage.Wechat },
            onOpenProactive = { page = SettingsPage.Proactive },
            onOpenAppAccess = { page = SettingsPage.AppAccess },
            onOpenSmsLogin = { page = SettingsPage.SmsLogin },
            onOpenDuringWork = { page = SettingsPage.DuringWork },
            capsuleMode = capsuleMode, onOpenCapsule = { page = SettingsPage.Capsule },
            onOpenNotifications = { page = SettingsPage.Notifications },
            language = language, onOpenLanguage = { page = SettingsPage.Language },
            personalStart = personalStart,
            onPersonalStart = { flags.setPersonalStart(it); personalStart = it },
            autoArchiveDays = autoArchiveDays,
            onOpenAutoArchive = { editingAutoArchive = true },
            onOpenMemory = onOpenMemory,
            onOpenBackup = { page = SettingsPage.Backup },
            onOpenPause = { page = SettingsPage.Pause },
            orbitPaused = orbitPaused,
            onOpenRecommendations = { page = SettingsPage.Recommendations },
            onOpenPersonas = onOpenPersonas,
            onOpenAdvanced = { page = SettingsPage.Advanced },
            onOpenBrowser = onOpenBrowser,
            onOpenFiles = onOpenFiles,
            onOpenPersonal = onOpenPersonal,
            onOpenPlans = onOpenPlans,
            versionName = BuildConfig.VERSION_NAME, updateVersion = updateVersion, onOpenAbout = onOpenAbout,
            onOpenUsage = onOpenUsage,
            onOpenOrbitSystems = onOpenOrbitSystems,
            searchQuery = searchQuery, onSearchQuery = { searchQuery = it },
            searchAvailable = searchAvailable, onOpenSearchResult = openSearchResult,
            scrollState = pageScrolls.of(SettingsPage.Home),
        )
        SettingsPage.Advanced -> AdvancedSettingsContent(
            proxy = proxy, proxyNote = proxy?.let { NetProxyCopy.subtitle(it, browserProxy) }, onOpenProxy = { editingProxy = true },
            webSearch = webSearch, onOpenWebSearch = { editingSearch = true },
            sandbox = sandboxStatus, onOpenSandbox = { page = SettingsPage.Sandbox },
            pluginsCount = pluginRecords.size, onOpenPlugins = { page = SettingsPage.Plugins },
            onOpenEnvVars = { page = SettingsPage.EnvVars },
            showRecovery = status.sdkInt >= Prerequisites.MIN_SDK, onOpenRecovery = { page = SettingsPage.Recovery },
            computerAccess = mcpOn, onOpenComputerAccess = { page = SettingsPage.ComputerAccess },
            mcpServersCount = mcpServerList?.size, onOpenMcpServers = { page = SettingsPage.McpServers },
            showRoot = rootState.suPresent, rootCommands = rootState.commands, onOpenRoot = { page = SettingsPage.Root },
            showDeveloper = showDeveloper, onOpenDeveloper = { page = SettingsPage.Developer },
            onBack = toHome,
            onQuit = { confirmingQuit = true },
            scrollState = pageScrolls.of(SettingsPage.Advanced),
        )
        SettingsPage.AppAccess -> AppAccessScreen(onBack = toHome)
        SettingsPage.SmsLogin -> SmsLoginSettingsScreen(onBack = toHome)
        SettingsPage.Wechat -> WechatSettingsScreen(wechat, onBack = toHome)
        SettingsPage.PhoneOps -> PhoneOpsScreen(
            status, androidRelease, onProblem,
            onRepair = { onFix(Fix.RepairPhoneHelper) }, onUnpair = { onFix(Fix.UnpairPhoneHelper) }, onBack = toHome,
            onSelectTransport = { shellManager.engine.selectTransport(it) },
            onGrantShizuku = {
                if (!shellManager.shizuku.openGrantPermissionOrApp(context)) {
                    openInBrowser(context, SHIZUKU_SETUP_GUIDE_URL)
                }
            },
            onOpenShizukuGuide = { openInBrowser(context, SHIZUKU_SETUP_GUIDE_URL) },
            onRefreshShizuku = { shellManager.refreshShizukuAsync() },
        )
        SettingsPage.Calls -> CallSettingsScreen((context.applicationContext as com.orbit.assistant.OrbitApp).calls, onBack = toHome, onOpenVoiceCatalog = onOpenVoiceCatalog)
        SettingsPage.Notifications -> NotificationsScreen(status, onFix = ::fix, onBack = back)
        SettingsPage.DuringWork -> DuringWorkScreen(
            keepScreenOn, onKeepScreenOn = { flags.setKeepScreenOn(it); keepScreenOn = it },
            muteTarget, onMuteTarget = { flags.setMuteTarget(it); muteTarget = it },
            parallel, onParallelMax = { flags.setParallelMax(it); parallelMax = it }, onBack = toHome,
            autonomous = autonomous, onAutonomous = onAutonomous,
            operatingPace = operatingPace, onOperatingPace = { flags.setOperatingPace(it); operatingPace = it },
            stepLimit = stepLimit, onStepLimit = { flags.setTaskStepLimit(it); stepLimit = it },
            triggerRunMinutes = triggerRunMinutes, onTriggerRunMinutes = { flags.setTriggerRunMinutes(it); triggerRunMinutes = it },
            sandboxBudgetMinutes = sandboxBudgetMinutes, onSandboxBudgetMinutes = { flags.setSandboxBudgetMinutes(it); sandboxBudgetMinutes = it },
            attachmentMaxMb = attachmentMaxMb, onAttachmentMaxMb = { flags.setAttachmentMaxMb(it); attachmentMaxMb = it },
            workspaceMaxGb = workspaceMaxGb, onWorkspaceMaxGb = { flags.setWorkspaceMaxGb(it); workspaceMaxGb = it },
            tokenBudget = tokenBudget, onTokenBudget = { flags.setTaskTokenBudget(it); tokenBudget = it },
            showTaskCost = showTaskCost, onShowTaskCost = { flags.setShowTaskCost(it); showTaskCost = it },
            pocketGuard = pocketGuard, onPocketGuard = { pocketPrefs.edit().putBoolean(com.orbit.assistant.pocket.PocketGuardManager.ENABLED, it).apply(); pocketGuard = it },
            pocketCompletionLock = pocketCompletionLock, onPocketCompletionLock = { pocketPrefs.edit().putBoolean(com.orbit.assistant.pocket.PocketGuardManager.LOCK_ON_COMPLETION, it).apply(); pocketCompletionLock = it },
            selfConfig = selfConfig, onSelfConfig = { flags.setSelfConfig(it); selfConfig = it },
            selfOperate = selfOperate, onSelfOperate = { flags.setSelfOperate(it); selfOperate = it },
            pipOperate = pipOperate, onPipOperate = { flags.setPipOperate(it); pipOperate = it },
            externalSchedule = externalSchedule, onExternalSchedule = { flags.setExternalSchedule(it); externalSchedule = it },
            onOpenAppPace = { page = SettingsPage.AppPace },
            deviceAccess = (context.applicationContext as com.orbit.assistant.OrbitApp).deviceAccess.settings,
            scrollState = pageScrolls.of(SettingsPage.DuringWork),
        )
        SettingsPage.AppPace -> AppPaceScreen(operatingPace, flags, onBack = { page = SettingsPage.DuringWork })
        SettingsPage.Language -> LanguageScreen(language, onLanguage = { AppLanguage.set(context, it) }, onBack = toHome)
        SettingsPage.Recommendations -> RecommendedTasksScreen(recommendedTasks, onBack = toHome,
            onOpenChecklists = { page = SettingsPage.Checklists },
            onOpenWorkflows = { page = SettingsPage.Workflows })
        SettingsPage.Checklists -> SavedChecklistsScreen(savedChecklists, onBack = toHome)
        SettingsPage.Workflows -> WorkflowsScreen(workflows, onBack = toHome)
        SettingsPage.Capsule -> CapsuleScreen(
            capsuleMode, onMode = {
                flags.setCapsuleMode(it)
                if (CapsuleSetup.needsAccessibility(it, ScreenAccessibility.instance.value != null)) onFix(Fix.OpenAccessibility)
            }, onBack = toHome,
            idleOpacity = capsuleIdleOpacity,
            onIdleOpacity = { flags.setCapsuleIdleOpacity(it); capsuleIdleOpacity = it },
            cardScale = capsuleCardScale,
            onCardScale = { flags.setCapsuleCardScale(it); capsuleCardScale = it },
        )
        SettingsPage.Plugins -> PluginsScreen(pluginRegistry, onBack = toHome)
        SettingsPage.EnvVars -> EnvVarSettingsScreen(remember { com.orbit.assistant.settings.EnvVarStore.get(context) }, onBack = toAdvanced)
        SettingsPage.Sandbox -> SandboxScreen(onBack = toAdvanced)
        SettingsPage.Recovery -> RecoveryScreen(
            onBack = toAdvanced, onOpenSelfCheck = { page = SettingsPage.SelfCheck }, scrollState = pageScrolls.of(SettingsPage.Recovery),
        )
        SettingsPage.SelfCheck -> SelfCheckScreen(status, onBack = back)
        SettingsPage.ComputerAccess -> McpScreen(mcp, onBack = toAdvanced)
        SettingsPage.McpServers -> mcpServers?.let { McpServersScreen(it, onBack = toAdvanced) }
        SettingsPage.Root -> RootScreen(helperRow = status.sdkInt >= Prerequisites.MIN_SDK, onBack = toAdvanced)
        SettingsPage.Developer -> DeveloperOptionsScreen(
            speed, onSpeed = { flags.setSpeed(it); speed = it }, onBack = toAdvanced,
            deviceFiles = deviceFiles, onDeviceFiles = { flags.setDeviceFiles(it); deviceFiles = it },
            grounding = visionConfig?.let { GroundingSetting(it.model, it.capabilities.groundingVerified) },
            onGrounding = { verified -> scope.launch { withContext(Dispatchers.IO) { store.setVisionGroundingVerified(verified) } } },
            onOpenRunStats = { page = SettingsPage.RunStats },
            onDeviceDirectories = { page = SettingsPage.DeviceDirectories },
            scrollState = pageScrolls.of(SettingsPage.Developer),
        )
        SettingsPage.DeviceDirectories -> DeviceDirectoriesScreen(
            remember { com.orbit.assistant.settings.DeviceDirectoryStore.get(context) },
            remember { com.orbit.assistant.cap.phone.PhoneServices.of(context).hub },
            onBack = { page = SettingsPage.Developer },
        )
        SettingsPage.RunStats -> RunStatsScreen(remember { RunStore(context).metrics }, onBack = back)
        SettingsPage.Proactive -> com.orbit.assistant.proactive.ProactiveScreen(onBack = back)
        SettingsPage.Backup -> BackupScreen(onBack = toHome)
        SettingsPage.Pause -> PauseScreen(onBack = toHome, onFix = ::fix)
    }

    if (editingProxy) NetProxyDialog(
        initial = proxy.orEmpty(),
        onDismiss = { editingProxy = false },
        onSave = { v ->
            scope.launch {
                withContext(Dispatchers.IO) { proxies.set(v) }
                proxy = v.trim()
                editingProxy = false
            }
        },
    )

    if (editingSearch) WebSearchDialog(
        initial = webSearch ?: WebSearchConfig(),
        onDismiss = { editingSearch = false },
        onSave = { config ->
            scope.launch {
                withContext(Dispatchers.IO) { searchSettings.set(config) }
                webSearch = searchSettings.get()
                editingSearch = false
            }
        },
    )

    explaining?.let { p ->
        val e = StatusCopy.explain(p, androidRelease)
        OrbitDialog(
            onDismissRequest = { explaining = null },
            title = { Text(e.title) },
            text = {
                Column {
                    Text(e.body)
                    e.secondaryAction?.let { (label, destination) ->
                        TextButton(onClick = {
                            explaining = null
                            fix(destination)
                        }) { Text(label) }
                    }
                }
            },
            confirmButton = {
                if (e.action != null && e.fix != null) {
                    TextButton({ explaining = null; fix(e.fix) }) { Text(e.action) }
                } else {
                    TextButton({ explaining = null }) { Text(stringResource(R.string.ok_got_it)) }
                }
            },
            dismissButton = if (e.fix != null) ({ TextButton({ explaining = null }) { Text(stringResource(R.string.cancel)) } }) else null,
        )
    }

    if (confirmingQuit) {
        AlertDialog(
            onDismissRequest = { confirmingQuit = false },
            title = { Text(stringResource(R.string.quit_title)) },
            text = { Text(stringResource(R.string.quit_confirm_body)) },
            confirmButton = {
                TextButton({ confirmingQuit = false; com.orbit.assistant.OrbitQuit.quit(context) }) {
                    Text(stringResource(R.string.quit_confirm_action), color = OrbitTheme.colors.bad)
                }
            },
            dismissButton = { TextButton({ confirmingQuit = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (editingAutoArchive) {
        AutoArchiveDialog(
            current = autoArchiveDays,
            onPick = { days ->
                flags.setAutoArchiveDays(days)
                autoArchiveDays = days
                editingAutoArchive = false
                // \u9009\u5b8c\u9a6c\u4e0a\u6309\u65b0\u8bbe\u7f6e\u8dd1\u4e00\u6b21,\u8001\u5bf9\u8bdd\u7acb\u523b\u8fdb\u5f52\u6863
                (context.applicationContext as com.orbit.assistant.OrbitApp).autoArchiveNow()
            },
            onDismiss = { editingAutoArchive = false },
        )
    }
}

/** \u4e0d\u5e26\u72b6\u6001\u7684\u8bbe\u7f6e\u9996\u9875,\u4fbf\u4e8e\u6d4b\u8bd5\u3002\u9996\u9875\u53ea\u5217\u5e38\u7528\u5165\u53e3,\u9ad8\u7ea7\u80fd\u529b\u7edf\u4e00\u4ece [onOpenAdvanced] \u8fdb\u5165\u3002 */
@Composable
internal fun SettingsContent(
    status: SystemStatus,
    androidRelease: String,
    /** \u5f53\u524d\u4e3b\u6a21\u578b\u7684\u540d\u5b57;\u6ca1\u6709\u53ef\u7528\u7684\u4e3b\u6a21\u578b\u65f6\u4e3a\u7a7a\u3002 */
    mainModel: String?,
    onBack: () -> Unit,
    onProblem: (Problem) -> Unit,
    onOpenModels: () -> Unit,
    onOpenPhoneOps: () -> Unit = {},
    onOpenCalls: () -> Unit = {},
    wechatState: WechatConnectionState = WechatConnectionState.NeedsBinding,
    wechatBound: Boolean = false,
    onOpenWechat: () -> Unit = {},
    /** \u300c\u4e3b\u52a8\u80fd\u529b\u300d\u7684\u5165\u53e3,\u5728\u300c\u5fae\u4fe1\u300d\u548c\u300c\u4efb\u52a1\u8fd0\u884c\u300d\u4e4b\u95f4\u3002 */
    onOpenProactive: () -> Unit = {},
    onOpenAppAccess: () -> Unit = {},
    onOpenSmsLogin: () -> Unit = {},
    onOpenDuringWork: () -> Unit = {},
    /** \u60ac\u6d6e\u80f6\u56ca\u6b64\u523b\u7684\u9009\u62e9,\u5199\u5728\u300c\u60ac\u6d6e\u80f6\u56ca\u300d\u4e00\u884c\u7684\u53f3\u8fb9\u3002 */
    capsuleMode: CapsuleMode = CapsuleMode.DEFAULT,
    onOpenCapsule: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    /** \u6b64\u523b\u9009\u7684\u754c\u9762\u8bed\u8a00,\u5199\u5728\u300c\u8bed\u8a00\u4e0e\u5916\u89c2\u300d\u4e00\u884c\u7684\u53f3\u8fb9\u3002 */
    language: AppLanguage = AppLanguage.System,
    onOpenLanguage: () -> Unit = {},
    onOpenMemory: (() -> Unit)? = null,
    onOpenBackup: (() -> Unit)? = null,
    /** \u300c\u6682\u505c Orbit\u300d\u9875\u7684\u5165\u53e3;\u6682\u505c\u7740\u65f6\u9996\u9875\u8fd9\u4e00\u884c\u5199\u300c\u5df2\u6682\u505c\u300d\u3002 */
    onOpenPause: (() -> Unit)? = null,
    orbitPaused: Boolean = false,
    onOpenRecommendations: () -> Unit = {},
    onOpenPersonas: (() -> Unit)? = null,
    onOpenAdvanced: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
    onOpenPersonal: () -> Unit = {},
    onOpenPlans: () -> Unit = {},
    versionName: String = "",
    updateVersion: String? = null,
    onOpenAbout: () -> Unit = {},
    onOpenUsage: () -> Unit = {},
    onOpenOrbitSystems: () -> Unit = {},
    personalStart: Boolean = false,
    onPersonalStart: ((Boolean) -> Unit)? = null,
    /** \u81ea\u52a8\u5f52\u6863:\u591a\u4e45\u6ca1\u6709\u65b0\u6d88\u606f\u7684\u5bf9\u8bdd\u81ea\u52a8\u5f52\u6863;0 \u8868\u793a\u5173\u95ed\u3002 */
    autoArchiveDays: Int = 0,
    onOpenAutoArchive: () -> Unit = {},
    /** \u9876\u4e0a\u641c\u7d22\u6846\u91cc\u7684\u5b57;\u975e\u7a7a\u65f6\u8fd9\u4e00\u9875\u6362\u6210\u641c\u7d22\u7ed3\u679c,\u8fd4\u56de\u952e\u5148\u6e05\u7a7a\u5b83\u3002\u72b6\u6001\u7531\u5207\u9875\u7684\u4e00\u65b9\u6301\u6709,\u4ece\u7ed3\u679c\u70b9\u8fdb\u5b50\u9875\u518d\u56de\u6765\u8fd8\u5728\u3002 */
    searchQuery: String = "",
    onSearchQuery: (String) -> Unit = {},
    /** \u6b64\u523b\u5177\u5907\u7684\u80fd\u529b:\u8981\u67d0\u79cd\u80fd\u529b\u7684\u5165\u53e3(\u89c1 [SettingsSearchIndex])\u5728\u8bbe\u7f6e\u91cc\u4e0d\u663e\u793a\u65f6,\u641c\u7d22\u91cc\u4e5f\u4e0d\u51fa\u73b0\u3002 */
    searchAvailable: Set<SettingsRequirement> = emptySet(),
    onOpenSearchResult: (SettingsDestination) -> Unit = {},
    /** \u8fd9\u4e00\u9875\u7684\u6eda\u52a8\u72b6\u6001;\u5207\u9875\u7684\u4e00\u65b9\u7ed9\u8fdb\u6765,\u4ece\u5b50\u9875\u56de\u6765\u624d\u505c\u5f97\u4f4f\u3002 */
    scrollState: ScrollState = rememberScrollState(),
) {
    val check = Prerequisites.check(status, hasMainModel = mainModel != null)
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? com.orbit.assistant.OrbitApp }
    val usageFlow = remember(app) { app?.usage?.version ?: MutableStateFlow(0L) }
    val usageVersion by usageFlow.collectAsState()
    val usageCost = remember(app, usageVersion) {
        app?.usage?.let { usageCostLast7Days(it.snapshot()) } ?: UsageCostSummary(0L, 0.0, false)
    }
    val flags = remember(context) { FeatureFlags.get(context) }
    var tokenSaver by remember { mutableStateOf(flags.tokenSaver()) }
    var wakeWord by remember { mutableStateOf(flags.wakeWord()) }
    val costText = if (usageCost.priced) "≈${NumberFormat.getCurrencyInstance(Locale.US).format(usageCost.usd)}" else stringResource(R.string.usage_cost_unpriced)
    if (searchQuery.isNotEmpty()) BackHandler { onSearchQuery("") }
    PageScaffold(stringResource(R.string.settings_title), onBack, scrollState = scrollState, viewportModifier = Modifier.imePadding()) {
        SettingsSearchBar(searchQuery, onSearchQuery)
        Spacer(Modifier.height(12.dp))
        if (searchQuery.isNotBlank()) {
            SettingsSearchResults(searchQuery, remember(searchAvailable) { SettingsSearchIndex.available(searchAvailable) }, onOpenSearchResult)
            return@PageScaffold
        }

        StatusSummary(check, onProblem)

        GroupLabel(stringResource(R.string.settings_model))
        GroupCard {
            ListRow(OrbitIcons.Spark, stringResource(R.string.settings_model), first = true, onClick = onOpenModels) {
                RowValue(mainModel ?: stringResource(R.string.settings_not_set))
                RowChevron()
            }
        }

        GroupLabel(stringResource(R.string.usage_cost_title))
        GroupCard {
            ListRow(OrbitIcons.Clock, stringResource(R.string.usage_cost_title), first = true, onClick = onOpenUsage) {
                RowValue(stringResource(R.string.usage_cost_value, UsageCopy.compactTokens(usageCost.tokens), costText))
                RowChevron()
            }
            ListRow(OrbitIcons.Spark, stringResource(R.string.settings_token_saver), stringResource(R.string.settings_token_saver_sub)) {
                OrbitSwitch(tokenSaver, { on -> tokenSaver = on; flags.setTokenSaver(on) }, Modifier.testTag("settings-token-saver"))
            }
            ListRow(OrbitIcons.Spark, stringResource(R.string.settings_wake_word), stringResource(R.string.settings_wake_word_sub)) {
                OrbitSwitch(wakeWord, { on -> wakeWord = on; flags.setWakeWord(on) }, Modifier.testTag("settings-wake-word"))
            }
        }

        GroupLabel(stringResource(R.string.settings_capabilities))
        GroupCard {
            ListRow(OrbitIcons.Phone, stringResource(R.string.settings_phone_ops), first = true, onClick = onOpenPhoneOps) {
                PhoneOpsPill(status)
                RowChevron()
            }
            onOpenPause?.let {
                ListRow(
                    OrbitIcons.Power, stringResource(R.string.pause_title),
                    stringResource(if (orbitPaused) R.string.pause_row_sub_paused else R.string.pause_row_sub_active),
                    onClick = it,
                ) {
                    RowValue(
                        stringResource(if (orbitPaused) R.string.pause_helper_paused else R.string.pause_state_active),
                        if (orbitPaused) ValueTone.Plain else ValueTone.Ok,
                    )
                    RowChevron()
                }
            }
            ListRow(OrbitIcons.Clock, stringResource(R.string.drawer_plans), onClick = onOpenPlans) { RowChevron() }
            ListRow(OrbitIcons.Paperclip, stringResource(R.string.file_library_title), onClick = onOpenFiles) { RowChevron() }
            ListRow(OrbitIcons.Chats, stringResource(R.string.wechat_title), onClick = onOpenWechat) {
                WechatEntryStatus(wechatState, wechatBound)
                RowChevron()
            }
            ListRow(OrbitIcons.Ripple, stringResource(R.string.proactive_title), onClick = onOpenProactive) { RowChevron() }
            if (personalStart) {
                ListRow(OrbitIcons.Message, stringResource(R.string.drawer_personal), onClick = onOpenPersonal) { RowChevron() }
            }
        }

        GroupLabel(stringResource(R.string.settings_preferences))
        GroupCard {
            ListRow(OrbitIcons.Moon, stringResource(R.string.settings_during_work), first = true, onClick = onOpenDuringWork) { RowChevron() }
            ListRow(OrbitIcons.Message, CapsuleSettingsCopy.TITLE, onClick = onOpenCapsule) {
                RowValue(CapsuleSettingsCopy.label(capsuleMode))
                RowChevron()
            }
            ListRow(OrbitIcons.Globe, stringResource(R.string.settings_language_appearance), onClick = onOpenLanguage) {
                RowValue(languageLabel(language))
                RowChevron()
            }
            // \u4eba\u683c\u548c\u8bed\u8a00\u3001\u5916\u89c2\u662f\u4e00\u7c7b:\u5b9a Orbit \u600e\u4e48\u8868\u73b0\u7684\u5168\u5c40\u53d6\u503c\u3002\u884c\u5c3e\u662f\u73b0\u5728\u5728\u7528\u7684,\u4e3b\u754c\u9762\u4e0a\u6ca1\u6709\u522b\u7684\u5730\u65b9\u663e\u793a\u5b83
            onOpenPersonas?.let { open ->
                val personas = (LocalContext.current.applicationContext as? com.orbit.assistant.OrbitApp)?.personas
                ListRow(OrbitIcons.Chats, stringResource(R.string.persona_title), onClick = open) {
                    if (personas != null) RowValue(personaSummaryValue(personas))
                    RowChevron()
                }
            }
            val (notifText, notifTone) = StatusCopy.notificationSummary(status.notificationOverview().summary)
            ListRow(OrbitIcons.Bell, StatusCopy.NOTIFICATIONS, onClick = onOpenNotifications) {
                RowValue(notifText, notifTone)
                RowChevron()
            }
            onPersonalStart?.let { change ->
                val label = stringResource(R.string.settings_personal_start)
                ListRow(OrbitIcons.Spark, label) {
                    OrbitSwitch(personalStart, change, Modifier.semantics { contentDescription = label })
                }
            }
        }

        GroupLabel(stringResource(R.string.settings_data))
        GroupCard {
            onOpenMemory?.let {
                ListRow(OrbitIcons.Heart, stringResource(R.string.memory_and_skills), first = true, onClick = it) { RowChevron() }
            }
            onOpenBackup?.let {
                ListRow(OrbitIcons.Archive, stringResource(R.string.backup_title), first = onOpenMemory == null, onClick = it) { RowChevron() }
            }
            ListRow(
                OrbitIcons.Archive,
                stringResource(R.string.settings_auto_archive),
                first = onOpenMemory == null && onOpenBackup == null,
                onClick = onOpenAutoArchive,
            ) {
                RowValue(
                    if (autoArchiveDays <= 0) stringResource(R.string.state_off)
                    else pluralStringResource(R.plurals.settings_auto_archive_days, autoArchiveDays, autoArchiveDays),
                )
                RowChevron()
            }
            ListRow(
                OrbitIcons.Message,
                stringResource(R.string.recommendations_title),
                onClick = onOpenRecommendations,
            ) { RowChevron() }
            ListRow(OrbitIcons.Shield, stringResource(R.string.appaccess_title), onClick = onOpenAppAccess) { RowChevron() }
            ListRow(OrbitIcons.Shield, stringResource(R.string.sms_login_title), onClick = onOpenSmsLogin) { RowChevron() }
        }

        GroupLabel(stringResource(R.string.settings_advanced))
        GroupCard {
            ListRow(OrbitIcons.Wrench, stringResource(R.string.settings_advanced), first = true, onClick = onOpenAdvanced) { RowChevron() }
            ListRow(OrbitIcons.Spark, stringResource(R.string.settings_orbit_systems), onClick = onOpenOrbitSystems) { RowChevron() }
        }
        GroupCard {
            ListRow(OrbitIcons.Info, stringResource(R.string.settings_about), first = true, onClick = onOpenAbout) {
                TrailingValue(AboutCopy.settingsValue(updateVersion, versionName))
                RowChevron()
            }
        }
    }
}

/** \u9ad8\u7ea7\u4e0e\u5176\u4ed6:\u7f51\u7edc\u4e0e\u8fde\u63a5\u3001\u7ef4\u62a4\u3001\u5f00\u53d1\u8005\u4e09\u7ec4;\u5404\u80fd\u529b\u4ecd\u4f7f\u7528\u539f\u6765\u7684\u5b8c\u6574\u5b50\u9875\u3002 */
@Composable
fun AdvancedSettingsContent(
    onBack: () -> Unit,
    proxy: String? = null,
    proxyNote: String? = null,
    onOpenProxy: () -> Unit = {},
    webSearch: WebSearchConfig? = null,
    onOpenWebSearch: () -> Unit = {},
    sandbox: SandboxStatus? = null,
    onOpenSandbox: () -> Unit = {},
    pluginsCount: Int? = null,
    onOpenPlugins: () -> Unit = {},
    onOpenEnvVars: () -> Unit = {},
    showRecovery: Boolean = true,
    onOpenRecovery: () -> Unit = {},
    computerAccess: Boolean? = null,
    onOpenComputerAccess: () -> Unit = {},
    mcpServersCount: Int? = null,
    onOpenMcpServers: () -> Unit = {},
    showRoot: Boolean = false,
    rootCommands: Boolean = false,
    onOpenRoot: () -> Unit = {},
    showDeveloper: Boolean = false,
    onOpenDeveloper: () -> Unit = {},
    onQuit: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    PageScaffold(stringResource(R.string.settings_advanced), onBack, scrollState = scrollState) {
        val sandboxRow = sandbox?.takeIf { it !is SandboxStatus.Unsupported }
        if (computerAccess != null || mcpServersCount != null || pluginsCount != null || showRoot) {
            GroupLabel(stringResource(R.string.settings_extensions))
            GroupCard {
                var first = true
                fun take(): Boolean = first.also { first = false }
                computerAccess?.let { on ->
                    ListRow(OrbitIcons.Desktop, stringResource(R.string.mcp_title), first = take(), onClick = onOpenComputerAccess) {
                        RowValue(stringResource(if (on) R.string.state_on else R.string.state_off)); RowChevron()
                    }
                }
                mcpServersCount?.let { count ->
                    ListRow(OrbitIcons.Link, stringResource(R.string.mcp_servers_title), first = take(), onClick = onOpenMcpServers) {
                        RowValue(stringResource(R.string.mcp_servers_count, count)); RowChevron()
                    }
                }
                pluginsCount?.let {
                    ListRow(OrbitIcons.Spark, stringResource(R.string.plugins_title), first = take(), onClick = onOpenPlugins) {
                        RowValue(trPlural(R.plurals.plugins_count, it)); RowChevron()
                    }
                }
                if (showRoot) {
                    ListRow(OrbitIcons.Key, PhoneSetupCopy.ROOT_GROUP, PhoneSetupCopy.rootEntryLine(rootCommands), first = take(), onClick = onOpenRoot) {
                        RowChevron()
                    }
                }
            }
        }
        GroupCard {
            ListRow(OrbitIcons.Code, stringResource(R.string.env_vars_title), first = true, onClick = onOpenEnvVars) { RowChevron() }
        }
        if (proxy != null || webSearch != null) {
            GroupLabel(stringResource(R.string.settings_network))
            GroupCard {
                var first = true
                fun take(): Boolean = first.also { first = false }
                proxy?.let {
                    ListRow(OrbitIcons.Link, NetProxyCopy.TITLE, proxyNote, first = take(), onClick = onOpenProxy) {
                        RowValue(NetProxyCopy.value(it))
                        RowChevron()
                    }
                }
                webSearch?.let { config ->
                    ListRow(OrbitIcons.Globe, stringResource(R.string.web_search_title), first = take(), onClick = onOpenWebSearch) {
                        RowValue(WebSearchCopy.value(config)); RowChevron()
                    }
                }
            }
        }
        if (sandboxRow != null) {
            GroupLabel(stringResource(R.string.settings_runtime))
            GroupCard {
                ListRow(OrbitIcons.Terminal, stringResource(R.string.settings_sandbox), first = true, onClick = onOpenSandbox) {
                    RowValue(sandboxValue(sandboxRow)); RowChevron()
                }
            }
        }
        if (showRecovery) {
            GroupLabel(stringResource(R.string.settings_maintenance))
            GroupCard {
                ListRow(OrbitIcons.Wrench, stringResource(R.string.settings_recovery), first = true, onClick = onOpenRecovery) { RowChevron() }
            }
        }
        if (showDeveloper) {
            GroupLabel(stringResource(R.string.settings_developer_group))
            GroupCard {
                ListRow(OrbitIcons.Code, stringResource(R.string.settings_developer), first = true, onClick = onOpenDeveloper) { RowChevron() }
            }
        }

        // \u5b8c\u5168\u9000\u51fa:\u548c\u65e0\u969c\u788d\u670d\u52a1\u4e0d\u540c,\u5b83\u53ea\u662f\u8ba9 Orbit \u5b89\u9759\u4e0b\u6765;\u4e0b\u6b21\u6253\u5f00 App \u5c31\u56de\u6765
        GroupCard {
            ListRow(
                OrbitIcons.Power, stringResource(R.string.quit_title), note = stringResource(R.string.quit_row_sub),
                first = true, titleColor = OrbitTheme.colors.bad, onClick = onQuit,
            ) { RowChevron() }
        }
    }
}

/** \u300c\u624b\u673a\u64cd\u4f5c\u300d\u4e00\u884c\u5c3e\u90e8\u7684\u72b6\u6001\u80f6\u56ca:\u65e0\u969c\u788d\u548c\u5185\u7f6e\u52a9\u624b\u90fd\u5c31\u7eea\u624d\u662f\u300c\u53ef\u7528\u300d\u3002 */
@Composable
private fun PhoneOpsPill(status: SystemStatus) {
    when {
        status.sdkInt < Prerequisites.MIN_SDK -> StatusPill(stringResource(R.string.pill_unsupported), PillTone.Neutral)
        status.builtinShell == BuiltinShellStatus.Running && status.accessibility == AccessibilityState.On -> StatusPill(stringResource(R.string.pill_available), PillTone.Ok)
        else -> StatusPill(stringResource(R.string.pill_needs_attention), PillTone.Warn)
    }
}

private fun sandboxValue(s: SandboxStatus): String = when (s) {
    is SandboxStatus.Ready -> tr(R.string.sandbox_ready)
    is SandboxStatus.Installing -> tr(R.string.sandbox_preparing)
    is SandboxStatus.Broken -> tr(R.string.pill_needs_attention)
    else -> tr(R.string.sandbox_not_prepared)
}

/**
 * \u9875\u9762\u9876\u4e0a\u7684\u603b\u72b6\u6001:\u4e00\u5207\u6b63\u5e38\u662f\u300c\u4e00\u5207\u5c31\u7eea\u300d;\u5426\u5219\u53d8\u6210\u7b2c\u4e00\u4e2a\u95ee\u9898\u7684\u63d0\u793a,\u5e26\u4fee\u590d\u6309\u94ae\u3002
 * \u7126\u70b9\u63d0\u9192\u6539\u4e0d\u4e86,\u53ea\u5728\u624b\u673a\u64cd\u4f5c\u9875\u7684\u300c\u7cfb\u7edf\u7248\u672c\u300d\u4e00\u884c\u91cc\u63d0\u793a,\u4e0d\u5360\u8fd9\u91cc\u3002
 */
@Composable
private fun StatusSummary(check: Prerequisites.Check, onProblem: (Problem) -> Unit) {
    val problem = check.problems.firstOrNull { it != Problem.FocusMayLeak }
    if (problem == null) {
        StateCard(OrbitIcons.Check, stringResource(R.string.all_ready), tone = TileTone.Ok, modifier = Modifier.testTag("settings-status"))
    } else {
        val copy = StatusCopy.banner(problem)
        StateCard(
            OrbitIcons.Exclaim, copy.title, copy.detail,
            if (problem in check.blockers) TileTone.Bad else TileTone.Warn,
            Modifier.testTag("settings-status"),
        ) {
            OrbitButton(copy.link, { onProblem(problem) }, kind = ButtonKind.Tonal, size = ButtonSize.Small)
        }
    }
}
