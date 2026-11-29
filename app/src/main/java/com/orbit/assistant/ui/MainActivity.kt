package com.orbit.assistant.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import com.orbit.assistant.BuildConfig
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.about.Diagnostics
import com.orbit.assistant.about.DiagnosticsCollector
import com.orbit.assistant.about.OrbitLinks
import com.orbit.assistant.about.ReleaseInfo
import com.orbit.assistant.browser.UserBrowser
import com.orbit.assistant.calls.CallStandbyRecoveryJob
import com.orbit.assistant.calls.activeVoiceProfile
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.cap.phone.setup.DeveloperSettings
import com.orbit.assistant.cap.phone.setup.PairingNotifier
import com.orbit.assistant.cap.web.WebHandover
import com.orbit.assistant.cap.web.WebSites
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.chat.SharedDraft
import com.orbit.assistant.chat.SharedDraftImporter
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.knowledge.FileRouteStore
import com.orbit.assistant.settings.ActivityRecentsSystem
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.RecentsExclusion
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.SystemStatusMonitor
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.ui.components.KeyboardDismissArea
import com.orbit.assistant.ui.components.glassSource
import com.orbit.assistant.ui.components.rememberGlassBackdrop
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.animationsOff
import com.orbit.assistant.ui.theme.appearanceDark
import com.orbit.assistant.ui.theme.systemBarsFor
import com.orbit.assistant.voicecall.ui.VoiceCallDeps
import com.orbit.assistant.task.screenConversations
import com.orbit.assistant.voicecall.ui.VoiceCallBar
import com.orbit.assistant.voicecall.ui.VoiceCallHost
import com.orbit.assistant.voicecall.ui.VoiceCallScreen
import com.orbit.assistant.voicecall.ui.liveCall
import com.orbit.assistant.voicecall.ui.rememberVoiceCallController
import com.orbit.assistant.voicecall.VoiceCallService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.about.ui.AboutCopy
import com.orbit.assistant.about.ui.AboutScreen
import com.orbit.assistant.about.ui.UpdateMirrorsScreen
import com.orbit.assistant.about.ui.UpdateReadyCapsule
import com.orbit.assistant.about.ui.UpdateSheet
import com.orbit.assistant.browser.ui.BrowserScreen
import com.orbit.assistant.browser.ui.WebSitesState
import com.orbit.assistant.calls.ui.CallModeScreen
import com.orbit.assistant.calls.ui.CallSettingsScreen
import com.orbit.assistant.chat.ui.AttachFiles
import com.orbit.assistant.chat.ui.ChatScreen
import com.orbit.assistant.chat.ui.ChatWithDrawer
import com.orbit.assistant.chat.ui.ScreensScreen
import com.orbit.assistant.chat.ui.ShareContent
import com.orbit.assistant.chat.ui.SourceScreen
import com.orbit.assistant.chat.ui.SourceViewModel
import com.orbit.assistant.chat.ui.draft
import com.orbit.assistant.chat.ui.isShareIntent
import com.orbit.assistant.chat.ui.readShare
import com.orbit.assistant.chat.ui.shareCanRead
import com.orbit.assistant.files.ui.FileLibraryScreen
import com.orbit.assistant.memory.ui.MemoryDataScreen
import com.orbit.assistant.memory.ui.MemoryViewModel
import com.orbit.assistant.memory.ui.Segment
import com.orbit.assistant.personal.ui.PersonalAgentScreen
import com.orbit.assistant.settings.ui.Fix
import com.orbit.assistant.settings.ui.LanguagePromptDialog
import com.orbit.assistant.settings.ui.PersonaScreen
import com.orbit.assistant.settings.ui.PhoneSetupScreen
import com.orbit.assistant.settings.ui.SettingsScreen
import com.orbit.assistant.settings.ui.UsageScreen
import com.orbit.assistant.settings.ui.models.ImageModelScreen
import com.orbit.assistant.settings.ui.models.VideoModelScreen
import com.orbit.assistant.settings.ui.models.ModelSetupScreen
import com.orbit.assistant.settings.ui.models.ModelsScreen
import com.orbit.assistant.settings.ui.models.refresh
import com.orbit.assistant.setup.ui.Onboarding
import com.orbit.assistant.setup.ui.OnboardingState
import com.orbit.assistant.setup.ui.OnboardingStep
import com.orbit.assistant.setup.ui.WelcomeScreen
import com.orbit.assistant.task.ui.PlansScreen
import com.orbit.assistant.task.ui.RunTimelineScreen
import com.orbit.assistant.task.ui.RunTimelineViewModel
import com.orbit.assistant.task.ui.TaskPlaybackScreen
import com.orbit.assistant.task.ui.TaskReportScreen
import com.orbit.assistant.task.ui.TaskReportViewModel
import com.orbit.assistant.teach.ui.TeachScreen
import com.orbit.assistant.voice.ui.RealtimeVoiceScreen
import com.orbit.assistant.voice.ui.SpeechModelScreen
import com.orbit.assistant.voice.ui.VoiceCatalogScreen
import com.orbit.assistant.voice.ui.VoiceModelScreen
import com.orbit.assistant.voice.ui.VoiceServicesScreen

