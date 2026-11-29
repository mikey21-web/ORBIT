package com.orbit.assistant.cap.root

import com.orbit.assistant.core.cap.root.RootRun
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RootCommandsTest {
    /** \u4efb\u52a1\u5df2\u7ecf\u62ff\u5230\u7aef\u53e3\u540e\u518d\u5173\u6389\u8bbe\u7f6e,\u65e7\u7aef\u53e3\u4e5f\u4e0d\u80fd\u518d\u542f\u52a8 su,\u66f4\u4e0d\u80fd\u628a\u5b83\u8bb0\u6210\u6388\u6743\u88ab\u62d2\u7edd\u3002 */
    @Test
    fun turningTheSettingOffStopsAnExistingPort() = runBlocking {
        var suCalls = 0
        var refusalCalls = 0
        val commands = RootCommands(
            su = { suCalls++; "/system/xbin/su" },
            allowed = { false },
            refused = { refusalCalls++ },
        )

        assertEquals(RootRun.Denied, commands.run("id", 1_000))
        assertEquals(0, suCalls)
        assertEquals(0, refusalCalls)
    }
}
