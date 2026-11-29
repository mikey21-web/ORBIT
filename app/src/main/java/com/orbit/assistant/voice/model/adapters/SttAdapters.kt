package com.orbit.assistant.voice.model.adapters

import android.content.Context
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.voice.AsrLanguage
import com.orbit.assistant.voice.BailianProtocol
import com.orbit.assistant.voice.BailianRegion
import com.orbit.assistant.voice.DoubaoCredentials
import com.orbit.assistant.voice.DoubaoProtocol
import com.orbit.assistant.voice.DoubaoSpeech
import com.orbit.assistant.voice.DoubaoTransport
import com.orbit.assistant.voice.FailedSession
import com.orbit.assistant.voice.FunAsrProtocol
import com.orbit.assistant.voice.LiveAsrTransport
import com.orbit.assistant.voice.LiveSpeech
import com.orbit.assistant.voice.PcmRecorder
import com.orbit.assistant.voice.ProviderSpeech
import com.orbit.assistant.voice.SpeechEngineSpec
import com.orbit.assistant.voice.SpeechEvent
import com.orbit.assistant.voice.SpeechFailure
import com.orbit.assistant.voice.SpeechServiceTarget
import com.orbit.assistant.voice.SpeechSession
import com.orbit.assistant.voice.StreamingRecorder
import com.orbit.assistant.voice.SystemCapability
import com.orbit.assistant.voice.SystemSpeech
import com.orbit.assistant.voice.SystemSpeechSession
import com.orbit.assistant.voice.TranscribeMethod
import com.orbit.assistant.voice.Transcriber
import com.orbit.assistant.voice.model.ChatInputAudioData
import com.orbit.assistant.voice.model.ResolvedAccount
import com.orbit.assistant.voice.model.ResolvedVoiceModel
import com.orbit.assistant.voice.model.SttBinding
import com.orbit.assistant.voice.model.SttProtocol
import com.orbit.assistant.voice.model.VoiceCapability
import com.orbit.assistant.voice.model.VoiceModelError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

data class SttHooks(
    val onNoResponse: () -> Unit = {},
    val onAnswered: (String?) -> Unit = {},
    val systemCapability: SystemCapability? = null,
    val rememberedService: String? = null,
    val attempts: List<String?>? = null,
    val compatibility: Boolean = false,
    val serviceWithoutMic: (String?, Boolean) -> SpeechServiceTarget? = { _, _ -> null },
    /** Audio fed from outside (a call) instead of the microphone; device recognition cannot use it. */
    val recorder: StreamingRecorder? = null,
)

typealias SttSessionFactory = (Context, ResolvedVoiceModel, String, SttHooks) -> SpeechSession

interface SttAdapter {
    val protocol: SttProtocol
    fun spec(model: ResolvedVoiceModel): SpeechEngineSpec
    fun start(context: Context, model: ResolvedVoiceModel, language: String?, hooks: SttHooks = SttHooks()): SpeechSession

    /**
     * \u6574\u6bb5\u4e0a\u4f20\u8bc6\u522b\u7684\u534f\u8bae\u7ed9\u51fa\u300c\u4e00\u6bb5 WAV \u8fdb\u3001\u6587\u5b57\u51fa\u300d\u7684\u8f6c\u5199(\u5931\u8d25\u629b [com.orbit.assistant.core.model.ModelError]);
     * \u5907\u63f4\u94fe\u548c\u5bc6\u94a5\u6c60\u8f6e\u6362\u6309\u5b83\u628a\u540c\u4e00\u6bb5\u5f55\u97f3\u4ea4\u7ed9\u4e0b\u4e00\u4e2a\u6a21\u578b/\u4e0b\u4e00\u628a\u5bc6\u94a5\u3002\u6d41\u5f0f\u548c\u7cfb\u7edf\u8bc6\u522b\u4e3a null\u3002
     */
    fun utterance(context: Context, model: ResolvedVoiceModel, language: String?): UtteranceTranscribe? = null
}

/** \u4e00\u6bb5 WAV \u8fdb\u3001\u6587\u5b57\u51fa\u3002 */
typealias UtteranceTranscribe = suspend (wav: ByteArray) -> String

