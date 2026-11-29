package com.orbit.assistant.voice

import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * \u963f\u91cc\u4e91\u767e\u70bc\u5b9e\u65f6\u8bed\u97f3\u8bc6\u522b\u7684 WebSocket \u534f\u8bae(fun-asr-realtime\u3001paraformer-realtime-v2 \u7b49\u7528\u540c\u4e00\u5957 run-task \u6307\u4ee4):
 * \u8fde\u4e0a\u540e\u53d1 `run-task`,\u7b49 `task-started` \u518d\u9001 16 kHz \u5355\u58f0\u9053 PCM16 \u4e8c\u8fdb\u5236\u5e27;
 * `result-generated` \u91cc\u7684 `sentence` \u6309 `sentence_id` \u662f\u540c\u4e00\u53e5\u7684\u6574\u4efd\u66ff\u6362,`sentence_end` \u4e3a\u771f\u65f6\u8fd9\u53e5\u5b9a\u4e0b;
 * \u9001\u5b8c\u97f3\u9891\u53d1 `finish-task`,\u7b49 `task-finished` \u624d\u7b97\u7ed3\u675f(\u4e0d\u7b49\u5c31\u4f1a\u4e22\u6389\u6700\u540e\u4e00\u53e5);`task-failed` \u662f\u51fa\u9519,\u8fde\u63a5\u968f\u4e4b\u5173\u95ed\u3002
 */
internal class BailianProtocol(private val model: String, private val language: AsrLanguage = AsrLanguage.Auto) : LiveAsrProtocol {
    private val taskId = UUID.randomUUID().toString().replace("-", "")
    private val sentences = sortedMapOf<Int, String>()
    private val ended = mutableSetOf<Int>()

    // \u5b98\u65b9\u793a\u4f8b 100 ms \u4e00\u5305\u3001100 ms \u4e00\u53d1;\u8fde\u4e0a\u524d\u6512\u4e0b\u7684\u97f3\u9891\u6309\u4e24\u500d\u901f\u8ffd\u4e0a
    override val packetGapMs = 50L

