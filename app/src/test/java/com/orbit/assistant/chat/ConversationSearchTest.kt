package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.screen.user.UserScreenMessage
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.ChatTarget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ConversationSearchTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun summary(id: String, title: String, updatedAt: Long = 0L, pinnedAt: Long? = null) =
        ConversationSummary(id, title, updatedAt, pinnedAt)

    private fun hits(store: ConversationStore, query: String, candidates: List<ConversationSummary> = store.list()) =
        runBlocking { store.search.search(query, candidates) }

    private fun ids(store: ConversationStore, query: String) =
        hits(store, query).hits.map { it.id }

    @Test fun titleMatchesNeedsEveryTermInTitle() {
        val store = ConversationStore(tmp.newFolder())
        val all = listOf(summary("a", "\u676d\u5dde\u65c5\u884c\u8ba1\u5212"), summary("b", "\u676d\u5dde"), summary("c", "\u65c5\u884c"))
        assertEquals(listOf("a"), store.search.titleMatches("\u676d\u5dde \u8ba1\u5212", all).map { it.id })
        assertEquals(emptyList<String>(), store.search.titleMatches("\u676d\u5dde \u4f1a\u8bae", all).map { it.id })
    }

    @Test fun termsOfSplitsOnWhitespaceAndDropsBlanks() {
        assertEquals(listOf("\u676d\u5dde", "\u897f\u6e56"), ConversationSearch.termsOf("  \u676d\u5dde\t \u897f\u6e56  "))
        assertEquals(emptyList<String>(), ConversationSearch.termsOf("   "))
        assertEquals(8, ConversationSearch.termsOf((1..12).joinToString(" ")).size)
        // \u5168\u89d2\u7a7a\u683c\u548c NBSP \u4e5f\u7b97\u5206\u9694;\u91cd\u590d\u7684\u8bcd\u53ea\u7559\u4e00\u4e2a
        assertEquals(listOf("\u676d\u5dde", "\u897f\u6e56"), ConversationSearch.termsOf("\u676d\u5dde\u3000\u897f\u6e56"))
        assertEquals(listOf("a", "b"), ConversationSearch.termsOf("a\u00A0b"))
        assertEquals(listOf("foo", "bar"), ConversationSearch.termsOf("foo foo bar"))
    }

    @Test fun fullWidthSpaceAndNbspSeparateTerms() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u676d\u5dde \u897f\u6e56", "\u5f88\u597d", "succeeded"))
        assertEquals(listOf("a"), ids(store, "\u676d\u5dde\u3000\u897f\u6e56"))
        assertEquals(listOf("a"), ids(store, "\u676d\u5dde\u00A0\u897f\u6e56"))
    }

    /** \u7528\u6237\u7684\u8bdd\u53ea\u641c\u6c14\u6ce1\u4e0a\u663e\u793a\u7684\u90e8\u5206,\u548c\u4fa7\u680f\u6807\u9898\u4e00\u6837:\u9644\u4ef6\u884c\u3001\u7f51\u9875\u8bf4\u660e\u3001\u5f15\u7528\u7684\u5934\u3001\u5c4f\u5e55\u90a3\u4e00\u884c\u4e0d\u663e\u793a;\u5224\u51fa\u7684\u7ed3\u5c40\u4ee3\u7801\u4e5f\u4e0d\u641c\u3002 */
    @Test fun searchesOnlyWhatTheChatPageShows() {
        val store = ConversationStore(tmp.newFolder())
        val withFile = AttachmentLines.compose("\u770b\u770b\u8fd9\u4efd\u5408\u540c", listOf("/workspace/inbox/\u5408\u540c.pdf" to "2 KB"))
        val onPage = AttachedPage.compose(AttachedPage.Page("https://example.com/a", "\u67d0\u9875", "\u9009\u4e2d\u7684\u90a3\u6bb5"), "\u8fd9\u9875\u8bf4\u7684\u662f\u4ec0\u4e48")
        val quoting = QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, "\u660e\u5929\u4e0b\u5348\u6709\u96e8"), "\u90a3\u540e\u5929\u5462")
        store.append("a", Turn(withFile, "\u597d\u7684", "succeeded", result = "done"))
        store.append("b", Turn(onPage, "\u8bb2\u7684\u662f\u5929\u6c14", "succeeded"))
        store.append("c", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded", steers = listOf(quoting)))
        store.append("d", Turn(UserScreenMessage.compose("s1", "\u5c4f\u5e55\u4e0a\u8fd9\u4e2a\u6309\u94ae\u662f\u5e72\u561b\u7684"), "\u662f\u8bbe\u7f6e", "succeeded"))
        store.append("e", Turn(AttachmentLines.compose("", listOf("/workspace/inbox/IMG_0001.jpg" to "2 MB")), "\u6536\u5230", "succeeded"))
        store.setTitle("e", "\u7167\u7247")
        // \u5019\u9009\u7684\u6807\u9898\u548c\u4fa7\u680f\u4e00\u6837\u5148\u53bb\u6389\u9644\u4ef6\u884c\u3001\u7f51\u9875\u8bf4\u660e(ChatDrawer)
        val shown = store.list().map { it.copy(title = ChatCopy.plainTitle(it.title)) }
        fun found(q: String) = hits(store, q, shown).hits.map { it.id }
        for (q in listOf("workspace", "inbox", "KB", "\u9644\u4ef6", "done", "browser", "Title", "End of page", "Quoting", "https", "screen", "IMG", "jpg")) {
            assertEquals(q, emptyList<String>(), found(q))
        }
        // \u663e\u793a\u51fa\u6765\u7684\u7167\u6837\u641c\u5f97\u5230:\u8bdd\u3001\u6587\u4ef6\u540d\u3001\u7f51\u7ad9\u3001\u9009\u4e2d\u7684\u5b57\u3001\u5f15\u7684\u90a3\u6bb5
        assertEquals(listOf("a"), found("\u5408\u540c.pdf"))
        assertEquals(listOf("b"), found("example.com"))
        assertEquals(listOf("b"), found("\u9009\u4e2d\u7684\u90a3\u6bb5"))
        assertEquals(listOf("c"), found("\u660e\u5929\u4e0b\u5348\u6709\u96e8"))
        assertEquals(listOf("c"), found("\u540e\u5929"))
    }

    /** \u7b2c\u4e00\u53e5\u53ea\u53d1\u4e86\u9644\u4ef6\u65f6,\u6807\u9898\u662f\u8d77\u7684\u6216\u9644\u4ef6\u7684\u79f0\u547c,\u540e\u9762\u4e00\u8f6e\u7684\u8bdd\u547d\u4e2d\u65f6\u7167\u6837\u7ed9\u7247\u6bb5\u3002 */
    @Test fun aFirstMessageWithoutWordsDoesNotHideLaterSnippets() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn(AttachmentLines.compose("", listOf("/workspace/inbox/a.jpg" to "2 MB")), "\u6536\u5230", "succeeded"))
        store.append("a", Turn("\u7167\u7247\u91cc\u8fd9\u662f\u4ec0\u4e48\u82b1", "\u662f\u6708\u5b63", "succeeded"))
        store.setTitle("a", "\u7167\u7247")
        val hit = hits(store, "\u7167\u7247").hits.single()
        assertTrue(hit.inTitle)
        assertEquals("\u7167\u7247\u91cc\u8fd9\u662f\u4ec0\u4e48\u82b1", hit.snippet)

        // \u53ea\u53d1\u4e86\u4e00\u4e2a\u6587\u4ef6\u3001\u6807\u9898\u5c31\u662f\u6587\u4ef6\u540d\u65f6,\u4e0d\u518d\u628a\u6587\u4ef6\u540d\u5f53\u7247\u6bb5\u91cd\u590d\u4e00\u904d
        store.append("b", Turn(AttachmentLines.compose("", listOf("/workspace/inbox/\u5408\u540c.pdf" to "20 KB")), "\u6536\u5230", "succeeded"))
        store.setTitle("b", "\u5408\u540c.pdf")
        assertEquals(null, hits(store, "\u5408\u540c").hits.single().snippet)
    }

    @Test fun findsChineseBodyTextAcrossTurns() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u5e2e\u6211\u8ba2\u7968", "\u9a8c\u8bc1\u7801\u4e00\u76f4\u8fc7\u4e0d\u53bb", "failed"))
        store.append("b", Turn("\u67e5\u5929\u6c14", "\u660e\u5929\u6674", "succeeded"))

        val found = hits(store, "\u9a8c\u8bc1\u7801")
        assertEquals(listOf("a"), found.hits.map { it.id })
        assertFalse(found.hits.single().inTitle)
        assertNotNull(found.hits.single().snippet)
    }

    @Test fun searchesSteersAndAssistantAnswers() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u4e70\u7968", "\u5df2\u7ecf\u4e70\u597d", "succeeded", steers = listOf("\u6539\u6210\u9760\u7a97")))
        assertEquals(listOf("a"), ids(store, "\u9760\u7a97"))
        assertEquals(listOf("a"), ids(store, "\u4e70\u597d"))
    }

    @Test fun everyTermMustAppearButTheyMayBeInDifferentPlaces() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u67e5\u4e00\u4e0b\u676d\u5dde", "\u897f\u6e56\u4eba\u5f88\u591a", "succeeded"))
        store.append("b", Turn("\u67e5\u4e00\u4e0b\u676d\u5dde", "\u5929\u6c14\u4e0d\u9519", "succeeded"))
        assertEquals(listOf("a"), ids(store, "\u676d\u5dde \u897f\u6e56"))
        assertEquals(emptyList<String>(), ids(store, "\u676d\u5dde \u9ec4\u5c71"))
    }

    @Test fun ignoresCase() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("Book a FLIGHT", "Done", "succeeded"))
        assertEquals(listOf("a"), ids(store, "flight"))
        assertEquals(listOf("a"), ids(store, "FLIGHT"))
    }

    @Test fun ranksTitleHitsBeforeBodyHits() {
        val store = ConversationStore(tmp.newFolder())
        store.append("title", Turn("\u522b\u7684", "\u522b\u7684", "succeeded"))
        store.rename("title", "\u82f9\u679c")
        store.append("body", Turn("\u522b\u7684", "\u82f9\u679c", "succeeded"))
        store.rename("body", "\u9999\u8549")
        val all = store.list()
        val found = hits(store, "\u82f9\u679c", all)
        assertEquals("title", found.hits.first().id)
        assertTrue(found.hits.first().inTitle)
    }

    @Test fun newerWinsWhenScoresTie() {
        val store = ConversationStore(tmp.newFolder())
        store.append("old", Turn("\u95ee", "\u90fd\u63d0\u5230\u8461\u8404", "succeeded"))
        store.append("new", Turn("\u95ee", "\u90fd\u63d0\u5230\u8461\u8404", "succeeded"))
        val all = listOf(summary("old", "\u95ee", updatedAt = 1L), summary("new", "\u95ee", updatedAt = 2L))
        assertEquals(listOf("new", "old"), hits(store, "\u8461\u8404", all).hits.map { it.id })
    }

    @Test fun pinnedBreaksTies() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u95ee", "\u82f9\u679c", "succeeded"))
        store.append("b", Turn("\u95ee", "\u82f9\u679c", "succeeded"))
        val plain = summary("a", "\u95ee", updatedAt = 5L)
        val pinned = summary("b", "\u95ee", updatedAt = 5L, pinnedAt = 7L)
        assertEquals(listOf("b", "a"), hits(store, "\u82f9\u679c", listOf(plain, pinned)).hits.map { it.id })
    }

    @Test fun snippetKeepsContextAndMarksTruncation() {
        val store = ConversationStore(tmp.newFolder())
        val text = "\u5f00\u5934" + "\u4e2d".repeat(200) + "\u76ee\u6807\u8bcd" + "\u540e".repeat(200)
        store.append("a", Turn("\u95ee", text, "succeeded"))
        val snippet = hits(store, "\u76ee\u6807\u8bcd").hits.single().snippet.orEmpty()
        assertTrue(snippet.contains("\u76ee\u6807\u8bcd"))
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
    }

    @Test fun snippetDoesNotRepeatTheTitleWhenTitleIsTheFirstMessage() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u4e70\u725b\u5976", "\u597d\u7684", "succeeded"))
        store.rename("a", "\u4e70\u725b\u5976")
        assertNull(hits(store, "\u725b\u5976").hits.single().snippet)
    }

    @Test fun snippetDoesNotSplitEmoji() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u95ee", "😀".repeat(60) + "\u76ee\u6807\u8bcd", "succeeded"))
        val snippet = hits(store, "\u76ee\u6807\u8bcd").hits.single().snippet.orEmpty()
        assertFalse(hasLoneSurrogate(snippet))
    }

    @Test fun draftWithoutFileMatchesTitleOnly() {
        val store = ConversationStore(tmp.newFolder())
        val draft = summary("draft", "\u8fd8\u6ca1\u53d1\u51fa\u53bb\u7684\u8349\u7a3f", updatedAt = 0L)
        assertEquals(listOf("draft"), hits(store, "\u8349\u7a3f", listOf(draft)).hits.map { it.id })
        assertEquals(emptyList<String>(), hits(store, "\u6b63\u6587", listOf(draft)).hits.map { it.id })
    }

    @Test fun corruptFileDoesNotStopTitleSearch() {
        val dir = tmp.newFolder()
        File(dir, "a.json").writeText("{ not json")
        val store = ConversationStore(dir)
        val all = listOf(summary("a", "\u574f\u6389\u7684\u5bf9\u8bdd", updatedAt = 1L))
        assertEquals(listOf("a"), hits(store, "\u574f\u6389", all).hits.map { it.id })
        assertEquals(emptyList<String>(), hits(store, "\u6b63\u6587", all).hits.map { it.id })
    }

    @Test fun cacheReReadsOnlyWhenUpdatedAtChanges() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u65e7\u95ee\u9898", "\u65e7\u56de\u7b54", "succeeded"))
        val stale = summary("a", "\u65e7\u95ee\u9898", updatedAt = 1L)
        assertEquals(emptyList<String>(), hits(store, "\u65b0\u5185\u5bb9", listOf(stale)).hits.map { it.id })

        store.append("a", Turn("\u65b0\u5185\u5bb9", "\u65b0\u56de\u7b54", "succeeded"))
        // \u65f6\u95f4\u6ca1\u53d8\u5c31\u8fd8\u7528\u7f13\u5b58(\u7f13\u5b58\u952e\u662f\u5217\u8868\u91cc\u7684 updatedAt,\u4e0d\u662f\u6587\u4ef6\u672c\u8eab)
        assertEquals(emptyList<String>(), hits(store, "\u65b0\u5185\u5bb9", listOf(stale)).hits.map { it.id })
        val fresh = summary("a", "\u65e7\u95ee\u9898", updatedAt = 2L)
        assertEquals(listOf("a"), hits(store, "\u65b0\u5185\u5bb9", listOf(fresh)).hits.map { it.id })
    }

    @Test fun clearDropsCachedBodies() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u65e7\u95ee\u9898", "\u65e7\u56de\u7b54", "succeeded"))
        val stale = summary("a", "\u65e7\u95ee\u9898", updatedAt = 1L)
        assertEquals(emptyList<String>(), hits(store, "\u65b0\u5185\u5bb9", listOf(stale)).hits.map { it.id })

        store.append("a", Turn("\u65b0\u5185\u5bb9", "\u65b0\u56de\u7b54", "succeeded"))
        assertEquals(emptyList<String>(), hits(store, "\u65b0\u5185\u5bb9", listOf(stale)).hits.map { it.id })
        store.search.clear()
        assertEquals(listOf("a"), hits(store, "\u65b0\u5185\u5bb9", listOf(stale)).hits.map { it.id })
    }

    @Test fun emptyQueryMatchesNothing() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u95ee", "\u7b54", "succeeded"))
        assertTrue(hits(store, "   ").hits.isEmpty())
        assertTrue(store.search.titleMatches("   ", store.list()).isEmpty())
    }

    @Test fun bodyHitsCarryTheMessageTarget() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u4e70\u7968", "\u5df2\u7ecf\u4e70\u597d", "succeeded", steers = listOf("\u6539\u6210\u9760\u7a97")))
        assertEquals(ChatTarget.Message(0, null), hits(store, "\u4e70\u7968").hits.single().target)
        assertEquals(ChatTarget.Message(0, 0), hits(store, "\u9760\u7a97").hits.single().target)
        assertEquals(ChatTarget.Status(0), hits(store, "\u4e70\u597d").hits.single().target)
    }

    @Test fun replyHitsCarryTheSteerReplyTarget() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u4e70\u7968", "\u5b8c\u6210", "succeeded", steers = listOf("\u6539\u6210\u9760\u7a97"), finishedReplies = listOf("\u6b63\u5728\u6539")))
        store.append("b", Turn("\u9000\u7968", "\u5b8c\u6210", "succeeded", steers = listOf("\u7b97\u4e86"), interruptedReplies = listOf("\u88ab\u6253\u65ad\u7684\u8bdd")))
        assertEquals(ChatTarget.Reply(0, 0, interrupted = false), hits(store, "\u6b63\u5728\u6539").hits.single().target)
        assertEquals(ChatTarget.Reply(0, 0, interrupted = true), hits(store, "\u88ab\u6253\u65ad").hits.single().target)
    }

    @Test fun targetPointsAtTheTurnThatMatched() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u7b2c\u4e00\u8f6e", "\u56de\u7b54\u4e00", "succeeded"))
        store.append("a", Turn("\u7b2c\u4e8c\u8f6e", "\u56de\u7b54\u4e8c", "succeeded"))
        store.append("a", Turn("\u7b2c\u4e09\u8f6e", "\u56de\u7b54\u4e09", "succeeded"))
        assertEquals(ChatTarget.Message(2, null), hits(store, "\u7b2c\u4e09\u8f6e").hits.single().target)
        assertEquals(ChatTarget.Status(1), hits(store, "\u56de\u7b54\u4e8c").hits.single().target)
    }

    @Test fun titleOnlyHitsHaveNoTarget() {
        val store = ConversationStore(tmp.newFolder())
        store.append("a", Turn("\u6b63\u6587\u91cc\u6ca1\u6709\u90a3\u4e2a\u8bcd", "\u56de\u7b54", "succeeded"))
        store.rename("a", "\u82f9\u679c")
        assertNull(hits(store, "\u82f9\u679c").hits.single().target)
        assertNull(store.search.titleMatches("\u82f9\u679c", store.list()).single().target)
    }

    private fun hasLoneSurrogate(s: String): Boolean = s.withIndex().any { (i, c) ->
        (c.isHighSurrogate() && (i + 1 >= s.length || !s[i + 1].isLowSurrogate())) ||
            (c.isLowSurrogate() && (i == 0 || !s[i - 1].isHighSurrogate()))
    }
}
