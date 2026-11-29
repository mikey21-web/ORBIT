package com.orbit.assistant.voice

import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * \u81ea\u5efa Fun-ASR \u5b9e\u65f6\u670d\u52a1(Fun-ASR \u4ed3\u5e93\u91cc\u7684 `serve_realtime_ws.py`)\u7684\u534f\u8bae:
 * \u6587\u5b57 `START` \u5f00\u59cb\u4e00\u6b21\u8bc6\u522b(\u56de `{"event":"started"}`),\u4e4b\u540e\u9001 16 kHz \u5355\u58f0\u9053 PCM16 \u4e8c\u8fdb\u5236\u5e27;
 * \u670d\u52a1\u7aef\u7ea6\u6bcf\u534a\u79d2\u56de\u4e00\u4efd\u5230\u6b64\u523b\u7684\u5168\u6587 `{"sentences":[{"text",...}],"partial":"...","is_final":false}`,
 * \u6bcf\u4efd\u90fd\u662f\u6574\u4efd\u66ff\u6362(`sentences` \u662f\u5b9a\u4e0b\u6765\u7684\u53e5\u5b50,`partial` \u662f\u8fd8\u5728\u53d8\u7684\u90a3\u53e5);
 * \u6587\u5b57 `STOP` \u6536\u5c3e:\u5148\u56de `is_final` \u4e3a true \u7684\u7ec8\u7ed3\u679c,\u518d\u56de `{"event":"stopped"}`\u3002
 * \u6307\u5b9a\u8bc6\u522b\u8bed\u8a00\u65f6\u5148\u53d1 `LANGUAGE:<\u4e2d\u6587\u8bed\u8a00\u540d>`(\u670d\u52a1\u7aef\u56de `language_set`),\u518d\u53d1 `START`,\u786e\u8ba4\u8bed\u8a00\u7684\u56de\u5e94\u6392\u5728\u300c\u5f00\u59cb\u300d\u524d\u9762\u3002
 * \u4e00\u6bb5\u8bdd\u8bf4\u5f97\u957f(\u4e2d\u95f4\u6ca1\u6709\u505c\u987f\u3001VAD \u8fd8\u6ca1\u5207\u53e5)\u65f6,\u670d\u52a1\u7aef\u53ea\u62ff\u6700\u8fd1 15 \u79d2(`--partial-window-sec`)\u53bb\u89e3 `partial`,
 * \u524d\u9762\u7684\u5b57\u5c31\u4ece `partial` \u91cc\u6389\u51fa\u53bb\u4e86,\u8981\u7b49\u8fd9\u6bb5\u8bf4\u5b8c\u624d\u6574\u6bb5\u653e\u8fdb `sentences`\u3002\u6240\u4ee5\u7a97\u53e3\u5f80\u540e\u632a\u65f6
 * (`partial_start_ms` \u53d8\u5927\u3001`sentences` \u6ca1\u53d8),\u8fd9\u91cc\u628a\u4e00\u4efd\u4efd `partial` \u63a5\u6210\u5230\u6b64\u523b\u7684\u5168\u6587([PartialStitch]):
 * \u7559\u4f4f\u7684\u5b57\u5f53\u4f5c\u5b9a\u4e0b\u7684\u63a5\u5728\u53e5\u5b50\u540e\u9762;\u7b49\u670d\u52a1\u7aef\u628a\u8fd9\u6bb5\u653e\u8fdb `sentences`(\u6216\u7ed9\u7ec8\u7ed3\u679c)\u5c31\u4e22\u6389\u5b83\u3002\u7ec8\u7ed3\u679c\u53ea\u7528\u670d\u52a1\u7aef\u7684\u3002
 * \u6bcf\u6b21\u6309\u4f4f\u8bf4\u8bdd\u7528\u4e00\u4e2a\u65b0\u8fde\u63a5,\u4e0d\u590d\u7528\u3002
 *
 * \u8fd9\u5957\u6d88\u606f\u4e0d\u9650\u4e8e Fun-ASR \u7684\u6a21\u578b:\u522b\u7684\u6a21\u578b(\u5982 Qwen3-ASR)\u524d\u9762\u653e\u4e00\u5c42\u8bf4\u8fd9\u5957\u6d88\u606f\u7684\u670d\u52a1,\u586b\u8fdb\u540c\u4e00\u680f\u5c31\u80fd\u7528,\u8fd9\u91cc\u4e0d\u533a\u5206\u3002
 */
internal class FunAsrProtocol(private val language: AsrLanguage = AsrLanguage.Auto) : LiveAsrProtocol {
    private var final: String? = null
    private var lockedCount = 0
    /** \u5f53\u524d\u8fd9\u6bb5(\u8fd8\u6ca1\u653e\u8fdb `sentences` \u7684)\u5230\u6b64\u523b\u7684\u5b57\u3002 */
    private val stitch = PartialStitch()

