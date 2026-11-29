package com.orbit.assistant.task

import com.orbit.assistant.i18n.tr
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.orbit.assistant.core.action.ConfirmChoice
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.SendOutcome
import com.orbit.assistant.core.run.ChannelInteraction
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.OrbitPause
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.ui.MainActivity
import com.orbit.assistant.settings.ui.StatusCopy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.time.LocalTime
import com.orbit.assistant.core.cap.web.KeptPageClose

/**
 * \u8fd9\u6761\u901a\u77e5\u7167\u53d1\u3001\u7167\u8fdb\u901a\u77e5\u680f,\u4f46\u4e0d\u54cd\u3001\u4e0d\u632f\u3001\u4e0d\u5f39\u6a2a\u5e45:\u7528\u7cfb\u7edf\u7684\u5206\u7ec4\u63d0\u9192\u89c4\u5219(\u53ea\u8ba9\u7ec4\u6458\u8981\u63d0\u9192,\u8fd9\u6761\u662f\u7ec4\u91cc\u7684\u666e\u901a\u901a\u77e5,
 * \u7ec4\u91cc\u6ca1\u6709\u6458\u8981),\u548c\u7cfb\u7edf\u81ea\u5df1\u7684\u300c\u9759\u97f3\u901a\u77e5\u300d\u662f\u540c\u4e00\u4e2a\u505a\u6cd5;\u4e0d\u6362\u9891\u9053\u3001\u4e0d\u65b0\u5efa\u9891\u9053\u3002\u5b89\u5353 8 \u8d77\u90fd\u6709,Orbit \u652f\u6301\u7684\u7cfb\u7edf\u90fd\u80fd\u7528\u3002
 */
internal fun Notification.Builder.alertQuietly(): Notification.Builder =
    setGroup(QUIET_GROUP).setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)

internal fun Notification.Builder.applyScheduledQuietHours(context: Context): Notification.Builder =
    if (FeatureFlags.get(context).scheduledQuietHours().isQuietAt(LocalTime.now())) alertQuietly() else this

private const val QUIET_GROUP = "com.orbit.assistant.quiet"

/**
 * \u524d\u53f0\u670d\u52a1:\u5728 Agent \u865a\u62df\u5c4f\u4e0a\u8dd1\u4efb\u52a1,\u5355\u4e2a\u4efb\u52a1\u7684\u72b6\u6001\u4e0e\u6267\u884c\u5728 [TaskRun],\u8fd0\u884c\u4e2d\u7684\u4efb\u52a1\u767b\u8bb0\u5728 [TaskRegistry]\u3002
 * \u5f00\u5173 parallelTasks \u5173\u7740\u65f6\u540c\u4e00\u65f6\u95f4\u53ea\u8dd1\u4e00\u4e2a,\u522b\u7684\u5bf9\u8bdd\u4ea4\u6765\u7684\u4efb\u52a1\u6392\u5728\u540e\u9762(\u4e0d\u8bba\u4ece\u54ea\u91cc\u4ea4\u6765,\u90fd\u4e0d\u4e22);
 * \u6253\u5f00\u65f6\u4e0d\u540c\u5bf9\u8bdd\u7684\u4efb\u52a1\u53ef\u4ee5\u540c\u65f6\u8dd1,\u5404\u5360\u4e00\u5757\u865a\u62df\u5c4f,\u4e0a\u9650\u89c1 [ParallelCapability],\u8d85\u51fa\u7684\u6392\u961f\u3002
 * \u6bcf\u4e2a\u4efb\u52a1\u5404\u6709\u4e00\u7ec4\u901a\u77e5(\u7f16\u53f7\u4e0e\u6309\u94ae\u8bf7\u6c42\u7801\u6309 [TaskRun.slot] \u5206\u5f00,\u6309\u94ae\u5e26\u7740\u5bf9\u8bdd\u7f16\u53f7),
 * \u524d\u53f0\u5e38\u9a7b\u901a\u77e5\u662f\u5176\u4e2d\u4e00\u4e2a\u4efb\u52a1\u7684\u8fdb\u5ea6\u901a\u77e5,\u540c\u65f6\u6709\u51e0\u4e2a\u4efb\u52a1\u65f6\u6ce8\u660e\u300cn \u4e2a\u4efb\u52a1\u8fdb\u884c\u4e2d\u300d\u3002
 * \u4efb\u52a1\u5728\u8dd1\u65f6\u5c4f\u5e55\u5e38\u4eae([KeepAwake],\u4e0d\u6539\u7cfb\u7edf\u8bbe\u7f6e\u548c\u4eae\u5ea6);\u4efb\u52a1\u671f\u95f4\u76ee\u6807 App \u9759\u97f3(\u539f\u6a21\u5f0f\u6301\u4e45\u5316,\u5f02\u5e38\u9000\u51fa\u540e\u4e0b\u6b21\u542f\u52a8\u6062\u590d),
 * AgentLoop \u7684 gate \u7531 [TaskGate] \u5b9e\u73b0:\u7184\u5c4f/\u9501\u5c4f\u7b49\u5f85\u89e3\u9501,App \u88ab\u632a\u5230\u4e3b\u5c4f\u6216\u624b\u673a\u64cd\u4f5c\u52a9\u624b\u65ad\u5f00\u5219\u6682\u505c\u5230\u7528\u6237\u70b9\u300c\u7ee7\u7eed\u300d\u3002
 * Agent \u8bf7\u6c42\u63a5\u7ba1\u6216\u63d0\u95ee\u65f6\u53e6\u53d1\u4e00\u6761\u9192\u76ee\u7684\u901a\u77e5,\u63a5\u7ba1\u6d41\u7a0b\u89c1 [Takeover]\u3002
 *
 * \u524d\u53f0\u670d\u52a1\u7c7b\u578b\u7528 specialUse:dataSync \u5728\u5b89\u5353 15 \u6709\u6bcf\u65e5 6 \u5c0f\u65f6\u4e0a\u9650\u4e14\u8bed\u4e49\u4e0d\u7b26;
 * specialUse \u6ca1\u6709\u8fd0\u884c\u65f6\u9650\u5236,\u53ea\u9700\u5728\u6e05\u5355\u91cc\u5199\u660e\u5b50\u7c7b\u578b\u3002
 */
class TaskService : Service() {
    internal val taskState: TaskCenterState get() = (application as com.orbit.assistant.OrbitApp).taskState
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** \u6700\u8fd1\u4e00\u6b21 start \u65f6\u8bfb\u5230\u7684\u5f00\u5173;\u5173\u7740\u65f6\u767b\u8bb0\u5904\u4e0a\u9650\u6052\u4e3a 1\u3002 */
    @Volatile internal var parallel = false
    internal val center by lazy {
        val app = application as com.orbit.assistant.OrbitApp
        val wsOf: (String) -> String = { id -> com.orbit.assistant.chat.WorkspaceResolver.resolveFor(app, id).wire }
        TaskCenter<TaskRun>(
            ::limit, { it.conversationId }, { it.key }, app.runStore,
            app.resources, app.followUpQueue,
            workspaceOf = { wsOf(it.conversationId) },
            resolveWorkspace = wsOf,
        ) { c, g ->
            TaskRun(c, g, this, scope, freeSlot(), parallel)
        }
    }
    internal val outbox get() = (application as com.orbit.assistant.OrbitApp).outbox
    internal val localChannel by lazy { localDeliveryChannel(scheduled = false) }
    internal val scheduledLocalChannel by lazy { localDeliveryChannel(scheduled = true) }

