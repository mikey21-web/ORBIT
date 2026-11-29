package com.orbit.assistant.voicecall.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.orbit.assistant.R
import com.orbit.assistant.calls.CallRealtimeSession
import com.orbit.assistant.calls.CallVoiceProfile
import com.orbit.assistant.calls.CallVoiceProtocol
import com.orbit.assistant.calls.VolcRealtimeClient
import com.orbit.assistant.calls.VolcRealtimeConfig
import com.orbit.assistant.calls.VolcRealtimeCredentials
import com.orbit.assistant.calls.VolcRealtimeException
import com.orbit.assistant.core.agent.Turn as ChatTurn
import com.orbit.assistant.core.frontdesk.DeskPersona
import com.orbit.assistant.core.frontdesk.DeskPrompt
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskToolSet
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.frontdesk.LlmBrain
import com.orbit.assistant.core.frontdesk.opening
import com.orbit.assistant.frontdesk.DeskRegistry
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.browser.ui.findActivity
import com.orbit.assistant.voice.cascade.CallUse
import com.orbit.assistant.voice.cascade.CascadeEngine
import com.orbit.assistant.voice.model.CallEngine
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceModelError
import com.orbit.assistant.voicecall.AndroidVoiceCallAudio
import com.orbit.assistant.voicecall.EndReason
import com.orbit.assistant.voicecall.VoiceCallAudioRoute
import com.orbit.assistant.voicecall.VoiceCallFeed
import com.orbit.assistant.voicecall.ECHO_WINDOW_CAPACITY_CHARS
import com.orbit.assistant.voicecall.RingBuffer
import com.orbit.assistant.voicecall.VoiceCallRequest
import com.orbit.assistant.voicecall.VoiceCallSession
import com.orbit.assistant.voicecall.VOICECALL_IDLE_CUE
import com.orbit.assistant.voicecall.VoiceCallState
import com.orbit.assistant.voicecall.VoiceCallTranscript
import com.orbit.assistant.voicecall.VoiceDeskBridge
import com.orbit.assistant.voicecall.deskReportSpeech
import com.orbit.assistant.voicecall.typedDeskResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import android.graphics.Bitmap
import com.orbit.assistant.voicecall.VoiceCallTaskLink
import com.orbit.assistant.voicecall.VoiceCallConversation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

/**
 * \u4e00\u901a\u901a\u8bdd\u7684\u9875\u9762\u4fa7\u6301\u6709\u7269:\u4f1a\u8bdd\u3001\u524d\u53f0\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u529e([busy])\u3001\u514d\u63d0\u3001\u8f6c\u5199\u3001\u4e0a\u5c4f\u7684\u5bf9\u8bdd\u6d41,\u4ee5\u53ca\u9875\u9762\u6b64\u523b\u663e\u4e0d\u663e;
 * [screens] \u662f\u6b64\u523b\u6709\u865a\u62df\u5c4f(\u6216\u7f51\u9875)\u7684\u4efb\u52a1\u4f1a\u8bdd,\u4efb\u52a1\u5361\u4e0a\u636e\u6b64\u663e\u793a\u300c\u770b\u753b\u9762\u300d;[frames] \u6309\u4efb\u52a1\u7ed9\u51fa\u90a3\u5757\u5c4f\u7684\u5b9e\u65f6\u753b\u9762\u3002
 */
@Stable
class VoiceCallHolder(
    val session: VoiceCallSession,
    val busy: StateFlow<Boolean>,
    val audioRoute: VoiceCallAudioRoute,
    val transcript: VoiceCallTranscript,
    val feed: VoiceCallFeed,
    val screens: StateFlow<Set<String>> = MutableStateFlow(emptySet()),
    val frames: (String) -> StateFlow<Bitmap?>? = { null },
    /** \u8fd9\u4e00\u901a\u63a5\u7740\u7684\u4f1a\u8bdd:\u901a\u8bdd\u8bb0\u5f55\u3001\u8df3\u56de\u804a\u5929\u90fd\u6309\u5b83\u3002 */
    val conversationId: String = "",
) {
    /** \u8fd9\u4e00\u901a\u7684\u7f16\u53f7(\u901a\u8bdd\u8bb0\u5f55\u91cc\u7684\u90a3\u6761)\u3002 */
    val callId: String get() = transcript.callId

    /** \u901a\u8bdd\u9875\u4e0a\u6b63\u5728\u770b\u54ea\u4ef6\u4efb\u52a1\u7684\u753b\u9762(\u4efb\u52a1\u4f1a\u8bdd\u7f16\u53f7);\u6536\u8d77\u518d\u4eae\u56de\u6765\u8fd8\u63a5\u7740\u770b\u3002 */
    var watching by mutableStateOf<String?>(null)
}

/** \u901a\u8bdd\u9875\u6b64\u523b\u5728\u54ea\u4e2a\u9636\u6bb5:\u95e8\u7981(\u8fd8\u6ca1\u901a\u8bdd)\u6216\u901a\u8bdd\u4e2d\u3002 */
sealed interface VoiceCallStage {
    data class Gate(val stage: VoiceCallGateStage) : VoiceCallStage
    data class InCall(val call: VoiceCallHolder) : VoiceCallStage
}

