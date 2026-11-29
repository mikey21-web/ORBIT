package com.orbit.assistant.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PageHostsTest {
    private val hosts = PageHosts<String, String>()
    private fun host(name: String) = PageHosts.Host<String, String>(name)

    @Test
    fun viewGoesToTheHostThatCameToFrontLast() {
        val under = host("under")
        val top = host("top")
        hosts.open(under)
        hosts.started(under)
        hosts.setContainer(under, "c-under")
        assertSame(under, hosts.target())
        // \u53c8\u6253\u5f00\u4e86\u4e00\u4e2a\u754c\u9762,\u4e5f\u505c\u5728\u6d4f\u89c8\u5668\u9875:\u89c6\u56fe\u5230\u770b\u5f97\u89c1\u7684\u8fd9\u4e2a\u4e0a
        hosts.open(top)
        hosts.started(top)
        hosts.setContainer(top, "c-top")
        assertSame(top, hosts.target())
        // \u88ab\u76d6\u4f4f\u7684\u90a3\u4e2a\u540e\u6765\u624d\u91cd\u5efa\u5bb9\u5668,\u4e5f\u4e0d\u62a2
        hosts.setContainer(under, null)
        hosts.setContainer(under, "c-under-2")
        assertSame(top, hosts.target())
        // \u56de\u5230\u539f\u6765\u90a3\u4e2a
        hosts.started(under)
        assertSame(under, hosts.target())
    }

    @Test
    fun onlyTheLastHostLeavingClosesThePage() {
        val a = host("a")
        val b = host("b")
        hosts.open(a)
        hosts.open(b)
        hosts.started(a)
        hosts.started(b)
        hosts.setContainer(a, "ca")
        hosts.setContainer(b, "cb")
        assertFalse(hosts.close(b))
        assertNull(b.container)
        assertSame(a, hosts.target())
        assertTrue(hosts.close(a))
        assertNull(hosts.target())
    }

    @Test
    fun hostsWithoutContainerOrNotOpenAreSkipped() {
        val a = host("a")
        val b = host("b")
        // \u5bb9\u5668\u5148\u4e8e\u767b\u8bb0\u5efa\u597d:\u767b\u8bb0\u524d\u4e0d\u7b97
        hosts.setContainer(a, "ca")
        assertNull(hosts.target())
        hosts.open(a)
        assertSame(a, hosts.target())
        // \u56de\u5230\u4e86\u524d\u53f0\u4f46\u6ca1\u6709\u5bb9\u5668(\u8d77\u59cb\u9875\u4e0a):\u4e0d\u7b97
        hosts.open(b)
        hosts.started(b)
        assertSame(a, hosts.target())
        // \u90fd\u6ca1\u56de\u5230\u8fc7\u524d\u53f0:\u540e\u8fdb\u6765\u7684\u4f18\u5148
        val c = host("c")
        hosts.open(c)
        hosts.setContainer(c, "cc")
        assertSame(c, hosts.target())
        hosts.close(c)
        assertSame(a, hosts.target())
    }
}
