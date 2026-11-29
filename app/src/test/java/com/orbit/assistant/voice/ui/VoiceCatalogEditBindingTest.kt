package com.orbit.assistant.voice.ui

import com.orbit.assistant.voice.model.RealtimeBinding
import com.orbit.assistant.voice.model.RealtimeProtocol
import com.orbit.assistant.voice.model.SttBinding
import com.orbit.assistant.voice.model.SttProtocol
import com.orbit.assistant.voice.model.TtsBinding
import com.orbit.assistant.voice.model.TtsProtocol
import org.junit.Assert.assertEquals
import org.junit.Test

/** \u7f16\u8f91\u8868\u5355\u53ea\u9732\u51fa\u534f\u8bae\u548c\u5730\u5740;\u8868\u5355\u4e4b\u5916\u7684\u534f\u8bae\u53c2\u6570(\u8ba1\u8d39\u65b9\u6848\u3001\u5730\u57df\u3001\u8bed\u8a00\u3001\u97f3\u8272)\u7f16\u8f91\u540e\u5fc5\u987b\u539f\u6837\u7559\u4e0b\u3002 */
class VoiceCatalogEditBindingTest {
    @Test fun `editing keeps stt parameters the form does not show`() {
        val saved = SttBinding(
            SttProtocol.DoubaoStreaming, endpoint = "wss://old", region = "cn", resourceId = "plan-concurrent",
            businessSpace = "space-1", language = "zh",
        )
        val edited = editedSttBinding(saved, SttProtocol.DoubaoStreaming, "wss://new")
        assertEquals(saved.copy(endpoint = "wss://new"), edited)
    }

    @Test fun `switching stt protocol drops the old protocol's parameters`() {
        val saved = SttBinding(SttProtocol.BailianStreaming, region = "singapore", businessSpace = "llm-1", language = "en")
        assertEquals(
            SttBinding(SttProtocol.AudioTranscriptions, endpoint = "https://x"),
            editedSttBinding(saved, SttProtocol.AudioTranscriptions, "https://x"),
        )
    }

    @Test fun `new stt binding has only protocol and endpoint`() {
        assertEquals(SttBinding(SttProtocol.FunAsrStreaming, endpoint = "ws://h"), editedSttBinding(null, SttProtocol.FunAsrStreaming, "ws://h"))
    }

    @Test fun `editing keeps the realtime speaker`() {
        val saved = RealtimeBinding(RealtimeProtocol.VolcDuplex, endpoint = "wss://a", speaker = "warm-voice")
        assertEquals(saved.copy(endpoint = "wss://b"), editedRealtimeBinding(saved, RealtimeProtocol.VolcDuplex, "wss://b"))
        assertEquals(
            RealtimeBinding(RealtimeProtocol.OpenAiRealtime, endpoint = "wss://c"),
            editedRealtimeBinding(saved, RealtimeProtocol.OpenAiRealtime, "wss://c"),
        )
    }

    @Test fun `tts binding follows the same rule`() {
        val saved = TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = "https://a")
        assertEquals(TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = "https://b"), editedTtsBinding(saved, TtsProtocol.OpenAiSpeech, "https://b"))
        assertEquals(TtsBinding(TtsProtocol.GeminiTts, endpoint = ""), editedTtsBinding(saved, TtsProtocol.GeminiTts, ""))
    }
}