/**
 * \u901a\u8bdd\u9875\u7684\u88c5\u914d\u4e0e\u72b6\u6001\u63a7\u5236\u3002\u751f\u4ea7\u4f9d\u8d56\u5168\u90e8\u6ce8\u5165([deps]);\u4e00\u901a\u7535\u8bdd\u4ece [start] \u5f00\u59cb:
 * \u7f3a\u51ed\u636e/\u7f3a\u6743\u9650\u5148\u8fdb\u95e8\u7981,\u9f50\u4e86\u624d\u5efa\u4f1a\u8bdd\u3002\u901a\u8bdd\u63a5\u7740\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0:\u6a21\u578b\u8c03\u7684\u524d\u53f0\u5de5\u5177\u7531 [VoiceDeskBridge] \u6267\u884c,
 * \u4e00\u5f8b\u5728\u901a\u8bdd\u534f\u7a0b\u57df\u91cc launch,\u4e0d\u5728\u4f1a\u8bdd\u4e8b\u4ef6\u5faa\u73af\u91cc\u7b49;\u540e\u53f0\u4efb\u52a1\u7684\u6c47\u62a5\u7531\u524d\u53f0\u4ea4\u56de\u901a\u8bdd\u8bf4\u51fa\u6765\u3002
 */
@Stable
class VoiceCallController(
    internal val deps: VoiceCallDeps,
    private val micGranted: () -> Boolean,
    private val micPermanentlyDenied: () -> Boolean,
    private val markMicDenied: () -> Unit,
) {
    var stage by mutableStateOf<VoiceCallStage?>(null)
        private set

    /** \u628a\u901a\u8bdd\u9875\u6446\u5230\u6700\u4e0a\u9762(\u5b83\u5728\u9875\u9762\u6808\u91cc\u5c31\u9000\u56de\u5230\u5b83,\u4e0d\u5728\u5c31\u538b\u8fdb\u53bb);\u5bbf\u4e3b\u63a5\u5bfc\u822a\u3002 */
    var showPage: () -> Unit = {}
    /** \u901a\u8bdd\u9875\u79bb\u5f00\u9875\u9762\u6808(\u5b83\u5728\u6700\u4e0a\u9762\u65f6\u9000\u4e00\u9875);\u5bbf\u4e3b\u63a5\u5bfc\u822a\u3002 */
    var hidePage: () -> Unit = {}

    /** \u6709\u4e00\u901a\u6ca1\u7ed3\u675f\u7684\u901a\u8bdd(\u5728\u901a\u3001\u5728\u8fde\u3001\u51fa\u9519\u7b49\u91cd\u8bd5\u90fd\u7b97):\u5176\u4ed6\u9875\u9762\u9876\u4e0a\u636e\u6b64\u663e\u793a\u300c\u901a\u8bdd\u4e2d · \u56de\u5230\u901a\u8bdd\u300d\u3002 */
    val live: VoiceCallHolder?
        get() = (stage as? VoiceCallStage.InCall)?.call?.takeIf { it.session.state.value !is VoiceCallState.Ended }

    @Volatile private var currentRealtime: CallRealtimeSession? = null
    private var callScope: CoroutineScope? = null

    /** After migration both entry points resolve the active model through this one controller. */
    private val realtime = VoiceModelEnvironment.get(deps.context).realtime
    private val cascade = CascadeEngine(deps.context)

    /** Standard calls (listen → think → speak) need no realtime model; their gate is the cascade's readiness. */
    private fun standard(): Boolean = realtime.migrated && cascade.engine(CallUse.InApp) == CallEngine.Standard

    /** The active realtime profile; legacy reads the profile store, migrated reads the catalog. */
    private fun activeProfile(): CallVoiceProfile? {
        if (!realtime.migrated) return deps.profile()
        val ref = realtime.current() ?: return null
        return runCatching { realtime.profile(ref) }.getOrNull()
    }

    private fun activeCredentials(profile: CallVoiceProfile): VolcRealtimeCredentials? =
        if (realtime.migrated) runCatching { realtime.credentials() }.getOrNull()
        else deps.credentials(profile.id)

    /** \u62c6\u6389\u5f53\u524d\u901a\u8bdd\u7684\u534f\u7a0b\u57df(\u6362\u65b0\u4e00\u901a\u3001\u6536\u8d77\u7ec8\u6001\u901a\u8bdd\u3001\u5bbf\u4e3b\u79bb\u5f00\u65f6);\u4f1a\u8bdd\u81ea\u8eab\u5df2\u662f\u7ec8\u6001\u6216\u4f1a\u88ab\u8c03\u7528\u65b9\u5148\u843d\u7ec8\u6001\u3002 */
    private fun cancelCallScope() {
        callScope?.cancel()
        callScope = null
        currentRealtime = null
    }

    /** \u5165\u53e3(\u542c\u7b52\u6309\u94ae/\u80f6\u56ca\u83dc\u5355/\u76f4\u5f00 extra):\u6d3b\u7684\u901a\u8bdd\u53ea\u91cd\u65b0\u4eae\u51fa,\u7ec8\u6001\u7684\u6362\u65b0\u4e00\u901a\u3002 */
    fun start() {
        val current = stage
        if (current is VoiceCallStage.InCall && current.call.session.state.value !is VoiceCallState.Ended) {
            showPage()
            return
        }
        if (standard()) {
            if (cascade.blocker(CallUse.InApp) != null) {
                stage = VoiceCallStage.Gate(VoiceCallGateStage.NeedListenSpeak)
                return
            }
            when {
                micGranted() -> openCall()
                micPermanentlyDenied() -> stage = VoiceCallStage.Gate(VoiceCallGateStage.PermissionDenied)
                else -> stage = VoiceCallStage.Gate(VoiceCallGateStage.NeedPermission)
            }
            return
        }
        val profile = activeProfile()
        if (profile == null) {
            stage = VoiceCallStage.Gate(VoiceCallGateStage.NeedCredentials)
            return
        }
        // \u5e94\u7528\u5185\u901a\u8bdd\u53ea\u7528\u53cc\u5411\u5b9e\u65f6\u8bed\u97f3\u534f\u8bae:\u522b\u7684\u534f\u8bae\u8fdb\u4e0d\u53bb,\u4e5f\u4e0d\u9759\u9ed8\u5931\u8d25,\u95e8\u7981\u9875\u8bf4\u660e\u5e76\u5f15\u5230\u914d\u7f6e
        if (profile.protocol != CallVoiceProtocol.VOLC_DUPLEX) {
            stage = VoiceCallStage.Gate(VoiceCallGateStage.UnsupportedProtocol)
            return
        }
        if (!profile.credentialsConfigured || activeCredentials(profile) == null) {
            stage = VoiceCallStage.Gate(VoiceCallGateStage.NeedCredentials)
            return
        }
        when {
            micGranted() -> openCall()
            micPermanentlyDenied() -> stage = VoiceCallStage.Gate(VoiceCallGateStage.PermissionDenied)
            else -> stage = VoiceCallStage.Gate(VoiceCallGateStage.NeedPermission)
        }
    }

    /** \u7cfb\u7edf\u6743\u9650\u6846\u7684\u7ed3\u679c:\u7ed9\u4e86\u76f4\u63a5\u5f00;\u6ca1\u7ed9\u4e14\u4e0d\u518d\u8be2\u95ee,\u6362\u300c\u53bb\u8bbe\u7f6e\u300d\u3002 */
    fun onPermissionResult(granted: Boolean) {
        if (granted) {
            openCall()
        } else {
            markMicDenied()
            stage = VoiceCallStage.Gate(
                if (micPermanentlyDenied()) VoiceCallGateStage.PermissionDenied else VoiceCallGateStage.NeedPermission,
            )
        }
    }

    /** \u56de\u5230\u524d\u53f0\u65f6\u91cd\u67e5:\u5728\u8bbe\u7f6e\u91cc\u5f00\u4e86\u6743\u9650\u5c31\u76f4\u63a5\u5f00\u3002 */
    fun onResume() {
        val current = stage
        if (current is VoiceCallStage.Gate && (current.stage == VoiceCallGateStage.NeedPermission || current.stage == VoiceCallGateStage.PermissionDenied) && micGranted()) openCall()
    }

    /** \u6536\u8d77:\u901a\u8bdd\u9875\u9000\u51fa\u9875\u9762\u6808\u3002\u901a\u8bdd\u8fd8\u6d3b\u7740\u5c31\u63a5\u7740\u901a(\u524d\u53f0\u670d\u52a1\u4fdd\u6d3b);\u5931\u8d25\u4e0d\u91cd\u8bd5\u7684\u843d Ended \u6536\u573a;\u5df2\u7ed3\u675f\u7684\u76f4\u63a5\u62c6\u6389\u3002 */
    fun collapse() {
        when (val current = stage) {
            is VoiceCallStage.Gate -> stage = null
            is VoiceCallStage.InCall -> {
                hidePage()
                when (current.call.session.state.value) {
                    is VoiceCallState.Ended -> {
                        stage = null
                        cancelCallScope()
                    }
                    is VoiceCallState.Failed -> {
                        // \u5931\u8d25\u4e0d\u91cd\u8bd5\u76f4\u63a5\u6536\u8d77:\u843d\u7ec8\u6001\u6536\u573a\u540e\u628a\u9875\u9762\u4e00\u5e76\u62c6\u6389(\u53ea end \u4e0d\u6536\u9875,\u7528\u6237\u5f97\u518d\u70b9\u4e00\u6b21)
                        current.call.session.end(EndReason.Hangup)
                        stage = null
                        cancelCallScope()
                    }
                    else -> Unit
                }
            }
            null -> Unit
        }
    }

    /**
     * \u70b9\u4e86\u901a\u8bdd\u9875\u4e0a\u7684\u4efb\u52a1\u5361:\u901a\u8bdd\u63a5\u7740\u901a,\u5728\u901a\u8bdd\u9875\u4e0a\u9762\u6253\u5f00\u90a3\u4ef6\u4efb\u52a1\u7684\u300c\u8fd0\u884c\u8fc7\u7a0b\u300d,\u4ece\u90a3\u91cc\u8fd4\u56de\u5c31\u56de\u5230\u901a\u8bdd\u9875;
     * \u8fd8\u6ca1\u5f00\u8dd1(\u6392\u961f\u4e2d)\u3001\u627e\u4e0d\u5230\u8fd0\u884c\u7684,\u9000\u56de\u6253\u5f00\u90a3\u4ef6\u4efb\u52a1\u7684\u4f1a\u8bdd\u3002
     */
    fun openTask(taskId: String, phase: DeskTaskPhase) {
        val run = VoiceCallTaskLink.runFor(phase, deps.liveRun(taskId)) { deps.turns(taskId) }
        if (run == null) deps.openConversation(taskId) else deps.openRun(run)
    }

    /** \u5bbf\u4e3b\u8981\u79bb\u5f00\u4e86:\u6ca1\u7ec8\u7684\u901a\u8bdd\u6302\u65ad,\u8f6c\u5199\u5728 close \u91cc NonCancellable \u5199\u5b8c\u3002 */
    fun teardown() {
        val current = stage as? VoiceCallStage.InCall ?: return
        if (current.call.session.state.value !is VoiceCallState.Ended) current.call.session.end(EndReason.Hangup)
        stage = null
        cancelCallScope()
        // \u9875\u9762\u9500\u6bc1\u540e\u72b6\u6001\u6536\u96c6\u4e5f\u968f\u4e4b\u6ca1\u4e86:\u5199\u56de\u5728\u8fd9\u91cc\u515c\u5e95\u3002\u5148\u7b49\u4f1a\u8bdd\u6536\u5c3e(\u6700\u540e\u4e00\u6bb5\u8f6c\u5199\u5148\u843d\u8fdb\u805a\u5408),
        // close \u5e42\u7b49\u4e14 NonCancellable,\u5df2\u5199\u8fc7\u4e0d\u91cd\u590d\u3001\u57df\u88ab\u53d6\u6d88\u4e5f\u5199\u5b8c\u3002
        val session = current.call.session
        val transcript = current.call.transcript
        // \u5fc5\u987b\u6302\u5728\u6bd4\u9875\u9762\u957f\u5bff\u7684\u4f5c\u7528\u57df\u4e0a:teardown \u53ea\u5728\u7ec4\u5408\u9500\u6bc1\u65f6\u89e6\u53d1,\u6b64\u65f6 deps.scope \u6b63\u88ab\u53d6\u6d88,
        // \u5728\u90a3\u91cc launch \u7684\u51fd\u6570\u4f53\u6839\u672c\u8f6e\u4e0d\u5230\u6267\u884c\u3001join \u4e5f\u4f1a\u56e0\u7236\u4f5c\u7528\u57df\u53d6\u6d88\u800c\u629b\u6389 close
        deps.appScope.launch {
            session.awaitFinished()
            transcript.close()
        }
    }

    private fun openCall() {
        cancelCallScope()
        val standard = standard()
        val profile = if (standard) null else activeProfile()
        if (!standard && (profile == null || profile.protocol != CallVoiceProtocol.VOLC_DUPLEX)) {
            stage = VoiceCallStage.Gate(VoiceCallGateStage.UnsupportedProtocol)
            return
        }
        // \u901a\u8bdd\u63a5\u7740\u53d1\u8d77\u5b83\u7684\u4f1a\u8bdd(\u505c\u5728\u4efb\u52a1\u4f1a\u8bdd\u91cc\u65f6\u63a5\u56de\u5b83\u7684\u524d\u53f0\u4f1a\u8bdd);\u6ca1\u6709\u4f1a\u8bdd\u65f6\u5360\u4e00\u6761,\u4efb\u52a1\u548c\u8f6c\u5199\u90fd\u6302\u5728\u5b83\u4e0b\u9762\u3002
        val conversation = VoiceCallConversation.pick(deps.conversationId(), deps.deskParent, deps.newConversation)
        // \u8fb9\u8bf4\u8fb9\u5b58:\u8bf4\u5b8c\u4e00\u8f6e\u5c31\u5199\u8fdb\u4f1a\u8bdd(\u6302\u5728\u5e94\u7528\u7ea7\u4f5c\u7528\u57df\u4e0a,\u901a\u8bdd\u9875\u6ca1\u4e86\u4e5f\u5199\u5b8c)
        val transcript = VoiceCallTranscript(
            conversationId = { conversation },
            appendTurn = deps.appendTurn,
            writeScope = deps.appScope,
            recordCall = deps.recordCall,
        )
        val desk = deps.desks.desk(conversation)
        // \u901a\u8bdd\u9875\u6bcf\u6b21\u4ece\u7a7a\u767d\u5f00\u59cb,\u53ea\u653e\u8fd9\u4e00\u901a\u7684;\u6574\u6761\u5bf9\u8bdd\u5728\u804a\u5929\u9875
        val feed = VoiceCallFeed()
        val echoWindow = RingBuffer<String>(ECHO_WINDOW_CAPACITY_CHARS)
        val gate = VoiceCallRequest(echoWindow)
        val executor = deps.desks.executor(conversation, gate)
        val bridge = VoiceDeskBridge(desk, executor, { currentRealtime }, ::deskReportSpeech, onSpoken = echoWindow::append)
        // \u4f1a\u8bdd\u7684\u56de\u8c03\u8981\u56de\u5934\u544a\u8bc9\u4f1a\u8bdd(\u6253\u5b57\u7ed3\u679c\u5df2\u663e\u793a):\u5148\u58f0\u660e,\u4e0b\u9762\u5efa\u597d
        lateinit var session: VoiceCallSession
        val idleMinutes = VoiceModelEnvironment.get(deps.context).catalog.state.value.selections.idleMinutes
        val callScope = CoroutineScope(SupervisorJob(deps.scope.coroutineContext[kotlinx.coroutines.Job]) + Dispatchers.Default)
        this.callScope = callScope
        session = VoiceCallSession(
            scope = callScope,
            audio = AndroidVoiceCallAudio(deps.context),
            foregroundResumed = deps.foregroundResumed,
            connect = connect@{
                if (standard) {
                    return@connect try {
                        cascade.open(
                            CallUse.InApp,
                            DeskPrompt.user(spoken = true, persona = deps.persona()),
                            DeskTools.specs(DeskToolSet.User).map(LlmBrain::toolSpec),
                            language = null,
                            prior = deps.turns(conversation),
                            background = deps.desks.background(conversation),
                        ).also { currentRealtime = it }
                    } catch (e: VoiceModelError) {
                        throw VolcRealtimeException(VolcRealtimeException.Kind.AUTH)
                    }
                }
                val profile = profile!!
                val credentials = activeCredentials(profile)
                    ?: throw VolcRealtimeException(VolcRealtimeException.Kind.AUTH)
                // \u5b9e\u65f6\u6a21\u578b\u6ca1\u6709\u6bcf\u8f6e\u7684\u80cc\u666f\u9644\u6ce8:\u5f00\u573a\u65f6\u628a\u4efb\u52a1\u677f\u548c\u76f8\u5173\u8bb0\u5fc6\u653e\u8fdb\u8bf4\u660e(\u8bb0\u5fc6\u6309\u8fd9\u6761\u4f1a\u8bdd\u6700\u8fd1\u4e00\u53e5\u7528\u6237\u539f\u8bdd\u68c0\u7d22\u4e00\u6b21),
                // \u4e4b\u540e\u7684\u53d8\u5316\u7531\u524d\u53f0\u6c47\u62a5\u5ff5\u7ed9\u5b83\u542c\u3002
                val board = deps.desks.background(conversation).opening(deps.turns(conversation)).orEmpty().take(MAX_OPENING_BOARD_CHARS)
                VolcRealtimeClient(endpoint = profile.endpoint).connect(
                    credentials,
                    VolcRealtimeConfig(
                        systemPrompt = board,
                        speaker = profile.speaker,
                        model = profile.model,
                        agentTools = true,
                        protocol = profile.protocol,
                        deskPersona = deps.persona(),
                    ),
                ).also { currentRealtime = it }
            },
            greeting = tr(R.string.voicecall_greeting),
            echoWindow = echoWindow,
            // \u591a\u4e45\u6ca1\u65b0\u5185\u5bb9\u5c31\u6302:\u300c\u901a\u8bdd\u65b9\u5f0f\u300d\u91cc\u8bbe\u7684\u5206\u949f\u6570,0 \u662f\u4e0d\u81ea\u52a8\u6302
            idleMs = idleMinutes.takeIf { it > 0 }?.let { it * 60_000L },
            idleCue = VOICECALL_IDLE_CUE,
            idleLine = tr(R.string.voicecall_idle_line),
            requestGate = gate,
            onDeskCall = { callId, name, args ->
                callScope.launch {
                    val result = bridge.onFunctionCall(callId, name, args)
                    startedTask(result)?.let(transcript::onTask)
                }
            },
            onTypedText = { text ->
                callScope.launch {
                    // \u5b9e\u65f6\u4f1a\u8bdd\u4e0d\u6536\u6587\u5b57:\u6253\u7684\u5b57\u539f\u6837\u6d3e\u6210\u4e00\u4ef6\u4efb\u52a1,\u7ed3\u679c\u5728\u672c\u5730\u8bf4\u4e00\u53e5
                    val result = bridge.dispatchTyped(text)
                    startedTask(result)?.let(transcript::onTask)
                    typedDeskResult(result).let {
                        transcript.onAssistant(it)
                        feed.onAssistant(it, isFinal = true)
                    }
                    session.onLocalReply()
                }
            },
            onUserTranscript = { text, isFinal ->
                feed.onUser(text, isFinal)
                if (isFinal) transcript.onUser(text)
            },
            onAssistantTranscript = { text, isFinal ->
                feed.onAssistant(text, isFinal)
                if (isFinal) transcript.onAssistant(text)
            },
            onAssistantDraft = feed::onAssistantDraft,
        )
        // \u5df2\u6709\u6d3b\u52a8\u4f1a\u8bdd\u65f6\u670d\u52a1\u62d2\u7b2c\u4e8c\u901a:\u7acb\u5373\u9500\u6bc1\u65b0\u4f1a\u8bdd,\u4e0d\u8ba9\u5b83\u5360\u97f3\u9891
        val attached = runCatching { deps.attachService(session) }.getOrElse {
            session.end(EndReason.Hangup)
            return
        }
        if (!attached) {
            session.end(EndReason.Hangup)
            return
        }
        // \u901a\u8bdd\u6d3b\u7740\u624d\u63a5\u7740\u524d\u53f0;\u7ed3\u675f\u4e86(\u9875\u9762\u85cf\u7740\u4e5f\u4e00\u6837)\u5c31\u677e\u5f00,\u804a\u5929\u9875\u63a5\u56de\u53bb,\u4e4b\u540e\u7684\u6c47\u62a5\u4e0d\u518d\u843d\u5230\u515c\u5e95
        callScope.launch(start = CoroutineStart.UNDISPATCHED) {
            bridge.attachWhileLive(session.state)
            // \u8fd9\u65f6\u5df2\u6362\u6210\u4e0b\u4e00\u901a\u7684\u8bdd\u4e0d\u52a8\u5b83\u7684\u4f1a\u8bdd
            if (this@VoiceCallController.callScope === callScope) currentRealtime = null
        }
        // \u524d\u53f0\u7684\u4efb\u52a1\u677f\u8fdb\u5bf9\u8bdd\u6d41:\u6bcf\u4ef6\u4efb\u52a1\u4e00\u5f20\u5361,\u8fdb\u5c55\u52a0\u6b65\u9aa4;\u4efb\u52a1\u6709\u4e86\u8fdb\u5c55\u4e5f\u7b97\u901a\u8bdd\u91cc\u7684\u65b0\u5185\u5bb9,\u9759\u9ed8\u6302\u65ad\u91cd\u65b0\u8ba1\u65f6
        callScope.launch {
            desk.active.collect {
                feed.onTasks(it)
                session.onActivity()
            }
        }
        val busy = desk.active
            .map { views -> views.any { it.state == DeskTaskPhase.Running || it.state == DeskTaskPhase.Queued } }
            .stateIn(callScope, SharingStarted.Eagerly, false)
        stage = VoiceCallStage.InCall(
            VoiceCallHolder(session, busy, VoiceCallAudioRoute(deps.context), transcript, feed, deps.screens, deps.frames, conversation),
        )
        showPage()
    }

    /** \u6d3e\u5355\u7ed3\u679c\u91cc\u5f00\u59cb\u6216\u6392\u4e0a\u961f\u7684\u4efb\u52a1\u7f16\u53f7;\u522b\u7684\u7ed3\u679c\u4e3a null\u3002 */
    private fun startedTask(result: kotlinx.serialization.json.JsonObject): String? {
        val status = (result["status"] as? JsonPrimitive)?.content
        if (status != "started" && status != "queued") return null
        return (result["task_id"] as? JsonPrimitive)?.content
    }

    private companion object {
        /** \u5b9e\u65f6\u4f1a\u8bdd\u5f00\u573a\u8bf4\u660e\u91cc\u4efb\u52a1\u677f\u548c\u8bb0\u5fc6\u6700\u591a\u653e\u8fd9\u4e48\u591a\u5b57(\u8bf4\u660e\u603b\u957f\u6709\u4e0a\u9650)\u3002 */
        const val MAX_OPENING_BOARD_CHARS = 4_000
    }
}

