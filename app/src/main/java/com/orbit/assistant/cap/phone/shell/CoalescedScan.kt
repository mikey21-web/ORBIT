package com.orbit.assistant.cap.phone.shell

/** \u4e00\u6279\u4e8b\u4ef6\u53ea\u6392\u4e00\u6b21\u626b\u63cf;\u540e\u6765\u7684\u4e8b\u4ef6\u4e0d\u63a8\u8fdf\u5df2\u6392\u597d\u7684\u626b\u63cf,\u8fde\u7eed\u4e8b\u4ef6\u4e5f\u80fd\u53ca\u65f6\u5904\u7406\u3002 */
internal class CoalescedScan(
    private val schedule: (Runnable) -> Unit,
    private val cancel: (Runnable) -> Unit,
    private val scan: () -> Unit,
) {
    private val lock = Any()
    private var queued = false
    private var closed = false
    private val work = Runnable {
        synchronized(lock) {
            if (closed) return@Runnable
            queued = false
        }
        scan()
    }

    fun request() = synchronized(lock) {
        if (!closed && !queued) {
            queued = true
            schedule(work)
        }
    }

    fun close() = synchronized(lock) {
        closed = true
        cancel(work)
    }
}
