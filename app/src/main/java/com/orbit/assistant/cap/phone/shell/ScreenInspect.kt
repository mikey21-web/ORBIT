package com.orbit.assistant.cap.phone.shell

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.UiAutomation
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Rect
import android.os.Build
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.Keep
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * \u53ea\u8bfb\u8bfb\u5c4f\u7684 shell \u5165\u53e3:\u7535\u8111\u7ecf\u5df2\u6388\u6743\u7684 ADB \u8fd0\u884c
 * `CLASSPATH=<Orbit base.apk> app_process /system/bin com.orbit.assistant.shell.ScreenInspectMain`
 * (\u7a33\u5b9a\u5165\u53e3,\u53ea\u8f6c\u5230\u8fd9\u91cc;CLI \u53ea\u8ba4\u90a3\u4e2a\u5168\u540d),
 * \u6807\u51c6\u8f93\u51fa\u6253\u4e00\u884c JSON(\u5404\u663e\u793a\u5c4f\u7684\u7a97\u53e3\u548c\u63a7\u4ef6\u6811,\u6bcf\u4e2a\u7a97\u53e3\u5e26 `display_id`)\u3002
 *
 * \u53ea\u5728 shell \u8eab\u4efd(uid 2000)\u4e0b\u8fd0\u884c\u3002`UiAutomation` \u4e00\u5f8b\u7528 [UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES] \u8fde\u63a5:
 * \u9ed8\u8ba4\u7684\u8fde\u63a5(flags = 0,\u4e5f\u5c31\u662f\u7cfb\u7edf\u81ea\u5e26\u7684 `uiautomator dump`)\u4f1a\u628a Orbit \u7b49\u5176\u4ed6\u65e0\u969c\u788d\u670d\u52a1\u65ad\u5f00\u3002
 * \u62ff\u4e0d\u5230\u5e26 flags \u7684\u8fde\u63a5\u65b9\u5f0f\u65f6\u62a5 `unsupported`,\u7edd\u4e0d\u9000\u56de\u9ed8\u8ba4\u8fde\u63a5\u3002\u4e0d\u70b9\u51fb\u3001\u4e0d\u8f93\u5165\u3001\u4e0d\u6539\u8bbe\u7f6e;
 * \u5bc6\u7801\u6846\u4e0d\u8f93\u51fa\u6587\u5b57\u548c\u63cf\u8ff0,\u63a7\u4ef6\u6570\u548c\u6df1\u5ea6\u6709\u4e0a\u9650(\u89c1 [ScreenInspectTree])\u3002\u6574\u4e2a\u8fc7\u7a0b\u4e0d\u8d85\u8fc7 [WATCHDOG_MS]\u3002
 * \u4e0d\u5199\u65e5\u5fd7:\u5c4f\u5e55\u5185\u5bb9\u53ea\u51fa\u73b0\u5728\u8fd9\u4e00\u884c\u8f93\u51fa\u91cc\u3002
 */
@Keep
object ScreenInspect {
    private const val WATCHDOG_MS = 15_000L
    private const val IDLE_MS = 300L
    private const val IDLE_TIMEOUT_MS = 2_000L

