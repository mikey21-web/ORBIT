package com.orbit.assistant.voice.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.ui.components.ActionSheet
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.CapabilityTag
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.PillTone
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.SheetAction
import com.orbit.assistant.ui.components.SheetTrailing
import com.orbit.assistant.ui.components.StatusPill
import com.orbit.assistant.ui.components.TagTone
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.voice.VoicePlayer
import com.orbit.assistant.voice.model.ProviderVoiceOffers
import com.orbit.assistant.voice.model.adapters.SttHooks
import com.orbit.assistant.voice.model.SttSelection
import com.orbit.assistant.voice.model.SttSelectionController
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.voice.model.VoiceAccount
import com.orbit.assistant.voice.model.VoiceAccountManager
import com.orbit.assistant.voice.model.CallEngine
import com.orbit.assistant.voice.model.VoiceCapability
import com.orbit.assistant.voice.model.VoiceCatalogSnapshot
import com.orbit.assistant.voice.model.VoiceModel
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceModelProbe
import com.orbit.assistant.voice.model.VoiceModelRef
import com.orbit.assistant.voice.model.VoiceVoices
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.calls.ui.callModeLine
import com.orbit.assistant.calls.ui.listenUnusableForCalls
import com.orbit.assistant.settings.ui.models.ModelIdStyle
import com.orbit.assistant.settings.ui.models.Page
import com.orbit.assistant.settings.ui.models.listed
import com.orbit.assistant.settings.ui.models.pick
import com.orbit.assistant.settings.ui.models.use

/** Catalog state, probes and account actions shared by the voice pages; one per page, players stop with it. */
@Composable
internal fun rememberVoiceCatalogViewModel(voiceModels: VoiceModelEnvironment): VoiceCatalogViewModel {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { VoicePlayer(context) }
    val viewModel = remember(voiceModels) {
        val manager = VoiceAccountManager(voiceModels.catalog, requireNotNull(voiceModels.credentialStore))
        val probe = VoiceModelProbe(
            environment = voiceModels,
            startStt = { ref -> voiceModels.stt.start(context, ref, null, SttHooks()) },
            synthesize = { ref, request ->
                voiceModels.tts.createTts(context, ref, TtsCapabilities()).synthesize(request)
            },
            connectRealtime = { ref ->
                val controller = voiceModels.realtime
                controller.provider(ref).connect(controller.profile(ref), controller.credentials(ref), "", false).close()
            },
        )
        VoiceCatalogViewModel(
            environment = voiceModels,
            manager = manager,
            probe = probe,
            scope = scope,
            playAudio = { bytes, mime -> player.play(bytes, mime) },
        )
    }
    DisposableEffect(viewModel) { onDispose { player.stop() } }
    return viewModel
}

/**
 * \u6362\u4e00\u4e2a\u6717\u8bfb\u6a21\u578b\u3002\u97f3\u8272\u8ddf\u7740\u56de\u5230\u65b0\u6a21\u578b\u81ea\u5df1\u7684\u9ed8\u8ba4:\u4e0a\u4e00\u4e2a\u6a21\u578b\u7684\u97f3\u8272\u540d\u5bf9\u65b0\u6a21\u578b\u591a\u534a\u4e0d\u5b58\u5728,\u5e26\u8fc7\u53bb\u53ea\u4f1a\u5408\u6210\u5931\u8d25\u3002
 * \u7535\u8bdd\u91cc\u9009\u6717\u8bfb\u6a21\u578b\u4e5f\u662f\u8fd9\u6837(\u89c1 [com.orbit.assistant.voice.model.VoiceCatalogStore.setPhoneVoice] \u7684\u8c03\u7528\u5904)\u3002
 * \u5148\u5199\u6a21\u578b\u3001\u5199\u6210\u4e86\u624d\u6e05\u97f3\u8272(\u548c\u6362\u7cfb\u7edf\u6717\u8bfb\u5f15\u64ce\u7684 [chooseSystemTtsEngine] \u540c\u4e00\u4e2a\u987a\u5e8f)\u3002
 * \u91cd\u9009\u5f53\u524d\u8fd9\u4e2a\u6a21\u578b\u4e0d\u52a8\u97f3\u8272\u3002\u65e7\u8bbe\u7f6e\u8fd8\u6ca1\u8fc1\u8fdb\u76ee\u5f55\u65f6(\u8fc1\u79fb\u6ca1\u6210\u529f)\u4e5f\u4e0d\u52a8:\u90a3\u65f6\u6717\u8bfb\u7528\u7684\u8fd8\u662f\u65e7\u9009\u62e9\u91cc\u8bb0\u7684\u97f3\u8272,
 * \u8fd9\u91cc\u7684\u9009\u62e9\u5bf9\u5b83\u4e0d\u8d77\u4f5c\u7528\u3002
 */
