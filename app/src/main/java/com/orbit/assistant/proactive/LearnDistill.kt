package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.ContactDrop
import com.orbit.assistant.core.proactive.ExistingTopic
import com.orbit.assistant.core.proactive.LearnDrop
import com.orbit.assistant.core.proactive.LearnResult
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.ProactiveCall
import com.orbit.assistant.core.proactive.NoticeLearn
import com.orbit.assistant.core.proactive.TopicPool
import com.orbit.assistant.core.proactive.TriageGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

// \u5b66\u4e60:\u4e00\u6279\u901a\u77e5\u7684\u63d0\u70bc\u8c03\u7528\u4e0e\u7ed3\u679c\u843d\u5730
internal fun LearnRunner.evaluate() {
    try {
        evaluateOrThrow()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // \u5916\u9762\u7684\u4e1c\u897f(\u6a21\u578b\u914d\u7f6e\u3001\u7528\u91cf\u8d26\u672c)\u51fa\u9519\u4e0d\u80fd\u5e26\u57ae\u770b\u5b88(\u548c\u9501\u5c4f\u3001\u5224\u5b9a\u5728\u540c\u4e00\u4e2a\u4f5c\u4e1a\u91cc)
        log("learn evaluate failed: ${e.javaClass.simpleName}")
        // \u5df2\u5f00\u4e86\u4e00\u6279\u3001\u8bf7\u6c42\u5374\u6ca1\u53d1\u51fa\u53bb:\u51fa\u9519\u7684\u662f\u5916\u9762\u7684\u4e1c\u897f,\u4e0d\u662f\u8fd9\u6279,\u7559\u7740,\u505c\u4e00\u6bb5\u518d\u53d1
        if (inFlight == null && buffer.sending().isNotEmpty()) keepBatch(clock())
        // \u5df2\u7ecf\u5728\u53d1\u7684\u8bf7\u6c42\u4e0d\u52a8:\u8bfb\u4e00\u4e0b\u914d\u7f6e\u51fa\u9519\u4e0d\u8bf4\u660e\u5b83\u8be5\u505c(\u505c\u4e86\u5b83\u5df2\u7ecf\u7b97\u8fc7\u94b1,\u56de\u5934\u8fd8\u5f97\u518d\u53d1\u4e00\u904d)\u3002\u53ea\u662f\u8fd9\u4e00\u56de\u4e0d\u53d1\u65b0\u7684\u3002
        // \u4f46\u53ea\u5728\u786e\u5b9e\u6ca1\u9501\u5c4f\u65f6\u624d\u7559\u7740:\u9501\u5c4f\u72b6\u6001\u8bfb\u4e0d\u51fa\u6765\u3001\u6216\u9501\u7740,\u7167\u65e7\u505c——\u9501\u5c4f\u4e0d\u53d1\u662f\u786c\u89c4\u77e9
        if (inFlight != null && unlockedForSure()) publish(LearnStatus.Sending) else stopAndPublish(LearnStatus.Idle)
    }
}

/** \u9501\u5c4f\u72b6\u6001\u8bfb\u5f97\u51fa\u6765\u3001\u800c\u4e14\u6ca1\u9501\u3002\u8bfb\u4e0d\u51fa\u6765\u7684\u4e0d\u7b97\u3002 */
internal fun LearnRunner.unlockedForSure(): Boolean =
    try { !readLocked() } catch (e: CancellationException) { throw e } catch (e: Exception) { false }