/** \u901a\u8bdd\u9875\u7684\u751f\u4ea7\u4f9d\u8d56;\u90fd\u662f\u51fd\u6570,\u5bbf\u4e3b(ChatScreen \u6240\u5728\u5c42)\u6309 App \u5bb9\u5668\u586b\u3002 */
class VoiceCallDeps(
    val context: android.content.Context,
    val scope: CoroutineScope,
    /** \u5e94\u7528\u7ea7\u4f5c\u7528\u57df(\u6bd4\u9875\u9762\u957f\u5bff):\u9875\u9762\u9500\u6bc1\u540e\u4ecd\u8981\u8dd1\u5b8c\u7684\u6536\u5c3e\u7528\u5b83\u3002 */
    val appScope: CoroutineScope,
    val profile: () -> CallVoiceProfile,
    val credentials: (String) -> VolcRealtimeCredentials?,
    val foregroundResumed: StateFlow<Boolean>,
    /** \u5404\u4f1a\u8bdd\u7684\u524d\u53f0:\u901a\u8bdd\u63a5\u7740\u53d1\u8d77\u4f1a\u8bdd\u7684\u90a3\u4e00\u4e2a\u3002 */
    val desks: DeskRegistry,
    val conversationId: () -> String?,
    /** \u6ca1\u6709\u53d1\u8d77\u4f1a\u8bdd\u65f6(\u804a\u5929\u9875\u662f\u7a7a\u767d\u65b0\u5bf9\u8bdd\u3001\u4ece\u80f6\u56ca\u76f4\u5f00)\u5360\u4e00\u6761\u4f1a\u8bdd,\u804a\u5929\u9875\u4e5f\u505c\u5230\u8fd9\u6761\u4e0a;\u8fd4\u56de\u5b83\u7684\u7f16\u53f7\u3002 */
    val newConversation: () -> String,
    /** \u524d\u53f0\u6d3e\u51fa\u7684\u4efb\u52a1\u4f1a\u8bdd\u5c5e\u4e8e\u54ea\u6761\u524d\u53f0\u4f1a\u8bdd;\u4e0d\u662f\u4efb\u52a1\u4f1a\u8bdd\u4e3a null\u3002 */
    val deskParent: (String) -> String? = { null },
    /** \u4e00\u6761\u4f1a\u8bdd\u5df2\u6709\u7684\u8f6e\u6b21,\u6807\u51c6\u6a21\u5f0f\u5f00\u573a\u65f6\u7ed9\u601d\u8003\u6a21\u578b\u63a5\u4e0a\u524d\u6587\u3002 */
    val turns: (String) -> List<ChatTurn>,
    val appendTurn: suspend (String, ChatTurn) -> Unit,
    /** \u7ed9\u4f1a\u8bdd\u8bb0\u4e00\u6761\u901a\u8bdd\u8bb0\u5f55(\u63a5\u901a\u65f6\u4e00\u6761,\u6302\u65ad\u65f6\u8865\u4e0a\u7ed3\u675f)\u3002 */
    val recordCall: suspend (String, com.orbit.assistant.chat.ConversationCall) -> Unit = { _, _ -> },
    val attachService: (VoiceCallSession) -> Boolean,
    /** \u524d\u53f0\u6b64\u523b\u7528\u7684\u4eba\u683c(\u79f0\u547c\u548c\u4eba\u683c\u5c42),\u6bcf\u6b21\u63a5\u901a\u65f6\u53d6\u4e00\u6b21\u3002 */
    val persona: () -> DeskPersona = { DeskPersona() },
    /** \u6253\u5f00\u4e00\u6761\u4f1a\u8bdd(\u70b9\u4efb\u52a1\u5361\u3001\u90a3\u4ef6\u4efb\u52a1\u8fd8\u6ca1\u6709\u8fd0\u884c\u53ef\u770b\u65f6\u8fdb\u5b83\u7684\u4f1a\u8bdd)\u3002 */
    val openConversation: (String) -> Unit = {},
    /** \u5728\u901a\u8bdd\u9875\u4e0a\u9762\u6253\u5f00\u4e00\u6b21\u8fd0\u884c\u7684\u300c\u8fd0\u884c\u8fc7\u7a0b\u300d;\u4ece\u90a3\u9875\u8fd4\u56de\u5c31\u56de\u5230\u901a\u8bdd\u9875\u3002 */
    val openRun: (runId: String) -> Unit = {},
    /** \u4e00\u6761\u4f1a\u8bdd\u7684\u901a\u8bdd\u8bb0\u5f55([com.orbit.assistant.chat.ConversationCall]),\u5199\u8fc7\u5c31\u66f4\u65b0\u3002 */
    val calls: (String) -> kotlinx.coroutines.flow.Flow<List<com.orbit.assistant.chat.ConversationCall>> = { kotlinx.coroutines.flow.flowOf(emptyList()) },
    /** \u5230\u804a\u5929\u9875\u91cc\u90a3\u6761\u4f1a\u8bdd\u3001\u90a3\u4e00\u901a\u5f00\u5934\u7684\u5730\u65b9(\u901a\u8bdd\u8bb0\u5f55\u91cc\u70b9\u4e00\u6761)\u3002 */
    val openCallRecord: (conversationId: String, callId: String) -> Unit = { _, _ -> },
    /** \u8fd9\u4ef6\u4efb\u52a1(\u4f1a\u8bdd\u7f16\u53f7)\u6b64\u523b\u5728\u8dd1\u7684\u90a3\u6b21\u8fd0\u884c;\u6ca1\u5728\u8dd1\u4e3a null\u3002 */
    val liveRun: (String) -> String? = { null },
    /** \u6b64\u523b\u6709\u865a\u62df\u5c4f\u6216\u7f51\u9875\u7684\u4efb\u52a1\u4f1a\u8bdd\u3002 */
    val screens: StateFlow<Set<String>> = MutableStateFlow(emptySet()),
    /** \u8fd9\u4ef6\u4efb\u52a1(\u4f1a\u8bdd\u7f16\u53f7)\u90a3\u5757\u5c4f\u7684\u5b9e\u65f6\u753b\u9762;\u6ca1\u6709\u5728\u8dd1\u7684\u4e3a null\u3002 */
    val frames: (String) -> StateFlow<Bitmap?>? = { null },
)

