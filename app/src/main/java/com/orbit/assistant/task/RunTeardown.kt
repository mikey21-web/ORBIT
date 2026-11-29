package com.orbit.assistant.task

import android.util.Log
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.JudgedOutcome
import com.orbit.assistant.core.agent.LearnGate
import com.orbit.assistant.core.agent.OutcomeJudge
import com.orbit.assistant.core.agent.RunOutcome
import com.orbit.assistant.core.agent.StopSummary
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDrafter
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.learn.memory.MemoryExtractor
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.core.learn.memory.TaskMemoryRecorder
import com.orbit.assistant.core.learn.memory.UserUtterances
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.proactive.NoticeRuns
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.replay.RouteRecorder
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.learn.skills.SkillDrafter
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.tool.ToolIndex
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.knowledge.FileRouteStore
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.settings.MemorySwitches
import com.orbit.assistant.ui.ToolLabels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID

/** \u5b66\u4e60\u76f8\u5173\u7684\u4e00\u7ec4\u8fd0\u884c\u65f6\u4f9d\u8d56;\u7531 execute \u5f00\u5c40\u65f6\u62fc\u597d,\u6536\u5c3e/\u5b66\u4e60\u9636\u6bb5\u8bfb\u5b83\u3002 */
internal class LearnKit(
    val switches: MemorySwitches, val memory: MemoryStore?, val utterances: UserUtterances?, val dispatcher: ToolDispatcher,
    val agent: AgentLoop, val catalog: GuideCatalog, val knowledge: KnowledgeStore,
    val model: ChatModel, val light: ChatModel?, val runStore: RunStore?,
    val routesOn: Boolean, val priorTurns: List<Turn>,
)

/**
 * \u6536\u5c3e\u540e\u7684\u4ea4\u4ee3\u4e0e\u5b66\u4e60(\u65ad\u70b9\u4ea4\u4ee3\u3001\u505c\u6b62\u4ea4\u4ee3\u3001\u7ed3\u5c40\u5224\u5b9a\u3001\u8bb0\u5fc6\u63d0\u53d6\u3001\u8def\u7ebf\u8bb0\u5f55)\u3002\u539f TaskRun \u91cc\u7684\u5bf9\u5e94\u51fd\u6570\u6574\u4f53\u642c\u5230\u8fd9\u91cc\u3002
 * \u9700\u8981\u8bfb\u7684 TaskRun \u77ac\u65f6\u5b57\u6bb5\u7ecf lambda \u6ce8\u5165\u3002
 */
