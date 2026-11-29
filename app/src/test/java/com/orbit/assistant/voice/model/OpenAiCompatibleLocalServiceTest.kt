package com.orbit.assistant.voice.model

import android.content.ContextWrapper
import com.orbit.assistant.core.model.StreamingTtsModel
import com.orbit.assistant.core.model.TtsAudioPart
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.voice.SpeechEngineSpec
import com.orbit.assistant.voice.Transcriber
import com.orbit.assistant.voice.Wav
import com.orbit.assistant.voice.model.adapters.OpenAiSpeechTtsAdapter
import com.orbit.assistant.voice.model.adapters.ProviderSttAdapter
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u300cOpenAI \u517c\u5bb9\u670d\u52a1\u300d\u8868\u5355\u5b58\u4e0b\u7684\u4e0d\u52a0\u5bc6\u5730\u5740(\u81ea\u5df1\u5728\u5c40\u57df\u7f51\u8dd1\u7684\u670d\u52a1)\u4e00\u8def\u8d70\u5230\u8bf7\u6c42:\u4ece\u8868\u5355\u7684\u8f93\u5165\u5230\u76ee\u5f55\u3001
 * \u8d26\u53f7\u89e3\u6790\u3001\u6717\u8bfb\u548c\u8f6c\u6587\u5b57\u7684\u9002\u914d\u5668,\u8bf7\u6c42\u53d1\u5230\u90a3\u4e2a http \u5730\u5740,\u5e26\u7740\u586b\u7684 Key\u3002
 */
class OpenAiCompatibleLocalServiceTest {
    private val server = MockWebServer().apply { start() }
    private val catalog = VoiceCatalogStore(MemoryVoiceCatalogBackend(), migrated = true)
    private val credentials = VoiceCredentialStore(
        object : VoiceCredentialBackend {
            val values = mutableMapOf<String, String>()
            override fun read(secretId: String): String? = values[secretId]
            override fun write(secretId: String, value: String): Boolean { values[secretId] = value; return true }
            override fun delete(secretId: String) { values.remove(secretId) }
        },
        object : KeyCipher {
            override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()
            override fun decrypt(data: ByteArray): ByteArray = data.reversedArray()
        },
    )
    private val noChatAccounts = object : VoiceProviderAccountSource {
        override fun provider(id: String): Provider? = null
        override fun activeApiKey(id: String): String? = null
        override fun hasKey(id: String): Boolean = false
        override fun keyRevision(id: String): Long = 0L
        override fun headers(provider: Provider): Map<String, String> = emptyMap()
    }
    private val resolver = VoiceAccountResolver(noChatAccounts, credentials)

    @After fun stop() = server.shutdown()

    /** \u8868\u5355\u91cc\u586b\u5730\u5740\u3001Key \u548c\u6a21\u578b\u540d,\u5b58\u8fdb\u76ee\u5f55,\u518d\u7167\u8fd0\u884c\u65f6\u90a3\u6837\u89e3\u6790\u51fa\u6765\u3002 */
    private fun saved(sttModel: String = "", ttsModel: String = "", ttsVoice: String = ""): ResolvedVoiceModel {
        val address = server.url("/v1").toString()
        assertTrue(address, address.startsWith("http://"))
        val plan = VoicePresets.plan(VoicePreset.OpenAiCompatible("", address, "lan-key", sttModel = sttModel, ttsModel = ttsModel, ttsVoice = ttsVoice))
        val ref = VoicePresets.apply(VoiceAccountManager(catalog, credentials), catalog, plan).single()
        val snapshot = catalog.state.value
        val model = snapshot.models.single { it.serviceId == ref.serviceId && it.id == ref.modelId }
        return resolver.resolve(snapshot.services.single { it.id == ref.serviceId }, model)
    }