    @JvmStatic
    fun main(args: Array<String>) {
        if (Process.myUid() != ShellContext.SHELL_UID) {
            finish(failure("shell_required"), 2)
        }
        val done = AtomicBoolean(false)
        // binder \u8c03\u7528\u5361\u4f4f(\u7cfb\u7edf\u5fd9\u3001\u5e94\u7528\u4e0d\u56de\u8bdd)\u65f6\u4e5f\u6309\u65f6\u9000\u51fa,\u4e0d\u7559\u8fdb\u7a0b
        Thread {
            try {
                Thread.sleep(WATCHDOG_MS)
            } catch (e: InterruptedException) {
                return@Thread
            }
            if (done.compareAndSet(false, true)) finish(failure("timeout"), 3)
        }.apply { isDaemon = true; name = "orbit-screen-inspect-watchdog" }.start()
        val thread = HandlerThread("orbit-screen-inspect").apply { start() }
        val result = try {
            inspect(thread.looper)
        } catch (e: Throwable) {
            // \u5f02\u5e38\u6587\u5b57\u53ef\u80fd\u5e26\u7740\u5c4f\u5e55\u5185\u5bb9,\u53ea\u62a5\u7c7b\u522b;\u4e2a\u522b\u7cfb\u7edf\u7f3a\u65b9\u6cd5\u65f6\u662f LinkageError,\u4e5f\u7b97\u8bfb\u4e0d\u4e86
            failure("screen_unavailable")
        } finally {
            thread.quitSafely()
        }
        val ok = (result["status"] as? JsonPrimitive)?.content == "ok"
        if (done.compareAndSet(false, true)) finish(result, if (ok) 0 else 1)
        // \u770b\u95e8\u72d7\u5df2\u7ecf\u62a2\u5148\u8f93\u51fa,\u6b63\u5728\u9000\u51fa
        Thread.sleep(Long.MAX_VALUE)
    }

    private fun inspect(looper: Looper): JsonObject {
        val access = UiAutomationAccess.detect() ?: return failure("unsupported")
        val automation = try {
            access.create(looper)
        } catch (e: Throwable) {
            return failure("unsupported")
        }
        try {
            try {
                access.connect(automation)
            } catch (e: Exception) {
                // \u53e6\u4e00\u4e2a UiAutomation \u6b63\u8fde\u7740,\u6216\u7cfb\u7edf\u62d2\u7edd;\u4e0d\u6362\u6210\u4f1a\u538b\u5236\u65e0\u969c\u788d\u670d\u52a1\u7684\u9ed8\u8ba4\u8fde\u63a5\u91cd\u8bd5
                return failure("connect_failed")
            }
            automation.serviceInfo = automation.serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            }
            try {
                automation.waitForIdle(IDLE_MS, IDLE_TIMEOUT_MS)
            } catch (e: TimeoutException) {
                // \u4e00\u76f4\u5728\u52a8\u7684\u754c\u9762\u4e5f\u7167\u8bfb\u5f53\u524d\u7684\u6837\u5b50
            }
            val budget = InspectBudget()
            val displays = windowsByDisplay(automation)
            val windows = buildJsonArray {
                // \u83b7\u5f97\u7126\u70b9\u7684\u3001\u6d3b\u52a8\u7684\u7a97\u53e3\u5148\u8bfb,\u603b\u9884\u7b97\u4e0d\u591f\u65f6\u622a\u6389\u7684\u662f\u5176\u4f59\u7a97\u53e3
                val all = displays.flatMap { (displayId, list) -> list.map { displayId to it } }
                for ((displayId, window) in ScreenInspectTree.windowOrder(all, { it.second.isFocused }, { it.second.isActive })) {
                    add(window(displayId, window, budget))
                }
            }
            return buildJsonObject {
                put("status", "ok")
                put("display_ids", buildJsonArray { for ((id, _) in displays) add(id) })
                put("accessibility_services_suppressed", false)
                put("captured_at_uptime_ms", SystemClock.uptimeMillis())
                put("node_count", budget.nodes)
                put("truncated", budget.truncated)
                put("truncated_by", buildJsonArray { for (reason in budget.truncatedBy) add(reason) })
                put("windows", windows)
            }
        } finally {
            access.disconnect(automation)
        }
    }

    /** \u5b89\u5353 11(API 30)\u8d77\u6709\u516c\u5f00\u7684 getWindowsOnAllDisplays,\u80fd\u8bfb\u5230 Orbit \u7684\u865a\u62df\u5c4f;\u66f4\u65e9\u53ea\u6709\u9ed8\u8ba4\u5c4f\u3002 */
    private fun windowsByDisplay(automation: UiAutomation): List<Pair<Int, List<AccessibilityWindowInfo>>> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val all = automation.windowsOnAllDisplays
            (0 until all.size()).map { all.keyAt(it) to all.valueAt(it).orEmpty() }
        } else {
            listOf(Display.DEFAULT_DISPLAY to automation.windows.orEmpty())
        }

    private fun window(displayId: Int, window: AccessibilityWindowInfo, budget: InspectBudget): JsonObject {
        val rect = Rect().also(window::getBoundsInScreen)
        return buildJsonObject {
            put("display_id", displayId)
            put("id", window.id)
            put("type", window.type)
            val title = ScreenInspectTree.plain(window.title, budget)
            put("title", title)
            put("bounds", ScreenInspectTree.bounds(intArrayOf(rect.left, rect.top, rect.right, rect.bottom)))
            put("active", window.isActive)
            put("focused", window.isFocused)
            // \u7a97\u53e3\u672c\u8eab\u4e5f\u7b97\u8fdb\u603b\u8f93\u51fa;\u8d85\u4e86\u5c31\u53ea\u7559\u7a97\u53e3\u4fe1\u606f,\u4e0d\u8bfb\u63a7\u4ef6\u6811
            val room = budget.charge(ScreenInspectTree.NODE_OVERHEAD + ((title as? JsonPrimitive)?.contentOrNull?.length ?: 0))
            val tree = if (room) window.root?.let { ScreenInspectTree.node(A11yInspectNode(it), budget) } else null
            put("root", tree ?: JsonNull)
        }
    }

    private fun failure(code: String) = buildJsonObject {
        put("status", "error")
        put("code", code)
    }

    private fun finish(result: JsonObject, code: Int): Nothing {
        println(result.toString())
        System.out.flush()
        // app_process \u7684 binder \u7ebf\u7a0b\u548c HandlerThread \u4e0d\u4f1a\u81ea\u5df1\u7ed3\u675f
        exitProcess(code)
    }
}

