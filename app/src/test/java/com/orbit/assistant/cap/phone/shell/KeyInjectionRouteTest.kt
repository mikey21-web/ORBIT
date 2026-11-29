package com.orbit.assistant.cap.phone.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * \u6309\u952e\u6ce8\u5165\u7684\u8def\u7531\uff1a\u89e3\u6790\u5230\u865a\u62df\u5c4f\u9876\u90e8\u4efb\u52a1\u7684 uid \u65f6\u8d70\u5b9a\u5411\u6ce8\u5165(\u76f4\u63a5\u6295\u7ed9\u90a3\u4e2a\u7a97\u53e3\uff0c\u4e0d\u53d7\u5168\u5c40\u8f93\u5165\u7126\u70b9\u5f71\u54cd\uff0c
 * \u5426\u5219\u8fd4\u56de\u952e\u4f1a\u88ab\u6295\u5230\u4e3b\u5c4f\u7126\u70b9\u3001\u865a\u62df\u5c4f\u4e0a\u7684 App \u6536\u4e0d\u5230)\uff1b\u89e3\u6790\u4e0d\u5230\u65f6\u9000\u56de\u975e\u5b9a\u5411\u6ce8\u5165\u3002
 *
 * \u4fee\u7684\u662f\u300cback \u5728\u865a\u62df\u5c4f\u4e0a\u4e0d\u751f\u6548\u300d\uff1ainjectKey \u4e4b\u524d\u4ece\u4e0d\u89e3\u6790\u76ee\u6807 uid\uff0c\u4e00\u76f4\u8d70\u975e\u5b9a\u5411\u6ce8\u5165\u3002
 */
class KeyInjectionRouteTest {
    @Test fun resolvesUidOnAndroid13Plus() {
        assertEquals(10086, ShellService.resolveTargetUid(sdkInt = 33, packageName = "com.foo", userId = 0) { _, _ -> 10086 })
    }

    @Test fun belowAndroid13HasNoTargetedRoute() {
        assertNull(ShellService.resolveTargetUid(sdkInt = 32, packageName = "com.foo", userId = 0) { _, _ -> 10086 })
    }

    @Test fun nullPackageHasNoTargetedRoute() {
        assertNull(ShellService.resolveTargetUid(sdkInt = 33, packageName = null, userId = 0) { _, _ -> 10086 })
    }

    @Test fun missingPackageHasNoTargetedRoute() {
        assertNull(ShellService.resolveTargetUid(sdkInt = 33, packageName = "com.foo", userId = 0) { _, _ -> -1 })
    }
}
