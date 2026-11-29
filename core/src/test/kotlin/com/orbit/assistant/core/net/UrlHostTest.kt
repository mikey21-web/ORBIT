package com.orbit.assistant.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4e3b\u673a\u540d\u5f52\u4e00\u5316\u3001\u540c\u7ad9\u70b9\u5224\u5b9a\u4e0e\u53ef\u6ce8\u518c\u57df\u540d:\u8fd9\u51e0\u5904\u88ab\u77e5\u8bc6\u5339\u914d\u3001\u7f51\u9875\u7b56\u7565\u548c\u6280\u80fd\u8349\u7a3f\u5171\u7528\u3002 */
class UrlHostTest {
    @Test fun ofNormalizesCaseWwwPortAndTrailingDot() {
        assertEquals("example.com", UrlHost.of("https://WWW.Example.COM:443/a?b=1"))
        assertEquals("example.com", UrlHost.of("http://example.com./"))
        assertEquals("example.com", UrlHost.of("https://www.example.com:8443/x"))
        assertEquals("localhost", UrlHost.of("http://localhost:11434/v1"))
        assertNull(UrlHost.of("not a url"))
        assertNull(UrlHost.of(""))
    }

    @Test fun internationalHostsBecomeAscii() {
        val host = UrlHost.of("https://\u4f8b\u5b50.\u4e2d\u56fd/")
        assertTrue("$host", host != null && host.startsWith("xn--"))
    }

    @Test fun sameSiteIgnoresSchemePortAndWww() {
        assertTrue(UrlHost.sameSite("http://example.com/a", "https://www.example.com:8443/b"))
        assertTrue(UrlHost.sameSite("https://a.example.com", "https://b.example.com"))
        assertFalse(UrlHost.sameSite("https://example.com", "https://example.org"))
        assertFalse(UrlHost.sameSite("https://a.github.io", "https://b.github.io"))
        assertFalse(UrlHost.sameSite("not a url", "https://example.com"))
    }

    @Test fun registrableHandlesTwoPartAndPrivateSuffixes() {
        assertEquals("example.com", UrlHost.registrable("www.example.com"))
        assertEquals("example.co.uk", UrlHost.registrable("shop.example.co.uk"))
        assertEquals("example.com.cn", UrlHost.registrable("a.example.com.cn"))
        assertEquals("me.github.io", UrlHost.registrable("me.github.io"))
        assertNull(UrlHost.registrable("com"))
        assertNull(UrlHost.registrable("co.uk"))
        assertNull(UrlHost.registrable("1.2.3.4"))
    }
}
