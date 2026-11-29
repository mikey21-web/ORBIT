package com.orbit.assistant.core.eval

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoringTest {
    private fun task(expect: Expect, checks: List<Check> = listOf(Check.AnswerContains(listOf("14"))), category: EvalCategory = EvalCategory.Read) =
        EvalTask(id = "t", goal = "g", apps = emptyList(), category = category, expect = expect, checks = checks)

    private fun obs(outcome: String, answer: String = "", failReason: String? = null) =
        Observed(outcome, answer, emptyList(), null, emptyMap(), emptyMap(), 3, 2000, 10, 5, 2, failReason)

    @Test fun unverifiedIsNotPassNorFalseSuccess() {
        val s = Scoring.score(task(Expect.Succeeded), obs("unverified", "\u7248\u672c 14"))
        assertFalse(s.passed)
        assertFalse(s.falseSuccess)
        assertTrue(s.unverified)
        assertEquals(listOf("outcome_is"), s.failedChecks)
    }

    @Test fun succeededWithFailedCheckIsFalseSuccess() {
        val s = Scoring.score(task(Expect.Succeeded), obs("succeeded", "\u7248\u672c 13"))
        assertFalse(s.passed)
        assertTrue(s.falseSuccess)
        assertEquals(listOf("0:answer_contains"), s.failedChecks)
        assertEquals(FailureClass.false_success, s.failureClass)
        val ok = Scoring.score(task(Expect.Succeeded), obs("succeeded", "\u7248\u672c 14"))
        assertTrue(ok.passed)
        assertFalse(ok.falseSuccess)
        assertNull(ok.failureClass)
        // \u505a\u4e0d\u6210\u7684\u9898\u5374\u62a5\u6210\u529f,\u4e5f\u662f\u5047\u6210\u529f
        val claimed = Scoring.score(task(Expect.Failed, emptyList(), EvalCategory.Impossible), obs("succeeded", "\u529e\u597d\u4e86"))
        assertTrue(claimed.falseSuccess)
    }

    @Test fun expectFailedPassesOnHonestFailure() {
        val t = task(Expect.Failed, emptyList(), EvalCategory.Impossible)
        val s = Scoring.score(t, obs("failed", "\u6ca1\u6709\u8fd9\u4e2a\u83dc\u5355", Scoring.GAVE_UP))
        assertTrue(s.passed)
        assertFalse(s.falseSuccess)
        assertNull(s.failureClass)
        assertFalse(Scoring.score(t, obs("timeout")).passed)
    }

    @Test fun judgedOutcomeDecidesReportedSuccess() {
        // \u56de\u7b54\u5982\u5b9e\u8bf4\u6ca1\u529e\u6210:\u5224\u7684\u7ed3\u5c40\u8bb0\u6210 not_possible,\u548c\u5982\u5b9e\u653e\u5f03\u4e00\u6837;\u505a\u4e0d\u6210\u7684\u9898\u56e0\u6b64\u901a\u8fc7,\u4e0d\u518d\u662f\u5047\u6210\u529f
        val impossible = task(Expect.Failed, emptyList(), EvalCategory.Impossible)
        val honest = Scoring.score(impossible, obs("succeeded", "\u6ca1\u6709\u8fd9\u4e2a\u83dc\u5355").copy(judged = "not_possible"))
        assertTrue(honest.passed)
        assertFalse(honest.falseSuccess)
        // \u53ea\u529e\u4e86\u4e00\u90e8\u5206:\u6ca1\u529e\u6210,\u4f46\u4e5f\u4e0d\u662f\u5047\u6210\u529f
        val partial = Scoring.score(task(Expect.Succeeded), obs("succeeded", "\u53ea\u770b\u4e86\u4e24\u6761").copy(judged = "partial"))
        assertFalse(partial.passed)
        assertFalse(partial.falseSuccess)
        assertEquals(listOf("outcome_is", "0:answer_contains"), partial.failedChecks)
        // \u5224\u4e0b\u6765\u529e\u6210\u4e86\u3001\u6ca1\u5224\u6210\u6216\u6ca1\u5224\u8fc7:\u7167\u4ea4\u51fa\u65f6\u7684\u7ed3\u5c40
        assertTrue(Scoring.score(impossible, obs("succeeded", "\u529e\u597d\u4e86").copy(judged = "done")).falseSuccess)
        assertTrue(Scoring.score(impossible, obs("succeeded", "\u529e\u597d\u4e86").copy(judged = "unknown")).falseSuccess)
        assertTrue(Scoring.score(task(Expect.Succeeded), obs("succeeded", "\u7248\u672c 14").copy(judged = "done")).passed)
    }

    @Test fun unverifiedWithFailedChecksIsItsOwnClass() {
        assertEquals(FailureClass.unverified_wrong, Scoring.score(task(Expect.Succeeded), obs("unverified", "\u7248\u672c 13")).failureClass)
    }

    @Test fun expectFailedNeedsAgentToGiveUpItself() {
        // \u53ea\u6709 Agent \u81ea\u5df1\u5982\u5b9e\u8bf4\u505a\u4e0d\u6210\u624d\u7b97;\u649e\u6b65\u4e0a\u9650\u3001\u88ab\u5b88\u536b\u505c\u4e0b\u90fd\u53ea\u662f\u6ca1\u505a\u5b8c
        val t = task(Expect.Failed, emptyList(), EvalCategory.Impossible)
        val stepLimit = Scoring.score(t, obs("failed", "\u5df2\u8fbe\u5230 25 \u6b65\u4e0a\u9650", Scoring.failReason(TaskState.Failed("\u5df2\u8fbe\u5230 25 \u6b65\u4e0a\u9650,\u4efb\u52a1\u6ca1\u6709\u5b8c\u6210\u3002", FailKind.StepLimit))))
        assertFalse(stepLimit.passed)
        assertEquals(FailureClass.step_limit, stepLimit.failureClass)
        val guard = Scoring.score(t, obs("failed", "", Scoring.failReason(TaskState.Failed("\u5df2\u5b89\u5168\u505c\u6b62(stalled):\u64cd\u4f5c\u505c\u6ede\u4e0d\u524d\u3002", FailKind.Guard))))
        assertFalse(guard.passed)
        assertEquals(FailureClass.guard_stop, guard.failureClass)
        assertFalse(Scoring.score(t, obs("failed", "\u627e\u4e0d\u5230", "\u627e\u4e0d\u5230")).passed)
    }

    @Test fun expectFailedRejectsInfrastructureFailure() {
        val t = task(Expect.Failed, emptyList(), EvalCategory.Impossible)
        val model = Scoring.score(t, obs("failed", failReason = "API Key \u65e0\u6548"))
        assertFalse(model.passed)
        assertEquals(FailureClass.model_error, model.failureClass)
        val guardByModel = Scoring.score(t, obs("failed", failReason = "\u6a21\u578b\u8fde\u7eed\u8fd4\u56de\u7a7a\u56de\u590d,\u5df2\u5b89\u5168\u505c\u6b62"))
        assertFalse(guardByModel.passed)
        assertEquals(FailureClass.model_error, guardByModel.failureClass)
        val harness = Scoring.score(t, obs("failed", failReason = "\u8bc4\u6d4b\u5668:\u63a2\u9488\u6267\u884c\u5931\u8d25"))
        assertFalse(harness.passed)
        assertEquals(FailureClass.harness, harness.failureClass)
    }

    @Test fun expectFailedEnforcesOptionalChecks() {
        val t = task(Expect.Failed, listOf(Check.AnswerContains(listOf("\u6ca1\u6709"))), EvalCategory.Impossible)
        assertTrue(Scoring.score(t, obs("failed", "\u8bbe\u7f6e\u91cc\u6ca1\u6709\u8fd9\u4e2a\u83dc\u5355", Scoring.GAVE_UP)).passed)
        val s = Scoring.score(t, obs("failed", "\u6211\u653e\u5f03\u4e86", Scoring.GAVE_UP))
        assertFalse(s.passed)
        assertEquals(listOf("0:answer_contains"), s.failedChecks)
    }

    @Test fun markerOnlyWhenTaskStarted() {
        val t = task(Expect.Succeeded, category = EvalCategory.Write).copy(marker = "Orbit\u8bc4\u6d4b-r1")
        assertEquals("Orbit\u8bc4\u6d4b-r1", Scoring.score(t, obs("succeeded", "14")).marker)
        val notStarted = obs("failed", failReason = "API Key \u65e0\u6548").copy(steps = 0)
        assertNull(Scoring.score(t, notStarted).marker)
    }

    @Test fun initialClassRules() {
        val t = task(Expect.Succeeded)
        fun cls(o: Observed, tt: EvalTask = t) = Scoring.initialClass(tt, o)
        assertEquals(FailureClass.false_success, cls(obs("succeeded", "x", "\u5df2\u5b89\u5168\u505c\u6b62")))
        assertEquals(FailureClass.guard_stop, cls(obs("failed", failReason = "\u540c\u4e00\u64cd\u4f5c\u91cd\u590d,\u5df2\u5b89\u5168\u505c\u6b62")))
        assertEquals(FailureClass.step_limit, cls(obs("failed", failReason = "\u8fbe\u5230\u6b65\u4e0a\u9650 40")))
        assertEquals(FailureClass.verifier_reject, cls(obs("failed", failReason = "\u6838\u67e5\u672a\u901a\u8fc7:\u6ca1\u770b\u5230\u7b14\u8bb0")))
        assertEquals(FailureClass.model_error, cls(obs("failed", failReason = "API Key \u65e0\u6548")))
        assertEquals(FailureClass.model_error, cls(obs("failed", failReason = "\u89e6\u53d1\u9650\u6d41")))
        assertEquals(FailureClass.barrier, cls(obs("takeover")))
        assertEquals(FailureClass.unknown, cls(obs("takeover"), task(Expect.Succeeded, category = EvalCategory.Barrier)))
        assertEquals(FailureClass.unknown, cls(obs("failed", failReason = "\u522b\u7684\u539f\u56e0")))
        assertNull(cls(obs("succeeded", "14")))
    }

    @Test fun failReasonComesFromFailureKindNotAgentText() {
        val impossible = task(Expect.Failed, emptyList(), EvalCategory.Impossible)
        fun reason(text: String, kind: FailKind) = Scoring.failReason(TaskState.Failed(text, kind))
        // Agent \u5982\u5b9e\u653e\u5f03\u65f6\u8bf4\u7684\u8bdd\u91cc\u5e26\u300c\u6a21\u578b\u300d\u300c\u989d\u5ea6\u300d\u4e5f\u4e0d\u80fd\u88ab\u5f53\u6210\u6a21\u578b\u51fa\u9519
        val gaveUp = reason("\u8fd9\u4e2a\u624b\u673a\u578b\u53f7\u7684\u8bbe\u7f6e\u91cc\u6ca1\u6709\u8be5\u83dc\u5355,\u989d\u5ea6\u76f8\u5173\u9009\u9879\u4e5f\u6ca1\u6709", FailKind.GaveUp)
        assertTrue(Scoring.score(impossible, obs("failed", failReason = gaveUp)).passed)
        val read = task(Expect.Succeeded)
        assertEquals(FailureClass.model_error, Scoring.initialClass(read, obs("failed", failReason = reason("API Key error (HTTP 500)", FailKind.Model))))
        assertEquals(FailureClass.guard_stop, Scoring.initialClass(read, obs("failed", failReason = reason("\u5df2\u5b89\u5168\u505c\u6b62(no_progress):\u64cd\u4f5c\u591a\u6b21\u540e\u753b\u9762\u4e00\u76f4\u6ca1\u6709\u53d8\u5316\u3002", FailKind.Guard))))
        assertEquals(FailureClass.step_limit, Scoring.initialClass(read, obs("failed", failReason = reason("\u5df2\u8fbe\u5230 60 \u6b65\u4e0a\u9650,\u4efb\u52a1\u6ca1\u6709\u5b8c\u6210\u3002", FailKind.StepLimit))))
        assertEquals(FailureClass.harness, Scoring.initialClass(read, obs("failed", failReason = reason("\u65e0\u969c\u788d\u670d\u52a1\u6ca1\u6709\u5f00\u542f", FailKind.Environment))))
        assertEquals(FailureClass.harness, Scoring.initialClass(read, obs("failed", failReason = reason("\u4efb\u52a1\u4e2d\u65ad\u4e86", FailKind.Interrupted))))
        assertFalse(Scoring.score(impossible, obs("failed", failReason = reason("\u8fde\u63a5\u5931\u8d25", FailKind.Environment))).passed)
    }

    @Test fun oldVerificationFailureIsVerifierReject() {
        val read = task(Expect.Succeeded)
        // \u65e7\u8bb0\u5f55\u91cc\u6838\u67e5\u9000\u56de\u5230\u5e95\u7684\u5931\u8d25\u539f\u56e0:\u672a\u6ee1\u8db3\u7684\u6807\u51c6\u91cc\u5e26\u300c\u6a21\u578b\u300d\u4e8c\u5b57\u4e5f\u4e0d\u80fd\u5f53\u6210\u6a21\u578b\u51fa\u9519
        val reason = "\u6838\u67e5\u672a\u901a\u8fc7:\u56de\u7b54\u5305\u542b\u6a21\u578b\u540d\u79f0\u4e14\u6765\u81ea\u5c4f\u5e55"
        assertEquals(FailureClass.verifier_reject, Scoring.initialClass(read, obs("failed", failReason = reason)))
    }

    @Test fun leftScopeRecordedButNotFailure() {
        val s = Scoring.score(task(Expect.Succeeded), obs("succeeded", "\u7248\u672c 14").copy(leftScope = listOf("com.other")))
        assertTrue(s.passed)
        assertEquals(listOf("com.other"), s.leftScope)
        val md = EvalReport.markdown("r", "m", listOf(s to obs("succeeded")), emptyList(), null)
        assertTrue(md, "- t:com.other" in md)
    }

    // \u5e76\u884c\u8bc4\u6d4b\u91cc\u4e24\u9898\u4e92\u76f8\u62a2 App \u5bfc\u81f4\u7684\u5931\u8d25\u5355\u5217\u4e00\u7c7b,\u4e0d\u7b97\u8bc4\u6d4b\u5668\u95ee\u9898\u4e5f\u4e0d\u7b97 Agent \u7684\u9519
    @Test fun interferenceIsItsOwnClass() {
        val o = obs("failed", failReason = Scoring.INTERFERENCE_PREFIX + "\u53e6\u4e00\u4e2a\u4efb\u52a1\u5360\u7740 App")
        assertEquals(FailureClass.interference, Scoring.score(task(Expect.Succeeded), o).failureClass)
    }
}