internal fun selectReadAloud(voiceModels: VoiceModelEnvironment, settings: VoiceSettings, ref: VoiceModelRef) {
    val switching = voiceModels.tts.migrated && voiceModels.tts.current() != ref
    // \u5148\u6362\u6a21\u578b,\u5199\u6210\u4e86\u624d\u6e05\u97f3\u8272:\u76ee\u5f55\u5199\u5931\u8d25(\u629b\u51fa)\u65f6\u6a21\u578b\u548c\u97f3\u8272\u90fd\u4fdd\u6301\u539f\u6837
    voiceModels.tts.select(ref)
    if (switching) settings.setVoice("")
}

/** Writes a chat-account offer into the catalog the first time it is picked or tested. */
internal fun VoiceCatalogViewModel.ensureInCatalog(choice: VoiceOption): VoiceModelRef {
    val provider = choice.provider ?: return choice.ref
    val offer = choice.offer ?: return choice.ref
    return ProviderVoiceOffers.adopt(catalog, provider, offer, choice.ref.capability)
}

/** Runs the capability's own test: a real sentence for speech input, a played sample for reading, a connection for calls. */
internal fun VoiceCatalogViewModel.tryChoice(choice: VoiceOption, sample: String) {
    val ref = ensureInCatalog(choice)
    when (ref.capability) {
        VoiceCapability.STT -> verifyStt(ref)
        VoiceCapability.TTS -> verifyTts(ref, TtsRequest(sample))
        VoiceCapability.REALTIME -> verifyRealtime(ref)
    }
}

@Composable
internal fun voiceSourceLabel(source: VoiceSource): String = when (source) {
    VoiceSource.Device -> stringResource(R.string.voice_source_device)
    is VoiceSource.ChatAccount -> stringResource(R.string.voice_source_account, source.name)
    is VoiceSource.Service -> stringResource(R.string.voice_source_service, source.name)
}

@Composable
private fun voiceTraitLabel(trait: VoiceTrait): String = stringResource(
    when (trait) {
        VoiceTrait.Live -> R.string.voice_trait_live
        VoiceTrait.AfterSpeech -> R.string.voice_trait_after
        VoiceTrait.Free -> R.string.voice_trait_free
        VoiceTrait.StreamingRead -> R.string.voice_trait_streaming_read
        VoiceTrait.WholeRead -> R.string.voice_trait_whole_read
        VoiceTrait.Interruptible -> R.string.voice_trait_interruptible
        VoiceTrait.PhoneOnly -> R.string.voice_trait_phone_only
    },
)

