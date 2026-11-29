package com.orbit.assistant.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavStackTest {
    @Test fun backReturnsToWhereYouCameFrom() {
        val nav = NavStack()
        assertEquals(Route.Chat, nav.current)
        assertFalse(nav.canGoBack)
        assertFalse(nav.back())

        // \u4fa7\u680f\u8fdb\u8bb0\u5fc6,\u8fd4\u56de\u56de\u5230\u5bf9\u8bdd;\u4ece\u8bbe\u7f6e\u8fdb\u8bb0\u5fc6,\u8fd4\u56de\u56de\u5230\u8bbe\u7f6e
        nav.push(Route.Memory)
        assertTrue(nav.back())
        assertEquals(Route.Chat, nav.current)
        nav.push(Route.Settings)
        nav.push(Route.Memory)
        assertEquals(listOf(Route.Chat, Route.Settings, Route.Memory), nav.stack)
        nav.back()
        assertEquals(Route.Settings, nav.current)
    }

    @Test fun samePageIsNotPushedTwice() {
        val nav = NavStack()
        nav.push(Route.PhoneSetup)
        nav.push(Route.PhoneSetup)
        assertEquals(listOf(Route.Chat, Route.PhoneSetup), nav.stack)
    }

    @Test fun resetAndChatGoBackToTheRoot() {
        val nav = NavStack(listOf(Route.Settings, Route.Memory))
        assertEquals(listOf(Route.Chat, Route.Settings, Route.Memory), nav.stack)
        nav.push(Route.Chat)
        assertEquals(listOf(Route.Chat), nav.stack)
        nav.push(Route.Plans)
        nav.reset()
        assertEquals(listOf(Route.Chat), nav.stack)
    }

    @Test fun restoredStackAlwaysStartsWithChat() {
        assertEquals(listOf(Route.Chat, Route.Run), NavStack(listOf(Route.Chat, Route.Chat, Route.Run)).stack)
        assertEquals(listOf(Route.Chat), NavStack(emptyList()).stack)
    }

    @Test fun backFromAPageOpenedInTheDrawerReopensTheDrawer() {
        val nav = NavStack()
        nav.pushFromDrawer(Route.Settings)
        nav.push(Route.Memory)
        nav.back()
        assertFalse(nav.reopenDrawer)
        nav.back()
        assertTrue(nav.reopenDrawer)
        nav.drawerReopened()
        assertFalse(nav.reopenDrawer)
    }

    @Test fun pagesNotOpenedFromTheDrawerReturnToChatOnly() {
        val nav = NavStack()
        nav.push(Route.Settings)
        nav.back()
        assertFalse(nav.reopenDrawer)
    }

    @Test fun openingAConversationDoesNotReopenTheDrawer() {
        val nav = NavStack()
        val initialReset = nav.resetSerial
        nav.pushFromDrawer(Route.Plans)
        nav.reset()
        assertEquals(initialReset + 1, nav.resetSerial)
        assertFalse(nav.reopenDrawer)
        nav.push(Route.Settings)
        nav.back()
        assertFalse(nav.reopenDrawer)
    }

    // \u901a\u8bdd\u9875:\u6b63\u5728\u901a\u8bdd\u65f6\u518d\u70b9\u901a\u8bdd\u56de\u5230\u5b83(\u4e0a\u9762\u538b\u7740\u7684\u9875\u9000\u6389);\u6302\u65ad\u65f6\u5b83\u4ece\u6808\u91cc\u62bd\u8d70,\u538b\u5728\u4e0b\u9762\u4e5f\u4e00\u6837
    @Test fun callPageComesBackAndLeaves() {
        val nav = NavStack()
        nav.bringToTop(Route.VoiceCall)
        assertEquals(listOf(Route.Chat, Route.VoiceCall), nav.stack)
        nav.push(Route.Run)
        nav.bringToTop(Route.VoiceCall)
        assertEquals(listOf(Route.Chat, Route.VoiceCall), nav.stack)
        nav.leave(Route.VoiceCall)
        assertEquals(listOf(Route.Chat), nav.stack)
        nav.push(Route.VoiceCall)
        nav.push(Route.CallMode)
        nav.leave(Route.VoiceCall)
        assertEquals(listOf(Route.Chat, Route.CallMode), nav.stack)
        nav.leave(Route.VoiceCall)
        assertEquals(listOf(Route.Chat, Route.CallMode), nav.stack)
    }
}