/**
 * \u5728 shell \u8fdb\u7a0b\u91cc\u5efa\u4e00\u4e2a [UiAutomation] \u5e76\u5e26 flags \u8fde\u4e0a\u3002\u7cfb\u7edf\u6ca1\u6709\u7ed9 shell \u8fdb\u7a0b\u7684\u516c\u5f00\u6784\u9020\u65b9\u6cd5,
 * \u8fd9\u51e0\u5904\u90fd\u662f\u9690\u85cf API,\u9010\u4e2a\u6309\u80fd\u529b\u63a2\u6d4b,\u7f3a\u4e86\u5c31\u6574\u4e2a\u4e0d\u53ef\u7528(\u7531\u8c03\u7528\u65b9\u62a5 `unsupported`),\u4e0d\u6539\u8d70\u522b\u7684\u8fde\u63a5\u65b9\u5f0f:
 * - `android.app.UiAutomationConnection` \u65e0\u53c2\u6784\u9020\u3001`android.app.IUiAutomationConnection`:\u5b89\u5353 4.3(API 18)\u8d77;
 * - `UiAutomation(Looper, IUiAutomationConnection)`:API 18 \u8d77,AOSP \u91cc `uiautomator` \u7684 shell \u5305\u88c5\u5c31\u8fd9\u6837\u5efa(\u5b89\u5353 10–15 \u7684\u6e90\u7801\u91cc\u90fd\u5728,
 *   \u5404\u7248\u672c\u771f\u673a\u4ecd\u9700\u9a8c\u6536);\u627e\u4e0d\u5230\u65f6\u8bd5\u5b89\u5353 14(API 34)\u52a0\u7684 `UiAutomation(Context, IUiAutomationConnection)`,
 *   Context \u7684\u4e3b\u7ebf\u7a0b\u6362\u6210\u6211\u4eec\u7684 [Looper](\u8fde\u63a5\u56de\u8c03\u6392\u5728\u8fd9\u6761\u7ebf\u7a0b\u4e0a,\u4e0d\u80fd\u7528\u6ca1\u5728\u8f6c\u7684\u4e3b\u7ebf\u7a0b);
 * - `connect(int flags)`:\u5b89\u5353 7.0(API 24)\u8d77;Orbit \u6700\u4f4e API 29,\u6b63\u5e38\u90fd\u6709;\u6ca1\u6709\u65f6\u7edd\u4e0d\u8c03\u65e0\u53c2\u7684 `connect()`(\u4f1a\u538b\u5236\u65e0\u969c\u788d\u670d\u52a1);
 * - `disconnect()`:API 18 \u8d77\u3002
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi")
private class UiAutomationAccess(
    private val connection: Class<*>,
    private val connectionInterface: Class<*>,
    private val connect: java.lang.reflect.Method,
    private val disconnect: java.lang.reflect.Method?,
) {
    fun create(looper: Looper): UiAutomation {
        val instance = connection.getConstructor().newInstance()
        runCatching { UiAutomation::class.java.getConstructor(Looper::class.java, connectionInterface) }.getOrNull()
            ?.let { return it.newInstance(looper, instance) as UiAutomation }
        val byContext = UiAutomation::class.java.getConstructor(Context::class.java, connectionInterface)
        // ShellContext \u81ea\u5efa ActivityThread \u65f6\u8981\u6709\u4e3b\u7ebf\u7a0b Looper;\u8fd9\u91cc\u5728 main \u7ebf\u7a0b\u4e0a
        @Suppress("DEPRECATION")
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
        val context = object : ContextWrapper(ShellContext.create()) {
            override fun getMainLooper(): Looper = looper
        }
        return byContext.newInstance(context, instance) as UiAutomation
    }

    fun connect(automation: UiAutomation) {
        try {
            connect.invoke(automation, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        } catch (e: java.lang.reflect.InvocationTargetException) {
            throw (e.cause as? Exception) ?: e
        }
    }

    fun disconnect(automation: UiAutomation) {
        runCatching { disconnect?.invoke(automation) }
    }

    companion object {
        fun detect(): UiAutomationAccess? = runCatching {
            val connection = Class.forName("android.app.UiAutomationConnection")
            val connectionInterface = Class.forName("android.app.IUiAutomationConnection")
            val connect = UiAutomation::class.java.getMethod("connect", Int::class.javaPrimitiveType)
            val disconnect = runCatching { UiAutomation::class.java.getMethod("disconnect") }.getOrNull()
            UiAutomationAccess(connection, connectionInterface, connect, disconnect)
        }.getOrNull()
    }
}

/** \u628a [AccessibilityNodeInfo] \u4ea4\u7ed9 [ScreenInspectTree]\u3002 */
internal class A11yInspectNode(private val info: AccessibilityNodeInfo) : InspectNode {
    override val packageName: CharSequence? get() = info.packageName
    override val className: CharSequence? get() = info.className
    override val resourceId: String? get() = info.viewIdResourceName
    override val text: CharSequence? get() = info.text
    override val description: CharSequence? get() = info.contentDescription
    override val isPassword: Boolean get() = info.isPassword
    override val bounds: IntArray get() = Rect().also(info::getBoundsInScreen).let { intArrayOf(it.left, it.top, it.right, it.bottom) }
    override val isClickable: Boolean get() = info.isClickable
    override val isEditable: Boolean get() = info.isEditable
    override val isEnabled: Boolean get() = info.isEnabled
    override val isVisible: Boolean get() = info.isVisibleToUser
    override val childCount: Int get() = info.childCount
    override fun child(index: Int): InspectNode? = info.getChild(index)?.let(::A11yInspectNode)

    @Suppress("DEPRECATION") // API 33 \u8d77\u56de\u6536\u662f\u7a7a\u64cd\u4f5c;\u66f4\u65e9\u7684\u7cfb\u7edf\u8981\u56de\u6536
    override fun release() = info.recycle()
}