    /** \u524d\u53f0\u5e38\u9a7b\u901a\u77e5\u5c5e\u4e8e\u54ea\u4e2a\u4efb\u52a1;\u6536\u5c3e\u540e\u7559\u7740,\u76f4\u5230\u6362\u6210\u522b\u7684\u4efb\u52a1\u3002 */
    @Volatile internal var foreground: TaskRun? = null
    internal val notifyLock = Any()
    internal val workflowStarts = AtomicInteger()
    @Volatile internal var lastStartId = 0

    internal val clipLock get() = center.clipLock
    internal val takeoverQueue get() = center.takeoverQueue
    internal fun rememberRecord(run: TaskRun, recordId: String) = center.markRecord(run, recordId)
    /** \u51e0\u4e2a\u4efb\u52a1\u5171\u7528\u7684\u5c4f\u5e55\u5e38\u4eae\u9501\u3002 */
    internal val wakeLock by lazy { SharedWakeLock(ScreenWakeLock(this)) }
    /** \u51e0\u4e2a\u4efb\u52a1(\u548c\u6d3e\u53d1\u4e2d\u7684\u5de5\u4f5c\u6d41\u6b65\u9aa4)\u5171\u7528\u7684 CPU \u9501:\u7184\u5c4f\u3001Doze \u91cc\u4e5f\u63a5\u7740\u8dd1;\u5404\u6301\u4e00\u4efd,\u89c1 [KeepAwake]\u3002 */
    internal val cpuWake by lazy { SharedWakeLock(CpuWakeLock(this, "Orbit:run")) }

    internal fun reservePackage(pkg: String, runKey: String, stillUsed: () -> Boolean) = center.reserve(pkg, runKey, stillUsed)
    internal fun packageFree(pkg: String, runKey: String, stillUsed: () -> Boolean) = center.appFree(pkg, runKey, stillUsed)
    internal suspend fun awaitPackage(pkg: String, runKey: String, timeoutMs: Long, free: suspend () -> Boolean) =
        center.awaitApp(pkg, runKey, timeoutMs, free)

    internal fun interaction(threadId: String, source: ChannelPeer? = null): ChannelInteraction {
        val peer = source ?: ChannelPeer(LocalChannel.ID, "phone-owner", threadId)
        return ChannelInteraction(outbox, channelFor(peer), peer)
    }

    /** \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875(\u89c1 [com.orbit.assistant.cap.web.PageKeeper]):\u7559\u7740\u65f6\u670d\u52a1\u4e0d\u9000,\u524d\u53f0\u901a\u77e5\u6362\u6210\u5b83\u7684\u3002 */
    internal val keeper get() = (application as com.orbit.assistant.OrbitApp).pageKeeper

    internal fun otherRunHasDisplay(run: TaskRun) = center.running().any { it !== run && it.displayId.value >= 0 }
    internal fun hasActiveRuns() = center.running().isNotEmpty()
    internal fun hasQueuedRuns() = center.queued().isNotEmpty()

    // ---------- \u4efb\u52a1\u89e3\u9501\u624b\u673a\u540e\u7684\u81ea\u52a8\u56de\u9501 ----------

    /** \u56de\u9501\u4e49\u52a1:\u7559\u5230\u6700\u540e\u4e00\u4e2a\u5728\u8dd1\u6216\u6392\u961f\u7684\u4efb\u52a1\u7ed3\u675f;\u7cfb\u7edf\u786e\u8ba4\u5df2\u9501\u4e4b\u524d\u4e00\u76f4\u6302\u7740\u3002 */
    internal val taskRelock = TaskRelock()
    internal val relockMutex = Mutex()

    internal val pocketGuard by lazy { com.orbit.assistant.pocket.PocketGuardManager(this) }

    internal fun publishRuns() {
        val r = center.runs()
        pocketGuard.setTasksActive(center.running().isNotEmpty())
        taskState._runs.value = r
        taskState._activeConversations.value = r.map { it.conversationId }
    }