class MainActivity : ComponentActivity() {
    private lateinit var monitor: SystemStatusMonitor
    internal lateinit var recentsExclusion: RecentsExclusion
        private set
    private var requestedConversation by mutableStateOf<String?>(null)
    private var requestedCalls by mutableStateOf(false)
    private var requestedCallHistoryId by mutableStateOf<String?>(null)
    private var voiceCallSignal by mutableIntStateOf(0)
    private var requestedCallStandby by mutableStateOf(false)
    private var openTeach by mutableStateOf(false)
    private var requestedSharedDraft by mutableStateOf<SharedDraftRequest?>(null)
    private var shareJob: Job? = null
    private var shareSerial = 0L
    private var shareInCurrent = false
    private var shareHandled = false
    private var verifiedShareUris: List<String> = emptyList()
    private var explicitLaunch = false

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // \u7528\u6237\u9009\u8fc7\u300c\u4e0d\u518d\u8be2\u95ee\u300d\u65f6\u7cfb\u7edf\u4e0d\u518d\u5f39\u7a97,\u53ea\u80fd\u53bb\u8bbe\u7f6e\u91cc\u6253\u5f00
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) openNotificationSettings()
        monitor.refresh()
    }

    // \u5b89\u5353 12 \u53ca\u4ee5\u524d\u5957\u4e0a App \u91cc\u9009\u7684\u8bed\u8a00;13 \u8d77\u7cfb\u7edf\u81ea\u5df1\u5957
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        recentsExclusion = RecentsExclusion(FeatureFlags.get(this), ActivityRecentsSystem(this))
        recentsExclusion.reapply()
        if (savedInstanceState == null) {
            (application as OrbitApp).chat.cancelPendingSharedDraft()
        }
        explicitLaunch = intent.action == Intent.ACTION_MAIN && intent.categories.contains(Intent.CATEGORY_LAUNCHER)
        requestedConversation = intent.getStringExtra(EXTRA_OPEN_CONVERSATION)
        requestedCalls = intent.getBooleanExtra(EXTRA_OPEN_CALLS, false)
        requestedCallHistoryId = intent.getStringExtra(EXTRA_CALL_HISTORY_ID)
        takeVoiceCall(intent)
        takeCallStandby(intent)
        takeTeach(intent)
        shareInCurrent = savedInstanceState?.getBoolean(STATE_SHARE_IN_CURRENT, false) ?: false
        shareHandled = savedInstanceState?.getBoolean(STATE_SHARE_HANDLED, false) ?: false
        verifiedShareUris = savedInstanceState?.getStringArrayList(STATE_VERIFIED_SHARE_URIS).orEmpty()
        // \u5df2\u5904\u7406\u5b8c\u7684\u5206\u4eab\u5728\u65cb\u8f6c/\u91cd\u5efa\u65f6\u4e0d\u91cd\u590d\u89e6\u53d1;\u771f\u6b63\u7684\u51b7\u542f\u52a8\u5206\u4eab\u6216\u5c1a\u672a\u5b8c\u6210\u7684\u540e\u53f0\u5206\u4eab\u7ee7\u7eed\u6536\u4e0b\u3002
        if (!shareHandled && (savedInstanceState == null || isShareIntent(intent))) {
            receiveShare(intent, inCurrentConversation = shareInCurrent)
        }
        monitor = SystemStatusMonitor(this, PhoneServices.of(this).shellControl)
        val store = ProviderStore.get(this)
        setContent {
            // \u5916\u89c2\u6309\u8bbe\u7f6e\u6765,\u6539\u4e86\u5f53\u573a\u6362;\u7cfb\u7edf\u680f\u56fe\u6807\u7684\u6df1\u6d45\u8ddf\u7740\u754c\u9762
            val dark = appearanceDark()
            LaunchedEffect(dark) { systemBarsFor(dark) }
            OrbitTheme(dark = dark, reduceMotion = animationsOff(this)) {
                // \u5728\u8f93\u5165\u6846\u5916\u9762\u70b9\u4e00\u4e0b\u6216\u62d6\u52a8\u5c31\u6536\u8d77\u952e\u76d8,\u5168 App \u7edf\u4e00
                KeyboardDismissArea(Modifier.fillMaxSize()) {
                    OrbitRoot(
                        explicitLaunch = explicitLaunch,
                        store, monitor, ::perform, requestedConversation, { requestedConversation = null },
                        requestedCalls, requestedCallHistoryId, { requestedCalls = false; requestedCallHistoryId = null },
                        voiceCallSignal,
                        requestedSharedDraft,
                        onSharedDraftOpened = { accepted, draft ->
                            requestedSharedDraft = null
                            shareHandled = true
                            // \u5904\u7406\u5b8c\u540e\u6362\u6389 intent,\u907f\u514d\u540e\u7eed\u65cb\u8f6c\u5c4f\u5e55\u518d\u6b21\u628a\u8fd9\u6b21\u5206\u4eab\u5f53\u6210\u65b0\u5206\u4eab\u6216\u91cd\u590d\u5f39\u5931\u8d25\u63d0\u793a\u3002
                            setIntent(Intent(this@MainActivity, MainActivity::class.java))
                            if (!accepted) {
                                (application as OrbitApp).sharedDrafts.discard(draft.attachments)
                                Toast.makeText(this@MainActivity, R.string.share_draft_failed, Toast.LENGTH_SHORT).show()
                            }
                        },
                        openTeach = openTeach,
                        onTeachOpened = { openTeach = false },
                        requestedCallStandby = requestedCallStandby,
                        onCallStandbyOpened = { requestedCallStandby = false },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (Build.VERSION.SDK_INT >= 35) {
            setIntent(intent, runCatching { currentCaller }.getOrNull())
        } else {
            setIntent(intent)
        }
        val app = application as OrbitApp
        shareJob?.cancel()
        explicitLaunch = explicitLaunch || (intent.action == Intent.ACTION_MAIN && intent.categories.contains(Intent.CATEGORY_LAUNCHER))
        requestedConversation = intent.getStringExtra(EXTRA_OPEN_CONVERSATION)
        requestedCalls = intent.getBooleanExtra(EXTRA_OPEN_CALLS, false)
        requestedCallHistoryId = intent.getStringExtra(EXTRA_CALL_HISTORY_ID)
        if (requestedConversation != null || intent.getBooleanExtra(EXTRA_OPEN_TEACH, false)) {
            app.chat.cancelPendingSharedDraft()
        }
        takeVoiceCall(intent)
        takeCallStandby(intent)
        takeTeach(intent)
        requestedSharedDraft?.let { app.sharedDrafts.discard(it.draft.attachments) }
        requestedSharedDraft = null
        // \u754c\u9762\u5df2\u5728\u540e\u53f0\u5b58\u6d3b\u65f6\u6536\u5230\u5206\u4eab:\u653e\u5165\u5f53\u524d\u6253\u5f00\u7684\u4f1a\u8bdd,\u800c\u4e0d\u662f\u65b0\u5efa\u4f1a\u8bdd\u3002
        shareInCurrent = true
        shareHandled = false
        verifiedShareUris = emptyList()
        receiveShare(intent, inCurrentConversation = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SHARE_IN_CURRENT, shareInCurrent)
        outState.putBoolean(STATE_SHARE_HANDLED, shareHandled)
        if (!shareHandled && verifiedShareUris.isNotEmpty()) {
            outState.putStringArrayList(STATE_VERIFIED_SHARE_URIS, ArrayList(verifiedShareUris))
        }
    }

    private fun rejectShare() {
        shareHandled = true
        setIntent(Intent(this, MainActivity::class.java))
        Toast.makeText(this, R.string.share_draft_failed, Toast.LENGTH_SHORT).show()
    }

    private fun receiveShare(intent: Intent, inCurrentConversation: Boolean) {
        val content = readShare(intent) ?: return
        shareJob?.cancel()
        when (content) {
            ShareContent.Rejected -> rejectShare()
            is ShareContent.Text -> requestedSharedDraft = SharedDraftRequest(SharedDraft("", content.text), ++shareSerial, inCurrentConversation)
            is ShareContent.Files -> {
                val uriStrings = content.uris.map { it.toString() }
                if (verifiedShareUris != uriStrings && content.uris.any { !shareCanRead(intent, it, content.clipUris) }) {
                    return rejectShare()
                }
                verifiedShareUris = uriStrings
                shareJob = lifecycleScope.launch {
                    val prepared = SharedDraftImporter(this@MainActivity, (application as OrbitApp).sharedDrafts)
                        .attachments(content.text, content.uris, content.type)
                    if (prepared == null) rejectShare()
                    else requestedSharedDraft = SharedDraftRequest(
                        prepared.draft, ++shareSerial, inCurrentConversation,
                        rejected = prepared.failures, overLimit = content.overLimit,
                    )
                }
            }
        }
    }

    private var updateWatch: Job? = null

    override fun onStart() {
        super.onStart()
        // \u7528\u6237\u5148\u524d\u70b9\u4e86\u300c\u5b8c\u5168\u9000\u51fa\u300d:\u6253\u5f00 Orbit \u5c31\u56de\u6765,\u80f6\u56ca\u548c\u9000\u51fa\u65f6\u7565\u8fc7\u7684\u542f\u52a8\u5de5\u4f5c\u5728\u8fd9\u91cc\u8865\u4e0a
        com.orbit.assistant.OrbitQuit.resume(this)
        // \u4e3b\u4eba\u4eb2\u624b\u6253\u5f00 Orbit:\u6e05\u6389\u300c\u7cfb\u7edf\u91cc\u88ab\u4e3b\u52a8\u505c\u6b62\u300d\u7684\u8bb0\u5f55,\u6309\u5df2\u6709\u6388\u6743\u91cd\u65b0\u6392\u4e0a\u6765\u7535\u5f85\u547d\u7684\u5468\u671f\u68c0\u67e5
        CallStandbyRecoveryJob.onOwnerOpenedApp(application as OrbitApp)
        monitor.start()
        // \u6bcf\u6b21\u6253\u5f00\u90fd\u6084\u6084\u67e5\u4e00\u6b21\u65b0\u7248\u672c(\u4e24\u5206\u949f\u5185\u8fde\u7740\u6253\u5f00\u7684\u53ea\u67e5\u4e00\u6b21),\u5931\u8d25\u4e0d\u542d\u58f0
        val app = application as OrbitApp
        val check = app.updates.autoCheckInBackground()
        updateWatch = lifecycleScope.launch {
            check.join()
            app.automaticUpdates.watch(app.updates.state)
        }
        // \u7535\u8111\u8fde\u63a5\u5f00\u7740\u3001\u670d\u52a1\u5374\u4e0d\u5728(\u88ab\u7cfb\u7edf\u505c\u8fc7\u3001\u4ece\u540e\u53f0\u6ca1\u80fd\u8d77\u6765):\u754c\u9762\u5728\u524d\u53f0\u65f6\u8865\u8d77\u6765
        (application as OrbitApp).mcp.ensureRunning()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        monitor.refresh()
        recentsExclusion.reapply()
        // \u56de\u5230\u524d\u53f0\u65f6\u6309\u6700\u65b0\u8bbe\u7f6e\u67e5\u4e00\u6b21\u81ea\u52a8\u5f52\u6863(\u542f\u52a8\u65f6\u4e5f\u67e5\u8fc7,\u8fd9\u91cc\u7167\u987e\u957f\u671f\u4e0d\u9000\u51fa\u7684\u8fdb\u7a0b)
        (application as OrbitApp).autoArchiveNow()
    }

    override fun onStop() {
        updateWatch?.cancel()
        monitor.stop()
        foreground = false
        super.onStop()
    }

    override fun onDestroy() {
        shareJob?.cancel()
        // \u8fd8\u6ca1\u7ed1\u5230\u5bf9\u8bdd\u7684\u79c1\u6709\u526f\u672c\u968f\u8fd9\u6b21\u63a5\u6536\u7ed3\u675f\u6e05\u6389;\u5df2\u63a5\u53d7\u7684\u8349\u7a3f\u7531 CurrentChat \u6062\u590d,\u4e0d\u5728\u8fd9\u91cc\u5220\u9664\u3002
        requestedSharedDraft?.let { (application as OrbitApp).sharedDrafts.discard(it.draft.attachments) }
        requestedSharedDraft = null
        if (isFinishing) {
            (application as OrbitApp).chat.cancelPendingSharedDraft()
        }
        super.onDestroy()
    }

    private val phone get() = PhoneServices.of(this)

    private fun perform(fix: Fix) {
        when (fix) {
            Fix.OpenAccessibility -> open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Fix.OpenAppInfo -> open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            Fix.AllowNotifications -> {
                val needsGrant = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                if (needsGrant) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings()
            }
            Fix.OpenAttentionChannel -> openChannelSettings(TaskService.CHANNEL_ATTENTION)
            Fix.OpenResultChannel -> openChannelSettings(TaskService.CHANNEL_RESULT)
            Fix.OpenProgressChannel -> openChannelSettings(TaskService.CHANNEL_PROGRESS)
            Fix.OpenLiveTaskSettings -> if (Build.VERSION.SDK_INT >= 36) {
                try {
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                } catch (_: ActivityNotFoundException) {
                    openNotificationSettings()
                }
            } else openNotificationSettings()
            Fix.OpenPairingChannel -> openChannelSettings(PairingNotifier.ensureChannel(this).id)
            Fix.AddModel -> Unit // \u8bbe\u7f6e\u9875\u81ea\u5df1\u5904\u7406
            // \u6362\u9875\u7531 OrbitRoot \u5904\u7406
            Fix.OpenPhoneSetup, Fix.OpenPhoneOps, Fix.RepairPhoneHelper, Fix.OpenPause -> Unit
            Fix.RetryPhoneHelper -> phone.pairing.scope.launch {
                phone.sharedShell.reconnect()
                phone.shellControl.retry()
            }
            Fix.UnpairPhoneHelper -> phone.pairing.scope.launch { phone.recovery.unpair() }
            Fix.OpenAboutPhone -> openFirst(DeveloperSettings.aboutPhone())
            Fix.OpenDeveloperOptions -> openFirst(DeveloperSettings.developerOptionsPage())
            Fix.OpenUsbDebugging -> openFirst(DeveloperSettings.usbDebuggingPage())
            Fix.OpenWirelessDebugging -> openFirst(DeveloperSettings.wirelessDebuggingPage())
            Fix.OpenWifi -> openFirst(DeveloperSettings.wifiPage())
        }
    }

    private fun appNotificationSettings() =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

    private fun openNotificationSettings() = open(appNotificationSettings())

    /** \u76f4\u63a5\u6253\u5f00\u67d0\u4e2a\u901a\u77e5\u9891\u9053\u7684\u8bbe\u7f6e\u9875;\u7cfb\u7edf\u6ca1\u6709\u8fd9\u4e2a\u9875\u9762\u65f6\u9000\u56de\u5e94\u7528\u901a\u77e5\u603b\u9875\u3002 */
    private fun openChannelSettings(channelId: String) {
        val channelPage = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        firstThatStarts(listOf(channelPage, appNotificationSettings())) { intent ->
            if (intent.resolveActivity(packageManager) == null) false
            else try { startActivity(intent); true } catch (e: ActivityNotFoundException) { false }
        }
    }

    /** \u4f9d\u6b21\u8bd5,\u7b2c\u4e00\u4e2a\u80fd\u6253\u5f00\u7684\u5c31\u7528:\u5404\u5bb6\u8bbe\u7f6e\u9875\u4e0d\u4e00\u5b9a\u90fd\u8ba4\u540c\u4e00\u4e2a\u5165\u53e3\u3002 */
    private fun openFirst(intents: List<Intent>) {
        val hit = intents.firstOrNull { it.resolveActivity(packageManager) != null } ?: intents.last()
        open(hit)
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no activity for ${intent.action}", e)
        }
    }

    private fun takeTeach(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_OPEN_TEACH, false)) return
        openTeach = true
        (application as OrbitApp).teach.prefill(intent.getStringExtra(EXTRA_TEACH_GOAL))
        intent.removeExtra(EXTRA_OPEN_TEACH)
    }

    /** \u80f6\u56ca\u83dc\u5355\u300c\u8bed\u97f3\u804a\u5929\u300d\u76f4\u5f00:\u4fe1\u53f7 +1 \u4ea4\u7ed9\u754c\u9762\u5c42;\u8bfb\u4e00\u6b21\u5c31\u6458\u6389,\u65cb\u8f6c\u4e0d\u91cd\u590d\u89e6\u53d1\u3002 */
    private fun takeVoiceCall(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_OPEN_VOICE_CALL, false)) return
        voiceCallSignal++
        intent.removeExtra(EXTRA_OPEN_VOICE_CALL)
    }

    /** \u5f85\u547d\u901a\u77e5\u300c\u53bb\u5904\u7406\u300d\u76f4\u5f00\u7535\u8bdd\u9875\u7684\u5f85\u547d\u68c0\u67e5:\u4e00\u6b21\u6027\u8bf7\u6c42,\u7535\u8bdd\u9875\u6253\u5f00\u68c0\u67e5\u9875\u540e\u6e05\u6389;\u8bfb\u4e00\u6b21\u5c31\u6458\u6389,\u65cb\u8f6c\u4e0d\u91cd\u590d\u89e6\u53d1\u3002 */
    private fun takeCallStandby(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_OPEN_CALL_STANDBY, false)) return
        requestedCallStandby = true
        intent.removeExtra(EXTRA_OPEN_CALL_STANDBY)
    }

    companion object {
        const val EXTRA_OPEN_CONVERSATION = "open_conversation"
        const val EXTRA_OPEN_CALLS = "open_calls"
        const val EXTRA_CALL_HISTORY_ID = "call_history_id"
        const val EXTRA_OPEN_CALL_STANDBY = "open_call_standby"
        const val EXTRA_OPEN_TEACH = "open_teach"
        const val EXTRA_TEACH_GOAL = "teach_goal"
        const val EXTRA_OPEN_VOICE_CALL = "open_voice_call"
        private const val STATE_SHARE_IN_CURRENT = "share_in_current"
        private const val STATE_SHARE_HANDLED = "share_handled"
        private const val STATE_VERIFIED_SHARE_URIS = "verified_share_uris"
        private const val TAG = "OrbitMain"

        /** \u4e3b\u754c\u9762(\u804a\u5929)\u6b64\u523b\u662f\u5426\u5728\u524d\u53f0\u53ef\u89c1\u3002\u4efb\u52a1\u5b8c\u6210\u65f6\u636e\u6b64\u51b3\u5b9a\u8981\u4e0d\u8981\u5f39\u5b8c\u6210\u901a\u77e5(#731)\u3002 */
        @Volatile var foreground: Boolean = false
    }
}

