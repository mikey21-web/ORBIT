package com.orbit.assistant.cap.web

import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * \u7f51\u9875\u6807\u7b7e\u7684\u771f\u5b9e\u8f93\u5165:\u89e6\u6478\u7ecf dispatchTouchEvent\u3001\u6587\u5b57\u7ecf\u8f93\u5165\u8fde\u63a5 commitText\u3001\u6309\u952e\u7ecf dispatchKeyEvent,
 * \u9875\u9762\u6536\u5230\u7684\u90fd\u662f\u53ef\u4fe1\u4e8b\u4ef6(isTrusted),\u548c\u4eba\u624b\u64cd\u4f5c\u4e00\u6837\u3002\u4e0d\u7528\u811a\u672c\u70b9\u51fb\u6216\u811a\u672c\u8d4b\u503c\u4ee3\u66ff\u3002
 * \u8f93\u5165\u8fde\u63a5\u76f4\u63a5\u62ff WebView \u7684,\u4e0d\u7ecf\u7cfb\u7edf\u8f93\u5165\u6cd5:\u4e3b\u5c4f\u4e0a\u4e0d\u4f1a\u5f39\u952e\u76d8\u3002\u5750\u6807\u662f WebView \u89c6\u56fe\u50cf\u7d20\u3002
 */
class WebInput(private val tab: WebTab) {
    private val view get() = tab.view

    suspend fun tap(xPx: Int, yPx: Int) {
        val down = SystemClock.uptimeMillis()
        touch(down, down, MotionEvent.ACTION_DOWN, xPx.toFloat(), yPx.toFloat())
        delay(TAP_HOLD_MS)
        touch(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, xPx.toFloat(), yPx.toFloat())
    }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 300) {
        val steps = max(2, (durationMs / MOVE_INTERVAL_MS).toInt())
        val down = SystemClock.uptimeMillis()
        touch(down, down, MotionEvent.ACTION_DOWN, x1.toFloat(), y1.toFloat())
        for (i in 1..steps) {
            delay(durationMs / steps)
            val f = i.toFloat() / steps
            touch(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * f, y1 + (y2 - y1) * f)
        }
        touch(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x2.toFloat(), y2.toFloat())
    }

    /** \u628a\u6574\u6bb5\u6587\u5b57\u4ea4\u7ed9\u5f53\u524d\u83b7\u5f97\u7126\u70b9\u7684\u7f51\u9875\u8f93\u5165\u6846;\u62ff\u4e0d\u5230\u8f93\u5165\u8fde\u63a5(\u6ca1\u6709\u53ef\u7f16\u8f91\u7684\u7126\u70b9)\u8fd4\u56de false\u3002 */
    suspend fun commitText(text: String): Boolean = withConnection { it.commitText(text, 1) }

    suspend fun key(keyCode: Int) = key(keyCode, 0)

    /** \u5168\u9009(Ctrl+A)\u540e\u5220\u9664;\u6709\u7684\u7f16\u8f91\u5668\u4e0d\u8ba4\u7ec4\u5408\u952e,\u518d\u7528\u8f93\u5165\u8fde\u63a5\u5168\u9009\u5e76\u6e05\u6389\u3002 */
    suspend fun selectAllAndDelete() {
        key(KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        key(KeyEvent.KEYCODE_DEL, 0)
    }

    /** \u8f93\u5165\u8fde\u63a5\u91cc\u5168\u9009\u518d\u5199\u7a7a\u4e32:\u7ec4\u5408\u952e\u6ca1\u6e05\u5e72\u51c0\u65f6\u7684\u9000\u8def\u3002 */
    suspend fun selectAllAndCommitEmpty(): Boolean = withConnection {
        it.performContextMenuAction(android.R.id.selectAll)
        it.commitText("", 1)
    }

    /** [meta] \u662f KeyEvent \u7684\u4fee\u9970\u72b6\u6001(META_CTRL_ON \u4e00\u7c7b),\u7ec4\u5408\u952e\u7528\u3002 */
    suspend fun key(keyCode: Int, meta: Int) {
        val down = SystemClock.uptimeMillis()
        withContext(Dispatchers.Main) {
            view.dispatchKeyEvent(keyEvent(down, down, KeyEvent.ACTION_DOWN, keyCode, meta))
            view.dispatchKeyEvent(keyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, keyCode, meta))
        }
    }

    private fun keyEvent(down: Long, at: Long, action: Int, code: Int, meta: Int) =
        KeyEvent(down, at, action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)

    // \u6807\u660e\u662f\u624b\u6307:\u4e0d\u8bbe\u5de5\u5177\u7c7b\u578b\u65f6\u9875\u9762\u770b\u5230\u7684 pointerType \u662f\u7a7a\u4e32,\u771f\u624b\u6307\u662f touch
    private suspend fun touch(down: Long, at: Long, action: Int, x: Float, y: Float) = withContext(Dispatchers.Main) {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f }
        val e = MotionEvent.obtain(down, at, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try {
            view.dispatchTouchEvent(e)
        } finally {
            e.recycle()
        }
    }

    // \u6d4f\u89c8\u5668\u5185\u6838\u7684\u8f93\u5165\u8fde\u63a5\u6709\u81ea\u5df1\u7684\u7ebf\u7a0b:\u6709 handler \u5c31\u5230\u90a3\u4e2a\u7ebf\u7a0b\u4e0a\u8c03,\u5426\u5219\u5728\u4e3b\u7ebf\u7a0b\u8c03
    private suspend fun withConnection(block: (InputConnection) -> Boolean): Boolean {
        val ic = withContext(Dispatchers.Main) {
            if (!view.hasFocus()) view.requestFocus()
            view.onCreateInputConnection(EditorInfo())
        } ?: return false
        val handler = ic.handler
        if (handler == null || handler.looper == Looper.getMainLooper()) return withContext(Dispatchers.Main) { block(ic) }
        return suspendCancellableCoroutine { c -> handler.post { c.resume(runCatching { block(ic) }.getOrDefault(false)) } }
    }

    private companion object {
        const val TAP_HOLD_MS = 50L
        const val MOVE_INTERVAL_MS = 16L
    }
}
