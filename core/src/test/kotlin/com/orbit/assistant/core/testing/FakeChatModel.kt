package com.orbit.assistant.core.testing

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Usage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** \u5047\u6a21\u578b\u6536\u5230\u7684\u4e00\u6b21\u8bf7\u6c42(\u6d88\u606f\u5217\u8868\u662f\u5f53\u65f6\u7684\u526f\u672c)\u3002 */
data class FakeRequest(val system: String, val messages: List<Message>, val tools: List<ToolSpec>) {
    val toolNames: List<String> get() = tools.map { it.name }
}

/**
 * \u6309\u5267\u672c\u56de\u590d\u7684\u6a21\u578b:\u6bcf\u6b21\u8bf7\u6c42\u53d6\u5267\u672c\u91cc\u7684\u4e0b\u4e00\u9879,\u8fd4\u56de\u56de\u590d\u6216\u629b\u51fa [ModelError];\u6536\u5230\u7684\u6bcf\u6b21\u8bf7\u6c42\u90fd\u8bb0\u5728 [requests]\u3002
 * \u5267\u672c\u7528\u5b8c\u8fd8\u88ab\u8c03\u7528\u5c31\u62a5\u65ad\u8a00\u9519\u8bef(\u8bf4\u660e\u5faa\u73af\u6bd4\u5267\u672c\u591a\u95ee\u4e86\u4e00\u6b21)\u3002\u7528 [fakeModel] \u5199\u5267\u672c\u3002
 */
class FakeChatModel(
    override val name: String,
    override val capabilities: Capabilities,
    script: List<(FakeRequest) -> ModelReply>,
) : ChatModel {
    private val queue = ArrayDeque(script)
    val requests = mutableListOf<FakeRequest>()
    /** \u5267\u672c\u91cc\u8fd8\u6ca1\u7528\u5230\u7684\u9879\u6570;\u573a\u666f\u7ed3\u675f\u65f6\u5e94\u4e3a 0\u3002 */
    val remaining: Int get() = queue.size

    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
        val req = FakeRequest(system, messages.toList(), tools.toList())
        requests += req
        val next = queue.removeFirstOrNull() ?: throw AssertionError("$name \u7684\u5267\u672c\u7528\u5b8c\u4e86:\u7b2c ${requests.size} \u6b21\u8bf7\u6c42\u6ca1\u6709\u51c6\u5907\u56de\u590d")
        return next(req)
    }
}

fun fakeModel(
    name: String = "fake",
    contextTokens: Int = 128_000,
    vision: Boolean = false,
    toolCalls: Boolean = true,
    script: FakeScript.() -> Unit,
): FakeChatModel = FakeChatModel(
    name, Capabilities(toolCalls = toolCalls, vision = vision, contextTokens = contextTokens, reasoning = false),
    FakeScript(name).apply(script).items.toList(),
)

/** \u5267\u672c:\u4e00\u9879\u5bf9\u5e94\u4e00\u6b21\u8bf7\u6c42\u3002 */
class FakeScript internal constructor(private val prefix: String) {
    internal val items = mutableListOf<(FakeRequest) -> ModelReply>()
    private var seq = 0
    private fun nextId() = "${prefix}_${++seq}"

    /** \u4e00\u6b21\u56de\u590d;\u4e0d\u5199 [stop] \u65f6\u6709\u5de5\u5177\u8c03\u7528\u4e3a ToolUse,\u5426\u5219 EndTurn\u3002 */
    fun reply(stop: StopReason? = null, build: ReplyBuilder.() -> Unit) {
        items += { ReplyBuilder(::nextId).apply(build).build(stop) }
    }

    /** \u6309\u6536\u5230\u7684\u8bf7\u6c42\u73b0\u7b97\u56de\u590d(\u4f8b\u5982\u8981\u7528\u4e0a\u4e00\u6b21\u7ed3\u679c\u91cc\u7684 snapshotId)\u3002 */
    fun replyTo(stop: StopReason? = null, build: ReplyBuilder.(FakeRequest) -> Unit) {
        items += { req -> ReplyBuilder(::nextId).apply { build(req) }.build(stop) }
    }

