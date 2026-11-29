package com.orbit.assistant.proactive

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.format.DateUtils
import android.util.Log
import com.orbit.assistant.R
import com.orbit.assistant.core.proactive.CatchUp
import com.orbit.assistant.core.proactive.GrantResult
import com.orbit.assistant.core.proactive.ListenerGrant
import com.orbit.assistant.core.proactive.LiveUpdates
import com.orbit.assistant.core.proactive.NoticeDedup
import com.orbit.assistant.core.proactive.NoticeFilter
import com.orbit.assistant.core.proactive.NoticeHints
import com.orbit.assistant.core.proactive.NoticeInbox
import com.orbit.assistant.core.proactive.LearnLevel
import com.orbit.assistant.core.proactive.SourceTier
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.NoticeShapes
import com.orbit.assistant.core.proactive.NoticeView
import com.orbit.assistant.core.proactive.NoticeSource
import com.orbit.assistant.core.proactive.NoticeTalk
import com.orbit.assistant.core.proactive.TriageConsent
import com.orbit.assistant.core.proactive.TriageTarget
import com.orbit.assistant.core.device.shell.ShellCommandRunner
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.KeystoreKeyCipher
import com.orbit.assistant.settings.ui.classifierLanguage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * \u4e3b\u52a8\u80fd\u529b(\u5165\u53e3\u5728\u8bbe\u7f6e\u9996\u9875,\u9ed8\u8ba4\u5173\u7740):\u8bfb\u7528\u6237\u9009\u5b9a\u7684 App \u7684\u901a\u77e5,\u7b5b\u9009\u3001\u53bb\u91cd\u540e\u653e\u8fdb\u5185\u5b58\u91cc\u7684\u6536\u4ef6\u7bb1\u3002
 * \u7528\u6237\u786e\u8ba4\u8fc7\u628a\u901a\u77e5\u6587\u5b57\u53d1\u7ed9\u54ea\u4e2a\u670d\u52a1\u5546\u3001\u54ea\u4e2a\u6a21\u578b(\u8f7b\u91cf,\u6ca1\u6709\u7528\u4e3b\u6a21\u578b)\u4e4b\u540e:[TriageRunner] \u6309 App \u5206\u6279\u5224\u6210\u5ffd\u7565\u3001\u8bb0\u4e0b\u6216
 * \u503c\u5f97\u63d0\u9192,\u7ed3\u679c\u53ea\u5728\u5185\u5b58\u91cc;[LearnRunner] \u4ece\u4e2d\u5f52\u7eb3\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u548c\u5404\u7ea7\u6d88\u606f\u5f52\u7eb3,\u52a0\u5bc6\u5b58\u5728\u672c\u673a\u3002\u6ca1\u786e\u8ba4\u8fc7\u3001\u6216\u5b9e\u9645\u8981\u7528\u7684
 * \u670d\u52a1\u5546\u548c\u6a21\u578b\u4e0e\u786e\u8ba4\u8fc7\u7684\u4e0d\u4e00\u6837\u65f6,\u4ec0\u4e48\u90fd\u4e0d\u53d1\u3002
 *
 * \u7184\u5c4f\u6216\u9501\u5c4f\u65f6\u4e0d\u8bfb:\u770b\u5230\u9501\u7740\u5c31\u8bb0\u4e0b\u65f6\u95f4\u5e76\u8bf7\u7cfb\u7edf\u89e3\u7ed1\u76d1\u542c;\u89e3\u9501\u540e\u8bf7\u7cfb\u7edf\u91cd\u7ed1,\u8fde\u4e0a\u65f6\u628a\u9501\u5c4f\u4e4b\u540e\u53d1\u51fa\u3001\u8fd8\u5728\u901a\u77e5\u680f\u91cc\u7684\u8865\u4e0a\u3002
 * \u8bf7\u4e86\u91cd\u7ed1\u5374\u6ca1\u8fde\u4e0a(\u7cfb\u7edf\u81ea\u5df1\u6ca1\u7ed1\u4e0a\u76d1\u542c,\u90a3\u4e2a\u8bf7\u6c42\u5bf9\u5b83\u65e0\u6548)\u65f6,\u8ba9\u7cfb\u7edf\u91cd\u65b0\u767b\u8bb0\u4e00\u6b21,\u89c1 [ListenerReconnect]\u3002
 * \u9501\u5c4f\u72b6\u6001\u7531 [ProactiveLockWatch] \u770b:\u5e7f\u64ad\u53ea\u5f53\u300c\u8be5\u91cd\u65b0\u770b\u4e00\u773c\u300d,\u72b6\u6001\u6bcf\u6b21\u4ece\u7cfb\u7edf\u8bfb;\u7184\u5c4f\u65f6\u4e0d\u5b9a\u65f6\u505a\u4efb\u4f55\u4e8b,\u4e0d\u8ba9\u624b\u673a\u4e3a\u8fd9\u4e2a\u529f\u80fd\u9192\u3002
 * \u6240\u6709\u5904\u7406\u90fd\u5728\u4e00\u6761\u4e32\u884c\u7684\u534f\u7a0b\u4e0a\u505a,\u7cfb\u7edf\u56de\u8c03\u53ea\u662f\u628a\u4e8b\u60c5\u4e22\u8fc7\u53bb\u3002
 */