/** \u901a\u8bdd\u7684\u63a7\u5236\u5668:\u5bbf\u4e3b([VoiceCallHost])\u548c\u901a\u8bdd\u9875([VoiceCallScreen])\u5171\u7528\u8fd9\u4e00\u4e2a,\u653e\u5728\u5bfc\u822a\u5916\u9762\u3002 */
@Composable
fun rememberVoiceCallController(deps: VoiceCallDeps): VoiceCallController {
    val context = LocalContext.current
    return remember(deps) {
        VoiceCallController(
            deps,
            micGranted = {
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            },
            micPermanentlyDenied = {
                val activity = context.findActivity()
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED &&
                    context.getSharedPreferences("voice_call", 0).getBoolean("mic_denied", false) &&
                    activity != null &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            },
            markMicDenied = {
                context.getSharedPreferences("voice_call", 0).edit().putBoolean("mic_denied", true).apply()
            },
        )
    }
}

/**
 * \u901a\u8bdd\u7684\u5bbf\u4e3b(\u653e\u5728\u5bfc\u822a\u5916\u9762,\u4e00\u76f4\u5728):\u8ddf\u7740 [openSignal] \u7684\u53d8\u5316\u5f00(\u6216\u56de\u5230)\u901a\u8bdd;\u95e8\u7981\u7684\u4e09\u4e2a\u6309\u94ae\u3001\u6743\u9650\u56de\u6267\u3001
 * \u56de\u524d\u53f0\u91cd\u67e5\u90fd\u63a5\u597d\u3002\u901a\u8bdd\u9875\u672c\u8eab\u662f\u9875\u9762\u6808\u91cc\u7684\u4e00\u9875([VoiceCallScreen]),[showPage]/[hidePage] \u63a5\u5bfc\u822a\u3002
 * \u5bbf\u4e3b\u4e0d\u611f\u77e5\u524d\u53f0\u670d\u52a1\u5728\u4e0d\u5728——\u4fdd\u6d3b\u662f\u670d\u52a1\u7684\u4e8b,\u8fd9\u91cc\u53ea\u770b\u4f1a\u8bdd\u72b6\u6001\u3002
 */
