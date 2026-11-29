package com.orbit.assistant.cap.phone.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AppSwitchTest {
    private val pickers = setOf("com.android.permissioncontroller", "com.android.intentresolver", "com.android.documentsui")
    // \u53ea\u6709\u7cfb\u7edf\u8bbe\u7f6e\u63d0\u4f9b\u7684\u9875\u9762\u5728\u76ee\u6807\u4efb\u52a1\u91cc\u7b97\u4efb\u52a1\u7684\u4e00\u90e8\u5206;\u9884\u88c5\u7684\u6d4f\u89c8\u5668\u3001\u5e94\u7528\u5546\u5e97\u4e0d\u7b97
    private val settings = setOf("com.android.settings")
    private fun check(current: String?, sameTask: Boolean, target: String? = "com.clock"): AppSwitch.Switch? {
        var asked = false
        val r = AppSwitch.switchedTo(target, current, sameTask = { asked = true; sameTask }, partOfTask = pickers, settingsPage = { it in settings })
        if (current == null || current == target || current in pickers) assertFalse("sameTask queried needlessly", asked)
        return r
    }

    @Test fun systemPageOpenedByTheTargetInItsOwnTaskIsPartOfTheTask() {
        // \u65f6\u949f\u300c\u6dfb\u52a0\u57ce\u5e02\u300d\u6253\u5f00\u7684\u662f\u7cfb\u7edf\u8bbe\u7f6e\u63d0\u4f9b\u7684\u9009\u62e9\u9875,\u4f46\u5728\u65f6\u949f\u81ea\u5df1\u7684\u4efb\u52a1\u91cc
        assertNull(check("com.android.settings", sameTask = true))
    }

    @Test fun thirdPartyAppInTheTargetsTaskIsStillReportedButAsOpenedByTarget() {
        assertEquals(AppSwitch.Switch("com.share", byTarget = true), check("com.share", sameTask = true))
    }

    @Test fun preinstalledAppInTheTargetsTaskIsStillReported() {
        assertEquals(AppSwitch.Switch("com.vendor.browser", byTarget = true), check("com.vendor.browser", sameTask = true))
    }

    @Test fun systemPickersAndPermissionDialogsArePartOfTheTask() {
        for (p in pickers) assertNull(p, check(p, sameTask = false))
    }

    @Test fun anotherAppInAnotherTaskIsASwitch() {
        assertEquals(AppSwitch.Switch("com.ads", byTarget = false), check("com.ads", sameTask = false))
        // \u7cfb\u7edf App \u4f46\u4e0d\u5728\u76ee\u6807\u7684\u4efb\u52a1\u91cc:\u7167\u6837\u7b97\u88ab\u5207\u8d70
        assertEquals(AppSwitch.Switch("com.android.settings", byTarget = false), check("com.android.settings", sameTask = false))
    }

    @Test fun nothingToCompare() {
        assertNull(check("com.ads", sameTask = false, target = null))
        assertNull(check(null, sameTask = false))
        assertNull(check("com.clock", sameTask = false))
    }

    @Test fun theOtherCopyOfTheTargetAppInFrontIsASwitch() {
        // \u540c\u4e00\u4e2a App \u88c5\u4e86\u4e24\u4efd:\u6700\u4e0a\u9762\u6362\u6210\u4e86\u4e0d\u662f\u76ee\u6807\u7684\u90a3\u4e00\u4efd
        assertEquals(AppSwitch.Switch("com.clock", byTarget = false),
            AppSwitch.switchedTo("com.clock", "com.clock", { true }, pickers, { false }, otherCopy = { true }))
        // \u8fd8\u662f\u76ee\u6807\u90a3\u4e00\u4efd,\u6216\u53ea\u88c5\u4e86\u4e00\u4efd(\u4e0d\u95ee\u53e6\u4e00\u4efd):\u7167\u65e7\u4e0d\u7b97
        assertNull(AppSwitch.switchedTo("com.clock", "com.clock", { true }, pickers, { false }, otherCopy = { false }))
        assertNull(AppSwitch.switchedTo("com.clock", "com.clock", { true }, pickers, { false }))
    }
}