class ProactiveRuntime(
    context: Context,
    private val flags: FeatureFlags,
    val allowed: NoticeAllowStore,
    /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u6b64\u523b\u7684\u6837\u5b50;\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e3b\u52a8\u80fd\u529b\u6574\u4e2a\u505c\u7740(\u89c1 [AppGate])\u3002 */
    private val access: () -> AppGate,
    /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u53d8\u4e86\u5c31\u53d1\u4e00\u6b21(\u6536\u96c6\u65f6\u5148\u7ed9\u73b0\u5728\u7684):\u7981\u7528\u4e4b\u540e,\u5df2\u7ecf\u6536\u4e0b\u7684\u4e00\u5e76\u53bb\u6389;\u8bfb\u4e0d\u51fa\u6765\u3001\u53c8\u8bfb\u5f97\u51fa\u6765\u65f6\u91cd\u65b0\u770b\u4e00\u904d\u3002 */
    private val accessChanges: Flow<AppGate>,
    /** \u300c\u7531 Orbit \u52a9\u624b\u6388\u6743\u300d\u7528\u7684 shell \u547d\u4ee4\u901a\u9053;\u53ea\u5728\u7528\u6237\u70b9\u4e86\u6309\u94ae\u65f6\u624d\u53d6,\u529f\u80fd\u5173\u7740\u65f6\u4e0d\u78b0\u624b\u673a\u80fd\u529b\u3002 */
    private val shellRunner: () -> ShellCommandRunner,
    /** \u5224\u5b9a\u8981\u7528\u7684\u6a21\u578b\u3001\u7528\u91cf\u548c\u300c\u6709\u4efb\u52a1\u5728\u8dd1\u300d;\u5224\u5b9a\u5173\u7740\u65f6\u4e0d\u78b0\u3002 */
    private val triageHooks: TriageHooks,
) {
    private val app = context.applicationContext
    private val prefs = ProactivePrefs(app.getSharedPreferences(ProactivePrefs.FILE, Context.MODE_PRIVATE))
    // \u4e0a\u6b21\u9009\u4e86\u300c\u4e0d\u8bfb\u300d\u3001\u540d\u5355\u6587\u4ef6\u5374\u6ca1\u5199\u6210\u7684 App:\u5148\u7167\u529e,\u518d\u505a\u522b\u7684(\u4e0b\u9762\u6ca1\u6709\u54ea\u4e00\u6b65\u5728\u8fd9\u4e4b\u524d\u8bfb\u540d\u5355)
    init { AllowEdits.replay(allowed, prefs) }
    private val power = app.getSystemService(PowerManager::class.java)
    private val keyguard = app.getSystemService(KeyguardManager::class.java)
    private val component = ComponentName(app, NoticeListenerService::class.java)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val lock = ProactiveLockWatch({ ProactiveLockWatch.Reading(power.isInteractive, keyguard.isKeyguardLocked) }, scope)

    val inbox = NoticeInbox()
    private val dedup: NoticeDedup = NoticeDedup.decode(prefs.dedup)
    /** \u88ab App \u53cd\u590d\u91cd\u53d1\u7684\u72b6\u6001\u663e\u793a(\u5bfc\u822a\u64ad\u62a5\u4e4b\u7c7b)\u8ba4\u51fa\u6765\u5c31\u4e0d\u6536;\u53ea\u5728\u5185\u5b58\u91cc\u3002 */
    private val live = LiveUpdates()
    private val policy = ProactiveLockPolicy(prefs.lastLockedAtMs)

    private val _enabled = MutableStateFlow(false)
    /** \u603b\u5f00\u5173(\u5728\u8fd9\u4e2a\u7248\u672c\u4e0a\u80fd\u7528\u3001\u5e76\u4e14\u5f00\u7740)\u3002\u5224\u5b9a\u548c\u5f52\u7eb3\u90fd\u53ea\u770b\u5b83\u548c [consent]\u3002 */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private val _consent = MutableStateFlow(prefs.consent)
    /** \u7528\u6237\u540c\u610f\u628a\u901a\u77e5\u6587\u5b57\u53d1\u7ed9\u7684\u90a3\u4e2a\u670d\u52a1\u5546\u548c\u6a21\u578b(\u5224\u5b9a\u3001\u5f52\u7eb3\u5171\u7528);\u6ca1\u6709\u5b83\u4ec0\u4e48\u90fd\u4e0d\u53d1\u3002 */
    val consent: StateFlow<TriageConsent?> = _consent.asStateFlow()
    private val _triageLimit = MutableStateFlow(flags.proactiveDailyTokenBudget())
    /** \u4e3b\u52a8\u80fd\u529b\u6bcf\u5929\u7684 Token \u4e0a\u9650\u3002 */
    val triageLimit: StateFlow<Long> = _triageLimit.asStateFlow()
    /** \u5224\u5b9a\u548c\u5f52\u7eb3\u5171\u7528:\u4e3b\u52a8\u80fd\u529b\u7684\u540e\u53f0\u8bf7\u6c42\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a\u3002 */
    private val requests = RequestSlot()
    private val triage = TriageRunner(
        inbox, triageHooks,
        on = { _enabled.value },
        consent = { _consent.value },
        budgetLimit = flags::proactiveDailyTokenBudget,
        language = ::triageLanguage,
        log = { Log.i(TAG, it) },
        surfaceCap = { _learnLevel.value.surfaceCap },
        suspended = { !access().known },
        slot = requests,
    )
    val triageState = triage.state

    private val _learnOptOut = MutableStateFlow(prefs.learnOptOut)
    /** \u6765\u6e90\u6863\u4f4d\u662f\u300c\u4f4e\u300d\u7684 App:\u8bfb\u5b83\u7684\u901a\u77e5,\u4f46\u4e0d\u4ece\u5b83\u5f52\u7eb3\u3002 */
    val learnOptOut: StateFlow<Set<String>> = _learnOptOut.asStateFlow()
    private val _learnSensitive = MutableStateFlow(prefs.learnSensitive)
    /** \u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5f00\u5173;\u9ed8\u8ba4\u5173\u3002 */
    val learnSensitive: StateFlow<Boolean> = _learnSensitive.asStateFlow()
    private val _learnLevel = MutableStateFlow(LearnLevel.ofWire(prefs.learnLevel))
    /** \u6fc0\u8fdb\u7a0b\u5ea6(\u9ed8\u8ba4\u6700\u4fdd\u5b88\u7684\u4e00\u6863)\u3002 */
    val learnLevel: StateFlow<LearnLevel> = _learnLevel.asStateFlow()
    private val _learnHigh = MutableStateFlow(prefs.learnHigh)
    /** \u6765\u6e90\u6863\u4f4d\u8c03\u6210\u300c\u9ad8\u300d\u7684 App\u3002 */
    val learnHigh: StateFlow<Set<String>> = _learnHigh.asStateFlow()
    private val _learnDigest = MutableStateFlow(prefs.learnDigest)
    /** \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f00\u5173(\u9ed8\u8ba4\u5173):\u5f00\u7740\u65f6\u901a\u77e5\u539f\u6587\u52a0\u5bc6\u5b58\u5728\u672c\u673a,\u6700\u591a\u4e24\u5929\u3002 */
    val learnDigest: StateFlow<Boolean> = _learnDigest.asStateFlow()
    private val learn = LearnRunner(
        triageHooks,
        on = { _enabled.value },
        consent = { _consent.value },
        budgetLimit = flags::proactiveDailyTokenBudget,
        language = ::triageLanguage,
        eligible = { pkg -> BlockedApps.learnEligible(pkg, allowed.current(), _learnOptOut.value, access().blocked) },
        suspended = { !access().known },
        slot = requests,
        sensitive = { _learnSensitive.value },
        store = TopicPoolFile(app.filesDir, KeystoreKeyCipher(TopicPoolFile.KEY_ALIAS)),
        digest = { _learnDigest.value },
        journalStore = NoticeJournalFile(app.filesDir, KeystoreKeyCipher(NoticeJournalFile.KEY_ALIAS)),
        digestStore = DigestFile(app.filesDir, KeystoreKeyCipher(DigestFile.KEY_ALIAS)),
        appLabel = { com.orbit.assistant.task.ConfirmationNotifier.appLabel(app, it) },
        contactStore = ContactPoolFile(app.filesDir, KeystoreKeyCipher(ContactPoolFile.KEY_ALIAS)),
        purges = prefs,
        log = { Log.i(TAG, it) },
    )
    val learnState = learn.state
    val learnTopics = learn.topics
    val learnTopicsBlocked = learn.topicsBlocked
    val learnDigestRemoved = learn.digestRemoved
    val learnDigestRemovedDays = learn.digestRemovedDays
    val learnContactsView = learn.contactsView
    /** \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u6512\u4e0b\u7684\u53e5\u5b50(\u5206\u6bb5\u5f52\u7eb3)\u3002 */
    val learnDigestNotes = learn.digestNotes
    /** \u5404\u5929\u7684\u5f53\u65e5\u5f52\u7eb3,\u65b0\u7684\u5728\u524d\u3002 */
    val learnDigestDays = learn.digestDays
    val learnDigestWeeks = learn.digestWeeks
    val learnDigestMonths = learn.digestMonths

    @Volatile private var service: NoticeListenerService? = null
    private val connected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = connected.asStateFlow()

    /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bbe\u7f6e\u8bfb\u4e0d\u8bfb\u5f97\u51fa\u6765(\u8bbe\u7f6e\u9875\u7684\u72b6\u6001\u5361\u7528;\u6ca1\u5728\u770b\u5b88\u65f6\u4e5f\u662f\u51c6\u7684)\u3002\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e3b\u52a8\u80fd\u529b\u6574\u4e2a\u505c\u7740\u3002 */
    val accessKnown: Flow<Boolean> = accessChanges.map { it.known }.distinctUntilChanged()
    fun accessKnownNow(): Boolean = access().known
    /** \u5728\u8dd1(\u529f\u80fd\u5f00\u7740,\u4e14\u4e0d\u5728\u300c\u5b8c\u5168\u9000\u51fa\u300d\u671f\u95f4)\u65f6\u624d\u6709\u7684\u770b\u5b88:\u9501\u5c4f\u5e7f\u64ad\u4e0e\u72b6\u6001\u6536\u96c6\u3002 */
    private var watching: Job? = null
    private var receiver: BroadcastReceiver? = null
    /** \u8bf7\u8fc7\u91cd\u7ed1\u4e4b\u540e\u7b49\u7740\u770b\u8fde\u4e0a\u6ca1\u6709\u7684\u90a3\u4e00\u4e0b(\u89c1 [reconnectLater])\u3002 */
    private var reconnecting: Job? = null

    /** \u603b\u5f00\u5173:\u5165\u53e3\u5728\u8bbe\u7f6e\u9996\u9875,\u6bcf\u4e2a\u7248\u672c\u90fd\u770b\u5f97\u5230\u3001\u5173\u5f97\u6389\u3002 */
    private fun wanted(): Boolean = flags.proactive()

    /**
     * \u529f\u80fd\u5f00\u7740\u65f6,\u8fdb\u7a0b\u8d77\u6765\u3001\u6216\u7528\u6237\u4ece\u300c\u5b8c\u5168\u9000\u51fa\u300d\u56de\u6765\u65f6\u8c03\u4e00\u6b21(OrbitApp \u53ea\u5728\u5f00\u5173\u5f00\u7740\u65f6\u8c03)\u3002
     * [paused] \u4e3a true(\u5b8c\u5168\u9000\u51fa\u671f\u95f4)\u65f6\u53ea\u628a\u7ec4\u4ef6\u72b6\u6001\u5bf9\u9f50\u5f00\u5173,\u4e0d\u5f00\u59cb\u770b\u5b88\u3002
     */
    fun start(paused: Boolean) {
        val on = wanted()
        _enabled.value = on
        if (on) enableComponent()
        if (on && !paused) scope.launch { begin() }
    }

    /**
     * \u300c\u5b8c\u5168\u9000\u51fa\u300d\u65f6\u8c03:\u505c\u4e0b\u770b\u5b88\u5e76\u8bf7\u7cfb\u7edf\u89e3\u7ed1,\u5f00\u5173\u548c\u767d\u540d\u5355\u90fd\u4e0d\u52a8\u3002\u4e4b\u540e\u7cfb\u7edf\u4e3a\u522b\u7684\u670d\u52a1\u628a\u8fdb\u7a0b\u62c9\u8d77\u6765\u3001
     * \u53c8\u628a\u76d1\u542c\u7ed1\u4e0a\u65f6,[onConnected] \u770b\u5230\u6ca1\u5728\u770b\u5b88\u4f1a\u518d\u89e3\u7ed1;\u7528\u6237\u91cd\u65b0\u6253\u5f00 Orbit \u65f6\u7531 [start] \u6062\u590d\u3002
     */
    fun pause() {
        scope.launch {
            end()
            unbind()
        }
    }

    /**
     * \u8bbe\u7f6e\u9875\u7684\u603b\u5f00\u5173:\u552f\u4e00\u6539\u5f00\u5173\u7684\u5165\u53e3\u3002\u6253\u5f00\u65f6 [target] \u662f\u786e\u8ba4\u6846\u91cc\u7ed9\u7528\u6237\u770b\u8fc7\u7684\u90a3\u4e00\u5bb6\u90a3\u4e2a\u6a21\u578b,\u540c\u610f\u5c31\u5bf9\u7740\u5b83\u8bb0
     * (\u6ca1\u914d\u6a21\u578b\u65f6\u4e3a null:\u5148\u5f00\u7740\u6536,\u4e0d\u53d1\u4efb\u4f55\u4e1c\u897f,\u914d\u597d\u6a21\u578b\u540e\u5728\u9875\u9762\u4e0a\u786e\u8ba4)\u3002\u5173\u6389\u65f6\u540c\u610f\u4e00\u5e76\u6e05\u6389:\u518d\u6253\u5f00\u8981\u91cd\u65b0\u786e\u8ba4\u3002
     * \u5173\u6389\u4e0d\u5220\u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684\u4e1c\u897f(\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u3001\u5404\u7ea7\u5f52\u7eb3):\u90a3\u4e9b\u7531\u7528\u6237\u81ea\u5df1\u6e05;\u901a\u77e5\u539f\u6587\u548c\u5185\u5b58\u91cc\u6ca1\u5904\u7406\u5b8c\u7684\u6e05\u6389\u3002
     */
    fun setEnabled(on: Boolean, target: TriageTarget? = null) {
        flags.setProactive(on)
        setConsent(TriageConsent.afterSwitch(on, target, _consent.value))
        _enabled.value = on
        scope.launch {
            if (on) {
                // \u6253\u5f00\u4e4b\u524d\u5df2\u5728\u901a\u77e5\u680f\u91cc\u7684\u79ef\u538b\u4e00\u6761\u90fd\u4e0d\u6536
                prefs.enabledAtMs = System.currentTimeMillis()
                enableComponent()
                begin()
            } else {
                // \u5173\u6389\u53ea\u8bf7\u7cfb\u7edf\u89e3\u7ed1,\u4e0d\u628a\u7ec4\u4ef6\u505c\u7528:\u771f\u673a\u4e0a(Android 16)\u7ec4\u4ef6\u4e00\u505c\u7528,\u7cfb\u7edf\u5c31\u628a\u901a\u77e5\u4f7f\u7528\u6743\u6536\u56de,
                // \u518d\u6253\u5f00\u5f97\u8ba9\u7528\u6237\u91cd\u65b0\u6388\u6743\u3002\u89e3\u7ed1\u540e\u7cfb\u7edf\u4e0d\u518d\u9001\u901a\u77e5;\u8fdb\u7a0b\u91cd\u542f\u88ab\u7cfb\u7edf\u91cd\u65b0\u7ed1\u4e0a\u65f6,[onConnected] \u91cc\u518d\u89e3\u7ed1\u3002
                end()
                unbind()
                inbox.clear()
                triage.clear()
                learn.clear()
                dedup.clear()
                live.clear()
                prefs.clearDedup()
            }
        }
    }

    /**
     * \u7cfb\u7edf\u8bbe\u7f6e\u91cc\u6709\u6ca1\u6709\u7ed9 Orbit \u901a\u77e5\u4f7f\u7528\u6743\u3002\u95ee\u901a\u77e5\u670d\u52a1\u672c\u8eab,\u4e0d\u8bfb `enabled_notification_listeners` \u90a3\u4e2a\u8bbe\u7f6e\u9879:
     * \u771f\u673a\u4e0a\u4f7f\u7528\u6743\u88ab\u6536\u56de\u540e\u90a3\u4e2a\u8bbe\u7f6e\u9879\u91cc\u8fd8\u7559\u7740\u65e7\u503c\u3002
     */
    fun authorized(): Boolean = runCatching {
        app.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component)
    }.getOrDefault(false)

    private val granting = Mutex()

    /**
     * \u7528\u6237\u5728\u4e3b\u52a8\u80fd\u529b\u9875\u70b9\u300c\u7531 Orbit \u52a9\u624b\u6388\u6743\u300d\u5e76\u786e\u8ba4\u540e\u8c03:\u7ecf\u5185\u7f6e\u52a9\u624b(\u6216\u5df2\u914d\u5bf9\u7684\u8fde\u63a5)\u4ee5 shell \u8eab\u4efd\u7ed9\u76d1\u542c\u5f00\u901a\u77e5\u4f7f\u7528\u6743\u3002
     * \u53ea\u7531\u7528\u6237\u64cd\u4f5c\u89e6\u53d1,\u4e0d\u5728\u540e\u53f0\u81ea\u52a8\u8c03;\u7528\u6237\u79bb\u5f00\u9875\u9762\u4e5f\u8dd1\u5b8c(\u6388\u6743\u751f\u6548\u4e86\u8981\u91cd\u7ed1)\u3002\u540c\u4e00\u65f6\u95f4\u53ea\u8dd1\u4e00\u6b21(\u540e\u6765\u7684\u6392\u961f,\u8f6e\u5230\u65f6\u5df2\u6388\u6743\u5c31\u76f4\u63a5\u7b97\u6210\u529f)\u3002
     * \u751f\u6548\u540e\u7167\u89e3\u9501\u7684\u8def\u5b50\u8bf7\u7cfb\u7edf\u91cd\u7ed1,\u4e0d\u7528\u79bb\u5f00\u9875\u9762\u3002\u65e5\u5fd7\u91cc\u53ea\u8bb0\u7ed3\u679c\u7c7b\u522b\u548c\u622a\u77ed\u7684\u547d\u4ee4\u8f93\u51fa,\u6ca1\u6709\u901a\u77e5\u5185\u5bb9\u3002
     */
    suspend fun grantViaHelper(): GrantResult = execScope.async { granting.withLock { grantLocked() } }.await()

    private suspend fun grantLocked(): GrantResult {
        val command = ListenerGrant.command(component.packageName, component.className)
        val r = ListenerGrant.run(
            command,
            // \u547d\u4ee4\u901a\u9053\u91cc\u7684\u8c03\u7528\u4f1a\u963b\u585e\u3001\u4e0d\u54cd\u5e94\u53d6\u6d88:\u653e\u5230\u5355\u72ec\u7684\u534f\u7a0b\u91cc\u8dd1,\u8d85\u65f6\u53ea\u653e\u5f03\u7b49\u5f85,\u4e0d\u5fc5\u7b49\u5b83\u8fd4\u56de
            exec = { cmd -> execScope.async { shellRunner().exec(cmd) }.await() },
            authorized = ::authorized,
            ensureEnabled = ::enableComponent,
            onGranted = { scope.launch { if (watching != null && !connected.value) run(listOf(ProactiveLockPolicy.Action.Rebind)) } },
        )
        when (r) {
            is GrantResult.Refused -> Log.i(TAG, "helper grant refused: ${r.output}")
            else -> Log.i(TAG, "helper grant: ${r.javaClass.simpleName}")
        }
        return r
    }

    private val execScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ---- \u5224\u5b9a ----

    /** \u5224\u5b9a\u5b9e\u9645\u4f1a\u7528\u7684\u670d\u52a1\u5546\u548c\u6a21\u578b;\u6ca1\u914d\u6a21\u578b\u4e3a null\u3002\u53ea\u5728\u4e3b\u52a8\u80fd\u529b\u5f00\u7740\u65f6\u7531\u672c\u9875\u53d6\u3002 */
    fun triageTarget(): TriageTarget? = triageHooks.target()

    /**
     * \u7528\u6237\u5728\u786e\u8ba4\u6846\u91cc\u540c\u610f\u4e86\u628a\u901a\u77e5\u53d1\u7ed9 [target](\u603b\u5f00\u5173\u5f00\u7740\u3001\u4f46\u8fd8\u6ca1\u540c\u610f\u8fc7,\u6216\u670d\u52a1\u5546\u3001\u6a21\u578b\u53d8\u4e86\u4e4b\u540e):\u5bf9\u7740\u5b83\u8bb0,
     * \u5224\u5b9a\u548c\u5f52\u7eb3\u63a5\u7740\u8dd1\u3002
     */
    fun confirmModel(target: TriageTarget) {
        setConsent(TriageConsent.of(target))
        scope.launch { triage.poke(); learn.poke() }
    }

    private fun setConsent(consent: TriageConsent?) {
        prefs.consent = consent
        _consent.value = consent
    }

    /**
     * \u8fd9\u4e2a App \u7684\u901a\u77e5\u8bfb\u4e0d\u8bfb\u3001\u8bfb\u7684\u8bdd\u662f\u54ea\u4e00\u6863:[tier] \u4e3a null \u662f\u4e0d\u8bfb(\u4ece\u540d\u5355\u91cc\u53bb\u6389,\u6863\u4f4d\u4e5f\u590d\u4f4d);\u5426\u5219\u52a0\u8fdb\u540d\u5355\u5e76\u8bbe\u6210\u8fd9\u4e00\u6863\u3002
     * \u4e0d\u8bfb\u3001\u6216\u8c03\u6210\u300c\u4f4e\u300d\u65f6,\u5b83\u5df2\u6536\u7684\u4e8b\u4ef6\u3001\u5b58\u7740\u7684\u539f\u6587\u3001\u5404\u7ea7\u5f52\u7eb3\u91cc\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50\u4e00\u5e76\u53bb\u6389——\u603b\u5f00\u5173\u5173\u7740\u65f6\u4e5f\u7167\u505a\u3002
     *
     * \u8fd4\u56de\u540d\u5355\u5b58\u4e0b\u6765\u6ca1\u6709\u3002\u6ca1\u5b58\u4e0b\u6765(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b)\u65f6:\u8981\u52a0\u8fdb\u540d\u5355\u7684\u4e0d\u52a0,\u6863\u4f4d\u3001\u5b58\u7740\u7684\u4e1c\u897f\u90fd\u4e0d\u52a8;
     * \u300c\u4e0d\u8bfb\u300d\u7167\u6837\u751f\u6548\u3001\u8be5\u5220\u7684\u7167\u5220(\u8fd9\u662f\u7528\u6237\u8981\u7684,\u4e0d\u770b\u6587\u4ef6\u5199\u6ca1\u5199\u6210),\u5e76\u8bb0\u4e0b\u6765\u91cd\u542f\u540e\u8865\u505a\u3002\u9875\u9762\u636e\u6b64\u63d0\u793a\u518d\u8bd5\u4e00\u6b21\u3002
     */
    fun setAppReading(packageName: String, tier: SourceTier?): Boolean {
        val saved = AllowEdits.set(allowed, prefs, packageName, tier != null)
        if (!saved && tier != null) return false
        storeTier(packageName, tier ?: SourceTier.Mid)
        scope.launch { if (tier == null || tier == SourceTier.Low) learn.forgetApps(setOf(packageName)) else learn.poke() }
        return saved
    }

    /** \u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5f00\u5173;\u5173\u6389\u65f6 [deleteExisting] \u4e3a true \u5c31\u5220\u6389\u5df2\u5b58\u7684\u654f\u611f\u8bdd\u9898(\u5426\u5219\u4fdd\u7559,\u4f46\u4e0d\u518d\u589e\u52a0)\u3002 */
    fun setLearnSensitive(on: Boolean, deleteExisting: Boolean = false) {
        prefs.learnSensitive = on
        _learnSensitive.value = on
        scope.launch { if (!on && deleteExisting) learn.deleteSensitive() }
    }

    /**
     * \u8fd9\u6b21\u4efb\u52a1\u8981\u5e26\u7684\u300c\u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u300d\u90a3\u4e00\u6bb5(\u5f53\u65e5\u5f52\u7eb3\u3001\u5bf9\u7528\u6237\u7684\u8ba4\u8bc6\u91cc\u591f\u683c\u7684);\u4e3b\u52a8\u80fd\u529b\u6216\u5f52\u7eb3\u5173\u7740\u3001\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u3001
     * \u4ec0\u4e48\u90fd\u4e0d\u591f\u683c\u65f6\u4e3a null\u3002\u8bfb\u7684\u662f\u6512\u4e0b\u7684\u4e1c\u897f,\u4e0d\u8c03\u6a21\u578b;\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8bfb\u3002
     */
    suspend fun observedForTasks(): String? {
        if (!FeatureFlags.get(app).proactive()) return null
        // \u4efb\u52a1\u5f00\u5de5\u4e0d\u80fd\u88ab\u4e3b\u52a8\u80fd\u529b\u90a3\u6761\u4e32\u884c\u534f\u7a0b\u62d6\u4f4f:\u5b83\u5fd9\u7740\u7684\u8bdd(\u8bfb\u5199\u6587\u4ef6)\u7b49\u4e00\u5c0f\u4f1a\u513f,\u7b49\u4e0d\u5230\u8fd9\u6b21\u5c31\u4e0d\u5e26
        return kotlinx.coroutines.withTimeoutOrNull(OBSERVED_WAIT_MS) { scope.async { learn.observed(_learnLevel.value, ::learnTier) }.await() }
    }

    /**
     * \u4efb\u52a1\u8bfb\u8fd9\u4e24\u5929\u901a\u77e5\u7528\u7684\u6765\u6e90(notices_read \u5de5\u5177)\u3002\u4e3b\u52a8\u80fd\u529b\u3001\u5f52\u7eb3\u3001\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u6709\u4e00\u6837\u6ca1\u5f00,\u6216\u6fc0\u8fdb\u7a0b\u5ea6\u662f\u6700\u4fdd\u5b88\u7684\u4e00\u6863:null,
     * \u5de5\u5177\u5c31\u4e0d\u51fa\u73b0\u3002\u8bfb\u7684\u65f6\u5019\u518d\u6309\u90a3\u4e00\u523b\u7684\u5f00\u5173\u548c\u6863\u4f4d\u8fc7\u6ee4\u4e00\u904d(\u4efb\u52a1\u8dd1\u7740\u7684\u65f6\u5019\u7528\u6237\u53ef\u80fd\u6539\u4e86\u8bbe\u7f6e)\u3002
     */
    fun noticeSource(): NoticeSource? {
        if (!tasksMayReadNotices(_enabled.value && FeatureFlags.get(app).proactive(), _learnDigest.value, _learnLevel.value)) return null
        return object : NoticeSource {
            override val zone: java.time.ZoneId get() = java.time.ZoneId.systemDefault()
            override fun appLabel(packageName: String) = com.orbit.assistant.task.ConfirmationNotifier.appLabel(app, packageName)
            // \u7b49\u592a\u4e45\u3001\u5b58\u7740\u7684\u90a3\u4efd\u8bfb\u4e0d\u51fa\u3001\u4efb\u52a1\u8dd1\u7740\u7684\u65f6\u5019\u88ab\u5173\u6389:null,\u5de5\u5177\u62a5\u8bfb\u4e0d\u51fa\u6765(\u4e0d\u662f\u300c\u4ec0\u4e48\u90fd\u6ca1\u6536\u5230\u300d)
            override suspend fun read(fromMs: Long, toMs: Long): NoticeView? =
                kotlinx.coroutines.withTimeoutOrNull(NOTICES_WAIT_MS) {
                    scope.async { learn.notices(fromMs, toMs, _learnLevel.value, ::learnTier) }.await()
                }
            override suspend fun digests(level: com.orbit.assistant.core.proactive.DigestLevel): com.orbit.assistant.core.proactive.DigestsView? =
                kotlinx.coroutines.withTimeoutOrNull(NOTICES_WAIT_MS) {
                    scope.async { learn.digests(level, _learnLevel.value, ::learnTier) }.await()
                }
        }
    }

    /** \u6fc0\u8fdb\u7a0b\u5ea6:\u53ea\u662f\u6362\u4e00\u7ec4\u95e8\u69db,\u5df2\u7ecf\u6512\u4e0b\u7684\u4e1c\u897f\u4e0d\u52a8\u3002 */
    fun setLearnLevel(level: LearnLevel) {
        prefs.learnLevel = level.wire
        _learnLevel.value = level
    }

    /** \u8fd9\u4e2a App \u7684\u6765\u6e90\u6863\u4f4d:\u300c\u4e0d\u4ece\u5b83\u5f52\u7eb3\u300d\u91cc\u7684\u662f\u4f4e,\u8c03\u9ad8\u8fc7\u7684\u662f\u9ad8,\u5176\u4f59\u662f\u4e2d\u3002 */
    fun learnTier(packageName: String): SourceTier = when (packageName) {
        in _learnOptOut.value -> SourceTier.Low
        in _learnHigh.value -> SourceTier.High
        else -> SourceTier.Mid
    }

    /** \u6539\u4e00\u4e2a App \u7684\u6765\u6e90\u6863\u4f4d\u3002\u8c03\u6210\u4f4e\u662f\u300c\u4e0d\u4ece\u5b83\u5f52\u7eb3\u300d:\u5b83\u5df2\u6536\u7684\u4e8b\u4ef6\u3001\u539f\u6587\u3001\u53e5\u5b50\u4e00\u5e76\u53bb\u6389(\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u505a)\u3002 */
    fun setLearnTier(packageName: String, tier: SourceTier) {
        storeTier(packageName, tier)
        scope.launch { if (tier == SourceTier.Low) learn.forgetApps(setOf(packageName)) else learn.poke() }
    }

    /** \u8bb0\u4e0b\u6863\u4f4d(\u72b6\u6001\u6d41\u5148\u6539,\u4e32\u884c\u534f\u7a0b\u4e0a\u7684\u4e8b\u540e\u505a:\u5b83\u4eec\u8bfb\u7684\u662f\u6539\u597d\u7684\u503c)\u3002 */
    private fun storeTier(packageName: String, tier: SourceTier) {
        val high = if (tier == SourceTier.High) _learnHigh.value + packageName else _learnHigh.value - packageName
        prefs.learnHigh = high
        _learnHigh.value = high
        val low = if (tier == SourceTier.Low) _learnOptOut.value + packageName else _learnOptOut.value - packageName
        prefs.learnOptOut = low
        _learnOptOut.value = low
    }

    /** \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f00\u5173;\u5173\u6389\u65f6\u5b58\u7740\u7684\u901a\u77e5\u539f\u6587\u4e00\u5e76\u5220\u6389(\u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684\u53e5\u5b50\u548c\u5404\u7ea7\u5f52\u7eb3\u7559\u7740);\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u505a\u3002 */
    fun setLearnDigest(on: Boolean) {
        prefs.learnDigest = on
        _learnDigest.value = on
        scope.launch { learn.poke() }
    }

    /** \u5f52\u7eb3\u9875\u4e0a\u7684\u64cd\u4f5c(\u8bfb\u8bdd\u9898\u6c60\u3001\u5220\u8bdd\u9898\u4e4b\u7c7b)\u4e22\u5230\u4e32\u884c\u534f\u7a0b\u4e0a\u505a\u3002 */
    internal fun onLearn(block: LearnRunner.() -> Unit) {
        scope.launch { learn.block() }
    }

    /** \u9875\u9762\u7528:\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3\u662f\u7167\u7740\u54ea\u4e9b\u901a\u77e5\u5199\u7684\u3002\u7b49\u592a\u4e45(\u4e32\u884c\u534f\u7a0b\u6b63\u5fd9\u7740\u8bfb\u5199\u6587\u4ef6)\u7b97\u8bfb\u4e0d\u51fa\u6765\u3002 */
    internal suspend fun learnRaw(note: com.orbit.assistant.core.proactive.DigestNote): RawNotices =
        kotlinx.coroutines.withTimeoutOrNull(NOTICES_WAIT_MS) { scope.async { learn.rawFor(note) }.await() } ?: RawNotices.Unavailable

    fun retryTriage() {
        scope.launch { triage.retryFailed() }
    }

    fun setTriageBudget(limit: Long) {
        flags.setProactiveDailyTokenBudget(limit)
        _triageLimit.value = flags.proactiveDailyTokenBudget()
        scope.launch { triage.budgetChanged(); learn.budgetChanged() }
    }

    /** \u4e3b\u52a8\u80fd\u529b\u4eca\u5929\u5df2\u7528\u7684 Token \u548c\u8bf7\u6c42\u6570\u3002 */
    fun triageUsage(): Pair<Long, Long> = triageHooks.tokensToday() to triageHooks.callsToday()

    fun usageVersion(): StateFlow<Long> = triageHooks.usageVersion()

    /** \u7406\u7531\u7528\u754c\u9762\u7684\u8bed\u8a00\u5199(\u548c\u5e94\u7528\u5206\u7c7b\u540c\u4e00\u4e2a\u8bf4\u6cd5)\u3002 */
    private fun triageLanguage(): String {
        val tag = runCatching { AppLanguage.current(app).tag }.getOrNull()
        val locale = tag?.let(java.util.Locale::forLanguageTag) ?: app.resources.configuration.locales[0]
        return classifierLanguage(locale)
    }

    // ---- \u670d\u52a1\u8f6c\u6765\u7684\u56de\u8c03 ----

    internal fun onConnected(s: NoticeListenerService) = scope.launch {
        service = s
        connected.value = true
        if (watching == null) {
            // \u529f\u80fd\u5173\u7740,\u6216\u5728\u5b8c\u5168\u9000\u51fa\u671f\u95f4\u88ab\u7cfb\u7edf\u62c9\u8d77:\u4e0d\u8bfb,\u8bf7\u7cfb\u7edf\u89e3\u7ed1
            unbind()
            return@launch
        }
        run(policy.connected(readLocked(), System.currentTimeMillis()))
    }

    internal fun onDisconnected(s: NoticeListenerService) = scope.launch {
        if (service === s) {
            service = null
            connected.value = false
        }
    }

    internal fun onPosted(sbn: StatusBarNotification) = scope.launch {
        if (watching == null) return@launch
        if (readLocked()) {
            run(policy.ignoredWhileLocked(sbn.postTime, connected.value))
            return@launch
        }
        ingest(sbn)
    }

    internal fun onSeen(key: String, reason: Int) = scope.launch {
        hintBoard.dismissed(key)
        inbox.remove(key)
        learn.removed(key, reason)
        // \u7528\u6237\u5904\u7406\u6389\u4e86\u8fd9\u4e00\u6761:\u540c\u4e00\u4e2a\u952e\u7684\u4e0b\u4e00\u6761\u4ece\u5934\u6570,\u4e0d\u63a5\u7740\u7b97\u6210\u300c\u540c\u4e00\u6761\u5728\u91cd\u53d1\u300d(\u89c1 [LiveUpdates.ended])
        live.ended(key)
    }

    // ---- \u5185\u90e8 ----

    private fun begin() {
        if (watching != null) return
        val r = object : BroadcastReceiver() {
            // \u5e7f\u64ad\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u6765:\u4e22\u5230\u4e32\u884c\u534f\u7a0b\u4e0a\u8bfb,\u548c\u8f6e\u8be2\u3001[readLocked] \u4e0d\u5e76\u53d1
            override fun onReceive(context: Context, intent: Intent) {
                scope.launch { lock.refresh() }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            app.registerReceiver(r, filter)
        }
        receiver = r
        lock.start()
        var handled = lock.locked.value
        run(policy.start(handled, connected.value))
        watching = scope.launch {
            // \u53ea\u5904\u7406\u548c\u4e0a\u6b21\u4e0d\u540c\u7684\u503c:\u5f00\u59cb\u770b\u5b88\u4e4b\u540e\u3001\u6536\u96c6\u8d77\u6765\u4e4b\u524d\u7684\u53d8\u5316\u4e5f\u4e0d\u4f1a\u6f0f\u6389
            launch { lock.locked.collect { locked ->
                if (locked == handled) return@collect
                handled = locked
                run(if (locked) policy.locked(System.currentTimeMillis(), connected.value) else policy.unlocked(connected.value))
            } }
            // \u53d6\u6d88\u52fe\u9009\u7684 App,\u5b83\u5df2\u6536\u7684\u8bb0\u5f55\u4e00\u5e76\u53bb\u6389
            launch {
                allowed.state.collect { set ->
                    inbox.removePackages { it in set }
                    // \u53d6\u6d88\u52fe\u9009\u7684 App \u6b63\u5728\u53d1\u7684\u90a3\u4e00\u6279\u5224\u5b9a\u4e5f\u53d6\u6d88(\u548c\u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u7981\u7528\u4e00\u6837)
                    triage.dropApps { it in set }
                    learn.poke()
                }
            }
            // \u5728\u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u7981\u7528\u4e86\u7684 App,\u5b83\u5df2\u6536\u7684\u8bb0\u5f55\u3001\u5f85\u5224\u5b9a\u3001\u5f85\u5f52\u7eb3\u7684\u4e00\u5e76\u53bb\u6389,\u5728\u53d1\u7684\u8bf7\u6c42\u53d6\u6d88\u3002
            // \u90a3\u4efd\u8bbe\u7f6e\u8bfb\u4e0d\u51fa\u6765\u65f6\u4ec0\u4e48\u90fd\u4e0d\u5220(\u4e0d\u77e5\u9053\u7981\u7528\u4e86\u54ea\u4e9b),\u53ea\u8ba9\u5224\u5b9a\u548c\u5f52\u7eb3\u91cd\u65b0\u770b\u4e00\u904d:\u5b83\u4eec\u4f1a\u505c\u4e0b\u5728\u53d1\u7684\u8bf7\u6c42\u3001\u505c\u7740\u7b49
            launch { accessChanges.collect { gate -> BlockedApps.accessChanged(gate, inbox, triage, learn) } }
            // \u5224\u5b9a\u53ea\u5728\u770b\u5b88\u671f\u95f4\u8dd1;\u9501\u5c4f\u72b6\u6001\u548c\u770b\u5b88\u7528\u7684\u662f\u540c\u4e00\u4efd
            launch { triage.watch(lock.locked) { readLocked() } }
            launch { learn.watch(lock.locked) { readLocked() } }
        }
    }

    private fun end() {
        reconnecting?.cancel()
        reconnecting = null
        watching?.cancel()
        watching = null
        lock.stop()
        receiver?.let { runCatching { app.unregisterReceiver(it) } }
        receiver = null
    }

    private fun readLocked(): Boolean {
        lock.refresh()
        return lock.locked.value
    }

    private fun run(actions: List<ProactiveLockPolicy.Action>) {
        for (a in actions) when (a) {
            is ProactiveLockPolicy.Action.PersistLockedAt -> prefs.lastLockedAtMs = a.atMs
            ProactiveLockPolicy.Action.Unbind -> unbind()
            ProactiveLockPolicy.Action.Rebind -> {
                runCatching { NotificationListenerService.requestRebind(component) }
                    .onFailure { Log.i(TAG, "rebind refused: ${it.javaClass.simpleName}") }
                reconnectLater()
            }
            ProactiveLockPolicy.Action.CatchUp -> catchUp()
        }
    }

    /**
     * \u8bf7\u8fc7\u91cd\u7ed1\u4e4b\u540e\u8fc7\u4e00\u4f1a\u513f\u518d\u770b:\u8fd8\u662f\u6ca1\u8fde\u4e0a,\u591a\u534a\u662f\u7cfb\u7edf\u81ea\u5df1\u6ca1\u7ed1\u4e0a(\u89c1 [ListenerReconnect]),\u90a3\u4e2a\u8bf7\u6c42\u5bf9\u5b83\u65e0\u6548,
     * \u6362\u6210\u5148\u6309\u7ec4\u4ef6\u540d\u89e3\u7ed1\u3001\u518d\u91cd\u7ed1\u3002\u6bcf\u6b21\u8bf7\u91cd\u7ed1\u53ea\u8865\u8fd9\u4e00\u6b21;\u518d\u4e0d\u884c\u7b49\u4e0b\u4e00\u6b21\u89e3\u9501\u6216\u6253\u5f00 Orbit\u3002
     */
    private fun reconnectLater() {
        reconnecting?.cancel()
        reconnecting = scope.launch {
            delay(ListenerReconnect.WAIT_MS)
            val step = ListenerReconnect.next(watching != null, readLocked(), connected.value, authorized(), Build.VERSION.SDK_INT)
            // \u7b2c\u4e8c\u4e2a\u6761\u4ef6\u548c [ListenerReconnect.next] \u91cc\u7684\u662f\u540c\u4e00\u4e2a,\u8fd9\u91cc\u518d\u5199\u4e00\u904d\u53ea\u4e3a\u8ba9\u7f16\u8bd1\u671f\u7684\u7248\u672c\u68c0\u67e5\u770b\u5f97\u89c1
            if (step != ListenerReconnect.Step.Reregister || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return@launch
            runCatching {
                NotificationListenerService.requestUnbind(component)
                NotificationListenerService.requestRebind(component)
            }.onSuccess { Log.i(TAG, "listener not bound after rebind, asked the system to register it again") }
                .onFailure { Log.i(TAG, "re-register refused: ${it.javaClass.simpleName}") }
        }
    }

    /**
     * \u89e3\u7ed1\u8bf7\u6c42\u53d1\u51fa\u540e\u7cfb\u7edf\u5c31\u4e0d\u518d\u9001\u56de\u8c03\u4e86,\u65ad\u5f00\u7684\u56de\u8c03\u53ef\u80fd\u665a\u5230:\u8bf7\u6c42\u53d1\u51fa\u53bb\u5c31\u5f53\u5df2\u65ad\u5f00,
     * \u514d\u5f97\u8fd9\u6bb5\u65f6\u95f4\u91cc\u89e3\u9501\u88ab\u5f53\u6210\u300c\u8fd8\u8fde\u7740\u300d\u800c\u4e0d\u53bb\u91cd\u7ed1\u3002
     */
    private fun unbind() {
        val s = service ?: return
        if (s.unbindQuietly()) {
            service = null
            connected.value = false
        }
    }

    private fun catchUp() {
        // \u76d1\u542c\u6ca1\u8fde\u7740\u3001\u901a\u77e5\u680f\u8bfb\u4e0d\u51fa\u6765:\u8fd9\u6b21\u6ca1\u8865\u6210,\u8fd8\u6b20\u7740(\u4e0b\u6b21\u89e3\u9501\u3001\u8fde\u4e0a\u3001\u6765\u65b0\u901a\u77e5\u65f6\u518d\u8bd5)
        val s = service ?: return
        val active = s.activeOrNull() ?: return Unit.also { Log.i(TAG, "catch-up read failed, still owed") }
        // \u901a\u77e5\u680f\u8bfb\u51fa\u6765\u4e86:\u5148\u548c\u6536\u4ef6\u7bb1\u5bf9\u4e00\u904d——\u9501\u5c4f\u90a3\u4e00\u9635\u76d1\u542c\u662f\u89e3\u7ed1\u7684,\u88ab\u5904\u7406\u6389\u3001\u64a4\u56de\u3001\u8d85\u65f6\u7684\u901a\u77e5\u6ca1\u6709\u56de\u8c03,
        // \u4e0d\u5bf9\u7684\u8bdd\u5b83\u4eec\u4e00\u76f4\u7559\u5728\u6536\u4ef6\u7bb1\u91cc\u3001\u63d0\u9192\u7684\u6570\u5b57\u4e0a,\u70b9\u5f00\u8fd8\u4f1a\u5199\u6210\u4e00\u6761\u65e9\u5c31\u6ca1\u4e86\u7684\u63d0\u9192\u3002
        // \u62ff\u901a\u77e5\u680f\u91cc\u7684\u5168\u90e8\u952e\u6765\u5bf9(\u4e0d\u53ea\u662f\u6211\u4eec\u8bfb\u7684\u90a3\u4e9b App \u7684);\u8fd9\u6837\u53bb\u6389\u7684\u4e0d\u7b97\u7528\u6237\u300c\u70b9\u5f00\u300d\u6216\u300c\u5212\u6389\u300d,\u4e0d\u8bb0\u7ed9\u5f52\u7eb3
        try {
            val dropped = inbox.retainKeys(active.mapNotNullTo(HashSet()) { it.key })
            if (dropped > 0) Log.i(TAG, "catch-up dropped $dropped records no longer in the shade")
            val records = active.mapNotNull { sbn -> gatedRecord(sbn) }
            // \u9501\u5c4f\u65f6\u95f4\u5f80\u524d\u7559\u51e0\u79d2:\u89e3\u7ed1\u524d\u5df2\u6392\u961f\u3001\u88ab\u7cfb\u7edf\u4e22\u6389\u7684\u56de\u8c03\u4e5f\u8865\u5f97\u4e0a,\u91cd\u590d\u7684\u7531\u53bb\u91cd\u6321\u6389
            CatchUp.select(records, prefs.enabledAtMs, policy.lockedAtMs - CATCH_UP_SLACK_MS).forEach(::admit)
        } finally {
            // \u6b20\u7684\u662f\u300c\u628a\u901a\u77e5\u680f\u8bfb\u4e00\u904d\u300d:\u8bfb\u51fa\u6765\u4e86\u5c31\u7b97\u8fd8\u4e0a\u3002\u54ea\u4e00\u6761\u6536\u7684\u65f6\u5019\u51fa\u4e86\u9519\u4e0d\u8ba9\u5b83\u4e00\u76f4\u6b20\u7740(\u6bcf\u6765\u4e00\u6761\u901a\u77e5\u90fd\u91cd\u8bd5\u3001\u6bcf\u6b21\u90fd\u5361\u5728\u540c\u4e00\u6761\u4e0a)
            policy.caughtUp()
        }
    }

    /** [sbn] \u662f\u6ca1\u9501\u5c4f\u65f6\u5230\u7684(\u8c03\u7528\u65b9\u5df2\u7ecf\u770b\u8fc7\u9501\u5c4f\u72b6\u6001)\u3002 */
    private fun ingest(sbn: StatusBarNotification) {
        try {
            val r = gatedRecord(sbn) ?: return
            // \u5b9e\u65f6\u5230\u7684\u901a\u77e5\u4e5f\u5b88\u4f4f\u300c\u6253\u5f00\u4e4b\u524d\u7684\u4e0d\u6536\u300d(\u7cfb\u7edf\u5076\u5c14\u628a\u65e7\u901a\u77e5\u91cd\u53d1\u4e00\u904d)
            if (r.postedAtMs > prefs.enabledAtMs) admit(r)
        } finally {
            // \u4e0a\u4e00\u6b21\u8865\u6536\u6ca1\u8bfb\u6210\u8fd8\u6b20\u7740:\u8d81\u73b0\u5728\u6709\u901a\u77e5\u6765\u3001\u76d1\u542c\u8fde\u7740,\u518d\u8bd5\u4e00\u6b21(\u5148\u6536\u521a\u5230\u7684\u8fd9\u4e00\u6761;\u91cd\u590d\u7684\u7531\u53bb\u91cd\u6321\u6389)
            if (policy.catchUpOwed) run(policy.retry(locked = false, connected = connected.value))
        }
    }

    /** \u5305\u540d\u8fd9\u4e00\u5173\u5728\u8bfb\u901a\u77e5\u5185\u5bb9\u4e4b\u524d:\u4e0d\u5728\u767d\u540d\u5355\u91cc(\u6216\u662f Orbit \u81ea\u5df1\u3001\u6216\u88ab\u5e94\u7528\u8bbf\u95ee\u7981\u7528)\u7684\u8fde\u5185\u5bb9\u90fd\u4e0d\u8bfb\u3002 */
    private fun gatedRecord(sbn: StatusBarNotification): NoticeRecord? {
        val pkg = sbn.packageName ?: return null
        if (!BlockedApps.readable(pkg, allowed.current(), access())) return null
        return NoticeMapper.read(sbn)?.copy(importance = service?.importanceOf(sbn.key))?.toRecord()
    }

    private fun admit(raw: NoticeRecord) {
        inbox.noteReceived()
        // \u6e05\u6d17\u4e4b\u540e\u6309 App \u7684\u5199\u6cd5\u628a\u4f1a\u8bdd\u3001\u8bf4\u8bdd\u7684\u4eba\u3001\u90a3\u53e5\u8bdd\u62c6\u5f00(QQ\u3001\u5fae\u4fe1;\u89c1 [NoticeShapes]),\u540e\u9762\u90fd\u7528\u62c6\u597d\u7684
        val r = NoticeShapes.apply(NoticeFilter.sanitize(raw))
        if (!BlockedApps.admits(r, allowed.current(), access())) return
        // \u88ab App \u4e00\u904d\u904d\u91cd\u53d1\u7684\u72b6\u6001\u663e\u793a(\u5bfc\u822a\u64ad\u62a5\u4e4b\u7c7b)\u4e0d\u6536;\u521a\u8ba4\u51fa\u6765\u65f6,\u5b83\u524d\u9762\u6536\u8fdb\u6765\u7684\u90a3\u51e0\u6761\u4e5f\u53bb\u6389(\u89c1 [LiveUpdates])
        when (live.observe(r)) {
            LiveUpdates.Verdict.Normal -> {}
            LiveUpdates.Verdict.Live -> return
            LiveUpdates.Verdict.BecameLive -> {
                // \u53ea\u8bb0\u662f\u54ea\u4e2a App\u3001\u51fa\u4e0d\u51fa\u58f0,\u4e0d\u8bb0\u5185\u5bb9
                Log.i(TAG, "status display, not taken: ${r.packageName} silent=${r.silent}")
                hintBoard.withdraw(r.key)
                inbox.remove(r.key)
                learn.dropLive(r.key, r.packageName, r.postedAtMs - LiveUpdates.WINDOW_MS)
                return
            }
        }
        val admitted = dedup.admit(r) ?: return
        prefs.dedup = dedup.encode()
        inbox.add(r)
        // \u5f52\u7eb3\u62ff\u8fd9\u56de\u624d\u89c1\u5230\u7684\u90a3\u51e0\u6761\u6d88\u606f(\u4f1a\u8bdd\u6837\u5f0f\u7684\u901a\u77e5),\u4e0d\u53ea\u662f\u901a\u77e5\u7684\u6b63\u6587
        learn.capture(r, admitted.newMessages)
    }

    /**
     * \u6e05\u5355\u91cc\u76d1\u542c\u7ec4\u4ef6\u9ed8\u8ba4\u662f\u505c\u7528\u7684(\u6ca1\u7528\u8fc7\u8fd9\u4e2a\u529f\u80fd\u7684\u4eba,\u7cfb\u7edf\u300c\u901a\u77e5\u4f7f\u7528\u6743\u300d\u5217\u8868\u91cc\u6ca1\u6709 Orbit);\u7b2c\u4e00\u6b21\u6253\u5f00\u529f\u80fd\u65f6\u542f\u7528,
     * \u4e4b\u540e\u4e0d\u518d\u505c\u7528(\u505c\u7528\u4f1a\u8ba9\u7cfb\u7edf\u6536\u56de\u4f7f\u7528\u6743,\u89c1 [setEnabled])\u3002
     */
    private fun enableComponent() {
        val pm = app.packageManager
        runCatching {
            if (pm.getComponentEnabledSetting(component) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(component, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            }
        }.onFailure { Log.w(TAG, "cannot enable the notification listener", it) }
    }

    // ---- \u503c\u5f97\u63d0\u9192(\u89c1 [NoticeHints]):\u53ea\u5728\u5185\u5b58\u91cc,\u80f6\u56ca\u4e0a\u53ea\u7ed9\u6761\u6570;\u70b9\u5f00\u65f6\u624d\u5199\u6210\u5bf9\u8bdd\u91cc Orbit \u7684\u4e00\u6761\u6d88\u606f(\u89c1 [NoticeTalks]) ----

    private val hintBoard = NoticeHints()
    /** \u5224\u4e3a\u503c\u5f97\u63d0\u9192\u3001\u8fd8\u5728\u6536\u4ef6\u7bb1\u91cc\u7684\u51e0\u6761,\u548c\u8fd8\u6ca1\u770b\u8fc7\u7684\u6761\u6570\u3002 */
    val hints: StateFlow<NoticeHints.State> = hintBoard.state

    private val talks = NoticeTalks(com.orbit.assistant.chat.ConversationStore.shared(app), prefs)

    /**
     * \u7528\u6237\u70b9\u5f00\u4e86\u63d0\u9192(\u60ac\u6d6e\u7a97\u4e0a\u7684\u6570\u5b57,\u6216\u4e3b\u52a8\u80fd\u529b\u9875\u90a3\u4e00\u884c):\u628a\u8fd8\u6ca1\u770b\u7684\u51e0\u6761\u5199\u6210 Orbit \u7684\u4e00\u6761\u6d88\u606f,\u653e\u8fdb\u4eca\u5929\u7684\u63d0\u9192\u5bf9\u8bdd,
     * \u8bbe\u4e3a\u5f53\u524d\u5bf9\u8bdd,\u8fd9\u51e0\u6761\u8bb0\u4e3a\u770b\u8fc7(\u89c1 [NoticeTalks.open])\u3002\u8fd4\u56de\u90a3\u4e2a\u5bf9\u8bdd\u7684 id;\u6ca1\u6709\u53ef\u5f00\u7684\u3001\u5199\u4e0d\u8fdb\u53bb\u4e3a null\u3002\u4e0d\u8c03\u6a21\u578b\u3002
     */
    suspend fun openHintTalk(): String? {
        val now = System.currentTimeMillis()
        return try {
            talks.open(hintBoard, now) { fresh ->
                NoticeTalk.compose(fresh.map { talkItem(it, now) }, talkCopy())?.let {
                    NoticeTalks.Draft(
                        it.text, tr(R.string.notice_talk_title, DateUtils.formatDateTime(app, now, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR)),
                        shown = it.shown,
                    )
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "could not open the notice talk: ${e.javaClass.simpleName}")
            null
        }
    }

    /** App \u540d\u6309\u5305\u540d\u4ece\u7cfb\u7edf\u8bfb(\u4e0d\u7528\u901a\u77e5\u91cc\u7684\u5b57);\u65f6\u95f4\u662f\u5f53\u5929\u7684\u53ea\u5199\u51e0\u70b9\u51e0\u5206\u3002 */
    private fun talkItem(h: com.orbit.assistant.core.proactive.NoticeHint, now: Long) = NoticeTalk.Item(
        app = com.orbit.assistant.task.ConfirmationNotifier.appLabel(app, h.packageName),
        time = DateUtils.formatSameDayTime(h.postedAtMs, now, java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).toString(),
        title = h.title, text = h.text, reason = h.reason,
    )

    private fun talkCopy() = NoticeTalk.Copy(
        intro = { tr(R.string.notice_talk_intro, it) },
        reason = { tr(R.string.notice_hint_reason, it) },
        more = { tr(R.string.notice_talk_more, it) },
        outro = tr(R.string.notice_talk_outro),
    )

    init {
        // \u6536\u4ef6\u7bb1\u3001\u5224\u5b9a\u7ed3\u679c\u3001\u603b\u5f00\u5173\u53d8\u4e86\u624d\u5bf9\u4e00\u904d;\u4e0d\u8ba1\u65f6
        scope.launch {
            combine(inbox.state, triage.state, _enabled) { box, t, on -> Triple(box.records, t.marks, on) }
                .collect { (records, marks, on) -> hintBoard.sync(records, marks, on) }
        }
    }

    companion object {
        /** \u4efb\u52a1\u5f00\u5de5\u65f6\u7b49\u300c\u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u300d\u90a3\u4e00\u6bb5\u6700\u591a\u7b49\u591a\u4e45\u3002 */
        private const val OBSERVED_WAIT_MS = 2_000L
        /** \u4efb\u52a1\u8bfb\u901a\u77e5\u65f6\u6700\u591a\u7b49\u591a\u4e45(\u8bfb\u6587\u4ef6\u3001\u89e3\u5bc6\u5728\u4e3b\u52a8\u80fd\u529b\u90a3\u6761\u534f\u7a0b\u4e0a)\u3002 */
        private const val NOTICES_WAIT_MS = 5_000L

        /** \u4efb\u52a1\u80fd\u4e0d\u80fd\u6709\u8bfb\u901a\u77e5\u7684\u5de5\u5177:\u4e3b\u52a8\u80fd\u529b\u3001\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u90fd\u5f00\u7740,\u6fc0\u8fdb\u7a0b\u5ea6\u4e0d\u662f\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u3002 */
        internal fun tasksMayReadNotices(proactive: Boolean, digest: Boolean, level: LearnLevel): Boolean =
            proactive && digest && level.intoTasks.isNotEmpty()
        private const val TAG = "OrbitProactive"
        private const val CATCH_UP_SLACK_MS = 5_000L

        fun create(
            context: Context, access: () -> AppGate, accessChanges: Flow<AppGate>, triage: TriageHooks,
            shellRunner: () -> ShellCommandRunner,
        ) = ProactiveRuntime(
            context, FeatureFlags.get(context),
            NoticeAllowStore(File(context.applicationContext.filesDir, "proactive-allow.json")), access, accessChanges, shellRunner, triage,
        )
    }
}
