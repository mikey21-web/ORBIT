package com.orbit.assistant.core.action

import com.orbit.assistant.core.safety.gate.Irreversible
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.orbit.assistant.core.tool.Verb

/**
 * \u52a8\u4f5c\u7684\u8fd0\u884c\u8bb0\u5f55:\u5de5\u5177\u7ed3\u679c\u3001\u786e\u8ba4\u5173\u5361\u3001\u753b\u9762\u3002\u622a\u56fe\u7f16\u53f7\u5728\u8fd9\u91cc\u7edf\u4e00\u53d1(\u5faa\u73af\u81ea\u5df1\u5b58\u7684\u753b\u9762\u4e5f\u4ece\u8fd9\u91cc\u53d6\u53f7)\u3002
 * \u8bb0\u5f55\u5931\u8d25\u4e0d\u5f71\u54cd\u4efb\u52a1\u3002[saveScreen] \u4e3a null \u65f6\u5b50\u6b65\u753b\u9762\u4e0d\u5b58(\u7f16\u53f7\u4e5f\u4e0d\u53d1)\u3002
 */
class ActionRecorder(
    private val sink: RunSink,
    private val clock: () -> Long = System::currentTimeMillis,
    private val saveScreen: ((Int, ByteArray) -> Unit)? = null,
) {
    private var shots = 0

    val savesScreens: Boolean get() = saveScreen != null

    fun now(): Long = clock()

    fun nextShot(): Int = ++shots

    fun event(e: RunEvent) {
        try {
            sink.event(e)
        } catch (x: CancellationException) {
            throw x
        } catch (x: Throwable) {
            // \u8bb0\u5f55\u5931\u8d25\u4e0d\u5f71\u54cd\u4efb\u52a1
        }
    }

    fun confirmation(hit: Irreversible, decision: String) =
        event(RunEvent.Confirmation(clock(), hit.action.name, RunEvent.clip(Redactor.text(hit.matched)), null, null, decision))

    /**
     * \u6700\u8fd1\u4e00\u6b21\u6539\u4e86\u72b6\u6001\u7684\u52a8\u4f5c(\u754c\u9762\u4e0a\u6539\u4e1c\u897f\u3001\u5bf9\u5916\u3001\u4e0d\u53ef\u9006,\u6216\u6c99\u7bb1\u91cc\u7684\u5199\u64cd\u4f5c;\u62a5\u4e86\u5931\u8d25\u3001\u4e5f\u6ca1\u8bf4\u754c\u9762\u53d8\u4e86\u7684\u4e0d\u7b97)\u6267\u884c\u4e4b\u524d\u8bc1\u636e\u8d26\u672c\u7684\u4f4d\u7f6e;
     * \u4e4b\u540e\u6ca1\u6709\u91cd\u65b0\u8bfb\u8fc7,\u56de\u7b54\u4ea4\u51fa\u524d\u8981\u53e6\u8bf7\u6838\u67e5(\u89c1 AnswerReview)\u3002\u8fd8\u6ca1\u6709\u8fd9\u6837\u7684\u52a8\u4f5c\u4e3a null\u3002
     */
    var lastChangeMark: Int? = null
        private set

    fun noteChange(ledgerMark: Int) { lastChangeMark = ledgerMark }

    /** \u672c\u4efb\u52a1\u91cc\u653e\u884c\u4e86\u51e0\u4e2a\u5bf9\u5916\u6216\u4e0d\u53ef\u9006\u7684\u52a8\u4f5c(\u53d1\u9001\u3001\u63d0\u4ea4\u3001\u4e0b\u5355\u3001\u5220\u9664……);\u56de\u7b54\u4ea4\u51fa\u524d\u636e\u6b64\u51b3\u5b9a\u8981\u4e0d\u8981\u8bf7\u6838\u67e5\u6a21\u578b\u3002 */
    var outwardActs = 0
        private set

    fun approval(origin: Origin, tool: String, hit: Irreversible, risk: Risk, decision: String) {
        if (decision == "allowed" && risk.level.outward) outwardActs++
        event(RunEvent.Approval(clock(), origin.step, origin.policy.source, tool, hit.action.name, RunEvent.clip(Redactor.text(hit.matched)),
            risk.level.name, risk.payment, decision))
    }

    /** \u4e00\u6b21\u8c03\u7528\u7684\u7ed3\u679c;[content] \u662f\u4ea4\u7ed9\u6a21\u578b(\u6216\u8c03\u7528\u65b9)\u7684\u90a3\u4efd,[extra] \u662f\u53ea\u8fdb\u8fd0\u884c\u8bb0\u5f55\u7684\u5b57\u6bb5\u3002 */
    fun result(
        step: Int, tool: String, verb: Verb?, content: JsonObject, extra: JsonObject, changed: Boolean?, shotId: Int?, durationMs: Long,
        source: String, callId: String, waitMs: Long = 0,
    ) {
        // \u7528\u6237\u7684\u56de\u7b54\u53ef\u80fd\u662f\u9a8c\u8bc1\u7801\u4e00\u7c7b,\u4e0d\u8fdb\u8fd0\u884c\u8bb0\u5f55
        val shown = if (verb == Verb.AskUser && content.containsKey("answer")) JsonObject(content + ("answer" to JsonPrimitive(HIDDEN_ANSWER))) else content
        val recorded = Redactor.result(verb, shown).let { if (extra.isEmpty()) it else JsonObject(it + extra) }
        event(RunEvent.ToolResult(clock(), step, tool, RunEvent.clipResult(Redactor.text(recorded.toString())), changed, shotId, durationMs,
            waitMs = waitMs, source = source, callId = callId))
    }

    /** \u5f53\u573a\u5b58\u4e00\u5f20\u5b50\u6b65\u753b\u9762,\u8fd4\u56de\u622a\u56fe\u7f16\u53f7;\u4e0d\u5b58\u753b\u9762\u65f6\u4e3a null\u3002 */
    fun saveFrame(png: ByteArray): Int? {
        val save = saveScreen ?: return null
        val id = nextShot()
        try {
            save(id, png)
        } catch (x: CancellationException) {
            throw x
        } catch (x: Throwable) {
            // \u540c\u4e0a
        }
        return id
    }

    private companion object {
        const val HIDDEN_ANSWER = "(\u7528\u6237\u7684\u56de\u7b54,\u4e0d\u8bb0\u5f55)"
    }
}
