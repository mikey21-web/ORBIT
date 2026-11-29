package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.agent.SystemPrompt
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.screen.user.UserScreenMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.Character.UnicodeScript

/**
 * \u5bf9\u8bdd\u7684\u6807\u9898:\u7b2c\u4e00\u53e5\u8bdd\u53d1\u51fa\u65f6\u8bf7\u6a21\u578b\u8d77\u4e00\u6b21,\u4e4b\u540e\u4e0d\u518d\u6539\u3002\u6a21\u578b\u53ea\u62ff\u5230\u7b2c\u4e00\u53e5\u8bdd\u7684\u6587\u5b57(\u4e0d\u5e26\u5c4f\u5e55\u3001\u5386\u53f2\u548c\u522b\u7684\u5185\u5bb9);
 * \u8d77\u4e0d\u51fa\u6765(\u6ca1\u6a21\u578b\u3001\u51fa\u9519\u3001\u8d85\u65f6\u3001\u56de\u5f97\u4e0d\u50cf\u6807\u9898)\u5c31\u4ec0\u4e48\u90fd\u4e0d\u8bb0,\u754c\u9762\u7167\u65e7\u7528\u7b2c\u4e00\u53e5\u8bdd\u3002
 */
object ConversationTitler {
    const val TIMEOUT_MS = 8_000L
    private const val MAX_TITLE_CJK = 16
    private const val MAX_TITLE_ALPHABETIC = 40
    private const val MAX_INPUT = 400

    /**
     * \u5bf9\u8bdd [id] \u8fd8\u6ca1\u6709\u6807\u9898\u3001\u4e5f\u8fd8\u6ca1\u5b58\u8fc7\u4efb\u4f55\u4e00\u8f6e\u65f6,\u6309 [first] \u8d77\u4e00\u4e2a\u8bb0\u4e0b\u3002[models] \u4f9d\u6b21\u8bd5(\u8f7b\u91cf\u6a21\u578b\u5728\u524d,\u4e3b\u6a21\u578b\u515c\u5e95)\u3002
     * \u53ea\u53d1\u4e86\u5c4f\u5e55\u3001\u6ca1\u6709\u6587\u5b57\u65f6\u4e0d\u8d77\u3002\u4ece\u4e0d\u629b(\u53d6\u6d88\u7167\u5e38\u5f80\u5916\u629b)\u3002
     */
    suspend fun ensure(
        store: ConversationStore,
        id: String,
        first: String,
        models: () -> List<ChatModel>,
        language: String? = null,
    ) {
        if (store.title(id) != null || store.turns(id).isNotEmpty()) return
        val title = generate(models(), first, language = language) ?: return
        store.setTitle(id, title)
    }

    suspend fun generate(
        models: List<ChatModel>,
        first: String,
        timeoutMs: Long = TIMEOUT_MS,
        language: String? = null,
    ): String? {
        // \u7f51\u9875\u8bf4\u660e\u4e0d\u7b97\u7b2c\u4e00\u53e5\u8bdd;\u53ea\u5e26\u7740\u9009\u4e2d\u7684\u5b57\u3001\u6ca1\u5199\u8bdd\u65f6\u6309\u9009\u4e2d\u7684\u5b57\u8d77
        val page = AttachedPage.parse(first)
        val said = page.words.ifBlank { page.page?.selection.orEmpty() }
        val words = UserScreenMessage.parse(said).words.take(MAX_INPUT)
        if (words.isBlank()) return null
        val input = "<message>\n" + words.replace(TAG, "") + "\n</message>"
        val messages = listOf(Message(Role.User, listOf(Part.Text(input)), Author.User))
        val systemPrompt = SystemPrompt.withLanguage(Prompts.role("conversation_title"), language)
        for (m in models.distinct()) {
            val title = try {
                withTimeoutOrNull(timeoutMs) {
                    val reply = m.complete(systemPrompt, messages, emptyList())
                    clean(reply.parts.filterIsInstance<Part.Text>().joinToString("") { it.text })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (title != null) return title
        }
        return null
    }

    private val TAG = Regex("</?\\s*message\\s*>", RegexOption.IGNORE_CASE)
    private val WRAP = "\"'“”‘’\u300c\u300d\u300e\u300f\u300a\u300b`*#".toSet()
    private val TAIL = "\u3002.!\uff01?\uff1f,\uff0c;\uff1b:\uff1a\u3001 ".toSet()

    /** \u56de\u590d\u91cc\u7b2c\u4e00\u884c\u6709\u5b57\u7684\u5f53\u6807\u9898:\u53bb\u6389\u4e24\u5934\u7684\u5f15\u53f7\u548c\u7ed3\u5c3e\u6807\u70b9\u3001\u300c\u6807\u9898:\u300d\u524d\u7f00,\u8fc7\u957f\u622a\u65ad;\u7a7a\u7684\u4e3a null\u3002 */
    fun clean(raw: String): String? {
        var t = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        t = t.replace(Regex("^(\u6807\u9898|title)\\s*[:\uff1a]\\s*", RegexOption.IGNORE_CASE), "")
        t = t.trim { it in WRAP || it.isWhitespace() }.trimEnd { it in TAIL }.trim { it in WRAP || it.isWhitespace() }
        val maxTitle = if (hasCjk(t)) MAX_TITLE_CJK else MAX_TITLE_ALPHABETIC
        return t.take(maxTitle).takeIf(String::isNotBlank)
    }

    /** \u6309\u7801\u70b9\u8bc6\u522b\u6587\u5b57\u4f53\u7cfb,\u5305\u542b\u517c\u5bb9\u6c49\u5b57\u548c\u57fa\u672c\u591a\u6587\u79cd\u5e73\u9762\u4ee5\u5916\u7684\u6c49\u5b57\u3002 */
    private fun hasCjk(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            when (UnicodeScript.of(codePoint)) {
                UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HANGUL -> return true
                else -> Unit
            }
            index += Character.charCount(codePoint)
        }
        return false
    }
}
