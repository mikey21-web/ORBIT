package com.orbit.assistant.voice.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitType
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.ui.components.CapabilityTag
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.PillTone
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.StatusPill
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SpeechOptions
import com.orbit.assistant.voice.SystemSpeech
import com.orbit.assistant.voice.DoubaoCredentials
import com.orbit.assistant.voice.DoubaoProtocol
import com.orbit.assistant.voice.BailianProtocol
import com.orbit.assistant.voice.BailianRegion
import com.orbit.assistant.voice.FunAsrProtocol
import com.orbit.assistant.voice.LiveAsrTransport
import com.orbit.assistant.voice.probeLiveAsr
import com.orbit.assistant.voice.model.SttSelection
import com.orbit.assistant.voice.model.SttSelectionController
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceModelRef
import com.orbit.assistant.voice.model.VoiceCapability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.settings.ui.models.ListState
import com.orbit.assistant.settings.ui.models.ManualModel
import com.orbit.assistant.settings.ui.models.ModelIdStyle
import com.orbit.assistant.settings.ui.models.ModelSetupCopy
import com.orbit.assistant.settings.ui.models.ModelSetupUi
import com.orbit.assistant.settings.ui.models.ModelSetupViewModel
import com.orbit.assistant.settings.ui.models.ModelsCopy
import com.orbit.assistant.settings.ui.models.Page
import com.orbit.assistant.settings.ui.models.clearSpeechProbe
import com.orbit.assistant.settings.ui.models.edit
import com.orbit.assistant.settings.ui.models.ensureListed
import com.orbit.assistant.settings.ui.models.pick
import com.orbit.assistant.settings.ui.models.pickSpeech
import com.orbit.assistant.settings.ui.models.pickSpeechModel
import com.orbit.assistant.settings.ui.models.pickSttModel

/** \u9009\u62e9\u9875\u4e0a\u7684\u52a8\u4f5c\u3002 */
class SpeechPickActions(
    /** \u300c\u624b\u673a\u81ea\u5e26\u300d\u6216\u300c\u4e0d\u7528\u300d:\u5f53\u573a\u751f\u6548\u5e76\u8fd4\u56de\u3002 */
    val pick: (SpeechChoice) -> Unit = {},
    /** \u8fc1\u79fb\u540e\u7684\u76ee\u5f55\u6a21\u578b:\u53ea\u4fdd\u5b58\u5f15\u7528,\u4e0d\u8054\u7f51\u3002 */
    val pickRef: (VoiceModelRef) -> Unit = {},
    /** (\u670d\u52a1\u5546 id, \u6a21\u578b\u540d):\u5148\u8bd5\u8f6c,\u901a\u4e86\u624d\u9009\u4e0a\u5e76\u8fd4\u56de;\u5217\u8868\u91cc\u70b9\u7684\u548c\u624b\u586b\u7684\u90fd\u8d70\u8fd9\u91cc\u3002 */
    val pickModel: (String, String) -> Unit = { _, _ -> },
    /** \u8fdb\u8c46\u5305\u6d41\u5f0f\u8bc6\u522b\u7684\u8bbe\u7f6e\u9875\u3002 */
    val openDoubao: () -> Unit = {},
    /** (API Key, App ID, Access Token, \u8ba1\u8d39\u65b9\u5f0f):\u52a0\u5bc6\u5b58\u4e0b\u51ed\u636e\u5e76\u9009\u7528;\u4e0d\u8054\u7f51\u3002 */
    val saveDoubao: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    /** \u6cbf\u7528\u5df2\u5b58\u7684\u51ed\u636e,\u6362\u6210\u8fd9\u79cd\u8ba1\u8d39\u65b9\u5f0f\u5e76\u9009\u7528\u3002 */
    val useDoubao: (String) -> Unit = {},
    val clearDoubao: () -> Unit = {},
    /** \u8fdb\u81ea\u5efa Fun-ASR\u3001\u767e\u70bc\u7684\u8bbe\u7f6e\u9875\u3002 */
    /** \u8fdb\u300c\u5343\u95ee\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b\u300d\u7684\u8bbe\u7f6e\u9875(\u81ea\u5efa\u3001\u767e\u70bc\u5317\u4eac\u3001\u767e\u70bc\u65b0\u52a0\u5761\u4e09\u4e2a\u5206\u9875)\u3002 */
    val openFunAsr: () -> Unit = {},
    /** \u6cbf\u7528\u4e0a\u6b21\u90a3\u79cd(\u81ea\u5efa\u7684\u5730\u5740,\u6216\u767e\u70bc\u67d0\u4e2a\u5730\u57df\u7684\u6a21\u578b),\u5f53\u573a\u9009\u7528\u3002 */
    val useFunAsr: () -> Unit = {},
)

