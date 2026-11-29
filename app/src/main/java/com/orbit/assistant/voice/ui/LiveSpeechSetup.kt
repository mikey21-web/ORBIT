package com.orbit.assistant.voice.ui

import androidx.compose.foundation.clickable
import com.orbit.assistant.ui.components.PickRow
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.PillTone
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.components.SelectChip
import com.orbit.assistant.ui.components.StatusPill
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.voice.AsrLanguage
import com.orbit.assistant.voice.BailianProtocol
import com.orbit.assistant.voice.BailianRegion
import com.orbit.assistant.voice.FunAsrProtocol
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.settings.ui.models.ModelIdStyle
import com.orbit.assistant.settings.ui.models.Page
import com.orbit.assistant.settings.ui.models.listed

/** \u8bbe\u7f6e\u9875\u8bd5\u8fde\u7684\u72b6\u6001:[testing] \u65f6\u6309\u94ae\u8f6c\u5708\u4e0d\u53ef\u70b9,[error] \u662f\u6ca1\u901a\u7684\u539f\u56e0\u3002 */
data class LiveProbeUi(val testing: Boolean = false, val error: String? = null)

/**
 * \u300c\u8fb9\u8bf4\u8fb9\u8f6c\u7684\u8bed\u97f3\u670d\u52a1\u300d\u91cc\u7684\u4e00\u884c:\u6ca1\u8bbe\u7f6e\u8fc7\u65f6\u70b9\u5b83\u8fdb\u8bbe\u7f6e\u9875;\u8bbe\u7f6e\u8fc7\u4ee5\u540e\u70b9\u5706\u5708\u5c31\u7528\u5b83,\u53f3\u8fb9\u300c\u8bbe\u7f6e\u300d\u8fdb\u53bb\u6539\u3002
 * \u8c46\u5305\u3001\u81ea\u5efa Fun-ASR\u3001\u767e\u70bc\u90fd\u957f\u8fd9\u6837\u3002
 */
@Composable
internal fun LiveServiceRow(
    title: String, subtitle: String, selected: Boolean, configured: Boolean, first: Boolean, tag: String,
    onPick: () -> Unit, onOpen: () -> Unit,
) {
    val c = OrbitTheme.colors
    RadioRow(
        title, selected = selected, first = first,
        onClick = { if (configured) onPick() else onOpen() },
        subtitle = subtitle,
        trailing = {
            if (configured) {
                Row(
                    Modifier.clip(OrbitShapes.Pill).clickable(onClick = onOpen).padding(start = 8.dp, top = 6.dp, bottom = 6.dp).testTag(tag),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr(R.string.speech_doubao_edit), style = OrbitType.Value, color = c.ink2)
                    RowChevron()
                }
            } else {
                StatusPill(tr(R.string.settings_not_set), PillTone.Neutral)
                RowChevron()
            }
        },
    )
}

/** \u300c\u5343\u95ee\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b\u300d\u8bbe\u7f6e\u9875\u4e0a\u7684\u4e09\u4e2a\u5206\u9875:\u81ea\u5efa\u670d\u52a1,\u767e\u70bc\u5317\u4eac,\u767e\u70bc\u65b0\u52a0\u5761\u3002 */
enum class FunAsrTab { Local, Beijing, Singapore;
    val region: BailianRegion? get() = when (this) { Local -> null; Beijing -> BailianRegion.Beijing; Singapore -> BailianRegion.Singapore }

    companion object {
        /** \u6253\u5f00\u65f6\u5148\u505c\u5728\u6b63\u5728\u7528(\u6216\u4e0a\u6b21\u7528)\u7684\u90a3\u79cd\u3002 */
        fun of(choice: SpeechChoice?): FunAsrTab = when (choice) {
            is SpeechChoice.Bailian -> if (choice.region == BailianRegion.Singapore) Singapore else Beijing
            else -> Local
        }
    }
}

/** \u5206\u9875\u6807\u7b7e\u548c\u884c\u4e0a\u7684\u8bf4\u6cd5:\u300c\u81ea\u5efa\u300d\u300c\u767e\u70bc·\u5317\u4eac\u300d\u300c\u767e\u70bc·\u65b0\u52a0\u5761\u300d\u3002 */
internal fun funAsrTabName(tab: FunAsrTab): String = when (tab) {
    FunAsrTab.Local -> tr(R.string.speech_funasr_tab_local)
    FunAsrTab.Beijing -> tr(R.string.speech_bailian_tab, tr(R.string.speech_bailian_beijing))
    FunAsrTab.Singapore -> tr(R.string.speech_bailian_tab, tr(R.string.speech_bailian_singapore))
}

