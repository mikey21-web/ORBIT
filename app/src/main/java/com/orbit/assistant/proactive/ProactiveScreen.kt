package com.orbit.assistant.proactive

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.a11y.launchableApps
import com.orbit.assistant.core.proactive.GrantResult
import com.orbit.assistant.core.proactive.LearnLevel
import com.orbit.assistant.core.proactive.NoticeFilter
import com.orbit.assistant.core.proactive.SourceTier
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.TriageDecision
import com.orbit.assistant.core.proactive.TriageGate
import com.orbit.assistant.core.proactive.TriageMark
import com.orbit.assistant.core.proactive.TriageNote
import com.orbit.assistant.core.proactive.TriageTarget
import com.orbit.assistant.core.proactive.TriageVerdict
import com.orbit.assistant.core.model.usage.ProactiveBudget
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.settings.ui.TokenBudgetDialog
import com.orbit.assistant.settings.ui.tokenBudgetNumber
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.DetailNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.core.proactive.ObservedContact
import com.orbit.assistant.core.proactive.NoticeInbox
import com.orbit.assistant.ui.components.SearchField
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * \u8bbe\u7f6e › \u4e3b\u52a8\u80fd\u529b\u3002\u53ea\u653e\u8981\u7528\u6237\u505a\u51b3\u5b9a\u7684:
 * \u72b6\u6001\u5361(\u603b\u5f00\u5173\u3001\u4e00\u53e5\u73b0\u5728\u7684\u72b6\u6001\u3001\u8981\u5904\u7406\u65f6\u7ed9\u4e00\u4e2a\u6309\u94ae)→\u300cOrbit \u77e5\u9053\u4e86\u4ec0\u4e48\u300d\u7684\u5165\u53e3
 * → \u8bbe\u7f6e(\u6fc0\u8fdb\u7a0b\u5ea6\u3001\u654f\u611f\u7c7b\u63a8\u65ad\u3001\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u3001\u6bcf\u65e5\u4e0a\u9650)→ \u8bfb\u54ea\u4e9b App(\u6bcf\u4e2a App \u4e0d\u8bfb / \u4f4e / \u4e2d / \u9ad8;\u5217\u8868\u53ef\u80fd\u5f88\u957f,\u653e\u5728\u8bbe\u7f6e\u540e\u9762)
 * → \u8bca\u65ad(\u9ed8\u8ba4\u6298\u8d77:\u76d1\u542c\u72b6\u6001\u3001\u8ba1\u6570\u3001\u5931\u8d25\u91cd\u8bd5\u3001\u6700\u8fd1\u7684\u901a\u77e5)→ \u9875\u5c3e\u8bf4\u660e
 * (\u53d1\u4ec0\u4e48\u3001\u5b58\u4ec0\u4e48\u3001\u7559\u591a\u4e45)\u3002\u5f52\u7eb3\u51fa\u7684\u5185\u5bb9\u548c\u5b83\u4eec\u7684\u5220\u9664\u5728\u4e0b\u4e00\u9875([ProactiveLearnScreen])\u3002
 * \u901a\u77e5\u5185\u5bb9\u548c\u6a21\u578b\u5199\u7684\u5224\u5b9a\u7406\u7531\u90fd\u6765\u81ea\u522b\u5904,\u4e00\u5f8b\u5f53\u666e\u901a\u6587\u5b57\u663e\u793a:\u4e0d\u8bc6\u522b\u94fe\u63a5,\u4e0d\u6e32\u67d3\u683c\u5f0f\u3002
 */
