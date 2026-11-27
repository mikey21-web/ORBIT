package com.orbit.assistant.voice.model

import com.orbit.assistant.voice.model.adapters.AndroidSystemSttAdapter
import com.orbit.assistant.voice.model.adapters.AndroidSystemTtsAdapter
import com.orbit.assistant.voice.model.adapters.BailianSttAdapter
import com.orbit.assistant.voice.model.adapters.DoubaoSttAdapter
import com.orbit.assistant.voice.model.adapters.FunAsrSttAdapter
import com.orbit.assistant.voice.model.adapters.GeminiTtsAdapter
import com.orbit.assistant.voice.model.adapters.OpenAiRealtimeAdapter
import com.orbit.assistant.voice.model.adapters.OpenAiSpeechTtsAdapter
import com.orbit.assistant.voice.model.adapters.ProviderSttAdapter
import com.orbit.assistant.voice.model.adapters.RealtimeAdapter
import com.orbit.assistant.voice.model.adapters.SttAdapter
import com.orbit.assistant.voice.model.adapters.TtsAdapter
import com.orbit.assistant.voice.model.adapters.VendorSttAdapter
import com.orbit.assistant.voice.model.adapters.VendorTtsAdapter
import com.orbit.assistant.voice.model.adapters.VolcDuplexRealtimeAdapter

class VoiceAdapterRegistry(
    sttAdapters: List<SttAdapter> = listOf(
        AndroidSystemSttAdapter(),
        ProviderSttAdapter(SttProtocol.AudioTranscriptions),
        ProviderSttAdapter(SttProtocol.ChatInputAudio),
        ProviderSttAdapter(SttProtocol.GeminiInline),
        DoubaoSttAdapter(),
        FunAsrSttAdapter(),
        BailianSttAdapter(),
    ) + VendorSttAdapter.PROTOCOLS.map(::VendorSttAdapter),
    ttsAdapters: List<TtsAdapter> = listOf(
        OpenAiSpeechTtsAdapter(),
        GeminiTtsAdapter(),
        AndroidSystemTtsAdapter(),
    ) + VendorTtsAdapter.PROTOCOLS.map(::VendorTtsAdapter),
    realtimeAdapters: List<RealtimeAdapter> = listOf(
        VolcDuplexRealtimeAdapter(),
        OpenAiRealtimeAdapter(),
    ),
) {
    private val stt = sttAdapters.associateBy { it.protocol }
    private val tts = ttsAdapters.associateBy { it.protocol }
    private val realtime = realtimeAdapters.associateBy { it.protocol }

    fun stt(model: ResolvedVoiceModel): SttAdapter {
        val binding = model.model.stt ?: throw VoiceModelError.Unsupported(VoiceCapability.STT)
        return stt[binding.protocol] ?: throw VoiceModelError.Unsupported(VoiceCapability.STT, binding.protocol.name)
    }

    fun tts(model: ResolvedVoiceModel): TtsAdapter {
        val binding = model.model.tts ?: throw VoiceModelError.Unsupported(VoiceCapability.TTS)
        return tts[binding.protocol] ?: throw VoiceModelError.Unsupported(VoiceCapability.TTS, binding.protocol.name)
    }

    fun realtime(model: ResolvedVoiceModel): RealtimeAdapter {
        val binding = model.model.realtime ?: throw VoiceModelError.Unsupported(VoiceCapability.REALTIME)
        return realtime[binding.protocol]
            ?: throw VoiceModelError.Unsupported(VoiceCapability.REALTIME, binding.protocol.name)
    }
}
