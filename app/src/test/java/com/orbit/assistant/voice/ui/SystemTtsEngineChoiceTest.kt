package com.orbit.assistant.voice.ui

import android.content.Context
import android.content.ContextWrapper
import android.speech.tts.TextToSpeech
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.settings.FeatureFlagsCapsuleTest.MemoryPrefs
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.voice.SystemTtsEngine
import com.orbit.assistant.voice.SystemTtsEngineInfo
import com.orbit.assistant.voice.SystemVoiceResult
import com.orbit.assistant.voice.model.MemoryVoiceCatalogBackend
import com.orbit.assistant.voice.model.ResolvedAccount
import com.orbit.assistant.voice.model.ResolvedVoiceModel
import com.orbit.assistant.voice.model.TtsBinding
import com.orbit.assistant.voice.model.TtsProtocol
import com.orbit.assistant.voice.model.TtsSelectionController
import com.orbit.assistant.voice.model.VoiceCatalogBackend
import com.orbit.assistant.voice.model.VoiceCatalogStore
import com.orbit.assistant.voice.model.VoiceModelError
import com.orbit.assistant.voice.model.adapters.AndroidSystemTtsAdapter
import com.orbit.assistant.voice.model.voiceTestEnvironment
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** \u7cfb\u7edf\u6717\u8bfb\u7684\u5f15\u64ce\u9009\u62e9:\u5b58\u5728\u76ee\u5f55\u91cc\u3001\u8de8\u91cd\u542f\u3001\u65e7\u6570\u636e\u517c\u5bb9\u3001\u548c\u97f3\u8272\u7684\u5148\u540e,\u4ee5\u53ca\u9002\u914d\u5668\u628a\u5b83\u4ea4\u7ed9\u5f15\u64ce\u3002 */
class SystemTtsEngineChoiceTest {
    private class FlakyBackend(initial: String? = null) : VoiceCatalogBackend {
        var value: String? = initial
        var failWrites = false
        override fun read(): String? = value
        override fun write(value: String): Boolean {
            if (failWrites) return false
            this.value = value
            return true
        }
    }

    private fun systemBinding(catalog: VoiceCatalogStore): TtsBinding? = catalog.state.value.models.first {
        it.serviceId == TtsSelectionController.SYSTEM_TTS_REF.serviceId && it.id == TtsSelectionController.SYSTEM_TTS_REF.modelId
    }.tts

    @Test fun engineIsStoredOnTheSystemModelAndSurvivesRestart() {
        val backend = MemoryVoiceCatalogBackend()
        val env = voiceTestEnvironment(VoiceCatalogStore(backend))
        assertEquals("", env.tts.systemEngine())

        assertTrue(env.tts.setSystemEngine("com.example.tts"))
        assertFalse(env.tts.setSystemEngine("com.example.tts"))

        // \u91cd\u542f:\u73af\u5883\u521d\u59cb\u5316\u4f1a\u6309\u5f53\u524d\u7248\u672c\u91cd\u5199\u5185\u7f6e\u7ed1\u5b9a,\u4f46\u8981\u7559\u7740\u5f15\u64ce
        val restarted = voiceTestEnvironment(VoiceCatalogStore(MemoryVoiceCatalogBackend(backend.value)))
        assertEquals("com.example.tts", restarted.tts.systemEngine())
        assertEquals(TtsProtocol.AndroidSystem, systemBinding(restarted.catalog)?.protocol)
    }

    @Test fun builtinBindingIsRepairedWithoutLosingTheEngine() {
        val backend = MemoryVoiceCatalogBackend()
        val env = voiceTestEnvironment(VoiceCatalogStore(backend))
        env.catalog.upsertModel(
            TtsSelectionController.SYSTEM_TTS_MODEL.copy(tts = TtsBinding(TtsProtocol.AndroidSystem, voice = "stale", engine = "com.example.tts")),
        )

        val restarted = voiceTestEnvironment(VoiceCatalogStore(MemoryVoiceCatalogBackend(backend.value)))

        assertEquals(TtsBinding(TtsProtocol.AndroidSystem, engine = "com.example.tts"), systemBinding(restarted.catalog))
    }