/**
 * The options card every use page shares: name, where it comes from, what it is like, and a test right beside it.
 * Picking never leaves the page, so the user can test what they just chose.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceOptionList(
    choices: List<VoiceOption>,
    selected: VoiceModelRef?,
    testLabel: String,
    viewModel: VoiceCatalogViewModel,
    onPick: (VoiceOption) -> Unit,
    onTest: (VoiceOption) -> Unit,
    pickable: (VoiceOption) -> Boolean = { true },
    extraTop: (@Composable () -> Unit)? = null,
) {
    val probes by viewModel.probes.collectAsState()
    val c = OrbitTheme.colors
    GroupCard {
        extraTop?.invoke()
        choices.forEachIndexed { index, choice ->
            val probe = if (choice.offer == null) viewModel.probeFingerprint(choice.ref)?.let { probes[it] } ?: VoiceProbeUi.Idle
            else VoiceProbeUi.Idle
            RadioRow(
                voiceModelDisplayName(choice.model),
                selected = choice.ref == selected,
                enabled = pickable(choice),
                onClick = { onPick(choice) },
                subtitle = voiceSourceLabel(choice.source),
                first = index == 0 && extraTop == null,
                titleStyle = ModelIdStyle,
                modifier = Modifier.testTag("voice-choice-${choice.ref.serviceId}-${choice.ref.modelId}"),
                below = {
                    Column {
                        if (choice.traits.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                choice.traits.forEach { trait ->
                                    CapabilityTag(voiceTraitLabel(trait), if (trait == VoiceTrait.Live || trait == VoiceTrait.StreamingRead || trait == VoiceTrait.Interruptible) TagTone.Accent else TagTone.Neutral)
                                }
                            }
                        }
                        when (probe) {
                            VoiceProbeUi.Idle -> if (choice.verified) Text(stringResource(R.string.voice_catalog_verified), Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = c.ok)
                            VoiceProbeUi.Running -> Text(stringResource(R.string.voice_catalog_testing), Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = c.ink3)
                            is VoiceProbeUi.Listening -> Text(probe.transcript.ifBlank { stringResource(R.string.voice_catalog_listening) }, Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = c.ink2)
                            is VoiceProbeUi.Failed -> Text(probe.error.detail, Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = c.bad)
                            VoiceProbeUi.Verified -> Text(stringResource(R.string.voice_catalog_verified), Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = c.ok)
                        }
                    }
                },
                trailing = {
                    OrbitButton(
                        testLabel, onClick = { onTest(choice) }, kind = ButtonKind.Tonal, size = ButtonSize.Small,
                        enabled = probe !is VoiceProbeUi.Running && probe !is VoiceProbeUi.Listening,
                        modifier = Modifier.testTag("voice-try-${choice.ref.serviceId}-${choice.ref.modelId}"),
                    )
                },
            )
        }
    }
}

/**
 * A list of voices in a bottom sheet; the saved one is listed even when it is not a known voice. The last row takes
 * any voice id (a cloned voice, one newer than the list), so the list never limits what can be used. The first row goes
 * back to the service's default voice. With [onAudition] each voice gets a listen button; the caller owns playback and
 * stops it when the sheet goes away.
 */
@Composable
internal fun VoicePickerSheet(
    voices: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    model: VoiceModel? = null,
    onAudition: ((String) -> Unit)? = null,
) {
    var typing by remember { mutableStateOf(false) }
    if (typing) {
        TextEntryDialog(
            title = stringResource(R.string.voice_enter_voice_id), label = stringResource(R.string.voice_voice_id),
            onDismiss = onDismiss, onConfirm = { onPick(it); onDismiss() }, tag = "voice-id-input",
        )
        return
    }
    val actions = listOf(SheetAction(stringResource(R.string.voice_voice_default), searchable = false) { onPick("") }) +
        voices.filter { it.isNotBlank() }.map { voice ->
            val label = VoiceVoices.label(model, voice)
            SheetAction(label, trailing = onAudition?.let { play -> SheetTrailing(OrbitIcons.Sound, stringResource(R.string.voice_audition, label)) { play(voice) } }) {
                onPick(voice)
            }
        } +
        SheetAction(stringResource(R.string.voice_enter_voice_id), OrbitIcons.Edit, searchable = false) { typing = true }
    // \u9009\u300c\u624b\u52a8\u8f93\u5165\u300d\u65f6\u9762\u677f\u4f1a\u987a\u624b\u5173\u6389,\u8fd9\u91cc\u62e6\u4e0b,\u8ba9\u8f93\u5165\u6846\u63a5\u7740\u51fa\u6765
    ActionSheet(stringResource(R.string.voice_voice), actions, searchHint = stringResource(R.string.search)) { if (!typing) onDismiss() }
}

/** Shown under each use page: where to connect more services. */
@Composable
internal fun VoiceMoreServices(onOpenServices: () -> Unit) {
    GroupLabel(stringResource(R.string.voice_more_label))
    GroupCard {
        ListRow(OrbitIcons.Plus, stringResource(R.string.voice_more_services), first = true, onClick = onOpenServices) { RowChevron() }
    }
}

