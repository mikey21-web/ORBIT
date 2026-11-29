package com.orbit.assistant.calls

import com.orbit.assistant.core.frontdesk.DeskPersona
import com.orbit.assistant.core.frontdesk.DeskPrompt
import com.orbit.assistant.core.frontdesk.DeskToolSet
import com.orbit.assistant.core.frontdesk.DeskTools
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

data class VolcRealtimeConfig(
    val systemPrompt: String = "",
    val speaker: String = DEFAULT_SPEAKER,
    val model: String = MODEL,
    /** Tools are enabled only for an owned carrier call, never a briefing or connection test. */
    val enablePhoneDtmf: Boolean = false,
    /** \u5e94\u7528\u5185\u8bed\u97f3\u901a\u8bdd:\u6a21\u578b\u5f53\u524d\u53f0,\u5e26\u524d\u53f0\u7684\u7528\u6237\u5de5\u5177(\u6d3e\u5355\u3001\u8865\u5145\u3001\u56de\u7b54\u3001\u53d6\u6d88),[systemPrompt] \u53ea\u653e\u5f00\u573a\u65f6\u7684\u4efb\u52a1\u677f\u3002 */
    val agentTools: Boolean = false,
    val protocol: CallVoiceProtocol = CallVoiceProtocol.VOLC_DUPLEX,
    /** [agentTools] \u65f6\u524d\u53f0\u8bf4\u660e\u7528\u7684\u4eba\u683c(\u79f0\u547c\u548c\u4eba\u683c\u5c42),\u548c\u804a\u5929\u91cc\u7684\u524d\u53f0\u540c\u4e00\u5957\u3002 */
    val deskPersona: DeskPersona = DeskPersona(),
) {
    init {
        require(systemPrompt.length <= MAX_PROMPT_CHARS) { "Realtime system prompt is too long" }
        require(speaker.isNotBlank() && speaker.length <= 128) { "Invalid realtime speaker" }
        require(model.isNotBlank() && model.length <= 128 && model.all { it.code in 33..126 }) { "Invalid realtime model" }
        // \u80fd\u52a0 system \u6587\u5b57\u9879\u7684\u90a3\u5957\u5b9e\u65f6\u534f\u8bae\u4e0d\u6ce8\u518c\u524d\u53f0\u5de5\u5177:\u76f4\u63a5\u62a5\u9519,\u514d\u5f97\u6bcf\u53e5\u8bf7\u6c42\u90fd\u88ab\u6084\u6084\u4e22\u6389
        require(!(agentTools && protocol == CallVoiceProtocol.OPENAI_REALTIME)) {
            "agentTools requires the VOLC_DUPLEX realtime protocol"
        }
    }

    companion object {
        const val MODEL = "1.2.6.1"
        const val DEFAULT_SPEAKER = "zh_female_vv_jupiter_bigtts"
        private const val MAX_PROMPT_CHARS = 16_384
    }
}

/** The realtime dialogue API uses JSON WebSocket text frames with Base64 PCM. */
internal object VolcRealtimeProtocol {
    const val ENDPOINT = "wss://openspeech.bytedance.com/api/v3/duplex/realtime/dialogue"
    const val RESOURCE = "volc.speech.dialog"
    const val LEGACY_APP_KEY = "PlgvMymc7f3tQnJ6" // Fixed protocol identifier, not a user credential.
    const val INPUT_RATE = 16_000
    const val OUTPUT_RATE = 24_000
    const val CHUNK_BYTES = 640 // 20 ms of 16 kHz mono s16le.
    const val MAX_INPUT_BYTES = 5 * CHUNK_BYTES
    const val MAX_FRAME_CHARS = 72 * 1024
    private const val MAX_OUTPUT_BYTES = OUTPUT_RATE * 2 // At most one second in one packet.

    const val SESSION_CREATED = "session.created"
    const val SESSION_UPDATED = "session.updated"
    const val FUNCTION_CALL = "response.function_call_arguments.done"
    const val DTMF_FUNCTION = "send_dtmf"
    const val MAX_DTMF_DIGITS = 32
    const val MAX_UTTERANCE_CHARS = 4_096

    const val MAX_FUNCTION_CALLS = 128
    const val MAX_FUNCTION_BATCH = 8
    const val MAX_FUNCTION_ARGUMENT_CHARS = 256
    const val MAX_TOOL_RESULT_CHARS = 2048
    const val SESSION_CLOSED = "session.closed"
    const val INPUT_AUDIO_COMMITTED = "input_audio_buffer.committed"
    const val USER_STARTED = "conversation.item.input_audio_transcription.started"
    const val USER_DELTA = "conversation.item.input_audio_transcription.delta"
    const val USER_COMPLETED = "conversation.item.input_audio_transcription.completed"
    const val USER_FAILED = "conversation.item.input_audio_transcription.failed"
    const val TEXT_DELTA = "response.output_text.delta"
    const val TEXT_DONE = "response.output_text.done"
    const val AUDIO_STARTED = "response.output_audio.started"
    const val AUDIO_DELTA = "response.output_audio.delta"
    const val AUDIO_DONE = "response.output_audio.done"
    const val CANCELED = "response.canceled"
    const val ERROR = "error"