/**
 * \u8bbe\u7f6e › \u6a21\u578b › \u8bed\u97f3\u8f6c\u6587\u5b57:\u81ea\u5df1\u5e26\u4e00\u4e2a\u6a21\u578b\u72b6\u6001,\u53ef\u4ee5\u4ece\u522b\u5904(\u4f8b\u5982\u8f93\u5165\u6846\u7684\u300c\u8fd8\u4e0d\u80fd\u8bed\u97f3\u8f93\u5165\u300d)\u76f4\u63a5\u8fdb\u5165\u3002
 * \u9009\u597d(\u624b\u673a\u81ea\u5e26\u3001\u4e0d\u7528\u3001\u8bd5\u8f6c\u901a\u8fc7\u7684\u670d\u52a1\u5546\u6a21\u578b)\u540e\u56de\u5230\u8fdb\u6765\u7684\u90a3\u4e00\u9875\u3002
 */
@Composable
fun SpeechModelScreen(store: ProviderStore, onBack: () -> Unit, onOpenServices: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val settings = (context.applicationContext as? OrbitApp)?.speech
    val voiceModels = remember { VoiceModelEnvironment.get(context) }
    var doubaoConfigured by remember { mutableStateOf(settings?.hasDoubaoCredentials == true) }
    // \u8c46\u5305\u7684\u8bbe\u7f6e\u9875\u53e0\u5728\u8fd9\u4e00\u9875\u4e0a\u9762;\u8fd4\u56de\u952e\u5148\u5173\u5b83
    var doubaoOpen by remember { mutableStateOf(false) }
    // \u300c\u5343\u95ee\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b\u300d\u4e09\u4e2a\u5206\u9875\u7684\u5df2\u5b58\u5185\u5bb9;\u5b58\u3001\u5220\u4e4b\u540e\u91cd\u8bfb
    fun funAsrSaved() = settings?.let { s ->
        FunAsrSaved(
            s.funAsrUrl, BailianRegion.entries.filter(s::hasBailianKey).toSet(),
            BailianRegion.entries.associateWith(s::bailianModel), BailianRegion.entries.associateWith(s::bailianWorkspace),
            s.funAsrLanguage, BailianRegion.entries.associateWith(s::bailianLanguage),
        )
    } ?: FunAsrSaved()
    var funAsrSaved by remember { mutableStateOf(funAsrSaved()) }
    var funAsrLast by remember { mutableStateOf(settings?.lastLive) }
    var funAsrOpen by remember { mutableStateOf(false) }
    var liveProbe by remember { mutableStateOf(LiveProbeUi()) }
    // \u5148\u8fde\u4e00\u6b21\u8d70\u4e00\u904d\u5f00\u573a\u548c\u6536\u5c3e,\u901a\u4e86\u624d\u5b58;\u5931\u8d25\u7559\u5728\u8bbe\u7f6e\u9875\u4e0a\u8bf4\u539f\u56e0
    fun probeThen(protocol: com.orbit.assistant.voice.LiveAsrProtocol, url: String, headers: Map<String, String>, save: () -> Unit) {
        if (liveProbe.testing) return
        liveProbe = LiveProbeUi(testing = true)
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                runCatching { probeLiveAsr(protocol, { LiveAsrTransport().connect(url, headers) }) }.exceptionOrNull()
            }
            liveProbe = if (error == null) {
                runCatching(save).exceptionOrNull()?.let { LiveProbeUi(error = tr(R.string.speech_doubao_save_failed)) } ?: LiveProbeUi()
            } else LiveProbeUi(error = SpeechOptions.probeFailure(error))
        }
    }
    val vm = remember {
        ModelSetupViewModel(
            store, scope,
            speech = settings,
            systemSpeech = {
                val silent = settings?.systemSilent?.value ?: false
                SystemSpeech.capability(context.applicationContext, silent)
            },
            stt = voiceModels.stt,
        )
    }
    val ui by vm.state.collectAsState()
    val probe by vm.speechProbe.collectAsState()
    LaunchedEffect(ui.sttCatalog != null) {
        if (ui.sttCatalog == null) vm.ensureListed()
        vm.clearSpeechProbe()
    }
    val actions = SpeechPickActions(
        pick = { vm.pickSpeech(it); onBack() },
        pickRef = { vm.pickSttModel(it) },
        pickModel = { pid, model -> vm.pickSpeechModel(pid, model, onPicked = onBack) },
        openDoubao = { doubaoOpen = true },
        // \u5b58\u597d\u540e\u56de\u5230\u8bed\u97f3\u8f6c\u6587\u5b57\u9875,\u770b\u5f97\u5230\u5b83\u5df2\u9009\u4e0a
        saveDoubao = { key, appId, token, resource ->
            checkNotNull(settings).saveDoubao(DoubaoCredentials(key, appId, token), resource)
            doubaoConfigured = true
            vm.pickSpeech(SpeechChoice.Doubao(resource))
            doubaoOpen = false
        },
        useDoubao = { resource -> vm.pickSpeech(SpeechChoice.Doubao(resource)); doubaoOpen = false },
        clearDoubao = {
            settings?.clearDoubao()
            doubaoConfigured = false
            settings?.let { vm.pickSpeech(it.choice.value) }
            doubaoOpen = false
        },
        openFunAsr = { liveProbe = LiveProbeUi(); funAsrOpen = true },
        // \u6cbf\u7528\u4e0a\u6b21\u90a3\u79cd(\u81ea\u5efa\u6216\u767e\u70bc\u7684\u67d0\u4e2a\u5730\u57df);\u7528\u4e0d\u4e86\u65f6\u8fdb\u8bbe\u7f6e\u9875
        useFunAsr = {
            when (val last = settings?.lastLive) {
                is SpeechChoice.FunAsr -> { settings.saveFunAsr(last.url, last.language); vm.pickSpeech(settings.choice.value) }
                is SpeechChoice.Bailian -> { settings.saveBailian("", last); vm.pickSpeech(settings.choice.value) }
                else -> { liveProbe = LiveProbeUi(); funAsrOpen = true }
            }
        },
    )
    fun funAsrDone() {
        funAsrSaved = funAsrSaved(); funAsrLast = settings?.lastLive
        settings?.let { vm.pickSpeech(it.choice.value) }
    }
    when {
        doubaoOpen -> {
            BackHandler { doubaoOpen = false }
            DoubaoSetupPage(ui.speech, doubaoConfigured, actions) { doubaoOpen = false }
        }
        funAsrOpen -> {
            BackHandler { funAsrOpen = false }
            FunAsrSetupPage(
                FunAsrTab.of(ui.speech.takeIf { it is SpeechChoice.FunAsr || it is SpeechChoice.Bailian } ?: funAsrLast), funAsrSaved, liveProbe,
                onTab = { if (!liveProbe.testing) liveProbe = LiveProbeUi() },
                onSaveLocal = { url, language ->
                    probeThen(FunAsrProtocol(language), url, emptyMap()) {
                        checkNotNull(settings).saveFunAsr(url, language)
                        funAsrDone(); funAsrOpen = false
                    }
                },
                onSaveBailian = { input ->
                    val usable = input.key.ifBlank { settings?.bailianKey(input.region).orEmpty() }
                    if (usable.isBlank()) liveProbe = LiveProbeUi(error = tr(R.string.speech_live_auth))
                    else probeThen(BailianProtocol(input.model, input.language), input.region.endpoint(input.workspace), mapOf("Authorization" to "Bearer $usable")) {
                        checkNotNull(settings).saveBailian(input.key, SpeechChoice.Bailian(input.model, input.region, input.workspace, input.language))
                        funAsrDone(); funAsrOpen = false
                    }
                },
                onClearBailian = { region -> settings?.clearBailian(region); funAsrDone() },
            ) { funAsrOpen = false }
        }
        ui.sttCatalog != null -> MigratedSpeechModelContent(ui, actions, onBack, onOpenServices)
        else -> SpeechModelContent(ui, probe, actions, onBack, doubaoConfigured, funAsrLast != null)
    }
}

