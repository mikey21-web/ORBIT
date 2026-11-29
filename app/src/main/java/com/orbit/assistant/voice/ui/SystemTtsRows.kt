package com.orbit.assistant.voice.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.orbit.assistant.R
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.ui.components.ActionSheet
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.SheetAction
import com.orbit.assistant.ui.components.SheetTrailing
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.voice.SystemTtsDiscovery
import com.orbit.assistant.voice.SystemTtsEngineInfo
import com.orbit.assistant.voice.SystemTtsVoiceInfo
import com.orbit.assistant.voice.model.TtsSelectionController
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import java.util.Locale

/**
 * \u6362\u7cfb\u7edf\u6717\u8bfb\u7528\u7684\u5f15\u64ce:\u5148\u628a\u5f15\u64ce\u5199\u8fdb\u76ee\u5f55,\u5199\u6210\u4e86\u624d\u628a\u97f3\u8272\u6e05\u56de\u9ed8\u8ba4(\u97f3\u8272\u540d\u53ea\u5728\u4e00\u4e2a\u5f15\u64ce\u91cc\u6709\u6548);
 * \u5199\u5931\u8d25\u65f6\u5f15\u64ce\u548c\u97f3\u8272\u90fd\u4fdd\u6301\u539f\u6837\u3002\u91cd\u9009\u5f53\u524d\u5f15\u64ce\u4e0d\u52a8\u97f3\u8272\u3002
 */
internal fun chooseSystemTtsEngine(tts: TtsSelectionController, settings: VoiceSettings, engine: String): Boolean {
    val changed = try {
        tts.setSystemEngine(engine)
    } catch (e: Exception) {
        // \u76ee\u5f55\u8bfb\u4e0d\u51fa\u3001\u5199\u4e0d\u8fdb(VoiceCatalogStore.commit \u7684\u68c0\u67e5)\u6216\u7cfb\u7edf\u6717\u8bfb\u6ca1\u767b\u8bb0:\u4ec0\u4e48\u90fd\u4e0d\u6539
        return false
    }
    if (changed) settings.setVoice("")
    return changed
}

/** \u5f15\u64ce\u9762\u677f\u91cc\u6bcf\u9879\u7684\u6587\u5b57:\u540c\u540d\u7684\u5f15\u64ce\u540e\u9762\u5e26\u4e0a\u5305\u540d,\u5206\u5f97\u6e05\u662f\u54ea\u4e2a\u3002 */
internal fun engineLabels(engines: List<SystemTtsEngineInfo>): Map<String, String> {
    val duplicated = engines.groupBy { it.label }.filterValues { it.size > 1 }.keys
    return engines.associate { it.packageName to if (it.label in duplicated) "${it.label} (${it.packageName})" else it.label }
}

/**
 * \u5185\u7f6e\u7cfb\u7edf\u6717\u8bfb\u7684\u300c\u5f15\u64ce\u300d\u300c\u97f3\u8272\u300d\u4e24\u884c\u3002\u5f15\u64ce\u5217\u624b\u673a\u4e0a\u767b\u8bb0\u7684\u8bed\u97f3\u5408\u6210\u5f15\u64ce,\u97f3\u8272\u5217\u6240\u9009\u5f15\u64ce\u5df2\u88c5\u597d\u7684\u97f3\u8272,
 * \u90fd\u5728\u540e\u53f0\u67e5,\u67e5\u4e0d\u5230\u65f6\u53ea\u7ed9\u300c\u9ed8\u8ba4\u300d\u3002\u884c\u548c\u9762\u677f\u53ea\u8ba4\u516c\u5f00\u63a5\u53e3\u7ed9\u7684\u540d\u5b57,\u4e0d\u5bf9\u4efb\u4f55\u5382\u5546\u7684\u5f15\u64ce\u7279\u6b8a\u5904\u7406\u3002
 * \u7ed9\u4e86 [onAudition] \u65f6\u97f3\u8272\u9762\u677f\u6bcf\u9879\u5e26\u8bd5\u542c\u6309\u94ae;\u64ad\u653e\u5f52\u8c03\u7528\u65b9,\u9762\u677f\u5173\u6389\u65f6\u8c03 [onVoicesClosed] \u8ba9\u5b83\u505c\u4e0b\u3002
 */
@Composable
internal fun SystemTtsRows(
    voiceModels: VoiceModelEnvironment,
    settings: VoiceSettings,
    onChanged: () -> Unit,
    onAudition: ((SystemTtsVoiceInfo) -> Unit)? = null,
    onVoicesClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val state by settings.state.collectAsState()
    val catalog by voiceModels.catalog.state.collectAsState()
    val engine = remember(catalog) { voiceModels.tts.systemEngine() }
    val engines by produceState(emptyList<SystemTtsEngineInfo>()) { value = SystemTtsDiscovery.engines(context) }
    val voices by produceState<List<SystemTtsVoiceInfo>?>(null, engine) {
        value = null
        val preferred = AppLanguage.resolved(context).speechTag?.let(Locale::forLanguageTag) ?: Locale.getDefault()
        value = SystemTtsDiscovery.voices(context, engine, preferred)
    }
    var enginesOpen by remember { mutableStateOf(false) }
    var voicesOpen by remember { mutableStateOf(false) }
    val labels = engineLabels(engines)

    ListRow(
        null, tr(R.string.voice_tts_engine), first = true, onClick = { enginesOpen = true },
        modifier = Modifier.testTag("tts-engine"),
    ) {
        RowValue(if (engine.isBlank()) tr(R.string.voice_engine_default) else labels[engine] ?: engine)
        RowChevron()
    }
    if (enginesOpen) {
        val actions = listOf(SheetAction(tr(R.string.voice_engine_default)) {
            if (chooseSystemTtsEngine(voiceModels.tts, settings, "")) onChanged()
        }) + engines.map { info ->
            SheetAction(labels[info.packageName] ?: info.label) {
                if (chooseSystemTtsEngine(voiceModels.tts, settings, info.packageName)) onChanged()
            }
        }
        ActionSheet(tr(R.string.voice_tts_engine), actions) { enginesOpen = false }
    }

    val current = voices?.firstOrNull { it.name == state.voice }
    ListRow(null, tr(R.string.voice_voice), onClick = { voicesOpen = true }, modifier = Modifier.testTag("tts-voice")) {
        RowValue(if (state.voice.isBlank()) tr(R.string.voice_voice_default) else current?.displayName ?: state.voice)
        RowChevron()
    }
    if (voicesOpen) {
        val actions = listOf(SheetAction(tr(R.string.voice_voice_default), searchable = false) {
            settings.setVoice("")
            onChanged()
        }) + voices.orEmpty().map { voice ->
            SheetAction(
                voice.displayName,
                trailing = onAudition?.let { play -> SheetTrailing(OrbitIcons.Sound, tr(R.string.voice_audition, voice.displayName)) { play(voice) } },
            ) {
                settings.setVoice(voice.name)
                onChanged()
            }
        }
        ActionSheet(tr(R.string.voice_voice), actions, searchHint = tr(R.string.search)) {
            voicesOpen = false
            onVoicesClosed()
        }
    }
}
