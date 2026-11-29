package com.orbit.assistant.task

import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import android.app.NotificationManager
import android.os.RemoteException
import android.util.Log
import android.widget.Toast
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.ConversationTitler
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.RunOutcome
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.trigger.ConditionOutcome
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.DeliveryState
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.settings.FeatureFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collectLatest
import com.orbit.assistant.pocket.LockTriggerPolicy
import com.orbit.assistant.task.TaskService.Companion.ID_ATTENTION
import com.orbit.assistant.task.TaskService.Companion.TAG
import com.orbit.assistant.task.TaskService.Companion.SHELL_DIED
import com.orbit.assistant.task.TaskService.Companion.start
import com.orbit.assistant.task.TaskService.Companion.cancel
import com.orbit.assistant.task.TaskService.Companion.answer
import com.orbit.assistant.task.TaskService.Companion.describe

// \u4efb\u52a1\u670d\u52a1:\u65b0\u4efb\u52a1\u5f00\u59cb\u3001\u547d\u540d\u5bf9\u8bdd\u4e0e\u8fd0\u884c\u542f\u52a8
/** \u6b63\u5728\u91c7\u96c6\u6216\u6682\u505c\u7684\u793a\u8303\u91cc\u4e0d\u5f00\u59cb\u4efb\u52a1\uff0c\u4e5f\u4e0d\u628a\u6392\u961f\u9879\u53d6\u8d70\u3002 */
internal fun TaskService.teachingBlocks(): Boolean {
    val app = application as? com.orbit.assistant.OrbitApp ?: return false
    return app.teachReady && app.teach.blocksTasks()
}

/** A start rejected before a TaskRun exists still has to close its external owners. */
internal fun TaskService.finishRejectedStart(triggerKey: String?, mcpExternalId: String?) {
    val reason = tr(R.string.teach_blocked_task)
    triggerKey?.let { TriggerRuntime.actionFailed(this, it, reason) }
    mcpExternalId?.let {
        (application as com.orbit.assistant.OrbitApp).remoteTasks.ended(
            it, TaskState.Failed(reason, FailKind.Environment), emptyList(),
        )
    }
}

internal fun TaskService.begin(newGoal: String, requestedConversation: String?,
    provenance: RunProvenance = RunProvenance(), triggerKey: String? = null,
    triggerActionGoal: String? = null, triggerThreadId: String? = null, mcpExternalId: String? = null, messageId: String? = null,
    channelPeer: ChannelPeer? = null, channelMessageId: String? = null, triggerCondition: String? = null, workflowAttemptId: String? = null,
    brief: String? = null) {
    if (pausedBlocks()) {
        finishPausedStart(provenance, triggerKey, mcpExternalId, workflowAttemptId, channelPeer, channelMessageId, followUp = null)
        return
    }
    if (teachingBlocks()) {
        finishRejectedStart(triggerKey, mcpExternalId)
        if (provenance.origin == RunOrigin.Ui) {
            android.widget.Toast.makeText(this, tr(R.string.teach_blocked_task), android.widget.Toast.LENGTH_LONG).show()
        }
        return
    }
    parallel = FeatureFlags.get(this).speedFlags().parallelTasks
    // \u540c\u4e00\u5bf9\u8bdd\u91cc\u6b63\u5728\u6267\u884c\u6216\u6392\u961f\u7684\u4efb\u52a1\u6536\u5230\u65b0\u539f\u8bdd\u65f6\uff0c\u4ea4\u7ed9\u5b83\u7684 Inbox\u3002
    requestedConversation?.let(center::byConversation)?.let { existing ->
        if (provenance.origin == RunOrigin.Ui) {
            if (messageId != null) existing.steer(newGoal, messageId) else existing.steer(newGoal)
            keepForeground()
            return
        }
    }
    // \u63d2\u8bdd\u5230\u7684\u65f6\u5019\u90a3\u4e2a\u4efb\u52a1\u5df2\u7ecf\u6536\u5c3e:\u4f5c\u4e3a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4e0b\u4e00\u4ef6\u4e8b,\u4e0d\u56e0\u670d\u52a1\u8fd8\u5728\u6536\u5c3e\u800c\u4e22\u6389\u3002
    // \u8d70\u540c\u4e00\u4e2a\u6301\u4e45\u961f\u5217:\u5373\u4f7f\u5bf9\u8bdd\u521a\u597d\u7a7a\u7740,\u4e5f\u5148\u5199\u76d8\u518d\u8ba4\u9886\u548c\u5f00\u59cb\u3002
    if (messageId != null && requestedConversation != null) {
        val item = QueuedFollowUp(messageId, requestedConversation, newGoal, System.currentTimeMillis(), QueuedSource.Fallback,
            provenance = provenance, channelPeer = channelPeer, channelMessageId = channelMessageId)
        startFollowUp(item)
        keepForeground()
        return
    }
    if (triggerKey != null && center.runs().any { it.triggerWindowKey == triggerKey &&
            it.conditionCheck == (triggerActionGoal != null) }) {
        keepForeground()
        return
    }
    startNew(newGoal, requestedConversation, provenance, triggerKey, triggerActionGoal, triggerThreadId, mcpExternalId,
        triggerCondition = triggerCondition, channelPeer = channelPeer, channelMessageId = channelMessageId, workflowAttemptId = workflowAttemptId,
        brief = brief)
}