/** \u8bbe\u7f6e\u9875\u6bcf\u4e2a\u5206\u9875\u7684\u5df2\u5b58\u5185\u5bb9:\u81ea\u5efa\u670d\u52a1\u7684\u5730\u5740,\u5404\u5730\u57df\u6709\u6ca1\u6709\u5b58 Key\u3001\u4e0a\u6b21\u7684\u6a21\u578b\u548c\u4e1a\u52a1\u7a7a\u95f4 ID\u3002 */
data class FunAsrSaved(
    val url: String? = null,
    val keys: Set<BailianRegion> = emptySet(),
    val models: Map<BailianRegion, String> = emptyMap(),
    val workspaces: Map<BailianRegion, String> = emptyMap(),
    val localLanguage: AsrLanguage = AsrLanguage.Auto,
    val languages: Map<BailianRegion, AsrLanguage> = emptyMap(),
)

/** \u767e\u70bc\u5206\u9875\u300c\u8fde\u63a5\u5e76\u4f7f\u7528\u300d\u4ea4\u4e0a\u6765\u7684:Key \u4e3a\u7a7a\u8868\u793a\u6cbf\u7528\u5df2\u5b58\u7684;[workspace] \u5df2\u89c4\u8303,\u7a7a\u4e32\u7528\u901a\u7528\u63a5\u5165\u70b9\u3002 */
data class BailianInput(val key: String, val model: String, val region: BailianRegion, val workspace: String, val language: AsrLanguage = AsrLanguage.Auto)

/** \u8bc6\u522b\u8bed\u8a00\u7684\u8bf4\u6cd5\u3002 */
internal fun asrLanguageName(language: AsrLanguage): String = tr(
    when (language) {
        AsrLanguage.Auto -> R.string.speech_asr_language_auto
        AsrLanguage.Chinese -> R.string.speech_asr_language_zh
        AsrLanguage.English -> R.string.speech_asr_language_en
        AsrLanguage.Japanese -> R.string.speech_asr_language_ja
        AsrLanguage.Cantonese -> R.string.speech_asr_language_yue
        AsrLanguage.Korean -> R.string.speech_asr_language_ko
    },
)

/** \u300c\u8bc6\u522b\u8bed\u8a00\u300d\u4e00\u7ec4:\u4e00\u6392\u53ef\u9009\u7684\u80f6\u56ca,\u9ed8\u8ba4\u81ea\u52a8\u3002 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LanguagePicker(selected: AsrLanguage, onSelect: (AsrLanguage) -> Unit) {
    GroupLabel(tr(R.string.speech_asr_language))
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().testTag("speech-asr-language"),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        AsrLanguage.entries.forEach { l -> SelectChip(asrLanguageName(l), l == selected, { onSelect(l) }) }
    }
}

/**
 * \u300c\u8bc6\u522b\u8bed\u8a00\u300d\u4e00\u884c:\u70b9\u5f00\u5355\u9009,\u548c\u8bbe\u7f6e\u91cc\u522b\u7684\u300c\u53ea\u8ba4\u51e0\u6863\u300d\u7684\u9879\u540c\u4e00\u79cd\u505a\u6cd5\u3002\u653e\u5728\u5361\u7247\u91cc\u8f93\u5165\u884c\u7684\u4e0b\u9762,
 * \u73b0\u5728\u9009\u7684\u503c\u548c\u4e0a\u9762\u8f93\u5165\u6846\u91cc\u7684\u5b57\u5bf9\u9f50(\u89c1 [PickRow])\u3002
 */