/** \u8fc1\u79fb\u540e\u53ea\u9009\u62e9\u76ee\u5f55\u91cc\u7684\u6a21\u578b;\u7cfb\u7edf\u5065\u5eb7\u8bf4\u660e\u4fdd\u7559,\u6a21\u578b\u9009\u62e9\u672c\u8eab\u4e0d\u53d1\u9001\u8bf7\u6c42\u3002 */
@Composable
private fun MigratedSpeechModelContent(
    ui: ModelSetupUi, actions: SpeechPickActions, onBack: () -> Unit, onOpenServices: (() -> Unit)?,
) {
    val context = LocalContext.current
    val voiceVm = rememberVoiceCatalogViewModel(remember { VoiceModelEnvironment.get(context) })
    val catalog = requireNotNull(ui.sttCatalog)
    val system = ui.systemSpeech
    val selection = catalog.selections.stt
    val systemSelected = system.usable &&
        (selection == SttSelection.Model(SttSelectionController.SYSTEM_STT_REF) || selection == SttSelection.Auto)
    val c = OrbitTheme.colors
    Page(tr(R.string.voice_hub_stt), onBack) {
        Text(
            tr(R.string.speech_hint), Modifier.padding(top = 4.dp, bottom = 12.dp), style = OrbitType.Body, color = c.ink2,
        )
        GroupCard {
            RadioRow(
                tr(R.string.speech_system), selected = systemSelected, enabled = system.available,
                onClick = { actions.pick(SpeechChoice.System) }, first = true,
                subtitle = tr(
                    when {
                        !system.available -> R.string.speech_system_none_note
                        !system.responsive -> R.string.speech_system_silent_note
                        system.onDevice -> R.string.speech_system_note
                        else -> R.string.speech_system_note_online
                    },
                ),
                trailing = {
                    when {
                        system.usable -> StatusPill(tr(R.string.speech_tag_ok), PillTone.Ok)
                        system.available -> StatusPill(tr(R.string.speech_tag_silent), PillTone.Neutral)
                        else -> StatusPill(tr(R.string.speech_tag_none), PillTone.Neutral)
                    }
                },
            )
            RadioRow(
                tr(R.string.models_off), selected = selection == SttSelection.Off,
                onClick = { actions.pick(SpeechChoice.Off) }, note = tr(R.string.speech_off_note),
            )
        }
        val choices = voiceOptions(VoiceCapability.STT, catalog, ui.providers).filter { it.source != VoiceSource.Device }
        if (choices.isNotEmpty()) {
            GroupLabel(tr(R.string.voice_choices_label))
            VoiceOptionList(
                choices, (selection as? SttSelection.Model)?.ref, tr(R.string.voice_try_stt), voiceVm,
                onPick = { choice -> actions.pickRef(voiceVm.ensureInCatalog(choice)) },
                onTest = { choice -> voiceVm.tryChoice(choice, "") },
            )
        }
        VoiceFallbackSection(VoiceCapability.STT, catalog, ui.providers, voiceVm)
        onOpenServices?.let { VoiceMoreServices(it) }
        FooterNote(tr(R.string.voice_stt_footer), Modifier.padding(top = 8.dp))
    }
}

