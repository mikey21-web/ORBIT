package com.orbit.assistant.cap.phone.shell

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import com.orbit.assistant.core.device.CredentialKind
import com.orbit.assistant.core.device.DeviceCredential

/**
 * \u53ea\u7531\u5df2\u8ba4\u8bc1\u7684 Orbit Binder \u8c03\u7528\u3002\u4e3b\u5c4f\u4e13\u7528;\u51ed\u636e\u4ece\u4e0d\u8fdb\u547d\u4ee4\u884c\u3001\u526a\u8d34\u677f\u3001\u622a\u56fe\u6216\u65e5\u5fd7\u3002
 * \u51ed\u636e\u7684\u6bcf\u4e2a\u6309\u952e\u90fd\u7ecf [injectTo] \u53ea\u6295\u7ed9 SystemUI \u62e5\u6709\u7684\u7126\u70b9\u7a97\u53e3:\u9501\u5c4f\u4e0a\u65b9\u53e6\u6709\u7a97\u53e3(\u9501\u5c4f\u65f6\u663e\u793a\u7684 App\u3001\u6765\u7535\u3001
 * \u5168\u5c4f\u901a\u77e5)\u6216\u5df2\u7ecf\u89e3\u9501\u56de\u5230 App \u65f6,\u7cfb\u7edf\u62d2\u7edd\u6ce8\u5165,\u6309\u952e\u4e0d\u4f1a\u843d\u5230\u522b\u5904\u3002[inject] \u53ea\u7528\u4e8e\u4e0d\u542b\u79d8\u5bc6\u7684\u4eae\u5c4f\u952e\u3002
 */