/**
 * \u6d3b\u4efb\u52a1\u68c0\u67e5\u4e4b\u540e\u7684\u516c\u5171\u90e8\u5206:\u5efa/\u6392\u4e00\u4e2a\u4efb\u52a1\u3002[followUp] \u662f\u6392\u961f\u91cc\u53d6\u51fa\u6765\u7684\u9879(\u6216\u5f15\u5bfc fallback):
 * \u8fd0\u884c\u771f\u6b63 `markRunning` \u65f6\u624d\u7ed3\u675f\u5b83\u7684\u6301\u4e45\u6392\u961f\u751f\u547d\u5468\u671f;\u8fd9\u4e2a\u5bf9\u8bdd\u521a\u597d\u53c8\u6709\u4efb\u52a1\u65f6,tryStart \u4f1a\u5728\u540c\u4e00\u4e2a\u9501\u91cc\u628a\u5b83\u653e\u56de\u961f\u5217\u3002
 */
internal fun TaskService.startNew(newGoal: String, requestedConversation: String?,
    provenance: RunProvenance = RunProvenance(), triggerKey: String? = null,
    triggerActionGoal: String? = null, triggerThreadId: String? = null, mcpExternalId: String? = null,
    followUp: QueuedFollowUp? = null, triggerCondition: String? = null,
    channelPeer: ChannelPeer? = null, channelMessageId: String? = null, workflowAttemptId: String? = null,
    brief: String? = null) {
    if (pausedBlocks()) {
        finishPausedStart(provenance, triggerKey, mcpExternalId, workflowAttemptId, channelPeer, channelMessageId, followUp)
        return
    }
    if (teachingBlocks()) {
        finishRejectedStart(triggerKey, mcpExternalId)
        if (followUp != null) center.followUps.add(followUp)
        else if (provenance.origin == RunOrigin.Ui) {
            android.widget.Toast.makeText(this, tr(R.string.teach_blocked_task), android.widget.Toast.LENGTH_LONG).show()
        }
        return
    }
    parallel = FeatureFlags.get(this).speedFlags().parallelTasks
    // \u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1\u6b63\u5728\u8dd1\u3001\u5e76\u884c\u5173\u7740(\u6216\u5df2\u5230\u4e0a\u9650)\u65f6\u4e0d\u4e22:\u767b\u8bb0\u5904\u8ba9\u5b83\u6392\u5728\u540e\u9762,\u90a3\u4e2a\u4efb\u52a1\u6536\u5c3e\u65f6\u653e\u51fa\u6765\u3002
    // \u5bf9\u8bdd\u9875\u5148\u7b49\u670d\u52a1\u7a7a\u4e0b\u6765\u518d\u4ea4\u8fc7\u6765,\u4f46\u67e5\u5b8c\u5230\u4ea4\u5230\u4e4b\u95f4\u522b\u5904(\u5b9a\u65f6\u3001\u7535\u8111)\u53ef\u80fd\u5148\u5f00\u59cb\u4e86\u4e00\u4e2a,\u8fd9\u91cc\u540c\u6837\u6392\u4e0a
    val store = ConversationStore.shared(this)
    val conversationId = requestedConversation ?: store.newConversation()
    // \u5b9a\u65f6\u548c\u7535\u8111\u4ea4\u6765\u7684\u4efb\u52a1\u4e0d\u4e22:\u8fd9\u4e2a\u5bf9\u8bdd\u8fd8\u6709\u4efb\u52a1\u65f6\u6392\u5728\u5b83\u540e\u9762
    val queueHere = provenance.origin == RunOrigin.Trigger || provenance.origin == RunOrigin.Mcp || provenance.origin == RunOrigin.Channel
    when (val r = center.tryStart(conversationId, newGoal, queueInConversation = queueHere,
        channelPeer = channelPeer, channelMessageId = channelMessageId, followUp = followUp)) {
        StartResult.DuplicateChannelMessage -> acknowledgeChannel(channelPeer, channelMessageId)
        StartResult.DuplicateFollowUp -> keepForeground()
        StartResult.AlreadyRunningInConversation -> keepForeground()
        is StartResult.Queued -> {
            nameConversation(store, conversationId, newGoal, provenance)
            r.run.provenance = provenance
            r.run.triggerWindowKey = triggerKey
            r.run.triggerActionGoal = triggerActionGoal
            r.run.triggerCondition = triggerCondition
            r.run.triggerThreadId = triggerThreadId
            if (triggerKey != null) center.store.get(com.orbit.assistant.core.run.RunId(r.run.key))?.let {
                center.store.save(it.copy(triggerWindowKey = triggerKey, userText = triggerCondition))
            }
            r.run.mcpExternalId = mcpExternalId
            r.run.workflowAttemptId = workflowAttemptId
            r.run.brief = brief
            r.run.channelPeer = channelPeer
            r.run.channelMessageId = channelMessageId
            acceptChannel(r.run)
            acknowledgeChannel(channelPeer, channelMessageId)
            taskState._busy.value = true
            taskState._conversationId.value = conversationId
            // \u5148\u767b\u8bb0\u518d\u663e\u793a:\u754c\u9762\u6536\u5230\u5b83\u7684\u72b6\u6001\u65f6,\u4efb\u52a1\u5217\u8868\u91cc\u5df2\u7ecf\u6709\u5b83(\u5bf9\u8bdd\u3001\u539f\u8bdd)
            publishRuns()
            // \u6e05\u7a7a\u6210\u529f\u6807\u51c6\u3001\u8fd0\u884c\u7f16\u53f7,\u663e\u793a\u6392\u961f
            if (center.running().none { it.conversationId == conversationId }) r.run.show()
            r.run.queue(r.position)
            keepForeground()
        }
        is StartResult.Started -> {
            nameConversation(store, conversationId, newGoal, provenance)
            taskState._busy.value = true
            taskState._conversationId.value = conversationId
            // \u6e05\u7a7a\u6210\u529f\u6807\u51c6\u3001\u8fd0\u884c\u7f16\u53f7,\u72b6\u6001\u7f6e\u4e3a\u300c\u6b63\u5728\u51c6\u5907\u300d
            val run = r.run
            run.provenance = provenance
            run.triggerWindowKey = triggerKey
            run.triggerActionGoal = triggerActionGoal
            run.triggerCondition = triggerCondition
            run.triggerThreadId = triggerThreadId
            if (triggerKey != null) center.store.get(com.orbit.assistant.core.run.RunId(run.key))?.let {
                center.store.save(it.copy(triggerWindowKey = triggerKey, userText = triggerCondition))
            }
            run.mcpExternalId = mcpExternalId
            run.workflowAttemptId = workflowAttemptId
            run.brief = brief
            run.channelPeer = channelPeer
            run.channelMessageId = channelMessageId
            acceptChannel(run)
            acknowledgeChannel(channelPeer, channelMessageId)
            // \u5148\u767b\u8bb0\u518d\u663e\u793a:\u754c\u9762\u6536\u5230\u5b83\u7684\u72b6\u6001\u65f6,\u4efb\u52a1\u5217\u8868\u91cc\u5df2\u7ecf\u6709\u5b83(\u5bf9\u8bdd\u3001\u539f\u8bdd)
            publishRuns()
            run.show()
            val fg = foreground
            if (fg != null && fg !== run && fg in center.running()) keepForeground()
            else {
                foreground = run
                startInForeground(run, progressNotification(run, run.state.value))
            }
            launch(run, store)
        }
    }
}

