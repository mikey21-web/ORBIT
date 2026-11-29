package com.orbit.assistant.task

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.remote.RemoteSteer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * \u8fdc\u7a0b\u6536\u4ef6\u5e93\u91cc\u7ec8\u6001\u548c\u63d2\u8bdd\u53bb\u5411\u7684\u5b58\u50a8\u683c\u5f0f,\u53ea\u5728\u6536\u4ef6\u8fd9\u4e00\u5c42\u7528:\u9886\u57df\u7c7b\u578b([TaskState]\u3001[FailKind])\u6539\u540d\u3001\u52a0\u503c\u4e0d\u52a8\u76d8\u4e0a\u7684\u5b57\u3002
 * \u8bfb\u4e0d\u51fa\u6765\u7684(\u683c\u5f0f\u574f\u4e86\u3001\u66f4\u65b0\u7684\u7248\u672c\u5199\u7684\u7c7b\u522b)\u4e0d\u629b\u5f02\u5e38,\u6309\u8bfb\u4e0d\u51fa\u6765\u7684\u5931\u8d25\u8fd4\u56de,\u7535\u8111\u7167\u6837\u62ff\u5230\u4e00\u4e2a\u7ec8\u6001\u3002
 */
internal object RemoteTaskRecord {
    private val json = Json { ignoreUnknownKeys = true }

    /** \u76d8\u4e0a\u8bfb\u4e0d\u61c2\u7684\u7ec8\u6001\u4e00\u5f8b\u62a5\u6210\u8fd9\u4e2a\u3002 */
    val UNREADABLE: TaskState.Terminal = TaskState.Failed("The saved result of this task could not be read.", FailKind.Environment)

    data class Result(val state: TaskState.Terminal, val runId: String? = null)

    fun encode(state: TaskState.Terminal, runId: String? = null): String = buildJsonObject {
        runId?.let { put("run_id", it) }
        when (state) {
            is TaskState.Succeeded -> {
                put("type", "done"); put("answer", state.answer); put("verified", state.verified)
                state.note?.let { put("note", it) }
                if (state.unconfirmed.isNotEmpty()) putJsonArray("unconfirmed") { state.unconfirmed.forEach { add(it) } }
                put("reviewed", state.reviewed)
            }
            is TaskState.Failed -> { put("type", "failed"); put("reason", state.reason); put("kind", wire(state.kind)) }
            TaskState.Cancelled -> put("type", "cancelled")
        }
    }.toString()

    fun decode(text: String): Result = runCatching {
        val o = json.parseToJsonElement(text) as JsonObject
        val state = when (o.str("type")) {
            "done" -> TaskState.Succeeded(
                answer = o.str("answer") ?: return Result(UNREADABLE),
                verified = o.bool("verified") ?: true, note = o.str("note"),
                unconfirmed = (o["unconfirmed"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
                reviewed = o.bool("reviewed") ?: true,
            )
            "failed" -> TaskState.Failed(o.str("reason").orEmpty(), kind(o.str("kind")))
            "cancelled" -> TaskState.Cancelled
            else -> UNREADABLE
        }
        Result(state, o.str("run_id"))
    }.getOrDefault(Result(UNREADABLE))

    fun encodeSteers(steers: List<RemoteSteer>): String = buildJsonArray {
        steers.forEach { s -> addJsonObject { put("messageId", s.messageId); put("state", s.state) } }
    }.toString()

    /** \u574f\u6389\u7684\u6761\u76ee\u8df3\u8fc7,\u4e0d\u8fde\u7d2f\u6574\u4efd\u7ed3\u679c\u3002 */
    fun decodeSteers(text: String): List<RemoteSteer> = runCatching {
        (json.parseToJsonElement(text) as JsonArray).mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            RemoteSteer(o.str("messageId") ?: return@mapNotNull null, o.str("state") ?: return@mapNotNull null)
        }
    }.getOrDefault(emptyList())

    /** \u76d8\u4e0a\u7684\u7c7b\u522b\u540d\u5355\u72ec\u5b9a\u4e0b,\u4e0d\u8ddf\u7740\u679a\u4e3e\u6539\u540d\u8d70;\u65b0\u52a0\u7684\u7c7b\u522b\u5728\u8fd9\u91cc\u7f16\u8bd1\u4e0d\u8fc7,\u903c\u7740\u5b9a\u4e00\u4e2a\u540d\u5b57\u3002 */
    private fun wire(kind: FailKind): String = when (kind) {
        FailKind.GaveUp -> "gave_up"
        FailKind.Model -> "model"
        FailKind.Guard -> "guard"
        FailKind.StepLimit -> "step_limit"
        FailKind.TokenLimit -> "token_limit"
        FailKind.TimeLimit -> "time_limit"
        FailKind.Environment -> "environment"
        FailKind.Interrupted -> "interrupted"
    }

    /** \u4e5f\u8ba4\u65e9\u5148\u76f4\u63a5\u5199\u679a\u4e3e\u540d\u7684\u8bb0\u5f55(\u5982 `Interrupted`);\u8ba4\u4e0d\u51fa\u7684(\u66f4\u65b0\u7684\u7248\u672c\u5199\u7684)\u7b97\u8fd0\u884c\u73af\u5883\u51fa\u9519\u3002 */
    private fun kind(raw: String?): FailKind = FailKind.entries.firstOrNull { wire(it) == raw }
        ?: FailKind.entries.firstOrNull { it.name == raw } ?: FailKind.Environment

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull
}
