package com.orbit.assistant.voicecall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6267\u884c\u5b89\u5168\u95f8:5 \u6761\u89c4\u5219\u5404\u6709\u6b63\u53cd\u4f8b,\u53e6\u542b\u8de8\u8f6e\u91cd\u653e\u3001\u540c\u8f6e\u591a\u6b21 offer\u3001\u56de\u58f0\u6309\u6574\u53e5\u5224\u5b9a\u3001\u56de\u58f0\u7a97\u73af\u5f62\u8fb9\u754c\u3002 */
class VoiceCallRequestTest {

    // \u89c4\u5219①:\u65e0\u5f53\u8f6e\u8f6c\u5199 → Reject
    @Test
    fun offerWithoutTranscriptRejects() {
        val gate = VoiceCallRequest(RingBuffer(10))
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219⑤\u6b63\u4f8b:\u5339\u914d → Accept(\u7528\u6237\u6574\u53e5\u539f\u6587,\u975e\u5f52\u4e00\u5316\u7ed3\u679c)
    @Test
    fun matchingUtteranceAcceptsWithOriginalTranscript() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("Open WeChat, please")
        assertEquals(
            VoiceCallDecision.Accept("Open WeChat, please"),
            gate.offer("c1", "open wechat please"),
        )
    }

    // \u89c4\u5219③\u6b63\u4f8b:\u6807\u70b9/\u7a7a\u767d/\u5927\u5c0f\u5199\u5f52\u4e00\u5316\u540e\u4e92\u4e3a\u5b50\u4e32\u5373\u53ef\u8fc7(CJK \u6807\u70b9\u4e5f\u7b97)
    @Test
    fun punctuationWhitespaceAndCaseAreNormalized() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u4f60\u597d,\u4e16\u754c!")
        assertEquals(VoiceCallDecision.Accept("\u4f60\u597d,\u4e16\u754c!"), gate.offer("c1", "\u4f60\u597d \u4e16\u754c"))
    }

    // \u89c4\u5219③\u6b63\u4f8b:\u5355\u5411\u5305\u542b,\u4e0d\u8981\u6c42\u7b49\u957f——utterance \u662f\u8f6c\u5199\u7684\u7247\u6bb5\u4e5f\u8fc7,\u6267\u884c\u7684\u662f\u7528\u6237\u5b8c\u6574\u7684\u539f\u8bdd
    @Test
    fun partialOverlapAccepts() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u5e2e\u6211\u6253\u5f00\u5fae\u4fe1\u597d\u5417")
        assertEquals(VoiceCallDecision.Accept("\u5e2e\u6211\u6253\u5f00\u5fae\u4fe1\u597d\u5417"), gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219⑤:\u6a21\u578b\u53ea\u6458\u7247\u6bb5\u4e5f\u6539\u4e0d\u4e86\u7528\u6237\u7684\u610f\u601d——\u5426\u5b9a\u8bcd\u4e0d\u4f1a\u88ab\u6458\u6389,\u4ea4\u7ed9\u540e\u53f0\u7684\u6c38\u8fdc\u662f\u6574\u53e5
    @Test
    fun aFragmentCannotDropANegation() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u5343\u4e07\u522b\u5e2e\u6211\u7ed9\u4ed6\u8f6c\u8d26")
        assertEquals(VoiceCallDecision.Accept("\u5343\u4e07\u522b\u5e2e\u6211\u7ed9\u4ed6\u8f6c\u8d26"), gate.offer("c1", "\u5e2e\u6211\u7ed9\u4ed6\u8f6c\u8d26"))
        assertEquals("\u5343\u4e07\u522b\u5e2e\u6211\u7ed9\u4ed6\u8f6c\u8d26", gate.said("\u5343\u4e07\u522b\u5e2e\u6211\u7ed9\u4ed6\u8f6c\u8d26"))
        assertNull(gate.said("\u5e2e\u6211\u7ed9\u4ed6\u8f6c\u8d26"))
    }

    // \u89c4\u5219③\u53cd\u4f8b:utterance \u6bd4\u5f53\u8f6e\u8f6c\u5199\u8fd8\u957f——\u6a21\u578b\u5f80\u91cc\u6dfb\u4e86\u7528\u6237\u6ca1\u8bf4\u7684\u8bdd → Reject \u4e14\u4e0d\u6d88\u8d39\u8f6c\u5199
    @Test
    fun utteranceLongerThanTranscriptRejectsAndKeepsTranscript() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1\u518d\u53d1\u4e2a\u7ea2\u5305"))
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u5fae\u4fe1"), gate.offer("c2", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219③\u53cd\u4f8b:\u4e0d\u5339\u914d → Reject \u4e14\u4e0d\u6d88\u8d39\u8f6c\u5199,\u540e\u7eed\u5339\u914d\u7684 offer \u4ecd\u53ef\u7528\u8fd9\u6761\u8f6c\u5199
    @Test
    fun mismatchedUtteranceRejectsAndKeepsTranscript() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u6253\u5f00\u652f\u4ed8\u5b9d"))
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u5fae\u4fe1"), gate.offer("c2", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219②:offer \u8fc7\u7684 callId \u5373\u4f5c\u5e9f——\u5373\u4f7f\u4e0a\u6b21\u88ab\u62d2\u3001\u8fd9\u6b21\u8f6c\u5199\u5339\u914d,\u91cd\u653e\u4ecd Reject
    @Test
    fun seenCallIdRejectsEvenWithMatchingTranscript() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u6253\u5f00\u652f\u4ed8\u5b9d"))
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1"))
        // \u88ab\u62d2\u7684\u91cd\u653e\u4e0d\u6d88\u8d39\u8f6c\u5199,\u65b0 callId \u4ecd\u53ef\u6b63\u5e38\u901a\u8fc7
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u5fae\u4fe1"), gate.offer("c2", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219②\u8de8\u8f6e:\u4e0a\u4e00\u8f6e\u56de\u5408\u5df2\u63a5\u53d7\u7684 callId,\u65b0\u4e00\u8f6e\u8f6c\u5199\u767b\u8bb0\u540e\u91cd\u653e\u4ecd Reject
    @Test
    fun replayedCallIdAcrossTurnsRejects() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u5fae\u4fe1"), gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1"))
        gate.onUserTranscript("\u6253\u5f00\u652f\u4ed8\u5b9d")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u6253\u5f00\u652f\u4ed8\u5b9d"))
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u652f\u4ed8\u5b9d"), gate.offer("c2", "\u6253\u5f00\u652f\u4ed8\u5b9d"))
    }

    // \u89c4\u5219⑤:\u4e00\u53e5\u8bdd\u53ef\u4ee5\u529e\u51e0\u4ef6\u4e8b——\u540c\u8f6e\u8f6c\u5199\u4e0d\u968f\u653e\u884c\u6d88\u8d39,\u5404\u6b21\u8c03\u7528\u5404\u5e26\u81ea\u5df1\u90a3\u6bb5\u539f\u8bdd
    @Test
    fun oneUtteranceAuthorizesSeveralCalls() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u5e2e\u6211\u8ba2\u665a\u996d,\u518d\u53eb\u4e2a\u8f66")
        // \u5404\u4ef6\u90fd\u5e26\u6574\u53e5(\u7528\u6237\u539f\u8bdd),\u54ea\u4ef6\u529e\u54ea\u90e8\u5206\u7531\u524d\u53f0\u7684\u6807\u9898\u3001\u5907\u6ce8\u8bf4\u660e
        assertEquals(VoiceCallDecision.Accept("\u5e2e\u6211\u8ba2\u665a\u996d,\u518d\u53eb\u4e2a\u8f66"), gate.offer("c1", "\u5e2e\u6211\u8ba2\u665a\u996d"))
        assertEquals(VoiceCallDecision.Accept("\u5e2e\u6211\u8ba2\u665a\u996d,\u518d\u53eb\u4e2a\u8f66"), gate.offer("c2", "\u518d\u53eb\u4e2a\u8f66"))
        assertEquals("\u5e2e\u6211\u8ba2\u665a\u996d,\u518d\u53eb\u4e2a\u8f66", gate.said("\u5e2e\u6211\u8ba2\u665a\u996d,\u518d\u53eb\u4e2a\u8f66"))
        // \u7528\u6237\u6ca1\u8bf4\u8fc7\u7684\u8bdd,\u540c\u8f6e\u91cc\u7167\u6837\u62d2
        assertEquals(VoiceCallDecision.Reject, gate.offer("c3", "\u987a\u4fbf\u8f6c\u8d26"))
    }

    // \u89c4\u5219⑤:\u4e0b\u4e00\u8f6e\u7528\u6237\u5f00\u53e3,\u4e0a\u4e00\u8f6e\u8f6c\u5199\u4f5c\u5e9f
    @Test
    fun nextUserTurnExpiresTheTranscript() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u5fae\u4fe1"), gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1"))
        gate.onUserTurnStart()
        assertEquals(VoiceCallDecision.Reject, gate.offer("c2", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // onUserTranscript \u6bcf\u8f6e\u8986\u76d6,\u53ea\u7559\u6700\u65b0:\u65e7\u8f6c\u5199\u4e0d\u80fd\u518d\u7528\u6765\u901a\u8fc7\u6821\u9a8c
    @Test
    fun newerTranscriptOverwritesOlder() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u4f60\u597d")
        gate.onUserTranscript("\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u4f60\u597d"))
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u5fae\u4fe1"), gate.offer("c2", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219④\u53cd\u4f8b:utterance \u662f\u56de\u58f0\u7a97\u5185\u52a9\u624b\u5185\u5bb9\u7684\u5b50\u4e32 → Reject(\u6807\u70b9\u5dee\u5f02\u5f52\u4e00\u5316\u540e\u4ecd\u7b97\u56de\u58f0)
    @Test
    fun utteranceInsideEchoWindowRejects() {
        val window = RingBuffer<String>(20)
        val gate = VoiceCallRequest(window)
        window.append("\u597d\u7684,\u9a6c\u4e0a\u5e2e\u4f60\u6253\u5f00\u5fae\u4fe1")
        // \u52a9\u624b\u64ad\u97f3\u88ab\u670d\u52a1\u7aef VAD \u5f53\u6210\u7528\u6237\u8f6c\u5199\u56de\u6d41,\u6a21\u578b\u539f\u6837\u8c03 orbit_request
        gate.onUserTranscript("\u9a6c\u4e0a\u5e2e\u4f60\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u9a6c\u4e0a\u5e2e\u4f60\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219④\u6b63\u4f8b:\u56de\u58f0\u53ea\u76d6\u4f4f\u8fd9\u53e5\u7684\u4e00\u5c0f\u90e8\u5206 → \u4e0d\u7b97\u56de\u58f0(\u7528\u6237\u81ea\u5df1\u63a5\u7740\u8bf4\u4e86\u522b\u7684)
    @Test
    fun echoCoveringOnlyPartOfTheTurnDoesNotBlock() {
        val window = RingBuffer<String>(10)
        val gate = VoiceCallRequest(window)
        window.append("\u4f60\u597d")
        gate.onUserTranscript("\u4f60\u597d\u4e16\u754c")
        assertEquals(VoiceCallDecision.Accept("\u4f60\u597d\u4e16\u754c"), gate.offer("c1", "\u4f60\u597d\u4e16\u754c"))
    }

    // \u89c4\u5219④\u6b63\u4f8b:\u521a\u5ff5\u8fc7\u7684\u95ee\u9898\u91cc\u6709\u9009\u9879,\u7528\u6237\u6311\u4e00\u4e2a\u56de\u7b54 → \u4e0d\u7b97\u56de\u58f0
    @Test
    fun answeringWithAnOptionFromTheSpokenQuestionPasses() {
        val window = RingBuffer<String>(ECHO_WINDOW_CAPACITY_CHARS)
        val gate = VoiceCallRequest(window)
        window.append("\u8ba2\u65e5\u6599\u90a3\u4ef6,\u5728\u95ee\u4f60:\u4e03\u70b9\u8fd8\u662f\u516b\u70b9?")
        gate.onUserTranscript("\u4e03\u70b9\u5427")
        assertEquals(VoiceCallDecision.Accept("\u4e03\u70b9\u5427"), gate.offer("c1", "\u4e03\u70b9"))
        gate.onUserTranscript("\u4e03\u70b9")
        assertEquals(VoiceCallDecision.Accept("\u4e03\u70b9"), gate.offer("c2", "\u4e03\u70b9"))
    }

    // \u89c4\u5219④\u53cd\u4f8b:\u6574\u53e5\u51e0\u4e4e\u90fd\u662f\u521a\u5ff5\u8fc7\u7684\u8bdd(\u64ad\u97f3\u56de\u6d41\u6210\u4e86\u7528\u6237\u8f6c\u5199)→ Reject,\u54ea\u6015\u53ea\u6458\u4e00\u6bb5
    @Test
    fun aTurnMostlyMadeOfEchoRejectsEvenForAFragment() {
        val window = RingBuffer<String>(ECHO_WINDOW_CAPACITY_CHARS)
        val gate = VoiceCallRequest(window)
        window.append("\u597d\u7684,\u9a6c\u4e0a\u5e2e\u4f60\u6253\u5f00\u5fae\u4fe1")
        gate.onUserTranscript("\u9a6c\u4e0a\u5e2e\u4f60\u6253\u5f00\u5fae\u4fe1\u5427")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u89c4\u5219④\u6b63\u4f8b:\u56de\u58f0\u7a97\u6709\u65e0\u5173\u5185\u5bb9,utterance \u4e0e\u8f6c\u5199\u5339\u914d\u4e14\u4e0d\u5728\u7a97\u5185 → Accept
    @Test
    fun unrelatedEchoWindowContentDoesNotBlock() {
        val window = RingBuffer<String>(20)
        val gate = VoiceCallRequest(window)
        window.append("\u4eca\u5929\u5929\u6c14\u771f\u4e0d\u9519")
        gate.onUserTranscript("\u6253\u5f00\u5fae\u4fe1")
        assertEquals(VoiceCallDecision.Accept("\u6253\u5f00\u5fae\u4fe1"), gate.offer("c1", "\u6253\u5f00\u5fae\u4fe1"))
    }

    // \u56de\u58f0\u7a97\u73af\u5f62\u8fb9\u754c:\u6070\u597d\u5199\u6ee1\u5bb9\u91cf\u7684\u5185\u5bb9\u4ecd\u5b8c\u6574\u53c2\u4e0e\u56de\u58f0\u5224\u5b9a
    @Test
    fun echoWindowKeepsFullCapacityContent() {
        val window = RingBuffer<String>(ECHO_WINDOW_CAPACITY_CHARS)
        val gate = VoiceCallRequest(window)
        window.append("\u7532".repeat(ECHO_WINDOW_CAPACITY_CHARS))
        gate.onUserTranscript("\u7532\u7532\u7532\u7532")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "\u7532\u7532\u7532\u7532"))
    }

    // \u56de\u58f0\u7a97 500 \u5b57\u73af\u5f62\u8fb9\u754c:\u8d85\u51fa\u5bb9\u91cf\u9010\u6761\u4e22\u6700\u65e7,\u88ab\u4e22\u5185\u5bb9\u4e0d\u518d\u5224\u56de\u58f0,\u7559\u5b58\u5185\u5bb9\u4ecd\u5224
    @Test
    fun echoWindowEvictsOldestEntryBeyondCapacity() {
        val window = RingBuffer<String>(ECHO_WINDOW_CAPACITY_CHARS)
        val gate = VoiceCallRequest(window)
        window.append("\u7532".repeat(ECHO_WINDOW_CAPACITY_CHARS))
        window.append("\u4e59\u4e59\u4e59\u4e59")
        assertEquals(listOf("\u4e59\u4e59\u4e59\u4e59"), window.snapshot())
        gate.onUserTranscript("\u7532\u7532\u7532\u7532")
        assertEquals(VoiceCallDecision.Accept("\u7532\u7532\u7532\u7532"), gate.offer("c1", "\u7532\u7532\u7532\u7532"))
        gate.onUserTranscript("\u4e59\u4e59\u4e59\u4e59")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c2", "\u4e59\u4e59\u4e59\u4e59"))
    }

    // \u56de\u58f0\u7a97\u73af\u5f62\u8fb9\u754c:\u5355\u6761\u8d85\u8fc7\u5bb9\u91cf\u53ea\u7559\u5c3e\u90e8\u6700\u8fd1\u7684\u5185\u5bb9
    @Test
    fun oversizedEntryKeepsOnlyTail() {
        val window = RingBuffer<String>(ECHO_WINDOW_CAPACITY_CHARS)
        val gate = VoiceCallRequest(window)
        window.append("\u4e19".repeat(100) + "\u4e01".repeat(ECHO_WINDOW_CAPACITY_CHARS))
        assertEquals(listOf("\u4e01".repeat(ECHO_WINDOW_CAPACITY_CHARS)), window.snapshot())
        gate.onUserTranscript("\u4e19\u4e19")
        assertEquals(VoiceCallDecision.Accept("\u4e19\u4e19"), gate.offer("c1", "\u4e19\u4e19"))
        gate.onUserTranscript("\u4e01\u4e01\u4e01\u4e01")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c2", "\u4e01\u4e01\u4e01\u4e01"))
    }

    // \u52a0\u56fa:\u5f52\u4e00\u5316\u540e\u4e3a\u7a7a\u7684 utterance(\u7eaf\u6807\u70b9)\u5b81\u53ef\u62d2\u6267\u884c——\u7a7a\u4e32\u662f\u4efb\u4f55\u4e32\u7684\u5b50\u4e32,\u4e0d\u80fd\u653e\u884c
    @Test
    fun emptyNormalizedUtteranceRejects() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("……")
        assertEquals(VoiceCallDecision.Reject, gate.offer("c1", "……"))
    }

    // \u53d6\u6d88\u53ea\u8ba4\u6700\u8fd1\u653e\u884c\u7684\u90a3\u4e00\u53e5:\u7528\u6237\u53c8\u8bf4\u4e86\u4e00\u53e5\u4e4b\u540e,\u524d\u4e00\u53e5\u4e0d\u80fd\u518d\u62ff\u6765\u505c\u4efb\u52a1
    @Test
    fun cancelOnlyTakesTheLatestAcceptedWords() {
        val gate = VoiceCallRequest(RingBuffer(10))
        gate.onUserTranscript("\u522b\u8ba2\u4e86")
        assertEquals(VoiceCallDecision.Accept("\u522b\u8ba2\u4e86"), gate.offer("c1", "\u522b\u8ba2\u4e86"))
        assertEquals("\u522b\u8ba2\u4e86", gate.saidNow("\u522b\u8ba2\u4e86"))
        gate.onUserTurnStart()
        gate.onUserTranscript("\u660e\u5929\u5929\u6c14\u600e\u4e48\u6837")
        assertEquals(VoiceCallDecision.Accept("\u660e\u5929\u5929\u6c14\u600e\u4e48\u6837"), gate.offer("c2", "\u5929\u6c14"))
        assertEquals("\u522b\u8ba2\u4e86", gate.said("\u522b\u8ba2\u4e86"))
        assertNull(gate.saidNow("\u522b\u8ba2\u4e86"))
    }
}
