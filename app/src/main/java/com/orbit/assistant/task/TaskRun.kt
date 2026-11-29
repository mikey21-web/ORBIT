package com.orbit.assistant.task

import android.graphics.Bitmap
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.browser.UserBrowser
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.cap.phone.display.PhoneViewport
import com.orbit.assistant.cap.phone.display.PipInput
import com.orbit.assistant.cap.phone.display.phoneViewport
import com.orbit.assistant.cap.sandbox.AndroidSandbox
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.chat.WorkspaceResolver
import com.orbit.assistant.core.action.ConfirmChoice
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.JudgedOutcome
import com.orbit.assistant.core.agent.LearnGate
import com.orbit.assistant.core.agent.NoticeTurn
import com.orbit.assistant.core.agent.OutcomeJudge
import com.orbit.assistant.core.agent.RunOutcome
import com.orbit.assistant.core.agent.StopSummary
import com.orbit.assistant.core.agent.TaskStages
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.run.ChildAgentRunner
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.ResourceScope
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.RunInbox
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.model.usage.DeepSeekPriceCache
import com.orbit.assistant.core.model.usage.RunUsageTally
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.record.RunHandle
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.knowledge.FileRouteStore
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RunApproval
import com.orbit.assistant.settings.imageModel
import com.orbit.assistant.settings.ttsModel
import com.orbit.assistant.settings.videoModel
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.voice.model.settingsProtocol
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u6d6e\u5c42\u6062\u590d\u58f0\u97f3\u7684\u8def\u7531:\u53ea\u6709\u771f\u6b63\u628a App \u4ea4\u5230\u7528\u6237\u624b\u4e0a\u7684\u63a5\u7ba1\u624d\u5904\u7406;\u63a5\u7ba1\u5bf9\u8c61\u4ece\u4efb\u52a1\u5f00\u8dd1\u8d77\u5c31\u4e00\u76f4\u5b58\u5728,
 * \u4e0d\u80fd\u4ec5\u51ed\u975e\u7a7a\u63d0\u524d\u8fd4\u56de\u3002\u7b49\u5f85\u63a5\u7ba1\u3001\u7f51\u9875\u63a5\u7ba1\u6216\u6ca1\u6709\u63a5\u7ba1\u76ee\u6807\u65f6\u90fd\u843d\u5230\u666e\u901a\u624b\u673a\u97f3\u9891\u8def\u5f84\u3002
 */
internal fun restorePipSound(takeover: Takeover?, restorePhone: () -> Unit) {
    if (takeover?.unmute() != true) restorePhone()
}

/** \u6d6e\u5c42\u518d\u9759\u4e0a\u7684\u8def\u7531,\u6761\u4ef6\u4e0e [restorePipSound] \u76f8\u540c\u3002 */
internal fun mutePipSound(takeover: Takeover?, mutePhone: () -> Unit) {
    if (takeover?.muteBack() != true) mutePhone()
}

/** Resolve file-transcription exposure when phone tools are assembled; a stale voice selection only removes this tool. */
internal fun taskTranscribePort(
    origin: RunOrigin,
    stt: com.orbit.assistant.voice.model.SttSelectionController,
    legacyPort: () -> com.orbit.assistant.core.cap.transcribe.TranscribePort?,
    migratedPort: () -> com.orbit.assistant.core.cap.transcribe.TranscribePort,
): com.orbit.assistant.core.cap.transcribe.TranscribePort? {
    if (origin != RunOrigin.Ui) return null
    if (!stt.migrated) return legacyPort()
    return try {
        if (stt.batchModel() == null) null else migratedPort()
    } catch (_: com.orbit.assistant.voice.model.VoiceModelError) {
        null
    }
}

private val deepSeekPrices by lazy { DeepSeekPriceCache(ProviderStore.modelHttp) }

/**
 * \u4e00\u4e2a\u4efb\u52a1\u7684\u5168\u90e8\u72b6\u6001:\u865a\u62df\u5c4f\u3001\u5faa\u73af\u3001\u5173\u5361\u3001\u63a5\u7ba1\u3001\u9759\u97f3\u3001\u76d1\u89c6\u3002[TaskService] \u53ea\u7ba1\u670d\u52a1\u751f\u547d\u5468\u671f\u3001\u610f\u56fe\u5206\u53d1\u4e0e\u901a\u77e5\u3002
 * \u672c\u4efb\u52a1\u81ea\u5df1\u7684\u6d41\u53ea\u5728\u5b83\u662f\u300c\u663e\u793a\u4e2d\u300d\u7684\u4efb\u52a1([service.taskState.shownRun])\u65f6\u540c\u6b65\u5199\u5230\u670d\u52a1\u5bf9\u5916\u7684\u6d41;
 * \u522b\u7684\u4efb\u52a1(\u5e76\u884c\u65f6)\u3001\u6216\u88ab\u65b0\u4efb\u52a1\u6362\u4e0b\u53bb\u7684\u65e7\u4efb\u52a1\u7684\u5199\u5165\u53ea\u843d\u5728\u81ea\u5df1\u8fd9\u4efd,\u4e0d\u4f1a\u76d6\u6389\u663e\u793a\u4e2d\u7684\u90a3\u4e2a\u3002
 * [scope] \u662f\u670d\u52a1\u7684\u4f5c\u7528\u57df:\u65c1\u8def\u534f\u7a0b\u6302\u5728\u5b83\u4e0b\u9762,\u4e0d\u968f\u4efb\u52a1\u534f\u7a0b\u4e00\u8d77\u53d6\u6d88,\u7531 [execute] \u6536\u5c3e\u65f6\u53d6\u6d88\u3002
 * [slot] \u51b3\u5b9a\u5b83\u7684\u901a\u77e5\u7f16\u53f7\u4e0e\u6309\u94ae\u8bf7\u6c42\u7801;[parallel] \u4e3a true \u65f6(\u5f00\u5173 parallelTasks)\u6253\u5f00 App \u524d\u67e5\u522b\u7684\u4efb\u52a1\u662f\u5426\u5728\u7528\u3002
 */