internal fun LearnRunner.evaluateOrThrow() {
    val scope = host ?: return
    if (!on()) return stopAndPublish(LearnStatus.Off)
    if (suspended()) return stopAndPublish(LearnStatus.Suspended)
    if (readLocked()) return stopAndPublish(LearnStatus.Locked)
    when (TriageGate.of(true, consent(), hooks.target())) {
        TriageGate.NoModel -> return stopAndPublish(LearnStatus.NoModel)
        TriageGate.NeedsConsent -> return stopAndPublish(LearnStatus.NeedsConsent)
        else -> {}
    }
    if (inFlight != null) return publish(LearnStatus.Sending)
    // \u5f52\u7eb3\u90a3\u4efd\u4e0a\u56de\u6ca1\u5b58\u4e0a\u7684:\u6bcf\u6b21\u6709\u4e8b\u5148\u8865\u5b58\u4e00\u6b21(\u4e0d\u7b49\u5230\u53c8\u6709\u5f52\u7eb3\u8981\u505a)
    if (digestUnsaved) digestPool?.let(::saveDigest)
    // \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f00\u7740\u65f6,\u901a\u77e5\u65e5\u5fd7\u91cc\u8fd8\u6ca1\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3\u7684\u3001\u8be5\u505a\u5f53\u65e5\u5f52\u7eb3\u7684\u90a3\u4e00\u5929\u4e5f\u662f\u5f85\u529e
    val notesPending = digest() && (loadedJournal()?.pendingCount ?: 0) > 0
    val now = clock()
    val dayDue = dayToDigest(now)
    // \u5468\u3001\u6708\u5f52\u7eb3\u6392\u5728\u5f53\u65e5\u5f52\u7eb3\u540e\u9762:\u6709\u54ea\u4e00\u5929\u8be5\u505a,\u5148\u505a\u90a3\u4e00\u5929
    val spanDue = if (dayDue == null) spanToDigest(now) else null
    if (buffer.pendingCount == 0 && !notesPending && dayDue == null && spanDue == null) return publish(LearnStatus.Idle)
    if (hooks.busy.value) return publish(LearnStatus.Busy)
    if (!budgetLeft(now)) return publish(LearnStatus.BudgetUsedUp)
    if (held(now)) return publish(LearnStatus.Waiting)
    // \u5224\u5b9a\u90a3\u8fb9\u6b63\u5728\u53d1:\u7b49\u5b83\u53d1\u5b8c(\u5b83\u53d1\u5b8c\u4f1a\u53eb\u8fd9\u8fb9\u518d\u770b\u4e00\u904d)\u3002\u4e3b\u52a8\u80fd\u529b\u7684\u540e\u53f0\u8bf7\u6c42\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a
    if (slot.heldByOther(this)) return publish(LearnStatus.Waiting)
    // \u5148\u53d1\u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279;\u6ca1\u6709\u5230\u671f\u7684,\u518d\u770b\u5206\u6bb5\u5f52\u7eb3\u6709\u6ca1\u6709\u5230\u671f\u7684\u3002\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a\u8bf7\u6c42
    buffer.due(now, eligible)?.let { return send(scope, it) }
    // \u5f52\u7eb3\u90a3\u4efd\u8fd8\u662f\u6ca1\u5b58\u4e0a(\u4e0a\u9762\u521a\u8865\u5b58\u8fc7\u4e00\u6b21):\u4e0d\u53d1\u5206\u6bb5\u3001\u5f53\u65e5\u3001\u5468\u3001\u6708\u7684\u8bf7\u6c42(\u89c1 digestUnsaved)
    if (digestUnsaved && (notesPending || dayDue != null || spanDue != null)) return publish(LearnStatus.StoreUnavailable)
    if (notesPending) {
        journal?.due(now, eligible, LearnTuning.NOTES_DUE_COUNT, LearnTuning.NOTES_DUE_AGE_MS)?.let { return sendNotes(scope, it) }
    }
    dayDue?.let { (day, partial) -> return sendDay(scope, day, partial) }
    spanDue?.let { (kind, start, partial) -> return sendSpan(scope, kind, start, partial) }
    publish(LearnStatus.Waiting)
}

