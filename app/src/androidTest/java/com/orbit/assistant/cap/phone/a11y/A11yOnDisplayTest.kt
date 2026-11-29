package com.orbit.assistant.cap.phone.a11y

import android.app.UiAutomation
import android.graphics.Path
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.shell.BuiltinShellConnection
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.a11y.OrbitAccessibilityService

/** \u771f\u673a\u6d4b\u8bd5:\u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c(\u5df2\u914d\u5bf9\u3001\u65e0\u7ebf\u8c03\u8bd5\u5f00\u7740),\u4e14 Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002 */
@RunWith(AndroidJUnit4::class)
class A11yOnDisplayTest {
    companion object {
        private const val SETTINGS = "com.android.settings"
        private lateinit var connection: BuiltinShellConnection

        @BeforeClass
        @JvmStatic
        fun bindShell() {
            val phone = PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext)
            connection = BuiltinShellConnection(phone.hub) { phone.shellManager.engine.need() }
            InstrumentationRegistry.getInstrumentation().runOnMainSync { connection.bind() }
            awaitShell()
            rebindAccessibility()
        }

        @AfterClass
        @JvmStatic
        fun unbindShell() {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { connection.unbind() }
        }

        /**
         * \u542f\u52a8\u6d4b\u8bd5\u65f6\u7cfb\u7edf\u4f1a\u5f3a\u505c\u672c App,\u65e0\u969c\u788d\u670d\u52a1\u968f\u4e4b\u88ab\u8bb0\u4e3a\u300c\u5df2\u5d29\u6e83\u300d\u3001\u4e0d\u518d\u81ea\u52a8\u91cd\u7ed1\u3002
         * \u5df2\u5f00\u542f\u65f6\u628a\u5b83\u4ece\u5f00\u542f\u5217\u8868\u91cc\u6458\u4e0b\u518d\u653e\u56de,\u4fc3\u4f7f\u7cfb\u7edf\u91cd\u65b0\u7ed1\u5b9a\u5230\u5f53\u524d\u8fdb\u7a0b;\u6ca1\u5f00\u542f\u5c31\u4e0d\u52a8\u3002
         */
        private fun rebindAccessibility() {
            if (ScreenAccessibility.instance.value != null) return
            val key = "enabled_accessibility_services"
            val orbit = "com.orbit.assistant/${OrbitAccessibilityService::class.java.name}"
            val enabled = shellCommand("settings get secure $key").trim().split(':')
            if (orbit !in enabled) return
            try {
                shellCommand("settings put secure $key ${enabled.filter { it != orbit }.joinToString(":").ifEmpty { "\"\"" }}")
                Thread.sleep(500)
            } finally {
                // \u65e0\u8bba\u5982\u4f55\u6062\u590d\u539f\u6765\u7684\u5b8c\u6574\u5217\u8868(\u542b\u5176\u4ed6 App \u7684\u670d\u52a1)
                shellCommand("settings put secure $key ${enabled.joinToString(":")}")
            }
        }

        private fun shellCommand(cmd: String): String {
            // \u4e0d\u538b\u5236\u5176\u4ed6\u65e0\u969c\u788d\u670d\u52a1,\u5426\u5219 Orbit \u7684\u670d\u52a1\u4f1a\u5728\u6d4b\u8bd5\u671f\u95f4\u88ab\u6682\u505c
            val ua = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            val pfd = ua.executeShellCommand(cmd)
            return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
        }

        private fun awaitShell(): IOrbitShell =
            DeviceSupport.awaitShell(connection)
    }

    private val shell: IOrbitShell get() = awaitShell()
    private var display: AgentDisplay? = null

    @After
    fun tearDown() {
        display?.release()
    }

    private fun service(): ScreenAccessibility = runBlocking {
        withTimeoutOrNull(10_000) { ScreenAccessibility.instance.filterNotNull().first() }
    } ?: error("Orbit accessibility service is not enabled")

    private fun settingsOnNewDisplay(): AgentDisplay {
        val d = AgentDisplay(shell, 720, 1600, 320, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java)).also { display = it }
        shell.startApp(d.displayId, SETTINGS)
        assertNotNull(pollUntil(5_000) { shell.topTaskId(d.displayId).takeIf { it != -1 } })
        return d
    }

    @Test
    fun seesVirtualDisplayWindow() {
        val a11y = service()
        val d = settingsOnNewDisplay()
        val found = pollUntil(5_000) {
            a11y.windowsOn(d.displayId).firstNotNullOfOrNull { w ->
                w.root?.let { root ->
                    (root.findAccessibilityNodeInfosByText("WLAN") + root.findAccessibilityNodeInfosByText("\u8bbe\u7f6e"))
                        .firstOrNull()
                }
            }
        }
        assertNotNull("no WLAN/\u8bbe\u7f6e node in windows on display ${d.displayId}", found)
        // \u4e3b\u5c4f\u7684\u7a97\u53e3\u4e0d\u4f1a\u6df7\u8fdb\u865a\u62df\u5c4f\u7684\u5217\u8868
        assertTrue(a11y.windowsOn(d.displayId).none { it.displayId != d.displayId })
    }

    @Test
    fun windowsOnUnknownDisplayIsEmpty() {
        assertEquals(emptyList<Any>(), service().windowsOn(987_654))
    }

    @Test
    fun gestureTapsVirtualDisplayOnly() = runBlocking {
        val a11y = service()
        val mainTop = shell.topTaskId(Display.DEFAULT_DISPLAY)
        val d = settingsOnNewDisplay()
        // \u7b49\u9875\u9762\u51fa\u73b0\u53ef\u70b9\u51fb\u7684\u5217\u8868\u9879
        val item = pollUntil(5_000) { clickableItem(a11y, d.displayId) }
        assertNotNull("no clickable item on display ${d.displayId}", item)
        val before = stableFrame(d)

        val eventDisplays = async(start = CoroutineStart.UNDISPATCHED) {
            // \u6536\u96c6\u4e00\u6bb5\u65f6\u95f4\u5185\u7684\u5168\u90e8\u4e8b\u4ef6,\u7528\u4e8e\u68c0\u67e5\u4e0d\u4f1a\u6df7\u5165\u4e3b\u5c4f\u4e8b\u4ef6
            val got = mutableListOf<AccessibilityEvent>()
            withTimeoutOrNull(3_000) { a11y.eventsFor(d.displayId).collect { got += it } }
            got
        }
        val path = Path().apply { moveTo(item!!.first.toFloat(), item.second.toFloat()) }
        assertTrue("gesture was cancelled", a11y.gesture(d.displayId, path, 50))

        val changed = pollUntil(3_000) { d.latestFramePng()?.takeIf { !it.contentEquals(before) } }
        assertNotNull("tap had no visible effect on the virtual display", changed)
        val events: List<AccessibilityEvent> = eventDisplays.await()
        assertTrue("no accessibility event for display ${d.displayId}", events.isNotEmpty())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            assertTrue(
                "main-screen event leaked into display ${d.displayId}",
                events.none { it.displayId == Display.DEFAULT_DISPLAY },
            )
        }
        assertEquals("main screen top task changed", mainTop, shell.topTaskId(Display.DEFAULT_DISPLAY))
    }

    /** \u7b2c\u4e00\u4e2a\u53ef\u70b9\u51fb\u7684\u6761\u76ee\u5728\u5c4f\u4e0a\u7684\u4e2d\u5fc3\u70b9\u3002 */
    private fun clickableItem(a11y: ScreenAccessibility, displayId: Int): Pair<Int, Int>? {
        val rect = android.graphics.Rect()
        for (w in a11y.windowsOn(displayId)) {
            val root = w.root ?: continue
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            while (queue.isNotEmpty()) {
                val n = queue.removeFirst()
                n.getBoundsInScreen(rect)
                // \u8df3\u8fc7\u9876\u90e8\u6807\u9898\u680f\u4e00\u5e26,\u70b9\u4e2d\u95f4\u504f\u4e0b\u7684\u5217\u8868\u9879
                if (n.isClickable && n.isVisibleToUser && rect.top > 300 && rect.height() in 40..400) {
                    return rect.centerX() to rect.centerY()
                }
                for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
            }
        }
        return null
    }

    private fun stableFrame(d: AgentDisplay): ByteArray {
        var last = pollUntil(2_000) { d.latestFramePng() }!!
        repeat(10) {
            Thread.sleep(500)
            val now = d.latestFramePng()!!
            if (now.contentEquals(last)) return now
            last = now
        }
        return last
    }

    private fun <T : Any> pollUntil(timeoutMs: Long, block: () -> T?): T? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            block()?.let { return it }
            Thread.sleep(100)
        }
        return block()
    }
}
