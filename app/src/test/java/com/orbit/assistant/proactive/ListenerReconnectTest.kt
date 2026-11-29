package com.orbit.assistant.proactive

import com.orbit.assistant.proactive.ListenerReconnect.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class ListenerReconnectTest {
    private fun next(
        watching: Boolean = true, locked: Boolean = false, connected: Boolean = false, authorized: Boolean = true, sdk: Int = 36,
    ) = ListenerReconnect.next(watching, locked, connected, authorized, sdk)

    // \u5df2\u6388\u6743\u3001\u8be5\u8fde\u7740\u3001\u8bf7\u8fc7\u91cd\u7ed1\u8fd8\u662f\u6ca1\u8fde\u4e0a:\u8ba9\u7cfb\u7edf\u91cd\u65b0\u767b\u8bb0\u4e00\u6b21
    @Test fun authorizedButStillNotConnectedReregisters() = assertEquals(Step.Reregister, next())

    @Test fun connectedIsLeftAlone() = assertEquals(Step.None, next(connected = true))

    // \u7b49\u7684\u8fd9\u4e00\u4f1a\u513f\u91cc\u9501\u5c4f\u4e86:\u9501\u7740\u672c\u6765\u5c31\u4e0d\u8be5\u8fde\u7740
    @Test fun lockedIsLeftAlone() = assertEquals(Step.None, next(locked = true))

    // \u529f\u80fd\u5173\u4e86\u3001\u6216\u5b8c\u5168\u9000\u51fa\u4e86
    @Test fun notWatchingIsLeftAlone() = assertEquals(Step.None, next(watching = false))

    // \u901a\u77e5\u4f7f\u7528\u6743\u6ca1\u4e86:\u8be5\u7531\u7528\u6237\u53bb\u6388\u6743,\u4e0d\u662f\u91cd\u65b0\u767b\u8bb0\u80fd\u89e3\u51b3\u7684
    @Test fun unauthorizedIsLeftAlone() = assertEquals(Step.None, next(authorized = false))

    @Test fun onlyWhereTheSystemCanUnbindByName() {
        assertEquals(Step.None, next(sdk = 33))
        assertEquals(Step.Reregister, next(sdk = 34))
    }

    @Test fun theVersionMatchesThePlatformConstant() =
        assertEquals(android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE, ListenerReconnect.SDK_BY_NAME)
}
