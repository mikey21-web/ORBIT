package com.orbit.assistant.core.safety.verify

import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.eval.Checks
import com.orbit.assistant.core.eval.RunFacts
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.testing.RECORDED_TOOLS
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceLedgerTest {
    private val goal = "\u6bd4\u8f83\u957f\u6c5f\u548c\u9ec4\u6cb3\u54ea\u6761\u66f4\u957f,\u5404\u591a\u957f"
    private val answer = "\u957f\u6c5f\u66f4\u957f:\u957f\u6c5f 6300 \u516c\u91cc,\u9ec4\u6cb3 5464 \u516c\u91cc\n\u4f9d\u636e: \u300c\u957f\u6c5f\u5168\u957f 6300 \u516c\u91cc\u300d\u300c\u9ec4\u6cb3\u5168\u957f 5464 \u516c\u91cc\u300d"
    private val criteria = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u4e24\u6761\u6cb3\u7684\u957f\u5ea6\u5e76\u6bd4\u8f83"), "read", fallback = false)
    private val pass = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u4e24\u6761\u6cb3\u7684\u957f\u5ea6\u5e76\u6bd4\u8f83", "status": "met", "quote": "6300 \u516c\u91cc"}], "verdict": "pass", "reason": "\u6709"}"""
    private fun reply(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
    private fun filler(i: Int) = "\u5f53\u524d\u7f51\u9875:https://news.example.com/$i\n" + "\u65e0\u5173\u7684\u65b0\u95fb\u6b63\u6587\u3002".repeat(700)

    /** \u4e24\u4e2a\u8bcd\u6761\u9875\u8bfb\u5728\u524d\u9762,\u540e\u9762\u53c8\u8bfb\u4e86\u5f88\u591a\u9875:\u65e7\u7684\u300c\u6700\u8fd1 3 \u5c4f\u300d\u7a97\u53e3\u91cc\u5df2\u7ecf\u6ca1\u6709\u5b83\u4eec\u3002 */
    private fun ledger(): EvidenceLedger = EvidenceLedger().apply {
        add(2, ObsKind.Read, "https://wiki.example.com/\u957f\u6c5f", 1, "\u7f51\u9875\u6b63\u6587(https://wiki.example.com/\u957f\u6c5f)\n\u957f\u6c5f\u5168\u957f 6300 \u516c\u91cc,\u662f\u4e9a\u6d32\u7b2c\u4e00\u957f\u6cb3")
        add(4, ObsKind.Read, "https://wiki.example.com/\u9ec4\u6cb3", 2, "\u7f51\u9875\u6b63\u6587(https://wiki.example.com/\u9ec4\u6cb3)\n\u9ec4\u6cb3\u5168\u957f 5464 \u516c\u91cc")
        for (i in 1..20) add(4 + i, ObsKind.Read, "https://news.example.com/$i", 2L + i, filler(i))
    }

    @Test fun earlyPagesRelevantToTheAnswerAreChosen() {
        val l = ledger()
        val chosen = l.forAnswer(goal, answer)
        assertTrue(chosen.any { "6300" in it.text } && chosen.any { "5464" in it.text })
        // \u9009\u4e2d\u7684\u6309\u8bfb\u5230\u7684\u5148\u540e\u6392;\u4e0d\u6cbe\u8fb9\u7684\u53ea\u6709\u6700\u8fd1\u8bfb\u7684\u4e00\u6761
        assertEquals(chosen.sortedBy { it.step }, chosen)
        assertEquals(listOf(2, 4, 24), chosen.map { it.step })
        assertEquals(true, Grounding.check(goal, answer, chosen.map { it.text }).found)
        // \u4ea4\u7ed9\u6838\u67e5\u6a21\u578b\u7684\u662f\u8282\u9009:\u603b\u5b57\u6570\u6709\u4e0a\u9650,\u542b\u6709\u56de\u7b54\u4e8b\u5b9e\u7684\u884c\u90fd\u5728
        val shown = Verifier.excerpts(goal, answer, chosen, EvidenceLedger.EXCERPT_CHARS)
        assertTrue(shown.sumOf { it.text.length } <= EvidenceLedger.EXCERPT_CHARS)
        assertTrue(shown.any { "\u957f\u6c5f\u5168\u957f 6300 \u516c\u91cc" in it.text } && shown.any { "\u9ec4\u6cb3\u5168\u957f 5464 \u516c\u91cc" in it.text })
    }

    @Test fun verifierPassesOnPagesReadLongAgo() = runTest {
        val m = FakeModel(reply(pass))
        val e = Evidence(freshOf(filler(20)), null, ledger(), listOf("\u7b2c24\u6b65 web_observe() \u751f\u6548"), protected = false)
        val v = Verifier(m, null).verify(goal, criteria, answer, e)
        assertEquals(Verdict.Pass, v.verdict)
        val body = (m.requests.single().single().parts.single() as Part.Text).text
        // \u5e26\u6765\u5904:\u7b2c\u51e0\u6b65\u3001\u54ea\u79cd\u6765\u6e90\u3001\u54ea\u4e2a\u7f51\u5740
        assertTrue(body, "\"step\":2" in body && "\"kind\":\"read\"" in body && "wiki.example.com" in body)
    }

    // \u8d26\u672c\u53ea\u8bc1\u5f97\u4e86\u8bfb\u5230\u8fc7\u7684:\u56de\u7b54\u91cc\u6ca1\u8bfb\u5230\u8fc7\u7684\u6570,\u8d26\u672c\u6311\u591a\u5c11\u90fd\u8bc1\u4e0d\u4e86
    @Test fun ledgerCannotVouchForWhatWasNeverRead() = runTest {
        val wrong = "\u957f\u6c5f\u66f4\u957f:\u957f\u6c5f 6397 \u516c\u91cc,\u9ec4\u6cb3 5464 \u516c\u91cc\n\u4f9d\u636e: \u300c\u957f\u6c5f\u5168\u957f 6397 \u516c\u91cc\u300d\u300c\u9ec4\u6cb3\u5168\u957f 5464 \u516c\u91cc\u300d"
        val l = ledger()
        assertFalse(l.forAnswer(goal, wrong).any { "6397" in it.text })
        val v = Verifier(FakeModel(reply(pass)), null).verify(goal, criteria, wrong,
            Evidence(freshOf(filler(20)), null, l, emptyList(), protected = false))
        assertEquals(Verdict.CannotVerify, v.verdict)
        assertEquals(Verifier.NOT_IN_READS, v.reason)
        assertTrue(v.notFound.toString(), v.notFound.any { "6397" in it })
        assertFalse(Checks.grounded(wrong, l.forAnswer(goal, wrong).map { it.text }, 2, goal))
    }

    // \u52a9\u624b\u81ea\u5df1\u6253\u8fdb\u8f93\u5165\u6846\u7684\u5b57(\u56de\u663e)\u4e0d\u7ed9\u56de\u7b54\u4f5c\u8bc1
    @Test fun typedEchoCannotVouch() = runTest {
        val l = EvidenceLedger().apply {
            noteTyped("\u957f\u6c5f 6300 \u516c\u91cc")
            add(3, ObsKind.Read, "com.example.search", 1, "\u5f53\u524d App:com.example.search\n\u957f\u6c5f 6300 \u516c\u91cc\n\u6ca1\u6709\u627e\u5230\u76f8\u5173\u7ed3\u679c")
        }
        assertFalse(l.forAnswer(goal, answer).any { "6300" in it.text })
        val v = Verifier(FakeModel(reply(pass)), null).verify(goal, criteria, answer, Evidence(freshOf(""), null, l, emptyList(), protected = false))
        assertEquals(Verdict.CannotVerify, v.verdict)
    }

    // \u8fdb\u8d26\u524d\u8131\u654f:Key\u3001\u4e00\u6b21\u6027\u9a8c\u8bc1\u7801\u4e0d\u7559\u539f\u6587,\u4e5f\u5c31\u8bc1\u4e0d\u4e86
    @Test fun secretsAndCodesAreRedactedBeforeTheyEnter() {
        val key = "sk-" + "a".repeat(30)
        val l = EvidenceLedger().apply { add(1, ObsKind.Read, null, 1, "\u77ed\u4fe1:\u60a8\u7684\u9a8c\u8bc1\u7801 482913,5 \u5206\u949f\u5185\u6709\u6548\n\u5bc6\u94a5 $key") }
        val t = l.all.single().text
        assertFalse(t, "482913" in t || key in t)
        assertTrue(t, "\u9a8c\u8bc1\u7801 ${Redactor.MASK}" in t)
        assertFalse(Grounding.check("\u6211\u7684\u9a8c\u8bc1\u7801\u662f\u591a\u5c11", "\u9a8c\u8bc1\u7801\u662f 482913", l.forAnswer("\u6211\u7684\u9a8c\u8bc1\u7801\u662f\u591a\u5c11", "\u9a8c\u8bc1\u7801\u662f 482913").map { it.text }).found == true)
    }

    @Test fun boundedByTotalSizeOldestFirstAndDeduplicated() {
        val l = EvidenceLedger(capChars = 10_000)
        for (i in 1..5) l.add(i, ObsKind.Read, null, i.toLong(), "\u7b2c${i}\u5c4f\n" + "\u5b57".repeat(3_000))
        assertEquals(listOf(3, 4, 5), l.all.map { it.step })
        // \u540c\u6837\u7684\u539f\u6587\u53ea\u7559\u6700\u8fd1\u4e00\u6b21,\u6765\u5904\u8ddf\u7740\u66f4\u65b0
        l.add(9, ObsKind.Read, null, 9, "\u7b2c4\u5c4f\n" + "\u5b57".repeat(3_000))
        assertEquals(listOf(3, 5, 9), l.all.map { it.step })
        assertEquals(9L, l.all.last().atMs)
    }

    // \u8bc4\u6d4b\u7684\u6838\u5bf9\u548c\u6838\u67e5\u515c\u5e95\u4ece\u540c\u4e00\u4efd\u8bb0\u5f55\u3001\u540c\u4e00\u4e2a\u6311\u6cd5\u62ff\u8bc1\u636e:\u4e24\u8fb9\u5bf9\u540c\u4e00\u4e2a\u56de\u7b54\u7684\u770b\u6cd5\u4e00\u81f4
    @Test fun evalAndVerifierReadTheSameLedger() {
        fun page(step: Int, url: String, text: String) =
            RunEvent.ToolResult(step.toLong(), step, "web_read_page", """{"ok":true,"url":"$url","text":"$text"}""", null, null)
        val events = listOf(RunEvent.TaskStarted(0, goal, "m")) +
            page(2, "https://wiki.example.com/cj", "\u957f\u6c5f\u5168\u957f 6300 \u516c\u91cc") + page(4, "https://wiki.example.com/hh", "\u9ec4\u6cb3\u5168\u957f 5464 \u516c\u91cc") +
            (1..8).map { page(4 + it, "https://news.example.com/$it", "\u65e0\u5173\u7684\u65b0\u95fb\u6b63\u6587 \u7b2c${it}\u7bc7") } +
            RunEvent.ModelReply(30, 13, "", "finish", """{"answer":${kotlinx.serialization.json.JsonPrimitive(answer)}}""", null, null, null) +
            RunEvent.Verifier(31, "pass", "{}", 13)
        val (v, f) = RecordedVerifications.pairs(events).single()
        for ((a, ok) in listOf(answer to true, answer.replace("6300", "6397") to false)) {
            val forVerifier = RecordedVerifications.ledgerSources(events, v, f, goal, a)
            val forEval = RunFacts.evidence(events, RECORDED_TOOLS, goal, a)
            assertEquals(a, ok, Grounding.check(goal, a, forVerifier).found == true)
            assertEquals(a, ok, Checks.grounded(a, forEval, 2, goal))
        }
    }

    // ---------- \u503c\u5c5e\u4e8e\u54ea\u4e2a\u4e1c\u897f:\u6838\u67e5\u6a21\u578b\u5224,\u4ee3\u7801\u4fdd\u8bc1\u5b83\u770b\u5f97\u5230\u6765\u5904 ----------

    private val shopGoal = "\u534e\u4e3a\u624b\u73af 9 \u5356\u591a\u5c11\u94b1"
    private fun shop(): EvidenceLedger = EvidenceLedger().apply {
        add(2, ObsKind.Read, "https://shop.example.com/a", 1, "\u7f51\u9875\u6b63\u6587\n\u5c0f\u7c73\u624b\u73af 9\n\u552e\u4ef7 ¥299", title = "\u5c0f\u7c73\u624b\u73af 9")
        add(6, ObsKind.Read, "https://shop.example.com/b", 2, "\u7f51\u9875\u6b63\u6587\n\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥399", title = "\u534e\u4e3a\u624b\u73af 9")
    }
    private val shopCriteria = Criteria(listOf("\u56de\u7b54\u7ed9\u51fa\u534e\u4e3a\u624b\u73af 9 \u7684\u552e\u4ef7"), "read", fallback = false)
    private val shopPass = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u534e\u4e3a\u624b\u73af 9 \u7684\u552e\u4ef7", "status": "met", "quote": "¥299"}], "verdict": "pass", "reason": "\u6709"}"""
    private val shopUnmet = """{"checks": [{"criterion": "\u56de\u7b54\u7ed9\u51fa\u534e\u4e3a\u624b\u73af 9 \u7684\u552e\u4ef7", "status": "unmet", "quote": "¥299"}], "verdict": "fail", "reason": "¥299 \u662f\u5c0f\u7c73\u624b\u73af 9 \u90a3\u4e00\u9875\u7684"}"""

    /** \u4ea4\u7ed9\u6838\u67e5\u6a21\u578b\u7684\u8d26\u672c\u6761\u76ee(JSON)\u3002 */
    private fun shownLedger(m: FakeModel) = (m.requests.single().single().parts.first() as Part.Text).text
        .let { kotlinx.serialization.json.Json.parseToJsonElement(it.substring(it.indexOf('{'))) }
        .let { (it as kotlinx.serialization.json.JsonObject)["ledger"] as kotlinx.serialization.json.JsonArray }
        .map { e -> (e as kotlinx.serialization.json.JsonObject).mapValues { (it.value as kotlinx.serialization.json.JsonPrimitive).content } }

    // \u53cd\u4f8b:A \u9875\u7684 ¥299 \u8bf4\u6210 B \u7684\u4ef7\u683c\u3002\u4ee3\u7801\u53ea\u6838\u5b57\u9762(¥299 \u786e\u5b9e\u8bfb\u5230\u8fc7),\u5c5e\u4e8e\u8c01\u7531\u6838\u67e5\u6a21\u578b\u5224:
    // \u5b83\u62ff\u5230\u4e24\u9875\u5404\u81ea\u7684\u6765\u5904(\u7f51\u5740\u3001\u6807\u9898\u3001\u7b2c\u51e0\u6b65)\u548c\u4ef7\u683c\u90a3\u4e00\u884c,\u63d0\u793a\u8bcd\u8bf4\u6e05\u4e86\u8fd9\u6761\u89c4\u5219
    @Test fun valueFromAnotherPageIsTheModelsCallWithProvenance() = runTest {
        val wrong = "\u534e\u4e3a\u624b\u73af 9 \u552e\u4ef7 ¥299\u3002\n\u4f9d\u636e:\u300c¥299\u300d"
        assertEquals(true, Grounding.check(shopGoal, wrong, shop().forAnswer(shopGoal, wrong).map { it.text }).found)
        val m = FakeModel(reply(shopUnmet))
        val v = Verifier(m, null).verify(shopGoal, shopCriteria, wrong, Evidence(freshOf("\u7f51\u9875\u6807\u9898:\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥399"), null, shop(), emptyList(), protected = false))
        assertEquals(Verdict.Fail, v.verdict)
        val shown = shownLedger(m)
        val a = shown.single { it["where"] == "https://shop.example.com/a" }
        assertEquals("\u5c0f\u7c73\u624b\u73af 9", a["title"]); assertEquals("2", a["step"]); assertTrue(a["text"]!!, "\u5c0f\u7c73\u624b\u73af 9\n\u552e\u4ef7 ¥299" in a["text"]!!)
        // \u540e\u6765\u8bfb\u7684\u90a3\u4e00\u9875(\u56de\u7b54\u8bf4\u7684\u90a3\u4e2a\u4e1c\u897f)\u4e5f\u5728
        assertTrue(shown.toString(), shown.any { it["title"] == "\u534e\u4e3a\u624b\u73af 9" && "¥399" in it["text"]!! })
        assertTrue(Verifier.PROMPT, "\u503c\u8981\u5c5e\u4e8e\u56de\u7b54\u8bf4\u7684\u90a3\u4e2a\u4e1c\u897f" in Verifier.PROMPT && "where\u3001title" in Verifier.PROMPT && "\u540c\u4e00\u9875\u4e0a\u53e6\u4e00\u884c" in Verifier.PROMPT)
        // \u5bf9\u7684\u56de\u7b54:\u4ee3\u7801\u548c\u6a21\u578b\u90fd\u653e\u8fc7
        val right = "\u534e\u4e3a\u624b\u73af 9 \u552e\u4ef7 ¥399\u3002\n\u4f9d\u636e:\u300c¥399\u300d"
        val ok = Verifier(FakeModel(reply(shopPass.replace("299", "399"))), null).verify(shopGoal, shopCriteria, right,
            Evidence(freshOf("\u7f51\u9875\u6807\u9898:\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥399"), null, shop(), emptyList(), protected = false))
        assertEquals(Verdict.Pass, ok.verdict)
        assertTrue(Checks.grounded(right, shop().forAnswer(shopGoal, right).map { it.text }, 1, shopGoal))
    }

    // ---------- \u5fc5\u987b\u770b\u7684\u6761\u76ee ----------

    // \u540e\u6765\u8bfb\u5230\u7684\u540c\u4e00\u9875\u53ef\u80fd\u548c\u56de\u7b54\u77db\u76fe:\u90a3\u4e00\u9875\u6700\u8fd1\u7684\u4e00\u6b21\u4e00\u5b9a\u4ea4\u7ed9\u6838\u67e5\u5668
    @Test fun latestReadOfTheAnswersPlaceIsAlwaysIncluded() {
        val l = EvidenceLedger().apply {
            add(2, ObsKind.Read, "https://shop.example.com/b", 1, "\u7f51\u9875\u6807\u9898:\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥299")
            for (i in 3..20) add(i, ObsKind.Read, "https://news.example.com/$i", 2, filler(i))
            add(21, ObsKind.Read, "https://shop.example.com/b", 3, "\u7f51\u9875\u6807\u9898:\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥399(\u5df2\u8c03\u4ef7)")
            for (i in 22..24) add(i, ObsKind.Read, "https://news.example.com/$i", 4, filler(i))
        }
        val chosen = l.forAnswer(shopGoal, "\u534e\u4e3a\u624b\u73af 9 \u552e\u4ef7 ¥299\n\u4f9d\u636e:\u300c¥299\u300d")
        assertEquals(listOf(2, 21, 24), chosen.map { it.step })
    }

    // ---------- \u8f93\u5165\u6846\u56de\u663e\u6309\u63a7\u4ef6\u8ba4 ----------

    @Test fun echoIsJudgedByTheFieldNotTheText() {
        val l = EvidenceLedger().apply {
            noteTyped("\u957f\u6c5f\u957f\u5ea6")
            // \u8f93\u5165\u6846\u6709\u7126\u70b9:\u6846\u91cc\u7684\u5b57\u548c\u4ee5\u5b83\u5f00\u5934\u7684\u8054\u60f3\u884c\u90fd\u4e0d\u7b97
            add(3, ObsKind.Read, "com.example.search", 1, "\u957f\u6c5f\u957f\u5ea6\n\u957f\u6c5f\u957f\u5ea6\u662f 6300 \u516c\u91cc\n\u957f\u6c5f\u957f\u5ea6\u548c\u9ec4\u6cb3\u6bd4", inputs = listOf("\u957f\u6c5f\u957f\u5ea6"), focused = "\u957f\u6c5f\u957f\u5ea6")
            // \u7ed3\u679c\u9875:\u6846\u91cc\u7684\u5b57\u4e0d\u7b97,\u548c\u641c\u7d22\u8bcd\u4e00\u6837\u7684\u7ed3\u679c\u6807\u9898\u7167\u6837\u7b97
            add(5, ObsKind.Read, "com.example.search", 2, "\u957f\u6c5f\u957f\u5ea6\n\u957f\u6c5f\u957f\u5ea6\n\u5168\u957f 6211 \u516c\u91cc", inputs = listOf("\u957f\u6c5f\u957f\u5ea6"))
        }
        val texts = l.forAnswer("\u957f\u6c5f\u6709\u591a\u957f", "\u957f\u6c5f\u957f\u5ea6 6211 \u516c\u91cc").associate { it.step to it.text }
        assertFalse(texts.toString(), texts[3].orEmpty().contains("6300"))
        assertEquals("\u957f\u6c5f\u957f\u5ea6\n\u5168\u957f 6211 \u516c\u91cc", texts[5])
        // \u53ea\u6709\u6846\u91cc\u6709\u7684\u6570,\u8bc1\u4e0d\u4e86
        assertFalse(Grounding.check("\u957f\u6c5f\u6709\u591a\u957f", "\u957f\u6c5f\u957f 6300 \u516c\u91cc", l.forAnswer("\u957f\u6c5f\u6709\u591a\u957f", "\u957f\u6c5f\u957f 6300 \u516c\u91cc").map { it.text }).found == true)
    }

    // ---------- \u8131\u654f ----------

    @Test fun codesNearCodeWordsAreMaskedInEitherDirection() {
        for (raw in listOf("\u9a8c\u8bc1\u7801 4 8 2 9 1 3,5 \u5206\u949f\u5185\u6709\u6548", "482913 \u662f\u60a8\u7684\u767b\u5f55\u9a8c\u8bc1\u7801", "\u77ed\u4fe1 code: 4829", "Your OTP is 7712-3390")) {
            val t = Redactor.evidence(raw)
            assertFalse(t, Regex("\\d(?:[ \\-]?\\d){3,}").containsMatchIn(t))
        }
        // \u548c\u8fd9\u7c7b\u8bcd\u4e0d\u6cbe\u8fb9\u7684\u6570\u7167\u5e38
        assertEquals("\u552e\u4ef7 ¥2026,\u5e93\u5b58 1288 \u4ef6", Redactor.evidence("\u552e\u4ef7 ¥2026,\u5e93\u5b58 1288 \u4ef6"))
    }

    // \u63a5\u7ba1\u65f6\u7528\u6237\u81ea\u5df1\u586b\u8fdb\u8f93\u5165\u6846\u7684\u5b57\u4e0d\u8fdb\u8d26;\u52a9\u624b\u6253\u7684\u7167\u5e38
    @Test fun fieldsFilledByTheUserDuringTakeoverAreNotKept() {
        val l = EvidenceLedger().apply {
            noteTyped("\u5317\u4eac")
            noteTakeover()
            add(9, ObsKind.Read, "com.example.app", 1, "\u624b\u673a\u53f7\n13800138000\n\u5317\u4eac\n\u5df2\u767b\u5f55", inputs = listOf("13800138000", "\u5317\u4eac"))
        }
        assertEquals("\u624b\u673a\u53f7\n\u5317\u4eac\n\u5df2\u767b\u5f55", l.all.single().text)
    }

    // ---------- \u52a9\u624b\u81ea\u5df1\u5199\u7684\u4e1c\u897f\u4e0d\u4f5c\u8bc1 ----------

    @Test fun agentAuthoredOutputCannotVouch() {
        fun reply(step: Int, tool: String, args: String) = RunEvent.ModelReply(step.toLong(), step, "", tool, args, null, null, null)
        fun result(step: Int, tool: String, json: String) = RunEvent.ToolResult(step.toLong(), step, tool, json, null, null)
        val events = listOf(
            reply(1, "run_command", """{"command":"echo 6300"}"""), result(1, "run_command", """{"ok":true,"exitCode":0,"output":"6300\n"}"""),
            reply(2, "write_file", """{"path":"out/a.txt","content":"\u9ec4\u6cb3 5464 \u516c\u91cc"}"""),
            result(2, "write_file", """{"ok":true,"path":"/workspace/out/a.txt","bytesWritten":20,"size":20}"""),
            reply(3, "read_file", """{"path":"out/a.txt"}"""), result(3, "read_file", """{"ok":true,"path":"/workspace/out/a.txt","content":"\u9ec4\u6cb3 5464 \u516c\u91cc"}"""),
        )
        val texts = RunFacts.ledger(events, RECORDED_TOOLS).all.joinToString("\n") { it.text }
        assertFalse(texts, "6300" in texts.replace("\u9000\u51fa\u7801 0", "") || "5464" in texts)
        assertTrue(texts, "/workspace/out/a.txt" in texts)
    }

    // ---------- \u503c\u5c5e\u4e8e\u54ea\u4e2a\u4e1c\u897f(\u7eed):\u4ea4\u7ed9\u6838\u67e5\u6a21\u578b\u7684\u8282\u9009\u7559\u7740\u540d\u5b57\u548c\u503c\u7684\u90a3\u51e0\u884c ----------

    // \u539f\u751f App \u91cc\u540c\u4e00\u4e2a\u5305\u540d\u5148\u540e\u4e24\u9875:\u6765\u5904\u91cc\u6709\u7b2c\u51e0\u6b65,\u4e24\u9875\u5404\u81ea\u7684\u540d\u5b57\u548c\u4ef7\u683c\u90fd\u5728
    @Test fun nativeAppPagesAcrossStepsKeepTheirSteps() = runTest {
        val l = EvidenceLedger().apply {
            add(5, ObsKind.Read, "com.example.shop", 1, "\u5f53\u524d App:com.example.shop\n\u5c0f\u7c73\u624b\u73af 9\n\u552e\u4ef7 ¥299")
            add(7, ObsKind.Read, "com.example.shop", 2, "\u5f53\u524d App:com.example.shop\n\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥399")
        }
        val fresh = "\u5f53\u524d App:com.example.shop\n\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥399"
        val wrong = "\u534e\u4e3a\u624b\u73af 9 \u552e\u4ef7 ¥299\u3002\n\u4f9d\u636e:\u300c¥299\u300d"
        val m = FakeModel(reply(shopUnmet))
        assertEquals(Verdict.Fail, Verifier(m, null).verify(shopGoal, shopCriteria, wrong, Evidence(freshOf(fresh), null, l, emptyList(), protected = false)).verdict)
        val shown = shownLedger(m)
        assertTrue(shown.toString(), shown.any { it["step"] == "5" && "\u5c0f\u7c73\u624b\u73af 9\n\u552e\u4ef7 ¥299" in it["text"]!! })
        assertTrue(shown.toString(), shown.any { it["step"] == "7" && "\u534e\u4e3a\u624b\u73af 9\n\u552e\u4ef7 ¥399" in it["text"]!! })
    }

    // \u4e00\u5c4f\u4e0a\u4e24\u884c\u3001\u6309\u57ce\u5e02\u5217\u7684\u5929\u6c14:\u957f\u9875\u9762\u53ea\u7ed9\u8282\u9009\u65f6,\u5bf9\u4e0a\u7684\u503c\u8fde\u540c\u5b83\u524d\u540e\u7684\u540d\u5b57\u4e00\u8d77\u7559\u4e0b
    @Test fun excerptKeepsTheRowAroundEachValue() {
        val rows = (1..300).joinToString("\n") { "\u65e0\u5173\u7684\u4e00\u884c $it" }
        val page = "\u7f51\u9875\u6b63\u6587\n$rows\n\u5c0f\u7c73\u624b\u73af 9\n¥299\n\u534e\u4e3a\u624b\u73af 9\n¥399\n$rows"
        val e = obs(3, ObsKind.Read, "https://shop.example.com/list", page)
        val shown = Verifier.excerpts("\u5c0f\u7c73\u624b\u73af 9 \u548c\u534e\u4e3a\u624b\u73af 9 \u5404\u591a\u5c11\u94b1", "\u534e\u4e3a\u624b\u73af 9 ¥299\n\u4f9d\u636e:\u300c¥299\u300d", listOf(e), 2_000).single().text
        assertTrue(shown, shown.length < 2_000 && "\u5c0f\u7c73\u624b\u73af 9\n¥299\n\u534e\u4e3a\u624b\u73af 9" in shown && "[\u7701\u7565" in shown)
        val cities = "\u660e\u5929\n\u5317\u4eac \u5c0f\u96e8 12℃/9℃\n\u4e0a\u6d77 \u9634 23℃/17℃\n\u5e7f\u5dde \u591a\u4e91 30℃/20℃\n" + rows
        val c = Verifier.excerpts("\u5317\u4eac\u3001\u4e0a\u6d77\u3001\u5e7f\u5dde\u660e\u5929\u7684\u6700\u9ad8\u6c14\u6e29", "\u5317\u4eac:\u6700\u9ad8 23℃\n\u4f9d\u636e:\u57ce\u5e02\u5217\u8868", listOf(e.copy(text = cities)), 2_000).single().text
        assertTrue(c, "\u5317\u4eac \u5c0f\u96e8 12℃/9℃\n\u4e0a\u6d77 \u9634 23℃/17℃" in c)
        // \u6bcf\u57ce\u4e00\u9875\u65f6,\u9875\u9762\u81ea\u5df1\u7684\u6807\u9898\u4ea4\u7ed9\u6838\u67e5\u6a21\u578b
        val l = EvidenceLedger().apply {
            add(2, ObsKind.Read, "https://weather.example.com/bj", 1, "25\u65e5(\u660e\u5929) \u5c0f\u96e8 12℃/9℃", title = "\u5317\u4eac\u5929\u6c14\u9884\u62a5")
            add(4, ObsKind.Read, "https://weather.example.com/sh", 2, "25\u65e5(\u660e\u5929) \u9634 23℃/17℃", title = "\u4e0a\u6d77\u5929\u6c14\u9884\u62a5")
        }
        val chosen = l.forAnswer("\u5317\u4eac\u3001\u4e0a\u6d77\u660e\u5929\u7684\u6700\u9ad8\u6c14\u6e29", "\u5317\u4eac:\u6700\u9ad8 23℃\n\u4e0a\u6d77:\u6700\u9ad8 12℃\n\u4f9d\u636e:\u5404\u57ce\u5e02\u9884\u62a5\u9875")
        assertEquals(listOf("\u5317\u4eac\u5929\u6c14\u9884\u62a5", "\u4e0a\u6d77\u5929\u6c14\u9884\u62a5"), chosen.map { it.title })
    }

    // \u4e00\u6761\u4e5f\u4e0d\u4e22:\u542b\u6709\u56de\u7b54\u4e8b\u5b9e\u7684\u6761\u76ee\u5f88\u591a\u3001\u5f88\u957f\u65f6,\u6bcf\u6761\u7f29\u77ed,\u4f46\u6bcf\u6761\u90fd\u5728,\u5bf9\u4e0a\u7684\u884c\u90fd\u5728
    @Test fun excerptsNeverDropAnEntryWithAClaim() {
        val entries = (1..20).map { i -> obs(i, ObsKind.Read, "https://x.example.com/$i", "\u5b57".repeat(3_000) + "\n\u4ef7\u683c ${1000 + i} \u5143\n" + "\u5b57".repeat(3_000)) }
        val answer = (1..20).joinToString(",") { "${1000 + it} \u5143" }
        val shown = Verifier.excerpts("", answer, entries, EvidenceLedger.EXCERPT_CHARS)
        assertEquals(20, shown.size)
        assertTrue(shown.sumOf { it.text.length } <= 20 * EvidenceLedger.MIN_EXCERPT + 20 * 40)
        for (i in 1..20) assertTrue(shown[i - 1].text, "\u4ef7\u683c ${1000 + i} \u5143" in shown[i - 1].text)
    }

    // \u4e0d\u8ba4\u8bc6\u7684\u5355\u4f4d\u5404\u7b97\u4e00\u79cd:¥5 + $3 = 8 \u4e0d\u7b97\u6570
    @Test fun unknownUnitsAreTheirOwnDimension() {
        val a = "\u4e00\u5171 8:¥5 + $3 = 8\n\u4f9d\u636e:\u300c¥5\u300d\u300c$3\u300d"
        assertFalse(Grounding.check("", a, listOf("\u95e8\u7968 ¥5", "\u996e\u6599 $3")).found == true)
        assertTrue(Grounding.check("", "\u4e00\u5171 ¥8:¥5 + ¥3 = ¥8\n\u4f9d\u636e:\u300c\u95e8\u7968 ¥5\u300d\u300c\u996e\u6599 ¥3\u300d", listOf("\u95e8\u7968 ¥5", "\u996e\u6599 ¥3")).found == true)
    }

    // \u7801\u7684\u906e\u6321\u4e0d\u78b0\u5e26\u5355\u4f4d\u3001\u5e74\u4efd\u3001\u8d27\u5e01\u7684\u6570
    @Test fun codeMaskingSparesQuantities() {
        assertEquals("\u77ed\u4fe1:2026 \u5e74 10 \u6708\u8d26\u5355 ¥1288,\u5171 3000 \u5143", Redactor.evidence("\u77ed\u4fe1:2026 \u5e74 10 \u6708\u8d26\u5355 ¥1288,\u5171 3000 \u5143"))
        assertFalse(Redactor.evidence("\u77ed\u4fe1\u9a8c\u8bc1\u7801 7712").contains("7712"))
    }
}
