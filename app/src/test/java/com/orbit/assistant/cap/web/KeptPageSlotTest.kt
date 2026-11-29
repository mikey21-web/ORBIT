package com.orbit.assistant.cap.web

import com.orbit.assistant.core.cap.web.KeptPageClose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u7559\u9875\u7684\u7eaf\u903b\u8f91:\u7559\u4e0b\u3001\u7559\u65b0\u7684\u9876\u6389\u65e7\u7684\u3001\u5230 2 \u5c0f\u65f6\u81ea\u52a8\u5173(\u5047\u65f6\u949f)\u3001\u5404\u79cd\u5173\u6cd5\u7684\u539f\u56e0\u3001\u5173\u7684\u65f6\u5019\u5728\u6765\u6e90\u5bf9\u8bdd\u90a3\u4e00\u8f6e\u8bb0\u4e00\u53e5\u3002 */
class KeptPageSlotTest {
    private var now = 1_000L
    private val released = mutableListOf<String>()
    private val notes = mutableListOf<Triple<String, String?, KeptPageClose>>()
    private val slot = KeptPageSlot<String>({ now }, release = { released += it }, onClosed = { p, r -> notes += Triple(p.conversationId, p.runId, r) })

    private fun keep(handle: String, conversation: String = "c1", run: String = "r1") =
        slot.keep(handle, KeptOrigin(conversation, run, "\u628a\u8fd9\u95e8\u8bfe\u70b9\u5f00,\u6302\u7740\u522b\u5173"), "course.example.com", "https://course.example.com/3", "\u7b2c 3 \u8282")

    @Test fun keepsOnePageForTwoHours() {
        val p = keep("tab1")
        assertEquals(p, slot.page.value)
        assertEquals(now + 2 * KeptPageSlot.HOUR_MS, p.closesAt)
        assertEquals("tab1", slot.handle())
        assertEquals(2 * KeptPageSlot.HOUR_MS, slot.remainingMs())
        // \u6ca1\u5230\u70b9\u4e0d\u5173
        now += 2 * KeptPageSlot.HOUR_MS - 1
        assertFalse(slot.expireIfDue())
        assertEquals(1L, slot.remainingMs())
        // \u5230\u70b9\u81ea\u52a8\u5173,\u653e\u6389\u624b\u91cc\u7684\u4e1c\u897f,\u5728\u6765\u6e90\u90a3\u4e00\u8f6e\u8bb0\u4e0b\u539f\u56e0
        now += 1
        assertTrue(slot.expireIfDue())
        assertNull(slot.page.value)
        assertNull(slot.handle())
        assertEquals(listOf("tab1"), released)
        assertEquals(listOf(Triple("c1", "r1", KeptPageClose.Expired)), notes)
        assertFalse(slot.expireIfDue())
    }

    @Test fun keepingAnotherPageClosesTheOldOne() {
        val first = keep("tab1", "c1", "r1")
        val second = keep("tab2", "c2", "r2")
        assertTrue(second.id != first.id)
        assertEquals(listOf("tab1"), released)
        assertEquals(listOf(Triple("c1", "r1", KeptPageClose.Replaced)), notes)
        assertEquals("c2", slot.page.value?.conversationId)
        assertEquals("tab2", slot.handle())
    }

    @Test fun closeReasonsAreReportedOnce() {
        for (reason in listOf(KeptPageClose.User, KeptPageClose.Memory, KeptPageClose.Crashed, KeptPageClose.AppExit)) {
            keep("tab-$reason")
            assertTrue(slot.close(reason))
            assertFalse(slot.close(reason))
        }
        assertEquals(listOf(KeptPageClose.User, KeptPageClose.Memory, KeptPageClose.Crashed, KeptPageClose.AppExit), notes.map { it.third })
        assertEquals(4, released.size)
    }

    @Test fun lateCallbackDoesNotCloseALaterPage() {
        val old = keep("tab1")
        keep("tab2")
        // \u65e7\u90a3\u4e00\u9875\u5d29\u6e83\u7684\u56de\u8c03\u665a\u5230:\u4e0d\u5173\u540e\u6765\u7559\u7684\u90a3\u4e00\u9875
        assertFalse(slot.closeIf(old.id, KeptPageClose.Crashed))
        assertEquals("tab2", slot.handle())
    }

    @Test fun recordForTheTurnEvenAfterItClosed() {
        assertNull(slot.recordFor("r1"))
        keep("tab1", run = "r1")
        assertEquals("course.example.com" to null, slot.recordFor("r1"))
        assertNull(slot.recordFor("r2"))
        assertNull(slot.recordFor(null))
        // \u90a3\u4e00\u8f6e\u8fd8\u6ca1\u5199\u8fdb\u5bf9\u8bdd\u9875\u9762\u5c31\u5d29\u4e86:\u7167\u6837\u8bb0\u5f97\u7559\u8fc7\u3001\u4e3a\u4ec0\u4e48\u5173
        slot.close(KeptPageClose.Crashed)
        assertEquals("course.example.com" to "crashed", slot.recordFor("r1"))
    }
}
