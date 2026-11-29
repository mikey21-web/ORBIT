package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.core.screen.user.UserScreenMessage
import com.orbit.assistant.chat.ui.AttachmentMessage
import com.orbit.assistant.chat.ui.ChatTarget
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/**
 * \u4e00\u6761\u547d\u4e2d\u3002[inTitle] \u8868\u793a\u6807\u9898\u91cc\u6709\u8bcd;\u7247\u6bb5\u53d6\u81ea\u6b63\u6587,\u6ca1\u6709\u5408\u9002\u7684\u6b63\u6587\u7247\u6bb5\u65f6\u4e3a null\u3002
 * [target] \u662f\u6b63\u6587\u547d\u4e2d\u6240\u5728\u7684\u804a\u5929\u6d88\u606f;\u53ea\u6709\u6807\u9898\u547d\u4e2d\u65f6\u4e3a null\u3002
 */
data class ConversationHit(
    val id: String,
    val inTitle: Boolean,
    val snippet: String?,
    val score: Int,
    val target: ChatTarget? = null,
)

/** \u4e00\u6b21\u6b63\u6587\u641c\u7d22\u7684\u7ed3\u679c;[truncated] \u4e3a\u771f\u8868\u793a\u8fd8\u6709\u66f4\u591a\u547d\u4e2d\u6ca1\u8fd4\u56de\u3002 */
data class SearchResult(val hits: List<ConversationHit>, val truncated: Boolean = false)

/**
 * \u4fa7\u680f\u641c\u7d22:\u67e5\u5bf9\u8bdd\u6807\u9898\u548c\u5bf9\u8bdd\u91cc\u770b\u5f97\u89c1\u7684\u6587\u5b57(\u7528\u6237\u7684\u8bdd\u548c\u63d2\u8bdd\u6309\u6c14\u6ce1\u4e0a\u663e\u793a\u7684\u53d6,\u89c1 [shown];\u52a9\u624b\u7684\u56de\u7b54)\u3002
 *
 * \u6b63\u6587\u6309\u5bf9\u8bdd\u6587\u4ef6\u7684\u4fee\u6539\u65f6\u95f4\u7f13\u5b58:\u6587\u4ef6\u6ca1\u53d8\u5c31\u4e0d\u518d\u89e3\u6790\u3002\u8bfb\u6587\u4ef6\u8d70 [turnsOf](\u5c31\u662f [ConversationStore] \u7684\u89e3\u6790),
 * \u4e0d\u62ff store \u7684\u9501,\u540e\u53f0\u4efb\u52a1\u6536\u5c3e\u5f80\u5bf9\u8bdd\u91cc\u8865\u5199\u65f6\u4e0d\u4f1a\u88ab\u641c\u7d22\u6321\u4f4f\u3002
 */
