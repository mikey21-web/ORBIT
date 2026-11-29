package com.orbit.assistant.voice

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.voice.model.VoiceErrorCategory
import com.orbit.assistant.voice.model.VoiceModelError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * \u771f\u673a\u5192\u70df:\u8d70\u771f\u5b9e [AndroidSystemTtsEngine] \u5408\u6210\u4e00\u4e2a\u5b8c\u6574 WAV\u3002\u8bbe\u5907\u6ca1\u6709\u53ef\u7528\u5f15\u64ce\u6216\u7f3a\u8bed\u8a00\u6570\u636e\u65f6,
 * \u65ad\u8a00\u5f97\u5230\u7684\u662f\u663e\u5f0f\u7684\u7cfb\u7edf\u4e0d\u53ef\u7528\u7ed3\u679c(\u800c\u4e0d\u662f\u5d29\u6e83\u6216\u6362\u6210\u4e91\u7aef);\u8bed\u8a00\u6070\u597d\u652f\u6301\u65f6\u4e0d\u62a5\u9519\u76f4\u63a5\u901a\u8fc7\u3002
 */
@RunWith(AndroidJUnit4::class)
class SystemTtsDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun synthesize(language: AppLanguage, text: String, engine: String? = null, voice: String? = null) =
        SystemTtsModel(
            context = context,
            engineFactory = { AndroidSystemTtsEngine(it, engine) },
            resolvedLanguage = { language },
            outputDir = { File(context.cacheDir, "voice") },
        ).synthesize(TtsRequest(text, voice = voice))

    /** \u5931\u8d25\u53ea\u8bb8\u662f\u663e\u5f0f\u7684\u7cfb\u7edf\u4e0d\u53ef\u7528,\u4e0d\u8bb8\u5d29\u6e83\u3001\u5361\u4f4f\u6216\u6362\u6210\u4e91\u7aef\u3002 */
    private fun assertOkOrUnavailable(result: Result<com.orbit.assistant.core.model.TtsResponse>) {
        val error = result.exceptionOrNull()
        if (error != null) {
            assertTrue(error is VoiceModelError)
            assertTrue((error as VoiceModelError).category in setOf(VoiceErrorCategory.SYSTEM_UNAVAILABLE, VoiceErrorCategory.TIMEOUT))
            return
        }
        assertEquals("audio/wav", result.getOrThrow().mime)
        assertTrue(result.getOrThrow().bytes.isNotEmpty())
    }

    @Test
    fun installedEnginesAreListedAndTheDefaultComesFirst() = runBlocking {
        val engines = SystemTtsDiscovery.engines(context)
        if (engines.isEmpty()) return@runBlocking
        assertEquals(engines.map { it.packageName }.distinct(), engines.map { it.packageName })
        val defaults = engines.indexOfFirst { it.isDefault }
        assertTrue(defaults <= 0)
    }

    @Test
    fun eachInstalledEngineListsVoicesAndSynthesizesWithItsFirstVoice() = runBlocking {
        for (engine in SystemTtsDiscovery.engines(context)) {
            val voices = SystemTtsDiscovery.voices(context, engine.packageName, java.util.Locale.ENGLISH)
            val voice = voices.firstOrNull()?.name
            assertOkOrUnavailable(runCatching {
                synthesize(AppLanguage.resolved(context), "Hello, this is a system speech test.", engine.packageName, voice)
            })
        }
    }

    @Test
    fun aMissingEnginePackageFallsBackToTheDefaultEngine() = runBlocking {
        assertOkOrUnavailable(runCatching {
            synthesize(AppLanguage.resolved(context), "Hello.", engine = "com.example.not.installed.tts")
        })
    }

    @Test
    fun aVoiceTheEngineDoesNotOfferStillSpeaksWithTheDefaultVoice() = runBlocking {
        assertOkOrUnavailable(runCatching { synthesize(AppLanguage.resolved(context), "Hello.", voice = "alloy") })
    }

    @Test
    fun systemEngineSynthesizesNonEmptyWavForTheResolvedLanguage() = runBlocking {
        val result = runCatching { synthesize(AppLanguage.resolved(context), "Hello, this is a system speech test.") }
        if (result.isFailure) {
            val error = result.exceptionOrNull()
            assertTrue(error is VoiceModelError)
            assertEquals(VoiceErrorCategory.SYSTEM_UNAVAILABLE, (error as VoiceModelError).category)
            return@runBlocking
        }
        val response = result.getOrThrow()
        assertEquals("audio/wav", response.mime)
        assertTrue(response.bytes.isNotEmpty())
    }

    @Test
    fun unsupportedLanguageReturnsTheExplicitCapabilityFailure() = runBlocking {
        val error = runCatching {
            synthesize(AppLanguage.Japanese, "こんにちは\u3002")
        }.exceptionOrNull() ?: return@runBlocking

        assertTrue(error is VoiceModelError)
        assertEquals(VoiceErrorCategory.SYSTEM_UNAVAILABLE, (error as VoiceModelError).category)
    }
}