    fun create(eventId: String, config: VolcRealtimeConfig): String = message("session.create", eventId) {
        putJsonObject("session") {
            put("model", config.model)
            // \u524d\u53f0\u8bf4\u660e\u5728\u524d,\u5f00\u573a\u65f6\u7684\u4efb\u52a1\u677f(\u82e5\u6709)\u63a5\u5728\u540e\u9762\u3002
            val instructions = if (config.agentTools) {
                listOf(DeskPrompt.user(spoken = true, persona = config.deskPersona), config.systemPrompt).filter { it.isNotBlank() }.joinToString("\n\n")
            } else {
                config.systemPrompt
            }
            if (instructions.isNotBlank()) put("instructions", instructions)
            putJsonObject("audio") {
                putJsonObject("input") {
                    putJsonObject("format") {
                        put("type", "pcm")
                        put("rate", INPUT_RATE)
                    }
                }
                putJsonObject("output") {
                    putJsonObject("format") {
                        put("type", "pcm_s16le")
                        put("rate", OUTPUT_RATE)
                    }
                    put("voice", config.speaker)
                }
            }
        }
    }

    fun audio(eventId: String, bytes: ByteArray, count: Int): String = message("input_audio_buffer.append", eventId) {
        put("audio", Base64.getEncoder().encodeToString(if (bytes.size == count) bytes else bytes.copyOf(count)))
    }

    /** tools is a complete replacement, not an incremental addition (server-side semantics), so one update carries every enabled tool. */
    fun enableTools(eventId: String, config: VolcRealtimeConfig): String = message("session.update", eventId) {
        putJsonObject("session") {
            put("tools", JsonArray(mutableListOf<kotlinx.serialization.json.JsonElement>().apply {
                if (config.enablePhoneDtmf) addAll(phoneCallTools())
                if (config.agentTools) addAll(DeskTools.specs(DeskToolSet.User))
            }))
        }
    }

