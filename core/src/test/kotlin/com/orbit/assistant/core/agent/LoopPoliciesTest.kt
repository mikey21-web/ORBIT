package com.orbit.assistant.core.agent

import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.tool.placeAfter
import com.orbit.assistant.core.safety.guard.GuardVerdict
import com.orbit.assistant.core.safety.guard.Severity
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.tool.Outcome
import com.orbit.assistant.core.tool.Verb
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4e3b\u5faa\u73af\u7684\u5404\u6761\u7b56\u7565:\u53ea\u770b\u4f20\u8fdb\u53bb\u7684\u5feb\u7167,\u8fd4\u56de\u51b3\u5b9a\u3002 */
class LoopPoliciesTest {
    private fun warn(code: String) = GuardVerdict(code, Severity.Warn, JsonObject(emptyMap()))

    // ---- \u56de\u5408 ----

    @Test fun progressChecksAtHalfAndThreeQuarters() {
        val at = (1..21).filter { TurnPolicy.beforeStep(TurnSnapshot(it, 20)) != null }
        assertEquals(listOf(11, 16), at)
        assertEquals(Feedback.format("progress_check", "used" to 10, "max" to 20, "answer_or_failure" to ANSWER_OR_FAILURE),
            TurnPolicy.beforeStep(TurnSnapshot(11, 20))!!.text)
    }

    @Test fun shortTasksGetNoProgressCheck() {
        assertTrue((1..9).all { TurnPolicy.beforeStep(TurnSnapshot(it, 9)) == null })
    }

    @Test fun emptyReplyIsNudgedOnceThenStops() {
        assertEquals(Feedback["empty_reply"], TurnPolicy.afterEmpty(already = false, truncated = false)!!.text)
        assertEquals(Feedback["truncated_reply"], TurnPolicy.afterEmpty(already = false, truncated = true)!!.text)
        assertNull(TurnPolicy.afterEmpty(already = true, truncated = false))
        assertEquals(FailKind.Model, StopRules.noAnswer().kind)
    }

    @Test fun unconfirmedNudgeListsTheItems() {
        val n = TurnPolicy.unconfirmed(listOf("¥89", "\u300c\u5df2\u53d1\u9001\u300d"))
        assertEquals(Feedback["unconfirmed_source"], n.source)
        assertTrue(n.text, "- ¥89\n- \u300c\u5df2\u53d1\u9001\u300d" in n.text)
    }

    @Test fun languageNudgeNamesBothSidesAndTheRules() {
        val n = TurnPolicy.language(ReplyLanguage.Mismatch(ReplyLanguage.CHINESE, ReplyLanguage.Family("Latin script")))
        assertEquals(Feedback["language_source"], n.source)
        assertTrue(n.text, "mostly in Chinese" in n.text && "is in Latin script" in n.text)
        assertTrue(n.text, "Translate what you read" in n.text && "\"translation (original)\"" in n.text && "Do not change any value" in n.text)
    }

    @Test fun finalTurnOffersOnlyReportFailure() {
        val specs = listOf("ask_user", "end_not_done", "phone_tap").map { ToolSpec(it, "", "{}") }
        val verbs = mapOf("ask_user" to Verb.AskUser, "end_not_done" to Verb.EndNotDone, "phone_tap" to Verb.Tap)
        assertEquals(listOf("end_not_done"), TurnPolicy.finalTools(specs, verbs::get).map { it.name })
        assertEquals(Feedback["final_turn"], TurnPolicy.finalTurn().text)
    }

    // ---- \u505c\u6b62 ----

    @Test fun giveUpEndsBeforeGuardStop() {
        val stop = GuardVerdict("no_progress", Severity.Stop, JsonObject(emptyMap()))
        assertEquals(FailKind.GaveUp, (StopRules.afterAction(Outcome.Failure("x"), stop) as TaskState.Failed).kind)
        assertEquals(FailKind.Guard, (StopRules.afterAction(null, stop) as TaskState.Failed).kind)
        assertNull(StopRules.afterAction(null, null))
    }