private class CategorizedSpeechSession(
    private val delegate: SpeechSession,
) : SpeechSession {
    override val events: Flow<SpeechEvent> = delegate.events.map { event ->
        if (event is SpeechEvent.Failed && event.why is SpeechFailure.Provider) {
            SpeechEvent.Failed(SpeechFailure.Provider(VoiceModelError.from(event.why.error)))
        } else {
            event
        }
    }.catch { error ->
        if (error is CancellationException) throw error
        throw VoiceModelError.from(error)
    }
    override val live: Boolean get() = delegate.live
    override val unlimited: Boolean get() = delegate.unlimited
    override fun release() = delegate.release()
    override fun cancel() = delegate.cancel()
}

internal fun categorizedSession(factory: () -> SpeechSession): SpeechSession = try {
    CategorizedSpeechSession(factory())
} catch (error: CancellationException) {
    throw error
} catch (error: Throwable) {
    throw VoiceModelError.from(error)
}

class AndroidSystemSttAdapter(
    private val sessionFactory: SttSessionFactory = defaultSystemSession,
) : SttAdapter {
    override val protocol = SttProtocol.AndroidSystem

    override fun spec(model: ResolvedVoiceModel): SpeechEngineSpec {
        model.sttBinding(protocol)
        return SpeechEngineSpec.System(onDevice = false)
    }

    override fun start(context: Context, model: ResolvedVoiceModel, language: String?, hooks: SttHooks): SpeechSession {
        spec(model)
        if (hooks.recorder != null) return FailedSession(SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemGone))
        val capability = hooks.systemCapability ?: SystemSpeech.capability(context)
        if (!capability.usable) {
            return FailedSession(SpeechFailure.Unavailable(
                if (capability.available) SpeechEngineSpec.Why.SystemNoResponse else SpeechEngineSpec.Why.SystemGone,
            ))
        }
        return categorizedSession { sessionFactory(context, model, languageTag(context, language), hooks) }
    }
}

class ProviderSttAdapter(
    override val protocol: SttProtocol,
    private val sessionFactory: SttSessionFactory = defaultProviderSession,
) : SttAdapter {
    init {
        require(protocol in PROVIDER_PROTOCOLS) { "Not a provider STT protocol" }
    }

    override fun spec(model: ResolvedVoiceModel): SpeechEngineSpec {
        val binding = model.sttBinding(protocol)
        val method = when (protocol) {
            SttProtocol.AudioTranscriptions -> TranscribeMethod.AudioTranscriptions
            SttProtocol.GeminiInline -> TranscribeMethod.GeminiInline
            SttProtocol.ChatInputAudio -> when {
                binding.chatInputData == ChatInputAudioData.Base64 && binding.includeTranscriptionInstruction ->
                    TranscribeMethod.ChatInputAudio
                binding.chatInputData == ChatInputAudioData.DataUri && binding.includeTranscriptionInstruction ->
                    TranscribeMethod.ChatInputAudioUri
                binding.chatInputData == ChatInputAudioData.DataUri && !binding.includeTranscriptionInstruction ->
                    TranscribeMethod.ChatInputAudioOnly
                else -> throw VoiceModelError.IncompleteConfig(
                    "Base64 chat input audio requires the transcription instruction",
                )
            }
            else -> throw VoiceModelError.Unsupported(VoiceCapability.STT, protocol.name)
        }
        return SpeechEngineSpec.Provider(
            provider = model.legacyProvider(binding.endpoint, forceGemini = protocol == SttProtocol.GeminiInline),
            model = model.model.id,
            method = method,
        )
    }

    override fun start(context: Context, model: ResolvedVoiceModel, language: String?, hooks: SttHooks): SpeechSession {
        spec(model)
        return categorizedSession { sessionFactory(context, model, languageTag(context, language), hooks) }
    }

    override fun utterance(context: Context, model: ResolvedVoiceModel, language: String?): UtteranceTranscribe =
        providerTranscribe(model, languageTag(context, language))

    companion object {
        private val PROVIDER_PROTOCOLS = setOf(
            SttProtocol.AudioTranscriptions,
            SttProtocol.ChatInputAudio,
            SttProtocol.GeminiInline,
        )
    }
}

