package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.SystemAction
import com.orbit.assistant.core.screen.uistate.SystemActionResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** \u6ca1\u6709\u5185\u7f6e\u52a9\u624b/\u65e0\u969c\u788d\u65f6:\u4e0d\u7528\u624b\u673a\u7684\u6b65\u9aa4\u7167\u5e38,\u7528\u5230\u624b\u673a\u624d\u62a5 phone_unavailable(\u5e26\u600e\u4e48\u5f04\u597d),\u4e4b\u540e\u8fd8\u80fd\u518d\u8bd5\u3002 */
class LazyPhoneScreenTest {
    private var attempts = 0
    private var available = false
    private val opened = mutableListOf<String>()

    private val real: ScreenPort = Proxy.newProxyInstance(ScreenPort::class.java.classLoader, arrayOf(ScreenPort::class.java)) { _, m, args ->
        if (m.name == "openApp") { opened += args[0] as String; ActionResult.Ok() } else throw UnsupportedOperationException(m.name)
    } as ScreenPort

    private val screen = LazyPhoneScreen(1080, 2400, listApps = { listOf("a.b" to "A") }) {
        attempts++
        if (!available) throw PhoneUnavailable("\u624b\u673a\u64cd\u4f5c\u52a9\u624b\u6ca1\u5728\u8fd0\u884c")
        real
    }

    @Test fun blockedAppDoesNotConnectHelper() = runTest {
        val lazy = LazyPhoneScreen(1080, 2400, listApps = { emptyList() }) { attempts++; real }
        val guarded = com.orbit.assistant.core.screen.uistate.AppAccessScreenPort(lazy,
            com.orbit.assistant.core.device.access.AppAccessPolicy {
                com.orbit.assistant.core.device.access.AppAccessState(blocked = setOf("bank"))
            }, packages = { emptyList() })
        try {
            guarded.openApp("bank")
            org.junit.Assert.fail("blocked app must be refused")
        } catch (e: com.orbit.assistant.core.device.access.AppAccessDenied) {
            assertEquals("app_blocked", e.code)
        }
        assertEquals(0, attempts)
    }

    @Test fun readsAndAppListWorkWithoutConnecting() = runTest {
        assertFalse(screen.snapshot().hasWindow)
        assertEquals(listOf("a.b" to "A"), screen.listApps())
        assertEquals(ActionResult.Failed("no_app_open"), screen.tapXY(1, 1))
        assertEquals(0, attempts)
        assertFalse(screen.acquired)
    }

    @Test fun launchingAnAppConnectsOrSaysWhy() = runTest {
        assertEquals(ActionResult.Failed(LazyPhoneScreen.PHONE_UNAVAILABLE, "\u624b\u673a\u64cd\u4f5c\u52a9\u624b\u6ca1\u5728\u8fd0\u884c"), screen.openApp("a.b"))
        assertFalse(screen.acquired)
        available = true
        assertTrue(screen.openApp("a.b") is ActionResult.Ok)
        assertTrue(screen.acquired)
        assertEquals(listOf("a.b"), opened)
        assertEquals(2, attempts)
    }

    @Test fun audioCapabilityDoesNotConnectThePhone() {
        var builds = 0
        val lazy = LazyPhoneScreen(1080, 2400, listApps = { emptyList() }, canShareAudio = true) {
            builds++
            error("checking the capability must stay lazy")
        }
        assertTrue(lazy.canShareAudio)
        assertEquals(0, builds)
    }

    @Test fun shareAudioIsForwardedAfterLazyBuild() = runTest {
        val calls = mutableListOf<String>()
        val inner = Proxy.newProxyInstance(ScreenPort::class.java.classLoader, arrayOf(ScreenPort::class.java)) { _, method, _ ->
            calls += method.name
            if (method.name == "shareAudio") ActionResult.Ok() else null
        } as ScreenPort
        var builds = 0
        val lazy = LazyPhoneScreen(1080, 2400, listApps = { emptyList() }, canShareAudio = true) {
            builds++
            inner
        }

        assertEquals(ActionResult.Ok(), lazy.shareAudio("com.example.app", "/workspace/out/a.wav", null))
        assertEquals(1, builds)
        assertEquals(listOf("shareAudio"), calls)
    }

    @Test fun bulkCalendarInsertUsesInjectedWriterWithoutBuildingThePhone() = runTest {
        var builds = 0
        var received: List<SystemAction.AddCalendarEvent>? = null
        val expected = SystemActionResult(ActionResult.Ok(), eventUris = listOf("content://calendar/events/1"))
        val lazy = LazyPhoneScreen(
            1080,
            2400,
            listApps = { emptyList() },
            calendarBulkWriter = { events ->
                received = events
                expected
            },
        ) {
            builds++
            error("calendar insertion must not build the phone")
        }

        val events = listOf(SystemAction.AddCalendarEvent("title", 1L))
        assertEquals(expected, lazy.bulkCalendarInsert(events))
        assertEquals(events, received)
        assertEquals(0, builds)
    }

    @Test fun bulkCalendarInsertFallsBackToBuiltPort() = runTest {
        val calls = mutableListOf<String>()
        val expected = SystemActionResult(ActionResult.Ok(), eventUris = listOf("content://calendar/events/2"))
        val inner = Proxy.newProxyInstance(ScreenPort::class.java.classLoader, arrayOf(ScreenPort::class.java)) { _, method, _ ->
            calls += method.name
            if (method.name == "bulkCalendarInsert") expected else null
        } as ScreenPort
        var builds = 0
        val lazy = LazyPhoneScreen(1080, 2400, listApps = { emptyList() }) {
            builds++
            inner
        }

        assertEquals(expected, lazy.bulkCalendarInsert(listOf(SystemAction.AddCalendarEvent("title", 1L))))
        assertEquals(1, builds)
        assertEquals(listOf("bulkCalendarInsert"), calls)
    }
}