    @Test fun finalTurnWithoutCallIsStepLimit() {
        assertEquals(StopRules.stepLimit(3), StopRules.afterFinalTurn(null, 3))
        assertEquals(FailKind.StepLimit, StopRules.stepLimit(3).kind)
    }

    @Test fun modelFailureReasons() {
        assertTrue("503" in StopRules.modelFailed(ModelError.Server(503)).reason)
        assertEquals("\u6a21\u578b\u8c03\u7528\u5f02\u5e38:boom", StopRules.modelFailed(IllegalStateException("boom")).reason)
        val task = StopRules.modelFailed(ModelError.TaskBudgetExceeded(5, 5)) as TaskState.Failed
        assertEquals(FailKind.TokenLimit, task.kind)
        assertTrue(task.reason.contains("5"))
        val daily = StopRules.modelFailed(ModelError.DailyBudgetExceeded("\u670d\u52a1\u5546\u7532", 10_000, 10_000)) as TaskState.Failed
        assertEquals(FailKind.TokenLimit, daily.kind)
        assertTrue(daily.reason.contains("\u670d\u52a1\u5546\u7532") && daily.reason.contains("\u672c\u5730\u65e5\u671f"))
    }

    // ---- \u5361\u4f4f\u63d0\u9192 ----

    @Test fun giveUpAdviceFromSecondStuckWarning() {
        val (s1, a1) = StuckAdvice.next(StuckState(), StuckInput(listOf(warn("no_progress")), null, "com.x"))
        assertNull(a1)
        val (s2, a2) = StuckAdvice.next(s1, StuckInput(listOf(warn("read_loop")), null, "com.x"))
        assertEquals(2, s2.warnings)
        assertEquals(Feedback.format("give_up_advice", "answer_or_failure" to ANSWER_OR_FAILURE), a2)
        // \u4e0d\u662f\u5361\u4f4f\u7c7b\u7684\u7ed3\u8bba\u4e0d\u7b97
        assertNull(StuckAdvice.next(StuckState(), StuckInput(listOf(warn("too_many_failures")), null, null)).second)
    }

    @Test fun progressResetsStuckAdviceHistory() {
        val first = StuckAdvice.next(StuckState(), StuckInput(listOf(warn("no_progress")), null, "com.x")).first
        val (afterProgress, advice) = StuckAdvice.next(first, StuckInput(listOf(warn("no_progress")), null, "com.x", progressed = true))
        assertEquals(1, afterProgress.warnings)
        assertNull(advice)
    }

    @Test fun revisitingOldStatesSuggestsAQuestionWhenUserChoiceIsMissing() {
        val first = StuckAdvice.next(StuckState(), StuckInput(listOf(warn("no_new_state")), null, "com.x")).first
        val advice = StuckAdvice.next(first, StuckInput(listOf(warn("no_new_state")), null, "com.x")).second
        assertTrue(advice.orEmpty().contains("ask_user"))
    }

    @Test fun repeatedInputCountsPerPlace() {
        var s = StuckState()
        fun type(place: String): String? = StuckAdvice.next(s, StuckInput(emptyList(), "\u5496\u5561", place)).also { s = it.first }.second
        assertNull(type("com.a"))
        assertNull(type("com.b"))
        assertNull(type("com.a"))
        val advice = StuckAdvice.next(s, StuckInput(listOf(warn("no_progress")), "\u5496\u5561", "com.a")).second
        assertEquals(Feedback.format("repeated_input_advice", "text" to "\u5496\u5561", "times" to 3, "answer_or_failure" to ANSWER_OR_FAILURE), advice)
    }