/** \u4e0d\u5e26\u72b6\u6001\u7684\u9009\u62e9\u9875,\u4fbf\u4e8e\u6d4b\u8bd5:\u9876\u4e0a\u4e00\u6bb5\u8bf4\u660e,\u300c\u624b\u673a\u81ea\u5e26\u300d\u300c\u4e0d\u7528\u300d,\u4e0b\u9762\u6309\u670d\u52a1\u5546\u5206\u7ec4\u5355\u9009\u3002 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpeechModelContent(
    ui: ModelSetupUi, probe: Map<String, String>, actions: SpeechPickActions, onBack: () -> Unit, doubaoConfigured: Boolean = false,
    funAsrConfigured: Boolean = false,
) {
    val c = OrbitTheme.colors
    val system = ui.systemSpeech
    val choice = ui.speech
    // \u6ca1\u9009\u8fc7\u65f6\u6709\u624b\u673a\u81ea\u5e26\u5c31\u662f\u5728\u7528\u5b83,\u6240\u4ee5\u300c\u6ca1\u9009\u8fc7\u300d\u4e5f\u628a\u5b83\u6807\u6210\u9009\u4e2d
    // \u8bb0\u6210\u4e0d\u54cd\u5e94\u65f6\u4e0d\u6807\u9009\u4e2d;\u884c\u4ecd\u53ef\u70b9,\u91cd\u65b0\u9009\u5b83\u5c31\u6e05\u6389\u8bb0\u53f7\u518d\u8bd5
    val systemSelected = system.usable && (choice == SpeechChoice.System || choice == SpeechChoice.Auto)
    Page(tr(R.string.role_speech), onBack) {
        Text(
            tr(R.string.speech_hint), Modifier.padding(top = 4.dp, bottom = 12.dp), style = OrbitType.Body, color = c.ink2,
        )
        GroupCard {
            RadioRow(
                tr(R.string.speech_system), selected = systemSelected, enabled = system.available,
                onClick = { actions.pick(SpeechChoice.System) }, first = true,
                subtitle = tr(
                    when {
                        !system.available -> R.string.speech_system_none_note
                        !system.responsive -> R.string.speech_system_silent_note
                        system.onDevice -> R.string.speech_system_note
                        else -> R.string.speech_system_note_online
                    },
                ),
                trailing = {
                    when {
                        system.usable -> StatusPill(tr(R.string.speech_tag_ok), PillTone.Ok)
                        system.available -> StatusPill(tr(R.string.speech_tag_silent), PillTone.Neutral)
                        else -> StatusPill(tr(R.string.speech_tag_none), PillTone.Neutral)
                    }
                },
            )
            RadioRow(
                tr(R.string.models_off), selected = choice == SpeechChoice.Off, onClick = { actions.pick(SpeechChoice.Off) },
                note = tr(R.string.speech_off_note),
            )
        }
        LiveRows(choice, doubaoConfigured, funAsrConfigured, actions)
        SpeechOptions.groups(ui.providers).forEach { g ->
            val p = g.provider
            val testing = ui.speechTesting == p.id
            GroupLabel(ModelsCopy.providerName(p))
            // \u624b\u586b\u9009\u4e0a\u7684\u6a21\u578b\u4e0d\u5728\u5217\u8868\u91cc,\u4e5f\u8865\u4e00\u884c\u6807\u6210\u9009\u4e2d,\u8ba9\u4eba\u770b\u5f97\u51fa\u73b0\u5728\u7528\u7684\u662f\u54ea\u4e2a
            val picked = (choice as? SpeechChoice.Provider)
                ?.takeIf { it.providerId == p.id }?.model
            val rows = if (picked != null && picked !in g.models) g.models + picked else g.models
            GroupCard {
                rows.forEachIndexed { i, id ->
                    RadioRow(
                        id, selected = id == picked, onClick = { actions.pickModel(p.id, id) }, first = i == 0,
                        titleStyle = ModelIdStyle, enabled = ui.speechTesting == null,
                        trailing = { CapabilityTag(tr(R.string.speech_tag_speech)) },
                    )
                }
                // \u5217\u8868\u91cc\u6ca1\u6709\u7684(\u5217\u8868\u4e0d\u5168\u3001\u6216\u8fd9\u5bb6\u4e0d\u7ed9\u5217\u8868)\u624b\u586b
                Box(Modifier.testTag("speech-manual-${p.name}")) {
                    ManualModel(p, if (testing) ListState.Running else null, first = rows.isEmpty()) { actions.pickModel(p.id, it) }
                }
            }
            when {
                probe[p.id] != null -> {
                    // \u5217\u8868\u957f\u65f6\u539f\u56e0\u843d\u5728\u5c4f\u5e55\u5916,\u70b9\u4e86\u50cf\u6ca1\u53cd\u5e94:\u51fa\u6765\u65f6\u6eda\u5230\u770b\u5f97\u89c1
                    val why = probe.getValue(p.id)
                    val into = remember { BringIntoViewRequester() }
                    LaunchedEffect(why) { into.bringIntoView() }
                    FooterNote(why, Modifier.bringIntoViewRequester(into).testTag("speech-pick-failed"), color = c.bad)
                }
                testing && rows.isNotEmpty() -> FooterNote(ModelSetupCopy.TESTING, Modifier.testTag("speech-pick-running"))
            }
        }
        FooterNote(tr(R.string.speech_footer), Modifier.padding(top = 8.dp))
    }
}

/**
 * \u300c\u8fb9\u8bf4\u8fb9\u8f6c\u7684\u8bed\u97f3\u670d\u52a1\u300d\u4e00\u7ec4:\u8c46\u5305\u548c\u300c\u5343\u95ee\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b\u300d(\u81ea\u5efa\u670d\u52a1\u3001\u767e\u70bc\u5317\u4eac\u3001\u767e\u70bc\u65b0\u52a0\u5761\u4e09\u9009\u4e00,\u5728\u5b83\u7684\u8bbe\u7f6e\u9875\u91cc\u5206\u9875)\u5404\u4e00\u884c\u3002
 * \u6ca1\u8bbe\u7f6e\u8fc7\u65f6\u70b9\u884c\u8fdb\u8bbe\u7f6e\u9875;\u8bbe\u7f6e\u8fc7\u4ee5\u540e\u70b9\u5706\u5708\u5c31\u7528\u5b83(Fun-ASR \u6cbf\u7528\u4e0a\u6b21\u90a3\u79cd),\u53f3\u8fb9\u300c\u8bbe\u7f6e\u300d\u8fdb\u53bb\u6539\u6216\u5220\u6389\u3002
 * \u51ed\u636e\u548c\u804a\u5929\u670d\u52a1\u5546\u5206\u5f00\u5b58,\u4e0d\u5217\u6a21\u578b\u3001\u4e0d\u8bd5\u8f6c\u3002
 */
