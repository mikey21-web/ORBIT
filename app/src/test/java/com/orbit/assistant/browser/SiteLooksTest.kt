package com.orbit.assistant.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SiteLooksTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = 1_000L

    private fun store() = SiteLooks(tmp.root, clock = { now })

    @Test
    fun fallbackNameDropsWwwSubdomainsAndSuffix() {
        assertEquals("example", SiteNames.fallback("www.example.com"))
        assertEquals("example", SiteNames.fallback("shop.example.com"))
        assertEquals("example", SiteNames.fallback("mail.example.com.cn"))
        assertEquals("localhost", SiteNames.fallback("localhost"))
        assertEquals("192.168.1.1", SiteNames.fallback("192.168.1.1"))
    }

    @Test
    fun initialIsFirstCharacterUppercased() {
        assertEquals("E", SiteNames.initial("example"))
        assertEquals("\u8d2d", SiteNames.initial("\u8d2d\u7269"))
        assertEquals("?", SiteNames.initial(" "))
    }

    @Test
    fun tileColorIsStablePerHostAndFromThePalette() {
        val a = SiteTiles.color("shop.example.com")
        assertEquals(a, SiteTiles.color("shop.example.com"))
        assertEquals(SiteTiles.color("example.com"), SiteTiles.color("www.example.com"))
        assertTrue(a in SiteTiles.PALETTE)
        // \u4e0d\u540c\u7684\u4e3b\u673a\u540d\u5927\u4f53\u5206\u6563\u5230\u4e0d\u540c\u989c\u8272\u4e0a
        val colors = (1..40).map { SiteTiles.color("site$it.example.com") }.toSet()
        assertTrue(colors.size >= 6)
    }

    @Test
    fun pickPrefersDeclaredNameThenTitlePart() {
        assertEquals("\u8d2d\u7269" to SiteNames.RANK_DECLARED, SiteNames.pick("\u8d2d\u7269", "\u968f\u4fbf\u4ec0\u4e48 - \u522b\u7684", false))
        assertEquals("\u8d2d\u7269" to SiteNames.RANK_HOME_TITLE, SiteNames.pick(null, "\u8d2d\u7269 - \u597d\u4e1c\u897f\u90fd\u5728\u8fd9\u91cc", true))
        assertEquals("\u8d2d\u7269" to SiteNames.RANK_DECLARED, SiteNames.pick("\u8d2d\u7269", "\u767b\u5f55 - \u8d2d\u7269", false))
        assertEquals("12306-\u94c1\u8def" to SiteNames.RANK_HOME_TITLE, SiteNames.pick(null, "12306-\u94c1\u8def", true))
        assertNull(SiteNames.pick(null, "  ", true))
        assertEquals(SiteNames.MAX_LEN, SiteNames.pick("\u4e00\u4e8c\u4e09\u56db\u4e94\u516d\u4e03\u516b\u4e5d\u5341\u4e00\u4e8c\u4e09\u56db\u4e94", null, true)!!.first.length)
    }

    @Test
    fun otherPagesTitlesDoNotNameTheSite() {
        // \u767b\u5f55\u3001\u6587\u7ae0\u8fd9\u7c7b\u9875\u9762\u7684\u6807\u9898\u54ea\u4e00\u6bb5\u662f\u7f51\u7ad9\u540d\u8bf4\u4e0d\u51c6:\u4e0d\u8d77\u540d
        assertNull(SiteNames.pick(null, "\u793a\u4f8b - \u7edf\u4e00\u767b\u5f55", false))
        assertNull(SiteNames.pick(" ", "\u6e05\u65b0\u8584\u8377\u7259\u818f | \u8d2d\u7269", false))
        // \u540c\u4e00\u4e2a\u6807\u9898\u5728\u9996\u9875\u4e0a\u53d6\u7b2c\u4e00\u6bb5
        assertEquals("\u793a\u4f8b" to SiteNames.RANK_HOME_TITLE, SiteNames.pick(null, "\u793a\u4f8b - \u7edf\u4e00\u767b\u5f55", true))
    }

    @Test
    fun namesFromOtherPagesTitlesSavedEarlierAreDropped() {
        tmp.root.resolve("browser_sites.json").writeText(
            """{"example.com":{"name":"\u7edf\u4e00\u767b\u5f55","rank":1,"iconAt":5},"shop.example.com":{"name":"\u8d2d\u7269","rank":2}}""",
        )
        val s = store()
        assertEquals(SiteLook(null, 0, 5), s.entries.value["example.com"])
        assertEquals("example", s.face("m.example.com").name)
        assertEquals("\u8d2d\u7269", s.face("shop.example.com").name)
        // \u9996\u9875\u7684\u540d\u5b57\u8865\u4e0a\u6765
        s.named("example.com", "\u793a\u4f8b", SiteNames.RANK_HOME_TITLE)
        assertEquals("\u793a\u4f8b", s.face("m.example.com").name)
    }

    @Test
    fun homePageIsRootPath() {
        assertTrue(SiteNames.isHomePage("https://example.com"))
        assertTrue(SiteNames.isHomePage("https://example.com/?from=x"))
        assertEquals(false, SiteNames.isHomePage("https://example.com/a"))
    }

    @Test
    fun parseReadsTheScriptResult() {
        assertEquals("\u8d2d\u7269" to "\u9996\u9875", SiteNames.parse("\"{\\\"site\\\":\\\"\u8d2d\u7269\\\",\\\"title\\\":\\\"\u9996\u9875\\\"}\""))
        assertEquals(null to "\u9996\u9875", SiteNames.parse("\"{\\\"site\\\":\\\"\\\",\\\"title\\\":\\\"\u9996\u9875\\\"}\""))
        assertNull(SiteNames.parse("null"))
        assertNull(SiteNames.parse(null))
    }

    @Test
    fun namesKeepTheMostReliableAndReachTheRegistrableDomain() {
        val s = store()
        s.named("shop.example.com", "\u8d2d\u7269\u9891\u9053", SiteNames.RANK_HOME_TITLE)
        assertEquals("\u8d2d\u7269\u9891\u9053", s.face("shop.example.com").name)
        assertEquals("\u8d2d\u7269\u9891\u9053", s.face("m.example.com").name)
        s.named("example.com", "\u8d2d\u7269", SiteNames.RANK_DECLARED)
        // \u522b\u7684\u5b50\u57df\u540d\u7684\u9996\u9875\u6807\u9898\u4e0d\u62a2\u53ef\u6ce8\u518c\u57df\u540d\u4e0a\u66f4\u53ef\u9760\u7684\u540d\u5b57
        s.named("m.example.com", "\u79fb\u52a8\u7248", SiteNames.RANK_HOME_TITLE)
        assertEquals("\u8d2d\u7269", s.face("example.com").name)
        assertEquals("\u79fb\u52a8\u7248", s.face("m.example.com").name)
        // \u4e3b\u673a\u540d\u672c\u8eab:\u4e0d\u6bd4\u539f\u6765\u5dee\u5c31\u6362
        s.named("shop.example.com", "\u8d2d\u7269\u5546\u57ce", SiteNames.RANK_DECLARED)
        s.named("shop.example.com", "\u9996\u9875\u6807\u9898", SiteNames.RANK_HOME_TITLE)
        assertEquals("\u8d2d\u7269\u5546\u57ce", s.face("shop.example.com").name)
        // \u5b58\u4e0b\u6765\u4e86
        assertEquals(s.entries.value, store().entries.value)
    }

    @Test
    fun faceFallsBackWhenNothingKnown() {
        val f = store().face("news.example.org")
        assertEquals("example", f.name)
        assertEquals("E", f.initial)
        assertEquals(SiteTiles.color("news.example.org"), f.color)
        assertNull(f.icon)
    }

    @Test
    fun iconsGoToHostAndToRegistrableOnlyWhenMissing() {
        val s = store()
        assertEquals(listOf("m.example.com", "example.com"), s.iconTargets("m.example.com"))
        s.iconFile("m.example.com").apply { parentFile?.mkdirs(); writeText("x") }
        s.iconSaved("m.example.com")
        s.iconSaved("example.com")
        assertEquals(listOf("shop.example.com"), s.iconTargets("shop.example.com"))
        // \u521a\u5b58\u8fc7\u7684\u4e0d\u91cd\u5b58,\u8fc7\u4e86\u4e00\u9635\u518d\u5b58
        assertEquals(emptyList<String>(), s.iconTargets("example.com"))
        assertEquals(emptyList<String>(), s.iconTargets("m.example.com"))
        // \u6ca1\u6709\u81ea\u5df1\u7684\u56fe\u6807\u7684\u5b50\u57df\u540d\u7528\u53ef\u6ce8\u518c\u57df\u540d\u7684
        val f = s.face("shop.example.com")
        assertEquals(s.iconFile("example.com"), f.icon)
        assertEquals(1_000L, f.iconAtMs)
        now = 1_000L + SiteLooks.ICON_REFRESH_MS
        assertEquals(listOf("m.example.com"), s.iconTargets("m.example.com"))
        s.iconSaved("shop.example.com")
        assertEquals(s.iconFile("shop.example.com"), s.face("shop.example.com").icon)
        assertNotEquals(f.iconAtMs, s.face("shop.example.com").iconAtMs)
    }

    @Test
    fun corruptFileStartsEmpty() {
        tmp.root.resolve("browser_sites.json").writeText("{not json")
        assertEquals(emptyMap<String, SiteLook>(), store().entries.value)
    }
}