class DoubaoSttAdapter(
    private val sessionFactory: SttSessionFactory = defaultDoubaoSession,
) : SttAdapter {
    override val protocol = SttProtocol.DoubaoStreaming

    override fun spec(model: ResolvedVoiceModel): SpeechEngineSpec {
        val binding = model.sttBinding(protocol)
        return SpeechEngineSpec.Doubao(binding.resourceId.ifBlank { DoubaoProtocol.DURATION })
    }

    override fun start(context: Context, model: ResolvedVoiceModel, language: String?, hooks: SttHooks): SpeechSession {
        spec(model)
        model.doubaoCredentials()
        return categorizedSession { sessionFactory(context, model, languageTag(context, language), hooks) }
    }
}

class FunAsrSttAdapter(
    private val sessionFactory: SttSessionFactory = defaultFunAsrSession,
) : SttAdapter {
    override val protocol = SttProtocol.FunAsrStreaming

    override fun spec(model: ResolvedVoiceModel): SpeechEngineSpec {
        val binding = model.sttBinding(protocol)
        val endpoint = FunAsrProtocol.normalize(binding.endpoint)
            ?: throw VoiceModelError.IncompleteConfig("Fun-ASR requires a valid WebSocket endpoint")
        return SpeechEngineSpec.FunAsr(endpoint)
    }

    override fun start(context: Context, model: ResolvedVoiceModel, language: String?, hooks: SttHooks): SpeechSession {
        spec(model)
        return categorizedSession { sessionFactory(context, model, languageTag(context, language), hooks) }
    }
}

class BailianSttAdapter(
    private val sessionFactory: SttSessionFactory = defaultBailianSession,
) : SttAdapter {
    override val protocol = SttProtocol.BailianStreaming

    override fun spec(model: ResolvedVoiceModel): SpeechEngineSpec {
        val binding = model.sttBinding(protocol)
        val region = bailianRegion(binding)
        val workspace = BailianProtocol.workspace(binding.businessSpace)
            ?: throw VoiceModelError.IncompleteConfig("Bailian business space is invalid")
        return SpeechEngineSpec.Bailian(model.model.id, region, workspace)
    }

    override fun start(context: Context, model: ResolvedVoiceModel, language: String?, hooks: SttHooks): SpeechSession {
        spec(model)
        if (model.account.credentials.apiKey.isBlank()) throw VoiceModelError.MissingCredentials()
        return categorizedSession { sessionFactory(context, model, languageTag(context, language), hooks) }
    }
}

private val defaultSystemSession: SttSessionFactory = { context, _, tag, hooks ->
    val capability = hooks.systemCapability ?: SystemSpeech.capability(context)
    SystemSpeechSession(
        context = context,
        onDevice = capability.onDevice,
        languageTag = tag,
        onNoResponse = hooks.onNoResponse,
        onAnswered = hooks.onAnswered,
        attempts = hooks.attempts ?: SystemSpeech.attempts(
            SystemSpeech.services(context), hooks.rememberedService, hooks.compatibility,
        ),
        compatibility = hooks.compatibility,
        serviceWithoutMic = hooks.serviceWithoutMic,
    )
}

private val defaultProviderSession: SttSessionFactory = { _, model, tag, hooks ->
    ProviderSpeech(hooks.recorder ?: PcmRecorder(), providerTranscribe(model, tag))
}

private fun providerTranscribe(model: ResolvedVoiceModel, tag: String): UtteranceTranscribe {
    val spec = model.speechSpec<SpeechEngineSpec.Provider>()
    val headers = (model.account as? ResolvedAccount.ExistingProvider)?.headers.orEmpty()
    val key = model.account.credentials.apiKey.ifBlank { null }
    val transcriber = Transcriber(ProviderStore.modelHttp, headers)
    return { wav ->
        transcriber.transcribe(
            spec.provider,
            key,
            model.model.id,
            spec.method,
            wav,
            SystemSpeech.isoCode(tag),
        )
    }
}

private val defaultDoubaoSession: SttSessionFactory = { _, model, _, hooks ->
    val spec = model.speechSpec<SpeechEngineSpec.Doubao>()
    val credentials = model.doubaoCredentials()
    val endpoint = model.model.stt!!.endpoint.ifBlank { DoubaoProtocol.ENDPOINT }
    DoubaoSpeech(hooks.recorder ?: PcmRecorder(streaming = true), { DoubaoTransport(endpoint = endpoint).connect(credentials, spec.resourceId) })
}

