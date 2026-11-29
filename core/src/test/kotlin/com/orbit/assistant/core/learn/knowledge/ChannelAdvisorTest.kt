package com.orbit.assistant.core.learn.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

fun entry(name: String, display: String = name, packages: List<String> = emptyList(), domains: List<String> = emptyList(), body: String? = "\u6b63\u6587$name") =
    KnowledgeEntry(name, display, Surface.Android, packages, domains, emptyList(), null, "", body)

class ChannelAdvisorTest {
    private val xhs = entry("xhs", "\u5c0f\u7ea2\u4e66", listOf("com.xingin.xhs"), listOf("www.xiaohongshu.com"))
    private val skills = testCatalog(appMd("xhs", listOf("com.xingin.xhs"), sites = listOf("xiaohongshu.com")), siteMd("xiaohongshu.com", apps = listOf("xhs")))

    @Test fun bothRoutesListed() {
        assertEquals(
            "Available channels: \u5c0f\u7ea2\u4e66 — app: installed (com.xingin.xhs), known way to do it in the app; web: xiaohongshu.com, known way to do it on the web",
            ChannelAdvisor.line(listOf(xhs), skills, ChannelFacts(setOf("com.xingin.xhs"), emptySet(), true)),
        )
        // \u6ca1\u6709\u7f51\u9875\u505a\u6cd5\u65f6\u53ea\u7ed9\u57df\u540d
        assertEquals(
            "Available channels: \u5c0f\u7ea2\u4e66 — app: installed (com.xingin.xhs); web: xiaohongshu.com",
            ChannelAdvisor.line(listOf(xhs), testCatalog(), ChannelFacts(setOf("com.xingin.xhs"), emptySet(), true)),
        )
    }

    @Test fun appEntryBringsItsLinkedSite() {
        // App \u6761\u76ee\u53ea\u5e26\u5305\u540d,\u5173\u8054\u7684\u7ad9\u70b9\u540d\u5c31\u662f\u4e3b\u57df\u540d;\u53e6\u4e00\u4efd\u7ad9\u70b9\u6761\u76ee\u5f52\u5230\u540c\u4e00\u4e2a\u670d\u52a1\u4e0b
        val app = entry("xhs", "\u5c0f\u7ea2\u4e66", listOf("com.xingin.xhs")).copy(related = listOf("xiaohongshu.com"))
        val site = entry("xiaohongshu.com", "\u5c0f\u7ea2\u4e66", domains = listOf("xiaohongshu.com")).copy(surface = Surface.Web, related = listOf("xhs"))
        assertEquals(
            "Available channels: \u5c0f\u7ea2\u4e66 — app: installed (com.xingin.xhs), known way to do it in the app; web: xiaohongshu.com, known way to do it on the web",
            ChannelAdvisor.line(listOf(app, site), skills, ChannelFacts(setOf("com.xingin.xhs"), emptySet(), true)),
        )
        assertEquals("Available channels: \u5c0f\u7ea2\u4e66 — web: xiaohongshu.com, known way to do it on the web",
            ChannelAdvisor.line(listOf(site.copy(related = emptyList())), skills, ChannelFacts(emptySet(), emptySet(), true)))
    }

    @Test fun notInstalledSaysSo() {
        val l = ChannelAdvisor.line(listOf(xhs), skills, ChannelFacts(emptySet(), emptySet(), true))!!
        assertTrue(l, "app: not installed" in l)
        assertFalse(l, "app: installed" in l)
    }

    @Test fun webUnavailableOmitsWeb() {
        assertEquals("Available channels: \u5c0f\u7ea2\u4e66 — app: installed (com.xingin.xhs), known way to do it in the app",
            ChannelAdvisor.line(listOf(xhs), skills, ChannelFacts(setOf("com.xingin.xhs"), emptySet(), false)))
        // \u53ea\u6709\u7f51\u9875\u7684\u6761\u76ee,\u6d4f\u89c8\u5668\u4e0d\u53ef\u7528\u65f6\u6ca1\u6709\u53ef\u8bf4\u7684
        assertNull(ChannelAdvisor.line(listOf(entry("web", domains = listOf("example.com"))), skills, ChannelFacts(emptySet(), emptySet(), false)))
    }

    @Test fun loggedInMarked() {
        val l = ChannelAdvisor.line(listOf(xhs), skills, ChannelFacts(emptySet(), setOf("m.xiaohongshu.com"), true))!!
        assertTrue(l, l.endsWith("web: xiaohongshu.com, known way to do it on the web, signed in within Orbit (m.xiaohongshu.com)"))
        val other = ChannelAdvisor.line(listOf(xhs), skills, ChannelFacts(emptySet(), setOf("example.com"), true))!!
        assertFalse(other, "signed in" in other)
    }

    @Test fun challengedMarked() {
        val l = ChannelAdvisor.line(listOf(xhs), skills, ChannelFacts(emptySet(), emptySet(), true, challengedSites = setOf("www.xiaohongshu.com")))!!
        assertTrue(l, l.endsWith("web: xiaohongshu.com, known way to do it on the web, recently hit a verification or block here (www.xiaohongshu.com); the user can clear this site's data in settings"))
        val other = ChannelAdvisor.line(listOf(xhs), skills, ChannelFacts(emptySet(), emptySet(), true, challengedSites = setOf("example.com")))!!
        assertFalse(other, "block" in other)
    }

    @Test fun cappedToFirstChannels() {
        val many = (1..6).map { entry("s$it", "\u7ad9$it", domains = listOf("s$it.example.com")) }
        val l = ChannelAdvisor.line(many, skills, ChannelFacts(emptySet(), emptySet(), true))!!
        assertEquals(3, l.split(" | ").size)
        assertTrue(l, l.startsWith("Available channels: \u7ad91 — ")); assertFalse(l, "\u7ad94" in l)
    }

    @Test fun noEntriesNoLine() {
        assertNull(ChannelAdvisor.line(emptyList(), skills, ChannelFacts(emptySet(), emptySet(), true)))
        assertNull(ChannelAdvisor.line(listOf(entry("bare")), skills, ChannelFacts(emptySet(), emptySet(), true)))
    }
}
