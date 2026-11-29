package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ModelContextSettings
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.settings.VoiceChoice
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u670d\u52a1\u5546:\u6bcf\u5bb6\u4e00\u884c(\u5199\u660e\u5728\u7ed9\u54ea\u4e9b\u7528\u9014\u5e72\u6d3b),\u52a0\u300c\u6dfb\u52a0\u670d\u52a1\u5546\u300d;\u6ca1\u6709\u670d\u52a1\u5546\u6216\u70b9\u4e86\u6dfb\u52a0\u65f6,\u8868\u5355\u5c31\u644a\u5728\u8fd9\u91cc\u3002 */
@Composable
internal fun ProvidersSection(ui: ModelSetupUi, actions: ModelSetupActions) {
    val c = OrbitTheme.colors
    if (ui.providers.isNotEmpty()) {
        GroupCard {
            ui.providers.forEachIndexed { i, p ->
                val line = if (ui.signedOut(p)) ModelsCopy.CHATGPT_SIGNED_OUT else ModelsCopy.providerLine(p, ui.listing[p.id], ui.rolesOf(p))
                // \u6709\u7528\u7740\u5374\u6ca1\u8bd5\u901a\u8fc7\u7684\u6a21\u578b\u3001\u6216\u8df3\u8fc7\u6d4b\u8bd5\u5b58\u4e0b\u4e14\u5df2\u7ecf\u5728\u7528:\u8fd9\u4e00\u884c\u5c31\u63d0\u9192\u300c\u6ca1\u6d4b\u8bd5\u901a\u8fc7\u300d
                val warning = ModelsCopy.UNVERIFIED.takeIf {
                    ui.unverified(p).isNotEmpty() || (ui.untested(p) && ui.rolesOf(p).isNotEmpty())
                }
                ProviderRow(p, line, first = i == 0, warning = warning) { actions.openProvider(p.id) }
            }
            if (!ui.showForm) {
                ListRow(
                    OrbitIcons.Plus, ModelsCopy.ADD_PROVIDER, titleColor = c.accent, tone = TileTone.Accent,
                    onClick = actions.openForm,
                )
            }
        }
    }
    ProbeNote(ui, actions)
    if (ui.providers.isEmpty()) AddProviderForm(ui, actions)
    FooterNote(ModelsCopy.KEY_NOTE)
}

/** \u5b58\u4e0b\u670d\u52a1\u5546\u65f6\u7684\u8bf4\u660e;\u63a8\u8350\u7684\u6a21\u578b\u6ca1\u8bd5\u901a\u8fc7\u3001\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b\u65f6,\u7ed9\u300c\u9009\u4e3b\u6a21\u578b\u300d(\u9009\u7684\u65f6\u5019\u5148\u8bd5\u8c03\u7528)\u3002 */
@Composable
internal fun ProbeNote(ui: ModelSetupUi, actions: ModelSetupActions) {
    val c = OrbitTheme.colors
    // \u9996\u6b21\u4e0a\u624b:\u670d\u52a1\u5546\u4e00\u5b58\u4e0b,\u644a\u5f00\u7684\u8868\u5355\u5c31\u6536\u8d77\u4e86,\u63a8\u8350\u7684\u6a21\u578b\u8fd8\u5728\u8bd5\u8c03\u7528,\u8fd9\u91cc\u63a5\u7740\u8bf4\u4e00\u58f0
    if (ui.form.test == ListState.Running && !ui.formOpen && ui.providers.isNotEmpty()) {
        FooterNote(ModelSetupCopy.TESTING, Modifier.testTag("setup-probe-running"))
    }
    ui.probeNote?.let { FooterNote(it, Modifier.testTag("setup-probe-note"), color = c.warn) }
    // \u521a\u5b58\u4e0b\u7684\u90a3\u5bb6\u4e00\u4e2a\u6a21\u578b\u90fd\u6ca1\u8bd5\u901a\u8fc7:\u76f4\u63a5\u53bb\u9009\u4e3b\u6a21\u578b(\u9009\u7684\u65f6\u5019\u5148\u8bd5\u8c03\u7528)
    if (ui.pickToProbe != null && !ui.roles.hasMain) {
        Text(
            ModelSetupCopy.PICK_MAIN,
            Modifier.padding(start = 16.dp, bottom = 12.dp).clickable { actions.pickRole(ModelRole.Main) }.testTag("setup-pick-main").padding(vertical = 4.dp),
            style = OrbitType.Label, color = c.accent,
        )
    }
}