    override fun opening() = listOf(buildJsonObject {
        putJsonObject("header") {
            put("action", "run-task"); put("task_id", taskId); put("streaming", "duplex")
        }
        putJsonObject("payload") {
            put("task_group", "audio"); put("task", "asr"); put("function", "recognition"); put("model", model)
            putJsonObject("parameters") {
                put("format", "pcm"); put("sample_rate", 16000)
                // \u6307\u5b9a\u8bed\u8a00\u65f6\u53ea\u7ed9\u4e00\u4e2a(fun-asr-realtime \u53ea\u8ba4\u7b2c\u4e00\u4e2a)
                if (language != AsrLanguage.Auto) put("language_hints", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(language.code)) })
                // \u901a\u4e49\u542c\u5199\u6d88\u606f\u7248\u9ed8\u8ba4\u4e0d\u7ed9\u4e2d\u95f4\u7ed3\u679c,\u6253\u5f00\u624d\u80fd\u8fb9\u8bf4\u8fb9\u51fa\u5b57
                if (model.startsWith("qwen-audio")) put("intermediate_result_enabled", true)
                // \u6309\u4f4f\u8bf4\u8bdd\u4e0d\u5c01\u9876,\u4e2d\u95f4\u505c\u4e0b\u60f3\u4e00\u60f3\u65f6\u9759\u97f3\u8f83\u4e45:\u5f00\u5fc3\u8df3,\u670d\u52a1\u7aef\u4e0d\u56e0\u957f\u65f6\u95f4\u9759\u97f3\u65ad\u5f00(\u5fc3\u8df3\u7ed3\u679c\u5728 read \u91cc\u8df3\u8fc7)
                else put("heartbeat", true)
            }
            putJsonObject("input") {}
        }
    }.toString())

    override fun closing() = listOf(buildJsonObject {
        putJsonObject("header") {
            put("action", "finish-task"); put("task_id", taskId); put("streaming", "duplex")
        }
        putJsonObject("payload") { putJsonObject("input") {} }
    }.toString())

    override fun read(message: String): LiveAsrUpdate {
        val root = Json.parseToJsonElement(message).jsonObject
        val header = root["header"] as? JsonObject ?: return LiveAsrUpdate.None
        return when (header["event"]?.jsonPrimitive?.contentOrNull) {
            "task-started" -> LiveAsrUpdate.Started
            "task-finished" -> LiveAsrUpdate.Ended(joinAsr(sentences.values.toList()))
            "task-failed" -> {
                val code = header["error_code"]?.jsonPrimitive?.contentOrNull ?: "unknown"
                // \u53ea\u7559\u9519\u8bef\u7801:\u670d\u52a1\u7aef\u539f\u8bdd\u53ef\u80fd\u5e26\u7740\u8bf4\u7684\u8bdd
                throw LiveAsrError(code, auth = AUTH_CODES.any { code.contains(it, ignoreCase = true) })
            }
            "result-generated" -> sentence(root)
            else -> LiveAsrUpdate.None
        }
    }

    private fun sentence(root: JsonObject): LiveAsrUpdate {
        val s = root["payload"]?.jsonObject?.get("output")?.jsonObject?.get("sentence") as? JsonObject ?: return LiveAsrUpdate.None
        if (s["heartbeat"]?.jsonPrimitive?.booleanOrNull == true) return LiveAsrUpdate.None
        val text = s["text"]?.jsonPrimitive?.contentOrNull?.trim() ?: return LiveAsrUpdate.None
        // \u6ca1\u7ed9\u7f16\u53f7\u7684\u63a5\u5728\u6700\u540e\u4e00\u53e5\u4e0a
        val id = s["sentence_id"]?.jsonPrimitive?.intOrNull ?: (sentences.keys.lastOrNull() ?: 1)
        if (id in ended && s["sentence_end"]?.jsonPrimitive?.booleanOrNull != true) return LiveAsrUpdate.None
        sentences[id] = text
        if (s["sentence_end"]?.jsonPrimitive?.booleanOrNull == true) ended += id
        val open = sentences.keys.filter { it !in ended }
        return LiveAsrUpdate.Text(
            joinAsr(sentences.filterKeys { it in ended }.values.toList()),
            joinAsr(open.map { sentences.getValue(it) }),
        )
    }

    companion object {
        const val DEFAULT_MODEL = "fun-asr-realtime"

        /** \u8bbe\u7f6e\u9875\u91cc\u5217\u51fa\u7684\u51e0\u4e2a;\u4e5f\u53ef\u4ee5\u624b\u586b\u522b\u7684\u540c\u534f\u8bae\u6a21\u578b\u3002 */
        val MODELS = listOf("fun-asr-realtime", "paraformer-realtime-v2", "qwen-audio-3.1-asr-flash-message")

        private val AUTH_CODES = listOf("ApiKey", "Access", "Arrearage", "Unauthorized", "Forbidden", "Permission")

        /**
         * \u4e1a\u52a1\u7a7a\u95f4 ID \u89c4\u8303\u6210\u4e3b\u673a\u540d\u91cc\u7684\u90a3\u4e00\u6bb5:\u53bb\u6389\u4e24\u5934\u7a7a\u767d\u3001\u8f6c\u5c0f\u5199,\u6ca1\u5e26 `llm-` \u524d\u7f00\u65f6\u8865\u4e0a(\u63a7\u5236\u53f0\u91cc\u7684\u7a7a\u95f4 ID \u4ee5\u5b83\u5f00\u5934,
         * \u53ea\u6284\u4e86\u540e\u534a\u6bb5\u4e5f\u80fd\u7528);\u7a7a\u4e32\u8868\u793a\u4e0d\u7528\u4e1a\u52a1\u7a7a\u95f4\u3002\u53ea\u80fd\u662f\u5b57\u6bcd\u3001\u6570\u5b57\u548c\u8fde\u5b57\u7b26,\u5426\u5219\u8fd4\u56de null\u3002
         */
        fun workspace(input: String): String? {
            val raw = input.trim().lowercase()
            if (raw.isEmpty()) return ""
            if (!raw.matches(Regex("[a-z0-9-]{1,63}")) || raw.startsWith("-") || raw.endsWith("-")) return null
            val id = if (raw.startsWith("llm-")) raw else "llm-$raw"
            return id.takeIf { it.length <= 63 && it != "llm-" }
        }

        /** \u6a21\u578b\u540d\u62fc\u8fdb JSON,\u53ea\u6536\u5e38\u89c1\u5b57\u7b26\u3002 */
        fun validModel(model: String): Boolean = model.trim().matches(Regex("[A-Za-z0-9._-]{1,80}"))
    }
}

/**
 * \u767e\u70bc\u7684\u5730\u57df:\u5317\u4eac\u3001\u65b0\u52a0\u5761\u7684 API Key \u4e0d\u901a\u7528,\u8981\u548c\u63a5\u5165\u70b9\u540c\u4e00\u5730\u57df\u3002\u5b58\u7684\u662f\u540d\u5b57,\u53ea\u80fd\u5f80\u540e\u52a0\u3002
 * [endpoint] \u662f\u901a\u7528\u63a5\u5165\u70b9(\u6ca1\u586b\u4e1a\u52a1\u7a7a\u95f4 ID \u65f6\u7528);[maas] \u662f\u4e1a\u52a1\u7a7a\u95f4\u4e13\u5c5e\u63a5\u5165\u70b9\u91cc\u7684\u5730\u57df\u6bb5\u3002
 */
enum class BailianRegion(val endpoint: String, val maas: String) {
    Beijing("wss://dashscope.aliyuncs.com/api-ws/v1/inference", "cn-beijing"),
    Singapore("wss://dashscope-intl.aliyuncs.com/api-ws/v1/inference", "ap-southeast-1");

    /**
     * \u8fd9\u6b21\u8fde\u54ea\u91cc:\u586b\u4e86\u4e1a\u52a1\u7a7a\u95f4 ID \u7528\u5b83\u7684\u4e13\u5c5e\u63a5\u5165\u70b9 `wss://<\u7a7a\u95f4>.<\u5730\u57df>.maas.aliyuncs.com/api-ws/v1/inference`(\u6587\u6863\u63a8\u8350),
     * \u6ca1\u586b\u7528\u901a\u7528\u63a5\u5165\u70b9(\u4ecd\u53ef\u7528)\u3002[workspace] \u5148\u7ecf [BailianProtocol.workspace] \u89c4\u8303\u3002
     */
    fun endpoint(workspace: String): String =
        if (workspace.isEmpty()) endpoint else "wss://$workspace.$maas.maas.aliyuncs.com/api-ws/v1/inference"
}