/** The model a reference points to, or null when it no longer resolves. */
internal fun VoiceCatalogSnapshot.modelOf(ref: VoiceModelRef?): VoiceModel? =
    ref?.let { r -> models.firstOrNull { it.serviceId == r.serviceId && it.id == r.modelId } }

/** The display name of a selected model, or null when the reference no longer resolves. */
@Composable
internal fun VoiceCatalogSnapshot.nameOf(ref: VoiceModelRef?): String? = modelOf(ref)?.let { voiceModelDisplayName(it) }

/** Number of accounts voice can use: the phone itself, connected chat accounts that offer voice, and voice-only services. */
internal fun voiceServiceCount(snapshot: VoiceCatalogSnapshot, providers: List<Provider>): Int {
    val accounts = providers.count { p ->
        ProviderVoiceOffers.offers(p).isNotEmpty() ||
            snapshot.services.any { (it.account as? VoiceAccount.ExistingProvider)?.providerId == p.id }
    }
    val owned = snapshot.services.count { it.account !is VoiceAccount.ExistingProvider && it.id != SttSelectionController.SYSTEM_STT_SERVICE.id }
    return 1 + accounts + owned
}

/**
 * The single \u300c\u8bed\u97f3\u300d group on the models page: three uses, each saying who does it now, plus the accounts row.
 * A use that cannot work yet says so and leads to its page instead of being greyed out.
 */
@Composable
internal fun VoiceHubSection(
    snapshot: VoiceCatalogSnapshot,
    providers: List<Provider>,
    readAloudOn: Boolean,
    onStt: () -> Unit,
    onTts: () -> Unit,
    onCallMode: () -> Unit,
    onServices: () -> Unit,
) {
    val selections = snapshot.selections
    val sttLine = when (val stt = selections.stt) {
        SttSelection.Off -> stringResource(R.string.voice_hub_off)
        SttSelection.Auto -> stringResource(R.string.voice_source_device)
        is SttSelection.Model -> snapshot.nameOf(stt.ref) ?: stringResource(R.string.voice_hub_none)
    }
    val ttsName = snapshot.nameOf(selections.tts)
    val realtimeName = snapshot.nameOf(selections.realtime)
    GroupLabel(stringResource(R.string.voice_hub_group))
    GroupCard(Modifier.testTag("voice-hub")) {
        ListRow(OrbitIcons.Mic, stringResource(R.string.voice_hub_stt), sttLine, first = true, onClick = onStt,
            modifier = Modifier.testTag("voice-hub-stt")) { RowChevron() }
        ListRow(OrbitIcons.Sound, stringResource(R.string.voice_hub_tts),
            if (readAloudOn) ttsName ?: stringResource(R.string.voice_hub_none) else stringResource(R.string.voice_hub_off),
            onClick = onTts, modifier = Modifier.testTag("voice-hub-tts")) { RowChevron() }
        val engine = selections.resolvedEngine
        val needsSetup = when (engine) {
            CallEngine.Standard -> selections.listenUnusableForCalls() || selections.tts == null
            CallEngine.Realtime -> realtimeName == null
        }
        ListRow(OrbitIcons.Handset, stringResource(R.string.voice_hub_call_mode), callModeLine(snapshot, engine),
            onClick = onCallMode, modifier = Modifier.testTag("voice-hub-call-mode")) {
            if (needsSetup) StatusPill(stringResource(R.string.voice_hub_setup), PillTone.Warn)
            RowChevron()
        }
    }
    GroupCard(Modifier.padding(top = 8.dp)) {
        ListRow(OrbitIcons.Key, stringResource(R.string.voice_hub_services),
            stringResource(R.string.voice_hub_services_sub, voiceServiceCount(snapshot, providers)),
            first = true, onClick = onServices, modifier = Modifier.testTag("voice-hub-services")) { RowChevron() }
    }
    FooterNote(stringResource(R.string.voice_hub_footer), Modifier.padding(top = 6.dp))
}

/**
 * \u300c\u8bed\u97f3\u901a\u8bdd\u300d: the realtime model in-app voice calls use, which AI phone calls follow unless they pick their own.
 * The voice comes from the model's own list.
 */
