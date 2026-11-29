package com.orbit.assistant.voice.model

import android.content.Context
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsModel

/**
 * Maps a catalog TTS protocol to the settings protocol family used for capability hints. Vendor protocols
 * deliver WAV/PCM only, the same output family as the device engine.
 */
internal fun TtsProtocol.settingsProtocol(): com.orbit.assistant.settings.TtsProtocol = when (this) {
    TtsProtocol.OpenAiSpeech -> com.orbit.assistant.settings.TtsProtocol.OpenAiSpeech
    TtsProtocol.GeminiTts -> com.orbit.assistant.settings.TtsProtocol.GeminiTts
    else -> com.orbit.assistant.settings.TtsProtocol.AndroidSystem
}

/** Reads and writes only TTS selection; resolution and protocol work happen when speech is actually used. */
class TtsSelectionController(private val environment: VoiceModelEnvironment) {
    internal val catalog: VoiceCatalogStore get() = environment.catalog
    val migrated: Boolean get() = environment.catalog.state.value.legacyMigrationComplete

    fun current(): VoiceModelRef? = environment.catalog.state.value.selections.tts

    fun select(ref: VoiceModelRef?) {
        environment.catalog.setTtsSelection(ref)
    }

    /**
     * \u5168\u65b0\u5b89\u88c5\u7684\u9ed8\u8ba4\u9009\u62e9:\u76ee\u5f55\u8fd8\u6ca1\u8fc1\u79fb\u3001\u4e14\u6ca1\u6709\u6717\u8bfb\u9009\u62e9\u65f6,\u843d\u5728\u5185\u7f6e\u7cfb\u7edf TTS \u4e0a\u3002
     * \u8fc1\u79fb\u4ea7\u751f\u7684\u9009\u62e9(\u542b\u4e91\u7aef)\u4ece\u4e0d\u88ab\u6539\u5199;\u8fc1\u79fb\u540e\u7684\u76ee\u5f55\u4ea4\u7ed9\u8fc1\u79fb\u7ed3\u679c\u3002
     */
    internal fun ensureDefault() {
        val snapshot = environment.catalog.state.value
        if (!snapshot.legacyMigrationComplete && snapshot.selections.tts == null) {
            environment.catalog.setTtsSelection(SYSTEM_TTS_REF)
        }
    }

    /** Package of the device engine the built-in system TTS uses; empty is the device default. */
    fun systemEngine(): String = systemModel()?.tts?.engine.orEmpty()

    /**
     * Points the built-in system TTS at another device engine (empty = device default). Returns whether the engine
     * changed; a failed catalog write throws and leaves the old engine. Callers reset the picked voice only after this
     * returns true, because voice names belong to one engine.
     */
    fun setSystemEngine(engine: String): Boolean {
        val model = systemModel() ?: throw VoiceModelError.IncompleteConfig("System TTS is not registered")
        val binding = model.tts ?: throw VoiceModelError.Unsupported(VoiceCapability.TTS)
        val next = engine.trim()
        if (binding.engine == next) return false
        environment.catalog.upsertModel(model.copy(tts = binding.copy(engine = next)))
        return true
    }

    private fun systemModel(): VoiceModel? = environment.catalog.state.value.models.firstOrNull {
        it.serviceId == SYSTEM_TTS_REF.serviceId && it.id == SYSTEM_TTS_REF.modelId
    }

    fun requireModel(ref: VoiceModelRef): ResolvedVoiceModel {
        val snapshot = environment.catalog.state.value
        if (snapshot.error != null) throw VoiceModelError.IncompleteConfig("Voice catalog is not readable")
        if (ref.capability != VoiceCapability.TTS) throw VoiceModelError.Unsupported(VoiceCapability.TTS)
        val model = snapshot.models.firstOrNull { it.serviceId == ref.serviceId && it.id == ref.modelId }
            ?: throw VoiceModelError.IncompleteConfig("Selected TTS model is not registered")
        if (model.tts == null) throw VoiceModelError.Unsupported(VoiceCapability.TTS)
        val service = snapshot.services.firstOrNull { it.id == model.serviceId }
            ?: throw VoiceModelError.IncompleteConfig("Selected TTS service is not registered")
        return environment.accountResolver.resolve(service, model)
    }

