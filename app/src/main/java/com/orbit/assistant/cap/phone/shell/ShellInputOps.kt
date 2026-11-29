package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.util.Log
import android.view.InputEvent
import android.view.KeyEvent
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TAG
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.INJECT_MODE_WAIT_FOR_FINISH
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.injectMode
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.sendPair

// \u52a9\u624b\u670d\u52a1:\u5411\u6307\u5b9a\u5c4f\u5e55\u6ce8\u5165\u6309\u952e\u4e0e\u89e6\u6478
internal inline fun ShellService.injectPair(down: InputEvent, up: InputEvent, displayId: Int, fallback: () -> Boolean): Boolean =
    sendPair({ inject(down, displayId) }, { inject(up, displayId) }, fallback)

/** \u540c [injectPair],\u4f46\u5b9a\u5411\u6295\u7ed9 [targetUid] \u62e5\u6709\u7684\u7126\u70b9\u7a97\u53e3,\u4e0d\u7ecf\u8fc7\u5168\u5c40\u8f93\u5165\u7126\u70b9\u3002 */
internal inline fun ShellService.injectPairTo(down: InputEvent, up: InputEvent, displayId: Int, targetUid: Int, fallback: () -> Boolean): Boolean =
    sendPair({ injectTo(down, displayId, targetUid) }, { injectTo(up, displayId, targetUid) }, fallback)

@SuppressLint("PrivateApi")
internal fun ShellService.inject(event: InputEvent, displayId: Int, waitForFinish: Boolean = false): Boolean = try {
    event.javaClass.getMethod("setDisplayId", Int::class.java).invoke(event, displayId)
    val manager = inputManager()
    manager.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.java)
        .invoke(manager, event, injectMode(event is KeyEvent, waitForFinish)) as Boolean
} catch (t: Throwable) {
    Log.w(TAG, "injectInputEvent failed", t)
    false
}

/**
 * \u53ea\u6295\u7ed9 [targetUid] \u62e5\u6709\u7684\u7126\u70b9\u7a97\u53e3,\u7b49\u5904\u7406\u5b8c\u518d\u8fd4\u56de;\u7126\u70b9\u4e0d\u5728\u5b83\u90a3\u91cc\u65f6\u7cfb\u7edf\u62d2\u7edd,\u4e8b\u4ef6\u4e0d\u4f1a\u843d\u5230\u522b\u7684\u7a97\u53e3\u3002
 * \u7528\u5b89\u5353 13 \u8d77\u7684\u9690\u85cf\u91cd\u8f7d `injectInputEvent(event, mode, targetUid)`,\u6ca1\u6709\u8fd9\u4e2a\u91cd\u8f7d\u65f6\u4e0d\u6ce8\u5165\u3002
 * \u5931\u8d25\u53ea\u8bb0\u5f02\u5e38\u7c7b\u578b:\u88ab\u62d2\u7684\u539f\u56e0\u91cc\u4e0d\u542b\u6309\u952e,\u4f46\u8fd9\u6761\u8def\u5f84\u8f93\u5165\u7684\u662f\u9501\u5c4f\u51ed\u636e,\u4e0d\u7559\u591a\u4f59\u4fe1\u606f\u3002
 */
@SuppressLint("PrivateApi")
internal fun ShellService.injectTo(event: InputEvent, displayId: Int, targetUid: Int): Boolean = try {
    event.javaClass.getMethod("setDisplayId", Int::class.java).invoke(event, displayId)
    val manager = inputManager()
    manager.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.java, Int::class.java)
        .invoke(manager, event, INJECT_MODE_WAIT_FOR_FINISH, targetUid) as Boolean
} catch (t: Throwable) {
    Log.w(TAG, "targeted injectInputEvent failed: ${(t.cause ?: t).javaClass.simpleName}")
    false
}

/** API 34 \u8d77\u6ce8\u5165\u5165\u53e3\u5728 InputManagerGlobal,\u66f4\u65e9\u5728 InputManager\u3002 */
@SuppressLint("PrivateApi")
internal fun ShellService.inputManager(): Any = runCatching {
    Class.forName("android.hardware.input.InputManagerGlobal").getMethod("getInstance").invoke(null)
}.getOrNull() ?: Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)!!