    @Test fun `read aloud reaches the plain http address with the key`() = runBlocking {
        val wav = ByteArray(44).also {
            "RIFF".toByteArray().copyInto(it, 0)
            "WAVE".toByteArray().copyInto(it, 8)
        }
        server.enqueue(MockResponse().setHeader("Content-Type", "audio/wav").setBody(Buffer().write(wav)))

        val tts = OpenAiSpeechTtsAdapter(http = OkHttpClient())
            .create(ContextWrapper(null), saved(ttsModel = "speak"), TtsCapabilities(formats = setOf("wav")))
        val part = (tts as StreamingTtsModel).streamAudio(TtsRequest("hello", voice = "tester", format = "wav")).single()

        assertEquals("audio/wav", (part as TtsAudioPart.Complete).response.mime)
        val request = server.takeRequest()
        assertFalse(request.requestUrl!!.isHttps)
        assertEquals("/v1/audio/speech", request.path)
        assertEquals("Bearer lan-key", request.getHeader("Authorization"))
        assertTrue(request.body.readUtf8().contains("\"model\":\"speak\""))
    }

    private fun wavReply() = MockResponse().setHeader("Content-Type", "audio/wav").setBody(
        Buffer().write(ByteArray(44).also {
            "RIFF".toByteArray().copyInto(it, 0)
            "WAVE".toByteArray().copyInto(it, 8)
        }),
    )

    private fun speaker(model: ResolvedVoiceModel) = OpenAiSpeechTtsAdapter(http = OkHttpClient())
        .create(ContextWrapper(null), model, TtsCapabilities(formats = setOf("wav")))

    @Test fun `a test or a reading with no voice picked uses the voice entered with the service`() = runBlocking {
        val tts = speaker(saved(ttsModel = "speak", ttsVoice = " zh_female "))
        // \u300c\u4fdd\u5b58\u5e76\u6d4b\u8bd5\u300d\u300c\u8bd5\u542c\u300d\u53d1\u7684\u5c31\u662f\u4e0d\u5e26\u97f3\u8272\u7684\u8bf7\u6c42
        server.enqueue(wavReply())
        tts.synthesize(TtsRequest("hello"))
        assertTrue(server.takeRequest().body.readUtf8().contains("\"voice\":\"zh_female\""))
        // \u6d41\u5f0f\u6717\u8bfb\u8d70\u7684\u662f\u53e6\u4e00\u4e2a\u5165\u53e3,\u540c\u6837\u8865\u4e0a
        server.enqueue(wavReply())
        (tts as StreamingTtsModel).streamAudio(TtsRequest("hello", voice = "")).single()
        assertTrue(server.takeRequest().body.readUtf8().contains("\"voice\":\"zh_female\""))
        // \u7528\u6237\u5728\u6717\u8bfb\u9875\u9009\u8fc7\u97f3\u8272\u7684,\u7167\u7528\u6237\u9009\u7684
        server.enqueue(wavReply())
        tts.synthesize(TtsRequest("hello", voice = "picked"))
        assertTrue(server.takeRequest().body.readUtf8().contains("\"voice\":\"picked\""))
    }

    @Test fun `without a voice anywhere the request is refused before it is sent`() = runBlocking {
        val tts = speaker(saved(ttsModel = "speak"))
        val error = runCatching { tts.synthesize(TtsRequest("hello")) }.exceptionOrNull()
        assertTrue(error.toString(), error is VoiceModelError)
        assertEquals(0, server.requestCount)
    }

    @Test fun `speech to text reaches the plain http address with the key`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"text":"\u4f60\u597d"}"""))

        val model = saved(sttModel = "listen")
        val spec = ProviderSttAdapter(SttProtocol.AudioTranscriptions).spec(model) as SpeechEngineSpec.Provider
        // \u7167\u6309\u4f4f\u8bf4\u8bdd\u65f6\u7684\u63a5\u6cd5\u5199\u7684(\u90a3\u4e00\u6bb5\u8981\u5f55\u97f3,\u8fd9\u91cc\u4e0d\u8dd1):\u5730\u5740\u53d6\u81ea\u9002\u914d\u5668\u7ed9\u51fa\u7684\u670d\u52a1\u5546,Key \u53d6\u81ea\u89e3\u6790\u51fa\u7684\u8d26\u53f7
        val text = Transcriber(OkHttpClient())
            .transcribe(spec.provider, model.account.credentials.apiKey.ifBlank { null }, spec.model, spec.method, Wav.silence(100), null)

        assertEquals("\u4f60\u597d", text)
        val request = server.takeRequest()
        assertFalse(request.requestUrl!!.isHttps)
        assertEquals("/v1/audio/transcriptions", request.path)
        assertEquals("Bearer lan-key", request.getHeader("Authorization"))
    }
}
