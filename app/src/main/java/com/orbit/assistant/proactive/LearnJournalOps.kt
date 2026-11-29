package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.ContactPool
import com.orbit.assistant.core.proactive.ContactType
import com.orbit.assistant.core.proactive.DigestNote
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.NoticeJournal
import com.orbit.assistant.core.proactive.LearnLevel
import com.orbit.assistant.core.proactive.ObservedContext
import com.orbit.assistant.core.proactive.SourceTier
import com.orbit.assistant.core.proactive.NoticeView
import com.orbit.assistant.core.proactive.SpanKind
import java.time.Instant
import kotlinx.coroutines.CancellationException
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_ALL
import com.orbit.assistant.proactive.LearnRunner.Companion.LIVE_WINDOW_MS
import com.orbit.assistant.proactive.LearnRunner.Companion.OBSERVED_TOPICS
import com.orbit.assistant.proactive.LearnRunner.Companion.OBSERVED_PEOPLE

// \u5b66\u4e60:\u901a\u77e5\u65e5\u5fd7\u7684\u8bfb\u5199\u4e0e\u89c2\u5bdf\u5230\u7684\u539f\u59cb\u6570\u636e
/** \u6ca1\u8bfb\u51fa\u6765\u65f6\u8bfb\u4e00\u6b21(\u6ca1\u6709\u6587\u4ef6\u5c31\u4ece\u73b0\u5728\u5f00\u59cb\u8bb0);\u8bfb\u4e0d\u51fa\u6765(\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528\u3001IO)\u4e3a null,\u4e0b\u6b21\u518d\u8bd5,\u8fd9\u671f\u95f4\u4e0d\u8bb0\u4e5f\u4e0d\u5b58\u3002 */
internal fun LearnRunner.loadedJournal(): NoticeJournal? {
    journal?.let { return it }
    return try {
        NoticeJournal(journalStore.load(), clock = clock).also {
            journal = it
            // \u8bb0\u7740\u7684\u8fd8\u6ca1\u843d\u76d8\u7684\u6309 App \u5220\u9664(\u5f53\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u3001\u5220\u4e86\u6ca1\u5b58\u4e0a\u7684):\u73b0\u5728\u8865\u505a,\u5b58\u4e0a\u4e86\u624d\u5212\u6389(\u89c1 saveJournal)
            val pending = purges.journalPurges
            if (pending.isNotEmpty()) {
                it.removePackages { p -> MARK_ALL !in pending && p !in pending }
                // \u8bb0\u7740\u7684\u72b6\u6001\u663e\u793a(\u89c1 dropLive):\u53ea\u53bb\u6389\u90a3\u4e00\u9635\u7684——\u540c\u4e00\u4e2a\u952e\u4e0a\u4e4b\u540e\u7684\u6b63\u5e38\u901a\u77e5\u4e0d\u52a8
                for (w in pending) keyIn(w)?.let { (keyId, since) -> it.removeKey(keyId, since, since + LIVE_WINDOW_MS) }
                journalPurgesApplied = journalPurgesApplied + pending
            }
            // \u8bfb\u8fdb\u6765\u65f6\u5c31\u6709\u8fc7\u671f\u7684:\u5185\u5b58\u91cc\u5df2\u7ecf\u53bb\u6389\u4e86,\u6587\u4ef6\u91cc\u8fd8\u5728——\u9a6c\u4e0a\u5b58\u4e00\u6b21(\u5b58\u91cc\u9762\u4f1a\u5237\u65b0\u9875\u9762\u4e0a\u7684\u6570)
            if (it.expiredOnLoad || pending.isNotEmpty()) saveJournal() else publish(status)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn journal unavailable: ${e.javaClass.simpleName}")
        null
    }
}

/** \u5230\u671f\u7684\u5220\u6389,\u6709\u6539\u52a8\u6216\u6709\u6ca1\u5b58\u7684\u5c31\u5b58\u4e0a\u3002\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740\u3001\u6216\u65e5\u5fd7\u8fd8\u6ca1\u7528\u8fc7\u65f6\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002 */
internal fun LearnRunner.tendJournal() {
    if (!on() || !digest()) return
    val j = loadedJournal() ?: return
    if (j.expire() || journalUnsaved > 0) saveJournal()
}

internal fun LearnRunner.saveJournal() {
    val j = journal ?: return
    j.expire()
    try {
        journalStore.save(j.data())
        journalUnsaved = 0
        // \u505a\u8fc7\u7684\u6309 App \u5220\u9664\u5b58\u4e0a\u4e86:\u4e0d\u518d\u8bb0\u7740,\u514d\u5f97\u8fd9\u4e2a App \u4ee5\u540e\u53c8\u88ab\u5141\u8bb8\u65f6,\u628a\u90a3\u4e4b\u540e\u65b0\u8bb0\u7684\u4e5f\u5220\u6389
        if (journalPurgesApplied.isNotEmpty()) {
            purges.journalPurges = purges.journalPurges - journalPurgesApplied
            journalPurgesApplied = emptySet()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn journal save failed: ${e.javaClass.simpleName}")
        // \u8bb0\u7740\u8fd8\u6709\u6ca1\u5b58\u7684:\u4e0b\u6b21\u6574\u7406\u65f6\u518d\u5b58(\u4e0d\u7136\u5230\u671f\u5220\u6389\u7684\u90a3\u4e9b,\u4e4b\u540e\u518d\u6ca1\u6709\u522b\u7684\u6539\u52a8\u6765\u5e26\u5b83\u4eec\u843d\u76d8)
        if (journalUnsaved == 0) journalUnsaved = 1
    }
    publish(status)
}

/** \u6574\u4efd\u5220\u6389:\u5185\u5b58\u91cc\u7684\u548c\u6587\u4ef6(\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e5f\u5220)\u3002\u6b63\u5728\u53d1\u7684\u90a3\u4e00\u6279\u5206\u6bb5\u5f52\u7eb3\u53d6\u6d88\u3002 */
internal fun LearnRunner.dropJournal() {
    if (notesApp != null) stopRequest()
    val had = journal?.size ?: 0
    journal = null
    journalUnsaved = 0
    // \u6574\u4efd\u5220\u6389\u4e86,\u6ca1\u6709\u8fd8\u8981\u8865\u505a\u7684\u3002\u5220\u4e0d\u6389\u7684(\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684,\u5185\u5b58\u91cc\u90a3\u4efd\u5df2\u7ecf\u4e22\u4e86,\u4e0b\u6b21\u4e00\u8bfb\u53c8\u56de\u6765\u4e86):
    // \u8bb0\u4e00\u4e2a\u300c\u5168\u6e05\u300d,\u8bfb\u5f97\u51fa\u6765\u65f6\u7167\u5b83\u6e05\u7a7a
    journalPurgesApplied = emptySet()
    if (wipe("journal") { journalStore.wipe() }) {
        if (purges.journalPurges.isNotEmpty()) purges.journalPurges = emptySet()
    } else if (purges.journalPurges != setOf(MARK_ALL)) {
        purges.journalPurges = setOf(MARK_ALL)
    }
    if (had > 0) publish(status)
}

/**
 * \u4ece\u901a\u77e5\u539f\u6587\u91cc\u53bb\u6389\u8fd9\u51e0\u4e2a App \u7684\u3002\u548c [digestRemove] \u4e00\u4e2a\u505a\u6cd5:\u5220\u6389\u4e86\u5c31\u5148\u8bb0\u8fdb [purges] \u518d\u5b58,\u5b58\u4e0a\u4e86\u624d\u5212\u6389([saveJournal]);
 * \u8fd9\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a([loadedJournal])\u3002\u4e0d\u8bb0\u7684\u8bdd,\u8bfb\u4e0d\u51fa\u6765\u90a3\u6b21\u7b49\u4e8e\u6ca1\u5220,\u5220\u4e86\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u53c8\u6ca1\u4e86\u7684
 * \u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684——\u4e4b\u540e\u8fd9\u4e2a App \u53c8\u88ab\u5141\u8bb8,\u4e24\u5929\u5185\u7684\u65e7\u539f\u6587\u5c31\u53c8\u80fd\u88ab\u8bfb\u5230\u3001\u88ab\u62ff\u53bb\u5f52\u7eb3\u3002
 * \u4e0d\u56e0\u4e3a\u8bfb\u4e0d\u51fa\u6765\u5c31\u6574\u4efd\u5220:[forgetApps] \u6bcf\u6b21\u540d\u5355\u53d8\u52a8\u90fd\u5e26\u7740\u6574\u4e2a\u4e0d\u591f\u683c\u7684\u540d\u5355\u6765,\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528\u5c31\u4f1a\u628a\u6512\u4e0b\u7684\u539f\u6587\u5168\u5220\u5149\u3002
 */
internal fun LearnRunner.journalRemove(packages: Set<String>) {
    if (packages.isEmpty()) return
    val j = loadedJournal()
    if (j == null) {
        if (!purges.journalPurges.containsAll(packages)) purges.journalPurges = purges.journalPurges + packages
        return
    }
    if (j.removePackages { it !in packages }) {
        if (!purges.journalPurges.containsAll(packages)) purges.journalPurges = purges.journalPurges + packages
        journalPurgesApplied = journalPurgesApplied + packages
        saveJournal()
    } else if (packages.any { it in purges.journalPurges }) {
        saveJournal()
    }
}

/**
 * \u8fd9\u6b21\u4efb\u52a1\u8981\u5e26\u7684\u300c\u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u300d\u90a3\u4e00\u6bb5(\u89c1 [ObservedContext]):\u6309\u6fc0\u8fdb\u7a0b\u5ea6 [level] \u548c\u5404 App \u7684\u6765\u6e90\u6863\u4f4d [tier] \u6311\u51fa\u591f\u683c\u7684,
 * \u6392\u6210\u4e00\u6bb5\u3001\u9650\u597d\u957f\u3002\u5f52\u7eb3\u5173\u7740\u3001\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u3001\u4ec0\u4e48\u90fd\u4e0d\u591f\u683c\u65f6\u4e3a null\u3002\u4e0d\u8c03\u6a21\u578b;\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002
 *
 * \u591f\u683c\u7684:\u6765\u6e90\u6863\u4f4d\u5728 [LearnLevel.intoTasks] \u91cc\u3001\u73b0\u5728\u8fd8\u5728\u5f52\u7eb3\u7684 App \u7684——
 * - \u5f53\u65e5\u5f52\u7eb3\u91cc\u4eca\u5929(\u5230\u73b0\u5728\u7684)\u548c\u6628\u5929\u7684\u53e5\u5b50:\u4e00\u53e5\u4f9d\u636e\u7684\u51e0\u4e2a App \u90fd\u591f\u683c\u624d\u5e26;
 * - \u8bdd\u9898:\u53ea\u6570\u591f\u683c\u7684 App \u5370\u8bc1\u8fc7\u7684\u65e5\u5b50,\u6ee1 [LearnLevel.topicDays] \u5929;
 * - \u8054\u7cfb\u4eba:\u5df2\u786e\u7acb\u7684\u3002
 * \u654f\u611f\u7684\u8bdd\u9898\u548c\u8054\u7cfb\u4eba\u53ea\u6709\u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5f00\u7740\u65f6\u624d\u5e26\u3002
 */
internal fun LearnRunner.observed(level: LearnLevel, tier: (String) -> SourceTier): String? {
    if (!on() || suspended() || level.intoTasks.isEmpty()) return null
    val ok: (String) -> Boolean = { eligible(it) && tier(it) in level.intoTasks }
    val now = clock()
    val today = dayOf(now)
    val digests = if (digest()) freshDigest() else null
    fun linesOf(day: Long): List<String> =
        digests?.day(day)?.lines.orEmpty().filter { it.apps.isNotEmpty() && it.apps.all(ok) }.map { it.text }
    val allowSensitive = sensitive()
    // \u8be5\u6de1\u5fd8\u7684(\u7559\u5b58\u4f4e\u4e8e FORGET_BELOW)\u4e0d\u5e26:\u5b83\u4eec\u8981\u7b49\u4e0b\u4e00\u6b21\u6574\u7406\u624d\u771f\u7684\u4ece\u6c60\u91cc\u53bb\u6389,\u800c\u6574\u7406\u53ea\u5728\u6536\u4e0b\u65b0\u5f52\u7eb3\u3001
    // \u6253\u5f00\u5185\u5bb9\u9875\u65f6\u505a——\u5f88\u4e45\u6ca1\u6709\u65b0\u5f52\u7eb3\u3001\u4e5f\u6ca1\u5f00\u8fc7\u9875\u9762\u7684\u8bdd,\u65e9\u8be5\u5fd8\u6389\u7684\u8bdd\u9898\u548c\u8054\u7cfb\u4eba\u8fd8\u5728\u6c60\u91cc\u3002
    // \u8fd9\u91cc\u53ea\u662f\u4e0d\u5e26,\u4e0d\u5728\u4efb\u52a1\u8fd9\u6761\u8def\u4e0a\u6539\u6c60\u3001\u5b58\u76d8\u3002\u7528\u6237\u81ea\u5df1\u5b9a\u8fc7\u5173\u7cfb\u7684\u8054\u7cfb\u4eba\u4e0d\u6de1\u5fd8(\u540c ContactPool.maintain)
    val topics = loadedPool()?.all().orEmpty()
        .filter { (allowSensitive || !it.sensitive) && it.retention(now) >= LearnTuning.FORGET_BELOW && ObservedContext.qualifiedTopic(it, level, ok) }
        .sortedByDescending { it.score(now) }.take(OBSERVED_TOPICS)
    val people = loadedContacts()?.all().orEmpty()
        .filter { ok(it.packageName) && it.established && (allowSensitive || !it.sensitive) }
        .filter { it.userSet || it.retention(now) >= LearnTuning.FORGET_BELOW }
        .sortedByDescending { it.score(now) }.take(OBSERVED_PEOPLE)
        .map { ObservedContext.Person(it.name, it.type == ContactType.Group, it.relation, it.userSet) }
    val asOf = digests?.day(today)?.let { java.time.Instant.ofEpochMilli(it.madeAtMs).atZone(zone()).toLocalTime() }
        ?.let { "%02d:%02d".format(java.util.Locale.ENGLISH, it.hour, it.minute) }
    // \u521a\u8fc7\u5b8c\u7684\u90a3\u4e00\u5468\u3001\u90a3\u4e2a\u6708:\u53ea\u5e26\u5b8c\u6574\u7684\u90a3\u4efd(\u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u4e0d\u5f53\u6210\u4e0a\u5468\u3001\u4e0a\u6708)
    fun earlier(kind: SpanKind, key: Long, days: LongRange): ObservedContext.Earlier? =
        digests?.span(kind, key)?.takeIf { !it.partial }?.lines.orEmpty()
            .filter { it.apps.isNotEmpty() && it.apps.all(ok) }.map { it.text }
            .takeIf { it.isNotEmpty() }?.let { ObservedContext.Earlier(days.first, days.last, it, digests?.span(kind, key)?.leftOut ?: 0) }
    val lastWeek = DigestPool.weekOf(today) - 7
    val lastMonth = DigestPool.monthOf(DigestPool.monthOf(today) - 1)
    return ObservedContext.render(
        linesOf(today), linesOf(today - 1), topics, people, asOf,
        lastWeek = earlier(SpanKind.Week, lastWeek, lastWeek..lastWeek + 6),
        // \u6708\u5f52\u7eb3\u7ba1\u7684\u662f\u7ed3\u675f\u5728\u90a3\u4e2a\u6708\u7684\u51e0\u5468:\u6807\u9898\u5199\u5b83\u5b9e\u9645\u7ba1\u5230\u7684\u65e5\u5b50
        lastMonth = earlier(SpanKind.Month, lastMonth, DigestPool.monthCover(lastMonth)),
        // \u90a3\u4e24\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u505a\u7684\u65f6\u5019\u6709\u6ca1\u6709\u653e\u4e0d\u4e0b\u7684\u53e5\u5b50:\u6709\u5c31\u5728\u6807\u9898\u91cc\u8bf4
        todayLeftOut = digests?.day(today)?.leftOut ?: 0,
        yesterdayLeftOut = digests?.day(today - 1)?.leftOut ?: 0,
    )
}

/**
 * \u4efb\u52a1\u8bfb\u901a\u77e5\u7528([NoticeSource]):[fromMs] \u5230 [toMs] \u4e4b\u95f4\u3001\u6765\u6e90\u6863\u4f4d\u591f\u683c\u7684 App \u7684\u901a\u77e5\u539f\u6587\u548c\u5206\u6bb5\u5f52\u7eb3\u3002
 * \u5f52\u7eb3\u6216\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740\u3001\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u3001\u65e5\u5fd7\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e3a null\u3002\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002
 */
internal fun LearnRunner.notices(fromMs: Long, toMs: Long, level: LearnLevel, tier: (String) -> SourceTier): NoticeView? {
    if (!on() || suspended() || !digest() || level.intoTasks.isEmpty()) return null
    val ok: (String) -> Boolean = { eligible(it) && tier(it) in level.intoTasks }
    val j = loadedJournal() ?: return null
    // \u5230\u671f\u7684\u5148\u5220:\u8bfb\u7684\u4eba\u4e0d\u8be5\u770b\u5230\u8fc7\u4e86\u4fdd\u7559\u671f\u7684
    if (j.expire()) saveJournal()
    // \u5f52\u7eb3\u90a3\u4efd\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e0d\u80fd\u5f53\u6210\u300c\u6ca1\u6709\u53e5\u5b50\u300d\u7ed9\u51fa\u53bb:\u539f\u6587\u7167\u7ed9,\u53e6\u8bf4\u660e\u53e5\u5b50\u8fd9\u4f1a\u513f\u8bfb\u4e0d\u51fa\u6765
    val pool = freshDigest()
    val notes = pool?.all().orEmpty()
        .filter { ok(it.packageName) && it.toMs in fromMs until toMs }.sortedBy { it.fromMs }
    val (given, rest) = j.between(fromMs, toMs).partition { ok(it.packageName) }
    // \u6863\u4f4d\u4e0d\u591f\u683c\u6240\u4ee5\u6ca1\u7ed9\u7684 App \u6709\u51e0\u4e2a(\u53ea\u7ed9\u4e2a\u6570):\u8bfb\u7684\u4eba\u636e\u6b64\u8bf4\u300c\u8fd8\u6709\u51e0\u4e2a App \u7684\u6ca1\u770b\u300d,\u800c\u4e0d\u662f\u300c\u4eca\u5929\u6ca1\u522b\u7684\u4e86\u300d
    val withheld = rest.filter { eligible(it.packageName) }.mapTo(HashSet()) { it.packageName }.size
    return NoticeView(j.completeSinceMs, given, notes, withheld, notesUnavailable = pool == null)
}

/**
 * \u9875\u9762\u7528:[note] \u8fd9\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3\u662f\u7167\u7740\u54ea\u4e9b\u901a\u77e5\u5199\u7684(\u89c1 [NoticeJournal.around];\u7ed9\u7528\u6237\u81ea\u5df1\u770b,\u4e0d\u770b\u6765\u6e90\u6863\u4f4d)\u3002
 * \u5230\u671f\u7684\u5148\u5220\u518d\u7ed9\u3002\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002
 */
internal fun LearnRunner.rawFor(note: DigestNote): RawNotices {
    if (!on() || !digest()) return RawNotices.Off
    if (suspended()) return RawNotices.Unavailable
    val j = loadedJournal() ?: return RawNotices.Unavailable
    if (j.expire()) saveJournal()
    return RawNotices.Found(j.around(note.packageName, note.title, note.fromMs, note.toMs))
}
