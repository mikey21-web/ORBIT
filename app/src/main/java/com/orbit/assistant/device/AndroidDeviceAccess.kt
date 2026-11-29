package com.orbit.assistant.device

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.text.InputType
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.core.device.CredentialKind
import com.orbit.assistant.core.device.DeviceAccess
import com.orbit.assistant.core.device.DeviceAccessPort
import com.orbit.assistant.core.device.DeviceCredential
import com.orbit.assistant.core.device.DeviceState
import com.orbit.assistant.settings.DeviceAccessSettings
import com.orbit.assistant.settings.KeystoreKeyCipher
import com.orbit.assistant.shell.IOrbitShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** App \u7ea7\u552f\u4e00\u5b9e\u4f8b:\u8bbe\u7f6e\u9875\u4e0e\u7ecf\u8fc7\u8ba4\u8bc1\u7684 MCP \u5171\u7528,\u4e0d\u7ecf\u8fc7\u6a21\u578b\u3001\u5c4f\u5e55\u5de5\u5177\u6216\u8fd0\u884c\u8bb0\u5f55\u3002 */
class AndroidDeviceAccess(context: Context, helper: () -> IOrbitShell?) {
    val settings = DeviceAccessSettings(File(context.filesDir, "settings"), KeystoreKeyCipher("orbit-device-access"))
    val access = DeviceAccess(AndroidDeviceAccessPort(context, helper), settings)
}

internal class AndroidDeviceAccessPort(context: Context, private val helper: () -> IOrbitShell?) : DeviceAccessPort {
    private val power = context.getSystemService(PowerManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val user = context.getSystemService(UserManager::class.java)

    override suspend fun state() = withContext(Dispatchers.IO) {
        DeviceState(power.isInteractive, keyguard.isKeyguardLocked, keyguard.isDeviceLocked,
            keyguard.isDeviceSecure, helper() != null, user.isUserUnlocked)
    }

    override suspend fun wake(): Boolean = withContext(Dispatchers.IO) { runCatching { helper()?.wakeDevice() == true }.getOrDefault(false) }
    override suspend fun dismiss(): Boolean = withContext(Dispatchers.IO) { runCatching { helper()?.dismissDeviceKeyguard() == true }.getOrDefault(false) }
    override suspend fun revealCredential(): Boolean = withContext(Dispatchers.IO) {
        runCatching { helper()?.revealDeviceCredential() == true }.getOrDefault(false)
    }

    /**
     * \u4e0a\u6ed1\u540e\u4ecd\u662f\u751f\u7269\u8bc6\u522b\u4f18\u5148\u9875\u3001\u6ca1\u6709\u51ed\u636e\u6846\u65f6,\u70b9 SystemUI \u91cc\u6700\u5927\u7684\u53ef\u70b9\u975e\u6570\u5b57\u76ee\u6807\u4e00\u6b21(\u300c\u7528\u5bc6\u7801\u89e3\u9501\u300d\u8fd9\u7c7b\u5927\u6309\u94ae)\u3002
     * \u53ea\u8ba4\u5927\u9762\u79ef\u76ee\u6807,\u300c\u53d6\u6d88\u300d\u300c\u7d27\u6025\u547c\u53eb\u300d\u7b49\u5c0f\u6587\u5b57\u94fe\u63a5\u88ab\u6392\u9664;\u6ca1\u6709\u7b26\u5408\u6761\u4ef6\u7684\u5c31\u4e0d\u70b9\u3002
     */
    override suspend fun revealCredentialFallback(): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@withContext false
        if (!power.isInteractive || !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked) return@withContext false
        val service = ScreenAccessibility.instance.value ?: return@withContext false
        for (window in service.windowsOn(Display.DEFAULT_DISPLAY)) {
            val root = window.root ?: continue
            if (root.packageName?.toString() != SYSTEM_UI) continue
            val windowBounds = Rect().also(window::getBoundsInScreen)
            val candidates = mutableListOf<KeyguardReveal.Candidate>()
            fun visit(n: AccessibilityNodeInfo, depth: Int) {
                if (depth > 40) return
                val sim = "sim" in n.viewIdResourceName.orEmpty().lowercase()
                if (n.isVisibleToUser && !sim && n.isEnabled && n.isClickable) {
                    val digit = KeyguardFields.digitKey(n.text?.toString(), n.contentDescription?.toString()) != null
                    val b = Rect().also(n::getBoundsInScreen)
                    candidates += KeyguardReveal.Candidate(
                        KeyguardReveal.Bounds(b.left, b.top, b.right, b.bottom), clickable = true, digit = digit)
                }
                for (i in 0 until n.childCount) n.getChild(i)?.let { visit(it, depth + 1) }
            }
            visit(root, 0)
            val target = KeyguardReveal.fallbackTarget(candidates,
                KeyguardReveal.Bounds(windowBounds.left, windowBounds.top, windowBounds.right, windowBounds.bottom),
                MIN_FALLBACK_AREA_FRACTION)
            if (target != null) {
                val (cx, cy) = KeyguardReveal.center(target)
                val ok = runCatching { helper()?.revealDeviceCredentialTap(cx, cy) == true }.getOrDefault(false)
                Log.i(TAG, "keyguard: credential fallback tap at ($cx,$cy) sent=$ok")
                return@withContext ok
            }
        }
        false
    }

