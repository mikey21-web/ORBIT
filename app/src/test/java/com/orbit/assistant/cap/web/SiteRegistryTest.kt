package com.orbit.assistant.cap.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SiteRegistryTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = 1_000L

    private fun registry() = SiteRegistry(tmp.root, clock = { now })

    @Test
    fun orderAndPersistence() {
        val r = registry()
        r.visited("a.example.com"); now += 10
        r.visited("WWW.B.example.org"); now += 10
        r.visited("c.example.net"); now += 10
        r.markLoggedIn("a.example.com")
        val hosts = r.list().map { it.host }
        // \u767b\u5f55\u8fc7\u7684\u5728\u524d,\u518d\u6309\u6700\u8fd1\u8bbf\u95ee
        assertEquals(listOf("a.example.com", "c.example.net", "b.example.org"), hosts)
        val again = registry().list()
        assertEquals(hosts, again.map { it.host })
        assertTrue(again.first().loggedInByUser)
        assertEquals(1_000L, again.first().lastVisitMs)
    }

    @Test
    fun revisitUpdatesTimeAndRemoveForgets() {
        val r = registry()
        r.visited("a.example.com"); now += 10
        r.visited("b.example.com"); now += 10
        r.visited("a.example.com")
        assertEquals(listOf("a.example.com", "b.example.com"), r.list().map { it.host })
        r.remove("a.example.com")
        assertEquals(listOf("b.example.com"), registry().list().map { it.host })
    }

    @Test
    fun markLoggedInSurvivesRestart() {
        registry().markLoggedIn("shop.example.com")
        val e = registry().list().single()
        assertEquals("shop.example.com", e.host)
        assertTrue(e.loggedInByUser)
    }

    @Test
    fun ignoresBlankAndNonHosts() {
        val r = registry()
        r.visited("")
        r.visited("not a host")
        r.visited("https://x.example.com/path")
        assertEquals(listOf("x.example.com"), r.list().map { it.host })
    }

    @Test
    fun corruptFileMovedAsideNotOverwritten() {
        val f = tmp.root.resolve("sites.json")
        f.writeText("{ not json")
        val r = registry()
        assertTrue(r.list().isEmpty())
        r.visited("a.example.com")
        val aside = tmp.root.listFiles()!!.filter { it.name.startsWith("sites.json.corrupt-") }
        assertEquals(1, aside.size)
        assertEquals("{ not json", aside.single().readText())
        assertEquals(listOf("a.example.com"), registry().list().map { it.host })
    }

    @Test
    fun clearForgetsEverything() {
        val r = registry()
        r.visited("a.example.com")
        r.markLoggedIn("b.example.com")
        r.clear()
        assertTrue(registry().list().isEmpty())
    }

    @Test
    fun loginObservationsFollowThePage() {
        val r = registry()
        assertTrue(r.loginObserved("a.example.com", LoginState.SignedIn))
        assertTrue(registry().list().single().loggedInByUser)
        // \u770b\u4e0d\u51fa\u7684\u4e0d\u52a8,\u540c\u6837\u7684\u7ed3\u679c\u4e0d\u91cd\u5199
        assertFalse(r.loginObserved("a.example.com", LoginState.Unknown))
        assertFalse(r.loginObserved("a.example.com", LoginState.SignedIn))
        // \u4f1a\u8bdd\u8fc7\u671f:\u770b\u51fa\u5df2\u9000\u51fa\u5c31\u53bb\u6389
        assertTrue(r.loginObserved("a.example.com", LoginState.SignedOut))
        assertFalse(registry().list().single().loggedInByUser)
        // \u6ca1\u767b\u8bb0\u8fc7\u7684\u7ad9\u70b9\u770b\u51fa\u5df2\u9000\u51fa\u4e0d\u65b0\u5efa
        assertFalse(r.loginObserved("b.example.com", LoginState.SignedOut))
        assertEquals(listOf("a.example.com"), r.list().map { it.host })
    }

    @Test
    fun challengeLifecycle() {
        val r = registry()
        r.markLoggedIn("shop.example.com")
        r.challenged("shop.example.com", "access_blocked")
        // \u8de8\u91cd\u542f\u4fdd\u7559,\u767b\u5f55\u72b6\u6001\u4e0e\u8bbf\u95ee\u65f6\u95f4\u4e0d\u53d7\u5f71\u54cd
        val e = registry().list().single()
        assertTrue(e.challenged(now))
        assertEquals("access_blocked", e.challenge)
        assertTrue(e.loggedInByUser)
        now += 10
        r.visited("shop.example.com")
        assertEquals(setOf("shop.example.com"), registry().challengedSites())
        // \u767b\u5f55\u6838\u5b9e\u4e0d\u6e05\u6389\u5b83
        r.markLoggedIn("shop.example.com")
        assertEquals(setOf("shop.example.com"), r.challengedSites())
        // \u8fc7\u671f\u540e\u4e0d\u518d\u7b97
        now += SiteRegistry.CHALLENGE_TTL_MS
        assertTrue(r.challengedSites().isEmpty())
        assertFalse(r.list().single().challenged(now))
        // \u518d\u78b0\u5230\u4e00\u6b21\u91cd\u65b0\u7b97;\u6e05\u9664\u8be5\u7ad9\u6570\u636e(\u4ece\u767b\u8bb0\u8868\u53bb\u6389)\u540e\u6ca1\u6709\u4e86
        r.challenged("shop.example.com", "captcha")
        assertEquals(setOf("shop.example.com"), r.challengedSites())
        r.remove("shop.example.com")
        assertTrue(registry().challengedSites().isEmpty())
    }

    @Test
    fun repeatedChallengeWithinTheRefreshWindowIsNotRewritten() {
        val r = registry()
        r.challenged("shop.example.com", "captcha")
        val file = tmp.root.resolve("sites.json")
        val first = file.readText()
        now += SiteRegistry.CHALLENGE_REFRESH_MS - 1
        r.challenged("shop.example.com", "captcha")
        assertEquals(first, file.readText())
        // \u6362\u4e86\u79cd\u7c7b\u3001\u6216\u8fc7\u4e86\u5237\u65b0\u65f6\u95f4\u624d\u91cd\u5199
        r.challenged("shop.example.com", "access_blocked")
        assertEquals("access_blocked", registry().list().single().challenge)
        now += SiteRegistry.CHALLENGE_REFRESH_MS
        r.challenged("shop.example.com", "access_blocked")
        assertEquals(now, registry().list().single().challengedAtMs)
        assertEquals(setOf("captcha", "access_blocked"), SiteRegistry.CHALLENGE_KINDS)
    }
}
