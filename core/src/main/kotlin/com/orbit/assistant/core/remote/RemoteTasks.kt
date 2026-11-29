package com.orbit.assistant.core.remote

import com.orbit.assistant.core.agent.TaskState
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.security.MessageDigest

/** \u7535\u8111\u4ea4\u6765\u7684\u4e00\u4e2a\u4efb\u52a1:[state] \u4e3a\u7a7a\u8868\u793a\u5df2\u7ecf\u4ea4\u7ed9\u4efb\u52a1\u670d\u52a1\u3001\u8fd8\u6ca1\u767b\u8bb0\u4e0a(\u9a6c\u4e0a\u5c31\u4f1a\u6709)\u3002 */
data class RemoteTask(
    val id: String,
    val conversation: String,
    val goal: String,
    val createdAtMs: Long,
    val state: TaskState?,
    val steers: List<RemoteSteer> = emptyList(),
    val runId: String? = null,
    val files: List<TaskFile> = emptyList(),
    /** \u8bbf\u95ee\u4ee4\u724c\u7684\u4e0d\u53ef\u9006\u6458\u8981;\u53ea\u7528\u4e8e\u5f52\u5c5e\u5224\u65ad,\u4ece\u4e0d\u51fa\u73b0\u5728\u54cd\u5e94\u91cc\u3002\u65e7\u6570\u636e\u9996\u6b21\u8bfb\u53d6\u65f6\u5f52\u5c5e\u7ed9\u9996\u4e2a\u5df2\u6388\u6743\u5ba2\u6237\u7aef\u3002 */
    val owner: String? = null,
)

data class RemoteTaskPage(val tasks: List<RemoteTask>, val nextBefore: String? = null)

/** \u53ea\u62a5\u544a\u7535\u8111\u8ffd\u52a0\u7684\u6d88\u606f;joined \u8868\u793a\u8fdb\u5165\u5f53\u524d\u4efb\u52a1\u4e0a\u4e0b\u6587,\u4e0d\u662f\u6267\u884c\u6210\u529f\u3002 */
data class RemoteSteer(val messageId: String, val state: String)

sealed interface StartOutcome {
    data class Started(val task: RemoteTask) : StartOutcome
    data class Refused(val message: String) : StartOutcome
}

/** \u8bbf\u95ee\u4ee4\u724c\u53ea\u4ee5 SHA-256 \u6458\u8981\u8fdb\u5165\u4efb\u52a1\u5c42;\u63a5\u53e3\u3001\u65e5\u5fd7\u548c\u5bfc\u51fa\u90fd\u4e0d\u4fdd\u5b58\u6216\u66b4\u9732\u539f\u4ee4\u724c\u3002 */
object RemoteOwnership {
    const val UNSCOPED = "unscoped"
    /** USB \u4efb\u52a1\u968f\u672c\u673a\u8fde\u63a5\u65b9\u5f0f\u4fdd\u7559\uff0c\u8ba4\u8bc1\u4ecd\u4f7f\u7528\u5f53\u524d\u5f00\u673a\u751f\u6210\u7684\u4ee4\u724c\u3002 */
    const val USB = "usb"
    fun of(token: String): String = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

/**
 * App \u4e00\u4fa7\u7ed9\u7535\u8111\u8fde\u63a5\u7684\u4efb\u52a1\u51fa\u5165\u53e3\u3002[scope] \u662f\u6bcf\u6b21\u5df2\u8ba4\u8bc1\u8bf7\u6c42\u7684\u552f\u4e00\u5f52\u5c5e\u5165\u53e3;HTTP \u4e0e MCP \u90fd\u5fc5\u987b\u4f7f\u7528\u5b83,
 * \u4f7f\u540c\u4e00\u4e2a computer-access token \u624d\u80fd\u8bfb\u3001\u6539\u3001\u4e0a\u4f20\u3001\u4e0b\u8f7d\u6216\u5bfc\u51fa\u81ea\u5df1\u521b\u5efa\u7684\u4efb\u52a1\u3002
 */
interface RemoteTasks {
    val fileAccess: RemoteTaskFiles? get() = null
    fun scope(owner: String): RemoteTasks = this
    fun start(goal: String, conversation: String?, requestId: String? = null, attachments: List<String> = emptyList()): StartOutcome
    fun get(id: String): RemoteTask?
    /** \u65b0\u7684\u5728\u524d\u3002\u4fdd\u7559\u7ed9\u539f\u6709 MCP \u4e0e\u76f4\u63a5\u670d\u52a1\u8c03\u7528\u3002 */
    fun list(limit: Int): List<RemoteTask>
    /** \u7a33\u5b9a\u7684\u6e38\u6807\u9875;\u4e0d\u652f\u6301\u6e38\u6807\u7684\u65e7\u5b9e\u73b0\u4ecd\u53ef\u6309\u539f\u6709\u5217\u8868\u5de5\u4f5c\u3002 */
    fun page(limit: Int, before: String? = null): RemoteTaskPage = RemoteTaskPage(list(limit))
    /** \u53ea\u5728\u4efb\u52a1\u6b63\u7b49\u7740\u56de\u7b54\u8ffd\u95ee\u65f6\u8c03\u7528;\u4ea4\u7ed9\u4efb\u52a1\u65f6\u8fd4\u56de true\u3002 */
    fun answer(id: String, text: String): Boolean
    /** \u539f\u5b50\u786e\u8ba4\u6d88\u606f\u8fdb\u5165\u5f53\u524d\u4efb\u52a1\u7684\u6536\u4ef6\u7bb1;\u4e0d\u80fd\u8f6c\u6210\u65b0\u4efb\u52a1\u3002\u8fd4\u56de\u6d88\u606f\u7f16\u53f7,\u62d2\u7edd\u4e3a null\u3002 */
    fun steer(id: String, text: String): String?
    fun cancel(id: String): Boolean
}

/** \u4efb\u52a1\u72b6\u6001\u5bf9\u7535\u8111\u7684\u8bf4\u6cd5;\u53ea\u8bfb\u4efb\u52a1\u81ea\u5df1\u7684\u72b6\u6001,\u4e0d\u53e6\u8bb0\u3002 */
object RemoteStatus {
    const val STARTING = "starting"
    const val RUNNING = "running"
    const val QUEUED = "queued"
    const val PAUSED = "paused"
    const val WAITING_FOR_ANSWER = "waiting_for_answer"
    const val WAITING_ON_PHONE = "waiting_on_phone"
    const val DONE = "done"
    const val FAILED = "failed"
    const val CANCELLED = "cancelled"

