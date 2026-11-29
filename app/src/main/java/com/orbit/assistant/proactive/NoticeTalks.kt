package com.orbit.assistant.proactive

import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.core.agent.NoticeTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.proactive.NoticeHint
import com.orbit.assistant.core.proactive.NoticeHints
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * \u63d0\u9192\u5bf9\u8bdd:\u7528\u6237\u70b9\u5f00\u63d0\u9192\u65f6,Orbit \u628a\u6311\u51fa\u6765\u7684\u51e0\u6761\u901a\u77e5\u5199\u6210\u81ea\u5df1\u7684\u4e00\u6761\u6d88\u606f\u653e\u8fdb\u53bb(\u6d88\u606f\u600e\u4e48\u5199\u89c1
 * [com.orbit.assistant.core.proactive.NoticeTalk];\u90a3\u4e00\u8f6e\u600e\u4e48\u8ba4\u3001\u600e\u4e48\u5bf9\u5f85\u89c1 [NoticeTurn])\u3002
 *
 * - \u4e00\u5929\u4e00\u4e2a:\u5f53\u5929\u518d\u70b9\u5f00,\u63a5\u7740\u5199\u5728\u540c\u4e00\u4e2a\u5bf9\u8bdd\u91cc;\u8fc7\u4e86\u4e00\u5929\u3001\u6216\u90a3\u4e2a\u5bf9\u8bdd\u88ab\u7528\u6237\u5220\u4e86,\u5c31\u65b0\u5f00\u4e00\u4e2a\u3002
 *   \u300c\u4eca\u5929\u662f\u54ea\u4e00\u4e2a\u300d\u8bb0\u5728 [ProactivePrefs.hintTalk] \u91cc(\u53ea\u6709\u5bf9\u8bdd id \u548c\u65e5\u5b50)\u3002
 * - \u5199\u5b8c\u628a\u5b83\u8bbe\u6210\u300c\u7528\u6237\u6b64\u523b\u6240\u5728\u7684\u5bf9\u8bdd\u300d:\u60ac\u6d6e\u7a97\u7684\u5361\u7247\u63a5\u7740\u5b83,\u7528\u6237\u5728\u5361\u7247\u91cc\u56de\u4e00\u53e5,\u4efb\u52a1\u5c31\u5728\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u8dd1;
 *   \u56de\u5230 Orbit \u91cc\u770b\u5230\u7684\u4e5f\u662f\u540c\u4e00\u4e2a\u5bf9\u8bdd,\u53ef\u4ee5\u63a5\u7740\u8bf4\u3002
 * - \u901a\u77e5\u7684\u6807\u9898\u548c\u6b63\u6587\u5230\u8fd9\u4e00\u523b\u624d\u843d\u76d8(\u5bf9\u8bdd\u6587\u4ef6,\u548c\u522b\u7684\u5bf9\u8bdd\u4e00\u6837\u4e0d\u52a0\u5bc6):\u6ca1\u70b9\u5f00\u7684\u63d0\u9192\u4e0d\u5199\u3002
 */
