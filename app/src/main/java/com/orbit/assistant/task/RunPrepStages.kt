package com.orbit.assistant.task

import com.orbit.assistant.cap.sandbox.SandboxDirs
import android.util.Log
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.core.agent.SystemPrompt
import com.orbit.assistant.core.prompt.PersonaPrompt
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.learn.memory.UserUtterances
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.settings.FeatureFlags
import kotlinx.coroutines.CancellationException
import androidx.webkit.WebViewCompat
import com.orbit.assistant.cap.web.LazyWebPort
import com.orbit.assistant.cap.web.WebStack
import com.orbit.assistant.cap.web.KeptOrigin
import com.orbit.assistant.cap.web.WebTab
import com.orbit.assistant.browser.PageLoans
import com.orbit.assistant.browser.UserBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.orbit.assistant.core.assembly.legacyNames
import com.orbit.assistant.core.cap.web.WEB
import com.orbit.assistant.task.TaskRun.Companion.WEB_FRAME_MS
import com.orbit.assistant.task.TaskRun.Companion.TAG

// \u8fd0\u884c\u88c5\u914d:\u6a21\u578b\u3001\u8fd0\u884c\u8bb0\u5f55\u3001\u8bb0\u5fc6\u4e0e\u77e5\u8bc6\u3001\u7f51\u9875\u3001\u63d0\u793a\u8bcd
internal suspend fun TaskRun.assembleModels(snapshot: TaskModelSnapshot): RunModels? {
    val model = snapshot.main ?: return null
    // \u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee\u7684:\u90a3\u4e00\u9875\u501f\u7ed9\u8fd9\u4e2a\u4efb\u52a1\u5f53\u5f53\u524d\u7f51\u9875\u6807\u7b7e(\u89c1 PageLoans);\u5f00\u8dd1\u65f6\u9875\u9762\u8fd8\u5f00\u7740\u624d\u501f\u5f97\u5230
    val pageLoan = if (provenance.origin == RunOrigin.Ui) withContext(Dispatchers.Main) { UserBrowser.existing()?.claim(conversationId, key) } else null
    val light = snapshot.light
    val decision = env.decisionModel(service)
    // \u540c\u4e00\u6a21\u578b\u5206\u6210\u4e24\u4e2a\u5b9e\u4f8b\u5e76\u4e0d\u4f1a\u66f4\u4fbf\u5b9c\u6216\u66f4\u5feb;\u7981\u6b62\u5b83\u7ed9\u6279\u91cf/\u6536\u5c3e\u5de5\u5177\u53cd\u800c\u53ea\u4f1a\u589e\u52a0\u6539\u6d3e\u548c\u9010\u6b65\u64cd\u4f5c\u3002
    // \u8fd9\u53ea\u8df3\u8fc7\u9010\u6b65\u5206\u5de5,\u8f7b\u91cf\u89d2\u8272\u4ecd\u53ef\u7528\u4e8e\u610f\u56fe\u5224\u65ad\u3001\u6807\u9898\u548c\u6536\u5c3e\u7b49\u8f85\u52a9\u8c03\u7528\u3002
    val routedLight = light?.takeIf { snapshot.routeLightSeparately }
    val vision = snapshot.vision
    val visionFallbacks = snapshot.visionFallbacks
    val lightFallbacks = snapshot.lightFallbacks

    val (knowledge, skills) = withContext(Dispatchers.IO) {
        // \u7528\u6237\u5bf9\u67d0\u4e2a App/\u7ad9\u70b9\u7684\u8865\u5145\u653e\u5728\u79c1\u6709\u76ee\u5f55 personal/apps\u3001personal/sites \u4e0b
        val userNotes = KnowledgeStore.loadNotes(File(service.filesDir, "personal"))
        // \u81ea\u5b66\u7684 App \u77e5\u8bc6\u91cc\u6539\u540d\u524d\u5199\u4e0b\u7684\u5de5\u5177\u540d\u6362\u6210\u73b0\u5728\u7684
        val learnedNotes = legacyNames().let { legacy -> memoryRuntime.appKnowledge().notes().mapValues { it.value.copy(text = legacy.rewrite(it.value.text)) } }
        KnowledgeStore(KnowledgeStore.loadBundled(), userNotes, learnedNotes) to GuideCatalog.loadBundled()
    }
    return RunModels(model, pageLoan, light, decision, routedLight, vision, visionFallbacks, lightFallbacks,
        snapshot.mainFallbacks, snapshot.mainProviderIds, knowledge, skills)
}