    @Test fun typedTextOnlyForSucceededNonSecretInput() {
        val args = buildJsonObject { put("text", " \u5496\u5561 ") }
        val ok = buildJsonObject { put("ok", true); put("secret", false) }
        assertEquals("\u5496\u5561", StuckAdvice.typedText(Verb.TypeText, args, ok))
        assertNull(StuckAdvice.typedText(Verb.TypeText, args, buildJsonObject { put("ok", true) }))
        assertNull(StuckAdvice.typedText(Verb.TypeText, args, buildJsonObject { put("ok", false); put("secret", false) }))
        assertNull(StuckAdvice.typedText(Verb.Tap, args, ok))
        assertNull(StuckAdvice.typedText(Verb.TypeText, args, null))
    }

    // ---- \u7ed3\u679c\u4e4b\u540e\u7684\u8bf4\u660e ----

    @Test fun imageNotes() {
        assertEquals(Feedback["recalled_note"], NoticePolicy.imageNote(Verb.ViewPastScreens, false))
        assertEquals(Feedback["file_image_note"], NoticePolicy.imageNote(Verb.ReadFile, true))
        assertEquals(Feedback["screenshot_note"], NoticePolicy.imageNote(Verb.Observe, false))
        assertEquals(Feedback["action_frame_note"], NoticePolicy.imageNote(Verb.Tap, false))
    }

    @Test fun knowledgeLookups() {
        assertEquals(listOf(KnowledgeLookup.App("com.x")), NoticePolicy.knowledgeAfter(Verb.Observe, Place.app("com.x"), true))
        // \u6253\u5f00\u4e00\u4e2a App \u540e\u4e5f\u8981\u8865\u5b83\u7684\u8d44\u6599(\u6ca1\u5728\u5f00\u5c40 top 3 \u91cc\u7684,\u9760\u8fd9\u91cc\u8865\u8fdb\u6765)
        assertEquals(listOf(KnowledgeLookup.App("com.x")), NoticePolicy.knowledgeAfter(Verb.LaunchApp, Place.app("com.x"), true))
        assertEquals(listOf(KnowledgeLookup.Site("example.com")), NoticePolicy.knowledgeAfter(Verb.Observe, Place.site("WWW.Example.com"), true))
        assertEquals(listOf(KnowledgeLookup.Site("shop.example.com")), NoticePolicy.knowledgeAfter(Verb.Navigate, Place.site("shop.example.com"), true))
        assertEquals(emptyList<KnowledgeLookup>(), NoticePolicy.knowledgeAfter(Verb.Navigate, Place.site("shop.example.com"), false))
        // \u52a8\u4f5c\u628a\u4efb\u52a1\u5e26\u5230\u4e86\u522b\u5904,\u53ea\u6709\u770b\u8fc7\u90a3\u91cc\u624d\u627e\u8d44\u6599;\u6253\u5f00\u7f51\u9875\u4e0d\u7b97\u770b\u4e86 App
        assertEquals(emptyList<KnowledgeLookup>(), NoticePolicy.knowledgeAfter(Verb.Tap, Place.app("com.x"), true))
        assertEquals(emptyList<KnowledgeLookup>(), NoticePolicy.knowledgeAfter(Verb.Navigate, Place.app("com.x"), true))
        assertEquals(emptyList<KnowledgeLookup>(), NoticePolicy.knowledgeAfter(Verb.Observe, null, true))
    }

    @Test fun placeFromUrlWhenResultHasNoPlace() {
        val nav = buildJsonObject { put("ok", true); put("url", "https://shop.example.com/a") }
        assertEquals(Place.site("shop.example.com"), placeAfter(Verb.Navigate, nav))
        assertNull(placeAfter(Verb.Tap, nav))
    }

    // ---- \u538b\u7f29\u65f6\u673a ----

    @Test fun compressionReportedOnlyWhenFoldingChanges() {
        var s = CompactionState()
        fun send(folded: Int) = CompactionPolicy.sent(s, folded).also { s = it.first }.second
        assertFalse(send(0))
        assertTrue(send(2))
        assertFalse(send(2))
        assertTrue(send(3))
        s = s.copy(aggressive = true)
        assertTrue(send(3))
    }

