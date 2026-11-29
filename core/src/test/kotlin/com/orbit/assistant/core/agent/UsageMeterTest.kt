package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.core.testing.TOOLS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageMeterTest {
    private val task = Message(Role.User, listOf(Part.Text("\u5e2e\u6211\u67e5\u5929\u6c14")), Author.User)
    private var seq = 0
    private fun call() = Message(Role.Assistant, listOf(Part.ToolCall("c${++seq}", "phone_tap", """{"target":"\u6309\u94ae"}""")), Author.Orbit)
    private fun result(pad: Int = 400) = Message(Role.Tool, listOf(Part.ToolResult("c$seq", """{"ok":true,"pad":"${"x".repeat(pad)}"}""", false)), Author.Orbit)

    @Test fun noUsageYetEstimatesMessagesAndOverheadOnce() {
        val h = listOf(task, call(), result())
        // \u7b2c\u4e00\u6b65:\u6ca1\u6709\u951a\u70b9,\u6d88\u606f + \u56fa\u5b9a\u5f00\u9500\u4e00\u8d77\u4f30,\u4e58\u540c\u4e00\u4e2a\u6bd4\u503c
        assertEquals(UsageMeter.estimate(TokenEstimate.of(h) + 11_000, 1.2), UsageMeter.of(h, 11_000, 1.2))
    }

    @Test fun anchorsOnTheLatestReplyWithUsage() {
        val first = call()
        val r1 = result()
        val second = call()
        val r2 = result()
        val h = listOf(task, first, r1, second, r2)
        val usage = mapOf(first to UsageMeter.Anchor(Usage(10_000, 50), 9_000), second to UsageMeter.Anchor(Usage(12_000, 40), 9_000))
        // \u771f\u5b9e\u8f93\u5165(\u5df2\u542b\u5f53\u65f6\u7684\u63d0\u793a\u8bcd\u548c\u5de5\u5177)+ \u56de\u590d\u7684\u8f93\u51fa + \u4e4b\u540e\u6d88\u606f\u7684\u4f30\u7b97;\u56fa\u5b9a\u5f00\u9500\u6ca1\u53d8,\u4e0d\u518d\u52a0
        assertEquals(12_000 + 40 + UsageMeter.estimate(TokenEstimate.of(listOf(r2)), 1.0), UsageMeter.of(h, 9_000, 1.0, usage::get))
        // \u4e4b\u540e\u56fa\u5b9a\u5f00\u9500\u53d8\u4e86(\u5c55\u5f00\u4e86\u4e00\u7ec4\u5de5\u5177):\u53ea\u52a0\u53d8\u5316\u7684\u90a3\u90e8\u5206
        assertEquals(12_000 + 40 + UsageMeter.estimate(TokenEstimate.of(listOf(r2)) + 500, 1.0), UsageMeter.of(h, 9_500, 1.0, usage::get))
    }

    @Test fun thinkingTokensAreNotContextGrowth() {
        val reply = call()
        val h = listOf(task, reply)
        // \u8f93\u51fa 3000 \u91cc 2900 \u662f\u670d\u52a1\u5546\u5355\u72ec\u62a5\u51fa\u7684\u601d\u8003,\u53ea\u6709 100 \u4f1a\u4f5c\u4e3a\u4e0b\u4e00\u6b21\u7684\u8f93\u5165\u518d\u53d1
        val anchor = UsageMeter.Anchor(Usage(inputTokens = 8_000, outputTokens = 3_000, reasoningTokens = 2_900), 0)
        assertEquals(8_100, UsageMeter.of(h, 0, 1.0) { if (it === reply) anchor else null })
        assertEquals(0, UsageMeter.resent(Usage(1, 10, reasoningTokens = 50)))
    }

    @Test fun anchoredOverheadIsNotCountedTwiceInTheTrigger() {
        // 32K \u7684\u672c\u5730\u6a21\u578b,\u63d0\u793a\u8bcd\u548c\u5de5\u5177 11K:\u771f\u5b9e\u7528\u91cf\u5df2\u542b\u8fd9 11K,\u89e6\u53d1\u70b9\u4e0d\u518d\u6263\u4e00\u6b21,\u4e0d\u4f1a\u6bcf\u6b65\u90fd\u538b
        val window = 32_000
        val overhead = 11_000
        val c = ContextCompressor(TOOLS)
        val h = mutableListOf(task)
        var input = 12_000
        var compactions = 0
        repeat(10) {
            val reply = call()
            h += reply
            h += result(pad = 200)
            val anchor = UsageMeter.Anchor(Usage(input, 30), overhead)
            val size = UsageMeter.of(h, overhead, c.scale) { if (it === reply) anchor else null }
            if (c.compress(h, window, size, fixedOverhead = overhead).foldedSteps > 0) compactions++
            input += 100
        }
        assertEquals(0, compactions)
        // \u8d8a\u8fc7\u89e6\u53d1\u70b9(18K)\u624d\u538b
        val reply = call()
        h += reply
        h += result()
        val over = UsageMeter.of(h, overhead, c.scale) { if (it === reply) UsageMeter.Anchor(Usage(18_500, 30), overhead) else null }
        assertTrue(over > ContextLimits.of(window).trigger)
        assertTrue(c.compress(h, window, over, fixedOverhead = overhead).messages != h)
    }

    @Test fun firstStepWithHeavyOverheadOnSmallWindowDoesNotCompactEveryStep() {
        // \u6ca1\u6709\u771f\u5b9e\u7528\u91cf,\u56fa\u5b9a\u5f00\u9500\u5df2\u8fc7\u89e6\u53d1\u70b9:\u538b\u4e00\u6b21\u4e4b\u540e\u6709\u56de\u5dee,\u4e0d\u4f1a\u6bcf\u4e00\u6b65\u90fd\u91cd\u65b0\u538b
        val window = 32_000
        val overhead = 16_000
        val c = ContextCompressor(TOOLS)
        val h = mutableListOf(task)
        var rewrites = 0
        repeat(30) {
            h += call()
            h += result()
            if (c.compress(h, window, fixedOverhead = overhead).rewritten) rewrites++
        }
        assertTrue("$rewrites", rewrites in 1..3)
    }
}
