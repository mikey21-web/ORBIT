package com.orbit.assistant.voice.model

import android.content.ContextWrapper
import com.orbit.assistant.core.model.KeyPoolManager
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.StreamingTtsModel
import com.orbit.assistant.core.model.TtsAudioPart
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsModel
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.core.model.TtsResponse
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.activeApiKey
import com.orbit.assistant.settings.connect
import com.orbit.assistant.voice.Wav
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Collections
import javax.crypto.KeyGenerator

/**
 * \u8bed\u97f3\u5907\u63f4\u94fe\u548c\u5bc6\u94a5\u6c60\u5bf9\u7740\u672c\u5730\u5047\u670d\u52a1\u771f\u8dd1\u4e00\u904d:\u501f\u7528\u5bf9\u8bdd\u8d26\u53f7\u7684\u8bed\u97f3\u6a21\u578b\u548c\u5bf9\u8bdd\u6a21\u578b\u7528\u540c\u4e00\u4e2a [KeyPoolManager.shared] \u6c60,
 * 429 \u8bb0\u51b7\u5374\u6362\u4e0b\u4e00\u628a;\u6574\u4e2a\u6a21\u578b\u8fc7\u8f7d(5xx)\u624d\u6362\u94fe\u4e0a\u7684\u4e0b\u4e00\u4e2a\u6a21\u578b\u3002
 */
class VoiceFailoverSimulationTest {
    @get:Rule val tmp = TemporaryFolder()

    private val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val server = MockWebServer().apply { start() }
    private val context = ContextWrapper(null)
    private val wav = Wav.silence(80)
    private val store by lazy { ProviderStore(tmp.newFolder(), AesGcmKeyCipher { aes }) }
    private val catalog = VoiceCatalogStore(MemoryVoiceCatalogBackend(), migrated = true)
    private val trace: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @After fun tearDown() {
        server.shutdown()
    }

    private fun sttModel(path: String, keys: String, model: String): VoiceModelRef {
        val p = store.connect(path, ProviderConfig.Kind.OpenAiCompat, server.url("/$path/v1").toString().trimEnd('/'), keys, emptyList())
        KeyPoolManager.shared.reset(p.id)
        val service = VoiceService("provider:${p.id}", path, VoiceAccount.ExistingProvider(p.id))
        catalog.upsertService(service)
        catalog.upsertModel(VoiceModel(service.id, model, model, stt = SttBinding(SttProtocol.AudioTranscriptions)))
        return VoiceModelRef(service.id, model, VoiceCapability.STT)
    }

    private fun providerId(ref: VoiceModelRef) = ref.serviceId.removePrefix("provider:")

