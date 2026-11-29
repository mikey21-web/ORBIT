package com.orbit.assistant.proactive

import android.service.notification.NotificationListenerService
import com.orbit.assistant.core.proactive.ContactPool
import com.orbit.assistant.core.proactive.ContactPoolData
import com.orbit.assistant.core.proactive.DayDigest
import com.orbit.assistant.core.proactive.DigestData
import com.orbit.assistant.core.proactive.DigestNote
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.LearnBuffer
import com.orbit.assistant.core.proactive.LearnOutcome
import com.orbit.assistant.core.proactive.LearnTuning
import com.orbit.assistant.core.proactive.NoticeJournal
import com.orbit.assistant.core.proactive.NoticeJournalData
import com.orbit.assistant.core.proactive.SpanDigest
import com.orbit.assistant.core.proactive.SpanKind
import com.orbit.assistant.core.proactive.NoticeMessage
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.ObservedTopic
import com.orbit.assistant.core.proactive.TopicPool
import com.orbit.assistant.core.proactive.TriageConsent
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * \u300c\u4ece\u901a\u77e5\u91cc\u5f52\u7eb3\u300d\u7684\u8c03\u5ea6,\u548c [TriageRunner] \u4e00\u6837\u5728 [ProactiveRuntime] \u90a3\u6761\u4e32\u884c\u534f\u7a0b\u4e0a\u8dd1,\u53ea\u5728\u770b\u5b88\u671f\u95f4([watch])\u6d3b\u7740\u3002
 *
 * \u7701\u7535:\u6ca1\u6709\u4efb\u4f55\u5b9a\u65f6\u5668\u3001\u6ca1\u6709\u8f6e\u8be2\u3002\u53ea\u5728\u4e8b\u60c5\u53d1\u751f\u65f6\u770b\u4e00\u904d([evaluate]):\u7f13\u51b2\u53d8\u4e86(\u6536\u4e0b\u4e00\u6761)\u3001\u9501\u5c4f\u72b6\u6001\u53d8\u4e86\u3001
 * [TriageHooks.busy] \u53d8\u4e86\u3001\u5f00\u5173/\u540c\u610f/\u9884\u7b97/\u4e0d\u5f52\u7eb3\u7684 App \u53d8\u4e86([poke])\u3002\u300c\u6700\u65e7\u7684\u4e00\u6761\u8fc7\u4e86 30 \u5206\u949f\u300d\u4e5f\u53ea\u5728\u8fd9\u4e9b\u65f6\u5019\u624d\u770b\u3002
 * \u9501\u7740\u65f6\u6b63\u5728\u53d1\u7684\u8bf7\u6c42\u53d6\u6d88,\u90a3\u4e00\u6279\u7167\u65e7\u5f85\u5f52\u7eb3\u3002
 * \u4e00\u6b21\u53ea\u53d1\u4e00\u6279,\u4e00\u6279\u53ea\u6709\u4e00\u4e2a App\u3001\u6700\u591a 12 \u6761\u3002\u6ca1\u5f52\u7eb3\u6210(\u8bb0\u4e00\u6b21\u5931\u8d25)\u4e4b\u540e\u505c\u4e00\u6bb5\u518d\u53d1\u4e0b\u4e00\u6279,\u8fde\u7eed\u5931\u8d25\u8d8a\u591a\u505c\u5f97\u8d8a\u4e45
 * ([LearnTuning.FAILURE_HOLD_MS]):\u4e0d\u7136\u6a21\u578b\u4e00\u51fa\u95ee\u9898,\u5230\u671f\u7684\u5404\u4e2a App \u4f1a\u4e00\u6279\u63a5\u4e00\u6279\u5730\u53d1\u51fa\u53bb\u3001\u5931\u8d25\u3002\u5230\u70b9\u540e\u4e5f\u662f\u7b49\u4e0b\u4e00\u4ef6\u4e8b\u53d1\u751f\u624d\u770b\u3002
 * \u90a3\u4e00\u6279\u672c\u8eab:\u6a21\u578b\u56de\u4e86\u9519\u3001\u8d85\u65f6\u3001\u56de\u590d\u8bfb\u4e0d\u61c2\u7684,\u4e22\u6389\u4e0d\u91cd\u8bd5(\u5f52\u7eb3\u672c\u6765\u5c31\u662f\u6512\u7edf\u8ba1);\u6839\u672c\u6ca1\u8fde\u4e0a\u6a21\u578b\u7684(\u6a21\u578b\u53ea\u5728\u5bb6\u91cc\u7684\u7f51\u7edc\u4e0a\u3001
 * \u4eba\u51fa\u95e8\u4e86\u4e4b\u7c7b)\u7559\u7740,\u7b49\u8fde\u5f97\u4e0a\u4e86\u518d\u53d1\u3002\u9884\u7b97\u7528\u5b8c:\u5b89\u9759\u505c\u4e0b,\u4e8b\u4ef6\u7559\u7740,\u5f53\u5929\u4e0d\u518d\u53d1(\u6539\u4e86\u9884\u7b97\u624d\u91cd\u65b0\u7b97)\u3002
 * \u65e5\u5fd7([log])\u53ea\u8bb0\u7c7b\u522b\u548c\u6761\u6570,\u4e0d\u8bb0\u901a\u77e5\u6587\u5b57\u548c\u8bdd\u9898\u540d\u3002
 *
 * \u8054\u7cfb\u4eba\u4e0e\u5173\u7cfb\u642d\u540c\u4e00\u4e2a\u8bf7\u6c42(\u8054\u7cfb\u4eba\u8bfb\u5f97\u51fa\u6765\u65f6,\u8bf7\u6c42\u91cc\u8bf4\u53ef\u4ee5\u7ed9),\u4e0d\u53e6\u53d1\u8bf7\u6c42\u3002\u7528\u4e0a\u7ed3\u679c\u65f6\u6309\u8fd9\u6279\u4e8b\u4ef6(\u6807\u9898\u8fd8\u5728)
 * \u7b97\u8eab\u4efd,\u518d\u8fde\u4e0a\u8bdd\u9898;\u8fd9\u4e4b\u540e\u6807\u9898\u3001\u6b63\u6587\u7167\u65e7\u6e05\u6389\u3002
 *
 * \u5f00\u5173\u548c\u5b58\u7740\u7684\u4e1c\u897f:[on] \u662f\u603b\u5f00\u5173,[digest] \u662f\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u3002\u5173\u6389\u54ea\u4e00\u4e2a,\u90fd\u53ea\u662f\u4e0d\u518d\u6536\u3001\u4e0d\u518d\u53d1,\u5e76\u628a\u901a\u77e5\u539f\u6587\u5220\u6389;
 * \u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684(\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u3001\u5206\u6bb5\u5f52\u7eb3\u7684\u53e5\u5b50\u3001\u5404\u7ea7\u5f52\u7eb3)\u7559\u7740,\u7531\u7528\u6237\u81ea\u5df1\u5220\u3001\u6216\u5230\u671f\u5220\u3002\u6240\u4ee5\u6e05\u9664\u3001\u5220\u9664\u3001\u5230\u671f\u8fd9\u51e0\u6761\u8def
 * \u5728\u5f00\u5173\u5173\u7740\u65f6\u4e5f\u7167\u505a,\u4e0d\u80fd\u5047\u5b9a\u300c\u5173\u7740\u5c31\u4ec0\u4e48\u90fd\u6ca1\u5b58\u300d\u3002
 */
