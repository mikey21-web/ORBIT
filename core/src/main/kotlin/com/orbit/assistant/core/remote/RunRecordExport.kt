package com.orbit.assistant.core.remote

import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSummary
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * \u7535\u8111\u62c9\u53d6\u4e00\u6b21\u8fd0\u884c\u8bb0\u5f55\u3002\u683c\u5f0f\u7248\u672c [FORMAT]:\u5934\u91cc\u5199\u6e05 task_id → conversation_id → run_id,
 * `run` \u662f\u518d\u8131\u654f\u4e00\u904d\u7684 run.json,`events` \u662f\u518d\u8131\u654f\u4e00\u904d\u7684\u4e8b\u4ef6\u3002
 * \u4e0d\u5e26\u622a\u56fe\u6587\u4ef6\u4f53;\u4e8b\u4ef6\u91cc\u7684 media \u53ea\u7559\u7f16\u53f7\u548c\u6b65\u53f7\u3002\u8fdb\u884c\u4e2d(\u8fd8\u6ca1\u6709\u6536\u5c3e)\u6807 [partial]\u3002
 */
object RunRecordExport {
    const val FORMAT = 1

    /** \u548c\u624b\u673a `files/runs/<id>/` \u7684\u76ee\u5f55\u540d\u540c\u4e00\u5957\u3002 */
    val RUN_ID = Regex("""\d{8}-\d{6}-[a-z0-9]{6}""")

    /** \u53c2\u6570\u3001\u5de5\u5177\u7ed3\u679c\u3001\u6838\u67e5\u7ec6\u8282\u662f\u5d4c\u5728\u5b57\u7b26\u4e32\u91cc\u7684 JSON,\u6309\u7f51\u9875\u6570\u636e\u90a3\u6761\u8131\u654f\u8def\u518d\u8d70\u4e00\u904d\u3002 */
    private val JSON_TEXT = setOf("argsJson", "resultJson", "detailJson")

    data class Payload(val json: JsonObject, val jsonl: String)

    fun of(record: RunExportRecord): Payload {
        val events = record.events.map { event ->
            if (event is RunEvent.Media) buildJsonObject {
                put("type", "media"); put("atMs", event.atMs); put("mediaId", event.mediaId); put("step", event.step)
            } else redact(RunEvent.json.parseToJsonElement(RunEvent.encode(event)))
        }
        val summary = record.summary?.let { redact(RunEvent.json.parseToJsonElement(RunEvent.json.encodeToString(RunSummary.serializer(), it))) }
        val partial = record.summary?.endedAtMs == null && record.events.none { it is RunEvent.TaskEnded }
        val header = buildJsonObject {
            put("exportFormat", FORMAT)
            put("partial", partial)
            put("includesScreenshots", false)
            putNullable("task_id", record.taskId)
            putNullable("conversation_id", record.conversationId)
            putNullable("run_id", record.runId)
            put("run", summary ?: JsonNull)
        }
        val json = JsonObject(header + ("events" to JsonArray(events)))
        val jsonl = buildString {
            append(header.toString())
            append('\n')
            events.forEach {
                append(it.toString())
                append('\n')
            }
        }
        return Payload(json, jsonl)
    }

    /** \u6240\u6709\u5b57\u7b26\u4e32\u518d\u8fc7 [Redactor.text];\u5d4c\u5957 JSON \u6587\u672c\u518d\u8fc7 [Redactor.pageData](\u542b Key\u3001JWT\u3001\u51ed\u636e\u5b57\u6bb5)\u3002 */
    fun redact(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { (key, value) ->
            if (key in JSON_TEXT && value is JsonPrimitive && value.isString) JsonPrimitive(Redactor.pageData(value.content))
            else redact(value)
        })
        is JsonArray -> JsonArray(element.map(::redact))
        is JsonPrimitive -> if (element.isString) JsonPrimitive(Redactor.text(element.content)) else element
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullable(key: String, value: String?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }
}

/**
 * \u6309\u4efb\u52a1\u7f16\u53f7\u6216\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7\u53d6\u53ef\u5bfc\u51fa\u7684\u8bb0\u5f55\u3002\u624b\u673a\u4e0a\u53d1\u8d77\u7684\u8fd0\u884c\u4e0d\u5728\u6b64\u5217\u3002
 * \u5b9e\u73b0\u65b9\u53ea\u8bfb\u5df2\u7ecf\u843d\u76d8\u7684\u8bb0\u5f55,\u4e0d\u9644\u5e26\u622a\u56fe\u5b57\u8282\u3002
 */
interface RunExportSource {
    fun scope(owner: String): RunExportSource = this
    fun load(id: String): RunExportLookup
}

sealed interface RunExportLookup {
    /** \u6ca1\u6709\u8fd9\u4e2a\u7535\u8111\u4efb\u52a1,\u4e5f\u6ca1\u6709\u53ef\u5bfc\u51fa\u7684\u8fd0\u884c\u8bb0\u5f55\u3002 */
    data object Missing : RunExportLookup

    /** \u4efb\u52a1\u8fd8\u8bb0\u7740\u8fd0\u884c\u7f16\u53f7,\u8bb0\u5f55\u6587\u4ef6\u5df2\u7ecf\u4e0d\u5728\u4e86\u3002 */
    data class Gone(val taskId: String, val runId: String) : RunExportLookup

    data class Found(val record: RunExportRecord) : RunExportLookup
}

/**
 * [runId] \u4e0e [summary] \u540c\u6709\u540c\u65e0:\u4efb\u52a1\u5df2\u7ecf\u4ea4\u51fa\u53bb\u3001\u8fd0\u884c\u8bb0\u5f55\u8fd8\u6ca1\u5f00,\u4e24\u8005\u90fd\u7a7a,\u5bfc\u51fa\u6807 partial\u3002
 */
data class RunExportRecord(
    val taskId: String?,
    val conversationId: String?,
    val runId: String?,
    val summary: RunSummary?,
    val events: List<RunEvent>,
) {
    init { require((runId == null) == (summary == null)) }
}