    /**
     * \u53ea\u8ba4\u4e3b\u5c4f SystemUI \u4e2d\u552f\u4e00\u3001\u7c7b\u578b\u5339\u914d\u7684\u5bc6\u7801\u6846\u3002SIM PIN/\u65e0\u6cd5\u8bc6\u522b\u7684\u9875\u9762\u4e0d\u5c1d\u8bd5\u3002
     * \u6ca1\u6709\u5bc6\u7801\u8282\u70b9\u65f6,\u5b8c\u6574\u4e14\u5e03\u5c40\u4e00\u81f4\u7684\u6570\u5b57\u952e\u76d8\u53ef\u4f5c\u4e3a PIN \u8f93\u5165\u76ee\u6807;\u666e\u901a\u5bc6\u7801\u548c\u56fe\u6848\u9875\u4e0d\u964d\u7ea7\u3002
     * \u51ed\u636e\u6309\u952e\u8981\u53ea\u6295\u7ed9 SystemUI \u7684\u7a97\u53e3,\u9760\u5b89\u5353 13 \u8d77\u7684\u5b9a\u5411\u6ce8\u5165;\u66f4\u65e9\u7684\u7cfb\u7edf\u5728\u5360\u4f4d\u4e4b\u524d\u5c31\u62a5\u4e0d\u652f\u6301,\u4e0d\u7559\u4e0b\u6682\u505c\u3002
     * \u8f93\u5165\u6846\u6ca1\u62ff\u5230\u7126\u70b9\u65f6\u5148\u8bf7\u5b83\u805a\u7126,\u4e0d\u884c\u518d\u70b9\u5b83\u4e00\u4e0b;\u7eaf\u6570\u5b57\u952e\u76d8\u4e0d\u70b9\u51fb\u5bb9\u5668,\u53ea\u63a5\u53d7\u5df2\u805a\u7126\u7684 SystemUI \u7a97\u53e3\u3002
     * \u8ba4\u4e0d\u51fa\u65f6\u5728\u65e5\u5fd7\u91cc\u8bb0\u4e00\u53e5\u539f\u56e0,\u4e0d\u542b\u5c4f\u4e0a\u6587\u5b57\u3002
     */
    override suspend fun credentialReady(kind: CredentialKind): Boolean = withContext(Dispatchers.IO) {
        val fields = credentialFields().filter { it.kind == kind }
        val target = fields.singleOrNull() ?: return@withContext false.also {
            Log.i(TAG, "keyguard: ${fields.size} matching field(s) for $kind")
        }
        val (field, window) = target
        val ready = if (field == null) window.isFocused else field.isFocused ||
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS) ||
            field.performAction(AccessibilityNodeInfo.ACTION_CLICK) || window.isFocused
        if (!ready) Log.i(TAG, "keyguard: target found but its SystemUI window is not focused")
        ready
    }

    /** \u53ea\u8bfb\u8bc6\u522b\u5f53\u524d\u552f\u4e00\u7684\u7cfb\u7edf\u51ed\u636e\u8f93\u5165\u76ee\u6807,\u4e0d\u805a\u7126\u3001\u4e0d\u8f93\u5165,\u4e0d\u6309\u5bb9\u5668\u540d\u5b57\u63a8\u6d4b\u9501\u5c4f\u7c7b\u578b\u3002 */
    override suspend fun detectedCredentialKind(): CredentialKind? = withContext(Dispatchers.IO) {
        scanCredentialFields().targets.singleOrNull()?.kind
    }

    /** MCP \u53ef\u76f4\u63a5\u5e26\u56de\u7684\u53d7\u9650\u8bca\u65ad:\u53ea\u6709 SystemUI \u7a97\u53e3\u3001\u5bc6\u7801\u8282\u70b9\u548c\u6570\u5b57\u952e\u76d8\u7684\u6280\u672f\u5c5e\u6027,\u6ca1\u6709\u8282\u70b9\u6587\u5b57\u3002 */
    override suspend fun credentialDiagnostics(): List<String> = withContext(Dispatchers.IO) {
        scanCredentialFields().diagnostics.also { Log.i(TAG, "keyguard diagnostics: ${it.joinToString()}") }
    }

    private data class CredentialTarget(val node: AccessibilityNodeInfo?, val window: AccessibilityWindowInfo, val kind: CredentialKind)
    private data class CredentialScan(val targets: List<CredentialTarget>, val diagnostics: List<String>)

    private fun credentialFields(): List<CredentialTarget> = scanCredentialFields().targets

    private fun scanCredentialFields(): CredentialScan {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return CredentialScan(emptyList(), listOf("api_below_33"))
        }
        if (!power.isInteractive || !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked) {
            return CredentialScan(emptyList(), listOf("keyguard_not_active"))
        }
        val service = ScreenAccessibility.instance.value
            ?: return CredentialScan(emptyList(), listOf("accessibility_unavailable")).also {
                Log.i(TAG, "keyguard: accessibility off")
            }
        val fields = mutableListOf<CredentialTarget>()
        val pinPads = mutableListOf<CredentialTarget>()
        val diagnostics = mutableListOf<String>()
        var passwordNodes = 0
        val windows = service.windowsOn(Display.DEFAULT_DISPLAY)
        diagnostics += "display_windows=${windows.size}"
        windows.take(MAX_WINDOW_DIAGNOSTICS).forEachIndexed { index, window ->
            diagnostics += KeyguardDiagnostics.windowInfo(index, window.type, window.root?.packageName,
                window.isFocused, window.isActive)
        }
        val systemUi = windows.mapNotNull { w ->
            w.root?.takeIf { it.packageName?.toString() == SYSTEM_UI }?.let { w to it }
        }
        diagnostics += "systemui_windows=${systemUi.size}"
        for ((windowIndex, pair) in systemUi.withIndex()) {
            val (window, root) = pair
            val digits = mutableSetOf<Char>()
            val candidates = mutableListOf<AccessibilityNodeInfo>()
            val padKeys = mutableListOf<KeyguardPinPad.DigitKey>()
            fun visit(n: AccessibilityNodeInfo, depth: Int, sim: Boolean = false) {
                if (depth > 40) return
                val id = n.viewIdResourceName.orEmpty()
                val simChallenge = sim || "sim" in id.lowercase()
                if (n.isVisibleToUser && !simChallenge) {
                    if (n.isPassword) candidates += n
                    else KeyguardFields.digitKey(n.text?.toString(), n.contentDescription?.toString())?.let { digit ->
                        digits += digit
                        if (n.isEnabled && (n.isClickable || n.isFocusable)) {
                            val bounds = Rect().also(n::getBoundsInScreen)
                            padKeys += KeyguardPinPad.DigitKey(digit,
                                KeyguardPinPad.Bounds(bounds.left, bounds.top, bounds.right, bounds.bottom))
                        }
                    }
                }
                for (i in 0 until n.childCount) n.getChild(i)?.let { visit(it, depth + 1, simChallenge) }
            }
            visit(root, 0)
            passwordNodes += candidates.size
            val pad = KeyguardFields.isDigitPad(digits)
            val bounds = Rect().also(window::getBoundsInScreen)
            val pinLayout = KeyguardPinPad.matches(padKeys,
                KeyguardPinPad.Bounds(bounds.left, bounds.top, bounds.right, bounds.bottom))
            diagnostics += KeyguardDiagnostics.window(windowIndex, window.isFocused, candidates.size,
                digits.size, padKeys.size, pinLayout)
            for (n in candidates) {
                val cls = n.inputType and InputType.TYPE_MASK_CLASS
                val numeric = cls == InputType.TYPE_CLASS_NUMBER
                val untyped = n.inputType == InputType.TYPE_NULL
                val kind = CredentialKind.entries.singleOrNull { kind ->
                    KeyguardFields.matches(kind, n.viewIdResourceName.orEmpty(), n.className?.toString().orEmpty(), n.isPassword,
                        n.isEditable, numeric = numeric, untyped = untyped, digitPad = pad)
                }
                if (diagnostics.count { it.startsWith("field[") } < MAX_FIELD_DIAGNOSTICS) {
                    diagnostics += KeyguardDiagnostics.field(n.viewIdResourceName, n.className, n.isEditable,
                        numeric, untyped, pad, n.isFocused, kind)
                }
                if (kind != null) fields += CredentialTarget(n, window, kind)
            }
            if (pinLayout) pinPads += CredentialTarget(null, window, CredentialKind.Pin)
        }
        // \u6709\u5bc6\u7801\u8282\u70b9\u65f6\u6cbf\u7528\u539f\u8def\u5f84,\u5373\u4f7f\u5b83\u65e0\u6cd5\u8bc6\u522b\u4e5f\u4e0d\u731c\u6d4b;\u6ca1\u6709\u65f6\u624d\u8003\u8651\u7eaf\u6570\u5b57 PIN \u9875\u3002
        val targets = if (passwordNodes == 0) pinPads else fields
        return CredentialScan(targets, diagnostics.take(MAX_DIAGNOSTICS))
    }

    override suspend fun enter(credential: DeviceCredential): Boolean {
        if (!credentialReady(credential.kind)) return false
        return withContext(Dispatchers.IO) {
            val clear = residualClear(credential.kind)
            val bytes = ByteArray(credential.value.size) { credential.value[it].code.toByte() }
            try { runCatching { helper()?.enterDeviceCredential(credential.kind.ordinal, bytes, clear) == true }.getOrDefault(false) }
            finally { bytes.fill(0) }
        }
    }

    /** \u51ed\u636e\u6846\u5df2\u6709\u8f93\u5165\u65f6\u6309\u5df2\u6709\u957f\u5ea6\u56de\u5220;\u7a7a\u6846(\u6700\u5e38\u89c1,\u4e5f\u662f\u751f\u7269\u8bc6\u522b\u4f18\u5148\u9875)\u4e0d\u5220,\u907f\u514d\u7a7a\u6846 DEL \u5173\u6389\u5bc6\u7801\u9875\u3002 */
    private fun residualClear(kind: CredentialKind): Int {
        val target = credentialFields().singleOrNull { it.kind == kind } ?: return 0
        val node = target.node ?: return 0
        val length = runCatching { node.text?.length ?: 0 }.getOrDefault(0)
        return length.coerceIn(0, MAX_CLEAR)
    }

    private companion object {
        const val TAG = "OrbitDeviceAccess"
        const val SYSTEM_UI = "com.android.systemui"
        const val MAX_WINDOW_DIAGNOSTICS = 6
        const val MAX_FIELD_DIAGNOSTICS = 8
        const val MAX_DIAGNOSTICS = 20
        const val MAX_CLEAR = 16
        const val MIN_FALLBACK_AREA_FRACTION = 0.08f
    }
}