    @Test fun overflowRetriesOncePerEventOnlyIfItShrinks() {
        val (s, again) = CompactionPolicy.overflow(CompactionState(), retried = false) { true }
        assertTrue(again && s.aggressive)
        assertFalse(CompactionPolicy.overflow(CompactionState(), retried = false) { false }.second)
        // \u5df2\u662f\u72e0\u538b\u7f29\u7684\u4efb\u52a1\u518d\u6b21\u8d85\u957f:\u5386\u53f2\u957f\u4e86\u3001\u538b\u5f97\u66f4\u5c0f\u5c31\u518d\u91cd\u53d1\u4e00\u6b21
        assertTrue(CompactionPolicy.overflow(s, retried = false) { true }.second)
        // \u540c\u4e00\u6b21\u8d85\u957f\u5df2\u7ecf\u91cd\u53d1\u8fc7:\u4e0d\u518d\u7b97\u3001\u4e0d\u518d\u53d1
        assertFalse(CompactionPolicy.overflow(s, retried = true) { error("\u4e0d\u8be5\u518d\u7b97") }.second)
    }

    // ---- \u91cd\u8bd5 ----

    private val fixed = RetryPolicy(jitter = { 1.0 })

    @Test fun retriesOnlyTransientErrors() {
        assertEquals(1000L, fixed.delayFor(ModelError.Network(), 0))
        assertEquals(1000L, fixed.delayFor(ModelError.Server(503), 0))
        assertEquals(1000L, fixed.delayFor(ModelError.RateLimited(null), 0))
        assertEquals(1000L, fixed.delayFor(ModelError.StreamCut(), 0))
        assertEquals("stream_cut", RetryPolicy.label(ModelError.StreamCut()))
        for (e in listOf(ModelError.Server(400), ModelError.Server(404), ModelError.Auth(), ModelError.QuotaExceeded(),
            ModelError.ModelNotFound(), ModelError.ContentRefused(), ModelError.BadResponse(), ModelError.ContextTooLong(), IllegalStateException())) {
            assertNull("$e", fixed.delayFor(e, 0))
        }
    }

    @Test fun backoffDoublesUpToCapAndStopsAfterMaxRetries() {
        val p = RetryPolicy(maxRetries = 5, jitter = { 1.0 })
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 8000L), (0..4).map { p.delayFor(ModelError.Network(), it) })
        assertNull(p.delayFor(ModelError.Network(), 5))
    }

    @Test fun jitterKeepsHalfTheWait() {
        assertEquals(500L, RetryPolicy(jitter = { 0.0 }).delayFor(ModelError.Network(), 0))
        assertEquals(750L, RetryPolicy(jitter = { 0.5 }).delayFor(ModelError.Network(), 0))
    }

    @Test fun taskWaitBudgetStopsRetrying() {
        val p = RetryPolicy(jitter = { 1.0 }, taskWaitBudgetMs = 2500)
        assertEquals(1000L, p.delayFor(ModelError.Network(), 0, waitedInTaskMs = 1500))
        assertNull(p.delayFor(ModelError.Network(), 0, waitedInTaskMs = 1600))
        assertNull(p.delayFor(ModelError.RateLimited(5000), 0))
        assertNull(RetryPolicy.NONE.delayFor(ModelError.Server(503), 0))
    }

    @Test fun retryAfterIsHonouredAndCapped() {
        assertEquals(5000L, fixed.delayFor(ModelError.RateLimited(5000), 0))
        assertEquals(1_000L, fixed.delayFor(ModelError.RateLimited(0), 0))
        assertEquals(30_000L, fixed.delayFor(ModelError.RateLimited(600_000), 0))
        assertNull(fixed.delayFor(ModelError.RateLimited(5000), 3))
    }
}
