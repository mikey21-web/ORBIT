package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.StopSummary
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.run.record.RunRecords
import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.DeliveryState
import com.orbit.assistant.core.run.Outbox
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunPhase
import com.orbit.assistant.core.run.RunStore
import com.orbit.assistant.core.run.StoredRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/** \u6062\u590d\u65f6\u8981\u544a\u8bc9\u5b9a\u65f6\u89e6\u53d1\u7684\u51e0\u4ef6\u4e8b;\u4ea7\u54c1\u91cc\u8f6c\u7ed9 [TriggerRuntime]\u3002 */
interface TriggerOutcomes {
    fun interrupted(key: String, reason: String)
    fun delivered(key: String)
    fun actionFailed(key: String, reason: String)
}

/**
 * \u5bf9\u300c\u4e2d\u65ad\u4e86\u7684\u8fd0\u884c\u300d\u7684\u5584\u540e:\u8865\u9001\u5df2\u6709\u7684\u56de\u590d\u3001\u72b6\u6001\u4e0d\u660e\u7684\u4e0d\u91cd\u53d1\u3001\u5426\u5219\u544a\u77e5\u300c\u8fd0\u884c\u4e2d\u65ad\u300d\u5e76\u5199\u8fdb\u5bf9\u8bdd\u3002
 * \u4e24\u4e2a\u5165\u53e3:\u8fdb\u7a0b\u91cd\u542f\u540e\u7684 [recover](App \u542f\u52a8\u548c\u4efb\u52a1\u670d\u52a1\u542f\u52a8\u90fd\u4f1a\u8c03,\u8fdb\u7a0b\u91cc\u53ea\u505a\u4e00\u6b21,\u540e\u5230\u7684\u4ec0\u4e48\u90fd\u4e0d\u505a;
 * App \u5148\u4e8e\u8fdb\u7a0b\u91cc\u4efb\u4f55\u670d\u52a1\u8d77\u6765,\u6240\u4ee5\u7b2c\u4e00\u6b21\u8c03\u7528\u65f6\u4e0d\u4f1a\u6709\u672c\u8fdb\u7a0b\u65b0\u5f00\u7684\u8fd0\u884c\u88ab\u8bef\u5224),
 * \u4ee5\u53ca\u4efb\u52a1\u670d\u52a1\u88ab\u9500\u6bc1\u3001\u8fdb\u7a0b\u8fd8\u5728\u65f6\u7684 [settleInterrupted]\u3002**\u4ece\u4e0d\u4ece\u4e2d\u95f4\u7eed\u8dd1**:\u5c4f\u5e55\u72b6\u6001\u56de\u4e0d\u53bb\u3002
 *
 * \u300c\u5df2\u544a\u77e5\u300d\u4e0d\u53e6\u8bbe\u5b57\u6bb5,\u770b\u9001\u8fbe\u8d26\u672c:\u6ca1\u6709\u56de\u590d\u7684\u8fd0\u884c\u8bb0\u7740 `interrupted:<\u8fd0\u884c>` \u7684\u63d0\u793a,\u72b6\u6001\u4e0d\u660e\u6216\u9001\u8fbe\u5931\u8d25\u7684\u8bb0\u7740\u5bf9\u5e94\u7684\u63d0\u793a;
 * \u6709\u8bb0\u5f55\u5c31\u4e0d\u518d\u5904\u7406\u3002\u56de\u590d\u9001\u8fbe\u4e86\u7684\u8fd0\u884c\u76f4\u63a5\u8f6c\u4e3a Ended\u3002\u6240\u4ee5\u4e24\u4e2a\u5165\u53e3\u3001\u591a\u6b21\u8c03\u7528\u90fd\u53ea\u544a\u77e5\u4e00\u6b21\u3002
 */
