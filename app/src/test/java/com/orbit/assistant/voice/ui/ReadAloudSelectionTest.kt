package com.orbit.assistant.voice.ui

import com.orbit.assistant.settings.FeatureFlagsCapsuleTest
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.voice.model.MemoryVoiceCatalogBackend
import com.orbit.assistant.voice.model.TtsBinding
import com.orbit.assistant.voice.model.TtsProtocol
import com.orbit.assistant.voice.model.VoiceAccount
import com.orbit.assistant.voice.model.VoiceCapability
import com.orbit.assistant.voice.model.VoiceCatalogStore
import com.orbit.assistant.voice.model.VoiceModel
import com.orbit.assistant.voice.model.VoiceModelRef
import com.orbit.assistant.voice.model.VoiceService
import com.orbit.assistant.voice.model.voiceTestEnvironment
import org.junit.Assert.assertEquals
import org.junit.Test

/** \u6362\u6717\u8bfb\u6a21\u578b\u65f6\u97f3\u8272\u56de\u5230\u65b0\u6a21\u578b\u81ea\u5df1\u7684\u9ed8\u8ba4([selectReadAloud]);\u91cd\u9009\u540c\u4e00\u4e2a\u4e0d\u52a8\u3002 */
class ReadAloudSelectionTest {
    private val catalog = VoiceCatalogStore(MemoryVoiceCatalogBackend(), migrated = true).apply {
        upsertService(VoiceService("a", "A", VoiceAccount.None))
        upsertService(VoiceService("b", "B", VoiceAccount.None))
        upsertModel(VoiceModel("a", "m", "M", tts = TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = "http://a/v1")))
        upsertModel(VoiceModel("b", "m", "M", tts = TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = "http://b/v1", voice = "own")))
    }
    private val environment = voiceTestEnvironment(catalog)
    private val settings = VoiceSettings(FeatureFlagsCapsuleTest.MemoryPrefs())
    private val a = VoiceModelRef("a", "m", VoiceCapability.TTS)
    private val b = VoiceModelRef("b", "m", VoiceCapability.TTS)

    @Test fun `picking another model drops the voice chosen for the previous one`() {
        selectReadAloud(environment, settings, a)
        settings.setVoice("alloy")

        selectReadAloud(environment, settings, a)
        assertEquals("alloy", settings.state.value.voice)

        selectReadAloud(environment, settings, b)
        assertEquals(b, catalog.state.value.selections.tts)
        assertEquals("", settings.state.value.voice)
    }

    @Test fun `while the old settings are still in charge the voice is left alone`() {
        // \u8fc1\u79fb\u6ca1\u6210\u529f:\u6717\u8bfb\u8fd8\u6309\u65e7\u9009\u62e9\u91cc\u8bb0\u7684\u97f3\u8272\u8bfb,\u8fd9\u91cc\u9009\u4ec0\u4e48\u90fd\u4e0d\u8be5\u628a\u5b83\u6e05\u6389
        val legacy = VoiceCatalogStore(MemoryVoiceCatalogBackend(), migrated = false).apply {
            upsertService(VoiceService("a", "A", VoiceAccount.None))
            upsertModel(VoiceModel("a", "m", "M", tts = TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = "http://a/v1")))
        }
        settings.setVoice("mine")

        selectReadAloud(voiceTestEnvironment(legacy), settings, a)

        assertEquals("mine", settings.state.value.voice)
    }

    @Test fun `a failed catalog write keeps the old model and its voice`() {
        val backend = object : com.orbit.assistant.voice.model.VoiceCatalogBackend {
            var value: String? = null
            var fail = false
            override fun read(): String? = value
            override fun write(value: String): Boolean {
                if (fail) return false
                this.value = value
                return true
            }
        }
        val store = VoiceCatalogStore(backend, migrated = true).apply {
            upsertService(VoiceService("a", "A", VoiceAccount.None))
            upsertService(VoiceService("b", "B", VoiceAccount.None))
            upsertModel(VoiceModel("a", "m", "M", tts = TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = "http://a/v1")))
            upsertModel(VoiceModel("b", "m", "M", tts = TtsBinding(TtsProtocol.OpenAiSpeech, endpoint = "http://b/v1")))
        }
        val env = voiceTestEnvironment(store)
        selectReadAloud(env, settings, a)
        settings.setVoice("alloy")
        backend.fail = true

        val error = runCatching { selectReadAloud(env, settings, b) }.exceptionOrNull()

        org.junit.Assert.assertTrue(error is IllegalStateException)
        assertEquals(a, store.state.value.selections.tts)
        assertEquals("alloy", settings.state.value.voice)
    }
}
