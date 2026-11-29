package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.net.ProxyFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u9879\u76ee 3 \u7684\u5207\u6362\u51b3\u7b56\u8868:\u54ea\u79cd\u9519\u8bef\u6362\u4e0b\u4e00\u4e2a\u3001\u54ea\u79cd\u4e0d\u6362,\u9010\u7c7b\u9489\u4f4f\u3002 */
class FailoverTest {
    private val tags = listOf("OpenRouter", "APInex", "Groq")

    @Test fun quotaSwitchesImmediately() {
        assertEquals(1, Failover.nextIndex(ModelError.QuotaExceeded(), 0, tags, 3))
    }

    @Test fun modelSideFailuresSwitch() {
        assertEquals(1, Failover.nextIndex(ModelError.Auth(), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.IllegalHeader("Authorization"), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.ModelNotFound("x"), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.ModelNotAvailable("x"), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.ToolsUnsupported("x"), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.SignInExpired(), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.AccountPlanNotAllowed("xAI"), 0, tags, 3))
        assertEquals(2, Failover.nextIndex(ModelError.ChatGptLimitReached(), 1, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.ChatGptNotEligible(), 0, tags, 3))
    }

    @Test fun transientFailuresSwitchAfterRetryGivesUp() {
        assertEquals(1, Failover.nextIndex(ModelError.RateLimited(null), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.Server(503), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.Server(400), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.Network(), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.StreamCut(), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.Proxy(ProxyFailure.Unreachable), 0, tags, 3))
    }

    @Test fun groupUnavailableSwitchesToNextChainLink() {
        // \u7ec4\u5185\u5df2\u7ecf\u65e0\u4eba\u53ef\u7528/\u7528\u5c3d:\u94fe\u4e0a\u8fd8\u6709\u5065\u5eb7\u6a21\u578b\u65f6\u8981\u80fd\u8fdb\u4e0b\u4e00\u6761
        assertEquals(1, Failover.nextIndex(ModelError.GroupUnavailable("g"), 0, tags, 3))
        assertEquals(1, Failover.nextIndex(ModelError.GroupExhausted("g"), 0, tags, 3))
        assertNull(Failover.nextIndex(ModelError.GroupUnavailable("g"), 1, tags, 2))
    }

    @Test fun taskBudgetNeverSwitches() {
        assertNull(Failover.nextIndex(ModelError.TaskBudgetExceeded(100, 100), 0, tags, 3))
    }

    @Test fun dailyBudgetOnlySwitchesAcrossProviders() {
        val blown = ModelError.DailyBudgetExceeded("Gateway", 100, 100, providerId = "primary-id")
        // \u4e0b\u4e00\u4e2a\u662f\u540c\u4e00\u5bb6:\u4e0d\u6362
        assertNull(Failover.nextIndex(blown, 0, listOf("primary-id", "primary-id"), 2))
        // \u540c\u5bb6\u7684\u8df3\u8fc7,\u6362\u5230\u4e0d\u540c\u5bb6
        assertEquals(2, Failover.nextIndex(blown, 0, listOf("primary-id", "primary-id", "backup-id"), 3))
        // \u5907\u63f4\u7684\u8eab\u4efd\u672a\u77e5\u65f6\u4e0d\u6362\u3002
        assertNull(Failover.nextIndex(blown, 0, listOf("primary-id", null), 2))
    }

    @Test fun nonModelFailuresDoNotSwitch() {
        assertNull(Failover.nextIndex(ModelError.ContentRefused(), 0, tags, 3))
        assertNull(Failover.nextIndex(ModelError.BadResponse("x"), 0, tags, 3))
        assertNull(Failover.nextIndex(ModelError.ContextTooLong(), 0, tags, 3))
        assertNull(Failover.nextIndex(ModelError.ReasoningEffortRejected("x"), 0, tags, 3))
    }

    @Test fun chainEndDoesNotSwitch() {
        assertNull(Failover.nextIndex(ModelError.QuotaExceeded(), 2, tags, 3))
        assertNull(Failover.nextIndex(ModelError.QuotaExceeded(), 0, tags, 1))
    }
}