class RunRecovery(
    private val store: RunStore,
    private val outbox: Outbox,
    private val channels: (String) -> Channel?,
    private val triggers: TriggerOutcomes,
    private val conversations: ConversationStore,
    private val scope: CoroutineScope,
    private val records: RunRecords? = null,
    private val label: (String) -> String = { it },
    private val appLabel: (String) -> String = { it },
    private val languageTag: () -> String? = { null },
    private val scheduledLocalChannel: Channel? = null,
) {
    private val done = AtomicBoolean(false)
    private val lock = Mutex()

    /** \u6807\u8bb0\u5728\u8fd9\u91cc\u540c\u6b65\u505a\u5b8c(\u4e4b\u540e\u65b0\u5f00\u7684\u8fd0\u884c\u4e0d\u4f1a\u88ab\u78b0);\u5584\u540e\u5728 [scope] \u91cc\u6162\u6162\u505a\u3002\u8fd4\u56de\u8fd9\u6b21\u6807\u4e3a\u4e2d\u65ad\u7684\u8fd0\u884c,\u4e0d\u662f\u7b2c\u4e00\u6b21\u8c03\u7528\u5219\u4e3a\u7a7a\u3002 */
    fun recover(live: Set<RunId> = emptySet()): List<StoredRun> {
        if (!done.compareAndSet(false, true)) return emptyList()
        val interrupted = store.interruptUnfinished(live)
        settleInterrupted()
        return interrupted
    }

    /**
     * \u628a\u6240\u6709\u4e2d\u65ad\u4e86\u3001\u8fd8\u6ca1\u544a\u77e5\u8fc7\u7684\u8fd0\u884c\u5584\u540e\u4e00\u6b21\u3002\u4efb\u52a1\u670d\u52a1\u88ab\u9500\u6bc1\u65f6\u5f53\u573a\u8c03(\u8fdb\u7a0b\u8fd8\u5728,\u7528\u6237\u4e0d\u5fc5\u7b49\u5230\u4e0b\u6b21\u542f\u52a8\u624d\u77e5\u9053),
     * \u542f\u52a8\u65f6\u7684 [recover] \u4e5f\u4f1a\u626b\u4e00\u904d,\u63a5\u4f4f\u5f53\u573a\u6ca1\u505a\u5b8c\u5c31\u88ab\u6740\u7684\u3002
     */
    fun settleInterrupted() {
        scope.launch {
            lock.withLock {
                store.all().filter { it.phase == RunPhase.Interrupted && !told(it) }
                    .forEach { run -> runCatching { settle(run) } }
            }
        }
    }

    private fun resultId(run: StoredRun) = run.deliveryId ?: "result:${run.id.value}"
        .takeIf { run.channelPeer != null && outbox.get(it)?.delivery is Delivery.Result }

    private fun noticeIds(run: StoredRun) =
        if (resultId(run) != null) listOf("uncertain:${resultId(run)}", "failed:${resultId(run)}")
        else listOf("interrupted:${run.id.value}")

    private fun told(run: StoredRun) = noticeIds(run).any { outbox.get(it) != null }

    private suspend fun settle(run: StoredRun) {
        run.triggerWindowKey?.let { triggers.interrupted(it, "run interrupted before the result was confirmed") }
        val peer = run.channelPeer ?: ChannelPeer(LocalChannel.ID, "phone-owner", run.threadId)
        val scheduledChannel = scheduledLocalChannel.takeIf {
            peer.channelId == LocalChannel.ID && run.triggerWindowKey != null
        }
        val channel = scheduledChannel ?: channels(peer.channelId) ?: return
        val deliveryId = resultId(run)
        val prior = deliveryId?.let(outbox::get)
        val reply = run.reply ?: (prior?.delivery as? Delivery.Result)?.text
        if (reply != null && deliveryId != null) {
            val result = prior?.delivery as? Delivery.Result
                ?: Delivery.Result(deliveryId, run.threadId, reply, restored = true, title = tr(R.string.recovered_result))
            val state = ResultDelivery.send(outbox, channel, peer, result)
            when (state) {
                DeliveryState.Delivered -> finish(run, reply)
                else -> Unit // ResultDelivery has recorded the failure/uncertainty notice for the entire batch.
            }
        } else {
            val said = run.userText ?: run.goal
            val turnId = "interrupted:${run.id.value}"
            if (conversations.turns(run.threadId).none { it.runId == turnId }) {
                val reason = tr(R.string.recover_interrupted_turn)
                val summary = interruptedSummary(run, said)
                conversations.append(run.threadId, Turn(said, listOfNotNull(reason, summary).joinToString("\n"), "failed", runId = turnId))
            }
            outbox.deliver(channel, peer, Delivery.Notice(turnId, run.threadId,
                tr(R.string.recover_interrupted, said.take(40))))
        }
    }

    /** \u53ea\u8bfb\u4e0a\u6b21\u843d\u76d8\u7684\u4e8b\u4ef6\u8865\u4ea4\u4ee3;\u8bb0\u5f55\u5df2\u6e05\u7406\u6216\u8bfb\u4e0d\u51fa\u65f6\u4ecd\u4fdd\u7559\u901a\u7528\u4e2d\u65ad\u539f\u56e0\u3002 */
    private suspend fun interruptedSummary(run: StoredRun, said: String): String? {
        val id = run.recordId ?: return null
        val events = try {
            records?.events(id).orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        if (!StopSummary.worthSaying(events, null)) return null
        val text = StopSummary.plain(said, events, null, label, appLabel, language = languageTag())
        return text.take(RECOVERY_SUMMARY_CHARS) + if (text.length > RECOVERY_SUMMARY_CHARS) "…" else ""
    }

    private fun finish(run: StoredRun, reply: String) {
        store.save(run.copy(phase = RunPhase.Ended, roundInProgress = false))
        run.triggerWindowKey?.let { key ->
            if (run.runSucceeded == false) triggers.actionFailed(key, reply) else triggers.delivered(key)
        }
    }

    private companion object {
        const val RECOVERY_SUMMARY_CHARS = 2_400
    }
}
