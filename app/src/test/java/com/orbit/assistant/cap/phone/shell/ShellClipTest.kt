package com.orbit.assistant.cap.phone.shell

import com.orbit.assistant.cap.phone.shell.ShellClip.Now
import com.orbit.assistant.cap.phone.shell.ShellClip.Read
import com.orbit.assistant.cap.phone.shell.ShellClip.Restore
import org.junit.Assert.assertEquals
import org.junit.Test

/** \u7c98\u8d34\u8f93\u5165\u6362\u526a\u8d34\u677f\u3001\u518d\u8fd8\u539f:\u8bfb\u4e0d\u5230\u7edd\u4e0d\u5f53\u6210\u7a7a\u7684,\u526a\u8d34\u677f\u4e0d\u662f Orbit \u7684\u5c31\u4e0d\u52a8\u3002 */
class ShellClipTest {
    @Test fun readDistinguishesEmptyFromUnreadable() {
        assertEquals(Read.Has, ShellClip.read(clipPresent = true, hasPrimaryClip = true, descriptionPresent = true))
        assertEquals(Read.Empty, ShellClip.read(clipPresent = false, hasPrimaryClip = false, descriptionPresent = false))
        // \u53d6\u5230\u7684\u662f\u7a7a,\u4f46\u7cfb\u7edf\u8bf4\u6709\u5185\u5bb9:\u8bfb\u4e0d\u5230,\u4e0d\u662f\u7a7a\u7684
        assertEquals(Read.Unreadable, ShellClip.read(clipPresent = false, hasPrimaryClip = true, descriptionPresent = false))
        assertEquals(Read.Unreadable, ShellClip.read(clipPresent = false, hasPrimaryClip = false, descriptionPresent = true))
    }

    @Test fun restoreOnlyTouchesOursOrEmpty() {
        assertEquals(Restore.PutBack, ShellClip.restore(priorEmpty = false, now = Now.Ours))
        assertEquals(Restore.Clear, ShellClip.restore(priorEmpty = true, now = Now.Ours))
        // \u7528\u6237\u4e2d\u9014\u590d\u5236\u4e86\u522b\u7684\u3001\u6216\u6b64\u523b\u8bfb\u4e0d\u5230:\u4e0d\u52a8
        for (prior in listOf(true, false)) {
            assertEquals(Restore.Leave, ShellClip.restore(prior, Now.Other))
            assertEquals(Restore.Leave, ShellClip.restore(prior, Now.Unreadable))
        }
    }

    @Test fun clearedByOthersGetsUsersClipBack() {
        // Orbit \u7684\u5185\u5bb9\u88ab\u522b\u4eba\u6e05\u6389\u4e86(\u6bd4\u5982\u7cfb\u7edf\u5b9a\u65f6\u6e05\u7a7a):\u539f\u6765\u6709\u5185\u5bb9\u5c31\u653e\u56de\u53bb,\u539f\u6765\u662f\u7a7a\u7684\u5c31\u4e0d\u7528\u7ba1
        assertEquals(Restore.PutBack, ShellClip.restore(priorEmpty = false, now = Now.Empty))
        assertEquals(Restore.Leave, ShellClip.restore(priorEmpty = true, now = Now.Empty))
    }
}
