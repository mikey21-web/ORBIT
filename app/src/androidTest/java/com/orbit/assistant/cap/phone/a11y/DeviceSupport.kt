package com.orbit.assistant.cap.phone.a11y

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.cap.phone.display.LazyAgentDisplay
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.cap.phone.shell.ShellBinding
import com.orbit.assistant.cap.phone.PhoneServices
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import com.orbit.assistant.a11y.OrbitAccessibilityService

/** \u771f\u673a\u6d4b\u8bd5\u5171\u7528:shell \u8fde\u63a5\u3001\u65e0\u969c\u788d\u670d\u52a1\u3001\u865a\u62df\u5c4f\u4e0a\u7684 AndroidScreen\u3002\u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c(\u5df2\u914d\u5bf9\u3001\u65e0\u7ebf\u8c03\u8bd5\u5f00\u7740)\u4e14 Orbit \u65e0\u969c\u788d\u670d\u52a1\u5df2\u5f00\u542f\u3002 */
object DeviceSupport {
    const val SETTINGS = "com.android.settings"
    const val TEST_PACKAGE = "com.orbit.assistant.test"
    private var connection: ShellBinding? = null
    private val phone get() = PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext)

    /**
     * \u4e0e App \u5171\u7528\u8fdb\u7a0b\u5185\u7684\u90a3\u6761 shell \u8fde\u63a5\u5e76\u4e00\u76f4\u5360\u7740:\u5404\u81ea\u7ed1\u5b9a\u518d\u5404\u81ea\u89e3\u7ed1\u4f1a\u8ba9\u5148\u89e3\u7ed1\u7684\u4e00\u65b9\u7ed3\u675f shell \u670d\u52a1,
     * \u53e6\u4e00\u65b9\u624b\u91cc\u7684 binder \u968f\u4e4b\u5931\u6548\u3002
     */
    @Synchronized
    fun shell(): IOrbitShell {
        val c = connection ?: phone.sharedShell.acquire().also {
            connection = it
            rebindAccessibility()
        }
        return awaitShell(c)
    }

    /** \u7b49\u8fde\u63a5\u62ff\u5230\u6d3b\u7740\u7684\u52a9\u624b;\u7b49\u4e0d\u5230\u5c31\u5e26\u7740\u5f53\u524d\u72b6\u6001\u5931\u8d25,\u63d0\u793a\u5148\u914d\u5bf9\u3002\u52a9\u624b\u88ab\u6740\u540e\u770b\u95e8\u72d7\u91cd\u8d77\u8981\u4e00\u4f1a\u513f,\u65ad\u5f00\u56de\u8c03\u5230\u8fbe\u524d\u4e5f\u53ef\u80fd\u8fd8\u62ff\u7740\u5df2\u6b7b\u7684 binder\u3002 */
    fun awaitShell(c: ShellBinding, timeoutMs: Long = 30_000): IOrbitShell = runBlocking {
        withTimeoutOrNull(timeoutMs) { c.shell.filterNotNull().first { it.asBinder().pingBinder() } }
    } ?: error(
        "Orbit's phone helper is not running (status=${phone.shellControl.status.value}): " +
            "pair it once in Orbit (\u8bbe\u7f6e\u624b\u673a\u64cd\u4f5c) with Wireless debugging on, keep Wireless debugging on, then rerun",
    )

    /** \u670d\u52a1\u6389\u7ebf(\u524d\u9762\u7684\u6d4b\u8bd5\u7ed3\u675f\u4e86\u672c\u8fdb\u7a0b\u7684\u7ed1\u5b9a\u7b49)\u65f6\u5148\u4fc3\u4f7f\u7cfb\u7edf\u91cd\u7ed1,\u518d\u7b49\u5b83\u8fde\u4e0a\u3002 */
    fun service(): ScreenAccessibility {
        if (ScreenAccessibility.instance.value == null) rebindAccessibility()
        return runBlocking {
            withTimeoutOrNull(10_000) { ScreenAccessibility.instance.filterNotNull().first() }
        } ?: error("Orbit accessibility service is not enabled")
    }

    class Agent(val display: AgentDisplay, val screen: AndroidScreen) {
        fun release() = display.release()
    }

    fun newAgent(): Agent {
        val shell = shell()
        val d = AgentDisplay(shell, 720, 1600, 320, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java))
        return Agent(d, AndroidScreen(service(), shell, ready(d)))
    }

    /** \u5df2\u7ecf\u5efa\u597d\u7684\u5c4f:\u6d4b\u8bd5\u81ea\u5df1\u5148\u5efa\u5c4f(\u8fd8\u53ef\u80fd\u5148\u5f80\u4e0a\u653e App),\u8bfb\u5c4f\u4e0d\u5fc5\u7b49 phone_launch_app\u3002 */
    fun ready(d: AgentDisplay): LazyAgentDisplay = LazyAgentDisplay(d.width, d.height) { d }.also { runBlocking { it.get() } }

    /**
     * \u542f\u52a8\u6d4b\u8bd5\u65f6\u7cfb\u7edf\u4f1a\u5f3a\u505c\u672c App,\u65e0\u969c\u788d\u670d\u52a1\u968f\u4e4b\u88ab\u8bb0\u4e3a\u5df2\u5d29\u6e83\u3001\u4e0d\u518d\u81ea\u52a8\u91cd\u7ed1\u3002
     * \u5df2\u5f00\u542f\u65f6\u628a\u5b83\u4ece\u5f00\u542f\u5217\u8868\u91cc\u6458\u4e0b\u518d\u653e\u56de,\u4fc3\u4f7f\u7cfb\u7edf\u91cd\u65b0\u7ed1\u5b9a;\u6ca1\u5f00\u542f\u5c31\u4e0d\u52a8\u3002
     */
    private fun rebindAccessibility() {
        if (ScreenAccessibility.instance.value != null) return
        val key = "enabled_accessibility_services"
        val pkg = InstrumentationRegistry.getInstrumentation().targetContext.packageName
        val full = "$pkg/${OrbitAccessibilityService::class.java.name}"
        // \u7ec4\u4ef6\u540d\u6709\u300c\u5305\u540d/.\u7c7b\u540d\u300d\u4e0e\u5b8c\u6574\u7c7b\u540d\u4e24\u79cd\u5199\u6cd5;App \u81ea\u5df1\u7684\u6062\u590d(PermissionCommands.accessibilityService)\u5199\u7684\u662f\u77ed\u5f62\u5f0f,\u4e24\u79cd\u90fd\u8981\u8ba4,\u4e0d\u7136\u91cd\u7ed1\u88ab\u8df3\u8fc7
        val short = "$pkg/" + OrbitAccessibilityService::class.java.name.removePrefix("$pkg.")
        val enabled = sh("settings get secure $key").trim().split(':')
        if (enabled.none { it == full || it == short }) return
        try {
            sh("settings put secure $key ${enabled.filter { it != full && it != short }.joinToString(":").ifEmpty { "\"\"" }}")
            Thread.sleep(500)
        } finally {
            sh("settings put secure $key ${enabled.joinToString(":")}")
        }
    }

    fun sh(cmd: String): String {
        // \u4e0d\u538b\u5236\u5176\u4ed6\u65e0\u969c\u788d\u670d\u52a1,\u5426\u5219 Orbit \u7684\u670d\u52a1\u4f1a\u5728\u6d4b\u8bd5\u671f\u95f4\u88ab\u6682\u505c
        val ua = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val pfd = ua.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    /** \u5728\u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u6d4b\u8bd5\u5305\u91cc\u7684\u9875\u9762(\u6309\u7c7b\u7ed9,\u7c7b\u540d\u548c\u6e05\u5355\u91cc\u767b\u8bb0\u7684\u4e00\u81f4)\u3002 */
    fun startTestActivity(displayId: Int, activity: Class<out android.app.Activity>) {
        sh("am start --display $displayId -n $TEST_PACKAGE/${activity.name}")
    }

    /**
     * \u4e3b\u5c4f\u72b6\u6001:\u7cfb\u7edf\u7684\u6700\u4e0a\u5c42\u7126\u70b9\u5c4f\u30010 \u53f7\u5c4f\u7684\u7126\u70b9\u7a97\u53e3\u4e0e\u7126\u70b9 Activity\u3001\u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u3002
     * Agent \u5728\u865a\u62df\u5c4f\u4e0a\u505a\u4efb\u4f55\u4e8b,\u8fd9\u4e9b\u90fd\u4e0d\u5e94\u8be5\u53d8\u3002
     */
    fun mainScreenState(shell: IOrbitShell): String {
        val topDisplay = sh("dumpsys window").lines().map { it.trim() }
            .firstOrNull { it.startsWith("mTopFocusedDisplayId=") }
        checkNotNull(topDisplay) { "mTopFocusedDisplayId not found in dumpsys window" }
        val section = sh("dumpsys window displays").substringAfter("Display: mDisplayId=0", "")
            .substringBefore("Display: mDisplayId=").lines().map { it.trim() }
        val focus = section.firstOrNull { it.startsWith("mCurrentFocus=") }
        checkNotNull(focus) { "mCurrentFocus not found for display 0" }
        val focusedApp = section.firstOrNull { it.startsWith("mFocusedApp=") }
            ?.let { Regex("u0 (\\S+)").find(it)?.groupValues?.get(1) }
        return "$topDisplay $focus focusedApp=$focusedApp topTask=${shell.topTaskId(android.view.Display.DEFAULT_DISPLAY)}"
    }

    fun <T : Any> pollUntil(timeoutMs: Long, block: () -> T?): T? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            block()?.let { return it }
            Thread.sleep(100)
        }
        return block()
    }
}
