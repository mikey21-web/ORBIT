package com.orbit.assistant.core.screen.uistate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenDiagnosisTest {
    private fun facts(
        hasWindow: Boolean = true, readable: Int = 10, changing: Boolean = false, black: List<Boolean> = listOf(false, false),
        texts: List<String> = listOf("\u8bbe\u7f6e", "WLAN"), password: Boolean = false,
    ) = ScreenFacts("com.x", hasWindow, readable, changing, black, texts, password)

    @Test fun normalScreen() {
        val c = ScreenDiagnosis.classify(facts())
        assertEquals(ScreenState.NORMAL, c.state); assertFalse(c.needsHuman)
    }

    @Test fun blankWithoutWindowOrElements() {
        assertEquals(ScreenState.BLANK, ScreenDiagnosis.classify(facts(hasWindow = false, readable = 0, black = emptyList())).state)
        val c = ScreenDiagnosis.classify(facts(readable = 0, texts = emptyList()))
        assertEquals(ScreenState.BLANK, c.state); assertFalse(c.needsHuman)
    }

    @Test fun unreadableWindowIsNotNoWindow() {
        val none = ScreenFacts(null, false, 0, false, emptyList(), emptyList(), false, anyWindow = false)
        assertEquals(ScreenDiagnosis.NO_WINDOW, ScreenDiagnosis.classify(none).cause)
        assertEquals(ScreenDiagnosis.UNREADABLE_WINDOW, ScreenDiagnosis.classify(none.copy(anyWindow = true)).cause)
    }

    @Test fun persistentBlackFramesAreUnavailableWithoutClaimingSecureWindow() {
        val readable = ScreenDiagnosis.classify(facts(black = listOf(true, true)))
        assertEquals(ScreenState.CAPTURE_UNAVAILABLE, readable.state)
        assertFalse("readable controls remain a usable fallback", readable.needsHuman)
        assertTrue(readable.cause.orEmpty().contains("cannot be distinguished"))

        val empty = ScreenDiagnosis.classify(facts(readable = 0, black = listOf(true, true), texts = emptyList()))
        assertEquals(ScreenState.CAPTURE_UNAVAILABLE, empty.state)
        assertTrue(empty.needsHuman)
        assertEquals(ScreenDiagnosis.DISPLAY_CAPTURE, empty.takeoverReason)
        assertEquals("payment", ScreenDiagnosis.classify(facts(black = listOf(true, true), texts = listOf("\u786e\u8ba4\u652f\u4ed8"))).takeoverReason)
        assertEquals("captcha", ScreenDiagnosis.classify(facts(black = listOf(true, true), texts = listOf("\u5b89\u5168\u9a8c\u8bc1"))).takeoverReason)
        assertEquals("login", ScreenDiagnosis.classify(facts(black = listOf(true, true), password = true)).takeoverReason)
        // \u6ca1\u6709\u7a97\u53e3\u65f6\u7684\u9ed1\u5c4f\u53ea\u662f\u7a7a\u767d
        assertEquals(ScreenState.BLANK, ScreenDiagnosis.classify(facts(hasWindow = false, readable = 0, black = listOf(true, true))).state)
        // \u6839\u8282\u70b9\u4e0d\u53ef\u8bfb\u4f46\u7cfb\u7edf\u4ecd\u6709 App \u7a97\u53e3/\u524d\u53f0\u4efb\u52a1\u65f6,\u540c\u6837\u4e0d\u80fd\u9000\u56de\u300c\u6ca1\u6709 App\u300d\u6216\u4e0d\u65ad\u91cd\u8bd5\u3002
        val unreadable = ScreenFacts(null, false, 0, false, listOf(true, true), emptyList(), false,
            anyWindow = true, foregroundApp = "com.x")
        val unavailable = ScreenDiagnosis.classify(unreadable)
        assertEquals(ScreenState.CAPTURE_UNAVAILABLE, unavailable.state)
        assertEquals("com.x", unavailable.currentApp)
        assertTrue(unavailable.needsHuman)
    }

    @Test fun oneBlackFrameIsNotPersistentCaptureFailure() {
        assertEquals(ScreenState.NORMAL, ScreenDiagnosis.classify(facts(black = listOf(true))).state)
        assertEquals(ScreenState.NORMAL, ScreenDiagnosis.classify(facts(black = listOf(false, true))).state)
    }

    @Test fun blackWhileChangingIsLoading() {
        val c = ScreenDiagnosis.classify(facts(changing = true, black = listOf(true, true)))
        assertEquals(ScreenState.LOADING, c.state); assertFalse(c.needsHuman)
    }

    @Test fun animationWithReadableContentIsUsable() {
        val c = ScreenDiagnosis.classify(facts(changing = true))
        assertEquals(ScreenState.NORMAL, c.state); assertFalse(c.needsHuman)
    }

    @Test fun changingWithoutReadableContentStillLoads() {
        assertEquals(ScreenState.LOADING, ScreenDiagnosis.classify(facts(changing = true, readable = 0)).state)
        assertEquals(ScreenState.LOADING, ScreenDiagnosis.classify(facts(changing = true, hasWindow = false)).state)
    }

    @Test fun animationDoesNotBypassHumanOnlyPages() {
        assertEquals(ScreenState.NEEDS_HUMAN, ScreenDiagnosis.classify(facts(changing = true, password = true)).state)
    }

    @Test fun humanOnlyPages() {
        assertEquals("captcha", ScreenDiagnosis.classify(facts(texts = listOf("\u8bf7\u62d6\u52a8\u6ed1\u5757\u5b8c\u6210\u5b89\u5168\u9a8c\u8bc1"))).takeoverReason)
        assertEquals("payment", ScreenDiagnosis.classify(facts(texts = listOf("\u8bf7\u8f93\u5165\u652f\u4ed8\u5bc6\u7801"))).takeoverReason)
        assertEquals("login", ScreenDiagnosis.classify(facts(password = true)).takeoverReason)
        assertEquals("login", ScreenDiagnosis.classify(facts(texts = listOf("\u624b\u673a\u53f7", "\u83b7\u53d6\u9a8c\u8bc1\u7801"))).takeoverReason)
        assertTrue(ScreenDiagnosis.classify(facts(texts = listOf("Verify you are human"))).needsHuman)
        // \u666e\u901a\u8bbe\u7f6e\u9875\u91cc\u7684\u300c\u5bc6\u7801\u300d\u5b57\u6837\u4e0d\u7b97
        assertFalse(ScreenDiagnosis.classify(facts(texts = listOf("\u5bc6\u7801\u4e0e\u5b89\u5168", "\u9690\u79c1"))).needsHuman)
    }
}
