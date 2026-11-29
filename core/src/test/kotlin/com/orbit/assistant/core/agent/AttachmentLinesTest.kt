package com.orbit.assistant.core.agent

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u9644\u4ef6\u884c\u7684\u5199\u6cd5:\u8bdd\u5728\u524d\u3001\u6bcf\u4e2a\u9644\u4ef6\u4e00\u884c\u5728\u540e,\u62c6\u56de\u6765;\u65e7\u5bf9\u8bdd\u91cc\u7684\u5199\u6cd5,\u53ea\u662f\u770b\u7740\u50cf\u9644\u4ef6\u884c\u7684\u8bdd\u3002 */
class AttachmentLinesTest {
    @Test fun composeWritesWhatParseReads() {
        val files = listOf("/workspace/inbox/a.png" to "3 KB", "/workspace/inbox/b.docx" to "1.0 MB")
        val text = AttachmentLines.compose("\u67e5\u4e00\u4e0b", files)
        assertEquals("\u67e5\u4e00\u4e0b\n\u9644\u4ef6:/workspace/inbox/a.png(3 KB)\n\u9644\u4ef6:/workspace/inbox/b.docx(1.0 MB)", text)
        assertEquals(AttachmentLines.Parsed(files, "\u67e5\u4e00\u4e0b"), AttachmentLines.parse(text))
        assertEquals("\u9644\u4ef6:/workspace/inbox/a.png(3 KB)", AttachmentLines.compose("", listOf("/workspace/inbox/a.png" to "3 KB")))
    }

    // \u65e7\u5bf9\u8bdd\u91cc\u5b58\u4e0b\u7684\u5199\u6cd5:\u540d\u5b57\u91cc\u5e26\u62ec\u53f7\u3001\u53ea\u6709\u9644\u4ef6\u6ca1\u6709\u8bdd\u3001\u5927\u5c0f\u662f\u5b57\u8282
    @Test fun oldMessagesParseTheSameWay() {
        assertEquals(
            AttachmentLines.Parsed(listOf("/workspace/inbox/\u62a5\u8868 (1).csv" to "2 KB", "/workspace/inbox/x" to "512 B"), ""),
            AttachmentLines.parse("\u9644\u4ef6:/workspace/inbox/\u62a5\u8868 (1).csv(2 KB)\n\u9644\u4ef6:/workspace/inbox/x(512 B)"),
        )
    }

    @Test fun linesThatOnlyLookLikeAttachmentsStayInTheWords() {
        for (t in listOf("\u9644\u4ef6:/etc/passwd(1 KB)", "\u9644\u4ef6:/workspace/inbox/a.pdf", "\u9644\u4ef6:/workspace/inbox/a.pdf(\u5f88\u5927)", "\u770b\u770b\u9644\u4ef6:/workspace/inbox/a.pdf(1 KB)")) {
            assertEquals(t, AttachmentLines.Parsed(emptyList(), t), AttachmentLines.parse(t))
        }
        assertEquals(AttachmentLines.Parsed(emptyList(), "\u666e\u901a\u7684\u4e00\u53e5\u8bdd"), AttachmentLines.parse("  \u666e\u901a\u7684\u4e00\u53e5\u8bdd "))
    }
}
