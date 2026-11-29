package com.orbit.assistant.cap.web

import com.orbit.assistant.core.net.NetProxy
import com.orbit.assistant.core.net.ProxyAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u5185\u7f6e\u6d4f\u89c8\u5668\u600e\u4e48\u7528\u7f51\u7edc\u4ee3\u7406:\u652f\u6301\u624d\u8bbe\u3001\u5e26\u8d26\u53f7\u5bc6\u7801\u7684 SOCKS \u7528\u4e0d\u4e86;\u53ea\u66ff\u5f53\u524d\u7684 HTTP \u4ee3\u7406\u7b54\u8d26\u53f7\u5bc6\u7801\u3002 */
class WebProxyTest {
    private val saved = NetProxy.sharedSource

    @After fun restore() {
        NetProxy.sharedSource = saved
        NetProxy.shared.changed()
    }

    @Test fun modeFollowsSettingAndWebViewSupport() {
        assertEquals(WebProxy.Mode.Off, WebProxy.mode(null, true))
        val http = ProxyAddress.parse("http://u:p@10.0.0.2:8080")
        assertEquals(WebProxy.Mode.Applied, WebProxy.mode(http, true))
        assertEquals(WebProxy.Mode.Unsupported, WebProxy.mode(http, false))
        assertEquals(WebProxy.Mode.Applied, WebProxy.mode(ProxyAddress.parse("socks5://10.0.0.2:1080"), true))
        assertEquals(WebProxy.Mode.SocksWithCredentials, WebProxy.mode(ProxyAddress.parse("socks5://u:p@10.0.0.2:1080"), true))
    }

    @Test fun rulesNeverCarryCredentials() {
        assertEquals(listOf("http://10.0.0.2:8080"), WebProxy.rules(ProxyAddress.parse("http://u:p@10.0.0.2:8080")!!))
        assertEquals(listOf("socks5://[::1]:1080", "socks://[::1]:1080"), WebProxy.rules(ProxyAddress.parse("socks5h://[::1]:1080")!!))
    }

    @Test fun wrongCredentialsStopAfterThreeAnswersPerPage() {
        NetProxy.sharedSource = { "http://alice:wrong@proxy.example.test:3128" }
        val auth = WebProxyAuth()
        repeat(3) { assertEquals("alice" to "wrong", auth.credentialsFor("proxy.example.test")) }
        repeat(3) { assertNull(auth.credentialsFor("proxy.example.test")) }
    }

    @Test fun nextNavigationRetriesWithCorrectedCredentialsInTheSameTab() {
        NetProxy.sharedSource = { "http://alice:wrong@proxy.example.test:3128" }
        val auth = WebProxyAuth()
        repeat(3) { auth.credentialsFor("proxy.example.test") }
        assertNull(auth.credentialsFor("proxy.example.test"))

        NetProxy.sharedSource = { "http://alice:correct@proxy.example.test:3128" }
        auth.onPageStarted()
        repeat(3) { assertEquals("alice" to "correct", auth.credentialsFor("proxy.example.test")) }
        assertNull(auth.credentialsFor("proxy.example.test"))

        // \u5373\u4f7f\u8bbe\u7f6e\u6ca1\u6539,\u4e0b\u4e00\u9875\u4e5f\u80fd\u5728\u4ee3\u7406\u4f1a\u8bdd\u5931\u6548\u540e\u518d\u6b21\u8ba4\u8bc1\u3002
        auth.onPageStarted()
        assertEquals("alice" to "correct", auth.credentialsFor("proxy.example.test"))
    }

    @Test fun unrelatedAuthChallengesDoNotConsumeProxyRetries() {
        NetProxy.sharedSource = { "http://alice:pw@proxy.example.test:3128" }
        val auth = WebProxyAuth()
        repeat(4) {
            assertNull(auth.credentialsFor("site.example.test"))
            assertNull(auth.credentialsFor(null))
        }
        repeat(3) { assertEquals("alice" to "pw", auth.credentialsFor("proxy.example.test")) }
        assertNull(auth.credentialsFor("proxy.example.test"))
    }

    @Test fun eachTabHasItsOwnRetryBudget() {
        NetProxy.sharedSource = { "http://alice:pw@proxy.example.test:3128" }
        val first = WebProxyAuth()
        val second = WebProxyAuth()
        repeat(3) { first.credentialsFor("proxy.example.test") }
        assertNull(first.credentialsFor("proxy.example.test"))
        assertEquals("alice" to "pw", second.credentialsFor("proxy.example.test"))
        second.onPageStarted()
        assertNull(first.credentialsFor("proxy.example.test"))
    }

    @Test fun answersOnlyTheConfiguredHttpProxy() {
        NetProxy.sharedSource = { "http://alice:pw@proxy.example.test:3128" }
        NetProxy.shared.changed()
        assertEquals("alice" to "pw", WebProxy.credentialsFor("proxy.example.test"))
        assertNull("\u7f51\u7ad9\u81ea\u5df1\u7684\u767b\u5f55\u6846\u4e0d\u7b54", WebProxy.credentialsFor("site.example.test"))
        NetProxy.sharedSource = { "socks5://alice:pw@proxy.example.test:1080" }
        assertNull(WebProxy.credentialsFor("proxy.example.test"))
        NetProxy.sharedSource = { "" }
        assertNull(WebProxy.credentialsFor("proxy.example.test"))
    }
}
