package com.orbit.assistant.cap.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentsNamingTest {
    @Test fun stripsSeparatorsKeepsChinese() {
        assertEquals("\u62a5\u8868 (1).csv", Attachments.safeName("\u62a5\u8868 (1).csv"))
        assertEquals("etcpasswd", Attachments.safeName("../etc/passwd"))
        assertEquals("ab.txt", Attachments.safeName("a\\b.txt"))
        assertEquals("ab.txt", Attachments.safeName("a\u0000\u0007\nb.txt"))
        // \u6539\u5199\u65b9\u5411\u4e0e\u96f6\u5bbd\u5b57\u7b26:\u663e\u793a\u7684\u540d\u5b57\u548c\u5b9e\u9645\u7684\u4f1a\u5bf9\u4e0d\u4e0a
        assertEquals("invoicefdp.exe", Attachments.safeName("invoice‮fdp.exe"))
        assertEquals("ab", Attachments.safeName("a​ b"))
        assertEquals("attachment", Attachments.safeName("/../\u0001"))
        assertEquals("hidden", Attachments.safeName(".hidden"))
        // \u6700\u591a 120 \u5b57,\u4e14 UTF-8 \u4e0d\u8d85\u8fc7 240 \u5b57\u8282(\u7ed9\u7cfb\u7edf\u52a0\u5e8f\u53f7\u7559\u4f59\u5730),\u6269\u5c55\u540d\u4fdd\u7559
        val long = Attachments.safeName("\u957f".repeat(300) + ".txt")
        assertTrue(long.toByteArray().size <= 240)
        assertTrue(long.endsWith(".txt"))
        assertEquals(120, Attachments.safeName("a".repeat(300)).length)
        val emoji = Attachments.safeName("😀".repeat(200))
        assertFalse(emoji.last().isHighSurrogate())
    }

    @Test fun numberedKeepsExtension() {
        assertEquals("a.csv", Attachments.numbered("a.csv", 1))
        assertEquals("a (2).csv", Attachments.numbered("a.csv", 2))
        assertEquals("README (3)", Attachments.numbered("README", 3))
        assertTrue(Attachments.numbered("x.tar.gz", 2).endsWith(".gz"))
    }

    @Test fun shareQuotaPerTask() {
        val q = ShareQuota(maxFiles = 2, maxBytes = 100)
        q.reserve(10); q.reserve(20)
        val third = runCatching { q.reserve(1) }.exceptionOrNull() as com.orbit.assistant.core.workspace.SandboxError
        assertEquals("share_limit", third.code)
        // \u5931\u8d25\u7684\u5bfc\u51fa\u4e0d\u5360\u989d\u5ea6
        q.release(20)
        q.reserve(60)
        // \u6309\u5b9e\u9645\u590d\u5236\u7684\u5b57\u8282\u7ed3\u7b97:\u6bd4\u9884\u7559\u7684\u5c11,\u7701\u4e0b\u7684\u8fd8\u80fd\u7528
        q.settle(60, 10)
        val bytes = ShareQuota(maxBytes = 100)
        bytes.reserve(90); bytes.settle(90, 50)
        bytes.reserve(50)
        assertEquals("share_limit", (runCatching { bytes.reserve(1) }.exceptionOrNull() as com.orbit.assistant.core.workspace.SandboxError).code)
    }
}