@Composable
fun VoiceCallHost(
    controller: VoiceCallController,
    openSignal: Int,
    onGoConfigure: (VoiceCallGateStage) -> Unit,
    showPage: () -> Unit,
    hidePage: () -> Unit,
) {
    val context = LocalContext.current
    SideEffect {
        controller.showPage = showPage
        controller.hidePage = hidePage
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        controller.onPermissionResult(granted)
    }
    LaunchedEffect(openSignal) { if (openSignal > 0) controller.start() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controller.onResume() }
    DisposableEffect(controller) { onDispose { controller.teardown() } }

    // \u901a\u8bdd\u7684\u72b6\u6001\u63a8\u8fdb:\u63a5\u901a\u63a5\u7ba1\u514d\u63d0\u8def\u7531\u5e76\u8bb0\u4e0b\u8fd9\u4e00\u901a,\u7ec8\u6001\u6062\u590d\u8def\u7531\u5e76\u5199\u56de\u8f6c\u5199\u548c\u901a\u8bdd\u8bb0\u5f55(NonCancellable \u5728 close \u5185)
    val call = (controller.stage as? VoiceCallStage.InCall)?.call
    LaunchedEffect(call) {
        if (call == null) return@LaunchedEffect
        call.session.state.collect { state ->
            when (state) {
                is VoiceCallState.Active -> {
                    call.audioRoute.begin()
                    call.transcript.onConnected(state.startedAt)
                }
                is VoiceCallState.Failed -> call.audioRoute.end()
                is VoiceCallState.Ended -> {
                    call.audioRoute.end()
                    call.transcript.close(state.reason.wire)
                }
                else -> Unit
            }
        }
    }

    val gate = controller.stage as? VoiceCallStage.Gate ?: return
    VoiceCallGate(
        gate.stage,
        onRequestPermission = { permission.launch(Manifest.permission.RECORD_AUDIO) },
        onOpenSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        },
        onGoConfigure = {
            controller.collapse()
            onGoConfigure(gate.stage)
        },
        onCollapse = controller::collapse,
    )
}

