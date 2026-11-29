package com.orbit.assistant.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.orbit.assistant.R
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.clientHeaders
import com.orbit.assistant.settings.providerKey
import com.orbit.assistant.voice.model.SttSelection
import com.orbit.assistant.voice.model.SttSelectionController
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceModelError
import com.orbit.assistant.voice.model.adapters.SttHooks
import kotlinx.coroutines.CancellationException

/** \u754c\u9762(\u8f93\u5165\u680f\u3001\u60ac\u6d6e\u80f6\u56ca)\u62ff\u8bed\u97f3\u4f1a\u8bdd\u7684\u5730\u65b9;App \u91cc\u662f [VoiceInput],\u754c\u9762\u6d4b\u8bd5\u6362\u6210\u5047\u7684\u3002 */
interface VoiceSource {
    fun spec(): SpeechEngineSpec
    fun start(language: String? = null): SpeechSession
}

/**
 * \u8bed\u97f3\u8f93\u5165\u7684\u5165\u53e3:\u5bf9\u8bdd\u9875\u8f93\u5165\u6846\u548c\u60ac\u6d6e\u80f6\u56ca\u53ea\u7ecf\u8fd9\u91cc\u62ff\u4f1a\u8bdd\u3002
 * \u8fc1\u79fb\u524d\u6cbf\u7528\u65e7\u9009\u62e9;\u8fc1\u79fb\u540e\u7531\u540c\u4e00\u76ee\u5f55\u89e3\u6790\u663e\u5f0f\u6a21\u578b,\u4e0d\u518d\u6309\u670d\u52a1\u5546\u6216\u6a21\u578b\u540d\u9009\u62e9\u5b9e\u73b0\u3002
 */
