package com.orbit.assistant.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLoansTest {
    /** \u4efb\u52a1\u4e00\u4fa7:\u8bb0\u4e0b\u505a\u4e86\u4ec0\u4e48;[accept]/[adopts] \u51b3\u5b9a\u501f\u4e0d\u501f\u5f97\u8fdb\u3001\u6536\u4e0d\u6536\u4e0b\u3002 */
    private class Task(var accept: Boolean = true, var adopts: Boolean = true) : PageLoans.Borrower<String> {
        val log = mutableListOf<String>()
        override fun take(tab: String) = accept.also { log += "take $tab" }
        override fun giveBack(tab: String) { log += "give $tab" }
        override fun swap(prev: String, next: String) { log += "swap $prev>$next" }
        override fun adopt(tab: String) = adopts.also { log += "adopt $tab" }
        override fun touched() { log += "touch" }
    }

    @Test fun offeredPageGoesToThatConversationsTaskOnly() {
        val loans = PageLoans<String>()
        assertNull(loans.claim("c1", "r1", "tab"))
        loans.offer("c1")
        assertNull(loans.claim("c2", "r2", "tab"))
        assertNull(loans.claim("c1", "r1", null))
        val l = loans.claim("c1", "r1", "tab")!!
        assertEquals("c1", loans.lentTo.value)
        assertNull(loans.offeredTo)
        // \u5df2\u7ecf\u501f\u51fa:\u522b\u7684\u4efb\u52a1\u3001\u540c\u4e00\u5bf9\u8bdd\u518d\u6765\u90fd\u501f\u4e0d\u5230(\u7b54\u5e94\u7684\u5df2\u7528\u6389)
        loans.offer("c1")
        assertNull(loans.claim("c1", "r3", "tab"))
        val t = Task()
        assertTrue(loans.bind(l, t))
        assertEquals(listOf("take tab"), t.log)
    }

    @Test fun taskEndReturnsThePage() {
        val loans = PageLoans<String>()
        loans.offer("c1")
        val l = loans.claim("c1", "r1", "tab")!!
        val t = Task()
        loans.bind(l, t)
        loans.end("other")
        assertSame(l, loans.current)
        loans.end("r1")
        assertNull(loans.current)
        assertNull(loans.lentTo.value)
        assertEquals(listOf("take tab", "give tab"), t.log)
        // \u8fd8\u56de\u6765\u4e4b\u540e\u6478\u9875\u9762\u3001\u5173\u9875\u9762\u90fd\u548c\u4efb\u52a1\u65e0\u5173
        loans.touched("tab")
        assertFalse(loans.closing("tab"))
        assertEquals(2, t.log.size)
    }

    @Test fun loanFollowsTheVisibleTabAndCountsTouches() {
        val loans = PageLoans<String>()
        loans.offer("c1")
        val l = loans.claim("c1", "r1", "page")!!
        val t = Task()
        loans.bind(l, t)
        loans.swapped("page", "popup")
        assertEquals("popup", l.tab)
        loans.touched("page")
        loans.touched("popup")
        loans.touched("popup")
        assertEquals(2, l.touches)
        loans.swapped("other", "x")
        assertEquals(listOf("take page", "swap page>popup", "touch", "touch"), t.log)
    }

    @Test fun closingHandsThePageToTheTaskOrLetsTheBrowserDestroyIt() {
        val loans = PageLoans<String>()
        loans.offer("c1")
        val kept = Task(adopts = true)
        loans.bind(loans.claim("c1", "r1", "tab")!!, kept)
        assertTrue(loans.closing("tab"))
        assertNull(loans.current)
        assertEquals(listOf("take tab", "adopt tab"), kept.log)

        loans.offer("c2")
        val refused = Task(adopts = false)
        loans.bind(loans.claim("c2", "r2", "tab2")!!, refused)
        assertFalse(loans.closing("tab2"))
        assertEquals(listOf("take tab2", "adopt tab2", "give tab2"), refused.log)
    }

    @Test fun closingBeforeTheTaskIsReadyCancelsTheLoan() {
        val loans = PageLoans<String>()
        loans.offer("c1")
        val l = loans.claim("c1", "r1", "tab")!!
        // \u4efb\u52a1\u8fd8\u6ca1\u63a5\u4e0a,\u9875\u9762\u5c31\u5173\u4e86:\u6d4f\u89c8\u5668\u9875\u81ea\u5df1\u5173\u6389\u5b83
        assertFalse(loans.closing("tab"))
        val t = Task()
        assertFalse(loans.bind(l, t))
        assertEquals(emptyList<String>(), t.log)
        // \u7b54\u5e94\u4e86\u8fd8\u6ca1\u53d6\u8d70\u65f6\u5173\u9875\u9762:\u7b54\u5e94\u7684\u4f5c\u5e9f
        loans.offer("c2")
        loans.closing("other")
        assertNull(loans.claim("c2", "r2", "tab"))
    }

    @Test fun refusedTakeEndsTheLoan() {
        val loans = PageLoans<String>()
        loans.offer("c1")
        val l = loans.claim("c1", "r1", "tab")!!
        assertFalse(loans.bind(l, Task(accept = false)))
        assertNull(loans.current)
        assertNull(loans.lentTo.value)
    }
}