/**
 * \u6253\u5f00\u7f51\u9875\u94fe\u63a5(GitHub\u3001X\u3001\u8bf4\u660e\u6587\u6863\u7b49):Orbit \u81ea\u5e26\u6d4f\u89c8\u5668,\u7f51\u9875\u4e00\u5f8b\u5728\u5185\u7f6e\u6d4f\u89c8\u5668\u7684\u65b0\u6807\u7b7e\u9875\u91cc\u6253\u5f00;
 * \u4e0d\u662f\u7f51\u9875\u7684\u94fe\u63a5(\u6216\u5185\u7f6e\u6d4f\u89c8\u5668\u8fd8\u6ca1\u51c6\u5907\u597d)\u624d\u4ea4\u7ed9\u7cfb\u7edf\u3002
 */
internal fun openInBrowser(context: Context, url: String) {
    val web = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
    if (web && InAppLinks.open?.invoke(url) == true) return
    openInSystemBrowser(context, url)
}

/** \u5185\u7f6e\u6d4f\u89c8\u5668\u6253\u5f00\u7f51\u9875\u7684\u5165\u53e3,\u7531\u4e3b\u754c\u9762\u5728\u663e\u793a\u65f6\u6302\u4e0a\u3002 */
internal object InAppLinks {
    @Volatile var open: ((String) -> Boolean)? = null
}

