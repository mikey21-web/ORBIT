package com.orbit.assistant.voice.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.orbit.assistant.R
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ui.models.ModelsCopy
import com.orbit.assistant.ui.components.ActionSheet
import com.orbit.assistant.ui.components.FallbackChainCard
import com.orbit.assistant.ui.components.FallbackChainItem
import com.orbit.assistant.ui.components.SheetAction
import com.orbit.assistant.voice.model.SttSelection
import com.orbit.assistant.voice.model.VoiceCapability
import com.orbit.assistant.voice.model.VoiceCatalogSnapshot
import com.orbit.assistant.voice.model.VoiceFallbacks
import com.orbit.assistant.voice.model.VoiceModelRef

/**
 * \u8bed\u97f3\u8f93\u5165 / \u6717\u8bfb\u9875\u4e0a\u7684\u5907\u63f4\u94fe:\u548c\u5bf9\u8bdd\u6a21\u578b\u7684\u5907\u63f4\u94fe\u540c\u4e00\u5f20\u5361\u7247([FallbackChainCard])\u3002
 * \u94fe\u5934\u6ca1\u9009\u3001\u6216\u94fe\u5934\u662f\u8fb9\u8bf4\u8fb9\u51fa\u5b57\u7684\u8bc6\u522b\u65f6\u4e0d\u663e\u793a(\u90a3\u79cd\u8bc6\u522b\u4e2d\u9014\u6362\u4e0d\u4e86\u6a21\u578b)\u3002\u5907\u63f4\u53ea\u5217\u80fd\u8fdb\u94fe\u7684\u6a21\u578b,\u4e0d\u5217\u94fe\u5934\u81ea\u5df1;
 * \u8fd8\u6ca1\u8fdb\u76ee\u5f55\u7684\u5bf9\u8bdd\u8d26\u53f7\u81ea\u5e26\u7684\u8bed\u97f3\u6a21\u578b,\u9009\u4e0a\u65f6\u5148\u5199\u8fdb\u76ee\u5f55\u3002
 */
@Composable
internal fun VoiceFallbackSection(
    capability: VoiceCapability,
    snapshot: VoiceCatalogSnapshot,
    providers: List<Provider>,
    voiceVm: VoiceCatalogViewModel,
) {
    val selections = snapshot.selections
    val (primary, chain) = when (capability) {
        VoiceCapability.STT -> (selections.stt as? SttSelection.Model)?.ref to selections.sttFallbacks
        VoiceCapability.TTS -> selections.tts to selections.ttsFallbacks
        VoiceCapability.REALTIME -> null to emptyList()
    }
    if (primary == null) return
    val primaryModel = snapshot.models.firstOrNull { it.serviceId == primary.serviceId && it.id == primary.modelId } ?: return
    if (!VoiceFallbacks.eligible(primaryModel, capability)) return

    val options = voiceOptions(capability, snapshot, providers)
    val label = stringResource(if (capability == VoiceCapability.STT) R.string.voice_hub_stt else R.string.voice_hub_tts)
    var picking by rememberSaveable(capability.name) { mutableStateOf<Int?>(null) }

    @Composable
    fun item(ref: VoiceModelRef): FallbackChainItem {
        val option = options.firstOrNull { it.ref == ref }
        return FallbackChainItem(
            name = option?.model?.displayName?.ifBlank { null } ?: option?.model?.id ?: ModelsCopy.UNSET,
            detail = option?.let { voiceSourceLabel(it.source) }.orEmpty(),
            missing = option == null,
        )
    }

    FallbackChainCard(
        title = stringResource(R.string.model_fallback_chain_title, label),
        primary = item(primary),
        fallbacks = chain.map { item(it) },
        max = VoiceFallbacks.MAX,
        tagPrefix = "voice-fallback-${capability.name.lowercase()}",
        icon = ModelsCopy.FALLBACK_ICON,
        removeBody = { model -> stringResource(R.string.model_fallback_remove_body, model, label) },
        footer = stringResource(
            if (capability == VoiceCapability.STT) R.string.voice_fallback_footer_stt else R.string.voice_fallback_footer_tts,
        ),
        onPick = { slot -> picking = slot },
        onRemove = { slot -> voiceVm.catalog.setFallback(capability, slot, null) },
        onMove = { from, to -> voiceVm.catalog.moveFallback(capability, from, to) },
    )

    val slot = picking ?: return
    val candidates = options.filter { it.ref != primary && VoiceFallbacks.eligible(it.model, capability) }
    val actions = if (candidates.isEmpty()) {
        listOf(SheetAction(stringResource(R.string.voice_fallback_none), searchable = false) { picking = null })
    } else {
        candidates.map { option ->
            val name = option.model.displayName.ifBlank { option.model.id }
            SheetAction(stringResource(R.string.voice_fallback_pick_option, name, voiceSourceLabel(option.source))) {
                picking = null
                voiceVm.catalog.setFallback(capability, slot, voiceVm.ensureInCatalog(option))
            }
        }
    }
    ActionSheet(
        title = stringResource(R.string.voice_fallback_pick_title, label),
        actions = actions,
        searchHint = stringResource(R.string.search),
        onDismiss = { picking = null },
    )
}