class TaskRun(
    val conversationId: String,
    val goal: String,
    internal val service: TaskService,
    private val scope: CoroutineScope,
    val slot: Int = 0,
    val parallel: Boolean = false,
) : ScreenControl {
    override val manualControl = com.orbit.assistant.core.run.ManualControl()
    internal data class ManualTarget(val port: com.orbit.assistant.core.screen.uistate.ScreenPort, val identity: String, val width: Int, val height: Int, val inputWidth: Int, val inputHeight: Int)
    private var manualTarget: ManualTarget? = null
    internal var manualTargetNow: (suspend () -> ManualTarget?)? = null

    /** \u53ea\u7ed9\u5f53\u524d\u8fd0\u884c\u7684\u5b9e\u9645\u753b\u9762\u63a5\u7ba1\uff0c\u5df2\u6709\u4e3b\u5c4f\u63a5\u7ba1\u6216\u65e0\u753b\u9762\u65f6\u4e0d\u5f00\u653e\u8f93\u5165\u3002 */
    override suspend fun beginScreenControl(): Boolean {
        if (stopPressed || job?.isActive != true || !manualControl.begin()) return false
        return try {
            val target = manualTargetNow?.invoke()
            if (target == null) { manualControl.end(); false }
            else { manualTarget = target; loop?.state?.value?.let(::publish); true }
        } catch (e: CancellationException) { withContext(NonCancellable) { manualControl.end() }; throw e }
        catch (_: Exception) { manualControl.end(); false }
    }

    private suspend fun endScreenControl() {
        manualTarget = null
        manualControl.end()
        loop?.state?.value?.let(::publish)
    }

    override suspend fun continueAfterScreenControl() {
        val waitingTakeover = takeover?.stage?.value == Takeover.Stage.Waiting
        endScreenControl()
        if (waitingTakeover) takeover?.handBack()
    }

    private suspend fun manualInput(width: Int, height: Int, act: suspend (ManualTarget) -> com.orbit.assistant.core.screen.uistate.ActionResult): Boolean {
        val version = manualControl.version
        return manualControl.userInput {
            if (manualControl.version != version) return@userInput false
            val current = manualTargetNow?.invoke() ?: return@userInput false
            val target = manualTarget ?: return@userInput false
            if (target.identity != current.identity || width != current.width || height != current.height ||
                target.width != width || target.height != height || target.inputWidth != current.inputWidth || target.inputHeight != current.inputHeight) return@userInput false
            try { target.port.checkAppAccess(); act(target) is com.orbit.assistant.core.screen.uistate.ActionResult.Ok }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
        } ?: false
    }

    @Volatile internal var activePhoneDisplay: AgentDisplay? = null
    private var appliedViewport: Pair<Int, PhoneViewport>? = null

    override suspend fun resizeScreen(width: Int, height: Int): Boolean {
        if (width < 64 || height < 64 || job?.isActive != true) return false
        // \u7f51\u9875\u7684\u624b\u673a\u7248/\u684c\u9762\u7248\u89c6\u53e3\u7531\u6d4f\u89c8\u5668\u81ea\u5df1\u7ba1\u7406\uff1b\u8fd9\u91cc\u8c03\u6574\u540e\u53f0\u624b\u673a\u5c4f\u3002
        if (runState._webOpen.value) return false
        val display = activePhoneDisplay ?: return false
        val viewport = phoneViewport(width, height, service.resources.displayMetrics.densityDpi)
        if (appliedViewport == (display.displayId to viewport)) return true
        return manualControl.reconfigure {
            withContext(NonCancellable) {
                if (runState._webOpen.value || job?.isActive != true || activePhoneDisplay !== display || takeover?.handedOver == true) return@withContext false
                if (!display.resize(viewport.width, viewport.height, viewport.dpi)) return@withContext false
                appliedViewport = display.displayId to viewport
                manualTarget = manualTarget?.takeIf { it.identity == "phone:${display.displayId}" }?.copy(
                    width = display.previewWidth, height = display.previewHeight, inputWidth = display.width, inputHeight = display.height)
                // \u65b0 Surface \u7684\u9996\u5e27\u4e4b\u524d\u4e0d\u63a5\u53d7\u65e7\u753b\u9762\u8f93\u5165\uff1b\u4efb\u52a1\u4ecd\u5728\u540c\u4e00\u4e2a displayId \u4e0a\u3002
                withTimeoutOrNull(2_000) { display.frames.filterNotNull().first() }
                true
            }
        }
    }

    override suspend fun touchScreen(width: Int, height: Int, x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long, swipe: Boolean): Boolean {
        if (width <= 0 || height <= 0 || x1 !in 0 until width || x2 !in 0 until width || y1 !in 0 until height || y2 !in 0 until height) return false
        return manualInput(width, height) { target ->
            val start = controlPoint(x1, y1, width, height, target.inputWidth, target.inputHeight)
            val end = controlPoint(x2, y2, width, height, target.inputWidth, target.inputHeight)
            if (swipe) target.port.swipe(start.first, start.second, end.first, end.second, durationMs.coerceIn(50, 2_000))
            else target.port.tapXY(start.first, start.second)
        }
    }

    override suspend fun screenBack(width: Int, height: Int) = manualInput(width, height) { it.port.back() }
    override suspend fun screenText(width: Int, height: Int, text: String) = manualInput(width, height) { it.port.typeText(null, null, text) }
    internal val chipStages = TaskStages {
        try { service.refreshNotifications(this) } catch (e: RuntimeException) {
            // The action already ran. A notification failure must never turn it into a failed tool call.
            Log.w(TAG, "could not refresh stage notification", e)
        }
    }
    internal var provenance = RunProvenance()
    internal var triggerWindowKey: String? = null
    internal var triggerActionGoal: String? = null
    /** \u6761\u4ef6\u68c0\u67e5\u8fd0\u884c\u65f6\u7528\u6237\u5199\u7684\u6761\u4ef6\u539f\u6587;\u5bf9\u8bdd\u548c\u901a\u77e5\u663e\u793a\u5b83,\u4e0d\u663e\u793a\u751f\u6210\u7684\u68c0\u67e5\u76ee\u6807 [goal]\u3002 */
    internal var triggerCondition: String? = null
    internal var triggerThreadId: String? = null
    internal var mcpExternalId: String? = null
    internal var workflowAttemptId: String? = null
    /** \u524d\u53f0\u6d3e\u6d3b\u65f6\u9644\u7684\u8865\u5145\u8bf4\u660e;\u8fdb\u4efb\u52a1\u4e0a\u4e0b\u6587\u65f6\u662f Orbit \u7684\u8bf4\u660e,\u4e0d\u662f\u7528\u6237\u539f\u8bdd\u3002\u6ca1\u6709\u4e3a null\u3002 */
    internal var brief: String? = null
    internal var channelPeer: ChannelPeer? = null
    internal var channelMessageId: String? = null
    /** \u4e3b\u5faa\u73af\u5df2\u7ecf\u7ed9\u51fa\u7ed3\u5c40\u7684\u65f6\u95f4\uff1b\u4e0e\u7ed3\u679c\u5b9e\u9645\u53d1\u51fa\u4e4b\u95f4\u7684\u8017\u65f6\u7528\u4e8e\u5b9a\u4f4d\u6e20\u9053\u56de\u4f20\u5ef6\u8fdf\u3002 */
    @Volatile internal var resultReadyAtMs = 0L
        private set
    internal val conditionCheck get() = triggerActionGoal != null
    @Volatile internal var children: ChildAgentRunner? = null
    /** \u8fd9\u6b21\u4efb\u52a1\u8fde\u4e0a\u7684\u5916\u90e8 MCP server;\u7ed3\u675f\u65f6\u5173\u95ed\u4f1a\u8bdd\u3002 */
    @Volatile internal var mcpConnections: com.orbit.assistant.settings.McpConnections? = null

    /**
     * \u8fd9\u6b21\u4efb\u52a1\u63a5\u4e0a\u7684\u5168\u90e8\u5916\u90e8 MCP \u7aef\u70b9,\u4ea4\u7ed9 toolDispatcher \u7684\u5c31\u8fd9\u4e00\u4efd\u3002\u522b\u7684\u6765\u6e90(\u4ee5\u540e\u7684\u6269\u5c55\u7b49)\u4e5f\u63d0\u4f9b\u8fd9\u7c7b\u7aef\u70b9\u65f6\u5728\u8fd9\u91cc\u62fc\u4e0a,
     * \u4e0d\u7ed9 toolDispatcher \u53e6\u52a0\u53c2\u6570;\u5404\u6765\u6e90\u8fde\u4e0a\u7684\u90fd\u8981\u5f52\u4efb\u52a1\u7684 ResourceScope,\u6536\u5c3e\u65f6\u4e00\u8d77\u5173\u3002
     */
    internal fun mcpEndpoints(): List<com.orbit.assistant.core.cap.mcp.McpConnection> = buildList {
        mcpConnections?.let { addAll(it.connections) }
    }
    /** \u672c\u6b21\u4efb\u52a1\u4f7f\u7528\u7684\u6c99\u7bb1\u5de5\u4f5c\u533a(\u540c\u9879\u76ee\u5bf9\u8bdd\u5171\u7528 `p:<projectId>`,\u5176\u4f59\u6cbf\u7528\u5bf9\u8bdd\u5de5\u4f5c\u533a)\u3002 */
    internal val workspaceKey: WorkspaceKey by lazy { WorkspaceResolver.resolveFor(service, conversationId) }

    /** \u81ea\u5df1\u7684\u4e00\u4efd;\u663e\u793a\u4e2d\u65f6\u540c\u6b65\u5199\u5230\u670d\u52a1\u5bf9\u5916\u7684\u90a3\u4efd\u3002[show] \u65f6\u6574\u4efd\u6284\u8fc7\u53bb\u3002 */
    /** App \u7ed9\u7684\u6a21\u578b\u6765\u6e90\u3001\u8bc4\u6d4b\u94a9\u5b50\u3001\u5c4f\u5e55\u753b\u9762\u7684\u5f00\u5173\u3002 */
    internal val env = TaskEnvironment.of(service)
    /** \u8fd9\u6bb5\u5bf9\u8bdd\u5bf9\u5916\u7684\u4f1a\u8bdd\u53f7:\u8fd9\u6b21\u8fd0\u884c\u5efa\u7684\u6a21\u578b(\u4e3b\u3001\u8f7b\u91cf\u3001\u770b\u56fe,\u53ca\u6838\u67e5\u3001\u610f\u56fe\u5224\u65ad\u3001\u505c\u6b62\u4ea4\u4ee3\u7b49\u65c1\u8def)\u90fd\u7528\u5b83\u3002 */
    internal val session = ModelSession.of(conversationId)
    /** execute \u5f00\u5c40\u6784\u9020\u4e00\u6b21\uff1b\u4e3b/\u8f7b\u91cf/\u89c6\u89c9\u3001\u5907\u63f4\u4e0e\u5931\u8d25\u63d0\u793a\u90fd\u53ea\u8bfb\u8fd9\u4efd\u3002 */
    @Volatile internal var modelSnapshot: TaskModelSnapshot? = null
        private set
    /** App \u7ed9\u7684\u624b\u673a\u670d\u52a1(\u5171\u7528\u7684 shell \u8fde\u63a5\u3001\u300c\u53bb\u8bbe\u7f6e\u300d\u63d0\u793a)\u3001\u8bb0\u5fc6\u3001\u7ecf\u9a8c\u8def\u7ebf\u3001\u5f02\u5e38\u9000\u51fa\u540e\u7684\u6062\u590d\u3002 */
    internal val phoneServices = PhoneServices.of(service)
    internal val memoryRuntime = MemoryRuntime.of(service)
    internal val routeStore = FileRouteStore.shared(service)
    internal val recovery = TaskRecovery.of(service)

    /** \u672c\u4efb\u52a1\u7684\u754c\u9762\u53ef\u89c1\u72b6\u6001(14 \u4e2a Mirrored \u72b6\u6001\u6d41 + \u53d1\u5e03\u9501 + \u7ed3\u675f\u6807\u5fd7)\u3002 */
    internal val runState = TaskRunState(service, conversationId, env) { service.taskState.shownRun === this }

    /** \u9759\u97f3\u7b49\u6062\u590d\u8bb0\u5f55\u6309\u5b83\u5206\u5f00,\u51e0\u4e2a\u4efb\u52a1\u5404\u8bb0\u5404\u7684\u3002 */
    override val key: String = UUID.randomUUID().toString()
    internal val inbox = RunInbox()
    /** \u63d2\u8bdd\u7684\u6536\u53d1\u3001\u53bb\u5411\u4e0e\u64a4\u56de\u3002 */
    private val steerCoordinator = SteerCoordinator(
        service, conversationId, runState, inbox,
        loop = { loop }, stopPressed = { stopPressed }, mcpExternalId = { mcpExternalId },
    )
    /** \u751f\u547d\u5468\u671f\u63a7\u5236\u4e0e\u7528\u6237\u4ea4\u4e92(\u53d6\u6d88\u3001\u63a5\u7ba1\u3001\u95ee\u7b54\u3001\u786e\u8ba4\u3001\u6536\u5c3e)\u3002 */
    private val runControl = TaskRunControl(
        service, conversationId, scope, runState, inbox,
        loop = { loop }, gate = { gate }, takeover = { takeover },
        children = { children }, job = { job },
        cancelRequested = { cancelRequested }, setCancelRequested = { cancelRequested = it },
        shownRef = { service.taskState.shownRun === this },
        publish = ::publish,
        key = key,
        setStopPressed = { stopPressed = it },
    )
    /** \u6536\u5c3e\u540e\u7684\u4ea4\u4ee3\u4e0e\u5b66\u4e60\u3002 */
    private val runTeardown = RunTeardown(
        service, conversationId, goal, runState,
        kit = { kit }, env = env, memoryRuntime = memoryRuntime, snapshot = { modelSnapshot },
        routeStore = routeStore,
        workflowAttemptId = { workflowAttemptId }, noticeTainted = { noticeTainted }, provenance = { provenance },
    )
    /** \u624b\u673a\u4fa7\u8fd0\u884c\u65f6(\u6d6e\u5c42\u58f0\u97f3\u3001\u9759\u97f3\u3001\u76ee\u6807\u76d1\u89c6\u3001\u6d4f\u89c8\u5668\u9875\u89e6\u6478\u6682\u505c)\u3002 */
    internal val phoneRuntime = PhoneRuntime(
        service, conversationId, scope, runState,
        publish = ::publish,
        phone = { phone }, takeover = { takeover }, gate = { gate },
        handoverRef = { handoverRef }, sideScope = { sideScope }, sandbox = { sandbox },
        setMuteFailedFor = { muteFailedFor = it },
        workspaceKey = { workspaceKey },
    )

    val state: StateFlow<TaskState> get() = runState.state
    val runId: StateFlow<String?> get() = runState.runId
    /** \u672c\u4efb\u52a1\u5bfc\u51fa\u7684\u6587\u4ef6;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val sharedFiles: StateFlow<List<SharedFile>> get() = runState.sharedFiles
    /** \u672c\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u97f3\u9891;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val audios: StateFlow<List<com.orbit.assistant.core.chat.GeneratedAudio>> get() = runState.audios
    /** \u672c\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u56fe;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val photos: StateFlow<List<com.orbit.assistant.core.chat.GeneratedPhoto>> get() = runState.photos
    val videos: StateFlow<List<com.orbit.assistant.core.chat.GeneratedVideo>> get() = runState.videos
    val takeoverStage: StateFlow<Takeover.Stage> get() = runState.takeoverStage
    val frames: StateFlow<Bitmap?> get() = runState.frames
    /** \u4e2a\u4eba\u52a9\u624b\u7684\u7f29\u7565\u56fe\u53ea\u6536\u672c\u4efb\u52a1\u83b7\u51c6\u5c55\u793a\u7684\u624b\u673a\u753b\u9762\u3002 */
    val phoneFrames: StateFlow<Bitmap?> get() = runState.phoneFrames
    /** \u672c\u4efb\u52a1\u5230\u6b64\u523b\u7684\u6d3b\u52a8(\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b);\u60ac\u6d6e\u80f6\u56ca\u7684\u5361\u7247\u6309\u4efb\u52a1\u53d6,\u4e0d\u53ea\u770b\u663e\u793a\u4e2d\u7684\u90a3\u4e2a\u3002 */
    val activities: StateFlow<List<RunEvent.Activity>> get() = runState.activities
    /** \u672c\u4efb\u52a1\u7684\u865a\u62df\u5c4f\u7f16\u53f7;\u5c4f\u5230\u7528\u5230\u7cfb\u7edf\u547d\u4ee4\u3001\u4e8b\u4ef6\u5de5\u5177\u6216\u7b2c\u4e00\u6b21\u6253\u5f00 App \u65f6\u624d\u5efa,\u4e4b\u524d\u548c\u91ca\u653e\u4e4b\u540e\u4e3a -1\u3002 */
    val displayId: StateFlow<Int> get() = runState.displayId
    /** \u672c\u4efb\u52a1\u5c0f\u7a97\u7684\u76f4\u63a5\u64cd\u4f5c\u53e3;\u5c4f\u5efa\u597d\u624d\u6709,\u91ca\u653e\u540e\u56de\u5230 null\u3002 */
    val pipInput: StateFlow<PipInput?> get() = runState.pipInput
    /** \u672c\u4efb\u52a1\u5c0f\u7a97\u76ee\u6807\u7684\u58f0\u97f3\u662f\u5426\u88ab\u7528\u6237\u6062\u590d\u8fc7;\u754c\u9762\u636e\u6b64\u628a\u6309\u94ae\u663e\u793a\u6210\u300c\u6062\u590d\u58f0\u97f3\u300d\u6216\u300c\u9759\u97f3\u300d\u3002 */
    val pipSoundOn: StateFlow<Boolean> get() = runState.pipSoundOn
    /** \u6b64\u523b\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668(\u5de5\u5177\u7684\u754c\u9762\u662f\u7f51\u9875);\u6ca1\u7528\u3001\u4efb\u52a1\u7ed3\u675f\u540e\u4e3a false\u3002 */
    val webOpen: StateFlow<Boolean> get() = runState.webOpen
    /** \u672c\u4efb\u52a1\u8fdb\u884c\u4e2d\u63d2\u7684\u8bdd\u548c\u5b83\u4eec\u7684\u53bb\u5411;\u60ac\u6d6e\u80f6\u56ca\u7684\u5bf9\u8bdd\u5361\u7247\u6309\u4efb\u52a1\u53d6\u3002 */
    val steers: StateFlow<List<SteerNote>> get() = runState.steers

    /** \u8ba9\u754c\u9762\u663e\u793a\u8fd9\u4e2a\u4efb\u52a1:\u6210\u4e3a\u663e\u793a\u4e2d\u7684\u4efb\u52a1,\u5e76\u628a\u81ea\u5df1\u7684\u5404\u9879\u6284\u5230\u670d\u52a1\u5bf9\u5916\u7684\u6d41\u3002 */
    fun show() = synchronized(service.taskState.shownLock) {
        service.taskState.shownRun = this
        runState.copyOut()
    }

    /** \u8dd1 [execute] \u7684\u534f\u7a0b,\u7531\u670d\u52a1\u542f\u52a8\u540e\u586b\u4e0a\u3002 */
    @Volatile var job: Job? = null
        internal set(v) {
            field = v
            if (cancelRequested) v?.cancel()
        }
    @Volatile private var cancelRequested = false
    /** \u7528\u6237\u70b9\u4e86\u505c\u6b62:\u8fd8\u6ca1\u4ea4\u7ed9\u6a21\u578b\u7684\u63d2\u8bdd\u4e00\u8d77\u4f5c\u5e9f,\u4e0d\u5f53\u6210\u4e0b\u4e00\u4ef6\u4e8b\u3002 */
    @Volatile internal var stopPressed = false
    @Volatile internal var loop: AgentLoop? = null
    val activeAsk: Delivery.Ask? get() = runControl.activeAsk
    @Volatile internal var gate: TaskGate? = null
    @Volatile var takeover: Takeover? = null
        internal set
    @Volatile var muteFailedFor: String? = null
        private set
    @Volatile private var awake: KeepAwake? = null
    /**
     * \u6536\u5c3e\u65f6\u8fd8\u6709\u4efb\u52a1\u6392\u7740:\u5148\u66ff\u63a5\u73ed\u7684\u62ff\u4e00\u4efd\u5c4f\u5e55\u9501\u518d\u653e\u5f00\u81ea\u5df1\u7684,\u670d\u52a1\u6536\u5c3e\u65f6\u4ea4\u7ed9\u653e\u51fa\u6765\u7684\u90a3\u4e2a,\u5b83\u5f00\u8dd1\u62ff\u4e0a\u81ea\u5df1\u90a3\u4efd\u540e\u653e\u5f00;
     * \u6ca1\u4eba\u63a5\u73ed\u3001\u6216\u6ca1\u8dd1\u8d77\u6765\u5c31\u7ed3\u675f\u4e86,\u7531\u670d\u52a1\u653e\u5f00\u3002\u5426\u5219\u8fd9\u91cc\u4e00\u653e\u5f00,\u5c4f\u5e55\u82e5\u5df2\u8fc7\u4e86\u7cfb\u7edf\u7684\u7184\u5c4f\u65f6\u95f4\u5c31\u5f53\u573a\u7184\u6389,
     * \u63a5\u73ed\u7684\u62ff\u9501\u70b9\u4e0d\u4eae\u5c4f\u5e55,\u4e00\u5f00\u8dd1\u5c31\u505c\u5728\u7b49\u89e3\u9501\u3002\u91cd\u590d\u653e\u5f00\u4e0d\u4f1a\u591a\u7b97(\u89c1 [SharedWakeLock])\u3002
     */
    @Volatile internal var wakeHandoff: WakeLockPort? = null
    /** shell \u8fdb\u7a0b\u6ca1\u4e86,\u865a\u62df\u5c4f\u548c\u4e0a\u9762\u7684 App \u4e00\u8d77\u6ca1\u4e86;\u4efb\u52a1\u6ca1\u6cd5\u63a5\u7740\u505a\u3002 */
    @Volatile var shellDied = false
        internal set
    /** \u5df2\u63a5\u4e0a\u7684\u624b\u673a\u4fa7;\u6d6e\u5c42\u6062\u590d\u58f0\u97f3\u636e\u6b64\u627e\u5230\u5f53\u524d\u76ee\u6807 App,\u6536\u5c3e\u65f6\u6e05\u7a7a\u3002 */
    @Volatile internal var phone: PhoneSide? = null
    fun cancel() {
        runControl.cancel()
        if (manualControl.state.value != com.orbit.assistant.core.run.ManualControl.State.Automatic) {
            scope.launch { manualControl.close() }
        }
    }

    fun resume() {
        if (manualControl.state.value == com.orbit.assistant.core.run.ManualControl.State.Manual) {
            scope.launch { continueAfterScreenControl() }
            return
        }
        runControl.resume()
    }
    private fun takeoverAction(action: suspend (Takeover) -> Boolean) {
        val current = takeover ?: return
        scope.launch {
            manualControl.end {
                action(current).also { if (it) manualTarget = null }
            }
        }
    }

    fun takeOver(waitKey: Int?) = takeoverAction { it.handOver(waitKey) }
    fun handBack(waitKey: Int?) = takeoverAction { it.handBack(waitKey) }
    fun finishedMyself(waitKey: Int?) = takeoverAction { it.finishedMyself(waitKey) }
    fun skip(waitKey: Int?) = takeoverAction { it.skip(waitKey) }
    fun putAside(waitKey: Int?) = takeoverAction { it.putAside(waitKey) }

    /** \u6d6e\u5c42\u4e0a\u7684\u58f0\u97f3\u5f00\u5173:\u6062\u590d\u8fc7\u58f0\u97f3\u7684\u518d\u6309\u4e00\u6b21\u9759\u56de\u53bb,\u6ca1\u6062\u590d\u7684\u6309\u4e00\u6b21\u6062\u590d(\u91cd\u590d\u70b9\u51fb\u91cd\u8bd5\u771f\u5b9e\u52a8\u4f5c);\u6ca1\u6709\u624b\u673a\u4fa7\u6216\u76ee\u6807 App \u65f6\u4e0d\u52a8\u3002 */
    fun togglePipSound() = phoneRuntime.togglePipSound()

    /** \u56de\u7b54\u63d0\u95ee;\u5df2\u7ecf\u4e0d\u5728\u7b49(\u8d85\u65f6\u540e\u624d\u7b54\u3001\u5df2\u7b54\u8fc7)\u65f6\u8c03 [tooLate] \u544a\u8bc9\u7528\u6237\u8fd9\u6761\u56de\u7b54\u6ca1\u7528\u4e0a\u3002 */
    fun answer(text: String, tooLate: () -> Unit) = runControl.answer(text, tooLate)

    /** \u6e20\u9053\u5df2\u7ecf\u6838\u5bf9\u8fc7\u63d0\u95ee\u7f16\u53f7\uff1b\u4ecd\u7531\u540c\u4e00\u4e2a\u6536\u4ef6\u7bb1\u56de\u7b54\uff0c\u907f\u514d\u7ed5\u8fc7\u8fd0\u884c\u751f\u547d\u5468\u671f\u3002 */
    suspend fun answerFromChannel(text: String, askId: String): Boolean = runControl.answerFromChannel(text, askId)

    /** \u65b0\u6307\u4ee4\u53d6\u4ee3\u5c1a\u672a\u56de\u7b54\u7684\u666e\u901a\u63d0\u95ee\uff1b\u65e7\u4efb\u52a1\u6309\u53d6\u6d88\u6536\u5c3e\uff0c\u6392\u961f\u7684\u65b0\u6307\u4ee4\u968f\u540e\u6267\u884c\u3002 */
    fun cancelAsk(askId: String): Boolean = runControl.cancelAsk(askId)

    /** \u540c\u4e00\u5bf9\u8bdd\u5728\u4efb\u52a1\u8fdb\u884c\u4e2d\u7684\u65b0\u539f\u8bdd\uff0c\u4ea4\u7ed9\u4e0b\u4e00\u6b21\u6a21\u578b\u6b65\uff1b\u51c6\u5907\u9636\u6bb5\u4e5f\u4f1a\u5148\u6392\u5728 Inbox\u3002 */
    fun steer(text: String, messageId: String = UUID.randomUUID().toString()) = steerCoordinator.steer(text, messageId)

    /** \u8fdc\u7a0b\u8ffd\u52a0\u53ea\u5f52\u5f53\u524d\u4efb\u52a1;\u4e0e\u72b6\u6001\u53d1\u5e03\u4e92\u65a5,\u6536\u4ef6\u7bb1\u518d\u539f\u5b50\u6838\u5bf9\u662f\u5426\u5df2\u7ecf\u7ed3\u675f/\u53d6\u6d88\u3002 */
    fun steerRemote(text: String): String? = steerCoordinator.steerRemote(text)

    /** \u64a4\u56de\u624b\u673a\u4e0a\u63d2\u7684\u3001\u6a21\u578b\u8fd8\u6ca1\u53d6\u8d70\u7684\u90a3\u53e5;\u5df2\u53d6\u8d70\u3001\u5df2\u6536\u5c3e\u6216\u662f\u7535\u8111\u8ffd\u52a0\u7684(\u6536\u4ef6\u7bb1\u62d2\u7edd)\u8fd4\u56de false,\u53bb\u5411\u4e0d\u53d8\u3002 */
    fun withdrawSteer(messageId: String): Boolean = steerCoordinator.withdrawSteer(messageId)

    /** \u624b\u673a\u63d2\u8bdd\u53ef\u8f6c\u4e0b\u4e00\u4efb\u52a1;\u8fdc\u7a0b\u63d2\u8bdd\u53ea\u80fd\u7528\u4e8e\u5f53\u524d\u4efb\u52a1,\u672a\u6d88\u8d39\u7684\u4e00\u5f8b\u4f5c\u5e9f,\u4e0d\u6539\u53d8\u6765\u6e90\u548c\u6743\u9650\u3002 */
    fun handoffUnconsumed(cancelled: Boolean = stopPressed) = steerCoordinator.handoffUnconsumed(cancelled)

    /** \u8fd9\u6b21\u4efb\u52a1\u771f\u7684\u7528\u8fc7\u7684\u80fd\u529b\u7ec4(\u624b\u673a\u3001\u7f51\u9875\u3001\u6c99\u7bb1);\u8bb0\u8fdb\u8fd9\u4e00\u8f6e,\u4e0b\u4e00\u8f6e\u5f00\u5c40\u9884\u5148\u5c55\u5f00\u3002 */
    @Volatile var usedGroups: List<String> = emptyList()
        private set

    fun joinedSteers(): List<String> = steerCoordinator.joinedSteers()

    /** \u548c [joinedSteers] \u4e00\u4e00\u5bf9\u5e94:\u6bcf\u53e5\u63d2\u8bdd\u6253\u65ad\u7684\u90a3\u6bb5\u56de\u590d,\u6ca1\u6253\u65ad\u7684\u662f\u7a7a\u4e32\u3002 */
    fun joinedInterrupted(): List<String> = steerCoordinator.joinedInterrupted()

    /** \u548c [joinedSteers] \u4e00\u4e00\u5bf9\u5e94:\u6bcf\u53e5\u63d2\u8bdd\u4ea4\u7ed9\u6a21\u578b\u4e4b\u524d\u5df2\u7ecf\u8bf4\u5b8c\u7684\u90a3\u6bb5\u56de\u590d,\u6ca1\u6709\u7684\u662f\u7a7a\u4e32\u3002 */
    fun joinedFinished(): List<String> = steerCoordinator.joinedFinished()

    /** \u8fd0\u884c\u4e8b\u4ef6\u91cc\u754c\u9762\u8981\u8ddf\u7684\u4e24\u6837:\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b,\u548c\u63d2\u8bdd\u5df2\u4ea4\u7ed9\u6a21\u578b\u3002 */
    internal val liveEvents = object : RunSink {
        override fun event(e: RunEvent) {
            when {
                e is RunEvent.Activity -> synchronized(service.taskState.shownLock) {
                    val n = synchronized(runState.activityLog) { runState.activityLog += e; runState.activityLog.size }
                    runState._activities.value = runState.logView(n)
                }
                e is RunEvent.State && e.name == "reply_interrupted" -> steerCoordinator.onInterrupted(e.detail)
                e is RunEvent.State && e.name == "reply_finished_before_steer" -> steerCoordinator.onFinished(e.detail)
                e is RunEvent.State && e.name == "steer_received" -> steerCoordinator.onSteerReceived(e.detail)
            }
        }
    }

    /** \u901a\u77e5\u548c\u5361\u7247\u7684\u6309\u94ae\u90fd\u5e26\u7740\u5b83\u6240\u5c5e\u7684\u7533\u62a5 [key];\u70b9\u5728\u5df2\u7ecf\u6362\u6389\u7684\u65e7\u901a\u77e5\u3001\u65e7\u5361\u7247\u4e0a\u4e0d\u7b97\u6570\u3002 */
    fun confirm(choice: ConfirmChoice, key: Int?) = runControl.confirm(choice, key)

    /**
     * \u4efb\u52a1\u7684\u7ec8\u6001:[execute] \u6536\u5c3e\u4e4b\u540e\u624d\u5199,\u4e0d\u7ecf [publish]\u3002\u4e0d\u8bba\u663e\u793a\u7684\u662f\u4e0d\u662f\u81ea\u5df1,\u90fd\u5148\u628a\u672c\u6b21\u7684\u8fd0\u884c\u7f16\u53f7\u8bb0\u5230
     * \u81ea\u5df1\u5bf9\u8bdd\u540d\u4e0b([TaskService.endedRunIds]),\u754c\u9762\u6536\u5230\u7ed3\u675f\u72b6\u6001\u65f6\u6309\u5bf9\u8bdd\u53d6;\u663e\u793a\u4e2d\u65f6\u4e5f\u5199 [TaskService.endedRunId]\u3002
     */
    fun end(end: TaskState) = runControl.end(end)

    /** \u8d85\u51fa\u5e76\u884c\u4e0a\u9650\u5728\u6392\u961f;\u653e\u51fa\u6765\u5f00\u8dd1\u65f6 [dequeue]\u3002 */
    fun queue(position: Int) = runControl.queue(position)
    fun dequeue() = runControl.dequeue()

    /** \u672c\u4efb\u52a1\u7684\u6c99\u7bb1:\u4e00\u4e2a\u4efb\u52a1\u4e00\u4efd(\u5bfc\u51fa\u989d\u5ea6\u6309\u4efb\u52a1\u7b97),\u5de5\u4f5c\u533a\u662f\u672c\u5bf9\u8bdd\u7684\u3002 */
    internal val sandbox by lazy { AndroidSandbox(service, SandboxState.get(service), onShared = ::addShared) }

    internal val audioSettings by lazy { com.orbit.assistant.settings.VoiceSettings.get(service) }

    /** \u672a\u8fc1\u79fb\u7684\u4efb\u52a1\u4fdd\u6301\u539f\u6709\u7684\u4e00\u6b21\u6027\u7aef\u53e3\u51b3\u5b9a;\u53ea\u6709\u8fc1\u79fb\u540e\u7684\u76ee\u5f55\u9009\u62e9\u9700\u8981\u52a8\u6001\u5237\u65b0\u3002 */
    private val legacyTranscribePort by lazy {
        val voiceModels = com.orbit.assistant.voice.model.VoiceModelEnvironment.get(service)
        val choice = com.orbit.assistant.voice.SpeechSettings.get(service).choice.value as? com.orbit.assistant.voice.SpeechChoice.Provider
            ?: return@lazy null
        ProviderStore.get(service).provider(choice.providerId) ?: return@lazy null
        com.orbit.assistant.media.AndroidTranscribePort(service, conversationId, choice, voiceModels.stt) { workspaceKey }
    }

    /** \u8fc1\u79fb\u540e\u7684\u8f6c\u5199\u7aef\u53e3:\u76ee\u5f55\u4e0e\u6267\u884c\u90fd\u6309\u5f53\u524d\u6279\u91cf STT \u51b3\u5b9a,\u914d\u7f6e\u5931\u6548\u53ea\u8ba9\u8f6c\u5199\u5de5\u5177\u4e0d\u53ef\u7528\u3002 */
    internal val transcribePort: com.orbit.assistant.core.cap.transcribe.TranscribePort?
        get() {
            if (provenance.origin != RunOrigin.Ui) return null
            val voiceModels = com.orbit.assistant.voice.model.VoiceModelEnvironment.get(service)
            return taskTranscribePort(
                provenance.origin,
                voiceModels.stt,
                legacyPort = { legacyTranscribePort },
                migratedPort = {
                    com.orbit.assistant.media.AndroidTranscribePort(service, conversationId, null, voiceModels.stt) { workspaceKey }
                },
            )
        }

    /**
     * \u672c\u4efb\u52a1\u7684\u97f3\u9891\u7aef\u53e3:\u7528\u6237\u914d\u7f6e\u5e76\u6253\u5f00\u4e86\u58f0\u97f3\u6a21\u578b\u3001\u4e14\u8fd9\u662f\u624b\u673a\u4e0a\u5f00\u59cb\u7684\u4efb\u52a1\u65f6\u624d\u5efa\u3002
     * \u5b9a\u65f6\u3001\u8fdc\u7a0b\u3001\u5b50\u4efb\u52a1\u3001\u6761\u4ef6\u68c0\u67e5\u6ca1\u6709\u5b83,\u97f3\u9891\u5de5\u5177\u4e5f\u5c31\u4e0d\u4f1a\u53d1\u7ed9\u6a21\u578b\u3002
     */
    internal val imageSettings by lazy { com.orbit.assistant.settings.ImageModelSettings.get(service) }

    /** \u672c\u4efb\u52a1\u7684\u56fe\u7247\u7aef\u53e3:\u7528\u6237\u914d\u7f6e\u5e76\u6253\u5f00\u4e86\u56fe\u7247\u6a21\u578b\u3001\u4e14\u8fd9\u662f\u624b\u673a\u4e0a\u5f00\u59cb\u7684\u4efb\u52a1\u65f6\u624d\u5efa\u3002 */
    internal val imagePort by lazy {
        val state = imageSettings.state.value
        val choice = state.choice
        if (!state.enabled || choice == null || provenance.origin != RunOrigin.Ui) null
        else imageSettings.capabilities()?.let { caps ->
            com.orbit.assistant.settings.ProviderStore.get(service).imageModel(choice, caps)?.let { model ->
                com.orbit.assistant.media.AndroidImagePort(service, conversationId, model, caps, onGenerated = runState::addPhoto, onSaved = runState::addSaved)
            }
        }
    }

    /** \u628a\u5de5\u4f5c\u533a\u91cc\u7684\u4e00\u5f20\u56fe\u590d\u5236\u6210\u522b\u7684 App \u53ef\u8bfb\u7684 content URI(\u5206\u4eab\u7528);\u8d8a\u754c\u3001\u4e0d\u662f\u56fe\u7247\u3001\u592a\u5927\u65f6\u4e3a null\u3002 */
    internal suspend fun shareWorkspaceImage(path: String): com.orbit.assistant.media.ShareableFile? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val trimmed = path.trim()
        val prefix = com.orbit.assistant.core.workspace.SandboxPaths.WORKSPACE + "/"
        if (!trimmed.startsWith(prefix)) return@withContext null
        val rel = trimmed.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return@withContext null
        val dirs = com.orbit.assistant.cap.sandbox.SandboxDirs(service)
        val bytes = dirs.tree.shared {
            dirs.gate.openRead(dirs.workspace(com.orbit.assistant.chat.WorkspaceResolver.resolveFor(service, conversationId)), rel).use { g ->
                if (g.size > 20L * 1024 * 1024) null else g.read(0, g.size.toInt())
            }
        } ?: return@withContext null
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val mime = opts.outMimeType?.takeIf { it.startsWith("image/") } ?: return@withContext null
        com.orbit.assistant.media.ShareFileExporter(service).save(bytes, mime, trimmed.substringAfterLast('/'))
    }

    /**
     * \u628a\u5de5\u4f5c\u533a\u91cc\u7684\u4e00\u6bb5\u89c6\u9891\u590d\u5236\u6210\u522b\u7684 App \u53ef\u8bfb\u7684 content URI(\u5206\u4eab\u7528),\u548c\u56fe\u7247\u8d70\u540c\u4e00\u4e2a [com.orbit.assistant.media.ShareFileExporter];
     * \u8fb9\u8bfb\u8fb9\u5199,\u4e0d\u6574\u6bb5\u8bfb\u8fdb\u5185\u5b58\u3002\u8d8a\u754c\u3001\u4e0d\u662f\u89c6\u9891\u3001\u592a\u5927\u65f6\u4e3a null\u3002
     */
    internal suspend fun shareWorkspaceVideo(path: String): com.orbit.assistant.media.ShareableFile? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val trimmed = path.trim()
        val prefix = com.orbit.assistant.core.workspace.SandboxPaths.WORKSPACE + "/"
        if (!trimmed.startsWith(prefix)) return@withContext null
        val rel = trimmed.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return@withContext null
        val mime = android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(trimmed.substringAfterLast('.', "").lowercase())
            ?.takeIf { it.startsWith("video/") } ?: return@withContext null
        val dirs = com.orbit.assistant.cap.sandbox.SandboxDirs(service)
        dirs.tree.shared {
            dirs.gate.openRead(dirs.workspace(com.orbit.assistant.chat.WorkspaceResolver.resolveFor(service, conversationId)), rel).use { g ->
                if (g.size > com.orbit.assistant.media.AndroidVideoPort.MAX_BYTES) null
                else com.orbit.assistant.media.ShareFileExporter(service).save(g.input(), mime, trimmed.substringAfterLast('/'))
            }
        }
    }

    /** \u672c\u4efb\u52a1\u7684\u89c6\u9891\u7aef\u53e3:\u624b\u673a\u4e0a\u5f00\u59cb\u7684\u4efb\u52a1\u624d\u7ed9(\u89c6\u9891\u770b/\u5b58\u53ea\u5bf9\u7528\u6237\u672c\u673a\u6587\u4ef6\u6709\u610f\u4e49)\u3002 */
    internal val videoPort by lazy {
        if (provenance.origin != RunOrigin.Ui) null
        else com.orbit.assistant.media.AndroidVideoPort(service, conversationId)
    }

    internal val videoSettings by lazy { com.orbit.assistant.settings.VideoSettings.get(service) }

    /**
     * \u672c\u4efb\u52a1\u7684\u89c6\u9891\u751f\u6210\u7aef\u53e3:\u7528\u6237\u6253\u5f00\u4e86\u89c6\u9891\u751f\u6210\u3001\u9009\u7684\u670d\u52a1\u5546\u73b0\u5728\u4ecd\u80fd\u751f\u6210\u89c6\u9891\u3001\u4e14\u8fd9\u662f\u624b\u673a\u4e0a\u5f00\u59cb\u7684\u4efb\u52a1\u65f6\u624d\u5efa\u3002
     * \u54ea\u5bb6\u3001\u4ec0\u4e48\u534f\u8bae\u7531 [com.orbit.assistant.settings.videoModel] \u6309\u670d\u52a1\u5546\u7684\u58f0\u660e\u51b3\u5b9a;\u9009\u62e9\u5bf9\u4e0d\u4e0a\u65f6\u4e0d\u5efa,\u5de5\u5177\u4e5f\u5c31\u4e0d\u51fa\u73b0\u3002
     */
    internal val videoGenerationPort by lazy {
        val state = videoSettings.state.value
        if (!state.enabled || provenance.origin != RunOrigin.Ui) null
        else com.orbit.assistant.settings.ProviderStore.get(service).videoModel(state.choice)?.let { model ->
            com.orbit.assistant.media.AndroidVideoGenerationPort(
                service, conversationId, model,
                com.orbit.assistant.settings.ProviderStore.modelHttp,
                onProgress = { stage -> statusNote(tr(videoStageText(stage))) },
                onGenerated = ::addVideo,
            )
        }
    }

    internal val audioPort by lazy {
        val state = audioSettings.state.value
        if (!state.enabled || provenance.origin != RunOrigin.Ui) null
        else {
            val voiceModels = com.orbit.assistant.voice.model.VoiceModelEnvironment.get(service)
            if (voiceModels.tts.migrated) migratedAudioPort(voiceModels, state) else legacyAudioPort(state)
        }
    }

    private fun legacyAudioPort(state: com.orbit.assistant.settings.VoiceSettingsState): com.orbit.assistant.media.AndroidAudioPort? {
        val choice = state.choice ?: return null
        return audioSettings.capabilities()?.let { caps ->
            com.orbit.assistant.settings.ProviderStore.get(service).ttsModel(choice, caps)?.let { model ->
                buildAudioPort(model, caps, choice.voice, choice.speed)
            }
        }
    }

    private fun migratedAudioPort(
        voiceModels: com.orbit.assistant.voice.model.VoiceModelEnvironment,
        state: com.orbit.assistant.settings.VoiceSettingsState,
    ): com.orbit.assistant.media.AndroidAudioPort? {
        val ref = voiceModels.tts.current() ?: return null
        return try {
            val protocol = voiceModels.tts.requireModel(ref).model.tts?.protocol
                ?.let { it.settingsProtocol() } ?: return null
            val caps = audioSettings.capabilities(protocol)
            val model = voiceModels.tts.createSpeaker(service, ref, caps)
            buildAudioPort(model, caps, state.voice, state.speed)
        } catch (_: com.orbit.assistant.voice.model.VoiceModelError) {
            null
        }
    }

    private fun buildAudioPort(
        model: com.orbit.assistant.core.model.TtsModel,
        caps: com.orbit.assistant.core.model.TtsCapabilities,
        defaultVoice: String,
        defaultSpeed: Float,
    ): com.orbit.assistant.media.AndroidAudioPort =
        com.orbit.assistant.media.AndroidAudioPort(
            service, conversationId, model, caps, onSaved = ::addSavedAudio,
            onGenerated = ::addAudio, defaultVoice = defaultVoice.ifBlank { null }, defaultSpeed = defaultSpeed,
            onSpeak = { response -> (service.application as com.orbit.assistant.OrbitApp).voicePlayer.play(response.bytes, response.mime) },
            resolveWorkspace = { workspaceKey },
        )

    /** \u6c99\u7bb1\u5bfc\u51fa\u4e86\u4e00\u4e2a\u6587\u4ef6(share_file \u6216 `orbit share`)\u3002 */
    fun addShared(f: SharedFile) = runState.addShared(f)

    /** \u97f3\u9891\u80fd\u529b\u751f\u6210\u4e86\u4e00\u6bb5\u97f3\u9891(\u5199\u8fdb\u5de5\u4f5c\u533a\u65f6\u7531\u7aef\u53e3\u56de\u8c03)\u3002 */
    fun addAudio(a: com.orbit.assistant.core.chat.GeneratedAudio) = runState.addAudio(a)

    /** \u97f3\u9891\u80fd\u529b\u628a\u4e00\u6bb5\u97f3\u9891\u5b58\u8fdb\u4e86\u97f3\u4e50\u5e93:\u5f53\u4f5c\u8fd9\u4e00\u8f6e\u5bfc\u51fa\u7684\u6587\u4ef6,\u804a\u5929\u91cc\u51fa\u73b0\u5361\u7247\u3002 */
    fun addSavedAudio(s: com.orbit.assistant.core.model.SavedAudio) = runState.addSavedAudio(s)

    fun addVideo(v: com.orbit.assistant.core.chat.GeneratedVideo) = runState.addVideo(v)

    fun addSaved(s: com.orbit.assistant.core.cap.image.SavedImage) = runState.addSaved(s)

    fun clearTakeoverStage() = runState.clearTakeoverStage()

    /** \u6b64\u523b\u8981\u663e\u793a\u7684\u72b6\u6001;\u5df2\u6536\u5c3e\u65f6\u4e3a\u7a7a,\u4e0d\u518d\u91cd\u753b\u901a\u77e5\u3002 */
    fun shownState(): TaskState? = runState.shownState()

    /** \u56e0\u6a21\u578b\u5931\u8d25\u3001\u4e3b\u6a21\u578b\u5728\u5b83\u90a3\u5bb6\u8fd8\u6ca1\u6d4b\u8bd5\u901a\u8fc7\u65f6,\u63d0\u793a\u53bb\u90a3\u5bb6\u300c\u91cd\u65b0\u6d4b\u8bd5\u300d(\u89c1 [RetestHint])\u3002\u6d4b\u8bd5\u6362\u4e86\u4e3b\u6a21\u578b\u65f6\u4e0d\u770b\u8bbe\u7f6e\u91cc\u7684\u914d\u7f6e\u3002 */
    private fun withRetestHint(end: TaskState): TaskState {
        if (end !is TaskState.Failed || env.modelFactory !== TaskEnvironment.defaultModelFactory) return end
        return RetestHint.apply(end, modelSnapshot?.retestProvider) { tr(R.string.fail_model_untested, it) }
    }

    /** execute \u6536\u5c3e;\u62c6\u6210\u72ec\u7acb\u51fd\u6570\u4ee5\u7f29\u5c0f execute \u7684 suspend \u72b6\u6001\u673a(\u8d85\u5927 suspend \u51fd\u6570\u4f1a\u88ab ART \u6821\u9a8c\u5668\u62d2\u7edd)\u3002 */
    private suspend fun cleanup(c: RunAssembly) {
        withContext(NonCancellable) { manualControl.close() }
        manualTarget = null
        manualTargetNow = null
        activePhoneDisplay = null
        if (resultReadyAtMs == 0L) resultReadyAtMs = SystemClock.elapsedRealtime()
        handoffUnconsumed()
        c.side.cancel()
        runState._frames.value = null
        runState._phoneFrames.value = null
        runState._webOpen.value = false
        synchronized(runState.publishLock) { runState.ended = true }
        if (awake != null && service.hasQueuedRuns()) wakeHandoff = service.wakeLock.lease().also { it.acquire() }
        awake?.close()
        awake = null
        c.shellDeath?.let { d -> runCatching { c.shellBinder?.unlinkToDeath(d, 0) } }
        loop = null
        children = null
        // \u65e9\u70b9\u5173:\u540e\u9762\u6536\u5c3e\u8981\u7b49\u5c4f\u548c\u7f51\u9875;resources \u5173\u65f6\u8fd8\u4f1a\u518d\u5173\u4e00\u6b21(\u53ea\u5173\u4e00\u6b21,\u4e0d\u91cd\u590d)
        mcpConnections?.close()
        mcpConnections = null
        c.mcpEvents?.close()
        c.liveFeed?.close()
        c.approval?.let { c.approvalControl.end(it) }
        gate = null
        takeover = null
        handoverRef = null
        sideScope = null
        // \u501f\u6765\u7684\u9875\u9762\u8fd8\u56de\u6d4f\u89c8\u5668\u9875(\u5728\u5173\u6389\u7f51\u9875\u8fd9\u4e00\u5957\u4e4b\u524d)
        withContext(Dispatchers.Main + NonCancellable) { runCatching { UserBrowser.existing()?.loans?.end(key) } }
        withContext(Dispatchers.IO + NonCancellable) {
            // \u524d\u9762\u54ea\u6b65\u629b\u9519,\u5c4f\u548c\u7f51\u9875\u663e\u793a\u4e5f\u7167\u653e(\u6309\u5efa\u7684\u53cd\u5e8f)
            try {
                // \u5148\u5b9a Orbit \u5c4f\u4e0a App \u7684\u53bb\u7559(\u7559\u4e0b\u7684\u632a\u5230\u4e3b\u5c4f\u540e\u9762\u3001\u6b63\u5728\u51fa\u58f0\u7684\u5173\u6389)\u5e76\u91ca\u653e\u5c4f,\u518d\u8fd8\u539f\u9759\u97f3:\u7559\u4e0b\u7684\u4e0d\u4f1a\u7a81\u7136\u51fa\u58f0
                val apps = phone?.takeIf { !shellDied }?.let { p ->
                    p.display.current?.let { d -> AppsAfterTaskEnd.finish(p.shell, d.displayId, c.afterTask) }
                }
                c.record?.let { r ->
                    apps?.let { r.event(RunEvent.State(System.currentTimeMillis(), "apps_after_task", it.detail)) }
                    val cost = c.tally.deepSeekCost?.let { usage ->
                        val table = if (usage.hasUsage()) {
                            withTimeoutOrNull(2_000L) { deepSeekPrices.prices() }.also {
                                if (it == null) Log.d(TAG, "DeepSeek \u4ef7\u76ee\u8868\u6682\u4e0d\u53ef\u7528")
                            }
                        } else null
                        usage.estimate(table)
                    }
                    r.event(c.tally.event(System.currentTimeMillis(), cost))
                    r.close()
                    if (BuildConfig.DEBUG) c.runStore?.mirrorToExternal(r.runId)
                }
                // \u6062\u590d\u629b\u9519\u4e5f\u8981\u64a4\u6389\u300c\u5728\u8dd1\u300d\u7684\u767b\u8bb0,\u5426\u5219\u8fd9\u4efd\u8bb0\u5f55\u6c38\u8fdc\u4e0d\u5f52\u6062\u590d\u5904\u7406
                try { c.mute?.restoreAll() } finally { recovery.endRun(key) }
                c.watcher?.close()
            } finally {
                try { c.resources.close() } finally { c.smsLogin?.close() }
            }
        }
        phone = null
        // \u5c4f\u91ca\u653e\u540e\u3001\u5bf9\u5916\u62a5\u7ed3\u675f\u524d\u6e05\u6389:\u754c\u9762\u770b\u5230\u4efb\u52a1\u7ed3\u675f\u65f6\u5df2\u7ecf\u6ca1\u6709\u5c4f\u4e86
        runState._displayId.value = -1
        runState._pipInput.value = null
        runState._pipSoundOn.value = false
        runState._appShown.value = false
        if (c.connection != null) phoneServices.sharedShell.release()
        // \u8fd9\u6b21\u8fd0\u884c\u89e3\u9501\u8fc7\u624b\u673a\u624d\u6302\u7740\u56de\u9501\u4e49\u52a1;\u8fd8\u6709\u522b\u7684\u4efb\u52a1\u5728\u8dd1\u5c31\u7b49,\u90fd\u7ed3\u675f\u4e86\u5728\u8fd9\u91cc\u9501\u56de\u53bb(\u6ca1\u6709\u4e49\u52a1\u65f6\u7acb\u5373\u8fd4\u56de)
        withContext(Dispatchers.Main + NonCancellable) { service.finishTaskRelock(this@TaskRun) }
    }

    suspend fun execute(priorTurns: List<Turn>): TaskState {
        // \u6bcf\u6b21\u542f\u52a8\uff08UI\u3001\u5b9a\u65f6\u3001\u6e20\u9053\u90fd\u4e00\u6837\uff09\u91cd\u8bfb\u6240\u5c5e\u5bf9\u8bdd\uff1b\u6b64\u540e\u6574\u6b21\u8fd0\u884c\u53ea\u7528\u8fd9\u4e00\u4efd\u4e0d\u53ef\u53d8\u8def\u7531\u3002
        val choice = withContext(Dispatchers.IO) {
            runCatching { ConversationStore.shared(service).settings(conversationId).main }.getOrNull()
        }
        val snapshot = env.modelSnapshot(service, session, choice).also { modelSnapshot = it }
        noticeTainted = NoticeTurn.tainted(priorTurns)
        phone = null
        val a = RunAssembly(
            traces = (service.application as OrbitApp).detailedTraces,
            // \u6574\u4e2a\u8fd0\u884c\u5171\u7528\u4e00\u4efd\u5df2\u62a5\u544a Token \u9884\u7b97\uff1b\u5b50\u4efb\u52a1\u6cbf\u7528\u534f\u7a0b\u4e0a\u4e0b\u6587\u91cc\u7684\u8fd9\u4efd\uff0c\u4e0d\u53e6\u5f00\u989d\u5ea6\u3002
            tokenBudget = if (conditionCheck) null else FeatureFlags.get(service).taskTokenBudget(),
            showCost = FeatureFlags.get(service).showTaskCost(),
            approvalControl = (service.application as OrbitApp).approvalControl,
            // \u4efb\u52a1\u671f\u95f4\u7684\u65c1\u8def\u534f\u7a0b(\u52a9\u624b\u8fde\u63a5\u72b6\u6001\u3001\u9759\u97f3\u4e0e\u632a\u8d70\u76d1\u89c6\u3001\u72b6\u6001\u53d1\u5e03),\u4efb\u52a1\u7ed3\u675f\u4e00\u5e76\u53d6\u6d88
            side = CoroutineScope(
                scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) +
                    CoroutineExceptionHandler { _, e -> Log.w(TAG, "task side job failed", e) },
            ),
        )
        sideScope = a.side
        try {
            // \u7528\u6237\u5728\u300c\u5e72\u6d3b\u65f6\u300d\u5173\u6389\u4e86\u5e38\u4eae\u5c31\u4e0d\u62ff\u5524\u9192\u9501;\u5f00\u8dd1\u5c31\u6309\u6b64\u523b\u7684\u72b6\u6001(\u51c6\u5907\u4e2d)\u62ff\u4e0a:
            // \u5f00\u6a21\u578b\u3001\u8bfb\u77e5\u8bc6\u3001\u9009\u8def\u7ebf\u3001\u5224\u65ad\u610f\u56fe\u8fd9\u4e9b\u7b2c\u4e00\u6b65\u4e4b\u524d\u7684\u51c6\u5907\u548c\u63a8\u7406\u671f\u95f4\u5c4f\u5e55\u4e5f\u4e0d\u7184
            awake = if (FeatureFlags.get(service).keepScreenOn()) KeepAwake(service.wakeLock.lease(), a.side).also { it.onState(runState._state.value) } else null
            // \u524d\u4e00\u4e2a\u4efb\u52a1\u66ff\u8fd9\u4e2a\u62ff\u7740\u7684\u90a3\u4efd,\u81ea\u5df1\u7684\u62ff\u4e0a\u4e86\u5c31\u653e\u5f00
            wakeHandoff?.release()
            wakeHandoff = null
            val m = assembleModels(snapshot) ?: return TaskState.Failed(tr(R.string.fail_no_main_model), FailKind.Environment)
            val ph = assemblePhone(a)
            val taskGate = assembleGate(ph)
            val rec = assembleRecord(a)
            val mem = assembleMemory(m, ph)
            // \u7cfb\u7edf\u91cc\u6ca1\u6709 WebView \u65f6\u6ca1\u6709\u7f51\u9875\u5de5\u5177
            val web = assembleWeb(a, ph)
            if (conditionCheck && web == null) return TaskState.Failed(tr(R.string.fail_no_web), FailKind.Environment)
            lendPage(a, m, ph, web)
            val pr = assemblePrompt(a, priorTurns)
            val t = assembleTools(a, m, ph, mem, rec, pr, web)
            val agent = assembleAgent(a, m, ph, taskGate, mem, rec, pr, web, t, priorTurns)
            assembleTakeover(a, agent, ph, t)
            val end = withContext(a.tally) { agent.run(pr.runSpec, inbox) }
            resultReadyAtMs = SystemClock.elapsedRealtime()
            return end.also { manualControl.awaitAutomatic(); usedGroups = agent.usedGroups.toList() }.let(::localizeTaskFailure).let(::withRetestHint)
        } finally {
            cleanup(a)
        }
    }

    @Volatile internal var handoverRef: Takeover? = null
    @Volatile private var sideScope: CoroutineScope? = null

    /** \u4efb\u52a1\u6536\u5c3e\u540e\u5224\u7ed3\u5c40\u3001\u5b66\u4e1c\u897f\u8981\u7528\u7684;[execute] \u91cc\u586b\u4e0a\u3002 */
    @Volatile internal var kit: LearnKit? = null

    /** \u505c\u4e0b\u65f6\u6b63\u5728\u5199\u7684\u90a3\u6bb5\u5b57(\u6a21\u578b\u8bf7\u6c42\u5df2\u6d41\u51fa\u7684\u53ef\u89c1\u6587\u5b57);\u6536\u5c3e\u524d\u53d6,\u6536\u5c3e\u540e\u72b6\u6001\u5c31\u6362\u6210\u7ec8\u6001\u4e86\u3002 */
    fun draftText(): String? = runState.draftText()

    /** \u505c\u6b62\u540e\u6709\u6ca1\u6709\u53ef\u4ea4\u4ee3\u7684:\u505a\u8fc7\u81f3\u5c11\u4e00\u4ef6\u4e8b,\u6216\u505c\u4e0b\u65f6\u5df2\u7ecf\u5199\u51fa\u4e86\u5b57\u3002 */
    fun hasStopMaterial(draft: String?): Boolean = runState.hasStopMaterial(draft)

    /** \u771f\u6b63\u5931\u8d25\u540e\u7684\u65ad\u70b9\u4ea4\u4ee3:\u53ea\u6309\u8bb0\u5f55\u62fc,\u4e0d\u518d\u8bf7\u6a21\u578b,\u4e5f\u4e0d\u628a\u77ed\u5931\u8d25\u539f\u56e0\u6539\u5199\u6210\u6210\u529f\u3002 */
    suspend fun checkpointSummary(): String? = runTeardown.checkpointSummary()

    /**
     * \u7528\u6237\u505c\u6b62\u4e4b\u540e:\u6309\u8fd9\u6b21\u5df2\u7ecf\u505a\u4e86\u7684\u4e8b\u5199\u51e0\u884c\u4ea4\u4ee3(\u89c1 [StopSummary]),\u53ea\u8bfb\u8fd0\u884c\u8bb0\u5f55,\u4e0d\u518d\u64cd\u4f5c\u4efb\u4f55\u4e1c\u897f\u3002
     * \u8f7b\u91cf\u6a21\u578b\u4f18\u5148,\u6ca1\u914d\u7528\u4e3b\u6a21\u578b;\u6ca1\u6a21\u578b\u3001\u51fa\u9519\u3001\u8d85\u65f6\u5c31\u6309\u8bb0\u5f55\u76f4\u63a5\u62fc\u3002\u6ca1\u4ec0\u4e48\u53ef\u4ea4\u4ee3\u7684\u4e3a null\u3002
     */
    suspend fun stopSummary(draft: String?): String? = runTeardown.stopSummary(draft)

    /**
     * \u7ed3\u679c\u4ea4\u7ed9\u7528\u6237\u4e4b\u540e\u8c03\u7528(\u4e0d\u62d6\u6162\u3001\u4e0d\u6539\u4ea4\u51fa\u7684\u56de\u7b54):\u56de\u7b54\u6309\u7528\u6237\u7684\u8981\u6c42\u5224\u7ed3\u5c40([OutcomeJudge],\u8f7b\u91cf\u6a21\u578b\u4f18\u5148),
     * \u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u548c\u8fd9\u4e00\u8f6e\u5bf9\u8bdd;\u53ea\u6709\u529e\u6210\u7684([LearnGate])\u624d\u8bb0\u8def\u7ebf\u3001\u7ed9\u56de\u653e\u7684\u8def\u7ebf\u8bb0\u6210\u529f\u3002
     * \u653e\u5f03\u3001\u5931\u8d25\u3001\u53d6\u6d88\u7684\u4e0d\u5224(\u7ed3\u5c40\u5df2\u7ecf\u6e05\u695a),\u8fd4\u56de null;\u5224\u4e0d\u6210\u662f [RunOutcome.Unknown]\u3002
     */
    suspend fun settleOutcome(end: TaskState, conversations: ConversationStore): JudgedOutcome? = runTeardown.settleOutcome(end, conversations)

    /**
     * \u7ed3\u679c\u901a\u77e5\u53d1\u51fa\u4e4b\u540e\u8c03\u7528:\u8bb0\u4e0b\u7528\u5230\u7684\u4e2a\u4eba\u6280\u80fd\u7684\u7ed3\u679c\u3001\u63d0\u53d6\u8bb0\u5fc6\u3001\u8d77\u8349\u6280\u80fd,\u63d0\u793a\u6302\u5230\u8fd9\u4e00\u8f6e\u7684\u7ed3\u679c\u5361\u7247\u4e0a\u5e76\u5b58\u8fdb\u5bf9\u8bdd\u3002
     * \u5728\u8fdb\u7a0b\u7ea7\u7684\u4f5c\u7528\u57df\u91cc\u8dd1,\u670d\u52a1\u9000\u51fa\u4e5f\u4e0d\u4e2d\u65ad\u3002
     */
    /** \u5f00\u5de5\u65f6\u8fd9\u6bb5\u5bf9\u8bdd\u91cc\u6709\u6ca1\u6709\u901a\u77e5\u63d0\u9192(\u89c1 [NoticeTurn]);[execute] \u4e00\u5f00\u59cb\u6309\u5b58\u7740\u7684\u5168\u90e8\u8f6e\u6b21\u5b9a\u3002 */
    @Volatile internal var noticeTainted = false

    suspend fun learnAfter(end: TaskState, outcome: RunOutcome?, conversations: ConversationStore) = runTeardown.learnAfter(end, outcome, conversations)

    private fun videoStageText(stage: com.orbit.assistant.core.model.VideoJobStage): Int = when (stage) {
        com.orbit.assistant.core.model.VideoJobStage.Submitted -> R.string.task_video_submitted
        com.orbit.assistant.core.model.VideoJobStage.Queued -> R.string.task_video_queued
        com.orbit.assistant.core.model.VideoJobStage.Running -> R.string.task_video_running
    }

    /** \u540e\u53f0\u4e00\u6b65\u7684\u8bf4\u660e\u5199\u5230\u4efb\u52a1\u5361\u7247\u4e0a(\u5f53\u524d\u8fd9\u4e00\u6b65\u7684 note);\u4e0d\u5728\u5e72\u6d3b(\u5df2\u6682\u505c/\u7ed3\u675f)\u65f6\u4e0d\u52a8\u3002 */
    private fun statusNote(text: String) {
        val s = state.value as? TaskState.Running ?: return
        publish(s.copy(note = text))
    }

    internal fun publish(state: TaskState) {
        // \u88ab\u632a\u8d70\u540e\u5230 gate \u62e6\u4e0b\u4e4b\u524d,\u5faa\u73af\u53ef\u80fd\u8fd8\u5728\u63a8\u7406:\u5bf9\u5916\u5148\u663e\u793a\u6682\u505c
        // \u5faa\u73af\u81ea\u5df1\u62a5\u7684\u7ec8\u6001\u4e0d\u5f80\u5916\u53d1:\u7ec8\u6001\u53ea\u7531 [end] \u5728\u8bb0\u597d\u8fd0\u884c\u7f16\u53f7\u4e4b\u540e\u5199,\u5426\u5219\u754c\u9762\u5148\u6536\u5230\u7ed3\u675f\u3001\u62ff\u4e0d\u5230\u7f16\u53f7
        if (!TaskService.loopMayPublish(state)) return
        val shown = when {
            state is TaskState.Running && manualControl.state.value in setOf(com.orbit.assistant.core.run.ManualControl.State.Requesting, com.orbit.assistant.core.run.ManualControl.State.Manual) ->
                TaskState.Held(TaskGate.paused(tr(R.string.gate_user_on_page)))
            state is TaskState.Running && gate?.movedAwayPending == true -> TaskState.Held(TaskGate.paused(TaskGate.MOVED_AWAY))
            // \u7528\u6237\u5728\u501f\u51fa\u7684\u9875\u9762\u4e0a\u64cd\u4f5c:\u5230\u5173\u5361\u4e4b\u524d\u4e5f\u5148\u663e\u793a\u6682\u505c
            state is TaskState.Running && gate?.userOnPagePending == true -> TaskState.Held(TaskGate.paused(TaskGate.USER_ON_PAGE))
            else -> state
        }
        synchronized(runState.publishLock) {
            if (runState.ended) return
            runState.setState(shown)
            awake?.onState(state)
        }
        service.refreshNotifications(this)
    }

    /** \u7f51\u9875\u63a5\u7ba1\u754c\u9762\u9876\u90e8\u7684\u8bf4\u660e:\u63a5\u7ba1\u539f\u56e0\u7684\u8bdd,\u4ed8\u6b3e\u65f6\u518d\u5e26\u4e0a\u5546\u54c1\u3001\u91d1\u989d\u3001\u5730\u5740\u3002 */
    internal fun takeoverMessage(state: TaskState): String? = runControl.takeoverMessage(state)

    internal companion object {
        /** \u7f51\u9875\u754c\u9762\u65f6\u753b\u4e2d\u753b\u53d6\u753b\u9762\u7684\u95f4\u9694\u3002 */
        const val WEB_FRAME_MS = 500L
        const val SHELL_WAIT_MS = 15_000L
        const val DISPLAY_RETRY_MS = 1_000L
        val WAITING_DISPLAY: String get() = tr(R.string.task_waiting_display)
        const val A11Y_WAIT_MS = 5_000L
        val NO_PHONE_HELPER: String get() = tr(R.string.task_no_phone_helper)
        val NO_PHONE_HELPER_USB: String get() = tr(R.string.task_no_phone_helper_usb)
        val NO_PHONE_HELPER_SHIZUKU: String get() = tr(R.string.task_no_phone_helper_shizuku)
        const val TAG = "OrbitTask"
    }
}