/** \u4e00\u5b9a\u7528\u7cfb\u7edf\u6d4f\u89c8\u5668\u6253\u5f00:\u767b\u5f55\u6388\u6743\u9875\u8981\u56de\u8df3 Orbit,\u5f97\u8d70\u7cfb\u7edf\u6d4f\u89c8\u5668\u3002 */
internal fun openInSystemBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, AboutCopy.NO_BROWSER, Toast.LENGTH_SHORT).show()
    }
}

/** \u4f9d\u6b21\u8bd5 [candidates],\u7b2c\u4e00\u4e2a [start] \u6210\u529f\u7684\u5c31\u505c;\u90fd\u4e0d\u884c\u8fd4\u56de false\u3002\u7cfb\u7edf\u8bbe\u7f6e\u9875\u5404\u5bb6\u4e0d\u4e00\u5b9a\u90fd\u6709,\u9760\u8fd9\u4e2a\u9000\u56de\u901a\u7528\u9875\u3002 */
internal fun <T> firstThatStarts(candidates: List<T>, start: (T) -> Boolean): Boolean = candidates.any(start)

private data class SharedDraftRequest(
    val draft: SharedDraft,
    val serial: Long,
    val inCurrentConversation: Boolean = false,
    val rejected: List<AttachmentFailure> = emptyList(),
    val overLimit: Int = 0,
)

/**
 * \u9875\u9762\u5207\u6362:\u5bf9\u8bdd\u9875\u662f\u6839,\u4fa7\u680f\u548c\u8bbe\u7f6e\u7b49\u5165\u53e3\u628a\u9875\u9762\u538b\u8fdb [NavStack],\u8fd4\u56de\u952e\u548c\u9875\u9762\u4e0a\u7684\u8fd4\u56de\u6309\u94ae\u90fd\u8d70 [NavStack.back]\u3002
 * \u5404\u9875\u9762\u53ea\u901a\u8fc7\u56de\u8c03\u8fdb\u51fa,\u4e0d\u77e5\u9053\u5f7c\u6b64\u3002
 */
