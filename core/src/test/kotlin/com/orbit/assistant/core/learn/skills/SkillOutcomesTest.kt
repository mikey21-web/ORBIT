package com.orbit.assistant.core.learn.skills

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.RunOutcome
import com.orbit.assistant.core.agent.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SkillOutcomesTest {
    @Test fun trialNeedsVerifiedUseBeforeBecomingActive() {
        val draft = personalSkill("trial-skill", status = SkillStatus.trial)
        assertEquals(SkillStatus.trial, SkillOutcomes.record(draft, SkillResult.unverified, followed = true).status)
        assertEquals(SkillStatus.active, SkillOutcomes.record(draft, SkillResult.verified, followed = true).status)
        assertEquals(SkillStatus.suspended, SkillOutcomes.record(draft, SkillResult.verifier_rejected, followed = true).status)
    }

    @Test fun trialSingleFailureStaysTrial() {
        // \u4e00\u6b21\u5931\u8d25(\u53ef\u80fd\u662f\u4efb\u52a1\u522b\u5904\u7684\u95ee\u9898)\u4e0d\u505c\u7528\u8bd5\u7528\u6280\u80fd,\u53ea\u8bb0\u4e0b\u8fd9\u6b21\u7ed3\u679c(#569)
        val draft = personalSkill("trial-skill", status = SkillStatus.trial)
        val once = SkillOutcomes.record(draft, SkillResult.failed, followed = false)
        assertEquals(SkillStatus.trial, once.status)
        assertEquals(listOf("failed"), once.outcomes)
        // \u7167\u7740\u505a\u88ab\u6838\u67e5\u9000\u56de\u4ecd\u662f\u5f3a\u4fe1\u53f7:\u4e00\u6b21\u5c31\u505c
        assertEquals(SkillStatus.suspended, SkillOutcomes.record(draft, SkillResult.verifier_rejected, followed = true).status)
    }

    @Test fun trialTwoBadInThreeSuspends() {
        // \u8bd5\u7528\u548c\u6b63\u5f0f\u4e00\u6837:\u6700\u8fd1\u51e0\u6b21\u91cc\u591a\u6b21\u4e0d\u7075\u624d\u505c\u7528
        var cur = personalSkill("trial-skill", status = SkillStatus.trial)
        cur = SkillOutcomes.record(cur, SkillResult.failed, followed = false)
        assertEquals(SkillStatus.trial, cur.status)
        cur = SkillOutcomes.record(cur, SkillResult.failed, followed = false)
        assertEquals(SkillStatus.suspended, cur.status)
    }
    private val s = personalSkill("wechat-msg")

    @Test fun keepsLast5() {
        var cur = s
        repeat(7) { cur = SkillOutcomes.record(cur, SkillResult.verified, followed = true) }
        assertEquals(SkillOutcomes.KEEP, cur.outcomes.size)
        assertEquals(SkillStatus.active, cur.status)
    }

    @Test fun twoOfLastThreeSuspends() {
        var cur = SkillOutcomes.record(s, SkillResult.unverified, followed = false)
        assertEquals(SkillStatus.active, cur.status)
        cur = SkillOutcomes.record(cur, SkillResult.verified, followed = false)
        assertEquals(SkillStatus.active, cur.status)
        cur = SkillOutcomes.record(cur, SkillResult.failed, followed = false)
        assertEquals(SkillStatus.suspended, cur.status)
        assertEquals(listOf("unverified", "verified", "failed"), cur.outcomes)
    }

    @Test fun followedRejectionSuspendsImmediately() {
        assertEquals(SkillStatus.suspended, SkillOutcomes.record(s, SkillResult.verifier_rejected, followed = true).status)
        // \u6ca1\u7167\u7740\u5b83\u505a(\u53ea\u662f\u63a8\u8350\u8fc7)\u65f6\u4e00\u6b21\u9000\u56de\u4e0d\u505c\u7528
        assertEquals(SkillStatus.active, SkillOutcomes.record(s, SkillResult.verifier_rejected, followed = false).status)
    }

    @Test fun cancelledNotRecorded() {
        assertNull(SkillOutcomes.resultOf(TaskState.Cancelled, RunOutcome.Unknown))
        assertEquals(SkillResult.verified, SkillOutcomes.resultOf(TaskState.Succeeded("ok", verified = true), RunOutcome.Done))
        assertEquals(SkillResult.unverified, SkillOutcomes.resultOf(TaskState.Succeeded("ok", verified = false, note = "x"), RunOutcome.Done))
        // \u5224\u4e0b\u6765\u529e\u6210\u3001\u6ca1\u8dd1\u6838\u67e5:\u548c\u6838\u5b9e\u8fc7\u4e00\u6837\u7b97\u597d(\u8bd5\u7528\u636e\u6b64\u8f6c\u6b63\u5f0f)
        assertEquals(SkillResult.verified, SkillOutcomes.resultOf(TaskState.Succeeded("ok", verified = false, reviewed = false), RunOutcome.Done))
        assertEquals(SkillResult.unreviewed, SkillOutcomes.resultOf(TaskState.Succeeded("ok", verified = false, reviewed = false), RunOutcome.Unknown))
        assertEquals(SkillResult.verifier_rejected, SkillOutcomes.resultOf(TaskState.Failed("\u6838\u67e5\u672a\u901a\u8fc7:\u6ca1\u53d1\u51fa\u53bb", FailKind.GaveUp), RunOutcome.Unknown))
        // \u56de\u7b54\u5982\u5b9e\u8bf4\u6ca1\u529e\u6210\u3001\u53ea\u529e\u4e86\u4e00\u90e8\u5206:\u7b97\u5931\u8d25;\u6ca1\u5224\u6210:\u4e0d\u7b97\u7075\u4e5f\u4e0d\u7b97\u4e0d\u7075
        assertEquals(SkillResult.failed, SkillOutcomes.resultOf(TaskState.Succeeded("\u627e\u4e0d\u5230\u8fd9\u4e2a\u83dc\u5355", verified = true), RunOutcome.NotPossible))
        assertEquals(SkillResult.failed, SkillOutcomes.resultOf(TaskState.Succeeded("\u53ea\u770b\u4e86\u4e24\u6761", verified = true), RunOutcome.Partial))
        assertEquals(SkillResult.unreviewed, SkillOutcomes.resultOf(TaskState.Succeeded("ok", verified = true), RunOutcome.Unknown))
        assertEquals(SkillResult.failed, SkillOutcomes.resultOf(TaskState.Failed("\u627e\u4e0d\u5230", FailKind.GaveUp), RunOutcome.Unknown))
        assertEquals(SkillResult.failed, SkillOutcomes.resultOf(TaskState.Failed("\u6b65\u6570\u7528\u5b8c", FailKind.StepLimit), RunOutcome.Unknown))
        // \u6a21\u578b\u51fa\u9519\u3001\u8fd0\u884c\u73af\u5883\u51fa\u95ee\u9898\u3001\u64cd\u4f5c\u4fdd\u62a4\u505c\u4e0b\u3001Token \u9884\u7b97\u7528\u5b8c:\u8bf4\u660e\u4e0d\u4e86\u6280\u80fd\u6216\u77e5\u8bc6\u7075\u4e0d\u7075
        for (k in listOf(FailKind.Model, FailKind.Environment, FailKind.Guard, FailKind.Interrupted, FailKind.TokenLimit))
            assertEquals(k.name, SkillResult.unreviewed, SkillOutcomes.resultOf(TaskState.Failed("x", k), RunOutcome.Unknown))
    }
}