internal suspend fun TaskRun.assembleRecord(a: RunAssembly): RunRecord {
    var record by a::record
    var runStore by a::runStore
    val resources = a.resources
    val traces = a.traces
    val traceTicket = a.traceTicket
    // \u8bb0\u5f55\u5f00\u4e0d\u8d77\u6765\u5c31\u4e0d\u8bb0,\u4efb\u52a1\u7167\u8dd1
    val sink: RunSink = withContext(Dispatchers.IO) {
        runCatching {
            val runs = RunStore(service).also { runStore = it }
            runs.open(goal).also { opened ->
                record = opened
                runState._runId.value = opened.runId
                service.rememberRecord(this@assembleRecord, opened.runId)
                mcpExternalId?.let { ext ->
                    (service.application as? com.orbit.assistant.OrbitApp)?.remoteTasks?.rememberRun(ext, opened.runId)
                }
            }
        }.onFailure { Log.w(TAG, "run record unavailable, running without it", it) }.getOrNull()
    } ?: RunSink.NONE
    val trace = record?.takeIf { traceTicket != null }?.let { run ->
        resources.acquire(Dispatchers.IO, traces.store::finish) { traces.start(traceTicket, run.runId) }
    }
    return RunRecord(sink, trace)
}

internal suspend fun TaskRun.assembleMemory(m: RunModels, ph: RunPhone): RunMemory {
    val skills = m.skills
    val phoneScreen = ph.phoneScreen
    // \u88c5\u4e86\u54ea\u4e9b App:\u6bcf\u4e2a\u4efb\u52a1\u8bfb\u4e00\u6b21,\u8bfb\u4e0d\u5230\u5c31\u5f53\u6ca1\u6709;\u53c2\u8003\u8d44\u6599\u7528
    val apps = try { phoneScreen.listApps() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
    val speed = FeatureFlags.get(service).speedFlags()
    // \u8bb0\u5fc6\u4e0e\u4e2a\u4eba\u6280\u80fd:\u8fdb\u7a0b\u5185\u540c\u4e00\u4efd;\u603b\u5f00\u5173\u5173\u7740\u5c31\u4e0d\u7ed9\u8bb0\u5fc6(\u4e0d\u68c0\u7d22\u3001\u4e0d\u6ce8\u5165\u3001\u4e0d\u63d0\u53d6\u3001\u6ca1\u6709\u8bb0\u5fc6\u5de5\u5177)
    val switches = memoryRuntime.settings().switches.value.let { sw ->
        sw.copy(learnSkills = env.evalHooks.learnSkills ?: sw.learnSkills, autoRemember = env.evalHooks.rememberMemory ?: sw.autoRemember)
    }
    val memory = if (switches.useMemory) withContext(Dispatchers.IO) { memoryRuntime.store() } else null
    val taskMemory = if (switches.taskMemoryEnabled) withContext(Dispatchers.IO) { memoryRuntime.taskMemory() } else null
    val profileSnapshot = if (switches.useMemory) withContext(Dispatchers.IO) {
        runCatching { memoryRuntime.profile().snapshot() }.onFailure { Log.w(TAG, "profile unavailable", it) }.getOrDefault(emptyList())
    } else emptyList()
    // \u7528\u6237\u672c\u6b21\u8bf4\u7684\u8bdd:\u8bb0\u5fc6\u7684\u5f15\u6587\u3001\u6309\u7528\u6237\u8981\u6c42\u5199\u4e0b\u6280\u80fd\u7684\u5f15\u6587\u90fd\u636e\u6b64\u6838\u5bf9(\u53ea\u5728\u5185\u5b58\u91cc,\u4efb\u52a1\u5f00\u59cb\u6e05\u7a7a)
    val utterances = UserUtterances()
    // \u6539\u540d\u524d\u6c89\u6dc0\u7684\u4e2a\u4eba\u6280\u80fd:\u91cc\u9762\u7684\u65e7\u5de5\u5177\u540d\u8f7d\u5165\u65f6\u6362\u6210\u73b0\u5728\u7684
    // \u63d2\u4ef6\u6280\u80fd\u53d6\u4efb\u52a1\u5f00\u59cb\u65f6\u7684\u5feb\u7167:\u4efb\u52a1\u4e2d\u9014\u542f\u505c\u63d2\u4ef6,\u4e0b\u4e00\u6b21\u4efb\u52a1\u624d\u751f\u6548
    val catalog = GuideCatalog.withPersonal(
        skills, memoryRuntime.skills(), legacyNames()::rewrite,
        plugins = (service.application as OrbitApp).plugins.skillsSnapshot(),
    )
    return RunMemory(apps, speed, switches, memory, taskMemory, profileSnapshot, utterances, catalog)
}

internal suspend fun TaskRun.assembleWeb(a: RunAssembly, ph: RunPhone): LazyWebPort? {
    var webStack by a::webStack
    var dispatcher by a::dispatcher
    val resources = a.resources
    val side = a.side
    val metrics = ph.metrics
    // \u5185\u7f6e\u6d4f\u89c8\u5668:\u6bcf\u4e2a\u4efb\u52a1\u81ea\u5df1\u7684\u540e\u53f0\u7f51\u9875\u663e\u793a\u3001\u6807\u7b7e\u6c60\u548c\u811a\u672c\u5f15\u64ce,\u7b2c\u4e00\u6b21\u6253\u5f00\u7f51\u5740\u65f6\u624d\u5efa(\u53ea\u7528\u624b\u673a\u7684\u4efb\u52a1\u4e0d\u5efa);
    // \u7cfb\u7edf\u91cc\u6ca1\u6709 WebView \u65f6\u4e0d\u63d0\u4f9b\u7f51\u9875\u5de5\u5177
    val webInstalled = runCatching { WebViewCompat.getCurrentWebViewPackage(service) != null }.getOrDefault(false)
    val web = if (!webInstalled) null else LazyWebPort {
        val stack = resources.acquire(Dispatchers.Main, WebStack::close) { WebStack.create(
                service, key, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
                // \u4e0b\u8f7d\u3001\u4e0a\u4f20\u8d70\u5f53\u524d\u4efb\u52a1\u89e3\u6790\u51fa\u7684\u5de5\u4f5c\u533a:\u53ea\u662f App \u79c1\u6709\u76ee\u5f55\u91cc\u7684\u6587\u4ef6\u5939,\u4e0d\u8981\u6c42\u6c99\u7bb1\u5df2\u88c5\u597d
                workspace = SandboxDirs(service).let { d -> WebStack.Workspace(d.workspace(workspaceKey), d.gate, d.tree) },
            ) }
        webStack = stack
        // \u6a21\u578b\u7528 web_keep_open \u6807\u8fc7\u7684\u90a3\u4e00\u9875,\u4efb\u52a1\u7ed3\u675f\u65f6\u7559\u5728\u540e\u53f0,\u8bb0\u5728\u8fd9\u4e00\u8f6e\u540d\u4e0b(\u5bf9\u8bdd\u91cc\u90a3\u4e00\u8f6e\u4e0b\u9762\u663e\u793a\u3001\u5173\u4e86\u8865\u4e00\u53e5)
        stack.keepOrigin = { KeptOrigin(conversationId, runState._runId.value, goal) }
        side.launch {
            // \u7f51\u9875\u754c\u9762\u65f6\u753b\u4e2d\u753b\u663e\u793a\u7f51\u9875\u663e\u793a\u7684\u753b\u9762;\u6362\u754c\u9762\u65f6\u5148\u6e05\u6389\u4e0a\u4e00\u8fb9\u7684\u753b\u9762;\u600e\u4e48\u663e\u793a\u89c1 WebPreview
            var last: String? = null
            while (true) {
                delay(WEB_FRAME_MS)
                val surface = dispatcher?.surface
                if (surface == WEB) runState._phoneFrames.value = null
                if (surface != last) {
                    runState._frames.value = null
                    last = surface
                }
                // \u5f53\u524d\u6807\u7b7e\u662f\u501f\u6765\u7684\u90a3\u4e00\u9875\u65f6\u5b83\u5c31\u5728\u7528\u6237\u773c\u524d,\u548c\u63a5\u7ba1\u4e2d\u4e00\u6837\u4e0d\u653e\u753b\u9762
                val show = WebPreview.of(onWeb = surface == WEB, hasTab = stack.hasVisibleTab, handedOver = stack.handedOver || stack.onBorrowedTab)
                when (show) {
                    WebPreview.Frames -> withContext(Dispatchers.IO) { stack.host.latestFrame() }?.let { runState._frames.value = it }
                    WebPreview.Hidden, WebPreview.NoPage -> runState._frames.value = null
                    WebPreview.Off -> Unit
                }
                runState._webOpen.value = show.open
            }
        }
        stack.screen
    }
    return web
}

internal suspend fun TaskRun.lendPage(a: RunAssembly, m: RunModels, ph: RunPhone, web: LazyWebPort?) {
    var webStack by a::webStack
    var dispatcher by a::dispatcher
    val pageLoan = m.pageLoan
    val phoneScreen = ph.phoneScreen
    // \u501f\u6765\u7684\u9875\u9762:\u5f00\u5c40\u5c31\u5efa\u597d\u7f51\u9875\u8fd9\u4e00\u5957,\u628a\u5b83\u5f53\u5f53\u524d\u6807\u7b7e\u501f\u8fdb\u53bb;\u7528\u6237\u6478\u4e86\u5b83\u5c31\u6682\u505c(\u6b64\u523b\u6b63\u5728\u624b\u673a\u5c4f\u4e0a\u64cd\u4f5c\u65f6\u4e0d\u7b97)
    if (pageLoan != null && web != null && web.prepare()) webStack?.let { stack ->
        withContext(Dispatchers.Main) {
            stack.borrowedTouches = { pageLoan.touches }
            UserBrowser.existing()?.loans?.bind(pageLoan, object : PageLoans.Borrower<WebTab> {
                override fun take(tab: WebTab) = stack.borrow(tab)
                override fun giveBack(tab: WebTab) = stack.giveBack(tab)
                override fun swap(prev: WebTab, next: WebTab) = stack.swapBorrowed(prev, next)
                override fun adopt(tab: WebTab) = stack.adopt(tab)
                override fun touched() {
                    if (stack.onBorrowedTab && !(phoneScreen.acquired && dispatcher?.surface != WEB)) phoneRuntime.userOnPage()
                }
            })
        }
    }
}

internal suspend fun TaskRun.assemblePrompt(a: RunAssembly, priorTurns: List<Turn>): RunPrompt {
    val tokenBudget = a.tokenBudget
    // \u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7528\u6237\u53d1\u6765\u7684\u5c4f\u5e55(\u8ddf\u7740\u5bf9\u8bdd\u5b58\u5728\u5de5\u4f5c\u533a\u91cc)
    val userScreens = (service.application as OrbitApp).userScreens.source(conversationId)
    // \u4eba\u683c\u662f\u8bbe\u7f6e\u91cc\u9009\u7684\u5728\u7528\u7684\u90a3\u4e00\u5957,\u5bf9\u6240\u6709\u5bf9\u8bdd\u4e00\u6837;\u6761\u4ef6\u68c0\u67e5\u662f\u5185\u90e8\u53ea\u8bfb JSON \u68c0\u67e5,\u4e0d\u7ee7\u627f\u4eba\u683c\u3002
    // \u8bc4\u6d4b\u6362\u6389\u6a21\u578b\u6765\u6e90\u65f6\u4e5f\u4e0d\u5e26(\u548c\u5907\u63f4\u94fe\u4e00\u6837):\u8fd9\u53f0\u8bbe\u5907\u4e0a\u9009\u4e86\u4ec0\u4e48\u4eba\u683c\u4e0d\u8be5\u6539\u53d8\u8bc4\u6d4b\u7ed3\u679c\u3002
    // \u5bf9\u8bdd\u65c1\u6587\u4ef6\u91cc\u4ee5\u524d\u5b58\u7684\u7ed1\u5b9a\u4e0d\u518d\u8bfb\u3002
    val persona = if (conditionCheck || !FeatureFlags.get(service).persona() ||
        env.modelFactory !== TaskEnvironment.defaultModelFactory) null
    else (service.application as OrbitApp).personas.active()
    // \u79f0\u547c\u662f\u52a9\u7406\u7684\u81ea\u79f0(\u9ed8\u8ba4 Orbit):\u8eab\u4efd\u53e5\u548c\u4eba\u683c\u5c42\u7684\u56fa\u5b9a\u5934\u90fd\u7528\u5b83\u3002
    val assistant = PersonaPrompt.nickname(persona?.nickname)
    // \u4eba\u683c\u62fc\u5728\u8eab\u4efd\u3001\u51c6\u5219\u3001\u901a\u7528\u89c4\u5219\u4e4b\u540e;\u5b50\u4efb\u52a1\u548c\u4e3b\u4efb\u52a1\u7528\u540c\u4e00\u4efd\u3002
    // \u9009\u9879\u5168\u9ed8\u8ba4\u3001\u6b63\u6587\u4e5f\u4e3a\u7a7a\u65f6\u6ca1\u6709\u53ef\u62fc\u7684\u5c42\u3002
    val personaLayer = persona?.let { PersonaPrompt.layer(it.name, it.prompt, it.style, assistant) }
    val appLang = AppLanguage.current(service)
    val promptWithPersona = SystemPrompt.withPersona(SystemPrompt.identity(assistant), personaLayer)
    val basePrompt = SystemPrompt.withLanguage(promptWithPersona, appLang.tag)
    // \u8fd9\u4e00\u8f6e\u7528\u4e86\u4eba\u683c:\u62fc\u51fa\u4e86\u4eba\u683c\u5c42,\u6216\u8005\u53ea\u6539\u4e86\u79f0\u547c;\u4e24\u6837\u90fd\u6ca1\u6709\u5c31\u4e0d\u8bb0
    val personaLabel = if (persona != null && (personaLayer != null || assistant != PersonaPrompt.DEFAULT_NICKNAME)) {
        Redactor.text("${persona.name} · v${persona.revision}")
    } else null
    val stepLimit = if (conditionCheck) null else FeatureFlags.get(service).taskStepLimit()
    val runSpec = RunSpec(RunId(key), goal, conversationId,
        priorTurns,
        provenance, if (conditionCheck) setOf("web", "sandbox") else null, readOnly = conditionCheck,
        stepBudget = stepLimit, tokenBudget = tokenBudget)
    return RunPrompt(userScreens, basePrompt, personaLabel, runSpec)
}
