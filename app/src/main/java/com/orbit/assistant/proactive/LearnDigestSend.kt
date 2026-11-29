package com.orbit.assistant.proactive

import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.proactive.DayResult
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.ProactiveCall
import com.orbit.assistant.core.proactive.NoticeNotes
import com.orbit.assistant.core.proactive.NotesResult
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

// \u5b66\u4e60:\u6c47\u603b\u6458\u8981\u4e0e\u7b14\u8bb0\u6458\u8981\u7684\u6a21\u578b\u8c03\u7528
/**
 * \u5f53\u65e5\u3001\u5468\u3001\u6708\u5f52\u7eb3\u5171\u7528\u7684\u53d1\u8bf7\u6c42:\u540c\u610f\u3001\u5efa\u6a21\u578b\u3001\u5931\u8d25\u540e\u505c\u4e00\u6bb5\u90fd\u548c\u522b\u7684\u6279\u4e00\u6837\u3002[begin] \u5728\u8bf7\u6c42\u53d1\u51fa\u524d\u8bb0\u4e0b\u5728\u505a\u54ea\u4e00\u4efd;
 * [request] \u8c03\u6a21\u578b;[apply] \u628a\u8bfb\u61c2\u4e86\u7684\u7ed3\u679c\u8bb0\u8fdb [pool],\u8fd4\u56de\u5199\u8fdb\u65e5\u5fd7\u7684\u4e00\u53e5;[tried] \u7ed9\u8fd9\u4e00\u4efd\u7684\u5931\u8d25\u6b21\u6570\u52a0\u4e00
 * (\u6a21\u578b\u56de\u4e86\u9519\u3001\u56de\u590d\u8bfb\u4e0d\u61c2\u624d\u7b97;\u6839\u672c\u6ca1\u8fde\u4e0a\u7684\u4e0d\u7b97)\u3002
 */