    const val ON_PHONE_NOTE = "This step needs the user on the phone and cannot be answered remotely. " +
        "Orbit has shown its usual notification there; keep waiting or cancel the task."

    fun of(state: TaskState?): String = when (state) {
        null, TaskState.Idle -> STARTING
        is TaskState.Running -> RUNNING
        is TaskState.Held -> when {
            state.reason.needsYou -> WAITING_ON_PHONE
            state.reason.queued -> QUEUED
            else -> PAUSED
        }
        is TaskState.WaitingInput -> WAITING_FOR_ANSWER
        is TaskState.WaitingConfirmation, is TaskState.WaitingTakeover -> WAITING_ON_PHONE
        is TaskState.Succeeded -> DONE
        is TaskState.Failed -> FAILED
        TaskState.Cancelled -> CANCELLED
    }

    fun finished(status: String) = status == DONE || status == FAILED || status == CANCELLED

    /** \u4e00\u4e2a\u4efb\u52a1\u6b64\u523b\u7684\u6837\u5b50:\u72b6\u6001\u3001\u6700\u8fd1\u7684\u8fdb\u5ea6\u8bf4\u660e\u3001\u7b49\u4ec0\u4e48\u3001\u7ed3\u679c\u3002 */
    fun describe(t: RemoteTask): JsonObject = buildJsonObject {
        val s = t.state
        val status = of(s)
        put("task_id", t.id)
        put("status", status)
        put("conversation", t.conversation)
        put("goal", t.goal)
        put("started_at_ms", t.createdAtMs)
        t.runId?.let { put("run_id", it) }
        when (s) {
            is TaskState.Running -> {
                put("step", s.step)
                (s.narration ?: s.reason ?: s.note).takeIf { it.isNotBlank() }?.let { put("progress", it) }
            }
            is TaskState.Held -> {
                put("waiting_for", s.reason.code)
                s.reason.why.takeIf { it.isNotBlank() }?.let { put("progress", it) }
                if (s.reason.needsYou) put("note", ON_PHONE_NOTE)
            }
            is TaskState.WaitingInput -> {
                put("question", s.prompt)
                s.options?.takeIf { it.isNotEmpty() }?.let { o -> putJsonArray("options") { o.forEach { add(it) } } }
                put("note", "Orbit is asking a question. Answer this question remotely or on the phone.")
            }
            is TaskState.WaitingConfirmation -> {
                put("waiting_for", "confirmation")
                put("app", s.request.app)
                put("note", ON_PHONE_NOTE)
            }
            is TaskState.WaitingTakeover -> {
                put("waiting_for", "hand_to_user")
                put("reason", s.reason)
                put("message", s.message)
                put("note", ON_PHONE_NOTE)
            }
            is TaskState.Succeeded -> {
                put("answer", s.answer)
                if (s.reviewed) put("verified", s.verified)
                s.note?.let { put("verification_note", it) }
                if (s.unconfirmed.isNotEmpty()) putJsonArray("unconfirmed") { s.unconfirmed.forEach { add(it) } }
            }
            is TaskState.Failed -> {
                put("reason", s.reason)
                put("failure_kind", s.kind.name.lowercase())
            }
            null, TaskState.Idle, TaskState.Cancelled -> Unit
        }
        if (t.files.isNotEmpty()) putJsonArray("files") {
            t.files.forEach { file -> add(buildJsonObject {
                put("id", file.id); put("name", file.name); put("size", file.size)
                file.sha256?.let { put("sha256", it) }
            }) }
        }
        put("answerable", s is TaskState.WaitingInput)
        if (t.steers.isNotEmpty()) putJsonArray("steers") {
            t.steers.forEach { add(buildJsonObject { put("message_id", it.messageId); put("state", it.state) }) }
        }
    }
}