private val defaultFunAsrSession: SttSessionFactory = { _, model, tag, hooks ->
    val spec = model.speechSpec<SpeechEngineSpec.FunAsr>()
    LiveSpeech(
        hooks.recorder ?: PcmRecorder(streaming = true, unbounded = true),
        FunAsrProtocol(asrLanguage(tag)),
        { LiveAsrTransport().connect(spec.url) },
    )
}

private val defaultBailianSession: SttSessionFactory = { _, model, tag, hooks ->
    val spec = model.speechSpec<SpeechEngineSpec.Bailian>()
    val key = model.account.credentials.apiKey
    val endpoint = model.model.stt!!.endpoint.ifBlank { spec.region.endpoint(spec.workspace) }
    LiveSpeech(
        hooks.recorder ?: PcmRecorder(streaming = true, unbounded = true),
        BailianProtocol(model.model.id, asrLanguage(tag)),
        { LiveAsrTransport().connect(endpoint, mapOf("Authorization" to "Bearer $key")) },
    )
}

internal fun languageTag(context: Context, language: String?): String =
    language ?: SystemSpeech.speechTag(AppLanguage.current(context))

/** \u6d41\u5f0f\u8bc6\u522b\u8981\u544a\u8bc9\u670d\u52a1\u7684\u8bed\u8a00;[tag] \u4e3a\u7a7a(\u8fd9\u4e2a\u670d\u52a1\u8bbe\u7684\u662f\u300c\u81ea\u52a8\u300d)\u65f6\u4e0d\u6307\u5b9a\u3002 */
internal fun asrLanguage(tag: String): AsrLanguage = AsrLanguage.of(SystemSpeech.isoCode(tag))

private fun bailianRegion(binding: SttBinding): BailianRegion =
    BailianRegion.entries.firstOrNull { it.name.equals(binding.region, ignoreCase = true) }
        ?: if (binding.region.isBlank()) BailianRegion.Beijing
        else throw VoiceModelError.IncompleteConfig("Bailian region is invalid")

internal fun ResolvedVoiceModel.sttBinding(protocol: SttProtocol): SttBinding {
    val binding = model.stt ?: throw VoiceModelError.Unsupported(VoiceCapability.STT)
    if (binding.protocol != protocol) throw VoiceModelError.Unsupported(VoiceCapability.STT, binding.protocol.name)
    return binding
}

private inline fun <reified T : SpeechEngineSpec> ResolvedVoiceModel.speechSpec(): T {
    val adapter = when (model.stt!!.protocol) {
        SttProtocol.AndroidSystem -> AndroidSystemSttAdapter()
        SttProtocol.AudioTranscriptions, SttProtocol.ChatInputAudio, SttProtocol.GeminiInline ->
            ProviderSttAdapter(model.stt!!.protocol)
        SttProtocol.DoubaoStreaming -> DoubaoSttAdapter()
        SttProtocol.FunAsrStreaming -> FunAsrSttAdapter()
        SttProtocol.BailianStreaming -> BailianSttAdapter()
        else -> VendorSttAdapter(model.stt!!.protocol)
    }
    return adapter.spec(this) as T
}

private fun ResolvedVoiceModel.doubaoCredentials(): DoubaoCredentials {
    val value = account.credentials
    return DoubaoCredentials(value.apiKey, value.appId, value.accessKey).also {
        if (!it.valid) throw VoiceModelError.MissingCredentials()
    }
}

internal fun ResolvedVoiceModel.legacyProvider(endpoint: String, forceGemini: Boolean = false): Provider {
    val existing = account as? ResolvedAccount.ExistingProvider
    val baseUrl = existing?.provider?.baseUrl ?: endpoint
    if (baseUrl.isBlank()) throw VoiceModelError.IncompleteConfig("Voice account endpoint is missing")
    val kind = if (forceGemini) ProviderConfig.Kind.Gemini else existing?.provider?.kind ?: ProviderConfig.Kind.OpenAiCompat
    return existing?.provider?.copy(kind = kind) ?: Provider(
        id = service.id,
        name = service.name,
        kind = kind,
        baseUrl = baseUrl,
    )
}
