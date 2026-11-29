package com.orbit.assistant.settings.ui.models

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.VideoChoice
import com.orbit.assistant.settings.VideoProviders
import com.orbit.assistant.settings.VideoSelection
import com.orbit.assistant.settings.VideoSettings
import com.orbit.assistant.settings.VideoSettingsState
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.theme.OrbitTheme

/**
 * \u8bbe\u7f6e › \u6a21\u578b › \u89c6\u9891\u6a21\u578b:\u9009\u670d\u52a1\u5546\u3001\u6a21\u578b\u3001\u9ed8\u8ba4\u65f6\u957f/\u753b\u5e45/\u6e05\u6670\u5ea6\u3001\u6bcf\u4efb\u52a1\u6700\u591a\u51e0\u4e2a;\u6253\u5f00\u540e\u624d\u63d0\u4f9b video_generate\u3002
 * \u53ea\u5217\u80fd\u751f\u6210\u89c6\u9891\u7684\u670d\u52a1\u5546([VideoProviders.compatible]);\u53ef\u9009\u7684\u65f6\u957f\u3001\u753b\u5e45\u3001\u6e05\u6670\u5ea6\u6765\u81ea\u6240\u586b\u6a21\u578b\u7684\u80fd\u529b\u3002
 * \u5b58\u7740\u7684\u9009\u62e9\u5bf9\u4e0d\u4e0a\u73b0\u5728\u7684\u670d\u52a1\u5546\u65f6\u8bf4\u660e\u539f\u56e0,\u4efb\u52a1\u91cc\u4e5f\u4e0d\u4f1a\u7528\u5b83\u3002
 * \u548c\u8bed\u97f3\u8f6c\u5199\u3001\u58f0\u97f3\u6a21\u578b\u4e00\u6837\u4e0d\u5728 [com.orbit.assistant.core.model.ModelRole] \u91cc\u3002
 */
@Composable
fun VideoModelScreen(store: ProviderStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { VideoSettings.get(context) }
    val state by settings.state.collectAsState()
    val providers by store.providers.collectAsState()
    val c = OrbitTheme.colors
    var model by remember { mutableStateOf(state.choice?.model.orEmpty()) }
    var duration by remember { mutableStateOf(state.durationSec.toString()) }
    var maxPerTask by remember { mutableStateOf(state.maxPerTask.toString()) }
    val compatible = VideoProviders.compatible(providers)
    val selection = VideoProviders.resolve(state.choice, providers)
    val target = when (selection) {
        is VideoSelection.Ready -> selection.target
        is VideoSelection.NoModel -> selection.target
        else -> null
    }

    Page(tr(R.string.role_video), onBack) {
        Text(tr(R.string.video_hint), Modifier.padding(top = 4.dp, bottom = 12.dp), fontSize = 14.5.sp, lineHeight = 22.sp, color = c.ink2)
        GroupCard {
            ListRow(
                null, tr(R.string.video_enable), tr(R.string.video_enable_note), first = true,
                trailing = { OrbitSwitch(state.enabled, settings::setEnabled) },
            )
        }

        GroupLabel(tr(R.string.video_provider), Modifier.padding(top = 12.dp))
        if (selection is VideoSelection.Stale) FooterNote(tr(R.string.video_choice_stale))
        when {
            providers.isEmpty() -> FooterNote(tr(R.string.video_no_providers))
            compatible.isEmpty() -> FooterNote(tr(R.string.video_no_compatible, VideoProviders.presetLabels().joinToString(" / ")))
            else -> GroupCard {
                compatible.forEachIndexed { i, (p, backend) ->
                    RadioRow(
                        ModelsCopy.providerName(p), selected = target?.provider?.id == p.id, first = i == 0,
                        subtitle = p.baseUrl,
                        onClick = { settings.setChoice(VideoChoice(p.id, model, backend.id)) },
                    )
                }
            }
        }

        val choice = state.choice
        if (target != null && choice != null) {
            val caps = (selection as? VideoSelection.Ready)?.capabilities
            GroupCard {
                InputRow(
                    tr(R.string.video_model_name), model,
                    onChange = { model = it; settings.setChoice(choice.copy(model = it)) },
                    placeholder = target.backend.modelHint, first = true,
                )
                InputRow(
                    tr(R.string.video_duration), duration,
                    onChange = {
                        duration = it
                        it.toIntOrNull()?.let { v -> settings.setDurationSec(v) }
                    },
                    placeholder = caps?.let { tr(R.string.video_duration_range, it.durations.first, it.durations.last) } ?: "5",
                    keyboard = KeyboardType.Number,
                )
                InputRow(
                    tr(R.string.video_max_per_task), maxPerTask,
                    onChange = {
                        maxPerTask = it
                        it.toIntOrNull()?.let { v -> settings.setMaxPerTask(v.coerceIn(1, VideoSettingsState.MAX_PER_TASK_LIMIT)) }
                    },
                    placeholder = "1", keyboard = KeyboardType.Number,
                )
            }

            if (caps != null) {
                // \u5b58\u7740\u7684\u504f\u597d\u8fd9\u4e2a\u6a21\u578b\u4e0d\u652f\u6301\u65f6,\u663e\u793a\u5de5\u5177\u5b9e\u9645\u4f1a\u7528\u7684\u90a3\u4e2a(\u548c video_generate \u7684\u9000\u56de\u89c4\u5219\u4e00\u81f4)
                val aspect = state.aspect.takeIf { it in caps.aspects } ?: caps.aspects.first()
                val resolution = state.resolution.takeIf { it in caps.resolutions } ?: caps.resolutions.first()
                GroupLabel(tr(R.string.video_aspect))
                GroupCard {
                    caps.aspects.forEachIndexed { i, a ->
                        RadioRow(a, aspect == a, { settings.setAspect(a) }, first = i == 0)
                    }
                }
                GroupLabel(tr(R.string.video_resolution))
                GroupCard {
                    caps.resolutions.forEachIndexed { i, r ->
                        RadioRow(r, resolution == r, { settings.setResolution(r) }, first = i == 0)
                    }
                }
            }
        }

        FooterNote(tr(R.string.video_footer), Modifier.padding(top = 10.dp))
    }
}