internal class RunTeardown(
    private val service: TaskService,
    private val conversationId: String,
    private val goal: String,
    private val state: TaskRunState,
    private val kit: () -> LearnKit?,
    private val env: TaskEnvironment,
    private val memoryRuntime: MemoryRuntime,
    private val snapshot: () -> TaskModelSnapshot?,
    private val routeStore: FileRouteStore,
    private val workflowAttemptId: () -> String?,
    private val noticeTainted: () -> Boolean,
    private val provenance: () -> RunProvenance,
) {
    /** \u771f\u6b63\u5931\u8d25\u540e\u7684\u65ad\u70b9\u4ea4\u4ee3:\u53ea\u6309\u8bb0\u5f55\u62fc,\u4e0d\u518d\u8bf7\u6a21\u578b,\u4e5f\u4e0d\u628a\u77ed\u5931\u8d25\u539f\u56e0\u6539\u5199\u6210\u6210\u529f\u3002 */
    suspend fun checkpointSummary(): String? {
        val k = kit()
        val runId = state._runId.value
        val recorded = withContext(Dispatchers.IO) {
            try {
                runId?.let { id -> k?.runStore?.events(id) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val events = recorded?.takeIf { StopSummary.worthSaying(it, null) } ?: synchronized(state.activityLog) { state.activityLog.toList() }
        if (!StopSummary.worthSaying(events, null)) return null
        val lang = com.orbit.assistant.i18n.AppLanguage.resolved(service).tag
        val labels = ToolLabels(knownTools())
        return StopSummary.plain(k?.agent?.taskText ?: goal, events, null, labels::label, {
            ConfirmationNotifier.appLabel(service, it)
        }, language = lang)
    }

    /**
     * \u7528\u6237\u505c\u6b62\u4e4b\u540e:\u6309\u8fd9\u6b21\u5df2\u7ecf\u505a\u4e86\u7684\u4e8b\u5199\u51e0\u884c\u4ea4\u4ee3(\u89c1 [StopSummary]),\u53ea\u8bfb\u8fd0\u884c\u8bb0\u5f55,\u4e0d\u518d\u64cd\u4f5c\u4efb\u4f55\u4e1c\u897f\u3002
     * \u8f7b\u91cf\u6a21\u578b\u4f18\u5148,\u6ca1\u914d\u7528\u4e3b\u6a21\u578b;\u6ca1\u6a21\u578b\u3001\u51fa\u9519\u3001\u8d85\u65f6\u5c31\u6309\u8bb0\u5f55\u76f4\u63a5\u62fc\u3002\u6ca1\u4ec0\u4e48\u53ef\u4ea4\u4ee3\u7684\u4e3a null\u3002
     */
    suspend fun stopSummary(draft: String?): String? {
        val k = kit()
        val runId = state._runId.value
        val recorded = withContext(Dispatchers.IO) { runId?.let { id -> runCatching { k?.runStore?.events(id) }.getOrNull() } }
        val events = recorded?.takeIf { e -> e.any { it is RunEvent.Activity } } ?: synchronized(state.activityLog) { state.activityLog.toList() }
        if (!StopSummary.worthSaying(events, draft)) return null
        // \u8fd8\u6ca1\u5b8c\u6210\u88c5\u914d\u5c31\u505c\u4e0b\u7684\u4e5f\u7528\u5f00\u5c40\u5feb\u7167\uff0c\u7edd\u4e0d\u5728\u6536\u5c3e\u65f6\u91cd\u8bfb\u5df2\u7ecf\u6539\u53d8\u7684\u8bbe\u7f6e\u3002
        val (main, light) = if (k != null) k.model to k.light else snapshot()?.let { it.main to it.light } ?: (null to null)
        val lang = com.orbit.assistant.i18n.AppLanguage.resolved(service).tag
        val labels = ToolLabels(knownTools())
        return StopSummary(light ?: main, main, language = lang).summarize(k?.agent?.taskText ?: goal, events, draft, labels::label) {
            ConfirmationNotifier.appLabel(service, it)
        }
    }

    /**
     * \u7ed3\u679c\u4ea4\u7ed9\u7528\u6237\u4e4b\u540e\u8c03\u7528(\u4e0d\u62d6\u6162\u3001\u4e0d\u6539\u4ea4\u51fa\u7684\u56de\u7b54):\u56de\u7b54\u6309\u7528\u6237\u7684\u8981\u6c42\u5224\u7ed3\u5c40([OutcomeJudge],\u8f7b\u91cf\u6a21\u578b\u4f18\u5148),
     * \u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u548c\u8fd9\u4e00\u8f6e\u5bf9\u8bdd;\u53ea\u6709\u529e\u6210\u7684([LearnGate])\u624d\u8bb0\u8def\u7ebf\u3001\u7ed9\u56de\u653e\u7684\u8def\u7ebf\u8bb0\u6210\u529f\u3002
     * \u653e\u5f03\u3001\u5931\u8d25\u3001\u53d6\u6d88\u7684\u4e0d\u5224(\u7ed3\u5c40\u5df2\u7ecf\u6e05\u695a),\u8fd4\u56de null;\u5224\u4e0d\u6210\u662f [RunOutcome.Unknown]\u3002
     */
    suspend fun settleOutcome(end: TaskState, conversations: ConversationStore): JudgedOutcome? {
        val k = kit() ?: return null
        if (end !is TaskState.Succeeded) return null
        val judged = OutcomeJudge(k.light ?: k.model, k.model).judge(k.agent.taskText ?: goal, end.answer, k.priorTurns)
        val runId = state._runId.value
        if (runId != null) withContext(Dispatchers.IO) {
            k.runStore?.append(runId, judged.event(System.currentTimeMillis()))
            if (BuildConfig.DEBUG) k.runStore?.mirrorToExternal(runId)
            runCatching { conversations.updateTurn(conversationId, runId) { it.copy(result = judged.outcome.wire) } }
                .onFailure { Log.w(TAG, "could not save run outcome", it) }
        }
        k.agent.noteOutcome(judged.outcome)
        // \u53ea\u6709\u529e\u6210\u7684\u624d\u8bb0\u6210\u8def\u7ebf;\u4ece\u843d\u76d8\u7684\u8fd0\u884c\u4e8b\u4ef6\u91cc\u53d6
        if (workflowAttemptId() == null && runId != null && LearnGate.shouldSaveRoute(k.routesOn, end, judged.outcome, runId, goal)) k.runStore?.let { s ->
            saveRoute(goal, withContext(Dispatchers.IO) { s.events(runId) }, k.dispatcher.index)
        }
        return judged
    }

    /**
     * \u7ed3\u679c\u901a\u77e5\u53d1\u51fa\u4e4b\u540e\u8c03\u7528:\u8bb0\u4e0b\u7528\u5230\u7684\u4e2a\u4eba\u6280\u80fd\u7684\u7ed3\u679c\u3001\u63d0\u53d6\u8bb0\u5fc6\u3001\u8d77\u8349\u6280\u80fd,\u63d0\u793a\u6302\u5230\u8fd9\u4e00\u8f6e\u7684\u7ed3\u679c\u5361\u7247\u4e0a\u5e76\u5b58\u8fdb\u5bf9\u8bdd\u3002
     * \u5728\u8fdb\u7a0b\u7ea7\u7684\u4f5c\u7528\u57df\u91cc\u8dd1,\u670d\u52a1\u9000\u51fa\u4e5f\u4e0d\u4e2d\u65ad\u3002
     */
    suspend fun learnAfter(end: TaskState, outcome: RunOutcome?, conversations: ConversationStore) {
        rememberTask()
        val k = kit() ?: return
        val runId = state._runId.value
        val learning = RunLearning(
            k.switches, k.memory, memoryRuntime.skills(), k.catalog,
            extractor = k.memory?.let { MemoryExtractor(k.light ?: k.model) },
            drafter = SkillDrafter(k.model),
            appDrafter = AppKnowledgeDrafter(k.light ?: k.model),
            appDrafts = memoryRuntime.appKnowledge(),
            screenMaps = memoryRuntime.screenMaps(),
            ids = { UUID.randomUUID().toString() },
            autoApprove = env.evalHooks.autoApproveSkillDrafts,
            yieldToForeground = { while (service.hasActiveRuns()) delay(500) },
        )
        val notes = learning.learn(RunAftermath(
            conversationId, runId, k.agent.taskText ?: goal, end, k.utterances.takeIf { k.memory != null }?.all.orEmpty(), k.dispatcher.savedChanges, k.agent.usedMemoryIds,
            k.dispatcher.definitions().map { it.name }.toSet(), k.dispatcher.index,
            events = { withContext(Dispatchers.IO) { runId?.let { k.runStore?.events(it) }.orEmpty() } },
            origin = provenance().origin,
            knowledge = k.knowledge,
            outcome = outcome ?: RunOutcome.Unknown,
            noticeTainted = noticeTainted() || k.agent.carriedObserved,
        ))
        if (runId == null || notes.memoryNotes.isEmpty() && notes.usedMemory.isEmpty() && notes.skillNotes.isEmpty()) return
        memoryRuntime.publish(notes)
        withContext(Dispatchers.IO) {
            runCatching {
                conversations.updateTurn(conversationId, runId) { it.copy(memoryNotes = notes.memoryNotes, usedMemory = notes.usedMemory, skillNotes = notes.skillNotes) }
            }.onFailure { Log.w(TAG, "could not save memory notes", it) }
        }
    }

    /**
     * \u4efb\u52a1\u7ed3\u675f\u4e4b\u540e:\u6309\u8fd9\u6b21\u8fd0\u884c\u7684\u4e8b\u4ef6\u8bb0\u4e00\u6761\u8de8\u4f1a\u8bdd\u6458\u8981(\u4e0d\u62d6\u6162\u4ea4\u4ed8,\u5931\u8d25\u4e0d\u5f71\u54cd\u4efb\u52a1\u7ed3\u5c40)\u3002
     */
    private suspend fun rememberTask() {
        val runId = state._runId.value ?: return
        val settings = memoryRuntime.settings()
        if (!settings.switches.value.taskMemoryEnabled) return
        val events = withContext(Dispatchers.IO) { runCatching { kit()?.runStore?.events(runId) }.getOrNull() } ?: return
        val labels = ToolLabels(knownTools())
        val recorded = TaskMemoryRecorder.record(goal, events, System.currentTimeMillis(), UUID.randomUUID().toString(), labels::label) {
            ConfirmationNotifier.appLabel(service, it)
        } ?: return
        val task = NoticeRuns.summary(recorded, events, noticeTurnInContext = noticeTainted())
        withContext(Dispatchers.IO) {
            if (!settings.switches.value.taskMemoryEnabled) return@withContext
            runCatching { memoryRuntime.taskMemory().add(task) }
                .onFailure { Log.w(TAG, "task memory not saved", it) }
        }
    }

    /** \u529e\u6210\u7684\u8fd0\u884c\u8bb0\u6210\u8def\u7ebf;\u8bb0\u4e0d\u6210(\u4e0d\u8be5\u8bb0\u3001\u5199\u76d8\u5931\u8d25)\u4e0d\u5f71\u54cd\u4efb\u52a1\u7ed3\u5c40\u3002 */
    private suspend fun saveRoute(goal: String, events: List<RunEvent>, tools: ToolIndex) = withContext(Dispatchers.IO) {
        runCatching {
            val route = RouteRecorder.record(goal, events, System.currentTimeMillis(), tools) ?: return@runCatching
            val versions = route.packages.mapNotNull { p ->
                runCatching { service.packageManager.getPackageInfo(p, 0).versionName }.getOrNull()?.let { p to it }
            }.toMap()
            routeStore.putReplacing(route.copy(appVersions = versions))
        }.onFailure { Log.w(TAG, "route not saved", it) }
    }

    private companion object {
        const val TAG = "OrbitTask"
    }
}
