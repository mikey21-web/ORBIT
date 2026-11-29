package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConversationTitlerTest {
    @get:Rule val tmp = TemporaryFolder()

    /** \u56de\u590d\u56fa\u5b9a\u6587\u5b57\u7684\u6a21\u578b;[fail] \u65f6\u629b\u9519,[hang] \u65f6\u4e00\u76f4\u4e0d\u56de\u3002 */
    private class Titler(private val reply: String = "", private val fail: Boolean = false, private val hang: Boolean = false) : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 8_000, reasoning = false)
        val requests = mutableListOf<List<Message>>()
        var system: String? = null
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            this.system = system
            requests += messages
            if (fail) error("offline")
            if (hang) delay(60_000)
            return ModelReply(listOf(Part.Text(reply)), StopReason.EndTurn, null)
        }
    }

    private fun store() = ConversationStore(tmp.newFolder("c"))
    private fun text(m: Titler) = m.requests.single().flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString("") { it.text }

    @Test fun titlesTheFirstMessageOnce() = runBlocking {
        val s = store()
        val id = s.newConversation()
        val m = Titler("\u9644\u8fd1\u7684\u5ddd\u83dc")
        ConversationTitler.ensure(s, id, "\u5e2e\u6211\u770b\u770b\u9644\u8fd1\u8bc4\u5206\u6700\u9ad8\u7684\u5ddd\u83dc", models = { listOf(m) })
        assertEquals("\u9644\u8fd1\u7684\u5ddd\u83dc", s.title(id))
        // \u518d\u6765\u4e00\u6b21(\u6a21\u578b\u6362\u4e86\u8bf4\u6cd5)\u4e5f\u4e0d\u6539\u3001\u4e0d\u518d\u8bf7\u6c42
        val again = Titler("\u522b\u7684\u540d\u5b57")
        ConversationTitler.ensure(s, id, "\u7b2c\u4e8c\u53e5\u8bdd", models = { listOf(again) })
        assertEquals("\u9644\u8fd1\u7684\u5ddd\u83dc", s.title(id))
        assertTrue(again.requests.isEmpty())
    }

    @Test fun promptCarriesOnlyTheFirstMessage() = runBlocking {
        val m = Titler("\u8ba2\u9ad8\u94c1\u7968")
        ConversationTitler.generate(listOf(m), "\u8ba2\u660e\u5929\u7684\u9ad8\u94c1\u7968")
        assertEquals("<message>\n\u8ba2\u660e\u5929\u7684\u9ad8\u94c1\u7968\n</message>", text(m))
    }

    /** \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u95ee\u7684\u7b2c\u4e00\u53e5:\u9875\u9762\u8bf4\u660e\u4e0d\u4ea4\u7ed9\u8d77\u6807\u9898\u7684\u6a21\u578b,\u53ea\u7ed9\u7528\u6237\u8bf4\u7684\u8bdd\u3002 */
    @Test fun pageContextIsNotPartOfTheTitleInput() = runBlocking {
        val m = Titler("\u6311\u8033\u673a")
        val first = com.orbit.assistant.core.agent.AttachedPage.compose(
            com.orbit.assistant.core.agent.AttachedPage.Page("https://shop.example.com/s", "\u641c\u7d22\u7ed3\u679c"), "\u6311\u4e00\u4e2a\u8bc4\u4ef7\u6700\u597d\u7684")
        assertEquals("\u6311\u8033\u673a", ConversationTitler.generate(listOf(m), first))
        assertTrue(text(m).contains("\u6311\u4e00\u4e2a\u8bc4\u4ef7\u6700\u597d\u7684"))
        assertFalse(text(m).contains("shop.example.com"))
    }

    @Test fun notRegeneratedOnceTheConversationHasTurns() = runBlocking {
        val s = store()
        val id = s.newConversation()
        s.append(id, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        val m = Titler("\u5929\u6c14")
        ConversationTitler.ensure(s, id, "\u67e5\u5929\u6c14", models = { listOf(m) })
        assertNull(s.title(id))
        assertTrue(m.requests.isEmpty())
        // \u8001\u5bf9\u8bdd\u6ca1\u6709\u6807\u9898,\u5217\u8868\u91cc\u4ecd\u662f\u7b2c\u4e00\u53e5\u8bdd
        assertEquals("\u67e5\u5929\u6c14", s.list().single().title)
    }

    @Test fun failureLeavesNoTitle() = runBlocking {
        val s = store()
        val id = s.newConversation()
        ConversationTitler.ensure(s, id, "\u67e5\u5929\u6c14", models = { listOf(Titler(fail = true)) })
        assertNull(s.title(id))
        s.append(id, Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        assertEquals("\u67e5\u5929\u6c14", s.list().single().title)
    }

    @Test fun fallsBackToTheNextModelAndTimesOut() = runBlocking {
        assertEquals("\u5929\u6c14", ConversationTitler.generate(listOf(Titler(fail = true), Titler("\u5929\u6c14")), "\u67e5\u5929\u6c14"))
        assertNull(ConversationTitler.generate(listOf(Titler(hang = true)), "\u67e5\u5929\u6c14", timeoutMs = 50))
        assertNull(ConversationTitler.generate(emptyList(), "\u67e5\u5929\u6c14"))
    }

    @Test fun screenOnlyMessageIsNotTitled() = runBlocking {
        val m = Titler("\u5c4f\u5e55")
        val line = com.orbit.assistant.core.screen.user.UserScreenMessage.line("abc")
        assertNull(ConversationTitler.generate(listOf(m), line))
        assertTrue(m.requests.isEmpty())
        // \u5e26\u9644\u8a00\u65f6\u53ea\u628a\u9644\u8a00\u7ed9\u6a21\u578b
        ConversationTitler.generate(listOf(m), line + "\n\u8fd9\u662f\u4ec0\u4e48")
        assertEquals("<message>\n\u8fd9\u662f\u4ec0\u4e48\n</message>", text(m))
    }

    @Test fun cleansTheReply() {
        assertEquals("\u9644\u8fd1\u7684\u5ddd\u83dc", ConversationTitler.clean("\u300c\u9644\u8fd1\u7684\u5ddd\u83dc\u300d"))
        assertEquals("\u9644\u8fd1\u7684\u5ddd\u83dc", ConversationTitler.clean("\u6807\u9898\uff1a\u9644\u8fd1\u7684\u5ddd\u83dc\u3002"))
        assertEquals("Book train", ConversationTitler.clean("\"Book train\"\n\u591a\u4f59\u7684\u89e3\u91ca"))
        assertEquals(16, ConversationTitler.clean("\u4e00".repeat(40))!!.length)
        assertNull(ConversationTitler.clean("  \n "))
        assertNull(ConversationTitler.clean("\u300c\u300d"))
    }

    @Test fun titleCarriesLanguageDirective() = runBlocking {
        val s = store()
        val id = s.newConversation()
        val m = Titler("Open WhatsApp")
        ConversationTitler.ensure(s, id, "open whatsapp say hello to Ved", models = { listOf(m) }, language = "en")
        val capturedSystemPrompt = m.system!!
        assertTrue(capturedSystemPrompt.contains("Communication & Reasoning Language"))
        assertTrue(capturedSystemPrompt.contains("final replies in English"))
        assertEquals("Open WhatsApp", s.title(id))
    }

    @Test fun languageDirectiveIsAlwaysEnglishRegardlessOfPreference() = runBlocking {
        for (language in listOf(null, "", "system", "en", "zh", "ja")) {
            val m = Titler("Open WhatsApp")
            ConversationTitler.generate(listOf(m), "open whatsapp say hello to Ved", language = language)
            val capturedSystemPrompt = m.system!!
            assertTrue(capturedSystemPrompt.contains("## Communication & Reasoning Language"))
            assertTrue(capturedSystemPrompt.contains("final replies in English."))
            assertTrue(capturedSystemPrompt.contains("Never use Chinese or any other language"))
            assertFalse(capturedSystemPrompt.contains("Always mirror the language of the user's prompt"))
            assertFalse(capturedSystemPrompt.contains("## \u8bed\u8a00\u8bbe\u5b9a"))
        }
    }

    @Test fun cjkAndAlphabeticTitlesUseDifferentLimits() = runBlocking {
        val generatedCjkTitle = ConversationTitler.generate(listOf(Titler("\u754c".repeat(40))), "name this", language = "en")
        val generatedAlphabeticTitle = ConversationTitler.generate(listOf(Titler("a".repeat(60))), "name this", language = "en")
        assertEquals(16, generatedCjkTitle!!.length)
        assertEquals(40, generatedAlphabeticTitle!!.length)
    }

    @Test fun mixedScriptTitleUsesDeterministicLimit() = runBlocking {
        for (cjk in listOf("\u754c", "\uf900", "\uD840\uDC00")) {
            val reply = "a".repeat(20) + cjk + "b".repeat(30)
            val generatedTitle = ConversationTitler.generate(listOf(Titler(reply)), "name this", language = "en")
            assertEquals(cjk, 16, generatedTitle!!.length)
            assertEquals(cjk, "a".repeat(16), generatedTitle)
        }
    }

    @Test fun titleRoundTripsAndShowsInTheList() {
        val dir = tmp.newFolder("c")
        val a = ConversationStore(dir)
        val id = a.newConversation()
        assertFalse(a.setTitle(id, "  "))
        assertTrue(a.setTitle(id, "\u9644\u8fd1\u7684\u5ddd\u83dc"))
        assertFalse(a.setTitle(id, "\u6539\u4e00\u4e0b"))
        a.append(id, Turn("\u5e2e\u6211\u770b\u770b\u9644\u8fd1\u8bc4\u5206\u6700\u9ad8\u7684\u5ddd\u83dc", "\u597d", "succeeded"))
        val b = ConversationStore(dir)
        assertEquals("\u9644\u8fd1\u7684\u5ddd\u83dc", b.title(id))
        assertEquals("\u9644\u8fd1\u7684\u5ddd\u83dc", b.list().single().title)
        // \u6807\u9898\u4e0d\u8fdb\u5bf9\u8bdd\u6587\u4ef6,\u8f6e\u6b21\u7167\u65e7\u8bfb\u5f97\u51fa\u6765
        assertEquals(listOf("\u5e2e\u6211\u770b\u770b\u9644\u8fd1\u8bc4\u5206\u6700\u9ad8\u7684\u5ddd\u83dc"), b.turns(id).map { it.userText })
        assertNull(b.title("\u4e0d\u5b58\u5728"))
    }
}
