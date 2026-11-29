package com.orbit.assistant.voicecall

import com.orbit.assistant.calls.CallRealtimeSession
import com.orbit.assistant.calls.VolcRealtimeProtocol
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSurface
import com.orbit.assistant.core.frontdesk.DeskToolExecutor
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.frontdesk.FrontDesk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * \u5e94\u7528\u5185\u8bed\u97f3\u901a\u8bdd\u548c\u524d\u53f0\u4e4b\u95f4\u7684\u4e00\u5c42:
 * - \u901a\u8bdd\u91cc\u6a21\u578b\u8c03\u7684\u524d\u53f0\u5de5\u5177\u4ea4\u7ed9 [executor],\u6d3e\u5355\u9a6c\u4e0a\u56de\u7ed3\u679c,\u4efb\u52a1\u5728\u540e\u53f0\u8dd1,\u901a\u8bdd\u4e0d\u7b49;
 * - \u524d\u53f0\u7684\u6c47\u62a5\u6309 [copy] \u53d8\u6210\u4e00\u53e5\u8bdd,\u4ea4\u7ed9\u6b64\u523b\u7684\u901a\u8bdd\u4f1a\u8bdd [session] \u6392\u5728\u5f53\u524d\u8fd9\u53e5\u540e\u9762\u8bf4;\u4f1a\u8bdd\u5df2\u7ecf\u4e0d\u5728\u65f6\u8fd4\u56de false,
 *   \u88ab\u63d2\u8bdd\u6253\u65ad\u65f6\u629b\u53d6\u6d88,\u4e24\u79cd\u90fd\u7531\u524d\u53f0\u6539\u4ea4\u7ed9 sink(\u5199\u56de\u4f1a\u8bdd\u3001\u53d1\u901a\u77e5)\u3002\u8bf4\u51fa\u53bb\u7684\u8bdd\u4ea4\u7ed9 [onSpoken](\u56de\u58f0\u7a97\u53e3\u7528)\u3002
 *
 * \u7528\u6237\u63d2\u8bdd\u53ea\u6253\u65ad\u901a\u8bdd\u91cc\u6b63\u5728\u8bf4\u7684\u8bdd,\u4e0d\u78b0\u540e\u53f0\u4efb\u52a1\u3002
 */
