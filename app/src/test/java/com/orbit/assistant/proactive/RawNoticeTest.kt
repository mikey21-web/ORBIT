package com.orbit.assistant.proactive

import android.app.Notification
import com.orbit.assistant.core.proactive.NoticeMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** StatusBarNotification \u4e4b\u540e\u90a3\u4e00\u534a(\u7eaf\u6620\u5c04);\u8bfb\u7cfb\u7edf\u5bf9\u8c61\u7684\u90a3\u4e00\u534a\u8981\u5728\u771f\u673a\u4e0a\u9a8c\u3002 */
class RawNoticeTest {
    private val raw = RawNotice("k", "com.tencent.mm", 42, "\u5f20\u4e09", null, "\u4e00\u884c", emptyList(), false, 0, false, true, null)

    @Test fun bigTextWinsOverText() {
        assertEquals("\u5c55\u5f00\u7684\u957f\u6587", raw.copy(bigText = "\u5c55\u5f00\u7684\u957f\u6587").toRecord().text)
        assertEquals("\u4e00\u884c", raw.copy(bigText = "  ").toRecord().text)
        assertEquals("", raw.copy(text = null).toRecord().text)
        assertEquals("", raw.copy(title = null).toRecord().title)
    }

    @Test fun usesSystemPostTime() = assertEquals(42L, raw.toRecord().postedAtMs)

    @Test fun flagBitsBecomeTraits() {
        val r = raw.copy(flags = Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_ONGOING_EVENT,
            clearable = false, category = "call").toRecord()
        assertTrue(r.groupSummary)
        assertTrue(r.foregroundService)
        assertTrue(r.ongoing)
        assertFalse(r.clearable)
        assertEquals("call", r.category)
        val plain = raw.toRecord()
        assertFalse(plain.groupSummary || plain.foregroundService || plain.ongoing)
    }

    // \u4f1a\u8bdd\u540d\u3001\u662f\u4e0d\u662f\u7fa4:\u53ea\u6709\u5e26\u4f1a\u8bdd\u6837\u5f0f\u7684\u624d\u5f80\u4e0b\u4f20
    @Test fun conversationNameAndGroupOnlyComeFromMessagingStyle() {
        val styled = raw.copy(messagingStyle = true, title = "\u722c\u5c71\u7fa4: \u5f20\u4e09", conversationTitle = "\u722c\u5c71\u7fa4", groupConversation = true).toRecord()
        assertEquals("\u722c\u5c71\u7fa4", styled.conversationTitle)
        assertEquals(true, styled.group)
        val plain = raw.copy(conversationTitle = "\u722c\u5c71\u7fa4", groupConversation = true).toRecord()
        assertEquals(null, plain.conversationTitle)
        assertEquals(null, plain.group)
    }

    // \u91cd\u8981\u7a0b\u5ea6\u5728\u300c\u9ed8\u8ba4\u300d\u4ee5\u4e0b\u7684\u662f\u4e0d\u51fa\u58f0\u7684;\u62ff\u4e0d\u5230\u91cd\u8981\u7a0b\u5ea6\u65f6\u5f53\u4f1a\u51fa\u58f0
    @Test fun lowImportanceMeansSilent() {
        assertFalse(raw.toRecord().silent)
        assertTrue(raw.copy(importance = 2).toRecord().silent)
        assertTrue(raw.copy(importance = 1).toRecord().silent)
        assertFalse(raw.copy(importance = 3).toRecord().silent)
        assertFalse(raw.copy(importance = 4).toRecord().silent)
    }

    @Test fun conversationFromStyleOrMessages() {
        assertFalse(raw.toRecord().conversation)
        assertTrue(raw.copy(messagingStyle = true).toRecord().conversation)
        assertTrue(raw.copy(messages = listOf(NoticeMessage("a", "hi", 1))).toRecord().conversation)
    }
}
