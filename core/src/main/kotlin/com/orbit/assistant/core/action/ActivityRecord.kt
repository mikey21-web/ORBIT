package com.orbit.assistant.core.action

import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** \u4ece\u771f\u5b9e\u6267\u884c\u7ed3\u679c\u751f\u6210\u6d3b\u52a8,\u907f\u514d\u7531\u6a21\u578b\u7684\u8fdb\u5ea6\u6587\u5b57\u731c\u6d4b\u505a\u4e86\u4ec0\u4e48\u3002 */
internal object ActivityRecord {
    private val controls = setOf(
        Verb.Wait, Verb.AskUser, Verb.RequestConfirmation, Verb.HandToUser,
        Verb.HandleObstacle, Verb.EndNotDone,
    )
    // \u5143\u7d20\u7f16\u53f7(ref)\u53ea\u5bf9\u6a21\u578b\u6709\u610f\u4e49,\u4e0d\u5f53\u4f5c\u7ed9\u4eba\u770b\u7684\u5bf9\u8c61
    private val targetKeys = listOf("package", "url", "path", "query")

    fun of(
        tools: ToolDispatcher, tool: String, args: JsonObject, exec: ToolExecution,
        step: Int, source: String, callId: String, atMs: Long, outward: Boolean = false,
    ): RunEvent.Activity? {
        val verb = tools.verb(tool)
        if (verb in controls) return null
        // \u8bfb\u901a\u77e5\u65f6\u7b5b\u7684\u90a3\u6bb5\u5b57(\u4eba\u540d\u3001\u4f1a\u8bdd\u540d)\u4e0d\u5f53\u4f5c\u5bf9\u8c61\u8bb0\u4e0b\u6765
        val target = if (verb == Verb.NoticesRead) null else RunEvent.placeLabel(exec.place)
            ?: targetKeys.firstNotNullOfOrNull { (args[it] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
        val content = exec.content
        val failed = content["ok"] == JsonPrimitive(false)
        val effect = if (failed) {
            (content["error"] as? JsonPrimitive)?.contentOrNull ?: "failed"
        } else {
            ((content["effect"] as? JsonObject)?.get("kind") as? JsonPrimitive)?.contentOrNull
                ?: when (exec.changed) { true -> "changed"; false -> "unchanged"; null -> "completed" }
        }
        return RunEvent.Activity(
            atMs, step, if (tools.declaredRisk(tool) == Risk.Read) "observe" else "act",
            tool, target?.let { RunEvent.clip(Redactor.text(it)) }, effect,
            exec.observations.map { it.id }.filter { it > 0 }.distinct(), source, callId,
            exec.observations.lastOrNull { !it.title.isNullOrBlank() }?.title?.let { RunEvent.clip(Redactor.text(it)) },
            failed, outward,
            mcpConnector = (exec.record["mcpConnector"] as? JsonPrimitive)?.contentOrNull?.let { RunEvent.clip(Redactor.text(it)) },
        )
    }
}