class VoiceDeskBridge(
    private val desk: FrontDesk,
    private val executor: DeskToolExecutor,
    private val session: () -> CallRealtimeSession?,
    private val copy: (DeskReport) -> String,
    private val onSpoken: (String) -> Unit = {},
) : DeskSurface {
    /** \u63a5\u5230\u524d\u53f0\u4e0a;\u5173\u6389\u8fd4\u56de\u7684\u53e5\u67c4\u540e\u6c47\u62a5\u90fd\u4ea4\u7ed9 sink\u3002 */
    fun attach(): AutoCloseable = desk.attach(this)

    /**
     * \u8ddf\u7740\u901a\u8bdd\u72b6\u6001\u63a5\u524d\u53f0,\u4e0d\u770b\u901a\u8bdd\u9875\u85cf\u6ca1\u85cf:\u6ca1\u7ed3\u675f\u5c31\u63a5\u7740;\u5931\u8d25\u65f6\u677e\u5f00(\u6c47\u62a5\u4ea4\u7ed9\u804a\u5929\u9875\u6216\u515c\u5e95),\u7528\u6237\u91cd\u8bd5\u8fde\u4e0a\u4e86\u518d\u63a5;
     * \u843d\u5230 Ended \u5c31\u677e\u5f00\u5e76\u8fd4\u56de,\u804a\u5929\u9875\u636e\u6b64\u628a\u524d\u53f0\u63a5\u56de\u53bb\u3002\u88ab\u53d6\u6d88\u65f6\u4e5f\u677e\u5f00\u3002
     */
    suspend fun attachWhileLive(state: StateFlow<VoiceCallState>) {
        var handle: AutoCloseable? = null
        try {
            state.takeWhile { it !is VoiceCallState.Ended }.collect {
                if (it is VoiceCallState.Failed) {
                    handle?.close()
                    handle = null
                } else if (handle == null) {
                    handle = attach()
                }
            }
        } finally {
            handle?.close()
        }
    }

    /** \u6267\u884c\u4e00\u6b21\u5de5\u5177\u8c03\u7528\u5e76\u628a\u7ed3\u679c\u56de\u7ed9\u901a\u8bdd\u4f1a\u8bdd;\u8fd4\u56de\u7ed3\u679c\u672c\u8eab\u3002 */
    suspend fun onFunctionCall(callId: String, name: String, args: JsonObject): JsonObject {
        val result = execute(name, args)
        session()?.sendToolResult(callId, result)
        return result
    }

    /**
     * \u6267\u884c\u4e00\u6b21\u524d\u53f0\u5de5\u5177\u8c03\u7528\u3002\u7528\u6237\u539f\u8bdd words \u8d85\u8fc7\u4e00\u53e5\u8bdd\u7684\u4e0a\u9650\u76f4\u63a5\u62d2\u7edd,\u7edd\u4e0d\u622a\u65ad(\u622a\u4e86\u5c31\u4e0d\u662f\u539f\u8bdd\u4e86);
     * \u5176\u4f59\u5b57\u6bb5(note\u3001title\u3001task_id)\u6309\u5de5\u5177\u53c2\u6570\u4e0a\u9650\u622a\u65ad\u3002
     */
    suspend fun execute(name: String, args: JsonObject): JsonObject {
        val words = (args["words"] as? JsonPrimitive)?.content
        if (words != null && words.length > VolcRealtimeProtocol.MAX_UTTERANCE_CHARS) return WORDS_TOO_LONG
        val bounded = JsonObject(
            args.mapValues { (key, value) ->
                if (key == "words" || value !is JsonPrimitive || !value.isString) value
                else JsonPrimitive(value.content.take(VolcRealtimeProtocol.MAX_FUNCTION_ARGUMENT_CHARS))
            },
        )
        return executor.execute(name, bounded)
    }

    /** \u4f1a\u8bdd\u4e0d\u80fd\u76f4\u63a5\u63a5\u6253\u5b57\u65f6,\u628a\u6253\u7684\u5b57\u539f\u6837\u6d3e\u6210\u4e00\u4ef6\u4efb\u52a1(\u6807\u9898\u53d6\u524d\u51e0\u4e2a\u5b57)\u3002 */
    suspend fun dispatchTyped(text: String): JsonObject = execute(
        DeskTools.DISPATCH,
        buildJsonObject { put("words", text) },
    )

    /**
     * \u4ea4\u7ed9\u901a\u8bdd\u8bf4,\u7b49\u8fd9\u53e5\u8bf4\u5b8c\u624d\u8fd4\u56de(\u524d\u53f0\u636e\u6b64\u4e00\u6761\u4e00\u6761\u9001)\u3002\u8bf4\u5230\u4e00\u534a\u88ab\u63d2\u8bdd\u6253\u65ad\u3001\u6216\u6ca1\u8f6e\u5230\u8bf4\u901a\u8bdd\u5c31\u65ad\u4e86,
     * \u6309\u524d\u53f0\u7684\u7ea6\u5b9a\u629b [CancellationException]:\u8fd9\u6761\u6539\u7531\u524d\u53f0\u4ea4\u7ed9 sink \u5199\u56de\u4f1a\u8bdd,\u4e0d\u518d\u5ff5\u7b2c\u4e8c\u904d\u3002
     */
    override suspend fun deliver(report: DeskReport): Boolean {
        val live = session() ?: return false
        val text = copy(report).ifBlank { return true }
        val end = CompletableDeferred<Boolean>()
        if (!live.sendNotice(text) { end.complete(it) }) return false
        onSpoken(text)
        if (!end.await()) throw CancellationException("notice cut off")
        return true
    }

    private companion object {
        val WORDS_TOO_LONG = buildJsonObject { put("status", "rejected"); put("reason", "words_too_long") }
    }
}