@Composable
private fun OrbitRoot(
    explicitLaunch: Boolean = false,
    store: ProviderStore,
    monitor: SystemStatusMonitor,
    activityFix: (Fix) -> Unit,
    requestedConversation: String?,
    onConversationOpened: () -> Unit,
    requestedCalls: Boolean,
    requestedCallHistoryId: String?,
    onCallsOpened: () -> Unit,
    voiceCallSignal: Int,
    sharedDraft: SharedDraftRequest?,
    onSharedDraftOpened: (Boolean, SharedDraft) -> Unit,
    openTeach: Boolean,
    onTeachOpened: () -> Unit,
    requestedCallStandby: Boolean = false,
    onCallStandbyOpened: () -> Unit = {},
) {
    val context = LocalContext.current
    var focusedCallHistoryId by remember { mutableStateOf<String?>(null) }
    val personalStart = remember { FeatureFlags.get(context).personalStart() }
    val nav = rememberNavStack(if (personalStart && requestedConversation == null) Route.Personal else Route.Chat)
    var filesFromDrawer by rememberSaveable { mutableStateOf(false) }
    var filesConversation by rememberSaveable { mutableStateOf<String?>(null) }
    // \u4ece\u8bbe\u7f6e\u9875\u300c\u91cd\u65b0\u914d\u5bf9\u300d\u8fdb\u6765\u65f6\u5148\u56de\u5230\u914d\u5bf9\u4e00\u6b65
    var setupRepair by rememberSaveable { mutableStateOf(false) }
    // \u9996\u6b21\u4e0a\u624b\u6b63\u5728\u8d70\u54ea\u4e00\u6b65;\u4e3a\u7a7a\u65f6\u4e0d\u5728\u4e0a\u624b\u6d41\u7a0b\u91cc\u3002\u914d\u7f6e\u6a21\u578b\u9875\u4ece\u54ea\u513f\u6765\u5c31\u56de\u54ea\u513f\u53bb
    var onboarding by rememberSaveable { mutableStateOf<OnboardingStep?>(null) }
    var openPhoneOps by rememberSaveable { mutableStateOf(false) }
    var openPause by rememberSaveable { mutableStateOf(false) }
    val onFix: (Fix) -> Unit = { fix ->
        when (fix) {
            Fix.AddModel -> nav.push(Route.Models)
            Fix.OpenPhoneSetup, Fix.RepairPhoneHelper -> {
                setupRepair = fix == Fix.RepairPhoneHelper
                nav.push(Route.PhoneSetup)
            }
            Fix.OpenPhoneOps -> {
                openPhoneOps = true
                nav.push(Route.Settings)
            }
            // \u300c\u6682\u505c Orbit\u300d\u662f\u8bbe\u7f6e\u91cc\u7684\u4e00\u9875:\u76f4\u63a5\u6253\u5f00\u5b83\u3002
            Fix.OpenPause -> {
                openPause = true
                nav.push(Route.Settings)
            }
            else -> activityFix(fix)
        }
    }
    var runId by rememberSaveable { mutableStateOf<String?>(null) }
    // \u300c\u8fd0\u884c\u8fc7\u7a0b\u300d\u662f\u4ece\u901a\u8bdd\u9875\u70b9\u5f00\u7684:\u8fd4\u56de\u65f6\u8c03\u5b83\u628a\u901a\u8bdd\u9875\u4eae\u56de\u6765;\u4ece\u522b\u5904\u6253\u5f00\u65f6\u4e3a null
    var reportRunId by rememberSaveable { mutableStateOf<String?>(null) }
    var playbackScreenshotId by rememberSaveable { mutableStateOf<Int?>(null) }
    var sourceRunId by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceLegacyText by rememberSaveable { mutableStateOf<String?>(null) }
    val status by monitor.status.collectAsState()
    val roles by store.roles.collectAsState()
    val hasMain = roles.hasMain
    val check = Prerequisites.check(status, hasMain)
    val app = context.applicationContext as OrbitApp
    val personasOn = FeatureFlags.get(context).persona()
    // \u901a\u8bdd\u5165\u53e3:\u8f93\u5165\u680f\u5e38\u9a7b\u542c\u7b52\u6309\u94ae;\u4fe1\u53f7\u4e00\u6da8\u5c31\u4eae\u51fa\u901a\u8bdd\u9875(\u76f4\u5f00 extra \u6216\u6309\u94ae\u90fd\u884c)
    var localVoiceCall by remember { mutableIntStateOf(0) }
    val voiceCallScope = rememberCoroutineScope()
    val voiceCallResumed = remember { MutableStateFlow(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { voiceCallResumed.value = true }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { voiceCallResumed.value = false }
    val voiceCallDeps = remember(app) {
        VoiceCallDeps(
            context = context,
            scope = voiceCallScope,
            appScope = app.appScope,
            profile = { app.calls.activeVoiceProfile() },
            credentials = { app.calls.voiceProfiles.credentials(it) },
            foregroundResumed = voiceCallResumed,
            desks = app.desks,
            conversationId = { app.chat.ui.value.conversationId },
            newConversation = { app.chat.claimConversation() },
            deskParent = { ConversationStore.shared(context).deskParent(it) },
            turns = { ConversationStore.shared(context).turns(it) },
            // \u901a\u8bdd\u91cc\u8fb9\u8bf4\u8fb9\u5b58,\u4ece\u5e94\u7528\u7ea7\u4f5c\u7528\u57df\u8c03\u8fc7\u6765:\u6587\u4ef6\u8bfb\u5199\u653e\u5230 IO \u4e0a
            appendTurn = { id, turn -> withContext(Dispatchers.IO) { ConversationStore.shared(context).append(id, turn) } },
            recordCall = { id, call -> withContext(Dispatchers.IO) { ConversationStore.shared(context).recordCall(id, call) } },
            attachService = { VoiceCallService.attach(context, it) },
            persona = { com.orbit.assistant.frontdesk.deskPersona(app) },
            openConversation = { id ->
                app.chat.openConversation(id)
                nav.reset()
            },
            // \u8fd0\u884c\u8fc7\u7a0b\u538b\u5728\u901a\u8bdd\u9875\u4e0a\u9762,\u8fd4\u56de\u5c31\u56de\u5230\u901a\u8bdd\u9875
            openRun = { id ->
                runId = id
                nav.push(Route.Run)
            },
            calls = { ConversationStore.shared(context).observeCalls(it) },
            // \u901a\u8bdd\u8bb0\u5f55\u91cc\u70b9\u4e00\u6761:\u5230\u804a\u5929\u91cc\u90a3\u4e00\u901a\u5f00\u5934(\u901a\u8bdd\u63a5\u7740\u901a,\u9876\u4e0a\u6709\u300c\u901a\u8bdd\u4e2d\u300d\u90a3\u6761)
            openCallRecord = { id, callId ->
                app.chat.openConversationAt(id, com.orbit.assistant.chat.ui.ChatTarget.Call(callId))
                nav.reset()
            },
            liveRun = { id -> app.taskState.runs.value.firstOrNull { it.conversationId == id }?.runId?.value },
            screens = app.taskState.screenConversations(app.appScope),
            frames = { id -> app.taskState.runs.value.firstOrNull { it.conversationId == id }?.frames },
        )
    }
    val voiceCall = rememberVoiceCallController(voiceCallDeps)
    // \u67e5\u5230\u7684\u65b0\u7248\u672c:\u4fa7\u680f\u3001\u8bbe\u7f6e\u9996\u9875\u3001\u5173\u4e8e\u9875\u7684\u7ea2\u70b9\u90fd\u770b\u5b83
    val updateState by app.updates.state.collectAsState()
    val autoUpdate by app.automaticUpdates.enabled.collectAsState()
    val readyUpdate by app.automaticUpdates.ready.collectAsState()
    val mirrorEnabled by app.updateMirrors.enabled.collectAsState()
    val mirrors by app.updateMirrors.mirrors.collectAsState()
    val mirrorScope = rememberCoroutineScope()
    LaunchedEffect(requestedConversation) {
        if (requestedConversation != null) {
            if (requestedConversation == "personal-main") nav.show(Route.Personal)
            else {
                app.chat.openConversation(requestedConversation)
                nav.reset()
            }
            onConversationOpened()
        }
    }
    LaunchedEffect(requestedCalls, requestedCallHistoryId) {
        if (requestedCalls) {
            focusedCallHistoryId = requestedCallHistoryId
            nav.push(Route.Calls)
            onCallsOpened()
        }
    }
    // \u53ea\u8d1f\u8d23\u628a\u7535\u8bdd\u9875\u6446\u5230\u6700\u4e0a\u9762;\u8bf7\u6c42\u7559\u5230\u7535\u8bdd\u9875\u771f\u7684\u6253\u5f00\u68c0\u67e5\u9875\u65f6\u624d\u6e05(onCallStandbyOpened)
    LaunchedEffect(requestedCallStandby) {
        if (requestedCallStandby) {
            focusedCallHistoryId = null
            nav.bringToTop(Route.Calls)
        }
    }
    LaunchedEffect(sharedDraft) {
        val draft = sharedDraft?.draft
        if (draft != null) {
            val accepted = app.chat.openSharedDraft(
                draft,
                inCurrentConversation = sharedDraft.inCurrentConversation,
                rejected = sharedDraft.rejected,
                overLimit = sharedDraft.overLimit,
            )
            if (accepted) nav.reset()
            onSharedDraftOpened(accepted, draft)
        }
    }
    // \u6d88\u8d39\u4efb\u52a1\u6216\u5185\u90e8\u901a\u77e5\u5165\u53e3\u63d0\u4ea4\u7684\u81ea\u8eab\u64cd\u4f5c\u8bf7\u6c42\u3002
    suspend fun openSelfFile(file: com.orbit.assistant.self.SelfFileRequest) {
        if (!AttachFiles.openSent(context, file.conversationId, file.path)) {
            Toast.makeText(context, R.string.self_file_failed, Toast.LENGTH_SHORT).show()
        }
    }
    fun openSelfUrl(url: String, newTab: Boolean = false, show: Boolean = true) {
        nav.push(Route.Browser)
        val browser = UserBrowser.of(context)
        val error = if (newTab) browser.openInNewTab(url, select = show) else browser.open(url)
        error?.let { Toast.makeText(context, R.string.self_browser_failed, Toast.LENGTH_SHORT).show() }
    }
    fun openSelfLogin(host: String) {
        nav.push(Route.Browser)
        UserBrowser.of(context).openFavorite(com.orbit.assistant.browser.FavoriteSite(host, loggedIn = false))
            ?.let { Toast.makeText(context, R.string.self_browser_failed, Toast.LENGTH_SHORT).show() }
    }
    // \u8bbe\u7f6e\u3001\u5173\u4e8e\u3001\u8bf4\u660e\u91cc\u7684\u7f51\u9875\u94fe\u63a5\u90fd\u8fdb\u5185\u7f6e\u6d4f\u89c8\u5668;\u8fd9\u6837\u6253\u5f00\u7684,\u9000\u5230\u5934\u5c31\u56de\u539f\u6765\u7684\u9875\u9762
    var browserReturn by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val open: (String) -> Boolean = { url -> browserReturn = true; openSelfUrl(url, newTab = true); true }
        InAppLinks.open = open
        onDispose { if (InAppLinks.open === open) InAppLinks.open = null }
    }
    val selfRequest by app.selfUi.request.collectAsState()
    LaunchedEffect(selfRequest?.id) {
        val r = selfRequest ?: return@LaunchedEffect
        when {
            r.url != null -> openSelfUrl(r.url, r.newTab, r.show)
            r.loginHost != null -> openSelfLogin(r.loginHost)
            r.file != null -> openSelfFile(r.file)
            r.screen != null -> nav.push(r.screen.route())
        }
        app.selfUi.consumed(r.id)
    }
    val release = remember { Build.VERSION.RELEASE }
    // \u7ed3\u679c\u5361\u7247\u4e0a\u70b9\u4e86\u300c\u770b\u770b\u300d:\u6253\u5f00\u6280\u80fd\u5206\u6bb5
    val memoryRuntime = remember { MemoryRuntime.of(context) }
    val phoneSetup = remember { PhoneServices.of(context).setupPrompt }
    val openMemory by memoryRuntime.openRequest.collectAsState()
    LaunchedEffect(openMemory) { if (openMemory != null) nav.push(Route.Memory) }
    LaunchedEffect(openTeach) {
        if (openTeach) {
            nav.push(Route.Teach)
            onTeachOpened()
        }
    }
    // \u7b2c\u4e00\u6b21\u6253\u5f00:\u6b22\u8fce → \u914d\u7f6e\u6a21\u578b → \u624b\u673a\u64cd\u4f5c;\u914d\u8fc7\u6a21\u578b\u7684\u8df3\u8fc7\u524d\u4e24\u6b65,\u624b\u673a\u64cd\u4f5c\u5df2\u5c31\u7eea\u6216\u770b\u8fc7\u5f15\u5bfc\u7684\u8df3\u8fc7\u6700\u540e\u4e00\u6b65
    val onboardingState = remember { OnboardingState(context) }
    fun onboardingInputs() = Onboarding.Inputs(
        hasMainModel = store.roles.value.hasMain,
        modelSetupDone = onboardingState.modelSetupDone(),
        phoneNeeded = status.builtinShell != BuiltinShellStatus.Running && status.sdkInt >= Prerequisites.MIN_SDK,
        phoneGuideSeen = phoneSetup.guideSeen(),
    )
    fun goOnboarding(step: OnboardingStep?) {
        onboarding = step
        when (step) {
            // \u4e0a\u624b\u7684\u6bcf\u4e00\u6b65\u90fd\u76f4\u63a5\u653e\u5728\u5bf9\u8bdd\u9875\u4e0a\u9762\u4e00\u5c42,\u505a\u5b8c\u56de\u5230\u5bf9\u8bdd\u9875
            OnboardingStep.Welcome -> nav.show(Route.Welcome)
            OnboardingStep.Model -> nav.show(Route.ModelSetup)
            OnboardingStep.Phone -> { setupRepair = false; nav.show(Route.PhoneSetup) }
            null -> nav.reset()
        }
    }
    LaunchedEffect(Unit) {
        if (explicitLaunch && onboarding == null && requestedConversation == null && nav.current != Route.Personal) {
            Onboarding.start(onboardingInputs())?.let(::goOnboarding)
        }
    }
    val phoneSetupNeed by phoneSetup.needed.collectAsState()
    // \u9875\u9762\u6709\u81ea\u5df1\u7684\u8fd4\u56de\u5904\u7406\u65f6(\u8bbe\u7f6e\u9875\u91cc\u7684\u5b50\u9875\u3001\u4fa7\u680f)\u7531\u5b83\u4eec\u5148\u63a5;\u8fd9\u91cc\u53ea\u7ba1\u9000\u56de\u4e0a\u4e00\u9875
    BackHandler(enabled = nav.canGoBack) { nav.back() }
    val back: () -> Unit = { nav.back() }
    // \u5404\u9875\u79bb\u5f00\u7ec4\u5408\u6811\u65f6\u4fdd\u7559\u5217\u8868\u4f4d\u7f6e\u548c\u8f93\u5165\u5185\u5bb9:\u8fd8\u5728\u8fd4\u56de\u6808\u91cc\u7684\u9875\u6309\u8fd4\u56de\u539f\u6837\u6062\u590d,\u51fa\u6808\u7684\u9875\u4e22\u6389\u3001\u4e0b\u6b21\u8fdb\u6765\u4ece\u5934\u5f00\u59cb;
    // \u5bf9\u8bdd\u9875\u548c\u4e2a\u4eba\u52a9\u7406\u662f\u6765\u56de\u5207\u7684\u6839\u9875\u9762,\u4e00\u76f4\u7559\u7740
    val screenStates = rememberPageStates(keep = { it == Route.Chat.name || it == Route.Personal.name })
    val sidebarPage = nav.current in setOf(Route.Chat, Route.Personal, Route.Plans, Route.Memory, Route.Browser)
    // \u901a\u8bdd\u9875\u4e0d\u5728\u6700\u4e0a\u9762\u65f6,\u9876\u4e0a\u4e00\u6761\u300c\u901a\u8bdd\u4e2d · \u56de\u5230\u901a\u8bdd\u300d;\u4e0b\u9762\u7684\u9875\u9762\u4ece\u5b83\u4e0b\u9762\u5f00\u59cb
    val liveCall = voiceCall.liveCall()
    val callBar = liveCall != null && nav.current != Route.VoiceCall
    Column(Modifier.fillMaxSize()) {
    if (callBar && liveCall != null) VoiceCallBar(liveCall) { nav.bringToTop(Route.VoiceCall) }
    Box(Modifier.weight(1f).fillMaxWidth().then(if (callBar) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
    AdaptiveWindow(navigation = sidebarPage) {
        val page: @Composable (() -> Unit) -> Unit = { openDrawer ->
    // \u5168\u5c40\u6362\u9875\u5957\u6ed1\u52a8\u63a8\u5165\u8fc7\u6e21;\u9875\u5185\u4e00\u5f8b\u7528 route \u4e0d\u7528 nav.current:\u8fc7\u6e21\u52a8\u753b\u671f\u95f4\u65e7\u9875\u8fd8\u5728\u6e32\u67d3,\u8bfb\u5b9e\u65f6\u72b6\u6001\u4f1a\u77ac\u95f4\u53d8\u8138
    NavSlide(nav.stack, depth = { it.size }, states = screenStates, pageKey = { it.last().name }) { stack ->
    val route = stack.last()
    when (route) {
        Route.PhoneSetup -> PhoneSetupScreen(status, setupRepair, onFix, onboarding = onboarding == OnboardingStep.Phone) {
            phoneSetup.markGuideSeen()
            if (onboarding == OnboardingStep.Phone) goOnboarding(null) else nav.back()
        }
        Route.Welcome -> WelcomeScreen { goOnboarding(OnboardingStep.Model) }
        Route.ModelSetup -> {
            val inOnboarding = onboarding == OnboardingStep.Model
            ModelSetupScreen(
                store, onboarding = inOnboarding,
                onBack = { if (inOnboarding) goOnboarding(OnboardingStep.Welcome) else nav.back() },
                onDone = {
                    if (inOnboarding) {
                        onboardingState.markModelSetupDone()
                        goOnboarding(Onboarding.next(OnboardingStep.Model, onboardingInputs()))
                    } else nav.back()
                },
            )
        }
        Route.Chat, Route.Personal -> {
            // \u5bf9\u8bdd\u9875\u91cd\u65b0\u770b\u5f97\u89c1(\u56de\u5230\u524d\u53f0\u3001\u4ece\u522b\u7684\u9875\u9762\u56de\u6765):\u8865\u4e0a\u522b\u5904\u5b58\u8fdb\u6765\u7684\u8f6e\u6b21,\u63a5\u4e0a\u522b\u5904\u5f00\u59cb\u7684\u4efb\u52a1
            LifecycleStartEffect(Unit) {
                app.chat.refresh()
                onStopOrDispose {}
            }
            // \u804a\u5929\u9875\u770b\u5f97\u89c1\u65f6,\u524d\u53f0\u7684\u6c47\u62a5\u8bf4\u5728\u5bf9\u8bdd\u91cc;\u79bb\u5f00\u6216\u9000\u5230\u540e\u53f0\u5c31\u4ea4\u56de\u515c\u5e95(\u901a\u77e5)
            LifecycleStartEffect(route) {
                app.chat.pageShown(route == Route.Chat)
                onStopOrDispose { app.chat.pageShown(false) }
            }
            Box(Modifier.fillMaxSize()) {
                    val readyRelease = readyUpdate?.takeIf { autoUpdate && it.apkUrl == updateState.update?.apkUrl }
                    val updateBackdrop = if (readyRelease != null) rememberGlassBackdrop() else null
                    Box(Modifier.fillMaxSize().glassSource(updateBackdrop)) {
                        if (route == Route.Personal) PersonalAgentScreen(
                            runtime = app.personal,
                            voice = app.voice,
                            onOpenDrawer = openDrawer,
                            onOpenTask = { id -> app.chat.openPersonalTask(id); nav.reset() },
                            memoryRuntime = memoryRuntime,
                            onModels = { nav.push(Route.Models) },
                            onPickSpeech = { nav.push(Route.SpeechModel) },
                        ) else ChatScreen(
                            vm = app.chat,
                            check = check,
                            frames = app.taskState.frames,
                            webOpen = app.tasks.webScreenOpen,
                            pipInput = app.taskState.pipInput,
                            screens = remember(app) { app.taskState.screenConversations(app.appScope) },
                            pipSoundOn = app.taskState.pipSoundOn,
                            pipOperateEnabled = FeatureFlags.get(context).pipOperate(),
                            reduceMotion = OrbitTheme.reduceMotion,
                            onOpenDrawer = openDrawer,
                            openSettings = { nav.push(Route.Settings) },
                            openUsage = { nav.push(Route.Usage) },
                            onOpenBrowser = { nav.push(Route.Browser) },
                            openRun = { runId = it; nav.push(Route.Run) },
                            phoneSetupNeed = (if (status.builtinShell != BuiltinShellStatus.Running) phoneSetupNeed else null),
                            openPhoneSetup = { onFix(Fix.OpenPhoneSetup) },
                            voice = app.voice,
                            openSpeechModel = { nav.push(Route.SpeechModel) },
                            onOpenTeach = { hint ->
                                app.teach.prefill(hint)
                                nav.push(Route.Teach)
                            },
                            // \u5165\u53e3\u5e38\u9a7b:\u6ca1\u914d\u51ed\u636e/\u534f\u8bae\u4e0d\u517c\u5bb9\u65f6\u8fdb\u7684\u662f\u95e8\u7981\u9875(\u8bf4\u660e + \u53bb\u914d\u7f6e),\u4e0d\u9759\u9ed8\u6d88\u5931
                            onVoiceCall = { localVoiceCall++ },
                            openDeskRun = { id, phase ->
                                voiceCallScope.launch {
                                    val live = app.taskState.runs.value.firstOrNull { it.conversationId == id }?.runId?.value
                                    val run = withContext(Dispatchers.IO) {
                                        com.orbit.assistant.voicecall.VoiceCallTaskLink.runFor(phase, live) { ConversationStore.shared(context).turns(id) }
                                    }
                                    if (run == null) app.chat.openConversation(id) else { runId = run; nav.push(Route.Run) }
                                }
                            },
                            openCallSettings = { nav.push(Route.CallMode) },
                        )
                    }
                    var installUpdate by remember { mutableStateOf<ReleaseInfo?>(null) }
                    readyRelease?.let { release ->
                        UpdateReadyCapsule(
                            release,
                            onInstall = {
                                installUpdate = release
                                app.automaticUpdates.dismiss(release)
                            },
                            onTimeout = { app.automaticUpdates.dismiss(release) },
                            onDisable = { app.automaticUpdates.setEnabled(false) },
                            backdrop = updateBackdrop,
                            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 54.dp),
                        )
                    }
                    installUpdate?.let { release ->
                        UpdateSheet(release, BuildConfig.VERSION_NAME, BuildConfig.BETA,
                            onOpenUrl = { openInBrowser(context, it) }, onDismiss = { installUpdate = null })
                    }
                }
        }
        Route.Settings -> {
            val autonomous by app.approvals.autonomous.collectAsState()
            // \u8bbe\u7f6e\u7528\u7b80\u7ea6\u5217\u8868:\u6d45\u7070\u9875\u9762\u3001\u7eaf\u767d\u5206\u7ec4\u3001\u56fe\u6807\u4e0d\u57ab\u5e95\u5757
            com.orbit.assistant.ui.components.PlainListTheme { SettingsScreen(store, status, release, onFix, onBack = back, onOpenMemory = { nav.push(Route.Memory) },
                onOpenModels = { nav.push(Route.Models) },
                onOpenBrowser = { nav.push(Route.Browser) },
                onOpenFiles = { filesFromDrawer = false; filesConversation = app.chat.ui.value.conversationId; nav.push(Route.Files) },
                onOpenPersonal = { nav.show(Route.Personal) },
                onOpenPlans = { nav.push(Route.Plans) },
                onOpenPersonas = if (personasOn) ({ nav.push(Route.Persona) }) else null,
                autonomous = autonomous, onAutonomous = app.approvalControl::setAutonomous,
                updateVersion = updateState.update?.version, onOpenAbout = { nav.push(Route.About) },
                onOpenUsage = { nav.push(Route.Usage) },
                onOpenOrbitSystems = { nav.push(Route.OrbitSystems) },
                onOpenVoiceCatalog = { nav.push(Route.VoiceServices) },
                mcpServers = app.mcpServers,
                openPhoneOps = openPhoneOps, onPhoneOpsOpened = { openPhoneOps = false },
                openPause = openPause, onPauseOpened = { openPause = false }) }
        }
        // \u8bbe\u7f6e\u91cc\u70b9\u8fdb\u53bb\u7684\u72ec\u7acb\u9875\u9762\u540c\u6837\u7528\u7b80\u7ea6\u5217\u8868\u6837\u5f0f
        Route.Models -> com.orbit.assistant.ui.components.PlainListTheme { ModelsScreen(store, onBack = back, onOpenSpeech = { nav.push(Route.SpeechModel) }, onOpenVoice = { nav.push(Route.VoiceModel) }, onOpenImage = { nav.push(Route.ImageModel) }, onOpenVideo = { nav.push(Route.VideoModel) }, onOpenUsage = { nav.push(Route.Usage) }, onOpenVoiceCatalog = { nav.push(Route.VoiceServices) }, onOpenCallMode = { nav.push(Route.CallMode) }) }
        Route.VoiceModel -> com.orbit.assistant.ui.components.PlainListTheme { VoiceModelScreen(store, onBack = back, onOpenServices = { nav.push(Route.VoiceServices) }) }
        Route.VoiceCall -> VoiceCallScreen(voiceCall, onGone = { nav.leave(Route.VoiceCall) })
        Route.CallMode -> com.orbit.assistant.ui.components.PlainListTheme { CallModeScreen(onBack = back, onOpenStt = { nav.push(Route.SpeechModel) }, onOpenTts = { nav.push(Route.VoiceModel) }, onOpenRealtime = { nav.push(Route.RealtimeVoice) }) }
        Route.RealtimeVoice -> com.orbit.assistant.ui.components.PlainListTheme { RealtimeVoiceScreen(store, onBack = back, onOpenCalls = { nav.push(Route.Calls) }, onOpenServices = { nav.push(Route.VoiceServices) }) }
        Route.VoiceServices -> com.orbit.assistant.ui.components.PlainListTheme { VoiceServicesScreen(store, onBack = back, onOpenCustom = { nav.push(Route.VoiceCatalog) }) }
        Route.VoiceCatalog -> com.orbit.assistant.ui.components.PlainListTheme { VoiceCatalogScreen(com.orbit.assistant.voice.model.VoiceModelEnvironment.get(context), onBack = back) }
        Route.ImageModel -> com.orbit.assistant.ui.components.PlainListTheme { ImageModelScreen(store, onBack = back) }
        Route.VideoModel -> com.orbit.assistant.ui.components.PlainListTheme { VideoModelScreen(store, onBack = back) }
        Route.Persona -> com.orbit.assistant.ui.components.PlainListTheme { if (personasOn) PersonaScreen(app.personas, onBack = back) else LaunchedEffect(Unit) { nav.back() } }
        Route.Usage -> com.orbit.assistant.ui.components.PlainListTheme { UsageScreen(app.usage, store, onBack = back) }
        Route.SpeechModel -> com.orbit.assistant.ui.components.PlainListTheme { SpeechModelScreen(store, onBack = back, onOpenServices = { nav.push(Route.VoiceServices) }) }
        Route.OrbitSystems -> com.orbit.assistant.ui.components.PlainListTheme { OrbitSystemsScreen(onBack = back) }
        Route.About -> com.orbit.assistant.ui.components.PlainListTheme { AboutScreen(
            versionName = BuildConfig.VERSION_NAME, build = BuildConfig.GIT_HASH, beta = BuildConfig.BETA,
            update = updateState,
            issueUrl = remember {
                OrbitLinks.issueUrl(
                    OrbitLinks.Device(
                        Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
                        BuildConfig.VERSION_NAME, BuildConfig.GIT_HASH,
                    ),
                )
            },
            onCheck = app.updates::checkInBackground,
            autoUpdate = autoUpdate,
            onAutoUpdate = app.automaticUpdates::setEnabled,
            mirrorEnabled = mirrorEnabled,
            mirrorCount = mirrors.size,
            onMirrorEnabled = { on ->
                mirrorScope.launch {
                    val error = withContext(Dispatchers.IO) { app.updateMirrors.setEnabled(on) }
                    if (error != null) Toast.makeText(context, R.string.about_mirrors_save_failed, Toast.LENGTH_SHORT).show()
                }
            },
            onOpenMirrors = { nav.push(Route.UpdateMirrors) },
            onOpenUrl = { openInBrowser(context, it) },
            onBack = back,
            diagnostics = {
                Diagnostics.render(DiagnosticsCollector.collect(context, status))
            },
        ) }
        Route.UpdateMirrors -> com.orbit.assistant.ui.components.PlainListTheme { UpdateMirrorsScreen(app.updateMirrors, onBack = back) }
        Route.Browser -> com.orbit.assistant.ui.components.PlainListTheme { BrowserScreen(remember { UserBrowser.of(context) }, onBack = { browserReturn = false; back() }, returnOnClose = browserReturn) }
        Route.Files -> com.orbit.assistant.ui.components.PlainListTheme { FileLibraryScreen(app.chat, filesConversation, filesFromDrawer, onBack = back, onAdded = { id ->
            app.chat.openConversation(id)
            val opened = app.chat.ui.value.conversationId == id
            if (opened) nav.reset()
            opened
        }, onOpenSource = { id, target ->
            app.chat.openConversationAt(id, target)
            val opened = app.chat.ui.value.conversationId == id
            if (opened) nav.reset()
            opened
        }) }
        Route.Memory -> com.orbit.assistant.ui.components.PlainListTheme {
            val registry = remember { WebSites.registry(context) }
            val sites by registry.entries.collectAsState()
            val webSites = WebSitesState(
                sites = sites,
                onOpenLogin = { WebHandover.showLogin(context, it) },
                onLogout = { WebSites.login(context).logout(it) },
                onLogoutAll = { WebSites.logoutAll(context) },
            )
            val routeStore = remember { FileRouteStore.shared(context) }
            var routeCount by remember { mutableStateOf<Int?>(null) }
            // \u7b2c\u4e00\u6b21\u53d6\u8bb0\u5fc6\u8981\u8bfb\u76d8\u89e3\u5bc6,\u653e\u5230\u540e\u53f0\u7ebf\u7a0b;\u9875\u9762\u7684\u534f\u7a0b\u8ddf\u7740\u8fd9\u4e00\u5c4f\u8d70
            val vmScope = rememberCoroutineScope()
            LaunchedEffect(Unit) { routeCount = withContext(Dispatchers.IO) { runCatching { routeStore.count() }.getOrNull() } }
            val vm by produceState<MemoryViewModel?>(null) {
                value = withContext(Dispatchers.IO) {
                    val bundled = GuideCatalog.loadBundled()
                    MemoryViewModel(
                        memoryRuntime.store(), memoryRuntime.settings(), memoryRuntime.skills(),
                        vmScope, memoryRuntime.file().brokenNotice,
                        wipe = { memoryRuntime.scope.launch(Dispatchers.IO) { memoryRuntime.wipeAll() } },
                        onForgotten = { id -> memoryRuntime.scope.launch(Dispatchers.IO) { memoryRuntime.stripMemory(setOf(id)) } },
                        runnableScripts = bundled.runnableScripts(),
                        appDrafts = memoryRuntime.appKnowledge(),
                        builtinSkillNames = bundled.items.map { it.name }.toSet(),
                        onSkillRetired = { app.teach.forget(it) },
                    )
                }
            }
            vm?.let { m ->
                // \u4ece\u7ed3\u679c\u5361\u7247\u7684\u300c\u770b\u770b\u300d\u8fdb\u6765:\u76f4\u63a5\u770b\u6280\u80fd\u5206\u6bb5
                LaunchedEffect(m) {
                    val open = memoryRuntime.openRequest.value
                    if (open != null) m.select(if (open.draftId != null) Segment.Pending else Segment.Skills)
                }
                MemoryDataScreen(
                    m, webSites, routeCount,
                    onClearRoutes = {
                        vmScope.launch { routeCount = withContext(Dispatchers.IO) { routeStore.clear(); routeStore.count() } }
                    },
                    onBack = { memoryRuntime.requestOpen(null); nav.back() },
                )
            }
        }
        Route.Run -> {
            val id = runId
            val vm = remember(id) { id?.let { RunTimelineViewModel(
                    RunStore(context), it, resolveMemory = app.chat::usedMemoryTexts,
                    alive = { run -> app.taskState.runs.value.any { r -> r.runId.value == run } },
                ) } }
            if (vm != null) RunTimelineScreen(vm, back) else LaunchedEffect(Unit) { nav.back() }
        }
        Route.Report, Route.Playback -> {
            val id = reportRunId
            val vm = remember(id) { id?.let { TaskReportViewModel(RunStore(context), it) } }
            if (vm == null) LaunchedEffect(Unit) { nav.back() }
            else if (route == Route.Report) TaskReportScreen(vm, back,
                onReplay = { playbackScreenshotId = it; nav.push(Route.Playback) },
                onTimeline = { runId = id; nav.push(Route.Run) })
            else TaskPlaybackScreen(vm, playbackScreenshotId, back)
        }
        Route.Source -> {
            val vm = remember(sourceRunId, sourceLegacyText) {
                SourceViewModel(RunStore(context), sourceRunId, sourceLegacyText) { ConfirmationNotifier.appLabel(context, it) }
            }
            SourceScreen(vm, back)
        }
        Route.Plans -> com.orbit.assistant.ui.components.PlainListTheme { PlansScreen(context, onBack = back, onOpenConversation = {
            app.chat.openConversation(it)
            nav.reset()
        }) }
        Route.Teach -> TeachScreen(
            app.teach,
            onBack = { nav.back() },
        )
        Route.Screens -> ScreensScreen(app.taskState, onBack = back, onOpenConversation = {
            app.chat.openConversation(it)
            nav.reset()
        })
        Route.Calls -> CallSettingsScreen(app.calls, onBack = back, initialHistoryCallId = focusedCallHistoryId,
            openStandbyChecklist = requestedCallStandby, onStandbyChecklistOpened = onCallStandbyOpened,
            onOpenVoiceCatalog = { nav.push(Route.VoiceServices) })
    }
    }
        }
        val permanent = LocalAdaptiveLayout.current.hasNavigation
        if (nav.current == Route.Chat || nav.current == Route.Personal || (permanent && sidebarPage)) {
            fun openFromSidebar(route: Route) {
                if (permanent && nav.current != Route.Chat && nav.current != Route.Personal) nav.reset()
                nav.pushFromDrawer(route)
            }
            ChatWithDrawer(
                vm = app.chat,
                check = check,
                reduceMotion = OrbitTheme.reduceMotion,
                conversations = { ConversationStore.shared(context).list(includeArchived = true) },
                conversationChanges = ConversationStore.shared(context).changes,
                conversationTitle = { ConversationStore.shared(context).title(it) },
                search = ConversationStore.shared(context).search,
                onSettings = { openFromSidebar(Route.Settings) },
                onScreens = { openFromSidebar(Route.Screens) },
                onAbout = { openFromSidebar(Route.About) },
                updateAvailable = AboutCopy.drawerDot(updateState),
                reopen = nav.reopenDrawer,
                onReopened = nav::drawerReopened,
                onRegularChat = nav::reset,
                resetKey = nav.resetSerial,
                onPersonal = { nav.show(Route.Personal) },
                onPlans = { openFromSidebar(Route.Plans) },
                onMemory = { openFromSidebar(Route.Memory) },
                onBrowser = { openFromSidebar(Route.Browser) },
                onTeach = { app.teach.prefill(""); openFromSidebar(Route.Teach) },
                onCalls = { openFromSidebar(Route.Calls) },
                frames = if (nav.current == Route.Chat) app.taskState.frames else null,
                operationRun = app.taskState::run,
                chatActive = nav.current == Route.Chat || nav.current == Route.Personal,
                content = page,
            )
        } else page({})
    }
    }
    }

    // \u901a\u8bdd\u7684\u5bbf\u4e3b\u5728\u5bfc\u822a\u5916\u9762:\u901a\u8bdd\u9875\u662f\u9875\u9762\u6808\u91cc\u7684\u4e00\u9875,\u79bb\u5f00\u5b83\u901a\u8bdd\u63a5\u7740\u901a(\u670d\u52a1\u4fdd\u6d3b),\u968f\u65f6\u80fd\u56de\u53bb
    VoiceCallHost(voiceCall, voiceCallSignal + localVoiceCall, showPage = { nav.bringToTop(Route.VoiceCall) }, hidePage = { nav.leave(Route.VoiceCall) }, onGoConfigure = { gate ->
        // \u6807\u51c6\u901a\u8bdd\u7f3a\u7684\u662f\u542c\u548c\u8bf4\u7684\u6a21\u578b,\u53bb\u300c\u901a\u8bdd\u65b9\u5f0f\u300d;\u5b9e\u65f6\u901a\u8bdd\u7f3a\u51ed\u636e,\u53bb\u7535\u8bdd\u9875\u7684\u8bed\u97f3\u8bbe\u7f6e
        nav.push(if (gate == com.orbit.assistant.voicecall.ui.VoiceCallGateStage.NeedListenSpeak) Route.CallMode else Route.Calls)
    })

    var showLanguagePrompt by rememberSaveable { mutableStateOf(!AppLanguage.hasPrompted(context)) }
    if (showLanguagePrompt && explicitLaunch && onboarding == null) {
        LanguagePromptDialog(
            initial = AppLanguage.current(context),
            onConfirm = { lang ->
                showLanguagePrompt = false
                AppLanguage.markPrompted(context)
                AppLanguage.set(context, lang)
            },
            onDismiss = {
                showLanguagePrompt = false
                AppLanguage.markPrompted(context)
            },
        )
    }
}

/** \u81ea\u8eab\u5de5\u5177\u80fd\u6253\u5f00\u7684 Orbit \u9876\u5c42\u9875;\u53ea\u7ed9\u8fd9\u51e0\u9875,\u4e0d\u7ed9\u6743\u9650/root/\u5f00\u53d1\u8005\u5b50\u9875\u3002 */
private fun com.orbit.assistant.core.self.SelfScreen.route(): Route = when (this) {
    com.orbit.assistant.core.self.SelfScreen.Chat -> Route.Chat
    com.orbit.assistant.core.self.SelfScreen.Settings -> Route.Settings
    com.orbit.assistant.core.self.SelfScreen.Memory -> Route.Memory
    com.orbit.assistant.core.self.SelfScreen.Plans -> Route.Plans
    com.orbit.assistant.core.self.SelfScreen.Browser -> Route.Browser
    com.orbit.assistant.core.self.SelfScreen.Models -> Route.Models
    com.orbit.assistant.core.self.SelfScreen.Usage -> Route.Usage
    com.orbit.assistant.core.self.SelfScreen.Screens -> Route.Screens
    com.orbit.assistant.core.self.SelfScreen.About -> Route.About
}