internal class DeviceUnlockInput(private val context: Context, private val inject: (InputEvent) -> Boolean,
    private val injectTo: (InputEvent, Int) -> Boolean, private val command: (List<String>) -> Boolean) {
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    /** \u9501\u5c4f\u754c\u9762\u5c5e\u4e8e SystemUI;\u67e5\u4e0d\u5230\u5b83\u7684 uid \u65f6\u4e0d\u8f93\u5165\u51ed\u636e\u3002 */
    private val systemUiUid: Int? by lazy { runCatching { context.packageManager.getPackageUid(SYSTEM_UI, 0) }.getOrNull() }

    @Suppress("DEPRECATION")
    fun wake(): Boolean {
        // WakeLock + ACQUIRE_CAUSES_WAKEUP \u662f\u65e7\u5f0f\u4f46\u517c\u5bb9\u7684\u4eae\u5c4f\u8def;\u6ce8\u5165 KEYCODE_WAKEUP / input keyevent 224 \u5728\u90e8\u5206 ROM \u4e0a\u5931\u6548(#618)\u3002
        // \u8fd9\u91cc\u53ea\u8d1f\u8d23\u300c\u5c3d\u529b\u5524\u9192\u300d\uff0c\u662f\u5426\u771f\u4eae\u5c4f\u7531 DeviceAccess \u8bfb\u7cfb\u7edf\u72b6\u6001\u5224\u65ad\u3002
        val woken = runCatching {
            power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "orbit:wake").acquire(1_000)
        }.isSuccess
        return woken || key(KeyEvent.KEYCODE_WAKEUP, send = inject) || command(listOf("input", "keyevent", "224"))
    }

    fun dismiss(): Boolean = command(listOf("wm", "dismiss-keyguard"))

    private fun screenBounds(): Rect {
        val wm = context.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return wm.currentWindowMetrics.bounds
        val size = Point()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(size)
        return Rect(0, 0, size.x, size.y)
    }

    /** \u5b89\u5168\u9501\u5c4f\u4ecd\u505c\u5728\u901a\u77e5/\u6307\u7eb9\u9875\u65f6\u505a\u4e00\u6b21\u901a\u7528\u7684\u4e0a\u6ed1\u3002\u4e8b\u4ef6\u5b9a\u5411\u7ed9 SystemUI,\u89e3\u9501\u4e2d\u9014\u5b8c\u6210\u4e5f\u4e0d\u4f1a\u843d\u8fdb\u524d\u53f0 App\u3002 */
    fun reveal(): Boolean {
        val target = systemUiUid ?: return false
        if (!power.isInteractive || !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked) return false
        val bounds = runCatching { screenBounds() }.getOrNull() ?: return false
        val x = bounds.exactCenterX()
        val startY = bounds.bottom - bounds.height() * 0.15f
        val endY = bounds.top + bounds.height() * 0.45f
        val downAt = SystemClock.uptimeMillis()
        fun send(action: Int, at: Long, y: Float): Boolean {
            val event = MotionEvent.obtain(downAt, at, action, x, y, 0)
            return try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                injectTo(event, target)
            } finally {
                event.recycle()
            }
        }
        if (!send(MotionEvent.ACTION_DOWN, downAt, startY)) return false
        var completed = false
        try {
            repeat(6) { step ->
                if (!power.isInteractive || !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked) return false
                SystemClock.sleep(24)
                val progress = (step + 1) / 6f
                if (!send(MotionEvent.ACTION_MOVE, SystemClock.uptimeMillis(), startY + (endY - startY) * progress)) return false
            }
            if (!power.isInteractive || !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked) return false
            completed = send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis(), endY)
            return completed
        } finally {
            if (!completed) send(MotionEvent.ACTION_CANCEL, SystemClock.uptimeMillis(), endY)
        }
    }

    /** \u5bf9 SystemUI \u505a\u4e00\u6b21\u5b9a\u5411\u70b9\u51fb,\u7528\u4e8e\u70b9\u300c\u7528\u5bc6\u7801\u89e3\u9501\u300d\u8fd9\u7c7b\u56de\u9000\u6309\u94ae;\u4e0d\u542b\u51ed\u636e\u3002 */
    fun tap(x: Int, y: Int): Boolean {
        val target = systemUiUid ?: return false
        if (!power.isInteractive || !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked) return false
        val downAt = SystemClock.uptimeMillis()
        fun send(action: Int, eventTime: Long): Boolean {
            val event = MotionEvent.obtain(downAt, eventTime, action, x.toFloat(), y.toFloat(), 0)
            return try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                injectTo(event, target)
            } finally {
                event.recycle()
            }
        }
        if (!send(MotionEvent.ACTION_DOWN, downAt)) return false
        return send(MotionEvent.ACTION_UP, downAt + TAP_MS)
    }

    fun enter(kind: Int, bytes: ByteArray, clear: Int = 0): Boolean {
        var chars = CharArray(0)
        var sent = false
        val target = systemUiUid
        val deadline = SystemClock.uptimeMillis() + 8_000
        fun toKeyguard(event: InputEvent): Boolean { sent = true; return injectTo(event, target!!) }
        try {
            if (target == null || !power.isInteractive || !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked) return false
            val type = CredentialKind.entries.getOrNull(kind) ?: return false
            if (bytes.any { it.toInt() !in 32..126 }) return false
            chars = CharArray(bytes.size) { bytes[it].toInt().toChar() }
            if (!DeviceCredential.valid(type, chars)) return false
            val map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
            val events = if (type == CredentialKind.Password) map.getEvents(chars) ?: return false else null
            // \u5df2\u7531\u8c03\u7528\u65b9\u786e\u8ba4 SystemUI \u7684\u51ed\u636e\u8f93\u5165\u6846\u3002\u53ea\u6309\u5df2\u6709\u8f93\u5165\u7684\u957f\u5ea6\u56de\u5220\u6b8b\u7559\u534a\u622a,\u7a7a\u6846\u4e0d\u5220:
            // \u90e8\u5206\u7cfb\u7edf\u5728\u7a7a\u8f93\u5165\u6846\u4e0a\u6536\u5230 DEL \u4f1a\u76f4\u63a5\u5173\u6389\u5bc6\u7801\u9875,\u76f2\u53d1 16 \u6b21 DEL \u4f1a\u8ba9\u540e\u9762\u7684\u6570\u5b57\u5168\u90e8\u843d\u7a7a\u3002
            if (type == CredentialKind.Pin) {
                repeat(clear.coerceIn(0, MAX_CLEAR)) { if (!key(KeyEvent.KEYCODE_DEL, send = ::toKeyguard)) return false }
            } else if (!key(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON, ::toKeyguard) ||
                !key(KeyEvent.KEYCODE_DEL, send = ::toKeyguard)) return false
            if (type == CredentialKind.Pin) {
                for (c in chars) {
                    if (SystemClock.uptimeMillis() > deadline || !keyguard.isKeyguardLocked || !power.isInteractive) return false
                    if (!key(KeyEvent.KEYCODE_0 + (c - '0'), send = ::toKeyguard)) return false
                }
            } else {
                for (event in events!!) {
                    event.source = InputDevice.SOURCE_KEYBOARD
                    if (SystemClock.uptimeMillis() > deadline || !keyguard.isKeyguardLocked || !power.isInteractive || !toKeyguard(event)) return false
                }
            }
            // \u67d0\u4e9b\u7cfb\u7edf\u5728\u6700\u540e\u4e00\u4f4d\u81ea\u52a8\u63d0\u4ea4\u3002\u56de\u8f66\u540c\u6837\u53ea\u6295\u7ed9 SystemUI:\u8fd9\u671f\u95f4\u5df2\u7ecf\u89e3\u9501\u56de\u5230 App \u65f6\u88ab\u7cfb\u7edf\u62d2\u7edd,\u4e0d\u4f1a\u53d1\u8fdb App\u3002
            SystemClock.sleep(200)
            return !keyguard.isKeyguardLocked || !keyguard.isDeviceLocked || key(KeyEvent.KEYCODE_ENTER, send = ::toKeyguard)
        } finally {
            bytes.fill(0); chars.fill('\u0000')
            // \u5bc6\u7801\u91cc\u7684\u7b26\u53f7\u53ef\u80fd\u7528\u5230\u4fee\u9970\u952e;\u53d1\u8fc7\u6309\u952e\u624d\u91ca\u653e,\u540c\u6837\u53ea\u6295\u7ed9 SystemUI,\u4e0d\u5f80\u524d\u53f0 App \u53d1\u4efb\u4f55\u4e8b\u4ef6\u3002
            if (sent && target != null) for (code in MODIFIERS) {
                val now = SystemClock.uptimeMillis()
                injectTo(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0,
                    InputDevice.SOURCE_KEYBOARD), target)
            }
        }
    }

    private fun key(code: Int, meta: Int = 0, send: (InputEvent) -> Boolean): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0,
            InputDevice.SOURCE_KEYBOARD)
        return send(down) && send(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val MAX_CLEAR = 16
        const val TAP_MS = 30L
        val MODIFIERS = intArrayOf(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT)
    }
}