@Composable
fun ProactiveScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbitApp
    val runtime = app.proactive
    val enabled by runtime.enabled.collectAsState()
    val connected by runtime.isConnected.collectAsState()
    val allowed by runtime.allowed.state.collectAsState()
    val inbox by runtime.inbox.state.collectAsState()
    val consent by runtime.consent.collectAsState()
    val triage by runtime.triageState.collectAsState()
    val learnState by runtime.learnState.collectAsState()
    val level by runtime.learnLevel.collectAsState()
    val sensitiveOn by runtime.learnSensitive.collectAsState()
    val digestOn by runtime.learnDigest.collectAsState()
    val optOut by runtime.learnOptOut.collectAsState()
    val high by runtime.learnHigh.collectAsState()
    val topics by runtime.learnTopics.collectAsState()
    val contactsView by runtime.learnContactsView.collectAsState()
    val limit by runtime.triageLimit.collectAsState()
    val accessKnown by runtime.accessKnown.collectAsState(runtime.accessKnownNow())
    // \u5224\u5b9a\u548c\u5f52\u7eb3\u5b9e\u9645\u4f1a\u7528\u7684\u670d\u52a1\u5546\u548c\u6a21\u578b:\u529f\u80fd\u5f00\u7740\u65f6\u624d\u53bb\u53d6(\u5173\u7740\u4e0d\u78b0\u6a21\u578b\u914d\u7f6e;\u6253\u5f00\u5f00\u5173\u90a3\u4e00\u4e0b\u53e6\u53d6);\u56de\u5230\u672c\u9875\u65f6\u91cd\u8bfb
    var target by remember { mutableStateOf<TriageTarget?>(null) }
    var targetRead by remember { mutableStateOf(0) }
    LaunchedEffect(enabled, consent, targetRead) { target = if (enabled) runtime.triageTarget() else null }
    // \u786e\u8ba4\u6846\u91cc\u7ed9\u7528\u6237\u770b\u7684\u90a3\u4e00\u5bb6\u90a3\u4e2a\u6a21\u578b;[confirmEnables] \u4e3a true \u662f\u4ece\u5173\u7740\u6253\u5f00(\u540c\u610f\u4e86\u624d\u5f00),\u5426\u5219\u662f\u5f00\u7740\u65f6(\u91cd\u65b0)\u786e\u8ba4
    var confirmModel by remember { mutableStateOf<TriageTarget?>(null) }
    var confirmEnables by remember { mutableStateOf(false) }
    // \u6253\u5f00\u603b\u5f00\u5173:\u914d\u4e86\u6a21\u578b\u5c31\u5148\u5f39\u786e\u8ba4\u6846(\u540c\u610f\u4e86\u624d\u5f00);\u6ca1\u914d\u6a21\u578b\u5148\u5f00\u7740\u6536,\u4e0d\u53d1\u4efb\u4f55\u4e1c\u897f\u3002\u5173\u6389\u76f4\u63a5\u5173
    val toggle: (Boolean) -> Unit = { on ->
        if (!on) runtime.setEnabled(false)
        else {
            val t = runtime.triageTarget()
            if (t == null) runtime.setEnabled(true) else { confirmEnables = true; confirmModel = t }
        }
    }
    var editingBudget by remember { mutableStateOf(false) }
    var customBudget by remember { mutableStateOf("") }
    var authorized by remember { mutableStateOf(runtime.authorized()) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var addingApps by rememberSaveable { mutableStateOf(false) }
    var pickApp by remember { mutableStateOf<String?>(null) }
    // \u6539\u300c\u8bfb\u4e0d\u8bfb\u3001\u54ea\u4e00\u6863\u300d\u6ca1\u5b58\u4e0b\u6765(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b):\u63d0\u793a\u518d\u9009\u4e00\u6b21\u3002\u53ea\u8981\u540d\u5355\u8fd8\u6709\u6ca1\u5199\u6210\u7684\u300c\u4e0d\u8bfb\u300d\u5c31\u4e00\u76f4\u63d0\u793a
    // (\u4e0a\u6b21\u8fd0\u884c\u7559\u4e0b\u7684\u4e5f\u7b97),\u4e0d\u53ea\u770b\u6700\u8fd1\u90a3\u4e00\u6b21——\u4e2d\u95f4\u6539\u522b\u7684 App \u7684\u6863\u4f4d\u662f\u6210\u7684,\u4e0d\u80fd\u628a\u63d0\u793a\u5e26\u8d70
    var unsaved by remember { mutableStateOf(runtime.allowed.dirty) }
    var pickLevel by remember { mutableStateOf(false) }
    var confirmDigestOn by remember { mutableStateOf(false) }
    var confirmSensitiveOn by remember { mutableStateOf(false) }
    var confirmSensitiveOff by remember { mutableStateOf(false) }
    var diagOpen by rememberSaveable { mutableStateOf(false) }
    // \u300c\u7531 Orbit \u52a9\u624b\u6388\u6743\u300d:\u8981\u7528\u52a9\u624b\u6216\u5df2\u914d\u5bf9\u7684\u8fde\u63a5(\u548c\u6062\u590d\u5f00\u5173\u770b\u7684\u662f\u540c\u4e00\u4e2a\u6761\u4ef6);\u8dd1\u7684\u8fc7\u7a0b\u4e2d\u6309\u94ae\u4e0d\u80fd\u518d\u70b9
    val phone = remember { PhoneServices.of(context) }
    val shellStatus by phone.shellControl.status.collectAsState()
    val helperShell by phone.hub.shell.collectAsState()
    val helperUsable = helperShell != null || shellStatus != BuiltinShellStatus.NotPaired
    var confirmGrant by remember { mutableStateOf(false) }
    var granting by remember { mutableStateOf(false) }
    var grantMessage by remember { mutableStateOf<Int?>(null) }
    val uiScope = rememberCoroutineScope()
    // \u8d85\u65f6\u540e\u547d\u4ee4\u4ecd\u53ef\u80fd\u751f\u6548:\u76d1\u542c\u8fde\u4e0a\u65f6\u4e5f\u91cd\u8bfb\u6388\u6743
    LaunchedEffect(connected) { authorized = runtime.authorized() }
    // \u4ece\u7cfb\u7edf\u8bbe\u7f6e\u56de\u6765\u65f6\u91cd\u8bfb\u6388\u6743;\u8bdd\u9898\u548c\u8054\u7cfb\u4eba\u7684\u4e2a\u6570\u8981\u8bfb\u51fa\u6c60\u5b50\u624d\u6709(\u987a\u5e26\u6574\u7406\u4e00\u904d)
    LifecycleResumeEffect(Unit) {
        authorized = runtime.authorized()
        targetRead++
        runtime.onLearn { open() }
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        // Orbit \u81ea\u5df1\u7684\u5404\u4e2a\u5b89\u88c5\u5305(\u6b63\u5f0f\u7248\u3001.dev \u7b49)\u4e0d\u7ed9\u9009
        apps = withContext(Dispatchers.IO) {
            runCatching { launchableApps(app.packageManager, app.packageName) }.getOrDefault(emptyList())
                .filterNot { NoticeFilter.isSelf(it.first) }
        }
    }
    val labels = apps.toMap()
    fun label(pkg: String) = labels[pkg] ?: pkg
    fun tierOf(pkg: String): SourceTier = when (pkg) { in optOut -> SourceTier.Low; in high -> SourceTier.High; else -> SourceTier.Mid }
    // \u6a21\u578b\u914d\u7f6e\u548c\u7528\u91cf\u8d26\u672c\u53ea\u5728\u4e3b\u52a8\u80fd\u529b\u5f00\u7740\u65f6\u624d\u78b0
    var usageTick by remember { mutableStateOf(0) }
    if (enabled) {
        val version by remember { runtime.usageVersion() }.collectAsState()
        LaunchedEffect(version) { usageTick++ }
    }
    val (tokens, calls) = remember(enabled, usageTick, triage, learnState) { if (enabled) runtime.triageUsage() else 0L to 0L }
    val budgetOut = enabled && ProactiveBudget.exhausted(tokens, calls, limit) != null
    val timeFormat = remember { android.text.format.DateFormat.getTimeFormat(context) }
    val dateFormat = remember { android.text.format.DateFormat.getMediumDateFormat(context) }
    // \u300cOrbit \u77e5\u9053\u4e86\u4ec0\u4e48\u300d\u662f\u672c\u9875\u4e0b\u9762\u7684\u4e00\u9875;\u653e\u5728\u6240\u6709 remember \u4e4b\u540e,\u56de\u6765\u65f6\u672c\u9875\u7684\u72b6\u6001\u8fd8\u5728
    var knownOpen by rememberSaveable { mutableStateOf(false) }
    if (knownOpen) return ProactiveLearnScreen(onBack = { knownOpen = false })
    val gate = TriageGate.of(true, consent, target)

    PageScaffold(stringResource(R.string.proactive_title), onBack) {
        // ---- \u72b6\u6001\u5361:\u5f00\u5173,\u548c\u4e00\u53e5\u73b0\u5728\u7684\u72b6\u6001;\u8981\u7528\u6237\u5904\u7406\u65f6\u7ed9\u4e00\u4e2a\u6309\u94ae ----
        GroupCard {
            ListRow(null, stringResource(R.string.proactive_switch), first = true, onClick = { toggle(!enabled) }) {
                OrbitSwitch(enabled, toggle, Modifier.testTag("proactive-switch"))
            }
            if (enabled) when {
                // \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bfb\u4e0d\u51fa\u6765:\u6574\u4e2a\u505c\u7740,\u522b\u7684\u72b6\u6001\u8fd9\u65f6\u90fd\u4e0d\u4f5c\u6570
                !accessKnown -> ListRow(null, stringResource(R.string.proactive_status_access))
                !authorized -> {
                    ListRow(null, stringResource(R.string.proactive_listener, stringResource(R.string.proactive_state_unauthorized))) {
                        TextButton({
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }) { Text(stringResource(R.string.proactive_open_access)) }
                    }
                    // \u7b2c\u4e8c\u6761\u8def:\u4e0d\u53bb\u7cfb\u7edf\u9875,\u7531\u624b\u673a\u52a9\u624b\u4ee5 shell \u8eab\u4efd\u6253\u5f00;\u5148\u786e\u8ba4,\u8dd1\u7684\u65f6\u5019\u8f6c\u5708\u3001\u4e0d\u80fd\u518d\u70b9
                    ListRow(
                        null, stringResource(R.string.proactive_helper_grant),
                        (grantMessage ?: R.string.proactive_helper_unavailable.takeIf { !helperUsable })?.let { stringResource(it) },
                        onClick = if (helperUsable && !granting) ({ confirmGrant = true }) else null,
                    ) {
                        if (granting) CircularProgressIndicator(Modifier.size(20.dp).testTag("proactive-helper-grant-busy"), strokeWidth = 2.dp)
                    }
                }
                gate == TriageGate.NoModel -> ListRow(null, stringResource(R.string.proactive_triage_no_model))
                gate == TriageGate.NeedsConsent -> {
                    // \u8fd8\u6ca1\u540c\u610f\u8fc7(\u6ca1\u914d\u6a21\u578b\u65f6\u6253\u5f00\u7684),\u6216\u8005\u540c\u610f\u8fc7\u4f46\u670d\u52a1\u5546\u3001\u6a21\u578b\u53d8\u4e86
                    val ask = { target?.let { confirmEnables = false; confirmModel = it } }
                    ListRow(
                        null, stringResource(if (consent == null) R.string.proactive_status_consent else R.string.proactive_triage_reconfirm),
                        onClick = { ask() },
                    ) {
                        TextButton({ ask() }, Modifier.testTag("proactive-reconfirm")) { Text(stringResource(R.string.proactive_triage_reconfirm_action)) }
                    }
                }
                budgetOut -> ListRow(null, stringResource(R.string.proactive_learn_state_budget))
                // \u8fde\u4e0d\u4e0a\u5224\u5b9a\u7528\u7684\u6a21\u578b\u3001\u6b63\u505c\u7740:\u4e0d\u5199\u300c\u6b63\u5728\u5de5\u4f5c\u300d
                triage.status == TriageStatus.Unreachable -> ListRow(null, stringResource(R.string.proactive_triage_state_unreachable))
                !connected -> ListRow(null, stringResource(R.string.proactive_listener, stringResource(R.string.proactive_state_unbound)))
                else -> ListRow(null, stringResource(R.string.proactive_status_working, inbox.received))
            }
        }
        // \u503c\u5f97\u63d0\u9192\u7684\u5165\u53e3(\u80f6\u56ca\u663e\u793a\u4e0d\u4e86\u65f6\u4ece\u8fd9\u91cc\u8fdb)\u548c\u4e24\u4e2a\u53cd\u9988\u6570
        if (enabled) NoticeHintEntry(runtime.hints.collectAsState().value)

        // ---- \u5f52\u7eb3\u51fa\u7684\u5185\u5bb9\u5728\u4e0b\u4e00\u9875 ----
        GroupCard {
            ListRow(
                null, stringResource(R.string.proactive_learn_title),
                stringResource(R.string.proactive_known_sub, topics.size, contactsView.contacts.size),
                first = true, onClick = { knownOpen = true },
            ) { RowChevron() }
        }

        // ---- \u8bbe\u7f6e ----
        GroupLabel(stringResource(R.string.settings_title))
        GroupCard {
            // \u6fc0\u8fdb\u7a0b\u5ea6:\u4e00\u6b21\u8c03\u4e00\u7ec4\u95e8\u69db(\u8bdd\u9898\u51e0\u5929\u7b97\u6570\u3001\u6bcf\u5929\u63d0\u9192\u591a\u5c11\u3001\u5f52\u7eb3\u51fa\u7684\u4e1c\u897f\u5e26\u4e0d\u5e26\u8fdb\u4efb\u52a1)
            ListRow(null, stringResource(R.string.proactive_learn_level), note = stringResource(levelDesc(level)), first = true, onClick = { pickLevel = true }) {
                RowValue(stringResource(levelName(level)))
            }
            // \u654f\u611f\u7c7b\u63a8\u65ad:\u9ed8\u8ba4\u5173;\u6253\u5f00\u5148\u786e\u8ba4,\u5173\u6389\u65f6\u95ee\u5df2\u5b58\u7684\u654f\u611f\u8bdd\u9898\u5220\u4e0d\u5220
            val toggleSensitive: (Boolean) -> Unit = { on -> if (on) confirmSensitiveOn = true else confirmSensitiveOff = true }
            ListRow(
                null, stringResource(R.string.proactive_learn_sensitive), note = stringResource(R.string.proactive_learn_sensitive_sub),
                onClick = { toggleSensitive(!sensitiveOn) },
            ) {
                OrbitSwitch(sensitiveOn, toggleSensitive, Modifier.testTag("proactive-learn-sensitive"))
            }
            // \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3:\u8981\u628a\u901a\u77e5\u539f\u6587\u5b58\u5728\u672c\u673a,\u6240\u4ee5\u6253\u5f00\u524d\u5355\u72ec\u8bf4\u660e\u3001\u5355\u72ec\u786e\u8ba4;\u5173\u6389\u5c31\u628a\u5b58\u7740\u7684\u539f\u6587\u5220\u6389
            val toggleDigest: (Boolean) -> Unit = { on -> if (on) confirmDigestOn = true else runtime.setLearnDigest(false) }
            ListRow(
                null, stringResource(R.string.proactive_learn_digest_switch),
                if (digestOn) stringResource(R.string.proactive_learn_digest_on, learnState.journal) else stringResource(R.string.proactive_learn_digest_sub),
                onClick = { toggleDigest(!digestOn) },
            ) {
                OrbitSwitch(digestOn, toggleDigest, Modifier.testTag("proactive-learn-digest"))
            }
            ListRow(
                null,
                stringResource(
                    R.string.proactive_triage_budget, tokenBudgetNumber(tokens), tokenBudgetNumber(limit),
                    calls.toInt(), ProactiveBudget.callLimit(limit).toInt(),
                ),
                onClick = {
                    customBudget = ""
                    editingBudget = true
                },
            )
        }
        // \u4e0d\u662f\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u65f6,\u628a\u300c\u5e26\u8fdb\u4efb\u52a1\u662f\u4ec0\u4e48\u610f\u601d\u3001\u53d1\u7ed9\u8c01\u300d\u90a3\u53e5\u5e38\u9a7b\u5728\u8fd9\u91cc(\u5f39\u7a97\u91cc\u4e5f\u6709)
        if (level != LearnLevel.Conservative) DetailNote(
            stringResource(R.string.proactive_learn_level_summary),
            stringResource(R.string.proactive_learn_level_note),
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        )

        // ---- \u8bfb\u54ea\u4e9b App:\u9009\u4e86\u7684\u5217\u5728\u8fd9\u91cc,\u6bcf\u4e2a\u662f\u4f4e / \u4e2d / \u9ad8;\u300c\u9009\u62e9\u66f4\u591a\u300d\u5c55\u5f00\u5168\u90e8 App ----
        GroupLabel(stringResource(R.string.proactive_apps, allowed.size))
        // \u540d\u5355\u8bfb\u4e0d\u51fa\u6765\u65f6\u6309\u7a7a\u7684\u8bfb:\u8bf4\u6e05\u695a,\u514d\u5f97\u7528\u6237\u4ee5\u4e3a\u81ea\u5df1\u4e00\u4e2a\u90fd\u6ca1\u9009\u8fc7
        if (!runtime.allowed.readable) FooterNote(stringResource(R.string.proactive_apps_unreadable))
        if (unsaved) FooterNote(stringResource(R.string.proactive_apps_unsaved))
        GroupCard {
            val chosen = allowed.filterNot(NoticeFilter::isSelf).sortedBy { label(it).lowercase() }
            chosen.forEachIndexed { i, pkg ->
                ListRow(null, label(pkg), pkg.takeIf { it != label(pkg) }, first = i == 0, onClick = { pickApp = pkg }) {
                    RowValue(stringResource(tierName(tierOf(pkg))))
                }
            }
            ListRow(null, stringResource(R.string.proactive_apps_more), first = chosen.isEmpty(), onClick = { addingApps = !addingApps }) { RowChevron() }
        }
        if (addingApps) {
            SearchField(search, { search = it }, stringResource(R.string.appaccess_search), Modifier.testTag("proactive-search"))
            GroupCard(Modifier.padding(top = 8.dp)) {
                apps.filter { (pkg, name) -> pkg !in allowed && (pkg.contains(search, true) || name.contains(search, true)) }
                    .forEachIndexed { i, (pkg, name) -> ListRow(null, name, pkg, first = i == 0, onClick = { pickApp = pkg }) }
            }
        }
        FooterNote(stringResource(R.string.proactive_apps_sub))

        // ---- \u8bca\u65ad:\u6392\u67e5\u7528\u7684,\u9ed8\u8ba4\u6298\u8d77 ----
        GroupCard {
            ListRow(null, stringResource(R.string.proactive_diag), first = true, onClick = { diagOpen = !diagOpen }) { RowChevron() }
        }
        if (diagOpen) Diagnostics(
            runtime, enabled, connected, authorized, gate, inbox, triage, learnState, budgetOut, allowed, contactsView.contacts,
            ::label, timeFormat, dateFormat,
        )

        // ---- \u9875\u5c3e:\u53d1\u4ec0\u4e48\u3001\u5b58\u4ec0\u4e48\u3001\u7559\u591a\u4e45;\u5173\u6389\u5f00\u5173\u4f1a\u600e\u6837 ----
        FooterNote(stringResource(R.string.proactive_footer_send))
        FooterNote(stringResource(R.string.proactive_footer_store))
        FooterNote(stringResource(if (digestOn) R.string.proactive_footer_digest else R.string.proactive_footer_no_text))
        FooterNote(stringResource(R.string.proactive_off_note))
    }

    confirmModel?.let { t ->
        OrbitDialog(
            onDismissRequest = { confirmModel = null },
            title = { Text(stringResource(R.string.proactive_triage_consent_title)) },
            text = { Text(consentText(t, digestOn, level)) },
            confirmButton = {
                // \u8bb0\u4e0b\u7684\u662f\u6846\u91cc\u7ed9\u7528\u6237\u770b\u8fc7\u7684\u8fd9\u4e00\u5bb6\u8fd9\u4e2a\u6a21\u578b
                TextButton({
                    if (confirmEnables) runtime.setEnabled(true, t) else runtime.confirmModel(t)
                    confirmModel = null
                }, Modifier.testTag("proactive-consent")) { Text(stringResource(R.string.proactive_triage_reconfirm_action)) }
            },
            dismissButton = { TextButton({ confirmModel = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (editingBudget) TokenBudgetDialog(
        title = stringResource(R.string.proactive_triage_budget_title),
        description = stringResource(
            R.string.proactive_triage_budget_sub,
            ProactiveBudget.callLimit(limit).toInt(), ProactiveBudget.TRIAGE_SHARE_PERCENT.toInt(),
        ),
        current = limit,
        custom = customBudget,
        onCustom = { customBudget = it.filter(Char::isDigit).take(9) },
        onPick = { picked ->
            picked?.let(runtime::setTriageBudget)
            editingBudget = false
        },
        onDismiss = { editingBudget = false },
        presets = BUDGET_PRESETS,
        unlimited = false,
    )
    if (confirmGrant) {
        OrbitDialog(
            onDismissRequest = { confirmGrant = false },
            title = { Text(stringResource(R.string.proactive_helper_grant)) },
            text = { Text(stringResource(R.string.proactive_helper_grant_body)) },
            confirmButton = {
                TextButton({
                    confirmGrant = false
                    granting = true
                    grantMessage = null
                    uiScope.launch {
                        val r = runtime.grantViaHelper()
                        authorized = runtime.authorized()
                        grantMessage = when (r) {
                            GrantResult.Granted -> null
                            GrantResult.HelperUnavailable -> R.string.proactive_helper_unavailable
                            is GrantResult.Refused, GrantResult.TimedOut -> R.string.proactive_helper_failed
                        }
                        granting = false
                    }
                }) { Text(stringResource(R.string.proactive_helper_grant_confirm)) }
            },
            dismissButton = { TextButton({ confirmGrant = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    // \u4e00\u4e2a App \u8bfb\u4e0d\u8bfb\u3001\u8bfb\u7684\u8bdd\u54ea\u4e00\u6863\u3002\u70b9\u4e00\u9879\u5c31\u8bbe\u597d\u5e76\u5173\u6389,\u6240\u4ee5\u53ea\u6709\u300c\u53d6\u6d88\u300d\u4e00\u4e2a\u6309\u94ae(\u653e\u5728 confirmButton \u4e0a:
    // OrbitDialog \u603b\u4f1a\u753b\u51fa\u90a3\u4e00\u683c)\u3002\u4e0d\u8bfb\u548c\u4f4e\u4f1a\u628a\u5b83\u5b58\u7740\u7684\u539f\u6587\u548c\u53e5\u5b50\u5220\u6389,\u5404\u9879\u4e0b\u9762\u7684\u8bf4\u660e\u91cc\u5199\u7740
    pickApp?.let { pkg ->
        val current = if (pkg in allowed) tierOf(pkg) else null
        OrbitDialog(
            onDismissRequest = { pickApp = null },
            title = { Text(stringResource(R.string.proactive_learn_tier_title, label(pkg))) },
            text = {
                Column {
                    RadioRow(
                        stringResource(R.string.proactive_app_off), selected = current == null,
                        onClick = { unsaved = !runtime.setAppReading(pkg, null) || runtime.allowed.dirty; pickApp = null },
                        note = stringResource(R.string.proactive_app_off_sub), first = true,
                    )
                    SourceTier.entries.forEach { t ->
                        RadioRow(
                            stringResource(tierName(t)), selected = t == current,
                            onClick = { unsaved = !runtime.setAppReading(pkg, t) || runtime.allowed.dirty; pickApp = null },
                            note = stringResource(tierDesc(t)),
                        )
                    }
                }
            },
            confirmButton = { TextButton({ pickApp = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (pickLevel) {
        OrbitDialog(
            onDismissRequest = { pickLevel = false },
            title = { Text(stringResource(R.string.proactive_learn_level)) },
            text = {
                Column {
                    LearnLevel.entries.forEach { l ->
                        RadioRow(
                            stringResource(levelName(l)), selected = l == level,
                            onClick = { runtime.setLearnLevel(l); pickLevel = false },
                            note = stringResource(levelDesc(l)), first = l == LearnLevel.entries.first(),
                        )
                    }
                    Text(stringResource(R.string.proactive_learn_level_note), Modifier.padding(top = 10.dp))
                }
            },
            confirmButton = { TextButton({ pickLevel = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDigestOn) {
        OrbitDialog(
            onDismissRequest = { confirmDigestOn = false },
            title = { Text(stringResource(R.string.proactive_learn_digest_switch)) },
            text = { Text(stringResource(R.string.proactive_learn_digest_body)) },
            confirmButton = {
                TextButton({
                    runtime.setLearnDigest(true)
                    confirmDigestOn = false
                }, Modifier.testTag("proactive-learn-digest-confirm")) { Text(stringResource(R.string.proactive_learn_sensitive_on_confirm)) }
            },
            dismissButton = { TextButton({ confirmDigestOn = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmSensitiveOn) {
        OrbitDialog(
            onDismissRequest = { confirmSensitiveOn = false },
            title = { Text(stringResource(R.string.proactive_learn_sensitive)) },
            text = { Text(stringResource(R.string.proactive_learn_sensitive_on_body)) },
            confirmButton = {
                TextButton({
                    runtime.setLearnSensitive(true)
                    confirmSensitiveOn = false
                }, Modifier.testTag("proactive-learn-sensitive-confirm")) { Text(stringResource(R.string.proactive_learn_sensitive_on_confirm)) }
            },
            dismissButton = { TextButton({ confirmSensitiveOn = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmSensitiveOff) {
        // \u9ed8\u8ba4\u7684(\u4e3b\u6309\u94ae)\u662f\u5220\u9664;\u53e6\u4e00\u4e2a\u662f\u4fdd\u7559\u4f46\u4e0d\u518d\u589e\u52a0\u3002\u70b9\u6846\u5916\u4e0d\u5173\u5f00\u5173
        OrbitDialog(
            onDismissRequest = { confirmSensitiveOff = false },
            title = { Text(stringResource(R.string.proactive_learn_sensitive_off_title)) },
            text = { Text(stringResource(R.string.proactive_learn_sensitive_off_body)) },
            confirmButton = {
                TextButton({
                    runtime.setLearnSensitive(false, deleteExisting = true)
                    confirmSensitiveOff = false
                }, Modifier.testTag("proactive-learn-sensitive-delete")) { Text(stringResource(R.string.proactive_learn_delete)) }
            },
            dismissButton = {
                TextButton({
                    runtime.setLearnSensitive(false, deleteExisting = false)
                    confirmSensitiveOff = false
                }) { Text(stringResource(R.string.proactive_learn_sensitive_keep)) }
            },
        )
    }
}

/**
 * \u786e\u8ba4\u6846\u91cc\u7684\u8bdd:\u53d1\u7ed9\u8c01\u3001\u5f52\u7eb3\u51fa\u4ec0\u4e48\u3001\u5b58\u5728\u54ea;\u518d\u6309\u6b64\u523b\u7684\u8bbe\u7f6e\u8865\u4e0a——\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u5f00\u7740\u65f6\u8fde\u539f\u6587\u4e5f\u5b58,
 * \u6fc0\u8fdb\u7a0b\u5ea6\u4e0d\u662f\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u65f6\u5f52\u7eb3\u51fa\u7684\u4e1c\u897f\u8fd8\u4f1a\u53d1\u7ed9\u6267\u884c\u4efb\u52a1\u7684\u6a21\u578b\u3002\u8fd9\u4e9b\u8bbe\u7f6e\u5173\u4e86\u603b\u5f00\u5173\u4e5f\u8fd8\u7559\u7740,\u6240\u4ee5\u6bcf\u6b21\u786e\u8ba4\u90fd\u6309\u5f53\u65f6\u7684\u8bf4\u3002
 */
@Composable
internal fun consentText(target: TriageTarget, digestOn: Boolean, level: LearnLevel): String = listOfNotNull(
    stringResource(R.string.proactive_consent_body, target.providerName, target.model),
    stringResource(R.string.proactive_footer_digest).takeIf { digestOn },
    stringResource(R.string.proactive_learn_level_note).takeIf { level != LearnLevel.Conservative },
).joinToString("\n\n")

internal fun levelName(l: LearnLevel): Int = when (l) {
    LearnLevel.Conservative -> R.string.proactive_learn_level_conservative
    LearnLevel.Balanced -> R.string.proactive_learn_level_balanced
    LearnLevel.Aggressive -> R.string.proactive_learn_level_aggressive
}

private fun levelDesc(l: LearnLevel): Int = when (l) {
    LearnLevel.Conservative -> R.string.proactive_learn_level_conservative_sub
    LearnLevel.Balanced -> R.string.proactive_learn_level_balanced_sub
    LearnLevel.Aggressive -> R.string.proactive_learn_level_aggressive_sub
}

private fun tierName(t: SourceTier): Int = when (t) {
    SourceTier.Low -> R.string.proactive_learn_tier_low
    SourceTier.Mid -> R.string.proactive_learn_tier_mid
    SourceTier.High -> R.string.proactive_learn_tier_high
}

private fun tierDesc(t: SourceTier): Int = when (t) {
    SourceTier.Low -> R.string.proactive_learn_tier_low_sub
    SourceTier.Mid -> R.string.proactive_learn_tier_mid_sub
    SourceTier.High -> R.string.proactive_learn_tier_high_sub
}

/** \u6536\u4ef6\u7bb1\u9884\u89c8\u91cc\u6bcf\u6761\u901a\u77e5\u4e0b\u6700\u591a\u663e\u793a\u51e0\u6bb5\u4e4b\u524d\u7684\u6587\u5b57\u3002 */
private const val HISTORY_SHOWN = 5

/** \u4e3b\u52a8\u80fd\u529b\u6bcf\u65e5\u9884\u7b97\u7684\u51e0\u4e2a\u9884\u8bbe;\u8303\u56f4\u7167 TokenBudgetLimits\u3002 */
private val BUDGET_PRESETS = listOf(100_000L, 200_000L, 500_000L, 1_000_000L, 2_000_000L)

/**
 * \u8bca\u65ad(\u9ed8\u8ba4\u6298\u8d77):\u76d1\u542c\u72b6\u6001\u3001\u4eca\u5929\u7684\u8ba1\u6570\u3001\u5224\u5b9a\u548c\u5f52\u7eb3\u7684\u72b6\u6001\u3001\u5931\u8d25\u7684\u518d\u8bd5\u4e00\u6b21\u3001\u6bcf\u4e2a App \u7684\u5f52\u7eb3\u8ba1\u6570\u3001\u6700\u8fd1\u6536\u5230\u7684\u901a\u77e5\u548c\u5224\u5b9a\u7ed3\u679c\u3002
 * \u6392\u67e5\u95ee\u9898\u65f6\u7528,\u5e73\u65f6\u4e0d\u7528\u770b\u3002\u8ba1\u6570\u91cc\u4e0d\u663e\u793a\u4efb\u4f55\u901a\u77e5\u6587\u5b57;\u300c\u6700\u8fd1\u7684\u901a\u77e5\u300d\u663e\u793a\u7684\u662f\u8fd8\u5728\u5185\u5b58\u91cc\u7684\u90a3\u4e9b\u3002
 */
@Composable
private fun Diagnostics(
    runtime: ProactiveRuntime,
    enabled: Boolean,
    connected: Boolean,
    authorized: Boolean,
    gate: TriageGate,
    inbox: NoticeInbox.Snapshot,
    triage: TriageState,
    learn: LearnState,
    budgetOut: Boolean,
    allowed: Set<String>,
    contacts: List<ObservedContact>,
    label: (String) -> String,
    timeFormat: java.text.DateFormat,
    dateFormat: java.text.DateFormat,
) {
    GroupCard {
        val state = when {
            connected -> R.string.proactive_state_connected
            !authorized -> R.string.proactive_state_unauthorized
            else -> R.string.proactive_state_unbound
        }
        ListRow(null, stringResource(R.string.proactive_listener, stringResource(state)), first = true)
        ListRow(null, stringResource(R.string.proactive_counts, inbox.received, inbox.kept))
        if (enabled && gate == TriageGate.Ready) {
            val c = triage.counts
            val counts = stringResource(R.string.proactive_triage_counts, c.pending + c.sending, c.judged, c.failed, c.cooling)
            val line = when {
                triage.status == TriageStatus.TokensUsedUp -> stringResource(R.string.proactive_triage_state_tokens)
                triage.status == TriageStatus.CallsUsedUp -> stringResource(R.string.proactive_triage_state_calls)
                triage.status == TriageStatus.Busy -> stringResource(R.string.proactive_triage_state_busy)
                triage.status == TriageStatus.Unreachable -> stringResource(R.string.proactive_triage_state_unreachable)
                triage.status == TriageStatus.Sending -> counts + " · " + stringResource(R.string.proactive_triage_sending)
                else -> counts
            }
            ListRow(null, line, counts.takeIf { it != line && triage.status != TriageStatus.Sending })
            // \u8fde\u4e0d\u4e0a\u800c\u505c\u7740\u65f6\u4e5f\u7ed9\u8fd9\u4e2a\u5165\u53e3:\u90a3\u4e00\u6279\u6ca1\u6709\u8bb0\u6210\u5931\u8d25(\u5931\u8d25\u6570\u662f 0),\u4e0d\u7ed9\u7684\u8bdd\u7528\u6237\u53ea\u80fd\u5e72\u7b49
            if (c.failed > 0 || triage.status == TriageStatus.Unreachable) {
                ListRow(null, stringResource(R.string.proactive_triage_retry), onClick = { runtime.retryTriage() })
            }
            val learnCounts = stringResource(R.string.proactive_learn_state, learn.pending, learn.buffered)
            val learnLine = when {
                budgetOut || learn.status == LearnStatus.BudgetUsedUp -> stringResource(R.string.proactive_learn_state_budget)
                learn.status == LearnStatus.Busy -> stringResource(R.string.proactive_triage_state_busy)
                learn.status == LearnStatus.StoreUnavailable -> stringResource(R.string.proactive_learn_state_store)
                learn.status == LearnStatus.Sending -> learnCounts + " · " + stringResource(R.string.proactive_learn_state_sending)
                else -> learnCounts
            }
            val last = learn.lastDistilledAtMs?.let {
                stringResource(R.string.proactive_learn_last, dateFormat.format(java.util.Date(it)) + " " + timeFormat.format(java.util.Date(it)))
            } ?: stringResource(R.string.proactive_learn_never)
            ListRow(null, learnLine, if (learnLine == learnCounts) last else "$learnCounts · $last")
        }
    }

    // \u6bcf\u4e2a App \u5f52\u7eb3\u4e86\u591a\u5c11(\u4e0d\u663e\u793a\u540d\u5b57):\u8054\u7cfb\u4eba\u6bd4\u540d\u5b57\u591a\u5f88\u591a,\u8bf4\u660e\u901a\u77e5\u952e\u4e0d\u662f\u4e00\u4e2a\u4f1a\u8bdd\u4e00\u4e2a
    val counted = allowed.filterNot(NoticeFilter::isSelf).sortedBy { label(it).lowercase() }
    if (counted.isNotEmpty()) {
        GroupLabel(stringResource(R.string.proactive_learn_apps))
        GroupCard {
            counted.forEachIndexed { i, pkg ->
                val f = learn.feed[pkg] ?: LearnFeed()
                val mine = contacts.filter { it.packageName == pkg }
                val reasons = f.contactDropped.entries.sortedBy { it.key.ordinal }.joinToString(", ") { "${it.key.name} ${it.value}" }
                ListRow(
                    null, label(pkg),
                    stringResource(R.string.proactive_learn_feed, f.captured, f.distilled, f.batches, f.failed, f.accepted, f.droppedTotal),
                    first = i == 0,
                    detail = stringResource(
                        R.string.proactive_learn_contacts_feed, mine.size, mine.map { it.name }.distinct().size, f.contactsAccepted, f.contactDroppedTotal,
                    ) + if (reasons.isEmpty()) "" else " ($reasons)",
                )
            }
        }
    }

    GroupLabel(stringResource(R.string.proactive_inbox))
    GroupCard {
        val latest = inbox.records.asReversed().take(20)
        if (latest.isEmpty()) EmptyNote(stringResource(R.string.proactive_inbox_empty))
        latest.forEach { r ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    "${label(r.packageName)} · ${timeFormat.format(java.util.Date(r.postedAtMs))}",
                    style = OrbitType.Hint, color = OrbitTheme.colors.ink3,
                )
                if (r.title.isNotBlank()) Text(r.title, style = OrbitType.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                // \u540c\u4e00\u6761\u901a\u77e5\u91cd\u53d1\u524d\u663e\u793a\u8fc7\u7684\u8bdd(\u6700\u540e\u4e00\u6bb5\u5c31\u662f\u4e0b\u9762\u7684\u6b63\u6587,\u4e0d\u91cd\u590d);\u53ea\u663e\u793a\u6700\u8fd1 HISTORY_SHOWN \u6bb5,\u66f4\u65e9\u7684\u7ed9\u4e2a\u6570
                val earlier = inbox.history[r.key].orEmpty().dropLast(1)
                if (earlier.size > HISTORY_SHOWN) {
                    Text(stringResource(R.string.proactive_history_more, earlier.size - HISTORY_SHOWN), style = OrbitType.Hint, color = OrbitTheme.colors.ink3)
                }
                earlier.takeLast(HISTORY_SHOWN).forEach { line ->
                    Text(line.text, style = OrbitType.Hint, color = OrbitTheme.colors.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (r.said.isNotBlank()) Text(r.said, style = OrbitType.Body, color = OrbitTheme.colors.ink2, maxLines = 6, overflow = TextOverflow.Ellipsis)
                if (enabled) triageLabel(triage.marks, r)?.let { tag ->
                    Text(tag, style = OrbitType.Hint, color = OrbitTheme.colors.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("proactive-triage-label"))
                }
            }
        }
    }
}

/**
 * \u4e00\u6761\u901a\u77e5\u7684\u5224\u5b9a\u6807\u7b7e:\u5224\u5b9a · \u7406\u7531(\u6216\u5185\u7f6e\u8bf4\u660e);\u5931\u8d25\u7684\u8bf4\u5931\u8d25;\u8fd8\u6ca1\u5224\u7684\u6ca1\u6709\u6807\u7b7e\u3002\u7406\u7531\u6309\u7eaf\u6587\u5b57\u663e\u793a\u3002
 * \u5224\u8fc7(\u6216\u5224\u5931\u8d25)\u4e4b\u540e\u53c8\u6709\u65b0\u5185\u5bb9\u7684(\u5728\u51b7\u5374\u3001\u6216\u51b7\u5374\u8fc7\u4e86\u5728\u7b49\u518d\u5224),\u7167\u65e7\u663e\u793a\u4e0a\u6b21\u7684\u7ed3\u679c,\u7d27\u8ddf\u4e00\u53e5\u300c\u6709\u65b0\u5185\u5bb9,\u7a0d\u540e\u518d\u5224\u300d
 * (\u653e\u5728\u7406\u7531\u524d\u9762,\u7406\u7531\u957f\u4e86\u88ab\u622a\u6389\u7684\u4e5f\u4e0d\u662f\u5b83)\u3002
 */
@Composable
private fun triageLabel(marks: Map<String, TriageMark>, r: NoticeRecord): String? {
    val any = marks[r.key] ?: return null
    if (any.postedAtMs != r.postedAtMs) {
        val newer = stringResource(R.string.proactive_triage_newer)
        return when (any) {
            is TriageMark.Done -> verdictLabel(any.verdict, newer)
            is TriageMark.Failed -> stringResource(R.string.proactive_triage_failed) + " · " + newer
        }
    }
    if (any is TriageMark.Failed) return stringResource(R.string.proactive_triage_failed)
    return verdictLabel((any as TriageMark.Done).verdict, null)
}

/** \u5224\u5b9a · [hint](\u6709\u7684\u8bdd)· \u7406\u7531(\u6216\u5185\u7f6e\u8bf4\u660e)\u3002 */
@Composable
private fun verdictLabel(v: TriageVerdict, hint: String?): String {
    val decision = stringResource(when (v.decision) {
        TriageDecision.Ignore -> R.string.proactive_triage_ignore
        TriageDecision.Remember -> R.string.proactive_triage_remember
        TriageDecision.Surface -> R.string.proactive_triage_surface
    })
    val why = when (v.note) {
        TriageNote.NoVerdict -> stringResource(R.string.proactive_triage_no_verdict)
        TriageNote.SurfaceCapped -> stringResource(R.string.proactive_triage_capped)
        null -> v.reason
    }
    return listOfNotNull(decision, hint, why.takeIf { it.isNotBlank() }).joinToString(" · ")
}