/**
 * \u9875\u9762\u6808\u91cc\u7684\u901a\u8bdd\u9875:\u53ea\u653e\u8fd9\u4e00\u901a\u3002\u8fd4\u56de\u952e\u3001\u5de6\u4e0a\u6536\u8d77\u90fd\u662f\u9000\u4e00\u9875(\u901a\u8bdd\u63a5\u7740\u901a,\u5176\u4ed6\u9875\u9876\u4e0a\u6709\u300c\u901a\u8bdd\u4e2d\u300d\u90a3\u6761);
 * \u70b9\u4efb\u52a1\u5361\u5728\u4e0a\u9762\u5f00\u300c\u8fd0\u884c\u8fc7\u7a0b\u300d,\u8fd4\u56de\u56de\u5230\u8fd9\u91cc\u3002\u6ca1\u6709\u901a\u8bdd\u53ef\u653e(\u8fdb\u7a0b\u91cd\u5efa\u3001\u901a\u8bdd\u5df2\u62c6\u6389)\u65f6\u76f4\u63a5\u9000\u51fa\u8fd9\u4e00\u9875,[onGone] \u63a5\u5bfc\u822a\u3002
 */
@Composable
fun VoiceCallScreen(controller: VoiceCallController, onGone: () -> Unit) {
    val call = (controller.stage as? VoiceCallStage.InCall)?.call
    if (call == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    BackHandler { controller.collapse() }
    val deps = controller.deps
    val calls by remember(call) { deps.calls(call.conversationId) }.collectAsState(emptyList())
    VoiceCallPage(
        call,
        onCollapse = controller::collapse,
        onOpenTask = { controller.openTask(it.taskId, it.phase) },
        calls = calls,
        onOpenRecord = { deps.openCallRecord(call.conversationId, it) },
    )
}