internal fun LearnRunner.sendRollup(
    scope: CoroutineScope, what: String, call: ProactiveCall, pool: DigestPool, begin: () -> Unit,
    request: suspend (ChatModel, String, java.time.ZoneId) -> DayResult, apply: (DayResult.Done) -> String, tried: () -> Unit,
) {
    val consented = consent() ?: return publish(LearnStatus.NeedsConsent)
    val built = try {
        hooks.model(call)
    } catch (e: Exception) {
        log("learn model unavailable: ${e.javaClass.simpleName}")
        failed(clock())
        return publish(LearnStatus.Waiting)
    }
    if (built == null) return publish(LearnStatus.NoModel)
    if (!consented.covers(built.target)) {
        log("$what not sent: target is not the consented one")
        return publish(LearnStatus.NeedsConsent)
    }
    val model = built.model
    val lang = language()
    val z = zone()
    begin()
    publish(LearnStatus.Sending)
    val job = scope.launch(start = CoroutineStart.LAZY) {
        val result = try {
            request(model, lang, z)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("$what request failed: ${e.javaClass.simpleName}")
            DayResult.Failed()
        }
        if (inFlight !== coroutineContext.job) return@launch
        inFlight = null
        slot.release(this@sendRollup)
        dayInFlight = null
        spanInFlight = null
        try {
            // \u9014\u4e2d\u88ab\u6e05\u7a7a\u8fc7\u7684(\u53e5\u5b50\u6362\u6210\u4e86\u65b0\u7684\u4e00\u4efd),\u8fd9\u6b21\u7684\u7ed3\u679c\u4e0d\u5199\u56de\u53bb
            val stillOk = digestPool === pool &&
                runCatching { on() && digest() && consent() == consented && consented.covers(hooks.target()) }.getOrDefault(false)
            if (!stillOk) {
                log("$what dropped: switch or consent changed")
            } else when (result) {
                is DayResult.Done -> {
                    val summary = apply(result)
                    saveDigest(pool)
                    failures = 0
                    holdUntilMs = 0L
                    val drops = result.dropped.entries.joinToString(",") { "${it.key}=${it.value}" }
                    log("$what: $summary" + if (drops.isEmpty()) "" else ", dropped $drops")
                }
                is DayResult.Failed -> {
                    failed(clock())
                    if (!result.unreachable) tried()
                    log("$what failed: unreachable=${result.unreachable}")
                }
                DayResult.BudgetExhausted -> budgetOutDay = dayOf(clock())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("$what apply failed: ${e.javaClass.simpleName}")
            failed(clock())
            tried()
        }
        // \u5148\u53eb\u7b49\u7740\u7684\u5224\u5b9a(\u5224\u5b9a\u5148),\u518d\u770b\u81ea\u5df1\u8fd8\u6709\u6ca1\u6709\u8981\u53d1\u7684
        slot.wakeOthers(this@sendRollup)
        evaluate()
    }
    slot.take(this)
    inFlight = job
    job.start()
}

/**
 * \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7684\u7b2c 1 \u7ea7:\u8fd9\u4e2a App \u8fd8\u6ca1\u5f52\u7eb3\u8fc7\u7684\u901a\u77e5\u539f\u6587(\u6700\u65e7\u7684\u5148\u53d1,\u4e00\u6279\u6700\u591a [LearnTuning.NOTES_BATCH_MAX] \u6bb5)\u4ea4\u7ed9\u6a21\u578b\u51fa\u51e0\u53e5\u8bdd\u3002
 * \u540c\u610f\u3001\u5efa\u6a21\u578b\u3001\u5931\u8d25\u540e\u505c\u4e00\u6bb5\u90fd\u548c\u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279\u4e00\u6837\u3002\u8fd9\u4e00\u6279\u56de\u6765\u4e4b\u540e:\u8bfb\u61c2\u4e86\u7684\u8bb0\u4e0b\u53e5\u5b50;\u6a21\u578b\u56de\u4e86\u9519\u3001\u56de\u590d\u8bfb\u4e0d\u61c2\u7684\u4e5f\u7b97\u505a\u8fc7
 * (\u4e0d\u518d\u53d1\u540c\u4e00\u6279);\u6839\u672c\u6ca1\u8fde\u4e0a\u7684\u3001\u88ab\u53d6\u6d88\u7684(\u9501\u5c4f\u3001\u5f00\u5173\u53d8\u4e86)\u4e0d\u7b97,\u7559\u7740\u4e0b\u6b21\u3002
 */
internal fun LearnRunner.sendNotes(scope: CoroutineScope, packageName: String) {
    val j = journal ?: return publish(LearnStatus.Waiting)
    val pool = loadedDigest() ?: return publish(LearnStatus.StoreUnavailable)
    val consented = consent() ?: return publish(LearnStatus.NeedsConsent)
    val batch = j.pending(packageName, LearnTuning.NOTES_BATCH_MAX)
    if (batch.isEmpty()) return publish(LearnStatus.Idle)
    val built = try {
        hooks.model(ProactiveCall.Notes)
    } catch (e: Exception) {
        log("learn model unavailable: ${e.javaClass.simpleName}")
        failed(clock())
        return publish(LearnStatus.Waiting)
    }
    if (built == null) return publish(LearnStatus.NoModel)
    if (!consented.covers(built.target)) {
        log("notes not sent: target is not the consented one")
        return publish(LearnStatus.NeedsConsent)
    }
    val model = built.model
    val lang = language()
    val z = zone()
    notesApp = packageName
    publish(LearnStatus.Sending)
    val job = scope.launch(start = CoroutineStart.LAZY) {
        val result = try {
            NoticeNotes(model, lang).note(packageName, batch, z)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("notes request failed: ${e.javaClass.simpleName}")
            NotesResult.Failed()
        }
        if (inFlight !== coroutineContext.job) return@launch
        inFlight = null
        slot.release(this@sendNotes)
        notesApp = null
        try {
            // \u9014\u4e2d\u88ab\u6e05\u7a7a\u8fc7(\u65e5\u5fd7\u3001\u53e5\u5b50\u6362\u6210\u4e86\u65b0\u7684\u4e00\u4efd)\u7684,\u8fd9\u6b21\u7684\u7ed3\u679c\u4e0d\u80fd\u5199\u56de\u53bb:\u90a3\u4f1a\u628a\u6e05\u6389\u7684\u4e1c\u897f\u5e26\u56de\u6765
            val stillOk = journal === j && digestPool === pool &&
                runCatching { on() && digest() && eligible(packageName) && consent() == consented && consented.covers(hooks.target()) }
                    .getOrDefault(false)
            if (!stillOk) {
                log("notes result dropped: switch, app or consent changed")
            } else when (result) {
                is NotesResult.Noted -> {
                    val before = pool.data()
                    val added = pool.add(packageName, batch, result.notes, z, clock())
                    pool.expire(dayOf(clock()))
                    // \u53e5\u5b50\u5b58\u4e0a\u4e86,\u624d\u628a\u539f\u6587\u6807\u6210\u300c\u505a\u8fc7\u4e86\u300d\u5e76\u5b58:\u4e2d\u9014\u8fdb\u7a0b\u6ca1\u4e86,\u6700\u574f\u662f\u540c\u4e00\u6279\u518d\u5f52\u7eb3\u4e00\u6b21,\u4e0d\u4f1a\u4e22
                    if (saveDigest(pool)) {
                        j.markNoted(batch)
                        saveJournal()
                        failures = 0
                        holdUntilMs = 0L
                        val drops = result.dropped.entries.joinToString(",") { "${it.key}=${it.value}" }
                        log("notes batch: ${batch.size} entries, $added notes" + if (drops.isEmpty()) "" else ", dropped $drops")
                    } else {
                        // \u53e5\u5b50\u6ca1\u5b58\u4e0a:\u8fd9\u4e00\u6279\u4e0d\u7b97\u505a\u8fc7\u3002\u539f\u6587\u8981\u662f\u7167\u6837\u6807\u6210\u300c\u505a\u8fc7\u4e86\u300d\u5e76\u5b58\u4e0b\u53bb,\u91cd\u542f\u540e\u53e5\u5b50\u6ca1\u6709\u3001\u539f\u6587\u4e5f\u4e0d\u518d\u6392\u961f,
                        // \u8fd9\u4e00\u6279\u5c31\u6c38\u8fdc\u4e22\u4e86\u3002\u5185\u5b58\u91cc\u7684\u53e5\u5b50\u4e5f\u9000\u56de\u53bb——\u7559\u7740\u7684\u8bdd,\u4e0b\u6b21\u518d\u5f52\u7eb3\u8fd9\u4e00\u6279\u5c31\u91cd\u4e86
                        restoreDigest(before)
                        failed(clock())
                        log("notes batch not kept: ${batch.size} entries, digest save failed")
                    }
                }
                is NotesResult.Failed -> {
                    failed(clock())
                    if (!result.unreachable) {
                        j.markNoted(batch)
                        saveJournal()
                    }
                    log("notes batch failed: ${batch.size} entries, unreachable=${result.unreachable}")
                }
                NotesResult.BudgetExhausted -> budgetOutDay = dayOf(clock())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("notes apply failed: ${e.javaClass.simpleName}")
            failed(clock())
        }
        // \u5148\u53eb\u7b49\u7740\u7684\u5224\u5b9a(\u5224\u5b9a\u5148),\u518d\u770b\u81ea\u5df1\u8fd8\u6709\u6ca1\u6709\u8981\u53d1\u7684
        slot.wakeOthers(this@sendNotes)
        evaluate()
    }
    slot.take(this)
    inFlight = job
    job.start()
}
