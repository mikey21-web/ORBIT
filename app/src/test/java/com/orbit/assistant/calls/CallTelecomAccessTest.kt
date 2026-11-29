package com.orbit.assistant.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CallTelecomAccessTest {
    @Test fun recognizesExactShellPermissionDenialWithoutLeakingRawOutput() {
        val privateSuffix = "private-device-data"
        val output = """
            Exception occurred while executing 'set':
            java.lang.SecurityException: uid 2000 does not have android.permission.MANAGE_APP_OPS_MODES. $privateSuffix
        """.trimIndent()
        for (exitCode in listOf(255, 0)) {
            val result = CallTelecomCommandOutcome.classify(exitCode, output)
            assertEquals(CallTelecomCommandOutcome.SHELL_APP_OPS_DENIED, result)
            assertEquals(
                "\u7cfb\u7edf\u9650\u5236 ADB \u4fee\u6539\u901a\u8bdd\u7ba1\u7406\u6743\u9650\uff08\u7f3a\u5c11 MANAGE_APP_OPS_MODES\uff09\uff0c\u65e0\u6cd5\u542f\u7528\u7535\u8bdd\u4f34\u4fa3",
                result.appOpsFailureMessage,
            )
            assertFalse(result.appOpsFailureMessage.contains(privateSuffix))
        }
    }

    @Test fun successfulCommandWithDefaultReadbackReportsSystemRejection() {
        val result = CallTelecomCommandOutcome.classify(0, "")
        val readBack = CallPolicy.previousAppOpMode("No operations.\nDefault mode: default")
        assertEquals("\u5df2\u5c1d\u8bd5\u6388\u6743\uff0c\u4f46\u7cfb\u7edf\u8bfb\u56de\u7684\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u4ecd\u4e3a default\uff0c\u65e0\u6cd5\u542f\u7528\u7535\u8bdd\u4f34\u4fa3",
            result.verificationFailure(readBack, false))
    }

    @Test fun defaultAppOpAcceptsAnEffectivePackageGrant() {
        assertEquals(null, CallTelecomCommandOutcome.OK.verificationFailure("default", true))
    }

    @Test fun failedReadbackIsNotReportedAsPermissionDenied() {
        assertEquals("\u6388\u6743\u547d\u4ee4\u5df2\u6267\u884c\uff0c\u4f46\u65e0\u6cd5\u8bfb\u56de\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u72b6\u6001\uff0c\u8bf7\u91cd\u8bd5",
            CallTelecomCommandOutcome.OK.verificationFailure(null, false))
    }

    @Test fun allowedAppOpStillRequiresTelecomPermission() {
        assertEquals("\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u5df2\u8bfb\u56de allow\uff0c\u4f46\u7cfb\u7edf\u901a\u8bdd\u670d\u52a1\u4ecd\u672a\u6388\u6743\uff0c\u65e0\u6cd5\u542f\u7528\u7535\u8bdd\u4f34\u4fa3",
            CallTelecomCommandOutcome.OK.verificationFailure("allow", false))
        assertEquals(null, CallTelecomCommandOutcome.OK.verificationFailure("allow", true))
    }

    @Test fun commandFailuresTakePriorityAndUnknownReadbackNeverLeaks() {
        for (outcome in listOf(CallTelecomCommandOutcome.FAILED, CallTelecomCommandOutcome.SHELL_APP_OPS_DENIED)) {
            assertEquals(outcome.appOpsFailureMessage, outcome.verificationFailure("allow", true))
        }
        assertEquals("\u6388\u6743\u547d\u4ee4\u5df2\u6267\u884c\uff0c\u4f46\u65e0\u6cd5\u8bfb\u56de\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u72b6\u6001\uff0c\u8bf7\u91cd\u8bd5",
            CallTelecomCommandOutcome.OK.verificationFailure("private-device-data", false))
        for (mode in listOf("ignore", "deny", "errored", "foreground")) {
            assertEquals("\u5df2\u5c1d\u8bd5\u6388\u6743\uff0c\u4f46\u7cfb\u7edf\u8bfb\u56de\u7684\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u4ecd\u4e3a $mode\uff0c\u65e0\u6cd5\u542f\u7528\u7535\u8bdd\u4f34\u4fa3",
                CallTelecomCommandOutcome.OK.verificationFailure(mode, true))
        }
    }

    @Test fun unknownFailuresDoNotSuggestShellAppOpsPermissionDenial() {
        listOf(
            "java.lang.SecurityException: uid 2000 does not have android.permission.GRANT_RUNTIME_PERMISSIONS.",
            "java.lang.SecurityException: uid 10123 does not have android.permission.MANAGE_APP_OPS_MODES.",
            "log: read MANAGE_APP_OPS_MODES",
            "Unknown command: set",
        ).forEach {
            val result = CallTelecomCommandOutcome.classify(255, it)
            assertEquals(CallTelecomCommandOutcome.FAILED, result)
            assertEquals("\u7cfb\u7edf\u672a\u6388\u4e88\u7ba1\u7406\u901a\u8bdd\u6743\u9650", result.appOpsFailureMessage)
        }
        assertEquals(CallTelecomCommandOutcome.OK, CallTelecomCommandOutcome.classify(0, ""))
    }

    @Test fun setupFromAnEarlierBootIsRedoneOnlyOnce() {
        assertEquals(true, preparedOnEarlierBoot("144", "145", preparedThisBoot = false))
        assertFalse(preparedOnEarlierBoot("145", "145", preparedThisBoot = false))
        assertFalse(preparedOnEarlierBoot("144", "145", preparedThisBoot = true))
        // Turned off (record removed) or never set up: nothing to redo.
        assertFalse(preparedOnEarlierBoot(null, "145", preparedThisBoot = false))
    }
}
