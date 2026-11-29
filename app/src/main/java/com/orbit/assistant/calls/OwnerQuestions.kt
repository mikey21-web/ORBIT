package com.orbit.assistant.calls

import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.frontdesk.DeskNotifier
import java.util.UUID

/**
 * \u7535\u8bdd\u91cc\u8fd8\u6ca1\u56de\u7684\u8bf7\u793a,\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd:\u95ee\u9898\u5199\u8fdb\u8fd9\u901a\u7535\u8bdd\u6240\u5c5e\u7684\u4f1a\u8bdd(\u6709\u7684\u8bdd),\u4e3b\u4eba\u5728\u4f1a\u8bdd\u91cc\u4e0b\u4e00\u53e5\u8bdd\u3001\u6216\u5728\u901a\u77e5\u91cc\u56de\u590d,
 * \u5148\u5230\u7684\u7b97\u6570,\u95ee\u9898\u968f\u5373\u6e05\u6389\u3002\u56de\u7b54\u4e5f\u8bb0\u8fdb\u4f1a\u8bdd,\u7559\u4e2a\u5e95\u3002\u6ca1\u6709\u6240\u5c5e\u4f1a\u8bdd\u7684\u7535\u8bdd\u53ea\u80fd\u4ece\u901a\u77e5\u91cc\u56de\u3002
 * \u5199\u4f1a\u8bdd\u7528\u524d\u53f0\u515c\u5e95\u5199\u56de\u7684\u90a3\u79cd\u4e00\u884c([DeskNotifier.STATUS]),\u5728\u4f1a\u8bdd\u91cc\u5c31\u662f\u4e00\u53e5\u6b63\u5e38\u7684\u56de\u8bdd\u3002
 */
class OwnerQuestions(
    private val write: (conversationId: String, turn: Turn) -> Unit,
    private val askedLine: (question: String, notified: Boolean) -> String,
    private val answeredLine: () -> String,
    private val withdrawnLine: () -> String,
) {
    class Handle(val token: String, val conversationId: String?, val question: String)

    private class Entry(val handle: Handle, val onAnswer: (String) -> Unit)

    private val open = LinkedHashMap<String, Entry>()

    /** \u767b\u8bb0\u4e00\u4e2a\u95ee\u9898;[notified] \u4e3a false \u8868\u793a\u901a\u77e5\u53d1\u4e0d\u51fa\u53bb,\u4f1a\u8bdd\u91cc\u90a3\u4e00\u884c\u987a\u5e26\u63d0\u9192\u53bb\u6253\u5f00\u3002 */
    fun open(conversationId: String?, question: String, notified: Boolean, onAnswer: (String) -> Unit): Handle {
        val handle = Handle(UUID.randomUUID().toString(), conversationId, question)
        synchronized(open) { open[handle.token] = Entry(handle, onAnswer) }
        conversationId?.let { write(it, Turn(userText = "", outcome = askedLine(question, notified), status = DeskNotifier.STATUS)) }
        return handle
    }

    /** \u8fd8\u6ca1\u56de\u7684\u90a3\u4e2a\u95ee\u9898;\u5df2\u56de\u6216\u5df2\u64a4\u4e3a null\u3002 */
    fun question(token: String): String? = synchronized(open) { open[token]?.handle?.question }

    /** \u901a\u77e5\u91cc\u56de\u7684;\u5bf9\u4e0d\u4e0a(\u5df2\u56de\u3001\u5df2\u64a4)\u6216\u7a7a\u56de\u590d\u8fd4\u56de false\u3002 */
    fun answer(token: String, text: String): Boolean {
        val reply = text.trim().takeIf { it.isNotEmpty() } ?: return false
        val entry = synchronized(open) { open.remove(token) } ?: return false
        deliver(entry, reply)
        return true
    }

    /** \u4f1a\u8bdd [conversationId] \u91cc\u7528\u6237\u53d1\u4e86\u4e00\u53e5:\u90a3\u91cc\u6709\u5728\u7b49\u7684\u95ee\u9898\u5c31\u7b97\u56de\u7b54(\u6700\u8fd1\u95ee\u7684\u90a3\u4e2a),\u8fd4\u56de true;\u5426\u5219 false,\u7167\u5e38\u5904\u7406\u3002 */
    fun answerIn(conversationId: String, text: String): Boolean {
        val reply = text.trim().takeIf { it.isNotEmpty() } ?: return false
        val entry = synchronized(open) {
            open.values.lastOrNull { it.handle.conversationId == conversationId }?.also { open.remove(it.handle.token) }
        } ?: return false
        deliver(entry, reply)
        return true
    }

    /** \u6084\u6084\u64a4\u6389(\u6362\u6210\u65b0\u95ee\u7684\u4e00\u53e5\u65f6\u7528:\u65b0\u95ee\u9898\u90a3\u4e00\u884c\u5df2\u7ecf\u5199\u8fdb\u4f1a\u8bdd)\u3002 */
    fun cancel(token: String) {
        synchronized(open) { open.remove(token) }
    }

    /**
     * \u7535\u8bdd\u6302\u4e86\u3001\u95ee\u9898\u8fd8\u6ca1\u56de:\u64a4\u6389,\u5e76\u5728\u6240\u5c5e\u4f1a\u8bdd\u91cc\u8865\u4e00\u884c\u300c\u5df2\u64a4\u56de\u300d,\u514d\u5f97\u4e3b\u4eba\u53bb\u56de\u4e00\u4e2a\u6ca1\u4eba\u7b49\u7684\u95ee\u9898,
     * \u8fdf\u5230\u7684\u8bdd\u4e5f\u6709\u4e0a\u4e0b\u6587(\u4e4b\u540e\u5728\u4f1a\u8bdd\u91cc\u6253\u7684\u5b57\u7167\u5e38\u4ea4\u7ed9\u524d\u53f0)\u3002\u5df2\u56de\u3001\u5df2\u64a4\u7684\u4e0d\u518d\u5199\u3002
     */
    fun withdraw(token: String) {
        val entry = synchronized(open) { open.remove(token) } ?: return
        entry.handle.conversationId?.let { write(it, Turn(userText = "", outcome = withdrawnLine(), status = DeskNotifier.STATUS)) }
    }

    private fun deliver(entry: Entry, reply: String) {
        entry.handle.conversationId?.let { write(it, Turn(userText = reply, outcome = answeredLine(), status = DeskNotifier.STATUS)) }
        entry.onAnswer(reply)
    }
}
