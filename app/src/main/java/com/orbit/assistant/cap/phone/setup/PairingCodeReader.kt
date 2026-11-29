package com.orbit.assistant.cap.phone.setup

import android.content.Context
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.cap.phone.a11y.SystemPickers
import com.orbit.assistant.core.device.shell.BuiltinShellControl
import com.orbit.assistant.core.device.shell.PairingDiscovery
import com.orbit.assistant.core.device.shell.PairingScreen
import com.orbit.assistant.core.device.shell.PhoneSetupFlow
import com.orbit.assistant.core.device.shell.PairingScreenReading
import com.orbit.assistant.settings.OrbitPause
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * \u914d\u5bf9\u65f6\u501f Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1\u8bfb\u51fa\u7cfb\u7edf\u914d\u5bf9\u7a97\u53e3\u4e0a\u7684\u914d\u5bf9\u7801,\u8bfb\u5230\u5c31\u76f4\u63a5\u914d\u5bf9,\u7528\u6237\u4e0d\u7528\u53bb\u901a\u77e5\u91cc\u586b\u3002
 * \u53ea\u5728 [PairingCoordinator] \u5f00\u7740\u7684\u8fd9\u6bb5\u65f6\u95f4\u91cc\u8dd1,\u53ea\u770b\u7cfb\u7edf\u8bbe\u7f6e\u7684\u7a97\u53e3;\u8bfb\u5230\u7684\u7801\u4e0d\u5199\u65e5\u5fd7\u3002
 * \u65e0\u969c\u788d\u6ca1\u5f00\u5c31\u4ec0\u4e48\u4e5f\u4e0d\u505a,\u914d\u5bf9\u7167\u6837\u8d70\u901a\u77e5\u3002
 */
internal object PairingCodeReader {
    /** \u7a97\u53e3\u5185\u5bb9\u5e38\u5e38\u5206\u51e0\u6b21\u5237\u51fa\u6765,\u7b49\u5b83\u7a33\u4e00\u4e0b\u518d\u8bfb\u3002 */
    private const val SETTLE_MS = 300L
    private const val MAX_NODES = 400
    private const val TAG = "OrbitPairing"

    suspend fun run(context: Context, control: BuiltinShellControl, coordinator: PairingCoordinator) {
        val settings = SystemPickers.settingsPackage(context.packageManager) ?: run {
            Log.w(TAG, "no system settings app found; not reading the code")
            return
        }
        val tried = mutableSetOf<String>()
        var last: String? = null
        ScreenAccessibility.instance.collectLatest { service ->
            if (service == null) {
                Log.i(TAG, "accessibility not running; the code goes through the notification")
                return@collectLatest
            }
            Log.i(TAG, "reading the pairing window of $settings")
            service.eventsFor(Display.DEFAULT_DISPLAY)
                .filter { it.packageName?.toString() == settings }
                .map { }
                .onStart { emit(Unit) }
                .conflate()
                .collect {
                    delay(SETTLE_MS)
                    val portFound = control.pairingDiscovery.value is PairingDiscovery.Found
                    val status = PhoneSetupFlow.effectiveStatus(control.status.value, coordinator.repairing.value)
                    val readings = readings(service, settings)
                    // \u53ea\u5728\u770b\u5230\u7684\u548c\u4e0a\u6b21\u4e0d\u540c\u65f6\u8bb0\u4e00\u53e5;\u7801\u672c\u8eab\u4e0d\u8bb0,\u53ea\u8bb0\u6709\u6ca1\u6709
                    val seen = "${readings.size} window(s), code ${readings.any { it.code != null }}, port ${readings.firstNotNullOfOrNull { it.port }}, port found $portFound, status $status"
                    if (seen != last) {
                        Log.i(TAG, "saw $seen")
                        last = seen
                    }
                    val paused = OrbitPause.get(context).paused()
                    val attempt = readings.firstNotNullOfOrNull {
                        PairingScreen.attempt(it, portFound, status, tried, paused = paused)
                    } ?: return@collect
                    Log.i(TAG, "read a code from the screen; pairing")
                    tried += attempt.code
                    coordinator.pair(attempt.code, attempt.port)
                }
        }
    }

    /** \u6bcf\u4e2a\u7cfb\u7edf\u8bbe\u7f6e\u7a97\u53e3\u5404\u8bfb\u4e00\u6b21:\u914d\u5bf9\u7801\u548c\u7aef\u53e3\u8981\u5728\u540c\u4e00\u4e2a\u7a97\u53e3\u91cc(\u914d\u5bf9\u7a97\u53e3\u4e0b\u9762\u90a3\u9875\u4e5f\u6709\u4e00\u4e2a\u300cIP:\u7aef\u53e3\u300d)\u3002 */
    private fun readings(service: ScreenAccessibility, settings: String): List<PairingScreenReading> =
        service.windowsOn(Display.DEFAULT_DISPLAY).mapNotNull { w ->
            val root = runCatching { w.root }.getOrNull() ?: return@mapNotNull null
            if (root.packageName?.toString() != settings) return@mapNotNull null
            PairingScreen.read(texts(root))
        }

    private fun texts(root: AccessibilityNodeInfo): List<String> {
        val out = mutableListOf<String>()
        val queue = ArrayDeque(listOf(root))
        var seen = 0
        while (queue.isNotEmpty() && seen++ < MAX_NODES) {
            val n = queue.removeFirst()
            n.text?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
        }
        return out
    }
}
