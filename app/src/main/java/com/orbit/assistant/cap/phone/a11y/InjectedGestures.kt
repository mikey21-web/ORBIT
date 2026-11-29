package com.orbit.assistant.cap.phone.a11y

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** \u81ea\u6709\u6ce8\u5165\u624b\u52bf\u671f\u95f4\u9694\u79bb\u6d6e\u5c42\u89e6\u6478;\u8ba1\u6570\u548c [isolate] \u56de\u8c03\u53ea\u5728\u4e3b\u7ebf\u7a0b\u4f7f\u7528\u3002 */
internal class InjectedGestures(private val isolate: (Boolean) -> Unit) {
    private var depth = 0
    val isolated: Boolean get() = depth > 0

    suspend fun <T> passThrough(block: suspend () -> T): T {
        var entered = false
        var failure: Throwable? = null
        try {
            withContext(Dispatchers.Main.immediate) {
                depth++
                // \u8fd4\u56de\u8c03\u7528\u7ebf\u7a0b\u65f6\u53ef\u80fd\u7acb\u5373\u56e0\u53d6\u6d88\u629b\u9519;\u4ece\u4fee\u6539\u8ba1\u6570\u8d77\u5c31\u5fc5\u987b\u7531 finally \u6210\u5bf9\u6062\u590d\u3002
                entered = true
                if (depth == 1) isolate(true)
            }
            return withContext(NonCancellable) { block() }
        } catch (t: Throwable) {
            failure = t
            throw t
        } finally {
            // \u6392\u961f\u7b49\u4e3b\u7ebf\u7a0b\u65f6\u5c31\u88ab\u53d6\u6d88\u7684\u6ca1\u6709\u8fdb\u5165\u9694\u79bb,\u4e0d\u80fd\u51cf\u6389\u5176\u4ed6\u624b\u52bf\u7684\u8ba1\u6570\u3002
            if (entered) try {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    depth = (depth - 1).coerceAtLeast(0)
                    if (depth == 0) isolate(false)
                }
            } catch (restoration: Throwable) {
                // \u6e05\u7406\u5931\u8d25\u4e0d\u80fd\u76d6\u4f4f\u53d6\u6d88\u6216\u624b\u52bf\u3001\u7a97\u53e3\u9694\u79bb\u539f\u672c\u7684\u9519\u8bef\u3002
                val original = failure
                if (original == null) throw restoration
                if (original !== restoration) original.addSuppressed(restoration)
            }
        }
    }
}

/** \u6bcf\u4e2a\u7a97\u53e3\u90fd\u5c1d\u8bd5\u66f4\u65b0;\u5168\u90e8\u505a\u5b8c\u518d\u629b\u9996\u4e2a\u9519\u8bef,\u5176\u4f59\u9519\u8bef\u9644\u52a0\u8fdb\u53bb,\u907f\u514d\u4e00\u4e2a\u574f\u7a97\u53e3\u963b\u65ad\u540e\u7eed\u6062\u590d\u3002 */
internal fun <T> forEachGestureWindow(windows: List<T>, update: (T) -> Unit) {
    var failure: Throwable? = null
    for (window in windows) {
        try {
            update(window)
        } catch (t: Throwable) {
            val first = failure
            if (first == null) failure = t else if (first !== t) first.addSuppressed(t)
        }
    }
    failure?.let { throw it }
}
