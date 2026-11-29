package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.DigestData
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.ProactiveCall
import com.orbit.assistant.core.proactive.NoticeDay
import com.orbit.assistant.core.proactive.LearnLevel
import com.orbit.assistant.core.proactive.SourceTier
import com.orbit.assistant.core.proactive.DigestLevel
import com.orbit.assistant.core.proactive.DigestLine
import com.orbit.assistant.core.proactive.DigestView
import com.orbit.assistant.core.proactive.DigestViewLine
import com.orbit.assistant.core.proactive.DigestsView
import com.orbit.assistant.core.proactive.NoticeSpan
import com.orbit.assistant.core.proactive.SpanKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_ALL
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_NOTE
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_DAY
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_WEEK
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_MONTH
import com.orbit.assistant.proactive.LearnRunner.Companion.AUTO_SPANS_MAX

// \u5b66\u4e60:\u65e5/\u5468/\u6708\u6458\u8981\u7684\u8bfb\u5199\u3001\u5220\u9664\u4e0e\u89e6\u53d1
/**
 * \u4efb\u52a1\u8bfb\u5b58\u7740\u7684\u5f52\u7eb3\u7528([NoticeSource.digests]):\u5404\u5929(\u5404\u5468\u3001\u5404\u6708)\u7684\u5f52\u7eb3,\u65b0\u7684\u5728\u524d;\u6bcf\u4efd\u53ea\u7ed9\u4f9d\u636e\u7684 App \u6863\u4f4d\u90fd\u591f\u683c\u7684\u53e5\u5b50,
 * \u4e00\u53e5\u90fd\u7ed9\u4e0d\u51fa\u6765\u7684\u90a3\u4efd\u4e0d\u5217\u3002\u6761\u4ef6\u548c [notices] \u4e00\u6837;\u5b58\u7740\u7684\u90a3\u4efd\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e3a null\u3002\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002
 */
internal fun LearnRunner.digests(which: DigestLevel, level: LearnLevel, tier: (String) -> SourceTier): DigestsView? {
    if (!on() || suspended() || !digest() || level.intoTasks.isEmpty()) return null
    val ok: (String) -> Boolean = { eligible(it) && tier(it) in level.intoTasks }
    val pool = freshDigest() ?: return null
    var withheld = 0
    fun view(start: Long, end: Long, madeAtMs: Long, partial: Boolean, lines: List<DigestLine>, leftOut: Int): DigestView? {
        val (given, rest) = lines.filter { it.apps.isNotEmpty() }.partition { it.apps.all(ok) }
        withheld += rest.size
        return if (given.isEmpty()) null else DigestView(start, end, madeAtMs, partial, given.map { DigestViewLine(it.text, it.apps) }, leftOut)
    }
    val out = when (which) {
        DigestLevel.Day -> pool.days().mapNotNull { view(it.day, it.day, it.madeAtMs, it.partial, it.lines, it.leftOut) }
        DigestLevel.Week -> pool.spans(SpanKind.Week).mapNotNull { view(it.start, it.start + 6, it.madeAtMs, it.partial, it.lines, it.leftOut) }
        DigestLevel.Month -> pool.spans(SpanKind.Month).mapNotNull {
            val cover = DigestPool.monthCover(it.start)
            view(cover.first, cover.last, it.madeAtMs, it.partial, it.lines, it.leftOut)
        }
    }
    return DigestsView(out, withheld)
}

/**
 * \u8981\u62ff\u5f52\u7eb3\u53bb\u7528(\u7ed9\u4efb\u52a1\u3001\u6311\u8be5\u505a\u54ea\u4e00\u4efd)\u4e4b\u524d:\u8fc7\u4e86\u7559\u5b58\u671f\u7684\u5148\u53bb\u6389,\u6709\u53bb\u6389\u7684\u5c31\u5b58\u3002
 * \u5230\u671f\u4e0d\u9760\u5b9a\u65f6\u5668(\u606f\u5c4f\u4e0d\u5e72\u6d3b),\u8c01\u6765\u8bfb\u8c01\u5148\u6e05——\u4e0d\u7136\u4e0d\u5f00\u300cOrbit \u77e5\u9053\u4e86\u4ec0\u4e48\u300d\u90a3\u4e00\u9875,\u8fc7\u671f\u7684\u5f52\u7eb3\u7167\u6837\u4f1a\u88ab\u5e26\u8fdb\u4efb\u52a1\u3002
 */
