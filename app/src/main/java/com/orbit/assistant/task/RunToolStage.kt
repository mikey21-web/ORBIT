package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.screen.uistate.IdleScroll
import com.orbit.assistant.core.cap.web.PagePacing
import com.orbit.assistant.core.screen.uistate.PlacePace
import kotlin.random.Random
import com.orbit.assistant.core.action.OutwardPacing
import com.orbit.assistant.settings.ui.StatusCopy
import com.orbit.assistant.cap.sandbox.GrantedFolderFiles
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.phone.setup.RootShell
import com.orbit.assistant.cap.root.RootCommands
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.cap.sandbox.FolderFileImporter
import com.orbit.assistant.core.cap.wechat.explicitWechatOwnerRequest
import com.orbit.assistant.wechat.AndroidWechatOwnerPort
import com.orbit.assistant.core.run.ChildAgentRunner
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.media.BitmapImageOps
import com.orbit.assistant.cap.web.LazyWebPort
import com.orbit.assistant.cap.web.WebStack
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.cap.web.WEB

// \u8fd0\u884c\u88c5\u914d:\u5de5\u5177\u5206\u53d1\u5668
internal suspend fun TaskRun.assembleTools(a: RunAssembly, m: RunModels, ph: RunPhone, mem: RunMemory, rec: RunRecord, pr: RunPrompt, web: LazyWebPort?): RunTools {
    var smsLogin by a::smsLogin
    var webStack by a::webStack
    var dispatcher by a::dispatcher
    var approval by a::approval
    val resources = a.resources
    val approvalControl = a.approvalControl
    val side = a.side
    val model = m.model
    val vision = m.vision
    val visionFallbacks = m.visionFallbacks
    val appAccess = ph.appAccess
    val metrics = ph.metrics
    val pace = ph.pace
    val accessedPhone = ph.accessedPhone
    val privatePhone = ph.privatePhone
    val speed = mem.speed
    val memory = mem.memory
    val taskMemory = mem.taskMemory
    val utterances = mem.utterances
    val catalog = mem.catalog
    val sink = rec.sink
    val userScreens = pr.userScreens
    val basePrompt = pr.basePrompt
    val personaLabel = pr.personaLabel
    val runSpec = pr.runSpec
    // \u5916\u90e8 MCP server \u53ea\u5728\u4e3b\u4efb\u52a1\u63a5;\u5b50\u4efb\u52a1/\u6761\u4ef6\u68c0\u67e5/\u8bc4\u6d4b\u4e0d\u63a5,\u907f\u514d\u7ed5\u8fc7\u7236\u4efb\u52a1\u5ba1\u6279\u3001\u5f71\u54cd\u8bc4\u6d4b\u53ef\u590d\u73b0
    if (!conditionCheck) {
        // \u8fde\u4e0a\u7684\u5f53\u573a\u5f52 resources:\u6536\u5c3e(\u542b\u53d6\u6d88\u3001\u5931\u8d25\u3001\u8fde\u5230\u4e00\u534a\u88ab\u505c)\u5173\u4f5c\u7528\u57df\u65f6\u4e00\u8d77\u5173,stdio server \u7684\u8fdb\u7a0b\u548c\u6c99\u7bb1\u79df\u7ea6\u8ddf\u7740\u653e\u6389
        mcpConnections = (service.application as OrbitApp).mcpServers.connectionsFor(
            resources,
            com.orbit.assistant.mcp.ConversationMcpResultStore(SandboxDirs(service), workspaceKey),
            workspaceKey.wire,
        )
        // \u8fde\u63a5\u5931\u8d25\u3001\u8d85\u8fc7\u603b\u65f6\u9650\u6ca1\u8fde\u4e0a\u7684\u53ea\u5728\u4efb\u52a1\u5361\u7247\u4e0a\u63d0\u793a\u4e00\u53e5,\u4e0d\u6253\u65ad\u4efb\u52a1;\u8be6\u60c5\u5728\u8bbe\u7f6e\u9875\u7684\u5065\u5eb7\u72b6\u6001\u91cc
        mcpConnections?.failures?.takeIf { it.isNotEmpty() }?.let { failures ->
            val store = (service.application as OrbitApp).mcpServers
            val names = store.servers.value.associate { it.id to it.name }
            (runState._state.value as? TaskState.Running)?.let {
                publish(it.copy(note = tr(R.string.mcp_servers_run_failed, failures.joinToString(", ") { f -> names[f.first] ?: f.first })))
            }
        }
    }
    // \u5bf9\u8bdd\u91cc\u6709\u901a\u77e5\u63d0\u9192(\u7b2c\u4e09\u65b9\u6587\u5b57)\u65f6\u548c\u7535\u8111\u4ea4\u6765\u7684\u4efb\u52a1\u4e00\u6837:\u4e0d\u7ba1\u300c\u81ea\u4e3b\u6a21\u5f0f\u300d\u5f00\u6ca1\u5f00,\u4ed8\u6b3e\u7167\u6837\u5148\u95ee
    val runApproval = approvalControl.start(alwaysAsk = provenance.origin == RunOrigin.Mcp || noticeTainted).also { approval = it }
    // \u63d2\u4ef6:\u73af\u5883\u53d8\u91cf\u3001\u5de5\u5177\u89c4\u683c\u3001\u63d0\u793a\u8bcd\u94a9\u5b50\u5171\u7528\u540c\u4e00\u4e2a\u811a\u672c\u5165\u53e3
    val pluginRunner = com.orbit.assistant.plugin.PluginScriptRunner(
        envProvider = { com.orbit.assistant.settings.EnvVarStore.get(service).all() })
    val pluginTools = (service.application as OrbitApp).plugins.toolSpecs()
    val promptHook = com.orbit.assistant.plugin.PluginPromptHook(
        (service.application as OrbitApp).plugins, pluginRunner, { model.name },
        { com.orbit.assistant.settings.EnvVarStore.get(service).all() })
    // \u4e00\u4e2a\u4efb\u52a1\u91cc\u6c99\u7bb1\u547d\u4ee4\u7d2f\u8ba1\u65f6\u957f\u4e0a\u9650(\u8bbe\u7f6e › \u5e72\u6d3b\u65f6,\u9ed8\u8ba4 30 \u5206\u949f);\u4e3b\u4efb\u52a1\u548c\u5b83\u6d3e\u7684\u5b50\u4efb\u52a1\u540c\u6863,\u5404\u81ea\u72ec\u7acb\u7d2f\u8ba1
    val sandboxBudgetMs = FeatureFlags.get(service).sandboxBudgetMinutes() * 60_000L
    val childRunner = if (provenance.origin == RunOrigin.Ui && web != null) ChildAgentRunner(
        create = { childSpec, childResources ->
            val childWeb = if (childSpec.parallelChild) {
                WebStack.childPort(service, childSpec.id.value, metrics.widthPixels, metrics.heightPixels,
                    metrics.densityDpi, childResources)
            } else web
            val childTools = toolDispatcher(privatePhone, model.capabilities.vision,
                web = childWeb, webPacing = { PagePacing.human() }, webPlacePace = { PlacePace.of(catalog.sitePace(it)) },
                webIdleScroll = { IdleScroll(Random.Default) },
                appPacing = { pace.appPacing() }, appTempo = { pace.of(it).tempo }, appCapped = { pace.capped(it) }, appIdleScroll = { IdleScroll(Random.Default) },
                sandbox = sandbox, workspace = { workspaceKey.wire }, runSpec = childSpec,
                conversationId = conversationId, inlineScreen = speed.inlineScreen,
                sandboxBudgetMs = sandboxBudgetMs,
                adaptiveVision = speed.adaptiveVision)
            childTools.manualControl = manualControl
            val tokenSaver = FeatureFlags.get(service).tokenSaver()
            AgentLoop(model, childTools, basePrompt, maxSteps = childSpec.stepBudget ?: AgentLoop.UNLIMITED_STEPS,
                // \u5b50\u4efb\u52a1\u8ddf\u7740\u8be2\u95ee / \u81ea\u4e3b;\u8be2\u95ee\u65f6\u5b83\u4e5f\u8fc7\u5173\u5361,\u5b50\u4efb\u52a1\u91cc\u82b1\u94b1\u7684\u4e00\u6b65\u4e00\u5f8b\u4e0d\u505a
                confirmations = runApproval.gate(), approvals = runApproval, autonomous = runApproval.startedAutonomous,
                promptTransform = { promptHook.transform(it) },
                reviewFinalAnswer = false, flags = speed, outwardPacing = OutwardPacing.human(), personaLabel = personaLabel,
                historyTurns = if (tokenSaver) 2 else 5,
                historyTokens = if (tokenSaver) 1_200 else 2_500)
        },
        store = (service.application as OrbitApp).childRuns,
        ownerAlive = { job?.isActive == true },
    ).also { children = it } else null
    // \u81ea\u8eab\u7aef\u53e3:\u53ea\u7ed9\u624b\u673a\u4e0a\u3001\u6709\u7528\u6237\u7684 UI \u4e3b\u4efb\u52a1;\u5b50\u4efb\u52a1\u3001\u6761\u4ef6\u68c0\u67e5\u3001\u5b9a\u65f6\u3001\u6e20\u9053\u3001MCP \u90fd\u6ca1\u6709\u3002
    // \u72b6\u6001\u53ea\u8bfb\u5de5\u5177\u4e00\u76f4\u7ed9;\u64cd\u4f5c\u7c7b\u5de5\u5177\u7b49\u7528\u6237\u6253\u5f00\u300c\u5141\u8bb8 Orbit \u64cd\u4f5c\u81ea\u5df1\u7684\u754c\u9762\u300d\u3002
    val selfPort = if (provenance.origin == RunOrigin.Ui && !conditionCheck) {
        (service.application as? OrbitApp)?.let { app -> com.orbit.assistant.self.AndroidSelfPort(app, conversationId, key) }
    } else null
    val deviceImports = if (provenance.origin == RunOrigin.Ui &&
        provenance.attendance != Attendance.Unattended && !runSpec.readOnly) {
        DeviceWorkspaceImports(SandboxDirs(service), sandbox::freeBytes, DeviceImportStore.get(service),
            resolveWorkspace = { workspaceKey }, conversationIdFor = { conversationId },
            limits = { FeatureFlags.get(service).attachmentLimits() }) // \u6bcf\u6b21\u5bfc\u5165\u73b0\u53d6\u6863\u4f4d,\u4e0e\u804a\u5929\u9644\u4ef6\u540c\u4e00\u5957
    } else null
    val folders = sandbox.folderFiles as? GrantedFolderFiles
    val tools = toolDispatcher(privatePhone, model.capabilities.vision, catalog, recordFrames = true,
        vision = vision?.let {
            VisionService(it, BitmapImageOps, fallbacks = visionFallbacks, onModelSwitch = { from, to, _ ->
                sink.event(RunEvent.State(System.currentTimeMillis(), "vision_fallback", "${from.name} -> ${to.name}"))
            })
        },
        smsLogin = if (provenance.origin == RunOrigin.Ui && !conditionCheck && !runSpec.readOnly) {
            com.orbit.assistant.cap.phone.sms.AndroidSmsLogin(service, phoneServices.smsLogin, appAccess,
                accessedPhone, privatePhone) { phone?.screen }.also { smsLogin = it }
        } else null,
        phoneCalls = (service.application as OrbitApp).callPort.takeIf {
            !conditionCheck && (service.application as OrbitApp).calls.settings.state.value.enabled
        },
        // \u8bbe\u7f6e\u91cc\u5141\u8bb8 Orbit \u6539\u81ea\u5df1\u65f6,\u624d\u628a settings_list\u3001settings_set \u53d1\u7ed9\u6a21\u578b
        selfConfig = if (FeatureFlags.get(service).selfConfig()) {
            com.orbit.assistant.settings.SelfConfigImpl(FeatureFlags.get(service))
        } else null,
        stableRefs = speed.inlineScreen, inlineScreen = speed.inlineScreen,
        adaptiveVision = speed.adaptiveVision,
        deepLinks = speed.deepLinks, memory = memory, profile = if (memory != null) memoryRuntime.profile() else null,
        taskMemory = taskMemory,
        utterances = utterances, conversationId = conversationId,
        web = web,
        // \u540c\u4e00\u4e2a\u7f51\u7ad9\u4e00\u9875\u4e00\u9875\u770b:\u6362\u9875\u524d\u8865\u8db3\u505c\u7559,\u4e0d\u8fde\u7740\u79d2\u5f00
        webPacing = { PagePacing.human() },
        // \u505c\u7559\u65f6\u50cf\u4eba\u4e00\u6837\u628a\u9875\u9762\u8f7b\u8f7b\u6eda\u51e0\u4e0b
        webIdleScroll = { IdleScroll(Random.Default) },
        // \u5728 App \u91cc\u4e00\u6b65\u4e00\u6b65\u64cd\u4f5c:\u52a8\u4f5c\u4e4b\u95f4\u505c\u4e00\u4f1a\u513f,\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684 App \u505c\u5f97\u66f4\u4e45\u3001\u5c4f\u6570\u6709\u4e0a\u9650
        // (\u5168\u5c40\u6863\u4f4d + \u8bbe\u7f6e\u91cc\u7684\u6309\u5e94\u7528\u8986\u76d6)
        appPacing = { pace.appPacing() },
        appTempo = { pace.of(it).tempo },
        appCapped = { pace.capped(it) },
        appIdleScroll = { IdleScroll(Random.Default) },
        // \u4e0a\u4f20\u53ea\u8ba4\u5f53\u524d\u5de5\u4f5c\u533a\u91cc\u7684\u666e\u901a\u6587\u4ef6(\u4e0e\u6c99\u7bb1\u540c\u4e00\u5957\u8def\u5f84\u89c4\u5219);\u6280\u80fd\u76ee\u5f55\u3001\u5de5\u4f5c\u533a\u5916\u4e00\u5f8b\u8d8a\u754c
        workspacePath = web?.let { { p: String -> sandbox.uploadCheck(workspaceKey, p) } },
        // \u540c\u9879\u76ee\u5bf9\u8bdd\u5171\u7528 p:<projectId>,\u5176\u4f59\u6309\u5bf9\u8bdd\u9694\u79bb
        sandbox = sandbox, workspace = { workspaceKey.wire },
        sandboxBudgetMs = sandboxBudgetMs,
        deviceFiles = if (deviceImports != null && FeatureFlags.get(service).deviceFiles()) {
            AndroidDeviceFiles(phoneServices.hub, com.orbit.assistant.settings.DeviceDirectoryStore.get(service), deviceImports)
        } else null,
        folderFileImporter = if (deviceImports != null && folders != null) {
            FolderFileImporter { path, workspace -> deviceImports.fromFolder(path, workspace, folders::openForImport) }
        } else null,
        audio = audioPort,
        image = imagePort,
        imageSaveEnabled = imageSettings.state.value.saveEnabled,
        imageAskBeforeSave = imageSettings.state.value.askBeforeSave,
        imageMaxPerTask = imageSettings.state.value.maxPerTask,
        video = videoPort,
        videoGeneration = videoGenerationPort,
        videoMaxPerTask = videoSettings.state.value.maxPerTask,
        videoDurationSec = videoSettings.state.value.durationSec,
        videoAspect = videoSettings.state.value.aspect,
        videoResolution = videoSettings.state.value.resolution,
        transcribeProvider = ::transcribePort,
        audioSaveEnabled = audioSettings.state.value.saveEnabled,
        audioAskBeforeSave = audioSettings.state.value.askBeforeSave,
        audioSpeakTool = audioSettings.state.value.speakTool,
        onSandboxCommand = { phoneRuntime.sandboxNote(StatusCopy.sandboxCommand(it, phoneRuntime.sandboxOnline())) },
        onSandboxProgress = { phoneRuntime.sandboxNote(StatusCopy.sandboxProgress(it, phoneRuntime.sandboxOnline())) },
        onSandboxPreparing = { phoneRuntime.sandboxNote(StatusCopy.RUNTIME_PREPARING) },
        onSandboxScript = { phoneRuntime.sandboxNote(StatusCopy.sandboxScript(phoneRuntime.sandboxOnline())) },
        imageOps = BitmapImageOps, runSpec = runSpec,
        userScreens = userScreens,
        scheduleTrigger = if (provenance.origin == RunOrigin.Ui) { trigger -> TriggerRuntime.schedule(service, trigger) } else null,
        scheduleAdmin = if (provenance.origin == RunOrigin.Ui) LocalScheduleAdmin(service) else null,
        childHost = childRunner,
        // \u7528\u6237\u8981\u6c42\u65f6\u5199\u4e0b\u6216\u6539\u5199\u4e2a\u4eba\u6280\u80fd(\u548c\u81ea\u5b66\u6536\u4e0b\u7684\u653e\u5728\u540c\u4e00\u5904,\u8bbe\u7f6e\u91cc\u7acb\u523b\u80fd\u770b\u5230)
        personalSkills = memoryRuntime.skills(),
        // \u8fd9\u4e2a\u5bf9\u8bdd\u4e4b\u524d\u51e0\u8f6e\u7684\u8fd0\u884c\u8bb0\u5f55(\u53ea\u8bfb;history_read \u53ea\u8ba4 runSpec \u91cc\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u8f6e\u6b21)
        runRecords = RunStore(service).reader(),
        // \u8fd9\u4e24\u5929\u7684\u901a\u77e5\u539f\u6587\u548c\u5b58\u7740\u7684\u5404\u5929\u3001\u5404\u5468\u3001\u5404\u6708\u7684\u5f52\u7eb3(\u4e3b\u52a8\u80fd\u529b\u6512\u4e0b\u7684):\u53ea\u7ed9\u7528\u6237\u5728\u624b\u673a\u4e0a\u53d1\u8d77\u7684\u4efb\u52a1;\u4e3b\u52a8\u80fd\u529b\u6ca1\u5f00\u65f6\u4e0d\u53bb\u78b0\u5b83
        notices = if (provenance.origin == RunOrigin.Ui && !conditionCheck && FeatureFlags.get(service).proactive()) {
            (service.application as OrbitApp).proactive.noticeSource()
        } else null,
        // \u673a\u4e3b\u7ed3\u679c\u63a8\u9001:\u53ea\u7ed9\u7528\u6237\u660e\u8bf4\u300c\u53d1\u6211\u5fae\u4fe1\u300d\u7684\u624b\u673a UI \u4e3b\u4efb\u52a1;\u7ed1\u5b9a\u5feb\u7167\u3001\u590d\u67e5\u4e0e\u540c\u6587\u5e42\u7b49\u90fd\u5728\u53d1\u9001\u5668\u4e00\u4fa7
        wechatOwner = if (provenance.origin == RunOrigin.Ui && !conditionCheck && explicitWechatOwnerRequest(goal)) {
            AndroidWechatOwnerPort(service.application as OrbitApp, key)
        } else null,
        mcpServers = mcpEndpoints(),
        // \u4ec5\u7528\u6237\u660e\u786e\u914d\u7f6e\u5e76\u542f\u7528\u65f6\u63d0\u4f9b\u901a\u7528\u641c\u7d22;\u5426\u5219\u7ee7\u7eed\u7528\u6d4f\u89c8\u5668\u641c\u7d22\u3002
        webSearch = com.orbit.assistant.settings.WebSearchSettings.get(service).service(),
        // \u5df2 root \u7684\u624b\u673a\u4e0a\u7528\u6237\u6253\u5f00\u4e86\u300c\u5141\u8bb8 Orbit \u6267\u884c root \u547d\u4ee4\u300d\u624d\u767b\u8bb0 root \u5de5\u5177(\u5b50\u4efb\u52a1\u3001\u6761\u4ef6\u68c0\u67e5\u4e0d\u7ed9)
        root = phoneServices.shellManager.root.takeIf { !conditionCheck && it.commandsAllowed() }
            ?.let { r -> RootCommands(RootShell::su, r::commandsAllowed) { a -> if (a == null) r.suGone() else r.commandsDenied(a) } },
        // \u770b/\u64cd\u4f5c Orbit \u81ea\u5df1;\u5f00\u5173\u5173\u7740\u65f6\u53ea\u7ed9\u53ea\u8bfb\u72b6\u6001
        self = selfPort,
        selfOperate = selfPort?.takeIf { FeatureFlags.get(service).selfOperate() },
        pluginTools = pluginTools, pluginScriptRunner = pluginRunner,
        pluginArgsDir = java.io.File(service.cacheDir, "plugin-args"))
    dispatcher = tools
    tools.manualControl = manualControl
    manualTargetNow = target@{
        if (stopPressed || job?.isActive != true || takeover?.handedOver == true) return@target null
        val frame = runState._frames.value ?: return@target null
        if (dispatcher?.surface == WEB) {
            val stack = webStack ?: return@target null
            val tab = stack.pool.current(key) ?: return@target null
            if (!runState._webOpen.value || stack.handedOver || stack.onBorrowedTab) return@target null
            TaskRun.ManualTarget(stack.screen, "web:${tab.id}", frame.width, frame.height, stack.host.width, stack.host.height)
        } else {
            val p = phone ?: return@target null
            val display = p.display.current ?: return@target null
            if (runState._webOpen.value || !a.previewAllowed()) return@target null
            TaskRun.ManualTarget(accessedPhone, "phone:${display.displayId}", frame.width, frame.height, display.width, display.height)
        }
    }
    side.launch { manualControl.state.collect { loop?.state?.value?.let(::publish) } }
    return RunTools(runApproval, promptHook, tools)
}
