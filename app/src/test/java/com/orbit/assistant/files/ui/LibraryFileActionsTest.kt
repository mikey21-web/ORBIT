package com.orbit.assistant.files.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFileActionsTest {
    private fun bytes(s: String) = s.toByteArray(Charsets.UTF_8).size

    /** \u526f\u672c\u8fde\u540c `.tmp` \u8981\u653e\u5f97\u8fdb\u6587\u4ef6\u540d\u7684 255 \u5b57\u8282,\u6269\u5c55\u540d\u7559\u7740(\u653e\u8fdb\u8349\u7a3f\u3001\u9884\u89c8\u90fd\u6309\u5b83\u8ba4\u7c7b\u578b),\u5b57\u4e0d\u5288\u5f00\u3002 */
    @Test fun copyNameKeepsTheExtensionAndFitsTheFileSystem() {
        val ascii = LibraryFileActions.copyName("r".repeat(230) + ".xlsx")
        assertTrue(ascii, ascii.endsWith(".xlsx"))
        assertTrue(bytes("$ascii.tmp") <= 255)

        // \u6309\u5b57\u8282\u622a:\u4e2d\u6587 83 \u4e2a\u5b57\u52a0 .pdf \u662f 253 \u5b57\u8282,\u63a5\u4e0a .tmp \u5c31\u8d85\u4e86
        val cjk = LibraryFileActions.copyName("\u62a5".repeat(83) + ".pdf")
        assertTrue(cjk, cjk.endsWith(".pdf"))
        assertTrue(bytes("$cjk.tmp") <= 255)

        // \u622a\u5230 240 \u5b57\u8282\u65f6\u90a3\u4e2a emoji \u653e\u4e0d\u4e0b,\u6574\u4e2a\u4e22\u6389,\u4e0d\u7559\u534a\u4e2a
        assertEquals("a".repeat(233) + ".txt", LibraryFileActions.copyName("a".repeat(233) + "\uD83D\uDE00" + ".txt"))

        assertEquals("\u5408\u540c.pdf", LibraryFileActions.copyName("\u5408\u540c.pdf"))
        assertEquals("a_b.txt", LibraryFileActions.copyName("a/b.txt"))
        assertEquals("attachment", LibraryFileActions.copyName(".."))
    }
}