internal fun LearnRunner.freshDigest(): DigestPool? = loadedDigest()?.also { if (it.expire(dayOf(clock()))) saveDigest(it) }

/** \u6ca1\u8bfb\u51fa\u6765\u65f6\u8bfb\u4e00\u6b21;\u8bfb\u4e0d\u51fa\u6765(\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528\u3001IO)\u4e3a null,\u4e0b\u6b21\u518d\u8bd5,\u7edd\u4e0d\u62ff\u7a7a\u7684\u53bb\u76d6\u6587\u4ef6\u3002 */
internal fun LearnRunner.loadedDigest(): DigestPool? {
    digestPool?.let { return it }
    return try {
        DigestPool(digestStore.load()).also {
            digestPool = it
            notesFlow.value = it.all()
            daysFlow.value = it.days()
            weeksFlow.value = it.spans(SpanKind.Week)
            monthsFlow.value = it.spans(SpanKind.Month)
            removedFlow.value = removedOf(it)
            removedDaysFlow.value = it.removedDays()
            // \u8bb0\u7740\u7684\u8fd8\u6ca1\u843d\u76d8\u7684\u5220\u9664(\u5f53\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u3001\u5220\u4e86\u6ca1\u5b58\u4e0a\u7684):\u73b0\u5728\u8865\u505a\u3002\u5b58\u4e0a\u4e86\u624d\u4ece\u8bb0\u7740\u7684\u91cc\u9762\u5212\u6389(\u89c1 saveDigest)
            val pending = purges.digestPurges
            if (pending.isNotEmpty()) {
                applyDigestPurges(it, pending)
                digestPurgesApplied = digestPurgesApplied + pending
                saveDigest(it)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn digest unavailable: ${e.javaClass.simpleName}")
        null
    }
}

/** \u5b58\u4e0a\u4e86\u8fd4\u56de true\u3002 */
internal fun LearnRunner.saveDigest(pool: DigestPool): Boolean {
    notesFlow.value = pool.all()
    daysFlow.value = pool.days()
    weeksFlow.value = pool.spans(SpanKind.Week)
    monthsFlow.value = pool.spans(SpanKind.Month)
    removedFlow.value = removedOf(pool)
    removedDaysFlow.value = pool.removedDays()
    return try {
        digestStore.save(pool.data())
        digestUnsaved = false
        // \u505a\u8fc7\u7684\u5220\u9664\u5b58\u4e0a\u4e86:\u4e0d\u518d\u8bb0\u7740,\u514d\u5f97\u4ee5\u540e\u518d\u505a\u4e00\u904d\u3001\u628a\u8fd9\u4e4b\u540e\u65b0\u6512\u7684\u4e5f\u5220\u6389
        if (digestPurgesApplied.isNotEmpty()) {
            purges.digestPurges = purges.digestPurges - digestPurgesApplied
            digestPurgesApplied = emptySet()
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn digest save failed: ${e.javaClass.simpleName}")
        digestUnsaved = true
        false
    }
}

/** \u5185\u5b58\u91cc\u7684\u5f52\u7eb3\u9000\u56de\u5230 [data] \u90a3\u65f6\u7684\u6837\u5b50(\u9875\u9762\u8ddf\u7740\u53d8)\u3002\u8bb0\u7740\u7684\u5220\u9664\u4e0d\u53d7\u5f71\u54cd:\u5b83\u4eec\u5df2\u7ecf\u505a\u5728 [data] \u91cc\u4e86,\u5b58\u4e0a\u4e4b\u524d\u4e00\u76f4\u8bb0\u7740\u3002 */
internal fun LearnRunner.restoreDigest(data: DigestData) {
    val pool = DigestPool(data)
    digestPool = pool
    notesFlow.value = pool.all()
    daysFlow.value = pool.days()
    weeksFlow.value = pool.spans(SpanKind.Week)
    monthsFlow.value = pool.spans(SpanKind.Month)
    removedFlow.value = removedOf(pool)
    removedDaysFlow.value = pool.removedDays()
}

internal fun LearnRunner.removedOf(pool: DigestPool): Set<Pair<SpanKind, Long>> =
    SpanKind.entries.flatMapTo(HashSet()) { kind -> pool.removedSpans(kind).map { kind to it } }

/** \u7528\u6237\u5220\u6389\u4e00\u53e5\u3002 */
internal fun LearnRunner.deleteNote(id: String) = digestRemove(setOf(MARK_NOTE + id))

/** \u6574\u4efd\u5220\u6389:\u5185\u5b58\u91cc\u7684\u548c\u6587\u4ef6(\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e5f\u5220)\u3002 */
internal fun LearnRunner.dropDigest() {
    if (notesApp != null || dayInFlight != null || spanInFlight != null) stopRequest()
    digestPool = null
    digestUnsaved = false
    todayWanted = false
    weekWanted = false
    monthWanted = false
    dayTries.clear()
    partialTries.clear()
    spanTries.clear()
    if (notesFlow.value.isNotEmpty()) notesFlow.value = emptyList()
    if (daysFlow.value.isNotEmpty()) daysFlow.value = emptyList()
    if (weeksFlow.value.isNotEmpty()) weeksFlow.value = emptyList()
    if (monthsFlow.value.isNotEmpty()) monthsFlow.value = emptyList()
    if (removedFlow.value.isNotEmpty()) removedFlow.value = emptySet()
    if (removedDaysFlow.value.isNotEmpty()) removedDaysFlow.value = emptySet()
    // \u540c dropJournal:\u5220\u6389\u4e86\u5c31\u6ca1\u6709\u8fd8\u8981\u8865\u505a\u7684;\u5220\u4e0d\u6389\u7684\u8bb0\u4e00\u4e2a\u300c\u5168\u6e05\u300d,\u8bfb\u5f97\u51fa\u6765\u65f6\u7167\u5b83\u6e05\u7a7a
    digestPurgesApplied = emptySet()
    purges.digestPurges = if (wipe("digest") { digestStore.wipe() }) emptySet() else setOf(MARK_ALL)
}

/** \u8bdd\u9898\u6ca1\u4e86:\u4e8b\u4ef6\u4e0a\u3001\u8054\u7cfb\u4eba\u4e0a\u90fd\u4e0d\u518d\u6307\u7740\u5b83\u3002 */
internal fun LearnRunner.topicsGone(ids: Set<String>) {
    if (ids.isEmpty()) return
    buffer.forgetTopics(ids)
    val c = contactPool ?: loadedContacts() ?: return
    if (c.forgetTopics(ids)) saveContacts(c)
}

/**
 * \u73b0\u5728\u8be5\u505a\u54ea\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3(\u7b2c 2 \u7ea7):\u7528\u6237\u521a\u8981\u4e86\u300c\u4eca\u5929\u5230\u73b0\u5728\u7684\u300d(\u4eca\u5929\u6709\u53e5\u5b50\u624d\u505a);\u5426\u5219\u662f\u4eca\u5929\u4e4b\u524d\u3001\u6709\u53e5\u5b50\u3001\u8fd8\u6ca1\u6709\u5b8c\u6574\u5f52\u7eb3\u3001
 * \u90a3\u5929\u7684\u901a\u77e5\u4e5f\u90fd\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3\u7684\u6700\u65e9\u7684\u4e00\u5929;\u90fd\u6ca1\u6709,\u518d\u770b\u4eca\u5929\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u8981\u4e0d\u8981\u81ea\u52a8\u505a\u4e00\u4efd([DigestPool.todayAutoDue])\u3002
 * \u5728\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u8bd5\u8fc7 [LearnTuning.DAY_TRIES_MAX] \u6b21\u8fd8\u4e0d\u6210\u7684\u4e0d\u518d\u8bd5\u3002\u6ca1\u6709\u4e3a null\u3002
 */
internal fun LearnRunner.dayToDigest(now: Long): Pair<Long, Boolean>? {
    if (!digest()) {
        // \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740:\u4e1c\u897f\u8fd8\u7559\u7740,\u671f\u9650\u7167\u7b97\u3002\u5df2\u7ecf\u8bfb\u8fdb\u6765\u7684\u90a3\u4efd\u7167\u6837\u6e05;\u4e0d\u4e3a\u6e05\u5b83\u4e13\u95e8\u53bb\u8bfb\u6587\u4ef6
        // (\u8fd9\u65f6\u6ca1\u4eba\u62ff\u5f97\u5230\u8fd9\u4e9b\u5f52\u7eb3——\u4efb\u52a1\u4e0d\u7ed9,\u9875\u9762\u4e00\u6253\u5f00\u5c31\u6e05)
        digestPool?.let { if (it.expire(dayOf(now))) saveDigest(it) }
        return null
    }
    // \u6bcf\u6b21\u770b\u6709\u6ca1\u6709\u5f52\u7eb3\u8981\u505a,\u90fd\u5148\u628a\u5230\u671f\u7684\u53bb\u6389:\u5b58\u7740\u7684\u5f52\u7eb3\u6309\u671f\u5220,\u4e0d\u9760\u6709\u4eba\u6253\u5f00\u9875\u9762\u6216\u4efb\u52a1\u6765\u8bfb
    val pool = freshDigest() ?: return null
    val today = dayOf(now)
    if (todayWanted) {
        if (pool.dayInput(today).isNotEmpty()) return today to true
        todayWanted = false
    }
    val j = journal
    pool.dueDay(today) { d ->
        (dayTries[d] ?: 0) < LearnTuning.DAY_TRIES_MAX && (j == null || !j.hasPending(startOf(d), startOf(d + 1), eligible))
    }?.let { return it to false }
    // \u4eca\u5929\u7684\u4e0d\u7528\u7b49\u7528\u6237\u53bb\u70b9:\u53e5\u5b50\u6512\u591f\u4e86\u3001\u79bb\u4e0a\u4e00\u4efd\u591f\u4e45\u4e86\u5c31\u81ea\u52a8\u505a\u4e00\u4efd\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684
    if ((partialTries[today] ?: 0) < LearnTuning.DAY_TRIES_MAX && pool.todayAutoDue(today, now)) return today to true
    return null
}

internal fun LearnRunner.startOf(day: Long): Long = java.time.LocalDate.ofEpochDay(day).atStartOfDay(zone()).toInstant().toEpochMilli()

/** \u7528\u6237\u70b9\u4e86\u300c\u5f52\u7eb3\u4eca\u5929\u5230\u73b0\u5728\u7684\u300d:\u4eca\u5929\u6709\u5206\u6bb5\u5f52\u7eb3\u5c31\u505a\u4e00\u4efd(\u6807\u7740\u662f\u5230\u73b0\u5728\u4e3a\u6b62\u7684),\u8fc7\u5b8c\u8fd9\u4e00\u5929\u4f1a\u91cd\u505a\u5b8c\u6574\u7684\u3002 */
internal fun LearnRunner.digestToday() {
    if (!on() || suspended() || !digest()) return
    todayWanted = true
    // \u7528\u6237\u5728\u770b\u8fd9\u4e00\u9875:\u5931\u8d25\u540e\u505c\u7740\u7684\u4e5f\u4e0d\u518d\u505c
    holdUntilMs = 0L
    if (host != null) evaluate()
}

/** \u7528\u6237\u5220\u6389\u67d0\u4e00\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u3002 */
internal fun LearnRunner.deleteDay(day: Long) {
    loadedDigest() ?: return
    if (dayInFlight == day) stopRequest()
    if (day == dayOf(clock())) todayWanted = false
    digestRemove(setOf(MARK_DAY + day))
}

/**
 * \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7684\u7b2c 2 \u7ea7:\u628a [day] \u8fd9\u4e00\u5929\u5404\u4e2a App \u7684\u5206\u6bb5\u5f52\u7eb3\u5408\u6210\u4e00\u4efd\u3002\u653e\u8fdb\u8bf7\u6c42\u7684\u53ea\u6709\u7b2c 1 \u7ea7\u7684\u53e5\u5b50,\u6ca1\u6709\u901a\u77e5\u539f\u6587\u3002
 * \u540c\u610f\u3001\u5efa\u6a21\u578b\u3001\u5931\u8d25\u540e\u505c\u4e00\u6bb5\u90fd\u548c\u522b\u7684\u6279\u4e00\u6837\u3002
 */
internal fun LearnRunner.sendDay(scope: CoroutineScope, day: Long, partial: Boolean) {
    val pool = loadedDigest() ?: return publish(LearnStatus.StoreUnavailable)
    if (consent() == null) return publish(LearnStatus.NeedsConsent)
    val input = pool.dayInput(day)
    if (input.isEmpty()) return publish(LearnStatus.Idle)
    sendRollup(
        scope, "day digest", ProactiveCall.Day, pool,
        begin = {
            dayInFlight = day
            if (partial) todayWanted = false
        },
        request = { model, lang, z -> NoticeDay(model, lang).digest(input, z, appLabel) },
        apply = {
            // \u9014\u4e2d\u88ab\u6e05\u6389\u7684 App \u7684\u53e5\u5b50:\u4f9d\u636e\u8fc7\u5b83\u7684\u90a3\u51e0\u53e5\u7531 setDay \u6574\u53e5\u4e22\u6389
            pool.setDay(day, input, it.lines, clock(), partial, it.brief)
            "${input.size} notes, ${pool.day(day)?.lines?.size ?: 0} lines, partial=$partial, brief=${pool.day(day)?.brief?.isNotEmpty() == true}"
        },
        tried = { (if (partial) partialTries else dayTries).let { it[day] = (it[day] ?: 0) + 1 } },
    )
}

/**
 * \u73b0\u5728\u8be5\u505a\u54ea\u4e00\u5468\u3001\u54ea\u4e2a\u6708\u7684\u5f52\u7eb3(\u7b2c 3\u30014 \u7ea7):\u7528\u6237\u521a\u8981\u4e86\u300c\u672c\u5468(\u672c\u6708)\u5230\u73b0\u5728\u7684\u300d(\u6709\u4e1c\u897f\u53ef\u5f52\u7eb3\u624d\u505a);\u5426\u5219\u662f\u5df2\u7ecf\u8fc7\u5b8c\u3001
 * \u4e0b\u4e00\u7ea7\u90fd\u505a\u5b8c\u4e86\u3001\u8fd8\u6ca1\u6709\u5b8c\u6574\u5f52\u7eb3\u7684\u6700\u65e9\u7684\u4e00\u5468,\u6ca1\u6709\u8be5\u505a\u7684\u5468\u518d\u770b\u6708\u3002\u4e0b\u4e00\u7ea7\u4e00\u53e5\u8bdd\u90fd\u6ca1\u6709\u7684,\u4e0d\u95ee\u6a21\u578b,\u76f4\u63a5\u8bb0\u6210\u505a\u8fc7\u4e86\u3002
 * \u5728\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u8bd5\u8fc7 [LearnTuning.SPAN_TRIES_MAX] \u6b21\u8fd8\u4e0d\u6210\u7684\u4e0d\u518d\u8bd5\u3002\u6ca1\u6709\u4e3a null\u3002
 */
internal fun LearnRunner.spanToDigest(now: Long): Triple<SpanKind, Long, Boolean>? {
    if (!digest()) return null
    val pool = loadedDigest() ?: return null
    val today = dayOf(now)
    val j = journal
    fun given(kind: SpanKind, start: Long) = (spanTries[kind to start] ?: 0) >= LearnTuning.SPAN_TRIES_MAX
    // \u81ea\u52a8\u505a\u7684:\u53ea\u62ff\u5b8c\u6574\u7684\u4e0b\u4e00\u7ea7\u5f53\u8f93\u5165;\u90a3\u6bb5\u65f6\u95f4\u4e00\u53e5\u90fd\u6ca1\u6709\u7684\u76f4\u63a5\u8bb0\u4e0b(\u4e0a\u9762\u4e00\u7ea7\u4e0d\u5fc5\u7b49\u5b83)
    fun auto(kind: SpanKind, due: () -> Long?): Long? {
        repeat(AUTO_SPANS_MAX) {
            val start = due() ?: return null
            if (pool.spanInput(kind, start, withPartial = false).isNotEmpty()) return start
            pool.setSpan(kind, start, emptyList(), emptyList(), now, partial = false)
            saveDigest(pool)
            log("${kind.name.lowercase()} digest: nothing to merge, recorded empty")
        }
        return null
    }
    if (weekWanted) {
        val week = DigestPool.weekOf(today)
        if (pool.spanInput(SpanKind.Week, week, withPartial = true).isNotEmpty()) return Triple(SpanKind.Week, week, true)
        weekWanted = false
    }
    auto(SpanKind.Week) {
        pool.dueWeek(
            today,
            // \u8fd8\u6b20\u7740\u5f53\u65e5\u5f52\u7eb3\u7684\u65e5\u5b50\u5148\u7b49\u5b83(\u8bd5\u4e86\u51e0\u6b21\u90fd\u4e0d\u6210\u7684\u4e0d\u7b49);\u8fd8\u6709\u901a\u77e5\u6ca1\u505a\u8fc7\u5206\u6bb5\u5f52\u7eb3\u7684\u4e5f\u7b49
            waitForDay = { d, owed ->
                (owed && (dayTries[d] ?: 0) < LearnTuning.DAY_TRIES_MAX) || (j != null && j.hasPending(startOf(d), startOf(d + 1), eligible))
            },
            skip = { given(SpanKind.Week, it) },
        )
    }?.let { return Triple(SpanKind.Week, it, false) }
    if (monthWanted) {
        val month = DigestPool.monthOf(today)
        if (pool.spanInput(SpanKind.Month, month, withPartial = true).isNotEmpty()) return Triple(SpanKind.Month, month, true)
        monthWanted = false
    }
    auto(SpanKind.Month) {
        pool.dueMonth(today, waitForWeek = { w, owed -> owed && !given(SpanKind.Week, w) }, skip = { given(SpanKind.Month, it) })
    }?.let { return Triple(SpanKind.Month, it, false) }
    return null
}

/**
 * \u7528\u6237\u70b9\u4e86\u300c\u5f52\u7eb3\u672c\u5468\u5230\u73b0\u5728\u7684\u300d:\u672c\u5468\u6709\u5f53\u65e5\u5f52\u7eb3\u5c31\u505a\u4e00\u4efd(\u6807\u7740\u662f\u5230\u73b0\u5728\u4e3a\u6b62\u7684),\u8fc7\u5b8c\u8fd9\u4e00\u5468\u4f1a\u91cd\u505a\u5b8c\u6574\u7684\u3002
 * \u4eca\u5929\u53c8\u6765\u4e86\u65b0\u53e5\u5b50\u7684\u8bdd,\u5148\u628a\u4eca\u5929\u5230\u73b0\u5728\u7684\u5f53\u65e5\u5f52\u7eb3\u91cd\u505a\u4e00\u904d,\u518d\u505a\u8fd9\u4e00\u5468\u7684\u3002
 */
internal fun LearnRunner.digestWeek() {
    if (!on() || suspended() || !digest()) return
    if (loadedDigest()?.todayStale(dayOf(clock())) == true) todayWanted = true
    weekWanted = true
    holdUntilMs = 0L
    if (host != null) evaluate()
}

/**
 * \u7528\u6237\u70b9\u4e86\u300c\u5f52\u7eb3\u672c\u6708\u5230\u73b0\u5728\u7684\u300d:\u5148\u628a\u4eca\u5929\u3001\u672c\u5468(\u5b83\u7b97\u5728\u8fd9\u4e2a\u6708\u91cc\u7684\u8bdd)\u5230\u73b0\u5728\u7684\u505a\u4e86,\u518d\u505a\u8fd9\u4e2a\u6708\u7684\u3002
 * \u672c\u5468\u7684\u5f52\u7eb3\u88ab\u7528\u6237\u5220\u6389\u4e86\u7684\u8bdd\u4e0d\u987a\u5e26\u505a\u56de\u6765(\u8981\u7684\u662f\u8fd9\u4e2a\u6708\u7684,\u4e0d\u662f\u5b83);\u4eca\u5929\u7684\u540c\u7406(\u89c1 [DigestPool.todayStale])\u3002
 */
internal fun LearnRunner.digestMonth() {
    if (!on() || suspended() || !digest()) return
    val today = dayOf(clock())
    val pool = loadedDigest()
    if (pool?.todayStale(today) == true) todayWanted = true
    val week = DigestPool.weekOf(today)
    if (DigestPool.monthOfWeek(week) == DigestPool.monthOf(today) && pool?.removedSpans(SpanKind.Week)?.contains(week) != true) weekWanted = true
    monthWanted = true
    holdUntilMs = 0L
    if (host != null) evaluate()
}

/** \u7528\u6237\u5220\u6389\u67d0\u4e00\u5468(\u67d0\u4e2a\u6708)\u7684\u5f52\u7eb3\u3002 */
internal fun LearnRunner.deleteSpan(kind: SpanKind, start: Long) {
    loadedDigest() ?: return
    if (spanInFlight == kind to start) stopRequest()
    // \u521a\u70b9\u8fc7\u300c\u5f52\u7eb3\u5230\u73b0\u5728\u300d\u8fd8\u6ca1\u505a\u7684:\u5220\u4e86\u5c31\u4e0d\u505a\u4e86
    val today = dayOf(clock())
    if (kind == SpanKind.Week && start == DigestPool.weekOf(today)) weekWanted = false
    if (kind == SpanKind.Month && start == DigestPool.monthOf(today)) monthWanted = false
    digestRemove(setOf((if (kind == SpanKind.Week) MARK_WEEK else MARK_MONTH) + start))
}

/**
 * \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7684\u7b2c 3\u30014 \u7ea7:\u628a\u8fd9\u4e00\u5468\u5404\u5929\u7684\u5f53\u65e5\u5f52\u7eb3(\u8fd9\u4e2a\u6708\u5404\u5468\u7684\u5468\u5f52\u7eb3)\u5408\u6210\u4e00\u4efd\u3002\u653e\u8fdb\u8bf7\u6c42\u7684\u53ea\u6709\u4e0b\u4e00\u7ea7\u7684\u53e5\u5b50\u3002
 * [partial] \u4e3a true \u662f\u7528\u6237\u8981\u7684\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d:\u4e0b\u4e00\u7ea7\u91cc\u8fd8\u6ca1\u8fc7\u5b8c\u7684\u90a3\u4efd\u4e5f\u653e\u8fdb\u53bb\u3002
 */
internal fun LearnRunner.sendSpan(scope: CoroutineScope, kind: SpanKind, start: Long, partial: Boolean) {
    val pool = loadedDigest() ?: return publish(LearnStatus.StoreUnavailable)
    if (consent() == null) return publish(LearnStatus.NeedsConsent)
    val input = pool.spanInput(kind, start, withPartial = partial)
    if (input.isEmpty()) return publish(LearnStatus.Idle)
    val name = "${kind.name.lowercase()} digest"
    sendRollup(
        scope, name, ProactiveCall.Span, pool,
        begin = {
            spanInFlight = kind to start
            if (partial) { if (kind == SpanKind.Week) weekWanted = false else monthWanted = false }
        },
        request = { model, lang, _ -> NoticeSpan(model, lang).digest(kind, start, input, appLabel) },
        apply = {
            // \u9014\u4e2d\u88ab\u5220\u6389\u3001\u88ab\u6e05\u6389 App \u7684\u53e5\u5b50:\u4f9d\u636e\u8fc7\u5b83\u7684\u90a3\u51e0\u53e5\u7531 setSpan \u6574\u53e5\u4e22\u6389
            pool.setSpan(kind, start, input, it.lines, clock(), partial, it.brief)
            "${input.size} lines in, ${pool.span(kind, start)?.lines?.size ?: 0} lines, partial=$partial, brief=${pool.span(kind, start)?.brief?.isNotEmpty() == true}"
        },
        tried = { spanTries[kind to start] = (spanTries[kind to start] ?: 0) + 1 },
    )
}
