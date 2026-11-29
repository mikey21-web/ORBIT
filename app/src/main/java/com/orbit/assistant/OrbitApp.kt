package com.orbit.assistant

import android.app.Application
import android.net.Uri
import android.util.Log
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.sandbox.AndroidSandbox
import com.orbit.assistant.cap.sandbox.AttachmentLimits
import com.orbit.assistant.cap.sandbox.Attachments
import com.orbit.assistant.cap.sandbox.RuntimePreparer
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.SandboxOwner
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.cap.sandbox.ShareExporter
import com.orbit.assistant.cap.sandbox.SkillsSync
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.cap.web.SiteRegistry
import com.orbit.assistant.cap.web.WebFiles
import com.orbit.assistant.cap.web.WebOwner
import com.orbit.assistant.cap.web.cdp.WebDevtools
import com.orbit.assistant.capsule.AppForeground
import com.orbit.assistant.capsule.CapsuleController
import com.orbit.assistant.chat.AndroidBranchWorkspace
import com.orbit.assistant.chat.AutoArchive
import com.orbit.assistant.chat.ConversationDeleter
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.chat.ProjectDeleter
import com.orbit.assistant.chat.ProjectStore
import com.orbit.assistant.chat.SharedDraftStore
import com.orbit.assistant.chat.WorkspaceResolver
import com.orbit.assistant.frontdesk.DeskRegistry
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.run.Outbox
import com.orbit.assistant.core.run.RunStore
import com.orbit.assistant.core.model.usage.UsageLedger
import com.orbit.assistant.core.workspace.SandboxTree
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.ResourceTexts
import com.orbit.assistant.i18n.UiText
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.memory.AppLearningActions
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.record.DetailedTraces
import com.orbit.assistant.knowledge.FileRouteStore
import com.orbit.assistant.settings.ApprovalControl
import com.orbit.assistant.settings.ApprovalStore
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.proactiveTarget
import com.orbit.assistant.settings.proactiveTargeted
import com.orbit.assistant.settings.ttsModel
import com.orbit.assistant.task.FileChildRunStore
import com.orbit.assistant.task.FileOutboxStore
import com.orbit.assistant.task.FileRunStateStore
import com.orbit.assistant.task.LocalChannel
import com.orbit.assistant.task.RemoteTaskHub
import com.orbit.assistant.task.ResourceScheduler
import com.orbit.assistant.task.RunRecovery
import com.orbit.assistant.task.TaskCenterState
import com.orbit.assistant.task.TaskEnvironment
import com.orbit.assistant.task.TaskRecovery
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.task.TriggerOutcomes
import com.orbit.assistant.task.TriggerRuntime
import com.orbit.assistant.voice.SherpaWakeService
import com.orbit.assistant.teach.TeachRuntime
import com.orbit.assistant.chat.ui.AttachFiles
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.TaskActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * App \u5bb9\u5668:\u8fdb\u7a0b\u91cc\u5171\u7528\u7684\u670d\u52a1\u90fd\u5728\u8fd9\u91cc\u5efa\u4e00\u4efd,\u7ecf\u5404\u81ea\u7684 Owner \u63a5\u53e3\u4ea4\u7ed9\u5b89\u5353\u5165\u53e3(\u754c\u9762\u3001\u670d\u52a1\u3001\u5e7f\u64ad\u3001provider),
 * \u5176\u4f59\u4ee3\u7801\u7ecf\u6784\u9020\u53c2\u6570\u62ff\u5230\u3002\u52a9\u624b\u8fdb\u7a0b(HelperMain\u3001ShellService)\u6ca1\u6709\u8fd9\u4e2a\u5bf9\u8c61,\u4e0d\u7528\u8fd9\u91cc\u7684\u4efb\u4f55\u670d\u52a1\u3002
 */