@Composable
internal fun AsrLanguageRow(selected: AsrLanguage, onSelect: (AsrLanguage) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val title = tr(R.string.speech_asr_language)
    PickRow(title, asrLanguageName(selected), onClick = { picking = true }, modifier = Modifier.testTag("asr-language-row"))
    if (picking) OrbitDialog(
        onDismissRequest = { picking = false },
        title = { Text(title) },
        text = {
            Column {
                AsrLanguage.entries.forEachIndexed { i, l ->
                    RadioRow(asrLanguageName(l), selected = l == selected, onClick = { onSelect(l); picking = false }, first = i == 0)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { picking = false }) { Text(tr(R.string.cancel)) } },
    )
}

/**
 * \u300c\u5343\u95ee\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b\u300d\u7684\u8bbe\u7f6e\u9875:\u9876\u4e0a\u4e09\u4e2a\u5206\u9875\u5e76\u6392——\u81ea\u5efa\u3001\u767e\u70bc·\u5317\u4eac\u3001\u767e\u70bc·\u65b0\u52a0\u5761,\u5404\u7ba1\u5404\u7684\u8bbe\u7f6e\u3002
 * \u81ea\u5efa:\u586b\u670d\u52a1\u5730\u5740(\u53ea\u5199\u300c\u4e3b\u673a:\u7aef\u53e3\u300d\u65f6\u6309 ws\u3001\u9ed8\u8ba4\u7aef\u53e3\u8865\u5168)\u3002\u767e\u70bc:API Key(\u5404\u5730\u57df\u4e00\u4efd,\u5df2\u5b58\u7684\u4e0d\u56de\u586b,\u7559\u7a7a\u6cbf\u7528)\u548c\u6a21\u578b\u3002
 * \u300c\u8fde\u63a5\u5e76\u4f7f\u7528\u300d\u5148\u8fde\u4e00\u6b21\u8d70\u4e00\u904d\u5f00\u573a(\u4e0d\u9001\u97f3\u9891),\u901a\u4e86\u624d\u5b58\u4e0b\u5e76\u9009\u7528\u3002
 */
@Composable
fun FunAsrSetupPage(
    start: FunAsrTab, saved: FunAsrSaved, probe: LiveProbeUi,
    onTab: () -> Unit,
    onSaveLocal: (url: String, language: AsrLanguage) -> Unit,
    onSaveBailian: (BailianInput) -> Unit,
    onClearBailian: (BailianRegion) -> Unit,
    onBack: () -> Unit,
) {
    var tab by remember { mutableStateOf(start) }
    Page(tr(R.string.speech_funasr_service), onBack) {
        SegmentedControl(
            FunAsrTab.entries.map(::funAsrTabName), tab.ordinal,
            onSelect = { tab = FunAsrTab.entries[it]; onTab() },
            Modifier.padding(top = 4.dp, bottom = 8.dp).testTag("speech-funasr-tabs"),
        )
        when (val region = tab.region) {
            null -> LocalFunAsr(saved.url, saved.localLanguage, probe, onSaveLocal)
            // \u6362\u5730\u57df\u65f6\u6574\u5757\u91cd\u5efa,\u8f93\u5165\u6846\u4e0d\u628a\u4e00\u4e2a\u5730\u57df\u7684\u5b57\u5e26\u5230\u53e6\u4e00\u4e2a
            else -> androidx.compose.runtime.key(region) {
                BailianFunAsr(
                    region, region in saved.keys, saved.models[region] ?: BailianProtocol.DEFAULT_MODEL, saved.workspaces[region].orEmpty(),
                    saved.languages[region] ?: AsrLanguage.Auto,
                    probe, onSaveBailian, onClearBailian,
                )
            }
        }
    }
}

@Composable
private fun LocalFunAsr(savedUrl: String?, savedLanguage: AsrLanguage, probe: LiveProbeUi, onSave: (String, AsrLanguage) -> Unit) {
    val c = OrbitTheme.colors
    var address by remember { mutableStateOf(savedUrl.orEmpty()) }
    var language by remember { mutableStateOf(savedLanguage) }
    val url = FunAsrProtocol.normalize(address)
    Text(tr(R.string.speech_funasr_setup_hint), Modifier.padding(top = 4.dp, bottom = 4.dp), style = OrbitType.Body, color = c.ink2)
    // \u4e24\u79cd\u6a21\u578b\u5404\u600e\u4e48\u90e8\u7f72\u5199\u5728\u4ed3\u5e93\u6587\u6863\u91cc;\u6ca1\u6709\u80fd\u6253\u5f00\u7f51\u9875\u7684\u5e94\u7528\u65f6 openUri \u4f1a\u629b\u9519,\u8fd9\u65f6\u4ec0\u4e48\u90fd\u4e0d\u505a
    val context = androidx.compose.ui.platform.LocalContext.current
    Text(
        tr(R.string.speech_funasr_deploy_guide),
        Modifier.clip(OrbitShapes.Pill).clickable { runCatching { com.orbit.assistant.ui.openInBrowser(context, FunAsrProtocol.DEPLOY_GUIDE) } }
            .padding(vertical = 6.dp).testTag("speech-funasr-guide"),
        style = OrbitType.Body, color = c.accent,
    )
    GroupLabel(tr(R.string.speech_funasr_server))
    GroupCard {
        InputRow(
            tr(R.string.speech_funasr_address), address, { address = it }, tr(R.string.speech_funasr_enter_address),
            first = true, keyboard = KeyboardType.Uri, labelWidth = 84.dp, modifier = Modifier.testTag("speech-funasr-address"),
        )
    }
    if (address.isNotBlank() && url == null) FooterNote(tr(R.string.speech_funasr_invalid), Modifier.padding(top = 8.dp), color = c.bad)
    else if (url != null && url != address.trim()) FooterNote(url, Modifier.padding(top = 8.dp))
    LanguagePicker(language) { language = it }
    FooterNote(tr(R.string.speech_funasr_privacy), Modifier.padding(top = 8.dp))
    OrbitButton(
        tr(if (probe.testing) R.string.speech_live_testing else R.string.speech_live_save),
        onClick = { url?.let { onSave(it, language) } },
        Modifier.fillMaxWidth().padding(top = 8.dp).testTag("speech-funasr-save"),
        enabled = url != null && !probe.testing,
    )
    probe.error?.let { FooterNote(it, Modifier.padding(top = 8.dp).testTag("speech-live-failed"), color = c.bad) }
}

@Composable
private fun BailianFunAsr(
    region: BailianRegion, configured: Boolean, savedModel: String, savedWorkspace: String, savedLanguage: AsrLanguage, probe: LiveProbeUi,
    onSave: (BailianInput) -> Unit, onClear: (BailianRegion) -> Unit,
) {
    val c = OrbitTheme.colors
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(savedModel) }
    var workspaceText by remember { mutableStateOf(savedWorkspace) }
    var language by remember { mutableStateOf(savedLanguage) }
    val workspace = BailianProtocol.workspace(workspaceText)
    val modelOk = BailianProtocol.validModel(model)
    Text(tr(R.string.speech_bailian_setup_hint), Modifier.padding(top = 4.dp, bottom = 4.dp), style = OrbitType.Body, color = c.ink2)
    GroupLabel(tr(R.string.speech_doubao_credentials))
    GroupCard {
        InputRow(
            "API Key", key, { key = it },
            tr(if (configured) R.string.speech_bailian_keep_key else R.string.speech_bailian_enter_key),
            first = true, secret = true, labelWidth = 116.dp, modifier = Modifier.testTag("speech-bailian-key"),
        )
        InputRow(
            tr(R.string.speech_bailian_workspace), workspaceText, { workspaceText = it }, tr(R.string.speech_bailian_workspace_hint),
            labelWidth = 116.dp, modifier = Modifier.testTag("speech-bailian-workspace"),
        )
    }
    when {
        workspace == null -> FooterNote(tr(R.string.speech_bailian_workspace_invalid), Modifier.padding(top = 8.dp), color = c.bad)
        else -> FooterNote(
            if (workspace.isEmpty()) tr(R.string.speech_bailian_workspace_note) else region.endpoint(workspace).removeSuffix("/api-ws/v1/inference"),
            Modifier.padding(top = 8.dp),
        )
    }
    GroupLabel(tr(R.string.speech_bailian_model_label))
    GroupCard {
        val listed = BailianProtocol.MODELS
        listed.forEachIndexed { i, id ->
            RadioRow(id, selected = model == id, first = i == 0, onClick = { model = id }, titleStyle = ModelIdStyle)
        }
        InputRow(
            tr(R.string.speech_bailian_other_model), if (model in listed) "" else model,
            { model = it.trim().ifEmpty { BailianProtocol.DEFAULT_MODEL } }, BailianProtocol.DEFAULT_MODEL, labelWidth = 116.dp,
        )
    }
    LanguagePicker(language) { language = it }
    FooterNote(tr(R.string.speech_bailian_privacy), Modifier.padding(top = 8.dp))
    OrbitButton(
        tr(if (probe.testing) R.string.speech_live_testing else R.string.speech_live_save),
        onClick = { workspace?.let { onSave(BailianInput(key.trim(), model.trim(), region, it, language)) }; key = "" },
        Modifier.fillMaxWidth().padding(top = 8.dp).testTag("speech-bailian-save"),
        enabled = !probe.testing && modelOk && workspace != null && (key.isNotBlank() || configured),
    )
    probe.error?.let { FooterNote(it, Modifier.padding(top = 8.dp).testTag("speech-live-failed"), color = c.bad) }
    if (configured) {
        Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
            Text(
                tr(R.string.speech_bailian_remove),
                Modifier.clip(OrbitShapes.Pill).clickable(onClick = { onClear(region) }).padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("speech-bailian-remove"),
                style = OrbitType.Body, color = c.bad,
            )
        }
    }
}