internal fun LearnRunner.send(scope: CoroutineScope, packageName: String) {
    val p = loadedPool() ?: return publish(LearnStatus.StoreUnavailable)
    val consented = consent() ?: return publish(LearnStatus.NeedsConsent)
    val events = buffer.begin(packageName)
    if (events.isEmpty()) return publish(LearnStatus.Idle)
    val built = try {
        hooks.model(ProactiveCall.Learn)
    } catch (e: Exception) {
        // \u5efa\u6a21\u578b(\u8981\u89e3\u5bc6 Key)\u51fa\u9519:\u4e0d\u662f\u8fd9\u6279\u7684\u95ee\u9898,\u7559\u7740;\u505c\u4e00\u6bb5\u518d\u8bd5,\u514d\u5f97\u6bcf\u6765\u4e00\u6761\u90fd\u518d\u51fa\u4e00\u6b21\u9519
        log("learn model unavailable: ${e.javaClass.simpleName}")
        keepBatch(clock())
        return publish(LearnStatus.Waiting)
    }
    if (built == null) {
        buffer.abort()
        return publish(LearnStatus.NoModel)
    }
    // \u95e8\u53e3\u67e5\u8fc7\u4e4b\u540e\u914d\u7f6e\u53ef\u80fd\u53d8\u4e86:\u5efa\u6a21\u578b\u7528\u7684\u4e0d\u662f\u540c\u610f\u8fc7\u7684\u90a3\u4e2a,\u5c31\u4e0d\u53d1(\u4e8b\u4ef6\u7559\u7740)
    if (!consented.covers(built.target)) {
        buffer.abort()
        log("learn not sent: target is not the consented one")
        return publish(LearnStatus.NeedsConsent)
    }
    val model = built.model
    val now = clock()
    // \u7ed9\u6a21\u578b\u770b\u7684\u8bdd\u9898,\u548c\u5b83\u56de\u590d\u91cc\u7684 t1… \u4e00\u4e00\u5bf9\u5e94;\u8bf7\u6c42\u9014\u4e2d\u88ab\u5220\u4e86\u7684,\u7528\u7684\u65f6\u5019\u4e22\u6389
    val allowSensitive = sensitive()
    // \u8fd9\u4e2a App \u81ea\u5df1\u5370\u8bc1\u8fc7\u7684\u6392\u5728\u524d\u9762:\u5b83\u591a\u534a\u8fd8\u5728\u63a8\u90a3\u4e9b\u9898\u6750,\u6a21\u578b\u770b\u5f97\u5230\u624d\u5f15\u7528\u5f97\u4e0a
    val shown = p.strongest(now, includeSensitive = allowSensitive, packageName = packageName).map { ExistingTopic(it.id, it.kind, it.label) }
    // \u8054\u7cfb\u4eba\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e0d\u8bf7\u6a21\u578b\u7ed9(\u7ed9\u4e86\u4e5f\u5b58\u4e0d\u4e0b)
    val contactsOn = loadedContacts() != null
    val lang = language()
    bump(packageName) { it.copy(batches = it.batches + 1) }
    publish(LearnStatus.Sending)
    // \u5148\u8bb0\u4e0b\u4f5c\u4e1a\u518d\u5f00\u59cb\u8dd1:\u8bf7\u6c42\u4f53\u91cc\u8981\u62ff\u5b83\u548c inFlight \u6bd4
    val job = scope.launch(start = CoroutineStart.LAZY) {
        // \u8fd9\u91cc\u629b\u51fa\u53bb\u4f1a\u5e26\u57ae\u6574\u4e2a\u770b\u5b88(\u9501\u5c4f\u3001\u5224\u5b9a\u90fd\u5728\u91cc\u9762):\u8bfb\u56de\u590d\u65f6\u51fa\u4e86\u610f\u5916\u4e5f\u53ea\u7b97\u8fd9\u6279\u5931\u8d25
        val result = try {
            NoticeLearn(model, lang, allowSensitive, contactsOn).learn(packageName, events, shown)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("learn request failed: ${e.javaClass.simpleName}")
            LearnResult.Failed()
        }
        // \u5df2\u7ecf\u4e0d\u662f\u5728\u53d1\u7684\u90a3\u4e00\u4e2a(\u88ab\u53d6\u6d88\u4e86,\u6a21\u578b\u5374\u8fd8\u662f\u56de\u6765\u4e86;\u65b0\u7684\u4e00\u6279\u53ef\u80fd\u5df2\u7ecf\u5728\u53d1):\u4ec0\u4e48\u90fd\u4e0d\u52a8
        if (inFlight !== coroutineContext.job) return@launch
        inFlight = null
        slot.release(this@send)
        // \u7528\u4e0a\u7ed3\u679c\u65f6\u4e5f\u4e00\u6837:\u51fa\u4e86\u610f\u5916\u5c31\u5f53\u8fd9\u6279\u5931\u8d25
        try {
            val stillOk = runCatching { on() && eligible(packageName) && consent() == consented && consented.covers(hooks.target()) }
                .getOrDefault(false)
            if (!stillOk) {
                buffer.abort()
                log("learn result dropped: switch, app or consent changed")
            } else when (result) {
                is LearnResult.Learned -> {
                    applyResult(p, packageName, result)
                    failures = 0
                    holdUntilMs = 0L
                }
                is LearnResult.Failed -> if (result.unreachable) keepBatch(clock()) else dropBatch(clock())
                LearnResult.BudgetExhausted -> {
                    buffer.abort()
                    budgetOutDay = dayOf(clock())
                }
            }
            val drops = (result as? LearnResult.Learned)?.dropped.orEmpty().entries.joinToString(",") { "${it.key}=${it.value}" }
            val why = (result as? LearnResult.Failed)?.let { if (it.unreachable) " unreachable" else if (it.unreadable) " unreadable" else "" }.orEmpty()
            log("learn batch: ${result.javaClass.simpleName}$why, ${events.size} events" + if (drops.isEmpty()) "" else ", dropped $drops")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("learn apply failed: ${e.javaClass.simpleName}")
            if (buffer.sending().isNotEmpty()) dropBatch(clock())
        }
        // \u5148\u53eb\u7b49\u7740\u7684\u5224\u5b9a(\u5224\u5b9a\u5148),\u518d\u770b\u81ea\u5df1\u8fd8\u6709\u6ca1\u6709\u8981\u53d1\u7684
        slot.wakeOthers(this@send)
        evaluate()
    }
    slot.take(this)
    inFlight = job
    job.start()
}

