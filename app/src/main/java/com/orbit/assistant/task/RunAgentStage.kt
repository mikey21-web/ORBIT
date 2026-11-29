package com.orbit.assistant.task

import android.os.Build
import android.util.Log
import android.view.Display
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.web.LazyWebPort
import com.orbit.assistant.cap.web.WebHandover
import com.orbit.assistant.cap.web.WebSites
import com.orbit.assistant.core.action.OutwardPacing
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.ModelRouter
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.cap.web.WEB
import com.orbit.assistant.core.learn.knowledge.ChannelFacts
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.replay.RouteMatcher
import com.orbit.assistant.core.run.RunInput
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.tool.HandBack
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.takeover.HandoverActivity
import com.orbit.assistant.takeover.HandoverActivityCounter
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.takeover.TakeoverPort
import com.orbit.assistant.takeover.stoppedAt
import com.orbit.assistant.task.TaskRun.Companion.TAG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// \u8fd0\u884c\u88c5\u914d:Agent \u5faa\u73af\u4e0e\u63a5\u7ba1
internal suspend fun TaskRun.assembleAgent(a: RunAssembly, m: RunModels, ph: RunPhone, taskGate: TaskGate, mem: RunMemory, rec: RunRecord, pr: RunPrompt, web: LazyWebPort?, t: RunTools, priorTurns: List<Turn>): AgentLoop {
    var runStore by a::runStore
    var dispatcher by a::dispatcher
    var mcpEvents by a::mcpEvents
    var liveFeed by a::liveFeed
    val model = m.model
    val light = m.light
    val decision = m.decision
    val routedLight = m.routedLight
    val lightFallbacks = m.lightFallbacks
    val knowledge = m.knowledge
    val phoneScreen = ph.phoneScreen
    val apps = mem.apps
    val speed = mem.speed
    val switches = mem.switches
    val memory = mem.memory
    val profileSnapshot = mem.profileSnapshot
    val utterances = mem.utterances
    val catalog = mem.catalog
    val sink = rec.sink
    val trace = rec.trace
    val userScreens = pr.userScreens
    val basePrompt = pr.basePrompt
    val personaLabel = pr.personaLabel
    val runSpec = pr.runSpec
    val runApproval = t.runApproval
    val promptHook = t.promptHook
    val tools = t.tools
    // \u4e3b\u52a8\u80fd\u529b\u4ece\u901a\u77e5\u91cc\u6512\u4e0b\u3001\u591f\u683c\u5e26\u8fdb\u4efb\u52a1\u7684\u90a3\u4e00\u6bb5:\u53ea\u7ed9\u7528\u6237\u5728\u624b\u673a\u4e0a\u53d1\u8d77\u7684\u4efb\u52a1(\u4e0d\u7ed9\u5b9a\u65f6\u3001\u6e20\u9053\u3001\u7535\u8111\u4ea4\u6765\u7684,\u4e5f\u4e0d\u7ed9\u6761\u4ef6\u68c0\u67e5\u548c\u5b50\u4efb\u52a1);
    // \u4e3b\u52a8\u80fd\u529b\u6ca1\u5f00\u65f6\u4e0d\u53bb\u78b0\u5b83(\u8fde\u5bf9\u8c61\u90fd\u4e0d\u5efa)
    val observed = if (provenance.origin == RunOrigin.Ui && !conditionCheck && FeatureFlags.get(service).proactive()) {
        try {
            (service.application as OrbitApp).proactive.observedForTasks()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "could not read what was gathered from notifications: ${e.javaClass.simpleName}")
            null
        }
    } else null

    // \u4e3b\u6a21\u578b\u53ca\u5907\u63f4\u670d\u52a1\u5546\u90fd\u6765\u81ea\u5f00\u5c40\u90a3\u4e00\u4efd\u5feb\u7167\uff1b\u8fd0\u884c\u4e2d\u6539\u8bbe\u7f6e\u53ea\u5f71\u54cd\u4e0b\u4e00\u6b21\u4efb\u52a1\u3002
    val chainModels = m.mainFallbacks
    val chainProviderIds = m.mainProviderIds
    val tokenSaver = FeatureFlags.get(service).tokenSaver()
    val agent = AgentLoop(
        model, tools,
        basePrompt,
        promptTransform = { promptHook.transform(it) },
        // \u52a9\u624b\u65ad\u5f00\u3001\u88ab\u632a\u8d70\u53ea\u5728\u8fd9\u4e00\u6b65\u7528\u7684\u662f\u624b\u673a\u65f6\u624d\u67e5
        gate = { w ->
            if (phoneScreen.acquired && dispatcher?.surface != WEB) phone?.screen?.let { phoneRuntime.awaitUserPick(it, taskGate, w) }
            // \u7b49\u5173\u5361\u671f\u95f4\u53d1\u751f\u8fc7\u9501\u5c4f\u5468\u671f:\u6309\u65e7\u5c4f\u5e55\u51c6\u5907\u597d\u7684\u52a8\u4f5c\u4f5c\u5e9f,\u6267\u884c\u5165\u53e3\u6362\u6210\u8bf4\u660e\u7ed3\u679c\u5582\u56de\u6a21\u578b
            if (taskGate.pass({ phoneScreen.acquired && dispatcher?.surface != WEB }, w))
                throw com.orbit.assistant.core.safety.gate.ScreenRecoveryRequired()
        }, knowledge = knowledge, screenMaps = memoryRuntime.screenMaps(), sink = sink, trace = trace, installedApps = { apps },
        // \u9009\u6e20\u9053\u7528\u7684\u4e8b\u5b9e:\u88c5\u4e86\u54ea\u4e9b App\u3001\u5728 Orbit \u91cc\u767b\u5f55\u8fc7\u54ea\u4e9b\u7f51\u7ad9\u3001\u6709\u6ca1\u6709\u5185\u7f6e\u6d4f\u89c8\u5668
        channelFacts = {
            val registry = WebSites.registry(service)
            ChannelFacts(
                installed = apps.map { it.first }.toSet(),
                loggedInSites = withContext(Dispatchers.IO) { registry.list().filter { it.loggedInByUser }.map { it.host }.toSet() },
                webAvailable = web != null,
                challengedSites = withContext(Dispatchers.IO) { registry.challengedSites() },
            )
        },
        maxSteps = env.evalHooks.maxSteps ?: runSpec.stepBudget ?: AgentLoop.UNLIMITED_STEPS,
        reviewFinalAnswer = false,
        inputTimeoutMs = TaskService.INPUT_TIMEOUT_MS,
        // \u8be2\u95ee / \u81ea\u4e3b:\u8be2\u95ee\u65f6\u53ea\u6709\u82b1\u94b1\u7684\u4e00\u6b65\u5148\u95ee(\u6709\u786e\u8ba4\u5173\u5361\u548c request_confirmation);\u81ea\u4e3b\u65f6\u8fde\u4ed8\u6b3e\u4e5f\u4e0d\u95ee\u3002
        // \u5f00\u5de5\u65f6\u8be2\u95ee\u3001\u4e2d\u9014\u6362\u6210\u81ea\u4e3b\u7684,\u4e0b\u4e00\u6b65\u8d77\u4e0d\u518d\u95ee;\u5f00\u5de5\u65f6\u81ea\u4e3b\u7684,\u6362\u6210\u8be2\u95ee\u7559\u7ed9\u4e0b\u4e00\u4e2a\u4efb\u52a1
        confirmations = runApproval.gate(),
        approvals = runApproval,
        autonomous = runApproval.startedAutonomous,
        observed = observed,
        deskNote = brief,
        confirmTimeoutMs = TaskService.CONFIRM_TIMEOUT_MS,
        selfPackage = service.packageName,
        flags = speed,
        historyTurns = if (tokenSaver) 2 else 5,
        historyTokens = if (tokenSaver) 1_200 else 2_500,
        // \u53ea\u5728 lightSteps \u6253\u5f00\u3001\u8f7b\u91cf\u6a21\u578b\u80fd\u8c03\u5de5\u5177\u4e14\u4e0e\u4e3b\u6a21\u578b\u4e0d\u662f\u540c\u4e00\u4efd\u914d\u7f6e\u65f6\u751f\u6548
        modelFallbacks = chainModels, modelChainProviderIds = chainProviderIds,
        router = routedLight?.let { ModelRouter(model, it, fallbacks = lightFallbacks) },
        intentJudge = if (provenance.origin == RunOrigin.Ui) light ?: model else null,
        intentDecision = if (provenance.origin == RunOrigin.Ui) decision else null,
        // \u9009\u8def\u7ebf\u662f\u8f85\u52a9\u5224\u65ad:\u7528\u8f7b\u91cf\u6a21\u578b,\u6ca1\u914d\u7528\u4e3b\u6a21\u578b
        routes = if (speed.replay) RouteMatcher(light ?: model, routeStore, knowledge, decision) { detail ->
            sink.event(RunEvent.State(System.currentTimeMillis(), "jev_route", detail))
        } else null,
        skills = catalog,
        memory = memory,
        interaction = service.interaction(conversationId, channelPeer),
        profileSnapshot = profileSnapshot,
        streamReplies = true,
        stages = chipStages.takeIf { Build.VERSION.SDK_INT >= 36 && provenance.origin == RunOrigin.Ui },
        userScreens = userScreens,
        // \u540c\u4e00\u7f51\u7ad9\u3001App \u91cc\u8fde\u7740\u8054\u7cfb\u522b\u4eba\u3001\u63d0\u4ea4:\u4e24\u6b21\u4e4b\u95f4\u9694\u4e00\u6bb5\u968f\u673a\u7684\u65f6\u95f4
        outwardPacing = OutwardPacing.human(),
        personaLabel = personaLabel,
    )
    loop = agent
    liveFeed = agent.events.subscribe(liveEvents)
    mcpExternalId?.let { mcpEvents = (service.application as OrbitApp).remoteTasks.attach(it, agent.events) }
    kit = LearnKit(switches, memory, utterances, tools, agent, catalog, knowledge, model, light, runStore, agent.flags.replay, priorTurns)
    return agent
}