@Composable
private fun LiveRows(choice: SpeechChoice, doubao: Boolean, funAsr: Boolean, actions: SpeechPickActions) {
    GroupLabel(tr(R.string.speech_doubao_group))
    GroupCard {
        val plan = (choice as? SpeechChoice.Doubao)?.resourceId ?: DoubaoProtocol.DURATION
        val doubaoSelected = doubao && choice is SpeechChoice.Doubao
        LiveServiceRow(
            tr(R.string.speech_doubao_model),
            if (doubaoSelected) tr(R.string.speech_doubao_configured, tr(planName(plan))) else tr(R.string.speech_doubao_note),
            selected = doubaoSelected, configured = doubao, first = true, tag = "speech-doubao-edit",
            onPick = { actions.pick(SpeechChoice.Doubao(plan)) }, onOpen = actions.openDoubao,
        )
        val using = when (choice) {
            is SpeechChoice.FunAsr -> funAsrTabName(FunAsrTab.Local) + " · " + FunAsrProtocol.hostOf(choice.url)
            is SpeechChoice.Bailian -> funAsrTabName(FunAsrTab.of(choice)) + " · " + choice.model
            else -> null
        }
        LiveServiceRow(
            tr(R.string.speech_funasr_service), using ?: tr(R.string.speech_funasr_choose_note),
            selected = using != null, configured = funAsr, first = false, tag = "speech-funasr-edit",
            onPick = actions.useFunAsr, onOpen = actions.openFunAsr,
        )
    }
}