class ConversationSearch(
    private val fileOf: (String) -> File,
    private val turnsOf: (File) -> List<Turn>?,
) {
    /** \u7f13\u5b58\u7684\u4e00\u6761\u6b63\u6587\u3002[updatedAt] \u662f [ConversationSummary.updatedAt],\u53d8\u4e86\u5c31\u91cd\u8bfb\u3002 */
    private data class Entry(val updatedAt: Long, val body: Body)

    /** \u4e00\u6bb5\u770b\u5f97\u89c1\u7684\u6587\u5b57,\u4ee5\u53ca\u5b83\u5728\u804a\u5929\u9875\u91cc\u5bf9\u5e94\u7684\u6d88\u606f\u3002 */
    private data class Segment(val text: String, val target: ChatTarget)

    /** \u4e00\u4e2a\u5bf9\u8bdd\u91cc\u770b\u5f97\u89c1\u7684\u6587\u5b57,\u6309\u51fa\u73b0\u987a\u5e8f;\u7247\u6bb5\u4ece\u5176\u4e2d\u4e00\u6bb5\u91cc\u53d6\u3002 */
    private data class Body(val segments: List<Segment>, val firstUser: String?)

    private val lock = Any()
    private val cache = HashMap<String, Entry>()

    /**
     * \u53ea\u67e5\u6807\u9898(\u7eaf\u5185\u5b58),\u8f93\u5165\u65f6\u7acb\u523b\u663e\u793a\u3002\u6240\u6709\u8bcd\u90fd\u5728\u6807\u9898\u91cc\u624d\u7b97\u547d\u4e2d;
     * \u6709\u4e00\u4e2a\u8bcd\u53ea\u5728\u6b63\u6587\u91cc\u4e5f\u5148\u4e0d\u663e\u793a,\u7b49 [search] \u626b\u5b8c\u6b63\u6587\u518d\u8bf4\u3002
     */
    fun titleMatches(query: String, candidates: List<ConversationSummary>): List<ConversationHit> {
        val terms = termsOf(query)
        if (terms.isEmpty()) return emptyList()
        val hits = candidates.mapNotNull { c ->
            val inTitle = terms.map { c.title.contains(it, ignoreCase = true) }
            if (inTitle.any { !it }) return@mapNotNull null
            ConversationHit(
                c.id, inTitle = true, snippet = null,
                score = score(titleAll = true, bodyAll = false, titleCount = terms.size, titlePrefix = prefix(c.title, terms.first())),
            )
        }
        return ranked(hits, candidates).take(MAX_HITS)
    }

    /** \u67e5\u6807\u9898\u548c\u6b63\u6587\u3002\u5728 IO \u7ebf\u7a0b\u8c03\u7528;\u8bfb\u5b8c\u6bcf\u4e2a\u5bf9\u8bdd\u68c0\u67e5\u4e00\u6b21\u53d6\u6d88,\u8f93\u5165\u53d8\u4e86\u5c31\u65e9\u70b9\u505c\u3002 */
    suspend fun search(query: String, candidates: List<ConversationSummary>): SearchResult {
        val terms = termsOf(query)
        if (terms.isEmpty()) return SearchResult(emptyList())
        val hits = ArrayList<ConversationHit>(candidates.size)
        val alive = HashSet<String>(candidates.size)
        for (c in candidates) {
            currentCoroutineContext().ensureActive()
            alive += c.id
            val body = if (c.updatedAt == 0L) Body(emptyList(), null) else body(c)
            val inTitle = terms.map { c.title.contains(it, ignoreCase = true) }
            val inBody = terms.map { t -> body.segments.any { it.text.contains(t, ignoreCase = true) } }
            // \u6bcf\u4e2a\u8bcd\u81f3\u5c11\u51fa\u73b0\u5728\u6807\u9898\u6216\u6b63\u6587\u7684\u4e00\u5904
            if (inTitle.indices.any { !inTitle[it] && !inBody[it] }) continue
            val titleAll = inTitle.all { it }
            val best = bestSegment(body.segments, terms)
            // \u6807\u9898\u5c31\u662f\u7b2c\u4e00\u53e5\u8bdd(\u6216\u53ea\u53d1\u4e86\u4e00\u4e2a\u6587\u4ef6\u65f6\u5c31\u662f\u6587\u4ef6\u540d)\u3001\u800c\u4e14\u6807\u9898\u5df2\u7ecf\u547d\u4e2d\u65f6,\u4e0d\u518d\u628a\u540c\u4e00\u53e5\u8bdd\u5f53\u7247\u6bb5\u91cd\u590d\u4e00\u904d
            val snippet = best?.takeIf { !(titleAll && (it.text == body.firstUser || it.text == c.title)) }?.let(::window)
            hits += ConversationHit(
                c.id, inTitle = inTitle.any { it }, snippet = snippet,
                score = score(titleAll, inBody.all { it }, inTitle.count { it }, prefix(c.title, terms.first())),
                target = best?.target,
            )
        }
        synchronized(lock) { cache.keys.retainAll(alive) }
        val sorted = ranked(hits, candidates)
        return SearchResult(sorted.take(MAX_HITS), truncated = sorted.size > MAX_HITS)
    }

    /** \u6e05\u7a7a\u6b63\u6587\u7f13\u5b58;\u4fa7\u680f\u5173\u6389\u65f6\u8c03\u7528,\u514d\u5f97\u4e00\u6b21\u641c\u7d22\u8fc7\u540e\u4e00\u76f4\u5360\u7740\u6240\u6709\u5bf9\u8bdd\u7684\u6b63\u6587\u3002 */
    fun clear() {
        synchronized(lock) { cache.clear() }
    }

    private fun body(c: ConversationSummary): Body {
        val cached = synchronized(lock) { cache[c.id] }
        if (cached != null && cached.updatedAt == c.updatedAt) return cached.body
        val turns = runCatching { turnsOf(fileOf(c.id)) }.getOrNull().orEmpty()
        val segments = ArrayList<Segment>()
        turns.forEachIndexed { index, turn -> segments += visibleText(turn, index) }
        // \u53ea\u770b\u7b2c\u4e00\u8f6e:\u7b2c\u4e00\u53e5\u53ea\u53d1\u4e86\u9644\u4ef6\u3001\u5c4f\u5e55\u65f6\u5b83\u6253\u7684\u5b57\u662f\u7a7a\u7684,\u4e0d\u62ff\u540e\u9762\u4e00\u8f6e\u7684\u8bdd\u9876\u4e0a
        val firstUser = turns.firstOrNull()?.let { shown(it.userText).first() }?.takeIf(String::isNotBlank)
        val body = Body(segments, firstUser)
        synchronized(lock) { cache[c.id] = Entry(c.updatedAt, body) }
        return body
    }

    /**
     * \u4e00\u8f6e\u91cc\u7528\u6237\u548c\u52a9\u624b\u770b\u5f97\u89c1\u7684\u5b57;\u540c\u4e00\u8f6e\u91cc\u91cd\u590d\u7684\u53ea\u7559\u4e00\u4efd\u3002\u7528\u6237\u7684\u8bdd\u548c\u63d2\u8bdd\u6309 [shown] \u53d6;
     * [Turn.result] \u662f\u5224\u51fa\u7684\u7ed3\u5c40\u4ee3\u7801(done\u3001partial…),\u5bf9\u8bdd\u9875\u4e0d\u663e\u793a,\u4e0d\u62ff\u6765\u641c\u3002
     */
    private fun visibleText(t: Turn, turnIndex: Int): List<Segment> = buildList {
        fun put(s: String?, target: ChatTarget) {
            s?.takeIf(String::isNotBlank)?.let { add(Segment(it, target)) }
        }
        shown(t.userText).forEach { put(it, ChatTarget.Message(turnIndex, null)) }
        t.steers.forEachIndexed { index, steer ->
            shown(steer).forEach { put(it, ChatTarget.Message(turnIndex, index)) }
        }
        t.finishedReplies.forEachIndexed { index, reply ->
            put(reply, ChatTarget.Reply(turnIndex, index, interrupted = false))
        }
        t.interruptedReplies.forEachIndexed { index, reply ->
            put(reply, ChatTarget.Reply(turnIndex, index, interrupted = true))
        }
        put(t.outcome, ChatTarget.Status(turnIndex))
        put(t.note, ChatTarget.Status(turnIndex))
    }.distinctBy { it.text }

    /**
     * \u7528\u6237\u7684\u4e00\u53e5\u8bdd(\u5f00\u5c40\u7684\u8bdd\u3001\u63d2\u8bdd)\u5728\u6c14\u6ce1\u4e0a\u663e\u793a\u51fa\u6765\u7684\u5b57,\u62c6\u6cd5\u548c\u6c14\u6ce1\u4e00\u6837:\u7f51\u9875\u663e\u793a\u7f51\u7ad9\u548c\u9009\u4e2d\u7684\u5b57,\u5f15\u7528\u663e\u793a\u5f15\u7684\u90a3\u6bb5,
     * \u6587\u4ef6\u5361\u7247\u663e\u793a\u6587\u4ef6\u540d(\u7167\u7247\u53ea\u663e\u793a\u56fe),\u5c4f\u5e55\u663e\u793a\u622a\u56fe\u3002\u9875\u9762\u8bf4\u660e\u90a3\u51e0\u884c\u3001\u5f15\u7528\u7684\u5934\u3001\u9644\u4ef6\u884c\u91cc\u7684\u8def\u5f84\u3001\u5c4f\u5e55\u90a3\u4e00\u884c\u4e0d\u663e\u793a,
     * \u4e0d\u62ff\u6765\u641c(\u4fa7\u680f\u6807\u9898\u4e5f\u662f\u53bb\u6389\u8fd9\u4e9b\u518d\u6bd4\u7684);\u6587\u4ef6\u5927\u5c0f\u5361\u7247\u4e0a\u6709,\u4e5f\u4e0d\u62ff\u6765\u641c,\u514d\u5f97\u641c\u300cKB\u300d\u547d\u4e2d\u6bcf\u4e2a\u5e26\u9644\u4ef6\u7684\u5bf9\u8bdd\u3002
     * \u7b2c\u4e00\u9879\u662f\u7528\u6237\u8fd9\u6b21\u6253\u7684\u5b57,\u53ef\u80fd\u662f\u7a7a\u4e32\u3002
     */
    private fun shown(text: String): List<String> {
        val paged = AttachedPage.parse(text)
        val quoted = QuoteMessage.parse(paged.words)
        val attached = AttachmentLines.parse(quoted.words)
        val words = UserScreenMessage.parse(attached.words).words
        val page = paged.page
        val files = attached.files.map { (path, _) -> path.substringAfterLast('/') }.filterNot(AttachmentMessage::isPhoto)
        return listOf(words) + listOfNotNull(page?.let { WebUrlPolicy.host(it.url) ?: it.url }, page?.selection, quoted.quote?.text) + files
    }

    /** \u547d\u4e2d\u8bcd\u6700\u591a\u7684\u4e00\u6bb5;\u4e00\u6837\u591a\u65f6\u53d6\u547d\u4e2d\u4f4d\u7f6e\u9760\u524d\u7684\u3002 */
    private data class Best(val text: String, val target: ChatTarget, val index: Int, val length: Int)

    private fun bestSegment(segments: List<Segment>, terms: List<String>): Best? {
        var best: Best? = null
        var bestCount = 0
        for (seg in segments) {
            var count = 0
            var first = -1
            var firstLength = 0
            for (term in terms) {
                val i = seg.text.indexOf(term, ignoreCase = true)
                if (i < 0) continue
                count++
                if (first < 0 || i < first) {
                    first = i
                    firstLength = term.length
                }
            }
            if (count == 0) continue
            if (count > bestCount || (count == bestCount && (best == null || first < best.index))) {
                best = Best(seg.text, seg.target, first, firstLength)
                bestCount = count
            }
        }
        return best
    }

    /** \u547d\u4e2d\u5904\u524d\u540e\u5404\u7559\u4e00\u6bb5,\u6362\u884c\u538b\u6210\u7a7a\u683c;\u622a\u65ad\u5904\u52a0\u7701\u7565\u53f7\u3002 */
    private fun window(best: Best): String {
        val text = best.text
        val start = (best.index - SNIPPET_BEFORE).coerceAtLeast(0)
        val end = (best.index + best.length + SNIPPET_AFTER).coerceAtMost(text.length)
        val head = if (start > 0) "…" else ""
        val tail = if (end < text.length) "…" else ""
        val piece = text.substring(safeStart(text, start), safeEnd(text, end)).replace(SPACE, " ").trim()
        return head + piece + tail
    }

    /** \u522b\u628a emoji \u7684\u4ee3\u7406\u5bf9\u622a\u6210\u534a\u4e2a:\u8d77\u70b9\u843d\u5728\u4f4e\u4f4d\u4ee3\u7406\u4e0a\u65f6\u5f80\u524d\u632a\u4e00\u4f4d\u3002 */
    private fun safeStart(text: String, index: Int): Int {
        var i = index.coerceIn(0, text.length)
        if (i in 1 until text.length && Character.isLowSurrogate(text[i]) && Character.isHighSurrogate(text[i - 1])) i--
        return i
    }

    /** \u7ec8\u70b9\u843d\u5728\u4f4e\u4f4d\u4ee3\u7406\u4e0a\u65f6\u5f80\u540e\u632a\u4e00\u4f4d,\u628a\u8fd9\u4e00\u5bf9\u7559\u5168\u3002 */
    private fun safeEnd(text: String, index: Int): Int {
        var i = index.coerceIn(0, text.length)
        if (i in 1 until text.length && Character.isLowSurrogate(text[i]) && Character.isHighSurrogate(text[i - 1])) i++
        return i
    }

    private fun score(titleAll: Boolean, bodyAll: Boolean, titleCount: Int, titlePrefix: Boolean): Int =
        (if (titleAll) 100 else if (titleCount > 0) 40 else 0) +
            (if (bodyAll) 30 else 0) +
            titleCount * 5 +
            (if (titlePrefix) 15 else 0)

    private fun prefix(title: String, term: String): Boolean = title.startsWith(term, ignoreCase = true)

    /** \u5206\u9ad8\u7684\u5728\u524d;\u540c\u5206\u65f6\u7f6e\u9876\u7684\u5728\u524d,\u518d\u6309\u6700\u8fd1\u6539\u8fc7\u7684\u6392\u3002 */
    private fun ranked(hits: List<ConversationHit>, candidates: List<ConversationSummary>): List<ConversationHit> {
        val byId = candidates.associateBy { it.id }
        return hits.sortedWith(
            compareByDescending<ConversationHit> { it.score }
                .thenByDescending { byId[it.id]?.pinnedAt != null }
                .thenByDescending { byId[it.id]?.updatedAt ?: 0L }
                .thenBy { it.id },
        )
    }

    companion object {
        /** \u4e00\u6b21\u6700\u591a\u8fd4\u56de\u591a\u5c11\u6761;\u518d\u591a\u5c31\u53ea\u663e\u793a\u524d\u8fd9\u4e48\u591a\u3002 */
        const val MAX_HITS = 100

        private const val MAX_TERMS = 8
        private const val SNIPPET_BEFORE = 24
        private const val SNIPPET_AFTER = 48
        // Java \u7684 \s \u53ea\u8ba4 ASCII \u7a7a\u767d,\u4e2d\u6587\u8f93\u5165\u6cd5\u7684\u5168\u89d2\u7a7a\u683c\u548c\u7c98\u8d34\u6765\u7684 NBSP \u4e5f\u8981\u7b97\u5206\u9694
        private val SPACE = Regex("[\\s\\u3000\\u00A0]+")

        /** \u67e5\u8be2\u5207\u6210\u5173\u952e\u8bcd:\u7a7a\u767d\u5206\u9694,\u7a7a\u7684\u548c\u91cd\u590d\u7684\u4e0d\u7b97,\u6700\u591a 8 \u4e2a\u3002 */
        fun termsOf(query: String): List<String> =
            query.trim().split(SPACE).filter(String::isNotEmpty).distinct().take(MAX_TERMS)
    }
}