    fun call(name: String, vararg args: Pair<String, Any?>) = reply { call(name, *args) }
    fun text(vararg chunks: String) = reply { text(*chunks) }
    /** \u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d:\u4ea4\u7ed9\u7528\u6237\u7684\u6700\u7ec8\u56de\u7b54\u3002 */
    fun answer(text: String) = text(text)
    fun reportFailure(message: String) = call("end_not_done", "message" to message)

    /** \u8f93\u51fa\u5230\u4e0a\u9650\u88ab\u622a\u65ad:\u53ea\u6709\u534a\u622a\u6587\u5b57,\u505c\u6b62\u539f\u56e0 MaxTokens\u3002 */
    fun truncated(partial: String) = reply(StopReason.MaxTokens) { text(partial) }

    /** \u53c2\u6570\u4e0d\u662f\u5408\u6cd5 JSON \u7684\u5de5\u5177\u8c03\u7528\u3002 */
    fun malformedCall(name: String, rawArgs: String = "{\"ref\":") = reply { callJson(name, rawArgs) }

    fun error(e: ModelError) { items += { throw e } }
    fun serverError(status: Int = 503) = error(ModelError.Server(status))
    fun rateLimited(retryAfterMs: Long? = 0) = error(ModelError.RateLimited(retryAfterMs))
    fun networkError() = error(ModelError.Network())
    fun contextOverflow() = error(ModelError.ContextTooLong())

    /** \u8f85\u52a9\u89d2\u8272:\u6838\u67e5\u7ed3\u8bba;[met] \u662f\u9010\u6761\u6807\u51c6\u4e0e\u5c4f\u4e0a\u7684\u5f15\u6587\u3002 */
    fun verdict(verdict: String, reason: String, vararg met: Pair<String, String?>) = text(buildJsonObject {
        put("checks", buildJsonArray {
            met.forEach { (c, q) -> add(buildJsonObject { put("criterion", c); put("status", if (verdict == "fail") "unmet" else "met"); put("quote", q) }) }
        })
        put("verdict", verdict); put("reason", reason)
    }.toString())

    fun repeat(times: Int, block: FakeScript.() -> Unit) { kotlin.repeat(times) { block() } }
}

class ReplyBuilder internal constructor(private val nextId: () -> String) {
    private val parts = mutableListOf<Part>()
    private var usage: Usage? = null

    /** \u6bcf\u5757\u4e00\u4e2a\u6587\u5b57\u7247\u6bb5,\u6a21\u62df\u5206\u5757\u5230\u8fbe\u7684\u6587\u5b57(\u5faa\u73af\u6309\u987a\u5e8f\u62fc\u63a5)\u3002 */
    fun text(vararg chunks: String) { chunks.forEach { parts += Part.Text(it) } }
    fun thinking(text: String) { parts += Part.Thinking(text) }
    fun call(name: String, vararg args: Pair<String, Any?>) { callJson(name, JsonObject(args.associate { (k, v) -> k to json(v) }).toString()) }
    fun callJson(name: String, argsJson: String, opaque: String? = null) { parts += Part.ToolCall(nextId(), name, argsJson, opaque) }
    fun usage(input: Int, output: Int, cached: Int = 0) { usage = Usage(input, output, cached) }

    internal fun build(stop: StopReason?) =
        ModelReply(parts.toList(), stop ?: if (parts.any { it is Part.ToolCall }) StopReason.ToolUse else StopReason.EndTurn, usage)
}

private fun json(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is List<*> -> JsonArray(v.map(::json))
    is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to json(x) })
    else -> error("\u4e0d\u652f\u6301\u7684\u53c2\u6570\u7c7b\u578b:${v::class}")
}
