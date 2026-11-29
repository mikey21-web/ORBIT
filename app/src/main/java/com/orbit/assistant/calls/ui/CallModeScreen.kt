package com.orbit.assistant.calls.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.foundation.text.KeyboardOptions
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.KeyboardType
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.PillTone
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.components.StatusPill
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.voice.model.CallEngine
import com.orbit.assistant.voice.model.SttSelection
import com.orbit.assistant.voice.model.SttSelectionController
import com.orbit.assistant.voice.model.ThinkModel
import com.orbit.assistant.voice.model.VoiceCatalogSnapshot
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceSelections
import com.orbit.assistant.voice.model.VoiceVoices
import java.util.Locale
import kotlin.math.roundToInt
import com.orbit.assistant.settings.ui.models.Page
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.voice.ui.nameOf

/** True when a call could not hear with this listen choice: device recognition only hears the microphone. */
internal fun VoiceSelections.listenUnusableForCalls(): Boolean = when (val s = stt) {
    is SttSelection.Model -> s.ref == SttSelectionController.SYSTEM_STT_REF
    else -> true
}

/** One line for the hub row and the phone page: which engine calls use. */
@Composable
internal fun callModeLine(snapshot: VoiceCatalogSnapshot, engine: CallEngine): String = when (engine) {
    CallEngine.Standard -> stringResource(R.string.voice_call_mode_standard_line)
    CallEngine.Realtime -> stringResource(
        R.string.voice_call_mode_realtime_line,
        snapshot.nameOf(snapshot.selections.realtime) ?: stringResource(R.string.voice_hub_none),
    )
}

/** \u300c\u60f3\u300d\u90a3\u4e00\u884c\u7684\u63d0\u793a:\u9009\u4e86\u8f7b\u6a21\u578b\u65f6\u8bf4\u660e\u6ca1\u914d\u8f7b\u6a21\u578b\u4f1a\u7528\u4e3b\u6a21\u578b([deskModel] \u5c31\u662f\u8fd9\u6837\u9000\u7684);\u9009\u4e3b\u6a21\u578b\u4e0d\u7528\u63d0\u793a\u3002 */
internal fun thinkFallbackHint(think: ThinkModel): Int? = when (think) {
    ThinkModel.Light -> R.string.call_mode_think_light_note
    ThinkModel.Main -> null
}

internal fun silenceSeconds(ms: Int): String = String.format(Locale.getDefault(), "%.1f", ms / 1000f)

/**
 * \u300c\u901a\u8bdd\u65b9\u5f0f\u300d: standard calls listen, think and speak with the chosen models; realtime is the advanced choice.
 * Applies to in-app voice calls, and to phone calls unless they have their own setting.
 */