/** \u7528\u4e0a\u4e00\u6279\u7684\u7ed3\u679c:\u7528\u7684\u662f\u8fd9\u6279\u73b0\u5728\u7684\u6837\u5b50(\u70b9\u5f00\u3001\u5212\u6389\u53ef\u80fd\u662f\u53d1\u51fa\u4e4b\u540e\u624d\u5230\u7684)\u3002\u4e2d\u95f4\u6ca1\u6709\u6302\u8d77\u70b9\u3002 */
internal fun LearnRunner.applyResult(p: TopicPool, packageName: String, result: LearnResult.Learned) {
    val events = buffer.sending()
    val now = clock()
    // \u654f\u611f\u7c7b\u6309\u7528\u4e0a\u8fd9\u4e00\u523b\u7684\u5f00\u5173\u7b97:\u8bf7\u6c42\u9014\u4e2d\u5173\u6389\u4e86\u7684,\u6807\u4e86\u654f\u611f\u7684\u8fd9\u6b21\u4e5f\u4e0d\u6536
    val applied = p.apply(packageName, events, result.signals, now, zone(), allowSensitive = sensitive())
    // \u5148\u5b58\u8bdd\u9898,\u518d\u5b58\u8054\u7cfb\u4eba:\u8054\u7cfb\u4eba\u4e0a\u8fde\u7740\u7684\u8bdd\u9898\u843d\u76d8\u65f6,\u8bdd\u9898\u6c60\u91cc\u5f97\u5df2\u7ecf\u6709\u4e86(\u4e2d\u9014\u8fdb\u7a0b\u6ca1\u4e86\u4e5f\u4e0d\u4f1a\u7559\u4e0b\u6307\u7740\u7a7a\u5904\u7684\u8fde\u63a5)
    save(p)
    // \u8054\u7cfb\u4eba:\u8eab\u4efd\u8981\u7528\u6807\u9898,\u5f97\u5728 finish \u6e05\u6389\u6807\u9898\u4e4b\u524d\u7b97
    val contactDropped = HashMap(result.contactDropped)
    var contactsAccepted = 0
    val c = loadedContacts()
    if (c == null) {
        if (result.contacts.isNotEmpty()) contactDropped[ContactDrop.Off] = (contactDropped[ContactDrop.Off] ?: 0) + result.contacts.size
    } else {
        val r = c.apply(events, result.contacts, applied.byEvent, now, zone(), allowSensitive = sensitive())
        r.dropped.forEach { (k, v) -> contactDropped[k] = (contactDropped[k] ?: 0) + v }
        contactsAccepted = r.accepted
        if (c.maintain(now, p.all().map { it.id }.toSet()) || r.changed) saveContacts(c)
    }
    buffer.finish(applied.byEvent.mapKeys { (i, _) -> events[i].seq })
    lastDistilledAtMs = now
    bump(packageName) { f ->
        val dropped = HashMap(f.dropped)
        result.dropped.forEach { (k, v) -> dropped[k] = (dropped[k] ?: 0) + v }
        // \u6821\u9a8c\u8fc7\u4e86\u3001\u6c60\u5b50\u5374\u6ca1\u6536\u7684(\u8bf7\u6c42\u9014\u4e2d\u8bdd\u9898\u88ab\u5220\u3001\u654f\u611f\u7c7b\u5728\u9014\u4e2d\u5173\u6389)\u4e5f\u7b97\u4e22\u5f03
        if (applied.missing > 0) dropped[LearnDrop.NotApplied] = (dropped[LearnDrop.NotApplied] ?: 0) + applied.missing
        if (applied.blocked > 0) dropped[LearnDrop.Blocked] = (dropped[LearnDrop.Blocked] ?: 0) + applied.blocked
        val cd = HashMap(f.contactDropped)
        contactDropped.forEach { (k, v) -> cd[k] = (cd[k] ?: 0) + v }
        f.copy(
            distilled = f.distilled + events.size, accepted = f.accepted + applied.applied, dropped = dropped,
            contactsAccepted = f.contactsAccepted + contactsAccepted, contactDropped = cd,
        )
    }
}