private fun planName(resource: String): Int =
    if (resource == DoubaoProtocol.CONCURRENT) R.string.speech_doubao_concurrent else R.string.speech_doubao_duration

/**
 * \u8c46\u5305\u6d41\u5f0f\u8bc6\u522b\u7684\u8bbe\u7f6e\u9875:\u586b\u51ed\u636e(\u65b0\u7248\u63a7\u5236\u53f0\u7684 API Key,\u6216\u65e7\u7248\u7684 App ID + Access Token)\u3001\u9009\u8ba1\u8d39\u65b9\u5f0f\u3002
 * \u4fdd\u5b58\u4e0d\u8054\u7f51;\u5df2\u5b58\u7684\u51ed\u636e\u4e0d\u56de\u586b,\u8f93\u5165\u6846\u4e5f\u4e0d\u8fdb\u53ef\u6062\u590d\u7684\u72b6\u6001\u3002\u53ea\u6539\u8ba1\u8d39\u65b9\u5f0f\u3001\u4e0d\u91cd\u586b\u51ed\u636e\u65f6\u6cbf\u7528\u5df2\u5b58\u7684\u51ed\u636e\u3002
 */
@Composable
fun DoubaoSetupPage(choice: SpeechChoice, configured: Boolean, actions: SpeechPickActions, onBack: () -> Unit) {
    val c = OrbitTheme.colors
    var legacy by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var appId by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var resource by remember { mutableStateOf((choice as? SpeechChoice.Doubao)?.resourceId ?: DoubaoProtocol.DURATION) }
    var failed by remember { mutableStateOf(false) }
    val credentials = DoubaoCredentials(if (legacy) "" else key.trim(), if (legacy) appId.trim() else "", if (legacy) token.trim() else "")
    val unchanged = key.isBlank() && appId.isBlank() && token.isBlank()
    Page(tr(R.string.speech_doubao_model), onBack) {
        Text(tr(R.string.speech_doubao_setup_hint), Modifier.padding(top = 4.dp, bottom = 4.dp), style = OrbitType.Body, color = c.ink2)
        GroupLabel(tr(R.string.speech_doubao_credentials))
        SegmentedControl(
            listOf(tr(R.string.speech_doubao_new), tr(R.string.speech_doubao_legacy)), if (legacy) 1 else 0,
            onSelect = { legacy = it == 1; key = ""; appId = ""; token = "" },
            Modifier.padding(bottom = 8.dp),
        )
        GroupCard {
            if (legacy) {
                InputRow("App ID", appId, { appId = it }, tr(R.string.speech_doubao_enter_app), first = true, labelWidth = 110.dp)
                InputRow("Access Token", token, { token = it }, tr(R.string.speech_doubao_enter_key), secret = true, labelWidth = 110.dp)
            } else {
                InputRow("API Key", key, { key = it }, tr(R.string.speech_doubao_enter_key), first = true, secret = true, labelWidth = 110.dp)
            }
        }
        GroupLabel(tr(R.string.speech_doubao_plan))
        GroupCard {
            RadioRow(
                tr(R.string.speech_doubao_duration), selected = resource == DoubaoProtocol.DURATION, first = true,
                onClick = { resource = DoubaoProtocol.DURATION }, note = tr(R.string.speech_doubao_duration_note),
            )
            RadioRow(
                tr(R.string.speech_doubao_concurrent), selected = resource == DoubaoProtocol.CONCURRENT,
                onClick = { resource = DoubaoProtocol.CONCURRENT }, note = tr(R.string.speech_doubao_concurrent_note),
            )
        }
        FooterNote(tr(R.string.speech_doubao_privacy), Modifier.padding(top = 8.dp))
        OrbitButton(
            tr(R.string.speech_doubao_save),
            onClick = {
                failed = runCatching {
                    if (configured && unchanged) actions.useDoubao(resource)
                    else actions.saveDoubao(credentials.apiKey, credentials.appId, credentials.accessKey, resource)
                }.isFailure
                key = ""; appId = ""; token = ""
            },
            Modifier.fillMaxWidth().padding(top = 8.dp).testTag("speech-doubao-save"),
            enabled = credentials.valid || configured && unchanged,
        )
        if (failed) FooterNote(tr(R.string.speech_doubao_save_failed), Modifier.padding(top = 8.dp), color = c.bad)
        if (configured) {
            Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                Text(
                    tr(R.string.speech_doubao_remove),
                    Modifier.clip(OrbitShapes.Pill).clickable(onClick = actions.clearDoubao).padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("speech-doubao-remove"),
                    style = OrbitType.Body, color = c.bad,
                )
            }
        }
    }
}
