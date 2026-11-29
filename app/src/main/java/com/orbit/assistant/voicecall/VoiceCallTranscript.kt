package com.orbit.assistant.voicecall

import com.orbit.assistant.chat.ConversationCall
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.Turn as ChatTurn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * \u4e00\u901a\u8bed\u97f3\u901a\u8bdd\u7684\u6587\u5b57\u805a\u5408:\u7528\u6237\u6bcf\u6bb5\u5b8c\u6574\u8bdd\u8bed\u5f00\u4e00\u8f6e([onUser]),\u52a9\u624b\u5728\u4e24\u6bb5\u7528\u6237\u8bdd\u8bed\u4e4b\u95f4
 * \u8bf4\u7684\u90fd\u5e76\u8fdb\u5f53\u8f6e\u7684\u7b54([onAssistant]);\u4e0e\u804a\u5929\u8d70\u540c\u4e00\u4e2a\u5b58\u50a8\u5165\u53e3\u5199\u56de\u53d1\u8d77\u4f1a\u8bdd\u3002
 * \u7ed9\u4e86 [writeScope] \u65f6\u8fb9\u8bf4\u8fb9\u5b58:\u7528\u6237\u5f00\u53e3\u8bf4\u4e0b\u4e00\u53e5,\u4e0a\u4e00\u8f6e\u5c31\u8bf4\u5b8c\u4e86,\u5f53\u573a\u5199\u8fdb\u4f1a\u8bdd,\u901a\u8bdd\u4e2d\u9014 App \u88ab\u6740\u4e5f\u53ea\u4e22\u6b63\u5728\u8bf4\u7684\u90a3\u4e00\u8f6e;
 * \u4f1a\u8bdd\u7ed3\u675f([close])\u8865\u5199\u8fd8\u6ca1\u5199\u7684\u3002\u6ca1\u7ed9\u65f6\u5230\u7ed3\u675f\u624d\u4e00\u6b21\u5199\u5b8c\u3002
 *
 * \u88c5\u914d:\u4f1a\u8bdd\u7f16\u6392\u7684\u7528\u6237/\u52a9\u624b\u8f6c\u5199\u56de\u8c03(\u53ea\u8981 final)\u5582\u8fdb\u6765;[conversationId] \u662f\u53d1\u8d77\u8fd9\u6b21\u901a\u8bdd
 * \u7684\u4f1a\u8bdd(\u4ece\u80f6\u56ca\u76f4\u5f00\u3001\u6ca1\u6709\u53d1\u8d77\u4f1a\u8bdd\u65f6\u4e3a null,\u4e0d\u5199\u56de);[appendTurn] \u63a5\u5bf9\u8bdd\u5b58\u50a8\u7684\u9010\u8f6e\u5199\u5165\u3002
 *
 * \u901a\u8bdd\u8bb0\u5f55:\u63a5\u901a\u65f6([onConnected])\u7ed9\u4f1a\u8bdd\u8bb0\u4e00\u6761 [ConversationCall],\u7ed3\u675f\u65f6([close])\u8865\u4e0a\u6302\u65ad\u65f6\u523b\u3001\u539f\u56e0\u548c\u6709\u6ca1\u6709\u8bf4\u4e0a\u8bdd;
 * \u5199\u8fdb\u4f1a\u8bdd\u7684\u6bcf\u4e00\u8f6e\u90fd\u5e26\u4e0a [callId],\u804a\u5929\u9875\u636e\u6b64\u753b\u901a\u8bdd\u7684\u8d77\u6b62\u7ebf\u3002\u6ca1\u63a5\u901a\u7684\u4e0d\u8bb0\u3002
 */