@Composable
fun CallModeScreen(onBack: () -> Unit, onOpenStt: () -> Unit, onOpenTts: () -> Unit, onOpenRealtime: () -> Unit) {
    val context = LocalContext.current
    val voiceModels = remember { VoiceModelEnvironment.get(context) }
    val catalog = voiceModels.catalog
    val snapshot by catalog.state.collectAsState()
    val voice by remember { VoiceSettings.get(context) }.state.collectAsState()
    val s = snapshot.selections
    val engine = s.resolvedEngine
    val c = OrbitTheme.colors
    Page(stringResource(R.string.voice_hub_call_mode), onBack) {
        Text(stringResource(R.string.call_mode_lead), Modifier.padding(top = 4.dp, bottom = 12.dp), style = OrbitType.Body, color = c.ink2)
        GroupCard {
            RadioRow(
                stringResource(R.string.call_mode_standard), engine == CallEngine.Standard,
                onClick = { catalog.setCallStyle(engine = CallEngine.Standard) },
                note = stringResource(R.string.call_mode_standard_sub), first = true,
                modifier = Modifier.testTag("call-mode-standard"),
            ) { StatusPill(stringResource(R.string.call_mode_recommended), PillTone.Ok) }
            RadioRow(
                stringResource(R.string.call_mode_realtime), engine == CallEngine.Realtime,
                onClick = { catalog.setCallStyle(engine = CallEngine.Realtime) },
                note = stringResource(R.string.call_mode_realtime_sub),
                modifier = Modifier.testTag("call-mode-realtime"),
            )
        }
        if (engine == CallEngine.Standard) {
            val listenBad = s.listenUnusableForCalls()
            GroupLabel(stringResource(R.string.call_mode_steps))
            GroupCard {
                ListRow(
                    OrbitIcons.Mic, stringResource(R.string.call_mode_listen),
                    (s.stt as? SttSelection.Model)?.let { snapshot.nameOf(it.ref) } ?: stringResource(R.string.voice_source_device),
                    first = true, onClick = onOpenStt,
                    detail = if (listenBad) stringResource(R.string.call_mode_listen_device) else null, detailColor = c.warn,
                    modifier = Modifier.testTag("call-mode-listen"),
                ) { RowChevron() }
                ListRow(
                    OrbitIcons.Spark, stringResource(R.string.call_mode_think),
                    detail = thinkFallbackHint(s.think)?.let { stringResource(it) },
                ) {}
                SegmentedControl(
                    listOf(stringResource(R.string.call_mode_think_light), stringResource(R.string.call_mode_think_main)),
                    if (s.think == ThinkModel.Light) 0 else 1,
                    { catalog.setCallStyle(think = if (it == 0) ThinkModel.Light else ThinkModel.Main) },
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), tags = listOf("call-think-light", "call-think-main"),
                )
                val speakName = snapshot.nameOf(s.tts) ?: stringResource(R.string.voice_hub_none)
                ListRow(
                    OrbitIcons.Sound, stringResource(R.string.call_mode_speak),
                    if (s.tts != null && voice.voice.isNotBlank()) "$speakName · ${VoiceVoices.label(voice.voice)}" else speakName,
                    onClick = onOpenTts, modifier = Modifier.testTag("call-mode-speak"),
                ) {
                    if (s.tts == null) StatusPill(stringResource(R.string.voice_hub_setup), PillTone.Warn)
                    RowChevron()
                }
            }
            GroupLabel(stringResource(R.string.call_mode_rhythm))
            GroupCard {
                // \u62d6\u52a8\u65f6\u53ea\u6539\u672c\u5730\u503c,\u677e\u624b\u624d\u5199\u8fdb\u76ee\u5f55,\u514d\u5f97\u6bcf\u4e00\u5e27\u90fd\u843d\u76d8
                var dragging by remember(s.silenceMs) { mutableFloatStateOf(s.silenceMs.toFloat()) }
                ListRow(null, stringResource(R.string.call_mode_silence),
                    stringResource(R.string.call_mode_silence_sub, silenceSeconds(dragging.roundToInt())), first = true)
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Slider(
                        value = dragging,
                        onValueChange = { dragging = (it / 250f).roundToInt() * 250f },
                        onValueChangeFinished = { catalog.setCallStyle(silenceMs = dragging.roundToInt()) },
                        valueRange = VoiceSelections.MIN_SILENCE_MS.toFloat()..VoiceSelections.MAX_SILENCE_MS.toFloat(),
                        modifier = Modifier.testTag("call-silence"),
                    )
                }
                ListRow(null, stringResource(R.string.call_mode_barge), note = stringResource(R.string.call_mode_barge_sub)) {
                    OrbitSwitch(s.bargeIn, { catalog.setCallStyle(bargeIn = it) }, Modifier.testTag("call-barge-in"))
                }
            }
        } else {
            GroupLabel(stringResource(R.string.call_mode_realtime_model))
            GroupCard {
                val name = snapshot.nameOf(s.realtime)
                ListRow(OrbitIcons.Handset, stringResource(R.string.call_mode_realtime_model), name ?: stringResource(R.string.voice_hub_none),
                    first = true, onClick = onOpenRealtime, modifier = Modifier.testTag("call-mode-realtime-model")) {
                    if (name == null) StatusPill(stringResource(R.string.voice_hub_setup), PillTone.Warn)
                    RowChevron()
                }
            }
            FooterNote(stringResource(R.string.call_mode_realtime_note), Modifier.padding(top = 6.dp))
        }
        IdleHangup(s.idleMinutes) { catalog.setCallStyle(idleMinutes = it) }
    }
}

