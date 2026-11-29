package com.orbit.assistant.core.frontdesk

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * \u524d\u53f0\u7528\u54ea\u4e00\u5957\u5de5\u5177:\u548c\u7528\u6237\u672c\u4eba\u8bf4\u8bdd\u65f6\u6d3e\u5355\u3001\u8865\u5145\u3001\u8f6c\u8fbe\u56de\u7b54\u3001\u53d6\u6d88;\u5728\u7535\u8bdd\u91cc\u66ff\u7528\u6237\u8bf4\u8bdd\u65f6\u53ea\u80fd\u8bf7\u793a\u4e3b\u4eba\u3002
 * \u524d\u53f0\u6ca1\u6709\u67e5\u8be2\u7c7b\u5de5\u5177:\u4efb\u52a1\u72b6\u6001\u548c\u76f8\u5173\u8bb0\u5fc6\u7531\u4ee3\u7801\u6bcf\u8f6e\u653e\u8fdb\u4e0a\u4e0b\u6587(\u89c1 [DeskBackground]),\u8981\u67e5\u8d44\u6599\u3001\u4e0a\u7f51\u7684\u6d3e\u7ed9\u540e\u53f0\u3002
 */
enum class DeskToolSet { User, Phone }

/** \u524d\u53f0\u7684\u5de5\u5177\u5b9a\u4e49(\u540d\u5b57\u3001\u8bf4\u660e\u3001\u53c2\u6570\u7684 JSON Schema),\u5f62\u72b6\u548c\u5b9e\u65f6\u8bed\u97f3\u534f\u8bae\u7684\u5de5\u5177\u4e00\u81f4,[LlmBrain.toolSpec] \u80fd\u76f4\u63a5\u8f6c\u6362\u3002 */
object DeskTools {
    const val DISPATCH = "dispatch_task"
    const val ADD = "add_to_task"
    const val ANSWER = "answer_task"
    const val CANCEL = "cancel_task"
    const val ASK_OWNER = "ask_owner"

    /** \u7528\u6237\u5b9a\u7684\u539f\u6587,\u9010\u5b57\u4f7f\u7528\u3002 */
    private const val WORDS_DESCRIPTION = "\u7528\u6237\u8bf4\u8fc7\u7684\u539f\u8bdd\uff0c\u9010\u5b57\u7167\u6284\uff0c\u4e0d\u8981\u6539\u5199"

    fun specs(set: DeskToolSet): List<JsonObject> = when (set) {
        DeskToolSet.User -> listOf(dispatch(), add(), answer(), cancel())
        DeskToolSet.Phone -> listOf(askOwner())
    }

    private fun dispatch() = tool(
        DISPATCH,
        "Start doing something for the user. Use it for anything that needs a tool: apps, accounts, actions on the phone, " +
            "web search or looking something up. Never claim it is done until it reports finished.",
        required = listOf("words", "title"),
    ) {
        string("words", WORDS_DESCRIPTION)
        string("note", "Your own context for the task (what you understood, details agreed earlier). Kept apart from the user's words.")
        string("title", "A short label for the task, a few words, in the user's language.")
    }

    private fun add() = tool(
        ADD,
        "Pass something more the user said to a task that is still running (an extra requirement or a correction).",
        required = listOf("task_id", "words"),
    ) {
        string("task_id", "The task id returned when the task was started.")
        string("words", WORDS_DESCRIPTION)
    }

    private fun answer() = tool(
        ANSWER,
        "Answer the question a task is waiting on, with the user's reply.",
        required = listOf("task_id", "words"),
    ) {
        string("task_id", "The task id of the task that asked.")
        string("words", WORDS_DESCRIPTION)
    }

    private fun cancel() = tool(
        CANCEL,
        "Stop a task, only when the user asks to stop it in what they just said.",
        required = listOf("task_id", "words"),
    ) {
        string("task_id", "The task id of the task to stop.")
        string("words", WORDS_DESCRIPTION)
    }

    private fun askOwner() = tool(
        ASK_OWNER,
        "Ask the phone's owner a question when you are not sure what to say on their behalf; wait for the answer before committing to anything.",
        required = listOf("question"),
    ) {
        string("question", "The question for the owner, short and self-contained.")
    }

    private fun tool(name: String, description: String, required: List<String>, properties: JsonObjectBuilder.() -> Unit) =
        buildJsonObject {
            put("type", "function")
            put("name", name)
            put("description", description)
            putJsonObject("parameters") {
                put("type", "object")
                putJsonObject("properties", properties)
                put("required", JsonArray(required.map { JsonPrimitive(it) }))
                put("additionalProperties", false)
            }
        }

    private fun JsonObjectBuilder.string(name: String, description: String) {
        putJsonObject(name) {
            put("type", "string")
            put("description", description)
        }
    }
}