internal suspend fun TaskRun.assembleTakeover(a: RunAssembly, agent: AgentLoop, ph: RunPhone, t: RunTools) {
    var webStack by a::webStack
    val side = a.side
    val tools = t.tools
    suspend fun <T> io(fallback: T, call: () -> T): T =
        withContext(Dispatchers.IO) { runCatching(call).getOrDefault(fallback) }
    // \u63a5\u7ba1\u671f\u95f4\u624d\u8ba2\u9605\u4e3b\u5c4f\u7684\u65e0\u969c\u788d\u4e8b\u4ef6:\u5e73\u65f6\u6ca1\u4eba\u8ba2\u9605,\u670d\u52a1\u4e0d\u590d\u5236\u4e8b\u4ef6
    var counter: HandoverActivityCounter? = null
    var counting: Job? = null
    val handover = Takeover(object : TakeoverPort {
        override suspend fun agentTopTask() = phone?.let { p -> p.display.current?.let { d -> io(-1) { p.shell.topTaskId(d.displayId) } } } ?: -1
        override suspend fun targetTask() = phone?.screen?.target?.value?.taskId ?: -1
        override fun targetPackage() = phone?.screen?.target?.value?.packageName
        override suspend fun packageOf(taskId: Int) = phone?.let { p -> io(null) { p.shell.packageOfTask(taskId) } }
        override suspend fun displayOf(taskId: Int) = phone?.let { p -> io(-1) { p.shell.displayOfTask(taskId) } } ?: -1
        override suspend fun moveToMain(taskId: Int) = moveTask(taskId, Display.DEFAULT_DISPLAY)
        override suspend fun moveBack(taskId: Int) = moveBackToAgent(taskId)
        override suspend fun restoreTarget() = moveBackTarget(ph, fromMainOnly = true)
        override fun setSound(packageName: String, on: Boolean) {
            val p = phone ?: return
            // \u4ea4\u51fa\u53bb\u7684\u82e5\u662f\u76ee\u6807 App,\u6309\u76ee\u6807\u6240\u5c5e\u7684\u90a3\u4efd\u7b97;\u522b\u7684\u6309\u672c\u6765\u90a3\u4efd
            val user = p.screen.target.value?.takeIf { it.packageName == packageName }?.let { phoneRuntime.copyUser(it.userId) }
            if (on) {
                if (!p.audio.release(packageName, user)) Log.w(TAG, "could not restore sound of $packageName for takeover")
            } else {
                p.audio.opened(packageName, user)
            }
        }
        override fun unmute(packageName: String) {
            val p = phone ?: return
            val user = p.screen.target.value?.takeIf { it.packageName == packageName }?.let { phoneRuntime.copyUser(it.userId) }
            if (!p.audio.unmute(packageName, user)) Log.w(TAG, "could not restore sound of $packageName from pip takeover")
        }
        override fun muteAgain(packageName: String) {
            val p = phone ?: return
            val user = p.screen.target.value?.takeIf { it.packageName == packageName }?.let { phoneRuntime.copyUser(it.userId) }
            if (!p.audio.muteAgain(packageName, user)) Log.w(TAG, "could not mute again $packageName from pip takeover")
        }
        override fun watchInput(packageName: String) {
            counting?.cancel()
            val c = HandoverActivityCounter(packageName).also { counter = it }
            // \u7acb\u5373\u8ba2\u9605:\u63a5\u7740\u53d1\u751f\u7684\u7b2c\u4e00\u4e0b\u64cd\u4f5c\u4e0d\u80fd\u6f0f
            val a11y = phone?.a11y ?: return
            counting = side.launch(start = CoroutineStart.UNDISPATCHED) {
                a11y.eventsFor(Display.DEFAULT_DISPLAY).collect { e ->
                    c.onEvent(Display.DEFAULT_DISPLAY, e.packageName, e.eventType, e.className, e.eventTime, e.windowId to e.source?.hashCode())
                }
            }
        }
        override suspend fun handoverActivity(): HandoverActivity? {
            val c = counter ?: return null
            val pm = service.packageManager
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString() }.getOrNull()
            return HandoverActivity(c.inputCount, stoppedAt(phone?.a11y?.let { phoneRuntime.mainWindowTitle(it, c.packageName) }, label, c.lastActivity))
        }
        override fun stopWatching() {
            counting?.cancel()
            counting = null
            counter = null
        }
        override suspend fun resume(result: HandBack) { inbox.send(RunInput.HandBack(result)) }
        override fun cancel() { inbox.cancel() }

        // \u7f51\u9875\u754c\u9762:\u628a\u5f53\u524d\u6807\u7b7e(\u540c\u4e00\u4e2a\u9875\u9762)\u62ff\u5230\u4e3b\u5c4f\u7684\u63a5\u7ba1\u754c\u9762;\u624b\u673a\u754c\u9762\u8fd4\u56de null,\u8d70\u632a\u4efb\u52a1
        override suspend fun showWeb(reason: String, key: Int): Boolean? {
            // \u6ca1\u6253\u5f00\u8fc7\u7f51\u9875\u5c31\u4e0d\u4f1a\u5728\u7f51\u9875\u754c\u9762\u4e0a
            val w = webStack ?: return null
            if (tools.surface != WEB) return null
            val message = takeoverMessage(runState._state.value)
            return withContext(Dispatchers.Main) {
                w.showForTakeover(reason, message, key, WebHandover.taskActions(service, key, this@assembleTakeover.key)) { takeover?.waitKey }
            }
        }

        override fun webBusy() = WebHandover.loginOpen

        override suspend fun returnWeb(loggedIn: Boolean): HandoverActivity? =
            webStack?.let { w -> withContext(Dispatchers.Main) { w.returnFromTakeover(loggedIn) } }
    }, side, queue = service.takeoverQueue, remind = { service.refreshNotifications(this@assembleTakeover) })
    takeover = handover
    handoverRef = handover

    side.launch {
        agent.state.collect {
            if (it == TaskState.Idle) return@collect
            if (it is TaskState.Running && it.preview != null && (gate?.movedAwayPending == true || gate?.userOnPagePending == true || manualControl.state.value != com.orbit.assistant.core.run.ManualControl.State.Automatic)) return@collect
            val previous = runState._state.value as? TaskState.Running
            if (it is TaskState.Running && previous != null && previous.preview != it.preview &&
                previous.copy(preview = it.preview) == it) {
                // \u6587\u5b57\u589e\u91cf\u53ea\u5237\u65b0\u804a\u5929\uff1b\u901a\u77e5\u3001\u63a5\u7ba1\u548c\u8bbe\u5907\u5524\u9192\u4e0d\u9700\u8981\u6bcf\u4e2a token \u90fd\u91cd\u8dd1\u3002
                synchronized(runState.publishLock) { if (!runState.ended) runState.setState(it) }
                return@collect
            }
            handover.onState(it)
            publish(it)
            env.evalHooks.answerFor(it)?.let { answer -> agent.answerInput(answer) }
            env.evalHooks.decisionFor(it)?.let { approved -> agent.answerConfirmation(approved) }
        }
    }
    // \u522b\u7684\u4efb\u52a1\u7684\u63a5\u7ba1\u8fdb\u51fa\u961f\u65f6,\u672c\u4efb\u52a1\u7684\u63a5\u7ba1\u901a\u77e5\u8981\u8ddf\u7740\u6362(\u6392\u5230\u6700\u524d\u3001\u6216\u540e\u9762\u591a\u4e86\u4e00\u4e2a)
    if (parallel) side.launch { service.takeoverQueue.changes.collect { service.refreshNotifications(this@assembleTakeover) } }
    side.launch {
        combine(handover.stage, handover.problem) { stage, _ -> stage }.collect {
            runState._takeoverStage.value = it
            service.refreshNotifications(this@assembleTakeover)
        }
    }
}
