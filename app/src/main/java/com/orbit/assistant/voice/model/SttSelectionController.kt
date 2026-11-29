package com.orbit.assistant.voice.model

import android.content.Context
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SpeechEngineSpec
import com.orbit.assistant.voice.SpeechSession
import com.orbit.assistant.voice.PcmRecorder
import com.orbit.assistant.voice.ProviderSpeech
import com.orbit.assistant.voice.model.adapters.SttHooks
import com.orbit.assistant.voice.model.adapters.UtteranceTranscribe
import com.orbit.assistant.voice.model.adapters.categorizedSession
import kotlinx.coroutines.withTimeoutOrNull
import com.orbit.assistant.core.model.ModelError
import java.net.SocketTimeoutException

/** Reads and writes only STT selection; resolution and protocol work happen when recognition is actually used. */
class SttSelectionController(private val environment: VoiceModelEnvironment) {
    internal val catalog: VoiceCatalogStore get() = environment.catalog
    val migrated: Boolean get() = environment.catalog.state.value.legacyMigrationComplete

    fun current(): SttSelection = environment.catalog.state.value.selections.stt

    fun select(choice: SpeechChoice) {
        val selection = when (choice) {
            SpeechChoice.Auto -> SttSelection.Auto
            SpeechChoice.Off -> SttSelection.Off
            SpeechChoice.System -> SttSelection.Model(SYSTEM_STT_REF)
            else -> throw IllegalArgumentException("Select a catalog model ref for this STT choice")
        }
        environment.catalog.setSttSelection(selection)
    }

    fun select(ref: VoiceModelRef) {
        environment.catalog.setSttSelection(SttSelection.Model(ref))
    }

    fun requireModel(ref: VoiceModelRef): ResolvedVoiceModel {
        if (ref == SYSTEM_STT_REF) {
            return environment.accountResolver.resolve(SYSTEM_STT_SERVICE, SYSTEM_STT_MODEL)
        }
        val snapshot = environment.catalog.state.value
        if (snapshot.error != null) throw VoiceModelError.IncompleteConfig("Voice catalog is not readable")
        if (ref.capability != VoiceCapability.STT) throw VoiceModelError.Unsupported(VoiceCapability.STT)
        val model = snapshot.models.firstOrNull { it.serviceId == ref.serviceId && it.id == ref.modelId }
            ?: throw VoiceModelError.IncompleteConfig("Selected STT model is not registered")
        if (model.stt == null) throw VoiceModelError.Unsupported(VoiceCapability.STT)
        val service = snapshot.services.firstOrNull { it.id == model.serviceId }
            ?: throw VoiceModelError.IncompleteConfig("Selected STT service is not registered")
        return environment.accountResolver.resolve(service, model)
    }

    fun spec(ref: VoiceModelRef): SpeechEngineSpec = spec(requireModel(ref))

    internal fun spec(model: ResolvedVoiceModel): SpeechEngineSpec = environment.registry.stt(model).spec(model)

    /**
     * \u5f00\u4e00\u6b21\u8bc6\u522b\u3002[backups] \u662f\u8fd9\u4e00\u6b21\u7684\u5907\u63f4\u94fe(\u8fd0\u884c\u65f6\u7531\u8c03\u7528\u65b9\u4f20 [backupsFor],\u8bd5\u542c/\u6d4b\u8bd5\u4e0d\u4f20,\u53ea\u8bd5\u9009\u4e2d\u7684\u90a3\u4e2a)\u3002
     * \u94fe\u5934\u662f\u6574\u6bb5\u4e0a\u4f20\u8bc6\u522b\u3001\u4e14\u6709\u5907\u63f4\u6216\u501f\u7528\u7684\u5bf9\u8bdd\u8d26\u53f7\u6709\u591a\u628a\u5bc6\u94a5\u65f6,\u677e\u624b\u540e\u7684\u8fd9\u6bb5\u5f55\u97f3\u6309\u94fe\u548c\u5bc6\u94a5\u6c60\u4f9d\u6b21\u8f6c\u5199
     * ([transcribeChain]);\u5176\u4f59\u7167\u65e7\u4ea4\u7ed9\u534f\u8bae\u81ea\u5df1\u7684\u4f1a\u8bdd\u3002
     */
    fun start(
        context: Context,
        ref: VoiceModelRef,
        language: String?,
        hooks: SttHooks,
        backups: List<VoiceModelRef> = emptyList(),
    ): SpeechSession {
        val model = requireModel(ref)
        val adapter = environment.registry.stt(model)
        val chained = VoiceFallbacks.eligible(model.model, VoiceCapability.STT) &&
            (backups.isNotEmpty() || environment.accountResolver.pooled(model))
        if (!chained) return adapter.start(context, model, spokenLanguage(model, language), hooks)
        adapter.spec(model)
        val candidates = listOf(ref) + backups.filter { it != ref }.take(VoiceFallbacks.MAX)
        val transcribe = transcribeChain(context, candidates, language, first = model)
        return categorizedSession {
            ProviderSpeech(
                hooks.recorder ?: PcmRecorder(),
                transcribe,
                timeoutMs = ProviderSpeech.TRANSCRIBE_TIMEOUT_MS * candidates.size,
            )
        }
    }

