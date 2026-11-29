package com.orbit.assistant.calls.briefing

import com.orbit.assistant.calls.CallTaskBrief
import com.orbit.assistant.calls.VolcRealtimeEvent
import org.junit.Assert.*
import org.junit.Test

class VoiceBriefingConversationTest {
    private fun final(text: String) = VolcRealtimeEvent.UserTranscript(text, true)

    @Test fun `only exact standalone owner finalized authorization is accepted`() {
        listOf("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253", "\u6211\u8bf4\u5b8c\u4e86\u4f60\u53bb\u6253\u3002", " \u6211\u8bf4\u5b8c\u4e86,\u4f60\u53bb\u6253\uff01 ", "\u6211\u8bf4\u5b8c\u4e86\uff0c \u4f60\u53bb\u6253").forEach {
            assertTrue(it, VoiceBriefingAuthorization.matches(final(it)))
        }
        listOf("\u4e0d\u8981\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253", "\u7b49\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253", "\u6211\u6ca1\u8bf4\u5b8c\uff0c\u4f60\u53bb\u6253", "\u4ed6\u8bf4\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253",
            "‘\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253’", "“\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253”", "\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253\uff1f", "\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253\u5417",
            "\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253\uff0c\u4f46\u662f\u5148\u522b\u6253", "\u6bd4\u5982\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253", "\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253\n\u4e0d\u662f\u73b0\u5728", "\u53bb\u6253\u5427",
        ).forEach { assertFalse(it, VoiceBriefingAuthorization.matches(final(it))) }
        assertFalse(VoiceBriefingAuthorization.matches(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253").copy(isFinal = false)))
        assertFalse(VoiceBriefingAuthorization.matches(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253").copy(isCompleteFinal = false)))
        assertFalse(VoiceBriefingAuthorization.matches(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253").copy(isCurrentTurn = false)))
    }

    @Test fun `complete owner instructions including corrections are preserved verbatim once`() {
        val conversation = VoiceBriefingConversation(null)
        assertNull(conversation.accept(final("\u95ee\u660e\u5929\u51e0\u70b9\u5f00\u95e8\uff0c\u4e0d\u8981\u9884\u7ea6")))
        assertNull(conversation.accept(final("\u6539\u6210\u540e\u5929\uff0c\u9884\u7b97\u4e0d\u8d85\u8fc7\u4e8c\u767e")))
        val brief = conversation.accept(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253"))!!
        assertEquals("\u95ee\u660e\u5929\u51e0\u70b9\u5f00\u95e8\uff0c\u4e0d\u8981\u9884\u7ea6\n\u6539\u6210\u540e\u5929\uff0c\u9884\u7b97\u4e0d\u8d85\u8fc7\u4e8c\u767e", brief.context)
        assertEquals(brief, brief.validatedSnapshot())
        assertNull(conversation.accept(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")))
    }

    @Test fun `late final fails rather than reordering an owner correction`() {
        val conversation = VoiceBriefingConversation(null)
        try {
            conversation.accept(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253").copy(isCurrentTurn = false))
            fail("must reject unknown turn ordering")
        } catch (_: VoiceBriefingFailure) { }
    }

    @Test fun `authorization cannot omit an unfinished earlier owner instruction`() {
        val conversation = VoiceBriefingConversation(CallTaskBrief("\u95ee\u4ef7\u683c"))
        // Ordinary completed content is retained while a different item is unfinished.
        assertNull(conversation.accept(final("\u8fd8\u8981\u95ee\u662f\u5426\u542b\u7a0e").copy(hasUnresolvedPriorTurn = true)))
        assertEquals("\u8fd8\u8981\u95ee\u662f\u5426\u542b\u7a0e", conversation.ownerTranscript)
        try {
            conversation.accept(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253").copy(hasUnresolvedPriorTurn = true))
            fail("must not authorize with an unresolved earlier restriction")
        } catch (failure: VoiceBriefingFailure) {
            assertEquals("\u4e4b\u524d\u7684\u4ea4\u4ee3\u5c1a\u672a\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u5b8c\u6574\u4ea4\u4ee3", failure.safeMessage)
        }
    }

    @Test fun `duplicate consecutive instruction finals do not duplicate immutable task`() {
        val conversation = VoiceBriefingConversation(null)
        conversation.accept(final("\u95ee\u8425\u4e1a\u65f6\u95f4"))
        conversation.accept(final("\u95ee\u8425\u4e1a\u65f6\u95f4"))
        assertEquals("\u95ee\u8425\u4e1a\u65f6\u95f4", conversation.accept(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253"))!!.context)
    }

    @Test fun `canceled conversation never returns snapshot`() {
        val conversation = VoiceBriefingConversation(CallTaskBrief("\u95ee\u8425\u4e1a\u65f6\u95f4"))
        conversation.cancel()
        assertNull(conversation.accept(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")))
    }

    @Test fun `initial brief and spoken constraints all survive handoff`() {
        val conversation = VoiceBriefingConversation(CallTaskBrief("\u95ee\u4ef7\u683c", listOf("\u542b\u7a0e\u5417"), "\u4e24\u4e2a\u4eba", "\u4e0d\u4ed8\u8ba2\u91d1"))
        conversation.accept(final("\u52a0\u95ee\u80fd\u5426\u5f00\u53d1\u7968"))
        val context = conversation.accept(final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253"))!!.context
        listOf("\u95ee\u4ef7\u683c", "\u542b\u7a0e\u5417", "\u4e24\u4e2a\u4eba", "\u4e0d\u4ed8\u8ba2\u91d1", "\u52a0\u95ee\u80fd\u5426\u5f00\u53d1\u7968").forEach { assertTrue(context.contains(it)) }
    }

    @Test fun `long instructions fail rather than silently truncate`() {
        val conversation = VoiceBriefingConversation(null)
        try {
            conversation.accept(final("\u957f".repeat(CallTaskBrief.MAX_CONTEXT_CHARS + 1)))
            fail("must reject overflow")
        } catch (_: VoiceBriefingFailure) { }
    }

    @Test fun `incomplete final fails closed even if it is not the authorization phrase`() {
        try {
            VoiceBriefingConversation(null).accept(final("\u95ee\u4e0b\u4ef7\u683c").copy(isCompleteFinal = false))
            fail("must not save partial instructions as a complete task")
        } catch (_: VoiceBriefingFailure) { }
    }
}
