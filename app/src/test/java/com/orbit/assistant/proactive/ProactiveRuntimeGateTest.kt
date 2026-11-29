package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.LearnLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class ProactiveRuntimeGateTest {
    // \u8bfb\u901a\u77e5\u7684\u5de5\u5177:\u4e3b\u52a8\u80fd\u529b\u3001\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u90fd\u5f00\u7740,\u6fc0\u8fdb\u7a0b\u5ea6\u4e0d\u662f\u6700\u4fdd\u5b88\u7684\u4e00\u6863,\u624d\u7ed9\u4efb\u52a1
    @Test fun tasksReadNoticesOnlyWhenEverySwitchIsOnAndTheLevelAllowsIt() {
        for (proactive in listOf(true, false)) for (digest in listOf(true, false)) for (level in LearnLevel.entries) {
            val expected = proactive && digest && level != LearnLevel.Conservative
            assertEquals("$proactive $digest $level", expected, ProactiveRuntime.tasksMayReadNotices(proactive, digest, level))
        }
    }
}
