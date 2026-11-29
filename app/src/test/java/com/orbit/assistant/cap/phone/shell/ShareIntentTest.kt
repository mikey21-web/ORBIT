package com.orbit.assistant.cap.phone.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareIntentTest {
    private val text = "\u660e\u5929 7 \u70b9\u89c1; \"\u597d\" && echo hi"

    @Test fun singleShareScreenIsNamedDirectly() {
        assertEquals(
            listOf("am", "start", "--display", "7", "-a", "android.intent.action.SEND", "-t", "text/plain",
                "--es", "android.intent.extra.TEXT", text, "-n", "com.example.chat/.ShareActivity"),
            ShareIntent.amArgs(7, "com.example.chat", text, "com.example.chat/.ShareActivity"),
        )
    }

    @Test fun severalShareScreensOnlyLimitThePackage() {
        val args = ShareIntent.amArgs(7, "com.example.chat", text, null)
        assertEquals(listOf("-p", "com.example.chat"), args.takeLast(2))
        // \u6587\u5b57\u539f\u6837\u4f5c\u4e00\u4e2a\u53c2\u6570,\u4e0d\u7ecf shell \u62c6\u5f00
        assertEquals(text, args[args.indexOf("android.intent.extra.TEXT") + 1])
    }
}
