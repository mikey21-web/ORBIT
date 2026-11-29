package com.orbit.assistant.settings.ui.models

import android.net.Uri
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.core.model.ApiKeyText
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderKeySites
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.SelectChip
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.openInBrowser

/** \u6dfb\u52a0\u670d\u52a1\u5546:\u5148\u662f\u300c\u7528\u8d26\u53f7\u767b\u5f55\u300d\u4e00\u7ec4(\u4e0d\u7528\u586b Key),\u518d\u662f\u586b Key \u7684:\u9884\u8bbe\u80f6\u56ca → (\u81ea\u5b9a\u4e49\u65f6)\u63a5\u53e3\u7c7b\u578b\u548c\u5730\u5740 → API Key →\u300c\u6d4b\u8bd5\u5e76\u4fdd\u5b58\u300d\u3002 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddProviderForm(ui: ModelSetupUi, actions: ModelSetupActions, standalone: Boolean = false) {
    val c = OrbitTheme.colors
    val f = ui.form
    var showKey by remember { mutableStateOf(false) }
    var confirmUntested by remember { mutableStateOf(false) }
    if (!standalone) {
        Text(
            ModelsCopy.ADD_PROVIDER, Modifier.padding(top = 16.dp, bottom = 8.dp),
            style = OrbitType.Body, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        )
    }
    GroupLabel(stringResource(R.string.preset_choose_title))
    val presets = listOf(
        ProviderPresets.all.first { it.label == "OpenAI" } to stringResource(R.string.preset_openai_sub),
        ProviderPresets.all.first { it.label == "DeepSeek" } to stringResource(R.string.preset_deepseek_sub),
        ProviderPresets.all.first { it.label == "OpenRouter" } to stringResource(R.string.preset_openrouter_sub),
        ProviderPresets.custom to stringResource(R.string.preset_custom_sub),
    )
    Column(
        Modifier.fillMaxWidth().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        presets.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (preset, subtitle) ->
                    ProviderChoiceCard(
                        title = if (preset == ProviderPresets.custom) stringResource(R.string.preset_custom) else preset.label,
                        subtitle = subtitle,
                        badge = when (preset.label) {
                            "OpenAI" -> "O"
                            "DeepSeek" -> "D"
                            "OpenRouter" -> "R"
                            else -> "+"
                        },
                        selected = f.preset == preset.label,
                        onClick = { actions.selectPreset(preset.label) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preset-${if (preset == ProviderPresets.custom) "Custom" else preset.label}"),
                    )
                }
            }
        }
    }
    GroupCard {
        if (f.isCustom) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(ModelSetupCopy.KIND, Modifier.padding(end = 12.dp), style = OrbitType.Body, color = c.ink)
                // \u56db\u79cd\u63a5\u53e3\u4e00\u884c\u653e\u4e0d\u4e0b\u65f6\u6298\u5230\u4e0b\u4e00\u884c
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProviderConfig.Kind.withApiKey.forEach { k -> SelectChip(ModelsCopy.kindLabel(k), f.kind == k, { actions.setKind(k) }, small = true) }
                }
            }
        }
        if (f.isCloudflare) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 4.dp)
            ) {
                Text(
                    stringResource(R.string.model_setup_account_id),
                    style = OrbitType.Body, color = c.ink,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(c.fill, OrbitShapes.Button)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (f.accountId.isEmpty()) {
                        Text(
                            stringResource(R.string.model_setup_account_id_placeholder),
                            style = OrbitType.Body, color = c.ink3,
                        )
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        value = f.accountId,
                        onValueChange = actions.setAccountId,
                        modifier = Modifier.fillMaxWidth().testTag("setup-account-id"),
                        singleLine = true,
                        textStyle = OrbitType.Body.copy(
                            color = c.ink,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(c.accent),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            autoCorrectEnabled = false,
                        ),
                    )
                }
            }
        } else if (f.urlEditable) {
            InputRow(
                ModelSetupCopy.BASE_URL, f.baseUrl, actions.setBaseUrl, "https://…", first = !f.isCustom,
                keyboard = KeyboardType.Uri, modifier = Modifier.testTag("setup-base-url"),
            )
        }
        if (f.isCustom) {
            // \u53ef\u4e0d\u586b:\u63d0\u793a\u91cc\u76f4\u63a5\u5199\u51fa\u4e0d\u586b\u65f6\u7528\u7684\u540d\u5b57(\u5730\u5740\u7684\u4e3b\u673a\u540d)
            InputRow(
                ModelSetupCopy.NAME, f.name, actions.setName,
                if (f.urlProblem == null) f.defaultName else ModelSetupCopy.NAME_HINT,
                modifier = Modifier.testTag("setup-name"),
            )
        } else {
            InputRow(
                stringResource(R.string.provider_nickname_label),
                f.nickname,
                actions.setNickname,
                stringResource(R.string.provider_nickname_hint),
                first = !f.urlEditable && !f.isCloudflare,
                modifier = Modifier.testTag("setup-nickname"),
            )
        }
        // ── API Key input — multi-line, large, prominent ──────────────────
        val parsedKeys = remember(f.apiKey) { com.orbit.assistant.core.model.KeyPoolManager.shared.parseKeys(f.apiKey) }
        val poolActive = parsedKeys.size > 1
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = if (!f.urlEditable) 0.dp else 0.dp, bottom = 2.dp)
        ) {
            if (!f.urlEditable) Hairline(start = 0.dp)
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    ModelSetupCopy.API_KEY,
                    style = OrbitType.Body, color = c.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (showKey) stringResource(R.string.hide) else stringResource(R.string.show),
                    Modifier.clickable { showKey = !showKey }.padding(start = 8.dp),
                    fontSize = 13.sp, color = c.accent,
                )
            }
            // Large text area for single or multi-key paste
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(c.fill, OrbitShapes.Button)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (f.apiKey.isEmpty()) {
                    Text(
                        if (f.keyRequired) ModelSetupCopy.KEY_POOL_HINT
                        else ModelSetupCopy.KEY_OPTIONAL,
                        style = OrbitType.Body, color = c.ink3, lineHeight = 20.sp,
                    )
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = f.apiKey,
                    onValueChange = { raw ->
                        val accepted = com.orbit.assistant.core.model.ApiKeyText.accept(raw)
                        actions.setApiKey(accepted.text)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("setup-api-key"),
                    minLines = 2,
                    maxLines = 5,
                    textStyle = OrbitType.Body.copy(
                        color = c.ink,
                        fontFamily = if (!showKey) null else androidx.compose.ui.text.font.FontFamily.Monospace,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(c.accent),
                    visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None
                                           else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                )
            }
            // Live pool feedback
            when {
                poolActive -> Text(
                    KeyPoolCopy.detectedSetup(parsedKeys.size),
                    Modifier.padding(top = 6.dp).testTag("setup-key-notice"),
                    style = OrbitType.Caption, color = c.ok,
                )
                f.keyNotice == com.orbit.assistant.core.model.ApiKeyText.Notice.IllegalCharacters -> Text(
                    ModelSetupCopy.KEY_ILLEGAL,
                    Modifier.padding(top = 6.dp).testTag("setup-key-notice-illegal"),
                    style = OrbitType.Caption, color = c.bad,
                )
                f.keyNotice == com.orbit.assistant.core.model.ApiKeyText.Notice.InvisibleRemoved -> Text(
                    ModelSetupCopy.KEY_INVISIBLE_REMOVED,
                    Modifier.padding(top = 6.dp).testTag("setup-key-notice"),
                    style = OrbitType.Caption, color = c.ink2,
                )
                f.apiKey.isNotBlank() -> Text(
                    stringResource(R.string.model_key_one_ready),
                    Modifier.padding(top = 6.dp),
                    style = OrbitType.Caption, color = c.ok,
                )
            }
            // \u6309\u5730\u5740\u8ba4\u5f97\u51fa\u670d\u52a1\u5546\u65f6,\u7ed9\u5b98\u65b9 Key \u7533\u8bf7\u9875\u7684\u76f4\u8fbe\u94fe\u63a5;\u8ba4\u4e0d\u51fa\u4e0d\u663e\u793a
            ProviderKeySites.forBaseUrl(f.baseUrl)?.let { url ->
                val context = LocalContext.current
                Text(
                    ModelSetupCopy.KEY_WEBSITE,
                    Modifier.padding(top = 6.dp).clickable { openInBrowser(context, url) }.testTag("setup-key-website"),
                    style = OrbitType.Caption, color = c.accent,
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        if (f.showModel) {
            InputRow(
                ModelSetupCopy.MODEL_NAME, f.model, actions.setModel, ModelSetupCopy.modelExample(f.exampleKind),
                keyboard = KeyboardType.Uri, modifier = Modifier.testTag("setup-model"),
            )
        }
    }
    // \u5217\u8868\u91cc\u6ca1\u6709\u8981\u7684\u6a21\u578b\u3001\u6216\u8fd9\u5bb6\u4e0d\u63d0\u4f9b\u5217\u8868\u65f6,\u968f\u65f6\u53ef\u4ee5\u81ea\u5df1\u586b(\u6ca1\u5217\u51fa\u6a21\u578b\u65f6\u90a3\u4e00\u680f\u5df2\u7ecf\u5728\u4e86)
    if (!f.noList) {
        Text(
            if (f.manual) ModelSetupCopy.MANUAL_OFF else ModelSetupCopy.MANUAL_ON,
            Modifier.padding(start = 16.dp, top = 8.dp).clickable { actions.setManual(!f.manual) }.padding(vertical = 4.dp).testTag("setup-manual-model"),
            style = OrbitType.Caption, color = c.accent,
        )
    }
    if (f.manual && !f.noList) {
        FooterNote(tr(R.string.model_manual_catalog_note), Modifier.testTag("setup-manual-note"))
    }
    f.urlProblem?.takeIf { f.urlEditable && f.baseUrl.isNotBlank() }?.let { FooterNote(it, color = c.bad) }
    f.suggestedPreset?.let { preset -> PresetSuggestion(f, preset.label) { actions.selectPreset(preset.label) } }
    if (f.noList) {
        FooterNote(tr(R.string.model_no_catalog_note), Modifier.testTag("setup-no-list"))
    }
    if (f.isSelfHosted) FooterNote(ModelSetupCopy.SELF_HOSTED_NOTE, Modifier.testTag("setup-self-hosted"))
    f.unencryptedWarning?.let { FooterNote(it, Modifier.testTag("setup-url-unencrypted"), color = c.warn) }
    OrbitButton(
        if (f.test == ListState.Running) ModelSetupCopy.TESTING else ModelSetupCopy.TEST_AND_SAVE,
        actions.testAndSave, Modifier.fillMaxWidth().padding(top = 2.dp).testTag("setup-test"),
        kind = ButtonKind.Secondary, size = ButtonSize.Medium, enabled = f.canTest,
    )
    (f.test as? ListState.Failed)?.let { failed ->
        Text(
            ModelSetupCopy.failed(failed.message), Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).testTag("setup-test-failed"),
            style = OrbitType.Caption, color = c.bad,
        )
    }
    // \u8bd5\u4e0d\u6210\u53c8\u60f3\u5148\u5b58\u4e0b\u7684:\u505a\u6210\u6309\u94ae,\u4e0d\u8981\u85cf\u6210\u4e00\u884c\u5c0f\u5b57——\u5b83\u662f\u4e2a\u771f\u5b9e\u7684\u52a8\u4f5c,\u4e0d\u662f\u8bf4\u660e
    OrbitButton(
        ModelSetupCopy.SAVE_UNTESTED, { confirmUntested = true },
        Modifier.fillMaxWidth().padding(top = 6.dp).testTag("setup-save-untested"),
        kind = ButtonKind.Tonal, size = ButtonSize.Small, enabled = f.canSaveUntested,
    )
    if (confirmUntested) OrbitDialog(
        onDismissRequest = { confirmUntested = false },
        title = { Text(ModelSetupCopy.SAVE_UNTESTED_TITLE) },
        text = { Text(ModelSetupCopy.SAVE_UNTESTED_BODY) },
        confirmButton = {
            TextButton({
                confirmUntested = false
                actions.saveUntested()
            }) { Text(ModelSetupCopy.SAVE_UNTESTED_CONFIRM) }
        },
        dismissButton = {
            TextButton({ confirmUntested = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
    FooterNote(tr(R.string.model_test_catalog_note), Modifier.padding(top = 6.dp))
}

/**
 * API Key \u8fd9\u4e00\u680f\u4e0b\u9762\u7684\u4e00\u53e5:\u96f6\u5bbd\u88ab\u53bb\u6389\u65f6\u7528\u6b21\u8981\u6587\u5b57\u8272,\u6362\u884c\u6216\u5176\u5b83\u653e\u4e0d\u8fdb\u8bf7\u6c42\u5934\u7684\u5b57\u7b26\u7528\u9519\u8bef\u8272\u3002
 * \u548c\u8868\u5355\u4e0a\u5176\u5b83 [FooterNote] \u540c\u4e00\u5957\u5b57\u53f7\u3002
 */