class NoticeTalks(
    private val store: ConversationStore,
    private val prefs: ProactivePrefs,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * \u8981\u5199\u7684\u90a3\u6761\u6d88\u606f,\u548c\u65b0\u5f00\u5bf9\u8bdd\u65f6\u7528\u7684\u6807\u9898\u3002[shown] \u662f\u6d88\u606f\u91cc\u771f\u5217\u51fa\u6765\u7684\u6761\u6570(\u4ea4\u7ed9\u5b83\u7684\u90a3\u51e0\u6761\u91cc\u7684\u524d\u51e0\u6761):
     * \u53ea\u6709\u8fd9\u51e0\u6761\u8bb0\u4e3a\u770b\u8fc7\u3002\u4e00\u6761\u6d88\u606f\u5217\u4e0d\u4e0b\u7684\u4e0d\u80fd\u8ddf\u7740\u7b97\u770b\u8fc7——\u7528\u6237\u6ca1\u89c1\u5230\u5b83\u4eec,\u63d0\u9192\u7684\u6570\u5b57\u5374\u6e05\u96f6\u4e86,\u5c31\u518d\u4e5f\u770b\u4e0d\u5230\u4e86\u3002
     */
    class Draft(val message: String, val title: String, val shown: Int)

    private val lock = Mutex()

    /**
     * \u7528\u6237\u70b9\u5f00\u4e86\u63d0\u9192:\u628a [board] \u91cc\u8fd8\u6ca1\u770b\u7684\u51e0\u6761(\u65b0\u7684\u5728\u524d)\u4ea4\u7ed9 [draft] \u5199\u6210\u4e00\u6761\u6d88\u606f,\u653e\u8fdb\u4eca\u5929\u7684\u63d0\u9192\u5bf9\u8bdd,\u8fd9\u51e0\u6761\u8bb0\u4e3a\u770b\u8fc7\u3002
     * \u8fd4\u56de\u90a3\u4e2a\u5bf9\u8bdd\u7684 id\u3002[draft] \u7ed9 null(\u6ca1\u6709\u53ef\u5199\u7684):\u4ec0\u4e48\u90fd\u4e0d\u5199,\u8fd4\u56de\u4eca\u5929\u5df2\u6709\u7684\u63d0\u9192\u5bf9\u8bdd(\u6ca1\u6709\u4e3a null)\u3002
     *
     * \u4e00\u6b21\u53ea\u505a\u4e00\u4e2a:\u8fde\u70b9\u4e24\u4e0b\u3001\u4e24\u4e2a\u5165\u53e3\u540c\u65f6\u70b9,\u540e\u4e00\u4e2a\u8981\u7b49\u524d\u4e00\u4e2a\u5199\u5b8c\u3001\u8bb0\u4e3a\u770b\u8fc7,\u6240\u4ee5\u540c\u6837\u51e0\u6761\u4e0d\u4f1a\u5199\u4e24\u904d\u3002
     * \u53ea\u628a\u6d88\u606f\u91cc\u5217\u51fa\u6765\u7684\u90a3\u51e0\u6761\u8bb0\u4e3a\u770b\u8fc7([Draft.shown];\u5199\u7684\u8fc7\u7a0b\u4e2d\u65b0\u6765\u7684\u3001\u4e00\u6761\u6d88\u606f\u5217\u4e0d\u4e0b\u7684\u90fd\u4e0d\u7b97——\u518d\u70b9\u4e00\u6b21\u63a5\u7740\u5217)\u3002
     * \u5199\u5bf9\u8bdd\u6587\u4ef6\u5728 [io] \u4e0a;\u5199\u4e0d\u8fdb\u53bb\u7167\u5e38\u629b\u51fa,\u90a3\u51e0\u6761\u4e0d\u7b97\u770b\u8fc7\u3002
     */
    suspend fun open(board: NoticeHints, nowMs: Long, draft: (List<NoticeHint>) -> Draft?): String? = lock.withLock {
        val fresh = board.state.value.list.filter { !it.seen }
        var shown = 0
        withContext(io) {
            val d = draft(fresh) ?: return@withContext today(nowMs)
            post(d.message, d.title, nowMs).also { shown = d.shown.coerceIn(0, fresh.size) }
        }.also { board.markSeen(fresh.take(shown)) }
    }

    /** \u4eca\u5929\u7684\u63d0\u9192\u5bf9\u8bdd;\u6ca1\u5f00\u8fc7\u3001\u5df2\u7ecf\u662f\u6628\u5929\u7684\u3001\u88ab\u5220\u4e86\u7684\u4e3a null\u3002 */
    @Synchronized fun today(nowMs: Long): String? =
        prefs.hintTalk?.takeIf { (id, day) -> day == dayOf(nowMs) && store.turns(id).isNotEmpty() }?.first

    /**
     * \u628a [message] \u5199\u6210\u63d0\u9192\u5bf9\u8bdd\u91cc Orbit \u7684\u4e00\u8f6e(\u6ca1\u6709\u7528\u6237\u7684\u8bdd),\u5e76\u628a\u8fd9\u4e2a\u5bf9\u8bdd\u8bbe\u4e3a\u5f53\u524d\u5bf9\u8bdd;[title] \u53ea\u5728\u65b0\u5f00\u5bf9\u8bdd\u65f6\u7528\u3002
     * \u8fd4\u56de\u5bf9\u8bdd id\u3002\u5199\u4e0d\u8fdb\u53bb\u7167\u5e38\u629b\u51fa,\u7531\u8c03\u7528\u65b9\u51b3\u5b9a(\u90a3\u51e0\u6761\u63d0\u9192\u56e0\u6b64\u4e0d\u7b97\u770b\u8fc7)\u3002
     */
    @Synchronized fun post(message: String, title: String, nowMs: Long): String {
        val existing = today(nowMs)
        val id = existing ?: store.newConversation()
        store.append(id, Turn("", message, "succeeded", runId = NoticeTurn.RUN_PREFIX + newId()))
        if (existing == null) {
            // \u7b2c\u4e00\u8f6e\u6ca1\u6709\u7528\u6237\u7684\u8bdd,\u8d77\u4e0d\u51fa\u6807\u9898(\u81ea\u52a8\u8d77\u540d\u4e5f\u53ea\u770b\u8fd8\u6ca1\u6709\u8f6e\u6b21\u7684\u5bf9\u8bdd):\u81ea\u5df1\u5199\u4e00\u4e2a
            store.setTitle(id, title)
            prefs.hintTalk = id to dayOf(nowMs)
        }
        store.setCurrent(CurrentChat.Open(id))
        return id
    }

    private fun dayOf(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate().toEpochDay()
}