    /**
     * \u540c\u4e00\u6bb5\u5f55\u97f3\u6309 [candidates] \u4f9d\u6b21\u8f6c\u5199:\u6bcf\u4e2a\u6a21\u578b\u8d70\u81ea\u5df1\u8d26\u53f7\u7684\u5bc6\u94a5\u6c60([VoiceAccountResolver.withPooledKey]),
     * \u5931\u8d25\u4e86\u7531 [VoiceFailover] \u51b3\u5b9a\u6362\u4e0d\u6362\u4e0b\u4e00\u4e2a\u3002\u6bcf\u4e2a\u6a21\u578b\u6700\u591a\u7b49 [ProviderSpeech.TRANSCRIBE_TIMEOUT_MS],
     * \u8d85\u65f6\u5f53\u8fd9\u4e2a\u6a21\u578b\u8fde\u4e0d\u4e0a,\u6362\u4e0b\u4e00\u4e2a\u3002\u53ea\u6536\u6574\u6bb5\u4e0a\u4f20\u8bc6\u522b\u7684\u6a21\u578b,\u522b\u7684\u8df3\u8fc7\u3002
     */
    internal fun transcribeChain(
        context: Context,
        candidates: List<VoiceModelRef>,
        language: String?,
        first: ResolvedVoiceModel? = null,
        attemptTimeoutMs: Long = ProviderSpeech.TRANSCRIBE_TIMEOUT_MS,
    ): UtteranceTranscribe = { wav ->
        VoiceFailover.run(
            candidates,
            resolve = { candidate ->
                val resolved = if (candidate == candidates.first() && first != null) first else requireModel(candidate)
                if (!VoiceFallbacks.eligible(resolved.model, VoiceCapability.STT)) {
                    throw VoiceModelError.Unsupported(VoiceCapability.STT, resolved.model.stt?.protocol?.name)
                }
                resolved
            },
        ) { resolved, _ ->
            environment.accountResolver.withPooledKey(resolved) { keyed ->
                val transcribe = environment.registry.stt(keyed).utterance(context, keyed, spokenLanguage(keyed, language))
                    ?: throw VoiceModelError.Unsupported(VoiceCapability.STT, keyed.model.stt?.protocol?.name)
                withTimeoutOrNull(attemptTimeoutMs) { transcribe(wav) }
                    // \u548c\u7f51\u7edc\u8d85\u65f6\u540c\u4e00\u79cd\u9519\u8bef:\u754c\u9762\u7167\u300c\u8fde\u4e0d\u4e0a\u300d\u5904\u7406,\u6362\u4e0d\u6362\u4e0b\u4e00\u4e2a\u4e5f\u6309\u7f51\u7edc\u9519\u8bef\u5224\u65ad
                    ?: throw ModelError.Network(SocketTimeoutException("transcription timed out"))
            }
        }
    }