/** \u5bf9\u8bdd\u548c\u58f0\u97f3\u6a21\u578b\u5171\u7528\u4e00\u7ec4\u7528\u9014\u5361\u3002 */
@Composable
internal fun RolesSection(ui: ModelSetupUi, onPick: (ModelRole) -> Unit, onReasoning: (ModelRole, String?) -> Unit,
    onContext: ((String, ModelContextSettings) -> Boolean)? = null,
    onVoice: (() -> Unit)? = null, voiceChoice: VoiceChoice? = null,
) {
    GroupCard {
        ModelRole.entries.forEachIndexed { i, role ->
            RoleCard(ModelsCopy.roleIcon(role), ModelsCopy.roleLabel(role), ModelsCopy.roleLine(ui, role), first = i == 0, tag = "role-${role.name.lowercase()}") {
                onPick(role)
            }
            if (ui.roles[role] == RoleChoice.SameAsMain) {
                ReasoningControl(ui, role) { onReasoning(role, it) }
            } else {
                val reasoning = hasReasoningAction(ui, role)
                val context = onContext != null && hasModelContextControl(ui, role)
                if (reasoning || context) {
                    Column(Modifier.padding(start = 70.dp, end = 16.dp)) {
                        Hairline(start = 0.dp)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (reasoning) ReasoningControl(ui, role, Modifier.weight(1f)) { onReasoning(role, it) }
                            if (reasoning && context) Box(Modifier.width(0.5.dp).height(14.dp).background(OrbitTheme.colors.hair))
                            if (onContext != null && context) ModelContextControl(ui, role, onContext, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (onVoice != null) {
            RoleCard(
                ModelsCopy.VOICE_ICON, stringResource(R.string.role_voice), ModelsCopy.voiceLine(ui.providers, voiceChoice),
                tag = "role-voice", onClick = onVoice,
            )
        }
    }
}

/** \u8bed\u97f3\u8f6c\u6587\u5b57\u72ec\u7acb\u8bbe\u7f6e\u3002 */
@Composable
internal fun SpeechSection(ui: ModelSetupUi, onSpeech: (() -> Unit)?) {
    if (onSpeech == null) return
    GroupCard {
        ListRow(ModelsCopy.SPEECH_ICON, stringResource(R.string.role_speech), first = true, onClick = onSpeech) {
            RowValue(ModelsCopy.speechLine(ui).title)
            RowChevron()
        }
    }
}

/** \u56fe\u7247\u6a21\u578b:\u751f\u6210/\u6539\u56fe\u7528\u7684\u6a21\u578b,\u548c\u8bed\u97f3\u4e00\u6837\u5355\u72ec\u4e00\u884c\u3002 */
@Composable
internal fun ImageModelSection(ui: ModelSetupUi, onImage: (() -> Unit)?) {
    if (onImage == null) return
    GroupCard {
        ListRow(ModelsCopy.IMAGE_ICON, stringResource(R.string.role_image), first = true, onClick = onImage) {
            RowValue(ModelsCopy.imageLine(ui).title)
            RowChevron()
        }
    }
}

/** \u89c6\u9891\u6a21\u578b:\u751f\u6210\u77ed\u89c6\u9891\u7528\u7684\u6a21\u578b,\u548c\u56fe\u7247\u4e00\u6837\u5355\u72ec\u4e00\u884c\u3002 */
@Composable
internal fun VideoModelSection(onVideo: (() -> Unit)?) {
    if (onVideo == null) return
    GroupCard {
        ListRow(ModelsCopy.VIDEO_ICON, stringResource(R.string.role_video), first = true, onClick = onVideo) {
            RowValue(ModelsCopy.videoLine().title)
            RowChevron()
        }
    }
}

/** \u7edf\u4e00\u8bed\u97f3\u6a21\u578b\u76ee\u5f55\u5165\u53e3:\u80fd\u529b\u4e0e\u534f\u8bae\u5728\u6b64\u58f0\u660e;\u8bed\u97f3\u8f93\u5165\u3001\u6717\u8bfb\u548c\u901a\u8bdd\u9875\u53ea\u8d1f\u8d23\u9009\u62e9\u4e0e\u4f7f\u7528\u504f\u597d\u3002 */
@Composable
internal fun VoiceCatalogSection(onOpenVoiceCatalog: (() -> Unit)?) {
    if (onOpenVoiceCatalog == null) return
    GroupCard {
        ListRow(
            ModelsCopy.VOICE_ICON, stringResource(R.string.models_voice_catalog),
            first = true, onClick = onOpenVoiceCatalog,
        ) { RowChevron() }
    }
}
