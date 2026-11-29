package com.orbit.assistant.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTicketsTest {

    @Test
    fun `\u65b0\u8bf7\u6c42\u4f7f\u65e7\u8bf7\u6c42\u5931\u6548`() {
        val tickets = PlaybackTickets()
        val first = tickets.begin()
        assertTrue(tickets.owns(first))
        val second = tickets.begin()
        assertFalse(tickets.owns(first))
        assertTrue(tickets.owns(second))
    }

    @Test
    fun `\u5199\u6587\u4ef6\u5b8c\u6210\u65f6\u65e7\u8bf7\u6c42\u7684\u56de\u8c03\u88ab\u4e22\u5f03`() {
        val tickets = PlaybackTickets()
        // \u7b2c\u4e00\u6761\u8bf7\u6c42\u5f00\u59cb\u5199\u6587\u4ef6(\u6302\u8d77\u4e2d),\u7b2c\u4e8c\u6761\u8bf7\u6c42\u7d27\u8ddf\u7740\u8fdb\u6765
        val staleWrite = tickets.begin()
        val freshWrite = tickets.begin()
        // \u65e7\u5199\u6587\u4ef6\u5148\u5b8c\u6210:\u5b83\u7684\u4ee3\u6b21\u5df2\u7ecf\u4f5c\u5e9f,\u4e0d\u5141\u8bb8\u843d\u5730\u6210\u64ad\u653e\u5668
        assertFalse(tickets.owns(staleWrite))
        // \u65b0\u5199\u6587\u4ef6\u5b8c\u6210:\u53ea\u6709\u5b83\u80fd\u7ee7\u7eed\u5efa MediaPlayer
        assertTrue(tickets.owns(freshWrite))
    }

    @Test
    fun `\u4e3b\u52a8\u505c\u4e0b\u540e\u65e7\u64ad\u653e\u5668\u7684\u56de\u8c03\u88ab\u4e22\u5f03`() {
        val tickets = PlaybackTickets()
        val playing = tickets.begin()
        // \u7528\u6237\u70b9\u4e86\u505c\u6b62;prepare \u8fd8\u5728\u8def\u4e0a\u7684 MediaPlayer \u4e4b\u540e\u624d\u56de\u8c03 onPrepared
        tickets.invalidate()
        assertFalse(tickets.owns(playing))
        // \u4e4b\u540e\u7684\u4e0b\u4e00\u6b21\u64ad\u653e\u62ff\u5230\u5168\u65b0\u4ee3\u6b21,\u4e0d\u53d7\u8fd9\u6b21\u4f5c\u5e9f\u5f71\u54cd
        val next = tickets.begin()
        assertTrue(tickets.owns(next))
    }

    @Test
    fun `\u540c\u4e00\u4ee3\u6b21\u5185\u591a\u6b21\u56de\u8c03\u90fd\u7b97\u6570`() {
        val tickets = PlaybackTickets()
        val ticket = tickets.begin()
        assertTrue(tickets.owns(ticket))
        assertTrue(tickets.owns(ticket))
    }
}