    fun phoneTools() = JsonArray(listOf(buildJsonObject {
        put("type", "function")
        put("name", DTMF_FUNCTION)
        put("description", "\u5728\u7535\u8bdd\u8bed\u97f3\u83dc\u5355\u660e\u786e\u8981\u6c42\u6309\u952e\u65f6\uff0c\u53d1\u9001\u771f\u6b63\u7684\u7535\u8bddDTMF\u6309\u952e\uff1b\u8bf4\u51fa\u6570\u5b57\u4e0d\u80fd\u4ee3\u66ff\u6309\u952e\u3002\u4ec5\u6309\u672c\u6b21\u4efb\u52a1\u548c\u542c\u5230\u7684\u83dc\u5355\u9009\u62e9\uff0c\u4e0d\u731c\u6d4b\u5bc6\u7801\u6216\u9a8c\u8bc1\u7801\u3002\u7b49\u5f85\u5de5\u5177\u7ed3\u679c\uff0c\u5931\u8d25\u65f6\u4e0d\u5f97\u58f0\u79f0\u6309\u952e\u6210\u529f\u3002")
        putJsonObject("parameters") {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("digits") {
                    put("type", "string")
                    put("pattern", "^[0-9*#]{1,32}$")
                    put("minLength", 1)
                    put("maxLength", MAX_DTMF_DIGITS)
                    put("description", "\u6309\u987a\u5e8f\u53d1\u9001\u7684\u7535\u8bdd\u6309\u952e\uff0c\u53ea\u80fd\u542b0-9\u3001*\u3001#\uff0c\u6700\u591a32\u4e2a\u3002")
                }
            }
            put("required", JsonArray(listOf(JsonPrimitive("digits"))))
            put("additionalProperties", false)
        }
    }))

    /** \u8fd0\u8425\u5546\u7535\u8bdd\u91cc\u7684\u6574\u5957\u5de5\u5177:\u62e8\u53f7\u952e + \u7535\u8bdd\u524d\u53f0(\u53ea\u6709\u8bf7\u793a\u4e3b\u4eba)\u3002 */
    fun phoneCallTools() = JsonArray(phoneTools() + DeskTools.specs(DeskToolSet.Phone))

    fun toolResults(eventId: String, results: List<Pair<String, JsonObject>>): String =
        message("conversation.item.create", eventId) {
            put("items", JsonArray(results.map { (callId, result) -> buildJsonObject {
                put("call_id", callId)
                put("role", "tool")
                put("content", JsonArray(listOf(buildJsonObject {
                    put("type", "input_text")
                    put("text", result.toString())
                })))
            } }))
        }

    fun validCallId(id: String): Boolean = id.length in 1..128 && id.all { it in '!'..'~' }

    fun validDtmfArguments(arguments: JsonObject): Boolean {
        val digits = arguments.string("digits") ?: return false
        return arguments.keys == setOf("digits") && digits.length in 1..MAX_DTMF_DIGITS &&
            digits.all { it in '0'..'9' || it == '*' || it == '#' }
    }

    /** \u524d\u53f0\u7684\u7528\u6237\u5de5\u5177\u540d;\u5e94\u7528\u5185\u8bed\u97f3\u901a\u8bdd\u53ea\u8ba4\u8fd9\u51e0\u4e2a(\u52a0\u4e0a\u6309\u952e)\u3002 */
    val deskToolNames: Set<String> = DeskTools.specs(DeskToolSet.User).map { it.string("name")!! }.toSet()

    /** \u7535\u8bdd\u524d\u53f0\u7684\u5de5\u5177\u540d(\u53ea\u6709\u8bf7\u793a\u4e3b\u4eba);\u8fd0\u8425\u5546\u7535\u8bdd\u91cc\u53ea\u8ba4\u8fd9\u4e2a(\u52a0\u4e0a\u6309\u952e)\u3002 */
    val phoneDeskToolNames: Set<String> = DeskTools.specs(DeskToolSet.Phone).map { it.string("name")!! }.toSet()

    /** \u524d\u53f0\u5de5\u5177\u7684\u53c2\u6570:\u53ea\u80fd\u6709\u8bf4\u660e\u91cc\u5217\u51fa\u7684\u5b57\u6bb5,\u503c\u90fd\u662f\u5b57\u7b26\u4e32,\u5fc5\u586b\u7684\u90fd\u5728\u4e14\u4e0d\u4e3a\u7a7a\u3002\u5b57\u6570\u4e0a\u9650\u5728\u6267\u884c\u65f6\u7ba1(\u539f\u8bdd\u4e0d\u622a,\u5176\u4f59\u622a\u65ad)\u3002 */
    fun validDeskArguments(name: String, arguments: JsonObject): Boolean {
        val parameters = (DeskTools.specs(DeskToolSet.User) + DeskTools.specs(DeskToolSet.Phone)).firstOrNull { it.string("name") == name }
            ?.get("parameters") as? JsonObject ?: return false
        val properties = (parameters["properties"] as? JsonObject)?.keys ?: return false
        val required = (parameters["required"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
        return properties.containsAll(arguments.keys) && arguments.values.all { it is JsonPrimitive && it.isString } &&
            required.all { !arguments.string(it).isNullOrBlank() }
    }

    /**
     * Argument envelopes are tool-sized: a DTMF batch is tiny; tools carrying the user's words get a full utterance
     * plus the other fields (title, note), all possibly sent as `\uXXXX` escapes. The words alone are checked
     * against [MAX_UTTERANCE_CHARS] after parsing, so a near-limit utterance is never lost to the envelope.
     */
    fun maxArgumentCharsFor(name: String?): Int = when (name) {
        DeskTools.DISPATCH, DeskTools.ADD, DeskTools.ANSWER, DeskTools.CANCEL, DeskTools.ASK_OWNER -> MAX_WORDS_ARGUMENT_CHARS
        else -> MAX_FUNCTION_ARGUMENT_CHARS
    }

    /** One escaped character takes at most six (`\uXXXX`); the rest covers keys, quotes and separators. */
    private const val MAX_WORDS_ARGUMENT_CHARS = (MAX_UTTERANCE_CHARS + 2 * MAX_FUNCTION_ARGUMENT_CHARS) * 6 + MAX_FUNCTION_ARGUMENT_CHARS

    fun greeting(eventId: String, text: String): String = message("speech_text_buffer.commit", eventId) {
        put("text", text)
    }

    fun mute(eventId: String, muted: Boolean): String =
        message(if (muted) "input_audio_mute.commit" else "input_audio_unmute.commit", eventId)

    fun close(eventId: String): String = message("session.close", eventId)

    private fun message(
        type: String,
        eventId: String,
        payload: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {},
    ): String = buildJsonObject {
        put("type", type)
        put("event_id", eventId)
        payload()
    }.toString()

    fun parse(text: String): JsonObject? {
        if (text.length > MAX_FRAME_CHARS) return null
        return try {
            (Json.parseToJsonElement(text) as? JsonObject)?.takeIf { !it.string("type").isNullOrBlank() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun pcm(frame: JsonObject): ByteArray? {
        val base64 = frame.string("delta") ?: return null
        if (base64.length > (MAX_OUTPUT_BYTES + 2) / 3 * 4) return null
        return try {
            Base64.getDecoder().decode(base64).takeIf { it.size <= MAX_OUTPUT_BYTES && it.size % 2 == 0 }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun errorCode(frame: JsonObject): Long? {
        val error = frame["error"] as? JsonObject
        return (error?.get("code") as? JsonPrimitive)?.content?.toLongOrNull()
            ?: (error?.get("status_code") as? JsonPrimitive)?.content?.toLongOrNull()
            ?: (frame["code"] as? JsonPrimitive)?.content?.toLongOrNull()
    }
}