    /** \u53ea\u5efa [ref] \u8fd9\u4e00\u4e2a\u6a21\u578b(\u8bd5\u542c\u3001\u6d4b\u8bd5\u7528\u5b83:\u8bd5\u7684\u662f\u54ea\u4e2a\u5c31\u662f\u54ea\u4e2a,\u4e0d\u6084\u6084\u6362\u522b\u7684)\u3002 */
    fun createTts(context: Context, ref: VoiceModelRef, capabilities: TtsCapabilities): TtsModel {
        val model = requireModel(ref)
        return environment.registry.tts(model).create(context, model, capabilities)
    }

    /**
     * \u771f\u6b63\u6717\u8bfb\u65f6\u7528:[backups](\u4e00\u822c\u662f [backupsFor])\u4e0d\u4e3a\u7a7a\u3001\u6216\u501f\u7528\u7684\u5bf9\u8bdd\u8d26\u53f7\u6709\u591a\u628a\u5bc6\u94a5\u65f6,\u5305\u6210 [FallbackTtsModel]
     * \u6309\u5907\u63f4\u94fe\u548c\u5bc6\u94a5\u6c60\u4f9d\u6b21\u8bd5;\u5426\u5219\u548c [createTts] \u4e00\u6837\u3002\u94fe\u5934\u6ca1\u914d\u597d\u7167\u5e38\u629b\u3002
     */
    fun createSpeaker(
        context: Context,
        ref: VoiceModelRef,
        capabilities: TtsCapabilities,
        backups: List<VoiceModelRef> = backupsFor(ref),
    ): TtsModel {
        val model = requireModel(ref)
        val chain = listOf(ref) + backups.filter { it != ref }.take(VoiceFallbacks.MAX)
        val create = { resolved: ResolvedVoiceModel -> environment.registry.tts(resolved).create(context, resolved, capabilities) }
        if (chain.size == 1 && !environment.accountResolver.pooled(model)) return create(model)
        return FallbackTtsModel.of(chain, model, ::requireModel, environment.accountResolver, create)
    }

    /** [ref] \u7684\u5907\u63f4\u94fe:\u5b83\u662f\u6717\u8bfb\u9009\u4e2d\u7684\u90a3\u4e2a\u6a21\u578b\u65f6\u662f [VoiceSelections.ttsFallbacks],\u5426\u5219(\u6bd4\u5982 AI \u7535\u8bdd\u81ea\u5df1\u9009\u7684\u6717\u8bfb\u6a21\u578b)\u6ca1\u6709\u3002 */
    fun backupsFor(ref: VoiceModelRef): List<VoiceModelRef> {
        val selections = environment.catalog.state.value.selections
        return if (selections.tts == ref) selections.ttsFallbacks else emptyList()
    }

    companion object {
        val SYSTEM_TTS_REF = VoiceModelRef("android-system", "system-tts", VoiceCapability.TTS)

        /** \u548c\u5185\u7f6e\u7cfb\u7edf\u8bc6\u522b\u5171\u7528\u540c\u4e00\u4e2a android-system \u670d\u52a1,\u4e0d\u53e6\u5efa\u670d\u52a1\u3002 */
        val SYSTEM_TTS_SERVICE = SttSelectionController.SYSTEM_STT_SERVICE

        val SYSTEM_TTS_MODEL = VoiceModel(
            serviceId = "android-system",
            id = "system-tts",
            displayName = "Android system speech synthesis",
            tts = TtsBinding(TtsProtocol.AndroidSystem),
        )
    }
}