    /** \u8fd9\u6b21\u8bc6\u522b\u4ea4\u7ed9\u670d\u52a1\u7684\u8bed\u8a00\u3002 */
    private fun spokenLanguage(model: ResolvedVoiceModel, language: String?): String? {
        val binding = model.model.stt ?: throw VoiceModelError.Unsupported(VoiceCapability.STT)
        return when (binding.protocol) {
            // \u8bed\u8a00\u662f\u8fd9\u4e2a\u670d\u52a1\u81ea\u5df1\u7684\u8bbe\u7f6e(\u63a5\u5165\u65f6\u5728\u8868\u5355\u91cc\u9009),\u4e0d\u8ddf\u754c\u9762\u8bed\u8a00\u8d70;\u7a7a = \u81ea\u52a8,\u5f80\u4e0b\u4f20\u7a7a\u4e32\u5c31\u662f\u4e0d\u6307\u5b9a
            in SERVICE_LANGUAGE_PROTOCOLS -> binding.language
            // \u8fd8\u6ca1\u6709\u9009\u8bed\u8a00\u7684\u5730\u65b9:\u8bbe\u8fc7\u7684(\u65e7\u8bbe\u7f6e\u8fc1\u79fb\u6765\u7684)\u7528\u8bbe\u7684,\u6ca1\u8bbe\u7684\u8ddf\u8c03\u7528\u65b9\u7ed9\u7684\u8bed\u8a00
            in EXPLICIT_ASR_LANGUAGE_PROTOCOLS -> binding.language.ifBlank { null } ?: language
            else -> language
        }
    }

    /**
     * [ref] \u7684\u5907\u63f4\u94fe:\u5b83\u662f\u8bed\u97f3\u8f93\u5165\u9009\u4e2d\u7684\u90a3\u4e2a\u6a21\u578b\u65f6\u662f [VoiceSelections.sttFallbacks],\u5426\u5219(\u6bd4\u5982 AI \u7535\u8bdd\u81ea\u5df1\u9009\u7684\u542c\u5199\u6a21\u578b)\u6ca1\u6709\u3002
     * \u94fe\u5934\u4e0d\u662f\u6574\u6bb5\u4e0a\u4f20\u8bc6\u522b\u7684,\u4e5f\u6ca1\u6709\u3002
     */
    fun backupsFor(ref: VoiceModelRef): List<VoiceModelRef> {
        val snapshot = environment.catalog.state.value
        val selections = snapshot.selections
        if ((selections.stt as? SttSelection.Model)?.ref != ref) return emptyList()
        val head = snapshot.models.firstOrNull { it.serviceId == ref.serviceId && it.id == ref.modelId } ?: return emptyList()
        if (!VoiceFallbacks.eligible(head, VoiceCapability.STT)) return emptyList()
        return selections.sttFallbacks
    }

    /** Only batch protocols can transcribe an existing file; system and streaming selections return null. */
    fun batchModel(): ResolvedVoiceModel? {
        if (!migrated) return null
        val ref = (current() as? SttSelection.Model)?.ref ?: return null
        val model = requireModel(ref)
        return model.takeIf { it.model.stt?.protocol in BATCH_PROTOCOLS }
    }

    companion object {
        val SYSTEM_STT_REF = VoiceModelRef("android-system", "system-stt", VoiceCapability.STT)
        val SYSTEM_STT_SERVICE = VoiceService("android-system", "Android", VoiceAccount.None)
        val SYSTEM_STT_MODEL = VoiceModel(
            serviceId = "android-system",
            id = "system-stt",
            displayName = "Android system speech recognition",
            stt = SttBinding(SttProtocol.AndroidSystem),
        )

        private val BATCH_PROTOCOLS = setOf(
            SttProtocol.AudioTranscriptions,
            SttProtocol.ChatInputAudio,
            SttProtocol.GeminiInline,
        )
        /** The service's own language setting decides, blank meaning automatic; the app language is never used. */
        private val SERVICE_LANGUAGE_PROTOCOLS = setOf(SttProtocol.FunAsrStreaming)

        /** A language set on the binding wins; blank follows the caller's language. */
        private val EXPLICIT_ASR_LANGUAGE_PROTOCOLS = setOf(SttProtocol.BailianStreaming)
    }
}
