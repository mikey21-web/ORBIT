package com.orbit.assistant.core.action

import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import org.junit.Assert.assertEquals
import org.junit.Test

class ApprovalPolicyTest {
    @Test fun onlyPaymentAsks() {
        for (level in ActionRisk.entries) {
            assertEquals("$level", Approval.Allow, ApprovalPolicy.decide(Risk(level)))
            assertEquals("$level payment", Approval.Ask, ApprovalPolicy.decide(Risk(level, payment = true)))
        }
    }

    @Test fun everyOriginAndAttendance() {
        for (origin in RunOrigin.entries) for (attendance in Attendance.entries) for (level in ActionRisk.entries) {
            val run = RunProvenance(origin, attendance)
            // \u4e0d\u82b1\u94b1\u7684:\u4e0d\u53ef\u9006\u7684\u5728\u65e0\u4eba\u503c\u5b88/\u4e0d\u5728\u624b\u673a\u4e0a\u4e0d\u505a,\u5176\u4f59(\u53ea\u8bfb\u3001\u6539\u52a8\u3001\u5bf9\u5916\u4f46\u53ef\u64a4\u9500)\u8c01\u53d1\u8d77\u90fd\u505a
            val unattended = origin != RunOrigin.Ui || attendance == Attendance.Unattended
            val noMoney = if (level == ActionRisk.Irreversible && unattended) Approval.Deny else Approval.Allow
            assertEquals("$origin $attendance $level", noMoney, ApprovalPolicy.decide(Risk(level), run))
            // \u82b1\u94b1\u7684:\u53ea\u6709\u624b\u673a\u4e0a\u53d1\u8d77\u3001\u4eba\u5728\u573a\u65f6\u95ee;\u95ee\u4e0d\u5230\u7684(\u6e20\u9053\u3001\u5b9a\u65f6\u3001MCP\u3001\u5b50\u4efb\u52a1\u3001\u65e0\u4eba\u503c\u5b88)\u4e0d\u505a
            val expected = if (origin == RunOrigin.Ui && attendance != Attendance.Unattended) Approval.Ask else Approval.Deny
            assertEquals("$origin $attendance $level payment", expected, ApprovalPolicy.decide(Risk(level, payment = true), run))
        }
    }
}