/** \u7528\u6237(\u6216\u7535\u8111)\u5728\u65b0\u5bf9\u8bdd\u91cc\u4ea4\u6765\u7684\u7b2c\u4e00\u53e5\u8bdd:\u540e\u53f0\u8bf7\u6a21\u578b\u8d77\u4e00\u4e2a\u6807\u9898\u8bb0\u4e0b(\u53ea\u8d77\u4e00\u6b21,\u8d77\u4e0d\u51fa\u6765\u5c31\u4e0d\u8bb0)\u3002 */
internal fun TaskService.nameConversation(store: ConversationStore, id: String, first: String, provenance: RunProvenance) {
    if (provenance.origin != RunOrigin.Ui && provenance.origin != RunOrigin.Mcp && provenance.origin != RunOrigin.Channel) return
    scope.launch(Dispatchers.IO + store.meter(id)) {
        runCatching {
            val env = TaskEnvironment.of(this@nameConversation)
            // \u8d77\u6807\u9898\u4e5f\u5c5e\u4e8e\u8fd9\u6bb5\u5bf9\u8bdd,\u548c\u5bf9\u8bdd\u91cc\u7684\u4efb\u52a1\u7528\u540c\u4e00\u4e2a\u4f1a\u8bdd\u53f7
            val session = ModelSession.of(id)
            ConversationTitler.ensure(store, id, first, {
                val models = env.modelSnapshot(this@nameConversation, session, store.settings(id).main)
                listOfNotNull(models.light, models.main)
            }, language = AppLanguage.resolved(this@nameConversation).tag)
        }.onFailure { if (it is CancellationException) throw it }
    }
}

