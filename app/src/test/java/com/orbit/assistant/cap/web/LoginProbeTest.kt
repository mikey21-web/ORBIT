package com.orbit.assistant.cap.web

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginProbeTest {
    private fun signals(
        url: String = "https://shop.example.com/",
        pw: Boolean = false,
        account: List<String> = emptyList(),
        avatars: Int = 0,
    ) = LoginSignals(url, pw, account, avatars)

    private fun state(vararg account: String, pw: Boolean = false, avatars: Int = 0, url: String = "https://shop.example.com/") =
        LoginProbe.classify(signals(url, pw, account.toList(), avatars))

    @Test fun signedOutSignals() {
        assertEquals(LoginState.SignedOut, state(pw = true))
        assertEquals(LoginState.SignedOut, state("\u9996\u9875", "\u767b\u5f55/\u6ce8\u518c"))
        assertEquals(LoginState.SignedOut, state("Sign in"))
    }

    @Test fun signedInNeedsAProminentLogoutOrAccountEntry() {
        assertEquals(LoginState.SignedIn, state("\u9996\u9875", "\u9000\u51fa\u767b\u5f55"))
        assertEquals(LoginState.SignedIn, state("Log out"))
        assertEquals(LoginState.SignedIn, state("\u9000\u51fa"))
        assertEquals(LoginState.SignedIn, state("\u4e2a\u4eba\u4e2d\u5fc3"))
        assertEquals(LoginState.SignedIn, state("Sign out ›"))
    }

    @Test fun helpAndLookalikeLinksAreNotLogout() {
        // \u6ce8\u9500\u8d26\u53f7\u7684\u8bf4\u660e\u3001\u5e2e\u52a9\u9875,\u4ee5\u53ca\u300c\u9000\u51fa\u300d\u5f00\u5934\u7684\u522b\u7684\u610f\u601d
        assertEquals(LoginState.Unknown, state("\u8d26\u53f7\u6ce8\u9500"))
        assertEquals(LoginState.Unknown, state("\u6ce8\u9500\u8bf4\u660e"))
        assertEquals(LoginState.Unknown, state("\u9000\u51fa\u5168\u5c4f"))
        assertEquals(LoginState.Unknown, state("How to log out"))
        assertEquals(LoginState.Unknown, state("Log out of every device you have ever used"))
    }

    @Test fun avatarsAloneNeverDecide() {
        assertEquals(LoginState.Unknown, state(avatars = 3))
        // \u5934\u50cf\u53ea\u6321\u4f4f\u300c\u5df2\u9000\u51fa\u300d
        assertEquals(LoginState.Unknown, state("\u767b\u5f55", avatars = 1))
    }

    @Test fun conflictsAndLoginPagesAreUnknown() {
        assertEquals(LoginState.Unknown, state())
        // \u6539\u5bc6\u7801\u9875:\u5bc6\u7801\u6846\u548c\u9000\u51fa\u94fe\u63a5\u90fd\u5728
        assertEquals(LoginState.Unknown, state("\u9000\u51fa\u767b\u5f55", pw = true))
        assertEquals(LoginState.Unknown, state("\u767b\u5f55", "\u4e2a\u4eba\u4e2d\u5fc3"))
        // \u5355\u70b9\u767b\u5f55\u3001\u901a\u884c\u8bc1\u8df3\u8f6c\u9014\u4e2d\u4e0d\u4e0b\u7ed3\u8bba,\u54ea\u6015\u6709\u5bc6\u7801\u6846
        assertEquals(LoginState.Unknown, state(pw = true, url = "https://passport.example.com/login?return=/"))
        assertEquals(LoginState.Unknown, state("\u9000\u51fa\u767b\u5f55", url = "https://example.com/sso/callback"))
    }

    @Test fun loginUrlMatchesPathSegmentsOnly() {
        assertTrue(LoginProbe.loginUrl("https://a.example.com/user/login"))
        assertTrue(LoginProbe.loginUrl("https://a.example.com/signin"))
        assertTrue(LoginProbe.loginUrl("https://a.example.com/oauth/authorize"))
        assertFalse(LoginProbe.loginUrl("https://a.example.com/blog-in-spring"))
        assertFalse(LoginProbe.loginUrl("https://a.example.com/search?q=login"))
        assertFalse(LoginProbe.loginUrl(null))
    }

    @Test fun parsesTheScriptResult() {
        val inner = """{"url":"https://a.example.com/","pw":true,"account":["\u767b\u5f55"],"avatars":2}"""
        val s = LoginProbe.parse(JsonPrimitive(inner).toString())!!
        assertEquals("https://a.example.com/", s.url)
        assertTrue(s.passwordVisible)
        assertEquals(listOf("\u767b\u5f55"), s.account)
        assertEquals(2, s.avatars)
        assertNull(LoginProbe.parse("null"))
        assertNull(LoginProbe.parse(null))
        assertNull(LoginProbe.parse("\"not json\""))
    }
}
