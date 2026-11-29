package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** \u540c\u4e00\u53e5\u539f\u8bdd\u5728\u8fd9\u4e48\u4e45\u5185\u518d\u6d3e\u4e00\u6b21,\u5f53\u6210\u91cd\u590d,\u56de\u7b2c\u4e00\u6b21\u7684\u4efb\u52a1\u3002 */
const val DISPATCH_DEDUPE_MS = 30_000L

/**
 * \u6267\u884c\u524d\u53f0\u7684\u5de5\u5177\u8c03\u7528\u3002\u56db\u4e2a\u5de5\u5177\u90fd\u5e26\u7528\u6237\u539f\u8bdd(words),\u5148\u8fc7 [words](\u4ee3\u7801\u6838\u5bf9\u8fd9\u6bb5\u786e\u5b9e\u662f\u7528\u6237\u8bf4\u8fc7\u7684),\u5bf9\u4e0d\u4e0a\u5c31\u62d2\u7edd;
 * \u4ea4\u7ed9\u540e\u53f0\u3001\u8bb0\u8fdb\u8d26\u672c\u7684\u662f\u8fd9\u6bb5\u6240\u5728\u7684\u6574\u53e5,\u4e0d\u662f\u524d\u53f0\u6458\u7684\u7247\u6bb5\u3002\u53d6\u6d88\u53ea\u8ba4\u7528\u6237\u8fd9\u4e00\u8f6e\u7684\u539f\u8bdd\u3002
 * \u4efb\u52a1\u7f16\u53f7\u53ea\u8ba4 [ledger] \u91cc\u8fd9\u6b21\u5bf9\u8bdd\u6d3e\u8fc7\u7684\u3002\u6d3e\u51fa\u7684\u4efb\u52a1\u6302\u5728 [conversationId] \u4e0b,\u5f00\u59cb\u6216\u6392\u4e0a\u961f\u540e\u4ea4\u7ed9 [onDispatched]\u3002[DeskTools.ASK_OWNER] \u7531\u7535\u8bdd\u9002\u914d\u5c42\u81ea\u5df1\u5904\u7406,\u8fd9\u91cc\u4e0d\u63a5;
 * \u5176\u4ed6\u4e0d\u8ba4\u8bc6\u7684\u5de5\u5177\u540d(\u5305\u62ec\u5df2\u53bb\u6389\u7684\u67e5\u8be2\u7c7b\u5de5\u5177)\u4e00\u5f8b\u56de unsupported\u3002
 */
