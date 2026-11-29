package com.orbit.assistant.core.cap.wechat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u663e\u5f0f\u300c\u53d1\u6211\u5fae\u4fe1\u300d\u610f\u56fe\u95f8\u95e8:\u4e2d\u82f1\u4e24\u5957\u6a21\u5f0f\u90fd\u547d\u4e2d,\u5426\u5b9a\u53e5\u6392\u9664,\u957f\u53e5\u4e0d\u6309\u5b57\u6570\u7a97\u53e3\u622a\u65ad\u3002 */
class WechatOwnerRequestTest {
    @Test fun chineseExplicitSendMatches() {
        assertTrue(explicitWechatOwnerRequest("\u628a\u4eca\u5929\u7684\u65b0\u95fb\u6458\u8981\u53d1\u5230\u6211\u7684\u5fae\u4fe1"))
        assertTrue(explicitWechatOwnerRequest("\u67e5\u4e00\u4e0b\u5feb\u9012\u8fdb\u5ea6,\u7ed3\u679c\u53d1\u6211\u5fae\u4fe1"))
    }

    @Test fun englishExplicitSendMatches() {
        assertTrue(explicitWechatOwnerRequest("summarize my emails and send the result to my WeChat"))
    }

    @Test fun longSentenceStillMatches() {
        assertTrue(explicitWechatOwnerRequest("\u628a\u7ed3\u679c\u53d1\u5230\u6211\u7684\u5fae\u4fe1,\u987a\u4fbf\u8ba2\u4e2a\u95f9\u949f\u660e\u65e9\u516b\u70b9\u63d0\u9192\u6211\u5e26\u4e0a\u4f1e\u51fa\u95e8"))
    }

    @Test fun negatedRequestsDoNotMatch() {
        assertFalse(explicitWechatOwnerRequest("\u4e0d\u8981\u628a\u7ed3\u679c\u63a8\u9001\u5230\u6211\u7684\u5fae\u4fe1"))
        assertFalse(explicitWechatOwnerRequest("don't send anything to my wechat"))
    }

    @Test fun readingWechatIsNotSending() {
        assertFalse(explicitWechatOwnerRequest("\u5e2e\u6211\u770b\u770b\u5fae\u4fe1\u91cc\u6709\u4ec0\u4e48\u65b0\u6d88\u606f"))
    }

    @Test fun unrelatedGoalDoesNotMatch() {
        assertFalse(explicitWechatOwnerRequest("\u4eca\u5929\u5929\u6c14\u600e\u4e48\u6837"))
    }
}