@Composable
fun RealtimeVoiceScreen(store: ProviderStore, onBack: () -> Unit, onOpenCalls: () -> Unit, onOpenServices: () -> Unit) {
    val context = LocalContext.current
    val voiceModels = remember { VoiceModelEnvironment.get(context) }
    val viewModel = rememberVoiceCatalogViewModel(voiceModels)
    val snapshot by voiceModels.catalog.state.collectAsState()
    val providers by store.providers.collectAsState()
    val choices = voiceOptions(VoiceCapability.REALTIME, snapshot, providers)
    val selected = snapshot.selections.realtime
    val selectedModel = snapshot.modelOf(selected)
    var voicesOpen by rememberSaveable { mutableStateOf(false) }
    val c = OrbitTheme.colors
    Page(stringResource(R.string.voice_hub_realtime), onBack) {
        Text(stringResource(R.string.realtime_lead), Modifier.padding(top = 4.dp, bottom = 12.dp), style = OrbitType.Body, color = c.ink2)
        if (selected == null) {
            GroupCard {
                ListRow(null, stringResource(R.string.realtime_empty), subtitle = stringResource(R.string.realtime_empty_note), first = true)
            }
        }
        if (choices.isEmpty()) {
            FooterNote(stringResource(R.string.realtime_none_available), Modifier.padding(top = 8.dp))
        } else {
            GroupLabel(stringResource(R.string.voice_choices_label))
            VoiceOptionList(
                choices, selected, stringResource(R.string.voice_try_realtime), viewModel,
                onPick = { choice -> voiceModels.realtime.select(viewModel.ensureInCatalog(choice)) },
                onTest = { choice -> viewModel.tryChoice(choice, "") },
                // \u5e94\u7528\u5185\u8bed\u97f3\u901a\u8bdd\u53ea\u63a5\u5f97\u4f4f\u53ef\u6253\u65ad\u7684\u53cc\u5411\u534f\u8bae;\u53ea\u80fd\u6253\u7535\u8bdd\u7684\u6a21\u578b\u7559\u5728\u5217\u8868\u91cc\u8bf4\u660e,\u9009\u5b83\u53bb AI \u63a5\u6253\u7535\u8bdd\u90a3\u9875
                pickable = { VoiceTrait.PhoneOnly !in it.traits },
            )
        }
        val binding = selectedModel?.realtime
        if (selectedModel != null && binding != null) {
            GroupLabel(stringResource(R.string.voice_settings_of, voiceModelDisplayName(selectedModel)))
            GroupCard {
                val speaker = binding.speaker
                ListRow(null, stringResource(R.string.voice_voice), first = true, onClick = { voicesOpen = true },
                    modifier = Modifier.testTag("realtime-voice")) {
                    RowValue(if (speaker.isBlank()) stringResource(R.string.voice_voice_default) else VoiceVoices.label(speaker))
                    RowChevron()
                }
            }
            if (voicesOpen) {
                VoicePickerSheet(
                    VoiceVoices.withCurrent(VoiceVoices.realtime(binding.protocol), binding.speaker),
                    onPick = { voice -> voiceModels.catalog.upsertModel(selectedModel.copy(realtime = binding.copy(speaker = voice))) },
                    onDismiss = { voicesOpen = false },
                )
            }
        }
        GroupLabel(stringResource(R.string.realtime_also_used))
        GroupCard {
            val own = snapshot.selections.callRealtime
            ListRow(
                OrbitIcons.Phone, stringResource(R.string.calls_title),
                if (own == null) stringResource(R.string.realtime_calls_follow)
                else stringResource(R.string.realtime_calls_own, snapshot.nameOf(own) ?: own.modelId),
                first = true, onClick = onOpenCalls,
            ) { RowChevron() }
        }
        VoiceMoreServices(onOpenServices)
        FooterNote(stringResource(R.string.realtime_footer), Modifier.padding(top = 8.dp))
    }
}

/** Status pill helper kept here so pages agree on wording. */
@Composable
internal fun RowScope.VoiceUsablePill(usable: Boolean) {
    if (usable) RowValue(stringResource(R.string.voice_hub_ready), ValueTone.Ok)
    else StatusPill(stringResource(R.string.voice_hub_setup), PillTone.Warn)
}