class OrbitApp : Application(), WebOwner, SandboxOwner, TaskEnvironment.Owner, PhoneServices.Owner,
    MemoryRuntime.Owner, ProviderStore.Owner, FileRouteStore.Owner, TaskRecovery.Owner,
    com.orbit.assistant.settings.VoiceSettings.Owner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** \u6bd4\u9875\u9762\u957f\u5bff\u7684\u4f5c\u7528\u57df:\u9875\u9762\u9500\u6bc1\u540e\u4ecd\u8981\u8dd1\u5b8c\u7684\u6536\u5c3e(\u5982\u901a\u8bdd\u8f6c\u5199\u5199\u56de)\u653e\u8fd9\u91cc\u3002 */
    val appScope: CoroutineScope get() = scope

    /** \u624b\u673a\u80fd\u529b\u7684\u670d\u52a1:\u5185\u7f6e\u52a9\u624b\u3001\u5171\u7528\u7684 shell \u8fde\u63a5\u3001\u914d\u5bf9\u3001\u300c\u53bb\u8bbe\u7f6e\u300d\u63d0\u793a\u3002 */
    override val phone: PhoneServices by lazy { PhoneServices(this) }

    /** \u7f51\u9875\u6807\u7b7e\u7684 DevTools \u4f1a\u8bdd\u5165\u53e3:\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd;\u8fde\u4e0d\u4e0a\u65f6\u7ecf\u5185\u7f6e\u52a9\u624b\u4ee3\u8fde\u3002 */
    override val webDevtools: WebDevtools by lazy { WebDevtools(phone.hub::openDevtoolsSocket) }

    /** \u5404\u4efb\u52a1\u7684\u6807\u7b7e\u6c60\u5171\u7528\u7684\u6807\u7b7e\u603b\u6570\u4e0a\u9650\u3002 */
    val resources = ResourceScheduler()
    val detailedTraces by lazy { DetailedTraces(this) }

    val remoteTasks by lazy { RemoteTaskHub(this) }
    internal fun workflowInterrupted(attemptId: String) {
        scope.launch(Dispatchers.IO) { workflows.complete(attemptId, false, "", "interrupted") }
    }
    /** \u8fd9\u4e00\u6b65\u5230\u4e86\u4efb\u52a1\u670d\u52a1\u95e8\u53e3\u7528\u6237\u5df2\u6682\u505c\u4e86 Orbit:\u8bb0\u5931\u8d25,\u6d41\u7a0b\u505c\u5728\u5f85\u786e\u8ba4,\u6062\u590d\u540e\u7531\u7528\u6237\u51b3\u5b9a\u3002 */
    internal fun workflowPaused(attemptId: String) {
        scope.launch(Dispatchers.IO) { workflows.complete(attemptId, false, "", com.orbit.assistant.core.run.PauseFlag.REASON) }
    }
    val workflows by lazy {
        com.orbit.assistant.workflow.WorkflowRuntime(
            com.orbit.assistant.workflow.WorkflowStore(
                java.io.File(filesDir, com.orbit.assistant.workflow.WorkflowStore.FILE),
                com.orbit.assistant.settings.KeystoreKeyCipher("orbit-workflows"),
            ),
            com.orbit.assistant.settings.OrbitPause.get(this),
        ) { dispatch -> TaskService.startWorkflow(this, dispatch.attemptId) }
    }


    /** \u901a\u8bdd\u529f\u80fd\uff1a\u8bbe\u7f6e\u9875\u8d1f\u8d23\u5f00\u5173\u4e0e\u51ed\u8bc1\uff1bCallRuntime \u662f\u672c\u5730\u72b6\u6001\u4e0e\u5b9e\u65f6\u8bed\u97f3\u7684\u5bbf\u4e3b\uff0cAndroidPhoneCallPort \u662f\u4ea4\u7ed9\u6a21\u578b\u7684\u5de5\u5177\u5165\u53e3\u3002 */
    private val callRuntime = lazy { com.orbit.assistant.calls.CallRuntime(this) }
    val calls by callRuntime
    internal val runningCalls get() = if (callRuntime.isInitialized()) calls else null
    val callPort by lazy { com.orbit.assistant.calls.AndroidPhoneCallPort(calls) }

    /** Web \u63a7\u5236\u53f0\u8bfb\u7684\u5bf9\u8bdd\u4e0e\u8fd0\u884c\u4e2d\u4efb\u52a1;\u53ea\u8bfb,\u4e0d\u53c2\u4e0e\u4efb\u52a1\u6267\u884c\u3002 */
    val remoteCompanion by lazy {
        com.orbit.assistant.chat.RemoteConversationReader(conversations) { taskState.runs.value }
    }

    /** \u5fae\u4fe1\u6e20\u9053\uff1a\u51ed\u8bc1\u3001\u76d1\u542c\u548c\u6e20\u9053\u9002\u914d\u5668\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd\uff1b\u4efb\u52a1\u4ecd\u7531 TaskService \u6267\u884c\u3002 */
    val wechat by lazy {
        com.orbit.assistant.wechat.WechatRuntime(this,
            com.orbit.assistant.wechat.WechatStore(java.io.File(filesDir, "wechat"),
                com.orbit.assistant.settings.KeystoreKeyCipher("orbit-wechat-account")))
    }

    /** \u672c\u673a\u6388\u6743\u7684\u4e3b\u5c4f\u5524\u9192/\u89e3\u9501\uff1b\u7535\u8111\u8fde\u63a5\u548c\u65e0\u4eba\u503c\u5b88\u5b9a\u65f6\u4efb\u52a1\u5171\u7528\u540c\u4e00\u6761\u786e\u5b9a\u6027\u6d41\u7a0b\u3002 */
    val deviceAccess by lazy { com.orbit.assistant.device.AndroidDeviceAccess(this) { phone.hub.shell.value } }

    /**
     * \u7535\u8111\u8fde\u63a5(MCP):\u5f00\u5173\u3001\u8bbf\u95ee\u4ee4\u724c(\u548c\u670d\u52a1\u5546\u7684 Key \u4e00\u6837\u52a0\u5bc6\u5b58)\u3001\u76d1\u542c\u3002\u5c40\u57df\u7f51\u90a3\u79cd\u9ed8\u8ba4\u5173\u7740;
     * USB \u90a3\u79cd\u7531\u7535\u8111\u7ecf adb \u6253\u5f00,\u53ea\u5230\u8fd9\u6b21\u5173\u673a\u4e3a\u6b62(\u5f00\u673a\u7f16\u53f7\u548c shell \u91cc `settings get global boot_count` \u8bfb\u5230\u7684\u4e00\u6837)\u3002
     */
    val mcp by lazy {
        val settingsDir = java.io.File(filesDir, "settings")
        val settings = com.orbit.assistant.settings.McpSettings(settingsDir, com.orbit.assistant.settings.KeystoreKeyCipher("orbit-mcp-token"))
        val history = com.orbit.assistant.task.PhoneHistory(conversations, com.orbit.assistant.record.RunStore(this), detailedTraces.store,
            allowed = { settings.historyEnabled.value }, live = { remoteTasks.list(100) })
        com.orbit.assistant.mcp.McpRuntime(this, settings,
            com.orbit.assistant.settings.McpUsbSettings(settingsDir,
                bootId = { android.provider.Settings.Global.getString(contentResolver, android.provider.Settings.Global.BOOT_COUNT) ?: "null" },
                infoFile = { getExternalFilesDir(null)?.let { java.io.File(it, com.orbit.assistant.core.mcp.McpUsb.INFO_FILE) } },
                migrateTaskOwner = remoteTasks::migrateUsbOwner),
            remoteTasks, deviceAccess,
            com.orbit.assistant.settings.RelaySettings(settingsDir, com.orbit.assistant.settings.KeystoreKeyCipher("orbit-remote-relay")),
            history, callPort, remoteCompanion)
    }
    val childRuns by lazy { FileChildRunStore(java.io.File(filesDir, "children-v3.json")) }

    /** \u5916\u90e8 MCP server \u7684\u8bbe\u7f6e(\u4e0e\u300c\u8fde\u63a5\u7535\u8111\u300d\u7684 inbound \u8bbe\u7f6e\u5206\u5f00)\u3002 */
    val mcpServers by lazy {
        com.orbit.assistant.settings.McpServerStore(
            java.io.File(filesDir, "settings"),
            com.orbit.assistant.settings.KeystoreKeyCipher("orbit-mcp-servers"),
            stdio = com.orbit.assistant.core.cap.mcp.McpStdioLauncher { workspace, argv, environment ->
                val process = AndroidSandbox(this, SandboxState.get(this)).openProcess(workspace, argv, null, environment)
                object : com.orbit.assistant.core.cap.mcp.McpStdioProcess {
                    override val stdin get() = process.stdin
                    override val stdout get() = process.stdout
                    override val stderr get() = process.stderr
                    override fun close() = process.close()
                }
            },
            catalog = com.orbit.assistant.settings.McpCatalogAssets.load(this),
            packageProvisioner = com.orbit.assistant.mcp.McpPackageManager(AndroidSandbox(this, SandboxState.get(this))),
        )
    }
    /** \u5df2\u5b89\u88c5\u7684\u63d2\u4ef6:zip \u5b89\u88c5\u3001\u542f\u505c\u4e0e\u53ea\u8bfb\u6280\u80fd;\u4efb\u52a1\u5f00\u59cb\u65f6\u7ed9\u6280\u80fd\u76ee\u5f55\u4e00\u4efd\u56fa\u5b9a\u5feb\u7167\u3002 */
    val plugins by lazy {
        com.orbit.assistant.plugin.PluginRegistry(filesDir, scope,
            log = { msg, e -> Log.w("OrbitPlugin", msg, e) })
    }

    /** \u4eba\u683c:\u547d\u540d\u7684\u81ea\u5b9a\u4e49\u63d0\u793a\u8bcd\u5c42,\u5b58\u5728 settings \u76ee\u5f55;\u4e0d\u52a0\u5bc6,\u4e0d\u542b\u5bc6\u94a5\u3002 */
    val personas by lazy { com.orbit.assistant.settings.PersonaStore(java.io.File(filesDir, "settings")) }
    override val tabBudget get() = resources.tabBudget

    /** \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u63a5\u7740\u8fd0\u884c\u7684\u90a3\u4e00\u9875;\u5173\u6389\u65f6\u5728\u6765\u6e90\u5bf9\u8bdd\u90a3\u4e00\u8f6e\u8bb0\u4e0b\u539f\u56e0(\u5bf9\u8bdd\u9875\u90a3\u4e00\u8f6e\u4e0b\u9762\u663e\u793a\u300c\u540e\u53f0\u7f51\u9875\u5df2\u5173\u95ed\u300d)\u3002 */
    override val pageKeeper: com.orbit.assistant.cap.web.PageKeeper by lazy {
        com.orbit.assistant.cap.web.PageKeeper(this, tabBudget).also { k ->
            k.onClosed = { p, reason ->
                p.runId?.let { runId ->
                    scope.launch(Dispatchers.IO) {
                        runCatching { conversations.updateTurn(p.conversationId, runId) { it.copy(keptPageClosed = reason.wire) } }
                            .onFailure { android.util.Log.w("OrbitApp", "could not note the kept page closing", it) }
                    }
                }
            }
        }
    }

    /** \u8bb0\u5fc6\u3001\u4e2a\u4eba\u6280\u80fd\u3001\u5f00\u5173\u4e0e\u7ed3\u679c\u5361\u7247\u63d0\u793a\u3002 */
    override val memory: MemoryRuntime by lazy { MemoryRuntime(this) }

    /** \u672c\u673a\u7684 token \u7528\u91cf\u8d26\u672c:\u7ecf\u6a21\u578b\u914d\u7f6e\u5efa\u51fa\u7684\u6bcf\u4e2a\u6a21\u578b\u7684\u6bcf\u6b21\u8c03\u7528\u90fd\u8bb0\u5728\u8fd9\u91cc\u3002 */
    val usage: UsageLedger by lazy { UsageLedger(java.io.File(filesDir, "usage-v1.json")) }

    /** \u6a21\u578b\u914d\u7f6e\u4e0e Key;\u5efa\u51fa\u7684\u6a21\u578b\u90fd\u5957\u4e0a\u8ba1\u91cf,\u8bb0\u5230 [usage]\u3002 */
    override val providers: ProviderStore by lazy {
        ProviderStore.create(this, usage, "Orbit/${BuildConfig.VERSION_NAME}", usage::providerTokensToday,
            proactiveUsage = usage::proactiveTokensToday, proactiveLimit = { FeatureFlags.get(this).proactiveDailyTokenBudget() },
            proactiveCalls = usage::proactiveCallsToday, externalConfigReferences = conversations::referencedModelConfigIds).also { store ->
            voiceSettings.reconcileTtsChoice(store)
            scope.launch(Dispatchers.Main.immediate) {
                store.providers.collect { voiceSettings.reconcileTtsChoice(store) }
            }
        }
    }

    /** \u8bed\u97f3\u8f6c\u6587\u5b57\u7684\u9009\u62e9:\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd,\u8bbe\u7f6e\u9875\u6539\u4e86\u8f93\u5165\u6846\u7acb\u523b\u770b\u5f97\u5230(\u4e24\u4efd\u5b9e\u4f8b\u4e92\u76f8\u770b\u4e0d\u5230\u5bf9\u65b9\u7684 set)\u3002 */
    val speech: com.orbit.assistant.voice.SpeechSettings by lazy { com.orbit.assistant.voice.SpeechSettings.get(this) }

    /** \u8bed\u97f3\u8f93\u5165\u7684\u5165\u53e3,\u8f93\u5165\u6846\u548c\u60ac\u6d6e\u80f6\u56ca\u5171\u7528\u3002 */
    val voice: com.orbit.assistant.voice.VoiceInput by lazy { com.orbit.assistant.voice.VoiceInput(this, speech, providers) }

    /** \u7528 ChatGPT \u767b\u5f55:\u8dd1\u5728 App \u7684\u4f5c\u7528\u57df\u91cc,\u671f\u95f4\u5f00\u524d\u53f0\u670d\u52a1\u6491\u4f4f\u8fdb\u7a0b(\u89c1 [com.orbit.assistant.settings.ChatGptSignIns])\u3002 */
    val chatGptSignIn by lazy {
        com.orbit.assistant.settings.ChatGptSignIns(scope,
            keepAlive = { com.orbit.assistant.settings.ChatGptSignInService.start(this) },
            log = { msg, e -> Log.w("OrbitChatGpt", msg, e) })
    }

    /** \u7ecf\u9a8c\u8def\u7ebf\u3002 */
    override val routes: FileRouteStore by lazy { FileRouteStore.create(this) }

    /** \u5f02\u5e38\u9000\u51fa\u540e\u7559\u4e0b\u7684\u7cfb\u7edf\u6539\u52a8\u7684\u6062\u590d;\u5728\u8dd1\u7684\u4efb\u52a1\u767b\u8bb0\u5728\u8fd9\u91cc\u3002 */
    override val taskRecovery: TaskRecovery by lazy { TaskRecovery(this, phone.sharedShell) }

    /** \u8fd0\u884c\u8d26\u672c\u4e0e\u9001\u8fbe\u8d26\u672c:\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd,\u4efb\u52a1\u670d\u52a1\u548c\u542f\u52a8\u65f6\u7684\u6062\u590d\u5171\u7528(\u540c\u4e00\u4e2a\u6587\u4ef6\u4e0d\u80fd\u6709\u4e24\u4efd\u5b9e\u4f8b)\u3002 */
    val runStore: RunStore by lazy { FileRunStateStore(java.io.File(filesDir, "runs-v3.json")) }
    val outbox: Outbox by lazy { Outbox(FileOutboxStore(java.io.File(filesDir, "outbox-v3.json"))) }

    /** \u540c\u5bf9\u8bdd\u4e0b\u4e00\u4ef6\u4efb\u52a1\u7684\u6301\u4e45\u961f\u5217:\u7528\u6237\u660e\u786e\u6392\u961f\u7684\u548c\u5f15\u5bfc fallback \u90fd\u5728\u8fd9\u91cc,\u4efb\u52a1\u670d\u52a1\u4e0e\u754c\u9762\u5171\u7528\u3002 */
    val followUpQueue: com.orbit.assistant.task.FollowUpQueue by lazy {
        com.orbit.assistant.task.FollowUpQueue(
            com.orbit.assistant.task.FileFollowUpQueueStore(java.io.File(filesDir, "followups-v1.json")),
        )
    }

    /** \u6ca1\u7ed3\u675f\u7684\u8fd0\u884c\u7684\u5584\u540e(\u6807\u4e2d\u65ad\u3001\u8865\u9001\u3001\u544a\u77e5):\u8fdb\u7a0b\u91cc\u53ea\u505a\u4e00\u6b21,App \u542f\u52a8\u548c\u4efb\u52a1\u670d\u52a1\u542f\u52a8\u90fd\u8c03\u5b83\u3002 */
    val runRecovery: RunRecovery by lazy {
        val app = this
        fun localChannel(scheduled: Boolean) = LocalChannel { _, delivery ->
            TaskService.ensureChannels(app)
            TaskService.notifyDelivery(app, delivery, TaskService.nextResultId(), scheduled)
        }
        val local = localChannel(scheduled = false)
        val labels = com.orbit.assistant.ui.ToolLabels(com.orbit.assistant.core.assembly.knownTools())
        RunRecovery(runStore, outbox, { id -> if (id == LocalChannel.ID) local else wechat.channelFor(id) }, object : TriggerOutcomes {
            override fun interrupted(key: String, reason: String) = TriggerRuntime.interrupted(app, key, reason)
            override fun delivered(key: String) = TriggerRuntime.delivered(app, key)
            override fun actionFailed(key: String, reason: String) = TriggerRuntime.actionFailed(app, key, reason)
        }, conversations, scope, records = com.orbit.assistant.record.RunStore(app).reader(), label = labels::label,
            appLabel = { com.orbit.assistant.task.ConfirmationNotifier.appLabel(app, it) },
            languageTag = { com.orbit.assistant.i18n.AppLanguage.resolved(app).tag },
            scheduledLocalChannel = localChannel(scheduled = true))
    }

    /** \u7ad9\u70b9\u767b\u8bb0\u8868(\u767b\u5f55\u8fc7\u7684\u7f51\u7ad9\u7b49):\u8bbe\u7f6e\u9875\u548c\u6807\u7b7e\u6c60\u5171\u7528\u3002 */
    override val webSites: SiteRegistry by lazy { SiteRegistry(java.io.File(filesDir, "web")) }

    /** `files/sandbox/` \u7684\u6811\u9501:\u5b89\u88c5\u3001\u91cd\u7f6e\u3001\u547d\u4ee4\u3001\u4e0b\u8f7d\u3001\u9644\u4ef6\u90fd\u5728\u5b83\u7684\u8bb8\u53ef\u91cc\u5199\u3002 */
    override val sandboxTree = SandboxTree()

    /** \u4efb\u52a1\u4ece App \u62ff\u7684\u6a21\u578b\u6765\u6e90\u3001\u8bc4\u6d4b\u94a9\u5b50\u3001\u5c4f\u5e55\u753b\u9762\u7684\u5f00\u5173\u3002 */
    override val tasks = TaskEnvironment()

    /** \u6c99\u7bb1\u72b6\u6001:\u5b89\u88c5\u670d\u52a1\u66f4\u65b0\u7684,\u8bbe\u7f6e\u9875\u4e0e Agent \u770b\u5230\u7684\u662f\u540c\u4e00\u4efd\u3002 */
    override val sandboxState: SandboxState by lazy { SandboxState(this) }

    /** \u5bf9\u8bdd\u8bb0\u5f55:\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd,\u4efb\u52a1\u670d\u52a1\u3001\u804a\u5929\u754c\u9762\u3001\u7ed3\u679c\u5361\u7247\u7684\u6309\u94ae\u5171\u7528\u3002 */
    val conversations: ConversationStore by lazy { ConversationStore(this) }

    /**
     * \u7535\u8bdd\u91cc\u8fd8\u6ca1\u56de\u7684\u8bf7\u793a:\u95ee\u9898\u5199\u8fdb\u6240\u5c5e\u4f1a\u8bdd,\u4e3b\u4eba\u5728\u4f1a\u8bdd\u91cc\u6216\u901a\u77e5\u91cc\u56de,\u5148\u5230\u7684\u7b97\u6570\u3002
     * \u5199\u4f1a\u8bdd\u653e\u5728\u4e00\u6761\u5355\u72ec\u7684 IO \u7ebf\u4e0a,\u95ee\u9898\u548c\u56de\u7b54\u6309\u5148\u540e\u843d\u76d8\u3002
     */
    val ownerQuestions: com.orbit.assistant.calls.OwnerQuestions by lazy {
        val io = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1)
        com.orbit.assistant.calls.OwnerQuestions(
            write = { id, turn -> scope.launch(io) { runCatching { conversations.append(id, turn) } } },
            askedLine = { question, notified ->
                tr(R.string.calls_owner_ask_line, question) + if (notified) "" else "\n" + tr(R.string.calls_owner_ask_notify_off)
            },
            answeredLine = { tr(R.string.calls_owner_ask_answered) },
            withdrawnLine = { tr(R.string.calls_owner_ask_withdrawn) },
        )
    }

    /** \u9879\u76ee\u5b9a\u4e49:\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd\u3002 */
    val projects: ProjectStore by lazy { ProjectStore(this) }

    /** \u5bf9\u8bdd\u7f16\u53f7\u5230\u5de5\u4f5c\u533a\u7684\u89e3\u6790\u5668(\u4e0d\u4f9d\u8d56 [chat] \u907f\u514d\u5faa\u73af lazy)\u3002 */
    val workspaceResolver: WorkspaceResolver by lazy { WorkspaceResolver(conversations, projects) }

    /** \u7cfb\u7edf\u5206\u4eab\u5c1a\u672a\u53d1\u9001\u7684\u8349\u7a3f\u548c\u5b83\u7684\u79c1\u6709\u9644\u4ef6\u526f\u672c\u3002 */
    val sharedDrafts: SharedDraftStore by lazy { SharedDraftStore(java.io.File(filesDir, "shared-drafts")) }

    /** \u7528\u6237\u81ea\u5df1\u6253\u5f00\u7684\u7ec8\u7aef(\u6309\u5de5\u4f5c\u533a):\u53ea\u4ece\u754c\u9762\u8fdb,\u4e0d\u4ea4\u7ed9\u4efb\u4f55\u4efb\u52a1,\u4e5f\u4e0d\u5199\u8fd0\u884c\u8bb0\u5f55\u3002 */
    val terminals: com.orbit.assistant.terminal.TerminalHub by lazy {
        com.orbit.assistant.terminal.TerminalHub(this, conversations, projects)
    }

    /** \u5220\u9879\u76ee:\u505c\u6389\u65d7\u4e0b\u5bf9\u8bdd\u7684\u5f53\u524d\u4efb\u52a1\u3001\u5220\u9664\u9879\u76ee\u5185\u5bf9\u8bdd\u4e0e\u9879\u76ee\u5b9a\u4e49,\u5e76\u6e05\u6389\u5171\u4eab\u5de5\u4f5c\u533a `p-<id>`\u3002 */
    val projectDeleter: ProjectDeleter by lazy {
        val app = this
        ProjectDeleter(
            projects, conversations, taskState.activeConversations,
            cancelTasks = { id -> taskState.runs.value.filter { it.conversationId == id }.forEach { TaskService.cancel(app, it.key) } },
            schedulesOf = { id -> TriggerRuntime.list(app).filter { it.threadId == id }.map { it.id } },
            deleteProjectWorkspace = { pid -> SandboxDirs(app).deleteWorkspace(WorkspaceKey.Project(pid)) },
            forgetRemoteTasks = { id ->
                if (com.orbit.assistant.core.remote.RemoteTaskService.isConversation(id)) remoteTasks.forget(id)
            },
            onDeleted = { pid, ids ->
                val imports = com.orbit.assistant.task.DeviceImportStore.get(app)
                imports.removeWorkspace(WorkspaceKey.Project(pid).wire)
                ids.forEach(imports::removeConversation)
            },
        )
    }

    private val deskRegistry = lazy { DeskRegistry(this) }

    /** \u6bcf\u6761\u4f1a\u8bdd\u4e00\u4e2a\u5e38\u9a7b\u524d\u53f0:\u804a\u5929\u9875\u3001\u8bed\u97f3\u901a\u8bdd\u7b49\u5165\u53e3\u4ece\u8fd9\u91cc\u62ff\u540c\u4e00\u4e2a\u524d\u53f0\u3001\u5b83\u7684\u5de5\u5177\u6267\u884c\u5668\u548c\u80cc\u666f\u3002 */
    val desks: DeskRegistry by deskRegistry

    /**
     * \u7ed9\u4efb\u52a1\u670d\u52a1\u95ee\u7684:\u8fd0\u884c runKey \u4ee5 end \u6536\u5c3e\u65f6,\u662f\u4e0d\u662f\u6709\u524d\u53f0\u6b63\u8ddf\u7740\u8fd9\u6b21\u8fd0\u884c\u3001\u4f1a\u628a\u7ed3\u5c40\u8bf4\u51fa\u6765(\u89c1 [DeskRegistry.reportsEnding]);
     * \u662f\u7684\u8bdd\u4efb\u52a1\u4e0d\u518d\u81ea\u5df1\u53d1\u300c\u4efb\u52a1\u5b8c\u6210\u300d\u3002\u4e00\u4e2a\u524d\u53f0\u90fd\u8fd8\u6ca1\u5efa\u8fc7\u65f6\u4e0d\u4e3a\u8fd9\u4e00\u95ee\u53bb\u5efa\u3002
     */
    val deskReportsEnding: (runKey: String, end: TaskState) -> Boolean =
        { runKey, end -> deskRegistry.isInitialized() && desks.reportsEnding(runKey, end) }

    /** \u5220\u5bf9\u8bdd(\u4fa7\u680f\u957f\u6309):\u505c\u6389\u5b83\u7684\u5f53\u524d\u4efb\u52a1\u5e76\u5220\u5de5\u4f5c\u533a(\u540c\u9879\u76ee\u5bf9\u8bdd\u4fdd\u7559\u5171\u4eab\u5de5\u4f5c\u533a),\u4fdd\u7559\u5b9a\u65f6\u4efb\u52a1\u3002 */
    val conversationDeleter: ConversationDeleter by lazy {
        val app = this
        ConversationDeleter(
            conversations, taskState.activeConversations,
            forgetRemoteTasks = { id ->
                if (com.orbit.assistant.core.remote.RemoteTaskService.isConversation(id)) remoteTasks.forget(id)
            },
            cancelTasks = { id -> taskState.runs.value.filter { it.conversationId == id }.forEach { TaskService.cancel(app, it.key) } },
            schedulesOf = { id -> TriggerRuntime.list(app).filter { it.threadId == id }.map { it.id } },
            deleteWorkspace = { id ->
                // \u5de5\u4f5c\u533a\u91cc\u6709\u9644\u4ef6\u3001\u7528\u6237\u53d1\u6765\u7684\u5c4f\u5e55\u3001\u4efb\u52a1\u5199\u7684\u6587\u4ef6;\u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u78b0\u5f97\u5230\u8fd9\u91cc,\u548c\u547d\u4ee4\u3001\u5bfc\u5165\u3001\u91cd\u7f6e\u4e92\u65a5\u7740\u5220
                SandboxDirs(app).deleteWorkspace(WorkspaceKey.Conversation(id))
            },
            isSharedWorkspace = { id -> workspaceResolver.isShared(id) },
            onDeleted = { id -> com.orbit.assistant.task.DeviceImportStore.get(app).removeConversation(id) },
        )
    }

    /** \u7528\u6237\u53d1\u6765\u7684\u5c4f\u5e55(\u8ddf\u7740\u5404\u81ea\u7684\u5bf9\u8bdd\u5b58\u5728\u5de5\u4f5c\u533a\u91cc)\u3002 */
    val userScreens: com.orbit.assistant.chat.UserScreenFiles by lazy { com.orbit.assistant.chat.UserScreenFiles(this) }

    /** \u5168\u5c40\u7684\u8be2\u95ee / \u81ea\u4e3b:\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd,\u8bbe\u7f6e\u9875\u548c\u5404\u4efb\u52a1\u5171\u7528\u3002 */
    val approvals: ApprovalStore by lazy { ApprovalStore(java.io.File(filesDir, "approvals.json")) }

    val appAccess: com.orbit.assistant.settings.AppAccessStore by lazy {
        com.orbit.assistant.settings.AppAccessStore(java.io.File(filesDir, "app-access.json"))
    }

    /** \u4e3b\u52a8\u80fd\u529b:\u901a\u77e5\u767d\u540d\u5355\u3001\u76d1\u542c\u4e0e\u672c\u673a\u6536\u4ef6\u7bb1\u3002 */
    val proactive by lazy {
        com.orbit.assistant.proactive.ProactiveRuntime.create(this,
            { com.orbit.assistant.proactive.AppGate.of(appAccess.current()) },
            appAccess.state.map { com.orbit.assistant.proactive.AppGate.of(it) }.distinctUntilChanged(),
            com.orbit.assistant.proactive.TriageHooks(
            target = { providers.proactiveTarget() }, model = { call -> providers.proactiveTargeted(call) },
            tokensToday = { usage.proactiveTokensToday() }, callsToday = { usage.proactiveCallsToday() },
            usageVersion = { usage.version }, busy = taskState.busy,
        )) { phone.shellManager.commandRunner }
    }

    /** \u9996\u9875\u63a8\u8350\u4efb\u52a1\u3002\u6587\u4ef6\u8fd8\u4e0d\u5b58\u5728\u65f6,\u7531\u754c\u9762\u7528\u5f53\u524d\u8bed\u8a00\u7684\u5185\u7f6e\u793a\u4f8b\u521d\u59cb\u5316\u4e00\u6b21\u3002 */
    val recommendedTasks: com.orbit.assistant.settings.RecommendedTaskStore by lazy {
        com.orbit.assistant.settings.RecommendedTaskStore(java.io.File(filesDir, com.orbit.assistant.settings.RecommendedTaskStore.FILE))
    }

    val savedChecklists by lazy {
        com.orbit.assistant.chat.SavedChecklistStore(
            java.io.File(filesDir, com.orbit.assistant.chat.SavedChecklistStore.FILE),
            com.orbit.assistant.settings.KeystoreKeyCipher("orbit-saved-checklists"),
        )
    }

    /** \u5168\u5c40\u7684\u8be2\u95ee / \u81ea\u4e3b\u548c\u5404\u4efb\u52a1\u81ea\u5df1\u7684\u90a3\u4e00\u4efd;\u5f00\u53d1\u8005\u9009\u9879\u91cc\u7684\u300c\u81ea\u4e3b\u6a21\u5f0f\u300d\u7ecf\u5b83\u6539\u3002 */
    val approvalControl: ApprovalControl by lazy { ApprovalControl(approvals) }

    /** \u5404 Run \u7684\u961f\u5217\u4e0e\u5c55\u793a\u72b6\u6001\u8ddf App \u8fdb\u7a0b\u8d70\uff0cService \u91cd\u5efa\u65f6\u7ee7\u7eed\u4f7f\u7528\u540c\u4e00\u4efd\u3002 */
    val taskState = TaskCenterState()

    /** \u957f\u671f\u4e2a\u4eba\u4e3b\u4f1a\u8bdd\u4e0e\u5176\u72ec\u7acb\u4efb\u52a1\uff0c\u7531\u8fdb\u7a0b\u6301\u6709\u3002 */
    val personal by lazy { com.orbit.assistant.personal.PersonalRuntime(this) }

    /** Orbit \u81ea\u5df1\u7684\u754c\u9762\u6b64\u523b\u770b\u4e0d\u770b\u5f97\u89c1\u3002 */
    val foreground = AppForeground()

    /** \u81ea\u8eab\u64cd\u4f5c\u7684\u8fdb\u7a0b\u5185 UI \u8bf7\u6c42(\u5f00 Orbit \u7684\u9875/\u6587\u4ef6);\u4efb\u52a1\u670d\u52a1\u53d1,MainActivity \u5904\u7406\u3002 */
    val selfUi = com.orbit.assistant.self.SelfUi()

    /** \u66f4\u65b0\u955c\u50cf:\u7528\u6237\u53ef\u589e\u5220\u6539\u6392\u5e8f;\u68c0\u67e5\u66f4\u65b0\u548c\u4e0b\u8f7d\u90fd\u6309\u5b83\u8d70,\u5b98\u65b9 GitHub \u59cb\u7ec8\u515c\u5e95\u3002 */
    val updateMirrors: com.orbit.assistant.about.UpdateMirrorStore by lazy {
        com.orbit.assistant.about.UpdateMirrorStore(java.io.File(filesDir, com.orbit.assistant.about.UpdateMirrorStore.FILE))
    }

    /** \u68c0\u67e5\u66f4\u65b0:\u67e5\u5230\u7684\u65b0\u7248\u672c\u8ddf\u8fdb\u7a0b\u8d70,\u4fa7\u680f\u3001\u8bbe\u7f6e\u9996\u9875\u3001\u5173\u4e8e\u9875\u7684\u7ea2\u70b9\u770b\u540c\u4e00\u4efd\u3002 */
    val updates: com.orbit.assistant.about.UpdateChecker by lazy {
        com.orbit.assistant.about.UpdateChecker(java.io.File(filesDir, "update-v1.json"), BuildConfig.VERSION_NAME,
            mirrorSettings = updateMirrors::snapshot,
            deviceAbis = android.os.Build.SUPPORTED_ABIS.toList())
    }

    internal val apkUpdater by lazy {
        com.orbit.assistant.about.ApkUpdater(this, mirrorSettings = updateMirrors::snapshot)
    }
    internal val automaticUpdates by lazy { com.orbit.assistant.about.AutomaticUpdates(this, apkUpdater) }

    /** \u6d6e\u5728\u522b\u7684 App \u4e0a\u7684\u60ac\u6d6e\u80f6\u56ca\u3002 */
    val capsule: CapsuleController by lazy { CapsuleController(this, taskState, foreground, resources.takeoverQueue) }

    /** Orbit \u81ea\u5df1\u7684\u6717\u8bfb\u64ad\u653e\u5668:\u5168\u8fdb\u7a0b\u4e00\u4e2a,\u804a\u5929\u91cc\u7684\u300c\u6717\u8bfb\u300d\u548c\u8bbe\u7f6e\u9875\u7684\u6d4b\u8bd5\u5171\u7528\u3002 */
    val voicePlayer by lazy { com.orbit.assistant.voice.VoicePlayer(this) }
    override val voiceSettings by lazy {
        com.orbit.assistant.settings.VoiceSettings(getSharedPreferences(FeatureFlags.PREFS, MODE_PRIVATE))
    }

    /** \u64ad\u653e\u5de5\u4f5c\u533a\u91cc\u7684\u4e00\u6bb5\u97f3\u9891(\u751f\u6210\u7ed3\u679c);\u8bfb\u4e0d\u5230\u65f6\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002 */
    private suspend fun playWorkspaceAudio(conversationId: String, path: String) {
        val prefix = com.orbit.assistant.core.workspace.SandboxPaths.WORKSPACE + "/"
        if (!path.startsWith(prefix)) return
        val rel = path.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return
        val dirs = com.orbit.assistant.cap.sandbox.SandboxDirs(this)
        val key = workspaceResolver.resolve(conversationId)
        val bytes = dirs.tree.shared {
            dirs.gate.openRead(dirs.workspace(key), rel).use { g ->
                if (g.size > 20L * 1024 * 1024) null else g.read(0, g.size.toInt())
            }
        } ?: return
        val mime = android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(path.substringAfterLast('.', "").lowercase())
            ?.takeIf { it.startsWith("audio/") } ?: "audio/wav"
        voicePlayer.play(bytes, mime)
    }

    /** \u5408\u6210\u4e00\u53e5\u8bdd\u5e76\u5728\u672c\u673a\u64ad\u653e;\u5173\u95ed\u6216\u672a\u914d\u7f6e\u65f6\u8df3\u8fc7,\u5931\u8d25\u4ea4\u7ed9\u804a\u5929\u9875\u663e\u793a\u3002 */
    internal suspend fun speak(
        text: String,
        synthesize: suspend (String) -> Unit = { words ->
            val voiceModels = com.orbit.assistant.voice.model.VoiceModelEnvironment.get(this)
            if (voiceModels.tts.migrated) {
                com.orbit.assistant.media.readAloudMigrated(
                    words,
                    voiceSettings,
                    this,
                    voiceModels.tts,
                    play = { model, requests, streaming -> voicePlayer.playRequests(model, requests, streaming) },
                )
            } else {
                com.orbit.assistant.media.readAloud(
                    words,
                    voiceSettings,
                    model = { choice, caps -> ProviderStore.get(this).ttsModel(choice, caps) },
                    play = { model, requests, streaming -> voicePlayer.playRequests(model, requests, streaming) },
                )
            }
        },
    ) = synthesize(text)

    /**
     * \u5728\u7cfb\u7edf\u64ad\u653e\u5668\u91cc\u6253\u5f00\u5de5\u4f5c\u533a\u7684\u4e00\u6bb5\u89c6\u9891:\u7ecf\u5173\u53e3\u590d\u5236\u5230\u7f13\u5b58\u4e2d\u8f6c\u533a\u518d\u4ea4\u51fa\u53bb,\u5de5\u4f5c\u533a\u672c\u8eab\u4e0d\u5f00\u653e\u3002
     * \u4e2d\u8f6c\u533a\u53ea\u7559\u6700\u8fd1\u4e00\u6b21\u7684\u526f\u672c(\u6362\u4e00\u6bb5\u64ad\u653e\u65f6\u5220\u6389\u4e0a\u4e00\u6bb5),\u5176\u4f59\u7684\u542f\u52a8\u65f6\u6e05\u6389\u3002
     */
    private suspend fun playWorkspaceVideo(conversationId: String, path: String) {
        val dirs = com.orbit.assistant.cap.sandbox.SandboxDirs(this)
        val root = java.io.File(cacheDir, VIDEO_PLAY_DIR)
        val staging = com.orbit.assistant.cap.web.UploadStaging(
            root,
            dirs.gate,
            maxFileBytes = com.orbit.assistant.media.AndroidVideoPort.MAX_BYTES,
            maxTotalBytes = com.orbit.assistant.media.AndroidVideoPort.MAX_BYTES,
        )
        val staged = dirs.tree.shared {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                root.listFiles()?.forEach { it.deleteRecursively() }
                staging.stage(dirs.workspace(workspaceResolver.resolve(conversationId)), listOf(path))
            }
        }
        val file = (staged as? com.orbit.assistant.cap.web.UploadStaging.Result.Ok)?.staged?.files?.firstOrNull() ?: return
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.videoplay", file)
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, "video/*")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
    }

    /** \u53d6\u5de5\u4f5c\u533a\u4e00\u6bb5\u89c6\u9891\u7684\u9996\u5e27\u5f53\u804a\u5929\u5361\u7247\u5c01\u9762(\u76f4\u63a5\u5728\u95f8\u95e8\u53e5\u67c4\u4e0a\u89e3\u7801,\u4e0d\u590d\u5236\u89c6\u9891);\u8bfb\u4e0d\u51fa\u6765\u8fd4\u56de null\u3002 */
    private suspend fun videoPoster(conversationId: String, path: String): android.graphics.Bitmap? =
        com.orbit.assistant.media.AndroidVideoPort(this, conversationId).poster(path, maxSide = 320)

    /** \u4eba\u5de5\u793a\u8303\u3002onCreate \u91cc\u5efa\u597d\uff1b\u5728\u90a3\u4e4b\u524d\u7684\u65e0\u969c\u788d\u4e8b\u4ef6\u4e0d\u91c7\u96c6\u3002 */
    lateinit var teach: TeachRuntime
        private set
    val teachReady: Boolean get() = ::teach.isInitialized

    /** \u5bf9\u8bdd\u9875\u7684\u72b6\u6001\u8ddf\u8fdb\u7a0b\u8d70:\u754c\u9762\u5173\u4e86\u518d\u6253\u5f00,\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u7684\u6b65\u9aa4\u8fd8\u5728\u3002 */
    val chat: ChatViewModel by lazy {
        val app = this
        ChatViewModel(
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            taskState.state,
            taskState.takeoverStage,
            object : TaskActions {
                override fun start(goal: String, conversationId: String) = TaskService.start(app, goal, conversationId)
                override fun steer(conversationId: String, messageId: String, text: String) = TaskService.start(app, text, conversationId, messageId)
                override fun enqueueFollowUp(conversationId: String, messageId: String, text: String, startIfIdle: Boolean) =
                    TaskService.enqueueFollowUp(app, conversationId, messageId, text, startIfIdle = startIfIdle)
                override fun cancelFollowUp(conversationId: String, messageId: String): Boolean =
                    app.followUpQueue.cancel(messageId) != null
                override fun drainFollowUps(conversationId: String) = TaskService.drainFollowUps(app, conversationId)
                override fun withdrawSteer(conversationId: String, messageId: String) = taskState.run(conversationId)?.withdrawSteer(messageId) ?: false
                override fun cancel() = TaskService.cancel(app)
                override fun resume() = TaskService.resume(app)
                override fun takeOver() = TaskService.takeOver(app)
                override fun handBack() = TaskService.handBack(app)
                override fun finishedMyself() = TaskService.finishedMyself(app)
                override fun skip() = TaskService.skip(app)
                override fun answer(text: String) = TaskService.answer(app, text)
                override fun approve(key: Int) = TaskService.approve(app, key)
                override fun decline(key: Int) = TaskService.decline(app, key)
                override fun show(conversationId: String) = taskState.show(conversationId)

                // \u6309\u4e0b\u90a3\u4e00\u523b\u5c31\u6362\u6210\u8be5\u5bf9\u8bdd\u4efb\u52a1\u7684\u7f16\u53f7:\u4e4b\u540e\u5207\u4e86\u5bf9\u8bdd\u3001\u6216\u90a3\u4e2a\u4efb\u52a1\u6362\u4e86,\u52a8\u4f5c\u4e5f\u4e0d\u4f1a\u843d\u5230\u522b\u7684\u4efb\u52a1\u4e0a
                private fun key(conversationId: String) = taskState.run(conversationId)?.key
                override fun cancelIn(conversationId: String) { key(conversationId)?.let { TaskService.cancel(app, it) } }
                override fun resumeIn(conversationId: String) { key(conversationId)?.let { TaskService.resume(app, it) } }
                override fun takeOverIn(conversationId: String) { key(conversationId)?.let { TaskService.takeOver(app, runKey = it) } }
                override fun handBackIn(conversationId: String) { key(conversationId)?.let { TaskService.handBack(app, runKey = it) } }
                override fun finishedMyselfIn(conversationId: String) { key(conversationId)?.let { TaskService.finishedMyself(app, runKey = it) } }
                override fun skipIn(conversationId: String) { key(conversationId)?.let { TaskService.skip(app, runKey = it) } }
                override fun answerIn(conversationId: String, text: String) { key(conversationId)?.let { TaskService.answer(app, text, it) } }
                override fun approveIn(conversationId: String, key: Int) { key(conversationId)?.let { TaskService.approve(app, key, it) } }
                override fun declineIn(conversationId: String, key: Int) { key(conversationId)?.let { TaskService.decline(app, key, it) } }
                override fun togglePipSoundIn(conversationId: String) { taskState.run(conversationId)?.togglePipSound() }
            },
            conversations,
            mainModels = com.orbit.assistant.chat.ui.ProviderMainModelCatalog(providers),
            // \u901a\u8bdd\u91cc\u5728\u7b49\u4e3b\u4eba\u56de\u8bdd\u65f6,\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4e0b\u4e00\u53e5\u5c31\u662f\u56de\u8bdd
            ownerAnswer = { id, text -> ownerQuestions.answerIn(id, text) },
            followUps = followUpQueue.changes,
            serviceBusy = taskState.busy,
            appLabel = { ConfirmationNotifier.appLabel(app, it) },
            // \u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u8fc7 App,\u6216\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668:\u753b\u4e2d\u753b\u624d\u6709\u753b\u9762\u53ef\u770b(\u53ea\u5efa\u4e86\u7a7a\u5c4f\u7684\u4e0d\u7b97)
            screenOpen = tasks.previewOpen
                .stateIn(scope, SharingStarted.Eagerly, tasks.agentAppShown.value || tasks.webScreenOpen.value),
            endedRunId = taskState.endedRunId,
            // \u6309\u5bf9\u8bdd\u53d6\u5b83\u81ea\u5df1\u7684\u4efb\u52a1,\u4e0d\u7528\u670d\u52a1\u5bf9\u5916\u90a3\u4e00\u4efd(\u5e76\u884c\u65f6\u90a3\u662f\u663e\u793a\u4e2d\u7684\u522b\u7684\u4efb\u52a1)
            liveRunId = { taskState.run(it)?.runId?.value },
            endedRunIds = taskState.endedRunIds,
            parallelFlag = { FeatureFlags.get(app).speedFlags().parallelTasks },
            shownTask = taskState.shownTask,
            activeConversations = taskState.activeConversations,
            runGoal = { taskState.run(it)?.goal },
            runState = { taskState.run(it)?.state },
            runStage = { taskState.run(it)?.takeoverStage },
            runNotes = memory.notes,
            learning = AppLearningActions(app, memory),
            memoryItems = memory.items(),
            // \u9644\u4ef6\u8fdb\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a,\u4e0d\u9700\u8981\u8fd0\u884c\u73af\u5883\u5df2\u51c6\u5907\u597d:\u8bbe\u5907\u652f\u6301\u5c31\u7ed9\u9644\u4ef6\u6309\u94ae
            sandboxReady = SandboxState.get(app).status.map { it !is SandboxStatus.Unsupported }
                .stateIn(scope, SharingStarted.Eagerly, SandboxState.get(app).status.value !is SandboxStatus.Unsupported),
            sharedFiles = taskState.sharedFiles,
            generatedAudios = taskState.audios,
            generatedVideos = taskState.videos,
            playAudio = { id, path -> playWorkspaceAudio(id, path) },
            generatedPhotos = taskState.photos,
            playVideo = { id, path -> playWorkspaceVideo(id, path) },
            videoPosterLoader = { id, path -> videoPoster(id, path) },
            activities = taskState.activities,
            steers = taskState.steers,
            summarizing = taskState.summarizing,
            importAttachments = { id, uris ->
                val sandbox = AndroidSandbox(app, SandboxState.get(app))
                val dirs = SandboxDirs(app)
                val key = workspaceResolver.resolve(id)
                val flags = FeatureFlags.get(app)
                Attachments.importInto(app, uris.map(Uri::parse), dirs.workspace(key), dirs.gate, dirs.tree,
                    freeBytes = sandbox::freeBytes, workspaceBytes = { sandbox.workspaceBytes(key) },
                    limits = AttachmentLimits(flags.attachmentMaxBytes(), flags.workspaceMaxBytes()))
            },
            describeAttachments = { uris -> AttachFiles.describe(app, uris) },
            deletionImpact = conversationDeleter::impact,
            removeConversation = { id -> followUpQueue.dropConversation(id); conversationDeleter.delete(id) },
            keptPage = pageKeeper.page,
            closeKept = { pageKeeper.close(com.orbit.assistant.core.cap.web.KeptPageClose.User) },
            branchWorkspace = AndroidBranchWorkspace(app),
            // \u6807\u9898\u540e\u9762\u52a0\u5f53\u524d\u754c\u9762\u8bed\u8a00\u7684\u300c\u5206\u652f\u300d\u540e\u7f00;\u6e90\u6807\u9898\u592a\u957f\u65f6\u5148\u622a\u77ed,\u540e\u7f00\u7559\u7740
            branchTitle = { base -> ChatCopy.branchTitle(base, tr(R.string.chat_branch_title_suffix)) },
            sharedDrafts = sharedDrafts,
            sharedDraftUri = { attachment ->
                sharedDrafts.attachmentFile(attachment.fileName)?.let { file ->
                    androidx.core.content.FileProvider.getUriForFile(
                        app, com.orbit.assistant.chat.AttachFilesProvider.authority(app.packageName), file, attachment.name,
                    ).toString()
                }.orEmpty()
            },
            paused = com.orbit.assistant.settings.OrbitPause.get(app)::paused,
            onPausedBlocked = {
                android.widget.Toast.makeText(app, tr(R.string.pause_blocked_task), android.widget.Toast.LENGTH_LONG).show()
            },
            teaching = { teach.blocksTasks() },
            onTeachingBlocked = {
                android.widget.Toast.makeText(app, tr(R.string.teach_blocked_task), android.widget.Toast.LENGTH_LONG).show()
            },
            voiceReady = voiceSettings.state.map { it.enabled && it.choice != null }
                .stateIn(scope, SharingStarted.Eagerly, voiceSettings.state.value.enabled && voiceSettings.state.value.choice != null),
            autoRead = voiceSettings.state.map { it.enabled && it.autoRead }
                .stateIn(scope, SharingStarted.Eagerly, voiceSettings.state.value.let { it.enabled && it.autoRead }),
            voicePlayback = voicePlayer.state,
            speakText = { text -> speak(text) },
            stopVoice = { voicePlayer.stop() },
            voiceFailed = voicePlayer::fail,
            projectStore = projects,
            projectDeletionImpact = projectDeleter::impact,
            removeProject = { pid ->
                projectDeleter.memberConversationIds(pid).forEach(followUpQueue::dropConversation)
                projectDeleter.delete(pid)
            },
            workspaceResolver = workspaceResolver,
            // \u804a\u5929\u8d70\u524d\u53f0:\u548c\u901a\u8bdd\u5171\u7528\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0\u4e0e\u8d26\u672c;\u6ca1\u914d\u601d\u8003\u6a21\u578b\u65f6\u4e3a null,\u53d1\u51fa\u53bb\u4f1a\u5f15\u5bfc\u53bb\u8bbe\u7f6e
            desk = com.orbit.assistant.chat.ui.DeskChatDeps(
                desk = { id -> desks.desk(id) },
                executor = { id, words -> desks.executor(id, words) },
                brain = { id, mainOverride ->
                    com.orbit.assistant.frontdesk.deskModel(app,
                        com.orbit.assistant.core.model.ModelSession.of(id), mainOverride)?.let { model ->
                        com.orbit.assistant.core.frontdesk.LlmBrain(
                            model,
                            com.orbit.assistant.core.frontdesk.DeskPrompt.user(
                                spoken = false, persona = com.orbit.assistant.frontdesk.deskPersona(app),
                            ),
                            com.orbit.assistant.core.frontdesk.DeskTools.specs(com.orbit.assistant.core.frontdesk.DeskToolSet.User)
                                .map(com.orbit.assistant.core.frontdesk.LlmBrain::toolSpec),
                            background = desks.background(id),
                            log = { Log.w("OrbitDesk", it) },
                        )
                    }
                },
                // \u524d\u53f0\u63a5\u7684\u65b0\u5bf9\u8bdd\u4e0d\u7ecf\u4efb\u52a1\u90a3\u8fb9\u8d77\u6807\u9898,\u8fd9\u91cc\u6309\u7b2c\u4e00\u53e5\u8bdd\u8d77\u4e00\u6b21;\u8f7b\u91cf\u6a21\u578b\u5728\u524d,\u4e3b\u6a21\u578b\u515c\u5e95,\u7528\u91cf\u8bb0\u5728\u8fd9\u6761\u5bf9\u8bdd\u4e0a
                title = { id, first ->
                    kotlinx.coroutines.withContext(conversations.meter(id)) {
                        com.orbit.assistant.chat.ConversationTitler.ensure(conversations, id, first, {
                            val session = com.orbit.assistant.core.model.ModelSession.of(id)
                            val models = tasks.modelSnapshot(session = session, context = this@OrbitApp,
                                mainOverride = conversations.settings(id).main)
                            listOfNotNull(models.light, models.main)
                        }, language = AppLanguage.resolved(this@OrbitApp).tag)
                    }
                },
            ),
        )
    }

    override fun onCreate() {
        super.onCreate()
        // One-time legacy voice migration before any migrated consumer is initialized; a failure retains legacy behavior.
        runCatching { migrateLegacyVoice() }
        // \u4e0a\u6b21\u8fdb\u7a0b\u5728\u590d\u5236\u6216\u7ed1\u5b9a\u5206\u4eab\u8349\u7a3f\u9014\u4e2d\u9000\u51fa\u65f6\u7559\u4e0b\u7684\u4e34\u65f6\u6587\u4ef6;\u76ee\u5f55\u81f3\u591a\u4fdd\u7559\u4e00\u4efd\u6709\u6548\u8349\u7a3f\u3002
        runCatching { sharedDrafts.cleanup() }
        scope.launch(Dispatchers.IO) {
            runCatching { updateMirrors.ensureLoaded() }
            runCatching { com.orbit.assistant.task.AndroidDeviceFiles.cleanupStaging(SandboxDirs(this@OrbitApp)) }
                .onFailure { Log.w("OrbitImport", "Could not clean device import staging", it) }
        }
        // \u754c\u9762\u4ee5\u5916\u7684\u6587\u5b57(\u901a\u77e5\u3001\u670d\u52a1\u3001\u60ac\u6d6e\u80f6\u56ca)\u6309 App \u8bed\u8a00\u53d6
        AppLanguage.applyDefaultLocale(this)
        UiText.source = ResourceTexts { AppLanguage.resources(this) }
        teach = TeachRuntime(this, taskState)
        teach.recover()
        registerActivityLifecycleCallbacks(foreground)
        val flags = FeatureFlags.get(this)
        // \u7528\u6237\u70b9\u4e86\u300c\u5b8c\u5168\u9000\u51fa\u300d:\u8fdb\u7a0b\u53ef\u80fd\u88ab\u65e0\u969c\u788d\u670d\u52a1\u91cd\u65b0\u62c9\u8d77\u3002\u80f6\u56ca\u7167\u6837\u63a5\u7ebf(\u5f00\u5173\u6309\u9000\u51fa\u7b97\u5173\u7740,\u89c1 CapsuleController),
        // \u4f46\u8fd0\u884c\u73af\u5883\u51c6\u5907\u548c\u6ca1\u7ed3\u675f\u7684\u8fd0\u884c\u7684\u5584\u540e\u5148\u4e0d\u505a,\u514d\u5f97\u521a\u9000\u51fa\u5c31\u5192\u51fa\u4e00\u6761\u901a\u77e5;\u7528\u6237\u4e0b\u6b21\u6253\u5f00 Orbit \u65f6\u8865\u4e0a(\u89c1 [resumeAfterQuit])\u3002
        val quit = flags.quitRequested()
        // \u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406:Orbit \u81ea\u5df1\u7684\u8fde\u63a5\u4ece\u7b2c\u4e00\u4e2a\u8bf7\u6c42\u8d77\u5c31\u6309\u5b83\u8d70;SOCKS \u4ee3\u7406\u7684\u8d26\u53f7\u5bc6\u7801\u7ecf\u5168\u8fdb\u7a0b\u7684\u8ba4\u8bc1\u5668\u7ed9
        com.orbit.assistant.settings.NetProxyStore.get(this)
        com.orbit.assistant.core.net.NetProxy.shared.installSocksAuth()
        // \u5185\u7f6e\u6d4f\u89c8\u5668:\u8bbe\u4e86\u4ee3\u7406\u624d\u7ed9 WebView \u8bbe\u4e0a(\u8bfb\u8bbe\u7f6e\u8981\u89e3\u5bc6,\u653e\u5230\u540e\u53f0;\u6ca1\u8bbe\u4ee3\u7406\u4e0d\u4e3a\u6b64\u52a0\u8f7d WebView)
        scope.launch(Dispatchers.IO) { runCatching { com.orbit.assistant.cap.web.WebProxy.apply(this@OrbitApp) } }
        capsule.start()
        if (!quit && flags.wakeWord() && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { startForegroundService(android.content.Intent(this, SherpaWakeService::class.java)) }
        }
        // \u5185\u7f6e\u52a9\u624b\u7684\u771f\u5b9e\u73b0,\u5e76\u5f00\u59cb\u770b\u7740\u52a9\u624b(Orbit \u8fdb\u7a0b\u8d77\u6765\u540e,\u8fd8\u6d3b\u7740\u7684\u52a9\u624b\u4f1a\u81ea\u5df1\u4ea4\u63a5 Binder)
        phone.shellManager.start()
        // \u8fde\u63a5\u4e00\u53ef\u7528\u5c31\u8865\u4e0a\u9ed8\u8ba4\u6253\u5f00\u7684\u51e0\u9879\u80fd\u529b
        phone.recovery.start()
        // \u544a\u8bc9\u5185\u7f6e\u52a9\u624b:Orbit \u88ab\u6740\u540e\u8981\u4e0d\u8981\u628a\u5b83\u62c9\u8d77\u6765(\u80f6\u56ca\u4e00\u76f4\u663e\u793a\u6216\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u624d\u8981;\u9000\u51fa\u671f\u95f4\u90fd\u4e0d\u8981)
        com.orbit.assistant.cap.phone.setup.RestoreWishSync(
            phone.hub, flags.capsuleModeChanges(), taskState.busy, phone.recoverySettings.consent,
            phone.recovery.accessibility,
            // \u5b8c\u5168\u9000\u51fa\u6216\u6682\u505c\u4e86 Orbit:\u90fd\u4e0d\u8ba9\u52a9\u624b\u628a Orbit \u62c9\u8d77\u6765
            kotlinx.coroutines.flow.combine(flags.quitChanges(), com.orbit.assistant.settings.OrbitPause.get(this).state) { q, p -> q || p },
        ).start()
        // \u4e0a\u6b21\u5f02\u5e38\u9000\u51fa\u65f6\u7559\u4e0b\u7684\u6539\u52a8(App \u88ab\u9759\u97f3)\u5728\u8fd9\u91cc\u6062\u590d
        scope.launch { taskRecovery.recover() }
        // \u4e0a\u6b21\u8fdb\u7a0b\u88ab\u6740\u65f6\u6ca1\u7ed3\u675f\u7684\u8fd0\u884c:\u73b0\u5728\u5c31\u6807\u4e3a\u4e2d\u65ad\u5e76\u544a\u77e5,\u4e0d\u7b49\u4efb\u52a1\u670d\u52a1\u8d77\u6765
        if (!quit) runRecovery.recover().let { if (it.isNotEmpty()) Log.w("OrbitTask", "${it.size} runs interrupted by process restart") }
        // \u7528\u6237\u5df2\u7ed1\u5b9a\u5e76\u6253\u5f00\u5fae\u4fe1\u6e20\u9053\u65f6\u6062\u590d\u76d1\u542c\uff1b\u5b8c\u5168\u9000\u51fa\u671f\u95f4\u7531\u5404\u8fd0\u884c\u5165\u53e3\u7edf\u4e00\u62d2\u7edd\u8865\u8d77
        wechat.ensureRunning()
        if (flags.proactive()) proactive.start(paused = quit)
        // \u5148\u5bf9\u4e00\u4e0b\u8bbe\u5907\u65f6\u533a;\u9000\u51fa\u671f\u95f4\u4e0d\u6392\u95f9\u949f,\u91cd\u65b0\u6253\u5f00\u65f6\u518d\u8865\u6392
        if (!quit) scope.launch(Dispatchers.IO) { runCatching { TriggerRuntime.syncTimeZone(this@OrbitApp); TriggerRuntime.rearm(this@OrbitApp) } }
        // \u81ea\u52a8\u5f52\u6863:\u592a\u4e45\u6ca1\u65b0\u6d88\u606f\u7684\u5bf9\u8bdd\u6536\u8fdb\u5f52\u6863(\u8bbe\u7f6e\u91cc\u5f00\u7740\u624d\u8dd1);\u9000\u51fa\u671f\u95f4\u7b49\u4e0b\u6b21\u6253\u5f00\u518d\u8865
        if (!quit) autoArchiveNow()
        // \u7ed9\u7535\u8111\u8dd1\u7684\u300c\u7ecf USB \u8fde\u63a5\u300d\u811a\u672c;\u987a\u5e26\u6e05\u6389\u4e0a\u6b21\u5f00\u673a\u7559\u4e0b\u7684 USB \u8fde\u63a5\u4fe1\u606f
        scope.launch(Dispatchers.IO) { runCatching { mcp.writeUsbScript() }.onFailure { Log.w("OrbitMcp", "cannot write USB script", it) } }
        // \u4e0a\u6b21\u5bfc\u51fa\u5199\u5230\u4e00\u534a\u88ab\u6740\u7559\u4e0b\u7684\u7a7a\u58f3\u6761\u76ee
        scope.launch { runCatching { ShareExporter(this@OrbitApp).cleanPending() } }
        // \u4e0a\u6b21\u5b58\u97f3\u4e50\u5e93\u5199\u5230\u4e00\u534a\u88ab\u6740\u7559\u4e0b\u7684\u7a7a\u58f3\u6761\u76ee
        scope.launch { runCatching { com.orbit.assistant.cap.audio.AudioExporter(this@OrbitApp).cleanPending() } }
        scope.launch { runCatching { com.orbit.assistant.media.AudioShareExporter(this@OrbitApp).cleanPending() } }
        // \u4e0a\u6b21\u5b58\u76f8\u518c\u5199\u5230\u4e00\u534a\u88ab\u6740\u7559\u4e0b\u7684\u7a7a\u58f3\u6761\u76ee
        scope.launch { runCatching { com.orbit.assistant.cap.image.ImageExporter(this@OrbitApp).cleanPending() } }
        // \u4e0a\u6b21\u5206\u4eab\u56fe\u7247\u3001\u89c6\u9891\u590d\u5236\u5230\u4e00\u534a\u88ab\u6740\u7559\u4e0b\u7684\u7a7a\u58f3\u6761\u76ee
        scope.launch { runCatching { com.orbit.assistant.media.ShareFileExporter(this@OrbitApp).cleanPending() } }
        // \u4e0a\u6b21\u5b58\u5f71\u7247\u5e93\u5199\u5230\u4e00\u534a\u88ab\u6740\u7559\u4e0b\u7684\u7a7a\u58f3\u6761\u76ee
        scope.launch { runCatching { com.orbit.assistant.media.VideoExporter(this@OrbitApp).cleanPending() } }
        // \u4e0a\u6b21\u8fdb\u7a0b\u7559\u4e0b\u7684\u7f51\u9875\u4e0a\u4f20\u526f\u672c
        scope.launch { runCatching { WebFiles.clearStale(this@OrbitApp, SandboxDirs(this@OrbitApp).gate) } }
        // \u4e0a\u6b21\u8fdb\u7a0b\u7559\u4e0b\u7684\u89c6\u9891\u64ad\u653e\u526f\u672c
        scope.launch(Dispatchers.IO) { runCatching { java.io.File(cacheDir, VIDEO_PLAY_DIR).deleteRecursively() } }
        // \u4e0a\u6b21\u8fdb\u7a0b\u4e0b\u8f7d\u5230\u4e00\u534a\u7684\u751f\u6210\u89c6\u9891
        scope.launch(Dispatchers.IO) { runCatching { java.io.File(cacheDir, com.orbit.assistant.media.AndroidVideoGenerationPort.CACHE_DIR).deleteRecursively() } }
        // \u66f4\u65b0\u5df2\u7ecf\u88c5\u4e0a\u540e,\u5173\u4e8e\u9875\u4e0b\u597d\u7684\u5b89\u88c5\u5305
        scope.launch(Dispatchers.IO) { runCatching { apkUpdater.dropInstalled() } }
        // \u8fd0\u884c\u73af\u5883\u6ca1\u51c6\u5907\u597d(\u9996\u6b21\u542f\u52a8\u3001Orbit \u5347\u7ea7\u540e)\u5c31\u5728\u540e\u53f0\u51c6\u5907,\u4e0d\u8054\u7f51\u3001\u5bf9\u7528\u6237\u4e0d\u53ef\u89c1
        if (!quit) RuntimePreparer.ensure(this)
        // \u6c99\u7bb1\u5c31\u7eea(\u542f\u52a8\u65f6\u5df2\u5c31\u7eea,\u6216\u521a\u88c5\u597d)\u5c31\u628a\u6280\u80fd\u76ee\u5f55\u6838\u5bf9\u4e00\u6b21:App \u66f4\u65b0\u5e26\u6765\u7684\u811a\u672c\u9a6c\u4e0a\u80fd\u7528
        scope.launch {
            SandboxState.get(this@OrbitApp).status.first { it is SandboxStatus.Ready }
            val state = SandboxState.get(this@OrbitApp)
            runCatching { SkillsSync.sync(SandboxDirs(this@OrbitApp)) { state.status.value is SandboxStatus.Ready } }
        }
    }

    /**
     * \u6309\u8bbe\u7f6e\u628a\u592a\u4e45\u6ca1\u6709\u65b0\u6d88\u606f\u7684\u5bf9\u8bdd\u6536\u8fdb\u5f52\u6863:\u542f\u52a8\u65f6\u8dd1\u4e00\u6b21,\u8bbe\u7f6e\u91cc\u6539\u4e86\u5929\u6570\u4e5f\u8dd1\u4e00\u6b21\u3002
     * \u6b63\u5728\u8dd1\u4efb\u52a1\u7684\u5bf9\u8bdd\u548c\u7528\u6237\u6b64\u523b\u5728\u770b\u7684\u5bf9\u8bdd\u4e0d\u52a8;\u4e4b\u540e\u518d\u6709\u65b0\u7684\u4e00\u8f6e\u5199\u8fdb\u6765\u4f1a\u81ea\u52a8\u53d6\u6d88\u5f52\u6863\u3002
     */
    fun autoArchiveNow() {
        val days = FeatureFlags.get(this).autoArchiveDays()
        if (days <= 0) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                AutoArchive.run(
                    conversations, days,
                    running = taskState.activeConversations.value,
                    currentId = (conversations.currentChat() as? CurrentChat.Open)?.id,
                    isRunning = { it in taskState.activeConversations.value },
                )
            }.onFailure { Log.w("OrbitChat", "could not auto archive conversations", it) }
        }
    }

    /** One-time legacy voice migration; builds the read-only snapshot without initializing [calls]. */
    private fun migrateLegacyVoice() {
        val environment = com.orbit.assistant.voice.model.VoiceModelEnvironment.get(this)
        val source = com.orbit.assistant.voice.model.LegacyVoiceSnapshotSource {
            val profileStore = com.orbit.assistant.calls.CallVoiceProfileStore.create(this)
            val activeProfileId = com.orbit.assistant.calls.CallSettings.create(this).state.value.activeVoiceProfileId
            com.orbit.assistant.voice.model.LegacyVoiceSnapshot(
                speech = speech.legacySnapshot(),
                tts = voiceSettings.legacySnapshot(),
                realtime = profileStore.legacySnapshot(activeProfileId),
            )
        }
        environment.migrateLegacy(source)
    }

    /** \u7528\u6237\u91cd\u65b0\u6253\u5f00 Orbit:\u8865\u4e0a\u9000\u51fa\u65f6\u7565\u8fc7\u7684\u542f\u52a8\u5de5\u4f5c(\u89c1 [com.orbit.assistant.OrbitQuit])\u3002 */
    fun resumeAfterQuit() {
        runRecovery.recover()
        RuntimePreparer.ensure(this)
        autoArchiveNow()
        mcp.ensureRunning()
        wechat.ensureRunning()
        if (FeatureFlags.get(this).proactive()) proactive.start(paused = false)
        scope.launch(Dispatchers.IO) {
            runCatching {
                TriggerRuntime.syncTimeZone(this@OrbitApp)
                TriggerRuntime.rearm(this@OrbitApp)
            }.onFailure { Log.w("OrbitTrigger", "could not restore schedules after quit", it) }
        }
    }
}

/** \u804a\u5929\u89c6\u9891\u5361\u7247\u70b9\u5f00\u65f6\u7684\u64ad\u653e\u526f\u672c\u76ee\u5f55(cacheDir \u4e0b);\u548c res/xml/video_playback_files.xml \u5bf9\u5e94\u3002 */
private const val VIDEO_PLAY_DIR = "videoplay"
