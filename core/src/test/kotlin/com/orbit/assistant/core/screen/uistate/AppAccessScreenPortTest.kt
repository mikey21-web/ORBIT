package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.device.access.AppAccessDenied
import com.orbit.assistant.core.device.access.AppAccessPolicy
import com.orbit.assistant.core.device.access.AppAccessState
import com.orbit.assistant.core.tool.FakeScreen
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AppAccessScreenPortTest {
    @Test fun emptyBlocklistAllowsUnknownPackageWithoutProbe() = runTest {
        assertNull(AppAccessState().denial(null))
        val screen = AppAccessScreenPort(FakeScreen(), AppAccessPolicy.ALLOW,
            packages = { error("empty blocklist must not query windows") })
        screen.snapshot()
    }

    @Test fun unknownPackageIsReadOnceMore() = runTest {
        var probes = 0
        val screen = AppAccessScreenPort(FakeScreen(), blocked(), packages = {
            if (++probes == 1) listOf(null) else listOf("allowed")
        })
        screen.checkAppAccess()
        assertEquals(2, probes)
    }

    @Test fun stillUnknownPackageIsRefusedAfterOneRetry() = runTest {
        var probes = 0
        val screen = AppAccessScreenPort(FakeScreen(), blocked(), packages = { probes++; listOf(null) })
        denied("app_access_unverified") { screen.checkAppAccess() }
        assertEquals(2, probes)
    }

    @Test fun retryCanIdentifyBlockedPackage() = runTest {
        var probes = 0
        val screen = AppAccessScreenPort(FakeScreen(), blocked(), packages = {
            if (++probes == 1) listOf(null) else listOf("bank")
        })
        denied("app_blocked") { screen.checkAppAccess() }
        assertEquals(2, probes)
    }

    @Test fun unavailableSettingsDenyEvenWhenListIsEmpty() = runTest {
        val screen = AppAccessScreenPort(FakeScreen(), AppAccessPolicy { AppAccessState(available = false) },
            packages = { error("must reject before probing") })
        denied("app_access_unavailable") { screen.checkAppAccess() }
    }

    @Test fun uncreatedDisplayDoesNotNeedAnApp() = runTest {
        val screen = AppAccessScreenPort(FakeScreen(), blocked(), packages = { emptyList() })
        screen.checkAppAccess()
    }

    @Test fun sensitiveOwnUiIsProtectedEvenWithEmptyList() = runTest {
        val screen = AppAccessScreenPort(FakeScreen(), AppAccessPolicy.ALLOW, packages = { listOf("orbit") },
            protectedUi = { true }, ownPackage = "orbit")
        denied("app_access_protected") { screen.snapshot() }
    }

    @Test fun blocklistIsRereadAfterWaiting() = runTest {
        var state = AppAccessState(blocked = setOf("bank"))
        var probes = 0
        val screen = AppAccessScreenPort(FakeScreen(), AppAccessPolicy { state }, packages = {
            probes++
            if (probes == 2) state = AppAccessState()
            listOf(null)
        })
        screen.checkAppAccess()
        assertEquals(2, probes)
    }

    @Test fun runtimeBlockStopsNextReadAndAllowRestoresIt() = runTest {
        var state = AppAccessState()
        var reads = 0
        val inner = object : ScreenPort by FakeScreen() {
            override suspend fun screenshotPng(): ByteArray { reads++; return byteArrayOf(1) }
        }
        val screen = AppAccessScreenPort(inner, AppAccessPolicy { state }, packages = { listOf("bank") })
        assertArrayEquals(byteArrayOf(1), screen.screenshotPng())
        state = AppAccessState(blocked = setOf("bank"), revision = 1)
        denied("app_blocked") { screen.screenshotPng() }
        assertEquals(1, reads)
        state = AppAccessState(revision = 2)
        assertArrayEquals(byteArrayOf(1), screen.screenshotPng())
    }

    @Test fun readThatCrossesIntoBlockedAppDoesNotReturnContent() = runTest {
        var pkg = "allowed"
        val inner = object : ScreenPort by FakeScreen() {
            override suspend fun screenshotPng(): ByteArray { pkg = "bank"; return byteArrayOf(1) }
        }
        val screen = AppAccessScreenPort(inner, blocked(), packages = { listOf(pkg) })
        denied("app_blocked") { screen.screenshotPng() }
    }

    @Test fun canLeaveBlockedAppButCannotLaunchBlockedTarget() = runTest {
        val screen = AppAccessScreenPort(FakeScreen(), blocked(), packages = { listOf("bank") })
        screen.openApp("allowed")
        denied("app_blocked") { screen.openApp("bank") }
        denied("app_blocked") { screen.openAppCopy("bank", 10) }
        denied("app_blocked") { screen.shareText("bank", "text") }
        denied("app_blocked") { screen.awaitAppFree("bank", null, 1_000) }
    }

    // ---------- \u6bcf\u4e2a\u7aef\u53e3\u6210\u5458\u90fd\u8fc7\u8fd9\u9053\u8fb9\u754c ----------

    /** \u7aef\u53e3\u7684\u6bcf\u4e2a\u6210\u5458\u90fd\u5728\u8fb9\u754c\u91cc\u663e\u5f0f\u8f6c\u4ea4\u7ed9\u91cc\u9762\u7684\u7aef\u53e3:\u6f0f\u5199\u7684\u4f1a\u843d\u5230\u63a5\u53e3\u7684\u9ed8\u8ba4\u5b9e\u73b0\u4e0a,\u5230\u4e0d\u4e86\u91cc\u9762\u3002 */
    @Test fun everyPortMemberIsForwardedExplicitly() {
        val reached = mutableSetOf<String>()
        val screen = AppAccessScreenPort(recordingPort(reached), AppAccessPolicy.ALLOW, packages = { listOf("bank") })
        for (m in portMembers()) {
            reached.clear()
            invoke(screen, m)
            assertTrue("${m.name} is not forwarded explicitly by AppAccessScreenPort", m.name in reached)
        }
    }

    /** \u7981\u7528\u7684 App \u5728\u524d\u53f0\u65f6,\u9664\u4e86\u660e\u8bf4\u4e0d\u78b0 App \u754c\u9762\u7684\u90a3\u51e0\u4e2a,\u7aef\u53e3\u7684\u6bcf\u4e2a\u6210\u5458\u90fd\u88ab\u62d2\u7edd;\u65b0\u52a0\u7684\u6210\u5458\u9ed8\u8ba4\u7b97\u5728\u8981\u68c0\u67e5\u7684\u91cc\u9762\u3002 */
    @Test fun everyPortMemberExceptPassThroughIsChecked() {
        val screen = AppAccessScreenPort(recordingPort(mutableSetOf()), blocked(), packages = { listOf("bank") })
        for (m in portMembers()) {
            val error = runCatching { invoke(screen, m) }.exceptionOrNull()
            if (m.name in PASS_THROUGH) assertNull("${m.name} should pass through", error)
            else assertTrue("${m.name} is not checked by AppAccessScreenPort (got $error)", error is AppAccessDenied)
        }
    }

    private fun portMembers(): List<Method> = ScreenPort::class.java.methods.filter { it.name !in OWN }

    /** \u4ec0\u4e48\u90fd\u53ea\u8bb0\u4e0b\u540d\u5b57\u7684\u7aef\u53e3;\u8bfb\u5c4f\u7ed9\u4e00\u5c4f\u524d\u53f0\u662f bank \u7684\u3002 */
    private fun recordingPort(reached: MutableSet<String>): ScreenPort =
        Proxy.newProxyInstance(ScreenPort::class.java.classLoader, arrayOf(ScreenPort::class.java)) { _, m, _ ->
            reached += m.name
            when {
                m.name == "snapshot" || m.name == "peek" -> ScreenSnapshot("s", "bank", emptyList(), 1, 1)
                m.returnType == Boolean::class.javaPrimitiveType -> false
                else -> null
            }
        } as ScreenPort

    /** \u6309\u53c2\u6570\u7c7b\u578b\u7ed9\u6837\u4f8b\u503c\u8c03\u4e00\u6b21(\u6302\u8d77\u51fd\u6570\u6700\u540e\u4e00\u4e2a\u53c2\u6570\u662f\u7eed\u4f53,\u8fd9\u91cc\u7684\u8c03\u7528\u90fd\u4e0d\u4f1a\u771f\u6302\u8d77);\u629b\u51fa\u7684\u5f02\u5e38\u539f\u6837\u629b\u51fa\u3002 */
    private fun invoke(screen: ScreenPort, m: Method) {
        val args = m.parameterTypes.map { t ->
            when (t) {
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Double::class.javaPrimitiveType -> 0.0
                Boolean::class.javaPrimitiveType -> false
                String::class.java -> ""
                Int::class.javaObjectType -> null
                List::class.java -> emptyList<Any>()
                SystemAction::class.java -> SystemAction.ShowAlarms
                Continuation::class.java -> Continuation<Any?>(EmptyCoroutineContext) {}
                else -> error("no sample for ${t.name} in ${m.name}: add one")
            }
        }
        try {
            m.invoke(screen, *args.toTypedArray())
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    // ---------- \u5c11\u95ee\u7a97\u53e3 ----------

    @Test fun snapshotIsCheckedAgainstItsOwnWindowsWithoutProbing() = runTest {
        val inner = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = withWindows("allowed")
        }
        val screen = AppAccessScreenPort(inner, blocked(), packages = { error("snapshot carries its windows") })
        assertEquals("allowed", screen.snapshot().packageName)
        val bank = AppAccessScreenPort(object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = withWindows("bank")
        }, blocked(), packages = { error("snapshot carries its windows") })
        denied("app_blocked") { bank.snapshot() }
    }

    @Test fun snapshotWithUnreadableWindowStillRetriesOnce() = runTest {
        var probes = 0
        val inner = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = withWindows(null)
        }
        val screen = AppAccessScreenPort(inner, blocked(), packages = { probes++; listOf("bank") })
        denied("app_blocked") { screen.snapshot() }
        assertEquals(1, probes)
    }

    @Test fun readsRightAfterASnapshotReuseItsCheckWhileWindowsStay() = runTest {
        var token = 0L
        var now = 0L
        var probes = 0
        val inner = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot() = withWindows("allowed")
        }
        val screen = AppAccessScreenPort(inner, blocked(), packages = { probes++; listOf("allowed") },
            windowToken = { token }, clock = { now })
        screen.snapshot()
        screen.screenshotPng()
        screen.frameGrid()
        repeat(10) { screen.checkAppAccess() }
        assertEquals(0, probes)
        // \u7a97\u53e3\u53d8\u4e86:\u518d\u95ee\u4e00\u6b21,\u4e4b\u540e\u53c8\u6cbf\u7528
        token++
        screen.screenshotPng()
        screen.screenshotPng()
        assertEquals(1, probes)
        // \u8fc7\u4e86\u6cbf\u7528\u7684\u65f6\u9650:\u518d\u95ee
        now += AppAccessScreenPort.CHECK_TTL_MS + 1
        screen.checkAppAccess()
        assertEquals(2, probes)
    }

    @Test fun reusedCheckIsDroppedWhenTheListChanges() = runTest {
        var state = AppAccessState(blocked = setOf("other"), revision = 1)
        val screen = AppAccessScreenPort(FakeScreen(), AppAccessPolicy { state }, packages = { listOf("bank") },
            windowToken = { 0L }, clock = { 0L })
        screen.checkAppAccess()
        state = AppAccessState(blocked = setOf("bank"), revision = 2)
        denied("app_blocked") { screen.checkAppAccess() }
    }

    @Test fun emptyListDoesNoExtraWorkOnAnyRead() = runTest {
        val screen = AppAccessScreenPort(FakeScreen(), AppAccessPolicy.ALLOW,
            packages = { error("empty list must not query windows") }, windowToken = { error("empty list must not read the window count") })
        screen.snapshot()
        screen.peek()
        screen.screenshotPng()
        screen.tapXY(1, 1)
        screen.checkAppAccess()
    }

    private fun withWindows(vararg packages: String?) = ScreenSnapshot("s", packages.firstOrNull(), emptyList(), 1, 1,
        windows = packages.mapIndexed { i, p -> UiWindowTree(i, "application", i, null, p, i == 0, i == 0, emptyList()) })

    private fun blocked() = AppAccessPolicy { AppAccessState(blocked = setOf("bank")) }

    private suspend fun denied(code: String, body: suspend () -> Unit) {
        try {
            body()
            fail("expected $code")
        } catch (e: AppAccessDenied) {
            assertEquals(code, e.code)
        }
    }

    private companion object {
        /** \u8fb9\u754c\u81ea\u5df1\u7684\u6210\u5458\u3002 */
        val OWN = setOf("getAppAccess", "checkAppAccess")

        /** \u4e0d\u78b0\u4efb\u4f55 App \u754c\u9762\u3001\u539f\u6837\u8f6c\u4ea4\u7684\u6210\u5458;\u6309\u76ee\u6807\u6311 App \u7684\u7cfb\u7edf\u52a8\u4f5c\u7531\u7aef\u53e3\u81ea\u5df1\u770b\u540d\u5355\u3002\u52a0\u8fdb\u6765\u8981\u8bf4\u5f97\u51fa\u4e3a\u4ec0\u4e48\u3002 */
        val PASS_THROUGH = setOf("systemAction", "systemCommand", "bulkCalendarInsert", "listApps", "otherProfiles", "appCopies", "getAfterTask", "getCanShareAudio", "getCanShareImage", "getCanShareVideo")
    }
}
