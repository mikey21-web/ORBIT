package com.orbit.assistant.voice

import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelHttp
import com.orbit.assistant.core.model.headerOrReject
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64

/**
 * \u7528\u670d\u52a1\u5546\u7684\u6a21\u578b\u628a\u4e00\u6bb5\u5f55\u97f3\u8f6c\u6210\u6587\u5b57,\u63a5\u53e3\u5f62\u6001\u89c1 [TranscribeMethod]\u3002
 * \u62a5\u9519\u548c\u5bf9\u8bdd\u6a21\u578b\u8d70\u540c\u4e00\u5957\u6620\u5c04([ModelHttp]),\u754c\u9762\u53ef\u4ee5\u76f4\u63a5\u590d\u7528\u73b0\u6709\u7684\u8bf4\u6cd5\u3002
 * [headers] \u662f\u6bcf\u4e2a\u8bf7\u6c42\u90fd\u5e26\u7684\u5934(\u5ba2\u6237\u7aef\u6807\u8bc6\u7b49,\u89c1 ClientHeaders),Key \u7684\u5934\u7531\u8fd9\u91cc\u6309\u63a5\u53e3\u7c7b\u578b\u52a0\u3002
 */
class Transcriber(
    private val http: OkHttpClient,
    private val headers: Map<String, String> = emptyMap(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * \u8f6c\u4e00\u6bb5\u97f3\u9891;\u5931\u8d25\u629b [ModelError](\u548c\u5bf9\u8bdd\u6a21\u578b\u540c\u4e00\u5957)\u3002\u8fd4\u56de\u7684\u6587\u5b57\u53ef\u80fd\u662f\u7a7a\u4e32(\u6ca1\u542c\u5230\u8bdd)\u3002
     * [mime]/[filename] \u7ed9\u670d\u52a1\u5546\u770b\u6587\u4ef6\u7c7b\u578b;\u9ed8\u8ba4\u6309\u5f55\u97f3\u7684 WAV,\u6587\u4ef6\u8f6c\u5199\u4f20\u539f\u6587\u4ef6\u7684\u7c7b\u578b\u3002
     */
    suspend fun transcribe(
        p: Provider, key: String?, model: String, method: TranscribeMethod, wav: ByteArray, language: String?,
        mime: String = "audio/wav", filename: String = "audio.wav",
    ): String {
        val base = p.baseUrl.trim().trimEnd('/')
        val gemini = p.kind == ProviderConfig.Kind.Gemini
        val format = formatOf(mime)
        val request = when (method) {
            TranscribeMethod.AudioTranscriptions -> {
                val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("file", filename, wav.toRequestBody(mime.toMediaType()))
                    .addFormDataPart("model", model)
                    .apply { if (!language.isNullOrBlank()) addFormDataPart("language", language) }
                    .build()
                builder("$base/audio/transcriptions", key, gemini).post(body).build()
            }
            TranscribeMethod.ChatInputAudio, TranscribeMethod.ChatInputAudioUri, TranscribeMethod.ChatInputAudioOnly -> {
                val data = if (method == TranscribeMethod.ChatInputAudio) base64(wav) else "data:$mime;base64,${base64(wav)}"
                val payload = buildJsonObject {
                    put("model", model)
                    put("stream", false)
                    put("messages", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "input_audio")
                                    putJsonObject("input_audio") { put("data", data); put("format", format) }
                                })
                                // \u4e13\u505a\u8f6c\u5199\u7684\u6a21\u578b\u4e0d\u6536\u6587\u5b57\u5757;\u901a\u7528\u6a21\u578b\u6ca1\u6709\u8fd9\u53e5\u6307\u4ee4\u4f1a\u5f53\u6210\u804a\u5929\u56de\u8bdd
                                if (method != TranscribeMethod.ChatInputAudioOnly) {
                                    add(buildJsonObject { put("type", "text"); put("text", INSTRUCTION) })
                                }
                            })
                        })
                    })
                }
                builder("$base/chat/completions", key, gemini).post(payload.toString().toRequestBody(JSON)).build()
            }
            TranscribeMethod.GeminiInline -> {
                val payload = buildJsonObject {
                    put("contents", buildJsonArray {
                        add(buildJsonObject {
                            put("parts", buildJsonArray {
                                add(buildJsonObject {
                                    putJsonObject("inline_data") { put("mime_type", mime); put("data", base64(wav)) }
                                })
                                add(buildJsonObject { put("text", INSTRUCTION) })
                            })
                        })
                    })
                }
                // \u548c\u5bf9\u8bdd\u9002\u914d\u5668\u4e00\u6837:\u5e93\u5b58\u7684\u5730\u5740\u4e0d\u5e26 /v1beta,\u8fd9\u91cc\u8865\u4e0a
                builder("$base/v1beta/models/$model:generateContent", key, gemini).post(payload.toString().toRequestBody(JSON)).build()
            }
        }
        val reply = ModelHttp.send(http, request)
        if (!reply.ok) {
            throw if (gemini) ModelHttp.geminiError(reply.status, reply.retryAfter, reply.body, model)
            else ModelHttp.openAiError(reply.status, reply.retryAfter, reply.body, model)
        }
        return parse(method, reply.body)
    }

    private fun builder(url: String, key: String?, gemini: Boolean): Request.Builder = Request.Builder().url(url).apply {
        headers.forEach { (k, v) -> headerOrReject(k, v) }
        if (!key.isNullOrEmpty()) {
            if (gemini) headerOrReject("x-goog-api-key", key) else headerOrReject("Authorization", "Bearer $key")
        }
    }

    private fun parse(method: TranscribeMethod, body: String): String {
        val root = try { json.parseToJsonElement(body) as? JsonObject } catch (e: Exception) { null }
            ?: throw ModelError.BadResponse("not json: ${body.take(120)}")
        val text = when (method) {
            TranscribeMethod.AudioTranscriptions -> root.str("text")
            TranscribeMethod.ChatInputAudio, TranscribeMethod.ChatInputAudioUri, TranscribeMethod.ChatInputAudioOnly -> {
                val msg = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
                when (val c = msg?.get("content")) {
                    is JsonPrimitive -> c.contentOrNull
                    // \u5185\u5bb9\u662f\u5206\u5757\u6570\u7ec4\u7684:\u628a\u6587\u5b57\u5757\u62fc\u8d77\u6765
                    is JsonArray -> c.mapNotNull { (it as? JsonObject)?.str("text") }.joinToString("")
                    else -> null
                }
            }
            TranscribeMethod.GeminiInline -> {
                val cand = (root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
                val parts = (cand?.get("content") as? JsonObject)?.get("parts") as? JsonArray
                // \u6ca1\u6709\u4efb\u4f55\u6587\u5b57\u5757(\u6bd4\u5982\u9759\u97f3\u65f6\u53ea\u56de\u7ed3\u675f\u539f\u56e0)\u6309\u7a7a\u4e32;\u8fde\u5019\u9009\u90fd\u6ca1\u6709\u624d\u7b97\u683c\u5f0f\u4e0d\u5bf9
                if (cand == null) null else parts.orEmpty().mapNotNull { (it as? JsonObject)?.str("text") }.joinToString("")
            }
        }
        return (text ?: throw ModelError.BadResponse("no text field: ${body.take(120)}")).trim()
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun base64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)

    /** OpenAI \u7684 input_audio \u53ea\u8ba4\u51e0\u79cd\u683c\u5f0f\u540d;\u8ba4\u4e0d\u51fa\u6309 wav\u3002 */
    private fun formatOf(mime: String): String = when (mime.substringAfter('/', "").substringBefore(';').lowercase()) {
        "mpeg", "mp3" -> "mp3"
        "mp4", "m4a", "x-m4a" -> "m4a"
        "webm" -> "webm"
        "ogg", "opus" -> "ogg"
        else -> "wav"
    }

    companion object {
        private val JSON = "application/json".toMediaType()

        /** \u53d1\u7ed9\u6a21\u578b\u7684\u6307\u4ee4:\u53ea\u8981\u539f\u8bdd,\u4e0d\u8981\u89e3\u91ca(\u6a21\u578b\u9762\u5411\u82f1\u6587)\u3002 */
        private const val INSTRUCTION = "Transcribe this recording word for word. Output only the transcript text."

        /** \u8fd9\u5bb6\u80fd\u4e0d\u80fd\u505a\u8bed\u97f3\u8f6c\u6587\u5b57:\u6709 Key \u7684 OpenAI \u517c\u5bb9\u3001Responses\u3001Gemini \u53ef\u4ee5;Anthropic \u548c\u8d26\u53f7\u767b\u5f55\u7684\u4e0d\u884c\u3002 */
        fun supports(p: Provider): Boolean = when (p.kind) {
            ProviderConfig.Kind.OpenAiCompat, ProviderConfig.Kind.OpenAiResponses, ProviderConfig.Kind.Gemini -> p.signIn == null
            else -> false
        }
    }
}