    @Test fun snapshotSavedBeforeEnginesExistedReadsAsTheDefaultEngine() {
        val old = """{"schemaVersion":1,"services":[{"id":"android-system","name":"Android system","account":{"type":"None"}}],""" +
            """"models":[{"serviceId":"android-system","id":"system-tts","displayName":"Android system speech synthesis",""" +
            """"tts":{"protocol":"AndroidSystem","endpoint":"","region":"","voice":"","voices":[],"voiceNames":{}}}],""" +
            """"selections":{"tts":{"serviceId":"android-system","modelId":"system-tts","capability":"TTS"}},"legacyMigrationComplete":true}"""
        val catalog = VoiceCatalogStore(MemoryVoiceCatalogBackend(old), migrated = true)
        assertNull(catalog.state.value.error)

        val env = voiceTestEnvironment(catalog)

        assertEquals("", env.tts.systemEngine())
        assertEquals(TtsSelectionController.SYSTEM_TTS_REF, env.tts.current())
    }

    @Test fun changingTheEngineClearsThePickedVoiceOnlyAfterTheWrite() {
        val env = voiceTestEnvironment(VoiceCatalogStore(MemoryVoiceCatalogBackend()))
        val settings = VoiceSettings(MemoryPrefs())
        settings.setVoice("en-us-x-voice-local")

        assertTrue(chooseSystemTtsEngine(env.tts, settings, "com.example.tts"))

        assertEquals("com.example.tts", env.tts.systemEngine())
        assertEquals("", settings.state.value.voice)
    }

    @Test fun repickingTheSameEngineKeepsTheVoice() {
        val env = voiceTestEnvironment(VoiceCatalogStore(MemoryVoiceCatalogBackend()))
        env.tts.setSystemEngine("com.example.tts")
        val settings = VoiceSettings(MemoryPrefs())
        settings.setVoice("v1")

        assertFalse(chooseSystemTtsEngine(env.tts, settings, "com.example.tts"))

        assertEquals("v1", settings.state.value.voice)
    }

    @Test fun aFailedCatalogWriteKeepsTheOldEngineAndVoice() {
        val backend = FlakyBackend()
        val env = voiceTestEnvironment(VoiceCatalogStore(backend))
        val settings = VoiceSettings(MemoryPrefs())
        settings.setVoice("v1")
        backend.failWrites = true

        assertFalse(chooseSystemTtsEngine(env.tts, settings, "com.example.tts"))

        assertEquals("", env.tts.systemEngine())
        assertEquals("v1", settings.state.value.voice)
    }

    @Test fun adapterHandsTheBindingEngineToTheEngineFactory() = runTest {
        val packages = mutableListOf<String?>()
        val adapter = AndroidSystemTtsAdapter { _, pkg ->
            packages += pkg
            FailingEngine()
        }
        val app = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getCacheDir(): File = File(System.getProperty("java.io.tmpdir"))
        }
        for (engine in listOf("com.example.tts", " ")) {
            val model = TtsSelectionController.SYSTEM_TTS_MODEL.copy(tts = TtsBinding(TtsProtocol.AndroidSystem, engine = engine))
            val resolved = ResolvedVoiceModel(TtsSelectionController.SYSTEM_TTS_SERVICE, model, ResolvedAccount.None, "fp")
            val error = runCatching { adapter.create(app, resolved, TtsCapabilities()).synthesize(TtsRequest("hi")) }.exceptionOrNull()
            assertTrue(error is VoiceModelError)
        }

        assertEquals(listOf("com.example.tts", null), packages)
    }

    @Test fun duplicateEngineNamesAreToldApart() {
        val labels = engineLabels(
            listOf(
                SystemTtsEngineInfo("com.example.a", "Speech"),
                SystemTtsEngineInfo("com.example.b", "Speech"),
                SystemTtsEngineInfo("com.example.c", "Other"),
            ),
        )

        assertEquals("Speech (com.example.a)", labels["com.example.a"])
        assertEquals("Speech (com.example.b)", labels["com.example.b"])
        assertEquals("Other", labels["com.example.c"])
    }

    /** \u521d\u59cb\u5316\u5c31\u5931\u8d25\u7684\u5f15\u64ce:\u5408\u6210\u5728\u7528\u5230\u754c\u9762\u8bed\u8a00\u4e4b\u524d\u5c31\u505c\u4e0b\u3002 */
    private class FailingEngine : SystemTtsEngine {
        override fun init(onInit: (Int) -> Unit) = onInit(TextToSpeech.ERROR)
        override fun setLanguage(locale: Locale) = TextToSpeech.ERROR
        override fun setSpeechRate(rate: Float) = TextToSpeech.ERROR
        override fun setVoice(voiceName: String) = SystemVoiceResult.Failed
        override fun setOnUtteranceProgressListener(onDone: (String) -> Unit, onError: (String) -> Unit) {}
        override fun synthesizeToFile(text: String, file: File, utteranceId: String) = TextToSpeech.ERROR
        override fun stop() {}
        override fun shutdown() {}
    }
}