/** \u8fd9\u6279\u6ca1\u5f52\u7eb3\u6210,\u4e22\u6389;\u8bb0\u4e00\u6b21\u5931\u8d25,\u505c\u4e00\u6bb5\u518d\u53d1\u4e0b\u4e00\u6279\u3002 */
internal fun LearnRunner.dropBatch(now: Long) {
    val pkg = buffer.sending().firstOrNull()?.packageName
    // \u5148\u505c\u4f4f\u518d\u52a8\u7f13\u51b2:\u7f13\u51b2\u4e00\u53d8\u5c31\u4f1a\u91cd\u65b0\u770b\u4e00\u904d,\u90a3\u65f6\u5df2\u7ecf\u5f97\u662f\u505c\u7740\u7684
    failed(now)
    buffer.fail()
    if (pkg != null) bump(pkg) { it.copy(failed = it.failed + 1) }
}

/** \u8fd9\u6279\u6ca1\u53d1\u6210\u3001\u4f46\u4e0d\u662f\u5b83\u7684\u95ee\u9898(\u6ca1\u8fde\u4e0a\u6a21\u578b\u3001\u5efa\u6a21\u578b\u51fa\u9519):\u7559\u7740\u5f85\u5f52\u7eb3;\u540c\u6837\u8bb0\u4e00\u6b21\u5931\u8d25,\u505c\u4e00\u6bb5\u518d\u53d1\u3002 */
internal fun LearnRunner.keepBatch(now: Long) {
    val pkg = buffer.sending().firstOrNull()?.packageName
    failed(now)
    buffer.abort()
    if (pkg != null) bump(pkg) { it.copy(failed = it.failed + 1) }
}

internal fun LearnRunner.failed(now: Long) {
    failures++
    holdUntilMs = now + LearnTuning.failureHoldMs(failures)
}

/** \u4e0a\u4e00\u6279\u6ca1\u5f52\u7eb3\u6210,\u8fd8\u5728\u505c\u7740\u3002\u949f\u88ab\u5f80\u56de\u62e8\u4e86(\u5269\u4e0b\u7684\u6bd4\u6700\u957f\u7684\u4e00\u7ea7\u8fd8\u957f)\u7684\u4e0d\u7b97\u3002 */
internal fun LearnRunner.held(now: Long): Boolean =
    failures > 0 && now < holdUntilMs && holdUntilMs - now <= LearnTuning.FAILURE_HOLD_MS.last()