    @Test fun `throttled key rotates inside the shared chat pool, then an overloaded model fails over to the backup`() = runBlocking {
        val primary = sttModel("primary", "k1, k2", "whisper-1")
        val backup = sttModel("backup", "b1", "whisper-2")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val key = request.getHeader("Authorization").orEmpty().removePrefix("Bearer ")
                val where = request.path.orEmpty().substringAfter('/').substringBefore('/')
                trace += "$where:$key"
                return when {
                    where == "primary" && key == "k1" -> MockResponse().setResponseCode(429).addHeader("Retry-After", "60")
                        .setBody("""{"error":{"message":"rate limited"}}""")
                    where == "primary" -> MockResponse().setResponseCode(503).setBody("""{"error":{"message":"overloaded"}}""")
                    else -> MockResponse().setBody("""{"text":"hello from backup"}""")
                }
            }
        }
        val env = voiceTestEnvironment(catalog, ProviderStoreVoiceAccountSource(store))
        catalog.setSttSelection(SttSelection.Model(primary))
        catalog.setFallback(VoiceCapability.STT, 0, backup)
        assertEquals(listOf(backup), env.stt.backupsFor(primary))
        assertTrue(env.accountResolver.pooled(env.stt.requireModel(primary)))

        val text = env.stt.transcribeChain(context, listOf(primary) + env.stt.backupsFor(primary), "en")(wav)

        assertEquals("hello from backup", text)
        val primaryKeys = trace.filter { it.startsWith("primary:") }.map { it.substringAfter(':') }
        assertEquals("\u5148 k1 \u88ab\u9650\u6d41,\u6362 k2;k2 \u8fc7\u8f7d\u4e0d\u662f\u5bc6\u94a5\u7684\u4e8b,\u4e0d\u518d\u6362\u5bc6\u94a5", listOf("k1", "k2"), primaryKeys.distinct())
        assertEquals("b1", trace.last().substringAfter(':'))
        // \u5bf9\u8bdd\u90a3\u8fb9\u770b\u5230\u7684\u662f\u540c\u4e00\u4e2a\u6c60:k1 \u5728\u51b7\u5374,\u53ea\u5269 k2 \u53ef\u7528
        val id = providerId(primary)
        assertEquals(1, KeyPoolManager.shared.activeKeyCount(id))
        assertEquals("k2", store.activeApiKey(id))
    }

    @Test fun `bad request on the primary does not fail over`() = runBlocking {
        val primary = sttModel("primary", "k1", "whisper-1")
        val backup = sttModel("backup", "b1", "whisper-2")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                trace += request.path.orEmpty()
                return MockResponse().setResponseCode(400).setBody("""{"error":{"message":"bad audio"}}""")
            }
        }
        val env = voiceTestEnvironment(catalog, ProviderStoreVoiceAccountSource(store))

        assertThrows(ModelError::class.java) {
            runBlocking { env.stt.transcribeChain(context, listOf(primary, backup), "en")(wav) }
        }
        assertTrue(trace.none { it.startsWith("/backup/") })
    }

    @Test fun `a model that never answers times out and the backup transcribes`() = runBlocking {
        val primary = sttModel("primary", "k1", "whisper-1")
        val backup = sttModel("backup", "b1", "whisper-2")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().startsWith("/primary/")) {
                    MockResponse().setBody("""{"text":"late"}""").setHeadersDelay(5, java.util.concurrent.TimeUnit.SECONDS)
                } else MockResponse().setBody("""{"text":"on time"}""")
        }
        val env = voiceTestEnvironment(catalog, ProviderStoreVoiceAccountSource(store))

        val text = env.stt.transcribeChain(context, listOf(primary, backup), "en", attemptTimeoutMs = 300)(wav)
        assertEquals("on time", text)
    }

    private class FakeTts(
        override val name: String,
        val calls: MutableList<String>,
        val fail: Throwable? = null,
        val failAfterFirstChunk: Throwable? = null,
    ) : StreamingTtsModel {
        override val capabilities = TtsCapabilities()
        override suspend fun synthesize(request: TtsRequest): TtsResponse {
            calls += "$name:${request.voice}"
            fail?.let { throw it }
            return TtsResponse(name.toByteArray(), "audio/wav")
        }
        override fun streamAudio(request: TtsRequest): Flow<TtsAudioPart> = flow {
            calls += "$name:stream:${request.voice}"
            fail?.let { throw it }
            emit(TtsAudioPart.Pcm(byteArrayOf(1), 24_000, 1))
            failAfterFirstChunk?.let { throw it }
            emit(TtsAudioPart.Pcm(byteArrayOf(2), 24_000, 1))
        }
    }

    private fun ttsChain(models: Map<String, FakeTts>): Pair<List<VoiceModelRef>, VoiceModelEnvironment> {
        val provider = voiceTestProvider()
        catalog.upsertService(VoiceService("provider:p1", "P", VoiceAccount.ExistingProvider("p1")))
        val refs = models.keys.map { id ->
            catalog.upsertModel(VoiceModel("provider:p1", id, id, tts = TtsBinding(TtsProtocol.OpenAiSpeech)))
            VoiceModelRef("provider:p1", id, VoiceCapability.TTS)
        }
        return refs to voiceTestEnvironment(catalog, FakeVoiceProviderAccountSource(provider))
    }

    private fun speaker(refs: List<VoiceModelRef>, env: VoiceModelEnvironment, models: Map<String, FakeTts>): TtsModel =
        FallbackTtsModel.of(refs, env.tts.requireModel(refs.first()), env.tts::requireModel, env.accountResolver) {
            models.getValue(it.model.id)
        }

    @Test fun `overloaded read-aloud model fails over and the backup uses its own default voice`() = runBlocking {
        val calls = mutableListOf<String>()
        val models = linkedMapOf(
            "primary" to FakeTts("primary", calls, fail = ModelError.Server(503)),
            "backup" to FakeTts("backup", calls),
        )
        val (refs, env) = ttsChain(models)

        val response = speaker(refs, env, models).synthesize(TtsRequest("hi", voice = "alloy"))

        assertEquals("backup", String(response.bytes))
        assertEquals(listOf("primary:alloy", "backup:null"), calls)
    }

    @Test fun `streaming read-aloud fails over before the first chunk but not after playback started`() = runBlocking {
        val calls = mutableListOf<String>()
        val beforeStart = linkedMapOf(
            "primary" to FakeTts("primary", calls, fail = ModelError.RateLimited(null)),
            "backup" to FakeTts("backup", calls),
        )
        val (refs, env) = ttsChain(beforeStart)
        val streaming = speaker(refs, env, beforeStart) as StreamingTtsModel
        assertEquals(2, streaming.streamAudio(TtsRequest("hi")).toList().size)
        assertEquals(listOf("primary:stream:null", "backup:stream:null"), calls)

        calls.clear()
        val cut = ModelError.Server(502)
        val midway = linkedMapOf(
            "primary" to FakeTts("primary", calls, failAfterFirstChunk = cut),
            "backup" to FakeTts("backup", calls),
        )
        val chained = speaker(refs, env, midway) as StreamingTtsModel
        val parts = mutableListOf<TtsAudioPart>()
        val thrown = assertThrows(ModelError.Server::class.java) {
            runBlocking { chained.streamAudio(TtsRequest("hi")).collect { parts += it } }
        }
        assertSame(cut, thrown)
        assertEquals(1, parts.size)
        assertEquals("\u5df2\u7ecf\u5f00\u59cb\u64ad\u4e86\u4e0d\u6362\u6a21\u578b", listOf("primary:stream:null"), calls)
    }

    @Test fun `try and test paths build only the selected model, the speaker follows the chain`() {
        val (refs, env) = ttsChain(linkedMapOf("primary" to FakeTts("primary", mutableListOf()), "backup" to FakeTts("backup", mutableListOf())))
        catalog.setTtsSelection(refs[0])
        catalog.setFallback(VoiceCapability.TTS, 0, refs[1])
        assertEquals(listOf(refs[1]), env.tts.backupsFor(refs[0]))
        assertEquals("\u4e0d\u662f\u6717\u8bfb\u9009\u4e2d\u7684\u6a21\u578b\u5c31\u6ca1\u6709\u94fe", emptyList<VoiceModelRef>(), env.tts.backupsFor(refs[1]))
        assertFalse(env.tts.createTts(context, refs[0], TtsCapabilities()) is FallbackTtsModel)
    }
}