@Composable
internal fun ApiKeyNoticeNote(notice: ApiKeyText.Notice, tag: String = "setup-key-notice") {
    val c = OrbitTheme.colors
    when (notice) {
        ApiKeyText.Notice.None -> Unit
        ApiKeyText.Notice.InvisibleRemoved ->
            FooterNote(ModelSetupCopy.KEY_INVISIBLE_REMOVED, Modifier.testTag(tag), color = c.ink2)
        ApiKeyText.Notice.IllegalCharacters ->
            FooterNote(ModelSetupCopy.KEY_ILLEGAL, Modifier.testTag("$tag-illegal"), color = c.bad)
    }
}

/** \u81ea\u5b9a\u4e49\u586b\u7684\u662f\u67d0\u5bb6\u7684\u5b98\u65b9\u5730\u5740:\u5efa\u8bae\u6539\u7528\u90a3\u5bb6\u7684\u9884\u8bbe(\u4e0d\u62e6\u7740),\u63a5\u53e3\u7c7b\u578b\u5bf9\u4e0d\u4e0a\u65f6\u4e00\u5e76\u8bf4;\u70b9\u4e00\u4e0b\u5c31\u6362\u8fc7\u53bb,Key \u7559\u7740\u3002 */
@Composable
private fun PresetSuggestion(f: AddForm, label: String, onUse: () -> Unit) {
    val c = OrbitTheme.colors
    FooterNote(ModelSetupCopy.presetSuggestion(f), Modifier.padding(top = 2.dp).testTag("setup-preset-hint"), color = c.warn)
    Text(
        ModelSetupCopy.usePreset(label),
        Modifier.padding(start = 16.dp, bottom = 12.dp).clickable(onClick = onUse).testTag("setup-use-preset").padding(vertical = 4.dp),
        style = OrbitType.Label, color = c.accent,
    )
}

@Composable
private fun ProviderChoiceCard(
    title: String,
    subtitle: String,
    badge: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = OrbitTheme.colors
    Box(
        modifier
            .height(92.dp)
            .background(if (selected) c.accentSoft else c.surface, OrbitShapes.Card)
            .border(1.dp, if (selected) c.accent else c.edge, OrbitShapes.Card)
            .clickable(onClick = onClick)
            .padding(14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(if (selected) c.accent else c.fill, OrbitShapes.Tile),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    badge,
                    color = if (selected) c.onAccent else c.ink,
                    style = OrbitType.BodyStrong,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = OrbitType.BodyStrong, color = c.ink, maxLines = 1)
                Text(subtitle, style = OrbitType.Caption, color = c.ink3, maxLines = 2)
            }
            if (selected) {
                Spacer(Modifier.size(8.dp))
                Box(Modifier.size(8.dp).background(c.accent, OrbitShapes.Micro))
            }
        }
    }
}
