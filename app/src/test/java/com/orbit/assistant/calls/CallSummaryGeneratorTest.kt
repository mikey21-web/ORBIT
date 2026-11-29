package com.orbit.assistant.calls

import com.orbit.assistant.core.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CallSummaryGeneratorTest {
    private class FakeModel(private val response: String) : ChatModel {
        override val capabilities = Capabilities(false, false, 4096, false)
        var received = ""
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            received = messages.flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString { it.text }
            assertTrue(system.contains("\\u8bf7\\u6c42\\u4e0d\\u80fd\\u5199\\u6210\\u5df2\\u8fbe\\u6210\\u7684\\u627f\\u8bfa"))
            assertTrue(tools.isEmpty())
            return ModelReply(listOf(Part.Text(response)), StopReason.EndTurn, null)
        }
    }

    @Test fun parsesStructuredSummaryAndLimitsUntrustedOutput() = runBlocking {
        val model = FakeModel("""\u6458\u8981\u5982\u4e0b\uff1a{"purpose":"\u786e\u8ba4\u7ef4\u4fee\u65f6\u95f4","highlights":["\u5468\u4e94\u4e0a\u95e8"],"conclusion":"\u5c1a\u672a\u9884\u7ea6","uncertainties":["\u5177\u4f53\u65f6\u95f4\u5f85\u786e\u8ba4"],"actions":[{"text":"\u56de\u590d\u786e\u8ba4\u65f6\u95f4","status":"PENDING"}]}""")
        val result = CallSummaryGenerator.generate(model, listOf(CallTranscriptLine("caller", "\u8bf7\u5468\u4e94\u8054\u7cfb\u6211\uff0c\u5177\u4f53\u65f6\u95f4\u518d\u786e\u8ba4\u3002")))
        assertEquals("\u786e\u8ba4\u7ef4\u4fee\u65f6\u95f4", result?.purpose)
        assertEquals(CallFollowUp.Status.PENDING, result?.actions?.single()?.status)
        assertTrue(model.received.contains("\u8bf7\u5468\u4e94\u8054\u7cfb\u6211"))
    }

    @Test fun generatesSummaryAndDraftInOneRequestAndBoundsDraft() = runBlocking {
        var calls = 0
        val model = object : ChatModel {
            override val capabilities = Capabilities(false, false, 4096, false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                calls++
                assertTrue(tools.isEmpty())
                assertTrue(system.contains("\\u4e0d\\u80fd\\u5c06\\u5bf9\\u65b9\\u7684\\u627f\\u8bfa\\u5199\\u6210\\u4e3b\\u4eba\\u7684\\u627f\\u8bfa"))
                return ModelReply(listOf(Part.Text("""{"purpose":"\u786e\u8ba4\u62a5\u4ef7\u9700\u6c42","followUpDraft":"  ${"\u5b57".repeat(800)}  "}""")), StopReason.EndTurn, null)
            }
        }
        val result = CallSummaryGenerator.generate(model, listOf(CallTranscriptLine("caller", "\u8bf7\u53d1\u62a5\u4ef7\uff0c\u65f6\u95f4\u518d\u786e\u8ba4")))!!
        assertEquals(1, calls)
        assertEquals("\u786e\u8ba4\u62a5\u4ef7\u9700\u6c42", result.purpose)
        assertEquals(CallHistory.MAX_DRAFT_LENGTH, result.followUpDraft!!.length)
    }

    @Test fun absentBlankOrMalformedDraftKeepsSummaryWithoutInventingMessage() = runBlocking {
        for (field in listOf("", ",\"followUpDraft\":null", ",\"followUpDraft\":\"  \"", ",\"followUpDraft\":{}")) {
            val result = CallSummaryGenerator.generate(FakeModel("""{"purpose":"\u5bd2\u6684"$field}"""), listOf(CallTranscriptLine("caller", "\u4f60\u597d")))!!
            assertEquals("\u5bd2\u6684", result.purpose)
            assertNull(result.followUpDraft)
        }
    }

    @Test fun outgoingSummaryNamesTheOtherPartyAsRecipient() = runBlocking {
        val model = FakeModel("{}")
        CallSummaryGenerator.generate(model, listOf(CallTranscriptLine("caller", "\u4f60\u597d")), CallDirection.OUTGOING)
        assertTrue(model.received.startsWith("\u63a5\u542c\u65b9:"))
    }

    @Test fun malformedReplyFailsWithoutInventingFields() = runBlocking {
        assertNull(CallSummaryGenerator.generate(FakeModel("\u8fd9\u901a\u7535\u8bdd\u5f88\u597d\u3002"), listOf(CallTranscriptLine("caller", "\u4f60\u597d"))))
    }

    @Test fun deviceKeySubmissionIsNotAttributedToEitherParty() = runBlocking {
        val model = FakeModel("{}")
        CallSummaryGenerator.generate(model, listOf(
            CallTranscriptLine("system", "\u5df2\u63d0\u4ea4 3 \u4e2a\u6309\u952e\uff0c\u7b49\u5f85\u5bf9\u65b9\u54cd\u5e94"),
            CallTranscriptLine("caller", "\u8bf7\u9009\u62e9\u4e1a\u52a1"),
        ))
        assertEquals("\u6765\u7535\u8005: \u8bf7\u9009\u62e9\u4e1a\u52a1", model.received)
        val onlyStatus = FakeModel("{}")
        assertNull(CallSummaryGenerator.generate(onlyStatus, listOf(CallTranscriptLine("system", "\u5df2\u63d0\u4ea4\u6309\u952e"))))
        assertTrue(onlyStatus.received.isEmpty())
    }

    @Test fun emptyTranscriptDoesNotCallModel() = runBlocking {
        val model = FakeModel("{}")
        assertNull(CallSummaryGenerator.generate(model, emptyList()))
        assertTrue(model.received.isEmpty())
    }

    @Test fun currentConsentIsRequiredBeforeSubmittingTranscript() = runBlocking {
        val model = FakeModel("""{"purpose":"\u7ef4\u4fee"}""")
        val transcript = listOf(CallTranscriptLine("caller", "\u8bf7\u5b89\u6392\u7ef4\u4fee"))
        var enabled = false
        assertNull(CallSummaryGenerator.generate(model, transcript, canSend = { enabled }))
        assertTrue(model.received.isEmpty())

        enabled = true
        assertEquals("\u7ef4\u4fee", CallSummaryGenerator.generate(model, transcript, canSend = { enabled })?.purpose)
        assertTrue(model.received.contains("\u8bf7\u5b89\u6392\u7ef4\u4fee"))
    }
}