/** \u300c\u81ea\u52a8\u6302\u65ad\u300d\u91cc\u9009\u4e2d\u7684\u662f\u54ea\u4e00\u884c:\u73b0\u6210\u7684\u5206\u949f\u6570\u3001\u81ea\u5b9a\u4e49\u3001\u6216\u4e0d\u81ea\u52a8\u6302\u3002 */
internal sealed interface IdleChoice {
    data class Preset(val minutes: Int) : IdleChoice
    data class Custom(val minutes: Int) : IdleChoice
    data object Never : IdleChoice
}

internal fun idleChoiceOf(minutes: Int): IdleChoice = when {
    minutes <= VoiceSelections.NEVER_IDLE -> IdleChoice.Never
    minutes in VoiceSelections.IDLE_PRESETS -> IdleChoice.Preset(minutes)
    else -> IdleChoice.Custom(minutes)
}

/** \u81ea\u5b9a\u4e49\u65f6\u957f\u6846\u91cc\u7684\u5b57\u80fd\u4e0d\u80fd\u5b58:1 \u5230 120 \u5206\u949f\u7684\u6574\u6570\u3002 */
internal fun customIdleMinutes(text: String): Int? =
    text.trim().toIntOrNull()?.takeIf { it in VoiceSelections.MIN_IDLE_MINUTES..VoiceSelections.MAX_IDLE_MINUTES }

/** \u901a\u8bdd\u91cc\u591a\u4e45\u6ca1\u6709\u65b0\u5185\u5bb9\u5c31\u6302\u65ad(\u6807\u51c6\u3001\u5b9e\u65f6\u4e24\u79cd\u901a\u8bdd\u90fd\u7528;AI \u7535\u8bdd\u4e0d\u53d7\u5b83\u7ba1)\u3002 */
@Composable
private fun IdleHangup(minutes: Int, onChange: (Int) -> Unit) {
    val choice = idleChoiceOf(minutes)
    var editing by rememberSaveable { mutableStateOf(false) }
    GroupLabel(stringResource(R.string.call_mode_idle))
    GroupCard {
        VoiceSelections.IDLE_PRESETS.forEachIndexed { i, preset ->
            RadioRow(
                stringResource(R.string.call_mode_idle_minutes, preset), choice == IdleChoice.Preset(preset),
                onClick = { onChange(preset) }, first = i == 0, modifier = Modifier.testTag("call-idle-$preset"),
            )
        }
        RadioRow(
            stringResource(R.string.call_mode_idle_custom), choice is IdleChoice.Custom,
            onClick = { editing = true },
            subtitle = (choice as? IdleChoice.Custom)?.let { stringResource(R.string.call_mode_idle_custom_sub, it.minutes) },
            modifier = Modifier.testTag("call-idle-custom"),
        ) { RowChevron() }
        RadioRow(
            stringResource(R.string.call_mode_idle_never), choice == IdleChoice.Never,
            onClick = { onChange(VoiceSelections.NEVER_IDLE) }, modifier = Modifier.testTag("call-idle-never"),
        )
    }
    FooterNote(stringResource(R.string.call_mode_idle_note), Modifier.padding(top = 6.dp))
    if (editing) {
        CustomIdleDialog(
            initial = (choice as? IdleChoice.Custom)?.minutes ?: (choice as? IdleChoice.Preset)?.minutes ?: VoiceSelections.DEFAULT_IDLE_MINUTES,
            onDismiss = { editing = false },
            onSave = { onChange(it); editing = false },
        )
    }
}

@Composable
private fun CustomIdleDialog(initial: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial.toString()) }
    val value = customIdleMinutes(text)
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.call_mode_idle_dialog_title)) },
        text = {
            OrbitTextField(
                text, { text = it.filter(Char::isDigit).take(3) },
                modifier = Modifier.fillMaxWidth().testTag("call-idle-custom-input"),
                singleLine = true,
                supportingText = { Text(stringResource(R.string.call_mode_idle_dialog_hint)) },
                isError = text.isNotEmpty() && value == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(onClick = { value?.let(onSave) }, enabled = value != null, modifier = Modifier.testTag("call-idle-custom-save")) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
