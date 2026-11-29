package com.orbit.assistant.media

import android.content.ContextWrapper
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsModel
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.core.model.TtsResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidAudioPortTest {
    @Test fun generationAndSpeakingUseConfiguredVoiceAndSpeedUnlessOverridden() = runTest {
        val requests = mutableListOf<TtsRequest>()
        val response = TtsResponse(byteArrayOf(1, 2), "audio/wav")
        val model = object : TtsModel {
            override val name = "tts"
            override val capabilities = TtsCapabilities()
            override suspend fun synthesize(request: TtsRequest): TtsResponse {
                requests += request
                return response
            }
        }
        val played = mutableListOf<TtsResponse>()
        val port = AndroidAudioPort(ContextWrapper(null), "conversation", model, model.capabilities,
            onSpeak = { played += it }, defaultVoice = "alloy", defaultSpeed = 1.2f)

        port.synthesize(TtsRequest("\u9ed8\u8ba4\u751f\u6210"))
        port.speak(TtsRequest("\u9ed8\u8ba4\u6717\u8bfb"))
        port.synthesize(TtsRequest("\u6307\u5b9a\u97f3\u8272", voice = "nova"))
        port.speak(TtsRequest("\u6307\u5b9a\u97f3\u8272\u548c\u901f\u5ea6", voice = "nova", speed = 0.8f))

        assertEquals(listOf("alloy", "alloy", "nova", "nova"), requests.map { it.voice })
        assertEquals(listOf(1.2f, 1.2f, 1.2f, 0.8f), requests.map { it.speed })
        assertEquals(listOf(response, response), played)
    }
}