class VoiceInput(
    context: Context,
    private val settings: SpeechSettings,
    private val providers: ProviderStore,
    private val transcriber: (Provider) -> Transcriber = { p -> Transcriber(ProviderStore.modelHttp, providers.clientHeaders(p)) },
    private val voiceModels: VoiceModelEnvironment = VoiceModelEnvironment.get(context),
    private val systemCapability: () -> SystemCapability = {
        SystemSpeech.capability(context, settings.systemSilent.value)
    },
    private val systemCompatibility: () -> Boolean = { SystemSpeech.serviceCompatibility() },
) : VoiceSource {
    private val context = context.applicationContext

    /** \u754c\u9762\u5148\u95ee\u4e00\u4e0b\u80fd\u4e0d\u80fd\u7528\u3001\u7528\u7684\u662f\u54ea\u4e2a(\u5361\u7247\u9876\u4e0a\u90a3\u4e2a\u5c0f\u6807\u7b7e)\u3002 */
    override fun spec(): SpeechEngineSpec {
        if (!voiceModels.stt.migrated) return legacySpec()
        return try {
            migratedSpec()
        } catch (_: VoiceModelError) {
            SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.ProviderGone)
        }
    }

    private fun legacySpec(): SpeechEngineSpec =
        SpeechResolver.resolve(settings.choice.value, systemCapability(), providers.providers.value)

    private fun migratedSpec(): SpeechEngineSpec {
        if (voiceModels.stt.catalog.state.value.error != null) {
            throw VoiceModelError.IncompleteConfig("Voice catalog is not readable")
        }
        return when (val selection = voiceModels.stt.current()) {
            SttSelection.Auto -> SpeechResolver.resolve(SpeechChoice.Auto, systemCapability(), emptyList())
            SttSelection.Off -> SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.Off)
            is SttSelection.Model -> if (selection.ref == SttSelectionController.SYSTEM_STT_REF) {
                SpeechResolver.resolve(SpeechChoice.System, systemCapability(), emptyList())
            } else {
                voiceModels.stt.spec(selection.ref)
            }
        }
    }

    /**
     * \u5f00\u4e00\u6b21\u4f1a\u8bdd,\u6309\u4e0b\u65f6\u8c03(\u8981\u5728\u4e3b\u7ebf\u7a0b)\u3002[language] \u662f\u8bc6\u522b\u8bed\u8a00(BCP-47);null \u8ddf App \u754c\u9762\u8bed\u8a00(\u81ea\u5efa\u6d41\u5f0f\u8bc6\u522b\u4e0d\u770b\u5b83,\u7528\u670d\u52a1\u81ea\u5df1\u8bbe\u7684\u8bed\u8a00)\u3002
     * \u6ca1\u6709\u5f55\u97f3\u6743\u9650\u3001\u5f15\u64ce\u7528\u4e0d\u4e86\u65f6,\u7ed9\u51fa\u53ea\u53d1\u4e00\u4e2a Failed \u7684\u4f1a\u8bdd,\u754c\u9762\u6309\u540c\u4e00\u5957\u5904\u7406\u3002
     */
    override fun start(language: String?): SpeechSession =
        if (voiceModels.stt.migrated) startMigrated(language) else startLegacy(language)

    private fun startMigrated(language: String?): SpeechSession {
        val spec = try {
            migratedSpec()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return FailedSession(SpeechFailure.Provider(VoiceModelError.from(error)))
        }
        if (spec is SpeechEngineSpec.Unavailable) return FailedSession(SpeechFailure.Unavailable(spec.why))
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return FailedSession(SpeechFailure.NoPermission)
        }
        val tag = language ?: SystemSpeech.speechTag(AppLanguage.current(context))
        val selection = voiceModels.stt.current()
        val ref = when (selection) {
            SttSelection.Auto -> SttSelectionController.SYSTEM_STT_REF
            SttSelection.Off -> return FailedSession(SpeechFailure.Unavailable(SpeechEngineSpec.Why.Off))
            is SttSelection.Model -> selection.ref
        }
        val hooks = if (ref == SttSelectionController.SYSTEM_STT_REF) {
            SttHooks(
                onNoResponse = settings::noteSystemSilent,
                onAnswered = settings::noteSystemAnswered,
                systemCapability = systemCapability(),
                rememberedService = settings.systemService,
                compatibility = systemCompatibility(),
                serviceWithoutMic = { named, onDevice -> SpeechServiceMic.missing(context, named, onDevice) },
            )
        } else {
            SttHooks()
        }
        return try {
            voiceModels.stt.start(context, ref, tag, hooks, voiceModels.stt.backupsFor(ref))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            FailedSession(SpeechFailure.Provider(VoiceModelError.from(error)))
        }
    }

    private fun startLegacy(language: String?): SpeechSession {
        val spec = legacySpec()
        if (spec is SpeechEngineSpec.Unavailable) return FailedSession(SpeechFailure.Unavailable(spec.why))
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return FailedSession(SpeechFailure.NoPermission)
        }
        val tag = language ?: SystemSpeech.speechTag(AppLanguage.current(context))
        return when (spec) {
            is SpeechEngineSpec.Doubao -> {
                val credentials = settings.doubaoCredentials()
                    ?: return FailedSession(SpeechFailure.Unavailable(SpeechEngineSpec.Why.DoubaoNotConfigured))
                DoubaoSpeech(PcmRecorder(streaming = true), { DoubaoTransport().connect(credentials, spec.resourceId) })
            }
            is SpeechEngineSpec.FunAsr -> LiveSpeech(PcmRecorder(streaming = true, unbounded = true), FunAsrProtocol(spec.language), { LiveAsrTransport().connect(spec.url) })
            is SpeechEngineSpec.Bailian -> {
                val key = settings.bailianKey(spec.region)
                    ?: return FailedSession(SpeechFailure.Unavailable(SpeechEngineSpec.Why.BailianNotConfigured))
                LiveSpeech(PcmRecorder(streaming = true, unbounded = true), BailianProtocol(spec.model, spec.language), {
                    LiveAsrTransport().connect(spec.region.endpoint(spec.workspace), mapOf("Authorization" to "Bearer $key"))
                })
            }
            is SpeechEngineSpec.System -> {
                val compatibility = SystemSpeech.serviceCompatibility()
                SystemSpeechSession(
                    context, spec.onDevice, tag,
                    onNoResponse = settings::noteSystemSilent, onAnswered = settings::noteSystemAnswered,
                    attempts = SystemSpeech.attempts(SystemSpeech.services(context), settings.systemService, compatibility),
                    compatibility = compatibility,
                    serviceWithoutMic = { named, onDevice -> SpeechServiceMic.missing(context, named, onDevice) },
                )
            }
            is SpeechEngineSpec.Provider -> {
                val iso = SystemSpeech.isoCode(tag)
                ProviderSpeech(PcmRecorder(), { wav ->
                    val provider = providers.provider(spec.provider.id)
                        ?: throw ModelError.BadResponse(tr(R.string.voice_unavailable_provider_gone))
                    transcriber(provider).transcribe(provider, providers.providerKey(provider.id), spec.model, spec.method, wav, iso)
                })
            }
            is SpeechEngineSpec.Unavailable -> FailedSession(SpeechFailure.Unavailable(spec.why))
            // Vendor recognition exists only in the catalog path; the legacy path never resolves to it.
            is SpeechEngineSpec.Vendor -> FailedSession(SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemGone))
        }
    }
}
