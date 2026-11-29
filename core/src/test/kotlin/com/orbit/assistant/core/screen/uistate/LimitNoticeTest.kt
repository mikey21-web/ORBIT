package com.orbit.assistant.core.screen.uistate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LimitNoticeTest {
    private fun el(name: String, editable: Boolean = false) =
        UiElement("@e1", "text", name, 0, 0, listOf(0, 0, 999, 60), null, false, editable, false)
    private fun screen(vararg names: String, dialog: String? = null) = ScreenSnapshot("s", "www.example.com", names.map { el(it) }, 1080, 2400,
        web = WebInfo("https://www.example.com/", "t", "1", 200, dialog = dialog?.let { PageDialog(PageDialog.ALERT, it) }))

    @Test fun newShortLimitTextsAreFound() {
        val before = screen("\u804c\u4f4d\u8be6\u60c5", "\u7acb\u5373\u6c9f\u901a")
        for (t in listOf("\u4eca\u65e5\u6c9f\u901a\u6b21\u6570\u5df2\u7528\u5b8c", "\u60a8\u4eca\u5929\u7684\u6253\u62db\u547c\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650\uff0c\u660e\u5929\u518d\u6765", "\u64cd\u4f5c\u8fc7\u4e8e\u9891\u7e41\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5", "\u60a8\u5df2\u8fbe\u5230\u6c9f\u901a\u4e0a\u9650", "\u8d85\u8fc7\u6bcf\u65e5\u6295\u9012\u4e0a\u9650",
            "You've reached your daily limit", "Too many requests. Try again tomorrow.")) {
            assertEquals(t, t, LimitNotice.find(before, screen("\u804c\u4f4d\u8be6\u60c5", "\u7acb\u5373\u6c9f\u901a", t)))
        }
        // \u9875\u9762\u5f39\u6846\u7684\u8bdd\u4e5f\u7b97
        assertEquals("\u4eca\u65e5\u6b21\u6570\u5df2\u7528\u5b8c", LimitNotice.find(before, screen("\u804c\u4f4d\u8be6\u60c5", dialog = "\u4eca\u65e5\u6b21\u6570\u5df2\u7528\u5b8c")))
        // \u8bfb\u4e0d\u5230\u52a8\u4f5c\u524d\u7684\u4e00\u5c4f\u65f6,\u5c4f\u4e0a\u7684\u90fd\u7b97\u65b0\u51fa\u73b0\u7684
        assertEquals("\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650", LimitNotice.find(null, screen("\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650")))
    }

    @Test fun oldLongOrUnrelatedTextsAreNot() {
        val faq = screen("\u5e2e\u52a9\u4e2d\u5fc3", "\u6c9f\u901a\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650\u600e\u4e48\u529e?")
        assertNull(LimitNotice.find(faq, screen("\u5e2e\u52a9\u4e2d\u5fc3", "\u6c9f\u901a\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650\u600e\u4e48\u529e?", "\u5c55\u5f00")))
        assertNull(LimitNotice.find(null, screen("\u5df2\u53d1\u9001", "\u7f51\u7edc\u9519\u8bef\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5", "\u7ee7\u7eed\u6c9f\u901a")))
        assertNull(LimitNotice.find(null, screen("\u4e3a\u4ec0\u4e48\u6bcf\u5929\u7684\u6c9f\u901a\u6b21\u6570\u6709\u4e0a\u9650?" + "\u8bf4\u660e".repeat(80) + "\u5df2\u8fbe\u4e0a\u9650")))
        // \u8f93\u5165\u6846\u91cc\u6253\u7684\u5b57\u4e0d\u7b97
        assertNull(LimitNotice.find(null, ScreenSnapshot("s", "x", listOf(el("\u660e\u5929\u518d\u6765", editable = true)), 1080, 2400)))
        assertNull(LimitNotice.find(screen("a"), null))
    }
}
