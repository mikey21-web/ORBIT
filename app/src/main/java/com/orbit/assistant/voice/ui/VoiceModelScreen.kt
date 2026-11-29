package com.orbit.assistant.voice.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.TtsProtocol
import com.orbit.assistant.settings.VoiceChoice
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.settings.normalizeVoiceSpeed
import com.orbit.assistant.settings.ttsModel
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.voice.VoicePlayback
import com.orbit.assistant.voice.VoicePlayer
import com.orbit.assistant.voice.model.VoiceCapability
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceModelError
import com.orbit.assistant.voice.model.VoiceModelRef
import com.orbit.assistant.voice.model.VoiceVoices
import com.orbit.assistant.voice.model.settingsProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale
import com.orbit.assistant.settings.ui.models.Page

/**
 * \u8bbe\u7f6e › \u6a21\u578b › \u58f0\u97f3\u6a21\u578b:\u9009\u670d\u52a1\u5546\u3001\u6a21\u578b\u3001\u63a5\u53e3\u3001\u97f3\u8272\u3001\u8bed\u901f;\u6253\u5f00\u6717\u8bfb/\u81ea\u52a8\u6717\u8bfb/\u4e3b\u52a8\u8bf4\u8bdd\u3002
 * \u4e0d\u5728 [com.orbit.assistant.core.model.ModelRole] \u91cc;\u548c\u8bed\u97f3\u8f6c\u5199\u3001\u56fe\u7247\u6a21\u578b\u4e00\u6837\u72ec\u7acb\u3002
 */
@Composable
fun VoiceModelScreen(store: ProviderStore, onBack: () -> Unit, onOpenServices: (() -> Unit)? = null) {
    val context = LocalContext.current
    val settings = VoiceSettings.get(context)
    val voiceModels = remember { VoiceModelEnvironment.get(context) }
    if (voiceModels.tts.migrated) {
        MigratedVoiceModelContent(voiceModels, settings, store, onBack, onOpenServices)
    } else {
        VoiceModelContent(store, settings, onBack)
    }
}

