package com.orbit.assistant.core.screen.user

import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.VisibleTextLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class UserScreenTest {
    private val zone = ZoneOffset.UTC
    private val at = 1_761_624_120_000L

    @Test fun composeAndParse() {
        val text = UserScreenMessage.compose("s1", " \u7b2c\u4e09\u6761\u6709\u6ca1\u6709\u5751? ")
        assertEquals("[[screen:s1]]\n\u7b2c\u4e09\u6761\u6709\u6ca1\u6709\u5751?", text)
        val p = UserScreenMessage.parse(text)
        assertEquals(listOf("s1"), p.screens)
        assertEquals("\u7b2c\u4e09\u6761\u6709\u6ca1\u6709\u5751?", p.words)
        assertEquals("[[screen:s1]]", UserScreenMessage.compose("s1", ""))
        assertEquals("", UserScreenMessage.parse("[[screen:s1]]").words)
    }

    @Test fun ordinaryTextAndAttachmentsAreNotScreens() {
        val text = "\u770b\u770b\u8fd9\u5f20\u56fe\n\u9644\u4ef6:/workspace/inbox/a.jpg(12 KB)"
        assertFalse(UserScreenMessage.has(text))
        assertEquals(text, UserScreenMessage.parse(text).words)
        // \u53e5\u5b50\u4e2d\u95f4\u5199\u7740\u8fd9\u51e0\u4e2a\u5b57\u4e0d\u7b97
        assertFalse(UserScreenMessage.has("\u6211\u6253\u4e86 [[screen:s1]] \u8fd9\u51e0\u4e2a\u5b57"))
    }

    @Test fun saidSentences() {
        val s = UserScreen("s1", at, "com.example.pay", "\u652f\u4ed8")
        assertEquals("The user just captured the screen they are looking at (\u652f\u4ed8, Oct 28 04:02), with no words.", UserScreenPrompt.said("s1", s, "", zone))
        assertEquals("The user just captured the screen they are looking at (\u652f\u4ed8, Oct 28 04:02), with these words: \u8bb0\u4e00\u4e0b", UserScreenPrompt.said("s1", s, "\u8bb0\u4e00\u4e0b", zone))
        assertTrue(UserScreenPrompt.said("s1", s.copy(blocked = true), "", zone).contains("does not allow screenshots"))
        assertTrue(UserScreenPrompt.said("s9", null, "", zone).contains("no longer available"))
    }

    @Test fun earlierLine() {
        val s = UserScreen("s1", at, "com.example.pay", "\u652f\u4ed8", lines = listOf(ScreenLine("\u652f\u4ed8\u6210\u529f", 500, 200), ScreenLine("¥38.50", 500, 260)))
        assertEquals("(Screen s1 the user sent earlier: \u652f\u4ed8, Oct 28 04:02; the screen begins with \u300c\u652f\u4ed8\u6210\u529f ¥38.50\u300d)", UserScreenPrompt.earlier("s1", s, zone))
        assertTrue(UserScreenPrompt.earlier("s1", s.copy(lines = emptyList()), zone).contains("no text was read"))
        assertTrue(UserScreenPrompt.earlier("s1", s.copy(blocked = true), zone).contains("does not allow screenshots"))
        val long = s.copy(lines = listOf(ScreenLine("\u5b57".repeat(100), 0, 0)))
        assertEquals(UserScreenPrompt.GIST_CHARS + 1, UserScreenPrompt.gist(long)!!.length)
    }

    @Test fun appFallsBackToPackage() {
        assertEquals("com.example.pay", UserScreen("s", 0, "com.example.pay", null).app)
        assertEquals(UserScreen.UNKNOWN_APP, UserScreen("s", 0, null, null).app)
    }

    @Test fun jsonRoundTrip() {
        val s = UserScreen("s1", at, "com.example.pay", "\u652f\u4ed8", blocked = false, lines = listOf(ScreenLine("\u652f\u4ed8\u6210\u529f", 500, 200)), fromOcr = true)
        assertEquals(s, UserScreenJson.decode(UserScreenJson.encode(s)))
        assertNull(UserScreenJson.decode("not json"))
    }

    /** \u548c\u8bfb\u5c4f\u7aef\u53e3\u7ed9\u7684\u4e00\u6837:\u4e2d\u5fc3\u662f\u50cf\u7d20(\u6309 1080×2400),bounds \u5df2\u5f52\u4e00\u5230 0–999;[x]/[y]/[w]/[h] \u90fd\u6309 0–999 \u7ed9\u3002 */
    private fun el(name: String, x: Int, y: Int, secret: Boolean = false, w: Int = 100, h: Int = 20) =
        UiElement("r", "TextView", name, Math.round(x * 1079 / 999.0).toInt(), Math.round(y * 2399 / 999.0).toInt(),
            listOf(x - w / 2, y - h / 2, x + w / 2, y + h / 2), null, false, false, false, secret = secret)

    @Test fun linesFromTreeAndOcrTopToBottomLeftToRight() {
        val snap = ScreenSnapshot("u", "com.example.chat", listOf(el("\u53f3\u8fb9\u7684\u8bdd", 800, 300), el("\u5de6\u8fb9\u7684\u8bdd", 200, 302), el("\u5bc6\u7801", 500, 500, secret = true)), 1080, 2400)
        val ocr = listOf(
            VisibleTextLine("\u56fe\u7247\u91cc\u7684\u5b57", listOf(100, 600, 400, 640)),
            VisibleTextLine("12:30", listOf(20, 2, 120, 20)),
        )
        val (lines, fromOcr) = UserScreenText.lines(snap, ocr, top = 30, bottom = 960)
        assertEquals(listOf("\u5de6\u8fb9\u7684\u8bdd", "\u53f3\u8fb9\u7684\u8bdd", "\u56fe\u7247\u91cc\u7684\u5b57"), lines.map { it.text })
        // \u4ea4\u7ed9\u6a21\u578b\u7684\u4e2d\u5fc3\u70b9\u662f 0–999,\u4e0d\u662f\u50cf\u7d20
        assertEquals(200, lines[0].x)
        assertEquals(302, lines[0].y)
        assertTrue(fromOcr)
        val (treeOnly, noOcr) = UserScreenText.lines(snap, null)
        assertEquals(2, treeOnly.size)
        assertFalse(noOcr)
    }

    @Test fun rowThatOnlyJoinsItsChildrenIsLeftOut() {
        // \u4e00\u884c\u8bbe\u7f6e\u9879:\u6574\u884c\u7684\u540d\u5b57\u662f\u91cc\u9762\u4e24\u6bb5\u5b57\u8fde\u8d77\u6765,\u53ea\u7559\u91cc\u9762\u90a3\u4e24\u6bb5(\u5404\u6709\u5404\u7684\u4f4d\u7f6e);\u6574\u884c\u540d\u5b57\u91cc\u6709\u81ea\u5df1\u7684\u5b57\u65f6\u7167\u7559
        val snap = ScreenSnapshot("u", "com.example.settings", listOf(
            el("WLAN \u5bb6\u91cc\u7684\u7f51\u7edc", 500, 400, w = 900, h = 60), el("WLAN", 250, 400), el("\u5bb6\u91cc\u7684\u7f51\u7edc", 800, 400),
            el("\u79fb\u52a8\u7f51\u7edc", 500, 500, w = 900, h = 60), el("\u79fb\u52a8\u7f51\u7edc", 280, 500),
            el("\u84dd\u7259,\u5df2\u5f00\u542f", 500, 600, w = 900, h = 60), el("\u84dd\u7259", 250, 600),
        ), 1080, 2400)
        val (lines, _) = UserScreenText.lines(snap, null)
        assertEquals(listOf("WLAN", "\u5bb6\u91cc\u7684\u7f51\u7edc", "\u79fb\u52a8\u7f51\u7edc", "\u84dd\u7259", "\u84dd\u7259,\u5df2\u5f00\u542f"), lines.map { it.text })
    }

    @Test fun poorTreeNeedsOcr() {
        assertTrue(UserScreenText.needsOcr(ScreenSnapshot("u", "com.example.chat", emptyList(), 1080, 2400)))
        val rich = (0 until 10).map { el("\u7b2c $it \u884c", 500, 50 + it * 80) }
        assertFalse(UserScreenText.needsOcr(ScreenSnapshot("u", "com.example.chat", rich, 1080, 2400)))
    }
}
