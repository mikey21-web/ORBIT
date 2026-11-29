package com.orbit.assistant.core.agent

import com.orbit.assistant.core.safety.guard.GuardVerdict
import com.orbit.assistant.core.safety.guard.Severity
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u81ea\u7ed8/\u53cd\u81ea\u52a8\u5316\u754c\u9762\uff08\u5fae\u4fe1\u3001GitHub \u5ba2\u6237\u7aef\u7b49\uff09\u6ce8\u5165\u65e0\u6548\u65f6\u7684\u7ed3\u5c40\u6587\u6848\uff1a\u8981\u544a\u8bc9\u7528\u6237\u300c\u8be5\u5e94\u7528\u4e0d\u54cd\u5e94\u81ea\u52a8\u5316\u300d\uff0c
 * \u800c\u4e0d\u662f\u53ea\u8bf4\u300c\u8bfb\u4e0d\u5230\u63a7\u4ef6\u300d\u8fd9\u79cd\u75c7\u72b6\u3002
 */
class StopRulesTest {
    @Test fun treeBlindNoProgressSaysAppUnresponsive() {
        val v = GuardVerdict("no_progress", Severity.Stop, buildJsonObject { put("treeBlind", true) })
        assertTrue(StopRules.guard(v).reason.contains("\u4e0d\u54cd\u5e94"))
    }

    @Test fun plainNoProgressKeepsGenericMessage() {
        val v = GuardVerdict("no_progress", Severity.Stop, buildJsonObject { put("unchanged", 3) })
        assertTrue(StopRules.guard(v).reason.contains("\u753b\u9762\u4e00\u76f4\u6ca1\u6709\u53d8\u5316"))
    }
}