class DeskToolExecutor(
    private val tasks: DeskTaskPort,
    private val ledger: DeskLedger,
    private val words: DeskWords,
    private val clock: () -> Long,
    private val conversationId: String,
    private val onDispatched: (DeskTaskEntry) -> Unit = {},
) {
    /** \u67e5\u91cd\u548c\u767b\u8bb0\u8981\u8fde\u7740\u505a,\u5426\u5219\u540c\u4e00\u53e5\u8bdd\u5e76\u53d1\u6d3e\u4e24\u6b21\u4f1a\u90fd\u6d3e\u51fa\u53bb\u3002 */
    private val dispatching = Mutex()

    suspend fun execute(name: String, args: JsonObject): JsonObject = when (name) {
        DeskTools.DISPATCH -> dispatch(args)
        DeskTools.ADD -> withVerifiedTask(args) { id, words -> accepted(tasks.steer(id, words)) }
        DeskTools.ANSWER -> withVerifiedTask(args) { id, words -> accepted(tasks.answer(id, words)) }
        DeskTools.CANCEL -> cancel(args)
        else -> status("unsupported")
    }

    private suspend fun dispatch(args: JsonObject): JsonObject {
        val fragment = args.string("words").orEmpty()
        val words = verifiedWords(args) ?: return wordsRejected()
        val note = args.string("note").orEmpty()
        val title = args.string("title")?.ifBlank { null } ?: fragment.take(DESK_LINE_MAX_CHARS)
        // \u67e5\u91cd\u770b\u524d\u53f0\u8981\u7684\u662f\u54ea\u4ef6(\u6458\u7684\u90a3\u6bb5\u3001\u5907\u6ce8\u3001\u6807\u9898):\u4e00\u53e5\u8bdd\u53ef\u4ee5\u6d3e\u51e0\u4ef6,\u5404\u4ef6\u5e26\u7684\u6574\u53e5\u76f8\u540c
        val asked = listOf(fragment.trim(), note.trim(), title.trim()).joinToString("\n")
        return dispatching.withLock {
            val now = clock()
            // \u4e0a\u4e00\u4ef6\u540c\u6837\u7684\u4efb\u52a1\u5df2\u7ecf\u7ed3\u675f(\u6216\u7aef\u53e3\u5df2\u4e0d\u8ba4\u8bc6\u5b83)\u65f6\u4e0d\u7b97\u91cd\u590d,\u5f53\u65b0\u4efb\u52a1\u6d3e\u3002
            ledger.find(asked, since = now - DISPATCH_DEDUPE_MS)?.takeIf { isUnfinished(it.taskId) }?.let {
                return@withLock buildJsonObject { put("status", "already_dispatched"); put("task_id", it.taskId) }
            }
            val outcome = try {
                tasks.dispatch(words, note, conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DispatchOutcome.Failed(e.message ?: e::class.simpleName ?: "dispatch_error")
            }
            when (outcome) {
                is DispatchOutcome.Started -> {
                    record(DeskTaskEntry(outcome.taskId, title, words, now), asked)
                    buildJsonObject { put("status", "started"); put("task_id", outcome.taskId) }
                }
                is DispatchOutcome.Queued -> {
                    record(DeskTaskEntry(outcome.taskId, title, words, now), asked)
                    buildJsonObject { put("status", "queued"); put("task_id", outcome.taskId); put("position", outcome.position) }
                }
                is DispatchOutcome.Failed -> buildJsonObject { put("status", "failed"); put("reason", outcome.reason) }
            }
        }
    }

    /**
     * \u7528\u6237\u5728\u8f93\u5165\u6846\u5e26\u7740\u6587\u4ef6\u53d1\u6765\u7684\u4e00\u53e5:\u4e0d\u7ecf\u524d\u53f0\u6a21\u578b,\u76f4\u63a5\u6d3e\u6210\u4e00\u4ef6\u65b0\u4efb\u52a1(\u524d\u53f0\u7684\u5de5\u5177\u4e0d\u6536\u6587\u4ef6)\u3002[typed] \u662f\u7528\u6237\u6253\u7684\u6574\u53e5,
     * \u4e0d\u7a7a\u65f6\u7167\u6837\u8981\u8fc7\u6838\u5bf9(\u53ea\u6709\u6587\u4ef6\u3001\u6ca1\u5199\u8bdd\u65f6\u4ea4\u7ed9\u540e\u53f0\u7684\u53ea\u6709\u4ee3\u7801\u5199\u7684\u6587\u4ef6\u884c);[prepare] \u89c1 [DeskTaskPort.dispatchWithFiles]\u3002
     * \u7ed3\u679c\u548c dispatch_task \u540c\u5f62\u3002\u4e0d\u67e5\u91cd:\u6bcf\u6b21\u5e26\u7684\u6587\u4ef6\u4e0d\u540c\u3002\u653e\u6587\u4ef6\u671f\u95f4\u4e0d\u5360\u6d3e\u5355\u7684\u9501,\u524d\u53f0\u7167\u6837\u80fd\u6d3e\u522b\u7684\u3002
     */
    suspend fun dispatchWithFiles(typed: String, title: String, prepare: suspend (child: String) -> String?): JsonObject {
        val words = if (typed.isBlank()) typed else this.words.said(typed) ?: return wordsRejected()
        val outcome = try {
            tasks.dispatchWithFiles(conversationId, prepare)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DispatchOutcome.Failed(e.message ?: e::class.simpleName ?: "dispatch_error")
        }
        val name = title.trim().ifBlank { words }.take(DESK_LINE_MAX_CHARS)
        return when (outcome) {
            is DispatchOutcome.Started -> {
                record(DeskTaskEntry(outcome.taskId, name, words, clock()))
                buildJsonObject { put("status", "started"); put("task_id", outcome.taskId) }
            }
            is DispatchOutcome.Queued -> {
                record(DeskTaskEntry(outcome.taskId, name, words, clock()))
                buildJsonObject { put("status", "queued"); put("task_id", outcome.taskId); put("position", outcome.position) }
            }
            is DispatchOutcome.Failed -> buildJsonObject { put("status", "failed"); put("reason", outcome.reason) }
        }
    }

    private fun record(entry: DeskTaskEntry, asked: String = entry.words) {
        ledger.add(entry, asked)
        onDispatched(entry)
    }

    private fun isUnfinished(taskId: String): Boolean = tasks.state(taskId)?.value?.let { it !is TaskState.Terminal } ?: false

    private inline fun withVerifiedTask(args: JsonObject, action: (String, String) -> JsonObject): JsonObject {
        val id = knownTask(args) ?: return status("unknown_task")
        val words = verifiedWords(args) ?: return wordsRejected()
        return action(id, words)
    }

    /** \u505c\u4e00\u4ef6\u4efb\u52a1:\u7f16\u53f7\u5f97\u662f\u6d3e\u8fc7\u7684,\u539f\u8bdd\u5f97\u662f\u7528\u6237\u8fd9\u4e00\u8f6e\u8bf4\u7684(\u6c47\u62a5\u3001\u4efb\u52a1\u677f\u4e0a\u7684\u8bdd\u90fd\u4e0d\u80fd\u8ba9\u5b83\u505c)\u3002 */
    private fun cancel(args: JsonObject): JsonObject {
        val id = knownTask(args) ?: return status("unknown_task")
        args.string("words")?.takeIf { it.isNotBlank() }?.let(words::saidNow) ?: return wordsRejected()
        return accepted(tasks.cancel(id))
    }

    private fun knownTask(args: JsonObject): String? = args.string("task_id")?.takeIf { ledger.get(it) != null }

    /** \u6838\u5bf9\u8fc7\u7684\u6574\u53e5:\u524d\u53f0\u7ed9\u7684\u90a3\u6bb5\u843d\u5728\u7528\u6237\u8bf4\u8fc7\u7684\u54ea\u4e00\u53e5\u91cc,\u5c31\u4ea4\u90a3\u4e00\u53e5\u3002 */
    private fun verifiedWords(args: JsonObject): String? = args.string("words")?.takeIf { it.isNotBlank() }?.let(words::said)

    private fun accepted(ok: Boolean) = status(if (ok) "ok" else "not_accepted")

    private fun wordsRejected() = buildJsonObject { put("status", "rejected"); put("reason", "words_not_verified") }

    private fun status(value: String) = buildJsonObject { put("status", value) }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
}