class VoiceCallTranscript(
    private val conversationId: () -> String?,
    private val appendTurn: suspend (conversationId: String, turn: ChatTurn) -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    /** \u8fb9\u8bf4\u8fb9\u5b58\u7528\u7684\u4f5c\u7528\u57df(\u8981\u6bd4\u901a\u8bdd\u957f\u5bff,\u88c5\u914d\u65b9\u7ed9\u5e94\u7528\u7ea7\u7684);null \u65f6\u53ea\u5728 [close] \u5199\u3002 */
    private val writeScope: CoroutineScope? = null,
    /** \u8fd9\u4e00\u901a\u7684\u7f16\u53f7,\u8bb0\u5728\u901a\u8bdd\u8bb0\u5f55\u548c\u6bcf\u4e00\u8f6e\u4e0a\u3002 */
    val callId: String = java.util.UUID.randomUUID().toString(),
    /** \u5199\u4e00\u6761\u901a\u8bdd\u8bb0\u5f55(\u540c\u7f16\u53f7\u7684\u66ff\u6362\u65e7\u7684)\u3002 */
    private val recordCall: suspend (conversationId: String, call: ConversationCall) -> Unit = { _, _ -> },
) {
    /** \u4e00\u8f6e\u95ee\u7b54:\u7528\u6237\u95ee\u7684\u3001\u52a9\u624b\u7b54\u7684(\u591a\u6bb5\u6309\u884c\u62fc)\u3001\u95ee\u7684\u65f6\u523b(\u6beb\u79d2)\u3001\u8fd9\u8f6e\u524d\u53f0\u6d3e\u51fa\u7684\u4efb\u52a1\u7f16\u53f7\u3002 */
    data class Turn(val question: String, val answer: String, val at: Long, val tasks: List<String> = emptyList())

    private val lock = Any()
    private val done = mutableListOf<Turn>()
    private var open: Turn? = null
    private var closed = false

    /** \u4ea4\u7ed9\u5199\u5165\u534f\u7a0b\u7684\u5df2\u8bf4\u5b8c\u7684\u8f6e\u6b21(\u5728 [done] \u91cc\u7684\u4e0b\u6807);\u5199\u5165\u534f\u7a0b\u6309\u987a\u5e8f\u4e00\u6761\u6761\u5199\u3002 */
    private val queue = Channel<Pair<String, Int>>(Channel.UNLIMITED)
    private var writer: Job? = null

    /** [done] \u91cc\u524d\u8fd9\u4e48\u591a\u6761\u5df2\u7ecf\u5199\u8fc7(\u6216\u4e0d\u503c\u5f97\u5199\u3001\u5df2\u8df3\u8fc7);\u5199\u5165\u534f\u7a0b\u548c [close] \u90fd\u53ea\u5f80\u540e\u63a8\u3002 */
    @Volatile private var written = 0

    /** \u63a5\u901a\u7684\u65f6\u523b;\u6ca1\u63a5\u901a\u4e3a null\u3002 */
    private var connectedAt: Long? = null
    private var startWrite: Job? = null

    /** \u63a5\u901a\u4e86:\u8bb0\u4e0b\u63a5\u901a\u7684\u65f6\u523b(\u91cd\u8fde\u518d\u63a5\u901a\u4e0d\u6539),\u7ed9\u4f1a\u8bdd\u8bb0\u4e00\u6761\u8fd8\u6ca1\u7ed3\u675f\u7684\u901a\u8bdd\u3002 */
    fun onConnected(at: Long) {
        val record = synchronized(lock) {
            if (closed || connectedAt != null) return
            connectedAt = at
            ConversationCall(callId, at)
        }
        val id = conversationId() ?: return
        val scope = writeScope ?: return
        startWrite = scope.launch { withContext(NonCancellable) { recordCall(id, record) } }
    }

    /** \u7528\u6237\u8bf4\u4e86\u4e00\u6bb5\u5b8c\u6574\u7684\u8bdd:\u95ed\u5408\u4e0a\u4e00\u8f6e,\u5f00\u65b0\u4e00\u8f6e\u3002\u7a7a\u767d\u5ffd\u7565\u3002 */
    fun onUser(text: String) {
        if (text.isBlank()) return
        synchronized(lock) {
            if (closed) return
            open?.let {
                done += it
                handOver(done.lastIndex)
            }
            open = Turn(text.trim(), "", nowMillis())
        }
    }

    /** \u52a9\u624b\u8bf4\u4e86\u4e00\u6bb5\u8bdd:\u5e76\u8fdb\u5f53\u8f6e\u7684\u7b54;\u7528\u6237\u8fd8\u6ca1\u5f00\u53e3(\u5982\u95ee\u5019\u8bed)\u5c31\u805a\u6210\u4e00\u6761\u7a7a\u95ee\u8f6e\u3002\u7a7a\u767d\u5ffd\u7565\u3002 */
    fun onAssistant(text: String) {
        if (text.isBlank()) return
        synchronized(lock) {
            if (closed) return
            val current = open
            open = if (current == null) Turn("", text.trim(), nowMillis())
            else current.copy(answer = if (current.answer.isEmpty()) text.trim() else current.answer + "\n" + text.trim())
        }
    }

    /** \u8fd9\u4e00\u8f6e\u524d\u53f0\u6d3e\u51fa\u4e86\u4e00\u4ef6\u4efb\u52a1:\u8bb0\u5728\u5f53\u8f6e\u4e0a,\u5199\u56de\u540e\u4f1a\u8bdd\u91cd\u5f00\u65f6\u80fd\u63a5\u56de\u5b83\u3002\u6ca1\u6709\u5f53\u8f6e\u65f6\u5ffd\u7565\u3002 */
    fun onTask(taskId: String) {
        synchronized(lock) {
            if (closed) return
            val current = open ?: return
            if (taskId !in current.tasks) open = current.copy(tasks = current.tasks + taskId)
        }
    }

    /** \u8bf4\u5b8c\u7684\u4e00\u8f6e\u4ea4\u7ed9\u5199\u5165\u534f\u7a0b(\u5728\u9501\u91cc\u8c03);\u6ca1\u6709\u5199\u5165\u4f5c\u7528\u57df\u6216\u6ca1\u6709\u53d1\u8d77\u4f1a\u8bdd\u65f6\u7559\u5230 [close]\u3002 */
    private fun handOver(index: Int) {
        val scope = writeScope ?: return
        val id = conversationId() ?: return
        if (writer == null) {
            writer = scope.launch {
                for ((conversation, i) in queue) {
                    val turn = synchronized(lock) { done[i] }
                    if (worthWriting(turn)) withContext(NonCancellable) { appendTurn(conversation, chatTurn(turn)) }
                    written = i + 1
                }
            }
        }
        queue.trySend(id to index)
    }

    /** \u622a\u81f3\u6b64\u523b\u7684\u5168\u90e8\u8f6e\u6b21,\u542b\u8fd8\u6ca1\u7b49\u6765\u56de\u7b54\u7684\u90a3\u4e00\u8f6e\u3002 */
    fun turns(): List<Turn> = synchronized(lock) { done + listOfNotNull(open) }

    /**
     * \u4f1a\u8bdd\u7ed3\u675f\u5199\u56de:\u628a\u6709\u95ee\u6709\u7b54\u7684\u8f6e\u6b21\u9010\u6761\u5199\u8fdb\u53d1\u8d77\u4f1a\u8bdd,\u53ea\u5199\u4e00\u6b21——
     * \u91cd\u590d\u7ed3\u675f\u4e0d\u518d\u5199;\u6536\u5c3e\u5728\u901a\u8bdd\u534f\u7a0b\u57df\u88ab\u53d6\u6d88\u65f6\u4e5f\u7167\u5e38\u5199\u5b8c(NonCancellable),
     * \u88c5\u914d\u65b9\u5728\u901a\u8bdd\u6536\u5c3e\u7684 finally \u91cc\u76f4\u63a5\u8c03\u5373\u53ef\u3002\u7a7a\u95ee\u8f6e(\u53ea\u6709\u52a9\u624b\u8bf4\u8fc7\u8bdd,\u5982\u7eaf\u95ee\u5019)\u4e0d\u5199;
     * \u6709\u95ee\u65e0\u7b54\u3001\u4e5f\u6ca1\u6d3e\u4efb\u52a1\u7684\u8f6e\u6b21(\u6ca1\u7b49\u6765\u56de\u7b54\u5c31\u6302\u4e86)\u4e5f\u4e0d\u5199——\u7a7a outcome \u7684\u804a\u5929\u6c14\u6ce1\u6ca1\u6709\u610f\u4e49;
     * \u6d3e\u4e86\u4efb\u52a1\u7684\u8f6e\u6b21\u7167\u5199,\u5e26\u4e0a\u4efb\u52a1\u7f16\u53f7\u3002
     */
    suspend fun close(endReason: String = ConversationCall.END_HANGUP) {
        val (writing, id) = synchronized(lock) {
            if (closed) return
            closed = true
            queue.close()
            writer to conversationId()
        }
        val endedAt = nowMillis()
        withContext(NonCancellable) {
            // \u5148\u7b49\u5199\u5165\u534f\u7a0b\u628a\u4ea4\u7ed9\u5b83\u7684\u5199\u5b8c(\u5b83\u88ab\u64a4\u4e86\u4e5f\u4e0d\u8981\u7d27:\u6ca1\u5199\u7684\u4e0b\u9762\u63a5\u7740\u5199),\u518d\u8865\u5176\u4f59\u7684
            writing?.join()
            if (id == null) return@withContext
            turns().drop(written).filter(::worthWriting).forEach { appendTurn(id, chatTurn(it)) }
            // \u63a5\u901a\u8fc7\u7684\u624d\u8bb0:\u5148\u7b49\u63a5\u901a\u90a3\u6761\u5199\u5b8c,\u518d\u8865\u4e0a\u7ed3\u675f
            val start = connectedAt ?: return@withContext
            startWrite?.join()
            recordCall(id, ConversationCall(callId, start, endedAt, endReason, spoke = turns().any(::worthWriting)))
        }
    }

    private fun worthWriting(turn: Turn) = turn.question.isNotBlank() && (turn.answer.isNotBlank() || turn.tasks.isNotEmpty())

    private fun chatTurn(turn: Turn) =
        ChatTurn(userText = turn.question, outcome = turn.answer, status = DeskTurn.STATUS, atMs = turn.at, deskTasks = turn.tasks, callId = callId)
}
