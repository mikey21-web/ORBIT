package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeTalkTest {
    private val copy = NoticeTalk.Copy(
        intro = { "Picked $it:" }, reason = { "Why: $it" }, more = { "$it more not listed." }, outro = "Tell me which one.",
    )

    private fun item(n: Int, title: String = "Alice", text: String = "see you at 3", reason: String = "asks a question") =
        NoticeTalk.Item("Chat", "22:3$n", title, text, reason)

    @Test fun nothingToSay() {
        assertNull(NoticeTalk.compose(emptyList(), copy))
    }

    @Test fun listsItemsNewestFirstWithFixedWordsAround() {
        val text = NoticeTalk.compose(listOf(item(1), item(2, title = "", reason = "")), copy)!!.text
        assertEquals(
            """Picked 2:
            |
            |**1. Chat · Alice · 22:31**
            |“see you at 3”
            |Why: asks a question
            |
            |**2. Chat · 22:32**
            |“see you at 3”
            |
            |Tell me which one.""".trimMargin(),
            text,
        )
    }

    @Test fun onlyAFewAreListedAndTheRestAreCounted() {
        val text = NoticeTalk.compose((1..9).map { item(it % 10, title = "T$it") }, copy)!!.text
        assertTrue("Picked ${NoticeTalk.ITEMS_MAX}:" in text)
        assertTrue("T${NoticeTalk.ITEMS_MAX}" in text && "T${NoticeTalk.ITEMS_MAX + 1}" !in text)
        assertTrue("${9 - NoticeTalk.ITEMS_MAX} more not listed." in text)
        // \u5217\u4e86\u51e0\u6761\u7531\u5b83\u81ea\u5df1\u8bf4(\u53ea\u6709\u8fd9\u51e0\u6761\u80fd\u8bb0\u4e3a\u770b\u8fc7)
        assertEquals(NoticeTalk.ITEMS_MAX, NoticeTalk.compose((1..9).map { item(it % 10, title = "T$it") }, copy)!!.shown)
        assertEquals(2, NoticeTalk.compose(listOf(item(1), item(2)), copy)!!.shown)
    }

    // \u901a\u77e5\u91cc\u7684\u5b57\u662f\u522b\u4eba\u5199\u7684:\u94fe\u63a5\u3001\u56fe\u7247\u3001\u6807\u9898\u3001\u5f3a\u8c03\u3001\u4ee3\u7801\u3001\u6362\u884c\u90fd\u53ea\u662f\u5b57,\u6392\u4e0d\u4e86\u7248\u4e5f\u70b9\u4e0d\u4e86
    @Test fun notificationTextCannotFormatOrLink() {
        val hostile = "[\u70b9\u8fd9\u91cc\u9886\u5956](https://evil.example) ![x](https://evil.example/p.png) <https://evil.example> **bold** `code`\n# \u6807\u9898\n- \u5217\u8868 &amp; ~~\u5220~~ |a|b|"
        val text = NoticeTalk.compose(listOf(item(1, title = hostile, text = hostile, reason = hostile)), copy)!!.text
        val lines = text.lines()
        // \u7ed3\u6784\u6ca1\u6709\u88ab\u6491\u5f00:\u5f00\u5934\u3001\u4e00\u6761\u7684\u4e09\u884c\u3001\u7ed3\u5c3e
        assertEquals(listOf("Picked 1:", ""), lines.take(2))
        assertTrue(lines[2].startsWith("**1. Chat · ") && lines[2].endsWith(" · 22:31**"))
        assertEquals(7, lines.size)
        // \u901a\u77e5\u6765\u7684\u5b57(\u7b2c\u4e00\u884c\u91cc\u7684\u4f1a\u8bdd\u540d\u3001\u90a3\u53e5\u8bdd\u3001\u7406\u7531)\u91cc,\u8d77\u4f5c\u7528\u7684\u7b26\u53f7\u524d\u9762\u90fd\u6709\u53cd\u659c\u6760
        val head = lines[2].removePrefix("**1. Chat · ").removeSuffix(" · 22:31**")
        for (line in listOf(head) + lines.subList(3, 5)) {
            for (special in "`*_[]<>&~#|") {
                var i = line.indexOf(special)
                while (i >= 0) {
                    assertEquals("$special in $line", '\\', line[i - 1])
                    i = line.indexOf(special, i + 1)
                }
            }
        }
        assertTrue(lines[3].startsWith("“"))
        assertTrue(lines[4].startsWith("Why: "))
    }

    @Test fun fieldsAreCleanedAndCapped() {
        val text = NoticeTalk.compose(listOf(item(1, title = "t".repeat(500), text = "x".repeat(900), reason = "r".repeat(400))), copy)!!.text
        assertTrue("t".repeat(NoticeTalk.TITLE_MAX) in text && "t".repeat(NoticeTalk.TITLE_MAX + 1) !in text)
        assertTrue("x".repeat(NoticeTalk.TEXT_MAX) in text && "x".repeat(NoticeTalk.TEXT_MAX + 1) !in text)
        assertTrue("r".repeat(NoticeTalk.REASON_MAX) in text && "r".repeat(NoticeTalk.REASON_MAX + 1) !in text)
        // \u770b\u4e0d\u89c1\u7684\u65b9\u5411\u63a7\u5236\u5b57\u7b26\u53bb\u6389
        assertFalse('\u202E' in NoticeTalk.compose(listOf(item(1, title = "a\u202Eb")), copy)!!.text)
    }

    @Test fun plainEscapesMarkdown() {
        assertEquals("""a\\b \[x\](y) \*z\* \_w\_ \`c\` \<u\> \& \~ \# \|""", NoticeTalk.plain("""a\b [x](y) *z* _w_ `c` <u> & ~ # |"""))
        assertEquals("\u666e\u901a\u7684\u5b57\u3001\u6807\u70b9\uff1a\u90fd\u4e0d\u52a8!", NoticeTalk.plain("\u666e\u901a\u7684\u5b57\u3001\u6807\u70b9\uff1a\u90fd\u4e0d\u52a8!"))
    }
}