    override fun opening() = listOfNotNull(language.takeIf { it != AsrLanguage.Auto }?.let { "LANGUAGE:${it.funAsrName}" }, "START")
    override fun closing() = listOf("STOP")

    override fun read(message: String): LiveAsrUpdate {
        val root = Json.parseToJsonElement(message).jsonObject
        when (root["event"]?.jsonPrimitive?.contentOrNull) {
            "started" -> return LiveAsrUpdate.Started
            // \u6ca1\u9001\u8fc7\u97f3\u9891\u65f6\u670d\u52a1\u7aef\u4e0d\u7ed9\u7ec8\u7ed3\u679c\u3001\u76f4\u63a5\u56de stopped:\u5f53\u6ca1\u542c\u6e05
            "stopped" -> return LiveAsrUpdate.Ended(final ?: "")
            null -> Unit
            else -> return LiveAsrUpdate.None // hotwords_set\u3001language_set \u7b49\u786e\u8ba4
        }
        val sentences = (root["sentences"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull?.trim() }
        val stable = joinAsr(sentences)
        if (root["is_final"]?.jsonPrimitive?.booleanOrNull == true) {
            final = stable
            return LiveAsrUpdate.Text(stable, "")
        }
        val partial = root["partial"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (sentences.size != lockedCount) {
            // \u8fd9\u6bb5\u5df2\u7ecf\u6574\u6bb5\u653e\u8fdb sentences:\u7559\u4f4f\u7684\u5b57\u7531\u5b83\u5e26\u7740;\u4e0b\u4e00\u4efd partial \u662f\u65b0\u7684\u4e00\u6bb5,\u4e0d\u548c\u8fd9\u6bb5\u5bf9\u9f50
            lockedCount = sentences.size
            stitch.reset()
        }
        stitch.feed(
            partial,
            root["partial_start_ms"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            root["duration_ms"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
        )
        return LiveAsrUpdate.Text(joinAsr(listOf(stable, stitch.carried)), if (partial.isEmpty()) "" else stitch.tail)
    }

    companion object {
        /** \u81ea\u5efa\u670d\u52a1\u600e\u4e48\u90e8\u7f72(Fun-ASR-Nano \u7684\u5b9e\u65f6\u670d\u52a1\u3001Qwen3-ASR + vLLM)\u5199\u5728\u8fd9\u4efd\u6587\u6863\u91cc;\u8bbe\u7f6e\u9875\u7684\u300c\u90e8\u7f72\u8bf4\u660e\u300d\u6253\u5f00\u5b83\u3002 */
        const val DEPLOY_GUIDE = "https://github.com/mikey21-web/ORBIT/blob/main/docs/dev/live-asr.md"

        /** \u670d\u52a1\u7aef\u9ed8\u8ba4\u7aef\u53e3\u3002 */
        const val DEFAULT_PORT = 10095

        /** \u5361\u7247\u3001\u8bca\u65ad\u91cc\u53ea\u5199\u4e3b\u673a\u548c\u7aef\u53e3,\u4e0d\u5199\u8def\u5f84\u548c\u53c2\u6570\u3002 */
        fun hostOf(url: String): String = runCatching { URI(url).let { u -> u.host + if (u.port > 0) ":${u.port}" else "" } }.getOrDefault(url)

        /**
         * \u7528\u6237\u586b\u7684\u670d\u52a1\u5730\u5740\u89c4\u8303\u6210 ws(s) \u5730\u5740:\u6ca1\u5199\u534f\u8bae\u5f53 ws,http(s) \u6362\u6210 ws(s),\u6ca1\u5199\u7aef\u53e3\u8865 [DEFAULT_PORT];
         * \u4e0d\u662f\u5408\u6cd5\u5730\u5740(\u6ca1\u6709\u4e3b\u673a\u3001\u534f\u8bae\u4e0d\u5bf9\u3001\u5e26\u8d26\u53f7\u5bc6\u7801)\u8fd4\u56de null\u3002
         */
        fun normalize(input: String): String? {
            val raw = input.trim()
            if (raw.isEmpty() || raw.any(Char::isWhitespace)) return null
            val withScheme = if ("://" in raw) raw else "ws://$raw"
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val scheme = when (uri.scheme?.lowercase()) {
                "ws", "http" -> "ws"
                "wss", "https" -> "wss"
                else -> return null
            }
            val host = uri.host ?: return null
            if (uri.userInfo != null) return null
            val port = if (uri.port > 0) uri.port else if (scheme == "ws" && "://" !in raw) DEFAULT_PORT else -1
            val hostPart = if (':' in host && !host.startsWith("[")) "[$host]" else host
            val path = uri.rawPath.orEmpty().trimEnd('/')
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            return "$scheme://$hostPart${if (port > 0) ":$port" else ""}$path$query"
        }
    }
}
