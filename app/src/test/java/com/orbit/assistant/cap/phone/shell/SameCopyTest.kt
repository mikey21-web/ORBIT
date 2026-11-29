package com.orbit.assistant.cap.phone.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4e3b\u5c4f\u5360\u7528\u3001Orbit \u522b\u7684\u5c4f\u5360\u7528\u3001\u51b7\u542f\u52a8\u770b\u7684\u4efb\u52a1:\u88c5\u4e86\u4e24\u4efd\u7684 App \u6309\u300c\u5305\u540d + \u7528\u6237\u300d\u5206\u5f00\u7b97,\u53ea\u88c5\u4e00\u4efd\u7684\u7167\u65e7\u3002 */
class SameCopyTest {
    private val chat = "com.example.chat"

    @Test fun theUserOnTheMainCopyDoesNotBlockTheCloneAndViceVersa() {
        // \u4e3b\u5c4f\u4e0a\u662f\u7528\u6237 0 \u7684\u90a3\u4efd
        assertTrue(ShellService.sameCopy(listOf(chat), 0, chat, 0))
        assertFalse(ShellService.sameCopy(listOf(chat), 0, chat, 128))
        // \u4e3b\u5c4f\u4e0a\u662f\u5206\u8eab\u90a3\u4efd
        assertTrue(ShellService.sameCopy(listOf(chat), 128, chat, 128))
        assertFalse(ShellService.sameCopy(listOf(chat), 128, chat, 0))
    }

    @Test fun unknownTaskUserCountsAsTheSameCopy() {
        // \u8bfb\u4e0d\u5230\u4efb\u52a1\u5c5e\u4e8e\u54ea\u4efd\u7528\u6237:\u5b81\u53ef\u5f53\u6210\u5360\u7528
        assertTrue(ShellService.sameCopy(listOf(chat), null, chat, 128))
        assertTrue(ShellService.sameCopy(listOf(chat), null, chat, 0))
    }

    @Test fun singleCopyAndPackageOnlyChecksAreUnchanged() {
        // \u53ea\u88c5\u4e86\u4e00\u4efd:\u4efb\u52a1\u90fd\u5728\u7528\u6237 0,\u548c\u539f\u6765\u4e00\u6837\u6309\u5305\u540d\u7b97
        assertTrue(ShellService.sameCopy(listOf("x.launcher", chat), 0, chat, 0))
        assertFalse(ShellService.sameCopy(listOf("x.other"), 0, chat, 0))
        // \u4e0d\u5206\u54ea\u4e00\u4efd(\u5206\u4eab):\u4efb\u4f55\u4e00\u4efd\u90fd\u7b97
        assertTrue(ShellService.sameCopy(listOf(chat), 128, chat, null))
        assertTrue(ShellService.sameCopy(listOf(chat), 0, chat, null))
    }
}