/** \u5df2\u7ecf\u5728\u524d\u53f0(\u6216\u5373\u5c06\u6536\u5c3e)\u65f6\u518d\u6b21\u8fdb\u5165\u524d\u53f0:\u7528\u524d\u53f0\u90a3\u4e2a\u4efb\u52a1\u7684\u8fdb\u5ea6\u901a\u77e5\u3002 */
internal fun TaskService.keepForeground() {
    val fg = foreground
    if (fg != null) startInForeground(fg, progressNotification(fg, fg.state.value))
    else startInForeground(null, preparingNotification())
}

internal fun TaskService.launch(run: TaskRun, store: ConversationStore) {
    val service = this
    // \u8fd9\u4e2a\u4efb\u52a1\u81ea\u5df1\u7684\u90a3\u4efd CPU \u9501:\u5f53\u573a\u62ff\u4e0a(\u5b9a\u65f6\u6d3e\u53d1\u6491\u7740\u7684\u90a3\u628a\u968f\u540e\u653e\u5f00),\u5230\u6536\u5c3e([run.job] \u7ed3\u675f)\u624d\u653e
    val cpu = KeepAwake(cpuWake.lease(), scope, keepThroughEnd = true).also { it.onState(run.state.value) }
    val waitingLockWatcher = scope.launch {
        run.state.collectLatest { state ->
            cpu.onState(state)
            if (LockTriggerPolicy.isWaiting(state)) {
                pocketGuard.lockWhileWaitingIfCovered {
                    LockTriggerPolicy.isWaiting(run.state.value) && run in center.running() &&
                        center.running().none { it !== run } && center.queued().isEmpty()
                }
            } else if (state is TaskState.Running) {
                pocketGuard.onTaskResumed()
            }
        }
    }
    val meter = store.meter(run.conversationId)
    run.job = scope.launch(meter) {
        center.markRunning(run)
        // \u5b9a\u65f6\u4efb\u52a1\u6ca1\u4eba\u5728\u573a,\u5361\u4f4f\u4e86\u6ca1\u4eba\u505c:\u8dd1\u8fc7\u8bbe\u7f6e\u91cc\u7684\u6700\u957f\u8fd0\u884c\u65f6\u95f4\u5c31\u505c\u4e0b(\u9ed8\u8ba4\u4e0d\u9650\u5236)
        val limitMinutes = if (run.triggerWindowKey != null) FeatureFlags.get(service).triggerRunMinutes() else null
        val result = try {
            val prior = runCatching { store.turns(run.conversationId) }.getOrDefault(emptyList()).map(::withKeptState)
            if (limitMinutes == null) run.execute(prior) else withTimeout(limitMinutes * 60_000L) { run.execute(prior) }
        } catch (e: TimeoutCancellationException) {
            if (limitMinutes != null) TaskState.Failed(tr(R.string.task_trigger_time_limit, limitMinutes), FailKind.TimeLimit)
            else TaskState.Cancelled
        } catch (e: CancellationException) {
            TaskState.Cancelled
        } catch (e: RemoteException) {
            run.shellDied = true
            TaskState.Failed(SHELL_DIED, FailKind.Environment)
        } catch (e: UnattendedLockException) {
            TaskState.Failed(e.message.orEmpty(), FailKind.Environment)
        } catch (e: com.orbit.assistant.core.device.access.AppAccessDenied) {
            val reason = when (e.code) {
                "app_blocked" -> tr(R.string.task_app_blocked, e.packageName ?: tr(R.string.task_app_this_app))
                "app_access_unavailable" -> tr(R.string.task_app_access_unavailable)
                "app_access_protected" -> tr(R.string.task_app_protected)
                else -> tr(R.string.task_app_unverified)
            }
            TaskState.Failed(reason, FailKind.Environment)
        } catch (e: Exception) {
            TaskState.Failed(tr(R.string.task_error, e.message ?: e::class.simpleName), FailKind.Environment)
        }
        // shell \u8fdb\u7a0b\u6ca1\u4e86,\u865a\u62df\u5c4f\u548c\u4e0a\u9762\u7684 App \u4e00\u8d77\u6ca1\u4e86;\u4efb\u52a1\u6ca1\u6cd5\u63a5\u7740\u505a
        val end = if (run.shellDied && result !is TaskState.Succeeded) TaskState.Failed(SHELL_DIED, FailKind.Environment) else result
        // \u505c\u4e0b\u4e86:\u754c\u9762\u5f53\u573a\u663e\u793a\u5df2\u505c\u6b62,\u4ea4\u4ee3\u968f\u540e\u8865\u4e0a(\u5148\u767b\u8bb0\u300c\u6b63\u5728\u6574\u7406\u300d,\u754c\u9762\u6536\u5230\u7ec8\u6001\u65f6\u5c31\u77e5\u9053\u8fd8\u6709\u8bdd\u8981\u6765)
        val draft = if (end == TaskState.Cancelled) run.draftText() else null
        val stopRunId = run.runId.value?.takeIf { end == TaskState.Cancelled && !run.conditionCheck && run.hasStopMaterial(draft) }
        stopRunId?.let { id -> taskState._summarizing.update { it + id } }
        run.mcpExternalId?.let { (application as com.orbit.assistant.OrbitApp).remoteTasks.ended(it, end, run.steers.value, run.runId.value, run.sharedFiles.value) }
        run.end(end)
        if (!run.conditionCheck) recordTurn(store, run, end, run.runId.value, run.sharedFiles.value, run.audios.value, run.photos.value, run.videos.value, run.joinedSteers(), run.usedGroups, run.joinedInterrupted(), run.joinedFinished())
        // Sequential workflows must know whether the step actually completed before dispatching the next one.
        // Reuse the existing outcome judge once; unknown/partial results remain for the user to resolve.
        val workflowJudged = if (run.workflowAttemptId != null) runCatching { run.settleOutcome(end, store) }.getOrNull() else null
        run.workflowAttemptId?.let { attempt ->
            withContext(Dispatchers.IO) {
                (application as com.orbit.assistant.OrbitApp).workflows.complete(attempt,
                    end is TaskState.Succeeded && workflowJudged?.outcome == RunOutcome.Done,
                    (end as? TaskState.Succeeded)?.answer.orEmpty(),
                    (end as? TaskState.Failed)?.reason ?: workflowJudged?.reason.orEmpty())
            }
        }
        stopRunId?.let { summarizeStop(run, it, draft, store) }
        if (end is TaskState.Failed && !run.conditionCheck) run.runId.value?.let { summarizeFailure(run, it, end.reason, store) }
        if (run.conditionCheck) {
            val outcome = if (end is TaskState.Succeeded) ConditionOutcome.parse(end.answer)
                else ConditionOutcome.Error((end as? TaskState.Failed)?.reason ?: tr(R.string.task_condition_interrupted))
            TriggerRuntime.checked(service, run.triggerWindowKey.orEmpty(), run.triggerActionGoal.orEmpty(),
                run.triggerThreadId.orEmpty(), outcome)
            if (outcome is ConditionOutcome.Error) {
                val failure = TaskState.Failed(tr(R.string.task_check_unfinished, outcome.reason), FailKind.Environment)
                recordTurn(store, run, failure, run.runId.value, audios = run.audios.value, videos = run.videos.value)
                runCatching { notifyResult(run, prepareResult(run, failure, "condition:${run.key}")) }
                    .onFailure { Log.w(TAG, "condition failure notification failed", it) }
            }
            center.markDelivered(run)
            if (outcome is ConditionOutcome.Error) withContext(NonCancellable) {
                pocketGuard.lockAfterStopIfCovered {
                    center.running().none { it !== run } && center.queued().isEmpty()
                }
            }
            onRunEnded(run, store)
            return@launch
        }
        val deliveryId = "result:${run.key}"
        run.clearTakeoverStage()
        synchronized(notifyLock) { getSystemService(NotificationManager::class.java).cancel(id(ID_ATTENTION, run)) }
        // \u5148\u53d1\u7ed3\u679c\u901a\u77e5,\u518d\u5728\u540e\u53f0\u5b66(\u63d0\u53d6\u8bb0\u5fc6\u3001\u8bb0\u6280\u80fd\u7ed3\u679c\u3001\u8d77\u8349\u6280\u80fd);\u7528\u8fdb\u7a0b\u7ea7\u4f5c\u7528\u57df,\u670d\u52a1\u9000\u51fa\u4e5f\u505a\u5b8c
        var delivered = false
        val app = applicationContext
        runCatching {
            // Persist the whole delivery before marking the result ready; recovery must know about its images too.
            // A storage failure skips sending but must still release this task's slot below.
            val delivery = prepareResult(run, end, deliveryId)
            center.markResult(run, describe(end).second, deliveryId, successful = end is TaskState.Succeeded)
            RunLearning.launchAfter(MemoryRuntime.of(service).scope + meter, {
                delivered = notifyResult(run, delivery) == DeliveryState.Delivered
                // \u5931\u8d25\u7ed3\u5c40\u4e0d\u9700\u8981\u989d\u5916\u5224\u5b9a,\u9001\u8fbe\u540e\u7acb\u5373\u7ed3\u675f\u5b9a\u65f6\u7a97\u53e3\u3002
                if (delivered && end !is TaskState.Succeeded) run.triggerWindowKey?.let { key ->
                    runCatching {
                        TriggerRuntime.actionFailed(app, key, describe(end).second)
                    }.onFailure { Log.w(TAG, "could not record trigger result", it) }
                }
            }) {
                // \u4ea4\u51fa\u4e4b\u540e:\u56de\u7b54\u6309\u7528\u6237\u7684\u8981\u6c42\u5224\u7ed3\u5c40(\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u548c\u8fd9\u4e00\u8f6e\u5bf9\u8bdd),\u53ea\u4ece\u529e\u6210\u7684\u5b66
                val judged = if (run.workflowAttemptId != null) workflowJudged else runCatching { run.settleOutcome(end, store) }.onFailure { Log.w(TAG, "outcome judging failed", it) }.getOrNull()
                // \u56de\u7b54\u5982\u5b9e\u8bf4\u6ca1\u529e\u6210\u3001\u53ea\u529e\u4e86\u4e00\u90e8\u5206\u7684,\u548c\u653e\u5f03\u4e00\u6837\u8bb0\u6210\u6ca1\u529e\u6210;\u6ca1\u5224\u6210\u7684\u7167\u4ea4\u51fa\u7b97
                val notDone = judged?.outcome == RunOutcome.Partial || judged?.outcome == RunOutcome.NotPossible
                if (delivered && notDone && end is TaskState.Succeeded) run.triggerWindowKey?.let { key ->
                    runCatching { TriggerRuntime.actionFailed(app, key, judged?.reason?.ifBlank { null } ?: describe(end).second) }
                        .onFailure { Log.w(TAG, "could not downgrade trigger result", it) }
                } else if (delivered && end is TaskState.Succeeded) run.triggerWindowKey?.let { key ->
                    runCatching { TriggerRuntime.delivered(app, key) }
                        .onFailure { Log.w(TAG, "could not record trigger result", it) }
                }
                if (run.provenance.origin == RunOrigin.Ui && run.workflowAttemptId == null) runCatching { run.learnAfter(end, judged?.outcome, store) }
                    .onFailure { Log.w(TAG, "learning after run failed", it) }
            }
        }.onFailure { Log.w(TAG, "result notification failed", it) }
        if (delivered) center.markDelivered(run)
        if (LockTriggerPolicy.shouldCheck(end)) {
            withContext(NonCancellable) {
                pocketGuard.lockAfterStopIfCovered {
                    center.running().none { it !== run } && center.queued().isEmpty()
                }
            }
        }
        onRunEnded(run, store)
    }
    // \u6536\u5c3e\u524d\u88ab\u53d6\u6d88(\u670d\u52a1\u9000\u51fa)\u3001\u653e\u51fa\u6765\u8fd8\u6ca1\u8dd1\u5c31\u88ab\u505c\u6389\u65f6,\u66ff\u5b83\u62ff\u7740\u7684\u5c4f\u5e55\u9501\u6ca1\u4ea4\u51fa\u53bb\u4e5f\u6ca1\u653e\u5f00:\u8fd9\u91cc\u653e\u5f00
    run.job?.invokeOnCompletion { waitingLockWatcher.cancel(); cpu.close(); run.wakeHandoff?.release(); run.wakeHandoff = null }
}
