package com.orbit.assistant.cap.phone.shell

import android.os.Handler
import android.os.Looper

/**
 * \u8fdb\u7a0b\u5185\u5171\u7528\u4e00\u6761 shell \u8fde\u63a5,\u6309\u5f15\u7528\u8ba1\u6570\u7ed1\u5b9a/\u89e3\u7ed1;\u7531 [com.orbit.assistant.cap.phone.PhoneServices] \u5efa\u4e00\u4efd\u3002
 * \u89e3\u7ed1\u4f1a\u64a4\u6389 shell \u4e00\u4fa7\u7684\u865a\u62df\u5c4f\u7b49\u6539\u52a8,\u6240\u4ee5\u4efb\u52a1\u548c\u542f\u52a8\u6062\u590d\u4e0d\u80fd\u5404\u81ea\u7ed1\u4e00\u6761\u518d\u5404\u81ea\u89e3\u7ed1\u3002[create] \u7b2c\u4e00\u6b21\u8981\u7528\u65f6\u5efa\u8fde\u63a5\u3002
 */
class SharedShell(private val create: () -> ShellBinding) {
    private var connection: ShellBinding? = null
    private var users = 0
    private val main = Handler(Looper.getMainLooper())

    @Synchronized
    fun acquire(): ShellBinding {
        val c = connection ?: create().also { connection = it }
        if (users++ == 0) onMain { c.bind() }
        return c
    }

    @Synchronized
    fun release() {
        check(users > 0) { "release without acquire" }
        if (--users == 0) {
            val c = connection
            onMain { synchronized(this) { if (users == 0) c?.unbind() } }
        }
    }

    /** \u300c\u91cd\u65b0\u8fde\u63a5\u300d:\u5df2\u7ed1\u5b9a\u5374\u6ca1\u6709\u52a9\u624b\u65f6\u8bf7\u770b\u95e8\u72d7\u9a6c\u4e0a\u518d\u8d77\u4e00\u6b21;\u6ca1\u4eba\u7ed1\u7740\u5c31\u4ec0\u4e48\u4e5f\u4e0d\u505a\u3002 */
    @Synchronized
    fun reconnect() {
        connection?.takeIf { users > 0 }?.reconnect()
    }

    // \u7ed1\u5b9a/\u89e3\u7ed1\u7edf\u4e00\u653e\u5230\u4e3b\u7ebf\u7a0b,\u907f\u514d\u4e0e\u8fde\u63a5\u56de\u8c03\u4ea4\u9519
    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }
}