@Composable
internal fun VoiceModelContent(store: ProviderStore, settings: VoiceSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by settings.state.collectAsState()
    val providers by store.providers.collectAsState()
    val choice = state.choice
    val player = remember { VoicePlayer(context) }
    val playback by player.state.collectAsState()
    var speed by remember(choice?.providerId, choice?.model) { mutableStateOf((choice?.speed ?: 1.0f).toString()) }
    var test by remember { mutableStateOf<String?>(null) }
    DisposableEffect(player, choice?.providerId, choice?.model) { onDispose { player.stop() } }

    fun saveChoice(next: VoiceChoice) {
        settings.setChoice(next)
        test = null
    }

    val previewScope = key(choice?.providerId, choice?.model) { rememberCoroutineScope() }
    Page(tr(R.string.role_voice), onBack) {
        GroupCard {
            ListRow(
                null, tr(R.string.voice_enable), note = tr(R.string.voice_enable_note), first = true,
                trailing = { OrbitSwitch(state.enabled, settings::setEnabled) },
            )
        }

        if (providers.isEmpty()) {
            FooterNote(tr(R.string.voice_no_providers))
        }

        choice?.let {
            GroupCard {
                InputRow(
                    tr(R.string.voice_name), choice.voice, onChange = { saveChoice(choice.copy(voice = it)) },
                    placeholder = "alloy / Kore", first = true,
                )
                InputRow(
                    tr(R.string.voice_speed), speed,
                    onChange = {
                        speed = it
                        it.toFloatOrNull()?.takeIf { v -> v.isFinite() }?.let { v -> saveChoice(choice.copy(speed = normalizeVoiceSpeed(v))) }
                    },
                    placeholder = "1.0", keyboard = KeyboardType.Decimal,
                    modifier = Modifier.onFocusChanged { if (!it.hasFocus) speed = choice.speed.toString() },
                )
            }
            GroupLabel(tr(R.string.voice_protocol))
            GroupCard {
                RadioRow(
                    tr(R.string.voice_protocol_openai), choice.protocol == TtsProtocol.OpenAiSpeech, first = true,
                    onClick = { saveChoice(choice.copy(protocol = TtsProtocol.OpenAiSpeech)) },
                )
                RadioRow(
                    tr(R.string.voice_protocol_gemini), choice.protocol == TtsProtocol.GeminiTts,
                    onClick = { saveChoice(choice.copy(protocol = TtsProtocol.GeminiTts)) },
                )
                if (choice.protocol == TtsProtocol.OpenAiSpeech) {
                    ListRow(
                        null, tr(R.string.voice_streaming), note = tr(R.string.voice_streaming_note),
                        trailing = {
                            OrbitSwitch(choice.streaming, onCheckedChange = {
                                settings.setChoice(choice.copy(streaming = it))
                                test = null
                            })
                        },
                    )
                }
            }
        }

        GroupCard {
            ListRow(
                null, tr(R.string.voice_auto_read), first = true,
                trailing = { OrbitSwitch(state.autoRead, settings::setAutoRead) },
            )
            ListRow(
                null, tr(R.string.voice_speak_tool),
                trailing = { OrbitSwitch(state.speakTool, settings::setSpeakTool) },
            )
            ListRow(
                null, tr(R.string.voice_save_enabled), note = tr(R.string.voice_save_note),
                trailing = { OrbitSwitch(state.saveEnabled, settings::setSaveEnabled) },
            )
            ListRow(
                null, tr(R.string.voice_ask_before_save),
                trailing = { OrbitSwitch(state.askBeforeSave, settings::setAskBeforeSave, enabled = state.saveEnabled) },
            )
            InputRow(
                tr(R.string.voice_max_chars), state.maxCharsPerSpeak.toString(),
                onChange = { it.toIntOrNull()?.let(settings::setMaxChars) }, placeholder = "2000",
                keyboard = KeyboardType.Number,
            )
        }

        OrbitButton(
            tr(R.string.voice_test),
            onClick = {
                val choice = choice ?: return@OrbitButton
                val caps = settings.capabilities() ?: return@OrbitButton
                val tts = store.ttsModel(choice, caps) ?: return@OrbitButton
                previewScope.launch {
                    test = tr(R.string.voice_testing)
                    try {
                        player.play(
                            tts,
                            TtsRequest(
                                voiceSample(context),
                                choice.voice.ifBlank { null },
                                choice.speed,
                                "wav",
                            ),
                            streaming = choice.streaming,
                        ) { test = tr(R.string.voice_test_ok) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        test = tr(R.string.voice_test_failed, e.message ?: e.javaClass.simpleName)
                    }
                }
            },
            enabled = choice != null,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        playback.let { p ->
            val line = when (p) {
                VoicePlayback.Playing -> tr(R.string.voice_playing)
                VoicePlayback.Loading -> tr(R.string.voice_loading)
                is VoicePlayback.Error -> tr(R.string.voice_play_failed, p.message)
                VoicePlayback.Idle -> null
            }
            line?.let { FooterNote(it, Modifier.padding(top = 8.dp)) }
        }
        test?.let { FooterNote(it, Modifier.padding(top = 8.dp)) }
        FooterNote(tr(R.string.voice_footer), Modifier.padding(top = 10.dp))
    }
}

/** \u8fc1\u79fb\u540e\u53ea\u9009\u62e9\u76ee\u5f55\u91cc\u58f0\u660e\u4e86 TTS \u7684\u6a21\u578b;\u97f3\u8272\u3001\u8bed\u901f\u3001\u6d41\u5f0f\u7b49\u4f7f\u7528\u504f\u597d\u4ecd\u7531 [VoiceSettings] \u4fdd\u5b58\u3002 */
@Composable
private fun MigratedVoiceModelContent(
    voiceModels: VoiceModelEnvironment,
    settings: VoiceSettings,
    store: ProviderStore,
    onBack: () -> Unit,
    onOpenServices: (() -> Unit)?,
) {
    val context = LocalContext.current
    val voiceVm = rememberVoiceCatalogViewModel(voiceModels)
    val providers by store.providers.collectAsState()
    var voicesOpen by remember { mutableStateOf(false) }
    val state by settings.state.collectAsState()
    val catalog by voiceModels.catalog.state.collectAsState()
    val tts = voiceModels.tts
    val selection = catalog.selections.tts
    val ttsModels = catalog.models.filter { it.tts != null }
    val selectedModel = selection?.let { ref ->
        ttsModels.firstOrNull { it.serviceId == ref.serviceId && it.id == ref.modelId }
    }
    val player = remember { VoicePlayer(context) }
    val playback by player.state.collectAsState()
    var speed by remember(selection) { mutableStateOf(state.speed.toString()) }
    var test by remember { mutableStateOf<String?>(null) }
    DisposableEffect(player, selection) { onDispose { player.stop() } }

    val previewScope = key(selection) { rememberCoroutineScope() }

    // \u97f3\u8272\u9762\u677f\u91cc\u7684\u8bd5\u542c:\u548c\u300c\u6d4b\u8bd5\u300d\u5171\u7528 [player],\u540c\u4e00\u65f6\u95f4\u53ea\u64ad\u4e00\u6761(\u65b0\u7684\u66ff\u6362\u65e7\u7684);
    // \u9762\u677f\u5173\u6389\u3001\u6362\u4e86\u6a21\u578b\u3001\u79bb\u5f00\u9875\u9762\u90fd\u505c\u3002\u5408\u6210\u548c\u64ad\u653e\u5728 VoicePlayer \u91cc\u6302\u8d77\u8fdb\u884c,\u4e0d\u5360\u4e3b\u7ebf\u7a0b\u3002
    fun audition(voice: String, locale: Locale? = null) {
        val ref = selection ?: return
        val protocol = selectedModel?.tts?.protocol ?: return
        val caps = settings.capabilities(protocol.settingsProtocol() ?: return)
        val model = try {
            tts.createTts(context, ref, caps)
        } catch (_: VoiceModelError) {
            return
        }
        val request = TtsRequest(voiceSample(context, locale), voice, state.speed, "wav")
        test = null
        previewScope.launch {
            try {
                player.play(model, request, streaming = state.streaming)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // \u5931\u8d25\u539f\u56e0\u5df2\u7ecf\u5728 player.state \u91cc,\u9875\u9762\u5e95\u4e0b\u7684\u64ad\u653e\u72b6\u6001\u4f1a\u663e\u793a
            }
        }
    }
    Page(tr(R.string.role_voice), onBack) {
        GroupCard {
            ListRow(
                null, tr(R.string.voice_enable), note = tr(R.string.voice_enable_note), first = true,
                trailing = { OrbitSwitch(state.enabled, settings::setEnabled) },
            )
        }

        val choices = voiceOptions(VoiceCapability.TTS, catalog, providers)
        if (choices.isEmpty()) {
            FooterNote(tr(R.string.voice_no_tts_models))
        } else {
            GroupLabel(tr(R.string.voice_choices_label))
            VoiceOptionList(
                choices, selection, tr(R.string.voice_try_tts), voiceVm,
                onPick = { choice ->
                    selectReadAloud(voiceModels, settings, voiceVm.ensureInCatalog(choice))
                    test = null
                },
                onTest = { choice -> voiceVm.tryChoice(choice, tr(R.string.voice_try_sample)) },
            )
        }
        VoiceFallbackSection(VoiceCapability.TTS, catalog, providers, voiceVm)
        onOpenServices?.let { VoiceMoreServices(it) }

        selectedModel?.let { model ->
            GroupCard {
                val pickable = if (model.tts?.protocol == com.orbit.assistant.voice.model.TtsProtocol.AndroidSystem) {
                    SystemTtsRows(
                        voiceModels, settings, onChanged = { test = null },
                        onAudition = { audition(it.name, it.locale) }, onVoicesClosed = player::stop,
                    )
                    true
                } else {
                    val voices = VoiceVoices.tts(model)
                    val pickable = voices.isNotEmpty() || model.tts != null
                    if (pickable) {
                        ListRow(null, tr(R.string.voice_voice), first = true, onClick = { voicesOpen = true },
                            modifier = Modifier.testTag("tts-voice")) {
                            RowValue(state.voice.ifBlank { tr(R.string.voice_voice_default) }.let { VoiceVoices.label(model, it) })
                            RowChevron()
                        }
                    }
                    if (voicesOpen) {
                        VoicePickerSheet(
                            VoiceVoices.withCurrent(voices, state.voice),
                            onPick = { settings.setVoice(it); test = null },
                            onDismiss = { voicesOpen = false; player.stop() },
                            model = model,
                            onAudition = { audition(it) },
                        )
                    }
                    pickable
                }
                InputRow(
                    tr(R.string.voice_speed), speed, first = !pickable,
                    onChange = {
                        speed = it
                        it.toFloatOrNull()?.takeIf { v -> v.isFinite() }?.let { v -> settings.setSpeed(normalizeVoiceSpeed(v)) }
                    },
                    placeholder = "1.0", keyboard = KeyboardType.Decimal,
                    modifier = Modifier.onFocusChanged { if (!it.hasFocus) speed = state.speed.toString() },
                )
                if (model.tts?.protocol == com.orbit.assistant.voice.model.TtsProtocol.OpenAiSpeech) {
                    ListRow(
                        null, tr(R.string.voice_streaming), note = tr(R.string.voice_streaming_note),
                        trailing = {
                            OrbitSwitch(state.streaming, onCheckedChange = {
                                settings.setStreaming(it)
                                test = null
                            })
                        },
                    )
                }
            }
        }

        GroupCard {
            ListRow(
                null, tr(R.string.voice_auto_read), first = true,
                trailing = { OrbitSwitch(state.autoRead, settings::setAutoRead) },
            )
            ListRow(
                null, tr(R.string.voice_speak_tool),
                trailing = { OrbitSwitch(state.speakTool, settings::setSpeakTool) },
            )
            ListRow(
                null, tr(R.string.voice_save_enabled), note = tr(R.string.voice_save_note),
                trailing = { OrbitSwitch(state.saveEnabled, settings::setSaveEnabled) },
            )
            ListRow(
                null, tr(R.string.voice_ask_before_save),
                trailing = { OrbitSwitch(state.askBeforeSave, settings::setAskBeforeSave, enabled = state.saveEnabled) },
            )
            InputRow(
                tr(R.string.voice_max_chars), state.maxCharsPerSpeak.toString(),
                onChange = { it.toIntOrNull()?.let(settings::setMaxChars) }, placeholder = "2000",
                keyboard = KeyboardType.Number,
            )
        }

        OrbitButton(
            tr(R.string.voice_test),
            onClick = {
                val ref = selection ?: return@OrbitButton
                val protocol = selectedModel?.tts?.protocol ?: return@OrbitButton
                val caps = settings.capabilities(protocol.settingsProtocol() ?: return@OrbitButton)
                val model = try {
                    tts.createTts(context, ref, caps)
                } catch (_: VoiceModelError) {
                    return@OrbitButton
                }
                previewScope.launch {
                    test = tr(R.string.voice_testing)
                    try {
                        player.play(
                            model,
                            TtsRequest(
                                voiceSample(context),
                                state.voice.ifBlank { null },
                                state.speed,
                                "wav",
                            ),
                            streaming = state.streaming,
                        ) { test = tr(R.string.voice_test_ok) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        test = tr(R.string.voice_test_failed, e.message ?: e.javaClass.simpleName)
                    }
                }
            },
            enabled = selectedModel != null,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        playback.let { p ->
            val line = when (p) {
                VoicePlayback.Playing -> tr(R.string.voice_playing)
                VoicePlayback.Loading -> tr(R.string.voice_loading)
                is VoicePlayback.Error -> tr(R.string.voice_play_failed, p.message)
                VoicePlayback.Idle -> null
            }
            line?.let { FooterNote(it, Modifier.padding(top = 8.dp)) }
        }
        test?.let { FooterNote(it, Modifier.padding(top = 8.dp)) }
        FooterNote(tr(R.string.voice_footer), Modifier.padding(top = 10.dp))
    }
}