internal class LearnRunner(
    internal val hooks: TriageHooks,
    internal val on: () -> Boolean,
    internal val consent: () -> TriageConsent?,
    internal val budgetLimit: () -> Long,
    internal val language: () -> String,
    /**
     * \u8fd9\u4e2a App \u73b0\u5728\u80fd\u4e0d\u80fd\u5f52\u7eb3:\u52fe\u9009\u4e86\u3001\u4e0d\u662f\u300c\u4e0d\u4ece\u5b83\u5f52\u7eb3\u300d\u3002\u53ea\u7528\u6765\u51b3\u5b9a\u6536\u4e0d\u6536\u3001\u53d1\u4e0d\u53d1;
     * \u4e0d\u62ff\u5b83\u53bb\u5220\u5b58\u7740\u7684\u4e1c\u897f(\u540d\u5355\u8bfb\u4e0d\u51fa\u6765\u65f6\u6bcf\u4e2a App \u90fd\u300c\u4e0d\u591f\u683c\u300d,\u90a3\u4e0d\u662f\u7528\u6237\u53d6\u6d88\u7684)——\u5220\u7531 [forgetApps] \u70b9\u540d\u6765\u505a\u3002
     */
    internal val eligible: (String) -> Boolean,
    /**
     * \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bfb\u4e0d\u51fa\u6765:\u4e0d\u77e5\u9053\u54ea\u4e9b App \u4e0d\u8ba9\u78b0,\u6574\u4e2a\u505c\u7740——\u4e0d\u6536\u3001\u4e0d\u53d1\u3001\u4e0d\u5f80\u4efb\u52a1\u91cc\u5e26;\u6512\u4e0b\u7684\u4e00\u6837\u90fd\u4e0d\u5220,
     * \u8bfb\u5f97\u51fa\u6765\u4e86\u63a5\u7740\u505a\u3002(\u4e0d\u5e76\u8fdb [on] \u548c [eligible]:\u90a3\u4e24\u4e2a\u4e3a\u5047\u65f6\u4f1a\u5220\u539f\u6587\u3001\u6e05\u5f85\u5f52\u7eb3\u7684\u4e8b\u4ef6\u3002)
     */
    internal val suspended: () -> Boolean = { false },
    /** \u548c\u5224\u5b9a\u5171\u7528\u7684\u8bf7\u6c42\u4f4d(\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a\u540e\u53f0\u8bf7\u6c42);\u4e0d\u7ed9\u5c31\u662f\u81ea\u5df1\u4e00\u4e2a\u3002 */
    internal val slot: RequestSlot = RequestSlot(),
    /** \u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5f00\u7740\u6ca1\u6709(\u9ed8\u8ba4\u5173)\u3002 */
    internal val sensitive: () -> Boolean,
    internal val store: TopicPoolStore,
    internal val contactStore: ContactPoolStore = NoContacts,
    internal val purges: LearnPurges = MemoryPurges(),
    /** \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f00\u7740\u6ca1\u6709(\u9ed8\u8ba4\u5173):\u5f00\u7740\u624d\u628a\u901a\u77e5\u539f\u6587\u8bb0\u8fdb\u65e5\u5fd7\u3001\u5b58\u76d8\u3002 */
    internal val digest: () -> Boolean = { false },
    internal val journalStore: NoticeJournalStore = NoJournal,
    internal val digestStore: DigestStore = NoDigest,
    /** App \u7684\u540d\u5b57(\u6309\u5305\u540d\u4ece\u7cfb\u7edf\u8bfb):\u5f53\u65e5\u5f52\u7eb3\u7684\u8f93\u5165\u91cc\u7528,\u597d\u8ba9\u6a21\u578b\u8bf4\u300c\u5728\u5fae\u4fe1\u91cc\u300d\u3002 */
    internal val appLabel: (String) -> String = { it },
    internal val clock: () -> Long = System::currentTimeMillis,
    internal val zone: () -> ZoneId = ZoneId::systemDefault,
    internal val log: (String) -> Unit = {},
) {
    internal val buffer = LearnBuffer()
    internal var pool: TopicPool? = null
    internal var contactPool: ContactPool? = null
    internal val feed = HashMap<String, LearnFeed>()
    internal var lastDistilledAtMs: Long? = null
    internal var budgetOutDay: Long? = null
    /** \u8fde\u7eed\u51e0\u6279\u6ca1\u5f52\u7eb3\u6210,\u548c\u56e0\u6b64\u505c\u5230\u4ec0\u4e48\u65f6\u5019(\u89c1 [held])\u3002 */
    internal var failures = 0
    internal var holdUntilMs = 0L
    /** \u5df2\u7ecf\u5728\u5185\u5b58\u91cc\u505a\u6389\u3001\u8fd8\u6ca1\u5b58\u4e0a\u7684\u8865\u5220(\u89c1 [purge]):\u5b58\u4e0a\u7684\u90a3\u4e00\u523b\u4ece\u8bb0\u7740\u7684\u91cc\u5212\u6389\u3002 */
    internal var topicPurgesApplied: Set<String> = emptySet()
    /** \u6587\u4ef6\u91cc\u6709\u7684\u8bdd\u9898\u7684 id(\u8bfb\u51fa\u6765\u65f6\u3001\u6bcf\u6b21\u5b58\u4e0a\u65f6\u8bb0\u4e0b):\u5185\u5b58\u91cc\u591a\u51fa\u6765\u7684(\u521a\u5f52\u7eb3\u51fa\u6765\u3001\u8fd8\u6ca1\u5b58\u4e0a\u7684)\u4e0d\u5728\u91cc\u9762\u3002 */
    internal var savedTopics: Set<String> = emptySet()
    internal var contactPurgesApplied: Set<String> = emptySet()
    internal var digestPurgesApplied: Set<String> = emptySet()
    internal var journalPurgesApplied: Set<String> = emptySet()
    /**
     * \u5f52\u7eb3\u90a3\u4efd\u4e0a\u4e00\u6b21\u6ca1\u5b58\u4e0a:\u5185\u5b58\u91cc\u7684\u6bd4\u6587\u4ef6\u91cc\u7684\u65b0\u3002\u518d\u53d1\u5206\u6bb5\u3001\u5f53\u65e5\u3001\u5468\u3001\u6708\u5f52\u7eb3\u7684\u8bf7\u6c42\u4e4b\u524d\u5148\u628a\u5b83\u5b58\u4e0a,
     * \u8fd8\u5b58\u4e0d\u4e0a\u5c31\u4e0d\u53d1——\u7ed3\u679c\u7559\u4e0d\u4f4f,\u53d1\u4e86\u53ea\u662f\u767d\u82b1\u4e00\u6b21\u6a21\u578b\u8c03\u7528\u3002
     */
    internal var digestUnsaved = false
    /** \u901a\u77e5\u65e5\u5fd7:\u7b2c\u4e00\u6b21\u7528\u5230\u65f6\u8bfb\u51fa\u6765([loadedJournal]);[journalUnsaved] \u662f\u8fd8\u6ca1\u5b58\u76d8\u7684\u6539\u52a8\u6570\u3002 */
    internal var journal: NoticeJournal? = null
    internal var journalUnsaved = 0
    /** \u5206\u6bb5\u5f52\u7eb3\u6512\u4e0b\u7684\u53e5\u5b50:\u7b2c\u4e00\u6b21\u7528\u5230\u65f6\u8bfb\u51fa\u6765([loadedDigest])\u3002 */
    internal var digestPool: DigestPool? = null
    /** \u6b63\u5728\u53d1\u7684\u90a3\u4e00\u6279\u5206\u6bb5\u5f52\u7eb3\u662f\u54ea\u4e2a App \u7684(\u6ca1\u6709\u5728\u53d1\u4e3a null);\u548c\u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279\u5171\u7528 [inFlight],\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a\u3002 */
    internal var notesApp: String? = null
    /** \u6b63\u5728\u505a\u7684\u90a3\u4e00\u4efd\u5f53\u65e5\u5f52\u7eb3\u662f\u54ea\u4e00\u5929\u7684(\u6ca1\u6709\u5728\u505a\u4e3a null);\u540c\u6837\u5360\u7740 [inFlight]\u3002 */
    internal var dayInFlight: Long? = null
    /** \u7528\u6237\u70b9\u4e86\u300c\u5f52\u7eb3\u4eca\u5929\u5230\u73b0\u5728\u7684\u300d,\u8fd8\u6ca1\u505a\u3002 */
    internal var todayWanted = false
    /** \u5404\u5929\u7684\u5f53\u65e5\u5f52\u7eb3\u5728\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u5df2\u7ecf\u8bd5\u8fc7\u51e0\u6b21(\u56de\u590d\u603b\u8bfb\u4e0d\u61c2\u65f6\u4e0d\u4e00\u76f4\u8bd5)\u3002 */
    internal val dayTries = HashMap<Long, Int>()
    /**
     * \u300c\u5230\u73b0\u5728\u4e3a\u6b62\u300d\u7684\u90a3\u4e00\u4efd(\u81ea\u52a8\u505a\u7684\u3001\u7528\u6237\u70b9\u7684)\u5728\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u5931\u8d25\u8fc7\u51e0\u6b21,\u53e6\u8bb0:\u4e0d\u80fd\u7b97\u8fdb [dayTries]——
     * \u4e0d\u7136\u4eca\u5929\u81ea\u52a8\u505a\u7684\u51e0\u6b21\u90fd\u8bfb\u4e0d\u61c2,\u660e\u5929\u8be5\u505a\u4eca\u5929\u5b8c\u6574\u7684\u90a3\u4e00\u4efd\u65f6\u5c31\u4e0d\u8bd5\u4e86,\u540e\u9762\u7684\u65e5\u5b50\u4e5f\u8ddf\u7740\u7b49\u5728\u5b83\u540e\u9762\u3002
     */
    internal val partialTries = HashMap<Long, Int>()
    internal val daysFlow = MutableStateFlow<List<DayDigest>>(emptyList())
    /** \u5404\u5929\u7684\u5f53\u65e5\u5f52\u7eb3,\u65b0\u7684\u5728\u524d\u3002 */
    val digestDays: StateFlow<List<DayDigest>> = daysFlow.asStateFlow()
    /** \u6b63\u5728\u505a\u7684\u90a3\u4e00\u4efd\u5468(\u6708)\u5f52\u7eb3\u662f\u54ea\u4e00\u5468(\u54ea\u4e2a\u6708)\u7684(\u6ca1\u6709\u5728\u505a\u4e3a null);\u540c\u6837\u5360\u7740 [inFlight]\u3002 */
    internal var spanInFlight: Pair<SpanKind, Long>? = null
    /** \u7528\u6237\u70b9\u4e86\u300c\u5f52\u7eb3\u672c\u5468(\u672c\u6708)\u5230\u73b0\u5728\u7684\u300d,\u8fd8\u6ca1\u505a\u3002 */
    internal var weekWanted = false
    internal var monthWanted = false
    /** \u5404\u5468\u3001\u5404\u6708\u7684\u5f52\u7eb3\u5728\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u5df2\u7ecf\u8bd5\u8fc7\u51e0\u6b21\u3002 */
    internal val spanTries = HashMap<Pair<SpanKind, Long>, Int>()
    internal val weeksFlow = MutableStateFlow<List<SpanDigest>>(emptyList())
    internal val monthsFlow = MutableStateFlow<List<SpanDigest>>(emptyList())
    /** \u5404\u5468\u7684\u5468\u5f52\u7eb3\u3001\u5404\u6708\u7684\u6708\u5f52\u7eb3,\u65b0\u7684\u5728\u524d\u3002 */
    val digestWeeks: StateFlow<List<SpanDigest>> = weeksFlow.asStateFlow()
    val digestMonths: StateFlow<List<SpanDigest>> = monthsFlow.asStateFlow()
    internal val removedFlow = MutableStateFlow<Set<Pair<SpanKind, Long>>>(emptySet())
    /** \u88ab\u7528\u6237\u5220\u6389\u4e86\u3001\u4e0d\u518d\u81ea\u52a8\u505a\u7684\u5468(\u6708)\u5f52\u7eb3\u3002 */
    val digestRemoved: StateFlow<Set<Pair<SpanKind, Long>>> = removedFlow.asStateFlow()
    internal val removedDaysFlow = MutableStateFlow<Set<Long>>(emptySet())
    /** \u88ab\u7528\u6237\u5220\u6389\u4e86\u5f53\u65e5\u5f52\u7eb3\u7684\u90a3\u51e0\u5929(\u7eaa\u5143\u65e5):\u4e0d\u4f1a\u518d\u81ea\u52a8\u505a,\u9875\u9762\u4e0a\u8981\u8fd9\u4e48\u8bf4\u3002 */
    val digestRemovedDays: StateFlow<Set<Long>> = removedDaysFlow.asStateFlow()
    internal val topicsBlockedFlow = MutableStateFlow(0)
    /** \u7528\u6237\u5220\u6389\u540e\u4e0d\u518d\u8bb0\u5f55\u7684\u8bdd\u9898\u6709\u51e0\u4e2a\u3002 */
    val topicsBlocked: StateFlow<Int> = topicsBlockedFlow.asStateFlow()
    internal val notesFlow = MutableStateFlow<List<DigestNote>>(emptyList())
    /** \u6512\u4e0b\u7684\u5206\u6bb5\u5f52\u7eb3(\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u7740\u3001\u8fd8\u6ca1\u8bfb\u51fa\u6765\u65f6\u662f\u7a7a\u7684)\u3002 */
    val digestNotes: StateFlow<List<DigestNote>> = notesFlow.asStateFlow()
    internal var status = LearnStatus.Off

    internal val mutable = MutableStateFlow(LearnState())
    val state: StateFlow<LearnState> = mutable.asStateFlow()
    internal val topicsFlow = MutableStateFlow<List<ObservedTopic>>(emptyList())
    /** \u8bdd\u9898\u6c60\u73b0\u5728\u7684\u6837\u5b50;\u6253\u5f00\u9875\u9762([open])\u4e4b\u524d\u3001\u6216\u8bfb\u4e0d\u51fa\u6765\u65f6\u662f\u7a7a\u7684\u3002 */
    val topics: StateFlow<List<ObservedTopic>> = topicsFlow.asStateFlow()
    internal val contactsFlow = MutableStateFlow(ContactsView())
    /** \u8054\u7cfb\u4eba\u73b0\u5728\u7684\u6837\u5b50;\u6253\u5f00\u9875\u9762\u4e4b\u524d\u3001\u6216\u8bfb\u4e0d\u51fa\u6765\u65f6\u662f\u7a7a\u7684\u3002 */
    val contactsView: StateFlow<ContactsView> = contactsFlow.asStateFlow()

    internal var host: CoroutineScope? = null
    internal var readLocked: () -> Boolean = { true }
    internal var inFlight: Job? = null

    internal val requestActive: Boolean get() = inFlight?.isActive == true

    suspend fun watch(locked: StateFlow<Boolean>, readLocked: () -> Boolean) {
        var mine: CoroutineScope? = null
        try {
            coroutineScope {
                mine = this
                inFlight?.cancel()
                inFlight = null
                slot.release(this@LearnRunner)
                slot.listen(this@LearnRunner) { evaluate() }
                // \u4e0a\u4e00\u6b21\u770b\u5b88\u7559\u4e0b\u7684\u300c\u5728\u53d1\u7684\u662f\u8c01\u7684\u300d\u4e5f\u6e05\u6389:\u7559\u7740\u7684\u8bdd,\u8fd9\u4e00\u6b21\u53d1\u7684\u522b\u7684\u8bf7\u6c42\u4f1a\u88ab\u5f53\u6210\u5b83\u7684\u3001\u88ab\u9519\u53d6\u6d88
                notesApp = null
                dayInFlight = null
                spanInFlight = null
                buffer.abort()
                host = this
                this@LearnRunner.readLocked = readLocked
                launch { buffer.state.collect { evaluate() } }
                launch { locked.collect { evaluate() } }
                // \u901a\u77e5\u65e5\u5fd7\u4e0d\u5b9a\u65f6:\u6bcf\u6b21\u9501\u5c4f\u3001\u89e3\u9501\u65f6\u628a\u5230\u671f\u7684\u5220\u6389\u3001\u628a\u6ca1\u5b58\u7684\u5b58\u4e0a(\u8fdb\u7a0b\u591a\u534a\u662f\u5728\u9501\u5c4f\u540e\u88ab\u7cfb\u7edf\u6536\u8d70\u7684)
                launch { locked.collect { tendJournal() } }
                launch { hooks.busy.collect { evaluate() } }
                awaitCancellation()
            }
        } finally {
            if (host === mine) {
                host = null
                inFlight = null
                notesApp = null
                dayInFlight = null
                spanInFlight = null
                // \u4e0d\u518d\u770b\u5b88(\u5b8c\u5168\u9000\u51fa):\u65e5\u5fd7\u91cc\u6ca1\u5b58\u7684\u5b58\u4e0a
                if (on() && digest()) saveJournal()
                buffer.abort()
                publish(if (on()) LearnStatus.Paused else LearnStatus.Off)
                slot.unlisten(this)
                slot.release(this)
                slot.wakeOthers(this)
            }
        }
    }

    /**
     * \u6536\u4ef6\u7bb1\u6536\u4e0b\u4e86\u4e00\u6761(\u5df2\u6e05\u6d17\u3001\u7b5b\u8fc7\u3001\u53bb\u8fc7\u91cd)\u3002\u603b\u5f00\u5173\u5173\u7740\u3001\u8fd9\u4e2a App \u4e0d\u5f52\u7eb3\u65f6\u4e0d\u6536;\u7528\u6237\u8fd8\u6ca1\u540c\u610f\u8fc7\u628a\u901a\u77e5\u53d1\u7ed9\u6a21\u578b\u65f6\u4e5f\u4e0d\u6536——
     * \u6ca1\u540c\u610f\u5c31\u4e0d\u4e3a\u5f52\u7eb3\u6512\u4efb\u4f55\u4e1c\u897f,\u539f\u6587\u4e5f\u4e0d\u843d\u76d8(\u603b\u5f00\u5173\u5f00\u7740\u4f46\u6ca1\u914d\u6a21\u578b\u3001\u7b49\u7528\u6237\u786e\u8ba4\u7684\u65f6\u5019)\u3002
     * \u540c\u610f\u8fc7\u3001\u53ea\u662f\u670d\u52a1\u5546\u6216\u6a21\u578b\u53d8\u4e86\u5728\u7b49\u91cd\u65b0\u786e\u8ba4\u7684,\u7167\u6536:\u786e\u8ba4\u4e4b\u540e\u63a5\u7740\u5f52\u7eb3\u3002
     */
    fun capture(record: NoticeRecord, newMessages: List<NoticeMessage> = emptyList()) {
        if (!on() || suspended() || consent() == null || !eligible(record.packageName)) return
        // \u901a\u77e5\u65e5\u5fd7\u53ea\u6536\u5f52\u7eb3\u6536\u7684\u90a3\u4e9b,\u800c\u4e14\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f97\u5f00\u7740
        if (digest()) record(record)
        if (buffer.capture(record, newMessages)) bump(record.packageName) { it.copy(captured = it.captured + 1) }
    }

    /**
     * \u8fd9\u4e2a\u901a\u77e5\u952e\u5176\u5b9e\u662f\u4e00\u6761\u88ab\u53cd\u590d\u91cd\u53d1\u7684\u72b6\u6001\u663e\u793a(\u5bfc\u822a\u64ad\u62a5\u4e4b\u7c7b,\u89c1 [LiveUpdates]):\u5b83\u4ece [sinceMs] \u8d77(\u8fd9\u4e00\u9635\u91cd\u53d1)\u6536\u8fdb\u6765\u3001
     * \u8fd8\u6ca1\u5f52\u7eb3\u7684\u90a3\u51e0\u6761\u53bb\u6389,\u901a\u77e5\u539f\u6587\u91cc\u7684\u4e5f\u53bb\u6389\u3002\u540c\u4e00\u4e2a\u952e\u4e0a\u66f4\u65e9\u7684\u4e0d\u52a8——\u5f88\u591a App \u6240\u6709\u63a8\u9001\u5171\u7528\u4e00\u4e2a\u901a\u77e5\u952e\u3002
     */
    fun dropLive(key: String, packageName: String, sinceMs: Long) {
        // \u5728\u9014\u7684\u8bf7\u6c42\u91cc\u53ef\u80fd\u5c31\u6709\u8fd9\u51e0\u6761:\u6b63\u5728\u7ed9\u8fd9\u4e2a App \u5199\u5206\u6bb5\u5f52\u7eb3\u7684\u90a3\u4e00\u6279,\u6216\u6b63\u5728\u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279\u91cc\u8fd9\u4e2a\u952e\u8fd9\u4e00\u9635\u7684\u4e8b\u4ef6\u3002
        // \u53d6\u6d88(\u548c\u6e05\u6389\u4e00\u4e2a App \u65f6\u4e00\u6837):\u4e0d\u7136\u56de\u590d\u56de\u6765,\u7167\u7740\u5b83\u4eec\u5199\u7684\u53e5\u5b50\u3001\u5f52\u7eb3\u51fa\u7684\u8bdd\u9898\u8fd8\u662f\u5b58\u4e0b\u4e86\u3002
        // \u53d6\u6d88\u540e\u5f52\u7eb3\u8bdd\u9898\u7684\u90a3\u4e00\u6279\u56de\u5230\u5f85\u5f52\u7eb3,\u4e0b\u9762\u4e00\u5e76\u53bb\u6389(\u4e0d\u7136\u9501\u5c4f\u4e4b\u7c7b\u518d\u53d6\u6d88\u4e00\u6b21,\u5b83\u4eec\u53c8\u4f1a\u88ab\u53d1\u51fa\u53bb);\u5269\u4e0b\u7684\u7167\u5e38\u518d\u53d1
        val stopped = notesApp == packageName || buffer.sending().any { it.key == key && it.postedAtMs >= sinceMs }
        if (stopped) stopRequest()
        buffer.forgetKey(key, sinceMs)
        if (on() && digest()) {
            // \u901a\u77e5\u539f\u6587\u91cc\u7684:\u548c\u6309 App \u5220\u4e00\u6837\u5148\u8bb0\u4e0b\u6765(\u89c1 [LearnPurges.journalPurges])\u3002\u8fd9\u4f1a\u513f\u8bfb\u4e0d\u51fa\u6765\u7684\u3001\u53bb\u6389\u4e86\u6ca1\u5b58\u4e0a\u7684,
            // \u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a——\u4e0d\u7136\u5b83\u4eec\u8fd8\u7b97\u6ca1\u5f52\u7eb3\u8fc7,\u4e0b\u4e00\u6b21\u5206\u6bb5\u5f52\u7eb3\u53c8\u53d1\u7ed9\u6a21\u578b
            val keyId = com.orbit.assistant.core.proactive.NoticeDedup.idOf(key)
            val mark = MARK_KEY + keyId + KEY_SINCE + sinceMs
            val j = loadedJournal()
            if (j == null) {
                purges.journalPurges = purges.journalPurges + mark
            } else if (j.removeKey(keyId, sinceMs, sinceMs + LIVE_WINDOW_MS)) {
                purges.journalPurges = purges.journalPurges + mark
                journalPurgesApplied = journalPurgesApplied + mark
                saveJournal()
            }
        }
        if (stopped && host != null) evaluate()
    }

    /** \u8bb0\u7740\u7684\u300c\u8fd9\u4e2a\u901a\u77e5\u952e\u8fd9\u4e00\u9635\u7684\u53bb\u6389\u300d:\u952e\u7684\u54c8\u5e0c\u3001\u4ece\u4ec0\u4e48\u65f6\u5019\u8d77;\u4e0d\u662f\u8fd9\u79cd\u8bb0\u53f7\u3001\u5199\u5f97\u4e0d\u5bf9\u7684\u4e3a null\u3002 */
    internal fun keyIn(mark: String): Pair<String, Long>? {
        if (!mark.startsWith(MARK_KEY)) return null
        val parts = mark.removePrefix(MARK_KEY).split(KEY_SINCE)
        val since = parts.getOrNull(1)?.toLongOrNull()
        return if (parts.size == 2 && parts[0].isNotEmpty() && since != null) parts[0] to since else null
    }

    /** \u8bb0\u8fdb\u901a\u77e5\u65e5\u5fd7;\u6512\u591f [JOURNAL_FLUSH_EVERY] \u6bb5\u6ca1\u5b58\u7684\u5c31\u5b58\u4e00\u6b21(\u8fdb\u7a0b\u5728\u4e24\u6b21\u5b58\u76d8\u4e4b\u95f4\u6ca1\u4e86,\u6700\u591a\u4e22\u8fd9\u4e48\u591a\u6bb5,\u6216\u4e0a\u6b21\u9501\u5c4f\u4e4b\u540e\u7684)\u3002 */
    internal fun record(record: NoticeRecord) {
        val j = loadedJournal() ?: return
        val added = j.add(record)
        if (added == 0) return
        journalUnsaved += added
        if (journalUnsaved >= JOURNAL_FLUSH_EVERY) saveJournal() else publish(status)
    }

    /** \u7cfb\u7edf\u8bf4\u8fd9\u6761\u901a\u77e5\u88ab\u79fb\u9664\u4e86:\u70b9\u5f00\u3001\u5212\u6389\u8bb0\u4e0b\u6765;\u300c\u5168\u90e8\u6e05\u9664\u300d\u4e0d\u8bf4\u660e\u4ec0\u4e48\u3002\u5df2\u7ecf\u5f52\u7eb3\u8fc7\u7684,\u8865\u5230\u5b83\u5f52\u5230\u7684\u8bdd\u9898\u4e0a\u3002 */
    fun removed(key: String, reason: Int) {
        val outcome = outcomeOf(reason)
        val late = buffer.outcome(key, outcome)
        if (late.isEmpty()) return
        val p = loadedPool() ?: return
        if (p.addOutcome(late, outcome, allowSensitive = sensitive())) save(p)
    }

    /**
     * \u8fd9\u51e0\u4e2a App \u4e0d\u518d\u5f52\u7eb3\u4e86(\u7528\u6237\u53d6\u6d88\u52fe\u9009\u3001\u8c03\u6210\u300c\u4f4e\u300d,\u6216\u5728\u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u7981\u7528):\u5b83\u4eec\u5b58\u7740\u7684\u901a\u77e5\u539f\u6587\u3001\u5206\u6bb5\u5f52\u7eb3\u7684\u53e5\u5b50,
     * \u548c\u5404\u7ea7\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fc7\u5b83\u4eec\u7684\u53e5\u5b50\u53bb\u6389;\u8bdd\u9898\u548c\u8054\u7cfb\u4eba\u4e0d\u52a8(\u8981\u5220\u7528\u300c\u6e05\u7a7a\u6765\u81ea\u5b83\u7684\u300d)\u3002\u603b\u5f00\u5173\u5173\u7740\u65f6\u4e5f\u7167\u505a\u3002
     * \u70b9\u540d\u5220,\u4e0d\u6309\u300c\u73b0\u5728\u4e0d\u591f\u683c\u7684\u90fd\u5220\u300d:\u8bfb\u54ea\u4e9b App \u7684\u540d\u5355\u8bfb\u4e0d\u51fa\u6765\u65f6,\u6ca1\u6709\u4e00\u4e2a App \u591f\u683c,\u90a3\u6837\u4f1a\u628a\u6512\u4e0b\u7684\u5168\u5220\u5149\u3002
     * \u5f52\u7eb3\u90a3\u4efd\u8fd9\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684,\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a\u3002\u8981\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002
     */
    fun forgetApps(packages: Set<String>) {
        if (packages.isNotEmpty()) {
            if (on() && digest()) journalRemove(packages)
            // \u6b63\u5728\u505a\u7684\u5f53\u65e5(\u5468\u3001\u6708)\u5f52\u7eb3\u91cc\u53ef\u80fd\u5c31\u6709\u521a\u53bb\u6389\u7684\u90a3\u4e2a App \u7684\u53e5\u5b50:\u53d6\u6d88,\u4e4b\u540e\u6309\u5269\u4e0b\u7684\u91cd\u505a
            digestRemove(packages, stopRequests = true)
        }
        poke()
    }

    /** \u5f00\u5173\u3001\u540c\u610f\u3001\u9884\u7b97\u3001\u4e0d\u5f52\u7eb3\u7684 App \u53d8\u4e86:\u4e0d\u518d\u6536\u7684 App \u7684\u4e8b\u4ef6\u53bb\u6389,\u5728\u53d1\u7684\u8bf7\u6c42\u8be5\u505c\u7684\u505c,\u91cd\u65b0\u770b\u4e00\u904d\u3002\u8981\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002 */
    fun poke() {
        val sending = buffer.sending().firstOrNull()?.packageName
        if (sending != null && (!on() || !eligible(sending))) stopRequest()
        notesApp?.let { if (!on() || !digest() || !eligible(it)) stopRequest() }
        if ((dayInFlight != null || spanInFlight != null) && (!on() || !digest())) stopRequest()
        buffer.purge(eligible)
        // \u901a\u77e5\u539f\u6587:\u603b\u5f00\u5173\u6216\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5173\u4e86\u5c31\u6574\u4efd\u5220\u6389\u3002\u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684\u53e5\u5b50\u548c\u5404\u7ea7\u5f52\u7eb3\u4e0d\u8ddf\u7740\u5f00\u5173\u5220;
        // \u67d0\u4e2a App \u4e0d\u518d\u5f52\u7eb3\u65f6\u5b83\u5b58\u7740\u7684\u4e1c\u897f\u7531 forgetApps \u70b9\u540d\u53bb\u6389,\u8fd9\u91cc\u4e0d\u6309\u591f\u4e0d\u591f\u683c\u53bb\u5220
        if (!on() || !digest()) dropJournal()
        if (host != null) evaluate() else publish(if (on()) LearnStatus.Paused else LearnStatus.Off)
    }

    fun budgetChanged() {
        budgetOutDay = null
        poke()
    }

    /**
     * \u5173\u6389\u4e3b\u52a8\u80fd\u529b:\u8bf7\u6c42\u53d6\u6d88,\u6ca1\u5904\u7406\u5b8c\u7684\u4e8b\u4ef6\u3001\u901a\u77e5\u539f\u6587\u548c\u8ba1\u6570\u6e05\u6389\u3002\u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684(\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u3001\u53e5\u5b50\u3001\u5404\u7ea7\u5f52\u7eb3)\u4e0d\u52a8,
     * \u7531\u7528\u6237\u81ea\u5df1\u5220\u3002
     */
    fun clear() {
        stopRequest()
        buffer.clear()
        dropJournal()
        todayWanted = false
        weekWanted = false
        monthWanted = false
        feed.clear()
        lastDistilledAtMs = null
        failures = 0
        holdUntilMs = 0L
        publish(if (on()) LearnStatus.Paused else LearnStatus.Off)
    }

    // ---- \u9875\u9762\u4e0a\u7684\u64cd\u4f5c(\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03) ----

    /**
     * \u6253\u5f00\u9875\u9762\u65f6:\u8bfb\u51fa\u8bdd\u9898\u6c60\u548c\u8054\u7cfb\u4eba\u5e76\u6574\u7406\u4e00\u904d(\u4e22\u6389\u6de1\u5fd8\u7684\u3001\u53bb\u6389\u6307\u7740\u6ca1\u4e86\u7684\u8bdd\u9898\u7684\u8fde\u63a5);\u6709\u6539\u52a8\u5c31\u5b58\u3002
     * \u5931\u8d25\u540e\u505c\u7740\u7684\u4e5f\u4e0d\u518d\u505c(\u7528\u6237\u5728\u770b\u8fd9\u4e00\u9875,\u591a\u534a\u662f\u521a\u6539\u4e86\u8bbe\u7f6e\u60f3\u770b\u7ed3\u679c):\u6709\u5230\u671f\u7684\u5c31\u518d\u8bd5\u4e00\u6b21,\u518d\u5931\u8d25\u7167\u6837\u63a5\u7740\u62c9\u957f\u3002
     */
    fun open() {
        holdUntilMs = 0L
        val p = loadedPool()
        if (p != null) {
            val dropped = p.maintain(clock())
            if (dropped.isNotEmpty()) {
                buffer.forgetTopics(dropped)
                save(p)
            } else {
                topicsFlow.value = p.all()
        topicsBlockedFlow.value = p.blockedCount
            }
        }
        loadedContacts()?.let { c -> if (c.maintain(clock(), p?.all()?.map { it.id }?.toSet())) saveContacts(c) }
        // \u5230\u671f\u7684\u5f52\u7eb3\u4e0d\u7ba1\u5f00\u5173\u5f00\u6ca1\u5f00\u90fd\u5220(\u5173\u7740\u65f6\u4e1c\u897f\u8fd8\u7559\u7740,\u671f\u9650\u7167\u7b97)
        freshDigest()
        // \u901a\u77e5\u539f\u6587\u4e5f\u8bfb\u51fa\u6765:\u9875\u9762\u4e0a\u300c\u6e05\u7a7a\u6765\u81ea\u5b83\u7684\u300d\u8981\u5217\u51fa\u53ea\u6709\u539f\u6587\u3001\u8fd8\u6ca1\u5f52\u7eb3\u51fa\u4e1c\u897f\u7684 App(\u6ca1\u5728\u770b\u5b88\u65f6\u5b83\u8fd8\u6ca1\u8bfb\u8fc7)
        if (on() && digest()) loadedJournal()
        if (p == null) publish(LearnStatus.StoreUnavailable) else if (host != null) evaluate()
    }

    companion object {
        /** \u8bb0\u7740\u7684\u5220\u9664\u91cc\u8868\u793a\u300c\u654f\u611f\u7c7b\u300d\u7684\u90a3\u4e00\u9879;\u4e0d\u4ee5\u5192\u53f7\u5f00\u5934\u7684\u90fd\u662f\u5305\u540d(\u5305\u540d\u91cc\u4e0d\u4f1a\u6709\u5192\u53f7)\u3002 */
        const val PURGE_SENSITIVE = ":sensitive"
        /** \u8bb0\u7740\u7684\u5355\u5220:\u540e\u9762\u8ddf\u7740\u7f16\u53f7(\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u3001\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3)\u6216\u7eaa\u5143\u65e5(\u67d0\u5929\u3001\u67d0\u5468\u3001\u67d0\u4e2a\u6708\u7684\u5f52\u7eb3\u7684\u8d77\u5934\u90a3\u5929)\u3002 */
        /** \u8bb0\u7740\u7684\u300c\u5168\u6e05\u300d:\u6574\u4efd\u6ca1\u5220\u6389(\u5b58\u4e0d\u4e0a\u3001\u6587\u4ef6\u4e5f\u5220\u4e0d\u6389),\u8bfb\u5f97\u51fa\u6765\u65f6\u628a\u91cc\u9762\u7684\u5168\u6e05\u6389\u3002 */
        internal const val MARK_ALL = ":all"
        internal const val MARK_TOPIC = ":topic:"
        internal const val MARK_CONTACT = ":contact:"
        /** \u901a\u77e5\u539f\u6587\u4e0a:\u67d0\u4e2a\u901a\u77e5\u952e\u67d0\u4e00\u9635\u7684\u90a3\u51e0\u6bb5\u3002\u540e\u9762\u662f\u952e\u7684\u54c8\u5e0c\u3001[KEY_SINCE]\u3001\u4ece\u4ec0\u4e48\u65f6\u5019\u8d77(\u6beb\u79d2)\u3002 */
        internal const val MARK_KEY = ":key:"
        internal const val KEY_SINCE = "@"
        /** \u90a3\u4e00\u9635\u6709\u591a\u957f:\u8ba4\u72b6\u6001\u663e\u793a\u65f6\u5f80\u56de\u770b\u7684\u7a97\u53e3\u3002 */
        internal const val LIVE_WINDOW_MS = com.orbit.assistant.core.proactive.LiveUpdates.WINDOW_MS
        /** \u4e00\u6b21\u5408\u5e76:\u540e\u9762\u662f\u5e76\u6389\u7684\u8bdd\u9898 id\u3001[MERGE_INTO]\u3001\u5e76\u8fdb\u53bb\u7684\u8bdd\u9898 id\u3002\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u4e24\u4efd\u4e0a\u90fd\u53ef\u80fd\u8bb0\u7740\u3002 */
        internal const val MARK_MERGE = ":merge:"
        internal const val MERGE_INTO = ">"
        internal const val MARK_NOTE = ":note:"
        internal const val MARK_DAY = ":day:"
        internal const val MARK_WEEK = ":week:"
        internal const val MARK_MONTH = ":month:"

        /** \u4e0d\u8bb0\u8054\u7cfb\u4eba\u65f6\u7528\u7684(\u6d4b\u8bd5\u3001\u6216\u6ca1\u7ed9\u5b58\u653e\u5904):\u8bfb\u51fa\u6765\u603b\u662f\u7a7a\u7684,\u5b58\u4e86\u4e5f\u4e0d\u7559\u3002 */
        internal object NoContacts : ContactPoolStore {
            override fun load() = ContactPoolData()
            override fun save(data: ContactPoolData) {}
            override fun dropBroken() {}
            override fun wipe() {}
        }

        /** \u5e26\u8fdb\u4efb\u52a1\u7684\u90a3\u4e00\u6bb5\u91cc\u6700\u591a\u653e\u51e0\u4e2a\u8bdd\u9898\u3001\u51e0\u4e2a\u8054\u7cfb\u4eba(\u6309\u5f3a\u5f31\u53d6;\u6574\u6bb5\u53e6\u6709 token \u4e0a\u9650)\u3002 */
        /** \u4e00\u6b21\u6700\u591a\u8fde\u7740\u76f4\u63a5\u8bb0\u4e0b\u51e0\u4efd\u300c\u6ca1\u6709\u53ef\u5f52\u7eb3\u7684\u300d\u5468(\u6708)\u5f52\u7eb3(\u9632\u7740\u5199\u9519\u4e86\u8f6c\u4e0d\u51fa\u6765)\u3002 */
        internal const val AUTO_SPANS_MAX = 64
        const val OBSERVED_TOPICS = 40
        const val OBSERVED_PEOPLE = 20

        /** \u901a\u77e5\u65e5\u5fd7\u6512\u591f\u8fd9\u4e48\u591a\u6bb5\u6ca1\u5b58\u7684\u5c31\u5b58\u4e00\u6b21\u3002 */
        const val JOURNAL_FLUSH_EVERY = 20

        /** \u4e0d\u5b58\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u65f6\u7528\u7684(\u6d4b\u8bd5\u3001\u6216\u6ca1\u7ed9\u5b58\u653e\u5904)\u3002 */
        internal object NoDigest : DigestStore {
            override fun load() = DigestData()
            override fun save(data: DigestData) {}
            override fun wipe() {}
        }

        /** \u4e0d\u5b58\u901a\u77e5\u65e5\u5fd7\u65f6\u7528\u7684(\u6d4b\u8bd5\u3001\u6216\u6ca1\u7ed9\u5b58\u653e\u5904)\u3002 */
        internal object NoJournal : NoticeJournalStore {
            override fun load(): NoticeJournalData? = null
            override fun save(data: NoticeJournalData) {}
            override fun wipe() {}
        }

        /** \u53ea\u5728\u5185\u5b58\u91cc\u8bb0\u7740\u7684(\u6d4b\u8bd5\u7528;\u6b63\u5f0f\u7684\u662f [ProactivePrefs])\u3002 */
        internal class MemoryPurges : LearnPurges {
            override var topicPurges: Set<String> = emptySet()
            override var contactPurges: Set<String> = emptySet()
            override var digestPurges: Set<String> = emptySet()
            override var journalPurges: Set<String> = emptySet()
        }

        /** \u7cfb\u7edf\u7684\u79fb\u9664\u539f\u56e0 → \u7528\u6237\u505a\u4e86\u4ec0\u4e48\u3002\u70b9\u5f00\u3001\u5355\u72ec\u5212\u6389\u624d\u7b97;\u300c\u5168\u90e8\u6e05\u9664\u300d\u548c\u522b\u7684\u90fd\u4e0d\u8bf4\u660e\u4ec0\u4e48\u3002 */
        fun outcomeOf(reason: Int): LearnOutcome = when (reason) {
            NotificationListenerService.REASON_CLICK -> LearnOutcome.Opened
            NotificationListenerService.REASON_CANCEL -> LearnOutcome.Dismissed
            else -> LearnOutcome.None
        }
    }
}
