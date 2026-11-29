package com.orbit.assistant.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BrowserIdentityTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun userBrowsingDefaultsToMobile() {
        assertTrue(BrowserIdentity.mobile(loginForOrbit = false, agentMobile = false, userDesktop = false))
        // Agent \u90a3\u8fb9\u7528\u54ea\u4e00\u7248\u4e0d\u5f71\u54cd\u5e73\u5e38\u6d4f\u89c8
        assertTrue(BrowserIdentity.mobile(loginForOrbit = false, agentMobile = true, userDesktop = false))
    }

    @Test
    fun perSiteOverrideSwitchesToDesktop() {
        assertFalse(BrowserIdentity.mobile(loginForOrbit = false, agentMobile = true, userDesktop = true))
    }

    @Test
    fun loginForOrbitUsesTheAgentIdentity() {
        assertFalse(BrowserIdentity.mobile(loginForOrbit = true, agentMobile = false, userDesktop = false))
        assertTrue(BrowserIdentity.mobile(loginForOrbit = true, agentMobile = true, userDesktop = true))
    }

    @Test
    fun onlyNotLoggedInFavoritesGoThroughLogin() {
        assertTrue(BrowserIdentity.loginFlow(FavoriteSite("example.com", loggedIn = false)))
        assertFalse(BrowserIdentity.loginFlow(FavoriteSite("example.com", loggedIn = true)))
    }

    @Test
    fun userSiteModesFollowParentDomainAndPersist() {
        val m = UserSiteModes(tmp.root)
        assertFalse(m.isDesktop("example.com"))
        m.set("www.example.com", true)
        assertTrue(m.isDesktop("example.com"))
        assertTrue(m.isDesktop("m.example.com"))
        assertFalse(m.isDesktop("example.org"))
        assertTrue(UserSiteModes(tmp.root).isDesktop("shop.example.com"))
        // \u5728\u5b50\u57df\u540d\u4e0a\u6362\u56de\u624b\u673a\u7248:\u8fde\u4e0a\u7ea7\u7684\u8bb0\u5f55\u4e00\u8d77\u53bb\u6389
        m.set("m.example.com", false)
        assertFalse(m.isDesktop("example.com"))
        assertFalse(UserSiteModes(tmp.root).isDesktop("m.example.com"))
    }
}