    internal fun id(base: Int, run: TaskRun) = base + SLOT_STRIDE * run.slot

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
        // \u7559\u7740\u7684\u90a3\u4e00\u9875\u53d8\u4e86:\u901a\u77e5\u8ddf\u7740\u6362;\u5173\u6389\u4e86\u800c\u6ca1\u6709\u4efb\u52a1\u65f6\u9000\u51fa\u524d\u53f0\u3001\u505c\u6389\u670d\u52a1
        // \u53ea\u8ddf\u300c\u7559\u7740 → \u6362\u4e86 / \u5173\u4e86\u300d:\u5f00\u5934\u90a3\u4e2a\u300c\u6ca1\u6709\u300d\u4e0d\u7b97,\u514d\u5f97\u548c\u6b63\u5728\u5f00\u59cb\u7684\u4efb\u52a1\u62a2\u7740\u505c\u670d\u52a1
        scope.launch {
            var had = false
            keeper.page.collect { p ->
                if (p == null && !had) return@collect
                had = p != null
                onKeptPage(p)
            }
        }
        // \u6ca1\u7ed3\u675f\u7684\u8fd0\u884c\u5728 App \u542f\u52a8\u65f6\u5c31\u5904\u7406\u8fc7\u4e86;\u8fd9\u91cc\u53ea\u8865\u4e00\u9053(\u8fdb\u7a0b\u91cc\u53ea\u505a\u4e00\u6b21),\u5e76\u628a\u6b64\u523b\u5728\u8dd1\u7684\u8fd0\u884c\u6392\u9664\u5728\u5916
        if (!FeatureFlags.get(this).quitRequested()) {
            (application as com.orbit.assistant.OrbitApp).runRecovery.recover(center.runs().map { RunId(it.key) }.toSet())
        }
    }

    internal fun waitKeyOf(intent: Intent) = intent.getIntExtra(EXTRA_WAIT_KEY, -1).takeIf { it >= 0 }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        // \u7cfb\u7edf\u91cd\u4ea4\u65e7\u542f\u52a8\u8bf7\u6c42\u3001\u901a\u77e5\u6309\u94ae\u6216\u5916\u90e8\u5165\u53e3\u90fd\u53ef\u80fd\u5728\u5b8c\u5168\u9000\u51fa\u540e\u5230\u8fd9\u91cc:\u4e0d\u5904\u7406\u52a8\u4f5c,\u4e5f\u4e0d\u8ba9\u670d\u52a1\u9a7b\u7559
        if (FeatureFlags.get(this).quitRequested()) {
            if (intent?.action == ACTION_START_TRIGGER) TriggerHandoffWake.release()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // \u901a\u77e5\u6309\u94ae\u5e26\u7740\u4efb\u52a1\u7f16\u53f7,\u53ea\u4f5c\u7528\u4e8e\u90a3\u4e2a\u4efb\u52a1(\u5b83\u5df2\u7ed3\u675f\u5c31\u4e0d\u8d77\u4f5c\u7528);\u5e94\u7528\u5185\u7684\u6309\u94ae\u4f5c\u7528\u4e8e\u663e\u793a\u4e2d\u7684\u4efb\u52a1
        val run = if (intent?.hasExtra(EXTRA_RUN) == true) intent.getStringExtra(EXTRA_RUN)?.let(center::byKey) else taskState.shownRun
        when (intent?.action) {
            ACTION_START -> begin(intent.getStringExtra(EXTRA_GOAL).orEmpty(), intent.getStringExtra(EXTRA_CONVERSATION),
                messageId = intent.getStringExtra(EXTRA_MESSAGE_ID), brief = intent.getStringExtra(EXTRA_BRIEF))
            ACTION_ENQUEUE_FOLLOWUP -> {
                val thread = intent.getStringExtra(EXTRA_CONVERSATION)
                val text = intent.getStringExtra(EXTRA_GOAL).orEmpty()
                val id = intent.getStringExtra(EXTRA_MESSAGE_ID) ?: java.util.UUID.randomUUID().toString()
                val source = QueuedSource.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_SOURCE) }
                    ?: QueuedSource.Explicit
                if (thread != null && text.isNotBlank()) queueFollowUp(thread, text, id, source)
            }
            ACTION_DRAIN_FOLLOWUPS -> drainReady(intent.getStringExtra(EXTRA_CONVERSATION))
            // \u5f00\u8dd1\u7684\u4efb\u52a1\u5f53\u573a\u62ff\u4e0a\u81ea\u5df1\u90a3\u4efd CPU \u9501([launch]);\u6392\u961f\u3001\u56e0\u6682\u505c\u4e0d\u5f00\u7684\u4e5f\u5230\u6b64\u4e3a\u6b62:\u6d3e\u53d1\u65f6\u6491\u7740\u7684\u90a3\u628a\u90fd\u53ef\u4ee5\u653e\u5f00
            ACTION_START_TRIGGER -> try {
                begin(intent.getStringExtra(EXTRA_GOAL).orEmpty(), intent.getStringExtra(EXTRA_CONVERSATION),
                    provenance = RunProvenance(RunOrigin.Trigger, Attendance.Unattended),
                    triggerKey = intent.getStringExtra(EXTRA_TRIGGER_KEY),
                    triggerActionGoal = intent.getStringExtra(EXTRA_TRIGGER_ACTION),
                    triggerThreadId = intent.getStringExtra(EXTRA_TRIGGER_THREAD),
                    triggerCondition = intent.getStringExtra(EXTRA_TRIGGER_CONDITION))
            } finally { TriggerHandoffWake.release() }
            ACTION_START_WORKFLOW -> {
                workflowStarts.incrementAndGet()
                keepForeground()
                // \u8ba4\u9886\u6b65\u9aa4\u5230\u4ea4\u7ed9\u4efb\u52a1\u4e4b\u95f4\u7184\u5c4f\u4e5f\u4e0d\u7761\u8fc7\u53bb;\u6b65\u9aa4\u5f00\u8dd1\u540e\u7531\u4efb\u52a1\u81ea\u5df1\u90a3\u4efd\u63a5\u7740\u6491
                val cpu = cpuWake.lease().also { it.acquire() }
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    val workflows = (application as com.orbit.assistant.OrbitApp).workflows
                    val attemptId = intent.getStringExtra(EXTRA_WORKFLOW_ATTEMPT).orEmpty()
                    try {
                        val dispatch = withContext(Dispatchers.IO) {
                            workflows.store.claim(attemptId)?.also {
                                ConversationStore.shared(this@TaskService).setTitle(it.conversationId, it.step.title)
                            }
                        }
                        if (dispatch != null) {
                            if (teachingBlocks()) withContext(Dispatchers.IO) { workflows.complete(attemptId, false, "", "start_failed") }
                            else withContext(Dispatchers.Main) {
                                begin(getString(R.string.workflow_step_prompt, dispatch.step.instruction, dispatch.input, dispatch.previous),
                                    dispatch.conversationId, workflowAttemptId = dispatch.attemptId)
                            }
                        }
                    } catch (e: CancellationException) {
                        (application as com.orbit.assistant.OrbitApp).workflowInterrupted(attemptId)
                        throw e
                    } catch (e: Exception) {
                        withContext(Dispatchers.IO) { workflows.complete(attemptId, false, "", "start_failed") }
                    } finally {
                        cpu.release()
                        if (workflowStarts.decrementAndGet() == 0 && !taskState._busy.value && keeper.page.value == null) stopSelf(lastStartId)
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_START_MCP -> intent.getStringExtra(EXTRA_MCP_ID)?.let { id ->
                if ((application as com.orbit.assistant.OrbitApp).remoteTasks.claimStart(id)) {
                    begin(intent.getStringExtra(EXTRA_GOAL).orEmpty(), intent.getStringExtra(EXTRA_CONVERSATION),
                        provenance = RunProvenance(RunOrigin.Mcp,
                            Attendance.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_ATTENDANCE) } ?: Attendance.Unattended),
                        mcpExternalId = id)
                }
            }
            ACTION_START_CHANNEL -> {
                val peer = ChannelPeer(intent.getStringExtra(EXTRA_CHANNEL_ID).orEmpty(),
                    intent.getStringExtra(EXTRA_PEER_ID).orEmpty(), intent.getStringExtra(EXTRA_CONVERSATION).orEmpty())
                begin(intent.getStringExtra(EXTRA_GOAL).orEmpty(), peer.threadId,
                    provenance = RunProvenance(RunOrigin.Channel, Attendance.Reachable),
                    channelPeer = peer, channelMessageId = intent.getStringExtra(EXTRA_CHANNEL_MESSAGE_ID))
            }
            ACTION_CANCEL_MCP -> intent.getStringExtra(EXTRA_MCP_ID)?.let { id -> center.runs().firstOrNull { it.mcpExternalId == id } }
                ?.let { r -> if (center.cancelIfQueued(r)) cancelQueued(r) else r.cancel() }
            ACTION_CANCEL -> if (run != null && center.cancelIfQueued(run)) cancelQueued(run) else run?.cancel()
            ACTION_PAUSE_ALL -> stopForPause()
            ACTION_RESUME -> run?.resume()
            ACTION_TAKE_OVER -> run?.takeOver(waitKeyOf(intent))
            ACTION_HAND_BACK -> run?.handBack(waitKeyOf(intent))
            ACTION_FINISHED_MYSELF -> run?.finishedMyself(waitKeyOf(intent))
            ACTION_SKIP -> run?.skip(waitKeyOf(intent))
            ACTION_PUT_ASIDE -> run?.putAside(waitKeyOf(intent))
            ACTION_ANSWER -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString()
                    ?: intent.getStringExtra(EXTRA_ANSWER)
                if (!text.isNullOrBlank()) run?.answer(text.trim(), ::answerTooLate)
            }
            ACTION_CLOSE_KEPT_PAGE -> keeper.close(KeptPageClose.User)
            ACTION_APPROVE, ACTION_DECLINE -> {
                val key = if (intent.hasExtra(ConfirmationNotifier.EXTRA_REQUEST)) intent.getIntExtra(ConfirmationNotifier.EXTRA_REQUEST, 0) else null
                run?.confirm(if (intent.action == ACTION_APPROVE) ConfirmChoice.Once else ConfirmChoice.Deny, key)
            }
        }
        if (workflowStarts.get() == 0 && !taskState._busy.value && keeper.page.value == null) stopSelf(startId)
        return START_NOT_STICKY
    }

    /**
     * \u6309\u6b64\u523b\u7684\u72b6\u6001\u91cd\u753b\u901a\u77e5\u3002\u591a\u4e2a\u534f\u7a0b\u90fd\u4f1a\u8c03\u7528,\u4e32\u884c\u5e76\u5728\u9501\u5185\u53d6\u6700\u65b0\u72b6\u6001:
     * \u5426\u5219\u62ff\u7740\u65e7\u72b6\u6001\u7684\u4e00\u65b9\u53ef\u80fd\u5728\u65b0\u72b6\u6001\u64a4\u6389\u901a\u77e5\u4e4b\u540e\u53c8\u628a\u5b83\u53d1\u51fa\u6765\u3002
     */
    internal fun refreshNotifications(run: TaskRun) {
        synchronized(notifyLock) {
            val shown = run.shownState() ?: return
            if (!shown.isActive() || center.isQueued(run)) return
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(id(ID_PROGRESS, run), progressNotification(run, shown))
            val attention = attentionNotification(run, shown)
            if (attention != null) nm.notify(id(ID_ATTENTION, run), attention) else nm.cancel(id(ID_ATTENTION, run))
        }
    }

    override fun onDestroy() {
        pocketGuard.close()
        TriggerHandoffWake.release()
        scope.cancel()
        // \u670d\u52a1\u6ca1\u4e86\u5c31\u6491\u4e0d\u4f4f\u8fdb\u7a0b:\u7559\u7740\u7684\u90a3\u4e00\u9875\u5982\u5b9e\u5173\u6389,\u5bf9\u8bdd\u91cc\u8bb0\u4e0b
        keeper.close(KeptPageClose.AppExit)
        getSystemService(NotificationManager::class.java).cancel(ID_KEPT)
        if (center.runs().isNotEmpty()) {
            // \u6807\u4e2d\u65ad\u540e\u5f53\u573a\u5584\u540e(\u5b9a\u65f6\u7a97\u53e3\u3001\u8865\u9001\u3001\u544a\u77e5\u3001\u5199\u8fdb\u5bf9\u8bdd):\u8fdb\u7a0b\u8fd8\u5728,\u4e0d\u7b49\u4e0b\u6b21\u542f\u52a8;\u7528 App \u7ea7\u4f5c\u7528\u57df,\u670d\u52a1\u6ca1\u4e86\u4e5f\u505a\u5b8c
            center.store.interruptUnfinished()
            val app = application as com.orbit.assistant.OrbitApp
            center.runs().forEach { r -> r.workflowAttemptId?.let(app::workflowInterrupted) }
            center.runs().forEach { r -> r.mcpExternalId?.let { app.remoteTasks.ended(it, TaskState.Failed(tr(R.string.task_interrupted), FailKind.Interrupted), r.steers.value, r.runId.value, r.sharedFiles.value) } }
            (application as com.orbit.assistant.OrbitApp).runRecovery.settleInterrupted()
            taskState._state.value = TaskState.Failed(tr(R.string.task_interrupted), FailKind.Interrupted)
            taskState._runs.value = emptyList()
            taskState._activeConversations.value = emptyList()
            taskState.shownRun = null
        }
        taskState._busy.value = false // \u6536\u5c3e\u88ab\u53d6\u6d88\u65f6\u4e5f\u4e0d\u80fd\u4e00\u76f4\u6321\u7740\u65b0\u4efb\u52a1
        runCatching { TriggerRuntime.recoverAfterServiceStop(this) }
            .onFailure { Log.w(TAG, "could not recover trigger windows after service stop", it) }
        super.onDestroy()
    }

    companion object {
        /** \u5efa\u901a\u77e5\u9891\u9053;\u91cd\u590d\u5efa\u6ca1\u6709\u526f\u4f5c\u7528\u3002App \u542f\u52a8\u65f6\u7684\u6062\u590d\u4e5f\u8981\u7528,\u6240\u4ee5\u4e0d\u4f9d\u8d56\u670d\u52a1\u5b9e\u4f8b\u3002 */
        internal fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val names = mapOf(CHANNEL_PROGRESS to tr(R.string.channel_progress), CHANNEL_RESULT to tr(R.string.channel_result), CHANNEL_ATTENTION to tr(R.string.channel_attention))
            // \u65e7\u7684\u7ed3\u679c\u9891\u9053\u5efa\u6210\u4e86\u8f83\u4f4e\u7ea7\u522b,App \u8c03\u4e0d\u9ad8;\u6362\u65b0 id,\u65e7\u7684\u5220\u6389\u514d\u5f97\u8bbe\u7f6e\u91cc\u591a\u4e00\u9879
            nm.deleteNotificationChannel(OLD_CHANNEL_RESULT)
            CHANNEL_IMPORTANCE.forEach { (id, importance) -> nm.createNotificationChannel(NotificationChannel(id, names.getValue(id), importance)) }
        }

        internal fun openApp(context: Context, threadId: String? = null): PendingIntent = PendingIntent.getActivity(
            context, threadId?.hashCode() ?: 0, openAppIntent(context, threadId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** \u6253\u5f00 Orbit;\u7ed9\u4e86 [threadId] \u65f6\u76f4\u63a5\u5230\u90a3\u4e2a\u5bf9\u8bdd\u3002\u901a\u77e5\u548c\u60ac\u6d6e\u80f6\u56ca\u5171\u7528\u3002 */
        internal fun openAppIntent(context: Context, threadId: String? = null): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (threadId != null) setIdentifier(threadId).putExtra(MainActivity.EXTRA_OPEN_CONVERSATION, threadId) }

        /** \u5e76\u884c\u65f6\u7ed3\u679c\u901a\u77e5\u7684\u4e0b\u4e00\u4e2a\u7f16\u53f7(\u5faa\u73af\u4f7f\u7528)\u3002 */
        internal fun nextResultId() = ID_RESULT_FIRST + resultCount.getAndIncrement() % RESULT_IDS

        /**
         * \u7ed3\u679c\u4e0e\u63d0\u793a\u53d1\u6210\u901a\u77e5(\u670d\u52a1\u91cc\u7684\u4e0e App \u542f\u52a8\u65f6\u6062\u590d\u7528\u7684\u5171\u7528);[resultId] \u662f\u7ed3\u679c\u901a\u77e5\u7684\u7f16\u53f7\u3002
         * [ownResult] \u4e3a false \u65f6\u7ed3\u679c\u4e0d\u53d1\u901a\u77e5:\u524d\u53f0\u6b63\u8ddf\u7740\u8fd9\u6b21\u8fd0\u884c,\u7531\u5b83\u6c47\u62a5(\u89c1 [ownResultNotice])\u3002
         */
        internal fun notifyDelivery(context: Context, delivery: Delivery, resultId: Int, scheduled: Boolean = false, ownResult: Boolean = true): SendOutcome {
            val nm = context.getSystemService(NotificationManager::class.java)
            when (delivery) {
                // Orbit \u5728\u524d\u53f0(\u7528\u6237\u6b63\u770b\u7740\u804a\u5929\u9875)\u65f6\u4e0d\u5f39\u4efb\u52a1\u5b8c\u6210\u901a\u77e5,\u7ed3\u679c\u53ea\u5728\u5e94\u7528\u5185\u5c55\u793a;\u5207\u5230\u522b\u7684 App \u624d\u4fdd\u7559\u901a\u77e5(#731)\u3002
                is Delivery.Result -> if (!MainActivity.foreground && ownResult) nm.notify(resultId, Notification.Builder(context, CHANNEL_RESULT)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(delivery.title)
                    .setContentText(delivery.text)
                    .setStyle(Notification.BigTextStyle().bigText(delivery.text))
                    .setContentIntent(openApp(context, delivery.threadId))
                    .setAutoCancel(true)
                    .apply { if (scheduled) applyScheduledQuietHours(context) }
                    .build())
                is Delivery.Notice -> nm.notify(nextResultId(), Notification.Builder(context, CHANNEL_RESULT)
                    .setSmallIcon(R.drawable.ic_notification).setContentTitle("Orbit")
                    .setContentText(delivery.text).setContentIntent(openApp(context, delivery.threadId)).setAutoCancel(true)
                    .apply { if (scheduled) applyScheduledQuietHours(context) }
                    .build())
                is Delivery.Ask, is Delivery.Progress, is Delivery.Image -> {}
            }
            return SendOutcome.Delivered
        }

        /** \u8ffd\u95ee\u7b49\u56de\u7b54\u7684\u65f6\u9650:\u4ea4\u7ed9 AgentLoop,\u901a\u77e5\u548c\u5361\u7247\u4e0a\u5199\u7684\u5206\u949f\u6570\u4e5f\u4ece\u8fd9\u91cc\u6765\u3002 */
        const val INPUT_TIMEOUT_MS = AgentLoop.DEFAULT_INPUT_TIMEOUT_MS
        const val INPUT_TIMEOUT_MINUTES = INPUT_TIMEOUT_MS / 60_000
        const val ACTION_START = "com.orbit.assistant.task.START"
        const val ACTION_ENQUEUE_FOLLOWUP = "com.orbit.assistant.task.ENQUEUE_FOLLOWUP"
        const val ACTION_DRAIN_FOLLOWUPS = "com.orbit.assistant.task.DRAIN_FOLLOWUPS"
        const val ACTION_START_TRIGGER = "com.orbit.assistant.task.START_TRIGGER"
        internal const val ACTION_START_WORKFLOW = "com.orbit.assistant.task.START_WORKFLOW"
        internal const val EXTRA_WORKFLOW_ATTEMPT = "workflow_attempt"
        const val ACTION_START_MCP = "com.orbit.assistant.task.START_MCP"
        const val ACTION_START_CHANNEL = "com.orbit.assistant.task.START_CHANNEL"
        const val ACTION_CANCEL_MCP = "com.orbit.assistant.task.CANCEL_MCP"
        const val ACTION_CANCEL = "com.orbit.assistant.task.CANCEL"
        internal const val ACTION_PAUSE_ALL = "com.orbit.assistant.task.PAUSE_ALL"
        const val ACTION_RESUME = "com.orbit.assistant.task.RESUME"
        const val ACTION_TAKE_OVER = "com.orbit.assistant.task.TAKE_OVER"
        const val ACTION_HAND_BACK = "com.orbit.assistant.task.HAND_BACK"
        const val ACTION_FINISHED_MYSELF = "com.orbit.assistant.task.FINISHED_MYSELF"
        const val ACTION_SKIP = "com.orbit.assistant.task.SKIP"
        /** \u7f51\u9875\u63a5\u7ba1\u754c\u9762\u6309\u4e86\u7cfb\u7edf\u8fd4\u56de\u952e:\u5148\u653e\u7740,\u56de\u5230\u7b49\u5f85\u63a5\u7ba1\u3002 */
        const val ACTION_PUT_ASIDE = "com.orbit.assistant.task.PUT_ASIDE"
        /** \u63a5\u7ba1\u901a\u77e5\u6309\u94ae\u5e26\u7684\u300c\u7b2c\u51e0\u6b21\u7b49\u5f85\u300d,\u89c1 [Takeover.waitKey]\u3002 */
        const val EXTRA_WAIT_KEY = "com.orbit.assistant.task.WAIT_KEY"
        const val ACTION_ANSWER = "com.orbit.assistant.task.ANSWER"
        const val ACTION_APPROVE = "com.orbit.assistant.task.APPROVE"
        /** \u5173\u6389\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875(\u901a\u77e5\u4e0a\u7684\u6309\u94ae)\u3002 */
        const val ACTION_CLOSE_KEPT_PAGE = "com.orbit.assistant.task.CLOSE_KEPT_PAGE"
        const val ACTION_DECLINE = "com.orbit.assistant.task.DECLINE"
        /** \u5b9a\u65f6\u4efb\u52a1\u8fde\u7740\u5931\u8d25\u5230\u8fd9\u4e48\u591a\u6b21(\u542b\u8fd9\u6b21)\u8d77,\u7ed3\u679c\u901a\u77e5\u91cc\u5199\u660e\u8fde\u7eed\u5931\u8d25\u3002 */
        internal const val FAILURE_STREAK_NOTICE = 3
        internal const val EXTRA_GOAL = "goal"
        internal const val EXTRA_MESSAGE_ID = "message_id"
        internal const val EXTRA_BRIEF = "brief"
        internal const val EXTRA_SOURCE = "source"
        internal const val EXTRA_CONVERSATION = "conversation"
        internal const val EXTRA_TRIGGER_KEY = "trigger_key"
        internal const val EXTRA_TRIGGER_ACTION = "trigger_action"
        internal const val EXTRA_TRIGGER_THREAD = "trigger_thread"
        internal const val EXTRA_TRIGGER_CONDITION = "trigger_condition"
        internal const val EXTRA_MCP_ID = "mcp_id"
        internal const val EXTRA_ATTENDANCE = "attendance"
        internal const val EXTRA_CHANNEL_ID = "channel_id"
        internal const val EXTRA_PEER_ID = "peer_id"
        internal const val EXTRA_CHANNEL_MESSAGE_ID = "channel_message_id"
        internal const val EXTRA_ANSWER = "answer"
        /** \u901a\u77e5\u6309\u94ae\u6240\u5c5e\u4efb\u52a1\u7684\u7f16\u53f7([TaskRun.key])\u3002 */
        const val EXTRA_RUN = "com.orbit.assistant.task.RUN"
        /** \u7b49\u7528\u6237\u56de\u7b54\u786e\u8ba4\u6700\u591a\u8fd9\u4e48\u4e45,\u5230\u65f6\u6309\u4e0d\u540c\u610f(\u4e0d\u5728\u624b\u673a\u65c1\u65f6\u4efb\u52a1\u4e0d\u4f1a\u4e00\u76f4\u6302\u7740,\u4e5f\u7edd\u4e0d\u81ea\u52a8\u540c\u610f)\u3002 */
        const val CONFIRM_TIMEOUT_MS = 15 * 60_000L
        internal const val KEY_REPLY = "reply"
        const val CHANNEL_ATTENTION = "task_attention"
        const val CHANNEL_PROGRESS = "task_progress"
        const val CHANNEL_RESULT = "task_result_v2"
        internal const val OLD_CHANNEL_RESULT = "task_result"
        /** \u5404\u901a\u77e5\u9891\u9053\u5efa\u7acb\u65f6\u7684\u7ea7\u522b;\u300c\u9700\u8981\u4f60\u300d(\u63a5\u7ba1\u3001\u63d0\u95ee\u3001\u786e\u8ba4)\u548c\u7ed3\u679c\u8981\u5f39\u51fa,\u8fdb\u5ea6\u4fdd\u6301\u5b89\u9759\u3002\u7528\u6237\u4e4b\u540e\u8c03\u4f4e\u7684,App \u6539\u4e0d\u56de\u6765\u3002 */
        internal val CHANNEL_IMPORTANCE = mapOf(
            CHANNEL_PROGRESS to NotificationManager.IMPORTANCE_LOW,
            CHANNEL_RESULT to NotificationManager.IMPORTANCE_HIGH,
            CHANNEL_ATTENTION to NotificationManager.IMPORTANCE_HIGH,
        )
        internal const val ID_PROGRESS = 1
        internal const val ID_RESULT = 2
        internal const val ID_ATTENTION = 3
        /** \u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875\u7684\u5e38\u9a7b\u901a\u77e5(\u5168\u5c40\u53ea\u6709\u4e00\u9875,\u4e0d\u5206\u69fd\u4f4d)\u3002 */
        internal const val ID_KEPT = 4
        /** \u89e3\u9501\u5b88\u536b\u4e0e\u56de\u9501\u5931\u8d25\u8b66\u544a\u5171\u7528\u7684\u7f16\u53f7(\u5168\u5c40\u4e00\u4e2a,\u8b66\u544a\u6362\u4e0b\u5b88\u536b)\u3002 */
        internal const val ID_RELOCK = 5
        /** \u56de\u9501\u524d\u7b49\u4e3b\u5c4f\u7a7a\u95f2\u7684\u5bbd\u9650:\u7b49\u5f85\u671f\u91cc\u7528\u6237\u52a8\u8fc7\u4e3b\u5c4f\u65f6,\u8fd9\u6bb5\u6ca1\u518d\u52a8\u624d\u9501\u3002 */
        internal const val RELOCK_IDLE_GRACE_MS = 5_000L
        /** \u56de\u9501\u52a8\u4f5c\u53d1\u51fa\u540e\u7b49\u7cfb\u7edf\u786e\u8ba4\u7684\u6b21\u6570\u4e0e\u95f4\u9694\u3002 */
        internal const val RELOCK_POLL_TRIES = 20
        internal const val RELOCK_POLL_MS = 100L
        internal const val REQUEST_CLOSE_KEPT = 99
        /** \u7b2c n \u4e2a\u69fd\u4f4d\u7684\u4efb\u52a1\u901a\u77e5\u7f16\u53f7\u4e0e\u8bf7\u6c42\u7801\u90fd\u52a0 n × \u5b83;\u7b2c\u4e00\u4e2a\u69fd\u4f4d\u4e0e\u53ea\u8dd1\u4e00\u4e2a\u4efb\u52a1\u65f6\u4e00\u6837\u3002 */
        internal const val SLOT_STRIDE = 100
        /** \u5e76\u884c\u65f6\u7ed3\u679c\u901a\u77e5\u7684\u7f16\u53f7\u6bb5,\u5728\u69fd\u4f4d\u7f16\u53f7\u4e4b\u5916;\u5faa\u73af\u4f7f\u7528,\u6700\u591a\u540c\u65f6\u7559\u8fd9\u4e48\u591a\u6761\u3002 */
        internal const val ID_RESULT_FIRST = 10_000
        internal const val RESULT_IDS = 1_000
        internal val resultCount = AtomicInteger()
        internal val TAKEOVER_QUEUED: String get() = tr(R.string.task_takeover_queued)
        internal const val TAG = "OrbitTask"
        val TOO_OLD: String get() = tr(R.string.task_too_old)
        internal val PREPARING: String get() = tr(R.string.runtime_preparing)
        val SHELL_DIED: String get() = tr(R.string.task_shell_died)

        /** \u5faa\u73af\u7684\u72b6\u6001\u91cc\u54ea\u4e9b\u53ef\u4ee5\u7531\u53d1\u5e03\u5199\u51fa\u53bb\u3002 */
        internal fun loopMayPublish(state: TaskState) = state.isActive()

        /** Starts only the persisted, claimable workflow attempt named by this ID. */
        fun startWorkflow(context: Context, attemptId: String) {
            check(!FeatureFlags.get(context).quitRequested())
            context.startForegroundService(Intent(context, TaskService::class.java).setAction(ACTION_START_WORKFLOW)
                .putExtra(EXTRA_WORKFLOW_ATTEMPT, attemptId))
        }

        /**
         * \u5f00\u59cb\u4efb\u52a1;\u5176\u4ed6\u5bf9\u8bdd\u5fd9\u65f6\u6392\u961f\u3002messageId \u975e\u7a7a\u65f6\u6309\u63d2\u8bdd\u5904\u7406\u3002
         * [goal] \u662f\u7528\u6237\u7684\u539f\u8bdd;[brief] \u662f\u524d\u53f0\u6d3e\u6d3b\u65f6\u9644\u7684\u8865\u5145\u8bf4\u660e,\u4ee5 Orbit \u7684\u8bf4\u660e\u8fdb\u4efb\u52a1\u4e0a\u4e0b\u6587,\u4e0d\u5f53\u7528\u6237\u539f\u8bdd\u3002
         */
        fun start(context: Context, goal: String, conversationId: String? = null, messageId: String? = null, brief: String? = null) {
            if (FeatureFlags.get(context).quitRequested()) return
            context.startForegroundService(
                Intent(context, TaskService::class.java).setAction(ACTION_START)
                    .apply { startExtras(goal, conversationId, messageId, brief).forEach { (k, v) -> putExtra(k, v) } },
            )
        }

        /** [start] \u53d1\u51fa\u7684\u8bf7\u6c42\u5e26\u7684\u51e0\u9879;\u6ca1\u6709\u7684\u4e0d\u5e26\u3002 */
        internal fun startExtras(goal: String, conversationId: String?, messageId: String?, brief: String?): List<Pair<String, String>> =
            listOfNotNull(EXTRA_GOAL to goal, conversationId?.let { EXTRA_CONVERSATION to it },
                messageId?.let { EXTRA_MESSAGE_ID to it }, brief?.let { EXTRA_BRIEF to it })

        /**
         * \u7528\u6237\u660e\u786e\u9009\u4e86\u300c\u6392\u961f\u300d:\u5148\u5728\u8c03\u7528\u65b9\u628a\u539f\u8bdd\u5199\u8fdb\u6301\u4e45\u8d26\u672c,\u518d\u8ba9\u670d\u52a1\u8ba4\u9886\u3002
         * \u540e\u53f0\u8d77\u670d\u52a1\u88ab\u7cfb\u7edf\u6321\u4e0b\u65f6\u6392\u961f\u9879\u4e5f\u5df2\u7ecf\u5b89\u5168\u4fdd\u5b58,\u4e0b\u6b21\u6253\u5f00\u5bf9\u8bdd\u518d\u8dd1\u3002
         * [startIfIdle] \u4e3a\u5047\u53ea\u843d\u76d8:\u539f\u8bdd\u4efb\u52a1\u8fd8\u5728\u7b49\u524d\u4e00\u4e2a\u4e0d\u76f8\u5173\u4efb\u52a1\u6536\u5c3e,\u4e0d\u80fd\u62a2\u5728\u5b83\u524d\u9762\u5f00\u59cb\u3002
         */
        fun enqueueFollowUp(context: Context, conversationId: String, messageId: String, text: String,
            source: QueuedSource = QueuedSource.Explicit, startIfIdle: Boolean = true): Boolean {
            if (text.isBlank() || FeatureFlags.get(context).quitRequested() || OrbitPause.get(context).paused()) return false
            val app = context.applicationContext as? com.orbit.assistant.OrbitApp ?: return false
            val item = QueuedFollowUp(messageId, conversationId, text, System.currentTimeMillis(), source)
            if (!app.followUpQueue.add(item)) return false
            if (startIfIdle) runCatching {
                context.startService(
                    Intent(context, TaskService::class.java).setAction(ACTION_ENQUEUE_FOLLOWUP)
                        .putExtra(EXTRA_GOAL, text).putExtra(EXTRA_CONVERSATION, conversationId)
                        .putExtra(EXTRA_MESSAGE_ID, messageId).putExtra(EXTRA_SOURCE, source.name),
                )
            }
            return true
        }

        /** \u6253\u5f00\u5bf9\u8bdd\u65f6:\u8fd9\u4e2a\u5bf9\u8bdd\u8fd8\u6709\u6392\u961f\u7684\u4e0b\u4e00\u4ef6\u3001\u53c8\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1,\u5c31\u8ba9\u670d\u52a1\u53d6\u4e00\u4ef6\u5f00\u59cb\u3002 */
        fun drainFollowUps(context: Context, conversationId: String) {
            if (FeatureFlags.get(context).quitRequested() || OrbitPause.get(context).paused()) return
            val app = context.applicationContext as? com.orbit.assistant.OrbitApp ?: return
            if (!app.followUpQueue.contains(conversationId)) return
            runCatching {
                context.startService(
                    Intent(context, TaskService::class.java).setAction(ACTION_DRAIN_FOLLOWUPS)
                        .putExtra(EXTRA_CONVERSATION, conversationId),
                )
            }
        }

        /** [checkGoal] \u662f\u53ea\u8bfb\u68c0\u67e5\u76ee\u6807,[condition] \u662f\u7ed9\u4eba\u770b\u7684\u7528\u6237\u6761\u4ef6\u539f\u6587;\u52a8\u4f5c\u4ecd\u4f7f\u7528 [goal]\u3002 */
        fun startTrigger(context: Context, goal: String, threadId: String, windowKey: String,
            checkGoal: String? = null, condition: String? = null) {
            if (FeatureFlags.get(context).quitRequested()) return
            val checking = checkGoal != null
            // \u95f9\u949f\u5e7f\u64ad\u4e00\u7ed3\u675f\u7cfb\u7edf\u5c31\u4e0d\u518d\u6491 CPU:\u6491\u5230\u670d\u52a1\u5904\u7406\u5b8c\u8fd9\u6b21\u542f\u52a8(\u89c1 [TriggerHandoffWake])
            TriggerHandoffWake.hold(context)
            try {
                context.startForegroundService(Intent(context, TaskService::class.java).setAction(ACTION_START_TRIGGER)
                    .putExtra(EXTRA_GOAL, checkGoal ?: goal).putExtra(EXTRA_CONVERSATION, threadId)
                    .putExtra(EXTRA_TRIGGER_KEY, windowKey).putExtra(EXTRA_TRIGGER_THREAD, threadId)
                    .apply { if (checking) putExtra(EXTRA_TRIGGER_ACTION, goal).putExtra(EXTRA_TRIGGER_CONDITION, condition) })
            } catch (e: Exception) {
                TriggerHandoffWake.release()
                throw e
            }
        }

        /** \u6e20\u9053\u4ea4\u6765\u7684\u4efb\u52a1\u4fdd\u7559\u56de\u590d\u5730\u5740\uff1b\u6d88\u606f\u7f16\u53f7\u7531\u767b\u8bb0\u5904\u6301\u4e45\u5316\u53bb\u91cd\u3002 */
        fun startChannel(context: Context, peer: ChannelPeer, messageId: String, goal: String) {
            if (FeatureFlags.get(context).quitRequested()) return
            context.startForegroundService(Intent(context, TaskService::class.java).setAction(ACTION_START_CHANNEL)
                .putExtra(EXTRA_GOAL, goal).putExtra(EXTRA_CONVERSATION, peer.threadId)
                .putExtra(EXTRA_CHANNEL_ID, peer.channelId).putExtra(EXTRA_PEER_ID, peer.peerId)
                .putExtra(EXTRA_CHANNEL_MESSAGE_ID, messageId))
        }

        /** \u7535\u8111\u4ea4\u6765\u7684\u4efb\u52a1([RemoteTaskHub]):\u8bb0\u5728 [conversation] \u8fd9\u4e2a\u5bf9\u8bdd\u91cc,\u6765\u6e90\u8bb0\u6210 MCP\u3002 */
        fun startMcp(context: Context, goal: String, conversation: String, externalId: String, attendance: Attendance) {
            if (FeatureFlags.get(context).quitRequested()) return
            context.startForegroundService(Intent(context, TaskService::class.java).setAction(ACTION_START_MCP)
                .putExtra(EXTRA_GOAL, goal).putExtra(EXTRA_CONVERSATION, conversation)
                .putExtra(EXTRA_MCP_ID, externalId).putExtra(EXTRA_ATTENDANCE, attendance.name))
        }

        fun cancelMcp(context: Context, externalId: String) {
            val state = (context.applicationContext as com.orbit.assistant.OrbitApp).taskState
            if (state.runs.value.none { it.mcpExternalId == externalId }) return
            context.startService(Intent(context, TaskService::class.java).setAction(ACTION_CANCEL_MCP)
                .putExtra(EXTRA_MCP_ID, externalId))
        }

        /**
         * \u7528\u6237\u521a\u6682\u505c\u4e86 Orbit(\u6807\u8bb0\u5df2\u7ecf\u5199\u597d):\u6301\u4e45\u6392\u961f\u6e05\u7a7a;\u670d\u52a1\u91cc\u8fd8\u6709\u4efb\u52a1(\u5728\u8dd1\u6216\u6392\u7740)\u5c31\u8ba9\u5b83\u5168\u90e8\u505c\u4e0b\u3002
         * \u4e4b\u540e\u670d\u52a1\u95e8\u53e3\u7684 [pausedBlocks] \u6321\u4f4f\u4e00\u5207\u65b0\u5f00\u59cb\u3002
         */
        fun pauseAll(context: Context) {
            val app = context.applicationContext as? com.orbit.assistant.OrbitApp ?: return
            app.followUpQueue.clear()
            if (app.taskState.runs.value.isEmpty()) return
            runCatching { context.startService(Intent(context, TaskService::class.java).setAction(ACTION_PAUSE_ALL)) }
        }

        /** [runKey] \u89c1 [send];\u5e94\u7528\u5185\u7684\u6309\u94ae\u5e26\u7740\u5c4f\u4e0a\u90a3\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u7f16\u53f7,\u4e0d\u4f1a\u843d\u5230\u522b\u7684\u4efb\u52a1\u4e0a\u3002 */
        fun cancel(context: Context, runKey: String? = null) = send(context, ACTION_CANCEL, runKey = runKey)

        /** \u7528\u6237\u70b9\u4e86\u300c\u7ee7\u7eed\u300d:\u88ab\u632a\u8d70\u7684 App \u4f1a\u88ab\u632a\u56de Orbit \u7684\u5c4f\u5e55\u3002 */
        fun resume(context: Context, runKey: String? = null) = send(context, ACTION_RESUME, runKey = runKey)

        /** \u300c\u6211\u6765\u5904\u7406\u300d:\u628a App \u632a\u5230\u4e3b\u5c4f\u5e76\u6062\u590d\u5b83\u7684\u58f0\u97f3\u3002 */
        fun takeOver(context: Context, waitKey: Int? = null, runKey: String? = null) = send(context, ACTION_TAKE_OVER, waitKey, runKey)

        /** \u300c\u5904\u7406\u597d\u4e86\u300d:\u632a\u56de\u865a\u62df\u5c4f\u3001\u91cd\u65b0\u9759\u97f3,Agent \u5148\u8bfb\u5c4f\u6838\u5b9e\u518d\u7ee7\u7eed\u3002 */
        fun handBack(context: Context, waitKey: Int? = null, runKey: String? = null) = send(context, ACTION_HAND_BACK, waitKey, runKey)

        /** \u300c\u6211\u81ea\u5df1\u505a\u5b8c\u4e86\u300d:\u632a\u56de\u865a\u62df\u5c4f,Agent \u53ea\u6838\u5b9e\u7ed3\u679c\u5e76\u7ed3\u675f\u3002 */
        fun finishedMyself(context: Context, waitKey: Int? = null, runKey: String? = null) =
            send(context, ACTION_FINISHED_MYSELF, waitKey, runKey)

        /** \u300c\u8df3\u8fc7\u300d:\u4e0d\u5904\u7406\u8fd9\u4e00\u6b65,Agent \u6536\u5230\u300c\u6ca1\u6709\u53d1\u751f\u4ea4\u56de\u300d\u540e\u81ea\u5df1\u6362\u529e\u6cd5\u6216\u5982\u5b9e\u6c47\u62a5\u3002 */
        fun skip(context: Context, waitKey: Int? = null, runKey: String? = null) = send(context, ACTION_SKIP, waitKey, runKey)

        fun putAside(context: Context, waitKey: Int? = null, runKey: String? = null) = send(context, ACTION_PUT_ASIDE, waitKey, runKey)

        /** \u56de\u7b54 Agent \u7684\u63d0\u95ee(ask_user)\u3002 */
        fun answer(context: Context, text: String, runKey: String? = null) {
            if (!stateFor(context, runKey).isActive()) return
            context.startService(
                Intent(context, TaskService::class.java).setAction(ACTION_ANSWER).putExtra(EXTRA_ANSWER, text)
                    .apply { if (runKey != null) putExtra(EXTRA_RUN, runKey) },
            )
        }

        /** \u540c\u610f\u7f16\u53f7\u4e3a [key] \u7684\u90a3\u6b21\u7533\u62a5([ConfirmationNotifier.requestKey]);\u5df2\u7ecf\u6362\u6210\u522b\u7684\u7533\u62a5\u65f6\u4e0d\u7b97\u6570\u3002 */
        fun approve(context: Context, key: Int, runKey: String? = null) = confirm(context, ACTION_APPROVE, key, runKey)

        /** \u4e0d\u540c\u610f:Agent \u4e0d\u518d\u5c1d\u8bd5\u8fd9\u4e2a\u64cd\u4f5c,\u6c47\u62a5\u73b0\u72b6\u540e\u7ed3\u675f\u3002 */
        fun decline(context: Context, key: Int, runKey: String? = null) = confirm(context, ACTION_DECLINE, key, runKey)

        internal fun confirm(context: Context, action: String, key: Int, runKey: String?) {
            if (!stateFor(context, runKey).isActive()) return
            context.startService(
                Intent(context, TaskService::class.java).setAction(action).putExtra(ConfirmationNotifier.EXTRA_REQUEST, key)
                    .apply { if (runKey != null) putExtra(EXTRA_RUN, runKey) },
            )
        }

        /** \u8be5\u4efb\u52a1\u6b64\u523b\u7684\u72b6\u6001;\u4efb\u52a1\u5df2\u4e0d\u5728\u65f6\u4e3a Idle(\u52a8\u4f5c\u4f5c\u5e9f)\u3002[runKey] \u4e3a\u7a7a\u65f6\u662f\u663e\u793a\u4e2d\u7684\u4efb\u52a1\u3002 */
        internal fun stateFor(context: Context, runKey: String?): TaskState {
            val state = (context.applicationContext as com.orbit.assistant.OrbitApp).taskState
            return if (runKey == null) state.state.value else state.runs.value.firstOrNull { it.key == runKey }?.state?.value ?: TaskState.Idle
        }

        /** [runKey] \u4e3a\u7a7a\u65f6\u4f5c\u7528\u4e8e\u663e\u793a\u4e2d\u7684\u4efb\u52a1,\u5426\u5219\u53ea\u4f5c\u7528\u4e8e\u8be5\u4efb\u52a1\u3002 */
        internal fun send(context: Context, action: String, waitKey: Int? = null, runKey: String? = null) {
            if (!stateFor(context, runKey).isActive()) return
            context.startService(
                Intent(context, TaskService::class.java).setAction(action).apply {
                    if (waitKey != null) putExtra(EXTRA_WAIT_KEY, waitKey)
                    if (runKey != null) putExtra(EXTRA_RUN, runKey)
                },
            )
        }

        internal fun TaskState.isActive() = when (this) {
            TaskState.Idle, is TaskState.Succeeded, is TaskState.Failed, TaskState.Cancelled -> false
            else -> true
        }

        internal fun resultDelivery(deliveryId: String, threadId: String, end: TaskState, failureStreak: Int?): Delivery.Result {
            val (title, text) = describe(end)
            return if (failureStreak == null) Delivery.Result(deliveryId, threadId, text, title = title)
            else Delivery.Result(deliveryId, threadId, "$text\n${tr(R.string.trigger_failed_streak_hint)}",
                title = tr(R.string.trigger_failed_streak, failureStreak))
        }

        /** \u901a\u77e5\u7684\u6807\u9898\u548c\u6b63\u6587;[appLabel] \u628a\u5305\u540d\u6362\u6210 App \u540d\u3002 */
        internal fun describe(state: TaskState, appLabel: (String) -> String = { it }): Pair<String, String> = when (state) {
            TaskState.Idle -> "Orbit" to ""
            is TaskState.Running -> tr(R.string.task_running) to (state.progress?.let(StatusCopy::progress) ?: when {
                state.step == 0 -> state.note
                else -> tr(R.string.task_step_note, state.step, state.note).trimEnd(':', ' ')
            })
            is TaskState.Held -> when {
                state.reason == TaskGate.LOCKED -> tr(R.string.task_wait_unlock) to tr(R.string.task_wait_unlock_body)
                state.reason.queued -> tr(R.string.chat_queued) to state.reason.why
                state.reason.resumable -> tr(R.string.chat_paused) to state.reason.why
                else -> tr(R.string.chat_waiting_for_you) to state.reason.why
            }
            is TaskState.WaitingTakeover -> tr(R.string.takeover_title) to state.message
            is TaskState.WaitingInput -> tr(R.string.input_title) to state.prompt
            is TaskState.WaitingConfirmation -> ConfirmationCopy.title(state.request) to ConfirmationCopy.body(state.request, appLabel(state.request.app))
            is TaskState.Succeeded ->
                if (!state.doubtful) tr(R.string.task_done) to state.answer
                else tr(R.string.chat_unverified) to (state.note?.let { tr(R.string.task_reason, it) + "\n" }.orEmpty() + state.answer)
            is TaskState.Failed -> tr(R.string.task_not_done) to state.reason
            TaskState.Cancelled -> tr(R.string.task_stopped) to tr(R.string.task_stopped_body)
        }
    }
}
